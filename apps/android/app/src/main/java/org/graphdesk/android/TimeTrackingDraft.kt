package org.graphdesk.android

import androidx.compose.ui.text.input.TextFieldValue
import org.graphdesk.ffi.TimeTrackingChange
import org.graphdesk.ffi.TrackedInterval
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.DecimalStyle
import java.time.format.ResolverStyle
import java.util.Locale

private val inputDateTime = DateTimeFormatter.ofPattern("HH:mm[:ss[.SSS]]", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)
private val fullDateTime = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.ROOT)

internal enum class TimeField { Start, End }
internal enum class TimeInputError { Format, Gap, ChooseOffset }

internal data class TimeEndpointParts(val date: LocalDate?, val time: LocalTime?) {
    fun withFallback(fallback: LocalDateTime): LocalDateTime =
        LocalDateTime.of(date ?: fallback.toLocalDate(), time ?: fallback.toLocalTime())
}

internal fun LocalTime.clockLabel(locale: Locale = Locale.ROOT): String {
    val formatted = fullDateTime.withDecimalStyle(DecimalStyle.of(locale)).format(this)
    return when {
        nano != 0 -> formatted
        second != 0 -> formatted.dropLast(4)
        else -> formatted.dropLast(7)
    }
}

internal fun parseClockPart(value: String, maximum: Int): Int? {
    val digits = normalizeCalendarDigits(value.trim())
    return digits.takeIf { it.length in 1..2 && it.all { digit -> digit in '0'..'9' } }
        ?.toIntOrNull()?.takeIf { it <= maximum }
}

internal fun LocalTime.withClockMinute(hour: Int, minute: Int): LocalTime =
    if (this.hour == hour && this.minute == minute) this else LocalTime.of(hour, minute)

internal data class TimeEndpoint(val value: TextFieldValue = TextFieldValue(""), val offset: ZoneOffset? = null) {
    fun parts(calendar: WorkspaceCalendar): TimeEndpointParts {
        val text = value.text.trim()
        val date = calendar.parseNumericDate(text.substringBefore(' '))
        val time = try {
            LocalTime.parse(normalizeCalendarDigits(text.substringAfter(' ', "")), inputDateTime)
        } catch (_: DateTimeParseException) {
            null
        }
        return TimeEndpointParts(date, time)
    }

    fun local(calendar: WorkspaceCalendar): LocalDateTime? {
        val (date, time) = parts(calendar)
        return if (date != null && time != null) date.atTime(time) else null
    }

    fun offsets(zone: ZoneId, calendar: WorkspaceCalendar = WorkspaceCalendar.Gregorian): List<ZoneOffset> =
        local(calendar)?.let { zone.rules.getValidOffsets(it) }.orEmpty()

    fun resolve(zone: ZoneId, calendar: WorkspaceCalendar = WorkspaceCalendar.Gregorian): Resolution {
        val dateTime = local(calendar) ?: return Resolution.Invalid(TimeInputError.Format)
        val offsets = zone.rules.getValidOffsets(dateTime)
        if (offsets.isEmpty()) return Resolution.Invalid(TimeInputError.Gap)
        val selected = offsets.singleOrNull() ?: offset?.takeIf { it in offsets }
            ?: return Resolution.Invalid(TimeInputError.ChooseOffset)
        return try {
            Resolution.Valid(dateTime.toInstant(selected).toEpochMilli())
        } catch (_: ArithmeticException) {
            Resolution.Invalid(TimeInputError.Format)
        }
    }

    fun edit(value: TextFieldValue) = TimeEndpoint(value, offset.takeIf { value.text == this.value.text })

    fun pickDate(date: LocalDate, calendar: WorkspaceCalendar): TextFieldValue {
        val time = value.text.trim().substringAfter(' ', "")
        val day = calendar.numericDate(date)
        return TextFieldValue(if (time.isEmpty()) day else "$day $time")
    }

    fun pickTime(time: LocalTime, fallbackDate: LocalDate, calendar: WorkspaceCalendar): TextFieldValue {
        val day = value.text.trim().substringBefore(' ').ifEmpty { calendar.numericDate(fallbackDate) }
        return TextFieldValue("$day ${time.clockLabel()}")
    }

    sealed interface Resolution {
        data class Invalid(val reason: TimeInputError) : Resolution
        data class Valid(val ms: Long) : Resolution
    }

    companion object {
        // The picker edits wall time. Resolution below still rejects gaps and requires a fold offset.
        fun pickerValue(local: LocalDateTime, calendar: WorkspaceCalendar): TextFieldValue {
            return TextFieldValue("${calendar.numericDate(local.toLocalDate())} ${local.toLocalTime().clockLabel()}")
        }

        fun fromMillis(ms: Long, zone: ZoneId, calendar: WorkspaceCalendar = WorkspaceCalendar.Gregorian): TimeEndpoint {
            val local = Instant.ofEpochMilli(ms).atZone(zone)
            return TimeEndpoint(pickerValue(local.toLocalDateTime(), calendar), local.offset)
        }
    }
}

