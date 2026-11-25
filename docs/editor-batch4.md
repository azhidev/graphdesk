# Desktop stabilization Batch 4 — search and keyboard

Desktop `main` base `ca2eea7` plus uncommitted Batches 1–3. Pre-edit diff,
status, and file copies: `test-artifacts/editor-batch4-baseline/` (ignored).

## Search behavior and tradeoffs

Desktop search quoted the entire input as a `unicode61` FTS5 phrase, with no
prefix wildcard and no within-token postings. A quoted `desk` could not match
the token `GraphDesk`. Desktop IPC now combines two existing token searches
(exact phrase and last-token prefix) with indexed literal substring matching.
It returns up to 100 pages and 100 blocks, deduplicated by identity. Exact page
title ranks first, then exact word/phrase, prefix, and other substring. Within
a token tier the old BM25 rank is retained; ties use SQLite rowid. At equal
tier pages precede blocks. The literal tier uses SQLite rowid order. Existing
phrase-only Core callers retain their contract.

The bundled SQLite supports FTS5 trigrams. Migration 11 backfills contentless
postings and maintains them transactionally on insert, edit and delete. It
does not store another copy of source text, add a dependency, modify earlier
migrations, or change recovery/schema permissions. A prefix-only FTS index
would not find `velop`; a `LIKE '%…%'`/`instr` scan over canonical rows would
touch unrelated content. `instr` is used only to verify postings candidates,
including original spelling when that mode is selected. No SQL wildcard or
raw FTS operator is constructed from the input. Search stays in the existing
worker invocation and uses bound expressions; the sidebar retains its 200-ms
debounce and generation guard and now stops issuing queries while closed.

Persian-friendly mode uses the existing search-only Arabic/Persian Yeh, Kaf and
digit mapping, NFC, and treats ZWNJ as a space, not as word joining. Original
spelling does not opt into those equivalences. English is case-insensitive.
Canonical displayed strings are unchanged, including combining marks and bidi
text. The UI selects whole results as before; it does not insert character-level
highlight spans. Punctuation-containing queries are literal, not FTS syntax.
One- and two-scalar needles can match titles, words and prefixes; they do not
scan for arbitrary infixes (the trigram minimum is three). Very common terms can
still have large postings. Long inputs over 1,024 UTF-8 bytes are ignored.
This is not fuzzy matching and does not add spelling correction.

## Keyboard

**Ctrl+Shift+[** collapses and **Ctrl+Shift+]** expands in the focused block
textarea. The audit left Ctrl+Up/Down to native paragraph navigation and found
no overlapping GraphDesk bindings for the bracket chords. Physical bracket
codes work in either text direction without changing existing history or task
shortcuts. Leaf, repeated and already-satisfied requests are no-ops. Pending
work, IME and an active reference list do not change the outline. Both chords
use the disclosure/menu operation and existing session-local collapse state.
A still-visible active block keeps its native selection; collapsing a parent
through another control moves a hidden active descendant to that parent. The
Batch 3 halo follows the same state. See the disclosure tooltip/block menu.

## VM benchmark

Ubuntu 24.04, bundled SQLite, Rust debug Core test, isolated copy of the existing
5,000-block/25-page mixed-script fixture (depth 0–4, mostly short notes with 20%
longer notes; many repeated terms). Both implementations used the same upgraded
fixture and runtime; each case opened a new connection, timed its first query,
then made 60 warm calls. First-query figures are *connection-cold*, not
disk-cold (OS caches not evicted). Times are milliseconds, rounded:

| Query | Old first / median / p95 | New first / median / p95 | Hits old → new |
| --- | ---: | ---: | ---: |
| `review` exact | 8.91 / 3.19 / 3.44 | 4.60 / 3.36 / 3.65 | 100 → 100 |
| `chec` prefix | 0.31 / 0.11 / 0.13 | 2.89 / 1.98 / 2.26 | 0 → 100 |
| `isions` infix | 0.26 / 0.10 / 0.11 | 3.85 / 3.40 / 3.70 | 0 → 100 |
| `ریزی` Persian (also a token at the ZWNJ boundary) | 2.28 / 1.95 / 2.12 | 4.24 / 3.09 / 3.83 | 125 → 125 |
| `e` short prefix | 0.29 / 0.10 / 0.14 | 3.11 / 2.08 / 2.31 | 0 → 100 |

`dbstat` measured 1,581,056 bytes (~1.51 MiB) allocated to trigram objects,
about 33% of the 4,849,664-byte original fixture. The fixture started at v5;
total upgrade time was ~190 ms and includes migrations 6–10, so it is not an
isolated v11 timing. Indexing adds write and storage work; title/content-only
triggers skip same-text updates. No GUI latency, ongoing RAM/CPU, file-write
amplification or native filesystem performance is inferred from this run.

## Verification

Focused verification: 63 Node checks, two new Core search tests, the v9
upgrade-regression test, 20 real SQLite schema tests, Svelte check with zero
errors/warnings, frontend build and locked production-asset binary build.
Production WebKitGTK 2.52.6/Xvfb smoke used real IPC, disposable SQLite and
native XTest input. It exercised exact-title ranking, English and Persian
infix, keyboard source opening, selection across keyboard collapse/expand,
RTL/dark and exact persisted identity/text. Six component checks passed with
synthetic IPC and composition events for the shortcut guards.
The Batch 3 real-IPC smoke also passed on the schema-11 binary, including
inline first-note persistence and writer-lock crash recovery.

```sh
cargo test --offline --locked -j 1 -p graph-core partial_search
cargo test --offline --locked -j 1 -p graph-core partial_search_fixture_benchmark -- --ignored --nocapture
cargo test --offline --locked -j 1 -p graph-core timeliness_migration_upgrades
/usr/bin/python3 -B -m unittest discover -s tests -p test_schema.py
node --test tests/editor/{editor-batch4,editor-batch3,editor-batch2,navigation,editor}.test.mjs
npm run check && npm run build
xvfb-run -a -s '-screen 0 1300x1000x24 -nolisten tcp' dbus-run-session -- /usr/bin/python3 tests/webview/editor_flicker.py 3 1300 batch4
/usr/bin/python3 tests/webview/smoke.py --editor-batch4 --artifacts test-artifacts/editor-batch4/production
```

Real-IPC captures under `test-artifacts/editor-batch4/production/`:
`01-english-infix.png`, `02-exact-title-first.png`, `03-ranked-active-block.png`,
`04-keyboard-collapsed.png`, `05-keyboard-expanded.png`, `06-persian-infix-rtl.png`,
`07-rtl-keyboard-collapsed.png`, `08-rtl-keyboard-expanded.png`.

Fedora/Wayland owner acceptance remains pending. On a disposable upgraded
graph, verify original/Persian search, physical bracket delivery in both
layouts, and native IME candidate behavior with a focused textarea and search
field. Ubuntu Xvfb cannot establish compositor interception or accessibility.
