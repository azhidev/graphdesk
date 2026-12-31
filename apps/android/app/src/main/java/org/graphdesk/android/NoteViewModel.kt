package org.graphdesk.android

import android.app.Application
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.graphdesk.ffi.StoredDraft
import org.graphdesk.ffi.WorkspacePage
import org.graphdesk.ffi.WorkspacePageCatalogEntry

private const val DRAFT_CAPTURE_DELAY_MS = 700L

internal sealed interface NoteScreenState {
    data object Loading : NoteScreenState
    data class OpenFailed(val problem: GraphProblem) : NoteScreenState
    data class Available(
        val graphs: List<LocalGraph>,
        val editor: NoteEditor?,
        val changingGraph: Boolean = false,
        val graphProblem: GraphProblem? = null,
        val needsGraphRefresh: Boolean = false,
    ) : NoteScreenState {
        val editorFrozen: Boolean get() = changingGraph || needsGraphRefresh
        val canChangeGraph: Boolean get() = !editorFrozen && editor?.blocksGraphChange != true
    }
}

internal data class EditorKey(val sessionId: SessionId, val generation: Long = 0)

internal data class SaveIntent(val base: BlockSnapshot, val content: String)

internal data class NoteEditor(
    val key: EditorKey,
    val note: NoteSnapshot,
    val draft: TextFieldValue = TextFieldValue(note.block.content),
    val work: Work? = null,
    val pendingSave: SaveIntent? = null,
    val saveProblem: GraphProblem? = null,
    val reloadProblem: GraphProblem? = null,
    val recovery: DraftRecovery = DraftRecovery(),
) {
    val dirty: Boolean get() = draft.text != note.block.content
    val composing: Boolean get() = draft.composition != null
    val needsAttention: Boolean
        get() = dirty || pendingSave != null || saveProblem?.requiresReload == true
    val blocksGraphChange: Boolean get() = needsAttention || composing || work != null || recovery.busy
    val canSave: Boolean
        get() = (dirty || pendingSave != null) && !composing && work == null && !recovery.busy &&
            saveProblem?.requiresReload != true
    val canReload: Boolean get() = !composing && work == null && !recovery.busy
    val reviewableDrafts: List<StoredDraft>
        get() = recovery.drafts.filter { !dirty || it != recovery.captured }
    val canReviewDraft: Boolean get() = canReload && !needsAttention
    val needsDraftReview: Boolean get() = !dirty && reviewableDrafts.isNotEmpty()
    val canCaptureDraft: Boolean
        get() = dirty && !composing && work != Work.Reloading &&
            (work != Work.Saving || draft.text != pendingSave?.content) &&
            recovery.ready && !recovery.busy &&
            recovery.problem == null && recovery.captured?.content != draft.text &&
            reviewableDrafts.none { it.revision == note.block.revision && it.base == note.block.content }

    enum class Work { Saving, Reloading }
}

internal data class DraftRecovery(
    val drafts: List<StoredDraft> = emptyList(),
    val captured: StoredDraft? = null,
    val ready: Boolean = false,
    val busy: Boolean = false,
    val problem: GraphProblem? = null,
) {
    fun without(draft: StoredDraft) = copy(
        drafts = drafts.filterNot { it == draft },
        captured = captured?.takeUnless { it == draft },
    )
}

internal class WorkspacePagesCache {
    private val values = mutableMapOf<SessionId, List<WorkspacePage>>()

    @Synchronized fun get(session: SessionId): List<WorkspacePage>? = values[session]
    @Synchronized fun put(session: SessionId, pages: List<WorkspacePage>) { values[session] = pages }
    @Synchronized fun invalidate(session: SessionId) { values.remove(session) }
    @Synchronized fun clear() = values.clear()
}

internal class WorkspacePageCatalogCache(
    private val activeSession: () -> SessionId?,
    private val revision: () -> Long,
) {
    private var session: SessionId? = null
    private var cachedRevision = 0L
    private var entries: List<WorkspacePageCatalogEntry>? = null

    fun isCurrent(request: SessionId, startedAt: Long) =
        request == activeSession() && startedAt == revision()

    @Synchronized fun get(request: SessionId): List<WorkspacePageCatalogEntry>? =
        entries?.takeIf { request == session && isCurrent(request, cachedRevision) }

    @Synchronized fun putIfCurrent(
        request: SessionId, startedAt: Long, pages: List<WorkspacePageCatalogEntry>,
    ) {
        if (!isCurrent(request, startedAt)) return
        session = request
        cachedRevision = startedAt
        entries = pages
    }

    @Synchronized fun clear() {
        session = null
        entries = null
    }
}

