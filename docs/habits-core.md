# M10.1 Habits: headless core and timezone scheduling

This document describes the M10.1 core boundary. M10.2 now supplies the separate
[minimal Habits interface](habits-ui.md); statements below about no UI/navigation
describe the historical first phase, not current shell behavior. Core storage,
recurrence and timezone semantics remain unchanged. M10.3 adds [reminder
summaries](#bounded-reminder-summary) and [persistent Snooze](#persistent-snooze)
to the same graph-scoped protocol.

M10.4.1 adds [graph-local analytics and timeliness metadata](habits-analytics.md)
without changing the recurrence, event, reminder, or notification contracts.

This phase adds definitions, events, recurrence and a scoped API, **not a dashboard,
reminders, notifications, background service, streak/analytics engine or Routines**.
`graphdesk.habits` is bundled using the M9 registry/lifecycle and is disabled per
graph by default. Enabling it in the existing extension settings validates read
access only; it contributes no navigation/UI and creates no habits/events. No
third-party execution or public SDK is added. The interface is internal API v1.

## Bounded reminder summary

`reminders { after, now }` returns `due_count`, `next_transition`, `after` and
`exhausted` for one candidate window. Only enabled, non-archived positive habits
contribute. The calculation uses the existing recurrence engine and indexed
nonvoided completion lookups. Fixed boundaries advance the current occurrence;
an overdue After Completion habit has no recurrence deadline until completion.
After a clock rollback, a saved completion can become eligible again at its
occurrence time, which can be the next transition.

Reuse the same evaluation instant across pages, add counts and take the earliest
non-null transition. Only an exhausted scan yields a graph-wide total. Each
page is transactional and bounded by the existing candidate budget plus one
lookahead; a traversal is not a single database snapshot. No event history is
returned. The original four-field operation still reports genuine due counts.
The Sidebar uses `active_reminders { after, now }`, a separate four-field
response (`active_count`, `next_transition`, `after`, `exhausted`) that excludes
currently snoozed rows and adds their expiry to the deadline calculation.

## Persistent Snooze

Migration 008 adds `habit_snoozes`, keyed by `(graph_id, habit_id)` with a habit
foreign key. It stores one occurrence, UTC set/requested/effective instants,
monotonic CAS generation and at most one retry receipt per touched positive
habit. It does not backfill or rewrite schedules, versions or events. Status
and query supply optional `reminder: { generation, snoozed_until }` for due,
active positive habits; `positive.due` and Due membership do not change.

- A Fixed Snooze is bound to the current occurrence start and expires at the
  earlier of the requested deadline and next Fixed boundary. At that boundary
  the new due occurrence does not inherit it. For After Completion the bound
  occurrence is its one outstanding deadline; Snooze lasts until the requested
  instant or an invalidating mutation. No backlog or calendar rows are created.
- Presets use 900/1800/3600/10800 elapsed UTC seconds. Custom duration permits
  1 second through 30 elapsed days in core; Custom Until must resolve to a
  future UTC instant no more than 30 elapsed days away. Until uses the stored
  schedule's IANA timezone and the existing earlier-fold and exact-gap-shift
  policy. Invalid dates, unsupported years and invalid arithmetic are rejected.
  Duration starts when previewed so a confirmed expiration matches its preview.
- Apply and Cancel are immediate transactions. The guard combines habit
  revision, occurrence and Snooze generation. The server verifies the due
  occurrence and the proposed absolute preview again; crossing a boundary or
  expiry before confirmation requires a fresh preview. Completion, archive,
  recurrence changes and changes to a completion's void/restore state clear
  Snooze and bump the generation in their own transaction. For safety a changed
  historical completion also clears it even if the current occurrence happens
  to be unchanged. A name-only change preserves the stored Snooze. Failed
  transactions do not clear it. An existing completion retry cannot cancel a
  later Snooze. Disable/re-enable and graph changes leave stored data intact.
- Repeating the most recent Snooze/Cancel UUID and exact payload for a habit
  returns its old receipt without writing, even after invalidation. A competing
  mutation wins in transaction order; stale generations cannot revive Snooze.
  Once a newer Snooze/Cancel replaces the receipt, a retry of the older request
  conflicts rather than replaying it. Reload reads the authoritative state.
- Expiry is read-only wall-clock derivation: an uncanceled Snooze can become
  effective again if the clock rolls back into its set/expiry interval in the
  same occurrence. It is inactive before its set instant; the summary can wake
  at that instant after rollback. Explicitly canceled or invalidated Snoozes
  cannot return on rollback or event correction. Reopening needs no cleanup or
  missed-reminder replay.

## Native notification delivery

`native_reminders` uses the same bounded candidate window and evaluation instant
as `active_reminders`, adding one boolean indicating whether the page contains
any eligible, unclaimed opportunity. No identity list, rendered text or graph
name comes from the WebView. The original
`reminders` and `active_reminders` operations retain their response shapes.

After a successful, exhausted scan with eligibility, `dispatch_native`
revalidates the active graph and all eligible habits at one fresh server instant.
It walks bounded keyset pages inside one atomic claim transaction, holding only
one page, a count and at most one display name. Claims are all-or-nothing:
a later page failure or a focus veto before commit rolls back the entire group.
The transaction and subsequent indexed attempt-status update can touch many
rows on a large graph; they must cover the group rather than split it into a
series of independently delivered batches. No claim scan runs for an ineligible
summary, or while known focused/unavailable. Focus-deferred and known unavailable/permission-suppressed
opportunities are not claimed. Focus deferral is re-derived, not stored as
delivery. A committed claim happens **before** submitting the OS side effect;
the latest record distinguishes `attempted` (including an uncertain outcome),
`queued` (local plugin accepted the request), and synchronous `failed`. The
plugin returns before the desktop service responds: `queued` does not establish
OS acceptance, visible display, or display lifetime. Known preflight failures
can be reconsidered; committed attempts are not retried even on failure, crash
or a lost IPC reply. A crash after committing the claim but before OS dispatch
can miss the whole alert. This intentionally prefers a missed alert to duplicate spam.

Migration 009 stores a per-habit occurrence high-water mark and the highest
claimed Snooze cycle for that occurrence. This bounds space to one indexed row
per habit; newer claims replace old metadata. No TTL can accidentally replay a
long-overdue reminder. A combined expired-Snooze alert consumes the ordinary
opportunity for that occurrence if it was never attempted. Clock rollback and
edits/corrections that reintroduce occurrences at or behind this watermark
do not replay them (an unused earlier occurrence is conservatively suppressed).
A new explicit Snooze cycle at the current occurrence remains eligible after
expiry. Manual cancellation does not create another Snooze-expiry opportunity.

## Model and time decisions

- Positive habits require a schedule and accept **completion** events only.
- Negative habits have no schedule/due dates/reminders. Events default to **lapse**;
  optional **confirmation** explicitly describes a completed half-open period
  `[period_start,period_end)`. An unreported period is unknown, not successful.
- Immutable UUID event payloads record occurrence time plus a server recording
  time. Caller-generated IDs must be retained/reused across uncertain replies.
  Event history is not stored in M9's 16 KiB JSON document.
- Instants are **integer Unix seconds UTC**, supported Gregorian years 1..9999
  (both resolved UTC and local calendar boundaries must fit). Clients convert any
  offset-bearing event/anchor timestamps to instants before dispatch. Future events are
  rejected at record time. Core calculations receive explicit `now`; no hidden
  wall clock is consulted by recurrence.
- **Hours** are elapsed UTC intervals of 3,600s, even across DST. **Days, weeks,
  months and years** advance the local Gregorian calendar in the persisted IANA
  timezone, preserving local clock time. Daily intervals can be 23 or 25 elapsed
  hours; weeks are seven local days, not necessarily 604,800s.
- Months/years use local **Gregorian** boundaries. Each fixed occurrence is computed
  directly from the original anchor; an invalid day clamps to month end. Jan 31 →
  Feb 28 → Mar 31, and leap-day yearly anchors recover Feb 29 in leap years.
  After Completion clamps from that completion's actual date instead.
- Ambiguous local times choose the **earlier UTC instant**. Nonexistent local
  times shift **forward by the exact gap**: New York 02:30 becomes 03:30 in a
  one-hour gap; Lord Howe 02:15 becomes 02:45 in a half-hour gap. Later fixed
  occurrences return to the anchor's intended clock time. An entirely skipped
  date follows the same rule; coincident boundaries collapse into one due window.
  An explicit UTC anchor, including the later side of a fold, is preserved exactly.
- Gregorian/Jalali is presentation only. Selecting Jalali in GraphDesk does not
  turn a stored Gregorian month interval into a Jalali month or change event IDs.
  Jalali-calendar recurrence itself is not implemented.

### Defaults, persistence and compatibility

Settings → **Habit timezone** accepts an IANA override; blank means **System**.
Rust resolves the system's named IANA zone, not just its current offset. If named
zone detection/lookup fails, implicit-zone creation fails visibly: choose a valid
override such as UTC rather than silently guessing. Settings shows the resolved
default; invalid input cannot replace the previous atomically saved preference.

New creates may omit/null `schedule.timezone`: the adapter snapshots the resolved
default. Explicit IANA overrides are accepted. Subsequent Settings/device changes
affect **new habits only**. Omitted timezone on an update preserves the habit's
zone; an explicit zone change requires a new revision. Create retries reuse the
saved zone even if Settings changed or became unavailable after the first write.
An explicit zone edit keeps the anchor's UTC instant unless the caller also edits
the anchor; callers must set both deliberately to request a different local clock.

**Migration 007 is unchanged; timezone support needed no new migration.** Timezone is an
additive definition-JSON field. Pre-timezone JSON missing/null timezone means
**UTC**, never the current default. Reads expose UTC without rewriting stored JSON,
historical revisions, events or audits. New definitions/revisions persist explicit
zones. Direct core creates without an adapter default also use UTC. Thus old
UTC schedules retain their previous semantics, including day/week intervals.

Jiff 0.2.38 supplies IANA lookup, system detection and gap/fold resolution. It was
already locked/cached; this change adds a direct core dependency on that package,
not another timezone implementation. It uses the OS timezone database and Jiff's
platform fallback where applicable. Calculations are deterministic for the saved
definition, completion, now and timezone rules in use. OS/tzdb updates can change
future resolved instants when authorities change rules; previously recorded UTC
instants are never recomputed. No tzdb snapshot or due-row materialization is stored.

## Recurrence semantics

A schedule has `anchor`, `every` (1..10000), `unit` (hours/days/weeks/months/years),
and `mode` (`fixed`, default, or `after_completion`). The anchor is the first due
instant, not a last-completed time. Completion before that anchor is invalid.

**Fixed:** evaluate only the current anchor window `[occurrence,next_occurrence)`.
It is due if no nonvoided completion belongs to that window. A late completion
satisfies the current window and never changes the anchor. A completion exactly
on a boundary belongs to the new window. No backlog tasks or occurrence rows are
generated; missed windows remain derivable from retained definitions and events.

**After Completion:** before any completion, the anchor stays the one outstanding
deadline however late it becomes. Otherwise the latest nonvoided completion plus
one interval determines the deadline. A 14-day habit completed 60 days after its
anchor next becomes due on day 74. Backdated older events do not override a newer
completion. Voiding the latest event reveals the preceding valid cycle.

`DueState` returns one `due` boolean, `occurrence`, and `next_occurrence`. For Fixed,
`occurrence` is the current window start and `next_occurrence` is the next boundary.
For After Completion, both timestamps name the outstanding deadline, **including
when overdue**; no hypothetical next completion is invented. Before the anchor,
both are the anchor and due=false. If computing a required next boundary would
exceed year 9999, the API returns a range error, not an overflow or fake date.
No history scan is needed: hourly arithmetic is constant-time, calendar boundary
search is bounded/logarithmic, and skipped-date ties cannot generate backlog tasks.

Negative status returns the latest explicit confirmation and latest lapse (or
nulls), never a success boolean or inferred streak. A confirmation is a user
assertion, not proof that no lapse occurred in its period; overlapping reports
remain in history for later correction/analysis. Historical events are retrieved
separately rather than collapsed into a misleading clean-period result.

## Mutations and corrections

Create uses a caller-generated habit UUID; updates use `expected_revision` and
retain definition versions and UTC edit audit times. Events also retain the
definition revision known at recording (not guessed from backdated occurrence
time). Category is immutable so an old lapse cannot become
a completion by changing the habit. Archive retains data and prevents new events;
it does not erase history. Existing event retries are identity checks, not new
events, even after a correction or archival.

Status evaluates the current definition and ignores completions before its current
anchor. Edits may therefore change the present due state without rewriting old
events. Archived definitions remain readable and their raw schedule can still be
evaluated; future active lists/reminders must explicitly exclude archived habits.
Definition versions preserve past anchors/modes; no analytics are calculated now.

Record with the **same UUID and identical payload** returns the existing event;
the same UUID with a different payload conflicts. Recording time is server-owned
and is not part of the retry payload. One mutation cannot append multiple events
because of an acknowledgement retry. Different IDs are intentionally different
events (the host cannot infer whether two user actions are accidental duplicates).

Correction uses event ID, expected revision and `voided` true/false. It never
deletes or rewrites the original payload/time; restore is explicit. To fix an
incorrect timestamp/kind, void the original and record a new ID. Correction is
not editor undo/redo. No automatic uncertain mutation replay is implemented.

## Minimal versioned protocol

The M9 API adds the explicit **`habits.core`** capability, available only to the
bundled `graphdesk.habits` identity. `api.habits.request(request)` uses copied
serializable data, not Svelte stores, SQLite connections, SQL or filesystem APIs.
The shell-only transport invokes `habits_request` with session, extension ID and
API version 1. Each request is a strict `op`-tagged union:

| Operation | Payload | Result `type` |
| --- | --- | --- |
| `time` | `timezone,input:{kind:'civil',local:Gregorian YYYY-MM-DDTHH:mm:ss}` or `input:{kind:'instant',instant:UTC_seconds}` | `time` |
| `create` | `input:{id,definition}` | `habit` |
| `update` | `id,expected_revision,definition` | `habit` |
| `get` | `id` | `habit` |
| `list` | `after: UUID|null,limit` | `habits` |
| `query` | `filter:due/all/archived,after:UUID|null,limit,now` | `page` |
| `reminders` / `active_reminders` | `after:UUID|null,now` | `reminders` / `active_reminders` |
| `snooze_preview` | `guard:{habit_id,expected_revision,generation,occurrence},choice:{kind:'duration',seconds}` or `choice:{kind:'until',local}` | `snooze_preview`: `{requested_until,effective_until,resolution}` |
| `snooze` | `id:UUID,guard,choice,preview` (both choice and preview null for Cancel) | `snooze`: `{generation}` |
| `record` | `input:{id,habit_id,kind?,occurred_at,period_start,period_end}` | `event` |
| `correct` | `event_id,expected_revision,voided` | `event` |
| `events` | `habit_id,before:{occurred_at,id}|null,limit` | `events` |
| `status` | `id,now` | `status` |

Responses are `{type,data}`. Lists are keyset-paginated, not unbounded full-history
loads. Definitions use name, kind, nullable schedule and optional archived=false.

`list` remains the unfiltered compatibility read. The UI uses graph-wide `query`:
at most 90 candidates and `limit` (1..100) matches per call, one authoritative
evaluation instant, indexed latest-completion lookups, and `{habits,statuses,after,
exhausted,examined}`. SQLite archived predicates precede the matching result limit
inside a bounded primary-key range. Continuation advances past examined nonmatches;
zero matches do not imply exhaustion. No cache, scheduler, index or migration was
added. See [UI query/cursor/refresh details](habits-ui.md).

The M10.2 usability follow-up adds only the read-only `time` operation, gated like
other Habits reads. Its data is `{instant,local,timezone,resolution}` with normalized
Gregorian civil fields and exact/fold/gap resolution. Civil input reuses Jiff's
recurrence policy (earlier fold, exact-gap forward shift); instant input preserves
the supplied instant, including a later-fold side and seconds. Both local/UTC year
boundaries are validated. No recurrence, persisted history, schema or ACL change.
Schedules accept nullable `timezone` with the compatibility rules above. The
local-main-window `habits_timezone` Settings command returns `{system,resolved}`,
nullable when a named zone is unavailable. It neither mutates graphs nor exposes
timezone files to extensions.
Positive callers explicitly use kind=completion; omitted kind means lapse. Supply
null period fields except for negative confirmations. All expected revisions are
integer compare-and-set guards; stale edits conflict rather than overwrite.

Host revocation prevents captured APIs/late replies crossing disable or graph
switch. Rust independently enforces the active session, bundled ID, version and
enabled state under existing locks/transactions/main-window ACL. Dedicated narrow
editor forwarding preserves block history and recovery. Disabled data remains
in the graph for re-enable/restart; copies inherit it under normal graph-backup
semantics. M9's existing trusted-code/not-a-sandbox boundary still applies.

## Verification and remaining acceptance

Rust tests cover recurrence boundaries, fixed/after-completion overdue behavior,
clamping/leap years, IANA folds/gaps/half-hour/skipped-date cases, legacy UTC
compatibility, default/override snapshots, validation and extreme dates. Storage/
adapter tests cover persistence, isolation, duplicate retries, correction, CAS,
failure/rollback, enablement/session/ID/API/ACL guards and editor-history safety.
**Cargo is unavailable in this VM**, so these Rust tests must be compiled/run on
Fedora; independent SQLite and Node tests do not execute the Rust recurrence code.

After review/commit, on Fedora with pinned prerequisites:

```sh
cargo test --locked -p graph-core habits
cargo test --locked -p graphdesk-desktop habits
cargo test --locked --workspace
cargo test --locked --workspace --features tauri/custom-protocol
```

Use disposable migrated graphs/profile data for native checks:
enable Habits, create positive/negative definitions via the internal typed
contract/test harness, record events, retry the same IDs, void/restore, switch
A→B→A, disable/re-enable and close/restart. Confirm preservation of acknowledged
history, per-graph isolation, unchanged editor undo/recovery and no reminders/UI.
Do not use personal graphs or recovery to validate migrations/failure injection.
