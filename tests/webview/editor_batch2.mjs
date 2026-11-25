// Actual App/textarea in WebKitGTK; synthetic composition and IPC only.
import './writing_p1.mjs';
import { tick } from 'svelte';

const f = window.writeP1;
const checks = [];
const assert = (name, ok) => { if (!ok) throw Error(name); checks.push(name); };
const row = id => document.querySelector(`[data-block-id=${id}]`);
const popup = () => document.querySelector('.reference-suggestions');
const selected = () => popup()?.querySelector('[aria-selected=true]')?.textContent.trim();
const heading = () => document.querySelector('#page-heading')?.textContent;
const until = async predicate => {
  for (let i = 0; i < 100; i++) {
    await tick(); if (predicate()) return;
    await new Promise(resolve => setTimeout(resolve, 20));
  }
  throw Error('Timed out: ' + predicate);
};
const key = (name, props = {}) => document.activeElement.dispatchEvent(new KeyboardEvent('keydown', { key:name, bubbles:true, cancelable:true, ...props }));
const editCalls = () => f.calls.filter(call => call.cmd === 'editor_apply');
try {
  f.appearance('fa', 'dark');
  await until(() => document.documentElement.dir === 'rtl');
  const rest = row('j0').querySelector('.block-content');
  const restBox = rest.getBoundingClientRect();
  rest.focus();
  assert('resting keyboard focus is visible', getComputedStyle(rest).outlineStyle === 'solid');
  rest.click();
  await until(() => row('j0').querySelector('textarea') === document.activeElement);
  const input = document.activeElement;
  const box = input.getBoundingClientRect();
  assert('one editing surface, no row caret stripe, stable resting/editor box', document.querySelectorAll('.block-row textarea').length === 1 &&
    getComputedStyle(row('j0'), '::before').content === 'none' && box.width === restBox.width && box.height === restBox.height);
  assert('keyboard focus has a layout-neutral native outline', getComputedStyle(input).outlineStyle === 'solid');
  window.__result = { checks };
} catch (error) {
  window.__result = { error: String(error), stack: error.stack, checks };
}
