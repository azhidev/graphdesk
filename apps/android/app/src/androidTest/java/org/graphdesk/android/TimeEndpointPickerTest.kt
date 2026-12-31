package org.graphdesk.android

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class TimeEndpointPickerTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun numericClockValidatesAndCancelKeepsTheOriginalEndpoint() {
        val original = "2026-04-06 23:48:17.125"
        var endpoint by mutableStateOf(TimeEndpoint(TextFieldValue(original)))
        compose.setContent {
            MaterialTheme {
                TimeEndpointInput(
                    endpoint, ZoneOffset.UTC, WorkspaceCalendar.Gregorian, TimeField.End,
                    LocalDateTime.parse("2026-04-06T23:48"),
                    enabled = true, error = null, onEdit = { endpoint = endpoint.edit(it) }, onOffset = {},
                )
            }
        }

        fun openNumericClock() {
            compose.onNodeWithText(label(R.string.time_choose_time)).performClick()
            compose.onNodeWithText(label(R.string.time_type_clock)).performClick()
        }
        val hour = compose.onNode(hasSetTextAction() and hasText(label(R.string.time_hour)))
        val minute = compose.onNode(hasSetTextAction() and hasText(label(R.string.time_minute)))
        val apply = compose.onNodeWithText(label(R.string.time_apply_selection))

        openNumericClock()
        hour.performTextReplacement("۲۴")
        apply.assertIsNotEnabled()
        compose.onNodeWithText(label(R.string.cancel)).performClick()
        compose.runOnIdle { assertEquals(original, endpoint.value.text) }

        openNumericClock()
        apply.performClick()
        compose.runOnIdle { assertEquals(original, endpoint.value.text) }

        openNumericClock()
        hour.performTextReplacement("۰۰")
        minute.performTextReplacement("۱۵")
        apply.performClick()
        compose.runOnIdle { assertEquals("2026-04-06 00:15", endpoint.value.text) }
    }

    private fun label(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)
}
