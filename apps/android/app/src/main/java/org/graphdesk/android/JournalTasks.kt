package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

internal enum class JournalTaskFilter(val label: Int) {
    All(R.string.journal_filter_all), Tasks(R.string.journal_filter_tasks), Open(R.string.journal_filter_open_tasks),
}

internal data class JournalFilter(val mode: JournalTaskFilter = JournalTaskFilter.All, val hideCompleted: Boolean = false) {
    val active get() = mode != JournalTaskFilter.All || hideCompleted

    fun matches(status: String?): Boolean = when {
        status == "done" -> !hideCompleted && mode != JournalTaskFilter.Open
        status != null -> true // Unknown task states are not assumed completed.
        else -> mode == JournalTaskFilter.All
    }
}

internal data class JournalProjection(val blocks: List<WorkspaceBlock>, val context: Set<String>)

/** Keep actual ancestor rows as read-only context; never rewrite parent IDs. */
internal fun journalProject(blocks: List<WorkspaceBlock>, filter: JournalFilter, pinned: Set<String>): JournalProjection {
    if (!filter.active) return JournalProjection(blocks, emptySet())
    val byId = blocks.associateBy { it.id }
    val matches = blocks.filter { it.id in pinned || filter.matches(it.taskStatus) }.mapTo(mutableSetOf()) { it.id }
    val keep = mutableSetOf<String>()
    for (match in matches) {
        var id: String? = match
        while (id != null && keep.add(id)) id = byId[id]?.parentId
    }
    return JournalProjection(blocks.filter { it.id in keep }, keep - matches)
}

internal fun journalWithoutCompleted(blocks: List<WorkspaceBlock>, focused: String? = null): List<WorkspaceBlock> =
    journalProject(blocks, JournalFilter(hideCompleted = true), setOfNotNull(focused)).blocks

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun JournalDayHeading(
    date: String, today: Boolean, hidden: Boolean, onChooseDate: () -> Unit, onToggleCompleted: () -> Unit,
    onToday: () -> Unit,
    primary: String? = null,
    secondary: String? = null,
    season: JournalSeason? = null,
    dayKey: String? = null,
    onMenuSwipe: (() -> Unit)? = null,
    anchorDay: Boolean = true,
) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    Column(
        Modifier.fillMaxWidth().background(palette.pageBackground)
            .menuSwipe(LocalLayoutDirection.current == LayoutDirection.Rtl, onMenuSwipe)
            .padding(horizontal = metrics.rowShift).padding(top = if (LocalJournalCompact.current) 4.dp else 8.dp),
    ) {
        JournalDateCard(
            title = primary ?: date,
            secondary = secondary.orEmpty(),
            onClick = onChooseDate,
            modifier = Modifier.testTag("date-card:${dayKey ?: date}").semantics { heading() },
            season = season,
            anchorDay = anchorDay,
        )
    }
}

@Composable
private fun JournalToolsTitle(modifier: Modifier = Modifier) {
    val small = LocalJournalCompact.current || LocalConfiguration.current.screenWidthDp < 375
    Text(
        stringResource(R.string.journal),
        modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        fontSize = if (small) 20.sp else 22.sp,
        letterSpacing = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 0.sp else (-0.5f).sp,
        color = LocalJournalColors.current.bodyText,
    )
}

@Composable
private fun JournalDayArrow(previous: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val pointsLeft = previous == (LocalLayoutDirection.current == LayoutDirection.Ltr)
    val color = LocalJournalColors.current.toolsText
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(WorkspaceDesign.touch)) {
        Icon(
            painterResource(R.drawable.journal_down),
            stringResource(if (previous) R.string.journal_previous_day else R.string.journal_next_day),
            Modifier.size(20.dp).rotate(if (pointsLeft) 90f else -90f),
            tint = if (enabled) color else color.copy(alpha = 0.38f),
        )
    }
}

@Composable
private fun JournalToolsLayout(modifier: Modifier, actions: @Composable () -> Unit) {
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(
            start = metrics.rowShift,
            end = metrics.rowShift,
            top = metrics.toolsMarginTop,
            bottom = metrics.toolsMarginBottom,
        ),
    ) {
        // Keep all five targets intact. Only the revealed row grows at large text or narrow widths.
        val controlsWidth = WorkspaceDesign.touch * 5 + 4.dp
        val stacked = maxWidth < controlsWidth + 86.dp * LocalDensity.current.fontScale
        Column {
            if (stacked) JournalToolsTitle()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!stacked) JournalToolsTitle(Modifier.weight(1f))
                FlowRow(
                    if (stacked) Modifier.fillMaxWidth() else Modifier.width(controlsWidth),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) { actions() }
            }
        }
    }
}

