package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.graphdesk.ffi.JournalTaskPriority
import org.graphdesk.ffi.JournalTaskState
import org.graphdesk.ffi.WorkspaceBlock

internal val JournalTaskState.label: Int
    get() = when (this) {
        JournalTaskState.TODO -> R.string.journal_task_todo
        JournalTaskState.DONE -> R.string.journal_task_done
    }

internal val JournalTaskState.storageStatus: String
    get() = when (this) {
        JournalTaskState.TODO -> "todo"
        JournalTaskState.DONE -> "done"
    }

internal val JournalTaskPriority.label: Int
    get() = when (this) {
        JournalTaskPriority.LOW -> R.string.journal_task_priority_low
        JournalTaskPriority.MEDIUM -> R.string.journal_task_priority_medium
        JournalTaskPriority.HIGH -> R.string.journal_task_priority_high
    }

/** Keep unfinished rows and their original ancestor path in the outline. */
internal fun journalWithoutCompleted(blocks: List<WorkspaceBlock>, focused: String? = null): List<WorkspaceBlock> {
    val byId = blocks.associateBy { it.id }
    val keep = mutableSetOf<String>()
    for (block in blocks) {
        if (block.taskStatus == "done" && block.id != focused) continue
        var id: String? = block.id
        while (id != null && keep.add(id)) id = byId[id]?.parentId
    }
    return blocks.filter { it.id in keep }
}

@Composable
internal fun JournalDayHeading(
    date: String, today: Boolean, hidden: Boolean, onChooseDate: () -> Unit, onToggleCompleted: () -> Unit,
    onToday: () -> Unit,
) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current ==
        androidx.compose.ui.unit.LayoutDirection.Rtl
    val compact = LocalDensity.current.fontScale > 1.15f || LocalConfiguration.current.screenWidthDp < 360
    val action = stringResource(if (hidden) R.string.journal_show_completed else R.string.journal_task_filter_hide_completed)
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(metrics.dateRadius)
    Column(Modifier.fillMaxWidth().background(palette.pageBackground)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier.weight(1f).heightIn(min = metrics.dateHeight)
                    .clip(shape).background(palette.dateCardBackground)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.journal_choose_day), onClick = onChooseDate)
                    .semantics { heading() },
            ) {
                Box(
                    Modifier
                        .align(androidx.compose.ui.BiasAbsoluteAlignment(if (rtl) -1f else 1f, 0f))
                        .fillMaxHeight()
                        .fillMaxWidth(if (metrics.mobile) 0.53f else 0.60f),
                ) {
                    JournalDateArtwork(Modifier.matchParentSize(), mobile = metrics.mobile)
                }
                Column(
                    Modifier.align(Alignment.CenterStart).padding(horizontal = metrics.datePadding, vertical = 8.dp),
                ) {
                    if (today) Text(
                        stringResource(R.string.journal_today),
                        color = palette.accent,
                        fontWeight = FontWeight.Bold,
                        style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        date,
                        style = if (today) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                        fontWeight = if (today) FontWeight.Medium else FontWeight.SemiBold,
                        color = if (today) palette.dateCardSecondary else palette.dateCardText,
                    )
                }
            }
            if (!today) {
                val back = stringResource(R.string.journal_back_today)
                Surface(
                    onClick = onToday,
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = back },
                    shape = shape,
                    color = palette.outlineSurface,
                    contentColor = palette.accent,
                ) {
                    Row(
                        Modifier.clearAndSetSemantics {}.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(painterResource(R.drawable.journal_up), null, Modifier.size(16.dp))
                        Text(stringResource(R.string.journal_today), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            val showLabel = today && !compact
            Surface(
                onClick = onToggleCompleted,
                modifier = Modifier.width(if (showLabel) 100.dp else 48.dp).heightIn(min = 48.dp)
                    .semantics { contentDescription = action },
                shape = shape,
                color = if (hidden) palette.buttonActiveFill else palette.outlineSurface,
                contentColor = if (hidden) palette.accent else palette.navIdleText,
            ) {
                Row(
                    Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(
                        painterResource(if (hidden) R.drawable.workspace_visible else R.drawable.workspace_hidden),
                        null, Modifier.size(20.dp),
                    )
                    if (showLabel) Text(
                        stringResource(if (hidden) R.string.journal_show_short else R.string.journal_hide_short),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        HorizontalDivider(color = palette.divider)
    }
}

@Composable
internal fun JournalTaskFeedback(session: SessionId, controller: JournalBlockEditor, modifier: Modifier = Modifier) {
    val pending by controller.taskChange.collectAsStateWithLifecycle()
    val change = pending?.takeIf { it.session == session }
    val host = remember(session) { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val message = if (change == null) null else stringResource(
        when (change.status) {
            "done" -> R.string.journal_task_marked_done
            "todo" -> R.string.journal_task_marked_todo
            else -> R.string.journal_task_cleared
        },
    )
    val undo = stringResource(R.string.journal_task_undo)
    val undoFailed = stringResource(R.string.journal_task_undo_failed)
    LaunchedEffect(change, message, undo, undoFailed) {
        if (change == null || message == null) return@LaunchedEffect
        when (host.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Long)) {
            SnackbarResult.Dismissed -> controller.dismissTaskChange(change)
            SnackbarResult.ActionPerformed -> controller.undoTaskChange(change) { saved ->
                if (!saved) scope.launch { host.showSnackbar(undoFailed) }
            }
        }
    }
    SnackbarHost(host, modifier)
}

@Composable
internal fun JournalTaskSwipeBadge(task: JournalTaskState, armed: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalJournalColors.current
    Surface(
        modifier,
        shape = MaterialTheme.shapes.small,
        color = if (armed) palette.primaryButton else palette.tagBackground,
        contentColor = if (armed) palette.onPrimaryButton else palette.tagText,
    ) {
        val action = stringResource(task.label)
        Text(
            stringResource(if (armed) R.string.journal_task_release else R.string.journal_task_swipe_further, action),
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
