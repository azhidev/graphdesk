package org.graphdesk.android

import android.app.Application
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface NoteScreenState {
    data object Loading : NoteScreenState
    data class OpenFailed(val problem: GraphProblem) : NoteScreenState
    data class Available(
        val graphs: List<LocalGraph>,
        val editor: NoteEditor?,
        val changingGraph: Boolean = false,
        val graphProblem: GraphProblem? = null,
        val needsGraphRefresh: Boolean = false,
    ) : NoteScreenState {
        val editorFrozen: Boolean get() = changingGraph || needsGraphRefresh
        val canChangeGraph: Boolean get() = !editorFrozen && editor?.blocksGraphChange != true
    }
}

internal data class EditorKey(val sessionId: SessionId, val generation: Long = 0)

internal data class SaveIntent(val base: BlockSnapshot, val content: String)

internal data class NoteEditor(
    val key: EditorKey,
    val note: NoteSnapshot,
    val draft: TextFieldValue = TextFieldValue(note.block.content),
    val work: Work? = null,
    val pendingSave: SaveIntent? = null,
    val saveProblem: GraphProblem? = null,
    val reloadProblem: GraphProblem? = null,
) {
    val dirty: Boolean get() = draft.text != note.block.content
    val composing: Boolean get() = draft.composition != null
    val needsAttention: Boolean
        get() = dirty || pendingSave != null || saveProblem?.requiresReload == true
    val blocksGraphChange: Boolean get() = needsAttention || composing || work != null
    val canSave: Boolean
        get() = (dirty || pendingSave != null) && !composing && work == null &&
            saveProblem?.requiresReload != true
    val canReload: Boolean get() = !composing && work == null

    enum class Work { Saving, Reloading }
}

internal class NoteViewModel(application: Application) : AndroidViewModel(application) {
    private val graph = AndroidGraph(application)
    // Drafts survive configuration changes but are never put into saved instance state.
    private val mutableState = MutableStateFlow<NoteScreenState>(NoteScreenState.Loading)
    val state = mutableState.asStateFlow()
    private var cleared = false // accessed only on Main

    init {
        openLibrary()
    }

    fun retryOpen() {
        if (mutableState.value is NoteScreenState.OpenFailed) openLibrary()
    }

    private fun openLibrary() {
        mutableState.value = NoteScreenState.Loading
        viewModelScope.launch {
            when (val result = graph.state()) {
                is GraphResult.Failed -> mutableState.value = NoteScreenState.OpenFailed(result.problem)
                is GraphResult.Ok -> {
                    val snapshot = result.value
                    val available = snapshot.toScreen()
                    val last = snapshot.lastGraphId
                    if (last == null || snapshot.active != null) {
                        mutableState.value = available
                    } else {
                        mutableState.value = available.copy(changingGraph = true)
                        applyGraphChange(available) { graph.openGraph(null, last) }
                    }
                }
            }
        }
    }

    fun openGraph(id: GraphId) = changeGraph { source ->
        graph.openGraph(source, id)
    }

    fun createGraph(name: String) = changeGraph { source ->
        graph.createGraph(source, name)
    }

    fun closeGraph() = changeGraph(requireActive = true) { source ->
        graph.closeGraph(checkNotNull(source))
    }

    fun refreshGraphState() {
        val current = available() ?: return
        if (!current.needsGraphRefresh || current.changingGraph) return
        mutableState.value = current.copy(changingGraph = true)
        viewModelScope.launch { mutableState.value = reconciledGraphState(current, null) }
    }

    private fun changeGraph(
        requireActive: Boolean = false,
        action: suspend (SessionId?) -> GraphResult<LibrarySnapshot>,
    ) {
        val current = available() ?: return
        if (!current.canChangeGraph) return
        val source = current.editor?.key?.sessionId
        if (requireActive && source == null) return
        mutableState.value = current.copy(changingGraph = true, graphProblem = null)
        viewModelScope.launch { applyGraphChange(current) { action(source) } }
    }

    private suspend fun applyGraphChange(
        previous: NoteScreenState.Available,
        action: suspend () -> GraphResult<LibrarySnapshot>,
    ) {
        try {
            mutableState.value = when (val result = action()) {
                is GraphResult.Ok -> result.value.toScreen(previous.editor)
                is GraphResult.Failed -> reconciledGraphState(previous, result.problem)
            }
        } catch (cancelled: CancellationException) {
            // An IO result may be lost after Rust has already activated the target. If this
            // owner is still alive, consult Rust instead of replaying the change or assuming
            // the old lease still exists. Teardown runs independently in either case.
            withContext(NonCancellable) {
                if (!cleared) {
                    val reconciled = reconciledGraphState(previous, null)
                    if (!cleared) mutableState.value = reconciled
                }
            }
            throw cancelled
        }
    }

