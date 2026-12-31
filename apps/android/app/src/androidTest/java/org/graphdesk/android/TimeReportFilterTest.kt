package org.graphdesk.android

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.graphdesk.ffi.TimeActivityReport
import org.graphdesk.ffi.TimeTrackingSnapshot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TimeReportFilterTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun tappingBreakdownFiltersCompletedTimeAndClearingRestoresItLocally() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val locale = context.resources.configuration.locales[0]
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var reads = 0
        val repository = object : TimeTrackingRepository {
            override suspend fun readTimeTracking(session: SessionId, historyOffset: UInt) =
                GraphResult.Ok(TimeTrackingSnapshot(emptyList(), emptyList(), emptyList(), false))

            override suspend fun readTimeReport(session: SessionId, boundaries: List<Long>): GraphResult<List<TimeActivityReport>> {
                reads++
                fun activity(id: String, name: String, hours: Long) = TimeActivityReport(id, name,
                    List(boundaries.size - 1) { if (it == 0) Duration.ofHours(hours).toMillis() else 0L }, null)
                return GraphResult.Ok(listOf(activity("a", "Study", 1), activity("b", "Writing", 2)))
            }

            override suspend fun writeTimeTracking(session: SessionId, request: TimeTrackingRequest): GraphResult<TimeTrackingSnapshot> =
                error("Report filters must not write")
        }
        try {
            val controller = TimeTrackingController(repository, scope)
            compose.runOnIdle { controller.enter(SessionId("report fixture")) }
            compose.setContent {
                MaterialTheme { TimeReportScreen(checkNotNull(controller.state.value), controller) {} }
            }
            val list = compose.onNode(hasScrollToIndexAction())
            val total = formatElapsed(Duration.ofHours(3), locale, keepHours = true).timePart()
            compose.waitUntil(10_000) { compose.runOnIdle { reads > 0 } }
            compose.waitForIdle()
            list.performScrollToNode(hasTestTag("time-report-completed") and hasText(total))
            val baselineReads = compose.runOnIdle { reads }
            list.performScrollToNode(hasText("Study"))
            compose.onNodeWithText("Study").performClick()
            val filtered = formatElapsed(Duration.ofHours(1), locale, keepHours = true).timePart()
            list.performScrollToNode(hasTestTag("time-report-completed") and hasText(filtered))
            compose.onNode(hasTestTag("time-report-completed") and hasText(total)).assertDoesNotExist()
            list.performScrollToIndex(0)
            compose.onNodeWithTag("time-report-clear").performClick()
            list.performScrollToNode(hasTestTag("time-report-completed") and hasText(total))
            compose.runOnIdle { assertEquals(baselineReads, reads) }
        } finally {
            scope.cancel()
        }
    }
}
