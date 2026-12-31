package org.graphdesk.android

import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.animateScrollBy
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/** Slow only the release velocity in Continuous; direct drag remains native. */
internal fun journalContinuousPreFlingConsumed(available: Velocity): Velocity =
    Velocity(available.x * 0.2f, available.y * 0.2f)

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

internal fun journalAtDayStart(
    span: JournalDaySpan?,
    itemIndex: Int,
    itemScrollOffset: Int,
): Boolean = span != null && itemIndex == span.firstItem && itemScrollOffset == 0

internal fun journalAtDayEnd(
    span: JournalDaySpan?,
    footerIndex: Int,
    footerBottom: Int,
    viewportEnd: Int,
    tolerance: Int = 1,
): Boolean = span != null && footerIndex == span.lastItem &&
    abs(footerBottom - viewportEnd) <= tolerance

internal fun journalDayEndReached(
    span: JournalDaySpan?,
    firstVisibleItemIndex: Int,
    footerIndex: Int,
    footerBottom: Int,
    viewportEnd: Int,
    tolerance: Int = 1,
): Boolean = span != null && (
    firstVisibleItemIndex >= span.lastItem ||
        (footerIndex == span.lastItem && footerBottom <= viewportEnd + tolerance)
)

internal fun journalAtHome(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    canScrollBackward: Boolean,
): Boolean = !canScrollBackward && firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0

/**
 * Header tools only appear on a deliberate downward pull that both starts and
 * ends at position 0. Returning from history (even with a continued drag or
 * fling momentum at the top) starts away from the top, so it never reveals.
 */
internal fun journalHeaderShouldReveal(
    startedAtTop: Boolean,
    endedAtTop: Boolean,
    downwardDelta: Float,
): Boolean = startedAtTop && endedAtTop && downwardDelta > 0f

internal data class JournalSnapTarget(val day: Int, val atEnd: Boolean = false)

/** An interior tall-day drag and its release stay in that day; fresh edge gestures can leave. */
internal fun journalTallDayBoundary(
    startDay: Int,
    direction: Int,
    fits: Boolean,
    startAtDayStart: Boolean,
    startAtDayEnd: Boolean,
): JournalSnapTarget? {
    if (startDay < 0 || fits) return null
    return when {
        direction > 0 && !startAtDayEnd -> JournalSnapTarget(startDay, atEnd = true)
        direction < 0 && !startAtDayStart -> JournalSnapTarget(startDay)
        else -> null
    }
}

/**
 * Resolves the day boundary to settle on after a Day-by-day gesture.
 *
 * [direction] is +1 when the scroll moves toward older days (swipe up / increasing
 * item index) and -1 toward newer days (swipe down / decreasing index). Tall days
 * scroll normally while the gesture stays inside them; reaching their footer from
 * mid-day settles at the same day's end, and only a new gesture starting at that
 * end advances to the next day. Overshooting from mid-day also returns to the tall
 * day's end. Returns null when no snap should occur.
 */
internal fun journalSnapTargetDay(
    spans: List<JournalDaySpan>,
    fitsViewport: (Int) -> Boolean,
    startItemIndex: Int,
    endItemIndex: Int,
    direction: Int,
    startAtDayStart: Boolean,
    startAtDayEnd: Boolean = false,
    endAtDayEnd: Boolean = false,
): JournalSnapTarget? {
    if (spans.isEmpty() || direction == 0) return null
    val startDay = journalDayIndex(spans, startItemIndex).coerceAtLeast(0)
    val endDay = journalDayIndex(spans, endItemIndex).coerceAtLeast(0)
    fun target(day: Int, atEnd: Boolean = false) =
        day.takeIf { it in spans.indices }?.let { JournalSnapTarget(it, atEnd) }
    if (direction > 0) {
        if (endDay > startDay) {
            if (!fitsViewport(startDay) && !startAtDayEnd) return JournalSnapTarget(startDay, atEnd = true)
            return target(startDay + 1)
        }
        if (endDay < startDay) return null
        if (fitsViewport(startDay)) return target(startDay + 1)
        if (startAtDayEnd) return target(startDay + 1)
        if (endAtDayEnd) return JournalSnapTarget(startDay, atEnd = true)
        return null
    }
    if (endDay < startDay) {
        if (!fitsViewport(startDay) && !startAtDayStart) return JournalSnapTarget(startDay)
        return JournalSnapTarget((startDay - 1).coerceAtLeast(0))
    }
    if (endDay > startDay) return null
    if (fitsViewport(startDay)) return JournalSnapTarget((startDay - 1).coerceAtLeast(0))
    return null
}

