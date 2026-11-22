// Production App/UI with deliberately synthetic responses. Rust tests cover
// occurrence validation, actual transactions, timezone resolution and reopen.
import { preferences } from '../../src/lib/preferences';

export async function verifySnooze({ mountApp, unmount, graphs, calls, switchTo, habitCheckbox, nav, click, until, settle, button, dialog, mark, loseReply, failWrite }) {
  const list = () => document.querySelector('.habits');
  const count = () => document.querySelector('.habit-due-count')?.textContent;
  const ready = value => () => count() === value && !document.querySelector('.stale-count, .habit-due-state');
  const slot = () => document.querySelector('.habit-due-slot').getBoundingClientRect().width;
  const assert = (condition, message) => { if (!condition) throw new Error(message); };
  const appPrefs = { language:'en', calendar:'gregorian', search_mode:'original', theme:'light', habit_timezone:null };
  const originalNow = Date.now;
  const base = Date.parse('2026-11-22T09:00:00Z') / 1000;
  let now = base;
  Date.now = () => now * 1000;
  const a = graphs.get('A'), b = graphs.get('B');
  const fixed = '00000000-0000-4000-8000-000000000001', flexible = '00000000-0000-4000-8000-000000000002';
  const seed = (id, name, mode = 'fixed') => ({ id, revision: 1, definition:{ name, kind:'positive', archived:false,
    schedule:{ anchor:base - 3600, every:1, unit:'days', timezone:'UTC', mode } } });
  a.enabled = b.enabled = true;
  a.habits = [seed(fixed, 'Read a few pages'), seed(flexible, 'Take an evening walk', 'after_completion')];
  b.habits = [seed(fixed, 'Only in graph B')];
  const app = mountApp();
  const row = id => document.getElementById(`habit-${id}`)?.closest('li');
  const action = async (id, label, keyboard = false) => {
    await until(() => row(id)?.querySelector('.row-menu-trigger:not(:disabled)'));
    const trigger = row(id).querySelector('.row-menu-trigger');
    if (keyboard) {
      trigger.focus(); trigger.dispatchEvent(new KeyboardEvent('keydown', {key:'ArrowDown', bubbles:true, cancelable:true}));
    } else trigger.click();
    await until(() => document.querySelector('.row-menu'));
    await click(label, document.querySelector('.row-menu'));
    return trigger;
  };
  const choose = async label => {
    const select = [...dialog().querySelectorAll('select')].find(s => [...s.options].some(o => o.textContent.trim() === label));
    if (select) {
      select.value = [...select.options].find(o => o.textContent.trim() === label).value;
      select.dispatchEvent(new Event('change', { bubbles:true }));
      await settle();
    } else {
      const radio = [...dialog().querySelectorAll('input[type=radio]')].find(r => r.value === label);
      if (radio) { radio.click(); await settle(); }
      else await click(label, dialog());
    }
  };
  const submit = () => dialog().querySelector('button[type=submit]');
  const open = async (id, keyboard = false) => { const trigger = await action(id, 'Snooze', keyboard); await until(() => dialog().open && submit()); return trigger; };
  try {
    window.__stage = 'journal-baseline';
    await until(() => ready('2')() && !!document.querySelector('#page-heading'));
    const geometry = slot();
    await mark('00-journal-before-snooze');
    nav().click(); await until(() => list()?.querySelector('.name'));
    window.__stage = 'open-keyboard-snooze';
    const trigger = await open(fixed, true);
    await until(() => !submit().disabled);
    for (const preset of ['15 minutes', '30 minutes', '1 hour', '3 hours']) assert(dialog().innerText.includes(preset) || [...dialog().querySelectorAll('option')].some(o => o.textContent === preset), `Missing ${preset}`);
    await mark('01-snooze-presets');
    window.__stage = 'custom-duration';
    await choose('Custom Duration');
    const duration = dialog().querySelector('input[inputmode=numeric]');
    for (const value of ['43201', '۹۰']) {
      duration.value = value; duration.dispatchEvent(new Event('input', { bubbles:true }));
      await settle();
      if (value === '43201') assert(submit().disabled, 'duration beyond 30 days must not submit');
    }
    await until(() => !submit().disabled && calls.some(r => r.op === 'snooze_preview' && r.choice.seconds === 5400));
    window.__stage = 'custom-until';
    await choose('Custom Until');
    await until(() => !!dialog().querySelector('.timestamp .clock'));
    await mark('02-custom-until-picker');
    const ts = dialog().querySelector('.timestamp');
    const fields = [...ts.querySelectorAll('.date-fields input'), ts.querySelector('.clock')];
    for (const [i,v] of ['2026','11','23','15:00'].entries()) {
      fields[i].value = v; fields[i].dispatchEvent(new Event('input', { bubbles:true }));
    }
    await until(() => !submit().disabled && calls.some(r => r.op === 'snooze_preview' && r.choice.local === '2026-11-23T15:00:00'));
    assert(/next (fixed |scheduled )?occurrence/i.test(dialog().innerText), 'missing clamped Fixed explanation');
    const requested = calls.findLast(r => r.op === 'snooze_preview');
    assert(requested.choice.kind === 'until' && requested.guard.occurrence === base - 3600, 'preview bound to the displayed occurrence');
    await mark('03-fixed-boundary-preview');
    window.__stage = 'apply-fixed-snooze';
    submit().click();
    await until(() => ready('1')() && !dialog().open && row(fixed)?.innerText.includes('Snoozed'));
    assert(row(fixed).querySelector('.name') && button('Complete',row(fixed)), 'Snoozed positive must stay due and completable');
    assert(document.activeElement === trigger || document.activeElement === row(fixed).querySelector('.row-menu-trigger'), 'focus should return to row menu trigger');
    await mark('04-snoozed-in-due');
    const journal = document.querySelector('.sidebar-top .primary-nav:first-of-type > button:first-of-type');
    journal.click(); await until(() => ready('1')() && !list() && document.querySelector('#page-heading'));
    assert(slot() === geometry, 'Snooze must not shift Sidebar geometry');
    await mark('05-journal-after-snooze');

    window.__stage = 'graphs-and-enable';
    await switchTo('B'); await until(ready('1'));
    nav().click(); await until(() => list()?.innerText.includes('Only in graph B'));
    assert(!list().innerText.includes('Snoozed'), 'same habit ID on graph B did not inherit state');
    await switchTo('A'); await until(ready('1'));
    await click('Settings'); habitCheckbox().click(); await until(() => !nav());
    habitCheckbox().click(); await until(ready('1'));
    document.querySelector('.settings-header button').click(); await settle();
    nav().click(); await until(() => row(fixed)?.innerText.includes('Snoozed'));
    window.__stage = 'failed-write';
    await open(flexible);
    assert(dialog().querySelector('input[type=radio]:checked')?.value === 'Custom Until', 'the preference remembers the option across graph/view remount, not a date');
    assert(!dialog().querySelector('.clock').value, 'remembering an option must not save the custom date');
    await choose('15 minutes'); await until(() => !submit().disabled);
    failWrite(); submit().click(); await until(() => !!dialog().querySelector('.uncertain'));
    assert(count()?.includes('1') && nav().title.includes('unconfirmed') && !a.snoozes.has(flexible), 'failed Snooze cannot confirm a new count or change state');
    await click('Stop retrying and reload (discard form)', dialog());
    await until(() => document.querySelector('.discard-guard[open]'));
    await click('Stop retrying and reload (discard form)', document.querySelector('.discard-guard[open]'));
    await until(() => ready('1')() && !dialog().open);
    window.__stage = 'lost-ack-and-cancel';
    await open(flexible); await choose('15 minutes'); await until(() => !submit().disabled);
    loseReply(); submit().click(); await until(() => !!dialog().querySelector('.uncertain'));
    assert(count()?.includes('1') && nav().title.includes('unconfirmed'), 'lost Snooze reply must not confirm a lower count');
    await click('Retry same mutation', dialog());
    await until(() => ready(undefined)() && !dialog().open && row(flexible)?.innerText.includes('Snoozed'));
    assert(slot() === geometry && a.snoozes.get(flexible).generation === 1, 'zero geometry and retry must not mutate twice');
    await action(fixed, 'Cancel Snooze');
    await until(() => ready('1')() && !row(fixed)?.innerText.includes('Snoozed'));

    window.__stage = 'rtl-dark';
    preferences.set({ ...appPrefs, language:'fa', calendar:'jalali', theme:'dark' }); await settle();
    assert(document.documentElement.dir === 'rtl' && document.documentElement.dataset.theme === 'dark' && ready('۱')() && document.documentElement.scrollWidth <= innerWidth, 'Persian RTL, dark theme, localized active count and horizontal fit');
    await mark('06-persian-rtl-dark');
    preferences.set(appPrefs); await settle();
    journal.click(); await until(() => !list() && !!document.querySelector('#page-heading'));
    window.__stage = 'expiry-while-journal-open';
    now = base + 900;
    window.dispatchEvent(new Event('focus'));
    await until(ready('2'));
    nav().click(); await until(() => row(flexible) && !row(flexible).innerText.includes('Snoozed'));
    window.__result = { ok:true, suite:'persistent habit snooze', checks:['preset options and keyboard row menu','Custom Duration validation and Persian digits','Custom Until conversion and Fixed preview','Due membership, completion availability and focus return','Journal badge before/after','graph isolation and disable/re-enable','remembers last option but not custom date','failed write and acknowledged reload','lost acknowledgement / identical retry / zero geometry','manual cancellation','Persian Jalali RTL dark','expiry reconciliation while Journal is open'] };
  } catch (error) {
    window.__result = { ok:false, stage:window.__stage, error:String(error), stack:error.stack,
      lastOps:calls.slice(-8).map(r => r.op), surface:dialog().open ? dialog().innerText : undefined };
  } finally {
    Date.now = originalNow;
    await unmount(app);
  }
}
