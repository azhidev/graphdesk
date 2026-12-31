use super::*;
use crate::catalog;
use tempfile::TempDir;

const MIXED: &str = "GraphDesk — یادداشت‌ها 📝\nSaved / ذخیره شد";

// Test-only alternative: same cursor and outline conversion, smaller read quantum.
fn history_slice(lib: &GraphLibrary, session: &SessionId, before: &str, count: u32) -> JournalHistoryBatch {
    lib.with_library(|state| state.active(session)?.session.with_open(|open| {
        let pages = open.editor.graph().previous_journals(before, count + 1)?;
        let has_more = pages.len() > count as usize;
        let outlines = pages.into_iter().take(count as usize)
            .map(|page| workspace::outline(&open.editor, page)).collect::<Result<_>>()?;
        Ok(JournalHistoryBatch { outlines, has_more })
    })).unwrap()
}

#[test]
fn journal_read_quantum() {
    use std::time::Instant;
    let profile = std::env::var_os("GRAPHDESK_PROFILE_HISTORY").is_some();
    let sizes: &[usize] = if profile { &[4, 100, 400] } else { &[2] };
    let anchor = "2026-12-10";
    for &rows in sizes {
        let dir = tempfile::tempdir().unwrap();
        let lib = library(&dir);
        let active = lib.create_graph(None, "Fixture".into()).unwrap().active.unwrap();
        for day in [9, 8, 6, 5, 3] {
            for _ in 0..rows {
                lib.append_journal_block(active.session_id.clone(), format!("2026-12-{day:02}"),
                    Uuid::new_v4().to_string(), MIXED.into(), false).unwrap();
            }
        }
        lib.close_library();
        let start = Instant::now();
        let lib = library(&dir);
        let opened = start.elapsed();
        let start = Instant::now();
        let session = lib.open_graph(None, active.note.graph_id).unwrap().active.unwrap().session_id;
        let activated = start.elapsed();
        let start = Instant::now();
        let baseline = lib.workspace_journal_history(session.clone(), anchor.into()).unwrap();
        let first = start.elapsed();
        assert_eq!(baseline.outlines.len(), 4);
        if profile { println!("rows/day={rows} reopen={opened:?} activate={activated:?} first4={first:?}"); }
        if profile {
            lib.with_library(|state| state.active(&session)?.session.with_open(|open| {
                let graph = open.editor.graph();
                let mut phases = Vec::new();
                for _ in 0..31 {
                    let start = Instant::now();
                    let pages = graph.previous_journals(anchor, 5)?;
                    let metadata = start.elapsed();
                    let start = Instant::now();
                    for page in pages.iter().take(4) {
                        graph.inline_references(page.id)?;
                        graph.text_outline(page.id)?;
                        graph.task_priorities(page.id)?;
                    }
                    phases.push((metadata, start.elapsed()));
                }
                phases.sort_by_key(|s| s.0);
                let metadata = phases[15].0;
                phases.sort_by_key(|s| s.1);
                println!("metadata={metadata:?} four core reads={:?}", phases[15].1);
                Ok(())
            })).unwrap();
        }
        let mut samples = [Vec::new(), Vec::new(), Vec::new()];
        for round in 0..if profile { 30 } else { 1 } {
            for step in 0..3 {
                let index = (round + step) % 3;
                let count = 1 << index;
                let mut before = anchor.to_owned();
                let mut total = 0;
                let mut sample = [0; 4];
                for expected in baseline.outlines.chunks(count) {
                    let start = Instant::now();
                    let batch = if count == 4 {
                        lib.workspace_journal_history(session.clone(), before.clone()).unwrap()
                    } else { history_slice(&lib, &session, &before, count as u32) };
                    let read = start.elapsed().as_nanos();
                    assert_eq!(batch.outlines, expected);
                    assert!(batch.has_more);
                    let next = batch.outlines.last().unwrap().page.journal_date.clone().unwrap();
                    let start = Instant::now();
                    let mut bytes = Vec::new();
                    <JournalHistoryBatch as uniffi::Lower<crate::UniFfiTag>>::write(batch, &mut bytes);
                    let encode = start.elapsed().as_nanos();
                    if before == anchor { sample = [read, encode, bytes.len() as u128, 0]; }
                    total += read + encode;
                    before = next;
                }
                sample[3] = total;
                samples[index].push(sample);
            }
        }
        if profile {
            for (i, mut runs) in samples.into_iter().enumerate() {
                let medians: [u128; 4] = std::array::from_fn(|j| {
                    runs.sort_by_key(|s| s[j]);
                    (runs[14][j] + runs[15][j]) / 2
                });
                println!("days={} read_ns,encode_ns,bytes,total4_ns={medians:?}", 1 << i);
            }
        }
        lib.close_library();
    }
}

fn root(dir: &TempDir) -> String {
    dir.path().to_str().unwrap().to_owned()
}

fn library(dir: &TempDir) -> Arc<GraphLibrary> {
    GraphLibrary::open(root(dir)).unwrap()
}

fn entry_path(dir: &TempDir, id: &GraphId) -> PathBuf {
    let catalog = Catalog::load(dir.path()).unwrap().unwrap();
    let entry = catalog.entries.iter().find(|e| e.id.to_string() == id.value).unwrap();
    dir.path().join(MANAGED).join(entry.slot.unwrap().to_string()).join(FILE_NAME)
}

#[test]
fn draft_recovery_survives_restart_without_saving_text_or_crossing_graphs() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "A".into()).unwrap().active.unwrap();
    let draft = lib.capture_draft(a.session_id.clone(), a.note.block.clone(), MIXED.into()).unwrap();
    let b = lib.create_graph(Some(a.session_id.clone()), "B".into()).unwrap().active.unwrap();
    assert!(lib.list_drafts(b.session_id.clone()).unwrap().is_empty());
    assert!(matches!(lib.list_drafts(a.session_id), Err(GraphError::StaleSession)));
    lib.close_library();

    let lib = library(&dir);
    let reopened = lib.open_graph(None, a.note.graph_id.clone()).unwrap().active.unwrap();
    assert_eq!(reopened.note, a.note);
    let drafts = lib.list_drafts(reopened.session_id.clone()).unwrap();
    assert_eq!(drafts.len(), 1);
    assert_eq!(drafts[0].content, MIXED);
    assert_eq!(drafts[0].id, draft.id);
    assert_eq!(drafts[0].revision, a.note.block.revision);
    lib.discard_draft(reopened.session_id.clone(), draft).unwrap();
    let b = lib.open_graph(Some(reopened.session_id), b.note.graph_id).unwrap().active.unwrap();
    let a = lib.open_graph(Some(b.session_id), a.note.graph_id).unwrap().active.unwrap();
    assert!(lib.list_drafts(a.session_id).unwrap().is_empty());
}

#[test]
fn draft_capture_does_not_take_the_graph_lock_and_stale_cleanup_preserves_newer_text() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "A".into()).unwrap().active.unwrap();
    let graph_lock = lib.state.try_lock().unwrap();
    let (tx, rx) = std::sync::mpsc::channel();
    let worker = Arc::clone(&lib);
    let session = a.session_id.clone();
    let base = a.note.block.clone();
    let thread = std::thread::spawn(move || {
        let old = worker.capture_draft(session.clone(), base.clone(), "same text".into());
        let latest = worker.capture_draft(session, base, "same text".into());
        tx.send((old, latest)).unwrap();
    });
    let result = rx.recv_timeout(std::time::Duration::from_secs(5));
    drop(graph_lock);
    thread.join().unwrap();
    let (old, latest) = result.expect("capture should finish while the graph lock is held");
    let old = old.unwrap();
    let latest = latest.unwrap();
    assert_ne!(old.id, latest.id);
    lib.discard_draft(a.session_id.clone(), old).unwrap();
    let drafts = lib.list_drafts(a.session_id.clone()).unwrap();
    assert_eq!(drafts.len(), 1);
    assert_eq!(drafts[0].id, latest.id);

    let saved = lib.save_note(a.session_id.clone(), a.note.block, latest.content.clone()).unwrap();
    assert_eq!(saved.content, latest.content);
    lib.discard_draft(a.session_id.clone(), latest).unwrap();
    assert!(lib.list_drafts(a.session_id).unwrap().is_empty());
}

#[test]
fn isolated_switch_and_restart_preserve_durable_ids_and_acknowledged_text() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    assert!(lib.state().unwrap().graphs.is_empty());
    let a = lib.create_graph(None, "First / اول".into()).unwrap().active.unwrap();
    let saved = lib.save_note(a.session_id.clone(), a.note.block.clone(), MIXED.into()).unwrap();
    let both = lib.create_graph(Some(a.session_id.clone()), "Second / دوم".into()).unwrap();
    assert_eq!(both.graphs.len(), 2);
    let b = both.active.unwrap();
    assert_ne!(b.note.graph_id, a.note.graph_id);
    assert_ne!(b.note.page_id, a.note.page_id);
    assert_ne!(b.note.block.id, a.note.block.id);
    assert!(!entry_path(&dir, &a.note.graph_id).to_string_lossy().contains("First"));
    assert_eq!(b.note.block.content, "");
    let other = lib.save_note(b.session_id.clone(), b.note.block.clone(), "Independent".into()).unwrap();
    assert_eq!(lib.save_note(a.session_id.clone(), a.note.block.clone(), "wrong session".into()), Err(GraphError::StaleSession));
    let again = lib.open_graph(Some(b.session_id.clone()), a.note.graph_id.clone()).unwrap().active.unwrap();
    assert_ne!(again.session_id, a.session_id);
    assert_eq!(again.note, NoteSnapshot { block: saved.clone(), ..a.note.clone() });
    assert_eq!(lib.read_note(a.session_id), Err(GraphError::StaleSession));
    // Even the exact previous save intent cannot be acknowledged on a new lease.
    assert_eq!(lib.save_note(again.session_id.clone(), a.note.block.clone(), MIXED.into()), Err(GraphError::Conflict));
    assert_eq!(lib.save_note(again.session_id.clone(), a.note.block, "stale revision".into()), Err(GraphError::Conflict));
    assert!(lib.close_graph(again.session_id).unwrap().active.is_none());
    lib.close_library();
    assert_eq!(lib.state(), Err(GraphError::Closed));

    let reopened = library(&dir);
    let state = reopened.state().unwrap();
    assert_eq!(state.last_graph_id.as_ref(), Some(&again.note.graph_id));
    let active = reopened.open_graph(None, state.last_graph_id.unwrap()).unwrap().active.unwrap();
    assert_eq!(active.note, again.note);
    let b = reopened.open_graph(Some(active.session_id), b.note.graph_id).unwrap().active.unwrap();
    assert_eq!(b.note.block, other);
}

#[test]
fn failed_candidates_and_catalog_publication_retain_the_active_session() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "A".into()).unwrap().active.unwrap();
    // Checkpoint and close before altering the disposable database file.
    lib.close_graph(a.session_id).unwrap();
    let b = lib.create_graph(None, "B".into()).unwrap().active.unwrap();
    let baseline = lib.state().unwrap();
    let path = entry_path(&dir, &a.note.graph_id);
    let original = fs::read(&path).unwrap();
    fs::remove_file(&path).unwrap();
    assert_eq!(lib.open_graph(Some(b.session_id.clone()), a.note.graph_id.clone()), Err(GraphError::NotFound));
    assert!(!path.exists());
    fs::write(&path, b"invalid SQLite").unwrap();
    assert_eq!(lib.open_graph(Some(b.session_id.clone()), a.note.graph_id.clone()), Err(GraphError::Storage));
    assert_eq!(fs::read(&path).unwrap(), b"invalid SQLite");
    fs::remove_file(&path).unwrap();
    drop(Graph::create(&path).unwrap());
    assert_eq!(lib.open_graph(Some(b.session_id.clone()), a.note.graph_id.clone()), Err(GraphError::Conflict));
    fs::write(&path, original).unwrap();

    let catalog_path = dir.path().join(catalog::FILE);
    let renamed = catalog_path.with_extension("original");
    fs::rename(&catalog_path, &renamed).unwrap();
    fs::create_dir(&catalog_path).unwrap();
    assert!(lib.open_graph(Some(b.session_id.clone()), a.note.graph_id).is_err());
    assert!(lib.create_graph(Some(b.session_id.clone()), "Unpublished".into()).is_err());
    assert_eq!(lib.state().unwrap(), baseline);
    assert_eq!(lib.read_note(b.session_id).unwrap(), b.note);
    fs::remove_dir(&catalog_path).unwrap();
    fs::rename(&renamed, &catalog_path).unwrap();
    drop(lib);
    assert_eq!(library(&dir).state().unwrap().last_graph_id, baseline.last_graph_id);
}

#[test]
fn failed_resident_switch_keeps_history_and_external_changes_invalidate_it() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let date = "2026-12-17";
    let a = lib.create_graph(None, "A".into()).unwrap().active.unwrap();
    lib.append_journal_block(a.session_id.clone(), date.into(), Uuid::new_v4().to_string(), MIXED.into(), false).unwrap();
    let b = lib.create_graph(Some(a.session_id), "B".into()).unwrap().active.unwrap();
    let catalog = dir.path().join(catalog::FILE);
    let backup = catalog.with_extension("original");
    fs::rename(&catalog, &backup).unwrap();
    fs::create_dir(&catalog).unwrap();
    assert!(lib.open_graph(Some(b.session_id.clone()), a.note.graph_id.clone()).is_err());
    assert!(lib.list_drafts(b.session_id.clone()).unwrap().is_empty());
    assert_eq!(lib.state().unwrap().active.as_ref(), Some(&b));
    fs::remove_dir(&catalog).unwrap();
    fs::rename(&backup, &catalog).unwrap();
    let a = lib.open_graph(Some(b.session_id), a.note.graph_id).unwrap().active.unwrap();
    assert!(lib.workspace_journal(a.session_id.clone(), date.into()).unwrap().unwrap().can_undo);

    let b = lib.open_graph(Some(a.session_id), b.note.graph_id).unwrap().active.unwrap();
    // Simulate an out-of-band commit through a second connection to the disposable graph.
    let path = entry_path(&dir, &a.note.graph_id);
    Graph::open(path).unwrap().update_block(parse_id(&a.note.block.id.value).unwrap(), "changed").unwrap();
    let again = lib.open_graph(Some(b.session_id), a.note.graph_id).unwrap().active.unwrap();
    assert_eq!(again.note.block.content, "changed");
    assert!(again.note.block.revision > a.note.block.revision);
    let day = lib.workspace_journal(again.session_id, date.into()).unwrap().unwrap();
    assert!(!day.can_undo && !day.can_redo);
    assert_eq!(day.blocks[0].content, MIXED);
}

#[test]
fn duplicate_name_and_existing_slot_never_overwrite_data() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let snapshot = lib.create_graph(None, "../display only".into()).unwrap();
    let active = snapshot.active.as_ref().unwrap();
    let path = entry_path(&dir, &active.note.graph_id);
    let original = fs::read(&path).unwrap();
    let slot = Uuid::parse_str(path.parent().unwrap().file_name().unwrap().to_str().unwrap()).unwrap();
    assert_eq!(reserve_slot(dir.path(), slot), Err(GraphError::Storage));
    for name in [" ../display only ", "", "Invalid\nName"] {
        assert_eq!(lib.create_graph(Some(active.session_id.clone()), name.into()), Err(GraphError::Invalid));
    }
    assert_eq!(lib.state().unwrap(), snapshot);
    assert_eq!(fs::read(path).unwrap(), original);
}

