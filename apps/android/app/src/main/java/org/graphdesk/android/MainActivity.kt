package org.graphdesk.android

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(this)[NoteViewModel::class.java]
        val preferences = WorkspaceAppearancePreferences(applicationContext)
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val tracking by model.timeTracking.state.collectAsStateWithLifecycle()
            val activeGraphId = (state as? NoteScreenState.Available)?.editor?.note?.graphId?.value
            var appearance by remember(activeGraphId) { mutableStateOf(preferences.read(activeGraphId)) }
            val systemDark = isSystemInDarkTheme()
            val dark = when (appearance.theme) {
                WorkspaceTheme.System -> systemDark
                WorkspaceTheme.Light -> false
                WorkspaceTheme.Dark -> true
            }
            val context = LocalContext.current
            val configuration = LocalConfiguration.current
            val localConfiguration = remember(configuration, appearance.language) {
                val tag = appearance.language.tag
                if (tag == null) configuration else Configuration(configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
            }
            val localContext = remember(context, localConfiguration, appearance.language) {
                if (appearance.language.tag == null) context else context.createConfigurationContext(localConfiguration)
            }
            val direction = if (localConfiguration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL)
                LayoutDirection.Rtl else LayoutDirection.Ltr
            val persianUi = localConfiguration.locales[0].language == "fa"
            val appContext = context.applicationContext
            val compactPreferences = remember(appContext) { JournalCompactPreferences(appContext) }
            var journalCompact by remember(activeGraphId) {
                mutableStateOf(activeGraphId?.let(compactPreferences::read) ?: false)
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            CompositionLocalProvider(
                LocalContext provides localContext,
                LocalConfiguration provides localConfiguration,
                LocalLayoutDirection provides direction,
                LocalWorkspaceCalendar provides workspaceCalendar(appearance.calendar, localConfiguration.locales[0]),
                LocalJournalColors provides journalColors(dark),
                LocalPersianUi provides persianUi,
            ) {
                MaterialTheme(colorScheme = workspaceColors(dark), typography = workspaceTypographyFor(persianUi)) {
                    val journalPalette = journalColors(dark)
                    val available = state as? NoteScreenState.Available
                    val editor = available?.editor
                    if (available == null || editor == null) {
                        Surface(Modifier.fillMaxSize(), color = journalPalette.pageBackground, contentColor = journalPalette.bodyText) {
                            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                                Notes(state, model)
                                if (available != null && !available.editorFrozen) {
                                    var showAppearance by rememberSaveable { mutableStateOf(false) }
                                    IconButton(onClick = { showAppearance = true }, modifier = Modifier.align(Alignment.TopEnd)) {
                                        Icon(painterResource(R.drawable.workspace_settings), stringResource(R.string.workspace_appearance))
                                    }
                                    if (showAppearance) WorkspaceAppearanceDialog(
                                        appearance,
                                        onChange = {
                                            appearance = it
                                            preferences.save(null, it)
                                        },
                                        onDismiss = { showAppearance = false },
                                    )
                                }
                            }
                        }
                    } else key(editor.key.sessionId.value, editor.note.graphId.value) {
                        val display = remember { Intent(Settings.ACTION_DISPLAY_SETTINGS) }
                        var displayAvailable by remember { mutableStateOf(display.resolveActivity(packageManager) != null) }
                        GraphWorkspace(
                            available, editor, tracking, model,
                            compact = journalCompact,
                            onCompactChange = { value ->
                                journalCompact = value
                                compactPreferences.save(editor.note.graphId.value, value)
                            },
                            appearance = appearance,
                            onAppearanceChange = {
                                appearance = it
                                preferences.save(editor.note.graphId.value, it)
                            },
                            onDisplaySettings = if (displayAvailable) ({
                                try {
                                    startActivity(display)
                                } catch (_: ActivityNotFoundException) {
                                    displayAvailable = false
                                } catch (_: SecurityException) {
                                    displayAvailable = false
                                }
                            }) else null,
                        )
                    }
                }
            }
        }
    }
}

internal enum class WorkspaceDestination(val label: Int, val icon: Int) {
    Journal(R.string.journal, R.drawable.workspace_journal),
    Pages(R.string.workspace_pages, R.drawable.workspace_pages),
    Tasks(R.string.tasks_title, R.drawable.workspace_check),
    Habits(R.string.habits_title, R.drawable.workspace_habits),
    Time(R.string.nav_time, R.drawable.workspace_time),
}

