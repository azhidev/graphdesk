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
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.graphdesk.ffi.JournalDropPlacement
import org.graphdesk.ffi.JournalTaskPriority
import org.junit.Rule
import org.junit.Test

class WorkspaceJournalVisualTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun seededEnglishLightJournalAndRevealedNavigation() = verifyVisual(Locale.US, false)

    @Test
    fun seededPersianDarkJournalAndRevealedNavigation() = verifyVisual(Locale.forLanguageTag("fa-IR"), true)

    private fun verifyVisual(locale: Locale, dark: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "olive-journal-").toFile()
        val fixture = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir() = dir
        }
        val application = object : Application() {
            override fun getNoBackupFilesDir() = dir
        }
        val store = ViewModelStore()
        val calendar = if (dark) WorkspaceCalendar.Persian else WorkspaceCalendar.Gregorian
        val direction = if (dark) LayoutDirection.Rtl else LayoutDirection.Ltr
        val configuration = Configuration(app.resources.configuration).apply { setLocale(locale) }
        val context = app.createConfigurationContext(configuration)
        val day = LocalDate.now().toString()
        val note = if (dark) "یادداشت صبح" else "Morning notes"
        val child = if (dark) "مطالعه و مرور کارها" else "Read and review the plan"
        val task = if (dark) "بازبینی طرح پروژه" else "Review the project design"
        val secondTask = if (dark) "مرور یادداشت‌ها" else "Review notes"
        val tag = if (dark) "fa-dark" else "en-light"
        try {
            val graph = AndroidGraph(fixture)
            val id = runBlocking {
                try {
                    val active = checkNotNull((graph.createGraph(null, "Olive Journal fixture") as GraphResult.Ok).value.active)
                    val s = active.sessionId
                    val parentId = UUID.randomUUID().toString()
                    val childId = UUID.randomUUID().toString()
                    val taskId = UUID.randomUUID().toString()
                    check(graph.appendJournalBlock(s, day, parentId, note) is GraphResult.Ok)
                    check(graph.appendJournalBlock(s, day, childId, child) is GraphResult.Ok)
                    check(graph.moveJournalSubtrees(s, day, listOf(childId), parentId, JournalDropPlacement.INSIDE) is GraphResult.Ok)
                    check(graph.appendJournalBlock(s, day, taskId, task, todo = true) is GraphResult.Ok)
                    check(graph.setJournalTaskPriority(s, day, taskId, JournalTaskPriority.HIGH) is GraphResult.Ok)
                    check(graph.appendJournalBlock(s, day, UUID.randomUUID().toString(), secondTask, todo = true) is GraphResult.Ok)
                    active.note.graphId
                } finally { graph.close() }
            }
            val model = runBlocking(Dispatchers.Main) {
                ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(application))[NoteViewModel::class.java]
            }
            val editor = runBlocking {
                withTimeout(15_000) {
                    val first = model.state.filterIsInstance<NoteScreenState.Available>().first()
                    if (first.editor == null) withContext(Dispatchers.Main) { model.openGraph(id) }
                    checkNotNull(model.state.filterIsInstance<NoteScreenState.Available>().first { it.editor != null }.editor)
                }
            }
            val session = editor.key.sessionId
            runBlocking(Dispatchers.Main) {
                model.journal.enter(session, editor.note.graphId)
                model.journalEdits.enter(session)
            }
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
                                JournalScreen(editor, model, onOpenPage = {})
                            }
                        }
                    }
                }
            }
            compose.waitUntil(15_000) {
                model.journal.state.value?.ready == true && model.journalEdits.state.value?.ready == true &&
                    compose.onNodeWithText(note).isDisplayed()
            }
            compose.onNodeWithTag("date-card:$day").assertIsDisplayed()
            compose.onNodeWithText(note).assertIsDisplayed()
            compose.onNodeWithText(task).assertIsDisplayed()
            capture(app, "olive-journal-$tag-default.png")
            val scroll = compose.onNode(hasScrollToIndexAction())
            scroll.performTouchInput { swipeDown(startY = height * 0.35f, endY = height * 0.65f, durationMillis = 220) }
            val previous = compose.onNodeWithContentDescription(context.getString(R.string.journal_previous_day))
            compose.waitUntil(10_000) { previous.isDisplayed() }
            previous.assertIsEnabled().assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(48f))
            capture(app, "olive-journal-$tag-revealed.png")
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
