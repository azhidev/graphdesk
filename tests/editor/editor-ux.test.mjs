import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { compile } from 'svelte/compiler';
import { keyIntent } from '../../src/lib/editor/keyboard.ts';
import { EditorController } from '../../src/lib/editor/controller.ts';

test('the compiled native editor removes the text outline without removing button focus', () => {
  const filename = new URL('../../src/lib/editor/BlockRow.svelte', import.meta.url);
  const { css, warnings } = compile(readFileSync(filename, 'utf8'), { filename: filename.pathname, css: 'external' });
  assert.deepEqual(warnings, []);
  assert.match(css.code, /textarea[^\s{]*:focus-visible\s*\{\s*outline:\s*none/);
  assert.match(css.code, /:focus-visible[^\n]*\{\s*outline:\s*2px solid var\(--focus\)/);
  assert.doesNotMatch(css.code, /:has\(textarea[^\n]+:focus-visible\)/);
});

test('reorder chords are exact and leave native selection and composition alone', () => {
  const context = { ctrlKey:false, metaKey:false, altKey:false, shiftKey:false, isComposing:false,
    start:2, end:6, length:12, nested:true };
  for (const [key, modifiers, intent] of [
    ['ArrowUp', {altKey:true}, 'reorder_up'], ['ArrowDown', {altKey:true}, 'reorder_down'],
  ]) {
    const chord = { ...context, key, ...modifiers };
    assert.equal(keyIntent(chord), intent);
    assert.equal(keyIntent({ ...chord, shiftKey:true }), intent);
    for (const guards of [{metaKey:true}, {ctrlKey:true, altKey:true}, {altGraph:true}, {isComposing:true}, {keyCode:229}]) {
      assert.equal(keyIntent({ ...chord, ...guards }), null);
    }
  }
  assert.equal(keyIntent({ ...context, key:'ArrowUp', ctrlKey:true, shiftKey:true }), null);
  assert.equal(keyIntent({ ...context, key:'ArrowDown' }), null);
});

const block = (id, content, parent_id = null, position = 0) => ({ id, page_id:'page', parent_id, position, content, task_status:null });
const result = (changed, focus_id) => ({ changed, focus_id, removed:[], can_undo:true, can_redo:false, revisions:{} });
const setup = async (blocks, apply) => {
  const editor = new EditorController({ async page() { return { blocks }; }, apply }, undefined,
    { debounce:10000, maxWait:20000, groupGap:1000 });
  editor.reset('session'); await editor.load('page');
  return editor;
};

test('sibling reorder waits for save and acknowledgement without losing subtree or selection', async () => {
  const root = block('a','English فارسی');
  const child = block('child','Subtree','a');
  const sibling = block('b','Sibling',null,1);
  const written = Promise.withResolvers(), moved = Promise.withResolvers();
  const calls = [];
  const editor = await setup([root, child, sibling], async (session, page, action) => {
    calls.push(action);
    assert.equal(session, 'session'); assert.equal(page, 'page');
    if (action.kind === 'save_text') return result([{ ...root, content:action.content }], root.id);
    written.resolve(); return moved.promise;
  });
  const selection = { start:2, end:7, direction:'backward' };
  editor.activate(root.id); editor.remember(root.id, selection);
  editor.setDraft(root.id, 'English فارسی 😀');
  await editor.moveSibling(root.id, -1);
  await editor.moveSibling(child.id, 1);
  assert.deepEqual(calls, [], 'boundary and non-sibling attempts must not flush or mutate');
  const pending = editor.moveSibling(root.id, 1);
  await written.promise;
  await editor.moveSibling(root.id, 1);
  assert.deepEqual(calls.map(a=>a.kind), ['save_text','reorder']);
  assert.deepEqual(calls[1], { kind:'reorder', id:'a', direction:1 });
  assert.deepEqual(editor.rows().map(r=>r.block.id), ['a','child','b']);
  moved.resolve(result([{ ...sibling, position:0 }, { ...root, content:'English فارسی 😀', position:1 }], root.id));
  await pending;
  assert.deepEqual(editor.rows().map(r=>[r.block.id,r.depth]), [['b',0],['a',0],['child',1]]);
  const { serial, ...focus } = editor.focus;
  assert.deepEqual(focus, { id:root.id, ...selection });
  editor.composition(true); await editor.moveSibling(root.id, -1); editor.composition(false);
  assert.equal(calls.length, 2, 'IME must not dispatch a reorder');
});

test('quick task traverses the lifecycle without changing text, focus or descendants', async () => {
  let row = block('a', 'Canonical');
  const child = block('child', 'descendant', 'a');
  const cancelled = { ...block('b','Legacy'), task_status:'cancelled' };
  const calls = [];
  const editor = await setup([row, child, cancelled], async (_session, _page, action) => {
    assert.equal(action.kind, 'task'); assert.equal(action.expected, row.task_status);
    calls.push(action.status); row = { ...row, task_status:action.status };
    return result([row], row.id);
  });
  const selection = { start:1, end:3, direction:'backward' };
  editor.activate(row.id); editor.remember(row.id, selection);
  const focus = editor.focus;
  editor.composition(true);
  await editor.quickTask(row.id);
  editor.composition(false);
  for (const status of ['todo','doing','done',null]) {
    await editor.quickTask(row.id);
    assert.equal(editor.blocks[0].task_status, status);
    assert.equal(editor.focus, focus); assert.deepEqual(editor.selection(row.id), selection);
  }
  editor.activate(cancelled.id); await editor.quickTask(cancelled.id);
  assert.deepEqual(calls, ['todo','doing','done',null]);
  assert.deepEqual(editor.blocks, [block('a','Canonical'), child, cancelled]);
});
