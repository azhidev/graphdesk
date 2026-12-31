# Native Android foundation (M11-N1)

For the journal UX reference and current implementation notes, see the
[interactive journal UX reference](journal-ux-reference.md). The consolidated
item-level Android priorities, unique IDs, dependencies and validation
requirements are authoritative in the [Android roadmap](roadmap.md).

**Partially implemented.** The Android build and physical-device acceptance
require a provisioned host. This is a disposable development app, not a release
or a place for personal notes. Current human/native statuses are recorded only in
the [manual acceptance registry](../manual-acceptance.md#m11-n1--native-android-foundation).

The current Android adapter uses the [M11-N2.1 graph library and retained-session
lifecycle](graph-lifecycle.md). The N1 architecture and results below describe
the original single-graph baseline; the build instructions still apply. See
[Time Tracking v1](time-tracking.md) for the tracker workflow and database upgrade.

**Current implementation status (2026-12-26):** Signed v20/v21/v22
[CI evidence](../testing.md) and owner-reported results are recorded in the
[canonical acceptance registry](../manual-acceptance.md); remaining checks are
tracked in the [Android roadmap](roadmap.md). **Latest signed build:** Full CI
[run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731)
at `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed in `full` mode and
built/validated the signed Profile v25 APK (`versionCode` 25, package
`org.graphdesk.android`, APK SHA-256
`4e858cf667d3e6df9c840f54ad76511f00655106178c6421d84dbb7454ca4d75`, pinned
certificate SHA-256
`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea`) containing
Batch 1–4 and the post-v24 fixes plus the `7102ce6` versionCode bump and CI
fixes `1404482`–`12d5a99`; the JVM suite passed and instrumentation compiled
(not executed). See
[testing v25 evidence](../testing.md#v25-preparation--batch-14-full-ci-build-artifact-verification-and-signed-profile-apk).
Manual checks `AND-042`–`AND-062` remain **Not run** in the
[manual registry](../manual-acceptance.md#v25-preparation--ci-validated-signed-profile-apk-for-batch-14-manual-checks-not-run);
no device or phone validation was performed. The per-batch notes below
preserve the local validation recorded at each commit; v25 Full CI supersedes
their build/CI gaps while manual device checks remain open.

**Batch 5A (local only, not a release):** RTL editing controls, one-time Page
keyboard shortcut recovery, bounded native Day-by-day fling, stable Enter
viewport handoff, mint inline page links, and clickable Related Pages ancestors
are implemented after the verified v25 source. Application ID and `versionCode`
25 are unchanged; no signing or data/schema changes. See the [roadmap](roadmap.md#batch-5a--six-v25-owner-follow-ups)
and [validation limits](../testing.md#batch-5a--local-implementation). Daily
Templates, block attachments and block tags are planned, not implemented;
Sync and the delayed Journal scrolling crash remain deferred.

**Canonical schema 12 candidate (`CORE-12`, not a release):** Android schema
1–11 remains the upgrade baseline. The candidate adds the desktop substring
index as migration 12 and preserves Android's existing search and time tracking
paths. It rejects the incompatible desktop v11 fork; see the [backup and
rollback guidance](../data.md) before any reviewed upgrade. Daily Templates and
journal-day lifecycle work are outside this candidate.

The branch carries v23 source
(`versionCode` 23; no signed v23 CI artifact is recorded) with the
owner-reported v23 `AND-035` two-gesture header-reveal pass, plus pushed v24
changes (`versionCode` 24; commits `02a2517`/`b3627d1` plus CI fixes `e1d9a7c`/
`e123c16`) that address sustained-scroll coverage (crash not reproduced), blank
first-block Enter, IME continuity, animated Today+ return and first-swipe
hide-only tools (`AND-037`–`AND-041` Not run), alongside the CI caching/Fast
Profile workflow commit. Full CI
[run `51383413273`](https://github.com/azhidev/graphdesk/actions/runs/51383413273)
at `e123c16` passed the JVM suite, compiled instrumentation and built/validated
the signed Profile v24 APK (`graphdesk-e123c16-profile.apk`); manual phone
checks still require a provisioned device. See
[testing](../testing.md#v24-preparation--post-v23-journal-reliability-enter-ime-today-and-tools).
Local Batch 1 polish is committed as `c088a21` on `e123c16` (`versionCode`
remains 24; commit local/not pushed; no new CI run/APK for `c088a21`): source
removes the drag drop-target row fill, adds actionable-only swipe haptics,
sorts Related Pages newest-first, and polishes keyboard toolbar icons/action
options (`AND-SELECT-02`, `AND-GESTURE-02`, `AND-PAGES-03`, `AND-JOURNAL-10`;
local Rust tests passed 147/51, `git diff --check` passed; Android
compile/JVM/instrumentation/device validation not run, `AND-042`–`AND-045` Not
run; v24 CI `51383413273` covers `e123c16` only). Local Batch 2A is committed on
top of `a66947a` (`versionCode` remains 24; commit local/not pushed; no new CI
run/APK): it implements `AND-EDIT-04` empty TODO Backspace (multi-block empty
TODO removal, sole empty TODO in-place conversion keeping ID/focus/undo status),
`AND-EDIT-05` toolbar/undo-redo stability (no keyboard-toolbar remount across
block changes, committed-history enabled flags) and the `AND-JOURNAL-08`
usable-bullet follow-up (synthetic empty first bullet row with deferred
creation); local Rust tests passed 148/51 and `git diff --check` passed, but
Android compile/JVM/instrumentation/device validation was not run and
`AND-046`–`AND-048` remain Not run; prior v24 CI `51383413273` covers `e123c16`
only. Local Batch 2B is committed on top of `21e840d` (`versionCode` remains
24; commit local/not pushed; no new CI run/APK): it implements
`AND-JOURNAL-11` tall-day bottom/day-end boundaries including live IME viewport
and separate-gesture advance, the `AND-JOURNAL-02` Continuous follow-up
(~20% slower release momentum while direct tracking/Day-by-day stay unchanged),
`AND-GESTURE-03` editing-mode bullet/gutter swipes preserving focus, draft,
selection, composition and IME, and `AND-SELECT-03` customizable **Select
blocks** toolbar action plus multi-selection **Copy** of explicitly selected
blocks; `git diff --check` passed, Batch 2B has no Rust changes (prior Batch 2A
run remains 148/51), but Android compile/JVM/instrumentation/device validation
was not run and `AND-049`–`AND-052` remain Not run; prior v24 CI `51383413273`
covers `e123c16` only. Local Batch 3 is committed on top of `cff8383`
(`versionCode` remains 24; commit local/not pushed; no new CI run/APK): it
implements `AND-PAGES-04` (collapsed-by-default lazy nested descendant blocks
under Related Pages source blocks via a new guarded descendant read,
`parent_id`/`has_children` metadata and overlap-safe projection),
`AND-PAGES-05` (bracket-free reading-mode resolved inline links; raw editing
syntax/IME; customizable Page toolbar picker insertion outside links and
Change/Remove inside valid links with verified-occurrence replacement and
localized validation), `AND-PAGES-06` (slash-separated nested pages on the
existing flat `pages` storage without schema migration: ancestor auto-creation,
collision rejection, default-expanded collapsible full-path tree, child/
descendant links alongside Related Pages, full-path search and graph
isolation), `AND-PAGES-07` (atomic target plus normalized path-prefix subtree
rename preserving UUIDs/content/hierarchy/journal identity, preflighting
invalid/collision/reserved-journal titles, rewriting parsed `[[...]]`
references across journals/ordinary pages with structured-reference/FTS/
backlink consistency and full rollback; Android Rename page dialog) and
`AND-DESIGN-02` (existing Compact UI control moved from the Appearance dialog
into the Journal Settings dropdown, reusing `JournalCompactPreferences`
unchanged; duplicate control removed, no new panel/redesign). Batch 3 Rust
host tests passed locally (`graph-core` 153/153, `graph-ffi` 54/54) and
`git diff --check` passed, but Android Kotlin/Compose compilation, JVM unit
tests, instrumentation and device checks were **not run** (no JDK/Gradle,
Android SDK/NDK, emulator or device) and `AND-053`–`AND-057` remain **Not
run**; prior v24 CI `51383413273` covers `e123c16` only. A targeted pre-v25
safety review follow-up is committed locally on top of `d431578`
(`versionCode` remains 24; commit local/not pushed); it fixes two confirmed Batch 3 defects:
legacy synthetic ancestor rows now materialize a real, independently editable
parent only when explicitly tapped (`ensure_page_path`/FFI
`ensure_workspace_page_path`/Android synthetic-row wiring; ordinary browsing
stays read-only and existing/repeated paths and IDs are preserved), and
rewritten-page undo/redo history is safely rebased across prior edits, redo,
multiple affected pages, drafts and rename-to-descendant collisions instead of
being cleared (no stale reference resurrection, no global undo system). The
follow-up full Rust suite passed locally (`graph-core` **159/159**,
`graph-ffi` **56/56**, 0 failed) plus `git diff --check` (no output),
preserving the original Batch 3 `153/153` and `54/54` historical results;
Android compile/JVM/instrumentation/device validation was **not run** and
`AND-055`/`AND-056` remain **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-3-pages-references-and-compact-ui).
`SYNC-01` remains deferred (no merge/migration now), and the delayed Journal
scrolling crash investigation remains unresolved/not reproduced under
`AND-JOURNAL-02`/`AND-037`.

Local Batch 4 is committed locally on top of `faef51f` (`versionCode` remains
24; commit local/not pushed; no new CI run/APK): it implements
`AND-JOURNAL-12` (per-graph/per-block persistent outline expansion default-
expanded with explicit expanded state stored, effective auto-expansion
persisted across navigation/graph switches/restart, Related Pages disclosure
kept independent), `AND-PAGES-08` (selected-text Page action replacing only the
validated selected range with `[[title]]` after a searchable picker and, when
the title differs, preview/confirm; stale/composition/cancel/failure leave the
draft, cursor and selection intact), `AND-PAGES-09` (pure-Rust Gregorian/Jalali
conversion and strict localized date-label parser; manual ISO and localized
English/Persian date references resolve by journal-day identity, materialize
once without hijacking ordinary ISO-titled pages, and invalid/ambiguous
date-like labels never silently resolve; pure FFI date-label parser guards the
Page picker), `AND-JOURNAL-13` (Page first in default keyboard-toolbar order,
versioned migration of only the untouched legacy default order preserving
hidden/custom orders, Page picker listing ordinary pages/subpages only with
date shortcuts independent) and `AND-EDIT-06` (new-page picker title field
retains focus/keyboard from a non-empty editing block without editor refocus
during recomposition/autosave; success applies once at the saved/verified
target and returns focus; cancel/validation/failure preserve draft/cursor/
selection). The Batch 4 Rust host suite passed locally (`graph-core` **166/166**,
`graph-ffi` **57/57**, 0 failed; `git diff --check` no output), but Android
Kotlin/Compose compilation, JVM unit tests, instrumentation and device checks
were **not run** (no JDK/Gradle, Android SDK/NDK, emulator or device) and
`AND-058`–`AND-062` remain **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-4-block-expansion-selection-references-journal-dates-page-toolbar-and-title-focus);
prior v24 CI `51383413273` covers `e123c16` only.

The Android workspace opens today's **Journal**. Day-by-day and Continuous use
the same minimum viewport-height day layout, with longer days growing
naturally; Continuous only removes the day-boundary scroll restriction. Tall-day
and day-footer geometry tracks the live viewport, so a tall day's last block
remains reachable when the keyboard opens or resizes the viewport. In Day-by-day,
scrolling a tall day reaches its bottom before transitioning; continued drag or
fling past the footer stays on that day, and only a new separate gesture
starting at the day end advances to the next older day. Continuous inertial
flings consume 20% of release velocity through the pre-fling connection (about
20% slower than native momentum), while direct finger tracking and
Day-by-day release-velocity behavior remain unchanged.
Journal Settings controls the journal **Outline**/**Compact** layout (the
existing Compact toggle moved here from the Appearance dialog, saved per graph
through the unchanged compact preference), plus Related Pages, Tracked Time and
Scheduled Habits per graph. Scheduled Habits defaults off, shows a read-only preview for
the displayed date, and opens the Habits workspace for the full habit list.
A blank, accessibility-labelled writing row starts an entry without a visible
prompt. An empty Journal day shows an immediately visible normal-looking empty
first bullet row; tapping it opens the keyboard and starts the deferred first
block without persisting anything until meaningful input, while merely viewing
or tapping persists no blank page/block. Swipe upward toward history to open earlier journals, newest first.
The feed quietly prepares up to four older days with entries and reveals one at a time
as you scroll to the end of each day. A tinted date heading separates days.
The date stays at the top until the next day reaches it. Tap a date heading to open any date
in the calendar, including an empty day. Once a note saves, that day appears in date order in the feed.
Tap the writing line at the end of the outline to start a block, or tap an existing block to edit it in
place. The editor creates the page when you first tap to write. A blank final
root block remains available as the writing line. Resting copy and the inline
editor share the same full-width, vertically padded top-aligned text frame
inside the row, with row minimum height owned by the row, so text and following
rows keep their position when entering or leaving edit and when indenting;
wrapping from reduced width remains natural. Edits save after a brief
typing pause or when leaving the block, including on earlier journal pages.
Enter on a physical keyboard adds the next block; on a blank pending first block
of an empty Journal, Enter materializes that empty block and inserts exactly one
focused empty sibling, while merely opening persists nothing and whitespace-only
input remains a no-op (v24 commit). Shift+Enter inserts a line break.
Backspace or Delete in an empty leaf block removes it and focuses the
previous sibling, next sibling, or parent; an empty TODO among siblings is
removed the same way, while a sole empty TODO is converted in place back to a
plain empty bullet keeping its ID/focus and undoable task status, and the last
remaining non-TODO block and blocks with children, Done/other task status,
priority, links, or inline metadata are kept; removal is undoable. Swipe horizontally on a resting block or its bullet to
reveal the indent action. Swipe farther until the icon is highlighted to apply
one level on release. A long right swipe in LTR (left in RTL) toggles
Todo membership (clearing existing tasks, including Done); the opposite long
swipe marks Done. Drag toward the text to indent and toward the margin to outdent; the
directions follow the interface language. A subtle haptic fires once when an
indent/outdent or TODO/Done swipe becomes actionable and re-arms after
retraction or a non-actionable transition; it does not repeat per frame or fire
on scrolling/cancellation, and RTL mapping/thresholds are unchanged.
Hold and drag vertically to select a range, with scrolling at the screen
edges. Use the selection bar or swipe a selected block to move the group.
Up, Down, First and Last are in **Move** on narrow or large-text layouts. The
multi-selection bar adds **Copy** before Clear: copy writes only explicitly
selected unique blocks to the Android plain-text clipboard in visual outline
order, preserving internal line breaks and two-space indentation per depth on
every line, using live draft text where present, never auto-including
unselected descendants, adding no trailing newline and never mutating the
graph. Only explicitly selected blocks use the selection fill; search navigation
uses a temporary outline. During block drag, the destination row does not get
a colored fill: the dragged selection highlight and the drag overlay's
insertion/drop line indicate placement, without changing reorder behavior. The
drag preview keeps the initial
pointer-to-block grab offset and pointer coordinates, including during edge
auto-scroll, without a preview animation.

When a block is being edited, start swipes on its highlighted bullet or in the
indentation gutter. The text area keeps its native cursor, selection and IME
composition gestures. From that bullet/gutter the existing direction-aware
indent/outdent and TODO/Done swipes remain available while editing, with the
same thresholds, armed preview, actionable haptic and RTL behavior; committed
swipes apply to the active block while preserving its text, caret/selection,
composition, focus, keyboard visibility and drafts. The keyboard toolbar stays mounted with stable action order, placement and
bounds across block create/delete, and the permanent header Undo/Redo buttons
stay mounted and update only their enabled state from committed history. The
toolbar above the keyboard offers a page link picker first by default (so it
is visible on typical phone widths without scrolling), followed by horizontally
sliding indentation,
Todo status, links to today's, yesterday's, and
tomorrow's journals, and a customizable **Select blocks** action (default after
Tomorrow), with overflow chevrons in both directions and mirrored
gestures in RTL. **Select blocks** toggles the active editing block into or out
of multi-selection without clearing focus or editing, and the other editing
shortcuts are disabled while selecting. It does not change pages with a global horizontal swipe. Today,
Yesterday and Tomorrow show distinct icons, and the toolbar customization
button uses a keyboard icon; each action row shows its action icon, a compact
48 dp accessible toggle, move up/down controls, a drag handle and a single-line
ellipsized label. Customization keeps configured order/visibility, themes and
RTL behavior; the default-order change migrates only an untouched legacy
default while preserving hidden choices and custom orders. The
Page shortcut is a labelled, outlined action that opens a searchable page list
of ordinary pages and subpages only (journal-day entries are date shortcuts,
not ordinary pages); typing a new title offers page creation after normalized
duplicate checks, and selected or created pages are inserted as `[[title]]` at
the cursor. When the cursor is inside an existing valid `[[...]]` link, the
action instead offers **Change page** (replaces only that occurrence) and
**Remove link** (keeps the plain title without brackets); invalid, duplicate or
valid-date titles show localized feedback and focus/draft/undo/redo stay intact.
With a nonempty text selection, Page opens the picker prefilled with the
selection; choosing an existing page or creating a new one replaces only the
selected range with `[[title]]`, showing a preview and Confirm step when the
chosen title differs from the selected text, while unsafe, overlapping,
composing, stale or cancelled selections make no edit and preserve the draft,
cursor and selection. Opening the picker from a focused editing block focuses
its title/search field and keeps keyboard input there despite recomposition or
autosave; cancelling restores the block and draft, and success inserts once and
returns focus to the same block. Reading
mode renders resolved `[[...]]` links as colored bracket-free labels that
navigate to the page, while editing keeps the raw syntax and native cursor/
selection/clipboard/IME. Manual ISO and localized English/Persian Gregorian/
Jalali date references such as `[[2026-12-27]]` or `[[Dey 3, 1405]]` resolve by
actual journal-day identity (including renamed journal pages and leap/rollover
dates) and open the correct day in the selected calendar; valid dates
materialize their journal day once without creating ordinary pages or hijacking
an ordinary ISO-titled page, while invalid or ambiguous date-like labels never
silently resolve. Tap the Journal date to pick another day or browse months in the
selected calendar. The calendar applies to page search and the displayed labels of
resolved journal links. Journal dates and link destinations keep their ISO
identities.

Collapsing or expanding a block in a Journal or ordinary page outline is
persisted per graph and block across navigation, graph switches, recreation and
restart; unseen blocks default expanded, effective auto-expansion for focused
or navigation paths is kept, and Related Pages source-block disclosure remains
independent and collapsed by default for unseen entries.

Journal days and regular pages show a compact **Related pages** section built
from stored incoming links and backlinks only when external sources exist.
It loads source content only when expanded, groups
and deduplicates linked blocks by source page, and opens either the linked page
or its highlighted block. Source blocks start collapsed; expanding one lazily
loads its nested child/descendant blocks (including children without their own
page link) as indented read-only rows in original order without duplicating a
subtree already shown as another direct linked root. Ordinary pages sort before journal days; ordinary
pages sort newest stored `updated_at` then `created_at` first (existing
second-resolution columns, no schema change), while journal days sort by
canonical date newest first. Equal or missing metadata falls back to
case-insensitive title then ID without inventing timestamps.

Permanent Undo and Redo buttons sit in the app header for the journal and page
editor even when the keyboard is closed; they are disabled when history is
unavailable and are not part of toolbar customization. Undo/Redo targets one
journal day or ordinary page, not the last change anywhere in the graph.
Switching graphs retains at most two inactive histories in the current library;
closing a graph or restarting does not replay its history. The Outline/Compact
layout is configured from the Journal Settings dropdown menu (the old
duplicate control was removed from the appearance dialog), is saved per graph,
and is restored on startup and graph switch.
The secondary journal header tools (Calendar, Filter and Journal Settings) are
hidden initially and while browsing history, including past-date anchors. At the
top (Today position 0), a separate downward pull starting and ending at the top
reveals them, while a return gesture or fling ending at the top keeps them
hidden; the three icons open Calendar, Filter and Journal Settings
(`AND-035`, owner-reported passed on v23). When tools are visible at Today
position 0, the first separate swipe toward history hides all three controls
only and consumes that gesture/fling; the next separate swipe navigates
(`AND-041`, v24 commit). Today remains in the calendar
picker. History prepares silently after layout; see the [phone comparison
procedure](performance.md) before upgrading v16.

**Today+ (Quick Capture):** write directly in Today as usual. While reading an
earlier day, the end-aligned **Today+** shortcut (`امروز+` in Persian) has two
separate actions: **tap** returns to today's Journal position 0 with header
tools hidden, switching away from a non-Today anchor after reaching the top;
a new touch or swipe cancels the return animation without creating a page
(`AND-040`, v24 commit), while **long press** opens a focused Quick
Capture for a Todo in today's Journal and leaves the current reading position
intact. Both actions expose
localized accessibility labels. Check the date and Todo label above the
editor, then choose Add. Closing keeps a recovery draft together with its
note-vs-Todo intent; it does not save a journal block. Append+Todo is one
atomic transaction that resumes the same block ID/date/text/intent on retry,
including after a partial interrupted append; cleanup happens only after Todo
is confirmed. Recovered Todo drafts keep their intent and show a Todo label.
The confirmation offers View, or simply keep reading.

Vazirmatn Regular, Medium, SemiBold, and Bold are bundled with their OFL license.
Persian UI text uses Vazirmatn; user content containing Persian/Arabic script
uses it regardless of the graph or UI language while Latin text keeps the
platform default and mixed-direction text retains content direction. Fonts are
packaged with the app and never downloaded at runtime.

Before saving to the graph, the editor captures completed text edits in
private recovery storage. A failed or conflicting save preserves the typed
text for review. **Recovered drafts** lets you review draft text from the
older journal composer and save it to its original date and graph. Retries
reuse the original block ID.

**Pages** filters titles and calendar labels and searches saved block phrases
in the active graph (search results show full page paths). Slash-separated
titles such as `graphdesk/android` form a default-expanded collapsible tree
with full-path labels and synthetic ancestor rows where a parent page does not
exist. Tapping a synthetic ancestor row materializes a real, independently
editable parent page as one step without duplicating existing descendants or
changing their IDs/content, then opens it; ordinary browsing does not write.
Creating a nested page safely creates missing ancestors and rejects normalized
collisions. Parent pages show child/descendant links alongside Related Pages,
and each page outline has a **Rename page** action that atomically renames
normalized path-prefix descendants and rewrites parsed `[[...]]` references
across the graph. Retained undo/redo history for rewritten pages is rebased
onto the renamed titles and targets rather than cleared, so prior unrelated
edits and redo remain usable without resurrecting stale references, while
stored drafts are preserved and stale saves conflict. Choose a preview to open
the corresponding block. Ordinary pages use the same outline, tasks, links and
recovery as journal blocks. The Android Foundation page retains its single-note
editor and explicit Save.
Use Menu in the header or swipe a day heading toward the reading direction
to open the drawer. Choose a graph there or use **Manage graphs**. Block
swipes remain editing actions. Menu → Appearance
offers English or Persian and a system, light, or dark theme (the journal
Outline/Compact layout moved to Journal Settings). The workspace follows the
selected language direction. Language and theme are saved per graph, initially
using the previous global choices. Calendar choice is shared. **Follow language**
uses Solar Hijri with Persian and Gregorian otherwise. An explicit calendar
stays selected when the language changes. A previously saved report calendar
is carried forward as an explicit selection.

Journal pages use the existing graph schema. Older Android builds that
expect exactly one Android Foundation page cannot open that graph after it
contains journal pages.

## Architecture and storage

`apps/android/` is a standalone Gradle root. Its single Activity renders native
Compose/Material 3. A lifecycle ViewModel owns the draft and the last acknowledged
snapshot. The Android adapter serializes operations in-process and scopes each
native handle to one read or save on `Dispatchers.IO`; `finally` releases both
the Rust connection and the UniFFI handle even if its coroutine is cancelled.
This intentionally avoids keeping a connection open behind a stopped Activity.
Rotation does not create a second graph or persist a draft.
There is no WebView, Tauri, ORM, dependency injection framework, or network layer.

`crates/graph-ffi/` defines typed IDs, snapshots, and sanitized errors. Each
`GraphSession` owns one `graph-core::Editor` and SQLite connection behind a Rust
mutex, with a separate short-lived process-wide lock for open/bootstrap. Explicit
`closeSession()` revokes the session and drops the connection, including for Rust
aliases; generated `destroy()` releases the Kotlin-owned reference. Operations
return typed errors, and UniFFI contains unwinding Rust panics at the foreign
boundary. A poisoned session cannot continue making graph operations. This does
not promise recovery from aborts, allocation failure, or native memory faults.

Android supplies `Context.noBackupFilesDir`, never a user-entered path. Rust opens
only its fixed direct child `graphdesk-foundation.sqlite3`. The trusted platform
directory is an input to the native API, not an untrusted filesystem sandbox.
Creation reserves the path exclusively; reopen checks supported migration history
and rechecks identity on the writable connection. Open/migration errors never
trigger deletion, replacement, or fallback to a new graph. SQLite sidecars are
kept with the database, and all existing protections (FKs, transactions, WAL,
`synchronous=FULL`) stay enabled. An interrupted first migration may leave a
reserved but unusable file; the app fails closed. If the SQLite graph exists but
the fixture bootstrap was interrupted, only the missing fixture page/block is
created. The app is single-process and does not support concurrent writers,
file imports, or pointing it at personal graphs. Backup is disabled, with explicit
cloud and device-transfer exclusions in addition to the no-backup directory.

The fixture is one ordinary page and one editable root text block, initially
empty; it does not use desktop sample content. Saves call the existing
`EditAction::SaveText` with expected content and revision, and return only after
the core has acknowledged the commit. They preserve canonical IDs, FTS and
reference handling. The screen shows persisted content separately from input and
does not submit text while Compose reports an active IME composition. Journal
and ordinary outline editing have private block recovery and page-scoped undo/redo
(see the [journal UX reference](journal-ux-reference.md)). The app has no sync, account,
backup/restore, signing, or external graph handling; the internal APK workflow
uses the existing test signing material.

Desktop-specific orchestration stays where it is: Tauri commands own graph leases,
activation, recent/profile state, recovery storage locations, dialogs, and native
notification delivery; TypeScript owns renderer input, autosave, navigation and
draft reconciliation. SQL, edits, revisions, recovery primitives, and the desktop
demo already live in the shared core. This single-note workflow doesn't warrant
extracting a new shared application crate or copying desktop orchestration.

## Integration choices

- **UniFFI 0.31.2**, pinned for both macros/runtime and the host-only bindgen
  feature. Proc macros keep this small interface in Rust rather than maintaining
  a second UDL signature set. Both approaches support Kotlin/Swift, but the
  macro-defined, language-neutral records and synchronous object contract fit
  this boundary. Host Swift generation is a contract check, not iOS integration.
- Mozilla [Application Services' Gradle integration](https://github.com/mozilla/application-services/blob/main/megazords/full/android/build.gradle)
  provides a precedent for building Rust independently, generating foreign bindings
  from library metadata, and registering JNI outputs with AGP. Its multi-library
  Rust Android Gradle plugin and staging configuration are unnecessary here.
  GraphDesk uses plain [Cargo NDK](https://github.com/bbqsrc/cargo-ndk/tree/v4.1.2),
  AGP generated source directories, and the pinned CLI reading the Android ELF's
  metadata; no loading of that ELF on the host and no checked-in binding stubs.
- **Gradle 8.13, AGP 8.13.2, JDK 17, Kotlin/Compose compiler plugin 2.2.21** use
  [AGP's documented compatibility matrix](https://developer.android.com/build/releases/agp-8-13-0-release-notes)
  and [Compose's matching Kotlin/compiler model](https://developer.android.com/compose/setup-compose-dependencies-and-compiler).
  The [Compose BOM](https://developer.android.com/develop/ui/compose/bom/bom-mapping)
  `2025.08.01` coordinates Material 3, foundation and UI; AndroidX Activity
  `1.10.1`, Lifecycle `2.9.4`, and Coroutines `1.10.2` provide Activity/ViewModel,
  lifecycle-aware collection and I/O dispatch per [Android architectural guidance](https://developer.android.com/topic/architecture/recommendations).
  Exact direct versions are in the catalog; Rust desktop packages are unchanged.
- **JNA 5.18.1 AAR** supplies Android `libjnidispatch.so` for UniFFI Kotlin.
  **NDK r28c** (`28.2.13676358`) targets `arm64-v8a` at API 26. `compileSdk=36`,
  `targetSdk=35`, and Build Tools `35.0.0` are pinned; Android 8.0/API 26 is the
  Foundation minimum. NDK r28 aligns ELF by default and the Android-only Cargo
  target config makes the 16 KB maximum page size explicit. AGP uses uncompressed
  JNI entries for [16 KB APK alignment](https://developer.android.com/guide/practices/page-sizes).
  Verify **both** libraries' ELF segments, APK alignment, and ideally execution
  on a physical 16 KB device before claiming compatibility. No additional ABI is
  configured or supported by this milestone.

## Build on a provisioned host

Use Linux x86-64 with JDK 17, Android command-line tools/SDK, enough disk for the
NDK/SDK and Gradle caches, and the repo's pinned Rust `1.99.1` on `PATH`. Prefer
at least 8 GiB of RAM for a clean Gradle plus Rust build. `adb`
from SDK Platform Tools is needed for a device, not to build. After toolchain
installation is approved, with a valid `ANDROID_HOME` and SDK licenses accepted:

```sh
sdkmanager 'platforms;android-36' 'build-tools;35.0.0' 'ndk;28.2.13676358' 'platform-tools'
rustup target add aarch64-linux-android
cargo install cargo-ndk --version 4.1.2 --locked
cd apps/android
./gradlew --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest
```

For the release-like measurement variant, build the non-debuggable `profile`
build type with `./gradlew --no-daemon :app:assembleProfile`; it writes an
unsigned `app-profile-unsigned.apk` under `app/build/outputs/apk/profile/`
with the same application ID and `versionCode` (R8 remains off until keep
rules are validated). Sign it with the existing test keystore before
installing. `src/profile/AndroidManifest.xml` marks it shell-profileable so
Perfetto/simpleperf traces can separate debug overhead; the app data model and
signing identity are unchanged.

The wrapper is version- and checksum-pinned. Set `JAVA_HOME` (JDK 17); use
`ANDROID_HOME` or a Git-ignored `apps/android/local.properties` with `sdk.dir`.
Gradle invokes one-job Cargo NDK (`--locked`) with AGP's exact NDK location and
then the host bindgen using that native output as input. Both debug and release
use the same optimized Rust library. Native output/bindings are under
`app/build/generated/graphdesk/`, APK under `app/build/outputs/apk/debug/`, and
Cargo uses the normal workspace target cache. No Android prerequisite is needed
for `cargo test --locked -p graph-core` or the desktop's existing build.
The development app ID is **`org.graphdesk.android`**; keep it stable for the same
private graph and confirm namespace ownership before public release. A debug APK
uses local debug signing. Tagged test releases are signed with the project's
existing test certificate so they can be installed over previous test releases.

### Build an internal test APK without a tag

The [internal Android test workflow](../../.github/workflows/android-test-build.yml)
runs on pushes to `feature/android-native` or manually from **Actions → Android
internal test build → Run workflow** where that workflow is registered on the
repository default branch. **Dispatch availability risk:** `origin/main` at
`a77f192` currently contains only `android-test-release.yml` and lacks
`android-test-build.yml`, so GitHub Actions will not offer manual
`mode=full|fast-profile` dispatch until a separately approved change adds the
workflow to the default branch; do not alter `main` or workflow triggers as part
of an unrelated change. Full CI is the default on push (or manual
`mode=full`): it runs debug unit tests, compiles the instrumentation APK (device
execution is separate), builds the debug and non-debuggable profile APKs, signs
both apps with the existing `ANDROID_TEST_KEYSTORE_B64` test certificate,
verifies each certificate, application ID (`org.graphdesk.android`),
`versionCode` and APK packaging, and uploads the signed debug APK
(`graphdesk-<sha>-debug.apk`) as the `android-test-debug-apk` artifact and the
signed profile APK (`graphdesk-<sha>-profile.apk`) as the
`android-test-profile-apk` artifact, each retained for 7 days. A manual
`mode=fast-profile` dispatch runs only `:app:assembleProfile`, signs and
validates only the Profile APK and uploads only `android-test-profile-apk`; it
never runs both modes in one run. Both modes use pinned Gradle/Cargo caches and
rebuild workspace Rust crates and generated bindings from the current checkout;
see [workflow modes, caching and observed CI evidence](../testing.md#android-internal-test-build-workflow-modes-and-caching).
The optimization was pushed in `b3627d1` and exercised by Full CI run
`51383413273`; its cold-Cargo cache misses/saves and Gradle hit are recorded
there, while Fast Profile cold/warm runs remain unbenchmarked because manual
dispatch is unavailable from the current default branch. The run summary
includes the mode, commit SHA, `versionCode` and APK SHA-256 checksums. Download
the APKs from the run's **Artifacts** section. Current v25 evidence:
[run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731)
at `12d5a99` passed the JVM suite, compiled instrumentation and signed/validated
code-25 Debug/Profile APKs; checksums and limitations are in
[v25 evidence](../testing.md#v25-preparation--batch-14-full-ci-build-artifact-verification-and-signed-profile-apk).
Earlier v24 evidence remains:
[run `51383413273`](https://github.com/azhidev/graphdesk/actions/runs/51383413273)
at `e123c16` passed the JVM suite, compiled instrumentation and signed/validated
code-24 Debug/Profile APKs; checksums and limitations are in
[v24 evidence](../testing.md#v24-preparation--post-v23-journal-reliability-enter-ime-today-and-tools).
The v18 example remains
[run `50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155)
at `f636c0e` in [Android v18 evidence](../testing.md#android-v18).

The profile variant is non-debuggable and profileable for
[performance comparison](performance.md); it uses the same application ID,
test certificate and `versionCode`, so `adb install -r` can replace the debug
build (or a previous version) in place without clearing graph data. The two
variants cannot be installed side by side and share a `versionCode`, so
switching between them also uses `adb install -r`; verify the installed path or
variant when attributing measurements. No tag or GitHub Release is created, and
the workflow does not modify the app or the tagged release workflow (which
still publishes only the debug APK).

### Publish a tagged Android test build

The [GitHub Actions workflow](../../.github/workflows/android-test-release.yml)
builds the debug app and instrumentation APKs when a tag matching
`android-test-<7-character SHA>` is pushed. Only the app APK is published.
The repository owner configures the base64-encoded existing Android debug
keystore as the repository Actions secret `ANDROID_TEST_KEYSTORE_B64` once.
The workflow verifies the test certificate before publishing and uses its
GitHub Actions token to upload the file.

From the commit intended for the test release:

```sh
tag="android-test-$(git rev-parse HEAD | cut -c1-7)"
git tag "$tag"
git push origin "refs/tags/$tag"
```

Find the APK under the resulting pre-release in GitHub Releases. The hosted
build checks packaging and download integrity. Record physical-device results
in the existing acceptance registry.

To generate the real Kotlin or Swift contract on Linux without the Android SDK:

```sh
# From the repository root
cargo build --locked -j 1 -p graph-ffi --lib
CARGO_PROFILE_DEV_DEBUG=0 cargo run --locked -j 1 -p graph-ffi --features bindgen --bin graphdesk-bindgen -- \
  generate --language kotlin --no-format --crate graph_ffi \
  --config crates/graph-ffi/uniffi.toml --out-dir target/graphdesk-host-kotlin \
  target/debug/libgraph_ffi.so
# Repeat with --language swift and a separate output directory if needed.
```

## Physical-device verification

Use an authorized physical ARM64 device and a disposable installation; no personal
graphs, no device setting changes without approval, no clearing an existing install
to "repair" a graph. Record full SHA/dirty state, APK hash, SDK/NDK versions, device
model, Android/API, kernel page size and keyboard. Stop on loss of acknowledged data.

1. **AND-001**: From `apps/android`, set `apk=app/build/outputs/apk/debug/app-debug.apk`.
   `unzip -Z1 "$apk" | grep '^lib/'` must show only ARM64 native libraries including
   `libgraph_ffi.so` and `libjnidispatch.so`. Run
   `"$ANDROID_HOME/build-tools/35.0.0/zipalign" -c -P 16 -v 4 "$apk"`.
   Extract those two entries to a disposable directory and use `readelf -lW` on
   each; each `LOAD` alignment must be at least `0x4000`. Record `sha256sum "$apk"`.
   Set `ANDROID_SERIAL` to the authorized device, run `adb shell getconf PAGE_SIZE`,
   `adb install -r "$apk"`, and `adb shell am start -n org.graphdesk.android/.MainActivity`.
   Expect successful Rust initialization and visible graph/page/block UUIDs. Run
   `./gradlew --no-daemon :app:connectedDebugAndroidTest` with only the authorized
   device connected; this covers generated bindings with real private SQLite but
   does not replace force-stop/relaunch or keyboard observation.
2. **AND-002**: Write `GraphDesk — سلام دنیا!` followed by a newline and
   `Saved / یادداشت‌ها 📝`; save and verify acknowledged content and UUIDs. Edit
   the same block and save again; verify the same UUID. Type an unsaved suffix;
   it must not show in the acknowledged snapshot. Run
   `adb shell am force-stop org.graphdesk.android`, relaunch as above, and compare
   exact last acknowledged text and all three UUIDs. The unsaved suffix must not
   appear. Force-stop is not power-loss validation.
3. **AND-003**: Repeat mixed-script entry with the device's real Persian/English
   keyboard, not only paste or `adb shell input`. Inspect readability, cursor
   movement and finalized text, and check exact acknowledged content after save.

## Verification evidence

**Current v25 evidence (2026-12-26).** [Internal run
`51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at
`12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled
instrumentation and built/validated the signed Debug/Profile v25 APKs
(`versionCode` 25); artifact hashes, signing checks and limitations are in
[v25 evidence](../testing.md#v25-preparation--batch-14-full-ci-build-artifact-verification-and-signed-profile-apk).
CI did not install the APK, execute instrumentation or perform device/manual
checks; manual checks `AND-042`–`AND-062` remain **Not run**. Earlier v18
evidence follows as history.

**Historical v18 evidence (2026-12-19).** [Internal run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155) at
`f636c0e` passed the JVM unit suite, debug/profile/instrumentation compilation
and signing/alignment validation of both code-18 APKs; checksums, artifact IDs
and the failure/fix history are in [Android v18 evidence](../testing.md#android-v18).
CI did not install the APK, execute instrumentation, exercise in-place
upgrade/variant switch or capture a trace. Later [v18 owner feedback](../manual-acceptance.md#android-v18)
reopened geometry and continuous editing; immediate cold scroll remains open.
The local fixes are not in either v18 APK. The older build-input audit below
remains historical.

Audit: Ubuntu 24.04 x86-64 guest, native `feature/android-native` worktree initially
clean at `f81173244769d636066eece69a9ca06c361a7b05`; desktop and paused Tauri Mobile
are separate worktrees. Initial resources: 8.6 GiB free disk, 2 logical CPUs, 3.8 GiB
RAM, no swap. Rust/Cargo `1.99.1` is installed at `~/.cargo/bin`; only the host Rust
target is installed. No JDK, Android SDK, NDK, installed Gradle, Cargo NDK, ADB or
visible physical Android device. No large toolchain was installed or VM setting
changed. `./gradlew --version` failed before download because Java is unavailable.
Android Gradle configuration/compilation, Android ELF generation, APK,
instrumentation, physical force-stop persistence and native input are not verified.

Host Kotlin and Swift code generation ran against the real Linux cdylib. The
pinned CLI built once in this guest; later recompilation attempts were killed
with SIGKILL, so the already-built same-version CLI generated bindings from the
final cdylib. A separate Linux C ABI smoke exercised Unicode save, the typed
closed-session error, and exact SQLite content/IDs after reopen. The desktop
dependency tree has no edge to `graph-ffi` or UniFFI. The published wrapper JAR
SHA-256 matched Gradle's official checksum; JNA AAR inspection
found the ARM64 dispatch library with `0x4000` LOAD alignments. These are partial
build-input checks, not APK/alignment or device evidence. No schema or existing
Cargo lockfile package records changed. Svelte type checking and production frontend
build passed; schema/other Python checks passed (48). Node regressions: 202 passed,
two assertions in `workspace-polish.test.mjs` failed identically in a pre-change
`git archive` of `f811732` (shared workspace roles and visible header save label).

The Ubuntu locked workspace run passed 126 Core tests, 8 FFI tests and 46 of 47
desktop tests. The desktop failure is a preferences IPC fixture mismatch:
`m5_notes_search_preferences_and_stale_sessions_ipc` expects defaults without
two habit-notification fields that the adapter includes. Both the implementation
and expected fixture are unchanged from the baseline. An isolated baseline
execution could not finish compiling `gio` (SIGKILL); there is no baseline
runtime result for that test from this run. No desktop app launch was attempted.

### Habits

Open **Habits** and enable the extension for the current graph. Create a positive
habit with a fixed or after-completion interval in days, anchored at save time
in a named IANA zone. Negative habits have no schedule. Record a completion or
lapse, or explicitly confirm a lapse-free interval by reviewing both endpoints.
History preserves confirmations, lapses, completions and voided reports.
Archive/restore definitions or void/restore individual reports. Disabling the
extension keeps its data in the graph. Journal and Time Tracking remain independent.
