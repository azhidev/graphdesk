package org.graphdesk.android

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.graphdesk.ffi.JournalBlockAction
import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class JournalRemovalFocusTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun journalBackspaceKeepsTheImeVisible() = checkRemoval(journal = true)
    @Test fun ordinaryPageBackspaceKeepsTheImeVisible() = checkRemoval(journal = false)

    @Test
    fun journalEnterSplitAndInsertBeforeKeepTheImeVisible() {
        val marker = "سلام GraphDesk"
        val continued = "ادامه"
        val before = "پیگیری"
        val harness = newImeHarness(journal = true) { model, session, page ->
            val editor = model.journalEdits
            val states = editor.state.filterNotNull()
            withContext(Dispatchers.Main) { editor.startLine(session, page.editScope) }
            val first = checkNotNull(states.first { it.focus != null }.focus)
            withContext(Dispatchers.Main) {
                editor.change(session, first, TextFieldValue(marker))
                editor.exit(session)
            }
            states.first { it.focus == null && it.working.isEmpty() && it.edits[first]?.base?.content == marker }
            first
        }
        try {
            val firstId = harness.prepared
            val date = checkNotNull(harness.page.journalDate)
            fun blocks() = (runBlocking { harness.model.workspaceJournal(harness.session, date) } as GraphResult.Ok)
                .value!!.blocks
            fun persisted() = blocks().map { it.content }

            setImeContent(harness)
            compose.waitUntil(5_000) { compose.onAllNodes(hasText(marker)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(marker).performClick()
            compose.waitUntil(5_000) { harness.imeHeight.get() > 0 }
            settleIme()
            compose.runOnIdle { harness.minimum.set(harness.imeHeight.get()) }
            compose.waitUntil(5_000) { harness.model.journalEdits.state.value?.focus == firstId }
            compose.runOnIdle {
                harness.model.journalEdits.change(
                    harness.session, firstId, TextFieldValue(marker, TextRange(marker.length)),
                )
            }
            compose.waitForIdle()

            val focusedField = compose.onNode(hasSetTextAction() and isFocused())
            focusedField.assertExists()
            focusedField.performKeyInput { pressKey(Key.Enter) }
            compose.waitUntil(10_000) {
                val persistedBlocks = blocks()
                val state = harness.model.journalEdits.state.value
                persistedBlocks.map { it.content } == listOf(marker, "") &&
                    persistedBlocks.first().id == firstId &&
                    state?.let {
                        it.focus == persistedBlocks.last().id &&
                            it.enteringId == null && it.structureTarget == null
                    } == true
            }
            val split = blocks()
            val secondId = checkNotNull(harness.model.journalEdits.state.value?.focus)
            assertEquals(listOf(marker, ""), split.map { it.content })
            assertEquals(listOf(firstId, secondId), split.map { it.id })

            compose.waitUntil(5_000) {
                val focused = compose.onAllNodes(hasSetTextAction() and isFocused())
                focused.fetchSemanticsNodes().size == 1 &&
                    compose.onAllNodes(hasSetTextAction() and isFocused() and hasText(marker))
                        .fetchSemanticsNodes().isEmpty()
            }
            compose.onNode(hasSetTextAction() and isFocused()).performTextInput(continued)
            compose.waitUntil(10_000) { persisted() == listOf(marker, continued) }

            compose.onNodeWithText(marker).performClick()
            compose.waitUntil(5_000) {
                harness.model.journalEdits.state.value?.focus == firstId &&
                    compose.onAllNodes(hasSetTextAction() and isFocused() and hasText(marker))
                        .fetchSemanticsNodes().isNotEmpty()
            }
            compose.runOnIdle {
                harness.model.journalEdits.change(harness.session, firstId, TextFieldValue(marker, TextRange.Zero))
            }
            compose.waitForIdle()
            compose.onNode(hasSetTextAction() and isFocused() and hasText(marker))
                .performKeyInput { pressKey(Key.Enter) }
            compose.waitUntil(10_000) {
                val persistedBlocks = blocks()
                val state = harness.model.journalEdits.state.value
                persistedBlocks.map { it.content } == listOf("", marker, continued) &&
                    persistedBlocks[1].id == firstId && persistedBlocks[2].id == secondId &&
                    state?.let {
                        it.focus == persistedBlocks.first().id &&
                            it.focus != firstId && it.focus != secondId &&
                            it.enteringId == null && it.structureTarget == null
                    } == true
            }
            val afterInsert = blocks()
            val insertedId = afterInsert.first().id
            assertEquals(listOf("", marker, continued), afterInsert.map { it.content })
            assertEquals(listOf(insertedId, firstId, secondId), afterInsert.map { it.id })
            assertEquals(insertedId, harness.model.journalEdits.state.value?.focus)

            compose.waitUntil(5_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1 &&
                    compose.onAllNodes(hasSetTextAction() and isFocused() and hasText(marker))
                        .fetchSemanticsNodes().isEmpty() &&
                    compose.onAllNodes(hasSetTextAction() and isFocused() and hasText(continued))
                        .fetchSemanticsNodes().isEmpty()
            }
            compose.onNode(hasSetTextAction() and isFocused()).performTextInput(before)
            compose.waitUntil(10_000) { persisted() == listOf(before, marker, continued) }
            val finalBlocks = blocks()
            assertEquals(listOf(before, marker, continued), finalBlocks.map { it.content })
            assertEquals(listOf(insertedId, firstId, secondId), finalBlocks.map { it.id })

            settleIme()
            assertTrue(
                "IME dipped during Enter split or insert-before handoff " +
                    "(min=${harness.minimum.get()}, current=${harness.imeHeight.get()})",
                harness.minimum.get() > harness.imeHeight.get() / 2 && harness.imeHeight.get() > 0,
            )
        } finally {
            disposeHarness(harness)
        }
    }

    @Test
    fun journalBlankFirstBlockEnterKeepsTheImeVisible() {
        val followUp = "Second note"
        val harness = newImeHarness(journal = true) { _, _, _ -> }
        try {
            val date = checkNotNull(harness.page.journalDate)
            fun blocks() = (runBlocking { harness.model.workspaceJournal(harness.session, date) } as GraphResult.Ok)
                .value!!.blocks
            fun persisted() = blocks().map { it.content }

            setImeContent(harness)
            val captureLabel = compose.activity.getString(R.string.journal_capture)
            compose.waitUntil(5_000) {
                compose.onAllNodesWithContentDescription(captureLabel).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithTag("journal-write-area:$date").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(persisted().isEmpty())
            compose.onNodeWithTag("journal-write-area:$date").assertExists().performClick()
            compose.waitUntil(5_000) {
                harness.model.journalEdits.state.value?.focus != null &&
                    compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            val firstId = checkNotNull(harness.model.journalEdits.state.value?.focus)
            assertEquals(
                setOf(firstId),
                runBlocking { harness.model.journalEdits.pendingBlockIds(harness.session, date).first() },
            )
            assertTrue(persisted().isEmpty())
            compose.waitUntil(5_000) { harness.imeHeight.get() > 0 }
            settleIme()
            compose.runOnIdle { harness.minimum.set(harness.imeHeight.get()) }

            val focusedField = compose.onNode(hasSetTextAction() and isFocused())
            focusedField.assertExists()
            focusedField.performKeyInput { pressKey(Key.Enter) }
            compose.waitUntil(10_000) {
                val persistedBlocks = blocks()
                val state = harness.model.journalEdits.state.value
                persistedBlocks.map { it.content } == listOf("", "") &&
                    persistedBlocks.first().id == firstId &&
                    state?.let {
                        it.focus == persistedBlocks.last().id && it.focus != firstId &&
                            it.enteringId == null && it.structureTarget == null
                    } == true &&
                    runBlocking {
                        harness.model.journalEdits.pendingBlockIds(harness.session, date).first()
                    }.isEmpty()
            }
            val materialized = blocks()
            assertEquals(listOf("", ""), materialized.map { it.content })
            assertEquals(firstId, materialized.first().id)
            val secondId = materialized.last().id
            assertTrue(secondId != firstId)
            assertEquals(secondId, harness.model.journalEdits.state.value?.focus)

            compose.waitUntil(5_000) {
                harness.model.journalEdits.state.value?.focus == secondId &&
                    compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1
            }
            val nextField = compose.onNode(hasSetTextAction() and isFocused())
            nextField.assertExists()
            nextField.performTextInput(followUp)
            compose.waitUntil(10_000) { persisted() == listOf("", followUp) }
            val edited = blocks()
            assertEquals(listOf("", followUp), edited.map { it.content })
            assertEquals(listOf(firstId, secondId), edited.map { it.id })
            assertTrue(runBlocking {
                harness.model.journalEdits.pendingBlockIds(harness.session, date).first()
            }.isEmpty())

            settleIme()
            assertTrue(
                "IME dipped during blank first-block Enter handoff " +
                    "(min=${harness.minimum.get()}, current=${harness.imeHeight.get()})",
                harness.minimum.get() > harness.imeHeight.get() / 2 && harness.imeHeight.get() > 0,
            )
        } finally {
            disposeHarness(harness)
        }
    }

    @Test
    fun journalKeyboardToolbarKeepsCompositionAndBoundsAcrossEnterAndBackspace() {
        val marker = "سلام GraphDesk"
        val harness = newImeHarness(journal = true) { model, session, page ->
            val editor = model.journalEdits
            val states = editor.state.filterNotNull()
            withContext(Dispatchers.Main) { editor.startLine(session, page.editScope) }
            val first = checkNotNull(states.first { it.focus != null }.focus)
            withContext(Dispatchers.Main) {
                editor.change(session, first, TextFieldValue(marker))
                editor.exit(session)
            }
            states.first { it.focus == null && it.working.isEmpty() && it.edits[first]?.base?.content == marker }
            first
        }
        try {
            val firstId = harness.prepared
            val date = checkNotNull(harness.page.journalDate)
            fun blocks() = (runBlocking { harness.model.workspaceJournal(harness.session, date) } as GraphResult.Ok)
                .value!!.blocks
            setImeContent(harness)
            compose.waitUntil(5_000) { compose.onAllNodes(hasText(marker)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(marker).performClick()
            compose.waitUntil(5_000) {
                harness.model.journalEdits.state.value?.focus == firstId &&
                    harness.imeHeight.get() > 0 &&
                    compose.onAllNodesWithTag("journal-keyboard-tools").fetchSemanticsNodes().isNotEmpty()
            }
            settleIme()
            compose.runOnIdle { harness.minimum.set(harness.imeHeight.get()) }
            val toolbar = compose.onNodeWithTag("journal-keyboard-tools")
            val before = toolbar.fetchSemanticsNode()
            val beforeBounds = before.boundsInRoot
            val sourceTop = compose.onNode(hasSetTextAction() and isFocused() and hasText(marker))
                .fetchSemanticsNode().boundsInRoot.top

            compose.runOnIdle {
                harness.model.journalEdits.change(
                    harness.session, firstId, TextFieldValue(marker, TextRange(marker.length)),
                )
            }
            compose.waitForIdle()
            compose.onNode(hasSetTextAction() and isFocused()).performKeyInput { pressKey(Key.Enter) }
            compose.waitUntil(10_000) {
                val persisted = blocks()
                val state = harness.model.journalEdits.state.value
                persisted.map { it.content } == listOf(marker, "") &&
                    state?.let {
                        it.focus == persisted.last().id && it.focus != firstId &&
                            it.structureTarget == null && it.enteringId == null
                    } == true &&
                    compose.onAllNodesWithTag("journal-keyboard-tools").fetchSemanticsNodes().isNotEmpty()
            }
            val afterEnter = toolbar.fetchSemanticsNode()
            val restingSource = compose.onNodeWithText(marker).fetchSemanticsNode()
            assertTrue(
                "Enter moved the visible source instead of retaining the viewport anchor",
                kotlin.math.abs(restingSource.boundsInRoot.top - sourceTop) <=
                    4f * compose.activity.resources.displayMetrics.density,
            )
            assertEquals("Enter must not remount the keyboard toolbar", before.id, afterEnter.id)
            assertTrue(
                "Enter shifted the keyboard toolbar bounds",
                kotlin.math.abs(afterEnter.boundsInRoot.top - beforeBounds.top) < 2f &&
                    kotlin.math.abs(afterEnter.boundsInRoot.height - beforeBounds.height) < 2f,
            )
            val secondId = checkNotNull(harness.model.journalEdits.state.value?.focus)
            assertTrue(secondId != firstId)
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1
            }

            compose.onNode(hasSetTextAction() and isFocused()).performKeyInput { pressKey(Key.Backspace) }
            compose.waitUntil(10_000) {
                val persisted = blocks()
                val state = harness.model.journalEdits.state.value
                persisted.map { it.id } == listOf(firstId) &&
                    state?.let {
                        it.focus == firstId && it.structureTarget == null && it.enteringId == null
                    } == true &&
                    compose.onAllNodesWithTag("journal-keyboard-tools").fetchSemanticsNodes().isNotEmpty()
            }
            val afterBackspace = toolbar.fetchSemanticsNode()
            assertEquals("Backspace must not remount the keyboard toolbar", before.id, afterBackspace.id)
            assertTrue(
                "Backspace shifted the keyboard toolbar bounds",
                kotlin.math.abs(afterBackspace.boundsInRoot.top - beforeBounds.top) < 2f &&
                    kotlin.math.abs(afterBackspace.boundsInRoot.height - beforeBounds.height) < 2f,
            )
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused() and hasText(marker))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            settleIme()
            assertTrue(
                "IME dipped during toolbar stability handoffs " +
                    "(min=${harness.minimum.get()}, current=${harness.imeHeight.get()})",
                harness.minimum.get() > harness.imeHeight.get() / 2 && harness.imeHeight.get() > 0,
            )
        } finally {
            disposeHarness(harness)
        }
    }

    @Test
    fun journalSoleEmptyTodoBackspaceConvertsInPlaceAndKeepsFocusAndIme() {
        val marker = "Solo task"
        val harness = newImeHarness(journal = true) { model, session, page ->
            val editor = model.journalEdits
            val states = editor.state.filterNotNull()
            val date = checkNotNull(page.journalDate)
            withContext(Dispatchers.Main) { editor.startLine(session, date) }
            val first = checkNotNull(states.first { it.focus != null }.focus)
            val block = checkNotNull(
                states.first { state ->
                    state.structureTarget == null &&
                        state.structureResult?.outline?.blocks?.any { it.id == first } == true
                }.structureResult?.outline?.blocks?.first { it.id == first },
            )
            withContext(Dispatchers.Main) {
                editor.change(session, first, TextFieldValue(marker))
                editor.toggleTodo(session, date, block)
            }
            states.first { state ->
                state.structureTarget == null && state.enteringId == null &&
                    state.structureResult?.outline?.blocks?.singleOrNull()?.let {
                        it.id == first && it.taskStatus == "todo" && it.content == marker
                    } == true
            }
            withContext(Dispatchers.Main) { editor.exit(session) }
            first
        }
        try {
            val id = harness.prepared
            val date = checkNotNull(harness.page.journalDate)
            setImeContent(harness)
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(marker).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(marker).performClick()
            compose.waitUntil(10_000) {
                val state = harness.model.journalEdits.state.value
                state?.focus == id && state.edits[id]?.value?.text == marker &&
                    harness.imeHeight.get() > 0 &&
                    compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            settleIme()
            compose.runOnIdle { harness.minimum.set(harness.imeHeight.get()) }
            compose.onNode(hasSetTextAction() and isFocused()).performTextReplacement("")
            compose.waitUntil(10_000) {
                harness.model.journalEdits.state.value?.edits?.get(id)?.value?.text == ""
            }
            val focusedField = compose.onNode(hasSetTextAction() and isFocused())
            focusedField.assertExists()
            focusedField.performKeyInput { pressKey(Key.Backspace) }
            compose.waitUntil(10_000) {
                val outline = runBlocking { harness.model.workspaceJournal(harness.session, date) } as? GraphResult.Ok
                val block = outline?.value?.blocks?.singleOrNull()
                val state = harness.model.journalEdits.state.value
                block?.let { it.id == id && it.content.isEmpty() && it.taskStatus == null } == true &&
                    state?.let {
                        it.focus == id && it.structureTarget == null && it.enteringId == null
                    } == true
            }
            settleIme()
            assertTrue(
                "IME dipped during sole TODO Backspace in-place conversion " +
                    "(min=${harness.minimum.get()}, current=${harness.imeHeight.get()})",
                harness.minimum.get() > harness.imeHeight.get() / 2 && harness.imeHeight.get() > 0,
            )
            assertTrue(harness.model.journalEdits.state.value?.focus == id)
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1
            }
            compose.onNode(hasSetTextAction() and isFocused()).performTextInput("Next")
            compose.waitUntil(10_000) {
                val outline = runBlocking { harness.model.workspaceJournal(harness.session, date) } as? GraphResult.Ok
                val block = outline?.value?.blocks?.singleOrNull()
                block?.let { it.id == id && it.content == "Next" && it.taskStatus == null } == true
            }
        } finally {
            disposeHarness(harness)
        }
    }

    @Test
    fun journalEditingGutterSwipeKeepsImeFocusAndDraftAndBodySwipeDoesNotMutate() {
        val firstText = "First note"
        val targetText = "Target base"
        val harness = newImeHarness(journal = true) { model, session, page ->
            val date = checkNotNull(page.journalDate)
            val editor = model.journalEdits
            val states = editor.state.filterNotNull()
            withContext(Dispatchers.Main) { editor.startLine(session, date) }
            val first = checkNotNull(states.first { it.focus != null && it.structureTarget == null }.focus)
            withContext(Dispatchers.Main) {
                editor.change(session, first, TextFieldValue(firstText))
                editor.exit(session)
            }
            states.first { it.focus == null && it.working.isEmpty() && it.edits[first]?.base?.content == firstText }
            withContext(Dispatchers.Main) { editor.startLine(session, date) }
            val target = checkNotNull(
                states.first { it.focus != null && it.focus != first && it.structureTarget == null }.focus,
            )
            withContext(Dispatchers.Main) {
                editor.change(session, target, TextFieldValue(targetText))
                editor.exit(session)
            }
            states.first { it.focus == null && it.working.isEmpty() && it.edits[target]?.base?.content == targetText }
            first to target
        }
        try {
            val (firstId, targetId) = harness.prepared
            val date = checkNotNull(harness.page.journalDate)
            fun blocks() = (runBlocking { harness.model.workspaceJournal(harness.session, date) } as GraphResult.Ok)
                .value!!.blocks
            fun snapshot() = blocks().map { Triple(it.id, it.parentId, it.taskStatus) }
            val rtl = compose.activity.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
            val density = compose.activity.resources.displayMetrics.density
            val feed = compose.onNode(hasScrollToIndexAction())

            setImeContent(harness)
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(targetText).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(targetText).performClick()
            compose.waitUntil(10_000) {
                val state = harness.model.journalEdits.state.value
                state?.focus == targetId && state.edits[targetId]?.value?.text == targetText &&
                    harness.imeHeight.get() > 0 &&
                    compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1
            }
            settleIme()
            compose.runOnIdle { harness.minimum.set(harness.imeHeight.get()) }

            val draft = "Target draft"
            compose.onNode(hasSetTextAction() and isFocused()).performTextReplacement(draft)
            compose.waitUntil(10_000) {
                harness.model.journalEdits.state.value?.edits?.get(targetId)?.value?.text == draft
            }
            compose.waitForIdle()

            // The editable text body belongs to the native field: a horizontal
            // drag there must not trigger indent/task swipes or alter stored blocks.
            val beforeBody = snapshot()
            compose.onNode(hasSetTextAction() and isFocused()).performTouchInput {
                val y = height / 2f
                if (rtl) swipe(Offset(width * 0.2f, y), Offset(width * 0.8f, y), durationMillis = 240)
                else swipe(Offset(width * 0.8f, y), Offset(width * 0.2f, y), durationMillis = 240)
            }
            compose.waitForIdle()
            assertEquals(beforeBody, snapshot())
            val afterBody = checkNotNull(harness.model.journalEdits.state.value)
            assertEquals(targetId, afterBody.focus)
            assertEquals(draft, afterBody.edits[targetId]?.value?.text)
            assertEquals(null, afterBody.edits[targetId]?.value?.composition)
            compose.onNode(hasSetTextAction() and isFocused() and hasText(draft)).assertExists()
            assertTrue(harness.imeHeight.get() > 0)

            val composingText = "Target سلام"
            val composingRange = TextRange(7, composingText.length)
            val composingValue = TextFieldValue(
                composingText, selection = TextRange(composingText.length), composition = composingRange,
            )
            compose.runOnIdle {
                harness.model.journalEdits.change(harness.session, targetId, composingValue)
            }
            compose.waitUntil(10_000) {
                val value = harness.model.journalEdits.state.value?.edits?.get(targetId)?.value
                value == composingValue
            }
            compose.waitForIdle()
            compose.onNode(hasSetTextAction() and isFocused() and hasText(composingText)).assertExists()

            fun gutterSwipe(distanceDp: Float) {
                val fieldBounds = compose.onNode(hasSetTextAction() and isFocused()).fetchSemanticsNode().boundsInRoot
                val origin = feed.fetchSemanticsNode().boundsInRoot.topLeft
                val start = Offset(
                    x = (if (rtl) fieldBounds.right + 18f * density else fieldBounds.left - 18f * density) - origin.x,
                    y = fieldBounds.center.y - origin.y,
                )
                val dx = (if (rtl) -distanceDp else distanceDp) * density
                feed.performTouchInput {
                    down(start)
                    moveTo(Offset(start.x + dx, start.y))
                    up()
                }
                compose.waitForIdle()
            }

            // An active block's gutter still owns indent swipes, preserving the
            // in-progress IME composition, selection, focus and draft text.
            gutterSwipe(50f)
            compose.waitUntil(10_000) {
                val state = harness.model.journalEdits.state.value
                if (state == null) false else {
                    val block = state.structureResult?.outline?.blocks?.firstOrNull { it.id == targetId }
                    state.structureTarget == null && state.focus == targetId && block?.parentId == firstId
                }
            }
            compose.waitUntil(10_000) { blocks().first { it.id == targetId }.parentId == firstId }
            compose.waitForIdle()
            val afterIndent = checkNotNull(harness.model.journalEdits.state.value)
            assertEquals(targetId, afterIndent.focus)
            assertEquals(composingValue, afterIndent.edits[targetId]?.value)
            val indented = blocks().first { it.id == targetId }
            assertEquals(firstId, indented.parentId)
            assertEquals(targetText, indented.content)
            compose.onNode(hasSetTextAction() and isFocused() and hasText(composingText)).assertExists()
            assertTrue(harness.imeHeight.get() > 0)

            // The same gutter owns task swipes, and both structure changes leave
            // the active composition and native field state untouched.
            gutterSwipe(160f)
            compose.waitUntil(10_000) {
                val state = harness.model.journalEdits.state.value
                if (state == null) false else {
                    val block = state.structureResult?.outline?.blocks?.firstOrNull { it.id == targetId }
                    state.structureTarget == null && state.focus == targetId && block?.taskStatus == "todo"
                }
            }
            compose.waitUntil(10_000) { blocks().first { it.id == targetId }.taskStatus == "todo" }
            compose.waitForIdle()
            val afterTask = checkNotNull(harness.model.journalEdits.state.value)
            assertEquals(targetId, afterTask.focus)
            assertEquals(composingValue, afterTask.edits[targetId]?.value)
            val tasked = blocks().first { it.id == targetId }
            assertEquals(firstId, tasked.parentId)
            assertEquals(targetText, tasked.content)
            assertEquals("todo", tasked.taskStatus)
            compose.onNode(hasSetTextAction() and isFocused() and hasText(composingText)).assertExists()
            settleIme()
            assertTrue(
                "IME dipped during editing gutter/body gestures " +
                    "(min=${harness.minimum.get()}, current=${harness.imeHeight.get()})",
                harness.minimum.get() > harness.imeHeight.get() / 2 && harness.imeHeight.get() > 0,
            )
        } finally {
            disposeHarness(harness)
        }
    }

    // Requires an enabled software IME (no hardware-only device configuration).
    // Inject the key separately from the real IME inset/animation observation.
    private fun checkRemoval(journal: Boolean) {
        val marker = "سلام GraphDesk"
        val harness = newImeHarness(journal = journal) { model, session, page ->
            val editor = model.journalEdits
            val states = editor.state.filterNotNull()
            withContext(Dispatchers.Main) { editor.startLine(session, page.editScope) }
            val first = checkNotNull(states.first { it.focus != null }.focus)
            withContext(Dispatchers.Main) {
                editor.change(session, first, TextFieldValue(marker))
                editor.changeStructure(session, first, JournalBlockAction.INSERT_AFTER)
            }
            val result = checkNotNull(states.first { it.focus != null && it.focus != first }.structureResult)
            withContext(Dispatchers.Main) { editor.exit(session) }
            result
        }
        try {
            val inserted = harness.prepared
            val source = inserted.outline.blocks.single { it.id == inserted.focusId }
            val neighbor = inserted.outline.blocks.single { it.content == marker }
            setImeContent(harness)
            compose.waitUntil(5_000) { compose.onAllNodes(hasText(marker)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(marker).performClick()
            compose.waitUntil(5_000) { harness.imeHeight.get() > 0 }
            settleIme()
            val focusedField = compose.onNode(hasSetTextAction() and isFocused())
            focusedField.assertExists()
            // Exercise the same logical-to-native direct handoff used by a row tap.
            compose.runOnIdle {
                harness.minimum.set(harness.imeHeight.get())
                harness.model.journalEdits.begin(harness.session, harness.page.id, harness.page.editScope, source)
            }
            focusedField.performKeyInput { pressKey(Key.Backspace) }
            compose.waitUntil(5_000) {
                harness.model.journalEdits.state.value?.structureResult?.outline?.blocks?.none { it.id == source.id } == true
            }
            compose.onNode(hasSetTextAction() and isFocused() and hasText(marker)).assertExists()
            settleIme()
            assertTrue(
                "IME dipped during direct switch or Backspace handoff (min=${harness.minimum.get()})",
                harness.minimum.get() > harness.imeHeight.get() / 2 && harness.imeHeight.get() > 0,
            )
            assertTrue(harness.model.journalEdits.state.value?.focus == neighbor.id)
        } finally {
            disposeHarness(harness)
        }
    }

    @Test
    fun journalPagePickerFromNonemptyBlockKeepsTitleFocusAndCancelRestoresDraftCursorAndIme() {
        val marker = "Existing note"
        val harness = newImeHarness(journal = true) { model, session, page ->
            val editor = model.journalEdits
            val states = editor.state.filterNotNull()
            withContext(Dispatchers.Main) { editor.startLine(session, page.editScope) }
            val first = checkNotNull(states.first { it.focus != null }.focus)
            withContext(Dispatchers.Main) {
                editor.change(session, first, TextFieldValue(marker))
                editor.exit(session)
            }
            states.first { it.focus == null && it.working.isEmpty() && it.edits[first]?.base?.content == marker }
            first
        }
        try {
            val id = harness.prepared
            val activity = compose.activity
            activity.applicationContext
                .getSharedPreferences("journal_toolbar", android.content.Context.MODE_PRIVATE)
                .edit().clear().commit()
            val date = checkNotNull(harness.page.journalDate)
            setImeContent(harness)
            compose.waitUntil(5_000) { compose.onAllNodesWithText(marker).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(marker).performClick()
            compose.waitUntil(5_000) {
                val state = harness.model.journalEdits.state.value
                state?.focus == id && harness.imeHeight.get() > 0 &&
                    compose.onAllNodesWithTag("journal-keyboard-tools").fetchSemanticsNodes().isNotEmpty()
            }
            settleIme()
            compose.runOnIdle { harness.minimum.set(harness.imeHeight.get()) }
            val caret = TextFieldValue(marker, TextRange(marker.length))
            compose.runOnIdle { harness.model.journalEdits.change(harness.session, id, caret) }
            compose.waitForIdle()

            val pageLabel = activity.getString(R.string.journal_link_page)
            val cancelLabel = activity.getString(R.string.cancel)
            repeat(2) { round ->
                toolbarNode(pageLabel).performClick()
                compose.waitUntil(5_000) {
                    compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1 &&
                        compose.onAllNodes(hasSetTextAction() and isFocused() and hasText(marker))
                            .fetchSemanticsNodes().isEmpty()
                }
                if (round == 0) {
                    compose.onNode(hasSetTextAction() and isFocused()).performTextInput("Draft page")
                    val createLabel = activity.getString(R.string.journal_page_create, "Draft page")
                    compose.waitUntil(5_000) {
                        compose.onAllNodesWithText(createLabel).fetchSemanticsNodes().isNotEmpty()
                    }
                }
                toolbarNode(cancelLabel).performClick()
                compose.waitUntil(5_000) {
                    val state = harness.model.journalEdits.state.value
                    state?.focus == id && state.edits[id]?.value == caret &&
                        compose.onAllNodes(hasSetTextAction() and isFocused() and hasText(marker))
                            .fetchSemanticsNodes().isNotEmpty()
                }
            }
            val blocks = (runBlocking { harness.model.workspaceJournal(harness.session, date) } as GraphResult.Ok)
                .value!!.blocks
            assertEquals(listOf(marker), blocks.map { it.content })
            settleIme()
            assertTrue(harness.imeHeight.get() > 0)
            assertTrue(harness.minimum.get() > harness.imeHeight.get() / 2)
        } finally {
            disposeHarness(harness)
        }
    }

    @Test
    fun journalPagePickerFromEmptyBlockFocusesTitleCancelRestoresEmptyBlockAndIme() {
        val harness = newImeHarness(journal = true) { _, _, _ -> }
        try {
            val activity = compose.activity
            activity.applicationContext
                .getSharedPreferences("journal_toolbar", android.content.Context.MODE_PRIVATE)
                .edit().clear().commit()
            val date = checkNotNull(harness.page.journalDate)
            setImeContent(harness)
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("journal-write-area:$date").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("journal-write-area:$date").performClick()
            compose.waitUntil(5_000) {
                val state = harness.model.journalEdits.state.value
                state?.focus != null && harness.imeHeight.get() > 0 &&
                    compose.onAllNodesWithTag("journal-keyboard-tools").fetchSemanticsNodes().isNotEmpty()
            }
            settleIme()
            compose.runOnIdle { harness.minimum.set(harness.imeHeight.get()) }
            val id = checkNotNull(harness.model.journalEdits.state.value?.focus)
            val pageLabel = activity.getString(R.string.journal_link_page)
            val cancelLabel = activity.getString(R.string.cancel)
            toolbarNode(pageLabel).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1 &&
                    compose.onAllNodesWithText(cancelLabel).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasSetTextAction() and isFocused()).performTextInput("Empty target")
            val createLabel = activity.getString(R.string.journal_page_create, "Empty target")
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(createLabel).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals("", harness.model.journalEdits.state.value?.edits?.get(id)?.value?.text)
            toolbarNode(cancelLabel).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(pageLabel).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1
            }
            val persisted = (runBlocking { harness.model.workspaceJournal(harness.session, date) } as GraphResult.Ok)
                .value!!.blocks
            assertTrue(persisted.isEmpty())
            assertEquals(id, harness.model.journalEdits.state.value?.focus)
            assertEquals("", harness.model.journalEdits.state.value?.edits?.get(id)?.value?.text)
            compose.onNode(hasSetTextAction() and isFocused()).performTextInput("After cancel")
            compose.waitUntil(10_000) {
                val blocks = (runBlocking { harness.model.workspaceJournal(harness.session, date) } as GraphResult.Ok)
                    .value!!.blocks
                blocks.map { it.content } == listOf("After cancel") &&
                    harness.model.journalEdits.state.value?.focus == id
            }
            settleIme()
            assertTrue(harness.imeHeight.get() > 0)
            assertTrue(harness.minimum.get() > harness.imeHeight.get() / 2)
        } finally {
            disposeHarness(harness)
        }
    }

    @Test
    fun journalSelectionPageLinkPreviewsReplacesOnlySelectionAndRestoresBlockFocus() {
        val text = "Hello world"
        val harness = newImeHarness(journal = true) { model, session, page ->
            val editor = model.journalEdits
            val states = editor.state.filterNotNull()
            withContext(Dispatchers.Main) { editor.startLine(session, page.editScope) }
            val first = checkNotNull(states.first { it.focus != null }.focus)
            withContext(Dispatchers.Main) {
                editor.change(session, first, TextFieldValue(text))
                editor.exit(session)
            }
            states.first { it.focus == null && it.working.isEmpty() && it.edits[first]?.base?.content == text }
            first
        }
        try {
            val id = harness.prepared
            val activity = compose.activity
            activity.applicationContext
                .getSharedPreferences("journal_toolbar", android.content.Context.MODE_PRIVATE)
                .edit().clear().commit()
            val date = checkNotNull(harness.page.journalDate)
            setImeContent(harness)
            compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(text).performClick()
            compose.waitUntil(5_000) {
                val state = harness.model.journalEdits.state.value
                state?.focus == id && harness.imeHeight.get() > 0 &&
                    compose.onAllNodesWithTag("journal-keyboard-tools").fetchSemanticsNodes().isNotEmpty()
            }
            settleIme()
            compose.runOnIdle { harness.minimum.set(harness.imeHeight.get()) }
            val selected = TextFieldValue(text, TextRange(6, 11))
            compose.runOnIdle { harness.model.journalEdits.change(harness.session, id, selected) }
            compose.waitForIdle()

            val pageLabel = activity.getString(R.string.journal_link_page)
            val cancelLabel = activity.getString(R.string.cancel)
            toolbarNode(pageLabel).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused() and hasText("world"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            toolbarNode(cancelLabel).performClick()
            compose.waitUntil(5_000) {
                val state = harness.model.journalEdits.state.value
                state?.focus == id && state.edits[id]?.value == selected &&
                    compose.onAllNodes(hasSetTextAction() and isFocused() and hasText(text))
                        .fetchSemanticsNodes().isNotEmpty()
            }

            toolbarNode(pageLabel).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasSetTextAction() and isFocused() and hasText("world"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasSetTextAction() and isFocused()).performTextReplacement("New Target")
            val createLabel = activity.getString(R.string.journal_page_create, "New Target")
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(createLabel).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(createLabel).performClick()
            val previewLabel = activity.getString(R.string.journal_link_replace_preview, "world", "[[New Target]]")
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(previewLabel).fetchSemanticsNodes().isNotEmpty()
            }
            val beforeConfirm = runBlocking { harness.model.workspacePages(harness.session) } as GraphResult.Ok
            assertTrue(beforeConfirm.value.none { it.title == "New Target" })
            compose.onNodeWithText(activity.getString(R.string.journal_link_replace_confirm)).performClick()

            val linked = "Hello [[New Target]]"
            compose.waitUntil(10_000) {
                val state = harness.model.journalEdits.state.value
                val blocks = (runBlocking { harness.model.workspaceJournal(harness.session, date) } as GraphResult.Ok)
                    .value!!.blocks
                state?.focus == id && state.edits[id]?.value?.text == linked &&
                    blocks.map { it.content } == listOf(linked) &&
                    compose.onAllNodes(hasSetTextAction() and isFocused() and hasText(linked))
                        .fetchSemanticsNodes().isNotEmpty()
            }
            val state = checkNotNull(harness.model.journalEdits.state.value)
            assertEquals(TextRange(6 + "[[New Target]]".length), state.edits[id]?.value?.selection)
            val pages = runBlocking { harness.model.workspacePages(harness.session) } as GraphResult.Ok
            assertEquals(1, pages.value.count { it.title == "New Target" })
            settleIme()
            assertTrue(harness.imeHeight.get() > 0)
            assertTrue(harness.minimum.get() > harness.imeHeight.get() / 2)
        } finally {
            disposeHarness(harness)
        }
    }

    @Test
    fun migratedPageIsFirstAtPhoneWidthInEnglishJournal() =
        checkMigratedPagePosition(journal = true, locale = Locale.US, direction = LayoutDirection.Ltr)

    @Test
    fun migratedPageIsFirstAtPhoneWidthInPersianOrdinaryPage() =
        checkMigratedPagePosition(journal = false, locale = Locale.forLanguageTag("fa-IR"), direction = LayoutDirection.Rtl)

    private fun checkMigratedPagePosition(journal: Boolean, locale: Locale, direction: LayoutDirection) {
        val marker = "Toolbar viewport test"
        val harness = newImeHarness(journal) { model, session, page ->
            val editor = model.journalEdits
            val states = editor.state.filterNotNull()
            withContext(Dispatchers.Main) { editor.startLine(session, page.editScope) }
            val id = checkNotNull(states.first { it.focus != null }.focus)
            withContext(Dispatchers.Main) {
                editor.change(session, id, TextFieldValue(marker))
                editor.exit(session)
            }
            states.first { it.focus == null && it.working.isEmpty() && it.edits[id]?.base?.content == marker }
        }
        val app = compose.activity.applicationContext
        val key = "journal-toolbar-test-${UUID.randomUUID()}"
        try {
            val configuration = Configuration(app.resources.configuration).apply {
                setLocale(locale)
                screenWidthDp = 320
            }
            val context = object : ContextWrapper(app.createConfigurationContext(configuration)) {
                override fun getApplicationContext(): Context = this
                override fun getSharedPreferences(name: String, mode: Int) =
                    super.getSharedPreferences(if (name == "journal_toolbar") key else name, mode)
            }
            val saved = JournalToolbarSettings().moveTo(JournalShortcut.Page, 7).setVisible(JournalShortcut.Page, false)
            val store = context.getSharedPreferences("journal_toolbar", Context.MODE_PRIVATE)
            assertTrue(store.edit().putString("order", saved.savedOrder()).putString("hidden", saved.savedHidden())
                .putInt("version", 2).commit())

            compose.setContent {
                CompositionLocalProvider(
                    LocalContext provides context, LocalConfiguration provides configuration,
                    LocalResources provides context.resources, LocalLayoutDirection provides direction,
                ) {
                    MaterialTheme {
                        Box(Modifier.width(320.dp)) {
                            if (journal) JournalScreen(harness.note, harness.model, onOpenPage = {})
                            else WorkspacePageScreen(harness.session, harness.page.id, harness.model, onOpenPage = {}, onBack = {})
                        }
                    }
                }
            }
            compose.waitUntil(5_000) { compose.onAllNodesWithText(marker).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(marker).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("journal-keyboard-tools").fetchSemanticsNodes().isNotEmpty()
            }
            val page = toolbarNode(context.getString(R.string.journal_link_page))
                .assertIsDisplayed().assertWidthIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
            val indent = compose.onNodeWithContentDescription(context.getString(R.string.journal_indent))
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(if (direction == LayoutDirection.Rtl) page.left >= indent.right else page.right <= indent.left)
        } finally {
            app.deleteSharedPreferences(key)
            disposeHarness(harness)
        }
    }

    private fun toolbarNode(label: String) = compose.onNode(
        hasText(label) and hasAnyAncestor(hasTestTag("journal-keyboard-tools")),
    )

    private class ImeHarness<T>(
        val journal: Boolean,
        val application: Application,
        val directory: File,
        val store: ViewModelStore,
        val model: NoteViewModel,
        val note: NoteEditor,
        val session: SessionId,
        val page: WorkspacePage,
        val imeHeight: AtomicInteger,
        val minimum: AtomicInteger,
        val prepared: T,
    )

    private data class ImeSetup<T>(
        val note: NoteEditor,
        val session: SessionId,
        val page: WorkspacePage,
        val prepared: T,
    )

    private fun <T> newImeHarness(
        journal: Boolean,
        prepare: suspend (NoteViewModel, SessionId, WorkspacePage) -> T,
    ): ImeHarness<T> {
        val directory = Files.createTempDirectory(compose.activity.noBackupFilesDir.toPath(), "ime-").toFile()
        val application = object : Application() {
            override fun getNoBackupFilesDir(): File = directory
        }
        val store = ViewModelStore()
        val imeHeight = AtomicInteger()
        val minimum = AtomicInteger(Int.MAX_VALUE)
        try {
            lateinit var model: NoteViewModel
            compose.runOnUiThread {
                WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
                compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                model = ViewModelProvider(
                    store,
                    ViewModelProvider.AndroidViewModelFactory(application),
                )[NoteViewModel::class.java]
            }
            val setup = runBlocking {
                withTimeout(15_000) {
                    model.state.filterIsInstance<NoteScreenState.Available>().first()
                    withContext(Dispatchers.Main) { model.createGraph("IME fixture") }
                    val note = checkNotNull(model.state.filterIsInstance<NoteScreenState.Available>()
                        .first { it.editor != null && !it.changingGraph }.editor)
                    val session = note.key.sessionId
                    val created = if (journal) model.ensureWorkspaceJournal(session, LocalDate.now().toString())
                    else model.createWorkspacePage(session, "Ordinary page")
                    val page: WorkspacePage = when (created) {
                        is GraphResult.Ok -> created.value
                        is GraphResult.Failed -> error("Could not create fixture page: ${created.problem}")
                    }
                    val editor = model.journalEdits
                    val states = editor.state.filterNotNull()
                    withContext(Dispatchers.Main) { editor.enter(session) }
                    states.first { it.ready }
                    val prepared = prepare(model, session, page)
                    ImeSetup(note, session, page, prepared)
                }
            }
            return ImeHarness(
                journal, application, directory, store, model, setup.note, setup.session, setup.page,
                imeHeight, minimum, setup.prepared,
            )
        } catch (t: Throwable) {
            cleanupIme(application, directory, store)
            throw t
        }
    }

    private fun <T> setImeContent(harness: ImeHarness<T>) {
        compose.setContent {
            val ime = WindowInsets.ime
            val density = LocalDensity.current
            LaunchedEffect(ime, density) {
                snapshotFlow { ime.getBottom(density) }.collect { height ->
                    harness.imeHeight.set(height)
                    harness.minimum.updateAndGet { minOf(it, height) }
                }
            }
            MaterialTheme {
                if (harness.journal) JournalScreen(harness.note, harness.model, onOpenPage = {})
                else WorkspacePageScreen(harness.session, harness.page.id, harness.model, onOpenPage = {}, onBack = {})
            }
        }
    }

    private fun settleIme() {
        val settleAt = SystemClock.uptimeMillis() + 500
        compose.waitUntil(2_000) { SystemClock.uptimeMillis() >= settleAt }
    }

    private fun <T> disposeHarness(harness: ImeHarness<T>) {
        cleanupIme(harness.application, harness.directory, harness.store)
    }

    private fun cleanupIme(application: Application, directory: File, store: ViewModelStore) {
        compose.runOnUiThread { store.clear() }
        val probe = AndroidGraph(application)
        runBlocking {
            try {
                withTimeout(5_000) {
                    while (probe.state() == GraphResult.Failed(GraphProblem.InUse)) delay(10)
                }
            } finally {
                probe.close()
            }
        }
        directory.deleteRecursively()
    }
}
