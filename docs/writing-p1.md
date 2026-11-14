# WRITE-P1 — writing surface integration

Narrow production slice of the approved writing-first visual reference. No new
editor engine, navigation, context menu, backend, dependencies or storage policy.
The standalone prototype and its existing uncommitted changes are preserved.
WRITE-P2/P3 are not authorized by this work.

## Implemented

- Journal and regular Page share a centered 780px maximum frame with 32px logical
  insets (18px narrow), 24px heading and secondary date/rename metadata. This is
  scoped to `.page-document`; Tasks, Habits, Settings, sidebar and header retain
  their layouts, themes and preference ownership.
- Outline text is 16px with **26px** line height (28px narrow), 3px row spacing,
  24px indentation (18px narrow) and quiet nested guides. Deep indentation is
  bounded by available width to retain a usable text area rather than overflow.
- Existing collapse buttons/bullets and task status icons occupy constant
  24px/28px columns. The existing task picker is always reachable, including
  ordinary rows, rather than being inserted only when editing. Its full status
  remains in its accessible label/tooltip; task semantics and popover are unchanged.
- Resting buttons and the existing active textarea use the same full-width text
  box, font, padding, wrapping, alignment and line height. No active background,
  border, hover wash or row opacity change. A small theme-colored margin mark
  indicates focus; native focus rings remain on actual controls.
- Integer line metrics avoid fractional resting line boxes versus rounded native
  `scrollHeight`. A **display-only** zero-width space preserves an empty/final
  newline's last resting line; it never enters the input, draft, model or storage.
- The active textarea observes width changes only, with a cancellable animation
  frame for remeasurement. This corrects stale height after resizing the viewport
  or sidebar. No observer per resting row, duplicate editor state or fixed timer.
- UI direction controls outline structure; both text representations use native
  `dir=auto`, start alignment and plaintext bidi. English remains LTR under a
  Persian UI. No bidi characters are inserted into content, no stored text is
  rewritten, and calendar/language preferences remain independent.
- Pending toolbar feedback stays on one line so it cannot displace writing on
  input. Full accessible text/title, the header status and full save/recovery
  alerts remain available. Real RecoveryPanel comparison/actions are unchanged.

The existing controller, mutation queue, structural Enter, hierarchy/collapse,
history, native composition guards, links, draft protection, acknowledgement
reconciliation and session handoff remain their owners. No prototype JS or CSS
is imported into production.

## Intentional differences from the prototype

The real editor still exchanges a resting button and active textarea; it does not
use the prototype's always-mounted simplified input model. All existing toolbar,
task picker, date/rename controls, references/backlinks and production navigation
remain available. Thus the gutter/chrome is wider than the prototype, and task
status remains the existing status icon, not a replacement checkbox. Real recovery
is not a simulation. The slight 26px versus prototype 26.4px line-height difference
is deliberate for exact native box geometry. Existing theme colors are retained.

## Focused checks and actual evidence

Final frontend check, **2026-11-14**: `npm run check` — **0 errors, 0 warnings**.
`node --check tests/webview/writing_p1.mjs` passed. No release/native/Rust build.

```sh
xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/writing_p1.py
```

**102 assertions PASS**, 2026-11-14. Compiles real App/editor/controller with
Vite and uses only in-memory synthetic IPC in an ephemeral Ubuntu WebKitGTK/Xvfb
browser. Existing xdotool supplies native typing, Enter, undo/redo and Escape;
other setup/actions and composition events use DOM fixtures. Not real SQLite,
Tauri protocol, Fedora/Wayland, IME or assistive-technology acceptance.

Checks include exact text-box/font/wrapping/neighbor geometry for all eight
Journal blocks and all 30 dense Page blocks, in desktop LTR and narrow RTL;
empty/final-newline lines; active resize; task status/selection, collapse, reference
navigation, native typing, structural Enter, history, synthetic composition,
independent content direction, light/dark and English/Persian, no overflow,
page and A/B/A graph departure retaining drafts, pending/error visibility,
unchanged real recovery comparison and explicit retry. Geometry uses scrollport
coordinates: existing reveal-on-focus scrolling is not treated as a layout shift.

Final screenshots, **all five inspected**, under ignored local evidence directory
`test-artifacts/writing-p1-20261114-073603-679ada/`:

| Image | Actual content viewport |
| --- | --- |
| `01-journal-en-light-rest.png` | 1300 × 1000 |
| `02-journal-en-light-editing.png` | 1300 × 1000 |
| `03-dense-page-en-light.png` | 1300 × 1000 |
| `04-dense-page-fa-dark-narrow.png` | 420 × 1000 |
| `05-save-and-recovery-error.png` | 1300 × 1000 |

