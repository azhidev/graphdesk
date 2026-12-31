package org.graphdesk.android

import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.graphdesk.ffi.StoredJournalDraft
import org.graphdesk.ffi.MobileDailyTemplateConfig
import org.graphdesk.ffi.MobileJournalTemplateDisposition
import org.graphdesk.ffi.MobileJournalTemplatePreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class JournalControllerTest {
    private val session = SessionId("journal")
    private val graph = GraphId("graph")
    private val date = LocalDate.of(2026, 12, 2)
    private val ordinary = CaptureIntegration(
        object : CaptureStorage {
            override suspend fun load(graph: String) = emptyList<CaptureAttempt>()
            override suspend fun persist(day: TemplateDay, attempt: CaptureAttempt) = error("ordinary")
            override suspend fun remove(day: TemplateDay, attempt: CaptureAttempt) = error("ordinary")
        },
        { true }, { true },
        { MobileJournalTemplatePreview(it.date, MobileJournalTemplateDisposition.DISABLED,
            MobileDailyTemplateConfig(0L, false, null, emptyList()), false, null) },
        { _, _ -> error("ordinary") }, { _, _, _ -> error("ordinary") },
    )

    @Test
    fun captureCoalescesEditsAndAddWaitsForTheLatestVersion() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val controller = JournalController(repo, this, ordinary)
            val states = controller.state.filterNotNull()
            controller.enter(session, graph)
            states.first { it.ready }

            val first = CompletableDeferred<Unit>()
            repo.pauseFirstCapture = first
            controller.edit(session, date, TextFieldValue("earlier"))
            repo.captureStarted.await()
            controller.edit(session, date, TextFieldValue("آخرین متن"))
            controller.add(session)
            assertTrue(repo.added.isEmpty())
            assertTrue(controller.blocksGraphChange(graph))
            first.complete(Unit)
            val ready = states.first { it.work == null && it.draft?.canAdd == true }

            assertEquals("آخرین متن", ready.draft?.saved?.content)
            assertEquals(2, repo.captureCount)
            controller.add(session)
            states.first { it.revision == 1L }
            assertEquals(listOf(Added(ready.draft?.id!!, date.toString(), "آخرین متن", false)), repo.added)
            assertNull(repo.pending)
            assertFalse(controller.blocksGraphChange(graph))
        }
    }

    @Test
    fun quickCaptureParksAnOlderDraftAndOnlyAcknowledgesTheSubmittedId() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val controller = JournalController(repo, this, ordinary)
            val states = controller.state.filterNotNull()
            controller.enter(session, graph)
            states.first { it.ready }
            controller.edit(session, date, TextFieldValue("yesterday"))
            val previous = states.first { it.draft?.canAdd == true }.draft!!
            val today = date.plusDays(1)
            assertFalse(controller.prepareCapture(SessionId("expired"), today))
            assertTrue(controller.prepareCapture(session, today))
            controller.edit(session, today, TextFieldValue("امروز", composition = androidx.compose.ui.text.TextRange(0, 5)))
            assertFalse(controller.prepareCapture(session, today.plusDays(1)))
            controller.finishCapture(session)
            val ready = states.first { it.draft?.canAdd == true }
            assertEquals(previous.id, ready.loadedDrafts.single().id)
            val id = ready.draft!!.id
            repo.rejectNextAdd = true
            controller.add(session)
            assertNull(states.first { it.draft?.problem != null }.lastAddedId)
            assertFalse(controller.prepareCapture(session, today.plusDays(1)))
            controller.add(session)
            states.first { it.lastAddedId == id }
            assertEquals(List(2) { Added(id, today.toString(), "امروز", false) }, repo.added)
        }
    }

    @Test
    fun restoredTextKeepsItsOriginalDateAndRetriesTheSameBlock() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val stored = StoredJournalDraft("saved-id", date.toString(), "پیش‌نویس", 4, false, false)
            repo.pending = stored
            repo.rejectNextAdd = true
            val controller = JournalController(repo, this, ordinary)
            val states = controller.state.filterNotNull()
            controller.enter(session, graph)
            val ready = states.first { it.ready }
            assertNull(ready.draft)
            assertEquals(listOf(stored), ready.loadedDrafts)

            controller.resume(session, stored.id)
            assertEquals(date, controller.state.value?.draft?.date)
            controller.add(session)
            val failure = states.first { it.work == null && it.draft?.problem != null }
            assertTrue(failure.draft?.sealedForRetry == true)
            controller.edit(session, date.plusDays(1), TextFieldValue("changed"))
            controller.add(session)
            states.first { it.revision == 1L }
            assertEquals(List(2) { Added(stored.id, stored.date, stored.content, false) }, repo.added)
        }
    }

    @Test
    fun restoredTodoDraftKeepsDateTextStableIdAndIntentAcrossRetry() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val stored = StoredJournalDraft("todo-id", date.toString(), "کار باقی‌مانده", 6, false, true)
            repo.pending = stored
            repo.rejectNextAdd = true
            val controller = JournalController(repo, this, ordinary)
            val states = controller.state.filterNotNull()
            controller.enter(session, graph)
            val ready = states.first { it.ready }
            assertEquals(listOf(stored), ready.loadedDrafts)
            assertTrue(ready.loadedDrafts.single().todo)

            controller.resume(session, stored.id)
            val resumed = checkNotNull(controller.state.value?.draft)
            assertEquals(stored.id, resumed.id)
            assertEquals(date, resumed.date)
            assertEquals(stored.content, resumed.value.text)
            assertTrue(resumed.todo)
            assertTrue(resumed.canAdd)
            controller.add(session)
            val failed = states.first { it.work == null && it.draft?.problem != null }
            assertNull(failed.lastAddedId)
            assertEquals(stored.id, failed.draft?.id)
            assertEquals(stored.date, failed.draft?.date?.toString())
            assertTrue(failed.draft?.todo == true)
            controller.add(session)
            val added = states.first { it.lastAddedId == stored.id }
            assertTrue(added.lastAddedTodo)
            assertNull(added.draft)
            assertEquals(List(2) { Added(stored.id, stored.date, stored.content, true) }, repo.added)
        }
    }

    @Test
    fun todoCaptureConvertsAnAcknowledgedDraftAndRetriesTheSameTodoBlock() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val controller = JournalController(repo, this, ordinary)
            val states = controller.state.filterNotNull()
            controller.enter(session, graph)
            states.first { it.ready }
            controller.edit(session, date, TextFieldValue("یادداشت"))
            val acknowledged = checkNotNull(states.first { it.draft?.canAdd == true }.draft)
            assertFalse(acknowledged.todo)
            assertTrue(controller.prepareCapture(session, date, todo = true))
            val converted = checkNotNull(states.first {
                it.work == null && it.draft?.todo == true && it.draft?.canAdd == true
            }.draft)
            assertEquals("یادداشت", converted.value.text)
            assertEquals(true, converted.saved?.todo)
            // Editing carries the existing draft's Todo intent rather than resetting it.
            controller.edit(session, date, TextFieldValue("کار امروز"), todo = false)
            val ready = checkNotNull(states.first {
                it.draft?.value?.text == "کار امروز" && it.draft?.canAdd == true
            }.draft)
            val id = ready.id
            assertTrue(ready.todo)
            repo.rejectNextAdd = true
            controller.add(session)
            val failed = checkNotNull(states.first { it.work == null && it.draft?.problem != null }.draft)
            assertTrue(failed.sealedForRetry)
            assertTrue(failed.todo)
            assertFalse(states.first { it.draft?.problem != null }.lastAddedTodo)
            controller.add(session)
            val added = states.first { it.lastAddedId == id }
            assertTrue(added.lastAddedTodo)
            assertEquals(List(2) { Added(id, date.toString(), "کار امروز", true) }, repo.added)
            assertNull(added.draft)
        }
    }

    @Test
    fun todoCaptureDoesNotRewriteAnUnresolvedDraftOrLoseAnotherDaysDraft() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val controller = JournalController(repo, this, ordinary)
            val states = controller.state.filterNotNull()
            controller.enter(session, graph)
            states.first { it.ready }
            // An in-composition draft keeps its content and regular intent.
            controller.edit(session, date, TextFieldValue("در حال نوشتن", composition = androidx.compose.ui.text.TextRange(0, 12)))
            assertFalse(controller.prepareCapture(session, date, todo = true))
            val composing = checkNotNull(controller.state.value?.draft)
            assertEquals("در حال نوشتن", composing.value.text)
            assertFalse(composing.todo)
            controller.finishCapture(session)
            states.first { it.draft?.canAdd == true }
            // Once acknowledged, the same-day draft can safely become a Todo.
            assertTrue(controller.prepareCapture(session, date, todo = true))
            states.first { it.work == null && it.draft?.todo == true && it.draft?.saved?.todo == true && it.draft?.canAdd == true }

            val tomorrow = date.plusDays(1)
            assertTrue(controller.prepareCapture(session, tomorrow, todo = true))
            val parked = states.first { it.draft == null }.loadedDrafts.single()
            assertEquals("در حال نوشتن", parked.content)
            assertTrue(parked.todo)
            controller.edit(session, tomorrow, TextFieldValue("فردا"), todo = true)
            val next = checkNotNull(states.first { it.draft?.canAdd == true }.draft)
            assertEquals(tomorrow, next.date)
            assertTrue(next.todo)
            assertEquals(parked, controller.state.value?.loadedDrafts?.single())
            controller.add(session)
            val added = states.first { it.lastAddedId == next.id }
            assertEquals(parked, added.loadedDrafts.single())
            assertEquals(listOf(Added(next.id, tomorrow.toString(), "فردا", true)), repo.added)
        }
    }

    @Test
    fun prepareCaptureRefusesToRepurposeAnUncertainDifferentDayTodoDraft() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val controller = JournalController(repo, this, ordinary)
            val states = controller.state.filterNotNull()
            controller.enter(session, graph)
            states.first { it.ready }
            controller.edit(session, date, TextFieldValue("نامطمئن"), todo = true)
            states.first { it.draft?.canAdd == true }
            repo.rejectNextAdd = true
            controller.add(session)
            states.first { it.work == null && it.draft?.problem != null }
            assertFalse(controller.prepareCapture(session, date.plusDays(1), todo = true))
            assertEquals(date, controller.state.value?.draft?.date)
            assertTrue(controller.state.value?.draft?.todo == true)
        }
    }

    private data class Added(val id: String, val date: String, val text: String, val todo: Boolean)

    private class FakeRepository : JournalRepository {
        var pending: StoredJournalDraft? = null
        var pauseFirstCapture: CompletableDeferred<Unit>? = null
        val captureStarted = CompletableDeferred<Unit>()
        var captureCount = 0
        var rejectNextAdd = false
        val added = mutableListOf<Added>()

        override suspend fun listJournalDrafts(session: SessionId) = GraphResult.Ok(listOfNotNull(pending))

        override suspend fun captureJournalDraft(
            session: SessionId, id: String, date: String, text: String, todo: Boolean,
        ): GraphResult<StoredJournalDraft> {
            captureCount++
            if (captureCount == 1) {
                captureStarted.complete(Unit)
                pauseFirstCapture?.await()
            }
            return GraphResult.Ok(
                StoredJournalDraft(id, date, text, captureCount.toLong(), false, todo).also { pending = it },
            )
        }

        override suspend fun discardJournalDraft(session: SessionId, id: String, version: Long): GraphResult<Unit> {
            assertEquals(version, pending?.version)
            pending = null
            return GraphResult.Ok(Unit)
        }

        override suspend fun appendJournalBlock(session: SessionId, date: String, id: String, text: String, todo: Boolean): GraphResult<Unit> {
            added += Added(id, date, text, todo)
            if (rejectNextAdd) {
                rejectNextAdd = false
                return GraphResult.Failed(GraphProblem.Storage)
            }
            return GraphResult.Ok(Unit)
        }
    }
}
