import test from 'node:test';
import assert from 'node:assert/strict';
import { InsightsController, insightAvailability, insightFormatters } from '../../src/lib/habits/insights.ts';
import { analyticsDateIssue, customAnalyticsPeriod } from '../../src/lib/habits/analytics-dates.ts';
import { HabitsController } from '../../src/lib/habits/controller.ts';

const complete = (kind, data) => ({ kind, result: { state: 'complete', data } });
const row = (id, analytics = complete('negative', { lapses_in_range: 0, last_lapse: { status: 'no_lapse_recorded' } })) => ({ habit_id: id, name: id, archived: false, analytics });
const page = (items = [], after = null, exhausted = true) => ({ type: 'insights', data: { items, after, exhausted } });
const settle = async () => { await Promise.resolve(); await Promise.resolve(); };
function harness() {
  const calls = [], outcomes = [], changes = [];
  let now = 123;
  const controller = new InsightsController({ request(request) {
    calls.push(request);
    return new Promise((resolve, reject) => outcomes.push({ resolve, reject }));
  } }, snapshot => changes.push(snapshot), () => now);
  return { controller, calls, changes, clock(value) { now = value; },
    async resolve(response) { outcomes.shift().resolve(response); await settle(); },
    async reject() { outcomes.shift().reject(new Error('synthetic read failure')); await settle(); } };
}

test('Insights is lazy, defaults to rolling 30, and replace-pages preserve period and instant', async () => {
  const { controller: c, calls, clock, resolve } = harness();
  c.refresh(); c.next(); c.retry();
  assert.deepEqual(calls, []);
  c.setActive(true);
  assert.equal(c.snapshot.loading, true);
  const first = { op: 'insights', after: null, period: { kind: 'rolling_30' }, now: 123 };
  assert.deepEqual(calls, [first]);
  await resolve(page(Array.from({ length: 8 }, (_, i) => row(`id-${i}`)), 'id-7', false));
  assert.equal(c.snapshot.page.items.length, 8);
  clock(456);
  c.next(); c.next();
  assert.equal(calls.length, 2);
  assert.deepEqual(calls[1], { ...first, after: 'id-7' });
  await resolve(page([row('id-8')], 'id-8'));
  assert.deepEqual(c.snapshot.page.items.map(x => x.habit_id), ['id-8']);
  assert.equal(c.snapshot.pageNumber, 2);
  c.next(); assert.equal(calls.length, 2);
  c.refresh(); assert.deepEqual(calls[2], { ...first, now: 456 });
});

test('rapid period changes serialize physical reads and discard stale success and failure', async () => {
  const { controller: c, calls, changes, resolve, reject } = harness();
  c.setActive(true);
  c.select({ kind: 'rolling_7' }); c.select({ kind: 'rolling_90' });
  assert.equal(calls.length, 1);
  await resolve(page([row('stale')], 'stale'));
  assert.equal(c.snapshot.page, null);
  assert.equal(calls[1].period.kind, 'rolling_90');
  c.select({ kind: 'rolling_year' });
  await reject();
  assert.equal(c.snapshot.failed, false);
  assert.equal(calls[2].period.kind, 'rolling_year');
  const custom = { kind: 'custom', start: '2024-03-20', end: '2024-03-21' };
  c.select(custom); await resolve(page());
  assert.deepEqual(calls[3].period, custom);
  c.select({ ...custom }); await resolve(page());
  assert.equal(calls.length, 4);
  assert.equal(c.snapshot.page.items.length, 0);
  assert.equal(changes.some(x => x.failed || x.page?.items.some(item => item.habit_id === 'stale')), false);
});

test('leaving, disabling and disposing never expose a revoked lease response', async () => {
  const { controller: c, calls, changes, resolve, reject } = harness();
  c.setActive(true); c.setActive(false);
  await resolve(page([row('offscreen')], 'offscreen'));
  c.refresh(); assert.equal(calls.length, 1); assert.equal(c.snapshot.page, null);
  c.setActive(true); c.setActive(false); c.setActive(true);
  await reject(); assert.equal(calls.length, 3); assert.equal(c.snapshot.failed, false);
  c.dispose(); const before = changes.length;
  await resolve(page([row('other graph')], 'other graph'));
  assert.equal(changes.length, before); assert.equal(c.snapshot.page, null);
  const next = harness(); next.controller.setActive(true);
  assert.equal(next.calls[0].after, null); assert.equal(next.calls[0].period.kind, 'rolling_30');
});

