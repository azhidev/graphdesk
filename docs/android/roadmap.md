# Android roadmap

This is the authoritative Android development roadmap for the native Compose
client. It consolidates the earlier M11-N1/N2.1, draft-recovery, Time Tracking,
journal UX, v15 interaction and prototype follow-up work into one ordered,
dependency-aware list. The root [development roadmap](../roadmap.md) keeps the
cross-platform milestones and points here for Android item-level planning.

Manual outcomes and owner feedback are recorded only in the
[manual acceptance registry](../manual-acceptance.md). This roadmap does not
request a manual test batch; its checks become requests only after an
impact-based selection recorded in that registry.

## Reading the roadmap

- **Status:** `Implemented` means source exists, not that it is natively
  accepted. `Partially implemented` has known remaining work or validation.
  `Planned` is not started. `Blocked` depends on a provisioned Android host
  and device. `Validation pending` is implemented work whose device checks have
  not run.
- **Order:** correctness and data safety first, then graph/session and shared
  architecture dependencies, then UX changes. Validation prerequisites are
  listed with each item rather than silently counted as complete.
- **Evidence boundary:** current guest tooling lacks Java/JDK 17, Android
  SDK/NDK, Gradle execution, Rust/Cargo and a device/emulator. Static review and
  source/resource cross-checks are not compilation, instrumentation, native
  input or visual acceptance. Existing v15 host checks covered Rust/FFI and host
  Kotlin binding generation, not Android.
- **Compatibility constraints:** preserve application ID
  `org.graphdesk.android`, existing test signing/upgrade compatibility and an
  increasing `versionCode` (currently 16). Do not create a separate app, change
  unrelated desktop behavior, or push/publish without explicit approval. Keep
  graph data local and isolated, preserve canonical IDs and schema migrations,
  and do not substitute client shadow state for core operations.

## Implemented baseline carried into this roadmap

**Last verified build:** successful v15 CI run `50314728849` at `99779c4`
(owner-provided). This does not verify HEAD or any subsequent local edits.
Consolidated builds, test execution, device acceptance and distribution are
deferred. Preserve v15 for the pre-change visual audit.

### Working-tree architecture decisions

- AND-HIST-01: retain the active Editor and at most two inactive Editors in
  library-local LRU order. Rotate the session capability on activation; explicit
  close, eviction or library destruction ends that history. No serialized undo.
- AND-PAGES-02: editable linked pages, not backlink-only indexes. Reuse the
  outline editor and its per-block recovery records. A scope is an ISO journal
  day or `page:<canonical UUID>` resolved in the active graph, never a title.
  Exclude the foundation note (its single-root invariant and Save UI remain).
  Undo targets exactly one core page. Creating a page and inserting its link
  are separate operations; undoing text never deletes the linked page. No
  cross-page moves, schema changes or client history stack.
- AND-SEARCH-01: keep title/calendar filtering; add Persian-normalized core
  phrase search over saved blocks with page/block ID navigation. Back should
  return to the same query and reading position, not reset the destination.

- **M11-N1 foundation:** Compose/Material 3 shell, UniFFI graph/session
  boundary, journal/outline editing, gestures, calendar/language/theme, compact
  and toolbar preferences, and the approved Journal visual tokens from the
  [prototype spec](../../design/journal-prototype/DESIGN_SPEC.md). Original
  single-graph details and build instructions are in [Android README](README.md).
- **M11-N2.1 graph lifecycle and single-note draft recovery:** private graph
  catalog, retained sessions and per-graph recovery store; see
  [graph lifecycle](graph-lifecycle.md).
- **Time Tracking v1:** graph-local activities, independent Start/End and manual
  history; see [Time Tracking](time-tracking.md). Existing partial owner
  feedback is preserved in the [registry](../manual-acceptance.md).
- **Journal v15 interaction pass:** empty-block removal and focus fallback,
  physical-direction task swipe, expandable Related Pages, Page shortcut and
  toolbar overflow, permanent header Undo/Redo for journals, compact setting in
  appearance settings, Today header reveal, pointer-anchored drag preview, and
  bundled Vazirmatn typography. Static review and host checks are recorded in
  [journal UX reference](journal-ux-reference.md); device scenarios remain
  `AND-009`–`AND-013`. Historical v15 host evidence on `feature/android-native`
  at base `a679183` plus local v15 changes (Ubuntu 24.04 x86-64, Rust 1.99.1,
  clean temporary target) passed 136 Core and 34 FFI tests, with a Milestone A
  rerun passing all 35 FFI tests including cross-day recovery and post-redo
  revision checks; host bindgen generated Kotlin from the Linux library. That
  evidence did not compile Kotlin or validate Android ABI, UI, upgrade
  persistence or speed.

## Ordered tasks

