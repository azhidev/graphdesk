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

@Composable
internal fun Modifier.journalHistoryScroll(
    list: LazyListState,
    history: JournalHistory,
    onRetreat: () -> Unit,
    onLoad: () -> Unit,
): Modifier {
    val window by rememberUpdatedState(history)
    val retreat by rememberUpdatedState(onRetreat)
    val load by rememberUpdatedState(onLoad)
    val connection = remember(list) {
        object : NestedScrollConnection {
            private var towardHistory = false

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val deltaY = consumed.y + available.y
                if (source == NestedScrollSource.UserInput && deltaY != 0f) towardHistory = deltaY < 0f
                if (source == NestedScrollSource.UserInput && deltaY > 0f && window.requested) retreat()
                val layout = list.layoutInfo
                val last = layout.visibleItemsInfo.lastOrNull()?.index ?: return Offset.Zero
                // Available deltas still flow here when today's rows fit and the list cannot consume a swipe.
                if (!window.requested && window.shouldLoad(deltaY, towardHistory, layout.totalItemsCount - 1 - last)) load()
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                towardHistory = false
                return Velocity.Zero
            }
        }
    }
    return nestedScroll(connection)
}
