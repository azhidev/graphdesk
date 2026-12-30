# Testing and compatibility evidence

Current human/native acceptance statuses and owner feedback live in the
[canonical manual acceptance registry](manual-acceptance.md). The records below
are historical execution evidence, not a competing current-status queue.

## Automated checks

### Canonical schema 12 candidate (`CORE-12`)

Candidate only (2026-12-27; Ubuntu 24.04, Rust 1.99.1, WebKitGTK 2.52.6):
this evidence applies to the candidate commit containing this record, based on Android `e4c62c020fd9ae925181448629fedb8c4f73962b`
and the desktop feature changes through `ef6bf76`. The existing Android,
desktop and integration branches are not advanced. Android migrations 1–11
matched the base byte-for-byte; migration 12 matches the legacy desktop
substring index SQL byte-for-byte. The legacy desktop history is rejected,
not an alternate accepted prefix. Graph upgrade and the separate private
recovery store upgrade were tested only with disposable data.

The candidate test coverage includes late DDL/backfill rollback at v11,
closed Android graph and recovery backup copies, preservation of identity,
links, tasks and tracker receipts, enabled extension documents, v10 managed
and non-managed fixture upgrades, fresh graph creation, search indexing and
Tauri/Android adapter boundaries. The production Android Studio/Gradle and
native UI review gates are separate from host suite results. See
[`CORE-12-M01` / `CORE-12-M02`](manual-acceptance.md#canonical-schema-12-candidate--review-gate).

`python3 -B tests/core12_history.py` built the actual historical Android Rust
sources `b6de9c8` and `e4c62c0` in independent Cargo target directories. Each
generated five pages (two dated journals), seven blocks including a
three-level outline and TODO/Done, three resolved references, mixed
Persian/English text, a habit/event, extension state, one activity, two
intervals with three request receipts, and two pending drafts. Only closed
copies were opened by the candidate Android `GraphLibrary`.

For **each** source, every original row across **42 graph tables** and
**3 recovery tables** matched on upgrade and again after reopen (graph
history compared through v11; original columns compared for private v2/v3
→ v5). Both copies passed integrity and foreign-key checks. The host Android
adapter rediscovered and applied both draft types, preserved plain versus
TODO intent, rejected a concurrent library owner, and reopened without
duplicate first-note blocks or stale acknowledged drafts. Both search APIs
found backfilled results; an update removed the old substring posting and
added the new one. SHA-256 of both historical originals stayed unchanged.
No device or personal graph files were used.

Separate Rust fixtures inject a late graph backfill failure and a recovery
table-rebuild failure, then verify rollback and retry after correcting the
injected fault. A legacy desktop WAL-mode fixture is rejected with a typed
error and unchanged main-file bytes/no new WAL frames. SQLite may create
empty coordination sidecars during read-only inspection; no legacy desktop
conversion is supported.

The locked/offline host suites passed 182 `graph-core` tests (one existing
developer-only benchmark ignored), 58 `graph-ffi` tests, and 48 desktop Rust
tests under Xvfb (including mock Tauri IPC for substring search and shared
tracker data). Desktop Svelte check (zero errors/warnings), 240 Node editor
tests, 49 Python/SQLite checks, and the Vite production build passed.

A native desktop debug-profile build with `tauri/custom-protocol` and embedded
production assets passed the automated `--editor-batch4` and `--m12-1` WebKitGTK
smokes on isolated Ubuntu/Xvfb. These covered search-to-source, editing,
private capture under a SQLite writer lock, restart/recovery, and history.
An initial M12.1 run pasted before the new row was ready; the fixture now
waits for the persisted row before sending the next input. A retest failed
while writing a screenshot on a full disk and passed after regenerable build
cache cleanup. This is not manual desktop/Wayland/IME acceptance.

Android Gradle exited before starting (`JAVA_HOME` unset, no `java` on `PATH`);
Android JVM, app/instrumentation assembly, instrumentation execution, and a
disposable native device upgrade were not run. No previously recorded APK
evidence applies here. These are blocking for final integration approval.

**Isolated Android review attempt (2026-12-27).** Local branch
`review/core-12-candidate` was created at the reviewed candidate
`932526d3d13433413d91fe68210242abfb4e449f`. The initial push to
`https://github.com/azhidev/graphdesk.git` stopped because this session had no
usable GitHub authentication. The remote review ref was still absent; there
is no CI run or APK artifact. The internal build workflow is absent from the
default branch, so an exact review-branch push trigger is prepared locally to
run the same Full CI job without using the tagged release workflow. No local
JDK, Android SDK/ADB, or usable KVM was available.

After Git access was restored, the isolated branch was pushed at
`5926b7153c14ec799032b85b8086e4d520d0eed9`. Full CI
[run `52174537722`](https://github.com/azhidev/graphdesk/actions/runs/52174537722)
failed in `:app:compileDebugKotlin`: `WorkspaceContent.kt:1733` still called
`revealFocused` after the Batch 5A Enter change inlined the implementation.
The focused follow-up shares the existing reveal logic with the reorder
path and reads the latest displayed-row index after layout; it does not
change the Enter-specific viewport policy. The fix is pending CI revalidation.
JVM/instrumentation, signing and upload did not complete; the run published
no APKs. No fixture injection or in-place Android upgrade has run. The host
fixture results above do not substitute for device or emulator checks.

**Full CI revalidation.** [Run `52218407115`](https://github.com/azhidev/graphdesk/actions/runs/52218407115)
passed for `b8eb11a227f40f51ec133d44c400cf7ca5c3b6a9`: ARM64 JVM tests,
Debug/Profile and instrumentation APK assembly, and the existing app signing
workflow. This was not an instrumentation run.

**Disposable emulator gate (instrumentation not yet executed).** The separate review-only
workflow uses a standard Ubuntu 24.04 GitHub-hosted runner, requires accessible
`/dev/kvm` and usable emulator acceleration, and boots a disposable API 35 x86_64
image (min SDK 26, target SDK 35). `-PgraphdeskEmulatorAbi=x86_64` enables only
Debug and its instrumentation, with separate Gradle, native and binding outputs
from ARM64. The gate uses the existing pinned project toolchain, a disposable
Debug signer, and no production signing secrets or APK uploads.

The suite leg runs the existing instrumentation tests and explicitly checks that
the reorder focus reveal, Enter positioning, long-day inertia, RTL toolbar and
IME handoff regressions ran. The two upgrade legs build historical APKs for
`b6de9c8d072821cfd12c56bc9cce4633ea19d981` (versionCode 1, plain first-note draft)
and `e4c62c020fd9ae925181448629fedb8c4f73962b` (versionCode 25, TODO draft).
The proposed path **injects host-generated fixtures from those exact historical
sources into the historical installation**, launches it, then performs an actual
same-package, same-signer `adb install -r` with no data clear. It does not create
the original fixture through the historical Android UI. Case results are to
include retained sandbox data, `MainActivity` open, Kotlin/UniFFI calls through
JNA and `graph_ffi`, logical snapshots and SQLite integrity/FKs before and after
reopen, and search, conflict, draft recovery and replay checks. The workflow
summary records actual instrumentation class/method outcomes, not assembly.

Local helper checks applied the ABI patch in check-only mode against both
historical Gradle files and compared newly generated disposable host snapshots:
both matched 42 graph tables and 3 recovery tables before and after the host
upgrade, with integrity, FKs and v12 trigram backfill verified. A synthetic
instrumentation log exercised the report parser's accept and wrong-method reject
paths; it is not Android test output.

The local guest had no Java/Android SDK and opening `/dev/kvm` as the session
user returned `Permission denied`. In the first hosted
[emulator run `52224561099`](https://github.com/azhidev/graphdesk/actions/runs/52224561099)
at `0dc645075a8b23d1ddc570fcc098e9c9d47f5af6`, all three jobs passed the runner
KVM access preflight, then the combined emulator/image step exited 127 before
the build. The standard runner image does not list a preinstalled emulator;
the follow-up explicitly installs the official stable SDK `emulator` package
and reports package installation and acceleration as separate steps. There is
no instrumentation outcome, device fixture injection, or Package Manager
upgrade evidence from the first run.
[Run `52224899750`](https://github.com/azhidev/graphdesk/actions/runs/52224899750)
at `c920221837a8a935ed6c3bd0e40369a99fa33ca9` passed KVM device access and SDK
emulator/image installation in all three jobs but failed at emulator preflight
(exit 127). [Diagnostic run `52225252734`](https://github.com/azhidev/graphdesk/actions/runs/52225252734)
at `4daf0926ac1f94985badc88f6cbf3dc5a8e60072` confirmed the exact blocker in all
three jobs: `emulator -version` could not load `libpulse.so.0` in
`qemu-system-x86_64`. No APK assembly or Android tests ran. The owner approved
installing `libpulse0` on the disposable hosted runner only for the retry.
A separate [ARM64 Full CI run `52224560882`](https://github.com/azhidev/graphdesk/actions/runs/52224560882)
at `0dc645075a8b23d1ddc570fcc098e9c9d47f5af6` caught unresolved rectangle height
references in the new Enter-positioning test during instrumentation compilation.
The test now derives the same dimensions from its existing top/bottom bounds;
its assertions and the ARM64 workflow are unchanged.
[ARM64 Full CI `52225904682`](https://github.com/azhidev/graphdesk/actions/runs/52225904682)
passed with the fix at `66fb17151ca79e3291108b86545504d150de4298`. On the same
SHA all three legs of [emulator run `52225904687`](https://github.com/azhidev/graphdesk/actions/runs/52225904687)
passed the acceleration preflight. The `e4c62c0` leg subsequently failed in the
combined build-and-execute step (exit 1). The public checks did not identify
the failing command and downloading detailed logs required repository access
not available to the guest. The gate now annotates the failed phase, successful
APK and upgrade checkpoints, and actual test outcomes, without attaching APKs
or disposable databases. The `b6de9c8` leg assembled its historical APK and
loaded the synthetic files into its sandbox, but the launch check did not find
an exact title text node; it did not reach `adb install -r`. The launch check
now looks for the fixture title or note in GraphDesk's accessibility text and
content descriptions and reports the visible GraphDesk labels on failure. The
suite leg also finished with exit 1; public Checks did not establish its method
outcomes. The next [emulator run `52228256664`](https://github.com/azhidev/graphdesk/actions/runs/52228256664)
and passing [ARM64 Full CI `52228256618`](https://github.com/azhidev/graphdesk/actions/runs/52228256618)
are at `39e56a1b6da9921bbf2c4accf379243f80513e3b`. A successful ARM64 build
still does not establish an emulator result.
A future emulator
pass does not accept physical-device upgrade/rollback, real-keyboard IME/caret,
RTL/TalkBack, or tall-day touch performance; see the
[manual registry](manual-acceptance.md#android-batch-5a--v25-owner-follow-ups).

**Hosted disposable emulator recovery evidence (2026-12-29, source
`4ef4660fc57b227289bd4ef15b98dc6f63fb2301`).** The isolated
`review/core-12-candidate` push passed the Android internal test build
[run `52473302702`](https://github.com/azhidev/graphdesk/actions/runs/52473302702)
(build job `162329934490`: app/instrumentation assembly plus signed Debug/Profile
APKs, versionCode 25; Debug SHA-256
`4c61c7ae9e86e29b732f869677387cecb6ceb325625cc26abaebbb1c492961ef`, Profile
SHA-256 `ffd586500421d20ac90c9df1e2d3ca8946fa56d6011f61f2bd09a86c3ab0a3ae`)
and all five CORE-12 disposable emulator jobs in
[run `52473302666`](https://github.com/azhidev/graphdesk/actions/runs/52473302666):
`suite` job `162329934775`, `v25-b6` job `162329934686`, `v25-e4` job
`162329934580`, `b6-open` job `162329934249`, and `b6-incompatible` job
`162329934691`. The gate used GitHub-hosted Ubuntu runners, accessible KVM, a
fresh API 35 x86_64 disposable emulator, the reviewed test-only x86_64 Debug
ABI/signing adjustments, and synthetic fixtures only; package ID
`org.graphdesk.android`, versionCode 25, ARM64 default packaging and the pinned
signer were unchanged. Public Checks annotations were emitted in bounded chunks
so full results and failure details stayed visible.

- **`suite`**: all 18 required methods passed with `complete=True` (11
  `AndroidGraphTest`, 4 `JournalDayBoundaryTest` including scroll-mode/body-hold
  reorder, 1 `JournalHistoryScrollTest`, 1 `JournalRemovalFocusTest`, and 1
  `JournalToolbarAndroidTest` customization/RTL drag method). Per-method
  invocations reported no timeout or failure. The day-footer geometry now uses
  a measured height modifier instead of a custom empty layout, and the toolbar
  held-drag detector observes the Initial pointer pass so list scrolling does
  not claim the reorder movement.
- **`v25-b6`**: shipped v25
  `12d5a9931cbda094ee23014cee2f7fd70b58731b` opened the rich fixture generated
  from exact `b6de9c8d072821cfd12c56bc9cce4633ea19d981` (plain note, recovery v2)
  and migrated recovery to user_version 3 with the pending note at `todo=0`;
  42 graph tables and 3 recovery tables matched original rows with graph history
  at v11 and integrity/FKs OK. A real same-package/same-signer Package Manager
  `adb install -r` retained graph, recovery and catalog bytes before the first
  candidate open. Candidate `Core12UpgradeTest#inspectHistoricalUpgrade` passed
  for upgrade and reopen (`42 graph tables and 3 recovery tables match`; graph
  migrated to v12 with trigram backfill verified by original block IDs; recovery
  user_version 5), `exerciseHistoricalUpgrade` passed, and post-recovery
  integrity/FKs passed with the old trigram hit removed and the new hit found.
- **`v25-e4`**: the same shipped v25 baseline opened the exact `e4c62c0` fixture
  (TODO intent, recovery v3), preserved `v3 pending TODO`, passed the in-place
  update byte-retention check, and passed candidate upgrade, reopen, recovery
  exercise and post-recovery integrity/search checks with the same table/row
  counts and versions as `v25-b6`.
- **`b6-open`**: historical b6de9c8 APK (versionCode 1) opened the separately
  labeled compatible single-page fixture injection, preserving graph title/note,
  pending draft and pending note with all 42 graph and 3 recovery tables
  unchanged and integrity/FKs OK.
- **`b6-incompatible`**: historical b6de9c8 APK on the rich fixture observed the
  exact `Could not open the local graph library.` and `The saved note changed.
  Reload it before saving again.` labels, leaving all 42 graph and 3 recovery
  tables unchanged with integrity/FKs OK.

**Limitations and verification boundary.** The exact historical `e4c62c0`
source cannot build unmodified at
`apps/android/app/src/main/java/org/graphdesk/android/WorkspaceContent.kt:1733`
(`Unresolved reference 'revealFocused'`), so no `e4c62c0` APK was assembled or
executed; its exact v3/TODO fixture is covered through the shipped v25 baseline
and candidate upgrade instead. When opened by the historical b6de9c8 APK, the
rich b6 fixture is incompatible and activates only the exact OpenFailed/Conflict
state; the b6 open proof is therefore the separate compatible single-page
fixture-injection test, not a direct historical rich-graph open. Android runtime
migration/recovery are verified on this disposable x86_64 emulator with
synthetic fixtures (candidate graph v11→v12, recovery v2/v3→v5, reopen/retry,
drafts, time records/receipts, search and integrity/FKs); they are **not**
verified on a physical ARM64 device, real user data, manual IME/RTL/TalkBack or
performance acceptance. `CORE-12-M01` remains **Not run on device**. An
intermediate push at `f53ed51` passed four emulator legs and had `v25-e4`
canceled at the 45-minute job limit after an unbounded adb read stalled; timeout
bounds and robust incomplete-window handling in the final gate resolved that
without changing product behavior.

For the latest verified build containing Batch 1–4, see
[v25 preparation](#v25-preparation--batch-14-full-ci-build-artifact-verification-and-signed-profile-apk).
The per-batch records below preserve the local validation actually performed
at the time of each commit, including statements that no CI run or APK existed
yet; v25 preparation and its post-commit fixes supersede those build gaps while
device/manual checks remain **Not run**.

### v25 preparation — Batch 1–4 Full CI build, artifact verification and signed Profile APK

**2026-12-26, `feature/android-native`: `versionCode` bumped 24 → 25 in
`7102ce6` (`chore(android): bump versionCode to 25`), followed by CI fixes
`1404482`–`12d5a99`; source `12d5a9931cbda094ee23014cee2f7fd70b58731b`.**
`versionName = "0.1.0"`, application ID `org.graphdesk.android`, signing
configuration, schema and data/upgrade behavior were preserved. The branch was
pushed without force (only `feature/android-native`); no tags or other branches
were pushed.

The first v25 push at `7102ce62247c177a369a20b10cc0f55e93ac630d` triggered Full
CI [run `51908517179`](https://github.com/azhidev/graphdesk/actions/runs/51908517179),
which **failed** in `:app:compileDebugKotlin` at 06:26:54 UTC. The reported
diagnostics were `JournalToolbarPreferences.kt:53–55` unresolved references to
`Indent`, `Outdent`, `MoveUp`, `MoveDown`, `MoveFirst`, `MoveBottom`, `Todo`,
`Page` and `Today` inside the companion object. Follow-up commits added on the
branch fixed compilation and tests: `1404482` (`fix(android): repair Full CI
Kotlin compilation`: qualifies the legacy order and repairs `WorkspaceContent`/
`WorkspaceRelatedPages` compilation), `a46acd2` (`fix(android): compile Journal
history controls test`), `741dcac` (`test(android): align toolbar and range
tests with approved behavior`), `f446242` (`test(android): flush the accepted
partial edit before test exit`) and `12d5a99` (`test(android): fix journal
boundary instrumentation compilation`). No data, schema or signing behavior was
changed by these commits.

**Successful Full CI actually run on 2026-12-26 ([run
`51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731),
run 35, push event, source
`12d5a9931cbda094ee23014cee2f7fd70b58731b`):** completed **success** at
13:51:25 UTC after starting at 13:43:38 UTC (workflow duration 7m47s; job
`build` `160638791156` ran 13:43:41–13:51:25 UTC, 7m44s). The workflow ran in
`full` mode (`Build mode: full; Gradle tasks: :app:testDebugUnitTest
:app:assembleDebug :app:assembleProfile :app:assembleDebugAndroidTest`). The
Gradle step ran 13:44:36–13:51:06 UTC (6m30s): `BUILD SUCCESSFUL in 6m 30s`,
123 actionable tasks (93 executed, 30 from cache). `:app:testDebugUnitTest`
passed (`--console=plain` did not print a per-test count); app/Debug/Profile/
instrumentation Kotlin compiled; `:app:assembleDebug`, `:app:assembleProfile`
and `:app:assembleDebugAndroidTest` succeeded. Instrumentation compiled but was
not executed. The signing/validation step passed `apksigner sign`/`verify`, the
pinned certificate check, `zipalign -c -P 16 4`, and `aapt2` package/versionCode
checks (Debug and Profile versionCodes equal). No error annotations were
reported. Non-blocking compiler warnings were `JournalBlockEditor.kt:978`,
`JournalKeyboardTools.kt:193`, `WorkspaceContent.kt:1018` and `:2063`
(always-true/never-null conditions) and `JournalRemovalFocusTest.kt:916`
(deprecated `SOFT_INPUT_ADJUST_RESIZE`). Workflow notices reported deprecated
Node.js 20 action runtimes, deprecated `setup-java` v4 and out-of-date Gradle
8.13.

Cache evidence from run `51956135731`: Gradle User Home restored on an exact
cache hit; the Cargo registry/git cache and pinned `cargo-ndk` cache restored on
hits. The ARM64 release Cargo and host UniFFI generator caches missed and were
saved by the post-job steps after the build; their keys include
`apps/android/app/build.gradle.kts`, changed by the `versionCode` bump.

| Signed variant | Artifact | APK | APK SHA-256 |
| --- | --- | --- | --- |
| Profile | [Download ZIP](https://github.com/azhidev/graphdesk/actions/runs/51956135731/artifacts/17915456847), ID `17915456847`, `13021493` bytes, ZIP SHA-256 `fa41ec7e3163d1f8bf2b9a08f421387ee70255e6898c4ada8a22cd5b2b565ebb` | `graphdesk-12d5a99-profile.apk`, `13021321` bytes | `4e858cf667d3e6df9c840f54ad76511f00655106178c6421d84dbb7454ca4d75` |
| Debug | [Download ZIP](https://github.com/azhidev/graphdesk/actions/runs/51956135731/artifacts/17915627073), ID `17915627073`, `16140922` bytes, ZIP SHA-256 `ae06607bbec4de70196dbc131e0df684989ef39eef35197cd3c604573428a8f6` | `graphdesk-12d5a99-debug.apk`, `16140754` bytes | `7d744eb53adc3483d2a77e035209de2ad788e343c11f988b15f0fec94a7b3361` |

Both private artifacts were downloaded with authenticated GitHub API access for
this record; ZIP SHA-256 values matched the API digests. `unzip -tq` passed on
both APKs. Binary manifest inspection reported package `org.graphdesk.android`,
`versionCode` 25 and `versionName` `0.1.0` on both; the Profile application
manifest has no `debuggable=true` (the Debug APK reports `debuggable=true`),
and both set `extractNativeLibs=false`. Both APK Signature Scheme v2 and v3
blocks carry certificate DER SHA-256
`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea` (the same
pinned v22/v23/v24 signer). ZIP entry alignment check passed with zero
failures: Profile had 67 stored entries (3 `.so`) and Debug 66 stored entries
(3 `.so`); all `.so` entries were stored uncompressed and 16 KiB aligned, and
all other stored entries were 4-byte aligned. The local guest lacks
JDK/Gradle/aapt2/apksigner/zipalign, so signing/package/alignment checks were
also enforced by the CI signing step; local checks used Python AXML, APK
Signing Block and ZIP header inspection. Artifacts are retained for seven days
(until 2027-01-02 13:51 UTC). This is automated packaging evidence, not device
or manual acceptance.

The v25 source includes Batch 1 `c088a21`, Batch 2A `21e840d`, Batch 2B
`cff8383`, Batch 3 `d431578`, pre-v25 safety `faef51f`, Batch 4 `5312326`,
`versionCode` bump `7102ce6` and fixes `1404482`–`12d5a99`. The earlier v24 Full
CI run `51383413273` still validates `e123c16` only; run `51956135731` supplies
Kotlin/Compose compilation, JVM suite and instrumentation-compilation coverage
for Batch 1–4 but does not execute instrumentation or perform any manual/device
checks. Manual checks `AND-042`–`AND-062` remain **Not run** in the
[manual registry](manual-acceptance.md#v25-preparation--ci-validated-signed-profile-apk-for-batch-14-manual-checks-not-run).

### Batch 5A — local implementation

Batch 5A is based on the docs-only v25 evidence commit
`2e67d4fad2c6f78f49547a05f082373197190013` on `feature/android-native`. The
historical v25 result above validates only `12d5a9931cbda094ee23014cee2f7fd70b58731b`,
not these changes. App ID, `versionCode` 25 and signing configuration are unchanged.

Regression coverage added/updated in source:

- Toolbar presentation and migration: app-direction order/icons, Page recovery
  from customized/hidden preferences, later hide/reorder, and visibility at the
  initial toolbar viewport.
- Day-by-day: native post-release travel within a tall day, clamp at both ends,
  and existing separate-gesture navigation. Continuous retains 80% of native
  release velocity; this is not a measurement of travel distance.
- Enter: near-edge placement uses live viewport geometry; IME instrumentation
  checks the visible source retains its position during handoff, alongside
  existing split/insert-before/blank first-block/Backspace tests.
- Reading links and related results: mint contrast/annotation styling,
  UTF-16 and page/day click identity, and breadcrumb hierarchy/navigation.

`git diff --check` passed. All four directional drawable XML files parsed and
declare `autoMirrored`; the existing accent tokens have at least 4.65:1 contrast
on the checked reading and selection backgrounds in both themes. These static
checks do not validate device rendering. The wrapper invocation
`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleProfile :app:assembleDebugAndroidTest`
in `apps/android` exited 1 before Gradle: `JAVA_HOME` is unset and no `java`
is on `PATH`. Android SDK/NDK and device tooling are not provisioned. No Batch
5A JVM tests, Android or instrumentation compilation/assembly, signing, or
instrumentation/device execution ran. No Rust/FFI files changed, so the host
Rust suites were not rerun. See the [manual
registry](manual-acceptance.md#android-batch-5a--v25-owner-follow-ups) for open
checks. No push or release.

### Batch 4 block expansion, selection references, Journal dates, Page toolbar and title focus — local commit on top of faef51f

**2026-12-26, `feature/android-native` on top of `faef51f`: source and tests
were implemented and committed together with this record as the local Batch 4
commit (Batch 4: persistent block expansion, selected-text page references,
manual Journal date references, Page-first toolbar/picker and new-page title
focus); `versionCode` remains 24; commit local/not pushed at time of recording;
no new CI run or APK exists for Batch 4.** Changes implement
`AND-JOURNAL-12` (per-graph/per-block persisted outline expansion via new
`WorkspaceExpansionPreferences`/injectable key-value store, `"$graphId/$blockId"`
with default expanded and explicit expanded `"0"` so effective auto-expansion
does not reappear hidden; `graphId` threaded through
`MainActivity`/`JournalScreen`/`WorkspacePageScreen`/`OutlineView`/
`outlineSection`; Related Pages disclosure remains separate and
collapsed-by-default for unseen entries), `AND-PAGES-08` (selected-text Page
action with `SelectionLinkSnapshot`, `selectionLinkIssue` guards for
bounds/empty/surrogate/link-overlap/brackets/newlines/title validity, picker
prefilled with selection, preview/confirm when chosen/created title differs,
replacement of only the selected range through `replaceRange(...,
expectedBlock = snapshot.blockText)`, stale/composition/applying/panel-generation
guards, cancel/failure preserving draft/cursor/selection, outside-selection/
Change/Remove preserved), `AND-PAGES-09` (new pure-Rust Gregorian/Jalali
conversion and strict localized parser in `crates/graph-core/src/journal_dates.rs`
within `1800-01-01..=2256-12-31`; date-identity resolution/materialization in
`references.rs`/`editor.rs` including renamed journal days, once-only creation,
ordinary ISO-title non-hijacking, invalid date-like non-fallback and preserved
non-date behavior; pure FFI `parse_journal_date_label` wired through Android for
the Page-picker date guard), `AND-JOURNAL-13` (`Page` first in default toolbar
order, `CURRENT_VERSION = 2` migration of only untouched legacy default while
preserving hidden/custom/current explicit orders, preferences version read/save,
pure `pagePickerChoices` excluding journal days with search/localized calendar
matching, independent Today/Yesterday/Tomorrow links), and `AND-EDIT-06`
(`suppressRefocus` on `EditingJournalBlock` keyed with the refocus
effect and wired to `pagePanelFor == block.id`, frame-retried picker focus with
keyboard show, panel-generation/stale-async invalidation and centralized reset
in `closePanel`/external close, cancel restoring block focus via `refocusTick`
with draft/cursor/selection, single guarded apply, duplicate/date validation
retaining input, empty-block behavior preserved).

Added/updated tests (not compiled or executed for Android here):

- `WorkspaceExpansionTest.kt` (new): persistence across store instances/restart
  and per-section block IDs, graph isolation with explicit expanded overriding
  auto-expansion, unrelated keys/missing entries defaulting expanded.
- `JournalToolbarSettingsTest.kt`: Page-first default, legacy untouched default
  migration preserving hidden set, custom/explicit old/current orders kept.
- `PagePathsTest.kt`: picker filtering journal days/search/localized calendar
  and title sort; selection link issue guards (bounds/empty/overlap/brackets/
  newlines/surrogates/invalid title/Persian); safe-range replacement.
- `JournalBlockEditorTest.kt`: `replaceRange(expectedBlock)` rejects a changed
  whole block while preserving draft and selection.
- Instrumentation `JournalRemovalFocusTest.kt`: title focus/cancel/draft/IME
  from non-empty and empty blocks; selection preview/create replaces only the
  selection, creates one page, restores block focus/selection/IME.
- Rust `crates/graph-core/src/journal_dates.rs`: conversion vectors/leaps/range,
  accepted localized labels/weekdays/eras, invalid/ambiguous rejection; core
  `crates/graph-core/src/tests.rs`: date-label resolution to journal identity
  after rename and ordinary-page guard, invalid/ordinary-ISO non-fallback and
  isolation, leap-day/persist/reopen/once-only materialization; editor
  `crates/graph-core/src/editor/tests.rs`: localized date link history
  materialization/undo-redo/no duplicate; FFI `crates/graph-ffi/src/library/tests.rs`:
  `parse_journal_date_label`, renamed-day links/related pages and invalid-label
  non-materialization.

**Local validation actually run on 2026-12-26 (Rust 1.99.1 at `~/.cargo/bin`):**
`PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`
passed: `graph-core` **166 passed, 0 failed** (`166/166`) and `graph-ffi`
**57 passed, 0 failed** (`57/57`). `git diff --check` passed (no output).
`cargo fmt --check` remains unavailable on this guest because `cargo-fmt`/
`rustfmt` is not installed for the 1.99.1 toolchain. Android Kotlin/Compose
compilation, JVM unit tests, instrumentation compilation/execution and manual
device checks were **not run** for Batch 4: this guest has no JDK/Gradle,
Android SDK/NDK, emulator or device. The prior v24 Full CI run
`51383413273` validates `e123c16` only, not Batch 1 `c088a21`, Batch 2A
`21e840d`, Batch 2B `cff8383`, Batch 3 `d431578`, pre-v25 `faef51f` or Batch 4.
Manual checks `AND-058`–`AND-062` remain **Not run** in the
[manual registry](manual-acceptance.md#post-v24-preparation--batch-4-block-expansion-selection-references-journal-dates-page-toolbar-and-title-focus).

### Pre-v25 safety review on Batch 3 (`AND-PAGES-06`/`AND-PAGES-07`) — local commit on top of d431578

**2026-12-25, `feature/android-native` on top of `d431578`: targeted review
fixes and their tests/docs are a local commit on top of Batch 3
(`fix(android): harden legacy page materialization and rename history`);
`versionCode` remains 24; commit local/not pushed at time of recording; no new
CI run or APK exists for this follow-up.** Two confirmed Batch 3 defects were
fixed without schema, signing or unrelated UI changes:

- `AND-PAGES-06`: legacy slash hierarchies whose parent rows were absent
  rendered synthetic ancestor rows that could not be opened. Core adds
  `Graph::ensure_page_path`/`ensure_page_path_report`: complete paths use a
  read-only fast path; missing prefixes are materialized in one `IMMEDIATE`
  transaction, matching existing pages by stored `title_key` or normalized path
  without overwriting rows, changing IDs/content, duplicating records or
  rewriting existing titles, preserving input display casing, running
  `references::resolve` only when rows were created, and rejecting invalid
  paths atomically. `Editor::ensure_page_path` resolves retained history for
  created pages. FFI exports `ensure_workspace_page_path`; Android wires
  `AndroidGraph.ensureWorkspacePagePath`, `NoteViewModel.ensureWorkspacePagePath`
  (bumping `pagesChanged`) and `WorkspacePagesScreen` so tapping a synthetic
  row materializes the real parent and opens it (failures shown through
  `GraphProblem.messageResource()`); ordinary browsing remains read-only, real
  ancestors/repeated paths are unchanged, and graphs stay isolated.
- `AND-PAGES-07`: rename previously cleared rewritten pages' history. New
  shared `references::rewrite_inline_titles` rewrites `[[...]]` tokens in both
  live blocks and all retained history records across pages, rebases inline
  binding keys/labels/targets (deduplicated/sorted), aligns latest undo
  `after`/earliest redo `before` boundary records for rewritten blocks with
  persisted content and `updated_at`, and re-runs history target resolution for
  renamed pages; `History::remove_page` was removed. Live rename reference
  synchronization now passes explicit mapped saved bindings so renaming into a
  descendant path (for example `graphdesk` to `graphdesk/android`) keeps each
  old/new link targeted correctly. Unrelated prior edits, redo across the
  rename, multiple affected pages, active drafts and stale-save conflicts,
  collisions, injected atomic rollback and graph isolation are covered; no
  global undo system was introduced.

**Tests added/updated (Rust local; Android tests not compiled/run):** core
`crates/graph-core/src/tests.rs` (legacy missing parent materialization without
overwriting children or IDs, repeated complete path read-only, multilevel
paths, normalized/existing real ancestors, normalized legacy matching,
collision handling and graph isolation, invalid/atomic rollback and descendants);
`crates/graph-core/src/editor/tests.rs` (updated rewritten-history tests for
rebasing, prior unrelated edits and redo across rename for journal/ordinary/
remote pages, rename-into-descendant target separation, failed-rename atomic
history/reference preservation, ensure-path history link resolution and
read-only repeat); FFI `crates/graph-ffi/src/library/tests.rs` (new
`ensure_workspace_page_path_materializes_legacy_ancestors_and_isolates_graphs`
including a SQL-deleted legacy parent fixture, independent editing, existing/
repeated/multilevel/invalid/isolation cases, and
`rename_workspace_page_rebases_history_preserves_drafts_and_rolls_back`
covering collision/invalid preflight, journal/ordinary/child undo-redo across
rename, draft preservation/stale conflict, injected-storage rollback and
isolation; existing slash/rename/draft/reopen tests remain); Android
`WorkspaceContent.kt`, `AndroidGraph.kt`, `NoteViewModel.kt` and `PagePaths.kt`
updated, while existing `PagePathsTest.kt` tree/path regressions still align
and no new Android test was compiled or run.

**Local validation actually run on 2026-12-25 (Rust 1.99.1 at `~/.cargo/bin`):**
`PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`
passed: `graph-core` **159 passed, 0 failed** (`159/159`) and `graph-ffi`
**56 passed, 0 failed** (`56/56`). `git diff --check` passed (no output).
`cargo fmt --check` remains unavailable on this guest because `cargo-fmt`/
`rustfmt` is not installed for the 1.99.1 toolchain. Android Kotlin/Compose
compilation, JVM unit tests, instrumentation compilation/execution and manual
device checks were **not run** for this follow-up: this guest has no
JDK/Gradle, Android SDK/NDK, emulator or device. The prior v24 Full CI run
`51383413273` validates `e123c16` only, not Batch 1 `c088a21`, Batch 2A
`21e840d`, Batch 2B `cff8383`, Batch 3 `d431578` or this follow-up. Manual
checks `AND-055`/`AND-056` remain **Not run** in the
[manual registry](manual-acceptance.md#post-v24-preparation--batch-3-pages-references-and-compact-ui).

### Batch 3 Android pages, references and Compact UI — local commit on top of cff8383

**2026-12-25, `feature/android-native` on top of `cff8383`: source and tests
were implemented and committed together with this record as the local Batch 3
commit (`feat(android): complete Batch 3 pages, references and Compact UI`);
`versionCode` remains 24; commit local/not pushed at time of recording; no
new CI run or APK exists for Batch 3.** Changes implement `AND-PAGES-04`
(Related Pages source blocks collapsed by default and lazily loading nested
descendants, including children without their own page reference: core
`page_descendants`/`block_has_children`/`block_descendants`,
`WorkspaceRelatedBlock` `parent_id`/`has_children`,
`workspace_related_block_descendants` read through the `Journal.backlinks`
guard, strict DFS projection with overlap suppression and per-root retry/
`pagesRevision` invalidation), `AND-PAGES-05` (bracket-free reading-mode
resolved links with accent styling; raw `[[...]]` editing; customizable Page
toolbar picker insertion outside links and Change page/Remove link inside
valid links using verified-occurrence `JournalBlockEditor.replaceRange` as a
normal edit preserving autosave, drafts and undo/redo; localized invalid/
duplicate feedback), `AND-PAGES-06` (slash-separated hierarchy on the existing
flat `pages`/references with no schema change: per-segment NFC/trim
canonicalization, normalized path keys, ancestor creation with collision
rejection, default-expanded collapsible Pages tree with synthetic ancestors/
full-path labels/RTL-aware 48 dp disclosure, child/descendant section on page
outlines alongside Related Pages, full-path search/identity, graph isolation),
`AND-PAGES-07` (atomic target plus normalized path-prefix subtree rename
preserving UUIDs/content/hierarchy/journal identity, preflighting invalid/
duplicate/normalized-path collisions and reserved journal identities, rewriting
all parsed `[[...]]` tokens across journals and ordinary pages while syncing
structured references/FTS/backlinks, full rollback; rewritten-page history
cleared, drafts preserved with stale-save conflicts; Android Rename page
dialog) and `AND-DESIGN-02` (existing Compact control moved from the
Appearance dialog into the Journal Settings dropdown reusing
`JournalCompactPreferences`; no new panel/redesign; duplicate removed).

Added/updated tests (not compiled or executed for Android here): new
`PagePathsTest.kt` (canonicalization/path keys/conflicts, link parsing and
UTF-16/Persian/emoji spans, invalid token skipping, strict-interior
`inlineLinkAt` boundaries, collapsible tree rows/synthetic ancestors/duplicate
normalized paths, related root/descendant rows and overlap skipping);
`JournalBlockEditorTest.kt` (four `replaceRange` tests covering verified
occurrence rewrite/autosave, undo/redo history, unfocused/invalid bounds/
mismatch/composition rejection, conflict/structural-lock rejection);
`WorkspacePresentationTest.kt` (Compact control in the Journal Settings menu,
toggle/hidden-without-callback and no Compact/layout control in Appearance);
core `crates/graph-core/src/tests.rs` (slash path creation/ancestors/legacy
paths, strict prefix descendants, subtree rename reference rewrite/persistence,
rename preflight/collision/invalid/reserved-journal/rollback) and
`crates/graph-core/src/editor/tests.rs` (inline reference rewrite, rewritten-
page history clearing while unrewritten history survives, journal identity);
FFI `crates/graph-ffi/src/library/tests.rs` (slash pages/ancestors/descendants/
graph isolation, related-block descendants ordering/lazy parent metadata,
rename rewrite/draft-conflict/idempotency/reopen).

**Local validation actually run on 2026-12-25 (Rust 1.99.1 at `~/.cargo/bin`):**
`PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`
passed: `graph-core` **153 passed, 0 failed** (`153/153`) and `graph-ffi`
**54 passed, 0 failed** (`54/54`). `git diff --check` passed (no output).
`cargo fmt --check` remains unavailable on this guest because `cargo-fmt`/
`rustfmt` is not installed for the 1.99.1 toolchain. Android Kotlin/Compose
compilation, JVM unit tests, instrumentation compilation/execution and manual
device checks were **not run** for Batch 3: this guest has no JDK/Gradle,
Android SDK/NDK, emulator or device. The prior v24 Full CI run
`51383413273` validates `e123c16` only, not Batch 1 `c088a21`, Batch 2A
`21e840d`, Batch 2B `cff8383` or Batch 3. Manual checks `AND-053`–`AND-057`
remain **Not run** in the
[manual registry](manual-acceptance.md#post-v24-preparation--batch-3-pages-references-and-compact-ui).
The two Batch 3 implementation defects described in this historical record
(non-openable synthetic ancestors and cleared rewritten-page history) were
corrected by the pre-v25 safety review follow-up at the top of this file;
`153/153` and `54/54` remain historical evidence for `d431578`, with the latest
retest at `159/159` and `56/56`.

### Batch 2B Android tall-day scroll, Continuous speed, editing swipes and Select blocks — local commit on top of 21e840d

**2026-12-25, `feature/android-native` on top of `21e840d`: source and tests
were implemented and committed together with this record as the local Batch 2B
commit (`feat(android): complete Batch 2B tall-day scroll, Continuous speed,
editing swipes and Select blocks copy`); `versionCode` remains 24; commit
local/not pushed at time of recording; no new CI run or APK exists for
Batch 2B.** Changes implement `AND-JOURNAL-11` (tall-day Day-by-day reaches the
bottom of the same day before transitioning, including with the soft keyboard
open: day-end/footer geometry tracks the live viewport rather than a frozen
reading height, forward pre-scroll clamps excess drag past a tall day's footer,
continued drag/fling cannot leave the day, only a new separate gesture starting
at the day end advances, overshoot from mid-day settles at that day's end,
history lazy-append gesture deltas carry pre-scroll consumption so loading still
triggers, and snap effects wait for appended history/scroll idle with token
invalidation), the `AND-JOURNAL-02` Continuous follow-up (Continuous pre-fling
consumes 20% of release velocity via `journalPreFlingConsumed`; direct tracking
and full-consumption Day-by-day behavior remain unchanged), `AND-GESTURE-03`
(editing/active rows route indent/outdent and TODO/Done swipes only from the
highlighted bullet/gutter `[rowEdge, handleEnd)` while the text body keeps
native caret/selection/IME gestures; structure actions preserve composition,
selection, focus, field ownership and drafts, wait for in-flight composition
saves, and retain directions/thresholds/haptics/cancellation/RTL) and
`AND-SELECT-03` (customizable keyboard-toolbar **Select blocks** shortcut after
Tomorrow toggles the active editing block into multi-selection without clearing
focus or editing; further taps toggle membership; editing shortcuts are
disabled while selecting; the selection bar adds **Copy** before Clear; copy
writes Android `ClipData` plain text for explicitly selected unique blocks in
visual outline order using live draft text where present, two spaces per depth
on every line including internal newlines, joined with newlines and no trailing
newline, never auto-including unselected descendants or mutating the graph).

Added/updated tests (not compiled or executed here): new
`JournalBlockCopyTest.kt` (selected-only visual order, nesting, internal lines,
unique IDs, no auto-selected descendants, no trailing newline);
`JournalHistoryTest.kt` (Continuous consumes 20% while Day-by-day consumes
full); `JournalDaySnapTest.kt` (aligned day-end/footer, day-end reached,
tall-day pre-scroll clamp, tall-day start/end snap targets);
`JournalGestureRoutingTest.kt` (editable row/focus-handoff ownership and
gutter-only routing); `JournalToolbarSettingsTest.kt` (`SelectBlocks` default
order); `JournalBlockEditorTest.kt` (composition/selection/field ownership
survive indent and task swipes, in-flight composition save wait/failure);
instrumentation `JournalDayBoundaryTest.kt` (tall-day boundary stops continued
drag then allows a separate gesture after lazy append, live IME-like viewport
changes, keyboard Select blocks toggle/copy with live composing draft and
persisted graph unchanged), `JournalHistoryScrollTest.kt` (Continuous vs native
direct tracking parity and ~20% slower inertial fling) and
`JournalRemovalFocusTest.kt` (editing text body leaves graph/draft/focus/IME
untouched; gutter indent/TODO swipes preserve composition, selection, focus,
parent/content and IME).

**Local validation actually run on 2026-12-25:** `git diff --check` passed (no
output). Batch 2B makes no Rust/core/FFI changes; the prior Batch 2A Rust host
run on 2026-12-24 remains **`graph-core` 148/148 and `graph-ffi` 51/51** and was
not rerun for this Kotlin-only batch. `cargo fmt --check` remains unavailable on
this guest because `cargo-fmt`/`rustfmt` is not installed for the 1.99.1
toolchain. Android Kotlin/Compose compilation, JVM unit tests, instrumentation
compilation/execution and manual device checks were **not run** for Batch 2B:
this guest has no JDK/Gradle, Android SDK/NDK, emulator or device. The prior
v24 Full CI run `51383413273` validates `e123c16` only, not Batch 1 `c088a21`,
Batch 2A `21e840d` or Batch 2B. Manual checks `AND-049`–`AND-052` remain **Not
run** in the
[manual registry](manual-acceptance.md#post-v24-preparation--batch-2b-tall-day-scroll-continuous-speed-editing-swipes-and-select-blocks-copy).

### Batch 2A Android editor and empty-day polish — local commit on top of a66947a

**2026-12-24, `feature/android-native` on top of `a66947a`: source and tests
were implemented and committed together with this record as the local Batch 2A
commit (`feat(android): complete Batch 2A TODO removal, toolbar stability and
empty-day bullet`); `versionCode` remains 24; commit local/not pushed at time of
recording; no new CI run or APK exists for Batch 2A.** Changes implement
`AND-EDIT-04` (empty TODO Backspace safe removal/focus/keyboard: core allows an
empty metadata-free TODO leaf, deletes it among siblings, and converts a sole
empty TODO back to a plain empty bullet in place retaining block ID/focus/history;
Android eligibility and sole-block transfer guards updated; undo restores task
status/identity), `AND-EDIT-05` (manual check `AND-047`; removed
keyboard-toolbar remount key,
active-block fallback resolution, stable bounds/composition across
Enter/Backspace, committed-history enabled flags for top Undo/Redo while keeping
the controller busy guard, and `journal-keyboard-tools` test tag) and the
`AND-JOURNAL-08` usable-bullet follow-up (synthetic normal-looking empty bullet
row on an empty Journal day via `JournalReadyLine(firstBlock = true)`, tagged
`journal-empty-day-bullet:<date>`, retaining `journal-write-area:<date>` and
localized `journal_capture`; tap opens deferred `startFirstBlock`; no blank
persistence until meaningful input; explicit blank Enter retains v24
`AND-038` behavior; legacy non-first-block ready rows unchanged). Added/updated
tests: `JournalBlockEditorTest.kt` (sole empty TODO in-place conversion keeping
field ownership/history; history flags stable while structure action busy),
`JournalDayBoundaryTest.kt` (RTL multi-block empty TODO Backspace/undo/redo, LTR
sole-TODO in-place conversion/undo/redo/typing, updated empty-day firstBlock
tests), `JournalRemovalFocusTest.kt` (soft-IME sole-TODO conversion, toolbar
composition/bounds stability across Enter/Backspace), core
`crates/graph-core/src/editor/tests.rs` and FFI
`crates/graph-ffi/src/library/tests.rs`.

**Local validation actually run on 2026-12-24 (Rust 1.99.1 at
`~/.cargo/bin`):**
`PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`
passed: `graph-core` **148 passed, 0 failed** (`148/148`; up from 147; adds
empty-TODO guard and reversible multi-block/sole-TODO coverage) and `graph-ffi`
**51 passed, 0 failed** (`51/51`; extends Journal empty-leaf removal/undo/redo
with TODO restore and sole-TODO conversion). `git diff --check` passed (no
output). `cargo fmt --check` could not run on this guest because
`cargo-fmt`/`rustfmt` is not installed for the 1.99.1 toolchain. Android
Kotlin/Compose compilation, JVM unit tests, instrumentation
compilation/execution and manual device checks were **not run** for Batch 2A:
this guest has no JDK/Gradle, Android SDK/NDK, emulator or device. The prior
v24 Full CI run `51383413273` validates `e123c16` only, not Batch 1 `c088a21`
or Batch 2A. Manual checks `AND-046`–`AND-048` remain **Not run** in the
[manual registry](manual-acceptance.md#post-v24-preparation--batch-2a-todo-removal-toolbar-stability-and-empty-day-bullet).

### Batch 1 Android UI/interaction polish — committed c088a21

**2026-12-23–24, `feature/android-native` on top of `e123c16`: local changes
were verified in the working tree on 2026-12-23 and committed as `c088a21`
(`feat(android): polish drag, swipe haptics, related pages and toolbar icons`;
`versionCode` remains 24; commit local/not pushed at time of recording; no new
CI run or APK for `c088a21`).** Source changes implement `AND-SELECT-02` (remove
drag drop-target row fill, keep selection/drop-line and reorder),
`AND-GESTURE-02` (actionable-only swipe haptics), `AND-PAGES-03` (Related Pages
newest-first using existing stored timestamps/date; no schema change) and
`AND-JOURNAL-10` (keyboard toolbar date/customization/action icons and compact
action-option controls). Follow-ups recorded separately in the roadmap
(`AND-JOURNAL-11` tall-day scroll to bottom before transition including
keyboard open, `AND-JOURNAL-02` Continuous speed reduction, `AND-GESTURE-03`
writing-mode swipes, later-added `AND-SELECT-03` Select blocks/Copy,
`AND-DESIGN-02` compact-control/Settings review and `AND-PAGES-04`–`AND-PAGES-07`
Pages follow-ups) were not implemented in Batch 1; `AND-EDIT-04`, `AND-EDIT-05` and
the `AND-JOURNAL-08` usable-bullet follow-up were subsequently implemented
locally in Batch 2A, `AND-JOURNAL-11`, the `AND-JOURNAL-02` Continuous
follow-up, `AND-GESTURE-03` and `AND-SELECT-03` were implemented locally in
Batch 2B above, and `AND-DESIGN-02` with `AND-PAGES-04`–`AND-PAGES-07` were
implemented locally in Batch 3 above (all pending Android/manual validation).
`AND-NAV-05` is reconciled into deferred `SYNC-01` (no merge/migration now),
and the deferred sustained-scroll crash investigation (`AND-JOURNAL-02`/
`AND-037`, not reproduced) remains unresolved.

**Local validation actually run on 2026-12-23 (Rust 1.99.1 at `~/.cargo/bin`):**
`PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`
passed: `graph-core` **147 passed, 0 failed** (`147/147`; up from 146; adds
`page_timestamps_expose_stored_second_resolution_columns`) and `graph-ffi`
**51 passed, 0 failed** (`51/51`; up from 48; adds Related Pages ordering unit
and integration tests). `git diff --check` passed (no output). Added/updated
Kotlin JVM tests (`JournalTasksTest` actionable swipe and once-per-transition
haptic rearm; `JournalToolbarSettingsTest` every shortcut has a unique action
icon) were **not compiled or executed here**. This guest still has no
JDK/Gradle, Android SDK/NDK, emulator or device, so Android Kotlin/Compose
compilation, JVM unit tests, instrumentation compilation/execution and manual
checks were **not run** for `c088a21`. The earlier v24 Full CI run
`51383413273` validates `e123c16` only, not `c088a21`. Manual checks
`AND-042`–`AND-045` remain **Not run** in the
[manual registry](manual-acceptance.md#post-v24-preparation--batch-1-journal-uiinteraction-polish).

### v24 preparation — post-v23 Journal reliability, Enter, IME, Today+ and tools

**2026-12-23, `feature/android-native` on top of v23 branch commit
`badd7d7` (v23 preparation `db19943` plus test-only commits `5af02de` and
`badd7d7`).** `versionCode` was bumped once from 23 to 24 in Journal commit
`02a2517`, followed by the CI caching/Fast Profile workflow commit `b3627d1`.
Pushing those commits triggered Full CI
[run `51336854515`](https://github.com/azhidev/graphdesk/actions/runs/51336854515),
which failed compiling `JournalHistoryScroll.kt:198` (`headerShown.value()` on
the state-wrapped lambda). Fix `e1d9a7c` calls `headerShown()`; its pushed Full
CI [run `51381021966`](https://github.com/azhidev/graphdesk/actions/runs/51381021966)
then failed compiling `JournalDayBoundaryTest.kt:362-363` because the inferred
`Int` swipe duration was passed to `durationMillis: Long`. Type-only follow-up
`e123c16` uses `35L`/`240L` without changing assertions or test behavior.
Full CI [run `51383413273`](https://github.com/azhidev/graphdesk/actions/runs/51383413273)
at `e123c1682224207b7d06cda06de242d8a332fb8a` **succeeded** and produced the
signed Profile v24 APK recorded below. The commit set combines the Journal
application fixes below and the CI workflow optimization in the next section.

The application change set addresses five post-v23 reports:

1. **Sustained-scroll crash (no reproduction):** no device crash trace, tombstone,
   logcat, reproduction sequence, build hash or environment was available, and
   source review found no confirmed crash site. This is recorded as
   **non-reproduction**, not as a proven fix. Regression coverage in
   `JournalDayBoundaryTest` now scrolls across short days 0..6, a tall day with
   24 notes, preloaded history, 18 alternating fast/slow swipes up and 18 down
   in both Day-by-day and Continuous, checking unique/increasing day order and
   return to Today at the top.
2. **Blank empty-Journal Enter:** explicit Enter in the memory-only empty first
   block now calls `startJournalLine` with the stable pending ID, persists that
   empty current block, inserts exactly one empty sibling after it with
   `INSERT_AFTER`, focuses the sibling at the start, and clears pending state.
   Merely opening the Journal still persists no block; whitespace-only input
   still does not structure/save. Duplicate Enter is guarded by
   `structureTarget`/`enteringId`; start failure restores retryable focus/problem
   without splitting; insert failure publishes the materialized block plus a
   retryable problem. Existing IDs, hierarchy, date scope, undo/redo, recovery,
   split and insert-before behavior are covered by Rust/JVM/Compose regressions.
3. **IME continuity:** `JournalInputHandoff` transfer pinning now covers empty
   removal, Enter split, insert-before, and direct switches; outgoing fields
   remain mounted until native focus transfers; `readOnly` is limited to
   conflict/discarding so Compose does not tear down its input session during a
   handoff while the controller still rejects locked/stale writes. Backspace
   handoff, Persian RTL and rapid-input protection are retained.
4. **Animated Today+ return:** a short Today+ tap cancels any previous return
   job, hides tools, and animates the Journal list to position 0 (switching a
   non-Today anchor after reaching the top); a new user gesture cancels the job
   without changing anchor/position. Long-press Quick Capture Todo behavior is
   unchanged.
5. **First-swipe tools hide-only:** with tools visible at Today position 0, the
   first separate gesture toward history latches a hide-only path that consumes
   the full pre-scroll and pre-fling velocity, preserves list position, and
   hides all three tools at the gesture boundary (pre-fling) to avoid
   mid-gesture geometry changes; the next separate gesture navigates. The v23
   owner-confirmed two-gesture reveal (`AND-035`) remains separate and scoped to
   v23.

**Android CI actually run on 2026-12-23 ([run
`51383413273`](https://github.com/azhidev/graphdesk/actions/runs/51383413273),
Full CI, source `e123c16`):** the workflow completed **success** at
16:41:51 UTC after starting at 16:35:20 UTC (workflow duration 6m31s; job
`build` `158758827754` ran 16:35:23–16:41:50 UTC, 6m27s). The Gradle step ran
16:36:36–16:41:27 UTC (4m51s): 123 actionable tasks, 85 executed and 38 from
cache. `:app:testDebugUnitTest` passed (`--console=plain` did not print a
per-test count), Debug/Profile/instrumentation Kotlin compiled, `:app:assembleDebug`,
`:app:assembleProfile` and `:app:assembleDebugAndroidTest` succeeded, and
instrumentation compiled but was not executed. The signing/validation step
passed `apksigner verify`, the pinned certificate check, `zipalign -c -P 16 4`,
and `aapt2` package/`versionCode` checks. No error annotations were reported;
non-blocking compiler warnings were `JournalBlockEditor.kt:934`,
`WorkspaceContent.kt:1765` (always-true conditions) and
`JournalRemovalFocusTest.kt:343` (deprecated `SOFT_INPUT_ADJUST_RESIZE`).

| Signed variant | Artifact | APK | APK SHA-256 |
| --- | --- | --- | --- |
| Profile | [Download ZIP](https://github.com/azhidev/graphdesk/actions/runs/51383413273/artifacts/17684746215), ID `17684746215`, `12812429` bytes, ZIP SHA-256 `40b6c7c01c82e03ab64c558860d92e6a3440189f6acc3df4222f45ba2efe472f` | `graphdesk-e123c16-profile.apk`, `12812257` bytes | `cf79cee35de15e89bcef639e8bae185b87d65a0000e2e3e15c0d5ebfd85579d1` |
| Debug | [Download ZIP](https://github.com/azhidev/graphdesk/actions/runs/51383413273/artifacts/17683073834), ID `17683073834`, `15886731` bytes, ZIP SHA-256 `7acd042546d8cf0c4546171071e252c985a95452d69858c403a4a867fd87a14f` | `graphdesk-e123c16-debug.apk`, `15886563` bytes | `c3ed6571374b1a99bd387b712c71e52660a93e262b99ad0ac8334e06c227abfe` |

Both private artifacts were downloaded for this record. The Profile ZIP expands
to `graphdesk-e123c16-profile.apk`; its binary manifest reports package
`org.graphdesk.android` and `versionCode` 24, its APK Signature Scheme v2/v3
blocks carry certificate DER SHA-256
`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea` (the same
pin as v22/v23), `unzip -tq` passed, and stored entries passed the 4-byte
(non-`.so`) / 16 KiB (`.so`) alignment check. Artifacts are retained for seven
days (until 2026-12-30 UTC). This is automated packaging evidence, not device
or manual acceptance.

**Local validation actually run on 2026-12-23:** Rust 1.99.1 at
`~/.cargo/bin` ran
`PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`:
`graph-core` **146 passed, 0 failed**; `graph-ffi` **48 passed, 0 failed**,
including `blank_journal_entry_materializes_empty_block_then_inserts_one_focused_sibling`.
`git diff --check` passed. This guest still has no JDK/Gradle, Android SDK/NDK,
emulator or device, so Kotlin/Compose compilation, JVM unit tests,
instrumentation compilation/execution and phone checks were **not run here**
(the compile/JVM/packaging checks above ran in CI, not on this guest).
`AND-029`/`AND-031` remain **Awaiting feedback** for signed v22; the v23 checks
`AND-032`–`AND-034`/`AND-036` remain **Not run**; only the owner-reported v23
`AND-035` pass and no v24 manual checks are recorded in
[manual-acceptance.md](manual-acceptance.md#v24-preparation--journal-scroll-blank-enter-ime-today-and-first-swipe-tools).

### Android internal test build workflow modes and caching

**2026-12-23, commit `b3627d1` on top of the v24 Journal commit (itself on
`badd7d7`; v23 preparation `db19943` plus test-only follow-ups `5af02de` and
`badd7d7`).** This workflow change affects only CI build time and selects one
mode per run; it does not change application behavior, package identity
(`org.graphdesk.android`), versioning, signing, or the tagged release workflow.
It was pushed and exercised by Full CI run `51383413273` above; its cache
behaviour and duration are recorded below. Fast Profile remains manual-only and
unbenchmarked because it cannot be dispatched from the current default branch.
The v23/v24 Journal commits and their recorded validation status above are
unchanged. It is a separate commit from the v24 application fix commit.

**Manual dispatch availability risk (investigated 2026-12-23):** workflow
`workflow_dispatch` only appears on the repository default branch. At the
current `origin/main` `a77f192fc995db8ad58cf9764c1ea8c1cf098cb0`,
`.github/workflows/android-test-build.yml` is absent (only
`android-test-release.yml` exists), so manual `mode=full|fast-profile` dispatch
cannot be selected from the Actions UI until a separately approved change adds
the workflow to the default branch. Do not alter `main`, workflow triggers or
protected branches as part of this task. Push to `feature/android-native`
continues to run Full CI from the feature branch workflow.

**Build modes** ([workflow](../.github/workflows/android-test-build.yml)):

| Mode | Trigger | Gradle tasks | Signing, validation and artifacts |
| --- | --- | --- | --- |
| **Full CI** (default) | Push to `feature/android-native`; manual dispatch with `mode=full` (the default) | `:app:testDebugUnitTest :app:assembleDebug :app:assembleProfile :app:assembleDebugAndroidTest` | Signs and validates Debug and Profile APKs, uploads both private `android-test-debug-apk` and `android-test-profile-apk` artifacts for 7 days, and reports both SHA-256 values. |
| **Fast Profile** | Manual `workflow_dispatch` with `mode=fast-profile` only | `:app:assembleProfile` | Signs and validates only the Profile APK, uploads `android-test-profile-apk` for 7 days, and reports its SHA-256. JVM tests, Debug build and instrumentation compilation are skipped. |

The job validates `mode` and chooses exactly one task list, so both modes never
run in one run. Push events have no input and always resolve to Full CI. Both
modes retain the existing test-certificate pin
(`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea`), application
ID check, numeric `versionCode` check (Profile must equal Debug in Full CI),
`zipalign -c -P 16 4`, private artifact names and filenames
`graphdesk-<7-char-sha>-debug.apk` / `graphdesk-<7-char-sha>-profile.apk`.
Instrumentation tests still compile only in Full CI and never execute in CI;
Rust core/FFI tests are still not part of this workflow.

**Cache strategy:**

- Gradle: `gradle/actions/setup-gradle` is pinned to v6.5.0
  (`e8fca55a592a1b6a1217db26eec54c8faaf5aceb`) with `cache-provider: basic`,
  `cache-read-only: false` and `validate-wrappers: true`. It restores Gradle
  User Home (`~/.gradle/caches` and `~/.gradle/wrapper`) using the action's key
  derived from Gradle build files. `apps/android/gradle.properties` enables
  `org.gradle.caching=true` and the Gradle step also passes `--build-cache`.
  The workspace `build/` directory is not archived by the cache step; Gradle's
  own local build cache may retain content-addressed task outputs.
- Rust/Cargo: `actions/cache` is pinned to v6.1.0
  (`55cc8345863c7cc4c66a329aec7e433d2d1c52a9`) for four separate paths:
  `~/.cargo/registry` + `~/.cargo/git` (key includes Rust toolchain and
  `Cargo.lock` hashes, with a toolchain-scoped restore prefix for lockfile
  changes); `~/.cargo/bin/cargo-ndk` (key includes `cargo-ndk` 4.1.2, NDK
  `28.2.13676358`, OS/arch and toolchain); `target/aarch64-linux-android/release`
  (key includes OS/arch, ARM64 target triple/profile, API 26, NDK
  `28.2.13676358`, `Cargo.lock`, Rust toolchain, build configuration and Rust
  input hashes); and `target/debug` for the host UniFFI generator (key includes
  host triple, bindgen debug profile, NDK, lockfile, toolchain, build
  configuration and Rust input hashes). Build configuration hashes cover
  `rust-toolchain.toml`, `Cargo.lock`, `.cargo/config.toml`, `Cargo.toml`,
  workspace `Cargo.toml`s, `crates/graph-ffi/uniffi.toml`,
  `apps/android/app/build.gradle.kts` and
  `apps/android/gradle/libs.versions.toml`; Rust inputs hash every file under
  `crates/` (including SQL migrations). Target restore-key prefixes omit only
  the source hash so third-party dependencies can be reused across source
  changes.
- Stale-artifact protection: after restoring caches and before Gradle runs, the
  workflow always runs `cargo clean -p graph-core -p graph-ffi` (host debug),
  `cargo clean --release --target aarch64-linux-android -p graph-core -p graph-ffi`
  (cached ARM64 release) and `rm -rf apps/android/app/build/generated/graphdesk`.
  Workspace-native libraries, copied JNI outputs and generated Kotlin bindings
  are therefore rebuilt from the current checkout; only
  lockfile/toolchain/config-keyed third-party dependencies are reused. The host
  generator is rebuilt from current inputs whenever its cached workspace
  artifacts are cleaned.
- Secrets: no signing secret, keystore or signed APK is placed in a cache. The
  keystore exists only in a `0600` `RUNNER_TEMP` file created after Gradle and
  is removed by an `EXIT` trap; the base64 secret is unset immediately after
  decoding. Signing happens outside Gradle and outside the cached paths.

**Observed Full CI cache evidence (2026-12-23, run `51383413273` at
`e123c16`):** the run took 6m31s end-to-end (job 6m27s; Gradle 4m51s).
`gradle/actions/setup-gradle` restored its Basic Gradle User Home entry on an
exact key match (`setup-java-Linux-x64-gradle-b1010849c28bf2bd8733cf76475a6f490d852dd48ee430ed27adf24190b23299`,
550,040,940 bytes / ~525 MB) and skipped saving because the entry already
existed. All four `actions/cache` Cargo entries missed on restore (Cargo
registry/git, pinned `cargo-ndk`, ARM64 release artifacts, and host UniFFI
generator artifacts) and were saved by the post-job steps; workspace crates and
generated bindings were still cleaned before Gradle rebuilt them. Gradle
reported 123 actionable tasks: 85 executed, 38 from cache (including
`compileDebugNavigationResources`, `compileProfileNavigationResources`,
`compileDebugAndroidTestNavigationResources` and several resource/manifest
tasks). This is a single cold-Cargo run, not a benchmark guarantee; Fast
Profile cold/warm runs remain unmeasured.

**Cold/warm benchmark plan (partially executed — Full CI cold-Cargo evidence
above; Fast Profile/warm runs pending):** the v22 successful build
([run `51024891700`](https://github.com/azhidev/graphdesk/actions/runs/51024891700))
provides the approximately 9-minute baseline, with roughly 99 seconds reported
for the Android Rust library, 75 seconds for the UniFFI generator and repeated
Gradle downloads on a cold runner. After approval, benchmark the committed
workflow without changing app code:

1. **Cold Fast Profile:** dispatch `mode=fast-profile` when no matching caches
   exist for that commit/key lineage (or after removing the workflow's caches),
   recording run URL/SHA, GitHub run duration, cache restore/save hit or miss
   from the log, Gradle step duration, Rust/UniFFI time if visible, and signed
   Profile validation/hash.
2. **Warm Fast Profile:** immediately dispatch `mode=fast-profile` again on the
   same commit and inputs, recording the same fields and confirming cache hits
   and Profile validation. Repeat at least once to account for runner variance;
   report measured durations, not guarantees. The target is 3–5 minutes for
   warm Fast Profile, but it is an expectation until measured.
3. **Regression check:** run default Full CI cold/warm on the same commit to
   confirm JVM tests, Debug/Profile builds, instrumentation compilation,
   signing validation and both artifacts still pass (or confirm Full CI remains
   green on the next push) and to compare its time against the ~9-minute
   baseline.

Record cache hit/miss evidence and actual durations in this file after runs.
Do not equate cache hits, workflow success or signed APK hashes with phone
acceptance. Remaining risks are GitHub cache size/eviction (10 GB repository
limit; each source revision can create new target cache entries), any Gradle
file change invalidating the Basic provider's exact key, runner variability,
and the fact that workspace crates still recompile on every run by design.

### v23 preparation — post-v22 Android changes

**Reconciliation (2026-12-23):** the v23 preparation source is now on
`feature/android-native` at `db19943` with test-only follow-ups `5af02de` and
`badd7d7`. Earlier notes below describing a local unpushed preparation are
preserved as historical records of that preparation step. No signed v23 CI
artifact is recorded in this repository; the owner subsequently reported only
`AND-035` passed on a v23 build whose source/APK hash/device environment were
not supplied (`AND-032`–`AND-034`/`AND-036` remain Not run). See the
[v24 preparation note](manual-acceptance.md#v24-preparation--journal-scroll-blank-enter-ime-today-and-first-swipe-tools).

Local commit prepared from the post-v22 `feature/android-native` working tree
for signed Profile v23 (`versionCode` 23; `applicationId`
`org.graphdesk.android`, signing configuration, schema and data model
unchanged). The commit has not been pushed or built, and no signed v23 APK
exists yet.

The changes implement `AND-JOURNAL-09` for three owner-reported Journal Enter
bugs: pending first-block Enter creates/focuses the next block after settling
deferred creation, rapid Enter/structure input is guarded against overlap and
reconciled against the returned outline, and Enter at collapsed offset 0
inserts an empty block before the original (new core `InsertBefore`,
`JournalBlockAction.InsertBefore` and UTF-16 `split_journal_block`).

The same commit separately contains post-v22 Journal scroll/header
stabilization (`AND-JOURNAL-05`/`AND-029` and `AND-JOURNAL-01`/`AND-035`–`AND-036`):
`JournalHistoryScroll.kt` removes the v18 fixed `0.62` damping, consumes full
release velocity in Day-by-day (`journalPreFlingConsumed`) so fast swipes only
move one adjacent day, leaves Continuous native momentum with no snaps or
delayed jumps, cancels stale snap requests on new gestures/live mode
switches/history waits, snapshots each gesture in `onPreFling` and calls
`onHeaderReveal` only at `onPostFling` using
`journalHeaderShouldReveal`/`journalAtHome`/`journalAtDayStart`. Header tools
start hidden for every anchor, including past dates, stay hidden while
browsing history and after a returning gesture or continued drag/fling ending
at top; only a separate pull-down starting at position 0 reveals all three,
and scrolling away hides them. `WorkspaceContent.kt` wires `onHeaderReveal`,
keeps the anchor tools item at least `1.dp` and stops Today+ from
force-revealing. Updated/added regressions include JVM
`JournalDaySnapTest`/`JournalHistoryTest` helper coverage and Compose
`JournalHistoryScrollTest`/`JournalDayBoundaryTest` cases for fast repeated and
reversed swipes, a fast partial drag inside a tall day, live mode switching
with position retention and reopen, history appends, two-gesture header reveal
in both modes, hide-on-away and continued drag/fling momentum ending at top;
the old damping test was replaced deliberately. `versionCode` was bumped from
22 to 23 in this v23 preparation commit; no APK was built from it.

Local validation actually run on 2026-12-22:

- Rust toolchain 1.99.1 at `~/.cargo/bin` (not on the default `PATH`) ran
  `PATH="$HOME/.cargo/bin:$PATH" CARGO_INCREMENTAL=0 cargo test --locked --offline -p graph-core -p graph-ffi --lib --tests -j 2`:
  `graph-core` **146 passed, 0 failed**; `graph-ffi` **47 passed, 0 failed**.
  This includes the new `InsertBefore` and UTF-16 split tests
  (`editor::tests::insert_before_creates_empty_sibling_and_preserves_original`,
  `library::tests::journal_insert_before_places_empty_sibling_before_original_at_root_and_nested`,
  `library::tests::journal_split_uses_utf16_offsets_preserves_metadata_links_and_history`).
- `git diff --check` passed (no output); source/diff review and naive
  delimiter balance checks were performed.

This guest has no JDK/Gradle, Android SDK/NDK, `cargo-ndk` or device, so
Android Kotlin/Compose compilation, JVM unit tests, instrumentation compilation
and device behavior were **not compiled or executed here**. Passing Rust
core/FFI tests does not prove Android compilation or behavior. The existing CI
workflow needed to compile and validate the Android side after owner approval
is `.github/workflows/android-test-build.yml` (workflow **Android internal test
build**, job `build`, triggered by `workflow_dispatch` or push to
`feature/android-native`). Its default Full CI mode runs `./gradlew --no-daemon
--build-cache --console=plain :app:testDebugUnitTest :app:assembleDebug
:app:assembleProfile :app:assembleDebugAndroidTest`, then signs and validates
Debug and Profile APKs for application ID, matching `versionCode`, pinned
signer certificate and zip alignment. A manual `mode=fast-profile` dispatch runs
only `:app:assembleProfile` and validates Profile. The workflow optimization
(build modes, Gradle/Cargo caching, cleanup and benchmark plan) was pushed in
`b3627d1` and exercised by the v24 Full CI run recorded above; see
[Android internal test build workflow modes and caching](#android-internal-test-build-workflow-modes-and-caching).
It compiles instrumentation tests but does not execute them and does
not run Rust core/FFI tests. Manual checks `AND-032`–`AND-034` and
`AND-036` remain **Not run**, while the owner subsequently reported `AND-035`
passed on v23 (metadata unknown; recorded in
[manual-acceptance.md](manual-acceptance.md#v23-preparation--scroll-and-header-stabilization));
see the v24 preparation note above for the revised blank-Enter expectation
(`AND-038`) and new v24 checks. Signed v22's `AND-029`/`AND-031` **Awaiting
feedback** status and the v22 evidence below are unchanged history. No signed
v23 build artifact is recorded; signed v24 Profile/Debug artifacts are recorded
in the v24 section above, and no v24 manual acceptance is claimed.

### Android v22

**2026-12-22, source `9f867b5a1799ba5848f7a05654affd88b51a4604` (`versionCode` 22):**
[Android internal test build run `51024891700`](https://github.com/azhidev/graphdesk/actions/runs/51024891700)
(job `157533894119`) succeeded on Ubuntu 24.04 with JDK 17. The workflow ran the
debug JVM unit suite, compiled debug/profile/instrumentation APKs, and signed
and validated Debug and Profile at the same source SHA. Instrumentation tests
compiled but did not execute in CI. The CI signing/validation step verified
application ID `org.graphdesk.android`, equal numeric `versionCode` 22, the
pinned existing test signer certificate SHA-256
`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea`, and
`zipalign -c -P 16 4`; the checks notices report the Profile APK filename and
APK hash below. The artifacts are private downloads (sign in to GitHub) and are
retained for seven days, until 2026-12-29 UTC.

| Signed variant | Artifact | APK | APK SHA-256 |
| --- | --- | --- | --- |
| Profile | [Download ZIP](https://github.com/azhidev/graphdesk/actions/runs/51024891700/artifacts/17533311713), ID `17533311713`, `12796045` bytes, ZIP SHA-256 `cf760b1a2b89f0476b0bbf78204bba717189f6e7ace69da675965e5f46f67bc9` | `graphdesk-9f867b5-profile.apk` | `1a251485d592ec98037743455533d29742762dd9202adb1301f5893f67aa22ad` |
| Debug | [Download ZIP](https://github.com/azhidev/graphdesk/actions/runs/51024891700/artifacts/17533682025), ID `17533682025`, `15886731` bytes, ZIP SHA-256 `b6babb2dc4f4f2d69405a96fb8a317bd5394b7ae4ac5a72f9e15c1660dc5c2db` | `graphdesk-9f867b5-debug.apk` | `16c3c101989a283e3b59a54a821db6bc4e134ff1a923c764745bd5365f7794e4` |

The APK SHA-256 values are from the CI signing notices, not the artifact ZIP
hashes. This guest has no local Android signing/inspection toolchain or GitHub
download credentials, so the signed APK was not independently rehashed or
inspected here; the CI validation step success and notices are the packaging
evidence. CI did not execute instrumentation, install the APK, perform an
in-place upgrade or test a physical phone.

**v22 failure/fix history:** [run `51015445193`](https://github.com/azhidev/graphdesk/actions/runs/51015445193)
at `5233dbf` failed Android unit-test compilation because the nested
`FakeRepository` in `JournalBlockEditorTest.kt` referenced the outer test
instance's private `page` property; `180a3e6` (committed with the `azhidev`
identity) fixed the fixture reference to `"journal"` without changing production
code or assertions. [Run `51017507534`](https://github.com/azhidev/graphdesk/actions/runs/51017507534)
at `180a3e6` then failed instrumentation compilation because the new reopen
Compose test in `JournalDayBoundaryTest.kt` called a missing local `position()`
helper; `9f867b5` restored that helper in the test only. Run `51024891700` at
`9f867b5` passed.

The v22 source implements the empty-Journal deferred first-block affordance
(`AND-JOURNAL-08`/`AND-031`) and the Day-by-day/Continuous scroll-mode fix
(`AND-JOURNAL-05`/`AND-029`): loaded empty days expose the localized Add block
starter without persisting a blank block, and Day-by-day snaps one adjacent day
per gesture in both directions while Continuous scrolls freely with the shared
viewport-height day layout and live mode switching. Added/updated Kotlin checks
cover deferred first-block editing/saving and GraphDesk native helpers in
unit/androidTest, plus pure JVM snap-target tests (`JournalDaySnapTest`) and
Compose regressions in `JournalDayBoundaryTest` for multiple already-loaded
days, tall-day scrolling, Continuous free scrolling, live switching both ways
with position preservation, and reopening. Phone acceptance of `AND-029` and
`AND-031` is requested in the
[v22 manual registry](manual-acceptance.md#android-v22--journal-day-snapping-and-empty-day-start)
and remains pending.

### Post-v21 Android working tree (historical, superseded by Android v22)

The original uncommitted post-v21 working tree implemented the empty-Journal
deferred first-block affordance (`AND-JOURNAL-08`/`AND-031`) and the
Day-by-day/Continuous scroll-mode fix (`AND-JOURNAL-05`/`AND-029`) before the
v22 build above. Local static validation only: `git diff --check`,
English/Persian `strings.xml` parsing, source review and delimiter balance
passed. No JDK, Gradle, Android SDK, Rust toolchain, `adb` or device was
available in this guest, so these Kotlin/Compose/native tests were not compiled
or executed and no APK was built at that time; the signed v21 CI/build evidence
was then the latest built artifact. That working-tree work is now committed,
CI-compiled and packaged as signed v22 `9f867b5` above. `AND-029` and `AND-031`
remain pending phone retest on v22.

### Post-v20 Android working tree

Uncommitted post-v20 source fixes the one-way Continuous scroll toggle and
reworks Today+. Local static checks passed: `git diff --check` and parsing of
English and Persian `strings.xml`. Host Rust tests passed
(`cargo test --locked --offline -p graph-core -p graph-ffi -j 1`): 145 Core and
45 FFI tests, including recovery-store v2→v3 migration with existing notes
staying ordinary, persisted Todo intent, atomic/idempotent Todo append and
partial-block resume, later-task-state conflict, rollback on failure, and the
three Todo interruption windows (before append, after append before Todo, and
after Todo committed before cleanup/reopen). Added/updated Kotlin checks cover
symmetric scroll-mode preferences and persistence/round-trip per graph, the
day-boundary history helper and `restrictToDayEnd` live changes, unified
viewport-height day geometry in Continuous mode, menu round-trip without the
duplicate Scheduled Habits item, Today+ tap/long-press semantics and Todo
capture in Persian/RTL and English/LTR, controller Todo intent/restoration/
retry, and AndroidGraph interruption/reopen coverage. `cargo check --locked
--offline -p graphdesk-desktop -j 1` passed. `cargo test --locked --offline -p
graphdesk-desktop -j 1` passed 46 tests including the recovery IPC checks but
reported one unrelated failure in
`m5_notes_search_preferences_and_stale_sessions_ipc`: its fixture omits the
`habit_notification_names` and `habit_notification_policy` defaults returned by
unchanged preferences code (neither file was modified by this work). No JDK,
Android SDK, Gradle, `adb` or device is available in this guest, so these Kotlin
unit/instrumentation tests were not compiled or run, and no internal CI run
was requested (it requires an authorized push/workflow trigger). No
instrumentation, physical-device, APK or native IME/layout check was
performed. This working tree is not signed v20 `480f9b1`.

### Post-v19 Android working tree

Local checks: `git diff --check` and English/Persian strings XML parsing passed.
`./gradlew --no-daemon --console=plain :app:testDebugUnitTest
:app:compileDebugAndroidTestKotlin` stopped at the wrapper because Java/JDK is
unavailable. The new controller, projection, preference and Compose checks
have not compiled or run; no device/IME, performance or APK check was run.
The full host suite passed (`cargo test --locked --offline --release -p graph-core
-p graph-ffi -j 1`): 142 Core and 42 FFI tests, including six scheduled-habit
regressions for cutoff, recurrence, DST, bounded work/SQLite index use,
extension state and stale sessions.
The [seasonal design captures](../design/journal-prototype/SEASONAL_ARTWORK.md)
are browser-only evidence; Android season-boundary tests were added but not run.

### Android v20

The initial [internal run 50660055773](https://github.com/azhidev/graphdesk/actions/runs/50660055773)
at `9f56841` failed Kotlin compilation on the Compose history accessibility
property. `480f9b1` uses the supported `customActions` property. The subsequent
[internal run 50660890605](https://github.com/azhidev/graphdesk/actions/runs/50660890605)
passed on Ubuntu 24.04 with JDK 17 at `480f9b1d474734f2bea43049930d175bcb963e1d`.
It ran the debug JVM suite, compiled the instrumentation APK, and signed Debug
and Profile from that SHA. The workflow verified `org.graphdesk.android`,
versionCode 20, the pinned existing signer and 16 KiB alignment. APK hashes
below are from the CI signing notices, not the artifact ZIP hashes. Sign in to
GitHub to download; artifacts are retained for seven days.

| Signed variant | Artifact | APK SHA-256 |
| --- | --- | --- |
| Debug | [Download ZIP](https://github.com/azhidev/graphdesk/actions/runs/50660890605/artifacts/17380640995) | `bcc92084ec8ee24b0e0c368b88fc69f8b4d872df9d2a26ca7831f5a8f0233955` |
| Profile | [Download ZIP](https://github.com/azhidev/graphdesk/actions/runs/50660890605/artifacts/17380178148) | `4534648a41284e2bf4c65a9199a7c63de6ef1cc9a11a03da4ccfbe0edec937ec` |

No device instrumentation executed, no APK was independently rehashed locally,
and no physical IME, upgrade, visual or performance acceptance took place.
See the [requested manual batch](manual-acceptance.md#android-v20--post-v19-journal).

The [M11-N1 Android evidence and build procedure](android/README.md#verification-evidence)
distinguishes shared Rust/SQLite, host binding generation, APK checks, and physical
Android device validation.

### Android v19

The v19 candidate uses the existing internal workflow to run the full Android
debug JVM unit suite, build Debug and Profile at one source SHA, compile the
geometry instrumentation, and verify both signed APKs' application ID,
versionCode, signer and alignment. The workflow does not execute instrumentation
or exercise a physical IME. The controller regressions include an actual
field-owner handoff with pending autosave and final Persian composition;
obsolete callbacks must not affect the destination or reopen the old edit.
See the [focused manual checklist](manual-acceptance.md#android-v19) for the
remaining device gate.

**Results:** [internal run `50546260078`](https://github.com/azhidev/graphdesk/actions/runs/50546260078)
passed at `676f21865559e4e5e6e342603e6ac218a6a77209`. The full debug JVM suite
passed, including the updated editor handoff cases and JVM geometry checks.
`JournalBlockLayoutTest` compiled into the instrumentation APK; it did **not**
run. CI signed and verified both variants (`org.graphdesk.android`, code 19,
existing test certificate and alignment). The APK hashes below are the CI
signing notices, not the artifact ZIP hashes. Sign in to GitHub to download;
the artifacts are retained until 2026-12-26 UTC.

| Signed variant | Artifact | APK SHA-256 |
| --- | --- | --- |
| Debug | [Download ZIP](https://github.com/azhidev/graphdesk/actions/runs/50546260078/artifacts/17333790813) | `907fadf1c161207d2cd3144fed9e57100b216e39c78da93c3943f3cfb8d751e1` |
| Profile | [Download ZIP](https://github.com/azhidev/graphdesk/actions/runs/50546260078/artifacts/17333720772) | `972f88b42e1e59bce2c56938b617bbc431f09dcaf01c92782b0b16015bb51430` |

Host `cargo test --locked --offline -p graph-core -p graph-ffi`: 137 Core and
41 FFI tests passed. These and the JVM tests cover save/recovery and graph
guards, not real-keyboard delivery, layout or device upgrade. Those remain
open; no v19 phone run or performance trace was captured.

### Android v18

**2026-12-19, source `f636c0e` (clean `feature/android-native`, `versionCode` 18):**
[Android internal test build run `50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155)
(job `155953662249`) succeeded. The workflow ran `./gradlew --no-daemon
--console=plain :app:testDebugUnitTest :app:assembleDebug :app:assembleProfile
:app:assembleDebugAndroidTest`; Gradle reported `BUILD SUCCESSFUL in 6m 46s`
(123 tasks). The JVM unit suite passed, including `JournalBlockGeometryTest` and
the pure controller `JournalBlockEditorTest` moved from `androidTest` to
`src/test`. The Compose `JournalBlockLayoutTest` and the rest of
`assembleDebugAndroidTest` compiled only; no instrumentation test was executed.

**Failure/fix history on the same revision series:** run `50540563485` (`5c85bf6`)
failed Kotlin compilation (`OutlineList` trailing footer argument); `d162a92`
restored `footer` last and `8194268` passed the Journal footer explicitly as
`footer = { ... }`. Runs `50541452672` (`d162a92`) and `50541555222` (`8194268`)
then failed JVM
`JournalBlockEditorTest.enteringANewSessionDuringAnInFlightSaveLeavesTheNewSessionUntouched`
with `TimeoutCancellationException` because its 5,000 ms autosave pause equaled
the 5,000 ms test timeout. Commit `f636c0e` changed only that test's `pauseMs`
to 5 ms; production autosave timing, assertions, timeout and session/working-data
guards were unchanged, and run `50542228155` passed.

**Artifacts (retained 7 days after 2026-12-19):**

| Variant | Artifact | Artifact ZIP | APK | APK SHA-256 |
| --- | --- | --- | --- | --- |
| debug, code 18 | `android-test-debug-apk`, ID `17332375543` | `15792523` bytes, SHA-256 `94826e58054a1f3cfeceecf2463d90809795eb3cc322e686ec4173c1f9b78956` | `graphdesk-f636c0e-debug.apk`, `15792355` bytes | `b7d080fd6d2fdcd52aa119c5dfde53b33747e165f342cfb594a665472f1284d1` |
| profile, code 18 | `android-test-profile-apk`, ID `17332415454` | `12738701` bytes, SHA-256 `e64a5e57d9b319ced0da5b3175639c8c68537dbe2ce04171627e6d0a8259ee0b` | `graphdesk-f636c0e-profile.apk`, `12738529` bytes | `d2fa3a4f1ab1a4c37bed088a606e37e9742e31aa0ec8ff040f165a0a0cf7027d` |

CI `apksigner` verified both APKs against the pinned existing test certificate
SHA-256 `6174e3478da9400e453ca567fa2995a965731ac846504ae590f41083af2ea`, and
verified package `org.graphdesk.android`, numeric equal `versionCode` `18` and
`zipalign -c -P 16 4`. Both artifacts were downloaded with authenticated API
access; local `sha256sum` matched the APK checksums in the CI notices. This guest
has no local `apksigner`/`aapt2`/`zipalign`, so those tool outputs are CI
evidence, not independent local inspection.

**CI scope:** no device installation, instrumentation execution, in-place
upgrade, variant replacement or cold/warm Perfetto trace ran in CI. The owner's
subsequent manual results and unverified cases are in the
[manual acceptance registry](manual-acceptance.md#android-v18). CI success is
packaging/JVM evidence only.

**Local v18 P0 corrections (not in the tested APKs):**
`JournalBlockLayoutTest` now compares actual populated field and reading-text
bounds, paragraph dimensions and baselines in the shared row frame.
`JournalBlockEditorTest` adds a direct switch regression for saving outgoing
Persian composition and rejecting obsolete input and blur callbacks. Attempted
`./gradlew --no-daemon --console=plain :app:testDebugUnitTest
:app:compileDebugAndroidTestKotlin`; the wrapper stopped before Gradle because
Java/JDK is unavailable. Neither new Android test compiled or executed here.
`git diff --check` passed, local APK hashes matched the v18 records above, and
the existing [host history probe](android/performance.md#milestone-1-host-control)
passed (1 test); it does not measure Android launch or scroll. No device
instrumentation or post-fix manual verification has run.

### Android v17

Milestone 1 test-only follow-up on `1dafecb`: `cargo test --locked --offline
--release -p graph-core -p graph-ffi` passed 137 Core and 41 FFI tests, none
ignored. [History probe](android/performance.md#milestone-1-host-control)
passed separately. No Android execution in this follow-up.

2026-12-19, post-`1dafecb` working tree (editor geometry/focus revisions and
profile build harness): no Android build, JVM test, instrumentation or device
execution occurred because this guest has no JDK, Android SDK, adb or device.
Added JVM unit test `JournalBlockGeometryTest` for `journalBlockGeometry` and
pure indentation invariants, and added structure-start assertions to Compose
`JournalBlockEditorTest`; `JournalBlockEditorTest` and `JournalBlockLayoutTest`
remain unexecuted. Static checks in this run passed: both Android manifests
parsed as XML, `android-test-build.yml` parsed as YAML, its `run` blocks passed
`bash -n` syntax checking, and `git diff --check` reported no whitespace errors.
CI compilation/unit tests, profile APK signing and physical-device validation
remain pending.
That was the status at the static-review stage; the later
[Android v18 CI run](#android-v18) superseded the build/test pending status,
while device validation remains separate.

2026-12-19, Ubuntu 24.04 x86-64, Rust 1.99.1, v17 tree based on `5290531`:
`cargo test --locked --offline -p graph-core -p graph-ffi` passed 137 Core
and 40 FFI tests (none ignored). No local JDK, Android SDK, adb or device.

The v16 [internal build](https://github.com/azhidev/graphdesk/actions/runs/50367872598)
passed at `5290531`. [v17 CI](https://github.com/azhidev/graphdesk/actions/runs/50456402936)
passed `testDebugUnitTest`, `assembleDebug` and `assembleDebugAndroidTest`,
verified the pinned test signer, package and alignment, then uploaded
`graphdesk-a7dec61-debug.apk` (code 17, `org.graphdesk.android`, APK SHA-256
`b62f113e388b2c4fcd92ae35d98e1205b06234134069a8d68117453d6302ae0f`).
Use the corresponding workflow summary for any documentation-only rebuild;
its artifact hashes may differ. Resource XML parsed and Kotlin string/drawable
references resolved in English and Persian. Instrumentation compiled, not
executed. See the [device batch](manual-acceptance.md#android-v17).

### Android Time Tracking v1

On 2026-12-01, on Ubuntu 24.04 x86-64 with pinned Rust 1.99.1, the
`feature/android-native` worktree at `74aedeb` plus this slice passed **130
Core tests and 20 UniFFI tests**. New tests cover concurrent writers and
activities, duplicate Start (including an acknowledged no-op replay after
End), independent End, stale request and revision guards, storage constraints,
rollback, restart/reopen, and graph/session isolation. Disposable fixed-path
and catalog-managed schema 10 fixtures upgrade in place with exact mixed-script
note content, revision, and graph/page/block IDs. An injected migration failure
leaves the old schema and active graph intact. The existing Python schema and
Habits checks also passed (19 and 12 respectively).

```sh
CARGO_PROFILE_TEST_DEBUG=0 CARGO_PROFILE_TEST_INCREMENTAL=false \
  cargo test --offline --locked -j 1 -p graph-ffi -p graph-core
python3 -B -m unittest discover -s tests -p test_schema.py
python3 -B -m unittest discover -s tests -p test_habits.py
(cd apps/android && ./gradlew --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest)
```

Host Kotlin bindings were generated from the updated native library and the
new method/record signatures checked. The Gradle command stopped before
configuration: neither `JAVA_HOME` nor a Java launcher is available in this
guest. Neither APK was built. The tracker instrumentation tests, including the
explicit Save workflow, were not run. No physical device was used. See the
[device procedure](android/time-tracking.md#device-verification-procedure-not-requested)
for the signed upgrade and force-stop checks still to run.

### M10.4.2 — Habits Insights

Run the focused renderer/controller and shared civil-date control checks, then the
full App compiled with a synthetic IPC fixture entry. The WebKitGTK fixture uses
disposable in-memory graphs; it checks presentation and lease/request wiring, not
Rust recurrence, real persistence, physical IME, or native Fedora acceptance.

```sh
node --test tests/editor/habits-insights.test.mjs tests/editor/habits-analytics-dates.test.mjs tests/editor/habits-ui.test.mjs tests/editor/busy.test.mjs
npm run check
npm run build
xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' dbus-run-session -- /usr/bin/python3 -B tests/webview/habits_insights.py
```

The focused Node run passed 29 tests, Svelte check and production build passed,
and the existing Habits and 420px shared-control WebView regressions passed.
The production Insights fixture passed 12 check groups on Ubuntu WebKitGTK 2.52.6
under Xvfb. Its eight captures are listed in
`test-artifacts/habits-insights-20261123-105528/manifest.json` (ignored locally).
Each uses synthetic IPC and records viewport, theme, language, and direction.
Visual review covered row spacing, readable mixed-direction names, the narrow
Custom form, and the Retry action next to the error/incomplete notice. The fixture
reported no horizontal overflow. See the [acceptance registry](manual-acceptance.md#m104--habits-analytics)
for pending native scenarios ANL-002/003. ANL-001 still depends on the deferred
individual analytics and visible timeliness workflow.

### M10.4.1 — Habits analytics core

Focused Ubuntu checks with Rust 1.99.1 and real disposable SQLite cover all
periods, leap/DST/skipped-day boundaries, historical schedule and archive
revisions, open vs. finalized windows, duplicate reports, void/restore,
explicit timeliness CAS, lapse lookback, graph isolation, reopen and large-history
work limits. Node checks verify Gregorian/Jalali date identity and preservation
of explicit metadata in the existing form. No analytics view shipped here;
ANL-001 remains PENDING for later UI and Fedora/Wayland acceptance.
The Habits Core suite passed 50 tests. Following a fix for numeric period names
and strict rolling-period decoding, all eight Core analytics tests and both
default desktop analytics tests passed. The focused SQLite Habits fixtures
(12), Node form/date checks (17), Svelte check and frontend build passed.
The production-protocol desktop Habits suite passed all 12 tests with one Cargo
job after the original compilation was killed by SIGKILL.

```sh
cargo test --locked -p graph-core habits
cargo test --locked -j 1 -p graphdesk-desktop --features tauri/custom-protocol habits
python3 -B -m unittest discover -s tests -p test_habits.py
node --test tests/editor/habits-analytics-dates.test.mjs tests/editor/habits-ui.test.mjs
npm run check
npm run build
```

### M10.3.4 — optional native habit notifications

Ubuntu, pinned Rust 1.99.1: 35 Rust Habits tests, 6 Rust migration tests,
10 SQLite Habits fixtures, and 59 focused Node tests passed. Svelte check and
production frontend build passed. `cargo check --locked -p graphdesk-desktop
--tests` type-checked the Rust-only plugin integration and mock IPC tests; it
does not execute them. The WebKitGTK/Xvfb `--native-notifications` and `--snooze`
modes of `tests/webview/habits_regression.py` passed with synthetic IPC. The native
fixture covers focus deferral, native blur event wiring, revalidation and the
independent Sidebar count. It does not call the real notification service. The
pending Fedora GNOME/Wayland cases (REM-007–009) are in the
[manual registry](manual-acceptance.md#m103--in-app-habit-reminders).

Final integration review replaced the 90-item delivery cap with one atomic
all-page claim; the Rust fixture claims 187 due occurrences at the default
page size and injects a failure on a later page to verify zero partial claims.
Focused scheduler fixtures also verify that an incomplete/failed read scan
never requests dispatch. Desktop IPC checks cover unavailable-service behavior,
reloading saved notification settings in a fresh app instance, and the
unreadable-preferences fallback (default UI values, dispatch fails closed).
Final review: 36 Core Habits tests, 9 desktop Habits and 4 notification-filtered
tests in each of the default and production-protocol configurations (one desktop
test overlaps both filters), 10 SQLite fixtures, and 10 focused scheduler tests
passed. Svelte check and production build passed. The production-built WebView
fixture passed eight check groups, including a synthetic click routed to Habits
Due without abandoning an open draft. Its seven screenshots and per-image
provenance are in `test-artifacts/habits-native-notifications-20261122-161313/manifest.json`.
They show production UI with synthetic IPC, not desktop notifications.

### M10.3.3 — Persistent Habit Snooze

Focused verification on Ubuntu 24.04 with Rust 1.99.1 and WebKitGTK 2.52.6.
The Rust Habits suites exercise actual SQLite, deterministic recurrence/deadline
inputs and scoped mock-runtime IPC. Migration checks cover additive upgrade,
rollback and unchanged definition/event history. Passed: 33 Habits Core tests,
6 focused migration tests, 8 desktop Habits tests in each of the default and
production-protocol configurations, 3 preferences tests, and 28 SQLite schema
checks (9 Habits and 19 general schema). Svelte check (zero errors/warnings),
production frontend build and 57 focused Node tests also passed. Reproduce with:

```sh
cargo test --locked -p graph-core habits
cargo test --locked -p graph-core migration
cargo test --locked -p graphdesk-desktop habits
cargo test --locked -p graphdesk-desktop --features tauri/custom-protocol habits
cargo test --locked -p graphdesk-desktop --features tauri/custom-protocol preferences::tests
python3 -B -m unittest discover -s tests -p test_habits.py
python3 -B -m unittest discover -s tests -p test_schema.py
npm run check
npm run build
node --test tests/editor/habits*.test.mjs tests/editor/extensions.test.mjs
xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' dbus-run-session -- /usr/bin/python3 -B tests/webview/habits_regression.py --snooze
```

The Snooze screenshot fixture uses compiled production App and Habits components
with synthetic IPC and a controlled WebView clock. Twelve Snooze check groups
and the ten-group `--reminders` regression passed. The seven captures and their
per-image provenance are in `test-artifacts/habits-snooze-20261122-115712/manifest.json`
(1300px desktop; 420px Persian RTL dark). Storage durability and
authoritative time are tested separately by Rust. Fedora/Wayland behavior,
physical input, accessibility services and real suspend/resume are not inferred
from this fixture. See REM-004–006 in the [manual registry](manual-acceptance.md#m103--in-app-habit-reminders).

### M10.3 — in-app Habit Reminders

Ubuntu focused verification: **27 Habits Core tests**, **7 desktop Habits tests
in each of default and `tauri/custom-protocol` modes**, and **44 Node tests**
passed. Frontend check found zero errors/warnings; production frontend build
passed. Core/desktop coverage includes real SQLite summary pagination,
recurrence boundaries, correction and session/enablement checks and restart
reconstruction. Node coverage includes paced scans, long timers, deadline/clock
movement, stale and late replies, and acknowledgement/reconciliation holds.

```sh
node --test tests/editor/habits-reminders.test.mjs tests/editor/habits-scan.test.mjs tests/editor/habits-ui.test.mjs tests/editor/habits-time.test.mjs tests/editor/extensions.test.mjs
xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/habits_regression.py --reminders
```

The reminder fixture and the existing full-App Habits fixture (same command
without `--reminders`) each passed at 1300px. The reminder fixture covers the
Journal badge, Due shortcut, zero geometry, held/lost completion replies,
correction/archive, failure feedback, graph/enablement and Persian RTL dark.
Five inspected captures and the manifest are in
`test-artifacts/habits-reminders-20261118-141320/`. Initial targeted runs exposed
unbound WebKit timers and a font-weight-dependent badge slot; both were fixed.
WebKitGTK/Xvfb uses synthetic IPC with expected DRI/accessibility-bus warnings.
This is not production native IPC, real suspend/resume or Fedora/Wayland
acceptance. See the [native inventory](manual-acceptance.md#m103--in-app-habit-reminders).

### WRITE-P3 — quiet header and save/recovery presentation

Recovery follow-up, 2026-11-16: [root cause, fix and boundaries](writing-p3.md#recovery-cleanup-warning-fix--2026-11-16).
The former failing TODO was reproduced as an active failure before implementation
and now passes. **68 focused Node tests PASS**, zero TODO/failures; frontend check
zero errors/warnings and production build PASS. **76 P3 compiled-UI checks PASS**
with synthetic IPC, including retained cleanup warning after delayed empty capture
and Recovery dialog closure, then acknowledged explicit cleanup retry. No new
storage or native acceptance is implied; Fedora/Wayland scenarios stay PENDING.

Historical UI-polish evidence before that fix:
[Implementation and exact evidence](writing-p3.md#final-owner-polish--2026-11-16):
2026-11-16 Ubuntu frontend check zero errors/warnings, production build PASS,
**65 focused Node cases PASS**, plus **one failing TODO** recording the existing
empty-capture/cleanup-warning lifecycle limitation (not fixed by this UI pass).
**73 P3 / 70 P2 / 107 P1-correction / 102 P1 browser checks PASS** and the existing
three-row structural/control probe PASS. Fourteen final P3 captures inspected,
including narrow Journal sheet, mixed titles and recovery comparison/failure. WebKitGTK/Xvfb
uses synthetic IPC, not native Fedora/Wayland or Rust/SQLite acceptance. Watcher
limit and expected DRI/accessibility warnings are recorded in the linked evidence.
Native scenarios remain in the canonical registry; no manual test was run/requested.

### Developer-only real Habits acceptance fixture

See [generation, read-only verification and isolated desktop steps](habits-acceptance.md).
The existing local Cargo 1.99.1 was found outside PATH; on this Ubuntu checkout,
the fixture's three focused Rust/SQLite tests and all **24** Habits core tests
passed. This supersedes the historical Cargo-unavailable statements below only
for those focused checks. A complete three-graph generation and separate read-only
baseline verification also passed (95/215/10 habits, zero events, integrity/FKs,
exact memberships and cursor traces). An initial test exposed read-only WAL opens
creating sidecars; immutable source inspection and private-copy core reads fixed
it before these passing runs. Rustfmt is absent from the pinned toolchain; the
formatting check is blocked and no component was installed. Desktop tests, both
full workspace configurations and native Fedora/Wayland acceptance have not been
run for this fixture task.

### Graph-wide Habits filtering follow-up — native acceptance pending

Current Ubuntu checks: Svelte check **zero errors/warnings**, production build PASS,
**113 Node tests PASS** (27 focused Habits cases), **44 Python/SQLite tests PASS**.
Compiled synthetic-IPC Habits fixtures PASS at **1300px and 420px**, including 215
mixed definitions, matches beyond the first 180 candidates, empty nonterminal scan
batches, due/negative and archived membership, and existing calendar/RTL/focus/form
recovery checks. Expected Xvfb DRI/accessibility warnings remain; no system repair.

New Rust storage tests cover 215 ordered mixed definitions, sparse/terminal scans,
cursor progression/no duplicates or skipped matches, query/status recurrence parity,
completion/void/restore and archive membership. They remain **uncompiled/unexecuted**:
Cargo is unavailable. Both `cargo test --locked --workspace` and
`cargo test --locked --workspace --features tauri/custom-protocol` were attempted
and returned `cargo: command not found`. Focused core/desktop Rust checks are also
blocked, not validated by SQLite or synthetic IPC. No dependency installation,
staging, commit or publishing occurred.

The new query uses the existing primary key and latest-event index, no schema
change. Reads retain one evaluation instant per cycle; Refresh/acknowledged writes
restart a bounded scan, with explicit Continue for sparse batches. Tests cover
coalesced rapid filter changes, stale replies/disposal, read errors retaining the
acknowledged page and mutation acknowledgement followed by refresh failure.
See [Habits UI](habits-ui.md) for design/limitations and disposable Fedora steps.
Earlier evidence below is historical, not additional validation of this revision.

### M10.2 calendar-aware entry follow-up — native acceptance pending

Current Ubuntu results: `npm run check` **zero errors/warnings**, production build
PASS, **109 Node tests** and **43 Python/SQLite tests PASS**, including **23 focused
Habits tests** (nine new time-entry cases). Compiled synthetic-IPC Habits fixtures
PASS at **1300px and 420px**; existing Tally and editor/control fixtures PASS at
1300px. Expected Xvfb DRI/accessibility-bus warnings remain. No system limits were
changed. `cargo test --locked -p graph-core habits` is blocked with
`cargo: command not found`; desktop Habits and both locked workspace configurations
(including `tauri/custom-protocol`) are also blocked/not run because Cargo is
unavailable. New Rust conversion/IPC tests remain uncompiled and unexecuted here.

Habits now defaults to ordinary Gregorian/Jalali date fields and a 24-hour clock,
with Advanced offset entry and explicit Now. `TimestampController` tests cover
calendar/digit validation, second/later-fold preservation, Normal/Advanced and
calendar/zone-only round trips, invalid zones, stale/coalesced conversions,
composition/disposal, unsupported Jalali dates and event/confirmation validation.
Protocol fixtures are synthetic; they do not execute Jiff. New Rust core and
desktop IPC tests cover real fold/gap/half-hour/skipped-date resolution, seconds,
strict bounds and existing enablement/session/ID/API/window/origin guards.

The compiled full-App fixture additionally exercises ordinary Gregorian/Jalali
entry, Persian digits, pending Save suppression (including programmatic submit),
late conversion replies retaining newer input/focus, unchanged later-fold edits,
zone-only edits, Now, Advanced entry, localized gap notice/actual time and RTL/narrow
form layout. An initial run exposed an effect-tracking loop: the configuration
effect now tracks only zone/calendar and invokes the controller untracked. A later
fixture assertion raced a pending DOM update; awaiting settlement fixed the test.
No system settings, dependencies or migrations changed. Results below for the
initial M10.2 interface are historical and do not validate this follow-up.

Rust compilation/tests and native Fedora/Wayland/real-IME/restart acceptance still
require the rebuilt revision on Fedora. See [Habits UI](habits-ui.md) for conversion
boundaries, session-local form limitations and disposable acceptance steps.

### M10.2 Habits UI — native acceptance pending

Implementation/limitations and disposable Fedora steps: [Habits UI](habits-ui.md).
The operator-reported M10.1 Fedora results (21 core/four desktop Habits tests,
existing `graphdesk test`, basic two-graph/Tally/restart) are historical; they do
not certify this new interface. Older pending statements below are retained as
historical evidence from those revisions.

Current Ubuntu agent-lab checks: Svelte check **zero errors/warnings**, production
frontend build PASS; **100 Node tests and 43 Python/SQLite tests PASS**. The final
Node integration run emitted ENOSPC file-watcher-limit warnings while inspecting
existing build artifacts, but all tests completed successfully; no system limits
or VM configuration were changed. Initial check caught a Svelte rune/local-name collision and
missing translation; both were fixed before the passing check. Node tests exercise
both creation paths, offset-only conversions/folds, validation, event semantics,
archive/correction, retained-ID uncertain retry, CAS conflicts, stale replies,
bounded cursor pages, due refresh and enablement revocation. Python/SQLite fixtures
exercise existing migrations/constraints, not Rust execution.

Compiled full-App WebKitGTK synthetic-IPC Habits fixtures pass at 1300px and 420px:
loading/error/empty, forms/default zone/summary, acknowledgement and duplicate
suppression, event history/confirmation/void/restore/archive, composition/cancel
guards, initial/return/detail focus, dirty departure and mocked close, A→B→A, disable/re-enable, RTL/Dark
and viewport bounds. These use programmatic events, including dialog cancellation,
not physical keyboard/real IME or native close delivery. Existing full-App Tally
and editor/control fixtures also pass at 1300px. Initial Habits fixture failed
because its exact-text Journal selector omitted the nested Today label; corrected
selector then passed. Expected Xvfb DRI/accessibility-bus warnings remain.

Run the Habits fixture (temporary loopback Vite is stopped by the runner):

```sh
xvfb-run -a -s '-screen 0 1300x1000x24 -nolisten tcp' dbus-run-session -- /usr/bin/python3 tests/webview/editor_flicker.py 3 1300 habits
# Repeat with width 420.
```

**Blocked:** `cargo test --locked -p graph-core habits`,
`cargo test --locked -p graphdesk-desktop habits`,
`cargo test --locked --workspace`, and
`cargo test --locked --workspace --features tauri/custom-protocol` each report
`cargo: command not found`. No tool installation/VM repair was attempted. No Rust,
production-protocol IPC, native Fedora/Wayland, real IME or restart-persistence
acceptance for this UI is claimed. No schema/dependency/ACL change was made.

### M10.1 habit timezone policy — Rust/Fedora validation pending

The [headless Habits contract](habits-core.md) now snapshots IANA timezone names,
uses elapsed UTC hours and local-calendar days/weeks/months/years, and explicitly
resolves folds earlier and gaps forward by their exact size. Legacy definition
JSON stays UTC without rewriting migration 007, events or historical revisions.
Settings adds only the default-zone override/resolved-zone feedback.

Current targeted results: `npm run check` **PASS, zero errors/warnings**;
**11 Node lifecycle/capability tests PASS**; **14 SQLite extension/habit tests
PASS**, including additive timezone JSON and unchanged historical instants.
Full-App WebKitGTK synthetic-IPC Settings/extension fixture **PASS**: System
default, explicit override, rejected override retaining saved preference, reset to
System, independent language/calendar/theme and remount restoration. These mocks
validate UI wiring, not Rust timezone calculations or native persistence.

Eight additional timezone Rust tests and updated legacy tests cover DST folds,
gaps, Lord Howe half-hour transitions, Apia's skipped date, leap/month clamping,
Fixed/After Completion, legacy UTC, persisted defaults/revisions/retries and graph
isolation. **Cargo remains unavailable: Rust compilation/tests and Cargo lock
resolution are unverified.** Jiff 0.2.38 was already locked/cached; the lock change
adds only a direct graph-core dependency edge. Registry requests timed out; no
runtime installation or infrastructure repair was attempted. Initial frontend
check caught the nullable preference in the select-only helper; narrowing its key
type corrected that error. Expected Xvfb DRI/accessibility warnings remain.

Before native acceptance run the locked Rust habit/preferences and workspace
tests on Fedora with timezone data, then rebuild. Use disposable graphs to check
Settings changes affect new schedules only, explicit zone edits create revisions,
UTC legacy schedules/events remain unchanged, and switch/restart/disable retain
data. No Habits dashboard, reminders or M10.2 work is included.

### M10 Habits headless core — Rust/Fedora validation required

[Habits core](habits-core.md) documents UTC interval/calendar semantics, Fixed vs
After Completion, negative explicit reports, event retry identity and correction.
`npm run check`: zero errors/warnings. **11 focused Node tests PASS** (Habits/M9
lifecycle, capability and revoked-call checks). **32 SQLite checks PASS** across
Habits, extension and existing schema fixtures; six new Habits cases cover schema
constraints, indexed queries/keyset history, graph/revision FKs, failure rollback,
reopen/retention and upgrade rollback. These execute actual SQL, not Rust logic.

**18 new Rust tests added but not compiled or executed**: eight recurrence/domain,
seven storage, one strict protocol and two adapter/ACL cases. Cargo is unavailable;
the UTC/DST/leap-boundary recurrence implementation and real session IPC remain
Fedora validation requirements. Review also corrected the response discriminator
to snake_case to match TypeScript and added a Rust serialization assertion.
No full frontend/UI, notifications or native acceptance is claimed for this phase.
No dependency or historical migration changes were needed; schema 7 is additive.

### M9 extension foundation — Rust/native integration pending

The [extension architecture](extensions.md) describes the bundled registry, graph
lifecycle, API-v1 declarative UI and bounded schema-6 storage. Ubuntu results:
`npm run check` zero errors/warnings, production build PASS, **86 Node tests PASS**,
and **36 Python/SQLite tests PASS**, including seven new extension-schema fixtures.
Eight new Node cases cover lifecycle, revocation, graph/restart isolation, stale
replies, capabilities, failure containment and navigation. Added Rust core/protocol/
IPC tests are **uncompiled and unexecuted: Cargo is unavailable**. SQL fixtures do
not replace Rust execution.

Full-App WebKitGTK synthetic-IPC extension fixture PASS at 1300px and 420px:
Settings enable/disable,
acknowledgement/rapid-action suppression, A→B→A isolation, failure/retry, Page
navigation after failure, Persian RTL/Dark presentation, viewport bounds and remount restoration.
The existing editor/control fixture also PASS with a disabled-extension response.
Early extension runs timed out when a synthetic graph shortcut fired before the
previous navigation wrapper unlocked; awaiting normal UI settlement corrected the
fixture, without changing production guards. Expected Xvfb DRI/accessibility-bus
warnings remain.

These results do not prove Rust IPC integration, native restart/durability,
keyboard/IME or Fedora acceptance. Run the locked Rust suites and rebuilt Fedora
steps in `extensions.md` before accepting native integration. No third-party
execution or M10 work is included.

### M8 editor controls polish — native acceptance pending

Undo/Redo now distinguish intrinsic history exhaustion (`disabled`) from temporary
mutation/composition locks (the existing `busyControl`). The task status control
uses a compact, icon-labelled native popover instead of the disabled native select.
Only acknowledged task state is displayed; the same controller/API handles task
writes and history. Legacy CANCELLED remains readable, not newly assignable.

Focused checks passed: `npm run check` (zero errors/warnings) and **43 tests** in
the editor controller, render and busy test files. The extended WebKitGTK fixture
passed at 1300px and its isolated control mode at 420px, checking pending control appearance/activation,
task acknowledgement/failure, selection, undo/redo, composition guards, menu keys,
selected-state semantics, focus return, viewport-edge placement and Light/Dark in
LTR/RTL. Run via the existing Xvfb/D-Bus command with
`tests/webview/editor_flicker.py 3` for full-App checks, or
`tests/webview/editor_flicker.py 3 420` for isolated narrow control checks. The
fixed-coordinate production smoke's keyboard task entry now explicitly opens
the popover; that native Rust/Tauri suite requires a rebuilt executable and is
not validated by these synthetic-IPC checks. The composition extension initially
exposed a missing `recovery_clear` fixture response, producing a legitimate error
notice/layout change; supplying that synthetic acknowledgement fixed the fixture,
without changing production recovery behavior. WebKit's expected Xvfb DRI and
accessibility-bus warnings remain. No full schema/Rust/native suite was rerun for
this frontend-only control change.

On a rebuilt Fedora application with disposable data, confirm stable Undo/Redo and
status controls during Enter/Indent/Outdent, real keyboard/mouse menu operation,
outside dismissal, Escape/Tab focus, task acknowledgement/failure and undo/redo.
Repeat Light/Dark, RTL, narrow and scrolled top/middle/bottom positions, plus real
IME composition. Ubuntu fixtures do not certify Fedora paint, accessibility or IME.

### M8 Open Journal button — Fedora confirmation pending

The date picker's `disabled={locked}` conflated temporary editor mutation locking
with intrinsic unavailability. `locked` includes `editor.working`; the shared
`button:disabled` rule therefore changed Open Journal opacity from 1 to .55.
The full-App WebKitGTK regression reproduced that styling change before the fix;
this is a native disabled-state transition, not conditional rendering/remounting.

App now passes the existing lock as CalendarPicker's `busy` prop. The button uses
the existing `busyControl` action; the submit handler also checks busy/disabled
to cover implicit submission and `requestSubmit()`. Native `disabled` remains
available for intrinsic unavailability, and date fields stay locked during busy
operations. No editor, Rust, recovery or shared CSS logic changed.

`npm run check` (zero errors/warnings), `npm run build` and all **78 editor tests**
passed. The existing `tests/webview/editor_flicker.py 3` fixture, run through the
documented Xvfb/D-Bus command, passed with the date disclosure expanded: unchanged
button DOM/computed opacity, visibility and colors during Enter/Indent/Outdent,
blocked pending click/form submission, successful Journal navigation afterward,
Page navigation, focusability, Light/Dark and Persian RTL, plus all four intrinsic
disabled/busy combinations. An initial post-fix focus check correctly failed while
the fixture's disclosure was closed; the fixture now expands it before testing.
Expected accessibility-bus/DRI warnings remain; no sandbox settings were changed.

These are Ubuntu WebKitGTK synthetic-IPC checks, not native physical keyboard,
IME, assistive-technology or Fedora acceptance. After review/commit and a native
Fedora rebuild, expand Journal date on a disposable graph, select a block and
repeat Enter/Tab/Shift+Tab in Light/Dark and RTL. Open Journal must not dim or
blink; pending activation must be ignored, and activation after completion must
open the chosen date normally. Confirm Page/Journal navigation remains stable.
**M8 remains pending native Fedora confirmation.**

### M8 remaining structural-editor flicker — Fedora acceptance pending

The [structural-editor investigation](editor-structural-flicker.md) reproduces
inline-link dimming and refresh-time DOM removal without row/editor remounting.
Same-document refreshes now retain inert link regions; page/session changes still
clear them. Full-App WebKitGTK DOM/style fixtures passed at 3 and 5,000 rows with
sparse links. Dense-link performance and native Fedora visual acceptance remain
unverified; see the investigation for warnings, failed probe attempts and the
focused native checklist. This does not claim all link-free native flicker resolved.

### M8 global navigation/editor flash — Fedora confirmation pending

The [global flash investigation and native handoff](global-ui-flash.md) supersedes
any inference that the earlier BlockRow fix alone resolved the full-shell symptom.
The current full-App WebKitGTK fixture reproduced global notice insertion and
shell-button dimming without shell remounting; corrected fixtures passed at 3 and
5,000 rows. Final frontend check/build, 77 Node tests and 29 Python/SQLite tests
passed. These are not Rust/native Fedora acceptance. The earlier editor correction
is retained; native retesting remains required before closing M8.

### M8 startup-default clarification and editor flash

The [visual-flash investigation](editor-visual-flash.md) records a reproduced
pending-operation document-opacity change without an outline remount, the localized
availability correction, 73 passing Node tests, 29 Python/SQLite checks, and
before/after temporary Svelte/WebKitGTK fixtures at 3 and 5,000 rows. These are not
native Fedora acceptance or rebuilt Rust/Tauri integration evidence. Startup defaults
were already enabled for genuinely fresh installs; existing profile settings remain
unchanged. Both tasks still require the documented Fedora retest.

### Fedora alpha evidence runner — Ubuntu rehearsal only

The [developer-only runner](fedora-alpha-runner.md) reuses the production
WebView `--review`/`--reliability`/`--shell`/`--navigation` suites, Core
large-page fixtures and Linux process sampler. Before the chooser redesign,
`--local` rehearsal in this
Ubuntu VM passed all four suites with explicit Xvfb/X11 screenshots; closed-graph
copy/restore matched SQLite integrity/FK checks, file and text hashes and
page/block/journal/reference counts. A separate disposable live WAL copy was
refused. At that time schema/unittest discovery reported **25 passed**, including read-only
RPM inspection mocks and archive exclusion of raw app logs/databases. Actual
read-only RPM query was **BLOCKED** here because the `rpm` utility is absent.

The existing 1,000/5,000 single-page fixture copies produced 30-second idle
Xvfb process-tree PSS/CPU measurements with `missing_pss=0` and screenshots
of the page displayed; these are evidence of a measurement, **not** native
Fedora performance certification or interaction latency. The no-perf and perf
Ubuntu rehearsal outputs live only in ignored `test-artifacts/` and are not
Fedora results. Native package installation, upgrade/uninstall, Wayland focus,
GNOME launcher, IME and accessibility remain NOT TESTED until separately run.

For the post-chooser frontend, `npm run check`, `npm run build`, 66 editor
tests and 29 Python schema/fixture unit tests passed in Ubuntu. `cargo test`
was unavailable in the VM (`cargo: command not found`). A probe of the old
debug executable showed the **old** chooser and failed before opening a graph;
it is not verification of the changed frontend. Review/Shell native automation
uses previous startup coordinates and must be adapted and rerun with the
newly built Fedora binary before claiming regression coverage. This is a
test-harness mismatch, not evidence of a product defect. Native Wayland focus,
caret, real IME and 5,000-block indent/outdent remain unverified.

### Milestone 8 VM packaging and offline graph copy

The opt-in Linux alpha Tauri configuration builds `.deb` and `.rpm` in the Ubuntu
VM with production frontend assets (not the dev server). The Debian payload
contains a desktop launcher, icon sizes and `/usr/bin/graphdesk-desktop`; the
RPM bundler completed, but native Fedora manifest/runtime/install checks remain
pending. `tests/test_linux_alpha.py` runs the exact guarded offline copy and
read-only integrity/foreign-key verification snippets in
[data](data.md#backup-and-upgrade) on disposable databases: live WAL refuses a bare main-file copy, a closed
database copies, no-overwrite refuses an existing destination, and a separate
restore preserves Unicode text and graph identity. A graph-core test verifies
the same closed-copy path against a real graph reopened by the Rust API.
Neither test proves package upgrade/uninstall preservation or copies unresolved
private recovery drafts; the full native Fedora trial is in
[distribution](distribution.md#linux-alpha-build-and-validation).

### Recovery recurrence investigation — disposable data only

`--reliability` now tests production IPC with three additional synthetic
multi-block private snapshots: after normal exit it records IDs/timestamps,
restarts, confirms all are still listed, confirms each discard in the UI,
checks the exact remaining IDs after each deletion, closes normally, restarts,
and checks that zero records remain and canonical block text is unchanged.
The original writer-lock, forced-interruption, comparison, explicit recovery,
and failed-save assertions remain. The extra rows are fixture data inserted
**only while the disposable app is stopped**. Rust Core tests exercise durable
multi-record removal/clear and reopen; editor tests exercise overlapping saves,
multiple blocks, rapid input and delayed acknowledgements.

No recurrence of *resolved* snapshot IDs has been reproduced in those isolated
checks. A dismissed banner is not a resolved snapshot: the sidebar's Review
entry remains available. `Saved` means canonical graph text was acknowledged,
not that every older private snapshot has been dismissed or deleted. A cleanup
failure retains the snapshot and reports an editor warning. Without a before/
after list of IDs and timestamps from the affected Fedora run, its cause is
not established; do not delete or edit that user's recovery store to investigate.

For an independent **native Fedora** reproduction, use only new disposable
paths (the commands below must not point to an existing graph or application
directory):

```sh
base=$(mktemp -d)  # private, disposable test directory
export XDG_CONFIG_HOME="$base/config" XDG_DATA_HOME="$base/data" XDG_CACHE_HOME="$base/cache"
mkdir -m 700 -p "$XDG_CONFIG_HOME" "$XDG_DATA_HOME" "$XDG_CACHE_HOME"
./target/release/graphdesk-desktop  # create "$base/test.sqlite3" via Create graph
```

On several blocks, edit rapidly and wait for Saved; for a separate trial use
a SQLite writer lock on **only** `$base/test.sqlite3`, capture finalized drafts,
then release the lock and retry. Resolve each entry via Compare / Recover or
confirmed Discard (the notice's × only hides the notice). Record the UI count,
whether Review remains in the sidebar, and exact persisted text. Close the
app normally before each database inspection and before restarting it with the
**same** three XDG paths. Locate the one disposable store under `$base/data`
(do not search other application directories):

```sh
find "$base/data" -type f -path '*/recovery/*.sqlite3' -print
sqlite3 -readonly "$store" 'SELECT id,graph_id,block_id,revision,updated_at FROM recovery_drafts ORDER BY updated_at,id;'
sqlite3 -readonly "$store" 'PRAGMA integrity_check;'
```

Set `store` to the displayed disposable path, never a personal recovery file.
Collect the metadata-only query **before resolution**, **after all explicit
resolutions and normal exit**, and **after restart and normal exit**. Expected
after resolution and restart: zero rows and zero UI records. If IDs survive,
investigate failed deletion; if new IDs appear, investigate new captures; if
the store is empty but UI reports records, investigate enumeration/refresh.
Report failure messages and timings without note text. Unresolved versions
expire on list after 14 days; don't treat expiry as evidence of successful
resolution. This procedure is a handoff, **not** a Fedora result.

### Phase 4 Ubuntu regression status

The production `--daily` fixture now targets the active task selector through
keyboard focus for its first status change, and uses updated workspace,
dialog, reference and graph-chooser positions elsewhere. It still checks exact
SQLite content, task transitions, canceled/confirmed subtree deletion, retained
drafts under a writer lock, normal close/reopen and graph isolation. Run with
`python3 tests/webview/smoke.py --daily --artifacts test-artifacts/phase4-daily`.
The fixture is fixed-geometry Ubuntu/Xvfb automation, not a native Fedora or
assistive-technology check. The `--navigation` fixture waits for and focuses
the actual native Open/Create dialog instead of assuming it appeared after a
fixed delay. The `--persian` fixture closes Settings explicitly, enters the
Jalali picker fields on the RTL sidebar, and restores the pending note via its
notice before asserting exact text on restart. Run these suites separately;
neither Xvfb's window-manager-less focus behavior nor XKB layout input proves
native compositor activation or real IME candidate behavior.

Run from the repository root with the README's toolchains/native prerequisites:

```sh
npm run check
npm run build
npm run test:editor
npm run test:schema
cargo test --locked --workspace
cargo test --locked --workspace --features tauri/custom-protocol
```

Frontend checks/build cover Svelte/TypeScript and production assets. Node tests
cover controller, shortcuts, dates, search and links. Python checks execute actual
migration SQL using Python SQLite, not the Rust migration runner or IPC. Temporary
fixtures use the OS temp directory; no project-specific absolute path is required.

Rust core tests cover migrations, rollback, constraints, Unicode, filesystem paths,
history and reopen. Adapter mock-runtime tests cover dispatch, errors, sessions and
non-main-window/remote-origin denial. Production-protocol tests use the generated
production ACL. Mock IPC is not a real WebView test.

### Readiness review validation — 2026-10-23

On Ubuntu 24.04, Node 24.21.0 and Python 3.12.3:

- Frontend check: zero errors/warnings; frontend build passed.
- Node tests: 20 passed; schema tests through the new launcher: 15 passed.
- Locked workspace tests: 31 core + 3 IPC passed in both default and
  production-protocol configurations, including the new spaced/Unicode path test.
- Unbundled Tauri release build passed.
- Local documentation links, Fedora shell-block syntax, schema-launcher JavaScript
  syntax and Linux smoke-fixture Python syntax passed.

Rust validation explicitly selected an installed `stable` toolchain after checking
that `rustc +stable --version` reported exactly the pinned **1.99.1**; this is not
permission to substitute a different compiler. Tests used `cargo +stable`, and
the Tauri build used `RUSTUP_TOOLCHAIN=stable`. Repository pins were unchanged.
The GUI smoke fixture was **not rerun** in this review; its temporary-directory
and interpreter changes have syntax checks only. The Windows launcher branch,
native Windows/macOS builds, installers and performance metrics were not tested.

## Compatibility record

### Mixed-direction outline structure — 2026-10-30 (Ubuntu/Xvfb; Fedora pending)

Outline rows now inherit the page's LTR/RTL layout rather than deriving their
flex direction from individual text. Markers, task selectors and depth-based
indentation share that edge; the controls precede the text in visual and tab
order. Native textareas and inactive text buttons still use `dir="auto"` for
character order, while their CSS **text alignment** follows the shared outline
edge. No text, input commands, persistence, or draft notification path changed.
The previous per-block structural direction described below is historical and
is superseded by this correction.

`python3 tests/webview/smoke.py --review --artifacts
test-artifacts/webview-outline-structure-review` captures production Light,
Dark, and Persian RTL layouts with Persian-parent/English-child,
English-parent/Persian-child, three-level mixed-language nesting, and long
multiline wrapped content. The fixture checks RTL rapid ASCII key input,
mixed-script text, selection/movement without mutation, native multiline edit,
undo/redo, and exact save/reopen via disposable SQLite data. `--shell --artifacts
test-artifacts/webview-outline-structure-shell` exercises source focus, task
selector placement, undo/redo, navigation and persisted RTL preferences.
`--reliability` remains the separate production recovery regression.
Unit tests cover composition and rapid drafts, while `tests/perf/editor_revision.mjs`
models scoped draft notifications. These Ubuntu/Xvfb results are **not** a real
Persian IME candidate/caret/selection or 5,000-row WebView latency check on
native Fedora.


### Recovery and mixed-direction outline — 2026-10-30 (Ubuntu/Xvfb; Fedora pending)

Recovery uses a compact dismissible notice above the workspace. Dismissing it
does not remove the private draft; the sidebar's Review recovery drafts entry
opens a focused modal with the existing read-only comparison, revision-guarded
recover, and separately confirmed discard. The header's current save status is
independent of the older local snapshot notice; failed saves still display the
prominent header/editor error. New or updated snapshots can resurface the
notice. Native dialogs support Escape, tab traversal and focus return.

The outline row's marker, content and task control follow the first strong
letter of **acknowledged** content, independently of the UI language; native
textareas and inactive block buttons retain `dir="auto"`. This is presentation
only: drafts, caret/IME, stored Unicode, commands, block order, and persistence
are unchanged. An inactive text button sizes to its content so it stays near
its marker even in the opposite-language UI. Indentation still follows each
row's logical start; opposite-direction parent/child rows can occupy opposite
edges of the page. Evaluate that visual hierarchy on Fedora before any further
outline changes; do not silently change editing semantics to force alignment.

From a locked unbundled release build, `python3 tests/webview/smoke.py
--reliability --artifacts test-artifacts/webview-recovery-bidi-reliability`
checks a real SQLite write lock, an exact private snapshot, restart with an
external graph edit, Light/Dark/RTL notice screenshots, dismissal without data
loss, review/Escape/reopen, comparison close, discard cancellation, explicit
recovery, draft cleanup, block identity and exact restart. `--review --artifacts
test-artifacts/webview-recovery-bidi-review` captures Light/Dark/RTL nested
English/Persian outlines and checks exact mixed-script edits in RTL, undo/redo,
and reopen. `--shell --artifacts test-artifacts/webview-recovery-bidi-shell`
covers search-to-source and navigation with the new row layout. Node editor
tests cover rapid drafts, native movement contracts, and simulated composition;
the two `tests/perf/editor_*.mjs` files model 5,000-block draft notifications
and lookups, **not** real WebView input latency. Ubuntu/Xvfb production IPC is
not native Fedora/Wayland, real Persian IME candidate handling, caret/selection
visual inspection, or assistive-technology testing.


### UI Foundation Phase 3B — 2026-10-30 (Ubuntu/Xvfb, Fedora pending)

Tasks now shares the Journal's 812px content width and logical padding, with
compact filter controls and quiet rows showing task content before status and
source. Search keeps the original controller, result order, keyboard selection
and source focus, but distinguishes page titles from block snippets, uses one
scrolling sidebar, and offers an explicit keyboard-accessible clear control.
Empty Tasks filters no longer suggest creating TODO tasks when viewing DONE.
The editor and scoped per-block draft path were not changed.

After an unbundled production build, run `python3 tests/webview/smoke.py
--review --artifacts test-artifacts/webview-phase3b-review` for Light/Dark and
Persian RTL Search/Tasks screenshots, filtered task/source/Back, empty filters,
Search no-results/clear, nested text undo/redo and exact reopen. Run `--shell
--artifacts test-artifacts/webview-phase3b-shell` for keyboard search-to-source,
draft persistence, task status/undo/redo, history and RTL overlay/reopen. These
use disposable graphs and native production WebKitGTK IPC under Ubuntu/Xvfb,
not native Fedora, real Persian IME or assistive technology.

**Deferred editor visual concern:** On Persian RTL pages, right-aligned block
markers can be far from auto-direction English text. Validate that spacing with
mixed-script native input and caret/selection on Fedora before a separate
focused corrective pass; do not infer a safe bidi fix from these Tasks/Search
captures. The old `--daily` fixed-coordinate fixture still misses the moved
task selector; it is not passing Phase 3B evidence. Real 5,000-block WebView
responsiveness likewise requires a native comparison, not the synthetic model.


### UI Foundation Phase 3A — 2026-10-29 (Ubuntu/Xvfb, Fedora pending)

The Journal heading now presents the selected calendar as a localized long-form
date, without changing the stored civil-day key or the compact sidebar date.
Renamed journals retain their actual titles. The duplicate date beside the day
controls was removed. Undo/Redo remain visible; indentation, movement, deletion
and editing-shortcut help are in the keyboard-reachable More menu. The editor
keeps native textareas and the same controller/row-revision contract; ordinary
inactive blocks no longer each display a task selector. Activate a block to
change its task status; assigned tasks keep a compact selector visible.

Build the production binary and run `python3 tests/webview/smoke.py --review
--artifacts test-artifacts/webview-phase3a-review-final` for English Light/Dark,
Persian RTL/Jalali and focused nested-row captures. The fixture also edits a
nested mixed-script block, checks undo/redo, and confirms exact text after a
normal close/reopen. `--shell --artifacts test-artifacts/webview-phase3a-shell`
checks search-source focus, task status/undo/redo, the contextual action menu,
history and saved preferences. Editor tests cover rapid drafts, delayed saves,
caret/selection, composition, nested structure, task edits and recovery. Run
`node tests/perf/editor_revision.mjs` and `node tests/perf/editor_input.mjs` for
the 5,000-row synthetic notification/lookup models; neither measures WebView
mount, rendering or typing latency.

These are Ubuntu/Xvfb production WebKitGTK tests, **not** native Fedora/Wayland,
screen-reader, real Persian IME candidate/preedit or 5,000-block interactive
responsiveness evidence. The pre-Phase-1 fixed-coordinate daily smoke still
requires rebasing at its old task-selector position; do not report it as passing.


### UI Foundation Phase 2 — 2026-10-29 (Ubuntu/Xvfb, not Fedora)

Settings is a native modal with four independently persisted preferences, a
keyboard-accessible close control, Escape and focus return. The narrow workspace
sidebar has a scrim, Escape/outside-click dismissal, contained keyboard focus
and a mounted editor; the content is inert only while the overlay is open.
Recovery and save failures remain in the visible notices/editor controls, while
routine footer copy has been removed. No schema, Core, block-input or routing
changes were made.

Run the production capture fixture with `python3 tests/webview/smoke.py --review
--artifacts test-artifacts/webview-phase2-review` after an unbundled release
build. Its nine screenshots include light/dark English Journal, Persian RTL
Journal, Settings, Search, and the narrow sidebar closed/open. The `--shell`
fixture additionally checks persisted preferences after restart, source focus,
Tasks/history and narrow search. These runs use an authenticated isolated Xvfb
display, a disposable graph, and native WebKitGTK IPC; they are **not** native
Fedora/Wayland, real Persian IME or assistive-technology evidence. Legacy
fixed-coordinate daily/reliability/Persian/navigation smoke suites still require
individual rebaselining for the Phase 1 shell before claiming coverage.

### UI Foundation Phase 1 — 2026-10-29 (Ubuntu guest, not native Fedora)

Svelte check (zero errors/warnings), frontend build, 62 Node editor/navigation
tests and a locked unbundled Tauri release build passed. The production WebView
shell fixture runs on authenticated Ubuntu/Xvfb via `python3 tests/webview/smoke.py
--shell --artifacts test-artifacts/webview-phase1-shell`; it exercises a disposable
graph, capture, search-source focus, Tasks/Back, saved theme and independent
Persian/Jalali preferences, narrow RTL overlay, close and reopen. Screenshots
were inspected for English LTR and Persian RTL/dark presentation. This is not a
real Persian IME, screen-reader, Fedora/Wayland, hardware graphics or 5,000-block
performance measurement. The legacy `--daily` fixed-coordinate WebView fixture
was attempted but its initial path click missed the newly centered chooser;
remaining old coordinate suites need rebaselining before they can provide fresh
coverage for this shell. Existing editor/controller tests still cover draft,
composition and navigation guards; Rust persistence/IPC tests for the theme
preference passed in the preceding theme commit. No native Fedora validation
has been performed for this phase.

### Milestone 6 graph management and navigation — 2026-10-26

On the isolated Ubuntu 24.04 guest, both locked Rust workspace configurations
passed **63 core + 21 desktop/ACL tests** each. The new cases cover private registry
validation and bounded writes, opt-out, Unicode paths, identity and migration
guards, exclusive creation, staged activation/cancellation/reconciliation, stale
sessions, native-dialog capability denial and preserved recovery access. The
SQLite schema migrations themselves were not changed. Frontend tests cover
candidate handoff, failed saves/composition, bounded navigation, shortcuts and
page filtering. Graph picker and single-instance plugins are registered only in
the desktop adapter; no general filesystem permission was added to the WebView.

**60 Node tests** and **19 actual SQLite schema fixtures** passed. Svelte/TypeScript
reported zero errors/warnings, and the locked unbundled Tauri release build passed.
All four WebView suites passed against that production binary:

```sh
python3 tests/webview/smoke.py --navigation --artifacts test-artifacts/webview-m6-navigation-final
python3 tests/webview/smoke.py --daily --artifacts test-artifacts/webview-m6-daily-final
python3 tests/webview/smoke.py --reliability --artifacts test-artifacts/webview-m6-recovery-final
python3 tests/webview/smoke.py --persian --artifacts test-artifacts/webview-m6-persian-final
```

The navigation run used two disposable graphs, real native open/save/cancel dialogs,
clipboard/keyboard input, SQLite inspection and private app configuration under
authenticated Xvfb. It verified opt-in/opt-out and automatic reopening, Unicode
file paths, page and task-source Back/Forward, read-only journal preview, graph
isolation, blocked switching on a real writer lock followed by an explicit Retry,
and integrity/foreign-key checks on both graphs. The daily, recovery and bilingual
suites repeated their existing regressions; the Persian run observed first-note
private capture after **0.80 s** under a writer lock (one observation, not a
durability deadline). Screenshots of native switching, retained failed-save text,
returned Tasks filters, and the opt-out startup were reviewed. Artifacts are
ignored disposable data. This is production WebKitGTK evidence, not an
accessibility or cross-platform test; coordinates are fixed for Linux/Xvfb.

Earlier navigation attempts missed displaced buttons after a failed save and
showed Xvfb native-dialog focus limitations; the fixture now focuses the native
dialog explicitly and clicks the visible Retry control. No app save/composition
guard was weakened to make the fixture pass.

Second-launch focus activation is **not validated** by the window-manager-less Xvfb
fixture: the second process exits without opening its graph argument, but the
existing window did not regain focus from a separate test window. Check focus with
an actual Fedora/Wayland compositor before claiming that behavior works there.
Real Persian IME candidates, scaling/reflow, screen readers, Windows/macOS builds
and power-loss are likewise separate unvalidated checks, not implied by these
synthetic and Xvfb runs. No sandbox/VM networking changes or host installs were
used.

### Milestone 5 bilingual input/calendar validation — 2026-10-25

On the existing isolated Ubuntu 24.04 guest, Node 24.21.0, Python 3.12.3, WebKitGTK
2.52.6 / GTK 3.24.41 and pinned Rust 1.99.1 (`stable` verified to match the pin):

- Locked workspace tests passed in **both default and production-protocol modes**:
  **60 core/recovery + 8 IPC/ACL + 2 preferences tests**, zero failures.
- **50 Node tests** passed, including all prior editor regressions, all-day Jalali
  round trips over the approved interval, Nowruz/Esfand/Gregorian leap boundaries,
  digit parsing, localization fallback/interpolation, Persian-layout shortcut guards,
  pending capture timing/failure, lost/never-arriving acknowledgements and composition
  during capture, canonical submission and post-submit page loading.
- **19 actual SQLite schema fixtures** passed, including normalized-index backfill,
  exact-source preservation, mixed digit/Yeh/Kaf/ZWNJ matching, joined-word negative
  cases, trigger updates/deletes, migration failure and rollback.
- Svelte/TypeScript: **zero errors/warnings**. Frontend production build and unbundled
  locked Tauri production build passed. Only `jalaali-js` 2.0.1 was added as a runtime
  dependency package; existing `serde_json` is now a direct adapter dependency and
  the existing rusqlite dependency enables scalar functions. No historical graph
  migration was changed.

All three production WebView suites passed against the final built assets:

```sh
python3 tests/webview/smoke.py --daily --artifacts test-artifacts/webview-m5-daily-final
python3 tests/webview/smoke.py --reliability --artifacts test-artifacts/webview-m5-recovery-final
python3 tests/webview/smoke.py --persian --artifacts test-artifacts/webview-m5-persian-final
```

The daily and existing-block recovery suites retain Milestone 4 coverage described
below, including ordinary journal/page/task/link/search workflows, subtree/history,
graph switching, busy-error retained drafts, normal-close flushing, restart and
SIGKILL recovery. The bilingual suite additionally verifies:

- English → Persian → English chrome, with calendar/search choices independent and
  persisted across process restarts; the final English UI still displays Jalali dates.
- Persian/Arabic-digit Jalali selection, localized unsupported-date feedback only
  after an actual attempt, and a valid Nowruz date preview. A persistent observer's
  `PRAGMA data_version` plus page/journal identities prove preferences/calendar
  changes and absent-date browsing perform no canonical commits.
- Private first-note capture while a real graph writer lock is held, no early page
  or block, SIGKILL/restart, explicit restoration without submission, atomic submit,
  conditional cleanup and subsequent reopen. The final run observed the durable
  capture after **0.81 s** from paste initiation; this is one smoke observation,
  not a latency benchmark or a zero-loss/power-failure guarantee.
- Exact native clipboard selection of mixed Persian/English, punctuation, URL,
  Persian/Arabic/ASCII digits, ZWNJ, multiline text and emoji. A real XKB Persian
  layout on the owned disposable X display plus physical XTest keycodes exercises
  Persian letter entry and the non-Latin Ctrl+K fallback. The display's US layout
  is restored in `finally`; no system or host keyboard configuration is changed.
- Original versus Persian-friendly result behavior, source-block focus and edits,
  raw Unicode persistence, graph/private integrity and graph foreign-key checks.

Reviewed screenshots include unsupported feedback, the restored Persian first-note
form, normalized results, English/Jalali independence, RTL chrome and mixed text.
Artifacts are ignored fixture data, not committed notes. Production testing found
and fixed lost focus after asynchronous first-note discard. Fixture corrections
also address native-select Escape reverting a choice, changed layout coordinates,
and waiting for private cleanup acknowledgement rather than merely observing the
canonical commit. No application safety guard was weakened to make a fixture pass.
Final review also removed an accidental new first-note size restriction: oversized
nondestructive first-note submissions now follow the established save-and-clear-
unretainable-history rule, with a dedicated core regression.

A separate **in-memory Python SQLite** fixture with 1,000 synthetic blocks measured
allocated pages at **1,179,648 → 1,773,568 bytes**, migration/backfill about **39.37 ms**
and 1,001 normalizer calls (one page + 1,000 blocks). Task-only/no-op content updates
made zero normalization calls; one changed block made one call. This is a small SQL
fixture measurement, not a Rust IPC/WebView throughput benchmark or a universal
storage multiplier. Derived indexes deliberately increase graph size/write cost.

Native XKB input is **not an IME candidate/preedit service**. Composition ordering
tests use deterministic transports/events; an actually dropped WebView response
was not injected. `ibus`/`fcitx5` executables were unavailable on PATH, and the private
session still reports a missing accessibility bus. Real IME services, screen readers,
physical hardware/Wayland, zoom/scaling, Windows/macOS and power-loss remain
unvalidated. Sandbox, ACL and VM networking were unchanged; no system packages or
services were installed. Milestone 5 is ready to close within the tested local,
single-user Ubuntu scope, not as a cross-platform or assistive-technology guarantee.

### Milestone 4 daily workspace validation — 2026-10-25

On the existing Ubuntu 24.04 guest, Node 24.21.0, Python 3.12.3 and pinned Rust
1.99.1 (installed `stable` verified to match the pin):

- 51 Rust core/recovery + 6 mock IPC/ACL tests passed in both default and
  production-protocol configurations, including read-only journal lookup,
  renamed journal metadata, task filters/pagination/index use, history retention,
  stale sessions and non-main-window/remote-origin denial.
- 38 Node tests passed, including debounce cancellation, task stale-response and
  failed-pagination handling, civil-date boundaries, and preview departure versus
  save failure/composition. The existing Milestone 3 reliability regressions remain.
- 17 actual SQLite schema fixtures passed. No migration or dependency was added.
- Svelte/TypeScript checks: zero errors/warnings. Production frontend and unbundled
  Tauri release builds passed with lockfiles and toolchain pins unchanged.

Both refreshed production WebView suites passed against the built executable:

```sh
python3 tests/webview/smoke.py --daily --artifacts test-artifacts/webview-m4-daily-final
python3 tests/webview/smoke.py --reliability --artifacts test-artifacts/webview-m4-recovery-final
```

The daily fixture covers journal-first opening, focused Unicode capture, date
preview without writes, first-note form close/cancel guards and creation only on
submission, status/page task filters, source focus, TODO/DOING/DONE and undo,
keyboard search/result selection, acknowledged-state refresh, a real writer-lock
error with retained drafts and blocked task navigation/normal close, explicit retry,
immediate close flushing, process restart, confirmed three-level subtree deletion,
cancel/undo/redo and exact restoration, empty-leaf deletion, explicit link creation,
rename-stable references/backlink navigation, tasks across journals/ordinary pages,
680-pixel-window source editing and independent graph switching. Integrity and
foreign-key checks pass; the second graph remains independent.

The recovery fixture again captures independently under a graph writer lock, kills
only the disposable app, restarts, compares an independently changed persisted
version, cancels confirmed discard, explicitly recovers, verifies exact cleanup and
stable identity, then reopens and checks both databases' integrity. SIGKILL remains
process-crash evidence, not power-loss evidence. Reviewed screenshots include the
first-note form, active tasks, renamed backlinks, narrow source editor, graph switch,
recovery comparison/confirmation and recovered state. Artifacts are ignored local
files, not committed user data.

Early fixture runs required updated click coordinates, dismissal of native select
popups and waiting for acknowledged structure before issuing another shortcut.
A Persian-search fixture also incorrectly expected a token match after joining
Latin/Persian text without a separator; it now respects unchanged FTS5 behavior.
These failures were not hidden by weakening application save/composition guards.

AT-SPI introspection libraries exist, but the private session lacks the accessibility
bus service; an attempted accessibility-driven fixture failed before interacting
with the app. Final suites use native keyboard/clicks instead. No service/system
installation, permission bypass or sandbox change was made. Real IME candidates,
screen readers, zoom/scaling, hardware/Wayland, Windows/macOS and power-loss behavior
remain unvalidated. Jalali display/picking remains deferred and required before
claiming readiness for regular Persian-language use. The pre-submit first-note form
is explicitly not autosaved/recovery-captured; this limitation is documented in the UI
and workflows, not covered by the editor's private-snapshot guarantee.

Milestone 4 is ready to close for the approved trusted local single-user Ubuntu
scope, not as a cross-platform release or a Persian-language readiness claim.

### Milestone 3 reliability validation — 2026-10-24

On the existing Ubuntu VM/toolchains: 48 Rust core/recovery tests and 4 IPC/ACL
tests passed in both default and production-protocol configurations; 32 Node
controller/keyboard tests and 17 real SQLite schema tests passed. Svelte/TypeScript
checks reported zero errors/warnings. Production frontend and unbundled Tauri
release builds passed. Historical migrations were not edited; migration 4 adds
stable graph identity and monotonic text revisions.

New coverage includes composition-finalization and navigation event ordering,
composition during recovery/page-read IO, no persisted preedit, delayed/lost/never-
arriving save acknowledgements, newer drafts/ABA conflicts, explicit replacement,
capture timing/failure, private store reopen, exact conditional cleanup/stale discard,
14-day retention boundaries, rollback, busy/read-only/missing-parent errors, Unix
file/sidecar permissions, symlink/unknown-schema/corruption rejection and bounded
`SQLITE_FULL` injection. The full condition uses a disposable database-local page
cap with a 128-KiB payload, not VM disk exhaustion. Query-only/permissions/injected
errors are not hardware I/O or power-loss tests.

The executable production fixture has a dedicated recovery mode:

```sh
python3 tests/webview/smoke.py --reliability --artifacts test-artifacts/webview-recovery
```

It holds a real graph writer lock, checks the independent private snapshot, kills
only the disposable app with SIGKILL, restarts, advances persisted content separately,
and exercises startup discovery, side-by-side comparison, confirmed discard/cancel,
explicit recover, exact cleanup, stable UUIDs, restart and both databases' integrity.
SIGKILL is process-crash evidence, not power-loss coverage. Native IME candidate
services and assistive technology are not validated by clipboard Persian input,
synthetic controller composition tests or the nonfatal AT-SPI warning.

Both final production runs passed: `test-artifacts/webview-m3-recovery-final/`
and `test-artifacts/webview-m3-regression-final/` (ignored local artifacts).
The recovery run observed a committed snapshot 0.36 seconds after its paste while
the graph writer remained locked; this is a single smoke observation, not a latency
benchmark or durability deadline. Startup discovery, discard confirmation, comparison,
retained-error state and recovery focus screenshots were inspected. The regression
run also passed links/search/tasks/journals, error-retained drafts, blocked close,
explicit retry, navigation/close flushing, subtree delete/undo/redo and restart.
An earlier run's fixed Retry coordinate missed after a long status wrapped the
toolbar; compact recovery status now avoids that layout jump and the full run passed.
Read-only-file rejection and expiration-fixture expectations were corrected during
development before the final passing Rust checks.

Milestone 3 is ready to close for the tested local single-user Ubuntu scope.
Real IME candidate services, assistive technology, zoom/reflow, physical GPU/Wayland,
Windows/macOS and power-loss/storage-hardware failures remain unvalidated. The
composition/lost-acknowledgement reproductions use deterministic controller transports;
they are not a claim of native IME or an actual dropped WebView response test.

### Milestone 2 deletion acceptance — 2026-10-23

On the same Ubuntu toolchains, the approved native-textarea architecture was retained.
Current automated results: 36 Rust core + 3 IPC/ACL tests passed in default and
production-protocol modes, 22 Node controller/keyboard tests passed, 16 SQLite schema
tests passed, and Svelte/TypeScript checks reported zero errors/warnings. The unbundled
release executable and production frontend assets built successfully.

New fixtures cover subtree preview counts, stale tokens/content/topology/metadata,
autosave flush and confirmation locking/cancel, empty last/nested leaf removal,
exact content/UUID/hierarchy/position/timestamp/task/property/reference restoration,
undo/redo failure rollback, unexpected redo descendants, reopen integrity, and
oversized deletion rejection. A 1,101-level Rust subtree passed delete/undo/redo;
an independent 1,051-level SQL fixture passed leaf-first rollback/cleanup. These are
correctness fixtures, not performance or unlimited-depth claims. Migration files
were not changed. The WebView fixture now also exercises confirmation/cancel,
subtree undo/redo, empty-leaf deletion and restart after deletion.

The final production WebView run passed under authenticated, TCP-disabled Xvfb and
private D-Bus with sandbox settings unchanged. Existing links/search/tasks/journal,
retained-draft/error/close/navigation checks passed alongside three-level subtree
confirmation/cancel, exact SQL row and inline-binding restoration on undo, redo,
last-empty-leaf deletion without a dialog, and restart/integrity/foreign-key checks.
Confirmation, restored-subtree and reopened-app screenshots were inspected. Local
artifacts are in ignored `test-artifacts/webview-m2-acceptance/`.

Earlier runs exposed lost native focus after cancellation and history redo removing
the last block. Cancellation now explicitly restores selection/focus, and removal of
the active block without a replacement focuses the toolbar; the final keyboard-driven
run passed both paths. A fixture Tab count was also corrected for exhausted redo.
A nonfatal accessibility-bus warning remains; this is not real screen-reader, IME,
Wayland/hardware-GPU or native Windows/macOS validation.

Historical milestone validation on 2026-10-22 recorded Ubuntu Linux builds and
runtime checks: 30 core + 3 IPC tests in default/production-protocol modes, 20 Node
tests, 15 schema tests, frontend checks/build and unbundled Tauri release build.
These are historical results, not proof for newer changes.

The release WebView ran under authenticated, TCP-disabled Xvfb with private D-Bus.
Checks covered graph/page creation, text/structural edits, undo/redo, Persian/emoji,
links/backlinks/rename, tasks, journals, search, error-retained drafts, blocked close,
retry, navigation/close flush and restart with UUID/content/link preservation.
Integrity/foreign-key checks passed and screenshots were inspected. A 1,000-block
edit/split/undo smoke passed, not a CPU/memory/latency benchmark. Linux WebKit's
unidentified Shift+Tab event has a focused regression. Nonfatal graphics and
accessibility-bus warnings did not require security bypasses.

Native Windows/macOS build/runtime evidence does not exist. Other Linux distributions,
Wayland, hardware GPU, real IME services, assistive technology and installer formats
remain unverified. Intended portability is not official support.

## Linux WebView smoke

Requires Tauri native prerequisites, Xvfb, xauth, xdotool, D-Bus and Python with
PyGObject/GTK 3. Use the interpreter with those bindings; the child process reuses it.

```sh
npm run tauri -- build --no-bundle -- --locked
python3 tests/webview/smoke.py --artifacts test-artifacts/webview
```

Disposable OS-temp graph/app/auth directories and child processes are cleaned up.
Screenshots/logs remain in the selected artifact directory; `test-artifacts/` is
ignored by Git. Review artifacts before sharing. Fixed 1300×1000 geometry and
English/US date-picker layout make this Linux-only, not cross-platform automation
or an accessibility suite. Do not disable sandboxing.

## Native platform checklist

See [the reliability record](reliability.md) for implemented guarantees and the
historical proposal. Unavailable native-platform checks remain separate validation.

Record pass/fail/not tested, commit, OS/architecture and toolchain/WebView versions.
Use disposable graphs for failure injection.

- Build and launch without a dev server; create/reopen after normal exit/restart.
- Test Unicode/spaced paths; duplicate creation must never overwrite data.
- Exercise split, nesting, reorder, selection, paste, undo/redo and toolbar alternatives.
- Escape exits editing, Tab navigates controls, and focus remains visible.
- Check Persian/bidi, mixed scripts, emoji, multiline caret/selection and persistence.
- Use real IME preedit/candidates/commit/cancel, shortcuts and close while composing.
- Immediate switch/close must flush. A controlled SQLite writer lock must retain
  drafts and block close; retry must save after unlock. Forced quit can lose text
  not yet captured; explicitly compare any acknowledged private recovery snapshots.
- Check scaling, small windows, large fonts, monitors, suspend/resume, graphics,
  keyboard-only use, screen readers and contrast. The palette is fixed light,
  not native dark mode; no accessibility conformance is claimed.
- Confirm offline launch/edit/reopen, separate-copy backup restore, and (when
  packaging exists) upgrade/uninstall preserving notes.
- Measure startup, idle CPU/RSS and representative edit/search latency before
  claiming performance targets or adding optimization infrastructure.

## Daily Template lifecycle pilot

2026-12-29, local-only Runflare worktree based on `caf52af`. The proposed
behavior-preserving extraction shares absent journal insertion; no migration,
public API, seed blocks, or UI change. New regression
`journal_creation_paths_share_identity_without_seed_blocks` exercises explicit
creation then note, note then explicit creation, and retry identity. Existing
atomic note submission, rollback, read-only lookup and tombstone regressions
remain relevant. Rust compiler/Cargo unavailable on the pilot; none ran. This is
not a validated implementation, native acceptance, or a release. No CI triggered.

2026-12-29 update: the isolated lifecycle-only candidate a695f8e passed hosted
Core CI (183 passed, 1 intentionally ignored; run 52584336357). This verifies
that earlier revision only. New Schema 13 local-only candidate extends the
suite with first-write, date-reference, migration 11/12, rollback/retry,
invalid FK and bypass, undo/delete/recreate, and two-connection tests in
journal_template_tests.rs. Rust execution subsequently completed locally on Runflare (Rust 1.99.1,
offline locked dependencies, one job, disposable checkout). Initial focused
Core tests: 7 passed; initial full run: 189 passed, 1 failed, 1 ignored.
The sole failure was a synthetic schema-9 fixture that retained the new
schema-13 table and two triggers; corrected only fixture teardown and
asserted version 9 and absence of those objects. Production migration 013
was unchanged. Retest: exact regression passed (1/1); full Core passed
190 tests, 0 failures, 1 intentionally ignored; doc-tests: 0. Completed
2026-12-29 20:39:42 UTC. Regression/full elapsed 25.8/90.5 s, average CPU
89.4/97.8% of the 0.34-core quota; peak working RAM 856.3 MiB, scratch
950.4 MiB, zero OOM/kill delta. No real-graph upgrade or native acceptance;
CORE-12 manual gate remains open. This is local candidate evidence, not
new hosted CI, release, or activation of Daily Template.

Direct SQLite smoke (Runflare, disposable DB): 8/8 passed with original
001 schema, actual 013 SQL and the exact marker statement extracted from Rust.
Legacy empty/populated, pending bypass, FK rollback, disabled first write,
clear/delete/recreate, pending deletion, two writers, integrity/FK checks.
This did not run migrations 2–12, Rust wrappers, FTS, or native clients.


## Daily Template Core MVP (Schema 14)

2026-12-29 Runflare local disposable candidate, based on c7f9059: four
new targeted tests passed, zero failures, 191 filtered. Covers config validation,
revision conflicts, persistence and activation/disable/re-enable, graph isolation,
three deliberate writer paths, visible Append and undo baseline, capture retry,
reference reservation, atomic rollback after seed inserts, stale skip guard,
and concurrent enabled first writers. Rust 1.99.1, offline locked one job,
27.3 s including compilation (test 0.50 s), peak working RAM 929.3 MiB,
957.8 MiB scratch, 89.5% CPU quota, no OOM or kill. This is not a full Core
rerun, native build or acceptance. Full Core CI once at final integration;
CORE-12-M01/M02 remain open and no existing Graph was migrated.


### Daily Template v2 — dedicated settings candidate

2026-12-30, isolated checkout of `9d98220`: menu route, full-page outline editor,
read-only preview, explicit save/discard and session-owned/restorable draft with
revision check. Added/extended focused Compose cases in WorkspacePresentationTest
for RTL menu routing and preview followed by explicit save. `git diff --check`
and resource/reference audit passed; Android SDK/toolchain unavailable in this
checkout, so no compilation, instrumentation, signed APK or native acceptance
claimed for the UI-only draft. The later isolated Schema 15 candidate adds
presentation metadata and old-writer guards. Focused Core cases now include the
exact Schema 14 prefix upgrade, unchanged prior content/configuration, stale SQL
writer refusal, styled first write, edit/undo/reopen and template-disable
preservation. FFI covers style round trip and invalid icon rejection. Static
resource/link and icon allowlist parity checks passed; the new focused Core/FFI
run and signed Android Profile build remain pending. A real old binary has not
been tested; do not infer byte-identical database or WAL files from refusal.
