import test from 'node:test';
import assert from 'node:assert/strict';
import { EditorController } from '../../src/lib/editor/controller.ts';
import { keyIntent } from '../../src/lib/editor/keyboard.ts';
import { appShortcut, historyDirection } from '../../src/lib/appShortcuts.ts';

const page = { id:'page', title:'2026-11-20', journal_date:'2026-11-20' };
const block = (id, content, parent_id = null) => ({ id, page_id:page.id, parent_id, position:0, content, task_status:null });
const result = (changed, focus_id) => ({ changed, focus_id, removed:[], revisions:{}, can_undo:true, can_redo:false });
const turn = () => new Promise(setImmediate);

function fixture(initial = [], timing = {}) {
  let stored = [...initial], privateCopy, failed = false;
  const calls = [];
  const transport = {
    async page(session, id) {
      calls.push(['page', session, id]); if (failed) throw Error('read failed');
      return { blocks:structuredClone(stored), revisions:Object.fromEntries(stored.map(b => [b.id, 0])), can_undo:true, can_redo:false };
    },
    async apply(session, id, action) {
      calls.push(['apply', session, id, action]);
      const b = stored.find(b => b.id === action.id);
      if (action.kind === 'save_text') b.content = action.content;
      if (action.kind === 'task') b.task_status = action.status;
      return result([{ ...b }], b.id);
    },
  };
  const note = {
    async put(session, id, bid, date, content) { calls.push(['put', session, bid, content]); return privateCopy = { version:1, content }; },
    async remove(session, id, version) { calls.push(['remove', session, version]); privateCopy = undefined; },
    async submit(session, date, id, content) {
      calls.push(['submit', session, date, id, content]);
      if (!stored.length) stored.push(block(id, content));
      assert.equal(stored[0].id, id); assert.equal(stored[0].content, content);
      return { page, block:stored[0], revision:0 };
    },
  };
  const editor = new EditorController(transport, undefined, { debounce:10000, maxWait:20000, groupGap:1000, ackTimeout:100, ...timing });
  editor.reset('graph-a');
  return { editor, calls, note, transport, stored, get privateCopy() { return privateCopy; }, set failed(value) { failed = value; } };
}

test('browsing and focusing blank dates never submits, captures, or creates an outline', async () => {
  const { editor, note, calls } = fixture();
  for (const date of ['2026-11-19', '2026-11-20']) {
    editor.previewNote(date, note, assert.fail);
    editor.activate(editor.rows()[0].block.id);
    assert.equal(editor.pageId, null);
    await editor.unload();
  }
  assert.deepEqual(calls, []);
});

test('inline commit uses the same row UUID, cursor and focus request and serializes departure', async () => {
  const f = fixture([], { debounce:5 }); const { editor, calls, note } = f;
  const acknowledgment = Promise.withResolvers(), submit = note.submit;
  note.submit = async (...args) => { const r = await submit(...args); await acknowledgment.promise; return r; };
  let installed; editor.previewNote(page.journal_date, note, p => installed = p);
  const id = editor.rows()[0].block.id;
  editor.activate(id); const focus = editor.focus;
  editor.setDraft(id, 'سلام English 😀'); editor.remember(id, { start:2, end:5, direction:'backward' });
  for (let n = 0; n < 50 && !calls.some(c => c[0] === 'submit'); n++) await new Promise(resolve => setTimeout(resolve, 5));
  assert.deepEqual(calls.map(c => c[0]), ['put', 'submit']); assert.equal(editor.pageId, null);
  const flushing = editor.flush(); assert.throws(() => editor.reset('graph-b'), /Flush/);
  acknowledgment.resolve(); await flushing;
  assert.equal(installed.id, page.id); assert.equal(editor.rows()[0].block.id, id);
  assert.equal(editor.focus, focus); assert.deepEqual(editor.selection(id), { start:2, end:5, direction:'backward' });
  assert.equal(f.privateCopy, undefined); assert.deepEqual(calls.map(c => c[0]), ['put','submit','page','remove']);
  assert.equal(editor.dirty, false);
});

