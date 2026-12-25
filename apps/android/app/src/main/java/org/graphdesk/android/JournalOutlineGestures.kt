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
import org.graphdesk.ffi.JournalTaskState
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

internal enum class JournalGestureRegion { Dot, Body }

/**
 * A row is editable when the controller focuses it or the native field handoff
 * still points at it during a transfer. Editing rows only route gutter/bullet
 * swipes; their text region stays with the native text field for caret,
 * selection handles, composition and clipboard actions.
 */
internal fun journalBlockIsEditable(id: String, focused: String?, handoffOwner: String?): Boolean =
    id == focused || id == handoffOwner

internal fun journalGestureRegion(
    x: Float,
    rowEdge: Float,
    handle: Float,
    handleEnd: Float,
    contentEnd: Float,
    editable: Boolean,
): JournalGestureRegion? {
    if (editable) {
        return when {
            x >= rowEdge && x < handleEnd -> JournalGestureRegion.Dot
            else -> null
        }
    }
    return when {
        x >= handle && x < handleEnd -> JournalGestureRegion.Dot
        x >= handleEnd && x < contentEnd -> JournalGestureRegion.Body
        else -> null
    }
}

internal enum class JournalSwipeStage { Reveal, Indent, TaskPreview, TaskArmed }

internal data class JournalSwipe(val right: Boolean, val stage: JournalSwipeStage) {
    // Task commands follow the finger; nesting follows the reading direction.
    fun increasesIndent(rtl: Boolean) = right != rtl

    fun taskState(rtl: Boolean): JournalTaskState? =
        if (stage == JournalSwipeStage.TaskPreview || stage == JournalSwipeStage.TaskArmed) {
            if (right != rtl) JournalTaskState.TODO else JournalTaskState.DONE
        } else null
}

internal class JournalSwipeTracker(
    private val reveal: Float, private val indent: Float, private val preview: Float, private val arm: Float,
) {
    private var taskGesture = false

    fun update(horizontal: Float): JournalSwipe? {
        val distance = abs(horizontal)
        if (distance >= preview) taskGesture = true
        val stage = when {
            distance < reveal -> return null
            distance >= arm -> JournalSwipeStage.TaskArmed
            taskGesture -> JournalSwipeStage.TaskPreview
            distance >= indent -> JournalSwipeStage.Indent
            else -> JournalSwipeStage.Reveal
        }
        return JournalSwipe(horizontal > 0, stage)
    }

    fun release(horizontal: Float?, shown: JournalSwipe?): JournalSwipe? {
        return horizontal?.let(::update)?.takeIf {
            it == shown && (it.stage == JournalSwipeStage.TaskArmed || it.stage == JournalSwipeStage.Indent)
        }
    }
}

/**
 * An indent stage is actionable when the current selection can move that way; a task stage is
 * actionable only once armed and only when it changes the block's stored task state.
 */
internal fun journalSwipeActionable(
    swipe: JournalSwipe?,
    rtl: Boolean,
    canMoveIndent: (Boolean) -> Boolean,
    canAssignTask: Boolean,
    currentTask: String?,
): Boolean {
    val current = swipe ?: return false
    return when (current.stage) {
        JournalSwipeStage.Indent -> canMoveIndent(current.increasesIndent(rtl))
        JournalSwipeStage.TaskArmed -> {
            val task = current.taskState(rtl) ?: return false
            canAssignTask && task.swipedStatus(currentTask) != currentTask
        }
        JournalSwipeStage.Reveal, JournalSwipeStage.TaskPreview -> false
    }
}

internal fun journalSwipeHaptic(armed: Boolean, actionable: Boolean): Boolean = actionable && !armed

private enum class JournalGesture { TapOrScroll, Horizontal, Held }

internal data class JournalGestureActions(
    val onPressed: (String?) -> Unit,
    val onBodyHold: (String) -> Unit,
    val onDotHold: (String) -> Unit,
    val onHorizontal: (String, JournalSwipe?) -> Unit,
    val onHorizontalEnd: (String, JournalSwipe?) -> Unit,
    val onDrag: (String, Offset) -> Unit,
    val onDragEnd: (Offset?) -> Unit,
    val swipeActionable: (String, JournalSwipe?) -> Boolean = { _, _ -> false },
)

internal data class JournalGestureTarget(
    val id: String,
    val dot: Boolean,
    val actions: androidx.compose.runtime.State<JournalGestureActions?>,
)

