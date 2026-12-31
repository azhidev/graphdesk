package org.graphdesk.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.MobileDailyTemplateConfig
import org.graphdesk.ffi.MobileDailyTemplateNode
import org.graphdesk.ffi.MobileJournalTemplateDisposition as Mode
import org.graphdesk.ffi.MobileJournalTemplatePreview
import org.graphdesk.ffi.MobileTemplateFirstInput
import org.graphdesk.ffi.MobileTemplateTarget
import org.graphdesk.ffi.StoredJournalDraft
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class JournalTemplateCaptureTest {
    private val date = LocalDate.parse("2026-03-15")
    private val graph = GraphId(UUID.randomUUID().toString())
    private val page = WorkspacePage(UUID.randomUUID().toString(), date.toString(), date.toString())
    private val eligible = MobileJournalTemplatePreview(date.toString(), Mode.ELIGIBLE_PREVIEW,
        MobileDailyTemplateConfig(7L, true, null, listOf(MobileDailyTemplateNode(1u, null, "Heading", null, null))),
        false, page)

    private inner class Fixture(val scope: CoroutineScope) : JournalRepository, CaptureStorage {
        var session = SessionId("first")
        var saved: StoredJournalDraft? = null
        var disk: CaptureAttempt? = null
        var preview: MobileJournalTemplatePreview? = eligible
        var reads = 0
        var failLoad = false
        var failPersist = false
        var failCommit = false
        var failCleanup = false
        var failRemove = false
        var allowAdoption = true
        var editFree = true
        var stale = false
        var expireDuringCommit = false
        var wrongFocus = false
        val commits = mutableListOf<MobileTemplateFirstInput>()
        val appended = mutableListOf<String>()
        val adopted = mutableListOf<String>()
        lateinit var controller: JournalController

        suspend fun open(id: String = "first") {
            session = SessionId(id)
            controller = JournalController(this, scope, CaptureIntegration(this,
                { it.session == session && it.graph == graph.value && !stale },
                { editFree }, { reads++; preview },
                { _, input ->
                    val original = checkNotNull(disk)
                    assertEquals(original.input(), input)
                    commits.add(input)
                    if (expireDuringCommit) stale = true
                    val block = WorkspaceBlock("real", null, original.content, 0L, emptyList(),
                        if (original.todo) "todo" else null, null, null)
                    if (failCommit) GraphResult.Failed(GraphProblem.Conflict)
                    else GraphResult.Ok(JournalStructureResult(WorkspaceOutline(page, listOf(block), true, false),
                        if (wrongFocus) "missing" else block.id))
                },
                { _, attempt, result ->
                    assertEquals(disk, attempt)
                    if (allowAdoption) adopted.add(result.focusId)
                    allowAdoption
                },
            ))
            controller.enter(session, graph)
            yield()
        }

        suspend fun add() {
            controller.add(session)
            controller.add(session)
            yield()
        }

        override suspend fun load(graph: String): List<CaptureAttempt> {
            check(!failLoad)
            return listOfNotNull(disk)
        }

        override suspend fun persist(day: TemplateDay, attempt: CaptureAttempt) {
            check(!failPersist)
            assertEquals(saved, attempt.draft())
            assertNull(disk)
            disk = attempt
        }

        override suspend fun remove(day: TemplateDay, attempt: CaptureAttempt) {
            assertEquals(disk, attempt)
            assertNull(saved)
            check(!failRemove)
            disk = null
        }

        override suspend fun listJournalDrafts(session: SessionId) = GraphResult.Ok(listOfNotNull(saved))
        override suspend fun captureJournalDraft(session: SessionId, id: String, date: String, text: String, todo: Boolean) =
            GraphResult.Ok(StoredJournalDraft(id, date, text, 4L, false, todo).also { saved = it })

        override suspend fun discardJournalDraft(session: SessionId, id: String, version: Long): GraphResult<Unit> {
            assertEquals(saved?.id, id)
            assertEquals(saved?.version, version)
            if (failCleanup) return GraphResult.Failed(GraphProblem.Storage)
            saved = null
            return GraphResult.Ok(Unit)
        }

        override suspend fun appendJournalBlock(session: SessionId, date: String, id: String, text: String, todo: Boolean): GraphResult<Unit> {
            assertEquals(saved, StoredJournalDraft(id, date, text, 4L, false, todo))
            appended.add(id)
            return GraphResult.Ok(Unit)
        }
    }

    @Test fun onlyExplicitFinalAddPersistsBeforeCommitAndAdoptsRealBlock() = runBlocking {
        for (todo in listOf(false, true)) with(Fixture(this)) {
            open()
            assertTrue(controller.prepareCapture(session, date, todo))
            add()
            controller.edit(session, date, TextFieldValue(" "), todo)
            yield()
            add()
            controller.edit(session, date, TextFieldValue("سلام", composition = TextRange(0, 4)), todo)
            add()
            assertNull(disk)
            assertEquals(0, reads)
            controller.finishCapture(session)
            yield()
            assertTrue(commits.isEmpty())
            val id = saved!!.id
            add()
            assertEquals(1, reads)
            assertEquals(MobileTemplateFirstInput(id, date.toString(), page.id, 7L,
                MobileTemplateTarget.Capture(todo), "سلام"), commits.single())
            assertEquals("real", adopted.single())
            assertEquals("real", controller.state.value?.lastAddedBlockId)
            assertEquals(id, controller.state.value?.lastAddedId)
            assertNull(saved)
            assertNull(disk)
            assertTrue(appended.isEmpty())
        }
    }

    @Test fun restartAfterCommitAdoptionOrCleanupFailureReplaysOnlyOriginal() = runBlocking {
        for (failure in 0..4) with(Fixture(this)) {
            open()
            controller.edit(session, date, TextFieldValue("original"), true)
            yield()
            failCommit = failure == 0
            allowAdoption = failure != 1
            failCleanup = failure == 2
            failRemove = failure == 3
            wrongFocus = failure == 4
            add()
            val original = checkNotNull(disk)
            if (!failRemove) assertEquals(original.draft(), saved)
            assertNull(controller.state.value?.lastAddedId)
            preview = if (failRemove) eligible.copy(disposition = Mode.EXISTING_CONTENT, hasBlocks = true) else null
            failCommit = false
            failRemove = false
            failCleanup = false
            allowAdoption = true
            wrongFocus = false
            open("reopened")
            assertEquals(1, commits.size)
            controller.resume(session, original.request)
            assertTrue(controller.state.value!!.draft!!.sealedForRetry)
            assertFalse(controller.prepareCapture(session, date.plusDays(1)))
            controller.edit(session, date, TextFieldValue("replacement"))
            add()
            assertEquals(1, reads)
            assertEquals(List(2) { original.input() }, commits)
            assertTrue(appended.isEmpty())
            assertNull(disk)
            assertNull(saved)
        }
    }

    @Test fun lateSuccessCannotCleanOrAdoptForExpiredSession() = runBlocking {
        with(Fixture(this)) {
            open()
            controller.edit(session, date, TextFieldValue("keep me"))
            yield()
            expireDuringCommit = true
            add()
            assertTrue(adopted.isEmpty())
            assertEquals(checkNotNull(disk).draft(), saved)
            stale = false
            expireDuringCommit = false
            open("replacement")
            controller.resume(session, checkNotNull(saved).id)
            controller.add(SessionId("first"))
            yield()
            assertEquals(1, commits.size)
            controller.discard(session)
            yield()
            assertNull(saved)
            assertNull(disk)
            assertTrue(appended.isEmpty())
        }
    }

    @Test fun legacyDraftRequiresPositiveClassification() = runBlocking {
        for (mode in listOf(Mode.DISABLED, Mode.EXCLUDED, Mode.MANUAL_PREVIEW_ONLY, Mode.EXISTING_CONTENT,
            Mode.TITLE_CONFLICT, null)) with(Fixture(this)) {
            preview = mode?.let { eligible.copy(disposition = it, hasBlocks = it == Mode.EXISTING_CONTENT,
                config = eligible.config.copy(enabled = it != Mode.DISABLED)) }
            saved = StoredJournalDraft("legacy", date.toString(), "old", 4L, false, false)
            open()
            controller.resume(session, "legacy")
            add()
            if (mode == Mode.TITLE_CONFLICT || mode == null) {
                assertTrue(appended.isEmpty())
                assertNotNull(saved)
            } else assertEquals(listOf("legacy"), appended)
            assertTrue(commits.isEmpty())
            assertNull(disk)
        }
    }

    @Test fun unreadablePendingEditFailedPersistenceAndStaleScopesFailClosed() = runBlocking {
        for (failure in 0..5) with(Fixture(this)) {
            open()
            controller.edit(session, date, TextFieldValue("keep"))
            yield()
            failLoad = failure == 0
            editFree = failure != 1
            failPersist = failure == 2
            stale = failure == 3
            if (failure == 4) preview = eligible.copy(date = "2026-03-16")
            if (failure == 5) preview = eligible.copy(hasBlocks = true)
            add()
            assertTrue(commits.isEmpty() && appended.isEmpty())
            assertEquals("keep", saved?.content)
            if (failLoad) {
                open("second")
                assertFalse(controller.state.value!!.ready)
            }
        }
    }
}
