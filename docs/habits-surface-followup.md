# Limited event-surface correction

## Implemented: presentation fit only

WorkflowSurface measures the required body content plus header, not its
viewport-clamped height. Compact entry is allowed only up to 480px, at most 60%
of viewport height, with at least 24px viewport breathing room per side. Existing
anchor/collision logic still applies. Tall or unplaceable entry uses the existing
panel; narrow entry remains a native modal sheet. Current full event forms exceed
the compact budget, so no timestamp fields, zone information or safeguards are
removed. This is not a new short event operation or a one-click completion.

The candidate is hidden only during initial measurement. Promotion settles before
reveal and initial focus, avoiding a visible huge-popover → panel jump. The same
child form remains mounted: no draft/controller/UUID/request transfer or reset.
Resizing, dirty dismissal, uncertain retry and reconciliation still use the
existing owners and guards. No production scanning, navigation lock, configuration,
backend, Settings, wording or footer changes were made.

Production files: `src/lib/habits/WorkflowSurface.svelte` and
`src/lib/habits/position.ts` only.

## Actual focused verification (2026-11-12)

- `npm run check`: 0 errors, 0 warnings.
- `npm run build`: PASS, 188 modules; frontend only.
- Position/time/UI controller tests: **32 passed**, zero failures:
  `node --test tests/editor/habits-position.test.mjs tests/editor/habits-time.test.mjs tests/editor/habits-ui.test.mjs`.
- No-watch full-App `habits_regression.py`: PASS, all 10 reported groups.
  Its explicit Refresh remains a regression-fixture workaround, **not initial-load
  acceptance**.
- No-watch `habits_surface_followup.py`: **53 assertions passed**, including no
  visible compact frame for the tall form, same mounted form, raw Persian text,
  independent calendar/selection/focus through resizing, obsolete conversions,
  duplicate suppression, exact retry ID/payload, guarded dismissal and explicit
  reconciliation. Real XTest Tab/wheel reaches narrow Save/Cancel; Save is enabled
  and hit-testable. Short-form infrastructure probes cover fitting 1300×1000,
  insufficient-space 1300×200, explicit expansion and responsive draft/ID retention.
  These short-form probes do not remove fields from or simulate an app operation.
- Early probe failures were fixture geometry expectations: the fixed trigger was
  outside the narrow viewport, and the short form actually fitted a 300px-high
  window. The trigger now responds to viewport size; the insufficient-space case
  genuinely uses 200px. No application safeguards were weakened to pass tests.

Run with existing dependencies only:

```sh
xvfb-run -a -s '-screen 0 1400x1100x24 -nolisten tcp' /usr/bin/python3 tests/webview/habits_surface_followup.py
xvfb-run -a -s '-screen 0 1400x1100x24 -nolisten tcp' /usr/bin/python3 tests/webview/habits_initial_scan.py
```

### Inspected new evidence

**Synthetic compiled frontend / Ubuntu WebKitGTK/Xvfb — not native Fedora
acceptance.** Two final App screenshots only; previous captures and incomplete
probe-run evidence were preserved. Short-form infrastructure probes create no
screenshots. The same directory's manifest records the 53 assertions.

- Desktop full event panel, **1300×1000**:
  `/home/worker1/projects/graphdesk/test-artifacts/habits-surface-followup-20261112-105630/01-desktop-full-event-panel.png`
- Persian/dark event sheet with final actions, **420×1000**:
  `/home/worker1/projects/graphdesk/test-artifacts/habits-surface-followup-20261112-105630/02-narrow-fa-dark-event-bottom.png`

Guest space was 4.0 GiB at entry; this does not establish host-pool headroom.
No storage/write errors, installs, cleanup, native/Rust builds or Git state writes.
Expected Xvfb DRI/accessibility warnings occurred without bypasses.

## Native gates still open

Fedora/WebKit/compositor and real keyboard/screen-reader/IME validation; physical
scaling/viewport edges; real timezone conversion and persistence; lost native
acknowledgements/revision conflicts; graph isolation and initial/automatic scanning
on an identified native build using disposable profiles/graphs. No native,
production-protocol, crash-recovery or persistence acceptance is claimed here.

Stop for review. Suggested commit message for the implemented surface correction:
`fix(habits): keep tall event entry in side panels`.
