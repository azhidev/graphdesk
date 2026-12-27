<script lang="ts">
  import type { InsightRow } from '../extensions/habits-contracts';
  import type { MessageKey } from '../i18n';
  import { preferences, tr } from '../preferences';
  import { analyticsDayLabel } from './analytics-dates';
  import { insightAvailability, insightFormatters, type InsightsController, type InsightsSnapshot } from './insights';
  import AnalyticsPeriodControl from './AnalyticsPeriodControl.svelte';

  let { controller, snapshot, disabled, onDetail }: { controller: InsightsController; snapshot: InsightsSnapshot; disabled: boolean; onDetail: (row: InsightRow) => void } = $props();
  const format = $derived(insightFormatters($preferences.language));
  const rows = $derived(snapshot.page?.items ?? []);
  const incomplete = $derived(rows.some(row => insightAvailability(row) === 'incomplete'));
  const noEligible = $derived(rows.length > 0 && rows.every(row => insightAvailability(row) === 'ineligible'));
  let heading: HTMLHeadingElement;
  const day = (value: string) => analyticsDayLabel(value, $preferences.calendar, $preferences.language);
  function paginate(action: () => void, event: MouseEvent) {
    if (disabled || snapshot.loading || (event.currentTarget as HTMLElement).getAttribute('aria-disabled') === 'true') return;
    action();
    // Pagination controls may be removed when the new page arrives.
    heading?.focus();
  }
</script>

