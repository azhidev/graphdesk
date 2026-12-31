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
import org.graphdesk.ffi.JournalTaskChangeReceipt
import org.graphdesk.ffi.JournalTaskPriority
import org.graphdesk.ffi.JournalTaskState
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.StoredJournalEdit
import org.graphdesk.ffi.WorkspaceBlock
import java.time.LocalDate
import java.util.UUID

// The existing date parameter is a wire scope, never a localized title. Only
// JournalController's independent single-note drafts require an actual date.
internal val org.graphdesk.ffi.WorkspacePage.editScope: String
    get() = journalDate ?: "page:$id"

internal data class CreatedJournalBlock(val pageId: String, val block: BlockSnapshot)

internal interface JournalEditRepository {
    suspend fun startJournalLine(session: SessionId, date: String, id: String): GraphResult<JournalStructureResult>
    suspend fun createJournalBlock(session: SessionId, date: String, id: String, content: String): GraphResult<CreatedJournalBlock>
    suspend fun changeJournalStructure(
        session: SessionId, date: String, id: String, action: JournalBlockAction,
    ): GraphResult<JournalStructureResult>
    suspend fun splitJournalBlock(
        session: SessionId, date: String, id: String, start: Int, end: Int,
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
    suspend fun changeJournalTaskStatusWithDateTracked(
        session: SessionId, date: String, id: String, expected: String?, status: String?,
        conversionDate: String,
    ): GraphResult<JournalTaskChangeReceipt>
    suspend fun undoJournalTaskChange(
        session: SessionId, date: String, id: String, serial: ULong,
    ): GraphResult<JournalStructureResult>
    suspend fun setJournalTaskPriority(session: SessionId, date: String, id: String, priority: JournalTaskPriority?): GraphResult<JournalStructureResult>
    suspend fun undoJournalChange(session: SessionId, date: String): GraphResult<JournalStructureResult>
    suspend fun redoJournalChange(session: SessionId, date: String): GraphResult<JournalStructureResult>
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
    val newBlock: Boolean = false,
) {
    val dirty get() = value.text != base.content
    val needsCapture get() = !newBlock && (dirty || pending?.let { it.content != value.text } == true) &&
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
    val enteringId: String? = null,
    val removingId: String? = null,
    val structureProblem: Pair<String, GraphProblem>? = null,
    val line: JournalLineRequest? = null,
    val structureResult: JournalStructureResult? = null,
    val historyDate: String? = null,
    val history: Map<String, JournalHistoryFlags> = emptyMap(),
) {
    fun locksInput(id: String) = removingId == id || structureTarget == HISTORY_TARGET || enteringId == id

    fun historyControls(): JournalHistoryState {
        val date = historyDate
        val flags = date?.let(history::get)
        val local = edits.values.filter { it.date == date }
        val pending = local.any { it.dirty || it.pending != null }
        val blocked = !ready || loading || recoveryProblem != null || structureTarget != null || enteringId != null ||
            recovered.any { it.date == date || it.date == null } || local.any {
                it.value.composition != null || it.discarding || it.saveProblem != null || it.recoveryProblem != null ||
                    it.newBlock
            }
        return JournalHistoryState(date, pending || flags?.canUndo == true, !pending && flags?.canRedo == true, blocked,
            structureProblem?.takeIf { it.first == HISTORY_TARGET }?.second)
    }

    val blocksGraphChange get() = structureTarget != null || enteringId != null || working.isNotEmpty() || edits.values.any { edit ->
        edit.needsCapture || (!edit.settled && (edit.dirty || edit.pending != null) && edit.saveProblem == null) ||
            (edit.newBlock && edit.value.text.isNotBlank())
    }
}

internal data class JournalHistoryFlags(val canUndo: Boolean, val canRedo: Boolean)

internal data class JournalHistoryState(
    val date: String?,
    val canUndo: Boolean,
    val canRedo: Boolean,
    val busy: Boolean,
    val problem: GraphProblem?,
)

internal data class JournalTaskChange(
    val session: SessionId, val date: String, val id: String,
    val previous: String?, val status: String?,
    val undoSerial: ULong,
)

/** Main-confined editor. Each block serializes its own capture, CAS save and cleanup. */
internal class JournalBlockEditor(
    private val repository: JournalEditRepository,
    private val scope: CoroutineScope,
    private val pauseMs: Long = 450,
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    private val mutableState = MutableStateFlow<JournalBlockEditState?>(null)
    val state = mutableState.asStateFlow()
    private val mutableTaskChange = MutableStateFlow<JournalTaskChange?>(null)
    val taskChange = mutableTaskChange.asStateFlow()
    private val timers = mutableMapOf<String, Job>()
    private val lineIds = mutableMapOf<String, String>()
    private val firstBlockIds = mutableMapOf<String, String>()
    private data class FieldOwner(val id: String, val token: Any)
    private var fieldOwner: FieldOwner? = null

    fun focusChanges(session: SessionId) = state.map { it?.takeIf { current -> current.session == session }?.focus }
        .distinctUntilChanged()

    fun refreshes(session: SessionId) = state.map { it?.takeIf { current -> current.session == session }?.let {
        JournalOutlineRefresh(it.ready, it.revision, it.structureResult)
    } }.distinctUntilChanged()

    fun lineState(session: SessionId, date: String) = state.map { current ->
        current?.takeIf { it.session == session }?.line?.takeIf { it.date == date }
    }.distinctUntilChanged()

    fun pendingBlockIds(session: SessionId, date: String) = state.map { current ->
        if (current == null || current.session != session) emptySet<String>()
        else current.edits.values
            .filter { it.date == date && (it.newBlock || it.awaitingOutline) }
            .mapTo(linkedSetOf<String>()) { it.base.id }
    }.distinctUntilChanged()

    fun recovery(session: SessionId) = state.map { it?.takeIf { current -> current.session == session }?.let {
        JournalEditRecoveryState(it.recovered, it.recoveryProblem, it.loading)
    } }.distinctUntilChanged()

    fun rowState(session: SessionId, id: String) = state.map { current ->
        current?.takeIf { it.session == session }?.let {
            JournalRowState(
                focused = it.focus == id, edit = it.edits[id],
                structuring = it.structureTarget == id,
                inputLocked = it.locksInput(id) && it.focus == id,
                problem = it.structureProblem?.takeIf { (target, _) -> target == id }?.second,
                hasErrorWork = id in it.working && it.edits[id]?.let { edit ->
                    edit.saveProblem != null || edit.recoveryProblem != null
                } == true,
            )
        }
    }.distinctUntilChanged()

    fun startLine(session: SessionId, date: String) {
        val current = current(session)?.takeIf {
            it.ready && it.structureTarget == null && it.enteringId == null
        } ?: return
        val visibleLine = current.structureResult?.takeIf { it.outline.page.editScope == date }?.focusId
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

    fun startFirstBlock(session: SessionId, date: String) {
        val current = current(session)?.takeIf {
            it.ready && it.structureTarget == null && it.enteringId == null
        } ?: return
        val id = firstBlockIds.getOrPut(date) { UUID.randomUUID().toString() }
        val existing = current.edits[id]
        if (existing != null && !existing.newBlock) {
            if (firstBlockIds[date] == id) firstBlockIds.remove(date)
            return
        }
        if (current.focus == id && existing?.newBlock == true) return
        val previous = current.focus
        val edit = existing ?: JournalBlockEdit(
            page = "", date = date, base = BlockSnapshot(id, "", 0), value = textField(""), newBlock = true,
        )
        mutableState.value = current.copy(
            focus = id, historyDate = date, edits = current.edits + (id to edit), structureProblem = null,
        )
        if (previous != null && previous != id) finishInput(session, previous)
    }

    fun leaveLine(session: SessionId, date: String? = null) {
        val current = current(session) ?: return
        val line = current.line?.takeIf { it.follow && (date == null || it.date == date) } ?: return
        mutableState.value = current.copy(line = line.copy(follow = false))
    }

    fun enterBlock(session: SessionId, id: String, onBeforeStart: () -> Unit = {}) {
        val current = current(session)?.takeIf {
            it.focus == id && it.ready && it.structureTarget == null && it.enteringId == null
        } ?: return
        val edit = current.edits[id] ?: return
        if (edit.conflict || edit.discarding || edit.saveProblem != null || edit.recoveryProblem != null) return
        val text = edit.value.text
        if (edit.newBlock) {
            if (text.isEmpty()) {
                enterBlankFirstBlock(session, id, edit, onBeforeStart)
                return
            }
            if (text.isBlank()) return
        }
        val selection = edit.value.selection
        val start = selection.min
        val end = selection.max
        val insertBefore = text.isNotEmpty() && selection.collapsed && start == 0
        val insertAfter = text.isEmpty()
        runStructure(
            session, listOf(id), edit.date, followFocus = true,
            allowNewBlock = true, entering = true, focusAtStart = true, onBeforeStart = onBeforeStart,
        ) {
            when {
                insertBefore -> repository.changeJournalStructure(session, edit.date, id, JournalBlockAction.INSERT_BEFORE)
                insertAfter -> repository.changeJournalStructure(session, edit.date, id, JournalBlockAction.INSERT_AFTER)
                else -> repository.splitJournalBlock(session, edit.date, id, start, end)
            }
        }
    }

    private fun enterBlankFirstBlock(
        session: SessionId, id: String, edit: JournalBlockEdit, onBeforeStart: () -> Unit,
    ) {
        val current = current(session)?.takeIf {
            it.focus == id && it.ready && it.structureTarget == null && it.enteringId == null
        } ?: return
        val latestEdit = current.edits[id] ?: return
        if (!latestEdit.newBlock || latestEdit.value.text.isNotEmpty()) return
        onBeforeStart()
        mutableState.value = current.copy(
            structureTarget = id, enteringId = id, removingId = null, structureProblem = null,
            // Match runStructure: choose the date at gesture time, not after navigation.
            historyDate = if (current.focus == null && current.historyDate?.startsWith("page:") == false &&
                !edit.date.startsWith("page:")) edit.date else current.historyDate,
        )
        scope.launch {
            when (val started = repository.startJournalLine(session, edit.date, id)) {
                is GraphResult.Failed -> {
                    val latest = current(session) ?: return@launch
                    mutableState.value = latest.copy(
                        structureTarget = null, enteringId = null, removingId = null,
                        structureProblem = id to started.problem,
                    )
                }
                is GraphResult.Ok -> {
                    val block = started.value.outline.blocks.firstOrNull { it.id == id }
                    if (block == null) {
                        val latest = current(session) ?: return@launch
                        mutableState.value = latest.copy(
                            structureTarget = null, enteringId = null, removingId = null,
                            structureProblem = id to GraphProblem.Internal,
                        )
                        return@launch
                    }
                    if (firstBlockIds[edit.date] == id) firstBlockIds.remove(edit.date)
                    val inserted = repository.changeJournalStructure(
                        session, edit.date, id, JournalBlockAction.INSERT_AFTER,
                    )
                    val latest = current(session) ?: return@launch
                    fun materialized(state: JournalBlockEditState): JournalBlockEditState {
                        val currentEdit = state.edits[id] ?: return state
                        return state.copy(
                            edits = state.edits + (id to currentEdit.copy(
                                page = started.value.outline.page.id,
                                base = BlockSnapshot(id, block.content, block.revision),
                                newBlock = false, pending = null, saveRequested = false,
                                saveProblem = null, awaitingOutline = true,
                            )),
                            history = state.history + (edit.date to JournalHistoryFlags(
                                started.value.outline.canUndo, started.value.outline.canRedo,
                            )),
                        )
                    }
                    val seed = materialized(latest)
                    val follow = latest.focus == id
                    when (inserted) {
                        is GraphResult.Ok -> applyStructure(
                            seed, inserted.value, edit.date, follow, focusAtStart = true,
                        )
                        is GraphResult.Failed -> applyStructure(
                            seed, started.value, edit.date, follow, focusAtStart = true,
                            structureProblem = id to inserted.problem,
                        )
                    }
                }
            }
        }
    }

    fun changeStructure(
        session: SessionId, id: String, action: JournalBlockAction,
        onBeforeStart: () -> Unit = {},
    ) {
        val current = current(session)?.takeIf { it.focus == id } ?: return
        val date = current.edits[id]?.date ?: return
        changeStructure(session, id, action, date, onBeforeStart)
    }

    fun changeStructure(
        session: SessionId, id: String, action: JournalBlockAction, date: String,
        onBeforeStart: () -> Unit = {},
    ) {
        runStructure(
            session, listOf(id), date, followFocus = true,
            removing = action == JournalBlockAction.REMOVE_EMPTY, onBeforeStart = onBeforeStart,
        ) {
            repository.changeJournalStructure(session, date, id, action)
        }
    }

    fun removeEmptyFromField(
        session: SessionId, id: String, token: Any,
        onFinished: (Boolean) -> Unit, onBeforeStart: () -> Unit,
    ) {
        val current = current(session)
        val edit = current?.edits?.get(id)
        if (current?.focus != id || fieldOwner?.token !== token || edit == null) {
            onFinished(false)
            return
        }
        runStructure(session, listOf(id), edit.date, followFocus = true, removing = true,
            onFinished = onFinished, onBeforeStart = onBeforeStart) {
            repository.changeJournalStructure(session, edit.date, id, JournalBlockAction.REMOVE_EMPTY)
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
        runStructure(
            session, ids, date, followFocus = false, preserveComposition = true, onFinished = onFinished,
        ) {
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

    fun swipeTask(session: SessionId, date: String, block: WorkspaceBlock, target: JournalTaskState) =
        changeTaskStatus(session, date, block, target.swipedStatus(block.taskStatus), preserveComposition = true)

    private fun changeTaskStatus(
        session: SessionId, date: String, block: WorkspaceBlock, status: String?,
        preserveComposition: Boolean = false,
    ) {
        if (block.taskStatus == status) return
        // Capture the device-local day at the gesture, before any pending save.
        val conversionDate = today().toString()
        var undoSerial: ULong? = null
        runStructure(
            session, listOf(block.id), date, followFocus = false,
            preserveComposition = preserveComposition, onFinished = { saved ->
                if (saved) {
                    mutableTaskChange.value = undoSerial?.let { serial ->
                        JournalTaskChange(session, date, block.id, block.taskStatus, status, serial)
                    }
                }
            },
        ) {
            when (val result = repository.changeJournalTaskStatusWithDateTracked(
                session, date, block.id, block.taskStatus, status, conversionDate,
            )) {
                is GraphResult.Ok -> {
                    undoSerial = result.value.undoSerial
                    GraphResult.Ok(result.value.structure)
                }
                is GraphResult.Failed -> result
            }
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
            repository.undoJournalTaskChange(change.session, change.date, change.id, change.undoSerial)
        }
    }

    fun setTaskPriority(session: SessionId, date: String, id: String, priority: JournalTaskPriority?) {
        runStructure(session, listOf(id), date, followFocus = false) {
            repository.setJournalTaskPriority(session, date, id, priority)
        }
    }

    fun insertionTarget(session: SessionId, id: String): TextFieldValue? =
        current(session)?.takeIf {
            it.focus == id && it.structureTarget == null && it.enteringId == null
        }?.edits?.get(id)?.takeUnless { it.conflict || it.discarding }?.value

    fun insertAtSelection(session: SessionId, id: String, text: String, target: TextFieldValue): Boolean {
        val current = insertionTarget(session, id) ?: return false
        if (current.text != target.text || current.composition != target.composition) return false
        change(session, id, insertJournalText(target, text))
        return true
    }

    /**
     * Replace one verified UTF-16 span while the block is focused and its IME
     * composition has committed. The replacement is a normal edit so autosave,
     * undo/redo and draft recovery see exactly what the author would have typed.
     */
    fun replaceRange(
        session: SessionId,
        id: String,
        start: Int,
        end: Int,
        expected: String,
        replacement: String,
        expectedBlock: String? = null,
    ): Boolean {
        val current = current(session) ?: return false
        if (current.focus != id || current.locksInput(id)) return false
        val edit = current.edits[id]?.takeUnless { it.conflict || it.discarding } ?: return false
        val value = edit.value
        if (value.composition != null) return false
        if (expectedBlock != null && value.text != expectedBlock) return false
        if (start < 0 || end < start || end > value.text.length) return false
        if (value.text.substring(start, end) != expected) return false
        val text = value.text.replaceRange(start, end, replacement)
        change(
            session,
            id,
            TextFieldValue(text, selection = TextRange(start + replacement.length), composition = null),
        )
        return true
    }

    fun structureBusy(session: SessionId) = state.map {
        it?.session == session && (it.structureTarget != null || it.enteringId != null)
    }.distinctUntilChanged()

    fun historyState(session: SessionId) = state.map { current ->
        current?.takeIf { it.session == session }?.historyControls()
    }.distinctUntilChanged()

    fun setActiveHistoryDate(session: SessionId, date: String) {
        val current = current(session) ?: return
        if (current.historyDate != date) mutableState.value = current.copy(historyDate = date)
    }

    fun clearActiveHistory(session: SessionId) {
        val current = current(session) ?: return
        if (current.historyDate == null) return
        mutableState.value = current.copy(historyDate = null, structureProblem = current.structureProblem?.takeUnless { it.first == HISTORY_TARGET })
    }

    fun observeHistory(session: SessionId, date: String, canUndo: Boolean, canRedo: Boolean) {
        val current = current(session) ?: return
        val flags = JournalHistoryFlags(canUndo, canRedo)
        if (current.history[date] == flags) return
        mutableState.value = current.copy(history = current.history + (date to flags))
    }

    fun undo(session: SessionId) = runHistory(session, redo = false)

    fun redo(session: SessionId) = runHistory(session, redo = true)

    private fun runHistory(session: SessionId, redo: Boolean) {
        val current = current(session)?.takeIf {
            it.ready && it.structureTarget == null && it.enteringId == null
        } ?: return
        val date = current.historyDate ?: return
        val controls = current.historyControls()
        if (controls.busy || (redo && !controls.canRedo) || (!redo && !controls.canUndo)) return
        if (current.edits.values.any { it.date == date && it.newBlock }) return
        val ids = current.edits.filterValues { it.date == date }.keys
        mutableState.value = current.copy(structureTarget = HISTORY_TARGET, structureProblem = null)
        ids.forEach { finishInput(session, it) }
        scope.launch {
            val afterSave = state.first { it?.session != session || it.working.none(ids::contains) }
            if (afterSave?.session != session) return@launch
            if (afterSave.historyDate != date) {
                mutableState.value = afterSave.copy(structureTarget = null)
                return@launch
            }
            val failed = afterSave.edits.values.firstOrNull {
                it.date == date && (!it.settled || it.discarding || it.value.composition != null)
            }
            if (failed != null) {
                mutableState.value = afterSave.copy(
                    structureTarget = null,
                    structureProblem = HISTORY_TARGET to (failed.saveProblem ?: failed.recoveryProblem ?: GraphProblem.Internal),
                )
                return@launch
            }
            val result = if (redo) repository.redoJournalChange(session, date)
                else repository.undoJournalChange(session, date)
            val latest = current(session) ?: return@launch
            when (result) {
                is GraphResult.Ok -> {
                    if (mutableTaskChange.value?.date == date) mutableTaskChange.value = null
                    val follow = latest.focus?.let { latest.edits[it]?.date == date } == true &&
                        result.value.focusId.isNotBlank()
                    applyStructure(latest, result.value, date, follow)
                }
                is GraphResult.Failed -> mutableState.value = latest.copy(
                    structureTarget = null, structureProblem = HISTORY_TARGET to result.problem,
                )
            }
        }
    }

    private fun runStructure(
        session: SessionId, ids: List<String>, date: String, followFocus: Boolean,
        removing: Boolean = false,
        allowNewBlock: Boolean = false,
        entering: Boolean = false,
        focusAtStart: Boolean = false,
        preserveComposition: Boolean = false,
        onFinished: (Boolean) -> Unit = {},
        onBeforeStart: () -> Unit = {},
        change: suspend () -> GraphResult<JournalStructureResult>,
    ) {
        val target = ids.firstOrNull()
        val current = current(session)?.takeIf {
            it.ready && it.structureTarget == null && it.enteringId == null
        }
        if (target == null || current == null) {
            onFinished(false)
            return
        }
        if (ids.any { current.edits[it]?.newBlock == true }) {
            val targetEdit = current.edits[target]
            if (!allowNewBlock || targetEdit == null || (targetEdit.newBlock && targetEdit.value.text.isBlank())) {
                onFinished(false)
                return
            }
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
        if (removing && current.edits[target]?.value?.let { it.text.isNotEmpty() || it.composition != null } == true) {
            onFinished(false)
            return
        }
        val preserved = if (!preserveComposition) emptySet()
            else ids.filterTo(mutableSetOf()) { current.edits[it]?.value?.composition != null }
        onBeforeStart()
        mutableState.value = current.copy(
            structureTarget = target, enteringId = target.takeIf { entering },
            removingId = target.takeIf { removing }, structureProblem = null,
            // Choose the date at gesture time, not on completion after navigation.
            historyDate = if (current.focus == null && current.historyDate?.startsWith("page:") == false &&
                !date.startsWith("page:")) date else current.historyDate,
        )
        ids.filter { it in current.edits && it !in preserved }.forEach { finishInput(session, it) }
        scope.launch {
            val afterSave = state.first { it?.session != session || it.working.none(affected::contains) }
            if (afterSave?.session != session) {
                onFinished(false)
                return@launch
            }
            val failed = ids.mapNotNull { id -> afterSave.edits[id]?.let { id to it } }.firstOrNull { (id, edit) ->
                val composing = preserveComposition && (id in preserved || edit.value.composition != null)
                edit.newBlock || edit.saveProblem != null || edit.recoveryProblem != null ||
                    !composing && (edit.dirty || edit.pending != null)
            }?.second
            if (failed != null) {
                mutableState.value = afterSave.copy(
                    structureTarget = null, enteringId = null, removingId = null,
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
                is GraphResult.Ok -> applyStructure(
                    latest, result.value, date, followFocus && latest.focus == target, focusAtStart,
                )
                is GraphResult.Failed -> mutableState.value = latest.copy(
                    structureTarget = null, enteringId = null, removingId = null,
                    structureProblem = target to result.problem,
                )
            }
            onFinished(result is GraphResult.Ok)
        }
    }

    fun adoptTemplate(session: SessionId, intent: TemplateIntent, changed: JournalStructureResult): Boolean {
        val latest = current(session) ?: return false
        val page = changed.outline.page
        val id = changed.focusId
        val block = changed.outline.blocks.singleOrNull { it.id == id } ?: return false
        if (!latest.ready || latest.loading || latest.recoveryProblem != null ||
            latest.structureTarget != null || latest.enteringId != null ||
            latest.line?.follow == true || id.isBlank() || page.journalDate != intent.date ||
            (intent.page != null && page.id != intent.page) || block.content != intent.content ||
            id in latest.working || latest.edits[id]?.let {
                !it.settled || it.discarding || it.value.composition != null || it.base.revision > block.revision ||
                    it.page != page.id || it.date != intent.date ||
                    (it.base.revision == block.revision && it.base.content != block.content)
            } == true ||
            latest.recovered.any { it.base.id.value == id }) return false
        applyStructure(latest, changed, intent.date, follow = true, templateCaret = intent.caret)
        return true
    }

    // A change callback alone is not an acknowledgement. Wait for the normal
    // editor worker to capture this exact edit against the adopted receipt.
    suspend fun acceptTemplateText(day: TemplateDay, receipt: JournalStructureResult, later: TemplateText): Boolean {
        val session = day.session
        val id = receipt.focusId
        val page = receipt.outline.page
        val block = receipt.outline.blocks.singleOrNull { it.id == id } ?: return false
        val base = BlockSnapshot(id, block.content, block.revision)
        val before = current(session) ?: return false
        val edit = before.edits[id] ?: return false
        if (before.structureResult !== receipt || before.focus != id || before.locksInput(id) ||
            before.structureTarget != null || id in before.working || page.journalDate != day.date ||
            edit.page != page.id || edit.date != day.date || edit.base != base || !edit.settled ||
            edit.value.text != block.content || edit.value.composition != null || edit.discarding) return false
        change(session, id, templateField(later.text, later.caret))
        val after = state.first { state ->
            val row = state?.edits?.get(id)
            state == null || state.session != session || state.focus != id || id !in state.working ||
                row == null || row.value.text != later.text || row.captured != null || row.recoveryProblem != null
        } ?: return false
        val row = after.edits[id] ?: return false
        if (after.session != session || after.focus != id || row.page != page.id || row.date != day.date ||
            row.value.text != later.text || row.value.composition != null || row.discarding ||
            row.recoveryProblem != null || row.saveProblem != null) return false
        if (row.base == base && base.content == later.text) return true
        val captured = row.captured ?: return false
        return row.base == base && !captured.conflict && captured.pageId == page.id &&
            (captured.date == null || captured.date == day.date) &&
            captured.base.snapshotForEdit() == base && captured.content == later.text
    }

    private fun applyStructure(
        latest: JournalBlockEditState, changed: JournalStructureResult, date: String, follow: Boolean,
        focusAtStart: Boolean = false,
        structureProblem: Pair<String, GraphProblem>? = null,
        templateCaret: Int? = null,
    ): JournalBlockEditState {
        val blocks = changed.outline.blocks
        val byId = blocks.associateBy { it.id }
        val targetId = changed.focusId.takeIf { it.isNotBlank() }?.takeIf(byId::containsKey)
        // An outline is authoritative only for its page, never the entire session.
        val page = changed.outline.page.id
        val removed = latest.edits.filter { (id, edit) ->
            edit.page == page && id !in byId && edit.settled && id !in latest.working
        }.keys
        val previous = latest.focus?.takeUnless { it in removed }
        val nextFocus = if (follow) targetId else previous
        removed.forEach {
            latest.edits[it]?.let { edit -> clearFirstBlockId(edit, it) }
            timers.remove(it)?.cancel()
        }
        val edits = (latest.edits - removed).toMutableMap()
        // Structural edits (split/history) can rewrite a surviving block's text and
        // advance its CAS revision. Reconcile only clean edits; dirty/pending/captured
        // work and recovery states remain authoritative locally.
        for ((id, edit) in latest.edits) {
            if (id in removed || edit.page != page || id in latest.working) continue
            if (edit.newBlock || edit.discarding || edit.dirty || edit.pending != null || edit.captured != null ||
                edit.saveProblem != null || edit.recoveryProblem != null || edit.value.composition != null) continue
            val block = byId[id] ?: continue
            if (block.revision < edit.base.revision) continue
            edits[id] = edit.copy(
                base = BlockSnapshot(id, block.content, block.revision),
                value = if (edit.value.text == block.content) edit.value
                else textField(block.content, atStart = focusAtStart && id == nextFocus),
                awaitingOutline = true, saveRequested = false,
            )
        }
        var recovered = latest.recovered
        if (follow && nextFocus != null && nextFocus != latest.focus && nextFocus !in edits) {
            val block = byId[nextFocus]
            if (block != null) {
                val recoveredFocus = recovered.firstOrNull {
                    it.pageId == page && it.date == date && it.base.id.value == nextFocus && !it.conflict
                }
                if (recoveredFocus != null) recovered = recovered - recoveredFocus
                edits[nextFocus] = recoveredFocus?.toEdit() ?: JournalBlockEdit(
                    changed.outline.page.id, date, BlockSnapshot(block.id, block.content, block.revision),
                    textField(block.content, atStart = focusAtStart),
                )
            }
        }
        if (templateCaret != null && nextFocus != null) {
            val block = byId.getValue(nextFocus)
            edits[nextFocus] = JournalBlockEdit(
                page, date, BlockSnapshot(block.id, block.content, block.revision),
                templateField(block.content, templateCaret),
            )
        }
        val flags = JournalHistoryFlags(changed.outline.canUndo, changed.outline.canRedo)
        if (nextFocus != latest.focus) fieldOwner = null
        val updated = latest.copy(
            focus = nextFocus,
            edits = edits,
            recovered = recovered,
            structureTarget = null,
            enteringId = null,
            removingId = null,
            structureProblem = structureProblem ?: latest.structureProblem,
            structureResult = changed,
            revision = latest.revision + 1,
            history = latest.history + (date to flags),
            historyDate = if (follow) date else latest.historyDate,
        )
        mutableState.value = updated
        if (follow && nextFocus != null && previous != null && previous != nextFocus) {
            finishInput(latest.session, previous)
        }
        return updated
    }

    fun enter(session: SessionId) {
        if (state.value?.session == session) return
        fieldOwner = null
        mutableTaskChange.value = null
        timers.values.forEach { it.cancel() }
        timers.clear()
        lineIds.clear()
        firstBlockIds.clear()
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
            if (id != current.focus && id != fieldOwner?.id && id !in current.working && edit.settled) updated.remove(id)
            else updated[id] = edit.copy(awaitingOutline = false)
        }
        mutableState.value = current.copy(edits = updated)
    }

    fun begin(session: SessionId, page: String, date: String, block: WorkspaceBlock) {
        val current = current(session)?.takeIf { it.ready } ?: return
        val id = block.id
        if (current.focus == id || current.structureTarget != null || current.enteringId != null ||
            current.edits[id]?.discarding == true) return
        val previous = current.focus
        if (date.startsWith("page:") && date != "page:$page") return
        val stored = current.recovered.firstOrNull { it.base.id.value == id }
        if (stored != null && (stored.conflict || stored.pageId != page || stored.date != date)) {
            mutableState.value = current.copy(structureProblem = id to GraphProblem.Conflict)
            return
        }
        val edit = current.edits[id] ?: stored?.toEdit() ?: JournalBlockEdit(
            page, date, BlockSnapshot(id, block.content, block.revision), textField(block.content),
        )
        mutableState.value = current.copy(
            focus = id, historyDate = date,
            edits = current.edits + (id to edit), structureProblem = null,
            recovered = if (stored == null) current.recovered else current.recovered.filterNot { it.id == stored.id },
        )
        if (previous != null) finishInput(session, previous)
    }

    fun resume(session: SessionId, record: StoredJournalEdit) {
        val current = current(session) ?: return
        val id = record.base.id.value
        if (current.structureTarget != null || current.enteringId != null || record.conflict || record.date == null ||
            id in current.edits || record !in current.recovered) return
        val previous = current.focus
        mutableState.value = current.copy(
            focus = id, historyDate = record.date,
            edits = current.edits + (id to record.toEdit()),
            recovered = current.recovered.filterNot { it.id == record.id },
        )
        if (previous != null) finishInput(session, previous)
    }

    fun change(session: SessionId, id: String, value: TextFieldValue) {
        val current = current(session)?.takeIf { it.focus == id } ?: return
        acceptInput(current, id, value)
    }

    fun fieldFocused(session: SessionId, id: String, token: Any) {
        if (current(session)?.focus != id) return
        val previous = fieldOwner
        fieldOwner = FieldOwner(id, token)
        if (previous != null && previous.id != id) finishInput(session, previous.id)
    }

    fun fieldBlurred(session: SessionId, id: String, token: Any, exitIfActive: Boolean = true) {
        if (current(session) == null || fieldOwner?.token !== token) return
        fieldOwner = null
        // A handoff already moved logical focus. Flush any final native edits
        // received by the old field; do not blur the destination.
        if (current(session)?.focus != id) finishInput(session, id)
        else if (exitIfActive) exit(session, id)
    }

    fun changeFromField(session: SessionId, id: String, token: Any, value: TextFieldValue) {
        val current = current(session)?.takeIf { it.focus != null } ?: return
        val owner = fieldOwner ?: return
        if (owner.token !== token || owner.id != id) return
        acceptInput(current, id, value)
    }

    private fun acceptInput(current: JournalBlockEditState, id: String, value: TextFieldValue) {
        val session = current.session
        val edit = current.edits[id] ?: return
        if (current.locksInput(id) || edit.value == value || edit.conflict || edit.discarding) return
        val changed = edit.value.text != value.text || edit.value.composition != value.composition
        update(session, id) { it.copy(
            value = value, saveRequested = if (changed) false else it.saveRequested,
            recoveryProblem = if (changed) null else it.recoveryProblem,
        ) }
        if (!changed) return
        timers.remove(id)?.cancel()
        if (value.composition != null) return
        val latest = current(session)?.edits?.get(id) ?: return
        if (latest.settled) return
        runWork(session, id)
        timers[id] = scope.launch {
            delay(pauseMs)
            requestSave(session, id)
        }
    }

    fun exit(session: SessionId, id: String? = current(session)?.focus) {
        val current = current(session) ?: return
        if (id == null || current.focus != id) return
        val outgoing = fieldOwner?.id?.takeUnless { it == id }
        fieldOwner = null
        mutableState.value = current.copy(focus = null)
        finishInput(session, id)
        if (outgoing != null) finishInput(session, outgoing)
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
                is GraphResult.Ok -> {
                    clearFirstBlockId(edit, id)
                    latest.copy(
                        focus = latest.focus.takeUnless { it == id }, edits = latest.edits - id,
                        working = latest.working - id, revision = latest.revision + 1,
                    )
                }
                is GraphResult.Failed -> latest.copy(
                    edits = latest.edits + (id to edit.copy(recoveryProblem = result.problem)), working = latest.working - id,
                )
            }
        }
    }

    private fun requestSave(session: SessionId, id: String) {
        timers.remove(id)?.cancel()
        val current = current(session) ?: return
        val edit = current.edits[id] ?: return
        if (edit.settled) {
            if (current.focus != id && fieldOwner?.id != id && !edit.awaitingOutline) {
                clearFirstBlockId(edit, id)
                mutableState.value = current.copy(edits = current.edits - id)
            }
            return
        }
        mutableState.value = current.copy(edits = current.edits + (id to edit.copy(saveRequested = true)))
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
                    if (edit.newBlock) {
                        if (edit.saveRequested && edit.saveProblem == null && edit.value.text.isNotBlank()) {
                            create(session, id, edit)
                        } else {
                            break
                        }
                    } else if (edit.needsCapture) {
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
                    val removable = latest.focus != id && fieldOwner?.id != id &&
                        edit?.let { it.settled && !it.awaitingOutline } == true
                    if (removable && edit != null) clearFirstBlockId(edit, id)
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

    private suspend fun create(session: SessionId, id: String, edit: JournalBlockEdit) {
        val submitted = edit.value.text
        update(session, id) { it.copy(saveRequested = false) }
        when (val result = repository.createJournalBlock(session, edit.date, id, submitted)) {
            is GraphResult.Failed -> update(session, id) { it.copy(saveProblem = result.problem) }
            is GraphResult.Ok -> {
                val latest = current(session) ?: return
                val currentEdit = latest.edits[id] ?: return
                if (firstBlockIds[edit.date] == id) firstBlockIds.remove(edit.date)
                val created = result.value
                mutableState.value = latest.copy(
                    edits = latest.edits + (id to currentEdit.copy(
                        page = created.pageId, base = created.block, newBlock = false,
                        pending = null, saveRequested = currentEdit.value.text != created.block.content,
                        saveProblem = null, awaitingOutline = true,
                    )),
                    history = latest.history + (edit.date to JournalHistoryFlags(canUndo = true, canRedo = false)),
                    revision = latest.revision + 1,
                )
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
                    history = latest.history + (edit.date to JournalHistoryFlags(canUndo = true, canRedo = false)),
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

    private fun clearFirstBlockId(edit: JournalBlockEdit, id: String) {
        if (edit.newBlock && firstBlockIds[edit.date] == id) firstBlockIds.remove(edit.date)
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
    val inputLocked: Boolean,
    val problem: GraphProblem?,
    val hasErrorWork: Boolean,
)

private val JournalBlockEdit.settled get() =
    (newBlock && value.text.isBlank()) ||
        (!dirty && pending == null && captured == null && saveProblem == null && recoveryProblem == null)

private const val HISTORY_TARGET = "journal-history"

private fun StoredJournalEdit.toEdit() = JournalBlockEdit(pageId, checkNotNull(date), base.snapshotForEdit(), textField(content), captured = this)
private fun org.graphdesk.ffi.BlockSnapshot.snapshotForEdit() = BlockSnapshot(id.value, content, revision)
private fun textField(content: String, atStart: Boolean = false) =
    TextFieldValue(content, selection = if (atStart) TextRange.Zero else TextRange(content.length))

internal fun insertJournalText(value: TextFieldValue, insertion: String): TextFieldValue {
    val start = value.selection.min
    val end = value.selection.max
    val before = if (start > 0 && !value.text[start - 1].isWhitespace()) " " else ""
    val after = if (end < value.text.length && !value.text[end].isWhitespace()) " " else ""
    val text = value.text.replaceRange(start, end, before + insertion + after)
    return TextFieldValue(text, selection = TextRange(start + before.length + insertion.length + after.length))
}
