package org.graphdesk.android

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
    fun headerRevealRequiresSeparatePullDownAtTopAfterReturnGesture() {
        val decisions = mutableListOf<Boolean>()
        val list = LazyListState(firstVisibleItemIndex = 1)
        compose.setContent {
            MaterialTheme {
                LazyColumn(
                    Modifier.height(200.dp).testTag("journal").journalHistoryScroll(
                        list, { JournalHistory("2026-12-10") }, {}, {},
                        onHeaderReveal = { decisions += it },
                    ),
                    state = list,
                ) {
                    items((0..20).toList()) { index -> Text("Row $index", Modifier.height(50.dp)) }
                }
            }
        }
        fun pullDown() {
            compose.onNodeWithTag("journal").performTouchInput {
                swipeDown(startY = height * 0.25f, endY = height * 0.75f, durationMillis = 180)
            }
            compose.waitForIdle()
        }
        // The first gesture travels back to top and keeps dragging past it in the same gesture.
        pullDown()
        compose.runOnIdle {
            assertFalse(decisions.last())
            assertFalse(list.canScrollBackward)
        }
        // Only a separate pull-down beginning while already at position 0 reveals the tools.
        pullDown()
        compose.runOnIdle { assertTrue(decisions.last()) }
    }

    @Test
    fun headerHidesOnScrollAwayAndReturnGestureDoesNotRevealItAgain() {
        val decisions = mutableListOf<Boolean>()
        var visible by mutableStateOf(false)
        val list = LazyListState()
        compose.setContent {
            MaterialTheme {
                LazyColumn(
                    Modifier.height(200.dp).testTag("journal").journalHistoryScroll(
                        list, { JournalHistory("2026-12-10") }, {}, {},
                        onHeaderReveal = { visible = it; decisions += it },
                        headerVisible = { visible },
                    ),
                    state = list,
                ) {
                    items((0..20).toList()) { index -> Text("Row $index", Modifier.height(50.dp)) }
                }
            }
        }
        fun pullDown() {
            compose.onNodeWithTag("journal").performTouchInput {
                swipeDown(startY = height * 0.25f, endY = height * 0.75f, durationMillis = 180)
            }
            compose.waitForIdle()
        }
        fun swipeUp() {
            compose.onNodeWithTag("journal").performTouchInput {
                swipeUp(startY = height * 0.60f, endY = height * 0.50f, durationMillis = 900)
            }
            compose.waitForIdle()
        }
        pullDown()
        compose.runOnIdle {
            assertTrue(visible)
            assertTrue(decisions.last())
        }
        // With the tools visible at position 0, this swipe only dismisses them and
        // is consumed; it does not scroll the feed.
        swipeUp()
        compose.runOnIdle {
            assertFalse(visible)
            assertFalse(decisions.last())
            assertFalse(list.canScrollBackward)
            assertEquals(0, list.firstVisibleItemIndex)
            assertEquals(0, list.firstVisibleItemScrollOffset)
        }
        // A separate swipe moves away from the top and hides on scroll as well.
        swipeUp()
        compose.runOnIdle {
            assertFalse(visible)
            assertFalse(decisions.last())
            assertTrue(list.canScrollBackward)
        }
        pullDown()
        compose.runOnIdle {
            assertFalse(decisions.last())
            assertFalse(list.canScrollBackward)
        }
        pullDown()
        compose.runOnIdle {
            assertTrue(visible)
            assertTrue(decisions.last())
        }
    }

    @Test
    fun visibleToolsConsumeTheFirstSwipeFlingTowardHistoryBeforeNavigating() {
        val decisions = mutableListOf<Boolean>()
        var visible by mutableStateOf(true)
        var scrollStarts = 0
        val list = LazyListState()
        compose.setContent {
            MaterialTheme {
                LazyColumn(
                    Modifier.height(200.dp).testTag("journal").journalHistoryScroll(
                        list, { JournalHistory("2026-12-10") }, {}, {},
                        onHeaderReveal = { visible = it; decisions += it },
                        headerVisible = { visible },
                        onUserScrollStart = { scrollStarts++ },
                    ),
                    state = list,
                ) {
                    items((0..20).toList()) { index -> Text("Row $index", Modifier.height(50.dp)) }
                }
            }
        }
        compose.onNodeWithTag("journal").performTouchInput {
            swipeUp(startY = height * 0.9f, endY = height * 0.1f, durationMillis = 40)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf(false), decisions)
            assertEquals(1, scrollStarts)
            assertFalse(visible)
            assertEquals(0, list.firstVisibleItemIndex)
            assertEquals(0, list.firstVisibleItemScrollOffset)
            assertFalse(list.canScrollBackward)
        }
        compose.onNodeWithTag("journal").performTouchInput {
            swipeUp(startY = height * 0.9f, endY = height * 0.1f, durationMillis = 40)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(2, scrollStarts)
            assertTrue(list.canScrollBackward)
            assertTrue(list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
        }
    }

    @Test
    fun flingMomentumEndingAtTopStaysHidden() {
        val decisions = mutableListOf<Boolean>()
        val list = LazyListState(firstVisibleItemIndex = 1)
        compose.setContent {
            MaterialTheme {
                LazyColumn(
                    Modifier.height(200.dp).testTag("journal").journalHistoryScroll(
                        list, { JournalHistory("2026-12-10") }, {}, {},
                        onHeaderReveal = { decisions += it },
                    ),
                    state = list,
                ) {
                    items((0..20).toList()) { index -> Text("Row $index", Modifier.height(50.dp)) }
                }
            }
        }
        // 50 dp below the top: the drag stops short of the top and momentum carries it in.
        compose.onNodeWithTag("journal").performTouchInput {
            swipeDown(startY = height * 0.25f, endY = height * 0.45f, durationMillis = 20)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertFalse(list.canScrollBackward)
            assertFalse(decisions.last())
        }
    }

    @Test
    fun continuousFlingConsumesAboutTwentyPercentLessInertiaThanNative() {
        val native = LazyListState()
        val continuous = LazyListState()
        compose.setContent {
            MaterialTheme {
                Column {
                    LazyColumn(Modifier.height(180.dp).testTag("native-feed"), state = native) {
                        items((0 until 400).toList()) { index ->
                            Text("Native $index", Modifier.height(50.dp))
                        }
                    }
                    LazyColumn(
                        Modifier.height(180.dp).testTag("continuous-feed").journalHistoryScroll(
                            continuous,
                            { JournalHistory("2026-12-10", hasMore = false, attempted = true) },
                            onRetreat = {},
                            onLoad = {},
                            snapToDays = false,
                        ),
                        state = continuous,
                    ) {
                        items((0 until 400).toList()) { index ->
                            Text("Continuous $index", Modifier.height(50.dp))
                        }
                    }
                }
            }
        }
        fun rowPosition(state: LazyListState): Float {
            val rowPx = state.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.toFloat()?.takeIf { it > 0f } ?: 1f
            return state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset / rowPx
        }
        fun slowSwipe(tag: String) {
            compose.onNodeWithTag(tag).performTouchInput {
                val x = width / 2f
                val start = Offset(x, height * 0.80f)
                val end = Offset(x, height * 0.35f)
                down(start)
                repeat(12) { step ->
                    moveTo(
                        Offset(x, start.y + (end.y - start.y) * (step + 1) / 12f),
                        120,
                    )
                }
                // Pause at the endpoint so the release carries no fling inertia:
                // this assertion isolates direct drag tracking.
                advanceEventTime(200)
                moveTo(end)
                up()
            }
            compose.waitForIdle()
        }
        fun reset() {
            compose.runOnIdle {
                native.requestScrollToItem(0, 0)
                continuous.requestScrollToItem(0, 0)
            }
            compose.waitForIdle()
            compose.runOnIdle {
                assertEquals(0f, rowPosition(native), 0.01f)
                assertEquals(0f, rowPosition(continuous), 0.01f)
            }
        }
        fun fastSwipe(tag: String) {
            compose.onNodeWithTag(tag).performTouchInput {
                swipeUp(startY = height * 0.85f, endY = height * 0.15f, durationMillis = 30)
            }
            compose.waitForIdle()
        }

        slowSwipe("native-feed")
        slowSwipe("continuous-feed")
        var directNative = 0f
        var directContinuous = 0f
        compose.runOnIdle {
            directNative = rowPosition(native)
            directContinuous = rowPosition(continuous)
        }
        assertTrue("Expected direct drag to move content, was $directContinuous", directContinuous > 1f)
        assertEquals("Continuous direct tracking must match native", directNative, directContinuous, 0.05f)

        reset()
        fastSwipe("native-feed")
        fastSwipe("continuous-feed")
        var flingNative = 0f
        var flingContinuous = 0f
        compose.runOnIdle {
            flingNative = rowPosition(native)
            flingContinuous = rowPosition(continuous)
        }
        assertTrue(
            "Continuous fling must carry past its direct drag (drag=$directContinuous, fling=$flingContinuous)",
            flingContinuous > directContinuous,
        )
        assertTrue(
            "Continuous fling $flingContinuous rows should be clearly slower than native $flingNative rows",
            flingContinuous < flingNative * 0.93f,
        )
        assertTrue(
            "Continuous fling $flingContinuous rows should stay responsive compared with native $flingNative rows",
            flingContinuous > flingNative * 0.55f,
        )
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
