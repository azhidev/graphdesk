package org.graphdesk.android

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
    list: LazyListState, pastStart: Int?, available: Boolean, onView: (LocalDate) -> Unit,
) {
    val session = editor.key.sessionId
    val browsingPast by remember(list, pastStart) {
        derivedStateOf { pastStart != null && list.firstVisibleItemIndex >= pastStart }
    }
    var target by rememberSaveable(session.value) { mutableStateOf<String?>(null) }
    var submitting by rememberSaveable(session.value) { mutableStateOf<String?>(null) }
    var receipt by remember { mutableStateOf<LocalDate?>(null) }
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
            target = null
            submitting = null
        }
    }
    receipt?.let { date ->
        LaunchedEffect(date) { delay(4_000); receipt = null }
        Snackbar(action = {
            TextButton(onClick = { receipt = null; onView(date) }) {
                Text(stringResource(R.string.capture_view), color = MaterialTheme.colorScheme.inversePrimary)
            }
        }) { Text(stringResource(R.string.capture_added, LocalWorkspaceCalendar.current.formatDay(date, LocalConfiguration.current.locales[0]))) }
        return
    }
    val date = target?.let(LocalDate::parse)
    if (date == null) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.CenterEnd) {
            FilledTonalButton(onClick = {
                if (controller.prepareCapture(session, today)) target = today.toString()
                else if (draft != null) target = draft.date.toString()
                else controller.load(session)
            }, enabled = journal.work == null, modifier = Modifier.heightIn(min = WorkspaceDesign.touch)) {
                Text(stringResource(when {
                    !journal.ready -> R.string.recovery_retry
                    draft != null && (draft.sealedForRetry || draft.needsCapture) -> R.string.capture_continue
                    else -> R.string.capture_today
                }))
            }
        }
        return
    }
    val busy = journal.work == JournalSession.Work.Adding
    val close = {
        if (!busy) {
            controller.finishCapture(session)
            submitting = null
            target = null
        }
    }
    val save: () -> Unit = {
        if (draft?.canAdd == true && journal.work == null && draft.date == date) {
            submitting = draft.id
            model.addJournalBlock(editor.key)
        }
    }
    ModalBottomSheet(onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || controller.state.value?.work != JournalSession.Work.Adding }),
    ) {
        val focus = remember { FocusRequester() }
        val locale = LocalConfiguration.current.locales[0]
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(WorkspaceDesign.gutter),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(LocalWorkspaceCalendar.current.formatDay(date, locale), style = MaterialTheme.typography.titleMedium)
            JournalTextBox(value = draft?.value ?: TextFieldValue(),
                onValueChange = { controller.edit(session, date, it) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 180.dp).focusRequester(focus),
                label = stringResource(R.string.journal_capture), placeholder = true,
                readOnly = draft?.sealedForRetry == true, onNext = save)
            when {
                draft?.problem == GraphProblem.Conflict -> Status(stringResource(R.string.journal_recovery_conflict), error = true)
                draft?.problem != null -> Status(stringResource(R.string.journal_save_failed), error = true)
                journal.recoveryProblem != null -> {
                    Status(stringResource(R.string.journal_recovery_failed), error = true)
                    TextButton(onClick = { controller.capture(session) }) { Text(stringResource(R.string.recovery_retry)) }
                }
                draft?.saved != null && !draft.needsCapture && !busy -> WorkspaceHint(stringResource(R.string.capture_kept))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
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
