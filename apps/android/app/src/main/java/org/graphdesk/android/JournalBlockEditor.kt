package org.graphdesk.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.graphdesk.ffi.JournalBlockAction
import org.graphdesk.ffi.JournalDropPlacement
import org.graphdesk.ffi.JournalTaskPriority
import org.graphdesk.ffi.JournalTaskState
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.StoredJournalEdit
import org.graphdesk.ffi.WorkspaceBlock
import java.util.UUID

internal interface JournalEditRepository {
    suspend fun startJournalLine(session: SessionId, date: String, id: String): GraphResult<JournalStructureResult>
    suspend fun changeJournalStructure(
        session: SessionId, date: String, id: String, action: JournalBlockAction,
    ): GraphResult<JournalStructureResult>
    suspend fun reorderJournalSiblings(
        session: SessionId, date: String, ids: List<String>, before: String?,
    ): GraphResult<JournalStructureResult>
    suspend fun moveJournalSubtrees(
        session: SessionId, date: String, ids: List<String>, target: String, placement: JournalDropPlacement,
    ): GraphResult<JournalStructureResult>
    suspend fun changeJournalIndent(
        session: SessionId, date: String, ids: List<String>, increase: Boolean,
    ): GraphResult<JournalStructureResult>
    suspend fun changeJournalTaskStatus(
        session: SessionId, date: String, id: String, expected: String?, status: String?,
    ): GraphResult<JournalStructureResult>
    suspend fun setJournalTaskPriority(session: SessionId, date: String, id: String, priority: JournalTaskPriority?): GraphResult<JournalStructureResult>
    suspend fun listJournalEdits(session: SessionId): GraphResult<List<StoredJournalEdit>>
    suspend fun captureJournalEdit(session: SessionId, page: String, base: BlockSnapshot, content: String): GraphResult<StoredJournalEdit>
    suspend fun saveJournalEdit(session: SessionId, date: String, base: BlockSnapshot, content: String): GraphResult<BlockSnapshot>
    suspend fun discardJournalEdit(session: SessionId, edit: StoredJournalEdit): GraphResult<Unit>
}

internal data class JournalBlockEdit(
    val page: String,
    val date: String,
    val base: BlockSnapshot,
    val value: TextFieldValue,
    val captured: StoredJournalEdit? = null,
    val pending: SaveIntent? = null,
    val saveRequested: Boolean = false,
    val saveProblem: GraphProblem? = null,
    val recoveryProblem: GraphProblem? = null,
    val discarding: Boolean = false,
    val awaitingOutline: Boolean = false,
) {
    val dirty get() = value.text != base.content
    val needsCapture get() = (dirty || pending?.let { it.content != value.text } == true) &&
        (captured?.base?.snapshotForEdit() != base || captured?.content != value.text)
    val conflict get() = saveProblem == GraphProblem.Conflict || saveProblem == GraphProblem.NotFound
}

internal data class JournalBlockEditState(
    val session: SessionId,
    val focus: String? = null,
    val edits: Map<String, JournalBlockEdit> = emptyMap(),
    val working: Set<String> = emptySet(),
    val recovered: List<StoredJournalEdit> = emptyList(),
    val recoveryProblem: GraphProblem? = null,
    val loading: Boolean = false,
    val ready: Boolean = false,
    val revision: Long = 0,
    val structureTarget: String? = null,
    val structureProblem: Pair<String, GraphProblem>? = null,
    val line: JournalLineRequest? = null,
    val structureResult: JournalStructureResult? = null,
) {
    val blocksGraphChange get() = structureTarget != null || working.isNotEmpty() || edits.values.any { edit ->
        edit.needsCapture || (edit.dirty || edit.pending != null) && edit.saveProblem == null
    }
}

internal data class JournalTaskChange(
    val session: SessionId, val date: String, val id: String,
    val previous: String?, val status: String?,
)

