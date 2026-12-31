import type { ExtensionAPI } from '../extensions/contracts.ts';
import type { NativeDispatch } from '../extensions/habits-contracts.ts';

const RECONCILE_MS = 5 * 60_000;
const PAGE_YIELD_MS = 100;
const IPC_WARNING_MS = 10_000;
const CLOCK_DRIFT_MS = 2_000;
const WAKE_MIN_MS = 30_000;

type Timer = ReturnType<typeof setTimeout>;
interface Clock {
  wall(): number; monotonic(): number;
  schedule(callback: () => void, delay: number): Timer;
  cancel(timer: Timer): void;
}
const system: Clock = {
  wall: () => Date.now(), monotonic: () => performance.now(),
  schedule: (callback, delay) => setTimeout(callback, delay), cancel: timer => clearTimeout(timer),
};
export interface ReminderView {
  count: number | null;
  state: 'loading' | 'ready' | 'stale' | 'failed' | 'unconfirmed';
  timeRevision: number;
}
interface Scan { now: number; after: string | null; count: number; deadline: number | null; hasOpportunities: boolean }

/** One read-only scheduler per live Habits lease, not per view. One timer slot
 * (deadline, fallback, page yield or slow-read watchdog), one physical IPC in
 * flight. Publish an exact graph total only after the final cursor page. */
export class HabitReminders {
  private live = true;
  private uncertain = false;
  private timer?: Timer;
  private inFlight = false;
  private scan?: Scan;
  private count: number | null = null;
  private deadline: number | null = null;
  private attemptedAt: number | null = null;
  private timeRevision = 0;
  private timeDirty = false;
  private clockSample: [number, number];
  private api: ExtensionAPI['habits'];
  private changed: (v: ReminderView) => void;
  private clock: Clock;
  private native?: (status: NativeDispatch) => void;
  private initial = true;

  constructor(api: ExtensionAPI['habits'], changed: (v: ReminderView) => void, clock = system, native?: (status: NativeDispatch) => void) {
    this.api = api; this.changed = changed; this.clock = clock;
    this.native = native;
    this.clockSample = [clock.wall(), clock.monotonic()];
    this.refresh();
  }

  dispose() { this.live = false; this.scan = undefined; this.clear(); }

  /** Freeze the last acknowledged indicator throughout a pending/uncertain
   * mutation. Never let a background read implicitly reconcile a lost reply. */
  mutation(pending: boolean) {
    if (!this.live) return;
    this.uncertain = pending;
    if (pending) { this.scan = undefined; this.clear(); this.publish('unconfirmed'); }
    else this.refresh();
  }

  /** Browser wake hints; ignore bursts while already reading, unless a clock
   * jump invalidates the sampled time. Visibility alone never starts a loop. */
  wake() {
    if (!this.live || this.uncertain) return;
    const jumped = this.sampleClock();
    const now = this.clock.wall();
    if (jumped) this.refresh(true);
    else if (!this.scan && (this.attemptedAt === null || now < this.attemptedAt || now - this.attemptedAt >= WAKE_MIN_MS
      || (this.deadline !== null && this.attemptedAt < this.deadline * 1000 && now >= this.deadline * 1000))) this.refresh();
  }

  /** Native focus loss bypasses the normal wake coalescing. It never authorizes
   * delivery by itself: the adapter checks actual window focus and preferences. */
  recheckNative() { if (this.native && !this.uncertain) this.refresh(); }

  private sampleClock() {
    const wall = this.clock.wall(), mono = this.clock.monotonic();
    const [previousWall, previousMono] = this.clockSample;
    this.clockSample = [wall, mono];
    return Math.abs((wall - previousWall) - (mono - previousMono)) >= CLOCK_DRIFT_MS;
  }

  private clear() {
    if (this.timer !== undefined) this.clock.cancel(this.timer);
    this.timer = undefined;
  }

  private arm(delay: number, action: () => void) {
    this.clear();
    this.timer = this.clock.schedule(() => { this.timer = undefined; if (this.live && !this.uncertain) action(); }, delay);
  }

