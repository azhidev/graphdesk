# SYNC-01A synthetic protocol contract specification

This is a deliberately narrow executable reference fixture for proposed
causal per-field behavior, durable local outbox and exact duplicate receipts.
It is not GraphDesk Core, a deployed relay, a security implementation, a
database schema migration, or a real-device test. It uses fictional strings
and temporary independent SQLite databases. The fake relay receives synthetic
plaintext bytes solely to check retry/dedup semantics; it cannot be used for
real data or as evidence of E2EE. Actual sync must use the reviewed encrypted
protocol and existing Rust Core writers, not this second model.

Run from this directory with Python 3 and its standard library:

    python3 -B -m unittest -v test_protocol_spec.py

Evidence 2027-01-01: Python 3.12.16 on isolated x86_64 cloud workspace;
9 tests passed, including all 24 delivery permutations for a four-event DAG,
duplicate deliveries, offline concurrent text/explicit resolution, stale
resolution, delete/edit, missing-parent persistence, graph isolation and
cross-entity invalid dependencies, atomic modeled rollback, lost ACK, exact
retry and modeled relay restart. Test files are deterministic; temporary
databases are discarded by the test runner. No user graph, network or secret.

Limitations: only same-field causal heads; no actual pages, journal identity,
outliner ordering, Core transaction writer coverage, encryption, authentication,
real network, distributed checkpoint compaction, hostile encoding bounds or
process-kill/disk fault injection. The simulated rollback is not a real
crash test. Further tests must use the actual implementation, vetted crypto,
and synthetic graphs before production use. See docs/sync-protocol-adr.md.
