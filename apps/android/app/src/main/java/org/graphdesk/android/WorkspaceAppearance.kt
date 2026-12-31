package org.graphdesk.android

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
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
    // Material actions also appear as small text on the full Olive tint.
    val action = if (dark) accent else primaryButtonHover
    val danger = if (dark) androidx.compose.ui.graphics.Color(0xFFEFA993) else androidx.compose.ui.graphics.Color(0xFF994936)
    base.copy(
        background = pageBackground, onBackground = bodyText,
        primary = action, onPrimary = onPrimaryButton, surfaceTint = action,
        secondary = action, onSecondary = onPrimaryButton,
        tertiary = durationText, onTertiary = onPrimaryButton,
        primaryContainer = navSelectedSurface, onPrimaryContainer = bodyText,
        secondaryContainer = navSelectedSurface, onSecondaryContainer = bodyText,
        tertiaryContainer = durationBackground, onTertiaryContainer = durationText,
        error = danger, onError = onPrimaryButton,
        errorContainer = if (dark) androidx.compose.ui.graphics.Color(0xFF482B24) else androidx.compose.ui.graphics.Color(0xFFF9E5DF),
        onErrorContainer = danger,
        surface = pageBackground, onSurface = bodyText,
        surfaceVariant = headerTray, onSurfaceVariant = toolsText,
        surfaceDim = headerTray, surfaceBright = if (dark) buttonHoverFill else outlineSurface,
        surfaceContainer = outlineSurface, surfaceContainerLow = actionBarBackground,
        surfaceContainerHigh = headerTray, surfaceContainerHighest = buttonHoverFill,
        surfaceContainerLowest = pageBackground, outline = inputBorder, outlineVariant = divider,
        inverseSurface = toastBackground, inverseOnSurface = toastText, inversePrimary = toastUndo,
    )
}

@Composable
internal fun WorkspacePageBar(title: Int, onBack: () -> Unit, backEnabled: Boolean = true) {
    val palette = LocalJournalColors.current
    Row(Modifier.fillMaxWidth().background(palette.outlineSurface)
        .padding(start = 4.dp, end = WorkspaceDesign.gutter, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onBack, enabled = backEnabled,
            modifier = Modifier.heightIn(min = WorkspaceDesign.touch).testTag("workspace-back")) {
            Text(stringResource(R.string.workspace_back))
        }
        Text(stringResource(title), Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge)
    }
    HorizontalDivider(color = palette.divider)
}

