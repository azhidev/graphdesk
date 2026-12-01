package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun TimeTrackingScreen(
    state: TimeTrackingState,
    graphName: String?,
    controller: TimeTrackingController,
    onBack: (abandonRequestId: String?) -> Unit,
) {
    val draft = state.draft
    val request = state.pending
    val listState = rememberLazyListState()
    var confirmDiscard by remember(draft?.id) { mutableStateOf(false) }
    var confirmAbandon by remember(request?.id) { mutableStateOf(false) }
    val abandon: () -> Unit = { if (state.canAbandonWrite) confirmAbandon = true }
    val requestBack: () -> Unit = {
        when {
            state.canAbandonWrite -> abandon()
            state.canLeave -> onBack(null)
            state.canCancelDraft -> confirmDiscard = true
        }
    }
    BackHandler(onBack = requestBack)

    Surface(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            val content = Modifier.widthIn(max = 640.dp).fillMaxWidth()
            if (draft == null) {
                TimeTrackingList(state, graphName, controller, listState, content, requestBack, abandon)
            } else {
                Column(
                    modifier = content.verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(onClick = requestBack, enabled = state.canCancelDraft) {
                        Text(stringResource(R.string.cancel))
                    }
                    val title = when (draft) {
                        is TimeTrackingDraft.Activity -> R.string.time_add_activity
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
    graphName: String?,
    controller: TimeTrackingController,
    listState: LazyListState,
    modifier: Modifier,
    onBack: () -> Unit,
    onAbandon: () -> Unit,
) {
    val snapshot = state.snapshot
    val names = remember(snapshot?.activities) { snapshot?.activities.orEmpty().associate { it.id to it.name } }
    val runningActivities = remember(snapshot?.running) { snapshot?.running.orEmpty().mapTo(HashSet()) { it.activityId } }
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale, state.zone) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(locale).withZone(state.zone)
    }
    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            TextButton(onClick = onBack, enabled = state.canLeave || state.canAbandonWrite) {
                Text(stringResource(R.string.time_back_to_note))
            }
            TimeTrackingFeedback(state, controller, onAbandon)
        }
        TimeTrackingItems(state, graphName, controller, listState, Modifier.weight(1f), names, runningActivities, formatter)
    }
}