{#snippet metric(label: MessageKey, value: string)}
  <div><dt>{$tr(label)}</dt><dd><bdi dir="auto">{value}</bdi></dd></div>
{/snippet}

<section id="habit-insights" aria-labelledby="insights-heading">
  <header>
    <h3 id="insights-heading" bind:this={heading} tabindex="-1">{$tr('Insights')}</h3>
    <AnalyticsPeriodControl period={snapshot.period} {disabled} onSelect={period => controller.select(period)} />
  </header>

  <p class="load-status hint" role="status">{#if snapshot.loading}{$tr('Loading insights…')}{:else if snapshot.page && rows.length}{$tr('Insights page {page}', { page: snapshot.pageNumber })}{/if}</p>
  {#if snapshot.failed}
    <p role="alert">{$tr('Could not load insights. Retry to read this page again.')}</p>
  {/if}
  {#if snapshot.page && !rows.length && snapshot.pageNumber === 1 && snapshot.page.exhausted}
    <p>{$tr('No habits in this graph yet.')}</p>
  {:else if snapshot.page && !rows.length}
    <p>{$tr('No habits on this page.')}</p>
  {:else if noEligible}
    <p>{$tr('No eligible habits on this page for the selected period.')}</p>
  {/if}
  {#if incomplete}<p class="hint">{$tr('The work limit was reached. No partial statistics are shown. Try a shorter period or retry.')}</p>{/if}
  {#if snapshot.failed || incomplete}<button class="retry" type="button" {disabled} aria-disabled={snapshot.loading} onclick={e => paginate(() => controller.retry(), e)}>{$tr('Retry')}</button>{/if}

  <ul class="insight-rows" aria-busy={snapshot.loading}>
    {#each rows as row (row.habit_id)}
      {@const analytics = row.analytics}
      {@const availability = insightAvailability(row)}
      <li class="insight-row">
        <div class="row-heading">
          <h4><button type="button" class="detail-link" id={`analytics-${row.habit_id}`} {disabled} onclick={() => onDetail(row)}><bdi dir="auto">{row.name}</bdi></button></h4>
          <p class="hint">{$tr(analytics.kind === 'positive' ? 'Positive' : 'Negative')}{#if row.archived} · {$tr('Archived')}{/if}</p>
        </div>
        {#if analytics.result.state === 'incomplete'}
          <p class="hint incomplete">{$tr('Incomplete analytics')}</p>
        {:else}
          {@const window = analytics.result.data.window}
          <p class="hint dates"><bdi dir="ltr">{day(window.start_date)} – {day(window.end_date)}</bdi> · <bdi dir="ltr">{window.timezone}</bdi></p>
          {#if analytics.kind === 'negative'}
            {@const { last_lapse, lapses_in_range } = analytics.result.data}
            <p class="hint">{$tr('Elapsed time is current, not limited to the selected period.')}</p><dl>
              {@render metric('Time since last recorded lapse', last_lapse.status === 'recorded' ? format.duration(last_lapse.elapsed_seconds) : $tr('No lapse recorded'))}
              {@render metric('Recorded lapses in period', format.number(lapses_in_range))}
            </dl>
          {:else}
            {@const { fixed, after_completion: after, mixed_modes } = analytics.result.data}
            {#if mixed_modes}<p class="hint">{$tr('Schedule changed during this period. Results are shown separately by mode.')}</p>{/if}
            {#if fixed}
              <h5>{$tr('Fixed Schedule')}</h5>
              <dl>
                {@render metric('Completed occurrences', format.number(fixed.completed))}
                {@render metric('Missed occurrences', format.number(fixed.missed))}
                {@render metric('Completion rate', fixed.completion_rate === null ? $tr('Not available') : format.percent(fixed.completion_rate))}
                {@render metric('Current streak', format.number(fixed.current_streak))}
                {@render metric('Longest streak', format.number(fixed.longest_streak))}
              </dl>
            {/if}
            {#if after}
              <h5>{$tr('After Completion')}</h5>
              <dl>
                {@render metric('Completed cycles', format.number(after.completed_cycles))}
                {@render metric('Average completion interval', after.average_interval_seconds === null ? $tr('Not available') : format.duration(after.average_interval_seconds))}
                {#if after.current_delay_seconds !== null}{@render metric('Current delay', format.duration(after.current_delay_seconds))}{/if}
                {@render metric('On-time streak', after.on_time_streak === null ? $tr('Not applicable') : format.number(after.on_time_streak))}
                {#if after.longest_on_time_streak !== null}{@render metric('Longest on-time streak', format.number(after.longest_on_time_streak))}{/if}
              </dl>
              {#if after.current_delay_seconds !== null}<p class="hint">{$tr('Current delay is measured at refresh, not at the end of the period.')}</p>{/if}
              {#if after.on_time_streak !== null}<p class="hint">{$tr('Unanswered completions are Unknown, not On time.')}</p>{/if}
            {/if}
          {/if}
          {#if availability === 'ineligible'}<p class="hint">{$tr('No eligible occurrences or cycles in this period.')}</p>
          {:else if availability === 'no_activity'}<p class="hint">{$tr('No activity in this period.')}</p>{/if}
        {/if}
      </li>
    {/each}
  </ul>
  <footer>
    <button type="button" {disabled} aria-disabled={snapshot.loading} onclick={e => paginate(() => controller.refresh(), e)}>{$tr(snapshot.pageNumber > 1 ? 'First page' : 'Refresh insights')}</button>
    {#if snapshot.page && !snapshot.page.exhausted}<button type="button" {disabled} aria-disabled={snapshot.loading || snapshot.failed} onclick={e => paginate(() => controller.next(), e)}>{$tr('Next page')}</button>{/if}
  </footer>
</section>

<style>
  section { min-inline-size: 0; margin-block-start: 18px; }
  h3 { font-size: 1.125rem; margin: 0 0 10px; }
  footer { display: flex; flex-wrap: wrap; gap: 6px; }
  button { padding: 6px 10px; }
  [aria-disabled='true'] { opacity: .65; cursor: default; }
  .detail-link { padding: 0; border: 0; background: none; color: var(--ink); text-decoration: underline; text-underline-offset: .16em; font: inherit; text-align: start; overflow-wrap: anywhere; }
  .hint { font-size: .75rem; color: var(--muted); margin-block: 3px; }
  .load-status { min-block-size: 1.25em; margin-block: 12px 0; }
  ul { list-style: none; padding: 0; margin: 0; }
  .insight-row { border-block-end: 1px solid var(--line); padding-block: 12px; min-inline-size: 0; }
  .row-heading { display: flex; flex-wrap: wrap; align-items: baseline; column-gap: 12px; }
  h4 { font-size: .9375rem; margin: 0; overflow-wrap: anywhere; }
  h5 { font-size: .8125rem; margin-block: 7px 3px; }
  dl { display: flex; flex-wrap: wrap; gap: 6px 24px; margin-block: 4px; }
  dl > div { min-inline-size: min(7rem, 100%); max-inline-size: 100%; }
  dt { font-size: .75rem; color: var(--muted); }
  dd { font-size: .875rem; font-weight: 600; margin: 0; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
  [role='alert'], .incomplete { color: var(--danger); }
  .retry { margin-block: 4px; }
  footer { margin-block-start: 14px; }
</style>
