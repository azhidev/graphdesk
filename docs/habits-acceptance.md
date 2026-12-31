# Real Habits filtering acceptance fixtures (developer only)

Use the [canonical manual acceptance registry](manual-acceptance.md) for current
statuses, scoped owner results and outstanding requests. This document retains
reproducible procedures and historical evidence; older pending statements below
are not current statuses for every scenario.

From the checkout containing `fix(habits): filter graph-wide with bounded cursor
scans`, use the **already installed** pinned Rust toolchain and Fedora prerequisites.
No source editing or manual seeding is needed. No dependencies, migrations, IPC,
production controls, launcher or profile configuration are added by this tool.

## Automatic continuation revision (2026-11-11)

Historical native operator result (reported before this change): Dense All/Due
pagination and Sparse Due **manual continuation** passed the earlier scoped Fedora
checks. Those results remain valid for that implementation, not for the new
automatic-scanning UX. **New native Fedora UX acceptance is pending.** The backend
fixture query trace intentionally still records individual `0,0,30,5` batches.
With default configuration, the GUI now combines the first three calls into one
action. The generated fixture `MANUAL.md` retains its earlier manual-scan wording;
use the updated step 2 below for current GUI acceptance. Fixture tooling and golden
memberships are unchanged. Nondefault tuning changes batch boundaries; restore
the documented defaults and rebuild both components for these golden checks.

Historical Ubuntu checks: frontend check/build, 147 editor tests, 44 schema tests,
both locked workspace configurations (100 core + 37 desktop each), three fixture
example tests, and the fresh-copy nondefault/invalid configuration integration
test passed. These are automated checks, not native UX acceptance. No GUI was
launched and no system/toolchain installation was performed.

Commit-organization review (2026-11-12): 59 focused configuration/scan/UI tests
passed in an isolated index snapshot. After including the already-outstanding
surface translation prerequisite, frontend checking reported zero errors/warnings
and the frontend-only Vite build passed (183 modules). Native/Rust builds,
Rust parser-corpus execution and the Cargo-building incremental integration test
were deliberately not rerun under this review's resource limit. The historical
results above are not new native acceptance or initial-auto-load acceptance.

## Earlier validation record (2026-11-10, Ubuntu only)

Checkout: `/home/worker1/projects/graphdesk`, branch `main`, HEAD
`567cf02b083e88fb261f139a21234009a5a3f224`, with the existing uncommitted
fixture/guide and Habits UI/testing documentation changes preserved. This run
changes only this acceptance guide. Earlier statements elsewhere that the full
workspace checks were unrun describe prior tasks, not this validation record.

On Ubuntu 24.04 `agent-lab` (not the Fedora host), existing Rust/Cargo 1.99.1,
Node 24.21.0/npm 11.19.0, C compiler, GTK 3.24.41, WebKitGTK/JavaScriptCore 2.52.6,
libsoup 3.4.4 and OpenSSL 3.0.13 were available. Cargo was outside PATH and used
via its existing guest-local binary; no tooling/system configuration was changed.

- Locked workspace tests: **99 graph-core + 37 desktop PASS**.
- Locked workspace with `tauri/custom-protocol`: **99 + 37 PASS**. The first
  invocation hit a 120-second command timeout without a reported assertion
  failure; the user approved a longer timeout and the complete rerun passed.
- Fixture example tests (not included in workspace default targets): **3 PASS**.
- Fresh **Ubuntu-only** release build: **PASS**, via
  `npm run tauri -- build --config src-tauri/tauri.linux-alpha.conf.json --no-bundle -- --locked`
  with `RUSTUP_TOOLCHAIN=1.99.1` and auto-install disabled. Its frontend hook
  built 182 modules; optimized Rust build completed in 2m45s. Closed executable
  snapshot: `test-artifacts/habits-native-build-3wtE88XU/graphdesk-desktop`, with
  source HEAD/status and SHA-256 recorded beside it. It was **not launched** and
  is not a Fedora binary or proof of native Fedora runtime compatibility.
- `npm run check`: **0 errors/warnings**; `npm run test:editor`: **113 PASS**;
  `npm run test:schema`: **44 PASS**. These controller/SSR and Python/SQLite
  tests are not native GUI acceptance; Rust adapter tests use Tauri test runtime.
