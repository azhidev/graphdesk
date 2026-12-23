# Android journal UX reference

**Post-v17 design direction.** Prefer an immediately writable page to a
collection of panels. Count persistent controls and compare visible writing
lines with the keyboard open and closed. Remove redundant headings, cards,
decoration and permanent tools that cost writing space. Reveal secondary
information on demand. Keep history, date, navigation, save errors and
recovery discoverable and accessible without gestures alone. Reserve space
only where it prevents real jumps; avoid decorative Journal skeletons. Validate
large text, TalkBack, English and Persian. The prototype and v17 controls below
are references, not mandatory chrome. See the [current gates](roadmap.md#writing-first-sequence).

Use the interactive prototype to compare journal layouts before implementing the
native Compose refresh. Both layouts share the same journal data and editing
behavior. Outline gives each day and block more space. Compact reduces heading
height, spacing and indentation for quicker scanning.

## Visual reference for the first Compose slice

These are Chrome captures of the interactive prototype at 390 × 780 CSS
pixels, using synthetic journal data. The two Today views show the same
content. The Persian capture shows Compact after revealing history and
scrolling until a date is pinned below the app bar.

| Outline · Today | Compact · Today | Compact · Persian history |
| --- | --- | --- |
| [![Outline view at 390 × 780](journal-ux-images/journal-today-outline.jpg)](journal-ux-images/journal-today-outline.jpg) | [![Compact view with the same Today entries](journal-ux-images/journal-today-compact.jpg)](journal-ux-images/journal-today-compact.jpg) | [![Persian RTL view with a sticky Jalali date](journal-ux-images/journal-history-rtl.jpg)](journal-ux-images/journal-history-rtl.jpg) |

### Compose starting values

| Element | Visual guidance |
| --- | --- |
| Screen spacing | Start with 14–16 dp horizontal padding. Use the existing app bar and place journal controls near the title. Give icon actions a 48 dp touch target, even when the visible icon is smaller. |
| Date heading | Start with minimum heights of 80 dp in Outline and 64 dp in Compact, with 14–16 dp internal padding. Use a 20–22 sp date title in Outline, 18–20 sp in Compact and 13–14 sp supporting text. Let the heading grow for long dates and large system text. |
| Color and artwork | Use a soft date tint, such as a themed container color, and its matching on-container text color. Keep text readable over the decoration. The landscape, exact hue and color rotation across days are optional. |
| Notes and nesting | Use 16 sp body text in both modes. Start with a minimum row height of about 42 dp in Outline and 36 dp in Compact for read-only rows. Use about 20 dp indentation per level in Outline and 16 dp in Compact. Keep controls accessible and let wrapped or enlarged text expand any row. |
| Layout switch | Preserve relative density through row spacing, indentation and heading height. Keep the same active day and data when switching. Use the current block or day as the scroll anchor if layout sizes change. |

Treat the table as starting values for Compose, with density and font scaling
applied by Android. The screenshot artwork, icon shapes, and exact colors may
adapt to the app theme.

### Compose fidelity refresh

The native Compose journal now uses the local prototype's measured tokens as
the starting point instead of only the earlier approximations:

- **Composition and rows.** Page padding is 14 dp on mobile and 24 dp on
  desktop, with the mobile row shift (-6 dp) applied as row end padding.
  Indentation uses the exact linear step (21 dp mobile, 28 dp desktop, 16 dp
  mobile Compact, 19 dp desktop Compact) clamped at depth 4 below 500 dp width
  and 9 otherwise. Row minimum heights are 42 dp (36 dp Compact); copy padding
  uses the prototype's 8/9/5 dp vertical value with 25 sp line height. Root
  separators use full-width dividers with the 13/8/3 dp gaps and 12/8/3 dp
  top padding. Vertical branch rails are 1 dp lines at
  `20 dp + level × step`, matching the prototype's full-height rails; the
  focused-row edge line and elbow connectors were removed.
- **Date heading and tools.** Date cards use 82/94/65 dp heights, 16/11 dp
  radii, 14/22 dp horizontal padding, 21/23/19 sp titles and 13/14/12 sp
  supporting text. Artwork occupies 53% of the card on mobile and 60% on
  desktop with the prototype's fade mask. Past days rotate the card hue by
  +32°/-30° alternately using a pure-Kotlin HSV rotation plus cached
  hue-rotated vector artwork (no API 31 `RenderEffect` dependency). The
  title/Today/Calendar/Filter row sits above the first sticky date heading and
  keeps 48 dp Android touch targets around the prototype's smaller visual
  controls.
- **Block text frame.** Resting copy and inline editing share
  `JournalBlockTextFrame`: full width, the same vertical padding and top-start
  alignment, with row minimum height owned by the row rather than the text field.
  This prevents vertical/horizontal shifts or extra height when entering and
  leaving edit, including for wrapped or indented blocks.
- **Controls and bars.** Task checks are sibling controls next to the 40 dp
  bullet menu and toggle Done/To-do directly in the row. The selection bar and
  the floating keyboard action bar are centered with a 736 dp maximum width;
  the keyboard bar uses a 1 dp `#dfe6e1` border, 17/20 dp radius and icon-only
  move/to-do controls. Android keeps its existing toolbar customization,
  page/date insertion shortcuts, preferences and accessibility labels.
- **Android adaptations.** Calendar, language, theme, dark palette, ISO date
  storage, schema and signing behavior are unchanged. Localized relative labels
  and calendar-formatted supporting dates come from the graph calendar;
  prototype-only Tehran/light assumptions are not hard-coded. The row's
  expand/collapse chevron remains an Android accessibility control in addition
  to the prototype's dot menu.

### Native v15 journal interaction implementation

The current Android implementation adds these interactions on top of the
reference layouts above:

- **Empty blocks.** Backspace/Delete from a physical keyboard or an empty-value
  Backspace from the soft keyboard removes an empty, metadata-free leaf at any
  depth and focuses the previous sibling, next sibling, then parent. Blocks with
  descendants, task state, priority, links, or inline metadata are rejected,
  and the final block stays so the journal can always create a new note.
  Journal-scoped undo/redo restores the removal and its focus.
- **Task membership swipe.** A long horizontal swipe past the arming threshold
  previews and applies a task state. In both layouts, physical right toggles
  Todo and physical left marks Done. Only nesting mirrors. Applying Todo to a regular
  block sets `todo`; applying Todo to a `todo` or `done` block clears task
  membership. Applying Done still sets `done`. The swipe badge reports
  clear-task/clear-todo actions when the target clears membership. A subtle
  haptic fires once when an indent/outdent or TODO/Done swipe becomes
  actionable (a valid selection move or an armed status change) and re-arms
  after retraction or a non-actionable transition; it does not repeat per frame
  or fire on ordinary scrolling/cancellation, and RTL mapping and thresholds are
  unchanged.
- **Related pages.** Journal days and regular pages show a compact expandable
  backlinks section. It reads grouped incoming links only on expansion,
  deduplicates blocks, omits self-links, sorts ordinary pages before journal
  pages, orders ordinary pages by newest stored update/creation timestamp
  (existing second-resolution columns, no schema change) and journal pages by
  canonical date newest first, with deterministic title/ID fallback when
  metadata is equal or missing, and opens the target page or block with a
  temporary highlight.
- **Page shortcut and toolbar.** The keyboard action bar scrolls horizontally
  with edge overflow chevrons, preserves tap targets and order in RTL, and
  leaves page-wide swipes alone. Date shortcuts (Today, Yesterday, Tomorrow)
  have distinct icons, the customization trigger uses a keyboard icon, and
  action-option rows use a compact 48 dp accessible toggle, action/move-up/
  move-down/drag icons and a single-line ellipsized label while preserving
  configured order/visibility, themes and RTL. Its distinct Page shortcut opens
  a searchable page panel that links an existing page or creates a non-duplicate
  title and inserts `[[title]]`; resolved references use a distinct
  tag-colored, underlined style.
- **Permanent history and compact setting.** Header Undo/Redo controls are
  always reachable when the journal or page editor is showing, including with
  the keyboard closed, with disabled states driven by the existing outline
  history. They are outside toolbar customization. Compact now lives in the
  appearance/settings dialog, persists per graph, and restores synchronously on
  start and graph switch.
- **Two-gesture header reveal.** Calendar, Filter and Journal Settings remain
  hidden while browsing history, including on past-date anchors and with
  history prefetched. The first gesture returning to Today/top at position 0
  only returns and must not reveal; continued drag or fling momentum ending at
  top stays hidden. Only a separate downward pull that starts while already at
  position 0 reveals all three controls, and scrolling away hides them.
  Reveal/hide transitions happen at gesture boundaries without mid-gesture
  list geometry changes, identically in Day-by-day and Continuous. Today-first
  history prefetching and sticky dates remain.
- **Pointer-anchored drag.** Drag previews retain the initial grab offset from
  the row's top-left, use viewport coordinates during edge auto-scroll, and
  avoid preview animation; selection, nesting, RTL, cancellation, undo/redo
  behavior and the drag overlay's insertion/drop-line indicator are preserved.
  The destination row no longer draws a colored highlight fill; only the
  dragged selection highlight and drop line indicate placement.
- **Typography.** Bundled Vazirmatn Regular/Medium/SemiBold/Bold and OFL are
  used for Persian UI and for user content containing Persian/Arabic script in
  any graph/UI language; Latin text keeps platform typography and mixed text
  retains content direction. No runtime font download occurs.
- **Unified block geometry.** Root and nested blocks share one `16sp`/`25sp`
  weight-400 text scale. Resting and editing blocks use the same top-aligned
  frame, row minimum height and vertical padding; indentation changes the
  horizontal offset and available wrap width, not the vertical text metrics.
  Task status artwork sits in the fixed leading gutter where
  the bullet would otherwise be, so task status never moves text start; tapping
  the glyph toggles task status and holding opens block options.

### Post-v19 Journal requirements and local source

These requirements were recorded from owner v19 feedback and new Journal
directions. Local source includes Scheduled Habits and seasonal artwork.
Signed v20 covers the first post-v19 Journal candidate; uncommitted post-v20
source fixes the one-way Continuous scroll toggle and reworks Today+. No new
APK or manual acceptance exists for those local changes yet. Task IDs,
dependencies and acceptance criteria are authoritative in the
[Android roadmap](roadmap.md); owner results remain in the
[manual acceptance registry](../manual-acceptance.md#android-v19).

- **Empty-block Backspace continuity (P0, `AND-EDIT-02`):** the v19 owner
  reported that direct block-to-block switching passed, but Backspacing an
  empty metadata-free block failed keyboard continuity (the keyboard
  dismissed/reopened). Keep the keyboard continuously visible with no
  dismissal/reopen while transferring focus to the remaining editable block,
  preserving caret, drafts/autosave, undo/redo, data integrity and the passing
  direct-switch path. Investigate the separate source-field removal path used
  by empty-block Backspace independently from direct switching.
- **Header controls (P1, `AND-JOURNAL-01`):** the Journal header exposes three
  functional compact controls — **Calendar**, **Filter**, **Journal
  Settings** — while preserving access to essential navigation, Today and
  Undo/Redo without a large permanent toolbar. Earlier empty Related Pages
  hiding, spacing and icon-button work is preserved; replace the old Today
  header slot with Journal Settings and keep Today reachable. All three
  controls start hidden for every anchor and follow the two-gesture reveal
  contract above.
- **Filter menu (P1, `AND-JOURNAL-04`):** Filter opens a display-only menu:
  Show all, Task blocks only, Open/incomplete tasks, and Show/Hide completed
  tasks, considering other task states. Preserve hierarchy/context, never
  modify data or task state, preserve drafts/editing, reconcile hidden
  selection/focus safely, and document hidden parent/child behavior (visible
  descendants keep original order/depth/context; no promotion, phantom rows or
  hidden-block actions; hidden child is omitted from display only).
- **Journal Settings and scroll modes (P1, `AND-JOURNAL-05`):** a compact
  menu with graph-scoped persistent preferences surviving restart/graph switch:
  - **Scroll mode:** **Day-by-day** and **Continuous** share the same minimum
    viewport-height day layout, with longer days growing naturally. Day-by-day
    moves one adjacent day per deliberate gesture in either direction, consumes
    the full release velocity so fast swipes cannot skip days, scrolls tall
    days naturally and advances only at their boundaries; Continuous leaves
    native fling momentum untouched with no snap or delayed corrective jump.
    Day-by-day keeps the day-boundary restriction on loading earlier history
    while Continuous removes only that restriction. Both preserve sticky date
    headings, editing, scroll stability, scroll anchors/drafts on switch and
    smooth history navigation; live mode switches take effect immediately and
    preserve the visible day/reading position. One graph-scoped scroll-mode
    choice updates symmetrically (Day-by-day ↔ Continuous) and persists per
    graph across restart and graph switches. Header tools follow the same
    two-gesture reveal contract in both modes.
  - **Independent visibility controls** for **Related Pages**, **Tracked
    Time**, and **Habit deadlines / habits scheduled for the displayed day**.
    Hidden sections stay secondary and leave no heading/container/spacing.
    Scheduled Habits defaults off and uses the [bounded day projection](journal-habit-schedule-proposal.md).
    It shows active scheduled positive habits, without notification/snooze
    actions or inferred historical completion badges.
- **Shared alignment and visual boundaries (P1, `AND-JOURNAL-03`):** align
  content insets/visual boundaries across Journal date cards, root blocks,
  empty writing areas and secondary sections in LTR and RTL, both densities
  and large text, while preserving nested indentation and existing optional
  section behavior. The referenced owner screenshot was not found in the
  repository; it is recorded as owner-observed evidence only.
- **Selection-only block highlighting (P1, `AND-SELECT-01`):** selection
  background appears only for explicitly selected blocks; never for empty
  blocks, unfocused/resting blocks or blocks merely being edited. Distinguish
  logical selection from text-editing focus; remove focus/held/menu/
  first-prompt background fills while preserving search-result navigation,
  error states, drag/selection actions, accessibility (`selected` semantics)
  and TalkBack behavior.
- **Empty writing placeholders (P1, `AND-PLACEHOLDER-01`):** remove persistent
  placeholders from empty unfocused blocks and empty writing areas (including
  first-note/capture prompts/ready labels). Allow only a temporary subtle
  placeholder when a new empty block actively receives editing focus before
  typing, disappearing on input/composition/focus loss. Preserve one-tap
  immediate writability, keyboard/IME/focus behavior, accessibility names and
  no layout shift.
- **Natural history reveal without Previous Days (P1, `AND-JOURNAL-07`):**
  remove the visible **Previous days** button/label entirely. Reveal earlier
  days naturally by scrolling with silent bounded prefetch/lazy loading; no
  unnecessary loading placeholders, duplicate/skipped days or chronology drift.
  Preserve scroll position, calendar navigation, accessible history navigation
  and both scroll modes; do not expose all history at startup if that harms
  cold start or scrolling.
- **Today+ shortcut split (`AND-CAPTURE-01`, post-v20 local source):** while
  reading an earlier day, the end-aligned **Today+** shortcut (`امروز+` in
  Persian) exposes two mutually exclusive actions with localized accessibility
  labels. **Tap** returns to today's Journal without creating a page.
  **Long press** opens a focused Quick Capture for a Todo in today's Journal
  and keeps the current reading position intact. Capture reuses the existing
  draft/recovery flow and an atomic single-block append+Todo path, saves once
  with Todo task status, and preserves existing drafts (unresolved drafts are
  never retargeted). Todo intent is persisted with the recovery draft (schema
  v3; older drafts migrate as ordinary notes) and restored with date, text and
  stable block ID; retries resume an interrupted append and report conflicts
  instead of overwriting later task states.
- **Seasonal date-card artwork (P2, `AND-JOURNAL-06`):** lightweight local
  nature-inspired artwork for Spring, Summer, Autumn and Winter, appropriate
  to the displayed date and subtle/readable in LTR/RTL and light/dark. No
  runtime network or expensive animation; use original or licensed artwork with
  recorded provenance; prepare a visual proposal before replacing current
  artwork; do not regress cold start, writing-first layout or date-card
  semantics. Define the date/calendar season mapping in the proposal.

These requirements preserve the existing P0 priorities: cold-start Journal
performance, unified block geometry, continuous editing/keyboard,
writing-first simplification, Daily Templates, data protection/recovery/
graph isolation and Undo/Redo.

### Android verification boundary

The earlier Compose refresh was reviewed statically on December 17, 2026. The
v15 interaction work was reviewed statically on December 18, 2026 (XML/resource
cross-checks and source review only). The block text-frame layout stability
change was also reviewed statically on December 18, 2026. The 2026-12-19
unified type scale/geometry, fixed task gutter, blank-background tap exit and
focus-transfer suppression were subsequently compiled and tested by internal
[CI run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155) at
`f636c0e`: the JVM suite passed, including `JournalBlockGeometryTest` and the
moved `JournalBlockEditorTest`; the Compose `JournalBlockLayoutTest` and
instrumentation APK compiled but did not execute; both code-18 debug/profile
APKs passed signing and alignment validation. See [v18
evidence](../testing.md#android-v18). The owner's later qualitative results
are in the [manual registry](../manual-acceptance.md#android-v18). The local
follow-up uses the same paragraph metrics in read and edit, keeps group
separators out of the row, measures final indentation without animating wrap
width, and retains the outgoing field for focus handoff. Device checks still
need to validate these corrections, including Persian IME and anchored
indent/outdent.
The [subsequent host checks](roadmap.md) cover Rust and host binding generation,
not Android. Use the internal GitHub Actions Android build and physical-device
acceptance workflow to compile, run the unit and instrumentation tests, compare
native captures against the prototype states above, and capture a
`perfetto`/Macrobenchmark frame trace while flinging through revealed history.
Do not treat automated or static checks as native visual, input, accessibility
or performance acceptance.

The v19 owner's qualitative feedback (reported for `676f218`, code 19; recorded
2026-12-20) passed direct block-to-block switching and failed empty-block
Backspace keyboard continuity; the full keyboard, geometry and data-safety
checklists remain unreported/unaccepted. See the
[v19 manual registry](../manual-acceptance.md#android-v19) and the
[roadmap](roadmap.md) for task status. Post-v19 Journal requirements above are
implemented in local source (including post-v20 scroll-toggle and Today+
changes) but are not verified on device; signed v20 has the pre-fix scroll
toggle and pre-rework capture behavior. Host Rust tests pass for the local
recovery/Todo changes (145 Core, 45 FFI), but the Android Kotlin/Compose checks
were not compiled or run here (no JDK/SDK/device).

The v15 physical task directions above are historical. For v17 verify mirrored
task swipes and nesting per the [current controls](README.md) in both layouts.
The post-v15 implementation extends replay to ordinary pages by canonical ID;
the foundation editor is excluded. Confirm that undo on a linked page leaves
the originating journal unchanged. Cold-start vs warmed scroll frame timing
still needs measured evidence from a provisioned device.

### Visual acceptance checks

- **Outline and Compact.** With the same seeded Today, check that Compact shows
  more content, Outline has more separation around branches, and both scroll
  to every block without clipping. Verify touch targets and text at enlarged
  system font sizes.
- **Sticky date.** Reveal earlier dates and scroll through two populated days.
  The visible date stays below the app bar and the next date replaces it at the
  section boundary. Neither notes nor date text overlap the app bar.
- **Persian RTL.** Use a Persian graph with a Jalali calendar and mixed Persian
  and Latin sample text. Align the heading to start, mirror indentation and
  controls, and keep embedded time ranges and numbers in readable order.

The screenshots describe the visual target. Use the interactive reference for
reveal, drag and toolbar behavior. Capture the equivalent states from Compose
to compare the first native build.

## Run the reference

The private snapshot in this review checkout lives under
`prototypes/android-journal/` and contains the original `index.html` and
`app.js`. It is excluded from Git locally. If you have another checkout, use
the owner-only preview or obtain the snapshot through a private channel.

From the review checkout root, serve the two files locally:

```sh
python3 -m http.server 4173 --bind 127.0.0.1 --directory prototypes/android-journal
```

Open [the local prototype](http://127.0.0.1:4173/) in a browser. Use the paired
layout controls in the header to compare Outline and Compact, and the language
control to switch between English and Persian. The sample journal uses browser
storage. Restore it from the overflow menu before repeating a scenario.

## Behavior to carry into Compose

| Area | Expected behavior | Acceptance check |
| --- | --- | --- |
| Today and history | Open on Today. Prefetch up to four older days without disrupting visible content. Reveal them only on an upward swipe at the end or via **Previous days**. Skip empty past days in the feed. Keep every date available in the calendar. | Start with both an empty Today and a populated Today. Reveal the next batch from each entry point. Confirm newest-to-oldest ordering, that an empty day can be opened from the calendar, and that returning to Today restores the main journal. |
| Dates and layouts | Show a tinted sticky heading for the visible day. Use the graph's calendar and language settings. In Persian, confirm Jalali display and RTL layout. Keep the same data in Outline and Compact. | Load older days and scroll across a date boundary in both layouts. Switch to a Persian graph and check stickiness, date labels, indentation, and mixed-script text. Confirm the layout switch preserves edits. |
| Block selection and drag | Hold a block to enter selection and tap more blocks to toggle them. The bullet opens block options; for task blocks, tapping the task glyph toggles status and holding it opens block options. Drag selected roots in reading order with their descendants. Show a drag preview and indicate the target depth. | Select a parent with nested descendants and a separate block. Move them across indentation levels, reject a drop inside the selection, and verify exact block order and ancestry after saving and reopening. |
| Completed tasks | Render completed tasks with strikethrough. The visibility filter changes display only. Preserve access to open descendants when filtering. | Complete a task, hide completed tasks, then show them again. Check that the task is still completed and that any open descendants remain visible. |
| Keyboard actions | Let the user show, hide and reorder actions, including Tomorrow. Keep the bar reachable when the keyboard opens. | Show an initially hidden action, reorder it, reopen the editor and trigger the action. Verify the retained order, then check the focused block and toolbar with the Persian IME. |
| Time records | Show saved time records under the corresponding journal day, with start time, end time and duration where available. | Open a day with multiple saved intervals and a neighboring day with different records. Compare the rows against Time Tracking. Verify civil-day assignment for an interval near midnight. Resolve how overnight intervals appear before implementing that case. |

The browser reference uses sample data, local storage and Tehran time to seed
Today. Native implementation should use the existing graph data, calendar and
session boundaries. Confirm the persistence scope for layout and toolbar
preferences before building it.

**Post-v19 supersessions:** the "Previous days" reveal entry point in the
prototype table above is superseded by natural scrolling history with the
visible button/label removed (`AND-JOURNAL-07`); the Completed tasks filter is
expanded into the display-only filter menu (`AND-JOURNAL-04`); the header
Today slot becomes Journal Settings while Today remains accessible
(`AND-JOURNAL-01`); the earlier Quick Capture shortcut becomes **Today+** with
tap-to-today and long-press Todo capture (`AND-CAPTURE-01`); and persistent
empty prompts/selection-like backgrounds are replaced per
`AND-PLACEHOLDER-01`/`AND-SELECT-01`. The prototype remains the historical
visual reference for density, rhythm and interaction.

## Compose entry points

These links refer to the Android development branch at `faf5403`.

| Area | Existing entry point |
| --- | --- |
| Journal route and feed | [`WorkspaceContent.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/WorkspaceContent.kt) contains `JournalScreen` and its outline view. [`MainActivity.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/MainActivity.kt) supplies the workspace route and calendar. |
| Journal reads and writes | [`NoteViewModel.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/NoteViewModel.kt) exposes session-scoped journal reads. [`JournalBlockEditor.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalBlockEditor.kt) owns inline edits and structural mutations. [`JournalController.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalController.kt) handles journal draft recovery. |
| Calendar and language | [`JournalDayPicker.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalDayPicker.kt) and [`WorkspaceCalendar.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/WorkspaceCalendar.kt) supply civil-date selection and formatting. |
| Gestures and keyboard | [`JournalOutlineGestures.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalOutlineGestures.kt) contains swipe and indent logic. [`JournalKeyboardTools.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/JournalKeyboardTools.kt) contains Compose keyboard actions. |
| Time Tracking | [`TimeTrackingController.kt`](../../apps/android/app/src/main/java/org/graphdesk/android/TimeTrackingController.kt) owns session-scoped time history and edits. Read journal records from the existing tracker data. |

## First native slice

Implement the Today-first journal feed, on-demand history, tinted sticky
headings, and the Outline/Compact switch in `JournalScreen`. Reuse the current
day picker, outline rows and session-scoped reads. Keep editor mutations,
gesture changes, toolbar customization and time-record integration for
follow-up slices. Verify that opening or revealing a date never creates a
journal page as a side effect.

## Verification

The standalone prototype was exercised in Chrome on December 15, 2026 at
360 × 740 and 412 × 820 CSS pixels. Observed coverage includes an English
Outline view, Persian RTL Compact view, grouped drag retaining nested time
records, inline note editing, hiding completed tasks, changing toolbar
visibility, and revealing history with the button. Sticky headings were
observed while scrolling. The browser check used pointer input.

Physical Android still needs coverage for rapid scroll across day boundaries,
swipe-triggered history, cross-depth group drag, keyboard action reorder,
time-record integration, and editing with Persian IME and keyboard insets.
Keep native results and acceptance status in the
[manual acceptance registry](../manual-acceptance.md).
