# GraphDesk Journal prototype — implementation plan

Android scope here is a historical design baseline, not a second task list.
See the [Android roadmap](../../docs/android/roadmap.md) for implemented feed,
editing, navigation and preference behavior and remaining validation gates.

Status: implementation plan for integrating the extracted Journal prototype into
the production Web and Android clients. This is the planning deliverable of
Task 01; **no production code is changed by this foundation task**. The design
contract is [`DESIGN_SPEC.md`](DESIGN_SPEC.md), backed by the extracted sources
in [`original/`](original/) and the captures in [`screenshots/`](screenshots/).
If this plan and those sources disagree about a prototype behavior, the
prototype sources win; if this plan and current production code disagree about
production behavior, the code and its tests are the baseline.

The prototype is a standalone single-page demo with sample data in
`localStorage`. Production is a real local-first application with a Rust/SQLite
core, per-client editors, recovery and conflict handling, graph management,
themes, languages and calendars. The goal is **fidelity of the Journal surface
and approved interactions inside the real application**, not replacing
production logic with the prototype implementation.

## 1. Guardrails and non-goals

These apply to every phase below:

- **Use real data and existing core operations.** No mock/sample journal data,
  no `localStorage` state, no browser-only persistence, no "Reset sample
  journal" action in production UI, and no client-side shadow graph. Every
  visible block, task, journal date and saved change comes from the existing
  core through each platform's existing transport/session layer.
- **Do not remove production capabilities to match prototype omissions.**
  Preserve graph switching, sidebar/navigation, search, tasks view, settings,
  theme (`system`/`light`/`dark`), language/calendar preferences, recovery
  drafts, save/conflict/busy guards, references/links, delete confirmation and
  session handling. The prototype has none of these because it is a demo.
- **Preserve production input and accessibility safeguards.** Native input/IME
  composition, focus behavior, keyboard access, labels, disabled/busy states,
  recovery/conflict handling and explicit destructive confirmation remain
  authoritative. Do not copy prototype omissions (missing visible focus,
  missing sheet focus handling, hard-coded localStorage reset).
- **No WebView embedding or prototype JavaScript reuse.** Reuse the prototype's
  visual tokens, SVG geometry/icons and interaction model, translated into the
  Svelte/Web and Compose/Android architecture. Do not embed `original/index.html`
  or ship `original/app.js`.
