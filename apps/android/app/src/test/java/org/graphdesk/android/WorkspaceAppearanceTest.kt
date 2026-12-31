package org.graphdesk.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WorkspaceAppearanceTest {
    private fun preferences(
        initial: Map<String, String> = emptyMap(),
        legacyReport: Map<String, String> = emptyMap(),
    ): Pair<MapAppearanceKeyValueStore, WorkspaceAppearancePreferences> {
        val store = MapAppearanceKeyValueStore(initial)
        return store to WorkspaceAppearancePreferences(store, MapAppearanceKeyValueStore(legacyReport))
    }

    @Test
    fun languageAndThemeAreIsolatedPerGraphAndWritesKeepOtherGraphsIntact() {
        val (store, prefs) = preferences()
        val first = WorkspaceAppearance(WorkspaceLanguage.English, WorkspaceTheme.Light, WorkspaceCalendar.Gregorian)
        val second = WorkspaceAppearance(WorkspaceLanguage.Persian, WorkspaceTheme.Dark, WorkspaceCalendar.Persian)

        prefs.save("graph-a", first)
        prefs.save("graph-b", second)

        // Only language and theme are graph-scoped. The latest calendar is shared.
        val expectedA = first.copy(calendar = second.calendar)
        assertEquals(expectedA, prefs.read("graph-a"))
        assertEquals(second, prefs.read("graph-b"))
        assertEquals("Light", store.snapshot()["theme:graph-a"])
        assertEquals("Dark", store.snapshot()["theme:graph-b"])
        assertEquals("Persian", store.snapshot()["language:graph-b"])
        assertEquals(null, store.snapshot()["language"])
        assertEquals(null, store.snapshot()["theme"])

        prefs.save("graph-b", second.copy(language = WorkspaceLanguage.English))
        assertEquals(expectedA, prefs.read("graph-a"))
        assertEquals(WorkspaceLanguage.English, prefs.read("graph-b").language)
    }

    @Test
    fun legacyGlobalValuesAreFallbackDefaultsWithoutBeingOverwrittenByGraphSaves() {
        val (store, prefs) = preferences(
            initial = mapOf("language" to "English", "theme" to "Dark"),
        )
        assertEquals(WorkspaceLanguage.English, prefs.read("graph-a").language)
        assertEquals(WorkspaceTheme.Dark, prefs.read("graph-a").theme)
        assertEquals(WorkspaceLanguage.English, prefs.read().language)
        assertEquals(WorkspaceTheme.Dark, prefs.read().theme)

        prefs.save("graph-a", WorkspaceAppearance(WorkspaceLanguage.Persian, WorkspaceTheme.Light))
        assertEquals(WorkspaceLanguage.English, prefs.read("graph-b").language)
        assertEquals(WorkspaceTheme.Dark, prefs.read("graph-b").theme)
        assertEquals("English", store.snapshot()["language"])
        assertEquals("Dark", store.snapshot()["theme"])
        assertEquals(WorkspaceLanguage.Persian, prefs.read("graph-a").language)
        assertEquals(WorkspaceTheme.Light, prefs.read("graph-a").theme)
    }

    @Test
    fun nullGraphReadsAndWritesLegacyGlobals() {
        val (store, prefs) = preferences()
        prefs.save(WorkspaceAppearance(WorkspaceLanguage.Persian, WorkspaceTheme.Dark))

        assertEquals(WorkspaceLanguage.Persian, prefs.read().language)
        assertEquals(WorkspaceTheme.Dark, prefs.read(null).theme)
        assertEquals("Persian", store.snapshot()["language"])
        assertEquals("Dark", store.snapshot()["theme"])
        assertEquals(null, store.snapshot()["language:graph-a"])
        prefs.save("graph-a", WorkspaceAppearance(WorkspaceLanguage.English, WorkspaceTheme.Light))
        prefs.save(null, WorkspaceAppearance(WorkspaceLanguage.English, WorkspaceTheme.System))
        assertEquals(WorkspaceLanguage.English, prefs.read().language)
        assertEquals(WorkspaceTheme.System, prefs.read(null).theme)
        assertEquals(WorkspaceLanguage.English, prefs.read("graph-a").language)
        assertEquals(WorkspaceTheme.Light, prefs.read("graph-a").theme)
    }

    @Test
    fun calendarIsSharedAndFallsBackToLegacyTimeReport() {
        val (store, prefs) = preferences(legacyReport = mapOf("calendar" to "Persian"))
        assertEquals(WorkspaceCalendar.Persian, prefs.read("graph-a").calendar)

        val withCalendar = WorkspaceAppearance(WorkspaceLanguage.System, WorkspaceTheme.System, WorkspaceCalendar.Gregorian)
        prefs.save("graph-a", withCalendar)
        assertEquals(WorkspaceCalendar.Gregorian, prefs.read("graph-b").calendar)
        assertEquals("Gregorian", store.snapshot()["calendar"])
        assertFalse(store.snapshot().containsKey("calendar:graph-a"))

        prefs.save(null, WorkspaceAppearance(calendar = null))
        assertEquals("Language", store.snapshot()["calendar"])
        assertEquals(null, prefs.read("graph-a").calendar)
    }
}
