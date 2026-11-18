import test from 'node:test';
import assert from 'node:assert/strict';
import { savePresentation } from '../../src/lib/editor/savePresentation.ts';
import { EditorController } from '../../src/lib/editor/controller.ts';

test('presentation never calls pending, composing, failed or unconfirmed work Saved', () => {
  const base={error:'',needsReconciliation:false,protectionError:'',composing:false,saving:false,dirty:false,working:false};
  assert.equal(savePresentation(base).label,'Saved');
  for(const key of ['dirty','working','saving','composing']) {
    const value=savePresentation({...base,[key]:true});
    assert.notEqual(value.label,'Saved');assert.equal(value.pending,true);
  }
  assert.equal(savePresentation({...base,dirty:true}).label,'Pending');
  assert.equal(savePresentation({...base,saving:true}).label,'Saving');
  assert.equal(savePresentation({...base,composing:true}).label,'Composing');
  assert.equal(savePresentation({...base,error:'failed'}).label,'Save failed');
  assert.equal(savePresentation({...base,error:'lost reply',needsReconciliation:true}).label,'Unconfirmed');
  assert.deepEqual(savePresentation({...base,protectionError:'snapshot failure'}),{label:'Recovery failed',problem:true,pending:false});
  for (const key of ['dirty','working','saving','composing']) {
    const value=savePresentation({...base,protectionError:'snapshot failure',[key]:true});
    assert.equal(value.problem,true);assert.equal(value.pending,true);
    assert.notEqual(value.label,'Recovery failed','snapshot failure must not obscure an unacknowledged current save');
  }
  const input={...base,error:'failed',protectionError:'also failed',needsReconciliation:true};
  savePresentation(input);assert.equal(input.protectionError,'also failed','presentation does not clear a simultaneous failure');
});

test('unconfirmed indication follows controller reconciliation without another save state', async () => {
  const block={id:'b',page_id:'p',parent_id:null,position:0,content:'base',task_status:null};
  let fail=true,reads=0,writes=0;
  const controller=new EditorController({
    page:async()=>{reads++;return {blocks:[block],can_undo:false,can_redo:false,revisions:{b:0}};},
    apply:async(_s,_p,action)=>{writes++;if(fail)throw Error('reply missing');return {changed:[{...block,content:action.content}],removed:[],focus_id:'b',can_undo:true,can_redo:false,revisions:{b:1}};},
  });
  controller.session='g';controller.pageId='p';controller.blocks=[block];controller.revisions={b:0};
  controller.setDraft('b','new فارسی');await assert.rejects(controller.flush(),/reply missing/);
  assert.equal(controller.needsReconciliation,true);assert.equal(controller.text('b'),'new فارسی');
  assert.equal(savePresentation(controller).label,'Unconfirmed');
  fail=false;await controller.retry();
  assert.equal(reads,1);assert.equal(writes,2);assert.equal(controller.needsReconciliation,false);
  assert.equal(savePresentation(controller).label,'Saved');
});

test('cleanup warning should survive a later empty capture', async () => {
  const block={id:'b',page_id:'p',parent_id:null,position:0,content:'base',task_status:null};
  const controller=new EditorController({
    apply:async()=>({changed:[{...block,content:'draft'}],removed:[],focus_id:'b',can_undo:true,can_redo:false,revisions:{b:1}}),
  },()=>{},undefined,{
    put:async()=>({}), clear:async()=>{throw Error('cleanup unavailable');},
  });
  controller.session='g';controller.pageId='p';controller.blocks=[block];controller.revisions={b:0};
  controller.setDraft('b','draft');await controller.flush();
  assert.equal(controller.dirty,false);
  assert.equal(savePresentation(controller).label,'Recovery failed');
  await controller.capture();
  // A scheduled capture can take this same empty-draft path after autosave.
  assert.equal(savePresentation(controller).label,'Recovery failed');
});