#[test]
fn lost_save_ack_reconciles_only_exact_intent_without_rewriting() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Write".into()).unwrap().active.unwrap();
    let lease = active.session_id;
    let base = active.note.block;
    // Ignore the first response to simulate cancellation after native commit.
    lib.save_note(lease.clone(), base.clone(), MIXED.into()).unwrap();
    let recovered = lib.save_note(lease.clone(), base.clone(), MIXED.into()).unwrap();
    assert_eq!(recovered.revision, base.revision + 1);
    let wrong = BlockSnapshot { content: "wrong base".into(), ..base.clone() };
    assert_eq!(lib.save_note(lease.clone(), wrong, MIXED.into()), Err(GraphError::Conflict));
    assert_eq!(lib.save_note(lease.clone(), base.clone(), "different intent".into()), Err(GraphError::Conflict));
    let changed = lib.save_note(lease.clone(), recovered.clone(), "newer".into()).unwrap();
    let aba = lib.save_note(lease.clone(), changed, MIXED.into()).unwrap();
    assert_eq!(lib.save_note(lease.clone(), base, MIXED.into()), Err(GraphError::Conflict));
    assert_eq!(lib.read_note(lease).unwrap().block, aba);
}

#[test]
fn concurrent_save_and_close_never_use_a_released_handle() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Concurrent".into()).unwrap().active.unwrap();
    assert!(matches!(GraphLibrary::open(root(&dir)), Err(GraphError::InUse)));
    let result = std::thread::scope(|threads| {
        let writer = threads.spawn(|| lib.save_note(active.session_id.clone(), active.note.block.clone(), MIXED.into()));
        let closer = threads.spawn(|| lib.close_library());
        closer.join().unwrap();
        writer.join().unwrap()
    });
    assert_eq!(lib.state(), Err(GraphError::Closed));
    let reopened = library(&dir).open_graph(None, active.note.graph_id).unwrap().active.unwrap();
    match result {
        Ok(ack) => assert_eq!(reopened.note.block, ack),
        Err(GraphError::Closed) => assert_eq!(reopened.note.block, active.note.block),
        other => panic!("unexpected race result {other:?}"),
    }
}

#[test]
fn legacy_fixture_is_adopted_in_place_but_never_recreated() {
    let dir = tempfile::tempdir().unwrap();
    let legacy = GraphSession::open(root(&dir)).unwrap();
    let before = legacy.read_note().unwrap();
    let block = legacy.save_note(before.block.clone(), MIXED.into()).unwrap();
    assert!(matches!(GraphLibrary::open(root(&dir)), Err(GraphError::InUse)));
    legacy.close_session();
    let lib = library(&dir);
    let state = lib.state().unwrap();
    assert_eq!(state.graphs[0].id, before.graph_id);
    assert_eq!(state.last_graph_id, Some(before.graph_id.clone()));
    let active = lib.open_graph(None, before.graph_id.clone()).unwrap().active.unwrap();
    assert_eq!(active.note, NoteSnapshot { block, ..before });
    lib.close_library();
    let path = dir.path().join(FILE_NAME);
    fs::remove_file(&path).unwrap();
    let lib = library(&dir);
    assert_eq!(lib.open_graph(None, active.note.graph_id), Err(GraphError::NotFound));
    assert!(!path.exists());
}

#[test]
fn corrupt_or_missing_catalog_with_existing_managed_data_fails_closed() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    lib.create_graph(None, "A".into()).unwrap();
    drop(lib);
    let path = dir.path().join(catalog::FILE);
    fs::write(&path, b"{\"version\":42}").unwrap();
    assert!(matches!(GraphLibrary::open(root(&dir)), Err(GraphError::Storage)));
    assert_eq!(fs::read(&path).unwrap(), b"{\"version\":42}");
    fs::remove_file(&path).unwrap();
    assert!(matches!(GraphLibrary::open(root(&dir)), Err(GraphError::Storage)));
    assert!(!path.exists());
}

#[test]
fn tracker_uses_the_active_graph_and_receipts_survive_library_restart() {
    use crate::TimeTrackingChange::*;
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "A".into()).unwrap().active.unwrap();
    let request = || Uuid::new_v4().to_string();
    let add = request();
    let start = request();
    let name = || AddActivity { name: "Writing".into() };
    lib.write_time_tracking(a.session_id.clone(), add.clone(), name()).unwrap();
    let start_change = || Start { activity_id: add.clone() };
    let tracked = lib.write_time_tracking(a.session_id.clone(), start.clone(), start_change()).unwrap();
    let b = lib.create_graph(Some(a.session_id.clone()), "B".into()).unwrap().active.unwrap();
    assert_eq!(lib.read_time_tracking(a.session_id.clone(), 0), Err(GraphError::StaleSession));
    assert_eq!(lib.read_time_report(a.session_id.clone(), vec![0, 1000]), Err(GraphError::StaleSession));
    assert_eq!(lib.write_time_tracking(a.session_id, add.clone(), name()), Err(GraphError::StaleSession));
    assert!(lib.read_time_tracking(b.session_id.clone(), 0).unwrap().activities.is_empty());
    assert!(lib.read_time_report(b.session_id.clone(), vec![0, 1000]).unwrap().is_empty());
    assert_eq!(lib.write_time_tracking(b.session_id.clone(), start.clone(), start_change()), Err(GraphError::NotFound));
    let b_view = lib.write_time_tracking(b.session_id, add, name()).unwrap();
    assert!(b_view.running.is_empty());
    drop(lib);

    let lib = library(&dir);
    let a = lib.open_graph(None, a.note.graph_id).unwrap().active.unwrap();
    assert_eq!(lib.read_time_tracking(a.session_id.clone(), 0).unwrap(), tracked);
    let start_ms = tracked.running[0].start_ms;
    let report = lib.read_time_report(a.session_id.clone(), vec![start_ms - 1, start_ms + 1]).unwrap();
    assert_eq!(report[0].running_start_ms, Some(start_ms));
    assert_eq!(report[0].completed_day_ms, [0]);
    lib.write_time_tracking(a.session_id.clone(), request(), End { interval_id: start.clone(), expected_revision: 0 }).unwrap();
    let current = lib.write_time_tracking(a.session_id, start, Start { activity_id: tracked.activities[0].id.clone() }).unwrap();
    assert!(current.running.is_empty());
    assert_eq!(current.history.len(), 1);
}

// Build a disposable Android 10-schema fixture from the original history,
// without invoking the current Graph::create or applying the tracker migration.
fn android_v10(path: &Path) -> NoteSnapshot {
    use rusqlite::{Connection, functions::FunctionFlags, params};
    let migrations = [
        ("initial", include_str!("../../../graph-core/migrations/001_initial.sql")),
        ("search", include_str!("../../../graph-core/migrations/002_search.sql")),
        ("inline_references", include_str!("../../../graph-core/migrations/003_inline_references.sql")),
        ("reliability", include_str!("../../../graph-core/migrations/004_reliability.sql")),
        ("persian_search", include_str!("../../../graph-core/migrations/005_persian_search.sql")),
        ("extensions", include_str!("../../../graph-core/migrations/006_extensions.sql")),
        ("habits", include_str!("../../../graph-core/migrations/007_habits.sql")),
        ("habit_snooze", include_str!("../../../graph-core/migrations/008_habit_snooze.sql")),
        ("habit_notifications", include_str!("../../../graph-core/migrations/009_habit_notifications.sql")),
        ("habit_timeliness", include_str!("../../../graph-core/migrations/010_habit_timeliness.sql")),
    ];
    let conn = Connection::open(path).unwrap();
    conn.create_scalar_function("persian_normalize", 1, FunctionFlags::SQLITE_DETERMINISTIC,
        |ctx| Ok(graph_core::normalize_persian(ctx.get_raw(0).as_str()?))).unwrap();
    conn.execute_batch("PRAGMA foreign_keys=ON; CREATE TABLE schema_migrations (
        version INTEGER PRIMARY KEY, name TEXT NOT NULL, source TEXT NOT NULL,
        applied_at INTEGER NOT NULL DEFAULT (unixepoch())) STRICT;").unwrap();
    for (i, (name, source)) in migrations.iter().enumerate() {
        conn.execute_batch(source).unwrap();
        conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES (?1,?2,?3)", params![i as i64 + 1, name, source]).unwrap();
    }
    let graph_id = graph_id(Uuid::new_v4());
    let page_id = crate::PageId { value: Uuid::new_v4().to_string() };
    let id = crate::BlockId { value: Uuid::new_v4().to_string() };
    conn.execute("INSERT INTO graph_identity VALUES(1,?1)", [&graph_id.value]).unwrap();
    conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,?2,'android foundation')", params![page_id.value, PAGE_TITLE]).unwrap();
    conn.execute("INSERT INTO blocks(id,page_id,position) VALUES(?1,?2,0)", params![id.value, page_id.value]).unwrap();
    conn.execute("UPDATE blocks SET content=?2 WHERE id=?1", params![id.value, MIXED]).unwrap();
    NoteSnapshot { graph_id, page_id, page_title: PAGE_TITLE.into(), block: BlockSnapshot { id, content: MIXED.into(), revision: 1 } }
}

#[test]
fn upgrades_legacy_and_managed_android_v10_preserving_exact_note_and_ids() {
    for managed in [false, true] {
        let dir = tempfile::tempdir().unwrap();
        let slot = Uuid::new_v4();
        let path = if managed { reserve_slot(dir.path(), slot).unwrap() } else { dir.path().join(FILE_NAME) };
        let before = android_v10(&path);
        assert!(Graph::inspect_identity(&path, true).is_err());
        if managed {
            let id = Uuid::parse_str(&before.graph_id.value).unwrap();
            let mut catalog = Catalog::new();
            catalog.entries.push(Entry { id, name: "Existing".into(), slot: Some(slot) });
            catalog.last = Some(id);
            catalog.save(dir.path()).unwrap();
        }
        let lib = library(&dir);
        assert_eq!(lib.state().unwrap().last_graph_id, Some(before.graph_id.clone()));
        let active = lib.open_graph(None, before.graph_id.clone()).unwrap().active.unwrap();
        assert_eq!(active.note, before);
        assert!(lib.read_time_tracking(active.session_id, 0).unwrap().activities.is_empty());
        assert_eq!(Graph::inspect_identity(&path, true).unwrap().to_string(), before.graph_id.value);
    }
}

#[test]
fn tracker_upgrade_failure_rolls_back_and_keeps_current_graph() {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join(FILE_NAME);
    let before = android_v10(&path);
    let conn = rusqlite::Connection::open(&path).unwrap();
    conn.execute_batch("CREATE TABLE time_requests (incompatible INTEGER);").unwrap();
    let id = Uuid::parse_str(&before.graph_id.value).unwrap();
    let mut catalog = Catalog::new();
    catalog.entries.push(Entry { id, name: "Existing".into(), slot: None });
    catalog.save(dir.path()).unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Keep".into()).unwrap().active.unwrap();
    assert!(lib.open_graph(Some(active.session_id.clone()), before.graph_id).is_err());
    assert_eq!(lib.read_note(active.session_id).unwrap(), active.note);
    let upgrades: i64 = conn.query_row("SELECT count(*) FROM schema_migrations WHERE version >= 11", [], |r| r.get(0)).unwrap();
    let partial: i64 = conn.query_row("SELECT count(*) FROM sqlite_master WHERE name IN ('time_activities','time_intervals')", [], |r| r.get(0)).unwrap();
    assert_eq!((upgrades, partial), (0, 0));
}

#[test]
fn upgrades_android_v11_backup_and_retains_v11_rows_and_recovery() {
    use rusqlite::{Connection, params};
    let original = tempfile::tempdir().unwrap();
    let backup = tempfile::tempdir().unwrap();
    let path = original.path().join(FILE_NAME);
    let before = android_v10(&path);
    let conn = Connection::open(&path).unwrap();
    let activity = Uuid::new_v4().to_string();
    let interval = Uuid::new_v4().to_string();
    let journal = Uuid::new_v4().to_string();
    let block = Uuid::new_v4().to_string();
    let draft_id = Uuid::new_v4();
    let date = "2026-03-21";
    let sql = include_str!("../../../graph-core/migrations/011_time_tracking.sql");
    conn.create_scalar_function("persian_normalize", 1, rusqlite::functions::FunctionFlags::SQLITE_DETERMINISTIC,
        |ctx| Ok(graph_core::normalize_persian(ctx.get_raw(0).as_str()?))).unwrap();
    conn.execute_batch(sql).unwrap();
    conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(11,'time_tracking',?1)", [sql]).unwrap();
    conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,?2,?2)", params![journal, date]).unwrap();
    conn.execute("INSERT INTO journals VALUES(?1,?2)", params![journal, date]).unwrap();
    conn.execute("INSERT INTO blocks(id,page_id,position,content,task_status) VALUES(?1,?2,0,'Development [[Android Foundation]]','todo')", params![block, journal]).unwrap();
    conn.execute("INSERT INTO inline_references VALUES(?1,'android foundation','Android Foundation',?2)", params![block, before.page_id.value]).unwrap();
    conn.execute("INSERT INTO time_activities VALUES(?1,'Writing')", [&activity]).unwrap();
    conn.execute("INSERT INTO time_intervals(id,activity_id,start_ms,end_ms) VALUES(?1,?2,100,200)", params![interval,activity]).unwrap();
    conn.execute("INSERT INTO time_requests VALUES(?1,'retained receipt')", [&interval]).unwrap();
    conn.execute("INSERT INTO extensions VALUES(?1,'graphdesk.tally',1,3,'{\"schema\":1,\"count\":4}')", [&before.graph_id.value]).unwrap();
    drop(conn);

    let mut drafts = DraftScope::new(original.path(), SessionId { value: Uuid::new_v4().to_string() }, &before).unwrap();
    // Both stores are closed before copying; never copy live WAL-backed files.
    drafts.put_journal(draft_id, date, "Pending today", true).unwrap();
    drop(drafts);
    fs::create_dir(backup.path().join("recovery")).unwrap();
    let sources = [FILE_NAME.to_owned(), format!("recovery/{}.sqlite3", before.graph_id.value)];
    let backups = sources.each_ref().map(|file| {
        let source = original.path().join(file);
        let bytes = fs::read(&source).unwrap();
        fs::copy(source, backup.path().join(file)).unwrap();
        bytes
    });
    let lib = library(&backup);
    let active = lib.open_graph(None, before.graph_id.clone()).unwrap().active.unwrap();
    assert_eq!(active.note, before);
    let session = active.session_id;
    let outline = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    assert_eq!(outline.page.id, journal);
    assert_eq!(outline.blocks[0].id, block);
    assert_eq!(outline.blocks[0].task_status.as_deref(), Some("todo"));
    assert_eq!(outline.blocks[0].links[0].page_id, before.page_id.value);
    assert_eq!(lib.workspace_block_search(session.clone(), "Development".into()).unwrap()[0].block_id, block);
    assert_eq!(lib.read_tracked_day(session.clone(), 0, 1000, true).unwrap().total_ms, 100);
    let draft = lib.list_journal_drafts(session).unwrap().pop().unwrap();
    assert!(draft.todo);
    assert_eq!(draft.content, "Pending today");
    drop(lib);
    let graph = Graph::open(backup.path().join(FILE_NAME)).unwrap();
    assert_eq!(graph.search_partial("velop", false).unwrap()[0].id.to_string(), block);
    assert_eq!(graph.extension_read("graphdesk.tally").unwrap().revision, 3);
    drop(graph);
    let conn = Connection::open(backup.path().join(FILE_NAME)).unwrap();
    assert_eq!(conn.query_row("SELECT payload FROM time_requests WHERE id=?1", [&interval], |row| row.get::<_, String>(0)).unwrap(), "retained receipt");
    assert_eq!(conn.query_row("SELECT max(version) FROM schema_migrations", [], |row| row.get::<_, i64>(0)).unwrap(), 17);
    assert_eq!(conn.query_row("SELECT count(*) FROM pragma_foreign_key_check", [], |row| row.get::<_, i64>(0)).unwrap(), 0);
    for (file, bytes) in sources.into_iter().zip(backups) {
        assert_eq!(fs::read(original.path().join(file)).unwrap(), bytes);
    }
}

