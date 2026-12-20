package org.graphdesk.android

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import org.graphdesk.ffi.JournalHistoryBatch
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class JournalHistoryScrollTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun firstSwipeRequestsHistoryEvenWhenTodayFits() {
        val feed = showFeed("Today (empty)")
        compose.onNodeWithText("2026-12-09").assertDoesNotExist()
        compose.runOnIdle { assertEquals(emptyList<String>(), feed.requests) }
        swipe()
        compose.runOnIdle { assertEquals(listOf("2026-12-10"), feed.requests) }
    }

    @Test
    fun accessibleFallbackAndFastSwipesRequestSuccessiveBatches() {
        val feed = showFeed("Today (one short block)")
        compose.onNodeWithText("Previous days").performClick()
        compose.runOnIdle {
            assertEquals(listOf("2026-12-10"), feed.requests)
            feed.history = feed.history.receive(feed.history.before, batch("2026-12-09", "2026-12-08", "2026-12-07", "2026-12-06"))
            assertEquals(listOf("2026-12-09"), feed.history.outlines.map { it.page.journalDate })
        }

        repeat(12) {
            if (compose.runOnIdle { feed.requests.size } < 2) swipe()
        }
        compose.runOnIdle {
            assertEquals(listOf("2026-12-10", "2026-12-06"), feed.requests)
            feed.history = feed.history.receive(feed.history.before, batch("2026-12-04", "2026-12-02", "2026-11-25", "2026-11-13"))
        }
        repeat(12) {
            if (compose.runOnIdle { feed.requests.size } < 3) swipe()
        }
        compose.runOnIdle {
            assertEquals(listOf("2026-12-10", "2026-12-06", "2026-11-13"), feed.requests)
        }
    }

    @Test
    fun userScrollReportsDirectionForHeaderToolsReveal() {
        val deltas = mutableListOf<Float>()
        compose.setContent {
            MaterialTheme {
                val list = rememberLazyListState()
                LazyColumn(
                    Modifier.height(200.dp).testTag("journal").journalHistoryScroll(
                        list, { JournalHistory("2026-12-10") }, {}, {}, onUserScroll = { deltas += it },
                    ),
                    state = list,
                ) {
                    items((0..12).toList()) { index -> Text("Row $index", Modifier.height(60.dp)) }
                }
            }
        }
        compose.onNodeWithTag("journal").performTouchInput { swipeUp(durationMillis = 130) }
        compose.runOnIdle { assertTrue(deltas.any { it < 0f }) }
        deltas.clear()
        compose.onNodeWithTag("journal").performTouchInput { swipeDown(durationMillis = 130) }
        compose.runOnIdle { assertTrue(deltas.any { it > 0f }) }
    }

    @Test
    fun continuousModeLoadsBeforeDayEndAndObservesLiveRestrictionChanges() {
        val feed = Feed()
        var restrict by mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                val list = rememberLazyListState()
                LazyColumn(
                    Modifier.height(200.dp).testTag("journal").journalHistoryScroll(
                        list, { feed.history }, { feed.history = feed.history.retreat() }, feed::request,
                        restrictToDayEnd = restrict,
                    ),
                    state = list,
                ) {
                    item("today") { Text("Today", Modifier.height(50.dp)) }
                    items(feed.history.outlines, key = { it.page.id }) { day ->
                        Text(day.page.title, Modifier.height(600.dp))
                    }
                    item("history:${feed.history.before}") { TextButton(onClick = feed::request) { Text("Previous days") } }
                }
            }
        }
        compose.runOnIdle {
            feed.history = feed.history.receive("2026-12-10", batch("2026-12-09")).reveal()
        }
        fun shortSwipe() {
            compose.onNodeWithTag("journal").performTouchInput {
                swipeUp(startY = height * 0.8f, endY = height * 0.5f, durationMillis = 180)
            }
        }
        shortSwipe()
        compose.runOnIdle {
            assertFalse(feed.history.requested)
            assertTrue(feed.requests.isEmpty())
        }
        compose.runOnIdle { restrict = false }
        shortSwipe()
        compose.runOnIdle {
            assertTrue(feed.history.requested)
            assertEquals(listOf("2026-12-09"), feed.requests)
        }
        compose.runOnIdle {
            feed.history = feed.history.retreat()
            restrict = true
        }
        shortSwipe()
        compose.runOnIdle {
            assertFalse(feed.history.requested)
            assertEquals(listOf("2026-12-09"), feed.requests)
        }
    }

    private fun swipe() {
        compose.onNodeWithTag("journal").performTouchInput { swipeUp(durationMillis = 130) }
    }

    private fun showFeed(today: String): Feed {
        val feed = Feed()
        compose.setContent {
            MaterialTheme {
                val list = rememberLazyListState()
                LazyColumn(
                    Modifier.height(220.dp).testTag("journal").journalHistoryScroll(list, { feed.history }, { feed.history = feed.history.retreat() }, feed::request),
                    state = list,
                ) {
                    item("today") { Text(today) }
                    items(feed.history.outlines, key = { it.page.id }) { day ->
                        Text(day.page.title, Modifier.height(220.dp))
                    }
                    item("history:${feed.history.before}") { TextButton(onClick = feed::request) { Text("Previous days") } }
                }
            }
        }
        return feed
    }

    private fun batch(vararg dates: String) = JournalHistoryBatch(
        dates.map { WorkspaceOutline(WorkspacePage(it, it, it), emptyList(), false, false) }, true,
    )

    private class Feed {
        var history by mutableStateOf(JournalHistory("2026-12-10"))
        val requests = mutableListOf<String>()

        fun request() {
            history = history.reveal()
            if (history.requested && requests.lastOrNull() != history.before) requests += history.before
        }
    }
}
