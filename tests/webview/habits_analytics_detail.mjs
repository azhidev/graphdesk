// Exercise the production App and habit surfaces with an isolated IPC double.
// Analytics payloads are deliberately scripted: correctness of recurrence is a Rust concern.
import { mount, tick } from 'svelte';
import { mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import App from '../../src/App.svelte';
import { translate } from '../../src/lib/i18n';
import '../../src/foundation.css';

const narrow = new URLSearchParams(location.search).has('narrow');
const language = narrow ? 'fa' : 'en';
const t = label => translate(language, label);
const absolute = text => Date.parse(text) / 1000;
const day = 86400;
const today = '2026-11-23';
let now = absolute(`${today}T09:00:00Z`);
Date.now = () => now * 1000;
const civil = instant => new Date(instant * 1000).toISOString().slice(0, 10);
const midnight = date => absolute(`${date}T00:00:00Z`);
const id = n => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`;
const habit = (n, name, mode = 'fixed', extra = {}) => ({ id:id(n), revision:1, definition:{
  name, kind:mode === 'negative' ? 'negative' : 'positive',
  schedule:mode === 'negative' ? null : { mode, anchor:midnight('2024-01-01'), every:1, unit:'days', timezone:'UTC' },
  ...extra,
} });
const fixed = habit(1, 'Read a few pages · مطالعه');
const cycles = habit(2, 'Water the basil · آبیاری ریحان', 'after_completion');
const negative = habit(3, 'Less late-night scrolling', 'negative');
const archived = habit(4, 'کاهش حواس‌پرتی · Fewer distractions', 'negative', { archived:true });
const alternate = habit(5, 'Only in graph B');
const event = (input, recorded = now) => ({ ...input, recorded_at:recorded, revision:1, voided:false });
const lapseEvents = Array.from({ length:24 }, (_, i) => {
  const occurred_at = now - i * day - 3600;
  return event({ id:id(100 + i), habit_id:negative.id, kind:'lapse', occurred_at, period_start:null, period_end:null }, occurred_at);
});
const graphs = {
  A:{ habits:[fixed, cycles, negative, archived], events:lapseEvents, answers:new Map(), enabled:true },
  B:{ habits:[alternate], events:[], answers:new Map(), enabled:true },
};
const custom = { kind:'custom', start:'2025-03-21', end:'2025-03-24' };
const starts = { rolling_7:'2026-11-17', rolling_30:'2026-10-25', rolling_90:'2026-08-26', rolling_year:'2025-11-24' };
const activity = (date, fixed_completed = 0, fixed_missed = 0, completed_cycles = 0) => ({ date, fixed_completed, fixed_missed, completed_cycles });
const fixedDays = [
  activity('2025-03-21', 1), activity('2025-03-22', 0, 1), activity('2025-03-24', 1),
  ...['10-25', '10-27', '10-30', '11-03', '11-04', '11-07', '11-12', '11-16', '11-20', '11-22'].map(d => activity(`2026-${d}`, 1)),
  ...['10-26', '10-28', '11-01', '11-06', '11-09', '11-17', '11-19'].map(d => activity(`2026-${d}`, 0, 1)),
];
const cycleDays = [activity('2026-10-25', 1), activity('2026-10-28', 0, 1),
  ...['11-04', '11-11', '11-15', '11-17', '11-20'].map(d => activity(`2026-${d}`, 0, 0, 1))];
let current = 'A', session, serial = 0;
let preferences = { language, calendar:narrow ? 'jalali' : 'gregorian', theme:narrow ? 'dark' : 'light', search_mode:'original',
  habit_timezone:null, habit_notification_names:false, habit_notification_policy:'always' };
const calls = [];
const holds = new Map(), replies = new Map();
let detailIssue, loseAnswer = false;
const response = (type, data) => ({ type, data:structuredClone(data) });
const entry = graph => ({ path:`/synthetic-habit-detail-${graph}.sqlite3`, graph_id:graph });
const page = () => ({ id:`page-${current}`, title:`Page ${current}`, journal_date:today });
const registry = () => ({ remember:true, reopen:true, entries:[entry(current)], warning:false });

function analytics(graph, habit, request) {
  const { name, kind, archived = false } = habit.definition;
  const base = { habit_id:habit.id, name, archived };
  const period = request.period ?? { kind:'rolling_30' };
  const start_date = starts[period.kind] ?? period.start;
  const end_date = period.end ?? today;
  const window = { timezone:'UTC', start_date, end_date, start:midnight(start_date), end:midnight(end_date) + day, evaluated_at:request.now };
  const events = graph.events.filter(e => e.habit_id === habit.id && !e.voided).sort((a, b) => b.occurred_at - a.occurred_at);
  const inRange = date => date >= start_date && date <= end_date;
  let data;
  if (kind === 'negative') {
    const reports = events.filter(e => e.kind === 'lapse' && e.occurred_at <= request.now);
    const lapses = reports.filter(e => inRange(civil(e.occurred_at))).map(e => ({ event_id:e.id, occurred_at:e.occurred_at }));
    const dates = new Map();
    for (const lapse of lapses) {
      const date = civil(lapse.occurred_at);
      dates.set(date, (dates.get(date) ?? 0) + 1);
    }
    const last = reports[0];
    data = { ...base, window, timeline:[...dates].map(([date, count]) => ({ date, count })), lapses, lapses_in_range:lapses.length,
      last_lapse:last ? { status:'recorded', event_id:last.id, occurred_at:last.occurred_at, elapsed_seconds:request.now - last.occurred_at }
        : { status:'no_lapse_recorded' } };
  } else {
    const isCycles = habit.id === cycles.id;
    const live = !isCycles && inRange(today);
    const activity = (isCycles ? cycleDays : fixedDays).filter(bucket => inRange(bucket.date)).sort((a, b) => a.date.localeCompare(b.date));
    const completed = activity.reduce((sum, b) => sum + b.fixed_completed, 0);
    const missed = activity.reduce((sum, b) => sum + b.fixed_missed, 0);
    const savedOnTime = events[0] && graph.answers.get(events[0].id)?.answer === 'on_time' ? 1 : 0;
    const fixed = completed + missed || live ? { completed, missed, completion_rate:completed + missed ? completed / (completed + missed) : null,
      current_streak:Math.min(1, completed), longest_streak:Math.min(2, completed),
      open:live ? { start:midnight(today), end:midnight(today) + day, completed:events.length > 0 } : null } : null;
    const count = activity.reduce((sum, b) => sum + b.completed_cycles, 0) + events.filter(e => inRange(civil(e.occurred_at))).length;
    const after_completion = isCycles ? { completed_cycles:count, average_interval_seconds:count > 1 ? 3 * day : null,
      current_delay_seconds:7200, on_time_streak:habit.definition.due_clock ? savedOnTime : null,
      longest_on_time_streak:habit.definition.due_clock ? savedOnTime : null } : null;
    data = { ...base, window, fixed, after_completion, today, open_date:live ? today : null, activity, mixed_modes:!!(fixed && after_completion) };
  }
  return { kind, result:{ state:'complete', data } };
}

function status(graph, habit) {
  return { habit_id:habit.id, negative:null, positive:habit.definition.kind === 'positive' ? {
    due:!graph.events.some(e => e.habit_id === habit.id && !e.voided), occurrence:midnight(today), next_occurrence:midnight(today) + day,
  } : null };
}

function fixtureRequest(graph, r) {
  const find = id => {
    const item = graph.habits.find(h => h.id === id);
    if (!item) throw Error('Synthetic habit not found');
    return item;
  };
  const findEvent = id => {
    const item = graph.events.find(e => e.id === id);
    if (!item) throw Error('Synthetic event not found');
    return item;
  };
  const answerState = e => ({ event_id:e.id, event_revision:e.revision, eligible:e.kind === 'completion' && !e.voided && !!find(e.habit_id).definition.due_clock,
    ...(graph.answers.get(e.id) ?? { answer:'unknown', revision:0 }) });
  switch (r.op) {
    case 'insights': {
      const items = graph.habits.filter(h => !r.after || h.id > r.after).map(h => ({
        habit_id:h.id, name:h.definition.name, archived:!!h.definition.archived, analytics:analytics(graph, h, r),
      }));
      return response('insights', { items, exhausted:true, after:items.at(-1)?.habit_id ?? r.after });
    }
    case 'positive_analytics': case 'negative_analytics': {
      const issue = detailIssue;
      detailIssue = undefined;
      if (issue === 'error') throw Error('Synthetic analytics read failure');
      if (issue === 'incomplete') return response(r.op, { state:'incomplete', reason:'work_limit' });
      const { kind, result } = analytics(graph, find(r.id), r);
      if (r.op !== `${kind}_analytics`) throw Error('Wrong detail operation for habit kind');
      return response(r.op, result);
    }
    case 'active_reminders': case 'native_reminders': return response(r.op, { active_count:0, next_transition:null, after:null, exhausted:true,
      ...(r.op === 'native_reminders' ? { has_opportunities:false } : {}) });
    case 'list': return response('habits', graph.habits.filter(h => !r.after || h.id > r.after).slice(0, r.limit));
    case 'query': {
      const habits = graph.habits.filter(h => (!r.after || h.id > r.after) && !!h.definition.archived === (r.filter === 'archived')
        && (r.filter !== 'due' || h.definition.kind === 'negative' || status(graph, h).positive.due));
      return response('page', { habits, statuses:habits.map(h => status(graph, h)), examined:habits.length, exhausted:true, after:habits.at(-1)?.id ?? r.after });
    }
    case 'get': return response('habit', find(r.id));
    case 'status': return response('status', status(graph, find(r.id)));
    case 'events': return response('events', graph.events.filter(e => e.habit_id === r.habit_id
      && (!r.before || e.occurred_at < r.before.occurred_at || (e.occurred_at === r.before.occurred_at && e.id < r.before.id)))
      .sort((a, b) => b.occurred_at - a.occurred_at || b.id.localeCompare(a.id)).slice(0, r.limit));
    case 'time': {
      if (r.timezone !== 'UTC') throw Error('Unexpected synthetic timezone');
      const instant = r.input.kind === 'instant' ? r.input.instant : absolute(r.input.local + 'Z');
      return response('time', { instant, local:new Date(instant * 1000).toISOString().slice(0, 19), timezone:r.timezone, resolution:'exact' });
    }
    case 'update': {
      const h = find(r.id);
      if (h.revision !== r.expected_revision) throw Error('Synthetic habit revision conflict');
      h.definition = structuredClone(r.definition);
      if (h.definition.due_clock?.length === 5) h.definition.due_clock += ':00';
      h.revision++;
      return response('habit', h);
    }
    case 'record': {
      const e = event(r.input);
      graph.events.unshift(e);
      return response('event', e);
    }
    case 'correct': {
      const e = findEvent(r.event_id);
      if (e.revision !== r.expected_revision) throw Error('Synthetic event revision conflict');
      e.voided = r.voided;
      e.revision++;
      return response('event', e);
    }
    case 'timeliness': {
      const e = findEvent(r.event_id);
      return response('timeliness', answerState(e));
    }
    case 'set_timeliness': {
      const input = r.input;
      const e = findEvent(input.event_id);
      const state = answerState(e);
      if (!state.eligible || input.expected_event_revision !== e.revision || input.expected_revision !== state.revision) {
        throw Error('Synthetic timeliness revision conflict');
      }
      const answer = { answer:input.answer, revision:state.revision + 1 };
      if (loseAnswer) { loseAnswer = false; throw Error('Synthetic answer acknowledgement failure'); }
      graph.answers.set(e.id, answer);
      return response('set_timeliness', { event_id:e.id, ...answer });
    }
    default: throw Error(`Unexpected synthetic Habits operation: ${r.op}`);
  }
}

mockWindows('main');
window.isTauri = true;
mockIPC((cmd, args) => {
  const graph = graphs[current];
  if (['extension_state', 'extension_configure', 'habits_request'].includes(cmd) && args.session !== session) throw Error('Stale synthetic session');
  switch (cmd) {
    case 'preferences_load': return { preferences, warning:false };
    case 'preferences_save': preferences = structuredClone(args.preferences); return null;
    case 'graph_first_run': return { fresh:true, demo:entry(current), registry:registry(), warning:false };
    case 'graph_pick': return entry('B').path;
    case 'graph_prepare': {
      const target = Object.keys(graphs).find(key => args.path === entry(key).path);
      if (!target) throw Error('Unexpected synthetic graph');
      return { ...entry(target), ticket:target };
    }
    case 'graph_activate': current = args.ticket; session = `session-${++serial}`; return { ...entry(current), token:session, pages:[page()] };
    case 'graph_registry_record': return registry();
    case 'editor_journal': case 'editor_find_journal': return page();
    case 'editor_page': return { blocks:[], can_undo:false, can_redo:false };
    case 'editor_links': return { references:[], backlinks:[] };
    case 'recovery_list': case 'recovery_notes': return [];
    case 'recovery_inventory': return 0;
    case 'extension_state': return { graph_id:current, extensions:[{ id:'graphdesk.habits', enabled:graph.enabled }] };
    case 'extension_configure': graph.enabled = args.enabled; return null;
    case 'habits_timezone': return { system:'UTC', resolved:'UTC' };
    case 'habits_request': {
      if (!graph.enabled || args.extensionId !== 'graphdesk.habits' || args.apiVersion !== 1) throw Error('Synthetic Habits lease denied');
      const r = args.request;
      calls.push({ graph:current, session, ...structuredClone(r) });
      const reply = () => fixtureRequest(graph, r);
      if (!holds.get(r.op)?.(r)) return reply();
      holds.delete(r.op);
      // Evaluate held reads now so a later graph switch cannot affect their snapshot.
      const deferredWrite = r.op === 'record' || r.op === 'set_timeliness';
      const snapshot = deferredWrite ? null : reply();
      return new Promise((resolve, reject) => {
        replies.set(r.op, () => {
          replies.delete(r.op);
          try { resolve(deferredWrite ? reply() : snapshot); } catch (error) { reject(error); }
        });
      });
    }
    default: throw Error(`Unexpected synthetic IPC: ${cmd}`);
  }
}, { shouldMockEvents:true });

const checks = [];
const stage = label => { window.__stage = label; };
const frame = () => new Promise(resolve => requestAnimationFrame(resolve));
const settle = async () => { await tick(); await frame(); await frame(); };
const q = (selector, root = document) => root?.querySelector(selector);
const all = (selector, root = document) => [...(root?.querySelectorAll(selector) ?? [])];
const text = el => el?.textContent.trim() ?? '';
const button = (label, root = document) => all('button', root).find(el => text(el) === t(label));
const enabled = el => el && !el.disabled && el.getAttribute('aria-disabled') !== 'true';
const filters = () => q('.habits .filters');
const overview = () => q('#habit-insights');
const detail = () => q('.habit-analytics-detail');
const heading = () => q('#individual-analytics-heading');
const nav = () => q('.extension-nav button');
const activityGrid = () => all('.activity-grid button', detail());
const eventRows = () => all('.habit-surface[open] .detail li');
const currentEvent = () => eventRows()[0];
const surface = () => q('.habit-surface[open]');
const prompt = () => q('.timeliness-control.prompt');
const control = () => q('.timeliness-control', currentEvent());
const row = habit => all('.insight-row', overview()).find(el => text(el).includes(habit.definition.name));
const detailLink = h => q('.detail-link', row(h));
const listName = h => q(`#habit-${h.id}`);
const listRow = h => listName(h)?.closest('li');
const reads = op => calls.filter(r => r.op === op);
const detailReads = () => calls.filter(r => ['positive_analytics', 'negative_analytics'].includes(r.op));
const lastDetail = () => detailReads().at(-1);
const writes = () => reads('set_timeliness');
const holdNext = (op, match = () => true) => holds.set(op, match);
const release = op => replies.get(op)();

function assert(value, message) { if (!value) throw Error(message); }
async function until(predicate, label = window.__stage) {
  for (let i = 0; i < 240; i++) {
    if (predicate()) { await settle(); return; }
    await frame();
  }
  throw Error(`Timed out: ${label}`);
}
async function activate(el, label) {
  assert(enabled(el), `Missing or disabled control: ${label}`);
  el.click();
  await settle();
}
const click = (label, root) => activate(button(label, root), label);
const waitButton = (label, root) => until(() => enabled(button(label, root())), label);
const change = (el, value) => { assert(el, `Missing field for ${value}`); el.value = value; el.dispatchEvent(new Event('input', { bubbles:true })); };
const pressed = el => el?.getAttribute('aria-pressed') === 'true';
const metric = (label, root = detail()) => text(all('dt', root).find(el => text(el) === t(label))?.nextElementSibling);
const has = (label, root = detail()) => text(root).includes(t(label));
const readPeriod = () => lastDetail()?.period;

async function capture(name, target = null, block = 'start') {
  stage(name);
  if (target) target.scrollIntoView({ block });
  else q('.content').scrollTop = 0;
  await settle();
  const elements = all('.habit-analytics-detail, .habit-activity, .activity-grid, .lapse-timeline, .timeliness-control, .habit-surface[open], .insight-custom');
  assert(elements.length && elements.every(el => el.scrollWidth <= el.clientWidth + 1), 'Detail or timeliness content overflows horizontally');
  window.__capture = name;
  await until(() => window.__capture === null, 'screenshot acknowledgement');
}
async function openHabits() {
  await until(() => enabled(nav()));
  if (narrow) {
    q('.sidebar-toggle').click();
    await until(() => q('.workspace.sidebar-overlay'));
  }
  await activate(nav(), 'Habits');
  await until(() => enabled(button('Insights', filters())));
}
async function enterInsights() {
  await click('Insights', filters());
  await until(() => all('.insight-row', overview()).length > 0, 'Insights rows');
}
async function enterDetail(h, settled = true) {
  await activate(detailLink(h), `Analytics for ${h.definition.name}`);
  await until(() => text(heading()) === h.definition.name, 'detail identity');
  if (settled) await until(() => q('.detail-results[aria-busy="false"]', detail()), 'detail result');
}
async function back(h) {
  await click('Back to Insights', detail());
  await until(() => !detail() && detailLink(h) && document.activeElement === detailLink(h), 'Back restores focus to the Insights row opener');
}
async function resetOverviewPeriod() {
  await click('30D', overview());
  await until(() => detailLink(fixed) && reads('insights').at(-1).period.kind === 'rolling_30');
}
async function customDates(start, end) {
  await click('Custom', detail());
  const form = q('.insight-custom', detail());
  const inputs = all('fieldset input', form);
  assert(form && inputs.length === 6 && document.activeElement === inputs[0], 'Custom opens six civil fields and focuses the first one');
  [...start, ...end].forEach((value, i) => change(inputs[i], value));
  await settle();
  await click('Apply period', form);
  await until(() => q('.detail-results[aria-busy="false"]', detail()));
  assert(JSON.stringify(readPeriod()) === JSON.stringify(custom), 'Custom detail request did not use inclusive Gregorian date keys');
}

async function verifyAnalytics() {
  stage('fixed activity and detail opt-in');
  await openHabits();
  assert(detailReads().length === 0 && reads('insights').length === 0, 'Ordinary Habits requests analytics offscreen');
  await enterInsights();
  assert(detailReads().length === 0, 'Overview requests per-habit detail before activation');
  holdNext('positive_analytics');
  await enterDetail(fixed, false);
  await until(() => replies.has('positive_analytics'));
  assert(document.activeElement === heading() && q('.detail-results[aria-busy="true"] [role="status"]') && !activityGrid().length,
    'Detail must have its own focus and distinguish loading from activity');
  release('positive_analytics');
  await until(() => activityGrid().length === 30);
  assert(lastDetail().id === fixed.id && lastDetail().op === 'positive_analytics' && readPeriod().kind === 'rolling_30', 'Wrong initial detail request');
  assert(metric('Completed occurrences') === '10' && metric('Missed occurrences') === '7' && /^58\.8\s*%$/.test(metric('Completion rate')),
    'Fixed detail does not expose its separate finalized metrics');
  const status = day => activityGrid().find(el => el.getAttribute('aria-label').startsWith(day))?.getAttribute('aria-label');
  assert(status('2026-10-26').includes('Missed occurrences: 1') && status(today).includes('Current occurrence (open)')
    && status('2026-10-29').includes('No eligible occurrence'), 'Missed, open and absent activity are conflated');
  await activate(activityGrid()[1], 'activity day');
  assert(pressed(activityGrid()[1]) && has('Missed occurrences', q('.day-detail')), 'Selection must expose the day status independently of its glyph');
  await capture('01-fixed-activity');
  checks.push('Detail is opt-in, focuses its heading, and presents finalized, open, and absent activity distinctly');

  stage('detail period races, calendar pagination and Back');
  holdNext('positive_analytics');
  await click('90D', detail());
  await until(() => replies.has('positive_analytics'));
  await click('7D', detail());
  release('positive_analytics');
  await until(() => activityGrid().length === 7);
  assert(readPeriod().kind === 'rolling_7' && !status('2026-08-26'), 'Old detail period appeared after the newer selection');
  await click('90D', detail());
  await until(() => activityGrid().length === 35 && status('2026-08-26'));
  const readCount = detailReads().length;
  await click('Next dates', detail());
  assert(activityGrid().length === 35 && status('2026-09-30') && document.activeElement === activityGrid()[0], 'Calendar did not page to the next bounded civil range and focus its first day');
  await click('Previous dates', detail());
  assert(status('2026-08-26') && detailReads().length === readCount, 'Calendar page change should not dispatch a new read');
  await customDates(['2025', '03', '21'], ['2025', '03', '24']);
  assert(activityGrid().length === 4 && status(custom.start) && status(custom.end), 'Custom calendar dropped an inclusive boundary');
  await back(fixed);
  assert(pressed(button('Custom', overview())), 'Back must preserve the selected analytics period');
  await resetOverviewPeriod();
  checks.push('Latest detail period wins; bounded calendar paging is local; Gregorian Custom preserves civil keys and Back focus');

  stage('mixed Fixed and After Completion detail');
  await enterDetail(cycles);
  assert(metric('Completed cycles') === '5' && metric('On-time streak') === 'Not applicable' && metric('Completed occurrences') === '1'
    && has('Schedule changed during this period. Results are shown separately by mode.'), 'Mixed modes were merged or absent on-time eligibility became zero');
  assert(status('2026-11-04').includes('Completed cycles: 1') && !status('2026-11-04').includes('Completed occurrences'), 'Cycle day rendered as a Fixed completion');
  await capture('02-mixed-modes-activity', q('.habit-activity', detail()), 'end');
  await back(cycles);
  checks.push('Mixed historical modes show separate metrics and activity; missing clock is Not applicable');

  stage('negative lapse timeline');
  await enterDetail(negative);
  const timeline = () => q('.lapse-timeline', detail());
  const firstLapse = text(timeline()?.firstElementChild);
  assert(lastDetail().op === 'negative_analytics' && lastDetail().id === negative.id && timeline()?.children.length === 20
    && has('Unreported periods are unknown') && !activityGrid().length && !q('dl', detail()), 'Negative detail should expose recorded reports only, not positive statistics');
  await capture('03-recorded-lapses');
  const negativeRead = lastDetail();
  await click('Next page', detail());
  assert(timeline().start === 21 && timeline().children.length === 4 && document.activeElement === timeline() && lastDetail() === negativeRead,
    'Lapse timeline must replace its page and focus it without new IPC');
  await click('Previous page', detail());
  assert(timeline().start === 1 && text(timeline().firstElementChild) === firstLapse, 'Lapse timeline previous page did not restore the latest reports');
  await customDates(['2025', '03', '21'], ['2025', '03', '24']);
  assert(!timeline() && has('No recorded lapses in this period.') && !has('No lapse recorded'), 'An empty period must not erase the current lapse lookback');
  await back(negative);
  await resetOverviewPeriod();
  await enterDetail(archived);
  assert(has('No lapse recorded') && has('Archived') && !timeline() && !has('100%'), 'No lapse recorded must not imply successful abstinence');
  await capture('04-no-lapse-recorded');
  await back(archived);
  checks.push('Negative detail pages recorded lapses, keeps lookback independent of Custom, and does not infer abstinence');

  stage('incomplete and failed detail request');
  detailIssue = 'incomplete';
  await enterDetail(fixed);
  assert(has('Incomplete analytics') && !q('dl', detail()) && !activityGrid().length && enabled(button('Retry', detail())), 'Incomplete result must never render partial metrics or calendar cells');
  await capture('05-incomplete-detail');
  detailIssue = 'error';
  await click('Retry', detail());
  await until(() => q('[role="alert"]', detail()));
  assert(has('Could not load habit analytics.') && !q('dl', detail()) && !activityGrid().length, 'Failed detail must not display stale or partial data');
  await capture('06-detail-read-error');
  await click('Retry', detail());
  await until(() => activityGrid().length === 30);
  assert(lastDetail().id === fixed.id && readPeriod().kind === 'rolling_30', 'Retry changed target or period');
  await click('All active', filters());
  await until(() => !detail() && enabled(listName(cycles)));
  checks.push('Incomplete and failed detail have no partial stats; Retry recovers the same target and period');
}

async function recordCompletion(h, held = false) {
  await click('Complete', listRow(h));
  await waitButton('Save event', surface);
  if (held) holdNext('record');
  await click('Save event', surface());
  if (held) {
    await until(() => replies.has('record'));
    assert(!prompt() && !graphs.A.events.some(e => e.id === reads('record').at(-1).input.id), 'A pending completion appeared acknowledged');
    const count = reads('record').length;
    q('form', surface()).requestSubmit();
    await settle();
    assert(reads('record').length === count && !prompt(), 'A pending completion was submitted twice or prompted before acknowledgement');
    now += 15; // Keep the occurrence time distinct from the storage receipt time.
    release('record');
  }
  await until(() => !surface());
  return reads('record').at(-1).input.id;
}

async function verifyTimeliness() {
  stage('optional explicit clock and ineligible completion');
  const noClockEvent = await recordCompletion(fixed);
  await until(() => reads('timeliness').some(r => r.event_id === noClockEvent));
  assert(!prompt() && !writes().length, 'Ineligible completion must not show a question or infer an answer');

  await activate(listName(cycles), 'After Completion habit history');
  await waitButton('Edit habit', surface);
  await click('Edit habit', surface());
  await waitButton('Save habit', surface);
  const field = q('.due-clock input', surface());
  assert(field?.value === '' && has('A due clock enables optional on-time reporting. It does not change your schedule or reminders.', surface()),
    'The explicit clock must start empty and be explained as informational');
  const schedule = structuredClone(cycles.definition.schedule);
  change(field, '25:91');
  await click('Save habit', surface());
  assert(q('[role="alert"]', surface()) && !reads('update').length, 'Invalid clock was submitted');
  change(field, '08:30');
  await click('Save habit', surface());
  await until(() => !surface());
  assert(cycles.definition.due_clock === '08:30:00' && Object.entries(schedule).every(([key, saved]) => cycles.definition.schedule[key] === saved),
    'Due clock did not round-trip independently of the saved schedule');
  checks.push('No clock means no timeliness prompt; input validation and saved due clock do not change recurrence');

  stage('acknowledged completion and optional timeliness');
  holdNext('timeliness', r => r.event_id !== noClockEvent);
  const skippedEvent = await recordCompletion(cycles, true);
  await until(() => replies.has('timeliness'));
  assert(reads('timeliness').at(-1).event_id === skippedEvent && !prompt(), 'Clock alone cannot establish event eligibility while its status read is held');
  release('timeliness');
  await waitButton('Skip', prompt);
  assert(has('Was this completed on time?', prompt()) && !writes().length, 'Eligibility read must not infer or write a timeliness answer');
  const completion = graphs.A.events.find(e => e.id === skippedEvent);
  const context = q('.completion-context', prompt());
  const completionTime = q('time', context);
  const occurred = new Date(completion.occurred_at * 1000).toISOString();
  assert(completion.occurred_at !== completion.recorded_at && q('bdi', context)?.textContent === cycles.definition.name
    && Date.parse(completionTime?.dateTime) === completion.occurred_at * 1000
    && completionTime.textContent.includes(occurred.slice(0, 10)) && completionTime.textContent.includes(occurred.slice(11, 19)),
    'Prompt must identify the associated habit and display the acknowledged occurrence time, not the receipt time');
  await capture('07-completion-timeliness-prompt', prompt(), 'nearest');
  await click('Skip', prompt());
  assert(!prompt() && !graphs.A.answers.has(skippedEvent) && !writes().length, 'Skip must preserve an unanswered event without a write');
  now += 60;
  const latest = await recordCompletion(cycles);
  await waitButton('On time', prompt);
  holdNext('set_timeliness');
  const onTime = button('On time', prompt());
  await activate(onTime, 'On time');
  await until(() => replies.has('set_timeliness'));
  assert(has('Saving…', prompt()) && !has('Timeliness answer saved.', prompt()) && !graphs.A.answers.has(latest), 'Pending answer must not be shown as acknowledged');
  onTime.click();
  await settle();
  assert(writes().length === 1, 'Pending answer was sent twice');
  const first = writes()[0].input;
  assert(first.event_id === latest && first.expected_event_revision === 1 && first.expected_revision === 0 && first.answer === 'on_time', 'Answer must CAS both independent revisions');
  release('set_timeliness');
  await until(() => has('Timeliness answer saved.', prompt()));
  await click('Close', prompt());
  checks.push('Only acknowledged eligible completions prompt with the habit and occurrence time; Skip writes nothing; On time waits for CAS acknowledgement');

  stage('history can reconcile unconfirmed answers and explicitly set Unknown');
  await activate(listName(cycles), 'completion history');
  await until(() => eventRows().length === 2 && enabled(button('Timeliness', currentEvent())));
  await click('Timeliness', currentEvent());
  await waitButton('Late', control);
  assert(has('Completion timeliness: On time', control()), 'History did not read back the acknowledged answer');
  loseAnswer = true;
  await click('Late', control());
  await waitButton('Reload answer', control);
  assert(has('Last confirmed answer: On time', control()) && has('Unconfirmed attempt: Late', q('[role="alert"]', control())) && !button('Set Unknown', control()),
    'Failed answer must distinguish the last confirmed value from the attempted change and require a re-read');
  assert(writes().at(-1).input.expected_revision === 1 && graphs.A.answers.get(latest).answer === 'on_time', 'Unconfirmed edit lost its previous saved revision');
  await capture('08-history-timeliness-unconfirmed', control(), 'nearest');
  await click('Reload answer', control());
  await waitButton('Set Unknown', control);
  assert(has('Completion timeliness: On time', control()) && writes().length === 2, 'Reload must read the saved answer, not automatically replay the failed write');
  await click('Late', control());
  await until(() => has('Completion timeliness: Late', control()));
  await click('Void', currentEvent());
  await until(() => has('The saved answer does not count while this event is voided.', control()));
  assert(!button('Set Unknown', control()), 'Voiding must disable answer editing without losing the saved answer');
  await click('Restore', currentEvent());
  await waitButton('Set Unknown', control);
  assert(has('Completion timeliness: Late', control()), 'Restored event lost its separate saved answer');
  await click('Set Unknown', control());
  await until(() => has('Completion timeliness: Unknown', control()));
  const last = writes().at(-1).input;
  assert(last.event_id === latest && last.expected_event_revision === 3 && last.expected_revision === 2 && last.answer === 'unknown'
    && !graphs.A.answers.has(skippedEvent), 'Explicit Unknown must update only the restored event, not its skipped predecessor');
  await click('Cancel', q('.surface-header', surface()));
  await until(() => !surface());
  await enterInsights();
  await enterDetail(cycles);
  assert(metric('On-time streak') === '0' && has('Unanswered completions are Unknown, not On time.'), 'Unknown must not count as On time');
  checks.push('History labels the confirmed answer and unconfirmed attempt separately; reload, Late, void/restore and explicit Unknown use both revisions');
}

async function verifyLease() {
  stage('graph switch with an unresolved detail read');
  holdNext('positive_analytics');
  await click('Refresh insights', detail());
  await until(() => replies.has('positive_analytics'));
  const before = lastDetail();
  window.dispatchEvent(new KeyboardEvent('keydown', { key:'o', code:'KeyO', ctrlKey:true, bubbles:true, cancelable:true }));
  await until(() => current === 'B' && text(q('#page-heading')) === 'Page B' && !detail(), 'graph B with graph A detail still held');
  await openHabits();
  await enterInsights();
  await enterDetail(alternate);
  assert(lastDetail().graph === 'B' && lastDetail().session !== before.session && lastDetail().id === alternate.id, 'Wrong detail request after graph activation');
  release('positive_analytics');
  await settle();
  assert(!text(detail()).includes(cycles.definition.name) && text(heading()) === alternate.definition.name, 'Late reply resurfaced graph A data in graph B');
  checks.push('Changing graphs retires the unresolved detail read and displays only the new lease’s data');
}

async function verifyNarrow() {
  stage('420px Persian RTL dark with Jalali detail dates');
  await openHabits();
  await enterInsights();
  await enterDetail(fixed);
  assert(document.documentElement.lang === 'fa' && document.documentElement.dir === 'rtl' && document.documentElement.dataset.theme === 'dark'
    && innerWidth === 420 && metric('Completed occurrences') === '۱۰', 'Narrow fixture is not localized Persian RTL dark');
  await customDates(['۱۴۰۴', '۰۱', '۰۱'], ['١٤٠٤', '١', '٤']);
  assert(activityGrid().length === 4 && activityGrid()[0].getAttribute('aria-label').startsWith('۱۴۰۴/۰۱/۰۱')
    && activityGrid()[3].getAttribute('aria-label').startsWith('۱۴۰۴/۰۱/۰۴') && !text(detail()).includes(custom.start), 'Jalali detail must localize both inclusive bounds and grid labels');
  await activate(activityGrid()[1], 'localized activity day');
  assert(pressed(activityGrid()[1]) && has('Missed occurrences', q('.day-detail')), 'Persian grid did not expose selected status');
  await capture('09-persian-rtl-dark-narrow');
  await back(fixed);
  checks.push('At 420px, Persian RTL dark preserves mixed-direction names and Jalali custom inputs round-trip to Gregorian IPC keys without overflow');
}

try {
  stage('App startup');
  mount(App, { target:document.getElementById('app') });
  await until(() => q('#page-heading') && nav());
  if (narrow) await verifyNarrow();
  else { await verifyAnalytics(); await verifyTimeliness(); await verifyLease(); }
  window.__result = { ok:true, checks };
} catch (error) {
  window.__result = { ok:false, error:String(error), stack:error.stack, stage:window.__stage, checks, recent: calls.slice(-10) };
}
