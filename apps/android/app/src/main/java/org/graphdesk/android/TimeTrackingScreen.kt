package org.graphdesk.android

import android.icu.text.DateFormat
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import org.graphdesk.ffi.TrackedInterval

@Composable
internal fun TimeTrackingScreen(
    state: TimeTrackingState,
    controller: TimeTrackingController,
    onBack: (abandonRequestId: String?) -> Unit,
) {
    val draft = state.draft
    val newInterval = (draft as? TimeTrackingDraft.Interval)?.takeIf { it.original == null }
    val request = state.pending
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var showStats by rememberSaveable { mutableStateOf(false) }
    val overviewScroll = rememberLazyListState()
    val historyScroll = rememberLazyListState()
    var confirmDiscard by remember(draft?.id) { mutableStateOf(false) }
    var confirmAbandon by remember(request?.id) { mutableStateOf(false) }
    val abandon: () -> Unit = { if (state.canAbandonWrite) confirmAbandon = true }
    val requestBack: () -> Unit = {
        when {
            state.canAbandonWrite -> abandon()
            state.canLeave -> when {
                showStats -> showStats = false
                showHistory -> showHistory = false
                else -> onBack(null)
            }
            state.canCancelDraft -> if (draft is TimeTrackingDraft.ManualTime) {
                controller.cancelDraft(state.key, draft.id)
            } else confirmDiscard = true
        }
    }
    BackHandler(onBack = requestBack)

    Box(Modifier.fillMaxSize()) {
        if (draft == null && showStats) {
            TimeReportScreen(state, controller, requestBack)
        } else if (draft == null || draft is TimeTrackingDraft.ManualTime || newInterval != null) {
            TimeTrackingList(
                state, controller, showHistory, { showHistory = it },
                if (showHistory) historyScroll else overviewScroll, abandon, { showStats = true },
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(WorkspaceDesign.gutter),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(onClick = requestBack, enabled = state.canCancelDraft,
                    modifier = Modifier.testTag("time-form-cancel").heightIn(min = WorkspaceDesign.touch)) {
                    Text(stringResource(R.string.cancel))
                }
                val title = when (draft) {
                    is TimeTrackingDraft.Activity -> R.string.time_add_activity
                    is TimeTrackingDraft.ManualTime -> error("Manual time is shown in a dialog")
                    is TimeTrackingDraft.Interval -> R.string.time_edit_interval
                }
                TimeHeading(stringResource(title), large = true)
                if (draft is TimeTrackingDraft.Interval) {
                    state.snapshot?.activities?.firstOrNull { it.id == draft.activityId }?.let { TimeName(it.name) }
                }
                key(draft.id) { TimeTrackingForm(state, draft, controller) }
                TimeTrackingFeedback(state, controller, abandon)
                Button(onClick = { controller.saveDraft(state.key, draft.id) }, enabled = state.canSaveDraft,
                    modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceDesign.touch).testTag("time-form-save"),
                    shape = WorkspaceDesign.shape) {
                    Text(stringResource(R.string.save))
                }
            }
        }
    }

    if (draft is TimeTrackingDraft.ManualTime) {
        key(draft.id) { ManualTimeDialog(state, draft, controller, requestBack, abandon) }
    }

    if (newInterval != null) key(newInterval.id) {
        TimeEntryDialog(
            state, newInterval, controller, requestBack, abandon,
            title = stringResource(R.string.time_add_interval), tag = "time-interval",
        ) {
            TimeTrackingForm(state, newInterval, controller)
        }
    }

    if (confirmDiscard && draft != null && state.canCancelDraft) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.time_discard_title)) },
            text = { Text(stringResource(R.string.time_discard_message)) },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.time_keep_editing)) }
            },
            confirmButton = {
                TextButton(onClick = { controller.cancelDraft(state.key, draft.id) }, modifier = Modifier.testTag("time-discard")) {
                    Text(stringResource(R.string.time_discard))
                }
            },
        )
    }

    if (confirmAbandon && state.canAbandonWrite && request != null) {
        AlertDialog(
            onDismissRequest = { confirmAbandon = false },
            title = { Text(stringResource(R.string.time_abandon_write)) },
            text = { Text(stringResource(R.string.time_abandon_message)) },
            dismissButton = {
                TextButton(onClick = { confirmAbandon = false }) { Text(stringResource(R.string.cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmAbandon = false
                    onBack(request.id)
                }) { Text(stringResource(R.string.time_back_to_note)) }
            },
        )
    }
}

