# Android cold-start and Journal performance evidence guide

This guide defines how to **measure** early-session responsiveness for
`AND-PERF-02` and the controlled Journal scrolling behavior for
`AND-JOURNAL-01`/`AND-JOURNAL-02`. It is a measurement procedure, not a manual
acceptance request. Status stays in the [Android roadmap](roadmap.md), and any
human/device outcomes belong only in the
[canonical manual acceptance registry](../manual-acceptance.md).

No trace has been captured for v17 or v18. The v18 source at `f636c0e` was
built and both debug/profile APKs were signed and validated in
[CI run `50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155)
([evidence](../testing.md#android-v18)), but Android tooling, device and
instrumentation execution are unavailable in the development guest.
Compilation/signing is not a frame-time result; this guide and the source trace
markers do not establish an FPS, jank or latency result. Do not report a
performance improvement until before/after runs on the same device, graph and
build conditions are compared.

See the [owner's v18 feedback](../manual-acceptance.md#android-v18). It does not
identify **Debug or Profile**. Both local artifact APK hashes match the
published values; this cannot identify what was installed. If the tested
install is unchanged, inspect `adb shell dumpsys package org.graphdesk.android`
for `DEBUGGABLE` and match the installed base APK hash (path from
`adb shell pm path org.graphdesk.android`) to the checksums below. If the install
changed, record the original APK filename/hash or leave the variant unknown.

## Owner run checklist (minimal involvement)

v17 baseline is preserved at `1dafecb`; keep it as the control and do not
rewrite it. The v18 editor, task-gutter and performance-harness source at
`f636c0e` is a separate signed code-18 build. Use a disposable synthetic graph
on the authorized test phone. Stop if a run shows lost text or an uncertain
save.

**What to install:**

- **v17 control:** use the existing signed v17 **debug** APK (`1dafecb`)
  already installed, or the signed debug APK from [v17 run
  `50457314583`](https://github.com/azhidev/graphdesk/actions/runs/50457314583).
  Do not install a newer editor/profile APK as the v17 control.
- **v18 debug:** `graphdesk-f636c0e-debug.apk` from [v18 run
  `50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155),
  artifact `android-test-debug-apk`, code 18, APK SHA-256
  `b7d080fd6d2fdcd52aa119c5dfde53b33747e165f342cfb594a665472f1284d1`.
- **v18 profile:** `graphdesk-f636c0e-profile.apk` from that **same** run,
  artifact `android-test-profile-apk`, code 18, APK SHA-256
  `d2fa3a4f1ab1a4c37bed088a606e37e9742e31aa0ec8ff040f165a0a0cf7027d`.
- The two v18 variants keep `org.graphdesk.android`, `versionCode` 18 and the
  existing test certificate. `adb install -r` can replace the v17 debug build
  or the other v18 variant in place without clearing graph data. Do not
  uninstall or clear storage. Profile isolates debug/ART overhead for the same
  source; never compare a debug APK from one revision with a profile APK from
  another.
- Run the v18 debug pair **before** replacing it with profile, and record source
  state and both APK SHA-256 values. `apps/android` can also build
  `:app:assembleProfile` locally; its APK is unsigned until signed with the
  existing test keystore.

**Short cold/warm sequence** (use a disposable synthetic graph; install the
recorded variant first and stop on data loss or uncertain save):

```sh
export PKG=org.graphdesk.android
adb install -r graphdesk-f636c0e-debug.apk   # v17→v18 upgrade, or variant replacement
adb shell am force-stop "$PKG"               # cold: process must not exist
adb shell am start -W -n "$PKG/.MainActivity"
# perform the fixed first-gesture scenario, then:
adb shell input keyevent KEYCODE_HOME
adb shell pidof "$PKG"                       # warm: record the same PID
adb shell am start -W -n "$PKG/.MainActivity"
```

Then repeat with `graphdesk-f636c0e-profile.apk` via `adb install -r`. Keep
`v17 debug ↔ v18 debug` (source changes) and `v18 debug ↔ v18 profile`
(build overhead) as separate comparisons; never compare `v17 debug` with
`v18 profile`. Record variant, source SHA, APK SHA-256 and device/OS for every
pair. The detailed capture block below provides the traces and frame evidence.

