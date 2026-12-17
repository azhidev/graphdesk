package org.graphdesk.android

import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.graphdesk.ffi.TrackedInterval
import org.graphdesk.ffi.TimeTrackingChange
import org.graphdesk.ffi.TimeActivityReport
import org.graphdesk.ffi.TimeTrackingSnapshot
import java.time.Clock
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

internal interface TimeTrackingRepository {
    suspend fun readTimeTracking(session: SessionId, historyOffset: UInt): GraphResult<TimeTrackingSnapshot>
    suspend fun readTimeReport(session: SessionId, boundaries: List<Long>): GraphResult<List<TimeActivityReport>>
    suspend fun writeTimeTracking(session: SessionId, request: TimeTrackingRequest): GraphResult<TimeTrackingSnapshot>
}

internal data class TimeTrackingRequest(val id: String, val change: TimeTrackingChange)
internal data class TimeRouteKey(val session: SessionId, val generation: Long)

internal data class TimeTrackingState(
    val key: TimeRouteKey,
    val zone: ZoneId,
    val snapshot: TimeTrackingSnapshot? = null,
    val draft: TimeTrackingDraft? = null,
    val work: Work? = null,
    val pending: TimeTrackingRequest? = null,
    val formError: TimeFormError? = null,
    val readProblem: GraphProblem? = null,
    val writeProblem: GraphProblem? = null,
) {
    enum class Work { Reading, LoadingMore, Writing }

    val reloadRequired: Boolean get() = writeProblem?.requiresReload == true
    val sessionProblem: GraphProblem?
        get() = listOfNotNull(readProblem, writeProblem).firstOrNull {
            it == GraphProblem.Closed || it == GraphProblem.StaleSession
        }
    val canLeave: Boolean get() = draft == null && pending == null && work != Work.Writing
    val canAbandonWrite: Boolean get() = pending != null && work == null
    val canEditDraft: Boolean get() = work == null && pending == null && !reloadRequired && sessionProblem == null
    val canCancelDraft: Boolean get() = draft != null && work == null && pending == null
    val canSaveDraft: Boolean get() = canEditDraft && draft?.composing == false
    val canAct: Boolean get() = snapshot != null && draft == null && canEditDraft
    val canReload: Boolean
        get() = work == null && pending == null && sessionProblem == null && (draft == null || reloadRequired)
}