| Order | ID | Priority | Task | Current status |
| --- | --- | --- | --- | --- |
| 1 | AND-EDIT-01 | P1 | Block editor text-frame layout stability | Implemented; Android verification pending |
| 2 | AND-EDIT-02 | P1 | Editor interaction reliability and v15 hardening | Implemented in source; validation pending |
| 3 | AND-HIST-01 | P1 | Graph-specific independent undo/redo | Implemented in source; validation pending |
| 4 | AND-BUILD-01 | P1 | Provisioned Android build, upgrade and device prerequisite | Blocked |
| 5 | AND-DRAFT-01 | P1 | Single-note draft recovery device validation | Implemented; validation pending |
| 6 | AND-TIME-01 | P1 | Time Tracking v1 remaining upgrade/device validation | Implemented; validation pending |
| 7 | AND-PERF-01 | P1 | Journal interaction performance baseline and optimization | Measurement blocked |
| 8 | AND-AUDIT-01 | P2 | Complete-day native baseline audit before visual changes | Planned; blocked by build |
| 9 | AND-DESIGN-01 | P2 | Shared semantic design system | Shared theme in source; audit pending |
| 10 | AND-JOURNAL-01 | P2 | Journal spacing, empty Related Pages and three-button header | Implemented in source; validation pending |
| 11 | AND-NAV-01 | P2 | Sliding drawer navigation, menu and gesture ownership | Implemented in source; validation pending |
| 12 | AND-PAGES-01 | P2 | Pages visual and navigation redesign | Implemented in source; validation pending |
| 13 | AND-CAPTURE-01 | P2 | Hybrid Quick Capture | Approved and implemented in source; validation pending |
| 14 | AND-PAGES-02 | P2 | Capture-to-retrieval and ordinary-page editing | Implemented in source; validation pending |
| 15 | AND-SEARCH-01 | P2 | Search saved blocks and return to results | Implemented in source; validation pending |
| 16 | AND-JOURNEYS-01 | P2 | Whole-app interaction and visual polish | In progress; native audit outstanding |

### AND-EDIT-01 — Block editor text-frame layout stability (P1)

**Description:** Keep a block's text in the exact visual position when entering
or exiting inline edit mode, with no vertical or horizontal shift. Resting and
editing rows must use the same content width, vertical padding and top alignment
at every nesting depth. Indent/outdent must not change block height or shift
surrounding rows except natural wrapping caused by the reduced width. Preserve
the cursor, selection, multiline editing, soft keyboard behavior, RTL layout and
nested structure.

**Status / implementation:** Implemented in source on 2026-12-18.
`JournalBlockTextFrame` in `JournalDesign.kt` is now the shared frame for both
resting text in `WorkspaceContent.kt` and `JournalTextBox` decoration in
`JournalEditControls.kt`. The editor no longer adds its own
`BasicTextField.heightIn(min = rowMinHeight)` or centers shorter text; row
minimum height remains owned by the outline row. Placeholder text fills the
shared width so multiline `Text` and `BasicTextField` layout match. Added
`JournalBlockLayoutTest` for view/edit geometry across LTR/RTL, outline/compact,
nesting and wrapped text. Static/source verification only in the current guest;
no Android compilation, Compose test execution, device run or manual request was
performed.

**Dependencies:** Existing Journal metrics, outline rows and editor state
machine. No blocking source dependency.

**Files/components:** `JournalDesign.kt`, `WorkspaceContent.kt`,
`JournalEditControls.kt`, `androidTest/.../JournalBlockLayoutTest.kt`; related
reference notes in `journal-ux-reference.md` and this roadmap.

**Acceptance criteria:**

- Resting text and the editing field have the same left/right bounds, top
  position, width and line layout inside the row at the same depth.
- Entering/exiting edit does not shift the text, task/priority controls below
  it, or surrounding rows; row height is unchanged for the same wrapped line
  count.
- Nested/indented blocks use the same vertical frame metrics as root blocks;
  indent/outdent preserves height for non-wrapping text and only reflows
  naturally when width changes wrapping.
- Cursor, selection, IME composition, Enter/Shift+Enter, empty-block Backspace
  handling, soft keyboard actions, RTL alignment and nested gestures are
  preserved.
- Existing `JournalTextBox` callers (including draft recovery) continue to work.

**Required validation:** On a provisioned host, compile debug and
instrumentation APKs and run `JournalBlockLayoutTest`,
`WorkspacePresentationTest` and the existing Android instrumentation suite.
On a device, verify LTR/RTL, Outline/Compact, nested indent/outdent and
single/multiline editing with soft keyboard and physical keyboard; confirm no
shift or height jump entering/exiting edit. Do not claim native visual
acceptance from static review.

### AND-EDIT-02 — Editor interaction reliability and v15 hardening (P1)

