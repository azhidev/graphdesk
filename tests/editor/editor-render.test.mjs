import test from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { EditorController } from '../../src/lib/editor/controller.ts';

// Use the existing Svelte/Vite compiler, without a server listener or DOM library.
// This checks rendered markup/CSS applicability, not WebKit paint or native input.
const server = () => createServer({ server: { middlewareMode: true, hmr: false, watch: null }, logLevel: 'error',
  plugins: [{ name: 'editor-ssr-no-watch', configResolved(config) { config.server.watch = null; } }] });

test('pending editor markup retains readable text and correct availability at 5,000 blocks', async () => {
  const vite = await server();
  try {
    const { default: PageEditor } = await vite.ssrLoadModule('/src/lib/editor/PageEditor.svelte');
    const { render } = await vite.ssrLoadModule('svelte/server');
    const editor = new EditorController({});
    editor.blocks = Array.from({ length: 5000 }, (_, position) => ({
      id: `b${position}`, page_id: 'page', parent_id: null, position, content: `English فارسی ${position}`, task_status: null,
    }));
    editor.activeId = 'b1';
    editor.canUndo = true; editor.canRedo = false;
    const props = { editor, revision: 0, rowsRevision: 0, pages: [], references: [], onReference() {} };
    for (const busy of [false, true, false]) {
      editor.working = busy;
      const { body } = render(PageEditor, { props });
      assert.match(body, new RegExp(`aria-busy="${busy}"`));
      const buttons = [...body.matchAll(/<button\b([^>]*class="block-content[^>]*)>(.*?)<\/button>/gs)];
      assert.equal(buttons.length, 4999);
      for (const [, attributes, text] of buttons) {
        assert.match(attributes, new RegExp(`aria-disabled="${busy}"`));
        assert.doesNotMatch(attributes, /(?:^|\s)disabled(?:\s|=|$)/, 'document text must not acquire button:disabled dimming');
        assert.match(text, /English فارسی/);
      }
      assert.match(body, /data-block-id="b4999"/);
      const textarea = body.match(/<textarea\b([^>]*)>/)[1];
      assert.equal(/(?:^|\s)readonly(?:\s|=|$)/.test(textarea), busy, 'active input must remain read-only during structural IO');
      assert.equal((body.match(/data-block-id=/g) ?? []).length, 5000);
      const toolbar = body.match(/<div id="editor-toolbar"[\s\S]*?<\/div>\s*<\/div>/)[0];
      assert.match(toolbar, /class="page-actions /, 'history/rename route remains discoverable in the compact header');
      assert.doesNotMatch(toolbar, />Undo<|>Redo</, 'no permanent history toolbar');
      assert.match(body, /aria-haspopup="menu"/);
      const compactTasks = [...body.matchAll(/<button\b[^>]*class="([^"]*)"/g)].filter(([, classes]) =>
        ['task-status', 'compact'].every(name => classes.split(/\s+/).includes(name)));
      assert.equal(compactTasks.length, 5000,
        'fixed compact task controls must not be inserted only on activation');
      assert.equal((body.match(/class="block-actions-menu /g) ?? []).length, 1, 'one shared contextual menu, not a popover per row');
      assert.doesNotMatch(body, /class="status-menu /, 'editor task triggers reuse the shared menu');
      assert.doesNotMatch(body, /<select\b/, 'task status must use the compact popover');
    }
  } finally { await vite.close(); }
});

test('empty and final-newline resting text preserve a display line without changing editor content', async () => {
  const vite = await server();
  try {
    const { default: BlockRow } = await vite.ssrLoadModule('/src/lib/editor/BlockRow.svelte');
    const { render } = await vite.ssrLoadModule('svelte/server');
    for (const content of ['', 'one line\n', 'فارسی English\nsecond line\n']) {
      const editor = new EditorController({});
      const block = { id:'b', page_id:'page', parent_id:null, position:0, content, task_status:null };
      editor.blocks = [block];
      const { body } = render(BlockRow, { props: { row:{block,depth:2,hasChildren:false}, editor, text:content,
        active:false,busy:false,composing:false,collapsed:false,focus:null,pages:[] } });
      assert.ok(body.includes('\u200b'), 'display-only final-line sentinel');
      assert.match(body, /dir="auto"/);
      assert.equal(editor.text('b'), content, 'never insert a sentinel or bidi marker into a draft');
      assert.equal(block.content, content);
    }
  } finally { await vite.close(); }
});

test('empty documents and blocks have accessible names but no visible placeholder', async () => {
  const vite = await server();
  try {
    const { default: PageEditor } = await vite.ssrLoadModule('/src/lib/editor/PageEditor.svelte');
    const { render } = await vite.ssrLoadModule('svelte/server');
    const editor = new EditorController({});
    const block = { id:'a', page_id:'page', parent_id:null, position:0, content:'', task_status:null };
    const props = { editor, revision:0, rowsRevision:0, pages:[], references:[], onReference() {} };
    let body = render(PageEditor, { props }).body;
    assert.match(body, /data-block-id="empty-page"/);
    assert.match(body, /aria-label="Empty block — click to edit"/);
    assert.doesNotMatch(body, /placeholder|Write a note/);
    const populated = new EditorController({}); populated.blocks = [block]; populated.activeId = 'a';
    body = render(PageEditor, { props:{...props,editor:populated} }).body;
    assert.match(body, /<textarea\b[^>]*aria-label="Block text"[^>]*><\/textarea>/);
    assert.doesNotMatch(body, /placeholder|Write a note/);
    assert.equal(populated.text('a'), '');
    const multi = new EditorController({}); multi.blocks = [block, { ...block, id:'b', position:1, content:'Existing note' }];
    body = render(PageEditor, { props:{ ...props, editor:multi } }).body;
    assert.match(body, /aria-label="Empty block — click to edit"/);
    assert.doesNotMatch(body, /writing-placeholder|Write a note…/);
    assert.equal(multi.text('a'), '');
  } finally { await vite.close(); }
});

test('collapse arrows never acquire native disabled styling; only deeper rows have guides', async () => {
  const vite = await server();
  try {
    const { default: BlockRow } = await vite.ssrLoadModule('/src/lib/editor/BlockRow.svelte');
    const { render } = await vite.ssrLoadModule('svelte/server');
    const editor = new EditorController({});
    const block = { id:'parent', page_id:'page', parent_id:null, position:0, content:'فارسی / English', task_status:null };
    editor.blocks = [block];
    for (const depth of [0, 1, 2, 3]) for (const busy of [false, true]) {
      const { body } = render(BlockRow, { props: { row:{block,depth,hasChildren:true}, editor, text:block.content,
        active:false,busy,composing:false,collapsed:false,focus:null,pages:[] } });
      const classes = body.match(/class="([^"]*block-row[^"]*)"/)[1].split(/\s+/);
      assert.equal(classes.includes('nested'), depth > 1);
      const arrow = body.match(/<button\b([^>]*class="disclosure[^>]*)>/)[1];
      assert.doesNotMatch(arrow, /(?:^|\s)disabled(?:\s|=|$)/);
      assert.match(arrow, /aria-expanded="true"/);
      assert.match(arrow, /aria-label="Collapse children"/);
      assert.match(body, /dir="auto"/);
    }
    // The busyControl action's capture guard is exercised by busy.test.mjs and
    // the browser correction probe; SSR cannot execute client actions.
  } finally { await vite.close(); }
});