#[test]
fn dated_task_query_is_scoped_to_the_active_session() {
    use crate::{PageId, TaskDateBasis, TaskPriorityFilter, TaskQuery, TaskStatusFilter};
    let dir = tempfile::tempdir().unwrap();
    let first = library(&dir);
    let active = first.create_graph(None, "Tasks".into()).unwrap().active.unwrap();
    first.close_library();

    let mut graph = Graph::open(entry_path(&dir, &active.note.graph_id)).unwrap();
    let page = graph.create_page("Project").unwrap();
    let id = graph.create_block(page.id, None, MIXED).unwrap().id.to_string();
    drop(graph);

    let lib = library(&dir);
    let session = lib.open_graph(None, active.note.graph_id).unwrap().active.unwrap().session_id;
    let scope = format!("page:{}", page.id);
    let convert = |session| lib.change_journal_task_status_with_date(
        session, scope.clone(), id.clone(), None, Some("todo".into()), "2026-12-08".into(),
    );
    let query = TaskQuery {
        status: TaskStatusFilter::Open, priority: TaskPriorityFilter::Unset,
        page: Some(PageId { value: page.id.to_string() }), limit: 1, cursor: None,
    };
    assert_eq!(convert(session.clone()).unwrap().focus_id, id);
    let result = lib.workspace_tasks(session, query.clone()).unwrap();
    assert_eq!(result.items.len(), 1);
    let item = &result.items[0];
    assert_eq!(item.id.value, id);
    assert_eq!(item.content, MIXED);
    assert_eq!(item.basis, TaskDateBasis::TodoConversionDate);
    assert_eq!(item.effective_date, "2026-12-08");
    assert!(!item.approximate);
    assert_eq!(result.next_cursor, None);
    assert_eq!(lib.workspace_tasks(active.session_id.clone(), query), Err(GraphError::StaleSession));
    assert!(matches!(convert(active.session_id), Err(GraphError::StaleSession)));
}

#[test]
fn journal_keyboard_actions_use_existing_task_and_reference_storage() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Journal".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let date = "2026-12-07";
    let today = "2026-12-08";
    let journal = lib.ensure_workspace_journal(session.clone(), today.into()).unwrap();
    assert_eq!(lib.ensure_workspace_journal(session.clone(), today.into()).unwrap(), journal);

    let id = Uuid::new_v4().to_string();
    let text = format!("سلام [[{}]]", journal.title);
    lib.append_journal_block(session.clone(), date.into(), id.clone(), text.clone(), false).unwrap();
    let converted = lib.set_journal_todo(session.clone(), date.into(), id.clone(), true).unwrap();
    assert_eq!(converted.outline.blocks[0].task_status.as_deref(), Some("todo"));
    assert_eq!(converted.outline.blocks[0].content, text);
    assert_eq!(converted.outline.blocks[0].links[0].page_id, journal.id);
    assert_eq!(converted.outline.blocks[0].links[0].journal_date.as_deref(), Some(today));
    let cleared = lib.set_journal_todo(session, date.into(), id, false).unwrap();
    assert_eq!(cleared.outline.blocks[0].task_status, None);
    assert_eq!(cleared.outline.blocks[0].content, text);
}

#[test]
fn journal_date_labels_parse_and_resolve_to_journal_identity() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Dates".into()).unwrap().active.unwrap();
    let session = active.session_id;
    for (label, date) in [
        ("2026-12-27", "2026-12-27"),
        ("Dey 3, 1405 AP", "2026-12-24"),
        ("\u{06F2}\u{06F7} \u{0698}\u{0627}\u{0646}\u{0648}\u{06CC}\u{0647}\u{0654} \u{06F2}\u{06F0}\u{06F2}\u{06F6}", "2026-01-27"),
    ] {
        assert_eq!(lib.parse_journal_date_label(label.into()).as_deref(), Some(date), "{label}");
    }
    for label in ["2023-02-29", "2026/12/27", "Dey 6", "Dey 6, 1405 AP extra", "Dey 32, 1405"] {
        assert_eq!(lib.parse_journal_date_label(label.into()), None, "{label}");
    }
    let day = lib.ensure_workspace_journal(session.clone(), "2026-12-27".into()).unwrap();
    let renamed = lib.rename_workspace_page(session.clone(), day.id.clone(), "Renamed day".into()).unwrap();
    assert_eq!(renamed.journal_date.as_deref(), Some("2026-12-27"));
    let block_id = Uuid::new_v4().to_string();
    lib.append_journal_block(session.clone(), "2026-12-28".into(), block_id.clone(),
        "[[2026-12-27]] [[Dey 6, 1405 AP]] [[Dey 3, 1405]] [[Dey 32, 1405]] [[2026/12/27]]".into(), false).unwrap();
    let page = lib.workspace_journal(session.clone(), "2026-12-28".into()).unwrap().unwrap();
    let block = page.blocks.iter().find(|b| b.id == block_id).unwrap();
    assert_eq!(block.links.len(), 3);
    assert_eq!(block.links[0].page_id, day.id);
    assert_eq!(block.links[0].journal_date.as_deref(), Some("2026-12-27"));
    assert_eq!(block.links[1].page_id, day.id);
    assert_eq!(block.links[1].journal_date.as_deref(), Some("2026-12-27"));
    let dec24 = lib.workspace_journal(session.clone(), "2026-12-24".into()).unwrap().unwrap();
    assert_eq!(block.links[2].page_id, dec24.page.id);
    assert_eq!(dec24.page.journal_date.as_deref(), Some("2026-12-24"));
    // A renamed journal day still participates in related pages through date labels.
    let related = lib.workspace_related_pages(session.clone(), day.id.clone()).unwrap();
    assert!(related.iter().any(|group| group.blocks.iter().any(|b| b.id == block_id)));
    // Invalid date-like labels never create ordinary pages or resolve as links.
    let pages = lib.workspace_pages(session.clone()).unwrap();
    for invalid in ["Dey 32, 1405", "2026/12/27"] {
        assert!(pages.iter().all(|page| page.title != invalid));
    }
    assert_eq!(pages.iter().filter(|page| page.journal_date.as_deref() == Some("2026-12-27")).count(), 1);
    assert_eq!(pages.iter().filter(|page| page.title == "2026-12-24").count(), 1);
    // An ordinary ISO page blocks date materialization instead of being hijacked.
    let existing = lib.create_workspace_page(session.clone(), "2026-12-29".into()).unwrap();
    assert_eq!(existing.journal_date, None);
    lib.append_journal_block(session.clone(), "2026-12-28".into(), Uuid::new_v4().to_string(),
        "[[2026-12-29]]".into(), false).unwrap();
    let page = lib.workspace_journal(session.clone(), "2026-12-28".into()).unwrap().unwrap();
    let lookup = page.blocks.iter().find(|b| b.content == "[[2026-12-29]]").unwrap();
    assert!(lookup.links.is_empty());
    assert_eq!(lib.workspace_journal(session.clone(), "2026-12-29".into()).unwrap(), None);
    assert_eq!(lib.workspace_page(session.clone(), existing.id.clone()).unwrap().page.journal_date, None);
}

#[test]
fn journal_group_indent_preserves_subtrees_and_rejects_invalid_selection_atomically() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Journal".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let date = "2026-12-07";
    let ids: Vec<_> = (0..5).map(|_| Uuid::new_v4().to_string()).collect();
    for (index, id) in ids.iter().enumerate() {
        lib.append_journal_block(session.clone(), date.into(), id.clone(), index.to_string(), false).unwrap();
    }
    lib.change_journal_structure(session.clone(), date.into(), ids[2].clone(), JournalBlockAction::Indent).unwrap();
    let before = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    let shift = |indexes: &[usize], increase| lib.change_journal_indent(
        session.clone(), date.into(), indexes.iter().map(|&i| ids[i].clone()).collect(), increase,
    );
    for invalid in [&[0, 1][..], &[1, 4], &[1, 1], &[1, 2]] {
        assert!(shift(invalid, true).is_err());
    }
    assert!(shift(&[1, 3], false).is_err());
    assert_eq!(lib.workspace_journal(session.clone(), date.into()).unwrap(), Some(before));

    let moved = shift(&[1, 3], true).unwrap().outline;
    let children = |outline: &WorkspaceOutline, parent: Option<&str>| {
        outline.blocks.iter().filter(|b| b.parent_id.as_deref() == parent).map(|b| b.id.clone()).collect::<Vec<_>>()
    };
    assert_eq!(children(&moved, Some(&ids[0])), [ids[1].clone(), ids[3].clone()]);
    assert_eq!(children(&moved, Some(&ids[1])), [ids[2].clone()]);
    let restored = shift(&[1, 3], false).unwrap().outline;
    assert_eq!(children(&restored, None), [ids[0].clone(), ids[1].clone(), ids[3].clone(), ids[4].clone()]);
    assert_eq!(children(&restored, Some(&ids[1])), [ids[2].clone()]);
}

#[test]
fn ready_journal_line_is_idempotent_and_saves_in_place_across_reopen() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Journal".into()).unwrap().active.unwrap();
    let session = active.session_id.clone();
    let date = "2026-12-03";
    assert!(lib.workspace_journal(session.clone(), date.into()).unwrap().is_none());

    let id = Uuid::new_v4().to_string();
    let starter = || lib.start_journal_line(session.clone(), date.into(), id.clone());
    let opened = starter().unwrap();
    assert_eq!(starter().unwrap(), opened);
    assert_eq!(opened.focus_id, id);
    assert_eq!(opened.outline.blocks.len(), 1);
    let block = &opened.outline.blocks[0];
    assert_eq!(block.parent_id, None);
    assert_eq!(block.content, "");
    let content = "سلام journal";
    let saved = lib.save_journal_edit(session.clone(), date.into(), BlockSnapshot {
        id: crate::BlockId { value: id.clone() }, content: block.content.clone(), revision: block.revision,
    }, content.into()).unwrap();
    assert_eq!(saved.revision, block.revision + 1);
    assert_eq!(starter(), Err(GraphError::Conflict));
    drop(lib);

    let lib = library(&dir);
    let active = lib.open_graph(None, active.note.graph_id).unwrap().active.unwrap();
    let persisted = lib.workspace_journal(active.session_id, date.into()).unwrap().unwrap();
    assert_eq!(persisted.blocks.len(), 1);
    assert_eq!(persisted.blocks[0].id, id);
    assert_eq!(persisted.blocks[0].content, content);
}

#[test]
fn blank_journal_entry_materializes_empty_block_then_inserts_one_focused_sibling() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Blank entry".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let date = "2026-12-15";
    assert!(lib.workspace_journal(session.clone(), date.into()).unwrap().is_none());

    let id = Uuid::new_v4().to_string();
    let start = || lib.start_journal_line(session.clone(), date.into(), id.clone());
    let opened = start().unwrap();
    assert_eq!(opened.focus_id, id);
    assert_eq!(opened.outline.blocks.len(), 1);
    let original = &opened.outline.blocks[0];
    assert_eq!(original.id, id);
    assert_eq!(original.content, "");
    assert_eq!(original.revision, 0);
    assert_eq!(original.parent_id, None);
    assert_eq!(opened.outline.page.journal_date.as_deref(), Some(date));
    assert!(opened.outline.can_undo);
    assert!(!opened.outline.can_redo);
    assert_eq!(start().unwrap(), opened);

    let inserted = lib.change_journal_structure(
        session.clone(), date.into(), id.clone(), JournalBlockAction::InsertAfter,
    ).unwrap();
    let sibling = inserted.focus_id.clone();
    assert_ne!(sibling, id);
    let ids = |outline: &WorkspaceOutline| outline.blocks.iter()
        .filter(|block| block.parent_id.is_none()).map(|block| block.id.clone()).collect::<Vec<_>>();
    assert_eq!(ids(&inserted.outline), [id.clone(), sibling.clone()]);
    assert_eq!(inserted.outline.blocks.len(), 2);
    let persisted = inserted.outline.blocks.iter().find(|block| block.id == id).unwrap();
    assert_eq!(persisted.content, "");
    assert_eq!(persisted.revision, 0);
    let empty = inserted.outline.blocks.iter().find(|block| block.id == sibling).unwrap();
    assert_eq!(empty.content, "");
    assert_eq!(empty.task_status, None);
    assert_eq!(empty.task_priority, None);
    assert_eq!(empty.links, []);
    assert!(inserted.outline.can_undo);
    assert!(!inserted.outline.can_redo);
    // A retried start with the stable ID returns the same empty block without adding one.
    assert_eq!(start().unwrap().outline.blocks.len(), 2);

    let undo_insert = lib.undo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(ids(&undo_insert.outline), [id.clone()]);
    assert_eq!(undo_insert.focus_id, id);
    assert!(undo_insert.outline.can_undo);
    assert!(undo_insert.outline.can_redo);
    let undo_create = lib.undo_journal_change(session.clone(), date.into()).unwrap();
    assert!(undo_create.outline.blocks.is_empty());
    assert!(undo_create.outline.can_redo);
    let redo_create = lib.redo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(ids(&redo_create.outline), [id.clone()]);
    assert_eq!(redo_create.focus_id, id);
    let redo_insert = lib.redo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(ids(&redo_insert.outline), [id, sibling.clone()]);
    assert_eq!(redo_insert.focus_id, sibling);
    assert!(!redo_insert.outline.can_redo);
}

#[test]
fn journal_history_batches_skip_missing_days_and_support_editing_an_older_page() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Journal feed".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let today = "2026-12-10";
    let dates = ["2026-12-09", "2026-12-07", "2026-11-22", "2026-11-19", "2026-10-10",
        "2026-08-03", "2026-01-01", "2025-12-20", "2025-07-14"];
    for date in dates.iter().rev().chain([&"2026-12-11"]) {
        lib.append_journal_block(session.clone(), (*date).into(), Uuid::new_v4().to_string(), "سلام".into(), false).unwrap();
    }
    lib.ensure_workspace_journal(session.clone(), "2026-11-30".into()).unwrap();
    lib.start_journal_line(session.clone(), "2026-11-29".into(), Uuid::new_v4().to_string()).unwrap();
    let count = lib.workspace_pages(session.clone()).unwrap().len();
    assert!(lib.workspace_journal(session.clone(), today.into()).unwrap().is_none());

    let mut before = today.to_string();
    let mut actual = Vec::new();
    for size in [4, 4, 1] {
        let batch = lib.workspace_journal_history(session.clone(), before).unwrap();
        assert_eq!(batch.outlines.len(), size);
        assert_eq!(batch.has_more, size == 4);
        before = batch.outlines.last().unwrap().page.journal_date.clone().unwrap();
        actual.extend(batch.outlines);
    }
    assert_eq!(actual.iter().map(|day| day.page.journal_date.as_deref().unwrap()).collect::<Vec<_>>(), dates);
    assert!(lib.workspace_journal_history(session.clone(), before).unwrap().outlines.is_empty());
    assert_eq!(lib.workspace_pages(session.clone()).unwrap().len(), count);
    assert!(lib.workspace_journal(session.clone(), "2026-12-08".into()).unwrap().is_none());

    let old = &actual[5].blocks[0];
    let base = BlockSnapshot { id: crate::BlockId { value: old.id.clone() }, content: old.content.clone(), revision: old.revision };
    lib.save_journal_edit(session.clone(), dates[5].into(), base, "ویرایش ژورنال قدیمی".into()).unwrap();
    let updated = lib.workspace_journal_history(session.clone(), dates[3].into()).unwrap().outlines;
    assert_eq!(updated[1].page.id, actual[5].page.id);
    assert_eq!(updated[1].blocks[0].id, old.id);
    assert_eq!(updated[1].blocks[0].content, "ویرایش ژورنال قدیمی");

    // The calendar may start a line on a skipped date. It enters history only when saved.
    let skipped = "2026-12-08";
    let id = Uuid::new_v4().to_string();
    let started = lib.start_journal_line(session.clone(), skipped.into(), id.clone()).unwrap();
    let block = &started.outline.blocks[0];
    let first_batch = || lib.workspace_journal_history(session.clone(), today.into()).unwrap().outlines;
    assert_eq!(first_batch()[1].page.journal_date.as_deref(), Some(dates[1]));
    let base = BlockSnapshot { id: crate::BlockId { value: id }, content: block.content.clone(), revision: block.revision };
    lib.save_journal_edit(session.clone(), skipped.into(), base, "یادداشت".into()).unwrap();
    let first = first_batch();
    assert_eq!(first.iter().map(|day| day.page.journal_date.as_deref().unwrap()).collect::<Vec<_>>(),
        [dates[0], skipped, dates[1], dates[2]]);
    assert_eq!(first[1].blocks[0].content, "یادداشت");
}

