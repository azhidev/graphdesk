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

test('cleanup warning should survive a later empty capture', {
  todo: 'Existing controller clears protectionError on an empty capture; persistence lifecycle is outside WRITE-P3 polish.',
}, async () => {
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
  // Retain the failing expectation rather than changing persistence in a UI pass.
  assert.equal(savePresentation(controller).label,'Recovery failed');
});
