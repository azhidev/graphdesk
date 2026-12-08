package org.graphdesk.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.BlockSnapshot as NativeBlock
import org.graphdesk.ffi.StoredJournalEdit
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JournalBlockEditorTest {
    private val session = SessionId("session")
    private val page = "journal"
    private val date = "2026-12-04"
    private val block = WorkspaceBlock("block", null, "before", 0, emptyList(), null)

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
            val next = WorkspaceBlock("new", null, "", 0, emptyList(), null)
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block.copy(content = "new text", revision = 1), next)),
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
            try {
                editor.begin(session, page, date, block)
                editor.change(session, block.id, TextFieldValue("new text"))
                editor.changeStructure(session, block.id, JournalBlockAction.INSERT_AFTER)
                states.first { it.focus == next.id && it.structureTarget == null }
                yield()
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
    fun movingAnUnfocusedBlockDoesNotOpenTheKeyboard() = runBlocking {
        withTimeout(5_000) {
            val repository = FakeRepository()
            repository.structureResponse = JournalStructureResult(
                WorkspaceOutline(WorkspacePage(page, date, date), listOf(block)), block.id,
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
    fun swipeRevealsThenArmsDifferentActionsAndCanReturnToNeutral() {
        val menu = journalMenuSwipeDistance.value
        assertEquals(JournalSwipe(true, JournalSwipeStage.Reveal), journalSwipe(12f, 11f, 36f, menu))
        assertEquals(JournalSwipe(false, JournalSwipeStage.Indent), journalSwipe(-36f, 11f, 36f, menu))
        assertEquals(JournalSwipe(false, JournalSwipeStage.Indent), journalSwipe(-104f, 11f, 36f, menu))
        assertEquals(JournalSwipe(false, JournalSwipeStage.Indent), journalSwipe(1f - menu, 11f, 36f, menu))
        assertEquals(JournalSwipe(false, JournalSwipeStage.Secondary), journalSwipe(-menu, 11f, 36f, menu))
        assertEquals(null, journalSwipe(3f, 11f, 36f, menu))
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

    private class FakeRepository : JournalEditRepository {
        val captures = mutableListOf<StoredJournalEdit>()
        val events = mutableListOf<String>()
        val saves = mutableListOf<SaveIntent>()
        val started = CompletableDeferred<Unit>()
        var pendingSave: CompletableDeferred<GraphResult<BlockSnapshot>>? = null
        var structureResponse: JournalStructureResult? = null
        var openLine = false
        val lineRequests = mutableListOf<String>()

        override suspend fun startJournalLine(session: SessionId, date: String, id: String): GraphResult<JournalStructureResult> {
            lineRequests += id
            if (!openLine) return GraphResult.Failed(GraphProblem.Storage)
            val newLine = WorkspaceBlock(id, null, "", 0, emptyList(), null)
            return GraphResult.Ok(JournalStructureResult(WorkspaceOutline(WorkspacePage("journal", date, date), listOf(newLine)), id))
        }

        override suspend fun changeJournalStructure(
            session: SessionId, date: String, id: String, action: JournalBlockAction,
        ): GraphResult<JournalStructureResult> {
            events += "structure"
            return structureResponse?.let { GraphResult.Ok(it) } ?: GraphResult.Failed(GraphProblem.Invalid)
        }

        override suspend fun changeJournalIndent(session: SessionId, date: String, ids: List<String>, increase: Boolean) =
            structureResponse?.let { GraphResult.Ok(it) } ?: GraphResult.Failed(GraphProblem.Invalid)

        override suspend fun setJournalTodo(session: SessionId, date: String, id: String, enabled: Boolean) =
            structureResponse?.let { GraphResult.Ok(it) } ?: GraphResult.Failed(GraphProblem.Invalid)

        override suspend fun listJournalEdits(session: SessionId) = GraphResult.Ok(emptyList<StoredJournalEdit>())

        override suspend fun captureJournalEdit(session: SessionId, page: String, base: BlockSnapshot, content: String): GraphResult<StoredJournalEdit> {
            events += "capture:$content"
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
