package org.graphdesk.android

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.graphdesk.ffi.GraphSession
import org.graphdesk.ffi.JournalBlockAction
import org.graphdesk.ffi.MobileDailyTemplateNode
import org.graphdesk.ffi.MobileJournalTemplateDisposition
import org.graphdesk.ffi.MobileTemplateFirstInput
import org.graphdesk.ffi.MobileTemplateTarget
import org.graphdesk.ffi.TimeTrackingChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import java.util.ArrayDeque
import java.util.UUID
import kotlin.coroutines.CoroutineContext

@RunWith(AndroidJUnit4::class)
class AndroidGraphTest {
    @Test
    fun templatePreviewAndAcceptedInputUseTheActiveSession() = runBlocking {
        withFixture { fixture ->
            val graph = AndroidGraph(fixture)
            try {
                val session = graph.createGraph(null, "Template").valueOrFail().activeOrFail().sessionId
                val day = "2026-12-31"
                val off = graph.journalTemplatePreview(session, day).valueOrFail()
                assertEquals(MobileJournalTemplateDisposition.DISABLED, off.disposition)
                val nodes = listOf(MobileDailyTemplateNode(7u, null, "Seed", "todo", null))
                graph.saveDailyTemplate(session, off.config.revision, true, day, nodes).valueOrFail()
                val preview = graph.journalTemplatePreview(session, day).valueOrFail()
                assertEquals(MobileJournalTemplateDisposition.ELIGIBLE_PREVIEW, preview.disposition)
                assertEquals(nodes, preview.config.nodes)
                assertNull(preview.page)
                assertNull(graph.workspaceJournal(session, day).valueOrFail())
                val request = MobileTemplateFirstInput(
                    UUID.randomUUID().toString(), day, preview.page?.id, preview.config.revision,
                    MobileTemplateTarget.Edit(7u), "Accepted",
                )
                val result = graph.acceptTemplateInput(session, request).valueOrFail()
                val block = result.outline.blocks.single()
                assertEquals(result.focusId, block.id)
                assertEquals("Accepted", block.content)
                assertEquals("todo", block.taskStatus)
                assertEquals(result, graph.acceptTemplateInput(session, request).valueOrFail())
                graph.createGraph(session, "Other").valueOrFail()
                val stale = GraphResult.Failed(GraphProblem.StaleSession)
                assertEquals(stale, graph.journalTemplatePreview(session, day))
                assertEquals(stale, graph.acceptTemplateInput(session, request))
            } finally {
                graph.close()
            }
        }
    }

    @Test
    fun journalFeedReadsExistingDaysAndKeepsGraphAndBlockIdentity() = runBlocking {
        withFixture { fixture ->
            val graph = AndroidGraph(fixture)
            try {
                val a = graph.createGraph(null, "Journal A").valueOrFail().activeOrFail()
                val day = "2026-12-01"
                val anchor = "2026-12-09"
                val id = UUID.randomUUID().toString()
                graph.appendJournalBlock(a.sessionId, day, id, "یک یادداشت").valueOrFail()
                val pages = graph.workspacePages(a.sessionId).valueOrFail()
                assertNull(graph.workspaceJournal(a.sessionId, anchor).valueOrFail())
                val batch = graph.workspaceJournalHistory(a.sessionId, anchor).valueOrFail()
                assertFalse(batch.hasMore)
                val outline = batch.outlines.single()
                assertEquals(day, outline.page.journalDate)
                assertTrue(outline.blocks.any { it.id == id })
                assertEquals(pages, graph.workspacePages(a.sessionId).valueOrFail())
                val b = graph.createGraph(a.sessionId, "Journal B").valueOrFail().activeOrFail()
                assertTrue(graph.workspaceJournalHistory(b.sessionId, anchor).valueOrFail().outlines.isEmpty())
                assertEquals(GraphResult.Failed(GraphProblem.StaleSession), graph.workspaceJournalHistory(a.sessionId, anchor))
                val reopened = graph.openGraph(b.sessionId, a.note.graphId).valueOrFail().activeOrFail()
                assertEquals(outline, graph.workspaceJournal(reopened.sessionId, day).valueOrFail())
            } finally {
                graph.close()
            }
        }
    }

