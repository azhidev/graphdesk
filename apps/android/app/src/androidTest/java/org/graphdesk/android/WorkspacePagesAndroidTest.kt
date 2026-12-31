package org.graphdesk.android

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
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
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WorkspacePagesAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun pagesDefaultFilterEnglishAndExplicitCreate() = verifyPages(Locale.US, false)

    @Test
    fun pagesFilterPersianRtlAndDark() = verifyPages(Locale.forLanguageTag("fa-IR"), true)

    private fun verifyPages(locale: Locale, dark: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "olive-pages-").toFile()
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
        val ordinary = "2026-12-29"
        val day = LocalDate.of(2025, 3, 21)
        val ordinaryTitle = if (dark) "یادداشت پروژه" else "Project notes"
        val opened = AtomicReference<String?>(null)
        try {
            val graph = AndroidGraph(fixture)
            val id = runBlocking {
                try {
                    val active = checkNotNull((graph.createGraph(null, "Olive fixture") as GraphResult.Ok).value.active)
                    val s = active.sessionId
                    check(graph.createWorkspacePage(s, ordinary) is GraphResult.Ok)
                    check(graph.createWorkspacePage(s, ordinaryTitle) is GraphResult.Ok)
                    check(graph.appendJournalBlock(s, day.toString(), UUID.randomUUID().toString(), "Journal only") is GraphResult.Ok)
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
            runBlocking(Dispatchers.Main) { model.journalEdits.enter(session) }
            val catalog = (runBlocking { model.workspacePageCatalog(session, model.pagesRevision.value) } as GraphResult.Ok).value
            val journalId = catalog.single { it.page.journalDate == day.toString() }.page.id
            val journalTitle = catalog.single { it.page.id == journalId }.page.calendarTitle(calendar, locale)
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
                                WorkspacePagesScreen(session, model, onOpenPage = { opened.set(it) })
                            }
                        }
                    }
                }
            }
            val list = compose.onNode(hasScrollToIndexAction())
            compose.waitUntil(15_000) { compose.onAllNodesWithText(ordinary).fetchSemanticsNodes().isNotEmpty() || compose.onAllNodesWithText(ordinaryTitle).fetchSemanticsNodes().isNotEmpty() }
            list.performScrollToNode(hasText(ordinary))
            compose.onNodeWithText(ordinary).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.journal)).assertDoesNotExist()
            compose.onNodeWithText(journalTitle).assertDoesNotExist()
            list.performScrollToIndex(0)
            capture(app, "olive-pages-${if (dark) "fa-dark" else "en-light"}-default.png")
            val toggle = compose.onNodeWithText(context.getString(R.string.pages_include_journals))
            toggle.performClick()
            list.performScrollToNode(hasText(journalTitle))
            compose.onNodeWithText(journalTitle).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.journal)).assertIsDisplayed()
            capture(app, "olive-pages-${if (dark) "fa-dark" else "en-light"}-include.png")
            toggle.performClick()
            compose.onNodeWithText(journalTitle).assertDoesNotExist()
            if (!dark) {
                compose.onNodeWithText(context.getString(R.string.pages_new)).performClick()
                compose.onNode(hasSetTextAction() and hasText(context.getString(R.string.pages_title))).performTextInput("A new fixture page")
                compose.onNodeWithText(context.getString(R.string.pages_create)).performClick()
                compose.waitUntil(15_000) { opened.get() != null }
                val after = (runBlocking { model.workspacePageCatalog(session, model.pagesRevision.value) } as GraphResult.Ok).value
                assertEquals(after.single { it.page.title == "A new fixture page" }.page.id, opened.get())
            }
        } finally {
            runBlocking(Dispatchers.Main) { store.clear() }
            dir.deleteRecursively()
        }
    }

    private fun capture(app: Context, name: String) {
        compose.waitForIdle()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        checkNotNull(screenshot)
        File(app.filesDir, name).outputStream().use { check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        screenshot.recycle()
    }
}