- Fresh real-core fixture generation and separate immutable-source baseline
  verification: **PASS**, 95/215/10 habits, zero events, exact memberships,
  bounds/cursors/exhaustion, independent identities and integrity/FKs.
  VM-only run: `habits-acceptance-integration-20261110T073901Z-230142`.
  Reference: **2026-11-10 07:39:03 UTC**; practical window:
  **2026-11-09 07:39:03 UTC ≤ trial < 2026-11-24 07:39:03 UTC**.
  These are not Fedora artifact paths; generate a fresh Fedora run below.
- Fedora build, native Wayland/GUI/real Persian IME and unexercised native failure
  paths: **BLOCKED here**, pending the user-run Fedora procedure below. No new
  synthetic WebView session or GUI launch was performed during this task.

## Integration gate (repository root)

Use Bash for the copy-paste blocks below.

Preserve uncommitted work; do not reset/stash or require a clean checkout. Record
`git status --short --branch` and `git rev-parse HEAD`. With already installed
Rust 1.99.1, Node 24 and lockfile-installed project dependencies:

```sh
(
  set -eu
  export RUSTUP_AUTO_INSTALL=0
  cargo +1.99.1 test --locked --workspace
  cargo +1.99.1 test --locked --workspace --features tauri/custom-protocol
  cargo +1.99.1 test --locked -p graph-core --example habits_acceptance_fixture
  npm run check
  npm run test:editor
  npm run test:schema
)
```

The workspace runs cover the focused Habits core/adapter tests, but do not run
the example's three tests. Stop on failure; report the exact error and obtain
approval before fixing anything or relaxing assertions. Missing prerequisites
are **BLOCKED**; do not install tooling or change system configuration.

## Fresh Fedora release build (no install, bundles or launch)

Run **on Fedora**, from this repository root, only after integration passes.
Inspect the existing Linux prerequisites/workflow first. No `sudo`, RPM install,
dependency/lockfile changes or GUI launch is performed. The existing Tauri
`beforeBuildCommand` runs `npm run build`; `--no-bundle` overrides the Linux
alpha config's bundling. An executable snapshot is printed only after a
successful build, preventing accidental acceptance of a stale release binary.
Keep source unchanged between checks and build; HEAD alone does not describe
uncommitted fixture/source changes.

```sh
(
  set -eu
  umask 077
  export RUSTUP_AUTO_INSTALL=0 RUSTUP_TOOLCHAIN=1.99.1
  export CARGO_TARGET_DIR="$PWD/target"
  test -f src-tauri/tauri.linux-alpha.conf.json
  if test ! -e test-artifacts && test ! -L test-artifacts; then mkdir -m 700 test-artifacts; fi
  test -d test-artifacts
  test ! -L test-artifacts
  cargo +1.99.1 --version
  build=$(mktemp -d "$PWD/test-artifacts/habits-native-build-XXXXXXXX")
  git rev-parse HEAD > "$build/source-head"
  git status --short > "$build/source-status.txt"
  npm run tauri -- build --config src-tauri/tauri.linux-alpha.conf.json --no-bundle -- --locked
  test -x target/release/graphdesk-desktop
  cp -- target/release/graphdesk-desktop "$build/graphdesk-desktop"
  sha256sum "$build/graphdesk-desktop" > "$build/executable.sha256"
  printf 'Source HEAD: '; cat "$build/source-head"
  printf 'Build directory: %s\nExecutable: %s\n' "$build" "$build/graphdesk-desktop"
)
```

A failed build can leave partial artifacts but prints no successful executable
handoff. Do not launch another old path to work around it. These commands require
existing project dependencies; they do not install/repair npm, Rust or libraries.

## Generate and verify fresh graphs on Fedora (repository root)

