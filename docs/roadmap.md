# GraphDesk development roadmap

This is the authoritative roadmap for priorities, milestone status and dependencies.
The implementation baseline is `b30950c` (Writing-first and recovery cleanup fix
committed). **Implemented** means present in the code; **automated evidence**
applies only to the recorded revision and environment; **manual acceptance**
applies only to the recorded build and scenario. The roadmap does not authorize
implementation or request any native test batch.

Use the [manual acceptance registry](manual-acceptance.md) for scenario status and
owner results, [reliability](reliability.md) for risks and issue disposition,
[testing](testing.md) for automated strategy and evidence, and
[architecture](architecture.md) and linked design records for technical decisions.
Older handoffs are historical, not competing plans. Fedora/Wayland manual work
remains deferred until the owner explicitly requests it; existing results and
requests are unchanged.

## Implemented milestones

Automated and native evidence below is scoped, not a claim that the entire current
build has been retested. SQLite and synthetic WebView fixtures are not substitutes
for native end-to-end evidence.

| Milestone | Implementation | Automated evidence | Native/manual acceptance | Remaining work, dependencies and limits |
| --- | --- | --- | --- | --- |
| M1 — Local graph foundation | Implemented: SQLite graphs, migrations and typed desktop IPC. | Historical Core/IPC/build and smoke checks. | Scoped historical Linux validation; no current cross-platform acceptance. | Trusted local single-user graphs; offline backup discipline and current package/restore gate. See [storage limits](architecture.md#milestone-1-storage-limitation-disposition). |
| M2 — Outliner and undoable deletion | Implemented: native textareas, nested editing, bounded undo and confirmed subtree deletion. | Historical Core/editor and WebView deletion regressions. | Historical Ubuntu/Xvfb runs do not accept current Fedora input. | Builds on M1; undo is session-local and bounded. Current caret, structural commands and selection retest under REL-03. |
| M3 — Reliability hardening | Implemented: app-private snapshots, explicit recovery, revision guards and uncertain-save reconciliation. | Historical Core/IPC/controller and disposable restart fixtures; cleanup follow-up below. | Current Fedora safety and restart checks outstanding. | Builds on M1–M2. No structural crash recovery or zero-loss guarantee before acknowledged capture; REL-01/02. |
| M4 — Daily workspace | Implemented: journal-first workflows, date preview, tasks, source navigation and search. | Historical Core/IPC and production Xvfb daily workflows. | Current native daily-workflow regression outstanding. | Depends on editor/flush guarantees; absent-day browsing stays read-only. Current navigation and save behavior under REL-01/03. |
| M5 — Bilingual workspace | Implemented: independent English/Persian and Gregorian/Jalali, Persian-friendly search, private first-note capture. | Historical Core, search/calendar and Unicode WebView checks. | Real Persian candidate/preedit and assistive technology unaccepted. | Builds on M3–M4; Gregorian civil-day identity stays canonical. XKB/clipboard coverage is not IME acceptance. |
| M6 — Graph management and navigation | Implemented: native dialogs, staged graph activation, recents, Back/Forward and quick pages. | Historical Core/IPC and disposable navigation fixtures. | Earlier scoped switching/dialog results predate current startup UX; Habits isolation is narrower. | Preserve session isolation and flush guards; current startup, no-overwrite, and normal-session activation checks remain. |
| M7 — UI Foundation | Implemented: workspace shell, presentation, and focused recovery review. | Historical Ubuntu/Xvfb production regression evidence. | Scoped Fedora visual and 5,000-block behavior accepted historically (E4), not a measured current baseline. | M2–M6 workflows remain authoritative; current input, paint and performance under REL-03/05. |
| M8 — Fedora alpha groundwork | Implemented: opt-in Linux package tooling, offline copy/restore checks and startup/editor refinements. | Historical bundle, backup and targeted UI checks. | Earlier Fedora RPM/install/restore evidence (E5) predates final UX; current package lifecycle is not accepted. | Depends on M1–M7 data boundaries; [locked package and restore validation](distribution.md#linux-alpha-build-and-validation) remains a release gate. No public release. |
| M9 — Bundled extensions | Implemented: graph-scoped trusted registry, capability leases and bounded API/storage. | Historical lifecycle/ACL/schema evidence; see [extensions](extensions.md#verification-and-fedora-acceptance) and later Habits workspace runs. | Scoped earlier Tally/Habits workflow evidence, not blanket native integration acceptance. | M10 depends on enablement and token revocation; no third-party runtime or public SDK. |
| M10.1 — Habits core | Implemented: definitions, Fixed/After Completion schedules, zoned recurrence and immutable events with corrections. | Recorded Rust, SQLite, IPC and disposable fixture evidence. | Scoped earlier core/basic workflow evidence; current event and calendar/zone behavior still requires native evidence. | Depends on M9 and IANA timezone data. Negative habits use explicit lapse/confirmation; unreported is unknown. See [Habits core](habits-core.md). |
| M10.2 — Minimal Habits UI | Implemented: forms, history/corrections, archive and bounded graph-wide Due/All/Archived scans. | Recorded locked workspace, controller and synthetic-UI checks at their respective revisions. | HAB-001–005 passed on `ab95fdf`; R1 event scenarios await feedback; current scan and schedule entry scopes remain outstanding. | Depends on M10.1 acknowledgements and graph-scoped queries. Form drafts and retry IDs are not crash-recovered. See [Habits UI](habits-ui.md) and [fixture evidence](habits-acceptance.md). |
| Writing-first — WRITE-P1/P2/P3 and cleanup follow-up | Implementation complete: writing geometry and bidi corrections (`6569fe4`, `c59dd33`), block actions (`fe81ed3`), compact headers/date sheet and save/recovery UX (`419028f`), acknowledged cleanup warning lifecycle (`b30950c`). | Targeted Node and compiled UI regressions recorded in [P1](writing-p1.md), [P2](writing-p2.md) and [P3](writing-p3.md). | WP1 correction requires retest; WP2/P3 native scenarios remain **PENDING**. Design approval is not native acceptance. | Depends on M2–M7 workflows; revoked-session cleanup and restart recurrence are distinct issues under REL-01/02. |

## Two independent tracks

### Reliability track

Preserve acknowledged data, finalized drafts and graph isolation first. Treat
unresolved data-safety issues as release gates, including the open Fedora snapshot
recurrence and the revoked-session cleanup limitation. The former is unreproduced
with no established loss of saved text; the latter fails safely and never
retargets a different graph. Neither is closed by the empty-capture fix. Also
gate release on evidence for the shipped editor and Habits write paths, and gate
a packaged release on safe upgrade and independent restore. Stop and escalate
on loss of acknowledged text, incorrect replacement, or failed restore. See
[reliability](reliability.md) and the backlog for exit criteria.

Native input, IME, accessibility and performance evidence affect acceptance for
the relevant workflows. Missing facilities are gaps, not passes. This track can
prepare deterministic tests and diagnostics without requesting manual Fedora work.
Its open gates do not by themselves stop unrelated feature development; each
feature still has to satisfy its own data-safety prerequisites.

### Feature development track

| Milestone | Development status | Planned scope and verification | Dependencies and boundaries |
| --- | --- | --- | --- |
| **M10.3 — Habits Reminders** | In-app reminders, persistent Snooze, and opt-in native delivery (M10.3.4) implemented; Fedora/Wayland acceptance pending. | [In-app behavior](habits-ui.md#in-app-due-reminders--m103), [optional desktop notifications](habits-ui.md#optional-desktop-notifications), [Snooze evidence](testing.md#m1033--persistent-habit-snooze). | One scheduler, active graph only, positive habits only, no daemon or delayed OS scheduling. |
| **M10.4 — Habits Analytics** | M10.4.1 core and M10.4.2 Habits Insights implemented; M10.4.3 individual views and native acceptance pending. | [Graph-local analytics](habits-analytics.md) and [Insights overview](habits-ui.md#insights--m1042): Fixed consistency, After Completion cycles and explicit timeliness, elapsed time since a recorded lapse. | Authoritative definition revisions and event history, never notification history. No separate dashboard; individual views and visible timeliness controls are deferred. |
| **M11 — Native Android client** | In progress. v19 signed debug/profile APKs passed CI build/tests/signing; v19 owner feedback passed direct block-to-block switching but failed empty-block Backspace keyboard continuity, reopening AND-EDIT-02. Geometry/data-safety and remaining keyboard checks await feedback; post-v19 Journal header/filter/settings/history/selection/placeholder/alignment/artwork requirements are planned in the [Android roadmap](android/roadmap.md). | [v19 CI evidence](testing.md#android-v19); [v19 owner feedback](manual-acceptance.md#android-v19); [matched performance traces](android/performance.md) pending. | Desktop stays Tauri; the Tauri Mobile experiment is paused and left intact. Android scope, IDs, dependencies and TODO statuses are authoritative in the [Android roadmap](android/roadmap.md). |

Native Android is intended to grow into a full client, not a companion-only app.
Keep platform builds and releases independent in this monorepo. The Swift-compatible
boundary leaves room for future SwiftUI; neither iOS nor a subsequent Android
milestone is authorized by this roadmap entry.

**Owner priority update (2027-01-01):** SYNC-01 is the primary product
development priority: an offline-capable multi-device experience, with a
private always-on cloud relay from the start. Begin
with the [shared Sync design and acceptance sequence](sync-design.md), not a
production migration or direct database-file synchronization. The existing
[SYNC-01](android/roadmap.md#sync-01--local-first-multi-device-sync-p0-design-in-progress)
is authoritative for task status. A [test-only shared Core transaction probe](sync-core-probe.md) passed its first 4 Rust/9 contract checks; the follow-up explicit Core hook passed 233 Core/66 FFI/9 contract checks. The standalone [authenticated envelope candidate](sync-crypto-candidate.md) passed its 7 initial checks; committed-lock retest and RustSec scan passed. A [local opaque Relay candidate](sync-relay-candidate.md) passed five initial checks; pinned-lock retest passed, [bundled SQLite security gate](sync-sqlite-security.md) patched Core/FFI candidate passed 299 tests; patched Relay tests and RustSec scan passed, both locks pinned, commit retests passed, native acceptance remains. The [integrated synthetic end-to-end probe](sync-e2e-probe.md) passed both E2E cases and seven suite tests plus advisory scan; exact standalone lock retest and advisory scan passed; [Typed mutation and enrolled writer candidate](sync-typed-mutation.md) connects a versioned payload and fail-closed lab fence; 236 Core/66 FFI/9 contracts, 3 additional fence and 7 Relay/E2E checks passed; advisory scan passed with one existing unmaintained chrono warning. No production Sync feature is implemented. Current Fedora safety acceptance remains an
independent prerequisite for real use. Agent1 retains Desktop ownership.
Presentation refinements are queued while Sync and reliability take priority.
The [ordinary-page proof](sync-e2e-probe.md#ordinary-page-probe) extends
SYNC-01B on disposable graphs. [Snapshot read-cut tests](sync-snapshot-cut-plan.md)
are planned. All native and real-data gates remain open.

Deferred without a date: import/export and automatic backups
(distinct from validating the existing manual backup procedure); Routines;
third-party plugin execution and distribution; true Jalali recurrence.

## Android journal UX priorities

**M11 after v17 — in progress.** Prioritize smooth Journal rendering, stable
block geometry and continuous editing, then focus/keyboard continuity (P0).
Follow with progressive disclosure and optional per-graph Daily Templates
(P1), then improvements justified by use. Preserve existing destinations,
recovery and graph isolation. Templates are approved scope, not shipped or
approval for storage changes. No change to Desktop or Web milestones.

M11 v19: [signed Debug and Profile builds passed CI](testing.md#android-v19);
the owner's [v19 qualitative feedback](manual-acceptance.md#android-v19)
reported direct block-to-block switching passed and empty-block Backspace
keyboard continuity failed (keyboard dismissed/reopened). `AND-023`–`AND-025`
remain open/unreported as recorded in the registry, with `AND-EDIT-02` open for
the source-field removal path correction. The new post-v19 Journal requirements
— continuous Backspace keyboard continuity, Calendar/Filter/Journal Settings
header and filter/settings menus, graph-scoped scroll modes and section
visibility, shared alignment, selection-only highlighting, placeholder cleanup,
and natural history without Previous Days — have local source changes awaiting
physical Android verification. Scheduled habits and seasonal artwork are also
integrated in the [signed v20 candidate](testing.md#android-v20). See the
[Android roadmap](android/roadmap.md) for remaining gates. Post-v20
uncommitted local source (no APK) fixes the signed-v20 one-way Continuous
scroll toggle (both modes share the viewport-height day layout; Continuous only
removes the day-boundary history restriction) and reworks **Today+** (tap
returns to today without creating a page; long press opens a Todo Quick Capture
for today without moving the reading position). Todo draft intent is persisted
in recovery schema v3 (older drafts migrate as notes) and append+Todo is atomic
and retry-safe, including partial-block resume and later-task-state conflicts.
Host Rust tests passed (145 Core, 45 FFI); Android Kotlin tests were not
compiled or run here. A new verified build and device checks are pending;
`AND-JOURNAL-05` and `AND-CAPTURE-01` remain open, as do `AND-TEMPLATE-01`,
`AND-EDIT-02`, `AND-EDIT-01` and `AND-PERF-02` in the Android TODO.

M11 Milestone 1: [native history comparison](android/performance.md#milestone-1-host-control)
run; phone baseline and cause attribution pending. v18 editor geometry/focus
updates and the profileable measurement harness were built and signed by
internal CI ([run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155)
at `f636c0e`; [v18 evidence](testing.md#android-v18)); both v19 signed variants
also passed CI ([v19 evidence](testing.md#android-v19)). v19 owner feedback
recorded direct block switching passed but empty-block Backspace keyboard
continuity failed; other checks are unreported or awaiting feedback. No
cold-start optimization was made in the follow-up. Daily Templates and the
post-v19/post-v20 Journal refinements are in the local working tree; see the
authoritative [Android roadmap](android/roadmap.md).

**Authoritative Android roadmap:** see the consolidated
[Android roadmap](android/roadmap.md) for item-level IDs, priorities,
dependencies, implementation status, acceptance criteria and required
validation. It supersedes the historical Android slice descriptions and the
previous Android UX milestone list while preserving their scope and evidence
references. Keep manual outcomes only in the
[acceptance registry](manual-acceptance.md#android-v17).

The approved visual direction remains the [Journal prototype](../design/journal-prototype/DESIGN_SPEC.md)
and [Compose implementation reference](android/journal-ux-reference.md), not
native sign-off. Android remains a full first-party client sharing Rust/SQLite
through UniFFI; desktop stays Tauri.

## Prioritized backlog

IDs are development work items, not new manual test IDs. P1 covers safety and
release gates; P2 is next feature work or workflow acceptance; P3 is measurement
and follow-up. Order within each priority favors foundational dependencies.

| ID / Priority | Scope and dependencies | Current status | Acceptance requirement | Blocks |
| --- | --- | --- | --- | --- |
| REL-01 / P1 | Editor write/recovery integrity and Fedora restart recurrence; use M3 recovery and committed WRITE cleanup behavior. | Recurrence open, unreproduced; native work deferred. | On disposable data, verify exact committed text, safe departure and acknowledged cleanup; compare snapshot identities before resolution, after exit and restart. Resolve any returning IDs or establish an evidenced safe disposition. See SAFE-001/002 and [recovery issue](reliability.md#known-issue-fedora-recovery-drafts-after-restart-p3--deferred). | Release and editor safety acceptance. |
| REL-02 / P1 | Revoked-session cleanup retry; depends on graph identity, session authority and conditional snapshot guards. | Known safe failure; no cross-session reconciliation. | Demonstrate a safe, acknowledged path to resolution or an owner-approved, verified safe disposition; never reuse a revoked token as authority, touch another graph or hide an unresolved warning. | Release; not independent feature development. |
| REL-04 / P1 | Habits event durability, corrections, uncertain-write reconciliation and isolation; M10.1/2 and acknowledged reads. | R1 awaits feedback; wider native scenarios deferred. | Establish exact history/membership after restart, no duplicate/replayed writes, no stale-graph result; see HAB-007–011. Add reminder-specific automated invariants before FEAT-103A. | Habits release; reminder development only where these invariants are needed. |
| REL-06 / P1 | Locked current package, startup targeting, upgrade and closed backup/restore; depends on M8 tooling and disposable fixtures. | Historic scoped evidence; current lifecycle unverified. | Verify offline launch, no-overwrite, real-version upgrade and uninstall/reinstall preserve data, and separate restore matches exact text/identity plus integrity/FKs. See START and HOST in the registry. | Packaged release. |
| FEAT-103A / P2 | Default in-app due reminder slice for the active enabled graph only, including Sidebar count outside Habits. | Implemented with focused automated checks; Fedora/Wayland manual verification pending. | Verify restart reconstruction, deadlines, graph lifecycle, count accuracy and acknowledged mutation behavior; see the [registry](manual-acceptance.md#m103--in-app-habit-reminders). | Native notification follow-up uses this foundation; requires separate approval. |
| REL-03 / P2 | Current editor, real Persian IME, native focus and accessibility; use retained Writing and startup scenarios on an identified build. | WP1 retest outstanding; WP2/P3 deferred; recorded screen-reader setup blocked. | Confirm native selection, composition commit/cancel, exact text and reachable controls in affected workflows; record actual backend and limits. | Native acceptance for affected workflows. |
| REL-07 / P2 | Habits current scan and zoned-time entry; depends on correct fixture memberships and timezone data. | Older scoped evidence; current native checks deferred. | Verify sparse/dense traversal, Stop/Continue and fold/gap entry without omissions, duplicates or silent time changes; see SCAN-001–003, HAB-006/012. | Native acceptance for scan/time workflows. |
| FEAT-103B / P2 | M10.3.4: active-graph, opt-in native notifications while running. | Implemented; native Fedora/Wayland verification pending. | Verify privacy, desktop focus policy and lifecycle, native display, and no floods across resume/reopen. | Native notification acceptance. |
| FEAT-104 / P3 | Habits analytics using M10 event and correction history. | Core and Insights implemented; individual-habit presentation deferred. | Verify Insights against authoritative periods and results (ANL-002/003); combined individual/timeliness workflow (ANL-001) remains deferred. | Analytics acceptance only. |
| REL-05 / P3 | Current large-outline latency and resource baseline using [existing workloads](large-graph-benchmark.md). | Historical subjective pass; no comparable current measurements. | Record build, backend, workloads and observed typing/scroll latency plus idle resource use; investigate severe stalls before claiming readiness. | Large-outline performance acceptance, not general development. |

## Original M10.3 planning proposal — FEAT-103A

Historical planning context. The implementation above supersedes the view-only
proposal: the owner authorized reminders while Journal is open and the Sidebar
indicator. Native delivery and analytics decisions remain separate.

After owner approval, deliver a **read-only in-app due reminder** in the active,
enabled graph's existing Habits surface. Start with due positive habits from
acknowledged definitions and events, at most one visible reminder per currently due
habit. Reconstruct it on reopen from persisted state, rather than introduce a
delivery log or missed-task records in this slice. This is a proposed meaning of
in-app persistence; durable dismissal or separate notification delivery is not
part of the slice. Do not add OS notifications, graph writes, or a background
service. A partial cursor scan must stay visibly incomplete and never mean
“nothing due.”

- **Reuse:** Rust due-state computation (including time zones and original
  recurrence semantics), bounded graph query, explicit evaluation instant,
  acknowledged event refresh, graph-scoped `habits.core` lease, and existing
  Habits UI/localization. The current query stops at a result batch or budget;
  it is not a global reminder feed. Do not infer complete coverage from one page
  or add an unbounded polling loop.
- **Prerequisites:** Prove that refresh uses acknowledged state, uncertain or
  failed writes cannot falsely dismiss reminders, old responses cannot leak
  across graph switch/disable, and read errors are not empty results. Cover exact
  due boundaries, Fixed vs After Completion, repeated refresh/restart, and a
  fresh evaluation after resume or clock change. Keep work bounded. If the
  existing read contract cannot support the agreed UX, review the smallest
  change to the graph-scoped API before implementing it.
- **Owner decisions:** Confirm placement and whether reminders should update
  while the view is closed, refresh/wake expectations, and whether persistence
  means re-derivation or durable dismiss/snooze state. Before native delivery,
  approve scope across graphs, repeat/catch-up policy, lock-screen content,
  platform/permission behavior, and any new dependency, capability or schema.
  For analytics, approve metric/window definitions and presentation separately.

## Development principles

Keep data local and private; prefer a lightweight, measured implementation and
a modern, minimal, writing-first UI. Keep English/Persian and calendar choices
independent. Reuse reliable libraries and existing components before building
infrastructure; keep components modular. Data integrity takes precedence over
convenience. Major product and architectural decisions need owner approval.
