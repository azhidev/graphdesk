package org.graphdesk.android

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.SemanticsActions
import kotlinx.coroutines.awaitCancellation
import org.graphdesk.ffi.MobileTemplateFirstInput
import org.graphdesk.ffi.MobileTemplateTarget
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.graphdesk.ffi.MobileBlockPresentation
import org.graphdesk.ffi.MobileDailyTemplateConfig
import org.graphdesk.ffi.MobileDailyTemplateNode
import org.graphdesk.ffi.MobileJournalTemplateDisposition
import org.graphdesk.ffi.MobileJournalTemplatePreview
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files
import java.util.UUID

class JournalTemplatePreviewTest {
    @get:Rule val compose = createComposeRule()

    @Test fun selectedChildUsesItsTemplateIdentityAndLocksAfterAcceptance() {
        val date = "2030-07-12"
        val nodes = listOf(
            MobileDailyTemplateNode(32u, null, "Heading", null, MobileBlockPresentation("h2", "notes")),
            MobileDailyTemplateNode(7u, 32u, "", "todo", null),
        )
        val preview = MobileJournalTemplatePreview(date, MobileJournalTemplateDisposition.ELIGIBLE_PREVIEW,
            MobileDailyTemplateConfig(2, true, null, nodes), false, null)
        val day = TemplateDay(SessionId("test"), UUID.randomUUID().toString(), date)
        val accepted = mutableListOf<MobileTemplateFirstInput>()
        val storage = object : TemplateStorage {
            var saved: TemplateIntent? = null
            override suspend fun readRecord(day: TemplateDay) = saved?.let { TemplateRecord(it) }
            override suspend fun persistRecord(day: TemplateDay, expected: TemplateRecord?, record: TemplateRecord) {
                check(saved == null)
                saved = record.intent
            }
            override suspend fun removeRecord(day: TemplateDay, record: TemplateRecord) { error("No receipt yet") }
        }
        compose.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                JournalTemplateInputController(scope, storage, { it == day }, { _, request ->
                    assertEquals(storage.saved?.input(), request)
                    accepted.add(request)
                    awaitCancellation()
                }, {})
            }
            androidx.compose.runtime.LaunchedEffect(controller) { controller.inspect(day) }
            val pending = controller.pending.collectAsState().value[day]
            MaterialTheme {
                if (pending != null) JournalTemplatePreview(preview, pending) { selected, id, value, typing, focused ->
                    controller.accept(day, null, preview, 2L, selected, id, value, focused, typing) { _, _ -> false }
                }
            }
        }
        compose.onNodeWithTag("journal-template:$date:32").performClick()
        val child = compose.onNodeWithTag("journal-template:$date:7")
        child.performClick()
        compose.runOnIdle {
            assertTrue(accepted.isEmpty())
            assertNull(storage.saved)
        }
        child.performTextInput("سلام")
        compose.runOnIdle {
            val input = accepted.single()
            assertEquals(MobileTemplateTarget.Edit(7u), input.target)
            assertEquals("سلام", input.content)
        }
        child.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetText))
        child.assertTextEquals("سلام")
    }

    @Test fun v1FileUpgradesAtomicallyAndStaleCleanupCannotRemoveNewerInput() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(context.noBackupFilesDir.toPath(), "template-v1-").toFile()
        try {
            val day = TemplateDay(SessionId("old"), UUID.randomUUID().toString(), "2026-03-15")
            val request = UUID.randomUUID().toString()
            val file = directory.resolve("journal-input-${day.graph}-${day.date}.json")
            file.writeText("""{"version":1,"graph":"${day.graph}","date":"${day.date}","request":"$request","page":null,"revision":3,"node":7,"content":"first","caret":1}""")
            val store = JournalTemplatePendingStore(directory)
            val first = TemplateRecord(TemplateIntent(request, day.date, null, 3, 7u, "first", 1))
            assertEquals(first, store.readRecord(day))
            val edit = first.copy(later = TemplateText("🌱 یاد", 2))
            store.persistRecord(day, first, edit)
            val next = day.copy(session = SessionId("new"))
            val reopened = JournalTemplatePendingStore(directory)
            assertEquals(edit, reopened.readRecord(next))
            assertTrue(runCatching { reopened.remove(day, first.intent) }.isFailure)
            assertTrue(runCatching { reopened.persistRecord(day, edit, edit.copy(intent = first.intent.copy(node = 9u))) }.isFailure)
            val blank = first.copy(later = TemplateText("", 0))
            reopened.persistRecord(next, edit, blank)
            assertTrue(runCatching { store.persistRecord(day, edit, first) }.isFailure)
            assertTrue(runCatching { store.removeRecord(day, edit) }.isFailure)
            val capture = CaptureAttempt(UUID.randomUUID().toString(), day.date, null, 3, false, "draft", 1)
            assertTrue(runCatching { JournalTemplateCaptureStore(directory).persist(day, capture) }.isFailure)
            assertEquals(blank, JournalTemplatePendingStore(directory).readRecord(next))
            reopened.removeRecord(next, blank)
            assertNull(store.readRecord(day))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun privateStoreSurvivesReopeningAndRefusesReplacement() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(context.noBackupFilesDir.toPath(), "template-test-").toFile()
        try {
            val day = TemplateDay(SessionId("first"), UUID.randomUUID().toString(), "2026-01-04")
            val intent = TemplateIntent(UUID.randomUUID().toString(), day.date, null, 3, 7u, "🌱 سلام", 2)
            JournalTemplatePendingStore(directory).persist(day, intent)
            val reopened = JournalTemplatePendingStore(directory)
            assertEquals(intent, reopened.load(day.copy(session = SessionId("second"))))
            assertNull(reopened.load(day.copy(date = "2026-01-05")))
            assertNull(reopened.load(day.copy(graph = UUID.randomUUID().toString())))
            reopened.persist(day, intent)
            val other = intent.copy(request = UUID.randomUUID().toString())
            assertTrue(runCatching { reopened.persist(day, other) }.isFailure)
            assertTrue(runCatching { reopened.remove(day, other) }.isFailure)
            assertEquals(intent, reopened.load(day))
            reopened.remove(day, intent)
            assertNull(reopened.load(day))
            reopened.persist(day, intent.copy(page = UUID.randomUUID().toString()))
            val file = directory.listFiles()!!.single()
            file.writeText("{}")
            assertTrue(runCatching { reopened.load(day) }.isFailure)
            assertTrue(runCatching { reopened.persist(day, intent) }.isFailure)
            assertEquals("{}", file.readText())
        } finally {
            directory.deleteRecursively()
        }
    }
}
