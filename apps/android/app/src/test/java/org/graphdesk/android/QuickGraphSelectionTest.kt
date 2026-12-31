package org.graphdesk.android

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickGraphSelectionTest {
    private val trigger = Rect(10f, 0f, 210f, 48f)
    private val second = GraphId("second")
    private val third = GraphId("third")

    private fun picker() = QuickGraphSelection().apply {
        begin(Offset(30f, 24f), trigger)
        panelBounds = Rect(10f, 52f, 210f, 196f)
        rows[second] = Rect(10f, 100f, 210f, 147f)
        rows[third] = Rect(10f, 148f, 210f, 196f)
    }

    @Test
    fun movingHighlightsOnlyTheRowUnderThePointerAndReleaseCommitsOnce() {
        val picker = picker()
        assertNull(picker.highlight())
        picker.move(Offset(35f, 125f))
        assertEquals(second, picker.highlight())
        picker.move(Offset(35f, 170f))
        assertEquals(third, picker.highlight())
        assertEquals(third, picker.release(Offset(35f, 170f)))
        assertNull(picker.release(Offset(35f, 170f)))
    }

    @Test
    fun sameButtonActiveRowDividerOutsideAndCancelledReleaseDoNotSelect() {
        for (point in listOf(Offset(35f, 24f), Offset(35f, 72f), Offset(35f, 147.5f), Offset(211f, 170f))) {
            val picker = picker()
            picker.move(Offset(35f, 125f))
            assertNull(picker.release(point))
        }
        val picker = picker()
        picker.move(Offset(35f, 125f))
        picker.cancel()
        assertNull(picker.highlight())
        assertNull(picker.release(Offset(35f, 125f)))
    }

    @Test
    fun edgeScrollTracksThePointerAndClipsTheTargetsToTheViewport() {
        val picker = picker()
        picker.rows[third] = Rect(10f, 185f, 210f, 233f)
        picker.move(Offset(35f, 190f))
        assertEquals(1, picker.edgeDirection(25f))
        assertEquals(third, picker.highlight())
        picker.move(Offset(35f, 53f))
        assertEquals(-1, picker.edgeDirection(25f))
        picker.move(Offset(35f, 210f))
        assertEquals(0, picker.edgeDirection(25f))
        assertNull(picker.release(Offset(35f, 210f)))
    }
}
