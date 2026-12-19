package org.graphdesk.android

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JournalBlockLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun restingAndEditingBlockTextShareGeometryAcrossLayoutsAndDepths() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(app.resources.configuration).apply {
            screenWidthDp = 390
            setLocale(Locale.US)
        }
        var editing by mutableStateOf(false)
        var rtl by mutableStateOf(false)
        var compact by mutableStateOf(false)
        var depth by mutableStateOf(0)
        var text by mutableStateOf("Stable text")
        var done by mutableStateOf(false)
        var layout: TextLayoutResult? = null

        compose.setContent {
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalJournalColors provides journalColors(false),
                LocalJournalCompact provides compact,
            ) {
                MaterialTheme {
                    Surface(Modifier.width(320.dp)) {
                        val metrics = journalMetrics(config.screenWidthDp, compact)
                        JournalOutlineRowFrame(
                            metrics, journalIndent(depth, metrics.step, metrics.maxIndent), Modifier.testTag("block-row"),
                        ) {
                            Spacer(Modifier.width(metrics.dotWidth).height(metrics.checkHeight))
                            Box(Modifier.weight(1f)) {
                                if (editing) {
                                    JournalTextBox(
                                        value = TextFieldValue(text),
                                        onValueChange = {},
                                        modifier = Modifier.fillMaxWidth().testTag("text-frame"),
                                        label = "Edit block",
                                        done = done,
                                        onNext = {},
                                        onTextLayout = { layout = it },
                                    )
                                } else {
                                    JournalReadingText(
                                        text, metrics, done,
                                        modifier = Modifier.testTag("text-frame"),
                                        onTextLayout = { layout = it },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        fun textBounds(): Rect = compose.onNodeWithTag("text-frame", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        fun rowBounds(): Rect = compose.onNodeWithTag("block-row", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        fun paragraph() = compose.runOnIdle { checkNotNull(layout) }
        fun compare(label: String, multiline: Boolean = false) {
            compose.runOnIdle { editing = false }
            compose.waitForIdle()
            val restingText = textBounds()
            val restingRow = rowBounds()
            val restingLayout = paragraph()
            compose.runOnIdle { editing = true }
            compose.waitForIdle()
            val editingText = textBounds()
            val editingRow = rowBounds()
            val editingLayout = paragraph()
            fun assertClose(field: String, resting: Float, editing: Float) {
                assertTrue(
                    "$label $field: resting=$resting editing=$editing",
                    abs(resting - editing) <= 0.01f,
                )
            }
            assertClose("text left", restingText.left, editingText.left)
            assertClose("text top", restingText.top, editingText.top)
            assertClose("text width", restingText.width, editingText.width)
            assertClose("text height", restingText.height, editingText.height)
            assertClose("row height", restingRow.height, editingRow.height)
            assertEquals("$label line count", restingLayout.lineCount, editingLayout.lineCount)
            assertTrue("$label fixture line count", if (multiline) restingLayout.lineCount > 1 else restingLayout.lineCount == 1)
            for (line in 0 until restingLayout.lineCount) {
                assertClose("line $line baseline", restingLayout.getLineBaseline(line), editingLayout.getLineBaseline(line))
            }
            assertEquals("$label paragraph size", restingLayout.size, editingLayout.size)
        }

        compare("LTR outline")
        val root = rowBounds()
        val rootText = textBounds()
        val rootBaseline = paragraph().firstBaseline
        compose.runOnIdle { depth = 2 }
        compare("indented outline")
        assertEquals(root.height, rowBounds().height, 0.01f)
        assertEquals(rootText.top, textBounds().top, 0.01f)
        assertEquals(rootBaseline, paragraph().firstBaseline, 0.01f)
        assertTrue(textBounds().left > rootText.left)
        compose.runOnIdle { depth = 0 }
        assertEquals(rootText, textBounds())
        compose.runOnIdle { rtl = true; text = "سلام GraphDesk" }
        compare("RTL outline")
        compose.runOnIdle { compact = true; depth = 2; done = true }
        compare("RTL compact indented done")
        compose.runOnIdle {
            rtl = false
            compact = false
            done = false
            depth = 0
            text = "A longer block text that naturally wraps inside a narrow writing column without changing the frame geometry."
        }
        compare("wrapped outline", multiline = true)
        compose.runOnIdle { depth = 2 }
        compare("wrapped indented", multiline = true)
        compose.runOnIdle { text = "First line\nSecond line" }
        compare("explicit newline", multiline = true)
    }
}