**Description:** Protect acknowledged edits and harden interactions already
introduced in v15. Finish and verify delayed/failed save isolation (start or
move a block on day/page B while A has a pending/failed save; A's draft, save
guard and recovery remain intact until acknowledged), undo/redo on a still-
focused block (reconcile text and base revision before further typing), focus
fallback after nested deletion, empty-task safety, last-line protection, IME
composition handling and graph-switch behavior. Verify swipe cancellation vs
scroll, group drag at both edges and nesting, and backlink highlight timeout
independent of navigation. The one-day result pruning fix in
`JournalBlockEditor.applyStructure` is already implemented.

**Status / implementation:** Implemented in source on 2026-12-18; Android
compilation, unit/instrumentation execution and device validation are pending.
Clean focused exit/flush and text reverted to its saved base no longer start
no-op work or enter `working`, so clean edits do not set `blocksGraphChange` and
block a quick graph switch. Unfocused settled edits are pruned when input
finishes unless they still await an outline; settled edits awaiting a refresh
are kept, and lower-revision stale outlines are ignored without dropping saved
text, while a fresh outline prunes the unfocused edit. Per-block serialized work
and session-guarded coroutine updates keep delayed/failed saves isolated across
days and sessions; focused undo/redo replay reconciles base/revision and text
before further typing. In `WorkspaceContent.kt`, backlink highlights carry a
block ID plus an incrementing token: repeating a request for the same block
restarts the 1600ms timer, and an older timer cannot clear a newer highlight.
The existing focus fallback after nested removal, empty-task/last-block
protection, IME/physical-key handling and gesture routing were reviewed
statically with no additional source change identified. Only static/source
inspection ran in the current guest; no Android test was compiled or executed
and device scenarios `AND-009`–`AND-012` remain unrun.

**Dependencies:** `AND-EDIT-01`; `AND-BUILD-01` for device validation; graph
lifecycle/session ownership.

**Files/components:** `JournalBlockEditor.kt`, `JournalEditControls.kt`,
`JournalOutlineGestures.kt`, `JournalHistory*.kt`, `JournalKeyboardTools.kt`,
`WorkspaceContent.kt`, `WorkspaceRelatedPages.kt`, `NoteViewModel.kt`,
`androidTest/.../JournalBlockEditorTest.kt`, related instrumentation/unit tests.

**Acceptance criteria:**

- A delayed/failed save on A never loses or overwrites A's draft/recovery while
  B is edited or structurally changed; retries reuse original IDs.
- Undo/redo while a block remains focused reconciles text and base revision
  before further input, with no stale overwrite.
- Focus after nested deletion, empty task/last-block safety, IME composition and
  graph switch guards behave as documented.
- Swipes, drag preview, scrolling and backlink highlight do not cancel each
  other or leave stale state; v15 manual scenarios `AND-009`–`AND-012` are
  validated on device when requested.

**Required validation:** Focused unit/controller tests plus Compose
instrumentation on a provisioned host; device checks for `AND-009`–`AND-012`
with the delayed-save/undo addition recorded in the manual acceptance registry.
Preserve existing tests and record any failure before changing code.

### AND-HIST-01 — Graph-specific independent undo/redo (P1)

**Description:** Make Undo/Redo graph-specific and independent across graph
switches. Switching from graph A to B and back to A restores A's undo/redo
history and availability; operations in B must never affect A's history, and
history/redo must not leak across graphs. Keep history bounded and use the
existing core `graph-core::Editor` history instead of a client shadow stack.
Preserve the existing journal-date scope and ordinary-page disabled state until
the separate page-editing work (`AND-PAGES-02`) defines page-scoped behavior;
no history replay after app reopen unless separately designed.

**Status / implementation:** `GraphLibrary` now keeps bounded graph history
across switches without reusing the old session ID. See the architecture
decision above. AND-PAGES-02 supersedes the earlier read-only limitation.

**Dependencies:** `AND-EDIT-02` (focused-block undo reconciliation), M11-N2.1
graph lifecycle, core bounded editor history. Architecture note: preserving
history per graph must not retain unbounded SQLite connections or unbounded
memory; confirm whether retained sessions or bounded per-graph history are used
before changing lifecycle/FFI contracts. If the core/host contract changes,
add Rust tests and update the documented session guarantees.

**Files/components:** `crates/graph-core/src/editor.rs`,
`crates/graph-ffi/src/library.rs`, `crates/graph-ffi/src/lib.rs`,
`apps/android/.../AndroidGraph.kt`, `JournalBlockEditor.kt`, `NoteViewModel.kt`,
`MainActivity.kt`, `WorkspaceContent.kt` and related tests.

**Acceptance criteria:**

- Edit/undo on graph A, switch to B (with no history or unrelated edits), then
  return to A: A's undo and redo stacks, revision/text reconciliation and
  enabled/disabled controls are restored; operations in B do not mutate A.
- Switching A→B→A while a block is focused or a save is pending preserves the
  draft/save guards and does not replay stale history.
- Memory/history remains bounded per graph; closing/destroying a graph session
  releases resources without cross-graph effects.