internal enum class ManualTimeChoice(val minutesAgo: Long?) {
    FiveMinutes(5), TenMinutes(10), Custom(null),
}

internal sealed interface TimeTrackingDraft {
    val id: Long
    val composing: Boolean

    data class Activity(override val id: Long, val name: TextFieldValue = TextFieldValue("")) : TimeTrackingDraft {
        override val composing: Boolean get() = name.composition != null
    }

    data class ManualTime(
        override val id: Long,
        val activityId: String,
        val running: TrackedInterval?,
        val openedAtMs: Long,
        val calendar: WorkspaceCalendar,
        val choice: ManualTimeChoice = ManualTimeChoice.FiveMinutes,
        val custom: TimeEndpoint,
        val correctStart: Boolean = false,
    ) : TimeTrackingDraft {
        val field get() = if (running == null || correctStart) TimeField.Start else TimeField.End
        override val composing get() = choice == ManualTimeChoice.Custom && custom.value.composition != null

        fun resolve(zone: ZoneId): TimeEndpoint.Resolution = choice.minutesAgo?.let {
            TimeEndpoint.Resolution.Valid(openedAtMs - it * 60_000L)
        } ?: custom.resolve(zone, calendar)

        fun submission(zone: ZoneId, nowMs: Long): TimeFormSubmission {
            val result = resolve(zone)
            if (result is TimeEndpoint.Resolution.Invalid) {
                return TimeFormSubmission.Invalid(TimeFormError.Field(field, result.reason))
            }
            val ms = (result as TimeEndpoint.Resolution.Valid).ms
            if (ms > nowMs) return TimeFormSubmission.Invalid(TimeFormError.FutureTime)
            val change = when {
                running == null -> TimeTrackingChange.StartAt(activityId, ms)
                correctStart -> TimeTrackingChange.EditInterval(running.id, running.revision, ms, null)
                ms < running.startMs -> return TimeFormSubmission.Invalid(TimeFormError.ReverseRange)
                else -> TimeTrackingChange.EndAt(running.id, running.revision, ms)
            }
            return TimeFormSubmission.Valid(change)
        }
    }

    data class Interval(
        override val id: Long,
        val activityId: String,
        val original: TrackedInterval?,
        val start: TimeEndpoint,
        val end: TimeEndpoint = TimeEndpoint(),
        val leaveRunning: Boolean = false,
        val calendar: WorkspaceCalendar = WorkspaceCalendar.Gregorian,
    ) : TimeTrackingDraft {
        override val composing: Boolean
            get() = start.value.composition != null || (!leaveRunning && end.value.composition != null)

        fun endpoint(field: TimeField) = if (field == TimeField.Start) start else end
        fun withEndpoint(field: TimeField, input: TimeEndpoint) =
            if (field == TimeField.Start) copy(start = input) else copy(end = input)
    }
}

internal sealed interface TimeFormError {
    data object Name : TimeFormError
    data object ReverseRange : TimeFormError
    data object FutureTime : TimeFormError
    data class Field(val field: TimeField, val reason: TimeInputError) : TimeFormError
}

internal sealed interface TimeFormSubmission {
    data class Valid(val change: TimeTrackingChange) : TimeFormSubmission
    data class Invalid(val error: TimeFormError) : TimeFormSubmission
}

internal fun TimeTrackingDraft.submission(zone: ZoneId, nowMs: Long): TimeFormSubmission {
    when (this) {
        is TimeTrackingDraft.ManualTime -> return submission(zone, nowMs)
        is TimeTrackingDraft.Activity -> {
            if (name.text.isBlank()) return TimeFormSubmission.Invalid(TimeFormError.Name)
            return TimeFormSubmission.Valid(TimeTrackingChange.AddActivity(name.text))
        }
        is TimeTrackingDraft.Interval -> {
            val startResult = start.resolve(zone, calendar)
            if (startResult is TimeEndpoint.Resolution.Invalid) {
                return TimeFormSubmission.Invalid(TimeFormError.Field(TimeField.Start, startResult.reason))
            }
            val startMs = (startResult as TimeEndpoint.Resolution.Valid).ms
            val endMs = if (leaveRunning) null else when (val endResult = end.resolve(zone, calendar)) {
                is TimeEndpoint.Resolution.Invalid ->
                    return TimeFormSubmission.Invalid(TimeFormError.Field(TimeField.End, endResult.reason))
                is TimeEndpoint.Resolution.Valid -> endResult.ms
            }
            if (endMs != null && endMs < startMs) return TimeFormSubmission.Invalid(TimeFormError.ReverseRange)
            return TimeFormSubmission.Valid(
                if (original == null) TimeTrackingChange.AddInterval(activityId, startMs, endMs)
                else TimeTrackingChange.EditInterval(original.id, original.revision, startMs, endMs),
            )
        }
    }
}
