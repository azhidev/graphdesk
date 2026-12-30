package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.graphdesk.ffi.JournalTaskPriority
import org.graphdesk.ffi.JournalTaskState
import org.graphdesk.ffi.TaskDateBasis
import org.graphdesk.ffi.TaskItem
import org.graphdesk.ffi.TaskPriorityFilter
import org.graphdesk.ffi.TaskQuery
import org.graphdesk.ffi.TaskStatusFilter

private sealed interface TaskAction {
    data object Edit : TaskAction
    data object Toggle : TaskAction
    data class Priority(val value: JournalTaskPriority?) : TaskAction
}

private val TaskPriorityFilter.label: Int get() = when (this) {
    TaskPriorityFilter.ANY -> R.string.tasks_all
    TaskPriorityFilter.A -> R.string.tasks_high
    TaskPriorityFilter.B -> R.string.tasks_medium
    TaskPriorityFilter.C -> R.string.tasks_low
    TaskPriorityFilter.UNSET -> R.string.tasks_unset
}

private val JournalTaskPriority?.filter: TaskPriorityFilter get() = when (this) {
    JournalTaskPriority.HIGH -> TaskPriorityFilter.A
    JournalTaskPriority.MEDIUM -> TaskPriorityFilter.B
    JournalTaskPriority.LOW -> TaskPriorityFilter.C
    null -> TaskPriorityFilter.UNSET
}

private fun JournalBlockEditState.available(id: String): Boolean =
    ready && !loading && recoveryProblem == null && focus == null &&
        !blocksGraphChange && !locksInput(id) && removingId == null &&
        recovered.none { it.base.id.value == id } &&
        edits[id]?.let { it.awaitingOutline && !it.dirty && it.pending == null &&
            !it.discarding && it.saveProblem == null && it.recoveryProblem == null } != false

@Composable
internal fun TasksScreen(
    session: SessionId,
    model: NoteViewModel,
    enabled: Boolean = true,
    onOpenBlock: (String, String) -> Unit,
) {
    rememberSaveableStateHolder().SaveableStateProvider(session.value) {
        var status by rememberSaveable { mutableStateOf(TaskStatusFilter.OPEN) }
        var priority by rememberSaveable { mutableStateOf(TaskPriorityFilter.ANY) }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                key(model, session, status, priority) {
                    TaskList(session, model, status, priority, { status = it }, { priority = it }, enabled, onOpenBlock)
                }
            }
            if (enabled) JournalTaskFeedback(session, model.journalEdits)
        }
    }
}