#[test]
fn journal_workspace_keeps_legacy_note_and_resolves_links_across_reopen() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "Journal A".into()).unwrap().active.unwrap();
    let session = a.session_id.clone();
    let date = "2026-12-03";
    assert!(lib.workspace_journal(session.clone(), date.into()).unwrap().is_none());
    assert_eq!(lib.workspace_pages(session.clone()).unwrap().len(), 1);
    let legacy = lib.save_note(session.clone(), a.note.block.clone(), MIXED.into()).unwrap();

    let id = Uuid::new_v4().to_string();
    let content = "🚀 سلام [[android foundation]] [[Missing]] [[Android Foundation]]";
    let add = || lib.append_journal_block(session.clone(), date.into(), id.clone(), content.into(), false);
    add().unwrap();
    add().unwrap();
    let outline = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    assert_eq!(outline.page.journal_date.as_deref(), Some(date));
    assert_eq!(outline.blocks.len(), 1);
    assert_eq!(outline.blocks[0].id, id);
    assert_eq!(outline.blocks[0].content, content);
    let utf16 = content.encode_utf16().collect::<Vec<_>>();
    let labels = outline.blocks[0].links.iter().map(|link| {
        assert_eq!(link.page_id, a.note.page_id.value);
        String::from_utf16(&utf16[link.start_utf16 as usize..link.end_utf16 as usize]).unwrap()
    }).collect::<Vec<_>>();
    assert_eq!(labels, ["[[android foundation]]", "[[Android Foundation]]"]);
    assert_eq!(lib.workspace_page(session.clone(), outline.page.id.clone()).unwrap(), outline);
    assert_eq!(lib.read_note(session.clone()).unwrap().block, legacy);
    assert_eq!(lib.append_journal_block(session.clone(), date.into(), id, "different".into(), false), Err(GraphError::Conflict));

    let b = lib.create_graph(Some(session.clone()), "Journal B".into()).unwrap().active.unwrap();
    assert_eq!(lib.workspace_pages(session), Err(GraphError::StaleSession));
    assert!(lib.workspace_journal(b.session_id.clone(), date.into()).unwrap().is_none());
    assert_eq!(lib.workspace_page(b.session_id, outline.page.id.clone()), Err(GraphError::NotFound));
    drop(lib);

    let lib = library(&dir);
    let a = lib.open_graph(None, a.note.graph_id).unwrap().active.unwrap();
    assert_eq!(a.note.block, legacy);
    // In-memory history does not survive reopening; content and links do.
    let mut reopened = outline.clone();
    reopened.can_undo = false;
    reopened.can_redo = false;
    assert_eq!(lib.workspace_journal(a.session_id, date.into()).unwrap(), Some(reopened));
}

#[test]
fn journal_drafts_stay_with_graph_and_date_and_reconcile_a_lost_acknowledgement() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "Recovered journal".into()).unwrap().active.unwrap();
    let id = Uuid::new_v4().to_string();
    let date = "2026-12-02";
    let stale = lib.capture_journal_draft(a.session_id.clone(), id.clone(), date.into(), "earlier".into(), false).unwrap();
    let draft = lib.capture_journal_draft(a.session_id.clone(), id.clone(), date.into(), MIXED.into(), false).unwrap();
    assert_eq!(lib.discard_journal_draft(a.session_id.clone(), id.clone(), stale.version), Err(GraphError::Conflict));
    assert!(lib.workspace_journal(a.session_id.clone(), date.into()).unwrap().is_none());

    let b = lib.create_graph(Some(a.session_id.clone()), "Other graph".into()).unwrap().active.unwrap();
    assert!(lib.list_journal_drafts(b.session_id).unwrap().is_empty());
    assert_eq!(lib.list_journal_drafts(a.session_id), Err(GraphError::StaleSession));
    drop(lib);

    let lib = library(&dir);
    let a = lib.open_graph(None, a.note.graph_id.clone()).unwrap().active.unwrap();
    assert_eq!(lib.list_journal_drafts(a.session_id.clone()).unwrap(), [draft.clone()]);
    assert!(lib.workspace_journal(a.session_id.clone(), "2026-12-03".into()).unwrap().is_none());
    for _ in 0..2 {
        lib.append_journal_block(a.session_id.clone(), draft.date.clone(), draft.id.clone(), draft.content.clone(), false).unwrap();
    }
    drop(lib); // The block committed, but recovery cleanup wasn't acknowledged.

    let lib = library(&dir);
    let a = lib.open_graph(None, a.note.graph_id).unwrap().active.unwrap();
    assert!(lib.list_journal_drafts(a.session_id.clone()).unwrap().is_empty());
    let journal = lib.workspace_journal(a.session_id, date.into()).unwrap().unwrap();
    assert_eq!(journal.blocks.len(), 1);
    assert_eq!(journal.blocks[0].id, id);
    assert_eq!(journal.blocks[0].content, MIXED);
}

#[test]
fn journal_todo_draft_persists_intent_and_retries_after_interruption_before_append() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "Todo recovery".into()).unwrap().active.unwrap();
    let id = Uuid::new_v4().to_string();
    let date = "2026-12-02";
    let other = "2026-12-03";
    let draft = lib.capture_journal_draft(a.session_id.clone(), id.clone(), date.into(), MIXED.into(), true).unwrap();
    assert!(draft.todo);
    assert_eq!((draft.id.as_str(), draft.date.as_str(), draft.content.as_str()), (id.as_str(), date, MIXED));
    drop(lib);

    let lib = library(&dir);
    let a = lib.open_graph(None, a.note.graph_id).unwrap().active.unwrap();
    assert_eq!(lib.list_journal_drafts(a.session_id.clone()).unwrap(), [draft.clone()]);
    assert!(lib.workspace_journal(a.session_id.clone(), date.into()).unwrap().is_none());
    // Interruption before append: retrying creates the intended Todo once.
    lib.append_journal_block(a.session_id.clone(), date.into(), id.clone(), MIXED.into(), true).unwrap();
    assert!(lib.list_journal_drafts(a.session_id.clone()).unwrap().is_empty());
    let journal = lib.workspace_journal(a.session_id.clone(), date.into()).unwrap().unwrap();
    assert_eq!(journal.blocks.len(), 1);
    assert_eq!(journal.blocks[0].id, id);
    assert_eq!(journal.blocks[0].content, MIXED);
    assert_eq!(journal.blocks[0].task_status.as_deref(), Some("todo"));
    assert!(lib.workspace_journal(a.session_id.clone(), other.into()).unwrap().is_none());

    let b = lib.create_graph(Some(a.session_id.clone()), "Other graph".into()).unwrap().active.unwrap();
    assert!(lib.list_journal_drafts(b.session_id.clone()).unwrap().is_empty());
    assert!(lib.workspace_journal(b.session_id, date.into()).unwrap().is_none());
}

#[test]
fn journal_todo_draft_resumes_a_partial_append_by_stable_id_before_cleanup() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "Partial Todo".into()).unwrap().active.unwrap();
    let graph_id = a.note.graph_id;
    let session = a.session_id;
    let id = Uuid::new_v4().to_string();
    let date = "2026-12-02";
    let other = "2026-12-03";
    let draft = lib.capture_journal_draft(session.clone(), id.clone(), date.into(), MIXED.into(), true).unwrap();
    // Simulate an older two-step write interrupted after append and before Todo.
    lib.append_journal_block(session.clone(), date.into(), id.clone(), MIXED.into(), false).unwrap();
    let partial = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    assert_eq!(partial.blocks.len(), 1);
    assert_eq!(partial.blocks[0].task_status, None);
    drop(lib);

    let lib = library(&dir);
    let a = lib.open_graph(None, graph_id).unwrap().active.unwrap();
    let session = a.session_id;
    let pending = lib.list_journal_drafts(session.clone()).unwrap();
    assert_eq!(pending, [draft.clone()]);
    assert!(!pending[0].conflict);
    assert!(pending[0].todo);

    // Retrying safely repairs Todo on the existing stable block ID.
    lib.append_journal_block(session.clone(), date.into(), id.clone(), MIXED.into(), true).unwrap();
    lib.append_journal_block(session.clone(), date.into(), id.clone(), MIXED.into(), true).unwrap();
    let repaired = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    assert_eq!(repaired.blocks.len(), 1);
    assert_eq!(repaired.blocks[0].id, id);
    assert_eq!(repaired.blocks[0].content, MIXED);
    assert_eq!(repaired.blocks[0].task_status.as_deref(), Some("todo"));
    assert!(lib.workspace_journal(session.clone(), other.into()).unwrap().is_none());
    assert!(lib.list_journal_drafts(session.clone()).unwrap().is_empty());
    lib.discard_journal_draft(session.clone(), id, draft.version).unwrap();

    // A later user task state is not silently overwritten by a stale Todo retry.
    let changed_id = Uuid::new_v4().to_string();
    lib.capture_journal_draft(session.clone(), changed_id.clone(), date.into(), "تغییر وضعیت".into(), true).unwrap();
    lib.append_journal_block(session.clone(), date.into(), changed_id.clone(), "تغییر وضعیت".into(), false).unwrap();
    lib.set_journal_task_state(session.clone(), date.into(), changed_id.clone(), crate::JournalTaskState::Done).unwrap();
    let conflicts = lib.list_journal_drafts(session.clone()).unwrap();
    assert_eq!(conflicts.len(), 1);
    assert!(conflicts[0].conflict);
    assert_eq!(
        lib.append_journal_block(session.clone(), date.into(), changed_id, "تغییر وضعیت".into(), true),
        Err(GraphError::Conflict),
    );
    assert_eq!(lib.list_journal_drafts(session.clone()).unwrap().len(), 1);
}

#[test]
fn journal_todo_draft_clears_only_after_acknowledged_todo_survives_reopen() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "Lost Todo ack".into()).unwrap().active.unwrap();
    let session = a.session_id;
    let id = Uuid::new_v4().to_string();
    let date = "2026-12-02";
    let draft = lib.capture_journal_draft(session.clone(), id.clone(), date.into(), MIXED.into(), true).unwrap();
    lib.append_journal_block(session.clone(), date.into(), id.clone(), MIXED.into(), true).unwrap();
    // Block and Todo committed, but cleanup was not acknowledged.
    drop(lib);

    let lib = library(&dir);
    let a = lib.open_graph(None, a.note.graph_id).unwrap().active.unwrap();
    assert!(lib.list_journal_drafts(a.session_id.clone()).unwrap().is_empty());
    lib.append_journal_block(a.session_id.clone(), date.into(), id.clone(), MIXED.into(), true).unwrap();
    let journal = lib.workspace_journal(a.session_id.clone(), date.into()).unwrap().unwrap();
    assert_eq!(journal.blocks.len(), 1);
    assert_eq!(journal.blocks[0].id, id);
    assert_eq!(journal.blocks[0].content, MIXED);
    assert_eq!(journal.blocks[0].task_status.as_deref(), Some("todo"));
    assert!(lib.workspace_journal(a.session_id.clone(), "2026-12-03".into()).unwrap().is_none());
    assert!(lib.list_journal_drafts(a.session_id.clone()).unwrap().is_empty());
    lib.discard_journal_draft(a.session_id, id, draft.version).unwrap();
}

#[test]
fn journal_recovery_preserves_conflicting_text_and_clears_an_erased_draft() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "Journal".into()).unwrap().active.unwrap();
    let session = a.session_id;
    let date = "2026-12-03";
    let erased = Uuid::new_v4().to_string();
    lib.capture_journal_draft(session.clone(), erased.clone(), date.into(), "cleared".into(), false).unwrap();
    lib.capture_journal_draft(session.clone(), erased, date.into(), String::new(), false).unwrap();

    let id = Uuid::new_v4().to_string();
    let draft = lib.capture_journal_draft(session.clone(), id.clone(), date.into(), MIXED.into(), false).unwrap();
    lib.append_journal_block(session.clone(), date.into(), id.clone(), MIXED.into(), false).unwrap();
    lib.with_library(|state| state.active(&session)?.session.with_open(|open| {
        open.editor.graph_mut().delete_block(parse_id(&id)?)?;
        Ok(())
    })).unwrap();

    let recovered = lib.list_journal_drafts(session.clone()).unwrap();
    assert_eq!(recovered, [StoredJournalDraft { conflict: true, ..draft.clone() }]);
    assert_eq!(lib.append_journal_block(session.clone(), date.into(), id.clone(), MIXED.into(), false), Err(GraphError::Conflict));
    lib.discard_journal_draft(session.clone(), id, draft.version).unwrap();
    assert!(lib.list_journal_drafts(session.clone()).unwrap().is_empty());
    assert!(lib.workspace_journal(session, date.into()).unwrap().unwrap().blocks.is_empty());
}

#[test]
fn journal_edit_preserves_links_and_recovers_exact_retries_without_overwriting_newer_text() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Edit".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let date = "2026-12-04";
    let block = Uuid::new_v4().to_string();
    let old_text = "سلام [[Android Foundation]]";
    lib.append_journal_block(session.clone(), date.into(), block.clone(), old_text.into(), false).unwrap();
    let outline = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    let base = BlockSnapshot { id: crate::BlockId { value: block.clone() }, content: old_text.into(), revision: outline.blocks[0].revision };
    let new_text = format!("{old_text} امروز");
    let captured = lib.capture_journal_edit(session.clone(), outline.page.id.clone(), base.clone(), new_text.clone()).unwrap();
    assert_eq!(lib.list_journal_edits(session.clone()).unwrap()[0].date.as_deref(), Some(date));
    assert_eq!(lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap().blocks[0].content, old_text);
    let saved = lib.save_journal_edit(session.clone(), date.into(), base.clone(), new_text.clone()).unwrap();
    assert_eq!(lib.save_journal_edit(session.clone(), date.into(), base.clone(), new_text.clone()).unwrap(), saved);
    assert_eq!(saved.revision, base.revision + 1);
    let after = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    assert_eq!(after.blocks[0].links, outline.blocks[0].links);
    assert_eq!(after.blocks[0].revision, saved.revision);
    assert!(lib.list_journal_edits(session.clone()).unwrap().is_empty());
    lib.discard_journal_edit(session.clone(), captured).unwrap();

    let local = lib.capture_journal_edit(session.clone(), outline.page.id.clone(), saved.clone(), "draft only".into()).unwrap();
    let other = lib.save_journal_edit(session.clone(), date.into(), saved.clone(), "new persisted value".into()).unwrap();
    assert_eq!(lib.save_journal_edit(session.clone(), date.into(), saved, local.content.clone()), Err(GraphError::Conflict));
    drop(lib);

    let lib = library(&dir);
    let active = lib.open_graph(None, active.note.graph_id).unwrap().active.unwrap();
    let recovered = lib.list_journal_edits(active.session_id.clone()).unwrap();
    assert_eq!(recovered.len(), 1);
    assert!(recovered[0].conflict);
    assert_eq!(recovered[0].content, local.content);
    let latest = lib.workspace_journal(active.session_id.clone(), date.into()).unwrap().unwrap();
    assert_eq!(latest.blocks[0].content, other.content);
    assert_eq!(latest.blocks[0].revision, other.revision);
    let b = lib.create_graph(Some(active.session_id.clone()), "Other".into()).unwrap().active.unwrap();
    assert!(lib.list_journal_edits(b.session_id).unwrap().is_empty());
    assert!(matches!(lib.list_journal_edits(active.session_id), Err(GraphError::StaleSession)));
}