    @Test
    fun todoJournalBlockIsAppendedOnceWithTaskStatusAndRetriesIdempotently() = runBlocking {
        withFixture { fixture ->
            val graph = AndroidGraph(fixture)
            try {
                val a = graph.createGraph(null, "Todo journal").valueOrFail().activeOrFail()
                val day = "2026-12-02"
                val id = UUID.randomUUID().toString()
                graph.appendJournalBlock(a.sessionId, day, id, "کار امروز", todo = true).valueOrFail()
                val block = graph.workspaceJournal(a.sessionId, day).valueOrFail()!!.blocks.single()
                assertEquals(id, block.id)
                assertEquals("کار امروز", block.content)
                assertEquals("todo", block.taskStatus)

                // Replaying the same capture request leaves one block with the same Todo state.
                graph.appendJournalBlock(a.sessionId, day, id, "کار امروز", todo = true).valueOrFail()
                assertEquals(listOf(block), graph.workspaceJournal(a.sessionId, day).valueOrFail()!!.blocks)

                val plainId = UUID.randomUUID().toString()
                graph.appendJournalBlock(a.sessionId, day, plainId, "یادداشت").valueOrFail()
                val plain = graph.workspaceJournal(a.sessionId, day).valueOrFail()!!.blocks.single { it.id == plainId }
                assertNull(plain.taskStatus)
            } finally {
                graph.close()
            }
        }
    }

    @Test
    fun deferredFirstJournalBlockCreatesTheDayOnlyForNonblankContentAndReplays() = runBlocking {
        withFixture { fixture ->
            val graph = AndroidGraph(fixture)
            try {
                val active = graph.createGraph(null, "Deferred journal").valueOrFail().activeOrFail()
                val day = "2026-12-05"
                val id = UUID.randomUUID().toString()
                assertNull(graph.workspaceJournal(active.sessionId, day).valueOrFail())
                assertEquals(
                    GraphResult.Failed(GraphProblem.Invalid),
                    graph.createJournalBlock(active.sessionId, day, id, "  \n"),
                )
                assertNull(graph.workspaceJournal(active.sessionId, day).valueOrFail())

                val created = graph.createJournalBlock(active.sessionId, day, id, "اولین بلاک").valueOrFail()
                val outline = graph.workspaceJournal(active.sessionId, day).valueOrFail()!!
                assertEquals(outline.page.id, created.pageId)
                assertEquals(BlockSnapshot(id, "اولین بلاک", 0), created.block)
                assertEquals(
                    listOf(created.block),
                    outline.blocks.map { BlockSnapshot(it.id, it.content, it.revision) },
                )
                assertEquals(created, graph.createJournalBlock(active.sessionId, day, id, "اولین بلاک").valueOrFail())
                assertEquals(outline.blocks, graph.workspaceJournal(active.sessionId, day).valueOrFail()!!.blocks)

                val existingDay = "2026-12-06"
                val page = graph.ensureWorkspaceJournal(active.sessionId, existingDay).valueOrFail()
                assertTrue(graph.workspaceJournal(active.sessionId, existingDay).valueOrFail()!!.blocks.isEmpty())
                val existingId = UUID.randomUUID().toString()
                val existing = graph.createJournalBlock(active.sessionId, existingDay, existingId, "بلاک دوم").valueOrFail()
                assertEquals(page.id, existing.pageId)
                assertEquals(
                    listOf(existing.block),
                    graph.workspaceJournal(active.sessionId, existingDay).valueOrFail()!!.blocks
                        .map { BlockSnapshot(it.id, it.content, it.revision) },
                )
            } finally {
                graph.close()
            }
        }
    }

