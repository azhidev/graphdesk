package org.graphdesk.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
        assertEquals(0xFFFCFBF8.toInt(), palette.pageBackground.toArgb())
        assertEquals(0xFFFFFEFA.toInt(), palette.outlineSurface.toArgb())
        assertEquals(0xFFF3F2ED.toInt(), palette.headerTray.toArgb())
        assertEquals(0xFF302F2B.toInt(), palette.bodyText.toArgb())
        assertEquals(0xFF626E46.toInt(), palette.accent.toArgb())
        assertEquals(0xFFE7E5DE.toInt(), palette.divider.toArgb())
        assertEquals(0xFFEAEDDF.toInt(), palette.buttonActiveFill.toArgb())
        assertEquals(0xFFEEEDE6.toInt(), palette.buttonHoverFill.toArgb())
        assertEquals(0xFFE7EADC.toInt(), palette.dateCardBackground.toArgb())
        assertEquals(0xFF302F2B.toInt(), palette.dateCardText.toArgb())
        assertEquals(0xFF67665E.toInt(), palette.dateCardSecondary.toArgb())
        assertEquals(0xFF85847B.toInt(), palette.bulletDot.toArgb())
        assertEquals(0xFFE7E5DE.toInt(), palette.rowRail.toArgb())
        assertEquals(0xFF67665E.toInt(), palette.doneCopy.toArgb())
        assertEquals(0xFF67665E.toInt(), palette.recordText.toArgb())
        assertEquals(0xFF845F20.toInt(), palette.durationText.toArgb())
        val scheme = workspaceColors(dark = false)
        assertEquals(0xFF59653E.toInt(), scheme.primary.toArgb())
        assertEquals(0xFFFFFEFA.toInt(), scheme.onPrimary.toArgb())
        assertEquals(0xFFE7EADC.toInt(), scheme.primaryContainer.toArgb())
        assertEquals(0xFF994936.toInt(), scheme.error.toArgb())
    }

    @Test
    fun darkPaletteMatchesOliveTokens() {
        val palette = journalColors(dark = true)
        assertEquals(0xFF222421.toInt(), palette.pageBackground.toArgb())
        assertEquals(0xFF292C27.toInt(), palette.outlineSurface.toArgb())
        assertEquals(0xFF1C1E1B.toInt(), palette.headerTray.toArgb())
        assertEquals(0xFFE7E7DF.toInt(), palette.bodyText.toArgb())
        assertEquals(0xFFB5C794.toInt(), palette.accent.toArgb())
        assertEquals(0xFF363934.toInt(), palette.divider.toArgb())
        assertEquals(0xFF39432F.toInt(), palette.buttonActiveFill.toArgb())
        assertEquals(0xFF30332D.toInt(), palette.buttonHoverFill.toArgb())
        assertEquals(0xFF39432F.toInt(), palette.dateCardBackground.toArgb())
        assertEquals(0xFFE7E7DF.toInt(), palette.dateCardText.toArgb())
        assertEquals(0xFFB4B8AC.toInt(), palette.dateCardSecondary.toArgb())
        assertEquals(0xFF999E91.toInt(), palette.bulletDot.toArgb())
        assertEquals(0xFF363934.toInt(), palette.rowRail.toArgb())
        assertEquals(0xFFB4B8AC.toInt(), palette.doneCopy.toArgb())
        assertEquals(0xFFB4B8AC.toInt(), palette.recordText.toArgb())
        assertEquals(0xFFE3C484.toInt(), palette.durationText.toArgb())
        val scheme = workspaceColors(dark = true)
        assertEquals(0xFFB5C794.toInt(), scheme.primary.toArgb())
        assertEquals(0xFF1C1E1B.toInt(), scheme.onPrimary.toArgb())
        assertEquals(0xFF39432F.toInt(), scheme.primaryContainer.toArgb())
        assertEquals(0xFFEFA993.toInt(), scheme.error.toArgb())
    }

    private fun assertContrast(foreground: Color, background: Color, minimum: Float = 4.5f) {
        val a = foreground.luminance()
        val b = background.luminance()
        val ratio = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
        assertTrue("$foreground on $background has contrast $ratio, expected at least $minimum", ratio >= minimum)
    }

    @Test
    fun journalTextAndControlsRemainLegibleInBothThemes() {
        for (dark in listOf(false, true)) with(journalColors(dark)) {
            for (row in listOf(pageBackground, activeEditRow, buttonActiveFill)) {
                assertContrast(bodyText, row)
                assertContrast(doneCopy, row)
                assertContrast(recordText, row)
                assertContrast(accent, row)
                assertContrast(checkIdle, row, 3f)
                assertContrast(checkDone, row, 3f)
                assertContrast(dragHandle, row, 3f)
            }
            assertContrast(accent, buttonHoverFill)
            assertContrast(accent, toolsActiveFill)
            assertContrast(navIdleText, actionBarBackground)
            assertContrast(actionBarText, actionBarBackground)
            assertContrast(toolsText, headerTray)
            assertContrast(outlineBorder, outlineSurface, 3f)
            assertContrast(bulletDot, branchHalo, 3f)
            assertContrast(rootDot, branchHalo, 3f)
            assertContrast(accent, foldedDot, 3f)
            for (surface in listOf(buttonHoverFill, dateCardBackground)) {
                assertContrast(dateCardText, surface, 7f)
                assertContrast(dateCardSecondary, surface)
            }
            assertContrast(onPrimaryButton, checkDone)
            assertContrast(toolsText, pageBackground)
            assertContrast(bulletDot, activeEditRow, 3f)
            assertContrast(tagText, tagBackground)
            assertContrast(tagBlueText, tagBlueBackground)
            assertTrue(tagText != tagBlueText)
            assertContrast(recordClock, pageBackground, 3f)
            assertContrast(durationText, durationBackground)
            assertContrast(onPrimaryButton, primaryButton)
            assertContrast(onPrimaryButton, primaryButtonHover)
        }
    }

    @Test
    fun materialTextActionsAndInputOutlinesRemainLegibleInBothThemes() {
        for (dark in listOf(false, true)) with(workspaceColors(dark)) {
            for (backgroundColor in listOf(
                surface, surfaceVariant, surfaceContainer, surfaceContainerLow,
                surfaceContainerHigh, surfaceContainerHighest, primaryContainer, secondaryContainer,
            )) {
                assertContrast(onSurface, backgroundColor)
                assertContrast(onSurfaceVariant, backgroundColor)
                assertContrast(primary, backgroundColor)
                assertContrast(secondary, backgroundColor)
                assertContrast(error, backgroundColor)
                assertContrast(outline, backgroundColor, 3f)
            }
            assertContrast(onBackground, background)
            assertContrast(onPrimary, primary)
            assertContrast(onPrimaryContainer, primaryContainer)
            assertContrast(onSecondary, secondary)
            assertContrast(onSecondaryContainer, secondaryContainer)
            assertContrast(onTertiary, tertiary)
            assertContrast(onTertiaryContainer, tertiaryContainer)
            assertContrast(onError, error)
            assertContrast(onErrorContainer, errorContainer)
            assertContrast(inverseOnSurface, inverseSurface)
            assertContrast(inversePrimary, inverseSurface)
        }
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
        assertEquals(26f, desktop.dateTitleSize.value)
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
        assertEquals(26f, mobile.dateTitleSize.value)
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
        assertEquals(24.sp, narrow.dateTitleSize)
        assertEquals(16f, narrow.brandSize.value)
        assertEquals(8f, narrow.rootGap.value)
    }

    @Test
    fun dateArtworkYieldsToLargeTypeAndKeepsTheStickyHeaderCompact() {
        val standard = journalMetrics(390, compact = false)
        val compact = journalMetrics(390, compact = true)
        val width = 390.dp - standard.pagePadding * 2
        val scene = journalDateArtworkWidth(width, 1f, standard)
        assertTrue(scene >= 150.dp)
        assertTrue(width - scene - standard.datePadding * 2 >= 170.dp)
        assertTrue(journalDateArtworkWidth(width, 1.3f, standard) < scene)
        assertEquals(0.dp, journalDateArtworkWidth(width, 2f, standard))
        assertEquals(0.dp, journalDateArtworkWidth(220.dp, 1f, standard))
        assertTrue(journalDateArtworkWidth(width, 1f, compact) > 0.dp)
        assertEquals(19.sp, compact.dateTitleSize)
        assertEquals(82.dp, standard.dateHeight)
        assertEquals(65.dp, compact.dateHeight)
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
