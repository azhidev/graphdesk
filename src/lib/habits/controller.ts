import type { ExtensionAPI } from '../extensions/contracts.ts';
import type { Habit, HabitEvent, HabitStatus, HabitFilter, HabitsRequest, HabitsResponse } from '../extensions/habits-contracts.ts';
import { queryConfig } from '#habits-query-config';

/** One mounted graph/lease. No optimistic writes, automatic mutation replay or
 * unbounded scans. Failed mutation payloads (including UUIDs) survive retry. */
export class HabitsController {
  habits: Habit[] = []; events: HabitEvent[] = []; statuses = new Map<string, HabitStatus>();
  selected: Habit | null = null;
  more = false; moreEvents = false; busy = false; error = ''; pending: HabitsRequest | null = null;
  loaded = false; private after: string | null = null;
  filter: HabitFilter = 'due'; pageFilter: HabitFilter = 'due'; stale = false;
  private generation = 0; private reading = false;
  private trailing = false;
  scanning = false; stopped = false;
  private cycleAcknowledged = false;
  private now = Math.floor(Date.now() / 1000);
  private live = true;
  private enabled = true;
  private reconcilingReminder = false;
  get reminderReconciliationPending() { return this.reconcilingReminder; }
  private api: ExtensionAPI['habits'];
  private changed: () => void;
  private onMutation: (pending: boolean) => void;
  constructor(api: ExtensionAPI['habits'], changed: () => void = () => {}, onMutation: (pending: boolean) => void = () => {}) {
    this.api = api; this.changed = changed; this.onMutation = onMutation;
  }
  dispose() { this.live = false; this.generation++; this.habits = []; this.events = []; this.statuses.clear(); this.selected = null; }
  private async request(request: HabitsRequest) {
    let timer: ReturnType<typeof setTimeout> | undefined;
    const response = await Promise.race([
      this.api.request(structuredClone(request)),
      new Promise<never>((_, reject) => { timer = setTimeout(() => reject(new Error('Response timed out; outcome may be uncertain.')), 10000); }),
    ]).finally(() => clearTimeout(timer));
    if (!this.live) throw new Error('Extension context revoked');
    return response;
  }
  private async work(action: () => Promise<void>) {
    if (!this.live || this.busy) return;
    this.busy = true; this.error = ''; this.changed();
    try { await action(); } catch (e) { if (this.live) this.error = e instanceof Error ? e.message : String(e); }
    finally { if (this.live) { this.busy = false; this.changed(); } }
  }
  async setFilter(filter: HabitFilter) {
    if (filter === this.filter || this.pending || (this.busy && !this.reading)) return;
    this.filter = filter;
    await this.load();
  }
  /** Invalidate, but keep the physical request serialized until it settles.
   * Only acknowledged cursors advance; an ignored reply is safe to request again. */
  stop() {
    if (!this.reading || !this.scanning) return;
    // A queued filter/refresh has no acknowledged cursor in its new cycle.
    if (this.trailing) { this.after = null; this.now = Math.floor(Date.now() / 1000); this.cycleAcknowledged = false; }
    this.generation++; this.trailing = false; this.scanning = false; this.stopped = true;
    this.more = true; this.stale = this.loaded && !this.cycleAcknowledged; this.changed();
  }
  setEnabled(enabled: boolean) {
    this.enabled = enabled;
    if (!enabled) { this.stop(); this.generation++; this.trailing = false; }
  }
  async load(append = false) {
    if (!this.live || !this.enabled || this.pending || (this.busy && !this.reading) || (append && (this.busy || (this.stale && !this.stopped) || !this.more))) return;
    // Coalesce rapid filter/refresh actions: one request plus one latest intent.
    if (this.reading) { this.generation++; this.trailing = true; this.stale = this.loaded; this.changed(); return; }
    const generation = ++this.generation;
    const filter = this.filter;
    if (!append) { this.after = null; this.now = Math.floor(Date.now() / 1000); this.cycleAcknowledged = false; }
    this.busy = true; this.reading = true; this.scanning = true; this.stopped = false; this.error = ''; this.stale = this.loaded; this.changed();
    try {
      for (let scan = 0; scan < queryConfig.auto_scan_requests; scan++) {
        const after = this.after;
        const r = await this.request({ op: 'query', filter, after, limit: queryConfig.results_per_page, now: this.now });
        if (!this.live || generation !== this.generation) return;
        if (r.type !== 'page') throw new Error('Unexpected Habits response');
        if (!r.data.exhausted && (!r.data.after || (after !== null && r.data.after <= after))) throw new Error('Habit search cursor did not advance. Refresh to retry.');
        // Empty intermediate batches advance only the checkpoint, not an
        // acknowledged nonempty page. A new cycle still replaces old results.
        if (r.data.habits.length || r.data.exhausted || !this.cycleAcknowledged) {
          this.habits = r.data.habits;
          this.statuses = new Map(r.data.statuses.map(s => [s.habit_id, s]));
        }
        this.after = r.data.after; this.more = !r.data.exhausted;
        this.loaded = true; this.stale = false; this.pageFilter = filter; this.cycleAcknowledged = true;
        if (this.reconcilingReminder) { this.reconcilingReminder = false; this.onMutation(false); }
        this.changed();
        if (!this.live || generation !== this.generation || r.data.habits.length || r.data.exhausted) break;
      }
    } catch (e) {
      if (this.live && generation === this.generation) { this.stale = this.loaded; this.error = e instanceof Error ? e.message : String(e); }
    } finally {
      if (this.live) {
        this.busy = false; this.reading = false; this.scanning = false; this.changed();
        if (this.trailing) { this.trailing = false; await this.load(); }
      }
    }
  }
  async refresh() { if (!this.pending && !this.busy) await this.load(); }
  async details(habit: Habit, append = false) {
    await this.work(async () => {
      const r = await this.request({ op: 'events', habit_id: habit.id, before: append && this.events.length ? { occurred_at: this.events.at(-1)!.occurred_at, id: this.events.at(-1)!.id } : null, limit: 20 });
      if (r.type !== 'events') throw new Error('Unexpected Habits response');
      this.selected = habit; this.events = r.data; this.moreEvents = r.data.length === 20;
    });
  }
  async mutate(payload?: HabitsRequest, refreshList = true, onCompletion?: (event: HabitEvent) => void) {
    if (!this.live || !this.enabled || this.busy || this.reconcilingReminder || (!this.pending && !payload)) return false;
    if (this.pending && payload) return false;
    this.pending ??= structuredClone(payload!); this.onMutation(true); this.changed();
    let acknowledged = false;
    await this.work(async () => {
      const r: HabitsResponse = await this.request(this.pending!);
      if (this.pending?.op === 'snooze') {
        if (r.type !== 'snooze' || r.data.generation !== this.pending.guard.generation + 1) throw new Error('Unexpected Habits response');
      } else if (r.type === 'habit') {
        if (this.selected?.id === r.data.id) this.selected = r.data;
      } else if (r.type === 'event') {
        if (this.selected?.id === r.data.habit_id) this.events = [r.data, ...this.events.filter(e => e.id !== r.data.id)].sort((a,b) => b.occurred_at - a.occurred_at || b.id.localeCompare(a.id)).slice(0, 20);
        this.moreEvents ||= this.events.length === 20;
        const request = this.pending;
        if (request?.op === 'record' && request.input.kind === 'completion' && r.data.kind === 'completion' && !r.data.voided &&
            r.data.id === request.input.id && r.data.habit_id === request.input.habit_id) onCompletion?.(r.data);
      } else throw new Error('Unexpected Habits response');
      this.pending = null; acknowledged = true; this.reconcilingReminder = false; this.onMutation(false);
    });
    if (acknowledged && refreshList) await this.load();
    return acknowledged;
  }
  /** Explicitly abandon a retry, then reload revisions; never overwrite a conflict. */
  async reconcile() {
    if (this.busy) return;
    const pending = this.pending;
    const selectedId = pending?.op === 'create' ? pending.input.id : pending?.op === 'record' ? pending.input.habit_id : pending?.op === 'update' ? pending.id : this.selected?.id;
    this.reconcilingReminder ||= pending !== null;
    this.pending = null;
    await this.load();
    if (this.reconcilingReminder || this.error) return;
    if (selectedId) await this.work(async () => {
      const r = await this.request({ op: 'get', id: selectedId });
      if (r.type === 'habit') this.selected = r.data;
    });
    if (this.selected) await this.details(this.selected);
  }
}
