package org.graphdesk.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.graphdesk.ffi.TrackedDay
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** Scoped to one displayed Journal day and kept across lazy item disposal. */
internal class JournalTrackedTimeState {
    var summary by mutableStateOf<GraphResult<TrackedDay>?>(null)
    var details by mutableStateOf<GraphResult<TrackedDay>?>(null)
    var summaryAttempt by mutableIntStateOf(0)
    var detailsAttempt by mutableIntStateOf(0)
    var expanded by mutableStateOf(false)

    val showSection: Boolean
        get() = when (val result = summary) {
            is GraphResult.Ok -> result.value.totalMs > 0
            is GraphResult.Failed -> true
            null -> false
        }
}

@Composable
internal fun JournalTrackedTime(state: JournalTrackedTimeState, zone: ZoneId, locale: Locale) {
    val result = state.summary
    if (result is GraphResult.Failed) {
        TrackedTimeError {
            state.summary = null
            state.summaryAttempt++
        }
        return
    }
    val total = (result as? GraphResult.Ok)?.value?.totalMs ?: return
    val duration = remember(total, locale) { formatElapsed(Duration.ofMillis(total), locale, keepHours = true) }
    val calendar = LocalWorkspaceCalendar.current
    val palette = LocalJournalColors.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val expandLabel = stringResource(if (state.expanded) R.string.journal_tracked_time_collapse else R.string.journal_tracked_time_expand)
    // Mirrors the Related Pages section: same inset, 48 dp header row, 16 dp
    // chevron and labelMedium heading, so both secondary sections align.
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = expandLabel) {
                state.expanded = !state.expanded
                if (state.expanded && state.detailsAttempt == 0) state.detailsAttempt++
            }.heightIn(min = WorkspaceDesign.touch).padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.journal_down), null,
                Modifier.size(16.dp).rotate(if (state.expanded) 0f else if (rtl) 90f else -90f),
                tint = palette.navIdleText,
            )
            Text(
                stringResource(R.string.journal_tracked_time),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = palette.navIdleText,
            )
            Text(duration, style = MaterialTheme.typography.labelLarge, color = palette.durationText)
        }
        if (state.expanded) {
            when (val details = state.details) {
                is GraphResult.Ok -> {
                    val time = remember(zone, locale, calendar) { calendar.formatter("jms", locale, zone) }
                    val dateTime = remember(zone, locale, calendar) { calendar.formatter("yMMMdjms", locale, zone) }
                    details.value.intervals.forEach { interval ->
                        val start = Instant.ofEpochMilli(interval.startMs)
                        val end = Instant.ofEpochMilli(interval.endMs)
                        val localStart = start.atZone(zone)
                        val localEnd = end.atZone(zone)
                        val endFormatter = if (localStart.toLocalDate() == localEnd.toLocalDate()) time else dateTime
                        val startText = time.format(Date.from(start))
                        val endText = endFormatter.format(Date.from(end))
                        val sameOffset = localStart.offset == localEnd.offset
                        val elapsed = remember(interval, locale) { formatElapsed(Duration.between(start, end), locale, keepHours = true) }
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = WorkspaceDesign.touch)
                                .padding(start = 20.dp, top = 4.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                interval.name,
                                style = journalBlockTextStyle().forUserContent(interval.name),
                                color = palette.bodyText,
                            )
                            Text(stringResource(R.string.time_history_range,
                                if (sameOffset) startText else "$startText (${utcOffset(localStart.offset)})",
                                if (sameOffset) endText else "$endText (${utcOffset(localEnd.offset)})"),
                                style = MaterialTheme.typography.bodyMedium)
                            Text(stringResource(R.string.time_history_duration, elapsed), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                is GraphResult.Failed -> TrackedTimeError {
                    state.details = null
                    state.detailsAttempt++
                }
                null -> Unit
            }
        }
    }
}

@Composable
private fun TrackedTimeError(onRetry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.journal_tracked_time_error), Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onRetry) { Text(stringResource(R.string.retry_open)) }
    }
}
