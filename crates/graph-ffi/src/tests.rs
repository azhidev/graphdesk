use super::*;
use tempfile::TempDir;

const MIXED: &str = "GraphDesk — سلام دنیا! یادداشت‌ها 📝\nSaved / ذخیره شد";

fn directory(dir: &TempDir) -> String {
    dir.path().to_str().unwrap().to_owned()
}

fn session(dir: &TempDir) -> Arc<GraphSession> {
    GraphSession::open(directory(dir)).unwrap()
}

#[test]
fn ordinary_page_redo_survives_switch_but_not_explicit_close() {
    let dir = tempfile::tempdir().unwrap();
    let lib = GraphLibrary::open(directory(&dir)).unwrap();
    let a = lib.create_graph(None, "A".into()).unwrap().active.unwrap();
    let page = lib.create_workspace_page(a.session_id.clone(), "Project".into()).unwrap();
    let scope = format!("page:{}", page.id);
    let id = Uuid::new_v4().to_string();
    lib.start_journal_line(a.session_id.clone(), scope.clone(), id.clone()).unwrap();
    lib.undo_journal_change(a.session_id.clone(), scope.clone()).unwrap();
    let b = lib.create_graph(Some(a.session_id.clone()), "B".into()).unwrap().active.unwrap();
    assert!(matches!(lib.redo_journal_change(a.session_id, scope.clone()), Err(GraphError::StaleSession)));
    assert!(matches!(lib.redo_journal_change(b.session_id.clone(), scope.clone()), Err(GraphError::NotFound)));
    let back = lib.open_graph(Some(b.session_id), a.note.graph_id.clone()).unwrap().active.unwrap();
    let restored = lib.redo_journal_change(back.session_id.clone(), scope).unwrap();
    assert_eq!(restored.outline.blocks[0].id, id);
    lib.close_graph(back.session_id).unwrap();
    let fresh = lib.open_graph(None, a.note.graph_id).unwrap().active.unwrap();
    let current = lib.workspace_page(fresh.session_id, page.id).unwrap();
    assert!(!current.can_undo && !current.can_redo);
    assert_eq!(current.blocks[0].id, id);
}

#[test]
fn ordinary_edits_search_recovery_and_replay_stay_on_their_page() {
    let dir = tempfile::tempdir().unwrap();
    let lib = GraphLibrary::open(directory(&dir)).unwrap();
    let active = lib.create_graph(None, "Pages".into()).unwrap().active.unwrap();
    let s = active.session_id;
    let page = lib.create_workspace_page(s.clone(), "Project".into()).unwrap();
    let other = lib.create_workspace_page(s.clone(), "Other".into()).unwrap();
    let scope = format!("page:{}", page.id);
    let id = Uuid::new_v4().to_string();
    let start = || lib.start_journal_line(s.clone(), scope.clone(), id.clone()).unwrap();
    let first = start();
    assert_eq!(start().outline.blocks.len(), 1);
    assert!(lib.start_journal_line(s.clone(), format!("page:{}", active.note.page_id.value),
        Uuid::new_v4().to_string()).is_err());
    let base = BlockSnapshot { id: BlockId { value: id.clone() }, content: String::new(), revision: first.outline.blocks[0].revision };
    assert!(lib.save_journal_edit(s.clone(), format!("page:{}", other.id), base.clone(), MIXED.into()).is_err());
    let text = "[[Project]] [[Other]] گزارش‌کار ۱۲۳";
    let saved = lib.save_journal_edit(s.clone(), scope.clone(), base.clone(), text.into()).unwrap();
    assert!(!lib.workspace_has_related_pages(s.clone(), page.id.clone()).unwrap());
    assert!(lib.workspace_has_related_pages(s.clone(), other.id.clone()).unwrap());
    let search = || lib.workspace_block_search(s.clone(), "گزارش كار 123".into()).unwrap();
    assert_eq!(search(), vec![WorkspaceBlockHit { page_id: page.id.clone(), block_id: id, preview: text.into() }]);
    let unchanged = lib.undo_journal_change(s.clone(), format!("page:{}", other.id)).unwrap();
    assert!(!unchanged.outline.can_redo && unchanged.outline.blocks.is_empty());
    assert_eq!(search().len(), 1);
    lib.undo_journal_change(s.clone(), scope.clone()).unwrap();
    assert!(search().is_empty());
    let replay = lib.redo_journal_change(s.clone(), scope.clone()).unwrap();
    let revision = replay.outline.blocks[0].revision;
    assert!(revision > saved.revision);
    assert!(lib.save_journal_edit(s.clone(), scope.clone(), base, MIXED.into()).is_err());
    lib.capture_journal_edit(s.clone(), page.id.clone(), BlockSnapshot { revision, ..saved }, MIXED.into()).unwrap();
    lib.close_library();
    let reopened = GraphLibrary::open(directory(&dir)).unwrap();
    let fresh = reopened.open_graph(None, active.note.graph_id).unwrap().active.unwrap().session_id;
    let drafts = reopened.list_journal_edits(fresh.clone()).unwrap();
    assert_eq!(drafts[0].date.as_ref(), Some(&scope));
    assert!(!drafts[0].conflict);
    let outline = reopened.workspace_page(fresh, page.id).unwrap();
    assert!(!outline.can_undo && !outline.can_redo);
    assert_eq!(outline.blocks[0].content, text);
}

