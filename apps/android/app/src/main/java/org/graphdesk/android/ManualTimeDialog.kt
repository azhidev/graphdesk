package org.graphdesk.android

import androidx.annotation.StringRes
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Date

private enum class ManualValuePicker { Date, Clock }

@Composable
internal fun TimerAction(@StringRes label: Int, name: String, enabled: Boolean, onNow: () -> Unit, onChoose: () -> Unit) {
    val start = label == R.string.time_start
    val actionName = stringResource(if (start) R.string.time_start_named else R.string.time_end_named, name)
    val chooseName = stringResource(if (start) R.string.time_choose_start_named else R.string.time_choose_end_named, name)
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = ButtonDefaults.shape,
            color = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.12f),
            contentColor = if (enabled) colors.onPrimary else colors.onSurface.copy(alpha = 0.38f),
        ) {
            Box(
                Modifier.minimumInteractiveComponentSize()
                    .combinedClickable(enabled = enabled, role = Role.Button, onClick = onNow,
                        onLongClick = onChoose, onLongClickLabel = chooseName)
                    .semantics { contentDescription = actionName }
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(label), style = MaterialTheme.typography.labelLarge) }
        }
        TextButton(onClick = onChoose, enabled = enabled, modifier = Modifier.semantics { contentDescription = chooseName }) {
            Text(stringResource(R.string.time_choose_time))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ManualTimeDialog(
    state: TimeTrackingState,
    draft: TimeTrackingDraft.ManualTime,
    controller: TimeTrackingController,
    onDismiss: () -> Unit,
    onAbandon: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val direction = LocalLayoutDirection.current
    val locale = configuration.locales[0]
    val start = draft.field == TimeField.Start
    val title = stringResource(if (start) R.string.time_choose_start else R.string.time_choose_end)
    val confirm = stringResource(R.string.save)
    val cancel = stringResource(R.string.cancel)
    val formatter = remember(draft.calendar, locale, state.zone) {
        draft.calendar.formatter("yMMMdjmsSSS", locale, state.zone)
    }
    val instant = (draft.resolve(state.zone) as? TimeEndpoint.Resolution.Valid)?.ms?.let(Instant::ofEpochMilli)
    val key = state.key
    var picker by rememberSaveable(draft.id) { mutableStateOf<ManualValuePicker?>(null) }
    val opened = Instant.ofEpochMilli(draft.openedAtMs).atZone(state.zone)
    val endpoint = draft.custom.local(draft.calendar) ?: opened.toLocalDateTime()
    fun editDateTime(local: LocalDateTime) {
        controller.editManualTime(key, draft.id, TimeEndpoint.pickerValue(local, draft.calendar))
        picker = null
    }
    if (picker == ManualValuePicker.Date) {
        CompositionLocalProvider(LocalWorkspaceCalendar provides draft.calendar) {
            JournalDayPicker(endpoint.toLocalDate(), LocalDate.now(state.zone), onSelect = {
                editDateTime(it.atTime(endpoint.toLocalTime()))
            }, onDismiss = { picker = null }, title = R.string.time_choose_date)
        }
        return
    }
    if (picker == ManualValuePicker.Clock) {
        val clock = rememberTimePickerState(endpoint.hour, endpoint.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { picker = null },
            modifier = Modifier.widthIn(max = 400.dp).padding(horizontal = 8.dp),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            title = { Text(stringResource(R.string.time_choose_time)) },
            text = {
                Box(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center,
                ) { TimePicker(clock, layoutType = TimePickerLayoutType.Vertical) }
            },
            confirmButton = { TextButton(onClick = {
                editDateTime(endpoint.toLocalDate().atTime(clock.hour, clock.minute))
            }) { Text(stringResource(android.R.string.ok)) } },
            dismissButton = { TextButton(onClick = { picker = null }) { Text(cancel) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides resources,
                LocalConfiguration provides configuration,
                LocalLayoutDirection provides direction,
            ) {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.snapshot?.activities?.firstOrNull { it.id == draft.activityId }?.let { TimeName(it.name) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (choice in ManualTimeChoice.entries) {
                            val label = when (choice) {
                                ManualTimeChoice.FiveMinutes -> R.string.time_five_minutes_ago
                                ManualTimeChoice.TenMinutes -> R.string.time_ten_minutes_ago
                                ManualTimeChoice.Custom -> R.string.time_custom_date_time
                            }
                            FilterChip(
                                selected = choice == draft.choice,
                                onClick = { controller.selectManualTime(key, draft.id, choice) },
                                label = { Text(stringResource(label)) },
                                enabled = state.canEditDraft,
                            )
                        }
                    }
                    if (draft.choice == ManualTimeChoice.Custom) {
                        Text(stringResource(R.string.time_input_help, state.zone.id, stringResource(draft.calendar.label)))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(enabled = state.canEditDraft, onClick = { picker = ManualValuePicker.Date }) {
                                Text(stringResource(R.string.time_choose_date))
                            }
                            TextButton(enabled = state.canEditDraft, onClick = { picker = ManualValuePicker.Clock }) {
                                Text(stringResource(R.string.time_choose_time))
                            }
                        }
                        TimeEndpointInput(
                            draft.custom, state.zone, draft.calendar, draft.field, state.canEditDraft,
                            (state.formError as? TimeFormError.Field)?.reason,
                            onEdit = { controller.editManualTime(key, draft.id, it) },
                            onOffset = { controller.chooseManualOffset(key, draft.id, it) },
                        )
                    }
                    if (instant != null) {
                        Text(stringResource(R.string.time_selected_timestamp, formatter.format(Date.from(instant)),
                            utcOffset(state.zone.rules.getOffset(instant))))
                    }
                    when (state.formError) {
                        TimeFormError.FutureTime -> Text(stringResource(R.string.time_future), color = MaterialTheme.colorScheme.error)
                        TimeFormError.ReverseRange -> Text(stringResource(R.string.time_reverse_range), color = MaterialTheme.colorScheme.error)
                        else -> Unit
                    }
                    TimeTrackingFeedback(state, controller, onAbandon)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = state.canCancelDraft) { Text(cancel) }
        },
        confirmButton = {
            Button(onClick = { controller.saveDraft(key, draft.id) }, enabled = state.canSaveDraft) {
                Text(confirm)
            }
        },
    )
}
