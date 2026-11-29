# Writing first — standalone interaction study

**Synthetic, session-local HTML prototype. Not compiled production UI, native
Fedora acceptance, a new editor engine or approval to integrate.** Earlier
Quiet Workspace/UI Foundation prototypes and production files are unchanged.

The owner approved the overall writing-first direction and requested refinements
to density, context actions, mixed scripts and recovery. This is that refinement,
not a new design or an owner pass for the revised implementation. Changes remain
unstaged/uncommitted, based on `423df29`; the capture manifest identifies exact
HTML/CSS/JS hashes. Original evidence is retained below.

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

- A compact orientation line, modest date and ~640px desktop text column; no
  toolbar, rename field, expanded backlinks or green active-row panel.
- Refined rhythm: 16px text / 26.4px lines (27.2px narrow), 3px inter-block
  margins instead of 8px, and restrained nested guides. Checkbox and dot share
  first-line alignment; the task's secondary action no longer adds a second
  row of height. **Dense outline** in navigation has 29 technical blocks, three
  levels and two tasks. This is a density specimen, not a scaling benchmark.
- Every paragraph is already a native transparent textarea. Rest/edit is **focus,
  not component replacement**: same baseline, wrapping, padding and node. A short
  blue margin mark indicates active writing without recoloring the paragraph.
- Three specimen outline levels use logical 24px indents (18px narrow), following
  the UI outline direction. Content instead uses native `dir=auto`, start alignment
  and Unicode plaintext bidi: English paragraphs remain LTR under Persian UI;
  Persian paragraphs and multiline mixed scripts retain native ordering. Two-pixel
  inline insets prevent glyph overhang clipping, including at a 320px viewport.
- Ordinary paragraph dots are 32px pointer/keyboard targets; task-only secondary
  dots are 24px in the outer gutter. These are not hover-only commands.
  Task-only dots reveal on hover **or focus within** (checkbox/text/Tab); ordinary
  text never gains a task selector. The single task checkbox is a writing annotation.
- Navigation is a deliberately opened/collapsed sidebar, not a permanent rail or
  a separate focus mode. Native modal semantics avoid an improvised focus trap.
  Context actions are a **compact nonmodal menu** anchored beside the relevant
  desktop margin, clamped to the viewport. Narrow screens use a compact bottom
  sheet with the same menu semantics, not a full Paragraph dialog. No excerpts or
  help paragraphs occupy routine tools. Arrows/Home/End, Enter, Escape and Tab
  work; outside clicks dismiss without stealing the clicked text's focus. Pointer
  and keyboard disclosure preserve native selection. Mere text focus opens nothing.
- `[[page links]]` stay in source text. Paragraph actions offer named page links;
  Ctrl+Enter follows the seeded link under the caret. No extra reference rows.
- Quiet **Session draft**, never a false Saved claim. Pending, failed, uncertain
  and recovery simulations add persistent, actionable feedback above writing.
  Closing details cannot clear that state; comparison never applies text silently.
- Recovery labels explicitly distinguish **Saved version · simulated** from
  **Current draft**. The saved sample is the same paragraph's immutable initial
  text, not an unrelated quote or disk snapshot. Read-only versions scroll
  independently; the safe keep-current action sits outside the scrolling body.

## Try

Type/click/select normally. Enter inserts a newline (not a new block); Tab moves
focus. Ctrl/Cmd+. or a paragraph dot opens actions. Escape returns to the exact
selection; Escape from writing reaches its margin control. Ctrl/Cmd+\ or Navigate
opens the sidebar; Escape returns focus. Click the checkbox, or intentionally
convert a paragraph to/from a task in actions. Follow either seeded page and
return through navigation; page drafts survive. Switch theme/language/calendar
in preview controls: existing textareas and drafts survive those changes.
Open **Dense outline** to judge hierarchy at a technical-outliner cadence. Menu
arrows/Home/End navigate; Tab leaves the menu rather than trapping focus.

Bare WebKitGTK did not bind Ctrl+Z in the first run. The prototype bridges
Ctrl/Cmd+Z, Shift+Z and Y to the browser's native `execCommand` undo/redo stack,
not custom history. Composition listeners guard these shortcuts. The legacy
command API is a prototype limitation, not a proposed production dependency.

## Refined checks and inspected evidence — 2026-11-13

```sh
node --check prototypes/writing-first/preview.js
xvfb-run -a -s '-screen 0 1500x1000x24 -nolisten tcp' /usr/bin/python3 -B prototypes/writing-first/capture.py
```

Actual result: syntax PASS; **72 browser checks PASS**, Ubuntu WebKitGTK 2.52.6 /
Xvfb, existing xdotool XTest keys/type plus DOM setup/assertions. Exact rest/focus
geometry and scroll-height equality covers the journal and dense outline. Checks
include native typing, undo/redo, RTL cursor and shift selection, pointer/keyboard
selection restoration, nonmodal menu keys/collision/dismissal, task/link actions,
independent calendars, retained drafts, 390px RTL and 320px dense wrapping, all four
simulated safety states, same-paragraph comparison, readable scrolling and an
on-screen safe action. Real IME and assistive technology are not validated.

