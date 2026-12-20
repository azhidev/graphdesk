package org.graphdesk.android

import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.graphdesk.ffi.StoredJournalDraft
import java.time.LocalDate
import java.util.UUID

internal interface JournalRepository {
    suspend fun listJournalDrafts(session: SessionId): GraphResult<List<StoredJournalDraft>>
    suspend fun captureJournalDraft(session: SessionId, id: String, date: String, text: String, todo: Boolean = false): GraphResult<StoredJournalDraft>
    suspend fun discardJournalDraft(session: SessionId, id: String, version: Long): GraphResult<Unit>
    suspend fun appendJournalBlock(session: SessionId, date: String, id: String, text: String, todo: Boolean = false): GraphResult<Unit>
}

internal data class JournalDraft(
    val id: String,
    val date: LocalDate,
    val value: TextFieldValue,
    val saved: StoredJournalDraft? = null,
    val sealedForRetry: Boolean = false,
    val problem: GraphProblem? = null,
    val todo: Boolean = false,
) {
    val needsCapture: Boolean get() = saved == null || saved.content != value.text || saved.todo != todo
    val canAdd: Boolean
        get() = value.text.isNotBlank() && value.composition == null && !needsCapture &&
            problem !in setOf(GraphProblem.Conflict, GraphProblem.Closed, GraphProblem.StaleSession, GraphProblem.Invalid)
}

internal data class JournalSession(
    val session: SessionId,
    val graph: GraphId,
    val ready: Boolean = false,
    val loadedDrafts: List<StoredJournalDraft> = emptyList(),
    val draft: JournalDraft? = null,
    val work: Work? = null,
    val recoveryProblem: GraphProblem? = null,
    val revision: Long = 0,
    val lastAddedId: String? = null,
    val lastAddedTodo: Boolean = false,
) {
    enum class Work { Loading, Capturing, Adding, Discarding }

    val blocksGraphChange: Boolean get() = work in listOf(Work.Capturing, Work.Adding, Work.Discarding) ||
        draft?.needsCapture == true
}

