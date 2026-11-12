// Diagnostic-only: full App and existing synthetic IPC. Never Refresh or filter.
export async function diagnose({ mountApp, calls, habitCheckbox, nav, click, until, settle }) {
  const trace = [];
  globalThis.__scanProbe = (event, state) => trace.push({ event, ...state });
  try {
    mountApp();
    await until(() => habitCheckbox() && !habitCheckbox().disabled);
    await click('Settings'); habitCheckbox().click(); await until(nav);
    document.querySelector('.settings-header button').click(); await settle();
    const before = calls.filter(r => r.op === 'query').length;
    trace.push({ event: 'diagnostic.click-habits', queries: before });
    nav().click();
    await until(() => document.querySelector('.habits') && !document.querySelector('.habits header button').disabled);
    // Bounded observation, no fake timers or input workaround. The periodic
    // 60-second refresh is deliberately not accelerated into an initial load.
    await new Promise(resolve => setTimeout(resolve, 500));
    const after = calls.filter(r => r.op === 'query').length;
    const mount = trace.find(e => e.event === 'view.mount');
    const enabled = trace.filter(e => e.event === 'controller.enabled');
    const reproduced = mount?.disabled === true && enabled.some(e => e.enabled === false)
      && enabled.at(-1)?.enabled === true && after === before
      && !trace.some(e => e.event === 'controller.load');
    if (!reproduced) throw Error('Known skipped-load sequence not reproduced');
    window.__result = { ok: true, diagnostic: 'REPRODUCED — initial load NOT accepted', manualRefresh: false,
      observationMs: 500, queriesBefore: before, queriesAfter: after, trace };
  } catch (error) { window.__result = { error: String(error), trace }; }
}
