import type { ExtensionAPI } from '../extensions/contracts.ts';
import type { HabitsRequest, TimeConversion } from '../extensions/habits-contracts.ts';
import { CalendarError, type Calendar } from '../dates.ts';
import { civilFields, civilInput, instantInput, parseInstant, type CivilFields } from './time.ts';

/** Form-local latest-wins read controller. One conversion in flight plus one
 * coalesced trailing request. An unchanged instant never round-trips through civil
 * resolution (especially important for seconds and the later side of a fold). */
export class TimestampController {
  fields: CivilFields = { year: '', month: '', day: '', clock: '' };
  value: string; advancedText: string; advanced = false;
  calendar: Calendar = 'gregorian'; zone = ''; result: TimeConversion | null = null;
  ready = false; pending = false; error = ''; unsupported = false; composing = false;
  private dirty = false; private live = true; private generation = 0;
  private running = false; private trailing = false;
  private timer: ReturnType<typeof setTimeout> | undefined;
  private deferredConfig: { zone: string; calendar: Calendar } | null = null;
  private api: ExtensionAPI['habits']; private changed: () => void; private accepted: (value: string) => void;
  constructor(api: ExtensionAPI['habits'], value: string, changed: () => void, accepted: (value: string) => void) {
    this.api = api; this.value = value; this.advancedText = value; this.changed = changed; this.accepted = accepted;
  }
  snapshot() { return { fields: { ...this.fields }, advancedText: this.advancedText, advanced: this.advanced, calendar: this.calendar, zone: this.zone, result: this.result, ready: this.ready, pending: this.pending, error: this.error, unsupported: this.unsupported }; }
  private invalidate() { this.generation++; this.ready = false; this.error = ''; clearTimeout(this.timer); }
  configure(zone: string, calendar: Calendar) {
    this.invalidate(); this.pending = false;
    if (this.composing) { this.deferredConfig = { zone, calendar }; this.changed(); return; }
    // Convert a dirty draft using the calendar in which it was typed, before
    // changing presentation. Invalid drafts remain visible in that calendar.
    let local: string | undefined;
    if (this.dirty && !this.advanced) {
      try { local = civilInput(this.fields, this.calendar); } catch { this.zone = zone.trim(); this.refresh(); return; }
    }
    this.zone = zone.trim();
    if (local) { try { this.fields = civilFields(local, calendar); } catch { this.error = 'This date cannot be used in Jalali. Its Gregorian identity is unchanged.'; this.changed(); return; } }
    this.calendar = calendar;
    this.refresh();
  }
  edit(key: keyof CivilFields, text: string) { this.fields[key] = text; this.dirty = true; this.schedule(); }
  editAdvanced(text: string) { this.advancedText = text; this.dirty = true; this.schedule(); }
  private schedule() {
    this.invalidate(); this.pending = !this.composing; this.changed();
    if (!this.composing) this.timer = setTimeout(() => this.refresh(), 200);
  }
  setComposing(value: boolean) {
    this.composing = value; this.invalidate(); this.pending = false; this.changed();
    if (!value) this.schedule();
  }
  setAdvanced(open: boolean): boolean {
    if (open === this.advanced) return true;
    if (!this.ready && (this.value || this.dirty)) { this.error = 'Resolve the date and time before switching input modes.'; this.changed(); return false; }
    this.advanced = open; this.advancedText = this.value; this.changed(); return true;
  }
  now() {
    if (this.composing) return;
    this.value = instantInput(); this.advancedText = this.value; this.dirty = false; this.refresh();
  }
  refresh() {
    if (!this.live) return;
    if (!this.composing && this.deferredConfig) {
      const config = this.deferredConfig; this.deferredConfig = null;
      this.configure(config.zone, config.calendar); return;
    }
    this.invalidate();
    if (this.composing) { this.changed(); return; }
    this.pending = true; this.changed();
    if (this.running) { this.trailing = true; return; }
    if (!this.value && !this.dirty && !this.advanced) { this.pending = false; this.changed(); return; }
    const generation = this.generation;
    let request: Extract<HabitsRequest, { op: 'time' }>;
    try {
      if (!this.zone) throw new Error('Choose an IANA timezone.');
      const input = this.dirty && !this.advanced ? { kind: 'civil' as const, local: civilInput(this.fields, this.calendar) }
        : { kind: 'instant' as const, instant: parseInstant(this.dirty ? this.advancedText : this.value) };
      request = { op: 'time', timezone: this.zone, input };
    } catch (e) { this.pending = false; this.error = this.message(e); this.changed(); return; }
    this.running = true; this.trailing = false;
    let timeout: ReturnType<typeof setTimeout> | undefined;
    void Promise.race([
      this.api.request(request),
      new Promise<never>((_, reject) => { timeout = setTimeout(() => reject(new Error('Date/time conversion failed. Check the timezone and retry.')), 10000); }),
    ]).then(response => {
      if (!this.live || generation !== this.generation) return;
      if (response.type !== 'time') throw new Error('Date/time conversion failed. Check the timezone and retry.');
      const result = response.data;
      this.value = instantInput(result.instant); this.advancedText = this.value;
      this.result = result; this.dirty = false; this.unsupported = false;
      try {
        const resolved = civilFields(result.local, this.calendar);
        // Do not normalize digits/append seconds under the user's caret during
        // ordinary typing. Gaps deliberately show their adjusted actual fields.
        if (request.input.kind !== 'civil' || result.resolution === 'gap') this.fields = resolved;
      }
      catch { this.unsupported = true; this.fields = { year: '', month: '', day: '', clock: result.local.slice(11) }; }
      this.ready = true; this.error = ''; this.accepted(this.value);
    }).catch(e => { if (this.live && generation === this.generation) this.error = this.message(e); })
      .finally(() => {
        clearTimeout(timeout); this.running = false;
        if (!this.live) return;
        if (generation === this.generation) { this.pending = false; this.changed(); }
        if (this.trailing) this.refresh();
      });
  }
  private message(error: unknown) {
    if (error instanceof CalendarError) return error.name === 'unsupported' ? 'This date cannot be used in Jalali. Its Gregorian identity is unchanged.' : 'Enter a valid date.';
    if (error instanceof Error && ['Enter a valid time.', 'Use a Gregorian timestamp with Z or an explicit offset.', 'Enter a valid date.', 'Choose an IANA timezone.'].includes(error.message)) return error.message;
    return 'Date/time conversion failed. Check the timezone and retry.';
  }
  dispose() { this.live = false; this.generation++; clearTimeout(this.timer); }
}
