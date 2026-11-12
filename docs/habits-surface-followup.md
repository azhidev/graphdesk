# Limited event-surface correction and initial-scan diagnosis

## Initial-scan lifecycle correction — 2026-11-12

Starting tree: clean `b81de38`; inspected committed diagnosis `ffcfd98` and surface
correction `2589a07`. The diagnosis still matched: normal App navigation mounts
Habits while `run()` holds its lock. Mount skipped `load()`, then unlock only
called `setEnabled(true)`. No request occurred until another explicit action or
the existing periodic timer. The lock itself was correct and was not weakened.

`HabitsView.svelte` now retains one **view-local** initial-load intent in its existing
enabled effect. After `setEnabled(true)`, the effect consumes that intent before
calling the existing `model.load()`. The separate mount load is removed. Destruction
clears intent and disposes the same controller; replacement graph/lease views own
fresh intent. The effect tracks only the disabled prop, not load results or busy
notifications. Thus unlocked mount loads once, blocked mount waits for unlock,
and errors, Stop, subsequent locks and reactive updates never renew startup.
There is no added timer, global flag, second scanner or automatic write retry.

Only production change: the view lifecycle above. Build-time YAML, limits,
controller scan/cursor/time/serialization semantics, explicit Continue/Refresh/Stop,
periodic refresh, host/session guards, navigation/draft/uncertainty guards, backend,
IPC, schema, recurrence, dependencies and Batch A/B surfaces remain unchanged.

### Before / after and focused checks actually run

- The unchanged committed diagnostic reproduced the failure: disabled mount,
  later enabled controller, **zero loads / queries**, no Refresh. Fresh trace:
  `test-artifacts/habits-initial-scan-20261112-200154/trace.json`.
- Converted the diagnostic into a positive no-Refresh regression. **Before the
  production fix it failed**, timing out waiting for normal App initial state:
  `test-artifacts/habits-initial-scan-20261112-200457/trace.json`.
- **After the fix: 33 assertions PASS**, using actual App navigation/host A→B→A
  plus compiled View lifecycle fixtures with deferred requests and controlled
  mount/lock/unmount/replacement events. Covers unlocked/locked mount, no premature
  request, single initialization, departure/disable before unlock, stale startup
  replies, new sessions, Stop/disable during read, explicit Continue checkpoint/
  evaluation time, error/Retry and configured empty nonexhausted scan budgets.
  No Refresh/filter/timer acceleration substitutes for initial loading; no added
  fixed sleep is used. Trace:
  `test-artifacts/habits-initial-scan-20261112-200546/trace.json`.
- `node --test tests/editor/{advanced-config,habits-scan,habits-ui,habits,habits-time,habits-position}.test.mjs`:
  **79 PASS**. `npm run check`: **0 errors / 0 warnings**.
  `npm run build -- --emptyOutDir false`: **PASS, 188 modules**, frontend only;
  existing ignored output retained rather than cleaned.
- Existing no-watch full-App `habits_regression.py`: **10 reported groups PASS**,
  including initial read failure/Retry and A→B→A **without their prior Refresh
  workarounds**. Deliberate sparse-membership/manual Refresh tests are retained,
  as are mutation, dirty departure, composition and surface assertions.
- JS/Python syntax and diff whitespace checks: **PASS**. No screenshots needed.
  No Rust/native build, backend suite, installation, system changes or cleanup.

Run with existing installed tooling:

```sh
xvfb-run -a -s '-screen 0 1400x1100x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/habits_initial_scan.py
xvfb-run -a -s '-screen 0 1400x1100x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/habits_regression.py
```

**Evidence: synthetic compiled frontend / Ubuntu WebKitGTK-Xvfb with synthetic
IPC, not native Fedora, real storage or persistence acceptance.** Listeners are
loopback-only and stopped in `finally`; expected DRI/AT-SPI warnings were not
bypassed. Earlier traces/captures remain unchanged. Guest free space is not
evidence of host storage-pool headroom.

### Focused Fedora retest still required

On an identified rebuilt revision, using a disposable profile/two graphs:
1. Enable Habits and enter normally; verify an initial result/empty/error state
   appears without Refresh, including sparse matches beyond empty candidate reads.
2. Leave/reenter and switch A→B→A; verify current graph data only. Disable/re-enable
   and confirm each fresh view initializes, with no obsolete response leaking back.
3. Stop a slow scan, exercise an unrelated lock/unlock, and verify it stays stopped
   until deliberate Continue; verify the checkpoint/budget and explicit Retry.
4. Confirm dirty forms and uncertain writes still block departure and retain their
   input/request IDs. Native IPC, persistence, compositor, IME and assistive-tech
   acceptance remain open; this correction does not close those gates.

Historical diagnosis and surface evidence follow, preserved rather than re-counted.