- Existing journal-date scope and ordinary-page disabled behavior remain
  explicit until `AND-PAGES-02`.

**Required validation:** Rust core/FFI tests for multi-graph history
preservation, isolation, bounds and revision reconciliation; Android
controller/unit/instrumentation tests where possible; device checks of A/B/A
with Undo/Redo and focused edits. Review the existing `AND-010` manual scenario
scope when this changes header history behavior; update the registry only when
actually requesting/recording results.

### AND-BUILD-01 — Provisioned Android build, upgrade and device prerequisite (P1)

**Description:** On a provisioned host with JDK 17, Android SDK/NDK, pinned Rust
and an ARM64 device/emulator, build and verify the debug and instrumentation
APKs, packaged native libraries/alignment, application ID, test signer and
monotonic `versionCode`. Perform a disposable in-place upgrade over the previous
test release preserving exact graph/page/block IDs and content. Keep the existing
app identity/signing path and do not publish or release without explicit
approval.

**Status / implementation:** Blocked in the current guest: no JDK 17, Android
SDK/NDK, Gradle, Rust/Cargo, adb or device/emulator is available. Internal
workflow [`.github/workflows/android-test-build.yml`](../../.github/workflows/android-test-build.yml)
provisions JDK 17, Android platform/build-tools/NDK and `cargo-ndk`; its
`workflow_dispatch` (or a push to `feature/android-native`) is the shortest
existing build/test validation route without installing a full local toolchain,
subject to explicit owner approval to trigger or push. No dispatch, push or
Android build has been performed for the current tree. Local Gradle build
instructions and earlier scoped results remain historical, not validation of the
current tree.

**Dependencies:** None in source; requires approved toolchain/device
environment. Required by all device-validation tasks and visual/performance
acceptance.

**Files/components:** [Android README](README.md),
[`.github/workflows/android-test-build.yml`](../../.github/workflows/android-test-build.yml),
`apps/android/app/build.gradle.kts`, signing/packaging configuration.

**Acceptance criteria:** `AND-001` / `AND-005` packaging, launch, private SQLite
fixtures/lease checks and in-place upgrade pass on an identified build; SHA, APK
hash, versionCode, signer, device and Android version are recorded in the
registry. Identity remains `org.graphdesk.android` with no separate app.

**Required validation:** Build on a provisioned host (or reviewed internal
workflow), run unit/instrumentation APKs and record host/device evidence.
Existing partial `AND-002`/`AND-004` owner results remain historical and are not
overwritten.

### AND-DRAFT-01 — Single-note draft recovery device validation (P1)

**Description:** Verify the existing single-note private draft recovery flow on
device: finalized draft acknowledged, force-stop/reopen, review before
restoring, explicit Save, per-graph isolation and discard. Keep the private
per-graph recovery store and never silently convert drafts into saved notes.

**Status / implementation:** Implemented in source; device validation pending
(`AND-006` not run).

**Dependencies:** `AND-BUILD-01`; reuses graph lifecycle/recovery store.

**Files/components:** [Graph lifecycle](graph-lifecycle.md),
`NoteViewModel.kt`, `JournalController.kt`, recovery preferences/store code and
future production-editor recovery integration (`AND-PAGES-02`).

**Acceptance criteria:** `AND-006` scenario passes with exact draft comparison,
explicit save, isolation between graphs and discard; no unsaved text is
committed without acknowledgement.

**Required validation:** Disposable device procedure in the registry; do not
claim pass from static checks.

### AND-TIME-01 — Time Tracking v1 remaining validation (P1)

**Description:** Complete device validation for the existing graph-local
Time Tracking v1 slice: in-place upgrade from an older graph preserving exact
note/IDs, concurrent activities, independent End, force-stop/relaunch and graph
isolation, plus manual overnight/correction/history validation and clear
validation errors. Preserve existing partial owner feedback and scope limits
(no journal integration, sync, reminders or reporting).

**Status / implementation:** Implemented; `AND-007` has partial owner feedback
for reopen of an active interval and concurrent independent End on older
prereleases. Full `AND-007` and `AND-008` remain unverified.

**Dependencies:** `AND-BUILD-01`; existing tracker storage/UI.

**Files/components:** [Time Tracking](time-tracking.md),
`TimeTrackingController.kt`, `TimeTrackingScreen.kt`, `ManualTimeDialog.kt`,
`TimeTrackingHistory.kt`, `docs/testing.md` evidence.

**Acceptance criteria:** `AND-007`/`AND-008` pass as specified; historical
evidence and partial results stay recorded in the registry.

**Required validation:** Disposable upgrade/device procedure when selected;
do not duplicate the already-confirmed partial paths without an impact reason.

### AND-PERF-01 — Journal interaction performance baseline and optimization (P1)

