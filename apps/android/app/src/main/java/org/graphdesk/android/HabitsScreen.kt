package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlinx.coroutines.delay
import org.graphdesk.ffi.HabitUnit
import org.graphdesk.ffi.MobileHabitChange
import org.graphdesk.ffi.MobileHabitPage
import org.graphdesk.ffi.MobileReport
import org.graphdesk.ffi.ReportKind

private fun newId() = UUID.randomUUID().toString()

@Composable
private fun habitTime(seconds: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val local = Instant.ofEpochSecond(seconds).atZone(zone)
    val day = LocalWorkspaceCalendar.current.formatDay(local.toLocalDate(), locale, "yMMMd")
    return "$day  " + DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(local) + " " + local.offset
}

private val ReportKind.label: Int get() = when (this) {
    ReportKind.COMPLETION -> R.string.habits_completed
    ReportKind.LAPSE -> R.string.habits_lapse
    ReportKind.CONFIRMATION -> R.string.habits_confirmed
}

@Composable
internal fun HabitsScreen(session: SessionId, model: MobileHabits) {
    var archived by rememberSaveable { mutableStateOf(false) }
    var after by rememberSaveable { mutableStateOf<String?>(null) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    val listState = key(archived, after) { rememberLazyListState() }
    var retry by remember { mutableIntStateOf(0) }
    val revision by model.revision.collectAsStateWithLifecycle()
    val pending by model.write.collectAsStateWithLifecycle()
    val saved by model.saved.collectAsStateWithLifecycle()
    val failed = pending?.takeIf { it.session == session && it.failed }
    val available = pending == null || (pending?.failed == true && failed == null)
    var result by remember(session, archived, after) { mutableStateOf<GraphResult<MobileHabitPage>?>(null) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(session, archived, after, retry, revision, detail, owner) {
        if (detail == null) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                result = model.list(session, archived, after)
                delay(60_000)
            }
        }
    }
    val page = (result as? GraphResult.Ok)?.value
    val send: (MobileHabitChange) -> Unit = { model.submit(session, it) }
    var confirmation by remember { mutableStateOf<MobileHabitChange?>(null) }
    var confirmText by remember { mutableStateOf("") }
    fun confirm(change: MobileHabitChange, message: String) { confirmation = change; confirmText = message }
    Column(Modifier.fillMaxSize().padding(horizontal = WorkspaceDesign.gutter)) {
        if (failed != null) {
            Status(stringResource(R.string.habits_write_error), error = true)
            FlowRow {
                TextButton({ model.submit(session, failed.change) }) { Text(stringResource(R.string.retry_save)) }
                TextButton({ model.dismiss(session); retry++ }) { Text(stringResource(R.string.habits_reload)) }
            }
        } else if (!available) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (saved == session && pending == null) Status(stringResource(R.string.habits_saved))
        val habit = detail
        if (habit != null) {
            BackHandler { detail = null }
            HabitHistory(session, habit, title, model, available, send) { detail = null }
        } else LazyColumn(state = listState, contentPadding = PaddingValues(vertical = WorkspaceDesign.gutter),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                WorkspaceHeading(stringResource(if (archived) R.string.habits_archived else R.string.habits_title))
                if (result is GraphResult.Failed) TextButton({ retry++ }) { Text(stringResource(R.string.habits_read_error)) }
            }
            if (result == null) item("skeleton") {
                WorkspaceSkeleton(rows = 4, rowHeight = 104.dp, spacing = 12.dp)
            }
            if (page != null) {
                item {
                    if (!page.enabled) {
                        WorkspaceHint(stringResource(R.string.habits_intro))
                        Button({ send(MobileHabitChange.Enable(true)); after = null }, enabled = available) {
                            Text(stringResource(R.string.habits_enable))
                        }
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!archived) Button({ creating = true }, enabled = available) {
                                Icon(painterResource(R.drawable.journal_plus), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.habits_new))
                            }
                            OutlinedButton({ archived = !archived; after = null }) {
                                Text(stringResource(if (archived) R.string.habits_active else R.string.habits_archived))
                            }
                        }
                        if (page.rows.isEmpty() && page.next == null) {
                            WorkspaceHint(stringResource(R.string.habits_empty))
                            if (!archived && after == null) WorkspaceHint(stringResource(R.string.habits_intro))
                        }
                    }
                }
                items(page.rows, key = { it.id }) { row ->
                    val archiveLabel = stringResource(if (archived) R.string.habits_restore else R.string.habits_archive)
                    HabitCard {
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            itemVerticalAlignment = Alignment.CenterVertically, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(row.name, Modifier.padding(end = 8.dp).semantics { heading() },
                                style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Content)
                                    .forUserContent(row.name))
                            if (!archived && row.due != null) {
                                HabitBadge(stringResource(if (row.due == true) R.string.habits_due else R.string.habits_scheduled),
                                    highlighted = row.due == true)
                            }
                        }
                        row.schedule?.let { schedule ->
                            val unit = stringResource(when (schedule.unit) {
                                HabitUnit.HOURS -> R.string.habits_unit_hours
                                HabitUnit.DAYS -> R.string.habits_unit_days
                                HabitUnit.WEEKS -> R.string.habits_unit_weeks
                                HabitUnit.MONTHS -> R.string.habits_unit_months
                                HabitUnit.YEARS -> R.string.habits_unit_years
                            })
                            Text(stringResource(if (schedule.afterCompletion) R.string.habits_schedule_after else R.string.habits_schedule_fixed,
                                schedule.every.toInt(), unit, schedule.zone),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!archived) {
                            if (row.due == null) Text(stringResource(R.string.habits_unknown),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            row.next?.let { Text(stringResource(R.string.habits_next, habitTime(it)),
                                style = MaterialTheme.typography.bodyMedium) }
                            val action = if (row.due == null) ReportKind.LAPSE else ReportKind.COMPLETION
                            val label = stringResource(if (row.due == null) R.string.habits_log_lapse else R.string.habits_complete)
                            Button({
                                confirm(MobileHabitChange.Report(newId(), row.id, action, Instant.now().epochSecond, null), row.name + " — " + label)
                            }, enabled = available, colors = if (row.due == true) ButtonDefaults.buttonColors()
                                else ButtonDefaults.filledTonalButtonColors()) { Text(label) }
                            if (row.due == null) IntervalConfirmation(row.name, available) { start, end ->
                                send(MobileHabitChange.Report(newId(), row.id, ReportKind.CONFIRMATION, end, start))
                            }
                        }
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton({ detail = row.id; title = row.name }) { Text(stringResource(R.string.habits_history)) }
                            TextButton({ confirm(MobileHabitChange.Archive(row.id, row.revision, !archived), row.name + " — " + archiveLabel) },
                                enabled = available) { Text(archiveLabel) }
                        }
                    }
                }
                item {
                    page.next?.let { cursor -> TextButton({ after = cursor }) { Text(stringResource(R.string.habits_more)) } }
                    if (after != null) TextButton({ after = null }) { Text(stringResource(R.string.habits_first)) }
                    if (page.enabled) TextButton({ send(MobileHabitChange.Enable(false)); after = null }, enabled = available) {
                        Text(stringResource(R.string.habits_disable))
                    }
                }
            }
        }
    }
    if (creating) CreateHabit(onCancel = { creating = false }, onSave = { change ->
        creating = false; after = null; send(change)
    })
    confirmation?.let { change -> ConfirmHabit(confirmText, { confirmation = null }) { confirmation = null; send(change) } }
}

