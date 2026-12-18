# M11-N2.1 — Private graph management and session lifecycle

This extends the [native foundation](README.md) without changing SQLite schema
or the desktop adapter. Android compilation and device acceptance are still open;
see the [canonical registry](../manual-acceptance.md#m11-n21--android-graph-lifecycle).

## Ownership decision

| Pattern | Trade-off |
| --- | --- |
| N1 operation-scoped connection | Simple local `finally` and no idle connection, but reopens WAL/SQLite, checks migration history and fixture shape, and discards core Editor history on every operation. |
| One active lease with bounded resident Editors (post-v15 source) | Retain up to two inactive graphs in least-recently-used order under the same library lock and root lease. A new candidate can temporarily add a connection during validation. An inactive Editor cannot serve requests. Returning to a resident graph preserves core per-page undo/redo but issues a fresh session and draft scope. Explicit close drops that graph, eviction drops the least recent inactive graph, and library teardown drops all Editors. Nothing serializes history. |
| Connection pool, dedicated worker/actor, or app-wide session | Pooling adds SQLite contention and memory with only one active editor. A dedicated actor could help with long queues but an IO dispatcher plus serialization handles this bounded workload. App-wide ownership would retain open state after the Activity's owner goes away with no current use case. |

Linux host microbenchmark: 3 rounds of 100 warm reads of one disposable note
(`GraphSession`, unoptimized Rust, Ubuntu 24.04 x86-64). Per-call open/read/close
means were **3.18–3.40 ms** vs **39–41 µs** with a retained connection. This isolates
repeated open cost, not application startup, write latency, JNA/JNI, cache/RSS,
Android scheduling, or device storage. Reproduce with:

```sh
CARGO_PROFILE_DEV_DEBUG=0 CARGO_PROFILE_DEV_INCREMENTAL=false \
  cargo run --offline --locked -j 1 -p graph-ffi --example session_cost
```

Android's [data-layer](https://developer.android.com/topic/architecture/data-layer)
and [coroutine guidance](https://developer.android.com/kotlin/coroutines/coroutines-best-practices)
favor a main-safe repository and explicit work ownership. The Kotlin repository
owns the UniFFI library handle; the Rust library owns the resident `GraphSession`s
and their editors. Rust and Kotlin serialize operations, and the UI sees only value
snapshots. Each activation issues a new opaque lease, even returning A → B → A.
Read, write, close and switch requests cannot cross that lease boundary.

The pinned UniFFI 0.31.2 generated Kotlin `close()` delegates to `destroy()`;
`callWithHandle` counts active calls before freeing the wrapper's reference. That
is not domain revocation. Disposal calls `closeLibrary()` (which revokes the
library and calls `closeSession()` on all resident sessions) then `destroy()` in
`finally`, on IO behind the operation gate. A final Rust reference drop also
releases the database and root lease. Unlike relying on a Cleaner or wrapper
`close()` alone, this stops operations on any other references deterministically.

## Storage and activation

- Reuses core exclusive `Graph::create`, read-only identity/schema inspection,
  transactionally checked `Graph::open_expected`, and `EditAction::SaveText`.
  The desktop already separates prepare from activate and keeps registry state
  outside the graph. Its Tauri IPC tickets, path picker, preferences and recovery
  leases are desktop orchestration, not reusable Android plumbing. Rust can do
  prepare and activate under one lock without exposing a prepared handle to Kotlin.
- `noBackupFilesDir/graph-library.json` holds a versioned registry (up to 100
  named entries) and last-active UUID. New files are kept in exclusive
  `local-graphs/<random slot UUID>/graphdesk-foundation.sqlite3` directories.
  Names are trimmed, case-sensitive, unique, bounded display labels, never paths.
  Database UUIDs remain authoritative. A process-local root lease prevents two
  libraries owning a directory; cross-process writers and external file edits are
  unsupported. SQLite WAL remains managed by the core, not by Activity callbacks.
- The catalog follows the desktop's bounded parse, same-directory temp file,
  fsync and atomic rename pattern using the already locked `tempfile` crate.
  Rename is the publication point; directory fsync is best-effort. No power-loss
  guarantee is claimed for registry updates. Android `AtomicFile` could provide
  a platform-only atomic write, and DataStore adds serialized Flow-backed
  preferences; neither removes the need to coordinate publication with Rust
  preparation, and neither helps host tests or the shared Swift boundary here.
- On switch, verify candidate identity, schema and fixture before atomically
  publishing last-active metadata and replacing the active session. A failed
  prepare or metadata write keeps the old session; an interrupted or unpublished
  creation can leave an unlisted slot that is never reused or automatically
  deleted. Missing/corrupt/replaced registered graphs never become new graphs.
  The [Time Tracking upgrade](time-tracking.md#storage-and-upgrade) allows the
  catalog to upgrade supported schema 10 graphs in place; older, unknown, and
  altered migration histories still fail closed.
- On a fresh install, show create controls, not a seeded sample. If the old N1
  fixed graph exists without a registry, adopt it in place only after validating
  its current schema and single-note fixture. Preserve UUIDs and text. An invalid
  legacy graph, malformed catalog, or missing catalog alongside managed data
  fails closed; there is no automatic catalog reconstruction or reseeding.

## Graph switches and undo/redo (AND-HIST-01)

A → B → A reuses A's original SQLite connection and Rust `Editor`. Each
editor limits history across its pages to 100 entries and 8 MiB of accounted
history allocations. With one active and two inactive graphs this allows up to
300 entries and 24 MiB of history, excluding SQLite caches and other state.
Journal dates select separate pages. Editing B cannot truncate A's redo stack,
even for the same date. The core's SQLite data-version and row guards still
apply; an unexpected external commit invalidates history.

Before reactivation, Rust checks the registered path, file identity on Android,
current migration history, graph UUID and foundation page/block. It rereads the
note and issues a new `SessionId` and draft scope without the previous save
retry intent. Only successful catalog publication changes the active graph or
LRU order. Requests from either old lease remain stale after returning to A.
Eviction, explicit graph close and library teardown lose the affected undo/redo
stacks. Reopening reads committed SQLite data; recovery drafts are separate.

## Lifecycle and draft boundary

Startup resolves the saved last graph through the same validated open path. If
that open fails, a valid catalog is still available for explicit selection or
creation. Rotation retains the ViewModel, note draft, and native session.
Backgrounding keeps the session while its owner lives; foregrounding has no
implicit save. Explicit close releases the active SQLite session and keeps the
last-successful graph for process restart. Clearing the ViewModel schedules
serialized cleanup independently of cancelled screen work. Force-stop needs no
callback to preserve an acknowledged save. Finalized drafts can be captured
separately from the graph save.
If a replacement Activity owner initializes before the previous owner's cleanup
has released the private root, the new owner gets a visible in-use error and can
retry; it cannot open a second writer.

The screen prevents switching, creation-as-activation, or explicit close while
a draft, IME composition, or uncertain save remains. It does not silently save
or discard the draft. A blocking native call can commit after coroutine
cancellation. An exact retry on the same lease can acknowledge the latest retained
intent only when the original base, submitted text, successor revision and a
fresh SQLite read agree. No duplicate write or automatic retry is needed; stale
leases, other intents and content ABA fail. A process restart reads SQLite as
authority; it cannot recover an uncaptured draft or in-memory retry intent.

### Single-note draft recovery

Android uses the existing `graph-core::recovery` store under
`noBackupFilesDir/recovery/<graph-UUID>.sqlite3`. The active graph lease scopes
capture, listing and conditional deletion to the active note. The recovery
connection and its operation queue are separate from graph writes. Snapshots
retain the base text/revision and follow the core's 14-day expiry.

Capture targets 700 ms after finalized input becomes eligible. IME preedit and
text that has yet to be captured can still be lost if Android ends the process.
The editor shows when the current text is recoverable and reports recovery
storage failures separately from graph-save results.

On open, **Review draft** shows the saved note and the captured version.
**Restore to editor** returns the text to the input field. **Save** commits it
using the displayed saved version as the expected base. **Discard draft**
conditionally removes the version shown in the review dialog. A successful save
clears only an exact matching capture, and failed cleanup leaves recovery data
available for review. Review pending versions before editing a clean note.

Host verification (2026-11-29, `1240e87` plus the draft recovery and Android
build changes): 126 Core and 17 UniFFI crate tests passed. Gradle built the ARM64
debug app and instrumentation APKs using the generated bindings from the Android
native library. Both APKs passed 16 KB ZIP alignment, and all three native
libraries in the app APK had ELF load alignment of at least `0x4000`. Physical
device execution and instrumentation results remain outstanding.

## Device verification procedures (not requested)

After building and passing AND-001, use an authorized physical ARM64 device and a
disposable installation only. Record build hash, provenance, API/device, and input
method. Do not clear any existing installation to repair storage.

1. **AND-004:** Create A and B with distinct mixed-script notes; record graph/page/
   block UUIDs, switch B → A → B, and verify isolation. On B, type an uncommitted
   suffix; confirm switching, creating another graph and closing are unavailable
   until resolved. Save, explicitly close, then force-stop/relaunch. Verify B is
   reopened with the exact acknowledged text/IDs. Rotate and background/foreground
   while a draft exists and verify draft and active graph stay associated.
2. **AND-005:** Run the Android instrumentation suite with the authorized device
   connected. The test fixtures use independent private directories; inspect
   candidate failure, lease isolation and restart-simulation results separately
   from the physical Activity workflow above.

## Host evidence — 2026-11-24

On the Ubuntu guest at `f811732` plus the uncommitted N1/N2.1 work:

- `CARGO_PROFILE_TEST_DEBUG=0 CARGO_PROFILE_TEST_INCREMENTAL=false cargo test
  --offline --locked -j 1 -p graph-ffi -p graph-core`: **126 Core, 15 FFI passed**.
  The seven N2.1 tests cover two-graph isolation and remembered restart, missing/
  corrupt/swapped candidates and registry publication failure, exclusive creation,
  lost-save acknowledgement and ABA, save/close races, N1 adoption, and missing/
  damaged registry handling. Dropping a Rust save response models acknowledgement
  loss; it does not execute Android coroutines.
- Generated real Kotlin and Swift bindings from the updated Linux library using
  the existing pinned 0.31.2 CLI. Checked the generated object, methods, record
  and error names against the Kotlin adapter. XML and resource-reference checks
  passed. This is not Kotlin compilation or Android ABI/runtime evidence.
- Desktop source, schema, original locked package records, and the desktop's
  lack of an Android/UniFFI dependency are unchanged. No desktop rebuild or
  launch was repeated; [N1 desktop results](README.md#verification-evidence) are
  historical, not an Android acceptance result.
- Android compilation, packaging, cancellation instrumentation and physical
  lifecycle/IME checks remain blocked in this guest. No toolchains or system
  settings were changed.
