# Bundled SQLite security gate — RUSTSEC-2026-0459

A fresh RustSec audit of the **synthetic relay lock** at
[`5878c6f`](https://github.com/azhidev/graphdesk/commit/5878c6fa347cd6f8cf3960a86a18c228c03391d2)
([CI 53133606427](https://github.com/azhidev/graphdesk/actions/runs/53133606427))
passed all five HTTP/storage tests but failed the dependency scan for
`libsqlite3-sys 0.38.2`, medium 6.8, [RUSTSEC-2026-0459](https://rustsec.org/advisories/RUSTSEC-2026-0459.html)
(CVE-2026-119375). The exact existing Core/FFI lock and CORE-12 desktop
baseline also name 0.38.2, and Graph Core selects bundled SQLite. This is a
real dependency issue, not evidence that any user's data was compromised.

According to the advisory, opening a less-trusted database together with an
incompatible, attacker-supplied WAL file can expose process memory. This is a
local file-opening issue, not an unauthenticated remote Relay exploit and not
evidence of corrupted data. Avoid accepting untrusted graph/WAL pairs and
do not sync SQLite/WAL/SHM files. E2EE does not make vulnerable local SQLite
libraries safe.

## Isolated upgrade candidate

The advisory lists `libsqlite3-sys >=0.39.0` patched, and
[rusqlite 0.41.0](https://github.com/rusqlite/rusqlite/releases/tag/v0.41.0)
updates its bundled SQLite to 3.54.0. Use the smallest reviewed compatible
version-family step, exact rusqlite 0.41.0, in **both** Core and FFI, and
independently in the standalone Relay candidate. Resolve the matching patched
native library with the locked toolchain. Initial CI prints exact candidate
lock bytes/diff for review; the root manifest on this isolated branch intentionally
awaits a matching lock update. No change to applied migration SQL, schema history,
personal graphs, installed package, Tauri UI or Android UI; no default/main
merge or release. Review lock changes for unrelated drift before pinning them.

Run full Core/FFI and standalone Relay tests on the resolved locks;
verify patched library version and exact digests; repeat advisory scan of
the relay. Scope root security testing to this advisory initially; a full
software and platform security review is still needed. A dependency upgrade
also requires exact native builds and data-preservation/IME/compatibility
acceptance, including Agent1 coordination for independent CORE-12 desktop;
no automatic migration or install on the owner's existing graph.

No exploit reproduction or untrusted DB/WAL file is needed. Native acceptance
and previous tests remain pinned to their recorded binaries and cannot validate
the upgraded candidate. Initial upgrade CI pending.
