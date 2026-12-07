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

@Composable
internal fun Modifier.journalOutlineGestures(
    blockAt: (Offset) -> String?,
    onHold: (String) -> Unit,
    onHorizontal: (String, Boolean) -> Unit,
    onRange: (String, Float) -> Unit,
    onRangeEnd: () -> Unit,
): Modifier {
    val target by rememberUpdatedState(blockAt)
    val held by rememberUpdatedState(onHold)
    val horizontal by rememberUpdatedState(onHorizontal)
    val range by rememberUpdatedState(onRange)
    val endRange by rememberUpdatedState(onRangeEnd)
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    return pointerInput(Unit) {
        val indentDistance = 32.dp.toPx()
        val axisDistance = 12.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val id = target(down.position) ?: return@awaitEachGesture
            val hold = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            var vertical: Boolean? = null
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
                    if (!finger.pressed) {
                        if (vertical == null) held(id)
                        else if (vertical == false && abs(delta.x) >= indentDistance) horizontal(id, delta.x > 0)
                        break
                    }
                }
            } finally {
                if (vertical == true) endRange()
            }
        }
    }
}