internal data class NewPageState(
    val session: SessionId,
    val title: String = "",
    val saving: Boolean = false,
    val problem: GraphProblem? = null,
    val createdId: String? = null,
)

internal class NoteViewModel(application: Application) : AndroidViewModel(application) {
    private val graph = AndroidGraph(application)
    val habits = MobileHabits(graph, viewModelScope)
    val timeTracking = TimeTrackingController(graph, viewModelScope)
    val journalEdits = JournalBlockEditor(graph, viewModelScope)
    private val pagesCache = WorkspacePagesCache()
    private val mutablePagesRevision = MutableStateFlow(0L)
    val pagesRevision = mutablePagesRevision.asStateFlow()
    private val catalogCache = WorkspacePageCatalogCache(::activePageSession) { pagesRevision.value }
    private var catalogPrefetch: Deferred<GraphResult<List<WorkspacePageCatalogEntry>>>? = null
    private val mutableNewPage = MutableStateFlow<NewPageState?>(null)
    val newPage = mutableNewPage.asStateFlow()

    fun cachedWorkspacePages(session: SessionId): List<WorkspacePage>? = pagesCache.get(session)

    private fun pagesChanged(session: SessionId) {
        pagesCache.invalidate(session)
        catalogCache.clear()
        catalogPrefetch = null
        mutablePagesRevision.update { it + 1 }
    }

    /** Prime the Pages destination without delaying the menu or first frame. */
    fun prefetchWorkspacePages(session: SessionId) {
        if (activePageSession() != session || catalogCache.get(session) != null ||
            catalogPrefetch?.isActive == true
        ) return
        val revision = pagesRevision.value
        catalogPrefetch = viewModelScope.async { readPageCatalog(session, revision) }
    }

    private val savedTemplateRevision = MutableStateFlow<Long?>(null)
    val templateRevision = savedTemplateRevision.asStateFlow()
    private val pendingEdits = JournalTemplatePendingStore(application.noBackupFilesDir)
    val templateInputs = JournalTemplateInputController(
        viewModelScope, pendingEdits, ::activeTemplateDay, graph::acceptTemplateInput, ::pagesChanged,
        canSubmit = ::captureFree,
        followUp = journalEdits::acceptTemplateText,
    )

    val journal = JournalController(graph, viewModelScope, CaptureIntegration(
        store = JournalTemplateCaptureStore(application.noBackupFilesDir),
        active = ::activeTemplateDay,
        editFree = { day ->
            pendingEdits.load(day) == null &&
                (templateInputs.pending.value[day] ?: TemplatePending()) == TemplatePending()
        },
        preview = ::capturePreview,
        commit = graph::acceptTemplateInput,
        adopt = { day, attempt, result ->
            pagesChanged(day.session)
            val focus = journalEdits.state.value?.focus
            // The editor consumes only date, page, content and caret for adoption.
            val placement = TemplateIntent(attempt.request, day.date, attempt.page, attempt.revision,
                0u, attempt.content, attempt.content.length)
            (focus == null || focus == result.focusId) && journalEdits.adoptTemplate(day.session, placement, result)
        },
    ))

    private fun captureFree(day: TemplateDay): Boolean {
        val state = journal.state.value ?: return false
        return state.session == day.session && state.graph.value == day.graph && state.ready &&
            day.date !in state.reservedDays
    }

    private suspend fun capturePreview(day: TemplateDay): org.graphdesk.ffi.MobileJournalTemplatePreview? {
        val revision = templateRevision.value
        val read = graph.workspaceJournal(day.session, day.date)
        if (read !is GraphResult.Ok) return null
        val outline = read.value
        val snapshot = templatePreview(day, revision) ?: return null
        return snapshot.takeIf {
            it.page == outline?.page && it.hasBlocks == !outline?.blocks.isNullOrEmpty() &&
                (revision == null || it.config.revision == revision)
        }
    }

    fun activeTemplateDay(day: TemplateDay): Boolean {
        val screen = mutableState.value as? NoteScreenState.Available ?: return false
        val editor = screen.editor ?: return false
        return !cleared && !screen.editorFrozen && editor.key.sessionId == day.session &&
            editor.note.graphId.value == day.graph
    }

