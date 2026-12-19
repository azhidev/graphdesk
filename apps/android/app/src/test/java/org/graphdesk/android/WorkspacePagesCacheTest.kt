package org.graphdesk.android

import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class WorkspacePagesCacheTest {
    private fun page(id: String) = WorkspacePage(id, "Page $id", null)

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
