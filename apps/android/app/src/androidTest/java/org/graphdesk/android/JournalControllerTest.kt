package org.graphdesk.android

import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.graphdesk.ffi.StoredJournalDraft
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

    @Test
    fun captureCoalescesEditsAndAddWaitsForTheLatestVersion() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val controller = JournalController(repo, this)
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
            assertEquals(listOf(Triple(ready.draft?.id, date.toString(), "آخرین متن")), repo.added)
            assertNull(repo.pending)
            assertFalse(controller.blocksGraphChange(graph))
        }
    }

    @Test
    fun quickCaptureParksAnOlderDraftAndOnlyAcknowledgesTheSubmittedId() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val controller = JournalController(repo, this)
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
            assertEquals(List(2) { Triple(id, today.toString(), "امروز") }, repo.added)
        }
    }

    @Test
    fun restoredTextKeepsItsOriginalDateAndRetriesTheSameBlock() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val stored = StoredJournalDraft("saved-id", date.toString(), "پیش‌نویس", 4, false)
            repo.pending = stored
            repo.rejectNextAdd = true
            val controller = JournalController(repo, this)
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
            assertEquals(List(2) { Triple(stored.id, stored.date, stored.content) }, repo.added)
        }
    }

    private class FakeRepository : JournalRepository {
        var pending: StoredJournalDraft? = null
        var pauseFirstCapture: CompletableDeferred<Unit>? = null
        val captureStarted = CompletableDeferred<Unit>()
        var captureCount = 0
        var rejectNextAdd = false
        val added = mutableListOf<Triple<String, String, String>>()

        override suspend fun listJournalDrafts(session: SessionId) = GraphResult.Ok(listOfNotNull(pending))

        override suspend fun captureJournalDraft(session: SessionId, id: String, date: String, text: String): GraphResult<StoredJournalDraft> {
            captureCount++
            if (captureCount == 1) {
                captureStarted.complete(Unit)
                pauseFirstCapture?.await()
            }
            return GraphResult.Ok(StoredJournalDraft(id, date, text, captureCount.toLong(), false).also { pending = it })
        }

        override suspend fun discardJournalDraft(session: SessionId, id: String, version: Long): GraphResult<Unit> {
            assertEquals(version, pending?.version)
            pending = null
            return GraphResult.Ok(Unit)
        }

        override suspend fun appendJournalBlock(session: SessionId, date: String, id: String, text: String): GraphResult<Unit> {
            added += Triple(id, date, text)
            if (rejectNextAdd) {
                rejectNextAdd = false
                return GraphResult.Failed(GraphProblem.Storage)
            }
            return GraphResult.Ok(Unit)
        }
    }
}
