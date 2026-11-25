// Compiled App and actual WebKit controls, synthetic IPC/IME events.
import './writing_p1.mjs';
import { tick } from 'svelte';

const checks = [];
const assert = (name, ok) => { if (!ok) throw Error(name); checks.push(name); };
const until = async predicate => {
  for (let i = 0; i < 100; i++) {
    await tick(); if (predicate()) return;
    await new Promise(resolve => setTimeout(resolve, 20));
  }
  throw Error(`Timed out: ${predicate}`);
};
const row = id => document.querySelector(`[data-block-id=${id}]`);
const press = (code, extra = {}) => document.activeElement.dispatchEvent(new KeyboardEvent('keydown', {
  bubbles:true, cancelable:true, key:code === 'BracketLeft' ? '{' : '}', code, ctrlKey:true, shiftKey:true, ...extra,
}));
try {
  row('j1').querySelector('.block-content').click();
  await until(() => row('j1').querySelector('textarea') === document.activeElement);
  const input = document.activeElement;
  input.value += ' [[Small'; input.setSelectionRange(input.value.length,input.value.length);
  input.dispatchEvent(new InputEvent('input',{ bubbles:true }));
  await until(() => document.querySelector('.reference-suggestions'));
  press('BracketLeft'); await tick();
  assert('autocomplete continues without collapsing the parent', row('j2') && document.querySelector('.reference-suggestions'));
  input.dispatchEvent(new CompositionEvent('compositionstart',{ bubbles:true }));
  await tick();
  assert('composing chord is not consumed and does not collapse', press('BracketLeft',{ isComposing:true }) && row('j2'));
  input.dispatchEvent(new CompositionEvent('compositionend',{ bubbles:true })); await tick();
  input.setSelectionRange(1,4,'backward'); input.dispatchEvent(new Event('select',{ bubbles:true }));
  await until(() => !document.querySelector('.reference-suggestions'));
  press('BracketLeft',{ repeat:true }); await tick();
  assert('repeat does not collapse', row('j2'));
  press('BracketLeft'); await until(() => !row('j2'));
  assert('collapse preserves native backward selection and shows the halo', document.activeElement === input && input.selectionStart === 1 && input.selectionEnd === 4 && input.selectionDirection === 'backward' && row('j1').querySelector('.block-actions.collapsed'));
  press('BracketRight'); await until(() => row('j2'));
  assert('expand clears the halo and retains focus', document.activeElement === input && !row('j1').querySelector('.block-actions.collapsed'));
  document.querySelector('#search-entry').click(); await until(() => document.activeElement.id === 'search');
  assert('search field does not consume editor chord', press('BracketLeft') && row('j2'));
  window.__result = { checks };
} catch (error) { window.__result = { error:String(error), stack:error.stack, checks }; }
