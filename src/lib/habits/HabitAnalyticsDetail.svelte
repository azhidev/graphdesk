<script lang="ts">
  import { onMount, tick } from 'svelte';
  import type { AnalyticsPeriod, AnalyticsWindow } from '../extensions/habits-contracts';
  import type { MessageKey } from '../i18n';
  import { preferences, tr } from '../preferences';
  import { analyticsDayLabel } from './analytics-dates';
  import { insightFormatters } from './insights';
  import { instantInput, zonedLabel } from './time';
  import type { DetailState, DetailTarget } from './individual-analytics';
  import AnalyticsPeriodControl from './AnalyticsPeriodControl.svelte';
  import HabitActivity from './HabitActivity.svelte';
  let { target, detail, period, disabled, onSelect, onBack, onRefresh }: {
    target: DetailTarget; detail: DetailState; period: AnalyticsPeriod; disabled: boolean;
    onSelect: (period: AnalyticsPeriod) => void; onBack: () => void; onRefresh: () => void;
  } = $props();
  let heading: HTMLHeadingElement;
  let list = $state<HTMLOListElement>();
  let offset = $state(0);
  const limit = 20;
  const format = $derived(insightFormatters($preferences.language));
  const data = $derived('data' in detail ? detail.data : null);
  const names = $derived($preferences.language);
  const day = (d: string) => analyticsDayLabel(d, $preferences.calendar, names);
  function timestamp(at: number, zone: string) {
    try { return zonedLabel(at, zone, $preferences.calendar, names); }
    catch { return instantInput(at); }
  }
  async function timelinePage(next: number) {
    offset = next; await tick(); list?.focus();
  }
  function refresh() { offset = 0; heading?.focus(); onRefresh(); }
  onMount(() => heading?.focus());
</script>