    suspend fun templatePreview(day: TemplateDay, revision: Long?): org.graphdesk.ffi.MobileJournalTemplatePreview? {
        if (!activeTemplateDay(day) || revision != templateRevision.value) return null
        val result = graph.journalTemplatePreview(day.session, day.date)
        if (!activeTemplateDay(day) || revision != templateRevision.value) return null
        return (result as? GraphResult.Ok)?.value?.takeIf { it.date == day.date }
    }

    private fun observeTemplateRevision(session: SessionId, revision: Long) {
        if (activePageSession() == session) {
            savedTemplateRevision.update { known -> if (known == null || revision > known) revision else known }
        }
    }

    suspend fun dailyTemplate(session: SessionId) = graph.dailyTemplate(session).also {
        if (it is GraphResult.Ok) observeTemplateRevision(session, it.value.revision)
    }
    suspend fun saveDailyTemplate(session: SessionId, revision: Long, enabled: Boolean,
        today: String, nodes: List<org.graphdesk.ffi.MobileDailyTemplateNode>) =
        graph.saveDailyTemplate(session, revision, enabled, today, nodes).also {
            if (it is GraphResult.Ok) observeTemplateRevision(session, it.value.revision)
        }

    fun cachedPageCatalog(session: SessionId) = catalogCache.get(session)

    fun isCurrentPageRead(session: SessionId, revision: Long) = catalogCache.isCurrent(session, revision)

    suspend fun workspacePageCatalog(session: SessionId, revision: Long): GraphResult<List<WorkspacePageCatalogEntry>> {
        // Join an outstanding menu read. Refresh on subsequent visits, since edits
        // outside Pages can also materialize pages.
        if (!isCurrentPageRead(session, revision)) return GraphResult.Failed(GraphProblem.StaleSession)
        val pending = catalogPrefetch
        catalogPrefetch = null
        val result = if (pending != null && pending.isActive) pending.await() else readPageCatalog(session, revision)
        return if (isCurrentPageRead(session, revision)) result else GraphResult.Failed(GraphProblem.StaleSession)
    }

    private suspend fun readPageCatalog(session: SessionId, revision: Long): GraphResult<List<WorkspacePageCatalogEntry>> {
        val result = graph.workspacePageCatalog(session)
        if (result is GraphResult.Ok) catalogCache.putIfCurrent(session, revision, result.value)
        return result
    }

    suspend fun workspacePages(session: SessionId): GraphResult<List<WorkspacePage>> {
        val revision = pagesRevision.value
        val result = graph.workspacePages(session)
        // Never write a late result into a session that is no longer active.
        if (result is GraphResult.Ok && activePageSession() == session && pagesRevision.value == revision) pagesCache.put(session, result.value)
        return result
    }

    suspend fun workspaceTasks(session: SessionId, query: org.graphdesk.ffi.TaskQuery): GraphResult<org.graphdesk.ffi.TaskPage> =
        graph.workspaceTasks(session, query)

    suspend fun workspaceBlockSearch(session: SessionId, phrase: String) = graph.workspaceBlockSearch(session, phrase)
    suspend fun workspaceHasRelatedPages(session: SessionId, id: String) = graph.workspaceHasRelatedPages(session, id)
    suspend fun workspacePage(session: SessionId, id: String) = graph.workspacePage(session, id)
    suspend fun workspaceRelatedPages(session: SessionId, id: String) = graph.workspaceRelatedPages(session, id)
    suspend fun workspaceRelatedBlockDescendants(session: SessionId, id: String) =
        graph.workspaceRelatedBlockDescendants(session, id)
    suspend fun workspacePageDescendants(session: SessionId, id: String) = graph.workspacePageDescendants(session, id)
    suspend fun parseJournalDateLabel(label: String) = graph.parseJournalDateLabel(label)

    // Keep an accepted create alive across rotation. Only the active Pages
    // dialog can consume the returned identity and navigate to it.
    fun startNewPage(session: SessionId) {
        if (canCreatePage(session) && mutableNewPage.value == null) mutableNewPage.value = NewPageState(session)
    }

    private fun canCreatePage(session: SessionId): Boolean =
        available()?.let { !it.editorFrozen && it.editor?.key?.sessionId == session } == true

