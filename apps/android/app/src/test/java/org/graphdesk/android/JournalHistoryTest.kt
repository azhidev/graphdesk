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
    fun warmBatchIsHiddenUntilRequestedAndFinalBatchIsRetained() {
        val initial = JournalHistory("2026-12-10")
        val days = listOf(outline("2026-12-08"))
        val warm = initial.receive(initial.before, JournalHistoryBatch(days, false))
        assertTrue(warm.outlines.isEmpty())
        assertFalse(warm.needsPrefetch)
        assertTrue(warm.canReveal)
        val visible = warm.reveal()
        assertEquals(days, visible.outlines)
        assertFalse(visible.canReveal)
        assertFalse(visible.needsPrefetch)
    }

    @Test
    fun repeatedDemandAndRetreatWhileReadIsPendingPreserveTheVisiblePrefix() {
        val initial = JournalHistory("2026-12-10")
        val first = outline("2026-12-09")
        val visible = initial.reveal().receive(initial.before, JournalHistoryBatch(listOf(first), true))
        val waiting = visible.reveal().reveal()
        assertEquals(listOf(first), waiting.outlines)
        val older = outline("2026-12-03")
        val batch = JournalHistoryBatch(listOf(older), false)
        assertEquals(waiting, waiting.receive(initial.before, batch))
        assertEquals(listOf(first, older), waiting.receive(waiting.before, batch).outlines)
        val retreated = waiting.retreat().receive(waiting.before, batch)
        assertEquals(listOf(first), retreated.outlines)
        assertEquals(listOf(first, older), retreated.reveal().outlines)
    }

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
        val first = today.receive(today.before, JournalHistoryBatch(firstDays, true)).reveal()
        assertEquals("2026-11-19", first.before)
        assertTrue(first.shouldLoad(-90f, true, 4))
        val lastDay = outline("2025-01-01")
        val all = first.reveal().receive(first.before, JournalHistoryBatch(listOf(lastDay), false))
        assertEquals("2025-01-01", all.before)
        assertEquals(firstDays + lastDay, all.outlines)
        assertFalse(all.shouldLoad(-90f, true, 0))
    }

    @Test
    fun emptyBatchStopsHistoryForAnEmptyGraph() {
        val today = JournalHistory("2026-12-10")
        val done = today.reveal().receive(today.before, JournalHistoryBatch(emptyList(), false))
        assertEquals(today.before, done.before)
        assertTrue(done.outlines.isEmpty())
        assertFalse(done.shouldLoad(-20f, true, 0))
    }
}
