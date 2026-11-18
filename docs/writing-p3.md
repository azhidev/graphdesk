# WRITE-P3 — quiet page header and save/recovery presentation

Production presentation/interaction slice on `fe81ed3b9a410dc2876eb380491d4ece3c701ff6`,
originally tested with WRITE-P3 uncommitted. WRITE-P1/P2 controls and native textarea geometry
are retained. No Rust, recovery storage, migration, dependency or Habits changes.
The unrelated standalone prototype and its review records are untouched.

## Header and actions

- Journal, absent-day preview and regular Pages share `PageHeader`: title, small
  page/calendar metadata and one compact control group. Journals keep direct
  previous/next buttons and a date button opening the existing `CalendarPicker`,
  with Today inside. Desktop retains its nonmodal popover; narrow windows use a
  lightweight bottom modal sheet. The sidebar date picker remains available.
- Calendar and UI language stay independent; picker submission and Today still
  use canonical Gregorian civil-day identity. Browsing absent dates creates no
  page. Existing navigation/flush and composition guards remain authoritative.
- The page-actions menu holds Rename, Undo/Redo with shortcut hints,
  keyboard help and an older-recovery count when
  available. No new mutation commands are introduced. It reuses `BlockActions`
  with a separate label/class so the contextual block/task menus stay independent.
  Keyboard navigation, intrinsic history exhaustion, temporary busy guards,
  Escape/outside dismissal and native selection return use the existing menu.
  Active-block operations belong only to the WRITE-P2 contextual menu and their
  existing shortcuts; no block functionality or history capability was removed.
- Rename is a focused modal using the original graph-scoped rename/flush path;
  composition blocks submission/cancellation. Title updates don't replace the
  active textarea. Escape-to-`editor-toolbar` remains the editor focus destination.

## Save and recovery safety

`savePresentation` is a pure mapping from existing controller fields. The only
original UI-pass controller addition is a read-only `needsReconciliation` getter; no scheduling,
acknowledgement, reconciliation, history or recovery logic is replaced.

- Saved is shown only with no pending/composing/working operation or current
  error. Pending/Saving are distinct from failure; uncertain writes explicitly
  say **Unconfirmed** until the existing retry flow resolves
  them. A simultaneous snapshot error remains a problem indicator/tooltip and
  full actionable inline warning even while the current save is Pending/Saving.
- The global status has a fixed width/height, full accessible text and tooltip;
  short labels do not ellipsize. Routine transitions don't announce repetitive
  successful writes or insert toolbar rows. Actual unresolved failures remain
  alerts with full details, not just a color or truncated label.
- One persistent **Writing needs attention** section groups current save failure,
  snapshot protection failure and revision conflicts, retaining separate messages,
  retries, read-only versions and explicit guarded replacement. An identical shell
  error is suppressed only while the Notes error presentation is available.
- Unsaved-draft reload is under Destructive actions and now requires a separate
  confirmation. The original controller still removes drafts only after a
  successful read. Snapshot discard still uses its existing confirmation and
  exact content/timestamp guard. No snapshot is automatically applied or deleted.
- Older snapshots remain separate from current save status. Notice dismissal
  does not resolve them: sidebar Review and page actions retain discovery.
  Closing recovery review no longer clears its failure; a problem notice remains
  until another explicit operation resolves/rechecks it. Comparison shows two
  read-only versions side by side on desktop, stacked and scrollable on narrow
  layouts; missing originals remain copyable without recreating structure.
- Safety-warning insertion intentionally takes document space. Geometry claims
  concern ordinary transient updates, not hiding actionable warnings to prevent
  intentional movement. Natural content direction uses `textDirection.ts` and is
  independent of UI direction/alignment, as in WRITE-P1/P2.

## Original automated evidence — 2026-11-16, Ubuntu only

Historical initial integration results before the final polish below.

Compiled production Svelte App/editor/controllers, synthetic in-memory IPC,
ephemeral WebKitGTK/Xvfb and XTest plus DOM setup/assertions. This is **not real
Rust/SQLite IPC, Fedora/Wayland, real IME, screen-reader or performance acceptance**.
No native binary was rebuilt/launched or manual acceptance performed.

```sh
npm run check
npm run build
node --test tests/editor/save-presentation.test.mjs tests/editor/editor-render.test.mjs tests/editor/editor.test.mjs tests/editor/navigation.test.mjs tests/editor/busy.test.mjs tests/editor/block-menu.test.mjs tests/editor/text-direction.test.mjs
xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/writing_p3.py
# Same Xvfb command for writing_p2.py, writing_p1_corrections.py, writing_p1.py.
xvfb-run -a -s '-screen 0 1300x1000x24 -nolisten tcp' /usr/bin/python3 -B tests/webview/editor_flicker.py 3
```

