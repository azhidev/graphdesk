package org.graphdesk.android

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TimerActionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun startTapAndLongPressAndAccessibleTimeActionAreDistinct() = checkActions(
        R.string.time_start, R.string.time_start_named, R.string.time_choose_start_named,
    )

    @Test
    fun endTapAndLongPressAndAccessibleTimeActionAreDistinct() = checkActions(
        R.string.time_end, R.string.time_end_named, R.string.time_choose_end_named,
    )

    private fun checkActions(label: Int, action: Int, choose: Int) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val name = "Writing"
        var taps = 0
        var pickers = 0
        compose.setContent {
            MaterialTheme { TimerAction(label, name, true, { taps++ }, { pickers++ }, activityId = "timer-fixture") }
        }
        val timer = compose.onNodeWithContentDescription(app.getString(action, name.timePart()))
        timer.performTouchInput { click() }
        timer.performTouchInput { longClick() }
        compose.onNodeWithContentDescription(app.getString(choose, name.timePart())).performClick()
        compose.runOnIdle {
            assertEquals(1, taps)
            assertEquals(2, pickers)
        }
    }
}
