<#ftl output_format="HTML">
<#include "../include/imports.ftl">
<#include "../macros/content-blocks.ftl">

<#if document??>
    <div class="ds_wrapper">
        <@hst.include ref="breadcrumbs"/>
    </div>
    <div class="ds_wrapper">
        <main id="main-content" class="ds_layout  ds_layout--search-results--filters">
            <div class="ds_layout__header">
                <header class="ds_page-header">
                    <h1 class="ds_page-header__title">${document.title}</h1>
                </header>
            </div>

            <div class="ds_layout__content">
                <#if document.contentBlocks??>
                    <@renderContentBlocks document.contentBlocks />
                </#if>
            </div>

            <div class="ds_layout__sidebar">
                <@hst.include ref="side-filter"/>
            </div>

            <#if document.title == "Search">
                <#assign ariaLabel = 'Search results'/>
            <#elseif document.title == "Search results">
                <#assign ariaLabel = 'Search results'/>
            <#else>
                <#assign ariaLabel = document.title + ' search results'/>
            </#if>

            <div class="ds_layout__list">
                <section role="region" aria-label="${ariaLabel}" class="ds_search-results">
                    <@hst.include ref="results"/>
                </section>
                <div id="search-results-status" aria-live="polite" aria-atomic="true" class="visually-hidden  js-search-results-status"></div>
            </div>

            <@hst.include ref="feedback"/>
        </main>
    </div>
</#if>

<#assign scriptName="filtered-list">
<#include '../scripts.ftl'/>
