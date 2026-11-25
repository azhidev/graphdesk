import test from 'node:test';
import assert from 'node:assert/strict';
import { recoveryGroups, recoveryDifference, resolveRecoveryChoice } from '../../src/lib/editor/recoveryReview.ts';

const saved = 'this is test for recovery mode';
const draft = (id, content, fields = {}) => ({id, content, graph_id:'A', block_id:'one', page_id:'page', base:'base', revision:1, updated_at:42, ...fields});
const outline = {blocks:[{id:'one', page_id:'page', content:saved}], revisions:{one:5}};

test('legacy variants and a genuine shorter edit compare in one group, without treating lower revision as obsolete', async () => {
  const records = [draft('new-deletion','this is',{revision:5,generation:9}), draft('old-1','this'),
    draft('old-2','this is test'), draft('old-3','this is test for recovery'), draft('identical',saved),
    draft('duplicate','this is'), draft('other-graph','foreign',{graph_id:'B'})];
  let reads = 0;
  const groups = await recoveryGroups('A', records, async () => {reads++;return outline;});
  assert.equal(reads,1); assert.equal(groups.length,1); assert.equal(groups[0].revision,5);
  assert.deepEqual(groups[0].choices.map(d=>d.id),['new-deletion','old-1','old-2','old-3']);
  assert.deepEqual(groups[0].snapshots.map(d=>d.id),records.slice(0,6).map(d=>d.id));
  assert.equal(groups[0].block.content,saved);
});

test('identical-only groups do not prompt; missing revisions or sources retain copyable text', async () => {
  const records = [draft('id',saved)];
  assert.deepEqual(await recoveryGroups('A', records, async () => outline), []);
  const [unversioned] = await recoveryGroups('A', records, async () => ({...outline,revisions:{}}));
  assert.equal(unversioned.revision,null); assert.equal(unversioned.choices[0].content,saved);
  const [missing] = await recoveryGroups('A', records, async () => {throw new Error('no page');});
  assert.equal(missing.block,null); assert.equal(missing.choices[0].content,saved);
});

test('bounded differences show shorter edits and unsaved Persian/emoji without splitting code points', () => {
  assert.deepEqual(recoveryDifference(saved,'this is'),[' test for recovery mode','']);
  assert.deepEqual(recoveryDifference('پاک 😀 شد','پاک 🦀 شد'),['😀','🦀']);
  assert.deepEqual(recoveryDifference('same','same'),['','']);
  assert.equal(recoveryDifference('', 'x'.repeat(400))[1].length,241);
});

test('confirmed Keep or historical Restore checks revision, then cleans only reviewed IDs', async () => {
  const records = [draft('new','unsaved',{revision:5}), draft('historical','this is'), draft('same',saved)];
  const [group] = await recoveryGroups('A', records, async () => outline);
  for (const selection of [null, records[1]]) {
    const calls = [];
    await resolveRecoveryChoice('token','A',group,selection, {
      list: async () => [...records,draft('foreign','other',{graph_id:'B'})],
      apply: async (s,p,action) => {calls.push([s,p,action]);},
      reload: async (p) => calls.push(['reload',p]),
      remove: async (...args) => calls.push(args),
    });
    assert.deepEqual(calls[0], ['token','page',{kind:'save_text',id:'one',expected:saved,revision:5,content:selection?.content ?? saved}]);
    assert.equal(calls.some(c=>c[0]==='reload'), !!selection);
    assert.deepEqual(calls.at(-1), ['token','one',['new','historical','same']]);
  }
});

test('changed snapshot sets, stale sessions or revisions, and uncertain restore do not remove alternatives', async () => {
  const records = [draft('older','this is'), draft('alternative','conflicting')];
  const [group] = await recoveryGroups('A', records, async () => outline);
  let applies = 0;
  const base = {list: async () => records, reload: async () => assert.fail('reload after failed save'), remove: async () => assert.fail('cleanup after failed save')};
  const apply = async () => {applies++; throw new Error('stale revision');};
  await assert.rejects(resolveRecoveryChoice('token','B',group,records[0], {...base,apply}), /session changed/);
  await assert.rejects(resolveRecoveryChoice('token','A',group,records[0], {...base,apply,list:async()=>{throw new Error('revoked session');}}), /revoked/);
  await assert.rejects(resolveRecoveryChoice('token','A',group,records[0], {...base,apply,list:async()=>[records[1],draft('new','later')]}), /drafts changed/);
  assert.equal(applies,0);
  await assert.rejects(resolveRecoveryChoice('token','A',group,records[0], {...base,apply}), /stale revision/);
  await assert.rejects(resolveRecoveryChoice('token','A',group,records[0], {...base,apply:()=>new Promise(()=>{})}, 5), /not confirmed/);
  assert.equal(applies,1);
});