**Description:** Measure identical Today-to-history flings on one seeded graph
and phone, first cold after process start then warm; separate debug and
release-equivalent results; compare missed deadlines and p50/p95/p99 frame
times. Correlate Perfetto/Macrobenchmark frames with four-day prefetch,
visible-day time reads, Compose layout, text/artwork and GC before optimizing.
Verify swipe cancellation vs scroll, group drag at both edges, nesting and undo,
and the independent backlink highlight timeout. Record actual evidence instead
of inferring performance from static review.

**Status / implementation:** Today-first prefetch, lazy rows, sticky dates and
tool reveal are implemented; measurement pending and blocked by toolchain/device
(`AND-013`). Optimize only evidenced hotspots.

**Source investigation:** A day reveal adds complete sections; short days measure
their heading, details, rows and footer, while a visible range transition can
request a time summary and an external-link hint. The four-day batch, outline
refresh and these reads share the native library gate. A cold read, lock wait,
image/text layout and a missed frame are distinct hypotheses. Static inspection
cannot rank them. `AndroidGraph` now wraps synchronous IO calls with fixed-label
Perfetto slices `Journal.prefetch`, `Journal.outline`, `Journal.linkHint`,
`Journal.backlinks`, `Journal.timeSummary` and `Journal.timeDetails`. They exclude
queue wait, never log content, and do not change prefetch, caching or threading.
Compare identical cold/warm flings with short vs long days, then expanded vs
collapsed backlinks. Correlate slices with FrameTimeline, main-thread measure,
GC and scheduling; check drag, RTL and capture visibility separately. No FPS or
latency conclusion until the deferred trace run.

**Dependencies:** `AND-BUILD-01`, `AND-EDIT-01`, `AND-EDIT-02`.

**Files/components:** `WorkspaceContent.kt`, `JournalHistory.kt`,
`JournalHistoryScroll.kt`, `JournalArtwork.kt`, `JournalDesign.kt`, tracing/
fixture setup.

**Acceptance criteria:** Recorded build/device/workload results and frame trace;
no regression in gesture/cancellation/nesting behavior; any optimization is
justified by measured evidence.

**Required validation:** `AND-013` host/device trace procedure when selected;
keep automated and native evidence distinct.

### AND-AUDIT-01 — Complete-day native baseline audit before visual changes (P2)

**Description:** Before the visual changes in `AND-DESIGN-01`,
`AND-JOURNAL-01`, `AND-NAV-01`, `AND-PAGES-01` and `AND-CAPTURE-01`, walk one
complete day on a disposable seeded graph: first graph/first note, task filter,
habit report/correction, concurrent timers, review by day, graph switch and
restart. Include empty, failed and recovered states, insights and notification
availability. Compare native captures against the approved prototype on small/
large phones and tablet, both densities, FA/EN, mixed text, Jalali/Gregorian,
dark/light, large text and TalkBack. Check 48 dp interaction areas independently
of visual sizes, especially 36–40 dp Related Pages rows, reachable actions and
no clipped input.

**Status / implementation:** Planned; blocked by `AND-BUILD-01`. Existing v15
static review does not substitute for this baseline. Its findings inform the
visual/dependency acceptance of the later tasks.

**Dependencies:** `AND-BUILD-01`; uses existing manual registry workflow.

**Files/components:** [Manual acceptance registry](../manual-acceptance.md),
`design/journal-prototype/DESIGN_SPEC.md` and screenshots,
`design/journal-prototype/capture-hybrid.html`, app screens.

**Acceptance criteria:** A recorded baseline with environment/build provenance
covering the listed states and accessibility/input checks; new issues are
triaged into roadmap items or registry failures without overwriting history.

**Required validation:** Device/TalkBack/screenshot comparison when a stable
build and environment are available. Do not request a large manual batch;
select at most a small numbered batch when actually requested.

### AND-DESIGN-01 — Shared semantic design system (P2)

**Description:** Use the approved Journal prototype as the visual reference and
consolidate `JournalColors`/`LocalJournalColors` and
`MaterialTheme`/`workspaceColors` into one shared semantic design system:
reusable typography, semantic colors, spacing, shapes, controls and motion
tokens. Extend adoption across Journal, Pages, Habits, Time, navigation/menu and
Settings without replacing the approved Journal design with generic Material
styling. Preserve light/dark/system themes, English/Persian and RTL, Jalali/
Gregorian independence, large text, contrast and graph-scoped compact sizing.

**Status / implementation:** Material colors now derive from Journal semantics
in `WorkspaceAppearance.kt`, including tinted surfaces and contrast-sensitive
actions. Shared geometry and motion tokens supplement the existing typography.
Native comparisons across the non-Journal routes remain outstanding.

**Dependencies:** Approved [design spec](../../design/journal-prototype/DESIGN_SPEC.md)
and existing dark palette/contrast contract; `AND-AUDIT-01` findings for native
visual acceptance. Land before `AND-JOURNAL-01`, `AND-NAV-01`, `AND-PAGES-01`
so new controls use one system.

