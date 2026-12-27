/** Headless Habits API v1. Instants are integer Unix seconds UTC, not locale
 * strings. Consumers must reuse IDs on retry and compare mutation revisions. */
export type HabitKind = 'positive' | 'negative';
export type EventKind = 'completion' | 'lapse' | 'confirmation';
export interface HabitSchedule {
  anchor: number; every: number; unit: 'hours' | 'days' | 'weeks' | 'months' | 'years';
  mode?: 'fixed' | 'after_completion';
  /** New create: omit/null to snapshot Settings/system. Updates preserve the
   * existing zone when omitted. Legacy stored definitions without this are UTC. */
  timezone?: string | null;
}
export interface HabitDefinition {
  name: string; kind: HabitKind; schedule: HabitSchedule | null; archived?: boolean; native_notifications?: boolean;
  /** Informational local clock (HH:mm[:ss], returned as HH:mm:ss) for
   * positive-habit timeliness eligibility, not a schedule deadline. */
  due_clock?: string | null;
  /** IANA zone for negative analytics; legacy definitions without a zone use UTC. */
  negative_timezone?: string | null;
}
export interface Habit { id: string; revision: number; definition: HabitDefinition }
export interface HabitCreate { id: string; definition: HabitDefinition }
export interface HabitEventInput {
  id: string; habit_id: string;
  /** Omission defaults to lapse, suitable for negative habits only. */
  kind?: EventKind; occurred_at: number; period_start: number | null; period_end: number | null;
}
export interface HabitEvent {
  id: string; habit_id: string; kind: EventKind; occurred_at: number; recorded_at: number;
  period_start: number | null; period_end: number | null; revision: number; voided: boolean;
}
export interface EventCursor { occurred_at: number; id: string }
export type HabitFilter = 'due' | 'all' | 'archived';
export interface HabitPage { habits: Habit[]; statuses: HabitStatus[]; after: string | null; exhausted: boolean; examined: number }
export interface ReminderPage { due_count: number; next_transition: number | null; after: string | null; exhausted: boolean }
export type ActiveReminderPage = Omit<ReminderPage, 'due_count'> & { active_count: number };
export type NativeDispatch = 'ineligible' | 'deferred' | 'unavailable' | 'queued' | 'failed';
export interface ReminderState { generation: number; snoozed_until: number | null }
export interface SnoozeGuard { habit_id: string; expected_revision: number; generation: number; occurrence: number }
export type SnoozeChoice = { kind: 'duration'; seconds: number } | { kind: 'until'; local: string };
export interface SnoozePreview { requested_until: number; effective_until: number; resolution: 'exact' | 'fold' | 'gap' }
export interface HabitStatus {
  habit_id: string;
  positive: { due: boolean; occurrence: number; next_occurrence: number } | null;
  /** Explicit reports, never inference that an unreported period was successful. */
  negative: { confirmation: HabitEvent | null; last_lapse: HabitEvent | null } | null;
  reminder?: ReminderState;
}
/** Omitting the period defaults to rolling_30. Custom periods use inclusive
 * Gregorian YYYY-MM-DD civil dates. */
export type AnalyticsPeriod =
  | { kind: 'rolling_7' | 'rolling_30' | 'rolling_90' | 'rolling_year' }
  | { kind: 'custom'; start: string; end: string };
export type AnalyticsResult<T> = { state: 'complete'; data: T } | { state: 'incomplete'; reason: 'work_limit' };
export interface AnalyticsWindow {
  timezone: string;
  /** Inclusive Gregorian YYYY-MM-DD civil dates in the habit's zone. */
  start_date: string; end_date: string;
  /** Requested UTC bounds; end is exclusive. */
  start: number; end: number;
  evaluated_at: number;
}
export interface FixedAnalytics {
  completed: number; missed: number;
  open: { start: number; end: number; completed: boolean } | null;
  completion_rate: number | null; current_streak: number; longest_streak: number;
}
export interface AfterCompletionAnalytics {
  completed_cycles: number; average_interval_seconds: number | null; current_delay_seconds: number | null;
  on_time_streak: number | null; longest_on_time_streak: number | null;
}
export interface ActivityDay { date: string; fixed_completed: number; fixed_missed: number; completed_cycles: number }
export interface PositiveInsight {
  window: AnalyticsWindow; fixed: FixedAnalytics | null; after_completion: AfterCompletionAnalytics | null; mixed_modes: boolean;
}
export interface PositiveAnalytics extends PositiveInsight {
  habit_id: string; name: string; archived: boolean; today: string; open_date: string | null;
  activity: ActivityDay[];
}
export type LastLapse =
  | { status: 'no_lapse_recorded' }
  | { status: 'recorded'; event_id: string; occurred_at: number; elapsed_seconds: number };
