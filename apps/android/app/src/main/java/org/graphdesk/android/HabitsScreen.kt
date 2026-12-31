package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import org.graphdesk.ffi.HabitUnit
import org.graphdesk.ffi.MobileHabitChange
import org.graphdesk.ffi.MobileHabitPage
import org.graphdesk.ffi.MobileReport
import org.graphdesk.ffi.ReportKind

private fun newId() = UUID.randomUUID().toString()

private fun String.habitPart() = "\u2068$this\u2069"

@Composable
private fun habitTime(seconds: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val calendar = LocalWorkspaceCalendar.current
    return remember(seconds, locale, calendar, zone) {
        val local = Instant.ofEpochSecond(seconds).atZone(zone)
        val day = calendar.formatDay(local.toLocalDate(), locale, "yMMMd")
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(local)
        "${day.habitPart()}  ${time.habitPart()} ${local.offset.id.habitPart()}"
    }
}

private val ReportKind.label: Int get() = when (this) {
    ReportKind.COMPLETION -> R.string.habits_completed
    ReportKind.LAPSE -> R.string.habits_lapse
    ReportKind.CONFIRMATION -> R.string.habits_confirmed
}

@Composable
internal fun HabitsScreen(session: SessionId, model: MobileHabits) {
    key(session.value) { HabitWorkspace(session, model) }
}

