import test from 'node:test';
import assert from 'node:assert/strict';
import { HabitsController } from '../../src/lib/habits/controller.ts';

const habit = id => ({ id, revision: 0, definition: { name: id, kind: 'negative', schedule: null, archived: false } });
const page = (ids, after, exhausted = false) => ({ type: 'page', data: { habits: ids.map(habit), statuses: [], after, exhausted, examined: 90 } });
const gate = () => { let resolve, reject; const promise = new Promise((a,b) => { resolve = a; reject = b; }); return { promise, resolve, reject }; };
const ids = (start, end) => Array.from({ length: end - start + 1 }, (_, i) => `S${start + i}`);

test('dense stops after first nonempty batch; sparse skips two empties and stops at exactly 30, Continue returns five', async t => {
  t.mock.timers.enable({ apis: ['Date'], now: 100000 });
  const calls = [], replies = [page([], 'S090'), page([], 'S180'), page(ids(181,210), 'S210'), page(ids(211,215), 'S215', true), page(['new-cycle'],'new-cycle',true)];
  const model = new HabitsController({ request: async r => { calls.push(r); t.mock.timers.tick(1000); return replies.shift(); } });
  await model.load();
  assert.equal(calls.length,3); assert.deepEqual(model.habits.map(h => h.id),ids(181,210));
  assert.deepEqual(calls.map(r => r.after),[null,'S090','S180']);
  assert.deepEqual(calls.map(r => r.limit),[30,30,30]);
  const first = model.habits.map(h => h.id);
  await model.load(true);
  assert.deepEqual([...first,...model.habits.map(h => h.id)],ids(181,215));
  assert.equal(calls[3].after,'S210'); assert.ok(calls.every(r => r.now === 100));
  assert.equal(model.more,false);
  await model.refresh();
  assert.equal(calls[4].after,null); assert.equal(calls[4].now,104);
  const denseCalls = [];
  const dense = new HabitsController({ request: async r => { denseCalls.push(r); return page(ids(1,30),'S030'); } });
  await dense.load(); assert.equal(denseCalls.length,1); assert.equal(dense.more,true);
});

test('Stop after queued filter does not resume an old-filter cursor', async () => {
  const pending = gate(), calls = [];
  const model = new HabitsController({ request:r => { calls.push(r); return calls.length === 1 ? Promise.resolve(page([],'old-cursor')) : calls.length === 2 ? pending.promise : Promise.resolve(page(['first-match'],'first-match',true)); } });
  const loading = model.load();
  while (calls.length < 2) await Promise.resolve();
  await model.setFilter('archived'); model.stop();
  pending.resolve(page([],'obsolete')); await loading;
  assert.equal(calls.length,2);
  await model.load(true); assert.equal(calls[2].after,null); assert.equal(calls[2].filter,'archived');
  assert.deepEqual(model.habits.map(h => h.id),['first-match']);
});

test('budget pauses incomplete, explicit Continue grants three new calls, true empty exhaustion terminates', async () => {
  const calls = [], snapshots = [];
  const replies = [page([], 'a'),page([], 'b'),page([], 'c'),page([], 'd'),page([], 'e',true)];
  const model = new HabitsController({ request: async r => { calls.push(r); return replies.shift(); } }, () => snapshots.push({ busy:model.busy, more:model.more, loaded:model.loaded }));
  await model.load(); assert.equal(calls.length,3); assert.equal(model.more,true); assert.equal(model.stale,false); assert.deepEqual(model.habits,[]);
  assert.ok(!snapshots.some(s => s.loaded && !s.busy && !s.more));
  await model.load(true); assert.equal(calls.length,5); assert.equal(calls[3].after,'c'); assert.equal(model.more,false); assert.equal(model.loaded,true);
});

test('Stop ignores obsolete reply and resumes last acknowledged cursor, preserving rows and instant', async () => {
  const pending = gate(), calls = [];
  const model = new HabitsController({ request: r => { calls.push(r); return calls.length === 1 ? Promise.resolve(page(['a'],'a')) : calls.length === 2 ? Promise.resolve(page([], 'b')) : calls.length === 3 ? pending.promise : Promise.resolve(page(['c'],'c',true)); } });
  await model.load();
  const continuation = model.load(true);
  while (calls.length < 3) await Promise.resolve();
  model.stop(); assert.equal(model.busy,true); assert.equal(model.scanning,false);
  assert.deepEqual(model.habits.map(h => h.id),['a']);
  await model.load(true); assert.equal(calls.length,3); // still physically serialized
  pending.resolve(page(['obsolete'],'z',true)); await continuation;
  assert.deepEqual(model.habits.map(h => h.id),['a']); assert.equal(model.stale,false);
  await model.load(true); assert.equal(calls[3].after,'b'); assert.equal(calls[3].now,calls[0].now);
  assert.deepEqual(model.habits.map(h => h.id),['c']);
});

test('Stop before first acknowledgement resumes at null; no skipped records', async () => {
  const pending = gate(), calls = [];
  const model = new HabitsController({ request: r => { calls.push(r); return calls.length === 1 ? pending.promise : Promise.resolve(page(['a'],'a',true)); } });
  const loading = model.load(); model.stop(); pending.resolve(page(['ignored'],'z',true)); await loading;
  assert.equal(model.more,true); assert.equal(model.loaded,false);
  await model.load(true); assert.equal(calls[1].after,null); assert.equal(calls[1].now,calls[0].now); assert.deepEqual(model.habits.map(h => h.id),['a']);
});

test('mid-chain error and missing/repeated/backwards cursor stop without retries or losing acknowledged rows', async () => {
  for (const outcome of [new Error('read failed'), page([],null),page([],'b'),page([],'a')]) {
    const calls = [];
    const model = new HabitsController({ request: async r => {
      calls.push(r);
      if (calls.length === 1) return page(['a'],'a');
      if (calls.length === 2) return page([],'b');
      if (outcome instanceof Error) throw outcome;
      return outcome;
    } });
    await model.load(); await model.load(true);
    assert.equal(calls.length,3); assert.deepEqual(model.habits.map(h => h.id),['a']);
    assert.match(model.error,/read failed|cursor did not advance/); assert.equal(model.stale,true);
    await model.load(true); assert.equal(calls.length,3);
  }
});

test('filter latest-intent, graph/departure disposal and disablement invalidate mid-scan replies', async () => {
  for (const action of ['filter','dispose','disable']) for (const fail of [false,true]) {
    const pending = gate(), calls = [];
    const model = new HabitsController({ request: r => { calls.push(r); return calls.length === 1 ? Promise.resolve(page([],'a')) : calls.length === 2 ? pending.promise : Promise.resolve(page(['fresh'],'fresh',true)); } });
    const loading = model.load();
    while (calls.length < 2) await Promise.resolve();
    if (action === 'filter') { await model.setFilter('all'); await model.setFilter('archived'); }
    else if (action === 'dispose') model.dispose(); else model.setEnabled(false);
    if (fail) pending.reject(new Error('obsolete')); else pending.resolve(page(['obsolete'],'z',true));
    await loading;
    assert.equal(model.error,'');
    if (action === 'filter') { assert.equal(calls.length,3); assert.equal(calls[2].filter,'archived'); assert.equal(calls[2].after,null); assert.deepEqual(model.habits.map(h => h.id),['fresh']); }
    else { assert.equal(calls.length,2); assert.deepEqual(model.habits,[]); await model.load(); assert.equal(calls.length,2); }
  }
});
