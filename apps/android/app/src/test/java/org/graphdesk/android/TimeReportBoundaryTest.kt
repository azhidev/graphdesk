package org.graphdesk.android

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

class TimeReportBoundaryTest {
    @Test
    fun boundariesUseLocalMidnightAndHandleShortLongAndSkippedDays() {
        val newYork = ZoneId.of("America/New_York")
        fun length(date: String, zone: ZoneId): Duration {
            val day = LocalDate.parse(date)
            return Duration.ofMillis(day.plusDays(1).timeReportBoundary(zone) - day.timeReportBoundary(zone))
        }
        assertEquals(Duration.ofHours(23), length("2026-03-08", newYork))
        assertEquals(Duration.ofHours(25), length("2026-11-01", newYork))
        assertEquals(Duration.ZERO, length("2011-12-30", ZoneId.of("Pacific/Apia")))
    }
}
