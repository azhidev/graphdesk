<script lang="ts">
  import { tick } from 'svelte';
  import type { AnalyticsPeriod } from '../extensions/habits-contracts';
  import { preferences, tr } from '../preferences';
  import { localDate } from '../dates';
  import { analyticsDayLabel, type CustomAnalyticsPeriod } from './analytics-dates';
  import InsightsPeriodForm from './InsightsPeriodForm.svelte';

  let { period, disabled, onSelect }: { period: AnalyticsPeriod; disabled: boolean; onSelect: (period: AnalyticsPeriod) => void } = $props();
  const choices = [
    ['rolling_7', '7D', 'Last 7 days'], ['rolling_30', '30D', 'Last 30 days'],
    ['rolling_90', '90D', 'Last 90 days'], ['rolling_year', '1Y', 'Last year'],
  ] as const;
  let customOpen = $state(false);
  let customButton: HTMLButtonElement;
  const today = localDate(); // Picker default, not the habit's evaluation date.
  const day = (value: string) => analyticsDayLabel(value, $preferences.calendar, $preferences.language);
  async function apply(value: CustomAnalyticsPeriod) {
    onSelect(value); customOpen = false;
    await tick(); customButton?.focus({ preventScroll: true });
  }
</script>

<div class="insight-periods" role="group" aria-label={$tr('Analytics period')}>
  {#each choices as [kind, label, description] (kind)}
    <button type="button" class="ui-quiet" {disabled} aria-label={$tr(description)} aria-pressed={period.kind === kind} onclick={() => { customOpen = false; onSelect({ kind }); }}>{$tr(label)}</button>
  {/each}
  <button type="button" class="ui-quiet" {disabled} bind:this={customButton} aria-pressed={period.kind === 'custom'} aria-expanded={customOpen} aria-controls={customOpen ? 'insight-custom' : undefined} onclick={() => customOpen = !customOpen}>{$tr('Custom')}</button>
</div>
{#if customOpen}
  {#key $preferences.calendar}
    <InsightsPeriodForm startDay={period.kind === 'custom' ? period.start : today}
      endDay={period.kind === 'custom' ? period.end : today} calendar={$preferences.calendar} {disabled} onApply={apply} />
  {/key}
{/if}
<p class="scope"><strong>{$tr('Showing: {period}', { period: $tr(period.kind === 'custom' ? 'Custom period' : choices.find(x => x[0] === period.kind)![2]) })}</strong>
  {#if period.kind === 'custom'} · <bdi dir="ltr">{day(period.start)} – {day(period.end)}</bdi>{/if}</p>
<p class="hint">{$tr('Rates and streaks are for the selected period. Each habit uses its saved time zone.')}</p>

<style>
  .insight-periods { display: flex; flex-wrap: wrap; gap: 6px; }
  button { padding: 6px 10px; }
  [aria-pressed='true'] { background: var(--selected); color: var(--accent-ink); }
  .scope { font-size: .8125rem; margin-block: 10px 3px; }
  .hint { font-size: .75rem; color: var(--muted); margin-block: 3px; }
</style>