#[test]
fn graph_switch_restores_each_journals_undo_and_redo_with_a_new_lease() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let date = "2026-12-17";
    let id = Uuid::new_v4().to_string();
    let a = lib.create_graph(None, "A".into()).unwrap().active.unwrap();
    lib.append_journal_block(a.session_id.clone(), date.into(), id.clone(), "before".into(), false).unwrap();
    let base = BlockSnapshot { id: crate::BlockId { value: id.clone() }, content: "before".into(), revision: 0 };
    let saved = lib.save_journal_edit(a.session_id.clone(), date.into(), base, MIXED.into()).unwrap();
    let undone = lib.undo_journal_change(a.session_id.clone(), date.into()).unwrap().outline;
    assert!(undone.can_undo && undone.can_redo);
    assert_eq!(undone.blocks[0].content, "before");
    lib.ensure_workspace_journal(a.session_id.clone(), "2026-12-18".into()).unwrap();

    // Even the same date and block UUID in B have independent stacks.
    let b = lib.create_graph(Some(a.session_id.clone()), "B".into()).unwrap().active.unwrap();
    lib.append_journal_block(b.session_id.clone(), date.into(), id, "B only".into(), false).unwrap();
    let other = lib.workspace_journal(b.session_id.clone(), date.into()).unwrap().unwrap();
    assert!(other.can_undo && !other.can_redo);
    let again = lib.open_graph(Some(b.session_id.clone()), a.note.graph_id).unwrap().active.unwrap();
    assert_ne!(again.session_id, a.session_id);
    assert_eq!(lib.redo_journal_change(a.session_id.clone(), date.into()), Err(GraphError::StaleSession));
    assert!(matches!(lib.list_drafts(a.session_id), Err(GraphError::StaleSession)));
    assert_eq!(lib.undo_journal_change(b.session_id, date.into()), Err(GraphError::StaleSession));
    let empty = lib.workspace_journal(again.session_id.clone(), "2026-12-18".into()).unwrap().unwrap();
    assert!(!empty.can_undo && !empty.can_redo);
    assert_eq!(lib.workspace_journal(again.session_id.clone(), date.into()).unwrap(), Some(undone));
    let redo = lib.redo_journal_change(again.session_id.clone(), date.into()).unwrap().outline;
    assert_eq!(redo.blocks[0].content, MIXED);
    assert!(redo.blocks[0].revision > saved.revision);
    assert_eq!(lib.save_journal_edit(again.session_id.clone(), date.into(), saved, "stale".into()), Err(GraphError::Conflict));
    let back = lib.open_graph(Some(again.session_id), b.note.graph_id).unwrap().active.unwrap();
    assert_eq!(lib.workspace_journal(back.session_id, date.into()).unwrap(), Some(other));
}

#[test]
fn history_eviction_is_lru_and_explicit_close_only_forgets_the_active_editor() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let date = "2026-12-17";
    let create = |source, name: &str| {
        let graph = lib.create_graph(source, name.into()).unwrap().active.unwrap();
        lib.append_journal_block(graph.session_id.clone(), date.into(), Uuid::new_v4().to_string(), name.into(), false).unwrap();
        graph
    };
    let read = |session| lib.workspace_journal(session, date.into()).unwrap().unwrap();
    let a = create(None, "A");
    let b = create(Some(a.session_id), "B");
    let c = create(Some(b.session_id), "C");
    let a = lib.open_graph(Some(c.session_id), a.note.graph_id).unwrap().active.unwrap();
    assert!(read(a.session_id.clone()).can_undo);
    let d = create(Some(a.session_id), "D"); // B, not the recently reused A, is evicted.
    let b = lib.open_graph(Some(d.session_id), b.note.graph_id).unwrap().active.unwrap();
    let cold = read(b.session_id.clone());
    assert!(!cold.can_undo && !cold.can_redo);
    assert_eq!(cold.blocks[0].content, "B");
    let a = lib.open_graph(Some(b.session_id), a.note.graph_id).unwrap().active.unwrap();
    assert!(read(a.session_id.clone()).can_undo);
    lib.close_graph(a.session_id).unwrap();
    let a = lib.open_graph(None, a.note.graph_id).unwrap().active.unwrap();
    assert!(!read(a.session_id.clone()).can_undo);
    let d = lib.open_graph(Some(a.session_id), d.note.graph_id).unwrap().active.unwrap();
    assert!(read(d.session_id).can_undo);
}

#[test]
fn active_journal_history_keeps_other_drafts_and_uses_the_replayed_revision() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "History".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let create = |date: &str| {
        let id = Uuid::new_v4().to_string();
        lib.append_journal_block(session.clone(), date.into(), id.clone(), "before".into(), false).unwrap();
        let day = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
        (day.page.id, BlockSnapshot { id: crate::BlockId { value: id }, content: "before".into(), revision: day.blocks[0].revision })
    };
    let date = "2026-12-17";
    let (_, base) = create(date);
    let (other_page, other) = create("2026-12-18");
    let draft = lib.capture_journal_edit(session.clone(), other_page, other, "ذخیره نشده".into()).unwrap();
    let saved = lib.save_journal_edit(session.clone(), date.into(), base.clone(), MIXED.into()).unwrap();
    let undo = lib.undo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(undo.outline.blocks[0].content, base.content);
    assert!(undo.outline.can_redo);
    let redo = lib.redo_journal_change(session.clone(), date.into()).unwrap();
    let row = &redo.outline.blocks[0];
    assert_eq!(row.content, saved.content);
    assert!(row.revision > saved.revision);
    let current = BlockSnapshot { revision: row.revision, ..saved };
    lib.save_journal_edit(session.clone(), date.into(), current, "continued".into()).unwrap();
    // Listing resolves the owning journal date; capture only knows the page ID.
    assert!(lib.list_journal_edits(session.clone()).unwrap() == [StoredJournalEdit {
        date: Some("2026-12-18".into()), ..draft
    }]);
}

#[test]
fn journal_outline_actions_move_subtrees_and_insert_an_editable_sibling() {
    use crate::JournalBlockAction::*;
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Outline".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let date = "2026-12-06";
    let (a, b, c) = (Uuid::new_v4().to_string(), Uuid::new_v4().to_string(), Uuid::new_v4().to_string());
    for (id, content) in [(&a, "A"), (&b, "سلام [[Android Foundation]]"), (&c, "C")] {
        lib.append_journal_block(session.clone(), date.into(), id.clone(), content.into(), false).unwrap();
    }
    let apply = |id: &str, action| lib.change_journal_structure(session.clone(), date.into(), id.into(), action).unwrap();
    let get = |outline: &WorkspaceOutline, id: &str| outline.blocks.iter().find(|block| block.id == id).unwrap().clone();
    let indented = apply(&b, Indent);
    assert_eq!(get(&indented.outline, &b).parent_id, Some(a.clone()));
    let inserted = apply(&b, InsertAfter);
    let child = inserted.focus_id;
    assert_ne!(child, b);
    assert_eq!(get(&inserted.outline, &child).parent_id, Some(a.clone()));
    assert_eq!(get(&inserted.outline, &child).content, "");
    let moved = apply(&a, MoveDown);
    let root_ids = |outline: &WorkspaceOutline| outline.blocks.iter()
        .filter(|block| block.parent_id.is_none()).map(|block| block.id.clone()).collect::<Vec<_>>();
    assert_eq!(root_ids(&moved.outline), [c.clone(), a.clone()]);
    assert_eq!(get(&moved.outline, &b).parent_id, Some(a.clone()));
    assert_eq!(get(&moved.outline, &b).links, get(&indented.outline, &b).links);
    let promoted = apply(&b, Outdent);
    assert_eq!(root_ids(&promoted.outline), [c.clone(), a.clone(), b.clone()]);
    let raised = apply(&b, MoveUp);
    assert_eq!(root_ids(&raised.outline), [c, b, a]);
    assert!(matches!(lib.change_journal_structure(session.clone(), "2026-12-05".into(), child, MoveUp), Err(GraphError::NotFound)));
    assert_eq!(lib.workspace_journal(session, date.into()).unwrap(), Some(raised.outline));
}

#[test]
fn mobile_habit_outcomes_replay_persist_and_stay_in_their_graph() {
    use super::habits::{MobileHabitChange::*, ReportKind};
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let a = lib.create_graph(None, "Habits A".into()).unwrap().active.unwrap();
    let session = a.session_id.clone();
    let positive = Uuid::new_v4().to_string();
    let negative = Uuid::new_v4().to_string();
    let create = |id: &str, days| Create { id:id.into(), name:"نمونه".into(), zone:"Asia/Tehran".into(),
        anchor: 1_700_000_000, days, after_completion:true };
    let write = |change| lib.change_mobile_habit(session.clone(), change);
    assert!(!lib.mobile_habits(session.clone(), false, None).unwrap().enabled);
    assert!(write(create(&positive, Some(1))).is_err());
    write(Enable { enabled: true }).unwrap();
    write(create(&positive, Some(1))).unwrap();
    write(create(&negative, None)).unwrap();
    assert!(lib.mobile_habit_reports(session.clone(), negative.clone(), None).unwrap().is_empty());
    let at = 1_700_000_100;
    for (habit, kind, since) in [(&positive, ReportKind::Completion, None), (&negative, ReportKind::Lapse, None),
        (&negative, ReportKind::Confirmation, Some(at-3600))] {
        let change = Report { id:Uuid::new_v4().to_string(), habit:habit.clone(), kind, at, since };
        write(change.clone()).unwrap();
        write(change).unwrap();
    }
    let rows = lib.mobile_habits(session.clone(), false, None).unwrap().rows;
    let row = rows.iter().find(|r| r.id == positive).unwrap();
    assert_eq!(row.next, Some(at + 86_400));
    assert_eq!(row.due, Some(true));
    write(Archive { habit:positive.clone(), revision:row.revision, archived:true }).unwrap();
    let archived = lib.mobile_habits(session.clone(), true, None).unwrap().rows;
    assert_eq!(archived.len(), 1);
    assert_eq!(archived[0].id, positive);
    write(Archive { habit:positive.clone(), revision:archived[0].revision, archived:false }).unwrap();
    let events = lib.mobile_habit_reports(session.clone(), negative.clone(), None).unwrap();
    assert_eq!(events.len(), 2);
    assert!(events.iter().any(|e| e.kind == ReportKind::Confirmation && e.since == Some(at-3600) && e.until == Some(at)));
    let event = &events[0];
    write(Correct { event:event.id.clone(), revision:event.revision, voided:true }).unwrap();
    write(Enable { enabled:false }).unwrap();
    assert!(lib.mobile_habit_reports(session.clone(), positive.clone(), None).is_err());
    write(Enable { enabled:true }).unwrap();
    let b = lib.create_graph(Some(session.clone()), "Habits B".into()).unwrap().active.unwrap();
    assert!(matches!(lib.mobile_habits(session, false, None), Err(GraphError::StaleSession)));
    assert!(!lib.mobile_habits(b.session_id.clone(), false, None).unwrap().enabled);
    lib.change_mobile_habit(b.session_id.clone(), Enable { enabled:true }).unwrap();
    assert!(lib.mobile_habits(b.session_id, false, None).unwrap().rows.is_empty());
    lib.close_library();
    let lib = library(&dir);
    let a = lib.open_graph(None, a.note.graph_id).unwrap().active.unwrap();
    assert_eq!(lib.mobile_habit_reports(a.session_id.clone(), positive, None).unwrap().len(), 1);
    assert!(lib.mobile_habit_reports(a.session_id, negative, None).unwrap().iter().any(|e| e.voided));
}

#[test]
fn mobile_scheduled_habits_respects_cutoff_and_graph_session() {
    use super::habits::MobileHabitChange::*;
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let session = lib.create_graph(None, "Journal A".into()).unwrap().active.unwrap().session_id;
    let query = |session, evaluated_at| lib.mobile_scheduled_habits(session, 86_400, 172_800, evaluated_at);
    let disabled = query(session.clone(), 86_400).unwrap();
    assert!(disabled.rows.is_empty() && !disabled.truncated);
    let id = Uuid::new_v4().to_string();
    lib.change_mobile_habit(session.clone(), Enable { enabled: true }).unwrap();
    lib.change_mobile_habit(session.clone(), Create {
        id: id.clone(), name: "نمونه".into(), zone: "UTC".into(), anchor: 0,
        days: Some(1), after_completion: false,
    }).unwrap();

    for (cutoff, due) in [(86_399, false), (86_400, true)] {
        let result = query(session.clone(), cutoff).unwrap();
        assert!(!result.truncated);
        assert_eq!(result.rows.len(), 1);
        let row = &result.rows[0];
        assert_eq!((&row.id, row.name.as_str(), row.occurrence, row.due), (&id, "نمونه", 86_400, due));
    }
    assert!(matches!(query(session.clone(), 172_800), Err(GraphError::Invalid)));
    lib.change_mobile_habit(session.clone(), Enable { enabled: false }).unwrap();
    assert!(query(session.clone(), 86_400).unwrap().rows.is_empty());

    let other = lib.create_graph(Some(session.clone()), "Journal B".into()).unwrap().active.unwrap().session_id;
    assert!(matches!(query(session, 86_400), Err(GraphError::StaleSession)));
    lib.change_mobile_habit(other.clone(), Enable { enabled: true }).unwrap();
    assert!(query(other, 86_400).unwrap().rows.is_empty());
}

#[test]
fn journal_empty_leaf_removal_undo_redo_and_related_pages_are_grouped() {
    use crate::JournalBlockAction::*;
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Related".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let date = "2026-12-12";
    assert!(matches!(lib.create_workspace_page(session.clone(), "  ".into()), Err(GraphError::Invalid)));
    let target = lib.create_workspace_page(session.clone(), "Related Target".into()).unwrap();
    assert_eq!(target.title, "Related Target");
    assert_eq!(target.journal_date, None);
    let source = "[[related target]] and [[Related Target]]";
    lib.append_journal_block(session.clone(), date.into(), Uuid::new_v4().to_string(), source.into(), false).unwrap();
    let related = lib.workspace_related_pages(session.clone(), target.id.clone()).unwrap();
    assert_eq!(related.len(), 1);
    assert_eq!(related[0].page.journal_date.as_deref(), Some(date));
    assert_eq!(related[0].blocks.len(), 1);
    assert_eq!(related[0].blocks[0].content, source);
    assert!(lib.workspace_related_pages(session.clone(), target.id.clone()).unwrap()[0]
        .page.id.ne(&target.id));
    assert!(lib.workspace_related_pages(session.clone(), "bad".into()).is_err());

    let first = Uuid::new_v4().to_string();
    let second = Uuid::new_v4().to_string();
    lib.start_journal_line(session.clone(), date.into(), first.clone()).unwrap();
    lib.start_journal_line(session.clone(), date.into(), second.clone()).unwrap();
    lib.set_journal_todo(session.clone(), date.into(), second.clone(), true).unwrap();
    let removed = lib.change_journal_structure(session.clone(), date.into(), second.clone(), RemoveEmpty).unwrap();
    assert_eq!(removed.focus_id, first);
    assert_eq!(removed.outline.blocks.len(), 2); // source + first empty
    assert!(removed.outline.can_undo);
    let undone = lib.undo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(undone.outline.blocks.len(), 3);
    let restored = undone.outline.blocks.iter().find(|block| block.id == second).unwrap();
    assert_eq!(restored.task_status.as_deref(), Some("todo"));
    assert!(undone.outline.can_redo);
    let redone = lib.redo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(redone.outline.blocks.len(), 2);
    assert!(!redone.outline.can_redo);
    let todo = lib.set_journal_todo(session.clone(), date.into(), first.clone(), true).unwrap();
    assert_eq!(todo.outline.blocks.iter().find(|block| block.id == first).unwrap().task_status.as_deref(), Some("todo"));

    // The sole empty TODO on a day becomes a plain empty bullet in place so
    // focus, block identity and undo/redo of task status are preserved.
    let solo_date = "2026-12-13";
    let solo = Uuid::new_v4().to_string();
    lib.start_journal_line(session.clone(), solo_date.into(), solo.clone()).unwrap();
    lib.set_journal_todo(session.clone(), solo_date.into(), solo.clone(), true).unwrap();
    let cleared = lib.change_journal_structure(session.clone(), solo_date.into(), solo.clone(), RemoveEmpty).unwrap();
    assert_eq!(cleared.focus_id, solo);
    assert_eq!(cleared.outline.blocks.len(), 1);
    assert_eq!(cleared.outline.blocks[0].id, solo);
    assert_eq!(cleared.outline.blocks[0].task_status, None);
    assert!(cleared.outline.can_undo);
    let restored_status = lib.undo_journal_change(session.clone(), solo_date.into()).unwrap();
    assert_eq!(restored_status.outline.blocks.len(), 1);
    assert_eq!(restored_status.outline.blocks[0].id, solo);
    assert_eq!(restored_status.outline.blocks[0].task_status.as_deref(), Some("todo"));
    assert!(restored_status.outline.can_redo);
    let cleared_again = lib.redo_journal_change(session.clone(), solo_date.into()).unwrap();
    assert_eq!(cleared_again.outline.blocks[0].id, solo);
    assert_eq!(cleared_again.outline.blocks[0].task_status, None);
}