**Prepare one terminal on the host** (substitute your device's serial; from
the repository root):

```sh
export ANDROID_SERIAL=<device-serial>
export PKG=org.graphdesk.android
out="android-perf-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$out"
adb shell getprop ro.product.model > "$out/device.txt"
adb shell getprop ro.build.version.release >> "$out/device.txt"
adb shell getprop ro.build.version.sdk >> "$out/device.txt"
adb shell dumpsys display | grep -m1 'mRefreshRate' >> "$out/device.txt"
adb shell wm density >> "$out/device.txt"
adb shell settings get system font_scale >> "$out/device.txt"
adb shell getprop persist.sys.locale >> "$out/device.txt"
adb shell dumpsys input_method | grep -m1 'mInputShown' >> "$out/device.txt"
adb shell dumpsys package "$PKG" > "$out/package-before.txt"
```

**One fixed scenario (repeat once cold and once warm for each build):** with
the synthetic graph open on Today, start from a stopped process, launch, wait
for Today content, drag upward toward Older days and hold briefly, release one
normal fling, then open and close the navigation drawer once. For the warm run
do not force-stop: press Home, relaunch, check `adb shell pidof $PKG` is
unchanged, and repeat. Do not repeat extra flings; the first gesture is the
measurement. Keep the phone unplugged from profiling changes, at fixed
brightness/locale/font scale, away from midnight and active timers.

**Capture each run** (`run` and `variant` are just labels):

```sh
run=debug-cold-1   # change to debug-warm-1, profile-cold-1, ...; record source+variant
if [[ "$run" == *-cold-* ]]; then adb shell am force-stop "$PKG"; fi
adb shell dumpsys gfxinfo "$PKG" reset > "$out/$run-gfx-reset.txt"
adb shell perfetto --txt -c - -o "/data/misc/perfetto-traces/$run.pftrace" \
  < docs/android/perf-trace.pbtxt &
sleep 1
adb shell am start -W -n "$PKG/.MainActivity" | tee "$out/$run-launch.txt"
# perform the fixed scenario while the 20 s trace runs; then:
wait
adb pull "/data/misc/perfetto-traces/$run.pftrace" "$out/$run.pftrace"
adb shell dumpsys gfxinfo "$PKG" framestats > "$out/$run-frames.txt"
adb shell dumpsys package "$PKG" | grep -i -A4 'dexopt\|compilation' > "$out/$run-compile.txt"
```

**Optional ART/JIT check (debug or profile, disposable device only):** record
the compile state with the command above, then:

```sh
adb shell cmd package compile --reset "$PKG"
# repeat the cold/warm capture above as *-jitreset-*
adb shell cmd package compile -m speed -f "$PKG"
# repeat the cold/warm capture above as *-aot-*
```

`cmd package compile` only changes that package's compiled-code cache; it does
not delete graph data. Never run it on a phone you do not own.

**Return from `$out/`:** `device.txt`, `package-before.txt` (and `-after.txt`),
all `*-launch.txt`, `*-frames.txt`, `*-gfx-reset.txt`, `*-compile.txt` and
`*.pftrace` files, plus the two APK SHA-256 values and whether the two builds
were both cold and warm. Traces contain app trace labels, not note text; still
inspect before uploading. Keep the files untracked under `test-artifacts/` or
in the agreed private evidence location; do not commit them.

Only after these files exist can the trace be interpreted for debug/JIT,
Compose measurement, font/shaping, allocation/GC and native-gate contention.
Static source review or this procedure alone is not a performance result.

## Milestone 1 host control

2026-12-19, v17 `1dafecb` plus test-only probe, Ubuntu 24.04 x86-64,
Rust 1.99.1 release. Reproduce from the root:

```sh
GRAPHDESK_PROFILE_HISTORY=1 cargo test --locked --offline --release -p graph-ffi journal_read_quantum -- --nocapture
```