    private suspend fun reconciledGraphState(
        previous: NoteScreenState.Available,
        problem: GraphProblem?,
    ): NoteScreenState.Available = when (val result = graph.state()) {
        is GraphResult.Ok -> result.value.toScreen(previous.editor).copy(graphProblem = problem)
        is GraphResult.Failed -> previous.copy(
            changingGraph = false,
            graphProblem = result.problem,
            needsGraphRefresh = true,
        )
    }

    fun edit(key: EditorKey, draft: TextFieldValue) {
        val current = available() ?: return
        val editor = current.editor ?: return
        if (key != editor.key || current.editorFrozen || editor.work == NoteEditor.Work.Reloading) return
        mutableState.value = current.copy(editor = editor.copy(draft = draft))
    }

    fun save(key: EditorKey) {
        val current = available() ?: return
        val editor = current.editor ?: return
        if (key != editor.key || current.editorFrozen || !editor.canSave) return

        val intent = editor.pendingSave ?: SaveIntent(editor.note.block, editor.draft.text)
        mutableState.value = current.copy(editor = editor.copy(
            work = NoteEditor.Work.Saving,
            pendingSave = intent,
            saveProblem = null,
            reloadProblem = null,
        ))
        viewModelScope.launch {
            try {
                val result = graph.save(key.sessionId, intent.base, intent.content)
                updateEditor(key) { latest ->
                    when (result) {
                        // Keep the entire current editor value, including selection, composing
                        // text, or a new draft typed while saving the prior value.
                        is GraphResult.Ok -> latest.copy(
                            note = latest.note.copy(block = result.value),
                            work = null,
                            pendingSave = null,
                        )
                        is GraphResult.Failed -> {
                            // Invalid input on initial submission did not write; let the
                            // user correct it rather than repeatedly retrying bad input.
                            val invalidInput = result.problem == GraphProblem.Invalid && editor.pendingSave == null
                            latest.copy(
                                work = null,
                                pendingSave = if (invalidInput) null else intent,
                                saveProblem = result.problem,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                // The native write may have finished. Leave the exact intent for Retry.
                if (!cleared) updateEditor(key) { it.copy(work = null) }
                throw cancelled
            }
        }
    }

    fun reload(key: EditorKey, discardConfirmed: Boolean) {
        val current = available() ?: return
        val editor = current.editor ?: return
        if (key != editor.key || current.editorFrozen || !editor.canReload) return
        if (editor.needsAttention && !discardConfirmed) return

        mutableState.value = current.copy(editor = editor.copy(work = NoteEditor.Work.Reloading, reloadProblem = null))
        viewModelScope.launch {
            try {
                val result = graph.read(key.sessionId)
                updateEditor(key) { latest ->
                    when (result) {
                        // Retire callbacks from the old text field, even on the same lease.
                        is GraphResult.Ok -> NoteEditor(key.copy(generation = key.generation + 1), result.value)
                        is GraphResult.Failed -> latest.copy(work = null, reloadProblem = result.problem)
                    }
                }
            } catch (cancelled: CancellationException) {
                if (!cleared) updateEditor(key) { it.copy(work = null) }
                throw cancelled
            }
        }
    }

    private fun available() = mutableState.value as? NoteScreenState.Available

    private inline fun updateEditor(key: EditorKey, update: (NoteEditor) -> NoteEditor) {
        val current = available() ?: return
        val editor = current.editor ?: return
        if (editor.key == key) mutableState.value = current.copy(editor = update(editor))
    }

    override fun onCleared() {
        cleared = true
        val repository = graph
        // viewModelScope is cancelled on clear. This one-shot job waits behind any in-flight
        // synchronous native call, then closes and destroys the library off Main.
        CoroutineScope(Dispatchers.IO).launch { repository.close() }
        super.onCleared()
    }
}

private fun LibrarySnapshot.toScreen(previous: NoteEditor? = null) = NoteScreenState.Available(
    graphs = graphs,
    editor = active?.let { activeGraph ->
        previous?.takeIf { it.key.sessionId == activeGraph.sessionId }
            ?: NoteEditor(EditorKey(activeGraph.sessionId), activeGraph.note)
    },
)
