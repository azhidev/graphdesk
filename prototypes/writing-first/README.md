# Writing first — standalone interaction study

**Synthetic, session-local HTML prototype. Not compiled production UI, native
Fedora acceptance, a new editor engine or approval to integrate.** Earlier
Quiet Workspace/UI Foundation prototypes and production files are unchanged.

## Open

Open `prototypes/writing-first/index.html` in an existing browser, or from the
repository root:

```sh
xdg-open prototypes/writing-first/index.html
```

No server, build, install, production imports or external resources. Reload loses
all edits. Use synthetic text only. The bottom **Prototype · session only** button
opens preview controls; they are not a proposed product configuration toolbar.
English/LTR, Gregorian and light are the independent defaults. The fixture date
is November 13, 2026; UI language and calendar never select one another.

## Why a different interaction model

Inspected `src/App.svelte`, `PageEditor.svelte`, `BlockRow.svelte` and the editor
flash/input and workspace-polish documentation. Current friction is structural:
date/rename chrome and the standing toolbar compete with the first sentence;
activation introduces task controls and a whole-row treatment; reference regions
add another visual layer. Earlier spacing work deliberately retained those models.
This study takes Logseq's low-friction outlining as a behavioral reference, not
its visual styling or an engine implementation.

- A compact orientation line, modest date and ~644px desktop text column; no
  toolbar, rename field, expanded backlinks or green active-row panel.
- Every paragraph is already a native transparent textarea. Rest/edit is **focus,
  not component replacement**: same baseline, wrapping, padding and node. A short
  blue margin mark indicates active writing without recoloring the paragraph.
- Three specimen outline levels use logical 24px indents (18px narrow). Script
  direction stays native `auto`; alignment follows the shared UI structural edge.
- Paragraph dots are 32px pointer/keyboard targets, not hover-only commands.
  Task-only dots reveal on hover **or focus within** (checkbox/text/Tab); ordinary
  text never gains a task selector. The single task checkbox is a writing annotation.
- Navigation is a deliberately opened/collapsed sidebar, not a permanent rail or
  a separate focus mode. Native modal semantics avoid an improvised focus trap.
  The contextual tray sits beyond the desktop text column; narrow layouts use an
  intentional modal sheet. Opening controls explicitly moves focus; closing them
  restores text selection where applicable. A modal is never opened by text focus.
- `[[page links]]` stay in source text. Paragraph actions offer named page links;
  Ctrl+Enter follows the seeded link under the caret. No extra reference rows.
- Quiet **Session draft**, never a false Saved claim. Pending, failed, uncertain
  and recovery simulations add persistent, actionable feedback above writing.
  Closing details cannot clear that state; comparison never applies text silently.

## Try

Type/click/select normally. Enter inserts a newline (not a new block); Tab moves
focus. Ctrl/Cmd+. or a paragraph dot opens actions. Escape returns to the exact
selection; Escape from writing reaches its margin control. Ctrl/Cmd+\ or Navigate
opens the sidebar; Escape returns focus. Click the checkbox, or intentionally
convert a paragraph to/from a task in actions. Follow either seeded page and
return through navigation; page drafts survive. Switch theme/language/calendar
in preview controls: existing textareas and drafts survive those changes.

Bare WebKitGTK did not bind Ctrl+Z in the first run. The prototype bridges
Ctrl/Cmd+Z, Shift+Z and Y to the browser's native `execCommand` undo/redo stack,
not custom history. Composition listeners guard these shortcuts. The legacy
command API is a prototype limitation, not a proposed production dependency.

## Checks and inspected evidence — 2026-11-13

```sh
node --check prototypes/writing-first/preview.js
xvfb-run -a -s '-screen 0 1500x1000x24 -nolisten tcp' /usr/bin/python3 -B prototypes/writing-first/capture.py
```

Actual result: syntax PASS; **48 browser checks PASS**, Ubuntu WebKitGTK 2.52.6 /
Xvfb, existing xdotool XTest keys/type plus DOM setup/assertions. Includes exact
rest/focus geometry/style/scroll-height equality, typing, native undo/redo,
selection/focus return, Tab/Enter/Escape, task/link actions, retained drafts,
independent calendars, narrow RTL overflow, composition-event guard, all four
simulated safety states and a hit-tested on-screen recovery comparison.

Local generated evidence (ignored, not shipped; regenerate on another checkout):
`screenshots/review-20261113-133742-fafc21/`. Its `manifest.json` records checks,
viewports, browser version and HTML/CSS/JS SHA-256. All six images were inspected;
the final first three are byte-identical to the previously inspected final-layout
captures. Rest/edit comparison shows no paragraph box or text movement. Narrow
mixed text wraps without horizontal overflow; the recovery comparison is on screen.

| Capture in that directory | Actual viewport |
| --- | --- |
| `01-desktop-en-light-rest.png` | 1300 × 900 |
| `02-desktop-en-light-editing.png` | 1300 × 900 |
| `03-narrow-fa-dark-editing.png` | 390 × 844 |
| `04-context-actions.png` | 1300 × 900 |
| `05-navigation.png` | 1300 × 900 |
| `06-recovery-comparison.png` | 390 × 844 |

Earlier/partial runs are retained, not overwritten. Initial undo and composition
shortcut checks failed before the browser-command bridge and explicit composition
listeners; final checks pass without removing those assertions. Inspection also
prompted shared-edge alignment and fixed viewport placement for comparison dialogs.
Expected DRI/device permission, unavailable accessibility-bus and deprecated WebKit
evaluation API warnings occurred. No security/environment changes were made.

## Limits and owner review request

No structural split/nest/reorder/delete, backlinks, real graph switching, rich
inline link rendering, search, settings, Habits, real persistence or recovery.
Only three seeded pages exist. Page navigation/task conversion remounts paragraph
inputs: text survives but browser undo history is not promised across those actions.
No real IME, screen-reader, touch, production/native or large-document acceptance.

Review only this standalone prototype with synthetic text; **do not integrate**.
Please report Passed / Failed / Blocked (or approve/reject with specifics), actual
review date, browser/viewport and evidence per ID in this small batch:

1. **WRITE-001 — writing hierarchy:** at 1300×900 compare rest and focus, then
   type/select a multiline paragraph. Expected: the sentence is the primary
   destination, no activation reflow, stable indents, visible but quiet focus.
   Approve/reject the width, rhythm and always-native-input model.
2. **WRITE-002 — supporting tools:** open a margin action with pointer and
   Ctrl+.; Escape back, use Navigate/Ctrl+\ and return, toggle the task and
   follow a seeded page link. Expected: discoverable routes, exact selection
   return on dismissal, retained drafts, no standing toolbar. Approve/reject
   the modal tray/drawer and source-link interaction rather than rich inline links.
3. **WRITE-003 — RTL and trust:** via preview select Persian/dark, narrow to
   390×844, and change calendar independently. Try Pending, Failed save,
   Uncertain and Recovery comparison; close preview to see feedback, open Review
   draft, then dismiss details. Expected: readable mixed text, no overflow,
   retained draft and unresolved warning still visible. Explicit simulated
   resolution retains current text. Approve/reject the margin focus indicator
   and safety escalation. Never use real data or interpret simulation as storage.

Statuses and subsequent owner evidence belong only in the
[canonical registry](../../docs/manual-acceptance.md). Automated success and agent
image inspection are not owner approval or production acceptance.
