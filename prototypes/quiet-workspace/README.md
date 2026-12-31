# Quiet workspace — synthetic visual preview

Commit-organization review (2026-11-12): JavaScript syntax, Python AST syntax,
both manifest inventories and PNG dimensions (15 images), and the seven preserved
initial-capture SHA-256 values passed fresh checks. Captures were not regenerated;
the browser assertions below are historical, not a new native acceptance run.
These documented images are intentional synthetic design-reference assets, not
private graph captures or production/test output imported from `test-artifacts/`.

**Approval artifact only. Not integrated into GraphDesk.** Everything in this
directory is synthetic. No production imports, router, controller, IPC, graph,
storage, configuration or dependencies are used or modified. The earlier
`../ui-foundation/` prototype is unchanged.

## Final bounded refinement — revision 02

Current captures are in [`screenshots/revision-02/`](screenshots/revision-02/).
The initial seven screenshots and their manifest remain unchanged for comparison;
the new manifest records their SHA-256 values and checks preservation at run end.

1. **Controls:** enabled quiet/navigation controls use the main text color, with
   clearer secondary borders and menu dots. Selection keeps its soft accent fill;
   keyboard focus remains a separate outline in both themes. Disabled demo-only
   controls remain natively disabled at reduced opacity, not pretend features.
2. **Journal:** tightened day navigation, divider spacing and supporting toolbar
   gaps. Title size, writing space, block spacing, nesting and bidi are unchanged.
3. **Habit form:** main timestamp inputs precede the resolved sample; 24-hour and
   independent-calendar help follows it. Removed the redundant timezone heading
   above the fields; the editable zone and explicit zone/offset/UTC preview remain.
   Scrollable body and separate visible footer are retained. Narrow checks open
   every disclosure, focus each field, reach the last field and verify that neither
   the viewport nor footer obscures controls. Edited times still disable Save.
4. **Wording:** Search incomplete / Continue search; «جستجو هنوز کامل نشده» /
   «ادامهٔ جستجو» and «عادت‌های فعال». Removed scan/read-budget wording from
   ordinary UI. No filter meaning, negative-habit meaning or mutation safeguard
   changed. Labels wrap rather than abbreviate away meaning.

### Revised capture set (synthetic Ubuntu/WebKitGTK/Xvfb only)

| File under `screenshots/revision-02/` | Actual viewport |
| --- | --- |
| [01-journal-en-light.png](screenshots/revision-02/01-journal-en-light.png) | 1300 × 1000 |
| [02-habits-en-light.png](screenshots/revision-02/02-habits-en-light.png) | 1300 × 1000 |
| [03-journal-fa-dark-narrow.png](screenshots/revision-02/03-journal-fa-dark-narrow.png) | 420 × 1000 |
| [04-habits-fa-dark-popover.png](screenshots/revision-02/04-habits-fa-dark-popover.png) | 420 × 1000 |
| [05-habit-panel-fa-jalali.png](screenshots/revision-02/05-habit-panel-fa-jalali.png) | 1300 × 1200 |
| [06-history-voided.png](screenshots/revision-02/06-history-voided.png) | 1300 × 1000 |
| [07-state-sheet.png](screenshots/revision-02/07-state-sheet.png) | 1300 × 1000 |
| [08-habit-panel-fa-jalali-narrow.png](screenshots/revision-02/08-habit-panel-fa-jalali-narrow.png) | 420 × 1200 |

Storage was checked before rendering: **3.8 GiB guest space available**. The
harness additionally refuses to render below 256 MiB free. No cleanup, install,
production build or backend suite was run. Regeneration now writes only to the
revision subdirectory. All eight images were inspected; these are not Fedora,
physical-keyboard, IME, screen-reader or production acceptance evidence.

Only `styles.css`, `preview.js`, `capture.py`, this README and the new revision
capture set changed during this refinement. Native acceptance gates remain open.

Revision 02 validation: JavaScript syntax check passed; **64 focused preview
checks passed**, including both-theme focus/selection distinctions, existing
popover/departure/uncertainty guards and narrow Persian field/footer reachability.
All eight revised captures were inspected. One initial geometry assertion used an
overly exact CSS line-height string; it now checks the same unchanged line height
with numeric floating-point tolerance. No production checks are claimed.

## Open

From the repository root, with an already installed browser:

```sh
xdg-open prototypes/quiet-workspace/index.html
```