    fun editNewPage(session: SessionId, title: String) {
        val draft = mutableNewPage.value ?: return
        if (draft.session == session && !draft.saving && draft.createdId == null) {
            mutableNewPage.value = draft.copy(title = title, problem = null)
        }
    }

    fun dismissNewPage(session: SessionId) {
        val draft = mutableNewPage.value ?: return
        if (draft.session == session && !draft.saving) mutableNewPage.value = null
    }

    fun submitNewPage(session: SessionId) {
        val draft = mutableNewPage.value ?: return
        if (draft.session != session || draft.saving || draft.createdId != null || !canCreatePage(session)) return
        val title = canonicalPageTitle(draft.title)
        if (title == null) {
            mutableNewPage.value = draft.copy(problem = GraphProblem.Invalid)
            return
        }
        val pending = draft.copy(saving = true, problem = null)
        mutableNewPage.value = pending
        viewModelScope.launch {
            val result = createWorkspacePage(session, title)
            if (mutableNewPage.value !== pending) return@launch
            mutableNewPage.value = if (!canCreatePage(session)) {
                draft.copy(problem = GraphProblem.StaleSession)
            } else when (result) {
                is GraphResult.Ok -> draft.copy(createdId = result.value.id)
                is GraphResult.Failed -> draft.copy(problem = result.problem)
            }
        }
    }

    fun takeCreatedPage(session: SessionId): String? {
        val draft = mutableNewPage.value ?: return null
        if (draft.session != session || !canCreatePage(session)) return null
        return draft.createdId?.also { mutableNewPage.value = null }
    }

    suspend fun createWorkspacePage(session: SessionId, title: String) =
        graph.createWorkspacePage(session, title).also {
            if (it is GraphResult.Ok) pagesChanged(session)
        }
    suspend fun ensureWorkspacePagePath(session: SessionId, title: String) =
        graph.ensureWorkspacePagePath(session, title).also {
            if (it is GraphResult.Ok) pagesChanged(session)
        }
    suspend fun renameWorkspacePage(session: SessionId, id: String, title: String) =
        graph.renameWorkspacePage(session, id, title).also {
            if (it is GraphResult.Ok) pagesChanged(session)
        }
    suspend fun workspaceJournal(session: SessionId, date: String) = graph.workspaceJournal(session, date)
    suspend fun readTrackedDay(session: SessionId, start: Long, end: Long, details: Boolean) =
        graph.readTrackedDay(session, start, end, details)

    suspend fun workspaceJournalHistory(session: SessionId, before: String) = graph.workspaceJournalHistory(session, before)
    suspend fun ensureWorkspaceJournal(session: SessionId, date: String) =
        graph.ensureWorkspaceJournal(session, date).also {
            if (it is GraphResult.Ok) pagesChanged(session)
        }

    private fun activePageSession(): SessionId? =
        (mutableState.value as? NoteScreenState.Available)
            ?.takeIf { !it.changingGraph }?.editor?.key?.sessionId

    // Drafts survive configuration changes but are never put into saved instance state.
    private val mutableState = MutableStateFlow<NoteScreenState>(NoteScreenState.Loading)
    val state = mutableState.asStateFlow()
    private var cleared = false // accessed only on Main
    private var captureJob: Job? = null

    init {
        openLibrary()
    }

    fun retryOpen() {
        if (mutableState.value is NoteScreenState.OpenFailed) openLibrary()
    }

    fun addJournalBlock(key: EditorKey, draftId: String) {
        val current = available() ?: return
        val editor = current.editor?.takeIf { it.key == key } ?: return
        if (!current.canChangeGraph || timeTracking.state.value != null) return
        val draft = journal.state.value?.draft?.takeIf { it.id == draftId } ?: return
        val day = TemplateDay(editor.key.sessionId, editor.note.graphId.value, draft.date.toString())
        if (templateInputs.pending.value[day]?.busy == true) return
        journal.add(editor.key.sessionId)
    }

    fun openTimeTracking(key: EditorKey) {
        val current = available() ?: return
        if (!current.canChangeGraph || current.editor?.key != key) return
        timeTracking.enter(key.sessionId)
    }

    fun closeTimeTracking(key: TimeRouteKey, abandonRequestId: String?) {
        val sessionProblem = timeTracking.state.value?.sessionProblem
        if (!timeTracking.leave(key, abandonRequestId)) return
        if (sessionProblem != null) {
            val current = available() ?: return
            mutableState.value = current.copy(graphProblem = sessionProblem, needsGraphRefresh = true)
        }
    }

