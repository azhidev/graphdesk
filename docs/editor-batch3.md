# Desktop stabilization Batch 3 — Writing experience

Batch 3 is layered on desktop `main` at `ca2eea7` and uncommitted Batches 1–2.
The initial diff, tracked/untracked file copies and unrelated-file hashes are
under ignored `test-artifacts/editor-batch3-baseline/`. Native and visual owner
acceptance remains deferred.

## Behavior

- **EDIT-005:** A muted one-pixel halo surrounds the existing block dot or
  task glyph only if the row is collapsed and has children. The existing
  disclosure, pointer/keyboard menu, focus and task glyph remain. The halo is
  a paint-only pseudo-element: no geometry, queries or descendant counting.
- **EDIT-007:** An empty Journal opens with the normal writing row and a
  quiet placeholder. Click to type; date browsing does not focus the input.
  Today and Capture use the same lazy journal lookup. An ordinary empty
  page uses the same placeholder, but activation acknowledges the existing
  Append operation before typing (the page already exists and may contain an
  empty persisted block). No separate submit action for routine writing.
- **EDIT-009:** Press **Ctrl+Enter** while editing a saved ordinary block to
  mark it TODO. Repeating it or pressing it on an existing task does nothing.
  The block-action tooltip documents the chord and the task menu remains
  available. The audit found no editor, app, modal, or desktop command using
  the exact Ctrl-only Enter chord in the native block textarea. Plain Enter,
  Shift+Enter, Meta+Enter, AltGr and preedit retain their existing behavior.
  Conversion waits for existing text writes and uses the same session-scoped
  expected-state task command, history, and acknowledged Tasks refresh. If the
  task acknowledgement is uncertain, Retry reads the outline without
  repeating the task mutation.

### First-note persistence

A provisional Journal row uses the intended block UUID and the same native
textarea, but is absent from canonical blocks, links, search and Tasks until
acknowledgement. The normal debounce/maximum-wait schedule, Enter or a guarded
departure flush persists finalized, nonblank text. The existing independent
recovery store captures the text before the canonical submit attempt. Journal
and first block are created atomically; on retry the backend reconciles the
same graph, date, UUID, content and initial revision. Outstanding UI operations
remain guarded; the textarea is temporarily read-only during first creation,
and remains so if that creation cannot yet be confirmed. Whitespace-only
drafts do not create a journal. After a matching outline read, conditional
cleanup can remove only the captured version. The editor adopts the result
without changing the row key, focus or selection. Enter after valid text
uses the ordinary split operation after first-note acknowledgement.

An unresolved canonical conflict cannot be overwritten from the inline
editor; the retained text can be copied and the private note reviewed through
the existing recovery flow. Restart recovery still opens an explicit
comparison, not an automatic save. A failed private capture or a crash before
capture can still lose unacknowledged text. No Rust, SQLite schema, IPC ACL or
recovery-store design changes in this batch.

## Focused evidence

Ubuntu 24.04 / WebKitGTK 2.52.6 / Xvfb. Commands:

```sh
npm run check && npm run build
cargo rustc --offline --locked -j 1 --release -p graphdesk-desktop --features tauri/custom-protocol -- -C opt-level=0 -C debuginfo=0 -C codegen-units=256
node --test tests/editor/{editor-batch3,editor-batch2,editor,persian,navigation,save-presentation,recovery-review}.test.mjs
xvfb-run -a -s '-screen 0 1300x1000x24 -nolisten tcp' dbus-run-session -- /usr/bin/python3 tests/webview/editor_flicker.py 3 1300 batch3
/usr/bin/python3 tests/webview/smoke.py --editor-batch3 --artifacts test-artifacts/editor-batch3/production-final
```

The focused Node run passed 85 checks, and the Batch 3 file passed all six
standalone after adding a definite writer-rejection case. Node covers
empty-date reads, pending departure, preedit, lost creation
acknowledgement, a failed outline read, exact retry identity and versioned
cleanup, plus quick-task pending and uncertain writes. Production WebView
uses real IPC and disposable SQLite with native XTest keys and clipboard:
uncreated dates, exact first-note save/focus, Enter, TODO/Undo/Redo, Tasks,
and restart after SIGKILL under a real writer lock. The private note was
present and canonical creation absent before the kill; restart allowed
explicit review and save of the original text. This is process-crash
evidence, not power-loss or hardware durability evidence.

Production screenshots (real IPC) under `test-artifacts/editor-batch3/production-final/`:

- `01-empty-journal.png`, `04-inline-first-note.png`, `05-first-note-acknowledged.png`
- `06-quick-task.png`, `07-tasks-view.png`, `09-recovered-first-note-review.png`
- `10-expanded-and-ordinary.png`, `11-collapsed.png`, `12-collapsed-task.png`,
  `13-persian-dark.png`

The component probe passed six synthetic-IPC checks for the halo and row geometry in
dark RTL, removal of the final child, and selection/repeat/composition behavior
for the shortcut. Native Fedora/Wayland, real IME candidate handling, screen
readers, and native performance remain unverified. The preceding Batch 2
component probe also passed all 17 checks. On a disposable native
graph, confirm the three workflows in LTR and RTL, including selection and
composition across the first save and the keyboard shortcut after task undo.
