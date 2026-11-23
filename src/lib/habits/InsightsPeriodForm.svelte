<script lang="ts">
  import { onMount, untrack } from 'svelte';
  import CalendarFields, { type CivilFieldsInput } from '../CalendarFields.svelte';
  import { calendarFields, dateNumber, CalendarError, type Calendar } from '../dates';
  import { tr } from '../preferences';
  import { analyticsDateIssue, customAnalyticsPeriod, type CustomAnalyticsPeriod } from './analytics-dates';

  let { startDay, endDay, calendar, disabled, onApply }: {
    startDay: string; endDay: string; calendar: Calendar; disabled: boolean;
    onApply: (period: CustomAnalyticsPeriod) => void;
  } = $props();
  function fields(day: string, system: Calendar): CivilFieldsInput {
    try {
      const { year, month, day: date } = calendarFields(day, system);
      return { year: String(year), month: String(month), day: String(date) };
    } catch { return { year: '', month: '', day: '' }; }
  }
  let start = $state(untrack(() => fields(startDay, calendar)));
  let end = $state(untrack(() => fields(endDay, calendar)));
  let issue = $state<'invalid' | 'unsupported' | 'range' | 'order' | null>(null);
  let form: HTMLFormElement;
  let composing = false;
  onMount(() => { if (!disabled) form.querySelector('input')?.focus(); });
  function apply(event: SubmitEvent) {
    event.preventDefault();
    if (disabled || composing) return;
    const parse = ({ year, month, day }: CivilFieldsInput) => ({ year: dateNumber(year), month: dateNumber(month), day: dateNumber(day) });
    try {
      const period = customAnalyticsPeriod(parse(start), parse(end), calendar);
      issue = analyticsDateIssue(period);
      if (!issue) onApply(period);
    } catch (error) {
      issue = error instanceof CalendarError && error.name === 'unsupported' ? 'unsupported' : 'invalid';
    }
  }
</script>

<form class="insight-custom" id="insight-custom" aria-label={$tr('Custom period')} bind:this={form} onsubmit={apply}
    oncompositionstart={() => composing = true} oncompositionend={() => composing = false}>
  <div class="range">
    <fieldset><legend>{$tr('Start date')}</legend><CalendarFields bind:value={start} {disabled} /></fieldset>
    <fieldset><legend>{$tr('End date')}</legend><CalendarFields bind:value={end} {disabled} /></fieldset>
  </div>
  <p>{$tr(calendar === 'jalali' ? 'Jalali' : 'Gregorian')} · {$tr('Both dates are included.')}</p>
  {#if issue}<p role="alert">{$tr(issue === 'order' ? 'Start date must not be after end date.' : issue === 'range' ? 'Choose supported dates spanning at most 3,660 days.' : issue === 'unsupported' ? 'This date cannot be used in Jalali. Its Gregorian identity is unchanged.' : 'Enter a valid date.')}</p>{/if}
  <button type="submit" {disabled}>{$tr('Apply period')}</button>
</form>

<style>
  form { margin-block: 12px; }
  .range { display: flex; flex-wrap: wrap; gap: 12px 20px; }
  fieldset { border: 0; padding: 0; margin: 0; min-inline-size: 0; flex: 0 1 15rem; }
  legend { font-weight: 600; padding: 0; margin-block-end: .3rem; }
  p { color: var(--muted); font-size: 12px; margin-block: .45rem; }
  [role='alert'] { color: var(--danger); }
  button { padding: 6px 10px; }
</style>
