package org.graphdesk.android

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.Locale

@Composable
internal fun JournalFeedControls(
    compact: Boolean,
    onChooseToday: () -> Unit,
    onChooseDay: () -> Unit,
    onLayout: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.journal),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            TextButton(onClick = onChooseToday) { Text(stringResource(R.string.journal_today)) }
            TextButton(onClick = onChooseDay) { Text(stringResource(R.string.journal_calendar)) }
        }
        SingleChoiceSegmentedButtonRow(Modifier.align(Alignment.CenterHorizontally)) {
            SegmentedButton(
                selected = !compact, onClick = { onLayout(false) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            ) { Text(stringResource(R.string.journal_outline)) }
            SegmentedButton(
                selected = compact, onClick = { onLayout(true) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            ) { Text(stringResource(R.string.journal_compact)) }
        }
    }
}

@Composable
internal fun JournalDateHeading(
    date: LocalDate,
    today: LocalDate,
    compact: Boolean,
    calendar: WorkspaceCalendar,
    locale: Locale,
    onOpenDay: (() -> Unit)? = null,
) {
    val title = when (date) {
        today -> stringResource(R.string.journal_today)
        today.minusDays(1) -> stringResource(R.string.journal_yesterday)
        else -> remember(date, calendar, locale) { calendar.formatDay(date, locale, "EEEE") }
    }
    val fullDate = remember(date, calendar, locale) { calendar.formatDay(date, locale, "yMMMMd") }
    val colors = MaterialTheme.colorScheme
    val currentDay = date == today
    val label = stringResource(R.string.journal_open_day)
    Surface(Modifier.fillMaxWidth(), color = colors.surface) {
        val open = if (onOpenDay == null) Modifier else Modifier.clickable(onClickLabel = label, onClick = onOpenDay)
        Surface(
            Modifier.fillMaxWidth().padding(bottom = 4.dp).then(open),
            shape = RoundedCornerShape(if (compact) 12.dp else 16.dp),
            color = if (currentDay) colors.primaryContainer else colors.secondaryContainer,
            contentColor = if (currentDay) colors.onPrimaryContainer else colors.onSecondaryContainer,
        ) {
            Column(
                Modifier.heightIn(min = if (compact) 64.dp else 80.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    title,
                    modifier = Modifier.semantics { heading() },
                    style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                )
                Text(fullDate, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.journalHistoryItems(
    day: JournalHistoryDay,
    today: LocalDate,
    compact: Boolean,
    calendar: WorkspaceCalendar,
    locale: Locale,
    onOpenDay: (LocalDate) -> Unit,
) {
    val open = { onOpenDay(day.date) }
    stickyHeader(key = "journal-history-heading-${day.date}") {
        JournalDateHeading(day.date, today, compact, calendar, locale, onOpenDay = open)
    }
    items(day.rows, key = { "journal-history-block-${it.block.id}" }) { row ->
        val label = stringResource(R.string.journal_open_day)
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (compact) 36.dp else 42.dp)
                .clickable(onClickLabel = label, onClick = open)
                .padding(start = (if (compact) 16.dp else 20.dp) * row.gutterLevels, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text("•", Modifier.padding(start = 8.dp, top = 7.dp), color = MaterialTheme.colorScheme.primary)
            Text(
                row.block.content,
                Modifier.weight(1f).padding(vertical = 7.dp),
                style = journalBlockTextStyle().copy(textDirection = TextDirection.Content),
            )
        }
    }
}
