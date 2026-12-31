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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WorkspacePresentationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun relatedBreadcrumbsAreSeparateSourceBlockActionsAndMirrorInRtl() {
        val direction = mutableStateOf(LayoutDirection.Ltr)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val opened = mutableListOf<Pair<String, String?>>()
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
                MaterialTheme {
                    RelatedAncestorBreadcrumbs(
                        sourcePageId = "source-day",
                        sourceTitle = "Journal day",
                        ancestors = listOf(RelatedAncestor("root", "Root"), RelatedAncestor("parent", "")),
                        onOpenPage = { opened += it to null },
                        onOpenBlock = { page, block -> opened += page to block },
                    )
                }
            }
        }
        val root = compose.onNodeWithText("Root")
        val parent = compose.onNodeWithText(context.getString(R.string.journal_empty_block))
        val day = compose.onNodeWithText("Journal day")
        assertTrue(day.getUnclippedBoundsInRoot().left < root.getUnclippedBoundsInRoot().left)
        assertTrue(root.getUnclippedBoundsInRoot().left < parent.getUnclippedBoundsInRoot().left)
        day.assertHasClickAction().performClick()
        root.assertHasClickAction().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        compose.runOnIdle { direction.value = LayoutDirection.Rtl }
        assertTrue(root.getUnclippedBoundsInRoot().left > parent.getUnclippedBoundsInRoot().left)
        parent.assertHasClickAction().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertEquals(listOf("source-day" to null, "source-day" to "root", "source-day" to "parent"), opened) }
    }

    @Test
    fun rtlDrawerRoutesToPagesAndKeepsSettingsInsideMenu() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val current = mutableStateOf(WorkspaceDestination.Journal)
        var settings = 0
        var template = 0
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    WorkspaceMenu(current.value, { true }, { current.value = it }, { settings++ }, onDailyTemplate = { template++ }) { open ->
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
        compose.onNodeWithTag("workspace-menu-settings").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, settings) }
        compose.onNodeWithText("Open drawer").performClick()
        compose.onNodeWithText(context.getString(R.string.daily_template_title)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, template) }
    }

    @Test
    fun dailyTemplateSettingsPreviewIsReadOnlyAndExplicitSavePersistsDraft() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val original = org.graphdesk.ffi.MobileDailyTemplateConfig(3L, true, "2026-12-31", listOf(
            org.graphdesk.ffi.MobileDailyTemplateNode(1u, null, "Original", null, null),
        ))
        var saved: org.graphdesk.ffi.MobileDailyTemplateConfig? = null
        var closed = 0
        compose.setContent {
            MaterialTheme {
                DailyTemplateSettingsContent(SessionId("test"), { closed++ },
                    read = { GraphResult.Ok(original) },
                    save = { revision, enabled, _, nodes ->
                        assertEquals(3L, revision)
                        val next = original.copy(revision = revision + 1, enabled = enabled, nodes = nodes)
                        saved = next
                        GraphResult.Ok(next)
                    })
            }
        }
        compose.onNodeWithTag("daily-template-settings-screen").assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("Customized")
        compose.onNodeWithText(context.getString(R.string.template_heading_normal)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.template_heading_2)).performClick()
        compose.onNodeWithText(context.getString(R.string.template_icon_none)).performScrollTo().performClick()
        compose.onNodeWithText("📝 ${context.getString(R.string.template_icon_notes)}").performClick()
        compose.onNodeWithText(context.getString(R.string.daily_template_preview)).performClick()
        compose.onNodeWithText("Customized").assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.template_icon_notes)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(null, saved) }
        compose.onNodeWithText(context.getString(R.string.daily_template_save)).performClick()
        compose.runOnIdle {
            assertEquals("Customized", saved?.nodes?.single()?.text)
            assertEquals(4L, saved?.revision)
            assertEquals(org.graphdesk.ffi.MobileBlockPresentation("h2", "notes"), saved?.nodes?.single()?.presentation)
            assertEquals(0, closed)
        }
        compose.onNodeWithText(context.getString(R.string.workspace_back)).performClick()
        compose.runOnIdle { assertEquals(1, closed) }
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

    @Test
    fun drawerListsGraphsAndAppliesSwitchGuardsAndManageAction() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = LocalGraph(GraphId("a"), "Alpha")
        val second = LocalGraph(GraphId("b"), "Beta")
        val canSwitch = mutableStateOf(false)
        var switched: GraphId? = null
        var managed = 0
        var opened = 0
        compose.setContent {
            MaterialTheme {
                WorkspaceMenu(
                    current = WorkspaceDestination.Journal,
                    enabled = { true },
                    onSelect = {},
                    onAppearance = {},
                    graphName = first.displayName,
                    graphs = listOf(first, second),
                    activeGraphId = first.id,
                    canSwitchGraphs = canSwitch.value,
                    onSwitchGraph = { switched = it },
                    onManageGraphs = { managed++ },
                    onMenuOpened = { opened++ },
                ) { open ->
                    androidx.compose.material3.TextButton(onClick = open) {
                        androidx.compose.material3.Text("Open drawer")
                    }
                }
            }
        }
        compose.onNodeWithText("Open drawer").performClick()
        compose.runOnIdle { assertEquals(1, opened) }
        compose.onNodeWithContentDescription(context.getString(R.string.current_graph, "\u2068${first.displayName}\u2069"))
            .performScrollTo().assertIsDisplayed().assertIsSelected()
        compose.onNodeWithContentDescription(context.getString(R.string.open_named_graph, "\u2068${second.displayName}\u2069"))
            .performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { canSwitch.value = true }
        compose.onNodeWithContentDescription(context.getString(R.string.open_named_graph, "\u2068${second.displayName}\u2069"))
            .performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(second.id, switched) }
        compose.onNodeWithText("Open drawer").performClick()
        compose.onNodeWithTag("workspace-menu-graphs").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, managed) }
    }

    @Test
    fun workspaceSkeletonAnnouncesLoadingAndReservesItsRowSpace() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            MaterialTheme {
                WorkspaceSkeleton(rows = 4, rowHeight = 56.dp, spacing = 6.dp)
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.workspace_loading))
            .assertExists()
            .assertHeightIsAtLeast((56 * 4 + 6 * 3).dp)
    }

    @Test
    fun journalToolsAreIconOnlyWithAccessibleNamesAndTouchTargets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            MaterialTheme {
                JournalTools(JournalFilter(), JournalSettings(), onCalendar = {}, dayNavigationEnabled = true, onPreviousDay = {}, onNextDay = {}, onFilter = {}, onSettings = {})
            }
        }
        compose.onNodeWithText(context.getString(R.string.journal_calendar)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.journal_today)).assertDoesNotExist()
        for (label in listOf(
            R.string.journal_previous_day,
            R.string.journal_next_day,
            R.string.journal_calendar,
            R.string.journal_filters,
            R.string.journal_settings,
        )) {
            compose.onNodeWithContentDescription(context.getString(label))
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun journalSettingsMenuUpdatesIndependentChoices() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = mutableStateOf(JournalSettings())
        compose.setContent {
            MaterialTheme {
                JournalTools(JournalFilter(), settings.value, onCalendar = {}, dayNavigationEnabled = true, onPreviousDay = {}, onNextDay = {}, onFilter = {}, onSettings = { settings.value = it })
            }
        }
        fun open() = compose.onNodeWithContentDescription(context.getString(R.string.journal_settings)).performClick()
        open()
        compose.onNodeWithText(context.getString(R.string.journal_day_by_day)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.journal_continuous)).performClick()
        open()
        compose.onNodeWithText(context.getString(R.string.journal_continuous)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.journal_day_by_day)).performClick()
        open()
        compose.onNodeWithText(context.getString(R.string.journal_day_by_day)).assertIsSelected()
        compose.runOnIdle {
            assertEquals(JournalSettings(), settings.value)
            assertEquals(JournalScrollMode.DayByDay, settings.value.scrollMode)
        }
        compose.onNodeWithText(context.getString(R.string.journal_continuous)).performClick()
        open()
        compose.onNodeWithText(context.getString(R.string.journal_continuous)).assertIsSelected()
        compose.onAllNodesWithText(context.getString(R.string.journal_show_scheduled_habits)).assertCountEquals(1)
        compose.onNodeWithText(context.getString(R.string.journal_show_scheduled_habits)).performClick()
        open()
        compose.onNodeWithText(context.getString(R.string.journal_show_scheduled_habits)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.journal_show_tracked)).performClick()
        compose.runOnIdle {
            assertEquals(
                JournalSettings(continuous = true, trackedTime = false, scheduledHabits = true),
                settings.value,
            )
        }
    }

    @Test
    fun compactControlLivesInJournalSettingsMenuAndCanBeHiddenWithoutCallback() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val compact = mutableStateOf(false)
        val withCompact = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                val applyCompact: (Boolean) -> Unit = { compact.value = it }
                JournalTools(
                    JournalFilter(), JournalSettings(),
                    onCalendar = {}, dayNavigationEnabled = true, onPreviousDay = {}, onNextDay = {}, onFilter = {}, onSettings = {},
                    compact = compact.value,
                    onCompactChange = if (withCompact.value) applyCompact else null,
                )
            }
        }
        fun openSettings() = compose.onNodeWithContentDescription(context.getString(R.string.journal_settings)).performClick()
        openSettings()
        compose.onNodeWithText(context.getString(R.string.journal_outline)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.journal_compact)).assertIsNotSelected().performClick()
        compose.runOnIdle { assertEquals(true, compact.value) }

        openSettings()
        compose.onNodeWithText(context.getString(R.string.journal_compact)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.journal_outline)).assertIsNotSelected().performClick()
        compose.runOnIdle { assertEquals(false, compact.value) }

        openSettings()
        compose.onNodeWithText(context.getString(R.string.journal_outline)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.journal_show_related)).assertExists()
        compose.runOnIdle { withCompact.value = false }
        compose.onNodeWithText(context.getString(R.string.journal_show_related)).assertExists()
        compose.onAllNodesWithText(context.getString(R.string.journal_outline)).assertCountEquals(0)
        compose.onAllNodesWithText(context.getString(R.string.journal_compact)).assertCountEquals(0)
    }

    @Test
    fun appearanceDialogNoLongerOwnsJournalCompactLayout() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            MaterialTheme {
                WorkspaceAppearanceDialog(WorkspaceAppearance(), onChange = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText(context.getString(R.string.workspace_language)).assertExists()
        compose.onAllNodesWithText(context.getString(R.string.workspace_journal_layout)).assertCountEquals(0)
        compose.onAllNodesWithText(context.getString(R.string.journal_outline)).assertCountEquals(0)
        compose.onAllNodesWithText(context.getString(R.string.journal_compact)).assertCountEquals(0)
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
                                filter = JournalFilter(hideCompleted = hidden.value),
                                settings = JournalSettings(),
                                onCalendar = {}, dayNavigationEnabled = true, onPreviousDay = {}, onNextDay = {},
                                onFilter = { hidden.value = it.hideCompleted },
                                onSettings = {},
                            )
                            JournalTextBox(draft.value, { draft.value = it }, Modifier.fillMaxWidth(), name, onNext = {})
                            ActivityLine(name, false) {
                                TimerAction(R.string.time_end, name, true, { now++ }, { pickers++ }, activityId = "presentation-fixture")
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("date-card:$day").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        val edit = compose.onNode(hasSetTextAction())
        edit.performClick().performTextInput("گزارش GraphDesk")
        val filters = compose.onNodeWithContentDescription(context.getString(R.string.journal_filters))
        filters.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        // Show completed is initially selected (hideCompleted == false).
        val showCompleted = compose.onNodeWithText(context.getString(R.string.journal_show_completed))
        showCompleted.assertIsSelected().performClick()
        compose.runOnIdle { assertEquals(true, hidden.value) }
        edit.assertIsFocused().assertTextContains("گزارش GraphDesk")
        filters.performClick()
        showCompleted.assertIsNotSelected().performClick()
        edit.assertIsFocused().assertTextContains("گزارش GraphDesk")
        compose.onNodeWithContentDescription(context.getString(R.string.time_choose_end_named, name.timePart()))
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle {
            assertEquals(1, dates)
            assertEquals(false, hidden.value)
            assertEquals(1, pickers)
            assertEquals(0, now)
        }
    }
}