export interface NegativeInsight { window: AnalyticsWindow; last_lapse: LastLapse; lapses_in_range: number }
export interface NegativeAnalytics {
  habit_id: string; name: string; archived: boolean; window: AnalyticsWindow; last_lapse: LastLapse;
  timeline: { date: string; count: number }[];
  lapses: { event_id: string; occurred_at: number }[];
}
export interface InsightRow {
  habit_id: string; name: string; archived: boolean;
  analytics:
    | { kind: 'positive'; result: AnalyticsResult<PositiveInsight> }
    | { kind: 'negative'; result: AnalyticsResult<NegativeInsight> };
}
export interface InsightsPage { after: string | null; exhausted: boolean; items: InsightRow[] }
export type TimelinessAnswer = 'on_time' | 'late' | 'unknown';
export interface TimelinessInput {
  /** Compare both the event correction revision and the independent answer revision. */
  event_id: string; expected_event_revision: number; expected_revision: number; answer: TimelinessAnswer;
}
export interface TimelinessReceipt { event_id: string; revision: number; answer: TimelinessAnswer }
export interface TimelinessStatus extends TimelinessReceipt { event_revision: number; eligible: boolean }
export type HabitsRequest =
  | { op: 'time'; timezone: string; input: { kind: 'civil'; local: string } | { kind: 'instant'; instant: number } }
  | { op: 'create'; input: HabitCreate }
  | { op: 'update'; id: string; expected_revision: number; definition: HabitDefinition }
  | { op: 'get'; id: string }
  | { op: 'list'; after: string | null; limit: number }
  | { op: 'query'; filter: HabitFilter; after: string | null; limit: number; now: number }
  | { op: 'reminders'; after: string | null; now: number }
  | { op: 'active_reminders'; after: string | null; now: number }
  | { op: 'native_reminders'; after: string | null; now: number }
  | { op: 'dispatch_native'; grouped: boolean }
  | { op: 'snooze_preview'; guard: SnoozeGuard; choice: SnoozeChoice }
  | { op: 'snooze'; id: string; guard: SnoozeGuard; choice: SnoozeChoice | null; preview: SnoozePreview | null }
  | { op: 'record'; input: HabitEventInput }
  | { op: 'correct'; event_id: string; expected_revision: number; voided: boolean }
  | { op: 'events'; habit_id: string; before: EventCursor | null; limit: number }
  | { op: 'status'; id: string; now: number }
  | { op: 'insights'; after: string | null; period?: AnalyticsPeriod; now: number }
  | { op: 'positive_analytics'; id: string; period?: AnalyticsPeriod; now: number }
  | { op: 'negative_analytics'; id: string; period?: AnalyticsPeriod; now: number }
  | { op: 'timeliness'; event_id: string }
  | { op: 'set_timeliness'; input: TimelinessInput };
export type HabitsResponse =
  | { type: 'time'; data: TimeConversion }
  | { type: 'habit'; data: Habit }
  | { type: 'habits'; data: Habit[] }
  | { type: 'page'; data: HabitPage }
  | { type: 'reminders'; data: ReminderPage }
  | { type: 'active_reminders'; data: ActiveReminderPage }
  | { type: 'native_reminders'; data: ActiveReminderPage & { has_opportunities: boolean } }
  | { type: 'native_dispatch'; data: NativeDispatch }
  | { type: 'snooze_preview'; data: SnoozePreview }
  | { type: 'snooze'; data: { generation: number } }
  | { type: 'event'; data: HabitEvent }
  | { type: 'events'; data: HabitEvent[] }
  | { type: 'status'; data: HabitStatus }
  | { type: 'insights'; data: InsightsPage }
  | { type: 'positive_analytics'; data: AnalyticsResult<PositiveAnalytics> }
  | { type: 'negative_analytics'; data: AnalyticsResult<NegativeAnalytics> }
  | { type: 'timeliness'; data: TimelinessStatus }
  | { type: 'set_timeliness'; data: TimelinessReceipt };
export interface TimeConversion { instant: number; local: string; timezone: string; resolution: 'exact' | 'fold' | 'gap' }
