package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
    val colors = MaterialTheme.colorScheme
    val compact = LocalDensity.current.fontScale > 1.15f || LocalConfiguration.current.screenWidthDp < 360
    val action = stringResource(if (hidden) R.string.journal_show_completed else R.string.journal_task_filter_hide_completed)
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 60.dp)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.journal_choose_day), onClick = onChooseDate)
                    .semantics { heading() }.padding(start = 4.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (today || !compact) Box(
                    Modifier.size(if (compact) 28.dp else 36.dp)
                        .background(if (today) colors.primaryContainer else colors.surfaceContainer, MaterialTheme.shapes.small),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.workspace_calendar), null, Modifier.size(20.dp),
                        tint = if (today) colors.onPrimaryContainer else colors.onSurfaceVariant)
                }
                Column(Modifier.weight(1f)) {
                    if (today) Text(stringResource(R.string.journal_today), color = colors.primary,
                        fontWeight = FontWeight.Bold,
                        style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall)
                    Text(date, style = if (today) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                        fontWeight = if (today) FontWeight.Normal else FontWeight.SemiBold,
                        color = if (today) colors.onSurfaceVariant else colors.onSurface)
                }
                if (!today && compact) Icon(painterResource(R.drawable.workspace_down), null, Modifier.size(16.dp))
            }
            if (!today) {
                val back = stringResource(R.string.journal_back_today)
                Surface(onClick = onToday, modifier = Modifier.heightIn(min = 48.dp)
                    .semantics { contentDescription = back }, shape = MaterialTheme.shapes.small,
                    color = colors.surface, contentColor = colors.primary) {
                    Row(Modifier.clearAndSetSemantics {}.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(painterResource(R.drawable.outline_up), null, Modifier.size(16.dp))
                        Text(stringResource(R.string.journal_today), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            val showLabel = today && !compact
            Surface(
                onClick = onToggleCompleted,
                modifier = Modifier.width(if (showLabel) 100.dp else 48.dp).heightIn(min = 48.dp)
                    .semantics { contentDescription = action },
                shape = MaterialTheme.shapes.small,
                color = if (hidden) colors.primaryContainer else colors.surface,
                contentColor = if (hidden) colors.onPrimaryContainer else colors.onSurfaceVariant,
            ) {
                Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                    Icon(painterResource(if (hidden) R.drawable.workspace_visible else R.drawable.workspace_hidden),
                        null, Modifier.size(20.dp))
                    if (showLabel) Text(stringResource(if (hidden) R.string.journal_show_short else R.string.journal_hide_short),
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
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
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier,
        shape = MaterialTheme.shapes.small,
        color = if (armed) colors.primary else colors.surfaceContainerHigh,
        contentColor = if (armed) colors.onPrimary else colors.onSurface,
    ) {
        val action = stringResource(task.label)
        Text(
            stringResource(if (armed) R.string.journal_task_release else R.string.journal_task_swipe_further, action),
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
