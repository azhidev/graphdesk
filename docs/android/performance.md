# Android cold-start and Journal performance evidence guide

This guide defines how to **measure** early-session responsiveness for
`AND-PERF-02` and the controlled Journal scrolling behavior for
`AND-JOURNAL-01`/`AND-JOURNAL-02`. It is a measurement procedure, not a manual
acceptance request. Status stays in the [Android roadmap](roadmap.md), and any
human/device outcomes belong only in the
[canonical manual acceptance registry](../manual-acceptance.md).

No trace has been captured for v17. Android tooling, device and
instrumentation execution are unavailable in the development guest, so this
guide and the source trace markers do not establish an FPS, jank or latency
result. Do not report a performance improvement until before/after runs on the
same device, graph and build conditions are compared.

## What is instrumented (measurement only)

`AndroidGraph` wraps synchronous native reads performed inside the serialized
library gate with fixed `android.os.Trace` sections. Labels contain no dates,
titles, graph/page IDs or block text. These slices exclude lock wait and do not
change threading, persistence or cache behavior:

| Trace slice | Native call phase |
| --- | --- |
| `Journal.libraryOpen` | First `GraphLibrary.open` (one-time handle open) |
| `Journal.state` | Startup library state snapshot |
| `Journal.openGraph` | Activating a graph/session |
| `Journal.drafts` | Legacy draft list read |
| `Journal.recoveryEdits` | Journal recovery-edit list read |
| `Journal.blockDrafts` | Journal block-draft list read |
| `Journal.outline` | Anchor day/page outline read |
| `Journal.linkHint` | Related Pages existence probe |
| `Journal.backlinks` | Expanded Related Pages read |
| `Journal.prefetch` | Older-day Journal history batch |
| `Journal.timeSummary` | Today's tracked-time summary |
| `Journal.timeDetails` | Expanded tracked-time intervals |

Display and layout work is not wrapped in these labels. Separate **first-frame
work**, **first-gesture work**, **main-thread layout/text/measure**, **GC** and
**native gate wait** by correlating the slices above with Perfetto's Compose
frame tracks, `FrameTimeline`, `sched` and ART/GC events.

The source also defers optional work without artificial delays:

- Four-day Journal history prefetch waits until the anchor day is loaded, the
  list has laid-out items and is not scrolling, plus one frame.
- Each day's tracked-time summary waits until an item from that day is visible
  and the list is idle, plus one frame. These initial waits can expire together;
  neither guarantees a completed draw or a quiet first gesture. Later batches
  can run during scrolling. Compare the first reveal and the fifth separately.
- Opening the navigation drawer may prefetch Pages in the background; this must
  not delay the drawer or first frame. Repeated Pages visits reuse the
  session-scoped cache while a refresh runs, and creating a page/journal or
  changing graph/session invalidates it.
- Today's icon-only Calendar/Filter/Today tools, navigation-destination
  skeletons and destination slides are presentation changes; do not infer their
  cost from a debug trace alone.

## Prerequisites and data safety