{#snippet metric(label: MessageKey, value: string)}
  <div><dt>{$tr(label)}</dt><dd><bdi dir="auto">{value}</bdi></dd></div>
{/snippet}
{#snippet windowLabel(window: AnalyticsWindow)}
  <p class="hint"><bdi dir="ltr">{day(window.start_date)} – {day(window.end_date)}</bdi> · <bdi dir="ltr">{window.timezone}</bdi></p>
{/snippet}

<section class="habit-analytics-detail" aria-labelledby="individual-analytics-heading">
  <button type="button" {disabled} onclick={onBack}>{$tr('Back to Insights')}</button>
  <h3 bind:this={heading} id="individual-analytics-heading" tabindex="-1"><bdi dir="auto">{data?.name ?? target.name}</bdi></h3>
  <p class="hint">{$tr('Habit analytics')} · {$tr(target.kind === 'positive' ? 'Positive' : 'Negative')}{#if data?.archived} · {$tr('Archived')}{/if}</p>
  <AnalyticsPeriodControl {period} {disabled} onSelect={value => { offset = 0; onSelect(value); }} />
  <div class="detail-results" aria-busy={detail.state === 'loading'}>
    {#if detail.state === 'loading'}<p role="status">{$tr('Loading insights…')}</p>
    {:else if detail.state === 'error' || detail.state === 'unavailable'}
      <p role="alert">{$tr(detail.state === 'unavailable' ? 'This habit is no longer available.' : 'Could not load habit analytics.')}</p>
    {:else if detail.state === 'incomplete'}
      <p role="status"><strong>{$tr('Incomplete analytics')}</strong><br />{$tr('The work limit was reached. No partial statistics are shown. Try a shorter period or retry.')}</p>
    {:else if detail.state === 'positive'}
      {@const positive = detail.data}
      {@render windowLabel(positive.window)}
      {#if positive.mixed_modes}<p class="hint">{$tr('Schedule changed during this period. Results are shown separately by mode.')}</p>{/if}
      {#if positive.fixed}
        {@const fixed = positive.fixed}
        <h4>{$tr('Fixed Schedule')}</h4><dl>
          {@render metric('Completed occurrences', format.number(fixed.completed))}
          {@render metric('Missed occurrences', format.number(fixed.missed))}
          {@render metric('Completion rate', fixed.completion_rate === null ? $tr('Not available') : format.percent(fixed.completion_rate))}
          {@render metric('Current streak', format.number(fixed.current_streak))}
          {@render metric('Longest streak', format.number(fixed.longest_streak))}
        </dl>
        {#if fixed.open && positive.open_date}<p class="hint">{$tr(fixed.open.completed ? 'Current occurrence (completed)' : 'Current occurrence (open)')}: <bdi dir="ltr">{timestamp(fixed.open.start, positive.window.timezone)}</bdi> – <bdi dir="ltr">{timestamp(fixed.open.end, positive.window.timezone)}</bdi></p>{/if}
      {/if}
      {#if positive.after_completion}
        {@const cycles = positive.after_completion}
        <h4>{$tr('After Completion')}</h4><dl>
          {@render metric('Completed cycles', format.number(cycles.completed_cycles))}
          {@render metric('Average completion interval', cycles.average_interval_seconds === null ? $tr('Not available') : format.duration(cycles.average_interval_seconds))}
          {#if cycles.current_delay_seconds !== null}{@render metric('Current delay', format.duration(cycles.current_delay_seconds))}{/if}
          {@render metric('On-time streak', cycles.on_time_streak === null ? $tr('Not applicable') : format.number(cycles.on_time_streak))}
          {#if cycles.longest_on_time_streak !== null}{@render metric('Longest on-time streak', format.number(cycles.longest_on_time_streak))}{/if}
        </dl>
        {#if cycles.current_delay_seconds !== null}<p class="hint">{$tr('Current delay is measured at refresh, not at the end of the period.')}</p>{/if}
        {#if cycles.on_time_streak !== null}<p class="hint">{$tr('Unanswered completions are Unknown, not On time.')}</p>{/if}
      {/if}
      {#if !positive.fixed && !positive.after_completion}<p>{$tr('No eligible occurrences or cycles in this period.')}</p>
      {:else if !positive.activity.length && !positive.open_date}<p>{$tr('No activity in this period.')}</p>{/if}
      <HabitActivity data={positive} />
    {:else if detail.state === 'negative'}
      {@const negative = detail.data}
      {@const lapse = negative.last_lapse}
      {@render windowLabel(negative.window)}
      <h4>{$tr('Time since last recorded lapse')}</h4>
      <p class="current-value">{lapse.status === 'recorded' ? format.duration(lapse.elapsed_seconds) : $tr('No lapse recorded')}</p>
      {#if lapse.status === 'recorded'}<p class="hint"><bdi dir="ltr">{timestamp(lapse.occurred_at, negative.window.timezone)}</bdi></p>{/if}
      <p class="hint">{$tr('Elapsed time is current, not limited to the selected period.')}</p>
      <h4>{$tr('Recorded-lapse timeline')}</h4>
      <p class="hint">{$tr('Unreported periods are unknown')}</p>
      {#if negative.lapses.length}
        <p>{$tr('Recorded lapses in period')}: <bdi>{format.number(negative.lapses.length)}</bdi></p>
        <ol class="lapse-timeline" bind:this={list} tabindex="-1" aria-label={$tr('Recorded-lapse timeline')} start={offset + 1}>
          {#each negative.lapses.slice(offset, offset + limit) as event (event.event_id)}
            <li><bdi dir="ltr">{timestamp(event.occurred_at, negative.window.timezone)}</bdi></li>
          {/each}
        </ol>
        <div class="pages">
          {#if offset > 0}<button type="button" onclick={() => timelinePage(offset - limit)}>{$tr('Previous page')}</button>{/if}
          {#if offset + limit < negative.lapses.length}<button type="button" onclick={() => timelinePage(offset + limit)}>{$tr('Next page')}</button>{/if}
        </div>
      {:else}<p>{$tr('No recorded lapses in this period.')}</p>{/if}
    {/if}
  </div>
  <footer><button type="button" disabled={disabled || detail.state === 'loading'} onclick={refresh}>{$tr(detail.state === 'positive' || detail.state === 'negative' || detail.state === 'loading' ? 'Refresh insights' : 'Retry')}</button></footer>
</section>

<style>
  section { margin-block-start: 16px; min-inline-size: 0; }
  button { padding: 6px 10px; }
  h3 { font-size: 1.15rem; margin-block: 14px 4px; overflow-wrap: anywhere; }
  h4 { margin-block: 16px 4px; }
  .hint { font-size: .8rem; color: var(--muted); margin-block: 5px; overflow-wrap: anywhere; }
  dl { display: flex; flex-wrap: wrap; column-gap: 22px; row-gap: 8px; margin-block: 6px; }
  dt { color: var(--muted); font-size: .78rem; }
  dd { font-weight: 600; margin: 0; }
  .current-value { font-weight: 650; margin-block: 4px; }
  .detail-results { margin-block-start: 16px; }
  .lapse-timeline { padding-inline-start: 1.6rem; }
  .lapse-timeline li { padding-block: 5px; border-block-end: 1px solid var(--line); overflow-wrap: anywhere; }
  .pages { display: flex; flex-wrap: wrap; gap: 6px; }
  [role='alert'] { color: var(--danger); }
  footer { margin-block-start: 14px; }
</style>
