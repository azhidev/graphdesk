package org.graphdesk.android

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import kotlin.math.abs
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
        var text by mutableStateOf("Stable block text for layout comparison")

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
                        val palette = LocalJournalColors.current
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = metrics.rowMinHeight)
                                .padding(start = metrics.step * depth.toFloat()).testTag("block-row"),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Spacer(Modifier.width(metrics.dotWidth).height(metrics.checkHeight))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (editing) {
                                    JournalTextBox(
                                        value = TextFieldValue(""),
                                        onValueChange = {},
                                        modifier = Modifier.fillMaxWidth(),
                                        label = "Edit block",
                                        placeholder = true,
                                        placeholderText = text,
                                        onNext = {},
                                    )
                                } else {
                                    JournalBlockTextFrame(metrics) {
                                        Text(
                                            text,
                                            Modifier.fillMaxWidth(),
                                            style = journalBlockTextStyle().forUserContent(text)
                                                .copy(color = palette.bulletDot),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        fun textBounds(): Rect = compose.onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        fun rowBounds(): Rect = compose.onNodeWithTag("block-row", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        fun compare(label: String) {
            compose.runOnIdle { editing = false }
            compose.waitForIdle()
            val restingText = textBounds()
            val restingRow = rowBounds()
            compose.runOnIdle { editing = true }
            compose.waitForIdle()
            val editingText = textBounds()
            val editingRow = rowBounds()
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
        }

        compare("LTR outline")
        compose.runOnIdle { rtl = true }
        compare("RTL outline")
        compose.runOnIdle { rtl = false; depth = 2 }
        compare("indented outline")
        compose.runOnIdle { compact = true }
        compare("compact indented")
        compose.runOnIdle {
            compact = false
            depth = 0
            text = "A longer block text that naturally wraps inside a narrow writing column without changing the frame geometry."
        }
        compare("wrapped outline")
        compose.runOnIdle { depth = 2 }
        compare("wrapped indented")
    }
}
