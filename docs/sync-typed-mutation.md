# SYNC-01 — Typed mutation and enrolled writer candidate

The first production-shaped, platform-independent payload is now shared by
Core and the integrated test client: version 1, kind `block_text`, non-nil
graph/event/page/block UUIDs, explicit causal parent (null or event ID),
and bounded before/after UTF-8. Decode only after successful authenticated
decryption; require inner graph and event identity to match the verified
outer header. Unsupported versions/kinds, missing/duplicate/unknown fields,
oversize, self-dependency, no-op and reference-bearing text are rejected.
Retry uses the exact durable sealed envelope; there is no SQL replay or
transport-cursor conflict ordering. This payload is not yet a full domain
protocol. It is not a public storage or enrollment API.

The existing disposable two-replica adapter now fences the fully initialized
fixtures with persistent triggers. Ordinary tables discovered at installation
are denied by default for insert/update/delete; the exact text transition and
its matching revision increment are allowed only on the dedicated short-lived
capture connection. Unchanged block columns are checked, including task,
order and presentation state. FTS virtual/shadow tables are derived; the
three lab transport tables are managed by the adapter. The ordinary Core
writer cannot bypass the fence with a newer or already-open connection.
The dedicated transaction still validates the graph, block, previous text
and parent and stages the exact sealed event with its domain mutation.

**Review boundary:** This changes neither the registered production schema nor
FFI, native client source or default graph behavior. The fence is compiled
only under `synthetic-sync-probe`, and installed only on the lab graphs.
It guards application integrity, not an attacker able to change SQLite
schema or register arbitrary functions. Subsequent schemas must maintain
an explicit migration/table inventory and coverage, not assume discovery at
installation automatically covers new tables. The ordinary writer remains
unavailable for unsupported domains in this fixture; no enrollment of real
graphs is supported yet.

## Validation

Hosted CI on exact source [f5165fb](https://github.com/azhidev/graphdesk/commit/f5165fb328463e82647763649f9567d78e17ab71) passed:
- strict codec: Unicode and scope, duplicate/unknown/missing/version and
  size checks, references and no-op rejection;
- fenced disposable Core: normal and already-open writer rejection, scope
  rejects unrelated columns, rollback and exact capture/reopen;
- full default Core/FFI and reference contracts, separate exact locked
  encrypted HTTP Relay plus both existing end-to-end cases.

Actual [Core CI 53149085870](https://github.com/azhidev/graphdesk/actions/runs/53149085870): 236 Core tests passed (1 historical ignored), 66 FFI passed, 9 contract tests passed; the 3 codec cases included in 236 passed again with the optional feature enabled and all 3 additional writer-fence cases passed. [Relay CI 53149085904](https://github.com/azhidev/graphdesk/actions/runs/53149085904): 7 tests passed including both encrypted Core end-to-end flows, 0 failed/ignored, exact committed lock SHA-256 `07ad7f614d46b277788bc66ac7b288093f994e12e1b1b2c918f7859d0aec6da9` unchanged. RustSec scanned 135 dependencies and exited successfully, no reported vulnerability, but one allowed unmaintained warning for chrono 0.4.46 ([RUSTSEC-2026-0543](https://rustsec.org/advisories/RUSTSEC-2026-0543), no fixed upgrade available). Track replacement feasibility separately; not a clean maintenance report or permission to enroll real graphs.

Next: broaden typed transactions to ordinary page/block creation with stable
IDs and a versioned authenticated logical snapshot/bootstrap cut (a change
committed after its snapshot read cut but uploaded before publication must
not be skipped; a pre-cut late upload must be deduplicated). Add actual
conflict-resolution events, then references/Journal and remaining domain
coverage, authenticated device enrollment, key recovery, and native
integration; no real user graph or migration until the coordinated gate.
