<script module lang="ts">
  import type { SnoozeOption } from '../preferences';
  const presets = { '15 minutes': 900, '30 minutes': 1800, '1 hour': 3600, '3 hours': 10800 } as const;
  const options = [...Object.keys(presets) as Array<keyof typeof presets>, 'Custom Duration', 'Custom Until'] as const;
  type Option = typeof options[number];
  const preferenceKeys: Record<Option, SnoozeOption> = {
    '15 minutes':'minutes_15', '30 minutes':'minutes_30', '1 hour':'hour_1', '3 hours':'hours_3', 'Custom Duration':'custom_duration', 'Custom Until':'custom_until',
  };
</script>

<script lang="ts">
  import { onDestroy, untrack } from 'svelte';
  import type { ExtensionAPI } from '../extensions/contracts';
  import type { HabitsRequest, SnoozeChoice, SnoozeGuard, SnoozePreview } from '../extensions/habits-contracts';
  import { asciiDigits, type Calendar } from '../dates';
  import { preferences, tr } from '../preferences';
  import { civilFields, civilInput, zonedLabel, type CivilFields } from './time';
  let { guard, zone, client, disabled, onSave, onRemember, onCancel }: {
    guard: SnoozeGuard; zone: string; client: ExtensionAPI['habits']; disabled: boolean;
    onSave: (request: HabitsRequest) => void; onRemember: (option: SnoozeOption) => void; onCancel: () => void;
  } = $props();
  let option = $state<Option>(untrack(() => options.find(item => preferenceKeys[item] === $preferences.habit_snooze_option) ?? '15 minutes')), minutes = $state('');
  let calendarOverride = $state<Calendar>();
  const calendar = $derived(calendarOverride ?? $preferences.calendar);
  let fields = $state<CivilFields>({ year:'', month:'', day:'', clock:'' });
  let composing = $state(false);
  let confirmed = $state.raw<{ key: string; value: SnoozePreview }>();
  let failure = $state(''), pending = $state(false), retry = $state(0);
  let running = false, live = true;
  let queued: (() => void) | undefined;
  let timeout: ReturnType<typeof setTimeout> | undefined;
  const choice = $derived.by((): SnoozeChoice | null => {
    if (composing) return null;
    if (option === 'Custom Duration') {
      const text = asciiDigits(minutes.trim());
      const value = Number(text);
      return /^\d{1,5}$/.test(text) && value >= 1 && value <= 43200 ? { kind:'duration', seconds:value * 60 } : null;
    }
    if (option === 'Custom Until') {
      try { return { kind:'until', local:civilInput(fields, calendar) }; } catch { return null; }
    }
    return { kind:'duration', seconds:presets[option] };
  });
  const key = $derived(choice && JSON.stringify([guard, choice, retry]));
  const preview = $derived(confirmed?.key === key ? confirmed?.value : undefined);
  $effect(() => {
    const input = choice, id = key, current = guard, api = client;
    if (!input || !id) { pending = false; failure = ''; return; }
    let currentInput = true;
    pending = true; failure = '';
    const send = () => {
      if (!currentInput || !live) return;
      if (running) { queued = send; return; }
      running = true;
      timeout = setTimeout(() => { if (currentInput && live) { pending = false; failure = id; } }, 10000);
      void api.request({ op:'snooze_preview', guard:{ ...current }, choice:input }).then(response => {
        if (!currentInput || !live) return;
        if (response.type !== 'snooze_preview') throw new Error('Unexpected Snooze preview');
        failure = ''; confirmed = { key:id, value:response.data };
      }).catch(() => { if (currentInput && live) failure = id; }).finally(() => {
        clearTimeout(timeout); running = false;
        if (currentInput && live) pending = false;
        const next = queued; queued = undefined; next?.();
      });
    };
    const timer = setTimeout(send, 180);
    return () => { currentInput = false; clearTimeout(timer); };
  });
  onDestroy(() => { live = false; queued = undefined; clearTimeout(timeout); });
  function changeCalendar(next: Calendar) {
    if (next === calendar) return;
    try { fields = civilFields(civilInput(fields, calendar), next); }
    catch { fields = { year:'', month:'', day:'', clock:'' }; }
    calendarOverride = next;
  }
  function display(instant: number) {
    try { return zonedLabel(instant, zone, $preferences.calendar, $preferences.language); }
    catch { return null; }
  }
  function submit(event: SubmitEvent) {
    event.preventDefault();
    if (!disabled && !pending && !failure && !composing && choice && preview && display(preview.effective_until)) {
      onRemember(preferenceKeys[option]);
      onSave({ op:'snooze', id:crypto.randomUUID(), guard:{ ...guard }, choice:{ ...choice }, preview:{ ...preview } });
    }
  }
