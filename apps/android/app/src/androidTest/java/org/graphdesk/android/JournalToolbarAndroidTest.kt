package org.graphdesk.android

import android.content.Context
import android.content.ContextWrapper
import android.view.ViewConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import kotlin.math.abs
import org.graphdesk.android.JournalShortcut.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class JournalToolbarAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun historyButtonsMirrorTheirPlacementAndRetainTheirOwnActionsAndEnabledStates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val direction = mutableStateOf(LayoutDirection.Ltr)
        val canUndo = mutableStateOf(true)
        val invocations = mutableListOf<String>()
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
                MaterialTheme {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Spacer(Modifier.weight(1f))
                        JournalHistoryButtons(
                            canUndo = canUndo.value, canRedo = !canUndo.value,
                            onUndo = { invocations += "undo" }, onRedo = { invocations += "redo" },
                            horizontalPadding = 8.dp,
                        )
                    }
                }
            }
        }
        val undo = compose.onNodeWithContentDescription(context.getString(R.string.journal_undo))
        val redo = compose.onNodeWithContentDescription(context.getString(R.string.journal_redo))
        for (layout in LayoutDirection.entries) {
            compose.runOnIdle {
                direction.value = layout
                canUndo.value = true
            }
            val undoX = undo.assertIsEnabled().fetchSemanticsNode().boundsInRoot.center.x
            val redoX = redo.assertIsNotEnabled().fetchSemanticsNode().boundsInRoot.center.x
            assertTrue(if (layout == LayoutDirection.Rtl) undoX > redoX else undoX < redoX)
            undo.performClick()
            compose.runOnIdle { canUndo.value = false }
            undo.assertIsNotEnabled()
            redo.assertIsEnabled().performClick()
        }
        compose.runOnIdle { assertEquals(listOf("undo", "redo", "undo", "redo"), invocations) }
    }

    @Test
    fun tomorrowCrossesJalaliMonthAndYearBoundariesWithTheAppCalendar() {
        val calendar = WorkspaceCalendar.Persian
        for ((last, first) in listOf("1403-01-31" to "1403-02-01", "1403-12-30" to "1404-01-01")) {
            val next = JournalShortcut.Tomorrow.dateFrom(checkNotNull(calendar.parseNumericDate(last)))
            assertEquals(first, calendar.numericDate(checkNotNull(next)))
        }
    }

    @Test
    fun migrationPersistsPageOrderAndVisibilityBeforeAnyFurtherCustomization() = withToolbarPreferences { context ->
        val saved = JournalToolbarSettings().moveTo(Page, 7)
            .setVisible(Page, false).setVisible(JournalShortcut.Today, false)
        val store = context.getSharedPreferences("journal_toolbar", Context.MODE_PRIVATE)
        assertTrue(store.edit().putString("order", saved.savedOrder()).putString("hidden", saved.savedHidden())
            .putInt("version", 2).commit())

        val migrated = JournalToolbarPreferences(context).read()
        assertEquals(saved.moveTo(Page, 0).setVisible(Page, true), migrated)
        assertEquals(JournalToolbarSettings.CURRENT_VERSION, store.getInt("version", 0))
        assertEquals(migrated.savedOrder(), store.getString("order", null))
        assertEquals(migrated.savedHidden(), store.getString("hidden", null))
        assertEquals(migrated, JournalToolbarPreferences(context).read())

        JournalToolbarPreferences(context).save(saved)
        assertEquals(saved, JournalToolbarPreferences(context).read())
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun directionalDrawablesMirrorInCompose() {
        val icons = listOf(R.drawable.journal_undo, R.drawable.journal_redo,
            R.drawable.journal_indent, R.drawable.journal_outdent)
        compose.setContent {
            Column {
                for (direction in LayoutDirection.entries) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        Row {
                            for (icon in icons) {
                                Icon(
                                    painterResource(icon), null,
                                    Modifier.testTag("$direction:$icon").size(32.dp).background(Color.White),
                                    tint = Color.Black,
                                )
                            }
                        }
                    }
                }
            }
        }
        for (icon in icons) {
            val ltr = compose.onNodeWithTag("${LayoutDirection.Ltr}:$icon").captureToImage().toPixelMap()
            val rtl = compose.onNodeWithTag("${LayoutDirection.Rtl}:$icon").captureToImage().toPixelMap()
            assertEquals(ltr.width, rtl.width)
            assertEquals(ltr.height, rtl.height)
            var unchangedError = 0f
            var mirroredError = 0f
            for (y in 0 until ltr.height) for (x in 0 until ltr.width) {
                unchangedError += abs(ltr[x, y].red - rtl[x, y].red)
                mirroredError += abs(ltr[x, y].red - rtl[ltr.width - 1 - x, y].red)
            }
            assertTrue("Drawable $icon should be horizontally mirrored in RTL",
                unchangedError > 0f && mirroredError < unchangedError * 0.2f)
        }
    }

    @Test
    fun customizationChangesHiddenOrderAndKeepsTheDraftFocusedInRtl() = withToolbarPreferences { context ->
        val preferences = JournalToolbarPreferences(context)
        val allHidden = JournalToolbarSettings(hidden = JournalShortcut.entries.toSet()).moveTo(Page, 7)
        preferences.save(allHidden)
        val settings = mutableStateOf(JournalToolbarPreferences(context).read())
        val draft = mutableStateOf("یادداشت Draft")
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize()) {
                        Column(Modifier.align(Alignment.Center)) {
                            BasicTextField(draft.value, { draft.value = it }, Modifier.testTag("journal-draft"))
                            JournalToolbarCustomizationButton(settings.value) {
                                settings.value = it
                                preferences.save(it)
                            }
                        }
                    }
                }
            }
        }
        val field = compose.onNodeWithTag("journal-draft")
        field.performClick().assertIsFocused()
        val customize = context.getString(R.string.journal_customize_toolbar)
        compose.onAllNodesWithContentDescription(customize).assertCountEquals(1)
        compose.onNodeWithContentDescription(customize).performClick()

        val indent = context.getString(R.string.journal_indent)
        compose.onNodeWithContentDescription(indent).assertIsOff().performClick().assertIsOn()
        compose.onNodeWithContentDescription(context.getString(R.string.journal_shortcut_move_down, indent)).performClick()
        compose.onNodeWithContentDescription(indent).performClick().assertIsOff()
        compose.onNodeWithContentDescription(indent).performClick().assertIsOn()
        assertEquals(listOf(JournalShortcut.Outdent, JournalShortcut.Indent), settings.value.order.take(2))

        val list = compose.onNode(hasScrollToIndexAction())
        compose.waitForIdle()
        // Reordering keyed rows keeps the moved row visible; reveal the row now
        // above it so the drag source and destination are both on screen.
        list.performScrollToIndex(0)
        compose.waitForIdle()
        val viewport = list.fetchSemanticsNode().boundsInRoot
        val origin = viewport.topLeft
        val from = compose.onNodeWithTag("journal-shortcut-Outdent").fetchSemanticsNode().boundsInRoot.center - origin
        val to = compose.onNodeWithTag("journal-shortcut-Indent").fetchSemanticsNode().boundsInRoot.let {
            val y = minOf(it.top + it.height * 0.65f, viewport.bottom - 4f)
            Offset(it.center.x, y) - origin
        }
        list.performTouchInput {
            down(from)
            advanceEventTime(ViewConfiguration.getLongPressTimeout().toLong() + 100L)
            moveTo(to)
            advanceEventTime(16L)
            up()
        }
        compose.onNodeWithText(context.getString(R.string.journal_toolbar_done)).performClick()
        field.assertIsFocused().assertTextContains("یادداشت Draft")
        assertEquals(listOf(JournalShortcut.Indent, JournalShortcut.Outdent), JournalToolbarPreferences(context).read().order.take(2))
        assertEquals(listOf(JournalShortcut.Indent), JournalToolbarPreferences(context).read().visible)
    }

    private fun withToolbarPreferences(test: (Context) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val key = "journal-toolbar-test-${UUID.randomUUID()}"
        val context = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(key, mode)
        }
        try {
            test(context)
        } finally {
            app.deleteSharedPreferences(key)
        }
    }
}
