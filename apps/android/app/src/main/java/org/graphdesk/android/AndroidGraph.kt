package org.graphdesk.android

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.graphdesk.ffi.BlockId
import org.graphdesk.ffi.BlockSnapshot as NativeBlock
import org.graphdesk.ffi.GraphException
import org.graphdesk.ffi.GraphId as NativeGraphId
import org.graphdesk.ffi.GraphLibrary
import org.graphdesk.ffi.InternalException
import org.graphdesk.ffi.LibrarySnapshot as NativeLibrary
import org.graphdesk.ffi.NoteSnapshot as NativeNote
import org.graphdesk.ffi.SessionId as NativeSessionId
import org.graphdesk.ffi.JournalBlockAction
import org.graphdesk.ffi.JournalDropPlacement
import org.graphdesk.ffi.JournalTaskChangeReceipt
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.JournalTaskPriority
import org.graphdesk.ffi.MobileJournalTemplatePreview
import org.graphdesk.ffi.MobileTemplateFirstInput
import org.graphdesk.ffi.StoredDraft
import org.graphdesk.ffi.StoredJournalEdit
import org.graphdesk.ffi.TaskPage
import org.graphdesk.ffi.TaskQuery
import org.graphdesk.ffi.TimeActivityReport
import org.graphdesk.ffi.TimeTrackingSnapshot
import org.graphdesk.ffi.WorkspacePageCatalogEntry
import org.graphdesk.ffi.WorkspaceRelatedBlock
import org.graphdesk.ffi.WorkspaceRelatedPage
import java.nio.charset.CharacterCodingException

internal enum class GraphProblem {
    Storage, Migration, LegacyDesktopSchema, Invalid, Conflict, NotFound, Closed, StaleSession, InUse, Internal,
    NativeUnavailable, TimeOrder, TimeAlreadyRunning, TimeFuture;

    val requiresReload: Boolean
        get() = this == Conflict || this == NotFound || this == StaleSession || this == Closed
}

internal sealed interface GraphResult<out T> {
    data class Ok<T>(val value: T) : GraphResult<T>
    data class Failed(val problem: GraphProblem) : GraphResult<Nothing>
}

internal data class GraphId(val value: String)
internal data class SessionId(val value: String)
internal data class LocalGraph(val id: GraphId, val displayName: String)
internal data class BlockSnapshot(val id: String, val content: String, val revision: Long)
internal data class NoteSnapshot(
    val graphId: GraphId,
    val pageId: String,
    val pageTitle: String,
    val block: BlockSnapshot,
)
internal data class ActiveGraph(val sessionId: SessionId, val note: NoteSnapshot)
internal data class LibrarySnapshot(
    val graphs: List<LocalGraph>,
    val lastGraphId: GraphId?,
    val active: ActiveGraph?,
)

