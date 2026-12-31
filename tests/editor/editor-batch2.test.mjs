import test from 'node:test';
import assert from 'node:assert/strict';
import { EditorController } from '../../src/lib/editor/controller.ts';
import { keyIntent } from '../../src/lib/editor/keyboard.ts';
import { openReference, suggestions, insertReference } from '../../src/lib/references.ts';

test('completion only targets unfinished references and ranks an exact mixed title first', () => {
  const title = 'یادداشت English';
  const pages = [...Array.from({ length: 10 }, (_, i) => ({ id: `${i}`, title: `${title} ${i}` })),
    { id: 'exact', title }, { id: 'invalid', title: `${title} ]]` }];
  const text = `😀 [[${title}`;
  assert.deepEqual(openReference(text, text.length, text.length), { start: 3, query: title });
  assert.equal(suggestions(pages, 'یادداشت ENGLISH')[0].id, 'exact');
  assert.equal(suggestions(pages, title).length, 8);
  assert.deepEqual(suggestions(pages, 'absent'), []);
  const inserted = insertReference(text, text.length, title);
  assert.equal(inserted.content, `${text}]]`);
  for (const [source, start, end] of [[text, 0, 0], [text, 5, 7], [`${text}]]`, 8, 8], [inserted.content, inserted.caret, inserted.caret]]) {
    assert.equal(openReference(source, start, end), null);
  }
});

test('empty deletion shortcuts leave native text, modified keys and composition alone', () => {
  const e = { key: 'Delete', altKey: false, ctrlKey: false, metaKey: false, shiftKey: false, isComposing: false, start: 0, end: 0, length: 0, nested: true };
  assert.equal(keyIntent(e), 'remove_empty_forward');
  for (const extra of [{ length: 2 }, { length: 2, end: 2 }, { isComposing: true }, { keyCode: 229 }, { shiftKey: true }, { altKey: true }]) {
    assert.equal(keyIntent({ ...e, ...extra }), null);
  }
  assert.equal(keyIntent({ ...e, key: 'Backspace', task: true }), 'remove_empty');
  assert.equal(keyIntent({ ...e, key: 'Backspace' }), 'outdent');
});

const deferred = () => Promise.withResolvers();
const row = (id, position, content, parent_id = null, task_status = null) => ({ id, page_id: 'p', position, content, parent_id, task_status });
const result = (props = {}) => ({ changed: [], removed: [], focus_id: null, revisions: {}, can_undo: true, can_redo: false, ...props });
async function fixture(blocks, apply, recovery) {
  const calls = [];
  const editor = new EditorController({
    async page() { return { ...result(), blocks }; },
    async apply(session, page, action) { calls.push({ session, page, action }); return apply(action); },
  }, () => {}, { debounce: 10000, maxWait: 20000, groupGap: 1000, ackTimeout: 250 }, recovery);
  editor.reset('graph'); await editor.load('p'); return { editor, calls };
}

test('keyboard deletion waits for pending generation capture, guarded save, and structural acknowledgement', async () => {
  const first = row('a', 0, 'متن');
  const next = row('b', 1, 'سلام English', null, 'doing');
  const child = row('c', 0, 'child', 'b');
  const capture = deferred(), saving = deferred(), deleting = deferred();
  const events = [];
  const recovery = {
    put(session, page, id, base, revision, content, gen) { events.push(['capture', session, page, id, base, revision, content, gen]); return capture.promise; },
    async clear(session, id, gen) { events.push(['clear', session, id, gen]); },
  };
  const { editor, calls } = await fixture([first, next, child], a => a.kind === 'save_text' ? saving.promise : deleting.promise, recovery);
  editor.collapsed.add('b'); editor.activate('a'); editor.setDraft('a', '');
  const removal = editor.deleteEmptyLeaf('a', true);
  await new Promise(setImmediate);
  assert.deepEqual(events, [['capture', 'graph', 'p', 'a', 'متن', 0, '', 1]]);
  assert.equal(calls.length, 0);
  capture.resolve();
  await new Promise(setImmediate);
  assert.equal(calls[0].action.kind, 'save_text'); assert.equal(calls.length, 1);
  saving.resolve(result({ changed: [{ ...first, content: '' }], revisions: { a: 1 } }));
  await new Promise(setImmediate);
  assert.deepEqual(events.at(-1), ['clear', 'graph', 'a', 1]);
  assert.deepEqual(calls[1], { session: 'graph', page: 'p', action: { kind: 'delete_empty_leaf', id: 'a', forward: true, expected_task: null } });
  assert.equal(editor.activeId, 'a');
  deleting.resolve(result({ removed: ['a'], focus_id: 'b' })); await removal;
  assert.equal(editor.activeId, 'b'); assert.equal(editor.focus.start, 0);
  assert.equal(editor.collapsed.has('b'), true); assert.deepEqual(editor.blocks, [next, child]);
});

test('empty task deletion stops at an uncertain text write and retains the draft', async () => {
  const { editor, calls } = await fixture([row('a', 0, 'before'), row('b', 1, 'task', null, 'todo')], () => new Promise(() => {}));
  editor.activate('b'); editor.setDraft('b', '');
  await assert.rejects(editor.deleteEmptyLeaf('b', false), /acknowledgement timed out/);
  assert.equal(editor.needsReconciliation, true);
  assert.equal(editor.dirty, true); assert.equal(editor.text('b'), ''); assert.equal(editor.activeId, 'b');
  await assert.rejects(editor.deleteEmptyLeaf('b', false), /acknowledgement timed out/);
  assert.deepEqual(calls.map(call => call.action.kind), ['save_text']);
});

test('ineligible structural deletes or server no-ops do not surface as save failures', async () => {
  const { editor, calls } = await fixture([row('a', 0, '', null, 'todo'), row('b', 0, '', 'a'), row('c', 1, '')], () => result());
  editor.collapsed.add('a'); editor.activate('a'); await editor.deleteEmptyLeaf('a', false);
  editor.activate('c'); await editor.deleteEmptyLeaf('c', true);
  assert.equal(calls.length, 0);
  await editor.deleteEmptyLeaf('c', false); // E.g. metadata added outside the current outline DTO.
  assert.equal(calls.length, 1); assert.equal(editor.activeId, 'c'); assert.equal(editor.error, '');
});
