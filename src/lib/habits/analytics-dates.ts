import { calendarDate, dateLabel, type Calendar, type DateFields } from '../dates.ts';
import type { AnalyticsPeriod } from '../extensions/habits-contracts.ts';

/** Preserve civil-day identity across presentation calendars. Rust owns the
 * actual midnight boundaries and applies the habit's saved zone. */
export function customAnalyticsPeriod(start: DateFields, end: DateFields, calendar: Calendar): AnalyticsPeriod {
  return { kind:'custom', start:calendarDate(start, calendar), end:calendarDate(end, calendar) };
}

export function analyticsDayLabel(day: string, calendar: Calendar, language: 'en' | 'fa'): string {
  try { return dateLabel(day, calendar, language); }
  catch { return dateLabel(day, 'gregorian', language); }
}
