package org.graphdesk.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.graphdesk.ffi.TimeActivityReport
import org.graphdesk.ffi.TrackedActivity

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
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    var refresh by remember { mutableLongStateOf(-1) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            now.longValue = System.currentTimeMillis()
            refresh++
            while (true) {
                delay(1_000)
                now.longValue = System.currentTimeMillis()
            }
        }
    }

    val locale = LocalConfiguration.current.locales[0]
    val calendar = LocalWorkspaceCalendar.current
    // Keep following the device zone without rebuilding the list on each clock tick.
    val period by remember(settings) {
        derivedStateOf {
            val zone = settings.zone()
            zone to Instant.ofEpochMilli(now.longValue).atZone(zone).toLocalDate()
        }
    }
    val (zone, today) = period
    val current = remember(today, calendar, zone) { TimeReportMonth.containing(today, calendar, zone) }
    val month = remember(selectedMonth, current) {
        selectedMonth?.let { TimeReportMonth.containing(LocalDate.parse(it), calendar, zone) } ?: current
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

    val report = result
    val rows = remember(report, selectedActivity) {
        (report as? GraphResult.Ok)?.value.orEmpty().filter { selectedActivity == null || it.activityId == selectedActivity }
    }
    val days = remember(month, rows) { List(month.days) { day -> rows.sumOf { it.completedDayMs[day] } } }
    val completed = days.sum()
    val totals = remember(rows) {
        rows.map { it to it.completedDayMs.sum() }
            .filter { (_, duration) -> duration > 0 }
            .sortedWith(compareByDescending<Pair<TimeActivityReport, Long>> { it.second }.thenBy { it.first.name })
    }
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LazyColumn(
        modifier = Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(WorkspaceDesign.gutter),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("toolbar") {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.time_back_to_overview)) }
                TextButton(onClick = { showSettings = true }) { Text(stringResource(R.string.time_report_settings)) }
            }
            TimeHeading(stringResource(R.string.time_report), large = true)
            WorkspaceHint(stringResource(R.string.time_local_zone, zone.id))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                TimeHeading(monthLabel)
                if (month != current) {
                    TextButton(onClick = { selectedMonth = null }) { Text(stringResource(R.string.time_report_this_month)) }
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { selectedMonth = month.move(-1).first.toString() }) {
                    Text(stringResource(R.string.time_report_previous_month))
                }
                TextButton(enabled = month.first < current.first, onClick = {
                    selectedMonth = month.move(1).first.takeUnless { it == current.first }?.toString()
                }) { Text(stringResource(R.string.time_report_next_month)) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = selectedActivity != null,
                    onClick = { showFilter = true },
                    leadingIcon = { Icon(painterResource(R.drawable.journal_filter), null, Modifier.size(18.dp)) },
                    label = {
                        TimeName(activityNames.firstOrNull { it.id == selectedActivity }?.name
                            ?: stringResource(R.string.time_report_all_activities))
                    },
                )
                if (selectedActivity != null) TextButton(onClick = { selectedActivity = null }) {
                    Text(stringResource(R.string.time_report_clear_filter))
                }
            }
        }

        when (report) {
            null -> item { Status(stringResource(R.string.time_report_loading)) }
            is GraphResult.Failed -> item {
                Status(stringResource(R.string.time_report_error), error = true)
                TextButton(onClick = { refresh++ }) { Text(stringResource(R.string.time_refresh)) }
            }
            is GraphResult.Ok -> {
                item("summary") { ReportSummary(completed, boundaries, now, rows, month == current, locale) }
                if (completed == 0L) {
                    item { WorkspaceHint(stringResource(R.string.time_report_empty)) }
                } else {
                    item("daily") {
                        TimeHeading(stringResource(R.string.time_report_daily))
                        DailyReportChart(days, locale)
                    }
                    item("activities") { TimeHeading(stringResource(R.string.time_activities)) }
                    items(totals, key = { "activity:${it.first.activityId}" }) { (activity, duration) ->
                        ReportActivity(activity.name, duration, completed, locale, selectedActivity == null) {
                            selectedActivity = activity.activityId
                            scope.launch { scroll.scrollToItem(0) }
                        }
                    }
                }
            }
        }
    }
    if (showSettings) {
        TimeReportSettingsDialog(settings, onDismiss = { showSettings = false }) {
            val zoneChanged = it.fixedZone != settings.fixedZone
            if (zoneChanged) selectedMonth = null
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
private fun ReportSummary(
    completed: Long,
    boundaries: List<Long>,
    now: State<Long>,
    rows: List<TimeActivityReport>,
    showRunning: Boolean,
    locale: Locale,
) {
    val starts = remember(rows) { rows.mapNotNull { it.runningStartMs } }
    val running = if (showRunning) starts.sumOf { runningReportDuration(it, boundaries, now.value) } else 0L

    Card(Modifier.fillMaxWidth(), shape = WorkspaceDesign.shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(WorkspaceDesign.gutter), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.time_report_total), style = MaterialTheme.typography.labelLarge)
            Text(remember(completed, locale) { reportDuration(completed, locale) }, style = MaterialTheme.typography.headlineMedium)
            if (running > 0) Text(stringResource(R.string.time_report_running, reportDuration(running, locale)))
        }
    }
}