Five saved dates with a gap, flat mixed Persian/English text, no tasks/links.
30 rotating warm trials per size. Each cell below is median first native read
including outline construction / median cumulative reads plus Rust UniFFI
encoding for four days, milliseconds. Smaller calls are test-only equivalents;
four uses the actual endpoint. No Kotlin decoding, UI or scheduler included.

| Rows/day | 1 day | 2 days | 4 days | First encoded bytes (1 / 2 / 4) |
|---|---|---|---|---|
| 4 | .084 / .341 | .137 / .280 | .249 / .251 | 572 / 1139 / 2273 |
| 100 | .244 / .995 | .446 / .923 | .870 / .895 | 12380 / 24755 / 49505 |
| 400 | .738 / 3.126 | 1.423 / 2.947 | 2.838 / 2.930 | 49280 / 98555 / 197105 |

In row-count order, separate 31-sample median metadata queries took 31/37/45 µs,
four days of core reference, text/revision and priority reads 204/764/2577 µs
(includes decoding, not SQL alone). Four-day encoding took 2/26/95 µs.
Single library reopen 41/38/42 µs, graph activation 21.3/20.4/23.6 ms and
first four-day read .460/1.224/5.102 ms are observations after seeding, **not**
process-cold startup or Android library loading. No device speedup inferred.

**v18 follow-up host rerun:** Same probe, on the `f636c0e` working tree with no
native-code changes: 1 passed. Four-day native read + encoding medians were
0.238, 0.870 and 2.812 ms for 4, 100 and 400 rows/day, respectively. This is a
warm host control, not an Android timing. On device, compare first-gesture
frames with `Journal.prefetch` / `Journal.timeSummary`, which share the gate and
may become eligible together. Distinguish those slices from startup reads and
from main-thread layout/shaping, JIT or GC. Existing slices exclude the gate
wait. No device trace, startup optimization or fling change was made.

Smaller batches reduce uninterrupted work but repeat queries. Keep four in
production pending device evidence. Compare 2 first if gate contention is
confirmed. History, time summary, start-line and saves share the library gate;
recovery capture uses a different gate. Idle eligibility is not priority.
Only consider eviction after measuring heap growth: retain chronology and
exact layout anchors, pin visible/selected/dragged/edited/dirty/recovering
days and in-flight writes, revalidate revisions and session on reload. Reject
if retreat, drag, restoration, draft recovery or block offsets regress.

## v18 matched comparison

After the v17 control pair, update in place to v18 debug (`adb install -r`) and
capture the same fixture and run sequence; then replace it with v18 profile from
the same source run and repeat. Compare `v17 debug ↔ v18 debug` for source
changes and `v18 debug ↔ v18 profile` for build overhead as separate axes.
Never compare a v17 debug run with a v18 profile run. Record source SHA,
artifact ID, APK SHA-256 and variant for every run, and do not infer a win from
the successful CI build.

## AND-018 v17 control

Use only the installed v17 build (`1dafecb`, debug control). Start with one
cold/warm pair using the checked-in
[`perf-trace.pbtxt`](perf-trace.pbtxt) and owner commands above, then extend to
five for comparison. Do not substitute a profile APK from newer source for the
v17 control; debug-vs-profile is a separate same-source build-overhead check.
In a separate pair replace scrolling with immediate tap-to-write in an existing
block, type a synthetic character and remove it, wait for save, then return to
the same initial state. Record first caret/input delay and whether lag overlaps
prefetch/time reads. Do not infer queue wait or causation from overlap. No
compilation reset needed.

## What is instrumented (measurement only)

**Post-v17 decision gate (proposed, not measured).** Use v17 as control for
future candidates. At the time of this v18-era gate keep the damping constant;
the post-v22 v23 preparation commit later removed that fixed damping in
favour of full Day-by-day release-velocity consumption and untouched native
Continuous momentum (see [roadmap](roadmap.md)). Compare immediate launch and
warm scroll for short days, one very long Today and many revealed days
separately.
Use at least five matched pairs per fixture; compare median per-run jank
fraction and p95 against actual refresh deadlines. Target ≥25% relative drop
in early missed-frame fraction when reproducibly elevated, p95 within one
refresh interval and no >5% regression in warm p95, time to writable Today
or first/fifth reveal latency. Report variation and extend noisy runs rather
than declaring a win. Require zero skips, jumps or lost edits and owner review.

