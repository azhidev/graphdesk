// Actual production App + CSS, with deterministic in-memory synthetic IPC.
// These payloads test rendering and request wiring, not recurrence or persistence.
import { mount, tick } from 'svelte';
import { mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import App from '../../src/App.svelte';
import { translate } from '../../src/lib/i18n';
import '../../src/foundation.css';

const narrow = new URLSearchParams(location.search).has('narrow');
const language = narrow ? 'fa' : 'en';
const t = key => translate(language, key);
const DAY = 86400;
const epoch = text => Date.parse(text) / 1000;
let now = epoch('2026-11-23T09:00:00Z');
Date.now = () => now * 1000;
const id = n => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`;
const fixed = 'Read a few pages · مطالعه';
const afterCompletion = 'Water the basil';
const lapse = 'Less late-night scrolling';
const noLapse = 'کاهش حواس‌پرتی · Fewer distractions';
const tail = 'Weekend planning';
const graphBName = 'Only in graph B';
const names = [fixed, afterCompletion, lapse, noLapse, 'Evening walk', 'Practice calligraphy', 'Morning stretches', 'Notebook review', tail, 'Weekly reflection'];
const seed = (n, name, mode = 'fixed', archived = false) => ({
  id:id(n), revision:1, definition:{ name, archived, kind:mode === 'negative' ? 'negative' : 'positive',
    schedule:mode === 'negative' ? null : { anchor:epoch('2024-01-01T00:00:00Z'), every:1, unit:'days', timezone:n === 1 ? 'Asia/Tehran' : 'UTC', mode },
    ...(n === 2 ? { due_clock:'08:00:00' } : {}),
  },
});
const graphs = new Map([
  ['A', { enabled:true, habits:names.map((name, i) => seed(i + 1, name, [1, 9].includes(i) ? 'after_completion' : [2, 3].includes(i) ? 'negative' : 'fixed', i === 7)) }],
  ['B', { enabled:true, habits:[] }],
]);
let current = 'A', serial = 0, session, graphPicks = 0;
let stored = { language, calendar:narrow ? 'jalali' : 'gregorian', theme:narrow ? 'dark' : 'light', search_mode:'original', habit_timezone:null,
  habit_notification_names:false, habit_notification_policy:'always' };
const calls = [];
let holdWhen, heldRead, holdCreate = false, heldCreate, failNext = false, incomplete = false;
const entry = graph => ({ path:`/synthetic-insights-${graph}.sqlite3`, graph_id:graph });
const page = () => ({ id:`page-${current}`, title:`Page ${current}`, journal_date:'2026-11-23' });
const registry = () => ({ remember:true, reopen:true, entries:[entry(current)], warning:false });
const after = (habits, cursor) => habits.filter(h => !cursor || h.id > cursor).sort((a, b) => a.id < b.id ? -1 : 1);
const periodKind = r => r.period?.kind ?? 'rolling_30';
const ranges = {
  rolling_7:['2026-11-17', 4, 2], rolling_30:['2026-10-25', 18, 7],
  rolling_90:['2026-08-26', 50, 19], rolling_year:['2025-11-24', 220, 21], custom:[null, 2, 1],
};
const custom = { kind:'custom', start:'2025-03-21', end:'2025-03-24' };

function insight(habit, request) {
  const kind = habit.definition.kind;
  const { name, archived, schedule } = habit.definition;
  const base = { habit_id:habit.id, name, archived };
  if (incomplete && habit.id === id(1)) return { ...base, analytics:{ kind, result:{ state:'incomplete', reason:'work_limit' } } };
  const period = periodKind(request);
  const [start, completed, missed] = ranges[period];
  const timezone = schedule?.timezone ?? 'UTC';
  const offset = timezone === 'Asia/Tehran' ? '+03:30' : 'Z';
  const start_date = start ?? request.period.start;
  const end_date = period === 'custom' ? request.period.end : '2026-11-23';
  const window = { timezone, start_date, end_date,
    start:epoch(start_date + 'T00:00:00' + offset), end:epoch(end_date + 'T00:00:00' + offset) + DAY, evaluated_at:request.now };
  const data = { window };
  if (kind === 'negative') {
    const occurred_at = epoch('2026-11-12T08:00:00Z');
    data.last_lapse = name === lapse
      ? { status:'recorded', event_id:id(99), occurred_at, elapsed_seconds:request.now - occurred_at }
      : { status:'no_lapse_recorded' };
    data.lapses_in_range = name === lapse && period !== 'custom' && period !== 'rolling_7' ? 2 : 0;
  } else {
    const noFinalizedOccurrences = habit.id === id(5);
    const liveStart = epoch('2026-11-23T00:00:00' + offset);
    data.fixed = (schedule.mode === 'fixed' || habit.id === id(10)) && name !== graphBName ? {
      completed:noFinalizedOccurrences ? 0 : completed, missed:noFinalizedOccurrences ? 0 : missed,
      completion_rate:noFinalizedOccurrences ? null : completed / (completed + missed),
      current_streak:noFinalizedOccurrences ? 0 : 2, longest_streak:noFinalizedOccurrences ? 0 : Math.min(6, completed),
      open:archived || schedule.mode !== 'fixed' ? null : { start:liveStart, end:liveStart + DAY, completed:false },
    } : null;
    data.after_completion = schedule.mode === 'after_completion' ? {
      completed_cycles:period === 'custom' ? 1 : 9, average_interval_seconds:period === 'custom' ? null : 2 * DAY + 7200,
      current_delay_seconds:habit.id === id(10) ? null : 7200,
      on_time_streak:habit.definition.due_clock ? period === 'custom' ? 0 : 3 : null,
      longest_on_time_streak:habit.definition.due_clock ? period === 'custom' ? 0 : 5 : null,
    } : null;
  }
  return { ...base, analytics:{ kind, result:{ state:'complete', data } } };
}

mockWindows('main');
window.isTauri = true;
mockIPC((cmd, args) => {
  if (['extension_state', 'extension_configure', 'habits_request'].includes(cmd) && args.session !== session) {
    throw Error('stale synthetic session');
  }
  const graph = graphs.get(current);
  switch (cmd) {
    case 'preferences_load': return { preferences:stored, warning:false };
    case 'preferences_save': stored = structuredClone(args.preferences); return null;
    case 'graph_first_run': return { fresh:true, demo:entry(current), registry:registry(), warning:false };
    case 'graph_pick': graphPicks++; return entry('B').path;
    case 'graph_prepare': {
      const target = [...graphs.keys()].find(key => args.path === entry(key).path);
      if (!target) throw Error('unexpected synthetic graph');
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
      if (!graph.enabled || args.extensionId !== 'graphdesk.habits' || args.apiVersion !== 1) throw Error('Habits lease denied');
      const r = args.request;
      calls.push({ graph:current, session, ...structuredClone(r) });
      if (r.op === 'insights') {
        if (failNext) { failNext = false; throw Error('Synthetic Insights read failure'); }
        const candidates = after(graph.habits, r.after);
        const items = candidates.slice(0, 8).map(h => insight(h, r));
        const result = { type:'insights', data:{ items, after:items.at(-1)?.habit_id ?? r.after, exhausted:candidates.length <= 8 } };
        if (holdWhen?.(r)) {
          holdWhen = undefined;
          return new Promise(resolve => { heldRead = () => { heldRead = undefined; resolve(result); }; });
        }
        return result;
      }
      if (r.op === 'active_reminders' || r.op === 'native_reminders') return { type:r.op, data:{
        active_count:current === 'A' ? 1 : 0, next_transition:null, after:null, exhausted:true,
        ...(r.op === 'native_reminders' ? { has_opportunities:false } : {}),
      } };
      if (r.op === 'list') return { type:'habits', data:after(graph.habits, r.after).slice(0, r.limit) };
      if (r.op === 'query') {
        const candidates = after(graph.habits, r.after).filter(h => !!h.definition.archived === (r.filter === 'archived'));
        const habits = candidates.slice(0, r.limit);
        const statuses = habits.map(h => ({ habit_id:h.id, negative:null, positive:h.definition.schedule ? {
          due:true, occurrence:now - 3600, next_occurrence:now + DAY - 3600,
        } : null }));
        return { type:'page', data:{ habits, statuses, after:habits.at(-1)?.id ?? r.after, examined:habits.length, exhausted:habits.length === candidates.length } };
      }
      if (r.op === 'time' && r.timezone === 'UTC') {
        const instant = r.input.kind === 'instant' ? r.input.instant : epoch(r.input.local + 'Z');
        return { type:'time', data:{ instant, local:new Date(instant * 1000).toISOString().slice(0, 19), timezone:'UTC', resolution:'exact' } };
      }
      if (r.op === 'create') {
        const result = () => {
          const habit = { ...structuredClone(r.input), revision:1 };
          graph.habits.push(habit);
          return { type:'habit', data:habit };
        };
        if (!holdCreate) return result();
        return new Promise(resolve => { heldCreate = () => { heldCreate = undefined; resolve(result()); }; });
      }
      throw Error('Unexpected synthetic Habits op: ' + r.op);
    }
    default: throw Error('Unexpected synthetic IPC: ' + cmd);
  }
}, { shouldMockEvents:true });

const checks = [];
const frame = () => new Promise(resolve => requestAnimationFrame(resolve));
const settle = async () => { await tick(); await frame(); await frame(); };
const stage = label => { window.__stage = label; };
const section = () => document.querySelector('#habit-insights');
const list = () => document.querySelector('.habits');
const filters = () => list().querySelector('.filters');
const periods = () => section().querySelector('.insight-periods');
const form = () => section().querySelector('.insight-custom');
const rows = () => [...(section()?.querySelectorAll('.insight-row') ?? [])];
const row = name => rows().find(el => el.textContent.includes(name));
const nav = () => document.querySelector('.extension-nav button');
const dialog = () => document.querySelector('.habit-surface[open]');
const settings = () => document.querySelector('.settings-dialog[open]');
const reads = () => calls.filter(r => r.op === 'insights');
const lastRead = () => reads().at(-1);
const text = el => el?.textContent.trim() ?? '';
const button = (label, root = document) => [...(root?.querySelectorAll('button') ?? [])].find(el => text(el) === t(label));
const pressed = control => control?.getAttribute('aria-pressed') === 'true';
const error = () => section()?.querySelector('[role="alert"]');
const busy = () => section()?.matches('[aria-busy="true"]') || section()?.querySelector('[aria-busy="true"]');
const graphShortcut = (target = window) => target.dispatchEvent(new KeyboardEvent('keydown', {
  key:'o', code:'KeyO', ctrlKey:true, bubbles:true, cancelable:true,
}));

function assert(value, message) { if (!value) throw Error(message); }
function checked(message) { checks.push(message); }
async function until(predicate, label) {
  for (let i = 0; i < 240; i++) {
    if (predicate()) { await settle(); return; }
    await frame();
  }
  throw Error(`Timed out: ${label ?? window.__stage}`);
}
async function click(label, root = document) {
  const control = button(label, root);
  assert(control && !control.disabled && control.getAttribute('aria-disabled') !== 'true', 'Missing or disabled button: ' + label);
  control.click();
  await settle();
}
async function mark(name, target = null, block = 'start') {
  stage(name);
  if (target) target.scrollIntoView({ block });
  else document.querySelector('.content').scrollTop = 0;
  await settle();
  window.__capture = name;
  await until(() => window.__capture === null, 'capture acknowledgement');
}
async function openHabits() {
  await until(() => nav() && nav().getAttribute('aria-disabled') !== 'true');
  if (narrow) {
    document.querySelector('.sidebar-toggle').click();
    await until(() => document.querySelector('.workspace.sidebar-overlay'));
  }
  nav().click();
  await until(() => list() && button('Insights', filters()) && !button('Insights', filters()).disabled);
}
function setField(control, value, event = 'input') {
  assert(control, 'Missing field for ' + value);
  control.value = value;
  control.dispatchEvent(new Event(event, { bubbles:true }));
}
function dateInputs(label) {
  const group = [...form().querySelectorAll('fieldset')].find(el => text(el.querySelector('legend')) === t(label));
  const inputs = [...(group?.querySelectorAll('input') ?? [])];
  assert(inputs.length === 3, `Expected three fields under ${label}`);
  return inputs;
}
async function openCustom() {
  await click('Custom', periods());
  await until(form);
  assert(button('Custom', periods()).getAttribute('aria-expanded') === 'true' && document.activeElement === dateInputs('Start date')[0],
    'Opening Custom exposes the form and focuses its first field');
}
async function enterDates(start, end) {
  for (const [label, values] of [['Start date', start], ['End date', end]]) {
    dateInputs(label).forEach((control, i) => setField(control, values[i]));
  }
  await settle();
}
function assertCustom(r) {
  assert(r.period?.kind === 'custom' && r.period.start === custom.start && r.period.end === custom.end,
    'Custom IPC must carry the same inclusive Gregorian date keys');
}
function metric(el, label) {
  assert(el, 'Missing metric row for ' + label);
  const term = [...el.querySelectorAll('dt')].find(dt => text(dt) === t(label));
  assert(term?.nextElementSibling?.tagName === 'DD', 'Missing term/value for ' + label);
  return text(term.nextElementSibling);
}
const winLabel = date => rows().some(el => text(el).includes(date));

async function verifyDesktop() {
  stage('initial Insights loading');
  await until(() => text(nav().querySelector('.habit-due-count')) === '1');
  assert(!list() && reads().length === 0, 'Journal reminder scans should not issue analytics reads');
  await openHabits();
  assert(reads().length === 0, 'Ordinary Habits should not issue analytics reads');
  holdWhen = r => !r.after;
  await click('Insights', filters());
  await until(() => heldRead);
  assert(pressed(button('Insights', filters())) && pressed(button('30D', periods())), 'Insights and default 30D selection should be exposed');
  assert(rows().length === 0 && !error() && (busy() || section().querySelector('[role="status"]')), 'Loading must be distinguishable from results or failure');
  heldRead();
  await until(() => rows().length === 8 && !busy());
  assert(lastRead().after === null && periodKind(lastRead()) === 'rolling_30', 'Initial IPC starts from the first page, 30D');
  checked('Insights is opt-in, defaults to 30D and exposes a distinct loading state');

  stage('fixed, after-completion and negative metrics');
  const primary = row(fixed), cycles = row(afterCompletion), withLapse = row(lapse), withoutLapse = row(noLapse);
  assert(metric(primary, 'Completed occurrences') === '18' && metric(primary, 'Missed occurrences') === '7'
    && /^72\s*%$/.test(metric(primary, 'Completion rate')) && metric(primary, 'Current streak') === '2'
    && metric(primary, 'Longest streak') === '6', 'Fixed row must show all five contracted metrics and values');
  assert(winLabel('2026-10-25') && winLabel('2026-11-23') && text(primary).includes('Asia/Tehran'), 'Fixed range and saved timezone should be visible');
  assert(metric(row('Evening walk'), 'Completion rate') === 'Not available'
    && text(row('Evening walk')).includes('No activity'), 'Null rates must not become zero percent; no activity is explicit');
  assert(text(row('Notebook review')).includes('Archived'), 'Archived rows must be explicitly marked');
  await mark('01-fixed-english-light');

  assert(metric(cycles, 'Completed cycles') === '9' && metric(cycles, 'On-time streak') === '3'
    && /\b2\b/.test(metric(cycles, 'Average completion interval')) && /\b2\b/.test(metric(cycles, 'Current delay')),
  'After Completion row must expose cycle/interval/delay/on-time metrics');
  assert(/unknown.*(?:not on time|not count)/i.test(text(cycles)), 'Explain that Unknown is not counted as On time');

  assert(/\b11\b/.test(metric(withLapse, 'Time since last recorded lapse')) && metric(withLapse, 'Recorded lapses in period') === '2' &&
    metric(withoutLapse, 'Time since last recorded lapse') === 'No lapse recorded', 'Show elapsed recorded lapse and explicit no-lapse state');
  assert(!text(withoutLapse).includes('100%'), 'Absent reports must not appear as success');
  await mark('02-after-completion-and-negative-lapses', cycles);
  checked('Fixed, After Completion, and negative metrics preserve archived, Unknown, null, and no-lapse semantics');

  stage('all rolling selectors and stale read');
  await click('7D', periods());
  await until(() => pressed(button('7D', periods())) && winLabel('2026-11-17'));
  assert(periodKind(lastRead()) === 'rolling_7' && lastRead().after === null, '7D must restart insights at the first page');
  holdWhen = r => periodKind(r) === 'rolling_90';
  await click('90D', periods());
  await until(() => heldRead);
  assert(pressed(button('90D', periods())), '90D must be selected while loading');
  await click('1Y', periods());
  heldRead();
  await until(() => pressed(button('1Y', periods())) && winLabel('2025-11-24'));
  assert(periodKind(lastRead()) === 'rolling_year' && !winLabel('2026-08-26') && rows().length === 8,
    'A late 90D response must not replace the newer 1Y selection');
  await click('30D', periods());
  await until(() => winLabel('2026-10-25'));
  assert(pressed(button('30D', periods())) && periodKind(lastRead()) === 'rolling_30', '30D re-selection must restore its period');
  checked('All rolling controls use the correct period, and a delayed 90D response cannot overwrite 1Y');

  stage('custom invalid and valid Gregorian input');
  await openCustom();
  assert(pressed(button('30D', periods())), 'Editing custom dates does not yet change the applied period');
  const beforeCustom = reads().length;
  const apply = () => button('Apply period', form());
  for (const [start, end] of [
    [['2025', '2', '30'], ['2025', '3', '24']],
    [['2025', '3', '25'], ['2025', '3', '24']],
    [['2000', '1', '1'], ['2025', '3', '24']],
  ]) {
    await enterDates(start, end);
    assert(apply(), 'Custom form must expose an Apply period control');
    if (!apply().disabled) await click('Apply period', form());
    assert(reads().length === beforeCustom && form().querySelector('[role="alert"]'), 'Invalid, reversed, or overlong custom dates must show feedback without issuing Insights IPC');
  }
  await enterDates(['2025', '3', '21'], ['2025', '3', '24']);
  const startYear = dateInputs('Start date')[0];
  startYear.dispatchEvent(new CompositionEvent('compositionstart', { bubbles:true }));
  form().requestSubmit();
  await settle();
  assert(form() && reads().length === beforeCustom, 'Custom must not apply while date text is composing');
  startYear.dispatchEvent(new CompositionEvent('compositionend', { bubbles:true }));
  await click('Apply period', form());
  await until(() => winLabel(custom.start) && winLabel(custom.end));
  assertCustom(lastRead());
  assert(lastRead().after === null && metric(row(afterCompletion), 'Average completion interval') === 'Not available', 'Custom rerenders values and preserves a null interval');
  assert(pressed(button('Custom', periods())) && document.activeElement === button('Custom', periods()), 'Apply selects Custom and returns focus');
  await openCustom();
  assert(dateInputs('Start date').map(el => Number(el.value)).join() === '2025,3,21', 'Re-opening Custom retains applied dates');
  await mark('03-custom-gregorian');
  await click('Custom', periods());
  checked('Custom focus, validation, and Apply preserve inclusive Gregorian keys');

  stage('calendar display changes without restarting applied period');
  const beforeCalendarSwitch = lastRead();
  await click('Settings');
  await until(settings);
  const calendar = settings().querySelector('select:has(option[value="jalali"])');
  setField(calendar, 'jalali', 'change');
  await until(() => stored.calendar === 'jalali' && winLabel('1404/01/01') && !calendar.disabled);
  assert(lastRead() === beforeCalendarSwitch && !winLabel(custom.start), 'Switching calendars changes labels, not the applied date keys or evaluation');
  setField(calendar, 'gregorian', 'change');
  await until(() => stored.calendar === 'gregorian' && winLabel(custom.start) && !calendar.disabled);
  settings().querySelector('.settings-header button').click();
  await settle();
  checked('Calendar settings relabel an applied period without restarting or changing its civil keys');

  stage('replacement pagination and stable evaluation');
  const first = lastRead();
  now += 120;
  await click('Next page', section());
  await until(() => row(tail) && rows().length === 2);
  assert(!row(fixed) && lastRead().after === id(8) && lastRead().now === first.now, 'Next uses the prior cursor and instant and replaces all eight previous rows');
  assertCustom(lastRead());
  assert(metric(row('Weekly reflection'), 'On-time streak') === 'Not applicable'
    && text(row('Weekly reflection')).includes('Fixed Schedule') && text(row('Weekly reflection')).includes('After Completion'),
  'A historical mode change can show both metric sets with no applicable on-time streak');
  assert(!button('Next page', section()) || button('Next page', section()).disabled, 'No next page after exhaustion');
  assert(document.activeElement === section().querySelector('h3'), 'Pagination returns focus to the Insights heading');
  await mark('04-second-page');
  await click('First page', section());
  await until(() => row(fixed) && rows().length === 8);
  assert(lastRead().after === null && !row(tail), 'First page resets pagination');
  assertCustom(lastRead());
  checked('Pagination replaces rows, honors the eight-row limit, and keeps period and evaluation instant across Next');

  stage('successful create refresh from a later page');
  await click('Next page', section());
  await until(() => row(tail));
  const beforeCreate = reads().length;
  await click('New habit', list());
  await until(dialog);
  setField(dialog().querySelector('select:has(option[value=negative])'), 'negative', 'change');
  const nameInput = dialog().querySelector('input[maxlength="512"]');
  const newName = 'Synthetic habit from Insights';
  setField(nameInput, newName);
  await settle();
  nameInput.focus();
  graphShortcut(nameInput);
  await settle();
  assert(graphPicks === 0 && dialog()?.contains(nameInput) && nameInput.value === newName && document.activeElement === nameInput,
    'Graph-switch shortcut must not open the picker or disturb an Insights habit draft');
  holdCreate = true;
  await click('Save habit', dialog());
  await until(() => heldCreate);
  assert(reads().length === beforeCreate && row(tail), 'Pending write cannot refresh or discard the visible Insights page');
  now += 60;
  heldCreate();
  await until(() => !dialog() && row(fixed) && rows().length === 8);
  assert(lastRead().after === null && lastRead().now === now && pressed(button('Insights', filters())), 'Acknowledged mutation refreshes Insights from the first page with a new evaluation instant');
  assertCustom(lastRead());
  assert(graphs.get('A').habits.some(h => h.definition.name === newName), 'New habit used the real creation workflow');
  checked('Keyboard navigation is guarded during an Insights draft; only acknowledged creation refreshes the first page');

  stage('incomplete row and retry');
  incomplete = true;
  await click('Refresh insights', section());
  await until(() => button('Retry', section()) && row(fixed));
  assert(!text(row(fixed)).includes('Completed occurrences') && text(row(afterCompletion)).includes('Completed cycles'), 'Incomplete row exposes no metrics while other complete results remain visible');
  await mark('05-incomplete');
  incomplete = false;
  await click('Retry', section());
  await until(() => text(row(fixed)).includes('Completed occurrences') && !button('Retry', section()));
  assertCustom(lastRead());
  checked('Per-habit incomplete response does not fabricate any aggregate; Retry recovers it');

  stage('read error and retry');
  failNext = true;
  const beforeFailedNext = lastRead();
  await click('Next page', section());
  await until(() => error() && button('Retry', section()));
  assert(rows().length === 8 && row(fixed) && !row(tail), 'A next-page failure retains only its previous acknowledged page');
  await mark('06-read-error');
  await click('Retry', section());
  await until(() => !error() && row(tail) && rows().length === 3);
  assert(lastRead().after === id(8) && lastRead().now === beforeFailedNext.now, 'Retry must read the failed cursor and preserve the evaluation instant');
  assertCustom(lastRead());
  checked('Next-page failure retains the previous page and Retry recovers the failed cursor and period');

  stage('Due reminder shortcut and offscreen Journal');
  holdWhen = r => !r.after;
  await click('First page', section());
  await until(() => heldRead);
  const readCount = reads().length;
  assert(text(nav().querySelector('.habit-due-count')) === '1', 'Expected the active sidebar reminder shortcut');
  nav().click();
  await until(() => list() && !section() && pressed(button('Due and negative', filters())) && list().querySelector('.name'), 'sidebar reminder opens Due');
  heldRead();
  await settle();
  assert(!section() && reads().length === readCount, 'The sidebar reminder restores Due; its late Insights reply stays hidden');
  const journal = document.querySelector('.primary-nav button');
  journal.click();
  await until(() => journal.getAttribute('aria-current') === 'page' && !list(), 'Journal mounts after Due');
  const reminderReads = () => calls.filter(r => r.op === 'active_reminders' || r.op === 'native_reminders').length;
  const beforeWake = reminderReads();
  now += 61;
  window.dispatchEvent(new Event('focus'));
  await until(() => reminderReads() > beforeWake, 'Journal focus triggers a reminder scan');
  assert(!section() && reads().length === readCount, 'A Journal wake may scan reminders but not offscreen analytics');
  await openHabits();
  assert(!section() && reads().length === readCount, 'Ordinary Habits remains independent after returning from Journal');
  await click('Insights', filters());
  await until(() => row(fixed));
  checked('Sidebar reminder returns Insights to Due; Journal startup and wake never read offscreen analytics');

  stage('late result across graph switch, empty, and revoked extension');
  holdWhen = r => !r.after;
  await click('Refresh insights', section());
  await until(() => heldRead);
  const oldSession = lastRead().session;
  graphShortcut();
  await until(() => current === 'B' && text(document.querySelector('#page-heading')) === 'Page B', 'switch to graph B with a read held');
  await openHabits();
  await click('Insights', filters());
  await until(() => lastRead().graph === 'B' && !busy());
  assert(rows().length === 0 && !error() && /no habits/i.test(text(section())), 'Exact empty is distinct from loading, incomplete, and error');
  heldRead();
  await settle();
  assert(rows().length === 0 && lastRead().session !== oldSession && periodKind(lastRead()) === 'rolling_30', 'Late graph A reply cannot leak rows or retained period into graph B');
  await mark('07-exact-empty-graph');
  graphs.get('B').habits.push(seed(20, graphBName));
  await click('Refresh insights', section());
  await until(() => row(graphBName));
  assert(/no eligible habits/i.test(text(section())) && !row(graphBName).querySelector('dl'), 'No eligible data is explicit and is not a zero-filled aggregate');
  await click('Settings');
  await until(settings);
  const toggle = [...settings().querySelectorAll('.extension-setting')].find(el => text(el).includes('Habits'))?.querySelector('input');
  assert(toggle, 'Missing real extension setting');
  toggle.click();
  await until(() => !nav() && !section());
  toggle.click();
  await until(nav);
  settings().querySelector('.settings-header button').click();
  await settle();
  await openHabits();
  await click('Insights', filters());
  await until(() => row(graphBName));
  assert(rows().length === 1 && !row(fixed) && lastRead().graph === 'B', 'Re-enabled lease reads only graph B');
  checked('Graph switch drops a late prior-lease reply; exact empty, no eligible data, and disabled/re-enabled extension remain distinct');
}

async function verifyNarrow() {
  stage('Persian RTL dark, narrow, and Jalali custom input');
  await openHabits();
  await click('Insights', filters());
  await until(() => rows().length === 8);
  assert(document.documentElement.lang === 'fa' && document.documentElement.dir === 'rtl'
    && document.documentElement.dataset.theme === 'dark' && innerWidth === 420, 'Expected 420px full-App Persian RTL dark context');
  assert(metric(row(fixed), 'Completed occurrences') === '۱۸' && !text(row(fixed)).includes('Completed occurrences'), 'Persian names and numbers are localized');
  await openCustom();
  // 1404/01/01 to 1404/01/04 is Gregorian 2025-03-21 to 2025-03-24.
  await enterDates(['۱۴۰۴', '۰۱', '۰۱'], ['١٤٠٤', '١', '٤']);
  await click('Apply period', form());
  await until(() => winLabel('۱۴۰۴/۰۱/۰۱') && winLabel('۱۴۰۴/۰۱/۰۴'));
  assertCustom(lastRead());
  assert(pressed(button('Custom', periods())) && !winLabel(custom.start), 'Jalali and localized civil dates are presentation, not IPC identity');
  await openCustom();
  await mark('08-custom-persian-rtl-dark-narrow');
  checked('At 420px in Persian RTL dark, Persian/Arabic digits in Jalali Custom round-trip to the same Gregorian keys and format back in Jalali');
}

try {
  stage('App startup');
  mount(App, { target:document.getElementById('app') });
  await until(() => document.querySelector('#page-heading') && nav(), 'App journal and enabled extension');
  if (narrow) await verifyNarrow();
  else await verifyDesktop();
  window.__result = { ok:true, checks };
} catch (e) {
  window.__result = { ok:false, error:String(e), stack:e.stack, stage:window.__stage, checks,
    recentReads:reads().slice(-8), rows:rows().map(text), recentOps:calls.slice(-12).map(r => r.op) };
}
