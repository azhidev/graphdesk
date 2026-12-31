package org.graphdesk.android

import org.graphdesk.ffi.WorkspaceBlockHit
import org.graphdesk.ffi.WorkspacePage
import org.graphdesk.ffi.WorkspacePageCatalogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class WorkspacePagesCacheTest {
    private fun page(id: String) = WorkspacePage(id, "Page $id", null)

    @Test
    fun pagesFilterByJournalIdentityAndPreserveCreationOrderAndSearchRank() {
        val historical = WorkspacePage("journal", "Field notes", "2001-01-01")
        val dateTitle = WorkspacePage("ordinary", "2026-12-29", null)
        val nested = WorkspacePage("child", "Project/Notes", null)
        val planned = WorkspacePage("future", "2027-01-01", "2027-01-01")
        val catalog = listOf(
            WorkspacePageCatalogEntry(historical, 40L),
            WorkspacePageCatalogEntry(dateTitle, 30L),
            WorkspacePageCatalogEntry(planned, 20L),
            WorkspacePageCatalogEntry(nested, 10L),
        )
        val ranked = listOf(
            WorkspaceBlockHit("child", "b3", "notes"),
            WorkspaceBlockHit("journal", "b1", "notes"),
            WorkspaceBlockHit("missing", "b0", "notes"),
            WorkspaceBlockHit("ordinary", "b2", "notes"),
        )
        val notes: (WorkspacePage) -> Boolean = { it.title.contains("notes", ignoreCase = true) }
        val ordinary = VisibleWorkspacePages(catalog, includeJournal = false)
        assertEquals(listOf(dateTitle, nested), ordinary.titles { true }.map { it.page })
        assertEquals(listOf(nested), ordinary.titles(notes).map { it.page })
        assertEquals(listOf("b3", "b2"), ordinary.blockHits(ranked).map { it.blockId })
        assertNull(ordinary.page(historical.id))

        val all = VisibleWorkspacePages(catalog, includeJournal = true)
        assertEquals(listOf(historical, dateTitle, planned, nested), all.titles { true }.map { it.page })
        assertEquals(listOf(historical, nested), all.titles(notes).map { it.page })
        assertEquals(listOf("b3", "b1", "b2"), all.blockHits(ranked).map { it.blockId })
        assertEquals(historical, all.page(historical.id))
    }

    @Test
    fun catalogKeepsNativeIdOrderForEqualSecondsAndOneRowPerIdentity() {
        val first = WorkspacePageCatalogEntry(WorkspacePage("a", "Zulu", null), 1L)
        val second = WorkspacePageCatalogEntry(WorkspacePage("b", "Alpha", null), 1L)
        val unknown = WorkspacePageCatalogEntry(page("c"), null)
        val visible = VisibleWorkspacePages(listOf(first, second, first, unknown), includeJournal = false)
        assertEquals(listOf(first, second, unknown), visible.titles { true })
    }

    @Test
    fun catalogRejectsLateRevisionsAndSwitchedSessions() {
        val one = SessionId("one")
        val two = SessionId("two")
        var active = one
        var revision = 0L
        val cache = WorkspacePageCatalogCache({ active }, { revision })
        val original = listOf(WorkspacePageCatalogEntry(page("a"), 1L))
        val fresh = listOf(WorkspacePageCatalogEntry(page("b"), 2L))
        cache.putIfCurrent(one, revision, original)
        assertSame(original, cache.get(one))
        assertNull(cache.get(two))

        revision++
        assertNull(cache.get(one))
        cache.clear()
        cache.putIfCurrent(one, 0L, original)
        assertNull(cache.get(one))
        cache.putIfCurrent(one, revision, fresh)
        cache.putIfCurrent(one, 0L, original)
        assertSame(fresh, cache.get(one))

        active = two
        assertNull(cache.get(one))
        cache.clear()
        cache.putIfCurrent(two, revision, fresh)
        cache.putIfCurrent(one, revision, original)
        assertNull(cache.get(one))
        assertSame(fresh, cache.get(two))
        cache.clear()
        assertNull(cache.get(two))
    }

    @Test
    fun successfulPagesAreCachedPerSessionAndRefreshReplacesTheEntry() {
        val cache = WorkspacePagesCache()
        val session = SessionId("one")
        val other = SessionId("two")
        val first = listOf(page("a"), page("b"))
        val refreshed = listOf(page("a"), page("b"), page("c"))

        assertNull(cache.get(session))
        cache.put(session, first)
        assertSame(first, cache.get(session))
        assertNull(cache.get(other))

        cache.put(session, refreshed)
        assertEquals(refreshed, cache.get(session))
        assertNull(cache.get(other))
    }

    @Test
    fun invalidatingOrClearingOnlyDropsTheIntendedSessions() {
        val cache = WorkspacePagesCache()
        val one = SessionId("one")
        val two = SessionId("two")
        val pages = listOf(page("a"))
        cache.put(one, pages)
        cache.put(two, pages)

        cache.invalidate(one)
        assertNull(cache.get(one))
        assertSame(pages, cache.get(two))

        cache.clear()
        assertNull(cache.get(one))
        assertNull(cache.get(two))
    }
}