```sh
(
  set -eu
  umask 077
  export RUSTUP_AUTO_INSTALL=0
  run="habits-acceptance-$(date -u +%Y%m%dT%H%M%SZ)-$$"
  cargo +1.99.1 run --locked -p graph-core --example habits_acceptance_fixture -- --generate "$run"
  cargo +1.99.1 run --locked -p graph-core --example habits_acceptance_fixture -- --verify "$run"
  fixture="$PWD/test-artifacts/$run"
  printf '\nFixture directory: %s\n' "$fixture"
  printf '%s\n' "$fixture/"{dense.sqlite3,sparse.sqlite3,mixed.sqlite3,manifest.json,MANUAL.md}
  python3 - "$fixture/manifest.json" <<'PY'
import datetime, json, sys, time
m = json.load(open(sys.argv[1]))
for key in ('reference_utc_seconds', 'manual_valid_from', 'manual_valid_until_exclusive'):
    print(key, datetime.datetime.fromtimestamp(m[key], datetime.timezone.utc).isoformat())
if not m['manual_valid_from'] <= time.time() < m['manual_valid_until_exclusive']:
    raise SystemExit('BLOCKED: regenerate; manual time assumptions expired/not started')
PY
)
```

Missing Cargo/toolchain or `sha256sum` means **BLOCKED**, not a successful
generation/verification. Do not install or repair tooling as part of acceptance.
Omitting arguments generates a unique UUID-named run. `--generate` accepts only
a single `habits-acceptance-…` name beneath the checkout's ignored `test-artifacts`.
It atomically reserves a new private directory; existing directories/files,
traversal and symlink targets are refused. It never recursively deletes output.
Keep artifact directories private; this is not a defense against a malicious
same-user process racing path replacement. Do not run against concurrently open
or edited graphs.

Each successful run contains **exactly three** real SQLite graphs, enabled for
the bundled Habits extension, with no initial events:

| Graph | Initial membership | Limit-30 query batches |
| --- | --- | --- |
| Dense | 95 active negatives D001–D095 | All/Due: 30,30,30,5 |
| Sparse | S001–S180 future positives; S181–S205 due positives; S206–S215 negatives | Due: 0,0,30,5; All: seven 30s then 5 |
| Mixed | P1/P2 due; F1/F2/F3 future; N1/N2 negative; A1/A2/A3 archived | All: 7; Due: 4; Archived: 3 |

The manifest stores labels, deterministic nonnil UUIDs in actual SQLite query
order, graph identities, exact independent golden ID sets/page lengths, UTC
reference/anchors, SHA-256 checksums, source revision and dirty flag. The dirty
flag does not identify a binary: retain/review the source diff separately.
`verification.json` is the concise initial-baseline result; `query-trace.jsonl`
records every batch's input/output cursor, examined count, returned IDs and
exhaustion. `MANUAL.md` is the short semantic/localized-friendly checklist.
An extra empty terminal lookahead batch is allowed. Empty results alone never
mean exhaustion. Dense verifies the regression where scanning 90 but returning
30 incorrectly skips unreturned matches.

All writers close before hashes/reopen/ready reporting. `INCOMPLETE.json` remains
on generation failure, alongside partial graphs and available traces; exit is
nonzero. Retain these for diagnosis, not desktop acceptance. A manifest alone
does not indicate success: require `verification.json` and no incomplete marker.

## Time and read-only verification

One captured UTC second drives creation and automated checks. Explicit `Etc/UTC`
schedules use a fixed 8,760-hour interval; due anchors are 30 days before reference,
future anchors 30 days after it. The conservative manual window is reference−1
day through reference+14 days (exclusive). Baseline membership and the completion
window stay stable throughout it. The clock/production time source never changes.
Outside that window, verification explicitly reports historical-only assumptions;
**regenerate before desktop acceptance**. Modified graphs may have changed schedules
or events, so the original window does not promise their manual membership.

After closing the application, for an untouched baseline:

```sh
cargo +1.99.1 run --locked -p graph-core --example habits_acceptance_fixture -- --verify habits-acceptance-RUN
```

Verification is read-only **with respect to supplied files**: immutable SQLite
inspection prevents even WAL/SHM creation; existing sidecars are refused. Graph
identity, enablement, counts, integrity and foreign keys are checked. Because the
public `Graph` API has no read-only constructor, real-core reads run on a new
private temporary byte copy. Exact current migration history is inspected before
core open on that copy, so old/altered histories are rejected, not upgraded or
repaired. Source checksums are compared before/after. Only this owned temporary
copy is cleaned up. The verifier never opens arbitrary supplied graph paths,
personal profiles, registries or recovery stores. Its JSON goes to stdout, batch
diagnostics to stderr; it does not replace the original verification summary.

