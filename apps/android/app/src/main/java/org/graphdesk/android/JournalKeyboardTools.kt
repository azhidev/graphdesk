package org.graphdesk.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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

    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 1.dp) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (choosingPage) {
                val status = pageResult
                if (status is GraphResult.Ok) {
                    val pages = remember(status.value) {
                        status.value.filter { page -> page.title.isUsableJournalLink() }
                            .sortedWith(compareByDescending<WorkspacePage> { it.journalDate }.thenBy { it.title })
                    }
                    if (pages.isEmpty()) {
                        Text(stringResource(R.string.workspace_no_pages), Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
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
                    Text(stringResource(R.string.workspace_loading), Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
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
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val canUseTools = enabled && !openingJournal
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (shortcut in shortcuts) when (shortcut) {
                        JournalShortcut.Indent, JournalShortcut.Outdent -> {
                            val indent = shortcut == JournalShortcut.Indent
                            val allowed = if (indent) canIndent else canOutdent
                            IconButton(enabled = canUseTools && allowed, onClick = { onIndent(indent) }) {
                                Icon(painterResource(if (indent) R.drawable.outline_indent else R.drawable.outline_outdent),
                                    stringResource(shortcut.label))
                            }
                        }
                        JournalShortcut.MoveUp, JournalShortcut.MoveDown, JournalShortcut.MoveFirst, JournalShortcut.MoveBottom -> {
                            val move = shortcut.move?.let(moves::get)
                            TextButton(onClick = { move?.let(onMove) }, enabled = canUseTools && move != null) {
                                Text(stringResource(shortcut.label))
                            }
                        }
                        JournalShortcut.Todo -> {
                            val isTodo = block.taskStatus == "todo"
                            TextButton(enabled = canUseTools, onClick = { editor.controller.toggleTodo(session, editor.date, block) }) {
                                Text(stringResource(if (isTodo) R.string.journal_task_clear_todo else R.string.journal_task_mark_todo))
                            }
                        }
                        JournalShortcut.Page -> TextButton(enabled = canUseTools, onClick = {
                            choosingPage = !choosingPage
                            linkProblem = null
                            if (choosingPage) pageResult = null
                        }) {
                            Text(stringResource(if (choosingPage) R.string.cancel else shortcut.label))
                        }
                        JournalShortcut.Today, JournalShortcut.Yesterday, JournalShortcut.Tomorrow -> {
                            TextButton(enabled = canUseTools, onClick = { linkJournal(shortcut) }) {
                                Text(stringResource(shortcut.label))
                            }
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
