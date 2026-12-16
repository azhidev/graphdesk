package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspacePage
import java.time.LocalDate

@Composable
internal fun JournalKeyboardTools(
    editor: JournalOutlineEditor,
    block: WorkspaceBlock,
    model: NoteViewModel,
    enabled: Boolean,
    canIndent: Boolean,
    canOutdent: Boolean,
    onIndent: (Boolean) -> Unit,
) {
    val session = editor.session
    val id = block.id
    val scope = rememberCoroutineScope()
    val calendar = LocalWorkspaceCalendar.current
    val locale = LocalConfiguration.current.locales[0]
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

    fun linkJournal(daysAgo: Long) {
        if (openingJournal) return
        val target = editor.controller.insertionTarget(session, id)
        if (target == null) {
            linkProblem = R.string.journal_link_retry
            return
        }
        linkProblem = null
        openingJournal = true
        scope.launch {
            try {
                when (val result = model.ensureWorkspaceJournal(session, LocalDate.now().minusDays(daysAgo).toString())) {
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
                        Text(stringResource(R.string.workspace_no_pages), Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = journalBlockTextStyle())
                    } else {
                        LazyColumn(Modifier.heightIn(max = 144.dp).fillMaxWidth()) {
                            items(pages, key = { it.id }) { page ->
                                Text(
                                    page.calendarTitle(calendar, locale),
                                    Modifier.fillMaxWidth().clickable(enabled = enabled && !openingJournal) {
                                        insertPage(page.title, editor.controller.insertionTarget(session, id))
                                    }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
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
                    Text(stringResource(R.string.workspace_loading), Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = journalBlockTextStyle())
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
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = if (metrics.mobile) 6.dp else 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val canUseTools = enabled && !openingJournal
                val canUseIndent = canUseTools && canIndent
                val canUseOutdent = canUseTools && canOutdent
                JournalToolButton(
                    onClick = { onIndent(true) },
                    icon = R.drawable.journal_indent,
                    contentDescription = stringResource(R.string.journal_indent),
                    enabled = canUseIndent,
                    minWidth = metrics.actionButtonMinWidth,
                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                )
                JournalToolButton(
                    onClick = { onIndent(false) },
                    icon = R.drawable.journal_outdent,
                    contentDescription = stringResource(R.string.journal_outdent),
                    enabled = canUseOutdent,
                    minWidth = metrics.actionButtonMinWidth,
                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                )
                val isTodo = block.taskStatus == "todo"
                JournalToolButton(
                    onClick = { editor.controller.setTodo(session, editor.date, id, enabled = !isTodo) },
                    icon = if (isTodo) R.drawable.journal_ok else R.drawable.journal_task,
                    label = stringResource(R.string.journal_todo),
                    enabled = canUseTools,
                    active = isTodo,
                    activeFill = palette.toolsActiveFill,
                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                )
                JournalToolButton(
                    onClick = {
                        choosingPage = !choosingPage
                        linkProblem = null
                        if (choosingPage) pageResult = null
                    },
                    icon = R.drawable.journal_plus,
                    label = stringResource(if (choosingPage) R.string.cancel else R.string.journal_link_page),
                    enabled = canUseTools,
                    active = choosingPage,
                    activeFill = palette.toolsActiveFill,
                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                )
                JournalToolButton(
                    onClick = { linkJournal(0) },
                    icon = R.drawable.journal_calendar,
                    label = stringResource(R.string.journal_today),
                    enabled = canUseTools,
                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                )
                JournalToolButton(
                    onClick = { linkJournal(1) },
                    label = stringResource(R.string.journal_yesterday),
                    enabled = canUseTools,
                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                )
            }
        }
    }
}


private fun String.isUsableJournalLink(): Boolean = isNotBlank() && none { it in "[]\r\n" }
