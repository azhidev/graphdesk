package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun JournalToolbarCustomizationButton(settings: JournalToolbarSettings, onChange: (JournalToolbarSettings) -> Unit) {
    val palette = LocalJournalColors.current
    var expanded by remember { mutableStateOf(false) }
    var anchorTop by remember { mutableFloatStateOf(0f) }
    Box(Modifier.onGloballyPositioned { anchorTop = it.positionInWindow().y }) {
        IconButton(onClick = { expanded = !expanded }) {
            Icon(
                painterResource(R.drawable.journal_keyboard), stringResource(R.string.journal_customize_toolbar),
                tint = palette.toolsText,
            )
        }
        if (expanded) {
            val height = with(LocalDensity.current) { (anchorTop.toDp() - 6.dp).coerceIn(0.dp, 360.dp) }
            // A nonfocusable window leaves the block's text input and IME connection active.
            Popup(
                popupPositionProvider = ToolbarPopupPosition,
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = false),
            ) {
                JournalToolbarCustomization(settings, onChange, onClose = { expanded = false }, modifier = Modifier.heightIn(max = height))
            }
        }
    }
}

private object ToolbarPopupPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val left = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        return IntOffset(left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            (anchorBounds.top - popupContentSize.height).coerceAtLeast(0))
    }
}

private data class ShortcutDrop(val target: JournalShortcut, val after: Boolean)

