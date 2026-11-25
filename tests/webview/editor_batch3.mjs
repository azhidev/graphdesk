// Actual Svelte editor and WebKitGTK layout, synthetic IPC only.
import './writing_p1.mjs';
import { tick } from 'svelte';

const fixture = window.writeP1;
const checks = [];
const assert = (name, ok) => { if (!ok) throw Error(name); checks.push(name); };
const row = id => document.querySelector(`[data-block-id=${id}]`);
const glyph = id => row(id).querySelector('.block-actions');
const ring = id => getComputedStyle(glyph(id), '::after').borderTopStyle === 'solid';
const geometry = id => {
  const text = row(id).querySelector('.block-content,textarea').getBoundingClientRect();
  return JSON.stringify([text.x,text.y,text.width,text.height]);
};
const wait = async predicate => {
  for (let i = 0; i < 100; i++) {
    await tick(); if (predicate()) return;
    await new Promise(resolve => setTimeout(resolve,20));
  }
  throw Error('Timed out: ' + predicate);
};
const key = (name, props = {}) => document.activeElement.dispatchEvent(new KeyboardEvent('keydown', { key:name, bubbles:true, cancelable:true, ...props }));
try {
  fixture.appearance('fa','dark');
  await wait(() => document.documentElement.dir === 'rtl' && document.documentElement.dataset.theme === 'dark');
  const before = geometry('j2');
  assert('ordinary and expanded rows have no halo', !ring('j0') && !ring('j2'));
  row('j2').querySelector('.disclosure').click(); await wait(() => !row('j3'));
  assert('collapsed parent has ring with unchanged text geometry in dark RTL', ring('j2') && geometry('j2') === before);
  row('j2').querySelector('.disclosure').click(); await wait(() => row('j3'));
  assert('expansion removes halo without changing text geometry', !ring('j2') && geometry('j2') === before);
  glyph('j3').click(); await wait(() => document.querySelector('.block-actions-menu:popover-open [data-action=delete]'));
  document.querySelector('.block-actions-menu:popover-open [data-action=delete]').click();
  // This synthetic transport requires confirmation only for subtrees; the
  // authoritative production deletion rules are unchanged and tested separately.
  await wait(() => !row('j3') && !row('j2').querySelector('.disclosure'));
  assert('removing the last child clears collapse affordances', !ring('j2'));
  window.__result = { checks };
} catch (error) { window.__result = { error:String(error), stack:error.stack, checks }; }
