import test from 'node:test';
import assert from 'node:assert/strict';
import { ACTIVITY_PAGE, calendarPage, IndividualAnalytics } from '../../src/lib/habits/individual-analytics.ts';
import { InsightsController } from '../../src/lib/habits/insights.ts';
import { TimelinessEditor } from '../../src/lib/habits/timeliness.ts';
import { HabitsController } from '../../src/lib/habits/controller.ts';
import { definitionInput } from '../../src/lib/habits/forms.ts';

const turn = () => new Promise(resolve => setImmediate(resolve));
const seven = { kind:'rolling_7' };
const thirty = { kind:'rolling_30' };

test('detail requests coalesce and discard old period, habit, and view replies', async () => {
  const reads = [], replies = [], views = [];
  const api = { request(r) { reads.push(r); return new Promise(resolve => replies.push(resolve)); } };
  const detail = new IndividualAnalytics(api, state => views.push(state));
  const a = { id:'a', kind:'positive' }, b = { id:'b', kind:'negative' };
  detail.load(a, thirty, 100); detail.load(a, seven, 101); detail.load(b, seven, 102);
  assert.deepEqual(reads, [{ op:'positive_analytics', id:'a', period:thirty, now:100 }]);
  replies.shift()({ type:'positive_analytics', data:{ state:'complete', data:{ habit_id:'a' } } }); await turn();
  assert.deepEqual(reads[1], { op:'negative_analytics', id:'b', period:seven, now:102 });
  assert.ok(views.every(v => v.state === 'loading'));
  detail.cancel(); replies.shift()({ type:'negative_analytics', data:{ state:'incomplete', reason:'work_limit' } }); await turn();
  assert.ok(views.every(v => v.state === 'loading'));
  detail.load(b, seven, 103);
  replies.shift()({ type:'negative_analytics', data:{ state:'incomplete', reason:'work_limit' } }); await turn();
  assert.deepEqual(views.at(-1), { state:'incomplete' });
});

test('missing and crossed detail identities never render metrics', async () => {
  const views = [];
  let response = { type:'positive_analytics', data:{ state:'complete', data:{ habit_id:'other' } } };
  const detail = new IndividualAnalytics({ async request() { if (!response) throw { code:'not_found', message:'Record missing' }; return response; } }, state => views.push(state));
  detail.load({ id:'id', kind:'positive' }, seven); await turn();
  assert.equal(views.at(-1).state, 'error'); response = undefined;
  detail.load({ id:'id', kind:'positive' }, seven); await turn();
  assert.equal(views.at(-1).state, 'unavailable');
});

test('overview resumes its page after detail and preserves a changed detail period on its first page', async () => {
  const calls = [];
  const model = new InsightsController({ async request(request) {
    calls.push(request);
    return { type:'insights', data:{ after:request.after ? 'b' : 'a', exhausted:!!request.after, items:[] } };
  } }, () => {}, () => calls.length + 1);
  model.setActive(true); await turn(); model.next(); await turn();
  model.suspendForDetail(); assert.equal(calls.length, 2); assert.equal(model.snapshot.page, null);
  model.setActive(true); await turn(); assert.equal(calls[2].after, 'a'); assert.equal(model.snapshot.pageNumber, 2);
  model.suspendForDetail(); model.select(seven); assert.equal(calls.length, 3);
  model.setActive(true); await turn(); assert.equal(calls[3].after, null); assert.equal(calls[3].period, seven);
});

test('civil labels page through the whole allowed range without rendering all dates or skipping DST days', () => {
  const start = '2024-03-01', end = '2034-03-07';
  const days = [];
  let cursor = start;
  while (cursor) {
    const page = calendarPage(cursor, end);
    assert.ok(page.days.length <= ACTIVITY_PAGE);
    days.push(...page.days); cursor = page.next;
  }
  assert.equal(days[0], start); assert.equal(days.at(-1), end);
  assert.equal(new Set(days).size, days.length);
  assert.deepEqual(days.slice(8, 12), ['2024-03-09', '2024-03-10', '2024-03-11', '2024-03-12']);
});

