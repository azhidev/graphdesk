package org.graphdesk.android

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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

internal interface AppearanceKeyValueStore {
    fun getString(key: String): String?
    fun putStrings(values: Map<String, String>)
}

internal class MapAppearanceKeyValueStore(initial: Map<String, String> = emptyMap()) : AppearanceKeyValueStore {
    private val values = initial.toMutableMap()

    override fun getString(key: String): String? = values[key]

    override fun putStrings(values: Map<String, String>) {
        this.values.putAll(values)
    }

    fun snapshot(): Map<String, String> = values.toMap()
}

private class SharedPreferencesAppearanceStore(
    private val preferences: android.content.SharedPreferences,
) : AppearanceKeyValueStore {
    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun putStrings(values: Map<String, String>) {
        val editor = preferences.edit()
        for ((key, value) in values) editor.putString(key, value)
        editor.apply()
    }
}

internal class WorkspaceAppearancePreferences(
    private val store: AppearanceKeyValueStore,
    private val legacyReport: AppearanceKeyValueStore,
) {
    constructor(context: Context) : this(
        SharedPreferencesAppearanceStore(context.getSharedPreferences("workspace_appearance", Context.MODE_PRIVATE)),
        SharedPreferencesAppearanceStore(context.getSharedPreferences("time_report", Context.MODE_PRIVATE)),
    )

    fun read(graphId: String? = null): WorkspaceAppearance {
        fun <T> resolve(key: String, entries: List<T>, name: (T) -> String, default: T): T {
            val scoped = graphId?.let { store.getString("$key:$it") }
            return entries.firstOrNull { name(it) == scoped }
                ?: entries.firstOrNull { name(it) == store.getString(key) }
                ?: default
        }
        val calendarName = store.getString("calendar") ?: legacyReport.getString("calendar")
        return WorkspaceAppearance(
            resolve("language", WorkspaceLanguage.entries, { it.name }, WorkspaceLanguage.System),
            resolve("theme", WorkspaceTheme.entries, { it.name }, WorkspaceTheme.System),
            WorkspaceCalendar.entries.firstOrNull { it.name == calendarName },
        )
    }

    fun save(graphId: String?, value: WorkspaceAppearance) {
        val calendar = value.calendar?.name ?: "Language"
        val values = if (graphId == null) {
            mapOf(
                "language" to value.language.name,
                "theme" to value.theme.name,
                "calendar" to calendar,
            )
        } else {
            mapOf(
                "language:$graphId" to value.language.name,
                "theme:$graphId" to value.theme.name,
                "calendar" to calendar,
            )
        }
        store.putStrings(values)
    }

    fun save(value: WorkspaceAppearance) = save(null, value)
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

internal object WorkspaceDesign {
    val gutter = 16.dp
    val touch = 48.dp
    val shape = RoundedCornerShape(12.dp)
    const val revealMillis = 180
}

internal fun workspaceColors(dark: Boolean) = with(journalColors(dark)) {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    // The light Journal accent is for white paper. Use the darker pressed
    // variant for Material actions which can also sit on a tinted surface.
    val action = if (dark) accent else primaryButtonHover
    base.copy(
        background = pageBackground, onBackground = bodyText,
        primary = action, onPrimary = onPrimaryButton, surfaceTint = action,
        secondary = action, onSecondary = onPrimaryButton,
        primaryContainer = buttonActiveFill, onPrimaryContainer = dateCardText,
        secondaryContainer = buttonActiveFill, onSecondaryContainer = dateCardText,
        surface = pageBackground, onSurface = bodyText,
        surfaceVariant = headerTray, onSurfaceVariant = toolsText,
        surfaceContainer = outlineSurface, surfaceContainerLow = actionBarBackground,
        surfaceContainerHigh = headerTray, surfaceContainerHighest = buttonHoverFill,
        surfaceContainerLowest = pageBackground, outline = navIdleText, outlineVariant = divider,
        inverseSurface = if (dark) bodyText else toastBackground,
        inverseOnSurface = if (dark) pageBackground else toastText,
        inversePrimary = if (dark) journalColors(false).primaryButtonHover else toastUndo,
    )
}

@Composable
private fun SettingsGroup(label: Int, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(label), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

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
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WorkspaceHint(stringResource(R.string.workspace_settings_now))
                SettingsGroup(R.string.workspace_language) {
                    for (language in WorkspaceLanguage.entries) FilterChip(
                        selected = language == appearance.language,
                        onClick = { onChange(appearance.copy(language = language)) },
                        label = { Text(stringResource(language.label)) },
                    )
                }
                HorizontalDivider()
                SettingsGroup(R.string.time_report_calendar) {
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
                val locale = LocalConfiguration.current.locales[0]
                val calendar = LocalWorkspaceCalendar.current
                val today = java.time.LocalDate.now()
                Text(remember(calendar, locale, today) { calendar.formatDay(today, locale) },
                    Modifier.fillMaxWidth().background(LocalJournalColors.current.dateCardBackground, WorkspaceDesign.shape)
                        .padding(12.dp), style = MaterialTheme.typography.titleMedium,
                    color = LocalJournalColors.current.dateCardText)
                HorizontalDivider()
                SettingsGroup(R.string.workspace_theme) {
                    for (theme in WorkspaceTheme.entries) FilterChip(
                        selected = theme == appearance.theme,
                        onClick = { onChange(appearance.copy(theme = theme)) },
                        label = { Text(stringResource(theme.label)) },
                    )
                }
                if (onCompactChange != null) {
                    HorizontalDivider()
                    SettingsGroup(R.string.workspace_journal_layout) {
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
                    WorkspaceHint(stringResource(R.string.workspace_per_graph))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = WorkspaceDesign.touch)) {
            Text(stringResource(R.string.close_dialog))
        } },
    )
}
