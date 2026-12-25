package org.graphdesk.android

import androidx.compose.ui.unit.Velocity
import org.graphdesk.ffi.JournalHistoryBatch
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalHistoryTest {
    private fun outline(date: String) = WorkspaceOutline(WorkspacePage(date, date, date), emptyList(), false, false)

    @Test
    fun dayByDayConsumesFullFlingWhileContinuousConsumesAboutTwentyPercent() {
        val available = Velocity(1000f, -600f)
        assertEquals(available, journalPreFlingConsumed(available, snapToDays = true))
        val consumed = journalPreFlingConsumed(available, snapToDays = false)
        assertEquals(200f, consumed.x, 0.001f)
        assertEquals(-120f, consumed.y, 0.001f)
        assertEquals(800f, available.x - consumed.x, 0.001f)
        assertEquals(-480f, available.y - consumed.y, 0.001f)
        assertEquals(Velocity.Zero, journalPreFlingConsumed(Velocity.Zero, snapToDays = true))
        assertEquals(Velocity.Zero, journalPreFlingConsumed(Velocity.Zero, snapToDays = false))
    }

    @Test
    fun shortDayConsumesRemainingViewportAndLongDayHasNoExtraPage() {
        assertEquals(217, journalDayRemainder(320, 100, 3, 1))
        assertEquals(57, journalDayRemainder(160, 100, 3, 1))
        assertEquals(0, journalDayRemainder(320, 700, 15, 1))
    }

    @Test
    fun reversingAtSecondBatchKeepsFourVisibleDaysInPlace() {
        val first = (9 downTo 6).map { outline("2026-12-0$it") }
        val second = (5 downTo 2).map { outline("2026-12-0$it") }
        val initial = JournalHistory("2026-12-10")
        val warmFirst = initial.receive(initial.before, JournalHistoryBatch(first, true))
        val one = warmFirst.reveal()
        assertEquals(first.take(1), one.outlines)
        assertFalse(one.needsPrefetch)
        val two = one.reveal()
        val three = two.reveal()
        assertEquals(first.take(3), three.outlines)
        assertFalse(three.needsPrefetch)
        val shown = three.reveal()
        assertEquals(first, shown.outlines)
        assertTrue(shown.needsPrefetch)
        val pending = shown.reveal()
        assertTrue(pending === pending.reveal())
        val warm = pending.retreat().receive(shown.before, JournalHistoryBatch(second, false))
        assertTrue(shown.outlines === warm.outlines)
        val all = second.fold(warm) { state, _ -> state.reveal() }
        assertEquals(first + second, all.outlines)
        first.indices.forEach { assertTrue(first[it] === all.outlines[it]) }
    }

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
        assertFalse(first.shouldLoad(-90f, true, 4))
        assertTrue(first.shouldLoad(-90f, true, 1))
        val lastDay = outline("2025-01-01")
        val all = first.reveal().receive(first.before, JournalHistoryBatch(listOf(lastDay), false)).reveal()
        assertEquals("2025-01-01", all.before)
        assertEquals(firstDays + lastDay, all.outlines)
        assertFalse(all.shouldLoad(-90f, true, 0))
    }

    @Test
    fun historyBoundaryOnlyRequiresDayEndInDayByDayMode() {
        assertTrue(journalHistoryBoundaryReached(outlinesEmpty = true, lastItemEnd = 900, viewportEnd = 300, restrictToDayEnd = true))
        assertTrue(journalHistoryBoundaryReached(outlinesEmpty = false, lastItemEnd = 300, viewportEnd = 300, restrictToDayEnd = true))
        assertFalse(journalHistoryBoundaryReached(outlinesEmpty = false, lastItemEnd = 301, viewportEnd = 300, restrictToDayEnd = true))
        assertTrue(journalHistoryBoundaryReached(outlinesEmpty = false, lastItemEnd = 301, viewportEnd = 300, restrictToDayEnd = false))
        assertTrue(journalHistoryBoundaryReached(outlinesEmpty = false, lastItemEnd = 900, viewportEnd = 300, restrictToDayEnd = false))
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
