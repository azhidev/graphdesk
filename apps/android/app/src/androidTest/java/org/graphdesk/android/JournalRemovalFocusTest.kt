package org.graphdesk.android

import android.app.Application
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.graphdesk.ffi.JournalBlockAction
import org.graphdesk.ffi.WorkspacePage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class JournalRemovalFocusTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun journalBackspaceKeepsTheImeVisible() = checkRemoval(journal = true)
    @Test fun ordinaryPageBackspaceKeepsTheImeVisible() = checkRemoval(journal = false)

    // Requires an enabled software IME (no hardware-only device configuration).
    // Inject the key separately from the real IME inset/animation observation.
    private fun checkRemoval(journal: Boolean) {
        val directory = Files.createTempDirectory(compose.activity.noBackupFilesDir.toPath(), "removal-ime-").toFile()
        val application = object : Application() {
            override fun getNoBackupFilesDir(): File = directory
        }
        val store = ViewModelStore()
        try {
            lateinit var model: NoteViewModel
            compose.runOnUiThread {
                WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
                compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(application))[NoteViewModel::class.java]
            }
            val marker = "سلام GraphDesk"
            val (note, page, inserted) = runBlocking {
                withTimeout(15_000) {
                    model.state.filterIsInstance<NoteScreenState.Available>().first()
                    withContext(Dispatchers.Main) { model.createGraph("IME fixture") }
                    val note = checkNotNull(model.state.filterIsInstance<NoteScreenState.Available>()
                        .first { it.editor != null && !it.changingGraph }.editor)
                    val session = note.key.sessionId
                    val created = if (journal) model.ensureWorkspaceJournal(session, LocalDate.now().toString())
                        else model.createWorkspacePage(session, "Ordinary page")
                    val page: WorkspacePage = when (created) {
                        is GraphResult.Ok -> created.value
                        is GraphResult.Failed -> error("Could not create fixture page: ${created.problem}")
                    }
                    val editor = model.journalEdits
                    val states = editor.state.filterNotNull()
                    withContext(Dispatchers.Main) { editor.enter(session) }
                    states.first { it.ready }
                    withContext(Dispatchers.Main) { editor.startLine(session, page.editScope) }
                    val first = checkNotNull(states.first { it.focus != null }.focus)
                    withContext(Dispatchers.Main) {
                        editor.change(session, first, TextFieldValue(marker))
                        editor.changeStructure(session, first, JournalBlockAction.INSERT_AFTER)
                    }
                    val result = checkNotNull(states.first { it.focus != null && it.focus != first }.structureResult)
                    withContext(Dispatchers.Main) { editor.exit(session) }
                    Triple(note, page, result)
                }
            }
            val session = note.key.sessionId
            val source = inserted.outline.blocks.single { it.id == inserted.focusId }
            val neighbor = inserted.outline.blocks.single { it.content == marker }
            val imeHeight = AtomicInteger()
            val minimum = AtomicInteger(Int.MAX_VALUE)
            compose.setContent {
                val ime = WindowInsets.ime
                val density = LocalDensity.current
                LaunchedEffect(ime, density) {
                    snapshotFlow { ime.getBottom(density) }.collect { height ->
                        imeHeight.set(height)
                        minimum.updateAndGet { minOf(it, height) }
                    }
                }
                MaterialTheme {
                    if (journal) JournalScreen(note, model, onOpenPage = {})
                    else WorkspacePageScreen(session, page.id, model, onOpenPage = {}, onBack = {})
                }
            }
            fun settleIme() {
                val settleAt = SystemClock.uptimeMillis() + 500
                compose.waitUntil(2_000) { SystemClock.uptimeMillis() >= settleAt }
            }
            compose.waitUntil(5_000) { compose.onAllNodes(hasText(marker)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(marker).performClick()
            compose.waitUntil(5_000) { imeHeight.get() > 0 }
            settleIme()
            val focusedField = compose.onNode(hasSetTextAction() and isFocused())
            focusedField.assertExists()
            // Exercise the same logical-to-native direct handoff used by a row tap.
            compose.runOnIdle {
                minimum.set(imeHeight.get())
                model.journalEdits.begin(session, page.id, page.editScope, source)
            }
            focusedField.performKeyInput { pressKey(Key.Backspace) }
            compose.waitUntil(5_000) {
                model.journalEdits.state.value?.structureResult?.outline?.blocks?.none { it.id == source.id } == true
            }
            compose.onNode(hasSetTextAction() and isFocused() and hasText(marker)).assertExists()
            settleIme()
            assertTrue("IME dipped during direct switch or Backspace handoff (min=${minimum.get()})",
                minimum.get() > imeHeight.get() / 2 && imeHeight.get() > 0)
            assertTrue(model.journalEdits.state.value?.focus == neighbor.id)
        } finally {
            compose.runOnUiThread { store.clear() }
            val probe = AndroidGraph(application)
            runBlocking {
                try {
                    withTimeout(5_000) {
                        while (probe.state() == GraphResult.Failed(GraphProblem.InUse)) delay(10)
                    }
                } finally {
                    probe.close()
                }
            }
            directory.deleteRecursively()
        }
    }
}