/** Main-confined editor. Each block serializes its own capture, CAS save and cleanup. */
internal class JournalBlockEditor(
    private val repository: JournalEditRepository,
    private val scope: CoroutineScope,
    private val pauseMs: Long = 450,
) {
    private val mutableState = MutableStateFlow<JournalBlockEditState?>(null)
    val state = mutableState.asStateFlow()
    private val mutableTaskChange = MutableStateFlow<JournalTaskChange?>(null)
    val taskChange = mutableTaskChange.asStateFlow()
    private val timers = mutableMapOf<String, Job>()
    private val lineIds = mutableMapOf<String, String>()

    fun focusChanges(session: SessionId) = state.map { it?.takeIf { current -> current.session == session }?.focus }
        .distinctUntilChanged()

    fun refreshes(session: SessionId) = state.map { it?.takeIf { current -> current.session == session }?.let {
        JournalOutlineRefresh(it.ready, it.revision, it.structureResult)
    } }.distinctUntilChanged()

    fun lineState(session: SessionId, date: String) = state.map { current ->
        current?.takeIf { it.session == session }?.line?.takeIf { it.date == date }
    }.distinctUntilChanged()

    fun recovery(session: SessionId) = state.map { it?.takeIf { current -> current.session == session }?.let {
        JournalEditRecoveryState(it.recovered, it.recoveryProblem, it.loading)
    } }.distinctUntilChanged()

    fun rowState(session: SessionId, id: String) = state.map { current ->
        current?.takeIf { it.session == session }?.let {
            JournalRowState(
                focused = it.focus == id, edit = it.edits[id],
                structuring = it.structureTarget == id,
                problem = it.structureProblem?.takeIf { (target, _) -> target == id }?.second,
                hasErrorWork = id in it.working && it.edits[id]?.let { edit ->
                    edit.saveProblem != null || edit.recoveryProblem != null
                } == true,
            )
        }
    }.distinctUntilChanged()

    fun startLine(session: SessionId, date: String) {
        val current = current(session)?.takeIf { it.ready && it.structureTarget == null } ?: return
        val visibleLine = current.structureResult?.takeIf { it.outline.page.journalDate == date }?.focusId
        if (visibleLine != null && current.focus == visibleLine &&
            current.edits[visibleLine]?.value?.text == ""
        ) return

        val id = lineIds.getOrPut(date) { UUID.randomUUID().toString() }
        mutableState.value = current.copy(structureTarget = id, line = JournalLineRequest(date, follow = true))
        scope.launch {
            val result = repository.startJournalLine(session, date, id)
            val latest = current(session) ?: return@launch
            when (result) {
                is GraphResult.Ok -> {
                    lineIds.remove(date)
                    applyStructure(latest.copy(line = null), result.value, date, latest.line?.follow == true)
                }
                is GraphResult.Failed -> {
                    mutableState.value = latest.copy(
                        structureTarget = null, line = JournalLineRequest(date, follow = false, problem = result.problem),
                    )
                }
            }
        }
    }

    fun leaveLine(session: SessionId, date: String? = null) {
        val current = current(session) ?: return
        val line = current.line?.takeIf { it.follow && (date == null || it.date == date) } ?: return
        mutableState.value = current.copy(line = line.copy(follow = false))
    }

    fun changeStructure(session: SessionId, id: String, action: JournalBlockAction) {
        val current = current(session)?.takeIf { it.focus == id } ?: return
        val date = current.edits[id]?.date ?: return
        changeStructure(session, id, action, date)
    }

    fun changeStructure(session: SessionId, id: String, action: JournalBlockAction, date: String) {
        runStructure(session, listOf(id), date, followFocus = true) {
            repository.changeJournalStructure(session, date, id, action)
        }
    }

    fun reorderSiblings(
        session: SessionId, date: String, ids: List<String>, before: String?,
        onFinished: (Boolean) -> Unit = {},
    ) {
        val state = current(session)
        if (ids.any { state?.edits?.get(it)?.value?.composition != null }) {
            onFinished(false)
            return
        }
        runStructure(session, ids, date, followFocus = false, onFinished = onFinished) {
            repository.reorderJournalSiblings(session, date, ids, before)
        }
    }

    fun changeIndent(
        session: SessionId, date: String, ids: List<String>, increase: Boolean,
        onFinished: (Boolean) -> Unit = {},
    ) {
        runStructure(session, ids, date, followFocus = false, onFinished = onFinished) {
            repository.changeJournalIndent(session, date, ids, increase)
        }
    }

    fun moveSubtrees(session: SessionId, date: String, ids: List<String>, drop: JournalTreeDrop) {
        runStructure(session, ids, date, followFocus = false) {
            repository.moveJournalSubtrees(session, date, ids, drop.targetId, drop.placement)
        }
    }

    fun setTaskState(session: SessionId, date: String, block: WorkspaceBlock, status: JournalTaskState) =
        changeTaskStatus(session, date, block, status.storageStatus)

    fun toggleTodo(session: SessionId, date: String, block: WorkspaceBlock) =
        changeTaskStatus(session, date, block, "todo".takeUnless { it == block.taskStatus })

    private fun changeTaskStatus(session: SessionId, date: String, block: WorkspaceBlock, status: String?) {
        if (block.taskStatus == status) return
        val change = JournalTaskChange(session, date, block.id, block.taskStatus, status)
        runStructure(session, listOf(block.id), date, followFocus = false, onFinished = { saved ->
            if (saved) mutableTaskChange.value = change
        }) {
            repository.changeJournalTaskStatus(session, date, block.id, change.previous, status)
        }
    }

    fun dismissTaskChange(change: JournalTaskChange) {
        if (mutableTaskChange.value === change) mutableTaskChange.value = null
    }

    fun undoTaskChange(change: JournalTaskChange, onFinished: (Boolean) -> Unit) {
        if (mutableTaskChange.value !== change) {
            onFinished(false)
            return
        }
        dismissTaskChange(change)
        runStructure(change.session, listOf(change.id), change.date, followFocus = false, onFinished = onFinished) {
            repository.changeJournalTaskStatus(change.session, change.date, change.id, change.status, change.previous)
        }
    }

    fun setTaskPriority(session: SessionId, date: String, id: String, priority: JournalTaskPriority?) {
        runStructure(session, listOf(id), date, followFocus = false) {
            repository.setJournalTaskPriority(session, date, id, priority)
        }
    }

    fun insertionTarget(session: SessionId, id: String): TextFieldValue? =
        current(session)?.takeIf { it.focus == id && it.structureTarget == null }?.edits?.get(id)
            ?.takeUnless { it.conflict || it.discarding }?.value

    fun insertAtSelection(session: SessionId, id: String, text: String, target: TextFieldValue): Boolean {
        val current = insertionTarget(session, id) ?: return false
        if (current.text != target.text || current.composition != target.composition) return false
        change(session, id, insertJournalText(target, text))
        return true
    }

    fun structureBusy(session: SessionId) = state.map { it?.session == session && it.structureTarget != null }
        .distinctUntilChanged()

    private fun runStructure(
        session: SessionId, ids: List<String>, date: String, followFocus: Boolean,
        onFinished: (Boolean) -> Unit = {},
        change: suspend () -> GraphResult<JournalStructureResult>,
    ) {
        val target = ids.firstOrNull()
        val current = current(session)?.takeIf { it.ready && it.structureTarget == null }
        if (target == null || current == null) {
            onFinished(false)
            return
        }
        val affected = ids.toSet()
        if (ids.any { id -> current.edits[id]?.let {
                it.conflict || it.discarding || it.saveProblem != null || it.recoveryProblem != null
            } == true } || current.recovered.any { it.base.id.value in affected }
        ) {
            mutableState.value = current.copy(structureProblem = target to GraphProblem.Conflict)
            onFinished(false)
            return
        }
        mutableState.value = current.copy(structureTarget = target, structureProblem = null)
        ids.filter { it in current.edits }.forEach { finishInput(session, it) }
        scope.launch {
            val afterSave = state.first { it?.session != session || it.working.none(affected::contains) }
            if (afterSave?.session != session) {
                onFinished(false)
                return@launch
            }
            val failed = ids.mapNotNull(afterSave.edits::get).firstOrNull {
                it.dirty || it.pending != null || it.saveProblem != null || it.recoveryProblem != null
            }
            if (failed != null) {
                mutableState.value = afterSave.copy(
                    structureTarget = null,
                    structureProblem = target to (failed.saveProblem ?: failed.recoveryProblem ?: GraphProblem.Internal),
                )
                onFinished(false)
                return@launch
            }
            val result = change()
            val latest = current(session)
            if (latest == null) {
                onFinished(false)
                return@launch
            }
            when (result) {
                is GraphResult.Ok -> applyStructure(latest, result.value, date, followFocus && latest.focus == target)
                is GraphResult.Failed -> mutableState.value = latest.copy(
                    structureTarget = null, structureProblem = target to result.problem,
                )
            }
            onFinished(result is GraphResult.Ok)
        }
    }

    private fun applyStructure(latest: JournalBlockEditState, changed: JournalStructureResult, date: String, follow: Boolean) {
        val focused = changed.outline.blocks.firstOrNull { it.id == changed.focusId }.takeIf { follow }
        val previous = latest.focus
        val edits = if (focused == null || focused.id == previous) latest.edits else latest.edits + (
            focused.id to JournalBlockEdit(
                changed.outline.page.id, date, BlockSnapshot(focused.id, focused.content, focused.revision),
                textField(focused.content),
            )
        )
        mutableState.value = latest.copy(
            focus = focused?.id ?: previous,
            edits = edits, structureTarget = null, structureResult = changed, revision = latest.revision + 1,
        )
        if (focused != null && previous != null && previous != focused.id) finishInput(latest.session, previous)
    }

    fun enter(session: SessionId) {
        if (state.value?.session == session) return
        mutableTaskChange.value = null
        timers.values.forEach { it.cancel() }
        timers.clear()
        lineIds.clear()
        mutableState.value = JournalBlockEditState(session)
        loadRecovery(session)
    }

    fun loadRecovery(session: SessionId) {
        val current = current(session)?.takeUnless { it.loading } ?: return
        mutableState.value = current.copy(loading = true, recoveryProblem = null)
        scope.launch {
            val result = repository.listJournalEdits(session)
            val latest = current(session) ?: return@launch
            mutableState.value = when (result) {
                is GraphResult.Ok -> latest.copy(
                    recovered = result.value.filterNot { it.base.id.value in latest.edits }, loading = false, ready = true,
                )
                is GraphResult.Failed -> latest.copy(loading = false, recoveryProblem = result.problem)
            }
        }
    }

    fun observeOutline(session: SessionId, page: String, blocks: List<WorkspaceBlock>) {
        val current = current(session) ?: return
        val awaiting = current.edits.values.filter { it.page == page && it.awaitingOutline }
        if (awaiting.isEmpty()) return
        val byId = blocks.associateBy { it.id }
        val updated = current.edits.toMutableMap()
        for (edit in awaiting) {
            val id = edit.base.id
            if ((byId[id]?.revision ?: -1L) < edit.base.revision) continue
            if (id != current.focus && id !in current.working && edit.settled) updated.remove(id)
            else updated[id] = edit.copy(awaitingOutline = false)
        }
        mutableState.value = current.copy(edits = updated)
    }

    fun begin(session: SessionId, page: String, date: String, block: WorkspaceBlock) {
        val current = current(session)?.takeIf { it.ready } ?: return
        val id = block.id
        if (current.focus == id || current.structureTarget != null || current.edits[id]?.discarding == true) return
        val previous = current.focus
        val stored = current.recovered.firstOrNull { it.base.id.value == id && !it.conflict }
        val edit = current.edits[id] ?: stored?.toEdit() ?: JournalBlockEdit(
            page, date, BlockSnapshot(id, block.content, block.revision), textField(block.content),
        )
        mutableState.value = current.copy(
            focus = id, edits = current.edits + (id to edit), structureProblem = null,
            recovered = if (stored == null) current.recovered else current.recovered.filterNot { it.id == stored.id },
        )
        if (previous != null) finishInput(session, previous)
    }

    fun resume(session: SessionId, record: StoredJournalEdit) {
        val current = current(session) ?: return
        val id = record.base.id.value
        if (record.conflict || record.date == null || id in current.edits || record !in current.recovered) return
        val previous = current.focus
        mutableState.value = current.copy(
            focus = id, edits = current.edits + (id to record.toEdit()),
            recovered = current.recovered.filterNot { it.id == record.id },
        )
        if (previous != null) finishInput(session, previous)
    }

    fun change(session: SessionId, id: String, value: TextFieldValue) {
        val current = current(session)?.takeIf { it.focus == id } ?: return
        val edit = current.edits[id] ?: return
        if (edit.value == value || edit.conflict || edit.discarding) return
        val changed = edit.value.text != value.text || edit.value.composition != value.composition
        update(session, id) { it.copy(
            value = value, saveRequested = if (changed) false else it.saveRequested,
            recoveryProblem = if (changed) null else it.recoveryProblem,
        ) }
        if (!changed) return
        timers.remove(id)?.cancel()
        if (value.composition != null) return
        runWork(session, id)
        timers[id] = scope.launch {
            delay(pauseMs)
            requestSave(session, id)
        }
    }

    fun exit(session: SessionId, id: String? = current(session)?.focus) {
        val current = current(session) ?: return
        if (id == null || current.focus != id) return
        mutableState.value = current.copy(focus = null)
        finishInput(session, id)
    }

    fun flush(session: SessionId) {
        current(session)?.edits?.keys?.forEach { finishInput(session, it) }
    }

    private fun finishInput(session: SessionId, id: String) {
        update(session, id) { edit ->
            if (edit.value.composition == null) edit else edit.copy(value = edit.value.copy(composition = null))
        }
        requestSave(session, id)
    }

    fun retry(session: SessionId, id: String) {
        if (current(session)?.edits?.get(id)?.conflict != false) return
        update(session, id) { it.copy(saveProblem = null, recoveryProblem = null) }
        requestSave(session, id)
    }

    fun discardRecovered(session: SessionId, record: StoredJournalEdit) {
        val current = current(session) ?: return
        if (record !in current.recovered) return
        scope.launch {
            val result = repository.discardJournalEdit(session, record)
            val latest = current(session) ?: return@launch
            mutableState.value = when (result) {
                is GraphResult.Ok -> latest.copy(recovered = latest.recovered.filterNot { it == record }, recoveryProblem = null)
                is GraphResult.Failed -> latest.copy(recoveryProblem = result.problem)
            }
        }
    }

    fun discardEdit(session: SessionId, id: String) {
        val current = current(session)?.takeUnless { id in it.working } ?: return
        val edit = current.edits[id] ?: return
        timers.remove(id)?.cancel()
        // The text resets only after its captured recovery record is removed.
        mutableState.value = current.copy(
            working = current.working + id, edits = current.edits + (id to edit.copy(discarding = true)),
        )
        scope.launch {
            val result = edit.captured?.let { repository.discardJournalEdit(session, it) } ?: GraphResult.Ok(Unit)
            val latest = current(session) ?: return@launch
            mutableState.value = when (result) {
                is GraphResult.Ok -> latest.copy(
                    focus = latest.focus.takeUnless { it == id }, edits = latest.edits - id,
                    working = latest.working - id, revision = latest.revision + 1,
                )
                is GraphResult.Failed -> latest.copy(
                    edits = latest.edits + (id to edit.copy(recoveryProblem = result.problem)), working = latest.working - id,
                )
            }
        }
    }

    private fun requestSave(session: SessionId, id: String) {
        if (current(session)?.edits?.containsKey(id) != true) return
        timers.remove(id)?.cancel()
        update(session, id) { it.copy(saveRequested = true) }
        runWork(session, id)
    }

    private fun runWork(session: SessionId, id: String) {
        val current = current(session)?.takeUnless { id in it.working } ?: return
        mutableState.value = current.copy(working = current.working + id)
        scope.launch {
            try {
                while (true) {
                    val edit = current(session)?.edits?.get(id) ?: break
                    if (edit.value.composition != null || edit.recoveryProblem != null) break
                    if (edit.needsCapture) {
                        if (!capture(session, id, edit)) break
                    } else if (edit.saveRequested && edit.saveProblem == null && (edit.pending != null || edit.dirty)) {
                        save(session, id, edit)
                    } else if (!edit.dirty && edit.pending == null && edit.captured != null) {
                        val result = repository.discardJournalEdit(session, edit.captured)
                        update(session, id) { latest -> when (result) {
                            is GraphResult.Ok -> latest.copy(captured = null)
                            is GraphResult.Failed -> latest.copy(recoveryProblem = result.problem)
                        } }
                    } else {
                        break
                    }
                }
            } finally {
                val latest = current(session)
                if (latest != null) {
                    val edit = latest.edits[id]
                    val removable = latest.focus != id && edit?.let { it.settled && !it.awaitingOutline } == true
                    mutableState.value = latest.copy(
                        working = latest.working - id,
                        edits = if (removable) latest.edits - id else latest.edits,
                    )
                }
            }
        }
    }

    private suspend fun capture(session: SessionId, id: String, edit: JournalBlockEdit): Boolean {
        return when (val result = repository.captureJournalEdit(session, edit.page, edit.base, edit.value.text)) {
            is GraphResult.Ok -> {
                update(session, id) { it.copy(captured = result.value) }
                if (edit.captured != null && edit.captured.id != result.value.id) {
                    repository.discardJournalEdit(session, edit.captured)
                }
                true
            }
            is GraphResult.Failed -> {
                update(session, id) { it.copy(recoveryProblem = result.problem) }
                false
            }
        }
    }

    private suspend fun save(session: SessionId, id: String, edit: JournalBlockEdit) {
        val intent = edit.pending ?: SaveIntent(edit.base, edit.value.text)
        update(session, id) { it.copy(pending = intent, saveRequested = false) }
        when (val result = repository.saveJournalEdit(session, edit.date, intent.base, intent.content)) {
            is GraphResult.Failed -> update(session, id) { it.copy(saveProblem = result.problem) }
            is GraphResult.Ok -> {
                val latest = current(session) ?: return
                val currentEdit = latest.edits[id] ?: return
                mutableState.value = latest.copy(
                    edits = latest.edits + (id to currentEdit.copy(
                        base = result.value, pending = null, saveProblem = null, awaitingOutline = true,
                        saveRequested = currentEdit.saveRequested ||
                            (edit.pending != null || latest.focus != id) && currentEdit.value.text != result.value.content,
                    )),
                    revision = latest.revision + 1,
                )
            }
        }
    }

    private fun update(session: SessionId, id: String, change: (JournalBlockEdit) -> JournalBlockEdit) {
        val state = current(session) ?: return
        val edit = state.edits[id] ?: return
        mutableState.value = state.copy(edits = state.edits + (id to change(edit)))
    }

    private fun current(session: SessionId) = state.value?.takeIf { it.session == session }
}

