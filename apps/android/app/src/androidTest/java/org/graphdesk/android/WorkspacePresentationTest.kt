package org.graphdesk.android

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WorkspacePresentationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun rtlDrawerRoutesToPagesAndKeepsSettingsInsideMenu() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val current = mutableStateOf(WorkspaceDestination.Journal)
        var settings = 0
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    WorkspaceMenu(current.value, { true }, { current.value = it }, { settings++ }) { open ->
                        androidx.compose.material3.TextButton(onClick = open) {
                            androidx.compose.material3.Text("Open drawer")
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Open drawer").performClick()
        compose.onNodeWithText(context.getString(R.string.workspace_pages)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(WorkspaceDestination.Pages, current.value) }
        compose.onNodeWithText("Open drawer").performClick()
        compose.onNodeWithText(context.getString(R.string.workspace_appearance)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, settings) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun emptyLineConsumesOneRemovalPerPhysicalKeyAndRespectsProtection() {
        val removable = mutableStateOf(true)
        var removals = 0
        compose.setContent {
            MaterialTheme {
                JournalTextBox(TextFieldValue(""), {}, Modifier.fillMaxWidth(), "Empty row",
                    canRemoveEmpty = removable.value, onRemoveEmpty = { removals++ }, onNext = {})
            }
        }
        val field = compose.onNode(hasSetTextAction())
        field.performClick().performKeyInput { pressKey(Key.Backspace) }
        compose.runOnIdle { assertEquals(1, removals) }
        field.performKeyInput { pressKey(Key.Delete) }
        compose.runOnIdle {
            assertEquals(2, removals)
            removable.value = false
        }
        field.performKeyInput { pressKey(Key.Backspace); pressKey(Key.Delete) }
        compose.runOnIdle { assertEquals(2, removals) }
    }

    @Test
    fun compactShellExposesSelectedTabAndRespectsNavigationGuards() {
        val active = mutableStateOf(WorkspaceDestination.Journal)
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            MaterialTheme {
                Surface(Modifier.width(320.dp)) {
                    Column {
                        WorkspaceNavigation(active.value, enabled = { it != WorkspaceDestination.Time }) { active.value = it }
                    }
                }
            }
        }
        fun tab(section: WorkspaceDestination) = compose.onNodeWithText(context.getString(section.label))
        tab(WorkspaceDestination.Journal).assertIsSelected()
        tab(WorkspaceDestination.Time).assertIsNotEnabled()
        tab(WorkspaceDestination.Pages).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        tab(WorkspaceDestination.Pages).assertIsSelected()
        tab(WorkspaceDestination.Journal).assertIsNotSelected()
    }

    @Test fun englishLight() = verify(Locale.US, WorkspaceCalendar.Gregorian, false, 1f)
    @Test fun persianDarkLargeText() = verify(Locale.forLanguageTag("fa-IR"), WorkspaceCalendar.Persian, true, 1.6f)

    @Test
    fun largePersianCalendarKeepsTodaySelectableAndFutureDatesDisabledForTimers() {
        val today = LocalDate.of(2025, 3, 21)
        val calendar = WorkspaceCalendar.Persian
        val app = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag("fa-IR")) }
        val context = app.createConfigurationContext(config)
        var picked: LocalDate? = null
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context, LocalConfiguration provides config,
                LocalResources provides context.resources, LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(LocalDensity.current.density, 2f),
                LocalWorkspaceCalendar provides calendar,
            ) {
                MaterialTheme(colorScheme = workspaceColors(true), typography = workspaceTypography) {
                    JournalDayPicker(today, today, { picked = it }, {}, latestDate = today)
                }
            }
        }
        fun dayNode(day: LocalDate) = compose.onNodeWithContentDescription(calendar.formatDay(day, config.locales[0]))
        dayNode(today.plusDays(1)).assertIsNotEnabled()
        dayNode(today).assertIsSelected().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertEquals(today, picked) }
    }

    private fun verify(locale: Locale, calendar: WorkspaceCalendar, dark: Boolean, scale: Float) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(app.resources.configuration).apply { setLocale(locale) }
        val context = app.createConfigurationContext(config)
        val day = calendar.formatDay(LocalDate.of(2025, 3, 21), locale)
        val name = "GraphDesk شرکت"
        val draft = mutableStateOf(TextFieldValue())
        val hidden = mutableStateOf(false)
        var dates = 0
        var pickers = 0
        var now = 0
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context, LocalConfiguration provides config,
                LocalResources provides context.resources,
                LocalLayoutDirection provides if (locale.language == "fa") LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalDensity provides Density(LocalDensity.current.density, scale),
                LocalWorkspaceCalendar provides calendar,
            ) {
                MaterialTheme(colorScheme = workspaceColors(dark), typography = workspaceTypography) {
                    Surface(Modifier.width(320.dp)) {
                        Column {
                            JournalDayHeading(day, true, hidden.value, { dates++ }, { hidden.value = !hidden.value }, onToday = {})
                            JournalTools(
                                hidden = hidden.value,
                                onToday = {},
                                onCalendar = {},
                                onToggleCompleted = { hidden.value = !hidden.value },
                            )
                            JournalTextBox(draft.value, { draft.value = it }, Modifier.fillMaxWidth(), name, onNext = {})
                            ActivityLine(name, false) {
                                TimerAction(R.string.time_end, name, true, { now++ }, { pickers++ })
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("date-card:$day").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        val edit = compose.onNode(hasSetTextAction())
        edit.performClick().performTextInput("گزارش GraphDesk")
        compose.onNodeWithContentDescription(context.getString(R.string.journal_task_filter_hide_completed))
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.journal_show_completed)).performClick()
        edit.assertIsFocused().assertTextContains("گزارش GraphDesk")
        compose.onNodeWithContentDescription(context.getString(R.string.time_choose_end_named, name))
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle {
            assertEquals(1, dates)
            assertEquals(false, hidden.value)
            assertEquals(1, pickers)
            assertEquals(0, now)
        }
    }
}
