# Quiet Workspace — first production polish batch

## Commit-organization verification — 2026-11-12

An isolated index snapshot containing Batch A presentation (without Batch B
workflows) passed the same **92 focused Node tests**, frontend checking (**0 errors,
0 warnings**), frontend-only build (**183 modules**) and the existing WebKit
fixture (**40 assertions**). New disposable captures are under
`test-artifacts/commit-review-presentation-20261112/test-artifacts/workspace-polish-batch-a/`;
earlier captures were not overwritten. These new captures were not used for fresh
visual/native acceptance; image-inspection claims below describe the earlier batch.
No Rust/native build, dependency installation, backend suite or graph access ran.

Applies the approved `prototypes/quiet-workspace/screenshots/revision-02/`
direction to existing presentation only. The standalone prototype is not imported
or shipped. No new panels, popovers, menus, navigation or capabilities are added.

## Presentation changes

- `src/foundation.css`: separate control-edge token for light/dark/system-dark;
  explicit workspace frame/heading and primary/quiet presentation roles. Existing
  native disabled opacity and visible-focus rules remain unchanged. The base
  button/input selectors already existed; only their border token changed.
- `src/App.svelte`: Journal opts into shared frame/heading roles, with tighter
  existing date/Rename chrome. Enabled navigation labels use the main ink color.
  The header visibly prefixes the existing save/error state with localized
  **Editor:**, including while another section is visible. Status text may wrap
  rather than hide errors in narrow windows.
- `src/lib/TasksView.svelte`: same frame/heading roles and conservative filter
  spacing; readable existing refresh/load controls.
- `src/lib/habits/HabitsView.svelte`: same main frame/heading roles, quiet filter
  controls, restrained New habit emphasis and readable correction/footer actions.
  Dialog headings remain separate from workspace headings. Existing scanning,
  filters, Stop/Continue, uncertainty, forms and departure behavior are retained.
- `src/lib/editor/PageEditor.svelte`: smaller toolbar margins and readable
  supporting actions. Existing status/error colors remain explicit. No BlockRow
  or editor/controller code changed.
- `src/lib/i18n.ts`: one `Editor: {status}` translation, preserving the actual
  localized Saved/Unsaved/Saving/error value rather than replacing it.

The three workspaces share a maximum 812px frame and responsive logical insets.
They do not share all Journal rules. The reserved content-operation status slot
is retained so routine navigation feedback cannot shift the shell.

## Deliberate differences from the reference

Existing Rename, editor actions, task controls and Backlinks stay in their current
positions and interaction models. Habits retains its original date/status wording,
query disclosures, event forms, timestamp field order and dialogs. No side panels,
new contextual interactions, demo banners or simulated acknowledgements are part
of production. Thus this is a foundation pass, not a pixel-for-pixel prototype port.

## Executed verification (Ubuntu guest only)

- `npm run check`: **0 errors, 0 warnings**.
- `npm run build`: **PASS**, 183 modules. No native/Cargo/RPM build.
- Targeted Node tests: **92 passed**, zero failures:
  `workspace-polish`, `busy`, `editor-render`, `editor`, `habits-ui`, `habits-scan`,
  `navigation` and `persian` under `tests/editor/`.
- New presentation regression tests verify explicit frame roles, localized
  editor-owned status for success/pending/error, and retained disabled/focus rules.
- `tests/webview/workspace_polish.py`: **40 compiled-frontend assertions passed**,
  with real `App.svelte`/CSS and synthetic Tauri IPC, not the HTML prototype.
  Checks include matching page frames, enabled/disabled/focus distinctions,
  editor pending/error/recovery visibility without active-textarea remount,
  narrow overflow and unchanged form direction. All eight images were inspected.

The first parallel SSR/capture attempt hit **ENOSPC for file watchers**, not disk
capacity or file writes. Guest free space remained 4.0 GiB. The existing SSR tests
still passed with watcher warnings. The new capture harness now explicitly sets
the final Vite watch option to null in its harness-only config hook; inline null
was lost during config merging. No production Vite config, system limits, storage
or environment were changed. Early capture-fixture startup/event-mocking and
initial-paint issues were corrected before the final successful capture run.
Expected Xvfb GPU/DRI and accessibility-bus warnings were not bypassed.

Regenerate captures using existing dependencies only:

```sh
xvfb-run -a -s '-screen 0 1400x1100x24 -nolisten tcp' /usr/bin/python3 tests/webview/workspace_polish.py
```

The temporary Vite listener is loopback-only and stopped in `finally`. Synthetic
fixture values exist only in memory. No normal app profile or personal graph is
opened. The runner refuses to start below 256 MiB guest free space; guest free
space is **not** proof of host-pool headroom.

### Captured evidence

Directory: `/home/worker1/projects/graphdesk/test-artifacts/workspace-polish-batch-a/`.
All files are ignored artifacts, with actual viewports and assertion names in
`manifest.json`. **Synthetic IPC / Ubuntu WebKitGTK/Xvfb — not native Fedora.**

