package org.graphdesk.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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
) {
    val calendar = LocalWorkspaceCalendar.current
    val locale = LocalConfiguration.current.locales[0]
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val palette = LocalJournalColors.current
    var anchor by rememberSaveable(selected.toString()) { mutableStateOf(selected.toString()) }
    val month = TimeReportMonth.containing(LocalDate.parse(anchor), calendar, ZoneOffset.UTC)
    val dayNumber = remember(calendar, locale) { calendar.formatter("d", locale, ZoneOffset.UTC) }
    val fullDate = remember(calendar, locale) { calendar.formatter("EEEEyMMMMd", locale, ZoneOffset.UTC) }
    val firstWeekday = if (calendar == WorkspaceCalendar.Persian) DayOfWeek.SATURDAY else WeekFields.of(locale).firstDayOfWeek
    val offset = (month.first.dayOfWeek.value - firstWeekday.value + 7) % 7
    val days = (0 until offset + month.days).map { if (it < offset) null else month.first.plusDays((it - offset).toLong()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.journal_choose_day)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { anchor = month.move(-1).first.toString() }) {
                        Icon(painterResource(R.drawable.workspace_down), stringResource(R.string.time_report_previous_month),
                            Modifier.rotate(if (rtl) -90f else 90f))
                    }
                    Text(
                        month.label(locale), Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        color = palette.bodyText,
                    )
                    IconButton(onClick = { anchor = month.move(1).first.toString() }) {
                        Icon(painterResource(R.drawable.workspace_down), stringResource(R.string.time_report_next_month),
                            Modifier.rotate(if (rtl) 90f else -90f))
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    for (i in 0L..6L) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            firstWeekday.plus(i).getDisplayName(TextStyle.NARROW, locale),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.navIdleText,
                        )
                    }
                }
                for (week in days.chunked(7)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        for (i in 0..6) {
                            val day = week.getOrNull(i)
                            if (day == null) Box(Modifier.weight(1f).height(40.dp))
                            else {
                                val description = fullDate.formatCivilDay(day)
                                Surface(
                                    Modifier.weight(1f).height(40.dp).selectable(
                                        selected = day == selected, role = Role.Button, onClick = { onSelect(day) },
                                    ).semantics { contentDescription = description },
                                    color = if (day == selected) palette.buttonActiveFill
                                        else Color.Transparent,
                                    shape = MaterialTheme.shapes.small,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            dayNumber.formatCivilDay(day),
                                            color = when {
                                                day == today -> palette.accent
                                                day == selected -> palette.accent
                                                else -> palette.bodyText
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { TextButton(onClick = { onSelect(today) }) { Text(stringResource(R.string.journal_today)) } },
    )
}