`manifest.json` records every assertion, viewports and exact production/fixture
source SHA-256. Validation used the pre-commit working tree based on `423df29`;
no native binary was built. The journal fixture uses a fixed
November 13 identity, while the normal sidebar date picker follows the runtime
date; this fixture is not acceptance of date/identity conversion. Earlier images
and incomplete runs were retained, not overwritten.

Additional focused checks (2026-11-13/14):

```sh
node --test tests/editor/editor.test.mjs tests/editor/editor-render.test.mjs tests/editor/graphs.test.mjs tests/editor/navigation.test.mjs tests/editor/persian.test.mjs tests/editor/busy.test.mjs tests/editor/workspace-polish.test.mjs
```

**74 non-SSR cases passed** in the combined run. One new SSR assertion initially
assumed Svelte class order; corrected to compare class membership, not weakened
availability. The **two SSR cases passed** on their final 2026-11-14 targeted
rerun (`node --test tests/editor/editor-render.test.mjs`), including availability
at 5,000 rendered rows and display-only final-line preservation. This is **76
distinct passing focused Node cases across those runs**, not a rerun of the full
workspace or a native performance result.

The existing `editor_flicker.py 3` probe also passed on 2026-11-13 after the row
changes: controlled split/indent/outdent, pending locks, exact backward selection,
stable neighbor/link identity, stale-link rejection, task picker and history.
This preceded the final one-line toolbar-feedback follow-up; the final 102-check
fixture above covers that follow-up. Legacy workspace-polish capture assertions
were updated for the intentionally narrower Notes frame and margin focus mark;
its unrelated extension/settings capture batch was not rerun.

Failures/limitations found and corrected during implementation: active textareas
kept a stale height across viewport resize; the active-only width observer fixes
that. Synchronous observer resizing produced a browser loop warning; deferring
and cancelling the measurement frame removes it. Fixture startup and activation
helpers were corrected to wait for initialization and accept already-active rows.
No geometry or safety assertion was dropped. The initial SSR invocation emitted
ENOSPC watcher warnings; the SSR test now applies its existing no-watch intent
in `configResolved`, as the browser harness already does. No OS limits changed.
WebKit DRI/device permission and unavailable accessibility-bus warnings remain
environment limitations, not diagnoses or acceptance.

## Native Fedora follow-up (recommended, not yet requested/executed)

Canonical statuses: [manual acceptance registry](manual-acceptance.md#write-p1--production-slice-native-follow-up).
Use an identified Fedora build **including these changes**, record full source
revision/dirty diff, binary hash, Fedora/WebKit versions, backend, scale and actual
execution date. The older `ab95fdf` binary does not validate WRITE-P1. This task
did not build, install or launch native artifacts. Use only new disposable graphs
or closed backed-up copies in an isolated profile; never personal graphs. Do not
kill a process, induce uncertain writes or alter security settings to finish.

1. **WP1-001 — native writing geometry:** Journal and a regular dense Page with
   three levels, task rows, long mixed-script text, an empty row and a final
   newline. Compare rest/edit at the same width; resize and collapse/reopen the
   existing sidebar. In light/dark and English/Persian, expect the same wrapping,
   font, indentation and neighbor positions except intentional structural edits
   or existing focus-reveal scrolling; no horizontal clipping. Select language
   and calendar independently. Check actual font/scale behavior, not just these
   automated metrics.
2. **WP1-002 — native input and structure:** type exact Persian/English text using
   a real IME candidate commit/cancel cycle. Then Enter/split, Tab/Shift+Tab,
   collapse/expand, task changes, reference navigation and undo/redo. Expect exact
   acknowledged text, correct hierarchy, caret/selection and keyboard-accessible
   controls. Composition must not submit structural commands. Missing IME means
   Blocked for that coverage, not a synthetic pass.
3. **WP1-003 — draft/safety sizing:** with disposable content, switch page/graph
   immediately after typing and return; normally close/relaunch only after
   acknowledgement. Expect exact saved text, graph isolation and no hidden
   pending/error state. If an existing safely prepared disposable failure or
   recovery sample is available, inspect full warnings, retry and recovery
   comparison at narrow width, then close details without losing the unresolved
   notice. Do not create a native failure setup without separate authorization;
   otherwise report that portion untested/Blocked. Stop on lost acknowledged text.

These are new native verification gaps, not retests of unrelated Habits passes.
Real IME, screen reader, fractional scaling and 5,000-row interactive performance
remain unverified. Always-visible compact task pickers add resting controls;
SSR availability does not establish their native performance cost. Do not call
this daily-driver, platform, persistence or accessibility acceptance. Stop after
WRITE-P1 for review; no WRITE-P2/P3 work.
