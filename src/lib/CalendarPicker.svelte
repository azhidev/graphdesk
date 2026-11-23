<script lang="ts">
  import { calendarFields, calendarDate, dateNumber, CalendarError, type Calendar } from './dates';
  import { tr } from './preferences';
  import { untrack } from 'svelte';
  import { busyControl } from './busyControl';
  import CalendarFields from './CalendarFields.svelte';
  let { day, calendar, disabled = false, busy = false, onOpen }: { day: string; calendar: Calendar; disabled?: boolean; busy?: boolean; onOpen: (day: string) => void } = $props();
  let value = $state({ year: '', month: '', day: '' }), issue = $state('');
  $effect(() => {
    const civil = day, system = calendar;
    untrack(() => {
      try { const fields = calendarFields(civil, system); value = { year: String(fields.year), month: String(fields.month), day: String(fields.day) }; issue = ''; }
      catch (e) { value = { year: '', month: '', day: '' }; issue = e instanceof CalendarError && e.name === 'unsupported' ? 'unsupported' : 'invalid'; }
    });
  });
  function open(event: SubmitEvent) {
    event.preventDefault();
    if (disabled || busy) return; // Includes Enter in a field and requestSubmit().
    try { const civil = calendarDate({ year: dateNumber(value.year), month: dateNumber(value.month), day: dateNumber(value.day) }, calendar); issue = ''; onOpen(civil); }
    catch (e) { issue = e instanceof CalendarError && e.name === 'unsupported' ? 'unsupported' : 'invalid'; }
  }
</script>
<form onsubmit={open} aria-label={$tr('Journal date')}>
  <CalendarFields bind:value disabled={disabled || busy} />
  {#if issue}<p role="alert">{$tr(issue === 'unsupported' ? 'This date cannot be used in Jalali. Its Gregorian identity is unchanged.' : 'Enter a valid date.')}</p>{/if}
  <button disabled={disabled} use:busyControl={busy}>{$tr('Open journal')}</button>
</form>
<style>
  button { font: inherit; padding: .5rem; margin-block: .4rem; } [role='alert'] { color: var(--danger); }
</style>
