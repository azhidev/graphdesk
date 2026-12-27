# M10.4 — Habits analytics

The bundled `habits.core` lease exposes `insights {after,period?,now}`,
`positive_analytics {id,period?,now}`, `negative_analytics {id,period?,now}`,
`timeliness {event_id}` and `set_timeliness {input}`. The [Habits overview and
individual views](habits-ui.md#insights--m1042) use these same operations;
there is no new command, migration, or analytics scheduler for M10.4.3.
Analytics does not read or change the reminder ledger, Snooze, or recurrence.

## Periods and time

Rolling 7/30/90 days end today and include today in the habit's saved IANA
zone. Rolling 1 year runs from the Gregorian date 12 months before tomorrow
(month-end clamp) to tomorrow exclusive. It is not a fixed count of seconds or
necessarily 365 civil days. Omitted period means rolling 30 days. Custom takes
inclusive Gregorian `start`/`end` civil dates, up to 3,660 days. Both forms become
`[start midnight, day-after-end midnight)` in the habit's zone, using the same
Jiff gap/fold policy as recurrence. An entirely skipped civil day can be empty.
Unsupported years, reversed ranges, and unavailable zones fail explicitly.

Responses include requested civil and UTC bounds and the injected evaluation
instant `now`. Event metrics never see timestamps after `now`, including after
clock rollback. Fixed windows must finalize on or before `now`. The reporting
zone is the saved positive schedule zone or a negative habit's optional
`negative_timezone`; legacy absence means UTC. Versioned positive recurrence
continues to run in the zone saved on each version, independent of the reporting
zone. Gregorian/Jalali are presentation: `analytics-dates.ts` uses the existing
calendar helpers to translate inputs and label civil keys without changing the
payload or calendar recurrence. All bucket keys are Gregorian `YYYY-MM-DD`.

## Positive metrics

- **Historical eligibility.** Schedule and archive state come from ordered
  definition revisions. Each revision takes effect at its audited UTC receipt
  time, clamped forward to the preceding revision time if the clock regressed.
  At a shared timestamp the latest revision wins. Renames, notification opt-in,
  and explicit-clock metadata edits do not restart a schedule. Pre-creation and
  archived time are excluded; no backlog of missed windows is generated there.
  A report is attributed by occurrence timestamp to the then-effective schedule,
  even when backdated later. Its immutable recording revision is used separately
  to decide whether a timeliness answer was allowed. As usual, current void/restore
  state governs reads; these are not historical “what the app knew then” snapshots.
- **Fixed.** Within an active Fixed segment, use the recurrence engine's half-open
  windows. The first window starts no earlier than the segment start; a natural
  end must occur within the segment and by the range end and `now`. A window
  already open at the requested lower bound is not counted. A window cut short
  by a definition change is excluded, not classified as missed. At least one
  valid completion makes a finalized eligible window completed; zero makes it
  missed. Duplicate reports in one window still count once. Rate is completed /
  (completed + missed), or null for zero denominator. Current streak is the
  trailing run of completed finalized windows in the selected range; longest is
  the longest such run in that range. Misses, archive and schedule changes break
  runs. The live window is separate (start/end/completed), including when it is
  outside the selection; upcoming and archived habits have no live Fixed window.
- **After Completion.** A distinct completion instant in an active segment on or
  after its anchor is one completed cycle, including the first report. Same-second
  duplicates use the lowest event UUID as the representative. Mean interval is
  elapsed UTC seconds between successive distinct completions in that segment
  whose later endpoint is in range (one indexed prior event may supply the earlier
  endpoint). No interval is fabricated for the first report. Current delay is
  null while upcoming or not currently in this mode; otherwise it is elapsed
  seconds past the outstanding deadline, including zero at the boundary. The
  deadline uses the normal live recurrence and does not use any answers.
- **On-time streaks.** Only explicit On time answers on the representative event
  contribute; Late, Unknown, and schedule/archive breaks end a run. Current and
  longest are range-scoped, and null when there is neither a clock-eligible sample
  in the range nor an explicit clock on the active After Completion revision.
  The `mixed_modes` flag requires active, anchored segments of both modes inside
  the evaluated selection; a live metric alone does not establish a historical
  change. The sparse calendar groups finalized Fixed starts and After Completion
  report instants by civil day. The live Fixed window is separately reported by its
  actual start/end instants; it appears on the start date only when that instant
  is in range, and is never added to the finalized counts. Multiple events or
  occurrences on a day are represented by their respective authoritative counts.

## Negative metrics

**Time Since Last Recorded Lapse** seeks the latest nonvoided lapse at or before
`now`, regardless of the selected range and including archived history. No
recorded lapse yields `no_lapse_recorded`, not a success claim. The selected-range
timeline returns recorded, nonvoided lapse identities and instants newest first
(event UUID breaks ties), plus sparse daily counts. Explicit confirmations remain
in history but are not counted here. Elapsed time and current delay use the
evaluation instant, not the selected end date. Absence of reports is not evidence
of success.

## Timeliness storage and writes

Migration 010 adds `habit_timeliness`, a separate graph/event foreign-key table
with an answer (`on_time`, `late`, `unknown`) and its own revision. An absent
row is Unknown at revision zero. A correction to Unknown keeps its revision to
prevent stale writes. The event and answer revisions are checked in one writer
transaction. A nonvoided completion is eligible only if its recorded positive
definition has a non-null explicit `due_clock` (canonical `HH:mm:ss`). Legacy
anchors and default clock fields do not imply opt-in. This is metadata, not a new
recurrence rule. Void/restore retains the answer and controls whether analytics
uses it. Neither a response nor a correction changes the completion ID, timestamp,
or event revision. The UI offers the optional question only after an acknowledged
completion and a matching eligible, revision-zero status from `timeliness`.
Skip or leaving writes nothing. History reads one selected event's status on
demand, then submits both revisions on correction. A failed or uncertain answer
requires a fresh read before another write; no automatic replay occurs.

## Bounds and consistency

One habit uses at most 512 definition revisions and 16,384 probes/streamed
rows (one extra lookahead to detect overflow), with at most one sparse bucket
per requested day. Fixed seeks directly into the selected range with shared
recurrence logic, then probes each selected occurrence through the existing
partial event index; it does not walk centuries of inactive time or load all
completions. After Completion and negative timelines are ordered index scans
over the bounded selection; the latest lapse and the AC predecessor use indexed
endpoint seeks. Space is O(revisions + selected civil days + selected lapse rows
for negative detail), within the same work budget; there is no second event scan.
Read work does not scale with the total lifetime event count. There are no
materialized aggregates, new event indexes, or analytics caches.

`insights` returns up to eight habit rows (including archived, flagged) by UUID
with a lookahead cursor, without returning day buckets or a graph-wide total.
Every page is one read snapshot, not a shared snapshot across pages. The caller
must keep the same evaluation instant and period across pages, discard stale
lease responses, and start over after a mutation. A native call already started
may finish its bounded work; no background job keeps running after cancellation.
On a work limit, that habit returns `incomplete/work_limit` and no totals or
series; narrow the date range when the event/occurrence budget is exceeded. The
revision limit may require a future query strategy. An exact empty result is
`complete` with empty buckets/null unavailable metrics, not the same as an
incomplete result or an IPC/storage error.

The overview retains at most one eight-row page and starts a fresh evaluation
after a refresh or acknowledged local Habits mutation. Page continuation and
IPC Retry keep the original period, instant and cursor. Work-limit Retry is an
explicit first-page refresh, not a promise that repeating the range will work.
The client does not poll or aggregate pages; definition/event changes made
elsewhere require a fresh read. Timeliness streaks use the returned nullable
values: null is Not applicable, zero is a real streak length. The overview has
no per-event Unknown count and never infers one from a zero streak.

Individual detail retains one result and renders at most 35 civil labels or 20
lapse events at a time. Paging walks the entire successful selection without
silently truncating it. Empty civil labels are presentation placeholders, not
predictions of the recurrence engine. Exact grouping and identities are from
Rust; timestamp labels reuse WebView timezone/calendar formatting (UTC fallback
if unavailable). No polling refreshes elapsed values or observes external edits.
