<script lang="ts">
  import { onMount, untrack } from 'svelte';
  import type { Habit, HabitsRequest } from '../extensions/habits-contracts';
  import { preferencesApi } from '../api';
  import { tr } from '../preferences';
  import { definitionInput, type DefinitionDraft } from './forms';
  import { instantInput } from './time';
  import TimestampField from './TimestampField.svelte';
  import type { ExtensionAPI } from '../extensions/contracts';
  let { habit, disabled, onSave, client, onCancel }: { habit: Habit | null; disabled: boolean; onSave: (request: HabitsRequest) => Promise<void>; client: ExtensionAPI['habits']; onCancel?: () => void } = $props();
  const original = untrack(() => habit);
  const id = original?.id ?? crypto.randomUUID();
  const schedule = original?.definition.schedule;
  let draft = $state<DefinitionDraft>({
    name: original?.definition.name ?? '', kind: original?.definition.kind ?? 'positive',
    anchor: instantInput(schedule?.anchor), every: schedule?.every ?? 1, unit: schedule?.unit ?? 'days',
    mode: schedule?.mode ?? 'fixed', zone: schedule?.timezone ?? (original ? 'UTC' : ''),
    native_notifications: original?.definition.native_notifications ?? false,
    dueClock: original?.definition.due_clock ?? '',
  });
  let issue = $state(''), zoneLoading = $state(!original);
  let anchorReady = $state(false);
  let anchorField = $state<TimestampField>();
  onMount(() => {
    let live = true;
    if (!original) void preferencesApi.habitTimezone().then(r => { if (live && !draft.zone) draft.zone = r.resolved ?? ''; }).catch(() => { if (live) issue = 'System timezone unavailable. Choose an IANA timezone.'; }).finally(() => { if (live) zoneLoading = false; });
    return () => { live = false; };
  });
  async function save(e: SubmitEvent) {
    e.preventDefault(); if (disabled || (draft.kind === 'positive' && (zoneLoading || !anchorField?.isReady()))) return;
    try {
      const definition = definitionInput(draft, original); issue = '';
      await onSave(original ? { op: 'update', id, expected_revision: original.revision, definition } : { op: 'create', input: { id, definition } });
    } catch (e) { issue = e instanceof Error ? e.message : String(e); }
  }
</script>
<form onsubmit={save}>
  <label>{$tr('Name')}<input dir="auto" bind:value={draft.name} maxlength="512" required {disabled} /></label>
  <label>{$tr('Kind')}<select bind:value={draft.kind} disabled={disabled || !!original}><option value="positive">{$tr('Positive')}</option><option value="negative">{$tr('Negative')}</option></select></label>
  {#if draft.kind === 'positive'}
    <TimestampField label="First occurrence" bind:this={anchorField} bind:value={draft.anchor} bind:ready={anchorReady} zone={draft.zone} {client} {disabled} />
    <div class="pair"><label>{$tr('Interval')}<input type="number" min="1" max="10000" step="1" bind:value={draft.every} required {disabled} /></label>
    <label>{$tr('Unit')}<select bind:value={draft.unit} {disabled}>{#each ['hours', 'days', 'weeks', 'months', 'years'] as unit}<option value={unit}>{$tr(unit as 'hours' | 'days' | 'weeks' | 'months' | 'years')}</option>{/each}</select></label></div>
    <label>{$tr('Mode')}<select bind:value={draft.mode} {disabled}><option value="fixed">{$tr('Fixed')}</option><option value="after_completion">{$tr('After Completion')}</option></select></label>
    <label>{$tr('Timezone')}<input dir="ltr" bind:value={draft.zone} placeholder="Asia/Tehran" required disabled={disabled || zoneLoading} /></label>
    <div class="due-clock">
      <label>{$tr('Explicit due clock (optional)')}<input dir="ltr" bind:value={draft.dueClock} maxlength="8" placeholder="HH:mm" aria-describedby="habit-due-clock-help" {disabled} /></label>
      <p id="habit-due-clock-help" class="hint">{$tr('A due clock enables optional on-time reporting. It does not change your schedule or reminders.')}</p>
    </div>
    <p class="summary">{$tr('Every')} <bdi>{draft.every}</bdi> {$tr(draft.unit)} · {$tr(draft.mode === 'fixed' ? 'Fixed' : 'After Completion')}<br />
      {$tr(draft.mode === 'fixed' ? 'Only the current occurrence is due; missed occurrences do not accumulate.' : 'The next deadline follows the latest completion.')}</p>
    {#if draft.unit === 'months' || draft.unit === 'years'}<p class="hint">{$tr('Monthly and yearly recurrence uses Gregorian boundaries, not Jalali recurrence.')}</p>{/if}
    {#if original}<p class="hint">{$tr('Changing timezone preserves the anchor instant. Edit the timestamp too to change its local clock. Review the preview before saving.')}</p>{/if}
    <div class="desktop-notifications">
      <label><input type="checkbox" bind:checked={draft.native_notifications} aria-describedby="habit-desktop-notification-help" {disabled} />{$tr('Send desktop notifications for this habit')}</label>
      <p id="habit-desktop-notification-help" class="hint">{$tr('GraphDesk only sends desktop notifications while it is running. In-app reminders are unchanged.')}</p>
    </div>
  {:else}<p class="hint">{$tr('No schedule or reminders. Missing reports mean unknown, not success.')}</p>{/if}
  {#if issue}<p role="alert">{$tr(issue as Parameters<typeof $tr>[0])}</p>{/if}
  <div class="form-actions"><button class="primary" disabled={disabled || (draft.kind === 'positive' && (zoneLoading || !anchorReady))}>{$tr('Save habit')}</button>{#if onCancel}<button type="button" {disabled} onclick={onCancel}>{$tr('Cancel')}</button>{/if}</div>
</form>
<style>
  form, label { display: grid; gap: 7px; } form { gap: 15px; } input, select { width: 100%; padding: 8px; } .pair { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; } p { margin: 0; } .hint { color: var(--muted); font-size: 12px; } .summary { padding: 12px; background: var(--hover); border-radius: var(--radius-control); } button { padding: 9px 14px; } [role='alert'] { color: var(--danger); } .form-actions { display: flex; gap: 8px; flex-wrap: wrap; }
  .desktop-notifications { display: grid; gap: 5px; }
  .due-clock { display: grid; gap: 5px; }
  .desktop-notifications label { display: flex; align-items: baseline; }
  .desktop-notifications input { width: auto; padding: 0; margin-inline: 0; }
</style>
