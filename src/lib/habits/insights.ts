import type { ExtensionAPI } from '../extensions/contracts.ts';
import type { AnalyticsPeriod, InsightRow, InsightsPage } from '../extensions/habits-contracts.ts';

export type InsightsSnapshot = {
  period: AnalyticsPeriod;
  page: InsightsPage | null;
  pageNumber: number;
  loading: boolean;
  failed: boolean;
};

type Read = { after: string | null; pageNumber: number };

/** One overview per graph lease. Only one physical request and one latest
 * intent are retained; leaving the view invalidates both results and cursors. */
export class InsightsController {
  snapshot: InsightsSnapshot = { period: { kind: 'rolling_30' }, page: null, pageNumber: 1, loading: false, failed: false };
  private active = false;
  private live = true;
  private generation = 0;
  private running = false;
  private queued: Read | null = null;
  private failedRead: Read | null = null;
  private acknowledgedRead: Read | null = null;
  private suspended: { read: Read; period: AnalyticsPeriod } | null = null;
  private now = 0;

  private api: ExtensionAPI['habits'];
  private changed: (snapshot: InsightsSnapshot) => void;
  private clock: () => number;
  constructor(api: ExtensionAPI['habits'], changed: (snapshot: InsightsSnapshot) => void,
    clock = () => Math.floor(Date.now() / 1000)) {
    this.api = api; this.changed = changed; this.clock = clock;
  }

  private publish(update: Partial<InsightsSnapshot>) {
    this.snapshot = { ...this.snapshot, ...update };
    this.changed(this.snapshot);
  }

  private clear() {
    this.generation++; this.queued = null; this.failedRead = null; this.acknowledgedRead = null;
    this.publish({ page: null, pageNumber: 1, loading: false, failed: false });
  }

  setActive(active: boolean) {
    if (!this.live || active === this.active) return;
    this.active = active;
    if (active) {
      const resume = this.suspended;
      this.suspended = null;
      this.restart(this.snapshot.period, resume?.period === this.snapshot.period ? resume.read : undefined);
    } else { this.suspended = null; this.clear(); }
  }

  suspendForDetail() {
    const read = this.acknowledgedRead;
    this.setActive(false);
    if (read) this.suspended = { read, period: this.snapshot.period };
  }

  forgetView() { this.suspended = null; this.setActive(false); }

  dispose() {
    this.live = false; this.active = false; this.generation++;
    this.queued = null; this.failedRead = null; this.acknowledgedRead = null; this.suspended = null;
    this.snapshot = { period: { kind: 'rolling_30' }, page: null, pageNumber: 1, loading: false, failed: false };
  }

  select(period: AnalyticsPeriod) {
    if (!this.live) return;
    const current = this.snapshot.period;
    if (period.kind === current.kind && (period.kind !== 'custom' || (current.kind === 'custom' && period.start === current.start && period.end === current.end))) return;
    if (this.active) this.restart(period); else this.publish({ period });
  }

  refresh() { this.restart(this.snapshot.period); }

  private restart(period: AnalyticsPeriod, read: Read = { after: null, pageNumber: 1 }) {
    if (!this.live || !this.active) return;
    this.generation++; this.failedRead = null; this.acknowledgedRead = null;
    this.now = this.clock();
    this.publish({ period, page: null, pageNumber: read.pageNumber, loading: true, failed: false });
    this.enqueue(read);
  }

  next() {
    const { page, pageNumber, loading, failed } = this.snapshot;
    if (!this.active || loading || failed || !page?.after || page.exhausted) return;
    this.publish({ loading: true });
    this.enqueue({ after: page.after, pageNumber: pageNumber + 1 });
  }

  retry() {
    if (!this.active || this.snapshot.loading) return;
    const read = this.failedRead;
    if (read) {
      this.publish({ loading: true, failed: false });
      this.enqueue(read);
    } else if (this.snapshot.page?.items.some(row => row.analytics.result.state === 'incomplete')) {
      // For a work limit, retry a fresh evaluation from the first page.
      // Narrowing the period is usually more useful; never retry automatically.
      this.refresh();
    }
  }

  private enqueue(read: Read) {
    this.queued = read;
    if (!this.running) void this.drain();
  }

  private async drain() {
    this.running = true;
    try {
      while (this.live && this.active && this.queued) {
        const read = this.queued, generation = this.generation;
        this.queued = null;
        try {
          const response = await this.api.request({ op: 'insights', after: read.after, period: this.snapshot.period, now: this.now });
          if (generation !== this.generation) continue;
          if (response.type !== 'insights' || response.data.items.length > 8 ||
              (!response.data.exhausted && (!response.data.after || (read.after !== null && response.data.after <= read.after)))) {
            throw new Error('Unexpected Insights page');
          }
          this.failedRead = null; this.acknowledgedRead = read;
          this.publish({ page: response.data, pageNumber: read.pageNumber, loading: false, failed: false });
        } catch {
          if (generation !== this.generation) continue;
          this.failedRead = read;
          this.publish({ loading: false, failed: true });
        }
      }
    } finally { this.running = false; }
  }
}

/** Presentation states only. All numbers and live statuses come from Rust. */
export function insightAvailability(row: InsightRow): 'incomplete' | 'ineligible' | 'no_activity' | 'available' {
  const analytics = row.analytics;
  if (analytics.result.state === 'incomplete') return 'incomplete';
  if (analytics.kind === 'negative') return analytics.result.data.lapses_in_range === 0 ? 'no_activity' : 'available';
  const { fixed, after_completion: after } = analytics.result.data;
  if (!fixed && !after) return 'ineligible';
  return fixed?.completed || fixed?.missed || after?.completed_cycles ? 'available' : 'no_activity';
}

export function insightFormatters(language: 'en' | 'fa') {
  const locale = language === 'fa' ? 'fa-IR' : 'en-US';
  const number = new Intl.NumberFormat(locale), percent = new Intl.NumberFormat(locale, { style: 'percent', maximumFractionDigits: 1 });
  const list = new Intl.ListFormat(locale, { type: 'unit', style: 'long' });
  const units = (Object.entries({ day: 86400, hour: 3600, minute: 60, second: 1 })).map(([unit, seconds]) =>
    [new Intl.NumberFormat(locale, { style: 'unit', unit, unitDisplay: 'long' }), seconds] as const);
  return { number: number.format, percent: percent.format, duration(seconds: number) {
    const parts: string[] = [];
    for (const [format, unit] of units) {
      const count = Math.floor(seconds / unit);
      if (count) parts.push(format.format(count));
      if (parts.length === 2) break;
      seconds %= unit;
    }
    return parts.length ? list.format(parts) : units[3][0].format(0);
  } };
}
