package org.graphdesk.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JournalGestureRoutingTest {
    @Test
    fun nestedRowsHaveDistinctOffsetsWithoutUsingUpTheWritingColumn() {
        val offsets = (0..10).map { journalIndent(it).value.toInt() }
        assertEquals(listOf(0, 16, 32, 48, 57, 66, 75, 80, 85, 90, 95), offsets)
        assertEquals(journalIndent(10), journalIndent(Int.MAX_VALUE))
        assertEquals(journalIndent(0), journalIndent(-1))
    }

    @Test
    fun routesRowsToTheirSectionIncludingTheFirstItemAfterADayBoundary() {
        val starts = listOf(0, 7, 24)

        assertNull(emptyList<Int>().journalGestureSection(0) { it })
        assertNull(starts.journalGestureSection(-1) { it })
        assertEquals(0, starts.journalGestureSection(6) { it })
        assertEquals(7, starts.journalGestureSection(7) { it })
        assertEquals(7, starts.journalGestureSection(23) { it })
        assertEquals(24, starts.journalGestureSection(25) { it })
    }
}
