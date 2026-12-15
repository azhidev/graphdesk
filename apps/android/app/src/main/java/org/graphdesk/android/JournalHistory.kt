package org.graphdesk.android

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import java.time.LocalDate
import kotlin.math.abs

private const val historyBatchSize = 4

internal class JournalHistoryDay(val date: LocalDate, outline: WorkspaceOutline) {
    val rows = outlineRows(outline.blocks)
}

private fun WorkspaceOutline.hasEntries() = blocks.any { it.content.isNotBlank() || it.taskStatus != null }

/** Each screen owns one history window for its active graph session and Today. */
internal class JournalHistory {
    var visible by mutableStateOf<List<JournalHistoryDay>>(emptyList())
        private set
    var request by mutableStateOf(0)
        private set
    var failed by mutableStateOf(false)
        private set
    var exhausted by mutableStateOf(false)
        private set

    private var before: LocalDate? = null
    private var staged: List<JournalHistoryDay>? = null
    private var asked = false

    fun reveal() {
        if (exhausted || asked) return
        asked = true
        if (failed) {
            failed = false
            request++
        } else {
            publishIfReady()
        }
    }

    suspend fun prefetch(
        today: LocalDate,
        listPages: suspend () -> GraphResult<List<WorkspacePage>>,
        readDay: suspend (LocalDate) -> GraphResult<WorkspaceOutline?>,
    ) {
        if (exhausted || staged != null) return
        val upperBound = before ?: today
        val pages = when (val result = listPages()) {
            is GraphResult.Ok -> result.value
            is GraphResult.Failed -> return markFailed()
        }
        val candidates = pages.mapNotNull { it.journalDate?.let(LocalDate::parse) }
            .filter { it < upperBound }
            .distinct()
            .sortedDescending()
        val days = mutableListOf<JournalHistoryDay>()
        for (day in candidates) {
            when (val result = readDay(day)) {
                is GraphResult.Failed -> return markFailed()
                is GraphResult.Ok -> {
                    val outline = result.value
                    if (outline != null && outline.hasEntries()) days.add(JournalHistoryDay(day, outline))
                }
            }
            if (days.size == historyBatchSize) break
        }
        failed = false
        if (days.isEmpty()) {
            exhausted = true
            asked = false
            return
        }
        staged = days
        publishIfReady()
    }

    fun refresh(date: LocalDate, outline: WorkspaceOutline?) {
        fun update(days: List<JournalHistoryDay>) = days.mapNotNull { day ->
            if (day.date != date) day
            else outline?.takeIf(WorkspaceOutline::hasEntries)?.let { JournalHistoryDay(date, it) }
        }
        visible = update(visible)
        staged = staged?.let(::update)
    }

    private fun markFailed() {
        asked = false
        failed = true
    }

    private fun publishIfReady() {
        val batch = staged ?: return
        if (!asked) return
        staged = null
        asked = false
        visible = visible + batch
        before = batch.lastOrNull()?.date ?: before
        request++
    }
}

/** Observe the upward movement at the end of the list without taking over scrolling. */
internal fun Modifier.revealJournalHistoryOnSwipe(
    list: LazyListState,
    reveal: () -> Unit,
): Modifier = pointerInput(list, reveal) {
    val threshold = 40.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
        // Track the movement that happens after normal list scrolling reaches the end.
        var endAnchor = down.position.takeUnless { list.canScrollForward }
        var triggered = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Final)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (list.canScrollForward && !triggered) endAnchor = null
            else if (!triggered && change.pressed) {
                val anchor = endAnchor ?: change.position.also { endAnchor = it }
                val delta = change.position - anchor
                if (-delta.y >= threshold && -delta.y > abs(delta.x)) {
                    triggered = true
                    reveal()
                }
            }
        } while (change.pressed)
    }
}
