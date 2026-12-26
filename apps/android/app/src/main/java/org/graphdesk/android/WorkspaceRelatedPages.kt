package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import org.graphdesk.ffi.WorkspaceRelatedBlock
import org.graphdesk.ffi.WorkspaceRelatedPage

internal data class RelatedBlockRow(val block: WorkspaceRelatedBlock, val depth: Int)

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
    var expanded by rememberSaveable(pageId) { mutableStateOf(false) }
    var result by remember(session, pageId) { mutableStateOf<GraphResult<List<WorkspaceRelatedPage>>?>(null) }
    var retry by remember(session, pageId) { mutableLongStateOf(0L) }
    var present by remember(session, pageId) { mutableStateOf<GraphResult<Boolean>?>(null) }
    var directStamp by remember(session, pageId) { mutableStateOf<Triple<Long, Long, Long>?>(null) }
    val refresh by remember(model, session) { model.journalEdits.refreshes(session) }
        .collectAsStateWithLifecycle(null)
    val pagesRevision by remember(model) { model.pagesRevision }.collectAsStateWithLifecycle()
    LaunchedEffect(session, pageId, refresh?.revision, pagesRevision, retry) {
        if (refresh == null) return@LaunchedEffect
        present = model.workspaceHasRelatedPages(session, pageId)
    }
    LaunchedEffect(session, pageId, expanded, refresh?.revision, pagesRevision, retry) {
        if (!expanded) return@LaunchedEffect
        val snapshot = refresh ?: return@LaunchedEffect
        val stamp = Triple(snapshot.revision, pagesRevision, retry)
        if (directStamp == stamp && result != null) return@LaunchedEffect
        result = null
        directStamp = stamp
        result = model.workspaceRelatedPages(session, pageId)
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
                .heightIn(min = WorkspaceDesign.touch).padding(vertical = 4.dp),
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
        when (val loaded = result) {
            null -> Text(
                stringResource(R.string.workspace_loading),
                Modifier.padding(vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = palette.navIdleText,
            )
            is GraphResult.Failed -> TextButton(onClick = { retry++ }) { Text(stringResource(R.string.retry_open)) }
            is GraphResult.Ok -> {
                val pages = remember(loaded.value) { loaded.value.distinctBy { it.page.id } }
                if (pages.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (related in pages) {
                            val title = related.page.calendarTitle(calendar, locale)
                            Row(
                                Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpenPage(related.page.id) }
                                    .heightIn(min = WorkspaceDesign.touch).padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    painterResource(
                                        if (related.page.journalDate != null) R.drawable.workspace_calendar
                                        else R.drawable.workspace_pages,
                                    ),
                                    null, Modifier.size(16.dp), tint = palette.accent,
                                )
                                Text(
                                    title,
                                    Modifier.weight(1f),
                                    style = journalBlockTextStyle().forUserContent(title),
                                    color = palette.bodyText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val roots = remember(related.blocks) { relatedRootBlocks(related.blocks) }
                            val otherRoots = remember(roots) { roots.mapTo(linkedSetOf()) { it.id } }
                            for (block in roots) {
                                key(block.id) {
                                    RelatedSourceBlockRow(
                                        session = session,
                                        targetPageId = pageId,
                                        sourcePageId = related.page.id,
                                        block = block,
                                        otherRoots = otherRoots,
                                        model = model,
                                        refreshRevision = refresh?.revision,
                                        pagesRevision = pagesRevision,
                                        globalRetry = retry,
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

@Composable
private fun RelatedSourceBlockRow(
    session: SessionId,
    targetPageId: String,
    sourcePageId: String,
    block: WorkspaceRelatedBlock,
    otherRoots: Set<String>,
    model: NoteViewModel,
    refreshRevision: Long?,
    pagesRevision: Long,
    globalRetry: Long,
    onOpenBlock: (String, String) -> Unit,
    palette: JournalColors,
    rtl: Boolean,
) {
    var expanded by rememberSaveable(targetPageId, sourcePageId, block.id) { mutableStateOf(false) }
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
        Modifier.fillMaxWidth().heightIn(min = WorkspaceDesign.touch).padding(start = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
        } else {
            Spacer(Modifier.size(WorkspaceDesign.touch))
        }
        Row(
            Modifier.weight(1f).clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.workspace_open_related_block),
            ) { onOpenBlock(sourcePageId, block.id) }.heightIn(min = WorkspaceDesign.touch),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(4.dp).background(palette.bulletDot, CircleShape))
            Text(
                block.content.ifBlank { stringResource(R.string.journal_empty_block) },
                Modifier.weight(1f),
                style = journalBlockTextStyle().forUserContent(block.content),
                color = palette.recordText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (block.hasChildren && expanded) {
        when (val loaded = result) {
            null -> Text(
                stringResource(R.string.workspace_loading),
                Modifier.padding(start = 20.dp + WorkspaceDesign.touch, bottom = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = palette.navIdleText,
            )
            is GraphResult.Failed -> TextButton(
                onClick = { blockRetry++ },
                modifier = Modifier.padding(start = 20.dp + WorkspaceDesign.touch),
            ) { Text(stringResource(R.string.retry_open)) }
            is GraphResult.Ok -> {
                val rows = remember(loaded.value, block.id, otherRoots) {
                    relatedDescendantRows(block.id, loaded.value, otherRoots)
                }
                for (row in rows) {
                    key(row.block.id) {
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
            .padding(start = 20.dp + journalIndent(row.depth, 16.dp, 6), top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(4.dp).background(palette.bulletDot, CircleShape))
        Text(
            row.block.content.ifBlank { stringResource(R.string.journal_empty_block) },
            Modifier.weight(1f),
            style = journalBlockTextStyle().forUserContent(row.block.content),
            color = palette.recordText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