    @Test
    fun journalSplitUsesUtf16OffsetsAndInsertBeforePreservesOriginalBlock() = runBlocking {
        withFixture { fixture ->
            val graph = AndroidGraph(fixture)
            try {
                val active = graph.createGraph(null, "Split and insert before").valueOrFail().activeOrFail()
                val session = active.sessionId
                val day = "2026-12-07"
                val id = UUID.randomUUID().toString()
                val text = "سلام😀دنیا"
                graph.appendJournalBlock(session, day, id, text).valueOrFail()
                val before = graph.workspaceJournal(session, day).valueOrFail()!!

                for ((start, end) in listOf(-1 to 0, 5 to 4, 5 to 5, 0 to 999)) {
                    assertEquals(
                        GraphResult.Failed(GraphProblem.Invalid),
                        graph.splitJournalBlock(session, day, id, start, end),
                    )
                    assertEquals(before, graph.workspaceJournal(session, day).valueOrFail())
                }

                val split = graph.splitJournalBlock(session, day, id, 6, 6).valueOrFail()
                val suffixId = split.focusId
                assertNotEquals(id, suffixId)
                val roots = split.outline.blocks.filter { it.parentId == null }.map { it.id }
                assertEquals(listOf(id, suffixId), roots)
                assertEquals("سلام😀", split.outline.blocks.single { it.id == id }.content)
                assertEquals("دنیا", split.outline.blocks.single { it.id == suffixId }.content)

                val inserted = graph.changeJournalStructure(session, day, id, JournalBlockAction.INSERT_BEFORE).valueOrFail()
                assertNotEquals(id, inserted.focusId)
                val afterRoots = inserted.outline.blocks.filter { it.parentId == null }
                assertEquals(listOf(inserted.focusId, id, suffixId), afterRoots.map { it.id })
                assertEquals("", afterRoots.first().content)
                assertEquals("سلام😀", afterRoots[1].content)
                assertEquals("دنیا", afterRoots[2].content)

                val rtlDay = "2026-12-08"
                val rtlId = UUID.randomUUID().toString()
                val rtl = "یادداشت امروز"
                graph.appendJournalBlock(session, rtlDay, rtlId, rtl).valueOrFail()
                val rtlSplit = graph.splitJournalBlock(session, rtlDay, rtlId, 8, 8).valueOrFail()
                assertEquals("یادداشت ", rtlSplit.outline.blocks.single { it.id == rtlId }.content)
                assertEquals("امروز", rtlSplit.outline.blocks.single { it.id == rtlSplit.focusId }.content)
            } finally {
                graph.close()
            }
        }
    }

