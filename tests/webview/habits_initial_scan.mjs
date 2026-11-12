// Actual App navigation + compiled View lifecycle. Synthetic IPC only, no Refresh workaround.
import { mount, unmount } from 'svelte';
import StartupFixture from './HabitsStartupFixture.svelte';
import { queryConfig } from '#habits-query-config';

export async function verifyInitialScan({ mountApp, calls, graphs, switchTo, habitCheckbox, nav, click, until, settle }) {
  const trace = [], checks = [];
  globalThis.__scanProbe = (event, state) => trace.push({ event, ...state });
  const assert = (value, label) => { if (!value) throw Error(label); checks.push(label); };
  const gate = () => { let resolve; const promise = new Promise(r => resolve = r); return { promise, resolve }; };
  const row = id => ({ id, revision: 0, definition: { name: id, kind: 'negative', archived: false, schedule: null } });
  const page = (ids = [], after = null, exhausted = true) => ({ type: 'page', data: { habits: ids.map(row), statuses: [], after, exhausted, examined: ids.length } });
  let app, fixture, target;
  async function dispose() {
    if (fixture) { await unmount(fixture); fixture = null; target.remove(); await settle(); }
  }
  async function view(initiallyLocked, reply = graph => page([graph])) {
    await dispose();
    const reads = [];
    const clients = Object.fromEntries(['A', 'B'].map(graph => [graph, { request: request => {
      reads.push({ graph, ...structuredClone(request) });
      return Promise.resolve().then(() => reply(graph, request, reads.length));
    } }]));
    target = document.createElement('div'); document.body.append(target);
    fixture = mount(StartupFixture, { target, props: { clients, initiallyLocked } });
    await settle();
    return reads;
  }
  async function toggle() { fixture.lock(true); await settle(); fixture.lock(false); await settle(); }
  try {
    window.__stage = 'initial-scan:normal-App-locked-navigation';
    app = mountApp();
    await until(() => habitCheckbox() && !habitCheckbox().disabled);
    await click('Settings'); habitCheckbox().click(); await until(nav);
    document.querySelector('.settings-header button').click(); await settle();
    assert(calls.filter(r => r.op === 'query').length === 0, 'No Habits request before entry');
    nav().click();
    await until(() => document.querySelector('.habits .empty'));
    assert(calls.filter(r => r.op === 'query').length === 1, 'Normal App entry initializes once without Refresh');
    assert(trace.find(e => e.event === 'view.mount')?.disabled === true, 'Actual App mounts Habits under its navigation lock');
    const queryIndex = trace.findIndex(e => e.event === 'ipc.query');
    const lastLock = trace.slice(0, queryIndex).filter(e => e.event === 'app.lock' || e.event === 'app.unlock').at(-1);
    assert(queryIndex >= 0 && lastLock?.event === 'app.unlock', 'No premature request before App releases navigation lock');
    assert(trace.filter(e => e.event === 'controller.load').every(e => e.enabled), 'Startup load uses the enabled controller');
    // Real App/host graph lifecycle, not just a changed client prop.
    graphs.get('B').enabled = true;
    await switchTo('B'); nav().click(); await until(() => document.querySelector('.habits .empty'));
    await switchTo('A'); nav().click(); await until(() => document.querySelector('.habits .empty'));
    const queries = trace.filter(e => e.event === 'ipc.query');
    assert(queries.map(e => e.graph).join() === 'A,B,A', 'A→B→A initializes only each current App graph lifecycle');
    assert(new Set(queries.map(e => e.session)).size === 3, 'Returning to A uses a fresh captured session');
    await unmount(app); app = null; await settle();

    window.__stage = 'initial-scan:compiled-View-lifecycle';
    let reads = await view(false);
    assert(reads.length === 1 && target.textContent.includes('A'), 'Unlocked mount initializes once');
    await toggle(); await toggle();
    assert(reads.length === 1, 'Repeated lock/unlock does not refresh initialized view');

    reads = await view(true);
    assert(reads.length === 0, 'Locked mount issues no request');
    fixture.lock(false); await settle();
    assert(reads.length === 1 && target.textContent.includes('A'), 'Unlock consumes retained startup intent exactly once');
    await toggle();
    assert(reads.length === 1, 'Acknowledged startup does not follow reactive unlocks');

    for (const reason of ['departure', 'disable']) {
      reads = await view(true);
      fixture.show(false); await settle(); fixture.lock(false); await settle();
      assert(reads.length === 0, `${reason} before unlock invalidates old startup intent`);
      fixture.show(true); await settle();
      assert(reads.length === 1, `${reason} reentry owns a new startup intent`);
    }
    reads = await view(true);
    fixture.switchGraph('B'); await settle();
    assert(reads.length === 0, 'Graph replacement while locked cannot scan either view');
    fixture.lock(false); await settle();
    assert(reads.length === 1 && reads[0].graph === 'B', 'Only current graph initializes after unlock');

    const obsolete = gate();
    reads = await view(false, graph => graph === 'A' ? obsolete.promise : page(['B-current']));
    fixture.lock(true); fixture.switchGraph('B'); await settle();
    obsolete.resolve(page(['A-obsolete'])); await settle();
    assert(!target.textContent.includes('A-obsolete') && reads.length === 1, 'Departed startup response never reaches replacement graph');
    fixture.lock(false); await settle();
    assert(reads.length === 2 && target.textContent.includes('B-current'), 'Replacement graph initializes independently of old reply');

    for (const reason of ['Stop', 'disable during read']) {
      const pending = gate();
      reads = await view(false, (_graph, _request, n) => n === 1 ? pending.promise : page(['continued']));
      if (reason === 'Stop') await click('Stop search', target);
      else { fixture.lock(true); await settle(); }
      await toggle();
      assert(reads.length === 1, `${reason}: unlock does not queue a second read`);
      pending.resolve(page(['ignored'], 'old', false)); await settle(); await toggle();
      assert(reads.length === 1 && !target.textContent.includes('ignored'), `${reason}: late reply ignored and startup never restarted`);
      await click('Continue', target);
      assert(reads.length === 2 && reads[1].after === null && reads[1].now === reads[0].now, `${reason}: explicit Continue retains acknowledged checkpoint and evaluation time`);
    }

    reads = await view(false, (_graph, _request, n) => { if (n === 1) throw Error('startup read failed'); return page(['retried']); });
    await toggle();
    assert(reads.length === 1 && target.textContent.includes('startup read failed'), 'Failed startup stays explicit; unlock never auto-retries');
    await click('Retry', target);
    assert(reads.length === 2 && target.textContent.includes('retried'), 'Failed startup supports deliberate Retry');

    reads = await view(true, (_graph, _request, n) => page([], String(n).padStart(4, '0'), false));
    fixture.lock(false); await settle();
    assert(reads.length === queryConfig.auto_scan_requests, 'Startup obeys configured budget across empty nonexhausted batches');
    assert(reads.every(r => r.limit === queryConfig.results_per_page && r.now === reads[0].now), 'Startup preserves configured limit and single cycle instant');
    assert(!target.querySelector('.empty') && target.textContent.includes('Search incomplete'), 'Budget exhaustion is incomplete, not terminal emptiness');
    await toggle();
    assert(reads.length === queryConfig.auto_scan_requests, 'Unrelated unlock cannot renew exhausted startup budget');
    await click('Continue', target);
    assert(reads.length === 2 * queryConfig.auto_scan_requests && reads[queryConfig.auto_scan_requests].after === String(queryConfig.auto_scan_requests).padStart(4, '0'), 'Explicit Continue grants the next bounded scan budget');
    window.__result = { ok: true, manualRefresh: false, checks, trace };
  } catch (error) { window.__result = { ok: false, error: String(error), stage: window.__stage, checks, trace }; }
  finally { if (app) await unmount(app); await dispose(); delete globalThis.__scanProbe; }
}
