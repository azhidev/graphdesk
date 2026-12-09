package org.graphdesk.android

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files

class HabitsScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun enableCreateNegativeAndInspectAnAcknowledgedLapse() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "habits-ui-").toFile()
        val graph = AndroidGraph(object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = dir
        })
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        fun text(id: Int) = app.getString(id)
        fun click(id: Int) { compose.onNodeWithText(text(id)).performClick() }
        fun awaitText(value: String) {
            compose.waitUntil(10000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }
        }
        try {
            val result = runBlocking { graph.createGraph(null, "Disposable habits") } as GraphResult.Ok
            val session = checkNotNull(result.value.active).sessionId
            val model = MobileHabits(graph, scope)
            compose.setContent { MaterialTheme { HabitsScreen(session, model) } }
            awaitText(text(R.string.habits_enable)); click(R.string.habits_enable)
            awaitText(text(R.string.habits_new)); click(R.string.habits_new)
            click(R.string.habits_negative)
            compose.onNodeWithText(text(R.string.habits_name)).performTextInput("UI fixture")
            click(R.string.habits_save)
            awaitText("UI fixture"); click(R.string.habits_log_lapse); click(R.string.habits_confirm)
            compose.waitUntil(10000) { model.write.value == null }
            click(R.string.habits_history); awaitText(text(R.string.habits_lapse))
        } finally {
            scope.cancel()
            runBlocking { graph.close() }
            dir.deleteRecursively()
        }
    }
}
