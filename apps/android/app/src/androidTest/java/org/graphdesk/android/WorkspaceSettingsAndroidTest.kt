package org.graphdesk.android

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WorkspaceSettingsAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test fun englishLightWorkspaceSettings() = verify(false)
    @Test fun persianDarkWorkspaceSettings() = verify(true)

    private fun verify(persian: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "olive-shell-").toFile()
        val fixture = object : ContextWrapper(app) { override fun getNoBackupFilesDir() = dir }
        val application = object : Application() { override fun getNoBackupFilesDir() = dir }
        val store = ViewModelStore()
        val name = "Olive A تمرین GraphDesk"
        val otherName = "Olive B fixture"
        val tag = if (persian) "fa-dark" else "en-light"
        val initial = WorkspaceAppearance(
            language = if (persian) WorkspaceLanguage.Persian else WorkspaceLanguage.English,
            theme = if (persian) WorkspaceTheme.Dark else WorkspaceTheme.Light,
            calendar = if (persian) WorkspaceCalendar.Gregorian else WorkspaceCalendar.Persian,
        )
        val preferences = WorkspaceAppearancePreferences(MapAppearanceKeyValueStore(), MapAppearanceKeyValueStore())
        try {
            val (firstId, secondId) = runBlocking {
                val graph = AndroidGraph(fixture)
                try {
                    val first = checkNotNull((graph.createGraph(null, name) as GraphResult.Ok).value.active)
                    val second = checkNotNull((graph.createGraph(first.sessionId, otherName) as GraphResult.Ok).value.active)
                    check(graph.openGraph(second.sessionId, first.note.graphId) is GraphResult.Ok)
                    first.note.graphId to second.note.graphId
                } finally { graph.close() }
            }
            preferences.save(null, initial)
            val model = runBlocking(Dispatchers.Main) {
                ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(application))[NoteViewModel::class.java]
            }
            val editor = runBlocking {
                withTimeout(15_000) {
                    val first = model.state.filterIsInstance<NoteScreenState.Available>().first()
                    if (first.editor?.note?.graphId != firstId) withContext(Dispatchers.Main) { model.openGraph(firstId) }
                    checkNotNull(model.state.filterIsInstance<NoteScreenState.Available>()
                        .first { it.editor?.note?.graphId == firstId && !it.changingGraph }.editor)
                }
            }
            val session = editor.key.sessionId
            val original = (runBlocking { model.dailyTemplate(session) } as GraphResult.Ok).value
            assertFalse(original.enabled)
            val compactByGraph = mutableMapOf<String, Boolean>()
            compose.setContent {
                val state by model.state.collectAsStateWithLifecycle()
                val tracking by model.timeTracking.state.collectAsStateWithLifecycle()
                val available = state as? NoteScreenState.Available
                val current = available?.editor
                if (available != null && current != null) {
                    val graphId = current.note.graphId.value
                    var appearance by remember(graphId) { mutableStateOf(preferences.read(graphId)) }
                    var compact by remember(graphId) { mutableStateOf(compactByGraph[graphId] ?: false) }
                    val locale = Locale.forLanguageTag(checkNotNull(appearance.language.tag))
                    val config = Configuration(app.resources.configuration).apply { setLocale(locale) }
                    val context = app.createConfigurationContext(config)
                    val rtl = locale.language == "fa"
                    val dark = appearance.theme == WorkspaceTheme.Dark
                    CompositionLocalProvider(
                        LocalContext provides context, LocalResources provides context.resources,
                        LocalConfiguration provides config,
                        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                        LocalWorkspaceCalendar provides workspaceCalendar(appearance.calendar, locale),
                        LocalPersianUi provides rtl, LocalJournalColors provides journalColors(dark),
                    ) {
                        MaterialTheme(colorScheme = workspaceColors(dark), typography = workspaceTypographyFor(rtl)) {
                            key(current.key.sessionId.value, graphId) {
                                GraphWorkspace(available, current, tracking, model, compact,
                                    onCompactChange = { compact = it; compactByGraph[graphId] = it },
                                    appearance = appearance,
                                    onAppearanceChange = { appearance = it; preferences.save(graphId, it) },
                                    onDisplaySettings = null)
                            }
                        }
                    }
                }
            }
            fun node(tag: String) = compose.onNodeWithTag(tag)
            fun waitFor(tag: String) {
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
                }
            }
            fun waitEnabled(tag: String) {
                compose.waitUntil(20_000) {
                    compose.onAllNodes(hasTestTag(tag) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
                }
            }
            fun openSettings() {
                waitEnabled("workspace-settings-open")
                node("workspace-settings-open").assertHeightIsAtLeast(48.dp).performClick()
                waitFor("workspace-settings")
            }
            fun choose(tag: String) = node(tag).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
            waitEnabled("workspace-settings-open")
            node("workspace-tab-Journal").assertIsSelected()
            node("workspace-tab-Pages").assertHeightIsAtLeast(48.dp).performClick()
            node("workspace-tab-Pages").assertIsSelected()
            openSettings()
            node("workspace-tab-Pages").assertDoesNotExist()
            capture(app, "olive-settings-$tag-appearance.png")
            val initialCalendar = checkNotNull(initial.calendar)
            node("settings-calendar-${initialCalendar.name}").performScrollTo().assertIsSelected()
            val alternate = if (persian) WorkspaceLanguage.English else WorkspaceLanguage.Persian
            choose("settings-language-${alternate.name}")
            node("settings-calendar-${initialCalendar.name}").performScrollTo().assertIsSelected()
            compose.runOnIdle {
                assertEquals(initialCalendar, preferences.read(firstId.value).calendar)
                assertEquals(alternate, preferences.read(firstId.value).language)
                assertEquals(initial.language, preferences.read(secondId.value).language)
            }
            choose("settings-language-${initial.language.name}")
            choose("settings-compact")
            node("settings-compact").assertIsOn()
            compose.runOnIdle { assertEquals(true, compactByGraph[firstId.value]); assertNull(compactByGraph[secondId.value]) }
            choose("settings-template")
            waitFor("daily-template-enabled")
            node("daily-template-enabled").assertIsOff()
            capture(app, "olive-settings-$tag-template.png")
            node("daily-template-enabled").performClick().assertIsOn()
            node("workspace-back").performClick()
            waitFor("daily-template-discard")
            node("daily-template-discard").performClick()
            waitFor("workspace-settings")
            assertEquals(original, (runBlocking { model.dailyTemplate(session) } as GraphResult.Ok).value)
            choose("settings-graphs")
            waitFor("workspace-graphs")
            capture(app, "olive-settings-$tag-graphs.png")
            node("workspace-back").performClick()
            waitFor("workspace-settings")
            node("workspace-back").performClick()
            waitFor("workspace-tab-Pages")
            node("workspace-tab-Pages").assertIsSelected()
            capture(app, "olive-settings-$tag-shell.png")
            // A dirty note must disable navigation to Settings; do not save it.
            compose.runOnIdle { model.edit(editor.key, TextFieldValue("unsaved fixture only")) }
            node("workspace-settings-open").assertIsNotEnabled()
            assertTrue((model.state.value as NoteScreenState.Available).editor!!.dirty)
        } finally {
            runBlocking(Dispatchers.Main) { store.clear() }
            dir.deleteRecursively()
        }
    }

    private fun capture(app: Context, name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        android.os.SystemClock.sleep(350)
        instrumentation.waitForIdleSync()
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(app.filesDir, name).outputStream().use { check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        screenshot.recycle()
    }
}
