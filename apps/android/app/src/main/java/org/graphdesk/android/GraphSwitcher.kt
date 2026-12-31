package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest

internal class QuickGraphSelection {
    var pointer by mutableStateOf<Offset?>(null)
        private set
    private var triggerBounds = Rect.Zero
    var panelBounds by mutableStateOf(Rect.Zero)
    val rows = mutableStateMapOf<GraphId, Rect>()

    fun begin(point: Offset, trigger: Rect) {
        triggerBounds = trigger
        pointer = point
    }

    fun move(point: Offset) { pointer = point }

    fun highlight(): GraphId? = pointer?.let(::target)

    fun release(point: Offset): GraphId? {
        val chosen = if (pointer != null) target(point) else null
        cancel()
        return chosen
    }

    fun cancel() {
        pointer = null
        panelBounds = Rect.Zero
        rows.clear()
    }

    private fun target(point: Offset): GraphId? =
        if (panelBounds.contains(point) && !triggerBounds.contains(point)) rows.entries.firstOrNull { it.value.contains(point) }?.key else null

    fun edgeDirection(edge: Float): Int {
        val point = pointer ?: return 0
        if (!panelBounds.contains(point) || triggerBounds.contains(point)) return 0
        val inset = edge.coerceAtMost(panelBounds.height / 3)
        return when {
            point.y < panelBounds.top + inset -> -1
            point.y >= panelBounds.bottom - inset -> 1
            else -> 0
        }
    }
}

/** Observe the button's press before its normal click handler, claiming it only after the hold. */
@Composable
internal fun Modifier.holdForGraphSelection(
    enabled: Boolean,
    selection: QuickGraphSelection,
    onChoose: (GraphId) -> Unit,
): Modifier {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val choose by rememberUpdatedState(onChoose)
    return onGloballyPositioned { coordinates = it }.pointerInput(enabled, selection) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var point = down.position
            val endedEarly = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val finger = event.changes.singleOrNull()?.takeIf { it.id == down.id }
                    if (finger == null || !finger.pressed || finger.isConsumed ||
                        (finger.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    point = finger.position
                }
                true
            }
            if (endedEarly == true) return@awaitEachGesture
            val layout = coordinates?.takeIf { it.isAttached } ?: return@awaitEachGesture
            selection.begin(layout.localToRoot(point), layout.boundsInRoot())
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (finger.isConsumed || !layout.isAttached) break
                    finger.consume()
                    if (event.changes.size != 1) break
                    val position = layout.localToRoot(finger.position)
                    if (!finger.pressed) {
                        selection.release(position)?.let { choose(it) }
                        break
                    }
                    selection.move(position)
                }
            } finally {
                selection.cancel()
            }
        }
    }
}

@Composable
internal fun QuickGraphPicker(
    graphs: List<LocalGraph>,
    activeId: GraphId,
    enabled: Boolean,
    selection: QuickGraphSelection,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberLazyListState()
    val selected by remember(selection) { derivedStateOf { selection.highlight() } }
    val edge = with(LocalDensity.current) { 32.dp.toPx() }
    val step = with(LocalDensity.current) { 6.dp.toPx() }
    LaunchedEffect(selection, scroll, edge, step, enabled) {
        if (!enabled) return@LaunchedEffect
        snapshotFlow { selection.edgeDirection(edge) }.collectLatest { direction ->
            if (direction != 0) {
                do {
                    withFrameNanos { }
                } while (scroll.scrollBy(direction * step) != 0f)
            }
        }
    }
    Surface(
        modifier.clearAndSetSemantics { hideFromAccessibility() },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 5.dp,
    ) {
        LazyColumn(
            Modifier.fillMaxWidth().onGloballyPositioned { selection.panelBounds = it.boundsInRoot() },
            state = scroll,
        ) {
            itemsIndexed(graphs, key = { _, graph -> graph.id.value }) { index, graph ->
                if (index != 0) HorizontalDivider()
                GraphListRow(graph, graph.id == activeId, enabled, graph.id == selected, selection)
            }
        }
    }
}

@Composable
internal fun GraphList(
    graphs: List<LocalGraph>,
    activeId: GraphId?,
    enabled: Boolean,
    onOpen: (GraphId) -> Unit,
) {
    if (graphs.isEmpty()) return
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth()) {
            graphs.forEachIndexed { index, graph ->
                key(graph.id) {
                    if (index != 0) HorizontalDivider()
                    GraphListRow(graph, graph.id == activeId, enabled, onOpen = onOpen)
                }
            }
        }
    }
}

@Composable
private fun GraphListRow(
    graph: LocalGraph,
    active: Boolean,
    enabled: Boolean,
    highlighted: Boolean = false,
    selection: QuickGraphSelection? = null,
    onOpen: ((GraphId) -> Unit)? = null,
) {
    val eligible = !active && enabled
    val background = when {
        highlighted && eligible -> MaterialTheme.colorScheme.primary
        active -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val foreground = when {
        highlighted && eligible -> MaterialTheme.colorScheme.onPrimary
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        !eligible -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val hitBounds = if (selection != null && eligible) {
        DisposableEffect(selection, graph.id) {
            onDispose { selection.rows.remove(graph.id) }
        }
        Modifier.onGloballyPositioned { selection.rows[graph.id] = it.boundsInRoot() }
    } else Modifier
    val label = stringResource(if (active) R.string.current_graph else R.string.open_named_graph, graph.displayName)
    val action = if (onOpen != null && !active) {
        Modifier.clickable(enabled = eligible, role = Role.Button) { onOpen(graph.id) }
    } else Modifier
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).then(hitBounds).background(background).then(action)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                selected = active
            }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(if (active) R.drawable.workspace_check else R.drawable.workspace_graph),
            null, Modifier.size(20.dp), tint = foreground)
        Text(graph.displayName, Modifier.weight(1f), color = foreground, maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                .forUserContent(graph.displayName))
        if (active && LocalDensity.current.fontScale <= 1.4f) Text(stringResource(R.string.graph_active_label), color = foreground,
            style = MaterialTheme.typography.labelMedium)
        else if (highlighted && eligible) Icon(painterResource(R.drawable.workspace_check), null,
            Modifier.size(18.dp), tint = foreground)
    }
}

@Composable
internal fun GraphSwitcherButton(
    name: String,
    enabled: Boolean,
    quickEnabled: Boolean,
    selection: QuickGraphSelection,
    onBrowse: () -> Unit,
    onChoose: (GraphId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    TextButton(
        onClick = onBrowse,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp).holdForGraphSelection(quickEnabled, selection, onChoose),
        contentPadding = PaddingValues(horizontal = 6.dp),
        colors = ButtonDefaults.textButtonColors(
            contentColor = palette.bodyText,
            disabledContentColor = palette.bodyText.copy(alpha = 0.38f),
        ),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                painterResource(R.drawable.journal_logo), null,
                Modifier.width(metrics.brandLogoWidth).height(metrics.brandLogoHeight),
                tint = palette.accent,
            )
            Text(
                name,
                modifier = Modifier.weight(1f, fill = false),
                style = journalBrandTextStyle().forUserContent(name),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Icon(painterResource(R.drawable.journal_down), stringResource(R.string.switch_graph), Modifier.size(16.dp),
                tint = palette.navIdleText)
        }
    }
}