@Composable
private fun TaskList(
    session: SessionId,
    model: NoteViewModel,
    status: TaskStatusFilter,
    priority: TaskPriorityFilter,
    setStatus: (TaskStatusFilter) -> Unit,
    setPriority: (TaskPriorityFilter) -> Unit,
    enabled: Boolean,
    onOpenBlock: (String, String) -> Unit,
) {
    val editor = model.journalEdits
    val enabledNow by rememberUpdatedState(enabled)
    val current by editor.state.collectAsStateWithLifecycle()
    val state = current?.takeIf { it.session == session }
    val pages by model.pagesRevision.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyList<TaskItem>()) }
    var cursor by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableStateOf<Pair<Long?, Long>?>(null) }
    var request by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf<GraphProblem?>(null) }
    var notice by remember { mutableStateOf<GraphProblem?>(null) }
    var preparing by remember { mutableStateOf<String?>(null) }
    var active by remember { mutableStateOf<String?>(null) }
    val revision = state?.revision to pages
    val frozen = active != null || preparing != null
    val outdated = version != revision
    val idle = enabled && !frozen && !outdated && !loading && state?.structureTarget == null

    LaunchedEffect(revision, request, frozen) {
        if (frozen || (!outdated && !loading)) return@LaunchedEffect
        val after = if (outdated) null else cursor
        loading = true
        failure = null
        val query = TaskQuery(status, priority, null, 50u, after)
        val result = model.workspaceTasks(session, query)
        ensureActive()
        if (active != null || preparing != null) return@LaunchedEffect
        if (model.pagesRevision.value != revision.second ||
            editor.state.value?.takeIf { it.session == session }?.revision != revision.first) return@LaunchedEffect
        version = revision
        if (after == null) {
            rows = emptyList()
            cursor = null
        }
        when (result) {
            is GraphResult.Failed -> failure = result.problem
            is GraphResult.Ok -> {
                rows = (rows + result.value.items).distinctBy { it.id.value }
                cursor = result.value.nextCursor
            }
        }
        loading = false
    }

    fun act(item: TaskItem, action: TaskAction) {
        val id = item.id.value
        val lease = editor.state.value
        if (!enabledNow || !idle || preparing != null || active != null || loading ||
            lease == null || lease !== state || !lease.available(id) ||
            model.pagesRevision.value != revision.second || item !in rows) {
            notice = GraphProblem.InUse
            return
        }
        preparing = id
        notice = null
        scope.launch {
            try {
                val result = model.workspacePage(session, item.pageId.value)
                ensureActive()
                if (!enabledNow) return@launch
                if (result is GraphResult.Failed) {
                    notice = result.problem
                    return@launch
                }
                val outline = (result as GraphResult.Ok).value
                val page = outline.page
                val block = outline.blocks.singleOrNull { it.id == id }
                if (editor.state.value !== lease || model.pagesRevision.value != revision.second ||
                    page.id != item.pageId.value || page.journalDate != item.journalDate ||
                    block == null || block.content != item.content || block.taskStatus != item.taskStatus ||
                    block.taskPriority != item.priority || block.taskStatus !in listOf("todo", "done") ||
                    (lease.edits[id]?.base?.revision ?: block.revision) > block.revision) {
                    notice = GraphProblem.Conflict
                    version = null
                    return@launch
                }

                editor.observeOutline(session, page.id, outline.blocks)
                if (editor.state.value?.edits?.containsKey(id) != false) {
                    notice = GraphProblem.InUse
                    return@launch
                }
                val date = page.editScope
                when (action) {
                    TaskAction.Edit -> {
                        editor.begin(session, page.id, date, block)
                        if (editor.state.value?.focus == id) active = id
                        else notice = GraphProblem.InUse
                    }
                    TaskAction.Toggle -> editor.setTaskState(
                        session, date, block,
                        if (item.taskStatus == "done") JournalTaskState.TODO else JournalTaskState.DONE,
                    )
                    is TaskAction.Priority -> if (action.value != block.taskPriority) {
                        editor.setTaskPriority(session, date, id, action.value)
                    }
                }
            } finally {
                preparing = null
            }
        }
    }

    LaunchedEffect(state?.focus, active) {
        if (editor.state.value?.focus != active) active = null
    }
    DisposableEffect(editor, session, enabled) {
        onDispose {
            if (enabled) {
                active?.let { editor.exit(session, it) }
                active = null
            }
        }
    }
    BackHandler(enabled && active != null) { active?.let { editor.exit(session, it) } }

    Column(Modifier.fillMaxSize().padding(horizontal = WorkspaceDesign.gutter)) {
        val problem = notice ?: state?.structureProblem?.second
        if (problem != null) {
            Text(stringResource(problem.messageResource()), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = {
                notice = null
                version = null
                request++
            }, enabled = enabled && !frozen && !loading) { Text(stringResource(R.string.tasks_reload)) }
        }
        if (loading || preparing != null || state?.structureTarget != null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        LazyColumn(contentPadding = PaddingValues(vertical = WorkspaceDesign.gutter)) {
            item {
                WorkspaceHeading(stringResource(R.string.tasks_title))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in TaskStatusFilter.entries) {
                        val label = when (option) {
                            TaskStatusFilter.OPEN -> R.string.tasks_open
                            TaskStatusFilter.COMPLETED -> R.string.tasks_completed
                            TaskStatusFilter.ALL -> R.string.tasks_all
                        }
                        FilterChip(status == option, { setStatus(option) },
                            label = { Text(stringResource(label)) }, enabled = enabled && !frozen)
                    }
                }
                TaskMenu(priority.label, TaskPriorityFilter.entries, enabled && !frozen, { it.label }, setPriority)
                if (enabled) JournalEditRecovery(session, editor) { page ->
                    onOpenBlock(page, "")
                }
            }
            items(rows, key = { it.id.value }) { item ->
                val id = item.id.value
                val edit = state?.edits?.get(id)
                val enabled = idle && state?.available(id) == true
                val editing = enabledNow && active == id && state?.focus == id
                TaskRow(item, enabled, idle && state != null, { act(item, it) },
                    {
                        if (enabledNow && idle && active == null && preparing == null && !loading &&
                            state != null && editor.state.value === state &&
                            model.pagesRevision.value == revision.second && item in rows) {
                            onOpenBlock(item.pageId.value, id)
                        }
                    }) {
                    if (editing && edit != null) {
                        TaskField(session, editor, id, edit, state?.locksInput(id) != false)
                    } else {
                        val text = edit?.value?.text ?: item.content
                        Text(text.ifBlank { stringResource(R.string.tasks_blank) },
                            Modifier.fillMaxWidth().heightIn(min = WorkspaceDesign.touch)
                                .clickable(enabled = enabled, onClickLabel = stringResource(R.string.tasks_edit)) {
                                    act(item, TaskAction.Edit)
                                }.padding(vertical = 12.dp),
                            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                                .forUserContent(text))
                    }
                    val error = edit?.saveProblem ?: edit?.recoveryProblem
                    if (error != null) Text(stringResource(error.messageResource()), color = MaterialTheme.colorScheme.error)
                    if (!editing && edit != null && error == null &&
                        (edit.dirty || edit.pending != null || edit.discarding)) {
                        WorkspaceHint(stringResource(R.string.tasks_busy))
                    }
                }
                HorizontalDivider()
            }
            item {
                val error = failure
                if (error != null) {
                    Text(stringResource(error.messageResource()), color = MaterialTheme.colorScheme.error)
                    TextButton({
                        loading = true
                        request++
                    }, enabled = idle) { Text(stringResource(R.string.retry_open)) }
                } else if (cursor != null) {
                    TextButton({
                        loading = true
                        request++
                    }, enabled = idle) { Text(stringResource(R.string.tasks_more)) }
                } else if (rows.isEmpty() && !loading) {
                    WorkspaceHint(stringResource(R.string.tasks_empty))
                }
            }
        }
    }
}

