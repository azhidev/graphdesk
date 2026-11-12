import test from 'node:test';
import assert from 'node:assert/strict';
import { anchoredPosition, compactSurfaceFits } from '../../src/lib/habits/position.ts';

test('compact entry requires short content and comfortable viewport space, not clamped height', () => {
  assert.equal(compactSurfaceFits({ width:440,height:240 }, { width:1300,height:1000 }), true);
  assert.equal(compactSurfaceFits({ width:440,height:480 }, { width:1300,height:1000 }), true);
  for (const height of [481, 720, 840, 1100]) assert.equal(compactSurfaceFits({ width:440,height }, { width:1300,height:1000 }), false);
  assert.equal(compactSurfaceFits({ width:440,height:360 }, { width:1300,height:500 }), false);
  assert.equal(compactSurfaceFits({ width:440,height:240 }, { width:470,height:1000 }), false);
  assert.equal(compactSurfaceFits({ width:0,height:0 }, { width:1300,height:1000 }), false);
});

const rect = { left: 100, right: 140, top: 80, bottom: 112 };
const size = { width: 180, height: 160 };
const viewport = { width: 800, height: 600 };

test('anchored surfaces align to logical start in LTR and RTL', () => {
  assert.deepEqual(anchoredPosition(rect, size, viewport, false), { left: 100, top: 120 });
  assert.deepEqual(anchoredPosition({ ...rect, left: 300, right: 340 }, size, viewport, true), { left: 160, top: 120 });
});

test('both inline edges clamp to an eight-pixel viewport margin', () => {
  for (const rtl of [false, true]) {
    assert.equal(anchoredPosition({ ...rect, left: -20, right: 20 }, size, viewport, rtl).left, 8);
    assert.equal(anchoredPosition({ ...rect, left: 780, right: 820 }, size, viewport, rtl).left, 612);
  }
});

test('surfaces flip above when below does not fit, retaining an anchor gap', () => {
  assert.deepEqual(anchoredPosition({ ...rect, top: 500, bottom: 532 }, size, viewport, false), { left: 100, top: 332 });
  assert.equal(anchoredPosition(rect, size, { ...viewport, height: 280 }, false).top, 112);
});

test('a surface that fits below at the exact margin does not flip', () => {
  assert.equal(anchoredPosition({ ...rect, top: 392, bottom: 424 }, size, viewport, false).top, 432);
});

test('resize recomputes alignment and vertical placement without cached coordinates', () => {
  const anchor = { left: 500, right: 540, top: 300, bottom: 332 };
  assert.deepEqual(anchoredPosition(anchor, size, viewport, false), { left: 500, top: 340 });
  assert.deepEqual(anchoredPosition(anchor, size, { width: 600, height: 400 }, false), { left: 412, top: 132 });
  assert.deepEqual(anchoredPosition(anchor, size, { width: 600, height: 400 }, true), { left: 360, top: 132 });
});

test('oversized surfaces remain pinned to the margin for caller-provided scrolling', () => {
  assert.deepEqual(anchoredPosition(rect, { width: 1000, height: 900 }, viewport, false), { left: 8, top: 8 });
  assert.deepEqual(anchoredPosition(rect, size, { width: 16, height: 16 }, true), { left: 8, top: 8 });
});

test('offscreen anchors and fractional geometry produce bounded fresh positions', () => {
  assert.deepEqual(anchoredPosition({ left: -100, right: -60, top: -100, bottom: -68 }, size, viewport, false), { left: 8, top: 8 });
  assert.deepEqual(anchoredPosition({ left: 100.5, right: 140.5, top: 80.25, bottom: 112.25 }, size, viewport, false), { left: 100.5, top: 120.25 });
  assert.deepEqual(anchoredPosition({ left: 900, right: 940, top: 700, bottom: 732 }, size, viewport, true), { left: 612, top: 432 });
});
