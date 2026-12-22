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
        assertEquals(1, journalSnapTargetDay(spans, short, 0, 0, 1, true))
        assertEquals(2, journalSnapTargetDay(spans, short, 12, 12, 1, true))
        assertEquals(1, journalSnapTargetDay(spans, short, 24, 24, -1, true))
        assertEquals(0, journalSnapTargetDay(spans, short, 12, 12, -1, true))
        assertEquals(0, journalSnapTargetDay(spans, short, 0, 0, -1, true))
        assertNull(journalSnapTargetDay(spans, short, 24, 24, 1, true))
    }

    @Test
    fun previouslyLoadedDaysDoNotSkipEvenAfterFastFling() {
        val short = { _: Int -> true }
        assertEquals(1, journalSnapTargetDay(spans, short, 0, 30, 1, true))
        assertEquals(1, journalSnapTargetDay(spans, short, 24, 0, -1, true))
    }

    @Test
    fun tallDaysScrollNormallyInsideAndSnapAtEdges() {
        val notTall = { day: Int -> day != 1 }
        assertNull(journalSnapTargetDay(spans, notTall, 12, 17, 1, true))
        assertNull(journalSnapTargetDay(spans, notTall, 12, 17, -1, true))
        assertEquals(2, journalSnapTargetDay(spans, notTall, 12, 23, 1, true))
        assertEquals(1, journalSnapTargetDay(spans, notTall, 0, 15, 1, true))
        assertEquals(1, journalSnapTargetDay(spans, notTall, 12, 5, -1, false))
        assertEquals(0, journalSnapTargetDay(spans, notTall, 12, 5, -1, true))
    }
}