@Composable
private fun HabitWorkspace(session: SessionId, model: MobileHabits) {
    var archived by rememberSaveable { mutableStateOf(false) }
    var after by rememberSaveable { mutableStateOf<String?>(null) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    val listState = key(archived, after) { rememberLazyListState() }
    var retry by remember { mutableIntStateOf(0) }
    val revision = model.revision.collectAsStateWithLifecycle().value
    val pending = model.write.collectAsStateWithLifecycle().value
    val saved by model.saved.collectAsStateWithLifecycle()
    val failed = pending?.takeIf { it.session == session && it.failed }
    val available = pending == null || (pending.failed && failed == null)
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val archiveView = archived
    val cursor = after
    val habit = detail
    val request = retry
    var result by remember(model, archiveView, cursor, revision, request) {
        mutableStateOf<GraphResult<MobileHabitPage>?>(null)
    }
    // The detail summary uses the same page and cursor as the originating row.
    LaunchedEffect(model, session, archiveView, cursor, request, revision, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val loaded = model.list(session, archiveView, cursor)
                ensureActive()
                if (model.revision.value != revision) return@repeatOnLifecycle
                result = loaded
                delay(60_000)
            }
        }
    }
    val page = (result as? GraphResult.Ok)?.value
    fun current() = scope.isActive && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
        model.revision.value == revision && model.write.value == pending &&
        archived == archiveView && after == cursor && detail == habit && retry == request

    // A click can arrive after submit or refresh but before Compose has replaced the row.
    fun send(change: MobileHabitChange) {
        if (!available || !current() || page == null || (result as? GraphResult.Ok)?.value !== page) return
        if (!page.enabled && change !is MobileHabitChange.Enable) return
        model.submit(session, change)
        if (change is MobileHabitChange.Enable || change is MobileHabitChange.Create) after = null
        if (change is MobileHabitChange.Archive) detail = null
    }

    Column(Modifier.fillMaxSize().padding(horizontal = WorkspaceDesign.gutter)) {
        if (failed != null) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().heightIn(max = maxHeight / 2).verticalScroll(rememberScrollState())) {
                    Status(stringResource(R.string.habits_write_error), error = true)
                    FlowRow {
                        TextButton({
                            if (current()) model.submit(session, failed.change)
                        }, Modifier.testTag("habits-retry")) { Text(stringResource(R.string.retry_save)) }
                        TextButton({
                            if (current()) {
                                model.dismiss(session)
                                retry++
                            }
                        }, Modifier.testTag("habits-reload")) { Text(stringResource(R.string.habits_reload)) }
                    }
                }
            }
        } else if (!available) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (saved == session && pending == null) Status(stringResource(R.string.habits_saved))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (habit != null) {
                BackHandler { detail = null }
                val index = page?.rows?.indexOfFirst { it.id == habit } ?: -1
                val editable = available && page?.enabled == true && index >= 0
                HabitHistory(session, habit, model, revision, request, editable, ::send, { detail = null }) {
                    if (page != null && index >= 0) {
                        HabitOverview(page, index, archiveView, editable, ::send)
                    } else {
                        WorkspaceHeading(title)
                        when (result) {
                            null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            is GraphResult.Failed -> HabitReadError { retry++ }
                            else -> WorkspaceHint(stringResource(R.string.habits_olive_unavailable))
                        }
                    }
                }
            } else if (page == null) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 20.dp)) {
                    WorkspaceHeading(stringResource(R.string.habits_title))
                    Spacer(Modifier.height(16.dp))
                    if (result == null) WorkspaceSkeleton(rows = 4, rowHeight = 104.dp, spacing = 12.dp)
                    else {
                        HabitReadError { retry++ }
                        if (cursor != null) HabitPager(false, true, {}, { after = null })
                    }
                }
            } else LazyColumn(
                state = listState, modifier = Modifier.fillMaxSize().testTag("habits-list"),
                contentPadding = PaddingValues(top = 12.dp, bottom = WorkspaceDesign.gutter),
            ) {
                item {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        WorkspaceHeading(stringResource(R.string.habits_title))
                        if (page.enabled && !archiveView) Button(
                            { creating = true }, Modifier.testTag("habits-new").heightIn(min = WorkspaceDesign.touch),
                            enabled = available, shape = WorkspaceDesign.shape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(painterResource(R.drawable.journal_plus), null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.habits_new))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (page.enabled) {
                        HabitViews(archiveView) {
                            archived = it
                            after = null
                        }
                        if (page.rows.isEmpty() && page.next == null) {
                            HabitEmpty(when {
                                cursor != null -> R.string.habits_olive_end
                                archiveView -> R.string.habits_olive_archive_empty
                                else -> R.string.habits_empty
                            })
                            if (!archiveView && cursor == null) WorkspaceHint(stringResource(R.string.habits_intro))
                        }
                    } else {
                        HabitEmpty(R.string.habits_olive_disabled)
                        WorkspaceHint(stringResource(R.string.habits_intro))
                        Button({ send(MobileHabitChange.Enable(true)) },
                            Modifier.testTag("habits-enable").heightIn(min = WorkspaceDesign.touch),
                            enabled = available, shape = WorkspaceDesign.shape) {
                            Text(stringResource(R.string.habits_enable))
                        }
                    }
                }
                if (page.enabled) {
                    itemsIndexed(page.rows, key = { _, row -> row.id }) { index, row ->
                        HabitOverview(page, index, archiveView, available, ::send) {
                            title = row.name
                            detail = row.id
                        }
                        HorizontalDivider(color = LocalJournalColors.current.divider)
                    }
                    item {
                        HabitPager(page.next != null, cursor != null, { after = page.next }, { after = null })
                        Spacer(Modifier.height(16.dp))
                        TextButton({ send(MobileHabitChange.Enable(false)) },
                            Modifier.testTag("habits-disable").heightIn(min = WorkspaceDesign.touch),
                            enabled = available, colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
                            Text(stringResource(R.string.habits_disable))
                        }
                    }
                }
            }
        }
    }
    if (creating) CreateHabit(
        enabled = available && page?.enabled == true && !archiveView && habit == null,
        readFailed = result is GraphResult.Failed,
        retry = { retry++ },
        onCancel = { creating = false }, onSave = {
            send(it)
            creating = false
        })
}

