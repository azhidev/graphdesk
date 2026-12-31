package org.graphdesk.android

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun deadlineOnDayKeepsOneRowAndOnlyTodayCanBeDue() {
        val dayStart = 1_000L
        val dayEnd = 2_000L
        val deadline = 1_800L
        val deadlineOnly = journalHabitDisplay(500L, due = true, deadline = deadline,
            dayStart = dayStart, dayEnd = dayEnd, today = true)
        assertFalse(deadlineOnly.showOccurrence)
        assertFalse(deadlineOnly.occurrenceDue)
        assertEquals(deadline, deadlineOnly.deadline)

        val sharedDay = journalHabitDisplay(1_200L, due = true, deadline = deadline,
            dayStart = dayStart, dayEnd = dayEnd, today = true)
        assertTrue(sharedDay.showOccurrence)
        assertTrue(sharedDay.occurrenceDue)
        assertEquals(deadline, sharedDay.deadline)

        val past = journalHabitDisplay(1_200L, due = true, deadline = null,
            dayStart = dayStart, dayEnd = dayEnd, today = false)
        assertTrue(past.showOccurrence)
        assertFalse(past.occurrenceDue)
        assertNull(past.deadline)

        val outsideDeadline = journalHabitDisplay(1_200L, due = true, deadline = 2_500L,
            dayStart = dayStart, dayEnd = dayEnd, today = true)
        assertTrue(outsideDeadline.showOccurrence)
        assertTrue(outsideDeadline.occurrenceDue)
        assertNull(outsideDeadline.deadline)
    }
}
