# GraphDesk architecture (Milestones 1–6)

M10.2 adds the [Habits host renderer](habits-ui.md) in `src/lib/habits/`, using
the existing typed, revocable M10.1 capability. App only selects the trusted
renderer and applies departure guards. No generic UI-contract expansion or schema
change is needed; the editor remains mounted during Habits navigation.

M9 adds the [bundled extension foundation](extensions.md): an internal versioned
host contract, per-graph activation and bounded Rust-owned JSON storage (schema 6).
No third-party execution/loading, public SDK or unrestricted extension access.
Historical sections below retain their original milestone scope.

## Android writing-first review scope

Post-v17 design review only. Compare the current feed with a separate day
index and lazy block retrieval; compare shared row layout and coordinated
editing sessions with replacement renderers. Preserve canonical identity,
transactional history, autosave, recovery and session guards. Evaluate Daily
Templates at the first day creation boundary, not during rendering. New
persistence and shared contracts require design review before implementation.
See the [ordered gates](android/roadmap.md#writing-first-sequence).

### v17 source findings and proposed decisions

Read-only review of `1dafecb`; no runtime attribution. `WorkspaceContent.kt`
already uses a single LazyColumn, sticky dates and UUID-keyed lazy rows.
It also iterates revealed days outside lazy rows, maintains per-day effects,
builds flattened tree/index data and measures short sections to fill the
viewport. `JournalHistory` retains revealed outlines. Lazy composition is
not lazy retrieval. `library.rs::workspace_journal_history` gets up to five
eligible dates via `previous_journals` (the fifth signals more), materializes
up to four whole outlines and returns them together. Initial idle checks do
not reserve time for input. These paths expose work, not proof of jank.

| Alternative | Benefit and decision gate | Cost or risk |
| --- | --- | --- |
| Preserve flat list; isolate immutable day projections from focus, selection and refresh signals | First choice if main-thread work scales with revealed days. Recompute only affected branches/days; retain stable keys. | Invalidating too little can leave folded rows, drag targets or edits stale. |
| Chronological metadata cursor plus bounded lazy day bodies | If traces implicate batch reads or allocations, compare current batch with one-day loading first. Then test a small metadata window, loading the next complete body before reveal. Prioritize explicit requests over speculative work. | More gate crossings, stale eligibility, late reveals, scroll restoration and eviction complexity. Recheck session/page/revision; pin visible, editing, recovering and pending days. Never evict unsaved state or insert guessed-height bodies above the reader. |
| Nested list per day or one eager day item | Local day ownership, but no demonstrated need. Avoid as default. | Competing scroll and focus owners, sticky dates and drag across days; eager day loses block virtualization. Splitting days also cannot fix a single huge Today. |

`JournalDesign` and `JournalEditControls` already share a top-aligned frame,
25 sp line height and row minima (36/42 dp compact/regular). Root typography
differs from child typography. Task checks consume conditional width, selection
substitutes footer space, depth animates padding and multiple effects can
request scroll. Extend the shared row shell to own rails, bullet, task gutter,
text constraints and first baseline; compare stable gutter vs margin placement
on narrow screens. Keep selection paint independent of dimensions. Give one
owner responsibility for anchor correction after layout, respecting user
scroll and real wrapping. Test editing with live IME, not only static text.

`JournalBlockEditor` already owns logical focus, per-block capture, revision
checks and save queues. The focused row alone mounts the `BasicTextField`;
`EditingJournalBlock` requests focus and keyboard on entry/refocus and may
exit on blur. Enter/removal await structural results; reorder separately pins
the field. A gap between input connections is plausible, not measured.
Coordinate transfer in a session-scoped owner: retain source until target is
ready, match acknowledgements by session, scope, block and transfer generation,
ignore stale blur and cancel on explicit exit. Preserve composition, selection
and failed drafts; never steal focus after navigation. Only an unconsumed
background tap exits, not a drag, control or row tap. Consider a persistent
input host only if traces prove remount gaps survive coordination; overlay
positioning, accessibility, cursor and bidi selection make it higher risk.

### Daily Templates proposal (not implemented)

Start disabled. Edit a graph-local ordered tree with local node IDs, parent,
text including `[[links]]`, and existing task status. Validate size, order,
depth and cycles; localize starter content once, never translate saved text.
Prefer graph-owned versioned configuration for atomic reads over Android-only
preferences that cannot cover every writer. Review migration, older clients,
backup and limits before choosing storage. No schema or API approved here.

`Graph::create_journal` (including explicit link ensure) and
`Editor::submit_note_inner` (first inline focus and capture) independently
insert journals today. Propose a common transaction-local creation helper.
Only the winner of absent→created initializes, in the same immediate transaction
as the triggering operation. Use fresh block UUIDs, normal reference/index and
revision maintenance, existing request IDs and tombstone checks. Roll back all
on failure; retry reads the winner. Never infer newness from zero blocks.
Calendar lookup, draft-only capture and history must not create days. Explicit
creation may make template-only days eligible for existing nonempty history.

Default proposal: append the user's inline root or capture once after the tree,
focus the inline root, preserve capture acknowledgement. Keep seed rows as
the creation baseline; undo the user insertion separately, not by regenerating
from today's preferences. Test simultaneous first writes, same-ID retry,
failure between child inserts, stale sessions, undo/redo after config change,
cleared days, disabled mode, Jalali midnight and cross-graph isolation.

**2026-12-29 isolated lifecycle pilot (uncommitted, not validated):** extract only
absent journal page/row insertion into a private transaction-local helper used by
both writers. Preserve their existing validation, lookup, history and retry checks,
reference resolution, transaction ownership and commit order. This does not seed
templates, establish durable day provenance, approve storage/API, or close CORE-12.
The focused regression covers both creation orders and retry identity; compilation
and execution are pending. See [testing](testing.md#daily-template-lifecycle-pilot).


**2026-12-29 Schema 13 isolated Core candidate (owner-approved design):**
The trigger is the first deliberate persisted block write, not creation of an
empty day by ensure/open/date link. Migration 013 records all existing days as
legacy; absent state means pending. The graph-local date-keyed terminal state
survives deletion and clear; a deletion of a pending day is terminal. First
write while disabled records skipped in the same IMMEDIATE transaction as the
requested insert. Existing terminal outcomes are never changed by later writes.
Guard pending block insertion at SQL level even on an already-open stale writer;
this is not full stale-client exclusion. Close older clients before migration.
Previously deleted dates absent from pre-13 databases cannot be reconstructed.
No seeding, config, FFI, UI, release or real graph upgrade is approved here.
The earlier lifecycle-only candidate passed Core CI at a695f8e (183 passed,
1 ignored, run 52584336357). Schema 13 local Core retest passed 190 tests,
0 failures, 1 ignored after correcting the artificial schema-9 fixture.
See [testing](testing.md#daily-template-lifecycle-pilot); native integration,
real-file migration and CORE-12 manual acceptance remain open.
CORE-12 manual acceptance and full template implementation remain open.

#### Daily Template Core MVP (isolated Schema 14 candidate)

Graph-owned revisioned configuration is stored in migration 014, disabled by
default, with an ordered parent-first tree (64 nodes, depth 8, 16 KiB compact
JSON). Editing a template preserves existing journal blocks and activation
boundary. Enabling or re-enabling starts no earlier than the day after the
explicit client civil date; it never retroactively seeds earlier dates. The
cutoff does not reconstruct unknowable pre-13 deletion history. Migration 013
terminal outcomes remain unchanged. The three first-write paths atomically
record applied/skipped, create fresh seed UUIDs with reference/revision
maintenance, and persist the user block. Append returns seed rows in its
visible diff but keeps seed rows outside user undo; capture UI must refresh
its page on first initialization. A stale schema-13 skip cannot consume a
pending eligible day; all old clients must still close before upgrade.

Four targeted Core tests passed (2026-12-29, Runflare); full Core CI, FFI and
native settings/preview integration, real upgrade and CORE-12 manual acceptance
remain pending. Development may proceed in parallel; the manual gate is a
release prerequisite. See [testing](testing.md#daily-template-core-mvp-schema-14).

#### Daily Template v2 presentation (isolated Schema 15 candidate)

The full-page Android settings editor is the only style-editing surface in
this slice. Optional typed `h1/h2/h3` and an allowlisted icon ID live in the
revisioned template JSON and seed `graphdesk.template_presentation` in existing
`block_properties` in the same first-write transaction. Plain blocks use no
presentation property. One page-scoped read projects style through UniFFI;
Android reading and inline editing reserve matching geometry. No historical
restyling or duplication. Existing schema-14 JSON decodes with no presentation.
Migration 015 adds current-writer guards to configuration and initialization,
preventing old already-open template writers from dropping metadata or seeding
an unstyled day. Close older clients before migration: the guards are not a
general mixed-version lock. Existing migration history rejects a future schema;
that refusal does not establish byte-for-byte unchanged DB/WAL sidecars.
CORE-12 manual acceptance, exact revision CI and native testing on disposable
data remain release gates. Desktop style rendering is not implemented in this slice.

### Canonical schema 12 integration candidate

Android migrations 1–11 are the only canonical history. Migration 12 adds the
desktop trigram search index and its write triggers. Both adapters use
`graph-core`, while desktop ranked prefix/substring search and Android's bounded
phrase previews keep their respective APIs. The explicit Android graph-open
path retains catalog identity guards; the desktop candidate/activation gate is
unchanged. Core history checks identify and reject the legacy desktop v11 fork
without treating it as a valid prefix. The clients retain separate builds and UI.

Only existing Android graphs require an upgrade. Test with disposable copies,
retain closed backups and verify rollback before adoption. Keep Daily Templates
and canonical journal-day lifecycle design separate from this integration; a
search migration does not restore missing legacy day provenance. No Sync work.

**2026-12-19 source update (v18 CI built; device validation pending):**
No persistence or FFI contract changed. The shared row shell now exposes one
block type scale for every depth, `JournalBlockGeometry` for row/gutter/frame
dimensions, and task artwork in the fixed leading gutter so task status does
not shift text. Editing focus transfers suppress blur exit during Enter/empty
removal, and an unconsumed blank-background tap exits editing. [CI run
`50542228155`](https://github.com/azhidev/graphdesk/actions/runs/50542228155) at
`f636c0e` passed the JVM suite, compiled the instrumentation APK and signed both
code-18 debug/profile APKs; see [v18 evidence](../testing.md#android-v18).
The [owner's v18 feedback](manual-acceptance.md#android-v18) did not accept
geometry or keyboard continuity. The local follow-up shares font padding,
line-height and row measurement between read and edit and separates root
spacing from the row anchor. The outgoing field stays composed during focus
handoff where its row survives. The v19 controller tracks the native field
owner separately from the logical destination. Until real blur, final IME
updates go to the original block and are flushed through its serialized save;
callbacks after blur or a session change are rejected. There is still a native
input-session transition, not a persistent
input connection. A persistent host would have to own caret/selection and
composition routing, follow keyed lazy rows, and isolate session changes;
its extra lifecycle and accessibility risks do not justify implementing it
without physical IME evidence. No persistence or FFI changes were made.

### Post-v19 Journal changes (no schema migration)

Local source implements the editing and writing-first changes; Android checks
are still pending. Item IDs,
dependencies and acceptance criteria are authoritative in the
[Android roadmap](android/roadmap.md#ordered-tasks); owner results
are in the [manual acceptance registry](manual-acceptance.md#android-v19).

- **Continuous editing (`AND-EDIT-02`):** the v19 report passed direct
  block-to-block switching and failed empty-block Backspace keyboard continuity
  (dismissed/reopened keyboard). The source-field removal path is separate from
  direct-switch focus handoff and must be fixed independently, keeping the
  keyboard visible, neighbor focus/caret, drafts/autosave, undo/redo and data
  integrity without regressing the passing path.
- **Display-only Journal filter (`AND-JOURNAL-04`, `AND-JOURNAL-01`):** filter
  state projects the acknowledged outline for display only; no writes, task
  changes, reordering or schema impact. Matching blocks keep original order/
  depth; visible descendants of hidden parents remain visible with structural
  context and are never promoted to roots or given hidden-block actions.
  Filter state is view state; graph persistence is not requested.
- **Journal settings and scroll modes (`AND-JOURNAL-05`, `AND-JOURNAL-01`):**
  graph-scoped persistent preferences (ideally reusing the existing
  graph-scoped preference approach with global/managed defaults) control
  Day-by-day vs Continuous scroll and independent Related Pages, Tracked Time
  and habit-schedule/deadline visibility. Preferences must survive restart and
  graph switch with safe defaults. Both scroll modes share the same minimum
  viewport-height day layout, with longer days growing naturally. Day-by-day
  snaps to one adjacent day start per gesture in either direction (while tall
  days scroll normally inside the day) and Continuous scrolls freely across
  day boundaries; Continuous also removes only the day-boundary restriction on
  loading earlier history. Preserve sticky headings, scroll anchors,
  editing/keyboard and history boundaries. One graph-scoped scroll mode is
  updated symmetrically and applied live (Day-by-day ↔ Continuous). Preferences
  are Android presentation state, not part of graph history or storage.
- **Habit schedule/deadline presentation (inside `AND-JOURNAL-05`):** core
  habits already define positive/negative kind, optional Fixed/After
  Completion schedule with anchor/interval/unit/IANA timezone, archived state
  and `due_state` at an explicit evaluation instant; negative habits have no
  schedule/due state, and reminders/snooze are separate. The approved
  [day projection](android/journal-habit-schedule-proposal.md) has a narrow
  session-guarded FFI read; it evaluates a bounded preview and marks incomplete
  results. Android computes only the civil-day bounds and uses the existing
  Habits destination for the full list. The setting is off by default and
  never starts a query for offscreen or loading days.
- **Shared alignment and selection/placeholders (`AND-JOURNAL-03`,
  `AND-SELECT-01`, `AND-PLACEHOLDER-01`):** alignment and secondary-section
  insets should derive from shared Journal layout tokens while preserving nested
  indentation in LTR/RTL. Selection background is presentation state only and
  must be driven by explicit selection, not text focus/empty prompts/resting
  rows; keep accessibility `selected` semantics aligned and preserve search/
  error feedback. Placeholders are transient editing affordances only, with
  accessible names for empty writable content; no data/storage impact.
- **Natural history (`AND-JOURNAL-07`):** remove visible Previous Days UI;
  reveal earlier days with bounded silent prefetch/lazy loading at scroll
  boundaries, preserving newest-to-oldest chronology, scroll anchors, calendar
  navigation, accessibility and both scroll modes. Existing session guards and
  read paths are reused; do not materialize all history at startup. Any change
  to the history retrieval boundary requires review and performance evidence.
- **Today+ capture (`AND-CAPTURE-01`, post-v20 local source):** while reading
  earlier days the end-aligned **Today+** shortcut has two mutually exclusive,
  localized accessibility actions. Tap returns to today's Journal without
  creating a page; long press opens a focused Quick Capture for a Todo in
  today's Journal while keeping the current reading position. Capture reuses
  the existing `JournalController` draft/recovery flow and an atomic
  single-block append path. The graph-scoped recovery store (schema version 3)
  persists note-vs-Todo capture intent with the draft; v1/v2 stores migrate
  older pending notes as ordinary notes (`todo=false`), so existing drafts stay
  readable and never become Todos. Restoring a Todo draft keeps its date, text,
  stable block ID and intent. `Editor::submit_note_with_todo` (used by FFI
  `append_journal_block(..., todo)`) creates the block and its Todo status in
  one transaction; an exact retry confirms or repairs Todo on the same initial
  block ID, while a later conflicting task state returns a conflict rather
  than overwriting it. Draft cleanup occurs only after the block and Todo state
  match; a partial legacy initial block remains resumable. The Android
  controller waits for intent acknowledgment before Add, parks acknowledged
  different-day drafts and never silently retargets unresolved drafts, showing
  success/clearing the draft only after Todo confirmation. Desktop capture
  continues to store ordinary notes (`todo=false`).
- **Seasonal artwork (`AND-JOURNAL-06`):** lightweight local vector/static
  assets with no runtime network or expensive animation, cached/cheap to draw
  and no cold-start regression; original or licensed assets with recorded
  provenance and a visual proposal before replacing current artwork. Season
  mapping must be defined for the displayed date/calendar.

Existing priorities remain cold-start performance, unified block geometry,
continuous editing/keyboard, writing-first simplification, Daily Templates,
data protection/recovery/graph isolation and Undo/Redo. The v20 build includes the
read-only scheduled-habits FFI addition without a schema migration; see the
[test evidence](testing.md#android-v20) for remaining Android validation.

## Boundaries

Desktop modular monolith: Svelte → typed IPC wrappers → Tauri commands → `graph-core`.
The separate [native Android build](android/README.md) uses Compose → ViewModel →
generated UniFFI bindings → `graph-ffi` → the same `graph-core`. Neither app
depends on the other's platform runtime or build tools.
Android's `AndroidGraph` serializes native operations. The initial history batch
and visible-day time summaries wait for idle layout and a frame callback, not a
separate worker or database. [Trace slices](android/performance.md) exclude
queue wait. Pages may be primed on drawer open and refreshed on entry; successful
lists are session-scoped, invalidated on explicit creation and cleared across
sessions. Language/theme use graph-ID preference keys with global fallback;
calendar remains shared. No graph schema change is involved.
The core has no Tauri dependency. `model.rs` contains public DTOs, `lib.rs` owns
transactional graph operations, `editor.rs` owns atomic editor actions and scoped
session history, `migrations.rs` owns schema history, and SQL files
own persistent constraints. These are small modules, not a generic repository framework.
A future CLI can depend directly on the core crate.

`rusqlite` is a mature synchronous SQLite wrapper with explicit transactions and
minimal runtime infrastructure. Bundled SQLite gives consistent FTS5/JSON/STRICT
support across platforms, rather than depending on each OS's SQLite version.
The desktop serializes access through a mutex. Milestone 2 editor commands use Tauri's
blocking-task facility so SQLite work/waiting does not occupy the GUI event loop.
Legacy Milestone 1 commands remain synchronous for compatibility; the editor UI uses
the session-guarded asynchronous commands. Long-running imports/search still need an
explicit workload design, not unbounded work on the UI event loop.

## Ownership and invariants

Each graph is one database; there is no shared graph registry or attached database.
Pages and blocks are separate entities. UUIDs are generated/validated in Rust and
serialized as canonical strings. Renaming changes only page title and its key;
relationships always target UUIDs. Titles are trimmed, NFC-normalized, and keyed
using Unicode lowercase plus NFC. This is not full Unicode case folding or Persian
Arabic-letter normalization; those semantics require an explicit future migration.

SQLite enforces:

- Nonempty titles, unique title keys, stable page/block identity.
- Page ownership, composite `(parent_id, page_id)` foreign keys, no cross-page parents.
- Recursive ancestor triggers prevent cycles on both insert and reparenting.
- Unique integer positions within each root/child sibling group.
- Typed task status, valid JSON, canonical valid journal dates, one journal per date.
- Reference endpoints and cascading removal of owned data and dangling references.

Rust enforces canonical UUID/date input, title-key computation, movement bounds and
explicit cross-page move errors. SQL clients must use the same title-key convention;
raw SQL is not a supported public mutation interface. Foreign keys are enabled on
every core connection, with recursive triggers and a five-second busy timeout.

Appending assigns the next integer position; deletions may leave harmless gaps.
Moving locks the writer with `BEGIN IMMEDIATE`, parks affected siblings at unique
negative positions, changes the parent, and writes compact nonnegative positions.
All changes commit together or roll back. Reordering is O(number of affected siblings),
an intentional simple baseline. No fractional ranks, CRDTs, or background compaction.
Cross-page subtree transfer is explicitly unsupported, not silently partially applied.
Legacy `Graph` subtree/page deletion uses FK cascades: SQLite's trigger-depth limit bounds extremely
deep deletes (typically ~1000 levels); a failure rolls back the statement, not partial data.

References record one edge per source block/target page, not text spans or occurrences.
Milestone 3 adds `inline_references` in migration 3, preserving legacy explicit edges.
Rust parses plain `[[title]]`, normalizes with the existing title-key convention and
synchronizes derived rows within each content/split/history transaction. Migration 3
backfills existing text in the migration transaction. Parsed labels are keyed per block;
resolved targets bind to UUIDs and survive rename without rewriting user text. Unresolved
labels resolve transactionally on page/journal creation or rename. Old labels are not
global aliases: a fresh occurrence uses the current title namespace. Backlinks union
both kinds of edges. Raw SQL content writes do not run the Rust parser and remain unsupported.

History retains inline bindings with row deltas; derived late-resolution changes are
excluded from conflict checks. Page operations resolve null bindings in retained history
as well, so undo/redo cannot retarget a renamed page to a new page reusing its old title.
Existing timestamp/content/explicit-metadata guards remain enforced. Capacity accounting
includes inline data. Title changes themselves are not editor-undo operations.
JSON properties have separate page/block tables to retain real foreign keys; there
is no speculative property-definition/type engine. Task status is an optional block
field, not a separate routine/task subsystem.

## Durability, dates, and portability

Linux, Windows and macOS are targets; native compatibility evidence is tracked in
[testing](testing.md), not implied by the use of Tauri. The desktop receives a
user-entered path as a string and the core uses Rust `AsRef<Path>` and `OpenOptions`
without Unix path concatenation or shell expansion. Bundled SQLite avoids reliance
on system SQLite feature versions. OS WebView, input, file-locking and packaging
behavior still requires native testing.

The adapter owns app-local language, calendar and search-mode preferences in
`preferences.json`, using Tauri's platform path resolver and private atomic writes.
Private recovery storage also stays outside graphs; the core remains independent
of desktop directories. The separate configurable graph registry described below also
belongs to the adapter. M8 adds only a first-run demo under app-data; other graphs
remain user-selected local files. See [startup](startup-graphs.md) and
[data locations and recovery](data.md).

SQLite is authoritative; Markdown will be an interchange format, not a second database.
Disk graphs use WAL and `synchronous=FULL`. Timestamps are UTC Unix seconds;
journal days are ISO 8601 Gregorian `YYYY-MM-DD` civil dates, not UTC instants.
Gregorian/Jalali presentation converts at the UI boundary without changing the
stored identity of the day.

Never copy only a live `.sqlite3` file while WAL may contain writes. Close all graph
connections before copying the database, or use SQLite's backup API/tool. Automated
backup/export is not implemented. Do not put an actively open database on a network
filesystem or treat file synchronization as multi-writer synchronization.

## Migrations

An ordered embedded list applies SQL migrations inside one immediate transaction,
including creation of `schema_migrations`. History records version, name, SQL source,
and application time. Already applied versions are not executed again. Gaps, modified
historical SQL (except CRLF/LF changes), and future versions fail closed. Nonempty
databases without migration history are rejected. Unknown/future versions are checked
before changing journal mode. Applied migration files must never be edited; add the
next version. There are no destructive down migrations.

Version 1 creates the model. Version 2 adds search and rebuilds indexes for existing
data, demonstrating a data-preserving upgrade. Failure rolls back all pending versions.
The complete SQL source in the history table avoids a checksum dependency and enables
exact drift checks; this is consistency detection, not tamper-proof authentication.

FTS5 external-content tables index titles/content with `unicode61`; triggers update
indexes in the same transaction as source changes. Rust quotes literal phrase queries
rather than exposing FTS syntax. Original search preserves existing token behavior;
the optional Persian-friendly mode adds Yeh/Kaf/digit normalization and treats ZWNJ
as a boundary, as described below. Neither mode promises stemming or transliteration.
Search is a rebuildable index, never an independent source of truth.

## Security and validation boundary

Only the local main window receives core capabilities and the explicit `graph-access`
application permission for legacy and editor graph commands. Other windows and remote origins
are denied by the application ACL, verified using the generated context in IPC tests.
No general filesystem/shell/network access or remote pages are configured for the
frontend. The user supplies the graph path explicitly or opts into remembered paths;
there is no automatic filesystem discovery. Content is rendered as text, not HTML.
Databases are unencrypted local files and must only be opened from trusted sources;
hostile database-file hardening is outside this milestone. Graph contents cannot
invoke plugins.
Only the main window can request core window destruction, needed by Tauri's normal
close-event flow after the frontend has flushed outstanding drafts. This does not
grant filesystem, shell, remote-origin or other-window graph access.

## Milestone 2 editor boundary

Native textareas provide editing, selection, bidi and composition behavior. Components
in `src/lib/editor/` are replaceable views over a UI-independent controller. That
controller owns draft text, an ordered request queue, save acknowledgements, visible
traversal, collapsed IDs and focus/selection; it does not apply domain reparenting or
integer-position algorithms. DTOs are acknowledged SQLite state, not an alternative
persistent document format. There is no rich-text JSON, Markdown canonical store,
editor framework, generic command bus or new runtime dependency.

Core `Editor` owns `Graph` and page-scoped undo/redo stacks. Each action runs in one
immediate transaction; compound split and ordering changes cannot partially commit.
Existing `move_block` internals are shared without nested transactions. Split interprets
UTF-16 selections, rejects surrogate-interior/out-of-range offsets, and leaves children,
properties, task state and reference edges on the original UUID. Backspace removal
remains conservative: only empty, metadata-free root leaves with another block remaining.
The explicit Delete action additionally supports complete subtrees and the last block.
No automatic nonempty-block merge exists.

Deletion preparation reads an acknowledged page snapshot (including metadata) and
returns a single-use opaque token, count and confirmation requirement. Only one
pending preview is retained per graph. The controller flushes drafts and holds its
normal operation lock through a labelled HTML modal dialog. Empty metadata-free leaves
skip confirmation. Commit compares the prepared page snapshot under the immediate
transaction, rejecting stale content, structure, ordering or metadata. Tokens are
page/block/session scoped; no migration or new persistent document state is needed.
The whole page comparison deliberately rejects even unrelated same-page changes.
References owned by deleted blocks and properties cascade normally; other pages and
their incoming links are not deleted. History retains exact deleted records, including
explicit edges and inline UUID bindings. Undo restores parents before children; redo
and deletion remove leaves before parents and reject unexpected descendants. This
avoids recursive block cascade depth during editor deletion. Oversized deletions roll
back before commit rather than exceeding the existing undo budget. History is still
bounded and session-only, not durable trash or crash recovery.

History retains only differing rows and metadata/timestamp guards, not persistent page
snapshots. Text saves read only their touched row; structural actions/history replay may
scan the page. Undo/redo validates preconditions, parks affected positions, and restores
UUIDs/order atomically. Unexpected children cannot be cascaded away by history replay.
Failed transactions do not advance history. Typing groups coalesce consecutive saves.
The global 100-entry / approximately 8-MiB limit evicts old history safely; an oversized
entry saves the edit but clears that page's history. Mutable legacy graph access clears
history; creating an unrelated page through the editor does not. External database
commits detected through `data_version` invalidate history. Concurrent external writing
is unsupported, and expected-content checks reject stale text overwrites.

Each opened graph receives a fresh session UUID. Editor reads, mutations, page creation
and history requests check that token under the same lock used by graph switching.
Structured errors distinguish stale sessions, conflicts, invalid operations, missing
entities, busy/storage errors and worker failures. Old queued requests cannot write into
a newly opened graph. Every new command remains covered by the explicit application ACL.

The frontend coalesces text saves (300-ms debounce, one-second maximum wait), serializes
mutations, and never replaces newer drafts with older acknowledgements. Structural
commands flush text first and apply acknowledged topology only. Page/graph navigation
and normal close await the queue; errors retain drafts and prevent silent departure.
Retry never automatically repeats an uncertain structural mutation; explicit reload
discards drafts only after a successful read. Forced termination can lose unacknowledged
drafts. Selection/focus remain UI state and use UUIDs rather than array indexes.

Rust tests cover domain operations, migration history, upgrade/reopen and a deterministic
reorder model. Python fixtures independently exercise real SQL constraints, failure
rollback, upgrade indexing, persistence, and Persian search. They do not prove the Rust
adapter compiles or that Tauri IPC works. Adapter tests use Tauri's mock runtime
with the same state setup and command registration as production. They cover command
argument decoding, responses, error handling, and graph switching, but not WebView
transport, window rendering, or desktop lifecycle. Evidence is in [testing](testing.md).

## Native validation review

The core/adapter/frontend boundaries remain consistent; no new storage abstraction or
async framework is needed for this shell. Native validation found a missing explicit
application-command ACL; it is now enforced rather than relying on core permissions
to restrict custom commands. Migrations and their recorded SQL remain unchanged.

Remaining known risks are bounded, not new editor work: synchronous commands can block
on the five-second SQLite busy timeout; failed graph creation may leave a reserved file;
live-WAL copying is unsafe; very deep cascade deletes can hit SQLite's trigger limit.
These limitations remain documented above and in the README. The real release-app
smoke test under Xvfb verified rendering, WebView IPC under production CSP, graph
creation/reopen, error display, persistence after restart, and normal shutdown.
This is runtime evidence beyond mock IPC and successful linking, but not coverage of
all desktop compositors, GPU drivers, accessibility, or unsupported UI workflows.

### Milestone 1 storage limitation disposition

These are non-blocking for the supported scope: trusted, local, single-user graph files.
They are not guarantees for unsupported workloads.

| Limitation | Disposition and boundary |
| --- | --- |
| Five-second SQLite busy timeout in synchronous commands | Non-blocking for the shell; a worker boundary is required before long-running operations. |
| Failed creation can leave a reserved file | Non-blocking: existing files are never overwritten, failure is reported, and cleanup is deliberately not automatic. Inspect before removal. |
| Live WAL database copies can omit committed writes | Non-blocking with the documented close-before-copy rule; live backup/export must use a SQLite-aware backup mechanism. |
| Very deep cascade deletes can exceed SQLite trigger depth | Non-blocking for Milestone 1; failed deletion rolls back rather than partially deleting. Arbitrarily deep outlines are not guaranteed. |
| Network filesystems and file-sync multi-writer use | Unsupported, non-blocking for local-file use. Do not treat file synchronization as database concurrency control. |
| Unencrypted files and trusted-database requirement | Non-blocking within the stated threat model; encryption and hostile-database hardening are not implemented. |
| Limited Unicode title matching and FTS tokenization | Non-blocking with documented semantics; broader normalization requires an explicit future migration, not silent rewriting. |

No known Milestone 1 blocker remains within the trusted single-user scope. Two
authenticated temporary Xvfb/private D-Bus sessions ran the existing
release executable with TCP display listening disabled and sandbox settings unchanged.
Screenshots and xdotool verified graph/page/root-block workflows through the actual UI,
including saved content after restart and a duplicate-create error preserving state.
The runtime-created graph also passed SQLite integrity and foreign-key checks.
The sessions closed normally; temporary processes and test artifacts were cleaned up.

Milestone 1's historical scope is closed. Native desktop tests across target
platforms remain necessary for compositor/GPU, input and accessibility behavior.
Journals and nested editing are now available in the UI; see [workflows](workflows.md)
and [testing](testing.md) for current scope and evidence.

## Milestone 2 validation disposition

Stages 2A–2C passed core, IPC/security and UI-independent controller/keyboard tests before
desktop validation. Stage 2D exercised the release app under isolated Xvfb: text and
structure, undo/redo, real IPC, RTL/emoji, error-retained drafts, blocked close on save
failure, retry, immediate close/page-switch flush and restart persistence. A 1,000-block
fixture exercised rendering/edit/split/undo without introducing virtualization.
The only runtime defect found was unidentified Shift+Tab keyboard events on Linux
WebKit; the known physical Tab code is now recognized without reinterpreting unknown
IME/text keys. Real IME service integration, hardware/Wayland and assistive technology
are not validated by these checks. Existing storage limitations remain applicable.

The 2026-10-23 acceptance extension adds explicit confirmed subtree deletion, with
no confirmation for simple empty leaves. Core/controller/IPC/schema tests and the
refreshed production WebView run passed, including cancellation focus, whole-subtree
undo/redo, empty-page focus, restart and integrity checks. Editor leaf-first deletion
avoids the legacy recursive block-cascade limit; undo-budget/resource limits still
apply and oversized deletions fail atomically. Milestone 2 is ready to close within
the documented trusted local single-user scope, not as a cross-platform release or
an unlimited-depth/performance/accessibility guarantee. See [testing](testing.md).

## Milestone 3 workflow boundary

The original page/link/search/task milestone name below is historical. The approved
reliability extension adds independent private text recovery as described next.

### Reliability extension

Migration 4 adds a stable graph identity and text-revision tombstones. Triggers
increment revisions on content changes and deletion/restoration, preventing stale
text writes across same-content ABA and undo/redo. `save_text` checks expected text
and revision in the editor transaction; no-op saves perform no content update.
Outline content/revisions are read in one SQLite read transaction. History remains
session-only; recovery does not replay structural actions.

The frontend rejects navigation/structural locks synchronously during composition,
checks again after awaiting IO, and keeps the active composing textarea mounted.
Final composition input is accepted before composition state is cleared; preedit is
excluded from save/recovery. Failed text saves retain their sent content/revision.
Retry reads actual persisted state: only an unchanged base or matching one-step
committed result can reconcile automatically. Newer drafts are retained. Other
revisions require explicit comparison/replacement under fresh expected-state guards.

`graph-core::recovery` is a standalone SQLite store, opened only by the desktop
adapter at `app_local_data_dir()/recovery/<graph UUID>.sqlite3`. This approved
app-private store is independent of the graph and uses no new dependency. A separate
worker/mutex/connection avoids graph writer-lock interference. Snapshot requests are
serialized separately from graph commands and coalesced per finalized text draft,
targeting 700 ms. Acknowledged capture and canonical save are distinct states;
errors remain visible. Cleanup is exact-content conditional, so a late acknowledgement
cannot erase a newer different snapshot. Explicit discard also checks the compared
content/time. Other unresolved base versions survive until explicit resolution or
14-day expiry. Startup inventories only private recovery files, not graph paths.

Recovery UI displays both versions before explicit text replacement. It validates
the displayed block text/revision again before applying and clears private content
only after graph acknowledgement. Cross-database cleanup is intentionally not atomic:
a crash can leave an already-applied copy, which is safely compared/reconciled again.
No graph search, graph backup/export, telemetry, or log includes recovery text.
Privacy, copied-graph identity, expiry and loss-window limits are in [data](data.md).

The page/link/search/task commands use the graph blocking worker, mutex, session token and
explicit main-window ACL as the editor commands. Page rename and journal operations
flush frontend drafts before dispatch, retain page UUIDs and preserve valid block
history. Journal selection uses a local Gregorian civil day, never UTC conversion.
Task mutations have expected-state guards and run through `EditAction` and its
transaction/history path; failed writes never advance acknowledged frontend state.

Search generations invalidate older successes and failures on query/graph changes.
Block navigation flushes drafts, loads the owning page and reveals collapsed ancestors
by UUID. Link/backlink reads similarly reject stale page/graph responses. Frontend
suggestions are bounded presentation over the current page list, not a second resolver.
No remote content, HTML rendering, network capability, plugin, or dependency was added.

The executable WebView smoke fixture is `tests/webview/smoke.py`; its fixed geometry
is deliberately separate from UI-independent tests. It runs production assets/IPC
in an isolated authenticated Xvfb session, not a browser-only shell or mock runtime.

## Milestone 4 daily workspace

This section records the Milestone 4 boundary; Milestones 5–6 below supersede the
pre-submit recovery, calendar and graph-navigation limitations without changing
canonical identities.

No migration or dependency was added. `Page` now includes optional `journal_date`,
read by joining the existing journal table rather than parsing a title. Session-guarded
`editor_find_journal` performs a validated, read-only lookup. The editor controller's
`unload` flushes/guards composition before detaching a page for a date-only preview;
the preview has no fake UUID, persistent block model or separate autosave queue.

Opening a graph explicitly creates/opens today's journal. Date browsing only looks
up existing journals. An absent day's first-note form submits nonempty text before
creating the journal, then reuses append, revision-guarded text saves and recovery.
The pre-submit form is explicitly not autosaved/recovery-protected; it blocks normal
close and confirms nonempty cancellation. Failed submission retains form text; once
a block is acknowledged, retries reconcile that same block instead of appending it
again. Canonical journal creation, block append and text save remain separate guarded
operations, not an atomic multi-command transaction: failure may leave an empty journal
or block, but must not silently lose the submitted text. No structural action is
automatically replayed after an uncertain acknowledgement.

`dates.ts` defines ISO civil-day identity, calendar-independent day stepping and a
calendar presentation interface. Its current Gregorian formatter/picker are UI
choices, not stored page titles or alternative day keys. Future Jalali display and
picker conversion must map to the same ISO day/UUID without a database migration.
Jalali UI is deferred; regular Persian-language readiness is not claimed.

Search retains both existing FTS5 indexes and literal phrase semantics/ranking.
The controller debounces dispatch for 200 ms but invalidates prior generations
immediately; the shell pauses preedit queries and coalesces acknowledged-state
refreshes. Results show owning-page context and bounded previews. Draft/recovery
content is not indexed. No fuzzy search, new normalization or search cache was added.

`editor_tasks` uses the same blocking worker, session token, mutex and explicit ACL
as other editor reads. The core queries the existing partial `blocks_tasks` index,
joins page titles, validates typed filters and caps each request at 100 rows. Stable
ordering is page title key, page UUID, block UUID; offset pagination reflects current
acknowledged state, not a persistent snapshot under unsupported concurrent writers.
The Tasks UI is discovery-only: source navigation uses existing reveal/focus and task
changes still use `EditAction::Task` with its expected-state/history guarantees.

The shell retains the mounted editor while Tasks is visible, but all transitions
flush first. Application shortcuts avoid composition and modal dialogs. Graph
switching remains explicit path entry; no persistent settings/path registry, extra
filesystem capability, network listener or background service was introduced.

## Milestone 5 bilingual calendar and input boundary

`jalaali-js` 2.0.1 (MIT, no runtime dependencies) supplies conversion and validation.
The guaranteed Jalali window is Gregorian 1800-01-01 through 2256-12-31, inclusive;
the Node fixture exhaustively round-trips every day in that interval. The window is
developer documentation, not normal UI copy. Only an actual unsupported attempt
shows a localized message. Existing dates outside the window stay accessible and
retain Gregorian identity; calendar selection is never silently changed. Gregorian
input retains the existing canonical range. `Intl` is not a second conversion
authority. Labels/picker use the same calendar-fields functions; Today still takes
local civil fields while day arithmetic avoids DST/UTC-instant conversion.

English/Persian dictionaries are typed and centralized. Missing translations fall
back to English source keys; unexpected domain errors have a localized explanation
with optional LTR technical details. Language directs application chrome, not stored
content. Native textareas retain auto direction, native horizontal movement and
selection, with bidi isolation around user labels/identifiers. Shortcut physical-key
fallbacks apply only to non-Latin shortcut keys and never during composition/AltGr.

The first-note controller shares the existing private RecoveryStore and independent
worker. A pending note has graph identity, canonical date, stable draft identity,
intended block UUID and a versioned finalized snapshot. It has no fake page identity
and does not enter canonical search before explicit submission. Capture uses the
same 700-ms target, preedit exclusion, 14-day expiry and visible failure boundary.
Restoration is explicit into the form. Submission uses a single Rust journal/block
transaction and the same intended UUID on retries. Existing matching initial state
reconciles; changed revision/content, wrong ownership or a deletion tombstone fails
closed. An acknowledgement timeout does not cancel SQLite work or license a second
append. Recovery cleanup is conditional and occurs only after acknowledged success.

Minimal app-local preferences remember only language, calendar and search mode.
Defaults are English/Gregorian/original; choices are independent of graphs and one
another. The adapter owns private platform-resolved storage and serialized atomic
writes. The UI applies changes only after acknowledgement. No general configuration
framework, graph registry, broad filesystem plugin or remote service is introduced.

Graph migration 5 adds contentful normalized FTS5 indexes, preserving the two
original external-content indexes and their default query path. The deterministic,
innocuous Rust `persian_normalize` SQLite scalar is registered before migrations.
New triggers update normalized rows in the same canonical transaction, including
history/recovery writes. Raw-unchanged title/content updates and task-only changes
skip normalization. Each changed text is normalized once; no per-query index rebuild
or frontend corpus cache exists. The explicit rebuild method regenerates from
canonical text. Original text/title keys/reference bindings are never folded.

This deliberately adds derived text/index storage and write cost even while original
search mode is selected, so mode switching is immediate and does not change the
graph schema. Normalized matching can alter ranking and return both distinct
variant-title pages. Raw SQLite mutation clients must register the scalar function;
raw writes remain unsupported. Read-only inspection does not need it. Existing
backups need the usual pre-upgrade precautions; older binaries reject graph version
5 and recovery-store version 3 rather than discarding unknown data.

## Milestone 6 graph management and navigation

The desktop adapter owns native graph dialogs and the separate versioned private
graph registry. The original M6 off defaults are preserved for existing installations;
M8 enables remembering/reopening only for genuinely fresh installations. Registry entries
are bounded to ten, contain resolved absolute paths and expected graph UUIDs, and
are ordered only by successful activation. No note/page/search/history data is
stored. Files sharing a logical graph UUID remain separate path entries (copies
also share recovery identity, so existing compare-before-recover guidance applies).
Registry writes are serialized and atomic; failures are not graph-open failures.
Corrupt/future registry data disables retention until explicit settings reset.
There is no graph-directory scan, path relocation or file deletion. M8 adds the
one-time demo directory and memory-only session list described in [startup](startup-graphs.md).
Forget/disable affects only metadata, not recovery or graph files.

All frontend opening routes share `GraphSwitch`: flush and check source editor
state; prepare a candidate without replacing the active graph; recheck composition,
input generation and source session; detach native inputs; activate; synchronously
install the acknowledged frontend session. Backend activation compares the expected
source token and changes graph/recovery access under the established lock ordering.
Prepared graphs have bounded, one-use tickets. An exact current-session activation
receipt reconciles a lost acknowledgement without repeating activation. No graph,
registry and recovery multi-file atomicity or rollback of candidate migrations is
claimed. Opening failure retains the source; a subsequent Today-load failure shows
the new active graph with an explicit retry. History resets on activation, not when
opening the chooser. Automatic reopening requires a remembered expected UUID and
current supported graph format; remembered identity is inspected before writable
opening and checked again on the writable connection inside the migration
transaction before any upgrade.

Official Tauri dialog and single-instance integrations stay in Rust. Native dialogs
hold no graph/recovery lock. Only narrow custom commands receive main-window ACL
access; the frontend gains no general filesystem/shell permissions. Single-instance
registration precedes other plugins and a second launch only raises the current
window, ignoring arguments. On Linux it uses the user-session D-Bus service while
the app runs, not a system service or network listener. It is not an exclusive
database lock across independent applications or login sessions. GTK3 is the initial
Linux dialog backend; native Wayland/portal and packaging claims need separate
evidence. No global-shortcut, routing, store or window-state plugin is added.

`NavigationHistory` is a small UI-independent, memory-only controller, bounded to
100 destinations for one graph session: page UUID/optional block, ISO journal date,
or Tasks filters. It commits after route loading, preserves branches on failure,
replaces same-location anchors/filters, and truncates Forward only on a successful
new departure. Journal replay uses lookup, never creation. Missing block anchors
fall back to the heading; page-load failures leave the current position unchanged.
It is separate from transactional block undo/redo and never stores document text.

`PageSwitcher` filters the already-loaded titles/display labels, caps results at
100, and retains native composition and focus behavior. It has no content index,
fuzzy matcher or command execution. Application shortcuts use one small pure
classifier; modal/composition/AltGr/default-prevented/repeat guards are centralized.
History shortcuts are excluded from editable controls, including macOS Option+Arrow
text movement. The editor itself, source text and graph schema remain unchanged.
