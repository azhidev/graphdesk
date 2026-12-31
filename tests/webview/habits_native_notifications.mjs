// Production App/UI and synthetic IPC only. No system notifications are sent.
import { emit } from '@tauri-apps/api/event';

export async function verifyNativeNotifications({ mountApp, unmount, graphs, calls, switchTo, nav, click, until, settle, button, dialog, input, mark, nativeAttempts,
  getStored, getSession, setFocused, setAvailable, interceptDispatch }) {
  const assert = (condition, message) => { if (!condition) throw new Error(message); };
  const realNow = Date.now;
  let now = Date.parse('2026-11-22T09:00:00Z') / 1000;
  Date.now = () => now * 1000;
  const a = graphs.get('A'), b = graphs.get('B');
  a.enabled = b.enabled = true;
  const seed = (name, optIn, anchor = now - 300) => ({ id:crypto.randomUUID(), revision:1, definition:{ name, kind:'positive', archived:false, native_notifications:optIn,
    schedule:{ anchor, every:1, unit:'days', timezone:'UTC', mode:'fixed' } } });
  a.habits = [seed('Stretch for five minutes', false)];
  b.habits = [seed('Only in graph B', false), seed('Future habit in graph B', true, now + 600)];
  const app = mountApp();
  const list = () => document.querySelector('.habits');
  const count = () => document.querySelector('.habit-due-count')?.textContent;
  const ready = value => () => count() === value && !document.querySelector('.stale-count, .habit-due-state');
  const settings = () => document.querySelector('.settings-dialog');
  const section = () => settings().querySelector('.habit-notification-settings');
  const policy = () => document.querySelector('#habit-notification-policy');
  const names = () => section().querySelector('.habit-notification-names input');
  const optIn = () => dialog().querySelector('.desktop-notifications input');
  const lastAttempt = () => nativeAttempts.at(-1);
  const unavailable = () => section().querySelector('[role="status"]');
  const select = async (control, value) => {
    control.value = value;
    control.dispatchEvent(new Event('change', { bubbles:true }));
    await settle();
  };
  const openNotifications = async () => {
    await click('Settings');
    assert(settings().open, 'Settings did not open');
    if (!section().open) section().querySelector('summary').click();
    await until(() => section().open && !policy().disabled);
    section().scrollIntoView({ block:'nearest' });
    await settle();
  };
  const closeSettings = async () => { settings().querySelector('.settings-header button').click(); await settle(); };
  const wake = () => { now += 60; window.dispatchEvent(new Event('focus')); };
  try {
    window.__stage = 'global defaults';
    await until(() => ready('1')() && document.querySelector('#page-heading'));
    assert(nativeAttempts.length === 0, 'due but not opted in must not attempt desktop delivery');
    await openNotifications();
    assert(policy().value === 'always' && !names().checked && !unavailable(), 'global default delivers even while focused but excludes names');
    assert(section().querySelector('#habit-notification-privacy').textContent.includes('lock screen'), 'privacy warning missing');
    await mark('01-global-defaults-privacy-off');
    await closeSettings();

    window.__stage = 'positive habit opt-in';
    nav().click(); await until(() => list()?.querySelector('.name'));
    await click('New habit'); await until(() => dialog().open && optIn() && dialog().querySelector('.timestamp .preview'));
    assert(!optIn().checked, 'new positive habits require an explicit opt-in');
    await input('Name', 'Read a few pages');
    await input('Kind', 'negative'); assert(!optIn(), 'negative habits cannot opt in');
    await input('Kind', 'positive'); await until(() => optIn() && !button('Save habit').disabled);
    assert(!optIn().checked, 'changing kind must not opt the habit in');
    optIn().click();
    optIn().closest('.desktop-notifications').scrollIntoView({ block:'center' });
    await settle(); await mark('02-positive-habit-opt-in');
    await click('Save habit'); await until(() => !dialog().open && ready('2')() && nativeAttempts.length === 1);
    const created = a.habits.find(h => h.definition.name === 'Read a few pages');
    assert(created?.definition.native_notifications === true, 'checked value did not reach the scoped create IPC');
    assert(lastAttempt().data === 'queued' && !lastAttempt().names && lastAttempt().ids.join() === created.id,
      'focused Always should queue only the opted-in habit with privacy off');

    window.__stage = 'privacy opt-in';
    await openNotifications();
    names().click(); await until(() => getStored().habit_notification_names === true && !names().disabled);
    assert(names().checked && policy().value === 'always', 'privacy and foreground policies must be independent');
    await mark('03-privacy-on');
    const named = seed('Refill the bird feeder', true);
    a.habits.push(named); wake();
    await until(() => nativeAttempts.length === 2 && ready('3')());
    assert(lastAttempt().data === 'queued' && lastAttempt().names && !lastAttempt().grouped && lastAttempt().ids.join() === named.id, 'only an explicitly named individual delivery may include a name');

    window.__stage = 'foreground setting';
    const racing = seed('Archive before desktop dispatch', true), catchUp = seed('Take an evening walk', true);
    a.habits.push(racing, catchUp);
    await select(policy(), 'unfocused');
    await until(() => getStored().habit_notification_policy === 'unfocused' && !policy().disabled && nativeAttempts.length === 3 && ready('5')());
    assert(names().checked && lastAttempt().data === 'deferred' && lastAttempt().ids.length === 0, 'unfocused policy must defer without claiming or changing the in-app total');
    await mark('04-foreground-unfocused');
    await closeSettings();

    window.__stage = 'blur catch-up revalidation';
    // Change the graph after a scan found work but before the dispatch handles
    // it. Without candidate IDs on IPC, the mock must recompute at dispatch.
    interceptDispatch(() => { racing.definition.archived = true; });
    setFocused(false); await emit('tauri://blur');
    await until(() => nativeAttempts.length === 4);
    assert(lastAttempt().data === 'queued' && lastAttempt().grouped && !lastAttempt().names && lastAttempt().ids.join() === catchUp.id,
      'blur should revalidate and group generically, even when only one habit remains and names are enabled');

    window.__stage = 'system notifications unavailable';
    setAvailable(false);
    const pending = seed('Water the basil', true);
    a.habits.push(pending); wake();
    await until(() => nativeAttempts.length === 5 && ready('5')());
    await openNotifications();
    assert(lastAttempt().data === 'unavailable' && lastAttempt().ids.length === 0, 'unavailable service must not claim the pending occurrence');
    await until(() => unavailable()?.textContent.includes('In-app reminders still work.'));
    assert(ready('5')(), 'unavailable native delivery must not degrade the in-app count');
    await mark('05-system-notifications-unavailable');

    window.__stage = 'scope native click to the active graph and normal guards';
    const previousSession = getSession();
    await closeSettings(); await switchTo('B'); await until(ready('1'));
    const activeSession = getSession();
    assert(previousSession !== activeSession, 'graph switch must change session');
    await emit('habits-native-open', previousSession); await settle();
    assert(!list() && document.querySelector('#page-heading')?.textContent === 'Page B', 'old notification must neither navigate nor switch graphs');
    await openNotifications();
    await emit('habits-native-open', activeSession); await settle();
    assert(settings().open && !list(), 'current notification must not dismiss settings or navigate underneath it');
    await closeSettings();
    await emit('habits-native-open', activeSession);
    await until(() => list()?.querySelector('.name'));
    assert(list().querySelector('[aria-pressed="true"]')?.textContent === 'Due and negative' && list().textContent.includes('Only in graph B') && !list().textContent.includes('Future habit'), 'current notification must open only the active graph’s Due view');
    await mark('06-mocked-click-active-graph-due');
    await click('New habit'); await input('Name', 'Keep this draft');
    await emit('habits-native-open', activeSession); await settle();
    assert(dialog().open && dialog().querySelector('input')?.value === 'Keep this draft', 'notification navigation must not discard a dirty form');
    await click('Cancel', dialog()); await click('Discard form', dialog());

    window.__stage = 'Persian RTL dark';
    await switchTo('A'); await until(ready('5')); await openNotifications();
    await select(document.getElementById('settings-theme'), 'dark');
    await select(settings().querySelector('select:has(option[value="fa"])'), 'fa');
    assert(document.documentElement.dir === 'rtl' && document.documentElement.dataset.theme === 'dark' && ready('۵')(), 'Persian RTL dark and localized reminder count');
    await until(() => section().querySelector('summary').textContent.includes('اعلان‌های دسکتاپ') && unavailable()?.textContent.includes('در دسترس نیست'));
    assert(names().checked && policy().value === 'unfocused', 'changing theme or language must preserve notification settings');
    await mark('07-persian-rtl-dark');

    window.__result = { ok:true, suite:'native habit notifications', checks:[
      'global defaults: Always, private names, no native attempt without habit opt-in',
      'positive explicit opt-in persisted via create, no control for negative habits',
      'privacy opt-in saved independently of foreground policy; mock individual Always delivery includes names only when opted in',
      'foreground deferral neither claims nor changes the in-app count',
      'Tauri blur triggers revalidation at dispatch and grouped generic catch-up even for a single eligible habit with names enabled',
      'unavailable service leaves in-app reminder count and settings usable',
      'Persian RTL dark settings and localized count',
      'mocked click ignores stale sessions, opens the active graph’s Due view, and respects Settings and dirty-form guards',
    ] };
  } catch (error) {
    window.__result = { ok:false, error:String(error), stack:error.stack, stage:window.__stage,
      recentOps:calls.slice(-10).map(r => r.op), attempts:nativeAttempts.map(a => ({ status:a.data, claimed:a.ids.length, names:a.names })) };
  } finally {
    Date.now = realNow;
    await unmount(app);
  }
}