Results: check **zero errors/warnings**, production frontend build PASS,
**65 focused Node cases PASS**. After strengthening simultaneous-error priority
assertions, the two save-presentation cases passed again. **40 WRITE-P3 browser
checks**, **70 WRITE-P2**, **107 WRITE-P1 correction**, **102 WRITE-P1 browser**
checks and the existing three-row structural/control/link probe PASS. Legacy
assertions now target the relocated status and page actions rather than removed
permanent history buttons; pending/composition and geometry assertions remain.

Final WRITE-P3 manifest, runtime source hashes, viewports and all **11 inspected**
captures: `test-artifacts/writing-p3-20261116-115108-a74ec6/`:

1. `01-journal-saved.png` — desktop saved Journal.
2. `02-regular-page-actions.png` — regular Page actions and visible focus.
3. `03-journal-date-navigation.png` — date picker open.
4. `04-narrow-fa-dark-header.png` — narrow Persian/dark Page.
5. `04a-narrow-fa-dark-journal-date.png` — narrow Persian Journal/date picker.
6. `05a-pending-save.png` — pending acknowledgement plus snapshot-storage failure.
7. `05b-failed-save-and-recovery.png` — unconfirmed save plus separate recovery failure.
8. `06-recovery-comparison-multiple-states.png` — older copies alongside current conflict/protection problems.
9. `06a-narrow-fa-dark-recovery-comparison.png` — stacked comparison.
10. `06b-narrow-fa-dark-recovery-failure.png` — persistent error and reachable actions.
11. `07-dense-outline.png` — preserved nested gutters/guides.

English/Persian headers, independent calendars, date popup and recovery comparison
also have 320/420px assertions. Regression manifests:
`test-artifacts/writing-p2-20261116-114923-3b72a6/manifest.json`,
`test-artifacts/writing-p1-corrections-20261116-114948-c928d2/manifest.json`,
`test-artifacts/writing-p1-20261116-114956-0c4512/manifest.json`.

Early P3 fixture failures were stale assumptions about hidden date forms,
startup journal creation, formatted headings, quoted conflict selectors and a
geometry baseline taken before deliberate warning insertion. Corrected assertions
retain their safety intent; no production guard was weakened. Prior partial runs
are preserved, not passing evidence. Node integration emitted ENOSPC watcher-limit
warnings while inspecting existing build artifacts; all 65 cases completed.
Expected Xvfb DRI/device-permission/accessibility-bus warnings remain; no system
limits, networking or security controls were altered.

