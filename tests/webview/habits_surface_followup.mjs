// One no-watch server; separate actual-App and infrastructure-only probes.
if(new URLSearchParams(location.search).has('short')) await import('./surface_fit.mjs');
else await import('./habits_interactions.mjs');