@Composable
private fun HabitCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = WorkspaceDesign.shape, color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun HabitBadge(text: String, highlighted: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = WorkspaceDesign.shape,
        color = if (highlighted) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (highlighted) colors.onPrimaryContainer else colors.onSurfaceVariant) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun ConfirmHabit(message: String, cancel: () -> Unit, save: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, text = {
        Text(message, Modifier.verticalScroll(rememberScrollState()),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content).forUserContent(message))
    },
        confirmButton = { TextButton(save) { Text(stringResource(R.string.habits_confirm)) } },
        dismissButton = { TextButton(cancel) { Text(stringResource(android.R.string.cancel)) } })
}

@Composable
private fun IntervalConfirmation(name: String, enabled: Boolean, save: (Long, Long) -> Unit) {
    var end by rememberSaveable { mutableStateOf<Long?>(null) }
    var hours by rememberSaveable { mutableStateOf("24") }
    TextButton({ end = Instant.now().epochSecond }, enabled = enabled) { Text(stringResource(R.string.habits_interval)) }
    end?.let { at ->
        val since = hours.toLongOrNull()?.takeIf { it in 1..8760 }?.let { at - it * 3600 }
        AlertDialog(onDismissRequest = { end = null }, title = {
            Text(name, style = MaterialTheme.typography.headlineSmall.forUserContent(name))
        }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.habits_interval_prompt))
                OutlinedTextField(hours, { hours = it }, Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = since == null,
                    label = { Text(stringResource(R.string.habits_hours)) })
                if (since == null) Status(stringResource(R.string.habits_hours_range), error = true)
                since?.let { Text(habitTime(it) + " — " + habitTime(at)) }
            }
        }, confirmButton = { TextButton({ since?.let { save(it, at); end = null } }, enabled = enabled && since != null) {
            Text(stringResource(R.string.habits_confirm))
        } }, dismissButton = { TextButton({ end = null }) { Text(stringResource(android.R.string.cancel)) } })
    }
}

