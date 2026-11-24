<script lang="ts">
  import { tick } from 'svelte';
  import { preferences, tr } from '../preferences';
  import type { PositiveAnalytics } from '../extensions/habits-contracts';
  import { adjacentDay } from '../dates';
  import { analyticsDayLabel } from './analytics-dates';
  import { ACTIVITY_PAGE, calendarPage } from './individual-analytics';
  let { data }: { data: PositiveAnalytics } = $props();
  let pageStart = $state<string>();
  let selected = $state<string>();
  let grid: HTMLUListElement;
  const start = $derived(pageStart ?? data.window.start_date);
  const page = $derived(calendarPage(start, data.window.end_date));
  const buckets = $derived(new Map(data.activity.map(d => [d.date, d])));
  const date = (day: string) => analyticsDayLabel(day, $preferences.calendar, $preferences.language);
  const dayColumn = (day: string) => date(day).slice(-2);
  function statuses(day: string) {
    const bucket = buckets.get(day);
    const states = [];
    if (bucket?.fixed_completed) states.push({ mark: '✓', label: $tr('Completed occurrences: {count}', { count: bucket.fixed_completed }) });
    if (bucket?.fixed_missed) states.push({ mark: '×', label: $tr('Missed occurrences: {count}', { count: bucket.fixed_missed }) });
    if (bucket?.completed_cycles) states.push({ mark: '•', label: $tr('Completed cycles: {count}', { count: bucket.completed_cycles }) });
    if (data.open_date === day) states.push({ mark: '◉', label: $tr(data.fixed?.open?.completed ? 'Current occurrence (completed)' : 'Current occurrence (open)') });
    if (!states.length) states.push(day > data.today ? { mark: '○', label: $tr('Future date') } :
      { mark: '–', label: $tr(data.fixed ? 'No eligible occurrence recorded for this date' : 'No recorded completion cycles') });
    return states;
  }
  async function move(value: string) {
    pageStart = value; selected = undefined;
    await tick(); grid?.querySelector('button')?.focus();
  }
</script>

<section aria-labelledby="habit-activity-heading" class="habit-activity">
  <h4 id="habit-activity-heading">{$tr('Activity Calendar')}</h4>
  <p class="hint">{#if data.fixed}✓ {$tr('Completed occurrences')} · × {$tr('Missed occurrences')} · ◉ {$tr('Current occurrence')} · {/if}{#if data.after_completion}• {$tr('Completed cycles')} · {/if}○ {$tr('Future date')} · – {$tr('No eligible activity')}</p>
  <p class="hint"><bdi dir="ltr">{date(page.days[0])} – {date(page.days.at(-1)!)}</bdi></p>
  <ul bind:this={grid} class="activity-grid" aria-label={$tr('Activity Calendar')}>
    {#each page.days as day (day)}
      {@const labels = statuses(day)}
      <li><button type="button" aria-pressed={selected === day} aria-label={`${date(day)}: ${labels.map(s => s.label).join(' · ')}`} onclick={() => selected = day}>
        <bdi>{dayColumn(day)}</bdi><span aria-hidden="true">{labels.map(s => s.mark).join(' ')}</span>
      </button></li>
    {/each}
  </ul>
  <p class="day-detail" role="status">{#if selected}<bdi dir="ltr">{date(selected)}</bdi> · {statuses(selected).map(s => s.label).join(' · ')}{:else}{$tr('Choose a date to read its activity.')}{/if}</p>
  <div class="pages">
    {#if start !== data.window.start_date}<button type="button" onclick={() => move(adjacentDay(start, -ACTIVITY_PAGE))}>{$tr('Previous dates')}</button>{/if}
    {#if page.next}<button type="button" onclick={() => move(page.next!)}>{$tr('Next dates')}</button>{/if}
  </div>
</section>

<style>
  h4 { margin-block: 20px 4px; }
  .hint, .day-detail { color: var(--muted); font-size: .8rem; margin-block: 6px; }
  .activity-grid { list-style: none; padding: 0; display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); max-inline-size: 34rem; gap: 4px; margin-block: 8px; }
  .activity-grid button { width: 100%; min-block-size: 2.75rem; padding: 2px; display: grid; place-content: center; font-size: .75rem; }
  .activity-grid button span { font-size: .7rem; }
  [aria-pressed='true'] { background: var(--selected); color: var(--accent-ink); }
  .day-detail { min-block-size: 2.4em; }
  .pages { display: flex; gap: 6px; flex-wrap: wrap; }
  .pages button { padding: 6px 10px; }
</style>