    @Test
    fun journalTodoRecoveryPersistsIntentAndResumesEachInterruptedWindowExactlyOnce() = runBlocking {
        withFixture { fixture ->
            val graph = AndroidGraph(fixture)
            val reopened = AndroidGraph(fixture)
            val restarted = AndroidGraph(fixture)
            try {
                val a = graph.createGraph(null, "Todo recovery").valueOrFail().activeOrFail()
                val graphId = a.note.graphId
                // 1. Interruption after capture intent but before append.
                val beforeId = UUID.randomUUID().toString()
                val beforeDay = "2026-12-02"
                val before = graph.captureJournalDraft(a.sessionId, beforeId, beforeDay, "قبل از افزودن 🌱", true).valueOrFail()
                assertTrue(before.todo)
                assertFalse(before.conflict)
                graph.close()

                val afterCapture = reopened.openGraph(null, graphId).valueOrFail().activeOrFail()
                assertEquals(listOf(before), reopened.listJournalDrafts(afterCapture.sessionId).valueOrFail())
                assertNull(reopened.workspaceJournal(afterCapture.sessionId, beforeDay).valueOrFail())
                reopened.appendJournalBlock(afterCapture.sessionId, beforeDay, beforeId, "قبل از افزودن 🌱", todo = true).valueOrFail()
                assertTrue(reopened.listJournalDrafts(afterCapture.sessionId).valueOrFail().isEmpty())
                val beforeBlock = reopened.workspaceJournal(afterCapture.sessionId, beforeDay).valueOrFail()!!.blocks.single()
                assertEquals(beforeId, beforeBlock.id)
                assertEquals("todo", beforeBlock.taskStatus)

                // 2. Interruption after an append and before Todo is confirmed (legacy two-step partial state).
                val partialId = UUID.randomUUID().toString()
                val partialDay = "2026-12-03"
                val partial = reopened.captureJournalDraft(afterCapture.sessionId, partialId, partialDay, "نیمه‌کاره", true).valueOrFail()
                reopened.appendJournalBlock(afterCapture.sessionId, partialDay, partialId, "نیمه‌کاره", todo = false).valueOrFail()
                assertEquals(
                    listOf(partial),
                    reopened.listJournalDrafts(afterCapture.sessionId).valueOrFail()
                        .also { assertFalse(it.single().conflict) },
                )
                reopened.appendJournalBlock(afterCapture.sessionId, partialDay, partialId, "نیمه‌کاره", todo = true).valueOrFail()
                reopened.appendJournalBlock(afterCapture.sessionId, partialDay, partialId, "نیمه‌کاره", todo = true).valueOrFail()
                val partialBlock = reopened.workspaceJournal(afterCapture.sessionId, partialDay).valueOrFail()!!.blocks.single()
                assertEquals(partialId, partialBlock.id)
                assertEquals("todo", partialBlock.taskStatus)
                assertTrue(reopened.listJournalDrafts(afterCapture.sessionId).valueOrFail().isEmpty())

                // 3. Interruption after Todo committed but before draft cleanup acknowledgement.
                val committedId = UUID.randomUUID().toString()
                val committedDay = "2026-12-04"
                reopened.captureJournalDraft(afterCapture.sessionId, committedId, committedDay, "ثبت‌شده", true).valueOrFail()
                reopened.appendJournalBlock(afterCapture.sessionId, committedDay, committedId, "ثبت‌شده", todo = true).valueOrFail()
                reopened.close()

                val afterCommit = restarted.openGraph(null, graphId).valueOrFail().activeOrFail()
                assertTrue(restarted.listJournalDrafts(afterCommit.sessionId).valueOrFail().isEmpty())
                restarted.appendJournalBlock(afterCommit.sessionId, committedDay, committedId, "ثبت‌شده", todo = true).valueOrFail()
                val committedBlocks = restarted.workspaceJournal(afterCommit.sessionId, committedDay).valueOrFail()!!.blocks
                assertEquals(1, committedBlocks.size)
                assertEquals(committedId, committedBlocks.single().id)
                assertEquals("todo", committedBlocks.single().taskStatus)
            } finally {
                restarted.close()
                reopened.close()
                graph.close()
            }
        }
    }

