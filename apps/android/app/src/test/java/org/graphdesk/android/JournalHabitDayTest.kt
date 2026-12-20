package org.graphdesk.android

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JournalHabitDayTest {
    @Test
    fun dayBoundariesFollowDstAndPastDaysUseEndOfDayCutoff() {
        val zone = ZoneId.of("America/New_York")
        val now = Instant.parse("2026-03-08T15:00:00Z")
        val day = LocalDate.of(2026, 3, 8)
        val today = checkNotNull(journalHabitDay(day, zone, now))
        assertEquals(23 * 3600L, today.end - today.start)
        assertEquals(now.epochSecond, today.evaluatedAt)
        val past = checkNotNull(journalHabitDay(day.minusDays(1), zone, now))
        assertEquals(today.start, past.end)
        assertEquals(past.end - 1, past.evaluatedAt)
        assertEquals(now.epochSecond, journalHabitDay(day.plusDays(1), zone, now)?.evaluatedAt)
        assertNull(journalHabitDay(LocalDate.of(2011, 12, 30), ZoneId.of("Pacific/Apia"), now))
    }
}