    private fun openLibrary() {
        mutableState.value = NoteScreenState.Loading
        viewModelScope.launch {
            when (val result = graph.state()) {
                is GraphResult.Failed -> mutableState.value = NoteScreenState.OpenFailed(result.problem)
                is GraphResult.Ok -> {
                    val snapshot = result.value
                    val available = screenWithDrafts(snapshot)
                    val last = snapshot.lastGraphId
                    if (last == null || snapshot.active != null) {
                        mutableState.value = available
                    } else {
                        mutableState.value = available.copy(changingGraph = true)
                        applyGraphChange(available) { graph.openGraph(null, last) }
                    }
                }
            }
        }
    }

    fun openGraph(id: GraphId) = changeGraph { source ->
        graph.openGraph(source, id)
    }

    fun createGraph(name: String) = changeGraph { source ->
        graph.createGraph(source, name)
    }

    fun closeGraph() = changeGraph(requireActive = true) { source ->
        graph.closeGraph(checkNotNull(source))
    }

    fun refreshGraphState() {
        val current = available() ?: return
        if (!current.needsGraphRefresh || current.changingGraph || templateInputs.blocksSwitch) return
        mutableState.value = current.copy(changingGraph = true)
        viewModelScope.launch {
            mutableState.value = reconciledGraphState(current, null)
        }
    }

    private fun changeGraph(
        requireActive: Boolean = false,
        action: suspend (SessionId?) -> GraphResult<LibrarySnapshot>,
    ) {
        val current = mutableState.value as? NoteScreenState.Available ?: return
        if (templateInputs.blocksSwitch || !current.canChangeGraph || journal.blocksGraphChange(current.editor?.note?.graphId)) return
        val source = current.editor?.key?.sessionId
        if (journalEdits.state.value?.takeIf { it.session == source }?.blocksGraphChange == true) return
        if (requireActive && source == null) return
        val tracker = timeTracking.state.value
        if (tracker != null && (tracker.sessionProblem != null || !timeTracking.leave(tracker.key))) return
        mutableState.value = current.copy(changingGraph = true, graphProblem = null)
        viewModelScope.launch { applyGraphChange(current) { action(source) } }
    }

    private suspend fun applyGraphChange(
        previous: NoteScreenState.Available,
        action: suspend () -> GraphResult<LibrarySnapshot>,
    ) {
        try {
            val next = when (val result = action()) {
                is GraphResult.Ok -> screenWithDrafts(result.value, previous.editor)
                is GraphResult.Failed -> reconciledGraphState(previous, result.problem)
            }
            mutableState.value = next
        } catch (cancelled: CancellationException) {
            // An IO result may be lost after Rust has already activated the target. If this
            // owner is still alive, consult Rust instead of replaying the change or assuming
            // the old lease still exists. Teardown runs independently in either case.
            withContext(NonCancellable) {
                if (!cleared) {
                    val reconciled = reconciledGraphState(previous, null)
                    if (!cleared) mutableState.value = reconciled
                }
            }
            throw cancelled
        }
    }

    private suspend fun reconciledGraphState(
        previous: NoteScreenState.Available,
        problem: GraphProblem?,
    ): NoteScreenState.Available = when (val result = graph.state()) {
        is GraphResult.Ok -> screenWithDrafts(result.value, previous.editor).copy(graphProblem = problem)
        is GraphResult.Failed -> previous.copy(
            changingGraph = false,
            graphProblem = result.problem,
            needsGraphRefresh = true,
        )
    }

    fun edit(key: EditorKey, draft: TextFieldValue) {
        val current = available() ?: return
        val editor = current.editor ?: return
        if (key != editor.key || current.editorFrozen || editor.work == NoteEditor.Work.Reloading ||
            editor.needsDraftReview
        ) return
        mutableState.value = current.copy(editor = editor.copy(draft = draft))
        scheduleCapture(key)
    }

    private suspend fun screenWithDrafts(snapshot: LibrarySnapshot, previous: NoteEditor? = null): NoteScreenState.Available {
        val screen = snapshot.toScreen(previous)
        val editor = screen.editor
        if (previous?.key?.sessionId != editor?.key?.sessionId) {
            pagesCache.clear()
            catalogCache.clear()
            catalogPrefetch = null
            mutableNewPage.value = null
            savedTemplateRevision.value = null
            templateInputs.forgetSession()
        }
        return if (editor == null || editor === previous) screen
        else screen.copy(editor = editor.copy(recovery = loadDrafts(editor)))
    }

