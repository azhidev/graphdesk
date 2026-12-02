package org.graphdesk.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(this)[NoteViewModel::class.java]
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val tracking by model.timeTracking.state.collectAsStateWithLifecycle()
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                val available = state as? NoteScreenState.Available
                val editor = available?.editor
                if (available == null || editor == null) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                            Notes(state, model)
                        }
                    }
                } else {
                    key(editor.key.sessionId.value) {
                        GraphWorkspace(available, editor, tracking, model)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GraphWorkspace(
    state: NoteScreenState.Available,
    editor: NoteEditor,
    tracking: TimeTrackingState?,
    model: NoteViewModel,
) {
    val route = tracking?.takeIf { it.key.session == editor.key.sessionId }
    val graph = state.graphs.firstOrNull { it.id == editor.note.graphId }
    val canChoose = state.canChangeGraph && route?.canLeave != false && route?.sessionProblem == null
    var showGraphs by rememberSaveable { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                Surface(tonalElevation = 2.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            graph?.displayName ?: stringResource(R.string.app_name),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = { showGraphs = true }, enabled = canChoose) {
                            Text(stringResource(R.string.switch_graph))
                        }
                    }
                }
                PrimaryTabRow(selectedTabIndex = if (route != null) 0 else 1) {
                    Tab(
                        selected = route != null,
                        enabled = route != null || state.canChangeGraph,
                        onClick = { if (route == null) model.openTimeTracking(editor.key) },
                        text = { Text(stringResource(R.string.time_tracking)) },
                    )
                    Tab(
                        selected = route == null,
                        enabled = route?.canLeave != false,
                        onClick = { route?.let { model.closeTimeTracking(it.key, null) } },
                        text = { Text(stringResource(R.string.note_label)) },
                    )
                }
                if (state.changingGraph || state.graphProblem != null || state.needsGraphRefresh) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        GraphFeedback(state, model::refreshGraphState)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (state.changingGraph) return@Box
                    if (route == null) Notes(state, model)
                    else key(route.key) {
                        TimeTrackingScreen(route, model.timeTracking) { requestId ->
                            model.closeTimeTracking(route.key, requestId)
                        }
                    }
                }
            }
        }
    }

    if (showGraphs && canChoose) {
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
