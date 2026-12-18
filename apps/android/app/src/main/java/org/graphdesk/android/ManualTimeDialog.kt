package org.graphdesk.android

import androidx.annotation.StringRes
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import java.time.Duration
import java.time.Instant
import java.util.Date

@Composable
internal fun TimerAction(@StringRes label: Int, name: String, enabled: Boolean, onNow: () -> Unit, onChoose: () -> Unit) {
    val start = label == R.string.time_start
    val actionName = stringResource(if (start) R.string.time_start_named else R.string.time_end_named, name)
    val chooseName = stringResource(if (start) R.string.time_choose_start_named else R.string.time_choose_end_named, name)
    val colors = MaterialTheme.colorScheme
    val ink = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Surface(
            shape = WorkspaceDesign.shape,
            color = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.1f),
            contentColor = if (enabled) colors.onPrimary else ink,
        ) {
            Box(
                Modifier.combinedClickable(enabled = enabled, role = Role.Button, onClick = onNow,
                        onLongClick = onChoose, onLongClickLabel = chooseName)
                    .semantics { contentDescription = actionName }
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(label), style = MaterialTheme.typography.labelLarge) }
        }
        Surface(shape = WorkspaceDesign.shape, color = colors.surfaceContainerHigh) {
            IconButton(onClick = onChoose, enabled = enabled, modifier = Modifier.size(WorkspaceDesign.touch)) {
                Icon(painterResource(R.drawable.workspace_time), chooseName, Modifier.size(22.dp), tint = ink)
            }
        }
    }
}

/** Use resolved instants, not wall-clock subtraction: intervals can cross an offset change. */
@Composable
internal fun IntervalPreview(startMs: Long, endMs: Long) {
    if (endMs < startMs) {
        Status(stringResource(R.string.time_reverse_range), error = true)
        return
    }
    val locale = LocalConfiguration.current.locales[0]
    val elapsed = remember(locale, startMs, endMs) {
        formatElapsed(Duration.between(Instant.ofEpochMilli(startMs), Instant.ofEpochMilli(endMs)), locale)
    }
    Text(stringResource(R.string.time_history_duration, elapsed),
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun ManualTimeDialog(
    state: TimeTrackingState,
    draft: TimeTrackingDraft.ManualTime,
    controller: TimeTrackingController,
    onDismiss: () -> Unit,
    onAbandon: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val direction = LocalLayoutDirection.current
    val locale = configuration.locales[0]
    val title = stringResource(when {
        draft.correctStart -> R.string.time_edit_start
        draft.field == TimeField.Start -> R.string.time_choose_start
        else -> R.string.time_choose_end
    })
    val confirm = stringResource(R.string.save)
    val cancel = stringResource(R.string.cancel)
    val formatter = remember(draft.calendar, locale, state.zone) {
        draft.calendar.formatter("yMMMdjmsSSS", locale, state.zone)
    }
    val instant = (draft.resolve(state.zone) as? TimeEndpoint.Resolution.Valid)?.ms?.let(Instant::ofEpochMilli)
    val key = state.key
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 440.dp).padding(horizontal = 12.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides resources,
                LocalConfiguration provides configuration,
                LocalLayoutDirection provides direction,
            ) {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.snapshot?.activities?.firstOrNull { it.id == draft.activityId }?.let { TimeName(it.name) }
                    Text(stringResource(R.string.time_local_zone, state.zone.id), style = MaterialTheme.typography.bodyMedium)
                    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (choice in ManualTimeChoice.entries) {
                            val label = when (choice) {
                                ManualTimeChoice.FiveMinutes -> R.string.time_five_minutes_ago
                                ManualTimeChoice.TenMinutes -> R.string.time_ten_minutes_ago
                                ManualTimeChoice.Custom -> R.string.time_custom_date_time
                            }
                            FilterChip(
                                selected = choice == draft.choice,
                                onClick = { controller.selectManualTime(key, draft.id, choice) },
                                label = { Text(stringResource(label)) },
                                leadingIcon = if (choice == draft.choice) {
                                    { Icon(painterResource(R.drawable.workspace_check), null, Modifier.size(18.dp)) }
                                } else null,
                                enabled = state.canEditDraft,
                            )
                        }
                    }
                    if (instant != null) {
                        Surface(Modifier.fillMaxWidth(), shape = WorkspaceDesign.shape,
                            color = MaterialTheme.colorScheme.primaryContainer) {
                            Text(
                                stringResource(R.string.time_selected_timestamp, formatter.format(Date.from(instant)),
                                    utcOffset(state.zone.rules.getOffset(instant))),
                                modifier = Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                            )
                        }
                    }
                    if (draft.choice == ManualTimeChoice.Custom) {
                        HorizontalDivider()
                        TimeEndpointInput(
                            draft.custom, state.zone, draft.calendar, draft.field,
                            Instant.ofEpochMilli(draft.openedAtMs).atZone(state.zone).toLocalDateTime(),
                            state.canEditDraft, (state.formError as? TimeFormError.Field)?.reason,
                            pastOnly = true,
                            onEdit = { controller.editManualTime(key, draft.id, it) },
                            onOffset = { controller.chooseManualOffset(key, draft.id, it) },
                        )
                    }
                    if (draft.field == TimeField.End && draft.running != null) {
                        val start = Instant.ofEpochMilli(draft.running.startMs)
                        Text(stringResource(R.string.time_started_at, formatter.format(Date.from(start)),
                            utcOffset(state.zone.rules.getOffset(start))), style = MaterialTheme.typography.bodyMedium)
                        if (instant != null && state.formError != TimeFormError.FutureTime) {
                            IntervalPreview(draft.running.startMs, instant.toEpochMilli())
                        }
                    }
                    if (state.formError == TimeFormError.FutureTime) {
                        Status(stringResource(R.string.time_future), error = true)
                    }
                    TimeTrackingFeedback(state, controller, onAbandon)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = state.canCancelDraft) { Text(cancel) }
        },
        confirmButton = {
            Button(onClick = { controller.saveDraft(key, draft.id) }, enabled = state.canSaveDraft) {
                Text(confirm)
            }
        },
    )
}