function cleanupFixture() {
  const stores=new Map(['g','other'].map(s=>[s,new Map(['p','q'].map(page=>[page,
    ['a','b'].map((id,position)=>({id,page_id:page,parent_id:null,position,content:'base',task_status:null}))]))]));
  const snapshots=new Map(), calls=[], staleSessions=new Set();
  let fail=true;
  const snapshotKey=(s,id,content)=>JSON.stringify([s,id,content]);
  const transport={
    page:async(s,p)=>({blocks:structuredClone(stores.get(s).get(p)),revisions:{a:0,b:0},can_undo:false,can_redo:false}),
    apply:async(s,p,action)=>{
      const b=stores.get(s).get(p).find(b=>b.id===action.id);b.content=action.content;
      return {changed:[structuredClone(b)],removed:[],focus_id:b.id,revisions:{[b.id]:1},can_undo:true,can_redo:false};
    },
  };
  const controller=new EditorController(transport,()=>{}, {debounce:10000,maxWait:20000,groupGap:1000},{
    put:async(s,p,id,base,revision,content)=>{const record={id:snapshotKey(s,id,content),base,revision,content,updated_at:1};snapshots.set(record.id,record);return record;},
    clear:async(s,id,content)=>{calls.push([s,id,content]);if(fail||staleSessions.has(s))throw Error('cleanup unavailable');snapshots.delete(snapshotKey(s,id,content));},
  });
  return {controller,snapshots,calls,snapshotKey,staleSessions,allowCleanup:()=>{fail=false;}};
}

test('only matching successful cleanup resolves failures; captures and other cleanup preserve them', async () => {
  const f=cleanupFixture(), c=f.controller;c.reset('g');await c.load('p');
  c.setDraft('a','first');await c.flush();
  c.setDraft('a','second');await c.flush();
  assert.equal(f.calls.length,2);
  const first=structuredClone(f.snapshots.get(f.snapshotKey('g','a','first')));
  f.allowCleanup();
  c.setDraft('b','unrelated');await c.capture();
  assert.match(c.protectionError,/cleanup failed/,'successful unrelated put is not cleanup');
  await c.flush();
  assert.match(c.protectionError,/cleanup failed/,'successful cleanup of another block is not resolution');
  c.setDraft('a','second');await c.flush();
  assert.match(c.protectionError,/cleanup failed/,'same block with different content cannot clear first failure');
  assert.deepEqual(f.snapshots.get(first.id),first,'unresolved snapshot identity/revision/text are preserved');
  const count=f.calls.length;
  await c.capture();await c.capture();await c.flush();
  assert.equal(f.calls.length,count,'empty operations never retry cleanup');
  await c.retryRecovery();
  assert.deepEqual(f.calls.at(-1),['g','a','first']);
  assert.equal(c.protectionError,'');assert.equal(f.snapshots.size,0);
  await c.retryRecovery();await c.flush();assert.equal(f.calls.length,count+1,'resolved failures are not replayed');
});

test('page/date and graph transitions retain unresolved cleanup with original session isolation', async () => {
  const f=cleanupFixture(), c=f.controller;c.reset('g');await c.load('p');
  c.setDraft('a','retained');await c.flush();
  await c.load('q');await c.unload();
  assert.match(c.protectionError,/cleanup failed/);assert.equal(f.calls.length,1);
  c.reset('other');await c.load('p');
  f.allowCleanup();c.setDraft('a','retained');await c.flush();
  assert.match(c.protectionError,/cleanup failed/,'same block/content in another session cannot resolve it');
  assert.ok(f.snapshots.has(f.snapshotKey('g','a','retained')));
  await c.retryRecovery();
  assert.deepEqual(f.calls.at(-1),['g','a','retained'],'explicit retry never substitutes the active graph token');
  assert.equal(c.protectionError,'');assert.equal(c.text('a'),'retained');
});

test('failed explicit retries retain warning and do not schedule retry loops', async () => {
  const f=cleanupFixture(), c=f.controller;c.reset('g');await c.load('p');
  c.setDraft('a','retained');await c.flush();await c.retryRecovery();
  assert.equal(f.calls.length,2);assert.match(c.protectionError,/cleanup failed/);
  await c.capture();await c.flush();assert.equal(f.calls.length,2);
  f.allowCleanup();await Promise.all([c.retryRecovery(),c.retryRecovery()]);
  assert.equal(f.calls.length,3);assert.equal(c.protectionError,'');
});

test('stale-session cleanup is never retargeted or reported resolved', async () => {
  const f=cleanupFixture(), c=f.controller;c.reset('g');await c.load('p');
  c.setDraft('a','retained');await c.flush();
  f.staleSessions.add('g');c.reset('other');await c.load('p');f.allowCleanup();
  await c.retryRecovery();
  assert.deepEqual(f.calls,[['g','a','retained'],['g','a','retained']]);
  assert.match(c.protectionError,/cleanup failed/);assert.equal(f.snapshots.size,1);
  assert.equal(c.text('a'),'base');
  c.composition(true);await assert.rejects(c.retryRecovery(),/composition/);c.composition(false);
  await c.capture();assert.equal(f.calls.length,2);
});
