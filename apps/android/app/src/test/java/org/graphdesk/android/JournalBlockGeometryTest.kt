package org.graphdesk.android

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class JournalBlockGeometryTest {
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