internal sealed interface WorkspaceScreen {
    val order: Int
    val animates: Boolean get() = false

    data object Journal : WorkspaceScreen {
        override val order: Int get() = 0
        override val animates: Boolean get() = true
    }

    data object Pages : WorkspaceScreen {
        override val order: Int get() = 1
        override val animates: Boolean get() = true
    }

    data object Tasks : WorkspaceScreen {
        override val order: Int get() = 2
        override val animates: Boolean get() = true
    }

    data object Habits : WorkspaceScreen {
        override val order: Int get() = 3
        override val animates: Boolean get() = true
    }

    data object Time : WorkspaceScreen {
        override val order: Int get() = 4
        override val animates: Boolean get() = true
    }

    /** A pushed ordinary page; opening/closing keeps the existing instant swap. */
    data class Page(val depth: Int, val id: String) : WorkspaceScreen {
        override val order: Int get() = 0
    }

    /** The foundation note shown inside the Pages destination. */
    data class LegacyNote(val page: String) : WorkspaceScreen {
        override val order: Int get() = 0
    }
}

/**
 * Physical horizontal direction for a main-destination slide: +1 enters from
 * the right, -1 from the left. Page and legacy screens never slide.
 */
internal fun workspaceSlideDirection(from: WorkspaceScreen, to: WorkspaceScreen, rtl: Boolean): Int? {
    if (!from.animates || !to.animates || from.order == to.order) return null
    val logical = if (to.order > from.order) 1 else -1
    return if (rtl) -logical else logical
}

private enum class WorkspacePanel { Settings, SettingsTemplate, JournalTemplate, SettingsGraphs, Graphs }

private fun JournalBlockEditState?.readyForSettings(session: SessionId): Boolean =
    this != null && this.session == session && !blocksGraphChange && !historyControls().busy

private fun JournalSession?.readyForSettings(session: SessionId): Boolean =
    this != null && this.session == session && ready && !blocksGraphChange && work == null && recoveryProblem == null

