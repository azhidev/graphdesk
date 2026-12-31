package org.graphdesk.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.graphdesk.ffi.StoredJournalDraft
import org.graphdesk.ffi.StoredJournalEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Uses the installed app's disposable data, not a ContextWrapper or a fresh candidate database. */
@RunWith(AndroidJUnit4::class)
class Core12UpgradeTest {
    @Test
    fun inspectHistoricalUpgrade() = runBlocking { verifyUpgrade(applyRecovery = false) }

    @Test
    fun exerciseHistoricalUpgrade() = runBlocking { verifyUpgrade(applyRecovery = true) }

    private suspend fun verifyUpgrade(applyRecovery: Boolean) {
        val args = InstrumentationRegistry.getArguments()
        val id = args.getString("graphId")
        val todo = args.getString("todo")
        // Ordinary instrumentation runs must never touch a real library.
        assumeTrue("Requires a disposable historical app upgrade fixture", id != null || todo != null)
        val expectedTodo = checkNotNull(todo?.toBooleanStrictOrNull()) { "Expected todo=true or false" }
        val graphId = GraphId(checkNotNull(id) { "Missing graphId" })
        require(UUID.fromString(graphId.value).toString() == graphId.value) { "Expected canonical fixture UUID" }

        val app = ApplicationProvider.getApplicationContext<Context>()
        val root = app.noBackupFilesDir
        assertEquals(graphId.value, File(root, "core12-emulator-fixture").readText().trim())
        for (path in listOf("graph-library.json", "graphdesk-foundation.sqlite3", "recovery/${graphId.value}.sqlite3")) {
            assertTrue("Missing injected fixture: $path", File(root, path).isFile)
        }

        // The workflow snapshots the closed, inspected databases and compares all original
        // rows before invoking the mutating stage in a separate instrumentation run.
        val before = withGraph(app) { graph ->
            val active = graph.openFixture(graphId)
            inspect(graph, active, expectedTodo).also { fixture ->
                if (applyRecovery) exercise(graph, fixture)
            }
        }
        withGraph(app) { graph ->
            val reopened = graph.openFixture(graphId)
            assertNotEquals(before.active.sessionId, reopened.sessionId)
            assertEquals(before.active.note, reopened.note)
            if (applyRecovery) {
                verifyRecovered(graph, reopened.sessionId, before)
            } else {
                assertEquals(before.copy(active = reopened), inspect(graph, reopened, expectedTodo))
            }
        }
    }

    private suspend fun AndroidGraph.openFixture(graphId: GraphId): ActiveGraph {
        val catalog = state().valueOrFail()
        assertEquals(listOf(LocalGraph(graphId, "Android Foundation")), catalog.graphs)
        assertEquals(graphId, catalog.lastGraphId)
        assertNull(catalog.active)
        val opened = openGraph(null, graphId).valueOrFail()
        val active = checkNotNull(opened.active)
        assertEquals(graphId, active.note.graphId)
        assertEquals("Android Foundation", active.note.pageTitle)
        assertEquals("Foundation — untouched", active.note.block.content)
        return active
    }

    private suspend fun inspect(graph: AndroidGraph, active: ActiveGraph, expectedTodo: Boolean): Fixture {
        val session = active.sessionId
        val pages = graph.workspacePages(session).valueOrFail()
        val project = pages.single { it.title == "Development" }
        val notes = pages.single { it.title == "Development/Notes" }
        val projectBlock = graph.workspacePage(session, project.id).valueOrFail().blocks.single()
        assertEquals("Trail marker [[Development/Notes]]", projectBlock.content)
        assertEquals(notes.id, projectBlock.links.single().pageId)
        assertEquals(projectBlock.id, graph.workspaceBlockSearch(session, "Trail marker").valueOrFail().single().blockId)

        val firstDay = checkNotNull(graph.workspaceJournal(session, "2026-03-21").valueOrFail())
        assertEquals(3, firstDay.blocks.size)
        val parent = firstDay.blocks.single { it.parentId == null }
        val child = firstDay.blocks.single { it.content == "Nested [[Development/Notes]]" }
        val leaf = firstDay.blocks.single { it.content == "Nested leaf" }
        assertEquals("[[Development]] برنامه‌ريزي 😀", parent.content)
        assertEquals("todo", parent.taskStatus)
        assertEquals(project.id, parent.links.single().pageId)
        assertEquals(parent.id, child.parentId)
        assertEquals("done", child.taskStatus)
        assertEquals(notes.id, child.links.single().pageId)
        assertEquals(child.id, leaf.parentId)
        assertEquals(parent.id, graph.workspaceBlockSearch(session, "برنامه ریزی").valueOrFail().single().blockId)
        assertEquals(300L, graph.readTrackedDay(session, 0, 1000, true).valueOrFail().totalMs)

        val edit = graph.listJournalEdits(session).valueOrFail().single()
        assertEquals(project.id, edit.pageId)
        assertEquals("page:${project.id}", edit.date)
        assertEquals(projectBlock.id, edit.base.id.value)
        assertEquals(projectBlock.content, edit.base.content)
        assertEquals(projectBlock.revision, edit.base.revision)
        assertEquals("Recovered existing block — پیش‌نویس 😀", edit.content)
        assertFalse(edit.conflict)

        val draft = graph.listJournalDrafts(session).valueOrFail().single()
        assertEquals("2026-03-22", draft.date)
        assertEquals("Historical draft — یادداشت", draft.content)
        assertEquals(expectedTodo, draft.todo)
        assertFalse(draft.conflict)
        val secondDay = checkNotNull(graph.workspaceJournal(session, draft.date).valueOrFail())
        val secondDayBlock = secondDay.blocks.single()
        assertEquals("Second journal day", secondDayBlock.content)
        assertNotEquals(draft.id, secondDayBlock.id)
        return Fixture(active, edit, draft, secondDay.page.id, secondDayBlock.id)
    }