private data class JournalSnapRequest(
    val token: Long,
    val targetDay: Int,
    val targetAtEnd: Boolean,
    val waitingStartDay: Int,
    val waitingDirection: Int,
)

private data class JournalGestureEnd(
    val startAtTop: Boolean,
    val startItem: Int,
    val startAtDayStart: Boolean,
    val startAtDayEnd: Boolean,
    val scrollY: Float,
)

@Composable
internal fun Modifier.journalHistoryScroll(
    list: LazyListState,
    history: () -> JournalHistory,
    onRetreat: () -> Unit,
    onLoad: () -> Unit,
    onHeaderReveal: (Boolean) -> Unit = {},
    headerVisible: () -> Boolean = { false },
    onUserScrollStart: () -> Unit = {},
    restrictToDayEnd: Boolean = true,
    snapToDays: Boolean = false,
    daySpans: List<JournalDaySpan> = emptyList(),
    dayFits: () -> List<Boolean> = { emptyList() },
): Modifier {
    val window by rememberUpdatedState(history)
    val retreat by rememberUpdatedState(onRetreat)
    val load by rememberUpdatedState(onLoad)
    val headerReveal by rememberUpdatedState(onHeaderReveal)
    val headerShown by rememberUpdatedState(headerVisible)
    val userScrollStart by rememberUpdatedState(onUserScrollStart)
    val restrictBoundary by rememberUpdatedState(restrictToDayEnd)
    val snapEnabled = rememberUpdatedState(snapToDays)
    val spansState = rememberUpdatedState(daySpans)
    val fitsState = rememberUpdatedState(dayFits)
    val nativeFling = rememberUpdatedState(ScrollableDefaults.flingBehavior())
    val requestState = remember(list) { mutableStateOf<JournalSnapRequest?>(null) }
    val snapToken = remember(list) { mutableLongStateOf(0L) }
    val connection = remember(list) {
        object : NestedScrollConnection {
            private var towardHistory = false
            private var requestedAtItemCount = -1
            private var gestureActive = false
            private var gestureScrollY = 0f
            // Pre-scroll consumption is excluded from the post-scroll delta the
            // child reports, so carry it into gesture tracking and load checks.
            private var preConsumedY = 0f
            private var gestureStartItem = 0
            private var gestureStartAtDayStart = false
            private var gestureStartAtDayEnd = false
            private var gestureAtTop = false
            private var hideOnly = false
            private var pendingGesture: JournalGestureEnd? = null
            private val dragScope = object : ScrollScope {
                override fun scrollBy(pixels: Float): Float = list.dispatchRawDelta(pixels)
            }

            private fun atHome(): Boolean = journalAtHome(
                list.firstVisibleItemIndex,
                list.firstVisibleItemScrollOffset,
                list.canScrollBackward,
            )

            private fun startGesture() {
                gestureActive = true
                gestureScrollY = 0f
                preConsumedY = 0f
                hideOnly = false
                val item = list.firstVisibleItemIndex
                val spans = spansState.value
                gestureStartItem = item
                gestureAtTop = atHome()
                val day = journalDayIndex(spans, item)
                val span = spans.getOrNull(day)
                gestureStartAtDayStart = journalAtDayStart(
                    span,
                    item,
                    list.firstVisibleItemScrollOffset,
                )
                val layout = list.layoutInfo
                val footer = span?.let { current ->
                    layout.visibleItemsInfo.firstOrNull { it.index == current.lastItem }
                }
                gestureStartAtDayEnd = journalAtDayEnd(
                    span = span,
                    footerIndex = footer?.index ?: -1,
                    footerBottom = footer?.let { it.offset + it.size } ?: 0,
                    viewportEnd = layout.viewportEndOffset,
                )
                // A new drag always supersedes any pending day settle.
                pendingGesture = null
                requestState.value = null
                userScrollStart()
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                preConsumedY = 0f
                if (source == NestedScrollSource.UserInput && available.y != 0f && !gestureActive) {
                    startGesture()
                }
                if (!hideOnly && source == NestedScrollSource.UserInput && available.y < 0f &&
                    gestureActive && gestureAtTop && headerShown()) {
                    // With the tools visible at position 0, the first swipe toward
                    // history only dismisses them. Consume the entire gesture so the
                    // reader must make a separate swipe to leave Today.
                    hideOnly = true
                }
                if (hideOnly) return available
                if (source == NestedScrollSource.UserInput && available.y != 0f && gestureActive &&
                    snapEnabled.value && list.isScrollInProgress
                ) {
                    val boundary = tallDayBoundary(
                        gestureStartItem, gestureStartAtDayStart, gestureStartAtDayEnd, available.y,
                    )
                    if (boundary != null) {
                        // The list already holds its touch-scroll lock. Apply these nested pre-scroll
                        // deltas directly so we can sample the live layout and stop within this frame.
                        // Leave vertical deltas from an independently scrolling child alone.
                        scrollBoundedDrag(-available.y, boundary)
                        preConsumedY = available.y
                        return Offset(0f, available.y)
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (hideOnly) {
                    preConsumedY = 0f
                    return Offset.Zero
                }
                val deltaY = consumed.y + available.y + preConsumedY
                preConsumedY = 0f
                if (source == NestedScrollSource.UserInput && deltaY != 0f) {
                    if (!gestureActive) startGesture()
                    gestureScrollY += deltaY
                    towardHistory = deltaY < 0f
                }
                if (source == NestedScrollSource.UserInput && deltaY > 0f && window().requested) {
                    requestedAtItemCount = -1
                    retreat()
                }
                maybeLoadHistory(deltaY)
                return Offset.Zero
            }

            private fun maybeLoadHistory(deltaY: Float) {
                val layout = list.layoutInfo
                val last = layout.visibleItemsInfo.lastOrNull() ?: return
                val count = layout.totalItemsCount
                val current = window()
                val atDayEnd = journalHistoryBoundaryReached(
                    outlinesEmpty = current.outlines.isEmpty(),
                    lastItemEnd = last.offset + last.size,
                    viewportEnd = layout.viewportEndOffset,
                    restrictToDayEnd = restrictBoundary,
                )
                // Available deltas still flow here when today's rows fit and the list cannot consume a swipe.
                // Wait for this append to reach the layout before considering another edge.
                if (atDayEnd && !current.requested && count != requestedAtItemCount &&
                    current.shouldLoad(deltaY, towardHistory, count - 1 - last.index)
                ) {
                    requestedAtItemCount = count
                    load()
                }
            }

            private suspend fun flingToDayBoundary(gesture: JournalGestureEnd, velocityY: Float) {
                // Keep the existing net-drag direction for gestures that reverse just before lift.
                if (gesture.scrollY == 0f || abs(velocityY) <= 1f || velocityY * gesture.scrollY <= 0f) return
                val boundary = tallDayBoundary(
                    gesture.startItem, gesture.startAtDayStart, gesture.startAtDayEnd, velocityY,
                ) ?: return

                // Use the same decay as a native LazyColumn under its normal scroll lock.
                // Returning a partial delta stops that decay rather than letting it run at the edge.
                list.scroll {
                    val listScope = this
                    val boundedScope = object : ScrollScope {
                        override fun scrollBy(pixels: Float): Float {
                            if (!snapEnabled.value || pendingGesture !== gesture || pixels == 0f) return 0f
                            val limit = boundaryStepLimit()
                            val step = pixels.coerceIn(-limit, limit)
                            val moved = listScope.scrollDayStep(step, boundary)
                            // Unlike a touch drag, this scroll scope bypasses nested scroll, so
                            // deliver the attempted forward delta at the footer for history append.
                            if (pixels > 0f) maybeLoadHistory(-pixels)
                            return moved
                        }
                    }
                    with(nativeFling.value) { boundedScope.performFling(-velocityY) }
                }
                // A new touch or a programmatic jump can cancel the scroll lock. Don't settle
                // the interrupted gesture even if the native decay returned on cancellation.
                currentCoroutineContext().ensureActive()
            }

            private fun tallDayBoundary(
                item: Int, atDayStart: Boolean, atDayEnd: Boolean, deltaY: Float,
            ): JournalSnapTarget? {
                val day = journalDayIndex(spansState.value, item)
                return journalTallDayBoundary(
                    startDay = day,
                    direction = if (deltaY < 0f) 1 else -1,
                    fits = fitsState.value().getOrElse(day) { false },
                    startAtDayStart = atDayStart,
                    startAtDayEnd = atDayEnd,
                )
            }

            private fun boundaryStepLimit(): Float = list.layoutInfo.let {
                // This keeps an initially offscreen boundary row in layout if a step reaches it.
                (it.viewportEndOffset - it.viewportStartOffset).coerceAtLeast(0) * 0.5f
            }

            private fun scrollBoundedDrag(pixels: Float, boundary: JournalSnapTarget) {
                var remaining = pixels
                // A pointer normally travels at most one viewport per event. Subdivide big events
                // to inspect overtaken rows without unbounded remeasurement on extreme deltas.
                repeat(4) {
                    val limit = boundaryStepLimit()
                    if (limit == 0f) return
                    val step = remaining.coerceIn(-limit, limit)
                    val moved = dragScope.scrollDayStep(step, boundary)
                    if (step == remaining || abs(step - moved) > 0.5f) return
                    remaining -= step
                }
            }

            private fun ScrollScope.scrollDayStep(pixels: Float, boundary: JournalSnapTarget): Float {
                if (pixels == 0f) return 0f
                val span = spansState.value.getOrNull(boundary.day) ?: return 0f
                val first = list.firstVisibleItemIndex
                if (boundary.atEnd) {
                    if (first > span.lastItem) return 0f
                    val remaining = footerRemaining(span)
                    val step = if (remaining == null) pixels else minOf(pixels, remaining.coerceAtLeast(0f))
                    if (step == 0f) return 0f
                    val moved = scrollBy(step)
                    // The footer may have been just offscreen. Bring it to the viewport bottom
                    // in the same frame if this step overtook it before its size was known.
                    val correction = footerRemaining(span)?.coerceAtMost(0f) ?: 0f
                    return if (correction == 0f) moved else moved + scrollBy(correction)
                }

                if (first < span.firstItem) return 0f
                val step = if (first == span.firstItem) maxOf(pixels, -list.firstVisibleItemScrollOffset.toFloat())
                    else pixels
                if (step == 0f) return 0f
                val moved = scrollBy(step)
                if (list.firstVisibleItemIndex >= span.firstItem) return moved
                // A day's first item's true offset is unknown while it is offscreen or pinned.
                // If this step exposes it below the viewport start, correct in the same frame.
                val correction = list.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == span.firstItem }?.offset ?: 0
                return moved + scrollBy(correction.coerceAtLeast(0).toFloat())
            }

            private fun footerRemaining(span: JournalDaySpan): Float? = list.layoutInfo.let { layout ->
                layout.visibleItemsInfo.firstOrNull { it.index == span.lastItem }
                    ?.let { (it.offset + it.size - layout.viewportEndOffset).toFloat() }
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val hide = hideOnly
                hideOnly = false
                preConsumedY = 0f
                if (hide) {
                    // Change header geometry only at the gesture boundary; the
                    // whole drag and release velocity were consumed.
                    headerReveal(false)
                    pendingGesture = null
                    gestureActive = false
                    gestureScrollY = 0f
                    towardHistory = false
                    return available
                }
                pendingGesture = if (gestureActive) {
                    JournalGestureEnd(
                        startAtTop = gestureAtTop,
                        startItem = gestureStartItem,
                        startAtDayStart = gestureStartAtDayStart,
                        startAtDayEnd = gestureStartAtDayEnd,
                        scrollY = gestureScrollY,
                    )
                } else null
                gestureActive = false
                gestureScrollY = 0f
                if (!snapEnabled.value) return journalContinuousPreFlingConsumed(available)
                pendingGesture?.let { flingToDayBoundary(it, available.y) }
                // Interior tall-day decay has run here; otherwise the usual snap handles navigation.
                // In neither case should the child run a second, unbounded fling.
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                hideOnly = false
                towardHistory = false
                val gesture = pendingGesture ?: return Velocity.Zero
                pendingGesture = null
                headerReveal(
                    journalHeaderShouldReveal(
                        startedAtTop = gesture.startAtTop,
                        endedAtTop = atHome(),
                        downwardDelta = gesture.scrollY,
                    ),
                )
                if (!snapEnabled.value || gesture.scrollY == 0f) {
                    requestState.value = null
                    return Velocity.Zero
                }
                val direction = if (gesture.scrollY < 0f) 1 else -1
                val spans = spansState.value
                val fits = fitsState.value()
                val startDay = journalDayIndex(spans, gesture.startItem)
                val span = spans.getOrNull(startDay)
                val layout = list.layoutInfo
                val footer = span?.let { current ->
                    layout.visibleItemsInfo.firstOrNull { it.index == current.lastItem }
                }
                val endAtDayEnd = journalDayEndReached(
                    span = span,
                    firstVisibleItemIndex = list.firstVisibleItemIndex,
                    footerIndex = footer?.index ?: -1,
                    footerBottom = footer?.let { it.offset + it.size } ?: 0,
                    viewportEnd = layout.viewportEndOffset,
                )
                val target = journalSnapTargetDay(
                    spans = spans,
                    fitsViewport = { fits.getOrElse(it) { false } },
                    startItemIndex = gesture.startItem,
                    endItemIndex = list.firstVisibleItemIndex,
                    direction = direction,
                    startAtDayStart = gesture.startAtDayStart,
                    startAtDayEnd = gesture.startAtDayEnd,
                    endAtDayEnd = endAtDayEnd,
                )
                snapToken.value += 1
                requestState.value = when {
                    target != null && target.day < spans.size -> JournalSnapRequest(
                        snapToken.value,
                        targetDay = target.day,
                        targetAtEnd = target.atEnd,
                        waitingStartDay = -1,
                        waitingDirection = 0,
                    )
                    direction > 0 && startDay >= 0 && startDay == spans.lastIndex &&
                        (window().requested || window().canReveal) &&
                        (fits.getOrElse(startDay) { false } || gesture.startAtDayEnd) -> JournalSnapRequest(
                        snapToken.value,
                        targetDay = -1,
                        targetAtEnd = false,
                        waitingStartDay = startDay,
                        waitingDirection = 1,
                    )
                    else -> null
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
        try {
            while (true) {
                if (!snapEnabled.value || requestState.value?.token != active.token) return@LaunchedEffect
                val spans = spansState.value
                val target = when {
                    active.targetDay >= 0 -> active.targetDay.takeIf { it < spans.size }
                        ?.let { JournalSnapTarget(it, active.targetAtEnd) }
                    active.waitingDirection > 0 -> (active.waitingStartDay + 1).takeIf { it < spans.size }
                        ?.let { JournalSnapTarget(it) }
                    else -> null
                }
                if (target == null) {
                    if (active.targetDay >= 0 || active.waitingDirection <= 0) return@LaunchedEffect
                    val size = spans.size
                    snapshotFlow {
                        spansState.value.size > size || !snapEnabled.value ||
                            requestState.value?.token != active.token
                    }.first { it }
                    if (!snapEnabled.value || requestState.value?.token != active.token) return@LaunchedEffect
                    continue
                }
                snapshotFlow {
                    !list.isScrollInProgress || !snapEnabled.value ||
                        requestState.value?.token != active.token
                }.first { it }
                if (!snapEnabled.value || requestState.value?.token != active.token) return@LaunchedEffect
                val latestSpans = spansState.value
                val latest = target.takeIf { it.day < latestSpans.size } ?: return@LaunchedEffect
                val span = latestSpans[latest.day]
                if (latest.atEnd) {
                    var footer = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == span.lastItem }
                    if (footer == null) {
                        list.animateScrollToItem(span.lastItem, 0)
                        if (!snapEnabled.value || requestState.value?.token != active.token) return@LaunchedEffect
                        footer = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == span.lastItem }
                    }
                    if (footer != null) {
                        val delta = footer.offset + footer.size - list.layoutInfo.viewportEndOffset
                        if (abs(delta) > 1) list.animateScrollBy(delta.toFloat())
                    }
                } else {
                    val currentDay = journalDayIndex(latestSpans, list.firstVisibleItemIndex)
                    val atStart = journalAtDayStart(
                        span,
                        list.firstVisibleItemIndex,
                        list.firstVisibleItemScrollOffset,
                    )
                    if (currentDay != latest.day || !atStart) {
                        list.animateScrollToItem(span.firstItem, 0)
                    }
                }
                return@LaunchedEffect
            }
        } finally {
            if (requestState.value?.token == active.token) requestState.value = null
        }
    }
    return nestedScroll(connection)
}
