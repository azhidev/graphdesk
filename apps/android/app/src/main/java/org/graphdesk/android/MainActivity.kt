package org.graphdesk.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(this)[NoteViewModel::class.java]
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val timeTracking by model.timeTracking.state.collectAsStateWithLifecycle()
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                val route = timeTracking
                if (route != null) {
                    val note = (state as? NoteScreenState.Available)?.editor?.note
                    val graphName = (state as? NoteScreenState.Available)?.graphs
                        ?.firstOrNull { it.id == note?.graphId }?.displayName
                    key(route.key) {
                        TimeTrackingScreen(route, graphName, model.timeTracking) { requestId ->
                            model.closeTimeTracking(route.key, requestId)
                        }
                    }
                } else NoteScreen(
                    state = state,
                    onRetry = model::retryOpen,
                    onOpenGraph = model::openGraph,
                    onCreateGraph = model::createGraph,
                    onCloseGraph = model::closeGraph,
                    onRefreshGraphState = model::refreshGraphState,
                    onOpenTimeTracking = model::openTimeTracking,
                    onEdit = model::edit,
                    onSave = model::save,
                    onReload = model::reload,
                    onRetryRecovery = model::retryRecovery,
                    onRestoreDraft = model::restoreDraft,
                    onDiscardDraft = model::discardDraft,
                )
            }
        }
    }
}
