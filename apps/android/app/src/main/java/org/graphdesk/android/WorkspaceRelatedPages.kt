package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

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
    var result by remember(session, pageId) { mutableStateOf<GraphResult<List<org.graphdesk.ffi.WorkspaceRelatedPage>>?>(null) }
    var retry by remember(session, pageId) { mutableLongStateOf(0L) }
    var present by remember(session, pageId) { mutableStateOf<GraphResult<Boolean>?>(null) }
    val refresh by remember(model, session) { model.journalEdits.refreshes(session) }
        .collectAsStateWithLifecycle(null)
    LaunchedEffect(session, pageId, refresh?.revision, retry) {
        if (refresh == null) return@LaunchedEffect
        result = null
        present = model.workspaceHasRelatedPages(session, pageId)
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
    LaunchedEffect(session, pageId, expanded, result) {
        if (expanded && result == null) result = model.workspaceRelatedPages(session, pageId)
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
                            val blocks = remember(related.blocks) { related.blocks.distinctBy { it.id } }
                            for (block in blocks) {
                                val content = block.content
                                Row(
                                    Modifier.fillMaxWidth().clickable(
                                        onClickLabel = stringResource(R.string.workspace_open_related_block),
                                    ) { onOpenBlock(related.page.id, block.id) }
                                        .heightIn(min = WorkspaceDesign.touch).padding(start = 20.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(Modifier.size(4.dp).background(palette.bulletDot, CircleShape))
                                    Text(
                                        content.ifBlank { stringResource(R.string.journal_empty_block) },
                                        Modifier.weight(1f),
                                        style = journalBlockTextStyle().forUserContent(content),
                                        color = palette.recordText,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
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
