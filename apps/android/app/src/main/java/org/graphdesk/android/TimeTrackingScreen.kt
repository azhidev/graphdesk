package org.graphdesk.android

import android.icu.text.DateFormat

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import org.graphdesk.ffi.TrackedInterval
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

@Composable
internal fun TimeTrackingScreen(
    state: TimeTrackingState,
    controller: TimeTrackingController,
    onBack: (abandonRequestId: String?) -> Unit,
) {
    val draft = state.draft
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
        } else if (draft == null || draft is TimeTrackingDraft.ManualTime) {
            TimeTrackingList(
                state, controller, showHistory, { showHistory = it },
                if (showHistory) historyScroll else overviewScroll, abandon, { showStats = true },
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(onClick = requestBack, enabled = state.canCancelDraft) {
                    Text(stringResource(R.string.cancel))
                }
                val title = when (draft) {
                    is TimeTrackingDraft.Activity -> R.string.time_add_activity
                    is TimeTrackingDraft.ManualTime -> error("Manual time is shown in a dialog")
                    is TimeTrackingDraft.Interval ->
                        if (draft.original == null) R.string.time_add_interval else R.string.time_edit_interval
                }
                TimeHeading(stringResource(title), large = true)
                if (draft is TimeTrackingDraft.Interval) {
                    state.snapshot?.activities?.firstOrNull { it.id == draft.activityId }?.let { TimeName(it.name) }
                }
                TimeTrackingForm(state, draft, controller)
                TimeTrackingFeedback(state, controller, abandon)
                Button(onClick = { controller.saveDraft(state.key, draft.id) }, enabled = state.canSaveDraft) {
                    Text(stringResource(R.string.save))
                }
            }
        }
    }

    if (draft is TimeTrackingDraft.ManualTime) {
        ManualTimeDialog(state, draft, controller, requestBack, abandon)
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
                TextButton(onClick = { controller.cancelDraft(state.key, draft.id) }) {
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
    val historyByDay = remember(snapshot?.history, state.zone, showHistory) {
        if (showHistory) {
            snapshot?.history.orEmpty().groupBy {
                Instant.ofEpochMilli(it.startMs).atZone(state.zone).toLocalDate()
            }
        } else emptyMap()
    }
    var chooseActivity by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("toolbar") {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.time_local_zone, state.zone.id),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!showHistory) {
                    TextButton(onClick = onShowStats, enabled = state.canLeave) {
                        Text(stringResource(R.string.time_report))
                    }
                }
                TextButton(onClick = { onShowHistory(!showHistory) }, enabled = state.canLeave) {
                    Text(stringResource(if (showHistory) R.string.time_back_to_overview else R.string.time_history_tab))
                }
            }
        }
        if (state.work == TimeTrackingState.Work.Writing || state.work == TimeTrackingState.Work.Reading ||
            state.readProblem != null || state.writeProblem != null || state.canAbandonWrite
        ) {
            item("feedback") { TimeTrackingFeedback(state, controller, onAbandon) }
        }
        if (state.readProblem != null && !state.reloadRequired && state.canReload) {
            item("retry-read") {
                TextButton(onClick = { controller.reload(route) }) { Text(stringResource(R.string.time_refresh)) }
            }
        }
        if (snapshot == null) return@LazyColumn

        if (showHistory) {
            item("history") {
                Column {
                    TimeHeading(stringResource(R.string.time_history), large = true)
                    TextButton(onClick = { chooseActivity = true }, enabled = state.canAct && snapshot.activities.isNotEmpty()) {
                        Text(stringResource(R.string.time_add_interval))
                    }
                    if (snapshot.history.isEmpty()) Text(stringResource(R.string.time_no_history))
                }
            }
            for ((day, intervals) in historyByDay) {
                item("day:$day") { TimeHeading(calendar.formatDay(day, locale, "yMMMd")) }
                items(intervals, key = { "history:${it.id}" }) { interval ->
                    val name = names[interval.activityId] ?: stringResource(R.string.time_unknown_activity)
                    HistoryRow(interval, name, formatter, state.zone, locale, state.canAct) {
                        controller.editInterval(route, interval.id, interval.revision, calendar)
                    }
                }
            }
            if (snapshot.hasMoreHistory) {
                item("more") {
                    Column {
                        if (state.work == TimeTrackingState.Work.LoadingMore) Status(stringResource(R.string.time_loading_more))
                        TextButton(onClick = { controller.loadMore(route) }, enabled = state.canAct) {
                            Text(stringResource(R.string.time_load_more))
                        }
                    }
                }
            }
        } else {
            item("running") { TimeHeading(stringResource(R.string.time_running), large = true) }
            if (snapshot.running.isEmpty()) item("no running") { Text(stringResource(R.string.time_no_running)) }
            items(snapshot.running, key = { "running:${it.id}" }) { interval ->
                val name = names[interval.activityId] ?: stringResource(R.string.time_unknown_activity)
                IntervalRow(interval, name, formatter, state.zone, state.canAct, onEdit = {
                    controller.editInterval(route, interval.id, interval.revision, calendar)
                }, onEnd = { controller.end(route, interval.id, interval.revision) }, onChooseEnd = {
                    controller.chooseEndTime(route, interval.id, interval.revision, calendar)
                })
            }

            item("activities") {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { TimeHeading(stringResource(R.string.time_activities)) }
                        TextButton(onClick = { controller.addActivity(route) }, enabled = state.canAct) {
                            Text(stringResource(R.string.time_add_activity))
                        }
                    }
                    if (snapshot.activities.isEmpty()) Text(stringResource(R.string.time_no_activities))
                }
            }
            items(snapshot.activities, key = { "activity:${it.id}" }) { activity ->
                val running = activity.id in runningActivities
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            TimeName(activity.name)
                            if (running) Text(stringResource(R.string.time_activity_running), style = MaterialTheme.typography.bodySmall)
                        }
                        TimerAction(
                            label = R.string.time_start, name = activity.name, enabled = state.canAct && !running,
                            onNow = { controller.start(route, activity.id) },
                            onChoose = { controller.chooseStartTime(route, activity.id, calendar) },
                        )
                    }
                }
            }
        }
    }

    if (showHistory && chooseActivity && state.canAct && snapshot != null) {
        AlertDialog(
            onDismissRequest = { chooseActivity = false },
            title = { Text(stringResource(R.string.time_choose_activity)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    for (activity in snapshot.activities) {
                        TextButton(
                            onClick = {
                                chooseActivity = false
                                controller.addInterval(route, activity.id, calendar)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { TimeName(activity.name) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { chooseActivity = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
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
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TimeName(name)
            Text(
                stringResource(R.string.time_history_duration, elapsed),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            if (timing.needsFullTimestamps) {
                IntervalTimestamp(R.string.time_started_at, interval.startMs, dateTimeFormatter, zone)
                IntervalTimestamp(R.string.time_ended_at, endMs, dateTimeFormatter, zone)
            } else {
                val timeFormatter = remember(locale) {
                    DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale)
                }
                Text(
                    stringResource(R.string.time_history_range, timeFormatter.format(timing.start), timeFormatter.format(timing.end)),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TextButton(onClick = onEdit, enabled = enabled) { Text(stringResource(R.string.time_edit)) }
        }
    }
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
    enabled: Boolean,
    onEdit: () -> Unit,
    onEnd: () -> Unit,
    onChooseEnd: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TimeName(name)
            IntervalTimestamp(R.string.time_started_at, interval.startMs, formatter, zone)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimerAction(R.string.time_end, name, enabled, onEnd, onChooseEnd)
                TextButton(onClick = onEdit, enabled = enabled) { Text(stringResource(R.string.time_edit)) }
            }
        }
    }
}

@Composable
private fun IntervalTimestamp(label: Int, ms: Long, formatter: DateFormat, zone: ZoneId) {
    val instant = Instant.ofEpochMilli(ms)
    val local = formatter.format(Date.from(instant))
    val offset = utcOffset(zone.rules.getOffset(instant))
    Text(stringResource(label, local, offset), style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun TimeTrackingFeedback(state: TimeTrackingState, controller: TimeTrackingController, onAbandon: () -> Unit) {
    when (state.work) {
        TimeTrackingState.Work.Writing -> Status(stringResource(R.string.saving))
        TimeTrackingState.Work.Reading -> Status(stringResource(R.string.time_loading))
        TimeTrackingState.Work.LoadingMore, null -> Unit
    }
    if (state.canAbandonWrite) {
        Status(stringResource(R.string.time_retry_exact), error = true)
        Button(onClick = { controller.retryWrite(state.key) }) { Text(stringResource(R.string.time_retry_change)) }
        TextButton(onClick = onAbandon) { Text(stringResource(R.string.time_abandon_write)) }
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
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.time_activity_name)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            )
            if (blank) Status(stringResource(R.string.time_enter_name), error = true)
        }
        is TimeTrackingDraft.Interval -> {
            Text(
                stringResource(R.string.time_input_help, state.zone.id, stringResource(draft.calendar.label)),
                style = MaterialTheme.typography.bodyMedium,
            )
            EndpointField(state, draft, TimeField.Start, controller)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val label = stringResource(R.string.time_leave_running)
                Checkbox(
                    checked = draft.leaveRunning,
                    onCheckedChange = { controller.leaveRunning(key, draft.id, it) },
                    enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = label },
                )
                Text(label)
            }
            if (!draft.leaveRunning) EndpointField(state, draft, TimeField.End, controller)
            if (state.formError == TimeFormError.ReverseRange) Status(stringResource(R.string.time_reverse_range), error = true)
        }
    }
}

@Composable
private fun EndpointField(
    state: TimeTrackingState, draft: TimeTrackingDraft.Interval, field: TimeField, controller: TimeTrackingController,
) {
    val endpoint = draft.endpoint(field)
    val error = (state.formError as? TimeFormError.Field)?.takeIf { it.field == field }?.reason
    TimeEndpointInput(
        endpoint, state.zone, draft.calendar, field, state.canEditDraft, error,
        reversed = field == TimeField.End && state.formError == TimeFormError.ReverseRange,
        onEdit = { controller.editEndpoint(state.key, draft.id, field, it) },
        onOffset = { controller.chooseOffset(state.key, draft.id, field, it) },
    )
}

@Composable
internal fun TimeEndpointInput(
    endpoint: TimeEndpoint,
    zone: ZoneId,
    calendar: WorkspaceCalendar,
    field: TimeField,
    enabled: Boolean,
    error: TimeInputError?,
    reversed: Boolean = false,
    onEdit: (TextFieldValue) -> Unit,
    onOffset: (ZoneOffset) -> Unit,
) {
    val offsets = remember(endpoint.value.text, zone, calendar) { endpoint.offsets(zone, calendar) }
    val label = stringResource(if (field == TimeField.Start) R.string.time_start_date_time else R.string.time_end_date_time)
    OutlinedTextField(
        value = endpoint.value,
        onValueChange = onEdit,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        isError = error != null || reversed,
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
    )
    if (offsets.size > 1) {
        Text(stringResource(R.string.time_choose_offset, label), style = MaterialTheme.typography.bodySmall)
        for (offset in offsets) {
            FilterChip(
                selected = endpoint.offset == offset,
                onClick = { onOffset(offset) },
                label = { Text(utcOffset(offset)) },
                enabled = enabled,
            )
        }
    }
    val message = when (error) {
        null -> null
        TimeInputError.Format -> R.string.time_invalid_datetime
        TimeInputError.Gap -> R.string.time_gap
        TimeInputError.ChooseOffset -> R.string.time_offset_required
    }
    if (message != null) Status(stringResource(message, label), error = true)
}

@Composable
internal fun utcOffset(offset: ZoneOffset): String =
    stringResource(R.string.time_utc_offset, if (offset == ZoneOffset.UTC) "+00:00" else offset.id)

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
    Text(text, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
}
