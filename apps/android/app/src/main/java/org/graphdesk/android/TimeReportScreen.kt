package org.graphdesk.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.graphdesk.ffi.TimeActivityReport
import org.graphdesk.ffi.TrackedActivity
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@Composable
internal fun TimeReportScreen(
    state: TimeTrackingState,
    controller: TimeTrackingController,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val preferences = remember(context) { TimeReportPreferences(context.applicationContext) }
    var settings by remember(preferences) { mutableStateOf(preferences.read()) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var selectedActivity by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMonth by rememberSaveable { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var refresh by remember { mutableLongStateOf(-1) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            now = System.currentTimeMillis()
            refresh++
            while (true) {
                delay(1_000)
                now = System.currentTimeMillis()
            }
        }
    }

    val locale = LocalConfiguration.current.locales[0]
    val zone = settings.zone()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val current = remember(today, settings.calendar, zone) { TimeReportMonth.containing(today, settings.calendar, zone) }
    val month = remember(selectedMonth, current) {
        selectedMonth?.let { TimeReportMonth.containing(LocalDate.parse(it), settings.calendar, zone) } ?: current
    }
    val monthLabel = remember(month, locale) { month.label(locale) }
    val boundaries = remember(month) { month.boundaries() }
    var result by remember(state.key, boundaries, refresh) {
        mutableStateOf<GraphResult<List<TimeActivityReport>>?>(null)
    }
    LaunchedEffect(state.key, boundaries, refresh) {
        if (refresh >= 0) result = controller.readReport(state.key, boundaries)
    }

    val activityNames = remember(state.snapshot?.activities, result) {
        val known = state.snapshot?.activities.orEmpty()
        val reported = (result as? GraphResult.Ok)?.value.orEmpty().map { TrackedActivity(it.activityId, it.name) }
        (known + reported).distinctBy { it.id }.sortedBy { it.name }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.time_back_to_overview)) }
            TextButton(onClick = { showSettings = true }) { Text(stringResource(R.string.time_report_settings)) }
        }
        TimeHeading(stringResource(R.string.time_report), large = true)
        Text(stringResource(R.string.time_local_zone, zone.id), style = MaterialTheme.typography.bodySmall)
        Text(monthLabel, style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { selectedMonth = month.move(-1).first.toString() }) {
                Text(stringResource(R.string.time_report_previous_month))
            }
            TextButton(enabled = month.first < current.first, onClick = {
                selectedMonth = month.move(1).first.takeUnless { it == current.first }?.toString()
            }) {
                Text(stringResource(R.string.time_report_next_month))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selectedActivity != null,
                onClick = { showFilter = true },
                label = {
                    TimeName(activityNames.firstOrNull { it.id == selectedActivity }?.name
                        ?: stringResource(R.string.time_report_all_activities))
                },
                modifier = Modifier.weight(1f, fill = false),
            )
            if (month != current) {
                TextButton(onClick = { selectedMonth = null }) { Text(stringResource(R.string.time_report_this_month)) }
            }
        }

        when (val report = result) {
            null -> Text(stringResource(R.string.time_report_loading))
            is GraphResult.Failed -> {
                Text(stringResource(R.string.time_report_error))
                TextButton(onClick = { refresh++ }) { Text(stringResource(R.string.time_refresh)) }
            }
            is GraphResult.Ok -> {
                val rows = remember(report.value, selectedActivity) {
                    report.value.filter { selectedActivity == null || it.activityId == selectedActivity }
                }
                TimeReportContent(month, boundaries, now, rows, showRunning = month == current, locale = locale)
            }
        }
    }
    if (showSettings) {
        TimeReportSettingsDialog(settings, onDismiss = { showSettings = false }) {
            val zoneChanged = it.fixedZone != settings.fixedZone
            if (it.calendar != settings.calendar || zoneChanged) selectedMonth = null
            settings = it
            preferences.save(it)
            showSettings = false
        }
    }
    if (showFilter) {
        AlertDialog(
            onDismissRequest = { showFilter = false },
            title = { Text(stringResource(R.string.time_activities)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp).selectableGroup()) {
                    item {
                        ReportOption(stringResource(R.string.time_report_all_activities), selectedActivity == null) {
                            selectedActivity = null
                            showFilter = false
                        }
                    }
                    items(activityNames, key = { it.id }) { activity ->
                        ReportOption(activity.name, selectedActivity == activity.id) {
                            selectedActivity = activity.id
                            showFilter = false
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFilter = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun TimeReportContent(
    month: TimeReportMonth,
    boundaries: List<Long>,
    now: Long,
    rows: List<TimeActivityReport>,
    showRunning: Boolean,
    locale: Locale,
) {
    val days = remember(month, rows) { List(month.days) { day -> rows.sumOf { it.completedDayMs[day] } } }
    val totals = remember(rows) {
        rows.map { it.name to it.completedDayMs.sum() }
            .filter { (_, duration) -> duration > 0 }
            .sortedWith(compareByDescending<Pair<String, Long>> { it.second }.thenBy { it.first })
    }
    val running = if (showRunning) rows.sumOf { runningReportDuration(it.runningStartMs, boundaries, now) } else 0L

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.time_report_total))
            Text(reportDuration(days.sum(), locale), style = MaterialTheme.typography.headlineMedium)
            if (running > 0) Text(stringResource(R.string.time_report_running, reportDuration(running, locale)))
        }
    }
    if (days.none { it > 0 }) {
        Text(stringResource(R.string.time_report_empty))
        return
    }

    TimeHeading(stringResource(R.string.time_report_daily))
    DailyReportChart(days, locale)
    TimeHeading(stringResource(R.string.time_activities))
    for ((name, completed) in totals) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) { TimeName(name) }
            Text(reportDuration(completed, locale))
        }
    }
}

