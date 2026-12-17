package org.graphdesk.android

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.time.temporal.WeekFields

@Composable
internal fun JournalDayPicker(
    selected: LocalDate,
    today: LocalDate,
    onSelect: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    @StringRes title: Int = R.string.journal_choose_day,
    latestDate: LocalDate? = null,
) {
    val calendar = LocalWorkspaceCalendar.current
    val locale = LocalConfiguration.current.locales[0]
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    var anchor by rememberSaveable(selected.toString()) { mutableStateOf(selected.toString()) }
    val visibleDate = LocalDate.parse(anchor).let { date -> latestDate?.let { minOf(it, date) } ?: date }
    val month = TimeReportMonth.containing(visibleDate, calendar, ZoneOffset.UTC)
    val nextMonth = month.move(1)
    val dayNumber = remember(calendar, locale) { calendar.formatter("d", locale, ZoneOffset.UTC) }
    val fullDate = remember(calendar, locale) { calendar.formatter("EEEEyMMMMd", locale, ZoneOffset.UTC) }
    val firstWeekday = if (calendar == WorkspaceCalendar.Persian) DayOfWeek.SATURDAY else WeekFields.of(locale).firstDayOfWeek
    val offset = (month.first.dayOfWeek.value - firstWeekday.value + 7) % 7
    val days = (0 until offset + month.days).map { if (it < offset) null else month.first.plusDays((it - offset).toLong()) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(8.dp),
            color = palette.outlineSurface, contentColor = palette.bodyText,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(metrics.actionBarRadius)) {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 12.dp)) {
                Text(stringResource(title), Modifier.padding(horizontal = 16.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, color = palette.bodyText)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { anchor = month.move(-1).first.toString() }) {
                        Icon(painterResource(R.drawable.workspace_down), stringResource(R.string.time_report_previous_month),
                            Modifier.rotate(if (rtl) -90f else 90f), tint = palette.navIdleText)
                    }
                    Text(
                        month.label(locale), Modifier.weight(1f), style = journalButtonTextStyle(palette.bodyText),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    IconButton(
                        onClick = { anchor = nextMonth.first.toString() },
                        enabled = latestDate == null || nextMonth.first <= latestDate,
                    ) {
                        Icon(painterResource(R.drawable.workspace_down), stringResource(R.string.time_report_next_month),
                            Modifier.rotate(if (rtl) 90f else -90f), tint = palette.navIdleText)
                    }
                }
                // Seven 48 dp columns fit on a 360 dp phone. Narrow windows get full-width dates.
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    val listDates = maxWidth < 336.dp || LocalDensity.current.fontScale > 1.8f
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (!listDates) {
                            Row(Modifier.fillMaxWidth()) {
                                for (i in 0L..6L) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    Text(firstWeekday.plus(i).getDisplayName(TextStyle.NARROW, locale),
                                        style = MaterialTheme.typography.labelSmall, color = palette.navIdleText)
                                }
                            }
                        }
                        val columns = if (listDates) 1 else 7
                        val cells = if (listDates) days.drop(offset) else days
                        for (week in cells.chunked(columns)) {
                            Row(Modifier.fillMaxWidth()) {
                                for (i in 0 until columns) {
                                    val day = week.getOrNull(i)
                                    if (day == null) Box(Modifier.weight(1f).height(48.dp))
                                    else {
                                        val description = fullDate.formatCivilDay(day)
                                        val enabled = latestDate == null || day <= latestDate
                                        CalendarDayCell(
                                            label = if (listDates) description else dayNumber.formatCivilDay(day),
                                            description = description, enabled = enabled, selected = day == selected,
                                            today = day == today, modifier = Modifier.weight(1f), onClick = { onSelect(day) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = { onSelect(today) }, modifier = Modifier.testTag("picker-today")) {
                        Text(stringResource(R.string.journal_today))
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    label: String, description: String, enabled: Boolean, selected: Boolean, today: Boolean,
    modifier: Modifier, onClick: () -> Unit,
) {
    val palette = LocalJournalColors.current
    Surface(
        modifier.heightIn(min = 48.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        color = if (selected) palette.buttonActiveFill else Color.Transparent,
        contentColor = palette.bodyText,
        shape = MaterialTheme.shapes.small,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label, style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected || today) FontWeight.Bold else FontWeight.Normal,
                textDecoration = if (today) TextDecoration.Underline else null,
                color = when {
                    !enabled -> palette.bodyText.copy(alpha = 0.38f)
                    selected || today -> palette.accent
                    else -> palette.bodyText
                },
            )
        }
    }
}
