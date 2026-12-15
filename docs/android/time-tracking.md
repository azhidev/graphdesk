# Native Android Time Tracking v1

Opening a graph lands on **Journal**. Use **Time Tracking** in the bottom
navigation to open the tracker. Use the graph name in the header to switch
graphs and **Pages** to open the original note. Its **Graph details** action
shows the graph, page and block IDs. Add an activity once, then use
**Start** next to its name. **Running** shows the local start time and an **End**
action for each open interval. Ending one activity does not affect the others.
Tap either action to use the current time. To use an earlier time, hold the
action or tap **Time** beside it. **5 minutes ago** and **10 minutes ago** are
relative to when the picker opened. **Custom date and time** uses the app's
calendar and the tracker's local time zone. Choose a **Date** and **Time**
with the calendar and 24-hour clock, or type the date and time directly for
second or millisecond precision. Review the exact date, time and UTC offset
before tapping **Save**. Cancel leaves the interval unchanged.
A manual time cannot be in the future, and a manual end cannot precede the
stored start. The next local date is valid for overnight work.
Use the graph name from any main destination. A running activity stays with its original
graph and continues when the app or graph is closed. An unfinished form or an
unresolved write must be handled before switching.

Open **History** from the tracker to see completed intervals grouped by their
local start date, newest start first. Each row shows the elapsed duration.
Rows that cross midnight or a time-zone offset change show both full timestamps.
Use **Add missed interval** and select an activity to log time manually. Use
**Edit** on a running or completed interval to correct its times. Give the start
and end their own dates for overnight work.
Use the time zone shown on screen; an ambiguous local time requires choosing
the UTC offset, and a skipped local time is rejected. Edits take effect only
after **Save**; canceling the form does not write. An earlier end and a second
open interval for the same activity are rejected.

## Monthly stats

Open **Stats** from Time Tracking to see completed time for the current graph.
Move to previous months or return to **This month**. Use **All activities** to
filter the total, daily chart, and breakdown. Each interval contributes its
elapsed time independently, including simultaneous activities. An interval
crossing midnight contributes only the part inside each day and month. Running
timers appear as a separate elapsed total for the current month.

Choose **Gregorian**, **Solar Hijri**, or **Follow language** under
**Appearance → Calendar**. The choice controls monthly report boundaries,
tracker and history dates, and the dates used to enter or edit an interval.
Both calendars use the same elapsed-time calculations and stored instants.
An open interval form keeps its calendar until saved or closed, so changing
preferences cannot reinterpret a partially entered date.

In **Report settings**, choose a fixed zone such as `Asia/Tehran`, or use the
device zone. The tracker uses device-local time. Reports read existing
intervals without a database upgrade.

## Tracked time in Journal

Journal shows a collapsed **Tracked time** section under the date when that day
has completed intervals in the active graph. Expand it to see the activities
and their start, end and elapsed time. The section uses the time zone selected
in Monthly stats, including the device time zone when that setting is selected.
For example, 23:30 to 00:30 appears as 30 minutes on each date. Open a date from
the Journal calendar to see its tracked time even if it has no saved notes.

## Storage and upgrade

- Migration `011_time_tracking.sql` adds the activity, interval, and request
  tables in the graph's own SQLite file. It does not rewrite notes or IDs.
  A partial unique index enforces one open interval per activity; a `CHECK`
  rejects a reversed range. Times are Unix epoch milliseconds, displayed as
  local date and time. No timer service runs in the background.
- The Android catalog now opens recognized version 10 or 11 graphs, including
  the old fixed-path graph that can be adopted into the catalog. The existing
  graph identity and exact migration history are checked again under the writer
  lock before applying 011 transactionally. Missing, swapped, or incompatible
  graphs are not reseeded. The desktop uses the same migration registry; its
  explicit-upgrade policy for remembered graphs is unchanged. An older build
  that does not understand schema 11 cannot open an upgraded file.
- Tracker reads and mutations use the active graph session. The mutation and
  its request ID commit together. Replaying the same ID and payload reads
  current state without reapplying the mutation, even for a duplicate Start
  that originally did nothing. End and corrections target a specific interval
  and revision, rather than whichever interval happens to be open. A lost
  response can be retried exactly while the screen retains the intent. If the
  user leaves without retrying, reopening reads the committed database, as
  does an app restart. Neither restores unsaved form input.

## Device verification procedure (not requested)

Use a disposable installation on an authorized ARM64 device. Build and run the
[Android checks](README.md#physical-device-verification), including the
instrumentation suite. See AND-007 and AND-008 in the
[manual acceptance registry](../manual-acceptance.md#android-time-tracking-v1).
For an upgrade, first create an Android graph with the
previous APK, save a mixed-script note and record the three IDs. Install the new
APK in place with compatible signing; verify the note and IDs before using the
tracker. Start two activities, end one, force-stop and relaunch to check the
remaining runner and completed history. Add an overnight interval, cancel one
correction, save another, and try a reversed range and a second open interval.
Open a second graph and verify its tracker is empty. Do not clear private app
data to repair an open failure. See [recorded checks](../testing.md#android-time-tracking-v1).
