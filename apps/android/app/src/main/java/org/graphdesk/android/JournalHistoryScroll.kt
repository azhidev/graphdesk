package org.graphdesk.android

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.flow.first

internal const val JOURNAL_FLING_VELOCITY_FRACTION = 0.62f

internal fun journalFlingVelocity(available: Velocity): Velocity =
    Velocity(available.x * JOURNAL_FLING_VELOCITY_FRACTION, available.y * JOURNAL_FLING_VELOCITY_FRACTION)

internal fun journalFlingConsumed(available: Velocity): Velocity {
    val retained = journalFlingVelocity(available)
    return Velocity(available.x - retained.x, available.y - retained.y)
}

internal fun journalHistoryBoundaryReached(
    outlinesEmpty: Boolean,
    lastItemEnd: Int,
    viewportEnd: Int,
    restrictToDayEnd: Boolean,
): Boolean = !restrictToDayEnd || outlinesEmpty || lastItemEnd <= viewportEnd

internal data class JournalDaySpan(val firstItem: Int, val itemCount: Int) {
    val lastItem: Int get() = firstItem + itemCount - 1
}

internal fun journalDayIndex(spans: List<JournalDaySpan>, itemIndex: Int): Int {
    if (spans.isEmpty()) return -1
    var low = 0
    var high = spans.lastIndex
    while (low <= high) {
        val middle = (low + high) ushr 1
        val span = spans[middle]
        when {
            itemIndex < span.firstItem -> high = middle - 1
            itemIndex > span.lastItem -> low = middle + 1
            else -> return middle
        }
    }
    return if (itemIndex < spans.first().firstItem) 0 else spans.lastIndex
}

/**
 * Resolves the day start to settle on after a Day-by-day gesture.
 *
 * [direction] is +1 when the scroll moves toward older days (swipe up / increasing
 * item index) and -1 toward newer days (swipe down / decreasing index). Tall days
 * scroll normally while the gesture stays inside them; crossing out of a tall day
 * returns to its start when the gesture began mid-day, or advances to the adjacent
 * day when it began at the day boundary. Returns null when no snap should occur.
 */
internal fun journalSnapTargetDay(
    spans: List<JournalDaySpan>,
    fitsViewport: (Int) -> Boolean,
    startItemIndex: Int,
    endItemIndex: Int,
    direction: Int,
    startAtDayStart: Boolean,
): Int? {
    if (spans.isEmpty() || direction == 0) return null
    val startDay = journalDayIndex(spans, startItemIndex).coerceAtLeast(0)
    val endDay = journalDayIndex(spans, endItemIndex).coerceAtLeast(0)
    if (direction > 0) {
        if (endDay > startDay) return (startDay + 1).takeIf { it < spans.size }
        if (endDay < startDay) return null
        if (fitsViewport(startDay)) return (startDay + 1).takeIf { it < spans.size }
        // A tall day has only a small footer after its content; once the footer is
        // at the viewport top the reader has reached the boundary and may advance.
        if (endItemIndex >= spans[startDay].lastItem) return (startDay + 1).takeIf { it < spans.size }
        return null
    }
    if (endDay < startDay) {
        if (!fitsViewport(startDay) && !startAtDayStart) return startDay
        return (startDay - 1).coerceAtLeast(0)
    }
    if (endDay > startDay) return null
    if (fitsViewport(startDay)) return (startDay - 1).coerceAtLeast(0)
    return null
}

private data class JournalSnapRequest(
    val token: Long,
    val targetDay: Int,
    val waitingStartDay: Int,
    val waitingDirection: Int,
)