#[test]
fn saves_and_reopens_with_stable_graph_page_and_block_ids() {
    let dir = tempfile::tempdir().unwrap();
    let graph = session(&dir);
    let initial = graph.read_note().unwrap();
    assert_eq!(initial.page_title, PAGE_TITLE);
    assert_eq!(initial.block.content, "");
    for id in [&initial.graph_id.value, &initial.page_id.value, &initial.block.id.value] {
        assert_eq!(Uuid::parse_str(id).unwrap().to_string(), *id);
    }
    let first = graph.save_note(initial.block.clone(), MIXED.into()).unwrap();
    let changed = format!("{MIXED}\nEdited / ویرایش");
    let saved = graph.save_note(first.clone(), changed.clone()).unwrap();
    assert!(initial.block.revision < first.revision && first.revision < saved.revision);
    assert_eq!(saved.id, initial.block.id);
    assert_eq!(saved.content, changed);
    drop(graph); // Final Arc releases the connection without explicit close.

    let expected = NoteSnapshot { block: saved, ..initial };
    let reopened = session(&dir);
    assert_eq!(reopened.read_note().unwrap(), expected);
    reopened.close_session();

    // The desktop uses these same core APIs and this same SQLite format.
    let core = Graph::open(dir.path().join(FILE_NAME)).unwrap();
    assert_eq!(core.id().unwrap().to_string(), expected.graph_id.value);
    let page = core.pages().unwrap().pop().unwrap();
    assert_eq!(page.id.to_string(), expected.page_id.value);
    let block = core.children(page.id, None).unwrap().pop().unwrap();
    assert_eq!(block.id.to_string(), expected.block.id.value);
    assert_eq!(block.content, changed);
}

#[test]
fn stale_base_and_other_id_cannot_overwrite_committed_text() {
    let dir = tempfile::tempdir().unwrap();
    let graph = session(&dir);
    let base = graph.read_note().unwrap().block;
    let saved = graph.save_note(base.clone(), MIXED.into()).unwrap();
    for stale in [
        base,
        BlockSnapshot { content: "wrong base".into(), ..saved.clone() },
        BlockSnapshot { id: BlockId { value: Uuid::new_v4().to_string() }, ..saved.clone() },
    ] {
        assert_eq!(graph.save_note(stale, "unwanted".into()), Err(GraphError::Conflict));
    }
    let malformed = BlockSnapshot { id: BlockId { value: "not-a-UUID".into() }, ..saved.clone() };
    assert_eq!(graph.save_note(malformed, "unwanted".into()), Err(GraphError::Invalid));
    assert_eq!(graph.read_note().unwrap().block, saved);
}

