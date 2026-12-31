package org.graphdesk.android

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.view.ViewConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import java.time.Duration
import org.graphdesk.ffi.TimeTrackingChange
import org.graphdesk.ffi.JournalDropPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class JournalDayBoundaryTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.now()
    private val calendar = WorkspaceCalendar.Persian
    private val locale = Locale.forLanguageTag("fa")

    @Test
    fun todayPlusTapReturnsToTodayAndLongPressAddsTodoWithoutLeavingYesterday() {
        val yesterday = today.minusDays(1)
        withJournal((1..16).map { yesterday to "Yesterday $it" }) { _, model, session ->
            compose.runOnIdle {
                val editor = checkNotNull((model.state.value as NoteScreenState.Available).editor)
                model.journal.enter(session, editor.note.graphId)
                model.journalEdits.enter(session)
            }
            compose.waitUntil(10_000) { model.journal.state.value?.ready == true }
            val shortcut = compose.onNodeWithText(label(R.string.capture_today))
            shortcut.assertDoesNotExist()
            revealThrough(yesterday)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Yesterday 10"))
            compose.waitUntil(10_000) { shortcut.isDisplayed() }
            val node = shortcut.fetchSemanticsNode()
            assertEquals(label(R.string.capture_today_action), node.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals(label(R.string.capture_todo_action), node.config.getOrNull(SemanticsActions.OnLongClick)?.label)

            // Tap returns to today without opening capture or creating a today page.
            shortcut.performClick()
            compose.waitUntil(10_000) { heading(today).isDisplayed() && !heading(yesterday).isDisplayed() }
            compose.waitForIdle()
            val returnedPosition = compose.onNode(hasScrollToIndexAction())
                .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue("Today+ must return to Today position 0, was $returnedPosition", returnedPosition <= 0.5f)
            listOf(
                R.string.journal_calendar,
                R.string.journal_filters,
                R.string.journal_settings,
            ).forEach {
                compose.onNodeWithContentDescription(label(it)).assertDoesNotExist()
            }
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
            assertNull(model.journal.state.value?.draft)
            assertTrue(model.journal.state.value?.loadedDrafts.isNullOrEmpty())
            assertNull((runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value)

            // Long press from an older day opens a Todo capture for today and keeps the reading position.
            revealThrough(yesterday)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Yesterday 10"))
            compose.waitUntil(10_000) { shortcut.isDisplayed() }
            val readingTop = compose.onNodeWithText("Yesterday 10").getUnclippedBoundsInRoot().top
            val headingTop = heading(yesterday).getUnclippedBoundsInRoot().top
            shortcut.performTouchInput { longClick(durationMillis = ViewConfiguration.getLongPressTimeout() + 100L) }
            compose.waitUntil(10_000) { compose.onNodeWithText(label(R.string.capture_todo_title)).isDisplayed() }
            compose.onNode(hasSetTextAction()).performTextInput("Quick وظیفه")
            compose.waitUntil(10_000) { model.journal.state.value?.draft?.canAdd == true }
            compose.onNodeWithText(label(R.string.journal_add)).performClick()
            compose.waitUntil(10_000) { model.journal.state.value?.lastAddedId != null }
            assertTrue(model.journal.state.value?.lastAddedTodo == true)
            val saved = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value!!
            val block = saved.blocks.single()
            assertEquals("Quick وظیفه", block.content)
            assertEquals("todo", block.taskStatus)

            compose.waitUntil(10_000) { compose.onNodeWithText(label(R.string.capture_view)).isDisplayed() }
            val receipt = localizedContext(locale).getString(
                R.string.capture_todo_added, calendar.formatDay(today, locale),
            )
            compose.onNodeWithText(receipt).assertIsDisplayed()
            heading(yesterday).assertIsDisplayed()
            assertTrue(abs((compose.onNodeWithText("Yesterday 10").getUnclippedBoundsInRoot().top - readingTop).value) <= 1f)
            assertTrue(abs((heading(yesterday).getUnclippedBoundsInRoot().top - headingTop).value) <= 1f)

            compose.onNodeWithText(label(R.string.capture_view)).performClick()
            compose.waitUntil(10_000) { heading(today).isDisplayed() }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Quick وظیفه").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Quick وظیفه").assertIsDisplayed()
        }
    }

    @Test
    fun todayPlusExposesEnglishTapAndTodoAlternativesInLtr() {
        val english = Locale.US
        val yesterday = today.minusDays(1)
        withJournal(
            (1..16).map { yesterday to "Yesterday $it" },
            locale = english,
            calendar = WorkspaceCalendar.Gregorian,
            direction = LayoutDirection.Ltr,
        ) { _, model, session ->
            compose.runOnIdle {
                val editor = checkNotNull((model.state.value as NoteScreenState.Available).editor)
                model.journal.enter(session, editor.note.graphId)
                model.journalEdits.enter(session)
            }
            compose.waitUntil(10_000) { model.journal.state.value?.ready == true }
            val shortcut = compose.onNodeWithText(label(R.string.capture_today, english))
            revealThrough(yesterday)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Yesterday 10"))
            compose.waitUntil(10_000) { shortcut.isDisplayed() }
            val node = shortcut.fetchSemanticsNode()
            assertEquals(label(R.string.capture_today_action, english), node.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals(label(R.string.capture_todo_action, english), node.config.getOrNull(SemanticsActions.OnLongClick)?.label)

            shortcut.performSemanticsAction(SemanticsActions.OnClick)
            compose.waitUntil(10_000) { heading(today).isDisplayed() && !heading(yesterday).isDisplayed() }
            assertNull((runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value)
            compose.onNode(hasSetTextAction()).assertDoesNotExist()

            revealThrough(yesterday)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Yesterday 10"))
            compose.waitUntil(10_000) { shortcut.isDisplayed() }
            shortcut.performSemanticsAction(SemanticsActions.OnLongClick)
            compose.waitUntil(10_000) {
                compose.onNodeWithText(label(R.string.capture_todo_title, english)).isDisplayed()
            }
            compose.onNode(hasSetTextAction()).performTextInput("Ship regression")
            compose.waitUntil(10_000) { model.journal.state.value?.draft?.canAdd == true }
            compose.onNodeWithText(label(R.string.journal_add, english)).performClick()
            compose.waitUntil(10_000) { model.journal.state.value?.lastAddedId != null }
            assertTrue(model.journal.state.value?.lastAddedTodo == true)
            val block = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok)
                .value!!.blocks.single()
            assertEquals("Ship regression", block.content)
            assertEquals("todo", block.taskStatus)
        }
    }

    @Test
    fun continuousModeKeepsViewportHeightDayLayout() {
        val older = today.minusDays(4)
        val entries = (0..15).map { older to "entry $it" } +
            (1L..7L).filterNot { it == 4L }.map { today.minusDays(it) to "short $it" }
        withJournal(entries, continuous = true) { height, _, _ ->
            val scroll = compose.onNode(hasScrollToIndexAction())
            val footer = compose.onNodeWithTag("day-end:$today", useUnmergedTree = true)
            heading(today).assertIsDisplayed()
            assertTrue(footer.getUnclippedBoundsInRoot().bottom >= scroll.getUnclippedBoundsInRoot().bottom - 1.dp)
            compose.runOnIdle { height.value = 300.dp }
            assertTrue(footer.getUnclippedBoundsInRoot().bottom >= scroll.getUnclippedBoundsInRoot().bottom - 1.dp)
            revealThrough(older)
            heading(older).assertIsDisplayed()
        }
    }

    @Test
    fun dayByDaySnapsAcrossMultipleLoadedDaysAndAllowsTallDayScrolling() {
        val tall = today.minusDays(5)
        val entries = (1L..4L).map { today.minusDays(it) to "day $it" } +
            (1..30).map { tall to "tall $it" }
        withJournal(entries) { _, _, _ ->
            val scroll = compose.onNode(hasScrollToIndexAction())
            fun position() = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            fun swipeUp() = scroll.performTouchInput {
                swipeUp(startY = height * 0.72f, endY = height * 0.35f, durationMillis = 240)
            }
            fun swipeDown() = scroll.performTouchInput {
                swipeDown(startY = height * 0.35f, endY = height * 0.72f, durationMillis = 240)
            }
            fun tallAtStart() = headingDisplayed(tall) &&
                compose.onAllNodesWithText("tall 1").fetchSemanticsNodes().isNotEmpty()
            revealThrough(tall)
            scroll.performScrollToIndex(dayIndex(today.minusDays(1)))
            compose.waitUntil(10_000) { dayAligned(today.minusDays(1)) }

            // Already-loaded short days advance exactly one day per gesture in both directions.
            for (offset in 2L..4L) {
                swipeUp()
                compose.waitUntil(10_000) { dayAligned(today.minusDays(offset)) }
            }
            for (offset in 3L downTo 2L) {
                swipeDown()
                compose.waitUntil(10_000) { dayAligned(today.minusDays(offset)) }
            }

            // A tall day receives normal scrolling without snapping away mid-day.
            scroll.performScrollToIndex(dayIndex(today.minusDays(4)))
            compose.waitUntil(10_000) { dayAligned(today.minusDays(4)) }
            swipeUp()
            compose.waitUntil(10_000) { tallAtStart() }
            compose.waitForIdle()
            val tallStart = position()
            scroll.performTouchInput {
                swipeUp(startY = height * 0.58f, endY = height * 0.48f, durationMillis = 800)
            }
            compose.waitForIdle()
            assertTrue(position() > tallStart)
            heading(tall).assertIsDisplayed()
            compose.onNodeWithText("tall 1").assertIsDisplayed()

            // A fast partial drag inside the tall day scrolls naturally without flinging across it.
            scroll.performScrollToIndex(dayIndex(tall))
            compose.waitUntil(10_000) { tallAtStart() }
            compose.waitForIdle()
            val fastStart = position()
            scroll.performTouchInput {
                swipeUp(startY = height * 0.62f, endY = height * 0.52f, durationMillis = 20)
            }
            compose.waitForIdle()
            assertTrue(position() > fastStart)
            assertTrue(!tallAtStart())
            heading(tall).assertIsDisplayed()

            // Momentum may move the first block offscreen. Return to the start,
            // then verify that every block, including the last, remains reachable.
            scroll.performScrollToIndex(dayIndex(tall))
            compose.waitUntil(10_000) { tallAtStart() }
            for (index in 1..30) {
                val label = "tall $index"
                scroll.performScrollToNode(hasText(label))
                compose.onNodeWithText(label).assertIsDisplayed()
                heading(tall).assertIsDisplayed()
            }

            // At the tall day's top, another gesture returns to the previous short day.
            scroll.performScrollToIndex(dayIndex(tall))
            compose.waitUntil(10_000) { tallAtStart() }
            compose.waitForIdle()
            swipeDown()
            compose.waitUntil(10_000) { dayAligned(today.minusDays(4)) }
        }
    }

    @Test
    fun tallDayBoundaryStopsContinuedDragThenAllowsSeparateGestureAfterLazyAppend() {
        val tall = today.minusDays(1)
        val older = today.minusDays(2)
        val entries = (1..30).map { tall to "tall $it" } + listOf(older to "older note")
        withJournal(entries) { viewportHeight, _, _ ->
            compose.runOnIdle { viewportHeight.value = 520.dp }
            revealThrough(tall)
            val scroll = compose.onNode(hasScrollToIndexAction())
            scroll.performScrollToIndex(dayIndex(tall))
            compose.waitUntil(10_000) { headingDisplayed(tall) && !headingDisplayed(older) }
            assertTrue(dayIndex(older) < 0)

            scroll.performScrollToNode(hasText("tall 27"))
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("tall 27").fetchSemanticsNodes().isNotEmpty()
            }
            // One long fast drag crosses the tall day's footer; the remaining
            // forward delta is consumed at the boundary and only appends older
            // history so the same gesture cannot leave this day.
            scroll.performTouchInput {
                swipeUp(startY = this.height.toFloat() * 0.85f, endY = this.height.toFloat() * 0.15f, durationMillis = 35)
            }
            compose.waitForIdle()
            compose.waitUntil(10_000) { dayAligned(tall) && dayIndex(older) >= 0 }
            heading(tall).assertIsDisplayed()
            compose.onNodeWithText("tall 30").assertIsDisplayed()
            assertTrue(!headingDisplayed(older))

            // Only a fresh gesture released after the boundary drag advances.
            scroll.performTouchInput {
                swipeUp(startY = this.height.toFloat() * 0.70f, endY = this.height.toFloat() * 0.35f, durationMillis = 220)
            }
            compose.waitUntil(10_000) { headingDisplayed(older) && dayAligned(older) }
        }
    }

    @Test
    fun dayByDayKeepsOffscreenRowHeightOnViewportGrowth() = checkViewportGrowth(continuous = false)

    @Test
    fun continuousKeepsOffscreenRowHeightOnViewportGrowth() = checkViewportGrowth(continuous = true)

    private fun checkViewportGrowth(continuous: Boolean) {
        val older = today.minusDays(1)
        val tall = (1..24).joinToString("\n") { "line $it" }
        val entries = listOf(tall, "second", "third", "fourth").map { today to it } + (older to "older")
        // Four minimum rows exceed the small viewport. Only the first row makes
        // this day taller than the expanded viewport, and it won't be remeasured.
        withJournal(entries, continuous = continuous, initialHeight = 140.dp) { height, _, _ ->
            val feed = compose.onNode(hasScrollToIndexAction())
            compose.waitUntil(10_000) { dayIndex(today) >= 0 && compose.onNodeWithText(tall).isDisplayed() }
            val third = dayIndex(today) + 4 // heading, details, first, second
            feed.performScrollToIndex(third)
            revealThrough(older)
            feed.performScrollToIndex(third)
            val row = compose.onNodeWithText("fourth")
            val top = row.getUnclippedBoundsInRoot().top
            compose.runOnIdle { height.value = 520.dp }
            compose.waitForIdle()
            assertTrue(abs((row.getUnclippedBoundsInRoot().top - top).value) <= 1f)
            val footer = compose.onNodeWithTag("day-end:$today", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertTrue(abs((footer.bottom - footer.top - 32.dp).value) <= 1f)
            heading(older).assertIsDisplayed()
        }
    }

    @Test
    fun dismissSoftKeyboardKeepsTallDayEditorAnchored() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        org.junit.Assume.assumeTrue(
            "Requires an enabled soft keyboard",
            app.resources.configuration.keyboard == Configuration.KEYBOARD_NOKEYS ||
                android.provider.Settings.Secure.getInt(app.contentResolver, "show_ime_with_hard_keyboard", 0) == 1,
        )
        lateinit var inset: () -> Int
        lateinit var hide: () -> Unit
        withJournal((1..36).map { today to "note $it" }, locale = Locale.US,
            keyboard = Configuration.KEYBOARD_NOKEYS, initialHeight = 2000.dp,
            viewportModifier = {
                val ime = WindowInsets.ime
                val density = LocalDensity.current
                val keyboard = checkNotNull(LocalSoftwareKeyboardController.current)
                inset = { ime.getBottom(density) }
                hide = { keyboard.hide() }
                Modifier.imePadding()
            },
        ) { _, _, _ ->
            val feed = compose.onNode(hasScrollToIndexAction())
            fun height() = feed.getUnclippedBoundsInRoot().let { it.bottom - it.top }
            compose.waitUntil(10_000) { compose.onNodeWithText("note 2").isDisplayed() }
            val full = height()
            compose.onNodeWithText("note 2").performTouchInput { click() }
            val field = compose.onNode(hasSetTextAction() and isFocused())
            field.performTextReplacement("edited note")
            compose.waitUntil(10_000) { inset() > 0 && height() < full }
            compose.waitForIdle()
            val top = field.getUnclippedBoundsInRoot().top
            compose.runOnIdle { hide() }
            compose.waitUntil(10_000) { inset() == 0 && height() == full }
            field.assertIsFocused().assertTextContains("edited note")
            assertTrue(abs((field.getUnclippedBoundsInRoot().top - top).value) <= 1f)
        }
    }

    @Test
    fun tallDayBoundaryTracksLiveImeLikeViewportChanges() {
        val tall = today.minusDays(1)
        val older = today.minusDays(2)
        val entries = (1..30).map { tall to "tall $it" } + listOf(older to "older note")
        withJournal(entries) { viewportHeight, _, _ ->
            compose.runOnIdle { viewportHeight.value = 560.dp }
            revealThrough(tall)
            val scroll = compose.onNode(hasScrollToIndexAction())
            scroll.performScrollToIndex(dayIndex(tall))
            compose.waitUntil(10_000) { headingDisplayed(tall) && !headingDisplayed(older) }
            assertTrue(dayIndex(older) < 0)

            // Shrinking to an IME-like viewport must keep the tall day current
            // without revealing buffered history.
            compose.runOnIdle { viewportHeight.value = 300.dp }
            compose.waitForIdle()
            compose.waitUntil(10_000) { headingDisplayed(tall) && !headingDisplayed(older) }
            assertTrue(dayIndex(older) < 0)

            scroll.performScrollToNode(hasText("tall 27"))
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("tall 27").fetchSemanticsNodes().isNotEmpty()
            }
            scroll.performTouchInput {
                swipeUp(startY = this.height.toFloat() * 0.85f, endY = this.height.toFloat() * 0.15f, durationMillis = 35)
            }
            compose.waitForIdle()
            compose.waitUntil(10_000) { dayAligned(tall) && dayIndex(older) >= 0 }
            heading(tall).assertIsDisplayed()
            assertTrue(!headingDisplayed(older))

            // Growing the viewport again exposes older content below the tall
            // footer; a forward drag is clamped to the tall day and realigns its
            // footer before a separate gesture may advance to older history.
            compose.runOnIdle { viewportHeight.value = 560.dp }
            compose.waitForIdle()
            scroll.performTouchInput {
                swipeUp(startY = this.height.toFloat() * 0.70f, endY = this.height.toFloat() * 0.35f, durationMillis = 200)
            }
            compose.waitUntil(10_000) { dayAligned(tall) && !headingDisplayed(older) }
            scroll.performTouchInput {
                swipeUp(startY = this.height.toFloat() * 0.70f, endY = this.height.toFloat() * 0.35f, durationMillis = 200)
            }
            compose.waitUntil(10_000) { headingDisplayed(older) && dayAligned(older) }
        }
    }

    @Test
    fun rtlKeyboardReorderRevealsTheSameFocusedBlockAtBothEndsOfATallDay() {
        val marker = "یادداشت GraphDesk"
        val fillers = (1..28).map { "Reorder row $it" }
        val entries = (fillers + marker).map { today to it }
        val shortcuts = setOf(JournalShortcut.MoveFirst, JournalShortcut.MoveBottom)
        withJournal(
            entries,
            keyboard = Configuration.KEYBOARD_QWERTY,
            toolbarSettings = JournalToolbarSettings(hidden = JournalShortcut.entries.toSet() - shortcuts),
        ) { _, model, session ->
            fun blocks() = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok)
                .value!!.blocks
            val originalOrder = blocks().map { it.id }
            val id = originalOrder.last()
            val feed = compose.onNode(hasScrollToIndexAction())
            val field = compose.onNode(hasSetTextAction() and isFocused() and hasText(marker))
            fun move(shortcut: JournalShortcut) = compose.onNode(
                hasAnyAncestor(hasTestTag("journal-keyboard-tools")) and hasContentDescription(label(shortcut.label)),
            )

            compose.waitUntil(10_000) { compose.onNodeWithText(fillers.first()).isDisplayed() }
            feed.performScrollToNode(hasText(marker))
            compose.onNodeWithText(marker).assertIsDisplayed().performClick()
            field.assertIsDisplayed()
            val fieldNodeId = field.fetchSemanticsNode().id
            val caret = TextRange(4)
            compose.runOnIdle { model.journalEdits.change(session, id, TextFieldValue(marker, caret)) }
            assertTrue("The first sibling must start offscreen", !compose.onNodeWithText(fillers.first()).isDisplayed())

            fun assertMoved(shortcut: JournalShortcut, order: List<String>, neighbor: String) {
                move(shortcut).assertIsDisplayed().assertIsEnabled().performClick()
                compose.waitUntil(10_000) { blocks().map { it.id } == order }
                compose.waitUntil(10_000) {
                    model.journalEdits.state.value?.structureTarget == null && field.isDisplayed() &&
                        compose.onNodeWithText(neighbor).isDisplayed()
                }
                val viewport = feed.getUnclippedBoundsInRoot()
                val bounds = field.getUnclippedBoundsInRoot()
                assertTrue("${shortcut.name} should reveal the editor below the sticky date and above the keyboard tools",
                    bounds.top >= heading(today).getUnclippedBoundsInRoot().bottom - 1.dp &&
                        bounds.bottom <= viewport.bottom + 1.dp)
                assertEquals("Reorder must not remount the active text field", fieldNodeId, field.fetchSemanticsNode().id)
                assertEquals(id, model.journalEdits.state.value?.focus)
                assertEquals(caret, model.journalEdits.state.value?.edits?.get(id)?.value?.selection)
                move(shortcut).assertIsNotEnabled()
            }

            assertMoved(JournalShortcut.MoveFirst, listOf(id) + originalOrder.dropLast(1), fillers.first())
            assertTrue("The bottom destination must start offscreen", !compose.onNodeWithText(fillers.last()).isDisplayed())
            assertMoved(JournalShortcut.MoveBottom, originalOrder, fillers.last())

            field.performTextInput("X")
            val expected = marker.substring(0, caret.start) + "X" + marker.substring(caret.start)
            compose.waitUntil(10_000) { blocks().last().let { it.id == id && it.content == expected } }
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun enterNearTheBottomOfATallDayRevealsTheNestedSplitWithoutTopAligningIt() {
        val prefix = "Split"
        val suffix = "continued"
        val source = prefix + suffix
        val parent = "Split parent"
        val fillers = (1..28).map { "Anchor row $it" }
        val entries = (fillers.take(12) + listOf(parent, source) + fillers.drop(12)).map { today to it }
        withJournal(
            entries,
            parents = mapOf(source to parent),
            keyboard = Configuration.KEYBOARD_QWERTY,
            locale = Locale.US,
            calendar = WorkspaceCalendar.Gregorian,
        ) { _, model, session ->
            fun blocks() = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok)
                .value!!.blocks
            val initial = blocks()
            val original = initial.single { it.content == source }
            val feed = compose.onNode(hasScrollToIndexAction())
            val focused = hasSetTextAction() and isFocused()
            val sourceField = compose.onNode(focused and hasText(source))
            val targetField = compose.onNode(focused and hasText(suffix))
            compose.waitUntil(10_000) { compose.onNodeWithText(fillers.first()).isDisplayed() }
            feed.performScrollToNode(hasText(source))
            compose.onNodeWithText(source).assertIsDisplayed().performClick()
            sourceField.assertIsDisplayed()
            compose.runOnIdle {
                model.journalEdits.change(session, original.id, TextFieldValue(source, TextRange(prefix.length)))
            }
            val startBounds = sourceField.getUnclippedBoundsInRoot()
            val bottom = feed.getUnclippedBoundsInRoot().bottom
            // Leave room for the visible source's caret, but not a second line below it.
            val scroll = with(compose.density) { (startBounds.bottom - bottom + 6.dp).toPx() }
            feed.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, scroll) }
            val before = sourceField.getUnclippedBoundsInRoot()
            val viewport = feed.getUnclippedBoundsInRoot()
            val gap = viewport.bottom - before.bottom
            val sourceHeight = before.bottom - before.top
            assertTrue("Setup must leave the source visible within one line of the bottom (gap=$gap)",
                gap >= 0.dp && gap < sourceHeight)

            sourceField.performKeyInput { pressKey(Key.Enter) }
            compose.waitUntil(10_000) {
                val state = model.journalEdits.state.value
                state != null && state.enteringId == null && state.structureTarget == null &&
                    state.structureResult?.outline?.blocks?.any { it.id == state.focus && it.content == suffix } == true &&
                    targetField.isDisplayed()
            }

            val after = targetField.getUnclippedBoundsInRoot()
            val afterViewport = feed.getUnclippedBoundsInRoot()
            // Enter reveals the caret line; some of the field's decorative bottom padding may still be clipped.
            assertTrue("Enter should reveal the new editor near the bottom, not align it to the top: $after",
                after.top > afterViewport.top + (afterViewport.bottom - afterViewport.top) / 2f &&
                    after.bottom <= afterViewport.bottom + 10.dp)
            val restingSource = compose.onNodeWithText(prefix).getUnclippedBoundsInRoot()
            assertTrue("The source should move no more than needed to fit the next line",
                before.top - restingSource.top in (-10).dp..(sourceHeight * 2f))

            val persisted = blocks()
            val inserted = persisted.single { it.content == suffix }
            assertEquals(initial.map { it.id }, persisted.filterNot { it.id == inserted.id }.map { it.id })
            assertEquals(prefix, persisted.single { it.id == original.id }.content)
            assertEquals(initial.single { it.content == parent }.id, inserted.parentId)
            assertEquals(persisted.indexOfFirst { it.id == original.id } + 1, persisted.indexOf(inserted))
            assertEquals(inserted.id, model.journalEdits.state.value?.focus)
            assertEquals(TextRange.Zero, model.journalEdits.state.value?.edits?.get(inserted.id)?.value?.selection)
        }
    }

    @Test
    fun keyboardSelectBlocksTogglesActiveEditingBlockAndCopyPreservesSelectedOrder() {
        val entries = listOf("Parent", "Child", "Grandchild", "Second", "Third").map { today to it }
        val parents = mapOf("Child" to "Parent", "Grandchild" to "Child")
        val english = Locale.US
        withJournal(
            entries,
            parents = parents,
            locale = english,
            calendar = WorkspaceCalendar.Gregorian,
            direction = LayoutDirection.Ltr,
            keyboard = Configuration.KEYBOARD_QWERTY,
        ) { height, model, session ->
            compose.runOnIdle { height.value = 560.dp }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Parent").fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithText("Third").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Parent").performClick()
            compose.waitUntil(10_000) {
                val state = model.journalEdits.state.value
                state?.focus != null &&
                    compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            val parentId = checkNotNull(model.journalEdits.state.value?.focus)
            compose.onNode(hasSetTextAction() and isFocused()).performTextReplacement("Parent draft")
            compose.waitUntil(10_000) {
                val state = model.journalEdits.state.value
                state != null && parentId !in state.working &&
                    state.edits[parentId]?.let {
                        it.value.text == "Parent draft" && it.base.content == "Parent draft" &&
                            it.pending == null && !it.saveRequested
                    } == true
            }
            compose.waitForIdle()
            // Keep a live composing draft on top of the saved text so the copy must
            // read the editing value rather than stale persisted content.
            val liveText = "Parent live"
            val liveValue = TextFieldValue(
                liveText,
                selection = TextRange(liveText.length),
                composition = TextRange(0, liveText.length),
            )
            compose.runOnIdle { model.journalEdits.change(session, parentId, liveValue) }
            compose.waitUntil(10_000) {
                model.journalEdits.state.value?.edits?.get(parentId)?.value == liveValue
            }
            compose.waitForIdle()
            compose.onNode(hasSetTextAction() and isFocused() and hasText(liveText)).assertExists()
            val selectBlocks = label(R.string.journal_select_blocks, english)
            fun selectedCount(count: Int) =
                localizedContext(english).getString(R.string.journal_selected_count, count)
            fun toggleSelectBlocks() {
                compose.onNodeWithText(selectBlocks).performScrollTo().performClick()
                compose.waitForIdle()
            }

            toggleSelectBlocks()
            compose.waitUntil(10_000) { compose.onAllNodes(isSelected()).fetchSemanticsNodes().size == 1 }
            compose.onNodeWithText(selectedCount(1)).assertIsDisplayed()
            assertEquals(parentId, model.journalEdits.state.value?.focus)
            compose.onNode(hasSetTextAction() and isFocused()).assertTextContains(liveText)

            toggleSelectBlocks()
            compose.waitUntil(10_000) { compose.onAllNodes(isSelected()).fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText(selectedCount(1)).assertDoesNotExist()

            toggleSelectBlocks()
            compose.waitUntil(10_000) { compose.onAllNodes(isSelected()).fetchSemanticsNodes().size == 1 }
            compose.onNodeWithText("Grandchild").performClick()
            compose.onNodeWithText("Third").performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(isSelected()).fetchSemanticsNodes().size == 3 }
            compose.onNodeWithText(selectedCount(3)).assertIsDisplayed()
            assertEquals(parentId, model.journalEdits.state.value?.focus)
            assertEquals(liveValue, model.journalEdits.state.value?.edits?.get(parentId)?.value)

            val before = runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok
            val beforeBlocks = before.value!!.blocks.map { Triple(it.id, it.parentId, it.content) }
            val clipboard = ApplicationProvider.getApplicationContext<Context>()
                .getSystemService(ClipboardManager::class.java)
            compose.runOnIdle {
                clipboard?.setPrimaryClip(ClipData.newPlainText("stale", "stale copy"))
            }
            compose.onNodeWithContentDescription(label(R.string.journal_copy, english)).performClick()
            compose.waitForIdle()
            var copied: String? = null
            compose.runOnIdle { copied = clipboard?.primaryClip?.getItemAt(0)?.text?.toString() }
            assertEquals("Parent live\n    Grandchild\nThird", copied)

            val after = runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok
            assertEquals(beforeBlocks, after.value!!.blocks.map { Triple(it.id, it.parentId, it.content) })
            assertEquals("Parent draft", after.value!!.blocks.first { it.id == parentId }.content)
            compose.onAllNodes(isSelected()).assertCountEquals(3)
            assertEquals(parentId, model.journalEdits.state.value?.focus)
            assertEquals(liveValue, model.journalEdits.state.value?.edits?.get(parentId)?.value)
            compose.onNode(hasSetTextAction() and isFocused()).assertTextContains(liveText)
        }
    }

    @Test
    fun dayByDayFastRepeatedReversedSwipesMoveOneAdjacentDayPerGesture() {
        val entries = (1L..4L).map { today.minusDays(it) to "day $it" }
        withJournal(entries) { _, _, _ ->
            val scroll = compose.onNode(hasScrollToIndexAction())
            fun fastSwipeUp() = scroll.performTouchInput {
                swipeUp(startY = height * 0.82f, endY = height * 0.18f, durationMillis = 45)
            }
            fun fastSwipeDown() = scroll.performTouchInput {
                swipeDown(startY = height * 0.18f, endY = height * 0.82f, durationMillis = 45)
            }
            revealThrough(today.minusDays(4))
            scroll.performScrollToIndex(dayIndex(today.minusDays(1)))
            compose.waitUntil(10_000) { dayAligned(today.minusDays(1)) }

            for (offset in 2L..4L) {
                fastSwipeUp()
                compose.waitUntil(10_000) { dayAligned(today.minusDays(offset)) }
            }
            for (offset in 3L downTo 1L) {
                fastSwipeDown()
                compose.waitUntil(10_000) { dayAligned(today.minusDays(offset)) }
            }
            fastSwipeUp()
            compose.waitUntil(10_000) { dayAligned(today.minusDays(2)) }
            fastSwipeDown()
            compose.waitUntil(10_000) { dayAligned(today.minusDays(1)) }
        }
    }

    @Test
    fun revealedRtlArrowsVisitMissingGregorianDayWithoutCreatingIt() {
        checkDayArrows(locale, WorkspaceCalendar.Gregorian, LayoutDirection.Rtl)
    }

    @Test
    fun narrowLtrArrowsVisitMissingPersianDayWithoutCreatingIt() {
        checkDayArrows(Locale.US, WorkspaceCalendar.Persian, LayoutDirection.Ltr)
    }

    private fun revealDayArrows(language: Locale) {
        compose.onNode(hasScrollToIndexAction()).performTouchInput {
            swipeDown(startY = height * 0.35f, endY = height * 0.65f, durationMillis = 200)
        }
        val next = hasContentDescription(label(R.string.journal_next_day, language))
        compose.waitUntil(10_000) {
            compose.onAllNodes(next and isEnabled()).fetchSemanticsNodes().size == 1
        }
        compose.waitForIdle()
    }

    private fun checkDayArrows(language: Locale, displayCalendar: WorkspaceCalendar, direction: LayoutDirection) {
        val rtl = direction == LayoutDirection.Rtl
        val missing = today.minusDays(1)
        withJournal(
            listOf(today.minusDays(2) to "Earlier entry"),
            locale = language, calendar = displayCalendar, direction = direction, continuous = !rtl,
            initialHeight = 480.dp, viewportModifier = { if (rtl) Modifier else Modifier.width(300.dp) },
        ) { _, model, session ->
            val previous = compose.onNodeWithContentDescription(label(R.string.journal_previous_day, language))
            val next = compose.onNodeWithContentDescription(label(R.string.journal_next_day, language))
            val title = compose.onNodeWithText(label(R.string.journal, language))
            fun assertEmptyAnchor(day: LocalDate) {
                val write = compose.onNodeWithTag("journal-write-area:$day")
                compose.waitUntil(10_000) { headingDisplayed(day) && write.isDisplayed() }
                val card = heading(day).assertHasClickAction().getUnclippedBoundsInRoot()
                val relative = if (day == today) R.string.journal_today else R.string.journal_yesterday
                val primary = compose.onNodeWithText(label(relative, language), useUnmergedTree = true)
                    .assertIsDisplayed().getUnclippedBoundsInRoot()
                val caption = compose.onNodeWithText(displayCalendar.formatDay(day, language), useUnmergedTree = true)
                    .assertIsDisplayed().getUnclippedBoundsInRoot()
                assertTrue(primary.top >= card.top && primary.bottom < caption.top && caption.bottom <= card.bottom)
                val inset = if (rtl) card.right - primary.right else primary.left - card.left
                val captionInset = if (rtl) card.right - caption.right else caption.left - card.left
                assertTrue(inset >= 12.dp && abs((inset - captionInset).value) <= 1f)
                title.assertDoesNotExist()
                previous.assertDoesNotExist()
                next.assertDoesNotExist()
                compose.onNode(hasSetTextAction()).assertDoesNotExist()
                assertNull((runBlocking { model.workspaceJournal(session, day.toString()) } as GraphResult.Ok).value)
            }
            assertEmptyAnchor(today)
            revealDayArrows(language)
            title.assertIsDisplayed().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            for (arrow in listOf(previous, next)) {
                arrow.assertIsEnabled().assertHasClickAction().assertIsDisplayed()
                    .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            }
            val back = previous.getUnclippedBoundsInRoot()
            val forward = next.getUnclippedBoundsInRoot()
            assertTrue(if (rtl) back.left >= forward.right else back.right <= forward.left)
            if (!rtl) assertTrue(title.getUnclippedBoundsInRoot().bottom <= back.top)
            previous.performSemanticsAction(SemanticsActions.OnClick)
            assertEmptyAnchor(missing)
            revealDayArrows(language)
            next.performClick()
            assertEmptyAnchor(today)
            assertNull((runBlocking { model.workspaceJournal(session, missing.toString()) } as GraphResult.Ok).value)
        }
    }

    @Test
    fun dayArrowsRespectBlockSelectionEvenForAnAlreadyDispatchedAction() {
        val entry = "Selected entry"
        withJournal(listOf(today to entry), initialHeight = 480.dp) { _, _, _ ->
            val row = compose.onNodeWithText(entry)
            compose.waitUntil(10_000) { row.isDisplayed() }
            revealDayArrows(locale)
            val previous = compose.onNodeWithContentDescription(label(R.string.journal_previous_day))
            val next = compose.onNodeWithContentDescription(label(R.string.journal_next_day))
            val click = checkNotNull(previous.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
            row.performSemanticsAction(SemanticsActions.OnLongClick)
            previous.assertIsNotEnabled()
            next.assertIsNotEnabled()
            compose.runOnIdle { click() }
            heading(today).assertIsDisplayed()
            compose.onAllNodes(isSelected()).assertCountEquals(1)
            compose.onNodeWithText(label(R.string.journal_selection_clear)).performClick()
            previous.assertIsEnabled()
            next.assertIsEnabled()
        }
    }

    @Test
    fun headerRevealNeedsSeparatePullDownAtTopInDayByDay() {
        assertTwoGestureHeaderReveal(continuous = false)
    }

    @Test
    fun headerRevealNeedsSeparatePullDownAtTopInContinuous() {
        assertTwoGestureHeaderReveal(continuous = true)
    }

    @Test
    fun continuousModeScrollsFreelyAcrossDayBoundaries() {
        val entries = (1L..4L).map { today.minusDays(it) to "day $it" }
        withJournal(entries, continuous = true) { _, _, _ ->
            val scroll = compose.onNode(hasScrollToIndexAction())
            fun position() = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            revealThrough(today.minusDays(4))
            scroll.performScrollToIndex(dayIndex(today.minusDays(1)))
            compose.waitUntil(10_000) { dayAligned(today.minusDays(1)) }
            val start = position()

            // A short slow drag rests partway through the day instead of snapping.
            scroll.performTouchInput {
                swipeUp(startY = height * 0.60f, endY = height * 0.50f, durationMillis = 900)
            }
            compose.waitForIdle()
            assertTrue(position() > start)
            assertTrue(!dayAligned(today.minusDays(2)))
            val footer = compose.onNodeWithTag("day-end:${today.minusDays(1)}", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertTrue(footer.bottom < scroll.getUnclippedBoundsInRoot().bottom - 1.dp)

            // Normal swipes cross into older days without forced alignment.
            repeat(6) {
                if (headingDisplayed(today.minusDays(1))) {
                    scroll.performTouchInput { swipeUp(durationMillis = 140) }
                    compose.waitForIdle()
                }
            }
            compose.waitUntil(10_000) { !headingDisplayed(today.minusDays(1)) }
            assertTrue(dayIndex(today.minusDays(2)) >= 0)
        }
    }

    @Test
    fun sustainedScrollingAcrossShortAndTallDaysStaysStableInDayByDay() {
        assertSustainedScrolling(continuous = false)
    }

    @Test
    fun sustainedScrollingAcrossShortAndTallDaysStaysStableInContinuous() {
        assertSustainedScrolling(continuous = true)
    }

    private fun assertSustainedScrolling(continuous: Boolean) {
        val tall = today.minusDays(5)
        val entries = (0L..6L).filter { it != 5L }.flatMap { offset ->
            (1..3).map { today.minusDays(offset) to "day $offset note $it" }
        } + (1..24).map { tall to "tall note $it" }
        withJournal(entries, continuous = continuous) { _, _, _ ->
            val scroll = compose.onNode(hasScrollToIndexAction())
            fun swipe(up: Boolean, fast: Boolean) {
                scroll.performTouchInput {
                    val duration = if (fast) 35L else 240L
                    if (up) swipeUp(startY = height * 0.72f, endY = height * 0.35f, durationMillis = duration)
                    else swipeDown(startY = height * 0.35f, endY = height * 0.72f, durationMillis = duration)
                }
                compose.waitForIdle()
            }
            revealThrough(today.minusDays(6))
            compose.waitForIdle()
            repeat(18) { swipe(up = true, fast = it % 2 == 0) }
            repeat(18) { swipe(up = false, fast = it % 2 == 0) }
            compose.waitUntil(10_000) { dayIndex(today.minusDays(3)) >= 0 }
            val present = (0L..6L).map { it to dayIndex(today.minusDays(it)) }
                .filter { it.second >= 0 }
                .sortedBy { it.first }
            assertTrue("Expected several loaded day indices, got $present", present.size >= 3)
            val indices = present.map { it.second }
            assertEquals(indices.size, indices.distinct().size)
            assertTrue(indices.zipWithNext().all { (newer, older) -> newer < older })
            scroll.performScrollToIndex(0)
            compose.waitForIdle()
            compose.waitUntil(10_000) { heading(today).isDisplayed() }
            val position = scroll.fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue("Expected Today at top after scrollToIndex(0), was $position", position <= 0.5f)
        }
    }

    @Test
    fun scrollModeSwitchesLiveInBothDirectionsAndPreservesPosition() {
        val entries = (1L..4L).map { today.minusDays(it) to "day $it" }
        withJournal(entries) { _, model, _ ->
            val graph = checkNotNull((model.state.value as NoteScreenState.Available).editor).note.graphId.value
            val app = ApplicationProvider.getApplicationContext<Context>()
            val scroll = compose.onNode(hasScrollToIndexAction())
            fun position() = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            fun <T> probe(block: () -> T): String = runCatching(block).fold(
                onSuccess = { it.toString() },
                onFailure = { "error(${it.javaClass.simpleName}: ${it.message?.replace('\n', ' ')?.take(180)})" },
            )
            fun nodeInfo(tag: String): String = probe {
                val node = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
                val bounds = runCatching { node.boundsInRoot }.getOrNull()
                val placed = runCatching { node.layoutInfo.isPlaced }.getOrNull()
                "$tag[placed=$placed, bounds=$bounds, pos=${node.positionInRoot}, size=${node.size}]"
            }
            fun diagnostics(stage: String): String {
                val viewport = probe { scroll.getUnclippedBoundsInRoot() }
                val settings = probe {
                    compose.onAllNodesWithContentDescription(label(R.string.journal_settings))
                        .fetchSemanticsNodes().size
                }
                val continuousChoices = probe {
                    compose.onAllNodesWithText(label(R.string.journal_continuous)).fetchSemanticsNodes().size
                }
                val dayByDayChoices = probe {
                    compose.onAllNodesWithText(label(R.string.journal_day_by_day)).fetchSemanticsNodes().size
                }
                val days = listOf(today, today.minusDays(1), today.minusDays(2), today.minusDays(3), today.minusDays(4))
                    .joinToString(", ") { day ->
                        val index = probe { dayIndex(day) }
                        val aligned = probe { dayAligned(day) }
                        val headingBounds = probe { heading(day).getUnclippedBoundsInRoot() }
                        val footerBounds = probe {
                            compose.onNodeWithTag("day-end:$day", useUnmergedTree = true)
                                .getUnclippedBoundsInRoot()
                        }
                        val offset = today.toEpochDay() - day.toEpochDay()
                        val rowNodes = if (offset in 1..4) probe {
                            compose.onAllNodesWithText("day $offset", useUnmergedTree = true)
                                .fetchSemanticsNodes().joinToString("+") { node ->
                                    val bounds = runCatching { node.boundsInRoot }.getOrNull()
                                    "placed=${runCatching { node.layoutInfo.isPlaced }.getOrNull()},bounds=$bounds"
                                }
                        } else "none"
                        "$day[index=$index, aligned=$aligned, heading=$headingBounds, footer=$footerBounds, " +
                            "footerNode=${nodeInfo("day-end:$day")}, " +
                            "details=${nodeInfo("day-details:$day")}, ready=${nodeInfo("journal-ready-line:$day")}, " +
                            "write=${nodeInfo("journal-write-area:$day")}, row=$rowNodes]"
                    }
                val nodeSummary = probe {
                    val nodes = compose.onAllNodes(
                        SemanticsMatcher("all semantics nodes") { true },
                        useUnmergedTree = true,
                    ).fetchSemanticsNodes()
                    val described = nodes.mapNotNull { node ->
                        val tag = node.config.getOrNull(SemanticsProperties.TestTag)
                        val text = node.config.getOrNull(SemanticsProperties.Text)
                            ?.joinToString("|") { it.text }
                        val description = node.config.getOrNull(SemanticsProperties.ContentDescription)
                            ?.joinToString("|")
                        if (tag == null && text.isNullOrEmpty() && description.isNullOrEmpty()) return@mapNotNull null
                        val bounds = runCatching { node.boundsInRoot }.getOrNull()
                        val placed = runCatching { node.layoutInfo.isPlaced }.getOrNull()
                        listOfNotNull(
                            tag?.let { "tag=$it" },
                            text?.takeIf { it.isNotEmpty() }?.let { "text=$it" },
                            description?.takeIf { it.isNotEmpty() }?.let { "desc=$it" },
                            "top=${bounds?.top}",
                            "bottom=${bounds?.bottom}",
                            "placed=$placed",
                        ).joinToString(",")
                    }
                    "count=${nodes.size}; " + described.take(80).joinToString("; ")
                }
                return "$stage: position=${probe { position() }}, viewport=$viewport, " +
                    "preference.continuous=${probe { JournalPreferences(app).read(graph).continuous }}, " +
                    "settingsButtons=$settings, continuousMenuItems=$continuousChoices, " +
                    "dayByDayMenuItems=$dayByDayChoices, days=[$days], nodes=[$nodeSummary]"
            }
            fun await(stage: String, condition: () -> Boolean) {
                try {
                    compose.waitUntil(10_000, condition)
                } catch (error: Throwable) {
                    throw AssertionError("Timed out waiting for $stage; ${diagnostics(stage)}", error)
                }
            }
            fun scrollToDay(day: LocalDate, stage: String) {
                try {
                    scroll.performScrollToIndex(dayIndex(day))
                } catch (error: Throwable) {
                    throw AssertionError("$stage: could not scroll to $day; ${diagnostics(stage)}", error)
                }
            }
            fun footerBounds(day: LocalDate, stage: String) = try {
                compose.onNodeWithTag("day-end:$day", useUnmergedTree = true).getUnclippedBoundsInRoot()
            } catch (error: Throwable) {
                throw AssertionError("$stage: missing day-end:$day; ${diagnostics(stage)}", error)
            }
            fun assertHeadingDisplayed(day: LocalDate, stage: String) {
                try {
                    heading(day).assertIsDisplayed()
                } catch (error: Throwable) {
                    throw AssertionError("$stage: heading $day is not displayed; ${diagnostics(stage)}", error)
                }
            }
            fun assertStage(stage: String, condition: () -> Boolean) {
                val met = try {
                    condition()
                } catch (error: Throwable) {
                    throw AssertionError("$stage; ${diagnostics(stage)}", error)
                }
                assertTrue("$stage; ${diagnostics(stage)}", met)
            }
            fun revealTools() {
                try {
                    scroll.performScrollToIndex(0)
                    compose.waitForIdle()
                    scroll.performTouchInput {
                        swipeDown(startY = height * 0.35f, endY = height * 0.65f, durationMillis = 200)
                    }
                } catch (error: Throwable) {
                    throw AssertionError("revealTools gesture failed; ${diagnostics("revealTools")}", error)
                }
                await("journal settings button after revealTools") {
                    compose.onAllNodesWithContentDescription(label(R.string.journal_settings))
                        .fetchSemanticsNodes().isNotEmpty()
                }
                compose.waitForIdle()
            }
            fun choose(choice: Int) {
                try {
                    compose.onNodeWithContentDescription(label(R.string.journal_settings)).performClick()
                    compose.onNodeWithText(label(choice)).performClick()
                    compose.waitForIdle()
                } catch (error: Throwable) {
                    throw AssertionError(
                        "Could not choose ${label(choice)}; ${diagnostics("choose mode")}",
                        error,
                    )
                }
            }
            fun partialSwipeUp() = scroll.performTouchInput {
                swipeUp(startY = height * 0.60f, endY = height * 0.50f, durationMillis = 900)
            }

            revealTools()
            val before = position()
            choose(R.string.journal_continuous)
            assertStage("Continuous preference was not saved") {
                JournalPreferences(app).read(graph).continuous
            }
            assertHeadingDisplayed(today, "after switching to Continuous")
            assertStage("Switching to Continuous moved the scroll position") {
                abs(position() - before) <= 1f
            }

            try {
                revealThrough(today.minusDays(2))
            } catch (error: Throwable) {
                throw AssertionError(
                    "Could not reveal ${today.minusDays(2)}; ${diagnostics("revealThrough")}",
                    error,
                )
            }
            scrollToDay(today.minusDays(1), "Continuous before partial swipe")
            await("day ${today.minusDays(1)} aligned in Continuous") { dayAligned(today.minusDays(1)) }
            val continuousStart = position()
            partialSwipeUp()
            compose.waitForIdle()
            assertStage("Partial swipe in Continuous did not move toward history") {
                position() > continuousStart
            }
            val continuousFooter = footerBounds(today.minusDays(1), "Continuous footer")
            assertStage("Continuous footer did not rise above the viewport bottom") {
                continuousFooter.bottom < scroll.getUnclippedBoundsInRoot().bottom - 1.dp
            }
            assertStage("Continuous partial swipe already aligned the next day") {
                !dayAligned(today.minusDays(2))
            }

            revealTools()
            choose(R.string.journal_day_by_day)
            assertStage("Day-by-day preference was not saved") {
                !JournalPreferences(app).read(graph).continuous
            }
            scrollToDay(today.minusDays(1), "Day-by-day before swipe")
            await("day ${today.minusDays(1)} aligned in Day-by-day") { dayAligned(today.minusDays(1)) }
            try {
                scroll.performTouchInput {
                    swipeUp(startY = height * 0.60f, endY = height * 0.42f, durationMillis = 250)
                }
                await("day ${today.minusDays(2)} aligned after Day-by-day swipe") {
                    dayAligned(today.minusDays(2))
                }
            } catch (error: Throwable) {
                throw AssertionError(
                    "Day-by-day swipe did not align ${today.minusDays(2)}; ${diagnostics("Day-by-day swipe")}",
                    error,
                )
            }

            revealTools()
            choose(R.string.journal_continuous)
            assertStage("Continuous preference was not saved after switching back") {
                JournalPreferences(app).read(graph).continuous
            }
            scrollToDay(today.minusDays(1), "switched Continuous before partial swipe")
            await("day ${today.minusDays(1)} aligned in switched Continuous") {
                dayAligned(today.minusDays(1))
            }
            val switchedStart = position()
            partialSwipeUp()
            compose.waitForIdle()
            assertStage("Partial swipe in switched Continuous did not move toward history") {
                position() > switchedStart
            }
            val switchedFooter = footerBounds(today.minusDays(1), "switched Continuous footer")
            assertStage("Switched Continuous footer did not rise above the viewport bottom") {
                switchedFooter.bottom < scroll.getUnclippedBoundsInRoot().bottom - 1.dp
            }
            assertStage("Switched Continuous partial swipe already aligned the next day") {
                !dayAligned(today.minusDays(2))
            }
        }
    }

    @Test
    fun scrollModeReappliesAfterReopeningJournal() {
        val entries = (1L..3L).map { today.minusDays(it) to "day $it" }
        val reopen = mutableStateOf(0)
        withJournal(entries, screenKey = reopen) { _, model, _ ->
            val graph = checkNotNull((model.state.value as NoteScreenState.Available).editor).note.graphId.value
            val scroll = compose.onNode(hasScrollToIndexAction())
            fun position() = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            fun waitReady() {
                compose.waitUntil(15_000) {
                    compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty() &&
                        headingDisplayed(today)
                }
            }
            fun revealTools() {
                scroll.performScrollToIndex(0)
                compose.waitForIdle()
                scroll.performTouchInput {
                    swipeDown(startY = height * 0.35f, endY = height * 0.65f, durationMillis = 200)
                }
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithContentDescription(label(R.string.journal_settings))
                        .fetchSemanticsNodes().isNotEmpty()
                }
                compose.waitForIdle()
            }
            fun choose(choice: Int) {
                compose.onNodeWithContentDescription(label(R.string.journal_settings)).performClick()
                compose.onNodeWithText(label(choice)).performClick()
                compose.waitForIdle()
            }
            fun partialSwipeUp() = scroll.performTouchInput {
                swipeUp(startY = height * 0.60f, endY = height * 0.50f, durationMillis = 900)
            }

            revealTools()
            choose(R.string.journal_continuous)
            assertTrue(JournalPreferences(ApplicationProvider.getApplicationContext<Context>()).read(graph).continuous)

            compose.runOnIdle { reopen.value += 1 }
            compose.waitForIdle()
            waitReady()
            revealThrough(today.minusDays(2))
            scroll.performScrollToIndex(dayIndex(today.minusDays(1)))
            compose.waitUntil(10_000) { dayAligned(today.minusDays(1)) }
            val reopenedContinuousStart = position()
            partialSwipeUp()
            compose.waitForIdle()
            assertTrue(position() > reopenedContinuousStart)
            val reopenedContinuousFooter = compose.onNodeWithTag("day-end:${today.minusDays(1)}", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertTrue(reopenedContinuousFooter.bottom < scroll.getUnclippedBoundsInRoot().bottom - 1.dp)
            assertTrue(!dayAligned(today.minusDays(2)))

            revealTools()
            choose(R.string.journal_day_by_day)
            assertTrue(!JournalPreferences(ApplicationProvider.getApplicationContext<Context>()).read(graph).continuous)
            compose.runOnIdle { reopen.value += 1 }
            compose.waitForIdle()
            waitReady()
            revealThrough(today.minusDays(1))
            scroll.performScrollToIndex(dayIndex(today.minusDays(1)))
            compose.waitUntil(10_000) { dayAligned(today.minusDays(1)) }
            scroll.performTouchInput {
                swipeUp(startY = height * 0.60f, endY = height * 0.42f, durationMillis = 250)
            }
            compose.waitUntil(10_000) { dayAligned(today.minusDays(2)) }
        }
    }

    @Test
    fun shortTodayRevealsHistoryInPlaceAndHeadingsFollowScrollBothWays() {
        val older = today.minusDays(4)
        val entries = (0..15).map { older to "entry $it" } +
            (1L..7L).filterNot { it == 4L }.map { today.minusDays(it) to "short $it" }
        withJournal(entries) { height, _, _ ->
            val current = heading(today)
            val prior = heading(older)
            current.assertIsDisplayed()
            assertTrue(dayIndex(today.minusDays(1)) < 0)
            val scroll = compose.onNode(hasScrollToIndexAction())
            val footer = compose.onNodeWithTag("day-end:$today", useUnmergedTree = true)
            assertTrue(footer.getUnclippedBoundsInRoot().bottom >= scroll.getUnclippedBoundsInRoot().bottom - 1.dp)
            compose.runOnIdle { height.value = 300.dp }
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
            scroll.performScrollToIndex(dayIndex(older))
            heading(older).performClick()
            compose.onNodeWithTag("picker-today").performClick()
            compose.waitUntil(10000) { current.isDisplayed() }
            current.assertIsDisplayed()
            assertTrue(dayIndex(older) < 0)
        }
    }

    @Test
    fun emptyTodayActionsOpenEditorAndHistoryAndCalendarNoteJoinsFeedInOrder() {
        val newer = today.minusDays(1)
        val missing = today.minusDays(2)
        val older = today.minusDays(3)
        val blank = today.minusDays(4)
        fun firstNote(day: LocalDate) = compose.onNodeWithTag("journal-write-area:$day")
        val previous = { compose.onNodeWithText(label(R.string.journal_previous_days)) }
        withJournal(listOf(newer to "newer", older to "older"), blank) { _, model, session ->
            heading(today).assertIsDisplayed()
            assertTrue(dayIndex(newer) < 0)
            compose.waitUntil(10000) { firstNote(today).isDisplayed() }
            firstNote(today).assertIsDisplayed()
            previous().assertDoesNotExist()
            compose.onNodeWithText(label(R.string.journal_first_note)).assertDoesNotExist()
            firstNote(today).performClick()
            compose.onNode(hasSetTextAction()).assertIsDisplayed()
            revealThrough(newer)
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(dayIndex(newer))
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
            compose.waitUntil(10000) { firstNote(missing).isDisplayed() }
            firstNote(missing).performClick()
            compose.onNode(hasSetTextAction()).performTextInput("یادداشت قدیمی")

            // Navigate away directly; the return to Today must include the completed autosave.
            heading(missing).performClick()
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, missing.toString()) }
                (outline as? GraphResult.Ok)?.value?.blocks?.singleOrNull()?.content == "یادداشت قدیمی"
            }
            compose.onNodeWithTag("picker-today").performClick()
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

    @Test
    fun sharedTouchHandlerKeepsSelectionAndHorizontalActionsWithTheTouchedDay() {
        val newer = today.minusDays(1)
        val older = today.minusDays(2)
        withJournal(listOf(newer to "newer first", newer to "newer second", older to "older first", older to "older second")) { _, _, _ ->
            revealThrough(older)
            val scroll = compose.onNode(hasScrollToIndexAction())
            scroll.performScrollToIndex(dayIndex(newer))
            val first = compose.onNodeWithText("newer first")
            first.performTouchInput { longClick(durationMillis = ViewConfiguration.getLongPressTimeout() + 100L) }
            compose.onNodeWithText(localizedContext(locale).getString(R.string.journal_selected_count, 1)).assertIsDisplayed()
            compose.onNodeWithText(label(R.string.journal_selection_clear)).performClick()

            scroll.performScrollToIndex(dayIndex(older))
            val olderSecond = compose.onNodeWithText("older second")
            olderSecond.performTouchInput {
                down(center)
                moveBy(Offset(-52.dp.toPx(), 0f))
                up()
            }
            val collapse = compose.onNodeWithContentDescription(label(R.string.workspace_collapse_block))
            compose.waitUntil(10000) { collapse.isDisplayed() }
            olderSecond.performTouchInput { click() }
            compose.onNode(hasSetTextAction() and hasText("older second")).assertIsDisplayed()
        }
    }

    @Test
    fun bodyHoldSelectsAndGroupMoveKeepsOrderWithoutOpeningDotMenu() {
        val entries = listOf("A", "B", "C", "D", "E").map { today to it }
        withJournal(entries) { height, _, _ ->
            compose.runOnIdle { height.value = 500.dp }
            val blockB = compose.onNodeWithText("B")
            compose.waitUntil(10_000) { blockB.isDisplayed() }
            blockB.performTouchInput { down(center) }
            compose.waitUntil(5_000) { compose.onAllNodes(isSelected()).fetchSemanticsNodes().size == 1 }
            blockB.performTouchInput { up() }
            compose.onNodeWithText(label(R.string.journal_insert_after)).assertDoesNotExist()
            compose.onNodeWithText("D").performClick()
            compose.onAllNodes(isSelected()).assertCountEquals(2)

            fun top(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot().top
            fun dragTowardEnd() {
                val origin = blockB.fetchSemanticsNode().boundsInRoot.topLeft
                val rowE = compose.onNodeWithText("E").fetchSemanticsNode().boundsInRoot
                blockB.performTouchInput {
                    down(center)
                    moveTo(
                        Offset(rowE.center.x, rowE.bottom - 2f) - origin,
                        delayMillis = ViewConfiguration.getLongPressTimeout().toLong() + 100L,
                    )
                }
            }
            dragTowardEnd()
            blockB.performTouchInput { cancel() }
            assertTrue(top("B") < top("C") && top("D") < top("E"))
            compose.onAllNodes(isSelected()).assertCountEquals(2)

            dragTowardEnd()
            blockB.performTouchInput { up() }
            compose.waitUntil(10_000) { top("E") < top("B") && top("B") < top("D") }
            compose.onAllNodes(isSelected()).assertCountEquals(2)

            val moveFirst = compose.onAllNodesWithContentDescription(label(R.string.journal_move_first))
            if (moveFirst.fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithContentDescription(label(R.string.journal_move_first)).performClick()
            } else {
                compose.onNodeWithText(label(R.string.journal_move)).performClick()
                compose.onNodeWithText(label(R.string.journal_move_first)).performClick()
            }
            compose.waitUntil(10_000) { top("B") < top("D") && top("D") < top("A") }
            compose.onNodeWithText(label(R.string.journal_selection_clear)).performClick()
            compose.onAllNodesWithContentDescription(label(R.string.journal_block_actions)).onFirst()
                .performSemanticsAction(SemanticsActions.OnLongClick)
            compose.onNodeWithText(label(R.string.journal_insert_after)).assertIsDisplayed()
        }
    }

    @Test
    fun selectedSubtreesDropAcrossParentsInRtlAndRejectTheirOwnDescendants() {
        val entries = listOf("First parent", "First root", "Nested child", "Second parent", "Second root", "Destination")
            .map { today to it }
        val parents = mapOf("First root" to "First parent", "Nested child" to "First root", "Second root" to "Second parent")
        withJournal(entries, parents = parents) { height, model, session ->
            compose.runOnIdle { height.value = 580.dp }
            val first = compose.onNodeWithText("First root")
            compose.waitUntil(10_000) { first.isDisplayed() }
            first.performTouchInput { longClick(durationMillis = ViewConfiguration.getLongPressTimeout() + 100L) }
            compose.onNodeWithText("Nested child").performClick()
            compose.onNodeWithText("Second root").performClick()
            compose.onAllNodes(isSelected()).assertCountEquals(3)

            val feed = compose.onNode(hasScrollToIndexAction())
            fun outline() = runBlocking {
                (model.workspaceJournal(session, today.toString()) as GraphResult.Ok).value!!.blocks
            }
            fun dragToward(label: String) {
                val origin = feed.fetchSemanticsNode().boundsInRoot.topLeft
                val from = first.fetchSemanticsNode().boundsInRoot.center - origin
                val to = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.center - origin
                feed.performTouchInput {
                    down(from)
                    moveTo(to, delayMillis = ViewConfiguration.getLongPressTimeout().toLong() + 100L)
                }
                val preview = compose.onNodeWithTag("journal-drag-preview").assertIsDisplayed().getUnclippedBoundsInRoot()
                val viewport = feed.getUnclippedBoundsInRoot()
                assertTrue(preview.left >= viewport.left - 1.dp && preview.right <= viewport.right + 1.dp)
            }

            val before = outline()
            dragToward("Nested child")
            compose.onNodeWithText(label(R.string.journal_drop_inside)).assertDoesNotExist()
            feed.performTouchInput { up() }
            compose.onNodeWithTag("journal-drag-preview").assertDoesNotExist()
            assertEquals(before, outline())

            dragToward("Destination")
            compose.onNodeWithText(label(R.string.journal_drop_inside)).assertIsDisplayed()
            feed.performTouchInput { up() }
            val destination = before.single { it.content == "Destination" }.id
            compose.waitUntil(10_000) {
                outline().filter { it.parentId == destination }.map { it.content } == listOf("First root", "Second root")
            }
            assertEquals(before.single { it.content == "Nested child" }, outline().single { it.content == "Nested child" })
        }
    }

    @Test
    fun swipingLoadedDaysThenEditingKeepsTheDayAndSavedTextInPlace() {
        val writingDay = today.minusDays(5)
        val entries = (1L..16L).flatMap { offset ->
            val day = today.minusDays(offset)
            (if (day == writingDay) 1..36 else 1..1).map { day to "day $offset block $it" }
        }
        withJournal(entries) { _, model, session ->
            revealThrough(today.minusDays(10))
            val nextUnrevealed = (11L..16L).map(today::minusDays).first { dayIndex(it) < 0 }
            val feed = compose.onNode(hasScrollToIndexAction())
            fun position() = feed.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

            for (duration in listOf(420L, 130L)) {
                // Start on a full-height short day and cross its pinned heading in both directions.
                feed.performScrollToIndex(dayIndex(today.minusDays(3)))
                val shortDay = position()
                feed.performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.7f, durationMillis = duration) }
                val earlierPosition = position()
                assertTrue(earlierPosition < shortDay)
                feed.performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f, durationMillis = duration) }
                assertTrue(position() > earlierPosition)
                assertTrue(dayIndex(nextUnrevealed) < 0)

                feed.performScrollToIndex(dayIndex(writingDay) + 2)
                val before = position()
                feed.performTouchInput { swipeDown(startY = height * 0.26f, endY = height * 0.75f, durationMillis = duration) }
                val newer = position()
                assertTrue(newer < before)
                feed.performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.26f, durationMillis = duration) }
                assertTrue(position() > newer)
                assertTrue(dayIndex(nextUnrevealed) < 0)
            }

            feed.performScrollToIndex(dayIndex(writingDay))
            compose.onNodeWithText("day 5 block 1").performTouchInput { click() }
            val input = compose.onNode(hasSetTextAction())
            input.assertIsDisplayed()
            heading(writingDay).assertIsDisplayed()
            val top = input.getUnclippedBoundsInRoot().top
            val newText = "ویرایش GraphDesk"
            input.performTextReplacement(newText)
            compose.waitUntil(10000) {
                val outline = runBlocking { model.workspaceJournal(session, writingDay.toString()) }
                (outline as? GraphResult.Ok)?.value?.blocks?.firstOrNull()?.content == newText
            }
            compose.onNode(hasSetTextAction() and hasText(newText)).assertIsDisplayed()
            heading(writingDay).assertIsDisplayed()
            assertTrue(abs((input.getUnclippedBoundsInRoot().top - top).value) <= 1f)
            // Keep the text field active while scrolling the already loaded outline.
            val start = position()
            feed.performTouchInput { swipeUp(startY = height * 0.86f, endY = height * 0.52f, durationMillis = 380) }
            assertTrue(position() > start)
            feed.performTouchInput { swipeDown(startY = height * 0.52f, endY = height * 0.86f, durationMillis = 380) }
            input.assertIsFocused().assertTextContains(newText)
            assertTrue(dayIndex(nextUnrevealed) < 0)
        }
    }

    @Test
    fun rtlTaskSwipeCanRetractAndFilterCanRestoreTheCompletedRow() {
        withJournal(listOf(today to "تسک آزمایشی", today to "یادداشت دیگر")) { viewportHeight, _, _ ->
            compose.runOnIdle { viewportHeight.value = 500.dp }
            val task = compose.onNodeWithText("تسک آزمایشی")
            compose.waitUntil(10_000) { task.isDisplayed() }
            val feed = compose.onNode(hasScrollToIndexAction())

            fun revealTools() {
                feed.performScrollToIndex(0)
                compose.waitForIdle()
                feed.performTouchInput {
                    swipeDown(startY = height * 0.35f, endY = height * 0.65f, durationMillis = 200)
                }
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithContentDescription(label(R.string.journal_filters))
                        .fetchSemanticsNodes().isNotEmpty()
                }
                compose.waitForIdle()
            }

            fun assignedDone(retract: Boolean) {
                val y = task.fetchSemanticsNode().boundsInRoot.center.y - feed.fetchSemanticsNode().boundsInRoot.top
                feed.performTouchInput {
                    val start = androidx.compose.ui.geometry.Offset(width * 0.24f, y)
                    down(start)
                    moveTo(androidx.compose.ui.geometry.Offset(width * 0.88f, y))
                    if (retract) moveTo(start)
                    up()
                }
            }

            fun toggleCompleted() {
                compose.onNodeWithContentDescription(label(R.string.journal_filters)).performClick()
                compose.onNodeWithText(label(R.string.journal_show_completed)).performClick()
            }
            revealTools()
            assignedDone(retract = true)
            toggleCompleted()
            task.assertIsDisplayed()

            toggleCompleted()
            assignedDone(retract = false)
            toggleCompleted()
            compose.waitUntil(10_000) { !task.isDisplayed() }
            compose.onNodeWithText("یادداشت دیگر").assertIsDisplayed()
            compose.onNodeWithText(label(R.string.journal_task_undo)).performClick()
            compose.waitUntil(10_000) { task.isDisplayed() }
            toggleCompleted()

            fun openActions() {
                compose.onAllNodesWithContentDescription(label(R.string.journal_block_actions)).onFirst().performClick()
            }
            openActions()
            compose.onNodeWithText(label(R.string.journal_task_mark_done)).performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText(label(R.string.journal_task_undo)).isDisplayed() }

            fun openPriority() {
                openActions()
                compose.onNodeWithText(label(R.string.journal_task_priority)).performClick()
            }
            openPriority()
            compose.onNodeWithText(label(R.string.journal_task_priority_high)).performClick()
            val badge = compose.onNodeWithText(localizedContext(locale).getString(R.string.journal_task_priority_badge,
                label(R.string.journal_task_priority_high)))
            compose.waitUntil(10_000) { badge.isDisplayed() }
            openPriority()
            compose.onNodeWithText(label(R.string.journal_task_priority_none)).performClick()
            compose.waitUntil(10_000) { !badge.isDisplayed() }
            task.assertIsDisplayed()
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun emptyTodoBackspaceInRtlDeletesOnlyTheTodoFocusesTheNeighborAndUndoRestoresIt() {
        val todoText = "تسک آزمایشی"
        val neighborText = "یادداشت همسایه"
        val todoId = UUID.randomUUID().toString()
        val neighborId = UUID.randomUUID().toString()
        withJournal(emptyList(), seed = { graph, session, _ ->
            check(graph.appendJournalBlock(session, today.toString(), todoId, todoText, true) is GraphResult.Ok)
            check(graph.appendJournalBlock(session, today.toString(), neighborId, neighborText, false) is GraphResult.Ok)
        }) { _, model, session ->
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(todoText).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(todoText).performClick()
            compose.waitUntil(10_000) {
                val state = model.journalEdits.state.value
                state?.focus == todoId && state.edits[todoId]?.value?.text == todoText &&
                    compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasSetTextAction() and isFocused()).performTextReplacement("")
            compose.waitUntil(10_000) {
                model.journalEdits.state.value?.edits?.get(todoId)?.value?.text == ""
            }
            compose.onNode(hasSetTextAction() and isFocused()).performKeyInput { pressKey(Key.Backspace) }
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) } as? GraphResult.Ok
                val state = model.journalEdits.state.value
                outline?.value?.blocks?.map { it.id } == listOf(neighborId) &&
                    state?.let {
                        it.focus == neighborId && it.structureTarget == null && it.enteringId == null
                    } == true
            }
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused() and hasText(neighborText))
                    .fetchSemanticsNodes().isNotEmpty()
            }

            compose.runOnIdle { model.journalEdits.undo(session) }
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) } as? GraphResult.Ok
                val blocks = outline?.value?.blocks.orEmpty()
                val state = model.journalEdits.state.value
                blocks.map { it.id } == listOf(todoId, neighborId) &&
                    blocks.first().taskStatus == "todo" &&
                    state?.let { it.focus == todoId && it.structureTarget == null } == true
            }
            compose.runOnIdle { model.journalEdits.redo(session) }
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) } as? GraphResult.Ok
                val state = model.journalEdits.state.value
                outline?.value?.blocks?.map { it.id } == listOf(neighborId) &&
                    state?.let { it.focus == neighborId && it.structureTarget == null } == true
            }
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun emptyTodoBackspaceInLtrOnTheOnlyBlockClearsStatusInPlaceAndUndoRestoresIt() {
        val english = Locale.US
        val todoText = "Solo task"
        val todoId = UUID.randomUUID().toString()
        withJournal(
            emptyList(),
            locale = english,
            calendar = WorkspaceCalendar.Gregorian,
            direction = LayoutDirection.Ltr,
            seed = { graph, session, _ ->
                check(graph.appendJournalBlock(session, today.toString(), todoId, todoText, true) is GraphResult.Ok)
            },
        ) { _, model, session ->
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(todoText).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(todoText).performClick()
            compose.waitUntil(10_000) {
                val state = model.journalEdits.state.value
                state?.focus == todoId && state.edits[todoId]?.value?.text == todoText &&
                    compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasSetTextAction() and isFocused()).performTextReplacement("")
            compose.waitUntil(10_000) {
                model.journalEdits.state.value?.edits?.get(todoId)?.value?.text == ""
            }
            compose.onNode(hasSetTextAction() and isFocused()).performKeyInput { pressKey(Key.Backspace) }
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) } as? GraphResult.Ok
                val block = outline?.value?.blocks?.singleOrNull()
                val state = model.journalEdits.state.value
                block?.let { it.id == todoId && it.content.isEmpty() && it.taskStatus == null } == true &&
                    state?.let {
                        it.focus == todoId && it.structureTarget == null && it.enteringId == null
                    } == true
            }
            compose.runOnIdle { model.journalEdits.undo(session) }
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) } as? GraphResult.Ok
                val block = outline?.value?.blocks?.singleOrNull()
                val state = model.journalEdits.state.value
                block?.let { it.id == todoId && it.content.isEmpty() && it.taskStatus == "todo" } == true &&
                    state?.let {
                        it.focus == todoId && it.structureTarget == null && it.enteringId == null
                    } == true
            }
            compose.runOnIdle { model.journalEdits.redo(session) }
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) } as? GraphResult.Ok
                val block = outline?.value?.blocks?.singleOrNull()
                val state = model.journalEdits.state.value
                block?.let { it.id == todoId && it.content.isEmpty() && it.taskStatus == null } == true &&
                    state?.let {
                        it.focus == todoId && it.structureTarget == null && it.enteringId == null
                    } == true
            }
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasSetTextAction() and isFocused()).performTextInput("Next note")
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) } as? GraphResult.Ok
                val block = outline?.value?.blocks?.singleOrNull()
                block?.let { it.id == todoId && it.content == "Next note" && it.taskStatus == null } == true
            }
        }
    }

    @Test
    fun emptyUncreatedDayFromCalendarShowsEmptyBulletWithoutPersistingUntilTextIsSaved() {
        val missing = today.minusDays(2)
        val addLabel = label(R.string.journal_add_block)
        val captureLabel = label(R.string.journal_capture)
        val writeArea = compose.onNodeWithTag("journal-write-area:$missing")
        val bullet = compose.onNodeWithTag("journal-empty-day-bullet:$missing", useUnmergedTree = true)
        withJournal(emptyList()) { _, model, session ->
            heading(today).assertIsDisplayed()
            heading(today).performClick()
            val month = TimeReportMonth.containing(today, calendar, ZoneOffset.UTC)
            if (missing < month.first) {
                compose.onNodeWithContentDescription(label(R.string.time_report_previous_month)).performClick()
            }
            compose.onNodeWithContentDescription(calendar.formatDay(missing, locale)).performClick()
            heading(missing).assertIsDisplayed()

            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag("journal-write-area:$missing").fetchSemanticsNodes().isNotEmpty()
            }
            writeArea.assertIsDisplayed().assertHasClickAction().assertContentDescriptionEquals(captureLabel)
            bullet.assertExists()
            compose.onNodeWithContentDescription(addLabel).assertDoesNotExist()
            compose.onNodeWithText(addLabel).assertDoesNotExist()
            assertNull((runBlocking { model.workspaceJournal(session, missing.toString()) } as GraphResult.Ok).value)

            writeArea.performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasSetTextAction()).assertIsFocused()
            assertNull((runBlocking { model.workspaceJournal(session, missing.toString()) } as GraphResult.Ok).value)
            assertEquals(1, runBlocking { model.journalEdits.pendingBlockIds(session, missing.toString()).first() }.size)

            // Leaving an untouched first block must discard the in-memory row.
            heading(missing).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(label(R.string.cancel)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(label(R.string.cancel)).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag("journal-write-area:$missing").fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty()
            }
            writeArea.assertIsDisplayed().assertContentDescriptionEquals(captureLabel)
            bullet.assertExists()
            assertNull((runBlocking { model.workspaceJournal(session, missing.toString()) } as GraphResult.Ok).value)
            assertTrue(runBlocking {
                model.journalEdits.pendingBlockIds(session, missing.toString()).first()
            }.isEmpty())

            // Saving the first nonblank text creates exactly one block for this date.
            writeArea.performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasSetTextAction()).performTextInput("یادداشت تازه")
            compose.waitUntil(15_000) {
                val result = runBlocking { model.workspaceJournal(session, missing.toString()) }
                (result as? GraphResult.Ok)?.value?.blocks?.singleOrNull()?.content == "یادداشت تازه"
            }
            val saved = (runBlocking { model.workspaceJournal(session, missing.toString()) } as GraphResult.Ok).value!!
            assertEquals(1, saved.blocks.size)
            assertEquals(missing.toString(), saved.page.journalDate)
            compose.waitUntil(10_000) {
                runBlocking { model.journalEdits.pendingBlockIds(session, missing.toString()).first() }.isEmpty()
            }
            compose.onNodeWithContentDescription(addLabel).assertDoesNotExist()
            compose.onNodeWithText(addLabel).assertDoesNotExist()
            compose.onNodeWithTag("journal-empty-day-bullet:$missing", useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test
    fun existingZeroBlockDayShowsEmptyBulletAndCreatesOneBlockOnlyAfterText() {
        val english = Locale.US
        val addLabel = label(R.string.journal_add_block, english)
        val captureLabel = label(R.string.journal_capture, english)
        val writeArea = compose.onNodeWithTag("journal-write-area:$today")
        val bullet = compose.onNodeWithTag("journal-empty-day-bullet:$today", useUnmergedTree = true)
        withJournal(
            emptyList(),
            locale = english,
            calendar = WorkspaceCalendar.Gregorian,
            direction = LayoutDirection.Ltr,
            seed = { graph, session, _ ->
                check(graph.ensureWorkspaceJournal(session, today.toString()) is GraphResult.Ok)
            },
        ) { _, model, session ->
            val existing = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value!!
            assertTrue(existing.blocks.isEmpty())

            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag("journal-write-area:$today").fetchSemanticsNodes().isNotEmpty()
            }
            writeArea.assertIsDisplayed().assertHasClickAction().assertContentDescriptionEquals(captureLabel)
            bullet.assertExists()
            compose.onNodeWithContentDescription(addLabel).assertDoesNotExist()
            compose.onNodeWithText(addLabel).assertDoesNotExist()

            writeArea.performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasSetTextAction()).assertIsFocused()
            assertTrue(runBlocking {
                (model.workspaceJournal(session, today.toString()) as GraphResult.Ok).value!!.blocks
            }.isEmpty())

            compose.onNode(hasSetTextAction()).performTextInput("First note")
            compose.waitUntil(15_000) {
                val result = runBlocking { model.workspaceJournal(session, today.toString()) }
                (result as? GraphResult.Ok)?.value?.blocks?.singleOrNull()?.content == "First note"
            }
            val saved = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value!!
            assertEquals(listOf("First note"), saved.blocks.map { it.content })
            assertEquals(today.toString(), saved.page.journalDate)
            compose.waitUntil(10_000) {
                runBlocking { model.journalEdits.pendingBlockIds(session, today.toString()).first() }.isEmpty()
            }
            compose.onNodeWithContentDescription(addLabel).assertDoesNotExist()
            compose.onNodeWithText(addLabel).assertDoesNotExist()
            compose.onNodeWithTag("journal-empty-day-bullet:$today", useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test
    fun emptyDayFirstBlockEnterCreatesAndFocusesTheNextBlockInLtr() {
        firstBlockEnterCreatesNextBlock(
            first = "First note",
            second = "Second note",
            locale = Locale.US,
            calendar = WorkspaceCalendar.Gregorian,
            direction = LayoutDirection.Ltr,
        )
    }

    @Test
    fun emptyDayFirstBlockEnterCreatesAndFocusesTheNextBlockInRtl() {
        firstBlockEnterCreatesNextBlock(
            first = "یادداشت نخست",
            second = "یادداشت دوم",
            locale = locale,
            calendar = calendar,
            direction = LayoutDirection.Rtl,
        )
    }

    @Test
    fun emptyDayBlankFirstBlockEnterPersistsEmptyBlockAndFocusesOneSiblingInLtr() {
        blankInitialBlockEnterCreatesSibling(
            followUp = "Second note",
            locale = Locale.US,
            calendar = WorkspaceCalendar.Gregorian,
            direction = LayoutDirection.Ltr,
        )
    }

    @Test
    fun emptyDayBlankFirstBlockEnterPersistsEmptyBlockAndFocusesOneSiblingInRtl() {
        blankInitialBlockEnterCreatesSibling(
            followUp = "یادداشت دوم",
            locale = locale,
            calendar = calendar,
            direction = LayoutDirection.Rtl,
        )
    }

    @Test
    fun enterAtOffsetZeroInsertsBeforeInLtr() {
        enterAtOffsetZeroInsertsBefore("Original note", Locale.US, WorkspaceCalendar.Gregorian, LayoutDirection.Ltr)
    }

    @Test
    fun enterAtOffsetZeroInsertsBeforeInRtl() {
        enterAtOffsetZeroInsertsBefore("یادداشت اصلی", locale, calendar, LayoutDirection.Rtl)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun firstBlockEnterCreatesNextBlock(
        first: String,
        second: String,
        locale: Locale,
        calendar: WorkspaceCalendar,
        direction: LayoutDirection,
    ) {
        val captureLabel = label(R.string.journal_capture, locale)
        val writeTag = "journal-write-area:$today"
        withJournal(
            emptyList(),
            locale = locale,
            calendar = calendar,
            direction = direction,
            seed = { graph, session, _ ->
                check(graph.ensureWorkspaceJournal(session, today.toString()) is GraphResult.Ok)
            },
        ) { _, model, session ->
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag(writeTag).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("journal-empty-day-bullet:$today", useUnmergedTree = true).assertExists()
            compose.onNodeWithTag(writeTag).assertContentDescriptionEquals(captureLabel).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasSetTextAction() and isFocused()).performTextInput(first)
            compose.waitUntil(10_000) {
                val state = model.journalEdits.state.value
                state?.edits?.get(state.focus)?.value?.text == first
            }
            compose.onNode(hasSetTextAction() and isFocused()).performKeyInput { pressKey(Key.Enter) }
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) }
                val blocks = (outline as? GraphResult.Ok)?.value?.blocks.orEmpty()
                blocks.map { it.content } == listOf(first, "") &&
                    model.journalEdits.state.value?.let { state ->
                        state.focus == blocks.last().id && state.enteringId == null && state.structureTarget == null
                    } == true
            }
            val blocks = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value!!.blocks
            assertEquals(2, blocks.size)
            assertEquals(first, blocks.first().content)
            assertEquals("", blocks.last().content)
            assertTrue(blocks.first().id != blocks.last().id)
            assertEquals(blocks.last().id, model.journalEdits.state.value?.focus)
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1
            }
            val nextField = compose.onNode(hasSetTextAction() and isFocused())
            nextField.assertIsDisplayed()
            nextField.performTextInput(second)
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) }
                (outline as? GraphResult.Ok)?.value?.blocks?.map { it.content } == listOf(first, second)
            }
            val edited = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value!!.blocks
            assertEquals(listOf(first, second), edited.map { it.content })
            assertEquals(blocks.first().id, edited.first().id)
            assertEquals(blocks.last().id, edited.last().id)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    private fun enterAtOffsetZeroInsertsBefore(
        text: String,
        locale: Locale,
        calendar: WorkspaceCalendar,
        direction: LayoutDirection,
    ) {
        withJournal(
            listOf(today to text),
            locale = locale,
            calendar = calendar,
            direction = direction,
        ) { _, model, session ->
            val original = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value!!.blocks.single()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(text).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.runOnIdle {
                val state = checkNotNull(model.journalEdits.state.value)
                assertEquals(original.id, state.focus)
                model.journalEdits.change(session, original.id, TextFieldValue(text, TextRange.Zero))
            }
            compose.onNode(hasSetTextAction() and isFocused()).performKeyInput { pressKey(Key.Enter) }
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) }
                val blocks = (outline as? GraphResult.Ok)?.value?.blocks.orEmpty()
                blocks.map { it.content } == listOf("", text) &&
                    model.journalEdits.state.value?.let { state ->
                        state.focus == blocks.first().id && state.enteringId == null && state.structureTarget == null
                    } == true
            }
            val blocks = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value!!.blocks
            assertEquals(2, blocks.size)
            assertEquals("", blocks.first().content)
            assertEquals(text, blocks.last().content)
            assertEquals(original.id, blocks.last().id)
            assertTrue(blocks.first().id != original.id)
            assertEquals(blocks.first().id, model.journalEdits.state.value?.focus)
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1
            }
            compose.onNode(hasSetTextAction() and isFocused()).performTextInput("Before note")
            compose.waitUntil(15_000) {
                val outline = runBlocking { model.workspaceJournal(session, today.toString()) }
                (outline as? GraphResult.Ok)?.value?.blocks?.map { it.content } == listOf("Before note", text)
            }
            val edited = (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value!!.blocks
            assertEquals(listOf("Before note", text), edited.map { it.content })
            assertEquals(blocks.first().id, edited.first().id)
            assertEquals(original.id, edited.last().id)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    private fun blankInitialBlockEnterCreatesSibling(
        followUp: String,
        locale: Locale,
        calendar: WorkspaceCalendar,
        direction: LayoutDirection,
    ) {
        val addLabel = label(R.string.journal_add_block, locale)
        val captureLabel = label(R.string.journal_capture, locale)
        val writeTag = "journal-write-area:$today"
        withJournal(
            emptyList(),
            locale = locale,
            calendar = calendar,
            direction = direction,
            seed = { graph, session, _ ->
                check(graph.ensureWorkspaceJournal(session, today.toString()) is GraphResult.Ok)
            },
        ) { _, model, session ->
            fun blocks() =
                (runBlocking { model.workspaceJournal(session, today.toString()) } as GraphResult.Ok).value!!.blocks

            // Opening an existing empty Journal persists no block and never starts editing.
            assertTrue(blocks().isEmpty())
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag(writeTag).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("journal-empty-day-bullet:$today", useUnmergedTree = true).assertExists()
            assertTrue(blocks().isEmpty())
            assertNull(model.journalEdits.state.value?.focus)

            compose.onNodeWithTag(writeTag).assertContentDescriptionEquals(captureLabel).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            val firstId = checkNotNull(model.journalEdits.state.value?.focus)
            assertEquals(
                setOf(firstId),
                runBlocking { model.journalEdits.pendingBlockIds(session, today.toString()).first() },
            )
            // Starting the empty editor is memory-only until Enter explicitly materializes it.
            assertTrue(blocks().isEmpty())

            compose.onNode(hasSetTextAction() and isFocused()).performKeyInput { pressKey(Key.Enter) }
            compose.waitUntil(15_000) {
                val persisted = blocks()
                val state = model.journalEdits.state.value
                persisted.size == 2 && persisted.all { it.content.isEmpty() } &&
                    persisted.first().id == firstId &&
                    state?.let {
                        it.focus != null && it.focus != firstId && it.focus == persisted.last().id &&
                            it.enteringId == null && it.structureTarget == null
                    } == true &&
                    runBlocking {
                        model.journalEdits.pendingBlockIds(session, today.toString()).first()
                    }.isEmpty()
            }
            val persisted = blocks()
            assertEquals(listOf("", ""), persisted.map { it.content })
            assertEquals(firstId, persisted.first().id)
            val secondId = persisted.last().id
            assertTrue(secondId != firstId)
            assertEquals(secondId, model.journalEdits.state.value?.focus)
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1
            }
            val nextField = compose.onNode(hasSetTextAction() and isFocused())
            nextField.assertIsDisplayed()
            compose.onNodeWithContentDescription(addLabel).assertDoesNotExist()
            compose.onNodeWithText(addLabel).assertDoesNotExist()
            compose.onNodeWithTag("journal-empty-day-bullet:$today", useUnmergedTree = true).assertDoesNotExist()

            nextField.performTextInput(followUp)
            compose.waitUntil(15_000) { blocks().map { it.content } == listOf("", followUp) }
            val edited = blocks()
            assertEquals(listOf("", followUp), edited.map { it.content })
            assertEquals(listOf(firstId, secondId), edited.map { it.id })
        }
    }

    @Test
    fun filterHiddenPopulatedDayDoesNotOfferTheEmptyDayAddBlock() {
        val older = today.minusDays(2)
        withJournal(listOf(older to "Only a plain note")) { _, _, _ ->
            heading(today).performClick()
            val month = TimeReportMonth.containing(today, calendar, ZoneOffset.UTC)
            if (older < month.first) {
                compose.onNodeWithContentDescription(label(R.string.time_report_previous_month)).performClick()
            }
            compose.onNodeWithContentDescription(calendar.formatDay(older, locale)).performClick()
            heading(older).assertIsDisplayed()
            compose.waitUntil(10_000) { compose.onNodeWithText("Only a plain note").isDisplayed() }
            listOf(
                R.string.journal_calendar,
                R.string.journal_filters,
                R.string.journal_settings,
            ).forEach {
                compose.onNodeWithContentDescription(label(it)).assertDoesNotExist()
            }

            val scroll = compose.onNode(hasScrollToIndexAction())
            scroll.performTouchInput {
                swipeDown(startY = height * 0.35f, endY = height * 0.65f, durationMillis = 200)
            }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription(label(R.string.journal_filters))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            compose.onNodeWithContentDescription(label(R.string.journal_filters)).performClick()
            compose.onNodeWithText(label(R.string.journal_filter_tasks)).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Only a plain note").fetchSemanticsNodes().isEmpty()
            }
            compose.onNodeWithContentDescription(label(R.string.journal_add_block)).assertDoesNotExist()
            compose.onNodeWithText(label(R.string.journal_add_block)).assertDoesNotExist()
            compose.onNodeWithTag("journal-empty-day-bullet:$older", useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithTag("journal-write-area:$older").assertExists()
        }
    }

    private fun assertTwoGestureHeaderReveal(continuous: Boolean) {
        val entries = (1L..3L).map { today.minusDays(it) to "day $it" }
        withJournal(entries, continuous = continuous) { _, _, _ ->
            val scroll = compose.onNode(hasScrollToIndexAction())
            val toolLabels = listOf(
                R.string.journal_previous_day,
                R.string.journal_next_day,
                R.string.journal_calendar,
                R.string.journal_filters,
                R.string.journal_settings,
            )
            fun toolsPresent() = toolLabels.all {
                compose.onAllNodesWithContentDescription(label(it)).fetchSemanticsNodes().isNotEmpty()
            }
            fun assertToolsHidden() {
                toolLabels.forEach {
                    compose.onNodeWithContentDescription(label(it)).assertDoesNotExist()
                }
            }
            fun position() = scroll.fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].value()
            fun waitAtTop() {
                compose.waitUntil(10_000) { position() <= 0.5f }
                compose.waitForIdle()
            }
            fun pullDown() {
                scroll.performTouchInput {
                    swipeDown(startY = height * 0.20f, endY = height * 0.80f, durationMillis = 120)
                }
                compose.waitForIdle()
            }
            fun returnToTopInOneGesture() {
                scroll.performTouchInput {
                    swipeDown(startY = height * 0.08f, endY = height * 0.92f, durationMillis = 90)
                }
                waitAtTop()
            }

            compose.waitForIdle()
            assertToolsHidden()

            // Load the lazily fetched historical day before using its semantic index.
            revealThrough(today.minusDays(1))
            assertToolsHidden()
            // A gesture that starts in history and returns to position 0 only scrolls.
            scroll.performScrollToIndex(dayIndex(today.minusDays(1)))
            compose.waitUntil(10_000) { dayAligned(today.minusDays(1)) }
            compose.waitForIdle()
            assertTrue(position() > 0f)
            returnToTopInOneGesture()
            assertToolsHidden()

            // A separate pull that starts and ends at position 0 reveals the anchor controls.
            pullDown()
            compose.waitUntil(10_000) { toolsPresent() }
            compose.waitForIdle()
            toolLabels.forEach {
                compose.onNodeWithContentDescription(label(it)).assertIsDisplayed()
            }

            // With the tools visible at Today position 0, the first swipe toward
            // history only hides the tools and is fully consumed.
            scroll.performTouchInput {
                swipeUp(startY = height * 0.80f, endY = height * 0.20f, durationMillis = 120)
            }
            compose.waitUntil(10_000) { !toolsPresent() }
            compose.waitForIdle()
            assertToolsHidden()
            assertTrue(position() <= 0.5f)

            // A separate swipe is required to navigate into history.
            scroll.performTouchInput {
                swipeUp(startY = height * 0.80f, endY = height * 0.20f, durationMillis = 120)
            }
            compose.waitUntil(10_000) { position() > 0f }
            compose.waitForIdle()
            assertToolsHidden()
            assertTrue(position() > 0f)

            // Returning to the top in one continued gesture keeps them hidden.
            returnToTopInOneGesture()
            assertToolsHidden()

            // Only the next deliberate pull-down beginning at position 0 reveals them.
            pullDown()
            compose.waitUntil(10_000) { toolsPresent() }
            compose.waitForIdle()
            toolLabels.forEach {
                compose.onNodeWithContentDescription(label(it)).assertIsDisplayed()
            }
        }
    }

    private fun revealThrough(day: LocalDate) {
        val feed = compose.onNode(hasScrollToIndexAction())
        repeat(32) {
            if (dayIndex(day) >= 0) return
            feed.performTouchInput { swipeUp(durationMillis = 150) }
        }
        assertTrue("Expected to reach $day", dayIndex(day) >= 0)
    }

    @Test
    fun journalShowsCompletedTimeOnlyOnTheMatchingDayAndExpandsReadOnly() {
        val prior = today.minusDays(1)
        val section = compose.onNodeWithText(label(R.string.journal_tracked_time))
        val study = compose.onNodeWithText("مطالعه")
        val write = compose.onNodeWithText("نوشتن")
        withJournal(listOf(prior to "Yesterday's note"), seed = { graph, session, zone ->
            for ((name, hour) in listOf("مطالعه" to 10, "نوشتن" to 11)) {
                val activity = UUID.randomUUID().toString()
                val start = prior.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
                check(graph.writeTimeTracking(session, TimeTrackingRequest(activity, TimeTrackingChange.AddActivity(name)))
                    is GraphResult.Ok)
                check(graph.writeTimeTracking(session, TimeTrackingRequest(UUID.randomUUID().toString(),
                    TimeTrackingChange.AddInterval(activity, start, start + Duration.ofMinutes(15).toMillis())))
                    is GraphResult.Ok)
            }
        }) { height, _, _ ->
            compose.runOnIdle { height.value = 520.dp }
            val previous = compose.onNodeWithText(label(R.string.journal_previous_days))
            previous.assertDoesNotExist()
            section.assertDoesNotExist()
            revealThrough(prior)
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(dayIndex(prior))
            compose.waitUntil(10_000) { section.isDisplayed() }
            compose.onNodeWithText(formatElapsed(Duration.ofMinutes(30), locale, keepHours = true)).assertIsDisplayed()
            study.assertDoesNotExist()
            write.assertDoesNotExist()
            section.performClick()
            compose.waitUntil(10_000) { write.isDisplayed() }
            study.assertIsDisplayed()
            write.assertIsDisplayed()
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
            section.performClick()
            study.assertDoesNotExist()
            write.assertDoesNotExist()
        }
    }

    private fun heading(day: LocalDate) = compose.onNodeWithTag("date-card:$day")

    private fun headingDisplayed(day: LocalDate): Boolean =
        runCatching { heading(day).isDisplayed() }.getOrDefault(false)

    private fun dayAligned(day: LocalDate): Boolean {
        val viewport = runCatching {
            compose.onNode(hasScrollToIndexAction()).getUnclippedBoundsInRoot()
        }.getOrNull() ?: return false
        val footer = runCatching {
            compose.onNodeWithTag("day-end:$day", useUnmergedTree = true).getUnclippedBoundsInRoot()
        }.getOrNull() ?: return false
        return abs((footer.bottom - viewport.bottom).value) <= 2f
    }

    private fun localizedContext(locale: Locale): Context {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val configuration = Configuration(app.resources.configuration).apply { setLocale(locale) }
        return app.createConfigurationContext(configuration)
    }

    private fun label(id: Int, locale: Locale = this.locale) = localizedContext(locale).getString(id)

    private fun dayIndex(day: LocalDate): Int {
        val feed = compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
        return feed.config[SemanticsProperties.IndexForKey]("heading:$day")
    }

    private fun withJournal(
        entries: List<Pair<LocalDate, String>>,
        blank: LocalDate? = null,
        parents: Map<String, String> = emptyMap(),
        continuous: Boolean = false,
        keyboard: Int? = null,
        screenKey: MutableState<Int>? = null,
        locale: Locale = this.locale,
        calendar: WorkspaceCalendar = this.calendar,
        direction: LayoutDirection = if (locale.language == "fa") LayoutDirection.Rtl else LayoutDirection.Ltr,
        seed: suspend (AndroidGraph, SessionId, ZoneId) -> Unit = { _, _, _ -> },
        toolbarSettings: JournalToolbarSettings? = null,
        initialHeight: Dp = 320.dp,
        viewportModifier: @Composable () -> Modifier = { Modifier },
        test: (MutableState<Dp>, NoteViewModel, SessionId) -> Unit,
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
        val preferencesStore = app.getSharedPreferences("journal_presentation", Context.MODE_PRIVATE)
        val toolbarKey = toolbarSettings?.let { "journal-toolbar-test-${UUID.randomUUID()}" }
        var graphPreferenceKey: String? = null
        try {
            val graph = AndroidGraph(fixture)
            val id = runBlocking {
                try {
                    val created = graph.createGraph(null, "Fixture") as GraphResult.Ok
                    val active = checkNotNull(created.value.active)
                    val ids = mutableMapOf<String, Pair<LocalDate, String>>()
                    for ((day, text) in entries) {
                        val blockId = UUID.randomUUID().toString()
                        check(graph.appendJournalBlock(active.sessionId, day.toString(), blockId, text) is GraphResult.Ok)
                        if (parents.isNotEmpty()) ids[text] = day to blockId
                    }
                    for ((child, parent) in parents) {
                        val (day, blockId) = ids.getValue(child)
                        val (parentDay, parentId) = ids.getValue(parent)
                        check(day == parentDay)
                        check(graph.moveJournalSubtrees(active.sessionId, day.toString(), listOf(blockId), parentId,
                            JournalDropPlacement.INSIDE) is GraphResult.Ok)
                    }
                    if (blank != null) {
                        check(graph.startJournalLine(active.sessionId, blank.toString(),
                            UUID.randomUUID().toString()) is GraphResult.Ok)
                    }
                    seed(graph, active.sessionId, TimeReportPreferences(app).read().zone())
                    active.note.graphId
                } finally { graph.close() }
            }
            val preferenceKey = id.value
            graphPreferenceKey = preferenceKey
            val preferences = JournalPreferences(app)
            preferences.save(preferenceKey, preferences.read(preferenceKey).copy(continuous = continuous))
            val model = runBlocking(Dispatchers.Main) {
                ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(application))[NoteViewModel::class.java]
            }
            val editor = runBlocking {
                withTimeout(15000) {
                    val first = model.state.filterIsInstance<NoteScreenState.Available>().first()
                    if (first.editor == null) withContext(Dispatchers.Main) { model.openGraph(id) }
                    checkNotNull(model.state.filterIsInstance<NoteScreenState.Available>().first { it.editor != null }.editor)
                }
            }
            // GraphWorkspace owns this lifecycle in the app; direct JournalScreen tests
            // must enter the same editing/recovery state before composing rows.
            runBlocking(Dispatchers.Main) {
                model.journal.enter(editor.key.sessionId, editor.note.graphId)
                model.journalEdits.enter(editor.key.sessionId)
            }
            val configuration = Configuration(app.resources.configuration).apply { setLocale(locale) }
            keyboard?.let { configuration.keyboard = it }
            val localized = app.createConfigurationContext(configuration)
            val context = if (toolbarKey == null || toolbarSettings == null) localized else {
                object : ContextWrapper(localized) {
                    override fun getApplicationContext(): Context = this
                    override fun getSharedPreferences(name: String, mode: Int) =
                        super.getSharedPreferences(if (name == "journal_toolbar") toolbarKey else name, mode)
                }.also { JournalToolbarPreferences(it).save(toolbarSettings) }
            }
            val height = mutableStateOf(initialHeight)
            compose.setContent {
                CompositionLocalProvider(
                    LocalContext provides context,
                    LocalResources provides context.resources,
                    LocalWorkspaceCalendar provides calendar,
                    LocalConfiguration provides configuration,
                    LocalLayoutDirection provides direction,
                ) {
                    key(screenKey?.value ?: 0) {
                        MaterialTheme { Box(viewportModifier().height(height.value)) { JournalScreen(editor, model, onOpenPage = {}) } }
                    }
                }
            }
            compose.waitUntil(15_000) {
                model.journal.state.value?.let { it.session == editor.key.sessionId && it.ready } == true &&
                    model.journalEdits.state.value?.let { it.session == editor.key.sessionId && it.ready } == true
            }
            test(height, model, editor.key.sessionId)
            compose.onNodeWithText(label(R.string.workspace_loading, locale)).assertDoesNotExist()
        } finally {
            toolbarKey?.let { app.deleteSharedPreferences(it) }
            graphPreferenceKey?.let { key ->
                preferencesStore.edit().remove("continuous:$key").remove("related:$key")
                    .remove("tracked:$key").remove("habits:$key").apply()
            }
            runBlocking(Dispatchers.Main) { store.clear() }
            dir.deleteRecursively()
        }
    }
}
