<#ftl output_format="HTML">
<#include "include/imports.ftl">
<#include "macros/content-blocks.ftl">
<#include "macros/featureheader.ftl">

<#if document??>
<#assign variables = hstRequestContext.getAttribute("variables")/>
<@hst.messagesReplace escapeMessageXml=false bundle=variables variablePrefix="[[" variableSuffix="]]">

<div class="cms-editable">
    <@hst.manageContent hippobean=document />

    <main>

        <div class="category-upper">
            <@renderFeatureHeader document true true>
                <@hst.include ref="breadcrumbs"/>
            </@renderFeatureHeader>
        </div>

        <div class="category-lower  ds_pre-footer-background">
            <div class="ds_wrapper">
                <#if document.prologueContentBlocks??>
                    <@renderContentBlocks document.prologueContentBlocks />
                </#if>

                <!--noindex-->
                <div class="ds_layout  ds_layout--category-list">
                    <#if document.navigationType == "list">
                    <div class="ds_layout__list">
                    <#else>
                    <div class="ds_layout__grid">
                    </#if>
                        <div class="ds_category-list-container">
                            <#if document.navigationType == "image-card">
                                <#include 'card-navigation--image.ftl'/>
                            </#if>
                            <#if document.navigationType == "card">
                                <#include 'card-navigation.ftl'/>
                            </#if>
                            <#if document.navigationType == "grid">
                                <#include 'grid-navigation.ftl'/>
                            </#if>
                            <#if document.navigationType == "list">
                                <#include 'list-navigation.ftl'/>
                            </#if>
                        </div>
                    </div>
                </div>
                <!--endnoindex-->

                <#if document.epilogueContentBlocks??>
                    <@renderContentBlocks document.epilogueContentBlocks />
                </#if>

                <@hst.include ref="feedback"/>
            </div>
        </div>

    </main>
</div>

<@hst.headContribution category="meta">
    <meta name="dc.format" content="Category"/>
</@hst.headContribution>

</@hst.messagesReplace>
</#if>

<#assign scriptName="category">
<#include 'scripts.ftl'/>