After intentional manual edits, use **`--verify-modified`** instead. This still
checks structure, identity, enablement and bounded/terminal/no-duplicate query
behavior at the **recorded** instant, but does **not** enforce initial checksums,
definitions, counts or expected membership. Output says
`modified-structural-only-NOT-baseline`; it is not baseline acceptance or an
automated assertion of your manual edits. Events later than reference are not
visible to historical status checks. Observe those mutations in the live app.

## Launch the real desktop separately (do not launch automatically)

Use the **Fedora** build directory and fixture directory printed by the separate
successful commands above, not any earlier VM paths. No normal launcher/profile
is touched. Close any previous acceptance instance before restarting it.

Inspection: preferences/registry use Tauri `app_config_dir`; demo graphs use
`app_data_dir`; recovery uses `app_local_data_dir`; WebView storage/cache follows
the data/cache roots. Set all four XDG storage roots, including state. Keep the
existing `XDG_RUNTIME_DIR`/display connection for Wayland and input sockets; it
is not an application profile. The Linux single-instance plugin identifies the
app on the **session D-Bus**, independently of XDG paths: use `dbus-run-session`
to prevent forwarding to a normal-profile instance. The `graphdesk run` wrapper
is not present in agent-lab/PATH or the repository, so its Fedora implementation
could not be inspected; this procedure directly launches the checked executable
with explicit isolation rather than relying on that wrapper.

```sh
read -r -p 'Printed Fedora build directory (absolute): ' build
read -r -p 'Printed Fedora fixture directory (absolute): ' fixture
(
  set -eu
  umask 077
  export RUSTUP_AUTO_INSTALL=0
  test "$(dirname "$build")" = "$PWD/test-artifacts"
  test ! -L "$build"
  test "$(dirname "$fixture")" = "$PWD/test-artifacts"
  test ! -L "$fixture"
  case "$(basename "$build")" in habits-native-build-*) ;; *) exit 1 ;; esac
  test "$(cat "$build/source-head")" = "$(git rev-parse HEAD)"
  sha256sum --check "$build/executable.sha256"
  cargo +1.99.1 run --locked -p graph-core --example habits_acceptance_fixture -- --verify "$(basename "$fixture")"
  base=$(mktemp -d "$PWD/test-artifacts/habits-native-profile-XXXXXXXX")
  mkdir -m 700 "$base/config" "$base/data" "$base/cache" "$base/state" "$base/graphs"
  cp -- "$fixture/"{dense.sqlite3,sparse.sqlite3,mixed.sqlite3} "$base/graphs/"
  printf 'Retain profile for restart: %s\nBaseline manifest: %s\nOpen copies only:\n' "$base" "$fixture/manifest.json"
  printf '%s\n' "$base/graphs/"{dense.sqlite3,sparse.sqlite3,mixed.sqlite3}
  XDG_CONFIG_HOME="$base/config" XDG_DATA_HOME="$base/data" \
    XDG_CACHE_HOME="$base/cache" XDG_STATE_HOME="$base/state" \
    dbus-run-session -- "$build/graphdesk-desktop"
)
```

The build and fixture directories must be the tool-produced private directories,
not symlinks or arbitrary graph locations. Copying occurs only after baseline
verification confirms closed graphs. Leave these baseline graphs unopened and
unchanged; the application may add today's journal even on an initial open.
The copies deliberately retain their baseline graph identities, isolated by the
new profile. Do not open both baseline and copy in that profile.
A genuinely fresh profile may first open the bundled Demo; use Open graph to
select only the printed acceptance copies. This is not a remembered personal graph.

Restart with the **same printed profile** and executable (do not rerun the copy
step). In the same terminal, with `build` still set:

```sh
read -r -p 'Printed profile directory (absolute): ' base
XDG_CONFIG_HOME="$base/config" XDG_DATA_HOME="$base/data" \
  XDG_CACHE_HOME="$base/cache" XDG_STATE_HOME="$base/state" \
  dbus-run-session -- "$build/graphdesk-desktop"
```

