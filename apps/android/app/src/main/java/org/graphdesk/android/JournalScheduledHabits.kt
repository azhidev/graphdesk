package org.graphdesk.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import org.graphdesk.ffi.MobileScheduledHabits

internal data class JournalHabitDay(val start: Long, val end: Long, val evaluatedAt: Long)

internal data class JournalHabitRowDisplay(
    val showOccurrence: Boolean,
    val occurrenceDue: Boolean,
    val deadline: Long?,
)

internal fun journalHabitDisplay(
    occurrence: Long,
    due: Boolean,
    deadline: Long?,
    dayStart: Long,
    dayEnd: Long,
    today: Boolean,
): JournalHabitRowDisplay {
    val occurrenceOnDay = occurrence >= dayStart && occurrence < dayEnd
    val deadlineOnDay = deadline != null && deadline >= dayStart && deadline < dayEnd
    return JournalHabitRowDisplay(
        showOccurrence = !deadlineOnDay || occurrenceOnDay,
        occurrenceDue = today && due && occurrenceOnDay,
        deadline = deadline.takeIf { deadlineOnDay },
    )
}

internal fun journalHabitDay(day: LocalDate, zone: ZoneId, now: Instant): JournalHabitDay? {
    val start = day.atStartOfDay(zone).toEpochSecond()
    val end = day.plusDays(1).atStartOfDay(zone).toEpochSecond()
    if (start >= end) return null // A civil date skipped by a zone change.
    return JournalHabitDay(start, end, minOf(now.epochSecond, end - 1))
}

@Composable
internal fun JournalScheduledHabits(
    result: GraphResult<MobileScheduledHabits>?,
    zone: ZoneId,
    locale: Locale,
    day: LocalDate,
    today: Boolean,
    onRetry: () -> Unit,
    onOpenHabits: (() -> Unit)?,
) {
    if (result is GraphResult.Failed) {
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.journal_scheduled_habits) + ": " + stringResource(R.string.retry_open))
        }
        return
    }
    val habits = (result as? GraphResult.Ok)?.value ?: return
    if (habits.rows.isEmpty() && !habits.truncated) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val palette = LocalJournalColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }.heightIn(min = WorkspaceDesign.touch),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(R.drawable.journal_down), null,
            Modifier.size(16.dp).rotate(if (expanded) 0f else if (rtl) 90f else -90f), tint = palette.navIdleText)
        Text(stringResource(R.string.journal_scheduled_habits), style = MaterialTheme.typography.labelMedium, color = palette.navIdleText)
    }
    if (!expanded) return
    val calendar = LocalWorkspaceCalendar.current
    val clock = remember(calendar, locale, zone) { calendar.formatter("jm", locale, zone) }
    val dayStart = remember(zone, day) { day.atStartOfDay(zone).toEpochSecond() }
    val dayEnd = remember(zone, day) { day.plusDays(1).atStartOfDay(zone).toEpochSecond() }
    for (habit in habits.rows) {
        val display = journalHabitDisplay(habit.occurrence, habit.due, habit.deadline, dayStart, dayEnd, today)
        Text(habit.name, style = journalBlockTextStyle().forUserContent(habit.name))
        if (display.showOccurrence) {
            val time = clock.format(Date.from(Instant.ofEpochSecond(habit.occurrence)))
            Text(stringResource(if (display.occurrenceDue) R.string.journal_habit_due_at else R.string.journal_habit_scheduled_at, time),
                style = MaterialTheme.typography.bodySmall)
        }
        display.deadline?.let { deadline ->
            val deadlineTime = clock.format(Date.from(Instant.ofEpochSecond(deadline)))
            Text(stringResource(R.string.journal_habit_deadline_at, deadlineTime),
                style = MaterialTheme.typography.bodySmall)
        }
    }
    if (habits.truncated) Text(stringResource(R.string.journal_habits_limited), style = MaterialTheme.typography.bodySmall)
    if (onOpenHabits != null) TextButton(onClick = onOpenHabits) { Text(stringResource(R.string.journal_open_habits)) }
}
