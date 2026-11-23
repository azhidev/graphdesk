import test from 'node:test';
import assert from 'node:assert/strict';
import { HabitReminders } from '../../src/lib/habits/reminders.ts';
import { HabitsController } from '../../src/lib/habits/controller.ts';

const settled = () => new Promise(resolve => setImmediate(resolve));
const summary = (active_count, next_transition = null, after = null, exhausted = true) => ({ type: 'active_reminders', data: { active_count, next_transition, after, exhausted } });
function fixture(reply, native) {
  let wall = 100_000, mono = 0, serial = 0, timer, view;
  const calls = [];
  const clock = {
    wall: () => wall, monotonic: () => mono,
    schedule(fn, ms) { assert.equal(timer, undefined, 'only one scheduler timer'); assert.ok(ms > 0 && ms <= 300_000); timer = { at: mono + ms, fn, id: ++serial }; return serial; },
    cancel(id) { if (id === timer?.id) timer = undefined; },
  };
  const scheduler = new HabitReminders({ request: async r => { calls.push(r); return reply(r); } }, s => { view = s; }, clock, native);
  return { scheduler, calls, view: () => view, delay: () => timer && timer.at - mono,
    jump: ms => { wall += ms; },
    async tick(ms) { wall += ms; mono += ms; if (timer && mono >= timer.at) { const t = timer; timer = undefined; t.fn(); } await settled(); },
  };
}

test('native catch-up waits for scan exhaustion; focus rechecks the entire pending cohort', async () => {
  const statuses = [];
  let focused = true, completed = false;
  const f = fixture(r => {
    if (r.op === 'dispatch_native') return { type:'native_dispatch', data:focused ? 'deferred' : 'queued' };
    assert.equal(r.op, 'native_reminders');
    const data = r.after ? { active_count:41, after:'b', exhausted:true, has_opportunities:true }
      : { active_count:completed ? 0 : 90, after:'a', exhausted:false, has_opportunities:!completed };
    return { type:'native_reminders', data:{ ...data, next_transition:null } };
  }, status => statuses.push(status));
  await settled(); assert.equal(f.calls.length, 1);
  await f.tick(100);
  assert.deepEqual(f.calls.at(-1), { op:'dispatch_native', grouped:true });
  assert.equal(f.view().count, 131);
  assert.deepEqual(statuses, ['deferred']);
  focused = false; completed = true;
  f.scheduler.recheckNative(); await settled();
  assert.equal(f.calls.at(-1).op, 'native_reminders');
  await f.tick(100);
  assert.deepEqual(f.calls.at(-1), { op:'dispatch_native', grouped:true });
  assert.deepEqual(statuses, ['deferred','queued']);
  assert.equal(f.view().count, 41);
  f.scheduler.dispose();
});

test('obsolete native page cannot dispatch after mutation or revocation', async () => {
  let release;
  const f = fixture(() => new Promise(resolve => { release = resolve; }), () => assert.fail('no native reply expected'));
  f.scheduler.mutation(true); f.scheduler.dispose();
  release({ type:'native_reminders',data:{active_count:1,after:null,exhausted:true,next_transition:null,has_opportunities:true} });
  await settled(); assert.equal(f.calls.length, 1); assert.equal(f.delay(), undefined);
});

test('failure after a page with native eligibility claims nothing', async () => {
  const f = fixture(r => {
    assert.equal(r.op, 'native_reminders');
    if (r.after) throw Error('late failed page');
    return { type:'native_reminders', data:{active_count:90,after:'a',exhausted:false,next_transition:null,has_opportunities:true} };
  }, () => assert.fail('no dispatch from a partial scan'));
  await settled(); await f.tick(100);
  assert.equal(f.calls.length, 2);
  assert.equal(f.view().state, 'failed'); assert.equal(f.view().count, null);
  f.scheduler.dispose();
});

test('reminder pages are paced, share an instant, and never publish a partial total', async () => {
  const f = fixture(r => r.after ? summary(41, 110) : summary(90, 120, 'p', false));
  await settled(); assert.deepEqual(f.view(), { count: null, state: 'loading', timeRevision: 0 });
  await f.tick(99); assert.equal(f.calls.length, 1);
  await f.tick(1); assert.equal(f.view().count, 131); assert.equal(f.delay(), 9900);
  assert.deepEqual(f.calls.map(r => [r.after, r.now]), [[null, 100], ['p', 100]]);
  f.scheduler.dispose(); await f.tick(300_000); assert.equal(f.calls.length, 2); assert.equal(f.delay(), undefined);
});

test('exact deadline, delayed wake, backwards wall jump and long deadlines use one bounded timer', async () => {
  const f = fixture(r => r.now < 105 ? summary(0, 105) : summary(1, 9999999999));
  await settled(); assert.equal(f.view().count, 0); assert.equal(f.delay(), 5000);
  await f.tick(4999); assert.equal(f.calls.length, 1);
  await f.tick(1); assert.deepEqual(f.view(), { count: 1, state: 'ready', timeRevision: 1 });
  assert.equal(f.delay(), 300_000);
  f.jump(-10_000); f.scheduler.wake(); await settled();
  assert.equal(f.view().count, 0); assert.equal(f.calls.at(-1).now, 95);
  f.jump(700_000); f.scheduler.wake(); f.scheduler.wake(); await settled();
  assert.equal(f.calls.length, 4); assert.equal(f.calls.at(-1).now, 795); assert.equal(f.view().count, 1);
  await f.tick(298_000); assert.equal(f.calls.length, 4);
  f.scheduler.dispose();
});