@Composable
private fun ReportActivity(name: String, duration: Long, total: Long, locale: Locale, canFilter: Boolean, filter: () -> Unit) {
    val action = if (canFilter) Modifier.clip(WorkspaceDesign.shape).clickable(
        role = Role.Button, onClickLabel = stringResource(R.string.time_report_filter_activity), onClick = filter,
    ) else Modifier
    Column(Modifier.fillMaxWidth().then(action).heightIn(min = WorkspaceDesign.touch).padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (canFilter) Icon(painterResource(R.drawable.journal_filter), null, Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary)
                TimeName(name)
            }
            Text(reportDuration(duration, locale), style = MaterialTheme.typography.labelLarge)
        }
        if (canFilter) {
            LinearProgressIndicator(progress = { duration.toFloat() / total }, modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh)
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
    Text(stringResource(R.string.time_report_peak, numbers.format(days.indexOf(peak) + 1), reportDuration(peak, locale)),
        Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Canvas(Modifier.fillMaxWidth().height(104.dp)) {
        val slot = size.width / days.size
        val width = slot * .68f
        drawLine(baseline, Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
        days.forEachIndexed { day, time ->
            if (time == 0L) return@forEachIndexed
            val index = if (rtl) days.lastIndex - day else day
            val height = (size.height * time.toDouble() / peak).toFloat().coerceAtLeast(1.dp.toPx())
            drawRect(ink, Offset(index * slot + (slot - width) / 2, size.height - height), Size(width, height))
        }
        drawLine(baseline, Offset(0f, size.height), Offset(size.width, size.height))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (day in listOf(1, (days.size + 1) / 2, days.size)) {
            Text(numbers.format(day), style = MaterialTheme.typography.bodySmall)
        }
    }
    TextButton(onClick = { showDetails = !showDetails }) {
        Text(stringResource(if (showDetails) R.string.time_report_hide_days else R.string.time_report_show_days))
    }
    if (showDetails) {
        days.forEachIndexed { index, duration ->
            if (duration > 0) {
                Text(stringResource(R.string.time_report_day_value, numbers.format(index + 1),
                    reportDuration(duration, locale)), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun TimeReportSettingsDialog(
    settings: TimeReportSettings,
    onDismiss: () -> Unit,
    onSave: (TimeReportSettings) -> Unit,
) {
    var zone by rememberSaveable { mutableStateOf(settings.fixedZone) }
    var query by rememberSaveable { mutableStateOf("") }
    val zones = remember { ZoneId.getAvailableZoneIds().sorted() }
    val matches = remember(query, zones) { zones.filter { it.contains(query.trim(), ignoreCase = true) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.time_report_settings)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp).selectableGroup()) {
                item {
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
            TextButton(onClick = { onSave(TimeReportSettings(zone)) }) { Text(stringResource(R.string.save)) }
        },
    )
}

@Composable
private fun ReportOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = WorkspaceDesign.touch).selectable(selected, role = Role.RadioButton, onClick = onSelect),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        TimeName(label)
    }
}

private fun reportDuration(millis: Long, locale: Locale): String =
    formatElapsed(Duration.ofMillis(millis), locale, keepHours = true)
