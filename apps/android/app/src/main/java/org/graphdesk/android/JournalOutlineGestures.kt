package org.graphdesk.android

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import org.graphdesk.ffi.WorkspaceBlock
import kotlin.math.abs

internal data class JournalIndentSelection(
    val roots: List<String>,
    val canIndent: Boolean,
    val canOutdent: Boolean,
)

internal fun journalIndentSelection(blocks: List<WorkspaceBlock>, selected: Set<String>): JournalIndentSelection {
    val byId = blocks.associateBy { it.id }
    val roots = selected.mapNotNull(byId::get).filter { block ->
        generateSequence(block.parentId) { byId[it]?.parentId }.none(selected::contains)
    }
    val first = roots.firstOrNull() ?: return JournalIndentSelection(emptyList(), false, false)
    val siblings = blocks.filter { it.parentId == first.parentId }
    val start = siblings.indexOfFirst { it.id in selected }
    val ordered = siblings.drop(start).take(roots.size).map { it.id }
    val consecutive = ordered.size == roots.size && ordered.toSet() == roots.map { it.id }.toSet()
    return JournalIndentSelection(ordered, consecutive && start > 0, consecutive && first.parentId != null)
}

internal fun journalIndentDirection(horizontalPx: Float, thresholdPx: Float): Boolean? =
    (horizontalPx > 0).takeIf { abs(horizontalPx) >= thresholdPx }

@Composable
internal fun Modifier.journalOutlineGestures(
    blockAt: (Offset) -> String?,
    onPressed: (String?) -> Unit,
    onHold: (String) -> Unit,
    onHorizontal: (String, Boolean?) -> Unit,
    onHorizontalEnd: (Boolean) -> Unit,
    onRange: (String, Float) -> Unit,
    onRangeEnd: () -> Unit,
): Modifier {
    val target by rememberUpdatedState(blockAt)
    val pressed by rememberUpdatedState(onPressed)
    val held by rememberUpdatedState(onHold)
    val horizontal by rememberUpdatedState(onHorizontal)
    val endHorizontal by rememberUpdatedState(onHorizontalEnd)
    val range by rememberUpdatedState(onRange)
    val endRange by rememberUpdatedState(onRangeEnd)
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    return pointerInput(Unit) {
        val indentDistance = 16.dp.toPx()
        val axisDistance = 12.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val id = target(down.position) ?: return@awaitEachGesture
            val hold = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            pressed(id)
            var vertical: Boolean? = null
            var previousDirection: Boolean? = null
            var released = false
            try {
                while (true) {
                    // After the hold, intercept the release before a nested text link or tap sees it.
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val finger = event.changes.firstOrNull { it.id == hold.id } ?: break
                    val delta = finger.position - hold.position
                    if (vertical == null && maxOf(abs(delta.x), abs(delta.y)) >= axisDistance) {
                        vertical = abs(delta.y) >= abs(delta.x)
                    }
                    finger.consume()
                    if (event.changes.any { it.id != hold.id && it.pressed }) break
                    if (vertical == true) range(id, finger.position.y)
                    if (vertical == false) {
                        val direction = journalIndentDirection(delta.x, indentDistance)
                        if (direction != previousDirection) {
                            previousDirection = direction
                            horizontal(id, direction)
                        }
                    }
                    if (!finger.pressed) {
                        released = true
                        if (vertical == null) held(id)
                        break
                    }
                }
            } finally {
                pressed(null)
                if (vertical == true) endRange()
                if (vertical == false) endHorizontal(released)
            }
        }
    }
}
