import test from 'node:test';
import assert from 'node:assert/strict';
import { recoveryGroups, recoveryDifference, recoveryChoice, acknowledgeRecovery, keepRecoveryChoice } from '../../src/lib/editor/recoveryReview.ts';

const saved = 'this is test for recovery mode';
const draft = (id, content, fields = {}) => ({id, content, graph_id:'A', block_id:'one', page_id:'page', base:'base', revision:1, updated_at:42, ...fields});
const outline = {blocks:[{id:'one', page_id:'page', content:saved}], revisions:{one:5}};

test('legacy variants and a genuine shorter edit compare in one group, without treating lower revision as obsolete', async () => {
  const records = [draft('new-deletion','this is',{revision:5,generation:9}), draft('old-1','this'),
    draft('old-2','this is test'), draft('old-3','this is test for recovery'), draft('identical',saved),
    draft('duplicate','this is'), draft('other-graph','foreign',{graph_id:'B'})];
  let reads = 0;
  const { groups } = await recoveryGroups('A', records, async () => {reads++;return outline;});
  assert.equal(reads,1); assert.equal(groups.length,1); assert.equal(groups[0].revision,5);
  assert.deepEqual(groups[0].choices.map(d=>d.id),['new-deletion','old-1','old-2','old-3']);
  assert.deepEqual(groups[0].snapshots.map(d=>d.id),records.slice(0,6).map(d=>d.id));
  assert.equal(groups[0].block.content,saved);
});

test('identical-only groups do not prompt; missing revisions or sources retain copyable text', async () => {
  const records = [draft('id',saved)];
  assert.deepEqual((await recoveryGroups('A', records, async () => outline)).groups, []);
  const { groups: [unversioned] } = await recoveryGroups('A', records, async () => ({...outline,revisions:{}}));
  assert.equal(unversioned.revision,null); assert.equal(unversioned.choices[0].content,saved);
  const { groups: [missing], readFailed } = await recoveryGroups('A', records, async () => {throw new Error('no page');});
  assert.equal(missing.block,null); assert.equal(missing.choices[0].content,saved); assert.equal(readFailed,true);
});

test('retained versions are revisitable without a recovery alert, and do not hide unresolved variants', async () => {
  const archived = draft('archived','previous',{retained:true});
  const retained = [archived,draft('same',saved,{retained:true})];
  const result = await recoveryGroups('A', retained, async () => outline);
  assert.deepEqual(result.groups,[]);
  assert.deepEqual(result.history[0].choices,retained);
  const mixed = await recoveryGroups('A',[...retained,draft('unresolved','previous')], async () => outline);
  assert.equal(mixed.groups[0].choices[0].id,'unresolved');
  assert.deepEqual(recoveryChoice('A',result.history[0],archived),{graph_id:'A',page_id:'page',block_id:'one',snapshot_id:'archived',expected:saved,revision:5});
  assert.throws(()=>recoveryChoice('B',result.history[0],archived),/session changed/);
});

test('bounded differences show shorter edits and unsaved Persian/emoji without splitting code points', () => {
  assert.deepEqual(recoveryDifference(saved,'this is'),[' test for recovery mode','']);
  assert.deepEqual(recoveryDifference('پاک 😀 شد','پاک 🦀 شد'),['😀','🦀']);
  assert.deepEqual(recoveryDifference('same','same'),['','']);
  assert.equal(recoveryDifference('', 'x'.repeat(400))[1].length,241);
});

test('confirmed Keep checks revision, then cleans only reviewed IDs, not retained history', async () => {
  const records = [draft('new','unsaved',{revision:5}), draft('historical','this is'), draft('same',saved)];
  const { groups: [group] } = await recoveryGroups('A', records, async () => outline);
  const calls = [];
  await keepRecoveryChoice('token','A',group, {
    list: async () => [...records,draft('foreign','other',{graph_id:'B'}),draft('history','backup',{retained:true})],
    apply: async (s,p,action) => {calls.push([s,p,action]);},
    remove: async (...args) => calls.push(args),
  });
  assert.deepEqual(calls,[['token','page',{kind:'save_text',id:'one',expected:saved,revision:5,content:saved}],['token','one',['new','historical','same']]]);
});

test('changed snapshot sets, stale sessions or revisions, and uncertain restore do not remove alternatives', async () => {
  const records = [draft('older','this is'), draft('alternative','conflicting')];
  const { groups: [group] } = await recoveryGroups('A', records, async () => outline);
  let applies = 0;
  const base = {list: async () => records, remove: async () => assert.fail('cleanup after failed save')};
  const apply = async () => {applies++; throw new Error('stale revision');};
  await assert.rejects(keepRecoveryChoice('token','B',group,{...base,apply}), /session changed/);
  await assert.rejects(keepRecoveryChoice('token','A',group,{...base,apply,list:async()=>{throw new Error('revoked session');}}), /revoked/);
  await assert.rejects(keepRecoveryChoice('token','A',group,{...base,apply,list:async()=>[records[1],draft('new','later')]}), /drafts changed/);
  assert.equal(applies,0);
  await assert.rejects(keepRecoveryChoice('token','A',group,{...base,apply}), /stale revision/);
  await assert.rejects(keepRecoveryChoice('token','A',group,{...base,apply:()=>new Promise(()=>{})}, 5), /not confirmed/);
  assert.equal(applies,1);
});

test('lost apply acknowledgement does not replay or delete anything', async () => {
  let resolve;
  const request = new Promise(r => resolve = r);
  await assert.rejects(acknowledgeRecovery(request, 5), /not confirmed/);
  resolve({backup_id:'durable',revision:12});
  assert.deepEqual(await request,{backup_id:'durable',revision:12});
});