Correlate native gate enqueue/acquire/return (wait not currently instrumented),
query plans, outline counts and payload sizes with frame misses. Check first
and repeated font loads, shaping, allocation/GC and JIT separately. Compare
per-day invalidations, short-day measurement, gesture handling, indent and
navigation animations. For keyboard interruptions correlate logical target,
field attach/dispose, focus, input connection and IME inset timestamps, never
text or identifiers. Do not treat a shorter fling as fewer missed deadlines.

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

The repository's internal workflow builds two signed APKs: the **debug** APK
(useful for finding code paths and native gate contention, but with debug
Compose/build overhead and debuggable ART behavior) and the **profile** APK
(`:app:assembleProfile`, non-debuggable, profileable, same application ID,
versionCode and test certificate, R8 off until UniFFI/JNA keep rules are
validated). Compare the same fixture and script on both variants; do not add a
benchmark module, dependency or signing configuration just to run this
measurement. `<profile>.apk` is signed by the internal workflow; a local build
produces an unsigned `app-profile-unsigned.apk` that must be signed only with
the existing test keystore. Compare debug and profile APKs from the same
workflow run/source only; a v16→v17 comparison uses the same build type for
both revisions, and a profile APK from newer source is not a v17 control.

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
   time from finger-up to older content and distance traveled (v17/v18-era
   damping; the post-v22 v23 preparation commit supersedes the `0.62`
   fraction as recorded in [roadmap](roadmap.md)).

Separately test immediate Previous days, reversal before completion, then five
successive reveals. Record stalls, lost requests, duplicates, skips or jumps.
Repeat wrapped-row indent/outdent and direct Journal ↔ Time separately from
launch runs. Compare Main/RenderThread work around the 135/210 ms animations.

Record the first Today render, first successful scroll, first drawer open and
first menu→Pages open (if included) with their timestamps in the report. When
comparing v17/v18-era builds for `AND-JOURNAL-02` feel, keep the same trace and
note the retained velocity fraction (`0.62`); the post-v22 v23 preparation
commit removes that damping (Day-by-day consumes the full release velocity;
Continuous keeps native momentum), so record source/build alongside any
measurement. Device feel remains a human judgment, not a trace value.

## Perfetto and FrameTimeline capture

Use a `perfetto` trace config that enables the app's `android.os.Trace`
sections plus scheduling, GC and `FrameTimeline` data. The checked-in copy is
[`perf-trace.pbtxt`](perf-trace.pbtxt); it is the config used by the owner
commands above. On a provisioned host (from the repository root or any
directory with `adb` configured and `ANDROID_SERIAL` set):

```sh
out=android-perf-$(date +%Y%m%d-%H%M%S)
mkdir -p "$out"
run=v17-debug-cold-1 # change for each run, e.g. v17-warm-2
adb shell am force-stop org.graphdesk.android # omit for warm runs
adb shell dumpsys gfxinfo org.graphdesk.android reset
adb shell perfetto --txt -c - -o /data/misc/perfetto-traces/$run.pftrace \
  < docs/android/perf-trace.pbtxt &
sleep 1
adb shell am start -W -n org.graphdesk.android/.MainActivity | tee "$out/$run-launch.txt"
# Perform the fixed scenario above while the trace runs, then wait for completion.
wait
adb pull /data/misc/perfetto-traces/$run.pftrace "$out/$run.pftrace"
adb shell dumpsys gfxinfo org.graphdesk.android framestats > "$out/$run-frames.txt"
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
- **Comparison:** debug vs profile (same source), cold vs warm and precompiled
  vs reset conditions on the same fixture.
- **Unresolved costs:** anything not explained by the slices/frames, and the
  next measured hypothesis. No optimization is justified by static inspection
  alone.

Only after these records exist should the roadmap's `AND-PERF-02` / related
validation status be updated. This guide does not request a manual test batch
and does not turn a trace into native visual acceptance.