/** Main-confined, owned by the same ViewModel and native lease as the note. */
internal class TimeTrackingController(
    private val repository: TimeTrackingRepository,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val mutableState = MutableStateFlow<TimeTrackingState?>(null)
    val state = mutableState.asStateFlow()
    private var generation = 0L
    private var readJob: Job? = null

    fun enter(session: SessionId, zone: ZoneId = ZoneId.systemDefault()) {
        if (state.value != null) return
        val route = TimeTrackingState(TimeRouteKey(session, ++generation), zone)
        mutableState.value = route
        read(route, more = false)
    }

    fun leave(key: TimeRouteKey, abandonRequestId: String? = null): Boolean {
        val route = current(key) ?: return false
        if (abandonRequestId == null) {
            if (!route.canLeave) return false
        } else if (!route.canAbandonWrite || route.pending?.id != abandonRequestId) return false
        mutableState.value = null // Retire the route before cancelling a read.
        readJob?.cancel()
        readJob = null
        return true
    }

    suspend fun readReport(key: TimeRouteKey, boundaries: List<Long>): GraphResult<List<TimeActivityReport>> {
        if (current(key) == null) return GraphResult.Failed(GraphProblem.StaleSession)
        val result = repository.readTimeReport(key.session, boundaries)
        return if (current(key) != null) result else GraphResult.Failed(GraphProblem.StaleSession)
    }

    fun reload(key: TimeRouteKey) {
        val route = current(key)?.takeIf { it.canReload } ?: return
        read(route, more = false)
    }

    fun loadMore(key: TimeRouteKey) {
        val route = current(key)?.takeIf { it.canAct && it.snapshot?.hasMoreHistory == true } ?: return
        read(route, more = true)
    }

    private fun read(route: TimeTrackingState, more: Boolean) {
        val base = route.snapshot
        val offset = if (more) checkNotNull(base).history.size.toUInt() else 0u
        val key = route.key
        mutableState.value = route.copy(
            work = if (more) TimeTrackingState.Work.LoadingMore else TimeTrackingState.Work.Reading,
            readProblem = null,
        )
        readJob = scope.launch {
            try {
                var result = repository.readTimeTracking(key.session, offset)
                if (more && base != null && result is GraphResult.Ok) {
                    val page = result.value
                    val existingIds = base.history.mapTo(HashSet()) { it.id }
                    // Offset pagination assumes unchanged ordering. If drift is visible,
                    // do not stitch pages from different versions of the graph together.
                    result = if (page.activities != base.activities || page.running != base.running ||
                        page.history.any { it.id in existingIds } || page.history.isEmpty() && page.hasMoreHistory
                    ) repository.readTimeTracking(key.session, 0u)
                    else GraphResult.Ok(page.copy(history = base.history + page.history))
                }
                if (current(key) == null) return@launch
                mutableState.value = when (result) {
                    is GraphResult.Ok -> route.copy(
                        snapshot = result.value, draft = null, work = null, formError = null,
                        writeProblem = null, readProblem = null,
                    )
                    is GraphResult.Failed -> route.copy(work = null, readProblem = result.problem)
                }
            } catch (cancelled: CancellationException) {
                if (current(key) != null) {
                    mutableState.value = route.copy(work = null, readProblem = GraphProblem.Internal)
                }
                throw cancelled
            }
        }
    }

    fun addActivity(key: TimeRouteKey) = begin(key) {
        TimeTrackingDraft.Activity(++generation)
    }

    fun addInterval(key: TimeRouteKey, activityId: String, calendar: WorkspaceCalendar = WorkspaceCalendar.Gregorian) = begin(key) { route ->
        if (route.snapshot?.activities?.none { it.id == activityId } != false) return@begin null
        TimeTrackingDraft.Interval(
            id = ++generation, activityId = activityId, original = null,
            start = TimeEndpoint.fromMillis(clock.instant().truncatedTo(ChronoUnit.MINUTES).toEpochMilli(), route.zone, calendar),
            calendar = calendar,
        )
    }

    fun editInterval(key: TimeRouteKey, id: String, revision: Long, calendar: WorkspaceCalendar = WorkspaceCalendar.Gregorian) = begin(key) { route ->
        val snapshot = checkNotNull(route.snapshot)
        val interval = snapshot.running.firstOrNull { it.id == id && it.revision == revision }
            ?: snapshot.history.firstOrNull { it.id == id && it.revision == revision } ?: return@begin null
        TimeTrackingDraft.Interval(
            id = ++generation, activityId = interval.activityId, original = interval,
            start = TimeEndpoint.fromMillis(interval.startMs, route.zone, calendar),
            end = interval.endMs?.let { TimeEndpoint.fromMillis(it, route.zone, calendar) } ?: TimeEndpoint(),
            leaveRunning = interval.endMs == null,
            calendar = calendar,
        )
    }

    fun chooseStartTime(key: TimeRouteKey, activityId: String, calendar: WorkspaceCalendar) = begin(key) { route ->
        val snapshot = checkNotNull(route.snapshot)
        if (snapshot.activities.none { it.id == activityId } || snapshot.running.any { it.activityId == activityId }) {
            return@begin null
        }
        manualTime(route, activityId, null, calendar)
    }

    fun chooseEndTime(key: TimeRouteKey, intervalId: String, revision: Long, calendar: WorkspaceCalendar) = begin(key) { route ->
        val running = route.snapshot?.running?.firstOrNull { it.id == intervalId && it.revision == revision }
            ?: return@begin null
        manualTime(route, running.activityId, running, calendar)
    }

    fun correctStartTime(key: TimeRouteKey, intervalId: String, revision: Long, calendar: WorkspaceCalendar) = begin(key) { route ->
        val running = route.snapshot?.running?.firstOrNull { it.id == intervalId && it.revision == revision }
            ?: return@begin null
        manualTime(route, running.activityId, running, calendar, correctStart = true)
    }

    private fun manualTime(
        route: TimeTrackingState, activityId: String, running: TrackedInterval?, calendar: WorkspaceCalendar,
        correctStart: Boolean = false,
    ): TimeTrackingDraft.ManualTime {
        val now = clock.millis()
        val initial = if (correctStart) checkNotNull(running).startMs else now
        return TimeTrackingDraft.ManualTime(
            ++generation, activityId, running, now, calendar,
            choice = if (correctStart) ManualTimeChoice.Custom else ManualTimeChoice.FiveMinutes,
            custom = TimeEndpoint.fromMillis(initial, route.zone, calendar),
            correctStart = correctStart,
        )
    }

    fun selectManualTime(key: TimeRouteKey, id: Long, choice: ManualTimeChoice) =
        changeDraft<TimeTrackingDraft.ManualTime>(key, id) { it.copy(choice = choice) }

    fun editManualTime(key: TimeRouteKey, id: Long, value: TextFieldValue) =
        changeDraft<TimeTrackingDraft.ManualTime>(key, id) { it.copy(custom = it.custom.edit(value)) }

    fun chooseManualOffset(key: TimeRouteKey, id: Long, offset: ZoneOffset) =
        changeDraft<TimeTrackingDraft.ManualTime>(key, id) { it.copy(custom = it.custom.copy(offset = offset)) }

    private fun begin(key: TimeRouteKey, draft: (TimeTrackingState) -> TimeTrackingDraft?) {
        val route = current(key)?.takeIf { it.canAct } ?: return
        val newDraft = draft(route) ?: return
        mutableState.value = route.copy(draft = newDraft, formError = null, writeProblem = null)
    }

    fun editName(key: TimeRouteKey, draftId: Long, value: TextFieldValue) =
        changeDraft<TimeTrackingDraft.Activity>(key, draftId) { it.copy(name = value) }

    fun editEndpoint(key: TimeRouteKey, draftId: Long, field: TimeField, value: TextFieldValue) =
        changeDraft<TimeTrackingDraft.Interval>(key, draftId) { it.withEndpoint(field, it.endpoint(field).edit(value)) }

    fun chooseOffset(key: TimeRouteKey, draftId: Long, field: TimeField, offset: ZoneOffset) =
        changeDraft<TimeTrackingDraft.Interval>(key, draftId) { it.withEndpoint(field, it.endpoint(field).copy(offset = offset)) }

    fun leaveRunning(key: TimeRouteKey, draftId: Long, checked: Boolean) =
        changeDraft<TimeTrackingDraft.Interval>(key, draftId) { it.copy(leaveRunning = checked) }

    private inline fun <reified T : TimeTrackingDraft> changeDraft(
        key: TimeRouteKey, draftId: Long, transform: (T) -> T,
    ) {
        val route = current(key)?.takeIf { it.canEditDraft } ?: return
        val before = (route.draft as? T)?.takeIf { it.id == draftId } ?: return
        val after = transform(before)
        val changed = when {
            before is TimeTrackingDraft.Activity && after is TimeTrackingDraft.Activity -> before.name.text != after.name.text
            before is TimeTrackingDraft.Interval && after is TimeTrackingDraft.Interval ->
                before.start.value.text != after.start.value.text || before.start.offset != after.start.offset ||
                    before.end.value.text != after.end.value.text || before.end.offset != after.end.offset ||
                    before.leaveRunning != after.leaveRunning
            before is TimeTrackingDraft.ManualTime && after is TimeTrackingDraft.ManualTime ->
                before.choice != after.choice || before.custom.value.text != after.custom.value.text ||
                    before.custom.offset != after.custom.offset
            else -> false
        }
        mutableState.value = route.copy(
            draft = after,
            formError = route.formError.takeUnless { changed },
            writeProblem = route.writeProblem.takeUnless { changed },
        )
    }

    fun cancelDraft(key: TimeRouteKey, draftId: Long) {
        val route = current(key)?.takeIf { it.canCancelDraft && it.draft?.id == draftId } ?: return
        mutableState.value = route.copy(
            draft = null, formError = null, writeProblem = route.writeProblem.takeIf { route.reloadRequired },
        )
    }

    fun saveDraft(key: TimeRouteKey, draftId: Long) {
        val route = current(key)?.takeIf { it.canSaveDraft && it.draft?.id == draftId } ?: return
        when (val submission = checkNotNull(route.draft).submission(route.zone, clock.millis())) {
            is TimeFormSubmission.Invalid -> mutableState.value = route.copy(formError = submission.error, writeProblem = null)
            is TimeFormSubmission.Valid -> submit(route, submission.change)
        }
    }

    fun start(key: TimeRouteKey, activityId: String) {
        val route = current(key)?.takeIf { it.canAct } ?: return
        val snapshot = checkNotNull(route.snapshot)
        if (snapshot.activities.none { it.id == activityId }) return
        if (snapshot.running.any { it.activityId == activityId }) {
            mutableState.value = route.copy(writeProblem = GraphProblem.TimeAlreadyRunning)
            return
        }
        submit(route, TimeTrackingChange.Start(activityId))
    }

    fun end(key: TimeRouteKey, intervalId: String, revision: Long) {
        val route = current(key)?.takeIf { it.canAct } ?: return
        if (route.snapshot?.running?.any { it.id == intervalId && it.revision == revision } != true) return
        submit(route, TimeTrackingChange.End(intervalId, revision))
    }

    private fun submit(route: TimeTrackingState, change: TimeTrackingChange) =
        write(route, TimeTrackingRequest(UUID.randomUUID().toString(), change))

    fun retryWrite(key: TimeRouteKey) {
        val route = current(key)?.takeIf { it.work == null } ?: return
        write(route, route.pending ?: return)
    }

    private fun write(route: TimeTrackingState, request: TimeTrackingRequest) {
        val writing = route.copy(
            work = TimeTrackingState.Work.Writing, pending = request,
            readProblem = null, writeProblem = null, formError = null,
        )
        mutableState.value = writing
        val key = route.key
        scope.launch {
            try {
                val result = repository.writeTimeTracking(key.session, request)
                if (current(key) == null) return@launch
                mutableState.value = when (result) {
                    // Rust acknowledges and returns page one atomically. Never retain a
                    // previous tail page after the completed history may have moved.
                    is GraphResult.Ok -> writing.copy(snapshot = result.value, draft = null, work = null, pending = null)
                    is GraphResult.Failed -> writing.copy(
                        work = null,
                        pending = request.takeUnless { result.problem.definitelyRejected },
                        writeProblem = result.problem,
                    )
                }
            } catch (cancelled: CancellationException) {
                // Cancellation can lose delivery after the native transaction commits.
                if (current(key) != null) mutableState.value = writing.copy(work = null, writeProblem = GraphProblem.Internal)
                throw cancelled
            }
        }
    }

    private fun current(key: TimeRouteKey): TimeTrackingState? = state.value?.takeIf { it.key == key }
}

private val GraphProblem.definitelyRejected: Boolean
    get() = requiresReload || this == GraphProblem.Invalid || this == GraphProblem.TimeOrder ||
        this == GraphProblem.TimeAlreadyRunning || this == GraphProblem.TimeFuture
