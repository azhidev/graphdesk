import { readFileSync } from 'node:fs';

/** Deliberately restricted YAML, not a general YAML interpreter. No tags,
 * aliases, flow collections, coercion or constructors. Kept in parity with
 * advanced.rs by the shared configuration test corpus.
 * @param {string} text */
export function parseAdvanced(text) {
  /** @returns {never} */
  const fail = () => { throw new Error('config/advanced.yml: expected habits.query with unique required integer keys; candidates 1..90, requests 1..5, results 1..100 and results <= candidates'); };
  const lines = text.split(/\r?\n/).map(line => line.replace(/(^|[ \t])#[\s\S]*$/, '').replace(/[ \t]+$/, '')).filter(line => line.length);
  if (lines.shift() !== 'habits:' || lines.shift() !== '  query:') fail();
  /** @type {Record<string, number>} */
  const values = {};
  const bounds = { candidates_per_request: 90, auto_scan_requests: 5, results_per_page: 100 };
  for (const line of lines) {
    const match = /^    (candidates_per_request|auto_scan_requests|results_per_page): ([0-9]+)$/.exec(line);
    if (!match || Object.hasOwn(values, match[1])) fail();
    const key = match[1], value = Number(match[2]);
    if (!Number.isSafeInteger(value) || value < 1 || value > bounds[/** @type {keyof typeof bounds} */ (key)]) fail();
    values[key] = value;
  }
  if (Object.keys(values).length !== 3 || values.results_per_page > values.candidates_per_request) fail();
  return Object.freeze({ candidates_per_request: values.candidates_per_request, auto_scan_requests: values.auto_scan_requests, results_per_page: values.results_per_page });
}

export const queryConfig = parseAdvanced(readFileSync(new URL('./advanced.yml', import.meta.url), 'utf8'));
