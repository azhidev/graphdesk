package org.graphdesk.android

import android.content.Context
import android.icu.util.Calendar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

internal data class TimeReportSettings(
    val fixedZone: String? = null,
) {
    fun zone(): ZoneId = fixedZone?.let(ZoneId::of) ?: ZoneId.systemDefault()
}

internal class TimeReportPreferences(context: Context) {
    private val store = context.getSharedPreferences("time_report", Context.MODE_PRIVATE)

    fun read() = TimeReportSettings(
        fixedZone = store.getString("zone", null)?.takeIf { it in ZoneId.getAvailableZoneIds() },
    )

    fun save(settings: TimeReportSettings) {
        store.edit().putString("zone", settings.fixedZone).apply()
    }
}

/** Calendar arithmetic uses civil dates. Only the day boundaries use the report time zone. */
internal data class TimeReportMonth(
    val first: LocalDate,
    val next: LocalDate,
    val calendar: WorkspaceCalendar,
    val zone: ZoneId,
) {
    val days: Int get() = (next.toEpochDay() - first.toEpochDay()).toInt()

    fun boundaries(): List<Long> = (0..days).map { day ->
        first.plusDays(day.toLong()).timeReportBoundary(zone)
    }

    fun move(offset: Int): TimeReportMonth {
        if (calendar == WorkspaceCalendar.Gregorian) {
            val start = first.plusMonths(offset.toLong())
            return copy(first = start, next = start.plusMonths(1))
        }
        val date = calendar.civilCalendar(first)
        date.add(Calendar.MONTH, offset)
        return containing(date.civilDate(), calendar, zone)
    }

    fun label(locale: Locale): String = calendar.formatDay(first, locale, "yMMMM")

    companion object {
        fun containing(at: Instant, calendar: WorkspaceCalendar, zone: ZoneId): TimeReportMonth =
            containing(at.atZone(zone).toLocalDate(), calendar, zone)

        fun containing(day: LocalDate, calendar: WorkspaceCalendar, zone: ZoneId): TimeReportMonth {
            if (calendar == WorkspaceCalendar.Gregorian) {
                val first = day.withDayOfMonth(1)
                return TimeReportMonth(first, first.plusMonths(1), calendar, zone)
            }
            val date = calendar.civilCalendar(day)
            date.set(Calendar.DAY_OF_MONTH, 1)
            val first = date.civilDate()
            date.add(Calendar.MONTH, 1)
            return TimeReportMonth(first, date.civilDate(), calendar, zone)
        }
    }
}

internal fun LocalDate.timeReportBoundary(zone: ZoneId): Long =
    atStartOfDay(zone).toInstant().toEpochMilli()

internal fun runningReportDuration(startMs: Long?, boundaries: List<Long>, nowMs: Long): Long {
    if (startMs == null) return 0L
    val start = maxOf(startMs, boundaries.first())
    val end = minOf(nowMs, boundaries.last())
    return if (end > start) end - start else 0L
}
