package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.launch
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspacePage

@Composable
internal fun JournalKeyboardTools(
    editor: JournalOutlineEditor,
    block: WorkspaceBlock,
    model: NoteViewModel,
    enabled: Boolean,
    canIndent: Boolean,
    canOutdent: Boolean,
    onIndent: (Boolean) -> Unit,
    moves: Map<JournalMove, JournalSiblingMove?>,
    onMove: (JournalSiblingMove) -> Unit,
) {
    val session = editor.session
    val id = block.id
    val scope = rememberCoroutineScope()
    val calendar = LocalWorkspaceCalendar.current
    val locale = LocalConfiguration.current.locales[0]
    val context = LocalContext.current.applicationContext
    val preferences = remember(context) { JournalToolbarPreferences(context) }
    var toolbar by remember(preferences) { mutableStateOf(preferences.read()) }
    val shortcuts = remember(toolbar) { toolbar.visible }
    var choosingPage by remember(session, id) { mutableStateOf(false) }
    var pageResult by remember(session, id) { mutableStateOf<GraphResult<List<WorkspacePage>>?>(null) }
    var retry by remember(session, id) { mutableLongStateOf(0) }
    var openingJournal by remember(session, id) { mutableStateOf(false) }
    var linkProblem by remember(session, id) { mutableStateOf<Int?>(null) }

    fun insertPage(title: String, target: TextFieldValue?) {
        val inserted = title.isUsableJournalLink() && target != null &&
            editor.controller.insertAtSelection(session, id, "[[$title]]", target)
        if (inserted) {
            linkProblem = null
            choosingPage = false
        } else {
            linkProblem = R.string.journal_link_retry
        }
    }

    fun linkJournal(shortcut: JournalShortcut) {
        if (openingJournal) return
        val date = shortcut.dateFrom(LocalDate.now()) ?: return
        val target = editor.controller.insertionTarget(session, id)
        if (target == null) {
            linkProblem = R.string.journal_link_retry
            return
        }
        linkProblem = null
        openingJournal = true
        scope.launch {
            try {
                when (val result = model.ensureWorkspaceJournal(session, date.toString())) {
                    is GraphResult.Ok -> insertPage(result.value.title, target)
                    is GraphResult.Failed -> linkProblem = R.string.journal_day_link_failed
                }
            } finally {
                openingJournal = false
            }
        }
    }

    LaunchedEffect(session, id, choosingPage, retry) {
        if (choosingPage) pageResult = model.workspacePages(session)
    }

    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    Surface(color = palette.actionBarBackground, contentColor = palette.bodyText, tonalElevation = 0.dp) {
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.divider))
            if (choosingPage) {
                val status = pageResult
                if (status is GraphResult.Ok) {
                    val pages = remember(status.value) {
                        status.value.filter { page -> page.title.isUsableJournalLink() }
                            .sortedWith(compareByDescending<WorkspacePage> { it.journalDate }.thenBy { it.title })
                    }
                    if (pages.isEmpty()) {
                        Text(stringResource(R.string.workspace_no_pages),
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = journalBlockTextStyle())
                    } else {
                        LazyColumn(Modifier.heightIn(max = 144.dp).fillMaxWidth()) {
                            items(pages, key = { it.id }) { page ->
                                Text(
                                    page.calendarTitle(calendar, locale),
                                    Modifier.fillMaxWidth().clickable(enabled = enabled && !openingJournal) {
                                        insertPage(page.title, editor.controller.insertionTarget(session, id))
                                    }
                                        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 12.dp),
                                    style = journalBlockTextStyle(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else if (status is GraphResult.Failed) {
                    TextButton(onClick = { retry++ }) { Text(stringResource(R.string.retry_open)) }
                } else {
                    Text(stringResource(R.string.workspace_loading),
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = journalBlockTextStyle())
                }
            }
            linkProblem?.let { problem ->
                Text(
                    stringResource(problem),
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = if (metrics.mobile) 4.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val canUseTools = enabled && !openingJournal
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (shortcut in shortcuts) when (shortcut) {
                        JournalShortcut.Indent, JournalShortcut.Outdent -> {
                            val indent = shortcut == JournalShortcut.Indent
                            val allowed = if (indent) canIndent else canOutdent
                            JournalToolButton(
                                onClick = { onIndent(indent) },
                                icon = if (indent) R.drawable.journal_indent else R.drawable.journal_outdent,
                                contentDescription = stringResource(shortcut.label),
                                enabled = canUseTools && allowed,
                                height = 44.dp,
                                minWidth = metrics.actionButtonMinWidth,
                                horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                color = palette.toolsText,
                            )
                        }
                        JournalShortcut.MoveUp, JournalShortcut.MoveDown, JournalShortcut.MoveFirst, JournalShortcut.MoveBottom -> {
                            val move = shortcut.move?.let(moves::get)
                            JournalToolButton(
                                onClick = { move?.let(onMove) },
                                label = stringResource(shortcut.label),
                                enabled = canUseTools && move != null,
                                height = 44.dp,
                                minWidth = metrics.actionButtonMinWidth,
                                horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                color = palette.toolsText,
                            )
                        }
                        JournalShortcut.Todo -> {
                            val isTodo = block.taskStatus == "todo"
                            JournalToolButton(
                                onClick = { editor.controller.toggleTodo(session, editor.date, block) },
                                icon = if (isTodo) R.drawable.journal_ok else R.drawable.journal_task,
                                label = stringResource(if (isTodo) R.string.journal_task_clear_todo else R.string.journal_task_mark_todo),
                                enabled = canUseTools,
                                active = isTodo,
                                activeFill = palette.toolsActiveFill,
                                height = 44.dp,
                                horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                color = palette.toolsText,
                            )
                        }
                        JournalShortcut.Page -> JournalToolButton(
                            onClick = {
                                choosingPage = !choosingPage
                                linkProblem = null
                                if (choosingPage) pageResult = null
                            },
                            icon = R.drawable.journal_plus,
                            label = stringResource(if (choosingPage) R.string.cancel else shortcut.label),
                            enabled = canUseTools,
                            active = choosingPage,
                            activeFill = palette.toolsActiveFill,
                            height = 44.dp,
                            horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                            color = palette.toolsText,
                        )
                        JournalShortcut.Today, JournalShortcut.Yesterday, JournalShortcut.Tomorrow -> {
                            JournalToolButton(
                                onClick = { linkJournal(shortcut) },
                                icon = if (shortcut == JournalShortcut.Today) R.drawable.journal_calendar else null,
                                label = stringResource(shortcut.label),
                                enabled = canUseTools,
                                height = 44.dp,
                                horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                color = palette.toolsText,
                            )
                        }
                    }
                }
                JournalToolbarCustomizationButton(toolbar) { changed ->
                    if (changed != toolbar) {
                        toolbar = changed
                        preferences.save(changed)
                        if (JournalShortcut.Page in changed.hidden) choosingPage = false
                    }
                }
            }
        }
    }
}


private fun String.isUsableJournalLink(): Boolean = isNotBlank() && none { it in "[]\r\n" }
