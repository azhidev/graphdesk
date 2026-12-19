package org.graphdesk.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.graphdesk.ffi.JournalBlockAction
import org.graphdesk.ffi.JournalTaskPriority
import org.graphdesk.ffi.StoredJournalEdit

internal data class JournalOutlineEditor(
    val controller: JournalBlockEditor,
    val session: SessionId,
    val date: String,
    val pageId: String?,
)

@Composable
internal fun JournalTextBox(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier,
    label: String,
    placeholder: Boolean = false,
    placeholderText: String? = null,
    done: Boolean = false,
    completed: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    canRemoveEmpty: Boolean = false,
    onRemoveEmpty: () -> Unit = {},
    onNext: () -> Unit,
) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val style = journalBlockTextStyle(done = done || completed).forUserContent(value.text)
    BasicTextField(
        value = value,
        onValueChange = { next ->
            // Soft keyboards repeat the current empty value for Backspace instead of a key event.
            if (canRemoveEmpty && enabled && !readOnly && value.text.isEmpty() && next == value &&
                value.composition == null && value.selection.collapsed) onRemoveEmpty()
            else onValueChange(next)
        },
        modifier = modifier.onPreviewKeyEvent {
            when {
                it.key == Key.Enter && !it.isShiftPressed && enabled && !readOnly -> {
                    if (it.type == KeyEventType.KeyUp) onNext()
                    true
                }
                (it.key == Key.Backspace || it.key == Key.Delete) && canRemoveEmpty &&
                    value.text.isEmpty() && value.composition == null && value.selection.collapsed && enabled && !readOnly -> {
                    if (it.type == KeyEventType.KeyDown) onRemoveEmpty()
                    true
                }
                else -> false
            }
        }.semantics { contentDescription = label },
        enabled = enabled,
        readOnly = readOnly,
        textStyle = style,
        cursorBrush = SolidColor(palette.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { if (!readOnly) onNext() }),
        decorationBox = { field ->
            JournalBlockTextFrame(metrics) {
                Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) {
                    if (placeholder && value.text.isEmpty()) {
                        Text(
                            placeholderText ?: label,
                            Modifier.fillMaxWidth(),
                            style = style.copy(color = palette.bulletDot),
                        )
                    }
                    field()
                }
            }
        },
    )
}

@Composable
internal fun EditingJournalBlock(
    binding: JournalOutlineEditor,
    id: String,
    edit: JournalBlockEdit,
    state: JournalRowState,
    readyLine: Boolean,
    completed: Boolean = false,
    modifier: Modifier = Modifier,
    priority: JournalTaskPriority? = null,
    done: Boolean = false,
    canRemoveEmpty: Boolean = false,
    suppressFocusExit: Boolean = false,
    refocusTrigger: Int = 0,
    onBeforeFocusTransfer: () -> Unit = {},
    onFocused: () -> Unit = {},
) {
    val session = binding.session
    val controller = binding.controller
    val focus = remember(id) { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var everFocused by remember(id) { mutableStateOf(false) }
    var discard by remember(id) { mutableStateOf(false) }
    val canStructure = !state.structuring && !state.inputLocked && !edit.conflict && !edit.discarding &&
        edit.saveProblem == null && edit.recoveryProblem == null
    val perform: (JournalBlockAction) -> Unit = {
        if (canStructure) {
            controller.changeStructure(session, id, it, onBeforeStart = onBeforeFocusTransfer)
        }
    }
    fun removeEmpty() {
        if (!canRemoveEmpty || !canStructure) return
        controller.changeStructure(
            session, id, JournalBlockAction.REMOVE_EMPTY, binding.date, onBeforeStart = onBeforeFocusTransfer,
        )
    }
    LaunchedEffect(id, refocusTrigger) {
        focus.requestFocus()
        keyboard?.show()
    }
    DisposableEffect(session, id) { onDispose { controller.exit(session, id) } }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        JournalTextBox(
            value = edit.value,
            onValueChange = { controller.change(session, id, it) },
            modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged {
                if (it.isFocused) {
                    everFocused = true
                    keyboard?.show()
                    onFocused()
                } else if (everFocused && !suppressFocusExit) controller.exit(session, id)
            },
            label = stringResource(if (readyLine) R.string.journal_capture else R.string.journal_edit_block),
            placeholder = true,
            placeholderText = stringResource(R.string.journal_write_note),
            done = done || completed,
            readOnly = state.inputLocked || edit.conflict || edit.discarding,
            canRemoveEmpty = canRemoveEmpty,
            onRemoveEmpty = ::removeEmpty,
            onNext = { perform(JournalBlockAction.INSERT_AFTER) },
        )
        if (priority != null) JournalPriority(priority)
        if (state.problem != null && edit.saveProblem == null && edit.recoveryProblem == null) {
            Text(stringResource(R.string.journal_structure_failed), color = MaterialTheme.colorScheme.error)
        }
        if (edit.saveProblem != null || edit.recoveryProblem != null) {
            JournalEditProblem(edit)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!edit.conflict) {
                    TextButton(onClick = { controller.retry(session, id) }, enabled = !state.hasErrorWork) {
                        Text(stringResource(R.string.retry_save))
                    }
                }
                TextButton(onClick = { discard = true }, enabled = !state.hasErrorWork) {
                    Text(stringResource(R.string.time_discard))
                }
            }
        }
    }
    if (discard) JournalEditDiscard(
        onCancel = { discard = false },
        onDiscard = {
            discard = false
            controller.discardEdit(session, id)
        },
    )
}

