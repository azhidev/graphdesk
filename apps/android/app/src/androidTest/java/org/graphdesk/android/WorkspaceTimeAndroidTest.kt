package org.graphdesk.android

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.first
import org.graphdesk.ffi.TimeTrackingChange
import org.graphdesk.ffi.TimeTrackingSnapshot
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WorkspaceTimeAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun seededEnglishLightTimeHistoryAndReport() = verifyTime(Locale.US, false)

    @Test
    fun seededPersianDarkTimeHistoryAndReport() = verifyTime(Locale.forLanguageTag("fa-IR"), true)

    private fun verifyTime(locale: Locale, dark: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "olive-time-").toFile()
        val fixture = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir() = dir
        }
        val application = object : Application() {
            override fun getNoBackupFilesDir() = dir
        }
        val store = ViewModelStore()
        val direction = if (dark) LayoutDirection.Rtl else LayoutDirection.Ltr
        val calendar = if (dark) WorkspaceCalendar.Persian else WorkspaceCalendar.Gregorian
        val configuration = Configuration(app.resources.configuration).apply { setLocale(locale) }
        val context = app.createConfigurationContext(configuration)
        val nameA = "A تمرین GraphDesk"
        val nameB = "B مطالعه"
        val nameC = "C Writing"
        val tag = if (dark) "fa-dark" else "en-light"
        val now = System.currentTimeMillis()
        try {
            val graphId = runBlocking {
                val graph = AndroidGraph(fixture)
                try {
                    val active = checkNotNull((graph.createGraph(null, "Olive Time fixture") as GraphResult.Ok).value.active)
                    val s = active.sessionId
                    suspend fun change(value: TimeTrackingChange): TimeTrackingSnapshot =
                        (graph.writeTimeTracking(s, TimeTrackingRequest(UUID.randomUUID().toString(), value)) as GraphResult.Ok).value
                    change(TimeTrackingChange.AddActivity(nameA))
                    change(TimeTrackingChange.AddActivity(nameB))
                    val activities = change(TimeTrackingChange.AddActivity(nameC)).activities
                    val a = activities.single { it.name == nameA }.id
                    val b = activities.single { it.name == nameB }.id
                    val c = activities.single { it.name == nameC }.id
                    change(TimeTrackingChange.AddInterval(c, now - 14_400_000, now - 10_800_000))
                    change(TimeTrackingChange.StartAt(a, now - 7_200_000))
                    val running = change(TimeTrackingChange.StartAt(b, now - 3_600_000))
                    assertEquals(setOf(a, b), running.running.map { it.activityId }.toSet())
                    active.note.graphId
                } finally { graph.close() }
            }
            val model = runBlocking(Dispatchers.Main) {
                ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(application))[NoteViewModel::class.java]
            }
            val editor = runBlocking {
                withTimeout(15_000) {
                    val first = model.state.filterIsInstance<NoteScreenState.Available>().first()
                    if (first.editor == null) withContext(Dispatchers.Main) { model.openGraph(graphId) }
                    checkNotNull(model.state.filterIsInstance<NoteScreenState.Available>().first { it.editor != null }.editor)
                }
            }
            val session = editor.key.sessionId
            val controller = model.timeTracking
            runBlocking(Dispatchers.Main) { controller.enter(session, ZoneId.systemDefault()) }
            val initial = runBlocking {
                withTimeout(15_000) { controller.state.filterNotNull().first { it.canAct } }
            }
            val snapshot = checkNotNull(initial.snapshot)
            val a = snapshot.activities.single { it.name == nameA }.id
            val b = snapshot.activities.single { it.name == nameB }.id
            val c = snapshot.activities.single { it.name == nameC }.id
            val originalHistory = snapshot.history.single { it.activityId == c }
            val aInterval = snapshot.running.single { it.activityId == a }
            val bInterval = snapshot.running.single { it.activityId == b }
            compose.setContent {
                val current by controller.state.collectAsStateWithLifecycle()
                CompositionLocalProvider(
                    LocalContext provides context,
                    LocalResources provides context.resources,
                    LocalConfiguration provides configuration,
                    LocalLayoutDirection provides direction,
                    LocalWorkspaceCalendar provides calendar,
                    LocalPersianUi provides dark,
                    LocalJournalColors provides journalColors(dark),
                ) {
                    MaterialTheme(colorScheme = workspaceColors(dark), typography = workspaceTypographyFor(dark)) {
                        Surface(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                                current?.let { state -> TimeTrackingScreen(state, controller, onBack = {}) }
                            }
                        }
                    }
                }
            }
            fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
            fun waitFor(tag: String) {
                compose.waitUntil(15_000) {
                    compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                }
            }
            val overview = compose.onNodeWithTag("time-overview")
            waitFor("time-tab-overview")
            node("time-tab-overview").assertIsSelected().assertHeightIsAtLeast(48.dp)
            overview.performScrollToNode(hasTestTag("time-running:$a"))
            overview.performScrollToIndex(0)
            capture(app, "olive-time-$tag-overview.png")
            overview.performScrollToNode(hasTestTag("time-end:$b-choose"))
            node("time-end:$b-choose").assertIsEnabled().assertHeightIsAtLeast(48.dp).performClick()
            waitFor("time-manual-dialog")
            node("time-manual-save").assertIsEnabled()
            capture(app, "olive-time-$tag-manual.png")
            node("time-manual-cancel").performClick()
            compose.waitUntil(15_000) { controller.state.value?.draft == null }
            assertEquals(setOf(aInterval.id, bInterval.id), controller.state.value?.snapshot?.running?.map { it.id }?.toSet())
            overview.performScrollToNode(hasTestTag("time-end:$a"))
            node("time-end:$a").assertIsEnabled().assertHeightIsAtLeast(48.dp).performClick()
            compose.waitUntil(15_000) {
                val current = controller.state.value
                current?.canAct == true && current.snapshot?.running?.map { it.id } == listOf(bInterval.id)
            }
            assertTrue(checkNotNull(controller.state.value?.snapshot).history.any { it.id == aInterval.id && it.endMs != null })
            overview.performScrollToIndex(0)
            node("time-tab-history").assertHeightIsAtLeast(48.dp).performClick()
            waitFor("time-history")
            val history = compose.onNodeWithTag("time-history")
            history.performScrollToNode(hasTestTag("time-history-row:${originalHistory.id}"))
            node("time-history-row:${originalHistory.id}").assertExists()
            capture(app, "olive-time-$tag-history.png")
            history.performScrollToIndex(0)
            node("time-tab-overview").performClick()
            waitFor("time-overview")
            overview.performScrollToIndex(0)
            node("time-open-report").performClick()
            waitFor("time-report")
            val report = compose.onNodeWithTag("time-report")
            compose.waitUntil(15_000) {
                runCatching { report.performScrollToNode(hasTestTag("time-report-completed")) }.isSuccess
            }
            node("time-report-completed").assertExists()
            report.performScrollToNode(hasTestTag("time-report-chart"))
            node("time-report-chart").assertExists()
            capture(app, "olive-time-$tag-report.png")
            report.performScrollToIndex(0)
            node("time-report-back").assertHeightIsAtLeast(48.dp).performClick()
            waitFor("time-overview")
        } finally {
            runBlocking(Dispatchers.Main) { store.clear() }
            dir.deleteRecursively()
        }
    }

    private fun capture(app: Context, name: String) {
        compose.waitForIdle()
        val screenshot = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        File(app.filesDir, name).outputStream().use { check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        screenshot.recycle()
    }
}
