import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parse } from 'svelte/compiler';
import { translate, statusText } from '../../src/lib/i18n.ts';

const source = path => readFileSync(new URL('../../src/' + path, import.meta.url), 'utf8');
function find(value, predicate, result = []) {
  if (!value || typeof value !== 'object') return result;
  if (predicate(value)) result.push(value);
  for (const child of Object.values(value)) find(child, predicate, result);
  return result;
}
const classes = node => node.attributes?.find(a => a.name === 'class')?.value?.[0]?.data?.split(' ') ?? [];

test('each main workspace explicitly opts into shared frame and heading roles', () => {
  for (const path of ['App.svelte', 'lib/TasksView.svelte', 'lib/habits/HabitsView.svelte']) {
    const ast = parse(source(path), { modern: true });
    assert.equal(find(ast.fragment, node => classes(node).includes('workspace-page')).length, 1, path);
    assert.equal(find(ast.fragment, node => classes(node).includes('workspace-heading')).length, 1, path);
  }
});

test('header labels the same editor error/pending/save state, independently of section', () => {
  const ast = parse(source('App.svelte'), { modern: true });
  const header = find(ast.fragment, node => classes(node).includes('header-status'))[0];
  const label = find(header, node => node.type === 'CallExpression' && node.arguments?.[0]?.value === 'Editor: {status}')[0];
  assert.ok(label, 'visible label, not only an ARIA label or tooltip');
  const status = label.arguments[1].properties.find(p => p.key.name === 'status').value;
  assert.equal(status.type, 'ConditionalExpression');
  assert.equal(status.test.object.name, 'saveView'); assert.equal(status.test.property.name, 'error');
  assert.equal(status.consequent.arguments[0].value, 'Error — save failed');
  assert.equal(status.alternate.callee.name, 'statusText');
  assert.equal(status.alternate.arguments[1].object.name, 'saveView');
  assert.equal(status.alternate.arguments[1].property.name, 'status');
  assert.ok(header.attributes.some(a => a.type === 'ClassDirective' && a.name === 'pending'));
  assert.ok(header.attributes.some(a => a.type === 'ClassDirective' && a.name === 'problem'));
  for (const language of ['en', 'fa']) {
    for (const text of ['Saved', 'Unsaved', 'Saving…', 'Error — save failed']) {
      const localized = statusText(language, text);
      const label = translate(language, 'Editor: {status}', { status: localized });
      assert.ok(label.startsWith(language === 'en' ? 'Editor: ' : 'ویرایشگر: '));
      assert.ok(label.endsWith(localized), 'never replace pending/error text with a generic Saved');
    }
  }
});

test('shared polish retains native disabled and focus rules without dimming aria-disabled editor content', () => {
  const css = source('foundation.css');
  assert.equal((css.match(/--control-line:/g) ?? []).length, 3, 'light, dark and system-dark');
  assert.match(css, /button:disabled\s*\{[^}]*opacity:\s*\.55/);
  assert.match(css, /:focus-visible\s*\{[^}]*outline:\s*2px solid var\(--focus\)/);
  assert.doesNotMatch(css, /\[aria-disabled[^}]+opacity/);
  assert.match(css, /\.workspace-page\s*\{[^}]*var\(--workspace-inset\)/);
  assert.match(css, /\.ui-primary\s*\{[^}]*var\(--selected\)/);
  assert.match(css, /\.ui-quiet\s*\{[^}]*color:\s*var\(--ink\)/);
});
