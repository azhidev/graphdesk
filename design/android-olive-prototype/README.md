# GraphDesk Android · Olive

A mobile design study for review. Open [index.html](index.html) directly in a current Chromium browser with [app.js](app.js) and [styles.css](styles.css) beside it. There is no build or server. Use a portrait viewport or narrow the window. Wide windows center a 460 CSS pixel workspace. Reload to restore the fictional examples.

The initial graph is Studio. Today is fixed to Wednesday, 30 December 2026 to match the [desktop demo](reference/desktop-original.html). The time sample starts at 14:32 and advances during the session. Weekend starts empty. Use fictional input only. No account, permissions, real graph, storage, tracker, remote font, or network service is involved.

## Route inventory

The five bottom destinations follow WorkspaceDestination in MainActivity. Each tab remembers its stack and scroll position while visiting another tab. The leading back control or Escape returns one level. Reselecting a tab from a child returns to that tab’s root. While editing, the tool strip replaces navigation. Use its checkmark to finish. These are in-memory routes, without URL or browser history integration.

| Destination or surface | Entry and behavior |
| --- | --- |
| Journal | First tab. Scroll from Today into older populated days. Previous and next arrows move one calendar day, including gaps. Today returns to the start. |
| Journal day, calendar and filters | Open a dated search result, task source or Pages row. The date artwork and calendar icon open a month grid. Dots mark populated dates. The filter icon offers Continuous or Day by day, completed tasks and optional sections. In single-day mode a fresh outward swipe at a boundary also changes day. |
| Quick capture | Floating pen on Journal or Tasks, or hold Today for a task. Add to today without leaving the current day. View follows the receipt. Closing an unfinished capture retains its text in this graph for this session. |
| Outline and keyboard tools | Tap text or Add block. Tap a dot for type, fold, child, time record and deletion. Checkboxes toggle completion. Priority badges open task options. The scrollable toolbar offers a page picker, task conversion, indent, outdent, sibling moves, time, tomorrow, options and customization. Enter splits, Shift+Enter adds a line, Backspace on an empty leaf removes it. Escape finishes. |
| Pages | Second tab. Filter and search the creation-ordered list. New page accepts slash paths and opens the first writing line. Pinning marks a row without affecting order. |
| Page detail and Related pages | Open a page, ancestor, child, inline reference or search hit. Rename and edit here. Incoming excerpts start expanded. Ordinary sources come first, newest update first, falling back to creation time. Newer creation breaks update ties. Exact ties retain source order. Journal sources follow by journal day, newest first. Expand nested notes independently. Source links return to the owning block. |
| Graph search | Header magnifier or Ctrl/Command+K. Search titles and block text across the graph including journals. A hit highlights the block. Back restores the query and results. The editor’s Page link picker separately lists ordinary pages and supports creating one from selected text. |
| Tasks | Third tab. Open and Completed, then All, A, B, C or No priority. Edit text inline, complete or reopen, adjust priority, follow a breadcrumb. Ordinary task options include an explicit date and a conversion-date reset. |
| Habits | Fourth tab. Today’s deadlines, progress, upcoming habits, completion controls, new and edit forms. Tap a habit for its 14-day history, streak, points and corrections. Archive there. Archived habits opens the restore path. Optional Journal schedules link into the same detail. |
| Time tracking | Fifth tab. Overview shows running timers, stop, start, activity creation and manual intervals. Tap a running timer to edit it. |
| Time history and report | History opens day and rolling week ranges with previous and next controls. Today’s report and Journal tracked time open the report directly. Tap intervals to edit or delete. A blank end time leaves a timer running today. |
| Settings and appearance | Header sliders open a full page. System, light or dark theme, writing size, English or Persian, Gregorian or Jalali, compact spacing and Journal choices apply immediately. |
| Daily Template | Child of Settings and the Journal filter sheet. Initially off per graph. Edit heading size, icon and text with a live sample. Lines use `# ` for headings, `- ` for notes, `- [ ] ` for tasks and two spaces per indentation level. |
| Editor toolbar | Settings or the keyboard symbol at the end of the editor strip. Toggle shortcuts and move them up or down. |
| Graph picker and local graphs | Tap the graph name on a primary screen, then Manage graphs, or use Settings → Local graphs. Confirm a switch, create an empty sample graph, close and reopen, or simulate a loading failure and retry. |
| Single note and draft recovery | Settings → Single note represents WorkspaceScreen.LegacyNote with Save and Reload. Draft recovery is available there and directly in Settings. Review, append to Today, or confirm discard of a fictional journal draft. |

