# WRITE-P2 — contextual block actions

Focused production integration of the compact interaction reference. No WRITE-P3,
navigation/header/Recovery redesign, dependency, schema or controller change.
Pre-existing uncommitted WRITE-P1 corrections and prototype refinements retained.
The prototype is a design reference, not imported production code.

## Controls and interaction

Before this slice: the 24px arrow collapses children, the leaf bullet is decorative,
and the 28px dash is the **No task** status picker, not a drag handle or separator.
WRITE-P2 removes the redundant decorative bullet, retaining its reserved space.
The existing 28px status trigger becomes a visible dot for ordinary content or
the acknowledged task glyph for tasks. It opens block actions, with a localized
accessible label, tooltip, focus ring, `aria-expanded` and shared `aria-controls`.
Parents keep the direct collapse arrow. Both gutter columns and the writing box
remain unchanged: no new focus-only controls, width change or activation reflow.
Hover or keyboard focus replaces the ordinary dot/task glyph visually with `⋯`
inside the same 28px trigger. Both glyphs retain their space/DOM; visibility changes
without opacity animation, layout change or extra icons at rest.

- Click the dot/task glyph, use **Ctrl/Cmd+.** from a block, or use Enter/Space or
  ArrowDown/ArrowUp on the focused margin trigger. Opening doesn't activate a
  different block or edit content. Escape/Ctrl+period restore the originating
  row control or exact native textarea selection, including backward selection.
  Arrow keys wrap through enabled menu items; Home/End choose endpoints. Tab
  dismisses and continues normal focus navigation, not a trap. Outside pointer
  or focus dismissal does not steal focus from the new destination.
- One shared root/task-submenu native top-layer popover pair per editor, with
  menu/menuitem/radio semantics, not a popup per block. Desktop prefers the outer
  structural margin **inside the editor scrollport**, never the application
  sidebar. Clamping can place the menu just below the invoking gutter control;
  the task submenu flips/clamps inside the same bounds. Narrow layouts use a
  centered, compact bottom sheet with an internal task view and **Back** instead
  of overlapping popups. Scroll/resize reposition the open menus; scrolling the
  anchor out of view dismisses them. Crossing the narrow breakpoint returns to
  the parent entry. RTL follows outline
  structure; text retains the WRITE-P1 native direction/alignment policy.
- The parent has one **Task status: current status** entry. Enter/Space, pointer
  activation or the forward arrow (Right in LTR, Left in RTL) opens its submenu.
  Escape/backward arrow returns to that entry first; the next Escape restores
  the exact originating selection. Up/Down/Home/End work at either level.
  Task statuses: No task, TODO, DOING, DONE. Legacy CANCELLED remains readable,
  not newly assignable. Existing indent/outdent, move up/down, collapse/expand,
  guarded subtree deletion and known page-reference navigation are exposed.
  Intrinsically invalid root/boundary actions remain disabled. Stale/dirty
  reference data cannot navigate; the existing inline reference route remains.
- PageEditor routes all actions to the existing controller and reference callback.
  Deletion still uses `prepareDelete`, preview counts, confirmation and guarded
  application. No optimistic task state, private history, mutation queue, draft
  cache or menu-specific persistence exists. Closing precedes command dispatch;
  controller working/composition guards prevent duplicate or unsafe actions.
- Opening transfers focus into the menu without calling the textarea's ordinary
  leave/save path. The normal autosave/recovery timers **continue**; this does not
  freeze persistence or guarantee that no scheduled save occurs while open.
  Dismissal never changes a value. Commands still flush finalized drafts before
  mutation, retain failures and use existing explicit retry/reconciliation.
  Session/page changes or a removed target invalidate the menu. Closed menus
  install no global listeners. IME/keyCode-229 guards leave native input alone.

## Intentional differences from the prototype

Real outlining supports more operations than the prototype's two-row specimen;
the compact menu is correspondingly taller and scrolls on small viewports. Task
glyphs retain production multi-state semantics rather than a new binary checkbox.
The direct collapse arrow and reserved two-column gutter preserve WRITE-P1 exact
geometry. Existing toolbar/More commands, native text context menu, inline links,
backlinks and text-Escape-to-toolbar behavior remain for compatibility; no new
page navigation or Recovery UI is included. A menu can cover writing where a
viewport cannot accommodate its preferred outer placement. Native Popover API
support is required, as by the existing TaskStatus picker.

## Original integration evidence — 2026-11-15

Historical results before the final owner refinements below; not validation of
the subsequent submenu/positioning/discoverability changes.

Ubuntu WebKitGTK/Xvfb, real compiled App/editor/controller, ephemeral context and
synthetic in-memory IPC, with XTest pointer/keyboard plus DOM fixtures. These are
**not Fedora/Wayland, Rust/SQLite, real IME, assistive-technology or performance
acceptance**. No native binary/release package was built or installed.

```sh
npm run check
node --test tests/editor/block-menu.test.mjs tests/editor/editor-render.test.mjs tests/editor/editor.test.mjs tests/editor/text-direction.test.mjs
xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/writing_p2.py
xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/writing_p1_corrections.py
xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/writing_p1.py
xvfb-run -a -s '-screen 0 1300x1000x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/editor_flicker.py 3
```