@Composable
private fun <T> TaskMenu(
    label: Int, choices: List<T>, enabled: Boolean, title: (T) -> Int, select: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton({ expanded = true }, enabled = enabled) {
            Text(stringResource(R.string.tasks_priority, stringResource(label)))
        }
        DropdownMenu(expanded && enabled, { expanded = false }) {
            for (choice in choices) DropdownMenuItem(
                text = { Text(stringResource(title(choice))) },
                onClick = {
                    expanded = false
                    select(choice)
                },
            )
        }
    }
}

@Composable
private fun TaskRow(
    item: TaskItem, enabled: Boolean, canOpen: Boolean, act: (TaskAction) -> Unit,
    open: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    val done = item.taskStatus == "done"
    val toggle = stringResource(if (done) R.string.tasks_reopen else R.string.tasks_complete)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Checkbox(done, { act(TaskAction.Toggle) }, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = toggle })
        Column(Modifier.weight(1f)) {
            content()
            val basis = when (item.basis) {
                TaskDateBasis.JOURNAL_DATE -> R.string.tasks_journal
                TaskDateBasis.TODO_CONVERSION_DATE -> R.string.tasks_conversion
                TaskDateBasis.BLOCK_CREATED_AT -> R.string.tasks_created
            }
            val date = stringResource(basis, item.effectiveDate)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskMenu<JournalTaskPriority?>(item.priority.filter.label, JournalTaskPriority.entries.reversed() + listOf(null),
                    enabled, { it.filter.label }) { act(TaskAction.Priority(it)) }
                Text(if (item.approximate) stringResource(R.string.tasks_approximate, date) else date,
                    Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val path = buildList {
                add(item.pageTitle)
                if (item.ancestorsTruncated || item.ancestors.size > 3) add("…")
                item.ancestors.takeLast(3).forEach { add(it.text.take(64)) }
            }.joinToString(" / ") { "\u2068$it\u2069" }
            Text(path, Modifier.fillMaxWidth().heightIn(min = WorkspaceDesign.touch)
                .clickable(enabled = canOpen, onClick = open).padding(vertical = 10.dp),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.forUserContent(path),
                color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun TaskField(
    session: SessionId, editor: JournalBlockEditor, id: String, edit: JournalBlockEdit, locked: Boolean,
) {
    val token = remember { Any() }
    val requester = remember { FocusRequester() }
    DisposableEffect(token) {
        onDispose { editor.fieldBlurred(session, id, token) }
    }
    OutlinedTextField(
        value = edit.value,
        onValueChange = { editor.changeFromField(session, id, token, it) },
        modifier = Modifier.fillMaxWidth().focusRequester(requester).onFocusChanged {
            if (it.isFocused) editor.fieldFocused(session, id, token)
            else editor.fieldBlurred(session, id, token)
        },
        readOnly = locked || edit.conflict || edit.discarding,
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
            .forUserContent(edit.value.text),
    )
    LaunchedEffect(token) { requester.requestFocus() }
    TextButton({ editor.exit(session, id) }) { Text(stringResource(R.string.tasks_finish)) }
}
