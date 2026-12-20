package org.graphdesk.android

import android.icu.text.DateFormat
import android.icu.util.Calendar
import android.icu.util.GregorianCalendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import androidx.compose.runtime.staticCompositionLocalOf
import org.graphdesk.ffi.WorkspacePage
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

internal enum class WorkspaceCalendar(val label: Int, val icuName: String) {
    Gregorian(R.string.time_report_gregorian, "gregory"),
    Persian(R.string.time_report_persian, "persian"),
}

internal val LocalWorkspaceCalendar = staticCompositionLocalOf { WorkspaceCalendar.Gregorian }

internal fun workspaceCalendar(selection: WorkspaceCalendar?, language: Locale): WorkspaceCalendar =
    selection ?: if (language.language == "fa") WorkspaceCalendar.Persian else WorkspaceCalendar.Gregorian

private fun WorkspaceCalendar.locale(locale: Locale): ULocale =
    ULocale.Builder().setLocale(ULocale.forLocale(locale))
        .setUnicodeLocaleKeyword("ca", icuName)
        .build()

internal fun WorkspaceCalendar.civilCalendar(date: LocalDate): Calendar =
    newCalendar().apply { timeInMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }

private fun WorkspaceCalendar.newCalendar(): Calendar =
    Calendar.getInstance(TimeZone.GMT_ZONE, locale(Locale.ROOT))

internal fun Calendar.civilDate(): LocalDate =
    Instant.ofEpochMilli(timeInMillis).atOffset(ZoneOffset.UTC).toLocalDate()

internal fun WorkspaceCalendar.formatter(skeleton: String, locale: Locale, zone: ZoneId): DateFormat =
    DateFormat.getInstanceForSkeleton(skeleton, locale(locale)).apply {
        (calendar as? GregorianCalendar)?.gregorianChange = Date(Long.MIN_VALUE)
        val fixed = zone.normalized() as? ZoneOffset
        timeZone = if (fixed == ZoneOffset.UTC) TimeZone.GMT_ZONE
            else TimeZone.getTimeZone(if (fixed == null) zone.id else "GMT${fixed.id}")
    }

internal fun DateFormat.formatCivilDay(day: LocalDate): String =
    format(Date.from(day.atStartOfDay(ZoneOffset.UTC).toInstant()))

internal fun WorkspaceCalendar.formatDay(day: LocalDate, locale: Locale, skeleton: String = "EEEEyMMMMd"): String =
    formatter(skeleton, locale, ZoneOffset.UTC).formatCivilDay(day)

internal fun WorkspaceCalendar.numericDate(day: LocalDate): String {
    if (this == WorkspaceCalendar.Gregorian) return day.toString()
    val fields = civilCalendar(day)
    return String.format(Locale.ROOT, "%04d-%02d-%02d", fields.get(Calendar.EXTENDED_YEAR),
        fields.get(Calendar.MONTH) + 1, fields.get(Calendar.DAY_OF_MONTH))
}

internal enum class JournalSeason { Spring, Summer, Autumn, Winter }

/** Fixed northern-temperate scenes keyed to the displayed civil calendar, not the clock or locale. */
internal fun WorkspaceCalendar.journalSeason(day: LocalDate): JournalSeason? = when (this) {
    WorkspaceCalendar.Gregorian -> when (day.monthValue) {
        in 3..5 -> JournalSeason.Spring
        in 6..8 -> JournalSeason.Summer
        in 9..11 -> JournalSeason.Autumn
        else -> JournalSeason.Winter
    }
    WorkspaceCalendar.Persian -> {
        val month = try {
            civilCalendar(day).get(Calendar.MONTH) + 1
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: ArithmeticException) {
            null
        }
        when (month) {
            in 1..3 -> JournalSeason.Spring
            in 4..6 -> JournalSeason.Summer
            in 7..9 -> JournalSeason.Autumn
            in 10..12 -> JournalSeason.Winter
            else -> null
        }
    }
}

private val datePattern = Regex("""([0-9]{4})([-/])([0-9]{2})\2([0-9]{2})""")

internal fun normalizeCalendarDigits(input: String): String = buildString(input.length) {
    for (char in input) {
        val digit = Character.digit(char, 10)
        append(if (digit < 0) char else '0' + digit)
    }
}

internal fun WorkspaceCalendar.parseNumericDate(input: String): LocalDate? {
    val match = datePattern.matchEntire(normalizeCalendarDigits(input)) ?: return null
    val (yearText, _, monthText, dayText) = match.destructured
    val year = yearText.toInt()
    val month = monthText.toInt()
    val day = dayText.toInt()
    return try {
        if (this == WorkspaceCalendar.Gregorian) LocalDate.of(year, month, day)
        else newCalendar().apply {
            isLenient = false
            clear()
            set(Calendar.EXTENDED_YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
        }.civilDate()
    } catch (_: DateTimeException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun WorkspacePage.calendarTitle(calendar: WorkspaceCalendar, locale: Locale): String =
    journalDate?.let { calendar.formatDay(LocalDate.parse(it), locale) } ?: title

internal fun WorkspacePage.matchesCalendarPage(query: String, calendar: WorkspaceCalendar, locale: Locale): Boolean {
    val text = normalizeCalendarDigits(query.trim())
    if (normalizeCalendarDigits(title).contains(text, ignoreCase = true)) return true
    val date = journalDate?.let(LocalDate::parse) ?: return false
    val numericQuery = text.replace('/', '-')
    return date.toString().contains(numericQuery) ||
        calendar.numericDate(date).contains(numericQuery) ||
        normalizeCalendarDigits(calendar.formatDay(date, locale)).contains(text, ignoreCase = true)
}
