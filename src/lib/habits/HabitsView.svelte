<script lang="ts">
  import { onDestroy, tick, untrack } from 'svelte';
  import type { ExtensionAPI } from '../extensions/contracts';
  import type { AnalyticsPeriod, Habit, HabitEvent, HabitFilter, HabitsRequest, InsightRow, SnoozeGuard } from '../extensions/habits-contracts';
  import { preferences, tr, type SnoozeOption } from '../preferences';
  import { HabitsController } from './controller';
  import { InsightsController, type InsightsSnapshot } from './insights';
  import HabitsInsights from './HabitsInsights.svelte';
  import HabitAnalyticsDetail from './HabitAnalyticsDetail.svelte';
  import { IndividualAnalytics, type DetailState, type DetailTarget } from './individual-analytics';
  import TimelinessControl from './TimelinessControl.svelte';
  import HabitForm from './HabitForm.svelte';
  import EventForm from './EventForm.svelte';
  import SnoozeForm from './SnoozeForm.svelte';
  import { zonedLabel } from './time';
  import ErrorNotice from '../ErrorNotice.svelte';
  import WorkflowSurface from './WorkflowSurface.svelte';
  import RowMenu from './RowMenu.svelte';
  import { queryConfig } from '#habits-query-config';
  let { client, disabled, onGuard, onMutation = () => {}, onRememberSnooze = () => {}, timeRevision = 0, dueIntent = 0 }: {
    client: ExtensionAPI['habits']; disabled: boolean; onGuard: (blocked: boolean) => void;
    onMutation?: (pending: boolean) => void; onRememberSnooze?: (option: SnoozeOption) => void; timeRevision?: number; dueIntent?: number;
  } = $props();
  let revision = $state(0);
  const filters = ['due', 'all', 'archived', 'insights'] as const;
  const model = new HabitsController(untrack(() => client), () => { revision++; }, pending => onMutation(pending));
  const insights = new InsightsController(untrack(() => client), value => { insightsSnapshot = value; });
  let insightsSnapshot = $state.raw<InsightsSnapshot>(insights.snapshot);
  let showingInsights = $state(false);
  let detailTarget = $state.raw<DetailTarget | null>(null);
  let detail = $state.raw<DetailState>({ state: 'loading' });
  const individual = new IndividualAnalytics(untrack(() => client), value => { detail = value; });
  let promptEvent = $state.raw<{ event: HabitEvent; habit: Habit } | null>(null);
  let inspected = $state<string>();
  let focusInsight = $state<string>();
  let refreshListOnReturn = false;
  let lastTimeRevision = untrack(() => timeRevision), lastDueIntent = untrack(() => dueIntent);
  const snapshot = $derived.by(() => { revision; return { habits: model.habits, events: model.events, selected: model.selected, statuses: model.statuses, busy: model.busy, scanning: model.scanning, stopped: model.stopped, pending: model.pending, reconciling: model.reminderReconciliationPending, error: model.error, more: model.more, moreEvents: model.moreEvents, loaded: model.loaded, filter: model.filter, pageFilter: model.pageFilter, stale: model.stale }; });
  let guard: HTMLDialogElement;
  let form = $state<'habit' | 'event' | 'history' | 'snooze' | null>(null), editing = $state<Habit | null>(null);
  let snoozeGuard = $state.raw<SnoozeGuard>();
  let discard = $state(false), reconcile = $state(false), composing = $state(false);
  let expanded = $state(false), largeEvent = $state(false);
  let alive = true, workflow = 0;
  let initialLoadPending = true;
  let returnFocus = $state<HTMLElement | null>(null);
  let snoozeReturn = $state.raw<{ target: HTMLElement; stamp: number }>();
  let guardFocus: HTMLElement | null = null;
  let guardSelection: [number, number | null] | null = null;
  const blocked = $derived(disabled || snapshot.busy || !!snapshot.pending || snapshot.reconciling);
  const rows = $derived(snapshot.pageFilter === snapshot.filter ? snapshot.habits : []);
  $effect(() => { onGuard((!!form && form !== 'history') || (snapshot.busy && !showingInsights) || !!snapshot.pending || snapshot.reconciling || composing); });
  $effect(() => {
    const id = focusInsight;
    if (id && showingInsights && !detailTarget && !insightsSnapshot.loading) {
      focusInsight = undefined;
      // Don't steal focus if the user interacted before the refreshed page arrived.
      if (document.activeElement === document.getElementById('extension-heading')) document.getElementById(`analytics-${id}`)?.focus();
    }
  });
  $effect(() => {
    const enabled = !disabled;
    untrack(() => {
      model.setEnabled(enabled);
      // One intent per mounted graph/lease, retained through the navigation lock.
      // Consume before loading: failure, Stop and later unlocks never auto-retry.
      if (alive && enabled && initialLoadPending) {
        initialLoadPending = false;
        void model.load();
      }
    });
  });
  $effect(() => {
    const time = timeRevision, due = dueIntent, inInsights = showingInsights;
    const idle = !disabled && !snapshot.busy && !snapshot.pending && !form;
    const keepPage = snapshot.stopped || !snapshot.loaded || !!snapshot.error;
    if (!idle) return;
    untrack(() => {
      const changeFilter = due !== lastDueIntent && (inInsights || model.filter !== 'due');
      const refresh = time !== lastTimeRevision && !keepPage;
      lastDueIntent = due; lastTimeRevision = time;
      if (changeFilter) void switchView('due');
      else if (refresh && inInsights) refreshListOnReturn = true;
      else if (refresh) void model.refresh();
    });
  });
  $effect(() => {
    const restore = snoozeReturn;
    if (!restore || blocked || form) return;
    void tick().then(() => {
      if (!alive || restore !== snoozeReturn || restore.stamp !== workflow || blocked) return;
      snoozeReturn = undefined;
      if (restore.target.isConnected && !restore.target.matches(':disabled')) restore.target.focus({ preventScroll:true });
      else document.getElementById('extension-heading')?.focus();
    });
  });
  onDestroy(() => { alive = false; initialLoadPending = false; workflow++; model.dispose(); insights.dispose(); individual.cancel(); onGuard(false); });
  function refreshAnalytics() {
    if (!alive || !showingInsights) return;
    if (detailTarget) individual.load(detailTarget, insights.snapshot.period);
    else insights.refresh();
  }
  function openAnalytics(row: InsightRow) {
    if (disabled || form || snapshot.pending || snapshot.reconciling) return;
    focusInsight = undefined; promptEvent = null;
    insights.suspendForDetail();
    detailTarget = { id: row.habit_id, kind: row.analytics.kind, name: row.name };
    refreshAnalytics();
  }
  async function backToInsights() {
    if (disabled || form || !detailTarget) return;
    focusInsight = detailTarget.id;
    individual.cancel(); detail = { state: 'loading' }; detailTarget = null;
    document.getElementById('extension-heading')?.focus({ preventScroll: true });
    insights.setActive(true);
  }
  function selectDetailPeriod(period: AnalyticsPeriod) {
    const before = insights.snapshot.period;
    insights.select(period);
    if (insights.snapshot.period !== before) refreshAnalytics();
  }
  function dismissPrompt() {
    if (document.activeElement?.closest('.timeliness-control.prompt')) document.getElementById('extension-heading')?.focus({ preventScroll: true });
    promptEvent = null;
  }
  async function switchView(view: HabitFilter | 'insights', trigger?: HTMLButtonElement) {
    if (disabled || snapshot.pending || snapshot.reconciling || composing) return;
    if (view === 'insights' && showingInsights) { if (detailTarget) await backToInsights(); return; }
    if (!showingInsights && view === model.filter) return;
    if (form && form !== 'history') { await cancel(); return; }
    if (form === 'history') {
      if (snapshot.busy) return;
      await closeForm(trigger);
      if (!alive || disabled || form) return;
    }
    promptEvent = null;
    if (view === 'insights') {
      if (snapshot.scanning) { refreshListOnReturn = true; model.stop(); }
      showingInsights = true;
      insights.setActive(true);
    } else {
      showingInsights = false;
      insights.forgetView();
      individual.cancel(); detail = { state: 'loading' }; detailTarget = null; focusInsight = undefined;
      const reload = refreshListOnReturn || !snapshot.loaded;
      refreshListOnReturn = false;
      if (view !== model.filter) await model.setFilter(view);
      else if (reload) await model.load();
    }
  }
  function date(time: number, habit: Habit) {
    try { return zonedLabel(time, habit.definition.schedule?.timezone ?? 'UTC', $preferences.calendar, $preferences.language); } catch { return String(time) + ' UTC'; }
  }
  async function openForm(kind: 'habit' | 'event' | 'snooze', habit: Habit | null = null, trigger?: HTMLElement, full = false) {
    if (blocked) return;
    if (form && form !== 'history') { await cancel(); return; }
    promptEvent = null;
    const stamp = ++workflow;
    returnFocus = trigger ?? (document.activeElement instanceof HTMLElement ? document.activeElement : null);
    editing = habit; form = kind; discard = false; expanded = full; largeEvent = false;
    await tick();
    if (alive && stamp === workflow && form === kind) document.querySelector<HTMLInputElement>('.habit-surface .surface-body input')?.focus();
  }
  async function closeForm(focus?: HTMLElement) {
    const stamp = ++workflow, target = focus ?? returnFocus, wasSnooze = form === 'snooze';
    guard?.close(); form = null; snoozeGuard = undefined; discard = false; reconcile = false; composing = false;
    inspected = undefined; model.selected = null; model.events = []; revision++;
    if (wasSnooze && target) { snoozeReturn = { target, stamp }; return; }
    await tick(); if (!alive || stamp !== workflow) return;
    if (target?.isConnected && !target.matches(':disabled')) target.focus(); else document.getElementById('extension-heading')?.focus();
  }
  function rememberGuardFocus() {
    guardFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    const input = guardFocus instanceof HTMLInputElement ? guardFocus : null;
    guardSelection = input && typeof input.selectionStart === 'number' ? [input.selectionStart, input.selectionEnd] : null;
  }
  async function cancel() {
    if (snapshot.busy || snapshot.pending || composing) return;
    if (form === 'history' || form === 'snooze') { await closeForm(); return; }
    if (discard) return;
    rememberGuardFocus(); discard = true; await tick(); if (alive && discard) guard.showModal();
  }
  async function keepEditing() {
    const stamp = workflow, target = guardFocus, selection = guardSelection;
    guard.close(); discard = false; reconcile = false; await tick();
    if (!alive || stamp !== workflow || !form) return;
    if (target?.isConnected && !target.matches(':disabled')) {
      target.focus({ preventScroll: true });
      if (selection && target instanceof HTMLInputElement) target.setSelectionRange(selection[0], selection[1]);
    } else document.querySelector<HTMLInputElement>('.habit-surface .surface-body input')?.focus();
  }
  async function save(request?: HabitsRequest) {
    if (disabled || composing) return;
    const stamp = workflow, owner = form, habit = editing;
    let completion: HabitEvent | undefined;
    const ok = await model.mutate(request, !showingInsights, event => { completion = event; });
    if (alive && ok && showingInsights) { refreshListOnReturn = true; refreshAnalytics(); }
    if (!alive || stamp !== workflow || !ok) return;
    if (owner && owner !== 'history') await closeForm();
    if (alive && completion && habit?.id === completion.habit_id && workflow === stamp + (owner && owner !== 'history' ? 1 : 0)) promptEvent = { event: completion, habit };
    if (alive && request?.op === 'correct' && request.voided && promptEvent?.event.id === request.event_id) promptEvent = null;
  }
  async function abandon() {
    // This is an explicit acknowledgement that the original operation may have
    // committed; reload never replays it and fresh edits use fresh revisions.
    if (snapshot.busy || disabled) return;
    rememberGuardFocus(); reconcile = true; discard = true; await tick(); if (alive) guard.showModal();
  }
  async function confirmDeparture() {
    if (snapshot.busy || composing || (snapshot.pending && !reconcile)) return;
    const stamp = workflow;
    if (reconcile) {
      // The explicit reconciliation operation alone may abandon retained payloads.
      await model.reconcile();
      if (!alive || stamp !== workflow || model.error) return;
      refreshAnalytics();
    }
    await closeForm();
  }
  async function openDetails(habit: Habit, trigger?: HTMLElement) {
    if (blocked) return;
    if (form && form !== 'history') { await cancel(); return; }
    promptEvent = null;
    const stamp = ++workflow;
    returnFocus = trigger ?? (document.activeElement instanceof HTMLElement ? document.activeElement : null);
    inspected = undefined; form = 'history'; editing = habit; expanded = true;
    model.selected = null; model.events = []; model.moreEvents = false; revision++;
    await model.details(habit); await tick();
    if (alive && stamp === workflow && form === 'history' && snapshot.selected?.id === habit.id) document.getElementById('habit-detail-heading')?.focus();
  }
  async function rowAction(action: 'edit' | 'history' | 'archive' | 'event' | 'snooze' | 'cancel-snooze', habit: Habit, trigger: HTMLButtonElement) {
    if (blocked) return;
    if (form && form !== 'history') { await cancel(); return; }
    if (action === 'edit') await openForm('habit', habit, trigger);
    else if (action === 'event') await openForm('event', habit, trigger, true);
    else if (action === 'history') await openDetails(habit, trigger);
    else if (action === 'snooze' || action === 'cancel-snooze') {
      if (snapshot.stale) return;
      const status = snapshot.statuses.get(habit.id);
      if (!status?.positive?.due || !status.reminder || habit.definition.archived) return;
      const guard = { habit_id:habit.id, expected_revision:habit.revision, generation:status.reminder.generation, occurrence:status.positive.occurrence };
      if (action === 'snooze') { snoozeGuard = guard; await openForm('snooze', habit, trigger, true); }
      else {
        await save({ op:'snooze', id:crypto.randomUUID(), guard, choice:null, preview:null });
        if (alive && trigger.isConnected && !trigger.disabled) trigger.focus({ preventScroll:true });
      }
    }
    else {
      // A contextual archive does not open an unnecessary panel. Existing list
      // feedback owns any retained uncertain request and the same departure guard.
      // If history is already open, keep that one surface consistent with its row.
      if (form === 'history') {
        workflow++; editing = habit; returnFocus = trigger;
        if (model.selected?.id !== habit.id) { model.events = []; model.moreEvents = false; }
        model.selected = habit; revision++;
      }
      await save({ op: 'update', id: habit.id, expected_revision: habit.revision, definition: { ...habit.definition, archived: !habit.definition.archived } });
      if (alive && form === 'history' && editing?.id === habit.id && !model.pending) await model.details(model.selected ?? habit);
    }
  }