Entry point: `prototypes/quiet-workspace/index.html`. No server or build required.
The review strip switches Journal / Habits / State sheet, English / Persian and
Light / Dark. These are prototype controls, not proposed application navigation.
Reload restores demo values; there is no persistence. Out-of-scope shell controls
are deliberately disabled, not a proposal to disable the corresponding workflows.

### Direct review states

- `index.html?view=journal`
- `index.html?view=habits`
- `index.html?view=journal&lang=fa&theme=dark&focus=editor`
- `index.html?view=habits&lang=fa&theme=dark&popover=actions`
- `index.html?view=habits&lang=fa&panel=habit`
- `index.html?view=habits&panel=history`
- `index.html?view=states`

Resize the browser content viewport to 420px for the two narrow states. The
desktop captures use 1300px. Direction and theme may be combined independently.
Timestamp calendars are separate controls, not derived permanently from language.

## Cohesive foundation

- Retains the existing shell hierarchy and graph identity, without adding product
  navigation. Snapshot of current semantic light/dark colors and system fonts.
- Journal and Habits use the same 812px page frame and heading rhythm. Shared
  quiet/secondary/primary controls, neutral borders and logical spacing.
- Content-led journal with three nesting levels, native mixed-script textarea,
  distinct selected-row treatment and actual focus-within outline. This is not
  an editor implementation: outline commands and task status are illustrative.
- Habits separates title, state/time and action. All active includes a due
  positive, future positive and negative. Due and negative excludes the future
  positive; the archived fixture is empty. No negative deadlines, streaks or
  inferred success from missing reports.
- Routine feedback occupies one stable local slot. Searching and budget-paused
  states are never presented as exhausted-empty. Errors retain stale rows.
  The header explicitly says **Editor**, not a global “all saved” claim.
- Side panels keep list context visible on wide windows, with independently
  scrolling content and a visible form footer. At narrow widths the panel fills
  the workspace; the hidden underlying main area is inert. Desktop panels are
  nonmodal and do not trap focus.
- No motion, downloaded fonts, image assets, per-row observers, polling or render
  framework. Only one open popover is measured, coalesced on resize/scroll.

## Surface mapping and review interactions

| Operation | Surface / behavior |
| --- | --- |
| Row/block actions | Anchored menu popover; item caption and selected trigger identify its owner. Native button Enter/Space or ArrowDown opens; arrows/Home/End navigate; Escape restores trigger focus. Tab leaves, rather than trapping focus. |
| Filters, calendar, mode, units | Existing-style native controls or compact inline filter buttons. No replacement dropdown system. |
| Routine positive completion | Direct action beside the habit. Only a simulated acknowledgement is shown; fixture/event history remains unchanged. |
| Quick negative lapse | Compact desktop form popover with explicit entry zone, time, resolved fixture and access to full entry. It is a region containing an ordinary form, **not** a menu/dialog. Narrow windows use the full event panel. |
| Full creation/editing, explicit-time event/confirmation | Nonmodal side panel. Confirmation retains separate event time, inclusive start and exclusive end groups. Kind is immutable when editing existing fixtures. |
| Detailed event history | Side panel; original payload retention, explicit Voided label and Restore control. Void/Restore are simulated acknowledgements only. |
| Dirty Cancel, Escape or departure | Short blocking modal: Keep editing vs Discard changes. Cancel requests departure; it does not immediately discard. Cancelling the modal returns focus and retains values. |
| Pending/uncertain mutation | Explicit manually selected simulation. Pending blocks departure. Uncertain keeps the surface visible with same-request Retry and explicit stop-retrying/reload; abandoning it requires confirmation. Keeping the form preserves the uncertain state. |

Popover coordinates clamp to the viewport, flip vertically when needed, align to
logical direction and reposition on viewport/ancestor scrolling. The accent notch
tracks the physical trigger even when RTL placement is clamped. Outside pointer
dismissal is allowed for clean surfaces only. Dirty input uses the discard guard;
pending/uncertain feedback cannot be silently hidden. Expanding an edited quick
entry currently asks before abandoning its demo draft rather than pretending to
transfer data safely.

### Timestamp honesty

The displayed **20 Aban 1405 / November 11, 2026, 09:30:00 Asia/Tehran** fixture is
`2026-11-11T06:00:00Z`. These are fixed samples, not computed by this prototype.
Ordinary fields retain timezone, independent calendar, year/month/day, 24-hour
time with seconds, resolved local/UTC preview and collapsed offset-bearing
Advanced entry. Full event entry retains Now and confirmation boundaries.

