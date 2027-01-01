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

- **Delivery:** `Planned` = not started; `In progress` = partial work or
  investigation; `Implemented` = present in source. `Automatically verified`
  applies only to named passing checks, `Manually verified` only to recorded
  device outcomes. `Completed` requires all applicable acceptance gates.
  Blocked/pending checks are open, not implicit passes.
- **Order:** correctness and data safety first, then graph/session and shared
  architecture dependencies, then UX changes. Validation prerequisites are
  listed with each item rather than silently counted as complete.
- **Evidence boundary:** This development guest lacks Java/JDK 17, Android
  SDK/NDK, Gradle execution and a device/emulator. The reviewed internal
  GitHub Actions workflow is the current Android compile/unit/sign path (latest
  [v25 CI evidence](../testing.md#v25-preparation--batch-14-full-ci-build-artifact-verification-and-signed-profile-apk);
  earlier [v18 CI evidence](../testing.md#android-v18)); its JVM and packaging results
  do not establish instrumentation execution, device input, visual acceptance
  or trace performance. Static review and source/resource cross-checks are not
  compilation, instrumentation, native input or visual acceptance. Existing
  v15 host checks covered Rust/FFI and host Kotlin binding generation, not
  Android.
- **Compatibility constraints:** preserve application ID
  `org.graphdesk.android`, existing test signing/upgrade compatibility and an
  increasing `versionCode` (v19 candidate: 19). Do not create a separate app, change
  unrelated desktop behavior, or push/publish without explicit approval. Keep
  graph data local and isolated, preserve canonical IDs and schema migrations,
  and do not substitute client shadow state for core operations.

## Implemented baseline carried into this roadmap

**v17 acceptance gate (2026-12-19):** M11 in progress. Preserve v15 CI
`50314728849` (`99779c4`, historical visual baseline) and use successful
[v16 CI](https://github.com/azhidev/graphdesk/actions/runs/50367872598)
(`5290531`) for upgrade and performance comparisons. For v17 see
[automated evidence](../testing.md#android-v17) and the
[device batch](../manual-acceptance.md#android-v17). No device sign-off.
Table numbers are stable references, not execution priority: after build and
data safety, measure AND-PERF-02 and AND-JOURNAL-02 first, sharing the warm
baseline with AND-PERF-01. Pause further development for owner evidence.

**Automatically verified at `a7dec61`:** 137 Core + 40 FFI tests; Android
debug unit suite, app and instrumentation compilation, signing, package and
alignment checks [passed](https://github.com/azhidev/graphdesk/actions/runs/50456402936).
This applies across the implemented rows below. Pending validation means
instrumentation execution, upgrade, device behavior or measurements, not a
missing APK. No v17 task is manually verified or completed on CI evidence alone.

**v18 validation gate (2026-12-19):** [CI run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155) at
`f636c0e` passed the JVM unit suite, debug/profile/instrumentation compilation
and signing/alignment validation of both code-18 debug and profile APKs
([evidence](../testing.md#android-v18)); the artifacts are retained for 7 days.
CI did not execute instrumentation or run a physical-device check. The
[minimum manual batch `AND-020`–`AND-022`](../manual-acceptance.md#android-v18)
contains the later owner results. Geometry and continuous editing failed; cold
startup feedback is partial. Upgrade, variant-switch and matched performance
gates remain open. No task is completed on CI evidence alone.

**v19 validation gate:** Both signed code-19 variants and the full JVM suite
passed CI at `676f218`; the geometry instrumentation compiled but did not run.
See [build evidence](../testing.md#android-v19) and the [requested retest
`AND-023`–`AND-025`](../manual-acceptance.md#android-v19). All three writing
and cold-start P0 tasks stay open until device acceptance.

**v19 owner feedback (qualitative, reported for signed v19 `676f218`, code 19;
recorded 2026-12-20):** direct block-to-block switching passed; removing an
empty metadata-free block with Backspace failed keyboard continuity because the
keyboard dismissed/reopened across the focus transfer. Variant/hash, device,
locale, keyboard, other keyboard steps and full data-safety/geometry coverage
were not reported; `AND-023` and `AND-025` remain awaiting feedback.
`AND-EDIT-02` stays open and must correct the separate source-field removal path
without regressing the passing direct-switch path. No new APK was requested.
At the time of that v19 report, the post-v19 Journal requirements (header
controls, display filter, graph-scoped settings/scroll modes/section
visibility, shared alignment, selection-only highlight, placeholder cleanup,
natural history without Previous Days and seasonal artwork) were not yet
implemented or accepted; later implementation status is recorded per item
below and in the v20 evidence.

**Signed v20 and signed v21 (recorded 2026-12-20/21):** Signed v20
`480f9b1` (code 20) passed internal CI JVM/compilation/signing for Debug and
Profile ([evidence](../testing.md#android-v20)); device acceptance
`AND-026`–`AND-028` is requested and pending in the
[manual registry](../manual-acceptance.md#android-v20--post-v19-journal).
Signed v20 still had the one-way Continuous scroll toggle and the old
capture-only shortcut. Signed v21
`5a16319993b27b230e4ee6c71bc5b420c2df3c40` (code 21) contains the post-v20
scroll-mode (`AND-JOURNAL-05`) and **Today+** (`AND-CAPTURE-01`) changes: both
scroll modes share the minimum viewport-height day layout with longer days
growing naturally; Today+ tap returns to today's Journal without creating a
page, while long press opens a focused Quick Capture for a Todo in today's
Journal without moving the reading position. Todo capture intent is persisted
with graph-scoped drafts (recovery schema v3; older drafts migrate as notes)
and append+Todo is one atomic, retry-safe transaction that resumes a partial
initial block by stable ID and rejects later task-state conflicts. Internal CI
run [`50742781577`](https://github.com/azhidev/graphdesk/actions/runs/50742781577)
passed the JVM unit suite, debug/profile/instrumentation compilation and
signing/alignment validation for code-21 Debug and Profile APKs; instrumentation
was compiled, not executed. The profile APK is
`graphdesk-5a16319-profile.apk` (SHA-256
`4d7b8d43e02740f34576dcf1b985ffb5e32a2c33140da8da0baaa234ecfae0d7`,
package `org.graphdesk.android`, versionCode 21, signer certificate SHA-256
`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea`).
Owner-reported Profile v21 results are recorded in the
[v21 manual checks](../manual-acceptance.md#android-v21--continuous-scroll-today-and-empty-journal):
scroll-mode persistence after close/relaunch passed, but live switching in
either direction and sustained Day-by-day scrolling failed (`AND-029`), and a
newly created empty Journal opened blank with no visible way to add a block
(`AND-JOURNAL-08`, `AND-031`). Untested subchecks, including graph isolation,
remain pending; `AND-030` remains Not run. Old signed-v20 device results must
not be treated as validating v21.

**Signed v22 (recorded 2026-12-22):** Signed v22
`9f867b5a1799ba5848f7a05654affd88b51a4604` (code 22) contains the
empty-Journal deferred first-block fix (`AND-JOURNAL-08`/`AND-031`) and the
Day-by-day/Continuous scroll-mode fix (`AND-JOURNAL-05`/`AND-029`). Internal CI
run [`51024891700`](https://github.com/azhidev/graphdesk/actions/runs/51024891700)
passed the JVM unit suite, debug/profile/instrumentation compilation and
signing/alignment validation; instrumentation was compiled, not executed.
Earlier v22 runs failed unit-test compilation at `5233dbf`
(`JournalBlockEditorTest` nested fake repository fixture reference, fixed in
`180a3e6`) and instrumentation compilation at `180a3e6` (missing `position()`
helper in the new `JournalDayBoundaryTest` reopen case, restored in `9f867b5`);
see [v22 build evidence](../testing.md#android-v22). The signed profile APK is
`graphdesk-9f867b5-profile.apk` (SHA-256
`1a251485d592ec98037743455533d29742762dd9202adb1301f5893f67aa22ad`, package
`org.graphdesk.android`, versionCode 22, signer certificate SHA-256
`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea`, 16 KiB
alignment validated). Phone retest of `AND-029` and `AND-031` on signed v22 is
requested and **Awaiting feedback** in the
[v22 manual registry](../manual-acceptance.md#android-v22--journal-day-snapping-and-empty-day-start);
old signed-v20/v21 results must not be treated as validating v22, and
`AND-030` remains Not run.

**Post-v22 owner-reported Journal Enter bugs (recorded 2026-12-22):** After
signed v22, the owner reported three Journal Enter failures: (1) pressing Enter
in the first block of a newly opened empty Journal did not create/focus the next
block; (2) rapid Enter/block creation crashed, duplicated blocks or lost text;
and (3) pressing Enter with a collapsed cursor at offset 0 of a non-empty block
did not insert a new empty block before the original. Device model, Android
version, APK variant/hash, locale, keyboard and exact test date were not
supplied and remain unknown. These are tracked as `AND-JOURNAL-09` with manual
checks `AND-032`–`AND-034` in the
[manual registry](../manual-acceptance.md#v23-preparation--journal-enter-fixes),
not run pending a verified build. The same local v23 preparation commit also
contains post-v22 Journal scroll/header stabilization (below); signed v22
behavior and its **Awaiting feedback** requests, including `AND-029`/`AND-031`,
and v21 failure history are preserved unchanged.

**Post-v22 Journal scroll and header stabilization (prepared in local v23
commit, recorded 2026-12-22):** The post-v22 changes address the scroll/header
contract: each short day moves exactly one adjacent day per deliberate gesture
in Day-by-day without fast swipes flinging through days; tall days scroll
naturally and advance only at appropriate boundaries; Continuous keeps free
native fling with no snaps, delayed corrective jumps or mode-switch drift; live
mode switches preserve the visible day/reading position. Calendar, Filter and
Journal Settings start hidden for every anchor including past dates and stay
hidden while browsing history. The first gesture returning to Today/top at
position 0 only returns and must not reveal; only a separate downward pull
starting while already at position 0 reveals all three. Continued drag or
fling momentum ending at top stays hidden, scrolling away hides them, and both
modes behave identically with reveal/hide transitions at gesture boundaries
only. `JournalHistoryScroll.kt` removes the v18 fixed `0.62` velocity damping
(`JOURNAL_FLING_VELOCITY_FRACTION`/`journalFlingVelocity`/`journalFlingConsumed`),
consumes full release velocity in Day-by-day (`journalPreFlingConsumed`),
leaves Continuous native momentum, snapshots each gesture in `onPreFling` and
decides `onHeaderReveal` in `onPostFling` via
`journalHeaderShouldReveal`/`journalAtHome`/`journalAtDayStart` using
visible-item state. `WorkspaceContent.kt` initializes `toolsRevealed` false for
all anchors, wires `onHeaderReveal`, keeps the anchor tools item at least
`1.dp` and prevents Today+ or return gestures from force-revealing. Updated
JVM tests (`JournalDaySnapTest`, `JournalHistoryTest`) and Compose tests
(`JournalHistoryScrollTest`, `JournalDayBoundaryTest`) cover fast repeated and
reversed swipes, tall days, mode switching/position retention, history append
behavior, two-gesture header reveal in both modes, hide-on-away and
continued-drag/fling momentum ending at top.

**v23 preparation (recorded 2026-12-22; source now on `feature/android-native`
at `db19943` plus test-only `5af02de`/`badd7d7`):** The combined Enter and
scroll/header changes commit with `versionCode` bumped from 22 to 23, keeping
application ID `org.graphdesk.android`, signing configuration, schema and data
model unchanged. The earlier preparation-time statement that the commit was
not pushed and unbuilt is preserved as history; no signed v23 CI artifact or CI
run is recorded here. Rust host validation ran `cargo test --locked --offline -p
graph-core -p graph-ffi --lib --tests -j 2` with Rust 1.99.1: `graph-core` 146
passed, 0 failed; `graph-ffi` 47 passed, 0 failed. `git diff --check` passed.
Android Kotlin/Compose compilation and JVM/instrumentation tests were not
executed locally (no JDK/Gradle/Android SDK/NDK in this guest); after owner
approval the existing `.github/workflows/android-test-build.yml` **Android
internal test build** job `build` must compile/run the JVM suite, compile
instrumentation, sign Debug/Profile and validate package, versionCode, signer
and alignment. See [automated evidence](../testing.md#v23-preparation--post-v22-android-changes).
`AND-029`/`AND-031` remain **Awaiting feedback** only for signed v22,
`AND-032`–`AND-034` remain **Not run**, and `AND-036` remains **Not run** in the
[manual registry](../manual-acceptance.md#v23-preparation--scroll-and-header-stabilization).

**Owner-reported v23 result (recorded 2026-12-23):** On a v23 build (source
commit, APK variant/hash, device, Android version, keyboard, locale and test
date not supplied; unknown), the owner reported **`AND-035` passed** (two-gesture
header reveal in both modes: controls hidden initially/while browsing, return
gesture ending at top stays hidden, separate downward pull starting at position
0 reveals all three). This is owner-reported and scoped only to `AND-035` on
v23; it does not validate v24, `AND-036`, `AND-032`–`AND-034` or any other
check, which remain separate. The earlier Not-run status and all v22/v21
evidence are preserved.

**v24 preparation and CI fixes (pushed on `feature/android-native` on top of
`badd7d7`, recorded 2026-12-23):** Five post-v23 Journal issues are addressed
and `versionCode` is bumped once from 23 to 24. Commits `02a2517`, `b3627d1`,
CI fix `e1d9a7c` (`JournalHistoryScroll.kt` `headerShown()` call) and type-only
test fix `e123c16` (`Long` swipe durations) were pushed. Full CI
[run `51383413273`](https://github.com/azhidev/graphdesk/actions/runs/51383413273)
at `e123c16` **succeeded**: JVM tests passed, instrumentation compiled, and
signed Debug/Profile v24 APKs were validated (`graphdesk-e123c16-profile.apk`
SHA-256 `cf79cee35de15e89bcef639e8bae185b87d65a0000e2e3e15c0d5ebfd85579d1`,
`org.graphdesk.android`, `versionCode` 24, pinned certificate); see
[evidence](../testing.md#v24-preparation--post-v23-journal-reliability-enter-ime-today-and-tools).
Manual v24 checks remain **Not run**:
1. **Sustained-scroll crash:** no device crash trace/log/reproduction/build was
   supplied and source review found no confirmed crash site, so the crash is
   explicitly recorded as **not reproduced**, not as a proven fix. Added
   systematic Compose regressions across days 0..6, a tall 24-note day and
   preloaded history with alternating fast/slow swipes up and down in both
   modes, checking unique/increasing day order and return to Today.
2. **Blank empty-Journal Enter:** explicit Enter in the memory-only empty first
   block now materializes/retains that empty block with `startJournalLine`,
   inserts exactly one focused empty sibling via `INSERT_AFTER`, and clears
   pending state; merely opening persists nothing and whitespace-only input
   remains blocked. Duplicate Enter is guarded by `structureTarget`/`enteringId`;
   start/insert failures retain retryable state/problems without duplicates.
   Rust (`blank_journal_entry_materializes_empty_block_then_inserts_one_focused_sibling`),
   JVM and Compose LTR/RTL regressions were added; existing IDs, hierarchy,
   date scope, undo/redo, recovery, split/insert-before are preserved. This
   revises the v23 blank-Enter expectation for v24 (`AND-032`/`AND-038`).
3. **IME continuity:** unified `JournalInputHandoff` transfer pinning for
   removal/Enter/split/insert-before, keeping outgoing fields mounted until
   native focus transfers and limiting `readOnly` to conflict/discarding while
   controller locks reject stale writes; Backspace handoff, Persian RTL and
   rapid-input protection retained. Added Compose harness regressions for
   split/insert-before/blank-Enter IME visibility.
4. **Animated Today+:** short tap cancels prior job, hides tools, animates the
   list to position 0 (switching non-Today anchor after reaching top), and a new
   user gesture cancels without changing anchor; long-press Todo capture and
   reading position remain unchanged.
5. **First-swipe tools hide-only:** with tools visible at Today position 0, the
   first separate swipe toward history latches hide-only, consumes full
   pre-scroll and pre-fling velocity, keeps position 0 and hides all three tools
   at the pre-fling gesture boundary (avoiding mid-gesture geometry jumps); the
   next separate swipe navigates in both modes. This preserves and extends the
   v23 `AND-035` behavior.

Rust host tests rerun on 2026-12-23 with Rust 1.99.1:
`PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`
→ `graph-core` **146 passed, 0 failed**, `graph-ffi` **48 passed, 0 failed**;
`git diff --check` passed. This guest has no JDK/Gradle/Android SDK/NDK/device;
Full CI run `51383413273` supplied the Android JVM/compile/packaging and signing
validation above (instrumentation compiled, not executed). `AND-029`/`AND-031`
remain **Awaiting feedback** only for signed v22; v23 `AND-032`–`AND-034`/
`AND-036` and v24 `AND-037`–`AND-041` remain **Not run** in the
[v24 manual registry](../manual-acceptance.md#v24-preparation--journal-scroll-blank-enter-ime-today-and-first-swipe-tools).

**Batch 1 UI/interaction polish (committed as `c088a21` on `feature/android-native`
on top of `e123c16`, recorded 2026-12-23–24; `versionCode` remains 24; commit
local/not pushed; no new CI run or APK for `c088a21`):** Four approved Batch 1
polish items are implemented and committed without changing data or signing
configuration (the earlier 2026-12-23 working-tree record is preserved in
`docs/testing.md` and `docs/manual-acceptance.md`):

- `AND-SELECT-02`: removed the colored destination-row fill while dragging
  (`drawRoundRect(palette.dropRow...)` in `WorkspaceContent.kt` and the unused
  `dropRow` palette tokens); the dragged selection highlight and
  `JournalDragOverlay` insertion/drop-line indicator remain, and reorder logic is
  unchanged.
- `AND-GESTURE-02`: added subtle `TextHandleMove` haptic feedback once when an
  indent/outdent or TODO/Done swipe becomes actionable; it does not repeat per
  frame, trigger on ordinary scrolling/cancellation, or fire for a swipe that
  cannot change the selection/task; it re-arms after retraction or a
  non-actionable transition, preserving RTL and existing thresholds.
- `AND-PAGES-03`: Related Pages now order ordinary pages before journals,
  ordinary pages newest stored `updated_at` then `created_at` first (existing
  second-resolution columns, no schema change), journals by canonical date
  newest first, with case-insensitive title and ID deterministic fallback;
  missing date/timestamp metadata falls back without invention. Grouping,
  deduplication, lazy reads and navigation remain.
- `AND-JOURNAL-10`: polished keyboard toolbar icons and action-option controls:
  distinct Today/Yesterday/Tomorrow artwork (new `journal_yesterday.xml`),
  `journal_keyboard` customization control, compact custom 48 dp toggleable
  checkbox retaining Checkbox semantics, real row action/drag icons and
  single-line ellipsized labels; configured ordering/visibility, themes and RTL
  behavior remain.

The `AND-EDIT-04`, `AND-EDIT-05` and `AND-JOURNAL-08` usable-bullet follow-ups
listed below were subsequently implemented locally in Batch 2A (pending
validation); the other screenshot-review and follow-up items were not
implemented in Batch 1: `AND-JOURNAL-11` (tall-day scroll reaches the bottom of
the same day before transitioning, including with the keyboard open),
`AND-JOURNAL-02` remaining follow-up (reduce normal Continuous scroll speed
~20% while retaining separate Day-by-day behavior), `AND-GESTURE-03`
(indent/outdent and task swipes in writing mode), `AND-SELECT-03` (customizable
Select blocks toolbar action and multi-selection Copy), `AND-DESIGN-02`
(compact-control/Settings polish review and ambiguity clarification), and
`AND-PAGES-04`–`AND-PAGES-07` (nested child blocks under related source blocks,
inline page-link/title appearance and insertion/selection shortcuts,
slash-separated nested pages, safe page rename updating every reference).
`AND-JOURNAL-11`, the `AND-JOURNAL-02` Continuous follow-up,
`AND-GESTURE-03` and `AND-SELECT-03` were subsequently implemented locally in
Batch 2B (pending validation), and `AND-DESIGN-02` together with
`AND-PAGES-04`–`AND-PAGES-07` were subsequently implemented locally in Batch 3
(pending validation). `AND-NAV-05` is reconciled into deferred
`SYNC-01` (ID not reused). The deferred sustained-scroll crash investigation
stays under existing `AND-JOURNAL-02`/`AND-037` (crash not reproduced; no trace
supplied; not investigated or fixed here).

Rust host tests rerun on 2026-12-23 with Rust 1.99.1 and recorded against
`c088a21`:
`PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`
→ `graph-core` **147 passed, 0 failed** (147/147), `graph-ffi` **51 passed, 0
failed** (51/51); `git diff --check` passed. Android Kotlin/Compose compilation,
JVM unit tests, instrumentation and device validation were **not run** on this
guest (no JDK/Gradle/Android SDK/NDK/emulator/device); added JVM tests in
`JournalTasksTest` and `JournalToolbarSettingsTest` were not compiled or
executed. Manual checks `AND-042`–`AND-045` remain **Not run**. The prior v24
Full CI run `51383413273` covers `e123c16` only, not `c088a21`. These changes
have no verified Android build or manual acceptance; see
[testing evidence](../testing.md#batch-1-android-uiinteraction-polish--committed-c088a21)
and the [manual registry](../manual-acceptance.md#post-v24-preparation--batch-1-journal-uiinteraction-polish).

**Batch 2A editor and empty-day polish (local commit on top of `a66947a` on
`feature/android-native`, recorded 2026-12-24; `versionCode` remains 24; commit
local/not pushed; no new CI run or APK for Batch 2A):** Three approved follow-up
items are implemented and committed together with this documentation record,
without changing persistence contracts or signing configuration (earlier
Batch 1 records above are preserved):

- `AND-EDIT-04` (empty TODO Backspace): shared core `EditAction::RemoveEmpty` now
  accepts a genuinely empty, metadata-free leaf with no children whose task
  status is `todo` (non-empty content, `done`/other statuses, properties
  including priority, references and inline metadata remain rejected). When
  that empty TODO is the sole block on the page, core clears its task status in
  place and keeps the same block ID/focus so undo restores the original TODO
  status and identity; when siblings exist, the empty TODO is deleted through
  the existing removal path with adjacent focus/undo semantics. Android removal
  eligibility accepts an empty metadata-free leaf with `taskStatus == null` when
  multiple blocks exist, or `taskStatus == "todo"` even when sole; the sole-TODO
  in-place conversion skips the row transfer pin/suppress-focus state used for
  sibling deletion while preserving the Enter handoff. Controller tests cover
  sole-TODO in-place conversion with field ownership/history; instrumentation
  covers RTL multi-block empty TODO Backspace/undo/redo, LTR sole-TODO
  conversion/undo/redo/typing, and soft-IME focus/keyboard continuity; core/FFI
  tests extend TODO removal/undo/redo coverage.
- `AND-EDIT-05` (toolbar/undo-redo flicker): removed the
  `key(editor.session, activeBlock.id)` remount around `JournalKeyboardTools`
  so the keyboard toolbar retains composition, scroll state and stable bounds
  across Enter/Backspace block changes; the active block falls back through
  `byId`, the section outline and controller structure state. Top Undo/Redo
  buttons stay mounted and derive `enabled` from committed
  `journalHistory?.canUndo`/`canRedo` while the controller still enforces its
  busy guard. Added `journal-keyboard-tools` test tag; controller test covers
  committed history flags while a structure action is busy, and instrumentation
  checks toolbar node identity/bounds across Enter/Backspace.
- `AND-JOURNAL-08` usable-bullet follow-up: for an empty Journal day,
  `JournalReadyLine(firstBlock = true)` renders a normal-looking synthetic empty
  bullet row using the existing outline row frame, root bullet dot (tagged
  `journal-empty-day-bullet:<date>`) and weighted reading text, while retaining
  the existing `journal-write-area:<date>` semantics, localized
  `journal_capture` label and tap target; tapping opens the keyboard and starts
  the existing memory-only deferred first block (`startFirstBlock`). Merely
  viewing or tapping without meaningful input still persists no page/blank
  block; first nonblank input persists once, leaving without writing leaves no
  empty data, and explicit blank Enter retains the v24 materialize-plus-one-
  focused-sibling behavior (`AND-038`). Legacy non-first-block ready rows are
  unchanged; existing LTR/RTL/filter-hidden empty-day tests were updated and
  firstBlock helpers added.

**Local validation actually run for Batch 2A on 2026-12-24 (Rust 1.99.1 at
`~/.cargo/bin`):**
`PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`
→ `graph-core` **148 passed, 0 failed** (148/148; up from 147; adds/extends
TODO removal guard and reversible whole-page/sole-TODO cases) and `graph-ffi`
**51 passed, 0 failed** (51/51; extends Journal empty-leaf removal with
multi-block TODO restore and sole-TODO in-place conversion/undo/redo);
`git diff --check` passed (no output). `cargo fmt --check` could not run on this
guest because `cargo-fmt`/`rustfmt` is not installed for the 1.99.1 toolchain.
Android Kotlin/Compose compilation, JVM unit tests, instrumentation
compilation/execution and manual device checks were **not run** on this guest
(no JDK/Gradle, Android SDK/NDK, emulator or device); added/updated JVM and
instrumentation tests
(`JournalBlockEditorTest.kt`, `JournalDayBoundaryTest.kt`,
`JournalRemovalFocusTest.kt`) were not compiled or executed here. Prior v24 Full
CI run `51383413273` validates `e123c16` only, not `c088a21` or Batch 2A.
Manual checks `AND-046`–`AND-048` remain **Not run**; see
[testing evidence](../testing.md#batch-2a-android-editor-and-empty-day-polish--local-commit-on-top-of-a66947a)
and the [manual registry](../manual-acceptance.md#post-v24-preparation--batch-2a-todo-removal-toolbar-stability-and-empty-day-bullet).

**Batch 2B tall-day scroll, Continuous speed, editing swipes and Select blocks
(local commit on top of `21e840d` on `feature/android-native`, recorded
2026-12-25; `versionCode` remains 24; commit local/not pushed; no new CI run or
APK for Batch 2B):** Four owner-approved follow-up items are implemented and
committed together with this documentation record, without changing
persistence contracts or signing configuration (earlier Batch 1/2A records
above are preserved):

- `AND-JOURNAL-11`: Day-by-day tall-day scrolling reaches the same day's
  footer/bottom before transitioning, including with the keyboard open. The
  outline measures tall days and day footers against the live viewport height
  (removing the frozen `readingHeight` path), tracks footer alignment at
  gesture start/end, clamps forward user pre-scroll beyond a tall day's footer
  so a continued drag/fling cannot leave the day, and allows only a new
  separate gesture starting at that day end to advance; overshoot from mid-day
  settles at the same day's end with an at-end animate. Lazy history appends
  carry `preConsumedY` into gesture deltas so loading still triggers, and snap
  handling waits for appended history/scroll idle with token invalidation.
- `AND-JOURNAL-02` Continuous follow-up: `journalPreFlingConsumed` now consumes
  20% of release velocity in Continuous mode while Day-by-day still consumes
  the full release velocity; direct finger tracking and layout are untouched.
- `AND-GESTURE-03`: active/editing rows (`journalBlockIsEditable`, focused or
  field-handoff owner) route indent/outdent and TODO/Done swipes only from the
  bullet/gutter region `[rowEdge, handleEnd)`; the text/body region stays with
  the native field for caret, selection handles and composition. Existing
  swipe directions, thresholds, armed preview, actionable haptic,
  cancellation and RTL mapping are preserved; structure actions preserve
  in-progress composition/selection/focus/field ownership/drafts and wait for
  in-flight composition saves.
- `AND-SELECT-03`: added customizable keyboard-toolbar **Select blocks** action
  (default after Tomorrow) that toggles the active block into multi-selection
  without clearing focus/editing and disables the other editing shortcuts
  while selecting; the selection bar adds **Copy** before Clear. Copy writes
  Android plain-text `ClipData` for explicitly selected unique blocks in
  visual outline order, using live draft text where present, two spaces per
  depth on every line including internal newlines, newline-joined without a
  trailing newline, never auto-including unselected descendants and never
  mutating the graph.

Added/updated tests are listed in [testing evidence](../testing.md#batch-2b-android-tall-day-scroll-continuous-speed-editing-swipes-and-select-blocks--local-commit-on-top-of-21e840d).
Local validation actually run on 2026-12-25 was `git diff --check` (passed, no
output); Batch 2B has no Rust changes, so the prior Batch 2A run
(`graph-core` 148/148, `graph-ffi` 51/51 on 2026-12-24) is preserved rather
than rerun. Android Kotlin/Compose compilation, JVM unit tests,
instrumentation and device checks were **not run** on this guest (no
JDK/Gradle, Android SDK/NDK, emulator or device); prior v24 CI
`51383413273` covers `e123c16` only. Manual checks `AND-049`–`AND-052` remain
**Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-2b-tall-day-scroll-continuous-speed-editing-swipes-and-select-blocks-copy).
`AND-DESIGN-02` and `AND-PAGES-04`–`AND-PAGES-07` were subsequently
implemented locally in Batch 3 on top of `cff8383` (pending validation; see
the Batch 3 record below); `SYNC-01` remains deferred (no merge/migration
now), and the delayed Journal scrolling crash investigation remains
unresolved/not reproduced under `AND-JOURNAL-02`/`AND-037`.

**Batch 3 Pages, references and Compact UI (local commit on top of `cff8383`
on `feature/android-native`, recorded 2026-12-25; `versionCode` remains 24;
commit local/not pushed; no new CI run or APK for Batch 3):** Five
owner-approved Batch 3 items are implemented and committed together with this
documentation record, without changing schema, persistence contracts or signing
configuration (earlier Batch 1/2A/2B records above are preserved):

- `AND-PAGES-04`: Related Pages source blocks expand read-only nested
  descendants (blocks whose ancestry passes through the linked source block,
  including children without their own page reference). Source blocks are
  collapsed by default; expanding lazily fetches descendants through the new
  `Journal.backlinks`-guarded `workspace_related_block_descendants` FFI read
  (scoped to graph/session/revision with retry), adds `parent_id`/
  `has_children` metadata to related blocks and preserves nesting/order.
  Overlapping linked roots are not duplicated across expanded groups, and
  existing newest-first ordering, grouping, self-link omission, empty/error/
  retry and page/block navigation remain.
- `AND-PAGES-05`: reading mode renders resolved `[[page title]]` inline links
  bracket-free using the shared parser/canonical key with accent styling,
  page identity and navigation; edit mode keeps raw `[[...]]` syntax, native
  cursor/selection/clipboard and IME. The customizable Page keyboard-toolbar
  action opens the searchable page picker outside a valid link and inserts at
  the cursor, or inside a valid link offers Change page and Remove link.
  Change replaces only that verified occurrence (`JournalBlockEditor.replaceRange`
  as a normal edit preserving autosave/undo/redo/draft paths); Remove strips
  the brackets leaving the normalized plain label. Invalid/duplicate titles
  are rejected with localized feedback; focus, drafts and history are
  preserved.
- `AND-PAGES-06`: slash-separated hierarchical pages (`parent/child`, deeper
  nesting) reuse the existing flat `pages` rows/references with canonical
  per-segment trimming/NFC and normalized path keys (no schema migration).
  Creating a page creates missing ancestors safely while preserving display
  casing and rejects stored-title-key or normalized-path collisions without
  overwriting. Pages shows a collapsible tree (expanded by default) with
  synthetic non-openable ancestor rows and 48 dp RTL-aware disclosure/relative
  indentation; nonempty search keeps flat full-path grouping, and child links
  are reachable from each parent. Parent page outlines show child/descendant
  links and Related Pages together, each page remains independently editable,
  and same-name children under different parents remain distinct via path
  keys. (The pre-v25 follow-up record below supersedes the synthetic
  non-openable ancestor behavior: explicit tap materializes a real editable
  parent; the original Batch 3 note is retained as history.)
- `AND-PAGES-07`: renaming a page atomically renames its target and normalized
  path-prefix descendants in one transaction while preserving UUIDs, content,
  hierarchy, journal identity/display dates and unrewritten-page history;
  preflight rejects invalid names, duplicate normalized/path collisions and
  reserved journal-day identities (never auto-merge/overwrite). Parsed
  `[[...]]` tokens naming the old path(s) are rewritten across active-graph
  blocks including journals and ordinary pages, structured references are
  synced/reassigned and FTS/search/backlinks stay consistent; plain text,
  unresolved tokens and unrelated links are untouched. Failure rolls back
  completely. Rewritten pages lose stale history because replaying an old link
  literal is unsafe; existing stored drafts are preserved and stale saves
  conflict rather than overwriting. The Android page outline adds a localized
  Rename page dialog.
- `AND-DESIGN-02`: the existing Compact UI control moved from the Appearance
  dialog into the existing Journal Settings dropdown menu, reusing
  `JournalCompactPreferences` unchanged; the old duplicate control was removed
  with no new panel or redesign. Value persistence, accessibility and
  RTL/theme behavior are unchanged.

Added/updated tests are listed in [testing evidence](../testing.md#batch-3-android-pages-references-and-compact-ui--local-commit-on-top-of-cff8383).
Local validation actually run on 2026-12-25 was `git diff --check` (passed, no
output) and the Batch 3 Rust host suite (`graph-core` **153/153**,
`graph-ffi` **54/54**, 0 failed). Android Kotlin/Compose compilation, JVM unit
tests, instrumentation and device checks were **not run** on this guest (no
JDK/Gradle, Android SDK/NDK, emulator or device); prior v24 CI
`51383413273` covers `e123c16` only. Manual checks `AND-053`–`AND-057` remain
**Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-3-pages-references-and-compact-ui).
`SYNC-01` remains deferred (no merge/migration now), and the delayed Journal
scrolling crash investigation remains unresolved/not reproduced under
`AND-JOURNAL-02`/`AND-037`.

**Pre-v25 safety review follow-up on Batch 3 (`AND-PAGES-06`/`AND-PAGES-07`,
local commit on top of `d431578`, recorded 2026-12-25; `versionCode` remains
24; commit local/not pushed; no new CI run or APK):** This targeted follow-up
fixes two confirmed Batch 3 defects and supersedes the initial statements that
synthetic ancestors were non-openable and rewritten-page history was cleared:

- `AND-PAGES-06`: legacy slash hierarchies without parent rows now materialize a
  real, independently editable parent when the user explicitly opens a
  synthetic ancestor row. `Graph::ensure_page_path`/`ensure_page_path_report`
  use a read-only fast path for complete paths and one `IMMEDIATE` transaction
  for missing prefixes, matching stored `title_key` or normalized path without
  overwriting rows, changing IDs/content or duplicating records, preserving
  input display casing, resolving references/history links only for created
  rows and leaving ordinary browsing read-only. `Editor::ensure_page_path`, FFI
  `ensure_workspace_page_path`, `AndroidGraph.ensureWorkspacePagePath`,
  `NoteViewModel.ensureWorkspacePagePath` (`pagesChanged`) and
  `WorkspacePagesScreen` wire explicit synthetic-row taps to ensure/open the
  returned page and surface failures. No schema change.
- `AND-PAGES-07`: rewritten-page history is rebased instead of cleared. Shared
  `references::rewrite_inline_titles` rewrites old title tokens to renamed
  canonical titles in live blocks and every retained history record across
  pages; inline history bindings update keys/labels/targets (deduplicated/
  sorted), latest undo `after`/earliest redo `before` records for rewritten
  blocks align with persisted content/`updated_at`, renamed pages re-resolve
  history targets, and `History::remove_page` was removed. Live rename
  reference synchronization passes explicit mapped saved bindings so
  rename-to-descendant path collisions preserve each target (for example
  `graphdesk` -> `graphdesk/android`). Prior unrelated edits, redo across the
  rename, multiple affected pages, active drafts/stale conflicts, collisions,
  injected atomic rollback and graph isolation are covered; no global undo was
  added.

Automated audit and FFI tests were added/updated (see
[testing evidence](../testing.md#pre-v25-safety-review-on-batch-3-and-pages-06and-pages-07--local-commit-on-top-of-d431578)).
Local validation actually run on 2026-12-25 passed `graph-core` **159/159** and
`graph-ffi` **56/56** (0 failed) plus `git diff --check` (no output). The prior
Batch 3 run remains historical evidence at `153/153` and `54/54`. Android
Kotlin/Compose compilation, JVM unit tests, instrumentation and device checks
were **not run** on this guest (no JDK/Gradle, Android SDK/NDK, emulator or
device); prior v24 CI `51383413273` covers `e123c16` only. Manual checks
`AND-055`/`AND-056` remain **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-3-pages-references-and-compact-ui).
`SYNC-01` remains deferred and the delayed Journal scrolling crash remains
unresolved/not reproduced.

**Batch 4 block expansion, selection links, Journal dates, Page toolbar and
title focus (local commit on top of `faef51f`, recorded 2026-12-26;
`versionCode` remains 24; commit local/not pushed; no new CI run or APK for
Batch 4):** Five owner-approved items are implemented and committed together
with this documentation record, preserving Batch 1–3 behavior, app ID/signer,
schema/data compatibility and existing graph data:

- `AND-JOURNAL-12`: outline expansion now persists per graph and block through
  new `WorkspaceExpansionPreferences` (`workspace_expansion` SharedPreferences
  or injectable `ExpansionKeyValueStore`, key `"$graphId/$blockId"`, `"1"` =
  collapsed and `"0"` = explicit expanded; unseen blocks default expanded).
  `graphId` is threaded from `MainActivity`/`JournalScreen` through
  `WorkspacePageScreen`/`OutlineView` into `outlineSection`; explicit disclosure
  toggles and effective automatic expansion of focused/ancestor/highlighted
  paths persist so rows do not reappear hidden after navigation, graph switch,
  recreation or cold start. Related Pages disclosure keeps its separate
  `rememberSaveable` state and collapsed-by-default unseen entries; no schema
  change.
- `AND-PAGES-08`: with a non-empty selection in an editing block, the Page
  toolbar action captures the selected span and whole-block snapshot, validates
  it with pure `selectionLinkIssue` (`Empty`, `OutOfBounds`, `SplitSurrogate`,
  `OverlapsLink`, `UnsafeBrackets`, `InvalidTitle`) and localized
  `journal_link_selection_unsafe`/`journal_link_retry` feedback, and opens the
  picker prefilled with the selected text. Choosing an existing page or creating
  a page whose canonical title differs from the selected text shows a
  `journal_link_replace_preview` preview plus Confirm/Cancel before mutation;
  confirmation replaces only the selected range with `[[title]]` through
  `JournalBlockEditor.replaceRange(..., expectedBlock = snapshot.blockText)`
  (new full-block stale-edit guard) so autosave, undo/redo and drafts follow the
  existing edit path. Cancel, preview cancel, failure, stale/changed block,
  active composition or unsafe spans leave the draft, cursor and selection
  untouched; `applying`/panel-generation guards prevent double or stale async
  application. Outside-selection insertion, Change page and Remove link are
  preserved.
- `AND-PAGES-09`: manual Journal date references such as `[[2026-12-27]]`,
  `[[Dey 3, 1405]]`, English/Persian Gregorian or Jalali labels and Persian
  digits now resolve to canonical Gregorian journal-day identity instead of
  title lookup. New pure-Rust `crates/graph-core/src/journal_dates.rs` provides
  Borkowski/jalaali-js Gregorian–Jalali conversion (supported display range
  `1800-01-01..=2256-12-31`) and a strict localized parser (ASCII ISO
  `YYYY-MM-DD`; English/Persian month names/abbreviations; optional weekday and
  Jalali era `AP`/`ه.ش`; named orders M/D/Y, D/M/Y, Y/M/D; Persian/Arabic
  digits, letters, diacritics and ZWNJ normalization). Invalid, ambiguous,
  mixed-calendar, weekday/era-mismatched, leap-invalid or out-of-range
  date-like labels classify as `InvalidDateLike` and never fall back to
  ordinary pages or silently resolve. `references::sync`/`resolve` and
  `Editor::resolve_history` resolve valid labels through `journals.date` even
  for renamed journal pages, materializing the journal page and row once when
  absent unless an ordinary page occupies the ISO title/key (then unresolved;
  never converted/hijacked); non-date labels retain existing title-key/retained
  target behavior and ordinary page creation is unchanged. FFI exposes pure
  `GraphLibrary.parse_journal_date_label` (`AndroidGraph`/`NoteViewModel`
  `parseJournalDateLabel`) so the Page picker refuses ordinary-page creation
  for valid date labels with localized `journal_page_date_label` feedback.
  Incoming links, Related Pages and calendar rendering continue through page
  identity/journal date. No schema migration.
- `AND-JOURNAL-13`: default keyboard-toolbar order now places **Page** first
  (`JournalShortcut.entries`/`JournalToolbarSettings`), making it visible on
  typical phone widths without horizontal scrolling while preserving visibility
  toggles and drag/reorder customization. `JournalToolbarSettings.CURRENT_VERSION`
  is 2; `restore(order, hidden, version)` migrates only the exact untouched
  legacy default order when `version < 2` while preserving the hidden set and
  leaving explicitly customized or current-version orders untouched;
  `JournalToolbarPreferences` reads the stored version (default 1) and saves 2.
  Page picker results use pure `pagePickerChoices` to list only ordinary pages/
  subpages (`journalDate == null`), with existing localized calendar/search
  matching sorted by title; Today/Yesterday/Tomorrow date shortcuts remain
  independent, and valid date labels show the localized date-day feedback
  instead of an ordinary-page Create action.
- `AND-EDIT-06`: opening the Page action from a non-empty editing block no
  longer loses usable picker/title focus to the editor. `EditingJournalBlock`
  gains `suppressRefocus` (included in its refocus `LaunchedEffect` key) wired
  to `pagePanelFor == block.id` in `outlineSection`, so panel-time recomposition
  or autosave does not steal focus back to the block; the picker search/title
  field requests focus with frame-retry and shows the keyboard. Closing or
  cancelling through `closePanel`, external close or focus change clears the
  panel state/generation, restores block focus through `refocusTick`, and keeps
  the draft/cursor/selection; confirm applies exactly once through the saved
  cursor or verified selection snapshot, and duplicate/date/failure validation
  retains input without creating duplicate pages or repeatedly closing/reopening
  the keyboard. Empty-block creation remains unchanged.

Added/updated tests are listed in
[testing evidence](../testing.md#batch-4-block-expansion-selection-references-journal-dates-page-toolbar-and-title-focus--local-commit-on-top-of-faef51f).
Local validation actually run on 2026-12-26 was `git diff --check` (passed, no
output) and the full Rust host suite (`graph-core` **166/166**, `graph-ffi`
**57/57**, 0 failed). `cargo fmt --check` remains unavailable on this guest
because `cargo-fmt`/`rustfmt` is not installed. Android Kotlin/Compose
compilation, JVM unit tests, instrumentation compilation/execution and device
checks were **not run** on this guest (no JDK/Gradle, Android SDK/NDK, emulator
or device); prior v24 CI `51383413273` covers `e123c16` only. Manual checks
`AND-058`–`AND-062` remain **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-4-block-expansion-selection-references-journal-dates-page-toolbar-and-title-focus).
**V25 preparation — Batch 1–4 Full CI, signed Profile APK and v25 fixes
(pushed on `feature/android-native` on top of `5312326`, recorded 2026-12-26):**
`versionCode` was bumped once from 24 to 25 in commit `7102ce6`
(`chore(android): bump versionCode to 25`), keeping `versionName = "0.1.0"`,
application ID `org.graphdesk.android`, the existing test signing
configuration, schema, data model and upgrade behavior unchanged. Only the
`feature/android-native` branch was pushed (without force).

The first v25 push at `7102ce62247c177a369a20b10cc0f55e93ac630d` triggered Full
CI [run `51908517179`](https://github.com/azhidev/graphdesk/actions/runs/51908517179),
which **failed** compiling `JournalToolbarPreferences.kt:53–55` (unresolved
`Indent`/`Outdent`/`MoveUp`/`MoveDown`/`MoveFirst`/`MoveBottom`/`Todo`/`Page`/
`Today` references inside the companion object). Remote follow-up commits
`1404482` (`fix(android): repair Full CI Kotlin compilation`: qualified the
legacy order and repaired `WorkspaceContent`/`WorkspaceRelatedPages`
compilation), `a46acd2` (`fix(android): compile Journal history controls test`),
`741dcac` (`test(android): align toolbar and range tests with approved
behavior`), `f446242` (`test(android): flush the accepted partial edit before
test exit`) and `12d5a99` (`test(android): fix journal boundary instrumentation
compilation`) corrected compilation/tests without data, schema or signing
changes.

Full CI [run
`51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731)
at `12d5a9931cbda094ee23014cee2f7fd70b58731b` (run 35, push event) then
completed **success** in `full` mode: the JVM unit suite
(`:app:testDebugUnitTest`) passed, app/Debug/Profile/instrumentation Kotlin
compiled, `:app:assembleDebug`, `:app:assembleProfile` and
`:app:assembleDebugAndroidTest` succeeded, and signing/validation passed
(`apksigner sign`/`verify`, pinned certificate check, `zipalign -c -P 16 4`,
`aapt2` package/versionCode checks). Instrumentation compiled but was not
executed. The workflow took 7m47s; Gradle ran 6m30s with 123 actionable tasks
(93 executed, 30 cached). The Gradle User Home, Cargo registry/git and pinned
`cargo-ndk` caches restored on hits; ARM64 release Cargo and host UniFFI
generator caches missed and were saved after the job because their keys include
the changed `apps/android/app/build.gradle.kts`.

Signed artifacts from run `51956135731`:
- Profile artifact ID `17915456847` (`graphdesk-12d5a99-profile.apk`,
  13021321 bytes, APK SHA-256
  `4e858cf667d3e6df9c840f54ad76511f00655106178c6421d84dbb7454ca4d75`; ZIP
  SHA-256 `fa41ec7e3163d1f8bf2b9a08f421387ee70255e6898c4ada8a22cd5b2b565ebb`).
- Debug artifact ID `17915627073` (`graphdesk-12d5a99-debug.apk`, 16140754
  bytes, APK SHA-256
  `7d744eb53adc3483d2a77e035209de2ad788e343c11f988b15f0fec94a7b3361`; ZIP
  SHA-256 `ae06607bbec4de70196dbc131e0df684989ef39eef35197cd3c604573428a8f6`).

Both private artifacts were downloaded through authenticated GitHub API access
and ZIP digests matched; `unzip -tq` passed. Manifest/signing-block inspection
reported package `org.graphdesk.android`, `versionCode` 25, `versionName`
`0.1.0`, `extractNativeLibs=false`, Profile non-debuggable (Debug
`debuggable=true`), and v2/v3 certificate SHA-256
`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea` (the same
pinned signer as v22–v24). Alignment inspection passed with zero failures:
Profile 67 stored entries (3 `.so`) and Debug 66 stored entries (3 `.so`), all
`.so` stored uncompressed at 16 KiB alignment and other stored entries 4-byte
aligned. This guest lacks JDK/Gradle/Android SDK/NDK, so signing/packaging were
enforced by CI and local checks used Python AXML/APK Signing Block/ZIP
inspection. Artifacts are retained until 2027-01-02 13:51 UTC. See
[testing evidence](../testing.md#v25-preparation--batch-14-full-ci-build-artifact-verification-and-signed-profile-apk)
and the [v25 manual registry](../manual-acceptance.md#v25-preparation--ci-validated-signed-profile-apk-for-batch-14-manual-checks-not-run).

The v25 source contains Batch 1 `c088a21`, Batch 2A `21e840d`, Batch 2B
`cff8383`, Batch 3 `d431578`, pre-v25 safety `faef51f`, Batch 4 `5312326`, the
`versionCode` bump `7102ce6` and fixes `1404482`–`12d5a99`. It supplies
Full-CI Kotlin/Compose compilation, JVM tests and instrumentation compilation
for those changes, but no instrumentation execution, device or manual check
was performed. Manual checks `AND-042`–`AND-062` remain **Not run** in the
[manual registry](../manual-acceptance.md#v25-preparation--ci-validated-signed-profile-apk-for-batch-14-manual-checks-not-run);
the earlier v24 CI run `51383413273` remains scoped to `e123c16`.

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
  physical-direction task swipe (superseded by `AND-GESTURE-01` in v17),
  expandable Related Pages, Page shortcut and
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
- **v16 manual feedback (2026-12-18, based on owner use of commit `5290531`):**
  cold-start and early-session responsiveness is the top priority, followed by
  controlled Journal scrolling. The v17 response also supersedes the v15 fixed
  physical-direction task swipe (`AND-GESTURE-01`), revises the three-button
  header into a compact icon control area (`AND-JOURNAL-01`), extends block
  indentation stability (`AND-EDIT-01`), and adds selection move actions,
  graph-scoped appearance, stable skeleton loading, directional destination
  transitions, graphs in the navigation menu and secondary-section alignment.
  These requirements were consolidated into existing task IDs where the
  requirement extends existing scope rather than duplicating it. No v16 build,
  test execution, trace or device validation has run in the current guest; each
  new/revised task below records its own validation status separately from the
  historical v15 evidence.

## Writing-first sequence

Approved after [v17 feedback](../manual-acceptance.md#android-v17). This
sequence supersedes older priority, placement and visual prescriptions below;
retain v15–17 evidence and functionality. Numbers in the inventory are stable
references, not delivery order. All new gates are proposed, not passed.

1. **P0 AND-PERF-02 / 01, in progress.** First compare v17 cold and warmed
   writing and scrolling using [matched traces](performance.md). Evaluate day
   loading, flat vs nested virtualization, separate chronology vs lazy bodies,
   state/recomposition, measurement, startup, serialized FFI, SQL/cache,
   scheduling, fonts/shaping, allocation, JIT, gestures and animation. Preserve
   immediate writing, sticky dates and uninterrupted history. AND-JOURNAL-02
   is a feel check, not a rendering fix. No further damping as a substitute.
2. **P0 AND-EDIT-01**, after baseline: share minimum height per density,
   baseline, text width, padding, rail and bullet anchors across read/edit,
   selection and task changes. Indent primarily horizontally. Permit natural
   multiline reflow, not unexplained vertical drift or viewport jumps. Target
   ≤1 physical pixel change in unchanged baseline/row bounds at fixed width
   and font; compare wrapped, nested, compact and mixed-direction cases.
3. **P0 AND-EDIT-02**, after row identity is stable: coordinate focus per
   session. Blank background tap exits and clears focus; row taps, successive
   Enter, empty Backspace to a valid neighbor and structural edits keep the
   keyboard and appropriate caret. Only intentional exit/dismissal hides it.
   Target 20 consecutive transfers per path with zero unintended hide/show,
   lost or doubled input, including composing IMEs and delayed saves. Verify
   undo/redo, failure recovery, restart and graph isolation before proceeding.
   The v19 failure is on the separate source-field removal path used by
   empty-block Backspace; keep the passing direct block-switch path intact and
   require continuous keyboard visibility (no dismissal/reopen) across removal
   and focus transfer.
4. **P1 AND-JOURNAL-01**: apply [writing-first design](journal-ux-reference.md)
   independently of pending P0 device acceptance; validate together.
   Review AND-DESIGN-01, NAV-02 and JOURNAL-03 together. Permanent Undo/Redo
   placement and skeletons are not requirements; preserve reachable actions,
   stable content and accessibility. Compare identical viewports against v17:
   no loss of writing lines, one tap to write, no obscured caret or errors.
   v19 presentation follow-ups — header/filter/settings (`AND-JOURNAL-04`,
   `AND-JOURNAL-05`), expanded alignment (`AND-JOURNAL-03`), selection-only
   highlighting (`AND-SELECT-01`), placeholder cleanup (`AND-PLACEHOLDER-01`)
   and natural history without Previous Days (`AND-JOURNAL-07`) — have local
   implementations and are coordinated with scroll/cold-start verification;
   seasonal artwork (`AND-JOURNAL-06`) requires an approved visual proposal.
5. **P1 AND-TEMPLATE-01**, after the above and creation-contract review.
6. Further work only from real use. Retain Habits, Time Tracking, Pages,
   Search, graph switching and Quick Capture; regression-check shared paths.

**Milestone 1 update, 2026-12-19:** [host control](performance.md#milestone-1-host-control)
automatically verified equal four-day output across 1/2/4-day retrieval on
synthetic fixtures. Initial read cost fell with smaller batches, aggregate
work rose. No production change. AND-018 device baseline outstanding before
choosing localized invalidation vs loading changes. Preserve minimum day
height and permanent Undo/Redo unless separately discussed and approved.
Profile APK compares debug overhead only against a debug APK from the same
source run; it does not replace the preserved `1dafecb` v17 control.

**v18 implementation, 2026-12-19 (after `1dafecb`):** Source revisions for
AND-EDIT-01/02, the non-debuggable `profile` build variant and trace config are
implemented in `f636c0e`. [CI run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155)
passed the JVM suite (including `JournalBlockGeometryTest` and the moved
`JournalBlockEditorTest`), debug/profile/instrumentation compilation, and
signing/alignment validation of both code-18 APKs. Physical-device visual,
input, upgrade and matched-trace validation remain outstanding; no performance
or device acceptance is implied. See the task rows,
[testing evidence](../testing.md#android-v18) and the
[requested device batch](../manual-acceptance.md#android-v18).

## Ordered tasks

| Order | ID | Priority | Task | Current status |
| --- | --- | --- | --- | --- |
| 1 | AND-EDIT-01 | P0 | Unified block geometry | Open: v18 manual acceptance failed; v19 measured-geometry regression and device retest required |
| 2 | AND-EDIT-02 | P0 | Continuous editing, focus and keyboard | Open: v19 failed Backspace; direct block switching passed. v24 commit unifies transfer pinning across Backspace/Enter/split/insert-before and keeps `readOnly` only for conflicts/discarding; Rust tests passed and Full CI run `51383413273` compiled Android/JVM tests and signed Profile APK; Android/IME device validation pending (`AND-039`). V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-039` remains **Not run**. |
| 3 | AND-HIST-01 | P1 | Graph-specific independent undo/redo | Implemented in source; validation pending |
| 4 | AND-BUILD-01 | P1 | Provisioned Android build, upgrade and device prerequisite | In progress; v22 CI build/sign/alignment passed; v23 source on branch but no signed v23 CI artifact recorded; CI caching/Fast Profile workflow pushed and Full CI run `51383413273` passed (cold-Cargo cache misses then saves, Gradle cache hit; Fast Profile unbenchmarked); signed v24 Profile APK (`versionCode` 24) built/validated, manual device validation pending. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; device and in-place upgrade validation remain pending. |
| 5 | AND-DRAFT-01 | P1 | Single-note draft recovery device validation | Implemented; validation pending |
| 6 | AND-TIME-01 | P1 | Time Tracking v1 remaining upgrade/device validation | Implemented; validation pending |
| 7 | AND-PERF-01 | P0 | Journal interaction performance baseline and optimization | In progress; trace config/device-host control and CI-built profile APK present; device traces pending |
| 8 | AND-AUDIT-01 | P2 | Complete-day native baseline audit before visual changes | Planned; historical baseline and device required |
| 9 | AND-DESIGN-01 | P2 | Shared semantic design system | Shared theme in source; audit pending |
| 10 | AND-JOURNAL-01 | P1 | Writing-first Journal presentation | Calendar, Filter and Journal Settings wired in source; v23 owner reported two-gesture header reveal (`AND-035`) passed (metadata unknown); v24 commit adds first-swipe hide-only (`AND-041`), Rust tests passed and Full CI run `51383413273` built/validated signed v24 Profile APK; Android/device validation pending. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-041` and the other v24 manual checks remain **Not run**. |
| 11 | AND-NAV-01 | P2 | Sliding drawer navigation, menu and gesture ownership | Implemented in source; validation pending |
| 12 | AND-PAGES-01 | P2 | Pages visual and navigation redesign | Implemented in source; validation pending |
| 13 | AND-CAPTURE-01 | P2 | Hybrid Quick Capture | Approved; Today+ tap-to-today and long-press Todo capture implemented in signed v21; v24 commit makes Today+ return animated/cancellable with tools hidden and Full CI run `51383413273` built/validated signed v24 Profile APK; `AND-030` remains Not run, `AND-040` v24 device check pending. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-040` remains **Not run**. |
| 14 | AND-PAGES-02 | P2 | Capture-to-retrieval and ordinary-page editing | Implemented in source; validation pending |
| 15 | AND-SEARCH-01 | P2 | Search saved blocks and return to results | Implemented in source; validation pending |
| 16 | AND-JOURNEYS-01 | P2 | Whole-app interaction and visual polish | In progress; native audit outstanding |
| 17 | AND-PERF-02 | P0 | Cold-start and early-session responsiveness investigation and optimization | Open: v18 immediate cold scroll partial; installed variant and matched device traces pending |
| 18 | AND-JOURNAL-02 | P0 | Controlled, slower natural Journal scrolling | Historical v18 `0.62` damping CI-compiled; v23 source replaces it with full Day-by-day pre-fling consumption and native Continuous momentum (Rust tests passed; no signed v23 CI artifact recorded); v24 commit adds sustained-scroll regressions both modes and reports crash non-reproduction, with signed v24 Profile APK built/validated by Full CI run `51383413273`; device feel/measurement pending (`AND-037`); remaining follow-up (recorded 2026-12-24): reduce normal Continuous scroll speed ~20% while retaining separate Day-by-day behavior; Batch 2B local implementation on top of `21e840d` consumes 20% of Continuous release velocity in `onPreFling` while keeping direct tracking and full-consumption Day-by-day unchanged, with `git diff --check` passing; Android compile/JVM/instrumentation/device validation **not run** (`AND-050` Not run), prior v24 CI covers `e123c16` only; crash investigation deferred/unresolved (not reproduced). V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-037` and `AND-050` remain **Not run**; the delayed crash investigation remains deferred/unresolved (not reproduced). |
| 19 | AND-EDIT-03 | P1 | Selection toolbar direct block movement actions | Implemented in source; validation pending |
| 20 | AND-APPEAR-01 | P1 | Graph-scoped language and theme preferences | Implemented in source; validation pending |
| 21 | AND-GESTURE-01 | P1 | Direction-aware task swipe convention (v17) | Implemented in source; validation pending |
| 22 | AND-NAV-02 | P1 | Stable skeleton loading for navigation destinations | Implemented in source; validation pending |
| 23 | AND-NAV-03 | P2 | Restrained directional destination transitions | Implemented in source; validation pending |
| 24 | AND-NAV-04 | P2 | Graphs inside the navigation menu | Implemented in source; validation pending |
| 25 | AND-JOURNAL-03 | P1 | Journal alignment and visual boundaries | Shared Journal insets implemented locally; visual validation pending |
| 26 | AND-TEMPLATE-01 | P1 | Customizable Daily Templates | Blocked on `CORE-12` review and a separate durable journal-day lifecycle design; not implemented. |
| 27 | AND-JOURNAL-04 | P1 | Functional Journal filter menu | Menu wired in source and CI-compiled in v21; phone validation pending (`AND-027`) |
| 28 | AND-JOURNAL-05 | P1 | Compact Journal settings, scroll modes and section visibility | v22 day-snap/live-mode fix CI-compiled; v23 source adds one-day-per-gesture/full Day-by-day fling consumption, native Continuous momentum and gesture-boundary reveal (Rust tests passed; no signed v23 CI artifact recorded; owner-reported `AND-035` passed on v23, `AND-036` Not run); v24 commit adds animated Today+ (`AND-040`), first-swipe tools hide-only (`AND-041`) and sustained-scroll regressions (`AND-037`, crash not reproduced), with signed v24 Profile APK built/validated by Full CI run `51383413273`; v22 `AND-029` **Awaiting feedback**; graph isolation and other subchecks pending. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-036`, `AND-040` and `AND-041` remain **Not run**. |
| 29 | AND-JOURNAL-06 | P2 | Seasonal Journal date-card artwork | Provisionally implemented in signed v20; browser captures available; owner visual acceptance pending |
| 30 | AND-JOURNAL-07 | P1 | Natural history reveal without Previous Days | Implemented and CI-compiled in v21; device validation pending |
| 31 | AND-SELECT-01 | P1 | Selection-only block highlighting | Implemented and CI-compiled in v21; visual validation pending |
| 32 | AND-PLACEHOLDER-01 | P1 | Empty writing placeholder policy | Implemented and CI-compiled in v21; device validation pending |
| 33 | AND-JOURNAL-08 | P1 | Empty Journal first-block affordance | Implemented and CI-compiled in v22: visible localized Add block with deferred first-block creation; controller/Compose/native regressions compiled; phone retest `AND-031` **Awaiting feedback**; v24 commit explicitly materializes/retains the empty first block + one focused sibling on blank Enter (`AND-JOURNAL-09`/`AND-038`), while opening still persists none; signed v24 Profile APK built/validated in Full CI run `51383413273`, manual check pending; Batch 2A local implementation adds a synthetic normal-looking empty first bullet with deferred draft creation, updated tests and local Rust suite 148/51 passing; Android/manual validation pending (`AND-048` Not run), prior v24 CI covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-048` remains **Not run**. |
| 34 | AND-JOURNAL-09 | P1 | Journal Enter block creation, split and insert-before | v23 source on branch (`AND-032`–`AND-034` Not run); v24 commit adds blank-first-block materialization/retain + one focused sibling (`AND-038`), transfer pinning/IME continuity (`AND-039`), retry/duplicate guards and Rust/JVM/Compose regressions; Rust tests passed (core 146, FFI 48), and Full CI run `51383413273` passed Android JVM/tests, compiled instrumentation and built/validated signed Debug/Profile v24 APKs (`graphdesk-e123c16-profile.apk`); no signed v23 APK; manual v24 checks pending. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-032`–`AND-034`, `AND-038` and `AND-039` remain **Not run**. |
| 35 | AND-SELECT-02 | P1 | Remove drag drop-target row highlight | Implemented and committed in `c088a21` (removed destination row fill and unused `dropRow` tokens; selection highlight, drop-line overlay and reorder unchanged); local Rust suite 147/51 and `git diff --check` passed for Batch 1, but Android compilation/JVM/instrumentation/device validation not run; `AND-042` Not run; prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-042` remains **Not run**. |
| 36 | AND-GESTURE-02 | P1 | Actionable swipe haptic feedback | Implemented and committed in `c088a21` (once-per-actionable transition haptic for indent/outdent and TODO/Done swipe, RTL/thresholds preserved); JVM test added but not compiled/run locally; `AND-043` Not run; prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-043` remains **Not run**. |
| 37 | AND-PAGES-03 | P1 | Newest-first Related Pages ordering | Implemented and committed in `c088a21` (ordinary pages newest stored timestamps, journals newest canonical date, deterministic fallback, no schema change); local Rust tests passed (`graph-core` 147/147, `graph-ffi` 51/51) and `git diff --check` passed; Android/manual validation pending (`AND-044` Not run); prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-044` remains **Not run**. |
| 38 | AND-JOURNAL-10 | P1 | Keyboard toolbar icons and action-option polish | Implemented and committed in `c088a21` (date/customization/action icons, compact 48 dp toggleable options, ellipsized labels); JVM test added but not compiled/run locally; `AND-045` Not run; prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-045` remains **Not run**. |
| 39 | AND-JOURNAL-11 | P2 | Tall-day scroll: reach bottom of same day before transition | Implemented locally in Batch 2B on top of `21e840d` (live viewport/footer day-end geometry incl. IME, forward drag clamped at tall-day footer, continued gesture cannot leave the day, separate gesture at day end advances, mid-day overshoot settles at day end, lazy-append pre-consumed delta preserved); `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-049` Not run); prior v24 CI covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-049` remains **Not run**. |
| 40 | AND-EDIT-04 | P1 | Empty TODO Backspace safe delete/focus/keyboard | Implemented locally in Batch 2A on top of `a66947a` (core removes multi-block empty metadata-free TODO; sole empty TODO converts in place keeping ID/focus/history; undo restores status; Android eligibility/focus-transfer guards updated); local Rust tests passed (`graph-core` 148/148, `graph-ffi` 51/51) and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-046` Not run); prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-046` remains **Not run**. |
| 41 | SYNC-01 | P0 | Local-first multi-device Sync (private relay first) | **Design in progress; owner priority update 2027-01-01.** Shared Core audit and protocol/crypto review before implementation. [Sync pilot design](../sync-design.md). CORE-12/Schema 17 compatibility, data safety, and native acceptance remain open; reconciles AND-NAV-05. |
| 42 | AND-EDIT-05 | P2 | Keyboard toolbar and undo/redo icon flicker on block create/delete | Implemented locally in Batch 2A on top of `a66947a` (removed toolbar remount key, active-block fallback resolution, committed-history enabled flags, added toolbar test tag/regression tests); local Rust tests 148/51 and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-047` Not run); prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-047` remains **Not run**. |
| 43 | AND-GESTURE-03 | P1 | Indent/outdent and task swipes in writing mode | Implemented locally in Batch 2B on top of `21e840d` (editing/focus-handoff rows route bullet/gutter swipes only while text body keeps native caret/selection/IME; directions/thresholds/haptics/cancellation/RTL preserved; composition/focus/field ownership/drafts preserved across structure actions and in-flight save waits); `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-051` Not run); prior v24 CI covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-051` remains **Not run**. |
| 44 | AND-DESIGN-02 | P2 | Compact-control and Settings polish review / Compact UI control in Journal Settings | Implemented locally in Batch 3 on top of `cff8383` (existing Compact UI control moved from Appearance dialog into Journal Settings dropdown reusing `JournalCompactPreferences`; old duplicate removed, no new panel/redesign); `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-057` Not run); prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-057` remains **Not run**. |
| 45 | AND-PAGES-04 | P2 | Nested child blocks under linked/related source blocks | Implemented locally in Batch 3 on top of `cff8383` (collapsible-by-default lazy descendants of related source blocks incl. children without own page reference, parent/has_children metadata, strict DFS order, overlap-safe root expansion); local Rust host tests passed (`graph-core` 153/153, `graph-ffi` 54/54) and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-053` Not run); prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-053` remains **Not run**. |
| 46 | AND-PAGES-05 | P2 | Inline page-link/title appearance and page insertion/selection shortcuts | Implemented locally in Batch 3 on top of `cff8383` (bracket-free reading links preserving identity/navigation; edit mode keeps raw syntax/IME; Page toolbar opens picker outside link and Change/Remove inside link; verified-occurrence `replaceRange` preserving autosave/undo/redo/drafts; localized invalid/duplicate rejection); local Rust host tests passed (`graph-core` 153/153, `graph-ffi` 54/54) and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-054` Not run); prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-054` remains **Not run**. |
| 47 | AND-PAGES-06 | P2 | Nested pages using slash-separated names | Implemented locally in Batch 3 on top of `cff8383` (flat pages/no schema migration; canonical segment trimming/NFC + normalized path keys; ancestor auto-creation and collision rejection; collapsible default-expanded Pages tree with synthetic ancestors/RTL-aware disclosures; full-path search, parent page child/descendant links with Related Pages; same-name children distinct); pre-v25 safety follow-up on `d431578` adds explicit-open `ensure_page_path`/FFI `ensure_workspace_page_path`/Android synthetic-row materialization, read-only complete paths, existing real ancestor reuse, atomic failure and independently editable legacy parents; local Rust host tests passed (`graph-core` 159/159, `graph-ffi` 56/56; prior Batch 3 run 153/54 preserved) and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-055` Not run); prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-055` remains **Not run**. |
| 48 | AND-PAGES-07 | P1 | Safe page rename updating every existing reference | Implemented locally in Batch 3 on top of `cff8383` (atomic target+normalized-prefix subtree rename preserving UUIDs/content/hierarchy/journal identity, preflight invalid/collision/reserved-journal rejection, parsed `[[...]]` rewrite across active graph incl. journals/ordinary pages, structured reference sync + FTS/backlinks consistency, rollback; stored drafts preserved with stale-save conflicts; Android Rename page dialog); pre-v25 safety follow-up on `d431578` rebases retained rewritten-page history across prior edits/redo/multiple pages via shared inline-title rewrite and explicit mapped bindings for rename-to-descendant collisions instead of clearing history, while preserving draft conflicts/rollback/isolation; local Rust host tests passed (`graph-core` 159/159, `graph-ffi` 56/56; prior Batch 3 run 153/54 preserved) and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-056` Not run); prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-056` remains **Not run**. |
| 49 | AND-SELECT-03 | P1 | Customizable Select blocks toolbar action and multi-selection Copy | Implemented locally in Batch 2B on top of `21e840d` (customizable **Select blocks** shortcut after Tomorrow toggles active editing block without clearing focus/editing, other editing shortcuts disabled while selecting; selection bar **Copy** before Clear writes plain-text `ClipData` for explicitly selected unique blocks in visual outline order with two-space nesting on every line, live draft text preferred, no auto-selected descendants, no graph mutation); `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-052` Not run); prior v24 CI covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-052` remains **Not run**. |
| 50 | AND-JOURNAL-12 | P2 | Persistent block expansion state across navigation, graphs and restart | Implemented locally in Batch 4 on top of `faef51f` (`WorkspaceExpansionPreferences` per graph/block SharedPreferences default-expanded with explicit-expanded storage, graphId threaded through Journal/ordinary page outline, explicit toggles and effective auto-expansion persisted; Related Pages disclosure kept separate); Rust host suite `graph-core` 166/166, `graph-ffi` 57/57 and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-058` Not run); prior v24 CI `51383413273` covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-058` remains **Not run**. |
| 51 | AND-PAGES-08 | P2 | Create or choose page link from selected text | Implemented locally in Batch 4 on top of `faef51f` (selection snapshot/guards, prefilled searchable picker, preview/confirm when title differs, replacement only of validated selected range via `replaceRange(expectedBlock)`, stale/composition/applying/generation guards, cancel/failure preserves draft/cursor/selection, outside-selection/Change/Remove preserved); Rust host suite `graph-core` 166/166, `graph-ffi` 57/57 and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-059` Not run); prior v24 CI covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-059` remains **Not run**. |
| 52 | AND-PAGES-09 | P1 | Manual Journal date references resolve to canonical journal days | Implemented locally in Batch 4 on top of `faef51f` (new pure-Rust Gregorian/Jalali conversion and strict localized parser for ISO/named/English/Persian date labels, `references::sync`/`resolve`/`Editor::resolve_history` date-identity resolution and once-only journal materialization without hijacking ordinary ISO-titled pages, invalid/ambiguous date-like labels never fall back, FFI `parse_journal_date_label` and Android date guard in Page picker); Rust host suite `graph-core` 166/166, `graph-ffi` 57/57 and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-060` Not run); prior v24 CI covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-060` remains **Not run**. |
| 53 | AND-JOURNAL-13 | P2 | Page-first toolbar order and ordinary-pages-only picker | Implemented locally in Batch 4 on top of `faef51f` (`Page` first in default order, versioned migration of only untouched legacy default preserving hidden/custom orders, preferences version 2, pure `pagePickerChoices` filtering journal days with existing search/localized calendar matching, Today/Yesterday/Tomorrow shortcuts unchanged, date-label creation guard); Rust host suite `graph-core` 166/166, `graph-ffi` 57/57 and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-061` Not run); prior v24 CI covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-061` remains **Not run**. |
| 54 | AND-EDIT-06 | P1 | New-page title focus retention from non-empty editing block | Implemented locally in Batch 4 on top of `faef51f` (`suppressRefocus` stops editor refocus while Page panel is open, frame-retried picker focus/keyboard, panel generation/stale async invalidation, cancel/close restores block focus via `refocusTick` keeping draft/cursor/selection, single guarded apply on success, duplicate/date/failure validation retains input, empty-block creation preserved); Rust host suite `graph-core` 166/166, `graph-ffi` 57/57 and `git diff --check` passed; Android compile/JVM/instrumentation/device validation **not run** (`AND-062` Not run); prior v24 CI covers `e123c16` only. V25 update (Full CI run `51956135731`, source `12d5a99`): JVM suite passed, instrumentation compiled (not executed) and signed Profile v25 APK built/validated; `AND-062` remains **Not run**. |
| 55 | AND-SELECT-04 | P2 | Two-stage block long press and native text selection | Planned from owner feedback 2027-01-01; first hold from reading/resting state reveals contextual block actions; second hold on same block text enables native selection and copy. Separate from multi-block selection. No implementation/manual acceptance yet. |

### AND-TEMPLATE-01 — Daily Templates (P1)

Optional per graph, disable anytime. Provide a fully editable starter with
Today’s Tasks, Today’s Notes and optional Daily Review. Add, remove, edit,
reorder, indent and outdent hierarchical plain text, tasks and page references.
Support English/Persian, RTL and Jalali display over canonical local dates.
Automatically initialize only newly created days once; never retrofit existing
or cleared days. Keep calendar browsing, history prefetch and opening empty
views read-only. Cover first write and Quick Capture, concurrent creation,
reopen, retries, rollback, undo/redo and graph switching. Require exactly one
template tree per eligible creation, zero partial trees or duplicate inserts,
no changes to existing content on template edits. Local-first only; no storage
or FFI change before [architecture review](../architecture.md#android-writing-first-review-scope).

**2026-12-29 isolated lifecycle pilot:** a minimal shared absent-day insertion
helper and focused regression are drafted on a separate local worktree, based on
`caf52af`. No template initialization, storage/API, migration or UI change; Rust
compilation and test execution are pending. CORE-12 review and durable lifecycle
design remain gates; AND-TEMPLATE-01 remains not implemented.


**2026-12-29 Schema 13 isolated follow-up:** owner approved the first deliberate
persisted block write (including explicit blank line) as the initialization
boundary; ensure/view/link/draft stays pending. The earlier helper-only
candidate passed Core CI at a695f8e (183 passed, 1 ignored). A separate local
Schema 13 disabled-only Core candidate now records durable legacy/skipped/
deleted per-date outcomes; first-write rollback is atomic. New Core regressions
passed locally (190 passed, 0 failed, 1 ignored after fixture correction).
Template settings/seeding, FFI/Android/desktop
integration, real-file migration, release and CORE-12 manual gate remain open.
AND-TEMPLATE-01 remains unimplemented on Android. A separate local Core MVP
now supports graph-local configurable templates, disabled by default, activation
from tomorrow and atomic first-write seeding; 4 targeted tests passed. FFI,
native editor/settings and release acceptance remain open. CORE-12 is a release
gate, not a blocker for isolated development.

**2026-12-30 native follow-up — Issue [#3](https://github.com/azhidev/graphdesk/issues/3):**
The Schema 14 candidate `9d98220` passed the focused FFI test and signed Profile
build in [CI 52630478389](https://github.com/azhidev/graphdesk/actions/runs/52630478389).
Owner reports existing data visible after installing, not complete native acceptance.
Next isolated UI slice replaces the limited modal with a dedicated session-owned
settings route available from the workspace drawer and Journal gear. Edit and
read-only Preview views share a draft; row actions appear only for the selected
block. Save remains explicit and revision-guarded; Back/Cancel and stale reload
require confirmation before discarding changes. No Core, FFI, migration, or graph
content changes in this UI slice. Two focused instrumentation cases cover route
access and edit/preview/save behavior; compilation and execution remain pending.
Owner approved H1/H2/H3 and 12 semantic icon choices editable only in Daily
Template, but preserved in generated Journal blocks. The isolated Schema 15
candidate uses optional presentation metadata in template JSON, existing
block_properties for materialized blocks, and current-writer guards for template
configuration and first initialization. Android read/edit/preview use the same
heading and icon choices. Existing ordinary blocks keep their original style.
Desktop presentation rendering and generic style editing are deferred; data
preservation remains required. Focused Core/FFI CI and one signed Profile APK are
pending, as is native acceptance on a disposable graph. CORE-12 remains a release
gate; do not install this candidate over the real graph.

### AND-EDIT-01 — Unified block geometry (P0)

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
nesting and wrapped text. Compiled in CI; Compose execution remains open.

**2026-12-19 writing-first revision (source implemented, validation pending):**
Root and nested blocks now share one typography scale (`16sp`/`25sp` line
height, weight 400) in `journalBlockTextStyle`; the depth-dependent root size
and weight were removed. `JournalBlockGeometry` (`minHeight`,
`verticalPadding`, `leadingWidth`) is shared by the resting/editing frame, row
minimum height, leading gutter, gesture regions and metrics. Task status
artwork (`JournalTaskGlyph`) now occupies the fixed leading gutter instead of a
conditional neighbour, so task presence and status never change text start or
gesture width; indentation changes only horizontal offset. Added JVM
`JournalBlockGeometryTest` for the metrics/depth invariants and retained the
existing Compose `JournalBlockLayoutTest`.

**2026-12-19 v18 CI update:** [run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155) at
`f636c0e` executed `JournalBlockGeometryTest` successfully and compiled
`JournalBlockLayoutTest` into the instrumentation APK; instrumentation was not
executed. Both debug and profile APKs passed signing and alignment validation.
Device visual, keyboard/IME, RTL/compact and nested-indent checks remain open
(`AND-020`).

**Dependencies:** Existing Journal metrics, outline rows and editor state
machine. No blocking source dependency.

**v16 revision problem (2026-12-18):** changing a block's indentation or
outdentation still causes unwanted layout movement: horizontal padding snapped
on commit instead of following the depth change, and outdent/re-parent moves
could shift the edited block vertically in the viewport and disturb surrounding
rows, editing baselines and controls.

**v16 revision expected behavior:** changing indentation/depth keeps the edited
or selected block's vertical viewport position stable; only the necessary
horizontal indentation and structural order changes occur, smoothly and without
unnecessary vertical shifts, scroll jumps or layout recalculation. Resting
text, editing baselines, disclosure/check controls, Journal headers/date
positions and surrounding rows retain stable positions and dimensions. Nested
hierarchies, selection, drag-and-drop, undo and RTL are preserved.

**v16 revision proposed solution:** animate every row's indentation from its
committed depth (not only during the swipe preview) with the existing short
tween, and anchor the first changed root's viewport Y across indent/outdent
completion using the lazy list's item position so a re-parented block does not
jump. No new structure API or schema.

**v16 revision validation status:** Compiled; viewport stability pending.
`AND-GESTURE-01` and
`AND-EDIT-03` share the outline selection/animation surface; verify together on
a provisioned device rather than adding an unrelated manual batch.

**v18 manual follow-up — reopened:** The old Compose test compared a rendered
placeholder, not the editor's typed paragraph. Root-only top padding was inside
the row and the lazy item anchor included the separator. Animated start padding
also changed the wrapping constraint every frame. The local correction shares
the production row frame and explicit text metrics (no platform font padding,
centered line height with no edge trim), moves group spacing outside the row,
measures only the committed indent, and anchors the row content rather than the
entire lazy item. A multiline row may still reflow once if its available width
changes. Linked display labels can differ from raw editable source. The updated
Compose test compares actual row and text bounds, paragraph dimensions and
baselines with populated inputs. Compilation and native retest are pending.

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

### AND-EDIT-02 — Continuous editing, focus and keyboard (P0)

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

**Status / implementation:** Implemented in source on 2026-12-18; v17 build
and JVM suite passed. Instrumentation execution and device validation are pending.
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
statically with no additional source change identified. Historical device
scenarios `AND-009`–`AND-012` remain unrun.

**2026-12-19 writing-first revision (source implemented, validation pending):**
Structural focus transfers (Enter insertion and empty-block removal) notify
the editor via `onBeforeFocusTransfer`; `suppressFocusExit` prevents the
source field's blur from exiting the session, and is cleared when the focused
replacement block gains focus or the structure target completes; the
`onBeforeStart` callback fires only after structure-operation guards accept, so
a rejected action cannot leave exit suppression armed. Focus gain re-shows the
keyboard, and structural edits do not call `clearFocus`. Added
`journalBackgroundTap` at `PointerEventPass.Final` to the outline list for
Journal and ordinary-page editors so only an unconsumed tap on blank
background exits editing and clears focus; row, control and gesture taps win.
Task glyphs in the fixed gutter toggle task status on tap (selection-aware and
structure-busy-safe); holding the gutter opens block options. Added
`JournalBlockEditorTest` structure-start assertions (accepted insert calls once,
composition-blocked removal does not).

**2026-12-19 v18 CI update:** `JournalBlockEditorTest` is now a pure JVM test in
`src/test`. [Run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155) at
`f636c0e` passed the JVM suite, including its structure-start and session-isolation
tests. The session-isolation timeout was a test synchronization problem: a
5,000 ms autosave pause equaled the test's 5,000 ms `withTimeout`, while the
old-session save was held in flight by the test deferred. Only that test's
`pauseMs` changed to 5 ms; production autosave timing, assertions, timeout and
session/working-data guards were unchanged. The Compose
`JournalBlockLayoutTest`/instrumentation APK compiled but did not execute, and
debug/profile signing and alignment passed. Device focus, keyboard/IME,
blank-background-tap and ordinary-page checks remain open (`AND-020`). The
earlier 2026-12-18 status above is historical.

**v18 manual follow-up — reopened:** Enter and direct taps both changed logical
focus before the destination field was attached, allowing outgoing field
disposal to end its input session. Enter also had to materialize the inserted
row from the structure result. Backspace removes the source row and locks its
input while removal is pending; it passed on the owner's keyboard despite using
the same follower path. The correction retains a surviving outgoing field for
the focus transfer, presents inserted rows as soon as the structure result is
available to the screen, and removes duplicate keyboard-show calls. Backspace
and explicit background dismissal still require regression checks. This is not
a continuous Android input connection guarantee; compare focus, input restart
and IME inset/animation timing before evaluating a persistent host. Controller,
storage and session contracts are unchanged.

**v19 owner feedback — reopened (recorded 2026-12-20):** On the reported signed
v19 build (`676f218`, code 19; variant/hash, device, keyboard and locale not
supplied), direct block-to-block switching passed, but empty-block Backspace
failed keyboard continuity: the keyboard dismissed/reopened instead of staying
continuously visible through removal and focus transfer. The direct-switch
path must not regress. This failure is on the separate source-field removal
path used by empty-block Backspace, where the source row/field is removed while
the structural removal is pending; investigate that path independently rather
than treating the passing direct-switch path as proof for removal. Preserve
neighbor focus, caret, drafts/autosave, undo/redo and data integrity while
keeping the keyboard continuously visible (no IME dismiss/reopen). Other
keyboard steps and geometry/data-safety scenarios were not reported.

**Local post-v19 correction:** Keep the outgoing empty field mounted and
input-capable through removal, but leave controller writes locked. Retire it
once the replacement owns focus, or release on failure/exit. The v19 direct
switch path remains in use. Controller and Compose regressions were added;
the local Gradle run was blocked before compilation (JDK unavailable), so
the physical-IME acceptance remains open.

**v24 local IME continuity fix (recorded 2026-12-23):** Post-v23 owner
reports identified keyboard dismissal/reopen across Enter, split, insert-before
and direct block switches. `JournalEditControls.kt` and `WorkspaceContent.kt`
now use unified transfer pinning (`pendingTransfer`/`pinTransfer`,
`JournalInputHandoff`) for removal, Enter/split and insert-before; outgoing
fields stay mounted until native focus transfers, and `readOnly` is limited to
conflict/discarding (controller locks still reject stale/locked writes).
`JournalRemovalFocusTest.kt` adds real-IME Compose harness cases for Enter
split, offset-0 insert-before and blank first-block Enter in addition to the
existing Backspace checks, covering LTR/Persian RTL and rapid input.
`JournalBlockEditorTest.kt` adds duplicate-callback/stale-input coverage.
Rust host tests passed (`graph-core` 146, `graph-ffi` 48) and `git diff
--check` passed; Full CI run `51383413273` subsequently passed the Android JVM
suite and compiled instrumentation; device checks (`AND-039`) remain **Not run**.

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
- Empty-block Backspace on a metadata-free empty leaf keeps the keyboard
  continuously visible with no dismissal/reopen, transfers focus to the
  remaining editable block (previous sibling, next sibling, then parent per the
  existing rule), preserves the caret, drafts/autosave, undo/redo and data
  integrity, and does not regress the passing direct block-switch path; cover
  Journal and ordinary pages with soft keyboard, IME composition and available
  physical keys.
- Swipes, drag preview, scrolling and backlink highlight do not cancel each
  other or leave stale state; v15 manual scenarios `AND-009`–`AND-012` are
  validated on device when requested.

**Required validation:** Focused unit/controller tests plus Compose
instrumentation on a provisioned host; device checks for `AND-009`–`AND-012`
with the delayed-save/undo addition recorded in the manual acceptance registry.
For the v19 correction, include a source-field-removal regression that checks
keyboard visibility across empty-block Backspace, focus/caret handoff, drafts,
autosave, undo/redo, data integrity and the direct-switch path in Journal and
ordinary pages, including Persian composition where available. Preserve
existing tests and record any failure before changing code.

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

**Status / implementation:** Host Rust available; Android validation uses the internal
workflow [`.github/workflows/android-test-build.yml`](../../.github/workflows/android-test-build.yml)
provisions JDK 17, Android platform/build-tools/NDK and `cargo-ndk`; its
`workflow_dispatch` (or a push to `feature/android-native`) is the shortest
existing build/test validation route. [Run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155) at
`f636c0e` built and signed both code-18 debug/profile APKs and verified package,
certificate and alignment; checksums and limitations are in the
[v18 evidence](../testing.md#android-v18). The workflow does not perform an
actual installation, instrumentation run, in-place upgrade or preservation of
graph data; those device checks remain open (`AND-022`).

**Offline transaction/measurement (CI commit `b3627d1` on top of the v24
Journal commit, pushed and exercised 2026-12-23):**
the workflow retains Full CI as the default on push and adds a manual-only Fast
Profile mode (`:app:assembleProfile` only with Profile signing/validation),
pinned `gradle/actions/setup-gradle` Basic caching with Gradle build caching
enabled, `actions/cache` Cargo registry/git, pinned `cargo-ndk`, ARM64 release
and host UniFFI target caches keyed by toolchain/lockfile/config/NDK/target and
Rust inputs, and forced workspace/native/binding cleanup after restore so stale
artifacts are never reused. The v24 Journal commits bump `versionCode` from 23
to 24 without changing application ID or signing. Full CI
[run `51383413273`](https://github.com/azhidev/graphdesk/actions/runs/51383413273)
at `e123c16` passed. Observed cold-Cargo cache evidence: Gradle User Home
restored on an exact cache hit (~525 MB), all four Cargo caches missed and were
saved after the job, Gradle reported 123 tasks (85 executed, 38 from cache) in
4m51s, and the workflow took 6m31s. Fast Profile cold/warm and repeated warm
Full CI benchmarks against the ~9-minute v22 baseline (target 3–5 minutes for
warm Fast Profile, not a guarantee) remain unmeasured; plan and evidence are in
[`testing.md`](../testing.md#android-internal-test-build-workflow-modes-and-caching).
**Manual dispatch constraint:** `origin/main` at `a77f192` lacks
`.github/workflows/android-test-build.yml` (only `android-test-release.yml` is
present), so Actions cannot offer manual `mode=full|fast-profile` dispatch
until a separately approved default-branch change adds the workflow; do not
alter `main` or triggers here. **v24 status:** commits `e1d9a7c`/`e123c16`
fixed the two CI compilation failures (Journal `headerShown()` call and `Long`
test swipe durations); signed Profile/Debug v24 APKs were built and validated
by Full CI, while manual device checks remain pending.
**v25 status (2026-12-26):** commit `7102ce6` bumped `versionCode` from 24 to
25 without changing `versionName`, application ID or signing. After CI
compilation fixes `1404482`–`12d5a99`, Full CI [run
`51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731)
at `12d5a9931cbda094ee23014cee2f7fd70b58731b` completed **success** in `full`
mode: JVM suite passed, instrumentation compiled (not executed), and signed
Debug/Profile v25 APKs were validated (`apksigner` pin/package/versionCode,
`zipalign`, `aapt2`). Profile artifact ID `17915456847`
(`graphdesk-12d5a99-profile.apk`, SHA-256
`4e858cf667d3e6df9c840f54ad76511f00655106178c6421d84dbb7454ca4d75`) and Debug
artifact ID `17915627073` are retained until 2027-01-02 13:51 UTC; see
[testing evidence](../testing.md#v25-preparation--batch-14-full-ci-build-artifact-verification-and-signed-profile-apk).
Installation, in-place v24-to-v25 upgrade/data retention and device validation
remain pending (`AND-042`–`AND-062` **Not run**).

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

### AND-PERF-01 — Journal interaction performance baseline and optimization (P0)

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
(`AND-013` historical, shared v17 measurements under `AND-018`). Optimize only evidenced hotspots.
A non-debuggable profileable build variant, checked-in `docs/android/perf-trace.pbtxt`
and minimal owner capture checklist are now in source/guide; [v18 CI
run `50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155)
built and signed the profile APK and passed the JVM suite, but no device trace or
profile result has been captured.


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

**2026-12-31 Olive phase 1 (owner-approved):** The owner approved the [interactive
Android Olive study](https://github.com/azhidev/graphdesk/tree/6227aa2847f006dfdbded6278253ae433bd1ed33/design/android-olive-prototype)
and phased native work. The native candidate is based on the verified Schema 17
keyboard candidate `c055eb2` and uses Olive as the single palette family, not a
new persisted theme mode. Phase 1 maps shared Journal and Material semantic
colors, including distinct light/dark, contrast-aware labels, active fills and
input borders. It preserves graph-scoped System/Light/Dark strings, typography,
48 dp native touch geometry, keyboard/navigation, Core/FFI and storage. Updated
palette assertions and native contrast tests are authored. Candidate CI and
physical device/owner acceptance remain pending at this source checkpoint.

**2026-12-31 phase 1 validation and focused retest:** The [build on
`719a3ee`](https://github.com/azhidev/graphdesk/actions/runs/52973771506)
passed selected Android JVM suites (including WorkspaceContrastTest) and
signed a profile-test APK (artifact 18333842591, APK SHA-256
`3968d3d56fdf30c6163c5e39f1357faa030806f58e1a58381426168fac8e6e16`).
The [disposable emulator run](https://github.com/azhidev/graphdesk/actions/runs/52973771582)
passed six of seven JournalDesignTest cases, including all new palette and
contrast assertions, and all three existing viewport/keyboard regressions.
One inherited geometry assertion expected narrow-mobile root gap 6 dp
while both the pre-Olive baseline and candidate implement 8 dp. The focused
test-only correction retains the actual 8 dp baseline (no production change);
all seven design cases and three keyboard checks require a fresh emulator run.
No APK rebuild is needed for an assertion-only change; production sources remain
identical to the signed candidate. APK CI now selects production, JVM-test or
build-input changes; Android instrumented-test-only edits trigger emulator CI.
Owner review of spacing, layout and physical device acceptance remains open.

**2026-12-31 phase 1 automated gate passed:** The [retest on `6109e27`](https://github.com/azhidev/graphdesk/actions/runs/52976742742) passed all seven JournalDesignTest cases and three individual non-skipped keyboard/viewport regressions (10/10). The [instrumentation artifact](https://github.com/azhidev/graphdesk/actions/runs/52976742742/artifacts/18333864093) contains the four logs and two native 320×640 cold-start screens in light and dark, visually inspected; these show the first-run Local graphs screen, not seeded Journal/Pages or Persian device acceptance. The production files and APK build inputs are unchanged from `719a3ee`, so the earlier signed APK is valid for this palette-only candidate, correctly attributed to that source commit; no duplicate APK rebuild. Owner device acceptance and the remaining screen-specific native design work are open. Phase 2 starts with Journal and Pages in this isolated branch.

Next batches under existing roadmap entries: Journal and Pages (including the
owner's default ordinary-page-only view, opt-in Journal filter, creation-time
descending order); Tasks, Habits and Time; Settings, localization and native
review. Keep each batch independently testable. Do not equate browser study
QA, compile success or emulator checks with device acceptance.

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

### AND-JOURNAL-01 — Writing-first Journal presentation (P1)

**Description:** Journal UX refinements (request C): hide the Related Pages
section completely when there are no related pages, including its container,
heading and spacing; add top spacing between the Journal header and each day
title; correct spacing with sticky date headings; redesign the Journal header
controls as three functional compact controls — **Calendar**, **Filter** and
**Journal Settings** — preserving the approved design language,
Jalali/Gregorian calendar selection, RTL, scroll performance and existing
filter behavior. Preserve access to essential navigation and **Today**, and
keep Undo/Redo reachable without a large permanent toolbar. The Filter control
opens the functional filter menu (`AND-JOURNAL-04`) rather than only toggling a
single completed boolean; Journal Settings opens the compact graph-scoped
settings menu (`AND-JOURNAL-05`). Preserve the existing expandable Related
Pages backlink behavior when non-empty (lazy loading,
grouping/deduplication, page/block opening), existing Today/Calendar actions
and header controls; Settings remains in the drawer (`AND-NAV-01`).

**Status / implementation:** Earlier scope implemented in source: a
session-checked SQL EXISTS probe excludes self-links; full grouped data still
loads on expansion; empty sections emit no container and errors expose retry;
sticky headings own the inset; icon-only controls replaced the previous solid
buttons. Source inspection of the post-v19 header (compiled by v21 CI, not
phone-verified) shows the three compact controls wired in `JournalTools`
(`JournalTasks.kt`) and `JournalScreen` (`WorkspaceContent.kt`):

- **Calendar** opens `JournalDayPicker`, a month calendar with previous/next
  month, localized Gregorian/Jalali dates, day selection and a **Today**
  control (`picker-today`). Tapping a day heading/date card also opens the same
  picker. There is no permanent separate Today button in the Journal header.
- **Filter** opens a `DropdownMenu` with **Show all**, **Task blocks only**,
  **Open tasks only** and **Show completed** (`journal_show_completed`; its
  selected state reflects completed visibility, acting as the Show/Hide
  completed control); choices show selected semantics, the header button shows
  active state, and a filter change clears selection. Filter state is view-only
  (`rememberSaveable` per session) and performs no graph writes.
- **Journal Settings** opens a `DropdownMenu` with **Day-by-day**,
  **Continuous scroll**, **Show Related Pages**, **Show Tracked Time** and
  **Show Scheduled Habits**. Each choice shows selected semantics; scroll mode
  and section settings update `JournalSettings` state immediately and are
  saved through graph-scoped `JournalPreferences` (`preferences.save(graph,
  settings)`). Menu wiring is implemented, but whether settings actually change
  behavior is tracked separately: v21 owner feedback passed close/relaunch
  persistence but failed live scroll-mode switching and sustained Day-by-day
  behavior (`AND-029`), and filter/section behavior still needs phone
  validation.
- **Today** remains reachable in the source through the Calendar picker's
  Today button (and Today+ when browsing older days). **Undo/Redo** remain
  permanent icon `JournalToolButton`s in the app header in `MainActivity.kt`
  beside the graph switcher, outside the customizable Journal tools, enabled
  from active Journal history state. Phone/accessibility/keyboard-open
  verification of their reachability and behavior is still pending.

No phone acceptance evidence for the three header controls as a set has been
recorded; `AND-JOURNAL-01` remains open. Menu wiring is not acceptance of
filter/settings behavior.

**v23 owner feedback / v24 adjustment (recorded 2026-12-23):** Owner reported
`AND-035` two-gesture header reveal passed on v23 (unknown source/APK hash/
device/locale/date), scoped only to that check. The v24 commit adds
first-swipe hide-only behavior when tools are visible at Today
position 0 (full gesture/fling consumed, tools hidden at gesture boundary,
next separate swipe navigates) and animated/cancellable Today+ return with
tools hidden; signed v24 Profile APK passed Full CI run `51383413273`. See
`AND-JOURNAL-05` and `AND-CAPTURE-01`; `AND-041`/`AND-040` remain Not run on
device.

**2026-12-31 Olive phase 2b — native Journal (owner-approved):** On the
isolated Android branch, actual GPT-6.3 Astra refined the date hero typography,
adaptive seasonal art (text takes precedence), subtle hierarchy and priority
glyphs, and capture sheet. The revealed anchor-day toolbar adds localized
previous/next day controls, adaptive narrow/large-text layout and mirrored RTL
arrows; no permanent chrome or replicated heading across history. Navigation
checks the current graph/session, lifecycle, selection, editing/capture/template
pending state and uses existing date-selection behavior. The controls do not
materialize missing Journal days. Preserve previous two-gesture reveal/hide,
Today+ tap and long-press capture, keyboard anchoring, day-by-day/continuous
scroll, calendar independence, task priority, and transient Daily Template.
No FFI, Core, schema, desktop, persisted theme mode or Pages behavior changes.

**Automated validation:** Eight exact Astra files on production
[`445e555`](https://github.com/azhidev/graphdesk/commit/445e55594e0233ff26e62bc6fb8ce340b8f922d5).
The first build exposed four older direct test fixture calls missing day-navigation
parameters. Test-only [`f8c2b8f`](https://github.com/azhidev/graphdesk/commit/f8c2b8fd7590d33bf25c92acf50c2c30a40e2dfb)
updated callers and selected additional EN/FA presentations. [Host CI
52991973294](https://github.com/azhidev/graphdesk/actions/runs/52991973294)
passed 66/66 FFI, 85/85 selected JVM, and signed Profile artifact 18341535936
(APK SHA-256 `ccacb0d9a51e932adbc14a895fab6c9034a8f04e0373c94f7243c60fb8ad61cc`,
ZIP SHA-256 `be7893c476c5a640900a93bbba6d93e0306061777a70584c1e6466c97c4c48db`).
Initial emulator 52991973286 passed 23/27; four inherited tests failed before
history was loaded or asserted the wrong state after the completed filter
toggle. Test-only [`a2403a2`](https://github.com/azhidev/graphdesk/commit/a2403a2aa39f5616bb25dc5d4c8450589a4bd1f7)
loads history through the existing helper and verifies both filter transitions
while retaining input focus. The [retest 52993993695](https://github.com/azhidev/graphdesk/actions/runs/52993993695)
passed all 27 non-skipped instrumented cases (10 Journal boundary/keyboard/
Today+/arrows, 5 presentation including large Persian RTL and English, 8
Journal design, 2 Pages and 2 seeded Journal visual checks). Production sources
are identical to the signed Profile and no redundant APK rebuild was required.
Verified evidence artifact 18342241798 ZIP SHA-256
`937aea8da5c96ea83f33c6811b02eb11de68e9666e68147c7339b63471e33952`
contains eight actual 320×640 seeded native component screenshots with safe-area
wrapper plus logs and two launch shots; inspected. English default Journal shot
captured before sample rows appeared; English revealed and both Persian Journal
shots show actual entries. These are component/fixture screens, not physical
device or full workspace-shell acceptance. All prior physical/manual check
statuses stay open. Signed candidate uses the existing package and may open
the last graph before manual selection; install only on a separate test device
or compatible emulator while migration acceptance is pending. No main merge or
release. Continue Olive Tasks, Habits, Time, and settings under existing entries.

**Dependencies:** `AND-DESIGN-01`; Related Pages data/API in
`WorkspaceRelatedPages.kt`/FFI (add a bounded read only if needed, with tests);
`AND-AUDIT-01` baseline for visual acceptance. Filter/settings are integration
points, not prerequisites for implementing or testing the header. Coordinate header ownership with
`AND-NAV-01` (drawer Settings relocation belongs there).

**Historical v16 revision (2026-12-18):** large filled Calendar/Filters/Today
buttons consumed writing space. The v16 expected compact, unobtrusive header
controls retaining Calendar, Filter, Today navigation and Undo/Redo with no
oversized filled controls; the proposed solution used icon-only controls with
content descriptions, a Today vector, existing touch/tint tokens, 48 dp touch
height, no solid filled button treatment and no new persistence preference.
Validation status then: compiled; device validation pending. The empty Related
Pages and spacing parts remain as previously recorded. The v19 revision below
revises the header control set and is planned.

**v19 revision problem (2026-12-20):** the header must expose three
functional compact controls (Calendar, Filter, Journal Settings) while keeping
Today/navigation and Undo/Redo accessible, without reintroducing a large
permanent toolbar or reducing writing space. The current Filter button only
toggles completed visibility and there is no Journal Settings control.

**v19 revision expected behavior:** a compact, unobtrusive header/control area
shows Calendar, Filter and Journal Settings with localized accessibility names,
48 dp touch targets, clear active/filter state, correct RTL mirroring and
writing-first spacing. Calendar opens date selection; Filter opens the display
filter menu; Journal Settings opens the compact settings menu (scroll mode and
secondary-section visibility). Essential navigation, Today and Undo/Redo
remain reachable with the keyboard open or closed. Jalali/Gregorian selection,
date identity, compact/outline density, keyboard/IME and existing back/refresh
behavior are preserved.

**Files/components:** `WorkspaceContent.kt`, `JournalTasks.kt`,
`WorkspaceRelatedPages.kt`, `JournalDesign.kt`, `MainActivity.kt`,
`WorkspaceCalendar.kt`, `JournalDayPicker.kt`, strings/resources and related
tests; possibly graph-ffi/workspace read if emptiness cannot be determined
safely from existing data.

**Acceptance criteria:**

- When a page/day has no related pages, no Related Pages heading, container or
  surrounding spacing is rendered; when it has backlinks, existing grouped,
  deduplicated, lazy behavior and opening/highlighting still work; errors are
  not silently presented as empty.
- Each day title has the specified top spacing below the Journal header and
  sticky date headings maintain correct spacing/overlap behavior while
  scrolling; no extra gap when sticky.
- The header exposes three functional compact controls — Calendar, Filter and
  Journal Settings — with localized accessibility names, 48 dp touch targets,
  clear active/filter state, correct RTL mirroring and no scroll jank; no large
  permanent toolbar is introduced.
- All three controls remain hidden while browsing history, including on
  past-date anchors, and only appear in Day-by-day or Continuous after a
  deliberate separate downward pull that both starts and ends at position 0.
  A gesture returning to Today/top at position 0 only returns, continued drag
  or fling momentum ending at top stays hidden, scrolling away hides them, and
  reveal/hide transitions do not change content geometry mid-gesture.
- Calendar opens day selection with a reachable Today action; Filter opens the
  functional display-only filter menu (`AND-JOURNAL-04`); Journal Settings
  opens the compact settings menu (`AND-JOURNAL-05`) and its choices are wired
  to the settings/preferences state; Today/navigation and Undo/Redo remain
  accessible without duplicating the actions. Menu wiring alone does not
  establish that settings change behavior.
- Jalali/Gregorian selection, date identity, completed-filter state, compact/
  outline density, keyboard/IME and existing back/refresh behavior are
  preserved; no new persistence preference without approval.

**Required validation:** Focused unit/Compose tests for empty vs non-empty
Related Pages rendering and the three header controls, including callbacks,
accessibility labels, RTL and 48 dp targets; instrumentation on a provisioned
host; device visual/scroll/RTL/calendar checks after `AND-AUDIT-01` baseline,
including Today reachability and Undo/Redo with the keyboard open or closed,
and verification that Filter and Journal Settings choices actually change
display/scroll behavior. Static checks and CI compilation do not establish
native acceptance. The header wiring is implemented and compiled in v21 CI,
but phone acceptance remains pending; the earlier contradictory wording is
resolved as "wired and CI-compiled, not device-verified."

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

**2026-12-31 Olive phase 2a — main Pages (owner-approved):** The isolated
native candidate implements a flat list of actual page identities in stored
creation-time descending order (stable page ID for ties; unavailable timestamps
are explicit and last). Only actual Journal days (`journal_date` present) are
excluded by default; the opt-in filter includes them in the same chronological
list and covers both title and ranked block search. An ordinary date-shaped
title remains visible. Journal day labels and actual created timestamps use the
selected calendar and device zone; ordinary slash paths remain readable.
Explicit New page creation uses existing validated graph/session APIs; catalog
cache rejects late revisions and graph switches. Dedicated read-only FFI
`workspace_page_catalog` uses existing Core `page_timestamps` without changing
Core, storage, schema, existing page/Related Pages ordering, or desktop.
The production ten-file patch was authored by actual GPT-6.3 Astra on Runflare
and transferred byte-for-byte, with tests/harness scoped separately.

**Automated validation:** Production [`d97b235`](https://github.com/azhidev/graphdesk/commit/d97b23520fcc3b23c57cb7ed8f98573c50f704f7)
[emulator run 52983472919](https://github.com/azhidev/graphdesk/actions/runs/52983472919)
passed 12/12: seven Journal design, three viewport/keyboard checks, and two
seeded Pages tests for default/opt-in Journal behavior, ordinary date title,
explicit create and English/LTR/light plus Persian/RTL/dark. The four real
component screenshots and logs are in artifact 18338247077 (ZIP SHA-256
`d6f2cdb05d796d59fb68e215ff846be62cfee9dfbb0a0075f8927b79d19e00a5`).
These screenshots directly host the Pages screen without MainActivity's
safe-area shell, not a full app/physical-device visual acceptance.

The first host CI failed only a fixture trying to set timestamps through
a raw SQLite connection, correctly rejected by the Schema 17 writer fence.
Test-only correction [`49bdf68`](https://github.com/azhidev/graphdesk/commit/49bdf68d2643949fd71fd704ffb3a2064b2c66c0)
uses an independent read-only connection and extends deterministic pure ordering
checks. Production bytes are unchanged from the successful emulator run.
[Host CI 52985208489](https://github.com/azhidev/graphdesk/actions/runs/52985208489)
passed 66/66 FFI and 85/85 selected JVM tests (seven suites), and signed Profile
APK artifact 18337288876: APK SHA-256
`a4bd040da7d10141a0a2d8aa94bc81326745dc25e228e36b8c181fcf1f1506ed`;
ZIP SHA-256 `5713e13c455edf906306a89d4c2deb7c0927e9f32aaff1b0ff8f16426cdb4734`.
Physical-device acceptance of Pages, its full workspace shell and TalkBack
remain open. No production release or main merge. Continue the approved
Journal visual batch separately.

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
direct inline writing. Signed v20's `JournalQuickCapture` offered a small
end-aligned capture-only shortcut when the first visible section was earlier
than Today. Signed v21 reworks that shortcut as **Today+** with two mutually
exclusive, localized accessibility actions: tap returns to today's Journal
without creating a page; long press opens a focused Quick Capture for a Todo in
today's Journal while keeping the current reading position. Existing drafts are
preserved: a clean acknowledged same-day draft can be marked Todo, a
different-day acknowledged draft is parked in recovery, and unresolved drafts
are never silently retargeted. Capture uses the existing draft/recovery flow
and an atomic single-block append+Todo path (`Editor::submit_note_with_todo`,
exposed as FFI `append_journal_block(..., todo)`), saving exactly one intended
block without a separate `set_journal_todo` call. The recovery store (schema
version 3) persists note-vs-Todo intent with each draft; v1/v2 stores migrate
existing pending notes as ordinary notes (`todo=false`), so older drafts remain
readable and never become Todos. Restoring a Todo draft keeps its original
date, text, stable ID and intent. An exact retry confirms or repairs Todo on
the same initial block ID (including a partial legacy append interrupted
before Todo), while a later conflicting task state returns a conflict rather
than overwriting it. Draft cleanup waits for confirmed Todo state and the
controller shows success/clears only after acknowledgment. The sheet keeps the
feed mounted and labels the actual target day using the selected calendar. The
target is fixed when opened; crossing midnight never silently moves text. Only
an acknowledged Add for the submitted UUID shows the receipt and View. Close
preserves a draft without appending a block. `JournalControllerTest`,
`AndroidGraphTest` and `JournalDayBoundaryTest` add Todo intent persistence,
restore/retry, interruption windows, conflict and English/LTR + Persian/RTL
gesture checks; host Rust Core/FFI tests passed for the recovery migration,
atomic append and interruption/reopen behavior. v21 CI compiled the Kotlin
tests and ran the JVM suite; instrumentation was not executed on a device.
`AND-030` remains Not run pending phone acceptance.

**v24 local Today+ change (recorded 2026-12-23):** `JournalQuickCapture`
keeps the same tap/long-press contract, but `JournalScreen.returnToToday()`
now cancels any previous return job, hides tools (`toolsRevealed = false`),
animates Today's Journal back to position 0 (`animateScrollToItem(0)`) when the
anchor is Today, and for a non-Today anchor animates to the top then switches
`selectedDate`/navigation (or switches immediately if already at the top). A
new user gesture cancels the return job through `onUserScrollStart` without
changing the anchor/position, and disposal cancels it. Long-press Todo capture
behavior is unchanged. `JournalDayBoundaryTest` adds a Compose regression for
Today+ returning to position 0 with tools hidden while preserving the
long-press Todo fixture. Rust host tests passed (`graph-core` 146, `graph-ffi`
48) and `git diff --check` passed; Full CI run `51383413273` passed the Android
JVM suite and built/validated signed v24 APKs; device validation for `AND-040`
remains **Not run**.

**Dependencies:** `AND-NAV-01`, `AND-DESIGN-01`, `AND-EDIT-01`; approved hybrid placement.

**Files/components:** `design/journal-prototype/capture-hybrid.html`,
`WorkspaceContent.kt`, `MainActivity.kt`, `JournalBlockEditor.kt`,
`JournalController.kt`, `crates/graph-core/src/editor.rs`,
`crates/graph-core/src/recovery.rs`, `crates/graph-ffi/src/{library,drafts}.rs`,
recovery/preferences as applicable, strings/resources.

**Acceptance criteria:** Approved placement is reachable while browsing earlier
days; Today+ tap returns to today without creating a page, animating to Today
position 0 with header tools hidden and cancelling safely on a new gesture, and
long press opens a focused Todo Quick Capture for today while leaving the
reading position intact, with distinct localized accessibility labels; capture uses existing
journal creation/save/recovery semantics with session/graph guards; no sample/
localStorage state; all date/calendar/RTL/accessibility/performance
requirements preserved.

**Required validation:** Unit/controller and Compose tests for capture, date
targeting, Todo intent, both Today+ gestures and guard behavior;
instrumentation/device checks after decision and on provisioned host. Record
the placement decision in docs before or with the implementation.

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

### AND-PERF-02 — Cold-start and early-session responsiveness (P0)

**Problem:** based on owner use of commit `5290531` on a physical Android
device, the app is noticeably laggy during the initial period of use and becomes
significantly smoother after several minutes. The cause is not confirmed in
this guest; candidates include debug-build/JIT/runtime compilation overhead,
first-use font/vector/painter initialization, serialized first native library
open and startup reads, Compose recomposition during the first menu/journal
loads, memory allocation and GC. `AND-PERF-01` covers steady-state Journal
fling traces, not this cold-start window.

**Expected behavior:** first launch, opening the initial graph, first Journal
paint and the first interaction after launch are responsive; optional reads do
not compete with the first visible frame and first gesture; steady-state
behavior is unchanged. The performance issue is not claimed resolved without
measurement or device validation, and work is not hidden by delayed rendering
or animation.

**Priority:** P0 (highest).

**Dependencies:** `AND-BUILD-01` for a provisioned build and device/trace run;
`AND-PERF-01` diagnostic markers and trace workflow (shared trace labels).

**Proposed solution (implemented now, measurement pending):**

- Add distinct `Trace` sections for startup phases in `AndroidGraph`/`NoteViewModel`
  (`Journal.libraryOpen`, `Journal.state`, `Journal.openGraph`, `Journal.drafts`,
  `Journal.recoveryEdits`, `Journal.blockDrafts`) alongside the existing
  `Journal.prefetch`, `Journal.outline`, `Journal.linkHint`, `Journal.backlinks`,
  `Journal.timeSummary`, `Journal.timeDetails`, so a Perfetto trace separates
  library open, graph activation, startup draft reads, first frame and first
  gesture. Labels never include dates, titles or content.
- Initial four-day history prefetch waits for a ready anchor and idle list with
  laid-out items, then a frame callback. Each visible day's tracked-time summary
  waits for idle and a frame callback. This is not a first-paint or first-gesture
  guarantee: both can queue on the same gate, and subsequent batches do not
  repeat the initial wait. Check immediate reveal, retreat and batch boundaries.
- Keep cold/warm measurement instructions and diagnostic commands (Perfetto
  trace, `FrameTimeline`, debug vs profile build comparison and the
  `cmd package compile` JIT/runtime-compilation check) in a new
  [Android performance evidence guide](performance.md). The guide is a
  measurement procedure only, not a manual acceptance request.
- Do not add caching/workers/dependencies speculatively; optimize further only
  from measured traces.

**2026-12-19 v18 CI update:** The non-debuggable, shell-profileable `profile`
Android build type (same application ID and `versionCode` 18; R8 off pending
keep-rule validation) and `src/profile` manifest `<profileable>` element are
built and signed by the internal workflow using the existing test certificate.
[Run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155) at
`f636c0e` passed debug/profile builds, the JVM suite and signing/alignment
validation for both APKs. Local `:app:assembleProfile` output remains unsigned.
No Perfetto trace or device run occurred in this guest; installation, upgrade and
capture remain open (`AND-022`).

**Acceptance criteria:**

- A recorded cold (first launch after force-stop) and warm trace on the same
  seeded graph/device separates debug overhead from architectural costs and
  shows measured frame timing for first frame, first Journal reveal and first
  scroll; results are compared before/after any optimization.
- Startup trace markers are present without changing data, threading or
  persistence semantics; existing native tests and instrumentation remain valid.
- No regression in graph guards, draft recovery, prefetch/reveal, scroll
  anchors or memory bounds.
- The report states which build variant, device, Android version and source SHA
  produced the evidence; unresolved costs are recorded rather than declared
  fixed.

**Validation status:** Source instrumentation, first-frame prioritization,
profile build harness and trace config are implemented; **measurement/device
validation pending** on a provisioned host and the owner's phone. Immediate
cold scrolling received partial v18 feedback; better history navigation does
not close this task. The installed variant is unknown. The host control was
rerun; no Android performance improvement or cause attribution is claimed.

### AND-JOURNAL-02 — Controlled, slower natural Journal scrolling (P0)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-050` remains **Not run**; the local-validation record below is preserved. The delayed crash investigation remains deferred/unresolved (not reproduced).

**Problem:** Journal flings through history move too aggressively for readable,
predictable browsing; the reader loses context when a single fling skips
several blocks or days.

**Expected behavior:** Journal vertical flings decelerate to a slightly slower,
more controlled stop chosen for readable history browsing, while direct finger
tracking, overscroll/reveal thresholds, sticky date headings, history
prefetch/reveal, block editing, drag-and-drop, normal responsiveness and
accessibility remain unchanged. The damping must not hide rendering or layout
jank (tracked separately in `AND-PERF-01`/`AND-PERF-02`).

**Priority:** P0 (after cold-start performance; both are top priority).

**Dependencies:** `AND-EDIT-01`/`AND-EDIT-02` gesture and scroll stability,
`AND-PERF-01` measurement workflow; no API/schema change.

**Proposed solution:** damp only Journal fling velocity in the existing
`journalHistoryScroll` nested-scroll connection's `onPreFling` (retain a fixed
fraction of the release velocity, currently 0.62); direct drag deltas, the
history prefetch/retreat thresholds and `onPostScroll` behavior are untouched.
Ordinary-page outline lists do not use this connection and keep default fling.
Add a pure helper/constant test so the retained fraction is explicit.

**Acceptance criteria:**

- Same-direction flings in Journal travel a shorter, predictable distance with
  a natural deceleration, verified against default behavior in a recorded
  before/after measurement; no snap-back or dead-stop feel.
- Direct finger tracking, short swipes, history reveal prefetch, sticky
  headings, editing, swipe gestures, drag-and-drop, selection, RTL and
  accessibility are unchanged.
- Damping is applied last (fling only) and does not delay composition or hide
  dropped frames.

**Validation status:** Implemented in source and compiled by v18 CI; **device
feel and before/after measurement pending**. No claim that scrolling is
validated natively. **Superseded by the prepared v23 commit (`versionCode`
23, unbuilt, recorded 2026-12-22):** the fixed `0.62` fling-velocity fraction
was removed in favour of full release-velocity consumption in Day-by-day
(`journalPreFlingConsumed`) and untouched native momentum in Continuous; see
`AND-JOURNAL-05` below and the v23 stabilization record above. The v18 history
is preserved; no phone validation exists for either revision.

**v24 local sustained-scroll preparation (recorded 2026-12-23):** The
owner reported a sustained-scroll crash post-v23 without supplying a device
crash trace, tombstone, logcat, reproduction sequence, build hash or environment.
Source review found no confirmed crash site, so the crash is recorded as **not
reproduced**, not as a proven fix. `JournalDayBoundaryTest` adds sustained-scroll
regression coverage in both Day-by-day and Continuous across short days 0..6, a
tall 24-note day and preloaded history, with alternating fast/slow swipes up and
down checking unique/increasing day order and return to Today. Rust host tests
passed (`graph-core` 146, `graph-ffi` 48) and `git diff --check` passed;
Android compilation/execution and device validation (`AND-037`) remain pending
approval, Full CI and a device.

**Remaining follow-up (recorded 2026-12-24; not implemented then):** Reduce normal
**Continuous** scroll speed by approximately 20% relative to current behavior,
while retaining separate **Day-by-day** behavior (one adjacent day per
deliberate gesture, full Day-by-day release-velocity consumption, day-boundary
restriction and tall-day in-day scrolling) unchanged. Scope is normal
Continuous fling/momentum speed only; direct finger tracking, short swipes,
overscroll/reveal thresholds, sticky headings, editing/IME, drag-and-drop,
selection, history prefetch, live mode switching, RTL and accessibility must
remain intact; avoid a dead-stop or snap-back feel. Priority: P0 (inherits this
task). Status at Batch 1 time: planned follow-up; no implementation or
measurement for this speed change had been made then; existing v24 evidence
does not validate it.
Acceptance criteria for this follow-up: normal Continuous fling/momentum travel
is reduced by approximately 20% versus the current build in a recorded
before/after comparison (with device, build, variant and mode); Day-by-day
behavior/one-day transitions are unchanged; direct tracking, short swipes,
reveal thresholds, editing/IME, drag-and-drop, selection and accessibility have
no regressions. Add a measurable before/after fling comparison and device
checks for both modes; manual check `AND-050` was assigned when implemented in
Batch 2B below.

**Batch 2B local implementation (recorded 2026-12-25; committed on top of
`21e840d`; `versionCode` remains 24; commit local/not pushed; no verified
Android build):** `JournalHistoryScroll.kt` now returns
`Velocity(available.x * 0.2f, available.y * 0.2f)` from
`journalPreFlingConsumed` when `snapToDays == false` (Continuous), so the nested
scroll connection consumes 20% of release velocity while the list retains the
remaining 80% for inertial momentum; Day-by-day still returns the full
`available` velocity, and `onPreScroll`/`onPostScroll` direct-tracking deltas
are unchanged. Tests: pure velocity assertions in `JournalHistoryTest.kt`
(Continuous consumes 20% of both axes, Day-by-day full, zero remains zero) and
an instrumentation comparison in `JournalHistoryScrollTest.kt`
(`continuousFlingConsumesAboutTwentyPercentLessInertiaThanNative`: direct drag
tracking matches native, fast fling carries past direct drag, is below
`0.93 * native` and above `0.55 * native`). Only `git diff --check` was run
locally (passed); Android compilation, JVM/instrumentation tests and device
measurement were **not run**; prior v24 CI `51383413273` covers `e123c16` only.
Manual check `AND-050` is **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-2b-tall-day-scroll-continuous-speed-editing-swipes-and-select-blocks-copy).
The crash investigation deferral below is unchanged.

**Crash investigation deferred (recorded 2026-12-24):** The owner deferred
investigation of the delayed Journal scrolling crash. It remains **unresolved**
and recorded as **not reproduced / no trace supplied** under this task and
`AND-037`; it is not investigated or fixed in the docs consolidation, is not
marked fixed or closed, and must not be claimed fixed without a reproducible
trace/build/environment and validated fix. No new crash task ID is created.

### AND-EDIT-03 — Selection toolbar direct block movement actions (P1)

**Problem:** when one or more blocks are selected, moving them up, down, first
or last requires opening a dropdown in the bottom selection toolbar, adding
steps to a frequent structural action.

**Expected behavior:** with a non-empty selection, the bottom selection toolbar
offers direct Move up, Move down, Move first and Move last actions alongside the
existing indent/outdent/clear actions; invalid directions are disabled in the
current selection context. Nested hierarchies, relative group order, selection
state, undo support and RTL behavior are preserved.

**Priority:** P1.

**Dependencies:** Existing `JournalSiblingOrder`/`JournalSiblingMove`
functionality, `AND-EDIT-01` stable indentation layout; `AND-EDIT-02` drag
preview/selection behavior.

**Proposed solution:** extend `JournalSelectionBar` with four icon buttons
(`journal_up`, `journal_down`, `journal_first`, `journal_last`) driven by the
existing `moves` map from `JournalSiblingOrder`; each click calls the existing
`applyReorder` path, which reuses sibling reordering, save guards, history and
failure handling. Keep the compact Move overflow for layouts/styles without
room for the direct row, keep indent/outdent in that overflow, and wrap with
`FlowRow` so large text never clips. Buttons are at least 44–48 dp touch
height, have localized content descriptions and mirror through the existing
layout direction.

**Acceptance criteria:**

- Single and multi-block selections expose direct up/down/first/last actions;
  each action is enabled only when the existing sibling-order logic permits it
  and disabled when invalid (including non-consecutive/mixed groups).
- Reordering uses the existing controller path: nested hierarchies and relative
  group order, selection state, focus, drag state, undo/redo and RTL mirroring
  remain correct.
- Compact/narrow and large-text layouts keep all actions reachable without
  clipping and without losing indent/outdent.

**Validation status:** Compiled; instrumentation execution and device validation pending.

### AND-APPEAR-01 — Graph-scoped language and theme preferences (P1)

**Problem:** language and theme are stored globally in
`WorkspaceAppearancePreferences`, so every graph shares one appearance and a
change in one graph carries over to others; graph switching cannot restore a
destination graph's own language/theme.

**Expected behavior:** each graph persists its own language (System/English/
Persian) and theme (System/Light/Dark) settings. Switching to another graph
restores that graph's preferences without modifying or carrying over the source
graph's settings; Persian/English UI and RTL/LTR layout direction follow the
active graph; settings survive app restart and rapid graph switching. Existing
installations migrate from the previous global values without losing them, and
both graphs remain isolated under the same safe graph switching guards.

**Priority:** P1.

**Dependencies:** `AND-NAV-01`/`AND-NAV-04` graph switch routing, existing
`WorkspaceAppearancePreferences` and `JournalCompactPreferences` patterns,
M11-N2.1 graph lifecycle; no schema change.

**Proposed solution:** namespace language/theme preference keys by canonical
graph ID (`language:<graphId>`, `theme:<graphId>`) inside the existing private
`workspace_appearance` store, keeping legacy global `language`/`theme` keys as
migration defaults for graphs without an override and for pre-graph UI. Add a
small testable key-value abstraction; `read(graphId)` resolves per-graph value
with legacy fallback, `save(graphId, appearance)` writes only that graph's
keys (and writes the shared calendar as today unless separately decided). The
activity re-reads preferences synchronously whenever the active graph ID
changes, so rapid switching never shows or saves the previous graph's values.
The appearance dialog's existing per-graph hint covers language/theme.

**Acceptance criteria:**

- A/B/A switching restores each graph's language and theme and RTL direction;
  changing B never mutates A's stored values.
- Persian and English, Light/Dark/System, restart persistence, rapid switching,
  drafts/guards and calendar behavior remain correct; migration from legacy
  global values yields predictable defaults and does not overwrite existing
  per-graph keys.
- Unit tests cover per-graph isolation, fallback/migration and null-graph
  behavior; no graph content/ID is logged or exposed in traces.

**Validation status:** Automatically verified by JVM tests for key isolation,
legacy fallback and shared calendar. Device switching and restart pending.

### AND-GESTURE-01 — Direction-aware task swipe convention (P1)

**Problem:** the v15 task swipe uses a fixed physical direction (right = To-do,
left = Done). In Persian/RTL the reading-direction convention should mirror, so
physical right in RTL marks Done and left toggles To-do membership; the current
behavior contradicts the expected RTL experience and the approved revision.

**Expected behavior:**

- English/LTR: long swipe right toggles Todo membership; long swipe left marks
  Done.
- Persian/RTL: long swipe left toggles Todo membership; long swipe right marks
  Done.
- Short swipe indentation/outdentation remains layout-direction aware; swipe
  previews, badges, labels, icons and committed actions all follow the same
  direction convention; empty blocks can still be converted into tasks.

**Priority:** P1.

**Dependencies:** `AND-EDIT-02` swipe routing/cancellation; existing
`JournalSwipeTracker` and `JournalTasks` mapping; `AND-JOURNAL-03` gesture docs.

**Proposed solution:** make `JournalSwipe.taskState(rtl)` direction-aware
(`right != rtl` means To-do, else Done, matching `increasesIndent(rtl)`),
update both swipe-preview and commit call sites to pass the current layout
direction, and keep `swipedStatus` toggle/clear semantics unchanged. Update the
existing unit test to cover both LTR and RTL physical directions.

**Acceptance criteria:**

- Both directions and both layout directions produce the documented preview
  and committed task state; To-do swipe toggles membership on open/completed
  tasks as before; Done swipe still marks Done.
- Indicator icon/side, badge text, armed/preview stage and empty-block
  conversion remain consistent and accessible in both directions.
- Indentation/outdent short swipes remain unchanged and direction-aware.

**Validation status:** Automatically verified for both direction mappings in
JVM tests; device validation pending. Supersedes the v15 fixed physical
direction recorded in the baseline.

### AND-NAV-02 — Stable skeleton loading for navigation destinations (P1)

**Problem:** the first time a destination is opened from the navigation menu
(Pages, Habits, Time Tracking), loading text or a spinner is replaced by
content of a different height, causing visible layout instability; subsequent
visits may re-show loading although content was already loaded.

**Expected behavior:** while a destination's first load is pending, reserve
realistic space with lightweight static skeleton placeholders (no shimmer or
animation) whose dimensions match the eventual content so the transition does
not change heights unexpectedly. When content is already cached/retained, show
it without an unnecessary skeleton. Preloading may happen when the menu opens
(or other non-startup moments) only if it does not harm cold-start performance;
no artificial loading delays. Empty, error and retry states remain explicit and
screen-reader accessible.

**Priority:** P1.

**Dependencies:** `AND-PERF-02` (do not add startup work), `AND-NAV-01`
(destination routing/menu), existing controller caching for Habits/Time.

**Proposed solution:** add a shared lightweight `WorkspaceSkeleton` row group
(static rounded shapes using existing palette tokens, hidden from merging
semantics while the container announces loading) and use it for Pages
(heading/search present; rows at the same 56 dp row height), Habits (rows
inside the list while the first page is null) and Time Tracking (activity rows
while snapshot is null). Cache successfully loaded Pages lists per session in
`NoteViewModel`, primed from the menu-open callback before navigation and
reused on subsequent visits while still refreshing; invalidate on page creation
or session/graph change. Failure still surfaces the existing error/retry UI.

**Acceptance criteria:**

- First open of each destination shows space-reserving placeholders with the
  same list row dimensions; arrival of data does not jump heading/footer/rows.
- Subsequent visits with cached/retained content do not show a skeleton; menu
  prefetch does not delay the menu or first frame.
- No shimmer/looping animation; loading state is announced accessibly; error,
  empty and retry flows and graph/session isolation are preserved.

**Validation status:** Cache JVM tests passed; skeleton instrumentation compiled.
Actual loading stability and cache freshness on device pending.

### AND-NAV-03 — Restrained directional destination transitions (P2)

**Problem:** moving between main navigation destinations switches abruptly
without a spatial relationship to navigation order or layout direction.

**Expected behavior:** main destinations (Journal, Pages, Habits, Time) move
with a restrained, modern horizontal slide that follows navigation order and
mirrors in RTL. Navigating directly between non-adjacent destinations (for
example Journal → Time Tracking) animates only the current and target screens
and never renders intermediate destinations. Screen state, scroll position,
editing drafts, navigation gestures and accessibility are preserved; the
transition adds no unrelated composition or jank.

**Priority:** P2.

**Dependencies:** `AND-NAV-01` destination ownership/state providers,
`AND-NAV-02` stable loading, `AND-PERF-02` for verification that transitions
do not regress first-frame behavior.

**Proposed solution:** represent the active workspace screen as a small sealed
key (`Journal`, `Pages`, `Habits`, `Time`, `Page`, `LegacyNote`) with an
ordinal order and feed it to `AnimatedContent` with a short horizontal
slide-in/slide-out `tween`; direction is forward when the target order is
greater, mirrored for RTL. The animation composes only outgoing and incoming
screens, preserving existing `SaveableStateProvider`s/controllers and page
stack behavior; page opening/closing and graph switches keep their current
non-transition behavior. Keep duration modest (~200–220 ms).

**Acceptance criteria:**

- Forward/backward transitions between adjacent and non-adjacent destinations
  slide in the correct direction and mirror in RTL; only current and target
  destinations compose.
- Journal scroll position/draft/edit state, Pages search/stack, Time route,
  Habits state, navigation gestures and accessibility survive transitions.
- No extra composition for unrelated state changes (typing, timers, refresh),
  and no new dependency.

**Validation status:** JVM direction tests passed. Direct routing, animation
smoothness and rapid navigation need device checks.

### AND-NAV-04 — Graphs inside the navigation menu (P2)

**Problem:** switching graphs from the menu requires leaving the menu and
managing graphs elsewhere; available graphs and the active graph are not
visible directly in the navigation drawer.

**Expected behavior:** the navigation drawer lists available graphs with a
clear active-graph indicator and quick switching, consistent visual hierarchy,
support for long graph lists (scrolling), and no duplicated graph-management
controls. Existing graph switching, busy/draft/session safety guards, graph
creation/close and the graph switcher/dialog remain intact.

**Priority:** P2.

**Dependencies:** `AND-NAV-01` drawer, M11-N2.1 graph guards,
`AND-APPEAR-01` (target graph preferences apply on switch), existing
`GraphSwitcher`/`GraphControls`.

**Proposed solution:** add a graphs section to `ModalDrawerSheet`: heading,
`NavigationDrawerItem`/compact rows for each graph (check/graph icon, name,
selected state and localized active label for the current graph), plus one
entry to open the existing graph management dialog instead of duplicating
create/close controls. Switching uses the same eligibility check and
`model.openGraph` path as the header selector, including graph-busy guards and
exiting edit before switching. The drawer column scrolls so long lists remain
reachable; graph names use existing localized content direction.

**Acceptance criteria:**

- The menu shows all graphs, clearly marks the active graph, and switching
  restores that graph's session/appearance/state; disabled/busy guards block
  unsafe switches.
- Long graph lists scroll; existing graph dialog/create/close and header
  quick-switch remain reachable without duplicate controls.
- RTL, large text, 48 dp targets, accessibility selected/description semantics
  and draft/session safety are preserved.

**Validation status:** Drawer instrumentation compiled; execution and graph
switching on device pending.

### AND-JOURNAL-03 — Journal alignment and visual boundaries (P1)

**Problem:** within a Journal day, Tracked Time and Related Pages use
different horizontal margins, heading styles, icon sizes, spacing and
separators, making the secondary sections visually inconsistent. The v19
requirement broadens this to shared content insets and visual boundaries across
Journal date cards, root blocks, empty writing areas and secondary sections in
both LTR and RTL, while preserving nested indentation. Owner-supplied screenshot
evidence was referenced for this visual alignment item, but no matching
screenshot file was found in the repository; record it as owner-observed
visual evidence only and obtain the artifact/scope if needed for comparison.

**Expected behavior:** date cards, root-level blocks, empty writing areas and
secondary sections share consistent horizontal content insets and visual
boundaries in LTR and RTL at both densities and with large text; nested
indentation remains relative to the shared root boundary and is not flattened.
Secondary sections share aligned horizontal margins, heading typography/icons,
spacing and content hierarchy (using the existing Related Pages presentation as
reference), remain visually secondary to the main Journal content, hide when
empty, and preserve all existing expand, open-page/block, error/retry and
lazy-loading behavior.

**Priority:** P1 for the v19 expanded alignment contract (earlier
secondary-section alignment scope was P2).

**Dependencies:** Existing Related Pages omission behavior, `AND-DESIGN-01`
semantic tokens and current row geometry. `AND-EDIT-01` and `AND-AUDIT-01` are
related visual verification, not blockers; settings visibility is independent. Existing
Tracked Time and Related Pages readers/FFI behavior are unchanged.

**Status / implementation:** Earlier secondary-section alignment was
implemented in source and compiled; device visual validation remains pending.
Root rows now share the date card, blank writing action and details inset,
including matching gesture/drag offsets. Details contribute no extra top
spacing when empty. Device geometry/RTL/large-text validation is pending.

**Proposed solution:** give both sections the same horizontal inset and
vertical padding, 48 dp header touch row with 16 dp icon and `labelMedium`
heading style, matching header/content spacing and icon/text colors, remove
the mismatched trailing divider from Tracked Time, and align expanded detail
content margins and typography with Related Pages rows. Derive the shared inset
from the Journal layout tokens so date cards, root rows, empty writing areas and
secondary sections share one visual boundary without changing nested indent
metrics. Keep empty-section omission and existing interactions unchanged.

**Acceptance criteria:**

- Date cards, root-level blocks, empty writing areas and secondary sections
  align to shared content insets and visual boundaries in LTR and RTL, Outline
  and Compact, light/dark and large text, without horizontal clipping or
  overflow.
- Nested block indentation remains preserved relative to the root boundary;
  alignment changes do not flatten or shift hierarchy steps.
- Non-empty Tracked Time and Related Pages align in left/right margins, heading
  size/weight/color, icon size and row spacing in LTR/RTL and both densities;
  expanded details align with Related Pages content.
- Empty sections render nothing; error/retry, open page/block, visibility
  toggles and tracked detail behavior are unchanged; large text and 48 dp
  targets remain valid.

**Validation status:** Earlier alignment compiled; expanded v19 visual
alignment in both directions remains pending. Compare captured LTR/RTL states
against the owner's evidence if supplied.

### AND-JOURNAL-04 — Functional Journal filter menu (P1)

**Problem:** the current Filter header action only toggles a `hideCompleted`
boolean (`journal_task_filter_hide_completed` / `journal_show_completed`) and
does not provide a functional Journal filter menu. Users need display-only
control over task visibility and filtering of task blocks without modifying
saved content or losing hierarchy/context.

**Expected behavior:** Filter opens a functional menu with at least **Show
all**, **Task blocks only**, **Open/incomplete tasks** and **Show/Hide
completed tasks**, with clear selected/active state and accessible labels. The
menu is display-only: it performs no content writes, no task-status changes,
no deletions or reordering, and does not alter autosave/undo recovery. Preserve
hierarchy and context when blocks are hidden. Document hidden parent/child
behavior explicitly:

- Matching blocks retain their original sibling order and nesting depth; a
  visible child of a hidden parent is not promoted to a root or moved in data.
- If a parent is hidden while a descendant matches, keep the descendant visible
  with sufficient structural/ancestor context (for example via rails/indent or
  a required non-editable ancestor path) and never create phantom editable
  rows; hidden ancestors are omitted unless needed as context.
- If a parent matches while a child is filtered out, the parent remains with
  its existing collapse/disclosure state and the hidden child is omitted from
  display only.
- Existing focused/selected blocks that become hidden are reconciled safely:
  selection of hidden blocks is cleared or restricted to visible blocks as in
  the existing completed filter, no action targets a hidden block, and changing
  the filter does not lose unsaved drafts, IME composition or editing state.
- Completed-task filtering continues to preserve access to open descendants and
  respects the separate Show/Hide completed control.

The core model currently has `todo` and `done` task states (plus priority
metadata, which does not itself make a block a task). "Other task states" must
be considered explicitly before shipping; unknown future states must not be
silently dropped or treated as completed. Filter state is view state; graph
data persistence is not requested for this filter.

**Status / implementation:** Implemented in source, compiled in v21 CI and
wired from the header Filter control: the display-only menu exposes Show all,
Task blocks only, Open tasks only and Show completed (`journal_show_completed`,
whose selected state reflects completed visibility), and a stable
projection with read-only ancestor rows. Focused, transferring and structural
target rows stay mounted until the edit/handoff ends. Selection is cleared on
a filter change; direct drag reorder is disabled under an active projection to
avoid ambiguous drop targets. Unknown non-null states are tasks, not completed.
Show all resets both settings. No graph writes/schema/API changes. Phone
validation of the menu and projection remains pending (`AND-027`); compilation
and wiring do not establish acceptance.

**Dependencies:** Existing menu/row tokens and editor state; header is a UI
integration point, not a projection blocker. Verify draft/IME behavior with
`AND-EDIT-02`. `AND-TEMPLATE-01` is independent and does not block filtering.

**Acceptance criteria:**

- Filter header action opens a functional menu with Show all, Task blocks
  only, Open/incomplete tasks, and Show/Hide completed options; active state
  and option semantics are clear and accessible in English/Persian RTL and
  large text.
- Applying any option writes nothing to the graph: content, task status,
  order, hierarchy, autosave, recovery, undo/redo and graph isolation remain
  unchanged; Show all restores the full display.
- Matching blocks retain order and nesting depth; hidden parent/child behavior
  above is honored and documented; no phantom rows, promotion, duplicates or
  crashes occur.
- Focused/selected hidden blocks are handled safely with no stuck selection or
  hidden-block editing; open descendants remain reachable when completed tasks
  are hidden; drafts and IME composition are not lost.
- No new task state is misclassified; the menu is not persisted as graph data
  without separate approval.

**Required validation:** Unit tests for each filter projection and hidden
parent/child case, selection/focus reconciliation and no-write assertions;
Compose/instrumentation tests for menu options, RTL/large text/accessibility;
device visual check on a disposable graph. Compilation alone does not establish
acceptance.

### AND-JOURNAL-05 — Compact Journal settings, scroll modes and section visibility (P1)

**Problem:** Journal currently has no compact Journal Settings menu or
graph-scoped persistent preferences for scroll mode and secondary-section
visibility. `hideCompleted` is only `rememberSaveable` state, Related Pages and
Tracked Time appear whenever they have data, and the Journal has only the
existing day presentation. Users need control over scroll presentation and
optional secondary sections without adding a large permanent toolbar.

**Expected behavior:** Journal Settings opens a compact menu from the header
with independent controls that persist per graph and survive app restart and
graph switch/return, with safe defaults for missing/corrupt values and no
cross-graph leakage:

- **Scroll mode:** **Day-by-day** and **Continuous** share the same minimum
  viewport-height day layout, with longer days growing naturally. **Day-by-day
  must consistently respect each day boundary across successive already-loaded
  days, not only during the first swipe or history loading.** **Continuous
  scrolls freely across day boundaries.** Switching either way must take effect
  immediately without an app restart. Both modes keep the same day layout and
  preserve the active day/block context, reading position and drafts without
  unwanted jumps or duplicate/skipped days, along with sticky date headings,
  editing and scroll stability. Both directions of the Day-by-day ↔ Continuous
  choice must update and persist per graph.
- **Show Related Pages** (independent visibility control; preserves existing
  lazy load, grouping, open/error/retry behavior and hides the heading/container
  when off or empty).
- **Show Tracked Time** (independent visibility control; preserves existing
  lazy summary/detail behavior and hides the heading/container when off or
  empty).
- **Show habit deadlines / habits scheduled for the displayed day** (independent
  visibility control; see the linked approved read design).

Optional sections remain secondary and must not reduce writing space when
hidden. No schema or FFI change is assumed; if habit visibility or scroll mode
requires new infrastructure, complete the architecture/design review before
implementation.

**Habit schedule/deadline model inspection (read-only, 2026-12-20):**
`crates/graph-core/src/habits/types.rs` defines `HabitDefinition` with
`kind` (Positive/Negative), `schedule: Option<Schedule>`, `archived`,
`native_notifications`, `due_clock` and `negative_timezone`. `Schedule` has an
`anchor` (Unix seconds UTC), `every`, `unit`
(Hours/Days/Weeks/Months/Years), `mode` (Fixed/AfterCompletion) and optional
IANA `timezone`; `schedule.rs` exposes `due_state(schedule, latest_completion,
now)` returning `occurrence`, `next_occurrence` and `due`. Negative habits have
no schedule/due state; archived and reminders/snooze are separate concepts.
There is currently **no Journal habit-deadline integration or Journal read
model** on Android or in the existing Journal UI. Exact presentation — season
of schedule/deadline to show for a displayed civil day, timezone/calendar
conversion (Jalali vs Gregorian), inclusion of positive/negative/archived
habits, due/overdue/completed/snoozed state wording and ordering — must be
specified and reviewed before implementation. Do not fabricate deadline state
client-side, infer a global scan or cold-start work, or assume an integration
exists.

**Status / implementation:** Implemented in signed v21
`5a16319993b27b230e4ee6c71bc5b420c2df3c40` and compiled by CI run
[`50742781577`](https://github.com/azhidev/graphdesk/actions/runs/50742781577).
Source provides graph-scoped preferences and the menu for both scroll modes and
Related Pages/Tracked Time/Scheduled Habits. Both modes keep the same day and
block keys; hidden sections do not run optional queries. Habits default off and
load for visible, idle days with explicit civil date bounds and evaluation
cutoff. See the [approved bounded habit read design](journal-habit-schedule-proposal.md).
The post-v20 source made scroll mode a single symmetric `JournalScrollMode`
preference and menu loop, removed the duplicate Scheduled Habits menu choice,
and unified both modes on the minimum viewport-height day layout. `restrictToDayEnd`
now gates only the existing day-end history-loading boundary; it does not stop
scrolling across already-loaded day rows. Sticky dates, scroll anchors, lazy
history, drafts, selection and the no Previous Days/no loading spinner
behavior are preserved.

**Owner-reported Profile v21 results (recorded 2026-12-21; see
[manual registry](../manual-acceptance.md#android-v21--continuous-scroll-today-and-empty-journal)):**
scroll-mode persistence after close/relaunch **passed**. Live switching in
either direction (Day-by-day ↔ Continuous) had **no noticeable effect**, and
Day-by-day moved day by day only on fresh open before subsequent days scrolled
continuously after the first transition: **failed**. The owner also reported
that a newly created empty Journal opens blank with no visible way to add a
block; that separate bug is tracked in `AND-JOURNAL-08`/`AND-031`. Graph
isolation, section-visibility toggles, shared-layout checks, sticky dates and
other manual subchecks were not reported and remain pending. The added
preference/menu/geometry/boundary regression tests were compiled by v21 CI but
instrumentation was not executed on a device; JVM unit tests ran in CI. Host
Rust Core/FFI tests do not cover this Android-only scroll/preferences behavior.
`AND-JOURNAL-05` and `AND-029` remain open pending the scroll fix and device
retest.

**Scroll fix (recorded 2026-12-22; compiled and packaged in signed v22):** In the v21
source `restrictToDayEnd` only gated day-end history loading, so Day-by-day did
not snap and changing the setting did not change scrolling behavior.
`JournalHistoryScroll.kt` now adds `JournalDaySpan`/`journalDayIndex` and a pure
`journalSnapTargetDay` target resolver, tracks gesture start item, direction and
day-start state, and on fling end requests a snap that waits for scroll idle
then `animateScrollToItem`s the target day start. Short (viewport-fitting) days
advance or retreat exactly one day per gesture in either direction; fast flings
never skip multiple days; tall days keep normal in-day scrolling and snap only
at their edges or when re-entering from a boundary. At the last loaded day a
pending snap waits for asynchronous history append; a new gesture or live mode
switch cancels the pending request. `JournalScreen` now passes
`snapToDays = !settings.continuous` live, day spans from outline section
offsets/sizes, and `OutlineSection.fitsViewport()` derived from measured day
content versus viewport. Continuous leaves the same viewport-height day layout
and natural free scrolling, and both modes preserve section/day keys, sticky
headings, drafts, history prefetch and graph-scoped preferences. Added JVM
`JournalDaySnapTest` for index/target rules and Compose regressions in
`JournalDayBoundaryTest` for multiple already-loaded days, tall-day scrolling,
Continuous free scrolling, live switching both ways with position preservation,
and reopening. Before commit only source review, `git diff --check`, strings
XML parsing and delimiter checks ran locally because this guest has no local
JDK/Gradle/Android SDK/Rust toolchain or device. The code is now committed in
signed v22 `9f867b5`; CI run
[`51024891700`](https://github.com/azhidev/graphdesk/actions/runs/51024891700)
passed the JVM unit suite, compiled the instrumentation APK, and signed and
validated the Profile APK (instrumentation was not executed; phone behavior is
unverified). `AND-JOURNAL-05`/`AND-029` remain open pending the requested v22
phone retest, now **Awaiting feedback** in the
[v22 manual registry](../manual-acceptance.md#android-v22--journal-day-snapping-and-empty-day-start);
the v21 failure evidence above is preserved.

**v23 scroll/header stabilization (prepared in local v23 commit, recorded
2026-12-22):** `JournalHistoryScroll.kt` now consumes the full available
release velocity in Day-by-day so fast swipes cannot fling through multiple
days, leaves Continuous native fling momentum untouched, and resolves
Day-by-day day starts from `firstVisibleItemIndex`/offset checks rather than
the first laid-out item (avoiding pinned-heading ambiguity). Snap requests are
cleared/cancelled on a new gesture, live mode switch or matching request
completion (`try/finally`), preventing delayed jumps after switching modes.
Header tools now start hidden for every anchor, including past dates, and
`onHeaderReveal` is decided only at the post-fling gesture boundary via
`journalHeaderShouldReveal(startedAtTop, endedAtTop, downwardDelta)` captured
in `onPreFling`, so a return gesture or continued drag/fling ending at top
stays hidden while a separate pull-down starting at position 0 reveals all
three controls in both modes; `journalAtDayStart`/`journalAtHome`/tools minimum
height avoid sticky-heading and zero-height-row edge cases. `WorkspaceContent`
wires the callback and stops Today+ from force-revealing tools. Expanded pure
JVM tests (`JournalDaySnapTest`, `JournalHistoryTest`) and Compose tests
(`JournalHistoryScrollTest`, `JournalDayBoundaryTest`) cover fast repeated/
reversed paging, tall-day fast scrolling, both-mode live switching/position
retention/reopen, history appends, two-gesture header reveal, hide-on-away and
continued-drag/fling ending at top. Rust core/FFI tests passed locally on
2026-12-22 (`graph-core` 146, `graph-ffi` 47) and `git diff --check` passed,
but Android Kotlin/Compose/instrumentation tests were not compiled or executed
in this guest (no JDK/Gradle/Android SDK/NDK) and no v23 APK was built; after
owner approval the existing `.github/workflows/android-test-build.yml` job
`build` must compile, test, sign and validate the v23 build. The signed v22
`AND-029` **Awaiting feedback** request and v21 failure history remain scoped to
their builds and unchanged; manual checks `AND-035`/`AND-036` are **Not run**
pending a verified build
([manual registry](../manual-acceptance.md#v23-preparation--scroll-and-header-stabilization)).

**v24 owner feedback, Today+ and first-swipe adjustment (recorded
2026-12-23):** The owner reported **`AND-035` passed on v23** (source/APK hash,
device, locale and date not supplied; unknown), confirming the two-gesture
reveal contract; it is scoped only to that check on v23. `AND-036` and all other
v23 checks remain **Not run**. In the v24 commits:

- **Today+ return:** a short tap cancels any previous return job, hides tools,
  and animates Today's Journal to position 0 (`animateScrollToItem(0)`),
  switching a non-Today anchor after reaching the top (or immediately when
  already at the top); a new user gesture cancels the job without changing
  anchor/position. Long-press Quick Capture for a Todo is unchanged
  (`AND-CAPTURE-01`, `AND-040`).
- **First swipe with visible tools:** `journalHistoryScroll` adds a hide-only
  latch. With tools visible at Today position 0, the first separate swipe toward
  history (`available.y < 0`) sets `hideOnly`, consumes the full pre-scroll and
  pre-fling velocity, keeps list position at 0, and calls `headerReveal(false)`
  in `onPreFling` (the gesture boundary) so all three tools hide without a
  mid-gesture geometry jump; a new separate swipe is required to navigate. The
  v23 separate downward-pull reveal remains unchanged (`AND-041`).
- **Sustained scroll:** no crash trace or confirmed crash site was available;
  `AND-037` records **non-reproduction**, and both-mode sustained-scroll
  regressions were added to `JournalDayBoundaryTest`.

`JournalHistoryScrollTest` and `JournalDayBoundaryTest` cover the hide-only
gesture, next-swipe navigation and Today+ return in both modes. Local Rust tests
on 2026-12-23 passed (`graph-core` 146, `graph-ffi` 48) and `git diff --check`
passed; Full CI run `51383413273` at `e123c16` then passed the Android JVM suite,
compiled instrumentation and built/validated signed v24 Profile/Debug APKs
(after fixing `headerShown()` and `Long` swipe durations in `e1d9a7c`/`e123c16`).
Phone checks (`AND-037`/`AND-040`/`AND-041`) remain **Not run**.

**Dependencies:** Existing lazy feed and graph-scoped preference pattern from
`AND-APPEAR-01`. Header integration, alignment, history and scroll/editing
regression checks are not mutual implementation blockers. The habit section
uses the approved bounded core read and session-scoped FFI, with no migration.

**Acceptance criteria:**

- Journal Settings opens as a compact menu from the header with clear
  localized labels, selected states, 48 dp targets, RTL/large-text support and
  no large permanent toolbar or writing-space loss.
- Scroll mode provides Day-by-day and Continuous over the same minimum
  viewport-height day layout, with longer days growing naturally. Day-by-day
  consistently respects each day boundary across successive already-loaded
  days, not just during the first swipe or history loading; Continuous scrolls
  freely across boundaries. Switching either way takes effect immediately
  without a restart. Both modes keep the same day layout, preserve reading
  position and drafts, and preserve sticky date headings, inline editing/
  keyboard continuity, scroll stability, no duplicate/skipped days and smooth
  history navigation.
- Today+ tap returns smoothly to Today position 0 with tools hidden, switches
  a non-Today anchor after reaching the top and cancels safely on a new user
  gesture; long-press Todo capture still keeps the reading position. With tools
  visible at Today position 0, the first separate swipe toward history hides
  all three tools and consumes the gesture/fling; the next separate swipe
  navigates, in both modes.
- Related Pages, Tracked Time and habit-deadline/habits-scheduled-for-day
  visibility toggles are independent, apply without modifying graph content,
  and hide section headings/containers/spacing when off; empty behavior,
  lazy loading, errors/retry and existing open actions are preserved.
- Preferences persist per graph across restart and graph switch/return with no
  cross-graph leakage; invalid/missing values fall back safely; no schema/FFI
  change without review.
- Habit section is implemented only after its presentation model is defined
  and approved; it uses existing schedule/due semantics with explicit
  evaluation time and timezone handling, does not fabricate state, and adds no
  cold-start/performance regression.

**Required validation:** Unit tests for preference graph isolation,
persistence/serialization and defaults; projection/UI tests for each toggle and
scroll mode; Compose/instrumentation tests for menu interaction, RTL, large
text, sticky headings and scroll anchors; physical-device checks for restart
persistence, graph switching, immediate switching both ways, sustained
Day-by-day boundary behavior across successive already-loaded days, Continuous
free scrolling, shared day layout, preserved reading position/drafts,
editing/IME and performance. Habit presentation requires its own model tests
and device check after design approval. Static checks, CI compilation and
partial persistence results are not enough.

### AND-JOURNAL-06 — Seasonal Journal date-card artwork (P2)

**Problem:** the Journal date card currently uses one vector landscape artwork
(`JournalArtwork.kt`) with a hue-rotation variant for past days; it does not
provide seasonal nature-inspired artwork for Spring, Summer, Autumn and Winter.

**Expected behavior:** provide subtle, readable seasonal nature-inspired
date-card artwork appropriate to the displayed date, for Spring, Summer,
Autumn and Winter, in LTR/RTL, light/dark and both densities. Artwork stays
secondary to date text and writing. Use lightweight local assets (e.g. existing
Compose vector/path approach or approved local static resources), with no
runtime network fetch, no costly animation or frame work, original or licensed
artwork and recorded provenance. Prepare and review a visual proposal before
replacing current artwork. Do not regress cold start, scrolling, Journal
writing-first behavior or date/calendar semantics.

**Status / implementation:** The approved four scenes are integrated as
local Compose vectors with light/dark palettes, RTL mirroring and a separate,
adaptive decoration slot. The [four-season comparison](../../design/journal-prototype/seasonal-artwork.html)
and [design notes and captures](../../design/journal-prototype/SEASONAL_ARTWORK.md)
provide visual evidence from a browser, not native Android. Native contrast,
font scale and cold-start/scroll verification are still open.

**Dependencies:** `AND-DESIGN-01` visual tokens, `AND-AUDIT-01` baseline,
`AND-JOURNAL-01` date-card/header composition, `AND-PERF-02` cold-start and
scroll performance, calendar/locale display (`AND-APPEAR-01` patterns for
graph calendar/language). Season-boundary mapping for Gregorian/Jalali display
and any locale/hemisphere consideration must be specified in the visual
proposal before implementation; no runtime dependency is approved.

**Acceptance criteria:**

- A visual proposal shows all four seasonal themes, light/dark, LTR/RTL and
  date-text readability at Outline/Compact and large text, with asset source/
  license/attribution recorded; owner review occurs before replacing current
  artwork.
- Displayed-date season selection is deterministic under the approved mapping
  (including Jalali/Gregorian display) and never changes stored dates or
  calendar behavior.
- Artwork is subtle and readable over text/cards, uses local lightweight assets
  with no runtime network, no expensive animation and no excessive draw/layout/
  allocation cost; cold start and scroll performance do not regress.
- Existing date-card tap-to-pick-calendar, heading semantics, RTL mirroring,
  contrast and accessibility are preserved; artwork does not add meaning
  required to understand the date.

**Required validation:** Static/asset provenance and size review plus visual
comparison captures; Compose/instrumentation tests for contrast/date state and
no network/asset fallback; cold-start/scroll measurement or trace comparison
against baseline on a provisioned device. Proposal review precedes code.

### AND-JOURNAL-07 — Natural history reveal without Previous Days (P1)

**Problem:** the Journal currently renders a visible **Previous days** button
and label (`journal_previous_days` in `JournalHistoryControls` in
`WorkspaceContent.kt`) in day footer and empty-Today paths. The v19 requirement
removes that visible control entirely and relies on natural scrolling history.

**Expected behavior:** remove the visible Previous Days button and label
completely. Earlier days are revealed naturally by scrolling to the end of the
available feed with silent prefetch/lazy loading; no unnecessary loading
placeholders/skeletons are shown. Preserve newest-to-oldest chronology, scroll
position/stability, no duplicate or skipped days, calendar navigation,
accessible history navigation, and both Day-by-day and Continuous scroll modes
(`AND-JOURNAL-05`). Do not expose all history at startup if that harms
performance; keep prefetch/lazy retrieval bounded and consistent with
`AND-PERF-02`/`AND-JOURNAL-02`.

**Status / implementation:** Local source removes both visible Previous Days
paths. A scroll toward the tail appends from the bounded prefetch buffer;
an accessibility custom action can also reveal a day. Errors still offer
retry and the end-of-history message appears only when exhausted.

**Dependencies:** Existing `JournalHistory`/`JournalDayPicker` and session-scoped
reads. Verify with both scroll modes and filters, and include in scroll/performance
and focus regression checks; none is a prerequisite to removing the visible control.

**Acceptance criteria:**

- No visible Previous Days button, label or text remains in the Journal,
  including empty Today and error/loading paths; no equivalent large permanent
  control is introduced.
- Continued scrolling toward history reveals earlier days naturally with
  silent prefetch/lazy loading; no unnecessary loading placeholders/skeletons
  appear when data is ready or while scrolling normally.
- Chronology is newest-to-oldest with no duplicate, skipped, out-of-order or
  unexpectedly empty days; calendar can open any date; returning to Today and
  history navigation preserve scroll position and content.
- Accessible history navigation remains available via meaningful semantics,
  calendar/keyboard/screen-reader reachable actions and revealed headings
  without relying only on an invisible gesture; both scroll modes work.
- Startup does not eagerly materialize all history; prefetched/loaded days
  remain bounded and preserve session/graph guards and cold-start/scroll
  performance.

**Required validation:** Unit tests for reveal/prefetch pagination, ordering,
duplicate/skip prevention, error/retry and accessibility actions; Compose/
instrumentation tests for scroll-driven reveal and absence of placeholder
banners/buttons; device checks for scroll position, TalkBack/keyboard, both
scroll modes, calendar navigation and cold-start/performance comparison.

### AND-SELECT-01 — Selection-only block highlighting (P1)

**Problem:** current row highlighting in `WorkspaceContent.kt` applies
backgrounds to more than explicit selection: `lifting`/selected, search-result
`highlightedBlock`, held/menu rows, the editing-focused row
(`activeEditRow`) and the `firstPrompt` empty-block prompt all receive
background fills.

**Expected behavior:** selection background appears only for explicitly
selected blocks. Empty blocks, unfocused blocks, resting blocks and blocks
merely being edited must not show a selection background. Distinguish logical
selection from text-editing focus: entering editing does not select a block,
and focus changes do not create selection/background state. Preserve
search-result navigation feedback, error states, selection actions, drag
behavior, RTL/LTR, accessibility semantics and `selected` announcements.

**Status / implementation:** Explicit selection is the only persistent row
fill. Search navigation uses a timed outline instead; drop-target feedback
remains separate from selection. Device contrast and semantics checks pending.

**Dependencies:** `AND-EDIT-03` (selection toolbar/actions), `AND-EDIT-01`
(row geometry), `AND-SEARCH-01` (search-result navigation), `AND-DESIGN-01`
(theme/contrast tokens), `AND-EDIT-02` (focus/keyboard behavior),
placeholder cleanup is independently deliverable. No schema/data change is
required. Accessibility and TalkBack semantics remain existing app
conventions.

**Acceptance criteria:**

- Only blocks in logical selection show a selection background (including
  drag preview for selected blocks); selected state remains clear in light/dark
  and LTR/RTL with sufficient contrast.
- Empty blocks, resting/unfocused blocks, blocks with focus only, held/menu
  rows and the first-prompt/ready row do not receive selection background
  fills; editing focus is visually carried by the caret/text editor without a
  persistent row selection fill.
- Logical selection and text-editing focus are separable: tapping to edit or
  changing focus does not select a block; explicit selection still shows the
  selection bar and supports existing actions/drag/undo.
- Search-result navigation destination feedback and error/retry states remain
  visible and accessible without masquerading as selection or leaving stale
  highlights; Block selection semantics (`selected`) match explicit selection
  only.
- Existing accessibility labels/actions, TalkBack, large text and RTL mirroring
  are preserved; no data or persistence change.

**Required validation:** Compose/unit tests for highlight selection across
resting, focused/editing, selected, multi-selected, blurred, empty, held/menu
and search-highlight states; screenshot/token contrast checks; TalkBack/
accessibility and device RTL/large-text checks on a provisioned device.

### AND-PLACEHOLDER-01 — Empty writing placeholder policy (P1)

**Problem:** current Journal code renders placeholders for empty unfocused
blocks and empty writing areas: `JournalTextBox` passes
`placeholder = true`/`journal_write_note`, and `JournalReadingText` /
`JournalReadyLine` display `journal_first_note` / `journal_capture` labels;
the `firstPrompt` path also adds a background highlight. These persistent
prompts compete with the writing-first surface.

**Expected behavior:** remove persistent placeholders from empty unfocused
Journal blocks and empty writing areas. Allow only a temporary, subtle
placeholder when a **new empty block actively receives editing focus** and
before typing; hide it as soon as text/composition begins or editing focus
leaves. Preserve immediate writability (one tap to write), keyboard/IME
behavior, caret/focus handoff, accessibility names/actions, blank-background
tap exit, and existing draft/recovery behavior. Empty blocks/writing areas
remain discoverable and operable without persistent visible prompt text.

**Status / implementation:** Journal's empty insertion row is blank but
tappable and accessibility-labelled; an existing empty row remains editable.
The field prompt is limited to focused, not-yet-typed empty input and is hidden
during IME composition, retirement or focus loss. Device checks pending.

**Dependencies:** `AND-EDIT-01`/`AND-EDIT-02` (editing frame/focus/keyboard),
`AND-DESIGN-01` typography/color tokens. No dependency on selection, header or
secondary-section presentation.
Existing draft recovery and accessibility conventions.

**Acceptance criteria:**

- Empty unfocused Journal blocks and empty writing areas show no persistent
  placeholder text, icon or selection-like background; existing empty blocks
  remain immediately tappable/editable with one tap and no layout jump.
- A temporary subtle placeholder appears only when an empty block newly receives
  active editing focus before typing; it disappears on first character, IME
  composition, focus loss or block removal, and does not re-appear as a
  persistent prompt after blur.
- Immediate writability, keyboard/IME continuity, caret placement, Enter
  insertion, empty-block Backspace, autosave/drafts, undo/redo and blank
  background tap exit are preserved; no duplicate placeholder or ghost text.
- Accessibility names/hints for empty blocks and writing areas remain available
  to TalkBack/screen readers without relying on persistent visible text;
  localized strings adapt to English/Persian/RTL, large text and dark/light
  contrast.
- Geometry and scroll layout remain stable when placeholders appear/disappear;
  no scroll jumps or cold-start/scroll regressions.

**Required validation:** Compose/unit tests for placeholder visibility state
(empty/unfocused, focused-before-typing, typing/composition, blur, selection),
immediate tap-to-edit and accessibility semantics; instrumentation/device
checks with soft keyboard, physical keyboard, Persian IME, RTL and large text;
verify no layout shift or performance regression.

### AND-JOURNAL-08 — Empty Journal first-block affordance (P1, implemented in v22; usable-bullet follow-up implemented locally in Batch 2A; device validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-048` remains **Not run**; the local-validation record below is preserved.

**Problem:** On owner-reported Profile v21
(`5a16319993b27b230e4ee6c71bc5b420c2df3c40`, code 21), a newly created empty
Journal first opens blank and offers no visible way to add a block. Source
inspection shows the empty Journal renders `JournalReadyLine` with
`showLabel = !journalHeading`; for Journal days (`journalHeading == true`) the
label is suppressed, leaving only a blank, content-described tappable row
without a visible starter row or Add button. This blocks the primary writing
flow for a new/empty graph and empty days.

**Expected behavior:** When an empty Journal day is displayed, show an empty
starter row with a visible, accessible **Add** button alongside it (or an
equivalent inline affordance) that clearly indicates where to begin writing.
Activating Add/starter must start editing the first block for the displayed
date, with keyboard/IME/focus continuity matching normal editing. Merely
opening or viewing the empty Journal must **not** persist a blank block; no
block is created until the user starts writing, and saving the first block
creates exactly one block with the typed content. Preserve English/Persian
localization, RTL, large text/TalkBack accessibility, 48 dp touch targets,
graph/session isolation, drafts/recovery and existing `AND-PLACEHOLDER-01`
empty-block behavior (this starter affordance is an explicit first-block
control, not a persistent placeholder inside an existing unfocused block). Do
not regress normal empty-day tap-to-write or create duplicate blank blocks.

**Status / implementation:** Recorded from owner-reported Profile v21 results
(2026-12-21) as an open bug; manual acceptance case `AND-031` was added in the
[manual registry](../manual-acceptance.md#android-v21--continuous-scroll-today-and-empty-journal).
The fix is now **implemented and CI-compiled in signed v22** (`9f867b5`),
without Rust/FFI or schema changes: it uses the existing first-write flow and
defers persistence until the first nonblank save.

- `WorkspaceContent.kt`: creates the Journal binding once a day's read returns
  `Ok` (including an uncreated day with `Ok(null)`), computes `emptyDay` only for
  a loaded `Ok` day with no stored blocks (so loading, errors and filter-hidden
  populated days are not treated as empty), and shows a visible localized
  `journal_add_block` label ("Add block" / Persian "افزودن بلاک") on the
  existing 48 dp `JournalReadyLine` button with button role and content
  description. Tapping Add on an empty day starts the in-memory first block.
  Pending controller block IDs are surfaced as synthetic rows and pinned in
  `journalProject`; stored outlines and graph isolation stay unchanged.
- `JournalBlockEditor.kt`: adds `JournalBlockEdit.newBlock`,
  `startFirstBlock`, `pendingBlockIds`, and a deferred `createJournalBlock`
  repository call. A blank/whitespace first block settles in memory and is
  discarded on exit/cancel with no persistence. Nonblank text is created once
  through the new call; failures remain retryable/discardable in memory with
  the same ID/content; successful creation reconciles with the outline and
  saves newer text typed during the request. Structure and history actions are
  guarded while a pending first block exists, and pending nonblank text counts
  as a graph change.
- `AndroidGraph.kt`: `createJournalBlock` rejects blank content as Invalid,
  appends through the existing native `appendJournalBlock` (idempotent on
  exact retry), and returns the created page ID plus block snapshot; missing
  outline/block maps to NotFound.
- `JournalEditControls.kt` and `JournalBlockMenu`: disable structure/history
  actions while the edit is a pending new block.
- Strings/resources: English and Persian `journal_add_block` labels.
- Regressions added: controller tests in `JournalBlockEditorTest.kt`
  (`FakeRepository.createJournalBlock`) for blank cancellation/no persistence,
  single creation plus outline reconciliation, pending graph-change and
  structure/history guards, failure retry with the same ID/content, discard
  then fresh ID, and newer text typed during creation. Compose tests in
  `JournalDayBoundaryTest.kt` cover a Persian/RTL uncreated day opened from the
  calendar, an English existing zero-block day (`ensureWorkspaceJournal`), and
  a filter-hidden populated day. `AndroidGraphTest.kt` covers native
  `createJournalBlock` on uncreated and existing zero-block days, blank
  rejection and idempotent retry. `JournalDayBoundaryTest.withJournal` now
  enters the journal editing/recovery state and waits for readiness like the
  app.

**Validation record (v22, 2026-12-22):** Before commit, static review of the
changed Kotlin/Compose/FFI call paths and `git diff --check` passed (no output);
both `strings.xml` resources parsed as valid XML with no duplicate string
names. This guest has no local JDK/Gradle/Android SDK/Rust toolchain or device,
so local compilation/execution and APK inspection were unavailable. Signed v22
`9f867b5` was compiled, tested and packaged by CI run
[`51024891700`](https://github.com/azhidev/graphdesk/actions/runs/51024891700):
the JVM unit suite passed, debug/profile/instrumentation compilation succeeded,
and the signed Profile APK was validated (`graphdesk-9f867b5-profile.apk`,
SHA-256 `1a251485d592ec98037743455533d29742762dd9202adb1301f5893f67aa22ad`);
instrumentation tests did not execute. `AND-031` remains open pending device
retest, now **Awaiting feedback** in the
[v22 manual registry](../manual-acceptance.md#android-v22--journal-day-snapping-and-empty-day-start);
the v21 owner-reported failure remains recorded as history.

**v24 local blank-Enter revision (recorded 2026-12-23):** Explicit Enter
on a memory-only blank first block now calls `startJournalLine` with the stable
pending ID, materializes/retains that empty block, inserts exactly one focused
empty sibling after it (`INSERT_AFTER`) and clears pending state; opening or
leaving an untouched empty Journal still persists nothing and whitespace-only
Enter remains a no-op. Duplicate callbacks are rejected, start failure retains
a retryable problem without inserting, and insert failure keeps the materialized
block plus a retryable problem. Rust/JVM/Compose regressions were added and
local Rust tests passed (`graph-core` 146, `graph-ffi` 48); Full CI run
`51383413273` passed the Android JVM suite, compiled instrumentation and
built/validated signed v24 APKs; device `AND-038` remains **Not run**. The v22
Add affordance/history above is preserved.

**Remaining usable-bullet follow-up (recorded 2026-12-24; not implemented in
Batch 1; implemented locally in Batch 2A below):** On an empty day / first
creation, show at least one **usable bullet** (a visible, immediately writable
block row, not merely a blank tappable area or a label-only affordance). This
extends the existing starter affordance/blank-Enter behavior without permitting
persisted blank blocks: opening or viewing still persists nothing, and
activation/typing uses existing deferred first-block creation semantics;
explicit blank Enter keeps the v24 materialize-plus-one-focused-sibling
behavior (`AND-038`). Scope includes empty newly created days and existing
zero-block dates in English/Persian/RTL, large text/TalkBack, 48 dp targets,
both scroll modes and graph isolation; no duplicate blank rows or layout jump
when the bullet converts to editing. Priority: P1 (inherited from
`AND-JOURNAL-08`). Original Batch 1 status was planned/pending with no
implementation; `AND-031` remains scoped to the v22 Add retest.

**Batch 2A local implementation (recorded 2026-12-24; committed on top of
`a66947a`; `versionCode` remains 24; commit local/not pushed; no verified
Android build):** `JournalReadyLine(firstBlock = true)` now renders a synthetic
normal-looking empty bullet row for an empty Journal day: the existing
`JournalOutlineRowFrame` layout with a root `JournalBulletDot` tagged
`journal-empty-day-bullet:<date>` and empty weighted `JournalReadingText`. It
keeps the existing `journal-write-area:<date>` tag/semantics and localized
`journal_capture` content description; tapping the bullet/text/row invokes the
existing deferred `startFirstBlock` flow so the keyboard opens immediately
without persisting a blank page or block. First meaningful input persists once;
leaving without writing persists nothing; explicit blank Enter retains the v24
materialize-plus-one-focused-sibling revision (`AND-038`), and legacy
non-first-block ready rows are unchanged. Existing empty-day Compose tests were
updated for the synthetic bullet/tag semantics and firstBlock helpers; local
Rust tests passed (`graph-core` 148/148, `graph-ffi` 51/51) and
`git diff --check` passed; Android Kotlin/Compose compile, JVM/instrumentation
tests and device checks were **not run** on this guest (no JDK/Gradle/SDK/device).
Manual check `AND-048` is **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-2a-todo-removal-toolbar-stability-and-empty-day-bullet);
prior v24 CI `51383413273` validates `e123c16` only.

**Dependencies:** `AND-PLACEHOLDER-01` (empty writing placeholder policy — keep
this explicit Add control consistent with that policy), `AND-EDIT-02`
(focus/keyboard continuity), `AND-JOURNAL-05` (shared day layout),
`AND-TEMPLATE-01` (future templates must not conflict with first-block
creation). No schema/FFI change expected.

**Files/components:** `WorkspaceContent.kt` (`JournalReadyLine`,
`outlineSection`, `JournalBlockMenu`), `JournalEditControls.kt`,
`JournalBlockEditor.kt` (deferred first block; `JournalController.kt`
first-write/draft behavior preserved), `AndroidGraph.kt` (`createJournalBlock`),
strings/resources and unit/Compose/instrumentation tests
(`JournalBlockEditorTest.kt`, `JournalDayBoundaryTest.kt`,
`AndroidGraphTest.kt`).

**Acceptance criteria:**

- A newly created empty Journal (and any displayed empty day) shows a visible,
  accessible Add/starter affordance alongside an empty starter row or
  equivalent inline affordance; it is labeled/localized in English and
  Persian, RTL-mirrored, readable at large text and meets 48 dp touch targets.
- Activating Add/starter opens editing for the first block for the displayed
  date and preserves focus/keyboard behavior; typing then saving creates
  exactly one block with the entered text.
- Merely opening, scrolling through, or leaving an untouched empty Journal
  creates no block and persists no blank block; reopening remains empty until
  the user saves content. Repeated activation/retry does not create duplicates
  or lose drafts. Reconciliation: explicit Enter on the memory-only blank first
  block is the v24 revision (`AND-038`) — it materializes that empty block and
  focuses exactly one new empty sibling, while whitespace-only Enter remains a
  no-op.
- Existing empty-block editing, `AND-PLACEHOLDER-01` behavior, Related
  Pages/Tracked Time/habit secondary sections, calendar/date identity, RTL,
  dark/light and graph isolation remain intact.

**Required validation:** Compose/unit tests for an empty newly created Journal
showing the visible/accessible Add starter affordance, starting first-block
editing without immediate persistence, saving one block, and no blank block
after open/close; English/Persian RTL, large text and TalkBack semantics;
instrumentation on a provisioned host; phone check via `AND-031` starting from
a newly created empty graph/Journal through saving and reopening the first
block. Also validate the usable-bullet follow-up: at least one immediately
writable visible bullet/row on an empty day/first creation, no persisted blank
block on open, no layout jump on focus, keyboard/IME continuity and both scroll
modes. Manual check `AND-048` is **Not run** (no verified build containing
Batch 2A). Static inspection and CI compilation do not establish acceptance.

### AND-JOURNAL-09 — Journal Enter block creation, split and insert-before (P1, local implementation; validation pending)

**Problem (owner-reported after signed v22):** Three Journal Enter failures were
reported: (1) pressing Enter while editing the first block of a newly opened
empty Journal did not create and focus the next block; (2) rapid Enter/block
creation caused crashes, duplicate blocks or lost text; and (3) pressing Enter
with a collapsed cursor at offset 0 of a non-empty block did not insert a new
empty block before the original. Device model, Android version, APK
variant/hash, locale, keyboard and exact test date were not supplied and remain
unknown. The scroll-mode issue (`AND-JOURNAL-05`/`AND-029`) is separate and is
not part of this task.

**Expected behavior:** Enter creates/focuses the next block in every supported
Journal context: on a pending first block of an empty Journal, Enter settles
first-block creation (persisting only nonblank text) before splitting/creating
the next block; rapid Enter/block creation never crashes, duplicates blocks or
loses text; and Enter on a non-empty block with a collapsed selection at offset
0 inserts a new empty block immediately before the original with focus in the
new block, preserving the original's text, hierarchy, children and metadata.
Normal middle/end split and selection split behavior, LTR/RTL caret placement
and English/Persian directionality must remain intact.

**v24 revision (local commit, recorded 2026-12-23; `AND-038`):** Explicit Enter
on the memory-only blank first block of an empty Journal now materializes and
retains that empty block, then inserts exactly one focused empty sibling after
it and clears pending state. Merely opening the empty Journal still persists no
block, and whitespace-only input still creates/structures nothing. Start failure
retains the stable pending ID and a retryable problem without inserting; insert
failure publishes the materialized block and a retryable problem; duplicate
Enter callbacks are rejected while the structure target/entering guard is set.
This supersedes the earlier blank-first-block no-op for explicit Enter; the v23
history below is preserved.

**Implementation (prepared in local v23 commit):**

- `crates/graph-core/src/editor.rs`: added `EditAction::InsertBefore { id }`,
  inserting an empty sibling immediately before the original with the same
  parent and returning focus to it; original content, children, references and
  timestamps are preserved; undo/redo supported through the existing history.
- `crates/graph-ffi/src/workspace.rs` and `library.rs`: added
  `JournalBlockAction::InsertBefore` and exported `split_journal_block(
  session, date, block_id, start, end)` using UTF-16 offsets for
  `EditAction::Split`, returning the outline and focus ID.
- `apps/android/.../AndroidGraph.kt`: added
  `JournalEditRepository.splitJournalBlock`, rejecting negative or reversed
  offsets as `GraphException.Invalid` and calling the generated native split
  with `UInt` offsets.
- `apps/android/.../JournalBlockEditor.kt`: `enterBlock` reads live edit value
  and selection; blank pending first block is a no-op; non-empty collapsed
  offset 0 requests `INSERT_BEFORE`; empty text requests `INSERT_AFTER`;
  otherwise calls native UTF-16 split; Enter uses `focusAtStart` so split
  suffix/new block caret starts at zero. First-block creation is allowed only
  for nonblank Enter, waits for the working save to settle, and rejects failures
  before structure. Added `enteringId` synchronous guard preventing overlapping
  Enter/structure, cleared on success/failure; `applyStructure` reconciles
  surviving clean page edits from the returned outline, preserves dirty/pending/
  discarded/composition/new-block edits, avoids unsafe focus lookup and clears
  stale field ownership.
- `apps/android/.../JournalEditControls.kt`: separate `canEnter` (allows a
  nonblank pending new block) from `canStructure`; Enter calls the controller;
  safe focus request retried on frame with bounded attempts and
  `IllegalStateException` handling.
- `WorkspaceContent.kt` was unchanged for the Enter task beyond existing
  handoff integration (the same v23 commit separately edits it for post-v22
  scroll/header stabilization); the Enter changes add no schema or
  application-ID change. The combined v23 preparation commit bumps
  `versionCode` from 22 to 23 with application ID `org.graphdesk.android` and
  signing configuration unchanged.

**v24 implementation (local commit, recorded 2026-12-23):**

- `JournalBlockEditor.kt`: `enterBlankFirstBlock` starts the stable pending ID
  via `startJournalLine`, materializes the returned empty block (clears
  `newBlock`/pending state, updates base/revision and history flags), and then
  requests `INSERT_AFTER`; `applyStructure` now returns the updated edit state
  and carries a retryable `structureProblem` on insert failure, while
  stale callbacks/guards reject duplicates and late input. `JournalEditControls.kt`
  and `WorkspaceContent.kt` unify transfer pinning (`JournalInputHandoff`,
  `transferOutgoing`/`pinTransfer`) for Enter/split/insert-before/removal and
  keep `readOnly` limited to conflict/discarding so IME continuity is preserved.
- Continuity across split/insert-before/blank-Enter and Persian RTL remains
  covered; the explicit blank-Enter behavior, retry/duplicate guards and
  materialized-plus-problem state are regression-covered in Rust, JVM and
  Compose tests.

**Tests added:** `crates/graph-core/src/editor/tests.rs`
(`insert_before_creates_empty_sibling_and_preserves_original` incl. root/nested
order, missing ID, metadata/children/references/timestamps, undo/redo);
`crates/graph-ffi/src/library/tests.rs`
(`journal_split_uses_utf16_offsets_preserves_metadata_links_and_history` incl.
invalid offsets, UTF-16 split, inline link span, undo/redo, RTL; plus
`journal_insert_before_places_empty_sibling_before_original_at_root_and_nested`);
`apps/android/app/src/test/.../JournalBlockEditorTest.kt` (pending first-block
create+split+caret, blank/whitespace no-op and create failure retaining
problem, offset-0 `INSERT_BEFORE` LTR/RTL, empty `INSERT_AFTER`, selection
split preserving pending sibling save, rapid Enter/late field callbacks
rejected); `AndroidGraphTest.kt` (bridge UTF-16 split/insert-before/invalid
offsets/RTL); `JournalDayBoundaryTest.kt` (empty-day first-block Enter creates/
focuses next block in LTR and RTL; offset-0 insert-before in LTR and RTL).

**v24 tests added/updated (local commit, recorded 2026-12-23):**
`crates/graph-ffi/src/library/tests.rs`
(`blank_journal_entry_materializes_empty_block_then_inserts_one_focused_sibling`,
covering idempotent start, one focused sibling, duplicate start rejection,
undo/redo); `JournalBlockEditorTest.kt` (blank first-block Enter persists the
empty block and creates one focused sibling, duplicate callback rejection,
start-failure retry with stable ID, insert-failure materialized block + problem
and retry insert); `JournalDayBoundaryTest.kt` (blank first-block Enter in LTR
and RTL, sustained scrolling, Today+ and first-swipe tools); and
`JournalRemovalFocusTest.kt` (real-IME harness for Backspace, Enter split,
offset-0 insert-before and blank first-block Enter, LTR/Persian RTL, plus
explicit selection/input idle setup fixes before Enter).

**Validation record (v23 preparation commit, 2026-12-22):** Rust host tests
passed locally with Rust 1.99.1:
`CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`
reported `graph-core` 146 passed, 0 failed and `graph-ffi` 47 passed, 0
failed, including the new Enter/InsertBefore/UTF-16 split tests. `git
diff --check` passed (no output) and source/diff review plus naive delimiter
balance checks were performed. This guest has no local JDK/Gradle/Android
SDK/NDK or device, so Android Kotlin/Compose compilation and JVM/instrumentation
tests were not compiled or executed and no v23 APK was built. The Android CI
workflow does not run Rust core/FFI tests; after owner approval the existing
`.github/workflows/android-test-build.yml` job `build` must compile/run the JVM
suite, compile instrumentation, sign Debug/Profile and validate package,
versionCode and signer. Manual checks `AND-032`–`AND-034` remain **Not run**;
no verified v23 build/retest request exists yet. The same v23 preparation
commit additionally contains the separate post-v22 scroll/header stabilization
changes in `JournalHistoryScroll.kt`, `WorkspaceContent.kt` and scroll/header
tests (see `AND-JOURNAL-05` and `AND-035`/`AND-036` **Not run**); those do not
alter this task's Enter scope. The v22 `AND-029`/`AND-031` **Awaiting
feedback** status and v21 failure history are unchanged.

**v24 validation record (pushed v24 commits and CI fixes, recorded
2026-12-23):** Rust host tests
were rerun after the v24 Enter/IME/documentation changes with Rust 1.99.1:
`PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`
reported `graph-core` **146 passed, 0 failed** and `graph-ffi` **48 passed, 0
failed** (including the new blank-Enter materialization/sibling test); `git
diff --check` passed. This guest still has no JDK/Gradle/Android SDK/NDK or
device, so local Android checks were unavailable; Full CI run `51383413273` at
`e123c16` passed the Android JVM suite, compiled instrumentation and
built/validated signed v24 Profile/Debug APKs (fixes `e1d9a7c`/`e123c16` follow
`02a2517`/`b3627d1`). `AND-038` and `AND-039` remain **Not run** on device. The
owner's v23 `AND-035` pass is separate and does not validate these Enter/IME
changes.

**Dependencies:** `AND-JOURNAL-08` (deferred first-block creation),
`AND-EDIT-02` (focus/keyboard continuity), `AND-HIST-01` (undo/redo).
`AND-JOURNAL-05`/`AND-029` scroll-mode acceptance remains separate; the same
v23 preparation commit separately carries its post-v22 scroll/header
stabilization.

**Files/components:** `crates/graph-core/src/editor.rs` and tests,
`crates/graph-ffi/src/workspace.rs`, `library.rs` and tests,
`apps/android/app/src/main/java/org/graphdesk/android/JournalBlockEditor.kt`,
`JournalEditControls.kt`, `AndroidGraph.kt`, unit/androidTest/Compose tests.

**Acceptance criteria:**

- Enter in a pending first block of an empty Journal creates and focuses the
  next block. **v24 revision (local commit; `AND-038`):** explicit Enter on the
  still-blank pending first block materializes/retains that empty block and
  inserts exactly one focused empty sibling; start failure leaves a retryable
  problem without a split, and insert failure keeps the materialized block plus
  a retryable problem. Merely opening the empty Journal persists nothing and
  whitespace-only input remains a no-op. *(Historical v23 expectation: blank
  input persisted no block; superseded for this case by v24 `AND-038`.)*
- Rapid repeated Enter/structure actions never crash, duplicate blocks or lose
  text, and stale callbacks are ignored.
- Collapsed offset-0 Enter inserts an empty block before the original and
  focuses it while preserving original text, hierarchy, children, metadata,
  references and history; middle/end and selection splits still behave
  normally in LTR and RTL.
- No regression to scroll modes or unrelated screens; the Enter changes add no
  schema change, and the single v24 bump from `versionCode` 23 to 24 preserves
  application ID and signing configuration.

**Required validation:** Rust core/FFI tests (passed locally 146+47 on
2026-12-22; 146+48 with the v24 blank-Enter regression on 2026-12-23), Android
JVM and instrumentation tests, CI compilation/signing, and phone checks
`AND-032`–`AND-034` plus v24 `AND-038`/`AND-039` on a verified build (LTR/RTL,
soft keyboard, rapid Enter, data integrity). Static review and Rust tests do
not establish Android acceptance.

### AND-SELECT-02 — Remove drag drop-target row highlight (P1, implemented in `c088a21`; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-042` remains **Not run**; the local-validation record below is preserved.

**Problem:** while dragging selected blocks, the destination row drew a colored
`dropRow` fill behind the target, competing with selection and the drop line.

**Implementation (prepared in local working tree on `e123c16`, recorded
2026-12-23; committed as `c088a21`, commit timestamp 2026-12-23 UTC):** removed
`drawRoundRect(palette.dropRow, ...)` from the row in `WorkspaceContent.kt` and
removed the now-unused `dropRow` token from `JournalColors`/`journalColors` and
the unused `CornerRadius` import. The `lifting` selection alpha, dragged
selection highlight and `JournalDragOverlay` insertion/drop-line remain
unchanged; reorder targeting, auto-scroll, nesting and undo are unchanged. No
data/schema change.

**Status / evidence:** implemented and committed in `c088a21` (`versionCode`
remains 24; commit local/not pushed). Batch 1 local Rust host tests passed
(`graph-core` **147/147**, `graph-ffi` **51/51**; unrelated to this Kotlin-only
change) and `git diff --check` passed. This is a Kotlin-only change; Android
Kotlin/Compose compilation, JVM unit tests, instrumentation and device
validation were **not run** on this guest, and `AND-042` remains **Not run**.
Prior v24 Full CI run `51383413273` covers `e123c16` only, not `c088a21`.
`AND-SELECT-01` selection-only fill behavior is retained.

**Dependencies:** `AND-SELECT-01` (selection-only fill retained), existing
drag/reorder targeting and `AND-DESIGN-01` color tokens; `AND-GESTURE-02`
shares arithmetic but is not required for this visual fix. No data/schema
dependency.

**Acceptance criteria:**

- Dragging selected root/nested blocks shows no colored destination-row fill
  while the dragged selection highlight and insertion/drop line remain clear.
- Reorder targeting, insertion order, auto-scroll, nesting and undo/redo are
  unchanged; LTR/RTL, light/dark and accessibility remain usable.

**Files:** `WorkspaceContent.kt`, `JournalDesign.kt` (and unchanged
`JournalDragOverlay.kt`).

**Required validation:** compile Android debug/instrumentation; drag selected
root/nested blocks across rows and depths in LTR/RTL and light/dark, confirming
no destination row fill while selection highlight, drop line, insertion order
and reorder remain correct.

### AND-SELECT-03 — Customizable Select blocks toolbar action and multi-selection Copy (P1, implemented locally in Batch 2B; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-052` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** entering multi-selection while editing required leaving the
inline editor, and multi-selection had no direct way to copy the selected blocks
as plain text. Add a customizable keyboard-toolbar **Select blocks** action and
a **Copy** action in the multi-selection controls, without changing normal text
selection, multi-selection or drag behavior.

**Expected behavior:** tapping **Select blocks** while editing enters
multi-selection with the active block selected and keeps focus/editing intact;
further taps toggle the active block. The selection bar offers **Copy** before
Clear, copying only explicitly selected unique blocks as Android plain-text
clipboard content in visual outline order, preserving internal line breaks and
indentation, never auto-including unselected descendants, avoiding stale saved
text when a live draft exists, and never mutating the graph.

**Priority:** P1.

**Batch 2B local implementation (recorded 2026-12-25; committed on top of
`21e840d`; `versionCode` remains 24; commit local/not pushed; no verified
Android build):**

- `JournalToolbarPreferences.kt`: added `JournalShortcut.SelectBlocks` with
  `journal_select_blocks` label/icon and default order at the end after
  Tomorrow; existing restore logic appends new shortcuts deterministically.
  Added `journal_select_blocks.xml`/`journal_copy.xml` drawables and
  English/Persian `journal_select_blocks`/`journal_copy` strings.
- `JournalKeyboardTools.kt`/`WorkspaceContent.kt`: toolbar rendering stays
  mounted whenever an editor and active block exist; added active `selected`,
  `selecting` state and `onToggleSelect`. The Select blocks button is enabled
  while editing, closes an open page chooser first, and toggles the active
  block in `selectedIds` without clearing focus or edits; other editing
  shortcuts are disabled while a multi-selection exists. The selection bar adds
  a **Copy** action before Clear.
- `WorkspaceContent.kt` copy action: builds `JournalCopyRow` rows from the
  displayed outline (`displayRows`), preferring the live
  `editor.controller.state.value?.edits[id]?.value?.text` over persisted
  `block.content`, formats with `journalCopyText`, and writes
  `ClipData.newPlainText(journal_copy, text)` via the system
  `ClipboardManager`; no graph/save/controller mutation is performed.
- `JournalBlockCopy.kt`: pure `JournalCopyRow(id, depth, text)` and
  `journalCopyText(rows, selectedIds)`; emits explicitly selected unique IDs
  only in visual row order, applies two leading spaces per depth to every line
  including internal newlines, joins rows with `\n` and adds no trailing
  newline (empty string for no selection).
- Tests: new `JournalBlockCopyTest.kt` covers selected-only visual order,
  nesting/internal line preservation, unique IDs, no auto-included descendants
  and no trailing newline; `JournalToolbarSettingsTest.kt` checks SelectBlocks
  is the last default/visible shortcut and has an action icon;
  `JournalDayBoundaryTest.kt` adds
  `keyboardSelectBlocksTogglesActiveEditingBlockAndCopyPreservesSelectedOrder`
  with a QWERTY keyboard configuration, live composing draft on a saved parent,
  toggling selection on/off/on, selecting nested/non-adjacent Grandchild and
  Third, clipboard `"Parent live\n    Grandchild\nThird"`, unchanged persisted
  `"Parent draft"`/graph blocks, and preserved focus/composition/selection.

**Status / evidence:** implemented locally in Batch 2B on top of `21e840d`
(`versionCode` remains 24; commit local/not pushed). Local validation actually
run on 2026-12-25 was `git diff --check` (passed, no output); Batch 2B has no
Rust changes (prior Batch 2A Rust tests remain `graph-core` 148/148,
`graph-ffi` 51/51). Android Kotlin/Compose compilation, JVM unit tests,
instrumentation and device checks were **not run** on this guest; prior v24 CI
`51383413273` covers `e123c16` only. Manual check `AND-052` is **Not run** in
the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-2b-tall-day-scroll-continuous-speed-editing-swipes-and-select-blocks-copy).

**Dependencies:** `AND-JOURNAL-10` (customizable keyboard toolbar and action
controls), `AND-EDIT-05` (stable mounted toolbar), `AND-SELECT-01`/`AND-SELECT-02`
(selection-only fill and drag behavior retained), existing clipboard-free local
draft state; no schema/FFI or persistence change.

**Files:** `JournalBlockCopy.kt`, `WorkspaceContent.kt`,
`JournalKeyboardTools.kt`, `JournalToolbarPreferences.kt`, new drawables/string
resources, `JournalBlockCopyTest.kt`, `JournalToolbarSettingsTest.kt`,
`JournalDayBoundaryTest.kt`.

**Acceptance criteria:**

- **Select blocks** is customizable like other toolbar actions and toggles the
  active editing block into/out of multi-selection without losing focus, draft,
  selection or keyboard; the active state and selected count are visible.
- **Copy** appears in multi-selection controls and copies only explicitly
  selected unique blocks in visual outline order, with nesting and internal
  line breaks preserved, no unselected descendants, no trailing newline, live
  draft text preferred over stale saved content, and no graph mutation.
- Normal native text selection, multi-selection, drag reorder, RTL/Persian,
  light/dark, large text and accessibility remain intact.

**Required validation:** compile Android debug/instrumentation; run JVM tests
including `JournalBlockCopyTest`/`JournalToolbarSettingsTest`; device checks
with real IME/composition and clipboard paste, nested/non-adjacent selections,
no-selection/empty copy, LTR/Persian RTL, large text and TalkBack; manual
`AND-052`.

### AND-SELECT-04 — Contextual block actions and two-stage long press (P2, planned)

**Owner request (2027-01-01):** On Android, long-press a block to display a
compact list of useful actions beside the block. On a second deliberate hold
on that same block's text, allow native text selection and copy. Queue after
Sync/reliability; no implementation yet. This is text-range selection, not
the multi-block selection model in `AND-SELECT-03`.

**Proposed interaction:** First hold in reading/resting state opens an anchored
contextual action surface, using existing valid block commands (e.g. edit,
copy complete block, task, link, more); destructive actions retain confirmation/
Undo safeguards. A second separate hold on the same text dismisses or yields
the action surface to standard Android text-selection handles and Copy (and
normal native actions where editing is enabled). No timing-dependent double
gesture or forced database write. A hold inside an already focused native
editor must continue to honor Android selection and IME; do not intercept
preedit, caret/handle drags, native Copy, scrolling, swipes or block reordering.
Keep actions accessible on keyboard/TalkBack; anchor adjusts to available
viewport, RTL/LTR, font scale and IME, never obscuring the selected text.
Reset contextual state when another block is selected or navigation/back
dismisses the surface. Exact menu contents/layout will be reviewed during
implementation; do not duplicate existing menu commands.

**Acceptance:** in Journal and ordinary Pages, English/Persian mixed text,
both layout directions, light/dark and small screens: first deliberate hold
shows relevant actions without changing graph or content; second hold selects
text with native handles, copies exact selected Unicode range (including ZWNJ)
without altering graph; editing-state long press remains native, no stale
selection from different block, and scroll/swipe/multi-block/drag/IME gestures
are not regressed. Automated gesture/routing + Compose tests and actual device
selection/clipboard/IME evidence before completion.

### AND-GESTURE-02 — Actionable swipe haptic feedback (P1, implemented in `c088a21`; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-043` remains **Not run**; the local-validation record below is preserved.

**Expected behavior:** a subtle `HapticFeedbackType.TextHandleMove` fires once
when an indent/outdent or TODO/Done horizontal swipe becomes actionable: indent
when the current selection can move that way, task when armed and the mapped
TODO/Done status changes the stored task value. No vibration repeats per frame,
fires on ordinary scrolling/cancellation, or fires for a swipe that cannot
change state; it re-arms after retraction or a non-actionable transition. RTL
mapping and existing reveal/indent/preview/arm thresholds are preserved.

**Implementation:** `JournalOutlineGestures.kt` adds `journalSwipeActionable`
and `journalSwipeHaptic`, tracks per-gesture `hapticArmed`, and invokes
`LocalHapticFeedback` only on actionable transitions; `WorkspaceContent.kt`
supplies `swipeActionable` from `validIndent`, commit guard and
`canAssignTask`/stored task status. `JournalTasksTest.kt` adds JVM coverage for
indent/task actionability and once-per-transition rearm.

**Status / evidence:** implemented and committed in `c088a21` (`versionCode`
remains 24; commit local/not pushed). Batch 1 local Rust host tests passed
(`graph-core` **147/147**, `graph-ffi` **51/51**; unrelated to this Kotlin-only
change) and `git diff --check` passed. Added JVM coverage in
`JournalTasksTest.kt` was **not compiled or executed locally**; Android
Kotlin/Compose compilation, JVM/instrumentation and device haptic/IME
validation were not run on this guest, and `AND-043` remains **Not run**. Prior
v24 Full CI run `51383413273` covers `e123c16` only, not `c088a21`.

**Dependencies:** `AND-GESTURE-01` (LTR/RTL swipe direction convention),
`AND-EDIT-02` (swipe arbitration/cancellation), existing reveal/indent/task
thresholds in `JournalOutlineGestures.kt`/`JournalTasks`; no schema/data
dependency.

**Acceptance criteria:**

- Exactly one subtle haptic fires when an indent/outdent or TODO/Done swipe
  transitions to actionable; none fires per frame, on ordinary scroll/cancel,
  or for invalid/no-op swipes; the gesture re-arms after retraction or a
  non-actionable transition.
- RTL mapping, previews/thresholds, task-status changes and block nesting are
  unchanged; TalkBack/accessibility modes do not get surprise vibration.

**Required validation:** compile/run Android JVM tests (`JournalTasksTest`),
instrumentation/device checks for indent/outdent, TODO/Done, invalid/no-op
swipes, RTL, scroll/cancel and threshold boundaries.

### AND-PAGES-03 — Newest-first Related Pages ordering (P1, implemented in `c088a21`; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-044` remains **Not run**; the local-validation record below is preserved.

**Expected behavior:** Related Pages keeps ordinary pages before journal days,
sorts ordinary pages by newest stored write time (`updated_at`, then
`created_at`, second resolution), sorts journal days by canonical
`journal_date` newest first, and uses deterministic case-insensitive title then
ID fallback when metadata is equal or missing. Missing date/timestamp metadata
falls back without inventing values. Grouping, deduplication, omitted
self-links, lazy body loading, source block ordering and navigation/highlight
remain unchanged. No schema migration or `Page` payload change.

**Implementation:** `graph-core` adds `PageTimestamps` and
`Graph::page_timestamps()` reading existing `pages.created_at`/`updated_at`
columns; `graph-ffi` `related_pages` sorts with the new helper; core and FFI
tests cover stored timestamps, journal date order, missing metadata fallback
and title/ID fallback. Existing `WorkspaceRelatedPages.kt` consumes the
returned list unchanged.

**Status / evidence:** implemented and committed in `c088a21` (`versionCode`
remains 24; commit local/not pushed). Local Rust automated tests passed
(`graph-core` **147/147**, `graph-ffi` **51/51**, including related-pages
ordering coverage) and `git diff --check` passed on 2026-12-23/24. Android
Kotlin/Compose compilation, JVM unit tests, instrumentation and device checks
were **not run** on this guest, and `AND-044` remains **Not run**. Prior v24
Full CI run `51383413273` covers `e123c16` only, not `c088a21`. This records a
limitation: timestamps are limited to the existing second-resolution columns
and missing metadata is not inferred.

**Dependencies:** `AND-PAGES-01`/`AND-JOURNAL-01` (Related Pages presentation
and grouping), existing `pages.created_at`/`updated_at` and `journal_date`
metadata; `AND-SEARCH-01`/`AND-PAGES-02` are adjacent but not blockers. No
schema migration or `Page` payload change.

**Acceptance criteria:**

- Ordinary pages precede journal days; ordinary pages sort newest stored write
  time (`updated_at`, then `created_at`, second resolution) first; journal days
  sort newest canonical `journal_date` first; equal/missing metadata falls back
  deterministically by case-insensitive title then ID without inventing data.
- Grouping, deduplication, omitted self-links, lazy body loading, source-order
  preservation and navigation/highlight remain unchanged.

**Required validation:** Rust core/FFI tests, Android JVM/compile and device
Related Pages checks for ordinary/journal ordering, missing metadata, RTL and
navigation.

### AND-JOURNAL-10 — Keyboard toolbar icons and compact action-option controls (P1, implemented in `c088a21`; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-045` remains **Not run**; the local-validation record below is preserved.

**Implementation:** `JournalShortcut` now carries a per-action icon used by the
date shortcuts and other actions; added `journal_yesterday.xml` (sunset variant
of Tomorrow); the toolbar customization trigger uses `journal_keyboard`;
action rows use compact custom 48 dp toggleable Checkbox controls, a real row
action icon, 18 dp `journal_up`/`journal_down` controls, `journal_drag`, and
single-line ellipsized labels. Existing configured ordering/visibility, localized
labels, themes, RTL and accessible touch targets are preserved; no functional
redesign. `JournalToolbarSettingsTest` checks every shortcut has a unique
non-zero icon.

**Status / evidence:** implemented and committed in `c088a21` (`versionCode`
remains 24; commit local/not pushed). Batch 1 local Rust host tests passed
(`graph-core` **147/147**, `graph-ffi` **51/51**; unrelated to this
Kotlin/resource-only change) and `git diff --check` passed. Added JVM test in
`JournalToolbarSettingsTest.kt` was **not compiled or executed locally**;
Android Kotlin/Compose compilation, JVM/instrumentation and device checks were
not run on this guest, and `AND-045` remains **Not run**. Prior v24 Full CI run
`51383413273` covers `e123c16` only, not `c088a21`. The remaining
toolbar/undo-redo icon flicker on block creation/deletion is tracked separately
as `AND-EDIT-05` and was subsequently implemented locally in Batch 2A (pending
Android/device validation; `AND-047` Not run).

**Dependencies:** `AND-DESIGN-01` (tokens/icons), `AND-EDIT-02`
(toolbar-visible focused editing/IME), existing toolbar customization
preferences (`JournalToolbarPreferences`) and `AND-JOURNAL-04`/`AND-JOURNAL-05`
action integration; no schema/data dependency.

**Acceptance criteria:**

- Today/Yesterday/Tomorrow and other action icons render distinctly, the
  customization trigger is accessible, and action-option rows use compact
  48 dp toggleable controls with real action/move/drag icons and single-line
  ellipsized labels while preserving configured order/visibility.
- Localized labels, Persian/RTL, dark/light themes, touch targets, accessibility
  semantics and focused IME continuity remain intact without functional
  redesign.

**Required validation:** compile/run `JournalToolbarSettingsTest` and
`JournalToolbarAndroidTest`; device checks for icons, compact action options,
reordering/hide/show, RTL, Persian, dark/light and TalkBack.

### AND-JOURNAL-11 — Tall-day scroll must reach the bottom of the same day before transitioning (P2, implemented locally in Batch 2B; Android/device validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-049` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** when scrolling a Journal day taller than the viewport, the
feed can move to the next day before the reader reaches the bottom of the
current day, including while the soft keyboard reduces the visible viewport.
The reader must be able to scroll through every block of the current tall day
to its true bottom before the day transition occurs.

**Expected behavior:** scrolling a tall day in Day-by-day or Continuous reaches
the bottom of that same day before transitioning to the next older day; with
the soft keyboard open, the resized viewport must not cause an early transition,
skip remaining same-day content, or make the last block unreachable. Preserve
sticky date headings, in-day scrolling, prefetch/history reveal, keyboard/IME
and focus continuity, drafts, RTL and large text; no skipped, duplicated,
reordered or out-of-order days; weeks/long history remain stable.

**Priority:** P2.

**Status / evidence:** planned/not implemented in Batch 1; no implementation
or validation was run for this task then; it is separate from the v24 sustained-
scroll non-reproduction record (`AND-JOURNAL-02`/`AND-037`). **Batch 2B local
implementation (recorded 2026-12-25; committed on top of `21e840d`;
`versionCode` remains 24; commit local/not pushed; no verified Android build):**

- `WorkspaceContent.kt`: outline tall-day/footer geometry now uses the live
  `constraints.maxHeight` as `dayHeight`, removing the frozen `readingHeight`
  path so opening/closing/resizing the IME cannot leave a stale day boundary
  off-screen; `MainActivity` IME padding is unchanged.
- `JournalHistoryScroll.kt`: added `JournalSnapTarget(day, atEnd)`,
  `journalAtDayEnd`, `journalDayEndReached` and
  `journalTallDayPreScrollConsumed`; `journalSnapTargetDay` accepts
  `startAtDayEnd`/`endAtDayEnd`. In Day-by-day, forward pre-scroll on an active
  tall day not already starting at its end clamps only the excess beyond the
  footer boundary, so continued drag/fling cannot leave the day; a gesture
  starting at the day end advances on a new separate gesture; reaching the
  footer from mid-day or overshooting settles at the same day's end (animated
  to footer bottom via `animateScrollBy`), while short-day/backward behavior
  remains. Gesture start/end footer alignment is tracked; snap requests wait
  for appended history and `!list.isScrollInProgress` with token invalidation.
  The lazy-append regression is fixed by carrying `preConsumedY` from
  `onPreScroll` into the `onPostScroll` delta so negative gesture travel still
  updates `gestureScrollY`, `towardHistory` and `shouldLoad`, reset at
  gesture/fling boundaries.
- Tests: `JournalDaySnapTest.kt` adds day-end alignment/reached/pre-scroll
  clamp and tall-day snap-target coverage; `JournalDayBoundaryTest.kt` adds
  `tallDayBoundaryStopsContinuedDragThenAllowsSeparateGestureAfterLazyAppend`
  and `tallDayBoundaryTracksLiveImeLikeViewportChanges` (live IME-like viewport
  shrink/grow, lazy older-day append, footer alignment, separate gesture), with
  existing short-day/sustained-scroll tests retained.

Only `git diff --check` was run locally on 2026-12-25 (passed); Android
Kotlin/Compose compilation, JVM unit tests, instrumentation and device checks
were **not run**; prior v24 CI `51383413273` covers `e123c16` only. Manual check
`AND-049` is **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-2b-tall-day-scroll-continuous-speed-editing-swipes-and-select-blocks-copy).

**Dependencies:** `AND-JOURNAL-05` (shared day layout, scroll modes, day
boundaries), `AND-EDIT-02` (keyboard/IME/focus continuity), `AND-JOURNAL-02`
(scroll speed/stability and deferred crash investigation; crash remains
unresolved), `AND-PERF-01` only if measured jank is implicated. No schema/FFI
change expected.

**Files/components (expected):** `JournalHistoryScroll.kt`,
`WorkspaceContent.kt`, `JournalDayBoundaryTest.kt`/scroll unit tests.

**Acceptance criteria:**

- With a tall day followed by older days, scrolling down shows all remaining
  blocks of that day and reaches the last block/bottom before any transition
  to the next day; repeated/reversed/rapid swipes and flings do not skip
  content or days.
- The same holds with the soft keyboard open (reduced viewport) and across
  keyboard show/hide/resizing; no early transition, hidden last block, jump,
  duplicate day or skipped day.
- Day-by-day and Continuous both preserve sticky headings, prefetch/history
  reveal, editing/focus/IME/drafts, RTL/large text, and existing day-boundary
  semantics.

**Required validation:** Compose/unit tests for tall-day viewport/bottom
detection and boundary transitions with and without reduced keyboard viewport;
instrumentation and physical-device checks on a tall day with real soft
keyboard, LTR/Persian RTL, both modes, repeated/reversed gestures, and return
to Today. Compilation alone is not acceptance.

### AND-EDIT-04 — Empty TODO Backspace safe delete with focus and keyboard retention (P1, implemented locally in Batch 2A; Android/device validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-046` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** Backspace on an empty TODO block needs to delete that task
block safely while keeping focus in a deterministic adjacent block and keeping
the keyboard open. The existing `AND-EDIT-02` v19 Backspace failure history and
the empty ordinary-block removal path remain separate context; this task covers
empty TODO blocks in the shared Journal/ordinary-page editor.

**Expected behavior:** pressing Backspace with a collapsed caret in an empty
TODO block deletes the block through the safe removal path, without leaving an
empty task/status orphan, duplicate row, phantom block or loss of unsaved
neighbours. Focus moves to the deterministic adjacent editable block; the soft
keyboard/IME stays visible with no dismiss/reopen; caret/selection, Persian
RTL, composition, drafts/recovery, structure/children/last-block guards and
undo/redo continue to work. If deletion is blocked by an existing safety guard
(children, Done/other task status, metadata, pending/conflict/edit handoff), it
fails safely with focus/keyboard preserved and no unintended partial delete.
Reconciliation (Batch 2A): a sole empty TODO is converted back to a plain
empty bullet in place with the same ID/focus/history rather than deleting the
only block, and undo restores its TODO status; the last remaining non-TODO or
metadata-bearing block remains guarded.

**Priority:** P1.

**Status / evidence:** Batch 1 recorded planned/not implemented. **Batch 2A
local implementation (recorded 2026-12-24; committed on top of `a66947a`;
`versionCode` remains 24; commit local/not pushed; no verified Android build):**

- `crates/graph-core/src/editor.rs`: `EditAction::RemoveEmpty` allows a
  genuinely empty TODO (`task_status == "todo"`) leaf that has no children,
  properties (including priority), references or inline metadata; non-empty
  content, `done`/other statuses, children and metadata remain rejected. With
  siblings, the empty TODO is removed through the standard removal path; when
  it is the sole block on the page, core clears its task status in place and
  keeps the same block ID, focus and history entry. Undo restores the original
  block identity/task status; redo reapplies the removal/conversion.
- `apps/android/.../WorkspaceContent.kt`: removal eligibility allows
  `taskStatus == null` only when the section has more than one block, or
  `taskStatus == "todo"` even for the sole block, while still requiring empty
  content, no priority, no links and no children. Sole-TODO in-place conversion
  bypasses the sibling-deletion pin/transfer/suppress-focus-exit state; Enter
  handoff remains unchanged.
- Tests: core guard matrix and `remove_empty_todo_clears_sole_block_and_deletes_multi_block_reversibly`
  in `crates/graph-core/src/editor/tests.rs`; extended FFI
  `journal_empty_leaf_removal_undo_redo_and_related_pages_are_grouped`;
  controller `soleEmptyTodoBackspaceConvertsInPlaceKeepingFieldOwnershipAndHistory`
  in `JournalBlockEditorTest.kt`; instrumentation for RTL multi-block empty TODO
  Backspace/undo/redo and LTR sole-TODO conversion/undo/redo/typing in
  `JournalDayBoundaryTest.kt`, plus soft-IME sole-TODO conversion and focus in
  `JournalRemovalFocusTest.kt`.

Existing v19 failure evidence and v24 `AND-039` pending evidence are preserved;
neither proves this task. Local Rust host tests passed (`graph-core` 148/148,
`graph-ffi` 51/51) and `git diff --check` passed. Android Kotlin/Compose
compilation, JVM/instrumentation tests and device validation were **not run** on
this guest; manual check `AND-046` is **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-2a-todo-removal-toolbar-stability-and-empty-day-bullet).
Prior v24 CI `51383413273` covers `e123c16` only.

**Dependencies:** `AND-EDIT-02` (empty-block removal, focus fallback, field
handoff), `AND-HIST-01` (undo/redo), `AND-PLACEHOLDER-01` (empty-block policy),
`AND-DRAFT-01` (draft/recovery safety). No schema change expected.

**Files/components (expected):** `crates/graph-core/src/editor.rs` and tests,
`crates/graph-ffi/src/library/tests.rs`, `WorkspaceContent.kt`, and
`JournalBlockEditor.kt`/`JournalEditControls.kt` where removal/focus handoff
applies; removal/focus tests in `JournalRemovalFocusTest.kt`,
`JournalBlockEditorTest.kt` and `JournalDayBoundaryTest.kt`.

**Acceptance criteria:**

- Backspace on an empty TODO block deletes that TODO block (not a neighbour)
  through the existing safe path, except a sole empty TODO which is converted
  back to a plain empty bullet in place with the same block ID/focus/history
  (no task orphan, ghost row or duplicate); undo/redo restores block content,
  task state, hierarchy and focus correctly.
- Focus lands on the deterministic adjacent block and the soft keyboard/IME
  remains continuously open (no dismiss/reopen, no PT/field flap); caret,
  selection, composition and rapid input are preserved.
- Guarded cases (children, last block, pending save/conflict/discarding) behave
  safely without partial deletion or lost drafts; non-TODO empty-block
  Backspace, Enter/split and normal typing are unchanged.
- Works on Journal and ordinary pages, English/Persian RTL, light/dark, large
  text and graph isolation.

**Required validation:** controller/JVM tests for empty TODO deletion, focus
target, undo/redo, guard rejection and no duplicate; Compose/instrumentation
tests and real-soft-IME device checks for keyboard continuity, RTL/Persian,
rapid Backspace and graph isolation. Manual check `AND-046` is **Not run**
(no verified build containing Batch 2A).

### AND-EDIT-05 — Keyboard toolbar and undo/redo icon flicker on block create/delete (P2, implemented locally in Batch 2A; Android/device validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-047` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** creating or deleting a block can visibly flicker the
keyboard toolbar and/or the header undo/redo icons (icons disappearing then
reappearing, jumping or transiently showing the wrong enabled/icon state) while
structure/history state reconciles. This is a UI-stability follow-up to
`AND-JOURNAL-10` and `AND-HIST-01`, not a change to their functional scope.

**Expected behavior:** across block create/split/delete paths and subsequent
undo/redo, the keyboard action row and undo/redo icons keep stable icon
identity, order, placement and enabled state without flicker or layout shift;
pending save/structure/history updates settle without a transient blank/wrong
icon; existing toolbar customization, ordering/visibility,
accessibility/48 dp, focus/IME continuity, save semantics and undo/redo
correctness remain unchanged.

**Priority:** P2.

**Status / evidence:** Batch 1 recorded planned/not implemented (`AND-JOURNAL-10`
implemented icon/option controls only and did not claim this flicker fix).
**Batch 2A local implementation (recorded 2026-12-24; committed on top of
`a66947a`; `versionCode` remains 24; commit local/not pushed; no verified
Android build):**

- `WorkspaceContent.kt`: removed the `key(editor.session, activeBlock.id)`
  remount around `JournalKeyboardTools`, so the toolbar retains its composition,
  internal scroll/customization state and layout bounds while the edited block
  changes through Enter/Backspace. The active block resolves via `byId`, then
  the section's `structure?.outline?.blocks`, then controller
  `structureResult` filtered to the day.
- `MainActivity.kt`: top Undo/Redo buttons remain mounted and derive `enabled`
  from committed `journalHistory?.canUndo == true` / `canRedo == true` while
  the controller's `runHistory` still enforces its `busy` guard, avoiding
  transient enable/disable flicker during structure actions.
- `JournalKeyboardTools.kt`: added the `journal-keyboard-tools` test tag.
- Tests: controller `historyControlFlagsStayStableWhileAStructureActionIsBusy`
  in `JournalBlockEditorTest.kt`; instrumentation
  `journalKeyboardToolbarKeepsCompositionAndBoundsAcrossEnterAndBackspace`
  (node identity and bounds stability) plus focus/IME checks in
  `JournalRemovalFocusTest.kt`.

Local Rust host tests passed (`graph-core` 148/148, `graph-ffi` 51/51) and
`git diff --check` passed. Android Kotlin/Compose compilation,
JVM/instrumentation tests and device validation were **not run** on this guest;
manual check `AND-047` is **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-2a-todo-removal-toolbar-stability-and-empty-day-bullet).
Prior v24 CI `51383413273` covers `e123c16` only.

**Dependencies:** `AND-JOURNAL-10` (toolbar icon/option controls), `AND-HIST-01`
(undo/redo state), `AND-EDIT-02` (field handoff/focus/keyboard), block creation
paths `AND-JOURNAL-08`/`AND-JOURNAL-09`, removal path `AND-EDIT-04`. No schema
change expected.

**Files/components (expected):** `JournalKeyboardTools.kt`,
`JournalToolbarCustomization.kt`, `WorkspaceContent.kt`,
`JournalEditControls.kt`, `JournalBlockEditor.kt` and `MainActivity.kt`
(undo/redo enablement), plus Compose/JVM tests. Batch 2A touched
`WorkspaceContent.kt`, `MainActivity.kt`, `JournalKeyboardTools.kt`,
`JournalBlockEditorTest.kt` and `JournalRemovalFocusTest.kt`.

**Acceptance criteria:**

- Creating a block (Enter, blank first-block Enter, insert/split) and deleting
  one (Backspace/removal) never flickers or shifts the keyboard toolbar icons
  or header undo/redo icons in either Journal or ordinary-page editing.
- Undo/redo after create/delete updates enabled state and icon presentation
  without an intermediate missing/wrong icon or reorder; rapid repeated
  actions/retries and failed/conflicted saves do not flap icons or move layout.
- Toolbar order/visibility, compact 48 dp controls, localized labels,
  accessibility semantics, focus/IME continuity, drafts and light/dark/RTL/
  Persian/large-text behavior remain intact.

**Required validation:** Compose/controller tests for stable icon state across
create/delete/undo/redo and transient save/structure states;
instrumentation/device checks on a real device with soft keyboard open, LTR and
Persian RTL, light/dark, large text and TalkBack. Manual check `AND-047` is
**Not run** (no verified build containing Batch 2A).

### AND-GESTURE-03 — Enable indent/outdent and task swipes in writing mode without breaking text editing (P1, implemented locally in Batch 2B; Android/device validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-051` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** while a block is actively in writing/editing mode
(focused text field with keyboard open), indent/outdent and TODO/Done swipe
gestures are unavailable because editing/selection takes gesture priority.
Enable these swipes in writing mode without breaking text editing, caret
movement, text selection, IME composition or scroll.

**Expected behavior:** with a block focused for writing and no active
selection/caret drag/text-selection context, intentional horizontal swipes use
the existing direction-aware indent/outdent and task (TODO/Done) conventions
(`AND-GESTURE-01`), thresholds and actionable swipe haptic (`AND-GESTURE-02`),
including RTL mapping. The action applies to the edited block while preserving
its text, caret/selection, focus, keyboard/IME visibility and drafts; undo/redo
and retry/conflict paths remain safe. Text selection, long-press, caret drag,
composition, vertical scrolling, back/edge navigation and ambiguous gestures
cancel/route to editing without accidental mutation. Exact arbitration between
text editing and these swipes (and any ambiguity) must be clarified during
implementation/testing before shipping.

**Priority:** P1.

**Status / evidence:** planned/not implemented in Batch 1; no implementation
or validation was run for this task then. Existing `AND-GESTURE-01` direction
mapping evidence does not cover writing-mode gesture arbitration; `AND-039`
IME continuity remains pending and separate. **Batch 2B local implementation
(recorded 2026-12-25; committed on top of `21e840d`; `versionCode` remains 24;
commit local/not pushed; no verified Android build):**

- `JournalOutlineGestures.kt`: added `JournalGestureRegion { Dot, Body }`,
  `journalBlockIsEditable(id, focused, handoffOwner)` and
  `journalGestureRegion(...)`. Editable/focus-handoff rows route only
  `[rowEdge, handleEnd)` (the highlighted bullet and leading gutter) as `Dot`
  and return null for the text/body region, so native caret, selection handles,
  long-press and composition keep ownership; resting rows retain existing
  dot/body routing. `WorkspaceContent.kt` passes the editable flag into the row
  gesture target, preserving existing swipe directions, thresholds, armed
  preview, once-per-actionable haptic, cancellation, vertical scroll and RTL
  mapping.
- `JournalBlockEditor.kt`: `runStructure` accepts
  `preserveComposition: Boolean = false`; `changeIndent` always passes `true`
  and `swipeTask`/`changeTaskStatus` pass `true` for swipes. Composing IDs skip
  `finishInput`, structure actions wait for in-flight `working` saves to drain,
  and preserved/composing edits are exempt from post-wait dirty/pending failure
  while `newBlock`/`saveProblem`/`recoveryProblem` still fail safely; the
  `applyStructure` path skips dirty/composing edits and preserves `fieldOwner`
  when focus is unchanged. Text, selection, focus, keyboard/IME and drafts
  therefore survive valid gutter swipes; conflicts/failures remain retryable.
- Tests: `JournalGestureRoutingTest.kt` adds focused/handoff-owner editable
  assertions and resting-vs-editable region routing;
  `JournalBlockEditorTest.kt` adds
  `composingDraftSelectionAndFieldOwnershipSurviveIndentAndTaskSwipes` and
  `structureSwipeWaitsForAnInFlightCompositionSaveBeforeReportingFailure`;
  `JournalRemovalFocusTest.kt` adds
  `journalEditingGutterSwipeKeepsImeFocusAndDraftAndBodySwipeDoesNotMutate`
  (body drag does not mutate; gutter indent/TODO swipes preserve composition,
  selection, focus, IME, parent and content).

Only `git diff --check` was run locally on 2026-12-25 (passed); Android
Kotlin/Compose compilation, JVM unit tests, instrumentation and device checks
were **not run**; prior v24 CI `51383413273` covers `e123c16` only. Manual check
`AND-051` is **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-2b-tall-day-scroll-continuous-speed-editing-swipes-and-select-blocks-copy).
`AND-039` remains pending and separate; no Android/device acceptance is claimed.

**Dependencies:** `AND-EDIT-02` (editing/IME/focus handoff), `AND-GESTURE-01`
(direction mapping), `AND-GESTURE-02` (actionable haptic and swipe
thresholds/arming), `AND-EDIT-03`/`AND-HIST-01` for resulting block actions and
undo, `AND-JOURNAL-09` for creation/focus interactions. No schema change
expected.

**Files/components (expected):** `JournalOutlineGestures.kt`,
`JournalSwipeTracker`, `WorkspaceContent.kt`, `JournalBlockEditor.kt`/
`JournalEditControls.kt` interaction routing and relevant Compose/JVM tests.

**Acceptance criteria:**

- While a block is in writing mode, intentional valid indent/outdent and
  TODO/Done horizontal swipes perform the same actions, with the same LTR/RTL
  direction mapping, thresholds, armed preview and once-per-actionable haptic
  as in resting mode.
- Writing is not corrupted: text, caret, selection, IME composition, focus,
  keyboard visibility and drafts survive committed swipes; undo/redo and
  failure/conflict paths remain correct; no accidental duplicate/moved block.
- Text selection, caret handle drag, long-press, normal vertical scroll, swipe
  cancellation, back/edge navigation and ordinary editing are never hijacked;
  invalid/no-op swipes do not vibrate or mutate. Behaviour is usable in
  English/Persian RTL, light/dark, large text and TalkBack/keyboard states.

**Required validation:** JVM gesture-arbitration and controller tests for
writing-mode valid/invalid swipes, direction/RTL and no-op/animation re-arm;
Compose/instrumentation tests with a real soft keyboard and IME composition
plus device checks for selection/caret/scroll arbitration, Persian RTL, both
modes and undo/redo. Manual check ID to be assigned when implemented.

### AND-DESIGN-02 — Compact UI control moved into Journal Settings (P2, implemented locally in Batch 3; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-057` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** the owner-approved Batch 3 scope clarifies the earlier
compact-control/Settings polish review down to one concrete change: move the
existing Compact UI control out of the Appearance dialog and into the existing
Journal Settings menu, without a new panel, redesign or ambiguity-driven UI
changes. Broader polish review items not explicitly approved remain
unimplemented and are not claimed here.

**Expected behavior:** Journal Settings offers the existing compact toggle
alongside the Outline option, reflecting the current `compact` value and
toggling it through the graph-scoped `JournalCompactPreferences` callback; the
Appearance dialog no longer contains a duplicate compact/layout control. Menu
actions remain accessible choices preserving RTL/Persian, themes, large text
and existing 48 dp targets, and unrelated settings, writing-space and scroll
behavior do not change.

**Priority:** P2.

**Status / evidence:** implemented locally in Batch 3 on top of `cff8383`
(2026-12-25). `JournalTasks.kt` `JournalTools` accepts trailing
`compact`/`onCompactChange` defaults and, when the callback is non-null, adds
localized `journal_outline`/`journal_compact` choices to the Journal Settings
dropdown; `WorkspaceAppearance.kt` drops the old compact parameters/layout
FilterChip block; `MainActivity.kt` supplies the graph-scoped callback from
`JournalCompactPreferences` through `JournalScreen`, reusing the preference
store unchanged. The previously used `workspace_journal_layout`/
`workspace_per_graph` strings remain unused. `WorkspacePresentationTest.kt`
adds two Compose instrumentation tests for the Journal Settings menu behavior
(including hidden option without a callback) and the absence of the old
Appearance control; they were not compiled or executed. `git diff --check`
passed (no output); Android Kotlin/Compose compilation, JVM unit tests,
instrumentation and device checks were **not run** on this guest (no JDK/Gradle,
Android SDK/NDK, emulator or device); prior v24 CI `51383413273` covers
`e123c16` only. Manual check `AND-057` remains **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-3-pages-references-and-compact-ui).

**Dependencies:** `AND-DESIGN-01`, `AND-JOURNAL-01`, `AND-JOURNAL-05`,
`AND-JOURNAL-10`, `AND-NAV-01`, `AND-APPEAR-01`; existing
`JournalCompactPreferences` persistence and graph-scoped preferences.
No schema/FFI change.

**Acceptance criteria:**

- Opening Journal Settings on Journal shows the existing Compact/Outline
  choice reflecting and updating the graph-scoped compact preference; the
  value survives reopening/reload and matches the writing layout.
- The Appearance dialog no longer shows a duplicate compact/layout control;
  no new panel or visual redesign is introduced, and accessibility/RTL/
  Persian/light-dark/large-text/TalkBack behavior is preserved.
- Without a compact-change callback (other screens/surfaces), no compact menu
  item is offered and existing settings behave unchanged.
- Broader compact-control/Settings polish items not explicitly approved are
  not silently added.

**Required validation:** JVM/Compose/instrumentation tests for menu presence/
selection/toggle/accessibility/hidden-without-callback and removal from
Appearance (added in Batch 3 but not yet compiled/run here); device checks for
RTL/Persian, themes, large text, TalkBack and persistence across reopen.
Manual check `AND-057` (**Not run** until requested).

### AND-PAGES-04 — Show nested child blocks under linked/related source blocks (P2, implemented locally in Batch 3; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-053` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** Related Pages entries show source blocks that link to the
target page, but nested child blocks under those linked/related source blocks
were not shown. Present descendants of directly linked source blocks
hierarchically beneath their source block so related context is readable
without flattening the source outline.

**Expected behavior:** for related source blocks with children, display their
nested descendant blocks under the source block in original order/depth as
read-only previews, collapsed by default and fetched lazily only when the
source block is expanded. Descendants are blocks whose ancestry passes through
the linked source block, including children without their own page reference.
Preserve existing grouping/deduplication, Related Pages visibility/lazy
loading, omitted self-links, newest-first ordering (`AND-PAGES-03`), source
block ordering, errors/retry and page/block opening with correct section
expansion and highlight navigation. Hidden/filtered or unreferenced blocks
must not leak; overlapping directly linked roots must not duplicate rendered
descendants. RTL/Persian, themes and large text remain readable.

**Priority:** P2.

**Status / evidence:** implemented locally in Batch 3 on top of `cff8383`
(2026-12-25). Core/FFI added `Graph::page_descendants`, `block_has_children`
and `block_descendants`; `WorkspaceRelatedBlock` gained `parent_id` and
`has_children`, direct related-pages payloads carry immediate parent/child
flags without fetching descendants, and the new
`workspace_related_block_descendants` FFI read is exposed through
`AndroidGraph` under the existing `Journal.backlinks` guard. Android
`WorkspaceRelatedPages.kt` computes direct root blocks (`relatedRootBlocks`)
and strict DFS descendant rows (`relatedDescendantRows`), with per-root
`rememberSaveable` collapsed state (default collapsed), lazy descendant loads
keyed by refresh/`pagesRevision`/global and per-block retry, indented child
rows opening their source blocks, and overlap suppression via `otherRoots` so
a subtree rooted at another visible direct root is not rendered twice. Rust
host tests passed locally (`graph-core` **153/153**, `graph-ffi` **54/54**, 0
failed); `PagePathsTest.kt` adds pure JVM projection/overlap tests. Android
compile/JVM/instrumentation/device validation was **not run**; prior v24 CI
`51383413273` covers `e123c16` only. Manual check `AND-053` remains **Not run**
in the [manual registry](../manual-acceptance.md#post-v24-preparation--batch-3-pages-references-and-compact-ui).

**Dependencies:** `AND-PAGES-01` (Pages/Related Pages presentation),
`AND-PAGES-02` (ordinary-page outline/context), `AND-PAGES-03` (newest-first
ordering), `AND-JOURNAL-01` Related Pages section, `AND-DESIGN-01`. The
approved API shape is the additive `parent_id`/`has_children` record fields
plus the lazy descendant read; no schema migration.

**Acceptance criteria:**

- Related Pages source blocks with nested children show those children under
  the parent in correct hierarchy/order as read-only previews only when
  expanded (collapsed by default, lazy load), including children with no page
  link of their own, without duplicating blocks across overlapping roots or
  misindenting.
- Clicking/navigating parent or child opens the correct source page/block and
  highlights it after expansion/Back restoration; existing lazy load, error/
  retry, deduplication, omitted self-links and grouping remain.
- No unrelated/hidden/filtered content leaks; schema unchanged; English/
  Persian RTL, dark/light, large text and TalkBack are usable and scroll
  performance is preserved.

**Required validation:** core/FFI tests (Batch 3 adds prefix-descendant,
parent-metadata, lazy-read and graph-isolation cases); Compose/JVM tests for
nested child projection, ordering, collapse/lazy load and overlap; instrumentation/
device checks with nested backlinks, RTL/large text/TalkBack, relative links
and graph switching. Manual check `AND-053` (**Not run** until requested).

### AND-PAGES-05 — Inline page-link appearance and page insertion/selection shortcuts (P2, implemented locally in Batch 3; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-054` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** inline page links/titles need clearer appearance, and
inserting/selecting existing pages needs more convenient shortcuts while
preserving the existing inline-link grammar and editor.

**Expected behavior:** reading mode renders resolved `[[page title]]` inline
links bracket-free with distinct accent styling while preserving page
identity/navigation; edit mode keeps raw `[[...]]` syntax and native cursor/
selection/clipboard/IME. The customizable Page keyboard-toolbar action opens
the searchable page picker outside a valid link and inserts at the cursor, or
inside a valid link offers Change page and Remove link: Change replaces only
that occurrence and Remove strips brackets leaving the plain normalized title.
Invalid/duplicate titles are rejected with localized feedback, and existing
toolbar customization, drafts, focus, undo/redo and RTL/Persian behavior
remain.

**Priority:** P2.

**Status / evidence:** implemented locally in Batch 3 on top of `cff8383`
(2026-12-25). New `PagePaths.kt` mirrors Rust canonicalization/label keys
(`canonicalPageTitle`, `normalizedPathSegments`, `pageTitleConflicts`,
`isUsableJournalLink`, `inlinePageLinks`, strict-interior `inlineLinkAt`,
`inlineLinkLabel`). `WorkspaceContent.kt` renders reading-mode links
bracket-free with accent styling while edit mode retains raw syntax.
`JournalKeyboardTools.kt` implements the Page panel states (closed, link
context, picker): outside a valid link the searchable picker inserts at the
cursor via `insertAtSelection`; inside a valid link it shows the token plus
Change page / Remove link; Change uses a replace picker that rewrites only the
verified occurrence and Remove substitutes the bracket-free normalized label.
`JournalBlockEditor.replaceRange` verifies focus, input lock, non-conflict/
non-discarding edit state, committed IME composition, valid bounds and the
expected substring, applying a normal `change` so autosave, drafts and
undo/redo follow existing paths. Localized validation messages were added in
English and Persian. Rust host tests passed locally (`graph-core` **153/153**,
`graph-ffi` **54/54**, 0 failed); JVM regressions were added in
`PagePathsTest.kt` (UTF-16/Persian/emoji link spans, invalid tokens, strict
interior boundaries) and `JournalBlockEditorTest.kt` (four `replaceRange`
rewrite/undo/redo/rejection cases). Android compile/JVM/instrumentation/device
validation was **not run**; prior v24 CI `51383413273` covers `e123c16` only.
Manual check `AND-054` remains **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-3-pages-references-and-compact-ui).

**Dependencies:** `AND-PAGES-01`, `AND-PAGES-03`, `AND-PAGES-04`, `AND-PAGES-06`
(nested names affect display/selection), `AND-JOURNAL-10` (toolbar/action
controls), `AND-EDIT-02` (IME/focus), `AND-DESIGN-01`. No schema change.

**Acceptance criteria:**

- Resolved inline page links render bracket-free and visually distinct in
  reading mode in English/Persian/RTL, light/dark, large text and TalkBack,
  preserve targets/navigation, while edit mode keeps raw syntax and native
  cursor/selection/clipboard/IME.
- Page insertion/selection from the keyboard toolbar is discoverable,
  inserts at the caret/selection without corrupting surrounding text or RTL
  chevrons, rejects invalid/duplicate titles with localized feedback, and
  Change/Remove affect only the chosen valid occurrence while preserving
  focus/IME/drafts/undo/redo.
- Toolbar customization/order/visibility, existing reference resolution/
  backlinks, drafts/recovery and scroll layout remain intact; no alias/escaping
  or other grammar expansion is added.

**Required validation:** JVM/Compose tests for link parsing/appearance
semantics, insertion/picker/change/remove flows, UTF-16/RTL/duplicate
rejection, focus/IME and `replaceRange` undo/redo/rejection; instrumentation/
device visual checks in light/dark, Persian RTL, large text and TalkBack.
Manual check `AND-054` (**Not run** until requested); `AND-011` history remains
separate.

### AND-PAGES-06 — Nested pages using slash-separated names (P2, implemented locally in Batch 3; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-055` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** support nested pages expressed through slash-separated
page names (for example `Parent/Child`), including creation, display/selection,
navigation, descendants and reference resolution, without losing existing
pages or breaking current references.

**Expected behavior:** slash-separated titles are canonicalized per segment
(trim + NFC, rejecting empty segments and brackets/newlines), creating missing
ancestors safely and rejecting normalized collisions; the Pages destination
shows a collapsible tree (expanded by default) with full-path labels and
synthetic ancestor rows where pages are missing; tapping a synthetic ancestor
row materializes a real, independently editable parent page (preserving
existing descendants and IDs) and opens it while ordinary browsing stays
read-only; opening a parent shows child/descendant links alongside Related
Pages; search keeps flat full-path results; same-name children under different
parents remain distinct; each page is independently editable. Existing flat
`pages` storage and references remain (no schema migration); invalid input is
rejected with localized feedback and RTL/Persian/graph isolation are preserved.

**Priority:** P2.

**Status / evidence:** implemented locally in Batch 3 on top of `cff8383`
(2026-12-25), reusing the existing flat `pages` table and `title_key` with no
schema migration. Rust `canonical_page_title` trims/NFCs each `/` segment,
rejects empty segments and `[`/`]`/CR/LF, and joins segments; normalized path
keys trim/NFC/lowercase/NFC per segment for prefix matching and collision
checks. `Graph::create_page` creates missing ancestors with display casing and
rejects collisions by stored `title_key` or normalized path key with
`Conflict`; `page_descendants`/`block_descendants` match strict normalized
segments. FFI adds `workspace_related_block_descendants`,
`workspace_page_descendants` and `rename_workspace_page`; Android wires
descendants/rename through `AndroidGraph`/`NoteViewModel` and bumps
`pagesRevision` on successful create/ensureJournal/rename to invalidate the
Pages cache. `PagePaths.kt` builds `PageTreeRow`/`buildPageTreeRows` rows for
the default-expanded collapsible tree with synthetic ancestors, full-path
labels and 48 dp RTL-aware disclosure/relative indentation;
`WorkspacePagesScreen` uses the tree for the empty query and flat full-path
results during search; `WorkspacePageScreen` adds a lazy `ChildPagesSection`
(full-path descendant rows opening blocks); parent outlines show child/
descendant links alongside Related Pages and pages stay independently
editable. The pre-v25 safety review follow-up on `d431578` corrected legacy
missing-parent rows: `Graph::ensure_page_path`/`ensure_page_path_report` use a
read-only complete-path fast path and one `IMMEDIATE` transaction for missing
prefixes, matching stored `title_key` or normalized path without overwriting
rows/IDs/content or duplicating records, preserving input display casing,
resolving references/history links only for created pages and leaving ordinary
browsing read-only. `Editor::ensure_page_path`, FFI `ensure_workspace_page_path`,
`AndroidGraph.ensureWorkspacePagePath`, `NoteViewModel.ensureWorkspacePagePath`
(`pagesChanged`) and `WorkspacePagesScreen` synthetic-row taps ensure/open the
materialized or existing page and show failures through
`GraphProblem.messageResource()`. The initial Batch 3 Rust run passed
`graph-core` **153/153** and `graph-ffi` **54/54**; the follow-up retest passed
`graph-core` **159/159** and `graph-ffi` **56/56** (0 failed). JVM
regressions in `PagePathsTest.kt` cover path keys, canonicalization, tree
rows/synthetic ancestors/same-name siblings and strict-interior boundaries.
Android compile/JVM/instrumentation/device validation was **not run**; prior
v24 CI `51383413273` covers `e123c16` only. Manual check `AND-055` remains
**Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-3-pages-references-and-compact-ui).

**Dependencies:** `AND-PAGES-01`, `AND-PAGES-03`, `AND-PAGES-05` (selectors/
shortcuts), `AND-PAGES-07` (safe rename preserves nested paths/references),
`AND-DESIGN-02` for any ambiguous UI. No schema migration; additive FFI reads.

**Acceptance criteria:**

- Slash-separated page names create missing ancestors safely, display/select/
  open as a collapsible hierarchy (search keeps full-path results), and reject
  invalid/ambiguous or normalized-collision forms without corrupting data;
  legacy missing parents materialize as real editable pages only on explicit
  open without duplicate rows or content/ID changes, and ordinary browsing
  remains read-only; RTL/Persian and large text remain usable.
- Parent pages show child/descendant links alongside Related Pages; each page
  remains independently editable; same-name children under different parents
  are distinguishable via full paths/path keys; graph isolation holds.
- Existing pages/titles containing `/`, journal days, IDs, inline references/
  backlinks and drafts remain safe; no parent deletion silently loses
  descendants; no schema migration or unsafe title-only identity proxy.

**Required validation:** core/FFI path creation/ancestor/collision/descendant,
legacy missing-parent materialization/read-only/failure and graph-isolation
tests (Batch 3 plus the pre-v25 follow-up add them); JVM/Compose tests for tree
rows, synthetic ancestors, search/descendant navigation and RTL; instrumentation/
device checks for selection/navigation, RTL/bidi, accessibility and graph
switching. Manual check `AND-055` (**Not run** until requested).

### AND-PAGES-07 — Safe page rename updating every existing reference (P1, implemented locally in Batch 3; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-056` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** previously `Graph::rename_page` updated only
`pages.title`/`title_key` and re-ran reference resolution, leaving existing
`[[...]]` tokens pointing at the old title and creating dangling references.
A complete rename must update the page/subtree and every parsed reference
atomically while protecting data, history and drafts.

**Expected behavior:** rename a page title safely (including nested slash-named
titles and their normalized path-prefix descendants), preserving UUIDs,
content, hierarchy and journal identity/display dates; preflight duplicate
normalized path collisions, invalid names and reserved journal-day identities
without auto-merging/overwriting; rewrite all parsed `[[...]]` references to
the renamed path(s) across active-graph blocks including journals and ordinary
pages, sync structured references and keep backlinks/search/FTS consistent
while leaving plain text and unrelated/unresolved links untouched. Failure
rolls back fully. Open/stored drafts are preserved and stale saves conflict via
revision guards; retained history across rewritten pages (including unrelated
prior edits and redo boundaries) is rebased onto the renamed canonical titles
and targets so undo/redo never resurrects stale references or overwrites active
drafts, while unrewritten page history remains.

**Priority:** P1 (data integrity).

**Status / evidence:** implemented locally in Batch 3 on top of `cff8383`
(2026-12-25). `Graph::rename_page` now runs an immediate transaction via
`rename_page_report`: computes target plus normalized path-prefix affected
pages, preflights per-candidate title keys/path keys, collisions with
unaffected pages (including legacy spaced titles) and reserved journal-day
identities, parks `title_key`s first to allow swaps/case changes, applies new
titles/keys, rewrites parsed `[[...]]` tokens block-by-block in sorted order,
syncs references, resolves and commits; any error rolls the transaction back
(verified in tests by an injected trigger failure). The pre-v25 safety review
follow-up on `d431578` replaced cleared rewritten-page history with safe
rebasing: shared `references::rewrite_inline_titles` rewrites old title keys to
renamed canonical titles in live blocks and every retained history record
across pages; inline history bindings update keys/labels/targets
(deduplicated/sorted); latest undo `after`/earliest redo `before` records for
rewritten blocks align with persisted content/`updated_at`; renamed pages
re-resolve history targets and `History::remove_page` was removed. Live rename
reference synchronization passes explicit mapped saved bindings so
rename-to-descendant path collisions preserve each old/new link target.
Stored drafts remain untouched and stale saves return `Conflict`; no global
undo system exists. FFI exports `rename_workspace_page`; Android adds
`AndroidGraph.renameWorkspacePage`, `NoteViewModel.renameWorkspacePage` (bumps
`pagesRevision` on success) and a localized `RenamePageDialog` in
`WorkspacePageScreen` mapping Invalid/Conflict/other failures to localized
messages. FFI tests
`rename_workspace_page_rewrites_links_preserves_drafts_and_reopens` and
`rename_workspace_page_rebases_history_preserves_drafts_and_rolls_back` verify
conflict/invalid rejection, subtree/path rewrite, journal/ordinary page
content, prior journal/ordinary/child undo-redo across rename, stale-save
conflicts against stored drafts, idempotent retry, injected-storage rollback,
graph isolation and reopen persistence. The initial Batch 3 Rust run passed
`graph-core` **153/153** and `graph-ffi` **54/54**; the follow-up retest
passed `graph-core` **159/159** and `graph-ffi` **56/56** (0 failed);
`git diff --check` passed (no output). Android compile/JVM/instrumentation/
device validation was **not run**; prior v24 CI `51383413273` covers `e123c16`
only. Manual check `AND-056` remains **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-3-pages-references-and-compact-ui).

**Dependencies:** core reference storage/grammar and `Graph::rename_page`,
`AND-PAGES-02` (ordinary-page editing/history), `AND-PAGES-05` (inline link
display/selection), `AND-PAGES-06` (nested names), `AND-DRAFT-01` (draft
recovery conflicts), `AND-HIST-01` (history/undo boundary contract). No schema
migration.

**Files/components:** `crates/graph-core/src/{lib.rs,editor.rs,references.rs}`
and tests, `crates/graph-ffi/src/{library.rs,library/tests.rs,workspace.rs}`,
`AndroidGraph.kt`, `NoteViewModel.kt`, `WorkspaceContent.kt` (`RenamePageDialog`,
`WorkspacePageScreen`), `PagePaths.kt` and tests, localized strings.

**Acceptance criteria:**

- Renaming updates the page title/key and its normalized path-prefix
  descendants plus every parsed reference atomically in one transaction; no
  dangling/stale/mis-targeted links remain, and non-reference text, page/block
  IDs, hierarchy, journal identity and existing graph data are preserved.
- Duplicate/normalized-path collisions, invalid names and reserved journal
  identities are rejected before mutation; failure rolls back fully; retries
  are idempotent; stored drafts/conflicts and undo/redo (including prior
  unrelated edits, redo across the rename and multiple affected pages) follow
  the documented contract with renamed targets and without stale resurrection,
  text loss or cross-graph leakage.
- Existing titles with `/`, case/Unicode normalization, unresolved references,
  RTL/Persian text and backlinks/Related Pages behave correctly; SQLite/FTS
  indexes stay consistent; no schema migration.

**Required validation:** core/FFI tests for atomic success, rollback, full
reference rewrite (inline plus structured), duplicate/invalid/reserved
rejection, idempotency, nested names, journal identity, unresolved refs and
history rebasing/undo-redo/draft/destination-collision cases (Batch 3 plus the
pre-v25 follow-up add them); Android JVM/Compose tests for rename dialog/
drafts/history; instrumentation/device checks with RTL/Persian, backlinks/
Related Pages and reopen/graph isolation. Manual check `AND-056` (**Not run**
until requested).

### AND-JOURNAL-12 — Persistent block expansion state per graph and block (P2, implemented locally in Batch 4; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-058` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** outline blocks that the user collapsed or rows that were
auto-expanded for focus/navigation did not retain their expanded/collapsed state
predictably across navigation, graph switches and app restart; Related Pages
disclosure and outline expansion must remain independent.

**Expected behavior:** each block's expanded/collapsed state persists by stable
graph identity plus block identity across page navigation, Journal/ordinary-page
sections, graph switches, activity recreation and cold start. Explicit
collapse/expand toggles are honoured, and effective auto-expansion of focused,
selected or highlighted ancestor paths persists expanded so previously revealed
rows do not reappear hidden. Unseen blocks default to expanded; Related Pages
source-block disclosure remains collapsed by default for unseen entries with
its own state. Persistence must not change block content, references, drafts,
undo/redo history or Related Pages data, and must not introduce flicker,
duplicate rows or stale section state.

**Priority:** P2.

**Status / evidence:** implemented locally in Batch 4 on top of `faef51f`
(2026-12-26). New `WorkspaceExpansionPreferences.kt` stores collapsed state
through `ExpansionKeyValueStore` (SharedPreferences `workspace_expansion` with
key `"$graphId/$blockId"`, `"1"` collapsed, `"0"` explicit expanded) with a
testable `MapExpansionKeyValueStore`; unseen entries default expanded.
`graphId` (`editor.note.graphId.value` / Journal `graph`, passed from
`MainActivity` into `WorkspacePageScreen`, `OutlineView` and `outlineSection`,
and from `JournalScreen` into `outlineSection`) selects graph-isolated state.
`outlineSection` loads collapse state for its block IDs and persists via
`collapseBlocks` on disclosure toggles and on effective ancestor/structure-focus
auto-expansion; section state keys include `(expansion, graphId, sectionId,
sectionBlockIds)` so recycling/recomposition does not reuse stale section state.
Related Pages disclosure (`WorkspaceRelatedPages.kt`) is untouched and stays
separate. JVM `WorkspaceExpansionTest.kt` adds three tests: persistence across
store instances/restart and per-section block IDs, graph isolation with explicit
expanded overriding auto-expansion, and unrelated stored keys/missing entries
defaulting expanded. Android compile/JVM/instrumentation/device validation was
**not run**; prior v24 CI `51383413273` covers `e123c16` only. Manual check
`AND-058` remains **Not run** in the
[manual registry](../manual-acceptance.md#post-v24-preparation--batch-4-block-expansion-selection-references-journal-dates-page-toolbar-and-title-focus).

**Dependencies:** existing outline/navigation and graph-scoped preferences,
`AND-NAV-01`, `AND-JOURNAL-05`, `AND-PAGES-06`; no schema or FFI change.

**Files/components:** `WorkspaceExpansionPreferences.kt` (new),
`WorkspaceContent.kt`, `MainActivity.kt`, `JournalRemovalFocusTest`/JVM
`WorkspaceExpansionTest.kt`.

**Acceptance criteria:**

- Explicit expansion/collapse persists per graph and block across navigation,
  graph switching, recreation and cold restart; unseen blocks default expanded.
- Auto-expanded focus/navigation paths do not reappear hidden, with no flicker,
  duplicate rows, stale section data or draft/content mutation.
- Related Pages disclosure remains independent and collapsed by default for
  unseen entries; switching graphs never leaks expansion state.

**Required validation:** JVM persistence/isolation/default tests (added in
Batch 4, not compiled/run here); Compose/instrumentation for toggle persistence,
nested blocks, navigation, recreation and cold start; device checks across
graphs and Related Pages. Manual check `AND-058` (**Not run** until requested).

### AND-PAGES-08 — Create or choose a page link from selected text (P2, implemented locally in Batch 4; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-059` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** the Page toolbar action previously only allowed inserting
from a collapsed cursor or changing/removing an existing link. Selecting text
and invoking Page should offer creating a new page or choosing a searchable
existing page and replacing only that selected text with a canonical
`[[title]]` token.

**Expected behavior:** with a nonempty selection in an editing block, Page opens
a searchable picker prefilled with the selected text and offers both existing
ordinary pages and creating a new page. When the chosen or created canonical
title differs from the selected text, a preview of the resulting replacement is
shown and must be confirmed before mutation. Apply replaces only the selected
UTF-16 range with `[[title]]`, preserving surrounding text, focus, selection
result, draft and history/undo/redo behavior. Cancel, preview cancel, stale
selection/block changes, active composition, unsafe spans (overlapping existing
links, split surrogate pairs, brackets/newlines, invalid or empty titles) or
duplicate/date validation leave the block untouched. Outside-selection
insertion, Change page and Remove link behavior remains unchanged.

**Priority:** P2.

**Status / evidence:** implemented locally in Batch 4 on top of `faef51f`
(2026-12-26). `PagePaths.kt` adds `SelectionLinkIssue` (`Empty`, `OutOfBounds`,
`SplitSurrogate`, `OverlapsLink`, `UnsafeBrackets`, `InvalidTitle`),
`selectionLinkIssue(text,start,end)` and pure
`selectionLinkReplacement(text,start,end,title)`. `JournalBlockEditor.replaceRange`
gains optional `expectedBlock` full-block staleness guard while keeping its
verified-span normal-edit path (autosave/undo/redo/draft handling unchanged).
`JournalKeyboardTools.kt` captures `SelectionLinkSnapshot(start,end,selectedText,blockText)`
at open (rejecting composition with `journal_link_retry` or unsafe spans with
localized `journal_link_selection_unsafe`), prefills the picker query with the
selected text, routes selection choices through `PendingLinkChoice.Existing`/
`Create`, shows `journal_link_replace_preview` plus Confirm/Cancel when the
title differs from `selectedText`, and applies with `replaceRange(...,
expectedBlock = snapshot.blockText)` guarded by `applying` and panel-generation
checks so stale async results cannot mutate a changed panel. Cancel/close/failure
clears transient panel state and retains draft/cursor/selection; successful
apply inserts exactly one canonical token. New EN/FA strings cover preview,
confirm and unsafe-selection feedback. JVM `PagePathsTest.kt` adds two tests
(issue guards including bounds/links/brackets/newlines/surrogates/Persian and
safe-range replacement), and `JournalBlockEditorTest.kt` adds a stale
`expectedBlock` rejection preserving draft/selection. Android
compile/JVM/instrumentation/device validation was **not run**; prior v24 CI
`51383413273` covers `e123c16` only. Manual check `AND-059` remains **Not run**
in the [manual registry](../manual-acceptance.md#post-v24-preparation--batch-4-block-expansion-selection-references-journal-dates-page-toolbar-and-title-focus).

**Dependencies:** `AND-PAGES-05` (Page toolbar/Change/Remove and verified
replacement), `AND-PAGES-06` (page creation/paths), `AND-EDIT-02`/`AND-HIST-01`
(focus, IME and undo/redo), `AND-DRAFT-01` (draft recovery), `AND-EDIT-06`
(title focus retention). No schema change.

**Files/components:** `PagePaths.kt`, `JournalBlockEditor.kt`,
`JournalKeyboardTools.kt`, `values/strings.xml`, `values-fa/strings.xml`,
`PagePathsTest.kt`, `JournalBlockEditorTest.kt`, instrumentation
`JournalRemovalFocusTest.kt`.

**Acceptance criteria:**

- Selecting text and using Page allows creating a new page or choosing existing
  searchable pages, replacing only the selected range with `[[title]]` and
  preserving surrounding text/focus/draft; titles differing from selection show
  a preview requiring confirm.
- Cancel, stale selection/block, composing IME, unsafe spans, invalid/duplicate
  titles and failures perform no edit and preserve draft/cursor/selection;
  no malformed, split or overlapping links are produced.
- Existing outside-selection insert, Change page, Remove link, undo/redo,
  drafts, RTL/Persian and large text remain intact.

**Required validation:** JVM guard/replacement/staleness tests (added in Batch
4, not compiled/run here); Compose instrumentation for new/existing choices,
preview/confirm/cancel, RTL, undo/redo, drafts, stale changes while picker open
and rapid actions; device IME/selection checks. Manual check `AND-059`
(**Not run** until requested).

### AND-PAGES-09 — Manual Journal date references resolve to canonical journal days (P1, implemented locally in Batch 4; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-060` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** manually typed date links such as `[[2026-12-27]]` and
valid localized Jalali titles such as `[[Dey 3, 1405 AP]]` did not resolve to
their journal days (or could only match page titles), so valid date references
were missing from backlinks/Related Pages and could collide with ordinary pages.

**Expected behavior:** supported valid Gregorian ISO and English/Persian
localized Gregorian/Jalali date labels resolve by actual canonical civil date
using existing journal-day identity/calendar semantics, regardless of the
journal page's current display title. A valid date renders as a clickable link
opening the correct journal day, participates in backlinks/Related Pages and
displays in the selected calendar; absent valid journal days materialize once
without creating duplicate ordinary pages. Invalid, ambiguous, mixed-calendar
or out-of-range date-like labels never silently resolve or fall back to ordinary
pages, and an ordinary page whose stored title/key is an ISO date is never
hijacked or converted. Pre-existing links, toolbar date shortcuts (Today/
Yesterday/Tomorrow) and graph isolation remain intact; non-date links retain
existing title-key behavior.

**Priority:** P1 (reference/date correctness and non-hijacking materialization).

**Status / evidence:** implemented locally in Batch 4 on top of `faef51f`
(2026-12-26). New `crates/graph-core/src/journal_dates.rs` implements
Gregorian/Jalali conversion using the Borkowski/jalaali-js algorithm within
display range `1800-01-01..=2256-12-31` (matching ICU) and
`classify_journal_date_label`/`parse_journal_date_label`/`JournalDateLabel`
(`Date(String)`, `InvalidDateLike`, `NotDate`). The strict parser accepts ASCII
`YYYY-MM-DD`, English/Persian Gregorian and Jalali month names/abbreviations,
optional weekdays and `AP`/`ه.ش` Jalali era, named orders `[M,D,Y]`, `[D,M,Y]`,
`[Y,M,D]`, 3–4 digit years and 1–2 digit days, normalizing Persian/Arabic digits,
letters, diacritics and ZWNJ; it rejects ambiguous slash/dotted/numeric forms,
mixed calendars, mismatched weekday/era, invalid leap days and out-of-range
dates. `references.rs` resolves valid date labels through `journals.date`
(including renamed journal pages), creates a journal page plus `journals` row
once when absent unless an ordinary page already holds the ISO `title_key` (then
unresolved, never converted), guards `InvalidDateLike` from ordinary fallback
and preserves retained-target/title-key resolution for `NotDate`;
`Editor::resolve_history` classifies date labels for retained history targets.
`GraphLibrary::parse_journal_date_label` is a pure FFI export wired through
`AndroidGraph.parseJournalDateLabel`/`NoteViewModel.parseJournalDateLabel` to
block ordinary-page creation of date labels in the picker with localized
`journal_page_date_label` feedback. Tests added: Rust `journal_dates.rs` units
(conversion vectors, leap years/range, accepted localized labels and
weekday/era validation, rejected invalid/ambiguous labels), core
`journal_date_reference_labels_resolve_to_journal_identity_and_guard_ordinary_pages`,
`invalid_date_like_labels_never_fallback_and_ordinary_iso_titles_are_not_hijacked`,
`date_references_materialize_once_reopen_and_handle_leaps_and_renamed_days` and
editor `localized_journal_date_links_materialize_and_replay_history`, FFI
`journal_date_labels_parse_and_resolve_to_journal_identity`; these passed in
the 2026-12-26 Rust host run (`graph-core` 166/166, `graph-ffi` 57/57). No
schema migration; `Graph::create_page` legacy behavior unchanged. Android
compile/JVM/instrumentation/device validation was **not run**; prior v24 CI
`51383413273` covers `e123c16` only. Manual check `AND-060` remains **Not run**
in the [manual registry](../manual-acceptance.md#post-v24-preparation--batch-4-block-expansion-selection-references-journal-dates-page-toolbar-and-title-focus).

**Dependencies:** existing journal identity/`journals` table and calendar
conversion semantics, `AND-PAGES-05`/`AND-PAGES-07` inline reference resolution
and rewrite, `AND-PAGES-03`/`AND-PAGES-04` Related Pages, `AND-JOURNAL-05`
calendar/locale. No schema change.

**Files/components:** `crates/graph-core/src/journal_dates.rs` (new),
`references.rs`, `editor.rs`, `lib.rs`, tests; `crates/graph-ffi/src/library.rs`
and tests; `AndroidGraph.kt`, `NoteViewModel.kt`, `JournalKeyboardTools.kt`,
`PagePaths.kt`, strings and tests.

**Acceptance criteria:**

- Supported ISO and localized Gregorian/Jalali date labels resolve by actual
  date to clickable journal links/backlinks/Related Pages and open the correct
  day (including renamed journal pages) without duplicate ordinary pages;
  equivalent labels resolve to the same day identity.
- Invalid/ambiguous dates and ordinary ISO-titled pages are never silently
  resolved, converted or hijacked; non-date labels and existing toolbar/manual
  references keep prior behavior; graph isolation, history/drafts and localized
  calendars remain intact.

**Required validation:** Rust date parser/conversion and core/FFI resolution,
materialization, leap/rollover, invalid/ordinary-page and history tests (added
in Batch 4; passed 2026-12-26); Android JVM/Compose for picker date guard and
link rendering/navigation; device checks for calendar display/click-through,
RTL/Persian and pre-existing links. Manual check `AND-060` (**Not run** until
requested).

### AND-JOURNAL-13 — Page-first toolbar order and ordinary-pages-only picker (P2, implemented locally in Batch 4; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-061` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** the Page action was not immediately visible on typical
phone widths without horizontal scrolling, and the Page picker could list
journal-day entries alongside ordinary pages.

**Expected behavior:** Page appears early enough in the default toolbar order
to be visible immediately on typical phone widths without horizontal scroll;
users retain full visibility toggles and drag/reorder customization, explicitly
customized order is respected, and only the untouched legacy default order is
safely migrated. The Page picker lists only ordinary pages/subpages (not
journal-day entries) with existing search/localized calendar matching, while
Today/Yesterday/Tomorrow and date shortcuts work independently and existing
search/page-link workflows stay intact.

**Priority:** P2.

**Status / evidence:** implemented locally in Batch 4 on top of `faef51f`
(2026-12-26). `JournalShortcut`/`JournalToolbarSettings` default order is now
`Page, Indent, Outdent, MoveUp, MoveDown, MoveFirst, MoveBottom, Todo, Today,
Yesterday, Tomorrow, SelectBlocks`. `JournalToolbarSettings.CURRENT_VERSION = 2`;
`restore(order, hidden, version)` migrates only the exact untouched legacy
default order when `version < 2`, preserving `hidden` and leaving custom orders
or version-2 explicit orders unchanged. `JournalToolbarPreferences` reads stored
`version` (default 1) and saves version 2. Pure `pagePickerChoices(pages, query,
calendar, locale)` in `PagePaths.kt` filters `journalDate == null` and usable
link titles, keeps `matchesCalendarPage` search/localized title matching, and
sorts by title; `JournalKeyboardTools` uses it for picker rows and keeps
Today/Yesterday/Tomorrow `linkJournal` behavior separate. Valid date label
creation is blocked with localized feedback via the Batch 4 date guard. JVM
tests: `JournalToolbarSettingsTest.defaultOrderShowsPageFirstAndMigratesOnlyUntouchedLegacyDefault`
and `PagePathsTest.pagePickerChoicesExcludeJournalDaysSearchTitlesAndSortOrdinaryPages`.
Android compile/JVM/instrumentation/device validation was **not run**; prior v24
CI `51383413273` covers `e123c16` only. Manual check `AND-061` remains **Not
run** in the [manual registry](../manual-acceptance.md#post-v24-preparation--batch-4-block-expansion-selection-references-journal-dates-page-toolbar-and-title-focus).

**Dependencies:** `AND-JOURNAL-10` (toolbar customization/options),
`AND-PAGES-05` (Page picker/search), `AND-PAGES-09` (date label guard),
`AND-PAGES-06` (ordinary page/subpage list). No schema or FFI change beyond the
Batch 4 date parser export.

**Files/components:** `JournalToolbarPreferences.kt`, `PagePaths.kt`,
`JournalKeyboardTools.kt`, `JournalToolbarSettingsTest.kt`,
`PagePathsTest.kt`.

**Acceptance criteria:**

- Default toolbar order shows Page immediately on typical phone widths without
  horizontal scroll; visibility toggles and drag/reorder continue to work;
  custom order is preserved while untouched legacy defaults migrate once and
  hidden choices stay hidden.
- Picker lists only ordinary pages/subpages matching search, never journal-day
  entries; Today/Yesterday/Tomorrow insert date links independently and date
  labels cannot create ordinary pages; RTL/Persian/large text remain usable.

**Required validation:** JVM order/migration and picker filtering tests (added
in Batch 4, not compiled/run here); Compose/instrumentation at narrow widths/
RTL/custom order; device checks. Manual check `AND-061` (**Not run** until
requested).

### AND-EDIT-06 — New-page title focus retention from a non-empty editing block (P1, implemented locally in Batch 4; Android validation pending)

**V25 CI update (2026-12-26):** Full CI [run `51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731) at source `12d5a9931cbda094ee23014cee2f7fd70b58731b` passed the JVM suite, compiled instrumentation (not executed) and built/validated the signed Profile v25 APK (`versionCode` 25) containing this change. Manual check `AND-062` remains **Not run**; the local-validation record below is preserved.

**Problem / scope:** the owner reported that opening the Page action from a
non-empty editing block left the new-page/title field unusable (focus/input
stolen or lost), while the empty-block case worked.

**Expected behavior:** when the Page picker opens from a non-empty editing
block, its title/search field obtains and retains focus and accepts keyboard
input through recomposition and background autosave; the editor must not steal
focus back while the panel is open. On successful creation/selection the link is
inserted exactly once at the saved cursor or verified selection and focus
returns to the same block; on cancel, failure or duplicate/date validation the
draft, cursor/selection and block focus are preserved. No duplicate pages,
repeated keyboard close/reopen or lost input; the empty-block case and native
editing/IME behavior remain unchanged.

**Priority:** P1 (blocking input regression in a core creation workflow).

**Status / evidence:** implemented locally in Batch 4 on top of `faef51f`
(2026-12-26). `EditingJournalBlock` gained `suppressRefocus: Boolean = false`
included in its refocus `LaunchedEffect(id, active, refocusTrigger,
suppressRefocus)` key so it does not pull focus back while the panel is open;
`outlineSection` passes `suppressRefocus = pagePanelFor == block.id`.
`JournalKeyboardTools` requests focus for the picker field with a bounded frame
retry loop (`withFrameNanos`) and shows the keyboard; `WorkspaceContent`
increments `refocusTick` when the panel closes via `onChoosingPageChange(false)`
so block focus returns, and resets panel state on external close/focus change.
`closePanel`/open paths bump `panelGeneration`, clear `linkTarget`,
`selectionTarget`, `cursorTarget`, `pendingChoice`, `applying`, errors and
query, preventing stale async creation/application; `creatingPage`/`applying`
guards and date/duplicate validation prevent duplicate pages. Cancel preserves
draft/cursor/selection; success applies through `insertAtSelection` or guarded
`replaceRange` exactly once. New Compose instrumentation tests in
`JournalRemovalFocusTest.kt`:
`journalPagePickerFromNonemptyBlockKeepsTitleFocusAndCancelRestoresDraftCursorAndIme`,
`journalPagePickerFromEmptyBlockFocusesTitleCancelRestoresEmptyBlockAndIme` and
`journalSelectionPageLinkPreviewsReplacesOnlySelectionAndRestoresBlockFocus`
(two cancel rounds and create preview/confirm/saved selection/IME). Android
compile/JVM/instrumentation/device validation was **not run**; prior v24 CI
`51383413273` covers `e123c16` only. Manual check `AND-062` remains **Not run**
in the [manual registry](../manual-acceptance.md#post-v24-preparation--batch-4-block-expansion-selection-references-journal-dates-page-toolbar-and-title-focus).

**Dependencies:** `AND-EDIT-02` (focus/IME handoff), `AND-PAGES-05` (Page panel
and replacement flow), `AND-PAGES-08` (selection replacement snapshot),
`AND-JOURNEYS-01` (page action discoverability), `AND-JOURNAL-13` (Page-first
toolbar). No schema change.

**Files/components:** `JournalEditControls.kt`, `WorkspaceContent.kt`,
`JournalKeyboardTools.kt`, `JournalRemovalFocusTest.kt`.

**Acceptance criteria:**

- The picker title/search field gets and keeps focus with active keyboard/IME
  when opened from a non-empty editing block, despite recomposition/autosave;
  empty-block creation and native editing are unchanged.
- Success inserts/replaces exactly once at the saved/verified target, clears
  the panel and returns focus to the same block; cancel/failure/duplicate/date
  validation preserves draft/cursor/selection without duplicate pages or
  keyboard flicker/repeated close/reopen.
- Rapid repeated actions and stale panel/async results cannot double-apply.

**Required validation:** Compose/instrumentation focus/cancel/selection/IME
tests (added in Batch 4, not compiled/run here); controller tests for guarded
apply/staleness; real-device keyboard/IME checks from non-empty and empty blocks,
duplicate/date validation and rapid taps. Manual check `AND-062` (**Not run**
until requested).

### Batch 5A — six v25 owner follow-ups

Implemented locally on `feature/android-native` above docs-only `2e67d4fad2c6f78f49547a05f082373197190013`.
ARM64 assembly now passes on the isolated CORE-12 review branch; emulator and
device execution are pending, and none of these tasks are closed.
The owner's observations apply to v25, not to the Batch 5A patch. Full CI run
`51956135731` applies only to `12d5a9931cbda094ee23014cee2f7fd70b58731b`.
See [regression coverage](../testing.md#batch-5a--local-implementation) and
[manual checks](../manual-acceptance.md#android-batch-5a--v25-owner-follow-ups).

| Task | Local implementation and scope |
| --- | --- |
| `AND-JOURNAL-14` — RTL editing controls (new; extends `AND-JOURNAL-10`, `AND-HIST-01`, `AND-EDIT-03`) | The app layout direction controls Undo/Redo order and arrow orientation, and the directional indent/outdent artwork on keyboard and selection surfaces. Block text direction does not control these icons. Keep actions, accessibility and history unchanged. |
| `AND-JOURNAL-13` — Page visibility follow-up | Page was still not visible in v25. A one-time persisted preference repair puts it at the visible start, even for an existing custom/hidden Page. Other actions retain their relative order and visibility; subsequent Page reorder/hide remains authoritative. Picker scope stays ordinary pages/subpages; date and selected-text flows are unchanged. |
| `AND-JOURNAL-11` — tall-day inertia follow-up | In v25 a tall day could stop on finger release. Batch 5A uses native decay bounded by the current day for an interior gesture, with geometry from the live list. Only a separate boundary gesture may navigate; Continuous keeps the 20% release-velocity reduction. This is not a delayed-crash fix. |
| `AND-EDIT-07` — Enter viewport anchoring (new; extends `AND-EDIT-02`, `AND-JOURNAL-08`/`09`) | Enter sometimes moved the new active item to the top in v25. Preserve lazy row identity during the focus handoff, avoid scrolling to a stale item index, and reveal a clipped or offscreen Enter target at the nearest edge. Leave subsequent caret/IME movement to native input. No change to insertion/split or edit history semantics. |
| `AND-PAGES-05` — inline link appearance follow-up | Render resolved titles with the mint accent and medium weight, without a permanent background, underline or brackets. Completed tasks keep their line-through; link target IDs and raw editing syntax are unchanged. |
| `AND-PAGES-04` — ancestor breadcrumb follow-up | Show source and ancestor links above nested matching blocks using real graph IDs and parent links. Existing navigation reveals the source outline path without editing. Preserve order and independent read-only descendant disclosure. No schema change. |

### Owner-approved future features — planned, not started

- **`AND-TEMPLATE-01` — per-graph Daily Templates.** Optional editable Focus,
  Tasks and Notes, including nested blocks and TODOs. A new day shows a transient,
  immediately editable preview; opening/browsing persists nothing. The first
  meaningful edit or Quick Capture atomically materializes one tree plus the
  user's change. Existing and previously cleared days are excluded; reopen,
  retry, concurrent creation and switching graphs must not duplicate or leak
  data. Preserve current calendar/RTL requirements. Review lifecycle/storage
  semantics with shared-core before schema work.
- **`AND-ATTACH-01` — block attachments.** Plan multiple files per block via
  Attach; make graph-owned copies and leave originals untouched. Provide file
  name, size, open and remove controls. Review durable attachment identities,
  safe storage, integrity, deletion/backup and future Sync compatibility before
  changing storage or schema.
- **`AND-TAGS-01` — block tags.** Plan multiple custom hashtags per block via
  `#` typing and the block menu, reusable presets (Important, Work, Idea), and
  search/filter. Priorities Low/Medium/High keep their separate semantics. Review
  shared-core/Sync compatibility and reuse existing models where feasible before
  proposing storage or schema changes.

No template, attachment or tag storage/schema work is approved for Batch 5A.
`SYNC-01` and the delayed Journal scrolling crash (`AND-JOURNAL-02` / `AND-037`)
remain explicitly deferred.

### CORE-12 — Canonical Android migration history and shared search (P1, isolated candidate)

Owner scope correction: Android is the only pre-integration data upgrade target.
Retain Android migrations 1–11 verbatim and append desktop substring search as
migration 12. Reject legacy desktop v11 safely; use a fresh path for a compatible
desktop graph. See [architecture](../architecture.md#canonical-schema-12-integration-candidate)
and [backup/rollback](../data.md). Keep the candidate isolated until independent
adapter and data preservation checks are reviewed. Host fixture upgrades and
draft recovery passed for both historical Android revisions. After the first
Full CI compile failure on the isolated branch, the focused reveal fix passed
[Full CI `52218407115`](https://github.com/azhidev/graphdesk/actions/runs/52218407115)
at `b8eb11a227f40f51ec133d44c400cf7ca5c3b6a9` (ARM64 JVM tests, app and
instrumentation assembly, and app signing, not instrumentation execution).
The dedicated review-only API 35 x86_64 gate reached hosted KVM access
preflight in [run `52224561099`](https://github.com/azhidev/graphdesk/actions/runs/52224561099)
but failed before assembly at emulator setup (exit 127). The explicit SDK
emulator/image installation then succeeded in
[run `52224899750`](https://github.com/azhidev/graphdesk/actions/runs/52224899750),
but emulator preflight still exited 127 before assembly.
[Diagnostic run `52225252734`](https://github.com/azhidev/graphdesk/actions/runs/52225252734)
confirmed that QEMU could not load `libpulse.so.0`. The owner approved adding
`libpulse0` on the disposable hosted runner only. The local guest has no
Android SDK and cannot open `/dev/kvm`.
[Emulator run `52225904687`](https://github.com/azhidev/graphdesk/actions/runs/52225904687)
then passed the hosted acceleration check in all three legs. Its `e4c62c0` leg
failed later in the combined build-and-execute step; phase diagnostics are now
reported in Checks. The `b6de9c8` leg reached fixture loading but stopped at the
historical activity launch assertion, before any candidate package update.
[ARM64 Full CI `52225904682`](https://github.com/azhidev/graphdesk/actions/runs/52225904682)
passed at the same `66fb17151ca79e3291108b86545504d150de4298` revision.
The next [emulator run `52228256664`](https://github.com/azhidev/graphdesk/actions/runs/52228256664)
at `39e56a1b6da9921bbf2c4accf379243f80513e3b` includes the revised historical
launch check and class/method reporting; the prior suite leg failed without
public method outcomes. No emulator approval has been established.
The pending gate includes both historical v11 graph/private recovery fixtures,
an in-place package update with fixtures loaded into the historical install,
and Batch 5A instrumentation. Physical-device backup/restore and upgrade,
real IME/RTL/TalkBack and gesture performance are still separate acceptance
requirements. CORE-12 remains open for owner review.
See [executed evidence](../testing.md#canonical-schema-12-candidate-core-12) and
[`CORE-12-M01`](../manual-acceptance.md#canonical-schema-12-candidate--review-gate).

**Hosted emulator recovery update (2026-12-29, source
`4ef4660fc57b227289bd4ef15b98dc6f63fb2301`):** the isolated review branch passed
the Android internal test build
[run `52473302702`](https://github.com/azhidev/graphdesk/actions/runs/52473302702)
and all five disposable API 35 x86_64 emulator legs in
[run `52473302666`](https://github.com/azhidev/graphdesk/actions/runs/52473302666):
`suite` (`18/18` focused instrumentation methods), `v25-b6`, `v25-e4`,
`b6-open`, and `b6-incompatible`. The shipped v25 baseline
`12d5a9931cbda094ee23014cee2f7fd70b58731b` was exercised with exact `b6de9c8`
(v2 recovery) and `e4c62c0` (v3 recovery) fixtures through real in-place package
updates; candidate graph v11→v12 and recovery v2/v3→v5 upgrade/reopen/recovery,
42 graph and 3 recovery table comparisons, integrity/FKs, time records,
receipts, drafts/notes and search backfill all passed. The compatible b6
single-page fixture injection and rich-fixture OpenFailed/Conflict proof also
passed. The exact `e4c62c0` source cannot build unmodified (`revealFocused`
unresolved at `WorkspaceContent.kt:1733`) and was never assembled/executed; its
exact fixture is covered through v25 baseline plus candidate upgrade, while the
b6 open proof is separately labeled fixture injection. Android runtime
migration/recovery are automatically verified only on this hosted x86_64
emulator with synthetic fixtures, not on a physical ARM64 device or manual
acceptance; `CORE-12-M01` remains **Not run on device** and CORE-12 remains open
for owner review. See
[executed evidence](../testing.md#canonical-schema-12-candidate-core-12).
`AND-TEMPLATE-01` and durable journal-day lifecycle work follow only after this
gate; `SYNC-01` stays deferred.

### SYNC-01 — Local-first multi-device Sync (P0, design in progress)

**Owner decision update (2027-01-01):** Promote Sync to the first product
priority, to enable actual daily use across Android and desktop with offline
local storage on each device. A private always-on cloud relay is the final
chosen pilot transport; Google Drive may be considered separately for backup.
End-to-end encryption from the first real synced graph was explicitly approved.
See the [security/causal protocol ADR](../sync-protocol-adr.md). Use the shared Core domain and
transport-independent protocol; do not synchronize raw open databases/sidecars.
See [Sync design and staged acceptance](../sync-design.md). The user's broad
Android manual feedback was positive, with refinements still open; this is not
specific native or migration acceptance.

**Status:** design in progress, transport choice approved. The [preliminary
Core writer inventory](../sync-writer-inventory.md) is recorded; static audit
only, not full executable writer coverage. The [test-only Core transaction probe](../sync-core-probe.md) passed 4 Rust/9 contract checks on an earlier trigger harness. The follow-up introduces a private explicit Graph/Editor transaction hook (default NoCapture); 233 Core/66 FFI/9 contract checks passed. The [standalone authenticated envelope candidate](../sync-crypto-candidate.md) passed all 7 initial checks; pinned-lock retest and RustSec scan passed, not linked to Android. A [local opaque Relay candidate](../sync-relay-candidate.md) passed five initial checks; pinned-lock retest passed; [bundled SQLite security gate](../sync-sqlite-security.md) patched candidate (rusqlite 0.41.0/libsqlite3-sys 0.39.1) passed 233 Core/66 FFI checks; Relay patched candidate passed 5 tests + RustSec scan. Both matching security locks pinned and retested; native acceptance pending. The [test-lab encrypted end-to-end probe](../sync-e2e-probe.md) connects Core, crypto and Relay; both E2E tests and all seven suite tests passed with the advisory scan. Exact independent integrated lock pinned and locked retest/RustSec scan passed; no Android feature activated. The [typed mutation and enrolled writer candidate](../sync-typed-mutation.md) adds a versioned block-text payload to Core and a disposable-only writer fence; 236 Core/66 FFI/9 contracts, 3 additional fence and 7 Relay/E2E tests passed; advisory scan passed with one unmaintained chrono warning. No native acceptance. The isolated [reference contract model](../../tests/sync-contract-spec/README.md)
passed nine synthetic tests including all 24 delivery orders; it does not exercise
GraphDesk production code or E2EE. Protocol, encryption/
trust model, conflict rules and shared migration/FFI changes require review
before implementation. No production Sync code, schema migration, account access, user graph
mutation, desktop merge, deployment or release performed here. Agent1 retains
Desktop ownership; do not treat the CORE-12 desktop and Schema 17 Android
candidates as interchangeable or mixed-version compatible. Preserve canonical
history and both substring search and time tracking. Real-data sync must wait
for tested backup/restore and compatible client versions. Begin with disposable
two-client fixtures and shared Core mutation inventory.

**Acceptance:** milestone sequence SYNC-01A–E in the design record; atomic
durable outbox/apply, stable identity and idempotency, deterministic/visible
conflict handling, offline/reconnect/delete/retry/restore, explicit graph and
device enrollment, verified encryption and narrow authorization, preservation of
data and local-only recovery/IME behavior. No completed or released claim until
specific tests pass.

**Historical decision (2026-12-24; superseded for priority and design
2027-01-01):** Sync was deferred while reconciling incompatible migration 11
histories. The migration scope was superseded by CORE-12. Original no-merge,
no-unreviewed-migration and data-preservation boundaries remain; AND-NAV-05
was reconciled into SYNC-01 and its historical ID is not reused.

### AND-NAV-05 — Sync screenshot follow-up (superseded/reconciled into SYNC-01; ID not reused)

This historical placeholder is reconciled into **`SYNC-01`** (deferred by owner
2026-12-24; design reactivated 2027-01-01). Its scope — desktop/Android migration 11 history
reconciliation, preserving substring search/time tracking/existing graph data,
and shared Rust core design before Sync implementation — is recorded once under
`SYNC-01`; no duplicate Sync task or implementation is created here. `AND-NAV-05`
remains as a non-reused historical ID and must not be assigned to another task.

## Owner checklist reconciliation (recorded 2026-12-24)

The owner checked off six items in a checklist. Exact build/source commit, APK
variant/hash, Android version, device model, locale/keyboard and test date were
not supplied and remain unknown. These are **owner checklist observations
only**, not agent-executed checks, not a new requested manual batch and not
blanket device acceptance; no item below is upgraded to formal `Passed` or
closed, and all existing historical pass/failure/pending evidence remains
scoped to its own build and is preserved.

| Owner checked-off item | Existing entry / scope | Reconciliation and evidence boundary |
| --- | --- | --- |
| Normal / Day-by-day mode switching | `AND-JOURNAL-05` (`AND-029`/`AND-036`; and `AND-JOURNAL-02` scroll behavior) | Checklist observation recorded with unknown build/locale/device/date. Preserves v21 live-switch failure, signed v22 `AND-029` **Awaiting feedback**, v23 `AND-036` **Not run** and v24 `AND-037` **Not run**; does not close or mark them Passed. |
| First-top-scroll header reveal | `AND-JOURNAL-01` / `AND-JOURNAL-05` (`AND-035`; `AND-041` separately) | Preserves the v23 owner-reported `AND-035` two-gesture header-reveal pass (already scoped, metadata unknown) as its own result; the new checklist has unknown build/scope and does not validate v24 `AND-041` or any other check. |
| Empty ordinary-block Backspace | `AND-EDIT-02` (empty-block removal/focus/IME; `AND-009` manual context) and `AND-EDIT-04` (empty TODO specifically; local Batch 2A implementation, pending validation) | Checklist observation does not overwrite the v19 Backspace failure or prove v24 IME continuity (`AND-039` **Not run**); empty-TODO Backspace remains unaccepted (`AND-046` **Not run**; `AND-EDIT-04` has local Batch 2A implementation only). |
| Completed-task filter | `AND-JOURNAL-04` (`AND-027`; menu built on `AND-JOURNAL-01`) | Checklist observation recorded with unknown build/device/date; `AND-027`/device visual/behavior checks, hidden-parent/selection/draft/IME edge cases and v21 history remain as recorded, not marked Passed or closed. |
| Related blocks on pages | `AND-PAGES-01` / `AND-PAGES-02` / `AND-PAGES-03` and manual `AND-011` (Related Pages on Journal and ordinary pages) | Checklist observation does not upgrade `AND-011` (**Not run**), validate newest-first ordering (`AND-044` **Not run**), or satisfy nested-child follow-up `AND-PAGES-04` (implemented locally in Batch 3; manual `AND-053` **Not run**). |
| Refactoring | No standalone task ID; shared implementation-maintenance work is covered within active entries (`AND-EDIT-02`, `AND-PAGES-02`, `AND-JOURNAL-10`, etc.) | Checklist lacks scope/diff/acceptance/build evidence; no duplicate "refactoring" task or broad architecture-complete claim is created. Any concrete refactor must be scoped to the affected existing task before implementation/validation. |

The owner checklist is not evidence for Batch 1 (`c088a21`), Batch 2A,
Batch 2B, Batch 3 or v24 checks, and it does not replace the `AND-042`–`AND-045`,
`AND-046`–`AND-048`, `AND-049`–`AND-052` or `AND-053`–`AND-057` **Not run**
statuses or the historical records in the
[manual acceptance registry](../manual-acceptance.md#owner-checklist-reconciliation--recorded-2026-12-24).

*Deferred crash investigation (recorded 2026-12-24):* the delayed Journal
scrolling crash remains **unresolved**, recorded as **not reproduced / no trace
supplied** under existing `AND-JOURNAL-02` and `AND-037`; the owner deferred
investigation. Batch 1 and this documentation task do not claim a crash fix or
close the issue.

## Candidate #6 — Android Tasks

**Implementation scope**

- An independent Tasks page with A/B/C priority filters and chronological
  date ordering.
- Breadcrumbs that show task context and support navigation.
- Inline task edits with guarded Undo.

**Validation status**

Isolated candidate commit 55ced263d4516b72d8703585324f4d10a26ca7fd passed CI run 52916997020: Core 204 passed, 1 ignored; FFI 60 passed; signed Profile APK produced. Manual device acceptance is pending; this candidate remains unaccepted.

**2026-12-31 Olive phase 3a — Tasks presentation (owner-approved):**
Actual GPT-6.3 Astra on Runflare produced three exact Android-source/resource
changes in [8a2a2b7](https://github.com/azhidev/graphdesk/commit/8a2a2b78a78961eb4b1420bf39cff8459710a34b).
Independent status Open/Completed/All and priority All/A/B/C/No priority
controls default to Open/All priorities with 48 dp targets and wrapping.
The canonical returned order and cursor are preserved; adjacent date groups
use the selected civil calendar, including English/Jalali and Persian/Gregorian.
Task date-basis/approximate labels are explicit; breadcrumbs isolate mixed
scripts, preserve exact block navigation, and do not infer ownership by text.
Existing session, revision, editor, undo, recovery, and mutation guards are
retained. No schema, FFI/Core, desktop, persisted theme or unrelated screen
changes in this phase.

**Automated validation:** [host CI 52998530366](https://github.com/azhidev/graphdesk/actions/runs/52998530366)
passed 66/66 FFI and 85/85 selected JVM tests, signed Profile v25 APK
artifact 18344865174, SHA-256
`fbb5719a2b8d3698d156249463dd8f58d65816e6648f2620695aecb06910b28a`
(verified downloaded ZIP SHA-256
`2d14413bd621f08cfc7e79891ddf2f63abf5cbc171ecbb69b2d62194a99e3004`).
[Emulator 52998530395](https://github.com/azhidev/graphdesk/actions/runs/52998530395)
passed 29/29 non-skipped tests, including both seeded Tasks scenarios verifying
date order, actual independent filters, and exact source IDs with duplicate
mixed-script tasks. Evidence artifact 18343049635 contains all 12 component
screenshots (four Tasks at 320x640, examined), raw logs and two launch shots.
English light fixture status-bar contrast is not full-shell acceptance;
legacy approximate-date fixture and direct user-device/manual editing acceptance
remain open. Keep the existing safety note: same-package startup may open or
migrate the previous graph, so use a separate test graph/device or compatible
emulator pending migration acceptance. No main merge or release. Next: Habits,
Time and Settings/shell.

**Integration dependency**

Schema 16 is provisional. Coordinate the schema version and migration history
with other pending changes before integration.

## Olive phase 3b — Native Habits presentation

Actual GPT-6.3 Astra on Runflare produced three exact Android-source/resource
changes in [f55c3db](https://github.com/azhidev/graphdesk/commit/f55c3dbbc6e68e16f01b497a43863fa06900ca04).
Active/archived segmented views, compact real due/schedule and negative habit
states, completion/lapse and interval actions, focused history/detail with real
reports, archive/restore and explicit corrections. Preserves existing graph-local
activation, disabled/empty/error states, mutation/retry and page/session/revision
guards; no fake streaks, counters or computed deadlines. Localized calendar/time
and bidi isolation; 48 dp targets. No Core, FFI, schema, desktop or other screen
changes in this phase.

**Automated validation:** [host CI 53005335685](https://github.com/azhidev/graphdesk/actions/runs/53005335685)
passed 66/66 FFI, 85/85 selected JVM, signed Profile v25 artifact 18347261622
(verified APK SHA-256 `af148540df9da4214ba4723e63117e7307ca8961729c3bdd11fdf470e0575e4d`,
ZIP SHA-256 `4bb692f15a58f9f89c737b3c08d644fcba29ce8eae19109ed3f304e5a76476bb`).
[Emulator 53005335577](https://github.com/azhidev/graphdesk/actions/runs/53005335577)
passed 31/31 non-skipped instrumentations including two real seeded Habits
scenarios (positive/negative/archived, exact report/detail ID, localized
active/archive, lapse confirmation cancellation with no write). Evidence
artifact 18347740249 SHA-256 `cb51a113c76d0ac67e71ef04bb7e76c937601073a5194bb30a43672c2ce3cccd`
contains 18 component screenshots, logs and launch evidence. Six Habits shots
examined at 320x640; English list frame captured loader before real rows
appeared while Persian list and both history/archive frames showed actual
data. Retake English fixture during the next planned emulator batch rather
than rebuilding solely for a screenshot. Physical/manual acceptance remains
open, as do direct journal schedule to exact habit-detail routing (evaluate
stable ID availability in shell phase) and existing migration safeguards.
No main merge or release. Next: Time Tracking, settings and navigation shell.

## Olive phase 3c — Native Time Tracking presentation

Actual GPT-6.3 Astra on Runflare produced five exact Android source/resource
changes in [2a47529](https://github.com/azhidev/graphdesk/commit/2a4752997ae615d39b0a053ef8ffac757c633e65).
The native overview/history, independent running cards and end controls,
manual interval dialog, calendar/zone context, and report charts/filters
follow the approved Olive vocabulary while preserving real tracker data,
independent concurrent intervals, session/revision checks, validated manual
edits, report zone and calendar semantics, and existing persistence. Mixed
scripts and date/time fragments are isolated and targets remain accessible.
No Core/FFI/schema/Desktop change.

**Automated validation:** [host CI 53013890282](https://github.com/azhidev/graphdesk/actions/runs/53013890282)
passed all 66 FFI and 85 selected JVM tests. Signed Profile v25 APK
artifact 18348644537, verified APK SHA-256
`ed6af11f3a3a9747d5bccd865316492b1fdc85fb263098dfbbe9155803d309b9`
and ZIP SHA-256
`6e05fbbf20851fae365c0c08155f5b58aa36ef13b1b410a9f2d17b2a1bc88ad9`.
[Emulator 53013890302](https://github.com/azhidev/graphdesk/actions/runs/53013890302)
passed 36/36 non-skipped instrumentations including two seeded native Time
scenarios, two independent timer action tests and report filter selection and
clear without additional report reads. Production unchanged during test-only
fixes to legacy timer callers, isolated duration semantics and workflow trigger.
Both gates used exact candidate 3b3bb2f2b6baeea124955a713c02acd121e8d02e.
Evidence artifact 18350712882 verified ZIP SHA-256
`edd972b2119079b2b2ebba3d08d36c4c18a7290a9a468686f11912cedf955b19`: eight
320x640 English/Persian Time frames inspected. Overview, history and report
show seeded real content; manual dialog frames caught transition, and English
Habits list retake still showed loading. Retake after settled render within
the planned final combined test; no separate release solely for screenshots.
Exact cross-midnight report-zone totals and full workspace navigation, physical
device and migration acceptance remain open. No default branch merge or
release. Next: final Settings and navigation shell, combined signed test APK.

## Olive phase 4 — Native Settings, navigation shell and combined APK

Owner-approved Olive presentation is implemented in the isolated Android pilot:
Journal, Pages, Tasks, Habits, Time, Settings and navigation shell. Actual
GPT-6.3 Astra on Runflare produced the six scoped Android source/resource
changes in [338dfd9](https://github.com/azhidev/graphdesk/commit/338dfd9238010afc69f2464c2ff93fef01c2df3d);
[corrected a643761](https://github.com/azhidev/graphdesk/commit/a6437616ce5f638b479d8d5492cff9acf7cb0c2f)
increases menu/Settings hit areas to 48 dp and updates exact bidi drawer fixture.
The active-graph Settings route is full-page with daily template and graph
management child routes, real Back to the prior destination, and scoped
session/draft/write/graph-switch guards. Existing theme/language and compact
Journal options remain graph-local; explicit calendar choice is app-wide.
Writing follows Android device text size (not a simulated in-app slider).
Daily Template remains off by default, graph-scoped with explicit enable and
save, and preview does not materialize until accepted first input. Pages
exclude Journal by default and include them only through the filter; creation
descending and real task/date ownership remain intact. No Core/FFI/schema,
desktop or default branch merge/release.

**Combined test candidate:** exact a6437616ce5f638b479d8d5492cff9acf7cb0c2f
passed [host CI 53021528766](https://github.com/azhidev/graphdesk/actions/runs/53021528766)
66/66 FFI, 85/85 selected JVM and signed Profile APK v25. Artifact 18353426172,
APK SHA-256 `7638fb2213f4d5f51e223a8a3be761a2e663d54a85b062b4e70212742c6279e0`,
ZIP SHA-256 `faa2619bf9b15afc1d90faea69bfd7274efcb3fd52fd73c0964cd56c67f64107`,
expires 2027-01-07T19:05:04Z. Download from the public artifact link was
independently verified HTTP 200 and same ZIP digest:
https://nightly.link/azhidev/graphdesk/actions/artifacts/18353426172.zip

[Emulator 53021528654](https://github.com/azhidev/graphdesk/actions/runs/53021528654)
passed 44/44 non-skipped instrumentations: prior 36, five retained presentation
tests, independent real midnight/zone report projection test (30m/30m Tehran
versus 60m/0m UTC, unchanged History), and two actual GraphWorkspace EN/light
and FA/dark fixture tests for Settings, independent calendar/language, opt-in
template dirty discard and Back, graph list, settings scopes, dirty note guard
and return to Pages. Evidence artifact 18353317792 verified ZIP SHA-256
`33138c653e33cd34e08f763ea61e2e22c5b3eb65dd15ce3898a77a9db5176ef2`
contains 34 component/native shell screenshots plus two launch screenshots
and logs. Eight Settings/shell frames inspected at 320x640, English/Jalali and
Persian/Gregorian, and settled re-captures confirmed actual English Habits rows,
both Time dialogs, Persian Tasks and English Journal. Full real-device theme,
IME, TalkBack and 200% font acceptance remain open. The fixture verifies graph
preference scope and graph-list navigation, not a physical two-graph switch
roundtrip; manual two-graph scope and graph upgrade acceptance remain open.
Scheduled habit exact detail from Journal is deferred until a safe stable-ID
route exists, no name matching or Core change. Do not install on the main
phone with an existing graph before verifying migration and backup/recovery
readiness; package startup may automatically open/migrate existing data.
Use a separate disposable graph/device or compatible emulator. Candidate
is test-ready, not a production release or default-branch integration.

## Candidate #7 — Android Journal Daily Template preview and first input

**Implementation:** isolated Android-first candidate; provisional schema 17.
Read-only eligible empty-date classification, persistent exclusion after user
clear/delete, and atomic template plus first edit/capture with exact retry receipt.
Android previews render transient nodes for eligible empty dates; navigating,
focusing or blank/unchanged input does not materialize them. Fresh configuration
is disabled, user activation is explicit, and existing layout/activation is
preserved. Quick Capture uses durable immutable requests for notes and TODOs,
with verified ordinary append and explicit retry/review. No desktop changes.

**Validation:** source changes reviewed and exact patch application checked;
Core/FFI library test execution, Android unit tests, instrumentation compilation
and signed Profile APK are pending isolated CI. Native device acceptance remains
pending. Do not test on a real graph or treat schema 17 as a released migration.
Interruption recovery: version-2 atomic template recovery records preserve
verified later text/caret (including blank edits), read version-1 records, and
require matching durable editor recovery capture before cleanup. Uncertain
handoffs retain explicit review; changes in flight before verified storage
remain vulnerable to process interruption. Focused controller, editor, and
Android storage tests are authored; execution and native acceptance remain pending. Keep schema integration coordinated
with desktop without merging or changing the main branch.

## Deferred and out of scope

Without a new decision, defer: import/export and automatic backups (separate from existing manual backup
validation), Routines, third-party plugin execution/distribution, true Jalali
recurrence, per-block time records and cross-page moves (see prototype gates
G5/G7), and new schema migrations not required by an approved task. Time
Tracking stays graph-local with no journal integration, reminders or reporting
in v1.

- **`SYNC-01` (P0 design reactivated 2027-01-01):** private always-on cloud
  relay first; Google Drive only a potential backup option. No Sync implementation or unreviewed migration yet;
  see [design](../sync-design.md). Canonical history remains under `CORE-12`.
  Reconciles `AND-NAV-05` (historical ID, not reused).
- **Delayed Journal scrolling crash (unresolved, deferred):** remains attached
  to `AND-JOURNAL-02`/`AND-037` as **not reproduced / no trace supplied**; not
  investigated or fixed now and must not be marked fixed or closed.
