package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import org.graphdesk.ffi.WorkspaceRelatedBlock
import org.graphdesk.ffi.WorkspaceRelatedPage

internal data class RelatedBlockRow(val block: WorkspaceRelatedBlock, val depth: Int)

private val RelatedListInset = 8.dp
private val RelatedChildStep = 14.dp
private const val RelatedChildMaxDepth = 6
private const val RelatedAutoExpandLimit = 3

/**
 * First child-bearing direct roots across all sources, in existing source and
 * root order. Automatic disclosure is capped so the default open section does
 * not fan out lazy descendant reads for every root.
 */
internal fun relatedAutoExpandIds(
    sources: List<Pair<String, List<WorkspaceRelatedBlock>>>,
    limit: Int = RelatedAutoExpandLimit,
): Set<Pair<String, String>> {
    if (limit <= 0) return emptySet()
    val expanded = linkedSetOf<Pair<String, String>>()
    for ((sourceId, roots) in sources) {
        for (root in roots) {
            if (!root.hasChildren) continue
            expanded += sourceId to root.id
            if (expanded.size >= limit) return expanded
        }
    }
    return expanded
}

/** First useful content line; blank rows keep their placeholder and stay navigable. */
internal fun relatedBlockPreview(content: String): String =
    content.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()

/**
 * Directly linked source blocks whose ancestors are not also present in the
 * same direct relation list. Children remain reachable through the parent's
 * lazy disclosure instead of rendering twice at the root.
 */
internal fun relatedRootBlocks(blocks: List<WorkspaceRelatedBlock>): List<WorkspaceRelatedBlock> {
    val unique = blocks.distinctBy { it.id }
    val byId = unique.associateBy { it.id }
    return unique.filter { block ->
        var parent = block.parentId
        val seen = mutableSetOf<String>()
        var nested = false
        while (parent != null && seen.add(parent)) {
            if (parent in byId) {
                nested = true
                break
            }
            parent = byId[parent]?.parentId
        }
        !nested
    }
}

/**
 * Strict DFS descendants of one source block with outline depth relative to
 * the root. A subtree rooted at another visible direct root is skipped to
 * avoid duplicating overlapping linked paths.
 */
internal fun relatedDescendantRows(
    rootId: String,
    descendants: List<WorkspaceRelatedBlock>,
    otherRoots: Set<String> = emptySet(),
): List<RelatedBlockRow> {
    val depths = mutableMapOf(rootId to 0)
    val skipped = mutableSetOf<String>()
    val rows = mutableListOf<RelatedBlockRow>()
    for (block in descendants.distinctBy { it.id }) {
        if (block.id == rootId || block.id in otherRoots) {
            skipped += block.id
            continue
        }
        val parent = block.parentId
        if (parent != null && parent in skipped) {
            skipped += block.id
            continue
        }
        val depth = ((parent?.let(depths::get) ?: 0) + 1).coerceAtLeast(1)
        depths[block.id] = depth
        rows += RelatedBlockRow(block, depth)
    }
    return rows
}

internal data class RelatedAncestor(val id: String, val label: String)

/** Load the source once for all nested matches. A failed outline read leaves the existing rows usable. */
internal suspend fun relatedSourceBreadcrumbs(
    sourcePageId: String,
    matches: List<WorkspaceRelatedBlock>,
    readOutline: suspend (String) -> GraphResult<WorkspaceOutline>,
): Map<String, List<RelatedAncestor>>? {
    val nested = matches.filter { it.parentId != null }
    if (nested.isEmpty()) return emptyMap()
    val outline = (readOutline(sourcePageId) as? GraphResult.Ok)?.value ?: return null
    if (outline.page.id != sourcePageId) return null
    return withContext(Dispatchers.Default) {
        val byId = outline.blocks.associateBy { it.id }
        val crumbs = mutableMapOf<String, RelatedAncestor>()
        buildMap {
            for (root in nested) {
                // Omit trails that no longer match their related row, including a moved link.
                val source = byId[root.id]?.takeIf { it.parentId == root.parentId } ?: continue
                val parents = mutableListOf<RelatedAncestor>()
                val seen = mutableSetOf(root.id)
                var parentId = source.parentId
                while (parentId != null && seen.add(parentId)) {
                    val parent = byId[parentId] ?: break
                    parents += crumbs.getOrPut(parent.id) {
                        RelatedAncestor(parent.id, relatedBlockPreview(parent.content))
                    }
                    parentId = parent.parentId
                }
                // Never render a partial or cyclic path as if it were the full ancestry.
                if (parentId == null && parents.isNotEmpty()) put(root.id, parents.asReversed())
            }
        }
    }
}