@Composable
private fun DailyReportChart(days: List<Long>, locale: Locale) {
    val peak = days.max()
    val ink = MaterialTheme.colorScheme.primary
    val baseline = MaterialTheme.colorScheme.outlineVariant
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    Text(reportDuration(peak, locale), style = MaterialTheme.typography.bodySmall)
    Canvas(Modifier.fillMaxWidth().height(104.dp)) {
        val slot = size.width / days.size
        val width = slot * .68f
        days.forEachIndexed { day, time ->
            if (time == 0L) return@forEachIndexed
            val index = if (rtl) days.lastIndex - day else day
            val height = (size.height * time.toDouble() / peak).toFloat().coerceAtLeast(1.dp.toPx())
            drawRect(ink, Offset(index * slot + (slot - width) / 2, size.height - height), Size(width, height))
        }
        drawLine(baseline, Offset(0f, size.height), Offset(size.width, size.height))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (day in listOf(1, 10, 20, days.size)) {
            Text(numbers.format(day), style = MaterialTheme.typography.bodySmall)
        }
    }
    TextButton(onClick = { showDetails = !showDetails }) {
        Text(stringResource(if (showDetails) R.string.time_report_hide_days else R.string.time_report_show_days))
    }
    if (showDetails) {
        days.forEachIndexed { index, duration ->
            if (duration > 0) Text(stringResource(
                R.string.time_report_day_value, numbers.format(index + 1), reportDuration(duration, locale),
            ))
        }
    }
}

@Composable
private fun TimeReportSettingsDialog(
    settings: TimeReportSettings,
    onDismiss: () -> Unit,
    onSave: (TimeReportSettings) -> Unit,
) {
    var calendar by rememberSaveable { mutableStateOf(settings.calendar) }
    var zone by rememberSaveable { mutableStateOf(settings.fixedZone) }
    var query by rememberSaveable { mutableStateOf("") }
    val zones = remember { ZoneId.getAvailableZoneIds().sorted() }
    val matches = remember(query, zones) { zones.filter { it.contains(query.trim(), ignoreCase = true) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.time_report_settings)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item {
                    TimeHeading(stringResource(R.string.time_report_calendar))
                    ReportOption(stringResource(R.string.time_report_gregorian), calendar == ReportCalendar.Gregorian) {
                        calendar = ReportCalendar.Gregorian
                    }
                    ReportOption(stringResource(R.string.time_report_persian), calendar == ReportCalendar.Persian) {
                        calendar = ReportCalendar.Persian
                    }
                    TimeHeading(stringResource(R.string.time_report_zone))
                    ReportOption(stringResource(R.string.time_report_device_zone, ZoneId.systemDefault().id), zone == null) {
                        zone = null
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.time_report_search_zones)) },
                    )
                    if (matches.isEmpty()) Text(stringResource(R.string.time_report_no_zones))
                }
                val pinned = listOfNotNull(zone, "Asia/Tehran", "UTC").distinct().filter { it in matches }
                items(pinned + matches.filterNot { it in pinned }, key = { it }) { id ->
                    ReportOption(id, zone == id) { zone = id }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            TextButton(onClick = { onSave(TimeReportSettings(calendar, zone)) }) { Text(stringResource(R.string.save)) }
        },
    )
}

@Composable
private fun ReportOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onSelect),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        TimeName(label)
    }
}

private fun reportDuration(millis: Long, locale: Locale): String =
    formatElapsed(Duration.ofMillis(millis), locale, keepHours = true)
