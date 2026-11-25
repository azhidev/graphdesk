import test from 'node:test';
import assert from 'node:assert/strict';
import { keyIntent } from '../../src/lib/editor/keyboard.ts';
import { EditorController } from '../../src/lib/editor/controller.ts';
import { SearchController } from '../../src/lib/search.ts';

test('clearing a search on close or graph handoff invalidates in-flight partial results', async () => {
  const pending = Promise.withResolvers();
  const s = new SearchController((session) => session === 'old' ? pending.promise : Promise.resolve([{id:'new'}]),undefined,0);
  const earlier = s.query('old','desk'); s.reset();
  await s.query('current','ریزی'); pending.resolve([{id:'old'}]); await earlier;
  assert.deepEqual(s.hits,[{id:'new'}]);
  await s.query('current',' '); assert.deepEqual(s.hits,[]);
});
