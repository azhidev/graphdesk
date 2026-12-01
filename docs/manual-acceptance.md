# Manual acceptance registry

This is the canonical **status** registry for human/native acceptance. Procedures
and historical execution records stay in their linked documents; their older
“pending” statements describe those revisions, not a second current queue.
Seeded on 2026-11-13 from repository evidence and explicit owner feedback. No
tests were executed during this documentation migration. The native event batch
HAB-007/HAB-008/HAB-010 (R1) and standalone writing-prototype design review (R2)
are awaiting owner feedback (R2 now refers to the refined prototype below).
R2 does not accept any production implementation.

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

Initial request date: **2026-11-13**, not an owner execution/result date. Initial review target:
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

For all three rows: mode **Human** (subjective visual/interaction approval).
The owner has approved the overall direction and requested specific revisions;
review execution date, browser/environment and explicit per-ID pass/fail were
not supplied. Do not infer full scenario passes. The initial source above and
agent checks below remain historical; the current target is the refinement below.

| ID / area | Purpose and reproducible steps | Priority / reason | Status | Failure/blocker/retest details |
| --- | --- | --- | --- | --- |
| WRITE-001 / writing hierarchy | [Request 1](../prototypes/writing-first/README.md#limits-and-owner-review-request): compare journal/dense-outline rest/edit; judge tighter rhythm, nested guides and aligned checkbox/dot without activation reflow. | P2: core writing design gate | Awaiting feedback | Refined review: owner approved direction but requested denser typography/hierarchy. Retest reason: changed metrics/spacing; no production pass invalidated. |
| WRITE-002 / contextual organization | [Request 2](../prototypes/writing-first/README.md#limits-and-owner-review-request): anchored pointer/keyboard menu, arrows/Tab/Escape/selection return, navigation, tasks and source links. | P2: supporting workflows must not compete with writing | Awaiting feedback | Refined review: owner found Paragraph dialog too large. Retest reason: replaced it with a compact nonmodal menu and narrow sheet. |
| WRITE-003 / RTL and trust | [Request 3](../prototypes/writing-first/README.md#limits-and-owner-review-request): content-led bidi independent of UI; narrow saved-sample/draft comparison, scrolling, safe action and persistent warnings. | P1: quiet design must not hide unresolved data-safety states | Awaiting feedback | Refined review: owner requested natural mixed scripts and less dense recovery. Retest reason: alignment/comparison changed; still simulated, not production safety. |

Historical agent-only supporting evidence, **2026-11-13**, initial source commit above: JS syntax
PASS, **48 focused prototype browser checks PASS**, WebKitGTK 2.52.6 under Ubuntu
24.04/Xvfb, existing xdotool XTest plus DOM setup/assertions; not native owner
interaction. Six representative images inspected (first three final captures
byte-identical to inspected final-layout captures). Actual viewports and source
SHA-256 are in the local ignored manifest:
`prototypes/writing-first/screenshots/review-20261113-133742-fafc21/manifest.json`.
The README inventories paths and explains initial corrected checks/limitations.
Generated artifacts/partial runs and older prototypes are preserved; no images
or synthetic successes close production/native/manual acceptance.

### Owner feedback and refinement — 2026-11-13

Evidence source: owner's Writing-first Prototype Refinement request in this
conversation. Overall minimal writing-first direction **approved**; not a
per-scenario Passed result. Owner requested (WRITE-001) less vertical space and
clearer dense hierarchy, (WRITE-002) replacing the oversized Paragraph dialog
with a compact anchored menu, and (WRITE-003) UI-independent content direction
plus a quieter, readable narrow recovery comparison. Actual owner execution
date/environment/tested source were not supplied; 2026-11-13 is the feedback
record/resubmission date, **not an inferred execution date**. Previous request
and 48-check evidence remain above, not overwritten as new acceptance.

These three affected prototype checks required re-review for the concrete
impact reasons recorded in their rows. Refined implementation is now requested
as **Awaiting feedback** for the same three IDs only, using the updated README
batch. Intended review source: uncommitted `prototypes/writing-first/` working
tree based on `423df29` (no new commit/staging authorized); exact runtime source
SHA-256 and actual viewports in the local ignored manifest:
`prototypes/writing-first/screenshots/review-20261113-145532-519f0e/manifest.json`.
No owner execution/result date or revised-version acceptance reported yet.

Agent evidence: JavaScript syntax PASS; **72 focused browser checks PASS**,
2026-11-13, Ubuntu WebKitGTK 2.52.6/Xvfb, existing XTest input plus DOM assertions.
Seven new images inspected: desktop rest/edit/menu/navigation/dense at 1300×900;
Persian/dark editing and recovery at 390×844. Dense wrapping also checked at
320px. Tests cover exact rest/edit geometry, native typing/undo/redo and RTL
selection/cursor, pointer/keyboard menu restoration, viewport collision,
independent calendars, all simulated save states and same-block read-only
comparison with a visible safe action. Automated assertions/image inspection
are not owner approval, native IME/accessibility or production data safety.

Seeded ambiguous technical runs use explicitly authored Unicode LRI/PDI;
native text is not silently rewritten or run-isolated. Arbitrary unisolated
pasted code and real input-method behavior remain limitations for owner review.
Only this standalone prototype review was revised. **Habits/R1, production and
all unrelated acceptance results are unchanged.** No integration authorized.
Await revised WRITE-001/002/003 feedback before further design work.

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

Prerequisite inventory only; no batch requested. Evidence source: 2026-11-24
guest audit, `f81173244769d636066eece69a9ca06c361a7b05` plus M11-N1 working-tree
additions; no APK/device build or device environment to record. See the
[procedures and prerequisites](android/README.md#physical-device-verification).

| ID / area | Scope | Mode | Priority | Status |
| --- | --- | --- | --- | --- |
| AND-001 / packaging and launch | Build the ARM64 APK, verify packaged libraries/alignment and launch on a physical device. | Host | P1 | Blocked — Android toolchain and physical device unavailable |
| AND-002 / persistence | Confirm acknowledged exact text and graph/page/block UUIDs survive force-stop and relaunch; unsaved text does not commit. | Human | P1 | Blocked — depends on AND-001 |
| AND-003 / mixed-script input | Use a real Persian/English Android keyboard and verify editing, readability and the acknowledged result. | Human | P2 | Blocked — depends on AND-001 |

## M11-N2.1 — Android graph lifecycle

Prerequisite inventory only; no batch requested. Ubuntu guest, 2026-11-24,
`f81173244769d636066eece69a9ca06c361a7b05` plus N1/N2.1 working-tree changes;
no Android APK/device evidence. Existing AND-001–003 stay blocked and should be
checked on the resulting build. See [procedures](android/graph-lifecycle.md#device-verification-procedures-not-requested).

| ID / area | Scope | Mode | Priority | Status |
| --- | --- | --- | --- | --- |
| AND-004 / graph isolation and lifecycle | Multi-graph A/B/A, draft-gated switching, recreation and remembered restart. | Human | P1 | Blocked — depends on AND-001 |
| AND-005 / instrumentation | Real ARM64 library, private SQLite fixtures, candidate failure and lease checks. | Host | P1 | Blocked — Android toolchain and device unavailable |

## M10.4 — Habits analytics

| ID / priority | Scenario | Expected result | Status |
| --- | --- | --- | --- |
| ANL-001 / P2 | After the analytics views and timeliness workflow are delivered, use a disposable graph with known Fixed, After Completion, and negative histories on Fedora/Wayland. Compare Gregorian/Jalali ranges, answer/skip a completion question, and void/restore a report. | The views preserve the [core metric definitions](habits-analytics.md), distinguish Unknown/No Lapse Recorded from success, and show incomplete data without partial totals. | PENDING — UI and Fedora/Wayland manual verification |
| ANL-002 / P2 | On Fedora/Wayland, use a disposable graph with more than eight habits and known Fixed, After Completion, and negative histories. Open Insights from Habits, verify the default, page forward, then apply the same custom civil dates in Gregorian and Jalali. Use a long enough hourly-history range to reach the work budget, then narrow it. | Pages do not mix ranges or display a graph-wide total. Known metrics match Rust; incomplete rows contain no partial statistics. Missing clocks are Not applicable, zero is visible, and no recorded lapse is not treated as success. | PENDING — Fedora/Wayland manual verification |
| ANL-003 / P2 | On Fedora/Wayland, use two disposable graphs with distinct habit names. Exercise Insights by keyboard in English light and narrow Persian RTL dark; try leaving an unsaved habit form, follow the Sidebar reminder to Due, and switch graphs or disable/re-enable Habits during an Insights read. | Names and date fields remain readable and focus visible without horizontal overflow; draft guards and Due navigation still work. No stale or cross-graph results appear after a view or lease change. | PENDING — Fedora/Wayland manual verification |
| ANL-004 / P2 | In a disposable graph with dated Fixed, After Completion and negative records, open details from Insights on Fedora/Wayland. Page dates and lapses by keyboard, switch period/calendar, return to Insights, and repeat at a narrow width in Persian dark. Include archived and mixed-mode habits. | Period and focus are preserved on Back where the row remains. Open/future dates are never missed; cycle counts and valid lapse times match history; current elapsed values are distinct from the selected period. No overlap or clipped RTL controls. | PENDING — Fedora/Wayland manual verification |
| ANL-005 / P2 | On Fedora/Wayland in a disposable graph, complete one habit with and one without an explicit due clock. Skip, answer, and correct eligible completions through History; void/restore one and reopen the graph. | Only acknowledged eligible completion prompts. Skip is Unknown, corrections keep the original event/time and recurrence, and the saved answer is excluded while voided. The inline question does not trap focus or block leaving. | PENDING — Fedora/Wayland manual verification |

## Desktop stabilization Batch 1 — owner observations

Owner report supplied for desktop base `ca2eea732c54759fb052da47d040c4d5c14cace1`,
Fedora GNOME/Wayland. Execution date, binary hash, Fedora/WebKit version and
quantitative measurement details not supplied. This is scoped owner feedback,
not an execution record for unrun formal scenarios.

- Reported satisfactory: startup speed and visual stability, idle resource
  usage, typing responsiveness and Persian/English bidirectional text; normal
  persistence and restart; outliner operations and Undo/Redo; graph switching
  and session restoration; first journal note persistence; Persian/English
  search and keyboard result selection; task creation, status changes and
  synchronization with Tasks. Some checks had usability limitations, captured
  as the [deferred desktop editor issues](roadmap.md#desktop-editor-backlog-after-stabilization-batch-1).
- Forced termination preserved canonical text and triggered recovery detection,
  but the owner reported four progressively less complete captures of the
  same block and replacement of complete persisted text by a shorter copy
  when recovering. This is a data-safety finding, not a SAFE-001 pass or an
  identification of the SAFE-002 recurrence. See [REC-001–003](reliability.md#desktop-stabilization-batch-1--rec-001003).
- Habits and Analytics native acceptance were not completed. No formal status
  was changed or newly requested from this report.
