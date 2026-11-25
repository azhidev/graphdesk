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