@Composable
private fun SettingsHeading(label: Int) {
    Text(stringResource(label), Modifier.padding(top = 16.dp, bottom = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun SettingsChoices(label: Int, content: @Composable () -> Unit) {
    Text(stringResource(label), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge,
        color = LocalJournalColors.current.toolsText)
    FlowRow(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        content()
    }
}

@Composable
private fun SettingsChoice(label: Int, selected: Boolean, tag: String, onSelect: () -> Unit) {
    val palette = LocalJournalColors.current
    val text = stringResource(label)
    val color = if (selected) MaterialTheme.colorScheme.primary else palette.bodyText
    Row(Modifier.testTag(tag).clip(WorkspaceDesign.shape)
        .background(if (selected) palette.buttonActiveFill else palette.headerTray)
        .selectable(selected, role = Role.RadioButton, onClick = onSelect)
        .sizeIn(minWidth = WorkspaceDesign.touch, minHeight = WorkspaceDesign.touch)
        .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (selected) Icon(painterResource(R.drawable.journal_ok), null, Modifier.size(16.dp), tint = color)
        Text(text, style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content)
            .forUserContent(text), color = color, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun AppearanceControls(
    appearance: WorkspaceAppearance,
    onChange: (WorkspaceAppearance) -> Unit,
    jalaliLabel: Int = R.string.workspace_jalali,
) {
    SettingsChoices(R.string.workspace_theme) {
        for (theme in WorkspaceTheme.entries) {
            SettingsChoice(theme.label, theme == appearance.theme, "settings-theme-${theme.name}") {
                onChange(appearance.copy(theme = theme))
            }
        }
    }
    SettingsChoices(R.string.workspace_language) {
        for (language in WorkspaceLanguage.entries) {
            SettingsChoice(language.label, language == appearance.language, "settings-language-${language.name}") {
                onChange(appearance.copy(language = language))
            }
        }
    }
    SettingsChoices(R.string.time_report_calendar) {
        SettingsChoice(R.string.workspace_calendar_language, appearance.calendar == null, "settings-calendar-auto") {
            onChange(appearance.copy(calendar = null))
        }
        for (calendar in WorkspaceCalendar.entries) {
            val label = if (calendar == WorkspaceCalendar.Persian) jalaliLabel else calendar.label
            SettingsChoice(label, calendar == appearance.calendar, "settings-calendar-${calendar.name}") {
                onChange(appearance.copy(calendar = calendar))
            }
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    val calendar = LocalWorkspaceCalendar.current
    val today = java.time.LocalDate.now()
    val date = remember(calendar, locale, today) { calendar.formatDay(today, locale) }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(painterResource(R.drawable.workspace_calendar), null, Modifier.size(20.dp),
            tint = LocalJournalColors.current.accent)
        Column(Modifier.weight(1f)) {
            Text("\u2068$date\u2069", Modifier.testTag("settings-date"),
                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content).forUserContent(date))
            WorkspaceHint(stringResource(R.string.workspace_all_graphs))
        }
    }
}

@Composable
internal fun WorkspaceSettingSwitch(
    label: Int, value: Boolean, tag: String, enabled: Boolean = true, onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth().testTag(tag)
        .toggleable(value = value, enabled = enabled, role = Role.Switch, onValueChange = onChange)
        .heightIn(min = WorkspaceDesign.touch).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = value, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
private fun SettingsLink(label: Int, icon: Int, tag: String, hint: String?, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().testTag(tag).clickable(role = Role.Button, onClick = onOpen)
        .heightIn(min = WorkspaceDesign.touch).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = LocalJournalColors.current.accent)
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
            if (hint != null) WorkspaceHint(hint)
        }
    }
}

@Composable
internal fun WorkspaceSettingsScreen(
    graphId: String,
    graphName: String?,
    appearance: WorkspaceAppearance,
    onAppearanceChange: (WorkspaceAppearance) -> Unit,
    compact: Boolean,
    onCompactChange: (Boolean) -> Unit,
    onDisplaySettings: (() -> Unit)?,
    onDailyTemplate: () -> Unit,
    onManageGraphs: () -> Unit,
    onBack: () -> Unit,
    canUpdate: () -> Boolean,
) {
    val context = LocalContext.current.applicationContext
    val preferences = remember(context) { JournalPreferences(context) }
    var journal by remember(graphId, preferences) { mutableStateOf(preferences.read(graphId)) }
    val palette = LocalJournalColors.current
    Column(Modifier.fillMaxSize().testTag("workspace-settings")) {
        WorkspacePageBar(R.string.workspace_settings, onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = WorkspaceDesign.gutter).padding(bottom = 24.dp)) {
            if (graphName != null) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(painterResource(R.drawable.workspace_graph), null, Modifier.size(20.dp), tint = palette.accent)
                    Text(graphName, Modifier.weight(1f), maxLines = 2,
                        overflow = TextOverflow.Ellipsis, style = journalBrandTextStyle().forUserContent(graphName))
                }
            }
            SettingsHeading(R.string.workspace_appearance)
            WorkspaceHint(stringResource(R.string.workspace_graph_appearance))
            AppearanceControls(appearance, onAppearanceChange)
            HorizontalDivider(color = palette.divider)
            SettingsHeading(R.string.workspace_writing)
            Text(stringResource(R.string.workspace_font_device), style = journalBlockTextStyle())
            if (onDisplaySettings != null) {
                TextButton(onClick = onDisplaySettings,
                    modifier = Modifier.heightIn(min = WorkspaceDesign.touch).testTag("settings-display")) {
                    Text(stringResource(R.string.workspace_display_settings))
                }
            }
            WorkspaceSettingSwitch(R.string.workspace_compact_spacing, compact, "settings-compact",
                onChange = onCompactChange)
            HorizontalDivider(color = palette.divider)
            SettingsHeading(R.string.journal_settings)
            WorkspaceHint(stringResource(R.string.workspace_per_graph))
            SettingsChoices(R.string.workspace_journal_layout) {
                for (continuous in listOf(true, false)) {
                    SettingsChoice(if (continuous) R.string.journal_continuous else R.string.journal_day_by_day,
                        journal.continuous == continuous, if (continuous) "settings-continuous" else "settings-day") {
                        if (canUpdate()) {
                            journal = journal.copy(continuous = continuous)
                            preferences.save(graphId, journal)
                        }
                    }
                }
            }
            WorkspaceSettingSwitch(R.string.journal_show_related, journal.relatedPages, "settings-related") {
                if (canUpdate()) {
                    journal = journal.copy(relatedPages = it)
                    preferences.save(graphId, journal)
                }
            }
            WorkspaceSettingSwitch(R.string.journal_show_tracked, journal.trackedTime, "settings-tracked") {
                if (canUpdate()) {
                    journal = journal.copy(trackedTime = it)
                    preferences.save(graphId, journal)
                }
            }
            WorkspaceSettingSwitch(R.string.journal_show_scheduled_habits, journal.scheduledHabits, "settings-scheduled") {
                if (canUpdate()) {
                    journal = journal.copy(scheduledHabits = it)
                    preferences.save(graphId, journal)
                }
            }
            SettingsLink(R.string.daily_template_title, R.drawable.workspace_journal, "settings-template",
                stringResource(R.string.workspace_template_hint), onDailyTemplate)
            HorizontalDivider(color = palette.divider)
            SettingsLink(R.string.workspace_manage_graphs, R.drawable.workspace_graph, "settings-graphs",
                null, onManageGraphs)
        }
    }
}

/** Global defaults for the library when there is no active graph. */
@Composable
internal fun WorkspaceAppearanceDialog(
    appearance: WorkspaceAppearance,
    onChange: (WorkspaceAppearance) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        icon = { Icon(painterResource(R.drawable.workspace_settings), null, Modifier.size(24.dp)) },
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.workspace_appearance)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                WorkspaceHint(stringResource(R.string.workspace_settings_now))
                AppearanceControls(appearance, onChange, jalaliLabel = R.string.time_report_persian)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = WorkspaceDesign.touch)) {
            Text(stringResource(R.string.close_dialog))
        } },
    )
}
