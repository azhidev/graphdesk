package org.graphdesk.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.graphdesk.ffi.WorkspacePage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class TimeReportPeriodTest {
    @Test
    fun manualTimerUsesTheChosenSolarHijriDate() {
        val zone = ZoneId.of("Asia/Tehran")
        val current = Instant.parse("2025-03-20T21:00:00Z").toEpochMilli()
        val picked = Instant.parse("2025-03-20T20:25:00Z").toEpochMilli()
        val draft = TimeTrackingDraft.ManualTime(
            id = 1, activityId = "activity", running = null, openedAtMs = current,
            calendar = WorkspaceCalendar.Persian, choice = ManualTimeChoice.Custom,
            custom = TimeEndpoint(TextFieldValue("۱۴۰۳/۱۲/۳۰ ۲۳:۵۵")),
        )
        assertEquals(
            TimeFormSubmission.Valid(org.graphdesk.ffi.TimeTrackingChange.StartAt("activity", picked)),
            draft.submission(zone, current),
        )
    }

    @Test
    fun workspaceCalendarFollowsLanguageOnlyWithoutAnExplicitChoice() {
        val fa = Locale.forLanguageTag("fa-IR")
        assertEquals(WorkspaceCalendar.Persian, workspaceCalendar(null, fa))
        assertEquals(WorkspaceCalendar.Gregorian, workspaceCalendar(null, Locale.ENGLISH))
        assertEquals(WorkspaceCalendar.Gregorian, workspaceCalendar(WorkspaceCalendar.Gregorian, fa))
        assertEquals(WorkspaceCalendar.Persian, workspaceCalendar(WorkspaceCalendar.Persian, Locale.ENGLISH))
    }

    @Test
    fun solarHijriInputRoundTripsIntervalsAndRejectsAnInvalidLeapDay() {
        val solar = WorkspaceCalendar.Persian
        val tehran = ZoneId.of("Asia/Tehran")
        val millis = Instant.parse("2025-03-20T19:30:45.123Z").toEpochMilli()
        val endpoint = TimeEndpoint.fromMillis(millis, tehran, solar)
        assertEquals("1403-12-30 23:00:45.123", endpoint.value.text)
        assertEquals(TimeEndpoint.Resolution.Valid(millis), endpoint.resolve(tehran, solar))
        assertEquals(
            TimeEndpoint.Resolution.Valid(millis),
            TimeEndpoint(TextFieldValue("۱۴۰۳-۱۲-۳۰ ۲۳:۰۰:۴۵.۱۲۳")).resolve(tehran, solar),
        )
        assertNull(solar.parseNumericDate("1402-12-30"))
        assertNull(solar.parseNumericDate("1403-13-01"))
        assertEquals(LocalDate.of(2025, 3, 21), solar.parseNumericDate("1404-01-01"))
    }

    @Test
    fun journalDatesSupportPersianSlashInputAndAnExistingIsoLink() {
        val fa = Locale.forLanguageTag("fa-IR")
        val today = LocalDate.of(2025, 3, 21)
        val yesterday = today.minusDays(1)
        val solar = WorkspaceCalendar.Persian
        assertEquals(yesterday, solar.parseNumericDate("۱۴۰۳/۱۲/۳۰"))
        assertNull(solar.parseNumericDate("1403/12-30"))
        val page = WorkspacePage("journal", "Renamed journal", yesterday.toString())
        assertTrue(page.matchesCalendarPage("۱۴۰۳/۱۲/۳۰", solar, fa))
        assertTrue(page.matchesCalendarPage("2025-03-20", solar, fa))
    }

    @Test
    fun solarHijriInputKeepsTheOriginalTimeZoneGapAndFold() {
        val solar = WorkspaceCalendar.Persian
        val ny = ZoneId.of("America/New_York")
        val gapDate = solar.numericDate(LocalDate.of(2026, 3, 8))
        val gap = TimeEndpoint(TextFieldValue("$gapDate 02:15"))
        assertEquals(TimeEndpoint.Resolution.Invalid(TimeInputError.Gap), gap.resolve(ny, solar))
        val first = Instant.parse("2026-11-01T05:15:13.456Z").toEpochMilli()
        val second = first + 3_600_000L
        val earlier = TimeEndpoint.fromMillis(first, ny, solar)
        val later = TimeEndpoint.fromMillis(second, ny, solar)
        assertEquals(earlier.value.text, later.value.text)
        assertEquals(TimeEndpoint.Resolution.Valid(first), earlier.resolve(ny, solar))
        assertEquals(TimeEndpoint.Resolution.Valid(second), later.resolve(ny, solar))
    }

    @Test
    fun solarHijriUsesActualMonthBoundariesAndLeapDay() {
        val tehran = ZoneId.of("Asia/Tehran")
        val esfand = TimeReportMonth.containing(
            Instant.parse("2025-03-20T19:00:00Z"), WorkspaceCalendar.Persian, tehran,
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
        val utc = TimeReportMonth.containing(instant, WorkspaceCalendar.Gregorian, ZoneId.of("UTC"))
        val ny = TimeReportMonth.containing(instant, WorkspaceCalendar.Gregorian, ZoneId.of("America/New_York"))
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
