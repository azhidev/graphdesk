package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlinx.coroutines.delay

/** Keep the feed mounted. Only visibility crosses the scrolling boundary;
 * the controller owns text, stable ID, recovery acknowledgements and retries. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JournalQuickCapture(
    editor: NoteEditor, model: NoteViewModel, today: LocalDate,
    list: LazyListState, pastStart: Int?, available: Boolean,
    onToday: () -> Unit, onView: (LocalDate) -> Unit,
) {
    val session = editor.key.sessionId
    val browsingPast by remember(list, pastStart) {
        derivedStateOf { pastStart != null && list.firstVisibleItemIndex >= pastStart }
    }
    var target by rememberSaveable(session.value) { mutableStateOf<String?>(null) }
    var targetTodo by rememberSaveable(session.value) { mutableStateOf(false) }
    var submitting by rememberSaveable(session.value) { mutableStateOf<String?>(null) }
    var receipt by remember { mutableStateOf<LocalDate?>(null) }
    var receiptTodo by remember { mutableStateOf(false) }
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val keyboardOpen by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    if (target == null && receipt == null && (!available || !browsingPast || keyboardOpen)) return
    val controller = model.journal
    val state by controller.state.collectAsStateWithLifecycle()
    val journal = state?.takeIf { it.session == session } ?: return
    val draft = journal.draft
    LaunchedEffect(journal.lastAddedId, submitting) {
        if (submitting != null && submitting == journal.lastAddedId) {
            receipt = target?.let(LocalDate::parse)
            receiptTodo = journal.lastAddedTodo
            target = null
            targetTodo = false
            submitting = null
        }
    }
    receipt?.let { date ->
        LaunchedEffect(date) { delay(4_000); receipt = null; receiptTodo = false }
        val locale = LocalConfiguration.current.locales[0]
        val day = LocalWorkspaceCalendar.current.formatDay(date, locale)
        Snackbar(action = {
            TextButton(onClick = { receipt = null; receiptTodo = false; onView(date) }) {
                Text(stringResource(R.string.capture_view), color = MaterialTheme.colorScheme.inversePrimary)
            }
        }) {
            Text(stringResource(if (receiptTodo) R.string.capture_todo_added else R.string.capture_added, day))
        }
        return
    }
    val date = target?.let(LocalDate::parse)
    if (date == null) {
        val openTodoCapture: () -> Unit = {
            if (controller.prepareCapture(session, today, todo = true)) {
                target = today.toString()
                targetTodo = true
            } else {
                val existing = controller.state.value?.takeIf { it.session == session }?.draft
                if (existing != null) {
                    target = existing.date.toString()
                    targetTodo = existing.todo
                } else controller.load(session)
            }
        }
        val todayAction = stringResource(R.string.capture_today_action)
        val todoAction = stringResource(R.string.capture_todo_action)
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.CenterEnd) {
            Surface(
                modifier = Modifier
                    .heightIn(min = WorkspaceDesign.touch)
                    .combinedClickable(
                        enabled = journal.work == null,
                        role = Role.Button,
                        onClickLabel = todayAction,
                        onLongClickLabel = todoAction,
                        onClick = onToday,
                        onLongClick = openTodoCapture,
                    )
                    .semantics(mergeDescendants = true) {},
                shape = WorkspaceDesign.shape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.capture_today), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        return
    }
    val todoCapture = draft?.todo ?: targetTodo
    val busy = journal.work == JournalSession.Work.Adding
    val close = {
        if (!busy) {
            controller.finishCapture(session)
            submitting = null
            target = null
            targetTodo = false
        }
    }
    val save: () -> Unit = {
        if (draft?.canAdd == true && journal.work == null && draft.date == date) {
            submitting = draft.id
            model.addJournalBlock(editor.key, draft.id)
        }
    }
    val palette = LocalJournalColors.current
    ModalBottomSheet(onDismissRequest = close,
        containerColor = palette.outlineSurface,
        contentColor = palette.bodyText,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || controller.state.value?.work != JournalSession.Work.Adding }),
    ) {
        val focus = remember { FocusRequester() }
        val locale = LocalConfiguration.current.locales[0]
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(WorkspaceDesign.gutter),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val day = LocalWorkspaceCalendar.current.formatDay(date, locale)
                Column(Modifier.weight(1f)) {
                    // A recovered draft can target another day, including after midnight.
                    val todayTodo = todoCapture && date == today
                    Text(
                        if (todayTodo) stringResource(R.string.capture_todo_title) else day,
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (todayTodo) Text(day, style = MaterialTheme.typography.bodyMedium, color = palette.dialogSecondary)
                }
                FilterChip(
                    selected = todoCapture,
                    enabled = journal.work == null && draft?.sealedForRetry != true && draft?.value?.composition == null,
                    onClick = {
                        if (controller.prepareCapture(session, date, !todoCapture)) targetTodo = !todoCapture
                    },
                    label = { Text(stringResource(R.string.journal_todo)) },
                )
            }
            JournalTextBox(value = draft?.value ?: TextFieldValue(),
                onValueChange = { controller.edit(session, date, it, todo = todoCapture) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 180.dp)
                    .background(palette.pageBackground, WorkspaceDesign.shape).focusRequester(focus),
                label = stringResource(if (todoCapture) R.string.capture_todo_label else R.string.journal_capture),
                placeholder = true,
                readOnly = draft?.sealedForRetry == true, onNext = save)
            when {
                !busy && draft != null && journal.attempts.any { it.request == draft.id } ->
                    Status(stringResource(R.string.template_review), error = true)
                draft?.problem == GraphProblem.Conflict -> Status(stringResource(R.string.journal_recovery_conflict), error = true)
                draft?.problem != null -> Status(stringResource(R.string.journal_save_failed), error = true)
                journal.recoveryProblem != null -> {
                    Status(stringResource(R.string.journal_recovery_failed), error = true)
                    TextButton(onClick = { controller.capture(session) }) { Text(stringResource(R.string.recovery_retry)) }
                }
                draft?.saved != null && !draft.needsCapture && !busy -> WorkspaceHint(stringResource(R.string.capture_kept))
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = close, enabled = !busy) { Text(stringResource(R.string.close_dialog)) }
                Button(onClick = save, enabled = draft?.canAdd == true && journal.work == null) {
                    Text(stringResource(when {
                        busy -> R.string.saving
                        draft?.sealedForRetry == true -> R.string.retry_save
                        else -> R.string.journal_add
                    }))
                }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}
