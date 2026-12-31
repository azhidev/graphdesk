// Compiled full-App synthetic IPC. Not native persistence, physical keys or IME acceptance.
import { mount, unmount, tick } from 'svelte';
import { mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import { emit } from '@tauri-apps/api/event';
import App from '../../src/App.svelte';
import { preferences } from '../../src/lib/preferences';
import '../../src/foundation.css';

const graphs = new Map(['A', 'B'].map(id => [id, { enabled: false, habits: [], events: [], snoozes: new Map() }]));
let current = 'A', session, serial = 0, picked = 'B', hold = false, release, failRead = false, destroyed = false;
let holdTime = false, releaseTime;
let loseHabitReply = false, failReminder = false, failSnooze = false;
let stored = { language: 'en', calendar: 'gregorian', search_mode: 'original', theme: 'light', habit_timezone: null };
const page = () => ({ id: `page-${current}`, title: `Page ${current}`, journal_date: '2026-11-05' });
const entry = () => ({ path: `/${current}.sqlite3`, graph_id: current });
const registry = () => ({ remember: true, reopen: true, entries: [entry()], warning: false });
const calls = [];
const scenario = new URLSearchParams(location.search);
const snoozeFixture = scenario.get('snooze') === '1';
const nativeFixture = scenario.get('native-notifications') === '1';
let nativeFocused = true, nativeAvailable = true, beforeNativeDispatch;
const nativeAttempts = [];
const nativeClaims = new Map();
const due = (g, h, now) => h.definition.schedule.anchor <= now && !g.events.some(e => e.habit_id === h.id && !e.voided);
const reminder = (g, h, now) => {
  const s = g.snoozes.get(h.id);
  return { generation: s?.generation ?? 0, snoozed_until: s?.until > now ? s.until : null };
};
const nativeEligible = (g, h, now) => h.definition.kind === 'positive' && !h.definition.archived
  && h.definition.native_notifications && due(g, h, now) && !reminder(g, h, now).snoozed_until
  && !nativeClaims.get(g)?.has(h.id);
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
    case 'graph_activate': current = args.ticket; session = nativeFixture ? crypto.randomUUID() : `session-${++serial}`; return { ...entry(), token: session, pages: [page()] };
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
      if (r.op === 'native_reminders' || r.op === 'active_reminders') {
        if (failReminder) throw new Error('fixture reminder read failure');
        const candidates = g.habits.filter(h => !r.after || h.id > r.after).sort((a,b) => a.id < b.id ? -1 : 1);
        const batch = candidates.slice(0, 90);
        const active = batch.filter(h => h.definition.kind === 'positive' && !h.definition.archived);
        const active_count = active.filter(h => due(g, h, r.now) && !reminder(g, h, r.now).snoozed_until).length;
        const transitions = active.flatMap(h => [h.definition.schedule.anchor, reminder(g, h, r.now).snoozed_until]).filter(at => at > r.now);
        return { type: r.op, data: { active_count, next_transition: transitions.length ? Math.min(...transitions) : null, after: batch.at(-1)?.id ?? r.after, exhausted: batch.length === candidates.length,
          ...(r.op === 'native_reminders' ? { has_opportunities: nativeFixture && batch.some(h => nativeEligible(g, h, r.now)) } : {}) } };
      }
      if (r.op === 'dispatch_native' && nativeFixture) {
        assert(Object.keys(r).sort().join() === 'grouped,op' && typeof r.grouped === 'boolean', 'dispatch IPC must not accept IDs, names, times or notification content');
        beforeNativeDispatch?.(); beforeNativeDispatch = undefined;
        const ids = [];
        const unfocused = stored.habit_notification_policy === 'unfocused';
        let data;
        if (nativeFocused && unfocused) data = 'deferred';
        else if (!nativeAvailable) data = 'unavailable';
        else {
          const now = Math.floor(Date.now() / 1000);
          if (!nativeClaims.has(g)) nativeClaims.set(g, new Set());
          for (const h of g.habits.filter(h => nativeEligible(g, h, now))) {
            nativeClaims.get(g).add(h.id); ids.push(h.id);
          }
          data = ids.length ? 'queued' : 'ineligible';
        }
        const grouped = r.grouped || unfocused || ids.length > 1;
        nativeAttempts.push({ data, ids, grouped, names: data === 'queued' && !grouped && stored.habit_notification_names === true });
        return { type:'native_dispatch', data };
      }
      if (r.op === 'query') {
        globalThis.__scanProbe?.('ipc.query', { graph: current, session });
        if (failRead) throw new Error('fixture read failure');
        // Wiring fixture only: production membership/recurrence is Rust-owned.
        const candidates = g.habits.filter(h => !r.after || h.id > r.after).sort((a,b) => a.id < b.id ? -1 : 1);
        const statuses = [], matches = []; let examined = 0;
        for (const h of candidates.slice(0,90)) {
          examined++;
          if (!!h.definition.archived !== (r.filter === 'archived')) continue;
          const positive = h.definition.kind === 'positive' ? { due: due(g, h, r.now), occurrence:h.definition.schedule.anchor,next_occurrence: snoozeFixture ? h.definition.schedule.anchor + 86400 : Math.max(h.definition.schedule.anchor, r.now + 86400) } : null;
          if (r.filter === 'due' && positive && !positive.due) continue;
          matches.push(h); statuses.push({ habit_id:h.id,positive,negative:null, ...(positive?.due && !h.definition.archived ? { reminder: reminder(g, h, r.now) } : {}) });
          if (matches.length === r.limit) break;
        }
        return { type:'page',data:structuredClone({ habits:matches,statuses,examined,after:candidates[examined-1]?.id ?? r.after,exhausted:examined === candidates.length }) };
      }
      if (r.op === 'get') return { type: 'habit', data: structuredClone(g.habits.find(h => h.id === r.id)) };
      if (r.op === 'status') return { type: 'status', data: { habit_id: r.id, positive: { due: !g.events.some(e => e.habit_id === r.id && !e.voided), occurrence: 1700000000, next_occurrence: 1900000000 }, negative: null } };
      if (r.op === 'events') return { type: 'events', data: structuredClone(g.events.filter(e => e.habit_id === r.habit_id)) };
      if (r.op === 'snooze_preview') {
        const h = g.habits.find(h => h.id === r.guard.habit_id);
        const now = Math.floor(Date.now() / 1000);
        const converted = r.choice.kind === 'until' ? timeResponse({ timezone: h.definition.schedule.timezone, input: { kind:'civil', local:r.choice.local } }).data : null;
        const requested_until = converted?.instant ?? now + r.choice.seconds;
        if (!(requested_until > now)) throw new Error('fixture deadline must be in the future');
        const effective_until = h.definition.schedule.mode === 'after_completion' ? requested_until : Math.min(requested_until, h.definition.schedule.anchor + 86400);
        return { type:'snooze_preview', data:{ requested_until,effective_until,resolution:converted?.resolution ?? 'exact' } };
      }
      const execute = () => {
        if (r.op === 'snooze') {
          if (failSnooze) { failSnooze = false; throw new Error('fixture Snooze write failed before commit'); }
          const old = g.snoozes.get(r.guard.habit_id);
          if (old?.lastId === r.id) return { type:'snooze', data:{ generation:old.generation } };
          if (r.guard.generation !== (old?.generation ?? 0)) throw new Error('fixture generation conflict');
          const generation = r.guard.generation + 1;
          g.snoozes.set(r.guard.habit_id, { generation, until:r.preview?.effective_until ?? null, lastId:r.id });
          return { type:'snooze', data:{ generation } };
        }
        if (r.op === 'create') {
          let h = g.habits.find(h => h.id === r.input.id);
          if (!h) { h = { ...structuredClone(r.input), revision: 1 }; g.habits.push(h); }
          return { type: 'habit', data: structuredClone(h) };
        }
        if (r.op === 'record') {
          let event = g.events.find(e => e.id === r.input.id);
          if (!event) {
            event = { ...r.input, revision: 1, voided: false, recorded_at: r.input.occurred_at }; g.events.unshift(event);
            if (g.snoozes.has(event.habit_id)) g.snoozes.set(event.habit_id, { generation:g.snoozes.get(event.habit_id).generation + 1, until:null });
          }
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
      if (loseHabitReply) { loseHabitReply = false; execute(); throw new Error('fixture lost mutation reply after commit'); }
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

const mark = async name => {
  window.__stage = name;
  window.__capture = name;
  await until(() => window.__capture === null);
};
if (nativeFixture) {
  const { verifyNativeNotifications } = await import('./habits_native_notifications.mjs');
  await verifyNativeNotifications({ mountApp: () => mount(App, { target:document.getElementById('app') ?? document.body }), unmount, graphs, calls, switchTo, nav, click, until, settle, button, dialog, input, mark, nativeAttempts,
    getStored: () => stored, getSession: () => session, setFocused: value => { nativeFocused = value; }, setAvailable: value => { nativeAvailable = value; }, interceptDispatch: action => { beforeNativeDispatch = action; } });
} else if (snoozeFixture) {
  const { verifySnooze } = await import('./habits_snooze.mjs');
  await verifySnooze({ mountApp: () => mount(App, { target: document.body }), unmount, graphs, calls, switchTo, habitCheckbox, nav, click, until, settle,
    button, dialog, mark, loseReply: () => { loseHabitReply = true; }, failWrite: () => { failSnooze = true; } });
} else if (scenario.get('reminders') === '1') try {
  const count = () => document.querySelector('.habit-due-count')?.textContent;
  const slot = () => document.querySelector('.habit-due-slot');
  const list = () => document.querySelector('.habits');
  const ready = value => () => count() === value && !document.querySelector('.stale-count') && !document.querySelector('.habit-due-state');
  const seed = (id, name, anchor, kind = 'positive', archived = false) => ({ id, revision: 1, definition: { name, kind, archived, schedule: kind === 'positive' ? { anchor, every: 1, unit: 'days', timezone: 'UTC' } : null } });
  const now = Math.floor(Date.now() / 1000);
  const a = graphs.get('A'), b = graphs.get('B');
  a.enabled = true; b.enabled = true;
  a.habits = [seed('001','Read a few pages',now-60), seed('002','Take an evening walk',now-60), seed('003','Future habit',now+600), seed('004','Archived habit',0,'positive',true), seed('005','Negative habit',0,'negative')];
  b.habits = [seed('001','Only in graph B',now-60)];
  window.__stage = 'journal-reminder';
  const app = mount(App, { target: document.body });
  await until(() => ready('2')() && !!document.querySelector('#page-heading'));
  const geometry = slot().getBoundingClientRect().width;
  assert(!list() && /2 active/.test(nav().title), 'count available from Journal');
  await mark('01-journal-due');
  nav().click(); await until(() => list()?.querySelector('.name'));
  assert(!list().textContent.includes('Future habit') && list().textContent.includes('Read a few pages'), 'existing Due view');
  await mark('02-habits-due');
  await click('All active');
  assert(list().textContent.includes('Next occurrence'), 'upcoming state and time');
  nav().click(); await until(() => list()?.querySelector('[aria-pressed=true]')?.textContent === 'Due and negative' && !list().textContent.includes('Future habit'));
  const submitCompletion = async () => {
    button('Complete', list()).click();
    await until(() => dialog().open && dialog().querySelector('.preview'));
    await until(() => !button('Save event', dialog()).disabled);
    button('Save event', dialog()).click();
  };
  window.__stage = 'acknowledgement';
  hold = true; await submitCompletion(); await until(() => !!release);
  assert(count()?.includes('2') && nav().title.includes('unconfirmed'), 'pending write cannot reduce count');
  hold = false; release(); release = undefined;
  await until(() => ready('1')() && !dialog().open && list()?.querySelectorAll('.due').length === 1);
  await mark('03-after-completion');
  loseHabitReply = true; await submitCompletion();
  await until(() => !!dialog().querySelector('.uncertain'));
  assert(count()?.includes('1') && a.events.length === 2, 'lost reply must not optimistically clear the badge');
  await click('Retry same mutation', dialog());
  await until(() => ready(undefined)() && !dialog().open);
  assert(a.events.length === 2 && slot().getBoundingClientRect().width === geometry, 'zero hides badge without moving its slot or replaying a write');
  await mark('04-zero-due');
  window.__stage = 'event-correction-and-archive';
  await click('All active'); await click('Read a few pages'); await until(() => dialog().querySelector('.detail'));
  await click('Void'); await until(ready('1'));
  await click('Archive'); await until(ready(undefined));
  await click('Unarchive'); await until(ready('1'));
  await click('Restore'); await until(ready(undefined));
  await click('Cancel', dialog()); await until(() => !dialog().open);
  window.__stage = 'graph-scope';
  await switchTo('B'); await until(ready('1'));
  const realNow = Date.now;
  failReminder = true; Date.now = () => realNow() + 61_000; window.dispatchEvent(new Event('focus'));
  await until(() => /unavailable/.test(nav()?.title));
  assert(count()?.includes('1'), 'failure retains last total as stale');
  failReminder = false; Date.now = realNow; window.dispatchEvent(new Event('focus'));
  await until(ready('1'));
  preferences.set({ ...stored, language: 'fa', calendar: 'jalali', theme: 'dark' }); await settle();
  assert(document.documentElement.dir === 'rtl' && ready('۱')() && document.documentElement.scrollWidth <= innerWidth, 'RTL/dark badge');
  await mark('05-persian-rtl-dark');
  preferences.set(stored); await settle(); await click('Settings');
  habitCheckbox().click(); await until(() => !nav());
  habitCheckbox().click(); await until(ready('1'));
  document.querySelector('.settings-header button').click(); await settle();
  await switchTo('A'); await until(ready(undefined));
  await unmount(app);
  window.__result = { ok: true, suite: 'habits reminders', width: innerWidth, checks: ['Journal badge', 'Due and upcoming', 'active-view Due shortcut', 'pending/acknowledged completion', 'lost-reply retry and zero geometry', 'correction and archive refresh', 'failure retains stale count', 'graph isolation', 'RTL dark', 'disable/re-enable'] };
} catch (error) { window.__result = { error: String(error), stack: error.stack, stage: window.__stage }; }
else if (scenario.get('initialScan') === '1') {
  const { verifyInitialScan } = await import('./habits_initial_scan.mjs');
  await verifyInitialScan({ mountApp: () => mount(App, { target: document.body }), calls, graphs, switchTo, habitCheckbox, nav, click, until, settle });
} else try {
  window.__stage = 'startup-enable';
  const app = mount(App, { target: document.body });
  await until(() => habitCheckbox() && !habitCheckbox().disabled);
  assert(!nav(), 'disabled navigation');
  await click('Settings'); habitCheckbox().click(); await until(nav); document.querySelector('.settings-header button').click(); await settle();
  // Normal locked navigation must attempt the initial read without Refresh.
  failRead = true; nav().click(); await until(() => document.querySelector('.habits [role="alert"]'));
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
  await switchTo('B'); assert(!nav(), 'B inherited enablement'); await switchTo('A'); await until(nav); nav().click(); await until(() => document.querySelector('.habits')?.textContent.includes('No smoking'));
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
