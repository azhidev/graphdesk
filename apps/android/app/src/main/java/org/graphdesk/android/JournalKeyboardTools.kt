package org.graphdesk.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.res.painterResource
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
    var choosingPage by remember(session, id) { mutableStateOf(false) }
    var pageResult by remember(session, id) { mutableStateOf<GraphResult<List<WorkspacePage>>?>(null) }
    var retry by remember(session, id) { mutableLongStateOf(0) }
    var openingToday by remember(session, id) { mutableStateOf(false) }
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

    fun linkToday() {
        if (openingToday) return
        val target = editor.controller.insertionTarget(session, id)
        if (target == null) {
            linkProblem = R.string.journal_link_retry
            return
        }
        linkProblem = null
        openingToday = true
        scope.launch {
            try {
                when (val result = model.ensureWorkspaceJournal(session, LocalDate.now().toString())) {
                    is GraphResult.Ok -> insertPage(result.value.title, target)
                    is GraphResult.Failed -> linkProblem = R.string.journal_today_link_failed
                }
            } finally {
                openingToday = false
            }
        }
    }

    LaunchedEffect(session, id, choosingPage, retry) {
        if (choosingPage) pageResult = model.workspacePages(session)
    }

    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 1.dp) {
        Column(Modifier.fillMaxWidth()) {
            if (choosingPage) {
                val status = pageResult
                if (status is GraphResult.Ok) {
                    val pages = remember(status.value) {
                        status.value.filter { page -> page.title.isUsableJournalLink() }
                            .sortedWith(compareBy<WorkspacePage> { it.journalDate != null }.thenBy { it.title })
                    }
                    if (pages.isEmpty()) {
                        Text(stringResource(R.string.workspace_no_pages), Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    } else {
                        LazyColumn(Modifier.heightIn(max = 144.dp).fillMaxWidth()) {
                            items(pages, key = { it.id }) { page ->
                                Text(
                                    page.title,
                                    Modifier.fillMaxWidth().clickable(enabled = enabled && !openingToday) {
                                        insertPage(page.title, editor.controller.insertionTarget(session, id))
                                    }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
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
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val canUseTools = enabled && !openingToday
                IconButton(enabled = canUseTools && canIndent, onClick = { onIndent(true) }) {
                    Icon(painterResource(R.drawable.outline_indent), stringResource(R.string.journal_indent))
                }
                IconButton(enabled = canUseTools && canOutdent, onClick = { onIndent(false) }) {
                    Icon(painterResource(R.drawable.outline_outdent), stringResource(R.string.journal_outdent))
                }
                val isTodo = block.taskStatus == "todo"
                TextButton(
                    enabled = canUseTools,
                    onClick = { editor.controller.setTodo(session, editor.date, id, enabled = !isTodo) },
                ) {
                    Text(if (isTodo) "✓ Todo" else "Todo")
                }
                TextButton(enabled = canUseTools, onClick = {
                    choosingPage = !choosingPage
                    linkProblem = null
                    if (choosingPage) pageResult = null
                }) {
                    Text(stringResource(if (choosingPage) R.string.cancel else R.string.journal_link_page))
                }
                TextButton(enabled = canUseTools, onClick = ::linkToday) {
                    Text(stringResource(R.string.journal_today))
                }
            }
        }
    }
}


private fun String.isUsableJournalLink(): Boolean = isNotBlank() && none { it in "[]\r\n" }