internal fun <T> List<T>.journalGestureSection(itemIndex: Int, start: (T) -> Int): T? {
    val match = binarySearch { start(it).compareTo(itemIndex) }
    return getOrNull(if (match >= 0) match else -match - 2)
}

@Composable
internal fun Modifier.journalBackgroundTap(onTap: () -> Unit): Modifier {
    val tap by rememberUpdatedState(onTap)
    return pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            // Observe the Final pass so row, control and gesture handlers win.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed) return@awaitEachGesture
            var moved = false
            var up: androidx.compose.ui.input.pointer.PointerInputChange? = null
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) {
                    moved = true
                    break
                }
                if ((change.position - down.position).getDistance() > slop) moved = true
                if (!change.pressed) {
                    up = change
                    break
                }
            }
            val released = up
            if (!moved && released != null && !released.isConsumed) tap()
        }
    }
}

@Composable
internal fun Modifier.journalOutlineGestures(
    blockAt: (Offset) -> JournalGestureTarget?,
): Modifier {
    val target by rememberUpdatedState(blockAt)
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    return pointerInput(Unit) {
        val revealDistance = 11.dp.toPx()
        val indentDistance = 36.dp.toPx()
        val previewDistance = 104.dp.toPx()
        val armDistance = 144.dp.toPx()
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val hit = target(down.position) ?: return@awaitEachGesture
            val id = hit.id
            var finger = down
            val gesture = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    finger = event.changes.singleOrNull()?.takeIf { it.id == down.id } ?: break
                    if (hit.actions.value == null || !finger.pressed || finger.isConsumed) break
                    val delta = finger.position - down.position
                    if (maxOf(abs(delta.x), abs(delta.y)) >= slop) {
                        if (abs(delta.x) > abs(delta.y) * 1.25f) {
                            finger.consume()
                            return@withTimeoutOrNull JournalGesture.Horizontal
                        }
                        break // The list handles a vertical move before the hold.
                    }
                    val settled = awaitPointerEvent(PointerEventPass.Final)
                    if (settled.changes.any { it.isConsumed }) break
                }
                JournalGesture.TapOrScroll
            } ?: JournalGesture.Held
            if (gesture == JournalGesture.TapOrScroll) return@awaitEachGesture
            val initialActions = hit.actions.value ?: return@awaitEachGesture
            if (gesture == JournalGesture.Held) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (!hit.dot) initialActions.onBodyHold(id)
            }
            initialActions.onPressed(id)
            val swipeTracker = JournalSwipeTracker(revealDistance, indentDistance, previewDistance, armDistance)
            var swipe: JournalSwipe? = null
            var hapticArmed = false
            var released: Offset? = null
            var dragged = false
            var stayedOnDot = hit.dot
            try {
                while (true) {
                    val actions = hit.actions.value ?: break
                    val delta = finger.position - down.position
                    val moved = maxOf(abs(delta.x), abs(delta.y)) >= slop
                    if (gesture == JournalGesture.Horizontal) {
                        val next = swipeTracker.update(delta.x)
                        if (next != swipe) {
                            swipe = next
                            actions.onHorizontal(id, next)
                            val actionable = next != null && actions.swipeActionable(id, next)
                            if (journalSwipeHaptic(hapticArmed, actionable)) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            hapticArmed = actionable
                        }
                    } else if (hit.dot) {
                        stayedOnDot = stayedOnDot && !moved
                    } else if (dragged || (moved && abs(delta.y) >= abs(delta.x))) {
                        dragged = true
                        actions.onDrag(id, finger.position)
                    }
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    finger = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (finger.isConsumed || hit.actions.value == null) break
                    if (event.changes.size != 1) {
                        finger.consume()
                        break
                    }
                    if (finger.changedToUp()) {
                        finger.consume()
                        released = finger.position
                        break
                    }
                    finger.consume()
                }
            } finally {
                val current = hit.actions.value
                val actions = current ?: initialActions
                if (current == null) released = null
                actions.onPressed(null)
                if (gesture == JournalGesture.Horizontal) {
                    actions.onHorizontalEnd(id, swipeTracker.release(released?.let { it.x - down.position.x }, swipe))
                } else if (hit.dot) {
                    if (stayedOnDot && released != null && (released - down.position).getDistance() < slop) {
                        actions.onDotHold(id)
                    }
                } else if (dragged) {
                    actions.onDragEnd(released)
                }
            }
        }
    }
}
