package org.graphdesk.android

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.util.UUID

class JournalDayBoundaryTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun shortTodayRevealsHistoryInPlaceAndHeadingsFollowScrollBothWays() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "journal-days-").toFile()
        val fixture = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = dir
        }
        val application = object : Application() {
            override fun getNoBackupFilesDir(): File = dir
        }
        val store = ViewModelStore()
        val today = LocalDate.now()
        val older = today.minusDays(4)
        try {
            val graph = AndroidGraph(fixture)
            val graphId = runBlocking {
                try {
                    val created = graph.createGraph(null, "Fixture") as GraphResult.Ok
                    val active = checkNotNull(created.value.active)
                    repeat(16) { index ->
                        check(graph.appendJournalBlock(active.sessionId, older.toString(),
                            UUID.randomUUID().toString(), "entry $index") is GraphResult.Ok)
                    }
                    active.note.graphId
                } finally { graph.close() }
            }
            val model = runBlocking(Dispatchers.Main) {
                ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(application))[NoteViewModel::class.java]
            }
            val editor = runBlocking {
                withTimeout(15000) {
                    val first = model.state.filterIsInstance<NoteScreenState.Available>().first()
                    if (first.editor == null) withContext(Dispatchers.Main) { model.openGraph(graphId) }
                    checkNotNull(model.state.filterIsInstance<NoteScreenState.Available>().first { it.editor != null }.editor)
                }
            }
            val calendar = WorkspaceCalendar.Persian
            val configuration = android.content.res.Configuration(app.resources.configuration).apply {
                setLocale(java.util.Locale.forLanguageTag("fa"))
            }
            val current = calendar.formatDay(today, configuration.locales[0])
            val prior = calendar.formatDay(older, configuration.locales[0])
            assertNotEquals(current, prior)
            compose.setContent {
                CompositionLocalProvider(
                    LocalWorkspaceCalendar provides calendar,
                    LocalConfiguration provides configuration,
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                ) {
                    MaterialTheme { Box(Modifier.height(320.dp)) { JournalScreen(editor, model) {} } }
                }
            }
            compose.onNodeWithText(current).assertIsDisplayed()
            compose.onNodeWithText(prior).assertDoesNotExist()
            val scroll = compose.onNode(hasScrollToIndexAction())
            scroll.performTouchInput { swipeUp() }
            compose.waitUntil(10000) { compose.onAllNodesWithText(prior).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(current).assertIsDisplayed()
            scroll.performScrollToNode(hasText("entry 9"))
            compose.onNodeWithText(prior).assertIsDisplayed()
            scroll.performScrollToIndex(0)
            compose.onNodeWithText(current).assertIsDisplayed()
            compose.onNodeWithText(app.getString(R.string.workspace_loading)).assertDoesNotExist()
        } finally {
            runBlocking(Dispatchers.Main) { store.clear() }
            dir.deleteRecursively()
        }
    }
}