function timing({ eligible = true, event_revision = 0 } = {}) {
  let value = { event_id:'evt', event_revision, eligible, revision:0, answer:'unknown' };
  let fault;
  const calls = [], acknowledged = [];
  const editor = new TimelinessEditor({ async request(request) {
    calls.push(request);
    if (request.op === 'timeliness') return { type:'timeliness', data:{ ...value } };
    const input = request.input;
    assert.equal(input.expected_event_revision, value.event_revision);
    assert.equal(input.expected_revision, value.revision);
    if (fault === 'conflict') throw new Error('Conflict');
    value = { ...value, answer:input.answer, revision:value.revision + 1 };
    if (fault === 'lost') throw new Error('Lost receipt');
    return { type:'set_timeliness', data:{ event_id:value.event_id, revision:value.revision, answer:value.answer } };
  } }, { id:'evt', revision:0 }, () => {}, () => acknowledged.push(true));
  return { editor, calls, acknowledged, fault: mode => fault = mode };
}

test('answers guard both revisions, distinguish explicit Unknown, and prevent retry of an uncertain write', async () => {
  const { editor, calls, fault, acknowledged } = timing();
  await editor.read(); assert.equal(editor.snapshot.value.revision, 0);
  await editor.save('on_time'); assert.equal(editor.snapshot.value.answer, 'on_time');
  await editor.save('unknown'); assert.deepEqual([editor.snapshot.value.answer, editor.snapshot.value.revision], ['unknown', 2]);
  fault('lost'); await editor.save('late');
  assert.deepEqual([editor.snapshot.state, editor.snapshot.value.answer, editor.snapshot.attemptedAnswer], ['unconfirmed', 'unknown', 'late']);
  await editor.save('on_time'); assert.equal(calls.length, 4);
  await editor.read(); assert.deepEqual([editor.snapshot.value.answer, editor.snapshot.value.revision], ['late', 3]);
  fault('conflict'); await editor.save('on_time');
  assert.deepEqual([editor.snapshot.state, editor.snapshot.value.answer, editor.snapshot.attemptedAnswer], ['unconfirmed', 'late', 'on_time']);
  await editor.read(); assert.equal(editor.snapshot.value.revision, 3);
  assert.equal(acknowledged.length, 2);
});

test('skip/dispose, ineligible completion, and stale event revision never send an answer', async () => {
  for (const options of [{}, { eligible:false }, { event_revision:1 }]) {
    const { editor, calls } = timing(options);
    await editor.read();
    if (options.event_revision) assert.equal(editor.snapshot.state, 'changed');
    if (!Object.keys(options).length) editor.dispose();
    await editor.save('on_time'); assert.deepEqual(calls, [{ op:'timeliness', event_id:'evt' }]);
  }
});

test('failed completion has no prompt receipt; retry requires matching acknowledged completion', async () => {
  let fail = true;
  const event = { id:'evt', kind:'completion', habit_id:'habit', revision:0, voided:false };
  const model = new HabitsController({ async request() {
    if (fail) throw new Error('uncertain');
    return { type:'event', data:event };
  } });
  const receipts = [], receive = value => receipts.push(value);
  const request = { op:'record', input:{ id:event.id, kind:'completion', habit_id:event.habit_id } };
  assert.equal(await model.mutate(request, false, receive), false); assert.deepEqual(receipts, []);
  fail = false; assert.equal(await model.mutate(undefined, false, receive), true); assert.deepEqual(receipts, [event]);
  await model.mutate({ op:'correct', event_id:event.id }, false, receive); assert.deepEqual(receipts, [event]);
});

test('an explicit due clock accepts local digits and never derives from a recurrence anchor', () => {
  const draft = { name:'Habit', kind:'positive', anchor:'2024-03-01T09:00:00Z', every:1, unit:'days', mode:'fixed', zone:'UTC', native_notifications:false, dueClock:'' };
  const plain = definitionInput(draft, null);
  const explicit = definitionInput({ ...draft, dueClock:'۰۸:۴۵' }, null);
  assert.equal(plain.due_clock, undefined); assert.equal(explicit.due_clock, '08:45:00');
  assert.deepEqual(explicit.schedule, plain.schedule);
  assert.equal(definitionInput(draft, { definition:explicit }).due_clock, undefined);
  assert.throws(() => definitionInput({ ...draft, dueClock:'24:01' }, null));
});
