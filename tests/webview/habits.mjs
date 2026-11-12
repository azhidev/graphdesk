// Compiled full-App synthetic IPC. Not native persistence, physical keys or IME acceptance.
import { mount, unmount, tick } from 'svelte';
import { mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import { emit } from '@tauri-apps/api/event';
import App from '../../src/App.svelte';
import { preferences } from '../../src/lib/preferences';
import '../../src/foundation.css';

const graphs = new Map(['A', 'B'].map(id => [id, { enabled: false, habits: [], events: [] }]));
let current = 'A', session, serial = 0, picked = 'B', hold = false, release, failRead = false, destroyed = false;
let holdTime = false, releaseTime;
let stored = { language: 'en', calendar: 'gregorian', search_mode: 'original', theme: 'light', habit_timezone: null };
const page = () => ({ id: `page-${current}`, title: `Page ${current}`, journal_date: '2026-11-05' });
const entry = () => ({ path: `/${current}.sqlite3`, graph_id: current });
const registry = () => ({ remember: true, reopen: true, entries: [entry()], warning: false });
const calls = [];
// Synthetic conversion responses for wiring tests only. Rust/Jiff owns real
// civil resolution; this fixture uses fixed Tehran and explicit NY test cases.
function timeResponse(r) {
  new Intl.DateTimeFormat('en', { timeZone: r.timezone });
  let resolution = 'exact';
  let instant;
  if (r.input.kind === 'instant') instant = r.input.instant;
  else if (r.timezone === 'America/New_York') {
    if (r.input.local === '2024-03-10T02:30:17') { instant = Date.parse('2024-03-10T07:30:17Z') / 1000; resolution = 'gap'; }
    else if (r.input.local === '2024-11-03T01:30:17') { instant = Date.parse('2024-11-03T05:30:17Z') / 1000; resolution = 'fold'; }
    else throw new Error('unconfigured civil fixture');
  } else instant = Date.parse(r.input.local + (r.timezone === 'Asia/Tehran' ? '+03:30' : 'Z')) / 1000;
  const parts = new Intl.DateTimeFormat('en-CA-u-ca-gregory-nu-latn', { timeZone:r.timezone,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23' }).formatToParts(instant * 1000);
  const p = key => parts.find(p => p.type === key).value;
  return { type:'time', data:{ instant,timezone:r.timezone,resolution,local:`${p('year')}-${p('month')}-${p('day')}T${p('hour')}:${p('minute')}:${p('second')}` } };
}
mockWindows('main'); window.isTauri = true;
mockIPC((cmd, args) => {
  if (['extension_state', 'extension_configure', 'habits_request'].includes(cmd) && args.session !== session) throw new Error('stale session');
  switch (cmd) {
    case 'plugin:window|destroy': destroyed = true; return null;
    case 'preferences_load': return { preferences: stored, warning: false };
    case 'preferences_save': stored = structuredClone(args.preferences); return null;
    case 'habits_timezone': return { system: 'Asia/Tehran', resolved: 'Asia/Tehran' };
    case 'graph_first_run': return { fresh: true, demo: entry(), registry: registry(), warning: false };
    case 'graph_pick': return `/${picked}.sqlite3`;
    case 'graph_prepare': return { path: args.path, graph_id: args.path.slice(1, 2), ticket: args.path.slice(1, 2) };
    case 'graph_activate': current = args.ticket; session = `session-${++serial}`; return { ...entry(), token: session, pages: [page()] };
    case 'graph_registry_record': return registry();
    case 'editor_journal': case 'editor_find_journal': return page();
    case 'editor_page': return { blocks: [], can_undo: false, can_redo: false };
    case 'editor_links': return { references: [], backlinks: [] };
    case 'editor_search': case 'recovery_notes': case 'recovery_list': return [];
    case 'recovery_inventory': return 0;
    case 'extension_state': return { graph_id: current, extensions: [{ id: 'graphdesk.habits', enabled: graphs.get(current).enabled }] };
    case 'extension_configure': graphs.get(current).enabled = args.enabled; return null;
    case 'habits_request': {
      const g = graphs.get(current), r = args.request; calls.push(structuredClone(r));
      if (!g.enabled || args.extensionId !== 'graphdesk.habits' || args.apiVersion !== 1) throw new Error('denied');
      if (r.op === 'time') {
        if (holdTime) return new Promise(resolve => releaseTime = () => resolve(timeResponse(r)));
        return timeResponse(r);
      }
      if (r.op === 'list') { if (failRead && r.limit === 30) throw new Error('fixture read failure'); return { type: 'habits', data: structuredClone(g.habits) }; }
      if (r.op === 'query') {
        if (failRead) throw new Error('fixture read failure');
        // Wiring fixture only: production membership/recurrence is Rust-owned.
        const candidates = g.habits.filter(h => !r.after || h.id > r.after).sort((a,b) => a.id < b.id ? -1 : 1);
        const statuses = [], matches = []; let examined = 0;
        for (const h of candidates.slice(0,90)) {
          examined++;
          if (!!h.definition.archived !== (r.filter === 'archived')) continue;
          const positive = h.definition.kind === 'positive' ? { due: h.definition.schedule.anchor <= r.now && !g.events.some(e => e.habit_id === h.id && !e.voided), occurrence:1700000000,next_occurrence:1900000000 } : null;
          if (r.filter === 'due' && positive && !positive.due) continue;
          matches.push(h); statuses.push({ habit_id:h.id,positive,negative:null });
          if (matches.length === r.limit) break;
        }
        return { type:'page',data:structuredClone({ habits:matches,statuses,examined,after:candidates[examined-1]?.id ?? r.after,exhausted:examined === candidates.length }) };
      }
      if (r.op === 'get') return { type: 'habit', data: structuredClone(g.habits.find(h => h.id === r.id)) };
      if (r.op === 'status') return { type: 'status', data: { habit_id: r.id, positive: { due: !g.events.some(e => e.habit_id === r.id && !e.voided), occurrence: 1700000000, next_occurrence: 1900000000 }, negative: null } };
      if (r.op === 'events') return { type: 'events', data: structuredClone(g.events.filter(e => e.habit_id === r.habit_id)) };
      const execute = () => {
        if (r.op === 'create') {
          let h = g.habits.find(h => h.id === r.input.id);
          if (!h) { h = { ...structuredClone(r.input), revision: 1 }; g.habits.push(h); }
          return { type: 'habit', data: structuredClone(h) };
        }
        if (r.op === 'record') {
          let event = g.events.find(e => e.id === r.input.id);
          if (!event) { event = { ...r.input, revision: 1, voided: false, recorded_at: r.input.occurred_at }; g.events.unshift(event); }
          return { type: 'event', data: structuredClone(event) };
        }
        if (r.op === 'correct') {
          const e = g.events.find(e => e.id === r.event_id);
          if (e.revision !== r.expected_revision) throw new Error('revision conflict');
          e.voided = r.voided; e.revision++; return { type: 'event', data: structuredClone(e) };
        }
        if (r.op === 'update') {
          const h = g.habits.find(h => h.id === r.id);
          if (h.revision !== r.expected_revision) throw new Error('revision conflict');
          h.definition = structuredClone(r.definition); h.revision++; return { type: 'habit', data: structuredClone(h) };
        }
        throw new Error('unexpected Habits operation');
      };
      if (hold) return new Promise(resolve => release = () => resolve(execute()));
      return execute();
    }
    default: if (cmd.startsWith('plugin:')) return null; throw new Error(`Unexpected IPC ${cmd}`);
  }
}, { shouldMockEvents: true });
const frame = () => new Promise(resolve => requestAnimationFrame(resolve));
async function settle() { await tick(); await frame(); await frame(); }
async function until(check) { for (let i = 0; i < 250; i++) { if (check()) { await settle(); return; } await frame(); } throw new Error(`condition timed out: ${window.__stage}`); }
function assert(v, m) { if (!v) throw new Error(m); }
function button(text, root = document.querySelector('.discard-guard[open]') ?? document.querySelector('.habit-surface[open]') ?? document) {
  if (document.querySelector('.discard-guard[open]') && root === dialog()) root = document.querySelector('.discard-guard[open]');
  const b = [...root.querySelectorAll('button')].find(b => b.textContent.trim() === text); if (!b) throw new Error(`missing button ${text}`); return b;
}
const click = async (text, root) => { button(text, root).click(); await settle(); };
const dialog = () => document.querySelector('.habit-surface') ?? { open: false };
const habitCheckbox = () => [...document.querySelectorAll('.extension-setting')].find(el => el.textContent.includes('Habits'))?.querySelector('input');
const nav = () => document.querySelector('.extension-nav button');
const field = label => [...dialog().querySelectorAll('label')].find(el => el.firstChild?.textContent?.trim() === label)?.querySelector('input, select');
const timestamp = label => [...dialog().querySelectorAll('.timestamp')].find(el => el.querySelector('legend').textContent.trim() === label);
async function input(label, value) {
  const ts = timestamp(label);
  let el;
  if (ts) {
    await until(() => !ts.querySelector('[role="status"]') || !!ts.querySelector('.preview'));
    ts.querySelector('details').open = true; await until(() => !ts.querySelector('details input').disabled);
    el = ts.querySelector('details input');
  } else el = field(label);
  assert(el, `missing field ${label}`); el.value = value; el.dispatchEvent(new Event(el.tagName === 'SELECT' ? 'change' : 'input', { bubbles: true })); await settle();
  if (ts) await until(() => ![...ts.querySelectorAll('[role="status"]')].some(el => el.textContent.includes('Resolving')));
}
async function normalTime(label, fields, calendar = 'gregorian') {
  const ts = timestamp(label);
  const select = ts.querySelector('.calendar select'); select.value = calendar; select.dispatchEvent(new Event('change',{bubbles:true})); await settle();
  const inputs = [...ts.querySelectorAll('.date-fields input'),ts.querySelector('.clock')];
  for (const [i,key] of ['year','month','day','clock'].entries()) { inputs[i].value = fields[key]; inputs[i].dispatchEvent(new Event('input',{bubbles:true})); }
  await settle();
  await until(() => !ts.querySelector('[role="alert"]') && ts.querySelector('.preview') && ![...ts.querySelectorAll('[role="status"]')].some(el => el.textContent.includes('Resolving')));
}
async function switchTo(id) {
  picked = id; await settle();
  window.dispatchEvent(new KeyboardEvent('keydown', { key: 'o', code: 'KeyO', ctrlKey: true, bubbles: true, cancelable: true }));
  await until(() => current === id && document.querySelector('#page-heading')?.textContent === `Page ${id}`);
}

if (new URLSearchParams(location.search).get('initialScan') === '1') {
  // Separate no-Refresh reproduction, not the acceptance fixture below.
  const { diagnose } = await import('./habits_initial_scan.mjs');
  await diagnose({ mountApp: () => mount(App, { target: document.body }), calls, habitCheckbox, nav, click, until, settle });
} else try {
  window.__stage = 'startup-enable';
  const app = mount(App, { target: document.body });
  await until(() => habitCheckbox() && !habitCheckbox().disabled);
  assert(!nav(), 'disabled navigation');
  await click('Settings'); habitCheckbox().click(); await until(nav); document.querySelector('.settings-header button').click(); await settle();
  failRead = true; nav().click(); await until(() => document.querySelector('.habits') && !button('First page / Refresh').disabled);
  // Exercise read-error handling explicitly even when App mounted the extension
  // while its existing navigation lock temporarily disabled the initial scan.
  await click('First page / Refresh'); await until(() => document.querySelector('.habits [role="alert"]'));
  assert(document.querySelector('.habits').textContent.includes('fixture read failure'), 'read error missing');
  failRead = false; await click('Retry'); await until(() => document.querySelector('.empty'));
  window.__stage = 'graph-wide-filter-batches';
  const graph = graphs.get('A');
  graph.habits = Array.from({length:215}, (_,i) => ({
    id:`00000000-0000-0000-0000-${(i+1).toString(16).padStart(12,'0')}`,revision:0,
    definition:{ name:`seed-${i+1}`,kind:i >= 180 && i % 3 === 0 ? 'negative' : 'positive',
      archived:i >= 180 && i % 3 === 1,
      schedule:i >= 180 && i % 3 === 0 ? null : { anchor:i < 180 ? 4000000000 : 0,every:1,unit:'days',mode:'fixed',timezone:'UTC' } },
  }));
  await click('First page / Refresh');
  // The approved automatic bounded scan now crosses both empty candidate reads.
  // Its budget/Stop/Continue boundaries are separately covered by habits-scan.
  assert(!document.querySelector('.empty'), 'sparse matching scan misrepresented as empty');
  assert(document.querySelector('.habits').textContent.includes('seed-181'), 'late negative missing');
  assert(!document.querySelector('.habits').textContent.includes('seed-182'), 'archived included in due');
  assert(document.querySelectorAll('.habits .name').length === 23, 'due/negative membership');
  await click('All active'); assert(document.querySelectorAll('.habits .name').length === 30, 'all active limit');
  await click('Archived'); assert(!document.querySelector('.empty'), 'archived sparse progress');
  assert(document.querySelectorAll('.habits .name').length === 12, 'archived membership beyond initial pages');
  graph.habits = []; await click('Due and negative'); await until(() => document.querySelector('.empty'));
  window.__stage = 'positive-form';
  const newButton = button('New habit'); newButton.focus(); newButton.click(); await until(() => dialog().open && field('Name'));
  assert(document.activeElement === field('Name'), 'initial focus');
  await until(() => field('Timezone')?.value === 'Asia/Tehran');
  assert(field('Mode').value === 'fixed', 'Fixed default');
  await input('Name', 'Morning practice');
  await normalTime('First occurrence', { year:'2026',month:'1',day:'1',clock:'09:00:23' });
  const anchor = calls.filter(r => r.op === 'time').at(-1);
  assert(anchor.input.local === '2026-01-01T09:00:23' && anchor.timezone === 'Asia/Tehran', 'ordinary zone conversion');
  const ts = timestamp('First occurrence');
  assert(!ts.querySelector('details').open, 'Advanced should default collapsed');
  holdTime = true; const clock = ts.querySelector('.clock'); clock.focus(); clock.value = '09:01:24'; clock.dispatchEvent(new Event('input',{bubbles:true}));
  await until(() => releaseTime); assert(button('Save habit').disabled, 'pending conversion allowed save');
  dialog().querySelector('form').requestSubmit(); await settle(); assert(!calls.some(r => r.op === 'create'), 'programmatic stale submit bypassed guard');
  clock.value = '09:02:25'; clock.dispatchEvent(new Event('input',{bubbles:true})); holdTime = false; releaseTime(); releaseTime = null;
  await until(() => ts.querySelector('.preview')?.textContent.includes('09:02:25'));
  assert(clock.value === '09:02:25' && document.activeElement === clock, 'late conversion replaced draft/focus');
  await normalTime('First occurrence', { year:'2026',month:'1',day:'1',clock:'09:00:23' });
  const calendar = ts.querySelector('.calendar select'); calendar.value = 'jalali'; calendar.dispatchEvent(new Event('change',{bubbles:true})); await until(() => ts.querySelector('.date-fields input').value === '1404');
  assert(calls.filter(r => r.op === 'time').at(-1).input.kind === 'instant', 'calendar switch re-resolved anchor');
  const conversionsBeforeTheme = calls.filter(r => r.op === 'time').length;
  preferences.set({ ...stored, theme:'dark' }); await settle();
  assert(ts.querySelector('.calendar select').value === 'jalali' && calls.filter(r => r.op === 'time').length === conversionsBeforeTheme, 'unrelated preference reset calendar/input');
  await input('Unit', 'months');
  assert(dialog().textContent.includes('not Jalali recurrence'), 'Gregorian disclosure');
  dialog().querySelector('form').dispatchEvent(new CompositionEvent('compositionstart', { bubbles: true })); await settle();
  dialog().dispatchEvent(new Event('cancel', { cancelable: true })); await settle();
  assert(!dialog().textContent.includes('Discard this form?'), 'composition cancellation');
  dialog().querySelector('form').dispatchEvent(new CompositionEvent('compositionend', { bubbles: true })); await settle();
  hold = true; dialog().querySelector('form').requestSubmit(); await until(() => release);
  dialog().querySelector('form').requestSubmit(); await settle();
  assert(calls.filter(r => r.op === 'create').length === 1 && graphs.get('A').habits.length === 0, 'duplicate or optimistic create');
  hold = false; release(); release = null; await until(() => !dialog().open);
  assert(document.activeElement === newButton, 'focus return');
  window.__stage = 'positive-event';
  await click('Complete'); await until(() => dialog().open);
  await input('Event time', '2099-01-01T00:00:00Z'); dialog().querySelector('form').requestSubmit(); await settle();
  assert(dialog().textContent.includes('Future events are not allowed.') && timestamp('Event time').querySelector('details input').value === '2099-01-01T00:00:00Z', 'invalid event lost input');
  await input('Event time', '2026-05-01T00:00:00Z'); dialog().querySelector('form').requestSubmit(); await until(() => !dialog().open);
  assert(graphs.get('A').events[0].kind === 'completion', 'positive completion kind');
  assert(!document.querySelector('.habits').textContent.includes('Morning practice'), 'completed habit still due');
  window.__stage = 'negative-form';
  await click('New habit'); await input('Name', 'No smoking'); await input('Kind', 'negative');
  assert(!field('Timezone') && !field('First occurrence'), 'negative schedule fields');
  dialog().querySelector('form').requestSubmit(); await until(() => !dialog().open);
  assert(graphs.get('A').habits[1].definition.schedule === null, 'negative payload schedule');
  window.__stage = 'events-history-correction';
  await click('Record lapse'); await until(() => dialog().open);
  assert(field('Event kind').value === 'lapse', 'default lapse');
  await until(() => field('Interpretation timezone').value === 'Asia/Tehran');
  assert(button('Now', timestamp('Event time')), 'Now action missing');
  await normalTime('Event time', { year:'۱۴۰۵',month:'۲',day:'۱۱',clock:'۰۳:۳۰:۱۷' }, 'jalali');
  button('Now', timestamp('Event time')).click(); await settle();
  await until(() => timestamp('Event time').querySelector('.preview'));
  assert(calls.filter(r => r.op === 'time').at(-1).input.kind === 'instant', 'Now must request one explicit instant');
  await normalTime('Event time', { year:'۱۴۰۵',month:'۲',day:'۱۱',clock:'۰۳:۳۰:۱۷' }, 'jalali');
  dialog().querySelector('form').requestSubmit(); await until(() => !dialog().open);
  await click('No smoking'); await until(() => document.querySelector('.detail'));
  assert(document.activeElement.id === 'habit-detail-heading', 'detail focus');
  const originalTime = graphs.get('A').events[0].occurred_at;
  await click('Void'); await until(() => graphs.get('A').events[0].voided); await click('Restore');
  assert(graphs.get('A').events[0].occurred_at === originalTime && !graphs.get('A').events[0].voided, 'payload rewritten');
  await click('Record lapse'); await input('Event kind', 'confirmation'); await input('Event time', '2026-05-02T00:00:00Z'); await input('Period start (inclusive)', '2026-05-01T00:00:00Z'); await input('Period end (exclusive)', '2026-05-02T00:00:00Z');
  assert(dialog().textContent.includes('selected interpretation timezone') && field('Interpretation timezone').value === 'Asia/Tehran', 'confirmation zone');
  dialog().querySelector('form').requestSubmit(); await until(() => !dialog().open);
  await click('No smoking'); await until(() => document.querySelector('.detail'));
  await click('Archive'); assert(button('Record lapse').disabled, 'archived event guard'); await click('Unarchive');
  await click('Edit habit'); assert(field('Kind').disabled, 'immutable kind');
  assert(document.activeElement === field('Name'), 'history-to-edit initial focus');
  window.__stage = 'dirty-navigation-escape';
  // Programmatic click intentionally bypasses modal hit testing: shell guard must still hold.
  document.querySelector('.primary-nav button').click(); await settle(); assert(dialog().open && document.querySelector('.habits'), 'dirty navigation lost form');
  picked = 'B'; window.dispatchEvent(new KeyboardEvent('keydown', { key:'o',code:'KeyO',ctrlKey:true,bubbles:true,cancelable:true })); await settle();
  assert(current === 'A' && dialog().open, 'dirty graph switch lost form or identity');
  await emit('tauri://close-requested'); await settle(); assert(!destroyed && dialog().open, 'dirty mocked close was not blocked');
  dialog().dispatchEvent(new Event('cancel', { cancelable: true })); await settle(); assert(document.querySelector('.discard-guard').open, 'Escape/cancel guard');
  await click('Keep editing', dialog()); assert(dialog().open, 'keep editing');
  await click('Cancel', dialog()); await click('Discard form', dialog());
  window.__stage = 'unchanged-later-fold-edit';
  const positive = graphs.get('A').habits.find(h => h.definition.kind === 'positive');
  positive.definition.schedule.anchor = Date.parse('2024-11-03T06:30:17Z') / 1000;
  positive.definition.schedule.timezone = 'America/New_York';
  await click('First page / Refresh'); await click('All active'); await click('Morning practice'); await click('Edit habit');
  await until(() => timestamp('First occurrence')?.querySelector('.preview'));
  const foldField = timestamp('First occurrence');
  assert(foldField.querySelector('.clock').value === '01:30:17', 'fold seconds lost on opening');
  foldField.querySelector('summary').click(); await settle(); foldField.querySelector('summary').click(); await settle();
  dialog().querySelector('form').requestSubmit(); await until(() => !dialog().open);
  assert(positive.definition.schedule.anchor === Date.parse('2024-11-03T06:30:17Z')/1000, 'unchanged later-fold anchor rewritten');
  await click('Morning practice'); await click('Edit habit'); await until(() => timestamp('First occurrence')?.querySelector('.preview'));
  await input('Timezone','Asia/Tehran'); await until(() => timestamp('First occurrence').querySelector('.preview')?.textContent.includes('10:00:17'));
  dialog().querySelector('form').requestSubmit(); await until(() => !dialog().open);
  assert(positive.definition.schedule.anchor === Date.parse('2024-11-03T06:30:17Z')/1000, 'zone-only edit rewrote anchor');
  window.__stage = 'isolation-disable-reenable';
  await switchTo('B'); assert(!nav(), 'B inherited enablement'); await switchTo('A'); await until(nav); nav().click(); await until(() => document.querySelector('.habits'));
  await click('First page / Refresh');
  assert(document.querySelector('.habits').textContent.includes('No smoking'), 'A data lost');
  await click('Settings'); habitCheckbox().click(); await until(() => !nav()); assert(graphs.get('A').habits.length === 2, 'disable deleted data');
  habitCheckbox().click(); await until(nav); document.querySelector('.settings-header button').click(); await settle();
  window.__stage = 'rtl-narrow-theme';
  preferences.set({ ...stored, language: 'fa', calendar: 'jalali', theme: 'dark' }); await settle();
  assert(document.documentElement.dir === 'rtl' && document.querySelector('.habits').textContent.includes('عادت‌ها'), 'RTL localization');
  assert(document.documentElement.scrollWidth <= innerWidth + 1, 'horizontal overflow');
  await click('عادت جدید'); await until(() => dialog().open && dialog().querySelector('.timestamp .preview'));
  const rtlTime = dialog().querySelector('.timestamp');
  assert(rtlTime.querySelector('.calendar select').value === 'jalali', 'calendar depends on language rather than preference');
  assert(rtlTime.scrollWidth <= rtlTime.clientWidth + 1 && dialog().scrollWidth <= dialog().clientWidth + 1, 'date form horizontal overflow');
  rtlTime.querySelector('.clock').focus(); assert(document.activeElement === rtlTime.querySelector('.clock'), 'time control focus');
  await input('منطقهٔ زمانی','America/New_York');
  await normalTime('نخستین نوبت',{year:'2024',month:'3',day:'10',clock:'02:30:17'});
  assert(rtlTime.textContent.includes('وجود نداشت') && rtlTime.querySelector('.preview').textContent.includes('03:30:17'), 'localized gap notice or actual time missing');
  dialog().dispatchEvent(new Event('cancel',{cancelable:true})); await settle(); await click('حذف فرم',dialog());
  await unmount(app);
  window.__result = { ok: true, suite: 'habits', width: innerWidth, checks: ['loading/error/empty', 'both forms', 'snapshot zone and summary', 'ack/duplicate suppression', 'event history/confirmation/void/restore/archive', 'composition/cancel/focus', 'dirty departure', 'A-B-A', 'disable/enable', 'RTL/dark/narrow'] };
} catch (error) { window.__result = { error: String(error), stack: error.stack, stage: window.__stage }; }
