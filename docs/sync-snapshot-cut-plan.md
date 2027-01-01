# SYNC-01B follow-up — authenticated logical snapshot read cut

**Design and test plan only.** No bootstrap code or enrollment. Use two new
disposable replicas and the [integrated encrypted probe](sync-e2e-probe.md)
for this gate. Start with one authoritative source, no compaction and the
two supported mutation kinds. Reject unsupported domain state, unresolved
inbox work, incomplete history or unverifiable membership before import.

## Proposed invariant

A single consistent SQLite read transaction fixes cut C at its **first read**.
Export the logical graph, causal head and the exact set of already materialized
event IDs and their sealed bytes from that view, including unacknowledged
local events. Exclude drafts, credentials and derived search rows. The new
device imports those IDs as deduplication evidence, never as its own outbox.
The source retains responsibility for uploading its unacknowledged events.

Bind the snapshot version, graph identity, authorized source and epoch,
schema/capabilities, cut identity, heads, event evidence and all ordered
content chunks to one signed, end-to-end encrypted manifest. Authenticate
membership, completeness, bounds, freshness against a trusted checkpoint and
every chunk before exposing a fresh, separately built graph. An incomplete
import must be disposable. Do not copy an open database or replace a live graph.

For the bounded proof, replay from relay cursor **zero**, including uploads
between C and publication. A publication cursor cannot identify membership
in C. Verify each envelope, then compare event ID and exact wire to the
imported or subsequently committed receipts. Exact matches are no-ops.
Different bytes for the same ID halt progression. Apply unseen changes and
their receipts atomically in causal order, leaving missing dependencies
durably pending. Keep the downloaded position separate from applied progress.
A future shorter replay needs a proven gap-free authenticated prefix.

## Deterministic acceptance fixtures

Use transaction barriers and a second writer connection in WAL mode. Avoid
sleep-based scheduling. Compare canonical rows, all timestamps, revisions,
head, receipt bytes, pending state and zero receiver echo after reopen.

1. Commit page P offline. Pin C by reading the graph, then commit a text
   change Q with parent P while export is paused. Upload Q at cursor 1,
   finish the snapshot containing P alone, publish it, then upload P at
   cursor 2. A fresh import must apply Q exactly once using P's imported
   head. Late P must verify and deduplicate without a second root or revision.
   Repeat with P uploaded first and with upload retries on both sides.
2. Repeat with an acknowledged pre-cut event and an unacknowledged pre-cut
   event, one-item pull pages, duplicate deliveries, and a child arriving
   before its absent post-cut parent. Restart before publication, mid-import,
   after download, after staged apply failure and after commit before ack.
   Replaying from zero must converge without skipping or double-applying.
3. Substitute a validly signed different envelope for P, omit or reorder a
   chunk, mix graph IDs or epochs, change the head, or replay an older
   manifest. Require explicit rejection or quarantine, unchanged prior state
   and no progress past an unaccounted gap. Missing trusted freshness evidence
   blocks the rollback-resistance claim.

Retention, size limits beyond the small fixture, concurrent conflicts,
checkpoint trust and recovery policy remain separate review gates.