- **No invented assets.** The HAR had no valid favicon (the `/favicon.ico` entry
  was an SPA fallback copy of `index.html`); no favicon is added. There are no
  external fonts/CSS/images/scripts; continue using system fonts and inline
  SVG. Date artwork must reuse the exact geometry described in
  [`DESIGN_SPEC.md` §2.4](DESIGN_SPEC.md#24-date-artwork), not an approximation.
- **Schema and core changes require approval.** Applied migration SQL is never
  edited; any approved change adds the next migration with rollback/upgrade
  tests. Until a cross-page or time-record design is approved, do not fake it
  in the client.
- **Do not commit, push or publish as part of Task 01.** Implementation tasks
  also leave changes for review unless separately authorized.

## 2. Current production baseline

### 2.1 Web (Svelte + Tauri)

- Shell, graph lifecycle, navigation, sidebar, search, tasks view, settings,
  language/calendar/theme preferences, first-note and recovery are in
  [`src/App.svelte`](../../src/App.svelte) and
  [`src/foundation.css`](../../src/foundation.css). A journal is an ordinary
  page with a `journal_date`; the date's ISO civil-day string is the identity.
- Shared preferences are typed in [`src/lib/preferences.ts`](../../src/lib/preferences.ts),
  loaded/saved through [`src/lib/api.ts`](../../src/lib/api.ts), and persisted by
  [`src-tauri/src/preferences.rs`](../../src-tauri/src/preferences.rs) with
  `#[serde(deny_unknown_fields)]` and explicit tests. There are no compact or
  toolbar-order preference fields yet.
- The editor is [`src/lib/editor/PageEditor.svelte`](../../src/lib/editor/PageEditor.svelte)
  plus [`BlockRow.svelte`](../../src/lib/editor/BlockRow.svelte), backed by
  [`controller.ts`](../../src/lib/editor/controller.ts) autosave/draft/recovery
  coordination, [`types.ts`](../../src/lib/editor/types.ts) and core
  transactions. It already has revisions, undo/redo, delete preview/confirmation,
  recovery-conflict UI and busy guards.
- [`PageHeader.svelte`](../../src/lib/editor/PageHeader.svelte) provides the
  page/journal heading, previous/next day navigation, a date popover/bottom
  sheet with [`CalendarPicker.svelte`](../../src/lib/CalendarPicker.svelte), and
  the page-actions menu. [`BlockActions.svelte`](../../src/lib/editor/BlockActions.svelte)
  and [`blockMenu.ts`](../../src/lib/editor/blockMenu.ts) implement the shared
  contextual menu.
- Keyboard behavior is centralized in [`src/lib/editor/keyboard.ts`](../../src/lib/editor/keyboard.ts):
  `Enter` (without Shift) emits `split`; `Shift+Enter` is a newline; `Tab` /
  `Shift+Tab` nest/outdent; `Alt+Shift+↑/↓` reorder; composition is guarded.
- Task states are `null | 'todo' | 'doing' | 'done' | 'cancelled'` in
  [`TaskStatus.svelte`](../../src/lib/editor/TaskStatus.svelte); legacy
  `cancelled` is readable but not offered as a new action.
- Dates/calendars are implemented in [`src/lib/dates.ts`](../../src/lib/dates.ts)
  using local civil dates and `jalaali-js` for Gregorian/Jalali presentation;
  `today` is the device's local civil day. Journal labels, headings, search and
  tasks use the configured calendar and language.
- Existing automated coverage includes Node/SSR editor tests under
  [`tests/editor/`](../../tests/editor/), plus WebKitGTK/Python fixtures under
  [`tests/webview/`](../../tests/webview/). See [`docs/testing.md`](../../docs/testing.md)
  for commands and evidence conventions.

### 2.2 Shared core and FFI

- [`crates/graph-core/src/lib.rs`](../../crates/graph-core/src/lib.rs) owns
  graphs/journals/blocks, SQLite/FTS/references, journal lookup/creation and
  `move_block`. `move_block` explicitly rejects moving a block under a parent on
  another page (`cross-page block moves are not supported`), so cross-page moves
  are currently impossible through any client.
- [`crates/graph-core/src/model.rs`](../../crates/graph-core/src/model.rs) defines
  `TaskStatus { Todo, Doing, Done, Cancelled }` and `TaskStatus` / `TaskFilter`.
- [`crates/graph-core/src/editor.rs`](../../crates/graph-core/src/editor.rs)
  provides transactional edit actions (`Append`, `InsertAfter`, `Save`,
  `SaveText`, `Task`, `Split`, `Indent`, `Outdent`, `ChangeIndent { ids }`,
  `Reorder`, `RemoveEmpty`, `Delete`) with page-scoped, bounded in-memory history
  (100 entries / 8 MiB) and revisions. Group reorder/drag-to-arbitrary-position
  and cross-page move are not generic actions.
- [`crates/graph-ffi/src/library.rs`](../../crates/graph-ffi/src/library.rs) and
  [`crates/graph-ffi/src/workspace.rs`](../../crates/graph-ffi/src/workspace.rs)
  expose workspace outlines, `JournalBlockAction` (`Indent`, `Outdent`, `MoveUp`,
  `MoveDown`, `InsertAfter`), `change_journal_indent` and `set_journal_todo`.
  `set_journal_todo` only converts to/from `Todo`; it is not a tri-state toggle.
- Migrations live in [`crates/graph-core/migrations/`](../../crates/graph-core/migrations/).
  The latest time-tracking migration (`011_time_tracking.sql`) is the separate
  activity/interval tracker, not a per-block time record.

### 2.3 Android (Compose/Material 3 + UniFFI)

- [`MainActivity.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/MainActivity.kt)
  hosts the native GraphWorkspace shell: graph selector, appearance settings,
  bottom navigation (Journal, Pages, Time Tracking), navigation stack and session
  lifecycle. There is no WebView.
- [`WorkspaceAppearance.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/WorkspaceAppearance.kt)
  persists language/theme/calendar in app SharedPreferences and supplies light
  and dark Material color schemes. There are no compact or toolbar preferences.
- [`WorkspaceContent.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/WorkspaceContent.kt)
  renders the single-day `JournalScreen` and `OutlineView`: lazy outline rows,
  bullet/task marker, disclosure, indentation guides, swipe indent/outdent with
  preview, vertical range selection, selection bar (Indent/Outdent/Clear), block
  dropdown menu, ready line and clickable `[[links]]`. It currently shows one
  `LocalDate` at a time; the date heading opens
  [`JournalDayPicker.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalDayPicker.kt).
- [`WorkspaceCalendar.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/WorkspaceCalendar.kt)
  provides ICU Gregorian/Persian formatters and calendar-aware titles/search.
  `JournalDayPicker` already renders a month grid with previous/next month,
  selected/today styling and a Today button.
- [`JournalBlockEditor.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalBlockEditor.kt)
  owns draft capture/save/recovery/conflict state and structure actions; Enter /
  IME Next in [`JournalEditControls.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalEditControls.kt)
  invokes `INSERT_AFTER` (adds an empty sibling after the block), not a text
  split. [`JournalKeyboardTools.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalKeyboardTools.kt)
  is the toolbar above the keyboard (indent/outdent, Todo, page link, Today/Yesterday
  links). [`JournalOutlineGestures.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalOutlineGestures.kt)
  implements the swipe/hold/range gesture state machine.
- Time Tracking v1 ([`TimeTrackingController.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/TimeTrackingController.kt),
  [`TimeTrackingScreen.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/TimeTrackingScreen.kt),
  [`docs/android/time-tracking.md`](../../docs/android/time-tracking.md)) is a
  global activity/interval tracker over completed/open intervals. It is not tied
  to journal blocks and must not be altered to imitate prototype block time.
- Android instrumentation tests live in
  [`apps/android/app/src/androidTest/`](../../apps/android/app/src/androidTest/)
  and require a provisioned Android host/device per
  [`docs/android/README.md`](../../docs/android/README.md).

## 3. Component and behavior mapping

The mapping names the existing production targets first. Anything marked
"new" is presentation or integration code, not a second data model.

### 3.1 Presentation, shell and navigation

| Prototype element (DESIGN_SPEC) | Web target / reuse | Android target / reuse | Notes and gaps |
| --- | --- | --- | --- |
| Palette, typography, spacing tokens (§2) | [`foundation.css`](../../src/foundation.css) shared tokens; introduce a Journal-scoped token layer (e.g. data attribute/class) so the prototype light palette does not overwrite global shell/dark tokens | [`WorkspaceAppearance.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/WorkspaceAppearance.kt) color schemes + Journal-specific Compose tokens/dimensions | Prototype is light-only; production has system/light/dark. Dark palette for the Journal surface is an approval gate (G12), not a copy of prototype light. |
| Header brand/nav/language/more (§3.1) | [`App.svelte`](../../src/App.svelte) sidebar/shell controls, [`PageHeader.svelte`](../../src/lib/editor/PageHeader.svelte), [`preferences.ts`](../../src/lib/preferences.ts), [`i18n.ts`](../../src/lib/i18n.ts) | [`MainActivity.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/MainActivity.kt) GraphWorkspace top bar/bottom navigation, `WorkspaceAppearanceDialog` | Do not duplicate graph switch, theme, language, sidebar/search or settings. Outline/Compact/Language visual placement must be resolved with shell integration (G1); "More" contents must be real existing actions, not sample reset. |
| Journal tools: title, Today, Calendar, Filter (§3.2) | [`PageHeader.svelte`](../../src/lib/editor/PageHeader.svelte), [`CalendarPicker.svelte`](../../src/lib/CalendarPicker.svelte), existing Tasks/search entry points in `App.svelte` | `JournalScreen` date heading in `WorkspaceContent.kt`, [`JournalDayPicker.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalDayPicker.kt) | "Hide completed" is a view filter; prototype persists it in `localStorage`. Decide session-only vs a real preference (G10); Web Tasks view is separate and stays. Store "calendar" as date-navigation, not page mutation. |
| Date card, labels and SVG artwork (§2.4, §3.3) | New presentational component under `src/lib/editor/` fed by [`dates.ts`](../../src/lib/dates.ts) and real page date; SVG generated from exact prototype geometry | New composable/drawable in Android Journal header using [`WorkspaceCalendar.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/WorkspaceCalendar.kt) labels and exact SVG/vector geometry | Prototype always uses Persian calendar (`en-US-u-ca-persian`/`fa-IR-u-ca-persian`) and Tehran noon. Production must honor configured Gregorian/Jalali calendar, local civil day identity and language; see G9. Artwork is decorative and mirrored in RTL. |
| Compact toggle/state (§2.3, §4.1) | Add to `preferences.ts` + Tauri `preferences.rs` (not localStorage) or decide it remains UI state; scope under Journal surface | Add to `WorkspaceAppearancePreferences` SharedPreferences + dialog/settings if app-level | Must survive restart through real stores with defaults and corrupt/missing-field fallback; schema decisions in G10. Keep compact overrides exact (step/pad/date/root separation, mobile step 16px). |
| Responsive/mobile/RTL rules (§5) | `foundation.css` media rules + component styles; existing `html[dir]` / `:dir(rtl)` conventions | Compose `LocalLayoutDirection`, window width classes, `safeDrawingPadding`/IME insets in `MainActivity.kt` and `OutlineView` | Prototype breakpoints (650px/359px) coexist with existing shell breakpoints (760/600/540px). Verify no overflow at 320/359/390/420/650/760/1360px and with sidebar/keyboard open. Use logical properties and `dir="auto"` for content. |

### 3.2 Feed, outline and editing

| Prototype element (DESIGN_SPEC) | Web target / reuse | Android target / reuse | Notes and gaps |
| --- | --- | --- | --- |
| Single/multi-day feed, date sections, Previous days, older swipe (§3.3, §4.4) | `App.svelte` currently opens one journal page for `journalDate` via `api.journal`/`findJournal`; `PageEditor` loads one page | `JournalScreen` currently loads one `LocalDate` at a time through `model.workspaceJournal(session, date)` | Multi-day feed and "load four older non-empty days" need a real core query and editor-session design; prototype's plain `days` map cannot be recreated in client memory. See G2. Empty day browsing must not create a page on Web. |
| Outline rows: rails, dot/fold, check, copy, nesting, folded/hidden children (§3.4) | [`BlockRow.svelte`](../../src/lib/editor/BlockRow.svelte), [`outline.ts`](../../src/lib/editor/outline.ts), [`PageEditor.svelte`](../../src/lib/editor/PageEditor.svelte); restyle existing DOM/state rather than duplicate | `OutlineView` rows in [`WorkspaceContent.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/WorkspaceContent.kt) + gestures in [`JournalOutlineGestures.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalOutlineGestures.kt) | Preserve production row semantics (fold state, links, references, virtualized/lazy list performance, width clamping at deep indent). Prototype caps depth `4` under 500px/`9` above; align clamping with core/UI safety. |
| Row click-to-edit, textarea auto-size, empty placeholder, save state (§4.2) | `BlockRow.svelte` click/textarea/resize/focus effects and `controller.ts` autosave/recovery | [`JournalBlockEditor.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalBlockEditor.kt) + [`JournalEditControls.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalEditControls.kt) | Keep production native IME composition, debounce, busy/lock, recovery/conflict UI, save acknowledgement and failed-save retention. Styling changes must not alter textarea metrics or Remount behavior (existing SSR/flicker tests). |
| Enter/Tab/Escape/Shift+Enter and composition guard (§4.2) | [`keyboard.ts`](../../src/lib/editor/keyboard.ts), `BlockRow.svelte` (currently Enter = **split**; Tab/Shift+Tab nest; Alt+Shift reorder) | `JournalEditControls` onNext = `INSERT_AFTER`; hardware/IME behavior; `JournalBlockEditor` composition guard | Prototype Enter adds an empty sibling in place and leaves original text; Web splits text; Android inserts an empty sibling after. This is a behavioral difference affecting typing; approval gate G3. Preserve `isComposing`/keyCode 229 guards either way. |
| Task checkbox and conversion (§3.4, §4.4) | [`TaskStatus.svelte`](../../src/lib/editor/TaskStatus.svelte) + `PageEditor` menu (`todo/doing/done/cancelled`, conflict-checked `task` action) | Row marker in `OutlineView`, `set_journal_todo` in FFI, `JournalBlockEditor.setTodo`, `JournalKeyboardTools` Todo button | Prototype has `null`/`false`/`true`; production has four statuses and `set_journal_todo` only maps Todo↔clear. Preserve all statuses; map the check affordance and task-conversion action explicitly (G4). Do not silently turn `doing`/`cancelled` into `todo`. |
| Hashtag rendering and tag style (§3.4) | New text presentation helper rendered inside `BlockRow` resting copy; must coexist with existing references/links | New `AnnotatedString` styling in `OutlineView`; must coexist with clickable `[[links]]` spans | Prototype wraps `/#[^\s]+/g` and gives `Personal`/`شخصی` a blue style. Production has no hashtag semantics. Decide presentation-only vs searchable feature and whether blue should be generic (G8). Never alter stored content; preserve `dir="auto"`/mixed-script rendering and links. |
| Per-block time record row (§3.4, §4.4) | No block time field in `types.ts`/core. New presentation + sheet only after domain decision | No block time field in core/FFI; existing Time Tracking v1 is activity/interval, separate from blocks | Approval gate G7. Prototype `time` is two `HH:MM` strings with modulo-24h duration; do not store fake strings or repurpose Time Tracking tables. |
| Selection mode, long-press, drag handles, horizontal depth change, drop indicator (§4.3) | No multi-select or pointer drag in current Web editor; existing `BlockRow`/`PageEditor` state would need a selection layer and pointer/keyboard access | Existing range selection, hold/menu, selection bar (Indent/Outdent/Clear), swipe indent/outdent in `WorkspaceContent.kt`/`JournalOutlineGestures.kt`; no drag-to-reorder/depth gesture | Multi-block drag/reorder needs atomic core operations and cycle checks (G6); operation semantics/gesture conflicts with existing Android swipe/hold need design. Do not implement client-only reordering. |
| Footer action bar, action list, customize toolbar (§3.5, §3.6) | New Journal action bar component; map actions only to supported core/editor actions (task, indent/outdent, reorder/up/down, tomorrow, undo/delete). `PageEditor` already has undo/redo menu | Existing `JournalSelectionBar` and `JournalBlockMenu`/`JournalKeyboardTools`; extend gradually with real actions; no footer actions currently | Action reorder/enable must persist via real preferences (G10); order/enable options must not offer unbacked actions (move to tomorrow/time until G5/G7). Primary "Done"/"New block" must preserve real save/focus semantics and not bypass IME composition. |
| Block options sheet, task visibility sheet, calendar sheet, keyboard-actions sheet, More, gesture guide, reset confirmation, toast (§3.6) | Existing `PageEditor` context menus (`BlockActions`), delete confirmation, `CalendarPicker` date menu, `PageHeader` menu, `OperationStatus`/status announcements; new sheets as native `<dialog>` with existing focus rules | Existing `JournalBlockMenu` dropdown, `JournalDayPicker` dialog, `WorkspaceAppearanceDialog`/AlertDialog patterns; `JournalDayPicker` can adopt visual layout | Prototype's "Reset sample journal" must be omitted (or replaced by a non-destructive real action) because production has no sample data. "Undo last change" must use core history (Web already has it; Android needs FFI/history UI if added — not a localStorage stack). Sheets need production focus trap/restore, Escape/cancel, busy/disabled guards (prototype lacks them). Toast needs accessible status role; Undo action only if the underlying real undo exists. |
| Calendar month grid and tinted entry days (§3.6) | Existing `CalendarPicker` uses field inputs; a month grid can be added using [`dates.ts`](../../src/lib/dates.ts) calendar conversion, or keep the existing dialog with prototype styling | `JournalDayPicker` already has month grid, first-weekday handling, selected/today and month navigation | Preserve configured calendar/language and ISO date identity; do not hard-code Persian/Saturday-first when the user selected Gregorian. Tinted "days with entries" needs real journal/date data (derive from session page list or add a read API). Prototype month math (`month-32`) is a quirk/bug, not something to copy. |
| Empty day CTA / first note (§3.3) | `App.svelte` date preview (`No notes for this day yet`) and `openJournal(date, true)` creation flow; first-note controller | `JournalReadyLine`/`JournalBlockEditor.startLine` lazily creates/starts a block | Preserve lazy journal creation/confirmation semantics; "Write your first note" starts the real editor, not sample data. |

### 3.3 Global behavior and production safeguards

| Area | Production behavior to preserve | Integration requirement |
| --- | --- | --- |
| App shell and navigation | `App.svelte` sidebar/graph chooser/graph switch/recent graphs/search/tasks/settings/first-note; `MainActivity.kt` graph switch, bottom destinations, Pages/Time route stack, back handling | Embed Journal visual language in the existing content surface; resolve G1 before building duplicate header chrome. |
| Themes | Web `data-theme` + dark/system token sets in `foundation.css`; Android `WorkspaceTheme` + `workspaceColors(dark)` and system bars | Prototype light palette must be mapped deliberately to dark/system; no accidental loss of theme preference or contrast. G12. |
| Languages, calendars, dates | Web `Preferences.language/calendar`, `html dir/lang`, `dates.ts` ISO identity + `jalaali-js`; Android `WorkspaceLanguage/Calendar`, ICU formatters, ISO `journalDate` | Use existing i18n (`i18n.ts` plus English keys; Android `values/` and `values-fa/`) instead of inline bilingual ternaries where production uses resources; preserve local-today and configured calendar unless G9 approves a change. |
| Recovery, conflicts, sessions, busy/locks | Web `EditorController` drafts/recovery/conflicts/retry/discard, `busyControl`, `recoveryApi`; Android `JournalBlockEditor` capture/save/conflict/discard + `GraphSession` scoping/lease | Every new action (selection, drag, sheet save, move, undo, preference save) must use existing busy/disabled semantics and refuse mutations during composition/uncertain writes. No optimistic shadow state. |
| References and links | Web references buttons in `PageEditor`, `[[` completion in `BlockRow`, `references.ts`; Android clickable `[[links]]` in `OutlineView`, `JournalKeyboardTools` link insertion | Restyling text/adding hashtags or time must not break link ranges, mixed-direction text or link tapping. |
| Accessibility and input | Existing labels, focus handling, dialogs, `aria-*`/semantics, keyboard access, native text editing | Add visible focus, focus trap/restore, labels, reduced-motion handling where needed; do not copy prototype's missing focus/ARIA or replace native inputs. |

## 4. Reusable logic (do not port prototype state)

- **Web:** reuse `EditorController`, `outline.ts`, `keyboard.ts`,
  `savePresentation.ts`, `scroll.ts`, `dates.ts`, `preferences.ts`/Tauri
  `preferences.rs`, `i18n.ts`, `busyControl`, `PageHeader`/`CalendarPicker`
  infrastructure, `BlockActions` positioning/shortcut logic, and existing
  `foundation.css` tokens/shell. Reuse the prototype's SVG icon paths and date
  artwork geometry as presentational constants/components.
- **Android:** reuse `JournalBlockEditor` draft/state machine,
  `JournalOutlineGestures` gesture arithmetic (extend carefully rather than
  duplicate), `JournalDayPicker`/`WorkspaceCalendar` calendar conversion and
  formatting, `WorkspaceAppearancePreferences`, `OutlineView` lazy-list/row
  measurement and link rendering, `JournalKeyboardTools`, and the existing
  `GraphSession`/UniFFI boundary. Reuse prototype icon/art geometry as Compose
  vectors/paths.
- **Core/FFI:** reuse existing transactions, revision/text sync, reference
  syncing, task/edit actions, `change_journal_indent`, journal lookup/create and
  history. Any new mutation must be a transactional core action with conflict
  checks and bounded history, not multiple client calls stitched together.
- **Never reuse:** `original/app.js` state model, `localStorage` key/shape,
  sample day/block IDs and text, `stamp` day-shifting behavior, raw snapshot
  undo stack, prototype reset action, or its missing focus/IME safeguards.

## 5. Gaps, decisions and approval gates

These are consequential design/architecture decisions. They should be resolved
before the dependent work starts; until then, implement only the parts backed by
existing core semantics and show truthful disabled/omitted UI rather than mock
behavior.

| Gate | Gap / decision | Why consequential | Recommendation | Affected layers |
| --- | --- | --- | --- | --- |
| **G1** | Shell integration: prototype has its own brand/header/nav/language/more and no sidebar, graph switch, theme, search, tasks, settings or recovery; production has all of those. | Replacing production chrome would remove capabilities and break navigation/tests; duplicating language/theme controls creates conflicting state. | Keep existing production shells (Web sidebar/nav/settings; Android graph bar/bottom nav/appearance). Apply prototype Journal header/tools **inside** the notes content area, and map prototype-only buttons to existing shell actions or omit duplicates. Define exact compact header composition in a follow-up design decision. | Web `App.svelte`/`PageHeader`/`foundation.css`; Android `MainActivity.kt`/`WorkspaceContent.kt` |
| **G2** | Multi-day feed, Previous days and touch "load older days": production currently opens one journal page/date at a time; prototype renders multiple day sections and increments a client `count`. | Multi-day rendering touches page identity, focus, autosave/recovery, undo scope, performance, empty-page creation, and requires a core read path for non-empty older days. | Keep one authoritative journal page/editor session at a time; if the multi-day feed is desired, define a core query for existing non-empty journal days and load real pages into the feed, editing whichever day is active with its own controller state. Do not synthesize past days or increment in memory. Phase this after single-day parity. | Core query; Web `App.svelte`/`PageEditor`; Android `JournalScreen`/`WorkspaceContent.kt` |
| **G3** | Enter semantics: prototype Enter adds an empty sibling without splitting; Web `keyIntent` Enter splits text; Android `INSERT_AFTER` adds empty sibling. | Changes existing writing behavior and core action mapping; risk of text loss/confusion across platforms. | Preserve Web split and `Shift+Enter` newline as the default production behavior while adopting prototype visuals; keep Android `INSERT_AFTER` consistent with its current tests. If prototype add-sibling is required for Journal, make it an explicit approved behavior decision with Web/Android/core tests and documentation; do not change one platform silently. | `keyboard.ts`/`BlockRow.svelte`; Android `JournalEditControls`/`JournalBlockEditor`; docs/tests |
| **G4** | Task status mapping: prototype tri-state (`null`/`false`/`true`); production `todo/doing/done/cancelled`, `set_journal_todo` only Todo↔clear. | Silently collapsing statuses loses user state and breaks filtered task views. | Keep all production statuses. Define the check button as: unchecked→`done` on click, checked→`todo` (or previous non-done state if product requires); `null` rows show no check; conversion/task action toggles `null↔todo`; `doing` transitions to `done` without being overwritten to `todo`; `cancelled` remains visible via existing menu. Approve exact `done→?` behavior and Android parity. | Web `TaskStatus.svelte`/`PageEditor.svelte`; Android `WorkspaceContent`/`JournalKeyboardTools`; FFI only if a richer atomic transition is needed |
| **G5** | Move to tomorrow / cross-page move: prototype moves roots to `days[-1]`; core `move_block` rejects cross-page moves. | Requires destination journal creation, subtree/reference/FTS/revision handling, cross-page undo semantics and atomicity; fake client transfer would corrupt data. | Design a transactional core action (including create-if-needed and per-page history/undo behavior) or defer the action. Until implemented, hide or disable "Move to tomorrow" with a truthful explanation; never simulate with localStorage. | Core `move_block`/`editor.rs`/FFI; Web/Android action bar/menu; docs/tests |
| **G6** | Multi-block selection, drag-to-reorder, depth-changing drag and arbitrary drop positions: Web has none; Android has selection/indent previews only; core has `ChangeIndent { ids }` but not generic multi-block reorder/drag drop. | Incorrect order/parent updates or cycle creation corrupts outlines; enemy of existing transactional/revision/history guarantees. | Add approved core action(s) first for batch operations (validate roots/no descendant targets, deterministic sibling ordering, transaction, bounded history, conflict/revision behavior). Start with operations already backed atomically (selection + indent/outdent); add drag/reorder/task/delete only when core supports each. Preserve keyboard-accessible equivalents and Android gesture coexistence. | Core editor/FFI; Web selection/drag; Android gestures/selection bar |
| **G7** | Per-block time records: no block time field or API exists; prototype `HH:MM` pair is local/demo data; Android Time Tracking v1 is a separate activity/interval domain. | Adding fields means schema/FFI/UI/export/search decisions, timezone/DST semantics, migration compatibility and undo/conflicts; misusing Time Tracking or localStorage would create fake/duplicate data. | Do not add until owner chooses: (a) new per-block time-range property with a new migration and explicit date/timezone model, or (b) a deliberate link to Time Tracking intervals, or (c) defer/omit prototype time rows. Keep Time Tracking v1 untouched. | Core migration/model/FFI; Web/Android time sheet and row badge; docs |
| **G8** | Hashtag semantics and special `Personal`/`شخصی` blue tag. | Presentation-only regex styling can affect links/mixed bidi and creates false feature expectations; blue special-casing is sample-specific. | If approved, implement presentation-only tokenization that never mutates content or link ranges; treat all hashtags with generic tag styling unless product defines special tags/colors. Decide whether hashtags are searchable/clickable (would be a separate feature). Do not hard-code sample content. | Web `BlockRow`; Android `OutlineView`; possible search later |
| **G9** | Calendar/today semantics: prototype always uses Persian calendar and Tehran noon for today, with `month-32` navigation quirk and Saturday-first grid; production supports configured Gregorian/Jalali, local civil today, ISO date identity, existing Web field picker and Android month grid. | Changing the app's date identity/timezone/calendar behavior would affect existing journals, search, tasks and Android time reports/calendar. | Preserve production calendar preference, local civil `today` identity and ISO storage. Use prototype visual styling for a month grid on Web only if it supports both calendars via `dates.ts`; keep Android `JournalDayPicker` calendar rules. Tehran-hardcoded today or Persian-only UI requires explicit approval. Fix prototype `month-32` arithmetic rather than copying it. | `dates.ts`/`CalendarPicker`; `WorkspaceCalendar.kt`/`JournalDayPicker.kt`; gate if timezone change is requested |
| **G10** | Preference persistence for compact, toolbar actions/order/enabled, and possibly hide-completed: prototype uses `localStorage`; Web preferences use strict Rust schema; Android uses SharedPreferences; production preferences are app-level (not per-graph). | New fields require schema/test/backward-compatibility work; invalid/missing fields must fall back safely; browser storage is forbidden. | Add typed, validated preferences with defaults in Web `preferences.ts` + `src-tauri/src/preferences.rs` (maintain `deny_unknown_fields`, `#[serde(default)]`, tests for legacy/malformed) and Android `WorkspaceAppearancePreferences` (test absent/invalid). Decide compact/toolbar as app-level preferences; decide whether hide-completed is session-only or a persisted view preference. Toolbar customization must list only real enabled actions and preserve order safely. | Web preferences/API/Rust tests; Android appearance prefs/settings/tests; UI controls |
| **G11** | Undo/toast/reset: prototype snapshot stack in memory/localStorage, toast Undo, "Reset sample journal". Production has core page-scoped undo/redo (Web UI + transport; Android core history not currently exposed as a user undo), explicit delete confirmation, and no sample data. | A client shadow undo stack diverges from core revisions/conflicts and recovery; sample reset must never appear as real data destruction; toast undo must target a real reversible operation. | Use core history/undo/redo where exposed; if Android needs undo, add FFI/UI support for existing core history rather than a new stack. Use accessible status/toast only for real completed operations; enable Undo only when the real operation is reversible. Omit sample reset and sample data entirely; no destructive "reset" action for real graphs. | Web `PageEditor`/controller; Android FFI/controller/UI; docs/tests |
| **G12** | Dark/system theme and palette extension: prototype provides only light colors; production supports `system`/`light`/`dark`. | Light-only hard-coding would regress existing dark theme; a naive inversion can fail contrast and date-art/state colors. | Define an approved dark mapping for Journal tokens (paper, ink, accent, selected rows, cards, sheets, toast, art/card hue rotation) with contrast checks; scope prototype light palette to light theme (and system light). Add dark/system visual checks to Web/Android acceptance. | `foundation.css`; Android `WorkspaceAppearance.kt`/Journal tokens; screenshots/tests |
| **G13** | Production safeguard preservation vs prototype behavior: native IME, accessibility/focus, recovery/conflict, references/links, lazy list performance, delete confirmation, sheet focus trapping/restoration, reduced motion, real-time save/retry. | Copying prototype omissions would regress production quality and could lose text or trap keyboard users; dense-row restyling can break input metrics or 5,000-block performance. | Keep production safeguards as requirements. Adapt prototype visuals to existing DOM/semantics; add focus-visible/trap/restore and keyboard alternatives; run existing SSR/WebKitGTK/performance checks continuously. | All UI phases; tests/docs |

## 6. Phased plan, priorities and dependencies

Order follows risk/data safety first, then core workflows, then presentation
refinements. Each phase must leave existing tests green and add targeted tests
for changed behavior.

### P0 — Foundation (Task 01, complete)

- Extracted and verified `original/index.html` and `original/app.js`, byte-identical
  `offline/` copies, provenance manifest, 22 captured screenshots + manifest,
  `DESIGN_SPEC.md` and this plan.
- No production code changes, no commits/pushes.

### P1 — Journal visual foundation inside existing shells

Priority: high presentation baseline; depends on **G1** (shell composition) and
**G12** (dark/system mapping), plus **G9** for date label decisions.

- Add Journal-scoped design tokens and shared presentational primitives:
  icon set (exact SVG paths), date card + exact procedural artwork, row
  rails/dots/checks/typography/spacing, responsive/mobile/RTL rules, footer bar
  visual container and sheet visual shell (no unbacked actions).
- **Web:** integrate into existing `PageEditor`/`PageHeader`/`BlockRow` and
  `foundation.css`; keep sidebar/shell/theme/recovery/tasks/search. Include
  Today/Calendar navigation styling and read-only/real view filter behavior only
  if approved. Keep existing keyboard/IME/split behavior.
- **Android:** restyle `JournalScreen`/`OutlineView` rows and header/date card
  using Compose tokens; keep existing gestures, selection bar, block menu,
  keyboard tools, `JournalDayPicker`, appearance dialog and bottom navigation.
  Preserve light/dark/system theme.
- **Core:** none.
- **Exit criteria:** production Web build and SSR/DOM tests pass; WebKitGTK
  light/dark/system + EN/FA + RTL + desktop/mobile renders match prototype
  geometry except documented shell differences; Android compiles with existing
  tests when a provisioned host is available (not claimed from this Ubuntu
  guest).

### P2 — Real single-day Journal behaviors on existing core

Priority: high core workflow; depends on P1 and approvals for **G2** (only if feed
included), **G3**, **G4**, **G8**, **G9**, **G10** (partial), **G11**, **G13**.

- Header/tools (Today, Calendar/date navigation with real calendar preference,
  Filter/hide-completed decision), empty-day/first-note flow, block-options sheet
  mapped to existing core actions (select, fold, task conversion, add child,
  delete with confirmation), time-free row records, task check mapping (G4),
  optional hashtag presentation (G8), keyboard shortcuts help, real undo/redo
  where available, accessible toast status.
- Toolbar/selection actions only where backend support exists atomically:
  existing indent/outdent/reorder/task/delete (Web existing actions; Android
  existing structure actions + FFI extension if needed for group indent already
  exists). Add Android task status parity only within approved G4 map.
- Persist compact and filter state via real preferences if approved (G10);
  no browser storage.
- **Core:** only if G4 requires a richer atomic transition (prefer existing
  `Task` action first); no schema changes for purely presentational fields.
- **Exit criteria:** all edits/actions go through core; recovery/conflict/busy
  guards verified; task statuses preserved; bilingual/RTL/calendar tests pass;
  WebKitGTK synthetic-IPC fixture covers header/tools/rows/sheets; Android
  instrumentation covers controller mapping and UI state transitions on a
  provisioned host.

### P3 — Multi-selection, drag/group operations and toolbar customization

Priority: medium-high interaction parity; depends on **G6** (core batch
operations), **G10** (toolbar prefs), **G11** (undo), P2.

- Core-first design and implementation for any missing batch/move operations
  (with descendant-cycle validation, sibling position normalization, revision/
  reference sync, transaction rollback, bounded history and tests).
- Web selection mode (long-press/pointer + keyboard-accessible alternative),
  drag handles, drop indicators, auto-scroll, depth drag constrained to real
  core actions; Android extend existing selection/gesture model without
  breaking native scroll/text gestures.
- Toolbar customization sheet with raise/lower and accessible pointer drag;
  action list contains only backed actions; persists via real preferences.
- Toast + undo wired to real core history for reversible actions.
- **Exit criteria:** no client-only reorder/move; invalid drops rejected without
  mutation; group operations atomic and undoable; selection/toolbar state
  survives rotation/restart appropriately; RTL drag direction and keyboard
  access verified.

### P4 — Multi-day feed and previous-days loading

Priority: medium; depends on **G2** (and P2 single-day behaviors, undo/recovery
design).

- Add a core read path for existing non-empty past journal days (no blank page
  creation while browsing), deterministic ordering/date boundaries and bounded
  batching.
- Web/Android feed renders real journal pages in sections, with date cards,
  previous-days button and approved swipe/scroll loading; editing switches the
  active page/session safely, preserving drafts/recovery and undo scope.
- **Core:** read query and tests only unless editing across sections requires
  an approved transactional action.
- **Exit criteria:** older days shown only from real database contents; date
  identity/calendar labels match; loading older days is bounded and works in
  RTL/mobile; no cross-day state corruption or fake data.

### P5 — Per-block time records and cross-page "Move to tomorrow"

Priority: gated; depends on **G5** and **G7** with explicit product/data design
approval and core migration/FFI plan.

- If approved: next SQL migration (never edit applied SQL), schema/constraints,
  core/FFI actions with transaction/undo/conflict semantics, migration/upgrade
  and rollback tests, then presentation sheets/row records on Web and Android.
- Cross-page move requires destination journal handling, subtree/reference/FTS
  updates and defined history/undo behavior; keep Time Tracking v1 document and
  APIs unchanged.
- **Exit criteria:** migration upgrades existing graphs without rewriting
  notes/IDs; round-trip/timezone/DST rules tested; cross-page operation atomic
  with clear undo/conflict behavior; no mock data or localStorage fallback.

## 7. Measurable acceptance criteria

### Presentation/geometry

- Light palette, typography, radii, indentation steps, row metrics, date card,
  artwork geometry/palette, icons, footer bar, sheets, calendar grid and RTL
  mirroring match [`DESIGN_SPEC.md`](DESIGN_SPEC.md) computed values at desktop
  `1360×1000` and mobile `390×844`, normal and compact, EN/LTR and FA/RTL
  (allowing documented differences for production shell/theme/calendar and
  any approved G1 shell layout).
- No horizontal overflow at 320/359/390/420/650/760/1360px; header controls
  remain reachable; safe-area/IME layout keeps active input visible.
- Light/system/dark themes all render readable Journal surfaces with approved
  contrast; no hard-coded light-only color leaks in dark mode.
- Exact prototype screenshot states can be reproduced on WebKitGTK with
  synthetic IPC for the production surface; screenshots are stored as ignored
  test artifacts/provenance, not committed as product evidence for unrun native
  platforms.

### Behavior/data

- Every mutation uses existing core/FFI transactions; no `localStorage`,
  `window` mock graph, sample journal, or "Reset sample journal" entry exists.
- Editing, IME composition, autosave debounce, recovery capture, conflict/retry/
  discard, busy locks and delete confirmation remain passing (existing tests
  plus new cases).
- Task conversions preserve approved state mapping; `doing`/`cancelled` are not
  silently lost; filtered task views remain consistent.
- Group actions validate targets atomically; cross-page moves and per-block
  time work only after their gates and core tests; invalid drops/actions cause
  no partial writes.
- Compact/toolbar/filter preferences persist through real preferences and fall
  back to defaults on missing/invalid values; restart/rotation behavior is
  tested.
- Calendar/date identity remains ISO civil day; configured Gregorian/Jalali
  and language direction work; no hardcoded Tehran-only or Persian-only change
  unless explicitly approved.
- New UI strings exist in English and Persian (`i18n.ts` and Android
  `values`/`values-fa` resources); mixed-script text and `[[links]]` stay
  correct; no HTML/script injection through plain text or hashtag rendering.
- Accessibility: keyboard access to every action (including selection/drag
  equivalents), visible focus, dialog focus trap/restore, labels/status
  announcements, busy/disabled semantics, reduced-motion respect.
- Performance: existing 5,000-block SSR/DOM and input/flicker/performance
  tests remain within current limits; no per-keystroke rerender regression.

## 8. Verification strategy and environment boundaries

- **Automated checks to run when implementing (not run by Task 01):** follow
  [`docs/testing.md`](../../docs/testing.md) and `package.json`/Cargo/Gradle
  workflows. Expect:
  - Web unit/SSR: `node --test tests/editor/*.test.mjs`, targeted new tests
    under `tests/editor/`, `npm run check`, `npm run build`.
  - WebKitGTK fixtures under `xvfb-run`/`dbus-run-session` using the synthetic
    IPC harness pattern in `tests/webview/` (and/or a new Journal fixture).
  - Core/FFI before/after any approved core change:
    `cargo test --offline --locked -p graph-core -p graph-ffi` (image constraints
    and exact commands per `docs/testing.md`), plus schema/migration Python
    checks if a migration is added.
  - Android: Gradle/instrumentation tests require a provisioned host with JDK,
    Android SDK/NDK and pinned Rust per [`docs/android/README.md`](../../docs/android/README.md);
    current Ubuntu guest has no validated Android build/device setup, so do not
    claim them. Unit-testable pure helpers should still be covered.
- **Evidence distinctions:**
  - `design/journal-prototype/screenshots/` are WebKitGTK/Xvfb renders of the
    standalone prototype (captured in this guest), not native app screenshots.
  - Synthetic-IPC WebKitGTK runs validate renderer/controller wiring and
    presentation only, not Rust persistence, native input/IME or Fedora desktop
    integration.
  - Real Rust/SQLite tests validate core transactions/migrations but not UI.
  - Android instrumentation/physical device runs and Fedora GNOME/Wayland runs
    require their own hosts/devices and remain unverified until executed.
- **Manual acceptance:** when later implementation tasks need human/native
  checks, consult the canonical [`docs/manual-acceptance.md`](../../docs/manual-acceptance.md)
  registry and follow the workspace workflow: request a small batch (1–3 IDs)
  by impact/severity/dependencies/environment, never equate automated success
  with native acceptance, preserve history, and update only actually requested
  and explicitly answered IDs.

## 9. Risks and mitigations

- **Editing regressions from dense-row restyling:** textarea measurement,
  composition, focus and scroll can break easily. Mitigate with existing SSR
  render tests, WebKitGTK writing fixtures, input/flicker/perf tests and no
  changes to core text handling in visual phases.
- **Cross-page/time shortcuts creating fake or corrupted data:** enforce G5/G7
  gates; require core-first transactional designs and migrations; keep actions
  disabled/omitted until then.
- **Preference schema breakage:** Web Rust preferences use
  `deny_unknown_fields`; adding fields must be backward-compatible for old and
  malformed files. New fields need defaulted deserialization and tests in both
  Web and Android; never use `localStorage`.
- **Theme regression:** prototype is light-only; scope tokens and design G12
  dark/system mapping explicitly and test both directions/RTL.
- **Android gesture conflicts:** existing horizontal swipe/indent, hold/range
  selection and native text selection overlap with prototype long-press/drag.
  Resolve interaction design with G6; preserve editing-area native gestures and
  add keyboard alternatives.
- **Shell/layout complexity across breakpoints:** prototype assumes its own
  header; integrate under G1 and test at all existing shell breakpoints, with
  sidebar overlay and soft keyboard open.
- **Multi-day feed state complexity:** drafts/recovery/undo are page-scoped;
  keep active-page ownership explicit (G2), never share one controller across
  multiple live pages without design.
- **Environment validation gap:** current guest can run Ubuntu WebKitGTK/Xvfb
  and read-only checks but not native Android/Gradle (no JVM/SDK per repo
  notes) or Fedora desktop. Report exact executed checks and leave native
  acceptance pending rather than assuming parity.

## 10. Recommended first implementation task per platform

After G1 and G12 approvals (and G9 date-label decision), start with a bounded
presentation task that uses existing data/actions and no schema/migration:

- **Web first task — Journal visual foundation on real data:**
  Add Journal-scoped tokens/primitives (exact icons, date card + exact SVG
  artwork, row dots/rails/checks/typography/compact/mobile/RTL styles) and
  integrate them into `PageHeader`, `PageEditor`, and `BlockRow` inside the
  existing shell/module structure. Keep existing Enter-split, task statuses,
  references, recovery/conflict, busy guards, sidebar/graph/search/settings and
  light/dark/system theme behavior. Add SSR/DOM tests for row structure/tokens
  and a WebKitGTK visual/interaction fixture using disposable synthetic IPC at
  desktop/mobile and EN/FA LTR/RTL; run `node --test tests/editor/*.test.mjs`,
  `npm run check`, `npm run build` and the relevant WebKitGTK checks.
- **Android first task — Journal visual foundation in Compose:**
  Apply the same Journal tokens, date card/art geometry, row/rail/dot/check/
  disclosure presentation and compact/mobile/RTL adaptation to
  `JournalScreen`/`OutlineView`, preserving existing gestures, selection
  behavior, block menu, keyboard tools/day picker/appearance and background
  theme behavior; add pure Compose helper tests where host-runnable and update
  instrumentation on a provisioned host. Do not add drag reorder, time records,
  cross-page moves or new preferences until their gates are decided.

Both first tasks should leave the existing test suite green, add provenance notes
for any captured evidence, and produce a reviewable diff without committing or
pushing unless explicitly authorized.