#[test]
fn related_pages_sort_ordinary_before_newest_journals() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let session = lib.create_graph(None, "Related order".into()).unwrap().active.unwrap().session_id;
    let target = lib.create_workspace_page(session.clone(), "Order Target".into()).unwrap();
    let ordinary = lib.create_workspace_page(session.clone(), "Alpha Note".into()).unwrap();
    let ordinary_block = Uuid::new_v4().to_string();
    let scope = format!("page:{}", ordinary.id);
    let started = lib.start_journal_line(session.clone(), scope.clone(), ordinary_block.clone()).unwrap();
    let base = &started.outline.blocks[0];
    let saved = lib.save_journal_edit(session.clone(), scope, crate::BlockSnapshot {
        id: crate::BlockId { value: ordinary_block }, content: base.content.clone(), revision: base.revision,
    }, "[[order target]]".into()).unwrap();
    assert_eq!(saved.content, "[[order target]]");
    for date in ["2026-12-10", "2026-12-12"] {
        lib.append_journal_block(session.clone(), date.into(), Uuid::new_v4().to_string(), "[[order target]]".into(), false).unwrap();
    }
    let related = lib.workspace_related_pages(session.clone(), target.id.clone()).unwrap();
    assert_eq!(related.iter().map(|row| row.page.title.as_str()).collect::<Vec<_>>(),
        vec!["Alpha Note", "2026-12-12", "2026-12-10"]);
    assert_eq!(related[0].page.journal_date, None);
    assert_eq!(related[1].page.journal_date.as_deref(), Some("2026-12-12"));
    assert_eq!(related[2].page.journal_date.as_deref(), Some("2026-12-10"));
}

#[test]
fn journal_split_uses_utf16_offsets_preserves_metadata_links_and_history() {
    use crate::{JournalTaskPriority::*, JournalTaskState::*};
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Split".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let date = "2026-12-12";
    let target = lib.create_workspace_page(session.clone(), "Split Target".into()).unwrap();
    let text = "سلام😀دنیا [[Split Target]]";
    let id = Uuid::new_v4().to_string();
    lib.append_journal_block(session.clone(), date.into(), id.clone(), text.into(), false).unwrap();
    lib.set_journal_task_state(session.clone(), date.into(), id.clone(), Done).unwrap();
    lib.set_journal_task_priority(session.clone(), date.into(), id.clone(), Some(High)).unwrap();
    let before = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    assert_eq!(before.blocks.len(), 1);
    assert_eq!(before.blocks[0].links.len(), 1);

    for (start, end) in [(6u32, 4u32), (5, 5), (0, u32::MAX), (u32::MAX, u32::MAX)] {
        assert!(matches!(
            lib.split_journal_block(session.clone(), date.into(), id.clone(), start, end),
            Err(GraphError::Invalid),
        ));
        assert_eq!(lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap(), before);
    }

    let split = lib.split_journal_block(session.clone(), date.into(), id.clone(), 6, 6).unwrap();
    let new_id = split.focus_id.clone();
    assert_ne!(new_id, id);
    let roots: Vec<_> = split.outline.blocks.iter()
        .filter(|b| b.parent_id.is_none()).map(|b| b.id.clone()).collect();
    assert_eq!(roots, vec![id.clone(), new_id.clone()]);
    let original = split.outline.blocks.iter().find(|b| b.id == id).unwrap();
    let suffix = split.outline.blocks.iter().find(|b| b.id == new_id).unwrap();
    assert_eq!(original.content, "سلام😀");
    assert_eq!(original.task_status.as_deref(), Some("done"));
    assert_eq!(original.task_priority, Some(High));
    assert!(original.links.is_empty());
    assert_eq!(suffix.content, "دنیا [[Split Target]]");
    assert_eq!(suffix.task_status, None);
    assert_eq!(suffix.task_priority, None);
    assert_eq!(suffix.links.len(), 1);
    assert_eq!(suffix.links[0].page_id, target.id);
    assert_eq!((suffix.links[0].start_utf16, suffix.links[0].end_utf16), (5, 21));
    assert!(split.outline.can_undo);

    let undone = lib.undo_journal_change(session.clone(), date.into()).unwrap();
    let restored = undone.outline.blocks.iter().find(|b| b.id == id).unwrap();
    assert_eq!(restored.content, text);
    assert_eq!(restored.task_status.as_deref(), Some("done"));
    assert_eq!(restored.task_priority, Some(High));
    assert_eq!(restored.links.len(), 1);
    assert_eq!(restored.links[0].page_id, target.id);
    assert_eq!(undone.outline.blocks.len(), 1);
    assert!(undone.outline.can_redo);

    let redone = lib.redo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(redone.focus_id, new_id);
    assert_eq!(redone.outline.blocks.iter().find(|b| b.id == id).unwrap().content, "سلام😀");
    assert_eq!(redone.outline.blocks.iter().find(|b| b.id == new_id).unwrap().content, "دنیا [[Split Target]]");

    // Right-to-left text splits at exact UTF-16 offsets without reordering.
    let rtl_date = "2026-12-13";
    let rtl_id = Uuid::new_v4().to_string();
    let rtl = "یادداشت امروز";
    lib.append_journal_block(session.clone(), rtl_date.into(), rtl_id.clone(), rtl.into(), false).unwrap();
    let rtl_split = lib.split_journal_block(session.clone(), rtl_date.into(), rtl_id.clone(), 8, 8).unwrap();
    let rtl_original = rtl_split.outline.blocks.iter().find(|b| b.id == rtl_id).unwrap();
    let rtl_suffix = rtl_split.outline.blocks.iter().find(|b| b.id == rtl_split.focus_id).unwrap();
    assert_eq!(rtl_original.content, "یادداشت ");
    assert_eq!(rtl_suffix.content, "امروز");
}

#[test]
fn journal_insert_before_places_empty_sibling_before_original_at_root_and_nested() {
    use crate::{JournalBlockAction::*, JournalTaskPriority::*, JournalTaskState::*};
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let session = lib.create_graph(None, "Insert before".into()).unwrap().active.unwrap().session_id;
    let date = "2026-12-14";
    let first = Uuid::new_v4().to_string();
    let next = Uuid::new_v4().to_string();
    lib.append_journal_block(session.clone(), date.into(), first.clone(), "first".into(), false).unwrap();
    lib.append_journal_block(session.clone(), date.into(), next.clone(), "next".into(), false).unwrap();
    lib.change_journal_indent(session.clone(), date.into(), vec![next.clone()], true).unwrap();
    lib.set_journal_task_state(session.clone(), date.into(), first.clone(), Todo).unwrap();
    lib.set_journal_task_priority(session.clone(), date.into(), first.clone(), Some(Medium)).unwrap();
    let original_before = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap()
        .blocks.into_iter().find(|b| b.id == first).unwrap();

    assert!(matches!(
        lib.change_journal_structure(session.clone(), date.into(), Uuid::new_v4().to_string(), InsertBefore),
        Err(GraphError::NotFound),
    ));

    let nested = lib.change_journal_structure(session.clone(), date.into(), next.clone(), InsertBefore).unwrap();
    let nested_new = nested.focus_id.clone();
    assert_ne!(nested_new, next);
    let children: Vec<_> = nested.outline.blocks.iter()
        .filter(|b| b.parent_id.as_deref() == Some(first.as_str()))
        .map(|b| b.id.clone()).collect();
    assert_eq!(children, vec![nested_new.clone(), next.clone()]);
    let inserted = nested.outline.blocks.iter().find(|b| b.id == nested_new).unwrap();
    assert_eq!(inserted.content, "");
    assert_eq!(inserted.parent_id.as_deref(), Some(first.as_str()));
    assert_eq!(inserted.task_status, None);
    assert_eq!(inserted.task_priority, None);
    let original = nested.outline.blocks.iter().find(|b| b.id == first).unwrap();
    assert_eq!(original.content, original_before.content);
    assert_eq!(original.task_status, original_before.task_status);
    assert_eq!(original.task_priority, original_before.task_priority);

    let root = lib.change_journal_structure(session.clone(), date.into(), first.clone(), InsertBefore).unwrap();
    assert_ne!(root.focus_id, first);
    let roots: Vec<_> = root.outline.blocks.iter()
        .filter(|b| b.parent_id.is_none()).map(|b| b.id.clone()).collect();
    assert_eq!(roots, vec![root.focus_id.clone(), first.clone()]);
    assert_eq!(root.outline.blocks.iter().find(|b| b.id == root.focus_id).unwrap().content, "");

    let undone = lib.undo_journal_change(session.clone(), date.into()).unwrap();
    assert!(undone.outline.blocks.iter().all(|b| b.id != root.focus_id));
    let redone = lib.redo_journal_change(session.clone(), date.into()).unwrap();
    let redone_roots: Vec<_> = redone.outline.blocks.iter()
        .filter(|b| b.parent_id.is_none()).map(|b| b.id.clone()).collect();
    assert_eq!(redone_roots, vec![root.focus_id.clone(), first]);
}

#[test]
fn journal_task_assignment_and_priority_persist_and_clear_without_changing_text() {
    use crate::{JournalTaskPriority::*, JournalTaskState::*};
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Tasks".into()).unwrap().active.unwrap();
    let date = "2026-12-10";
    let id = Uuid::new_v4().to_string();
    let title = "مرور یادداشت";
    let session = active.session_id.clone();
    lib.append_journal_block(session.clone(), date.into(), id.clone(), title.into(), false).unwrap();
    let set = |status| lib.set_journal_task_state(session.clone(), date.into(), id.clone(), status).unwrap().outline.blocks.remove(0);
    let priority = |value| lib.set_journal_task_priority(session.clone(), date.into(), id.clone(), value);
    assert!(matches!(priority(Some(Low)), Err(GraphError::Invalid)));
    assert_eq!(set(Todo).task_status.as_deref(), Some("todo"));
    assert_eq!(priority(Some(Medium)).unwrap().outline.blocks[0].task_priority, Some(Medium));
    assert_eq!(priority(Some(High)).unwrap().outline.blocks[0].task_priority, Some(High));
    assert_eq!(set(Done).task_status.as_deref(), Some("done"));
    let completed = set(Done);
    assert_eq!(completed.task_status.as_deref(), Some("done"));
    assert_eq!(completed.content, title);
    assert_eq!(completed.task_priority, Some(High));
    drop(lib);

    let lib = library(&dir);
    let active = lib.open_graph(None, active.note.graph_id).unwrap().active.unwrap();
    let session = active.session_id;
    let read = || lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap().blocks.remove(0);
    assert_eq!(read(), completed);
    let cleared = lib.set_journal_task_priority(session.clone(), date.into(), id.clone(), None).unwrap();
    assert_eq!(cleared.outline.blocks[0].task_priority, None);
    assert_eq!(read().task_priority, None);
    assert_eq!(read().task_status.as_deref(), Some("done"));
    assert_eq!(read().content, title);
    assert_eq!(read().id, id);
}

#[test]
fn journal_task_undo_restores_exact_status_and_rejects_stale_changes() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let session = lib.create_graph(None, "Undo".into()).unwrap().active.unwrap().session_id;
    let date = "2026-12-10";
    let id = Uuid::new_v4().to_string();
    let child_text = "سلام GraphDesk";
    lib.append_journal_block(session.clone(), date.into(), id.clone(), child_text.into(), false).unwrap();
    let change = |expected: Option<&str>, status: Option<&str>| lib.change_journal_task_status(
        session.clone(), date.into(), id.clone(), expected.map(str::to_owned), status.map(str::to_owned),
    );
    assert_eq!(change(None, Some("done")).unwrap().outline.blocks[0].task_status.as_deref(), Some("done"));
    assert_eq!(change(Some("done"), None).unwrap().outline.blocks[0].task_status, None);
    change(None, Some("doing")).unwrap();
    change(Some("doing"), Some("done")).unwrap();
    assert!(matches!(change(Some("todo"), Some("doing")), Err(GraphError::Conflict)));
    let restored = change(Some("done"), Some("doing")).unwrap().outline.blocks.remove(0);
    assert_eq!(restored.task_status.as_deref(), Some("doing"));
    assert_eq!(restored.content, child_text);
    assert_eq!(restored.id, id);
}

#[test]
fn journal_tracked_day_uses_the_current_graph_session() {
    use crate::TimeTrackingChange::*;
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let request = || Uuid::new_v4().to_string();
    let a = lib.create_graph(None, "A".into()).unwrap().active.unwrap();
    let activity = request();
    lib.write_time_tracking(a.session_id.clone(), activity.clone(), AddActivity { name: "Writing".into() }).unwrap();
    lib.write_time_tracking(a.session_id.clone(), request(), AddInterval {
        activity_id: activity, start_ms: 100, end_ms: Some(200),
    }).unwrap();
    let day = lib.read_tracked_day(a.session_id.clone(), 0, 1000, true).unwrap();
    assert_eq!(day.total_ms, 100);
    assert_eq!(day.intervals[0].name, "Writing");

    let b = lib.create_graph(Some(a.session_id.clone()), "B".into()).unwrap().active.unwrap();
    assert_eq!(lib.read_tracked_day(a.session_id, 0, 1000, true), Err(GraphError::StaleSession));
    let empty = lib.read_tracked_day(b.session_id.clone(), 0, 1000, false).unwrap();
    assert_eq!(empty.total_ms, 0);
    assert!(empty.intervals.is_empty());
    let a = lib.open_graph(Some(b.session_id), a.note.graph_id).unwrap().active.unwrap();
    assert_eq!(lib.read_tracked_day(a.session_id, 0, 1000, true).unwrap(), day);
}


#[test]
fn workspace_page_catalog_reads_creation_seconds_without_mutating_the_graph() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Pages".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let ordinary = lib.create_workspace_page(session.clone(), "2026-12-29".into()).unwrap();
    let older = lib.create_workspace_page(session.clone(), "Edited later".into()).unwrap();
    let historical = lib.ensure_workspace_journal(session.clone(), "2001-01-01".into()).unwrap();

    // Never bypass the Schema 17 writer fence, even in a disposable graph.
    // Read the independently stored timestamps and observe library commits via data_version.
    let db = rusqlite::Connection::open_with_flags(
        entry_path(&dir, &active.note.graph_id), rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY,
    ).unwrap();
    let version = || db.query_row("PRAGMA data_version", [], |row| row.get::<_, i64>(0)).unwrap();
    let before = version();
    let pages = lib.workspace_pages(session.clone()).unwrap();
    let entries = lib.workspace_page_catalog(session.clone()).unwrap();
    assert_eq!(entries.len(), pages.len());
    assert_eq!(entries.iter().find(|entry| entry.page.id == historical.id).unwrap().page.journal_date.as_deref(),
        Some("2001-01-01"));
    assert_eq!(entries.iter().find(|entry| entry.page.id == ordinary.id).unwrap().page.journal_date, None);
    assert!(entries.iter().any(|entry| entry.page == older));
    for page in &pages {
        let entry = entries.iter().find(|entry| entry.page.id == page.id).unwrap();
        assert_eq!(&entry.page, page);
        let stored: i64 = db.query_row("SELECT created_at FROM pages WHERE id=?1", [&page.id],
            |row| row.get(0)).unwrap();
        assert_eq!(entry.created_at, Some(stored));
    }
    assert!(entries.windows(2).all(|pair| {
        pair[0].created_at > pair[1].created_at ||
            (pair[0].created_at == pair[1].created_at && pair[0].page.id < pair[1].page.id)
    }));
    assert_eq!(lib.workspace_page_catalog(session.clone()).unwrap(), entries);
    assert_eq!(lib.workspace_pages(session.clone()).unwrap(), pages);
    assert_eq!(version(), before);
    drop(db);

    lib.create_graph(Some(session.clone()), "Other".into()).unwrap();
    assert_eq!(lib.workspace_page_catalog(session), Err(GraphError::StaleSession));
}

