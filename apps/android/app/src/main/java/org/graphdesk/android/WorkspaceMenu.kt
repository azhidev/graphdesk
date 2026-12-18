package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
    content: @Composable (openMenu: () -> Unit) -> Unit,
) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val close = { scope.launch { drawer.close() }; Unit }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            ModalDrawerSheet {
                Row(Modifier.fillMaxWidth().padding(WorkspaceDesign.gutter), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.workspace_menu), style = journalHeadingTextStyle())
                        if (graphName != null) Text(graphName, maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium.forUserContent(graphName))
                    }
                    IconButton(onClick = close) {
                        Icon(painterResource(R.drawable.journal_close), stringResource(R.string.close_dialog))
                    }
                }
                HorizontalDivider()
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
                }
                HorizontalDivider()
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.workspace_appearance)) }, selected = false,
                    icon = { Icon(painterResource(R.drawable.workspace_settings), null) },
                    modifier = Modifier.padding(12.dp),
                    onClick = { close(); onAppearance() },
                )
            }
        },
    ) { content { scope.launch { drawer.open() } } }
    BackHandler(enabled = drawer.isOpen, onBack = close)
}
