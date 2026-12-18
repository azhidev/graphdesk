package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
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
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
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
        } else LazyColumn(contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                WorkspaceHeading(stringResource(if (archived) R.string.habits_archived else R.string.habits_title))
                if (result is GraphResult.Failed) TextButton({ retry++ }) { Text(stringResource(R.string.habits_read_error)) }
                if (result == null) LinearProgressIndicator()
            }
            if (page != null) {
                item {
                    if (!page.enabled) {
                        Button({ send(MobileHabitChange.Enable(true)); after = null }, enabled = available) {
                            Text(stringResource(R.string.habits_enable))
                        }
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!archived) Button({ creating = true }, enabled = available) {
                                Text(stringResource(R.string.habits_new))
                            }
                            OutlinedButton({ archived = !archived; after = null }) {
                                Text(stringResource(if (archived) R.string.habits_active else R.string.habits_archived))
                            }
                        }
                        if (page.rows.isEmpty() && page.next == null) WorkspaceHint(stringResource(R.string.habits_empty))
                    }
                }
                items(page.rows, key = { it.id }) { row ->
                    val archiveLabel = stringResource(if (archived) R.string.habits_restore else R.string.habits_archive)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.name, style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Content)
                            .forUserContent(row.name))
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
                            Text(stringResource(when (row.due) {
                                true -> R.string.habits_due
                                false -> R.string.habits_scheduled
                                null -> R.string.habits_unknown
                            }), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            row.next?.let { Text(stringResource(R.string.habits_next, habitTime(it)),
                                style = MaterialTheme.typography.bodyMedium) }
                            val action = if (row.due == null) ReportKind.LAPSE else ReportKind.COMPLETION
                            val label = stringResource(if (row.due == null) R.string.habits_log_lapse else R.string.habits_complete)
                            FilledTonalButton({
                                confirm(MobileHabitChange.Report(newId(), row.id, action, Instant.now().epochSecond, null), row.name + " — " + label)
                            }, enabled = available) { Text(label) }
                            if (row.due == null) IntervalConfirmation(row.name, available) { start, end ->
                                send(MobileHabitChange.Report(newId(), row.id, ReportKind.CONFIRMATION, end, start))
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({ detail = row.id; title = row.name }) { Text(stringResource(R.string.habits_history)) }
                            TextButton({ confirm(MobileHabitChange.Archive(row.id, row.revision, !archived), row.name + " — " + archiveLabel) },
                                enabled = available) { Text(archiveLabel) }
                        }
                        HorizontalDivider()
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
private fun ConfirmHabit(message: String, cancel: () -> Unit, save: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, text = {
        Text(message, style = MaterialTheme.typography.bodyMedium.forUserContent(message))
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
                OutlinedTextField(hours, { hours = it }, singleLine = true, label = { Text(stringResource(R.string.habits_hours)) })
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
    AlertDialog(onDismissRequest = onCancel, title = { Text(stringResource(R.string.habits_new)) }, text = {
        LazyColumn {
            item {
                OutlinedTextField(name, { name = it }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.forUserContent(name),
                    label = { Text(stringResource(R.string.habits_name)) })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(positive, { positive = true }, { Text(stringResource(R.string.habits_positive)) })
                    FilterChip(!positive, { positive = false }, { Text(stringResource(R.string.habits_negative)) })
                }
                OutlinedTextField(zone, { zone = it }, singleLine = true, label = { Text(stringResource(R.string.habits_zone)) })
                if (positive) {
                    OutlinedTextField(days, { days = it }, singleLine = true, label = { Text(stringResource(R.string.habits_days)) })
                    Text(stringResource(R.string.habits_anchor, zone))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(after, { after = it }); Text(stringResource(R.string.habits_after))
                    }
                }
            }
        }
    }, confirmButton = { TextButton({
        onSave(MobileHabitChange.Create(newId(), name.trim(), zone.trim(), Instant.now().epochSecond,
            if (positive) days.toInt().toUInt() else null, after))
    }, enabled = zone.trim() in ZoneId.getAvailableZoneIds() && name.isNotBlank() && name.trim().toByteArray().size <= 512 && (!positive || (days.toIntOrNull() ?: 0) in 1..365)) {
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
    LazyColumn {
        item {
            TextButton(back) { Text(stringResource(R.string.workspace_back)) }
            WorkspaceHeading(name)
            if (result == null) LinearProgressIndicator()
            if (result is GraphResult.Failed) TextButton({ retry++ }) { Text(stringResource(R.string.habits_read_error)) }
            if (rows?.isEmpty() == true) WorkspaceHint(stringResource(R.string.habits_no_reports))
        }
        items(rows.orEmpty(), key = { it.id }) { report ->
            Text(stringResource(report.kind.label), style = MaterialTheme.typography.titleMedium)
            Text(habitTime(report.at), style = MaterialTheme.typography.bodyMedium)
            report.since?.let { start -> report.until?.let { end -> Text(habitTime(start) + " — " + habitTime(end)) } }
            if (report.voided) Text(stringResource(R.string.habits_voided))
            TextButton({ correcting = report }, enabled = enabled) {
                Text(stringResource(if (report.voided) R.string.habits_restore else R.string.habits_void))
            }
            HorizontalDivider()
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