@Composable
private fun TimeTrackingItems(
    state: TimeTrackingState,
    graphName: String?,
    controller: TimeTrackingController,
    listState: LazyListState,
    modifier: Modifier,
    names: Map<String, String>,
    runningActivities: Set<String>,
    formatter: DateTimeFormatter,
) {
    val route = state.key
    val snapshot = state.snapshot
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("title") {
            Column {
                TimeHeading(stringResource(R.string.time_tracking), large = true)
                graphName?.let { TimeName(it) }
                Text(stringResource(R.string.time_local_zone, state.zone.id), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (snapshot != null || state.readProblem != null) {
            item("refresh") {
                if (!state.reloadRequired) {
                    TextButton(onClick = { controller.reload(route) }, enabled = state.canReload) {
                        Text(stringResource(R.string.time_refresh))
                    }
                }
            }
        }
        if (snapshot == null) return@LazyColumn

        item("running") { TimeHeading(stringResource(R.string.time_running)) }
        if (snapshot.running.isEmpty()) item("no running") { Text(stringResource(R.string.time_no_running)) }
        items(snapshot.running, key = { "running:${it.id}" }) { interval ->
            val name = names[interval.activityId] ?: stringResource(R.string.time_unknown_activity)
            IntervalRow(interval, name, formatter, state.zone, state.canAct, onEdit = {
                controller.editInterval(route, interval.id, interval.revision)
            }, onEnd = { controller.end(route, interval.id, interval.revision) })
        }

        item("activities") {
            Column {
                TimeHeading(stringResource(R.string.time_activities))
                TextButton(onClick = { controller.addActivity(route) }, enabled = state.canAct) {
                    Text(stringResource(R.string.time_add_activity))
                }
                if (snapshot.activities.isEmpty()) Text(stringResource(R.string.time_no_activities))
            }
        }
        items(snapshot.activities, key = { "activity:${it.id}" }) { activity ->
            Column {
                TimeName(activity.name)
                if (activity.id in runningActivities) {
                    Text(stringResource(R.string.time_activity_running), style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val startLabel = stringResource(R.string.time_start_named, activity.name)
                    Button(
                        onClick = { controller.start(route, activity.id) },
                        enabled = state.canAct && activity.id !in runningActivities,
                        modifier = Modifier.semantics { contentDescription = startLabel },
                    ) { Text(stringResource(R.string.time_start)) }
                    TextButton(onClick = { controller.addInterval(route, activity.id) }, enabled = state.canAct) {
                        Text(stringResource(R.string.time_add_interval))
                    }
                }
            }
        }

        item("history") { TimeHeading(stringResource(R.string.time_history)) }
        if (snapshot.history.isEmpty()) item("no history") { Text(stringResource(R.string.time_no_history)) }
        items(snapshot.history, key = { "history:${it.id}" }) { interval ->
            val name = names[interval.activityId] ?: stringResource(R.string.time_unknown_activity)
            IntervalRow(interval, name, formatter, state.zone, state.canAct, onEdit = {
                controller.editInterval(route, interval.id, interval.revision)
            })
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
    }
}

@Composable
private fun IntervalRow(
    interval: TrackedInterval,
    name: String,
    formatter: DateTimeFormatter,
    zone: ZoneId,
    enabled: Boolean,
    onEdit: () -> Unit,
    onEnd: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        TimeName(name)
        IntervalTimestamp(R.string.time_started_at, interval.startMs, formatter, zone)
        interval.endMs?.let { IntervalTimestamp(R.string.time_ended_at, it, formatter, zone) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onEnd != null) {
                val endLabel = stringResource(R.string.time_end_named, name)
                Button(onClick = onEnd, enabled = enabled, modifier = Modifier.semantics { contentDescription = endLabel }) {
                    Text(stringResource(R.string.time_end))
                }
            }
            TextButton(onClick = onEdit, enabled = enabled) { Text(stringResource(R.string.time_edit)) }
        }
    }
}

@Composable
private fun IntervalTimestamp(label: Int, ms: Long, formatter: DateTimeFormatter, zone: ZoneId) {
    val instant = Instant.ofEpochMilli(ms)
    val local = formatter.format(instant)
    val offset = utcOffset(zone.rules.getOffset(instant))
    Text(stringResource(label, local, offset), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun TimeTrackingFeedback(state: TimeTrackingState, controller: TimeTrackingController, onAbandon: () -> Unit) {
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
            Text(stringResource(R.string.time_input_help, state.zone.id), style = MaterialTheme.typography.bodyMedium)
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
    val offsets = remember(endpoint.value.text, state.zone) { endpoint.offsets(state.zone) }
    val error = (state.formError as? TimeFormError.Field)?.takeIf { it.field == field }?.reason
    val label = stringResource(if (field == TimeField.Start) R.string.time_start_date_time else R.string.time_end_date_time)
    OutlinedTextField(
        value = endpoint.value,
        onValueChange = { value: TextFieldValue -> controller.editEndpoint(state.key, draft.id, field, value) },
        enabled = state.canEditDraft,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        isError = error != null || (field == TimeField.End && state.formError == TimeFormError.ReverseRange),
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
    )
    if (offsets.size > 1) {
        Text(stringResource(R.string.time_choose_offset, label), style = MaterialTheme.typography.bodySmall)
        for (offset in offsets) {
            FilterChip(
                selected = endpoint.offset == offset,
                onClick = { controller.chooseOffset(state.key, draft.id, field, offset) },
                label = { Text(utcOffset(offset)) },
                enabled = state.canEditDraft,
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
private fun utcOffset(offset: ZoneOffset): String =
    stringResource(R.string.time_utc_offset, if (offset == ZoneOffset.UTC) "+00:00" else offset.id)

@Composable
private fun TimeHeading(text: String, large: Boolean = false) {
    Text(
        text,
        style = if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun TimeName(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
}