</script>

{#snippet feedback()}
  {#if snapshot.pending && !snapshot.busy}
    <div class="uncertain" role="alert">
      <strong>{$tr('Mutation not acknowledged. It may already be saved, or its revision may conflict.')}</strong>
      <p>{$tr('Retry keeps the original ID and payload. Revision conflicts are never overwritten. Reload to review saved state before editing again.')}</p>
      <div class="actions"><button disabled={snapshot.busy || disabled} onclick={() => save()}>{$tr('Retry same mutation')}</button><button disabled={snapshot.busy || disabled} onclick={abandon}>{$tr('Stop retrying and reload (discard form)')}</button></div>
    </div>
  {/if}
  {#if snapshot.error}<ErrorNotice message={snapshot.error} />{#if !snapshot.pending}<button disabled={snapshot.busy || disabled} onclick={() => snapshot.reconciling ? model.load() : form === 'history' && editing ? model.details(editing) : snapshot.selected ? model.details(snapshot.selected) : model.load()}>{$tr('Retry')}</button>{/if}{/if}
{/snippet}

{#snippet history()}
  {#if snapshot.selected}
    {@const habit = snapshot.selected}
    <div class="detail">
      <h3 id="habit-detail-heading" tabindex="-1" dir="auto">{habit.definition.name}</h3>
      <div class="actions">
        <button disabled={blocked} onclick={() => openForm('habit', habit)}>{$tr('Edit habit')}</button>
        <button disabled={blocked} onclick={() => save({ op: 'update', id: habit.id, expected_revision: habit.revision, definition: { ...habit.definition, archived: !habit.definition.archived } })}>{$tr(habit.definition.archived ? 'Unarchive' : 'Archive')}</button>
        <button disabled={blocked || habit.definition.archived} onclick={() => openForm('event', habit)}>{$tr(habit.definition.kind === 'positive' ? 'Complete' : 'Record lapse')}</button>
      </div>
      {#if habit.definition.archived}<p>{$tr('Archived habits retain history and cannot accept new events.')}</p>{/if}
      {#if habit.definition.schedule}<p><bdi>{date(habit.definition.schedule.anchor, habit)}</bdi> · {$tr('Every')} <bdi>{habit.definition.schedule.every}</bdi> {$tr(habit.definition.schedule.unit)} · {$tr(habit.definition.schedule.mode === 'after_completion' ? 'After Completion' : 'Fixed')}</p>{:else}<p>{$tr('No schedule or reminders. Missing reports mean unknown, not success.')}</p>{/if}
      <h3>{$tr('History')}</h3>
      <p class="hint">{$tr('To correct time or kind, void the original, then record a replacement. Original payloads are retained.')}</p>
      <p class="hint">{$tr('Timezone')}: <bdi>{habit.definition.schedule?.timezone ?? 'UTC'}</bdi></p>
      {#if !snapshot.events.length && !snapshot.busy}<p>{$tr('No events yet.')}</p>{/if}
      <ul>{#each snapshot.events as event (event.id)}<li class:voided={event.voided}>
        <div><strong>{$tr(event.kind)}</strong>{#if event.voided} · {$tr('Voided')}{/if}<br /><bdi>{date(event.occurred_at, habit)}</bdi>
          {#if event.period_start !== null && event.period_end !== null}<p>{$tr('Period start (inclusive)')}: <bdi>{date(event.period_start, habit)}</bdi><br />{$tr('Period end (exclusive)')}: <bdi>{date(event.period_end, habit)}</bdi></p>{/if}
          {#if event.kind === 'completion'}
            <div class="history-timeliness"><button type="button" disabled={blocked} aria-expanded={inspected === event.id} onclick={() => { inspected = inspected === event.id ? undefined : event.id; if (promptEvent?.event.id === event.id) promptEvent = null; }} >{$tr('Timeliness')}</button></div>
            {#if inspected === event.id}{#key event.revision}<TimelinessControl {client} {event} disabled={blocked} onSaved={refreshAnalytics} onClose={() => inspected = undefined} />{/key}{/if}
          {/if}
        </div><button disabled={blocked} onclick={() => save({ op: 'correct', event_id: event.id, expected_revision: event.revision, voided: !event.voided })}>{$tr(event.voided ? 'Restore' : 'Void')}</button>
      </li>{/each}</ul>
      <div class="actions"><button disabled={blocked} onclick={() => model.details(habit)}>{$tr('Latest events')}</button>{#if snapshot.moreEvents}<button disabled={blocked} onclick={() => model.details(habit, true)}>{$tr('Older events')}</button>{/if}</div>
    </div>
  {/if}
{/snippet}

<section class="habits workspace-page" class:with-panel={!!form && (form !== 'event' || expanded || largeEvent || !!snapshot.pending)} aria-busy={snapshot.busy}>
  <header><div><h2 class="workspace-heading" id="extension-heading" tabindex="-1">{$tr('Habits')}</h2><p>{$tr('A small practice, one occurrence at a time.')}</p></div><button class="primary ui-primary" disabled={blocked} onclick={() => openForm('habit')}>{$tr('New habit')}</button></header>
  {#if !form && (!showingInsights || snapshot.pending || snapshot.reconciling)}{@render feedback()}{/if}
  {#if snapshot.busy && !showingInsights}<p role="status">{$tr(snapshot.scanning ? 'Searching for matching habits…' : snapshot.stopped ? 'Stopping search…' : 'Loading…')}</p>{/if}
  {#if snapshot.scanning && !showingInsights}<button onclick={() => model.stop()}>{$tr('Stop search')}</button>{/if}
  {#if snapshot.stopped && !snapshot.busy && !showingInsights}<p role="status">{$tr('Search stopped. Continue to resume from the last checked candidate.')}</p>{/if}
  <nav aria-label={$tr('Habit views')} class="filters">{#each filters as tab}<button class="ui-quiet" disabled={disabled || !!snapshot.pending || snapshot.reconciling} aria-pressed={showingInsights ? tab === 'insights' : snapshot.filter === tab} onclick={e => switchView(tab, e.currentTarget)}>{$tr(tab === 'insights' ? 'Insights' : tab === 'due' ? 'Due and negative' : tab === 'all' ? 'All active' : 'Archived')}</button>{/each}</nav>
  {#if promptEvent && !form}{#key promptEvent.event.id}
    <TimelinessControl {client} event={promptEvent.event} prompt={{ habitName: promptEvent.habit.definition.name, completionTime: date(promptEvent.event.occurred_at, promptEvent.habit) }} disabled={blocked} onClose={dismissPrompt} onSaved={refreshAnalytics} />
  {/key}{/if}
  {#if showingInsights}
    {@const unavailable = disabled || !!form || !!snapshot.pending || snapshot.reconciling}
    {#if detailTarget}
      <HabitAnalyticsDetail target={detailTarget} {detail} period={insightsSnapshot.period} disabled={unavailable} onSelect={selectDetailPeriod} onBack={backToInsights} onRefresh={refreshAnalytics} />
    {:else}
      <HabitsInsights controller={insights} snapshot={insightsSnapshot} disabled={unavailable} onDetail={openAnalytics} />
    {/if}
  {:else}
    {#if snapshot.stale}<p role="status">{$tr('Previous results are stale. Refresh to confirm this filter.')}</p>{/if}
    {#if snapshot.loaded && !snapshot.stale && snapshot.more && !snapshot.busy && !snapshot.stopped}<p role="status">{$tr('Search incomplete. More candidates remain; Continue to check for matches.')}</p>{/if}
    {#if snapshot.loaded && !rows.length && !snapshot.busy && !snapshot.stale && !snapshot.more && !snapshot.error}<div class="empty"><h3>{$tr('No matching habits in this batch. Scan complete.')}</h3><p>{$tr('Create a habit, choose another filter, or browse the next page.')}</p><button disabled={blocked} onclick={() => openForm('habit')}>{$tr('New habit')}</button></div>{/if}
    <ul>{#each rows as habit (habit.id)}
      {@const reminder = snapshot.statuses.get(habit.id)?.reminder}
      <li class:workflow-owner={editing?.id === habit.id && !!form}>
      <div class="row-content"><button id={`habit-${habit.id}`} class="name" disabled={blocked} onclick={() => openDetails(habit)}><bdi dir="auto">{habit.definition.name}</bdi></button>
        <p class="hint">{#if habit.definition.kind === 'negative'}{$tr('Negative')} · {$tr('Unreported periods are unknown')}{:else if snapshot.statuses.get(habit.id)?.positive}{@const due = snapshot.statuses.get(habit.id)!.positive!}<span class:due={due.due}>{$tr(due.due ? 'Due' : 'Next occurrence')}</span>: <bdi>{date(due.due ? due.occurrence : due.next_occurrence, habit)}</bdi>{:else}{$tr('Positive')}{/if}</p>
        {#if reminder?.snoozed_until != null}<p class="hint snoozed">{$tr('Snoozed until')}: <bdi>{date(reminder.snoozed_until, habit)}</bdi></p>{/if}
      </div>
      <div class="row-actions">{#if !habit.definition.archived}<button disabled={blocked} aria-haspopup="dialog" aria-controls="habit-workflow" aria-expanded={form === 'event' && editing?.id === habit.id} onclick={e => openForm('event', habit, e.currentTarget)}>{$tr(habit.definition.kind === 'positive' ? 'Complete' : 'Record lapse')}</button>{/if}
      <RowMenu {habit} disabled={blocked} canSnooze={!snapshot.stale && !!reminder} snoozed={reminder?.snoozed_until != null} onAction={(action, trigger) => rowAction(action, habit, trigger)} /></div>
    </li>{/each}</ul>
    <footer><p class="hint">{$tr('Graph-wide filters. Matches / candidates per read:')} <bdi>{queryConfig.results_per_page} / {queryConfig.candidates_per_request}</bdi></p><div class="actions"><button disabled={blocked} onclick={() => model.load()}>{$tr('First page / Refresh')}</button>{#if snapshot.more}<button disabled={blocked || (snapshot.stale && !snapshot.stopped)} onclick={() => model.load(true)}>{$tr('Continue')}</button>{/if}</div></footer>
  {/if}
</section>

{#if form}
  <WorkflowSurface title={$tr(form === 'history' ? 'History' : form === 'event' ? 'Record event' : form === 'snooze' ? 'Snooze' : editing ? 'Edit habit' : 'New habit')}
    compact={form === 'event' && !expanded && !largeEvent && !snapshot.pending} guardOutside={form !== 'history'} cancelDisabled={snapshot.busy || !!snapshot.pending || composing} anchor={returnFocus} onCancel={cancel} onExpand={() => expanded = true}>
  <div oncompositionstart={() => composing = true} oncompositionend={() => composing = false}>
    {#if snapshot.busy}<p role="status">{$tr(snapshot.scanning ? 'Searching for matching habits…' : snapshot.stopped ? 'Stopping search…' : 'Saving…')}</p>{/if}
    {#if snapshot.scanning}<button onclick={() => model.stop()}>{$tr('Stop search')}</button>{/if}
    {@render feedback()}
    {#if form === 'habit'}<HabitForm habit={editing} {client} disabled={blocked || discard} onSave={save} onCancel={cancel} />{:else if form === 'event' && editing}<EventForm habit={editing} {client} disabled={blocked || discard} onSave={save} onCancel={cancel} onLarge={large => largeEvent = large} />{:else if form === 'snooze' && editing && snoozeGuard}<SnoozeForm guard={snoozeGuard} zone={editing.definition.schedule?.timezone ?? 'UTC'} {client} disabled={blocked || discard} onSave={save} onRemember={onRememberSnooze} onCancel={cancel} />{:else}{@render history()}{/if}
  </div>
  </WorkflowSurface>
{/if}
<dialog bind:this={guard} class="discard-guard" aria-label={$tr('Discard this form? Unsaved input will be lost.')} oncancel={e => { e.preventDefault(); if (!snapshot.busy) keepEditing(); }}>
  <p>{$tr('Discard this form? Unsaved input will be lost.')}</p>
  {#if reconcile}<p>{$tr('Mutation not acknowledged. It may already be saved, or its revision may conflict.')}</p>{/if}
  {#if snapshot.error && reconcile}<ErrorNotice message={snapshot.error} />{/if}
  <div class="actions"><button disabled={snapshot.busy} onclick={keepEditing}>{$tr('Keep editing')}</button><button disabled={snapshot.busy || disabled} onclick={confirmDeparture}>{$tr(reconcile ? 'Stop retrying and reload (discard form)' : 'Discard form')}</button></div>
</dialog>

<style>
  .habits { min-width: 0; }
  header { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
  header { align-items: flex-start; }
  h2 { margin: 0; }
  header p, .hint, footer { color: var(--muted); }
  header p { margin-block: 8px 24px; font-size: 13px; }
  h3 { font-size: 16px; }
  button { padding: 7px 12px; }
  .primary { color: var(--accent-ink); font-weight: 600; }
  ul { list-style: none; padding: 0; margin-block: 16px; }
  li { display: flex; align-items: center; justify-content: space-between; gap: 12px; border-block-end: 1px solid var(--line); padding-block: 16px; }
  .row-content { min-width: 0; }
  .name { border: 0; padding: 0; background: transparent; font-weight: 600; text-align: start; overflow-wrap: anywhere; }
  .hint { font-size: 12px; margin-block: 5px; }
  bdi { overflow-wrap: anywhere; }
  .actions, .filters { display: flex; flex-wrap: wrap; gap: 8px; }
  .filters { padding-block-end: 16px; border-block-end: 1px solid var(--line); }
  .filters button { font-size: 12px; padding: 6px 10px; }
  .due { color: var(--ink); font-weight: 650; }
  [aria-pressed='true'] { background: var(--selected); color: var(--accent-ink); }
  .empty { padding: 30px 16px; text-align: center; background: var(--sidebar); border-radius: var(--radius-panel); margin-block: 20px; }
  .empty p { color: var(--muted); }
  .uncertain { background: var(--warning-bg); border: 1px solid var(--warning); border-radius: var(--radius-control); padding: 12px; margin-block: 12px; }
  .voided { color: var(--muted); }
  .history-timeliness { margin-block-start: 5px; }
  .voided button, footer button { color: var(--ink); }
  dialog { width: 440px; padding: 24px; max-height: calc(100dvh - 32px); overflow-y: auto; }
  .row-actions { display: flex; flex: none; align-items: center; gap: 8px; }
  .workflow-owner { box-shadow: inset 3px 0 var(--accent); }
  :global([dir='rtl']) .workflow-owner { box-shadow: inset -3px 0 var(--accent); }
  @media(min-width: 1100px) { .with-panel { margin-inline-end: min(520px, 48vw); padding-inline: 24px; } }
  .detail { margin-block-start: 16px; }
  @media(max-width: 480px) { header { flex-wrap: wrap; } li { flex-wrap: wrap; } dialog { padding: 16px; } }
</style>