Results: frontend check **0 errors/warnings**; **46 focused Node cases PASS**,
including positioning/shortcut policy, 5,000-row SSR with only one shared menu,
controller draft/recovery/composition/history and unchanged text-direction policy.
**43 WRITE-P2 browser checks PASS**; **107 WRITE-P1 correction checks PASS**;
**102 WRITE-P1 browser checks PASS**; existing three-row structural/control/link
probe PASS, including its isolated TaskStatus compatibility checks.

Original P2 evidence:
`test-artifacts/writing-p2-20261115-102918-6ab3fc/manifest.json` records assertions,
viewports and exact runtime/fixture SHA-256. Based on `6569fe4` plus the preserved
WRITE-P1 corrections and uncommitted P2 implementation. Five representative PNGs
in that directory, all inspected:

1. `01-desktop-rest.png` — 1300×1000.
2. `02-desktop-menu.png` — 1300×1000, menu outside the writing column.
3. `03-dense-outline.png` — 1300×1000, fixed nested geometry.
4. `04-narrow-fa-menu.png` — 420×1000, Persian/dark compact sheet; 320px also checked.
5. `05-busy-menu.png` — 1300×1000, guarded controls retain opacity during held IPC.

Current regression manifests:
`test-artifacts/writing-p1-corrections-20261115-102954-18a6fa/manifest.json` and
`test-artifacts/writing-p1-20261115-103003-55b284/manifest.json`.
The latter retains native typing/Enter/history, exact rest/edit geometry, page and
graph draft navigation, save/recovery failures, comparison and explicit retry.
P2 separately checks conversion, native Enter/Space/pointer action, selection,
busy duplicates, confirmed/cancelled deletion, scroll/clamp, stale menus across
page/graph changes and failed draft flush blocking contextual task mutation.

Early checks found an unsuitable non-row startup focus return; dismissal now
returns to the margin trigger unless invoked from a row control/input. One probe
attempt used a detached textarea after fixture history changed the active block;
explicitly reactivating the target corrected that fixture. Initial type checking
caught a duplicate existing translation key and conditional-ref/event placement
warnings; all were corrected before the final zero-warning result. Partial runs
were retained. Expected DRI/device-permission and unavailable accessibility-bus
warnings remain; no system limits, permissions or sandbox settings changed.

## Final owner refinements — 2026-11-15

Owner approved the overall writing-first direction/current integration and asked
only for a shorter task submenu, editor-bounded positioning and clearer trigger
hover/focus. This is design approval, not Fedora execution or per-ID acceptance.
The behavior described above now includes these refinements. Production commands,
acknowledged task status, delete confirmation and controller/history are unchanged.

Focused verification on the refined source:

```sh
npm run check
node --test tests/editor/block-menu.test.mjs tests/editor/editor-render.test.mjs
xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/writing_p2.py
node --check tests/webview/editor_flicker.mjs
xvfb-run -a -s '-screen 0 1300x1000x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/editor_flicker.py 3
```

Results: frontend **0 errors/warnings**, **8 focused Node cases PASS**, **70
WRITE-P2 browser checks PASS**, existing three-row editor/control/link probe and
fixture syntax PASS. No broader suites were rerun. Tests extend the existing
P2 harness: parent/submenu pointer and keyboard activation, staged Escape/Back,
LTR/RTL forward/back arrows, exact backward selection, status/history/deletion,
busy duplicate prevention, trigger DOM/box/visibility/opacity, editor/sidebar
bounds and submenu flipping, scrolling/off-screen dismissal, live resize,
320/420px internal views, unchanged text metrics, failed flush and stale page/
graph callbacks. The legacy P1 capture's task route was updated for the submenu;
its full capture batch was not rerun in this refinement.

Final source hashes, assertions and viewports:
`test-artifacts/writing-p2-20261115-134823-496d9f/manifest.json`.
Updated production PNGs in that exact directory, all six inspected:

1. `01-desktop-rest.png`
2. `02-compact-parent-menu.png`
3. `03-task-status-submenu.png`
4. `04-narrow-fa-submenu.png`
5. `05-dense-trigger-focus.png`
6. `06-busy-menu.png` (additional busy-state evidence)

Desktop captures are 1300×1000; narrow Persian/dark is 420×1000. These are compiled
production Svelte with synthetic IPC/XTest on Ubuntu WebKitGTK/Xvfb, **not native
Fedora/Wayland acceptance**. Native scaling, real IME, screen readers and large-page
interactive performance remain unverified; the submenu may necessarily cover
writing where both menus cannot fit in the outer margin. No dependency, storage,
Recovery, header or WRITE-P3 change. Original artifacts/results retained.

## Deferred native acceptance

All native scenarios are **PENDING — Fedora/Wayland manual verification** in the
[canonical WRITE-P2 registry](manual-acceptance.md#write-p2--contextual-block-actions-native-acceptance).
No manual batch is requested now, and no native result is inferred. Real desktop
scaling, Persian IME, assistive technology and interactive large-page performance
remain unverified. Stop at WRITE-P2; WRITE-P3 is not included.
