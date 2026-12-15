package org.graphdesk.android

import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class JournalToolbarAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun tomorrowCrossesJalaliMonthAndYearBoundariesWithTheAppCalendar() {
        val calendar = WorkspaceCalendar.Persian
        for ((last, first) in listOf("1403-01-31" to "1403-02-01", "1403-12-30" to "1404-01-01")) {
            val next = JournalShortcut.Tomorrow.dateFrom(checkNotNull(calendar.parseNumericDate(last)))
            assertEquals(first, calendar.numericDate(checkNotNull(next)))
        }
    }

    @Test
    fun customizationChangesHiddenOrderAndKeepsTheDraftFocusedInRtl() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val key = "journal-toolbar-test-${UUID.randomUUID()}"
        val context = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(key, mode)
        }
        try {
            val preferences = JournalToolbarPreferences(context)
            val allHidden = JournalToolbarSettings(hidden = JournalShortcut.entries.toSet())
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
            val customize = app.getString(R.string.journal_customize_toolbar)
            compose.onAllNodesWithContentDescription(customize).assertCountEquals(1)
            compose.onNodeWithContentDescription(customize).performClick()

            val indent = app.getString(R.string.journal_indent)
            compose.onNodeWithContentDescription(indent).assertIsOff().performClick().assertIsOn()
            compose.onNodeWithContentDescription(app.getString(R.string.journal_shortcut_move_down, indent)).performClick()
            compose.onNodeWithContentDescription(indent).performClick().assertIsOff()
            compose.onNodeWithContentDescription(indent).performClick().assertIsOn()
            assertEquals(listOf(JournalShortcut.Outdent, JournalShortcut.Indent), settings.value.order.take(2))

            val list = compose.onNode(hasScrollToIndexAction())
            val origin = list.fetchSemanticsNode().boundsInRoot.topLeft
            val from = compose.onNodeWithTag("journal-shortcut-Outdent").fetchSemanticsNode().boundsInRoot.center - origin
            val to = compose.onNodeWithTag("journal-shortcut-Indent").fetchSemanticsNode().boundsInRoot.let {
                Offset(it.center.x, it.bottom - 3f) - origin
            }
            list.performTouchInput { down(from) }
            SystemClock.sleep(ViewConfiguration.getLongPressTimeout().toLong() + 100L)
            list.performTouchInput { moveTo(to); up() }
            compose.onNodeWithText(app.getString(R.string.journal_toolbar_done)).performClick()
            field.assertIsFocused().assertTextContains("یادداشت Draft")
            assertEquals(listOf(JournalShortcut.Indent, JournalShortcut.Outdent), JournalToolbarPreferences(context).read().order.take(2))
            assertEquals(listOf(JournalShortcut.Indent), JournalToolbarPreferences(context).read().visible)
        } finally {
            app.deleteSharedPreferences(key)
        }
    }
}