**Files/components:** `JournalDesign.kt`, `WorkspaceAppearance.kt`,
`MainActivity.kt`, `WorkspaceContent.kt`, `HabitsScreen.kt`,
`TimeTrackingScreen.kt`, `TimeReportScreen.kt`, `WorkspaceRelatedPages.kt`,
dialogs/settings; new shared token/component source as appropriate.

**Acceptance criteria:**

- One semantic source for color, typography, spacing, shape, controls and motion;
  MaterialTheme maps from it rather than maintaining a conflicting palette.
- Approved Journal visual identity, typography and density behavior are
  preserved; no generic Material restyling of the Journal surface.
- Light/dark/system contrast and RTL/FA/EN/large-text behavior remain valid
  (contrast test coverage preserved); existing screens compile and preserve
  interactions, graph/session guards and 48 dp targets.
- No new schema or external dependencies unless separately approved.

**Required validation:** Run JVM token/contrast tests and focused Compose/
instrumentation tests on a provisioned host; compare native captures against
the approved prototype at both densities/themes/languages. Manual visual
acceptance remains pending until device feedback is recorded.

### AND-JOURNAL-01 — Journal spacing, empty Related Pages and three-button header (P2)

**Description:** Journal UX refinements (request C): hide the Related Pages
section completely when there are no related pages, including its container,
heading and spacing; add top spacing between the Journal header and each day
title; correct spacing with sticky date headings; redesign the Journal header
controls with three simple modern solid buttons — Calendar, Filters, Today —
preserving the approved design language, Jalali/Gregorian calendar selection,
RTL, scroll performance and existing filter behavior. Preserve the existing
expandable Related Pages backlink behavior when non-empty (lazy loading,
grouping/deduplication, page/block opening), existing Today/Calendar/Filter
actions and header controls until `AND-NAV-01` moves Settings.

**Status / implementation:** A session-checked SQL EXISTS probe excludes
self-links; full grouped data still loads on expansion. Empty sections emit
no container; errors expose retry. Sticky headings own the inset. Solid
Calendar, Filters and Today actions preserve the existing callbacks.

**Dependencies:** `AND-DESIGN-01`; Related Pages data/API in
`WorkspaceRelatedPages.kt`/FFI (add a bounded read only if needed, with tests);
`AND-AUDIT-01` baseline for visual acceptance. Coordinate header ownership with
`AND-NAV-01` (Settings relocation belongs there).

**Files/components:** `WorkspaceContent.kt`, `WorkspaceRelatedPages.kt`,
`JournalDesign.kt`, `MainActivity.kt`, `WorkspaceCalendar.kt`,
`JournalDayPicker.kt`, strings/resources and related tests; possibly
graph-ffi/workspace read if emptiness cannot be determined safely from existing
data.

**Acceptance criteria:**

- When a page/day has no related pages, no Related Pages heading, container or
  surrounding spacing is rendered; when it has backlinks, existing grouped,
  deduplicated, lazy behavior and opening/highlighting still work; errors are
  not silently presented as empty.
- Each day title has the specified top spacing below the Journal header and
  sticky date headings maintain correct spacing/overlap behavior while
  scrolling; no extra gap when sticky.
- Header shows three modern solid Calendar, Filters and Today buttons with
  localized labels/icons, 48 dp touch targets, clear active/filter state,
  correct RTL mirroring and no scroll jank.
- Jalali/Gregorian selection, date identity, completed-filter state, compact/
  outline density, keyboard/IME and existing back/refresh behavior are
  preserved; no new persistence preference without approval.

**Required validation:** Focused unit/Compose tests for empty vs non-empty
Related Pages rendering and header controls; instrumentation on a provisioned
host; device visual/scroll/RTL/calendar checks after `AND-AUDIT-01` baseline.
Static checks do not establish native acceptance.

### AND-NAV-01 — Sliding drawer navigation, menu and gesture ownership (P2)

**Description:** Redesign navigation (request D) with a ChatGPT-Android-inspired
sliding drawer/menu. Navigation destinations are Menu, Journal, Pages, Habits
and Time; move Settings into the menu. The menu is navigation-only (no editing
mutations). In LTR, a swipe right from Journal opens the menu and a swipe left
from the menu returns; mirror directions in RTL. Define clear gesture ownership
with block swipes, drag-and-drop, scrolling, text selection, keyboard editing
and system back/edge gestures. Avoid accidental navigation while editing, and
preserve graph switching/session/draft guards, Back behavior, current page stack
and recovery.

**Status / implementation:** `WorkspaceMenu` shares routing and guards with
bottom navigation. The menu button replaces Settings, now in the drawer.
Opening swipes start inside a Journal day heading, outside a 32 dp edge
reserve and away from block gestures. The open drawer owns dismissal.
Saveable state is scoped to the session and individual navigation entries.