    private suspend fun exercise(graph: AndroidGraph, fixture: Fixture) {
        val session = fixture.active.sessionId
        val edit = fixture.edit
        val base = BlockSnapshot(edit.base.id.value, edit.base.content, edit.base.revision)
        val date = checkNotNull(edit.date)
        // A failed save must leave the pending draft and the original posting intact.
        assertEquals(
            GraphResult.Failed(GraphProblem.Conflict),
            graph.saveJournalEdit(session, date, base.copy(revision = base.revision + 1), edit.content),
        )
        assertEquals(listOf(edit), graph.listJournalEdits(session).valueOrFail())
        assertEquals(base.id, graph.workspaceBlockSearch(session, "Trail marker").valueOrFail().single().blockId)

        val saved = graph.saveJournalEdit(session, date, base, edit.content).valueOrFail()
        assertEquals(base.copy(content = edit.content, revision = base.revision + 1), saved)
        assertEquals(saved, graph.saveJournalEdit(session, date, base, edit.content).valueOrFail())

        val draft = fixture.draft
        // Replay the original capture UUID, date, text, and intent as on a lost acknowledgement.
        repeat(2) {
            graph.appendJournalBlock(session, draft.date, draft.id, draft.content, draft.todo).valueOrFail()
        }
        // Do not discard either recovery row explicitly; reopening must reconcile them.
    }

    private suspend fun verifyRecovered(graph: AndroidGraph, session: SessionId, fixture: Fixture) {
        assertEquals(GraphResult.Failed(GraphProblem.StaleSession), graph.read(fixture.active.sessionId))
        assertTrue(graph.listJournalEdits(session).valueOrFail().isEmpty())
        assertTrue(graph.listJournalDrafts(session).valueOrFail().isEmpty())
        val edit = fixture.edit
        val edited = graph.workspacePage(session, edit.pageId).valueOrFail().blocks.single()
        assertEquals(edit.base.id.value, edited.id)
        assertEquals(edit.base.revision + 1, edited.revision)
        assertEquals(edit.content, edited.content)
        assertTrue(graph.workspaceBlockSearch(session, "Trail marker").valueOrFail().isEmpty())
        assertEquals(edited.id, graph.workspaceBlockSearch(session, "Recovered existing").valueOrFail().single().blockId)

        val draft = fixture.draft
        val day = checkNotNull(graph.workspaceJournal(session, draft.date).valueOrFail())
        assertEquals(fixture.secondDayPage, day.page.id)
        assertEquals(listOf(fixture.secondDayBlock, draft.id), day.blocks.map { it.id })
        val written = day.blocks.last()
        assertEquals(draft.content, written.content)
        assertEquals(if (draft.todo) "todo" else null, written.taskStatus)
        assertEquals(draft.id, graph.workspaceBlockSearch(session, "Historical draft").valueOrFail().single().blockId)
    }

    private data class Fixture(
        val active: ActiveGraph,
        val edit: StoredJournalEdit,
        val draft: StoredJournalDraft,
        val secondDayPage: String,
        val secondDayBlock: String,
    )

    private suspend fun <T> withGraph(app: Context, block: suspend (AndroidGraph) -> T): T {
        val graph = AndroidGraph(app)
        return try {
            block(graph)
        } finally {
            graph.close()
        }
    }

    private fun <T> GraphResult<T>.valueOrFail(): T = when (this) {
        is GraphResult.Ok -> value
        is GraphResult.Failed -> throw AssertionError("Graph operation failed: $problem")
    }
}
