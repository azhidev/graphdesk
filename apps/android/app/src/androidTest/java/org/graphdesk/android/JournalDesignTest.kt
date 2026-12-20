package org.graphdesk.android

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class JournalDesignTest {
    @Test
    fun lightPaletteMatchesTheExtractedPrototypeTokens() {
        val palette = journalColors(dark = false)
        assertEquals(0xFFFDFEFC.toInt(), palette.pageBackground.toArgb())
        assertEquals(0xFF222F32.toInt(), palette.bodyText.toArgb())
        assertEquals(0xFF087866.toInt(), palette.accent.toArgb())
        assertEquals(0xFFE4E9E6.toInt(), palette.divider.toArgb())
        assertEquals(0xFFDDF3EA.toInt(), palette.buttonActiveFill.toArgb())
        assertEquals(0xFFDEF3E9.toInt(), palette.dateCardBackground.toArgb())
        assertEquals(0xFF144D42.toInt(), palette.dateCardText.toArgb())
        assertEquals(0xFF36685C.toInt(), palette.dateCardSecondary.toArgb())
        assertEquals(0xFF97A9A4.toInt(), palette.bulletDot.toArgb())
        assertEquals(0xFFDCE5E0.toInt(), palette.rowRail.toArgb())
        assertEquals(0xFF82908D.toInt(), palette.doneCopy.toArgb())
    }

    @Test
    fun metricsFollowDesktopMobileCompactAndNarrowOverrides() {
        val desktop = journalMetrics(1360, compact = false)
        assertFalse(desktop.mobile)
        assertFalse(desktop.narrow)
        assertEquals(28f, desktop.step.value)
        assertEquals(9f, desktop.pad.value)
        assertEquals(42f, desktop.rowMinHeight.value)
        assertEquals(94f, desktop.dateHeight.value)
        assertEquals(16f, desktop.dateRadius.value)
        assertEquals(23f, desktop.dateTitleSize.value)
        assertEquals(14f, desktop.dateSecondarySize.value)
        assertEquals(9, desktop.maxIndent)

        val compactDesktop = journalMetrics(1360, compact = true)
        assertEquals(19f, compactDesktop.step.value)
        assertEquals(5f, compactDesktop.pad.value)
        assertEquals(36f, compactDesktop.rowMinHeight.value)
        assertEquals(3f, compactDesktop.rootGap.value)
        assertEquals(65f, compactDesktop.dateHeight.value)
        assertEquals(11f, compactDesktop.dateRadius.value)
        assertEquals(19f, compactDesktop.dateTitleSize.value)
        assertEquals(9, compactDesktop.maxIndent)

        val mobile = journalMetrics(390, compact = false)
        assertTrue(mobile.mobile)
        assertFalse(mobile.narrow)
        assertEquals(21f, mobile.step.value)
        assertEquals(8f, mobile.pad.value)
        assertEquals(82f, mobile.dateHeight.value)
        assertEquals(21f, mobile.dateTitleSize.value)
        assertEquals(13f, mobile.dateSecondarySize.value)
        assertEquals(6f, mobile.rowShift.value)
        assertEquals(14f, mobile.pagePadding.value)
        assertEquals(4, mobile.maxIndent)

        val mobileCompact = journalMetrics(390, compact = true)
        assertEquals(16f, mobileCompact.step.value)
        assertEquals(5f, mobileCompact.pad.value)
        assertEquals(65f, mobileCompact.dateHeight.value)
        assertEquals(12f, mobileCompact.dateSecondarySize.value)

        val narrow = journalMetrics(359, compact = false)
        assertTrue(narrow.narrow)
        assertEquals(16f, narrow.brandSize.value)
        assertEquals(6f, narrow.rootGap.value)
    }

    @Test
    fun datePartsUseRelativeLabelsAndConfiguredCalendarWeekdays() {
        val today = LocalDate.of(2026, 12, 16)
        val locale = Locale.US
        val todayParts = JournalFormatDateParts(today, today, WorkspaceCalendar.Gregorian, locale, "Today", "Yesterday", "Tomorrow")
        assertEquals("Today", todayParts.first)
        assertTrue(todayParts.second.startsWith("Wednesday"))
        assertTrue(todayParts.second.contains("2026"))

        val yesterday = JournalFormatDateParts(today.minusDays(1), today, WorkspaceCalendar.Gregorian, locale, "Today", "Yesterday", "Tomorrow")
        assertEquals("Yesterday", yesterday.first)
        assertTrue(yesterday.second.startsWith("Tuesday"))

        val tomorrow = JournalFormatDateParts(today.plusDays(1), today, WorkspaceCalendar.Gregorian, locale, "Today", "Yesterday", "Tomorrow")
        assertEquals("Tomorrow", tomorrow.first)
        assertTrue(tomorrow.second.startsWith("Thursday"))

        val other = JournalFormatDateParts(LocalDate.of(2026, 12, 20), today, WorkspaceCalendar.Gregorian, locale, "Today", "Yesterday", "Tomorrow")
        assertEquals("Sunday", other.first)
        assertFalse(other.second.startsWith("Sunday"))
        assertTrue(other.second.contains("2026"))
        assertEquals(28f, journalMetrics(1360, false).step.value)
        assertEquals(25f, 25.sp.value)
    }

    @Test
    fun seasonalArtworkFollowsTheDisplayedCalendar() {
        val gregorian = WorkspaceCalendar.Gregorian
        val persian = WorkspaceCalendar.Persian
        val march = LocalDate.of(2026, 3, 1)
        assertEquals(JournalSeason.Spring, gregorian.journalSeason(march))
        assertEquals(JournalSeason.Winter, persian.journalSeason(march))
        for ((calendar, boundaries) in listOf(
            gregorian to listOf("2026-03-01", "2026-06-01", "2026-09-01", "2026-12-01"),
            persian to listOf("1405-01-01", "1405-04-01", "1405-07-01", "1405-10-01"),
        )) {
            for ((index, boundary) in boundaries.withIndex()) {
                val day = checkNotNull(calendar.parseNumericDate(boundary))
                assertEquals(JournalSeason.entries[index], calendar.journalSeason(day))
                assertEquals(JournalSeason.entries[(index + 3) % 4], calendar.journalSeason(day.minusDays(1)))
            }
        }
    }
}
