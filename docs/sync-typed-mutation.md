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

## Ordinary page and first root

Version 1 now also has kind `create_page`. The client realizes distinct
event, page and block UUIDs, graph, explicit causal parent, canonical title,
content and one Unix-second `created_at` before sealing. Both rows use that
instant for creation and update. The new kind requires the exact compact
JSON representation emitted by the encoder. The existing `block_text`
wire bytes are regression tested unchanged.

The title uses Core trim/NFC, a single segment and the ordinary non-date
classifier. Invalid date-like labels are also excluded. Title and content
are each bounded to 4096 UTF-8 bytes. The disposable scope rejects inline
and explicit references. The receiver never generates IDs, normalizes an
incoming title to repair it, or reads its clock to realize the rows.

On the dedicated connection an immediate transaction checks graph identity,
the shared event/inbox namespace, causal head, stored title key and normalized
path, live identities and deletion revisions. Only the exact page and first
root insert (position zero, no parent, task or conversion date) and Core's
initial revision zero are authorized. Core resolution, template initialization,
reference synchronization and local search triggers still run. An attempt
to rebind an old link or create a missing Journal aborts the transaction.
The postcondition checks both rows and excludes reference state before
staging the exact envelope and advancing the head. Remote downloads are
durable separately, so a failed apply keeps the original pending bytes.
Missing parents wait. Stale parents and identity/title collisions retain a
remote conflict. The lab still uses one graph head and has no conflict
resolution, general editing of newly created blocks or writable enrollment.

See the [integrated validation record](sync-e2e-probe.md#ordinary-page-probe)
and the separate [snapshot read-cut test plan](sync-snapshot-cut-plan.md).
The chrono 0.4.46 maintenance follow-up remains open. Device enrollment, key
recovery, other writers and native acceptance require separate review.
