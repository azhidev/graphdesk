package org.graphdesk.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalDaySnapTest {
    private val spans = listOf(
        JournalDaySpan(0, 12),
        JournalDaySpan(12, 12),
        JournalDaySpan(24, 12),
    )

    @Test
    fun dayStartRequiresFirstSpanItemAndZeroOffset() {
        val span = JournalDaySpan(12, 12)
        assertTrue(journalAtDayStart(span, 12, 0))
        assertFalse(journalAtDayStart(span, 13, 0))
        assertFalse(journalAtDayStart(span, 12, 4))
        assertFalse(journalAtDayStart(null, 0, 0))
    }

    @Test
    fun dayEndRequiresTheAlignedVisibleFooter() {
        val span = JournalDaySpan(12, 12)
        assertTrue(journalAtDayEnd(span, footerIndex = 23, footerBottom = 700, viewportEnd = 700))
        assertTrue(journalAtDayEnd(span, footerIndex = 23, footerBottom = 699, viewportEnd = 700))
        assertFalse(journalAtDayEnd(span, footerIndex = 23, footerBottom = 690, viewportEnd = 700))
        assertFalse(journalAtDayEnd(span, footerIndex = 22, footerBottom = 700, viewportEnd = 700))
        assertFalse(journalAtDayEnd(span, footerIndex = -1, footerBottom = 0, viewportEnd = 700))
        assertFalse(journalAtDayEnd(null, footerIndex = 23, footerBottom = 700, viewportEnd = 700))
    }

    @Test
    fun dayEndReachedWhenFooterIsAtOrAboveViewportEndOrIsTheFirstVisibleItem() {
        val span = JournalDaySpan(12, 12)
        assertTrue(journalDayEndReached(span, 23, footerIndex = 23, footerBottom = 701, viewportEnd = 700))
        assertTrue(journalDayEndReached(span, 12, footerIndex = 23, footerBottom = 700, viewportEnd = 700))
        assertTrue(journalDayEndReached(span, 12, footerIndex = 23, footerBottom = 650, viewportEnd = 700))
        assertFalse(journalDayEndReached(span, 12, footerIndex = 23, footerBottom = 720, viewportEnd = 700))
        assertFalse(journalDayEndReached(span, 12, footerIndex = -1, footerBottom = 0, viewportEnd = 700))
        assertFalse(journalDayEndReached(null, 23, footerIndex = 23, footerBottom = 700, viewportEnd = 700))
    }

    @Test
    fun homeRequiresTopPositionAndNoBackwardScroll() {
        assertTrue(journalAtHome(0, 0, false))
        assertFalse(journalAtHome(1, 0, false))
        assertFalse(journalAtHome(0, 1, false))
        assertFalse(journalAtHome(0, 0, true))
    }

    @Test
    fun headerRevealRequiresTopStartAndTopEndWithDownwardPull() {
        assertTrue(journalHeaderShouldReveal(startedAtTop = true, endedAtTop = true, downwardDelta = 24f))
        assertFalse(journalHeaderShouldReveal(startedAtTop = false, endedAtTop = true, downwardDelta = 120f))
        assertFalse(journalHeaderShouldReveal(startedAtTop = true, endedAtTop = false, downwardDelta = 120f))
        assertFalse(journalHeaderShouldReveal(startedAtTop = true, endedAtTop = true, downwardDelta = 0f))
        assertFalse(journalHeaderShouldReveal(startedAtTop = true, endedAtTop = true, downwardDelta = -24f))
    }

    @Test
    fun dayIndexFindsContainingSpanAndClampsFooter() {
        assertEquals(0, journalDayIndex(spans, 0))
        assertEquals(0, journalDayIndex(spans, 11))
        assertEquals(1, journalDayIndex(spans, 12))
        assertEquals(2, journalDayIndex(spans, 35))
        assertEquals(2, journalDayIndex(spans, 99))
        assertEquals(0, journalDayIndex(spans, -1))
        assertEquals(-1, journalDayIndex(emptyList(), 0))
    }

    @Test
    fun shortDaysAdvanceOneDayPerGestureInBothDirections() {
        val short = { _: Int -> true }
        assertEquals(JournalSnapTarget(1), journalSnapTargetDay(spans, short, 0, 0, 1, true))
        assertEquals(JournalSnapTarget(2), journalSnapTargetDay(spans, short, 12, 12, 1, true))
        assertEquals(JournalSnapTarget(1), journalSnapTargetDay(spans, short, 24, 24, -1, true))
        assertEquals(JournalSnapTarget(0), journalSnapTargetDay(spans, short, 12, 12, -1, true))
        assertEquals(JournalSnapTarget(0), journalSnapTargetDay(spans, short, 0, 0, -1, true))
        assertNull(journalSnapTargetDay(spans, short, 24, 24, 1, true))
    }

    @Test
    fun previouslyLoadedDaysDoNotSkipEvenAfterFastFling() {
        val short = { _: Int -> true }
        assertEquals(JournalSnapTarget(1), journalSnapTargetDay(spans, short, 0, 30, 1, true))
        assertEquals(JournalSnapTarget(1), journalSnapTargetDay(spans, short, 24, 0, -1, true))
    }

    @Test
    fun boundsKeepAnInteriorGestureInItsTallDayInBothDirections() {
        assertEquals(JournalSnapTarget(1, atEnd = true), journalTallDayBoundary(1, 1, false, false, false))
        assertEquals(JournalSnapTarget(1), journalTallDayBoundary(1, -1, false, false, false))
        // The opposite edge does not authorize a transition in this direction.
        assertEquals(JournalSnapTarget(1, atEnd = true), journalTallDayBoundary(1, 1, false, true, false))
        assertEquals(JournalSnapTarget(1), journalTallDayBoundary(1, -1, false, false, true))
    }

    @Test
    fun shortDaysAndFreshEdgeGesturesKeepTheExistingSnapInsteadOfTallDayBounds() {
        assertNull(journalTallDayBoundary(1, 1, true, false, false))
        assertNull(journalTallDayBoundary(1, -1, true, false, false))
        assertNull(journalTallDayBoundary(1, 1, false, false, true))
        assertNull(journalTallDayBoundary(1, -1, false, true, false))
        assertNull(journalTallDayBoundary(-1, 1, false, false, false))
    }

    @Test
    fun tallDaysScrollNormallyInsideAndSnapAtEdges() {
        val notTall = { day: Int -> day != 1 }
        assertNull(journalSnapTargetDay(spans, notTall, 12, 17, 1, true))
        assertNull(journalSnapTargetDay(spans, notTall, 12, 17, -1, true))
        assertEquals(
            JournalSnapTarget(1, atEnd = true),
            journalSnapTargetDay(spans, notTall, 12, 23, 1, true, endAtDayEnd = true),
        )
        assertEquals(
            JournalSnapTarget(1, atEnd = true),
            journalSnapTargetDay(spans, notTall, 12, 24, 1, true, endAtDayEnd = true),
        )
        assertEquals(
            JournalSnapTarget(2),
            journalSnapTargetDay(spans, notTall, 23, 24, 1, true, startAtDayEnd = true),
        )
        assertEquals(
            JournalSnapTarget(2),
            journalSnapTargetDay(spans, notTall, 17, 17, 1, true, startAtDayEnd = true),
        )
        // A new gesture beginning at a tall last day's footer cannot advance past history.
        val tallLast = { day: Int -> day != 2 }
        assertNull(journalSnapTargetDay(spans, tallLast, 24, 24, 1, true, startAtDayEnd = true))
        assertEquals(
            JournalSnapTarget(2, atEnd = true),
            journalSnapTargetDay(spans, tallLast, 24, 24, 1, true, endAtDayEnd = true),
        )
        assertEquals(JournalSnapTarget(1), journalSnapTargetDay(spans, notTall, 0, 15, 1, true))
        assertEquals(JournalSnapTarget(1), journalSnapTargetDay(spans, notTall, 12, 5, -1, false))
        assertEquals(JournalSnapTarget(0), journalSnapTargetDay(spans, notTall, 12, 5, -1, true))
    }
}
