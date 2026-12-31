package org.graphdesk.android

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class JournalBlockGeometryTest {
    @Test fun unseenEnterTargetUsesTheNearestEdgeAndLiveViewportHeight() {
        assertEquals(569, journalEnterRevealEdge(52, 600, 6, 25, forward = true))
        assertEquals(269, journalEnterRevealEdge(52, 300, 6, 25, forward = true))
        assertEquals(239, journalEnterRevealEdge(52, 300, 36, 25, forward = true))
        assertEquals(46, journalEnterRevealEdge(52, 300, 6, 25, forward = false))
        assertEquals(52, journalEnterRevealEdge(52, 70, 6, 25, forward = true))
    }

    @Test fun visibleCaretDoesNotScrollAndClippedCaretMovesOnlyToTheNearestEdge() {
        assertEquals(0, journalEnterCaretDelta(155, 25, 52, 300))
        assertEquals(9, journalEnterCaretDelta(284, 25, 52, 300))
        assertEquals(-8, journalEnterCaretDelta(44, 25, 52, 300))
    }

    @Test
    fun geometryComesFromDensityMetricsAndIgnoresBlockState() {
        val mobile = journalBlockGeometry(journalMetrics(390, compact = false))
        assertEquals(42.dp, mobile.minHeight)
        assertEquals(8.dp, mobile.verticalPadding)
        assertEquals(40.dp, mobile.leadingWidth)

        val compactMobile = journalBlockGeometry(journalMetrics(390, compact = true))
        assertEquals(36.dp, compactMobile.minHeight)
        assertEquals(5.dp, compactMobile.verticalPadding)
        assertEquals(40.dp, compactMobile.leadingWidth)

        val desktop = journalBlockGeometry(journalMetrics(1360, compact = false))
        assertEquals(42.dp, desktop.minHeight)
        assertEquals(9.dp, desktop.verticalPadding)
        assertEquals(40.dp, desktop.leadingWidth)

        val compactDesktop = journalBlockGeometry(journalMetrics(1360, compact = true))
        assertEquals(36.dp, compactDesktop.minHeight)
        assertEquals(5.dp, compactDesktop.verticalPadding)
        assertEquals(40.dp, compactDesktop.leadingWidth)
    }

    @Test
    fun indentationIsPurelyHorizontalAndKeepsTheSharedVerticalFrame() {
        val metrics = journalMetrics(390, compact = false)
        val geometry = journalBlockGeometry(metrics)
        for (depth in 0..metrics.maxIndent) {
            assertEquals(geometry.minHeight, metrics.rowMinHeight)
            assertEquals(geometry.verticalPadding, metrics.pad)
            assertEquals(depth * metrics.step.value, journalIndent(depth, metrics.step, metrics.maxIndent).value, 0f)
            assertEquals(depth * 28f, journalIndent(depth).value, 0f)
        }
    }
}
