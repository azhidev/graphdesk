package org.graphdesk.android

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale

private enum class EndpointPicker { Date, Clock }

@Composable
internal fun TimeEndpointInput(
    endpoint: TimeEndpoint,
    zone: ZoneId,
    calendar: WorkspaceCalendar,
    field: TimeField,
    fallback: LocalDateTime,
    enabled: Boolean,
    error: TimeInputError?,
    reversed: Boolean = false,
    pastOnly: Boolean = false,
    onEdit: (TextFieldValue) -> Unit,
    onOffset: (ZoneOffset) -> Unit,
) {
    val label = stringResource(if (field == TimeField.Start) R.string.time_start_date_time else R.string.time_end_date_time)
    val chooseDate = stringResource(R.string.time_choose_date_for, label)
    val chooseClock = stringResource(R.string.time_choose_clock_for, label)
    val locale = LocalConfiguration.current.locales[0]
    val parts = remember(endpoint.value.text, calendar) { endpoint.parts(calendar) }
    val offsets = remember(endpoint.value.text, zone, calendar) { endpoint.offsets(zone, calendar) }
    val focus = LocalFocusManager.current
    var picker by rememberSaveable { mutableStateOf<EndpointPicker?>(null) }
    var exactEntry by rememberSaveable { mutableStateOf(false) }

    fun openPicker(next: EndpointPicker) {
        focus.clearFocus()
        picker = next
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EndpointButton(
                R.string.time_choose_date,
                parts.date?.let { calendar.formatDay(it, locale, "yMMMd") },
                chooseDate, enabled,
            ) { openPicker(EndpointPicker.Date) }
            EndpointButton(
                R.string.time_choose_time,
                parts.time?.clockLabel(locale),
                chooseClock, enabled,
            ) { openPicker(EndpointPicker.Clock) }
        }
        TextButton(onClick = { exactEntry = !exactEntry }, enabled = enabled) {
            Text(stringResource(if (exactEntry) R.string.time_hide_exact_entry else R.string.time_exact_entry))
        }
        if (exactEntry) {
            OutlinedTextField(
                value = endpoint.value,
                onValueChange = onEdit,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(label) },
                supportingText = {
                    Text(stringResource(R.string.time_input_help, zone.id, stringResource(calendar.label)))
                },
                isError = error != null || reversed,
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
            )
        }
        if (offsets.size > 1) {
            Text(stringResource(R.string.time_choose_offset, label), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (offset in offsets) {
                    FilterChip(
                        selected = endpoint.offset == offset,
                        onClick = { onOffset(offset) },
                        label = { Text(utcOffset(offset)) },
                        enabled = enabled,
                    )
                }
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

    if (!enabled) return
    when (picker) {
        EndpointPicker.Date -> {
            val today = LocalDate.now(zone)
            CompositionLocalProvider(LocalWorkspaceCalendar provides calendar) {
                JournalDayPicker(
                    selected = parts.date ?: fallback.toLocalDate(),
                    today = today,
                    onSelect = { date ->
                        if (date != parts.date) onEdit(endpoint.pickDate(date, calendar))
                        picker = null
                    },
                    onDismiss = { picker = null },
                    title = R.string.time_choose_date,
                    latestDate = today.takeIf { pastOnly },
                )
            }
        }
        EndpointPicker.Clock -> ClockTimePicker(
            initial = parts.time ?: fallback.toLocalTime().truncatedTo(ChronoUnit.MINUTES),
            onApply = { time ->
                if (time != parts.time) onEdit(endpoint.pickTime(time, fallback.toLocalDate(), calendar))
                picker = null
            },
            onDismiss = { picker = null },
        )
        null -> Unit
    }
}

@Composable
private fun EndpointButton(
    @StringRes label: Int, value: String?, action: String, enabled: Boolean, onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { onClick(label = action, action = null) },
    ) {
        Column {
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
            if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClockTimePicker(initial: LocalTime, onApply: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val clock = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    val locale = LocalConfiguration.current.locales[0]
    var typed by rememberSaveable { mutableStateOf(false) }
    var hourText by rememberSaveable { mutableStateOf(String.format(locale, "%02d", initial.hour)) }
    var minuteText by rememberSaveable { mutableStateOf(String.format(locale, "%02d", initial.minute)) }
    val typedHour = parseClockPart(hourText, 23)
    val typedMinute = parseClockPart(minuteText, 59)
    val hour = if (typed) typedHour else clock.hour
    val minute = if (typed) typedMinute else clock.minute
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 400.dp).padding(horizontal = 8.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(R.string.time_choose_time)) },
        text = {
            val focus = LocalFocusManager.current
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = {
                    if (typed) {
                        focus.clearFocus()
                        if (typedHour != null && typedMinute != null) {
                            clock.hour = typedHour
                            clock.minute = typedMinute
                        }
                    } else {
                        hourText = String.format(locale, "%02d", clock.hour)
                        minuteText = String.format(locale, "%02d", clock.minute)
                    }
                    typed = !typed
                }) {
                    Text(stringResource(if (typed) R.string.time_use_clock else R.string.time_type_clock))
                }
                if (typed) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ClockNumber(R.string.time_hour, hourText, typedHour == null, { hourText = it }, Modifier.weight(1f))
                        ClockNumber(R.string.time_minute, minuteText, typedMinute == null, { minuteText = it }, Modifier.weight(1f))
                    }
                    if (typedHour == null || typedMinute == null) {
                        Status(stringResource(R.string.time_clock_range), error = true)
                    }
                } else {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TimePicker(clock, layoutType = TimePickerLayoutType.Vertical)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (hour != null && minute != null) onApply(initial.withClockMinute(hour, minute)) },
                enabled = hour != null && minute != null,
            ) { Text(stringResource(R.string.time_apply_selection)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ClockNumber(
    @StringRes label: Int, value: String, invalid: Boolean, onChange: (String) -> Unit, modifier: Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = invalid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, autoCorrectEnabled = false),
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
    )
}