## Design decisions

[Desktop Olive](reference/desktop-original.html) supplies the logo and icon paths, open writing surface, indented dot rails, warm dividers, priority colors, underlined references, sample stories and switched settings. The [Journal specification](../journal-prototype/DESIGN_SPEC.md), [hybrid capture](../journal-prototype/capture-hybrid.html), [retrieval](../journal-prototype/page-retrieval.html) and [journeys](../journal-prototype/workspace-journeys.html) informed the mirrored hillside date illustration, focused textarea, bottom sheets, return to results and capture from history. Related pages move below the outline. The main writing column has no desktop sidebar or device frame.

| CSS token | Light | Dark |
| --- | --- | --- |
| bg | #fcfbf8 | #222421 |
| paper | #fffefa | #292c27 |
| side | #f3f2ed | #1c1e1b |
| ink | #302f2b | #e7e7df |
| muted | #85847b | #999e91 |
| secondary | #67665e | #b4b8ac |
| line | #e7e5de | #363934 |
| hover | #eeede6 | #30332d |
| tint | #e7eadc | #39432f |
| accent | #626e46 | #b5c794 |

Secondary copy uses the stronger secondary color. Muted is reserved for marks and controls. Default writing is 16px with 1.6 line height, 19px nesting steps and 20px gutters. Narrow widths use 16px steps and gutters. Controls generally have 44px or larger targets. Inline references flow with the text. Logical properties, mirrored directional icons and automatic text direction support mixed scripts. Calendar and UI language are independent. System fonts include Vazirmatn when already installed.

## Review cases

These are expected results for prototype QA. Start each independent case with a reload.

### Owner Pages scenario

1. Open Pages. Include journal days is off. Expect exactly six ordinary pages in this order — Field notes, Atlas redesign / Interviews, Reading list, Mina Farahani, Atlas redesign, The Creative Act. No dated rows or journal block matches. Search for "Saturday" and expect no matches.
2. Clear the query and turn on **Include journal days**. Expect one interleaved list, sorted by actual creation timestamp descending. Each dated row has a Journal marker. Compare every Created label with this fixture.

| Row title | Created, demo local time |
| --- | --- |
| December 26, 2026 · Journal | Dec 30, 2026 13:00 |
| Field notes | Dec 30, 2026 10:00 |
| December 30, 2026 · Journal | Dec 30, 2026 08:00 |
| Atlas redesign / Interviews | Dec 29, 2026 17:00 |
| December 29, 2026 · Journal | Dec 29, 2026 07:00 |
| December 28, 2026 · Journal | Dec 28, 2026 11:00 |
| Reading list | Dec 28, 2026 08:00 |
| January 1, 2027 · Journal | Dec 27, 2026 15:00 |
| Mina Farahani | Dec 24, 2026 09:00 |
| December 23, 2026 · Journal | Dec 23, 2026 11:00 |
| Atlas redesign | Dec 18, 2026 09:00 |
| The Creative Act | Dec 15, 2026 12:00 |

3. December 26 was entered late. January 1 was planned early. Search for "Saturday" again and follow the December 26 hit. Return to the results, clear the query and edit the oldest ordinary page. Its Created label and position must stay fixed. Toggle the filter off and the original six rows should remain in their original order.
4. Create "Print proofs", write a block and finish. The page leads both lists. Try its name again and expect validation. From Atlas redesign inspect the visible related snippets, expand nested notes and open a source. Plain words remain editable text. An existing `[[Field notes]]` reference becomes an underlined navigation target after editing.

### Writing and dates

