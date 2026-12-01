package org.graphdesk.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import org.graphdesk.ffi.StoredDraft

@Composable
internal fun NoteScreen(
    state: NoteScreenState,
    onRetry: () -> Unit,
    onOpenGraph: (GraphId) -> Unit,
    onCreateGraph: (String) -> Unit,
    onCloseGraph: () -> Unit,
    onRefreshGraphState: () -> Unit,
    onOpenTimeTracking: (EditorKey) -> Unit,
    onEdit: (EditorKey, TextFieldValue) -> Unit,
    onSave: (EditorKey) -> Unit,
    onReload: (EditorKey, Boolean) -> Unit,
    onRetryRecovery: (EditorKey) -> Unit,
    onRestoreDraft: (EditorKey, StoredDraft) -> Unit,
    onDiscardDraft: (EditorKey, StoredDraft) -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.semantics { heading() },
                )
                when (state) {
                    NoteScreenState.Loading -> Status(stringResource(R.string.opening_graph))
                    is NoteScreenState.OpenFailed -> {
                        Status(stringResource(R.string.open_failed), error = true)
                        Text(stringResource(state.problem.messageResource()))
                        Button(onClick = onRetry) { Text(stringResource(R.string.retry_open)) }
                    }
                    is NoteScreenState.Available -> {
                        state.editor?.let { editor ->
                            val graph = state.graphs.firstOrNull { it.id == editor.note.graphId }
                            TextButton(onClick = { onOpenTimeTracking(editor.key) }, enabled = state.canChangeGraph) {
                                Text(stringResource(R.string.time_tracking))
                            }
                            key(editor.key) {
                                ReadyNote(
                                    editor = editor,
                                    graphName = graph?.displayName,
                                    editorFrozen = state.editorFrozen,
                                    onEdit = { onEdit(editor.key, it) },
                                    onSave = { onSave(editor.key) },
                                    onReload = { confirmed -> onReload(editor.key, confirmed) },
                                    onRetryRecovery = { onRetryRecovery(editor.key) },
                                    onRestoreDraft = { onRestoreDraft(editor.key, it) },
                                    onDiscardDraft = { onDiscardDraft(editor.key, it) },
                                )
                            }
                        }
                        GraphControls(state, onOpenGraph, onCreateGraph, onCloseGraph, onRefreshGraphState)
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphControls(
    state: NoteScreenState.Available,
    onOpenGraph: (GraphId) -> Unit,
    onCreateGraph: (String) -> Unit,
    onCloseGraph: () -> Unit,
    onRefreshGraphState: () -> Unit,
) {
    val activeId = state.editor?.note?.graphId
    var name by remember(activeId) { mutableStateOf("") }

    Text(
        text = stringResource(R.string.local_graphs),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
    when {
        state.changingGraph -> Status(stringResource(R.string.changing_graph))
        state.graphProblem != null -> {
            Status(stringResource(R.string.graph_change_failed), error = true)
            Text(stringResource(state.graphProblem.messageResource()))
        }
    }
    if (state.needsGraphRefresh && !state.changingGraph) {
        TextButton(onClick = onRefreshGraphState) { Text(stringResource(R.string.refresh_graph_state)) }
    }
    if (state.editor?.composing == true) {
        Text(stringResource(R.string.finish_composing))
    } else if (state.editor?.needsAttention == true) {
        Text(stringResource(R.string.graph_change_blocked))
    }
    for (graph in state.graphs) {
        key(graph.id) {
            if (graph.id == activeId) {
                Text(stringResource(R.string.current_graph, graph.displayName))
            } else {
                TextButton(onClick = { onOpenGraph(graph.id) }, enabled = state.canChangeGraph) {
                    Text(stringResource(R.string.open_named_graph, graph.displayName))
                }
            }
        }
    }
    if (activeId != null) {
        TextButton(onClick = onCloseGraph, enabled = state.canChangeGraph) {
            Text(stringResource(R.string.close_graph))
        }
    }
    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        enabled = state.canChangeGraph,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.graph_name)) },
        singleLine = true,
    )
    Button(onClick = { onCreateGraph(name) }, enabled = state.canChangeGraph && name.isNotBlank()) {
        Text(stringResource(R.string.create_graph))
    }
}