@Composable
private fun TimeTrackingList(
    state: TimeTrackingState,
    controller: TimeTrackingController,
    showHistory: Boolean,
    onShowHistory: (Boolean) -> Unit,
    listState: LazyListState,
    onAbandon: () -> Unit,
    onShowStats: () -> Unit,
) {
    val route = state.key
    val snapshot = state.snapshot
    val names = remember(snapshot?.activities) { snapshot?.activities.orEmpty().associate { it.id to it.name } }
    val runningActivities = remember(snapshot?.running) { snapshot?.running.orEmpty().mapTo(HashSet()) { it.activityId } }
    val locale = LocalConfiguration.current.locales[0]
    val calendar = LocalWorkspaceCalendar.current
    val formatter = remember(locale, state.zone, calendar) {
        calendar.formatter("yMMMdjms", locale, state.zone)
    }
    val dayFormatter = remember(locale, calendar) { calendar.formatter("yMMMd", locale, ZoneOffset.UTC) }
    var chooseActivity by rememberSaveable { mutableStateOf(false) }
    // Share one foreground clock. Only the visible elapsed labels read its value.
    val owner = LocalLifecycleOwner.current
    val ticking = !showHistory && runningActivities.isNotEmpty() && state.draft == null
    val now = produceState(System.currentTimeMillis(), owner, ticking) {
        if (ticking) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(1_000)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag(if (showHistory) "time-history" else "time-overview"),
        contentPadding = PaddingValues(WorkspaceDesign.gutter),
    ) {
        item("toolbar") {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    WorkspaceHeading(stringResource(if (showHistory) R.string.time_history else R.string.time_tracking))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!showHistory) TextButton(onClick = onShowStats, enabled = state.canLeave,
                            modifier = Modifier.testTag("time-open-report").heightIn(min = WorkspaceDesign.touch)) {
                            Text(stringResource(R.string.time_report))
                            TimeChevron()
                        }
                        IconButton(onClick = { chooseActivity = true },
                            enabled = state.canAct && !snapshot?.activities.isNullOrEmpty(),
                            modifier = Modifier.testTag("time-add-interval").size(WorkspaceDesign.touch)) {
                            Icon(painterResource(R.drawable.journal_plus), stringResource(R.string.time_add_interval),
                                Modifier.size(22.dp))
                        }
                    }
                }
                TimeViews(showHistory, state.canLeave, onShowHistory)
                TimeContext(calendar, state.zone)
            }
        }
        if (state.draft == null && (state.work == TimeTrackingState.Work.Writing ||
                (state.work == TimeTrackingState.Work.Reading && snapshot != null) ||
                state.readProblem != null || state.writeProblem != null || state.canAbandonWrite)
        ) {
            item("feedback") { Column { TimeTrackingFeedback(state, controller, onAbandon) } }
        }
        if (state.readProblem != null && !state.reloadRequired && state.canReload) {
            item("retry-read") {
                TextButton(onClick = { controller.reload(route) }) { Text(stringResource(R.string.time_refresh)) }
            }
        }
        if (snapshot == null) {
            if (state.readProblem == null && state.sessionProblem == null) item("skeleton") {
                WorkspaceSkeleton(rows = 5, rowHeight = 72.dp, spacing = 10.dp)
            }
            return@LazyColumn
        }

        if (showHistory) {
            if (snapshot.history.isEmpty()) item("history-empty") { TimeEmpty(R.string.time_no_history) }
            // Keep the repository order, even when a page continues the previous local day.
            itemsIndexed(snapshot.history, key = { _, interval -> "history:${interval.id}" }) { index, interval ->
                val day = Instant.ofEpochMilli(interval.startMs).atZone(state.zone).toLocalDate()
                if (index == 0 || Instant.ofEpochMilli(snapshot.history[index - 1].startMs)
                        .atZone(state.zone).toLocalDate() != day) {
                    TimeGroup(remember(day, dayFormatter) { dayFormatter.formatCivilDay(day).timePart() })
                }
                val name = names[interval.activityId] ?: stringResource(R.string.time_unknown_activity)
                HistoryRow(interval, name, formatter, state.zone, locale, state.canAct) {
                    controller.editInterval(route, interval.id, interval.revision, calendar)
                }
            }
            if (snapshot.hasMoreHistory) {
                item("more") {
                    Column {
                        if (state.work == TimeTrackingState.Work.LoadingMore) Status(stringResource(R.string.time_loading_more))
                        TextButton(onClick = { controller.loadMore(route) }, enabled = state.canAct,
                            modifier = Modifier.testTag("time-history-more").heightIn(min = WorkspaceDesign.touch)) {
                            Text(stringResource(R.string.time_load_more))
                        }
                    }
                }
            }
        } else {
            if (snapshot.running.isNotEmpty()) item("running") {
                TimeGroup(stringResource(R.string.time_running))
            } else if (snapshot.activities.isNotEmpty()) item("no running") { TimeEmpty(R.string.time_no_running) }
            items(snapshot.running, key = { "running:${it.id}" }) { interval ->
                val name = names[interval.activityId] ?: stringResource(R.string.time_unknown_activity)
                IntervalRow(interval, name, formatter, state.zone, now, state.canAct, onCorrectStart = {
                    controller.correctStartTime(route, interval.id, interval.revision, calendar)
                }, onEdit = {
                    controller.editInterval(route, interval.id, interval.revision, calendar)
                }, onEnd = { controller.end(route, interval.id, interval.revision) }, onChooseEnd = {
                    controller.chooseEndTime(route, interval.id, interval.revision, calendar)
                })
            }

            item("activities") {
                Column {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        TimeGroup(stringResource(R.string.time_activities))
                        TextButton(onClick = { controller.addActivity(route) }, enabled = state.canAct,
                            modifier = Modifier.testTag("time-add-activity").heightIn(min = WorkspaceDesign.touch)) {
                            Icon(painterResource(R.drawable.journal_plus), null, Modifier.size(18.dp))
                            Text(stringResource(R.string.time_add_activity), Modifier.padding(start = 4.dp))
                        }
                    }
                    if (snapshot.activities.isEmpty()) TimeEmpty(R.string.time_no_activities)
                }
            }
            items(snapshot.activities, key = { "activity:${it.id}" }) { activity ->
                val running = activity.id in runningActivities
                Column(Modifier.testTag("time-activity:${activity.id}")) {
                    ActivityLine(activity.name, running) {
                        TimerAction(
                            label = R.string.time_start, name = activity.name, enabled = state.canAct,
                            activityId = activity.id,
                            onNow = { controller.start(route, activity.id) },
                            onChoose = { controller.chooseStartTime(route, activity.id, calendar) },
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    if (chooseActivity && state.canAct && snapshot != null) {
        AlertDialog(
            onDismissRequest = { chooseActivity = false },
            title = { Text(stringResource(R.string.time_choose_activity)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(snapshot.activities, key = { it.id }) { activity ->
                        TextButton(
                            onClick = {
                                chooseActivity = false
                                controller.addInterval(route, activity.id, calendar)
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceDesign.touch)
                                .testTag("time-interval-activity:${activity.id}"),
                        ) { Box(Modifier.fillMaxWidth()) { TimeName(activity.name) } }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { chooseActivity = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

// Isolate formatted fragments only. Activity names keep their own content direction.
internal fun String.timePart() = "\u2068$this\u2069"
internal fun String.timeLtr() = "\u2066$this\u2069"

@Composable
internal fun TimeContext(calendar: WorkspaceCalendar, zone: ZoneId) {
    Text(stringResource(R.string.time_calendar_zone, stringResource(calendar.label).timePart(), zone.id.timeLtr()),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun TimeChevron(back: Boolean = false, description: String? = null) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Icon(painterResource(R.drawable.journal_down), description,
        Modifier.size(20.dp).rotate(if (rtl != back) 90f else -90f))
}

@Composable
private fun TimeViews(history: Boolean, enabled: Boolean, select: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(9.dp)
    Row(Modifier.fillMaxWidth().selectableGroup().background(colors.surfaceVariant, WorkspaceDesign.shape)
        .padding(3.dp).height(IntrinsicSize.Min)) {
        for (past in listOf(false, true)) {
            val active = past == history
            val highlight = if (active) Modifier.background(colors.primaryContainer)
                .border(1.dp, colors.primary, shape) else Modifier
            Box(Modifier.weight(1f).fillMaxHeight().clip(shape).then(highlight)
                .testTag(if (past) "time-tab-history" else "time-tab-overview")
                .selectable(active, enabled = enabled, role = Role.Tab) { if (!active) select(past) }
                .heightIn(min = WorkspaceDesign.touch).padding(6.dp),
                contentAlignment = Alignment.Center) {
                Text(stringResource(if (past) R.string.time_history_tab else R.string.time_overview),
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    color = if (active) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TimeGroup(label: String) {
    Text(label, Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun TimeEmpty(message: Int) {
    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(painterResource(R.drawable.workspace_time), null, Modifier.size(28.dp),
            tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(message), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun ActivityLine(name: String, alreadyRunning: Boolean, actions: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        val stack = maxWidth < 260.dp || LocalDensity.current.fontScale > 1.3f
        val trailing: @Composable () -> Unit = {
            if (alreadyRunning) Text(stringResource(R.string.time_activity_running),
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            else actions()
        }
        if (stack) Column(Modifier.heightIn(min = WorkspaceDesign.touch).padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TimeName(name)
            trailing()
        } else Row(Modifier.fillMaxWidth().heightIn(min = WorkspaceDesign.touch),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) { TimeName(name) }
            trailing()
        }
    }
}

@Composable
private fun HistoryRow(
    interval: TrackedInterval,
    name: String,
    dateTimeFormatter: DateFormat,
    zone: ZoneId,
    locale: Locale,
    enabled: Boolean,
    onEdit: () -> Unit,
) {
    val endMs = checkNotNull(interval.endMs) // The history query returns completed intervals.
    val timing = remember(interval.startMs, endMs, zone) { HistoryTiming(interval.startMs, endMs, zone) }
    val elapsed = remember(locale, timing) { formatElapsed(timing.elapsed, locale) }
    Column(Modifier.fillMaxWidth().testTag("time-history-row:${interval.id}")
        .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.time_edit_interval),
            onClick = onEdit)
        .heightIn(min = WorkspaceDesign.touch).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(end = 8.dp)) { TimeName(name) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(elapsed.timePart(), style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary)
                TimeChevron()
            }
        }
        if (timing.needsFullTimestamps) {
            IntervalTimestamp(R.string.time_started_at, interval.startMs, dateTimeFormatter, zone)
            IntervalTimestamp(R.string.time_ended_at, endMs, dateTimeFormatter, zone)
        } else {
            val timeFormatter = remember(locale) {
                DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale)
            }
            Text(stringResource(R.string.time_history_range, timeFormatter.format(timing.start).timePart(),
                timeFormatter.format(timing.end).timePart()), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider()
}

internal fun formatElapsed(duration: Duration, locale: Locale, keepHours: Boolean = false): String {
    val seconds = duration.seconds
    val parts = listOf(
        (if (keepHours) 0 else seconds / 86_400) to MeasureUnit.DAY,
        (if (keepHours) seconds / 3_600 else seconds / 3_600 % 24) to MeasureUnit.HOUR,
        seconds / 60 % 60 to MeasureUnit.MINUTE,
        seconds % 60 to MeasureUnit.SECOND,
    ).filter { (value, _) -> value > 0 }.map { (value, unit) -> Measure(value, unit) }
    val measures = parts.ifEmpty {
        if (duration.isZero) listOf(Measure(0, MeasureUnit.SECOND))
        else listOf(Measure(duration.toMillis(), MeasureUnit.MILLISECOND))
    }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).formatMeasures(*measures.toTypedArray())
}

@Composable
private fun IntervalRow(
    interval: TrackedInterval,
    name: String,
    formatter: DateFormat,
    zone: ZoneId,
    now: State<Long>,
    enabled: Boolean,
    onCorrectStart: () -> Unit,
    onEdit: () -> Unit,
    onEnd: () -> Unit,
    onChooseEnd: () -> Unit,
) {
    val id = interval.activityId
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("time-running:$id")
        .background(MaterialTheme.colorScheme.primaryContainer, WorkspaceDesign.shape)
        .padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.testTag("time-edit:${interval.id}")
                .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.time_edit_interval),
                    onClick = onEdit)
                .heightIn(min = WorkspaceDesign.touch).padding(end = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TimeName(name)
                    TimeChevron()
                }
                RunningElapsed(id, interval.startMs, now)
            }
            TimerAction(R.string.time_end, name, enabled, onEnd, onChooseEnd, activityId = id)
        }
        FlowRow(Modifier.fillMaxWidth().testTag("time-correct-start:${interval.id}")
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.time_edit_start),
                onClick = onCorrectStart).heightIn(min = WorkspaceDesign.touch),
            horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically) {
            IntervalTimestamp(R.string.time_started_at, interval.startMs, formatter, zone)
            Text(stringResource(R.string.time_edit_start), Modifier.padding(start = 4.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun RunningElapsed(activityId: String, startMs: Long, now: State<Long>) {
    val endMs = now.value
    if (endMs < startMs) return
    val seconds = Duration.between(Instant.ofEpochMilli(startMs), Instant.ofEpochMilli(endMs)).seconds
    val locale = LocalConfiguration.current.locales[0]
    val clock = String.format(locale, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    val spoken = stringResource(R.string.time_history_duration, formatElapsed(Duration.ofSeconds(seconds), locale).timePart())
    Text(clock.timeLtr(), Modifier.testTag("time-elapsed:$activityId")
        .semantics(mergeDescendants = true) { contentDescription = spoken },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"))
}

@Composable
private fun IntervalTimestamp(label: Int, ms: Long, formatter: DateFormat, zone: ZoneId) {
    val instant = Instant.ofEpochMilli(ms)
    val local = formatter.format(Date.from(instant))
    val offset = utcOffset(zone.rules.getOffset(instant))
    Text(stringResource(label, local.timePart(), offset), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun TimeTrackingFeedback(state: TimeTrackingState, controller: TimeTrackingController, onAbandon: () -> Unit) {
    when (state.work) {
        TimeTrackingState.Work.Writing -> Status(stringResource(R.string.saving))
        TimeTrackingState.Work.Reading -> if (state.snapshot != null) Status(stringResource(R.string.time_loading))
        TimeTrackingState.Work.LoadingMore, null -> Unit
    }
    if (state.canAbandonWrite) {
        Status(stringResource(R.string.time_retry_exact), error = true)
        Button(onClick = { controller.retryWrite(state.key) },
            modifier = Modifier.testTag("time-retry-write").heightIn(min = WorkspaceDesign.touch)) {
            Text(stringResource(R.string.time_retry_change))
        }
        TextButton(onClick = onAbandon,
            modifier = Modifier.testTag("time-abandon").heightIn(min = WorkspaceDesign.touch)) {
            Text(stringResource(R.string.time_abandon_write))
        }
    }
    state.writeProblem?.let { problem ->
        val message = when (problem) {
            GraphProblem.Conflict, GraphProblem.NotFound -> R.string.time_conflict
            GraphProblem.Invalid -> if (state.draft is TimeTrackingDraft.Activity) R.string.time_invalid_name else R.string.error_invalid
            else -> problem.messageResource()
        }
        Status(stringResource(message), error = true)
    }
    state.readProblem?.let { problem ->
        Status(stringResource(R.string.time_read_failed), error = true)
        if (problem != state.writeProblem) Text(stringResource(problem.messageResource()))
    }
    if (state.reloadRequired && state.sessionProblem == null) {
        TextButton(onClick = { controller.reload(state.key) }, enabled = state.canReload) {
            Text(stringResource(if (state.draft == null) R.string.time_refresh else R.string.discard_and_reload))
        }
    }
}

@Composable
private fun TimeTrackingForm(state: TimeTrackingState, draft: TimeTrackingDraft, controller: TimeTrackingController) {
    val key = state.key
    val enabled = state.canEditDraft
    when (draft) {
        is TimeTrackingDraft.ManualTime -> Unit
        is TimeTrackingDraft.Activity -> {
            val blank = state.formError == TimeFormError.Name
            OutlinedTextField(
                value = draft.name,
                onValueChange = { controller.editName(key, draft.id, it) },
                enabled = enabled,
                isError = blank || state.writeProblem == GraphProblem.Invalid,
                modifier = Modifier.fillMaxWidth().testTag("time-activity-name"),
                label = { Text(stringResource(R.string.time_activity_name)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                    .forUserContent(draft.name.text),
            )
            if (blank) Status(stringResource(R.string.time_enter_name), error = true)
        }
        is TimeTrackingDraft.Interval -> {
            TimeContext(draft.calendar, state.zone)
            EndpointField(state, draft, TimeField.Start, controller)
            Row(Modifier.fillMaxWidth().testTag("time-leave-running")
                .toggleable(draft.leaveRunning, enabled = enabled, role = Role.Checkbox,
                onValueChange = { controller.leaveRunning(key, draft.id, it) }).heightIn(min = WorkspaceDesign.touch),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Checkbox(checked = draft.leaveRunning, onCheckedChange = null, enabled = enabled)
                Text(stringResource(R.string.time_leave_running))
            }
            if (!draft.leaveRunning) {
                HorizontalDivider()
                EndpointField(state, draft, TimeField.End, controller)
                val start = draft.start.resolve(state.zone, draft.calendar) as? TimeEndpoint.Resolution.Valid
                val end = draft.end.resolve(state.zone, draft.calendar) as? TimeEndpoint.Resolution.Valid
                if (start != null && end != null) IntervalPreview(start.ms, end.ms)
            }
        }
    }
}

@Composable
private fun EndpointField(
    state: TimeTrackingState, draft: TimeTrackingDraft.Interval, field: TimeField, controller: TimeTrackingController,
) {
    val endpoint = draft.endpoint(field)
    val error = (state.formError as? TimeFormError.Field)?.takeIf { it.field == field }?.reason
    val now = LocalDateTime.now(state.zone)
    val fallback = if (field == TimeField.End) draft.start.parts(draft.calendar).withFallback(now) else now
    TimeEndpointInput(
        endpoint, state.zone, draft.calendar, field, fallback, state.canEditDraft, error,
        reversed = field == TimeField.End && state.formError == TimeFormError.ReverseRange,
        onEdit = { controller.editEndpoint(state.key, draft.id, field, it) },
        onOffset = { controller.chooseOffset(state.key, draft.id, field, it) },
    )
}

@Composable
internal fun utcOffset(offset: ZoneOffset): String =
    stringResource(R.string.time_utc_offset, if (offset == ZoneOffset.UTC) "+00:00" else offset.id).timeLtr()

@Composable
internal fun TimeHeading(text: String, large: Boolean = false) {
    Text(
        text,
        style = if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
internal fun TimeName(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content)
        .forUserContent(text))
}