@Composable
private fun CreateHabit(onCancel: () -> Unit, onSave: (MobileHabitChange) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var positive by rememberSaveable { mutableStateOf(true) }
    var days by rememberSaveable { mutableStateOf("1") }
    var after by rememberSaveable { mutableStateOf(false) }
    var zone by rememberSaveable { mutableStateOf(ZoneId.systemDefault().id) }
    val zones = remember { ZoneId.getAvailableZoneIds() }
    val validZone = zone.trim() in zones
    val validDays = (days.toIntOrNull() ?: 0) in 1..365
    val longName = name.trim().toByteArray().size > 512
    AlertDialog(onDismissRequest = onCancel, title = { Text(stringResource(R.string.habits_new)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                isError = longName || (name.isNotEmpty() && name.isBlank()),
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content).forUserContent(name),
                label = { Text(stringResource(R.string.habits_name)) })
            if (longName) Status(stringResource(R.string.habits_shorten_name), error = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(positive, { positive = true }, { Text(stringResource(R.string.habits_positive)) })
                FilterChip(!positive, { positive = false }, { Text(stringResource(R.string.habits_negative)) })
            }
            OutlinedTextField(zone, { zone = it }, Modifier.fillMaxWidth(), singleLine = true, isError = !validZone,
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                label = { Text(stringResource(R.string.habits_zone)) })
            if (!validZone) {
                Status(stringResource(R.string.habits_invalid_zone), error = true)
                val deviceZone = ZoneId.systemDefault().id
                if (deviceZone in zones) TextButton({ zone = deviceZone }) {
                    Text(stringResource(R.string.time_report_device_zone, deviceZone))
                }
            }
            if (positive) {
                OutlinedTextField(days, { days = it }, Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = !validDays,
                    label = { Text(stringResource(R.string.habits_days)) })
                if (!validDays) Status(stringResource(R.string.habits_days_range), error = true)
                if (validZone) Text(stringResource(R.string.habits_anchor, zone.trim()), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth().toggleable(after, role = Role.Checkbox, onValueChange = { after = it })
                    .heightIn(min = WorkspaceDesign.touch), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Checkbox(after, onCheckedChange = null)
                    Text(stringResource(R.string.habits_after))
                }
            } else WorkspaceHint(stringResource(R.string.habits_unknown))
        }
    }, confirmButton = { Button({
        onSave(MobileHabitChange.Create(newId(), name.trim(), zone.trim(), Instant.now().epochSecond,
            if (positive) days.toInt().toUInt() else null, after))
    }, enabled = validZone && name.isNotBlank() && !longName && (!positive || validDays)) {
        Text(stringResource(R.string.habits_save))
    } }, dismissButton = { TextButton(onCancel) { Text(stringResource(android.R.string.cancel)) } })
}

@Composable
private fun HabitHistory(session: SessionId, habit: String, name: String, model: MobileHabits, enabled: Boolean,
                         send: (MobileHabitChange) -> Unit, back: () -> Unit) {
    var cursor by remember(habit) { mutableStateOf<MobileReport?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val revision by model.revision.collectAsStateWithLifecycle()
    var result by remember(habit, cursor) { mutableStateOf<GraphResult<List<MobileReport>>?>(null) }
    var correcting by remember { mutableStateOf<MobileReport?>(null) }
    LaunchedEffect(session, habit, cursor, revision, retry) { result = model.history(session, habit, cursor) }
    val rows = (result as? GraphResult.Ok)?.value
    LazyColumn(contentPadding = PaddingValues(vertical = WorkspaceDesign.gutter),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            TextButton(back) { Text(stringResource(R.string.workspace_back)) }
            WorkspaceHeading(name)
            if (result == null) LinearProgressIndicator()
            if (result is GraphResult.Failed) TextButton({ retry++ }) { Text(stringResource(R.string.habits_read_error)) }
            if (rows?.isEmpty() == true) WorkspaceHint(stringResource(R.string.habits_no_reports))
        }
        items(rows.orEmpty(), key = { it.id }) { report ->
            HabitCard {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(report.kind.label), style = MaterialTheme.typography.titleMedium)
                    if (report.voided) HabitBadge(stringResource(R.string.habits_voided), highlighted = false)
                }
                Text(habitTime(report.at), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                report.since?.let { start -> report.until?.let { end -> Text(habitTime(start) + " — " + habitTime(end)) } }
                TextButton({ correcting = report }, enabled = enabled, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(if (report.voided) R.string.habits_restore else R.string.habits_void))
                }
            }
        }
        item {
            if (rows?.size == 30) TextButton({ cursor = rows.last() }) { Text(stringResource(R.string.habits_more)) }
            if (cursor != null) TextButton({ cursor = null }) { Text(stringResource(R.string.habits_first)) }
        }
    }
    correcting?.let { e ->
        val action = stringResource(if (e.voided) R.string.habits_restore else R.string.habits_void)
        ConfirmHabit(action + " — " + stringResource(e.kind.label) + " — " + habitTime(e.at), { correcting = null }) {
            correcting = null; send(MobileHabitChange.Correct(e.id, e.revision, !e.voided))
        }
    }
}
