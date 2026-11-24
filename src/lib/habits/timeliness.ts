import type { ExtensionAPI } from '../extensions/contracts.ts';
import type { HabitEvent, HabitsRequest, TimelinessAnswer, TimelinessStatus } from '../extensions/habits-contracts.ts';

export type TimelinessView = { state: 'loading' | 'read_error' | 'changed' }
  | { state: 'ready' | 'saving' | 'saved'; value: TimelinessStatus }
  | { state: 'unconfirmed'; value: TimelinessStatus; attemptedAnswer: TimelinessAnswer };

export class TimelinessEditor {
  snapshot: TimelinessView = { state: 'loading' };
  private live = true;
  private reading = false;
  private api: ExtensionAPI['habits'];
  private event: Pick<HabitEvent, 'id' | 'revision'>;
  private changed: (view: TimelinessView) => void;
  private acknowledge: () => void;
  constructor(api: ExtensionAPI['habits'], event: Pick<HabitEvent, 'id' | 'revision'>,
    changed: (view: TimelinessView) => void, acknowledge: () => void) {
    this.api = api; this.event = event; this.changed = changed; this.acknowledge = acknowledge;
  }
  private publish(view: TimelinessView) { if (this.live) { this.snapshot = view; this.changed(view); } }
  dispose() { this.live = false; }
  private async request(input: HabitsRequest) {
    let timer: ReturnType<typeof setTimeout> | undefined;
    try {
      return await Promise.race([this.api.request(input), new Promise<never>((_, reject) => {
        timer = setTimeout(() => reject(new Error('Timeliness response timed out')), 10000);
      })]);
    } finally { clearTimeout(timer); }
  }
  async read() {
    if (!this.live || this.reading || this.snapshot.state === 'saving') return;
    this.reading = true;
    this.publish({ state: 'loading' });
    try {
      const r = await this.request({ op: 'timeliness', event_id: this.event.id });
      if (r.type !== 'timeliness' || r.data.event_id !== this.event.id) throw new Error('Unexpected timeliness response');
      if (r.data.event_revision !== this.event.revision) this.publish({ state: 'changed' });
      else this.publish({ state: 'ready', value: r.data });
    } catch { this.publish({ state: 'read_error' }); }
    finally { this.reading = false; }
  }
  async save(answer: TimelinessAnswer) {
    const current = this.snapshot;
    if (!this.live || (current.state !== 'ready' && current.state !== 'saved') || !current.value.eligible) return;
    const value = current.value;
    this.publish({ state: 'saving', value });
    try {
      const r = await this.request({ op: 'set_timeliness', input: {
        event_id: value.event_id, expected_event_revision: value.event_revision, expected_revision: value.revision, answer,
      } });
      if (r.type !== 'set_timeliness' || r.data.event_id !== value.event_id || r.data.revision !== value.revision + 1 || r.data.answer !== answer) throw new Error('Unexpected timeliness receipt');
      this.publish({ state: 'saved', value: { ...value, ...r.data } });
      // The owning graph view checks its lease even after the inline editor closes.
      this.acknowledge();
    } catch { this.publish({ state: 'unconfirmed', value, attemptedAnswer: answer }); }
  }
}
