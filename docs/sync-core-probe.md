# SYNC-01B — Explicit shared Core transaction capture boundary

## Evidence and scope

The initial synthetic SQL instrumentation probe at
[`df91bf7`](https://github.com/azhidev/graphdesk/commit/df91bf7bd081df77c10d74e9f06a6f40b1c3f7d7)
passed **4 real Graph/Editor tests and all 9 independent protocol contract tests**
on hosted Ubuntu 24.04 with Rust/Cargo 1.99.1
([CI 53131963347](https://github.com/azhidev/graphdesk/actions/runs/53131963347)).
That test-only trigger harness is retained in history, not proposed as the
production mechanism.

This follow-up introduces an explicit crate-private
[`TransactionCapture`](../crates/graph-core/src/transaction_capture.rs) trait.
Graph::update_block and the Editor apply transaction family invoke before/after
under the **same immediate transaction**, before mutation and after canonical
reference/template side effects, but before commit. Existing public callers use
NoCapture; the normal production path is behavior-preserving and no graph is
enrolled. The existing independent recovery preservation and post-commit
editor-history ordering stay unchanged. No FFI, migration, user-visible API,
new dependency, UI or deployment change. The exact hook revision [7d5769f](https://github.com/azhidev/graphdesk/commit/7d5769fb0abb128930a7ea3db0d0189ea5da437c) passed **233 Core (1 historical ignored), 66 FFI, and 9 contract tests**, including all four explicit capture cases, on hosted Ubuntu 24.04 with Rust/Cargo 1.99.1 ([CI 53132335077](https://github.com/azhidev/graphdesk/actions/runs/53132335077)).

The [replacement test-only implementation](../crates/graph-core/src/sync_capture_tests.rs)
uses two isolated fixtures with identical graph/page/block UUIDs created by Graph,
one existing ordinary reference-free text field, and a closed SQLite copy after
checking WAL absence/zero length. A test-only Rust capture checks exact scope,
canonical text, revision and causal head while the writer transaction is held;
after the actual Core operation it checks the realized value and next revision,
then records an event/outbox-or-receipt, updates its head, and retires a durable
inbox item in that same transaction. An injected error *after* those records
tests rollback of both business data and bookkeeping. The previous probe's SQL
trigger and persisted capture context have been removed from the current tests.
No user graph can enroll through this internal API; no production outbox table
or protocol payload is written. Each operation opens/closes fresh connections;
this tests rollback/reopen, not OS-crash or power-loss durability.

The four regression cases, to be verified on this revision:

- Graph writer: rollback canonical state, revision and outbox, then retry with
  the same event ID.
- Editor writer: rollback remote apply/receipt/head/inbox retirement, retry
  exactly, ignore exact duplicate and reject altered same-ID payload.
- Child-before-parent remains pending across connections and applies only after
  its known parent; altered pending payload is rejected.
- Concurrent offline text edits retain both values in their independent
  canonical/event and conflicting peer inbox records. Wrong scope and stale
  text under the acquired transaction are rejected.

All data are fictional plaintext. No crypto, network, relay, device enrollment,
online/offline UI status, actual conflict *resolution*, structural mutation,
Journal/template ownership, durable reference side-effect coverage or full
writer capture is implemented. Undo/redo, template first input, Graph CRUD,
task/habit/time/extension and other writes have separate boundaries; the hook
does not yet make any enrolled graph safe or fence unsupported writes. A
production event schema and actual reviewed outbox/apply + relay/encryption
protocol must be designed and tested before any rollout.

Run the shared tests using the pinned toolchain:
```bash
cargo test --locked -p graph-core -p graph-ffi --lib
```

Next: review typed, domain-level mutation capture and explicit writer enrollment
fence; extend capture with the missing-date-link/template and remaining data
invariants. Production migrations, cross-client integration, backup/restore and
E2EE gates remain open. See [protocol ADR](sync-protocol-adr.md) and
[writer inventory](sync-writer-inventory.md).