@Composable
private fun JournalToolbarCustomization(
    settings: JournalToolbarSettings, onChange: (JournalToolbarSettings) -> Unit, onClose: () -> Unit, modifier: Modifier,
) {
    val list = rememberLazyListState()
    var source by remember { mutableStateOf<JournalShortcut?>(null) }
    var target by remember { mutableStateOf<ShortcutDrop?>(null) }
    val latest by rememberUpdatedState(settings)
    val save by rememberUpdatedState(onChange)
    var pointer by remember { mutableStateOf(Offset.Zero) }

    fun hit(point: Offset): ShortcutDrop? {
        val layout = list.layoutInfo
        if (point.x !in 0f..<layout.viewportSize.width.toFloat() || point.y !in 0f..<layout.viewportSize.height.toFloat()) return null
        val y = point.y + layout.viewportStartOffset
        val item = layout.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size } ?: return null
        val shortcut = JournalShortcut.entries.firstOrNull { it.name == item.key } ?: return null
        return ShortcutDrop(shortcut, y >= item.offset + item.size / 2f)
    }

    fun finish(apply: Boolean) {
        val shortcut = source
        val drop = target
        source = null
        target = null
        if (apply && shortcut != null && drop != null) save(latest.drop(shortcut, drop.target, drop.after))
    }

    LaunchedEffect(source) {
        if (source == null) return@LaunchedEffect
        val edge = (list.layoutInfo.viewportSize.height / 5f).coerceAtLeast(1f)
        while (true) {
            withFrameNanos { }
            val bounds = list.layoutInfo.viewportSize
            val point = pointer
            if (point.x !in 0f..<bounds.width.toFloat() || point.y !in 0f..<bounds.height.toFloat()) continue
            val step = when {
                point.y < edge -> (point.y - edge) * 0.25f
                point.y > bounds.height - edge -> (point.y - bounds.height + edge) * 0.25f
                else -> 0f
            }
            if (step != 0f && list.scrollBy(step) != 0f) target = hit(point)?.takeUnless { it.target == source }
        }
    }

    val palette = LocalJournalColors.current
    Surface(
        modifier.width(330.dp), shape = MaterialTheme.shapes.medium,
        color = palette.outlineSurface, contentColor = palette.bodyText,
        shadowElevation = 6.dp,
    ) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.journal_customize_toolbar), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall, color = palette.bodyText)
                TextButton(onClick = onClose) { Text(stringResource(R.string.journal_toolbar_done), color = palette.accent) }
            }
            LazyColumn(state = list, modifier = Modifier.weight(1f, fill = false).fillMaxWidth().pointerInput(list) {
                detectToolbarDragAfterLongPress(
                    onStart = { point ->
                        pointer = point
                        target = null
                        source = hit(point)?.target
                    },
                    onDrag = { point ->
                        if (source != null) {
                            pointer = point
                            target = hit(point)?.takeUnless { it.target == source }
                        }
                    },
                    onEnd = { apply -> finish(apply) },
                )
            }) {
                items(settings.order.size, key = { settings.order[it].name }) { index ->
                    val shortcut = settings.order[index]
                    val label = stringResource(shortcut.label)
                    val accent = palette.accent
                    val moving = source == shortcut
                    val background = if (moving) Modifier.background(palette.buttonActiveFill) else Modifier
                    Row(
                        Modifier.fillMaxWidth().then(background).heightIn(min = 48.dp)
                            .testTag("journal-shortcut-${shortcut.name}").drawBehind {
                                val drop = target?.takeIf { it.target == shortcut } ?: return@drawBehind
                                val stroke = 2.dp.toPx()
                                val y = if (drop.after) size.height - stroke / 2 else stroke / 2
                                drawLine(accent, Offset(0f, y), Offset(size.width, y), stroke)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        JournalShortcutCheckbox(
                            checked = shortcut !in settings.hidden,
                            enabled = source == null,
                            label = label,
                        ) { onChange(settings.setVisible(shortcut, it)) }
                        Icon(
                            painterResource(shortcut.icon), null,
                            Modifier.padding(start = 2.dp).size(18.dp), tint = palette.bodyText,
                        )
                        Text(
                            label, Modifier.weight(1f).padding(start = 6.dp, end = 2.dp),
                            style = MaterialTheme.typography.bodyMedium, color = palette.bodyText,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(onClick = { onChange(settings.moveTo(shortcut, index - 1)) },
                            enabled = index > 0 && source == null) {
                            Icon(painterResource(R.drawable.journal_up),
                                stringResource(R.string.journal_shortcut_move_up, label),
                                Modifier.size(18.dp), tint = palette.navIdleText)
                        }
                        IconButton(onClick = { onChange(settings.moveTo(shortcut, index + 1)) },
                            enabled = index < settings.order.lastIndex && source == null) {
                            Icon(painterResource(R.drawable.journal_down),
                                stringResource(R.string.journal_shortcut_move_down, label),
                                Modifier.size(18.dp), tint = palette.navIdleText)
                        }
                        Box(Modifier.padding(end = 8.dp).size(18.dp).clearAndSetSemantics {}) {
                            Icon(painterResource(R.drawable.journal_drag), null,
                                Modifier.size(18.dp), tint = palette.navIdleText)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Observe the Initial pass so a held drag consumes movement before the list's
 * inner scrollable handler can claim the same vertical gesture.
 */
private suspend fun PointerInputScope.detectToolbarDragAfterLongPress(
    onStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onEnd: (Boolean) -> Unit,
) {
    val slop = viewConfiguration.touchSlop
    val timeout = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
        if (down.isConsumed) return@awaitEachGesture
        val held = withTimeoutOrNull(timeout) {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed || change.isConsumed) break
                val delta = change.position - down.position
                if (maxOf(abs(delta.x), abs(delta.y)) >= slop) break
                val settled = awaitPointerEvent(PointerEventPass.Final)
                if (settled.changes.any { it.isConsumed }) break
            }
            false
        } ?: true
        if (!held) return@awaitEachGesture
        onStart(down.position)
        var completed = false
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    change.consume()
                    completed = true
                    onEnd(true)
                    break
                }
                if (change.isConsumed) break
                onDrag(change.position)
                change.consume()
            }
        } finally {
            if (!completed) onEnd(false)
        }
    }
}

@Composable
private fun JournalShortcutCheckbox(
    checked: Boolean,
    enabled: Boolean,
    label: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalJournalColors.current
    val shape = RoundedCornerShape(3.dp)
    Box(
        Modifier.size(48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(18.dp)
                .alpha(if (enabled) 1f else 0.38f)
                .clip(shape)
                .background(if (checked) palette.accent else Color.Transparent)
                .border(1.5.dp, if (checked) palette.accent else palette.inputBorder, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    painterResource(R.drawable.journal_ok), null,
                    Modifier.size(13.dp), tint = palette.onPrimaryButton,
                )
            }
        }
    }
}