    @Test
    fun workspaceOpensTrackingAndGuardsNavigationWhileEditing() = runBlocking {
        withFixture { fixture ->
            val application = object : Application() {
                override fun getNoBackupFilesDir(): File = fixture.noBackupFilesDir
            }
            val store = ViewModelStore()
            val model = withContext(Dispatchers.Main) {
                ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(application))[NoteViewModel::class.java]
            }
            val cleanup = AndroidGraph(fixture)
            try {
                withTimeout(30_000) {
                    suspend fun awaitEditor(notSession: SessionId? = null) = model.state
                        .filterIsInstance<NoteScreenState.Available>()
                        .first { state ->
                            val editor = state.editor
                            editor != null && !state.changingGraph && editor.key.sessionId != notSession
                        }
                        .editor!!

                    suspend fun openTracking(editor: NoteEditor): TimeTrackingState {
                        val route = checkNotNull(withContext(Dispatchers.Main) {
                            model.openTimeTracking(editor.key)
                            model.timeTracking.state.value
                        }) { "Time tracking did not open for ${editor.key.sessionId}" }
                        check(route.key.session == editor.key.sessionId) {
                            "Time tracking opened for another session: ${route.key.session}"
                        }
                        val routeKey = route.key
                        val settled = model.timeTracking.state.filterNotNull().first {
                            it.key == routeKey && (it.snapshot != null || it.readProblem != null)
                        }
                        checkNotNull(settled.snapshot) { "Time tracking failed to load: ${settled.readProblem}" }
                        return settled
                    }

                    model.state.filterIsInstance<NoteScreenState.Available>().first()
                    withContext(Dispatchers.Main) { model.createGraph("First workspace graph") }
                    val firstEditor = awaitEditor()
                    val first = openTracking(firstEditor)
                    withContext(Dispatchers.Main) {
                        model.timeTracking.addActivity(first.key)
                        val draft = checkNotNull(model.timeTracking.state.value?.draft)
                        model.createGraph("Blocked by draft")
                        assertEquals(draft, model.timeTracking.state.value?.draft)
                        assertEquals(1, (model.state.value as NoteScreenState.Available).graphs.size)
                        model.timeTracking.cancelDraft(first.key, draft.id)
                        model.createGraph("Second workspace graph")
                    }
                    val secondEditor = awaitEditor(firstEditor.key.sessionId)
                    val second = openTracking(secondEditor)
                    withContext(Dispatchers.Main) {
                        model.closeTimeTracking(second.key, null)
                        assertNull(model.timeTracking.state.value)
                        val editor = checkNotNull((model.state.value as NoteScreenState.Available).editor)
                        model.edit(editor.key, TextFieldValue("Unsaved note"))
                        model.openTimeTracking(editor.key)
                        assertNull(model.timeTracking.state.value)
                        assertEquals("Unsaved note", (model.state.value as NoteScreenState.Available).editor?.draft?.text)
                    }
                }
            } finally {
                withContext(Dispatchers.Main) { store.clear() }
                try {
                    withTimeout(5_000) {
                        while (cleanup.state() == GraphResult.Failed(GraphProblem.InUse)) delay(10)
                    }
                } finally {
                    cleanup.close()
                }
            }
        }
    }

    @Test
    fun timeTrackingReplaysLostAcknowledgementAndReopensOnlyInItsGraph() = runBlocking {
        withFixture { fixture ->
            val io = StepDispatcher(fallback = Dispatchers.IO)
            val graph = AndroidGraph(fixture, io)
            val reopened = AndroidGraph(fixture)
            try {
                val a = graph.createGraph(null, "Time tracking A").valueOrFail().activeOrFail()
                suspend fun write(change: TimeTrackingChange) = graph.writeTimeTracking(
                    a.sessionId, TimeTrackingRequest(UUID.randomUUID().toString(), change),
                )
                val activity = write(TimeTrackingChange.AddActivity("Writing 🌱")).valueOrFail().activities.single()
                assertEquals("Writing 🌱", activity.name)
                val start = TimeTrackingRequest(UUID.randomUUID().toString(), TimeTrackingChange.Start(activity.id))
                dropAcknowledgement(io) { graph.writeTimeTracking(a.sessionId, start) }
                val observed = graph.readTimeTracking(a.sessionId, 0u).valueOrFail()
                val running = observed.running.single()
                assertEquals(observed, graph.writeTimeTracking(a.sessionId, start).valueOrFail())
                assertEquals(
                    GraphResult.Failed(GraphProblem.TimeAlreadyRunning),
                    write(TimeTrackingChange.AddInterval(activity.id, 1234L, null)),
                )
                assertEquals(
                    GraphResult.Failed(GraphProblem.TimeOrder),
                    write(TimeTrackingChange.AddInterval(activity.id, 2345L, 1234L)),
                )
                val corrected = write(TimeTrackingChange.EditInterval(running.id, running.revision, 1234L, 2345L)).valueOrFail()
                assertTrue(corrected.running.isEmpty())
                assertEquals(1234L, corrected.history.single().startMs)
                assertEquals(2345L, corrected.history.single().endMs ?: error("End was not saved"))
                assertEquals(corrected, graph.writeTimeTracking(a.sessionId, start).valueOrFail())
                assertEquals(a.note, graph.read(a.sessionId).valueOrFail())

                val b = graph.createGraph(a.sessionId, "Time tracking B").valueOrFail().activeOrFail()
                assertTrue(graph.readTimeTracking(b.sessionId, 0u).valueOrFail().activities.isEmpty())
                assertEquals(GraphResult.Failed(GraphProblem.StaleSession), graph.readTimeTracking(a.sessionId, 0u))
                graph.close()

                val aAgain = reopened.openGraph(null, a.note.graphId).valueOrFail().activeOrFail()
                assertNotEquals(a.sessionId, aAgain.sessionId)
                assertEquals(corrected, reopened.readTimeTracking(aAgain.sessionId, 0u).valueOrFail())
            } finally {
                reopened.close()
                graph.close()
            }
        }
    }

    @Test
    fun draftCaptureSurvivesReopenWithoutChangingTheSavedNote() = runBlocking {
        withFixture { fixture ->
            val graph = AndroidGraph(fixture)
            val reopened = AndroidGraph(fixture)
            try {
                val a = graph.createGraph(null, "Draft graph").valueOrFail().activeOrFail()
                val text = "Draft / پیش‌نویس 🌱"
                val draft = graph.captureDraft(a.sessionId, a.note.block, text).valueOrFail()
                val b = graph.createGraph(a.sessionId, "Other graph").valueOrFail().activeOrFail()
                assertTrue(graph.listDrafts(b.sessionId).valueOrFail().isEmpty())
                assertEquals(GraphResult.Failed(GraphProblem.StaleSession), graph.listDrafts(a.sessionId))
                graph.close()

                val active = reopened.openGraph(null, a.note.graphId).valueOrFail().activeOrFail()
                assertEquals(a.note, active.note)
                assertEquals(listOf(draft), reopened.listDrafts(active.sessionId).valueOrFail())
                val saved = reopened.save(active.sessionId, active.note.block, draft.content).valueOrFail()
                assertEquals(text, saved.content)
                reopened.discardDraft(active.sessionId, draft).valueOrFail()
                assertTrue(reopened.listDrafts(active.sessionId).valueOrFail().isEmpty())
            } finally {
                graph.close()
                reopened.close()
            }
        }
    }

    @Test
    fun switchesABAPreservesIdentitiesAndReopensTheLastGraph() = runBlocking {
        withFixture { fixture ->
            val graph = AndroidGraph(fixture)
            val other = AndroidGraph(fixture)
            try {
                val initial = graph.state().valueOrFail()
                assertTrue(initial.graphs.isEmpty())
                assertNull(initial.lastGraphId)
                assertNull(initial.active)
                assertEquals(GraphResult.Failed(GraphProblem.InUse), other.state())

                val a = graph.createGraph(null, "Graph A").valueOrFail().activeOrFail()
                val text = "English — فارسی می\u200Cنویسم ۱۲۳ 🌱\nسطر دوم (GraphDesk 42)"
                val saved = graph.save(a.sessionId, a.note.block, text).valueOrFail()
                assertEquals(a.note.block.id, saved.id)
                assertEquals(a.note.block.revision + 1, saved.revision)
                assertTrue("Acknowledged text differs", text == saved.content)

                val bState = graph.createGraph(a.sessionId, "Graph B").valueOrFail()
                val b = bState.activeOrFail()
                assertNotEquals(a.note.graphId, b.note.graphId)
                assertEquals("", b.note.block.content)
                val bSaved = graph.save(b.sessionId, b.note.block, "Independent B").valueOrFail()
                val beforeFailure = graph.state().valueOrFail()
                val failed = graph.openGraph(b.sessionId, GraphId(UUID.randomUUID().toString()))
                assertTrue("Unknown candidate must not open", failed is GraphResult.Failed)
                assertEquals(beforeFailure, graph.state().valueOrFail())
                assertEquals(bSaved, graph.read(b.sessionId).valueOrFail().block)

                val returned = graph.openGraph(b.sessionId, a.note.graphId).valueOrFail().activeOrFail()
                assertNotEquals(a.sessionId, returned.sessionId)
                assertEquals(a.note.copy(block = saved), returned.note)
                val stale = GraphResult.Failed(GraphProblem.StaleSession)
                assertEquals(stale, graph.read(a.sessionId))
                assertEquals(stale, graph.save(a.sessionId, saved, "Stale editor"))
                assertEquals(stale, graph.closeGraph(a.sessionId))
                assertEquals(stale, graph.openGraph(a.sessionId, b.note.graphId))

                val closed = graph.closeGraph(returned.sessionId).valueOrFail()
                assertNull(closed.active)
                assertEquals(a.note.graphId, closed.lastGraphId)
                graph.close()

                val catalog = other.state().valueOrFail()
                assertEquals(setOf("Graph A", "Graph B"), catalog.graphs.map { it.displayName }.toSet())
                assertEquals(closed.lastGraphId, catalog.lastGraphId)
                assertNull(catalog.active)
                val reopened = other.openGraph(null, checkNotNull(catalog.lastGraphId)).valueOrFail().activeOrFail()
                assertEquals(returned.note, reopened.note)
                assertNotEquals(returned.sessionId, reopened.sessionId)
                assertEquals(
                    GraphResult.Failed(GraphProblem.Conflict),
                    other.save(reopened.sessionId, a.note.block, "Stale revision"),
                )
                assertEquals(saved, other.read(reopened.sessionId).valueOrFail().block)
            } finally {
                other.close()
                graph.close()
            }
        }
    }

    @Test
    fun adoptsTheVerifiedN1NoteWithoutChangingIdentityOrText() = runBlocking {
        withFixture { fixture ->
            val directory = fixture.noBackupFilesDir
            val session = GraphSession.open(directory.absolutePath)
            val original = try {
                val note = session.readNote()
                note.copy(block = session.saveNote(note.block, "N1 fixture 🌱\nیادداشت"))
            } finally {
                try {
                    session.closeSession()
                } finally {
                    session.destroy()
                }
            }
            val graph = AndroidGraph(fixture)
            try {
                val catalog = graph.state().valueOrFail()
                val entry = catalog.graphs.single()
                assertEquals("Android Foundation", entry.displayName)
                assertEquals(original.graphId.value, entry.id.value)
                assertEquals(entry.id, catalog.lastGraphId)
                assertNull(catalog.active)
                val note = graph.openGraph(null, entry.id).valueOrFail().activeOrFail().note
                assertEquals(original.graphId.value, note.graphId.value)
                assertEquals(original.pageId.value, note.pageId)
                assertEquals(original.pageTitle, note.pageTitle)
                assertEquals(original.block.id.value, note.block.id)
                assertEquals(original.block.revision, note.block.revision)
                assertTrue("Adoption changed N1 text", original.block.content == note.block.content)
            } finally {
                graph.close()
            }

            // A registered legacy graph can go missing while inactive. Startup must not
            // recreate it, and trying it later must not revoke the healthy editor's lease.
            val legacyFile = directory.toPath().resolve("graphdesk-foundation.sqlite3")
            Files.move(legacyFile, legacyFile.resolveSibling("legacy-unavailable.fixture"))
            val reopened = AndroidGraph(fixture)
            try {
                val catalog = reopened.state().valueOrFail()
                val remembered = checkNotNull(catalog.lastGraphId)
                assertEquals(remembered, catalog.graphs.single().id)
                assertEquals(GraphResult.Failed(GraphProblem.NotFound), reopened.openGraph(null, remembered))
                assertEquals(catalog, reopened.state().valueOrFail())
                assertTrue("Missing legacy file was recreated", Files.notExists(legacyFile))

                val healthy = reopened.createGraph(null, "Healthy graph").valueOrFail()
                val active = healthy.activeOrFail()
                assertEquals(
                    GraphResult.Failed(GraphProblem.NotFound),
                    reopened.openGraph(active.sessionId, remembered),
                )
                assertEquals(healthy, reopened.state().valueOrFail())
                assertEquals(active.note, reopened.read(active.sessionId).valueOrFail())
            } finally {
                reopened.close()
            }
        }
    }

    @Test
    fun reconcilesCommittedActivationAndSaveAfterLostAcknowledgements() = runBlocking {
        withFixture { fixture ->
            val io = StepDispatcher(fallback = Dispatchers.IO)
            val graph = AndroidGraph(fixture, io)
            val reopened = AndroidGraph(fixture)
            try {
                val a = graph.createGraph(null, "Original").valueOrFail().activeOrFail()
                dropAcknowledgement(io) { graph.createGraph(a.sessionId, "Cancelled caller") }

                val afterSwitch = graph.state().valueOrFail()
                val active = afterSwitch.activeOrFail()
                assertNotEquals(a.sessionId, active.sessionId)
                assertEquals(active.note.graphId, afterSwitch.lastGraphId)
                assertEquals(GraphResult.Failed(GraphProblem.StaleSession), graph.read(a.sessionId))

                val base = active.note.block
                val intent = "Committed before cancellation"
                dropAcknowledgement(io) { graph.save(active.sessionId, base, intent) }
                val observed = graph.read(active.sessionId).valueOrFail().block
                assertEquals(base.copy(revision = base.revision + 1, content = intent), observed)
                assertEquals(
                    GraphResult.Failed(GraphProblem.Conflict),
                    graph.save(active.sessionId, base, "A newer draft is not the same intent"),
                )
                assertEquals(observed, graph.save(active.sessionId, base, intent).valueOrFail())

                val advanced = graph.save(active.sessionId, observed, "Intermediate text").valueOrFail()
                val repeated = graph.save(active.sessionId, advanced, intent).valueOrFail()
                assertEquals(GraphResult.Failed(GraphProblem.Conflict), graph.save(active.sessionId, base, intent))
                assertEquals(repeated, graph.read(active.sessionId).valueOrFail().block)

                graph.close()
                val restarted = reopened.state().valueOrFail()
                assertNull(restarted.active)
                assertEquals(active.note.graphId, restarted.lastGraphId)
                val reactivated = reopened.openGraph(null, active.note.graphId).valueOrFail().activeOrFail()
                assertEquals(active.note.copy(block = repeated), reactivated.note)
            } finally {
                reopened.close()
                graph.close()
            }
        }
    }

    private suspend fun dropAcknowledgement(io: StepDispatcher, operation: suspend () -> GraphResult<*>) =
        coroutineScope {
            val caller = StepDispatcher()
            val operationJob = launch(caller) {
                operation()
                throw AssertionError("Caller unexpectedly received the native acknowledgement")
            }
            // Run native work on this instrumentation thread, but hold delivery of its result.
            io.interceptNext()
            caller.step()
            io.step()
            operationJob.cancel()
            caller.step()
            operationJob.join()
            assertTrue(operationJob.isCancelled)
        }

    /** Both manually stepped dispatch points run on the instrumentation runner, never UI. */
    private class StepDispatcher(private val fallback: CoroutineDispatcher? = null) : CoroutineDispatcher() {
        private val queued = ArrayDeque<Runnable>()
        private var intercept = false

        fun interceptNext() { intercept = true }

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (fallback == null || intercept) {
                intercept = false
                queued.addLast(block)
            } else {
                fallback.dispatch(context, block)
            }
        }

        fun step() = checkNotNull(queued.pollFirst()) { "Expected a suspended continuation" }.run()
    }

    private suspend fun withFixture(test: suspend (Context) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        // Never open or clear the real app library.
        val directory = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "ffi-test-").toFile()
        val fixture = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = directory
        }
        try {
            test(fixture)
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun LibrarySnapshot.activeOrFail(): ActiveGraph = checkNotNull(active) { "Expected an active graph" }

    private fun <T> GraphResult<T>.valueOrFail(): T = when (this) {
        is GraphResult.Ok -> value
        is GraphResult.Failed -> throw AssertionError("Graph operation failed: $problem")
    }
}
