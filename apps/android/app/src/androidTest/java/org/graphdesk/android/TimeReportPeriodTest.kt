package org.graphdesk.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class TimeReportPeriodTest {
    @Test
    fun solarHijriUsesActualMonthBoundariesAndLeapDay() {
        val tehran = ZoneId.of("Asia/Tehran")
        val esfand = TimeReportMonth.containing(
            Instant.parse("2025-03-20T19:00:00Z"), ReportCalendar.Persian, tehran,
        )
        assertEquals(LocalDate.of(2025, 2, 19), esfand.first)
        assertEquals(30, esfand.days)
        assertEquals(Instant.parse("2025-03-20T20:30:00Z").toEpochMilli(), esfand.boundaries().last())
        val farvardin = esfand.move(1)
        assertEquals(LocalDate.of(2025, 3, 21), farvardin.first)
        assertEquals(31, farvardin.days)
        assertEquals(esfand, farvardin.move(-1))
        assertTrue(farvardin.label(Locale.ENGLISH).contains("1404"))
        assertEquals(29, esfand.move(-12).days)
    }

    @Test
    fun gregorianBoundariesUseChosenTimeZoneAndCivilMidnight() {
        val instant = Instant.parse("2024-03-01T04:30:00Z")
        val utc = TimeReportMonth.containing(instant, ReportCalendar.Gregorian, ZoneId.of("UTC"))
        val ny = TimeReportMonth.containing(instant, ReportCalendar.Gregorian, ZoneId.of("America/New_York"))
        assertEquals(3, utc.first.monthValue)
        assertEquals(2, ny.first.monthValue)
        assertEquals(29, ny.days)
        val march = ny.move(1)
        val boundaries = march.boundaries()
        assertEquals(23 * 3_600_000L, boundaries[10] - boundaries[9])
        assertEquals(3_600_000L, runningReportDuration(
            boundaries.first() - 3_600_000L, boundaries, boundaries.first() + 3_600_000L,
        ))
        assertEquals(0L, runningReportDuration(boundaries.last(), boundaries, boundaries.last() + 1_000L))
    }
}