Keep the printed paths for that step. Never use the normal launcher.
Do not inspect normal recovery/preferences. If the private bus prevents access
to the installed Persian IME, mark the native input step BLOCKED rather than
altering bus/security/system configuration or claiming synthetic input suffices.

## Numbered native checklist

Use semantic filter/control names or their localized equivalents. Report each
requested registry ID with PASS/FAIL/BLOCKED and the actual observation; retain
source/build, environment, date and evidence in the canonical registry.

1. **Dense95:** open its printed copy, select Habits, then All active and Due and
   negative. In **each** filter, traverse 30/30/30/5 rows: D001–D095 exactly once,
   including D031–D090. Continue must disappear/disable at explicit exhaustion;
   no cursor loop. The UI retains one batch, not 95 accumulated rows: tally labels.
2. **Sparse215:** select Due and negative and traverse to exhaustion. Backend
   trace has two nonterminal 90-candidate scans with zero IDs, then 30 and 5
   matches: S181–S215 exactly once. **No clicks through the two empty batches:**
   initial load automatically shows S181–S210, then one Continue shows S211–S215.
   Observe searching feedback and keyboard-accessible Stop, never an intermediate
   final “no habits” state. For a graph with more than three empty scans, verify a
   clear incomplete-search status and manual Continue with a fresh budget. Stop
   during scanning, then Continue: no skipped/duplicate rows or changed evaluation
   instant. Rapid filter changes/graph departure must ignore old replies. Backend
   `query-trace.jsonl` is evidence of core batches, **not proof of GUI behavior**.
   All active has 215; Archived has none. The 60-second refresh may reset a cycle;
   finish a traversal promptly or restart it, rather than counting refresh repeats.
3. **Mixed10 baseline:** compare exact manifest sets: All = P1,P2,F1,F2,F3,N1,N2;
   Due/negative = P1,P2,N1,N2; Archived = A1,A2,A3. Counts are 7/4/3.
4. **Mixed acknowledged mutations:** complete P1 → Due = P2,N1,N2; void its
   completion → P1,P2,N1,N2; restore → P2,N1,N2. All and Archived stay unchanged.
   Void again, archive P1 → All loses P1, Due loses P1, Archived gains P1
   (6/3/4). Unarchive → original exact sets (7/4/3). History stays accessible and
   corrections remain visible; wait for acknowledgements after each action.
5. **Reconciliation/isolation:** click Due → Archived → All rapidly; only the
   final All set may win. Switch Dense → Sparse → Dense; no S labels, old cursor
   or stale continuation may appear in Dense. Start a dirty Mixed edit, attempt
   leaving, Cancel → original form/text retained; explicit Discard → departure
   permitted with no unintended habit update.
6. **Restart:** leave P1 completed (Due = P2,N1,N2), close normally, restart with
   the same isolated profile/executable. Reopen Mixed copy if necessary: completion
   history/state and acknowledged membership persist. Baseline files stay untouched.
7. **Native presentation/input:** narrow the window, switch to Persian/RTL, Tab/
   Shift+Tab through filters/details, enter real Persian text in an edit form,
   commit/cancel an IME candidate if available, then discard the edit. Expect no
   clipping, inaccessible Continue, focus loss, preedit submission or text loss.
   Mark unavailable real IME/compositor coverage BLOCKED, not PASS.

Current results belong in the [registry](manual-acceptance.md), not a second
status table here. Historical trial limitation: read/write/timeout failures were
BLOCKED / not injected; this is not evidence that their native paths passed.

Close the app before checking/copying files. Use `--verify` only on the unopened
baseline run. The copied interactive graphs live outside the fixture verifier's
accepted run layout; verify their mutations in the real app, not with an initial
golden assertion. No unsafe fault injection or production edits are required.

These real Rust/SQLite checks are not desktop/WebView/Wayland/IME acceptance.
Record native app/source revision, OS and actual pass/fail separately. Calendar,
timezone and input UX remain covered by the existing [Habits UI](habits-ui.md)
acceptance procedure; the fixture does not change those implementations.
