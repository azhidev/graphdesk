# Habits interaction migration — Batch B

## Commit-organization verification — 2026-11-12

The isolated final index snapshot passed **45 focused Node tests** (position,
scan, time, UI, capability lease and workspace presentation), frontend checking
(**0 errors / 0 warnings**), frontend-only build (**188 modules**), JS/Python syntax,
the full-App regression fixture (**10 reported groups**) and the current interaction
fixture (**98 assertions**). The later surface-fit changes were already committed;
they were not duplicated. Existing initial-load behavior was not fixed: regression
Refresh is explicit, not proof of successful initial scanning.

Fresh ignored interaction output:
`test-artifacts/commit-review-workflows-20261112/test-artifacts/habits-batch-b-20261112-152806/`.
Earlier captures remain unchanged. These captures were not used for new visual
acceptance; the inspected-image table below is historical. All browser checks use
synthetic IPC / Ubuntu WebKitGTK, not native persistence, real IME or Fedora
acceptance. No Rust/native build, dependency installation or backend suite ran.
This organization pass only commits the existing work and records fresh checks;
the earlier batch's no-commit stopping instruction is superseded by owner approval.

Follow-up: [limited event-surface correction and separate initial-scan diagnosis](habits-surface-followup.md).
The current full timestamp event form now opens as a panel, not the tall popover
shown in this batch's preserved historical captures.

Implemented in the compiled frontend; the quiet-workspace prototype is reference
only. Settings, Rust, SQLite, IPC, recurrence, YAML values, query/scanning controller,
editor and shell navigation were not changed by this batch. Existing uncommitted
work and all previous captures were preserved. No dependencies were added.

## Mapping and ownership

- Rows retain their visible primary event action. The contextual menu offers
  Edit, History, Archive/Unarchive and explicit-time Record event. Archive/Unarchive
  use existing revision-guarded handlers without opening an unnecessary panel.
  An uncertain contextual mutation stays visible in the existing list feedback.
- Creation/editing and history use a named nonmodal desktop dialog styled as a
  side panel. Wide windows reserve list space. Desktop Tab can leave the panel.
  At 760px and below, the **same element** becomes a native modal full-width sheet:
  WebKit provides background isolation and focus containment. No manual focus trap.
- The existing primary action opens single-instant event entry in a desktop
  anchored form where it fits without covering its trigger. It retains timezone,
  calendar, ordinary/Advanced input, Now, preview and validation. Explicit-time
  menu entry and multi-boundary confirmations use a panel. Narrow entry is a sheet.
  Oversized/unplaceable or missing-anchor entry promotes safely to a panel.
- The inspected implementation had **no direct completion handler**: Complete
  already opened EventForm. That behavior is preserved; no new one-click mutation
  or invented authorization was introduced. Contextual archive remains direct.
- History retains the same 20-event keyset page, Latest/Older, explicit Voided,
  Void/Restore and expected revisions. Its acknowledged read-only state does not
  unnecessarily block App departure. Reads/in-flight/uncertain writes still do.

HabitForm owns the definition draft and create ID; EventForm owns event ID, kind,
instant/period values and interpretation zone. Each existing TimestampController
owns raw text, independent calendar, accepted instant, validity/generation and
pending conversion. HabitsController.pending remains the sole retained retry
request; IDs, payloads and CAS revisions are not reconstructed by presentation.

WorkflowSurface changes CSS and native dialog modality around one mounted child
tree; it never moves a draft into a second component, reruns defaults/Now or
submits. Breakpoint changes retain input nodes, text, selection, active field and
body scroll. Measurements wait for the new breakpoint layout before deciding fit.
Resize/scroll/content observation is scoped to the active surface and cleaned up.
Menu positioning clamps/flips for viewport edges and RTL; its arrows/Home/End,
Escape, Tab and outside dismissal do not trap focus. A selected row and edge marker
retain the form's trigger relationship. If that trigger disappears, the draft
remains mounted and the form expands instead of dismissing.

HabitsView retains one workflow and the existing App onGuard hook. Form Close,
Escape, outside pointer and another workflow request use the conservative existing
discard guard (even pristine forms ask). Switching is not queued: after explicitly
discarding, invoke the desired action again. Keep editing restores the retained
field/selection. Native blocking confirmations remain modal and stay above the
underlying surface across resize. Pending/uncertain mutations cannot dismiss;
explicit Retry reuses the exact request. Explicit stop-retrying/reconciliation
requires confirmation, reads current state, and does not replay a write. Lifetime
and workflow stamps guard delayed focus; graph/capability/revision protections are
unchanged. Filtering/reconciliation never keys a mounted form to a list row.

Drafts and retry IDs are **session-local, not crash recovery**. History uses Cancel
to close the surface. Save/Cancel are at the natural bottom of each scrollable
form, with an additional header Cancel; no footer overlays fields.

## Executed verification — 2026-11-12

- `npm run check`: **0 errors, 0 warnings**.
- `npm run build`: **PASS**, 188 modules; frontend only.
- `node --test tests/editor/habits-{position,scan,time,ui}.test.mjs
  tests/editor/habits.test.mjs tests/editor/workspace-polish.test.mjs`:
  **44 passed**, zero failed. The lease test additionally rejects an old API after
  A→B→A. Existing conversion, idempotence, timeout, revision and scan safety tests
  were retained. Positioning adds seven pure regression cases.
- `tests/webview/habits_regression.py`: **PASS**, existing full-App fixture's
  10 reported groups, including both forms, validation/fold/seconds, history
  mutations, composition/focus, dirty section/graph/window departure, A→B→A and
  disable/re-enable. It now runs with the existing final-config no-watch hook.
