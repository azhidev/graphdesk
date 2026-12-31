package org.graphdesk.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.MobileDailyTemplateConfig
import org.graphdesk.ffi.MobileDailyTemplateNode
import org.graphdesk.ffi.MobileJournalTemplateDisposition
import org.graphdesk.ffi.MobileJournalTemplatePreview
import org.graphdesk.ffi.MobileTemplateFirstInput
import org.graphdesk.ffi.MobileTemplateTarget
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class JournalTemplateInputControllerTest {
    private val day = TemplateDay(SessionId("live"), UUID.randomUUID().toString(), "2026-01-03")
    private val preview = MobileJournalTemplatePreview(day.date, MobileJournalTemplateDisposition.ELIGIBLE_PREVIEW,
        MobileDailyTemplateConfig(9L, true, "2026-12-31", listOf(
            MobileDailyTemplateNode(1u, null, "Heading", null, null),
            MobileDailyTemplateNode(8u, 1u, "Seed", "todo", null),
        )), false, WorkspacePage("page", day.date, day.date))
    private val edit = templateField("🌱 یاد", 2)
    private val receipt = JournalStructureResult(WorkspaceOutline(preview.page!!, listOf(
        WorkspaceBlock("real", null, edit.text, 1, emptyList(), "todo", null, null),
    ), true, false), "real")

    private inner class Fixture(scope: CoroutineScope) : TemplateStorage {
        var active = true
        var here = true
        var failWrite = false
        var failGraph = false
        var failCleanup = false
        var stored: TemplateRecord? = null
        val disk get() = stored?.intent
        var adoptOk = true
        var captured = true
        var blockWrite: CompletableDeferred<Unit>? = null
        var handoff: CompletableDeferred<Unit>? = null
        var typing = TemplateTyping()
        suspend fun idle() = withTimeout(3_000) {
            controller.pending.first { it[day]?.busy == false }.getValue(day)
        }
        var writes = 0
        var invalidations = 0
        var adoptions = 0
        var wait: CompletableDeferred<Unit>? = null
        val calls = mutableListOf<MobileTemplateFirstInput>()
        val changes = mutableListOf<Pair<String, TextFieldValue>>()
        var captureFree = true
        val controller = JournalTemplateInputController(scope, this, { active && it == day },
            { _, input ->
                assertEquals(disk?.input(), input)
                calls.add(input)
                wait?.await()
                if (failGraph) GraphResult.Failed(GraphProblem.Storage) else GraphResult.Ok(receipt)
            }, { invalidations++ }, { captureFree }, { _, result, value ->
                assertEquals(stored?.later, value)
                changes.add(result.focusId to templateField(value.text, value.caret))
                handoff?.await()
                captured
            })

        override suspend fun readRecord(day: TemplateDay) = stored
        override suspend fun persistRecord(day: TemplateDay, expected: TemplateRecord?, record: TemplateRecord) {
            assertEquals(expected, stored)
            if (stored == record) return
            writes++
            blockWrite?.await()
            if (failWrite) error("storage")
            assertTrue(disk == null || disk == record.intent)
            stored = record
        }
        override suspend fun removeRecord(day: TemplateDay, record: TemplateRecord) {
            assertEquals(record, stored)
            if (failCleanup) error("cleanup")
            stored = null
        }

        fun adopt(intent: TemplateIntent, result: JournalStructureResult): Boolean {
            assertEquals(disk, intent)
            assertEquals(receipt, result)
            adoptions++
            return adoptOk
        }
        fun type(value: TextFieldValue = edit, selected: UInt? = 8u, revision: Long = 9L) =
            controller.accept(day, "page", preview, revision, selected, 8u, value, { here }, typing, ::adopt)
        fun retry() = controller.retry(day, disk!!, { here }, ::adopt)
    }

    @Test fun classificationChecksDatePageRevisionAndLegacyHistory() {
        fun mode(snapshot: MobileJournalTemplatePreview) = templateMode(day, "page", snapshot, 9L)
        assertEquals(TemplateMode.Preview, mode(preview))
        assertEquals(TemplateMode.Error, mode(preview.copy(date = "2026-01-04")))
        assertEquals(TemplateMode.Error, mode(preview.copy(page = null)))
        assertEquals(TemplateMode.Error, mode(preview.copy(hasBlocks = true)))
        assertEquals(TemplateMode.Error, templateMode(day, "page", preview, 10L))
        for (disposition in listOf(MobileJournalTemplateDisposition.DISABLED,
            MobileJournalTemplateDisposition.EXCLUDED, MobileJournalTemplateDisposition.MANUAL_PREVIEW_ONLY)) {
            assertEquals(TemplateMode.Ordinary, mode(preview.copy(disposition = disposition)))
        }
    }

    @Test fun inspectionSelectionCompositionAndStaleEventsNeverWrite() = runBlocking {
        val f = Fixture(this)
        assertFalse(f.type())
        f.controller.inspect(day)
        assertFalse(f.type(selected = null))
        assertFalse(f.type(selected = 1u))
        assertFalse(f.type(templateField("Seed", 1)))
        assertFalse(f.type(templateField("Seed\n", 5)))
        assertFalse(f.type(TextFieldValue(" \n")))
        assertFalse(f.type(edit.copy(composition = TextRange(0, 2))))
        assertFalse(f.type(revision = 10))
        f.active = false
        assertFalse(f.type())
        yield()
        assertEquals(0, f.writes)
        assertTrue(f.calls.isEmpty())
    }

    @Test fun sealOncePersistBeforeGraphAndRetryExactRequestAfterFailure() = runBlocking {
        val f = Fixture(this)
        f.controller.inspect(day)
        f.failWrite = true
        assertTrue(f.type())
        assertFalse(f.type(templateField("later", 3)))
        yield()
        assertTrue(f.controller.blocksSwitch)
        assertTrue(f.calls.isEmpty())
        val sealedInput = f.controller.pending.value.getValue(day).intent!!
        assertEquals(2, sealedInput.caret)
        assertTrue(sealedInput.matchesEdit(receipt))
        assertFalse(sealedInput.copy(date = "2026-01-04").matchesEdit(receipt))
        assertFalse(sealedInput.copy(page = "other").matchesEdit(receipt))
        assertFalse(sealedInput.copy(content = "stale").matchesEdit(receipt))
        assertFalse(sealedInput.matchesEdit(receipt.copy(outline = receipt.outline.copy(
            blocks = listOf(receipt.outline.blocks.single().copy(revision = 2))))))
        assertEquals(MobileTemplateFirstInput(UUID.fromString(sealedInput.request).toString(),
            day.date, "page", 9L, MobileTemplateTarget.Edit(8u), edit.text), sealedInput.input())
        f.failWrite = false
        f.failGraph = true
        f.controller.retry(day, sealedInput, { true }, f::adopt)
        yield()
        assertEquals(sealedInput, f.disk)
        assertFalse(f.controller.blocksSwitch)
        f.failGraph = false
        f.retry()
        f.retry()
        yield()
        assertEquals(listOf(sealedInput.input(), sealedInput.input()), f.calls)
        assertEquals(1, f.adoptions)
        assertEquals(1, f.invalidations)
        assertNull(f.disk)
        assertEquals(2, templateField(edit.text, 2).selection.end)
        assertEquals(2, templateField("🌱", 99).selection.end)
    }

    @Test fun captureReservationAndLaterTypingRespectOriginalEditReceipt() = runBlocking {
        val f = Fixture(this)
        f.controller.inspect(day)
        f.captureFree = false
        assertFalse(f.type())
        f.captureFree = true
        val gate = CompletableDeferred<Unit>()
        f.wait = gate
        assertTrue(f.type())
        yield()
        val sealed = requireNotNull(f.disk)
        val later = templateField("🌱 یادداشت", 10)
        f.controller.continueTyping(day, f.typing, 8u, later)
        f.controller.continueTyping(day, f.typing, 1u, templateField("wrong", 5))
        f.here = false
        gate.complete(Unit)
        val state = f.idle()
        assertTrue(state.durable)
        assertFalse(f.controller.blocksSwitch)
        assertEquals(TemplateText(later.text, later.selection.end), f.stored?.later)
        assertEquals(sealed, f.disk)
        f.here = true
        f.retry()
        yield()
        assertEquals(List(2) { sealed.input() }, f.calls)
        assertEquals("real" to later, f.changes.single())
        assertFalse(f.controller.blocksSwitch)
        assertNull(f.disk)
    }

    @Test fun cleanupFailureKeepsTheOriginalRequestUntilMatchingDiscard() = runBlocking {
        val f = Fixture(this)
        f.controller.inspect(day)
        f.failCleanup = true
        assertTrue(f.type())
        val review = f.idle()
        val intent = requireNotNull(f.disk)
        assertEquals(1, f.adoptions)
        assertTrue(f.controller.pending.value.getValue(day).storageError)
        f.controller.discard(day, review.copy(record = TemplateRecord(intent.copy(content = "other"))))
        yield()
        assertEquals(intent, f.disk)
        f.failCleanup = false
        f.controller.discard(day, review)
        yield()
        assertNull(f.disk)
        assertEquals(1, f.calls.size)
    }

    @Test fun lateReceiptRequiresReviewEvenAfterReopening() = runBlocking {
        for (switchSession in listOf(false, true)) {
            val f = Fixture(this)
            f.controller.inspect(day)
            val gate = CompletableDeferred<Unit>()
            f.wait = gate
            assertTrue(f.type())
            yield()
            assertTrue(f.controller.blocksSwitch)
            if (switchSession) f.active = false else f.here = false
            gate.complete(Unit)
            f.idle()
            assertEquals(0, f.adoptions)
            assertEquals(if (switchSession) 0 else 1, f.invalidations)
            val reopened = Fixture(this)
            reopened.stored = requireNotNull(f.stored)
            reopened.controller.inspect(day)
            assertTrue(reopened.calls.isEmpty())
            reopened.retry()
            yield()
            assertEquals(f.calls, reopened.calls)
            assertEquals(1, reopened.adoptions)
            assertNull(reopened.disk)
        }
    }

    @Test fun rapidInputDuringWriteAndQueuedBlankAtCloseSurviveRestart() = runBlocking {
        val f = Fixture(this)
        f.controller.inspect(day)
        val receiptGate = CompletableDeferred<Unit>()
        f.wait = receiptGate
        f.adoptOk = false
        f.typing = TemplateTyping {
            assertTrue(f.controller.continueTyping(day, f.typing, 8u, templateField("", 0)))
        }
        assertTrue(f.type())
        yield()
        val original = requireNotNull(f.disk)
        fun send(value: TextFieldValue) = f.controller.continueTyping(day, f.typing, 8u, value)
        assertFalse(f.controller.continueTyping(day.copy(session = SessionId("old")), f.typing, 8u, edit))
        assertFalse(f.controller.continueTyping(day, TemplateTyping(), 8u, edit))
        send(edit.copy(selection = TextRange.Zero))
        send(templateField("composing", 9).copy(composition = TextRange(0, 9)))
        yield()
        assertEquals(1, f.writes)
        val writing = CompletableDeferred<Unit>()
        f.blockWrite = writing
        send(templateField("early", 2))
        yield()
        repeat(30) { send(templateField("fast $it", 4)) }
        assertFalse(f.controller.pending.value.getValue(day).durable)
        writing.complete(Unit)
        withTimeout(3_000) { f.controller.pending.first { it[day]?.durable == true } }
        assertEquals(TemplateRecord(original, TemplateText("fast 29", 4)), f.stored)
        assertEquals(3, f.writes)
        receiptGate.complete(Unit)
        assertTrue(f.idle().durable)
        assertEquals(TemplateRecord(original, TemplateText("", 0)), f.stored)
        assertTrue(f.changes.isEmpty())
        assertFalse(send(edit))

        val reopened = Fixture(this)
        reopened.stored = f.stored
        reopened.controller.inspect(day)
        assertTrue(reopened.calls.isEmpty())
        reopened.captured = false
        reopened.retry()
        assertEquals(f.stored, reopened.idle().record)
        assertEquals(f.stored, reopened.stored)
        reopened.captured = true
        reopened.handoff = CompletableDeferred()
        reopened.retry()
        yield()
        assertEquals(f.stored, reopened.stored)
        reopened.handoff!!.complete(Unit)
        assertNull(reopened.idle().record)
        assertNull(reopened.stored)
        assertEquals(List(2) { original.input() }, reopened.calls)
        assertEquals(List(2) { "real" to templateField("", 0) }, reopened.changes)
    }

    @Test fun laterWriteFailureKeepsUnsavedTextAndRetryPersistsItBeforeHandoff() = runBlocking {
        val f = Fixture(this)
        f.controller.inspect(day)
        f.wait = CompletableDeferred()
        assertTrue(f.type())
        yield()
        val first = requireNotNull(f.disk)
        f.failWrite = true
        f.controller.continueTyping(day, f.typing, 8u, templateField("new", 1))
        f.wait!!.complete(Unit)
        val failed = f.idle()
        assertTrue(failed.storageError && !failed.durable && f.controller.blocksSwitch)
        assertEquals(TemplateRecord(first), f.stored)
        assertEquals(0, f.adoptions)
        f.failWrite = false
        f.failCleanup = true
        f.retry()
        val review = f.idle()
        assertTrue(review.storageError && review.durable)
        assertEquals(TemplateRecord(first, TemplateText("new", 1)), f.stored)
        assertEquals(List(2) { first.input() }, f.calls)
        assertEquals("real" to templateField("new", 1), f.changes.single())
        f.failCleanup = false
        f.controller.discard(day, failed)
        yield()
        assertEquals(review.record, f.stored)
        f.retry()
        assertNull(f.idle().record)
        assertNull(f.stored)
        assertEquals(2, f.calls.size)
        assertEquals(1, f.changes.size)
    }

    @Test fun cancellationDuringHandoffLeavesExactRecoveryForAnotherSession() = runBlocking {
        val f = Fixture(this)
        f.controller.inspect(day)
        f.wait = CompletableDeferred()
        f.handoff = CompletableDeferred()
        assertTrue(f.type())
        yield()
        val first = requireNotNull(f.disk)
        f.controller.continueTyping(day, f.typing, 8u, templateField("last", 3))
        f.wait!!.complete(Unit)
        withTimeout(3_000) { while (f.changes.isEmpty()) yield() }
        assertFalse(f.controller.continueTyping(day, f.typing, 8u, edit))
        f.handoff!!.cancel()
        val review = f.idle()
        assertTrue(review.durable && !review.handedOff)
        assertEquals(TemplateRecord(first, TemplateText("last", 3)), f.stored)
        val next = day.copy(session = SessionId("reopened"))
        val controller = JournalTemplateInputController(this, f, { it == next },
            { _, _ -> error("Inspection must not commit") }, {})
        controller.inspect(next)
        assertEquals(f.stored, controller.pending.value.getValue(next).record)
        controller.discard(next, review)
        yield()
        assertEquals(review.record, f.stored)
    }
}
