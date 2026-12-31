package org.graphdesk.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.graphdesk.ffi.BlockId
import org.graphdesk.ffi.JournalBlockAction
import org.graphdesk.ffi.JournalDropPlacement
import org.graphdesk.ffi.JournalTaskChangeReceipt
import org.graphdesk.ffi.JournalTaskPriority
import org.graphdesk.ffi.JournalTaskState
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.BlockSnapshot as NativeBlock
import org.graphdesk.ffi.StoredJournalEdit
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class JournalBlockEditorTest {
    private data class CreateCall(val date: String, val id: String, val content: String)
    private data class SplitCall(val date: String, val id: String, val start: Int, val end: Int)
    private data class TaskUndoCall(
        val session: SessionId, val date: String, val id: String, val serial: ULong,
    )

    private val session = SessionId("session")
    private val page = "journal"
    private val date = "2026-12-04"
    private val block = WorkspaceBlock("block", null, "before", 0, emptyList(), null, null, null)

    @Test
    fun leavingAComposingBlockCapturesAndSavesTheVisibleText() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("سلام", composition = TextRange(0, 4)))
            assertTrue(repository.captures.isEmpty())
            editor.exit(session)
            states.first { it.revision == 1L && it.working.isEmpty() }
            assertEquals(listOf("capture:سلام", "save:سلام"), repository.events)
            assertFalse(editor.state.value?.blocksGraphChange ?: true)
        }
    }

    @Test
    fun switchingBlocksSavesTheOutgoingCompositionAndRejectsLateFieldCallbacks() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            val next = block.copy(id = "next", content = "English")
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("سلام", composition = TextRange(0, 4)))
            editor.begin(session, page, date, next)

            // A retiring Compose field may deliver an IME update or blur after begin().
            editor.change(session, block.id, TextFieldValue("late update"))
            editor.exit(session, block.id)
            val saved = states.first { it.revision == 1L && it.working.isEmpty() }
            assertEquals(next.id, saved.focus)
            assertEquals("English", saved.edits[next.id]?.value?.text)
            assertEquals(listOf("capture:سلام", "save:سلام"), repository.events)
        }
    }

    @Test
    fun handoffCapturesFinalNativeInputWhileTheOutgoingSaveIsInFlight() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val pending = CompletableDeferred<GraphResult<BlockSnapshot>>()
            repository.pendingSave = pending
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            val next = block.copy(id = "next", content = "English")
            val oldField = Any()
            val newField = Any()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.fieldFocused(session, block.id, oldField)
            editor.changeFromField(session, block.id, oldField, TextFieldValue("سلام"))
            editor.begin(session, page, date, next)
            repository.started.await()
            editor.changeFromField(session, block.id, oldField, TextFieldValue("سلام دنیا", composition = TextRange(5, 9)))
            editor.fieldFocused(session, next.id, newField)
            editor.fieldBlurred(session, block.id, oldField)
            editor.changeFromField(session, block.id, oldField, TextFieldValue("obsolete"))
            assertTrue(checkNotNull(editor.state.value).blocksGraphChange)

            repository.pendingSave = null
            pending.complete(GraphResult.Ok(BlockSnapshot(block.id, "سلام", 1)))
            val saved = states.first { it.revision == 2L && it.working.isEmpty() }
            assertEquals(next.id, saved.focus)
            assertEquals("English", saved.edits[next.id]?.value?.text)
            assertEquals(listOf("سلام", "سلام دنیا"), repository.saves.map { it.content })
            assertEquals(listOf("سلام", "سلام دنیا"), repository.captures.map { it.content })
            assertFalse(saved.blocksGraphChange)
        }
    }

    @Test
    fun pauseSavesAndNewTypingAfterAnUncertainWriteIsNotLostOnRetry() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            repository.pendingSave = CompletableDeferred()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("first"))
            repository.started.await()
            editor.change(session, block.id, TextFieldValue("newer"))
            repository.pendingSave?.complete(GraphResult.Failed(GraphProblem.Storage))
            states.first {
                it.working.isEmpty() && it.edits[block.id]?.saveProblem == GraphProblem.Storage &&
                    it.edits[block.id]?.captured?.content == "newer"
            }
            repository.pendingSave = null
            editor.retry(session, block.id)
            val finished = states.first { it.revision == 2L && it.working.isEmpty() }
            assertEquals("newer", finished.edits[block.id]?.base?.content)
            assertEquals(
                listOf(SaveIntent(BlockSnapshot(block.id, "before", 0), "first"),
                    SaveIntent(BlockSnapshot(block.id, "before", 0), "first"),
                    SaveIntent(BlockSnapshot(block.id, "first", 1), "newer")),
                repository.saves,
            )
        }
    }

    @Test
    fun conflictKeepsTheCapturedTextAndPreventsRetry() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            repository.pendingSave = CompletableDeferred(GraphResult.Failed(GraphProblem.Conflict))
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("keep me"))
            editor.exit(session)
            val result = states.first { it.working.isEmpty() && it.edits[block.id]?.conflict == true }
            assertEquals("keep me", result.edits[block.id]?.captured?.content)
            editor.retry(session, block.id)
            assertEquals(1, repository.saves.size)
            assertFalse(result.blocksGraphChange)
        }
    }

    @Test
    fun addingBelowFlushesCurrentTextAndLeavesUnrelatedRowsQuiet() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val next = WorkspaceBlock("new", null, "", 0, emptyList(), null, null, null)
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block.copy(content = "new text", revision = 1), next), false, false),
                next.id,
            )
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            val notifications = mutableListOf<JournalRowState?>()
            val observer = launch(start = CoroutineStart.UNDISPATCHED) {
                editor.rowState(session, "unrelated").collect { notifications.add(it) }
            }
            var beforeStart = 0
            try {
                editor.begin(session, page, date, block)
                editor.change(session, block.id, TextFieldValue("new text"))
                editor.changeStructure(
                    session, block.id, JournalBlockAction.INSERT_AFTER,
                    onBeforeStart = { beforeStart++ },
                )
                states.first { it.focus == next.id && it.structureTarget == null }
                yield()
                assertEquals(1, beforeStart)
                assertEquals(listOf("capture:new text", "save:new text", "structure"), repository.events)
                assertEquals(1, notifications.size)
                assertEquals("", editor.state.value?.edits?.get(next.id)?.value?.text)
            } finally {
                observer.cancel()
            }
        }
    }

    @Test
    fun readyLineRetriesWithTheSameIdThenSavesInline() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }

            editor.startLine(session, date)
            editor.startLine(session, date)
            states.first { it.line?.problem == GraphProblem.Storage }
            repository.openLine = true
            editor.startLine(session, date)
            val opened = states.first { it.focus != null }
            val id = checkNotNull(opened.focus)
            assertEquals(listOf(id, id), repository.lineRequests)
            editor.change(session, id, TextFieldValue("سلام"))
            states.first { it.revision == 2L && it.working.isEmpty() }
            assertEquals(listOf(SaveIntent(BlockSnapshot(id, "", 0), "سلام")), repository.saves)
        }
    }

    @Test
    fun enterOnPendingFirstBlockCreatesItThenSplitsAndFocusesTheSuffixAtStart() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val id = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            editor.change(session, id, TextFieldValue("hello world", TextRange(5)))
            val newId = "suffix"
            val response = JournalStructureResult(
                WorkspaceOutline(
                    WorkspacePage(page, date, date),
                    listOf(
                        WorkspaceBlock(id, null, "hello", 1, emptyList(), null, null, null),
                        WorkspaceBlock(newId, null, " world", 0, emptyList(), null, null, null),
                    ),
                    true, false,
                ),
                newId,
            )
            repository.structureResponse = response
            var beforeStart = 0
            editor.enterBlock(session, id) { beforeStart++ }
            val result = states.first { it.revision == 2L && it.structureTarget == null && it.enteringId == null }
            assertEquals(1, beforeStart)
            assertEquals(listOf(CreateCall(date, id, "hello world")), repository.creates)
            assertEquals(listOf(SplitCall(date, id, 5, 5)), repository.splits)
            assertEquals(newId, result.focus)
            assertEquals(BlockSnapshot(id, "hello", 1), result.edits[id]?.base)
            assertEquals("hello", result.edits[id]?.value?.text)
            assertEquals(" world", result.edits[newId]?.value?.text)
            assertEquals(TextRange.Zero, result.edits[newId]?.value?.selection)
            assertFalse(result.locksInput(id))
            assertFalse(result.locksInput(newId))
            assertTrue(repository.captures.isEmpty())
            assertTrue(repository.saves.isEmpty())
            assertEquals(listOf("create:hello world", "split"), repository.events)
        }
    }

    @Test
    fun enterRejectsWhitespaceOnlyPendingFirstBlockAndCreateFailureDoesNotSplit() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val pendingCreate = CompletableDeferred<GraphResult<CreatedJournalBlock>>()
            repository.pendingCreate = pendingCreate
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val id = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            var starts = 0
            editor.change(session, id, TextFieldValue("   "))
            editor.enterBlock(session, id) { starts++ }
            yield()
            assertEquals(0, starts)
            assertTrue(repository.creates.isEmpty())
            assertTrue(repository.splits.isEmpty())
            assertTrue(repository.events.isEmpty())
            assertTrue(repository.lineRequests.isEmpty())
            assertNull(editor.state.value?.structureTarget)
            assertNull(editor.state.value?.enteringId)
            assertEquals(id, editor.state.value?.focus)

            editor.change(session, id, TextFieldValue("text"))
            editor.enterBlock(session, id) { starts++ }
            repository.createStarted.await()
            val pending = checkNotNull(editor.state.value)
            assertTrue(pending.locksInput(id))
            assertEquals(id, pending.enteringId)
            editor.change(session, id, TextFieldValue("late"))
            assertEquals("text", editor.state.value?.edits?.get(id)?.value?.text)
            pendingCreate.complete(GraphResult.Failed(GraphProblem.Storage))
            val failed = states.first {
                it.enteringId == null && it.structureTarget == null && it.working.isEmpty() &&
                    it.edits[id]?.saveProblem == GraphProblem.Storage
            }
            assertEquals(1, starts)
            assertEquals(1, repository.creates.size)
            assertTrue(repository.splits.isEmpty())
            assertEquals(GraphProblem.Storage, failed.structureProblem?.second)
            assertEquals("text", failed.edits[id]?.value?.text)
            assertTrue(failed.edits[id]?.newBlock == true)
            editor.enterBlock(session, id) { starts++ }
            yield()
            assertEquals(1, starts)
            assertTrue(repository.splits.isEmpty())
        }
    }

    @Test
    fun blankFirstBlockEnterPersistsEmptyBlockAndCreatesOneFocusedSibling() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            repository.openLine = true
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val id = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            val day = WorkspacePage("journal", date, date)
            val newId = "next"
            val inserted = JournalStructureResult(
                WorkspaceOutline(
                    day,
                    listOf(
                        WorkspaceBlock(id, null, "", 0, emptyList(), null, null, null),
                        WorkspaceBlock(newId, null, "", 0, emptyList(), null, null, null),
                    ),
                    true, false,
                ),
                newId,
            )
            repository.structureResponse = inserted
            var beforeStart = 0
            editor.enterBlock(session, id) { beforeStart++ }
            val result = states.first { it.revision == 1L && it.structureTarget == null && it.enteringId == null }
            assertEquals(1, beforeStart)
            assertEquals(listOf(id), repository.lineRequests)
            assertEquals(listOf(JournalBlockAction.INSERT_AFTER), repository.structureActions)
            assertEquals(listOf("structure"), repository.events)
            assertTrue(repository.creates.isEmpty())
            assertTrue(repository.splits.isEmpty())
            assertTrue(repository.captures.isEmpty())
            assertTrue(repository.saves.isEmpty())
            assertEquals(newId, result.focus)
            assertEquals(date, result.historyDate)
            assertEquals(JournalHistoryFlags(canUndo = true, canRedo = false), result.history[date])
            assertEquals(inserted.outline, result.structureResult?.outline)
            assertEquals(newId, result.structureResult?.focusId)
            val materialized = checkNotNull(result.edits[id])
            assertFalse(materialized.newBlock)
            assertEquals("journal", materialized.page)
            assertEquals(BlockSnapshot(id, "", 0), materialized.base)
            assertEquals("", materialized.value.text)
            assertTrue(materialized.awaitingOutline)
            assertNull(materialized.saveProblem)
            val sibling = checkNotNull(result.edits[newId])
            assertFalse(sibling.newBlock)
            assertEquals("", sibling.value.text)
            assertEquals(TextRange.Zero, sibling.value.selection)
            assertFalse(result.locksInput(id))
            assertFalse(result.locksInput(newId))

            // Undo removes only the sibling; redo restores it with the same stable ID.
            val undoneOutline = JournalStructureResult(
                WorkspaceOutline(day, listOf(WorkspaceBlock(id, null, "", 0, emptyList(), null, null, null)), true, true),
                id,
            )
            repository.structureResponse = undoneOutline
            editor.undo(session)
            val undone = states.first { it.revision == 2L && it.structureTarget == null }
            assertEquals(id, undone.focus)
            assertFalse(newId in undone.edits)
            assertEquals(BlockSnapshot(id, "", 0), undone.edits[id]?.base)
            assertEquals(JournalHistoryFlags(canUndo = true, canRedo = true), undone.history[date])
            repository.structureResponse = inserted
            editor.redo(session)
            val redone = states.first { it.revision == 3L && it.structureTarget == null }
            assertEquals(newId, redone.focus)
            assertEquals(inserted.outline, redone.structureResult?.outline)
            assertEquals(BlockSnapshot(id, "", 0), redone.edits[id]?.base)
            assertEquals(listOf(date), repository.undoScopes)
            assertEquals(listOf("undo", "redo"), repository.historyCalls)
        }
    }

    @Test
    fun blankFirstBlockEnterRejectsDuplicateCallbacksWhileStartPending() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val start = CompletableDeferred<GraphResult<JournalStructureResult>>()
            repository.pendingLine = start
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val id = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            val day = WorkspacePage("journal", date, date)
            val started = JournalStructureResult(
                WorkspaceOutline(day, listOf(WorkspaceBlock(id, null, "", 0, emptyList(), null, null, null)), false, false),
                id,
            )
            val newId = "next"
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(
                    day,
                    listOf(
                        WorkspaceBlock(id, null, "", 0, emptyList(), null, null, null),
                        WorkspaceBlock(newId, null, "", 0, emptyList(), null, null, null),
                    ),
                    true, false,
                ),
                newId,
            )
            var beforeStart = 0
            editor.enterBlock(session, id) { beforeStart++ }
            repository.lineStarted.await()
            val pending = checkNotNull(editor.state.value)
            assertTrue(pending.locksInput(id))
            assertEquals(id, pending.structureTarget)
            assertEquals(id, pending.enteringId)
            editor.enterBlock(session, id) { beforeStart++ }
            editor.enterBlock(session, id) { beforeStart++ }
            yield()
            assertEquals(1, beforeStart)
            assertEquals(listOf(id), repository.lineRequests)
            assertTrue(repository.structureActions.isEmpty())
            start.complete(GraphResult.Ok(started))
            val result = states.first { it.revision == 1L && it.structureTarget == null && it.enteringId == null }
            assertEquals(1, beforeStart)
            assertEquals(listOf(id), repository.lineRequests)
            assertEquals(listOf(JournalBlockAction.INSERT_AFTER), repository.structureActions)
            assertEquals(newId, result.focus)
            assertTrue(repository.creates.isEmpty())
        }
    }

    @Test
    fun blankFirstBlockEnterStartFailureRetainsStableIdForRetry() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val id = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            editor.enterBlock(session, id)
            val failed = states.first {
                it.structureTarget == null && it.enteringId == null && it.structureProblem?.first == id
            }
            assertEquals(id to GraphProblem.Storage, failed.structureProblem)
            assertEquals(id, failed.focus)
            assertTrue(failed.edits[id]?.newBlock == true)
            assertEquals(setOf(id), editor.pendingBlockIds(session, date).first())
            assertTrue(repository.structureActions.isEmpty())
            assertTrue(repository.creates.isEmpty())

            repository.openLine = true
            val day = WorkspacePage("journal", date, date)
            val newId = "after"
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(
                    day,
                    listOf(
                        WorkspaceBlock(id, null, "", 0, emptyList(), null, null, null),
                        WorkspaceBlock(newId, null, "", 0, emptyList(), null, null, null),
                    ),
                    true, false,
                ),
                newId,
            )
            editor.enterBlock(session, id)
            val result = states.first { it.revision == 1L && it.structureTarget == null && it.enteringId == null }
            assertEquals(listOf(id, id), repository.lineRequests)
            assertEquals(listOf(JournalBlockAction.INSERT_AFTER), repository.structureActions)
            assertEquals(newId, result.focus)
            assertNull(result.structureProblem)
            assertFalse(checkNotNull(result.edits[id]).newBlock)
            assertEquals(BlockSnapshot(id, "", 0), result.edits[id]?.base)
            assertTrue(repository.creates.isEmpty())
        }
    }

    @Test
    fun blankFirstBlockEnterInsertFailurePublishesMaterializedBlockAndRetriesInsertOnly() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            repository.openLine = true
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val id = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            editor.enterBlock(session, id)
            val failed = states.first {
                it.structureTarget == null && it.enteringId == null && it.structureProblem?.first == id
            }
            assertEquals(id to GraphProblem.Invalid, failed.structureProblem)
            assertEquals(id, failed.focus)
            assertEquals(listOf(id), repository.lineRequests)
            assertEquals(listOf(JournalBlockAction.INSERT_AFTER), repository.structureActions)
            val materialized = checkNotNull(failed.edits[id])
            assertFalse(materialized.newBlock)
            assertEquals("journal", materialized.page)
            assertEquals(BlockSnapshot(id, "", 0), materialized.base)
            assertEquals("", materialized.value.text)
            assertTrue(materialized.awaitingOutline)
            assertEquals(JournalHistoryFlags(canUndo = false, canRedo = false), failed.history[date])

            val day = WorkspacePage("journal", date, date)
            val newId = "after"
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(
                    day,
                    listOf(
                        WorkspaceBlock(id, null, "", 0, emptyList(), null, null, null),
                        WorkspaceBlock(newId, null, "", 0, emptyList(), null, null, null),
                    ),
                    true, false,
                ),
                newId,
            )
            editor.enterBlock(session, id)
            val result = states.first { it.revision == 2L && it.structureTarget == null && it.enteringId == null }
            assertEquals(listOf(id), repository.lineRequests)
            assertEquals(listOf(JournalBlockAction.INSERT_AFTER, JournalBlockAction.INSERT_AFTER), repository.structureActions)
            assertEquals(listOf("structure", "structure"), repository.events)
            assertTrue(repository.creates.isEmpty())
            assertEquals(newId, result.focus)
            assertNull(result.structureProblem)
            assertEquals(BlockSnapshot(id, "", 0), result.edits[id]?.base)
            assertEquals(JournalHistoryFlags(canUndo = true, canRedo = false), result.history[date])
        }
    }

    @Test
    fun enterAtCollapsedOffsetZeroInsertsEmptyBeforeInLtrAndRtl() = runBlocking {
        withTimeout(5_000) {
            for ((index, text) in listOf("hello", "یادداشت امروز").withIndex()) {
                val repository = FakeRepository()
                val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
                val states = editor.state.filterNotNull()
                editor.enter(session)
                states.first { it.ready }
                val id = "block-$index"
                val existing = block.copy(id = id, content = text)
                val newId = "before-$index"
                editor.begin(session, page, date, existing)
                editor.change(session, id, TextFieldValue(text, TextRange.Zero))
                repository.structureResponse = JournalStructureResult(
                    WorkspaceOutline(
                        WorkspacePage(page, date, date),
                        listOf(WorkspaceBlock(newId, null, "", 0, emptyList(), null, null, null), existing),
                        true, false,
                    ),
                    newId,
                )
                editor.enterBlock(session, id)
                val result = states.first { it.revision == 1L && it.structureTarget == null && it.enteringId == null }
                assertEquals(listOf(JournalBlockAction.INSERT_BEFORE), repository.structureActions)
                assertTrue(repository.splits.isEmpty())
                assertEquals(newId, result.focus)
                assertEquals("", result.edits[newId]?.value?.text)
                assertEquals(TextRange.Zero, result.edits[newId]?.value?.selection)
                assertEquals(text, result.edits[id]?.base?.content)
                assertEquals(text, result.edits[id]?.value?.text)
                assertEquals(listOf("structure"), repository.events)
            }
        }
    }

    @Test
    fun enterInEmptyBlockInsertsAfter() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            val empty = block.copy(id = "empty", content = "")
            val newId = "after"
            editor.begin(session, page, date, empty)
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(
                    WorkspacePage(page, date, date),
                    listOf(empty, WorkspaceBlock(newId, null, "", 0, emptyList(), null, null, null)),
                    true, false,
                ),
                newId,
            )
            editor.enterBlock(session, empty.id)
            val result = states.first { it.revision == 1L && it.structureTarget == null && it.enteringId == null }
            assertEquals(listOf(JournalBlockAction.INSERT_AFTER), repository.structureActions)
            assertTrue(repository.splits.isEmpty())
            assertEquals(newId, result.focus)
            assertEquals("", result.edits[newId]?.value?.text)
            assertEquals(TextRange.Zero, result.edits[newId]?.value?.selection)
            assertEquals(listOf("structure"), repository.events)
        }
    }

    @Test
    fun enterSelectionSplitReconcilesSurvivingCleanEditAndPreservesPendingSiblingSave() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val pendingSave = CompletableDeferred<GraphResult<BlockSnapshot>>()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            val original = block.copy(id = "original", content = "hello world")
            val sibling = block.copy(id = "sibling", content = "Other")
            editor.begin(session, page, date, original)
            editor.begin(session, page, date, sibling)
            repository.pendingSave = pendingSave
            editor.change(session, sibling.id, TextFieldValue("Other changed"))
            editor.begin(session, page, date, original)
            repository.started.await()
            editor.change(session, original.id, TextFieldValue("hello world", TextRange(2, 5)))

            val suffixId = "suffix"
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(
                    WorkspacePage(page, date, date),
                    listOf(
                        WorkspaceBlock(original.id, null, "he", 1, emptyList(), null, null, null),
                        WorkspaceBlock(suffixId, null, " world", 0, emptyList(), null, null, null),
                        sibling,
                    ),
                    true, false,
                ),
                suffixId,
            )
            editor.enterBlock(session, original.id)
            val split = states.first { it.revision == 1L && it.structureTarget == null && it.enteringId == null }
            assertEquals(listOf(SplitCall(date, original.id, 2, 5)), repository.splits)
            assertEquals(suffixId, split.focus)
            assertEquals(BlockSnapshot(original.id, "he", 1), split.edits[original.id]?.base)
            assertEquals("he", split.edits[original.id]?.value?.text)
            assertEquals(" world", split.edits[suffixId]?.value?.text)
            assertEquals(TextRange.Zero, split.edits[suffixId]?.value?.selection)
            assertEquals("Other changed", split.edits[sibling.id]?.value?.text)
            assertEquals(BlockSnapshot(sibling.id, "Other", 0), split.edits[sibling.id]?.base)
            assertTrue(sibling.id in split.working)

            pendingSave.complete(GraphResult.Ok(BlockSnapshot(sibling.id, "Other changed", 1)))
            val finished = states.first {
                it.revision == 2L && it.working.isEmpty() && it.edits[sibling.id]?.awaitingOutline == true
            }
            assertEquals(BlockSnapshot(sibling.id, "Other changed", 1), finished.edits[sibling.id]?.base)
            assertEquals("Other changed", finished.edits[sibling.id]?.value?.text)
            assertEquals(suffixId, finished.focus)
            assertEquals(listOf(SaveIntent(BlockSnapshot(sibling.id, "Other", 0), "Other changed")), repository.saves)
        }
    }

    @Test
    fun rapidEnterAndLateFieldCallbacksAreRejectedWithoutDuplicatesOrLostText() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val pending = CompletableDeferred<GraphResult<JournalStructureResult>>()
            repository.pendingStructure = pending
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            val existing = block.copy(id = "source", content = "hello")
            val field = Any()
            editor.begin(session, page, date, existing)
            editor.fieldFocused(session, existing.id, field)
            var beforeStart = 0
            editor.enterBlock(session, existing.id) { beforeStart++ }
            repository.structureStarted.await()
            val pendingState = checkNotNull(editor.state.value)
            assertEquals(1, beforeStart)
            assertTrue(pendingState.locksInput(existing.id))
            assertEquals(existing.id, pendingState.enteringId)
            assertEquals(existing.id, pendingState.structureTarget)

            editor.enterBlock(session, existing.id) { beforeStart++ }
            editor.changeStructure(session, existing.id, JournalBlockAction.INSERT_AFTER)
            editor.changeFromField(session, existing.id, field, TextFieldValue("lost"))
            editor.change(session, existing.id, TextFieldValue("lost"))
            yield()
            assertEquals(1, beforeStart)
            assertEquals(1, repository.splits.size)
            assertEquals("hello", editor.state.value?.edits?.get(existing.id)?.value?.text)

            val newId = "next"
            pending.complete(
                GraphResult.Ok(
                    JournalStructureResult(
                        WorkspaceOutline(
                            WorkspacePage(page, date, date),
                            listOf(
                                WorkspaceBlock(existing.id, null, "hello", 1, emptyList(), null, null, null),
                                WorkspaceBlock(newId, null, "", 0, emptyList(), null, null, null),
                            ),
                            true, false,
                        ),
                        newId,
                    ),
                ),
            )
            val done = states.first { it.revision == 1L && it.structureTarget == null && it.enteringId == null }
            assertEquals(listOf(SplitCall(date, existing.id, 5, 5)), repository.splits)
            assertEquals(newId, done.focus)
            assertEquals("hello", done.edits[existing.id]?.base?.content)
            assertEquals("", done.edits[newId]?.value?.text)
            assertEquals(TextRange.Zero, done.edits[newId]?.value?.selection)

            editor.changeFromField(session, existing.id, field, TextFieldValue("stale"))
            editor.change(session, newId, TextFieldValue("typed"))
            assertEquals("typed", editor.state.value?.edits?.get(newId)?.value?.text)
            editor.changeFromField(session, existing.id, field, TextFieldValue("stale"))
            editor.fieldBlurred(session, existing.id, field)
            assertEquals(newId, editor.state.value?.focus)
            assertEquals("typed", editor.state.value?.edits?.get(newId)?.value?.text)
            assertEquals("hello", editor.state.value?.edits?.get(existing.id)?.value?.text)
            assertTrue(repository.structureActions.isEmpty())

            // Finish the destination edit without waiting for the debounce timer,
            // which is as long as this test's entire timeout.
            editor.flush(session)
            val saved = states.first { it.revision == 2L && it.working.isEmpty() }
            assertEquals(newId, saved.focus)
            assertEquals(BlockSnapshot(newId, "typed", 1), saved.edits[newId]?.base)
            assertEquals("hello", saved.edits[existing.id]?.value?.text)
            assertEquals(listOf(SaveIntent(BlockSnapshot(newId, "", 0), "typed")), repository.saves)
            assertEquals(listOf(SplitCall(date, existing.id, 5, 5)), repository.splits)
            assertTrue(repository.structureActions.isEmpty())
        }
    }

    @Test
    fun movingAnUnfocusedBlockDoesNotOpenTheKeyboard() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block), false, false), block.id,
            )
            val editor = JournalBlockEditor(repository, this)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.changeStructure(session, block.id, JournalBlockAction.MOVE_UP, date)
            val moved = states.first { it.revision == 1L }
            assertEquals(null, moved.focus)
            assertEquals(listOf("structure"), repository.events)
        }
    }

    @Test
    fun allFourKeyboardMovesSaveTextAndKeepTheEditingTarget() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            val edited = TextFieldValue("سلام GraphDesk", TextRange(4))
            editor.change(session, block.id, edited)
            val saved = block.copy(content = edited.text, revision = 1)
            val a = block.copy(id = "a")
            val b = block.copy(id = "b")
            val c = block.copy(id = "c")
            var before = listOf(a, saved, b, c)
            for ((direction, after, anchor) in listOf(
                Triple(JournalMove.Up, listOf(saved, a, b, c), a.id),
                Triple(JournalMove.Down, listOf(a, saved, b, c), b.id),
                Triple(JournalMove.Bottom, listOf(a, b, c, saved), null),
                Triple(JournalMove.First, listOf(saved, a, b, c), a.id),
            )) {
                val move = checkNotNull(JournalSiblingOrder(before, setOf(block.id)).move(direction))
                val result = JournalStructureResult(WorkspaceOutline(WorkspacePage(page, date, date), after, false, false), block.id)
                repository.structureResponse = result
                editor.reorderSiblings(session, date, move.ids, move.before)
                val moved = states.first { it.structureTarget == null && it.structureResult === result }
                assertEquals(JournalSiblingMove(listOf(block.id), anchor), repository.lastMove)
                assertEquals(block.id, moved.focus)
                assertEquals(edited, editor.insertionTarget(session, block.id))
                before = after
            }
            assertEquals(listOf("capture:${edited.text}", "save:${edited.text}"), repository.events)
        }
    }

    @Test
    fun acknowledgedTaskChangeUsesExactUndoSerialAndRejectsStaleHistory() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this)
            editor.enter(session)
            editor.state.filterNotNull().first { it.ready }
            val source = block.copy(taskStatus = "doing")
            editor.begin(session, page, date, source)
            fun receipt(row: WorkspaceBlock) = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(row), false, false), row.id,
            )
            repository.structureResponse = receipt(source.copy(taskStatus = "done"))
            editor.setTaskState(session, date, source, JournalTaskState.DONE)
            val change = editor.taskChange.filterNotNull().first()
            assertEquals("doing", change.previous)
            val original = checkNotNull(repository.taskUndoHead)
            assertEquals(original.serial, change.undoSerial)
            assertEquals(source.id, editor.state.value?.focus)

            repository.structureResponse = receipt(source)
            val undone = CompletableDeferred<Boolean>()
            editor.undoTaskChange(change) { undone.complete(it) }
            assertTrue(undone.await())
            assertEquals(listOf("doing" to "done"), repository.taskChanges)
            assertEquals(listOf(TaskUndoCall(session, date, source.id, original.serial)), repository.taskUndos)
            assertNull(repository.taskUndoHead)
            assertEquals(null, editor.taskChange.value)
            assertEquals(source.id, editor.state.value?.focus)

            repository.structureResponse = receipt(source.copy(taskStatus = "done"))
            editor.setTaskState(session, date, source, JournalTaskState.DONE)
            val stale = editor.taskChange.filterNotNull().first()
            val before = checkNotNull(editor.state.value)
            // A newer history entry for the same block must survive the old snackbar.
            val newer = checkNotNull(repository.taskUndoHead).copy(serial = stale.undoSerial + 1uL)
            repository.taskUndoHead = newer
            repository.structureResponse = receipt(source)
            val rejected = CompletableDeferred<Boolean>()
            editor.undoTaskChange(stale) { rejected.complete(it) }
            assertFalse(rejected.await())
            assertEquals(TaskUndoCall(session, date, source.id, stale.undoSerial), repository.taskUndos.last())
            assertEquals(newer, repository.taskUndoHead)
            val after = checkNotNull(editor.state.value)
            assertEquals(before.revision, after.revision)
            assertEquals(before.structureResult, after.structureResult)
            assertNull(after.structureTarget)
            assertEquals(source.id to GraphProblem.Conflict, after.structureProblem)
        }
    }

    @Test
    fun swipeTaskTogglesMembershipAndClearsDoneTasks() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            var localDay = LocalDate.of(2026, 12, 30)
            val editor = JournalBlockEditor(repository, this, today = { localDay })
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            val todo = block.copy(taskStatus = "todo")
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(todo), true, false),
                block.id,
            )
            editor.swipeTask(session, date, block, JournalTaskState.TODO)
            localDay = localDay.plusDays(1)
            states.first { it.revision == 1L && it.structureTarget == null }
            assertEquals(date, repository.taskUndoHead?.date)
            assertEquals("2026-12-30", repository.taskConversionDates.single())
            val done = block.copy(taskStatus = "done")
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block), true, true),
                block.id,
            )
            editor.swipeTask(session, date, done, JournalTaskState.TODO)
            states.first { it.revision == 2L && it.structureTarget == null }
            assertEquals(listOf<Pair<String?, String?>>(null to "todo", "done" to null), repository.taskChanges)
        }
    }

    @Test
    fun composingDraftSelectionAndFieldOwnershipSurviveIndentAndTaskSwipes() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            val field = Any()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.fieldFocused(session, block.id, field)
            val draftText = "before سلام"
            val composing = TextFieldValue(
                draftText, selection = TextRange(4, 9), composition = TextRange(7, draftText.length),
            )
            editor.changeFromField(session, block.id, field, composing)
            assertTrue(repository.events.isEmpty())

            val day = WorkspacePage(page, date, date)
            val indented = block.copy(parentId = "parent", revision = 1)
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(day, listOf(indented), true, false), block.id,
            )
            val indentedDone = CompletableDeferred<Boolean>()
            editor.changeIndent(session, date, listOf(block.id), increase = true) { indentedDone.complete(it) }
            assertTrue(indentedDone.await())
            val afterIndent = checkNotNull(editor.state.value)
            assertEquals(block.id, afterIndent.focus)
            assertEquals(composing, afterIndent.edits[block.id]?.value)
            assertFalse(afterIndent.locksInput(block.id))
            assertTrue(repository.events.isEmpty())
            assertTrue(repository.saves.isEmpty())

            val todo = indented.copy(taskStatus = "todo", revision = 1)
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(day, listOf(todo), true, false), block.id,
            )
            editor.swipeTask(session, date, indented, JournalTaskState.TODO)
            val afterTask = states.first { it.revision == 2L && it.structureTarget == null }
            assertEquals(block.id, afterTask.focus)
            assertEquals(composing, afterTask.edits[block.id]?.value)
            assertEquals(listOf<Pair<String?, String?>>(null to "todo"), repository.taskChanges)
            assertTrue(repository.events.isEmpty())
            assertTrue(repository.saves.isEmpty())

            // The native field keeps ownership and later commits save the full draft
            // even though structural changes returned a newer block revision.
            val extendedText = "$draftText دنیا"
            val extended = TextFieldValue(
                extendedText, selection = TextRange(6, 11), composition = TextRange(7, draftText.length + 5),
            )
            editor.changeFromField(session, block.id, field, extended)
            assertEquals(extended, editor.state.value?.edits?.get(block.id)?.value)
            editor.changeFromField(session, block.id, field, extended.copy(composition = null))
            editor.flush(session)
            states.first { it.working.isEmpty() && it.edits[block.id]?.captured == null }
            assertEquals(
                listOf(SaveIntent(BlockSnapshot(block.id, block.content, 0), extended.text)),
                repository.saves,
            )
        }
    }

    @Test
    fun structureSwipeWaitsForAnInFlightCompositionSaveBeforeReportingFailure() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val pending = CompletableDeferred<GraphResult<BlockSnapshot>>()
            repository.pendingSave = pending
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            val field = Any()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.fieldFocused(session, block.id, field)
            editor.changeFromField(session, block.id, field, TextFieldValue("draft"))
            editor.flush(session)
            repository.started.await()

            val composing = TextFieldValue("draft سلام", TextRange(6, 10), TextRange(6, 10))
            editor.changeFromField(session, block.id, field, composing)
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block), true, false), block.id,
            )
            editor.changeIndent(session, date, listOf(block.id), increase = true)
            // The structure call must wait for the uncertain save instead of mutating
            // around it or dropping the active composition.
            yield()
            assertEquals(null, editor.state.value?.structureResult)
            pending.complete(GraphResult.Failed(GraphProblem.Storage))
            val failed = states.first { it.structureTarget == null && it.structureProblem != null }
            assertEquals(block.id to GraphProblem.Storage, failed.structureProblem)
            assertEquals(composing, failed.edits[block.id]?.value)
            assertEquals(block.id, failed.focus)
            assertTrue(repository.saves.isEmpty() || repository.saves.none { it.content.contains("سلام") })
        }
    }

    @Test
    fun removingOnlyChildFocusesParentAndUndoRestoresTheChild() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this)
            val states = editor.state.filterNotNull()
            val child = block.copy(id = "child", parentId = block.id, content = "")
            val day = WorkspacePage(page, date, date)
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, child)
            repository.structureResponse = JournalStructureResult(WorkspaceOutline(day, listOf(block), true, false), block.id)
            editor.changeStructure(session, child.id, JournalBlockAction.REMOVE_EMPTY)
            val removed = states.first { it.revision == 1L }
            assertEquals(block.id, removed.focus)
            assertFalse(child.id in removed.edits)
            repository.structureResponse = JournalStructureResult(WorkspaceOutline(day, listOf(block, child), false, true), child.id)
            editor.undo(session)
            val restored = states.first { it.revision == 2L }
            assertEquals(child.id, restored.focus)
            assertEquals("", restored.edits[child.id]?.value?.text)
        }
    }

    @Test
    fun soleEmptyTodoBackspaceConvertsInPlaceKeepingFieldOwnershipAndHistory() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this)
            val states = editor.state.filterNotNull()
            val todo = WorkspaceBlock("todo", null, "", 0, emptyList(), "todo", null, null)
            val cleared = todo.copy(taskStatus = null)
            val day = WorkspacePage(page, date, date)
            val field = Any()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, todo)
            editor.fieldFocused(session, todo.id, field)
            var started = 0
            val finished = CompletableDeferred<Boolean>()
            repository.structureResponse = JournalStructureResult(WorkspaceOutline(day, listOf(cleared), true, false), todo.id)
            editor.removeEmptyFromField(
                session, todo.id, field,
                onFinished = { finished.complete(it) }, onBeforeStart = { started++ },
            )
            assertTrue(finished.await())
            assertEquals(1, started)
            assertEquals(listOf(JournalBlockAction.REMOVE_EMPTY), repository.structureActions)
            val converted = checkNotNull(editor.state.value)
            assertEquals(todo.id, converted.focus)
            assertEquals(null, converted.structureResult?.outline?.blocks?.single()?.taskStatus)
            assertEquals("", converted.edits[todo.id]?.value?.text)
            assertFalse(converted.locksInput(todo.id))

            // The same native field keeps writing rights after the in-place conversion,
            // so focus is not lost or re-created for the converted bullet.
            editor.changeFromField(session, todo.id, field, TextFieldValue("next"))
            assertEquals("next", editor.state.value?.edits?.get(todo.id)?.value?.text)
        }

        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this)
            val states = editor.state.filterNotNull()
            val todo = WorkspaceBlock("todo", null, "", 0, emptyList(), "todo", null, null)
            val cleared = todo.copy(taskStatus = null)
            val day = WorkspacePage(page, date, date)
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, todo)
            repository.structureResponse = JournalStructureResult(WorkspaceOutline(day, listOf(cleared), true, false), todo.id)
            editor.changeStructure(session, todo.id, JournalBlockAction.REMOVE_EMPTY)
            val converted = states.first { it.revision == 1L && it.structureTarget == null }
            assertEquals(todo.id, converted.focus)
            assertEquals(null, converted.structureResult?.outline?.blocks?.single()?.taskStatus)

            repository.structureResponse = JournalStructureResult(WorkspaceOutline(day, listOf(todo), false, true), todo.id)
            editor.undo(session)
            val restored = states.first { it.revision == 2L && it.structureTarget == null }
            assertEquals(todo.id, restored.focus)
            assertEquals("todo", restored.structureResult?.outline?.blocks?.single()?.taskStatus)
            repository.structureResponse = JournalStructureResult(WorkspaceOutline(day, listOf(cleared), true, false), todo.id)
            editor.redo(session)
            val clearedAgain = states.first { it.revision == 3L && it.structureTarget == null }
            assertEquals(todo.id, clearedAgain.focus)
            assertEquals(null, clearedAgain.structureResult?.outline?.blocks?.single()?.taskStatus)
            assertEquals(listOf("undo", "redo"), repository.historyCalls)
        }
    }

    @Test
    fun historyControlFlagsStayStableWhileAStructureActionIsBusy() = runBlocking<Unit> {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this)
            val states = editor.state.filterNotNull()
            val next = WorkspaceBlock("next", null, "", 0, emptyList(), null, null, null)
            val day = WorkspacePage(page, date, date)
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.observeHistory(session, date, canUndo = true, canRedo = false)
            val first = CompletableDeferred<GraphResult<JournalStructureResult>>()
            repository.pendingStructure = first
            editor.changeStructure(session, block.id, JournalBlockAction.INSERT_AFTER)
            repository.structureStarted.await()
            val busyUndo = checkNotNull(editor.state.value).historyControls()
            assertTrue(busyUndo.busy)
            assertTrue(busyUndo.canUndo)
            assertFalse(busyUndo.canRedo)
            first.complete(GraphResult.Ok(JournalStructureResult(
                WorkspaceOutline(day, listOf(block, next), true, true), next.id,
            )))
            val undone = states.first { it.revision == 1L && it.structureTarget == null }
            assertEquals(next.id, undone.focus)
            assertTrue(undone.historyControls().canUndo)
            assertTrue(undone.historyControls().canRedo)
            assertFalse(undone.historyControls().busy)

            val second = CompletableDeferred<GraphResult<JournalStructureResult>>()
            repository.pendingStructure = second
            editor.changeStructure(session, next.id, JournalBlockAction.INSERT_AFTER)
            repository.structureStarted.await()
            yield()
            val busyRedo = checkNotNull(editor.state.value).historyControls()
            assertTrue(busyRedo.busy)
            assertTrue(busyRedo.canUndo)
            assertTrue(busyRedo.canRedo)
            second.complete(GraphResult.Failed(GraphProblem.Invalid))
            states.first { it.revision == 1L && it.structureTarget == null && it.structureProblem != null }
        }
    }

    @Test
    fun delayedBackspaceKeepsOnlyTheTrustedNeighborCaretAndDraftAcrossBothScopes() = runBlocking {
        withTimeout(5_000) {
            for (outlinePage in listOf(WorkspacePage(page, date, date), WorkspacePage("project", "Project", null))) {
                val repository = FakeRepository()
                val deletion = CompletableDeferred<GraphResult<JournalStructureResult>>()
                repository.pendingStructure = deletion
                val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
                val states = editor.state.filterNotNull()
                val child = block.copy(id = "empty", parentId = block.id, content = "")
                val scope = outlinePage.editScope
                val parentField = Any()
                val emptyField = Any()
                val transferredField = Any()
                editor.enter(session)
                states.first { it.ready }
                editor.begin(session, outlinePage.id, scope, block)
                editor.fieldFocused(session, block.id, parentField)
                val draft = TextFieldValue("سلام GraphDesk", TextRange(4))
                editor.changeFromField(session, block.id, parentField, draft)
                // Keep the neighbor's autosave outstanding when Backspace hands off.
                val save = CompletableDeferred<GraphResult<BlockSnapshot>>()
                repository.pendingSave = save
                editor.begin(session, outlinePage.id, scope, child)
                repository.started.await()
                editor.fieldFocused(session, child.id, emptyField)
                editor.fieldBlurred(session, block.id, parentField)
                var accepted = 0
                val finished = CompletableDeferred<Boolean>()
                editor.removeEmptyFromField(session, child.id, emptyField,
                    onFinished = { finished.complete(it) }, onBeforeStart = { accepted++ })
                repository.structureStarted.await()
                assertEquals(1, accepted)
                val pending = checkNotNull(editor.state.value)
                assertEquals(child.id, pending.focus)
                assertTrue(pending.locksInput(child.id))
                assertTrue(pending.blocksGraphChange)
                editor.changeFromField(session, child.id, emptyField, TextFieldValue("late source input"))
                assertEquals("", editor.state.value?.edits?.get(child.id)?.value?.text)

                // The outlined parent is stale while its captured draft is in flight.
                val removed = JournalStructureResult(WorkspaceOutline(outlinePage, listOf(block), true, false), block.id)
                deletion.complete(GraphResult.Ok(removed))
                assertTrue(finished.await())
                assertEquals(block.id, editor.state.value?.focus)
                assertEquals(draft, editor.insertionTarget(session, block.id))
                assertFalse(child.id in checkNotNull(editor.state.value).edits)
                editor.changeFromField(session, child.id, emptyField, TextFieldValue("after acknowledgement"))
                editor.removeEmptyFromField(session, child.id, emptyField,
                    onFinished = { assertFalse(it) }, onBeforeStart = { error("Obsolete removal was accepted") })
                editor.fieldFocused(session, block.id, transferredField)
                editor.fieldBlurred(session, child.id, emptyField)
                assertEquals(draft, editor.insertionTarget(session, block.id))

                repository.pendingSave = null
                save.complete(GraphResult.Ok(BlockSnapshot(block.id, draft.text, 1)))
                states.first { it.working.isEmpty() }
                val savedParent = block.copy(content = draft.text, revision = 1)
                assertEquals(listOf(draft.text), repository.captures.map { it.content })
                assertEquals(listOf(SaveIntent(BlockSnapshot(block.id, block.content, 0), draft.text)), repository.saves)

                repository.structureResponse = JournalStructureResult(
                    WorkspaceOutline(outlinePage, listOf(savedParent, child), true, true), child.id)
                editor.undo(session)
                val restored = states.first { it.structureResult === repository.structureResponse }
                assertEquals(child.id, restored.focus)
                assertEquals("", restored.edits[child.id]?.value?.text)
                repository.structureResponse = JournalStructureResult(
                    WorkspaceOutline(outlinePage, listOf(savedParent), true, false), block.id)
                editor.redo(session)
                val redone = states.first { it.structureResult === repository.structureResponse }
                assertEquals(block.id, redone.focus)
                assertEquals(listOf(savedParent), redone.structureResult?.outline?.blocks)
                assertEquals(listOf(scope), repository.undoScopes)
                assertEquals(listOf("undo", "redo"), repository.historyCalls)
            }
        }
    }

    @Test
    fun rejectedRemovalUnlocksTheSameFieldWithoutLosingItsNativeOwner() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val failure = CompletableDeferred<GraphResult<JournalStructureResult>>()
            repository.pendingStructure = failure
            val editor = JournalBlockEditor(repository, this)
            val states = editor.state.filterNotNull()
            val empty = block.copy(content = "")
            val field = Any()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, empty)
            editor.fieldFocused(session, empty.id, field)
            val finished = CompletableDeferred<Boolean>()
            editor.removeEmptyFromField(session, empty.id, field,
                onFinished = { finished.complete(it) }, onBeforeStart = {})
            failure.complete(GraphResult.Failed(GraphProblem.Storage))
            assertFalse(finished.await())
            val failed = checkNotNull(editor.state.value)
            assertEquals(empty.id, failed.focus)
            assertFalse(failed.locksInput(empty.id))
            assertEquals(empty.id to GraphProblem.Storage, failed.structureProblem)
            editor.changeFromField(session, empty.id, field, TextFieldValue("سلام", composition = TextRange(0, 4)))
            assertEquals(TextRange(0, 4), editor.state.value?.edits?.get(empty.id)?.value?.composition)
            assertTrue(repository.saves.isEmpty())
        }
    }

    @Test
    fun anotherDayCannotDropAnInFlightSaveOrItsRecoveryOnFailure() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val save = CompletableDeferred<GraphResult<BlockSnapshot>>()
            repository.pendingSave = save
            val editor = JournalBlockEditor(repository, this)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("keep me"))
            editor.exit(session)
            repository.started.await()
            val yesterday = "2026-12-03"
            val sibling = block.copy(id = "other")
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage("previous", yesterday, yesterday), listOf(sibling), true, false), sibling.id,
            )
            editor.changeStructure(session, sibling.id, JournalBlockAction.MOVE_UP, yesterday)
            val moved = states.first { it.revision == 1L && it.structureTarget == null }
            assertTrue(block.id in moved.working)
            assertTrue(moved.blocksGraphChange)
            assertEquals("keep me", moved.edits[block.id]?.captured?.content)
            save.complete(GraphResult.Failed(GraphProblem.Storage))
            val failed = states.first { it.working.isEmpty() }
            assertEquals(GraphProblem.Storage, failed.edits[block.id]?.saveProblem)
            assertEquals("keep me", failed.edits[block.id]?.value?.text)
            repository.pendingSave = null
            editor.retry(session, block.id)
            states.first { it.revision == 2L && it.working.isEmpty() }
            assertEquals(repository.saves.first(), repository.saves.last())
        }
    }

    @Test
    fun undoBeforeAutosaveRebasesFocusedTextAndANewEditInvalidatesRedo() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 10_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("after"))
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block.copy(revision = 2)), true, true), block.id,
            )
            editor.undo(session)
            val undone = states.first { it.revision == 2L && it.structureTarget == null }
            assertEquals("after", repository.saves.single().content)
            assertEquals(block.id, undone.focus)
            assertEquals("before", undone.edits[block.id]?.value?.text)
            assertTrue(undone.historyControls().canRedo)
            editor.change(session, block.id, TextFieldValue("continued"))
            editor.redo(session)
            assertFalse(checkNotNull(editor.state.value).historyControls().canRedo)
            editor.exit(session)
            states.first { it.revision == 3L && it.working.isEmpty() }
            assertEquals(listOf("undo"), repository.historyCalls)
            assertEquals(SaveIntent(BlockSnapshot(block.id, "before", 2), "continued"), repository.saves.last())
        }
    }

    @Test
    fun historyAndRemovalDoNotSubmitCompositionOrReplayOverFailedSaves() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.observeHistory(session, date, true, true)
            editor.change(session, block.id, TextFieldValue("سلام", composition = TextRange(0, 4)))
            editor.undo(session)
            var beforeStart = 0
            editor.changeStructure(
                session, block.id, JournalBlockAction.REMOVE_EMPTY,
                onBeforeStart = { beforeStart++ },
            )
            assertEquals(0, beforeStart)
            assertTrue(repository.events.isEmpty())
            assertEquals(TextRange(0, 4), editor.state.value?.edits?.get(block.id)?.value?.composition)
            repository.pendingSave = CompletableDeferred(GraphResult.Failed(GraphProblem.Storage))
            editor.change(session, block.id, TextFieldValue("سلام"))
            editor.undo(session)
            val failed = states.first { it.structureProblem != null && it.structureTarget == null }
            assertEquals("سلام", failed.edits[block.id]?.captured?.content)
            assertTrue(repository.historyCalls.isEmpty())
        }
    }

    @Test
    fun historyUndoAndRedoApplyOutlineAndDropRemovedFocus() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.observeHistory(session, date, canUndo = true, canRedo = false)
            val other = block.copy(id = "other")
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(other), false, true),
                "",
            )
            editor.undo(session)
            val undone = states.first { it.revision == 1L && it.structureTarget == null }
            assertEquals(null, undone.focus)
            assertTrue(undone.edits.isEmpty())
            assertTrue(undone.history[date]?.canRedo == true)
            assertFalse(undone.history[date]?.canUndo ?: true)

            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block, other), true, false),
                block.id,
            )
            editor.redo(session)
            val redone = states.first { it.revision == 2L && it.structureTarget == null }
            assertEquals(null, redone.focus)
            assertTrue(redone.edits.isEmpty())
            assertTrue(redone.history[date]?.canUndo == true)
            assertEquals(listOf("undo", "redo"), repository.historyCalls)
        }
    }

    @Test
    fun cleanFlushExitAndRevertedTextStartNoWorkOrGraphBlock() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 10)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }

            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("changed", composition = TextRange(0, 7)))
            editor.change(session, block.id, TextFieldValue("before"))
            val reverted = checkNotNull(editor.state.value)
            assertTrue(reverted.working.isEmpty())
            assertEquals(block.id, reverted.focus)
            assertEquals("before", reverted.edits[block.id]?.value?.text)
            assertFalse(reverted.blocksGraphChange)

            editor.flush(session)
            val flushed = checkNotNull(editor.state.value)
            assertTrue(flushed.working.isEmpty())
            assertEquals(block.id, flushed.focus)
            assertTrue(flushed.edits.containsKey(block.id))
            assertFalse(flushed.blocksGraphChange)

            editor.exit(session)
            val exited = checkNotNull(editor.state.value)
            assertEquals(null, exited.focus)
            assertFalse(exited.edits.containsKey(block.id))
            assertTrue(exited.working.isEmpty())
            assertFalse(exited.blocksGraphChange)

            yield()
            assertTrue(repository.events.isEmpty())
        }
    }

    @Test
    fun staleOutlineCannotDropSavedTextAndFreshOutlinePrunesTheUnfocusedEdit() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 10_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("saved"))
            editor.exit(session)
            val saved = states.first { it.working.isEmpty() && it.edits[block.id]?.awaitingOutline == true }
            assertEquals("saved", saved.edits[block.id]?.base?.content)
            assertEquals("saved", saved.edits[block.id]?.value?.text)
            assertFalse(saved.blocksGraphChange)

            editor.observeOutline(session, page, listOf(block.copy(content = "before", revision = 0)))
            val stale = checkNotNull(editor.state.value)
            assertEquals("saved", stale.edits[block.id]?.value?.text)
            assertEquals("saved", stale.edits[block.id]?.base?.content)
            assertTrue(stale.edits[block.id]?.awaitingOutline == true)

            editor.observeOutline(session, page, listOf(block.copy(content = "saved", revision = 1)))
            val fresh = checkNotNull(editor.state.value)
            assertFalse(fresh.edits.containsKey(block.id))
            assertEquals(listOf("capture:saved", "save:saved"), repository.events)
        }
    }

    @Test
    fun enteringANewSessionDuringAnInFlightSaveLeavesTheNewSessionUntouched() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val pending = CompletableDeferred<GraphResult<BlockSnapshot>>()
            repository.pendingSave = pending
            val editor = JournalBlockEditor(repository, this, pauseMs = 5)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("old"))
            editor.exit(session)
            repository.started.await()

            val nextSession = SessionId("next")
            editor.enter(nextSession)
            states.first { it.session == nextSession && it.ready }
            repository.pendingSave = null
            editor.begin(nextSession, page, date, block)
            editor.change(nextSession, block.id, TextFieldValue("new session"))
            val newSaved = states.first { it.session == nextSession && it.revision == 1L && it.working.isEmpty() }
            assertEquals("new session", newSaved.edits[block.id]?.base?.content)
            assertEquals("new session", newSaved.edits[block.id]?.value?.text)

            pending.complete(GraphResult.Ok(BlockSnapshot(block.id, "old", 1)))
            yield()
            yield()
            assertEquals(newSaved, checkNotNull(editor.state.value))
        }
    }

    @Test
    fun ordinaryPageUndoRebasesOnlyItsOwnBlockAndRetainsJournalFlags() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 10_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            val ordinary = WorkspacePage("project", "Project", null)
            assertEquals("page:project", ordinary.editScope)
            editor.observeHistory(session, date, canUndo = false, canRedo = true)
            editor.begin(session, ordinary.id, "page:wrong", block)
            assertEquals(null, editor.state.value?.focus)
            editor.begin(session, ordinary.id, ordinary.editScope, block)
            editor.change(session, block.id, TextFieldValue("ویرایش"))
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(ordinary, listOf(block.copy(revision = 2)), true, true), block.id,
            )
            editor.undo(session)
            val undone = states.first { it.revision == 2L && it.structureTarget == null }
            assertEquals(listOf(ordinary.editScope), repository.undoScopes)
            assertEquals(BlockSnapshot(block.id, block.content, 2), undone.edits[block.id]?.base)
            assertEquals(JournalHistoryFlags(false, true), undone.history[date])
            assertTrue(undone.historyControls().canRedo)
        }
    }

    @Test
    fun redoKeepsAFocusedBlockReconciledWithTheNewBaseRevision() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 10_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("first"))
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block.copy(content = "before", revision = 2)), true, true),
                block.id,
            )
            editor.undo(session)
            val undone = states.first { it.revision == 2L && it.structureTarget == null }
            assertEquals(block.id, undone.focus)
            assertEquals("before", undone.edits[block.id]?.value?.text)
            assertEquals(BlockSnapshot(block.id, "before", 2), undone.edits[block.id]?.base)
            assertTrue(undone.edits[block.id]?.awaitingOutline == true)
            assertTrue(undone.historyControls().canRedo)

            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block.copy(content = "first", revision = 3)), true, false),
                block.id,
            )
            editor.redo(session)
            val redone = states.first { it.revision == 3L && it.structureTarget == null }
            assertEquals(block.id, redone.focus)
            assertEquals("first", redone.edits[block.id]?.value?.text)
            assertEquals(BlockSnapshot(block.id, "first", 3), redone.edits[block.id]?.base)
            assertEquals(listOf("undo", "redo"), repository.historyCalls)

            editor.change(session, block.id, TextFieldValue("continued"))
            editor.exit(session)
            val final = states.first { it.revision == 4L && it.working.isEmpty() }
            assertEquals("continued", final.edits[block.id]?.base?.content)
            assertEquals(SaveIntent(BlockSnapshot(block.id, "first", 3), "continued"), repository.saves.last())
        }
    }

    @Test
    fun selectionMovesConsecutiveRootsWithTheirSelectedDescendants() {
        val a = block.copy(id = "a")
        val b = block.copy(id = "b")
        val c = block.copy(id = "c", parentId = b.id)
        val d = block.copy(id = "d")
        val e = block.copy(id = "e")
        val blocks = listOf(a, b, d, e, c)
        assertEquals(JournalIndentSelection(listOf("b", "d"), true, false), journalIndentSelection(blocks, setOf("d", "c", "b")))
        assertEquals(JournalIndentSelection(listOf("c"), false, true), journalIndentSelection(blocks, setOf("c")))
        assertFalse(journalIndentSelection(blocks, setOf("b", "e")).canIndent)
        assertFalse(journalIndentSelection(blocks, setOf("c", "e")).canOutdent)
    }

    @Test
    fun insertsPageAtTheCurrentSelectionAndPreservesMixedText() {
        val text = "سلامreplaceworld"
        val edited = insertJournalText(TextFieldValue(text, TextRange(11, 4)), "[[صفحه]]")
        assertEquals("سلام [[صفحه]] world", edited.text)
        assertEquals(TextRange("سلام [[صفحه]] ".length), edited.selection)
    }

    @Test
    fun delayedLinkUsesTheOriginalCursorButPreservesNewTyping() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("before", TextRange.Zero))
            val original = checkNotNull(editor.insertionTarget(session, block.id))

            editor.change(session, block.id, TextFieldValue("before", TextRange(6)))
            assertTrue(editor.insertAtSelection(session, block.id, "[[Page]]", original))
            assertEquals("[[Page]] before", editor.insertionTarget(session, block.id)?.text)

            val beforeTyping = checkNotNull(editor.insertionTarget(session, block.id))
            editor.change(session, block.id, TextFieldValue("new text"))
            assertFalse(editor.insertAtSelection(session, block.id, "[[Today]]", beforeTyping))
            assertEquals("new text", editor.insertionTarget(session, block.id)?.text)
        }
    }

    @Test
    fun blankFirstBlockIsNeverPersistedOnExit() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            val createdIds = mutableListOf<String>()
            for (text in listOf("", "   \n")) {
                editor.startFirstBlock(session, date)
                val started = states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }
                val id = checkNotNull(started.focus)
                createdIds += id
                assertEquals(setOf(id), editor.pendingBlockIds(session, date).first())
                if (text.isNotEmpty()) editor.change(session, id, TextFieldValue(text))
                assertTrue(repository.creates.isEmpty())
                editor.exit(session)
                states.first { it.focus == null && id !in it.edits }
                assertTrue(editor.pendingBlockIds(session, date).first().isEmpty())
            }
            assertTrue(createdIds[0] != createdIds[1])
            assertTrue(repository.creates.isEmpty())
            assertTrue(repository.captures.isEmpty())
            assertTrue(repository.saves.isEmpty())
            assertTrue(repository.lineRequests.isEmpty())
            assertTrue(repository.structureActions.isEmpty())
        }
    }

    @Test
    fun firstNonblankBlockIsCreatedOnceAndReconciledByOutline() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val started = states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }
            val id = checkNotNull(started.focus)
            editor.change(session, id, TextFieldValue("سلام"))
            val created = states.first { it.edits[id]?.newBlock == false && it.revision == 1L && it.working.isEmpty() }
            assertEquals(CreateCall(date, id, "سلام"), repository.creates.single())
            assertEquals(page, created.edits[id]?.page)
            assertEquals("سلام", created.edits[id]?.base?.content)
            assertTrue(created.edits[id]?.awaitingOutline == true)
            assertEquals(setOf(id), editor.pendingBlockIds(session, date).first())
            assertTrue(repository.captures.isEmpty())
            assertTrue(repository.saves.isEmpty())

            editor.observeOutline(session, page, listOf(WorkspaceBlock(id, null, "سلام", 0, emptyList(), null, null, null)))
            val observed = states.first { it.edits[id]?.awaitingOutline == false }
            assertEquals(id, observed.focus)
            assertTrue(editor.pendingBlockIds(session, date).first().isEmpty())
            editor.exit(session)
            states.first { it.focus == null && id !in it.edits }
            assertEquals(1, repository.creates.size)
        }
    }

    @Test
    fun pendingFirstBlockTextIsGraphChangeAndBlocksStructureActions() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 10)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val id = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            assertFalse(editor.state.value?.blocksGraphChange ?: true)
            editor.change(session, id, TextFieldValue("draft"))
            assertTrue(editor.state.value?.blocksGraphChange ?: false)
            editor.changeStructure(session, id, JournalBlockAction.INSERT_AFTER, date)
            editor.reorderSiblings(session, date, listOf(id), null)
            editor.undo(session)
            yield()
            assertNull(editor.state.value?.structureTarget)
            assertTrue(repository.events.none { it == "structure" || it == "undo" || it == "redo" })
            val created = states.first { it.revision == 1L && it.working.isEmpty() }
            assertEquals(CreateCall(date, id, "draft"), repository.creates.single())
            assertEquals(listOf("create:draft"), repository.events)
            assertFalse(created.blocksGraphChange)
        }
    }

    @Test
    fun failedFirstBlockRetryReusesIdAndContent() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val pending = CompletableDeferred<GraphResult<CreatedJournalBlock>>()
            repository.pendingCreate = pending
            val editor = JournalBlockEditor(repository, this, pauseMs = 5)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val id = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            editor.change(session, id, TextFieldValue("دوباره"))
            repository.createStarted.await()
            pending.complete(GraphResult.Failed(GraphProblem.Storage))
            val failed = states.first { it.working.isEmpty() && it.edits[id]?.saveProblem == GraphProblem.Storage }
            assertTrue(failed.edits[id]?.newBlock == true)
            assertEquals(1, repository.creates.size)
            repository.pendingCreate = null
            editor.retry(session, id)
            val saved = states.first { it.revision == 1L && it.working.isEmpty() }
            assertEquals("دوباره", saved.edits[id]?.base?.content)
            assertEquals(listOf(CreateCall(date, id, "دوباره"), CreateCall(date, id, "دوباره")), repository.creates)
            assertTrue(repository.captures.isEmpty())
            assertTrue(repository.saves.isEmpty())
        }
    }

    @Test
    fun discardedFailedFirstBlockAllowsAFreshIdWithoutCreatingBlankBlock() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val pending = CompletableDeferred<GraphResult<CreatedJournalBlock>>()
            repository.pendingCreate = pending
            val editor = JournalBlockEditor(repository, this, pauseMs = 5)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val id = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            editor.change(session, id, TextFieldValue("خطا"))
            repository.createStarted.await()
            pending.complete(GraphResult.Failed(GraphProblem.Storage))
            states.first { it.working.isEmpty() && it.edits[id]?.saveProblem == GraphProblem.Storage }
            editor.discardEdit(session, id)
            states.first { it.focus == null && id !in it.edits && it.working.isEmpty() }
            assertTrue(editor.pendingBlockIds(session, date).first().isEmpty())
            editor.startFirstBlock(session, date)
            val next = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            assertTrue(next != id)
            assertEquals(setOf(next), editor.pendingBlockIds(session, date).first())
            assertEquals(1, repository.creates.size)
            editor.exit(session)
            states.first { it.focus == null && next !in it.edits }
            assertEquals(1, repository.creates.size)
        }
    }

    @Test
    fun newerTextTypedDuringFirstBlockCreateIsSavedAfterCreation() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val pending = CompletableDeferred<GraphResult<CreatedJournalBlock>>()
            repository.pendingCreate = pending
            val editor = JournalBlockEditor(repository, this, pauseMs = 5)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.startFirstBlock(session, date)
            val id = checkNotNull(states.first { it.focus != null && it.edits[it.focus]?.newBlock == true }.focus)
            editor.change(session, id, TextFieldValue("first"))
            repository.createStarted.await()
            editor.change(session, id, TextFieldValue("newer"))
            pending.complete(GraphResult.Ok(CreatedJournalBlock(page, BlockSnapshot(id, "first", 0))))
            val finished = states.first { it.revision == 2L && it.working.isEmpty() }
            assertEquals("newer", finished.edits[id]?.base?.content)
            assertEquals(listOf(CreateCall(date, id, "first")), repository.creates)
            assertEquals(listOf(SaveIntent(BlockSnapshot(id, "first", 0), "newer")), repository.saves)
            assertTrue(repository.captures.any { it.content == "newer" })
        }
    }

    @Test
    fun replaceRangeRewritesOnlyTheVerifiedOccurrenceAndAutosavesNormally() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("[[A]] and [[A]]", TextRange(2, 3)))
            assertTrue(editor.replaceRange(session, block.id, 0, 5, "[[A]]", "[[B]]"))
            val immediate = checkNotNull(editor.insertionTarget(session, block.id))
            assertEquals("[[B]] and [[A]]", immediate.text)
            assertEquals(TextRange(5), immediate.selection)
            assertNull(immediate.composition)
            val saved = states.first { it.revision == 1L && it.working.isEmpty() }
            assertEquals("[[B]] and [[A]]", saved.edits[block.id]?.base?.content)
            assertEquals("[[B]] and [[A]]", saved.edits[block.id]?.value?.text)
            assertEquals(TextRange(5), saved.edits[block.id]?.value?.selection)
            assertEquals(
                listOf(SaveIntent(BlockSnapshot(block.id, "before", 0), "[[B]] and [[A]]")),
                repository.saves,
            )
            assertEquals(listOf("[[B]] and [[A]]"), repository.captures.map { it.content })
        }
    }

    @Test
    fun replaceRangeJoinsUndoAndRedoWithoutBypassingPendingDraftHistory() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 10_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            assertTrue(editor.replaceRange(session, block.id, 0, 6, "before", "[[Page]]"))
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block.copy(revision = 2)), true, true),
                block.id,
            )
            editor.undo(session)
            val undone = states.first { it.revision == 2L && it.structureTarget == null }
            assertEquals("[[Page]]", repository.saves.single().content)
            assertEquals(block.id, undone.focus)
            assertEquals("before", undone.edits[block.id]?.value?.text)
            assertTrue(undone.historyControls().canRedo)
            assertTrue(editor.replaceRange(session, block.id, 0, 6, "before", "[[Other]]"))
            editor.redo(session)
            assertFalse(checkNotNull(editor.state.value).historyControls().canRedo)
            editor.exit(session)
            states.first { it.revision == 3L && it.working.isEmpty() }
            assertEquals(listOf("undo"), repository.historyCalls)
            assertEquals(SaveIntent(BlockSnapshot(block.id, "before", 2), "[[Other]]"), repository.saves.last())
        }
    }

    @Test
    fun replaceRangeAllowsPartialTextAndRejectsUnsafeEdits() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 10_000)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            assertFalse(editor.replaceRange(session, block.id, 0, 6, "before", "x"))
            val other = block.copy(id = "other")
            editor.begin(session, page, date, block)
            editor.begin(session, page, date, other)
            assertEquals(other.id, editor.state.value?.focus)
            assertFalse(editor.replaceRange(session, block.id, 0, 6, "before", "x"))
            assertFalse(editor.replaceRange(session, other.id, -1, 1, "b", "x"))
            assertFalse(editor.replaceRange(session, other.id, 4, 2, "before", "x"))
            assertFalse(editor.replaceRange(session, other.id, 0, 7, "before", "x"))
            assertFalse(editor.replaceRange(session, other.id, 0, 6, "wrong", "x"))
            assertFalse(editor.replaceRange(
                session, other.id, 0, 5, "befor", "x", expectedBlock = "befor!",
            ))
            assertEquals("before", editor.insertionTarget(session, other.id)?.text)
            editor.change(session, other.id, TextFieldValue("before", composition = TextRange(0, 6)))
            assertFalse(editor.replaceRange(session, other.id, 0, 6, "before", "x"))
            val composing = checkNotNull(editor.insertionTarget(session, other.id))
            assertEquals("before", composing.text)
            assertEquals(TextRange(0, 6), composing.composition)

            editor.change(session, other.id, TextFieldValue("before"))
            assertTrue(editor.replaceRange(
                session, other.id, 0, 5, "befor", "x", expectedBlock = "before",
            ))
            val replaced = checkNotNull(editor.insertionTarget(session, other.id))
            assertEquals("xe", replaced.text)
            assertEquals(TextRange(1), replaced.selection)
            editor.exit(session)
            states.first { it.focus == null && it.revision == 1L && it.working.isEmpty() }
            assertEquals("xe", repository.saves.single().content)
        }
    }

    @Test
    fun replaceRangeRejectsConflictingAndStructurallyLockedEdits() = runBlocking {
        withTimeout(5_000) {
            val conflictRepository = FakeRepository()
            val pendingSave = CompletableDeferred<GraphResult<BlockSnapshot>>()
            conflictRepository.pendingSave = pendingSave
            val conflictEditor = JournalBlockEditor(conflictRepository, this, pauseMs = 5)
            val conflictStates = conflictEditor.state.filterNotNull()
            conflictEditor.enter(session)
            conflictStates.first { it.ready }
            conflictEditor.begin(session, page, date, block)
            conflictEditor.change(session, block.id, TextFieldValue("changed"))
            conflictRepository.started.await()
            pendingSave.complete(GraphResult.Failed(GraphProblem.Conflict))
            val conflicted = conflictStates.first { it.working.isEmpty() && it.edits[block.id]?.conflict == true }
            assertEquals(block.id, conflicted.focus)
            assertFalse(conflictEditor.replaceRange(session, block.id, 0, 7, "changed", "x"))
            assertNull(conflictEditor.insertionTarget(session, block.id))
            assertEquals("changed", conflictEditor.state.value?.edits?.get(block.id)?.value?.text)
            assertEquals(conflicted.edits[block.id]?.value, conflictEditor.state.value?.edits?.get(block.id)?.value)

            val lockRepository = FakeRepository()
            val pendingStructure = CompletableDeferred<GraphResult<JournalStructureResult>>()
            lockRepository.pendingStructure = pendingStructure
            val lockEditor = JournalBlockEditor(lockRepository, this, pauseMs = 5)
            val lockStates = lockEditor.state.filterNotNull()
            lockEditor.enter(session)
            lockStates.first { it.ready }
            lockEditor.begin(session, page, date, block)
            lockEditor.enterBlock(session, block.id)
            val locked = checkNotNull(lockEditor.state.value)
            assertEquals(block.id, locked.enteringId)
            assertTrue(locked.locksInput(block.id))
            assertFalse(lockEditor.replaceRange(session, block.id, 0, 6, "before", "x"))
            assertEquals("before", lockEditor.state.value?.edits?.get(block.id)?.value?.text)
            pendingStructure.complete(GraphResult.Failed(GraphProblem.Storage))
            val unlocked = lockStates.first { it.structureTarget == null && it.enteringId == null }
            assertEquals(block.id, unlocked.focus)
            assertTrue(lockEditor.replaceRange(session, block.id, 0, 6, "before", "[[Page]]"))
            assertEquals("[[Page]]", lockEditor.state.value?.edits?.get(block.id)?.value?.text)
            lockEditor.exit(session)
            val saved = lockStates.first { it.revision == 1L && it.working.isEmpty() }
            assertEquals("[[Page]]", saved.edits[block.id]?.base?.content)
        }
    }

    @Test
    fun replaceRangeSelectionGuardRejectsChangedBlockAndPreservesDraftAndSelection() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this, pauseMs = 5)
            val states = editor.state.filterNotNull()
            editor.enter(session)
            states.first { it.ready }
            editor.begin(session, page, date, block)
            editor.change(session, block.id, TextFieldValue("before target after", TextRange(7, 13)))

            // A stale whole-block snapshot rejects the replacement without touching the draft.
            assertFalse(
                editor.replaceRange(
                    session, block.id, 7, 13, "target", "[[Page]]", expectedBlock = "other block",
                ),
            )
            val rejected = checkNotNull(editor.insertionTarget(session, block.id))
            assertEquals("before target after", rejected.text)
            assertEquals(TextRange(7, 13), rejected.selection)

            assertTrue(
                editor.replaceRange(
                    session, block.id, 7, 13, "target", "[[Page]]", expectedBlock = "before target after",
                ),
            )
            val immediate = checkNotNull(editor.insertionTarget(session, block.id))
            assertEquals("before [[Page]] after", immediate.text)
            assertEquals(TextRange(15), immediate.selection)
            assertEquals(null, immediate.composition)
            val saved = states.first { it.revision == 1L && it.working.isEmpty() }
            assertEquals("before [[Page]] after", saved.edits[block.id]?.base?.content)
            assertEquals(TextRange(15), saved.edits[block.id]?.value?.selection)
            assertEquals(
                listOf(SaveIntent(BlockSnapshot(block.id, "before", 0), "before [[Page]] after")),
                repository.saves,
            )
            assertEquals(listOf("before [[Page]] after"), repository.captures.map { it.content })

            // Editing after the captured selection blocks a later replacement and keeps the new draft.
            editor.change(session, block.id, TextFieldValue("edited [[Page]] after", TextRange(21)))
            assertFalse(
                editor.replaceRange(
                    session, block.id, 7, 15, "[[Page]]", "[[Other]]",
                    expectedBlock = "before [[Page]] after",
                ),
            )
            val afterEdit = checkNotNull(editor.insertionTarget(session, block.id))
            assertEquals("edited [[Page]] after", afterEdit.text)
            assertEquals(TextRange(21), afterEdit.selection)
        }
    }

    @Test
    fun templateReceiptAdoptsRealFocusAndCaretWithoutCreatingOrSaving() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            val editor = JournalBlockEditor(repository, this)
            editor.enter(session)
            editor.state.filterNotNull().first { it.ready }
            val row = block.copy(content = "🌱 سلام", revision = 1)
            val receipt = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(row), true, false), row.id)
            val intent = TemplateIntent("request", date, page, 3, 42u, row.content, 2)
            assertFalse(editor.adoptTemplate(SessionId("old"), intent, receipt))
            assertFalse(editor.adoptTemplate(session, intent.copy(date = "2026-01-01"), receipt))
            assertTrue(editor.adoptTemplate(session, intent, receipt))
            val state = requireNotNull(editor.state.value)
            assertEquals(row.id, state.focus)
            assertEquals(receipt, state.structureResult)
            assertEquals(TextRange(2), state.edits.getValue(row.id).value.selection)
            assertFalse(state.edits.getValue(row.id).dirty)
            assertTrue(state.historyControls().canUndo)
            editor.exit(session)
            editor.flush(session)
            yield()
            assertTrue(repository.saves.isEmpty() && repository.captures.isEmpty())
            assertTrue(repository.lineRequests.isEmpty() && repository.creates.isEmpty())
        }
    }

    @Test
    fun templateHandoffRequiresMatchingDurableCaptureAndRejectsStaleEditor() = runBlocking {
        withTimeout(5_000) {
            for (fail in listOf(false, true)) {
                val repository = FakeRepository()
                repository.failCapture = fail
                val editor = JournalBlockEditor(repository, this)
                editor.enter(session)
                editor.state.filterNotNull().first { it.ready }
                val day = TemplateDay(session, "graph", date)
                val receipt = JournalStructureResult(
                    WorkspaceOutline(WorkspacePage(page, date, date), listOf(block), true, false), block.id)
                val intent = TemplateIntent("request", date, page, 3, 42u, block.content, 2)
                assertTrue(editor.adoptTemplate(session, intent, receipt))
                val later = TemplateText("", 0)
                assertFalse(editor.acceptTemplateText(day.copy(session = SessionId("old")), receipt, later))
                assertFalse(editor.acceptTemplateText(day.copy(date = "2026-12-03"), receipt, later))
                assertTrue(repository.captures.isEmpty())
                assertEquals(!fail, editor.acceptTemplateText(day, receipt, later))
                if (!fail) assertEquals("", repository.captures.single().content)
                assertFalse(editor.adoptTemplate(session, intent, receipt))
                assertFalse(editor.acceptTemplateText(day, receipt, TemplateText("stale", 1)))
                assertEquals("", editor.state.value?.edits?.get(block.id)?.value?.text)
                editor.exit(session)
            }
        }
    }

    private class FakeRepository : JournalEditRepository {
        var failCapture = false
        val creates = mutableListOf<CreateCall>()
        var pendingCreate: CompletableDeferred<GraphResult<CreatedJournalBlock>>? = null
        val createStarted = CompletableDeferred<Unit>()
        val captures = mutableListOf<StoredJournalEdit>()
        val events = mutableListOf<String>()
        val saves = mutableListOf<SaveIntent>()
        val started = CompletableDeferred<Unit>()
        var pendingSave: CompletableDeferred<GraphResult<BlockSnapshot>>? = null
        val structureStarted = CompletableDeferred<Unit>()
        var pendingStructure: CompletableDeferred<GraphResult<JournalStructureResult>>? = null
        var structureResponse: JournalStructureResult? = null
        var lastMove: JournalSiblingMove? = null
        val taskChanges = mutableListOf<Pair<String?, String?>>()
        val taskConversionDates = mutableListOf<String>()
        val taskUndos = mutableListOf<TaskUndoCall>()
        var taskUndoHead: TaskUndoCall? = null
        private var nextTaskSerial = 41uL
        val historyCalls = mutableListOf<String>()
        val structureActions = mutableListOf<JournalBlockAction>()
        val splits = mutableListOf<SplitCall>()
        var openLine = false
        var pendingLine: CompletableDeferred<GraphResult<JournalStructureResult>>? = null
        val lineStarted = CompletableDeferred<Unit>()
        val lineRequests = mutableListOf<String>()

        override suspend fun startJournalLine(session: SessionId, date: String, id: String): GraphResult<JournalStructureResult> {
            lineRequests += id
            lineStarted.complete(Unit)
            pendingLine?.let { return it.await() }
            if (!openLine) return GraphResult.Failed(GraphProblem.Storage)
            val newLine = WorkspaceBlock(id, null, "", 0, emptyList(), null, null, null)
            return GraphResult.Ok(JournalStructureResult(WorkspaceOutline(WorkspacePage("journal", date, date), listOf(newLine), false, false), id))
        }

        override suspend fun createJournalBlock(
            session: SessionId, date: String, id: String, content: String,
        ): GraphResult<CreatedJournalBlock> {
            creates += CreateCall(date, id, content)
            events += "create:$content"
            createStarted.complete(Unit)
            return pendingCreate?.await() ?: GraphResult.Ok(CreatedJournalBlock("journal", BlockSnapshot(id, content, 0)))
        }

        override suspend fun changeJournalStructure(
            session: SessionId, date: String, id: String, action: JournalBlockAction,
        ): GraphResult<JournalStructureResult> {
            structureActions += action
            events += "structure"
            structureStarted.complete(Unit)
            pendingStructure?.let { return it.await() }
            return structureResponse?.let { GraphResult.Ok(it) } ?: GraphResult.Failed(GraphProblem.Invalid)
        }

        override suspend fun splitJournalBlock(
            session: SessionId, date: String, id: String, start: Int, end: Int,
        ): GraphResult<JournalStructureResult> {
            splits += SplitCall(date, id, start, end)
            events += "split"
            structureStarted.complete(Unit)
            pendingStructure?.let { return it.await() }
            return structureResponse?.let { GraphResult.Ok(it) } ?: GraphResult.Failed(GraphProblem.Invalid)
        }

        override suspend fun reorderJournalSiblings(
            session: SessionId, date: String, ids: List<String>, before: String?,
        ): GraphResult<JournalStructureResult> {
            lastMove = JournalSiblingMove(ids, before)
            return structureResponse?.let { GraphResult.Ok(it) } ?: GraphResult.Failed(GraphProblem.Invalid)
        }

        override suspend fun changeJournalIndent(session: SessionId, date: String, ids: List<String>, increase: Boolean) =
            structureResponse?.let { GraphResult.Ok(it) } ?: GraphResult.Failed(GraphProblem.Invalid)

        override suspend fun moveJournalSubtrees(
            session: SessionId, date: String, ids: List<String>, target: String, placement: JournalDropPlacement,
        ) = structureResponse?.let { GraphResult.Ok(it) } ?: GraphResult.Failed(GraphProblem.Invalid)

        override suspend fun changeJournalTaskStatusWithDateTracked(
            session: SessionId, date: String, id: String, expected: String?, status: String?,
            conversionDate: String,
        ): GraphResult<JournalTaskChangeReceipt> {
            taskChanges += expected to status
            taskConversionDates += conversionDate
            val structure = structureResponse ?: return GraphResult.Failed(GraphProblem.Invalid)
            val serial = if (expected == status) null else nextTaskSerial++
            if (serial != null) taskUndoHead = TaskUndoCall(session, date, id, serial)
            return GraphResult.Ok(JournalTaskChangeReceipt(structure, serial))
        }

        override suspend fun undoJournalTaskChange(
            session: SessionId, date: String, id: String, serial: ULong,
        ): GraphResult<JournalStructureResult> {
            val request = TaskUndoCall(session, date, id, serial)
            taskUndos += request
            if (request != taskUndoHead) return GraphResult.Failed(GraphProblem.Conflict)
            val structure = structureResponse ?: return GraphResult.Failed(GraphProblem.Invalid)
            taskUndoHead = null
            return GraphResult.Ok(structure)
        }

        override suspend fun setJournalTaskPriority(session: SessionId, date: String, id: String, priority: JournalTaskPriority?) =
            GraphResult.Failed(GraphProblem.Internal)

        val undoScopes = mutableListOf<String>()
        override suspend fun undoJournalChange(session: SessionId, date: String): GraphResult<JournalStructureResult> {
            undoScopes += date
            historyCalls += "undo"
            return structureResponse?.let { GraphResult.Ok(it) } ?: GraphResult.Failed(GraphProblem.Invalid)
        }

        override suspend fun redoJournalChange(session: SessionId, date: String): GraphResult<JournalStructureResult> {
            historyCalls += "redo"
            return structureResponse?.let { GraphResult.Ok(it) } ?: GraphResult.Failed(GraphProblem.Invalid)
        }

        override suspend fun listJournalEdits(session: SessionId) = GraphResult.Ok(emptyList<StoredJournalEdit>())

        override suspend fun captureJournalEdit(session: SessionId, page: String, base: BlockSnapshot, content: String): GraphResult<StoredJournalEdit> {
            events += "capture:$content"
            if (failCapture) return GraphResult.Failed(GraphProblem.Storage)
            val captured = StoredJournalEdit(
                (captures.size + 1).toString(), page, null,
                NativeBlock(BlockId(base.id), base.content, base.revision), content, 0, false,
            )
            captures += captured
            return GraphResult.Ok(captured)
        }

        override suspend fun saveJournalEdit(session: SessionId, date: String, base: BlockSnapshot, content: String): GraphResult<BlockSnapshot> {
            events += "save:$content"
            saves += SaveIntent(base, content)
            started.complete(Unit)
            return pendingSave?.await() ?: GraphResult.Ok(base.copy(content = content, revision = base.revision + 1))
        }

        override suspend fun discardJournalEdit(session: SessionId, edit: StoredJournalEdit) = GraphResult.Ok(Unit)
    }
}
