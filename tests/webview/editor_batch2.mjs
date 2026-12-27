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
  function enter(value) {
    input.value = value; input.setSelectionRange(value.length, value.length);
    input.dispatchEvent(new InputEvent('input', { bubbles:true }));
  }
  function select(start, end = start) {
    input.setSelectionRange(start, end, 'backward');
    input.dispatchEvent(new Event('select', { bubbles:true }));
  }
  const mixed = 'یادداشت English [[Small';
  enter(mixed); await until(() => selected() === 'Small observations');
  assert('active suggestion is connected to the focused RTL textbox', input.getAttribute('aria-activedescendant') === popup().querySelector('[aria-selected=true]').id && getComputedStyle(input).direction === 'rtl');
  select(0, 3); await until(() => !popup());
  assert('selection closes the popup without moving the native selection', input.selectionStart === 0 && input.selectionEnd === 3 && input.selectionDirection === 'backward');
  select(mixed.length); await until(popup);
  document.querySelector('.page-actions').focus(); await until(() => !popup());
  assert('blur dismisses without stealing focus or changing text', document.activeElement.matches('.page-actions') && input.value === mixed);
  input.focus(); enter(mixed);
  await until(popup);
  input.dispatchEvent(new CompositionEvent('compositionstart', { bubbles:true }));
  await until(() => !popup());
  assert('composition Enter and Alt+Left are not consumed', key('Enter', { isComposing:true }) && key('ArrowLeft', { altKey:true, keyCode:229 }));
  enter('یادداشت English [[missing');
  assert('preedit kept only in native input while composing', !popup() && f.stored()[0].content !== input.value);
  input.dispatchEvent(new CompositionEvent('compositionend', { bubbles:true }));
  await tick(); assert('empty results remain dismissed', !popup());
  enter(mixed); await until(popup);
  assert('Enter is consumed by completion, including held repeat', !key('Enter') && !key('Enter', { repeat:true }));
  await until(() => !popup());
  assert('same textarea retains focus and exact UTF-16 caret after acceptance', document.activeElement === input && input.value === 'یادداشت English [[Small observations]]' && input.selectionStart === input.value.length);
  assert('acceptance never dispatched split', !editCalls().some(c => c.args.action.kind === 'split'));
  key('Enter'); await until(() => row('split-block'));
  assert('the next ordinary Enter still splits', editCalls().some(c => c.args.action.kind === 'split'));

  const journal = heading();
  [...document.querySelectorAll('.page-list button')].find(b => b.textContent.includes('Dense writing notes')).click();
  await until(() => heading() === 'Dense writing notes');
  row('d0').querySelector('.block-content').click(); await until(() => document.activeElement === row('d0').querySelector('textarea'));
  assert('Alt+Left is claimed from a textarea', !key('ArrowLeft', { altKey:true }));
  await until(() => heading() === journal && !document.querySelector('.notes-view').matches('[aria-busy=true]'));
  key('k', { ctrlKey:true }); await until(() => document.activeElement.id === 'search');
  assert('Alt+Right is claimed from the search field', !key('ArrowRight', { altKey:true }));
  await until(() => heading() === 'Dense writing notes' && !document.querySelector('.notes-view').matches('[aria-busy=true]'));
  key('p', { ctrlKey:true }); await until(() => document.querySelector('dialog[open]'));
  key('ArrowLeft', { altKey:true }); await tick();
  assert('modal remains open and history does not move', !!document.querySelector('dialog[open]') && heading() === 'Dense writing notes');
  key('Escape'); await until(() => !document.querySelector('dialog[open]'));
  key('ArrowLeft', { altKey:true }); await until(() => heading() === journal);
  assert('history works again after modal close', heading() === journal);
  window.__result = { checks };
} catch (error) {
  window.__result = { error: String(error), stack: error.stack, checks };
}