@Composable
private fun ReadyNote(
    editor: NoteEditor,
    graphName: String?,
    editorFrozen: Boolean,
    onEdit: (TextFieldValue) -> Unit,
    onSave: () -> Unit,
    onReload: (Boolean) -> Unit,
    onRetryRecovery: () -> Unit,
    onRestoreDraft: (StoredDraft) -> Unit,
    onDiscardDraft: (StoredDraft) -> Unit,
) {
    var confirmReload by remember { mutableStateOf(false) }
    val note = editor.note

    graphName?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
    Text(
        text = note.pageTitle,
        style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Content),
        modifier = Modifier.semantics { heading() },
    )
    OutlinedTextField(
        value = editor.draft,
        onValueChange = onEdit,
        modifier = Modifier.fillMaxWidth(),
        readOnly = editorFrozen || editor.work == NoteEditor.Work.Reloading || editor.needsDraftReview,
        label = { Text(stringResource(R.string.note_label)) },
        minLines = 3,
        maxLines = 8,
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
    )
    Button(onClick = onSave, enabled = !editorFrozen && editor.canSave) {
        Text(stringResource(if (editor.pendingSave == null) R.string.save else R.string.retry_save))
    }

    val status = when {
        editor.work == NoteEditor.Work.Saving -> R.string.saving
        editor.work == NoteEditor.Work.Reloading -> R.string.reloading
        editor.reloadProblem != null -> R.string.reload_failed
        editor.pendingSave != null || editor.saveProblem != null -> R.string.save_not_confirmed
        editor.composing || editor.dirty -> R.string.unsaved
        else -> R.string.saved
    }
    Status(stringResource(status), error = status == R.string.save_not_confirmed || status == R.string.reload_failed)
    val problem = editor.reloadProblem ?: editor.saveProblem
    if (problem != null && editor.work == null) Text(stringResource(problem.messageResource()))
    if (editor.pendingSave != null && editor.pendingSave.content != editor.draft.text && editor.canSave) {
        Text(stringResource(R.string.retry_earlier_save))
    }
    TextButton(
        onClick = { if (editor.needsAttention) confirmReload = true else onReload(false) },
        enabled = !editorFrozen && editor.canReload,
    ) {
        Text(stringResource(R.string.reload_note))
    }
    RecoveryControls(editor, editorFrozen, onRetryRecovery, onRestoreDraft, onDiscardDraft)

    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.acknowledged_note), style = MaterialTheme.typography.titleSmall)
            Text(
                text = note.block.content.ifEmpty { stringResource(R.string.empty_saved_note) },
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
            )
            Identity(stringResource(R.string.graph_id), note.graphId.value)
            Identity(stringResource(R.string.page_id), note.pageId)
            Identity(stringResource(R.string.block_id), note.block.id)
        }
    }

    if (confirmReload) {
        AlertDialog(
            onDismissRequest = { confirmReload = false },
            title = { Text(stringResource(R.string.reload_note)) },
            text = { Text(stringResource(R.string.reload_confirmation)) },
            dismissButton = {
                TextButton(onClick = { confirmReload = false }) { Text(stringResource(R.string.cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReload = false
                    onReload(true)
                }) { Text(stringResource(R.string.discard_and_reload)) }
            },
        )
    }
}

@Composable
private fun RecoveryControls(
    editor: NoteEditor,
    editorFrozen: Boolean,
    onRetry: () -> Unit,
    onRestore: (StoredDraft) -> Unit,
    onDiscard: (StoredDraft) -> Unit,
) {
    val drafts = editor.reviewableDrafts
    val canReview = !editorFrozen && editor.canReviewDraft
    var selected by remember { mutableStateOf<StoredDraft?>(null) }

    if (editor.recovery.problem != null) {
        Status(stringResource(R.string.recovery_unavailable), error = true)
        TextButton(onClick = onRetry, enabled = !editorFrozen && editor.canReload) {
            Text(stringResource(R.string.recovery_retry))
        }
    } else if (editor.dirty) {
        val captured = !editor.composing && editor.recovery.captured?.content == editor.draft.text
        Status(stringResource(if (captured) R.string.draft_captured else R.string.draft_waiting))
    }
    if (editor.needsDraftReview) Text(stringResource(R.string.recovery_review_required))
    for ((index, draft) in drafts.withIndex()) {
        key(draft.id) {
            TextButton(onClick = { selected = draft }, enabled = canReview) {
                Text(stringResource(R.string.recovery_review, index + 1))
            }
        }
    }
    val draft = selected?.takeIf { canReview && it in drafts } ?: return
    AlertDialog(
        onDismissRequest = { selected = null },
        title = { Text(stringResource(R.string.recovery_title)) },
        text = {
            SelectionContainer {
                Column(
                    modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.acknowledged_note), style = MaterialTheme.typography.titleSmall)
                    RecoveryText(editor.note.block.content)
                    Text(stringResource(R.string.recovery_draft), style = MaterialTheme.typography.titleSmall)
                    RecoveryText(draft.content)
                }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { selected = null }) { Text(stringResource(R.string.cancel)) }
                TextButton(onClick = {
                    selected = null
                    onDiscard(draft)
                }) { Text(stringResource(R.string.recovery_discard)) }
            }
        },
        confirmButton = {
            if (draft.content != editor.note.block.content) {
                TextButton(onClick = {
                    selected = null
                    onRestore(draft)
                }) { Text(stringResource(R.string.recovery_restore)) }
            }
        },
    )
}

@Composable
private fun RecoveryText(content: String) {
    Text(
        content.ifEmpty { stringResource(R.string.recovery_empty_text) },
        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
    )
}

@Composable
internal fun Status(text: String, error: Boolean = false) {
    Text(
        text = text,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun Identity(label: String, value: String) {
    Text(label, style = MaterialTheme.typography.labelMedium)
    Text(value, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
}

internal fun GraphProblem.messageResource(): Int = when (this) {
    GraphProblem.Storage -> R.string.error_storage
    GraphProblem.Migration -> R.string.error_migration
    GraphProblem.Invalid -> R.string.error_invalid
    GraphProblem.Conflict -> R.string.error_conflict
    GraphProblem.NotFound -> R.string.error_not_found
    GraphProblem.Closed -> R.string.error_closed
    GraphProblem.StaleSession -> R.string.error_stale_session
    GraphProblem.InUse -> R.string.error_in_use
    GraphProblem.Internal -> R.string.error_internal
    GraphProblem.NativeUnavailable -> R.string.error_native_unavailable
    GraphProblem.TimeOrder -> R.string.time_reverse_range
    GraphProblem.TimeAlreadyRunning -> R.string.time_already_running
}
