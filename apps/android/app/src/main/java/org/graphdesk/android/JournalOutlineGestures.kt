package org.graphdesk.android

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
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

internal val journalMenuSwipeDistance = 144.dp

internal enum class JournalSwipeStage { Reveal, Indent, Secondary }

internal data class JournalSwipe(val right: Boolean, val stage: JournalSwipeStage)

internal fun journalSwipe(horizontal: Float, reveal: Float, indent: Float, secondary: Float): JournalSwipe? =
    when {
        abs(horizontal) >= secondary -> JournalSwipe(horizontal > 0, JournalSwipeStage.Secondary)
        abs(horizontal) >= indent -> JournalSwipe(horizontal > 0, JournalSwipeStage.Indent)
        abs(horizontal) >= reveal -> JournalSwipe(horizontal > 0, JournalSwipeStage.Reveal)
        else -> null
    }

private enum class JournalGesture { TapOrScroll, Horizontal, Held }

@Composable
internal fun Modifier.journalOutlineGestures(
    blockAt: (Offset) -> String?,
    onPressed: (String?) -> Unit,
    onHold: (String) -> Unit,
    onHorizontal: (String, JournalSwipe?) -> Unit,
    onHorizontalEnd: (String, JournalSwipe?) -> Unit,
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
        val revealDistance = 11.dp.toPx()
        val indentDistance = 36.dp.toPx()
        val secondaryDistance = journalMenuSwipeDistance.toPx()
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val id = target(down.position) ?: return@awaitEachGesture
            var finger = down
            val gesture = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    finger = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!finger.pressed || finger.isConsumed || event.changes.any { it.id != down.id && it.pressed }) break
                    val delta = finger.position - down.position
                    if (maxOf(abs(delta.x), abs(delta.y)) >= slop) {
                        if (abs(delta.x) > abs(delta.y)) {
                            finger.consume()
                            return@withTimeoutOrNull JournalGesture.Horizontal
                        }
                        break
                    }
                    val settled = awaitPointerEvent(PointerEventPass.Final)
                    if (settled.changes.any { it.isConsumed }) break
                }
                JournalGesture.TapOrScroll
            } ?: JournalGesture.Held
            if (gesture == JournalGesture.TapOrScroll) return@awaitEachGesture
            if (gesture == JournalGesture.Held) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            pressed(id)
            var vertical = if (gesture == JournalGesture.Horizontal) false else null
            var swipe: JournalSwipe? = null
            var released = false
            try {
                while (true) {
                    val delta = finger.position - down.position
                    if (vertical == null && maxOf(abs(delta.x), abs(delta.y)) >= slop) {
                        vertical = abs(delta.y) >= abs(delta.x)
                    }
                    if (vertical == true) range(id, finger.position.y)
                    if (vertical == false) {
                        val next = journalSwipe(delta.x, revealDistance, indentDistance, secondaryDistance)
                        if (next != swipe) {
                            if (next?.stage == JournalSwipeStage.Secondary && swipe?.stage != JournalSwipeStage.Secondary) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            swipe = next
                            horizontal(id, swipe)
                        }
                    }
                    // Capture the claimed swipe without letting the row click or the list scroll.
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    finger = event.changes.firstOrNull { it.id == down.id } ?: break
                    // Compose delivers platform cancellation as an already-consumed up event.
                    if (finger.isConsumed || event.changes.any { it.id != down.id && it.pressed }) break
                    if (finger.changedToUp()) {
                        // Only commit a stage that was shown before release and is still under the finger.
                        released = vertical != false || swipe == journalSwipe(
                            finger.position.x - down.position.x, revealDistance, indentDistance, secondaryDistance,
                        )
                        finger.consume()
                        if (vertical == null) held(id)
                        break
                    }
                    finger.consume()
                }
            } finally {
                pressed(null)
                if (vertical == true) endRange()
                if (vertical == false) endHorizontal(id, swipe.takeIf { released })
            }
        }
    }
}