- `tests/webview/habits_interactions.py`: **92 compiled-App assertions passed**,
  10 captures. Includes real XTest menu keys/Tab/wheel, painted-control hit tests,
  native modal isolation vs desktop nontrapping Tab, dirty workflow switching,
  confirmation stacking across resize, same-node/raw-text/calendar/selection
  retention with pending/obsolete conversion, compact expansion/return, both
  confirmation boundaries, disappearing rows/anchors, uncertain duplicate
  suppression, exact-ID/payload retry and explicit reconciliation without replay.
- Python syntax and `git diff --check` checked separately at handoff.

Run the WebKit checks with existing dependencies only:

```sh
xvfb-run -a -s '-screen 0 1400x1100x24 -nolisten tcp' /usr/bin/python3 tests/webview/habits_regression.py
xvfb-run -a -s '-screen 0 1400x1100x24 -nolisten tcp' /usr/bin/python3 tests/webview/habits_interactions.py
```

Both use the existing loopback-only, no-watch compiled-App harness with synthetic
IPC and ephemeral WebKit profiles, not the standalone prototype. Processes stop
in `finally`. New captures get a timestamped separate directory; errors do not
trigger cleanup or additional diagnostic artifact writes. Guest free space was
4.0 GiB before work; this is **not proof of host-pool headroom**. No storage/write
errors occurred. Expected Xvfb DRI/accessibility-bus warnings were not bypassed.
No native/Cargo/RPM build, install, full workspace/backend suite or graph access.

During development, fixture selectors were corrected to exclude the editor's
closed menu and distinguish primary row buttons from menu triggers. The old
full-App fixture still assumed manual pre-automatic scanning; those expectations
were aligned with the already-approved bounded automatic scanning. The scanning
controller/configuration was not changed. The new harness supersedes the
historical Batch A Habits-dialog reachability probe for the migrated surfaces;
Batch A Settings evidence remains unchanged.

### Remaining limitation observed, not changed

**Historical Batch B limitation, subsequently corrected:** the separately approved
[initial-scan lifecycle correction](habits-surface-followup.md#initial-scan-lifecycle-correction--2026-11-12)
retains startup intent until unlock. The current full-App regression no longer
clicks Refresh to obtain initial results or A→B→A data. Intentional manual-refresh
tests remain. Native acceptance is still open; the following describes Batch B
before that correction.

The pre-existing mount path can skip its initial scan when Habits mounts during
the App's navigation lock (`onMount` checks disabled; re-enabling does not itself
load). The full-App fixture explicitly uses First page / Refresh to test loading
and A→B→A data, rather than claiming initial auto-load acceptance. This batch does
not alter that scanning behavior under the stated exclusion. Native initial-load
and automatic-scan acceptance therefore remain open.

## Inspected captures

**Synthetic compiled-frontend / Ubuntu WebKitGTK/Xvfb — not native Fedora,
real IME, persistence or production-protocol acceptance.** Actual dimensions and
all 92 assertion names are in the same directory's `manifest.json`.

| View | Actual viewport | Absolute screenshot path |
| --- | --- | --- |
| Desktop row menu | 1300×1000 | `/home/worker1/projects/graphdesk/test-artifacts/habits-batch-b-20261112-095252/01-desktop-row-menu.png` |
| Desktop habit panel | 1300×1000 | `/home/worker1/projects/graphdesk/test-artifacts/habits-batch-b-20261112-095252/02-desktop-habit-panel.png` |
| Persian/dark panel | 420×1000 | `/home/worker1/projects/graphdesk/test-artifacts/habits-batch-b-20261112-095252/03-narrow-fa-dark-panel.png` |
| Persian/dark bottom actions | 420×1000 | `/home/worker1/projects/graphdesk/test-artifacts/habits-batch-b-20261112-095252/04-narrow-fa-dark-bottom-actions.png` |
| Voided history | 1300×1000 | `/home/worker1/projects/graphdesk/test-artifacts/habits-batch-b-20261112-095252/05-history-voided.png` |
| Narrow RTL menu | 420×1000 | `/home/worker1/projects/graphdesk/test-artifacts/habits-batch-b-20261112-095252/06-narrow-rtl-menu.png` |
| Dirty discard | 1300×1000 | `/home/worker1/projects/graphdesk/test-artifacts/habits-batch-b-20261112-095252/07-dirty-discard.png` |
| Narrow dirty discard | 420×1000 | `/home/worker1/projects/graphdesk/test-artifacts/habits-batch-b-20261112-095252/08-narrow-dirty-discard.png` |
| Compact event entry | 1300×1000 | `/home/worker1/projects/graphdesk/test-artifacts/habits-batch-b-20261112-095252/09-compact-event-popover.png` |
| Unacknowledged mutation | 1300×1000 | `/home/worker1/projects/graphdesk/test-artifacts/habits-batch-b-20261112-095252/10-unacknowledged-mutation.png` |

## Fedora retest (disposable profile/two graphs only)

1. Test keyboard/screen-reader naming, menu arrows/Tab/Escape/focus, panel vs
   narrow modal isolation, RTL edge positioning, scaling and wheel reachability.
2. Enter mixed-script Persian with real IME; change calendars/zones, seconds and
   Advanced input. Expand/resize during slow conversion and dirty confirmation.
3. Exercise real positive/negative/confirmation saves, history pagination,
   Void/Restore and archive/filter membership under expected revisions.
4. Inject only disposable failures: duplicate submission, lost acknowledgement,
   exact-request retry/reconcile, pending departure/close and A→B→A isolation.
   Check initial/automatic scans and re-enable separately; do not force quit to
   resolve uncertainty. Restart retention is native acceptance, not draft recovery.

Stop after Batch B for review. No staging, commit, push or next feature.
