# Android journal UX reference

Use the interactive prototype to compare journal layouts before implementing the
native Compose refresh. Both layouts share the same journal data and editing
behavior. Outline gives each day and block more space. Compact reduces heading
height, spacing and indentation for quicker scanning.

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
| Block selection and drag | Hold a block to enter selection and tap more blocks to toggle them. The bullet opens block options. Drag selected roots in reading order with their descendants. Show a drag preview and indicate the target depth. | Select a parent with nested descendants and a separate block. Move them across indentation levels, reject a drop inside the selection, and verify exact block order and ancestry after saving and reopening. |
| Completed tasks | Render completed tasks with strikethrough. The visibility filter changes display only. Preserve access to open descendants when filtering. | Complete a task, hide completed tasks, then show them again. Check that the task is still completed and that any open descendants remain visible. |
| Keyboard actions | Let the user show, hide and reorder actions, including Tomorrow. Keep the bar reachable when the keyboard opens. | Show an initially hidden action, reorder it, reopen the editor and trigger the action. Verify the retained order, then check the focused block and toolbar with the Persian IME. |
| Time records | Show saved time records under the corresponding journal day, with start time, end time and duration where available. | Open a day with multiple saved intervals and a neighboring day with different records. Compare the rows against Time Tracking. Verify civil-day assignment for an interval near midnight. Resolve how overnight intervals appear before implementing that case. |

The browser reference uses sample data, local storage and Tehran time to seed
Today. Native implementation should use the existing graph data, calendar and
session boundaries. Confirm the persistence scope for layout and toolbar
preferences before building it.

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
