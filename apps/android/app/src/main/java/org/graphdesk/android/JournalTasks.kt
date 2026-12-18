package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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

/**
 * Long-swipe toward To-do toggles task membership, so both open and completed tasks clear to a
 * regular block. Swiping the opposite way still marks the block done.
 */
internal fun JournalTaskState.swipedStatus(current: String?): String? = when (this) {
    JournalTaskState.TODO -> if (current == null) "todo" else null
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

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun JournalDayHeading(
    date: String, today: Boolean, hidden: Boolean, onChooseDate: () -> Unit, onToggleCompleted: () -> Unit,
    onToday: () -> Unit,
    primary: String? = null,
    secondary: String? = null,
    hueDegrees: Float = 0f,
    dayKey: String? = null,
) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    Column(
        Modifier.fillMaxWidth().background(palette.pageBackground)
            .padding(horizontal = metrics.rowShift),
    ) {
        JournalDateCard(
            title = primary ?: date,
            secondary = secondary.orEmpty(),
            onClick = onChooseDate,
            modifier = Modifier.testTag("date-card:${dayKey ?: date}").semantics { heading() },
            hueDegrees = hueDegrees,
        )
    }
}

@Composable
internal fun JournalTools(
    hidden: Boolean,
    onToday: () -> Unit,
    onCalendar: () -> Unit,
    onToggleCompleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val filterAction = stringResource(
        if (hidden) R.string.journal_show_completed else R.string.journal_task_filter_hide_completed,
    )
    val buttonPadding = if (metrics.mobile) 8.dp else 10.dp
    Row(
        modifier.fillMaxWidth().padding(
            start = metrics.rowShift,
            end = metrics.rowShift,
            top = metrics.toolsMarginTop,
            bottom = metrics.toolsMarginBottom,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (metrics.mobile) 3.dp else 6.dp),
    ) {
        Text(
            stringResource(R.string.journal),
            style = journalHeadingTextStyle(),
            modifier = Modifier.weight(1f),
        )
        JournalToolButton(
            onClick = onToday,
            icon = R.drawable.journal_calendar,
            label = stringResource(R.string.journal_today),
            contentDescription = stringResource(R.string.journal_today),
            outline = true,
            height = 48.dp,
            minWidth = 48.dp,
            horizontalPadding = buttonPadding,
            iconSize = 20.dp,
            color = palette.toolsText,
        )
        JournalToolButton(
            onClick = onCalendar,
            icon = R.drawable.journal_down,
            contentDescription = stringResource(R.string.journal_calendar),
            outline = true,
            height = 48.dp,
            minWidth = 48.dp,
            horizontalPadding = buttonPadding,
            color = palette.toolsText,
        )
        JournalToolButton(
            onClick = onToggleCompleted,
            icon = R.drawable.journal_filter,
            label = if (hidden) stringResource(R.string.journal_filter_open) else null,
            contentDescription = filterAction,
            outline = true,
            active = hidden,
            height = 48.dp,
            minWidth = 48.dp,
            horizontalPadding = buttonPadding,
            color = palette.toolsText,
        )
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
internal fun JournalTaskSwipeBadge(
    task: JournalTaskState?,
    armed: Boolean,
    modifier: Modifier = Modifier,
    current: String? = null,
) {
    val palette = LocalJournalColors.current
    Surface(
        modifier,
        shape = MaterialTheme.shapes.small,
        color = if (armed) palette.primaryButton else palette.tagBackground,
        contentColor = if (armed) palette.onPrimaryButton else palette.tagText,
    ) {
        // A null target clears task membership, so the badge must say so rather than hiding.
        val action = stringResource(
            task?.label ?: if (current == "done") R.string.journal_task_clear_task else R.string.journal_task_clear_todo,
        )
        Text(
            stringResource(if (armed) R.string.journal_task_release else R.string.journal_task_swipe_further, action),
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