Local generated evidence (ignored, not shipped; regenerate on another checkout):
`screenshots/review-20261113-145532-519f0e/`. Its `manifest.json` records checks,
viewports, browser version and HTML/CSS/JS SHA-256. All seven images were inspected.
Rest/edit shows the same wrapping and baseline without a panel. The routine menu
now occupies only two short rows, beside its source. Narrow English aligns LTR
while Persian remains RTL inside the same outline; comparison versions are
separately labelled, scrollable, and the keep-current action is visible.

| Capture in that directory | Actual viewport |
| --- | --- |
| `01-desktop-en-light-rest.png` | 1300 × 900 |
| `02-desktop-en-light-editing.png` | 1300 × 900 |
| `03-narrow-fa-dark-editing.png` | 390 × 844 |
| `04-context-actions.png` | 1300 × 900 |
| `05-navigation.png` | 1300 × 900 |
| `06-recovery-comparison.png` | 390 × 844 |
| `07-dense-outline.png` | 1300 × 900 |

Earlier/partial runs are retained, not overwritten. During refinement, the first
menu-arrow check used xdotool's invalid `ArrowDown` key name; corrected to `Down`.
A long-input fixture initially read before XTest events drained; it now waits for
the exact full input, not a fixed sleep or a truncated draft. A 320px check exposed
2px native mixed-script overhang; fixed with stable inline insets, retaining the
strict wrapping assertion. No assertion was removed to hide a failure.

Historical first implementation: **48 checks passed** on 2026-11-13, source
`cd44e9a`, evidence `screenshots/review-20261113-133742-fafc21/` (six inspected
images). Its standing Paragraph dialog and UI-aligned text are superseded, not
current constraints. Earlier undo/composition bridge findings remain relevant.
Expected DRI/device permission, unavailable accessibility-bus and deprecated
WebKit evaluation API warnings occurred; no security/environment changes.

## Limits and owner review request

No structural split/nest/reorder/delete, backlinks, real graph switching, rich
inline link rendering, search, settings, Habits, real persistence or recovery.
Only four seeded pages exist. Page navigation/task conversion remounts paragraph
inputs: text survives but browser undo history is not promised across those actions.
No real IME, screen-reader, touch, production/native or large-document acceptance.
The menu requires native Popover API support (verified in this WebKitGTK). Bidi
uses native Unicode behavior, not a rich-text overlay: seeded technical tokens
with ambiguous punctuation explicitly contain LRI/PDI (`U+2066/U+2069`) to keep
`parseInput()`, `2.4 (draft)` and `(status: pending)` together. User input is never
silently isolated, normalized or reordered. Arbitrary unisolated pasted code may
still need author-supplied bidi isolates; automatic run-level typesetting is not
implemented. That boundary needs owner review, not a production bidi guarantee.

Review only this standalone prototype with synthetic text; **do not integrate**.
Please report Passed / Failed / Blocked (or approve/reject with specifics), actual
review date, browser/viewport and evidence per ID in this small batch:

1. **WRITE-001 — density:** at 1300×900 compare journal rest/edit, then open
   Dense outline. Type/select multiline text. Expected: stable wrapping and
   hierarchy without a panel or toolbar. Approve/reject 16px / 1.65 rhythm,
   smaller gaps, aligned checkbox/dot and nested guides; direction already approved.
2. **WRITE-002 — supporting tools:** open a margin action with pointer and
   Ctrl+.; Escape back, use Navigate/Ctrl+\ and return, toggle the task and
   follow a seeded page link. Expected: discoverable routes, exact selection
   return on dismissal, retained drafts, no standing toolbar. Approve/reject
   the anchored nonmodal menu/compact narrow sheet; the collapsible drawer and
   source links remain. Check arrows/Home/End/Tab and pointer selection return.
3. **WRITE-003 — RTL and trust:** via preview select Persian/dark, narrow to
   390×844, and change calendar independently. Try Pending, Failed save,
   Uncertain and Recovery comparison; close preview to see feedback, open Review
   draft, then dismiss details. Expected: readable mixed text, no overflow,
   English content stays LTR despite Persian UI, native mixed-script selection
   works, and unresolved warnings survive dismissal. Edit one block before
   comparing its saved sample/current draft; scroll the draft. Explicit simulated
   resolution retains current text. Approve/reject natural per-block alignment,
   authored-isolate limitation and the simpler comparison/safe action. Never use
   real data or interpret simulation as storage.

Statuses and subsequent owner evidence belong only in the
[canonical registry](../../docs/manual-acceptance.md). Automated success and agent
image inspection are not owner approval or production acceptance.
