package org.graphdesk.android

import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalHistoryTest {
    private fun page(date: String?) = WorkspacePage(date ?: "id", "Title", date)

    @Test
    fun sparseDaysExpandInOrderAndKeepStableDateKeys() {
        val dates = listOf(null, "2025-01-01", "2026-12-10", "2026-12-08", "2026-11-19", "2026-12-09")
        val history = JournalHistory("2026-12-09", dates.map(::page))
        val first = history.window(2)
        val all = history.window(4)
        assertEquals(listOf("2026-12-08", "2026-11-19"), first.dates)
        assertTrue(first.hasMore)
        assertEquals(first.dates + "2025-01-01", all.dates)
        assertFalse(all.hasMore)
        assertEquals(all, history.window(8))
    }

    @Test
    fun emptyAndFutureOnlyCatalogsEndImmediately() {
        for (pages in listOf(emptyList(), listOf(page(null), page("2026-12-11")))) {
            val window = JournalHistory("2026-12-09", pages).window(4)
            assertTrue(window.dates.isEmpty())
            assertFalse(window.hasMore)
        }
    }
}
