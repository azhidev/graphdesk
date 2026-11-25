import test from 'node:test';
import assert from 'node:assert/strict';
import { keyIntent } from '../../src/lib/editor/keyboard.ts';
import { EditorController } from '../../src/lib/editor/controller.ts';
import { SearchController } from '../../src/lib/search.ts';

test('outline shortcuts reserve Ctrl+Shift brackets only, not paragraph or IME movement', () => {
  const chord = { key:'{', code:'BracketLeft', ctrlKey:true, shiftKey:true, altKey:false, metaKey:false, isComposing:false, start:1,end:3,length:4,nested:true };
  assert.equal(keyIntent(chord),'collapse');
  assert.equal(keyIntent({...chord,key:'ژ',code:'BracketRight'}),'expand');
  for (const extra of [{altKey:true},{metaKey:true},{shiftKey:false},{isComposing:true},{keyCode:229},{key:'ArrowUp',code:'ArrowUp',shiftKey:false}]) {
    assert.equal(keyIntent({...chord,...extra}),null);
  }
});

test('directional outline actions are idempotent, share pending lock, and retain visible caret', async () => {
  const blocks = [
    {id:'a',parent_id:null,task_status:'todo'}, {id:'b',parent_id:'a',task_status:null}, {id:'c',parent_id:'b',task_status:null},
  ].map(b=>({...b,position:0,page_id:'p',content:'فارسی English'}));
  const e = new EditorController({ async page() { return {blocks}; } });
  e.reset('g'); await e.load('p'); e.activate('b',{start:2,end:7,direction:'backward'});
  const focus = e.focus;
  await e.toggle('c',true); assert.equal(e.collapsed.size,0);
  await Promise.all([e.toggle('b',true),e.toggle('b',false)]);
  await e.toggle('b',true);
  assert.deepEqual(e.rows().map(r=>r.block.id),['a','b']); assert.equal(e.focus,focus);
  await e.toggle('a',true); assert.equal(e.activeId,'a');
  await e.toggle('a',false); assert.deepEqual(e.rows().map(r=>r.block.id),['a','b']);
  await e.toggle('b',false); assert.deepEqual(e.rows().map(r=>r.block.id),['a','b','c']);
  e.composition(true); await assert.rejects(e.toggle('a',true),/composition/); e.composition(false);
});

test('clearing a search on close or graph handoff invalidates in-flight partial results', async () => {
  const pending = Promise.withResolvers();
  const s = new SearchController((session) => session === 'old' ? pending.promise : Promise.resolve([{id:'new'}]),undefined,0);
  const earlier = s.query('old','desk'); s.reset();
  await s.query('current','ریزی'); pending.resolve([{id:'old'}]); await earlier;
  assert.deepEqual(s.hits,[{id:'new'}]);
  await s.query('current',' '); assert.deepEqual(s.hits,[]);
});
