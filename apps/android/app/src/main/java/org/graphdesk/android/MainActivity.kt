package org.graphdesk.android

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
            ) {
                MaterialTheme(colorScheme = workspaceColors(dark)) {
                    val available = state as? NoteScreenState.Available
                    val editor = available?.editor
                    if (available == null || editor == null) {
                        Surface(Modifier.fillMaxSize()) {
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
    Habits(R.string.habits_title, R.drawable.workspace_habits),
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
    val route = tracking?.takeIf { it.key.session == session }
    val graph = state.graphs.firstOrNull { it.id == editor.note.graphId }
    val canBrowseGraphs = state.canChangeGraph && route?.canLeave != false && route?.sessionProblem == null
    var showGraphs by rememberSaveable { mutableStateOf(false) }
    var home by rememberSaveable { mutableStateOf(WorkspaceDestination.Journal) }
    var pageStack by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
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

    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(onClick = { exitEdit(); showGraphs = true }, enabled = canBrowseGraphs, modifier = Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    graph?.displayName ?: stringResource(R.string.app_name),
                                    modifier = Modifier.weight(1f, fill = false),
                                    style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Icon(painterResource(R.drawable.workspace_down), stringResource(R.string.switch_graph))
                            }
                        }
                        IconButton(onClick = onAppearance) {
                            Icon(painterResource(R.drawable.workspace_settings), stringResource(R.string.workspace_appearance))
                        }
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
                        home == WorkspaceDestination.Habits -> key(editor.key.sessionId) { HabitsScreen(editor.key.sessionId, model.habits) }
                        home == WorkspaceDestination.Pages -> WorkspacePagesScreen(editor.key.sessionId, model, openPage)
                        else -> JournalScreen(editor, model, openPage)
                    }
                }
                if (!writing || !keyboardOpen) NavigationBar(
                    modifier = if (writing) Modifier.height(64.dp) else Modifier,
                    windowInsets = WindowInsets(0, 0, 0, 0),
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
                        )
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