Native scaling/paint, real Persian IME, accessibility, actual failure/retry and
uncertain acknowledgement, restart durability and large-page responsiveness are
still unverified. The separate [WRITE-P3 registry](manual-acceptance.md#write-p3--quiet-header-and-saverecovery-native-acceptance)
contains expected results and safety constraints; no native batch is requested.

## Final owner polish — 2026-11-16

The owner accepted the overall Writing-first design, not native acceptance, and
requested five focused changes:

1. Removed active-block commands from page actions and deleted their duplicate
   header dispatch branches. WRITE-P2 still exposes indent/outdent, move, delete,
   collapse, task submenu and references with the same guarded handlers/shortcuts.
2. The same date-picker element is a desktop popover or narrow native modal sheet
   (760px breakpoint). The sheet keeps fields, Today and close visible; Escape
   restores the originating textarea's exact selection. It uses the existing
   narrow-navigation focus-boundary pattern because WebKit otherwise focused the
   body after the last control. Composition/229 events are not commandeered;
   composition prevents navigation/dismissal. Crossing the breakpoint dismisses
   safely rather than moving focus into another UI. Desktop has no dim backdrop.
3. Header labels are Saved, Pending, Saving, Composing, Save failed, Unconfirmed
   and Recovery failed, with compact Persian translations. Fixed status width
   and full diagnostics/retry panels remain; no parallel save state was added.
4. Narrow titles span the full header width below the metadata/action line, with
   readable line height, word-aware wrapping and emergency overflow wrapping.
   Stored mixed-script titles and native `dir=auto` are untouched; alignment
   follows UI structure, not content direction. No bidi controls are inserted.
5. Recovery explanatory/retention/revision details are expandable, not removed.
   Read-only persisted and snapshot versions have short labels and normal-weight
   text; matching live unsaved text is shown separately, or a short note identifies
   unsaved text elsewhere on the open page. This callback only reads existing
   controller state. Destructive actions have separate disclosures/confirmation;
   narrow comparisons use shorter scrollable fields and sticky safe actions.

### Polish validation and limitations

Final **73 WRITE-P3 browser checks PASS**, **65 focused Node tests PASS**, Svelte
check zero errors/warnings and production frontend build PASS. The new known-issue
test below is additional: **one failing TODO**, not a passed safety check.
The 65-case command above used `--test-concurrency=1`; the save-presentation file
was then rerun after adding the TODO. Existing **70 P2**, **107 P1 correction**,
**102 P1 browser** checks and the three-row structural/control probe passed during
polish. P1 runs preceded the sheet-only Tab boundary correction; these do not
exercise that boundary. Final P3 covers it and the final desktop backdrop rule.
No native binary/build acceptance or Rust/storage tests are implied.

Final runtime hashes, checks and all **14 inspected PNGs**:
`test-artifacts/writing-p3-20261116-132858-3170da/manifest.json`.
This directory repeats the eleven initial capture names with polished UI, and adds
`04b-narrow-mixed-title-320.png`, `05c-save-failed.png`, and
`06c-narrow-three-versions.png`. Together these show the desktop page-only menu,
desktop date popover, narrow Persian date sheet, 320/420px mixed titles, Saved /
Saving / Save failed / Unconfirmed labels, simpler comparisons/failure and dense
outline. All are synthetic Ubuntu WebKitGTK/Xvfb, not Fedora/Wayland acceptance.
Polish regression manifests:
`test-artifacts/writing-p2-20261116-131941-0479c2/manifest.json`,
`test-artifacts/writing-p1-corrections-20261116-131626-12d655/manifest.json`,
`test-artifacts/writing-p1-20261116-131634-bcd22a/manifest.json`.

Historical limitation (fixed in the recovery follow-up below): the controller's empty `capture()` path cleared
`protectionError` without retrying failed snapshot cleanup. A delayed capture can
take this path after autosave, so a cleanup warning is not guaranteed to persist
until cleanup is acknowledged. A standalone browser probe exposed this timing;
the deterministic failing TODO in `save-presentation.test.mjs` now records the
same lifecycle gap. The UI continues to derive state authoritatively; no private
sticky-error state or persistence change was introduced to mask it. Existing
older snapshots remain discoverable; this is not evidence of successful cleanup.

Early check caught a private controller lookup and TypeScript narrowing in the
new read-only presentation; both were corrected. One P2 run timed out at fixture
startup; a separate rerun passed, cause unclassified. Capture inspection caught
the global dialog backdrop dimming the desktop popover; a scoped transparent
backdrop and explicit browser assertion corrected it. Node watcher-limit and
expected graphics/accessibility-bus warnings remain; no system changes made.
Real IME, soft-keyboard viewport changes, accessibility, native paint/scaling and
actual persistence remain deferred in the registry. No new milestone started.

## Recovery cleanup warning fix — 2026-11-16

Reproduced the TODO as an active failing test before implementation: failed
conditional `clear` set `protectionError`, then an empty post-autosave `capture`
unconditionally cleared it and displayed Saved without cleanup acknowledgement.
Successful unrelated puts and graph reset could also erase that shared warning.

The existing controller now keeps capture errors separate from unresolved cleanup
tuples (original session, block, acknowledged content). Only a successful matching
conditional clear resolves a cleanup failure. Empty/no-op or successful unrelated
captures, other clears, page/date transitions and graph reset cannot resolve it.
No storage identity, revision, deletion predicate or canonical write changed.
The existing **Retry recovery snapshot** button explicitly retries recorded cleanup
through the same serialized recovery queue; scheduled captures never retry it.
Resolved retries are removed, including before a second concurrent retry runs.
Presentation, labels, dialogs, typography, date navigation and RTL are unchanged.

Final focused command (four files) passed **68 Node tests, zero TODO/failures**:

```sh
node --test --test-concurrency=1 tests/editor/save-presentation.test.mjs tests/editor/editor.test.mjs tests/editor/persian.test.mjs tests/editor/navigation.test.mjs
```

Coverage includes matching versus unrelated block/content/session cleanup,
snapshot metadata/text preservation, failed and concurrent retries, no automatic
retry loops, stale tokens, composition, draft preservation and acknowledgement
reconciliation. Frontend check: zero errors/warnings; production build PASS.
The compiled production UI fixture passed **76 WRITE-P3 checks**, including the
delayed empty capture, full actionable warning after closing Recovery review,
and resolution via the existing retry button only after matching acknowledgement.
The 2026-11-18 finalization rerun passed the same 76 checks with the composition
retry guard in place. Final source hashes:
`test-artifacts/writing-p3-20261118-120019-42e31d/manifest.json`.
Expected Xvfb DRI/accessibility-bus warnings remain; no system changes were made.

Boundary: failures are retained for the controller lifetime, not persisted as a
new recovery store. Retries keep original session tokens; if graph activation has
revoked one, its retry safely fails and the warning remains rather than being
retargeted to the active graph. Review the original graph's private snapshots
through existing Recovery UI; no automatic cross-session reconciliation is added.
Rust/SQLite integration and native Fedora/Wayland failure/retry/restart remain
unverified. All native scenarios remain **PENDING** in the canonical registry;
the known empty-capture warning regression is fixed in the tested frontend scope,
not evidence of native acceptance.
