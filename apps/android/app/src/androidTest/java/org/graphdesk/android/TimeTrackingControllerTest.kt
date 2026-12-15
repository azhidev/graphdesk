package org.graphdesk.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.graphdesk.ffi.TimeTrackingChange
import org.graphdesk.ffi.TimeTrackingSnapshot
import org.graphdesk.ffi.TrackedActivity
import org.graphdesk.ffi.TrackedInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TimeTrackingControllerTest {
    @Test
    fun historyUsesLocalStartDayAndRealElapsedTime() {
        val tehran = ZoneId.of("Asia/Tehran")
        val start = Instant.parse("2026-12-02T20:25:00Z").toEpochMilli()
        val overnight = HistoryTiming(start, start + 900_000, tehran)
        assertEquals(LocalDate.of(2026, 12, 2), overnight.start.toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 3), overnight.end.toLocalDate())
        assertEquals(Duration.ofMinutes(15), overnight.elapsed)
        assertTrue(overnight.needsFullTimestamps)

        val sameDay = HistoryTiming(start, start + 19_000, tehran)
        assertEquals(Duration.ofSeconds(19), sameDay.elapsed)
        assertFalse(sameDay.needsFullTimestamps)
    }

    @Test
    fun historyKeepsBothOffsetsWhenLocalClockRepeats() {
        val zone = ZoneId.of("America/New_York")
        val start = Instant.parse("2026-11-01T05:15:00Z").toEpochMilli()
        val timing = HistoryTiming(start, start + 3_600_000, zone)
        assertEquals(timing.start.toLocalDateTime(), timing.end.toLocalDateTime())
        assertNotEquals(timing.start.offset, timing.end.offset)
        assertEquals(Duration.ofHours(1), timing.elapsed)
        assertTrue(timing.needsFullTimestamps)
    }

    @Test
    fun formRequiresExplicitSaveAndRetryPreservesIntentUntilAcknowledged() = runBlocking {
        withTimeout(5_000) {
            val repo = FakeRepository()
            val model = TimeTrackingController(repo, this)
            model.enter(session, ZoneOffset.UTC)
            val route = model.ready().key
            assertEquals(Read(session, 0u), repo.reads.receive())
            model.addActivity(route)
            val id = checkNotNull(model.state.value?.draft).id
            assertFalse(model.leave(route))

            model.saveDraft(route, id)
            assertEquals(TimeFormError.Name, model.state.value?.formError)
            model.editName(route, id, TextFieldValue("Name", composition = TextRange(0, 4)))
            model.saveDraft(route, id)
            assertNull(model.state.value?.work)
            assertTrue(repo.writes.tryReceive().isFailure)

            model.editName(route, id, TextFieldValue("Study 🌱"))
            assertEquals(empty, model.state.value?.snapshot)
            assertNull(model.state.value?.pending)
            assertTrue(repo.writes.tryReceive().isFailure)

            model.saveDraft(route, id)
            model.saveDraft(route, id)
            val first = repo.writes.receive()
            assertEquals(session, first.session)
            assertEquals(TimeTrackingChange.AddActivity("Study 🌱"), first.request.change)
            assertEquals(UUID.fromString(first.request.id).toString(), first.request.id)
            assertEquals(empty, model.state.value?.snapshot)
            assertFalse(model.leave(route))

            first.result.complete(GraphResult.Failed(GraphProblem.Storage))
            assertEquals(first.request, model.ready().pending)
            assertEquals(empty, model.state.value?.snapshot)
            model.editName(route, id, TextFieldValue("Must not replace the pending intent"))
            model.cancelDraft(route, id)
            model.reload(route)
            assertEquals(TimeTrackingDraft.Activity(id, TextFieldValue("Study 🌱")), model.state.value?.draft)

            model.retryWrite(route)
            val retry = repo.writes.receive()
            assertEquals(first.request, retry.request)
            val acknowledged = empty.copy(activities = listOf(TrackedActivity("a", "Study 🌱")))
            retry.result.complete(GraphResult.Ok(acknowledged))
            assertEquals(acknowledged, model.ready().snapshot)
            assertNull(model.state.value?.draft)
            assertNull(model.state.value?.pending)
            assertTrue(repo.writes.tryReceive().isFailure)
            assertTrue(model.leave(route))
        }
    }

    @Test
    fun manualIntervalValidatesDatesAndSecondOpenWithoutLosingDraft() = runBlocking {
        withTimeout(5_000) {
            val activity = TrackedActivity("a", "Writing")
            val start = Instant.parse("2026-11-10T23:50:00Z").toEpochMilli()
            val existing = TrackedInterval("running", activity.id, start - 1_000L, null, 1L)
            val repo = FakeRepository(empty.copy(activities = listOf(activity), running = listOf(existing)))
            val model = TimeTrackingController(repo, this)
            model.enter(session, ZoneOffset.UTC)
            val route = model.ready().key
            model.start(route, activity.id)
            assertEquals(GraphProblem.TimeAlreadyRunning, model.state.value?.writeProblem)
            assertTrue(repo.writes.tryReceive().isFailure)
            model.addInterval(route, activity.id)
            val id = checkNotNull(model.state.value?.draft).id
            model.editEndpoint(route, id, TimeField.Start, TextFieldValue("2026-11-10 23:50"))
            model.editEndpoint(route, id, TimeField.End, TextFieldValue("2026-11-10 00:05"))
            model.saveDraft(route, id)
            assertEquals(TimeFormError.ReverseRange, model.state.value?.formError)
            assertTrue(repo.writes.tryReceive().isFailure)

            model.leaveRunning(route, id, true)
            model.saveDraft(route, id)
            val rejected = repo.writes.receive()
            assertEquals(TimeTrackingChange.AddInterval(activity.id, start, null), rejected.request.change)
            rejected.result.complete(GraphResult.Failed(GraphProblem.TimeAlreadyRunning))
            val after = model.ready()
            assertEquals(GraphProblem.TimeAlreadyRunning, after.writeProblem)
            assertNull(after.pending)
            assertEquals(id, after.draft?.id)
            assertEquals(listOf(existing), after.snapshot?.running)

            model.leaveRunning(route, id, false)
            model.editEndpoint(route, id, TimeField.End, TextFieldValue("2026-11-11 00:05"))
            model.saveDraft(route, id)
            val corrected = repo.writes.receive()
            val end = Instant.parse("2026-11-11T00:05:00Z").toEpochMilli()
            assertEquals(TimeTrackingChange.AddInterval(activity.id, start, end), corrected.request.change)
            assertNotEquals(rejected.request.id, corrected.request.id)
            val acknowledged = checkNotNull(after.snapshot).copy(
                history = listOf(TrackedInterval("overnight", activity.id, start, end, 1L)),
            )
            corrected.result.complete(GraphResult.Ok(acknowledged))
            assertEquals(acknowledged, model.ready().snapshot)
        }
    }

    @Test
    fun confirmedAbandonmentReopensFromStorageWithoutReplaying() = runBlocking {
        withTimeout(5_000) {
            val activity = TrackedActivity("a", "Review")
            val initial = empty.copy(activities = listOf(activity))
            val repo = FakeRepository(initial)
            val model = TimeTrackingController(repo, this)
            model.enter(session, ZoneOffset.UTC)
            val route = model.ready().key
            model.start(route, activity.id)
            val write = repo.writes.receive()
            val persisted = initial.copy(running = listOf(TrackedInterval("i", activity.id, 1_234L, null, 1L)))
            repo.page = persisted
            assertFalse(model.leave(route, write.request.id)) // Cannot abandon an in-flight call.
            write.result.complete(GraphResult.Failed(GraphProblem.Internal))
            assertEquals(initial, model.ready().snapshot)
            assertFalse(model.leave(route))
            assertFalse(model.leave(route, "old confirmation"))
            assertTrue(model.leave(route, write.request.id))
            assertNull(model.state.value)

            model.enter(session, ZoneOffset.UTC)
            val reopened = model.ready()
            assertNotEquals(route, reopened.key)
            assertEquals(persisted, reopened.snapshot)
            assertNull(reopened.pending)
            assertTrue(repo.writes.tryReceive().isFailure)
        }
    }

    @Test
    fun conflictRequiresReloadAndOldRouteCannotActOnReplacement() = runBlocking {
        withTimeout(5_000) {
            val activity = TrackedActivity("a", "Reading")
            val original = TrackedInterval("i", activity.id, 1_234L, 3_456L, 7L)
            val firstPage = empty.copy(activities = listOf(activity), history = listOf(original), hasMoreHistory = true)
            val repo = FakeRepository(firstPage)
            val model = TimeTrackingController(repo, this)
            model.enter(session, ZoneOffset.UTC)
            val route = model.ready().key
            assertEquals(Read(session, 0u), repo.reads.receive())
            val older = original.copy(id = "older")
            repo.page = firstPage.copy(history = listOf(older), hasMoreHistory = false)
            model.loadMore(route)
            assertEquals(Read(session, 1u), repo.reads.receive())
            assertEquals(listOf(original, older), model.ready().snapshot?.history)

            model.editInterval(route, original.id, original.revision)
            val id = checkNotNull(model.state.value?.draft).id
            model.editEndpoint(route, id, TimeField.End, TextFieldValue("1970-01-01 00:15"))
            model.saveDraft(route, id)
            val write = repo.writes.receive()
            assertEquals(TimeTrackingChange.EditInterval(original.id, 7L, 1_234L, 900_000L), write.request.change)
            write.result.complete(GraphResult.Failed(GraphProblem.Conflict))
            assertTrue(model.ready().reloadRequired)
            model.saveDraft(route, id)
            assertTrue(repo.writes.tryReceive().isFailure)

            val refreshed = firstPage.copy(history = listOf(original.copy(revision = 8L)))
            repo.page = refreshed
            model.reload(route)
            assertEquals(Read(session, 0u), repo.reads.receive())
            assertEquals(refreshed, model.ready().snapshot)
            assertNull(model.state.value?.draft)
            assertTrue(model.leave(route))

            val otherSession = SessionId("other")
            repo.page = empty
            model.enter(otherSession, ZoneOffset.UTC)
            assertEquals(Read(otherSession, 0u), repo.reads.receive())
            assertNotEquals(route, model.ready().key)
            model.start(route, activity.id)
            model.addActivity(route)
            assertNull(model.state.value?.draft)
            assertTrue(repo.writes.tryReceive().isFailure)
        }
    }

    @Test
    fun pickerWallTimeUsesTheSelectedCalendarAndPreservesMidnightAndDstValidation() {
        val zone = ZoneId.of("America/New_York")
        for (calendar in WorkspaceCalendar.entries) {
            fun endpoint(dateTime: String): TimeEndpoint {
                val local = java.time.LocalDateTime.parse(dateTime)
                return TimeEndpoint(TimeEndpoint.pickerValue(local, calendar)).also {
                    assertEquals(local, it.local(calendar))
                }
            }
            assertEquals(TimeEndpoint.Resolution.Valid(Instant.parse("2026-05-03T04:00:00Z").toEpochMilli()),
                endpoint("2026-05-03T00:00").resolve(zone, calendar))
            assertEquals(TimeEndpoint.Resolution.Invalid(TimeInputError.Gap),
                endpoint("2026-03-08T02:30").resolve(zone, calendar))
            assertEquals(TimeEndpoint.Resolution.Invalid(TimeInputError.ChooseOffset),
                endpoint("2026-11-01T01:15:12.345").resolve(zone, calendar))
        }
    }

    @Test
    fun pickingDateAndTimePreservesTheOtherFieldInBothCalendars() {
        val date = LocalDate.of(2026, 5, 3)
        val noon = java.time.LocalTime.NOON
        val exactTime = java.time.LocalTime.parse("23:48:17.125")
        for (calendar in WorkspaceCalendar.entries) {
            val dateOnly = TimeEndpoint(TimeEndpoint().pickDate(date, calendar))
            assertEquals(TimeEndpointParts(date, null), dateOnly.parts(calendar))
            assertEquals(TimeEndpoint.Resolution.Invalid(TimeInputError.Format), dateOnly.resolve(ZoneOffset.UTC, calendar))
            val withTime = dateOnly.edit(dateOnly.pickTime(exactTime, date.plusDays(2), calendar))
            assertEquals(date.atTime(exactTime), withTime.local(calendar))
            val nextDay = withTime.edit(withTime.pickDate(date.plusDays(1), calendar))
            assertEquals(date.plusDays(1).atTime(exactTime), nextDay.local(calendar))
            val clockFirst = TimeEndpoint().pickTime(noon, date, calendar)
            assertEquals(date.atTime(noon), TimeEndpoint(clockFirst).local(calendar))
        }
    }

    @Test
    fun strictLocalInputHandlesLeapDaysGapsAndBothFoldOffsets() {
        val zone = ZoneId.of("America/New_York")
        fun endpoint(text: String) = TimeEndpoint(TextFieldValue(text))
        assertEquals(TimeEndpoint.Resolution.Invalid(TimeInputError.Format), endpoint("2026-02-29 12:15").resolve(zone))
        assertEquals(TimeEndpoint.Resolution.Invalid(TimeInputError.Format), endpoint("2026-11-01 24:00").resolve(zone))
        assertEquals(TimeEndpoint.Resolution.Invalid(TimeInputError.Format), endpoint("+999999999-01-01 00:00").resolve(zone))
        assertEquals(TimeEndpoint.Resolution.Invalid(TimeInputError.Gap), endpoint("2026-03-08 02:15").resolve(zone))
        val fold = endpoint("2026-11-01 01:15:13.456")
        assertEquals(TimeEndpoint.Resolution.Invalid(TimeInputError.ChooseOffset), fold.resolve(zone))
        val millis = Instant.parse("2026-11-01T05:15:13.456Z").toEpochMilli()
        assertEquals(listOf(ZoneOffset.ofHours(-4), ZoneOffset.ofHours(-5)), fold.offsets(zone))
        assertEquals(TimeEndpoint.Resolution.Valid(millis), fold.copy(offset = ZoneOffset.ofHours(-4)).resolve(zone))
        val second = TimeEndpoint.fromMillis(millis + 3_600_000L, zone)
        assertEquals(fold.value.text, second.value.text)
        assertEquals(TimeEndpoint.Resolution.Valid(millis + 3_600_000L), second.resolve(zone))
    }

    @Test
    fun normalStartAndEndStillSendCurrentTimeCommands() = runBlocking {
        withTimeout(5_000) {
            val a = TrackedActivity("a", "Writing")
            val repo = FakeRepository(empty.copy(activities = listOf(a)))
            val model = TimeTrackingController(repo, this)
            model.enter(session, ZoneOffset.UTC)
            val key = model.ready().key
            model.start(key, a.id)
            val start = repo.writes.receive()
            assertEquals(TimeTrackingChange.Start(a.id), start.request.change)
            val active = TrackedInterval("running", a.id, 1000, null, 0)
            start.result.complete(GraphResult.Ok(repo.page.copy(running = listOf(active))))
            model.ready()
            model.end(key, active.id, active.revision)
            val end = repo.writes.receive()
            assertEquals(TimeTrackingChange.End(active.id, active.revision), end.request.change)
            end.result.complete(GraphResult.Ok(repo.page))
            assertNull(model.ready().draft)
        }
    }

    @Test
    fun manualPresetsAreFrozenAtOpenAndCancelSendsNoWrite() = runBlocking {
        withTimeout(5_000) {
            val a = TrackedActivity("a", "Writing")
            val now = Instant.parse("2026-12-10T00:02:00Z")
            val repo = FakeRepository(empty.copy(activities = listOf(a)))
            val model = TimeTrackingController(repo, this, Clock.fixed(now, ZoneOffset.UTC))
            model.enter(session, ZoneOffset.UTC)
            val key = model.ready().key
            model.chooseStartTime(key, a.id, WorkspaceCalendar.Gregorian)
            val first = model.state.value?.draft as TimeTrackingDraft.ManualTime
            assertEquals(TimeEndpoint.Resolution.Valid(now.toEpochMilli() - 300_000), first.resolve(ZoneOffset.UTC))
            model.cancelDraft(key, first.id)
            assertNull(model.state.value?.draft)
            assertTrue(repo.writes.tryReceive().isFailure)

            model.chooseStartTime(key, a.id, WorkspaceCalendar.Gregorian)
            val id = checkNotNull(model.state.value?.draft).id
            model.selectManualTime(key, id, ManualTimeChoice.TenMinutes)
            assertTrue(repo.writes.tryReceive().isFailure)
            model.saveDraft(key, id)
            val write = repo.writes.receive()
            assertEquals(TimeTrackingChange.StartAt(a.id, now.toEpochMilli() - 600_000), write.request.change)
            write.result.complete(GraphResult.Ok(repo.page))
            assertNull(model.ready().draft)
        }
    }

    @Test
    fun manualEndValidatesCustomInputAndSendsAnOvernightTimestamp() = runBlocking {
        withTimeout(5_000) {
            val a = TrackedActivity("a", "Writing")
            val now = Instant.parse("2026-12-10T00:08:00Z")
            val start = Instant.parse("2026-12-09T23:57:00Z").toEpochMilli()
            val active = TrackedInterval("running", a.id, start, null, 2)
            val repo = FakeRepository(empty.copy(activities = listOf(a), running = listOf(active)))
            val model = TimeTrackingController(repo, this, Clock.fixed(now, ZoneOffset.UTC))
            model.enter(session, ZoneOffset.UTC)
            val key = model.ready().key
            model.chooseEndTime(key, active.id, active.revision, WorkspaceCalendar.Gregorian)
            val draft = model.state.value?.draft as TimeTrackingDraft.ManualTime
            val preset = draft.submission(ZoneOffset.UTC, now.toEpochMilli()) as TimeFormSubmission.Valid
            assertEquals(TimeTrackingChange.EndAt(active.id, 2, now.toEpochMilli() - 300_000), preset.change)
            model.selectManualTime(key, draft.id, ManualTimeChoice.Custom)
            val errors = listOf(
                "invalid" to TimeFormError.Field(TimeField.End, TimeInputError.Format),
                "2026-12-10 00:09" to TimeFormError.FutureTime,
                "2026-12-09 23:56" to TimeFormError.ReverseRange,
            )
            for ((input, error) in errors) {
                model.editManualTime(key, draft.id, TextFieldValue(input))
                model.saveDraft(key, draft.id)
                assertEquals(error, model.state.value?.formError)
                assertTrue(repo.writes.tryReceive().isFailure)
            }
            model.editManualTime(key, draft.id, TextFieldValue("2026-12-10 00:02"))
            model.saveDraft(key, draft.id)
            val write = repo.writes.receive()
            val end = Instant.parse("2026-12-10T00:02:00Z").toEpochMilli()
            assertEquals(TimeTrackingChange.EndAt(active.id, 2, end), write.request.change)
            val completed = active.copy(endMs = end, revision = 3)
            write.result.complete(GraphResult.Ok(repo.page.copy(running = emptyList(), history = listOf(completed))))
            val stored = checkNotNull(model.ready().snapshot).history.single()
            assertEquals(Duration.ofMinutes(5), HistoryTiming(stored.startMs, checkNotNull(stored.endMs), ZoneOffset.UTC).elapsed)
        }
    }

    @Test
    fun correctingARunningStartPreviewsTheStoredValueAndCancelSendsNoWrite() = runBlocking {
        withTimeout(5_000) {
            val activity = TrackedActivity("a", "Writing")
            val now = Instant.parse("2026-12-10T00:08:00Z")
            val original = Instant.parse("2026-12-10T00:01:23.456Z").toEpochMilli()
            val active = TrackedInterval("running", activity.id, original, null, 2)
            val repo = FakeRepository(empty.copy(activities = listOf(activity), running = listOf(active)))
            val model = TimeTrackingController(repo, this, Clock.fixed(now, ZoneOffset.UTC))
            model.enter(session, ZoneOffset.UTC)
            val key = model.ready().key
            val calendar = WorkspaceCalendar.Gregorian

            model.correctStartTime(key, active.id, 1, calendar)
            assertNull(model.state.value?.draft)
            model.correctStartTime(key, active.id, active.revision, calendar)
            val first = model.state.value?.draft as TimeTrackingDraft.ManualTime
            assertEquals(ManualTimeChoice.Custom, first.choice)
            assertEquals(TimeField.Start, first.field)
            assertEquals(TimeEndpoint.Resolution.Valid(original), first.resolve(ZoneOffset.UTC))
            model.selectManualTime(key, first.id, ManualTimeChoice.TenMinutes)
            val preset = model.state.value?.draft as TimeTrackingDraft.ManualTime
            assertEquals(TimeEndpoint.Resolution.Valid(now.toEpochMilli() - 600_000), preset.resolve(ZoneOffset.UTC))
            model.cancelDraft(key, first.id)
            assertNull(model.state.value?.draft)
            assertEquals(listOf(active), model.state.value?.snapshot?.running)
            assertTrue(repo.writes.tryReceive().isFailure)

            model.correctStartTime(key, active.id, active.revision, calendar)
            val id = checkNotNull(model.state.value?.draft).id
            model.editManualTime(key, id, TextFieldValue("2026-12-10 00:09"))
            model.saveDraft(key, id)
            assertEquals(TimeFormError.FutureTime, model.state.value?.formError)
            assertTrue(repo.writes.tryReceive().isFailure)
            model.editManualTime(key, id, TextFieldValue("2026-12-10 00:04:17.125"))
            model.saveDraft(key, id)
            val savedStart = Instant.parse("2026-12-10T00:04:17.125Z").toEpochMilli()
            val write = repo.writes.receive()
            assertEquals(TimeTrackingChange.EditInterval(active.id, active.revision, savedStart, null), write.request.change)
            val corrected = active.copy(startMs = savedStart, revision = 3)
            write.result.complete(GraphResult.Ok(repo.page.copy(running = listOf(corrected))))
            assertEquals(listOf(corrected), model.ready().snapshot?.running)
        }
    }

    private val session = SessionId("graph session")
    private val empty = TimeTrackingSnapshot(emptyList(), emptyList(), emptyList(), false)

    private suspend fun TimeTrackingController.ready() = state.filterNotNull().first { it.work == null }

    private data class Read(val session: SessionId, val offset: UInt)
    private data class Write(
        val session: SessionId,
        val request: TimeTrackingRequest,
        val result: CompletableDeferred<GraphResult<TimeTrackingSnapshot>> = CompletableDeferred(),
    )

    private inner class FakeRepository(var page: TimeTrackingSnapshot = empty) : TimeTrackingRepository {
        val reads = Channel<Read>(Channel.UNLIMITED)
        val writes = Channel<Write>(Channel.UNLIMITED)

        override suspend fun readTimeTracking(session: SessionId, historyOffset: UInt): GraphResult<TimeTrackingSnapshot> {
            reads.send(Read(session, historyOffset))
            return GraphResult.Ok(page)
        }

        override suspend fun readTimeReport(session: SessionId, boundaries: List<Long>) =
            GraphResult.Ok(emptyList<org.graphdesk.ffi.TimeActivityReport>())

        override suspend fun writeTimeTracking(session: SessionId, request: TimeTrackingRequest): GraphResult<TimeTrackingSnapshot> {
            val call = Write(session, request)
            writes.send(call)
            return call.result.await()
        }
    }
}
