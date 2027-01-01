# SYNC-01B — Real Core transaction-boundary probe (synthetic only)

This is the first **test-only** bridge from the independent protocol specification
to the existing Rust Graph/Editor writers. Tests in
[`crates/graph-core/tests/sync_transaction_probe.rs`](../crates/graph-core/tests/sync_transaction_probe.rs)
use two isolated SQLite fixtures created by Graph, with the same graph/page/block
UUIDs. The temporary source is closed and the WAL checked before cloning. This
is deliberately *not* production bootstrap, file-based sync, a schema migration
or a second production data model.

The disposable fixture installs narrow SQL instrumentation: a single text-change
capture context, an event/outbox-or-receipt row, one causal head and pending
inbox. The public Graph update and Editor SaveText execute their own normal
SQLite transactions; a trigger inserts probe records inside those transactions.
An injected abort **after** inserting an event/head and retiring an inbox row
tests that canonical text, revision and bookkeeping roll back together. The
staged context and pending inbox are intentionally outside the failing write
transaction and remain available for exact retry. Each writer/read opens the
database anew; failure injection is rollback/reopen evidence, not OS-crash,
power-loss or production capture coverage.

Proposed test coverage (CI must report actual results before calling passed):

- Actual Graph writer: rollback of local outbox and canonical revision, then
  exact same-ID retry; reject an already committed local event.
- Actual Editor: remote apply/receipt/head/inbox retirement atomicity, exact
  duplicate harmless after reopen, same ID and altered payload rejected.
- Child-before-parent stored pending across connections; parent then child
  converge; reject changed pending bytes.
- Two offline concurrent text edits preserve original authored values in the
  respective canonical rows plus conflicting peer payloads in the durable
  inbox. Wrong graph/block scope and unprepared text updates fail closed.

The probe holds **synthetic plaintext only**, no key/secret, no real or personal
graphs, no relay, no network, no FFI or frontend changes. One existing root
block with a simple, reference-free string is the only supported entity. It
does not implement conflict resolution, deletion, structural mutation,
Journal/template/inline-reference side effects, time/habit writers, process kill,
wire encoding or E2EE. Test-table DDL and trigger guards are temporary test
instrumentation only; they must never ship or represent full writer coverage.
In production we must implement explicit logical capture at the shared
transaction boundary, not infer domain operations from SQL triggers.

Run:
```bash
cargo test --locked -p graph-core --test sync_transaction_probe
```

Next: choose the real shared transaction-capture API and reviewed migration with
the Core owner, cover canonical side effects and missing-date Journal ownership,
then integrate authenticated encryption and the fake/real relay. Real graph
enrollment remains disabled until compatibility, backup/restore and security
gates pass. See [protocol ADR](sync-protocol-adr.md) and [writer inventory](sync-writer-inventory.md).
