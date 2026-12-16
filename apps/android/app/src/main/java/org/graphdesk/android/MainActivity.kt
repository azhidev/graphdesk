package org.graphdesk.android

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(this)[NoteViewModel::class.java]
        val preferences = WorkspaceAppearancePreferences(applicationContext)
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val tracking by model.timeTracking.state.collectAsStateWithLifecycle()
            var appearance by remember { mutableStateOf(preferences.read()) }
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
            ) {
                MaterialTheme(colorScheme = workspaceColors(dark)) {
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
                        GraphWorkspace(available, editor, tracking, model) {
                            showAppearance = true
                        }
                    }
                    if (showAppearance) WorkspaceAppearanceDialog(appearance, onChange = {
                        appearance = it
                        preferences.save(it)
                    }, onDismiss = { showAppearance = false })
                }
            }
        }
    }
}

private enum class WorkspaceDestination(val label: Int, val icon: Int) {
    Journal(R.string.journal, R.drawable.workspace_journal),
    Pages(R.string.workspace_pages, R.drawable.workspace_pages),
    Time(R.string.time_tracking, R.drawable.workspace_time),
}

@Composable
private fun GraphWorkspace(
    state: NoteScreenState.Available,
    editor: NoteEditor,
    tracking: TimeTrackingState?,
    model: NoteViewModel,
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
    var home by rememberSaveable { mutableStateOf(WorkspaceDestination.Journal) }
    var pageStack by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var journalCompact by rememberSaveable { mutableStateOf(false) }
    val currentPage = pageStack.lastOrNull()
    val destination = when {
        route != null -> WorkspaceDestination.Time
        currentPage != null -> WorkspaceDestination.Pages
        else -> home
    }
    val editingLegacyNote = route == null && currentPage == editor.note.pageId
    val canLeavePage = !editingLegacyNote || state.canChangeGraph
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val keyboardOpen by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val writing = route == null && !editingLegacyNote && (home == WorkspaceDestination.Journal || currentPage != null)
    val openPage: (String) -> Unit = { id ->
        if (id != currentPage) {
            exitEdit()
            pageStack = ArrayList(pageStack + id)
        }
    }
    val closePage: () -> Unit = {
        if (canLeavePage) {
            exitEdit()
            pageStack = ArrayList(pageStack.dropLast(1))
        }
    }
    BackHandler(enabled = route == null && currentPage != null, onBack = closePage)
    val metrics = journalMetrics(configuration.screenWidthDp, journalCompact)

    CompositionLocalProvider(
        LocalJournalCompact provides (journalCompact && destination == WorkspaceDestination.Journal),
    ) {
    Surface(Modifier.fillMaxSize(), color = palette.pageBackground, contentColor = palette.bodyText) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 784.dp).fillMaxSize()) {
                Surface(color = palette.headerBackground, contentColor = palette.bodyText) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(metrics.headerHeight).padding(
                                start = if (metrics.narrow) 6.dp else if (metrics.mobile) 14.dp else 16.dp,
                                end = if (metrics.narrow) 6.dp else if (metrics.mobile) 10.dp else 16.dp,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (metrics.mobile) 2.dp else 8.dp),
                        ) {
                            Row(
                                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = canBrowseGraphs, role = Role.Button) {
                                        exitEdit()
                                        showGraphs = true
                                    }
                                    .alpha(if (canBrowseGraphs) 1f else 0.38f)
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (metrics.mobile) 6.dp else 9.dp),
                            ) {
                                Icon(
                                    painterResource(R.drawable.journal_logo),
                                    contentDescription = null,
                                    modifier = Modifier.size(width = metrics.brandLogoWidth, height = metrics.brandLogoHeight),
                                    tint = palette.accent,
                                )
                                Text(
                                    graph?.displayName ?: stringResource(R.string.app_name),
                                    modifier = Modifier.weight(1f, fill = false),
                                    style = journalBrandTextStyle(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    painterResource(R.drawable.journal_down),
                                    contentDescription = stringResource(R.string.switch_graph),
                                    modifier = Modifier.size(18.dp),
                                    tint = palette.navIdleText,
                                )
                            }
                            if (destination == WorkspaceDestination.Journal) {
                                JournalModeTray(
                                    compact = journalCompact,
                                    onChange = { journalCompact = it },
                                )
                            }
                            JournalToolButton(
                                onClick = onAppearance,
                                icon = R.drawable.workspace_settings,
                                contentDescription = stringResource(R.string.workspace_appearance),
                                height = 40.dp,
                                minWidth = 40.dp,
                                horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                iconSize = 21.dp,
                                color = palette.bodyText,
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.divider))
                    }
                }
                if (state.changingGraph || state.graphProblem != null || state.needsGraphRefresh) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        GraphFeedback(state, model::refreshGraphState)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (state.changingGraph) return@Box
                    when {
                        route != null -> key(route.key) {
                            TimeTrackingScreen(route, model.timeTracking) { requestId ->
                                model.closeTimeTracking(route.key, requestId)
                            }
                        }
                        editingLegacyNote -> Column {
                            TextButton(onClick = closePage, enabled = canLeavePage) {
                                Text(stringResource(R.string.workspace_back))
                            }
                            Notes(state, model)
                        }
                        currentPage != null -> key(currentPage) {
                            WorkspacePageScreen(editor.key.sessionId, currentPage, model, openPage, closePage)
                        }
                        home == WorkspaceDestination.Pages -> WorkspacePagesScreen(editor.key.sessionId, model, openPage)
                        else -> JournalScreen(editor, model, openPage)
                    }
                }
                if (!writing || !keyboardOpen) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.divider))
                    NavigationBar(
                        modifier = if (writing) Modifier.height(64.dp) else Modifier,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        containerColor = palette.actionBarBackground,
                        contentColor = palette.navIdleText,
                        tonalElevation = 0.dp,
                    ) {
                        for (item in WorkspaceDestination.entries) {
                            NavigationBarItem(
                                selected = item == destination,
                                enabled = canLeavePage && (route?.canLeave != false || item == WorkspaceDestination.Time) &&
                                    !state.editorFrozen,
                                onClick = {
                                    exitEdit()
                                    if (item == WorkspaceDestination.Time) {
                                        if (route == null) model.openTimeTracking(editor.key)
                                    } else {
                                        if (route != null) model.closeTimeTracking(route.key, null)
                                        pageStack = arrayListOf()
                                        home = item
                                    }
                                },
                                icon = { Icon(painterResource(item.icon), null) },
                                label = { Text(stringResource(item.label), maxLines = 2) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = palette.accent,
                                    selectedTextColor = palette.accent,
                                    indicatorColor = palette.buttonActiveFill,
                                    unselectedIconColor = palette.navIdleText,
                                    unselectedTextColor = palette.navIdleText,
                                    disabledIconColor = palette.navIdleText.copy(alpha = 0.38f),
                                    disabledTextColor = palette.navIdleText.copy(alpha = 0.38f),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
    }

    if (showGraphs && canBrowseGraphs) {
        val blocksBusy by remember(model, session) {
            model.journalEdits.state.map { it?.session == session && it.blocksGraphChange }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(false)
        val journalBusy by remember(model, session) {
            model.journal.state.map { it?.session == session && it.blocksGraphChange }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(false)
        AlertDialog(
            onDismissRequest = { showGraphs = false },
            title = { Text(stringResource(R.string.local_graphs)) },
            text = {
                Column(
                    Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GraphControls(
                        state = state,
                        enabled = !journalBusy && !blocksBusy,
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
