package org.graphdesk.android

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

/** Graph-scoped compact preference is restored synchronously on start and graph switches. */
internal class JournalCompactPreferences(context: Context) {
    private val store = context.getSharedPreferences("journal_compact", Context.MODE_PRIVATE)

    fun read(graphId: String): Boolean = store.getBoolean(graphId, false)

    fun save(graphId: String, compact: Boolean) {
        store.edit().putBoolean(graphId, compact).apply()
    }
}

internal val VazirmatnFontFamily = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

internal val LocalPersianUi = androidx.compose.runtime.staticCompositionLocalOf { false }

private fun String.containsPersianScript(): Boolean = any { char ->
    val code = char.code
    code in 0x0600..0x06FF || code in 0x0750..0x077F || code in 0x08A0..0x08FF ||
        code in 0xFB50..0xFDFF || code in 0xFE70..0xFEFF
}

internal fun TextStyle.forUserContent(content: String): TextStyle =
    if (content.containsPersianScript()) copy(fontFamily = VazirmatnFontFamily) else this

private fun Typography.withFamily(family: FontFamily?): Typography = if (family == null) this else copy(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

private fun workspaceTypographyWith(family: FontFamily?): Typography = Typography().let { baseType ->
    baseType.copy(
        headlineMedium = baseType.headlineMedium.copy(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
        headlineSmall = baseType.headlineSmall.copy(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
        titleLarge = baseType.titleLarge.copy(fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = baseType.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        bodyLarge = baseType.bodyLarge.copy(fontSize = 17.sp, lineHeight = 26.sp, letterSpacing = 0.sp),
        bodyMedium = baseType.bodyMedium.copy(lineHeight = 21.sp, letterSpacing = 0.sp),
        labelLarge = baseType.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    ).withFamily(family)
}

internal val workspaceTypography = workspaceTypographyWith(null)

internal fun workspaceTypographyFor(persianUi: Boolean) =
    if (persianUi) workspaceTypographyWith(VazirmatnFontFamily) else workspaceTypography

internal fun workspaceColors(dark: Boolean) = if (dark) darkColorScheme(
    primary = Color(0xffa8d7b8), onPrimary = Color(0xff12291c),
    primaryContainer = Color(0xff2d4d3a), onPrimaryContainer = Color(0xffd7f0dd),
    secondaryContainer = Color(0xff2d4d3a), onSecondaryContainer = Color(0xffd7f0dd),
    surface = Color(0xff171f1b), onSurface = Color(0xffe7efe7),
    surfaceVariant = Color(0xff25342c), onSurfaceVariant = Color(0xffb1c2b7),
    surfaceContainer = Color(0xff202a24), outline = Color(0xff83968a),
    surfaceContainerLow = Color(0xff1d2621), surfaceContainerHigh = Color(0xff29352e),
    surfaceContainerHighest = Color(0xff354239), surfaceContainerLowest = Color(0xff111713),
    secondary = Color(0xffb7cfc2), onSecondary = Color(0xff14291f),
    outlineVariant = Color(0xff3d5045), surfaceTint = Color(0xffa8d7b8),
    inverseSurface = Color(0xffe7efe7), inverseOnSurface = Color(0xff17241d), inversePrimary = Color(0xff245541),
) else lightColorScheme(
    primary = Color(0xff245541), onPrimary = Color(0xffffffff),
    primaryContainer = Color(0xffdcece0), onPrimaryContainer = Color(0xff173929),
    secondaryContainer = Color(0xffdcece0), onSecondaryContainer = Color(0xff173929),
    surface = Color(0xfff8faf6), onSurface = Color(0xff192822),
    surfaceVariant = Color(0xffe3ebe3), onSurfaceVariant = Color(0xff51645a),
    surfaceContainer = Color(0xffeef3ed), outline = Color(0xff687c70),
    surfaceContainerLow = Color(0xfff3f6f1), surfaceContainerHigh = Color(0xffe8efe8),
    surfaceContainerHighest = Color(0xffe1e9e2), surfaceContainerLowest = Color.White,
    secondary = Color(0xff415f51), onSecondary = Color.White,
    outlineVariant = Color(0xffcedad1), surfaceTint = Color(0xff245541),
    inverseSurface = Color(0xff23372d), inverseOnSurface = Color(0xfff5faf6), inversePrimary = Color(0xffa8d7b8),
)

@Composable
internal fun WorkspaceAppearanceDialog(
    appearance: WorkspaceAppearance,
    onChange: (WorkspaceAppearance) -> Unit,
    onDismiss: () -> Unit,
    compact: Boolean = false,
    onCompactChange: ((Boolean) -> Unit)? = null,
) {
    AlertDialog(
        icon = { Icon(painterResource(R.drawable.workspace_settings), null, Modifier.size(24.dp)) },
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.workspace_appearance)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.workspace_language), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (language in WorkspaceLanguage.entries) FilterChip(
                        selected = language == appearance.language,
                        onClick = { onChange(appearance.copy(language = language)) },
                        label = { Text(stringResource(language.label)) },
                    )
                }
                HorizontalDivider()
                Text(stringResource(R.string.time_report_calendar), style = MaterialTheme.typography.titleMedium)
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
                HorizontalDivider()
                Text(stringResource(R.string.workspace_theme), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (theme in WorkspaceTheme.entries) FilterChip(
                        selected = theme == appearance.theme,
                        onClick = { onChange(appearance.copy(theme = theme)) },
                        label = { Text(stringResource(theme.label)) },
                    )
                }
                if (onCompactChange != null) {
                    HorizontalDivider()
                    Text(stringResource(R.string.workspace_journal_layout), style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !compact,
                            onClick = { onCompactChange(false) },
                            label = { Text(stringResource(R.string.journal_outline)) },
                        )
                        FilterChip(
                            selected = compact,
                            onClick = { onCompactChange(true) },
                            label = { Text(stringResource(R.string.journal_compact)) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close_dialog)) } },
    )
}
