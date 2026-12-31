package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

internal fun opensWorkspaceMenu(dx: Float, dy: Float, threshold: Float, rtl: Boolean): Boolean {
    val forward = if (rtl) -dx else dx
    return forward >= threshold && forward > 2 * abs(dy)
}

// Only day headings participate. Block rows, drag handles, editor selection,
// scroll and both system edges never compete with a full-screen drawer drag.
internal fun Modifier.menuSwipe(rtl: Boolean, onOpen: (() -> Unit)?): Modifier =
    if (onOpen == null) this else pointerInput(rtl, onOpen) {
        val edge = 32.dp.toPx()
        val threshold = 56.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.position.x < edge || down.position.x > size.width - edge) return@awaitEachGesture
            while (true) {
                val change = awaitPointerEvent().changes.singleOrNull() ?: break
                if (!change.pressed || change.isConsumed || change.id != down.id) break
                val delta = change.position - down.position
                if (abs(delta.y) > viewConfiguration.touchSlop || change.uptimeMillis - down.uptimeMillis >=
                    viewConfiguration.longPressTimeoutMillis) break
                if (opensWorkspaceMenu(delta.x, delta.y, threshold, rtl)) {
                    change.consume()
                    onOpen()
                    break
                }
            }
        }
    }

@Composable
internal fun WorkspaceMenu(
    current: WorkspaceDestination,
    enabled: (WorkspaceDestination) -> Boolean,
    onSelect: (WorkspaceDestination) -> Unit,
    onAppearance: () -> Unit,
    graphName: String? = null,
    graphs: List<LocalGraph> = emptyList(),
    activeGraphId: GraphId? = null,
    canSwitchGraphs: Boolean = false,
    onSwitchGraph: (GraphId) -> Unit = {},
    onManageGraphs: (() -> Unit)? = null,
    onMenuOpened: () -> Unit = {},
    onMenuClosed: () -> Unit = {},
    onDailyTemplate: (() -> Unit)? = null,
    settingsEnabled: Boolean = true,
    content: @Composable (openMenu: () -> Unit) -> Unit,
) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val close = { scope.launch { drawer.close() }; Unit }
    val opened by rememberUpdatedState(onMenuOpened)
    val closed by rememberUpdatedState(onMenuClosed)
    LaunchedEffect(drawer) {
        snapshotFlow { drawer.currentValue }.collect { value ->
            if (value == DrawerValue.Closed) closed()
        }
    }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            val palette = LocalJournalColors.current
            ModalDrawerSheet(drawerContainerColor = palette.outlineSurface) {
                Row(Modifier.fillMaxWidth().padding(start = WorkspaceDesign.gutter, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(painterResource(R.drawable.workspace_graph), null, Modifier.size(32.dp)
                        .background(palette.accent, WorkspaceDesign.shape).padding(6.dp), tint = palette.onPrimaryButton)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.app_name), Modifier.semantics { heading() },
                            style = journalBrandTextStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (graphName != null) Text(graphName, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, color = palette.toolsText,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                                .forUserContent(graphName))
                    }
                    IconButton(onClick = close) {
                        Icon(painterResource(R.drawable.journal_close), stringResource(R.string.close_dialog))
                    }
                }
                HorizontalDivider(color = palette.divider)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                    for (item in WorkspaceDestination.entries) {
                        if (!enabled(item) && current != item) continue
                        NavigationDrawerItem(
                            label = { Text(stringResource(item.label)) }, selected = current == item,
                            icon = { Icon(painterResource(item.icon), null) },
                            modifier = Modifier.padding(horizontal = 12.dp),
                            onClick = { close(); if (item != current && enabled(item)) onSelect(item) },
                        )
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = palette.divider)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("workspace-menu-settings")
                        .heightIn(min = WorkspaceDesign.touch)
                        .clickable(enabled = settingsEnabled, role = Role.Button) { close(); onAppearance() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(R.drawable.workspace_settings), null, Modifier.size(22.dp), tint = palette.accent)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.workspace_settings), style = MaterialTheme.typography.titleMedium)
                            if (!settingsEnabled) WorkspaceHint(stringResource(R.string.workspace_finish_edit))
                        }
                    }
                    if (onDailyTemplate != null) {
                        NavigationDrawerItem(
                            label = { Text(stringResource(R.string.daily_template_title)) }, selected = false,
                            icon = { Icon(painterResource(R.drawable.workspace_journal), null) },
                            modifier = Modifier.padding(horizontal = 12.dp).testTag("workspace-menu-template"),
                            onClick = { close(); onDailyTemplate() },
                        )
                    }
                    if (graphs.isNotEmpty() || onManageGraphs != null) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text(
                            stringResource(R.string.workspace_graphs),
                            Modifier.padding(horizontal = 24.dp, vertical = 6.dp).semantics { heading() },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        for (graph in graphs) {
                            val active = graph.id == activeGraphId
                            val eligible = active || canSwitchGraphs
                            val label = stringResource(
                                if (active) R.string.current_graph else R.string.open_named_graph,
                                "\u2068${graph.displayName}\u2069",
                            )
                            WorkspaceGraphRow(
                                graph = graph,
                                active = active,
                                enabled = eligible,
                                label = label,
                                onClick = {
                                    if (active) close()
                                    else if (canSwitchGraphs) {
                                        close()
                                        onSwitchGraph(graph.id)
                                    }
                                },
                            )
                        }
                        if (onManageGraphs != null) {
                            val label = stringResource(R.string.workspace_manage_graphs)
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
                                    .heightIn(min = WorkspaceDesign.touch).testTag("workspace-menu-graphs")
                                    .clickable(role = Role.Button) { close(); onManageGraphs() }
                                    .semantics(mergeDescendants = true) { contentDescription = label }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    painterResource(R.drawable.workspace_graph), null,
                                    Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
        },
    ) { content { opened(); scope.launch { drawer.open() } } }
    BackHandler(enabled = drawer.isOpen, onBack = close)
}

@Composable
private fun WorkspaceGraphRow(
    graph: LocalGraph,
    active: Boolean,
    enabled: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    val background = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val foreground = when {
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
            .heightIn(min = 48.dp)
            .background(background, MaterialTheme.shapes.small)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                selected = active
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painterResource(if (active) R.drawable.workspace_check else R.drawable.workspace_graph),
            null, Modifier.size(20.dp), tint = foreground,
        )
        Column(Modifier.weight(1f)) {
            Text(
                graph.displayName,
                color = foreground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge.copy(
                    textDirection = TextDirection.Content,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                ).forUserContent(graph.displayName),
            )
            if (active) Text(
                stringResource(R.string.graph_active_label),
                color = foreground,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}
