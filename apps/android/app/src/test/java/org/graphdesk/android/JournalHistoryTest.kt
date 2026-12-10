package org.graphdesk.android

import org.graphdesk.ffi.JournalHistoryBatch
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalHistoryTest {
    private fun outline(date: String) = WorkspaceOutline(WorkspacePage(date, date, date), emptyList())

    @Test
    fun firstOpenAndNonHistoryScrollDoNotRequestOlderDays() {
        val today = JournalHistory("2026-12-10")
        assertTrue(today.outlines.isEmpty())
        assertFalse(today.shouldLoad(0f, false, 0))
        assertFalse(today.shouldLoad(-20f, false, 0))
        assertFalse(today.shouldLoad(20f, true, 0))
        assertFalse(today.shouldLoad(-20f, true, 12))
        assertTrue(today.shouldLoad(-20f, true, 0))
    }

    @Test
    fun batchesAppendPastVisibleRowsAndAdvanceTheCursorThroughGaps() {
        val today = JournalHistory("2026-12-10")
        val firstDays = listOf("2026-12-08", "2026-11-19").map(::outline)
        val first = today.append(JournalHistoryBatch(firstDays, true))
        assertEquals("2026-11-19", first.before)
        assertTrue(first.shouldLoad(-90f, true, 4))
        val lastDay = outline("2025-01-01")
        val all = first.append(JournalHistoryBatch(listOf(lastDay), false))
        assertEquals("2025-01-01", all.before)
        assertEquals(firstDays + lastDay, all.outlines)
        assertFalse(all.shouldLoad(-90f, true, 0))
    }

    @Test
    fun emptyBatchStopsHistoryForAnEmptyGraph() {
        val today = JournalHistory("2026-12-10")
        val done = today.append(JournalHistoryBatch(emptyList(), false))
        assertEquals(today.before, done.before)
        assertTrue(done.outlines.isEmpty())
        assertFalse(done.shouldLoad(-20f, true, 0))
    }
}