**Dependencies:** `AND-DESIGN-01`, `AND-JOURNAL-01` (header integration),
`AND-EDIT-01`/`AND-EDIT-02` (editing/swipe stability), `AND-AUDIT-01` for
native gesture/visual acceptance. Preserve all existing destinations and
capabilities; graph switcher placement must remain reachable.

**Files/components:** `MainActivity.kt`, `WorkspaceContent.kt`,
`JournalOutlineGestures.kt`, `JournalHistoryScroll.kt`, `HabitsScreen.kt`,
`TimeTrackingScreen.kt`, `WorkspaceRelatedPages.kt`, new drawer/menu composable
and strings/resources.

**Acceptance criteria:**

- Drawer opens/closes by the documented LTR/RTL swipes and accessible controls;
  destinations Menu, Journal, Pages, Habits, Time and Settings in menu are
  reachable and state/selection is clear.
- Menu contains navigation-only actions; Settings and appearance/compact
  controls remain functional inside the menu without duplicating settings.
- Swipe arbitration prioritizes active text selection/editing, block gestures,
  drag-and-drop and vertical scrolling; system back/gesture behavior is
  preserved; no accidental navigation during an active edit or pending save.
- Graph switch, draft guards, recovery, page stack, time route and keyboard/IME
  behavior are preserved; RTL mirrors swipe and layout directions consistently.

**Required validation:** Unit tests for gesture state/routing and navigation
guards; Compose instrumentation for destinations/settings/RTL; device checks
with large text, TalkBack, IME and edge gestures. Do not infer gesture
reliability from static code.

### AND-PAGES-01 — Pages visual and navigation redesign (P2)

**Description:** Improve the Pages experience (request E) with the shared
design system: clearer visual hierarchy, spacing and navigation; page items are
directly clickable to open their pages; preserve existing data and functionality
(search, journal and ordinary pages, page stack, links/backlinks, legacy editor
and draft recovery where present) and clear empty/loading/error/recovery states.
Preserve graph/session isolation, RTL, dark/light themes, large text, 48 dp
targets and scroll performance.

**Status / implementation:** `WorkspacePagesScreen` separates ranked block
previews from directly tappable page rows, preserves calendar matching and
exposes recovery, loading, retry and empty states. Back restores search state.

**Dependencies:** `AND-DESIGN-01`, `AND-NAV-01` (destination/shell routing),
`AND-AUDIT-01` baseline for visual acceptance. Editing expansion remains in
`AND-PAGES-02`.

**Files/components:** `WorkspaceContent.kt` (`WorkspacePagesScreen`),
`MainActivity.kt`, `NoteScreen.kt`, `WorkspaceCalendar.kt`,
`WorkspaceRelatedPages.kt`, `JournalDesign.kt`, strings/resources and tests.

**Acceptance criteria:**

- Pages list shows clear hierarchy/spacing and every page row opens the page
  directly via visible/accessible affordance; search/filter preserves behavior.
- Empty, loading, failed and recovery states are clear; no data model/schema
  changes; existing journal/ordinary pages and IDs remain intact.
- Shared visual system, RTL/theme/large-text and 48 dp targets are applied;
  navigation/back/page stack and session/draft guards remain correct.

**Required validation:** Compose/unit tests for row opening, search and
empty/error states; instrumentation on a provisioned host; device visual/RTL/
TalkBack comparison against prototype/reference after baseline audit.

### AND-CAPTURE-01 — Quick Capture placement and implementation (P2)

**Description:** Resolve the existing open Quick Capture question: where quick
capture lives when reading earlier days. Compare inline writing with a
persistent shortcut using the [hybrid capture prototype](../../design/journal-prototype/capture-hybrid.html),
then implement the approved placement as a small capture path that respects the
navigation-only menu, shared design system, graph/session guards, draft
recovery, Jalali/Gregorian dates, RTL and scroll performance. Do not duplicate
note state or bypass core save acknowledgement.

**Status / implementation:** Owner approved the hybrid design. Today retains
direct inline writing. `JournalQuickCapture` offers a small end-aligned action
when the first visible section is earlier than Today. The sheet keeps the feed
mounted and labels the actual target day using the selected calendar. The
target is fixed when opened; crossing midnight never silently moves text.
Only an acknowledged Add for the submitted UUID shows the receipt and View.
Close preserves a draft without appending a block. Different-day acknowledged
drafts remain recoverable; unresolved writes cannot be silently repurposed.
`JournalControllerTest` covers date, composition, lease and retry boundaries.

**Dependencies:** `AND-NAV-01`, `AND-DESIGN-01`, `AND-EDIT-01`; approved hybrid placement.

**Files/components:** `design/journal-prototype/capture-hybrid.html`,
`WorkspaceContent.kt`, `MainActivity.kt`, `JournalBlockEditor.kt`,
`JournalController.kt`, recovery/preferences as applicable, strings/resources.

