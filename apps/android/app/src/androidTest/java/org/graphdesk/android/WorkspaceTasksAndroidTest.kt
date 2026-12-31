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
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.graphdesk.ffi.JournalDropPlacement
import org.graphdesk.ffi.JournalTaskPriority
import org.graphdesk.ffi.TaskPriorityFilter
import org.graphdesk.ffi.TaskQuery
import org.graphdesk.ffi.TaskStatusFilter
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WorkspaceTasksAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun seededEnglishLightJalaliTasksAndFilters() = verifyTasks(Locale.US, false, WorkspaceCalendar.Persian)

    @Test
    fun seededPersianDarkGregorianTasksAndFilters() = verifyTasks(Locale.forLanguageTag("fa-IR"), true, WorkspaceCalendar.Gregorian)

    private fun verifyTasks(locale: Locale, dark: Boolean, calendar: WorkspaceCalendar) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "olive-tasks-").toFile()
        val fixture = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir() = dir
        }
        val application = object : Application() {
            override fun getNoBackupFilesDir() = dir
        }
        val store = ViewModelStore()
        val direction = if (dark) LayoutDirection.Rtl else LayoutDirection.Ltr
        val configuration = Configuration(app.resources.configuration).apply { setLocale(locale) }
        val context = app.createConfigurationContext(configuration)
        val day = LocalDate.of(2026, 12, 22)
        val days = (0..4).map { day.minusDays(it.toLong()).toString() }
        val ids = List(5) { UUID.randomUUID().toString() }
        val parent = UUID.randomUUID().toString()
        val titles = listOf("بازبینی GraphDesk", "بازبینی GraphDesk", "Test Android", "بدون اولویت", "Completed")
        val tag = if (dark) "fa-dark" else "en-light"
        val opened = AtomicReference<Pair<String, String>?>(null)
        try {
            val graphId = runBlocking {
                val graph = AndroidGraph(fixture)
                try {
                    val active = checkNotNull((graph.createGraph(null, "Olive Tasks fixture") as GraphResult.Ok).value.active)
                    val s = active.sessionId
                    check(graph.appendJournalBlock(s, days[0], parent, "Project / پروژه") is GraphResult.Ok)
                    for (i in ids.indices) {
                        check(graph.appendJournalBlock(s, days[i], ids[i], titles[i], todo = true) is GraphResult.Ok)
                    }
                    check(graph.moveJournalSubtrees(s, days[0], listOf(ids[0]), parent, JournalDropPlacement.INSIDE) is GraphResult.Ok)
                    for ((i, priority) in listOf(JournalTaskPriority.HIGH, JournalTaskPriority.MEDIUM, JournalTaskPriority.LOW).withIndex()) {
                        check(graph.setJournalTaskPriority(s, days[i], ids[i], priority) is GraphResult.Ok)
                    }
                    check(graph.changeJournalTaskStatusWithDateTracked(s, days[4], ids[4], "todo", "done", day.toString()) is GraphResult.Ok)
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
            runBlocking(Dispatchers.Main) { model.journalEdits.enter(session) }
            val all = (runBlocking {
                model.workspaceTasks(session, TaskQuery(TaskStatusFilter.ALL, TaskPriorityFilter.ANY, null, 50u, null))
            } as GraphResult.Ok).value.items
            assertEquals(ids, all.map { it.id.value })
            assertEquals(days, all.map { it.effectiveDate })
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
                                TasksScreen(session, model, onOpenBlock = { page, block -> opened.set(page to block) })
                            }
                        }
                    }
                }
            }
            val list = compose.onNode(hasScrollToIndexAction())
            fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
            fun waitForRow(id: String) {
                compose.waitUntil(15_000) {
                    model.journalEdits.state.value?.ready == true &&
                        compose.onAllNodesWithTag("task-row:$id", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                }
            }
            fun filter(kind: String, key: String, id: String) {
                list.performScrollToIndex(0)
                val choice = node("tasks-$kind:$key")
                compose.waitUntil(15_000) { runCatching { choice.assertIsEnabled() }.isSuccess }
                choice.assertHeightIsAtLeast(48.dp).performClick()
                waitForRow(id)
                choice.assertIsSelected()
            }
            waitForRow(ids[0])
            node("tasks-status:OPEN").assertIsSelected()
            node("tasks-priority:ANY").assertIsSelected()
            compose.onNodeWithText(calendar.formatDay(day, locale, "yMMMd")).assertExists()
            capture(app, "olive-tasks-$tag-default.png")
            filter("priority", "A", ids[0])
            node("task-row:${ids[1]}").assertDoesNotExist()
            list.performScrollToNode(hasTestTag("task-source:${ids[0]}"))
            node("task-source:${ids[0]}").assertHeightIsAtLeast(48.dp).performClick()
            compose.waitUntil(5_000) { opened.get() != null }
            assertEquals(all[0].pageId.value to ids[0], opened.get())
            capture(app, "olive-tasks-$tag-priority.png")
            filter("priority", "B", ids[1])
            node("task-row:${ids[0]}").assertDoesNotExist()
            filter("priority", "C", ids[2])
            filter("priority", "UNSET", ids[3])
            filter("status", "COMPLETED", ids[4])
            node("task-row:${ids[3]}").assertDoesNotExist()
            filter("status", "ALL", ids[3])
            list.performScrollToNode(hasTestTag("task-row:${ids[4]}"))
            node("task-row:${ids[4]}").assertExists()
            list.performScrollToIndex(0)
            filter("priority", "ANY", ids[0])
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
