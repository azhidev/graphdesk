package org.graphdesk.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.graphdesk.ffi.StoredJournalEdit
import org.graphdesk.ffi.WorkspacePage

internal data class JournalOutlineEditor(
    val controller: JournalBlockEditor,
    val state: JournalBlockEditState,
    val page: WorkspacePage,
)

@Composable
internal fun EditingJournalBlock(binding: JournalOutlineEditor, id: String, edit: JournalBlockEdit, modifier: Modifier) {
    val session = binding.state.session
    val controller = binding.controller
    val focus = remember(id) { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var everFocused by remember(id) { mutableStateOf(false) }
    var discard by remember(id) { mutableStateOf(false) }
    val fieldLabel = stringResource(R.string.journal_edit_block)
    val color = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge.copy(color = color.onSurface, textDirection = TextDirection.Content)
    LaunchedEffect(id) {
        focus.requestFocus()
        keyboard?.show()
    }
    DisposableEffect(session, id) { onDispose { controller.exit(session, id) } }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicTextField(
            value = edit.value,
            onValueChange = { controller.change(session, id, it) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).focusRequester(focus).onFocusChanged {
                if (it.isFocused) everFocused = true
                else if (everFocused) controller.exit(session, id)
            }.semantics { contentDescription = fieldLabel },
            readOnly = edit.conflict || edit.discarding,
            textStyle = style,
            cursorBrush = SolidColor(color.primary),
            decorationBox = { field -> Box(Modifier.padding(vertical = 7.dp)) { field() } },
        )
        if (edit.saveProblem != null || edit.recoveryProblem != null) {
            JournalEditProblem(edit)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!edit.conflict) {
                    TextButton(onClick = { controller.retry(session, id) }, enabled = id !in binding.state.working) {
                        Text(stringResource(R.string.retry_save))
                    }
                }
                TextButton(onClick = { discard = true }, enabled = id !in binding.state.working) {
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
    state: JournalBlockEditState?,
    controller: JournalBlockEditor,
    onOpenPage: (String) -> Unit,
) {
    state ?: return
    var review by remember(state.session) { mutableStateOf<StoredJournalEdit?>(null) }
    if (state.recoveryProblem != null) {
        Text(stringResource(R.string.journal_recovery_failed), color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { controller.loadRecovery(state.session) }, enabled = !state.loading) {
            Text(stringResource(R.string.recovery_retry))
        }
    }
    for (record in state.recovered) {
        Column {
            Text(
                record.content, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
            )
            TextButton(onClick = {
                if (record.conflict) review = record
                else {
                    onOpenPage(record.pageId)
                    controller.resume(state.session, record)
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
                        Text(record.content, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    controller.discardRecovered(state.session, record)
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