- Scroll to yesterday and capture a task for Today. Check the original reading position, then follow View. Switch modes while reading an older day. Verify normal scroll through a long day before using a boundary gesture or the date arrows. Navigate the calendar across New Year.
- Edit two blocks in succession, split a line, Backspace on an empty leaf, change nesting and undo or redo. Select words and use Page link. Cancel a new-title sheet and check editor selection. Try a fully composed Persian word and Shift+Enter.
- Visit December 27 and December 31 with the template off. Enable it and change the icon and size. Visit both days again without writing. Check that neither day appears in Pages with the filter on. Existing December 30 content is unchanged. Type into a preview row on December 31, finish, navigate away and return. Expect one tree with the edit. Delete its blocks deliberately, leave and return. The day stays blank. Repeat on empty Today in Weekend, using Quick capture as the first write.
- In Tasks, check December 26 for "Print two photos" despite its Mina link and December 30 creation. "Compare two layouts" belongs to December 28 despite the older Atlas page. "Check contrast" has an explicit December 31 date. "Return the library books" shows an approximate conversion date. Change filters, priority, text and completion. Follow an owning breadcrumb and return with the filter intact.

### Other destinations and states

- Complete a due habit, correct a previous day, adjust the deadline and points, archive and restore. Verify the count, streak and history. Enable scheduled habits in Journal.
- Start Reading while Design is running. Stop one timer, inspect both report ranges, then edit an interval. An end before start should leave the form open with an error. Move to a week without entries.
- Simulate opening error under Local graphs. Inspect loading, error, close and retry. Switch to Weekend, enter a note and return to Studio. Verify isolation, the original Studio timer and graph-specific template settings. Review and discard a draft. Reload resets every change.
- At 360, 390 and 430 CSS pixels, inspect both themes, both directions, Jalali month boundaries, a long path, larger writing size, software keyboard resize, short landscape height and visible keyboard focus. Check dialog dismissal and return focus. Verify text can scroll above the dock and that the document has no horizontal overflow. Only the tool strip should scroll sideways.

## Scope and evidence

This is a local HTML model. It uses DOM textareas, native browser dialogs, Intl dates, CSS safe areas and VisualViewport. Native Compose, Core/FFI, schema and the existing prototypes are untouched. The continuous default, creation-ordered flat Pages list, initially visible backlink excerpts, settings page and opt-in template behavior express this design request. Native preferences and implemented behaviors can differ.

Graph open, failure, draft recovery, save, undo and template materialization are simulated in memory. Document snapshots cover outline/page changes only. Theme, size, language and calendar are session-wide. Editing bilingual sample copy replaces that particular value with literal user text. Page references use title matching. This has no durable ID migration, conflict handling, transaction guarantees, synchronization or session protection. Template materialization is a synchronous demo operation. Cleared documents retain an in-memory marker. No durable day lifecycle decision is implied.

Habit recurrence uses fixed day intervals and a 14-day correction window. Points illustrate progression. Time uses one simulated day and clock, same-day intervals and summed concurrent time. Block time annotations are separate from timers. Reports refresh on navigation. No background service, notifications, time-zone reconciliation or midnight rollover. The browser does not reproduce native drag selection, haptics, IME handoff, device back handling, startup performance or TalkBack behavior.

Validation during Astra authoring was source review only, including route targets, fixture order, template state transitions and control wiring.

Independent browser QA on 2026-12-31 passed all eight scenario suites for [`67aead5`](https://github.com/azhidev/graphdesk/commit/67aead50a3d3acfaf04e633c2240d9f0e848adbb) ([GitHub Actions run](https://github.com/azhidev/graphdesk/actions/runs/52965910638)): Pages creation order/filter/search/edit; true journal identity and stable ties; Journal first-input template and Quick Capture; Tasks breadcrumb/edit/Undo and habits/time navigation; settings, graph error, search and calendar; responsive visual/overflow checks at 360, 390 and 430 CSS pixels with English light and Persian RTL dark. The [browser evidence artifact](https://github.com/azhidev/graphdesk/actions/runs/52965910638/artifacts/18329023702) contains 60 screenshots and results.json (expires 2027-01-07). Selected screenshots were visually inspected. These are browser-prototype checks, not all manual review cases, native Android tests or device/IME/accessibility acceptance.

Owner design review is pending. See [the registered roadmap note](ROADMAP_ENTRY.md). Native status stays in the [Android roadmap](../../docs/android/roadmap.md) and [manual acceptance registry](../../docs/manual-acceptance.md).