test('pages fail closed; Retry preserves failed cursor and work-limit retry is explicit', async () => {
  const { controller: c, calls, clock, resolve, reject } = harness();
  c.setActive(true);
  await resolve(page([row('first')], 'first', false));
  c.next(); await reject();
  assert.equal(c.snapshot.failed, true); assert.equal(c.snapshot.page.items[0].habit_id, 'first');
  c.next(); assert.equal(calls.length, 2);
  clock(456); c.retry(); assert.deepEqual(calls[2], calls[1]);
  await resolve(page([], 'first', false)); // repeated cursor is not a confirmed page
  assert.equal(c.snapshot.failed, true); assert.equal(c.snapshot.pageNumber, 1);
  c.retry();
  const incomplete = row('next', { kind: 'positive', result: { state: 'incomplete', reason: 'work_limit' } });
  await resolve(page([incomplete], 'next'));
  assert.equal(insightAvailability(incomplete), 'incomplete');
  assert.equal(c.snapshot.failed, false); assert.equal(calls.length, 4);
  c.retry(); assert.deepEqual(calls[4], { ...calls[0], now: 456 });
});

test('acknowledged mutations can refresh Insights without a redundant list scan', async () => {
  const calls = [];
  const list = new HabitsController({ request: async input => {
    calls.push(input.op);
    return { type: 'habit', data: { id: 'changed' } };
  } });
  const { controller: c, calls: reads, clock, resolve } = harness();
  c.setActive(true); await resolve(page([row('before')], 'before', false)); c.next();
  assert.equal(await list.mutate({ op: 'create', input: { id: 'changed' } }, false), true);
  assert.deepEqual(calls, ['create']);
  clock(456); c.refresh(); // The view only does this after `mutate` acknowledges.
  await resolve(page([row('ignored continuation')], 'ignored continuation'));
  assert.equal(c.snapshot.page, null); assert.equal(reads[2].after, null); assert.equal(reads[2].now, 456);
  await resolve(page([row('changed')], 'changed'));
  assert.equal(c.snapshot.page.items[0].habit_id, 'changed');
});

test('picker validates civil order, bounds and calendar conversion without zoned instants', () => {
  const dates = (start, end) => analyticsDateIssue({ kind: 'custom', start, end });
  assert.equal(dates('2024-01-02', '2024-01-01'), 'order');
  assert.equal(dates('2020-01-01', '2030-01-08'), 'range');
  assert.equal(dates('2020-01-01', '2030-01-07'), null);
  assert.equal(dates('0000-01-01', '0001-01-01'), 'range');
  assert.equal(dates('9999-12-31', '9999-12-31'), 'range');
  assert.equal(dates('9999-12-30', '9999-12-30'), null);
  const converted = customAnalyticsPeriod({ year: 1403, month: 1, day: 1 }, { year: 1403, month: 1, day: 1 }, 'jalali');
  assert.deepEqual(converted, { kind: 'custom', start: '2024-03-20', end: '2024-03-20' });
  assert.equal(analyticsDateIssue(converted), null);
});

test('availability preserves zero results, and locale formatters present durations without changing metrics', () => {
  assert.equal(insightAvailability(row('none')), 'no_activity');
  assert.equal(insightAvailability(row('none', complete('positive', { fixed: null, after_completion: null }))), 'ineligible');
  assert.equal(insightAvailability(row('fixed', complete('positive', { fixed: { completed: 0, missed: 1 } }))), 'available');
  assert.equal(insightAvailability(row('cycles', complete('positive', { after_completion: { completed_cycles: 1, on_time_streak: 0 } }))), 'available');
  const en = insightFormatters('en'), fa = insightFormatters('fa');
  assert.equal(en.number(0), '0'); assert.equal(en.percent(0.625), '62.5%');
  assert.equal(en.duration(0), '0 seconds'); assert.equal(en.duration(183600), '2 days, 3 hours');
  assert.match(fa.duration(183600), /۲ روز.*۳ ساعت/); assert.match(fa.percent(0), /۰.*٪/);
});