    private suspend fun loadDrafts(editor: NoteEditor): DraftRecovery =
        when (val result = graph.listDrafts(editor.key.sessionId)) {
            is GraphResult.Ok -> editor.recovery.copy(
                drafts = result.value,
                captured = editor.recovery.captured?.takeIf { it in result.value }
                    ?: result.value.firstOrNull {
                        editor.dirty && it.revision == editor.note.block.revision &&
                            it.base == editor.note.block.content && it.content == editor.draft.text
                    },
                ready = true,
                busy = false,
                problem = null,
            )
            is GraphResult.Failed -> editor.recovery.copy(busy = false, problem = result.problem)
        }

    private fun scheduleCapture(key: EditorKey) {
        if (captureJob?.isActive == true || recoveryEditor(key)?.canCaptureDraft != true) return
        captureJob = viewModelScope.launch {
            delay(DRAFT_CAPTURE_DELAY_MS)
            val editor = recoveryEditor(key)?.takeIf { it.canCaptureDraft }
            if (editor != null) captureDraft(editor)
            captureJob = null
            // Edits arriving during I/O receive their own capture window.
            available()?.editor?.let { scheduleCapture(it.key) }
        }
    }

    private suspend fun captureDraft(editor: NoteEditor) {
        val key = editor.key
        updateEditor(key) { it.copy(recovery = it.recovery.copy(busy = true)) }
        val result = graph.captureDraft(key.sessionId, editor.note.block, editor.draft.text)
        updateEditor(key) { latest ->
            val recovery = latest.recovery
            latest.copy(recovery = when (result) {
                is GraphResult.Ok -> recovery.copy(
                    drafts = listOf(result.value) + recovery.drafts.filterNot {
                        it.revision == result.value.revision && it.base == result.value.base
                    },
                    captured = result.value,
                    busy = false,
                )
                is GraphResult.Failed -> recovery.copy(busy = false, problem = result.problem)
            })
        }
    }

    fun retryRecovery(key: EditorKey) {
        val editor = recoveryEditor(key)?.takeIf { it.canReload && it.recovery.problem != null } ?: return
        updateEditor(key) { it.copy(recovery = it.recovery.copy(busy = true)) }
        viewModelScope.launch {
            val loaded = loadDrafts(editor)
            updateEditor(key) { it.copy(recovery = loaded) }
            scheduleCapture(key)
        }
    }

    fun restoreDraft(key: EditorKey, draft: StoredDraft) {
        val editor = recoveryEditor(key)?.takeIf { it.canReviewDraft && draft in it.reviewableDrafts } ?: return
        if (draft.content == editor.note.block.content) return
        updateEditor(key) {
            it.copy(draft = TextFieldValue(draft.content), recovery = it.recovery.copy(captured = draft))
        }
    }

    fun discardDraft(key: EditorKey, draft: StoredDraft) {
        if (recoveryEditor(key)?.let { it.canReviewDraft && draft in it.reviewableDrafts } != true) return
        updateEditor(key) { it.copy(recovery = it.recovery.copy(busy = true)) }
        viewModelScope.launch {
            val result = graph.discardDraft(key.sessionId, draft)
            updateEditor(key) { it.copy(recovery = it.recovery.afterRemoval(draft, result).copy(busy = false)) }
        }
    }

    private fun recoveryEditor(key: EditorKey): NoteEditor? =
        available()?.takeUnless { it.editorFrozen }?.editor?.takeIf { it.key == key }

