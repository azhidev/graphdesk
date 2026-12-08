package org.graphdesk.android

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

internal enum class WorkspaceLanguage(val tag: String?, val label: Int) {
    System(null, R.string.workspace_system), English("en", R.string.workspace_english), Persian("fa-IR", R.string.workspace_persian),
}

internal enum class WorkspaceTheme(val label: Int) {
    System(R.string.workspace_system), Light(R.string.workspace_light), Dark(R.string.workspace_dark),
}

internal data class WorkspaceAppearance(
    val language: WorkspaceLanguage = WorkspaceLanguage.System,
    val theme: WorkspaceTheme = WorkspaceTheme.System,
    val calendar: WorkspaceCalendar? = null,
)

internal class WorkspaceAppearancePreferences(context: Context) {
    private val store = context.getSharedPreferences("workspace_appearance", Context.MODE_PRIVATE)
    private val legacyReport = context.getSharedPreferences("time_report", Context.MODE_PRIVATE)

    fun read() = WorkspaceAppearance(
        WorkspaceLanguage.entries.firstOrNull { it.name == store.getString("language", null) } ?: WorkspaceLanguage.System,
        WorkspaceTheme.entries.firstOrNull { it.name == store.getString("theme", null) } ?: WorkspaceTheme.System,
        WorkspaceCalendar.entries.firstOrNull {
            it.name == (store.getString("calendar", null) ?: legacyReport.getString("calendar", null))
        },
    )

    fun save(value: WorkspaceAppearance) {
        store.edit().putString("language", value.language.name).putString("theme", value.theme.name)
            .putString("calendar", value.calendar?.name ?: "Language").apply()
    }
}

internal fun workspaceColors(dark: Boolean) = if (dark) darkColorScheme(
    primary = Color(0xffa8d7b8), onPrimary = Color(0xff12291c),
    primaryContainer = Color(0xff2d4d3a), onPrimaryContainer = Color(0xffd7f0dd),
    secondaryContainer = Color(0xff2d4d3a), onSecondaryContainer = Color(0xffd7f0dd),
    surface = Color(0xff171f1b), onSurface = Color(0xffe7efe7),
    surfaceVariant = Color(0xff25342c), onSurfaceVariant = Color(0xffb1c2b7),
    surfaceContainer = Color(0xff202a24), outline = Color(0xff83968a),
) else lightColorScheme(
    primary = Color(0xff245541), onPrimary = Color(0xffffffff),
    primaryContainer = Color(0xffdcece0), onPrimaryContainer = Color(0xff173929),
    secondaryContainer = Color(0xffdcece0), onSecondaryContainer = Color(0xff173929),
    surface = Color(0xfff8faf6), onSurface = Color(0xff192822),
    surfaceVariant = Color(0xffe3ebe3), onSurfaceVariant = Color(0xff51645a),
    surfaceContainer = Color(0xffeef3ed), outline = Color(0xff687c70),
)

@Composable
internal fun WorkspaceAppearanceDialog(
    appearance: WorkspaceAppearance,
    onChange: (WorkspaceAppearance) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.workspace_appearance)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.workspace_language))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (language in WorkspaceLanguage.entries) FilterChip(
                        selected = language == appearance.language,
                        onClick = { onChange(appearance.copy(language = language)) },
                        label = { Text(stringResource(language.label)) },
                    )
                }
                Text(stringResource(R.string.time_report_calendar))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = appearance.calendar == null,
                        onClick = { onChange(appearance.copy(calendar = null)) },
                        label = { Text(stringResource(R.string.workspace_calendar_language)) },
                    )
                    for (calendar in WorkspaceCalendar.entries) FilterChip(
                        selected = calendar == appearance.calendar,
                        onClick = { onChange(appearance.copy(calendar = calendar)) },
                        label = { Text(stringResource(calendar.label)) },
                    )
                }
                Text(stringResource(R.string.workspace_theme))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (theme in WorkspaceTheme.entries) FilterChip(
                        selected = theme == appearance.theme,
                        onClick = { onChange(appearance.copy(theme = theme)) },
                        label = { Text(stringResource(theme.label)) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close_dialog)) } },
    )
}
