package org.graphdesk.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalSettingsTest {
    @Test
    fun scrollModeIsOneSymmetricChoiceAndPreservesOtherSettings() {
        val start = JournalSettings(relatedPages = false, trackedTime = false, scheduledHabits = true)
        assertFalse(start.continuous)
        assertEquals(JournalScrollMode.DayByDay, start.scrollMode)
        val continuous = start.withScrollMode(JournalScrollMode.Continuous)
        assertTrue(continuous.continuous)
        assertEquals(start.copy(continuous = true), continuous)
        assertEquals(JournalScrollMode.Continuous, continuous.scrollMode)
        val back = continuous.withScrollMode(JournalScrollMode.DayByDay)
        assertEquals(start, back)
        assertEquals(JournalScrollMode.DayByDay, back.scrollMode)
        assertEquals(listOf(JournalScrollMode.DayByDay, JournalScrollMode.Continuous), JournalScrollMode.entries)
    }
}
