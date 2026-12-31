import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseAdvanced, queryConfig } from '../../config/advanced.mjs';
const baseline = readFileSync(new URL('../../config/advanced.yml', import.meta.url),'utf8');
const cases = JSON.parse(readFileSync(new URL('../../config/test-cases.json', import.meta.url),'utf8'));
for (const c of cases) test(`advanced YAML: ${c.name}`, () => {
  let text = baseline;
  for (const [from,to] of c.replace ?? []) text = text.replace(from,to);
  text += c.append ?? '';
  if (c.expected) assert.deepEqual(Object.values(parseAdvanced(text)),c.expected);
  else assert.throws(() => parseAdvanced(text),/config\/advanced.yml/);
});
test('default values are repository-owned, read-only and support comments, CRLF and reordered leaves', () => {
  assert.deepEqual(queryConfig,{ candidates_per_request:90,auto_scan_requests:3,results_per_page:30 });
  assert.ok(Object.isFrozen(queryConfig));
  assert.deepEqual(parseAdvanced('habits:\r\n  query:\r\n    results_per_page: 30 # matches\r\n    auto_scan_requests: 3\r\n    candidates_per_request: 90\r\n'),queryConfig);
});
