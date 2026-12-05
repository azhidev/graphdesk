package org.graphdesk.android

import android.icu.text.DateFormat
import android.icu.util.TimeZone
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date

@Composable
internal fun JournalScreen(
    editor: NoteEditor,
    journal: JournalSession?,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
) {
    var today by remember { mutableStateOf(LocalDate.now()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                today = LocalDate.now()
                delay(30_000)
            }
        }
    }
    val draft = journal?.draft
    val date = draft?.date ?: today
    val session = editor.key.sessionId
    val locale = LocalConfiguration.current.locales[0]
    val dateLabel = remember(date, locale) { journalDateLabel(date, locale) }
    var retry by remember { mutableLongStateOf(0L) }
    var result by remember(session, date) { mutableStateOf<GraphResult<WorkspaceOutline?>?>(null) }
    val blockEditState by model.journalEdits.state.collectAsStateWithLifecycle()
    val edits = blockEditState?.takeIf { it.session == session }
    LaunchedEffect(session, date, journal?.revision, edits?.revision, retry) {
        result = model.workspaceJournal(session, date.toString())
    }

    var confirmDiscard by remember { mutableStateOf(false) }
    if (confirmDiscard && draft != null && journal?.work == null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.journal_discard_title)) },
            text = { Text(stringResource(
                if (draft.sealedForRetry) R.string.journal_discard_detail else R.string.journal_discard_draft_detail,
            )) },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    model.journal.discard(session)
                    confirmDiscard = false
                }) { Text(stringResource(R.string.time_discard)) }
            },
        )
    }

    val outline = (result as? GraphResult.Ok)?.value
    val blockEditor = if (edits?.ready == true && outline?.page?.journalDate != null)
        JournalOutlineEditor(model.journalEdits, edits, outline.page) else null
    OutlineView(
        outline?.blocks.orEmpty(), onOpenPage, blockEditor,
        header = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WorkspaceHeading(stringResource(if (date == today) R.string.journal_today else R.string.journal))
                Text(dateLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                JournalEditRecovery(edits, model.journalEdits, onOpenPage)
                if (draft == null) {
                    for (pending in journal?.loadedDrafts.orEmpty()) {
                        val label = remember(pending.date, locale) { journalDateLabel(LocalDate.parse(pending.date), locale) }
                        Column {
                            Text(
                                pending.content, maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            )
                            TextButton(
                                enabled = journal?.work == null,
                                onClick = { model.journal.resume(session, pending.id) },
                            ) {
                                Text(stringResource(
                                    if (pending.conflict) R.string.journal_review_draft else R.string.journal_resume_draft, label,
                                ))
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft?.value ?: TextFieldValue(),
                        onValueChange = { model.journal.edit(session, date, it) },
                        modifier = Modifier.weight(1f),
                        label = { Text(stringResource(R.string.journal_capture)) },
                        enabled = journal?.ready == true && journal.work != JournalSession.Work.Loading,
                        readOnly = draft?.sealedForRetry == true || journal?.work == JournalSession.Work.Discarding,
                        maxLines = 4,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    )
                    Button(
                        onClick = { model.addJournalBlock(editor.key) },
                        enabled = journal?.work == null && draft?.canAdd == true,
                    ) {
                        Text(stringResource(if (draft?.sealedForRetry == true) R.string.retry_save else R.string.journal_add))
                    }
                }
                val status = when {
                    journal?.work == JournalSession.Work.Adding -> R.string.saving
                    journal?.work == JournalSession.Work.Capturing -> R.string.journal_capturing_draft
                    draft?.problem == GraphProblem.Conflict -> R.string.journal_recovery_conflict
                    draft?.problem != null -> R.string.journal_save_failed
                    journal?.recoveryProblem != null -> R.string.journal_recovery_failed
                    draft?.saved != null && !draft.needsCapture -> R.string.journal_draft_saved
                    else -> null
                }
                if (status != null) {
                    Text(
                        stringResource(status),
                        color = if (draft?.problem != null || journal?.recoveryProblem != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (journal?.work == null && draft != null) {
                    if (journal?.recoveryProblem != null && draft.needsCapture) {
                        TextButton(onClick = { model.journal.capture(session) }) { Text(stringResource(R.string.recovery_retry)) }
                    }
                    TextButton(onClick = { confirmDiscard = true }) { Text(stringResource(R.string.time_discard)) }
                } else if (journal?.work == null && journal?.recoveryProblem != null) {
                    TextButton(onClick = { model.journal.load(session) }) { Text(stringResource(R.string.recovery_retry)) }
                }
                when (val loaded = result) {
                    is GraphResult.Ok -> if (loaded.value?.blocks.isNullOrEmpty()) {
                        Text(stringResource(R.string.journal_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> WorkspaceLoadStatus(loaded, onRetry = { retry++ })
                }
            }
        },
    )
}

private fun journalDateLabel(date: LocalDate, locale: java.util.Locale): String =
    DateFormat.getInstanceForSkeleton("EEEEyMMMMd", locale).apply {
        timeZone = TimeZone.GMT_ZONE
    }.format(Date.from(date.atStartOfDay(ZoneOffset.UTC).toInstant()))

@Composable
internal fun WorkspacePagesScreen(
    session: SessionId,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var retry by remember { mutableLongStateOf(0L) }
    var result by remember(session) { mutableStateOf<GraphResult<List<WorkspacePage>>?>(null) }
    LaunchedEffect(session, retry) { result = model.workspacePages(session) }
    val pages = remember(query, result) {
        (result as? GraphResult.Ok)?.value.orEmpty().filter {
            it.title.contains(query.trim(), ignoreCase = true) || it.journalDate?.contains(query.trim()) == true
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("heading") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WorkspaceHeading(stringResource(R.string.workspace_pages))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.workspace_search_pages)) },
                    singleLine = true,
                )
                when (val loaded = result) {
                    is GraphResult.Ok -> if (pages.isEmpty()) Text(stringResource(R.string.workspace_no_pages))
                    else -> WorkspaceLoadStatus(loaded, onRetry = { retry++ })
                }
            }
        }
        items(pages, key = { it.id }) { page ->
            TextButton(onClick = { onOpenPage(page.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(page.title, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
                    page.journalDate?.takeUnless { it == page.title }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkspacePageScreen(
    session: SessionId,
    page: String,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
    onBack: () -> Unit,
) {
    var retry by remember { mutableLongStateOf(0L) }
    var result by remember(session, page) { mutableStateOf<GraphResult<WorkspaceOutline>?>(null) }
    val blockEditState by model.journalEdits.state.collectAsStateWithLifecycle()
    val edits = blockEditState?.takeIf { it.session == session }
    LaunchedEffect(session, page, edits?.revision, retry) { result = model.workspacePage(session, page) }
    val outline = (result as? GraphResult.Ok)?.value
    val blockEditor = if (edits?.ready == true && outline?.page?.journalDate != null)
        JournalOutlineEditor(model.journalEdits, edits, outline.page) else null
    OutlineView(outline?.blocks.orEmpty(), onOpenPage, blockEditor, header = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.workspace_back)) }
            if (outline != null) {
                WorkspaceHeading(outline.page.title)
                if (outline.blocks.isEmpty()) Text(stringResource(R.string.workspace_empty_page))
            } else WorkspaceLoadStatus(result, onRetry = { retry++ })
        }
    })
}

private data class OutlineRow(val block: WorkspaceBlock, val depth: Int, val hasChildren: Boolean)

@Composable
private fun OutlineView(
    blocks: List<WorkspaceBlock>,
    onOpenPage: (String) -> Unit,
    editor: JournalOutlineEditor?,
    header: @Composable () -> Unit,
) {
    LaunchedEffect(editor?.state?.session, editor?.page?.id, blocks) {
        if (editor != null) editor.controller.observeOutline(editor.state.session, editor.page.id, blocks)
    }
    var collapsed by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val rows = remember(blocks, collapsed) {
        val siblings = blocks.groupBy { it.parentId }
        val stack = ArrayDeque<Pair<WorkspaceBlock, Int>>()
        siblings[null].orEmpty().asReversed().forEach { stack.addLast(it to 0) }
        buildList {
            while (stack.isNotEmpty()) {
                val (block, depth) = stack.removeLast()
                val children = siblings[block.id].orEmpty()
                add(OutlineRow(block, depth, children.isNotEmpty()))
                if (block.id !in collapsed) children.asReversed().forEach { stack.addLast(it to depth + 1) }
            }
        }
    }
    val linkColor = MaterialTheme.colorScheme.primary
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item("heading") { header() }
        items(rows, key = { it.block.id }) { row ->
            val block = row.block
            val isCollapsed = block.id in collapsed
            Row(
                Modifier.fillMaxWidth().padding(start = (row.depth.coerceAtMost(5) * 13).dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                val edit = editor?.state?.edits?.get(block.id)
                if (editor != null && editor.state.focus == block.id && edit != null) {
                    EditingJournalBlock(editor, block.id, edit, Modifier.weight(1f))
                } else {
                    val editLabel = stringResource(R.string.journal_edit_block)
                    val blockModifier = if (editor == null) Modifier else Modifier.heightIn(min = 44.dp)
                        .clickable(onClickLabel = editLabel) {
                            editor.controller.begin(editor.state.session, editor.page.id, checkNotNull(editor.page.journalDate), block)
                        }
                    Column(Modifier.weight(1f).then(blockModifier), verticalArrangement = Arrangement.Center) {
                        val style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                        val content = edit?.value?.text ?: block.content
                        if (block.links.isEmpty() || content != block.content) Text(content, style = style)
                        else Text(
                            buildAnnotatedString {
                                append(content)
                                for (link in block.links) addLink(
                                    LinkAnnotation.Clickable(
                                        tag = link.pageId,
                                        styles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                                        linkInteractionListener = { onOpenPage(link.pageId) },
                                    ),
                                    link.startUtf16.toInt(), link.endUtf16.toInt(),
                                )
                            },
                            style = style,
                        )
                        if (edit != null && (edit.saveProblem != null || edit.recoveryProblem != null)) JournalEditProblem(edit)
                    }
                }
                if (row.hasChildren) {
                    val description = stringResource(if (isCollapsed) R.string.workspace_expand_block else R.string.workspace_collapse_block)
                    TextButton(
                        onClick = {
                            collapsed = ArrayList(if (isCollapsed) collapsed - block.id else collapsed + block.id)
                        },
                        modifier = Modifier.semantics { contentDescription = description },
                    ) { Text(if (isCollapsed) "+" else "−") }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceLoadStatus(result: GraphResult<*>?, onRetry: () -> Unit) {
    if (result == null) Text(stringResource(R.string.workspace_loading))
    else if (result is GraphResult.Failed) {
        Text(stringResource(R.string.workspace_load_failed), color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onRetry) { Text(stringResource(R.string.retry_open)) }
    }
}

@Composable
internal fun WorkspaceHeading(label: String) {
    Text(label, style = MaterialTheme.typography.headlineMedium.copy(textDirection = TextDirection.Content),
        modifier = Modifier.semantics { heading() })
}
