package org.graphdesk.android

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import java.util.UUID

class JournalDayBoundaryTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.now()
    private val calendar = WorkspaceCalendar.Persian
    private val locale = Locale.forLanguageTag("fa")

    @Test
    fun shortTodayRevealsHistoryInPlaceAndHeadingsFollowScrollBothWays() {
        val older = today.minusDays(4)
        val entries = (0..15).map { older to "entry $it" } +
            (1L..7L).filterNot { it == 4L }.map { today.minusDays(it) to "short $it" }
        withJournal(entries) { height ->
            val current = heading(today)
            val prior = heading(older)
            current.assertIsDisplayed()
            assertTrue(dayIndex(today.minusDays(1)) < 0)
            val scroll = compose.onNode(hasScrollToIndexAction())
            val footer = compose.onNodeWithTag("day-end:$today", useUnmergedTree = true)
            assertTrue(footer.getUnclippedBoundsInRoot().bottom >= scroll.getUnclippedBoundsInRoot().bottom - 1.dp)
            compose.runOnIdle { height.value = 240.dp }
            assertTrue(footer.getUnclippedBoundsInRoot().bottom >= scroll.getUnclippedBoundsInRoot().bottom - 1.dp)
            compose.runOnIdle { height.value = 320.dp }
            scroll.performTouchInput { swipeUp() }
            compose.waitUntil(10000) { dayIndex(today.minusDays(1)) >= 0 }
            revealThrough(older)
            scroll.performScrollToNode(hasText("entry 9"))
            prior.assertIsDisplayed()
            scroll.performScrollToNode(hasText("entry 15"))
            repeat(3) { scroll.performTouchInput { swipeUp(durationMillis = 100) } }
            scroll.performTouchInput { swipeDown(durationMillis = 100) }
            revealThrough(today.minusDays(6))
            scroll.performScrollToNode(hasText("short 6"))
            scroll.performScrollToNode(hasText("entry 9"))
            prior.assertIsDisplayed()
            scroll.performScrollToIndex(0)
            current.assertIsDisplayed()
        }
    }

    @Test
    fun emptyTodayActionsOpenEditorAndHistoryAndCalendarNoteJoinsFeedInOrder() {
        val newer = today.minusDays(1)
        val missing = today.minusDays(2)
        val older = today.minusDays(3)
        val blank = today.minusDays(4)
        val firstNote = { compose.onNodeWithText(label(R.string.journal_first_note)) }
        val previous = { compose.onNodeWithText(label(R.string.journal_previous_days)) }
        withJournal(listOf(newer to "newer", older to "older"), blank) {
            heading(today).assertIsDisplayed()
            assertTrue(dayIndex(newer) < 0)
            compose.waitUntil(10000) { firstNote().isDisplayed() }
            firstNote().assertIsDisplayed()
            previous().assertIsDisplayed()
            firstNote().performClick()
            compose.onNode(hasSetTextAction()).assertIsDisplayed()
            previous().performClick()
            compose.waitUntil(10000) { heading(newer).isDisplayed() }
            heading(newer).assertIsDisplayed()

            val scroll = compose.onNode(hasScrollToIndexAction())
            revealThrough(older)
            scroll.performScrollToNode(hasText("older"))
            assertTrue(dayIndex(missing) < 0)
            assertTrue(dayIndex(blank) < 0)
            scroll.performScrollToIndex(0)

            heading(today).performClick()
            val month = TimeReportMonth.containing(today, calendar, ZoneOffset.UTC)
            if (missing < month.first) {
                compose.onNodeWithContentDescription(label(R.string.time_report_previous_month)).performClick()
            }
            compose.onNodeWithContentDescription(calendar.formatDay(missing, locale)).performClick()
            heading(missing).assertIsDisplayed()
            compose.waitUntil(10000) { firstNote().isDisplayed() }
            firstNote().performClick()
            compose.onNode(hasSetTextAction()).performTextInput("یادداشت قدیمی")

            // Navigate away directly; the return to Today must include the completed autosave.
            heading(missing).performClick()
            compose.onNodeWithText(label(R.string.journal_today)).performClick()
            heading(today).assertIsDisplayed()
            previous().assertIsDisplayed().performClick()
            compose.waitUntil(10000) { heading(newer).isDisplayed() }
            heading(newer).assertIsDisplayed()

            val feed = compose.onNode(hasScrollToIndexAction())
            // Current position starts at the newer entry. Seeing the saved day before the older
            // entry verifies the insertion order using the actual feed, with its stable day keys.
            revealThrough(older)
            val savedIndex = dayIndex(missing)
            assertTrue(savedIndex >= 0 && dayIndex(newer) in 0 until savedIndex)
            assertTrue(savedIndex < dayIndex(older))
            feed.performScrollToNode(hasText("یادداشت قدیمی"))
            heading(missing).assertIsDisplayed()
        }
    }

    private fun revealThrough(day: LocalDate) {
        val feed = compose.onNode(hasScrollToIndexAction())
        repeat(20) {
            if (dayIndex(day) >= 0) return
            feed.performTouchInput { swipeUp(durationMillis = 150) }
        }
        assertTrue("Expected to reach $day", dayIndex(day) >= 0)
    }

    private fun heading(day: LocalDate) = compose.onNodeWithText(calendar.formatDay(day, locale))

    private fun label(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun dayIndex(day: LocalDate): Int {
        val feed = compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
        return feed.config[SemanticsProperties.IndexForKey]("heading:$day")
    }

    private fun withJournal(
        entries: List<Pair<LocalDate, String>>,
        blank: LocalDate? = null,
        test: (MutableState<Dp>) -> Unit,
    ) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "journal-days-").toFile()
        val fixture = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir() = dir
        }
        val application = object : Application() {
            override fun getNoBackupFilesDir() = dir
        }
        val store = ViewModelStore()
        try {
            val graph = AndroidGraph(fixture)
            val graphId = runBlocking {
                try {
                    val created = graph.createGraph(null, "Fixture") as GraphResult.Ok
                    val active = checkNotNull(created.value.active)
                    for ((day, text) in entries) {
                        check(graph.appendJournalBlock(active.sessionId, day.toString(),
                            UUID.randomUUID().toString(), text) is GraphResult.Ok)
                    }
                    if (blank != null) {
                        check(graph.startJournalLine(active.sessionId, blank.toString(),
                            UUID.randomUUID().toString()) is GraphResult.Ok)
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
            val configuration = android.content.res.Configuration(app.resources.configuration).apply {
                setLocale(this@JournalDayBoundaryTest.locale)
            }
            val height = mutableStateOf(320.dp)
            compose.setContent {
                CompositionLocalProvider(
                    LocalWorkspaceCalendar provides calendar,
                    LocalConfiguration provides configuration,
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                ) {
                    MaterialTheme { Box(Modifier.height(height.value)) { JournalScreen(editor, model) {} } }
                }
            }
            test(height)
            compose.onNodeWithText(label(R.string.workspace_loading)).assertDoesNotExist()
        } finally {
            runBlocking(Dispatchers.Main) { store.clear() }
            dir.deleteRecursively()
        }
    }
}
