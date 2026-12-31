# M10.2 minimal Habits interface

Enable **Habits** in Settings → Extensions for each graph. Navigation appears only
after activation; disabling removes navigation, not definitions or history. Existing
enablement choices are unchanged. No migrations, dependencies, reminders, services,
analytics, editor-store access or new IPC commands are introduced. The scoped
protocol now additionally provides the read-only `query` operation below.

## Use

- **Due and negative** shows due positive habits and active negative habits.
  **All active** includes future/satisfied positive habits; **Archived** retains
  access to archived definitions/history. Filters cover the graph, not just a
  previously fetched page. Reads return at most 30 matches after examining at most
  90 candidates by default. Each action automatically follows empty batches for
  up to three sequential calls, stopping at the first matches, exhaustion or error.
  **Continue** grants a fresh bounded budget when the search is incomplete; remaining
  candidates are explicitly disclosed, never presented as final emptiness. Only
  one result batch is retained. First page / Refresh starts over with a new
  evaluation instant. There are no accumulated missed-occurrence tasks.
- **New habit** chooses positive/negative. Positive schedules default to Fixed,
  snapshot the adapter-resolved Settings/System IANA zone, and show interval/mode
  and first-occurrence previews before save. Negative definitions have no schedule,
  due status or reminders. Kind is immutable. Row action menus expose Edit,
  History, Archive/Unarchive and explicit-time entry; the primary event action
  stays visible. Creation/editing and history now use context-preserving desktop
  side panels and modal full-width narrow sheets. Single-instant desktop entry
  can use an anchored form, with **Expand entry** retaining the same mounted draft.
  Confirmation boundaries always use the panel. See [Batch B](habits-interactions.md)
  for ownership, keyboard behavior, limitations and current synthetic evidence.
- Date/time entry defaults to labeled **Year / Month / Day / Time** controls.
  Gregorian/Jalali follows the display preference independently of language;
  each field also permits a deliberate presentation-calendar override. Existing
  calendar helpers handle date conversion and Persian/Arabic digits. Time is a
  24-hour clock, with optional seconds. Seconds on existing values are retained.
  Monthly/yearly recurrence remains Gregorian, not Jalali.
- Rust/Jiff resolves civil input in the explicit IANA zone: folds choose the
  earlier instant and gaps shift forward by their exact size. A localized notice
  and actual resolved time explain ambiguity/adjustment. No machine-local JS
  interpretation or frontend timezone-resolution algorithm is used. Invalid or
  unavailable zones fail visibly; there is no UTC/System substitution.
- **Advanced**, collapsed by default, accepts offset-bearing Gregorian ISO input,
  e.g. `2026-11-09T09:00:00+03:30`. It preserves either fold side exactly. An offset
  inconsistent with the named zone can produce a different local clock in the
  preview: review it before saving. Opening/saving unchanged definitions and
  switching calendar or Normal/Advanced preserve the instant, including seconds
  and later-fold anchors. Changing only the schedule zone also preserves the
  instant; deliberately edit date/time to request a different anchor. Unsupported
  Jalali dates show a contextual message and remain accessible via Gregorian or
  Advanced without rewriting the instant. No supported-year range is shown up front.
- **Complete** records positive completions. **Record lapse** defaults to lapse;
  negative events can instead explicitly confirm a completed half-open period.
  Event time initially means now; past entries are deliberate, future entries fail.
  **Now** explicitly resets event time once; it never ticks over edited input.
  Positive entry defaults to the habit's zone. Negative entry/confirmation periods
  default to the resolved user timezone. An explicit interpretation-zone override
  is available for events; it changes entry/display only, not stored definitions
  or historical event interpretation. History continues to use the positive
  schedule zone or UTC for negative events. Missing reports are unknown, not success.
- Details show 20 events per keyset page, with Latest/Older controls. **Void** and
  **Restore** change only correction state under the displayed revision. To correct
  time/kind, explicitly void the original and record a replacement; this is not an
  atomic compound action and original payloads remain retained. Archived habits
  retain history, allow correction/restoration, and reject new events.

## In-app due reminders — M10.3

The Sidebar shows **active positive-habit reminders** (due and not snoozed) for
the enabled active graph, including while Journal is open. An acknowledged zero hides the badge
without changing the reserved space. Loading, stale, failed and unconfirmed
counts are not represented as zero. Sidebar selection opens the existing Due
and negative view. Due positive rows show their occurrence time; All active
also shows upcoming positive rows. Times use the saved schedule zone and current
display calendar. Negative and archived habits do not contribute to the count.

