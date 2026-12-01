package scot.mygov.publishing.eventlisteners;

import org.onehippo.cms7.services.eventbus.Subscribe;
import org.onehippo.repository.events.HippoWorkflowEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import scot.gov.publishing.sluglookup.SlugLookups;
import scot.mygov.publishing.HippoUtils;

import javax.jcr.*;
import java.util.List;

import static org.apache.commons.lang3.StringUtils.substringAfter;
import static scot.mygov.publishing.eventlisteners.EventListerUtil.ensureRefreshFalse;

/**
 * Maintain the data structure used by PublishingPlatformLinkProcessor to lookup slugs.
 *
 * We maintain 2 trees of slugs: one for preview and one for live.  Each one is a tree of slugs broken down by
 * letter where the leaf node maps to the content path for that item.  This allows the link processor to get the
 * right path for a slug with a simple session.getNode call rather than habing to do a query.
 */
public class SlugMaintenanceListener {

    private static final Logger LOG = LoggerFactory.getLogger(SlugMaintenanceListener.class);

    static final String SLUG = "publishing:slug";

    private static final String AVAILABILITY = "hippo:availability";

    private static final String TYPE_GLOBAL = "global";

    private static final String PREVIEW = "preview";

    private static final String LIVE = "live";

    private static final List<String> FOLDER_WORKFLOWS = List.of("folder-permissions", "folder-extended", "folder");

    Session session;

    SlugLookups slugLookups;

    HippoUtils hippoUtils = new HippoUtils();

    public SlugMaintenanceListener(Session session) {
        this.session = session;
        this.slugLookups = new SlugLookups(session);
    }

    @Subscribe
    public void handleEvent(HippoWorkflowEvent event) {
        try {
            doHandleEvent(event);
        } catch (RepositoryException e) {
            ensureRefreshFalse(session);
            LOG.error(
                    "error trying to maintain slug event msg={}, action={}, event={}, result={}", e.getMessage(),
                    event.action(), event.category(), event.result(), e);
        }
    }

    void doHandleEvent(HippoWorkflowEvent event) throws RepositoryException {

        if (isFolderMove(event)) {
            updateLookupsInFolderForFolderMove(event);
            return;
        }

        if (isFolderCopy(event)) {
            updateLookupsInFolderForFolderCopy(event);
            return;
        }

        if (isFolderRename(event)) {
            updateLookupsInFolderForFolderRename(event);
            return;
        }

        if (isDelete(event)) {
            // by the time this event is handled the document has already been removed, so there is no
            // node left to look up its slug/path from; derive the path from the event itself instead.
            removeLookupForDeletedSubject(event);
            return;
        }

        Node subject = subject(event);
        if (subject == null || !requiresSlug(subject)) {
            return;
        }

        handleEventByAction(event, subject);
    }

    boolean isDelete(HippoWorkflowEvent event) {
        return "delete".equals(event.action());
    }

    void removeLookupForDeletedSubject(HippoWorkflowEvent event) throws RepositoryException {
        String site = getSitenameFromSubjectPath(event.subjectPath());
        String path = substringAfter(event.subjectPath(), site);
        slugLookups.removeLookup(path, site, TYPE_GLOBAL, PREVIEW);
    }

    Node subject(HippoWorkflowEvent event) throws RepositoryException {
        if (session.nodeExists(event.subjectPath())) {
            return session.getNode(event.subjectPath());
        }

        try {
            return session.getNodeByIdentifier(event.subjectId());
        } catch (ItemNotFoundException e) {
            LOG.error("Item not found: {}", event.subjectId(), e);
            return null;
        }
    }
    void handleEventByAction(HippoWorkflowEvent event, Node subject) throws RepositoryException {

        switch (event.action()) {
            case "commitEditableInstance":
                updateLookup(subject, PREVIEW);
                break;

            case "publish" :
                // publish(Date) fires a "publish" event when the publication is scheduled, not when it happens
                if (isLive(subject)) {
                    updateLookup(subject, LIVE);
                }
                break;

            case "depublish":
                // depublish(Date) fires a "depublish" event when the depublication is scheduled, while the
                // document is still live. Only remove the lookup once the document has actually been taken offline.
                if (!isLive(subject)) {
                    removeLookup(subject, LIVE);
                }
                break;

            case "move":
                updateLookup(subject, PREVIEW);
                break;
            default:
        }
    }

    void updateLookup(Node subject, String mount ) throws RepositoryException {
        this.updateLookup(subject, mount, true);
    }

    void updateLookup(Node subject, String mount, boolean clearLookout) throws RepositoryException {
        String slug = slug(subject);
        String site = sitename(subject);
        String path = substringAfter(subject.getPath(), site);
        slugLookups.updateLookup(slug, path, site, TYPE_GLOBAL, mount, clearLookout);
    }

    void removeLookup(Node subject, String mount) throws RepositoryException {
        String site = sitename(subject);
        String path = substringAfter(subject.getPath(), site);
        slugLookups.removeLookup(path, site, TYPE_GLOBAL, mount);
    }