@Composable
internal fun Modifier.journalHistoryScroll(
    list: LazyListState,
    history: () -> JournalHistory,
    onRetreat: () -> Unit,
    onLoad: () -> Unit,
    onUserScroll: (Float) -> Unit = {},
    restrictToDayEnd: Boolean = true,
    snapToDays: Boolean = false,
    daySpans: List<JournalDaySpan> = emptyList(),
    dayFits: () -> List<Boolean> = { emptyList() },
): Modifier {
    val window by rememberUpdatedState(history)
    val retreat by rememberUpdatedState(onRetreat)
    val load by rememberUpdatedState(onLoad)
    val userScroll by rememberUpdatedState(onUserScroll)
    val restrictBoundary by rememberUpdatedState(restrictToDayEnd)
    val snapEnabled = rememberUpdatedState(snapToDays)
    val spansState = rememberUpdatedState(daySpans)
    val fitsState = rememberUpdatedState(dayFits)
    val requestState = remember(list) { mutableStateOf<JournalSnapRequest?>(null) }
    val snapToken = remember(list) { mutableLongStateOf(0L) }
    val connection = remember(list) {
        object : NestedScrollConnection {
            private var towardHistory = false
            private var requestedAtItemCount = -1
            private var gestureActive = false
            private var gestureScrollY = 0f
            private var gestureStartItem = 0
            private var gestureStartAtDayStart = false

            private fun startGesture(itemIndex: Int) {
                gestureActive = true
                gestureScrollY = 0f
                gestureStartItem = itemIndex
                val spans = spansState.value
                val day = journalDayIndex(spans, itemIndex)
                val firstVisible = list.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: list.firstVisibleItemIndex
                // The anchor day has a leading tools item that may collapse to zero height.
                val atDayFirstItem = day in spans.indices &&
                    (firstVisible == spans[day].firstItem || (day == 0 && firstVisible == spans[day].firstItem + 1))
                gestureStartAtDayStart = atDayFirstItem && list.firstVisibleItemScrollOffset == 0
                requestState.value = null
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f && !gestureActive) {
                    startGesture(list.firstVisibleItemIndex)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val deltaY = consumed.y + available.y
                if (source == NestedScrollSource.UserInput && deltaY != 0f) {
                    if (!gestureActive) startGesture(list.firstVisibleItemIndex)
                    gestureScrollY += deltaY
                    towardHistory = deltaY < 0f
                    // Positive deltaY moves the reader toward the top; that is where secondary tools live.
                    userScroll(deltaY)
                }
                if (source == NestedScrollSource.UserInput && deltaY > 0f && window().requested) {
                    requestedAtItemCount = -1
                    retreat()
                }
                val layout = list.layoutInfo
                val last = layout.visibleItemsInfo.lastOrNull() ?: return Offset.Zero
                val count = layout.totalItemsCount
                val atDayEnd = journalHistoryBoundaryReached(
                    outlinesEmpty = window().outlines.isEmpty(),
                    lastItemEnd = last.offset + last.size,
                    viewportEnd = layout.viewportEndOffset,
                    restrictToDayEnd = restrictBoundary,
                )
                // Available deltas still flow here when today's rows fit and the list cannot consume a swipe.
                // Wait for this append to reach the layout before considering another edge.
                if (atDayEnd && !window().requested && count != requestedAtItemCount &&
                    window().shouldLoad(deltaY, towardHistory, count - 1 - last.index)
                ) {
                    requestedAtItemCount = count
                    load()
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity = journalFlingConsumed(available)

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                towardHistory = false
                if (gestureActive) {
                    val startItem = gestureStartItem
                    val direction = if (gestureScrollY < 0f) 1 else if (gestureScrollY > 0f) -1 else 0
                    val startAtStart = gestureStartAtDayStart
                    gestureActive = false
                    gestureScrollY = 0f
                    if (snapEnabled.value && direction != 0) {
                        val spans = spansState.value
                        val fits = fitsState.value()
                        val target = journalSnapTargetDay(
                            spans = spans,
                            fitsViewport = { fits.getOrElse(it) { false } },
                            startItemIndex = startItem,
                            endItemIndex = list.firstVisibleItemIndex,
                            direction = direction,
                            startAtDayStart = startAtStart,
                        )
                        val startDay = journalDayIndex(spans, startItem)
                        snapToken.value += 1
                        when {
                            target != null && target < spans.size -> requestState.value = JournalSnapRequest(
                                snapToken.value, targetDay = target, waitingStartDay = -1, waitingDirection = 0,
                            )
                            direction > 0 && startDay >= 0 && startDay == spans.lastIndex &&
                                (window().requested || window().canReveal) -> requestState.value = JournalSnapRequest(
                                snapToken.value, targetDay = -1, waitingStartDay = startDay, waitingDirection = 1,
                            )
                            else -> requestState.value = null
                        }
                    } else {
                        requestState.value = null
                    }
                }
                return Velocity.Zero
            }
        }
    }
    val request = requestState.value
    LaunchedEffect(list, request?.token, snapToDays) {
        val active = request ?: return@LaunchedEffect
        if (!snapToDays) {
            if (requestState.value?.token == active.token) requestState.value = null
            return@LaunchedEffect
        }
        while (true) {
            if (!snapEnabled.value || requestState.value?.token != active.token) return@LaunchedEffect
            val spans = spansState.value
            val target = when {
                active.targetDay >= 0 -> active.targetDay.takeIf { it < spans.size }
                active.waitingDirection > 0 ->
                    (active.waitingStartDay + 1).takeIf { it < spans.size }
                else -> null
            }
            if (target != null) {
                snapshotFlow { !list.isScrollInProgress }.first { it }
                if (!snapEnabled.value || requestState.value?.token != active.token) return@LaunchedEffect
                val latestSpans = spansState.value
                val latest = target.takeIf { it < latestSpans.size } ?: return@LaunchedEffect
                val span = latestSpans[latest]
                val currentDay = journalDayIndex(latestSpans, list.firstVisibleItemIndex)
                val firstVisible = list.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: list.firstVisibleItemIndex
                val atDayFirstItem = firstVisible == span.firstItem ||
                    (latest == 0 && firstVisible == span.firstItem + 1)
                val alreadyThere = currentDay == latest && atDayFirstItem &&
                    list.firstVisibleItemScrollOffset == 0
                if (!alreadyThere) {
                    list.animateScrollToItem(span.firstItem, 0)
                }
                if (requestState.value?.token == active.token) requestState.value = null
                return@LaunchedEffect
            }
            if (active.waitingDirection <= 0) return@LaunchedEffect
            val size = spans.size
            snapshotFlow { spansState.value.size }.first { it > size || !snapEnabled.value }
        }
    }
    return nestedScroll(connection)
}
