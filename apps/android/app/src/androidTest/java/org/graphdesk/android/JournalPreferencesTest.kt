package org.graphdesk.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import org.junit.Assert.assertEquals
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
}
