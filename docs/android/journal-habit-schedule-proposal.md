# Journal scheduled habits — approved design (AND-JOURNAL-05)

The local implementation uses a bounded, read-only shared-core query and a
session-scoped Android FFI wrapper. No storage migration is required. Native
acceptance remains pending.

`mobile_habits` currently pages the Habits management list (30 per page) and
returns `due` and `next` evaluated at server-side `now`. It drops the current
`occurrence` and cannot answer which habits belong to an arbitrary Journal day.
Android should not scan those pages, replay reports, or duplicate the core
recurrence algorithm. Negative habits do not expose positive due state.

## Implemented first slice

- Title the optional section **Scheduled habits**; keep it off by default.
  Show only active, scheduled positive habits when the Habits extension is
  enabled. No empty heading; links open the existing Habits destination. No
  completion, snooze or notification actions in Journal.
- Android provides the displayed civil day's start and exclusive next start
  as instants in the user's local zone, using the existing DST-aware boundary
  helper. Jalali/Gregorian only changes display; the recurrence engine still
  applies each schedule's configured zone. Use an explicit evaluation instant:
  now for Today/future; just before end-of-day for past days, and no completion
  after that instant in the historical evaluation.
- Return one row per habit: prefer the core current occurrence when inside
  the day, otherwise the next occurrence when inside the day. Do not copy
  overdue habits into unrelated days or claim a complete occurrence ledger for
  hourly schedules. Use “Scheduled” or (Today only, when the shown current
  occurrence is due at evaluation time) “Due”; no historical completion badge
  and no snooze/notification status. Historical rows use current definitions
  and valid reports as of the cutoff, not historical definition snapshots.
  Future rows are projections and may change with completion.
- Return a bounded preview ordered by occurrence then ID. Apply the candidate
  limit before schedule evaluation, cap indexed completion-history reads, and
  label incomplete results rather than imply full coverage. The Journal links
  to Habits rather than automatically paging or scanning remaining candidates.
  Keep the extension/session guard; query only for visible, idle days after
  first paint, only when enabled in Journal settings. Invalidate on habit
  changes, date/zone change and graph switch; no history prefetch per habit.

Required before acceptance: fixed and after-completion recurrence, cutoff and
voided-event rules, DST/zone and Jalali parity, extension disabled, exclusion of
negative/archived habits, paging bounds, stale session and cold-start tracing.