/** One active graph lease. Capture updates the recovery store, Add updates the graph. */
internal class JournalController(
    private val repository: JournalRepository,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow<JournalSession?>(null)
    val state = mutableState.asStateFlow()

    fun enter(session: SessionId, graph: GraphId) {
        if (state.value?.session == session) return
        mutableState.value = JournalSession(session, graph)
        load(session)
    }

    fun blocksGraphChange(graph: GraphId?): Boolean =
        state.value?.let { it.graph == graph && it.blocksGraphChange } == true

    fun load(session: SessionId) {
        val current = current(session)?.takeIf { it.draft == null && it.work == null } ?: return
        mutableState.value = current.copy(work = JournalSession.Work.Loading, recoveryProblem = null)
        scope.launch {
            val result = repository.listJournalDrafts(session)
            val latest = current(session) ?: return@launch
            mutableState.value = when (result) {
                is GraphResult.Ok -> latest.copy(ready = true, loadedDrafts = result.value, work = null)
                is GraphResult.Failed -> latest.copy(work = null, recoveryProblem = result.problem)
            }
        }
    }

    fun resume(session: SessionId, id: String) {
        val current = current(session)?.takeIf { it.work == null && it.draft == null } ?: return
        val stored = current.loadedDrafts.firstOrNull { it.id == id } ?: return
        mutableState.value = current.copy(
            loadedDrafts = current.loadedDrafts.filterNot { it.id == id },
            draft = JournalDraft(
                id = stored.id, date = LocalDate.parse(stored.date), value = TextFieldValue(stored.content),
                saved = stored, sealedForRetry = stored.conflict,
                problem = GraphProblem.Conflict.takeIf { stored.conflict },
                todo = stored.todo,
            ),
            recoveryProblem = null,
        )
    }

    /** Preserve a different day's draft in recovery rather than silently
     * retargeting its text or resubmitting an uncertain write. Changing a
     * draft's Todo intent only applies to an acknowledged, inactive draft. */
    fun prepareCapture(session: SessionId, today: LocalDate, todo: Boolean = false): Boolean {
        val current = current(session)?.takeIf { it.ready && it.work == null } ?: return false
        val draft = current.draft ?: return true
        if (draft.date == today) {
            if (draft.todo == todo) return true
            val stored = draft.saved ?: return false
            if (stored.content != draft.value.text || draft.sealedForRetry || draft.value.composition != null) return false
            val converted = draft.copy(todo = todo)
            mutableState.value = current.copy(draft = converted)
            if (converted.needsCapture) capture(session)
            return true
        }
        val stored = draft.saved ?: return false
        if (draft.needsCapture || draft.sealedForRetry || draft.value.composition != null) return false
        mutableState.value = current.copy(draft = null, loadedDrafts = current.loadedDrafts + stored)
        return true
    }

    fun finishCapture(session: SessionId) {
        val draft = current(session)?.draft ?: return
        if (draft.value.composition != null) edit(session, draft.date, draft.value.copy(composition = null))
    }

    fun edit(session: SessionId, date: LocalDate, value: TextFieldValue, todo: Boolean = false) {
        val current = current(session)?.takeIf {
            it.ready && it.work in listOf(null, JournalSession.Work.Capturing) && it.draft?.sealedForRetry != true
        } ?: return
        val before = current.draft
        val draft = if (before == null) {
            if (value.text.isEmpty()) return
            JournalDraft(UUID.randomUUID().toString(), date, value, todo = todo)
        } else before.copy(value = value)
        mutableState.value = current.copy(draft = draft)
        if (draft.needsCapture && value.composition == null) capture(session)
    }

    fun capture(session: SessionId) {
        val current = current(session)?.takeIf {
            it.work == null && it.draft?.needsCapture == true && it.draft.value.composition == null
        } ?: return
        mutableState.value = current.copy(work = JournalSession.Work.Capturing, recoveryProblem = null)
        scope.launch {
            while (true) {
                val draft = current(session)?.draft ?: return@launch
                val result = repository.captureJournalDraft(session, draft.id, draft.date.toString(), draft.value.text, draft.todo)
                val latest = current(session) ?: return@launch
                val edited = checkNotNull(latest.draft)
                when (result) {
                    is GraphResult.Ok -> {
                        val acknowledged = edited.copy(saved = result.value)
                        val more = acknowledged.needsCapture && acknowledged.value.composition == null
                        mutableState.value = latest.copy(
                            draft = acknowledged.takeUnless { !it.needsCapture && it.value.text.isEmpty() },
                            work = JournalSession.Work.Capturing.takeIf { more },
                        )
                        if (!more) return@launch
                    }
                    is GraphResult.Failed -> {
                        mutableState.value = latest.copy(work = null, recoveryProblem = result.problem)
                        return@launch
                    }
                }
            }
        }
    }

    fun discard(session: SessionId) {
        val current = current(session)?.takeIf { it.work == null } ?: return
        val draft = current.draft ?: return
        val stored = draft.saved
        if (stored == null) {
            mutableState.value = current.copy(draft = null, recoveryProblem = null)
            return
        }
        mutableState.value = current.copy(work = JournalSession.Work.Discarding, recoveryProblem = null)
        scope.launch {
            val result = repository.discardJournalDraft(session, stored.id, stored.version)
            val latest = current(session) ?: return@launch
            mutableState.value = when (result) {
                is GraphResult.Ok -> latest.copy(draft = null, work = null, revision = latest.revision + 1)
                is GraphResult.Failed -> latest.copy(work = null, recoveryProblem = result.problem)
            }
        }
    }

    fun add(session: SessionId) {
        val current = current(session)?.takeIf { it.work == null } ?: return
        val draft = current.draft?.takeIf { it.canAdd } ?: return
        val stored = checkNotNull(draft.saved)
        mutableState.value = current.copy(
            draft = draft.copy(sealedForRetry = true, problem = null),
            work = JournalSession.Work.Adding, recoveryProblem = null,
        )
        scope.launch {
            try {
                when (val result = repository.appendJournalBlock(session, stored.date, stored.id, stored.content, draft.todo)) {
                    is GraphResult.Ok -> {
                        // A lost cleanup acknowledgement leaves a record that listing can
                        // reconcile against the committed block. Never resubmit with a new UUID.
                        val cleanup = repository.discardJournalDraft(session, stored.id, stored.version)
                        val latest = current(session) ?: return@launch
                        mutableState.value = latest.copy(
                            draft = null, work = null, revision = latest.revision + 1,
                            lastAddedId = stored.id, lastAddedTodo = draft.todo,
                            recoveryProblem = (cleanup as? GraphResult.Failed)?.problem,
                        )
                    }
                    is GraphResult.Failed -> rejectAdd(session, result.problem)
                }
            } catch (cancelled: CancellationException) {
                rejectAdd(session, GraphProblem.Internal)
                throw cancelled
            }
        }
    }

    private fun rejectAdd(session: SessionId, problem: GraphProblem) {
        val latest = current(session) ?: return
        mutableState.value = latest.copy(draft = latest.draft?.copy(problem = problem), work = null)
    }

    private fun current(session: SessionId): JournalSession? = state.value?.takeIf { it.session == session }
}