#[test]
fn slash_pages_create_ancestors_read_descendants_and_isolate_graphs() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Hierarchy".into()).unwrap().active.unwrap();
    let graph_id = active.note.graph_id.clone();
    let session = active.session_id;
    let target = lib.create_workspace_page(session.clone(), "  Project / Mobile  ".into()).unwrap();
    assert_eq!(target.title, "Project/Mobile");
    assert_eq!(target.journal_date, None);
    let pages = lib.workspace_pages(session.clone()).unwrap();
    let titles: Vec<_> = pages.iter().map(|page| page.title.as_str()).collect();
    assert_eq!(titles, vec!["Android Foundation", "Project", "Project/Mobile"]);
    assert!(matches!(lib.create_workspace_page(session.clone(), "project/mobile".into()), Err(GraphError::Conflict)));
    assert!(matches!(lib.create_workspace_page(session.clone(), "Project//Mobile".into()), Err(GraphError::Invalid)));
    let desktop = lib.create_workspace_page(session.clone(), "Project/Desktop".into()).unwrap();
    let editor = lib.create_workspace_page(session.clone(), "Project/Mobile/Editor".into()).unwrap();
    let unrelated = lib.create_workspace_page(session.clone(), "Unrelated/Mobile".into()).unwrap();
    let project_id = pages.iter().find(|page| page.title == "Project").unwrap().id.clone();
    let descendants = lib.workspace_page_descendants(session.clone(), project_id.clone()).unwrap();
    assert_eq!(descendants.iter().map(|page| page.title.as_str()).collect::<Vec<_>>(),
        vec!["Project/Desktop", "Project/Mobile", "Project/Mobile/Editor"]);
    assert!(descendants.iter().any(|page| page.id == editor.id));
    assert!(descendants.iter().all(|page| page.id != unrelated.id && page.id != project_id));
    assert!(descendants.iter().any(|page| page.id == desktop.id));
    let nested = lib.workspace_page_descendants(session.clone(), target.id.clone()).unwrap();
    assert_eq!(nested.iter().map(|page| page.id.as_str()).collect::<Vec<_>>(), vec![editor.id.as_str()]);
    assert_eq!(lib.workspace_page_descendants(session.clone(), desktop.id.clone()).unwrap(), Vec::<WorkspacePage>::new());
    assert_eq!(lib.workspace_page_descendants(session.clone(), "bad".into()), Err(GraphError::Invalid));
    assert!(matches!(lib.workspace_page_descendants(session.clone(), Uuid::new_v4().to_string()), Err(GraphError::NotFound)));

    let journal = lib.ensure_workspace_journal(session.clone(), "2026-12-12".into()).unwrap();
    let renamed_journal = lib.rename_workspace_page(session.clone(), journal.id.clone(), "Renamed day".into()).unwrap();
    assert_eq!(renamed_journal.id, journal.id);
    assert_eq!(renamed_journal.journal_date.as_deref(), Some("2026-12-12"));
    let still = lib.workspace_journal(session.clone(), "2026-12-12".into()).unwrap().unwrap();
    assert_eq!(still.page.title, "Renamed day");

    let other = lib.create_graph(Some(session.clone()), "Other".into()).unwrap().active.unwrap();
    assert!(lib.workspace_pages(other.session_id.clone()).unwrap().iter().all(|page| page.title != "Project"));
    let isolated = lib.create_workspace_page(other.session_id.clone(), "Project/Mobile".into()).unwrap();
    assert_eq!(isolated.title, "Project/Mobile");
    assert!(lib.workspace_page_descendants(other.session_id.clone(), isolated.id.clone()).unwrap().is_empty());
    lib.close_library();
    let lib = library(&dir);
    let reopened = lib.open_graph(None, graph_id).unwrap().active.unwrap();
    assert_eq!(reopened.session_id, SessionId { value: reopened.session_id.value.clone() });
    assert_eq!(lib.workspace_page_descendants(reopened.session_id.clone(), target.id).unwrap().len(), 1);
    assert_eq!(lib.workspace_pages(reopened.session_id).unwrap().len(), 8);
}

#[test]
fn related_block_descendants_are_ordered_lazy_and_carry_parent_metadata() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Nested related".into()).unwrap().active.unwrap();
    let session = active.session_id;
    let target = lib.create_workspace_page(session.clone(), "Nested Target".into()).unwrap();
    let source = lib.create_workspace_page(session.clone(), "Nested Source".into()).unwrap();
    let scope = format!("page:{}", source.id);
    let start = |id: &String| {
        let outline = lib.start_journal_line(session.clone(), scope.clone(), id.clone()).unwrap();
        outline.outline.blocks.iter().find(|block| block.id == *id).unwrap().clone()
    };
    let save = |block: &crate::WorkspaceBlock, content: &str| {
        lib.save_journal_edit(session.clone(), scope.clone(), crate::BlockSnapshot {
            id: crate::BlockId { value: block.id.clone() },
            content: block.content.clone(),
            revision: block.revision,
        }, content.into()).unwrap()
    };
    let root_id = Uuid::new_v4().to_string();
    let root = start(&root_id);
    save(&root, "root [[Nested Target]]");
    let child1_id = Uuid::new_v4().to_string();
    start(&child1_id);
    lib.change_journal_indent(session.clone(), scope.clone(), vec![child1_id.clone()], true).unwrap();
    let child1 = lib.workspace_page(session.clone(), source.id.clone()).unwrap().blocks
        .iter().find(|block| block.id == child1_id).unwrap().clone();
    let child1_saved = save(&child1, "child one");
    let grand = lib.change_journal_structure(
        session.clone(), scope.clone(), child1_id.clone(), crate::JournalBlockAction::InsertAfter,
    ).unwrap();
    let grand_id = grand.focus_id.clone();
    lib.change_journal_indent(session.clone(), scope.clone(), vec![grand_id.clone()], true).unwrap();
    let grand_block = lib.workspace_page(session.clone(), source.id.clone()).unwrap().blocks
        .iter().find(|block| block.id == grand_id).unwrap().clone();
    save(&grand_block, "grand");
    let child2_outline = lib.change_journal_structure(
        session.clone(), scope.clone(), child1_id.clone(), crate::JournalBlockAction::InsertAfter,
    ).unwrap();
    let child2_id = child2_outline.focus_id.clone();
    let child2_block = lib.workspace_page(session.clone(), source.id.clone()).unwrap().blocks
        .iter().find(|block| block.id == child2_id).unwrap().clone();
    save(&child2_block, "child two [[Nested Target]]");
    assert_eq!(child1_saved.content, "child one");

    let related = lib.workspace_related_pages(session.clone(), target.id.clone()).unwrap();
    assert_eq!(related.len(), 1);
    assert_eq!(related[0].page.id, source.id);
    assert_eq!(related[0].blocks.len(), 2);
    let root_related = related[0].blocks.iter().find(|block| block.id == root_id).unwrap();
    assert_eq!(root_related.content, "root [[Nested Target]]");
    assert_eq!(root_related.parent_id, None);
    assert!(root_related.has_children);
    let child2_related = related[0].blocks.iter().find(|block| block.id == child2_id).unwrap();
    assert_eq!(child2_related.parent_id.as_deref(), Some(root_id.as_str()));
    assert!(!child2_related.has_children);

    let descendants = lib.workspace_related_block_descendants(session.clone(), root_id.clone()).unwrap();
    assert_eq!(descendants.iter().map(|block| block.id.as_str()).collect::<Vec<_>>(),
        vec![child1_id.as_str(), grand_id.as_str(), child2_id.as_str()]);
    assert_eq!(descendants.iter().map(|block| block.parent_id.as_deref()).collect::<Vec<_>>(),
        vec![Some(root_id.as_str()), Some(child1_id.as_str()), Some(root_id.as_str())]);
    assert_eq!(descendants.iter().map(|block| block.has_children).collect::<Vec<_>>(),
        vec![true, false, false]);
    assert_eq!(descendants.iter().map(|block| block.content.as_str()).collect::<Vec<_>>(),
        vec!["child one", "grand", "child two [[Nested Target]]"]);
    assert_eq!(lib.workspace_related_block_descendants(session.clone(), grand_id).unwrap().len(), 0);
    assert!(matches!(lib.workspace_related_block_descendants(session.clone(), "bad".into()), Err(GraphError::Invalid)));
    assert!(matches!(lib.workspace_related_block_descendants(
        session, Uuid::new_v4().to_string()), Err(GraphError::NotFound)));
}

#[test]
fn rename_workspace_page_rewrites_links_preserves_drafts_and_reopens() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Rename".into()).unwrap().active.unwrap();
    let graph_id = active.note.graph_id.clone();
    let session = active.session_id;
    let root = lib.create_workspace_page(session.clone(), "graphdesk".into()).unwrap();
    let child = lib.create_workspace_page(session.clone(), "graphdesk/android".into()).unwrap();
    let other = lib.create_workspace_page(session.clone(), "Other".into()).unwrap();
    let date = "2026-12-12";
    let journal_block = Uuid::new_v4().to_string();
    lib.append_journal_block(session.clone(), date.into(), journal_block.clone(),
        "[[graphdesk]] [[graphdesk/android]] [[Other]]".into(), false).unwrap();
    let journal_page = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    let journal_source = journal_page.blocks[0].clone();
    let draft = lib.capture_journal_edit(session.clone(), journal_page.page.id.clone(), crate::BlockSnapshot {
        id: crate::BlockId { value: journal_source.id.clone() },
        content: journal_source.content.clone(),
        revision: journal_source.revision,
    }, "unsaved draft".into()).unwrap();

    let other_block = Uuid::new_v4().to_string();
    let other_scope = format!("page:{}", other.id);
    lib.start_journal_line(session.clone(), other_scope.clone(), other_block.clone()).unwrap();
    lib.save_journal_edit(session.clone(), other_scope.clone(), crate::BlockSnapshot {
        id: crate::BlockId { value: other_block.clone() }, content: String::new(), revision: 0,
    }, "[[graphdesk/ANDROID]] tail".into()).unwrap();

    let note = lib.read_note(session.clone()).unwrap();
    let foundation = lib.save_note(session.clone(), note.block.clone(), "[[graphdesk]] foundation".into()).unwrap();
    assert!(lib.workspace_related_pages(session.clone(), other.id.clone()).unwrap()
        .iter().all(|page| page.page.id != other.id || page.blocks.len() == 1));

    assert!(matches!(lib.rename_workspace_page(session.clone(), root.id.clone(), "Other".into()), Err(GraphError::Conflict)));
    assert!(matches!(lib.rename_workspace_page(session.clone(), root.id.clone(), "bad//path".into()), Err(GraphError::Invalid)));
    assert_eq!(lib.workspace_page(session.clone(), root.id.clone()).unwrap().page.title, "graphdesk");
    let renamed = lib.rename_workspace_page(session.clone(), root.id.clone(), " project / Core ".into()).unwrap();
    assert_eq!(renamed.title, "project/Core");
    assert_eq!(lib.workspace_page(session.clone(), child.id.clone()).unwrap().page.title, "project/Core/android");
    assert_eq!(lib.workspace_page(session.clone(), other.id.clone()).unwrap().page.title, "Other");
    let journal_after = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    let rewritten = &journal_after.blocks[0];
    assert_eq!(rewritten.id, journal_block);
    assert_eq!(rewritten.content, "[[project/Core]] [[project/Core/android]] [[Other]]");
    assert_eq!(rewritten.links.len(), 3);
    assert_eq!(rewritten.links[0].page_id, root.id);
    assert_eq!(rewritten.links[0].start_utf16, 0);
    assert_eq!(rewritten.links[0].end_utf16, 16);
    assert_eq!(rewritten.links[1].page_id, child.id);
    assert_eq!(rewritten.links[2].page_id, other.id);
    let other_after = lib.workspace_page(session.clone(), other.id.clone()).unwrap();
    assert_eq!(other_after.blocks[0].content, "[[project/Core/android]] tail");
    let note_after = lib.read_note(session.clone()).unwrap();
    assert_eq!(note_after.block.content, "[[project/Core]] foundation");
    assert!(note_after.block.revision > foundation.revision);
    assert!(matches!(lib.save_note(session.clone(), foundation.clone(), "[[graphdesk]] foundation".into()), Err(GraphError::Conflict)));
    assert!(matches!(lib.save_journal_edit(session.clone(), date.into(), crate::BlockSnapshot {
        id: crate::BlockId { value: journal_block.clone() },
        content: journal_source.content.clone(),
        revision: journal_source.revision,
    }, "stale overwrite".into()), Err(GraphError::Conflict)));
    let edits = lib.list_journal_edits(session.clone()).unwrap();
    let conflicting = edits.iter().find(|edit| edit.id == draft.id).unwrap();
    assert!(conflicting.conflict);
    assert_eq!(conflicting.content, "unsaved draft");
    lib.discard_journal_edit(session.clone(), conflicting.clone()).unwrap();

    // Idempotent retry leaves persisted content/title stable.
    let retry = lib.rename_workspace_page(session.clone(), root.id.clone(), "project/Core".into()).unwrap();
    assert_eq!(retry, renamed);
    assert_eq!(lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap().blocks[0].content,
        "[[project/Core]] [[project/Core/android]] [[Other]]");

    let other_graph = lib.create_graph(Some(session.clone()), "Isolated".into()).unwrap().active.unwrap();
    assert_eq!(other_graph.note.page_title, "Android Foundation");
    assert!(lib.workspace_pages(other_graph.session_id.clone()).unwrap().iter().all(|page| page.title != "project"));
    lib.close_library();
    let lib = library(&dir);
    let reopened = lib.open_graph(None, graph_id).unwrap().active.unwrap();
    assert_eq!(lib.workspace_page(reopened.session_id.clone(), root.id.clone()).unwrap().page.title, "project/Core");
    assert_eq!(lib.workspace_page(reopened.session_id.clone(), child.id).unwrap().page.title, "project/Core/android");
    assert_eq!(lib.workspace_journal(reopened.session_id.clone(), date.into()).unwrap().unwrap().blocks[0].content,
        "[[project/Core]] [[project/Core/android]] [[Other]]");
    assert_eq!(lib.read_note(reopened.session_id).unwrap().block.content, "[[project/Core]] foundation");
}