Editing a timestamp, zone or calendar invalidates the sample preview and disables
simulated Save; no fake resolver, local-machine fallback or silent instant rewrite
is supplied. Date conversion, validation and composition guards remain production
responsibilities. A collapsed safeguards section describes fold/gap behavior,
warnings, unsupported Jalali fallback and pending/stale/invalid Save guards;
its warning specimen is explicitly **not** applied to the Tehran sample. Form
submission always says no habit/event was saved and retains the demo values.

## Screenshots — synthetic HTML preview, not native acceptance

All are Ubuntu WebKitGTK under an isolated Xvfb display, using an ephemeral
WebKit context. Dimensions are actual content viewports, including the review
strip, recorded by the browser in [`screenshots/manifest.json`](screenshots/manifest.json).

| File under `screenshots/` | Viewport | Content |
| --- | --- | --- |
| [01-journal-en-light.png](screenshots/01-journal-en-light.png) | 1300 × 1000 | English/light nested mixed-script journal |
| [02-habits-en-light.png](screenshots/02-habits-en-light.png) | 1300 × 1000 | Due positive, future positive and negative |
| [03-journal-fa-dark-narrow.png](screenshots/03-journal-fa-dark-narrow.png) | 420 × 1000 | Persian/dark journal and editor focus |
| [04-habits-fa-dark-popover.png](screenshots/04-habits-fa-dark-popover.png) | 420 × 1000 | Persian/dark Habits, anchored action menu |
| [05-habit-panel-fa-jalali.png](screenshots/05-habit-panel-fa-jalali.png) | 1300 × 1200 | Persian/Jalali side panel and resolved preview |
| [06-history-voided.png](screenshots/06-history-voided.png) | 1300 × 1000 | Context-preserving history with a voided event |
| [07-state-sheet.png](screenshots/07-state-sheet.png) | 1300 × 1000 | Searching/Stop, incomplete/Continue, exhausted-empty and read error specimens |

On Habits, open **Preview only: simulate list feedback** to exercise those states;
Stop retains a synthetic checkpoint, Continue returns to synthetic searching,
and Refresh resets the specimen. There is no background search. State-sheet
search controls are disabled because no search runs on that reference sheet.

## Preview checks and regeneration

Uses only the already available GTK/WebKit and Xvfb, following the earlier HTML
prototype's renderer. From the repository root:

```sh
node --check prototypes/quiet-workspace/preview.js
xvfb-run -a -s '-screen 0 1600x1400x24 -nolisten tcp' /usr/bin/python3 prototypes/quiet-workspace/capture.py
```

The harness checks synthetic DOM interactions, guarded departure, retained input,
uncertain outcomes, scope labels, timestamp invalidation, narrow confirmation
forms, footer visibility, horizontal overflow, menu focus and viewport collision
under resize/scroll. Its manifest records the actual passing checks. It is **not**
physical keyboard/IME, assistive-technology, persistence or IPC testing. The run
reported expected inaccessible GPU/DRI and accessibility-bus warnings, plus the
existing WebKit JavaScript evaluation API's deprecation warning. No environment
repair, driver access or security relaxation was attempted.

Initial preview run: JavaScript syntax check passed; **47 preview checks passed**, with all
seven captures generated. Earlier prototype-development failures were corrected
before this run. These results do not validate the production application.

No backend/full-workspace suites are part of this preview task.

## Approval questions and boundaries

1. Approve the shared frame/control hierarchy and the desktop panel width versus
   remaining list context. The full form intentionally scrolls; footer stays put.
2. Approve the compact lapse entry's escalation point. A future production pass
   may preserve the same draft when moving it to a full panel; this prototype
   does not claim such a transfer or authorize controller changes.
3. Confirm this quiet grouping with actual Fedora system-font and mixed-script
   caret/IME evidence. Native focus, high contrast, screen readers, scale factors
   and touchscreen behavior remain unvalidated.

Recommended first production batch, **only after separate approval**: page-frame,
heading/control tokens and scoped editor-status presentation; preserve routing,
controllers, input semantics and persistence. Habits surface migration and editor
input changes are explicitly excluded from that first batch.

Native Fedora automatic scanning, mutations, restart, graph isolation and IME
acceptance remain open. This preview neither closes those gates nor changes tests
to fit a design. Nothing here authorizes production integration.