@Composable
internal fun GraphWorkspace(
    state: NoteScreenState.Available,
    editor: NoteEditor,
    tracking: TimeTrackingState?,
    model: NoteViewModel,
    compact: Boolean,
    onCompactChange: (Boolean) -> Unit,
    appearance: WorkspaceAppearance,
    onAppearanceChange: (WorkspaceAppearance) -> Unit,
    onDisplaySettings: (() -> Unit)?,
) {
    val session = editor.key.sessionId
    LaunchedEffect(session) {
        model.journal.enter(session, editor.note.graphId)
        model.journalEdits.enter(session)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { model.journalEdits.flush(session) }
    val focusManager = LocalFocusManager.current
    val exitEdit = {
        focusManager.clearFocus()
        model.journalEdits.leaveLine(session)
        model.journalEdits.exit(session)
    }
    val palette = LocalJournalColors.current
    val configuration = LocalConfiguration.current
    val route = tracking?.takeIf { it.key.session == session }
    val graph = state.graphs.firstOrNull { it.id == editor.note.graphId }
    val canBrowseGraphs = state.canChangeGraph && route?.canLeave != false && route?.sessionProblem == null
    var panel by rememberSaveable(session.value, editor.note.graphId.value) { mutableStateOf<WorkspacePanel?>(null) }
    val selection = remember(session, panel) { QuickGraphSelection() }
    val quickOpen by remember(selection) { derivedStateOf { selection.pointer != null } }
    // Project eligibility only. Text and caret updates must not recompose the shell.
    val editsReady by remember(model, session) {
        model.journalEdits.state.map { it.readyForSettings(session) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    val journalReady by remember(model, session) {
        model.journal.state.map { it.readyForSettings(session) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    val templatesReady by remember(model, session) {
        model.templateInputs.pending.map { days ->
            days.values.none { it.blocksSwitch || it.busy }
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    val habitWrite by model.habits.write.collectAsStateWithLifecycle()
    val canSwitch = canBrowseGraphs && editsReady && journalReady && templatesReady && habitWrite?.session != session
    var headerHeight by remember { mutableStateOf(0.dp) }
    var home by rememberSaveable { mutableStateOf(WorkspaceDestination.Journal) }
    var pageStack by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var pendingBlock by rememberSaveable { mutableStateOf<String?>(null) }
    val screens = rememberSaveableStateHolder()
    fun pageKey(depth: Int) = "outline:$depth:${pageStack[depth - 1]}"
    val currentPage = pageStack.lastOrNull()
    val destination = when {
        route != null -> WorkspaceDestination.Time
        currentPage != null -> WorkspaceDestination.Pages
        else -> home
    }
    val editingLegacyNote = route == null && currentPage == editor.note.pageId
    val canLeavePage = !editingLegacyNote || state.canChangeGraph
    val screen: WorkspaceScreen = when {
        route != null -> WorkspaceScreen.Time
        editingLegacyNote -> WorkspaceScreen.LegacyNote(editor.note.pageId)
        currentPage != null -> WorkspaceScreen.Page(pageStack.size, currentPage)
        home == WorkspaceDestination.Pages -> WorkspaceScreen.Pages
        home == WorkspaceDestination.Tasks -> WorkspaceScreen.Tasks
        home == WorkspaceDestination.Habits -> WorkspaceScreen.Habits
        else -> WorkspaceScreen.Journal
    }
    var lastTime by remember(session) { mutableStateOf<TimeTrackingState?>(null) }
    SideEffect { if (route != null) lastTime = route }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val keyboardOpen by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val writing = route == null && !editingLegacyNote &&
        (home == WorkspaceDestination.Journal || home == WorkspaceDestination.Tasks || currentPage != null)
    val openPage: (String) -> Unit = { id ->
        pendingBlock = null
        if (id != currentPage) {
            exitEdit()
            pageStack = ArrayList(pageStack + id)
        }
    }
    val openBlock: (String, String) -> Unit = { pageId, blockId ->
        pendingBlock = blockId
        if (pageId != currentPage) {
            exitEdit()
            pageStack = ArrayList(pageStack + pageId)
        }
    }
    val closePage: () -> Unit = {
        if (panel == null && canLeavePage && !state.editorFrozen && pageStack.isNotEmpty()) {
            exitEdit()
            pendingBlock = null
            screens.removeState(pageKey(pageStack.size))
            pageStack = ArrayList(pageStack.dropLast(1))
        }
    }
    BackHandler(enabled = panel == null && route == null && currentPage != null, onBack = closePage)
    // Keep detail and report state during a Settings visit, but drop it on a real tab exit.
    LaunchedEffect(screen) {
        if (screen != WorkspaceScreen.Time) screens.removeState("time")
        if (screen != WorkspaceScreen.Habits) screens.removeState("habits")
    }
    val metrics = journalMetrics(configuration.screenWidthDp, compact)
    val journalHistory by remember(model, session) {
        model.journalEdits.historyState(session)
    }.collectAsStateWithLifecycle(null)

    val enabled: (WorkspaceDestination) -> Boolean = { item ->
        canLeavePage && (route?.canLeave != false || item == WorkspaceDestination.Time) && !state.editorFrozen
    }
    val select: (WorkspaceDestination) -> Unit = { item ->
        if (panel == null && enabled(item) && model.timeTracking.state.value?.key == route?.key) {
            exitEdit()
            if (item == WorkspaceDestination.Time) {
                if (route == null) model.openTimeTracking(editor.key)
            } else {
                if (route != null) model.closeTimeTracking(route.key, null)
                if (model.timeTracking.state.value == null) {
                    pendingBlock = null
                    for (depth in 1..pageStack.size) screens.removeState(pageKey(depth))
                    pageStack = arrayListOf()
                    home = item
                }
            }
        }
    }
    // Recheck the live owners on activation, including clicks from a previous frame.
    fun currentWorkspace(): Boolean {
        val live = model.state.value as? NoteScreenState.Available ?: return false
        val currentEditor = live.editor ?: return false
        val time = model.timeTracking.state.value
        return currentEditor.key == editor.key && currentEditor.note.graphId == editor.note.graphId &&
            live.canChangeGraph && time?.key == route?.key && time?.canLeave != false && time?.sessionProblem == null
    }
    fun canDepart(): Boolean {
        return currentWorkspace() && model.journalEdits.state.value.readyForSettings(session) &&
            model.journal.state.value.readyForSettings(session) &&
            !model.templateInputs.blocksSwitch && model.templateInputs.pending.value.values.none { it.busy || it.blocksSwitch } &&
            model.newPage.value?.session != session && model.habits.write.value?.session != session
    }
    fun finishForNavigation(): Boolean {
        if (!canDepart()) return false
        exitEdit()
        model.journalEdits.flush(session)
        return canDepart()
    }
    fun openPanel(target: WorkspacePanel) {
        if (panel == null && (!quickOpen || target == WorkspacePanel.Graphs) && finishForNavigation()) panel = target
    }
    val currentPanel = panel
    fun changeGraph(action: () -> Unit) {
        if (panel != currentPanel || !canSwitch || !finishForNavigation() ||
            model.journal.blocksGraphChange(editor.note.graphId)) return
        action()
        if ((model.state.value as? NoteScreenState.Available)?.changingGraph == true) {
            panel = null
            screens.removeState("settings")
        }
    }
    val switchGraph: (GraphId) -> Unit = { target ->
        if (target != editor.note.graphId && state.graphs.any { it.id == target }) {
            changeGraph { model.openGraph(target) }
        }
    }
    val openSettings = { openPanel(WorkspacePanel.Settings) }
    val openDailyTemplate: (() -> Unit)? = if (canSwitch && route == null) ({
        openPanel(WorkspacePanel.JournalTemplate)
    }) else null
    if (currentPanel != null) {
        val back = {
            if (panel == currentPanel) {
                focusManager.clearFocus()
                panel = when (currentPanel) {
                    WorkspacePanel.SettingsTemplate, WorkspacePanel.SettingsGraphs -> WorkspacePanel.Settings
                    else -> null
                }
                if (panel == null) screens.removeState("settings")
            }
        }
        // The template owns Back, including while saving or confirming a dirty draft.
        val template = currentPanel == WorkspacePanel.SettingsTemplate || currentPanel == WorkspacePanel.JournalTemplate
        BackHandler(enabled = !template, onBack = back)
        Surface(Modifier.fillMaxSize(), color = palette.pageBackground, contentColor = palette.bodyText) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                val page = Modifier.widthIn(max = 784.dp).fillMaxSize()
                when (currentPanel) {
                    WorkspacePanel.Settings -> screens.SaveableStateProvider("settings") {
                        val canUpdate = { panel == WorkspacePanel.Settings && currentWorkspace() }
                        Box(page) {
                            WorkspaceSettingsScreen(
                                graphId = editor.note.graphId.value,
                                graphName = graph?.displayName,
                                appearance = appearance,
                                onAppearanceChange = { if (canUpdate()) onAppearanceChange(it) },
                                compact = compact,
                                onCompactChange = { if (canUpdate()) onCompactChange(it) },
                                onDisplaySettings = onDisplaySettings,
                                onDailyTemplate = {
                                    if (canUpdate() && canDepart()) panel = WorkspacePanel.SettingsTemplate
                                },
                                onManageGraphs = {
                                    if (canUpdate() && canDepart()) panel = WorkspacePanel.SettingsGraphs
                                },
                                onBack = back,
                                canUpdate = canUpdate,
                            )
                        }
                    }
                    WorkspacePanel.SettingsTemplate, WorkspacePanel.JournalTemplate -> {
                        CompositionLocalProvider(LocalJournalCompact provides compact) {
                            DailyTemplateSettingsScreen(model, session, onClose = back, modifier = page)
                        }
                    }
                    WorkspacePanel.SettingsGraphs, WorkspacePanel.Graphs -> {
                        Column(page.testTag("workspace-graphs")) {
                            WorkspacePageBar(R.string.local_graphs, back)
                            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                                .padding(WorkspaceDesign.gutter), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!canSwitch) WorkspaceHint(stringResource(R.string.graphs_wait))
                                GraphControls(
                                    state = state,
                                    enabled = canSwitch,
                                    onOpenGraph = switchGraph,
                                    onCreateGraph = { name -> changeGraph { model.createGraph(name) } },
                                    onCloseGraph = { changeGraph { model.closeGraph() } },
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }
    WorkspaceMenu(
        destination, enabled, select, openSettings,
        settingsEnabled = canSwitch && !quickOpen,
        graphName = graph?.displayName,
        graphs = state.graphs,
        activeGraphId = editor.note.graphId,
        canSwitchGraphs = canSwitch,
        onSwitchGraph = switchGraph,
        onManageGraphs = if (canSwitch) ({ openPanel(WorkspacePanel.Graphs) }) else null,
        onMenuOpened = {
            if (!state.changingGraph && !state.editorFrozen) model.prefetchWorkspacePages(session)
        },
        onDailyTemplate = openDailyTemplate,
    ) { openMenu ->
    CompositionLocalProvider(
        LocalJournalCompact provides (compact && writing),
    ) {
        Surface(Modifier.fillMaxSize(), color = palette.pageBackground, contentColor = palette.bodyText) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 784.dp).fillMaxSize()) {
                    Surface(
                        modifier = Modifier.onSizeChanged { headerHeight = with(density) { it.height.toDp() } },
                        color = palette.outlineSurface,
                        contentColor = palette.bodyText,
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = metrics.headerHeight).padding(
                                    start = if (metrics.narrow) 6.dp else if (metrics.mobile) 14.dp else 16.dp,
                                    end = if (metrics.narrow) 6.dp else if (metrics.mobile) 10.dp else 16.dp,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (metrics.mobile) 2.dp else 8.dp),
                            ) {
                                IconButton(onClick = openMenu, enabled = !state.changingGraph && !quickOpen,
                                    modifier = Modifier.size(WorkspaceDesign.touch).testTag("workspace-menu")) {
                                    Icon(painterResource(R.drawable.workspace_menu), stringResource(R.string.workspace_menu),
                                        Modifier.size(30.dp).background(palette.accent, WorkspaceDesign.shape).padding(5.dp),
                                        tint = palette.onPrimaryButton)
                                }
                                GraphSwitcherButton(
                                    name = graph?.displayName ?: stringResource(R.string.app_name),
                                    enabled = canSwitch,
                                    quickEnabled = canSwitch && state.graphs.any { it.id != editor.note.graphId },
                                    selection = selection,
                                    onBrowse = { openPanel(WorkspacePanel.Graphs) },
                                    onChoose = switchGraph,
                                    modifier = Modifier.weight(1f).heightIn(min = WorkspaceDesign.touch)
                                        .testTag("workspace-graph"),
                                )
                                if (writing) {
                                    // Permanent history controls live outside the customizable toolbar.
                                    JournalHistoryButtons(
                                        canUndo = journalHistory?.canUndo == true,
                                        canRedo = journalHistory?.canRedo == true,
                                        onUndo = { model.journalEdits.undo(session) },
                                        onRedo = { model.journalEdits.redo(session) },
                                        horizontalPadding = 14.dp,
                                    )
                                }
                                IconButton(onClick = openSettings, enabled = canSwitch && !quickOpen,
                                    modifier = Modifier.size(WorkspaceDesign.touch).testTag("workspace-settings-open")) {
                                    Icon(painterResource(R.drawable.workspace_settings),
                                        stringResource(R.string.workspace_settings), Modifier.size(22.dp))
                                }
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.divider))
                        }
                    }
                    journalHistory?.problem?.let { problem ->
                        Status(stringResource(problem.messageResource()), error = true)
                    }
                    if (state.changingGraph || state.graphProblem != null || state.needsGraphRefresh) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            GraphFeedback(state, model::refreshGraphState)
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (state.changingGraph) return@Box
                        val page = screen as? WorkspaceScreen.Page
                        val legacy = screen as? WorkspaceScreen.LegacyNote
                        when {
                            page != null -> screens.SaveableStateProvider("outline:${page.depth}:${page.id}") {
                                WorkspacePageScreen(
                                    editor.key.sessionId, page.id, model, openPage, closePage,
                                    onOpenBlock = openBlock,
                                    pendingBlock = pendingBlock,
                                    onBlockConsumed = { if (pendingBlock != null) pendingBlock = null },
                                    graphId = editor.note.graphId.value,
                                )
                            }
                            legacy != null -> screens.SaveableStateProvider(pageKey(pageStack.size)) {
                                Column {
                                    TextButton(onClick = closePage, enabled = canLeavePage) {
                                        Text(stringResource(R.string.workspace_back))
                                    }
                                    Notes(state, model)
                                }
                            }
                            else -> AnimatedContent(
                                targetState = screen,
                                transitionSpec = {
                                    val direction = workspaceSlideDirection(initialState, targetState, rtl)
                                    if (direction == null) {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    } else {
                                        slideInHorizontally(tween(210)) { width -> direction * width } togetherWith
                                            slideOutHorizontally(tween(210)) { width -> -direction * width }
                                    }
                                },
                                label = "workspace-destination",
                                contentAlignment = Alignment.TopCenter,
                            ) { target ->
                                when (target) {
                                    WorkspaceScreen.Time -> {
                                        val time = route ?: lastTime
                                        if (time != null) {
                                            val currentRoute by rememberUpdatedState(route)
                                            screens.SaveableStateProvider("time") {
                                                key(time.key) {
                                                    TimeTrackingScreen(time, model.timeTracking) { requestId ->
                                                        model.closeTimeTracking(time.key, requestId)
                                                    }
                                                }
                                            }
                                            DisposableEffect(time.key) {
                                                onDispose { if (currentRoute == null) lastTime = null }
                                            }
                                        }
                                    }
                                    WorkspaceScreen.Journal -> screens.SaveableStateProvider("journal") {
                                        JournalScreen(editor, model, openPage, openBlock, compact = compact,
                                            onCompactChange = onCompactChange,
                                            onDailyTemplate = openDailyTemplate,
                                            onOpenHabits = { select(WorkspaceDestination.Habits) }, onMenuSwipe = {
                                            val edits = model.journalEdits.state.value
                                            if (!keyboardOpen && !state.editorFrozen && edits?.session == session &&
                                                edits.focus == null && !edits.blocksGraphChange &&
                                                model.journal.state.value?.blocksGraphChange != true) openMenu()
                                        })
                                    }
                                    WorkspaceScreen.Pages -> screens.SaveableStateProvider("pages") {
                                        WorkspacePagesScreen(session, model, openPage, openBlock)
                                    }
                                    WorkspaceScreen.Tasks -> key(session, editor.note.graphId) {
                                        screens.SaveableStateProvider("tasks:${session.value}:${editor.note.graphId.value}") {
                                            val enabled = screen == WorkspaceScreen.Tasks && !state.editorFrozen
                                            TasksScreen(session, model, enabled = enabled) { pageId, blockId ->
                                                if (enabled && canLeavePage) {
                                                    if (blockId.isEmpty()) openPage(pageId)
                                                    else openBlock(pageId, blockId)
                                                }
                                            }
                                        }
                                    }
                                    WorkspaceScreen.Habits -> screens.SaveableStateProvider("habits") {
                                        HabitsScreen(editor.key.sessionId, model.habits)
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                    if (!writing || !keyboardOpen) {
                        WorkspaceNavigation(destination, enabled, select)
                    }
                }
                if (quickOpen && canBrowseGraphs) {
                    QuickGraphPicker(
                        state.graphs, editor.note.graphId, canSwitch, selection,
                        Modifier.align(Alignment.TopCenter).zIndex(1f).widthIn(max = 784.dp).fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = headerHeight + 4.dp, bottom = 12.dp)
                            .heightIn(max = 360.dp),
                    )
                }
            }
        }
    }

    }
}

@Composable
private fun Notes(state: NoteScreenState, model: NoteViewModel) {
    NoteScreen(
        state = state,
        onRetry = model::retryOpen,
        onOpenGraph = model::openGraph,
        onCreateGraph = model::createGraph,
        onCloseGraph = model::closeGraph,
        onRefreshGraphState = model::refreshGraphState,
        onEdit = model::edit,
        onSave = model::save,
        onReload = model::reload,
        onRetryRecovery = model::retryRecovery,
        onRestoreDraft = model::restoreDraft,
        onDiscardDraft = model::discardDraft,
    )
}

@Composable
internal fun WorkspaceNavigation(
    current: WorkspaceDestination,
    enabled: (WorkspaceDestination) -> Boolean,
    onSelect: (WorkspaceDestination) -> Unit,
) {
    val palette = LocalJournalColors.current
    Column(Modifier.fillMaxWidth().background(palette.actionBarBackground)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.divider))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup()) {
            for (item in WorkspaceDestination.entries) {
                val active = item == current
                val available = enabled(item)
                val color = when {
                    !available -> palette.navIdleText.copy(alpha = 0.38f)
                    active -> palette.accent
                    else -> palette.navIdleText
                }
                Column(
                    Modifier.weight(1f).heightIn(min = 56.dp).fillMaxHeight().testTag("workspace-tab-${item.name}")
                        .selectable(selected = active, enabled = available, role = Role.Tab) { onSelect(item) }
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(Modifier.size(50.dp, 30.dp).then(
                        if (active) Modifier.background(palette.buttonActiveFill, CircleShape) else Modifier
                    ), contentAlignment = Alignment.Center) {
                        Icon(painterResource(item.icon), null, Modifier.size(22.dp), tint = color)
                    }
                    Text(stringResource(item.label), style = MaterialTheme.typography.labelMedium, color = color,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
