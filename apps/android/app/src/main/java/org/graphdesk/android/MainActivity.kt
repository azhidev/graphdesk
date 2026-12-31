package org.graphdesk.android

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
            var showAppearance by rememberSaveable { mutableStateOf(false) }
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
            val onCompactChange: ((Boolean) -> Unit)? = activeGraphId?.let { id ->
                { value: Boolean ->
                    journalCompact = value
                    compactPreferences.save(id, value)
                }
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
                                if (available != null && !available.changingGraph) {
                                    IconButton(onClick = { showAppearance = true }, modifier = Modifier.align(Alignment.TopEnd)) {
                                        Icon(painterResource(R.drawable.workspace_settings), stringResource(R.string.workspace_appearance))
                                    }
                                }
                            }
                        }
                    } else key(editor.key.sessionId.value) {
                        GraphWorkspace(
                            available, editor, tracking, model,
                            compact = journalCompact,
                            onCompactChange = onCompactChange,
                            onAppearance = { showAppearance = true },
                        )
                    }
                    if (showAppearance) WorkspaceAppearanceDialog(
                        appearance,
                        onChange = {
                            appearance = it
                            preferences.save(activeGraphId, it)
                        },
                        onDismiss = { showAppearance = false },
                    )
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

@Composable
private fun GraphWorkspace(
    state: NoteScreenState.Available,
    editor: NoteEditor,
    tracking: TimeTrackingState?,
    model: NoteViewModel,
    compact: Boolean,
    onCompactChange: ((Boolean) -> Unit)? = null,
    onAppearance: () -> Unit,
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
    var showGraphs by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val selection = remember(session) { QuickGraphSelection() }
    val quickOpen by remember(selection) { derivedStateOf { selection.pointer != null } }
    val canSwitch = if (canBrowseGraphs && (showGraphs || quickOpen || menuOpen)) {
        val blocksBusy by remember(model, session) {
            model.journalEdits.state.map { it?.session == session && it.blocksGraphChange }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(
            model.journalEdits.state.value?.takeIf { it.session == session }?.blocksGraphChange == true,
        )
        val journalBusy by remember(model, session) {
            model.journal.state.map { it?.session == session && it.blocksGraphChange }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(
            model.journal.state.value?.takeIf { it.session == session }?.blocksGraphChange == true,
        )
        val templateDays by model.templateInputs.pending.collectAsStateWithLifecycle()
        !blocksBusy && !journalBusy && templateDays.values.none { it.blocksSwitch }
    } else false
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
        if (canLeavePage) {
            exitEdit()
            pendingBlock = null
            screens.removeState(pageKey(pageStack.size))
            pageStack = ArrayList(pageStack.dropLast(1))
        }
    }
    BackHandler(enabled = route == null && currentPage != null, onBack = closePage)
    val metrics = journalMetrics(configuration.screenWidthDp, compact)
    val journalHistory by remember(model, session) {
        model.journalEdits.historyState(session)
    }.collectAsStateWithLifecycle(null)

    val enabled: (WorkspaceDestination) -> Boolean = { item ->
        canLeavePage && (route?.canLeave != false || item == WorkspaceDestination.Time) && !state.editorFrozen
    }
    val select: (WorkspaceDestination) -> Unit = { item ->
        if (enabled(item)) {
            exitEdit()
            if (item == WorkspaceDestination.Time) {
                if (route == null) model.openTimeTracking(editor.key)
            } else {
                if (route != null) model.closeTimeTracking(route.key, null)
                pendingBlock = null
                for (depth in 1..pageStack.size) screens.removeState(pageKey(depth))
                pageStack = arrayListOf()
                home = item
            }
        }
    }
    // Full-page settings is a session-owned route, not a dialog layered over the editor.
    var showDailyTemplate by rememberSaveable(session.value) { mutableStateOf(false) }
    val openDailyTemplate: (() -> Unit)? = if (route == null && canLeavePage &&
        !state.changingGraph && !state.editorFrozen) ({
        exitEdit()
        menuOpen = false
        showDailyTemplate = true
    }) else null
    if (showDailyTemplate) {
        Surface(Modifier.fillMaxSize(), color = palette.pageBackground, contentColor = palette.bodyText) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                DailyTemplateSettingsScreen(model, session, onClose = { showDailyTemplate = false },
                    modifier = Modifier.widthIn(max = 784.dp).fillMaxSize())
            }
        }
        return
    }
    WorkspaceMenu(
        destination, enabled, select, onAppearance,
        graphName = graph?.displayName,
        graphs = state.graphs,
        activeGraphId = editor.note.graphId,
        canSwitchGraphs = canSwitch,
        onSwitchGraph = { target ->
            if (canSwitch && target != editor.note.graphId && state.graphs.any { it.id == target }) {
                menuOpen = false
                exitEdit()
                model.openGraph(target)
            }
        },
        onManageGraphs = if (canBrowseGraphs) ({
            menuOpen = false
            showGraphs = true
        }) else null,
        onMenuOpened = {
            menuOpen = true
            if (!state.changingGraph && !state.editorFrozen) model.prefetchWorkspacePages(session)
        },
        onMenuClosed = { menuOpen = false },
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
                        color = palette.headerBackground,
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
                                IconButton(onClick = openMenu, enabled = !state.changingGraph) {
                                    Icon(painterResource(R.drawable.workspace_menu), stringResource(R.string.workspace_menu))
                                }
                                GraphSwitcherButton(
                                    name = graph?.displayName ?: stringResource(R.string.app_name),
                                    enabled = canBrowseGraphs,
                                    quickEnabled = canBrowseGraphs && state.graphs.any { it.id != editor.note.graphId } && !showGraphs,
                                    selection = selection,
                                    onBrowse = { exitEdit(); showGraphs = true },
                                    onChoose = { target ->
                                        if (canSwitch && target != editor.note.graphId && state.graphs.any { it.id == target }) {
                                            exitEdit()
                                            model.openGraph(target)
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                if (writing) {
                                    // Permanent history controls live outside the customizable toolbar.
                                    JournalHistoryButtons(
                                        canUndo = journalHistory?.canUndo == true,
                                        canRedo = journalHistory?.canRedo == true,
                                        onUndo = { model.journalEdits.undo(session) },
                                        onRedo = { model.journalEdits.redo(session) },
                                        horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                    )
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
                            legacy != null -> Column {
                                TextButton(onClick = closePage, enabled = canLeavePage) {
                                    Text(stringResource(R.string.workspace_back))
                                }
                                Notes(state, model)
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
                                            key(time.key) {
                                                TimeTrackingScreen(time, model.timeTracking) { requestId ->
                                                    model.closeTimeTracking(time.key, requestId)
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
                                    WorkspaceScreen.Habits -> key(editor.key.sessionId) {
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

    if (showGraphs && canBrowseGraphs) {
        AlertDialog(
            onDismissRequest = { showGraphs = false },
            title = { Text(stringResource(R.string.local_graphs), style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(
                    Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GraphControls(
                        state = state,
                        enabled = canSwitch,
                        onOpenGraph = {
                            showGraphs = false
                            model.openGraph(it)
                        },
                        onCreateGraph = {
                            showGraphs = false
                            model.createGraph(it)
                        },
                        onCloseGraph = {
                            showGraphs = false
                            model.closeGraph()
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showGraphs = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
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
        Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            for (item in WorkspaceDestination.entries) {
                val active = item == current
                val available = enabled(item)
                val color = when {
                    !available -> palette.navIdleText.copy(alpha = 0.38f)
                    active -> palette.accent
                    else -> palette.navIdleText
                }
                Column(
                    Modifier.weight(1f).heightIn(min = 56.dp)
                        .selectable(selected = active, enabled = available, role = Role.Tab) { onSelect(item) }
                        .drawBehind {
                            if (active) {
                                val width = 48.dp.toPx()
                                val height = 30.dp.toPx()
                                drawRoundRect(
                                    color = palette.buttonActiveFill,
                                    topLeft = Offset(center.x - width / 2f, 4.dp.toPx()),
                                    size = Size(width, height),
                                    cornerRadius = CornerRadius(10.dp.toPx()),
                                )
                            }
                        }.padding(horizontal = 2.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Icon(painterResource(item.icon), null, Modifier.size(22.dp), tint = color)
                    Text(stringResource(item.label), style = MaterialTheme.typography.labelMedium, color = color,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center)
                }
            }
        }
    }
}
