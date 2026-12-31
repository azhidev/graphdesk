package org.graphdesk.android

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.graphdesk.ffi.MobileDailyTemplateNode
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.UUID

class JournalTemplateCaptureAndroidTest {
    private fun fixture(test: suspend (Context) -> Unit) = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "capture-test-").toFile()
        try {
            test(object : ContextWrapper(app) {
                override fun getNoBackupFilesDir() = directory
            })
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun <T> GraphResult<T>.requireValue(): T = when (this) {
        is GraphResult.Ok -> value
        is GraphResult.Failed -> error(problem.toString())
    }

    @Test fun exactStorageSurvivesReopenAndProtectsBothPaths() = fixture { context ->
        val directory = context.noBackupFilesDir
        val day = TemplateDay(SessionId("old"), UUID.randomUUID().toString(), "2026-03-15")
        val item = CaptureAttempt(UUID.randomUUID().toString(), day.date, UUID.randomUUID().toString(),
            7, true, "سلام 🌱", 3)
        val edit = TemplateIntent(UUID.randomUUID().toString(), day.date, item.page, 7, 1u, "Edit", 4)
        val edits = JournalTemplatePendingStore(directory)
        val captures = JournalTemplateCaptureStore(directory)
        edits.persist(day, edit)
        assertTrue(runCatching { captures.persist(day, item) }.isFailure)
        assertEquals(edit, edits.load(day))
        edits.remove(day, edit)
        captures.persist(day, item)
        val reopened = JournalTemplateCaptureStore(directory)
        val next = day.copy(session = SessionId("new"))
        reopened.persist(next, item)
        assertTrue(runCatching { edits.persist(next, edit) }.isFailure)
        assertTrue(runCatching { reopened.persist(next, item.copy(todo = false)) }.isFailure)
        assertTrue(runCatching { reopened.remove(next, item.copy(version = 4)) }.isFailure)
        assertEquals(listOf(item), reopened.load(day.graph))
        assertTrue(reopened.load(UUID.randomUUID().toString()).isEmpty())
        reopened.remove(next, item)
        assertTrue(reopened.load(day.graph).isEmpty())
        reopened.persist(next, item)
        val file = File(directory, "journal-captures-${day.graph}.json")
        file.writeText("{}")
        assertTrue(runCatching { reopened.load(day.graph) }.isFailure)
        assertTrue(runCatching { reopened.persist(next, item) }.isFailure)
        assertEquals("{}", file.readText())
    }

    @Test fun captureReceiptResolvesRealBlockAfterConfigChangeAndGraphReopen() = fixture { context ->
        val graph = AndroidGraph(context)
        val reopened = AndroidGraph(context)
        try {
            val active = graph.createGraph(null, "Capture").requireValue().active!!
            val session = active.sessionId
            val id = active.note.graphId
            val store = JournalTemplateCaptureStore(context.noBackupFilesDir)
            val date = "2026-03-15"
            val off = graph.journalTemplatePreview(session, date).requireValue()
            val nodes = listOf(MobileDailyTemplateNode(1u, null, "Heading", null, null))
            val config = graph.saveDailyTemplate(session, off.config.revision, true, date, nodes).requireValue()
            val results = mutableMapOf<String, String>()
            for (todo in listOf(false, true)) {
                val day = TemplateDay(session, id.value, if (todo) "2026-03-16" else date)
                val draft = graph.captureJournalDraft(session, UUID.randomUUID().toString(), day.date,
                    "capture $todo", todo).requireValue()
                val preview = graph.journalTemplatePreview(session, day.date).requireValue()
                assertNull(graph.workspaceJournal(session, day.date).requireValue())
                val item = CaptureAttempt(draft.id, day.date, preview.page?.id, preview.config.revision,
                    todo, draft.content, draft.version)
                store.persist(day, item)
                val result = graph.acceptTemplateInput(session, item.input()).requireValue()
                assertTrue(item.matches(result))
                assertNotEquals(draft.id, result.focusId)
                results[day.date] = result.focusId
            }
            graph.saveDailyTemplate(session, config.revision, false, date, nodes).requireValue()
            graph.close()
            val next = reopened.openGraph(null, id).requireValue().active!!.sessionId
            val pending = JournalTemplateCaptureStore(context.noBackupFilesDir)
            assertEquals(2, reopened.listJournalDrafts(next).requireValue().size)
            for (item in pending.load(id.value)) {
                val result = reopened.acceptTemplateInput(next, item.input()).requireValue()
                assertEquals(results[item.date], result.focusId)
                assertEquals(2, result.outline.blocks.size)
                assertTrue(item.matches(result))
                reopened.discardJournalDraft(next, item.request, item.version).requireValue()
                pending.remove(TemplateDay(next, id.value, item.date), item)
            }
            assertTrue(pending.load(id.value).isEmpty())
            assertTrue(reopened.listJournalDrafts(next).requireValue().isEmpty())
        } finally {
            graph.close()
            reopened.close()
        }
    }
}