**Acceptance criteria:** Approved placement is reachable while browsing earlier
days; capture uses existing journal creation/save/recovery semantics with
session/graph guards; no sample/localStorage state; all date/calendar/RTL/
accessibility/performance requirements preserved.

**Required validation:** Unit/controller and Compose tests for capture, date
targeting and guard behavior; instrumentation/device checks after decision and
on provisioned host. Record the placement decision in docs before or with the
implementation.

### AND-PAGES-02 — Capture-to-retrieval and ordinary-page editing (P2)

**Description:** Close the existing capture-to-retrieval loop proposal: compare
an editable linked ordinary page with a backlink-only index, preferring scoped
editing that uses the existing Rust per-page history rather than graph-wide
undo. Require session and page-ID checks, safe draft recovery, explicit
multi-page operation boundaries and no history replay after reopen. Verify
create/link a page, Back to the original position, find a phrase, revisit its
block and edit again.

**Status / implementation:** Ordinary outlines now reuse the complete inline
editor, including stable-ID first-line creation, per-page replay, revision
checks, task/structure operations and graph-private draft reconciliation.
The legacy foundation note stays on the explicit Save path.

**Dependencies:** `AND-HIST-01` (history scope/isolation), `AND-PAGES-01`,
`AND-EDIT-02`, `AND-DRAFT-01` (durable recovery prerequisite for production
editor), core/FFI page-history contract.

**Files/components:** `crates/graph-core/src/editor.rs`, `crates/graph-ffi/`,
`NoteScreen.kt`, `WorkspaceContent.kt`, `JournalBlockEditor.kt`,
`JournalController.kt`, recovery store, `MainActivity.kt`, tests/docs.

**Acceptance criteria:** Approved editing model works across page navigation
with correct session/page identity, safe draft recovery and explicit multi-page
operation boundaries; no history replay after reopen; existing ordinary-page
read-only behavior changes only within approved scope; graph isolation and all
existing journal behavior remain intact.

**Required validation:** Rust core/FFI tests for per-page history/revision
guards and reopen boundaries; controller/Compose/instrumentation tests on
provisioned host; device end-to-end create/link/back/find/edit scenario.
Record the architecture decision before implementing schema or history scope
changes.

### AND-SEARCH-01 — Saved-block retrieval (P2)

**Status / implementation:** `Graph.block_previews` uses the existing normalized
FTS index and a quoted phrase, returning up to 100 ranked IDs and 240-character
previews in the original script. `WorkspacePagesScreen` debounces queries;
opening a block uses the backlink navigation path, expanding ancestors and
temporarily highlighting the target. No new index or database migration.
See the [RTL menu → results → edit study](../../design/journal-prototype/page-retrieval.html)
for the proposed hierarchy. It is an illustrative static prototype, not a capture.

**Required validation:** After consolidation, cover mixed FA/EN and digits,
empty/no-hit queries, graph switching and stale results, collapse/expand,
Back to search position and editing a hit after undo/redo. Check recovery and
the legacy note separately. No device or test result is implied here.

### AND-JOURNEYS-01 — Whole-app interaction and visual polish

Use the [interactive journey study](../../design/journal-prototype/workspace-journeys.html)
to compare priorities, not as evidence of Android behavior. The design pass
is not complete merely because screens share a palette. Review these paths:

- Write inline → browse yesterday → capture for Today → keep reading or View.
  Ensure keyboard dismissal never submits and a failed write retains text.
- Find a saved phrase → open a nested block → edit → Back. Keep search results
  reachable with the IME open; offer clear, explicit Search and no-hit guidance.
- Open Menu → change language and calendar independently → check the live
  date sample → change density for only the active graph → resume writing.
- Log a habit → inspect and correct its history without confusing date and
  quantity. Start two timers → end only one → correct a manual interval and
  compare report periods. Make active states and actions legible before details.

**Source pass:** First-run graph context, active graph and reachable Appearance
in the drawer, a live calendar sample, search IME/clear actions, result counts,
Quick Capture with durable draft feedback, habit setup guidance, time history
and activity filtering are covered by the working tree. New regression sources
include `JournalDayBoundaryTest`, `JournalControllerTest`, `WorkspacePresentationTest`
and `TimeReportFilterTest`. No results have been collected for this pass.

Check first-run, empty and offline recovery states, accidental touches, font
scaling, one-handed reach, contrast and focus return during deferred native
acceptance. Keep the v15 baseline distinct from the current source.

## Deferred and out of scope

Without a new decision, defer: sync, import/export and automatic backups
(separate from existing manual backup validation), Routines, third-party plugin
execution/distribution, true Jalali recurrence, per-block time records and
cross-page moves (see prototype gates G5/G7), and new schema migrations not
required by an approved task. Time Tracking stays graph-local with no journal
integration, reminders or reporting in v1.