  private publish(state: ReminderView['state']) { this.changed({ count: this.count, state, timeRevision: this.timeRevision }); }

  private refresh(jumped = this.sampleClock()) {
    if (!this.live || this.uncertain) return;
    const wall = this.clock.wall();
    this.attemptedAt = wall;
    this.timeDirty ||= jumped || (this.deadline !== null && wall >= this.deadline * 1000);
    this.scan = { now: Math.floor(wall / 1000), after: null, count: 0, deadline: null, hasOpportunities: false };
    this.publish(this.count === null ? 'loading' : 'stale');
    if (!this.inFlight) void this.page();
  }

  private async page() {
    const scan = this.scan;
    if (!scan || !this.live || this.uncertain || this.inFlight) return;
    this.inFlight = true;
    this.arm(IPC_WARNING_MS, () => this.publish('failed'));
    try {
      const response = await this.api.request({ op: this.native ? 'native_reminders' : 'active_reminders', after: scan.after, now: scan.now });
      if (!this.live || this.scan !== scan) return;
      if (response.type !== (this.native ? 'native_reminders' : 'active_reminders') || (response.type !== 'active_reminders' && response.type !== 'native_reminders')) throw new Error('Unexpected reminder response');
      const { active_count, next_transition, after, exhausted } = response.data;
      if (!Number.isSafeInteger(active_count) || active_count < 0 || !Number.isSafeInteger(scan.count + active_count)
        || (next_transition !== null && (!Number.isSafeInteger(next_transition) || next_transition <= scan.now))
        || (!exhausted && (!after || (scan.after !== null && after <= scan.after)))) throw new Error('Invalid reminder summary');
      scan.count += active_count;
      if (response.type === 'native_reminders') {
        if (typeof response.data.has_opportunities !== 'boolean') throw new Error('Invalid native reminder summary');
        scan.hasOpportunities ||= response.data.has_opportunities;
      }
      if (next_transition !== null) scan.deadline = Math.min(scan.deadline ?? next_transition, next_transition);
      scan.after = after;
      const jumped = this.sampleClock();
      const wall = this.clock.wall();
      if (jumped || wall < scan.now * 1000 || (scan.deadline !== null && wall >= scan.deadline * 1000)) {
        this.refresh(true); return; // Never publish an already-expired sample.
      }
      if (exhausted) {
        this.deadline = scan.deadline;
        this.count = scan.count;
        if (this.timeDirty) this.timeRevision++;
        this.timeDirty = false;
        this.publish('ready');
        let consumedStartup = !scan.hasOpportunities;
        if (scan.hasOpportunities && this.live && !this.uncertain && this.scan === scan) {
          this.clear(); // OS work never makes the confirmed in-app count unavailable.
          try {
            const result = await this.api.request({ op:'dispatch_native', grouped:this.initial });
            if (this.live && this.scan === scan && result.type === 'native_dispatch') {
              consumedStartup = result.data !== 'deferred' && result.data !== 'unavailable';
              this.native?.(result.data);
            }
          } catch { if (this.live && this.scan === scan) this.native?.('failed'); }
        }
        if (this.scan === scan) {
          if (!scan.hasOpportunities) this.native?.('ineligible');
          if (consumedStartup) this.initial = false;
          this.scan = undefined;
        }
      }
    } catch {
      if (this.live && this.scan === scan) { this.scan = undefined; this.publish('failed'); }
    } finally {
      this.inFlight = false;
      if (this.live && !this.uncertain) {
        const untilDeadline = this.deadline === null ? RECONCILE_MS : this.deadline * 1000 - this.clock.wall();
        if (this.scan) this.arm(PAGE_YIELD_MS, () => void this.page());
        // Failures at an elapsed deadline must not become an immediate retry loop.
        else this.arm(untilDeadline > 0 ? Math.min(RECONCILE_MS, untilDeadline) : RECONCILE_MS, () => this.refresh());
      }
    }
  }
}