</script>

<form onsubmit={submit} oncompositionstart={() => composing = true} oncompositionend={() => composing = false}>
  <p>{$tr('Snooze changes the reminder, not the due date.')}</p>
  <fieldset class="options" disabled={disabled}>
    <legend>{$tr('Snooze duration')}</legend>
    {#each options as item}<label class="choice"><input type="radio" name="snooze-duration" value={item} bind:group={option} />{$tr(item)}</label>{/each}
  </fieldset>
  {#if option === 'Custom Duration'}
    <label>{$tr('Duration in minutes')}<input dir="ltr" inputmode="numeric" bind:value={minutes} {disabled} /></label>
    <p>{$tr('Use 1 to 43,200 minutes (30 days).')}</p>
  {:else if option === 'Custom Until'}
    <fieldset class="timestamp" {disabled}>
      <legend>{$tr('Custom Until')}</legend>
      <p>{$tr('Timezone')}: <bdi>{zone}</bdi></p>
      <label>{$tr('Calendar')}<select value={calendar} onchange={e => changeCalendar(e.currentTarget.value as Calendar)}><option value="gregorian">{$tr('Gregorian')}</option><option value="jalali">{$tr('Jalali')}</option></select></label>
      <div class="date-fields" dir="ltr">
        {#each [['year','Year'], ['month','Month'], ['day','Day']] as [field, label] (field)}
          <label>{$tr(label as 'Year' | 'Month' | 'Day')}<input inputmode="numeric" bind:value={fields[field as 'year' | 'month' | 'day']} /></label>
        {/each}
      </div>
      <label>{$tr('Time')}<input class="clock" dir="ltr" placeholder="09:30" inputmode="numeric" bind:value={fields.clock} /></label>
      <p>{$tr('24-hour time (HH:mm or HH:mm:ss).')} {$tr('Choose a future time within 30 days.')}</p>
      {#if !composing && Object.values(fields).every(Boolean) && !choice}<p role="alert">{$tr('Enter a valid date and time.')}</p>{/if}
    </fieldset>
  {/if}
  {#if pending}<p role="status">{$tr('Resolving date and time…')}</p>{/if}
  {#if failure && failure === key}<div role="alert"><p>{$tr('Snooze preview unavailable. Check the deadline or reopen Snooze to refresh the occurrence.')}</p><button type="button" {disabled} onclick={() => retry++}>{$tr('Retry')}</button></div>{/if}
  {#if preview && !failure && display(preview.effective_until)}
    <div class="preview" aria-live="polite">
      <p><strong>{$tr('Reminder resumes at')}:</strong> <bdi>{display(preview.effective_until)}</bdi></p>
      {#if preview.effective_until < preview.requested_until}
        <p>{$tr('Requested time')}: <bdi>{display(preview.requested_until)}</bdi></p>
        <p>{$tr('The next Fixed occurrence starts sooner. The new occurrence will not be snoozed.')}</p>
      {/if}
      {#if preview.resolution !== 'exact'}<p>{$tr(preview.resolution === 'gap' ? 'This Snooze time was shifted forward by the timezone gap.' : 'This Snooze time occurs twice; the earlier instant was used.')}</p>{/if}
    </div>
  {/if}
  <div class="actions"><button type="submit" class="ui-primary" disabled={disabled || pending || !!failure || composing || !preview || !display(preview.effective_until)}>{$tr('Confirm Snooze')}</button><button type="button" {disabled} onclick={onCancel}>{$tr('Cancel')}</button></div>
</form>

<style>
  form, .timestamp { display: grid; gap: var(--space-2); min-inline-size: 0; }
  fieldset { padding: var(--space-3); margin: 0; min-inline-size: 0; border: 1px solid var(--line); border-radius: var(--radius-control); }
  .options, .date-fields { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: var(--space-2); }
  .date-fields { grid-template-columns: minmax(0,2fr) repeat(2,minmax(0,1fr)); }
  label:not(.choice) { display: grid; gap: var(--space-1); min-inline-size: 0; }
  input:not([type=radio]), select { inline-size: 100%; padding: var(--space-2); }
  .choice { display: flex; align-items: center; gap: var(--space-2); min-block-size: 36px; }
  .preview { border-inline-start: 2px solid var(--line); padding-inline-start: var(--space-2); }
  .actions { display: flex; flex-wrap: wrap; gap: var(--space-2); }
  p { color: var(--muted); margin: 0; overflow-wrap: anywhere; }
</style>
