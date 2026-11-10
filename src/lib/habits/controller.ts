import type { ExtensionAPI } from '../extensions/contracts.ts';
import type { Habit, HabitEvent, HabitStatus, HabitFilter, HabitsRequest, HabitsResponse } from '../extensions/habits-contracts.ts';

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
  private now = Math.floor(Date.now() / 1000);
  private live = true;
  private api: ExtensionAPI['habits'];
  private changed: () => void;
  constructor(api: ExtensionAPI['habits'], changed: () => void = () => {}) { this.api = api; this.changed = changed; }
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
  async load(append = false) {
    if (!this.live || this.pending || (this.busy && !this.reading) || (append && (this.busy || this.stale || !this.more))) return;
    // Coalesce rapid filter/refresh actions: one request plus one latest intent.
    if (this.reading) { this.generation++; this.trailing = true; this.stale = this.loaded; this.changed(); return; }
    const generation = ++this.generation;
    const filter = this.filter;
    if (!append) { this.after = null; this.now = Math.floor(Date.now() / 1000); }
    this.busy = true; this.reading = true; this.error = ''; this.stale = this.loaded; this.changed();
    try {
      const r = await this.request({ op: 'query', filter, after: append ? this.after : null, limit: 30, now: this.now });
      if (!this.live || generation !== this.generation) return;
      if (r.type !== 'page') throw new Error('Unexpected Habits response');
      this.habits = r.data.habits; this.after = r.data.after; this.more = !r.data.exhausted;
      this.statuses = new Map(r.data.statuses.map(s => [s.habit_id, s]));
      this.loaded = true; this.stale = false; this.pageFilter = filter;
    } catch (e) {
      if (this.live && generation === this.generation) { this.stale = this.loaded; this.error = e instanceof Error ? e.message : String(e); }
    } finally {
      if (this.live) {
        this.busy = false; this.reading = false; this.changed();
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
  async mutate(payload?: HabitsRequest) {
    if (this.busy || (!this.pending && !payload)) return false;
    if (this.pending && payload) return false;
    this.pending ??= structuredClone(payload!); this.changed();
    let acknowledged = false;
    await this.work(async () => {
      const r: HabitsResponse = await this.request(this.pending!);
      if (r.type === 'habit') {
        if (this.selected?.id === r.data.id) this.selected = r.data;
      } else if (r.type === 'event') {
        if (this.selected?.id === r.data.habit_id) this.events = [r.data, ...this.events.filter(e => e.id !== r.data.id)].sort((a,b) => b.occurred_at - a.occurred_at || b.id.localeCompare(a.id)).slice(0, 20);
        this.moreEvents ||= this.events.length === 20;
      } else throw new Error('Unexpected Habits response');
      this.pending = null; acknowledged = true;
    });
    if (acknowledged) await this.load();
    return acknowledged;
  }
  /** Explicitly abandon a retry, then reload revisions; never overwrite a conflict. */
  async reconcile() {
    if (this.busy) return;
    const pending = this.pending;
    const selectedId = pending?.op === 'create' ? pending.input.id : pending?.op === 'record' ? pending.input.habit_id : pending?.op === 'update' ? pending.id : this.selected?.id;
    this.pending = null;
    await this.load();
    if (selectedId) await this.work(async () => {
      const r = await this.request({ op: 'get', id: selectedId });
      if (r.type === 'habit') this.selected = r.data;
    });
    if (this.selected) await this.details(this.selected);
  }
}