test('snooze acknowledgement suppresses only the reminder; one timer reactivates it without opening Habits', async () => {
  let snoozedUntil = null;
  const f = fixture(r => {
    assert.equal(r.op, 'active_reminders');
    return snoozedUntil > r.now ? summary(0, snoozedUntil) : summary(1);
  });
  await settled(); assert.equal(f.view().count, 1);
  f.scheduler.mutation(true);
  snoozedUntil = 110;
  assert.deepEqual(f.view(), { count:1, state:'unconfirmed', timeRevision:0 });
  await f.tick(1000); assert.equal(f.calls.length, 1);
  f.scheduler.mutation(false); await settled();
  assert.equal(f.view().count, 0); assert.equal(f.delay(), 9000);
  await f.tick(8999); assert.equal(f.view().count, 0);
  await f.tick(1); assert.deepEqual(f.view(), { count:1, state:'ready', timeRevision:1 });
  assert.equal(f.delay(), 300_000);
  f.scheduler.dispose();
});

test('Snooze retry preserves UUID and due status; Cancel is a separate acknowledged request', async () => {
  const writes = [], signals = [];
  let stored = { generation:0, snoozed_until:null }, lose = true;
  const guard = { habit_id:'h', expected_revision:0, occurrence:100, generation:0 };
  const snooze = { op:'snooze', id:'s', guard, choice:{kind:'duration',seconds:900}, preview:{requested_until:1000,effective_until:1000,resolution:'exact'} };
  const model = new HabitsController({ request: async request => {
    if (request.op === 'query') return { type:'page', data:{ habits:[{ id:'h' }], statuses:[{ habit_id:'h', positive:{ due:true }, reminder:stored }], exhausted:true, after:null } };
    assert.equal(request.op, 'snooze');
    if (!writes.some(w => w.id === request.id)) stored = { generation:stored.generation + 1, snoozed_until:request.preview?.effective_until ?? null };
    writes.push(request);
    if (lose) { lose = false; throw new Error('lost response'); }
    return { type:'snooze', data:{ generation:stored.generation } };
  } }, () => {}, pending => signals.push(pending));
  await model.load();
  assert.equal(await model.mutate(snooze), false);
  assert.equal(model.statuses.get('h').reminder.snoozed_until, null);
  assert.equal(await model.mutate(), true);
  assert.deepEqual(writes.slice(0,2), [snooze,snooze]);
  assert.equal(model.statuses.get('h').positive.due, true);
  assert.equal(model.statuses.get('h').reminder.snoozed_until, 1000);
  assert.equal(await model.mutate({ op:'snooze', id:'c', guard:{ ...guard, generation:1 }, choice:null, preview:null }), true);
  assert.equal(model.statuses.get('h').reminder.snoozed_until, null);
  assert.equal(model.statuses.get('h').positive.due, true);
  assert.deepEqual(signals, [true,true,false,true,false]);
});

test('discard expired and replaced scans, ignore revoked replies and retain the last count on failure', async () => {
  let release, phase = 'hold';
  const f = fixture(() => phase === 'hold' ? new Promise(resolve => { release = resolve; }) : phase === 'fail' ? Promise.reject(Error('read')) : summary(1, null));
  await f.tick(10_000); assert.equal(f.view().state, 'failed');
  f.scheduler.wake(); assert.equal(f.calls.length, 1, 'slow IPC is not duplicated');
  phase = 'success'; release(summary(0, 101)); await settled();
  assert.equal(f.view().count, null, 'expired initial sample not published');
  await f.tick(100); assert.equal(f.view().count, 1);
  phase = 'fail'; await f.tick(300_000); assert.equal(f.view().count, 1); assert.equal(f.view().state, 'failed');
  phase = 'hold'; await f.tick(300_000);
  f.scheduler.dispose(); release(summary(9)); await settled();
  assert.equal(f.view().count, 1); assert.equal(f.delay(), undefined);
});

test('pending mutation invalidates an older scan; uncertainty freezes until acknowledged refresh', async () => {
  let count = 2, release, hold = false;
  const f = fixture(() => hold ? new Promise(resolve => { release = resolve; }) : summary(count));
  await settled(); hold = true; await f.tick(300_000);
  f.scheduler.mutation(true); release(summary(0)); await settled();
  f.scheduler.wake(); await f.tick(600_000);
  assert.equal(f.view().count, 2); assert.equal(f.view().state, 'unconfirmed'); assert.equal(f.calls.length, 2);
  hold = false; count = 0; f.scheduler.mutation(false); await settled();
  assert.equal(f.view().count, 0); assert.equal(f.view().state, 'ready');
  f.scheduler.dispose();
});

test('controller signals acknowledged writes and only successful explicit reconciliation', async () => {
  const signals = [];
  let failWrite = true, failRead = false;
  const model = new HabitsController({ request: async ({ op }) => {
    if (op === 'query') {
      if (failRead) throw Error('offline');
      return { type: 'page', data: { habits: [], statuses: [], exhausted: true, after: null } };
    }
    if (failWrite) throw Error('reply lost');
    return { type: 'event', data: { id: 'e' } };
  } }, () => {}, pending => signals.push(pending));
  const request = { op: 'record', input: { id: 'e', habit_id: 'h' } };
  assert.equal(await model.mutate(request), false); assert.deepEqual(signals, [true]);
  failRead = true; await model.reconcile();
  assert.match(model.error, /offline/); assert.equal(model.reminderReconciliationPending, true); assert.deepEqual(signals, [true]);
  failRead = false; await model.load(); assert.deepEqual(signals, [true, false]);
  failWrite = false; assert.equal(await model.mutate(request), true); assert.deepEqual(signals, [true, false, true, false]);
});
