package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
import java.time.LocalDate

private sealed interface TaskAction {
    data object Edit : TaskAction
    data object Toggle : TaskAction
    data class Priority(val value: JournalTaskPriority?) : TaskAction
}

private val TaskStatusFilter.label: Int get() = when (this) {
    TaskStatusFilter.OPEN -> R.string.tasks_open
    TaskStatusFilter.COMPLETED -> R.string.tasks_completed
    TaskStatusFilter.ALL -> R.string.tasks_all
}

private val TaskPriorityFilter.shortLabel: Int get() = when (this) {
    TaskPriorityFilter.A -> R.string.tasks_letter_a
    TaskPriorityFilter.B -> R.string.tasks_letter_b
    TaskPriorityFilter.C -> R.string.tasks_letter_c
    TaskPriorityFilter.ANY, TaskPriorityFilter.UNSET -> label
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

    // A row can start preparing between composition and delivery of a filter click.
    fun canFilter() = idle && enabledNow && active == null && preparing == null && !loading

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
        val tasks = rows
        LazyColumn(contentPadding = PaddingValues(top = 20.dp, bottom = WorkspaceDesign.gutter)) {
            item {
                WorkspaceHeading(stringResource(R.string.tasks_title))
                Spacer(Modifier.height(16.dp))
                TaskSegments(
                    TaskStatusFilter.entries, status, idle, "tasks-status", R.string.tasks_status_filter,
                    horizontalPadding = 16.dp, label = { it.label },
                ) { if (canFilter()) setStatus(it) }
                TaskGroupTitle(stringResource(R.string.journal_task_priority))
                TaskSegments(
                    TaskPriorityFilter.entries, priority, idle, "tasks-priority", R.string.journal_task_priority_badge,
                    horizontalPadding = 6.dp, label = { it.label }, shortLabel = { it.shortLabel },
                ) { if (canFilter()) setPriority(it) }
                if (enabled) JournalEditRecovery(session, editor) { page ->
                    onOpenBlock(page, "")
                }
            }
            itemsIndexed(tasks, key = { _, item -> item.id.value }) { index, item ->
                // Keep the heading inside the stable row. Adjacent runs can span cursor pages.
                val day = taskDay(item.effectiveDate)
                if (index == 0 || tasks[index - 1].effectiveDate != item.effectiveDate) {
                    TaskGroupTitle(day)
                }
                val id = item.id.value
                val edit = state?.edits?.get(id)
                val enabled = idle && state?.available(id) == true
                val editing = enabledNow && active == id && state?.focus == id
                TaskRow(item, day, enabled, idle && state != null, { act(item, it) },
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
                        TaskBody(id, text, item.taskStatus == "done", enabled) { act(item, TaskAction.Edit) }
                    }
                    val error = edit?.saveProblem ?: edit?.recoveryProblem
                    if (error != null) Text(stringResource(error.messageResource()), color = MaterialTheme.colorScheme.error)
                    if (!editing && edit != null && error == null &&
                        (edit.dirty || edit.pending != null || edit.discarding)) {
                        WorkspaceHint(stringResource(R.string.tasks_busy))
                    }
                }
                HorizontalDivider(color = LocalJournalColors.current.divider)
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
private fun TaskGroupTitle(label: String) {
    Text(
        label, Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge.forUserContent(label),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun <T : Enum<T>> TaskSegments(
    options: List<T>,
    current: T,
    enabled: Boolean,
    tag: String,
    description: Int,
    horizontalPadding: Dp,
    label: (T) -> Int,
    shortLabel: (T) -> Int = label,
    select: (T) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(9.dp)
    // Let each choice measure its own label before wrapping to another line.
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup().background(colors.surfaceVariant, WorkspaceDesign.shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (option in options) {
            val active = option == current
            val name = stringResource(description, stringResource(label(option)))
            val highlight = if (active) {
                Modifier.background(colors.primaryContainer).border(1.dp, colors.primary, shape)
            } else Modifier
            Box(
                Modifier.testTag("$tag:${option.name}").clip(shape).then(highlight)
                    .semantics { contentDescription = name }
                    .selectable(active, enabled = enabled, role = Role.RadioButton) { select(option) }
                    .sizeIn(minWidth = WorkspaceDesign.touch, minHeight = WorkspaceDesign.touch)
                    .padding(horizontal = horizontalPadding, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(shortLabel(option)), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) colors.primary else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun taskDay(iso: String): String {
    val calendar = LocalWorkspaceCalendar.current
    val locale = LocalConfiguration.current.locales[0]
    val unknown = stringResource(R.string.tasks_unknown_date)
    return remember(iso, calendar, locale, unknown) {
        val date = runCatching { LocalDate.parse(iso) }.getOrNull()
        if (date == null) unknown
        else runCatching { calendar.formatDay(date, locale, "yMMMd") }.getOrDefault(iso)
    }
}

@Composable
private fun TaskBody(id: String, text: String, done: Boolean, enabled: Boolean, edit: () -> Unit) {
    val palette = LocalJournalColors.current
    Text(
        text.ifBlank { stringResource(R.string.tasks_blank) },
        Modifier.fillMaxWidth().testTag("task-edit:$id")
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.tasks_edit),
                onClick = edit)
            .heightIn(min = WorkspaceDesign.touch).padding(vertical = 11.dp),
        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content).forUserContent(text),
        color = if (done) palette.doneCopy else palette.bodyText,
        textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
    )
}

@Composable
private fun TaskPriorityAction(item: TaskItem, enabled: Boolean, act: (TaskAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val priority = item.priority
    val (ink, fill) = when (priority) {
        JournalTaskPriority.HIGH -> colors.onErrorContainer to colors.errorContainer
        JournalTaskPriority.MEDIUM -> colors.onTertiaryContainer to colors.tertiaryContainer
        JournalTaskPriority.LOW -> colors.primary to colors.primaryContainer
        null -> colors.onSurfaceVariant to colors.surfaceContainerHighest
    }
    val name = stringResource(R.string.journal_task_priority_badge, stringResource(priority.filter.label))
    var expanded by remember(enabled) { mutableStateOf(false) }
    Box {
        Box(
            Modifier.testTag("task-priority:${item.id.value}").semantics { contentDescription = name }
                .clickable(enabled = enabled, role = Role.Button,
                    onClickLabel = stringResource(R.string.tasks_change_priority)) { expanded = true }
                .sizeIn(minWidth = WorkspaceDesign.touch, minHeight = WorkspaceDesign.touch),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(if (priority == null) R.string.tasks_no_badge else priority.filter.shortLabel),
                Modifier.background(fill, RoundedCornerShape(6.dp)).widthIn(min = 26.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                color = ink, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            )
        }
        DropdownMenu(expanded && enabled, { expanded = false }) {
            for (choice in JournalTaskPriority.entries.reversed() + listOf(null)) {
                val current = choice == priority
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(choice.filter.label),
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (current) colors.primary else colors.onSurface,
                        )
                    },
                    modifier = Modifier.heightIn(min = WorkspaceDesign.touch).semantics { selected = current },
                    onClick = {
                        expanded = false
                        act(TaskAction.Priority(choice))
                    },
                )
            }
        }
    }
}

@Composable
private fun TaskRow(
    item: TaskItem, day: String, enabled: Boolean, canOpen: Boolean, act: (TaskAction) -> Unit,
    open: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    val done = item.taskStatus == "done"
    val toggle = stringResource(if (done) R.string.tasks_reopen else R.string.tasks_complete)
    val palette = LocalJournalColors.current
    Column(Modifier.fillMaxWidth().testTag("task-row:${item.id.value}").padding(vertical = 5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Checkbox(
                done, { act(TaskAction.Toggle) }, enabled = enabled,
                modifier = Modifier.testTag("task-toggle:${item.id.value}").sizeIn(
                    minWidth = WorkspaceDesign.touch, minHeight = WorkspaceDesign.touch,
                ).semantics { contentDescription = toggle },
                colors = CheckboxDefaults.colors(
                    checkedColor = palette.checkDone, uncheckedColor = palette.checkIdle,
                    checkmarkColor = palette.onPrimaryButton,
                ),
            )
            Column(Modifier.weight(1f), content = content)
            TaskPriorityAction(item, enabled, act)
        }
        TaskSource(item, day, canOpen, open)
    }
}

private fun String.isolateTaskPart() = "\u2068$this\u2069"

@Composable
private fun TaskSource(item: TaskItem, day: String, enabled: Boolean, open: () -> Unit) {
    val journal = item.journalDate
    val journalTitle = if (journal == null) null else {
        val canonical = if (journal == item.effectiveDate) day else taskDay(journal)
        stringResource(R.string.tasks_journal, canonical.isolateTaskPart())
    }
    // Keep path order in the UI direction, but let each title and ancestor read in its own script.
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextDirection.Rtl else TextDirection.Ltr
    val path = buildList {
        if (journalTitle != null) add(journalTitle) else addAll(item.pageTitle.split('/'))
        if (item.ancestorsTruncated || item.ancestors.size > 3) add("…")
        item.ancestors.takeLast(3).forEach { add(it.text.take(64)) }
    }.joinToString(" / ") { it.isolateTaskPart() }

    Row(
        Modifier.fillMaxWidth().padding(start = WorkspaceDesign.touch).testTag("task-source:${item.id.value}")
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.tasks_open_source),
                onClick = open)
            .heightIn(min = WorkspaceDesign.touch).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (journal == null) R.drawable.workspace_pages else R.drawable.workspace_calendar),
            null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary,
        )
        Column(Modifier.weight(1f)) {
            Text(
                path, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = direction).forUserContent(path),
                color = MaterialTheme.colorScheme.primary,
            )
            // A canonical Journal breadcrumb already names the basis and civil day.
            if (item.basis != TaskDateBasis.JOURNAL_DATE || journal != item.effectiveDate || item.approximate) {
                val basis = when (item.basis) {
                    TaskDateBasis.JOURNAL_DATE -> R.string.tasks_journal
                    TaskDateBasis.TODO_CONVERSION_DATE -> R.string.tasks_conversion
                    TaskDateBasis.BLOCK_CREATED_AT -> R.string.tasks_created
                }
                val date = stringResource(basis, day.isolateTaskPart())
                Text(
                    if (item.approximate) stringResource(R.string.tasks_approximate, date) else date,
                    style = MaterialTheme.typography.bodySmall.forUserContent(date),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
        modifier = Modifier.fillMaxWidth().testTag("task-field:$id").focusRequester(requester).onFocusChanged {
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