@Composable
internal fun JournalEditProblem(edit: JournalBlockEdit) {
    val message = when {
        edit.conflict -> R.string.journal_edit_conflict
        edit.recoveryProblem != null -> R.string.journal_recovery_failed
        else -> R.string.journal_edit_failed
    }
    Text(
        stringResource(message),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun JournalEditRecovery(
    session: SessionId,
    controller: JournalBlockEditor,
    onOpenPage: (String) -> Unit,
) {
    val recovery by remember(controller, session) { controller.recovery(session) }.collectAsStateWithLifecycle(null)
    val state = recovery ?: return
    var review by remember(session) { mutableStateOf<StoredJournalEdit?>(null) }
    var expanded by remember(session) { mutableStateOf(false) }
    if (state.recoveryProblem != null) {
        Text(stringResource(R.string.journal_recovery_failed), color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { controller.loadRecovery(session) }, enabled = !state.loading) {
            Text(stringResource(R.string.recovery_retry))
        }
    }
    if (state.recovered.isNotEmpty()) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(R.string.journal_block_drafts))
        }
    }
    for (record in if (expanded) state.recovered else emptyList()) {
        Column {
            Text(
                record.content, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                    .forUserContent(record.content),
            )
            TextButton(onClick = {
                if (record.conflict) review = record
                else {
                    onOpenPage(record.pageId)
                    controller.resume(session, record)
                }
            }) { Text(stringResource(R.string.journal_edit_resume)) }
        }
    }
    review?.let { record ->
        AlertDialog(
            onDismissRequest = { review = null },
            title = { Text(stringResource(R.string.journal_edit_resume)) },
            text = {
                Column(
                    Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.journal_edit_conflict))
                    SelectionContainer {
                        Text(
                            record.content,
                            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                                .forUserContent(record.content),
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    controller.discardRecovered(session, record)
                    review = null
                }) { Text(stringResource(R.string.time_discard)) }
            },
            confirmButton = {
                TextButton(onClick = { review = null }) { Text(stringResource(R.string.close_dialog)) }
            },
        )
    }
}

@Composable
private fun JournalEditDiscard(onCancel: () -> Unit, onDiscard: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.journal_discard_title)) },
        text = { Text(stringResource(R.string.journal_discard_draft_detail)) },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.time_discard)) } },
    )
}

@Composable
internal fun JournalPriority(priority: JournalTaskPriority) {
    val palette = LocalJournalColors.current
    val ink = palette.accent
    val faint = palette.divider
    val level = when (priority) {
        JournalTaskPriority.LOW -> 1
        JournalTaskPriority.MEDIUM -> 2
        JournalTaskPriority.HIGH -> 3
    }
    Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(14.dp)) {
            for (bar in 1..3) {
                val x = (bar * 4 - 1).dp.toPx()
                drawLine(if (bar <= level) ink else faint, Offset(x, 12.dp.toPx()),
                    Offset(x, (11 - bar * 3).dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
            }
        }
        Text(stringResource(R.string.journal_task_priority_badge, stringResource(priority.label)),
            color = ink, style = MaterialTheme.typography.labelMedium,
            fontWeight = if (level == 3) FontWeight.Bold else FontWeight.Medium)
    }
}