@Composable
private fun HabitViews(archived: Boolean, select: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(9.dp)
    Row(Modifier.fillMaxWidth().selectableGroup().background(colors.surfaceVariant, WorkspaceDesign.shape)
        .padding(3.dp).height(IntrinsicSize.Min)) {
        for (archive in listOf(false, true)) {
            val active = archive == archived
            val highlight = if (active) Modifier.background(colors.primaryContainer)
                .border(1.dp, colors.primary, shape) else Modifier
            Box(Modifier.weight(1f).fillMaxHeight().clip(shape).then(highlight)
                .testTag(if (archive) "habits-archived" else "habits-active")
                .selectable(active, role = Role.RadioButton) { if (!active) select(archive) }
                .heightIn(min = WorkspaceDesign.touch).padding(horizontal = 6.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center) {
                Text(stringResource(if (archive) R.string.habits_archived else R.string.habits_active),
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    color = if (active) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun HabitEmpty(message: Int) {
    Column(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(painterResource(R.drawable.workspace_habits), null, Modifier.size(32.dp),
            tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(message), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun HabitReadError(retry: () -> Unit) {
    TextButton(retry, Modifier.testTag("habits-read-retry").heightIn(min = WorkspaceDesign.touch)) {
        Text(stringResource(R.string.habits_read_error), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun HabitPager(more: Boolean, previous: Boolean, next: () -> Unit, first: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (more) TextButton(next, Modifier.testTag("habits-more").heightIn(min = WorkspaceDesign.touch)) {
            Text(stringResource(R.string.habits_more))
        }
        if (previous) TextButton(first, Modifier.testTag("habits-first").heightIn(min = WorkspaceDesign.touch)) {
            Text(stringResource(R.string.habits_first))
        }
    }
}

@Composable
private fun HabitOverview(
    page: MobileHabitPage,
    index: Int,
    archived: Boolean,
    enabled: Boolean,
    send: (MobileHabitChange) -> Unit,
    open: (() -> Unit)? = null,
) {
    val row = page.rows[index]
    val id = row.id
    val colors = MaterialTheme.colorScheme
    val history = stringResource(R.string.habits_history)
    val archive = stringResource(if (archived) R.string.habits_restore else R.string.habits_archive)
    val lapse = row.due == null
    val action = stringResource(if (lapse) R.string.habits_log_lapse else R.string.habits_complete)
    var confirmation by remember(id, row.revision, row.name, archived, lapse) { mutableStateOf<MobileHabitChange?>(null) }
    val container = if (open == null) {
        Modifier.testTag("habit-summary:$id").background(colors.primaryContainer, WorkspaceDesign.shape)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
    } else Modifier.testTag("habit-row:$id").padding(top = 12.dp, bottom = 4.dp)
    Column(Modifier.fillMaxWidth().then(container)) {
        val link = if (open == null) Modifier else Modifier.testTag("habit-history:$id")
            .clickable(role = Role.Button, onClickLabel = history, onClick = open)
            .heightIn(min = WorkspaceDesign.touch)
        Column(Modifier.fillMaxWidth().then(link), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (open == null) WorkspaceHeading(row.name)
            else FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(row.name, Modifier.padding(end = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content)
                        .forUserContent(row.name))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(history, style = MaterialTheme.typography.labelMedium, color = colors.primary)
                    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                    Icon(painterResource(R.drawable.journal_down), null, Modifier.size(16.dp)
                        .rotate(if (rtl) 90f else -90f), tint = colors.primary)
                }
            }
            if (!archived || open == null) FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically, verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val status = when {
                    archived -> R.string.habits_archived
                    lapse -> R.string.habits_negative
                    row.due == true -> R.string.habits_due
                    else -> R.string.habits_scheduled
                }
                val due = !archived && row.due == true
                Text(stringResource(status), Modifier.testTag("habit-state:$id")
                    .background(if (due) colors.primary else colors.surfaceVariant, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                    color = if (due) colors.onPrimary else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium)
                if (open == null && !archived && !lapse) {
                    Text(stringResource(R.string.habits_positive), style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant)
                }
                if (!archived) row.next?.let {
                    Text(stringResource(R.string.habits_next, habitTime(it)),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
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
                Text(stringResource(if (schedule.afterCompletion) R.string.habits_schedule_after
                    else R.string.habits_schedule_fixed, schedule.every.toInt(), unit, schedule.zone.habitPart()),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (!archived && lapse) Text(stringResource(R.string.habits_unknown),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
            if (!archived) {
                val description = stringResource(R.string.habits_olive_for, action, row.name.habitPart())
                TextButton({
                    val kind = if (lapse) ReportKind.LAPSE else ReportKind.COMPLETION
                    confirmation = MobileHabitChange.Report(newId(), id, kind, Instant.now().epochSecond, null)
                }, Modifier.testTag("habit-action:$id").heightIn(min = WorkspaceDesign.touch)
                    .semantics { contentDescription = description },
                    enabled = enabled, contentPadding = PaddingValues(end = 8.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (lapse) colors.tertiary else colors.primary)) {
                    Icon(painterResource(if (lapse) R.drawable.journal_plus else R.drawable.journal_ok), null,
                        Modifier.size(22.dp).border(1.5.dp, LocalContentColor.current, CircleShape).padding(3.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(action)
                }
                if (lapse) key(id, row.revision, row.name) {
                    IntervalConfirmation(id, row.name, enabled) { start, end ->
                        send(MobileHabitChange.Report(newId(), id, ReportKind.CONFIRMATION, end, start))
                    }
                }
            }
            val description = stringResource(R.string.habits_olive_for, archive, row.name.habitPart())
            TextButton({ confirmation = MobileHabitChange.Archive(id, row.revision, !archived) },
                Modifier.testTag(if (archived) "habit-restore:$id" else "habit-archive:$id")
                    .heightIn(min = WorkspaceDesign.touch).semantics { contentDescription = description },
                enabled = enabled, colors = ButtonDefaults.textButtonColors(
                    contentColor = if (archived) colors.primary else colors.onSurfaceVariant)) {
                Text(archive)
            }
        }
    }
    confirmation?.let { change ->
        val label = if (change is MobileHabitChange.Archive) archive else action
        ConfirmHabit(stringResource(R.string.habits_olive_for, label, row.name.habitPart()), enabled,
            { confirmation = null }) {
            confirmation = null
            send(change)
        }
    }
}

@Composable
private fun ConfirmHabit(message: String, enabled: Boolean, cancel: () -> Unit, save: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, text = {
        Text(message, Modifier.verticalScroll(rememberScrollState()),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content).forUserContent(message))
    },
        confirmButton = {
            TextButton(save, Modifier.testTag("habit-confirm"), enabled = enabled) {
                Text(stringResource(R.string.habits_confirm))
            }
        },
        dismissButton = { TextButton(cancel) { Text(stringResource(android.R.string.cancel)) } })
}

@Composable
private fun IntervalConfirmation(id: String, name: String, enabled: Boolean, save: (Long, Long) -> Unit) {
    var end by rememberSaveable { mutableStateOf<Long?>(null) }
    var hours by rememberSaveable { mutableStateOf("24") }
    val label = stringResource(R.string.habits_interval)
    val description = stringResource(R.string.habits_olive_for, label, name.habitPart())
    TextButton({ end = Instant.now().epochSecond },
        Modifier.testTag("habit-interval:$id").heightIn(min = WorkspaceDesign.touch)
            .semantics { contentDescription = description }, enabled = enabled) { Text(label) }
    end?.let { at ->
        val since = hours.toLongOrNull()?.takeIf { it in 1..8760 }?.let { at - it * 3600 }
        AlertDialog(onDismissRequest = { end = null }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, style = MaterialTheme.typography.headlineSmall
                    .copy(textDirection = TextDirection.Content).forUserContent(name))
                Text(stringResource(R.string.habits_interval_prompt))
                OutlinedTextField(hours, { hours = it }, Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = since == null,
                    label = { Text(stringResource(R.string.habits_hours)) })
                if (since == null) Status(stringResource(R.string.habits_hours_range), error = true)
                since?.let { HabitInterval(it, at) }
            }
        }, confirmButton = {
            TextButton({ since?.let { save(it, at); end = null } },
                Modifier.testTag("habit-confirm"), enabled = enabled && since != null) {
                Text(stringResource(R.string.habits_confirm))
            }
        }, dismissButton = { TextButton({ end = null }) { Text(stringResource(android.R.string.cancel)) } })
    }
}

@Composable
private fun CreateHabit(
    enabled: Boolean,
    readFailed: Boolean,
    retry: () -> Unit,
    onCancel: () -> Unit,
    onSave: (MobileHabitChange) -> Unit,
) {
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
            if (readFailed) HabitReadError(retry)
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
                    Text(stringResource(R.string.time_report_device_zone, deviceZone.habitPart()))
                }
            }
            if (positive) {
                OutlinedTextField(days, { days = it }, Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = !validDays,
                    label = { Text(stringResource(R.string.habits_days)) })
                if (!validDays) Status(stringResource(R.string.habits_days_range), error = true)
                if (validZone) Text(stringResource(R.string.habits_anchor, zone.trim().habitPart()),
                    style = MaterialTheme.typography.bodyMedium)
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
    }, Modifier.testTag("habit-create"),
        enabled = enabled && validZone && name.isNotBlank() && !longName && (!positive || validDays)) {
        Text(stringResource(R.string.habits_save))
    } }, dismissButton = { TextButton(onCancel) { Text(stringResource(android.R.string.cancel)) } })
}

@Composable
private fun HabitHistory(
    session: SessionId,
    habit: String,
    model: MobileHabits,
    revision: Long,
    reload: Int,
    enabled: Boolean,
    send: (MobileHabitChange) -> Unit,
    back: () -> Unit,
    summary: @Composable () -> Unit,
) {
    var cursor by remember(habit) { mutableStateOf<MobileReport?>(null) }
    var retry by remember(habit) { mutableIntStateOf(0) }
    val before = cursor
    val listState = key(habit, before) { rememberLazyListState() }
    // Retain the current page during a correction so Compose keeps its scroll anchor.
    var ready by remember(model, habit, before, revision, reload, retry) { mutableStateOf(false) }
    var result by remember(model, habit, before) {
        mutableStateOf<GraphResult<List<MobileReport>>?>(null)
    }
    LaunchedEffect(model, session, habit, before, revision, reload, retry) {
        val loaded = model.history(session, habit, before)
        ensureActive()
        if (model.revision.value == revision && cursor == before) {
            result = loaded
            ready = true
        }
    }
    val rows = (result as? GraphResult.Ok)?.value
    Column(Modifier.fillMaxSize().testTag("habit-detail:$habit")) {
        TextButton(back, Modifier.testTag("habit-back").heightIn(min = WorkspaceDesign.touch)) {
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            Icon(painterResource(R.drawable.journal_down), null, Modifier.size(18.dp)
                .rotate(if (rtl) -90f else 90f))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.workspace_back))
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = WorkspaceDesign.gutter)) {
            item {
                summary()
                Text(stringResource(R.string.habits_history),
                    Modifier.padding(top = 20.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                WorkspaceHint(stringResource(R.string.habits_olive_zone, ZoneId.systemDefault().id.habitPart()))
                HorizontalDivider()
                when {
                    !ready -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    result is GraphResult.Failed -> HabitReadError { retry++ }
                    rows.isNullOrEmpty() -> WorkspaceHint(stringResource(
                        if (before == null) R.string.habits_no_reports else R.string.habits_olive_history_end))
                }
            }
            items(rows.orEmpty(), key = { it.id }) { report ->
                HabitReport(report, enabled && ready) {
                    if (enabled && ready && cursor == before) {
                        send(MobileHabitChange.Correct(report.id, report.revision, !report.voided))
                    }
                }
                HorizontalDivider(color = LocalJournalColors.current.divider)
            }
            item {
                // A full native page is the only signal that an older page may exist.
                HabitPager(ready && rows?.size == 30, before != null,
                    { cursor = rows?.lastOrNull() }, { cursor = null })
            }
        }
    }
}

@Composable
private fun HabitInterval(start: Long, end: Long) {
    Text(stringResource(R.string.habits_olive_from, habitTime(start)), style = MaterialTheme.typography.bodyMedium)
    Text(stringResource(R.string.habits_olive_until, habitTime(end)), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun HabitReport(report: MobileReport, enabled: Boolean, correct: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val kind = stringResource(report.kind.label)
    val action = stringResource(if (report.voided) R.string.habits_restore else R.string.habits_void)
    val at = habitTime(report.at)
    val start = report.since
    val end = report.until
    val stamp = if (start != null && end != null && end == report.at) {
        stringResource(R.string.time_history_range, habitTime(start), at)
    } else at
    val description = stringResource(R.string.habits_olive_correction, action, kind, stamp)
    var confirming by remember(report.id, report.revision) { mutableStateOf(false) }
    val ink = when {
        report.voided -> colors.onSurfaceVariant
        report.kind == ReportKind.LAPSE -> colors.tertiary
        else -> colors.primary
    }
    Row(Modifier.fillMaxWidth().testTag("habit-report:${report.id}").padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val mark = if (report.voided) Modifier.border(1.5.dp, ink, CircleShape)
            else Modifier.background(ink, CircleShape)
        Box(Modifier.padding(top = 19.dp).size(10.dp).then(mark))
        Column(Modifier.weight(1f)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(kind, Modifier.padding(end = 8.dp), color = ink, style = MaterialTheme.typography.titleMedium)
                if (report.voided) Text(stringResource(R.string.habits_voided),
                    Modifier.background(colors.surfaceVariant, WorkspaceDesign.shape)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                TextButton({ confirming = true }, Modifier.testTag("habit-correct:${report.id}")
                    .heightIn(min = WorkspaceDesign.touch).semantics { contentDescription = description },
                    enabled = enabled) { Text(action) }
            }
            if (start == null || end != report.at) {
                Text(at, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (start != null && end != null) HabitInterval(start, end)
        }
    }
    if (confirming) ConfirmHabit(description, enabled, { confirming = false }) {
        confirming = false
        correct()
    }
}
