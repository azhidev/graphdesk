package org.graphdesk.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalPreferencesTest {
    @Test
    fun journalPresentationIsGraphScopedAndIgnoresInvalidValues() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = context.getSharedPreferences("journal_presentation", Context.MODE_PRIVATE)
        val graph = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        val custom = JournalSettings(continuous = true, relatedPages = false, trackedTime = false, scheduledHabits = true)
        try {
            assertEquals(JournalSettings(), JournalPreferences(context).read(graph))
            JournalPreferences(context).save(graph, custom)
            assertEquals(custom, JournalPreferences(context).read(graph))
            assertEquals(JournalSettings(), JournalPreferences(context).read(other))
            store.edit().putString("related:$graph", "invalid").apply()
            assertEquals(custom.copy(relatedPages = true), JournalPreferences(context).read(graph))
        } finally {
            store.edit().remove("related:$graph").remove("continuous:$graph").remove("tracked:$graph").remove("habits:$graph").apply()
        }
    }

    @Test
    fun scrollModeRoundTripsPerGraphAcrossReloadsAndGraphSwitches() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = context.getSharedPreferences("journal_presentation", Context.MODE_PRIVATE)
        val graphA = UUID.randomUUID().toString()
        val graphB = UUID.randomUUID().toString()
        fun cleanup() {
            for (graph in listOf(graphA, graphB)) {
                store.edit().remove("related:$graph").remove("continuous:$graph")
                    .remove("tracked:$graph").remove("habits:$graph").apply()
            }
        }
        try {
            val preferences = JournalPreferences(context)
            assertFalse(preferences.read(graphA).continuous)
            preferences.save(graphA, preferences.read(graphA).withScrollMode(JournalScrollMode.Continuous))
            assertTrue(JournalPreferences(context).read(graphA).continuous)
            assertEquals(JournalScrollMode.Continuous, JournalPreferences(context).read(graphA).scrollMode)
            assertEquals(JournalSettings(), JournalPreferences(context).read(graphB))

            preferences.save(graphA, JournalPreferences(context).read(graphA).withScrollMode(JournalScrollMode.DayByDay))
            assertFalse(JournalPreferences(context).read(graphA).continuous)
            assertEquals(JournalScrollMode.DayByDay, JournalPreferences(context).read(graphA).scrollMode)

            preferences.save(graphB, preferences.read(graphB).withScrollMode(JournalScrollMode.Continuous))
            assertFalse(JournalPreferences(context).read(graphA).continuous)
            assertTrue(JournalPreferences(context).read(graphB).continuous)
            store.edit().putString("continuous:$graphA", "invalid").apply()
            assertFalse(JournalPreferences(context).read(graphA).continuous)
        } finally {
            cleanup()
        }
    }
}
