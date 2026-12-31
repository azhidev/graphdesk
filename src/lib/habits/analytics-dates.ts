import { calendarDate, dateLabel, type Calendar, type DateFields } from '../dates.ts';
import type { AnalyticsPeriod } from '../extensions/habits-contracts.ts';

export type CustomAnalyticsPeriod = Extract<AnalyticsPeriod, { kind: 'custom' }>;

/** Preserve civil-day identity across presentation calendars. Rust owns the
 * actual midnight boundaries and applies the habit's saved zone. */
export function customAnalyticsPeriod(start: DateFields, end: DateFields, calendar: Calendar): CustomAnalyticsPeriod {
  return { kind:'custom', start:calendarDate(start, calendar), end:calendarDate(end, calendar) };
}

/** Validate picker bounds only; no UTC reporting instants are sent to Rust. */
export function analyticsDateIssue({ start, end }: CustomAnalyticsPeriod): 'order' | 'range' | null {
  if (start > end) return 'order';
  if (start < '0001-01-01' || end > '9999-12-30') return 'range';
  // Measure the number of civil labels, not the actual elapsed time in a zone.
  return (Date.parse(end) - Date.parse(start)) / 86400000 >= 3660 ? 'range' : null;
}

export function analyticsDayLabel(day: string, calendar: Calendar, language: 'en' | 'fa'): string {
  try { return dateLabel(day, calendar, language); }
  catch { return dateLabel(day, 'gregorian', language); }
}