internal data class JournalLineRequest(val date: String, val follow: Boolean, val problem: GraphProblem? = null)

internal data class JournalOutlineRefresh(val ready: Boolean, val revision: Long, val structure: JournalStructureResult?)

internal data class JournalEditRecoveryState(
    val recovered: List<StoredJournalEdit>, val recoveryProblem: GraphProblem?, val loading: Boolean,
)

internal data class JournalRowState(
    val focused: Boolean,
    val edit: JournalBlockEdit?,
    val structuring: Boolean,
    val problem: GraphProblem?,
    val hasErrorWork: Boolean,
)

private val JournalBlockEdit.settled get() =
    !dirty && pending == null && captured == null && saveProblem == null && recoveryProblem == null

private fun StoredJournalEdit.toEdit() = JournalBlockEdit(pageId, checkNotNull(date), base.snapshotForEdit(), textField(content), captured = this)
private fun org.graphdesk.ffi.BlockSnapshot.snapshotForEdit() = BlockSnapshot(id.value, content, revision)
private fun textField(content: String) = TextFieldValue(content, selection = TextRange(content.length))

internal fun insertJournalText(value: TextFieldValue, insertion: String): TextFieldValue {
    val start = value.selection.min
    val end = value.selection.max
    val before = if (start > 0 && !value.text[start - 1].isWhitespace()) " " else ""
    val after = if (end < value.text.length && !value.text[end].isWhitespace()) " " else ""
    val text = value.text.replaceRange(start, end, before + insertion + after)
    return TextFieldValue(text, selection = TextRange(start + before.length + insertion.length + after.length))
}
