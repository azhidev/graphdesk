package org.graphdesk.android

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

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

@Composable
internal fun Modifier.journalHistoryScroll(
    list: LazyListState,
    history: () -> JournalHistory,
    onRetreat: () -> Unit,
    onLoad: () -> Unit,
    onUserScroll: (Float) -> Unit = {},
    restrictToDayEnd: Boolean = true,
): Modifier {
    val window by rememberUpdatedState(history)
    val retreat by rememberUpdatedState(onRetreat)
    val load by rememberUpdatedState(onLoad)
    val userScroll by rememberUpdatedState(onUserScroll)
    val restrictBoundary by rememberUpdatedState(restrictToDayEnd)
    val connection = remember(list) {
        object : NestedScrollConnection {
            private var towardHistory = false
            private var requestedAtItemCount = -1

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val deltaY = consumed.y + available.y
                if (source == NestedScrollSource.UserInput && deltaY != 0f) {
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
                return Velocity.Zero
            }
        }
    }
    return nestedScroll(connection)
}