## Commit-organization dependency review (2026-11-12)

The existing `Expand entry` translation remained outstanding after the surface
implementation commit. An isolated scan-only staging snapshot exposed that missing
prerequisite as a TypeScript translation-key error. It is recorded separately
before scanning/presentation/workflow commits, without changing surface behavior
or addressing initial load. Native acceptance and the diagnosis below remain open.
Fresh isolated-index checks: frontend checking **0 errors / 0 warnings**, and
`habits-position.test.mjs` **8 passed**. No Rust/native build or GUI run for this
translation prerequisite.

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

## Historical diagnosis (before correction): skipped initial scan

`habits_initial_scan.py` uses the same no-watch compiled-App harness and the
existing synthetic IPC mocks. The `?initialScan=1` branch is separate from the
regression scenario and **never clicks Refresh, changes filters or accelerates
timers**. A harness-only Vite pre-transform logs existing App/View/controller
transitions; no instrumented production source is written to disk. The diagnostic
passes only when it reproduces the known failure; this is **not initial-load
acceptance**.

Actual trace:

1. Enable Habits through Settings; close Settings. No query has run.
2. Click the Habits extension navigation button. Its handler calls App `run()`;
   `busy=true`, hence `locked=true` (`busy || editor.working`).
3. `navigate()` → `loadDestination()` awaits the editor flush, selects the extension
   destination, then awaits `tick()` **before** `run()` releases its lock.
4. The keyed HabitsView mounts with `disabled={locked || composing || !!firstNoteDate}`
   true. Its effect calls `model.setEnabled(false)` (`loaded=false`).
5. `onMount` sees disabled true, so `if (!disabled) void model.load()` is skipped.
   It installs the existing 60,000ms periodic refresh timer.
6. App `run()` reaches `finally`, setting busy/locked false. HabitsView's effect
   calls `setEnabled(true)`; the controller only sets its enabled flag. Neither
   this method nor the effect schedules the skipped initial load.
7. After 500ms of real observation: **zero `load()` calls, zero queries before
   and after navigation**. Controls are enabled, but no initial result/empty state.

The already-installed periodic timer can eventually call refresh on its first
60-second tick if visible, not editing and enabled. It is not an unlock-triggered
retry. This bounded diagnostic did not wait for or claim that periodic acceptance.

Exact captured trace:
`/home/worker1/projects/graphdesk/test-artifacts/habits-initial-scan-20261112-105650/trace.json`.

### Provenance and limits of local history

Read-only `git log`, `git show HEAD:...` and working-tree diffs were inspected.
Committed HEAD `9b4c1c9` (Habits filtering work at `567cf02`) unconditionally called
`model.load()` on mount and had no `setEnabled` gate. The guarded mount and enabled
controller were part of the existing **uncommitted automatic-scanning changes**
already inspected before Batch B began. Batch B retained that guarded initial
load/effect; its timer adjustment merely preserves refresh while viewing history.
Thus this failure predates Batch B in the reviewed working tree, not in committed
HEAD. There is no separate local commit/snapshot delimiting all pre-Batch-B
uncommitted scanning work, so an introducing commit cannot honestly be named.
The current external Git index is preserved, not used as an invented pre-B baseline.

### Historical proposal — not yet authorized at diagnosis time

Move the one initial-load trigger from mount-only timing to the existing enabled
effect: retain a view-local initial-load intent while disabled, and consume it
once on the first enabled transition, after `model.setEnabled(true)`. Keep one
trigger owner (remove the separate mount load), existing request serialization,
60-second timer, scan budgets, Stop/Continue and mutation guards. Do not simply
refresh on every unlock or whenever `loaded` is false: that could retry failures
or reset acknowledged cursors unexpectedly.

Required regression: in the full App, enable Habits, enter through normal locked
navigation, and assert **one** initial query after unlock, zero while disabled,
and an acknowledged result/empty state without Refresh/filter input or a timer
tick. Cover both initially-enabled mount and initially-disabled→enabled mount;
repeated locks must not duplicate initialization. Failed initial reads must expose
explicit Retry rather than loop. Dispose/change graph before the deferred intent
runs must not issue an old-lease request or focus old UI. Disable during an initial
read must retain existing invalidation/checkpoint semantics rather than restart a
cycle implicitly. This needs separate approval; production scanning is unchanged.

## Native gates still open

Fedora/WebKit/compositor and real keyboard/screen-reader/IME validation; physical
scaling/viewport edges; real timezone conversion and persistence; lost native
acknowledgements/revision conflicts; graph isolation and initial/automatic scanning
on an identified native build using disposable profiles/graphs. No native,
production-protocol, crash-recovery or persistence acceptance is claimed here.

Stop for review. Suggested commit message for the implemented surface correction:
`fix(habits): keep tall event entry in side panels`.
