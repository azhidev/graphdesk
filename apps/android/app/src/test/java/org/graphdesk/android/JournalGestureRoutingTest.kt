package org.graphdesk.android

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalGestureRoutingTest {
    @Test
    fun nestedRowsUseALinearStepAndClampAtTheDepthLimit() {
        val offsets = (0..10).map { journalIndent(it).value.toInt() }
        assertEquals(listOf(0, 28, 56, 84, 112, 140, 168, 196, 224, 252, 252), offsets)
        assertEquals(journalIndent(10), journalIndent(Int.MAX_VALUE))
        assertEquals(journalIndent(0), journalIndent(-1))
        assertEquals(0f, journalIndent(0, step = 21.dp, maxDepth = 4).value, 0f)
        assertEquals(84f, journalIndent(6, step = 21.dp, maxDepth = 4).value, 0f)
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

    @Test
    fun focusedAndHandoffOwnerRowsAreEditable() {
        assertTrue(journalBlockIsEditable("a", "a", null))
        assertTrue(journalBlockIsEditable("a", null, "a"))
        assertFalse(journalBlockIsEditable("a", "b", "c"))
        assertFalse(journalBlockIsEditable("a", null, null))
    }

    @Test
    fun restingRowsRouteGutterAndBodyWhileEditableRowsOnlyRouteTheGutter() {
        val rowEdge = 10f
        val handle = 30f
        val handleEnd = 70f
        val contentEnd = 200f
        assertEquals(
            JournalGestureRegion.Dot,
            journalGestureRegion(30f, rowEdge, handle, handleEnd, contentEnd, editable = false),
        )
        assertEquals(
            JournalGestureRegion.Dot,
            journalGestureRegion(69.5f, rowEdge, handle, handleEnd, contentEnd, editable = false),
        )
        assertNull(journalGestureRegion(29f, rowEdge, handle, handleEnd, contentEnd, editable = false))
        assertEquals(
            JournalGestureRegion.Body,
            journalGestureRegion(70f, rowEdge, handle, handleEnd, contentEnd, editable = false),
        )
        assertEquals(
            JournalGestureRegion.Body,
            journalGestureRegion(199.5f, rowEdge, handle, handleEnd, contentEnd, editable = false),
        )
        assertNull(journalGestureRegion(200f, rowEdge, handle, handleEnd, contentEnd, editable = false))

        assertEquals(
            JournalGestureRegion.Dot,
            journalGestureRegion(10f, rowEdge, handle, handleEnd, contentEnd, editable = true),
        )
        assertEquals(
            JournalGestureRegion.Dot,
            journalGestureRegion(20f, rowEdge, handle, handleEnd, contentEnd, editable = true),
        )
        assertEquals(
            JournalGestureRegion.Dot,
            journalGestureRegion(69.5f, rowEdge, handle, handleEnd, contentEnd, editable = true),
        )
        assertNull(journalGestureRegion(9.5f, rowEdge, handle, handleEnd, contentEnd, editable = true))
        assertNull(journalGestureRegion(70f, rowEdge, handle, handleEnd, contentEnd, editable = true))
        assertNull(journalGestureRegion(150f, rowEdge, handle, handleEnd, contentEnd, editable = true))
        assertNull(journalGestureRegion(200f, rowEdge, handle, handleEnd, contentEnd, editable = true))
    }
}