    private String slug(Node subject) throws RepositoryException {
        Node variant = subject.getNode(subject.getName());
        return variant.isNodeType("publishing:guidepage")
                ? guidePageSlug(subject, variant)
                : variant.getProperty(SLUG).getString();
    }

    String guidePageSlug(Node subject, Node variant) throws RepositoryException {
        String slug = variant.getName();
        Node guideFolder = subject.getParent();
        Node guide = guideFolder.getNode("index").getNode("index");
        String guideSlug = guide.getProperty(SLUG).getString();
        return guideSlug + "/" + slug;
    }

    private String sitename(Node subject) throws RepositoryException {
        return subject.getAncestor(3).getName();
    }

    boolean isFolderRename(HippoWorkflowEvent event) {
        return isFolderWorkflowInteraction(event, "embedded", "rename");
    }

    boolean isFolderMove(HippoWorkflowEvent event) {
        return isFolderWorkflowInteraction(event, "threepane", "moveFolder");
    }

    boolean isFolderCopy(HippoWorkflowEvent event) {
        return isFolderWorkflowInteraction(event, "threepane", "copyFolder");
    }

    /**
     * The interaction is of the form category:workflowName:action, where the workflow name depends on the
     * privileges of the user performing the action (folder-permissions for admins, folder-extended for editors
     * and folder for authors), so accept any of the folder workflows.
     */
    boolean isFolderWorkflowInteraction(HippoWorkflowEvent event, String category, String action) {
        if (!action.equals(event.action())) {
            return false;
        }

        return FOLDER_WORKFLOWS.stream()
                .map(workflow -> String.join(":", category, workflow, action))
                .anyMatch(interaction -> interaction.equals(event.interaction()));
    }

    void updateLookupsInFolderForFolderRename(HippoWorkflowEvent event) throws RepositoryException {
        String sitename = getSitenameFromSubjectPath(event.subjectPath());
        String fromPath = substringAfter(event.subjectPath(), sitename) + "/" + event.arguments().get(0).toString();
        String toPath =   substringAfter(event.subjectPath(), sitename) + "/" + event.arguments().get(1).toString();
        updateUrlLookupsForFolderMove(sitename, fromPath, toPath);
        session.save();
    }

    void updateLookupsInFolderForFolderMove(HippoWorkflowEvent event) throws RepositoryException {
        String sitename = getSitenameFromSubjectPath(event.subjectPath());
        String fromPath = substringAfter(event.subjectPath(), sitename);
        String toFolder = session.getNodeByIdentifier(event.arguments().get(2).toString()).getPath();
        String toPath = substringAfter(toFolder, sitename) + "/" + event.arguments().get(3);
        updateUrlLookupsForFolderMove(sitename, fromPath, toPath);
        session.save();
    }

    void updateUrlLookupsForFolderMove(String sitename, String fromPath, String toPath) throws RepositoryException{
        String xpath = String.format(
                "/jcr:root/content/urls/%s//element(*, sluglookup:lookup)[jcr:like(@sluglookup:path, '%s/%%')]",
                sitename,
                fromPath);
        hippoUtils.executeXpathQuery(session, xpath, node -> {
            String oldPath = node.getProperty("sluglookup:path").getString();
            String newPath = oldPath.replace(fromPath, toPath);
            LOG.info("setting {} -> {}", oldPath, newPath);
            node.setProperty("sluglookup:path", newPath);
        });
    }

    void updateLookupsInFolderForFolderCopy(HippoWorkflowEvent event) throws RepositoryException {
        String sitename = getSitenameFromSubjectPath(event.subjectPath());
        String toFolder = session.getNodeByIdentifier(event.arguments().get(2).toString()).getPath();
        String toPath = substringAfter(toFolder, sitename) + "/" + event.arguments().get(3);
        String xpath = String.format(
                "/jcr:root/content/documents/%s%s//*[publishing:slug != '']",
                sitename,
                toPath);

        hippoUtils.executeXpathQuery(session, xpath, node -> {
            String slug = node.getProperty(SLUG).getString();
            String newSlug = slug + "-copy";
            node.setProperty(SLUG, newSlug);
            session.save();
            updateLookup(node.getParent(), PREVIEW, false);
        });
    }

    String getSitenameFromSubjectPath(String path) {
        return path.split("/")[3];
    }

    boolean isLive(Node subject) throws RepositoryException {
        NodeIterator variants = subject.getNodes(subject.getName());
        while (variants.hasNext()) {
            Node variant = variants.nextNode();
            if (variant.hasProperty(AVAILABILITY) && hasValue(variant.getProperty(AVAILABILITY).getValues(), LIVE)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasValue(Value[] values, String value) throws RepositoryException {
        for (Value v : values) {
            if (value.equals(v.getString())) {
                return true;
            }
        }
        return false;
    }

    boolean requiresSlug(Node subject) throws RepositoryException {
        if (!subject.hasNode(subject.getName())) {
            return false;
        }

        Node variant = subject.getNode(subject.getName());
        return variant.hasProperty(SLUG);
    }


}