#[test]
fn concurrent_saves_on_one_session_have_one_winner() {
    let dir = tempfile::tempdir().unwrap();
    let graph = session(&dir);
    let base = graph.read_note().unwrap().block;
    let results = std::thread::scope(|threads| {
        let a = threads.spawn(|| graph.save_note(base.clone(), MIXED.into()));
        let b = threads.spawn(|| graph.save_note(base.clone(), "Another draft".into()));
        [a.join().unwrap(), b.join().unwrap()]
    });
    assert_eq!(results.iter().filter(|r| r.is_ok()).count(), 1);
    assert!(results.contains(&Err(GraphError::Conflict)));
    let winner = results.into_iter().find_map(Result::ok).unwrap();
    assert_eq!(graph.read_note().unwrap().block, winner);
}

#[test]
fn closing_revokes_all_aliases_but_not_a_new_session() {
    let dir = tempfile::tempdir().unwrap();
    let graph = session(&dir);
    let alias = Arc::clone(&graph);
    let note = graph.read_note().unwrap();
    graph.close_session();
    graph.close_session();
    assert_eq!(alias.read_note(), Err(GraphError::Closed));
    assert_eq!(alias.save_note(note.block.clone(), MIXED.into()), Err(GraphError::Closed));
    assert_eq!(session(&dir).read_note().unwrap(), note);
}

#[test]
fn existing_empty_or_corrupt_database_is_not_replaced() {
    for original in [&b""[..], &b"invalid SQLite content"[..]] {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join(FILE_NAME);
        fs::write(&path, original).unwrap();
        assert!(matches!(GraphSession::open(directory(&dir)), Err(GraphError::Storage)));
        assert_eq!(fs::read(path).unwrap(), original);
        assert_eq!(fs::read_dir(dir.path()).unwrap().count(), 1);
    }
}

#[test]
fn an_existing_non_fixture_page_is_not_reseeded() {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join(FILE_NAME);
    let mut core = Graph::create(&path).unwrap();
    let page = core.create_page("Other disposable page").unwrap();
    let block = core.create_block(page.id, None, MIXED).unwrap();
    drop(core);
    assert!(matches!(GraphSession::open(directory(&dir)), Err(GraphError::Conflict)));
    let core = Graph::open(path).unwrap();
    assert_eq!(core.pages().unwrap().len(), 1);
    assert_eq!(core.children(page.id, None).unwrap()[0].id, block.id);
    assert_eq!(core.children(page.id, None).unwrap()[0].content, MIXED);
}

#[test]
fn missing_graph_with_orphaned_sidecar_is_not_created() {
    let dir = tempfile::tempdir().unwrap();
    let sidecar = dir.path().join(format!("{FILE_NAME}-wal"));
    fs::write(&sidecar, b"fixture").unwrap();
    assert!(matches!(GraphSession::open(directory(&dir)), Err(GraphError::Storage)));
    assert!(!dir.path().join(FILE_NAME).exists());
    assert_eq!(fs::read(sidecar).unwrap(), b"fixture");
}

#[cfg(unix)]
#[test]
fn a_symlink_at_the_fixed_database_path_is_rejected() {
    let dir = tempfile::tempdir().unwrap();
    let other = dir.path().join("not-the-fixed-name.sqlite3");
    fs::write(&other, b"not the fixture").unwrap();
    std::os::unix::fs::symlink(&other, dir.path().join(FILE_NAME)).unwrap();
    assert!(matches!(GraphSession::open(directory(&dir)), Err(GraphError::Invalid)));
    assert_eq!(fs::read(other).unwrap(), b"not the fixture");
}
