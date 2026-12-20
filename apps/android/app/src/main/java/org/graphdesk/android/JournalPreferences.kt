package org.graphdesk.android

import android.content.Context

internal enum class JournalScrollMode(val continuous: Boolean) {
    DayByDay(false),
    Continuous(true),
}

internal data class JournalSettings(
    val continuous: Boolean = false,
    val relatedPages: Boolean = true,
    val trackedTime: Boolean = true,
    val scheduledHabits: Boolean = false,
) {
    val scrollMode: JournalScrollMode
        get() = if (continuous) JournalScrollMode.Continuous else JournalScrollMode.DayByDay

    fun withScrollMode(mode: JournalScrollMode): JournalSettings = copy(continuous = mode.continuous)
}

/** Local UI preferences, keyed by stable graph identity (never by session or path). */
internal class JournalPreferences(context: Context) {
    private val store = context.getSharedPreferences("journal_presentation", Context.MODE_PRIVATE)

    fun read(graph: String): JournalSettings {
        val values = store.all
        return JournalSettings(
            continuous = values["continuous:$graph"] as? Boolean ?: false,
            relatedPages = values["related:$graph"] as? Boolean ?: true,
            trackedTime = values["tracked:$graph"] as? Boolean ?: true,
            scheduledHabits = values["habits:$graph"] as? Boolean ?: false,
        )
    }

    fun save(graph: String, settings: JournalSettings) {
        store.edit()
            .putBoolean("continuous:$graph", settings.continuous)
            .putBoolean("related:$graph", settings.relatedPages)
            .putBoolean("tracked:$graph", settings.trackedTime)
            .putBoolean("habits:$graph", settings.scheduledHabits)
            .apply()
    }
}
