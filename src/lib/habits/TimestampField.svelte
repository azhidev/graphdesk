<script lang="ts">
  import { onDestroy, untrack } from 'svelte';
  import { preferences, tr } from '../preferences';
  import type { MessageKey } from '../i18n';
  import type { ExtensionAPI } from '../extensions/contracts';
  import { civilLabel } from './time';
  import { TimestampController } from './timestamp';
  let { label, value = $bindable(''), ready = $bindable(false), zone, client, disabled = false, showNow = false }: {
    label: MessageKey; value: string; ready?: boolean; zone: string; client: ExtensionAPI['habits']; disabled?: boolean; showNow?: boolean;
  } = $props();
  let revision = $state(0);
  const controller = new TimestampController(untrack(() => client), untrack(() => value), () => { revision++; }, accepted => value = accepted);
  const display = $derived.by(() => { revision; return controller.snapshot(); });
  let lastZone: string | undefined, lastCalendar: string | undefined;
  $effect(() => {
    const selectedZone = zone, calendar = $preferences.calendar;
    untrack(() => {
      if (selectedZone === lastZone && calendar === lastCalendar) return;
      lastZone = selectedZone; lastCalendar = calendar;
      controller.configure(selectedZone, calendar);
    });
  });
  $effect(() => { ready = display.ready && !display.pending; });
  onDestroy(() => controller.dispose());
  export function isReady() { return controller.ready && !controller.pending && !controller.composing && controller.zone === zone.trim(); }
</script>
<fieldset class="timestamp" disabled={disabled} oncompositionstart={() => controller.setComposing(true)} oncompositionend={() => controller.setComposing(false)}>
  <legend>{$tr(label)}</legend>
  <div class="interpretation"><span>{$tr('Timezone')}: <bdi>{zone || $tr('Choose an IANA timezone.')}</bdi></span>{#if showNow}<button type="button" onclick={() => controller.now()}>{$tr('Now')}</button>{/if}</div>
  <label class="calendar">{$tr('Calendar')}<select value={display.calendar} onchange={e => controller.configure(zone, e.currentTarget.value as 'gregorian' | 'jalali')}><option value="gregorian">{$tr('Gregorian')}</option><option value="jalali">{$tr('Jalali')}</option></select></label>
  <div class="date-fields" dir="ltr">
    {#each ['year', 'month', 'day'] as key}
      <label>{$tr(key === 'year' ? 'Year' : key === 'month' ? 'Month' : 'Day')}<input inputmode="numeric" value={display.fields[key as 'year' | 'month' | 'day']} disabled={disabled || display.advanced || display.unsupported} oninput={e => controller.edit(key as 'year' | 'month' | 'day', e.currentTarget.value)} /></label>
    {/each}
  </div>
  <label>{$tr('Time')}<input class="clock" dir="ltr" inputmode="numeric" placeholder="09:30:00" value={display.fields.clock} disabled={disabled || display.advanced || display.unsupported} oninput={e => controller.edit('clock', e.currentTarget.value)} /></label>
  <p>{$tr('24-hour time (HH:mm or HH:mm:ss).')}</p>
  {#if display.pending}<p role="status">{$tr('Resolving date and time…')}</p>{/if}
  {#if display.ready && display.result}
    <p class="preview"><bdi>{civilLabel(display.result.local, display.calendar, $preferences.language)} · {display.result.timezone}</bdi></p>
    {#if display.result.resolution !== 'exact'}<p class="notice" role="status">{$tr(display.result.resolution === 'gap' ? 'This local time did not exist. It was shifted forward by the timezone gap; the resolved time is shown above.' : 'This local time occurs twice. The earlier instant was selected; the resolved time is shown above.')}</p>{/if}
  {/if}
  {#if display.unsupported}<p role="status">{$tr('This date cannot be used in Jalali. Its Gregorian identity is unchanged.')} {$tr('Choose Gregorian or Advanced to keep this instant accessible.')}</p>{/if}
  {#if display.error}<p role="alert">{$tr(display.error as MessageKey)}</p><button type="button" onclick={() => controller.refresh()}>{$tr('Retry conversion')}</button>{/if}
  <details open={display.advanced} ontoggle={e => { const el = e.currentTarget; if (el.open !== controller.advanced && !controller.setAdvanced(el.open)) el.open = controller.advanced; }}>
    <summary>{$tr('Advanced')}</summary>
    <label>{$tr('Gregorian ISO timestamp with explicit offset')}<input dir="ltr" value={display.advancedText} disabled={disabled || !display.advanced} oninput={e => controller.editAdvanced(e.currentTarget.value)} placeholder="2026-11-09T09:00:00+03:30" autocomplete="off" spellcheck="false" /></label>
  </details>
</fieldset>
<style>
  .timestamp { min-width: 0; margin: 0; padding: 12px; border: 1px solid var(--line); border-radius: var(--radius-control); display: grid; gap: 10px; } legend { font-weight: 600; padding-inline: 4px; } label { display: grid; gap: 5px; min-width: 0; } input, select { width: 100%; padding: 8px; font-variant-numeric: tabular-nums; } .date-fields { display: grid; grid-template-columns: 2fr 1fr 1fr; gap: 8px; } p { font-size: 12px; margin: 0; overflow-wrap: anywhere; color: var(--muted); } .notice { color: var(--warning); } [role='alert'] { color: var(--danger); } .interpretation { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; overflow-wrap: anywhere; } .interpretation button { padding: 5px 10px; } .calendar { grid-template-columns: auto 1fr; align-items: center; font-size: 12px; } summary { cursor: pointer; color: var(--muted); font-size: 12px; } details label { margin-block-start: 8px; }
</style>
