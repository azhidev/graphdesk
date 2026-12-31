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
    val attempts: List<CaptureAttempt> = emptyList(),
    val receiptOnly: Set<String> = emptySet(),
    val lastAddedBlockId: String? = null,
    val lastAddedId: String? = null,
    val lastAddedTodo: Boolean = false,
) {
    enum class Work { Loading, Capturing, Adding, Discarding }

    val reservedDays: Set<String> get() = buildSet {
        attempts.forEach { add(it.date) }
        if (work == Work.Adding) draft?.let { add(it.date.toString()) }
    }

    val blocksGraphChange: Boolean get() = work in listOf(Work.Capturing, Work.Adding, Work.Discarding) ||
        draft?.needsCapture == true
}

/** One active graph lease. Capture updates the recovery store, Add updates the graph. */
internal class JournalController(
    private val repository: JournalRepository,
    private val scope: CoroutineScope,
    private val templates: CaptureIntegration,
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
            try {
                val attempts = templates.store.load(current.graph.value)
                if (current(session) == null) return@launch
                val result = repository.listJournalDrafts(session)
                val latest = current(session) ?: return@launch
                mutableState.value = when (result) {
                    is GraphResult.Ok -> {
                        val drafts = result.value
                        val missing = attempts.filter { attempt ->
                            val stored = drafts.singleOrNull { it.id == attempt.request }
                            check(stored == null || stored == attempt.draft())
                            stored == null
                        }
                        latest.copy(ready = true, loadedDrafts = drafts + missing.map { it.draft() },
                            attempts = attempts, receiptOnly = missing.map { it.request }.toSet(), work = null)
                    }
                    is GraphResult.Failed -> latest.copy(ready = false, work = null, recoveryProblem = result.problem)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val latest = current(session) ?: return@launch
                mutableState.value = latest.copy(ready = false, work = null, recoveryProblem = GraphProblem.Storage)
            }
        }
    }

    fun resume(session: SessionId, id: String) {
        val current = current(session)?.takeIf { it.ready && it.work == null && it.draft == null } ?: return
        val stored = current.loadedDrafts.firstOrNull { it.id == id } ?: return
        if (current.attempts.any { it.date == stored.date && it.request != id }) return
        mutableState.value = current.copy(
            loadedDrafts = current.loadedDrafts.filterNot { it.id == id },
            draft = JournalDraft(
                id = stored.id, date = LocalDate.parse(stored.date), value = TextFieldValue(stored.content),
                saved = stored, sealedForRetry = stored.conflict || current.attempts.any { it.request == id },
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
        val reserved = current.attempts.firstOrNull { it.date == today.toString() }
        if (reserved != null && current.draft?.id != reserved.request) {
            // Expose the original for review before starting a second capture for this date.
            if (current.draft == null) resume(session, reserved.request)
            return false
        }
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
        if (before != null && date != before.date) return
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
            try {
                val day = TemplateDay(session, current.graph.value, stored.date)
                val attempt = checkedAttempt(day, stored)
                if (current(session) == null || !templates.active(day)) return@launch rejectAdd(session, GraphProblem.StaleSession)
                val failure = cleanup(day, stored, attempt)
                val latest = current(session) ?: return@launch
                mutableState.value = if (failure == null) latest.withoutDraft(stored)
                    else latest.copy(work = null, recoveryProblem = failure)
            } catch (cancelled: CancellationException) {
                rejectAdd(session, GraphProblem.Internal)
                throw cancelled
            } catch (_: Exception) {
                rejectAdd(session, GraphProblem.Storage)
            }
        }
    }

    private suspend fun checkedAttempt(
        day: TemplateDay, stored: StoredJournalDraft, adding: Boolean = false,
    ): CaptureAttempt? {
        val records = templates.store.load(day.graph)
        val disk = records.singleOrNull { it.request == stored.id }
        if (adding) check(records.none { it.date == day.date && it != disk })
        val latest = current(day.session) ?: return null
        val known = latest.attempts.singleOrNull { it.request == stored.id }
        check(known == null || known == disk)
        check(disk == null || disk.draft() == stored)
        if (known == null && disk != null) mutableState.value = latest.copy(attempts = latest.attempts + disk)
        return disk
    }

    private fun JournalSession.withoutDraft(stored: StoredJournalDraft) = copy(
        draft = null, work = null, revision = revision + 1,
        attempts = attempts.filterNot { it.request == stored.id }, receiptOnly = receiptOnly - stored.id,
    )

    // The receipt is removed last. A failed second step must never turn a retry
    // into an ordinary append, even if the recovery database is now empty.
    private suspend fun cleanup(day: TemplateDay, stored: StoredJournalDraft, attempt: CaptureAttempt?): GraphProblem? {
        val session = day.session
        val before = current(session) ?: return GraphProblem.StaleSession
        if (stored.id !in before.receiptOnly) {
            val result = repository.discardJournalDraft(session, stored.id, stored.version)
            if (result is GraphResult.Failed) return result.problem
            if (attempt != null) {
                val latest = current(session) ?: return GraphProblem.StaleSession
                mutableState.value = latest.copy(receiptOnly = latest.receiptOnly + stored.id)
            }
        }
        if (attempt != null) {
            if (!templates.active(day)) return GraphProblem.StaleSession
            templates.store.remove(day, attempt)
        }
        return null
    }

    fun add(session: SessionId) {
        val current = current(session)?.takeIf { it.ready && it.work == null } ?: return
        val draft = current.draft?.takeIf { it.canAdd } ?: return
        val stored = checkNotNull(draft.saved)
        val day = TemplateDay(session, current.graph.value, draft.date.toString())
        if (!templates.active(day) || stored.date != day.date || stored.id != draft.id || stored.conflict) return
        mutableState.value = current.copy(
            draft = draft.copy(sealedForRetry = true, problem = null),
            work = JournalSession.Work.Adding, recoveryProblem = null,
        )
        scope.launch {
            try {
                submit(day, stored)
            } catch (cancelled: CancellationException) {
                rejectAdd(session, GraphProblem.Internal)
                throw cancelled
            } catch (_: Exception) {
                rejectAdd(session, GraphProblem.Storage)
            }
        }
    }

    private suspend fun submit(day: TemplateDay, stored: StoredJournalDraft) {
        val session = day.session
        fun live() = current(session)?.draft?.saved == stored && templates.active(day)
        fun review() = rejectAdd(session, GraphProblem.Storage)
        // Consult the original request before any preview, including on reopen.
        val previous = checkedAttempt(day, stored, adding = true)
        if (!live() || !templates.editFree(day) || !live()) return review()
        val attempt = previous ?: run {
            val preview = templates.preview(day) ?: return review()
            if (!live()) return review()
            when (captureMode(day, preview)) {
                TemplateMode.Error -> return review()
                TemplateMode.Ordinary -> {
                    val result = repository.appendJournalBlock(session, day.date, stored.id, stored.content, stored.todo)
                    if (result is GraphResult.Failed) return rejectAdd(session, result.problem)
                    if (!live()) return review()
                    // Legacy append uses the draft UUID. Listing can reconcile a lost cleanup acknowledgement.
                    val problem = cleanup(day, stored, null)
                    complete(session, stored, stored.id, problem)
                    return
                }
                TemplateMode.Preview -> {
                    val fresh = CaptureAttempt(stored.id, day.date, preview.page?.id, preview.config.revision,
                        stored.todo, stored.content, stored.version)
                    templates.store.persist(day, fresh)
                    val latest = current(session) ?: return
                    mutableState.value = latest.copy(attempts = latest.attempts + fresh)
                    fresh
                }
            }
        }
        if (!live()) return review()
        val result = templates.commit(session, attempt.input())
        if (result !is GraphResult.Ok || !live() || !attempt.matches(result.value) ||
            !templates.adopt(day, attempt, result.value)) return review()
        if (!live() || checkedAttempt(day, stored) != attempt || !live()) return review()
        if (cleanup(day, stored, attempt) != null) return review()
        complete(session, stored, result.value.focusId, null)
    }

    private fun complete(session: SessionId, stored: StoredJournalDraft, block: String, problem: GraphProblem?) {
        val latest = current(session) ?: return
        mutableState.value = latest.withoutDraft(stored).copy(
            lastAddedId = stored.id, lastAddedBlockId = block, lastAddedTodo = stored.todo, recoveryProblem = problem,
        )
    }

    private fun rejectAdd(session: SessionId, problem: GraphProblem) {
        val latest = current(session) ?: return
        mutableState.value = latest.copy(draft = latest.draft?.copy(problem = problem), work = null)
    }

    private fun current(session: SessionId): JournalSession? = state.value?.takeIf { it.session == session }
}