test('inline preedit does not submit and lost acknowledgement or failed read retains the versioned copy', async () => {
  const f = fixture(); const { editor, note, calls } = f; const submit = note.submit;
  editor.previewNote(page.journal_date, note, () => {});
  const id = editor.rows()[0].block.id; editor.activate(id);
  editor.composition(true); editor.setDraft(id, 'پیش');
  await assert.rejects(editor.flush(), /composition/); assert.deepEqual(calls, []);
  editor.setDraft(id, 'نهایی English'); editor.composition(false);
  note.submit = async (...args) => { await submit(...args); return new Promise(() => {}); };
  await assert.rejects(editor.flush(), /timed out/); assert.equal(editor.needsReconciliation, true);
  assert.equal(f.privateCopy.content, 'نهایی English'); assert.equal(editor.pageId, null);
  assert.throws(() => editor.reset('graph-b'), /Flush/);
  editor.setDraft(id, 'must not replace submitted content');
  note.submit = submit; f.failed = true;
  await assert.rejects(editor.retry(), /read failed/); assert.equal(f.privateCopy.content, 'نهایی English');
  f.failed = false; await editor.retry();
  assert.equal(f.privateCopy, undefined); assert.equal(f.stored.length, 1);
  assert.deepEqual(calls.filter(c => c[0] === 'submit').map(c => c.slice(1)), Array(3).fill(['graph-a', page.journal_date, id, 'نهایی English']));
});

test('a definite writer rejection retains the capture and blanking the draft never creates a journal', async () => {
  const f = fixture(); const { editor, note, calls } = f;
  note.submit = async (...args) => { calls.push(['rejected', ...args]); throw { code:'busy', message:'writer locked' }; };
  editor.previewNote(page.journal_date, note, assert.fail);
  const id = editor.rows()[0].block.id; editor.activate(id);
  editor.setDraft(id, 'draft'); await assert.rejects(editor.flush(), { code:'busy', message:'writer locked' });
  assert.equal(editor.needsReconciliation, false); assert.equal(f.privateCopy.content, 'draft');
  editor.setDraft(id, '  '); await editor.retry(); await editor.unload();
  assert.equal(editor.pageId, null); assert.equal(f.stored.length, 0); assert.equal(f.privateCopy, undefined);
  assert.equal(calls.filter(c => c[0] === 'rejected').length, 1);
});

test('Ctrl+Enter is editor-only; modified, Meta and composing chords keep previous meaning', () => {
  const e = { key:'Enter', ctrlKey:true, altKey:false, metaKey:false, shiftKey:false, isComposing:false, start:0,end:0,length:0,nested:false };
  assert.equal(keyIntent(e), 'quick_task');
  assert.equal(appShortcut(e, { modal:false, composing:false, busy:false, session:true }), null);
  assert.equal(historyDirection(e,false), null);
  for (const extra of [{altKey:true}, {shiftKey:true}, {metaKey:true}, {isComposing:true}, {keyCode:229}]) assert.equal(keyIntent({...e,...extra}), null);
  assert.equal(keyIntent({...e,ctrlKey:false}), 'split');
});

test('quick task waits for text, preserves caret and children, and never replays an uncertain write', async () => {
  const child = block('child','descendant','b'); const f = fixture([block('b','old'), child]);
  const { editor, transport, calls } = f; const save = Promise.withResolvers(); const apply = transport.apply;
  transport.apply = async (...args) => {
    if (args[2].kind === 'save_text') await save.promise;
    const r = await apply(...args);
    if (args[2].kind === 'task') return new Promise(() => {});
    return r;
  };
  await editor.load(page.id); editor.activate('b'); const focus = editor.focus;
  editor.remember('b',{start:1,end:1}); editor.setDraft('b','new');
  const conversion = assert.rejects(editor.quickTask('b'), /Task change acknowledgement timed out/);
  await turn(); assert.equal(calls.some(c => c[0] === 'apply'), false);
  await editor.quickTask('b'); save.resolve(); await conversion;
  assert.equal(editor.needsReconciliation,true); assert.equal(editor.blocks[0].task_status,null);
  await assert.rejects(editor.load('other'), /acknowledgement/);
  await editor.retry(); await editor.quickTask('b');
  assert.equal(editor.blocks[0].task_status,'todo'); assert.equal(editor.blocks[0].content,'new');
  assert.deepEqual(editor.blocks[1],child); assert.equal(editor.focus,focus);
  assert.deepEqual(calls.filter(c=>c[0]==='apply').map(c=>[c[1],c[3].kind]), [['graph-a','save_text'],['graph-a','task']]);
});
