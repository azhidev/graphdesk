# Desktop stabilization Batch 2 — editor behavior

Base: desktop `main` at `ca2eea7` plus the existing uncommitted Batch 1 and
Writing-first work. The initial tracked diff, status and untracked hashes are in
the ignored `test-artifacts/editor-batch2-baseline/` directory. This batch does
not change recovery policy, the prototype, the acceptance registry or Android.

## Findings and behavior

| Issue | Cause and correction |
| --- | --- |
| EDIT-001 | `BlockRow` drew a vertical `:focus-within::before` bar at the text edge independently of the native caret. The row exchanges a resting button and one textarea, not two editable surfaces. Removed the bar and restored a layout-neutral `:focus-visible` outline; caret, selection and `dir=auto` stay native. |
| EDIT-002 | The list only considered editor activation and a text prefix. An active textarea may stay mounted after blur, so activation did not mean focus, and there was no explicit dismissal state. The list now requires the focused textarea, a collapsed selection and an unfinished reference; Escape, blur, selection/token exit, composition and acceptance dismiss it. Escape suppresses reopening until text input. |
| EDIT-003 | There was no active option or completion key handling, so Enter fell through to block split. The first valid result (exact title first) is active; arrows change it and Enter or pointer click inserts into the native input with the caret after `]]`. Held Enter does not split after acceptance. A query with no matches leaves ordinary Enter unchanged. The same graph-local page inventory and normalized title matching are used synchronously; no async suggestion request can overwrite a later token or graph. The separate sidebar search retains its stale-response protections. |
| EDIT-004 | Forward Delete had no empty-block structural intent. It stays native until the block is empty, then can delete an eligible leaf only if the next visible row is its sibling. No merge or reparent; the existing sibling moves visually into place and receives focus at offset zero after acknowledgement. |
| EDIT-010 | The old global bubbling handler explicitly excluded editable elements from Alt history. The two plain Alt chords, when delivered to the app outside composition, are claimed once in window capture before the text control or WebView default. Toolbar and shortcut share availability, modal, departure and write guards. Modified text-motion chords and IME events are not reinterpreted. |
| EDIT-011 | The frontend sent empty task roots to `remove_empty`, whose transaction explicitly rejects tasks and other metadata. Backspace now uses a leaf-specific operation for empty tasks and ordinary root leaves. It focuses a previous sibling (or parent for a first nested task; the next root if there is no previous root). Normal nested non-task Backspace still outdents. |

The new `delete_empty_leaf` action uses existing editor IPC, transactional
snapshots, deletion and history. It rechecks exact emptiness, expected task
status, metadata, descendants and an eligible focus target in Core. Ineligible
attempts are no-ops, not save failures. Task status is intentionally deleted
with the leaf and restored on Undo; unrelated properties and references are
never silently removed. The final block and protected leaves stay put. Existing
`remove_empty`, explicit subtree preview/confirmation and ACLs are unchanged;
there is no schema change. The controller flushes drafts and recovery work
through the existing queue before structural dispatch: no deletion when a
preceding save fails or is uncertain, and focus changes only on acknowledgement.

## Verification and evidence

Ubuntu 24.04 / WebKitGTK 2.52.6 / Rust 1.99.1: Svelte check reported zero errors
and warnings; Vite production build and the locked custom-protocol desktop
build passed. Focused Node: 86 passed (including delayed capture, uncertain
save, RTL/mixed text, scoped drafts and stale search). Focused Rust editor/SQLite:
33 passed (including deletion guards, exact snapshots, task queries and
Undo/Redo). Compiled-App WebKitGTK with synthetic IPC: 17 checks passed,
including focus geometry, selection, IME event ordering, repeat, modal and search
navigation. The production Batch 2 smoke passed with XTest input and real
SQLite/IPC in an isolated profile, including native deletion, keyboard and
pointer completion, focus and exact Undo/Redo. The initial attempts missed
the editor or used a clipboard replacement at the wrong point in the script;
the final run used the visible text targets and native keys. The Xvfb session
reports the expected nonfatal accessibility-bus warning.
The existing production Batch 1 recovery smoke also passed on this binary:
writer-lock capture, SIGKILL, grouped review, Later, confirmed Keep and
historical Restore, repeat restart and SQLite integrity. Its captures are in
`test-artifacts/editor-batch2/recovery-regression/`; this does not accept Batch 1
visually or manually.

Inspected production screenshots in `test-artifacts/editor-batch2/production/`:
`01-native-caret.png`, `02-autocomplete-first.png`, `03-autocomplete-next.png`,
`04-accepted-dismissed.png`, `07-forward-delete-focus.png`, and
`08-task-backspace-focus.png`. History captures are `09`–`13` in the same folder.

```sh
npm run check && npm run build
cargo test --offline --locked -j 1 -p graph-core editor::tests::
cargo rustc --offline --locked -j 1 --release -p graphdesk-desktop --features tauri/custom-protocol -- -C opt-level=0 -C debuginfo=0 -C codegen-units=256
node --test tests/editor/{editor-batch2,editor,editor-render,navigation,persian,text-direction,recovery-review,save-presentation}.test.mjs
xvfb-run -a -s '-screen 0 1300x1000x24 -nolisten tcp' dbus-run-session -- /usr/bin/python3 tests/webview/editor_flicker.py 3 1300 batch2
/usr/bin/python3 tests/webview/smoke.py --editor-batch2 --artifacts test-artifacts/editor-batch2/production
```

Fedora GNOME/Wayland visual/manual acceptance remains pending. On a disposable
graph in the eventual native pass, check caret and keyboard focus in both
directions, complete/cancel references during a real Persian IME candidate
cycle, and exercise empty-leaf history and Alt navigation from the editor,
search and after closing panels. If GNOME or native WebView shortcuts intercept
the key before the page receives it, the app cannot handle that event; use the
toolbar and record the environment. Xvfb and synthetic composition do not
validate a Wayland compositor, real IME candidates, or assistive technology.
