import test from 'node:test';
import assert from 'node:assert/strict';
import { customAnalyticsPeriod, analyticsDayLabel } from '../../src/lib/habits/analytics-dates.ts';
import { definitionInput } from '../../src/lib/habits/forms.ts';

test('Gregorian and Jalali inputs refer to the same inclusive analytics days', () => {
  const g = customAnalyticsPeriod({year:2024,month:3,day:20}, {year:2024,month:3,day:21}, 'gregorian');
  assert.deepEqual(g, {kind:'custom', start:'2024-03-20', end:'2024-03-21'});
  assert.deepEqual(customAnalyticsPeriod({year:1403,month:1,day:1}, {year:1403,month:1,day:2}, 'jalali'), g);
  assert.equal(analyticsDayLabel(g.start,'jalali','fa'), '۱۴۰۳/۰۱/۰۱');
  assert.equal(analyticsDayLabel('1799-12-31','jalali','en'), '1799-12-31');
  assert.throws(() => customAnalyticsPeriod({year:1403,month:7,day:31}, {year:1403,month:8,day:1}, 'jalali'));
});

test('existing habit form preserves explicitly stored metadata but does not infer opt-in from its anchor', () => {
  const draft = { name:'Water',kind:'positive',anchor:'2024-03-20T09:30:00Z',every:1,unit:'days',mode:'fixed',zone:'UTC',native_notifications:false };
  const definition = definitionInput(draft,null);
  assert.equal(definition.due_clock,undefined);
  assert.equal(definitionInput(draft,{definition:{...definition,due_clock:'09:30:00'}}).due_clock,'09:30:00');
  assert.equal(definitionInput(draft,{definition:{...definition,kind:'negative',schedule:null,negative_timezone:'Asia/Tehran'}}).negative_timezone,'Asia/Tehran');
});