Reminders are derived on open/restart from saved definitions, acknowledged event
state and graph-local Snooze. There is no delivery or dismissal log. Fixed
occurrence boundaries and After Completion deadlines are
evaluated by Rust's existing `due_state`. After Completion stays due until a
completion is acknowledged (or the definition/event state is explicitly
reconciled). No backlog of missed recurrences is generated. Snoozed habits are
still due, stay in the Due view, and can be completed normally.

Choose **Snooze** in a due positive habit's row menu. Pick 15 minutes, 30 minutes,
1 hour, 3 hours, a custom elapsed duration, or a local **Custom Until** date and
time. The picker uses the habit's schedule timezone and current Gregorian/Jalali
display preference, with the same gap/fold handling as other Habits workflows.
Custom Duration takes whole minutes (1–43,200); Custom Until is limited to 30
elapsed days. The app remembers the last submitted option, not the date, duration
value or habit, through its existing private preferences.
Review the effective local expiration before saving, especially when the next
Fixed occurrence shortens it. The row then shows the localized Snoozed deadline;
**Cancel Snooze** in the row menu restores the reminder if still due. The storage
and [expiry/rollback rules](habits-core.md#persistent-snooze) are authoritative.

The Habits-specific scheduler in `reminders.ts` is mounted by the App for the
active `habits.core` lease, independent of panel visibility. Graph switch,
disable and unmount dispose the timer and wake listeners, and invalidate replies.
It schedules the earlier of the next Rust deadline and a **five-minute**
reconciliation fallback. Focus, pageshow and visibility return provide wake hints
(ordinary hints coalesce, with a 30-second minimum age; detected clock movement
or an expired deadline bypasses it). Wall versus monotonic elapsed time detects
observable jumps; after delayed wake the scheduler reads at current time rather
than stepping through missed boundaries. Sleeping/throttled WebViews may update
only when execution resumes. A fresh time summary wakes the existing visible
list query when idle, not while editing, stopped or showing a read failure.

One timer and one physical reminder IPC are allowed per lease. A slow request
marks the count unavailable after 10 seconds; the scheduler does not start
duplicate reads while that IPC remains outstanding. Failures retain any previous
nonzero count as stale; later lifecycle hints or the fallback can reconcile once
the read settles. Before dispatching a mutation, suspend reminder queries and
invalidate partial results. Create/edit/archive/unarchive, completion and event
corrections and Snooze/Cancel trigger a new summary after acknowledgement. Failed/uncertain writes
keep the last known count, marked unconfirmed; a successful same-request retry
or explicit reload with acknowledged data releases the hold. A failed explicit
reload does not clear the hold. No mutation replay is added.

`active_reminders { after, now }` uses the existing session/enablement/capability
checks and returns only `{ active_count, next_transition, after, exhausted }`.
It adds an indexed Snooze lookup per due candidate; Snooze expiry uses the same
timer as recurrence transitions. Each call
uses the configured candidate window plus lookahead (default 90 + 1), seeks by
graph/UUID and uses indexed completion endpoints, including the first completion
that can become eligible after clock rollback. It does not load event history.
An exact total requires visiting all candidate windows: O(number of habits)
overall plus indexed event probes and existing recurrence work. Frontend memory
is constant, and pages are paced at 100 ms with a common evaluation instant;
partial or already-expired totals are never published. Pages are individually
transactional, not one multi-page database snapshot. In-app changes invalidate
the scan; concurrent out-of-process graph editing is unsupported. Very large
graphs may take longer to publish a current total, particularly across a deadline.

No generic scheduler or background service is used. Permanent Dismiss/Skip and
analytics remain out of scope.
See [M10.3 manual scenarios](manual-acceptance.md#m103--in-app-habit-reminders).

## Optional desktop notifications

Enable **Send desktop notifications for this habit** in a positive habit's
form. New and existing habits default off. Settings → **Habit desktop
notifications** controls whether to show habit names (default off) and when to
show system notifications (**Always**, or **Only when GraphDesk is not focused**).
Individual names are opt-in and may appear on the lock screen. Grouped notices
never contain habit or graph names. GraphDesk does not prompt for notification
permission at startup; GNOME's per-app notifications and Do Not Disturb remain
under system control. A detected unavailable service is explained in Settings.
The desktop plugin cannot read GNOME's per-app suppression or DND settings.

Only the active enabled graph is considered while GraphDesk runs. Focus policy
uses the native main window's focus state, not web document visibility or a
guess about minimization. Losing focus triggers a fresh scan and groups eligible
pending reminders, dropping invalid opportunities; the in-app count is unchanged
by notification policy. Closed GraphDesk has no scheduled delivery. The same
timer and five-minute fallback handle startup, recurrence, Snooze expiry, resume,
and clock changes. Only an exhausted, current scan can offer a native batch.
Startup and graph activation send one generic summary for the full eligible set,
even when it spans many pages; there is no later notification for overflow. The
Sidebar count is exact and independent. If stored preferences cannot be read,
Settings shows safe fallback values (Always, names off) with a warning, while
delivery is paused rather than guessing the user's saved policy. See
[deduplication semantics](habits-core.md#native-notification-delivery).

Tauri notification 2.7.0 is the first release containing both desktop click
support (introduced in 2.6) and the GNOME D-Bus lifetime fix. Its MSRV is Rust
1.90 and it uses Tauri 2.12; this project uses Rust 1.99.1 and Tauri 2.12.5.
Delivery is Rust-only: no notification plugin IPC capability is granted to the
WebView. A reported tap on a notification from the current enabled graph session
raises the main window and uses the ordinary guarded route to Habits Due; it does
not bypass editor flush, composition, forms, or stale-session checks. If the
desktop does not forward taps (which depends on the notification server), the
notification is informational only. Compositors may also decline window focus.
No mobile scheduling is added.

## Insights — M10.4.2

Insights sits next to Due and negative, All active, and Archived inside Habits.
The Sidebar reminder continues to open Due. Insights uses compact rows with
positive/negative and archive labels, saved-zone dates and separate metric
groups for Fixed Schedule and After Completion. A historically mixed-mode
habit can show both groups. Fixed counts and rates use finalized windows only;
streaks are scoped to the chosen period. Negative habits show Time since last
recorded lapse (including reports before the selected period), or No lapse
recorded, and the count of recorded lapses in the period. No report implies no
confirmed success. No graph-wide score or cross-habit aggregate is shown.

Choose 7D, 30D (default for a new lease), 90D, 1Y, or Custom. Custom uses the
shared civil-date fields with the Gregorian or Jalali preference; Apply
validates both inclusive endpoints, their order, and the 3,660-day limit.
Unapplied fields don't change the current results. Changing display calendar
relabels the same dates; it does not alter the reporting interval. Rust resolves
each habit's boundaries in its saved IANA zone. Values and elapsed durations
are localized in English/Persian; mixed names, civil dates and zone IDs are
direction-isolated. Native buttons expose selection and support keyboard use.
Opening Custom focuses its first field, Apply returns focus to Custom, and page
navigation focuses the Insights heading. Draft and uncertain-write guards apply
to view navigation just as they do to the other Habits workflows.

One requested page replaces the previous page (at most eight rows); no event
history is downloaded. Loading, empty graph, no eligible metrics, and no
activity are distinct from a failed read or an incomplete row. Zero results
remain visible. Incomplete rows show no statistics and suggest a shorter range
or a manual Retry; other complete rows remain usable. A failed continuation
keeps the previous page and Retry reuses the failed cursor. Insights reads only
while visible: entering, applying a period, paging, explicit refresh/retry, or
an acknowledged local mutation. Obsolete reads cannot install results after a
period, view, graph, or lease change. No scheduler is added; use Refresh insights
to update live elapsed times or catch external edits.

## Individual analytics and timeliness — M10.4.3

Choose a habit name in Insights to open its analytics. Back to Insights returns
to the same page and focuses the habit if it is still there; changing the
period in detail instead returns to the first overview page with the new period.
Archived habits are supported. An inaccessible habit or incomplete result
shows no totals; use Retry, a narrower range, or Back. Opening and returning
refresh the visible read; Journal and hidden views do not poll.

The positive Activity Calendar separates finalized completed and missed Fixed
occurrences, the live occurrence (open or completed), future civil dates, and
dates with no eligible activity. After Completion shows completed cycle counts
without inventing missed dates. Days can have multiple states and counts; use a
date button to read the details. The calendar pages through 35 civil dates at a
time. The negative timeline lists recorded lapses with zoned dates and times,
20 at a time; unreported days are not successes. Current delay and elapsed time
since the latest lapse are measured at refresh, not at the selected end date.
If both historical modes were active during the selection, separate groups and
a schedule-change note explain the difference.

In the positive habit form, **Explicit due clock** is optional; it never changes
recurrence or reminders. Once a completion is acknowledged, an inline question
appears only when Rust confirms the recorded definition had an explicit clock
and the event is still eligible and unanswered. The prompt identifies the habit
and shows when the completion occurred, not when it was saved. On time or Late
saves a separate answer; Skip, closing, or leaving without an answer does not
write one. To inspect or change an answer, choose **Timeliness** on the
completion in History. An
explicit Set Unknown advances the answer revision; an unanswered event remains
at revision zero. Voided events retain any saved answer for inspection but cannot
be edited or contribute; restore makes a previously eligible answer count again.
If a save is not confirmed, the last confirmed answer and unconfirmed attempt
are labeled separately; reload before trying again. The completion itself is
already saved independently. An unavailable streak shows Not applicable, while
zero remains visible and Unknown is never inferred to be On time. See the
[authoritative metric and query definitions](habits-analytics.md).

## Boundaries and recovery

`src/lib/habits/` owns the renderer, forms, calendar adapter and controllers. The
bundled definition contributes only a bounded navigation/view marker through M9.
The generic view contract has **not** become a form/list/plugin framework. The shell
selects this renderer by the trusted bundled ID and gives it only the host's captured
`habits.core` lease. It receives no raw invoke, SQL, filesystem or editor handles.
The host and Rust retain session/enablement/capability protections. The only settings
read in the host-owned forms is the existing resolved-timezone command.

The existing scoped Habits API includes the read-only `time` operation:
`{op:'time',timezone,input:{kind:'civil',local:'YYYY-MM-DDTHH:mm:ss'}}` or
`input:{kind:'instant',instant:UTC_seconds}`. It returns `{type:'time',data:{instant,
local,timezone,resolution}}`, where resolution is exact/fold/gap. Instant input
does not round-trip through civil disambiguation. This reuses the recurrence
resolver and active graph/session/enablement/capability/window/origin protections;
there is no new Tauri command, general privileged service or storage field.

Conversions debounce finalized input for 200 ms, with one request in flight and
one coalesced trailing request. Save is disabled (and checked again on submit)
while conversion is pending, invalid, composing or stale. Generation/lifetime
checks reject late replies, including after graph/form disposal. Ten-second
conversion timeouts allow explicit retry; they are read-only, not uncertain
mutations. Input is retained on failure, and ordinary successful conversion does
not normalize digits or append seconds under the caret. Calendar changes during
composition are deferred. Invalid drafts must be resolved before switching modes;
this prevents silently replacing a draft with the previous accepted instant.

One operation runs at a time; displayed mutations require acknowledgement. A ten
second response timeout does not cancel a SQLite operation. Failed/uncertain
mutations retain the original copied request, IDs and expected revisions. **Retry
same mutation** is explicit: create/record use existing identity checks; update and
correction retries retain CAS guards and may conflict after a lost acknowledgement.
There is no automatic replay or overwrite. **Stop retrying and reload (discard
form)** asks for confirmation, then explicitly abandons that retry/input and reads current definitions/history;
it does not roll back a possibly committed operation. Review before another edit.

Open forms, composition, in-flight work and uncertain mutations block normal
navigation/graph switch/close. Escape/Cancel offers explicit discard or continued
editing and restores focus. Input remains mounted on errors; submission is disabled
while a mutation needs resolution. Forms are **not private text recovery drafts**;
forced termination can lose unsaved form input and retained retry IDs. Do not force
quit to resolve an uncertain outcome. Existing editor departure/save guards remain
in force; the main editor is not remounted for this feature.

Graph-wide `query` takes `{filter:'due'|'all'|'archived',after:UUID|null,limit,now}`.
Rust returns `{type:'page',data:{habits,statuses,after,exhausted,examined}}`.
UUID ascending is the unique deterministic key. A primary-key seek reads at most
91 IDs (90 candidates plus existence lookahead); SQLite applies the stored archived
predicate inside that key range before matching-result limits. Rust evaluates due
positives with `due_state` and the existing indexed latest nonvoid completion,
never event histories. Negative rows have no due state. No schema/index addition
is required: even sparse archived predicates scan only the bounded ID window.
The returned cursor is the last examined candidate, including nonmatches, not
necessarily the last returned habit. `exhausted` is independent of match count.
One read transaction keeps each response coherent; this is not a multi-request
database snapshot. Concurrent external edits can change membership across pages;
Refresh starts a new cycle. Unchanged datasets have no skipped/duplicate matches.

The controller uses one explicit `now` throughout a cycle, coalesces rapid filter
actions to one in-flight read plus one latest intent, and discards obsolete replies.
Filter/lease changes reset pagination. Failed reads retain the acknowledged batch
as stale (old-filter rows are not displayed under a new filter); Continue is blocked
until refresh succeeds. Acknowledged mutations restart the filtered query, without
splicing/sorting returned definitions into its cursor. Details/history stay usable
when the selected habit leaves the list. A failed reconciliation read is a stale
read error, not an uncertain mutation and never triggers replay.

There is one 60-second refresh timer for one bounded search, paused for hidden
documents/forms/disabled controls. It discovers newly due habits outside the old
result page; searches exceeding the empty-scan budget require Continue. No per-row polling, history
scanning or definition refresh on keystrokes occurs. Disposal rejects late replies
and clears graph-owned state; disable/re-enable receives a fresh lease/controller.
Each mounted Habits view now owns one initial-scan intent. The existing enabled
effect consumes it after the navigation/composition lock releases, then calls the
same bounded controller load. Mount does not also load. Consumption occurs before
the request: later unlocks cannot duplicate initialization, renew a scan budget,
resume Stop or automatically retry an error. Destruction invalidates the intent
and controller; a new graph/lease gets a new view. Existing explicit Retry,
Continue/Refresh and periodic-refresh behavior are unchanged. This does not bypass
dirty-form, uncertain-mutation or App departure guards. See the
[startup correction and regression evidence](habits-surface-followup.md#initial-scan-lifecycle-correction--2026-11-12).
Historical list/history presentation still uses Intl, whose timezone database can
differ from Rust/Jiff. Form conversion and its resolved preview are now entirely
Rust-authoritative; native verification is still required.

### Developer query configuration

`config/advanced.yml` is the single source for Habits query tuning. Rebuild **both
Rust and frontend** after edits (restart a running Vite process). No settings UI,
runtime reads/watchers, environment overrides or per-user configuration exist.
Standalone Cargo builds/tests/examples generate constants into Cargo's `OUT_DIR`;
Vite embeds a frozen numeric module. Frontend checks and Node tests resolve the
same repository configuration directly; no generated source needs to exist first.
No dependencies were added. Two small restricted-YAML readers (Rust/Node) share
an acceptance corpus; this is not a generic configuration system.

Configuration/controller regressions run with `npm run test:editor`; the Rust
corpus runs with `cargo test --locked -p graph-core advanced_config_tests`.
Run `node --test tests/advanced-integration.test.mjs` with the pinned Cargo on PATH
for disposable same-copy incremental Rust query, Vite/controller and production
bundle checks (defaults → nondefault → invalid → defaults, without cleaning).
It includes invalid-build failures and uses project dependencies
and ignored build artifacts, installs nothing, and never launches a GUI.

Required structure is exactly `habits:`, then two-space `query:`, then four-space
integer leaves, in any leaf order. Blank lines and `#` comments are supported;
comments after values require ASCII spaces/tabs. Only ASCII spaces/tabs are
trimmed at line ends; tabs cannot replace required indentation or the single
space after a leaf's colon. LF and CRLF are supported. BOM/NEL within or following
integer scalars (including before comments) are rejected, not silently stripped.
Only unsigned decimal integer scalars
are accepted: no quoted values, tags, anchors, aliases, flow syntax or documents.
Missing, duplicate and unknown keys or invalid values fail builds clearly, without
fallbacks. Bounds are conservative and deliberately preserve the old native work
ceiling:

| Key under `habits.query` | Default | Allowed |
| --- | --- | --- |
| `candidates_per_request` | 90 | 1–90 |
| `auto_scan_requests` | 3 | 1–5 |
| `results_per_page` | 30 | 1–candidates_per_request (≤ 90; nominal cap 100) |

Thus effective results are at most 90, and each action examines at most 450
candidates (plus one existence-lookahead ID per call). Rust independently enforces
its original 1–100 request validation, caps query results to the configured page
size and bounds the candidate SQL window. A modified frontend cannot bypass these
limits; IPC shapes and list/event-history limits are unchanged. Golden default
fixture membership/cursors remain independent of configuration readers.

During scanning, localized status and **Stop search** are available to keyboard
users. Stop invalidates replies, waits for the outstanding call to settle, and
retains the last acknowledged cursor/results. Continue resumes that checkpoint
with the same evaluation instant; ignored replies are reread, not skipped. A
queued newer filter starts at its own first candidate. Read errors and missing or
nonadvancing cursors stop without retries; acknowledged rows remain stale until
Refresh. No terminal empty state appears between requests or at budget exhaustion.

## Evidence and disposable Fedora acceptance

Historical operator report: M10.1 passed 21 graph-core and four desktop Habits tests,
existing `graphdesk test` checks and a basic two-graph/Tally/restart trial. These
are not evidence for this UI revision. Current agent checks are in [testing](testing.md).
Synthetic IPC/WebKitGTK and SQLite fixtures are not native Fedora/Wayland/IME or
Rust production-protocol acceptance. No updated native binary has been built here.

On Fedora, use pinned prerequisites and a fresh disposable XDG profile/two graphs:

1. Run frontend check/build/editor/schema tests, locked Habits core/desktop tests,
   then both locked workspace configurations (including `tauri/custom-protocol`)
   and rebuild Tauri. Do not install/repair tooling as part of this checklist.
2. Enable Habits in A. Create Fixed and After Completion positives and a negative.
   Check resolved zone, ordinary date/time input, past/future validation, Gregorian/Jalali,
   monthly disclosure, Light/Dark, RTL, narrow layout and real keyboard/IME/focus.
3. Exercise NY folds/gaps, Lord Howe's half-hour gap and seconds: save an unchanged
   later-fold anchor, switch Normal/Advanced/calendars and change zone only, checking
   exact UTC preservation. Deliberate civil edits choose the earlier fold or shift
   gaps with a clear notice. Try an unsupported Jalali date and use Gregorian/Advanced.
   Complete a positive; record lapse/confirmation in the resolved/overridden zone.
   Use Now, edit the time and verify it stays edited. Test slow/failed conversion:
   no stale Save or input replacement, explicit retry, no machine-zone fallback.
   Void/restore, then void-and-replace an incorrect event. Archive: no new events;
   unarchive: history retained. Browse more than 20 events/30 habits with cursors.
4. Verify Fixed only exposes the current window after missed intervals; After
   Completion follows the latest nonvoid completion, including a late completion.
   Leave open across a due boundary and background/foreground it. Negatives must
   never acquire deadlines, overdue styling or reminders.
5. Try dirty-form departure/normal close, Escape/discard/focus return and a
   disposable writer-lock error. Retain input, avoid duplicate submissions, release
   the lock and explicitly retry/reload. Never inject failure into personal data.
6. A→B→A: B starts independently disabled, no A data; enabling B starts empty.
   Disable/re-enable A: data retained. Close normally/restart and verify exact
   definitions, zones, revisions, events, correction state and per-graph enablement.
   Verify existing editor save/undo/recovery guards. Inspect closed disposable
   graphs with SQLite integrity/foreign-key checks using normal backup precautions.

Record source/binary hashes, Fedora/WebKit/compositor details and pass/fail/not-tested.
Native acceptance remains open until this rebuilt revision passes those steps.

### Disposable Fedora filtering acceptance

- Rebuild and run both locked Rust workspace configurations; use a fresh disposable
  profile and two graphs, not personal data. No tooling repair/install is implied.
- Generate the three [real-core acceptance graphs](habits-acceptance.md) rather
  than manually seeding hundreds of definitions. Check all three filters,
  automatic empty-batch scanning, budget pause/resume, Stop, exhaustion and no duplicate/skipped matches without
  writes. Negatives never show deadlines.
- Cross a due boundary, then Refresh; complete/void/restore and archive/unarchive.
  Verify matching membership, retained details/history and unchanged calendar,
  timezone, Fixed and After Completion behavior.
- Try rapid filter clicks, a disposable read-lock failure, graph switch and disable/
  re-enable; check stale/error/loading labels, dirty forms, RTL and keyboard focus.
  Confirm hidden/form pause and restart retention. Synthetic IPC is not native acceptance.
