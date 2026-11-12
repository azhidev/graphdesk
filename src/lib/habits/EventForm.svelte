<script lang="ts">
  import { onMount, untrack } from 'svelte';
  import type { Habit, EventKind, HabitsRequest } from '../extensions/habits-contracts';
  import { tr } from '../preferences';
  import { eventInput } from './forms';
  import { instantInput } from './time';
  import TimestampField from './TimestampField.svelte';
  import type { ExtensionAPI } from '../extensions/contracts';
  import { preferencesApi } from '../api';
  let { habit, disabled, onSave, client, onCancel, onLarge = () => {} }: { habit: Habit; disabled: boolean; onSave: (request: HabitsRequest) => Promise<void>; client: ExtensionAPI['habits']; onCancel?: () => void; onLarge?: (large: boolean) => void } = $props();
  const id = crypto.randomUUID();
  let kind = $state<EventKind>(untrack(() => habit.definition.kind === 'positive' ? 'completion' : 'lapse'));
  let time = $state(instantInput()), start = $state(''), end = $state(''), issue = $state('');
  let zone = $state(untrack(() => habit.definition.schedule?.timezone ?? (habit.definition.kind === 'positive' ? 'UTC' : '')));
  let timeReady = $state(false), startReady = $state(false), endReady = $state(false);
  let timeField = $state<TimestampField>(), startField = $state<TimestampField>(), endField = $state<TimestampField>();
  $effect(() => { onLarge(kind === 'confirmation'); });
  onMount(() => {
    let live = true;
    if (habit.definition.kind === 'negative') void preferencesApi.habitTimezone().then(r => { if (live && !zone) zone = r.resolved ?? ''; }).catch(() => { if (live) issue = 'System timezone unavailable. Choose an IANA timezone.'; });
    return () => { live = false; };
  });
  async function save(e: SubmitEvent) {
    e.preventDefault(); if (disabled || !timeField?.isReady() || (kind === 'confirmation' && (!startField?.isReady() || !endField?.isReady()))) return;
    try { const input = eventInput(habit, id, kind, time, start, end); issue = ''; await onSave({ op: 'record', input }); }
    catch (e) { issue = e instanceof Error ? e.message : String(e); }
  }
</script>
<form onsubmit={save}>
  <p><bdi dir="auto">{habit.definition.name}</bdi></p>
  <label>{$tr('Interpretation timezone')}<input dir="ltr" bind:value={zone} placeholder="Asia/Tehran" required {disabled} /></label>
  <p class="hint">{$tr('This timezone is for entry only. Stored events remain UTC instants; historical events are not reinterpreted.')}</p>
  {#if habit.definition.kind === 'negative'}
    <label>{$tr('Event kind')}<select bind:value={kind} {disabled}><option value="lapse">{$tr('lapse')}</option><option value="confirmation">{$tr('confirmation')}</option></select></label>
    <p class="hint">{$tr('No schedule or reminders. Missing reports mean unknown, not success.')}</p>
  {/if}
  <TimestampField label="Event time" bind:this={timeField} bind:value={time} bind:ready={timeReady} {zone} {client} {disabled} showNow />
  {#if kind === 'confirmation'}
    <TimestampField label="Period start (inclusive)" bind:this={startField} bind:value={start} bind:ready={startReady} {zone} {client} {disabled} />
    <TimestampField label="Period end (exclusive)" bind:this={endField} bind:value={end} bind:ready={endReady} {zone} {client} {disabled} />
    <p class="hint">{$tr('Confirmation reports a completed half-open period in the selected interpretation timezone. Missing reports remain unknown.')}</p>
  {/if}
  {#if issue}<p role="alert">{$tr(issue as Parameters<typeof $tr>[0])}</p>{/if}
  <div class="form-actions"><button disabled={disabled || !timeReady || (kind === 'confirmation' && (!startReady || !endReady))}>{$tr('Save event')}</button>{#if onCancel}<button type="button" {disabled} onclick={onCancel}>{$tr('Cancel')}</button>{/if}</div>
</form>
<style>
  form, label { display: grid; gap: 8px; } form { gap: 16px; } p { margin: 0; } .hint { font-size: 12px; color: var(--muted); } input, select { padding: 8px; width: 100%; } button { padding: 9px; } [role='alert'] { color: var(--danger); } .form-actions { display: flex; gap: 8px; flex-wrap: wrap; }
</style>
