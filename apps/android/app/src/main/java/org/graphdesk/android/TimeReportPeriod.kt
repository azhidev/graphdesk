package org.graphdesk.android

import android.content.Context
import android.icu.text.DateFormat
import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

internal enum class ReportCalendar { Gregorian, Persian }

internal data class TimeReportSettings(
    val calendar: ReportCalendar = ReportCalendar.Gregorian,
    val fixedZone: String? = null,
) {
    fun zone(): ZoneId = fixedZone?.let(ZoneId::of) ?: ZoneId.systemDefault()
}

internal class TimeReportPreferences(context: Context) {
    private val store = context.getSharedPreferences("time_report", Context.MODE_PRIVATE)

    fun read() = TimeReportSettings(
        calendar = ReportCalendar.entries.firstOrNull { it.name == store.getString("calendar", null) }
            ?: ReportCalendar.Gregorian,
        fixedZone = store.getString("zone", null)?.takeIf { it in ZoneId.getAvailableZoneIds() },
    )

    fun save(settings: TimeReportSettings) {
        store.edit().putString("calendar", settings.calendar.name).putString("zone", settings.fixedZone).apply()
    }
}

/** Calendar arithmetic uses civil dates. Only the day boundaries use the report time zone. */
internal data class TimeReportMonth(
    val first: LocalDate,
    val next: LocalDate,
    val calendar: ReportCalendar,
    val zone: ZoneId,
) {
    val days: Int get() = (next.toEpochDay() - first.toEpochDay()).toInt()

    fun boundaries(): List<Long> = (0..days).map { day ->
        first.plusDays(day.toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
    }

    fun move(offset: Int): TimeReportMonth {
        if (calendar == ReportCalendar.Gregorian) {
            val start = first.plusMonths(offset.toLong())
            return copy(first = start, next = start.plusMonths(1))
        }
        val date = calendar.civilCalendar(first)
        date.add(Calendar.MONTH, offset)
        return containing(date.civilDate(), calendar, zone)
    }

    fun label(locale: Locale): String {
        val formatter = DateFormat.getInstanceForSkeleton("yMMMM", calendar.locale(locale))
        formatter.timeZone = TimeZone.GMT_ZONE
        return formatter.format(Date(first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()))
    }

    companion object {
        fun containing(at: Instant, calendar: ReportCalendar, zone: ZoneId): TimeReportMonth =
            containing(at.atZone(zone).toLocalDate(), calendar, zone)

        fun containing(day: LocalDate, calendar: ReportCalendar, zone: ZoneId): TimeReportMonth {
            if (calendar == ReportCalendar.Gregorian) {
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

private fun ReportCalendar.locale(locale: Locale): ULocale =
    ULocale.Builder().setLocale(ULocale.forLocale(locale))
        .setUnicodeLocaleKeyword("ca", if (this == ReportCalendar.Persian) "persian" else "gregory")
        .build()

private fun ReportCalendar.civilCalendar(date: LocalDate): Calendar =
    Calendar.getInstance(TimeZone.GMT_ZONE, locale(Locale.ROOT)).apply {
        timeInMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

private fun Calendar.civilDate(): LocalDate =
    Instant.ofEpochMilli(timeInMillis).atOffset(ZoneOffset.UTC).toLocalDate()

internal fun runningReportDuration(startMs: Long?, boundaries: List<Long>, nowMs: Long): Long {
    if (startMs == null) return 0L
    val start = maxOf(startMs, boundaries.first())
    val end = minOf(nowMs, boundaries.last())
    return if (end > start) end - start else 0L
}
