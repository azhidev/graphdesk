# Manual acceptance registry

This is the canonical **status** registry for human/native acceptance. Procedures
and historical execution records stay in their linked documents; their older
“pending” statements describe those revisions, not a second current queue.
Seeded on 2026-11-13 from repository evidence and explicit owner feedback. No
tests were executed during this documentation migration. The native event batch
HAB-007/HAB-008/HAB-010 (R1) and standalone writing-prototype design review (R2)
are awaiting owner feedback. R2 does not accept any production implementation.

## Recording and selecting checks

- IDs are stable; add IDs for independently reportable scenarios, never recycle
  them. Modes: **Human** = genuinely interactive/native observation; **Host** =
  target-host execution required but scriptable; **Auto** = existing automation.
  A browser or integration check is not automatically manual.
- Priorities: **P1** data safety or blocking regressions; **P2** affected core
  workflows/input/accessibility; **P3** presentation/performance refinements.
  Accessibility/input failures become blocking for users who rely on them.
  Select by current impact and prerequisites, not just table order.
- Status vocabulary: **Not run**, **Awaiting feedback**, **Passed**, **Failed**,
  **Blocked**, **Retest required**. Passed applies only to the recorded scope,
  source/build and environment, not all later versions or all native integration.
- Before a request identify revision/build, environment and procedure subset;
  provide setup/actions/expected results and safety constraints in 1–3 numbered
  IDs. Record the actual request, not a proposed batch. On explicit feedback,
  append a dated result entry and update the row. Partial/ambiguous feedback
  needs clarification. Preserve earlier results even after failure or retest.
- For each new result record ID, status, full source SHA (and dirty-source scope),
  binary hash/build, OS/WebView/compositor/backend and relevant input/session
  setup, result date, evidence source, observations and failure/blocker details.
  Unknown fields must remain unknown. Retest entries must name the impacted
  change and reason. Do not invalidate unrelated passes.
- Use disposable graphs and isolated profiles, closed baselines and backups.
  Stop on lost acknowledged data. No personal graphs, unsafe fault injection,
  security changes or host access from the VM. Missing facilities mean Blocked,
  not Passed. Normal-session integration needs its own evidence.

## Evidence keys and retained history

### E1 — owner native Fedora report, 2026-11-13

Source: `ab95fdf03080917cf51401e91420f18dd4e0e8b7`.
Binary SHA-256:
`e8e3ce87fb2f4742c4f7db8c97bbb624296f632beb234a7b2f48403c3d234d0d`.
Evidence source: explicit owner feedback supplied for this registry task, **not
agent execution**. Fedora native application with separate XDG directories and
a private D-Bus session. Fedora release, GTK/WebKit versions, actual display
backend and compositor were not supplied for this run.

Host evidence references only (not accessible/authorized VM paths):
- Profile: `/home/azhidev/projects/graphdesk/test-artifacts/habits-native-profile-QbQZZ5SO`
- Binary: `/home/azhidev/projects/graphdesk/test-artifacts/habits-fedora-ab95fdf-QVuIKMAy/graphdesk-desktop`

Owner reported: normal Journal → Habits initialization without Refresh; separate
A/B graphs retain only their own NATIVE-A/NATIVE-B habits through switching;
disable/re-enable initializes correctly; dirty new-habit departure protects input;
normal close/relaunch retains both habits and extension enablement and does not
save UNSAVED-TEST. These five results are mapped individually below.

The supplied session log showed accessibility-bus **Permission denied** and portal
warnings. Cause is unknown; no workaround or security change is authorized.
This is **not** screen-reader acceptance or complete normal-session integration.

### Historical evidence (not current-version acceptance)

These entries preserve previous passes; dates/revisions not recorded by the
original source remain unknown, not inferred from the migration date.