/** Owns one native library in app-private storage. Pass the application context. */
internal class AndroidGraph(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TimeTrackingRepository, JournalRepository, JournalEditRepository {
    private val gate = Mutex()
    private val recoveryGate = Mutex()
    @Volatile private var library: GraphLibrary? = null
    private var closed = false

    suspend fun state(): GraphResult<LibrarySnapshot> =
        withLibrary { journalRead("Journal.state") { state().snapshot() } }

    suspend fun openGraph(source: SessionId?, id: GraphId): GraphResult<LibrarySnapshot> =
        withLibrary {
            journalRead("Journal.openGraph") { openGraph(source?.native(), NativeGraphId(id.value)).snapshot() }
        }

    suspend fun createGraph(source: SessionId?, displayName: String): GraphResult<LibrarySnapshot> =
        withLibrary { createGraph(source?.native(), displayName).snapshot() }

    suspend fun closeGraph(source: SessionId): GraphResult<LibrarySnapshot> =
        withLibrary { closeGraph(source.native()).snapshot() }

    suspend fun read(session: SessionId): GraphResult<NoteSnapshot> =
        withLibrary { readNote(session.native()).snapshot() }

    suspend fun habits(session: SessionId, archived: Boolean, after: String?) =
        withLibrary { mobileHabits(session.native(), archived, after) }
    suspend fun scheduledHabits(session: SessionId, day: JournalHabitDay) = withLibrary {
        journalRead("Journal.scheduledHabits") {
            mobileScheduledHabits(session.native(), day.start, day.end, day.evaluatedAt)
        }
    }
    suspend fun reports(session: SessionId, habit: String, before: org.graphdesk.ffi.MobileReport?) =
        withLibrary { mobileHabitReports(session.native(), habit, before) }
    suspend fun changeHabit(session: SessionId, change: org.graphdesk.ffi.MobileHabitChange) =
        withLibrary { changeMobileHabit(session.native(), change) }

    suspend fun dailyTemplate(session: SessionId) = withLibrary {
        readDailyTemplate(session.native())
    }

    suspend fun saveDailyTemplate(session: SessionId, revision: Long, enabled: Boolean,
        today: String, nodes: List<org.graphdesk.ffi.MobileDailyTemplateNode>) = withLibrary {
        saveDailyTemplate(session.native(), revision, enabled, today, nodes)
    }

    suspend fun journalTemplatePreview(
        session: SessionId, date: String,
    ): GraphResult<MobileJournalTemplatePreview> = withLibrary {
        journalTemplatePreview(session.native(), date)
    }

    // Keep the entire request for retry if the committed outline could not be read.
    suspend fun acceptTemplateInput(
        session: SessionId, input: MobileTemplateFirstInput,
    ): GraphResult<JournalStructureResult> = withLibrary {
        acceptTemplateInput(session.native(), input)
    }

    suspend fun workspacePages(session: SessionId) = withLibrary { workspacePages(session.native()) }

    suspend fun workspacePageCatalog(session: SessionId): GraphResult<List<WorkspacePageCatalogEntry>> =
        withLibrary { workspacePageCatalog(session.native()) }

    suspend fun workspaceTasks(session: SessionId, query: TaskQuery): GraphResult<TaskPage> = withLibrary {
        workspaceTasks(session.native(), query)
    }

    suspend fun workspaceBlockSearch(session: SessionId, phrase: String) = withLibrary {
        workspaceBlockSearch(session.native(), phrase)
    }

    suspend fun workspaceHasRelatedPages(session: SessionId, id: String) = withLibrary {
        journalRead("Journal.linkHint") { workspaceHasRelatedPages(session.native(), id) }
    }

    suspend fun workspaceJournal(session: SessionId, date: String) = withLibrary {
        journalRead("Journal.outline") { workspaceJournal(session.native(), date) }
    }

    suspend fun workspaceJournalHistory(session: SessionId, before: String) = withLibrary {
        journalRead("Journal.prefetch") { workspaceJournalHistory(session.native(), before) }
    }

    suspend fun ensureWorkspaceJournal(session: SessionId, date: String) = withLibrary {
        ensureWorkspaceJournal(session.native(), date)
    }

    suspend fun workspacePage(session: SessionId, id: String) = withLibrary {
        workspacePage(session.native(), id)
    }

    suspend fun workspaceRelatedPages(session: SessionId, id: String): GraphResult<List<WorkspaceRelatedPage>> = withLibrary {
        journalRead("Journal.backlinks") { workspaceRelatedPages(session.native(), id) }
    }

    suspend fun workspaceRelatedBlockDescendants(
        session: SessionId, id: String,
    ): GraphResult<List<WorkspaceRelatedBlock>> = withLibrary {
        journalRead("Journal.backlinks") { workspaceRelatedBlockDescendants(session.native(), id) }
    }

    suspend fun workspacePageDescendants(session: SessionId, id: String) = withLibrary {
        workspacePageDescendants(session.native(), id)
    }

    suspend fun parseJournalDateLabel(label: String): String? =
        when (val result = withLibrary { this.parseJournalDateLabel(label) }) {
            is GraphResult.Ok -> result.value
            is GraphResult.Failed -> null
        }

    suspend fun createWorkspacePage(session: SessionId, title: String) = withLibrary {
        createWorkspacePage(session.native(), title)
    }

    suspend fun ensureWorkspacePagePath(session: SessionId, title: String) = withLibrary {
        ensureWorkspacePagePath(session.native(), title)
    }

    suspend fun renameWorkspacePage(session: SessionId, id: String, title: String) = withLibrary {
        renameWorkspacePage(session.native(), id, title)
    }

    override suspend fun appendJournalBlock(session: SessionId, date: String, id: String, text: String, todo: Boolean) = withLibrary {
        appendJournalBlock(session.native(), date, id, text, todo)
    }

    override suspend fun readTimeTracking(session: SessionId, historyOffset: UInt): GraphResult<TimeTrackingSnapshot> =
        withLibrary { readTimeTracking(session.native(), historyOffset) }

    override suspend fun readTimeReport(session: SessionId, boundaries: List<Long>): GraphResult<List<TimeActivityReport>> =
        withLibrary { readTimeReport(session.native(), boundaries) }

    suspend fun readTrackedDay(session: SessionId, start: Long, end: Long, details: Boolean) =
        withLibrary {
            journalRead(if (details) "Journal.timeDetails" else "Journal.timeSummary") {
                readTrackedDay(session.native(), start, end, details)
            }
        }

    override suspend fun writeTimeTracking(session: SessionId, request: TimeTrackingRequest): GraphResult<TimeTrackingSnapshot> =
        withLibrary { writeTimeTracking(session.native(), request.id, request.change) }

    override suspend fun startJournalLine(session: SessionId, date: String, id: String) = withLibrary {
        startJournalLine(session.native(), date, id)
    }

    override suspend fun createJournalBlock(session: SessionId, date: String, id: String, content: String): GraphResult<CreatedJournalBlock> =
        withLibrary {
            if (content.isBlank()) throw GraphException.Invalid()
            appendJournalBlock(session.native(), date, id, content, false)
            val outline = workspaceJournal(session.native(), date) ?: throw GraphException.NotFound()
            val block = outline.blocks.firstOrNull { it.id == id } ?: throw GraphException.NotFound()
            CreatedJournalBlock(outline.page.id, BlockSnapshot(block.id, block.content, block.revision))
        }

    override suspend fun changeJournalStructure(session: SessionId, date: String, id: String, action: JournalBlockAction) = withLibrary {
        changeJournalStructure(session.native(), date, id, action)
    }

    override suspend fun splitJournalBlock(session: SessionId, date: String, id: String, start: Int, end: Int) = withLibrary {
        if (start < 0 || end < start) throw GraphException.Invalid()
        splitJournalBlock(session.native(), date, id, start.toUInt(), end.toUInt())
    }

    override suspend fun reorderJournalSiblings(session: SessionId, date: String, ids: List<String>, before: String?) =
        withLibrary { reorderJournalSiblings(session.native(), date, ids, before) }

    override suspend fun moveJournalSubtrees(
        session: SessionId, date: String, ids: List<String>, target: String, placement: JournalDropPlacement,
    ) = withLibrary { moveJournalSubtrees(session.native(), date, ids, target, placement) }

    override suspend fun changeJournalIndent(session: SessionId, date: String, ids: List<String>, increase: Boolean) = withLibrary {
        changeJournalIndent(session.native(), date, ids, increase)
    }

    override suspend fun changeJournalTaskStatusWithDateTracked(
        session: SessionId, date: String, id: String, expected: String?, status: String?,
        conversionDate: String,
    ): GraphResult<JournalTaskChangeReceipt> = withLibrary {
        changeJournalTaskStatusWithDateTracked(session.native(), date, id, expected, status, conversionDate)
    }

    override suspend fun undoJournalTaskChange(
        session: SessionId, date: String, id: String, serial: ULong,
    ) = withLibrary { undoJournalTaskChange(session.native(), date, id, serial) }

    override suspend fun setJournalTaskPriority(session: SessionId, date: String, id: String, priority: JournalTaskPriority?) =
        withLibrary { setJournalTaskPriority(session.native(), date, id, priority) }

    override suspend fun undoJournalChange(session: SessionId, date: String) = withLibrary {
        undoJournalChange(session.native(), date)
    }

    override suspend fun redoJournalChange(session: SessionId, date: String) = withLibrary {
        redoJournalChange(session.native(), date)
    }

    override suspend fun listJournalEdits(session: SessionId) = withLibrary {
        journalRead("Journal.recoveryEdits") { listJournalEdits(session.native()) }
    }

    override suspend fun captureJournalEdit(session: SessionId, page: String, base: BlockSnapshot, content: String) = withRecovery {
        captureJournalEdit(session.native(), page, base.native(), content)
    }

    override suspend fun saveJournalEdit(session: SessionId, date: String, base: BlockSnapshot, content: String) = withLibrary {
        saveJournalEdit(session.native(), date, base.native(), content).snapshot()
    }

    override suspend fun discardJournalEdit(session: SessionId, edit: StoredJournalEdit) = withRecovery {
        discardJournalEdit(session.native(), edit)
    }

    override suspend fun listJournalDrafts(session: SessionId) = withLibrary {
        journalRead("Journal.blockDrafts") { listJournalDrafts(session.native()) }
    }

    override suspend fun captureJournalDraft(session: SessionId, id: String, date: String, text: String, todo: Boolean) = withRecovery {
        captureJournalDraft(session.native(), id, date, text, todo)
    }

    override suspend fun discardJournalDraft(session: SessionId, id: String, version: Long) = withRecovery {
        discardJournalDraft(session.native(), id, version)
    }

    suspend fun listDrafts(session: SessionId): GraphResult<List<StoredDraft>> =
        withRecovery { journalRead("Journal.drafts") { listDrafts(session.native()) } }

    suspend fun captureDraft(session: SessionId, base: BlockSnapshot, text: String): GraphResult<StoredDraft> =
        withRecovery { captureDraft(session.native(), base.native(), text) }

    suspend fun discardDraft(session: SessionId, draft: StoredDraft): GraphResult<Unit> =
        withRecovery { discardDraft(session.native(), draft) }

    private suspend fun <T> withRecovery(action: GraphLibrary.() -> T): GraphResult<T> =
        withContext(ioDispatcher) {
            recoveryGate.withLock {
                currentCoroutineContext().ensureActive()
                val handle = library ?: return@withLock GraphResult.Failed(GraphProblem.Closed)
                graphResult { handle.action() }
            }
        }

    suspend fun save(
        session: SessionId,
        expected: BlockSnapshot,
        content: String,
    ): GraphResult<BlockSnapshot> = withLibrary {
        // Retry the original lease/base/intent unchanged. Rust checks the current note under
        // the same lock as the write: only exact base+1 and identical text reconcile a retry.
        saveNote(session.native(), expected.native(), content).snapshot()
    }

    private suspend fun <T> withLibrary(action: GraphLibrary.() -> T): GraphResult<T> =
        withContext(ioDispatcher) {
            gate.withLock {
                currentCoroutineContext().ensureActive()
                if (closed) return@withLock GraphResult.Failed(GraphProblem.Closed)
                graphResult {
                    val handle = library ?: run {
                        val directory = context.noBackupFilesDir
                            ?: return@withLock GraphResult.Failed(GraphProblem.Storage)
                        // Store the handle before returning to the caller's dispatcher, where
                        // cancellation may drop an otherwise successful native result.
                        journalRead("Journal.libraryOpen") { GraphLibrary.open(directory.absolutePath) }
                            .also { library = it }
                    }
                    handle.action()
                }
            }
        }

    suspend fun close() = withContext(ioDispatcher + NonCancellable) {
        gate.withLock {
            closed = true
            val handle = library ?: return@withLock
            recoveryGate.withLock {
                library = null
                graphResult {
                    try {
                        handle.closeLibrary()
                    } finally {
                        handle.destroy()
                    }
                }
            }
            Unit
        }
    }
}

// Trace only the synchronous native call after acquiring the library gate.
// No dates, titles, graph identifiers or user content go into system traces.
private inline fun <T> journalRead(section: String, read: () -> T): T {
    android.os.Trace.beginSection(section)
    return try { read() } finally { android.os.Trace.endSection() }
}

private fun SessionId.native() = NativeSessionId(value)
private fun BlockSnapshot.native() = NativeBlock(BlockId(id), content, revision)
private fun NativeBlock.snapshot() = BlockSnapshot(id.value, content, revision)
private fun NativeNote.snapshot() = NoteSnapshot(GraphId(graphId.value), pageId.value, pageTitle, block.snapshot())
private fun NativeLibrary.snapshot() = LibrarySnapshot(
    graphs.map { LocalGraph(GraphId(it.id.value), it.displayName) },
    lastGraphId?.let { GraphId(it.value) },
    active?.let { ActiveGraph(SessionId(it.sessionId.value), it.note.snapshot()) },
)

private inline fun <T> graphResult(action: () -> T): GraphResult<T> = try {
    GraphResult.Ok(action())
} catch (error: GraphException) {
    GraphResult.Failed(
        when (error) {
            is GraphException.Storage -> GraphProblem.Storage
            is GraphException.Migration -> GraphProblem.Migration
            is GraphException.LegacyDesktopSchema -> GraphProblem.LegacyDesktopSchema
            is GraphException.Invalid -> GraphProblem.Invalid
            is GraphException.Conflict -> GraphProblem.Conflict
            is GraphException.NotFound -> GraphProblem.NotFound
            is GraphException.Closed -> GraphProblem.Closed
            is GraphException.StaleSession -> GraphProblem.StaleSession
            is GraphException.InUse -> GraphProblem.InUse
            is GraphException.Internal -> GraphProblem.Internal
            is GraphException.TimeOrder -> GraphProblem.TimeOrder
            is GraphException.TimeFuture -> GraphProblem.TimeFuture
            is GraphException.TimeAlreadyRunning -> GraphProblem.TimeAlreadyRunning
        },
    )
} catch (error: CancellationException) {
    throw error
} catch (_: LinkageError) {
    // Includes missing/incompatible libraries and failed UniFFI class initialization.
    GraphResult.Failed(GraphProblem.NativeUnavailable)
} catch (_: InternalException) {
    GraphResult.Failed(GraphProblem.Internal)
} catch (_: CharacterCodingException) {
    // UniFFI's UTF-8 encoder rejects malformed UTF-16 instead of replacing it.
    GraphResult.Failed(GraphProblem.Invalid)
} catch (_: Exception) {
    // Never surface exception messages; JNI/UniFFI failures may contain paths or text.
    GraphResult.Failed(GraphProblem.Internal)
}
