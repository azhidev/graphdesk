package org.graphdesk.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class TimePickerTimeTest {
    @Test
    fun numericClockAcceptsLocalizedDigitsAndRejectsOutOfRangeValues() {
        assertEquals(23, parseClockPart("۲۳", 23))
        assertEquals(59, parseClockPart("٥٩", 59))
        assertEquals(0, parseClockPart("00", 23))
        assertNull(parseClockPart("24", 23))
        assertNull(parseClockPart("۶۰", 59))
        assertNull(parseClockPart("-1", 23))
        assertNull(parseClockPart("", 59))
    }

    @Test
    fun applyingTheSameClockMinuteKeepsSecondsAndMilliseconds() {
        val original = LocalTime.parse("23:48:17.125")

        assertEquals(original, original.withClockMinute(23, 48))
        assertEquals(LocalTime.MIDNIGHT, original.withClockMinute(0, 0))
        assertEquals("23:48:17.125", original.clockLabel())
    }
}