@Composable
internal fun JournalTools(
    filter: JournalFilter,
    settings: JournalSettings,
    onCalendar: () -> Unit,
    dayNavigationEnabled: Boolean,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onFilter: (JournalFilter) -> Unit,
    onSettings: (JournalSettings) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onCompactChange: ((Boolean) -> Unit)? = null,
    onDailyTemplate: (() -> Unit)? = null,
) {
    val palette = LocalJournalColors.current
    var filterMenu by remember { mutableStateOf(false) }
    var settingsMenu by remember { mutableStateOf(false) }
    JournalToolsLayout(modifier) {
        JournalDayArrow(previous = true, enabled = dayNavigationEnabled, onClick = onPreviousDay)
        JournalDayArrow(previous = false, enabled = dayNavigationEnabled, onClick = onNextDay)
        JournalToolButton(
            onClick = onCalendar,
            icon = R.drawable.journal_calendar,
            contentDescription = stringResource(R.string.journal_calendar),
            height = WorkspaceDesign.touch,
            minWidth = WorkspaceDesign.touch,
            color = palette.toolsText,
        )
        Box {
            JournalToolButton(
                onClick = { filterMenu = true }, icon = R.drawable.journal_filter,
                contentDescription = stringResource(R.string.journal_filters), active = filter.active,
                activeFill = palette.toolsActiveFill, activeColor = palette.accent,
                height = WorkspaceDesign.touch, minWidth = WorkspaceDesign.touch, color = palette.toolsText,
            )
            DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                for (mode in JournalTaskFilter.entries) {
                    JournalMenuChoice(mode.label, filter.mode == mode && (mode != JournalTaskFilter.All || !filter.hideCompleted)) {
                        onFilter(if (mode == JournalTaskFilter.All) JournalFilter() else filter.copy(mode = mode))
                        filterMenu = false
                    }
                }
                JournalMenuChoice(R.string.journal_show_completed, !filter.hideCompleted && filter.mode != JournalTaskFilter.Open,
                    enabled = filter.mode != JournalTaskFilter.Open) {
                    onFilter(filter.copy(hideCompleted = !filter.hideCompleted))
                    filterMenu = false
                }
            }
        }
        Box {
            JournalToolButton(
                onClick = { settingsMenu = true }, icon = R.drawable.workspace_settings,
                contentDescription = stringResource(R.string.journal_settings),
                height = WorkspaceDesign.touch, minWidth = WorkspaceDesign.touch, color = palette.toolsText,
            )
            DropdownMenu(expanded = settingsMenu, onDismissRequest = { settingsMenu = false }) {
                for (mode in JournalScrollMode.entries) {
                    JournalMenuChoice(
                        if (mode == JournalScrollMode.DayByDay) R.string.journal_day_by_day
                        else R.string.journal_continuous,
                        settings.scrollMode == mode,
                    ) {
                        onSettings(settings.withScrollMode(mode)); settingsMenu = false
                    }
                }
                JournalMenuChoice(R.string.journal_show_related, settings.relatedPages) {
                    onSettings(settings.copy(relatedPages = !settings.relatedPages)); settingsMenu = false
                }
                JournalMenuChoice(R.string.journal_show_tracked, settings.trackedTime) {
                    onSettings(settings.copy(trackedTime = !settings.trackedTime)); settingsMenu = false
                }
                JournalMenuChoice(R.string.journal_show_scheduled_habits, settings.scheduledHabits) {
                    onSettings(settings.copy(scheduledHabits = !settings.scheduledHabits)); settingsMenu = false
                }
                if (onDailyTemplate != null) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.daily_template_title)) }, onClick = { settingsMenu = false; onDailyTemplate() })
                }
                if (onCompactChange != null) {
                    JournalMenuChoice(R.string.journal_outline, !compact) {
                        onCompactChange(false); settingsMenu = false
                    }
                    JournalMenuChoice(R.string.journal_compact, compact) {
                        onCompactChange(true); settingsMenu = false
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalMenuChoice(label: Int, checked: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        trailingIcon = { if (checked) Text("✓") },
        modifier = Modifier.semantics { selected = checked },
        enabled = enabled,
        onClick = onClick,
    )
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