    fun save(key: EditorKey) {
        val current = available() ?: return
        val editor = current.editor ?: return
        if (key != editor.key || current.editorFrozen || !editor.canSave) return

        val intent = editor.pendingSave ?: SaveIntent(editor.note.block, editor.draft.text)
        mutableState.value = current.copy(editor = editor.copy(
            work = NoteEditor.Work.Saving,
            pendingSave = intent,
            saveProblem = null,
            reloadProblem = null,
        ))
        viewModelScope.launch {
            try {
                val priorDraft = editor.recovery.captured
                // Replace an earlier capture of this same working draft before
                // saving its newer text. Only the exact saved capture is cleared.
                if (editor.pendingSave == null && editor.canCaptureDraft && priorDraft != null &&
                    priorDraft.revision == intent.base.revision && priorDraft.base == intent.base.content
                ) {
                    captureDraft(editor)
                }
                val captured = recoveryEditor(key)?.recovery?.captured?.takeIf { it.content == intent.content }
                val result = graph.save(key.sessionId, intent.base, intent.content)
                val cleanup = if (result is GraphResult.Ok && captured != null) {
                    graph.discardDraft(key.sessionId, captured)
                } else null
                updateEditor(key) { latest ->
                    when (result) {
                        // Keep the entire current editor value, including selection, composing
                        // text, or a new draft typed while saving the prior value.
                        is GraphResult.Ok -> latest.copy(
                            note = latest.note.copy(block = result.value),
                            work = null,
                            pendingSave = null,
                            recovery = if (captured != null && cleanup != null) {
                                latest.recovery.afterRemoval(captured, cleanup)
                            } else latest.recovery,
                        )
                        is GraphResult.Failed -> {
                            // Invalid input on initial submission did not write; let the
                            // user correct it rather than repeatedly retrying bad input.
                            val invalidInput = result.problem == GraphProblem.Invalid && editor.pendingSave == null
                            latest.copy(
                                work = null,
                                pendingSave = if (invalidInput) null else intent,
                                saveProblem = result.problem,
                            )
                        }
                    }
                }
                scheduleCapture(key)
            } catch (cancelled: CancellationException) {
                // The native write may have finished. Leave the exact intent for Retry.
                if (!cleared) updateEditor(key) { it.copy(work = null) }
                throw cancelled
            }
        }
    }

    fun reload(key: EditorKey, discardConfirmed: Boolean) {
        val current = available() ?: return
        val editor = current.editor ?: return
        if (key != editor.key || current.editorFrozen || !editor.canReload) return
        if (editor.needsAttention && !discardConfirmed) return

        mutableState.value = current.copy(editor = editor.copy(work = NoteEditor.Work.Reloading, reloadProblem = null))
        viewModelScope.launch {
            try {
                val result = graph.read(key.sessionId)
                val captured = editor.recovery.captured?.takeIf { discardConfirmed }
                val cleanup = if (result is GraphResult.Ok && captured != null) {
                    graph.discardDraft(key.sessionId, captured)
                } else null
                updateEditor(key) { latest ->
                    when (result) {
                        // Retire callbacks from the old text field, even on the same lease.
                        is GraphResult.Ok -> {
                            val recovery = if (captured != null && cleanup != null) {
                                latest.recovery.afterRemoval(captured, cleanup)
                            } else latest.recovery
                            if (cleanup is GraphResult.Failed) latest.copy(work = null, recovery = recovery)
                            else NoteEditor(
                                key.copy(generation = key.generation + 1), result.value,
                                recovery = recovery.copy(captured = null),
                            )
                        }
                        is GraphResult.Failed -> latest.copy(work = null, reloadProblem = result.problem)
                    }
                }
            } catch (cancelled: CancellationException) {
                if (!cleared) updateEditor(key) { it.copy(work = null) }
                throw cancelled
            }
        }
    }

    private fun available() = (mutableState.value as? NoteScreenState.Available)
        ?.takeIf { timeTracking.state.value == null }

    private inline fun updateEditor(key: EditorKey, update: (NoteEditor) -> NoteEditor) {
        val current = available() ?: return
        val editor = current.editor ?: return
        if (editor.key == key) mutableState.value = current.copy(editor = update(editor))
    }

    override fun onCleared() {
        cleared = true
        val repository = graph
        // viewModelScope is cancelled on clear. This one-shot job waits behind any in-flight
        // synchronous native call, then closes and destroys the library off Main.
        CoroutineScope(Dispatchers.IO).launch { repository.close() }
        super.onCleared()
    }
}

private fun DraftRecovery.afterRemoval(draft: StoredDraft, result: GraphResult<Unit>) = when (result) {
    is GraphResult.Ok -> without(draft)
    is GraphResult.Failed -> copy(problem = result.problem)
}

private fun LibrarySnapshot.toScreen(previous: NoteEditor? = null) = NoteScreenState.Available(
    graphs = graphs,
    editor = active?.let { activeGraph ->
        previous?.takeIf { it.key.sessionId == activeGraph.sessionId }
            ?: NoteEditor(EditorKey(activeGraph.sessionId), activeGraph.note)
    },
)
