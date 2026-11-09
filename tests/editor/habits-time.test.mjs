import test from 'node:test';
import assert from 'node:assert/strict';
import { civilFields, civilInput, instantInput, parseInstant } from '../../src/lib/habits/time.ts';
import { TimestampController } from '../../src/lib/habits/timestamp.ts';
import { definitionInput, eventInput } from '../../src/lib/habits/forms.ts';

// Deterministic protocol fixtures, NOT a substitute for the Jiff Rust tests.
const instant = text => Date.parse(text) / 1000;
const foldLater = instant('2024-11-03T06:30:17Z');
const flush = async () => { for (let i = 0; i < 15; i++) await Promise.resolve(); };
const gate = () => { let resolve, reject; const promise = new Promise((a,b) => { resolve = a; reject = b; }); return { promise, resolve, reject }; };
function conversion(r) {
  if (!['UTC', 'Asia/Tehran', 'America/New_York'].includes(r.timezone)) throw new Error('unavailable zone');
  let at, resolution = 'exact';
  if (r.input.kind === 'instant') at = r.input.instant;
  else if (r.timezone === 'America/New_York') {
    if (r.input.local === '2024-11-03T01:30:17') { at = foldLater - 3600; resolution = 'fold'; }
    else if (r.input.local === '2024-03-10T02:30:17') { at = instant('2024-03-10T07:30:17Z'); resolution = 'gap'; }
    else throw new Error('unconfigured civil fixture');
  } else at = parseInstant(r.input.local + (r.timezone === 'UTC' ? 'Z' : '+03:30'));
  const parts = new Intl.DateTimeFormat('en-CA-u-ca-gregory-nu-latn', { timeZone: r.timezone, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23' }).formatToParts(at * 1000);
  const part = key => parts.find(p => p.type === key).value;
  return { type: 'time', data: { instant: at, timezone: r.timezone, local: `${part('year').padStart(4,'0')}-${part('month')}-${part('day')}T${part('hour')}:${part('minute')}:${part('second')}`, resolution } };
}
function setup(value = '2026-03-21T05:30:23Z', request) {
  const calls = [], accepted = [];
  const c = new TimestampController({ request: async r => { calls.push(structuredClone(r)); return request ? request(r) : conversion(r); } }, value, () => {}, value => accepted.push(value));
  return { c, calls, accepted };
}

test('ordinary Gregorian/Jalali entry reuses calendar authority and Persian/Arabic digits with second precision', () => {
  assert.equal(civilInput({ year: '۱۴۰۵', month: '۰۱', day: '٠١', clock: '۰۹:۳۰:۲۳' }, 'jalali'), '2026-03-21T09:30:23');
  assert.deepEqual(civilFields('2026-03-21T09:30:23', 'jalali'), { year: '1405', month: '1', day: '1', clock: '09:30:23' });
  assert.equal(civilInput({ year: '2026', month: '3', day: '21', clock: '09:30' }, 'gregorian'), '2026-03-21T09:30:00');
  for (const [date, calendar] of [
    [{ year:'2026',month:'2',day:'30',clock:'12:00' }, 'gregorian'],
    [{ year:'1404',month:'12',day:'30',clock:'12:00' }, 'jalali'],
    [{ year:'2026',month:'1',day:'1',clock:'24:00' }, 'gregorian'],
    [{ year:'2026',month:'1',day:'1',clock:'12:00:60' }, 'gregorian'],
  ]) assert.throws(() => civilInput(date, calendar));
});

test('machine zone is irrelevant; normal/Advanced/calendar/zone-only changes preserve exact later-fold anchor', async t => {
  const previousZone = process.env.TZ;
  process.env.TZ = 'Pacific/Auckland';
  t.after(() => { if (previousZone === undefined) delete process.env.TZ; else process.env.TZ = previousZone; });
  const { c, calls } = setup(instantInput(foldLater));
  c.configure('America/New_York', 'gregorian'); await flush();
  assert.equal(c.fields.clock, '01:30:17'); assert.equal(c.ready, true);
  assert.equal(c.setAdvanced(true), true); assert.equal(parseInstant(c.advancedText), foldLater);
  assert.equal(c.setAdvanced(false), true);
  c.configure('America/New_York', 'jalali'); await flush();
  c.configure('Asia/Tehran', 'gregorian'); await flush();
  assert.equal(parseInstant(c.value), foldLater); assert.equal(c.fields.clock, '10:00:17');
  assert.ok(calls.every(r => r.input.kind === 'instant'));
  const original = { id: 'habit', revision: 3, definition: { name: 'Fold', kind:'positive', schedule: { anchor:foldLater,every:1,unit:'days',mode:'fixed',timezone:'America/New_York' } } };
  const saved = definitionInput({ name:'Fold',kind:'positive',anchor:c.value,every:1,unit:'days',mode:'fixed',zone:'Asia/Tehran' }, original);
  assert.equal(saved.schedule.anchor, foldLater); c.dispose();
});

test('deliberate normal edits request civil resolution; fold/gap notices use authoritative actual time', async () => {
  const { c, calls } = setup(instantInput(foldLater)); c.configure('America/New_York','gregorian'); await flush();
  c.edit('clock','01:30:17'); assert.equal(c.ready, false); c.refresh(); await flush();
  assert.equal(c.result.resolution, 'fold'); assert.equal(parseInstant(c.value), foldLater - 3600);
  for (const [key,value] of Object.entries({ year:'2024',month:'3',day:'10',clock:'02:30:17' })) c.edit(key,value);
  c.refresh(); await flush(); assert.equal(c.result.resolution,'gap'); assert.equal(c.fields.clock,'03:30:17');
  assert.deepEqual(calls.at(-1).input, { kind:'civil',local:'2024-03-10T02:30:17' }); c.dispose();
});

test('Advanced explicit offsets preserve either fold side; switching back does not re-resolve', async () => {
  const { c, calls } = setup(instantInput(foldLater)); c.configure('America/New_York','gregorian'); await flush();
  c.setAdvanced(true); c.editAdvanced('2024-11-03T01:30:17-04:00'); c.refresh(); await flush();
  assert.equal(parseInstant(c.value),foldLater - 3600); c.setAdvanced(false); c.setAdvanced(true);
  c.editAdvanced('2024-11-03T01:30:17-05:00'); c.refresh(); await flush(); c.setAdvanced(false);
  assert.equal(parseInstant(c.value),foldLater); assert.ok(calls.every(r => r.input.kind === 'instant')); c.dispose();
});

test('invalid/unavailable conversions retain input and fail closed, including mode switching', async () => {
  const { c } = setup(); c.configure('UTC','gregorian'); await flush();
  c.edit('day','32'); c.refresh(); await flush(); assert.equal(c.ready,false); assert.equal(c.fields.day,'32');
  assert.equal(c.setAdvanced(true),false); assert.equal(c.fields.day,'32');
  c.edit('day','21'); c.configure('bad/zone','gregorian'); await flush();
  assert.equal(c.ready,false); assert.match(c.error,/timezone/); assert.equal(c.fields.day,'21');
  c.configure('UTC','gregorian'); await flush(); assert.equal(c.ready,true); c.dispose();
});

test('stale conversion, form/graph disposal and coalesced zone changes cannot replace newer input', async () => {
  const gates = [];
  const { c, calls, accepted } = setup(undefined, r => { const g = gate(); gates.push({ ...g,r }); return g.promise; });
  c.configure('UTC','gregorian'); c.configure('Asia/Tehran','gregorian');
  assert.equal(calls.length,1); gates[0].resolve(conversion(gates[0].r)); await flush();
  assert.equal(accepted.length,0); assert.equal(calls.length,2); assert.equal(c.ready,false);
  c.edit('clock','11:22:33'); c.dispose(); gates[1].resolve(conversion(gates[1].r)); await flush();
  assert.equal(accepted.length,0); assert.equal(c.fields.clock,'11:22:33');
  const second = setup(); second.c.configure('UTC','gregorian'); await flush(); assert.equal(second.c.ready,true); second.c.dispose();
});

test('unsupported Jalali dates remain exact and accessible through Gregorian/Advanced', async () => {
  const original = '1700-01-01T12:34:56Z'; const { c } = setup(original);
  c.configure('UTC','jalali'); await flush(); assert.equal(c.unsupported,true); assert.equal(c.ready,true); assert.equal(c.value,original);
  c.setAdvanced(true); assert.equal(c.advancedText,original); c.setAdvanced(false);
  c.configure('UTC','gregorian'); await flush(); assert.equal(c.fields.year,'1700'); assert.equal(c.value,original); c.dispose();
});

test('Now is deliberate, not a timer; composition and invalid calendar changes preserve raw input', async () => {
  const { c, calls } = setup(); c.configure('UTC','gregorian'); await flush();
  c.edit('clock','۰۹:۳۰'); c.refresh(); await flush();
  assert.equal(c.fields.clock,'۰۹:۳۰'); assert.equal(c.value,'2026-03-21T09:30:00Z');
  const beforeComposition = calls.length;
  c.setComposing(true); c.edit('day','۲'); c.configure('Asia/Tehran','jalali');
  assert.equal(c.fields.day,'۲'); assert.equal(calls.length,beforeComposition); assert.equal(c.ready,false);
  c.setComposing(false); c.refresh(); await flush(); assert.equal(c.ready,true);
  const before = Date.now()/1000; c.now(); await flush();
  assert.ok(parseInstant(c.value) >= Math.floor(before)); const value = c.value; await flush(); assert.equal(c.value,value); c.dispose();
});

test('converted events retain future, positive-anchor and half-open confirmation validation', async () => {
  const { c } = setup('2026-01-02T00:00:17Z'); c.configure('Asia/Tehran','jalali'); await flush();
  const negative = { id:'n',revision:0,definition:{name:'Avoid',kind:'negative',schedule:null} };
  const now = parseInstant(c.value);
  assert.throws(() => eventInput(negative,'e','lapse',c.value,'','',now-1), /Future/);
  const confirmed = eventInput(negative,'e','confirmation',c.value,'2026-01-01T00:00:17Z',c.value,now);
  assert.equal(confirmed.period_end,now);
  assert.throws(() => eventInput(negative,'e','confirmation',c.value,c.value,c.value,now), /completed period/);
  const positive = { ...negative,definition:{name:'Practice',kind:'positive',schedule:{anchor:now+1,every:1,unit:'days',timezone:'Asia/Tehran'}} };
  assert.throws(() => eventInput(positive,'e','completion',c.value,'','',now), /first occurrence/); c.dispose();
});
