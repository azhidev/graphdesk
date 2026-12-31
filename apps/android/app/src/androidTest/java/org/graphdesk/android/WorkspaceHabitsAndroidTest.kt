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
import java.time.Instant
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.graphdesk.ffi.MobileHabitChange
import org.graphdesk.ffi.ReportKind
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WorkspaceHabitsAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun seededEnglishLightHabitsAndHistory() = verifyHabits(Locale.US, false)

    @Test
    fun seededPersianDarkHabitsAndHistory() = verifyHabits(Locale.forLanguageTag("fa-IR"), true)

    private fun verifyHabits(locale: Locale, dark: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "olive-habits-").toFile()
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
        val positiveName = "A تمرین GraphDesk"
        val negativeName = "B مراقبت"
        val archivedName = "C Archived fixture"
        val tag = if (dark) "fa-dark" else "en-light"
        val now = Instant.now().epochSecond
        try {
            val graphId = runBlocking {
                val graph = AndroidGraph(fixture)
                try {
                    val active = checkNotNull((graph.createGraph(null, "Olive Habits fixture") as GraphResult.Ok).value.active)
                    val s = active.sessionId
                    check(graph.changeHabit(s, MobileHabitChange.Enable(true)) is GraphResult.Ok)
                    check(graph.changeHabit(s, MobileHabitChange.Create(UUID.randomUUID().toString(), positiveName, "Asia/Tehran", now - 172800, 1u, false)) is GraphResult.Ok)
                    check(graph.changeHabit(s, MobileHabitChange.Create(UUID.randomUUID().toString(), negativeName, "Asia/Tehran", now - 172800, null, false)) is GraphResult.Ok)
                    check(graph.changeHabit(s, MobileHabitChange.Create(UUID.randomUUID().toString(), archivedName, "Asia/Tehran", now - 172800, 1u, false)) is GraphResult.Ok)
                    val created = (graph.habits(s, false, null) as GraphResult.Ok).value.rows
                    val positive = created.single { it.name == positiveName }
                    val archived = created.single { it.name == archivedName }
                    check(graph.changeHabit(s, MobileHabitChange.Report(UUID.randomUUID().toString(), positive.id, ReportKind.COMPLETION, now - 60, null)) is GraphResult.Ok)
                    check(graph.changeHabit(s, MobileHabitChange.Archive(archived.id, archived.revision, true)) is GraphResult.Ok)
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
            val rows = (runBlocking { model.habits.list(session, false, null) } as GraphResult.Ok).value
            assertTrue(rows.enabled)
            assertEquals(setOf(positiveName, negativeName), rows.rows.map { it.name }.toSet())
            val positive = rows.rows.single { it.name == positiveName }
            val negative = rows.rows.single { it.name == negativeName }
            assertNotNull(positive.due)
            assertNull(negative.due)
            val archived = (runBlocking { model.habits.list(session, true, null) } as GraphResult.Ok).value.rows.single()
            assertEquals(archivedName, archived.name)
            val report = (runBlocking { model.habits.history(session, positive.id, null) } as GraphResult.Ok).value.single()
            assertEquals(ReportKind.COMPLETION, report.kind)
            assertFalse(report.voided)
            compose.setContent {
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
                                HabitsScreen(session, model.habits)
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
            val list = compose.onNodeWithTag("habits-list")
            waitFor("habits-active")
            node("habits-active").assertIsSelected().assertHeightIsAtLeast(48.dp)
            node("habits-archived").assertHeightIsAtLeast(48.dp)
            list.performScrollToNode(hasTestTag("habit-row:${negative.id}"))
            list.performScrollToIndex(0)
            compose.onNodeWithTag("habits-active").assertIsDisplayed()
            capture(app, "olive-habits-$tag-list.png")
            list.performScrollToNode(hasTestTag("habit-row:${negative.id}"))
            node("habit-state:${negative.id}").assertTextEquals(context.getString(R.string.habits_negative))
            list.performScrollToNode(hasTestTag("habit-action:${negative.id}"))
            node("habit-action:${negative.id}").assertIsEnabled().assertHeightIsAtLeast(48.dp).performClick()
            node("habit-confirm").assertIsEnabled()
            compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
            assertEquals(0, (runBlocking { model.habits.history(session, negative.id, null) } as GraphResult.Ok).value.size)
            list.performScrollToNode(hasTestTag("habit-history:${positive.id}"))
            node("habit-history:${positive.id}").assertHeightIsAtLeast(48.dp).performClick()
            waitFor("habit-detail:${positive.id}")
            val historyList = compose.onNode(hasScrollToIndexAction())
            compose.waitUntil(15_000) { node("habit-summary:${positive.id}").isDisplayed() }
            compose.waitUntil(15_000) {
                runCatching { historyList.performScrollToNode(hasTestTag("habit-report:${report.id}")) }.isSuccess
            }
            node("habit-report:${report.id}").assertExists()
            capture(app, "olive-habits-$tag-history.png")
            node("habit-back").assertHeightIsAtLeast(48.dp).performClick()
            waitFor("habits-active")
            list.performScrollToIndex(0)
            node("habits-archived").performClick()
            waitFor("habit-row:${archived.id}")
            node("habits-archived").assertIsSelected()
            node("habit-row:${positive.id}").assertDoesNotExist()
            capture(app, "olive-habits-$tag-archived.png")
            node("habits-active").performClick()
            waitFor("habits-active")
            node("habits-active").assertIsSelected()
        } finally {
            runBlocking(Dispatchers.Main) { store.clear() }
            dir.deleteRecursively()
        }
    }

    private fun capture(app: Context, name: String) {
        compose.waitForIdle()
        // The semantics can settle before the rendered Android surface or dialog transition.
        // Settle only screenshot evidence; functional assertions still use explicit conditions.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        android.os.SystemClock.sleep(350)
        instrumentation.waitForIdleSync()
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(app.filesDir, name).outputStream().use { check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        screenshot.recycle()
    }
}
