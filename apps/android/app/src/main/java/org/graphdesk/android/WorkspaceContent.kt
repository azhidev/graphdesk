package org.graphdesk.android

import android.icu.text.DateFormat
import android.icu.util.TimeZone
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.graphdesk.ffi.JournalBlockAction
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date

@Composable
internal fun JournalScreen(
    editor: NoteEditor,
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
    val session = editor.key.sessionId
    val recoveredDraftRevision by remember(model, session) {
        model.journal.state.map { it?.takeIf { state -> state.session == session }?.let { state -> state.revision } }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(null)
    val date = today
    val locale = LocalConfiguration.current.locales[0]
    val dateLabel = remember(date, locale) { journalDateLabel(date, locale) }
    var retry by remember { mutableLongStateOf(0L) }
    var result by remember(session, date) { mutableStateOf<GraphResult<WorkspaceOutline?>?>(null) }
    val refresh by remember(model, session) { model.journalEdits.refreshes(session) }.collectAsStateWithLifecycle(null)
    LaunchedEffect(session, date, refresh?.structure) {
        refresh?.structure?.outline?.takeIf { it.page.journalDate == date.toString() && result is GraphResult.Ok }?.let {
            result = GraphResult.Ok(it)
        }
    }
    LaunchedEffect(session, date, recoveredDraftRevision, refresh?.revision, retry) {
        val loaded = model.workspaceJournal(session, date.toString())
        if (loaded is GraphResult.Ok || result !is GraphResult.Ok) result = loaded
    }

    val outline = (result as? GraphResult.Ok)?.value
    val blockEditor = if (refresh?.ready == true && result is GraphResult.Ok)
        JournalOutlineEditor(model.journalEdits, session, date.toString(), outline?.page?.id) else null
    OutlineView(
        outline?.blocks.orEmpty(), onOpenPage, blockEditor,
        header = {
            Column {
                Text(
                    dateLabel, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                JournalEditRecovery(session, model.journalEdits, onOpenPage)
                JournalDraftRecovery(editor, model, locale)
                if (result !is GraphResult.Ok) WorkspaceLoadStatus(result, onRetry = { retry++ })
            }
        },
    )
}

@Composable
private fun JournalDraftRecovery(editor: NoteEditor, model: NoteViewModel, locale: java.util.Locale) {
    val session = editor.key.sessionId
    val state by model.journal.state.collectAsStateWithLifecycle()
    val journal = state?.takeIf { it.session == session }
    val draft = journal?.draft
    if (draft == null && journal?.loadedDrafts.isNullOrEmpty() && journal?.recoveryProblem == null) return
    var expanded by rememberSaveable(session) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(R.string.journal_drafts))
    }
    if (!expanded) return
    var confirmDiscard by remember { mutableStateOf(false) }
    if (confirmDiscard && draft != null && journal.work == null) {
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
        if (draft != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                JournalTextBox(
                    value = draft.value,
                    onValueChange = { model.journal.edit(session, draft.date, it) },
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.journal_capture),
                    placeholder = true,
                    enabled = journal.ready && journal.work != JournalSession.Work.Loading,
                    readOnly = draft.sealedForRetry || journal?.work == JournalSession.Work.Discarding,
                    onNext = { if (draft.canAdd) model.addJournalBlock(editor.key) },
                )
                TextButton(
                    onClick = { model.addJournalBlock(editor.key) },
                    enabled = journal.work == null && draft.canAdd,
                ) {
                    Text(stringResource(if (draft.sealedForRetry) R.string.retry_save else R.string.save))
                }
            }
        }
        val status = when {
            journal?.work == JournalSession.Work.Adding -> R.string.saving
            draft?.problem == GraphProblem.Conflict -> R.string.journal_recovery_conflict
            draft?.problem != null -> R.string.journal_save_failed
            journal?.recoveryProblem != null -> R.string.journal_recovery_failed
            draft?.saved != null -> R.string.journal_draft_saved
            else -> null
        }
        if (status != null) {
            Text(
                stringResource(status),
                color = if (draft?.problem != null || journal?.recoveryProblem != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (draft?.problem != null || journal?.recoveryProblem != null)
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
            )
        }
        if (draft != null) {
            if (journal?.recoveryProblem != null && draft.needsCapture) {
                TextButton(onClick = { model.journal.capture(session) }) { Text(stringResource(R.string.recovery_retry)) }
            }
            TextButton(onClick = { confirmDiscard = true }, enabled = journal.work == null) {
                Text(stringResource(R.string.time_discard))
            }
        } else if (journal?.work == null && journal?.recoveryProblem != null) {
            TextButton(onClick = { model.journal.load(session) }) { Text(stringResource(R.string.recovery_retry)) }
        }
    }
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
    val refresh by remember(model, session) { model.journalEdits.refreshes(session) }.collectAsStateWithLifecycle(null)
    LaunchedEffect(session, page, refresh?.structure) {
        refresh?.structure?.outline?.takeIf { it.page.id == page && result is GraphResult.Ok }?.let {
            result = GraphResult.Ok(it)
        }
    }
    LaunchedEffect(session, page, refresh?.revision, retry) {
        val loaded = model.workspacePage(session, page)
        if (loaded is GraphResult.Ok || result !is GraphResult.Ok) result = loaded
    }
    val outline = (result as? GraphResult.Ok)?.value
    val blockEditor = outline?.page?.journalDate?.takeIf { refresh?.ready == true }?.let { date ->
        JournalOutlineEditor(model.journalEdits, session, date, page)
    }
    OutlineView(outline?.blocks.orEmpty(), onOpenPage, blockEditor, header = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.workspace_back)) }
            if (outline != null) {
                WorkspaceHeading(outline.page.title)
                if (outline.blocks.isEmpty() && blockEditor == null) Text(stringResource(R.string.workspace_empty_page))
            } else WorkspaceLoadStatus(result, onRetry = { retry++ })
        }
    })
}