| Evidence | Original result/date/source/build/environment | Scope and limitation |
| --- | --- | --- |
| E2 | Owner-reported Passed, before automatic-scanning change of 2026-11-11; exact result date/source/build unknown; native Fedora. [Record](habits-acceptance.md#automatic-continuation-revision-2026-11-11) | Dense All/Due pagination passed. Sparse Due **manual** continuation passed separately. Neither establishes current automatic scanning or Stop/Continue. |
| E3 | Owner-reported Passed, M10.1; exact date/source/build unknown; Fedora. [Record](habits-ui.md#evidence-and-disposable-fedora-acceptance) | 21 core/four desktop tests and existing graphdesk test checks (scriptable); basic two-graph/Tally/restart trial (human). Does not certify the newer UI. |
| E4 | Owner-reported Passed by 2026-11-01; exact result date/source/build unknown; native Fedora. [Record](fedora-evaluation.md) | Scoped UI Foundation visual and 5,000-block responsiveness acceptable, not the full checklist or a comparable measured performance baseline. |
| E5 | Operator-reported Passed before final M8 UX changes; exact date/source/build unknown; Fedora 44. [Record](distribution.md#milestone-8-native-status-reported-fedora-44-before-final-ux-changes) | RPM build/install, Review/Shell, synthetic-recovery Reliability, closed backup/restore; GNOME launch, two-graph switching, dialog cancellation, bilingual restart persistence and subjective responsiveness. Navigation Xvfb fixture failed, unclassified (not an established product defect). Changed startup/editor UI and real-version upgrade remain unaccepted. |
| E6 | Automated Passed, 2026-11-10; source `567cf02b083e88fb261f139a21234009a5a3f224` plus then-uncommitted fixture/docs; Ubuntu 24.04 agent-lab. [Full record](habits-acceptance.md#earlier-validation-record-2026-11-10-ubuntu-only) | Workspace 99 core + 37 desktop in each configuration, three fixture tests, real-core baseline generation/verification, frontend checks/build. Ubuntu binary not launched; not native Fedora acceptance. |
| E7 | Automated Passed, 2026-11-12; initial-scan fix subsequently committed as `ab95fdf`; Ubuntu synthetic IPC/WebKitGTK-Xvfb. [Traces and scope](habits-surface-followup.md#before--after-and-focused-checks-actually-run) | 33 initial-scan assertions, 79 focused Node tests, frontend check/build and 10 full-App regression groups. Not real storage, native persistence, IME or assistive technology. |

## Confirmed current implementation checks

All rows here are **Human**, **Passed**, tested source/build/environment **E1**,
result date **2026-11-13**, evidence **owner report E1**. No failure reported in
these scoped checks. The docs-only registry change does not require rerunning them.
Reproduction: use the [isolated launch/relaunch setup](habits-acceptance.md#launch-the-real-desktop-separately-do-not-launch-automatically),
then the exact scoped actions below (do not mistake broader procedure steps for
additional passes).

| ID / area | Purpose and reproducible actions → expected result | Priority / reason |
| --- | --- | --- |
| HAB-001 / initialization | Enable Habits; Journal → Habits normally, without Refresh → initial data/state loads. | P2: core entry regression |
| HAB-002 / graph isolation | In disposable A/B create NATIVE-A/NATIVE-B respectively; A → B → A → only the current graph's habit appears. | P1: cross-graph data safety |
| HAB-003 / lifecycle | Disable then re-enable Habits → correct fresh initialization. | P2: enablement lifecycle |
| HAB-004 / dirty input | Start unsaved new habit UNSAVED-TEST; attempt departure, cancel → dirty input remains protected; explicitly discard before closing. | P1: unintended loss/save protection |
| HAB-005 / restart | Normally close/relaunch same profile/binary → both saved habits and per-graph extension enablement remain; UNSAVED-TEST absent. | P1: persistence and no accidental save |

## Outstanding acceptance queue

Each row records its own independently reportable scope. Unless explicitly
specified otherwise: tested source/build/environment = **none for this scope on
the current implementation**; result date/evidence = **none**; failure/retest
details = **no established failure; unverified**. Target environment is native
Fedora on an identified build, disposable isolated profile, with relevant
versions/backend recorded. The linked historical evidence is not a new run.
Rows remain **Not run** unless explicitly marked otherwise. Only the three R1
scenarios are **Awaiting feedback**; that status is not an execution result.

| ID / area | Purpose / reproducible steps | Mode | Priority / reason | Status | Evidence, limitation or dependency |
| --- | --- | --- | --- | --- | --- |
| SCAN-001 / sparse automatic scan | [Checklist step 2](habits-acceptance.md#numbered-native-checklist): skip two empty nonterminal batches automatically; S181–S210 then S211–S215; bounded budget/incomplete state and fresh-budget Continue on longer sparse data. | Human | P2: current core scanning changed | Not run | E2 only validates old manual continuation. Use fresh valid-window fixtures and documented default configuration. |
| SCAN-002 / Stop/Continue | [Step 2](habits-acceptance.md#numbered-native-checklist) and [focused retest step 3](habits-surface-followup.md#focused-fedora-retest-still-required): stop during scan, unrelated lock/unlock, deliberate Continue → stays stopped until requested, same checkpoint/time, no omissions/duplicates. | Human | P2: cancellation/resume correctness | Not run | Needs enough native scan latency to observe Stop; do not count an unobserved click as coverage. E7 is synthetic. |
| SCAN-003 / dense pagination | [Step 1](habits-acceptance.md#numbered-native-checklist): exact D001–D095 per filter and terminal exhaustion. | Human | P2: affected query traversal | Not run | E2 historical pass preserved; current automatic scanner not established by it. |
| HAB-006 / baseline membership | [Step 3](habits-acceptance.md#numbered-native-checklist): Mixed exact All/Due/Archived sets 7/4/3. | Human | P2: core filtering | Not run | Fresh unmodified fixture prerequisite. |
| HAB-007 / completion corrections | [Step 4](habits-acceptance.md#numbered-native-checklist): complete, void, restore; history visible and acknowledged Due membership correct. | Human | P1: acknowledged mutation integrity | Awaiting feedback | Requested in R1 for E1 build/environment; execution date/results unknown. E1 simple restart is not event/history acceptance. |
| HAB-008 / archive | [Step 4](habits-acceptance.md#numbered-native-checklist): void then archive/unarchive → exact 6/3/4 then 7/4/3 sets and retained history. | Human | P2: mutation/filter consistency | Awaiting feedback | Requested in R1 for E1 build/environment; execution date/results unknown. Depends on R1 initial-set gate and HAB-007; wait for acknowledgements. |
| HAB-009 / reconciliation | [Step 5](habits-acceptance.md#numbered-native-checklist): rapid filters and graph switches → final request wins, no stale cursor/replies; dirty existing edit Cancel/Discard. | Human | P1: stale data/unintended writes | Not run | E1 covers ordinary switching/new draft only, not racing responses/existing edits. |
| HAB-010 / event restart | [Step 6](habits-acceptance.md#numbered-native-checklist): completed P1 and corrections/history survive restart with exact membership. | Human | P1: event durability | Awaiting feedback | Requested in R1 for E1 build/environment; execution date/results unknown. After HAB-008, restore the existing voided completion before normal close; E1 did not cover event persistence. |
| HAB-011 / uncertain writes | [Batch B retest step 4](habits-interactions.md#fedora-retest-disposable-profiletwo-graphs-only): disposable lost acknowledgement/conflict, same-request retry/reconcile, pending departure/close. | Human | P1: duplicates/data loss | Not run | Requires a separately reviewed safe failure setup; no personal graphs, blind retry or force-quit to clear uncertainty. |
| HAB-012 / schedule/time entry | [Habits UI steps 2–4](habits-ui.md#evidence-and-disposable-fedora-acceptance): folds/gaps/seconds, calendar/zone conversions, Fixed/After Completion and due boundary, negative semantics. | Human | P2: scheduling correctness | Not run | Deterministic recurrence/conversion cases remain automated; this scope is native entry/feedback/persistence. Split further when requesting a subset. |
| INPUT-001 / Persian IME | [Native step 7](habits-acceptance.md#numbered-native-checklist) and [Batch B step 2](habits-interactions.md#fedora-retest-disposable-profiletwo-graphs-only): real candidate/preedit commit/cancel, mixed-script entry, no premature submission/text loss. | Human | P2: critical input | Not run | Private bus may make IME unavailable; report Blocked then, do not alter security/session configuration. Pasted/synthetic Persian is insufficient. |
| UI-001 / keyboard/responsive surfaces | [Batch B step 1](habits-interactions.md#fedora-retest-disposable-profiletwo-graphs-only): keyboard menus/Escape/focus, desktop/narrow modal behavior, RTL positioning and reachable actions under scaling/resizing. | Human | P2: core reachability | Not run | E7 and existing synthetic surface checks do not prove physical keyboard/native focus behavior. |
| A11Y-001 / screen reader | [Native checklist](testing.md#native-platform-checklist) and [Fedora checklist step 3](fedora-evaluation.md#phase-4-handoff-checklist-native-results-required-before-completion): names, focus, error announcements and keyboard reading of surfaces. | Human | P2: assistive access; blocking for dependent users | Blocked | E1 log, 2026-11-13, E1 source/build/private-bus Fedora environment: accessibility-bus Permission denied and portal warnings; no successful screen-reader trial supplied. Cause unknown; normal-session access unverified. |
| SESSION-001 / normal desktop integration | [Remaining native checks](fedora-evaluation.md#remaining-manual-native-checks-and-baseline-full-checklist-not-yet-recorded): normal-session portal/dialog behavior, actual display backend, minimized/second-instance activation. | Human | P2: desktop integration | Not run | E1 separate XDG/private bus does not accept a complete normal login session. Requires separately safe approved profile/session setup. |
| SAFE-001 / editor save/recovery | [Fedora checklist step 4](fedora-evaluation.md#phase-4-handoff-checklist-native-results-required-before-completion): disposable writer lock, failed-save/departure guard, recovery compare/retry/restart and isolation. | Human | P1: acknowledged text/data safety | Not run | [P3 recurrence](reliability.md#known-issue-fedora-recovery-drafts-after-restart-p3--deferred) remains unresolved/not reproduced, not fixed. No fault injection into personal data. |
| SAFE-002 / recovery recurrence | [Metadata-only investigation](testing.md#recovery-recurrence-investigation--disposable-data-only): compare disposable snapshot IDs/timestamps before resolution, after exit and restart. | Human | P3: existing deferred issue, no established acknowledged-text loss | Not run | Historical owner observation: 11 unresolved drafts after normal restart; exact date/source/build unknown, native Fedora UI Foundation. [Issue and escalation criteria](reliability.md#known-issue-fedora-recovery-drafts-after-restart-p3--deferred). Not reproduced/fixed; do not delete recovery copies. |
| START-001 / startup demo | [Startup step 1](startup-graphs.md#exact-fedora-build-and-native-acceptance): fresh Demo, exact save/restart identity, no reseeding. | Human | P2: core startup | Not run | Earlier M8 passes E5 predate final startup UX. |
| START-002 / graph switching | [Startup step 2](startup-graphs.md#exact-fedora-build-and-native-acceptance): immediate bilingual draft save, keyboard switcher and composition guards. | Human | P1: draft/isolation protection | Not run | HAB-002 only accepts ordinary Habits A/B switching. |
| START-003 / native dialogs | [Startup step 3](startup-graphs.md#exact-fedora-build-and-native-acceptance): Open/Create cancellation, existing-path no-overwrite, same-name labels. | Human | P1: no overwrite | Not run | E5 older dialog passes do not certify changed UI. |
| START-004 / moved graph | [Startup step 4](startup-graphs.md#exact-fedora-build-and-native-acceptance): move closed disposable A → explicit error, no replacement DB/fallback; reopen preserves identity. | Human | P1: correct database targeting | Not run | Only closed disposable files; check no sidecars first. |
| START-005 / preferences/registry | [Startup step 5](startup-graphs.md#exact-fedora-build-and-native-acceptance): reopen/remember options, independent language/calendar preferences and no demo regeneration. | Human | P2: startup/privacy choices | Not run | E1 Habits enablement persistence is narrower. Recovery belongs to SAFE-001. |
| EDIT-001 / native editor regression | [Structural acceptance](editor-structural-flicker.md#fedora-acceptance-after-manual-review-and-commit) and [input comparison](single-page-input-followup.md#manual-fedora-comparison): caret, structural keys, exact save, no flicker/scroll jump. | Human | P2: affected editing workflow | Not run | Prior Ubuntu fixtures do not accept native behavior. Real IME separately INPUT-001. |
| UI-002 / workspace presentation | [Workspace Fedora steps 1, 3–4](workspace-polish.md#still-required-on-fedora): Light/Dark/LTR/RTL, clipping, editor save-state prefix, navigation/focus. | Human | P3: presentation refinements | Not run | E4 visual acceptance predates current polish. |
| PERF-001 / native responsiveness | [Fedora performance procedure](fedora-evaluation.md#remaining-manual-native-checks-and-baseline-full-checklist-not-yet-recorded) and [benchmark](large-graph-benchmark.md): observed scroll/type latency on recorded graphs. | Human | P3: comparative refinement | Not run | E4 scoped historical pass retained; no current comparable measurements. |
| HOST-001 / native build prerequisites | [Locked integration gate/build](habits-acceptance.md#integration-gate-repository-root): target-native tests/build, hashes and closed fixture verification. | Host | P2: prerequisite for future changed binary | Not run | E1 identifies an existing tested binary, not a complete build log. E6 guest execution is not target-host evidence; do not rebuild just for docs. |
| HOST-002 / package lifecycle | [Distribution validation](distribution.md#linux-alpha-build-and-validation): real-version upgrade/uninstall/reinstall preserving closed disposable graphs/backups. | Host | P1: package data preservation | Not run | E5 covers earlier install/backup, not real-version upgrades. Separate approval needed for host installation/removal. |
| HOST-003 / performance metrics | [Measurement procedure](fedora-evaluation.md#remaining-manual-native-checks-and-baseline-full-checklist-not-yet-recorded): process-tree idle PSS/CPU and recorded-size trials. | Host | P3: quantified baseline | Not run | Scriptable sampling, not inherently manual; missing_pss must be zero. |

## Automated coverage (not a human request queue)

The shared defaults for outstanding rows do not apply here. These are recorded
historical **Passed** automated checks, with source/build/environment/date and
evidence in E6/E7. No current rerun is claimed. Keep these deterministic checks
automated; native scenarios above are separate acceptance scopes.

| ID / area | Purpose / reproducible checks | Mode | Priority / reason | Status / result evidence | Limitations |
| --- | --- | --- | --- | --- | --- |
| AUTO-001 / core fixture | Exact memberships, cursor bounds/no omissions, integrity/FKs: [fixture integration/verification](habits-acceptance.md#integration-gate-repository-root). | Auto | P1: storage/query safeguards | Passed, E6, 2026-11-10 | Historical Ubuntu execution, not GUI/host acceptance. |
| AUTO-002 / initial lifecycle | Deferred initial load, stale replies, Stop/budget and navigation guards: [focused commands/traces](habits-surface-followup.md#before--after-and-focused-checks-actually-run). | Auto | P2: lifecycle regression | Passed, E7, 2026-11-12 | Synthetic IPC, not native mutation/storage or accessibility. |

## R1 — requested event batch, awaiting owner feedback

Request recorded 2026-11-13 (request date only, **not execution date**).
Scope: **HAB-007, HAB-008, HAB-010 only**, in that order; intended source
`ab95fdf03080917cf51401e91420f18dd4e0e8b7`, binary SHA-256 and native Fedora
separate-XDG/private-D-Bus environment as E1, using the same E1 binary/profile.
Execution date, actual environment details and scenario results are not yet
reported. [Persian owner request and feedback template](habits-event-acceptance-request.md).

Owner-reported setup evidence supplied before this request:
- Writable Mixed copy:
  `/home/azhidev/projects/graphdesk/test-artifacts/habits-native-profile-QbQZZ5SO/graphs/Mixed-YrIX4YqL/mixed.sqlite3`.
- Baseline source and copy SHA-256 both
  `56c05bff1d7131a3413dad8aa68c29b9f810862ee2318cd4d0aa04c7488c05f1`.
- Preparation checked validity and absence of source SQLite sidecars; baseline
  and A/B graphs were not modified. Validity:
  `2026-11-09T11:31:03Z <= execution time < 2026-11-24T11:31:03Z`.
- Host paths are owner references only; no agent host access or verification.
  Fixture preparation is **not acceptance**. Actual UI baseline membership is
  unconfirmed: first compare exact sets (not merely counts), then mutate only
  this copy. If the gate differs, stop and report a setup discrepancy, not a
  failed application scenario; later dependent checks remain unexecuted.

HAB-006 is not separately requested or updated: the initial-set comparison is
only this batch's setup gate. Earlier recommendation of these three IDs is now
fulfilled by R1; no scanning or other batch is requested by R1. HAB-001–005 passes and
all other historical evidence remain unchanged. Existing accessibility-bus and
portal warnings remain undiagnosed limitations, not new defects or acceptance.

## R2 — standalone writing-first design review

Request date: **2026-11-13**, not an owner execution/result date. Review target:
prototype source commit `cd44e9a46d425ea8b98a0217868e62f7c3385c54`, entry point
`prototypes/writing-first/index.html`. **Synthetic browser prototype only**;
not compiled production UI, native Fedora acceptance, an editor migration or
permission to integrate. Relevant production acceptance (including HAB-001–005)
and R1 pending feedback remain unchanged. The owner's rejection of the current
UI motivates this new study, not indiscriminate functional retesting.

Setup/actions/expected results/safety: [README, owner review request](../prototypes/writing-first/README.md#limits-and-owner-review-request).
Use an existing browser, synthetic text and session-local edits only; no real
graphs, host access, IPC, persistence or system changes. Default English/light/
Gregorian at 1300×900; also review Persian/dark at 390×844 with calendar selected
independently. Reload loses edits; do not use important notes. Report each ID
with Passed / Failed / Blocked (or explicit approval/rejection), actual review
date, prototype commit, browser/OS/viewport and observations/evidence. Clarify
partial feedback; do not infer approval from synthetic checks.

For all three rows: mode **Human** (subjective visual/interaction approval);
tested revision/environment/result date/evidence **not yet owner-reported**.
No scenario failure or blocker established; all are requested, not passed.
The source commit above is the intended review build, not an owner execution claim.

| ID / area | Purpose and reproducible steps | Priority / reason | Status | Failure/blocker/retest details |
| --- | --- | --- | --- | --- |
| WRITE-001 / writing hierarchy | [Request 1](../prototypes/writing-first/README.md#limits-and-owner-review-request): compare rest/edit, type/select multiline text; judge reading width, rhythm, stable indentation and small margin focus instead of a row panel. | P2: central interaction direction rejected; core design gate | Awaiting feedback | New prototype review; no previous production pass invalidated. |
| WRITE-002 / contextual organization | [Request 2](../prototypes/writing-first/README.md#limits-and-owner-review-request): pointer/keyboard paragraph actions and navigation, Escape/selection return, task and seeded page links; judge discoverability and intentional modal disclosure. | P2: supporting workflows must not compete with writing | Awaiting feedback | Deliberate source-link syntax and no outlining engine; approval needed, not inferred from working controls. |
| WRITE-003 / RTL and trust | [Request 3](../prototypes/writing-first/README.md#limits-and-owner-review-request): narrow Persian/dark and independent calendar; simulate pending/failed/uncertain/recovery, inspect comparison and persistent warnings. | P1: quiet design must not hide unresolved data-safety states | Awaiting feedback | All storage/recovery states simulated; real IME and accessibility remain unaccepted. |

Agent-only supporting evidence, **2026-11-13**, source commit above: JS syntax
PASS, **48 focused prototype browser checks PASS**, WebKitGTK 2.52.6 under Ubuntu
24.04/Xvfb, existing xdotool XTest plus DOM setup/assertions; not native owner
interaction. Six representative images inspected (first three final captures
byte-identical to inspected final-layout captures). Actual viewports and source
SHA-256 are in the local ignored manifest:
`prototypes/writing-first/screenshots/review-20261113-133742-fafc21/manifest.json`.
The README inventories paths and explains initial corrected checks/limitations.
Generated artifacts/partial runs and older prototypes are preserved; no images
or synthetic successes close production/native/manual acceptance.

Await these three review results before another design batch or integration.

## WRITE-P1 — production slice native follow-up

Subsequent owner authorization: integrate the **approved writing-first visual
direction for typography, spacing and stable rest/edit geometry only**. This
supersedes R2's earlier no-integration boundary only for WRITE-P1; it does not
authorize the prototype menu/navigation/recovery model, WRITE-P2/P3, or certify
any native application scenario. No new per-ID native test results supplied.
All historical evidence above and Habits/R1 results/statuses remain unchanged.

Implementation and reproducible native steps:
[WRITE-P1 record](writing-p1.md#native-fedora-follow-up-recommended-not-yet-requestedexecuted).
Historical integration-stage source record: production changes based on `423df29`, precise
runtime hashes in
`test-artifacts/writing-p1-20261114-073603-679ada/manifest.json`. No native build
or tested native revision had been identified at that recording; owner execution
date, environment and per-ID results were **none** then. Subsequent findings and
the current correction source are recorded below. Intended environment:
identified rebuilt Fedora/WebKitGTK application, disposable graphs/isolated
profile, actual display backend/scale/input facilities recorded. These are
**recommended outstanding checks, not an actual owner test request**.

| ID / area | Purpose / reproducible steps | Mode | Priority / reason | Status | Failure/blocker/retest details |
| --- | --- | --- | --- | --- | --- |
| WP1-001 / production writing geometry | [Step 1](writing-p1.md#native-fedora-follow-up-recommended-not-yet-requestedexecuted): compare Journal/dense Page rest/edit, resizing, indentation, wrapping, themes and independent language/calendar. | Human | P2: affected core visual/geometry workflow | Retest required | Initially Not run at integration recording. Owner subsequently reported Fedora arrow instability, Persian alignment regression and guide clutter; native tested hash/date/backend not supplied. Correction changes arrow availability, physical alignment and guide threshold; verify on identified rebuilt source. Browser success is not native acceptance. |
| WP1-002 / production native input | [Step 2](writing-p1.md#native-fedora-follow-up-recommended-not-yet-requestedexecuted): real Persian IME, structural keys, task picker, links, collapse, undo/redo and selection. | Human | P1: native input loss/IME regressions would block use | Not run | Existing deterministic controller/composition checks remain automated; a real candidate cycle and native caret/layout need owner evidence. No new native blocker diagnosed. |
| WP1-003 / production draft and safety visibility | [Step 3](writing-p1.md#native-fedora-follow-up-recommended-not-yet-requestedexecuted): exact text through page/graph departure, normal restart, narrow pending/error/recovery visibility with safely available disposable evidence. | Human | P1: protect acknowledged text and actionable failures | Not run | Real save/recovery mechanisms unchanged; writing/control layout changed. No failure injection or host setup authorized here; missing safe samples remain a verification gap. |

Agent-only evidence, not native results: final **102 production-component browser
assertions PASS**, 2026-11-14, ephemeral Ubuntu WebKitGTK/Xvfb, synthetic in-memory
IPC with real App/editor/controller and XTest plus DOM setup. Five screenshots
inspected; desktop 1300×1000, narrow RTL 420×1000. `npm run check`: zero errors/
warnings. 74 focused non-SSR cases passed in the combined run; two final SSR
cases passed separately after correcting a class-order assertion (76 distinct
focused Node cases in total). Existing three-row structural WebView probe passed
before the final toolbar-feedback follow-up. See the implementation record for
exact commands, limitations and retained earlier failures/evidence. No real
SQLite/native IPC, Fedora/Wayland, IME, screen-reader or performance acceptance.

Prior EDIT-001/INPUT-001/A11Y-001 gaps remain open as recorded, not newly failed
or passed. Do not invalidate unrelated historical passes because of this slice.
No additional manual batch requested; consult this registry before choosing one
on an identified future native build. Stop for WRITE-P1 review.

### WRITE-P1 correction evidence and owner findings — recorded 2026-11-14

Owner reported the three Fedora findings above and authorized a focused
correction plus direction-policy foundation. This is not per-ID acceptance of
WP1-002/003, an IME/safety result, or a native pass for the correction. Exact
owner execution date, source/binary hash, environment and evidence files remain
unspecified. Prior integration browser results and original outstanding statuses
are preserved above; unrelated Habits/R1 and prototype R2 results are unchanged.

Current correction source: uncommitted on `6569fe4`, exact source hashes and arrow
frame metrics in
`test-artifacts/writing-p1-corrections-20261114-105855-384c8c/manifest.json`.
Agent checks: **107 correction/browser direction checks PASS**, **102 existing
WRITE-P1 browser checks PASS**, **48 focused Node cases PASS**; frontend check
zero errors/warnings. Three correction captures plus production narrow-dense and
save-error captures inspected. Ubuntu WebKitGTK/Xvfb with synthetic IPC, not native
Fedora/Rust/SQLite/IME/accessibility acceptance. Causes, commands, retained initial
fixture failures and image paths: [correction record](writing-p1.md#native-regression-corrections--2026-11-14).

WP1-001 is **Retest required** for these reported/changed visual behaviors only;
no earlier passed check is invalidated. WP1-002/003 remain outstanding as recorded.
No new manual batch has been requested, and no IDs are newly Awaiting feedback.
Use the existing disposable-data steps on an identified rebuilt Fedora binary
when selecting a future batch. No WRITE-P2/P3 work is authorized by this correction.

## WRITE-P2 — contextual block actions native acceptance

New owner authorization, 2026-11-15: integrate compact contextual block actions
only. Manual Fedora/Wayland acceptance is explicitly **deferred**, not an active
owner test request. This supersedes earlier no-WRITE-P2 scope statements only for
this slice; it does not authorize WRITE-P3. Earlier results/statuses above are
unchanged. [Implementation and automated evidence](writing-p2.md) are separate
from native acceptance.

Future setup for every row: identify the rebuilt source/dirty diff and binary
hash, Fedora/WebKit versions, Wayland backend, display scale, input method and
execution date. Use only new disposable graphs or closed backed-up copies in an
isolated profile; never personal graphs. Include English/Persian, light/dark,
desktop and narrow windows where relevant. Do not kill processes, alter security
settings or induce uncertain writes to complete a check. Actual result, tested
native revision/environment/date and native evidence are **unverified for every
scenario** below. No manual scenario is marked PASS or Awaiting feedback.

| ID / priority | Scenario / actions | Expected result | Status | Actual result |
| --- | --- | --- | --- | --- |
| WP2-001 / P2 | Fedora/Wayland rendering: rest/edit, desktop/fractional scaling, resize/scroll and RTL menus near editor/sidebar and viewport edges. | Approved font/density and exact text wrapping remain stable; parent/submenu stay inside editor bounds, flip/clamp safely and follow the block or dismiss when it leaves view. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP2-002 / P1 | Real Persian IME: candidate commit/cancel, mixed Persian/English, numbers, punctuation and identifiers; try shortcut while composing. | Composition is uninterrupted; menu cannot run structural commands during preedit; exact text/native direction survives, sharing the outline alignment edge. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP2-003 / P2 | Discoverability/semantics: dot/task glyph at rest, hover and keyboard focus, Ctrl/Cmd+period, arrows/Home/End, Enter/Space and Tab; inspect with available assistive technology. | Ellipsis reveals on hover/focus inside the same reserved trigger box, with accessible label/visible focus and no opacity/layout flash; menu/radio/expanded semantics and keyboard access remain correct. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP2-004 / P2 | Forward/backward and multiline mixed-script selection: open parent/task submenu via mouse/shortcut, Escape twice or Back then dismiss; click another block outside menu. | First Escape returns to parent entry, final dismissal restores the same native input/caret/exact selection; outside click keeps destination focus, without rewriting or forced save. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP2-005 / P2 | Collapse/expand from arrow and menu while typing, saving and acknowledging; repeat busy activations. | Hierarchy/collapse state correct; no arrow/control dimming, remount or unintended movement; repeated pending activation cannot dispatch duplicates. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP2-006 / P2 | Nested dense outline and disposable 1,000/5,000-block page: type, scroll, open/close and reposition menu. Record timings/stalls rather than infer a benchmark pass. | Stable reserved gutters, deeper-only guides, no rest/edit reflow; usable native interaction without new menu-per-row overhead. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP2-007 / P2 | Parent Task status entry/current value, submenu conversion to/from task and TODO/DOING/DONE, legacy CANCELLED display; undo/redo. | Compact parent contains no repeated status list; submenu uses acknowledged checked state, no optimistic values, exact text/selection and history retained; CANCELLED is not newly assignable. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP2-008 / P1 | Indent/outdent, move, collapse; undo/redo structural actions; subtree Delete then cancel/confirm and undo. Follow a named reference. | Existing transactional command/history flow, boundaries and deletion confirmation remain; UUIDs/content/hierarchy and reference destination are correct. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP2-009 / P1 | With active unacknowledged edits/menu, switch page and graph, return; try an old menu target after navigation. Close normally only after acknowledgement. | Drafts flush or safely block departure, never disappear; stale menu cannot act on another page/session even with reused IDs; graph isolation and exact acknowledged text persist. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP2-010 / P1 | Using only an already safely prepared disposable failure/recovery sample, attempt contextual action, inspect full save/Recovery warnings, compare and explicit retry. If unavailable, leave unverified; do not create an unsafe failure setup. | Failed flush prevents structural/task mutation; native draft and recovery evidence remain, no silent discard/replay; retry and existing Recovery UI work without menu interference. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP2-011 / P2 | Task submenu pointer/Enter/Space and Up/Down/Home/End; LTR/RTL forward/back arrows; Escape first closes submenu; narrow internal Back and desktop-to-narrow resize. | Correct per-level focus and accessible submenu/radio semantics; Back returns to parent, no overlapping narrow popup, lost selection, duplicate action or detached menu. | PENDING — Fedora/Wayland manual verification | Unverified |

Agent-only supporting evidence, 2026-11-15: **43 P2 browser checks**, **107 P1
correction checks**, **102 P1 browser checks**, **46 focused Node cases** and the
existing three-row editor probe passed; frontend check zero errors/warnings.
Five P2 captures inspected. Source is uncommitted on `6569fe4` with retained P1
corrections; runtime source hashes/viewports in
`test-artifacts/writing-p2-20261115-102918-6ab3fc/manifest.json`.
Ubuntu WebKitGTK/Xvfb, synthetic IPC/XTest, not Fedora/native persistence, real
IME, screen-reader or interactive performance acceptance. No native build/test
was performed. Select a small impact-based batch later; do not treat this pending
inventory as a request to run every scenario at once.

Final refinement record, 2026-11-15: owner approved the overall direction/current
integration and requested only the task submenu, editor-bounded positioning and
trigger hover/focus affordance. This is **not native acceptance**. WP2-001/003/
004/007 steps now reflect those changes; WP2-011 adds explicit submenu coverage.
All eleven native scenarios remain **PENDING — Fedora/Wayland manual verification**,
actual results unverified; no owner batch is requested. Earlier results elsewhere
are unchanged. Agent-only evidence: **70 P2 browser checks**, **8 focused Node
cases**, the existing three-row structural probe and fixture syntax passed;
frontend check zero errors/warnings. Exact refined source/viewports/captures:
`test-artifacts/writing-p2-20261115-134823-496d9f/manifest.json`.
See [refinement record](writing-p2.md#final-owner-refinements--2026-11-15) for
commands, limitations and screenshots. Ubuntu WebKitGTK/Xvfb with synthetic IPC,
not Fedora/Wayland, real IME, accessibility, native persistence or performance
evidence. No native build or native manual test was performed.

## WRITE-P3 — quiet header and save/recovery native acceptance

Owner authorization, 2026-11-16: production compact page header, consolidated
secondary actions and save/recovery presentation only. Earlier prototype, WRITE-P1,
WRITE-P2 and unrelated acceptance records above are preserved. This is a separate
deferred inventory, **not a manual test request**. All rows are Human; native
source/build/environment/date/evidence and actual results are **unverified**.
[Implementation and automated evidence](writing-p3.md) do not constitute native
acceptance.

Future setup: identify rebuilt source SHA/dirty diff and binary hash, Fedora and
WebKit versions, compositor/Wayland backend, scale, input method and result date.
Use new disposable graphs/isolated profiles or closed backed-up copies, never
personal graphs. Repeat affected presentation in English/Persian, light/dark,
desktop/narrow. Fault cases require an already safely prepared disposable sample
or separately reviewed fault procedure; do not kill processes, exhaust storage,
alter security or induce ambiguous writes just to complete this inventory. Missing
safe facilities remain unverified/Blocked. Stop on lost acknowledged data.

| ID / priority | Scenario / actions | Expected result | Status | Actual result |
| --- | --- | --- | --- | --- |
| WP3-001 / P3 | Native Journal and regular Page header rendering at normal/fractional scale; resize desktop to narrow in English/Persian and both themes. | Clear title/metadata, compact controls, visible focus, no horizontal overflow, clipped essential controls, overlaps or stacked permanent editing toolbars. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-002 / P2 | Previous/next, date popup, Today and sidebar picker via pointer/keyboard; independently change Gregorian/Jalali and UI language; browse absent dates and return. | Same canonical civil-day identity, correct localized heading/fields, no page creation from browsing, safe focus/dismissal; calendar never follows language implicitly. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-003 / P1 | Real Persian IME commit/cancel and mixed-script selection; attempt page actions/date navigation while composing, then finish input. | No interrupted preedit, structural command or departure; finalized exact Unicode and native selection/direction retained; no forced remount or text rewriting. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-004 / P2 | Type/save repeatedly on Journal and regular Page, including delayed actual acknowledgements where safely available. | Pending/Saving never claim Saved; status/header dimensions, row controls and active input remain stable; successful writes stay quiet without repetitive notifications. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-005 / P2 | Rename with active selection; cancel/confirm; open page menu and perform available Undo/Redo after text, page and block operations; repeat native shortcuts. | Existing naming/history semantics and intrinsic unavailable states retained; no separate history or mutation queue; menu/dialog focus returns safely and text shortcuts are not intercepted unnecessarily. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-006 / P1 | With active finalized draft, attempt day/Page/graph departure during pending save and after failure; return after explicit successful retry. | Departure waits or blocks, current draft remains intact, no false success or silent replay; graph isolation and exact acknowledged text preserved. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-007 / P1 | With safely prepared real save/protection failures, inspect full details, attempt departure and retry after the cause is resolved; cancel destructive reload confirmation. | Persistent distinct messages and safe retries remain visible together; draft retained until authoritative success, cancelled discard does nothing, no error hidden just to quiet the header. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-008 / P1 | With safely prepared uncertain acknowledgement sample, inspect status and explicitly retry; if persisted text differs, inspect both versions before explicit replacement. | Unconfirmed stays distinct from Saved; existing reconciliation prevents duplicate replay, draft/remote versions remain, replacement requires explicit revision-guarded choice. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-009 / P1 | Review multiple older snapshots alongside a current save/protection problem; compare desktop/narrow, close/dismiss/reopen, cancel then confirm one disposable discard. | Current save and older copies stay distinct; no automatic recovery, full readable read-only versions, safe recovery guarded, unresolved errors remain discoverable; only the confirmed exact snapshot is removed. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-010 / P2 | Keyboard-only page/date menus, rename, warnings and comparison; Escape/Tab/arrows/Home/End, visible focus and available assistive technology. | Correct labels/menu/dialog/status semantics, readable full failure text, no keyboard trap, safe focus/selection restoration; routine success announcements do not compete with writing. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-011 / P2 | Impact-based WRITE-P1/P2 regression: rest/edit wrapping, stable collapse/task gutter, task submenu/selection, native typing, nested structural history and reference navigation. | Exact rest/edit geometry, deeper-only guides and independent natural direction retained; no opacity flashes/remounts, task values remain acknowledged, subtree confirmation and old shortcuts work. | PENDING — Fedora/Wayland manual verification | Unverified |

Agent-only evidence, 2026-11-16: **40 WRITE-P3**, **70 WRITE-P2**, **107 WRITE-P1
correction**, **102 WRITE-P1 browser** assertions and the three-row structural
probe PASS; **65 focused Node cases PASS**, frontend check zero errors/warnings,
production frontend build PASS. Eleven final P3 captures inspected. Dirty WRITE-P3
source based on `fe81ed3b9a410dc2876eb380491d4ece3c701ff6`; exact runtime hashes,
checks and viewports: `test-artifacts/writing-p3-20261116-115108-a74ec6/manifest.json`.
Ubuntu WebKitGTK/Xvfb synthetic IPC/XTest, **not native Fedora/Wayland, real IME,
accessibility, real persistence or performance acceptance**. No native scenario
executed or marked Passed/Awaiting feedback. Select a small impact-based batch
only on a future identified native build; no new milestone authorized.

### WRITE-P3 final polish — additional deferred scenarios, 2026-11-16

Owner accepted the overall design and authorized five focused UX refinements;
this is **not a native test result**. WP3-001–011 and all earlier acceptance
history remain unchanged. These additional Human checks use the same disposable
setup/safety constraints above. Native revision/build/environment/date/evidence
and actual results are unverified; no manual batch is requested.

| ID / priority | Scenario / actions | Expected result | Status | Actual result |
| --- | --- | --- | --- | --- |
| WP3-012 / P2 | Open page actions and WRITE-P2 block menus by pointer/keyboard; perform structural actions and Undo/Redo, then cancel menus with a backward mixed-script selection. | Header contains page/history/help/recovery actions only; all block operations remain in their correctly targeted contextual menu/shortcuts with unchanged guards and exact selection return. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-013 / P2 | Desktop date popover, narrow 320/420px Persian date sheet, Tab/Shift+Tab/Escape, resize and actual soft keyboard; independently switch calendars; commit/cancel real IME input. | Desktop stays compact/nonmodal without dimming; narrow sheet stays viewport-safe, controls reachable and focus contained; Escape restores origin without losing selection, IME/departure guards and canonical dates unchanged. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-014 / P1 | Observe Saved/Pending/Saving/Save failed/Unconfirmed/Recovery failed with safely prepared samples in both languages and narrow widths; inspect full diagnostics and retry. | Short text labels remain fully visible in stable geometry, states never rely only on color or misstate pending acknowledgement; full unresolved diagnostics/retries stay accessible. Cleanup failures survive empty captures/dialog closure until acknowledged resolution; see the follow-up below. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-015 / P3 | Rename a disposable Page to a long Persian/English title; compare Journal/Page at 320/420px, desktop, both UI directions and themes; inspect exact title after reopen. | Full-width narrow title wraps at sensible boundaries without clipping/action collisions, stored Unicode is exact, natural direction stays independent of structural alignment. | PENDING — Fedora/Wayland manual verification | Unverified |
| WP3-016 / P1 | Compare old snapshots with same-block live unsaved text and with drafts elsewhere; expand Recovery details and destructive actions, cancel/confirm one disposable discard; use narrow keyboard/scroll and a safely prepared failure. | Persisted, recovery and live unsaved versions remain distinct/read-only; concise view retains full expanded details and persistent errors; safe actions reachable, discard separated/guarded, no silent replacement/deletion. | PENDING — Fedora/Wayland manual verification | Unverified |

Agent-only final polish evidence: **73 P3 browser checks PASS**, all **14 captures
inspected**, **65 focused Node cases PASS**, frontend check zero errors/warnings
and production build PASS; P1/P2/control regressions recorded in the
[polish evidence](writing-p3.md#polish-validation-and-limitations). Final hashes:
`test-artifacts/writing-p3-20261116-132858-3170da/manifest.json`. Synthetic Ubuntu
WebKitGTK/Xvfb, not native/manual acceptance.

Historical polish limitation: one failing Node TODO recorded empty capture
clearing an unresolved cleanup warning. The [recovery follow-up](writing-p3.md#recovery-cleanup-warning-fix--2026-11-16)
reproduced it as an active failure, fixed the controller lifecycle, and passed
68 focused Node / 76 compiled-UI synthetic-IPC checks. This supersedes the known
frontend issue, not native acceptance; stale-session retry boundaries are documented
there. All sixteen WP3 native scenarios remain **PENDING** as stated. No manual
batch requested or native result recorded.

## M10.3 — In-app Habit Reminders

Deferred inventory only; no manual batch requested. Use an identified, rebuilt
Fedora application, disposable graphs and isolated profile. Record binary/source,
backend, locale/theme and relevant clock/timezone. Do not alter host settings or
induce uncertain writes without a separately approved safe setup. See
[scheduler behavior](habits-ui.md#in-app-due-reminders--m103).

| ID / priority | Scenario | Expected result | Status |
| --- | --- | --- | --- |
| REM-001 / P1 | From Journal with enabled test graph, count due positive habits beyond one view page; complete one, archive/unarchive another, void/restore a completion, relaunch normally and switch to a different graph. Where safely prepared, observe a failed/uncertain reply and explicit resolution. | Exact graph-wide count after acknowledgement/restart, no duplicate instances, uncertainty never falsely clears a badge; stale count cannot appear in another graph. Negative/archived habits excluded. | PENDING — Fedora/Wayland manual verification |
| REM-002 / P2 | Observe a known Fixed boundary and After Completion deadline; suspend/resume across a deadline, disable/re-enable Habits and return to Journal. | Count and time labels reflect the current occurrence, not missed instances; no updates for a disabled graph, correct refresh on resume and re-enable. | PENDING — Fedora/Wayland manual verification |
| REM-003 / P2 | Toggle light/dark and English/Persian independently of calendar, inspect Sidebar and keyboard-open Due in narrow and desktop layouts; compare zero and nonzero cases. | Stable badge space, readable localized count, actionable status rather than false zero, due/upcoming times in correct zone/calendar, draft-safe navigation and no writing interruption. | PENDING — Fedora/Wayland manual verification |
| REM-004 / P1 | Snooze a due Fixed habit past its next boundary and a due After Completion habit with a shorter deadline; restart, switch A → B → A and disable/re-enable in A before either deadline. | Fixed preview is clamped; both habits stay due; only the owning enabled graph suppresses the appropriate reminders. Observe expiry with Journal open, zero space stability and no Fixed carryover. | PENDING — Fedora/Wayland manual verification |
| REM-005 / P1 | Cancel one Snooze manually and complete another. Void/restore a completion; separately archive/unarchive and change the schedule of a snoozed habit. | Reminder count and Due membership follow acknowledged state independently. No invalidated Snooze returns. Existing REL-04 and R1 release gates remain unchanged. | PENDING — Fedora/Wayland manual verification |
| REM-006 / P2 | Use keyboard-only Snooze in English light and Persian RTL dark at desktop and narrow widths. Enter Custom Duration and Gregorian/Jalali Custom Until in the habit timezone; try invalid dates and a safe disposable fold/gap case. | Clear validation and localized effective preview, no form overflow, Escape/focus return, and Complete remains available on a snoozed row. | PENDING — Fedora/Wayland manual verification |
| REM-007 / P1 | In a disposable enabled graph, opt in two due positive habits and leave a third off. With names off, launch or activate the graph; inspect notification history, then relaunch and switch back. | One generic startup summary, no opt-out or negative habit delivery and no duplicate on reopen/switch. Check the notification remains visible normally on GNOME. | PENDING — Fedora/Wayland manual verification |
| REM-008 / P1 | Compare Always and Only when GraphDesk is not focused. While focused under the latter policy, complete or snooze one pending habit and switch to another application. | No focused notification under the latter policy; one revalidated generic catch-up on focus loss. In-app count still updates. An explicit Snooze expiry may notify once again if the habit is still due. | PENDING — Fedora/Wayland manual verification |
| REM-009 / P2 | Compare a later individual notification with names off/on, then try GNOME notification suppression and normal application close. | No names unless individually opted in; no graph/journal data. OS suppression does not affect the in-app reminder. No new delivery while the app is closed. | PENDING — Fedora/Wayland manual verification |

## M11-N1 — Native Android foundation

Initial prerequisite inventory. Evidence source: 2026-11-24
guest audit, `f81173244769d636066eece69a9ca06c361a7b05` plus M11-N1 working-tree
additions; no APK/device build or device environment to record. See the
[procedures and prerequisites](android/README.md#physical-device-verification).

| ID / area | Scope | Mode | Priority | Status |
| --- | --- | --- | --- | --- |
| AND-001 / packaging and launch | Build the ARM64 APK, verify packaged libraries/alignment and launch on a physical device. | Host | P1 | Blocked — Android toolchain and physical device unavailable |
| AND-002 / persistence | Confirm acknowledged exact text and graph/page/block UUIDs survive force-stop and relaunch; unsaved text does not commit. | Human | P1 | Blocked — full acceptance depends on AND-001. Owner confirmed saved-text persistence. |
| AND-003 / mixed-script input | Use a real Persian/English Android keyboard and verify editing, readability and the acknowledged result. | Human | P2 | Blocked — depends on AND-001 |

## M11-N2.1 — Android graph lifecycle

Initial prerequisite inventory. Ubuntu guest, 2026-11-24,
`f81173244769d636066eece69a9ca06c361a7b05` plus N1/N2.1 working-tree changes;
no Android APK/device evidence from that audit. Full acceptance of AND-001–003 should be
checked on the resulting build. See [procedures](android/graph-lifecycle.md#device-verification-procedures-not-requested).

| ID / area | Scope | Mode | Priority | Status |
| --- | --- | --- | --- | --- |
| AND-004 / graph isolation and lifecycle | Multi-graph A/B/A, draft-gated switching, recreation and remembered restart. | Human | P1 | Blocked — full acceptance depends on AND-001. Owner confirmed saved-text isolation when switching graphs. |
| AND-005 / instrumentation | Real ARM64 library, private SQLite fixtures, candidate failure and lease checks. | Host | P1 | Blocked — Android toolchain and device unavailable |

### Partial Android owner feedback — 2026-11-29

- **AND-002:** The owner confirmed that the exact saved text returned after
  force-stop and relaunch. UUID stability and behavior with an unsaved edit were
  outside the reported scope.
- **AND-004:** The owner confirmed that two graphs with different saved notes
  each showed their own text when switching between them. Draft guards, Activity
  recreation, and reopening the last graph were outside the reported scope.

Source: owner report in the development conversation. Tested source commit,
working-tree state, APK hash, device model, Android version, and keyboard are unknown.

### Android single-note draft recovery

| ID / area | Scope | Mode | Priority | Status |
| --- | --- | --- | --- | --- |
| AND-006 / private draft recovery | On a disposable ARM64 installation, wait for a finalized draft to be acknowledged, force-stop and reopen, compare before restoring, confirm Save remains explicit, and verify draft isolation and discard. | Human | P1 | Not run |

See the [feature and storage behavior](android/graph-lifecycle.md#single-note-draft-recovery).

### Android Time Tracking v1

| ID / area | Scope | Mode | Priority | Status |
| --- | --- | --- | --- | --- |
| AND-007 / upgrade and tracker durability | In-place upgrade of a disposable old Android graph with exact note and IDs, then concurrent activities, independent End, force-stop/relaunch, and graph isolation. | Human | P1 | Not run as a full scenario. Owner confirmed closing/reopening with an active interval on the first prerelease, and concurrent activities with independent End on the workspace prerelease. |
| AND-008 / manual history | Overnight entry, explicit Save and cancel, correction, and clear errors for reversed times and a second open interval. | Human | P2 | Not run |

See the [device procedure](android/time-tracking.md#device-verification-procedure-not-requested).

#### Partial Android Time Tracking owner feedback — 2026-12-01

The owner reported installing the ARM64 debug prerelease from
`b6de9c8d072821cfd12c56bc9cce4633ea19d981` (clean source; published APK SHA-256
`021bc06a3caa2fbb5f46967d34c0a1a252dc8273950fd293d5198574c19f3add`).
After starting an activity, the owner closed and reopened the app and reported
that the interval remained active. Screenshots from the same test show an active
interval with its local start time and Start disabled for that activity, as well
as a completed interval in history. Time zone shown: `Asia/Tehran`.
The close method, device model, and Android version were not reported.
The report covers the single-activity reopen path. In-place upgrade, concurrent
activities, independent End, force-stop, graph isolation, and manual history
editing remain outside this evidence.

#### Partial Android Time Tracking owner feedback — 2026-12-02

The owner reported starting one activity, starting a second while the first
remained active, then ending the second before ending the first. Screenshots
show overlapping intervals with distinct end times in Completed history and
an empty Running now list after both ended. The workspace tabs and dedicated
history view are visible in dark theme, with local times in `Asia/Tehran`.
The report followed the ARM64 debug prerelease for
`d265c96e0b44f0a93dde459a505c45ca0e69e2a9` (clean release source; published
APK SHA-256 `6f79ea0eaa3da565dc625904dd0c199533fbbf5f1c6fc7d327d02ebef7f75d84`).
Device model and Android version were not reported. This covers the concurrent
start and independent end path of AND-007.

### Android journal interaction and typography v15

Static review only. Current source is `feature/android-native` at base
`a679183` plus the uncommitted v15 working-tree changes; no APK hash, build,
device, keyboard, or performance environment exists for these rows. No local
JDK, Android SDK, Gradle, Rust/Cargo, ADB, emulator, or physical device was
available, so compilation, unit/instrumentation tests, and frame timing were
not executed. These IDs are recorded for later selection; they are **not**
requested for manual testing and are not `Awaiting feedback`.

| ID / area | Scope | Mode | Priority | Status |
| --- | --- | --- | --- | --- |
| AND-009 / empty blocks and task swipe | On a disposable ARM64 build, use physical Backspace/Delete and a real soft keyboard in empty root and nested leaf blocks; verify focus fallback, child/last-block safety, undo/redo, and persistence. Long-swipe regular, Todo, and Done blocks in LTR and RTL; verify Todo membership toggling, Done preservation, badges, haptics, retraction, and the documented RTL physical-direction conflict. | Human | P1 | Not run |
| AND-010 / history, compact, and Today tools | With the keyboard closed, use header Undo/Redo in the journal and on a regular page; verify enabled/disabled states, focus restoration, and journal-date scope. Change Compact in appearance settings, switch graphs and restart; verify graph-scoped restoration. On Today, scroll up/down to reveal/hide secondary tools and check sticky dates, history prefetch, scroll position, and keyboard behavior. | Human | P2 | Not run |
| AND-011 / related pages and page shortcut | On a journal day and a regular page with known backlinks, expand Related pages; verify lazy read, grouping/deduplication, stable order, page/block opening and highlight. Use the keyboard toolbar's Page shortcut to search/link an existing page and to create a valid new title; verify duplicate rejection, cursor insertion, RTL overflow chevrons, and distinct reference rendering. | Human | P2 | Not run |
| AND-012 / drag preview, RTL, and typography | Drag a group with nested descendants from several grab points, including edge auto-scroll, RTL, cancellation, and undo; verify no jump/detachment and no preview animation. With Persian UI and with English UI containing Persian/Arabic user content, verify bundled Vazirmatn weights, Latin fallback, mixed-direction layout, and no network font load. | Human | P2 | Not run |
| AND-013 / cold/warm scroll evidence | On a provisioned device, capture `perfetto`/Macrobenchmark traces for first cold-start journal scroll and a warmed repeat with Today-first prefetch, reveal, sticky dates, and tools expansion. Compare frame timing and report evidence; do not infer performance from static review. | Host | P3 | Not run |

Milestone A follow-up (2026-12-18, uncommitted): the owner resolved the AND-009
direction conflict. Expect physical right to toggle Todo and left to mark Done
in both layouts; only nesting mirrors. For AND-010, include a delayed save on
one day while editing another, then undo, redo and continue typing in the focused
block. No device results or manual request yet. At the time of that follow-up,
header Undo/Redo remained disabled on ordinary pages until a page-scoped
history/FFI path existed; the consolidated v16 pending source adds page-scoped
history for ordinary pages (see below).

### Consolidated Android v16 — Quick Capture, editor and navigation

**Requested manual batch — 2026-12-18.** Requested revision:
`feature/android-native` v16 consolidated build (the branch-head source commit
containing this record; the internal workflow summary and delivery report give
its exact commit SHA, `versionCode` 16 and APK SHA-256). Requested environment:
the signed ARM64 debug APK from the internal `android-test-build` workflow on an
authorized, disposable Android device/emulator around API 26+; record device
model, Android/API level, locale/keyboard, and stop on lost acknowledged data
or an uncertain save. Do not use personal graphs, enter personal notes or
change device security/settings. Scope: numbered batch `AND-014`–`AND-016`
only. Earlier v15 rows `AND-009`–`AND-013` remain historical `Not run` rows and
are not requested. CI compilation/unit tests are automated checks, not manual
device acceptance.

| ID / area | Scope | Mode | Priority | Status |
| --- | --- | --- | --- | --- |
| AND-014 / Quick Capture and draft safety | From an earlier journal day, open `＋ Today`; verify target date, close/reopen draft preservation, Add acknowledgement/View, restart recovery, and graph-switch guard. | Human | P1 | **Awaiting feedback** — v16 requested batch |
| AND-015 / editor save, history and gesture isolation | Delayed/failed save while editing another day/page, focused undo/redo, page-scoped history, graph switch/restart history, empty-block deletion, physical right Todo/left Done swipes and drag preview. | Human | P1 | **Awaiting feedback** — v16 requested batch |
| AND-016 / drawer, Pages, search and Related Pages | Drawer swipe/menu/Settings/destinations, Pages direct open and block-phrase search/back, ordinary-page editing, Related Pages empty hiding/expansion/highlight, RTL and theme/compact checks. | Human | P2 | **Awaiting feedback** — v16 requested batch |

#### Requested batch procedures

**1. AND-014 / Quick Capture and draft safety (P1).**
*Setup:* disposable graph with at least one saved block on an earlier day, or
browse to an earlier day from Today. *Actions:* open an earlier day and tap
`＋ Today`; confirm the sheet date matches today and the journal feed stays in
place. Type text, wait for the saved indicator/recovery acknowledgement, then
close the sheet; verify no new block was appended and the draft remains.
Reopen with `＋ Today`/`Continue`, confirm the text remains, choose Add, and
verify the `Added …` receipt appears and `View` opens the new block in Today.
Rotate/background the sheet while open, and after a safe force-stop/relaunch
check the draft is recoverable without silently committing it. If an error is
shown after an interrupted save, retry once and confirm the target date and
identity do not change. *Expected:* acknowledged draft survives close/restart;
closing never saves a block; only Add acknowledgement shows the receipt and
opens View; an occupied/other-day draft is protected during graph switching and
unresolved saves keep their original target/ID. *Safety:* disposable graph
only; stop on lost acknowledged text or a silently moved draft; do not use
unsafe fault injection or personal data.

**2. AND-015 / editor save, history and gesture isolation (P1).**
*Setup:* two disposable graphs A and B with known blocks, plus a day with an
empty root block and a nested leaf/task block. *Actions:* on day/page A begin
typing, then quickly start or edit a block on day/page B before A's save
finishes; return to A and verify its draft/recovery was preserved and retry
uses the original ID. With keyboard closed, make an edit then use header
Undo/Redo while the same block remains focused; continue typing and verify
text/base expectations do not overwrite the redo/undo result. Repeat on a
regular page and verify its header history updates and is page-scoped. Switch
A → B → A and confirm A's Undo/Redo remains, B did not alter it, and ordinary
Back/reopen does not replay history after restart. In an empty leaf and the
last remaining root block, use Backspace/Delete and confirm nested/last-block
safety and focus fallback. Long-swipe a resting block physically right to
toggle Todo and left to mark Done in both LTR and RTL; drag a group with
descendants near an edge, cancel, and check no jump/detachment. *Expected:*
delayed/failed saves remain isolated to their day/page with recovery intact;
focused undo/redo reconciles revision then accepts input; history is
per-graph/per-page and not replayed after reopen; empty/last-block protections
and direction semantics hold; drag preview is stable without animation.
*Safety:* disposable fixture; do not induce failure by corrupting databases or
killing writes; stop on lost acknowledged text.

**3. AND-016 / drawer, Pages, search and Related Pages (P2).**
*Setup:* disposable graph with multiple pages, a nested linked block, a page
with backlinks and one without, and known Persian/English content. *Actions:*
open Menu with the header button and with a day-heading swipe in the reading
direction (mirrored in RTL); verify Menu, Journal, Pages, Habits, Time and
Settings/Appearance are reachable and block swipes/editing do not open the
drawer. Open Pages, tap a page row directly, return to Pages and search a
saved block phrase; open a result, verify the nested block is revealed and
highlighted, then Back restores the query/reading position. Open a regular
page and edit/link a block with the keyboard, then verify recovery/draft
behavior. Expand Related Pages with backlinks, confirm grouping/deduplication
and page/block opening; verify a page with no backlinks renders no Related
Pages heading/container. Repeat key checks in Persian RTL, dark theme and
Compact/Outline; check Quick Capture entry appears only when browsing earlier
days. *Expected:* destinations and state survive navigation; Settings remains
in the drawer; Pages rows open directly and search returns to results;
ordinary pages edit safely with recovery; Related Pages empty state is absent
and non-empty state opens/highlights correctly; text, controls and gestures
remain usable in RTL/compact/dark. *Safety:* disposable graph only; do not
change device settings; stop on data loss or accidental save.

### Android v17

**2026-12-19 — v16 feedback and retest scope.** Owner use of `5290531`
identified early Journal lag, hard-to-control flings and the interaction and
presentation issues mapped in the [roadmap](android/roadmap.md). This is not
a blanket result for AND-014–016. Preserve those procedures as v16 history;
retest affected paths below, replacing the fixed RTL swipe expectation. No
change to earlier partial durability results or outstanding instrumentation.

**Requested batch:** only AND-017–019, signed internal `feature/android-native`
debug APK (code 17, [source `a7dec61`](testing.md#android-v17) including its
documentation-only rebuild; record the exact delivered SHA and APK hash), same
authorized ARM64 phone and synthetic graphs as v16. Record model, Android/API,
keyboard, locale and per-ID results. Measure **v16 first** before updating.
Never uninstall, clear storage or downgrade. Stop on update rejection, lost
acknowledged content, cross-graph leakage or uncertain saves.

| ID / priority | Actions and expected results | Status |
| --- | --- | --- |
| AND-017 / P1 upgrade and data | Record v16 graphs, known blocks/IDs where exposed, draft, activity and habit. Update in place; verify after relaunch. Switch A/B/A from drawer, keep different languages/themes, shared calendar, guard unsaved work. From history capture to Today once, edit mixed-script text, save, undo/redo, search Pages, open/edit result, Back restores query; restart and verify persistence and isolation. | Awaiting feedback |
| AND-018 / P0 Journal | Follow [matched runs](android/performance.md). Compare first paint, immediate drag/fling and warmed use; also request Previous days immediately, reverse, then reveal >4 populated days. Expect one day per reveal, no lost request, skips, duplicate days, jumps or new stalls; verify sticky dates, summary/details and return to Today. | Partial feedback — early lag persists; measurements outstanding |
| AND-019 / P2 presentation and interaction | English and Persian: check Calendar/Filter/Today icons, compact mode, keyboard, stable indent/outdent on wrapped nested rows, Up/Down/First/Last with groups, invalid moves, overflow at large font and undo. Long right toggles Todo in LTR and marks Done in RTL; left reverses. Check aligned Tracked Time/Related Pages, empty hiding and link target. Jump Journal ↔ Time, Pages ↔ Habits and Back: direct mirrored slides, stable first-load placeholders, retry and no stale graph. | Partial feedback — geometry and keyboard issues; remaining checks unresolved |

**2026-12-19, v17 owner feedback after comparison with Logseq.** Journal
scrolling still falls short, particularly after startup. Block movement and
keyboard interruptions disrupt writing. This is qualitative evidence, not
attribution to a specific subsystem or failure of every subcase. Exact APK,
phone, OS, IME, timings and traces not reported. AND-017 unchanged; no new
batch requested. See [revised gates](android/roadmap.md#writing-first-sequence).

**2026-12-19 follow-up — AND-018 only, awaiting feedback.** Retain the
qualitative report above. Request [v17 control](android/performance.md#and-018-v17-control)
on the same physical phone, installed internal code 17 (`1dafecb` if confirmed),
disposable graph only. Record device/API, refresh rate, keyboard, fixture and
cold/warm frames, launch and native timings. Expect responsive scrolling and
first input, no skipped days or lost edits. Stop on save uncertainty. No
upgrade, reset, private content or new build requested.

**2026-12-19 earlier source update — superseded by the v18 batch below.**
Subsequent working-tree
source after `1dafecb` (not built, signed or installed in the development guest)
implements the AND-EDIT-01 unified block typography/geometry/task gutter and
AND-EDIT-02 blank-background exit/focus-transfer handling, plus a non-debuggable
profileable measurement build and internal CI profile APK. Validation was
pending at that stage: no Android compile, unit/instrumentation execution or
device check had run in the guest; `JournalBlockGeometryTest` was added for the
CI JVM suite and `JournalBlockEditorTest` gained structure-start assertions.
Status of AND-017–019 above is unchanged; no IDs were newly requested or
awaiting feedback then, and this note is not a test result. The v18 CI run and
requested batch below supersede its build/test status; earlier partial feedback
and AND-017–019 statuses remain unchanged.

### Android v18

**2026-12-19 — requested batch after v18 internal CI.** Source `f636c0e`
(`feature/android-native`, code 18) passed [internal CI run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155):
JVM suite, debug/profile/instrumentation compilation, signing certificate,
package, equal `versionCode` and alignment. **CI did not execute instrumentation
or run a device check.** Exact APK checksums, artifact IDs and failure/fix
history are in the [Android v18 automated evidence](testing.md#android-v18).
This batch is limited to the delivered signed internal debug/profile APKs from
that run; record the exact APK variant and SHA-256, phone model, Android/API,
keyboard, locale and per-ID evidence. Use the authorized ARM64 test phone and a
disposable synthetic graph. Do not uninstall, clear app data/storage or
downgrade; stop on update rejection, lost acknowledged content, cross-graph
leakage, uncertain saves or save-state errors. v17 partial findings and
AND-017–019 statuses are unchanged.

| ID / priority | Actions and expected results | Status |
| --- | --- | --- |
| AND-020 / P1 unified geometry, continuous editing and background tap | Open a synthetic Journal day with root, nested, wrapped and task blocks in Outline and Compact, English and Persian RTL. Enter/edit text with the real soft keyboard and a physical keyboard if available; type mixed Persian/Latin, move the caret, use Enter to add successive blocks, empty-block Backspace, undo/redo, indent/outdent, and tap blank background. Expect resting and editing text to share alignment/width/line height with no vertical/horizontal jump; cursor, selection, IME composition and following structure actions to keep the intended block focused and keyboard available; a blank-background tap to exit editing and clear focus; ordinary-page editing and drafts to stay isolated and preserved. *Safety:* disposable graph only; do not change device settings; stop on lost text, accidental save or uncertain acknowledgement. | Failed on v18 (partial coverage); retest required for corrected editor; no new APK requested |
| AND-021 / P2 task glyph and mirrored task swipes | On the same disposable data, tap a regular block's fixed-gutter task glyph and hold it; read status changes and block options in English/Persian and with TalkBack if enabled. Then make one long horizontal swipe right and left in LTR and RTL in Outline/Compact and try cancel/reverse. Expect tap to toggle Todo/Done without shifting text start or gesture width; hold opens block options; physical right toggles Todo and left marks Done, with nesting mirrored; regular-page and Journal background/scroll behavior stays unchanged and labels are readable at large font. *Safety:* disposable graph only; do not change accessibility settings or rely on color alone. | Not tested in owner feedback |
| AND-022 / P1 v18 upgrade/switch and matched cold/warm comparison | On the authorized device with the existing signed v17 debug control (`1dafecb`), verify its installed data, then update in place to the v18 debug APK with `adb install -r` (no uninstall/clear). Confirm synthetic graphs, block/page IDs, unsaved draft/recovery and saved content survive and the app relaunches; verify graph A/B/A isolation. Follow the [owner run checklist](android/performance.md#owner-run-checklist-minimal-involvement) for matched cold/warm captures: keep v17 debug as the separate control; compare v17 debug vs v18 debug for source changes, then replace v18 debug with v18 profile from the same run using `adb install -r` and compare those two v18 variants for build overhead. Expect no data loss across either `-r` install and reduced debug/JIT overhead in the v18 profile pair if the hypothesis holds; record launch/first-frame/first-gesture/frames and APK hashes, never infer improvement from build success. *Safety:* disposable synthetic graph and untracked traces only; never uninstall, clear storage, mix revisions/variants in a comparison or claim a win without matched captures. | Partial qualitative feedback; variant, upgrade/replacement and matched traces unverified |

**Owner feedback — tested `f636c0e`, code 18.** APK variant/hash, device/API,
keyboard, and locale were not supplied. These are qualitative manual results,
not a matched variant comparison or frame-time measurement.

| Area | Result | Observations |
| --- | --- | --- |
| Journal performance | Partial | Immediate scrolling after cold startup. |
| Journal performance | Passed | Cold versus warmed scrolling comparison; fast scrolling between previous days; opening additional days without noticeable lag. |
| Block geometry | Failed | Consistent single-line height; stable text position entering/leaving editing; stable height and alignment during indent/outdent. |
| Block geometry | Passed | Font size/weight across hierarchy levels; text position when converting to Todo; multiline rendering; multi-selection layout stability. |
| Focus and keyboard | Failed | Keyboard stays open when switching blocks; successive Enter creates blocks without keyboard flicker; indent/outdent preserves text position and layout. |
| Focus and keyboard | Passed | Tapping empty background exits editing; empty-block Backspace keeps the keyboard open. |
| Other paths | Not tested | Continuous Persian and English writing; Journal/ordinary-page parity; task glyph interactions; RTL/LTR swipes; drag-and-drop; undo/redo; graph-switching data safety. |

On a future approved build, retest the failed `AND-020` cases first. Repeat
empty Backspace and background exit because the handoff code touches their
shared editor, and check wrapped, selected, task and linked text because the
text/row contract changed. Exercise both editors with physical and real soft
input, including Persian composition, continuous Enter and rapid block changes;
check autosave, recovery, undo/redo and graph isolation before delivery.

### Android v19

**Requested — signed v19, `676f218`, code 19.** Use the Debug APK for the focused
writing checklist and the same-revision Profile APK for variant replacement or
matched profiling; see [downloads and hashes](testing.md#android-v19). Use an authorized ARM64 phone with
disposable graphs A and B. Record source SHA, APK variant/hash, model, Android/API,
locale and keyboard. Update in place with `adb install -r`; do not uninstall or
clear app data. Confirm saved and recovered synthetic content first. Stop on
update rejection, missing text/draft, uncertain acknowledgement or cross-graph
data. Record failures separately from untested cases; do not send private text.

| ID | Checklist | Status |
| --- | --- | --- |
| AND-023 / P1 geometry | **1.** Compare adjacent single-line root/nested rows at rest and while editing. **2.** Enter/leave editing on short, wrapped and multiline blocks; compare text position and bounds, including Todo and selected controls. **3.** Indent/outdent a visible block, including a root/child transition; expect no height or baseline jump for single-line text and no unnecessary viewport jump (final-width rewrap is allowed for long text). Cover Outline and Compact, English/Persian, Journal and ordinary pages. | Awaiting feedback |
| AND-024 / P1 keyboard | **4.** Use the real soft keyboard to perform 20 consecutive Enter inserts, typing a unique short marker after each; watch for flicker, duplicate or missed blocks and lost input. **5.** Make 20 direct transfers among editable blocks with the keyboard open; include a switch while Persian input is composing and verify the characters land in the intended block. **6.** Backspace an empty metadata-free leaf; expect neighbor focus and no keyboard dismissal. **7.** Tap empty background; expect intentional focus/IME dismissal and a retained edit. Repeat in Journal and an ordinary page (physical keys as a separate check if available). | Failed (step 6 empty-block Backspace keyboard continuity); direct block-to-block switching passed; remaining scope unreported — see feedback below |
| AND-025 / P1 data safety | **8.** Type unique synthetic markers in A and switch immediately; let autosave finish, reopen, and check exact text/order. Exercise draft recovery with a disposable interrupted/unacknowledged edit, then reopen and verify recovery without duplication. Undo/redo an insertion or indent, verify saved text and scope, and switch A→B→A; B must not show A's content/history. Verify both signed variants can replace each other in place without losing the fixture. | Awaiting feedback |

**Owner feedback — signed v19, `676f218`, code 19 (qualitative report;
recorded 2026-12-20).** The owner reported testing the v19 build. APK variant/hash,
device/API, locale, keyboard, exact test date and whether other checklist items
were exercised were not supplied. This is not a matched-variant comparison,
automated result or full-batch acceptance.

| Area | Result | Observations |
| --- | --- | --- |
| Direct block-to-block switching | Passed | Switching directly between editable blocks kept continuous editing/keyboard behavior. This covers only the direct-switch path reported by the owner; it does not establish all 20-transfer, Persian-composition or structural cases in step 5. |
| Empty-block Backspace keyboard continuity | Failed | Backspacing/removing an empty metadata-free block did not keep the keyboard continuously visible; the keyboard dismissed/reopened across the focus transfer. Neighbor focus, caret, drafts, autosave, undo/redo and data integrity for this path were not reported. |
| Other keyboard checks (steps 4, 7 and remaining scope) | Not reported | No result supplied; remain unverified. |
| Geometry and data safety | Not reported | `AND-023` and `AND-025` remain **Awaiting feedback**; owner feedback did not cover them. |

The `AND-024` failure keeps `AND-EDIT-02` open until all continuous-editing
criteria pass. The direct-switch path that passed must be preserved while the
separate source-field removal path used by empty-block Backspace is investigated
and corrected. No new APK was requested by this documentation update.

**Post-v19 local source (no APK):** The Backspace retirement path has changed.
`AND-024` requires retest on the next verified build, including the direct
switching path because it shares field ownership. The v19 findings above remain
historical results. No human retest has been requested yet. `AND-023` and
`AND-025` are not closed by this work.

Scheduled habits and seasonal date cards also have local changes. Native
checks remain unrequested until a verified build exists: graph-specific
toggle retention, scheduled-day selection across calendars and timezones,
and date-card contrast/layout at large text in both directions. Browser
screenshots are design evidence only.

`AND-PERF-02` is not accepted by this writing batch. Use the existing
[matched trace procedure](android/performance.md) if collecting cold/warm
evidence; record the exact variant for each run.

### Android v20 — post-v19 Journal

**Requested — signed v20, `480f9b1`, code 20.** Use the [verified same-source
Debug and Profile artifacts](testing.md#android-v20).
Use disposable graphs A and B on an ARM64 phone, upgrade in place from v19,
and record variant/hash, model, Android version, keyboard and locale. Do not
uninstall, clear app data or use personal graphs. Stop if saved text or drafts
are missing or appear in the wrong graph.

| Batch | Actions and expected results | Status |
| --- | --- | --- |
| AND-026 / editing and data safety | Repeat `AND-024` steps 4–7 in Journal and an ordinary page (real IME, including Persian composition). Backspace must focus the surviving block without hiding/reopening the IME; direct switches must preserve input and caret. A blank-background tap should dismiss intentionally. Verify autosave, draft recovery, Undo/Redo, graph isolation, and in-place Debug/Profile replacement as in `AND-025`. | Awaiting feedback |
| AND-027 / Journal workflow | Open Calendar, Filter and Journal Settings. Check Today in Calendar and date selection in Gregorian/Jalali. Exercise Show all, Tasks only, Open only, and the completed toggle with nested tasks, drafts and selection; hidden ancestors may provide read-only context but matches must keep depth/order. In both scroll modes swipe from empty and populated Today into older days; dates stay sticky, ordered and unique, with no Previous Days button. Toggle Related Pages, Tracked Time and Scheduled Habits independently, restart and switch A→B→A. Scheduled Habits should default off, omit empty sections, reflect the displayed civil date (including past/future and a timezone boundary), and link to Habits. | Awaiting feedback |
| AND-028 / presentation | In English/LTR and Persian/RTL, light/dark, Outline/Compact and large text, check shared date-card, root row, blank writing and optional-section insets; preserve child indentation. Only selected rows get a selection fill; search feedback is distinct. Empty rows stay writable without a persistent prompt; an editing prompt clears on typing or blur. Compare Spring, Summer, Autumn and Winter to the [proposal captures](../design/journal-prototype/SEASONAL_ARTWORK.md); confirm readable dates, RTL mirroring and the season change at calendar boundaries. Geometry remains separately open as in `AND-023`. | Awaiting feedback; artwork provisional |

Keep `AND-PERF-02` open until matched [cold/warm traces](android/performance.md)
are available on a provisioned phone. Packaging and host tests do not establish
IME, layout, performance or visual acceptance. The v20 results apply only to
signed v20 `480f9b1`; see the signed v21 checks below.

### Android v21 — Continuous scroll, Today+ and empty Journal

**Owner-reported Profile v21 results (recorded 2026-12-21).** Source
`5a16319993b27b230e4ee6c71bc5b420c2df3c40`, code 21. Internal CI run
[`50742781577`](https://github.com/azhidev/graphdesk/actions/runs/50742781577)
passed the JVM unit suite, debug/profile/instrumentation compilation and
signing/alignment validation; instrumentation was not executed. The private
[Profile artifact](https://github.com/azhidev/graphdesk/actions/runs/50742781577/artifacts/17413168332)
is `graphdesk-5a16319-profile.apk` (SHA-256
`4d7b8d43e02740f34576dcf1b985ffb5e32a2c33140da8da0baaa234ecfae0d7`,
package `org.graphdesk.android`, versionCode 21, signer certificate SHA-256
`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea`).
This supersedes the earlier unverified post-v20 working-tree note; its host
Rust validation history remains in [testing.md](testing.md#post-v20-android-working-tree).

The owner supplied qualitative Profile v21 observations. Device model,
Android/API version, locale, keyboard, APK variant/hash actually installed and
exact test date were not supplied; those fields remain unknown. These are
owner-reported results, not agent-executed tests or full-batch acceptance.

| Area | Result | Observations |
| --- | --- | --- |
| `AND-029` scroll-mode persistence | Passed | The selected scroll mode persisted after closing and relaunching the app. |
| `AND-029` live switching and Day-by-day | Failed (retest required) | On a fresh open the feed initially moved day by day; after the first transition, subsequent days scrolled continuously. Changing the setting in either direction had no noticeable effect. Persistence passing does not establish that the setting changes behavior; graph isolation and other subchecks were not reported and remain pending. The v21 failure history is preserved; the fix is now built as signed v22 and retest is requested below. |
| `AND-031` empty Journal first block | Failed | A newly created empty Journal first opened blank with no way to add a block. Expected visible/accessible Add button alongside an empty starter row (or equivalent inline affordance) that starts editing the first block for the displayed date; merely opening must not persist a blank block. Tracked as open bug `AND-JOURNAL-08`; the v21 failure history is preserved, the fix is now built as signed v22, and retest is requested below. |
| `AND-030` Today+ and Todo capture | Not reported | No v21 result supplied; remains **Not run** pending device validation. |

**Post-v21 fixes note (recorded 2026-12-22, now built as v22).**
[`AND-JOURNAL-08`](android/roadmap.md#and-journal-08--empty-journal-first-block-affordance-p1-implemented-in-v22-usable-bullet-follow-up-implemented-locally-in-batch-2a-device-validation-pending)
implements a visible localized Add block starter for loaded empty days and
defers first-block persistence until nonblank text is saved. For `AND-029`,
[`AND-JOURNAL-05`](android/roadmap.md#and-journal-05--compact-journal-settings-scroll-modes-and-section-visibility-p1)
wires live Day-by-day snapping and Continuous free scrolling in
`JournalHistoryScroll.kt`/`WorkspaceContent.kt`, with pure JVM snap-target
tests and Compose regressions for loaded days, tall days, live switching,
position preservation and reopen. The original working-tree validation was
local static review only (`git diff --check`, strings XML parsing, delimiter
checks; no local toolchain or device). Those changes are committed in v22 and
compiled, tested and signed by CI run
[`51024891700`](https://github.com/azhidev/graphdesk/actions/runs/51024891700)
at `9f867b5`; see [Android v22 build evidence](testing.md#android-v22). The
Profile v21 failures above apply to signed v21 `5a16319` (`AND-029` and
`AND-JOURNAL-08`), are preserved as history, and are not overwritten by the
v22 build. `AND-029` and `AND-031` are requested for retest under v22 below.

Use disposable graphs and stop on lost acknowledged text or cross-graph
leakage. The v21 findings do not close `AND-026`–`AND-028` from signed v20;
those remain scoped to signed v20 and are unchanged.

Make no request beyond the checks below until the scroll-mode fix and
empty-Journal fix are ready on a verified build. Both fixes are now in signed
v22 `9f867b5`; the v22 request below starts with `AND-029` and `AND-031`.

### Android v22 — Journal day snapping and empty-day start

**Requested — signed Profile v22, `9f867b5`, code 22.** Use the
[verified Profile artifact](testing.md#android-v22)
(`graphdesk-9f867b5-profile.apk`, SHA-256
`1a251485d592ec98037743455533d29742762dd9202adb1301f5893f67aa22ad`, package
`org.graphdesk.android`, signer certificate SHA-256
`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea`). Update
in place from signed v21 on the authorized ARM64 phone with `adb install -r`
(no uninstall or clear data); confirm existing graphs, Journal content and
drafts survive the upgrade. Use disposable graphs for new checks and record
variant/hash, phone model, Android version, keyboard and locale. *Safety:*
disposable synthetic graphs only; stop on data loss, cross-graph leakage, a
persisted blank block or unexpected duplicate.

| Batch | Actions and expected results | Status |
| --- | --- | --- |
| AND-029 / Journal scroll mode round-trip | In a disposable graph, open Journal Settings and toggle Day-by-day ↔ Continuous in both directions. Verify the selected row follows each choice and that switching either way takes effect immediately without an app restart. **Day-by-day must consistently respect each day boundary across successive already-loaded days, not just during the first swipe or history loading**; **Continuous must scroll freely across day boundaries**. Both modes must keep the same minimum viewport-height day layout for short days while longer days grow naturally, and preserve reading position and drafts. Swipe from empty and populated Today into older days in each mode. Close/relaunch and switch A → B → A: each graph retains its own scroll mode, and changing B does not change A. | Awaiting feedback — requested on signed Profile v22 `9f867b5` (code 22); v21 failure history above preserved |
| AND-031 / Empty Journal first block | Start in a newly created disposable graph with an empty Journal. Open Journal and confirm an empty starter row with a visible, accessible Add button alongside it (or equivalent inline affordance). Confirm merely opening the empty Journal does not save a blank block. Activate Add/starter and confirm editing begins on the first block for the displayed date; type text, save, close/reopen and confirm exactly one saved block with the text and no blank block from initial open. Check English/Persian RTL, large text and TalkBack if enabled. *Safety:* disposable graph only; stop on a persisted blank block, lost text or unexpected duplicate. | Awaiting feedback — requested on signed Profile v22 `9f867b5` (code 22); v21 failure history above preserved |

`AND-030` remains **Not run** and is not part of this requested batch. The v21
findings do not close `AND-026`–`AND-028` from signed v20; those remain scoped
to signed v20 and are unchanged.

### v23 preparation — Journal Enter fixes

**Owner-reported post-v22 Journal Enter failures (recorded 2026-12-22).** After
signed v22, the owner reported three Journal Enter issues. Device model,
Android version, locale, keyboard, APK variant/hash actually installed and
exact test date were not supplied; those fields remain unknown. These are
owner-reported results, not agent-executed tests or acceptance of a verified
build. They are tracked as `AND-JOURNAL-09` in the
[roadmap](android/roadmap.md#and-journal-09--journal-enter-block-creation-split-and-insert-before-p1-local-implementation-validation-pending).

| Area | Result | Observations |
| --- | --- | --- |
| Enter in first block of a newly opened empty Journal | Failed | Pressing Enter did not create and focus the next block. Persistence timing and any error state were not reported. |
| Rapid Enter/block creation | Failed | Rapid Enter/block creation could crash, duplicate blocks or lose text. Exact crash log, device and reproduction sequence were not supplied. |
| Enter at collapsed offset 0 of a non-empty block | Failed | Expected a new empty block before the original with focus in it; behavior was reported as not inserting before/incorrect. Hierarchy/metadata preservation and selection split were not separately reported. |

**Prepared on v23 source (`versionCode` 23; `db19943` with test follow-ups
`5af02de`/`badd7d7` on `feature/android-native`; no signed v23 CI artifact is
recorded).** The fixes cover deferred first-block creation before applying Enter,
synchronous Enter/structure guards and outline reconciliation for rapid input,
native `InsertBefore` plus UTF-16 `split_journal_block`, and safe focus
handoffs; see
[`AND-JOURNAL-09`](android/roadmap.md#and-journal-09--journal-enter-block-creation-split-and-insert-before-p1-local-implementation-validation-pending).
Rust core/FFI tests passed locally on 2026-12-22 (`graph-core` 146, `graph-ffi`
47, including the new InsertBefore/split tests) and `git diff --check` passed.
Android Kotlin/Compose/instrumentation tests were not compiled or executed
locally (no JDK/Gradle/Android SDK/NDK or device); the existing Android
internal-test CI workflow job `build` is required to compile, test, sign and
validate v23 after approval, and no v23 APK has been built yet. The same v23
preparation commit also contains separate post-v22 scroll/header stabilization
changes (section below). The signed v22 `AND-029`/`AND-031` **Awaiting
feedback** status and v21 failure history above are preserved unchanged and
remain scoped to signed v22.

**Not requested yet — no verified build.** The checks below are **Not run** and
are not an active request until a build is compiled, signed and verified.
*Safety:* disposable synthetic graphs only; stop on data loss, cross-graph
leakage, a persisted blank block or unexpected duplicate.

| ID / priority | Actions and expected results | Status |
| --- | --- | --- |
| AND-032 / P1 empty-Journal first-block Enter | In a newly created disposable empty graph, open Journal and start the first block. Type text then press Enter; expect a next block to be created and focused while the first block keeps its text and persists once without duplicates. **For the revised v24 behavior (`AND-038`), repeat by pressing Enter on the blank initial block: the current empty block must materialize/remain and exactly one new empty focused sibling must be added with no duplicates; merely opening still persists nothing, and whitespace-only input still creates/structures nothing.** Verify English/LTR and Persian/RTL. *(Historical v23 expectation: blank/whitespace input + Enter persisted no blank block and did not crash; that expectation is superseded for the blank initial block by v24 `AND-038`.)* | Not run — no signed v23 APK; signed v24 Profile APK (`versionCode` 24) built and CI-validated, manual v24 check (`AND-038`) pending |
| AND-033 / P1 rapid Enter and data safety | In a disposable graph with a short known block, press Enter repeatedly in quick succession (including on the soft keyboard) and type unique short markers in successive blocks. Watch for crashes, duplicate blocks, skipped blocks or lost/reordered text; let autosave settle, close/reopen and confirm exact content/order. Exercise Undo/Redo and switch graphs to confirm isolation. Verify on LTR and RTL if available. | Not run — v23 preparation (`versionCode` 23) not built/verified; no v23 APK |
| AND-034 / P1 offset-0 insert-before | In a non-empty block with collapsed caret at the very start (offset 0), press Enter. Expect a new empty focused block immediately before the original; original text, indentation/children and any saved metadata remain unchanged, and typing in the new block saves correctly. Also verify Enter mid-text/end and with a selection still splits normally, and check LTR and RTL caret/focus placement. | Not run — v23 preparation (`versionCode` 23) not built/verified; no v23 APK |

`AND-030` remains **Not run** and is unrelated. No new request modifies the
v22 `AND-029`/`AND-031` requests above.

### v23 preparation — scroll and header stabilization

**Scope (prepared in local v23 commit `versionCode` 23, recorded 2026-12-22,
not built).** The commit also changes Journal scrolling and header reveal:
Day-by-day consumes the full release velocity so each short day moves exactly
one adjacent day per deliberate gesture without flings skipping days, tall days
scroll naturally and advance only at boundaries; Continuous keeps free native
fling without snaps or delayed corrective jumps; live Day-by-day ↔ Continuous
switches take effect immediately while preserving the visible day/reading
position; history appends and graph-scoped persistence remain intact.
Calendar, Filter and Journal Settings start hidden for every anchor including
past dates, stay hidden while browsing history, and reveal only after a
separate downward pull that both starts and ends at position 0 (return
gestures, continued drag or fling momentum ending at top stay hidden);
scrolling away hides them; transitions occur at gesture boundaries without
mid-gesture list geometry changes in either mode. Rust core/FFI tests passed
locally on 2026-12-22 (`graph-core` 146, `graph-ffi` 47) and `git diff --check`
passed; Android Kotlin/Compose/instrumentation tests were not compiled or
executed locally (no JDK/Gradle/Android SDK/NDK or device), so the Android CI
job identified above is required and no v23 APK exists yet; see
[testing.md](testing.md#v23-preparation--post-v22-android-changes). The v22
`AND-029`/`AND-031` request and v21 failure history above are preserved as
history; this commit adds no active request.

**Owner-reported v23 result (recorded 2026-12-23):** On a v23 build (source
commit, APK variant/hash, device model, Android version, keyboard, locale and
test date were not supplied; remain unknown), the owner reported **`AND-035`
passed** (two-gesture header reveal in Day-by-day and Continuous, controls
hidden initially/while browsing, separate downward pull reveals, hide on scroll
away). This is owner-reported, not agent-executed, and applies **only to
`AND-035` on v23**; it does not validate v24 or any other check. `AND-036` and
`AND-032`–`AND-034` remain **Not run**. The prior pre-feedback status of
`AND-035` was Not run because no verified v23 artifact was recorded; that
history is preserved here.

**Not requested yet — no verified v23 build for remaining checks.** The checks
below except the owner-reported `AND-035` result are **Not run** and are not an
active request until a build is compiled, signed and verified.
*Safety:* disposable synthetic graphs only; stop on data loss, cross-graph
leakage or unexpected duplicate/skipped days.

| ID / priority | Actions and expected results | Status |
| --- | --- | --- |
| AND-035 / P1 two-gesture header reveal | On disposable graphs, open Journal in both Day-by-day and Continuous. Confirm Calendar, Filter and Journal Settings are hidden initially and while browsing history, including after choosing a past date via Calendar. Scroll away and return toward Today/top in one gesture (also try continued dragging and a fling whose momentum ends at top): position 0/Today is reached but all three controls stay hidden. Then perform a separate downward pull starting while already at position 0: all three controls reveal smoothly without mid-gesture content/list geometry jumps and each opens correctly. Scroll away and confirm they hide; repeat both directions and both modes. | Passed — owner-reported on v23 (source/APK hash/device/locale/date unknown); prior Not run status preserved above. v24 `AND-041` is a separate check |
| AND-036 / P1 Day-by-day/Continuous scroll stabilization | In a disposable graph with short days, a long day and older history, verify Day-by-day moves exactly one adjacent day per deliberate gesture in both directions; repeated fast swipes and reversals never skip days or fling back; the long day scrolls naturally and advances only at its boundary. Switch live Day-by-day ↔ Continuous both ways: each change takes effect immediately and preserves the visible day/reading position and drafts; Continuous scrolls freely with native momentum and no snap or delayed jump; appended history keeps text/order without duplicates or jumps. Repeat after close/reopen and A → B → A graph switch to confirm graph-scoped persistence. | Not run — v23 preparation (`versionCode` 23) not built/verified in recorded CI; no v23 APK evidence; owner reported only `AND-035` |

### v24 preparation — Journal scroll, blank Enter, IME, Today+ and first-swipe tools

**Scope (v24 commits `02a2517`, `b3627d1` plus CI fixes `e1d9a7c`,
`e123c16` on top of v23 branch commit `badd7d7`, recorded 2026-12-23;
`versionCode` 24).** Full CI
[run `51383413273`](https://github.com/azhidev/graphdesk/actions/runs/51383413273)
at `e123c16` **succeeded** and produced signed Profile
`graphdesk-e123c16-profile.apk` (APK SHA-256
`cf79cee35de15e89bcef639e8bae185b87d65a0000e2e3e15c0d5ebfd85579d1`; package
`org.graphdesk.android`, `versionCode` 24, pinned certificate verified). The
five post-v23 owner-reported issues below are tracked separately from the
owner-confirmed v23 `AND-035` pass and the pending v22 `AND-029`/`AND-031`
request. CI compiled/ran the Android JVM suite and compiled instrumentation
without executing it; no manual v24 check has been run or requested.

| Issue | Result / scope | Observations |
| --- | --- | --- |
| Sustained-scroll crash | Not reproduced / no trace supplied | No device crash log, tombstone, reproduction sequence, build/hash or environment was supplied, and source review found no confirmed crash site. Added sustained-scroll regression coverage in both Day-by-day and Continuous; cannot record a crash fix without evidence. |
| Blank empty-Journal Enter | Source fix in v24 commit | Explicit Enter on the empty starter block materializes/retains that empty block and inserts exactly one focused empty sibling; opening persists no block; whitespace-only remains a no-op; failures remain retryable without duplicates. |
| IME continuity across Enter/split/insert-before/switches | Source fix in v24 commit | Transfer pinning and non-readOnly handoff keep the soft keyboard/input session active while controller locks reject stale/locked writes; Backspace, Persian RTL and rapid-input behavior retained. |
| Animated Today+ return | Source fix in v24 commit | Short Today+ tap animates today's Journal to position 0 with tools hidden; a new user gesture cancels the animation without anchor change; long-press Todo capture unchanged. |
| First swipe with visible tools | Source fix in v24 commit | At Today position 0 with tools visible, the first separate swipe toward history hides all three tools only, consumes the full gesture/fling and keeps position 0; the next separate swipe navigates. Hides at gesture end to avoid mid-gesture geometry jumps. Adds to, and does not replace, the v23 owner-confirmed `AND-035` pass. |

Pre-push local Rust tests on 2026-12-23 passed (`graph-core` 146,
`graph-ffi` 48) and `git diff --check` passed; Android
Kotlin/Compose/instrumentation execution was not available on this guest. Full
CI run `51383413273` then passed the Android JVM suite, compiled
Kotlin/Profile/instrumentation APKs, and signed/validated the Profile v24 APK
above; see [automated evidence](testing.md#v24-preparation--post-v23-journal-reliability-enter-ime-today-and-tools).
No manual v24 check is claimed.

**Not requested yet — signed v24 build verified in CI, no manual v24 batch
requested.** The checks below are **Not run** and are not an active request
until selected for a device batch. *Safety:* disposable synthetic graphs only;
stop on data loss, cross-graph leakage, unexpected duplicate/skipped days, a
persisted blank block or a keyboard dismissal.

| ID / priority | Actions and expected results | Status |
| --- | --- | --- |
| AND-037 / P0 sustained Journal scrolling stability and crash check | On a disposable graph with several short days, a long day with many notes and older history, scroll repeatedly both directions in Day-by-day and Continuous, including fast repeated/reversed swipes and prefetching older days. Watch for crashes, duplicate/skipped/out-of-order days, lost text or jank; return to Today/top. Confirm no crash and stable unique day order; record the installed build/hash and environment if a crash occurs. | Not run — signed v24 Profile APK built and validated in CI; no v24 manual run; no crash trace was available and the crash is not reproduced locally |
| AND-038 / P1 blank empty-Journal Enter materialization | In a newly created empty graph open Journal; confirm no block is persisted merely by opening. Tap Add/start first block and press Enter while it is still blank. Expect the current empty block to be materialized/retained and exactly one new empty sibling to be inserted after it and focused, with no duplicate blocks; type in the sibling and confirm both blocks persist correctly. Verify whitespace-only Enter remains a no-op, repeat rapid Enter, Undo/Redo, close/reopen and LTR/Persian RTL. | Not run — signed v24 Profile APK (`versionCode` 24) built and CI-validated; manual device check pending |
| AND-039 / P1 IME continuity through Enter, split, insert-before and block switches | With a real software IME enabled on a disposable graph in Journal and an ordinary page, edit a block, press Enter to split, tap between blocks, press Enter at offset 0 to insert before, and trigger empty-block Backspace/removal. Expect the keyboard stays continuously visible (no dismiss/reopen), exactly one focused field, caret/selection and text preserved, stale callbacks rejected, no duplicates/lost text; check Persian RTL and rapid input. | Not run — signed v24 Profile APK (`versionCode` 24) built and CI-validated; manual device check pending |
| AND-040 / P1 animated Today+ return and gesture cancellation | From a scrolled reading position or older selected date, short-press Today+. Expect a smooth scroll to Today's Journal position 0 with Calendar/Filter/Settings hidden, no new page or capture, and no jump. Repeat and interrupt the animation with a new touch/swipe; expect the return to cancel safely and the reader to remain in control. Long-press Today+ must still open focused Todo Quick Capture for today without moving the reading position. Both modes. | Not run — signed v24 Profile APK (`versionCode` 24) built and CI-validated; manual device check pending |
| AND-041 / P1 first-swipe tools hide-only at Today position 0 | Reveal Calendar, Filter and Journal Settings with the v23 separate pull-down at Today position 0. Then make one separate swipe toward history: expect only all three tools to hide, the whole gesture/fling to be consumed and the list to remain at position 0; a second separate swipe must navigate/scroll into history. Repeat in Day-by-day and Continuous, including on a long day, scrolling away and back; confirm no mid-gesture layout jump and long-day scrolling remains normal. Keep v23 `AND-035` pass separate. | Not run — signed v24 Profile APK (`versionCode` 24) built and CI-validated; manual device check pending |

`AND-030` remains **Not run** and unrelated. The signed v22 `AND-029`/`AND-031`
**Awaiting feedback** request, the v23 owner-reported `AND-035` pass, and all
older evidence remain unchanged and scoped to their own builds.

### v25 preparation — CI-validated signed Profile APK for Batch 1–4 (manual checks not run)

**2026-12-26, `feature/android-native`: source
`12d5a9931cbda094ee23014cee2f7fd70b58731b` (`versionCode` 25 after bump
`7102ce6` and CI fixes `1404482`–`12d5a99`).** Full CI [run
`51956135731`](https://github.com/azhidev/graphdesk/actions/runs/51956135731)
completed **success** in `full` mode and produced signed Profile
`graphdesk-12d5a99-profile.apk` (artifact ID `17915456847`, APK SHA-256
`4e858cf667d3e6df9c840f54ad76511f00655106178c6421d84dbb7454ca4d75`)
and Debug `graphdesk-12d5a99-debug.apk` (artifact ID `17915627073`, APK
SHA-256 `7d744eb53adc3483d2a77e035209de2ad788e343c11f988b15f0fec94a7b3361`).
Both APKs were verified for package `org.graphdesk.android`, `versionCode` 25,
`versionName` `0.1.0`, APK Signature Scheme v2/v3 certificate SHA-256
`6174e3478da9400e453ca567fa2995a965731ac846504ae590f29041083af2ea` (same
pinned signer as v24) and ZIP alignment/integrity; Profile is non-debuggable.
Full CI passed the JVM unit suite (`:app:testDebugUnitTest`), compiled app,
Profile and instrumentation Kotlin; instrumentation was compiled but not
executed. Detail and artifact ZIP hashes are in
[testing evidence](testing.md#v25-preparation--batch-14-full-ci-build-artifact-verification-and-signed-profile-apk).

This signed v25 Profile APK contains Batch 1 (`c088a21`), Batch 2A
(`21e840d`), Batch 2B (`cff8383`), Batch 3 (`d431578`), pre-v25 (`faef51f`) and
Batch 4 (`5312326`) plus the versionCode bump and compile/test fixes. Same
application ID and signer with `versionCode` 25 over 24 is intended for an
upgrade over the installed v24 APK with graph data retained; do not uninstall.
**No device/manual test was run in this preparation.** All Batch 1–4 checks
(`AND-042`–`AND-045`, `AND-046`–`AND-048`, `AND-049`–`AND-052`,
`AND-053`–`AND-057`, `AND-058`–`AND-062`) remain **Not run** and no manual batch
is requested here. The tables below keep their original check scopes with the
build-availability notes updated to this signed v25 Profile APK.

### Post-v24 preparation — Batch 1 Journal UI/interaction polish

**Scope (committed as `c088a21` on `e123c16`, recorded 2026-12-24; earlier
working-tree local validation recorded 2026-12-23; `versionCode` remains 24;
commit local/not pushed; no Android compile/JVM/instrumentation/device validation
and no new CI run or APK for `c088a21`).**
Source changes implement `AND-SELECT-02` (remove drag drop-target row fill;
keep selection highlight, drop-line overlay and reorder), `AND-GESTURE-02`
(actionable-only swipe haptics), `AND-PAGES-03` (Related Pages newest-first from
existing metadata without schema change) and `AND-JOURNAL-10` (keyboard toolbar
icons and compact action-option controls); see the
[roadmap](android/roadmap.md#and-select-02--remove-drag-drop-target-row-highlight-p1-implemented-in-c088a21-android-validation-pending).
Rust host tests passed locally on 2026-12-23 (`graph-core` 147/147, `graph-ffi`
51/51) and `git diff --check` passed. Android Kotlin/Compose compilation, JVM
unit tests, instrumentation and device checks were **not run** on this guest;
the prior v24 Full CI run `51383413273` validates `e123c16` only, not
`c088a21`. Remaining follow-ups recorded in the roadmap that were planned/not
implemented at that time were `AND-JOURNAL-11` (tall-day scroll to bottom before
transition including keyboard open), `AND-JOURNAL-02` Continuous speed
reduction, `AND-GESTURE-03` writing-mode swipes, `AND-DESIGN-02`
compact-control/Settings review and `AND-PAGES-04`–`AND-PAGES-07` Pages
follow-ups (with `AND-SELECT-03` Select blocks/Copy also added in the roadmap
later); `AND-EDIT-04` (empty TODO Backspace safe delete/focus/keyboard),
`AND-EDIT-05` toolbar/undo-redo icon flicker and the `AND-JOURNAL-08`
usable-bullet follow-up were subsequently implemented locally in Batch 2A
(pending Android/device validation), `AND-JOURNAL-11`, the
`AND-JOURNAL-02` Continuous follow-up, `AND-GESTURE-03` and `AND-SELECT-03`
were subsequently implemented locally in Batch 2B (recorded below; pending
Android/device validation), and `AND-DESIGN-02` with `AND-PAGES-04`–`AND-PAGES-07`
were subsequently implemented locally in Batch 3 (recorded below; pending
Android/device validation). `AND-NAV-05` is reconciled into deferred
`SYNC-01` (no merge/migration now), and the deferred crash investigation
(`AND-JOURNAL-02`/`AND-037`, crash not reproduced) remains unresolved and is
not investigated or marked fixed.

**V25 build update:** the signed Profile v25 APK (`versionCode` 25, source
`12d5a99`) built and validated in Full CI run `51956135731` contains these
changes. **Not requested yet — the checks below remain Not run and are not an
active request.** *Safety:* disposable synthetic graphs only; stop on data
loss, cross-graph leakage, unexpected duplicate/skipped days or a persisted
blank block.

| ID / priority | Actions and expected results | Status |
| --- | --- | --- |
| AND-042 / P1 drag drop-target row highlight removal | On a disposable graph with selectable root/nested blocks, hold and drag selected blocks across other rows and depths in LTR/RTL and light/dark. Expect no colored destination-row fill behind the target; dragged selection highlight remains, the drop-line/insertion indicator matches placement, and released block order/ancestry and undo/redo are correct. | Not run — v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 1 changes; JVM suite passed and instrumentation compiled there; manual device check not run |
| AND-043 / P1 actionable swipe haptic feedback | On a device with haptics enabled, swipe to indent/outdent where valid and invalid, and long-swipe TODO/Done to a changing or unchanged status, in LTR and RTL. Expect one subtle haptic when a swipe becomes actionable, none on ordinary scroll/cancel or invalid/no-op swipes, no per-frame buzz, and proper re-arm after retracting/repeating. | Not run — v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 1 changes; JVM suite passed and instrumentation compiled there; manual device/haptic check not run |
| AND-044 / P1 Related Pages newest-first ordering | On disposable pages/journals with backlinks, verify ordinary pages sort before journals and by newest stored update/creation time (equal/missing metadata falls back deterministically), journals sort by canonical date newest first, and duplicate grouping, lazy loading and navigation/highlight still work in LTR/RTL. | Not run — local Rust tests passed (147/51); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 1 changes and passed Full CI JVM/compile checks; manual device check not run |
| AND-045 / P1 keyboard toolbar icons and action-option polish | With the keyboard open on a focused block, check distinct Today/Yesterday/Tomorrow icons, keyboard-icon customization trigger and compact action-option rows (accessible 48 dp toggles, action/move icons, drag handle, ellipsized labels). Reorder/hide/show actions, reopen, check Persian RTL and light/dark themes, and confirm existing order/visibility and focused IME continuity. | Not run — v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 1 changes; JVM suite passed and instrumentation compiled there; manual device/IME check not run |

### Post-v24 preparation — Batch 2A TODO removal, toolbar stability and empty-day bullet

**Scope (local commit on top of `a66947a`, recorded 2026-12-24; `versionCode`
remains 24; commit local/not pushed; no verified Android build and no new CI
run or APK for Batch 2A).** Source changes implement `AND-EDIT-04` (empty TODO
Backspace: shared core removes a multi-block empty metadata-free TODO leaf and
converts a sole empty TODO back to a plain empty bullet in place retaining ID/
focus/history with undo restoring task status; Android eligibility and sole-
block transfer guards updated), `AND-EDIT-05` (keyboard toolbar no longer
remounts across block changes, active-block fallback resolution, committed-
history enabled flags for top Undo/Redo with busy guard retained, toolbar test
tag) and the `AND-JOURNAL-08` usable-bullet follow-up (synthetic normal-looking
empty bullet row on an empty Journal day; tap opens keyboard/deferred first
block; no blank page/block persisted until meaningful input; legacy non-first-
block ready rows unchanged); see the [roadmap](android/roadmap.md#and-edit-04--empty-todo-backspace-safe-delete-with-focus-and-keyboard-retention-p1-implemented-locally-in-batch-2a-androiddevice-validation-pending).
Local Rust host tests passed on 2026-12-24 (`graph-core` 148/148, `graph-ffi`
51/51) and `git diff --check` passed; `cargo fmt --check` could not run because
`cargo-fmt`/`rustfmt` is not installed for the 1.99.1 toolchain here. Android
Kotlin/Compose compilation, JVM unit tests, instrumentation and device checks
were **not run** on this guest; the prior v24 Full CI run `51383413273`
validates `e123c16` only, not `c088a21` or Batch 2A. Remaining roadmap
follow-ups at that time (`AND-JOURNAL-11`, `AND-JOURNAL-02` Continuous speed
reduction, `AND-GESTURE-03`, `AND-DESIGN-02`, `AND-PAGES-04`–`AND-PAGES-07`,
with `AND-SELECT-03` added later) were planned/not implemented then;
`AND-JOURNAL-11`, the `AND-JOURNAL-02` Continuous follow-up, `AND-GESTURE-03`
and `AND-SELECT-03` were subsequently implemented locally in Batch 2B (recorded
below; pending Android/device validation), and `AND-DESIGN-02` with
`AND-PAGES-04`–`AND-PAGES-07` were subsequently implemented locally in Batch 3
(recorded below; pending Android/device validation). `AND-NAV-05`
remains reconciled into deferred `SYNC-01`, and the deferred crash
investigation (`AND-JOURNAL-02`/`AND-037`, crash not reproduced) remains
unresolved.

**V25 build update:** the signed Profile v25 APK (`versionCode` 25, source
`12d5a99`) built and validated in Full CI run `51956135731` contains these
changes. **Not requested yet — the checks below remain Not run and are not an
active request.** *Safety:* disposable synthetic graphs only; stop on data
loss, cross-graph leakage, unexpected duplicate/skipped blocks or a persisted
blank page/block.

| ID / priority | Actions and expected results | Status |
| --- | --- | --- |
| AND-046 / P1 empty TODO Backspace safe delete/focus/keyboard | On a disposable graph in Journal and an ordinary page, create a TODO with siblings in LTR and Persian RTL, tap it, clear its text and press Backspace once. Expect only that empty TODO deleted without first clearing task status or touching neighbours; focus lands on a deterministic adjacent editable block, the soft keyboard/IME stays continuously visible with caret ready, and undo restores original block ID/task status (redo reapplies) with no duplicate/orphan/ghost row; repeat rapid Backspace/typing. Verify guarded cases (non-empty, Done/other status, children, priority/links/inline metadata, pending/conflict/handoff) are not silently deleted, and a sole empty TODO in a day/page converts in place to a plain empty bullet with same ID/focus and keyboard open; undo restores TODO status. | Not run — local Batch 2A Rust tests passed (`graph-core` 148/148, `graph-ffi` 51/51); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 2A; manual device/IME check not run |
| AND-047 / P2 keyboard toolbar and undo/redo flicker | With the keyboard open while editing blocks in Journal and an ordinary page, create and delete blocks via Enter/Backspace, then trigger undo/redo. Expect the keyboard action row to stay mounted with
stable icon identity/order/position/height and no flash, jump, disappearance or
reappearance; top Undo/Redo buttons remain visible and only update enabled
state on committed history; no keyboard/focus dismissal; toolbar customization, order/visibility, compact 48 dp controls, RTL/Persian, light/dark and large text remain intact. Also check rapid retries and failed/conflicted saves. | Not run — local Batch 2A Rust tests passed (`graph-core` 148/148, `graph-ffi` 51/51); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 2A; JVM suite passed and instrumentation compiled there; manual device check not run |
| AND-048 / P1 empty-day durable first bullet | On a newly created empty graph or zero-block Journal day, open/browse the empty day in LTR and Persian RTL. Expect an immediately visible normal-looking empty bullet row (not only a label or hidden tap area); tapping the bullet/text opens the keyboard and a focused editable first block. Merely opening, browsing, or tapping without meaningful input persists no page or blank block; first nonblank input persists once, and leaving without writing leaves no empty data; rapid/blank Enter retains the v24 materialize-plus-one-focused-sibling behavior without duplicates. Check drafts/recovery, navigation, both scroll modes, large text/TalkBack and 48 dp targets. | Not run — local Batch 2A Rust tests passed (`graph-core` 148/148, `graph-ffi` 51/51); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 2A; manual device check not run |

### Owner checklist reconciliation — recorded 2026-12-24

The owner checked off six items in a checklist: normal/Day-by-day mode
switching, first-top-scroll header reveal, empty ordinary-block Backspace,
completed-task filter, related blocks on pages, and refactoring. Exact source
commit/build, APK variant/hash, device model, Android version, locale/keyboard
and test date were not supplied and remain unknown. This is a dated **owner
checklist observation only**; it is not agent-executed or device-verified here,
not a requested manual batch, not formal `Passed`, and not blanket device
acceptance. Existing historical passes, failures, pending/awaiting-feedback
statuses and validation boundaries remain unchanged and authoritative.

| Checklist item | Existing entry / scope | Status / boundary |
| --- | --- | --- |
| Normal / Day-by-day mode switching | `AND-JOURNAL-05` (`AND-029`, `AND-036`), `AND-JOURNAL-02` scroll behavior | Checklist observation with unknown build/environment/date. Preserves v21 live-switch failure, v22 `AND-029` **Awaiting feedback**, v23 `AND-036` **Not run**, v24 `AND-037` **Not run**; none is upgraded to Passed or closed. |
| First-top-scroll header reveal | `AND-JOURNAL-01` / `AND-JOURNAL-05` (`AND-035`; `AND-041` separate) | Preserves the v23 owner-reported `AND-035` two-gesture pass as its own scoped result (metadata unknown); the new checklist has unknown build/scope and does not validate v24 `AND-041` or other scenarios. |
| Empty ordinary-block Backspace | `AND-EDIT-02` (empty-block removal/focus/IME; `AND-009` context) and `AND-EDIT-04` (empty TODO; local Batch 2A implementation, pending validation) | Observation does not overwrite the v19 Backspace failure or prove v24 IME continuity (`AND-039` **Not run**); empty-TODO Backspace remains unaccepted (`AND-046` **Not run**) pending a verified build and device check. |
| Completed-task filter | `AND-JOURNAL-04` (`AND-027`; menu integrated via `AND-JOURNAL-01`) | Observation with unknown build/environment/date; `AND-027` and hidden-parent/selection/draft/IME/device checks remain Not run/not closed. |
| Related blocks on pages | `AND-PAGES-01` / `AND-PAGES-02` / `AND-PAGES-03`, manual `AND-011` | Does not upgrade `AND-011` **Not run**, validate newest-first ordering (`AND-044` **Not run**) or satisfy nested-child follow-up `AND-PAGES-04` (implemented locally in Batch 3; manual `AND-053` **Not run**). |
| Refactoring | No standalone ID; shared implementation-maintenance work is scoped within active entries (`AND-EDIT-02`, `AND-PAGES-02`, `AND-JOURNAL-10`, etc.) | Checklist lacks scope/diff/build/acceptance evidence; no duplicate refactor task or architecture-complete claim is created. |

No Batch 1 (`c088a21`), Batch 2A, Batch 2B, Batch 3 or v24 manual check is
claimed by this checklist; `AND-042`–`AND-045` remain **Not run** above,
`AND-046`–`AND-048` remain **Not run** in the
[Batch 2A registry](#post-v24-preparation--batch-2a-todo-removal-toolbar-stability-and-empty-day-bullet),
`AND-049`–`AND-052` remain **Not run** in the
[Batch 2B registry](#post-v24-preparation--batch-2b-tall-day-scroll-continuous-speed-editing-swipes-and-select-blocks-copy),
`AND-053`–`AND-057` remain **Not run** in the
[Batch 3 registry](#post-v24-preparation--batch-3-pages-references-and-compact-ui),
`AND-037`–`AND-041` remain **Not run** in the [v24 registry](#v24-preparation--journal-scroll-blank-enter-ime-today-and-first-swipe-tools),
and `AND-029`/`AND-031` remain **Awaiting feedback** for signed v22. The
roadmap's [owner checklist reconciliation](android/roadmap.md#owner-checklist-reconciliation-recorded-2026-12-24)
maps the same six items to existing entries. `AND-NAV-05` is reconciled into
deferred `SYNC-01` (no merge/migration now), and the delayed Journal scrolling
crash remains unresolved/not reproduced under `AND-JOURNAL-02`/`AND-037`.

### Post-v24 preparation — Batch 2B tall-day scroll, Continuous speed, editing swipes and Select blocks Copy

**Scope (local commit on top of `21e840d`, recorded 2026-12-25; `versionCode`
remains 24; commit local/not pushed; no verified Android build and no new CI
run or APK for Batch 2B).** Source changes implement `AND-JOURNAL-11` (tall-day
Day-by-day reaches same-day bottom before transition including live IME
viewport; continued drag/fling clamped at tall-day footer; only a new separate
gesture starting at the day end advances; lazy-append gesture delta preserved),
the `AND-JOURNAL-02` Continuous follow-up (Continuous pre-fling consumes 20% of
release velocity; direct tracking and full-consumption Day-by-day unchanged),
`AND-GESTURE-03` (editing/active rows route indent/outdent and TODO/Done swipes
only from the bullet/gutter while the text body keeps native
cursor/selection/IME; focus, draft, selection, composition and keyboard
preserved) and `AND-SELECT-03` (customizable **Select blocks** keyboard-toolbar
action toggles the active editing block without clearing focus/editing; the
selection bar adds **Copy** before Clear; plain-text clipboard for explicitly
selected unique blocks in visual outline order, two-space nesting on every
line, live drafts preferred, no unselected descendants or graph mutation); see
the
[roadmap](android/roadmap.md#and-select-03--customizable-select-blocks-toolbar-action-and-multi-selection-copy-p1-implemented-locally-in-batch-2b-android-validation-pending).
Local validation actually run on 2026-12-25 was `git diff --check` (passed, no
output). Batch 2B has no Rust changes; the prior 2026-12-24 Batch 2A Rust host
run remains `graph-core` 148/148, `graph-ffi` 51/51. Android Kotlin/Compose
compilation, JVM unit tests, instrumentation and device checks were **not run**
on this guest (no JDK/Gradle, Android SDK/NDK, emulator or device); the prior
v24 Full CI run `51383413273` validates `e123c16` only, not Batch 1/2A/2B.
`AND-DESIGN-02` and `AND-PAGES-04`–`AND-PAGES-07` were subsequently
implemented locally in Batch 3 (recorded below; pending Android/device
validation); `AND-NAV-05` remains reconciled into deferred `SYNC-01` (no
merge/migration now); the delayed Journal scrolling crash investigation
(`AND-JOURNAL-02`/`AND-037`, crash not reproduced) remains unresolved and
deferred.

**V25 build update:** the signed Profile v25 APK (`versionCode` 25, source
`12d5a99`) built and validated in Full CI run `51956135731` contains these
changes. **Not requested yet — the checks below remain Not run and are not an
active request.** *Safety:* disposable synthetic graphs only; stop on data
loss, cross-graph leakage, unexpected duplicate/skipped days, lost or
duplicated text, unintended graph mutation or a persisted blank block.

| ID / priority | Actions and expected results | Status |
| --- | --- | --- |
| AND-049 / P1 tall-day Day-by-day bottom and separate-gesture boundary | On a disposable graph with a tall day (dozens of notes) followed by older days, scroll in Day-by-day in LTR and Persian RTL with the keyboard closed and open (real soft keyboard), and resize/show/hide the keyboard while on the tall day. Expect every block of the current day to remain reachable and the last block readable/editable, with the day footer aligned at the bottom before any transition; a continued drag or fling past the footer must not advance to the next day, must not skip/hide blocks or duplicate/skip days, and lazy history append must not jump or let the same gesture leave the day. Only a new separate gesture released after the boundary may advance to the next older day. Mid-day overshoot should settle at the same day's end; sticky headings, short-day navigation, editing/focus/IME/drafts and return to Today remain intact. | Not run — local Batch 2B implementation and tests added/updated; v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 2B; manual device check not run |
| AND-050 / P2 Continuous ~20% slower inertial scrolling | In Continuous mode on a disposable graph with a tall day and long history, compare same-direction fast flings with the previous baseline/native feel (record build, variant, device and mode). Expect inertial travel after release to be about 20% shorter/more controlled while still carrying past the direct drag (no dead stop or snap-back); direct slow finger tracking should match normal tracking. Check short swipes, overscroll/reveal thresholds, sticky headings, history prefetch, editing/IME, drag-and-drop, selection, live mode switching, LTR/RTL and accessibility. Also verify Day-by-day retains one-adjacent-day-per-gesture behavior with full release-velocity consumption and unchanged tall-day scrolling. | Not run — local Batch 2B helper/Compose regression tests added; v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 2B; no device before/after measurement or manual check |
| AND-051 / P1 writing-mode bullet/gutter swipes without breaking text editing | On a disposable graph in Journal and an ordinary page in LTR and Persian RTL with a real software IME, focus and edit a block, move the caret, select text and start/keep an IME composition. Drag horizontally on the text body, caret/selection handles and long-press area: expect no indent/task swipe action, no haptic, no graph mutation, and native cursor/selection/composition/IME behavior preserved. Start intentional indent/outdent and TODO/Done swipes from the highlighted bullet or indentation gutter: expect existing directions, thresholds, armed preview and once-per-actionable haptic, applying only to the active block while preserving text, draft, caret/selection, composition, focus, keyboard visibility and unrelated blocks; undo/redo and failed/conflict paths must remain safe and retryable. Invalid/no-op swipes must not vibrate or mutate; vertical scroll, cancellation, back navigation, normal resting-block swipes, light/dark and large text/TalkBack remain intact. | Not run — local Batch 2B controller/routing/instrumentation tests added; v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 2B; instrumentation compiled only in CI; manual device/IME check not run |
| AND-052 / P1 Select blocks toggle and multi-selection Copy | With the keyboard open on a focused editing block in Journal (and an ordinary page where the toolbar is available), verify **Select blocks** appears in keyboard-toolbar customization with its icon/label and can be shown/reordered (default after Tomorrow). Tap **Select blocks** while editing: expect multi-selection with the active block selected and active state/count visible, while focus, draft, caret/selection, composition and keyboard remain unchanged; tap again to deselect, and confirm other editing shortcuts are disabled while selecting. Select nested and non-adjacent blocks, including a block with an unsaved/composing live draft and a block with unselected descendants; tap **Copy** (shown before Clear) and paste into a plain-text target. Expect only explicitly selected unique blocks in visual outline order, indentation preserved (two spaces per nesting level on every line), internal line breaks preserved, live draft text rather than stale saved text, unselected descendants not auto-included, no trailing newline, and no graph/save mutation or lost draft. Check Clear/Back, drag/selection behavior, LTR/Persian RTL, light/dark, large text and TalkBack. | Not run — local Batch 2B formatter/toolbar/instrumentation tests added; v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 2B; instrumentation compiled only in CI; manual device/IME/clipboard check not run |

`AND-042`–`AND-045` (Batch 1), `AND-046`–`AND-048` (Batch 2A),
`AND-037`–`AND-041` (v24) and the checks above remain **Not run**; signed v22
`AND-029`/`AND-031` remain **Awaiting feedback**, and all earlier owner-reported
results and deferred items remain scoped to their own builds.

### Post-v24 preparation — Batch 3 pages, references and Compact UI

**Scope (local commit on top of `cff8383`, recorded 2026-12-25; `versionCode`
remains 24; commit local/not pushed; no verified Android build and no new CI
run or APK for Batch 3).** Source and tests implement `AND-PAGES-04` (lazy
collapsible nested descendants under Related Pages source blocks),
`AND-PAGES-05` (bracket-free reading links; raw editing; Page toolbar picker/
Change/Remove with verified-occurrence replacement and localized validation),
`AND-PAGES-06` (slash-separated nested pages on existing flat storage with
ancestor creation, collapsible tree, child/descendant links and full-path
search), `AND-PAGES-07` (atomic subtree rename rewriting parsed references
with rollback, preflight rejection and draft/history protections; Android
Rename page dialog) and `AND-DESIGN-02` (Compact control moved from Appearance
to Journal Settings reusing `JournalCompactPreferences`); see the
[roadmap](android/roadmap.md) for item-level evidence and limitations. Local
validation actually run on 2026-12-25: Batch 3 Rust host tests passed
(`graph-core` **153/153**, `graph-ffi` **54/54**, 0 failed) and
`git diff --check` passed (no output). A targeted pre-v25 safety review
follow-up committed on top of `d431578` (same `versionCode` 24, local/not
pushed, no new CI run/APK) fixed two confirmed defects in `AND-PAGES-06`
(legacy synthetic ancestors were non-openable; explicit synthetic-row tap now
materializes a real editable parent via `ensure_page_path`/
`ensure_workspace_page_path`) and `AND-PAGES-07` (rewritten-page history was
cleared; it is now safely rebased across prior edits, redo, drafts and
rename-to-descendant collisions without stale resurrection), preserving the
original `153/153` and `54/54` historical results while the follow-up
full-suite retest passed `graph-core` **159/159** and `graph-ffi` **56/56**
(0 failed) plus `git diff --check` (no output). Android Kotlin/Compose
compilation, JVM unit tests, instrumentation and device checks were **not
run** on this guest (no JDK/Gradle, Android SDK/NDK, emulator or device); the
prior v24 Full CI run `51383413273` validates `e123c16` only, not Batch
1/2A/2B/Batch 3 or this follow-up.

**V25 build update:** the signed Profile v25 APK (`versionCode` 25, source
`12d5a99`) built and validated in Full CI run `51956135731` contains these
changes. **Not requested yet — the checks below remain Not run and are not an
active request.** *Safety:* disposable synthetic graphs only; stop on data
loss, cross-graph leakage, unintended graph mutation or a persisted blank
block.

| ID / priority | Actions and expected results | Status |
| --- | --- | --- |
| AND-053 / P2 nested descendant blocks under Related Pages source blocks (`AND-PAGES-04`) | On a disposable graph, create a target page linked from source blocks that have nested children (including a child without its own page link) and an overlapping linked root subtree, in LTR and Persian RTL. Open the target's Related Pages: expect source blocks collapsed by default with no descendant fetch until expanded; expanding lazily shows nested descendants indented read-only in original order/depth without duplicating an overlapping root's subtree; clicking parent/child opens the correct source page/block and highlights it after expansion/Back; existing newest-first ordering, grouping, self-link omission, empty/error/retry, graph isolation, light/dark, large text/TalkBack and scroll remain. | Not run — local Batch 3 Rust tests passed (`graph-core` 153/153, `graph-ffi` 54/54; pre-v25 follow-up retest 159/159, 56/56); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 3/pre-v25; JVM suite passed and instrumentation compiled there; manual device check not run |
| AND-054 / P2 inline page links, picker insertion and Change/Remove (`AND-PAGES-05`) | On a disposable graph with resolved and unresolved `[[Page]]` links in Journal and ordinary pages, in LTR/Persian RTL and light/dark, view in reading mode (resolved links bracket-free, distinct colored styling, tap navigates with correct identity) then edit in place (raw syntax, cursor/selection/clipboard/IME preserved). With the keyboard open, use the Page toolbar action outside a link to search/select/create a page (inserts at cursor) and inside a valid link verify Change page replaces only that occurrence and Remove link strips brackets to the plain normalized title. Expect invalid/duplicate titles rejected with localized feedback, focus/draft/undo/redo preserved, adjacent tokens and UTF-16/Persian/emoji boundaries correct, and toolbar customization/RTL/large text/TalkBack intact. | Not run — local Batch 3 Rust tests passed (`graph-core` 153/153, `graph-ffi` 54/54; pre-v25 follow-up retest 159/159, 56/56); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 3/pre-v25; JVM suite passed and instrumentation compiled there; manual device/IME check not run |
| AND-055 / P2 slash-separated nested pages, tree, child links and search (`AND-PAGES-06`) | On a disposable graph create `graphdesk`, `graphdesk/android`, `graphdesk/desktop`, deeper `graphdesk/android/Habits`, same-name children under different parents, and invalid/duplicate slash titles (empty segments, brackets/newlines, normalized/case collisions), including a legacy/synthetic ancestor whose parent row is absent. Expect missing ancestors created safely with display casing; invalid/collision forms rejected with localized feedback and no overwrite/duplicate; Pages shows a default-expanded collapsible tree with full-path labels and synthetic ancestor rows where pages are missing, and tapping a synthetic ancestor row materializes a real, independently editable parent page preserving existing descendants/IDs and opens it (ordinary browsing stays read-only; failures shown with localized feedback); RTL-aware 48 dp disclosure and relative indentation; search shows full-path flat results; opening a parent shows child/descendant links alongside Related Pages; each page independently editable; same-name siblings distinct; existing pages/journals/links and graph isolation remain; light/dark, large text, TalkBack and scroll work. | Not run — local Batch 3 Rust tests passed (`graph-core` 153/153, `graph-ffi` 54/54; pre-v25 follow-up retest 159/159, 56/56); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 3/pre-v25; JVM suite passed and instrumentation compiled there; manual device check not run |
| AND-056 / P1 atomic page rename and reference rewrite (`AND-PAGES-07`) | On a disposable graph with a slash-nested subtree, journals and ordinary pages containing parsed `[[...]]` references (mixed case/spacing normalization, unresolved tokens, plain text and unrelated links), prior unrelated edits with redo available, multiple affected pages and rename-to-descendant collisions (for example `graphdesk` to `graphdesk/android`), plus an existing draft/pending edit, rename a parent page via Rename page. Expect subtree paths renamed atomically preserving UUIDs/content/hierarchy/journal identity and dates; every parsed reference across the active graph rewritten, structured references/backlinks/search/FTS consistent, plain text/unresolved/unrelated links untouched; invalid names, duplicate/normalized collisions and reserved journal-day titles rejected with localized feedback and no overwrite/merge; failure leaves old title and references unchanged (verify across reopen/retry); stale draft saves conflict rather than overwriting and drafts are preserved; retained history across rewritten pages (prior edits and undo/redo boundaries) is rebased onto the renamed titles/targets without stale reference resurrection while unaffected history survives; retry idempotent; graph isolation, RTL/Persian, large text and TalkBack remain. | Not run — local Batch 3 Rust tests passed (`graph-core` 153/153, `graph-ffi` 54/54; pre-v25 follow-up retest 159/159, 56/56); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 3/pre-v25; JVM suite passed and instrumentation compiled there; manual device check not run |
| AND-057 / P2 Compact UI control moved into Journal Settings (`AND-DESIGN-02`) | Open Journal Settings with the keyboard closed/open on a disposable graph. Expect the existing Compact option alongside Outline, reflecting the current graph-scoped compact state, toggling writing layout immediately and persisting per graph across reopen/switch; without a supplied callback no compact item appears. Open Appearance settings and verify the old duplicate compact/layout control is gone with no new panel/redesign, while language/theme/calendar settings still work. Check 48 dp targets, accessibility/TalkBack, English/Persian RTL, light/dark and large text. | Not run — local Batch 3 Rust tests passed (`graph-core` 153/153, `graph-ffi` 54/54; pre-v25 follow-up retest 159/159, 56/56); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 3/pre-v25; JVM suite passed and instrumentation compiled there; manual device check not run |

`AND-042`–`AND-045` (Batch 1), `AND-046`–`AND-048` (Batch 2A),
`AND-049`–`AND-052` (Batch 2B), `AND-037`–`AND-041` (v24) and the checks above
remain **Not run**; signed v22 `AND-029`/`AND-031` remain **Awaiting
feedback**, and all earlier owner-reported results and deferred items remain
scoped to their own builds.

### Post-v24 preparation — Batch 4 block expansion, selection references, Journal dates, Page toolbar and title focus

**Scope (local commit on top of `faef51f`, recorded 2026-12-26; `versionCode`
remains 24; commit local/not pushed; no verified Android build and no new CI
run or APK for Batch 4).** Source and tests implement `AND-JOURNAL-12`
(per-graph/per-block persistent outline expansion across navigation, graph
switches, recreation and restart; effective auto-expansion persisted; Related
Pages disclosure independent), `AND-PAGES-08` (Page toolbar with non-empty
selection: create or choose a searchable page, preview/confirm when title
differs from selection, replace only the selected range with `[[title]]`
preserving surrounding text/focus/draft/undo/redo; unsafe/stale/composing/
cancel paths leave no edit), `AND-PAGES-09` (manual ISO and localized
Gregorian/Jalali Journal date references resolve by actual journal date,
materialize once, participate in backlinks/Related Pages and selected-calendar
display, never hijack ordinary ISO-titled pages or silently resolve invalid/
ambiguous date-like labels; pure FFI date-label parser blocks ordinary-page
date creation), `AND-JOURNAL-13` (Page first in default keyboard-toolbar order
visible without horizontal scroll on typical phones; migration of only
untouched legacy default preserving hidden/custom orders; Page picker lists
only ordinary pages/subpages with existing search/localized matching while
date shortcuts stay independent) and `AND-EDIT-06` (new-page picker title field
attains/retains focus and input from a non-empty editing block without the
editor stealing focus during recomposition/autosave; success inserts once at
the saved/verified target and returns focus; cancel/failure/duplicate/date
validation preserves draft/cursor/selection and avoids duplicate pages or
keyboard close/reopen churn). See the
[roadmap](android/roadmap.md) and
[testing evidence](testing.md#batch-4-block-expansion-selection-references-journal-dates-page-toolbar-and-title-focus--local-commit-on-top-of-faef51f).

Local validation actually run on 2026-12-26: the full Rust host suite passed
(`graph-core` **166/166**, `graph-ffi` **57/57**, 0 failed; includes new date
parser/conversion, reference resolution/materialization/history and FFI tests)
and `git diff --check` passed (no output). `cargo fmt --check` remains
unavailable (no `cargo-fmt`/`rustfmt` for the 1.99.1 toolchain). Android
Kotlin/Compose compilation, JVM unit tests, instrumentation and device checks
were **not run** on this guest (no JDK/Gradle, Android SDK/NDK, emulator or
device); added/updated Android JVM and Compose tests were not compiled or
executed. The prior v24 Full CI run `51383413273` validates `e123c16` only,
not Batch 1/2A/2B/Batch 3/pre-v25/Batch 4.

**V25 build update:** the signed Profile v25 APK (`versionCode` 25, source
`12d5a99`) built and validated in Full CI run `51956135731` contains these
changes. **Not requested yet — the checks below remain Not run and are not an
active request.** *Safety:* disposable synthetic graphs only; stop on data
loss, cross-graph leakage, unintended graph mutation, unintended page creation,
lost text/drafts or duplicated days/pages.

| ID / priority | Actions and expected results | Status |
| --- | --- | --- |
| AND-058 / P2 persistent outline block expansion (`AND-JOURNAL-12`) | On a disposable graph with nested blocks and linked ordinary pages, collapse/expand blocks in Journal and ordinary pages, navigate away/back, switch between two graphs, recreate the activity and cold-restart the app. Expect each block's state to persist per graph/block across all those transitions, unseen blocks default expanded, explicit expansion override auto-expansion, and auto-expanded focus/navigation paths not reappear hidden; test multiple graphs with identical block IDs do not share state; Related Pages source-block disclosure remains independent and collapsed by default for unseen entries; no flicker, duplicate rows, stale references/content edits or draft/undo corruption; LTR/Persian RTL, light/dark and large text remain usable. | Not run — local Batch 4 Rust tests passed (`graph-core` 166/166, `graph-ffi` 57/57); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 4; JVM suite passed and instrumentation compiled there; instrumentation not executed; manual device check not run |
| AND-059 / P2 selected-text page link (`AND-PAGES-08`) | On a disposable graph in Journal and an ordinary page, in LTR and Persian RTL with a real IME, select nonempty text in an editing block and open the Page action. Expect a searchable picker prefilled with the selected text offering existing pages and creating a new page; when the chosen/created title differs from the selection, a preview of the resulting `[[title]]` line appears and requires Confirm; Cancel makes no edit. Confirm replaces only the selected range with `[[title]]`, preserving surrounding text, focus return, caret result, draft and undo/redo; changing the block or entering composition while the picker is open, selecting across/inside an existing link, brackets/newlines, split surrogate pairs or invalid/duplicate/date titles makes no edit and preserves draft/cursor/selection (localized feedback). Check existing outside-selection insert, Change page and Remove link still work, no malformed/split/overlapping tokens, and RTL/Persian/emoji/large text/TalkBack remain usable. | Not run — local Batch 4 Rust tests passed (`graph-core` 166/166, `graph-ffi` 57/57); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 4; JVM suite passed and instrumentation compiled there; instrumentation not executed; manual device/IME check not run |
| AND-060 / P1 manual Journal date references (`AND-PAGES-09`) | On a disposable graph in both Gregorian and Persian/Jalali display calendars, type manual date references such as `[[2026-12-27]]`, `[[Dey 3, 1405]]`, `[[Dey 6, 1405 AP]]`, `[[Esfand 30, 1403]]`, localized English/Persian Gregorian labels, Persian-digit variants and an equivalent pair of labels. Expect each valid reference to resolve/render clickable and open the correct journal day in the selected calendar, appear in backlinks/Related Pages, and create at most one journal page (no duplicate ordinary page); verify rollover/leap-day dates and that a renamed journal day still resolves by date. Invalid or ambiguous labels (e.g. `[[Dey 32, 1405]]`, `[[2026/12/27]]`, wrong weekday/era, out-of-range) never silently resolve or create pages, and an existing ordinary page titled with an ISO date is not converted or hijacked. Existing pre-existing links, Today/Yesterday/Tomorrow shortcuts, graph isolation and localized calendars remain intact. | Not run — local Batch 4 Rust tests passed (`graph-core` 166/166, `graph-ffi` 57/57); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 4; JVM suite passed and instrumentation compiled there; manual device check not run |
| AND-061 / P2 Page-first toolbar and picker filtering (`AND-JOURNAL-13`) | On a typical phone width with the keyboard open in Journal and ordinary pages, in LTR and Persian RTL, reset toolbar customization to defaults and expect **Page** visible immediately without horizontal scrolling; toggle visibility and reorder/drag actions and confirm customization persists and custom order is respected; test a pre-existing untouched legacy default order migrates with hidden choices preserved while an explicit custom order is not rewritten. Open the Page picker: expect only ordinary pages/subpages (no journal-day entries), searchable with localized calendar titles; Today/Yesterday/Tomorrow insert links to their relative days independently of the picker; a valid date label is blocked from ordinary-page creation with localized feedback; date shortcuts and page-link workflows remain intact, with 48 dp targets/RTL/large text/TalkBack usable. | Not run — local Batch 4 Rust tests passed (`graph-core` 166/166, `graph-ffi` 57/57); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 4; JVM suite passed and instrumentation compiled there; instrumentation not executed; manual device check not run |
| AND-062 / P1 new-page title focus from non-empty block (`AND-EDIT-06`) | On a disposable graph in Journal, focus and edit a non-empty block (also repeat from an empty block), open the Page action, and expect the picker/title field to receive and keep focus with the keyboard/IME active and accept text without the editor stealing focus during recomposition or autosave. Create a page by typing a title and activating Create (or confirming the preview when replacing a selection): expect exactly one link inserted once at the saved cursor (or verified selection), focus returns to the same block, no duplicate page, and no repeated keyboard close/reopen. Cancel, back/external focus change, duplicate title, valid-date label and simulated failure/save error leave the draft, cursor/selection and original block focus intact and make no edit; rapid repeated taps/actions do not double-create or apply stale results. Verify empty-block behavior and native editing/IME remain unchanged, plus RTL/Persian, light/dark, large text and TalkBack. | Not run — local Batch 4 Rust tests passed (`graph-core` 166/166, `graph-ffi` 57/57); v25 signed Profile APK (`versionCode` 25, source `12d5a99`) built/validated in Full CI run `51956135731` contains Batch 4; JVM suite passed and instrumentation compiled there; instrumentation not executed; manual device/IME check not run |

`AND-042`–`AND-045` (Batch 1), `AND-046`–`AND-048` (Batch 2A),
`AND-049`–`AND-052` (Batch 2B), `AND-053`–`AND-057` (Batch 3), `AND-058`–`AND-062`
(Batch 4), `AND-037`–`AND-041` (v24) and the checks above remain **Not run**;
signed v22 `AND-029`/`AND-031` remain **Awaiting feedback**, and all earlier
owner-reported results and deferred items remain scoped to their own builds.

### Android Batch 5A — v25 owner follow-ups

**Owner feedback on v25:** Page was still not visible, tall Day-by-day journals
stopped immediately on finger release, and Enter sometimes moved the active
editor to the top. The owner also approved RTL editing controls, mint link
styling, and clickable Related Pages ancestry. Device, variant, width and IME
were not supplied with this feedback; it does not establish a result for the
other v25 checks or for Batch 5A. The historical CI run `51956135731` is tied to
`12d5a9931cbda094ee23014cee2f7fd70b58731b`; no Batch 5A APK has been verified.

The following checks are recorded for a future build, **not requested now**.
Use disposable graphs and stop on unintended writes, draft loss or graph leakage.

| ID / task | Device scenario and expected result | Status |
| --- | --- | --- |
| `AND-063` / `AND-JOURNAL-14` | On a phone in English LTR and Persian RTL, with mixed-language blocks, check Undo/Redo positions and arrow directions against the actions/labels and history states. Check indent and outdent on keyboard and selection surfaces with real nesting, disabled controls and TalkBack. | Not run |
| `AND-064` / `AND-JOURNAL-13` | Upgrade a disposable v25 install with a custom order, hidden Page and other hidden controls. Page must be immediately visible at the leading edge without scrolling on a typical phone in LTR and RTL. Hide/reorder it again, cold restart, and confirm those choices persist. Check customization, Page picker, selected-text replacement, date shortcuts, cursor and IME. This is the new upgrade expectation, not the historical `AND-061` migration rule. | Not run |
| `AND-065` / `AND-JOURNAL-11` | Flick in both directions inside a tall day, then reach each edge. Expect visible coasting, no cross-day movement with leftover velocity, and adjacent navigation only on a fresh boundary gesture. Repeat with short days, lazy history append, resizing and real IME open/closed; edit the last block. Continuous must still track fingers directly and coast at reduced release velocity. | Not run |
| `AND-066` / `AND-EDIT-07` | With a real IME open in a tall outline, Enter on empty blocks, at 0, mid-text and at the end, nested and near both viewport edges; repeat rapid Enter. A visible anchor stays put unless the new caret is obscured, then only the necessary distance moves. Check focus, IME continuity, caret, drafts, autosave and Undo/Redo. | Not run |
| `AND-067` / `AND-PAGES-05` | In both themes and directions, verify mint medium-weight titles without background/underline/brackets, readable wrapping and correct ordinary/subpage/date navigation. Edit raw syntax, use selection/copy/paste/IME and Change/Remove. | Not run |
| `AND-068` / `AND-PAGES-04` | Open related results for nested ordinary-page and journal sources with duplicate titles, multiline text, long paths and collapsed ancestors. Each source and ancestor opens the correct outline/ID, without editing. Check ellipsis/scroll, RTL/TalkBack, missing references, newest-first order, independent default-collapsed disclosure, no duplicate descendants and graph isolation. | Not run |

The delayed Journal crash remains **unresolved and deferred** (`AND-037`);
`SYNC-01` remains deferred. No Batch 5A manual scenario is marked Passed.

### Canonical schema 12 candidate — review gate

The following checks are recorded, not requested. No existing personal or
production graph is an acceptance fixture. Use disposable copies, keep the
original graph and private recovery/settings backups closed and untouched, and
stop on identity mismatch, data loss, unexplained WAL, or a partial upgrade.
Host fixture, mock IPC, and automated WebView results are listed in
[testing](testing.md#canonical-schema-12-candidate-core-12), not as manual
acceptance here.

| ID | Scenario | Status |
| --- | --- | --- |
| `CORE-12-M01` | On Android, open a disposable v11 app/library backup with nested pages, journals, tasks, mixed-script references, time records and receipts, habits, settings, and pending drafts. Verify upgrade, restart, graph switching and recovery; verify rollback from the untouched pre-upgrade backup. | Not run on device |
| `CORE-12-M02` | On desktop, reject a disposable legacy desktop v11 graph without changing files or active graph. Create a fresh v12 graph in a different path, exercise mixed-language substring search, editor and recovery. Confirm tracker data on a shared-schema disposable test graph survives reads/writes. | Full manual scenario not run |

**2026-12-29 owner observation (partial, not full M01):** after receiving the
ARM64 Profile APK link for source `4ef4660`, the owner reported data was present
and no particular problem was observed. Device model, exact upgrade path, graph
fixture, draft recovery and rollback checks were not established; the full M01
and M02 scenarios remain open. No retest or acceptance inferred.

## M10.4 — Habits analytics

| ID / priority | Scenario | Expected result | Status |
| --- | --- | --- | --- |
| ANL-001 / P2 | After the analytics views and timeliness workflow are delivered, use a disposable graph with known Fixed, After Completion, and negative histories on Fedora/Wayland. Compare Gregorian/Jalali ranges, answer/skip a completion question, and void/restore a report. | The views preserve the [core metric definitions](habits-analytics.md), distinguish Unknown/No Lapse Recorded from success, and show incomplete data without partial totals. | PENDING — UI and Fedora/Wayland manual verification |
| ANL-002 / P2 | On Fedora/Wayland, use a disposable graph with more than eight habits and known Fixed, After Completion, and negative histories. Open Insights from Habits, verify the default, page forward, then apply the same custom civil dates in Gregorian and Jalali. Use a long enough hourly-history range to reach the work budget, then narrow it. | Pages do not mix ranges or display a graph-wide total. Known metrics match Rust; incomplete rows contain no partial statistics. Missing clocks are Not applicable, zero is visible, and no recorded lapse is not treated as success. | PENDING — Fedora/Wayland manual verification |
| ANL-003 / P2 | On Fedora/Wayland, use two disposable graphs with distinct habit names. Exercise Insights by keyboard in English light and narrow Persian RTL dark; try leaving an unsaved habit form, follow the Sidebar reminder to Due, and switch graphs or disable/re-enable Habits during an Insights read. | Names and date fields remain readable and focus visible without horizontal overflow; draft guards and Due navigation still work. No stale or cross-graph results appear after a view or lease change. | PENDING — Fedora/Wayland manual verification |
