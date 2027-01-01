# SYNC-01C preparation — Private Relay over local HTTP (synthetic candidate)

This [standalone Rust crate](../tests/sync-relay-probe/Cargo.toml) is test-only
and not linked to the production workspace. Rust was selected for the candidate
to reuse the reviewed scoped envelope framing/signature verifier without a
second independent implementation. HTTP uses [Axum](https://docs.rs/axum/0.8.9/axum/)
and Tokio; transport storage uses the same bundled SQLite library family as
GraphDesk Core but **a separate schema and database**, not a graph replica. The
only TCP listener is a test bound to 127.0.0.1 and a system-assigned port; no
deployment, public server, user account, actual graph, production key, or
service was created. No production Cargo.lock changes.

## Narrow API and durability

- `POST /v1/graphs/{graph}/changes`: binary encrypted envelope with a synthetic
  per-graph/device high-entropy bearer token. Relay stores only token hash,
  membership status, authorized public signing key, graph/current epoch,
  bounded immutable opaque bytes and graph-local cursor. Authorization is
  rechecked under the same immediate SQLite transaction as receipt. Verify
  exact expected scope and sender signature without receiving the graph
  decryption key. Identical batch retry returns the prior cursor; same batch
  ID and different valid bytes fails closed. Receipt is returned only after
  the event/cursor transaction commits. No graph business rules or text index
  on relay.
- `GET /v1/graphs/{graph}/changes?after=...&limit=...`: authorized graph-local
  cursor and bounded ordered base64 envelopes; next cursor is the last returned
  row, not a conflict ordering signal. The client must separately authenticate,
  decrypt, queue dependencies and apply Core mutations durably. Reject unknown
  graph or revoked membership, wrong graph/device/epoch/signature, malformed
  or oversized body, and cursor beyond the actual end.
- SQLite transactions use WAL, FK enforcement and FULL synchronous commits.
  Bound each packet to the codec's size, pages to 16 events, and candidate
  storage to 1024 events per graph; fail on fullness instead of deleting older
  changes. Real service must define disk quotas, request rate/concurrency,
  retention/compaction, backup/restore and safe operational behavior.
- Bearer tokens, public signing keys and membership are provisioned only in
  fake fixtures. No production account/OAuth, TLS/reverse proxy, device pairing,
  key recovery, revocation epoch-rotation, anti-fork checkpoints, authorization
  lifecycle, upload rate limits or service monitoring are implemented. Relay
  verifies signed ciphertext, not AEAD or logical payload. A malicious authorized
  sender could still submit ciphertext that peers cannot decrypt; clients
  validate and quarantine, never silently advance an applied cursor.
  Neither this nor the client codec proves malicious-relay resistance.

Proposed test coverage: actual HTTP POST over loopback and authorized receiver
pull/decrypt of exact opaque stored bytes, durable cursor/duplicate after
reopen and different content rejection, graph/device isolation and revoked
token rejection, tamper/body/pull bounds, simultaneous exact duplicate append
and independent graph cursors, and SQLite writer lock with no early ack and
safe exact retry. Initial CI pending. Initial standalone lock resolution is
recorded in CI with exact digest and bytes for review, then pins separately;
audit dependencies and licenses including transitive versions before adoption.

Next: connect the real Core transaction capture to exact sealed byte persistence,
pairing/authenticated keys and relay fetch/apply with conflict records and
explicit enrollment fences. End-to-end compatible desktop/Android test, backup/
restore and security gates still open. See [Sync design](sync-design.md) and
[authenticated envelope candidate](sync-crypto-candidate.md).
