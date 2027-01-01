# First integrated encrypted Sync flow — synthetic end-to-end probe

The previously separate Core, encrypted-envelope and opaque HTTP Relay
candidates are now connected through a **test-lab-only** Graph Core feature
`synthetic-sync-probe` (off by default). The
[adapter](../crates/graph-core/src/synthetic_sync.rs) can only create its own
temporary GraphDesk graph and its closed, separately stored peer. It has no
path or personal graph enrollment interface, no actual remote keys/account,
no schema migration and no UI/FFI changes. The test Relay remains loopback
only. Do not enable this feature in any app distributed to users.

Actual Graph/Editor transactions are exercised in the two real SQLite graphs.
A fictional typed note change in the client is sealed, and the Core transaction
validates before-value and causal head while holding the writer lock, commits
canonical text and exact sealed envelope together, or rolls both back. The
staged sealed bytes are never re-encrypted for an outbox retry. The Relay sees
only signed ciphertext and opaque routing, verifies scope/sender, durably
commits one immutable row and a graph-local transport cursor. The receiving
client explicitly verifies signature and AEAD, strict-decodes its fictional
payload and checks batch/graph identity; Core commits that change and its
durable exact ciphertext receipt (or leaves its inbox intact if apply fails).
An exact sender receipt is recorded on the original outbox only for the matching
event bytes and a consistent cursor. All tables for the probe exist solely in
the temporary files it creates, with no production SQLite migrations.

Two additional integration cases in the existing Relay test crate:

1. One actual Core edit in graph A fails after staging its sealed outbox event,
   rolls back and retries exactly; local HTTP POST returns a durable receipt
   that the simulated client deliberately loses. Reopen Relay and resend exact
   bytes from Core, verify same receipt/ack. Graph B pulls those opaque bytes,
   validates/decrypts, tests actual Core receipt+canonical rollback and retry,
   ignores a duplicate, and verifies UUID, causal head and identical authored text
   on both graphs.
2. Offline independent edits in both real graphs produce separate encrypted
   envelopes and Relay receipts. Both authorized clients pull and decrypt;
   neither silently overwrites its concurrent local value, and each retains
   the conflicting peer ciphertext in its pending store. Explicit conflict
   resolution and convergence after review remain unimplemented here.

Prior components/revisions: [Core capture](sync-core-probe.md),
[crypto](sync-crypto-candidate.md), [Relay](sync-relay-candidate.md), and
[patched SQLite security gate](sync-sqlite-security.md).

## Boundaries and validation

The probe covers only one pre-existing reference-free text field. The adapter
trusts its synthetic client to have authenticated the supplied bytes/payload;
a production caller will need an unbypassable authenticated typed API and
complete writer fence, not this test adapter. Sender loss/receiver retry use
fresh normal connections, not OS-crash or power-loss evidence. No
production device pairing, HPKE key wrapping, key restoration/rotation,
malicious relay protection, network deployment/TLS, native client builds,
full domain operations or real Sync graph. This is not a storage migration
proposal. The optional temporary-fixture helper uses an already-locked
dependency and does not change the root production lock; the standalone
Relay dev dependency on Graph Core needs its own regenerated/reviewed lock.
New exact-revision integrated CI is pending.

Next gate: review the coherent production data model, authenticated typed
events and device/key lifecycle, including full writer inventory, version
alignment between Android and desktop, bootstrap, conflict resolution,
backup/restore, and native client acceptance. No user-data or product release
until those gates are explicitly verified.
