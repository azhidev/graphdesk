use super::*;
use crate::catalog;
use tempfile::TempDir;

const MIXED: &str = "GraphDesk — یادداشت‌ها 📝\nSaved / ذخیره شد";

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
    let b = lib.create_graph(Some(a.session_id), "B".into()).unwrap().active.unwrap();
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
