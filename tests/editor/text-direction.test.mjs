import test from 'node:test';
import assert from 'node:assert/strict';
import { textDirection, resolvedTextDirection } from '../../src/lib/textDirection.ts';

test('typed direction policy defaults to native auto and supports explicit overrides', () => {
  assert.deepEqual(textDirection(), {dir:'auto'});
  for (const policy of ['auto','ltr','rtl']) assert.deepEqual(textDirection(policy),{dir:policy});
});

test('direction attributes contain no alignment, UI preference or content policy', () => {
  assert.deepEqual(Object.keys(textDirection()),['dir']);
  const first=textDirection(); first.dir='rtl';
  assert.deepEqual(textDirection(),{dir:'auto'},'no mutable shared preference');
});

test('reading resolved direction requires a real connected browser element', () => {
  assert.throws(()=>resolvedTextDirection({ownerDocument:{defaultView:null},isConnected:false}),/connected browser element/);
});