private data class RelatedSource(
    val page: WorkspacePage,
    val matches: List<WorkspaceRelatedBlock>,
    val roots: List<WorkspaceRelatedBlock>,
)

private data class RelatedLoadStamp(
    val refreshRevision: Long,
    val pagesRevision: Long,
    val globalRetry: Long,
    val blockRetry: Long,
)

/**
 * Read only existence until expansion. Never cache an empty answer across edits or sessions.
 */
@Composable
internal fun RelatedPagesSection(
    session: SessionId,
    pageId: String,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
    onOpenBlock: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(pageId) { mutableStateOf(true) }
    var result by remember(session, pageId) { mutableStateOf<GraphResult<List<WorkspaceRelatedPage>>?>(null) }
    var retry by remember(session, pageId) { mutableLongStateOf(0L) }
    var present by remember(session, pageId) { mutableStateOf<GraphResult<Boolean>?>(null) }
    var directStamp by remember(session, pageId) { mutableStateOf<Triple<Long, Long, Long>?>(null) }
    val refresh by remember(model, session) { model.journalEdits.refreshes(session) }
        .collectAsStateWithLifecycle(null)
    val pagesRevision by remember(model) { model.pagesRevision }.collectAsStateWithLifecycle()
    val stamp = refresh?.let { Triple(it.revision, pagesRevision, retry) }
    val hasSources = (present as? GraphResult.Ok)?.value == true
    val sources = remember(result) {
        (result as? GraphResult.Ok)?.value.orEmpty().distinctBy { it.page.id }.map {
            RelatedSource(it.page, it.blocks, relatedRootBlocks(it.blocks))
        }
    }
    val autoExpanded = remember(sources) {
        relatedAutoExpandIds(sources.map { it.page.id to it.roots })
    }
    val breadcrumbs = remember(session, pageId, stamp) {
        mutableStateMapOf<String, Map<String, List<RelatedAncestor>>>()
    }
    LaunchedEffect(session, pageId, refresh?.revision, pagesRevision, retry) {
        if (refresh == null) return@LaunchedEffect
        present = model.workspaceHasRelatedPages(session, pageId)
    }
    LaunchedEffect(session, pageId, expanded, stamp) {
        if (!expanded) return@LaunchedEffect
        if (stamp == null) return@LaunchedEffect
        if (directStamp == stamp && result != null) return@LaunchedEffect
        result = null
        directStamp = stamp
        result = model.workspaceRelatedPages(session, pageId)
    }
    LaunchedEffect(session, pageId, expanded, hasSources, stamp, directStamp, sources) {
        if (!expanded || !hasSources || stamp == null || directStamp != stamp) return@LaunchedEffect
        // One sequential outline read per source with nested matches; never fan out breadcrumb reads.
        for (source in sources) {
            val id = source.page.id
            if (id in breadcrumbs) continue
            val trails = relatedSourceBreadcrumbs(id, source.matches) {
                model.workspacePage(session, it)
            } ?: continue
            breadcrumbs[id] = trails
        }
    }
    when (val hint = present) {
        null -> return
        is GraphResult.Ok -> if (!hint.value) return
        is GraphResult.Failed -> {
            TextButton(onClick = { retry++ }) {
                Text(stringResource(R.string.workspace_related_pages) + ": " + stringResource(R.string.retry_open))
            }
            return
        }
    }
    if ((result as? GraphResult.Ok)?.value?.isEmpty() == true) return
    val palette = LocalJournalColors.current
    val calendar = LocalWorkspaceCalendar.current
    val locale = LocalConfiguration.current.locales[0]
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }
                .heightIn(min = WorkspaceDesign.touch).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painterResource(R.drawable.journal_down), null,
                Modifier.size(16.dp).rotate(if (expanded) 0f else if (rtl) 90f else -90f),
                tint = palette.navIdleText,
            )
            Text(
                stringResource(R.string.workspace_related_pages),
                style = MaterialTheme.typography.labelMedium,
                color = palette.navIdleText,
            )
        }
        if (!expanded) return@Column
        when (result) {
            null -> Text(
                stringResource(R.string.workspace_loading),
                Modifier.padding(start = RelatedListInset, top = 2.dp, bottom = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = palette.navIdleText,
            )
            is GraphResult.Failed -> TextButton(onClick = { retry++ }) { Text(stringResource(R.string.retry_open)) }
            is GraphResult.Ok -> {
                if (sources.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (source in sources) {
                            val page = source.page
                            val title = page.calendarTitle(calendar, locale)
                            Row(
                                Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpenPage(page.id) }
                                    .heightIn(min = WorkspaceDesign.touch)
                                    .padding(start = RelatedListInset, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    painterResource(
                                        if (page.journalDate != null) R.drawable.workspace_calendar
                                        else R.drawable.workspace_pages,
                                    ),
                                    null, Modifier.size(16.dp), tint = palette.accent,
                                )
                                Text(
                                    title,
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelLarge.forUserContent(title),
                                    color = palette.bodyText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                val roots = source.roots
                                val otherRoots = remember(roots) { roots.mapTo(linkedSetOf()) { it.id } }
                                val pageTrails = breadcrumbs[page.id].orEmpty()
                                for (block in roots) {
                                    key(page.id, block.id) {
                                        val trail = pageTrails[block.id]
                                        if (!trail.isNullOrEmpty()) {
                                            RelatedAncestorBreadcrumbs(
                                                sourcePageId = page.id,
                                                sourceTitle = title,
                                                ancestors = trail,
                                                onOpenPage = onOpenPage,
                                                onOpenBlock = onOpenBlock,
                                                modifier = Modifier.padding(start = RelatedListInset),
                                            )
                                        }
                                        RelatedSourceBlockRow(
                                            session = session,
                                            targetPageId = pageId,
                                            sourcePageId = page.id,
                                            block = block,
                                            defaultExpanded = (page.id to block.id) in autoExpanded,
                                            otherRoots = otherRoots,
                                            model = model,
                                            refreshRevision = refresh?.revision,
                                            pagesRevision = pagesRevision,
                                            globalRetry = retry,
                                            sourceTitle = title,
                                            trails = pageTrails,
                                            onOpenPage = onOpenPage,
                                            onOpenBlock = onOpenBlock,
                                            palette = palette,
                                            rtl = rtl,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RelatedAncestorBreadcrumbs(
    sourcePageId: String,
    sourceTitle: String,
    ancestors: List<RelatedAncestor>,
    onOpenPage: (String) -> Unit,
    onOpenBlock: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalJournalColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val openBlock = stringResource(R.string.workspace_open_related_block)
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RelatedBreadcrumbSegment(sourceTitle, palette) { onOpenPage(sourcePageId) }
        for (ancestor in ancestors) {
            Icon(
                painterResource(R.drawable.journal_down), null,
                Modifier.size(12.dp).rotate(if (rtl) 90f else -90f),
                tint = palette.navIdleText,
            )
            val label = ancestor.label.ifBlank { stringResource(R.string.journal_empty_block) }
            RelatedBreadcrumbSegment(label, palette, openBlock) {
                onOpenBlock(sourcePageId, ancestor.id)
            }
        }
    }
}

@Composable
private fun RelatedBreadcrumbSegment(label: String, palette: JournalColors, actionLabel: String? = null, open: () -> Unit) {
    Box(
        Modifier.widthIn(min = WorkspaceDesign.touch, max = 128.dp)
            .heightIn(min = WorkspaceDesign.touch)
            .clickable(role = Role.Button, onClickLabel = actionLabel, onClick = open)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            label, style = MaterialTheme.typography.labelMedium.forUserContent(label), color = palette.accent,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RelatedSourceBlockRow(
    session: SessionId,
    targetPageId: String,
    sourcePageId: String,
    block: WorkspaceRelatedBlock,
    defaultExpanded: Boolean,
    otherRoots: Set<String>,
    model: NoteViewModel,
    refreshRevision: Long?,
    pagesRevision: Long,
    globalRetry: Long,
    sourceTitle: String,
    trails: Map<String, List<RelatedAncestor>>,
    onOpenPage: (String) -> Unit,
    onOpenBlock: (String, String) -> Unit,
    palette: JournalColors,
    rtl: Boolean,
) {
    var expanded by rememberSaveable(targetPageId, sourcePageId, block.id) { mutableStateOf(defaultExpanded) }
    var result by remember(session, targetPageId, sourcePageId, block.id) {
        mutableStateOf<GraphResult<List<WorkspaceRelatedBlock>>?>(null)
    }
    var blockRetry by remember(session, targetPageId, sourcePageId, block.id) { mutableLongStateOf(0L) }
    var loadedStamp by remember(session, targetPageId, sourcePageId, block.id) {
        mutableStateOf<RelatedLoadStamp?>(null)
    }
    LaunchedEffect(
        session, targetPageId, sourcePageId, block.id, expanded, refreshRevision, pagesRevision,
        globalRetry, blockRetry,
    ) {
        if (!expanded || !block.hasChildren || refreshRevision == null) return@LaunchedEffect
        val stamp = RelatedLoadStamp(refreshRevision, pagesRevision, globalRetry, blockRetry)
        if (loadedStamp == stamp && result != null) return@LaunchedEffect
        result = null
        loadedStamp = stamp
        result = model.workspaceRelatedBlockDescendants(session, block.id)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = WorkspaceDesign.touch)
            .padding(start = RelatedListInset, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.workspace_open_related_block),
            ) { onOpenBlock(sourcePageId, block.id) }.heightIn(min = WorkspaceDesign.touch),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(4.dp).background(palette.bulletDot, CircleShape))
            val preview = relatedBlockPreview(block.content)
            Text(
                preview.ifEmpty { stringResource(R.string.journal_empty_block) },
                Modifier.weight(1f),
                style = journalBlockTextStyle().forUserContent(preview),
                color = palette.recordText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (block.hasChildren) {
            val description = stringResource(
                if (expanded) R.string.workspace_collapse_block else R.string.workspace_expand_block,
            )
            Box(
                Modifier.size(WorkspaceDesign.touch).clickable(role = Role.Button, onClickLabel = description) {
                    expanded = !expanded
                }.semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.journal_down), null,
                    Modifier.size(16.dp).rotate(if (expanded) 0f else if (rtl) 90f else -90f),
                    tint = palette.navIdleText,
                )
            }
        }
    }
    if (block.hasChildren && expanded) {
        when (val loaded = result) {
            null -> Text(
                stringResource(R.string.workspace_loading),
                Modifier.padding(start = RelatedListInset + RelatedChildStep, bottom = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = palette.navIdleText,
            )
            is GraphResult.Failed -> TextButton(
                onClick = { blockRetry++ },
                modifier = Modifier.padding(start = RelatedListInset + RelatedChildStep),
            ) { Text(stringResource(R.string.retry_open)) }
            is GraphResult.Ok -> {
                val rows = remember(loaded.value, block.id, otherRoots) {
                    relatedDescendantRows(block.id, loaded.value, otherRoots)
                }
                for (row in rows) {
                    key(row.block.id) {
                        trails[row.block.id]?.let { trail ->
                            RelatedAncestorBreadcrumbs(
                                sourcePageId, sourceTitle, trail, onOpenPage, onOpenBlock,
                                Modifier.padding(
                                    start = RelatedListInset + journalIndent(row.depth, RelatedChildStep, RelatedChildMaxDepth),
                                ),
                            )
                        }
                        RelatedDescendantRow(
                            sourcePageId = sourcePageId,
                            row = row,
                            onOpenBlock = onOpenBlock,
                            palette = palette,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RelatedDescendantRow(
    sourcePageId: String,
    row: RelatedBlockRow,
    onOpenBlock: (String, String) -> Unit,
    palette: JournalColors,
) {
    Row(
        Modifier.fillMaxWidth().clickable(
            role = Role.Button,
            onClickLabel = stringResource(R.string.workspace_open_related_block),
        ) { onOpenBlock(sourcePageId, row.block.id) }
            .heightIn(min = WorkspaceDesign.touch)
            .padding(
                start = RelatedListInset + journalIndent(row.depth, RelatedChildStep, RelatedChildMaxDepth),
                end = 4.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(4.dp).background(palette.bulletDot, CircleShape))
        val preview = relatedBlockPreview(row.block.content)
        Text(
            preview.ifEmpty { stringResource(R.string.journal_empty_block) },
            Modifier.weight(1f),
            style = journalBlockTextStyle().forUserContent(preview),
            color = palette.recordText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
