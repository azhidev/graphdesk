import type { ExtensionAPI } from '../extensions/contracts.ts';
import type { AnalyticsPeriod, AnalyticsResult, HabitKind, NegativeAnalytics, PositiveAnalytics } from '../extensions/habits-contracts.ts';
import { adjacentDay } from '../dates.ts';

export type DetailTarget = { id: string; kind: HabitKind; name: string };
export type DetailState =
  | { state: 'loading' | 'error' | 'unavailable' | 'incomplete' }
  | { state: 'positive'; data: PositiveAnalytics }
  | { state: 'negative'; data: NegativeAnalytics };

/** One in-flight read plus the latest intent. Cancellation is logical: the
 * bounded backend request may finish, but cannot update a departed view. */
export class IndividualAnalytics {
  private generation = 0;
  private running = false;
  private queued: { target: DetailTarget; period: AnalyticsPeriod; now: number } | null = null;
  private api: ExtensionAPI['habits'];
  private publish: (state: DetailState) => void;
  constructor(api: ExtensionAPI['habits'], publish: (state: DetailState) => void) { this.api = api; this.publish = publish; }
  cancel() { this.generation++; this.queued = null; }
  load(target: DetailTarget, period: AnalyticsPeriod, now = Math.floor(Date.now() / 1000)) {
    this.generation++;
    this.queued = { target, period, now };
    this.publish({ state: 'loading' });
    if (!this.running) void this.drain();
  }
  private async drain() {
    this.running = true;
    try {
      while (this.queued) {
        const { target, period, now } = this.queued, generation = this.generation;
        this.queued = null;
        try {
          const response = await this.api.request({ op: target.kind === 'positive' ? 'positive_analytics' : 'negative_analytics', id: target.id, period, now });
          if (generation !== this.generation) continue;
          const result: AnalyticsResult<PositiveAnalytics | NegativeAnalytics> | null = response.type === 'positive_analytics' || response.type === 'negative_analytics' ? response.data : null;
          if (response.type !== `${target.kind}_analytics` || !result || (result.state === 'complete' && result.data.habit_id !== target.id)) throw new Error('Unexpected analytics response');
          if (result.state === 'incomplete') this.publish({ state: 'incomplete' });
          else if (response.type === 'positive_analytics' && response.data.state === 'complete') this.publish({ state: 'positive', data: response.data.data });
          else if (response.type === 'negative_analytics' && response.data.state === 'complete') this.publish({ state: 'negative', data: response.data.data });
        } catch (error) {
          const message = error && typeof error === 'object' && 'message' in error ? String(error.message) : String(error);
          const code = error && typeof error === 'object' && 'code' in error ? error.code : '';
          if (generation === this.generation) this.publish({ state: code === 'not_found' || code === 'stale_session' || /not.found|stale.session|disabled|revoked|not available/i.test(message) ? 'unavailable' : 'error' });
        }
      }
    } finally { this.running = false; }
  }
}

export const ACTIVITY_PAGE = 35;
/** Only page civil labels, never recompute occurrence states or zoned bounds. */
export function calendarPage(start: string, end: string) {
  const days: string[] = [];
  let day = start;
  while (day <= end && days.length < ACTIVITY_PAGE) {
    days.push(day);
    if (day === end) return { days, next: null };
    day = adjacentDay(day, 1);
  }
  return { days, next: day <= end ? day : null };
}