private data class OutlineRow(
    val block: WorkspaceBlock, val depth: Int, val hasChildren: Boolean, val canMoveUp: Boolean, val canMoveDown: Boolean,
)

@Composable
private fun OutlineView(
    blocks: List<WorkspaceBlock>,
    onOpenPage: (String) -> Unit,
    editor: JournalOutlineEditor?,
    header: @Composable () -> Unit,
) {
    LaunchedEffect(editor?.session, editor?.pageId, blocks) {
        if (editor?.pageId != null) editor.controller.observeOutline(editor.session, editor.pageId, blocks)
    }
    DisposableEffect(editor?.session, editor?.date) {
        onDispose { if (editor != null) editor.controller.leaveLine(editor.session, editor.date) }
    }
    val readyBlock = remember(blocks) {
        blocks.lastOrNull { it.parentId == null }
            ?.takeIf { it.content.isEmpty() && blocks.none { block -> block.parentId == it.id } }
    }
    var collapsed by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val focusFlow = remember(editor?.controller, editor?.session) { editor?.controller?.focusChanges(editor.session) }
    val focused = focusFlow?.collectAsStateWithLifecycle(null)?.value
    val ancestors = remember(blocks, focused) {
        val byId = blocks.associateBy { it.id }
        generateSequence(focused?.let { byId[it]?.parentId }) { byId[it]?.parentId }.toSet()
    }
    LaunchedEffect(ancestors) {
        if (collapsed.any { it in ancestors }) collapsed = ArrayList(collapsed.filterNot { it in ancestors })
    }
    val rows = remember(blocks, collapsed, ancestors) {
        val siblings = blocks.groupBy { it.parentId }
        val indexes = siblings.values.flatMap { group -> group.mapIndexed { index, block -> block.id to (index to group.lastIndex) } }.toMap()
        val stack = ArrayDeque<Pair<WorkspaceBlock, Int>>()
        siblings[null].orEmpty().asReversed().forEach { stack.addLast(it to 0) }
        buildList {
            while (stack.isNotEmpty()) {
                val (block, depth) = stack.removeLast()
                val children = siblings[block.id].orEmpty()
                val (index, lastIndex) = indexes.getValue(block.id)
                add(OutlineRow(block, depth, children.isNotEmpty(), index > 0, index < lastIndex))
                if (block.id !in collapsed || block.id in ancestors) children.asReversed().forEach { stack.addLast(it to depth + 1) }
            }
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(focused, rows.any { it.block.id == focused }) {
        val index = rows.indexOfFirst { it.block.id == focused }
        if (index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.key == focused }) list.scrollToItem(index + 1)
    }
    val linkColor = MaterialTheme.colorScheme.primary
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item("heading") { header() }
        items(rows, key = { it.block.id }) { row ->
            val block = row.block
            val isCollapsed = block.id in collapsed
            Row(
                Modifier.fillMaxWidth().padding(start = (row.depth.coerceAtMost(5) * 13).dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val rowFlow = remember(editor?.controller, editor?.session, block.id) {
                    editor?.controller?.rowState(editor.session, block.id)
                }
                val state = rowFlow?.collectAsStateWithLifecycle(null)?.value
                val edit = state?.edit
                val isReadyLine = editor != null && readyBlock?.id == block.id
                var showActions by remember { mutableStateOf(false) }
                if (editor == null) {
                    Text("•", Modifier.padding(top = 9.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    JournalBlockMenu(editor, row, state, showActions, { showActions = it })
                }
                if (editor != null && state?.focused == true && edit != null) {
                    EditingJournalBlock(
                        editor, block.id, edit, state,
                        readyLine = isReadyLine,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    val editLabel = stringResource(R.string.journal_edit_block)
                    val blockModifier = if (editor == null) Modifier else Modifier.heightIn(min = 44.dp)
                        .combinedClickable(
                            onClickLabel = editLabel,
                            onLongClickLabel = stringResource(R.string.journal_block_actions),
                            onLongClick = { showActions = true },
                            onClick = {
                                editor.pageId?.let { editor.controller.begin(editor.session, it, editor.date, block) }
                            },
                        )
                    Column(Modifier.weight(1f).then(blockModifier), verticalArrangement = Arrangement.Center) {
                        val style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                        val content = edit?.value?.text ?: block.content
                        if (isReadyLine && content.isEmpty()) {
                            Text(stringResource(R.string.journal_capture), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else if (block.links.isEmpty() || content != block.content) Text(content, style = style)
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
                        else if (state?.problem != null) {
                            Text(stringResource(R.string.journal_structure_failed), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (row.hasChildren) {
                    val description = stringResource(if (isCollapsed) R.string.workspace_expand_block else R.string.workspace_collapse_block)
                    TextButton(
                        onClick = {
                            if (!isCollapsed && block.id in ancestors && editor != null) editor.controller.exit(editor.session)
                            collapsed = ArrayList(if (isCollapsed) collapsed - block.id else collapsed + block.id)
                        },
                        modifier = Modifier.semantics { contentDescription = description },
                    ) { Text(if (isCollapsed) "+" else "−") }
                }
            }
        }
        if (editor != null && readyBlock == null) {
            item("journal-ready-line") { JournalReadyLine(editor) }
        }
    }
}

@Composable
private fun JournalReadyLine(editor: JournalOutlineEditor) {
    val line by remember(editor.controller, editor.session, editor.date) {
        editor.controller.lineState(editor.session, editor.date)
    }.collectAsStateWithLifecycle(null)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp)
                .clickable(enabled = line == null || line?.problem != null) {
                    editor.controller.startLine(editor.session, editor.date)
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("•", color = color, modifier = Modifier.padding(horizontal = 8.dp))
            Text(stringResource(R.string.journal_capture), color = color, style = MaterialTheme.typography.bodyLarge)
        }
        if (line?.problem != null) {
            Text(stringResource(R.string.journal_start_failed), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun JournalBlockMenu(
    editor: JournalOutlineEditor,
    row: OutlineRow,
    state: JournalRowState?,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
) {
    val label = stringResource(R.string.journal_block_actions)
    val canChange = state?.structuring != true && state?.edit?.let {
        it.saveProblem != null || it.recoveryProblem != null || it.discarding
    } != true
    Box {
        Box(
            Modifier.heightIn(min = 44.dp).combinedClickable(
                onClick = { onExpanded(true) },
                onLongClick = { onExpanded(true) },
                onLongClickLabel = label,
            ).padding(horizontal = 8.dp).semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpanded(false) }) {
            val perform: (JournalBlockAction) -> Unit = {
                onExpanded(false)
                editor.controller.changeStructure(editor.session, row.block.id, it, editor.date)
            }
            JournalBlockMenuItem(R.string.journal_indent, canChange && row.canMoveUp) { perform(JournalBlockAction.INDENT) }
            JournalBlockMenuItem(R.string.journal_outdent, canChange && row.block.parentId != null) { perform(JournalBlockAction.OUTDENT) }
            JournalBlockMenuItem(R.string.journal_move_up, canChange && row.canMoveUp) { perform(JournalBlockAction.MOVE_UP) }
            JournalBlockMenuItem(R.string.journal_move_down, canChange && row.canMoveDown) { perform(JournalBlockAction.MOVE_DOWN) }
            JournalBlockMenuItem(R.string.journal_insert_after, canChange) { perform(JournalBlockAction.INSERT_AFTER) }
        }
    }
}

@Composable
private fun JournalBlockMenuItem(label: Int, enabled: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, enabled = enabled, onClick = onClick)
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