| Filename | Viewport |
| --- | --- |
| `01-journal-en-light.png` | 1300 × 1000 |
| `02-habits-en-light.png` | 1300 × 1000 |
| `03-journal-fa-dark-narrow.png` | 420 × 1000 |
| `04-habits-fa-dark-narrow.png` | 420 × 1000 |
| `05-tasks-en-light.png` | 1300 × 1000 |
| `06-settings-en-light.png` | 1300 × 1000 |
| `07-search-en-light.png` | 1300 × 1000 |
| `08-habit-dialog-fa-dark-narrow.png` | 420 × 1000 |

## Remaining Fedora acceptance

### Bounded Batch A reachability follow-up (2026-11-12)

Commit-organization rerun: **19 assertions passed** against the isolated Batch A
index snapshot, using real XTest input with synthetic IPC. New evidence:
`test-artifacts/commit-review-presentation-20261112/test-artifacts/batch-a-reachability-20261112-152559/`.
This runner targets the pre-Batch-B dialog selectors: run it on its introducing
commit, not against migrated Habits panels. Batch B's interaction/surface harnesses
supersede its Habits checks. No production correction or native acceptance follows
from this historical-surface test; no original evidence was overwritten.

**PASS** for Settings (1300×1000) and Persian/dark positive-habit creation
(420×1000): real XTest wheel input reaches the final content; Tab scrolls the
enabled Done/Save into view. Hit-tests within the painted button surface and
real keyboard/pointer activation verify actual controls, not DOM existence.
Done closes Settings; Save receives both activations (submission intercepted in
the test fixture, before production handlers); Cancel receives keyboard activation
and opens the unchanged discard guard. Shift+Tab also reveals Cancel at the top.
No clipping, overlay or nested-scroll trap blocks access. Cancel remains a header
action, so it is shown separately, not simultaneously with Save at the bottom.

The original captures showed **partial scroll positions**, not a confirmed defect.
No production code was changed; no Batch A correction was needed. No real graph
or native IPC was used. This remains **synthetic compiled-frontend / Ubuntu
WebKitGTK**, not native Fedora acceptance.

Focused check: `tests/webview/dialog_reachability.py`, using the existing no-watch
compiled-App harness and existing xdotool. Settings completed **7 assertions** in
the first run; Habits completed **12 assertions** in the bounded `--habits-only`
rerun. Two initial Habits checks falsely classified transparent rounded button
corners as occlusion; inspecting the bottom capture identified the test issue.
The hit-test now samples inside the painted corners. No application fix resulted.
Expected Xvfb DRI/accessibility-bus warnings occurred; no storage/write errors.

New, separately saved and visually inspected evidence (earlier captures preserved):

- Settings bottom, Done fully visible:
  `/home/worker1/projects/graphdesk/test-artifacts/batch-a-reachability-20261112-084521/01-settings-bottom-1300x1000.png`
- Persian/dark Habits bottom, enabled Save fully visible:
  `/home/worker1/projects/graphdesk/test-artifacts/batch-a-reachability-20261112-084647/02-habits-fa-dark-bottom-420x1000.png`
- Supplemental header Cancel, keyboard-focused and fully visible:
  `/home/worker1/projects/graphdesk/test-artifacts/batch-a-reachability-20261112-084647/03-habits-fa-dark-cancel-420x1000.png`

Habits assertions and capture metadata are in the latter directory's
`manifest.json`. Settings completed before the initial Habits test assertion
stopped that run; it was not rerun unnecessarily. Only focused harness checks
were run; no builds, installs or full suites. Batch B was not started.

### Still required on Fedora

On a separately identified rebuilt Fedora revision, with existing tooling and a
disposable profile/two graphs (never personal data):

1. Compare desktop/narrow English and Persian in light/dark/system appearance.
   Inspect enabled, selected, disabled and keyboard-focus states in all three
   workspaces; inspect Settings, Search and existing dialogs for clipping/scrolling.
2. Edit mixed-script parent/child and multiline content with real Persian IME;
   check caret/selection, task controls, structural keys, undo and exact saved
   text. Ensure active-row and native input behavior remain unchanged.
3. Check editor pending/save failure/recovery/conflict visibility and the Editor
   prefix while Notes, Tasks or Habits is visible. The header must never imply
   acknowledgement of a Habits mutation.
4. Check existing graph switching, Back/Forward, page/date navigation, narrow
   sidebar dismissal and keyboard focus restoration without lost drafts.
5. Keep native automatic-scan, mutation, restart and graph-isolation acceptance
   open until independently exercised; this visual pass does not close those gates.

No native Fedora, real IME, screen-reader or hardware-rendering acceptance is
claimed here. Stop after this batch for review; panel/popover migration remains
separately gated.