Use the authorized disposable test device and a disposable synthetic graph
created for the measurement run; never use personal notes, production
credentials or a user's normal install. Follow the host build and physical
device boundaries in the
[Android README](README.md#build-on-a-provisioned-host) and
[physical-device verification](README.md#physical-device-verification). Do not
change signing, device settings, networking or app data on a device you do not
own.

Before the run, record:

- source SHA (`git rev-parse HEAD`) and whether the working tree is dirty; for a
  dirty tree, record the diff hash rather than leaving it ambiguous;
- build variant, Gradle/AGP/Kotlin versions, APK SHA-256 and `versionCode`;
- device model/codename, Android version/API, display refresh rate, density and
  font scale, locale and layout direction;
- the synthetic graph fixture: seeded day count, block/row counts and whether
  days are short or long, plus the app's compile/dexopt state.

Keep generated `.pftrace` and text reports under an untracked evidence folder
(for example `test-artifacts/android-perf-<date>/`); do not commit them or put
graph content in the repository.

## Builds to compare

For [AND-018](../manual-acceptance.md#android-v17), **finish v16 (`5290531`)
before updating** to v17. Use the same signed internal debug variant, phone,
refresh rate, keyboard, locale, font scale, graph and Today with at least five
populated earlier days. Avoid midnight, thermal throttling and active timers.
Keep the first post-install run separate. Run at least three cold/warm pairs
per version. Record medians and ranges, not just the smoothest run. Do not
downgrade or clear storage. If already upgraded without a baseline, report v17
only. Verify `adb shell dumpsys package org.graphdesk.android | grep versionCode`
before and after `adb install -r <signed-v17.apk>`; stop on mismatch or failure.

The repository's internal workflow builds the **debug** APK, which is useful for
finding code paths and native gate contention but includes debug Compose/build
overhead and debuggable ART behavior. Only as a separate follow-up, if available,
compare it with a release/profile-equivalent
build produced by the existing approved build process on the provisioned host.
Do not add a benchmark module, dependency or signing configuration just to run
this measurement.

For each build variant:

1. Install the APK with `adb install -r <apk>` on the disposable device. Do not
   clear an existing graph to "fix" installation; use a fresh disposable install
   only when the fixture requires it.
2. Confirm the synthetic fixture opens and note the package's current ART
   compilation state (see the compilation check below).
3. Run the same scripted scenario on the same device and fixture for every
   variant; do not compare different days, languages, densities or graph sizes.

## Scenario to record

Use one fixed script for every trace:

1. Start from a stopped process (`adb shell am force-stop org.graphdesk.android`).
2. Launch `org.graphdesk.android/.MainActivity` and stop action timing at the
   first visible Today Journal content. Record whether the anchor showed a
   skeleton, cached Pages, or an error/retry state.
3. Without waiting extra seconds, make the first upward drag toward Older days
   and hold the finger briefly before releasing, then release one normal Journal
   fling. Do not repeat flings until the trace ends; the first gesture is the
   target.
4. Open the navigation drawer once, wait for it to settle, and close it.
5. Warm for two minutes with the same interactions, return to Today at the top,
   press Home and repeat without force-stop. Check `adb shell pidof org.graphdesk.android`
   before and after resume; discard a warm run if the PID changes. A forced stop
   is process-cold even with warm filesystem caches. A resumed screen is not a
   new startup. Use identical gesture coordinates, distance and duration; log
   time from finger-up to older content and distance traveled (v17 damping).

Separately test immediate Previous days, reversal before completion, then five
successive reveals. Record stalls, lost requests, duplicates, skips or jumps.
Repeat wrapped-row indent/outdent and direct Journal ↔ Time separately from
launch runs. Compare Main/RenderThread work around the 135/210 ms animations.

Record the first Today render, first successful scroll, first drawer open and
first menu→Pages open (if included) with their timestamps in the report. When
testing only `AND-JOURNAL-02` feel, keep the same trace and note the retained
velocity fraction (`0.62`); device feel remains a human judgment, not a trace
value.

## Perfetto and FrameTimeline capture

Use a `perfetto` trace config that enables the app's `android.os.Trace`
sections plus scheduling, GC and `FrameTimeline` data. A minimal config:

```protobuf
buffers { size_kb: 65536 fill_policy: RING_BUFFER }
data_sources {
  config {
    name: "linux.ftrace"
    ftrace_config {
      atrace_categories: "am"
      atrace_categories: "dalvik"
      atrace_categories: "gfx"
      atrace_categories: "input"
      atrace_categories: "sched"
      atrace_categories: "view"
      atrace_categories: "wm"
      atrace_apps: "org.graphdesk.android"
      ftrace_events: "sched/sched_switch"
      ftrace_events: "sched/sched_wakeup"
      ftrace_events: "sched/sched_waking"
      ftrace_events: "power/suspend_resume"
      ftrace_events: "binder/binder_transaction"
      ftrace_events: "binder/binder_transaction_received"
    }
  }
}
data_sources {
  config {
    name: "android.surfaceflinger.frametimeline"
  }
}
duration_ms: 20000
```

On the provisioned host (from `apps/android` or any directory with `adb`
configured and `ANDROID_SERIAL` set):

```sh
# Save the config from the block above as trace.pbtxt, then:
run=v16-cold-1 # change for each run, e.g. v17-warm-2
adb shell am force-stop org.graphdesk.android # omit for warm runs
adb shell dumpsys gfxinfo org.graphdesk.android reset
adb shell perfetto --txt -c - -o /data/misc/perfetto-traces/$run.pftrace < trace.pbtxt &
sleep 1
adb shell am start -W -n org.graphdesk.android/.MainActivity | tee "$run-launch.txt"
# Perform the fixed scenario above while the trace runs, then wait for completion.
wait
adb pull /data/misc/perfetto-traces/$run.pftrace .
adb shell dumpsys gfxinfo org.graphdesk.android framestats > "$run-frames.txt"
```

The same procedure with a different output name records the warm run. Keep
`am start -W` output (`TotalTime`, `WaitTime`, `Status`) with the trace; it is
a launch summary, not a substitute for FrameTimeline.

FrameTimeline is on the trace's SurfaceFlinger/app frame tracks. For each
marked event window, inspect app and `RenderThread` frame slices, missed
deadlines and jank type, and report p50/p95/p99 frame times rather than a single
maximum. Report janky/total frames and percentage by window. On older phones
without FrameTimeline (pre-Android 12), use the available gfxinfo summary and
label missing metrics unavailable. Compare common slices only: v16 lacks the
six new startup labels. Slice durations include FFI and mapping, not isolated
SQL, library loading or lock wait. Missing slices are not zero-cost reads.
Check scheduler gaps, ART compilation and GC against jank. If attribution is
unclear, use separate Android Studio sampled CPU, allocation and Compose
recomposition recordings where available. Inspect font initialization and
text shaping with identical mixed-script rows. Do not mix profiler overhead
into baseline timings or infer allocations from GC events alone.

If a trace viewer or `framestats` output is opened in an external tool, upload
only the disposable measurement artifact after checking it contains no personal
data; the trace labels themselves never contain graph content.

## JIT/runtime-compilation check

The owner reported that the first minutes of use become smoother over time, so
separate ART compilation state from app work. On the disposable device, capture
the current state, then compare an interpreted/JIT baseline with an AOT-compiled
install of the same APK:

```sh
adb shell dumpsys package org.graphdesk.android | grep -i -A4 'dexopt\|compilation'
# Baseline: reset only the disposable app's compilation artifacts.
adb shell cmd package compile --reset org.graphdesk.android
# Record the cold and warm traces described above again.
# Precompile the same installed APK:
adb shell cmd package compile -m speed -f org.graphdesk.android
# Record the cold and warm traces again.
```

`cmd package compile` changes only that package's compiled code cache; it does
not delete graph data, but run it only on the authorized disposable test
device. Report whether the gap between the first run and later runs shrinks
after precompilation; if it does, record that as JIT/runtime compilation
overhead, not as proof that startup database or Compose work is absent.

## Report format

Record one report per run with these fields:

- **Revision and environment:** source SHA/dirty state, variant, APK SHA-256,
  device, Android/API, refresh rate, density/font scale, locale/RTL, fixture
  description and compile state.
- **Run:** cold/warm, force-stop timestamp, `am start -W` values and trace file
  names.
- **Slices:** start/end and duration for `Journal.libraryOpen`,
  `Journal.state`, `Journal.openGraph`, `Journal.drafts`,
  `Journal.recoveryEdits`, `Journal.blockDrafts`, `Journal.outline`,
  `Journal.linkHint`, `Journal.backlinks`, `Journal.prefetch`,
  `Journal.timeSummary` and `Journal.timeDetails`, distinguished from lock wait.
- **Frames:** p50/p95/p99 app and RenderThread frame times, missed deadlines and
  jank types for first render, first Journal scroll, first drawer open and any
  included Pages open.
- **Comparison:** debug vs release/profile, cold vs warm and precompiled vs
  reset conditions on the same fixture.
- **Unresolved costs:** anything not explained by the slices/frames, and the
  next measured hypothesis. No optimization is justified by static inspection
  alone.

Only after these records exist should the roadmap's `AND-PERF-02` / related
validation status be updated. This guide does not request a manual test batch
and does not turn a trace into native visual acceptance.