#[test]
fn ensure_workspace_page_path_materializes_legacy_ancestors_and_isolates_graphs() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Legacy Paths".into()).unwrap().active.unwrap();
    let graph_id = active.note.graph_id.clone();
    let session = active.session_id;
    let child = lib.create_workspace_page(session.clone(), "GraphDesk/Android".into()).unwrap();
    let grandchild = lib.create_workspace_page(session.clone(), "Work/Projects/Alpha".into()).unwrap();
    let child_scope = format!("page:{}", child.id);
    let child_block_id = Uuid::new_v4().to_string();
    let started = lib.start_journal_line(session.clone(), child_scope.clone(), child_block_id.clone()).unwrap();
    let child_block = started.outline.blocks.iter().find(|b| b.id == child_block_id).unwrap().clone();
    lib.save_journal_edit(session.clone(), child_scope.clone(), crate::BlockSnapshot {
        id: crate::BlockId { value: child_block.id.clone() },
        content: child_block.content.clone(),
        revision: child_block.revision,
    }, "child [[GraphDesk]]".into()).unwrap();
    lib.close_library();

    // Use the Schema17 writer to simulate legacy descendants without parent pages.
    let mut graph = Graph::open(entry_path(&dir, &graph_id)).unwrap();
    let parents: Vec<_> = graph.pages().unwrap().into_iter()
        .filter(|page| matches!(page.title.as_str(), "GraphDesk" | "Work" | "Work/Projects"))
        .collect();
    assert_eq!(parents.len(), 3);
    for parent in parents {
        graph.delete_page(parent.id).unwrap();
    }
    drop(graph);

    let lib = library(&dir);
    let reopened = lib.open_graph(None, graph_id.clone()).unwrap().active.unwrap();
    let session = reopened.session_id;
    let before_child = lib.workspace_page(session.clone(), child.id.clone()).unwrap();
    assert_eq!(before_child.page, child);
    assert_eq!(before_child.blocks[0].content, "child [[GraphDesk]]");
    assert!(before_child.blocks[0].links.is_empty());

    // Explicit path materialization preserves the descendant and re-resolves its link.
    let parent = lib.ensure_workspace_page_path(session.clone(), " GraphDesk ".into()).unwrap();
    assert_eq!(parent.title, "GraphDesk");
    assert_eq!(parent.journal_date, None);
    assert_ne!(parent.id, child.id);
    let after_child = lib.workspace_page(session.clone(), child.id.clone()).unwrap();
    assert_eq!(after_child.page, child);
    assert_eq!(after_child.blocks[0].content, "child [[GraphDesk]]");
    assert_eq!(after_child.blocks[0].links.len(), 1);
    assert_eq!(after_child.blocks[0].links[0].page_id, parent.id);
    assert_eq!(lib.workspace_pages(session.clone()).unwrap().iter()
        .filter(|p| p.title == "GraphDesk").count(), 1);

    // The materialized ancestor is an independently editable real page.
    let parent_scope = format!("page:{}", parent.id);
    let parent_block_id = Uuid::new_v4().to_string();
    let started = lib.start_journal_line(session.clone(), parent_scope.clone(), parent_block_id.clone()).unwrap();
    let parent_block = started.outline.blocks.iter().find(|b| b.id == parent_block_id).unwrap().clone();
    lib.save_journal_edit(session.clone(), parent_scope, crate::BlockSnapshot {
        id: crate::BlockId { value: parent_block.id.clone() },
        content: parent_block.content.clone(),
        revision: parent_block.revision,
    }, "parent note".into()).unwrap();
    let parent_outline = lib.workspace_page(session.clone(), parent.id.clone()).unwrap();
    assert_eq!(parent_outline.page.title, "GraphDesk");
    assert_eq!(parent_outline.blocks[0].content, "parent note");

    // Complete/repeated paths and existing real ancestors are returned unchanged.
    let pages = lib.workspace_pages(session.clone()).unwrap();
    assert_eq!(lib.ensure_workspace_page_path(session.clone(), "GRAPHDESK".into()).unwrap(), parent);
    assert_eq!(lib.workspace_pages(session.clone()).unwrap(), pages);
    let existing = lib.create_workspace_page(session.clone(), "Existing".into()).unwrap();
    let existing_child = lib.create_workspace_page(session.clone(), "Existing/Child".into()).unwrap();
    assert_eq!(lib.ensure_workspace_page_path(session.clone(), " existing ".into()).unwrap(), existing);
    assert_eq!(lib.ensure_workspace_page_path(session.clone(), "Existing/Child".into()).unwrap(), existing_child);
    assert_eq!(lib.workspace_pages(session.clone()).unwrap().iter()
        .filter(|p| p.title == "Existing").count(), 1);

    // Multi-level missing ancestors materialize atomically while the leaf stays intact.
    let work = lib.ensure_workspace_page_path(session.clone(), " Work / Projects ".into()).unwrap();
    assert_eq!(work.title, "Work/Projects");
    let titles: Vec<_> = lib.workspace_pages(session.clone()).unwrap().into_iter().map(|p| p.title).collect();
    assert!(titles.contains(&"Work".to_string()));
    assert!(titles.contains(&"Work/Projects".to_string()));
    assert!(titles.contains(&"Work/Projects/Alpha".to_string()));
    assert_eq!(lib.workspace_page(session.clone(), grandchild.id.clone()).unwrap().page, grandchild);
    assert_eq!(lib.ensure_workspace_page_path(session.clone(), "work / projects".into()).unwrap(), work);
    assert_eq!(lib.ensure_workspace_page_path(session.clone(), "Work/Projects/Alpha".into()).unwrap().id, grandchild.id);

    // Invalid paths reject without changing any pages.
    let before_invalid = lib.workspace_pages(session.clone()).unwrap();
    assert_eq!(lib.ensure_workspace_page_path(session.clone(), "bad//path".into()), Err(GraphError::Invalid));
    assert_eq!(lib.ensure_workspace_page_path(session.clone(), "   ".into()), Err(GraphError::Invalid));
    assert_eq!(lib.ensure_workspace_page_path(session.clone(), "bad[path".into()), Err(GraphError::Invalid));
    assert_eq!(lib.workspace_pages(session.clone()).unwrap(), before_invalid);

    // Materialization is scoped to its graph; another graph creates its own parent.
    let other = lib.create_graph(Some(session.clone()), "Isolated".into()).unwrap().active.unwrap();
    assert!(lib.workspace_pages(other.session_id.clone()).unwrap().iter().all(|p| p.title != "GraphDesk"));
    let other_parent = lib.ensure_workspace_page_path(other.session_id.clone(), "GraphDesk".into()).unwrap();
    assert_eq!(other_parent.title, "GraphDesk");
    assert_ne!(other_parent.id, parent.id);
    assert_eq!(lib.ensure_workspace_page_path(session, "GraphDesk".into()), Err(GraphError::StaleSession));
    let first = lib.open_graph(Some(other.session_id), graph_id).unwrap().active.unwrap();
    assert_eq!(lib.ensure_workspace_page_path(first.session_id, "GraphDesk".into()).unwrap(), parent);
}

#[test]
fn rename_workspace_page_rebases_history_preserves_drafts_and_rolls_back() {
    let dir = tempfile::tempdir().unwrap();
    let lib = library(&dir);
    let active = lib.create_graph(None, "Rename History".into()).unwrap().active.unwrap();
    let graph_id = active.note.graph_id.clone();
    let session = active.session_id;
    let root = lib.create_workspace_page(session.clone(), "graphdesk".into()).unwrap();
    let child = lib.create_workspace_page(session.clone(), "graphdesk/android".into()).unwrap();
    let other = lib.create_workspace_page(session.clone(), "Other".into()).unwrap();
    let date = "2026-12-12";
    let journal_block_id = Uuid::new_v4().to_string();
    lib.append_journal_block(session.clone(), date.into(), journal_block_id.clone(),
        "[[graphdesk/android]]".into(), false).unwrap();
    let journal = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    let base = journal.blocks[0].clone();
    let first = lib.save_journal_edit(session.clone(), date.into(), crate::BlockSnapshot {
        id: crate::BlockId { value: base.id.clone() },
        content: base.content.clone(),
        revision: base.revision,
    }, "Morning [[graphdesk/android]]".into()).unwrap();
    lib.save_journal_edit(session.clone(), date.into(), crate::BlockSnapshot {
        id: first.id.clone(),
        content: first.content.clone(),
        revision: first.revision,
    }, "Morning [[graphdesk/android]] edited".into()).unwrap();
    let undone = lib.undo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(undone.outline.blocks[0].content, "Morning [[graphdesk/android]]");
    assert!(undone.outline.can_undo && undone.outline.can_redo);
    let current = undone.outline.blocks[0].clone();
    let draft = lib.capture_journal_edit(session.clone(), journal.page.id.clone(), crate::BlockSnapshot {
        id: crate::BlockId { value: current.id.clone() },
        content: current.content.clone(),
        revision: current.revision,
    }, "unsaved draft".into()).unwrap();

    let other_scope = format!("page:{}", other.id);
    let other_block_id = Uuid::new_v4().to_string();
    let started = lib.start_journal_line(session.clone(), other_scope.clone(), other_block_id.clone()).unwrap();
    let other_start = started.outline.blocks.iter().find(|b| b.id == other_block_id).unwrap().clone();
    lib.save_journal_edit(session.clone(), other_scope.clone(), crate::BlockSnapshot {
        id: crate::BlockId { value: other_start.id.clone() },
        content: other_start.content.clone(),
        revision: other_start.revision,
    }, "tail [[graphdesk]] [[graphdesk/android]]".into()).unwrap();

    let child_scope = format!("page:{}", child.id);
    let child_block_id = Uuid::new_v4().to_string();
    let started = lib.start_journal_line(session.clone(), child_scope.clone(), child_block_id.clone()).unwrap();
    let child_start = started.outline.blocks.iter().find(|b| b.id == child_block_id).unwrap().clone();
    lib.save_journal_edit(session.clone(), child_scope.clone(), crate::BlockSnapshot {
        id: crate::BlockId { value: child_start.id.clone() },
        content: child_start.content.clone(),
        revision: child_start.revision,
    }, "child [[graphdesk]]".into()).unwrap();

    // Collisions/invalid titles reject without touching content or history.
    assert_eq!(lib.rename_workspace_page(session.clone(), root.id.clone(), "Other".into()), Err(GraphError::Conflict));
    assert_eq!(lib.rename_workspace_page(session.clone(), root.id.clone(), "bad//path".into()), Err(GraphError::Invalid));
    assert_eq!(lib.workspace_page(session.clone(), root.id.clone()).unwrap().page.title, "graphdesk");
    assert_eq!(lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap().blocks[0].content,
        "Morning [[graphdesk/android]]");

    let renamed = lib.rename_workspace_page(session.clone(), root.id.clone(), " project ".into()).unwrap();
    assert_eq!(renamed, crate::WorkspacePage { id: root.id.clone(), title: "project".into(), journal_date: None });
    assert_eq!(lib.workspace_page(session.clone(), child.id.clone()).unwrap().page.title, "project/android");
    let journal_after = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    assert_eq!(journal_after.blocks[0].content, "Morning [[project/android]]");
    assert_eq!(journal_after.blocks[0].links.len(), 1);
    assert_eq!(journal_after.blocks[0].links[0].page_id, child.id);
    let other_after = lib.workspace_page(session.clone(), other.id.clone()).unwrap();
    assert_eq!(other_after.blocks[0].content, "tail [[project]] [[project/android]]");
    let targets: Vec<_> = other_after.blocks[0].links.iter().map(|link| link.page_id.as_str()).collect();
    assert_eq!(targets, vec![root.id.as_str(), child.id.as_str()]);
    let child_after = lib.workspace_page(session.clone(), child.id.clone()).unwrap();
    assert_eq!(child_after.blocks[0].content, "child [[project]]");
    assert_eq!(child_after.blocks[0].links[0].page_id, root.id);

    // Stored drafts survive, stale saves conflict, and history crosses the rename.
    let edits = lib.list_journal_edits(session.clone()).unwrap();
    let pending = edits.iter().find(|edit| edit.id == draft.id).unwrap();
    assert!(pending.conflict);
    assert_eq!(pending.content, "unsaved draft");
    assert_eq!(lib.save_journal_edit(session.clone(), date.into(), crate::BlockSnapshot {
        id: crate::BlockId { value: current.id.clone() },
        content: current.content.clone(),
        revision: current.revision,
    }, "stale overwrite".into()), Err(GraphError::Conflict));
    lib.discard_journal_edit(session.clone(), pending.clone()).unwrap();
    let redone = lib.redo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(redone.outline.blocks[0].content, "Morning [[project/android]] edited");
    assert_eq!(redone.outline.blocks[0].links[0].page_id, child.id);
    let undo_edit = lib.undo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(undo_edit.outline.blocks[0].content, "Morning [[project/android]]");
    assert_eq!(undo_edit.outline.blocks[0].links[0].page_id, child.id);
    let undo_initial = lib.undo_journal_change(session.clone(), date.into()).unwrap();
    assert_eq!(undo_initial.outline.blocks[0].content, "[[project/android]]");
    assert_eq!(undo_initial.outline.blocks[0].links[0].page_id, child.id);

    let other_undo = lib.undo_journal_change(session.clone(), other_scope).unwrap();
    assert_eq!(other_undo.outline.blocks[0].content, "");
    let other_redo = lib.redo_journal_change(session.clone(), format!("page:{}", other.id)).unwrap();
    assert_eq!(other_redo.outline.blocks[0].content, "tail [[project]] [[project/android]]");
    assert_eq!(other_redo.outline.blocks[0].links.iter().map(|link| link.page_id.as_str()).collect::<Vec<_>>(),
        vec![root.id.as_str(), child.id.as_str()]);

    let child_undo = lib.undo_journal_change(session.clone(), child_scope.clone()).unwrap();
    assert_eq!(child_undo.outline.blocks[0].content, "");
    let child_redo = lib.redo_journal_change(session.clone(), child_scope).unwrap();
    assert_eq!(child_redo.outline.blocks[0].content, "child [[project]]");
    assert_eq!(child_redo.outline.blocks[0].links[0].page_id, root.id);

    // An injected storage failure rolls all titles, paths and references back.
    // (External DDL invalidates this editor's in-memory history, so this check
    // runs last and verifies persisted data.)
    let db = rusqlite::Connection::open(entry_path(&dir, &graph_id)).unwrap();
    db.execute_batch("CREATE TRIGGER fail_ffi_rename BEFORE UPDATE OF content ON blocks BEGIN SELECT RAISE(ABORT,'injected'); END;").unwrap();
    assert_eq!(lib.rename_workspace_page(session.clone(), root.id.clone(), "broken".into()), Err(GraphError::Storage));
    db.execute_batch("DROP TRIGGER fail_ffi_rename;").unwrap();
    assert_eq!(lib.workspace_page(session.clone(), root.id.clone()).unwrap().page.title, "project");
    assert_eq!(lib.workspace_page(session.clone(), child.id.clone()).unwrap().page.title, "project/android");
    let journal_final = lib.workspace_journal(session.clone(), date.into()).unwrap().unwrap();
    assert_eq!(journal_final.blocks[0].content, "[[project/android]]");
    assert_eq!(journal_final.blocks[0].links[0].page_id, child.id);
    let child_final = lib.workspace_page(session.clone(), child.id.clone()).unwrap();
    assert_eq!(child_final.blocks[0].content, "child [[project]]");
    assert_eq!(child_final.blocks[0].links[0].page_id, root.id);
}

#[test]
fn daily_template_ffi_active_session_and_outline() {
    let dir = tempfile::tempdir().unwrap(); let lib = library(&dir);
    let first = lib.create_graph(None, "Template A".into()).unwrap().active.unwrap();
    let nodes = vec![crate::MobileDailyTemplateNode { id:1, parent:None, text:"Custom".into(), task_status:Some("todo".into()), presentation:Some(crate::MobileBlockPresentation { heading:Some("h2".into()),icon:Some("notes".into()) }) }];
    assert!(!lib.read_daily_template(first.session_id.clone()).unwrap().enabled);
    let saved=lib.save_daily_template(first.session_id.clone(),0,true,"2026-12-29".into(),nodes.clone()).unwrap();
    assert_eq!(saved.eligible_from.as_deref(),Some("2026-12-30"));
    let result=lib.start_journal_line(first.session_id.clone(),"2026-12-30".into(),Uuid::new_v4().to_string()).unwrap();
    assert_eq!(result.outline.blocks.len(),2);
    assert_eq!(result.outline.blocks.iter().find(|b|b.content=="Custom").unwrap().presentation,nodes[0].presentation);
    assert_eq!(saved.nodes, nodes);
    let mut invalid=nodes.clone(); invalid[0].presentation.as_mut().unwrap().icon=Some("unknown".into());
    assert!(matches!(lib.save_daily_template(first.session_id.clone(),1,true,"2026-12-30".into(),invalid), Err(GraphError::Invalid)));
    assert!(lib.save_daily_template(first.session_id.clone(),0,false,"2026-12-30".into(),nodes.clone()).is_err());
    let second=lib.create_graph(Some(first.session_id.clone()),"Template B".into()).unwrap().active.unwrap();
    assert!(!lib.read_daily_template(second.session_id).unwrap().enabled);
    assert!(matches!(lib.read_daily_template(first.session_id),Err(GraphError::StaleSession)));
}
