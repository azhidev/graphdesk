use super::*;

#[test]
fn journal_delete_undo_redo_retains_clear_and_first_write() -> Result<()> {
    use crate::{JournalTemplateDisposition, JournalTemplateExclusion, JournalTemplateOutcome};
    let mut g = Graph::in_memory()?;
    let date = "2026-12-04";
    let page = g.create_journal(date)?.id;
    let root = g.create_block(page, None, "root")?.id;
    g.create_block(page, Some(root), "child")?;
    let mut e = Editor::new(g);
    let before = snapshot(&e.graph.conn, page)?;
    assert_eq!(delete(&mut e, page, root)?.removed.len(), 2);
    let cleared = e.graph().journal_template_snapshot(date)?;
    assert!(!cleared.has_blocks);
    assert_eq!(cleared.exclusion, Some(JournalTemplateExclusion::Cleared));
    assert_eq!(cleared.outcome, Some(JournalTemplateOutcome::Skipped));
    assert_eq!(cleared.disposition, JournalTemplateDisposition::Excluded);

    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    let restored = e.graph().journal_template_snapshot(date)?;
    assert_eq!(restored.exclusion, Some(JournalTemplateExclusion::Cleared));
    assert_eq!(restored.disposition, JournalTemplateDisposition::ExistingContent);
    e.history(page, true)?;
    let redone = e.graph().journal_template_snapshot(date)?;
    assert!(!redone.has_blocks);
    assert_eq!(redone.exclusion, Some(JournalTemplateExclusion::Cleared));
    assert_eq!(redone.outcome, cleared.outcome);
    Ok(())
}

#[test]
fn journal_empty_noops_and_scoped_saves_do_not_record_clear() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    let date = "2026-12-05";
    let page = e.journal(date)?.id;
    for redo in [false, true] {
        assert!(e.history(page, redo)?.removed.is_empty());
    }
    let noop = e.apply(page, EditAction::DeleteEmptyLeaf {
        id: Uuid::new_v4(), forward: true, expected_task: None,
    }, None)?;
    assert!(noop.removed.is_empty());
    let empty = e.graph().journal_template_snapshot(date)?;
    assert!(!empty.has_blocks);
    assert_eq!(empty.exclusion, None);
    assert_eq!(empty.outcome, None);

    let blank = e.apply(page, EditAction::Append, None)?.focus_id.unwrap();
    let other = e.apply(page, EditAction::Append, None)?.focus_id.unwrap();
    e.apply(page, EditAction::Save {
        id: other, expected: "".into(), content: "text".into(),
    }, None)?;
    delete(&mut e, page, other)?;
    assert_eq!(e.graph().page_blocks(page)?[0].id, blank);
    assert_eq!(e.graph().journal_template_snapshot(date)?.exclusion, None);
    e.history(page, false)?;
    e.history(page, true)?;
    assert_eq!(e.graph().journal_template_snapshot(date)?.exclusion, None);
    Ok(())
}

#[test]
fn journal_undo_first_append_records_clear_and_redo_preserves_it() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    let date = "2026-12-06";
    let page = e.journal(date)?.id;
    let id = e.apply(page, EditAction::Append, None)?.focus_id.unwrap();
    assert_eq!(e.graph().journal_template_snapshot(date)?.exclusion, None);
    assert_eq!(e.history(page, false)?.removed, vec![id]);
    let cleared = e.graph().journal_template_snapshot(date)?;
    assert!(!cleared.has_blocks);
    assert_eq!(cleared.exclusion, Some(crate::JournalTemplateExclusion::Cleared));
    assert_eq!(e.history(page, true)?.focus_id, Some(id));
    let restored = e.graph().journal_template_snapshot(date)?;
    assert!(restored.has_blocks);
    assert_eq!(restored.exclusion, cleared.exclusion);
    Ok(())
}

#[test]
fn journal_failed_preservation_and_clear_write_leave_content_and_history_intact() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let date = "2026-12-07";
    let page = g.create_journal(date)?.id;
    let id = g.create_block(page, None, "keep")?.id;
    let mut e = Editor::new(g);
    let before = snapshot(&e.graph.conn, page)?;
    let token = e.prepare_delete(page, id)?.token;
    let failed = e.apply_with_preservation(page, EditAction::Delete { id, token }, None,
        || Err(Error::Conflict("preservation failed".into())));
    assert!(matches!(failed, Err(Error::Conflict(message)) if message == "preservation failed"));
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(e.graph().journal_template_snapshot(date)?.exclusion, None);
    assert_eq!(e.history_state(page), (false, false));

    e.graph.conn.execute_batch(
        "CREATE TEMP TRIGGER reject_editor_clear AFTER INSERT ON journal_template_exclusions
         WHEN NEW.reason='cleared'
         BEGIN SELECT RAISE(ABORT,'reject clear'); END;",
    )?;
    assert!(matches!(delete(&mut e, page, id), Err(Error::Database(_))));
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(e.graph().journal_template_snapshot(date)?.exclusion, None);
    assert_eq!(e.history_state(page), (false, false));
    Ok(())
}

#[test]
fn guarded_task_undo_restores_conversion_date_only_for_the_exact_entry() -> Result<()> {
    use crate::TaskStatus::Todo;

    let mut e = Editor::new(Graph::in_memory()?);
    let id = Uuid::new_v4();
    let page = e.submit_note("2024-02-01", id, "task")?.page.id;
    let other = e.journal("2024-02-02")?.id;
    let date = "2024-02-29";
    let (_, first) = e.apply_tracked_task_with_date(page, id, None, Some(Todo), date.into())?;
    let (_, removed) = e.apply_tracked_task_with_date(page, id, Some(Todo), None, "2024-03-01".into())?;
    let serial = removed.unwrap();
    assert!(e.apply_tracked_task_with_date(page, id, None, None, "2024-03-01".into())?.1.is_none());
    for (p, block, token) in [(other, id, serial), (page, Uuid::new_v4(), serial), (page, id, first.unwrap())] {
        assert!(matches!(e.undo_task_change(p, block, token), Err(Error::Conflict(_))));
    }

    e.apply(page, EditAction::Save { id, expected: "task".into(), content: "edited".into() }, None)?;
    for token in [serial, e.history.serial] {
        assert!(matches!(e.undo_task_change(page, id, token), Err(Error::Conflict(_))));
    }
    e.history(page, false)?;
    e.undo_task_change(page, id, serial)?;
    let restored = snapshot(&e.graph.conn, page)?;
    assert_eq!(restored[&id].block.task_status.as_deref(), Some("todo"));
    assert_eq!(restored[&id].todo_conversion_date.as_deref(), Some(date));
    assert!(matches!(e.undo_task_change(page, id, serial), Err(Error::Conflict(_))));
    e.history(page, true)?;
    assert!(snapshot(&e.graph.conn, page)?[&id].todo_conversion_date.is_none());
    Ok(())
}

#[test]
fn journal_creation_paths_share_identity_without_seed_blocks() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    let date = "2024-02-28";
    assert!(e.find_journal(date)?.is_none());
    let explicit = e.journal(date)?;
    assert!(e.graph.page_blocks(explicit.id)?.is_empty());
    let first = e.submit_note(date, Uuid::new_v4(), "first")?;
    assert_eq!(first.page, explicit);
    assert_eq!(e.graph.page_blocks(explicit.id)?.len(), 1);

    let other = "2024-02-29";
    assert!(e.find_journal(other)?.is_none());
    let id = Uuid::new_v4();
    let second = e.submit_note(other, id, "second")?;
    assert_eq!(e.journal(other)?, second.page);
    assert_eq!(e.submit_note(other, id, "second")?.block, second.block);
    assert_eq!(e.graph.page_blocks(second.page.id)?.len(), 1);
    assert_eq!(e.graph.pages()?.iter().filter(|p| p.journal_date.is_some()).count(), 2);
    Ok(())
}

#[test]
fn oversized_initial_note_saves_like_other_nondestructive_edits() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    let id = Uuid::new_v4();
    let content = "x".repeat(MAX_BYTES);
    let first = e.submit_note("2024-02-29", id, &content)?;
    assert_eq!(first.block.content, content);
    assert_eq!(e.history_state(first.page.id), (false, false));
    let retry = e.submit_note("2024-02-29", id, &content)?;
    assert_eq!(retry.block.id, id);
    assert_eq!(e.graph.page_blocks(first.page.id)?.len(), 1);
    assert_eq!(e.note_state(id)?.revision, Some(0));
    Ok(())
}

#[test]
fn atomic_note_submission_retry_undo_revisions_and_reopen() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("notes.db");
    let mut e = Editor::new(Graph::create(&path)?);
    let target = e.create_page("Target")?;
    let id = Uuid::new_v4();
    let raw = "كتاب می\u{200c}روم ۱۲٣ [[Target]] 😀";
    let first = e.submit_note("2024-02-29", id, raw)?;
    assert_eq!(first.revision, 0);
    assert_eq!(first.block.id, id);
    assert_eq!(first.block.content, raw);
    assert_eq!(first.page.journal_date.as_deref(), Some("2024-02-29"));
    // Simulate a lost acknowledgement: exact retry returns identities, no write/history.
    let retry = e.submit_note("2024-02-29", id, raw)?;
    assert_eq!(retry.page, first.page);
    assert_eq!(retry.block, first.block);
    assert_eq!(e.graph.incoming_links(target.id)?.len(), 1);
    assert_eq!(e.graph.page_blocks(first.page.id)?.len(), 1);
    assert_eq!(e.graph.search_mode("کتاب می روم 123", true)?.len(), 1);
    assert!(e.graph.search("کتاب")?.is_empty());
    e.history(first.page.id, false)?;
    assert!(e.graph.page_blocks(first.page.id)?.is_empty());
    assert!(e.graph.lookup_journal("2024-02-29")?.is_some());
    assert!(e.note_state(id)?.deleted);
    assert_eq!(e.note_state(id)?.revision, Some(1));
    assert!(matches!(e.submit_note("2024-02-29", id, raw), Err(Error::Conflict(_))));
    assert!(e.graph.search_mode("کتاب", true)?.is_empty());
    e.history(first.page.id, true)?;
    assert_eq!(e.note_state(id)?.revision, Some(2));
    assert!(matches!(e.submit_note("2024-02-29", id, raw), Err(Error::Conflict(_))));
    assert_eq!(e.graph.search_mode("کتاب", true)?.len(), 1);
    drop(e);
    let mut e = Editor::new(Graph::open(path)?);
    assert_eq!(e.note_state(id)?.block, Some(first.block));
    assert!(matches!(e.submit_note("2024-02-29", id, raw), Err(Error::Conflict(_))));
    assert!(e.note_state(Uuid::new_v4())?.revision.is_none());
    Ok(())
}

#[test]
fn initial_note_lost_ack_reconciles_after_reopen_without_duplicate() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("lost-ack.db");
    let id = Uuid::new_v4();
    let first = {
        let mut e = Editor::new(Graph::create(&path)?);
        e.submit_note("2024-02-29", id, "durable initial text")?
    };
    let mut e = Editor::new(Graph::open(path)?);
    let retry = e.submit_note("2024-02-29", id, "durable initial text")?;
    assert_eq!(retry.page,first.page);
    assert_eq!(retry.block,first.block);
    assert_eq!(retry.revision,0);
    assert_eq!(e.graph.pages()?.len(),1);
    assert_eq!(e.graph.page_blocks(first.page.id)?.len(),1);
    // Session-only history must not be fabricated by a reconciliation read.
    assert_eq!(e.history_state(first.page.id),(false,false));
    Ok(())
}

#[test]
fn todo_note_creation_is_atomic_idempotent_and_resumes_partial_initial_block() -> Result<()> {
    use crate::TaskStatus;

    let mut e = Editor::new(Graph::in_memory()?);
    let date_of = |e: &Editor, id: Uuid| -> Result<Option<String>> {
        Ok(e.graph.conn.query_row("SELECT todo_conversion_date FROM blocks WHERE id=?1",
            [id.to_string()], |r| r.get::<_, Option<String>>(0))?)
    };
    let id = Uuid::new_v4();
    let first = e.submit_note_with_todo("2024-02-29", id, "کار امروز", true)?;
    assert_eq!(first.revision, 0);
    assert_eq!(first.block.id, id);
    assert_eq!(first.block.content, "کار امروز");
    assert_eq!(first.block.task_status.as_deref(), Some("todo"));
    assert_eq!(date_of(&e, id)?, None);
    assert_eq!(e.graph.page_blocks(first.page.id)?.len(), 1);

    // Lost acknowledgement retry returns the same Todo block without a duplicate.
    let retry = e.submit_note_with_todo("2024-02-29", id, "کار امروز", true)?;
    assert_eq!((retry.page.clone(), retry.block.clone(), retry.revision),
        (first.page.clone(), first.block.clone(), first.revision));
    assert_eq!(date_of(&e, id)?, None);
    assert_eq!(e.graph.page_blocks(first.page.id)?.len(), 1);

    // A plain note retry preserves an already assigned Todo state.
    let plain = e.submit_note("2024-02-29", id, "کار امروز")?;
    assert_eq!(plain.block.task_status.as_deref(), Some("todo"));

    // Simulate an older two-step interruption: the initial block exists without Todo.
    let partial_id = Uuid::new_v4();
    e.submit_note("2024-03-01", partial_id, "ادامه")?;
    assert_eq!(date_of(&e, partial_id)?, None);
    let resumed = e.submit_note_with_todo("2024-03-01", partial_id, "ادامه", true)?;
    assert_eq!(resumed.block.id, partial_id);
    assert_eq!(resumed.block.task_status.as_deref(), Some("todo"));
    assert_eq!(date_of(&e, partial_id)?, None);
    assert_eq!(resumed.revision, 0);
    let page = e.find_journal("2024-03-01")?.expect("journal page");
    assert_eq!(e.graph.page_blocks(page.id)?.len(), 1);

    // A later explicit task state is not overwritten by an ambiguous retry.
    let page_id = first.page.id;
    e.apply(page_id, EditAction::Task {
        id, expected: Some(TaskStatus::Todo), status: Some(TaskStatus::Done),
    }, None)?;
    assert!(matches!(e.submit_note_with_todo("2024-02-29", id, "کار امروز", true), Err(Error::Conflict(_))));
    let block = e.note_state(id)?.block.expect("todo block");
    assert_eq!(block.task_status.as_deref(), Some("done"));
    assert_eq!(e.graph.page_blocks(page_id)?.len(), 1);
    Ok(())
}

#[test]
fn todo_note_creation_rolls_back_page_block_references_and_history_on_failure() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    let target = e.create_page("Target")?;
    let id = Uuid::new_v4();
    e.graph.conn.execute_batch("CREATE TEMP TRIGGER fail_todo_note AFTER INSERT ON inline_references BEGIN SELECT RAISE(ABORT,'injected'); END")?;
    assert!(e.submit_note_with_todo("2024-02-29", id, "[[Target]]", true).is_err());
    assert!(e.graph.lookup_journal("2024-02-29")?.is_none());
    assert!(e.note_state(id)?.revision.is_none());
    assert!(e.graph.incoming_links(target.id)?.is_empty());
    assert_eq!(e.graph.pages()?.len(), 1);
    e.graph.conn.execute_batch("DROP TRIGGER fail_todo_note")?;
    let created = e.submit_note_with_todo("2024-02-29", id, "[[Target]]", true)?;
    assert_eq!(created.block.task_status.as_deref(), Some("todo"));
    assert_eq!(e.graph.incoming_links(target.id)?.len(), 1);
    Ok(())
}

#[test]
fn note_retries_reject_modified_deleted_aba_and_wrong_page() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    let id = Uuid::new_v4();
    let note = e.submit_note("2024-02-29", id, "first")?;
    assert!(matches!(e.submit_note("2024-03-01", id, "first"), Err(Error::Conflict(_))));
    assert!(e.graph.lookup_journal("2024-03-01")?.is_none());
    assert!(matches!(e.submit_note("2024-02-29", id, "other"), Err(Error::Conflict(_))));
    e.apply(note.page.id, EditAction::SaveText { id, expected: "first".into(), revision: 0, content: "other".into() }, None)?;
    assert!(matches!(e.submit_note("2024-02-29", id, "first"), Err(Error::Conflict(_))));
    e.history(note.page.id, false)?;
    assert!(matches!(e.submit_note("2024-02-29", id, "first"), Err(Error::Conflict(_))));
    delete(&mut e, note.page.id, id)?;
    assert!(matches!(e.submit_note("2024-02-29", id, "first"), Err(Error::Conflict(_))));
    let ordinary = e.create_page("Ordinary")?;
    let block = e.graph.create_block(ordinary.id, None, "same")?;
    assert!(matches!(e.submit_note("2024-03-02", block.id, "same"), Err(Error::Conflict(_))));
    assert!(e.graph.lookup_journal("2024-03-02")?.is_none());
    let collision = e.create_page("2024-03-03")?;
    assert!(e.submit_note("2024-03-03", Uuid::new_v4(), "no conversion").is_err());
    assert_eq!(e.graph.page_blocks(collision.id)?.len(), 0);
    for date in ["2024-2-29", "2023-02-29", "2024-02-30"] {
        assert!(e.submit_note(date, Uuid::new_v4(), "text").is_err());
    }
    assert!(e.submit_note("2024-03-04", Uuid::new_v4(), " \n ").is_err());
    Ok(())
}

#[test]
fn note_transaction_rolls_back_page_block_references_indexes_and_history() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    let target = e.create_page("Target")?;
    let id = Uuid::new_v4();
    e.graph.conn.execute_batch("CREATE TEMP TRIGGER fail_note AFTER INSERT ON inline_references BEGIN SELECT RAISE(ABORT,'injected'); END")?;
    assert!(e.submit_note("2024-02-29", id, "كتاب [[Target]]").is_err());
    assert_eq!(e.graph.pages()?.len(), 1);
    assert!(e.graph.lookup_journal("2024-02-29")?.is_none());
    assert!(e.note_state(id)?.revision.is_none());
    assert!(e.graph.search("2024-02-29")?.is_empty());
    assert!(e.graph.search_mode("کتاب", true)?.is_empty());
    assert!(e.graph.incoming_links(target.id)?.is_empty());
    e.graph.conn.execute_batch("DROP TRIGGER fail_note")?;
    let note = e.submit_note("2024-02-29", id, "كتاب [[Target]]")?;
    let renamed = e.rename_page(note.page.id, "Renamed day")?;
    let retry = e.submit_note("2024-02-29", id, "كتاب [[Target]]")?;
    assert_eq!(retry.page, renamed);
    let next = e.submit_note("2024-02-29", Uuid::new_v4(), "second")?;
    assert_eq!(next.page, renamed);
    assert_eq!(next.block.position, 1);
    e.history(renamed.id, false)?;
    assert_eq!(e.graph.page_blocks(renamed.id)?.len(), 1);
    e.history(renamed.id, false)?;
    assert!(e.graph.page_blocks(renamed.id)?.is_empty());
    Ok(())
}

#[test]
fn reliable_text_revisions_reject_stale_aba_and_noops_avoid_writes() -> Result<()> {
    let (mut e, page, id) = setup("base")?;
    let graph_id = e.graph.id()?;
    assert_eq!(e.graph.text_revisions(page)?[&id], 0);
    let r = e.apply(page, EditAction::SaveText { id, expected: "base".into(), revision: 0, content: "next".into() }, None)?;
    assert_eq!(r.revisions[&id], 1);
    assert!(e.apply(page, EditAction::SaveText { id, expected: "next".into(), revision: 0, content: "lost".into() }, None).is_err());
    e.history(page, false)?;
    assert_eq!(e.graph.text_revisions(page)?[&id], 2);
    assert!(e.apply(page, EditAction::SaveText { id, expected: "base".into(), revision: 0, content: "stale".into() }, None).is_err());
    let r = e.apply(page, EditAction::SaveText { id, expected: "base".into(), revision: 2, content: "base".into() }, None)?;
    assert_eq!(r.revisions[&id], 2);
    assert_eq!(e.graph.id()?, graph_id);
    Ok(())
}

fn delete(e: &mut Editor, page: Uuid, id: Uuid) -> Result<EditResult> {
    let preview = e.prepare_delete(page, id)?;
    e.apply(page, EditAction::Delete { id, token: preview.token }, None)
}

#[test]
fn subtree_delete_restores_exact_metadata_order_and_reopens() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("delete.sqlite3");
    let mut g = Graph::create(&path)?;
    let p = g.create_page("Outline")?;
    let target = g.create_page("Target")?;
    let a = g.create_block(p.id, None, "before")?;
    let b = g.create_block(p.id, None, "[[Target]]")?;
    let child = g.create_block(p.id, Some(b.id), "child")?;
    let grand = g.create_block(p.id, Some(child.id), "grandchild")?;
    g.create_block(p.id, None, "after")?;
    g.set_block_property(child.id, "data", &serde_json::json!({"x": [1, "سلام"]}))?;
    g.set_task_status(grand.id, Some(crate::TaskStatus::Doing))?;
    g.add_reference(grand.id, target.id)?;
    let mut e = Editor::new(g);
    let before = snapshot(&e.graph.conn, p.id)?;
    let preview = e.prepare_delete(p.id, b.id)?;
    assert_eq!(preview.count, 3); assert!(preview.requires_confirmation);
    let result = e.apply(p.id, EditAction::Delete { id: b.id, token: preview.token }, None)?;
    assert_eq!(result.removed.len(), 3); assert_eq!(result.focus_id, Some(a.id));
    let after = snapshot(&e.graph.conn, p.id)?;
    assert!(e.graph.incoming_links(target.id)?.is_empty());
    e.history(p.id, false)?;
    assert_eq!(snapshot(&e.graph.conn, p.id)?, before);
    assert_eq!(e.graph.incoming_links(target.id)?.len(), 2);
    e.history(p.id, true)?; assert_eq!(snapshot(&e.graph.conn, p.id)?, after);
    drop(e);
    let g = Graph::open(&path)?;
    assert_eq!(snapshot(&g.conn, p.id)?, after);
    assert!(!g.conn.prepare("PRAGMA foreign_key_check")?.exists([])?);
    assert_eq!(g.conn.query_row("PRAGMA integrity_check", [], |r| r.get::<_, String>(0))?, "ok");
    Ok(())
}

#[test]
fn deletion_previews_reject_stale_content_topology_metadata_and_tokens() -> Result<()> {
    for change in ["content", "child", "property", "token", "page"] {
        let (mut e, page, id) = setup("old")?;
        let preview = e.prepare_delete(page, id)?;
        match change {
            "content" => { save(&mut e, page, id, "old", "new", None)?; }
            "child" => { e.graph.create_block(page, Some(id), "new")?; }
            "property" => e.graph.set_block_property(id, "x", &serde_json::json!(1))?,
            _ => {}
        }
        let before = snapshot(&e.graph.conn, page)?;
        let token = if change == "token" { Uuid::new_v4() } else { preview.token };
        let request_page = if change == "page" { e.graph.create_page("Other")?.id } else { page };
        assert!(e.apply(request_page, EditAction::Delete { id, token }, None).is_err());
        assert_eq!(snapshot(&e.graph.conn, page)?, before);
    }
    Ok(())
}

#[test]
fn deletion_empty_last_nested_and_rollback() -> Result<()> {
    let (mut e, page, root) = setup("")?;
    assert!(!e.prepare_delete(page, root)?.requires_confirmation);
    delete(&mut e, page, root)?; assert!(e.graph.page_blocks(page)?.is_empty());
    e.history(page, false)?;
    let child = e.graph.create_block(page, Some(root), "")?.id;
    assert!(!e.prepare_delete(page, child)?.requires_confirmation);
    delete(&mut e, page, child)?; e.history(page, false)?;
    let before = snapshot(&e.graph.conn, page)?;
    let state = e.history_state(page);
    e.graph.conn.execute_batch("CREATE TRIGGER fail_delete BEFORE DELETE ON blocks WHEN OLD.parent_id IS NULL BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    assert!(delete(&mut e, page, root).is_err());
    assert_eq!(snapshot(&e.graph.conn, page)?, before); assert_eq!(e.history_state(page), state);
    e.graph.conn.execute_batch("DROP TRIGGER fail_delete;")?;
    delete(&mut e, page, root)?;
    e.graph.conn.execute_batch("CREATE TRIGGER fail_restore BEFORE INSERT ON blocks WHEN NEW.parent_id IS NOT NULL BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    assert!(e.history(page, false).is_err()); assert!(e.graph.page_blocks(page)?.is_empty());
    assert!(e.history_state(page).0);
    e.graph.conn.execute_batch("DROP TRIGGER fail_restore;")?;
    e.history(page, false)?; assert_eq!(snapshot(&e.graph.conn, page)?, before);
    e.graph.conn.execute_batch("CREATE TRIGGER fail_redo BEFORE DELETE ON blocks WHEN OLD.parent_id IS NULL BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    assert!(e.history(page, true).is_err()); assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert!(e.history_state(page).1);
    Ok(())
}

#[test]
fn nested_deletion_keeps_siblings_and_rejects_unexpected_redo_descendants() -> Result<()> {
    let (mut e, page, root) = setup("root")?;
    let first = e.graph.create_block(page, Some(root), "first")?.id;
    let middle = e.graph.create_block(page, Some(root), "middle")?.id;
    let last = e.graph.create_block(page, Some(root), "last")?.id;
    e.graph.create_block(page, Some(middle), "child")?;
    let before = snapshot(&e.graph.conn, page)?;
    let result = delete(&mut e, page, middle)?;
    assert_eq!(result.focus_id, Some(first));
    assert_eq!(ids(&e, page, Some(root))?, vec![first, last]);
    e.history(page, false)?; assert_eq!(snapshot(&e.graph.conn, page)?, before);
    e.graph.create_block(page, Some(middle), "unexpected")?;
    let changed = snapshot(&e.graph.conn, page)?;
    assert!(matches!(e.history(page, true), Err(Error::Conflict(_))));
    assert_eq!(snapshot(&e.graph.conn, page)?, changed);
    assert!(e.history_state(page).1);
    Ok(())
}

#[test]
fn deep_subtree_delete_undo_redo_and_oversized_deletion_fail_safely() -> Result<()> {
    let (mut e, page, root) = setup("root")?;
    let mut parent = root;
    for _ in 0..1100 { parent = e.graph.create_block(page, Some(parent), "deep")?.id; }
    let before = snapshot(&e.graph.conn, page)?;
    assert_eq!(e.prepare_delete(page, root)?.count, 1101);
    delete(&mut e, page, root)?;
    e.history(page, false)?; assert_eq!(snapshot(&e.graph.conn, page)?, before);
    e.history(page, true)?; assert!(e.graph.page_blocks(page)?.is_empty());
    let id = e.graph.create_block(page, None, &"x".repeat(MAX_BYTES))?.id;
    assert!(delete(&mut e, page, id).is_err());
    assert_eq!(e.graph.page_blocks(page)?.len(), 1);
    assert!(!e.graph.conn.prepare("PRAGMA foreign_key_check")?.exists([])?);
    Ok(())
}

#[test]
fn task_history_conflicts_rollback_split_and_reopen() -> Result<()> {
    use crate::TaskStatus;
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("tasks.sqlite3");
    let mut graph = Graph::create(&path)?;
    let page = graph.create_page("Tasks")?.id;
    let id = graph.create_block(page, None, "[[Tasks]]")?.id;
    let mut editor = Editor::new(graph);
    let task = |expected, status| EditAction::Task { id, expected, status };
    editor.apply(page, task(None, Some(TaskStatus::Todo)), None)?;
    assert!(editor.apply(page, task(None, Some(TaskStatus::Done)), None).is_err());
    editor.apply(page, task(Some(TaskStatus::Todo), Some(TaskStatus::Doing)), None)?;
    editor.apply(page, task(Some(TaskStatus::Doing), Some(TaskStatus::Done)), None)?;
    editor.history(page, false)?;
    assert_eq!(editor.graph().page_blocks(page)?[0].task_status.as_deref(), Some("doing"));
    editor.history(page, true)?;
    editor.graph.conn.execute_batch("CREATE TRIGGER fail_task BEFORE UPDATE OF task_status ON blocks BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    assert!(editor.apply(page, task(Some(TaskStatus::Done), None), None).is_err());
    assert!(editor.history(page, false).is_err());
    editor.graph.conn.execute_batch("DROP TRIGGER fail_task;")?;
    assert_eq!(editor.history_state(page), (true, false));
    let new = editor.apply(page, EditAction::Split { id, start:0, end:0 }, None)?.focus_id.unwrap();
    let blocks = editor.graph().page_blocks(page)?;
    assert_eq!(blocks.iter().find(|b| b.id == id).unwrap().task_status.as_deref(), Some("done"));
    assert_eq!(blocks.iter().find(|b| b.id == new).unwrap().task_status, None);
    editor.history(page, false)?;
    drop(editor);
    let graph = Graph::open(&path)?;
    assert_eq!(graph.page_blocks(page)?[0].task_status.as_deref(), Some("done"));
    assert_eq!(graph.incoming_links(page)?[0].id, id);
    assert!(serde_json::from_str::<EditAction>(&format!(r#"{{"kind":"task","id":"{id}","expected":null,"status":"bogus"}}"#)).is_err());
    Ok(())
}

#[test]
fn inline_reference_resolution_rename_split_and_history() -> Result<()> {
    let (mut editor, page, id) = setup("")?;
    let text = "[[سلام]] [[ سلام ]] [[Future]] [[ ]] [[bad\nlink]]";
    save(&mut editor, page, id, "", text, None)?;
    assert_eq!(editor.graph().inline_references(page)?.len(), 2);
    let target = editor.create_page("سلام")?;
    assert_eq!(editor.graph().incoming_links(target.id)?[0].id, id);
    editor.rename_page(target.id, "Renamed")?;
    // All parsed tokens naming the old title are rewritten immediately.
    assert_eq!(editor.graph().page_blocks(page)?[0].content,
        "[[Renamed]] [[Renamed]] [[Future]] [[ ]] [[bad\nlink]]");
    assert_eq!(editor.graph().incoming_links(target.id)?[0].id, id);
    assert_eq!(editor.graph().inline_references(page)?.iter()
        .find(|link| link.target_page_id == Some(target.id)).unwrap().label, "Renamed");
    // Rewritten blocks keep history rebased onto the new title instead of clearing it.
    assert_eq!(editor.history_state(page), (true, false));
    editor.history(page, false)?;
    assert_eq!(editor.graph().page_blocks(page)?[0].content, "");
    assert_eq!(editor.history_state(page), (false, true));
    editor.history(page, true)?;
    assert_eq!(editor.graph().page_blocks(page)?[0].content,
        "[[Renamed]] [[Renamed]] [[Future]] [[ ]] [[bad\nlink]]");
    assert_eq!(editor.graph().incoming_links(target.id)?[0].id, id);
    let reused = editor.create_page("سلام")?;
    assert_ne!(reused.id, target.id);
    assert!(editor.graph().incoming_links(reused.id)?.is_empty());
    let future = editor.create_page("Future")?;
    let split = editor.apply(page, EditAction::Split { id, start:0, end:0 }, None)?.focus_id.unwrap();
    assert_eq!(editor.graph().incoming_links(target.id)?[0].id, split);
    assert_eq!(editor.graph().incoming_links(future.id)?[0].id, split);
    editor.history(page, false)?;
    assert_eq!(editor.graph().incoming_links(target.id)?[0].id, id);
    editor.history(page, true)?;
    assert_eq!(editor.graph().incoming_links(target.id)?[0].id, split);
    Ok(())
}

#[test]
fn inline_reference_failure_rolls_back_text_edges_and_history() -> Result<()> {
    let (mut editor, page, id) = setup("before")?;
    let target = editor.create_page("Target")?;
    editor.graph.conn.execute_batch("CREATE TRIGGER fail_links BEFORE INSERT ON inline_references BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    assert!(save(&mut editor, page, id, "before", "[[Target]]", None).is_err());
    assert_eq!(editor.graph().page_blocks(page)?[0].content, "before");
    assert!(editor.graph().incoming_links(target.id)?.is_empty());
    assert_eq!(editor.history_state(page), (false, false));
    editor.graph.conn.execute_batch("DROP TRIGGER fail_links;")?;
    save(&mut editor, page, id, "before", "[[Target]]", None)?;
    editor.graph.conn.execute_batch("CREATE TRIGGER fail_links BEFORE INSERT ON inline_references BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    // Redo will reinsert the link; failed replay leaves the undo/redo stack intact.
    editor.history(page, false)?;
    assert!(editor.history(page, true).is_err());
    assert_eq!(editor.graph().page_blocks(page)?[0].content, "before");
    assert_eq!(editor.history_state(page), (false, true));
    Ok(())
}

#[test]
fn subtree_rename_rebases_rewritten_page_history_and_preserves_journal_identity() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("rename-history.sqlite3");
    let mut g = Graph::create(&path)?;
    let root = g.create_page("graphdesk")?;
    let child = g.create_page("graphdesk/android")?;
    let root_block = g.create_block(root.id, None, "plain")?;
    let child_block = g.create_block(child.id, None, "[[graphdesk]]")?;
    let journal = g.create_journal("2024-02-29")?;
    let journal_block = g.create_block(journal.id, None, "[[graphdesk/android]]")?;
    let mut editor = Editor::new(g);
    save(&mut editor, root.id, root_block.id, "plain", "changed root", None)?;
    save(&mut editor, child.id, child_block.id, "[[graphdesk]]", "[[graphdesk]] tail", None)?;
    save(&mut editor, journal.id, journal_block.id, "[[graphdesk/android]]", "[[graphdesk/android]] day", None)?;
    assert_eq!(editor.history_state(root.id), (true, false));
    assert_eq!(editor.history_state(child.id), (true, false));
    assert_eq!(editor.history_state(journal.id), (true, false));
    let renamed = editor.rename_page(root.id, "project")?;
    assert_eq!(renamed.id, root.id);
    assert_eq!(renamed.title, "project");
    assert_eq!(editor.graph().page_by_id(child.id)?.unwrap().title, "project/android");
    assert_eq!(editor.find_journal("2024-02-29")?.unwrap().id, journal.id);
    // Rewritten pages retain rebased history; no page's unrelated history is dropped.
    assert_eq!(editor.history_state(root.id), (true, false));
    assert_eq!(editor.history_state(child.id), (true, false));
    assert_eq!(editor.history_state(journal.id), (true, false));
    assert_eq!(editor.graph().page_blocks(child.id)?[0].content, "[[project]] tail");
    assert_eq!(editor.graph().page_blocks(journal.id)?[0].content, "[[project/android]] day");
    assert_eq!(editor.graph().incoming_links(root.id)?[0].id, child_block.id);
    assert_eq!(editor.graph().incoming_links(child.id)?[0].id, journal_block.id);
    // Undo restores the original rewritten state, never the stale old title.
    editor.history(child.id, false)?;
    assert_eq!(editor.graph().page_blocks(child.id)?[0].content, "[[project]]");
    assert_eq!(editor.graph().incoming_links(root.id)?[0].id, child_block.id);
    assert_eq!(editor.history_state(child.id), (false, true));
    editor.history(child.id, true)?;
    assert_eq!(editor.graph().page_blocks(child.id)?[0].content, "[[project]] tail");
    editor.history(journal.id, false)?;
    assert_eq!(editor.graph().page_blocks(journal.id)?[0].content, "[[project/android]]");
    assert_eq!(editor.graph().incoming_links(child.id)?[0].id, journal_block.id);
    assert_eq!(editor.history_state(journal.id), (false, true));
    editor.history(journal.id, true)?;
    assert_eq!(editor.graph().page_blocks(journal.id)?[0].content, "[[project/android]] day");
    editor.history(root.id, false)?;
    assert_eq!(editor.graph().page_blocks(root.id)?[0].content, "plain");
    editor.history(root.id, true)?;
    assert_eq!(editor.graph().page_blocks(root.id)?[0].content, "changed root");
    // Rewritten pages can build fresh history after the rename.
    save(&mut editor, journal.id, journal_block.id, "[[project/android]] day", "[[project/android]] day!", None)?;
    assert_eq!(editor.history_state(journal.id), (true, false));
    let renamed_journal = editor.rename_page(journal.id, "Renamed day")?;
    assert_eq!(renamed_journal.journal_date.as_deref(), Some("2024-02-29"));
    assert_eq!(editor.find_journal("2024-02-29")?, Some(renamed_journal));
    drop(editor);
    let reopened = Editor::new(Graph::open(&path)?);
    assert_eq!(reopened.graph.page_by_id(root.id)?.unwrap().title, "project");
    assert_eq!(reopened.graph.page_by_id(child.id)?.unwrap().title, "project/android");
    assert_eq!(reopened.find_journal("2024-02-29")?.unwrap().title, "Renamed day");
    Ok(())
}

#[test]
fn page_workflows_preserve_identity_and_block_history() -> Result<()> {
    let (mut editor, page, id) = setup("before")?;
    save(&mut editor, page, id, "before", "after", None)?;
    assert_eq!(editor.rename_page(page, "  سلام  ")?.id, page);
    assert!(editor.rename_page(page, " ").is_err());
    let journal = editor.journal("2024-02-29")?;
    let renamed = editor.rename_page(journal.id, "Leap day")?;
    assert_eq!(renamed.journal_date.as_deref(), Some("2024-02-29"));
    assert_eq!(editor.journal("2024-02-29")?, renamed);
    let changes = editor.graph.conn.total_changes();
    assert_eq!(editor.find_journal("2024-02-29")?, Some(renamed));
    assert_eq!(editor.find_journal("2024-03-01")?, None);
    assert!(matches!(editor.find_journal("2023-02-29"), Err(Error::Invalid(_))));
    assert!(editor.graph().tasks(crate::TaskFilter::Active, None, 100, 0)?.is_empty());
    assert_eq!(editor.graph.conn.total_changes(), changes);
    assert_eq!(editor.history_state(page), (true, false));
    assert!(editor.journal("2023-02-29").is_err());
    editor.history(page, false)?;
    assert_eq!(editor.graph().page_blocks(page)?[0].content, "before");
    assert_eq!(editor.find_journal("2024-03-01")?, None);
    assert_eq!(editor.history_state(page), (false, true));
    editor.history(page, true)?;
    assert_eq!(editor.graph().page_blocks(page)?[0].content, "after");
    Ok(())
}
use crate::TaskStatus;

fn setup(content: &str) -> Result<(Editor, Uuid, Uuid)> {
    let mut graph = Graph::in_memory()?;
    let page = graph.create_page("Editor")?.id;
    let id = graph.create_block(page, None, content)?.id;
    Ok((Editor::new(graph), page, id))
}

fn save(editor: &mut Editor, page: Uuid, id: Uuid, expected: &str, content: &str, group: Option<Uuid>) -> Result<EditResult> {
    editor.apply(page, EditAction::Save { id, expected: expected.into(), content: content.into() }, group)
}

fn ids(editor: &Editor, page: Uuid, parent: Option<Uuid>) -> Result<Vec<Uuid>> {
    Ok(editor.graph().children(page, parent)?.iter().map(|b| b.id).collect())
}

#[test]
fn serde_contract_and_stable_page_read() -> Result<()> {
    let (mut e, page, id) = setup("سلام")?;
    let action: EditAction = serde_json::from_value(serde_json::json!({"kind":"save", "id": id, "expected":"سلام", "content":"دنیا"})).unwrap();
    let result = e.apply(page, action, None)?;
    let encoded = serde_json::to_value(result).unwrap();
    assert_eq!(encoded["changed"][0]["id"], id.to_string());
    assert_eq!(encoded["removed"], serde_json::json!([]));
    assert_eq!(encoded["can_undo"], true);
    assert_eq!(encoded["can_redo"], false);
    assert_eq!(encoded["focus_id"], id.to_string());
    assert!(matches!(e.graph().page_blocks(Uuid::new_v4()), Err(Error::NotFound)));
    let child = e.graph_mut().create_block(page, Some(id), "nested")?.id;
    let a = e.graph().page_blocks(page)?;
    assert_eq!(a, e.graph().page_blocks(page)?);
    assert_eq!(a.iter().map(|b| b.id).collect::<Vec<_>>(), vec![id, child]);
    Ok(())
}

#[test]
fn recovery_preservation_failure_rolls_back_text_revision_and_history() -> Result<()> {
    let (mut editor, page, id) = setup("initial")?;
    editor.apply(page, EditAction::Save { id, expected: "initial".into(), content: "prior".into() }, None)?;
    let before = editor.note_state(id)?.revision.unwrap();
    let failed = editor.recover_text(page, id, "prior".into(), before, "replacement".into(), || {
        Err(Error::Invalid("private store unavailable".into()))
    });
    assert!(failed.is_err());
    let current = editor.note_state(id)?;
    assert_eq!(current.block.unwrap().content, "prior");
    assert_eq!(current.revision, Some(before));
    assert_eq!(editor.history_state(page), (true, false));
    assert!(matches!(editor.recover_text(page, id, "prior".into(), before + 1, "replacement".into(), || {
        panic!("stale revisions must not preserve or mutate")
    }), Err(Error::Conflict(_))));
    editor.history(page, false)?;
    assert_eq!(editor.note_state(id)?.block.unwrap().content, "initial");
    editor.history(page, true)?;
    assert_eq!(editor.note_state(id)?.block.unwrap().content, "prior");
    Ok(())
}

#[test]
fn recovery_retirement_requires_exact_text_page_and_next_revision() -> Result<()> {
    use crate::recovery::RecoveryStore;
    let (mut editor, page, id) = setup("base")?;
    let dir = tempfile::tempdir()?;
    let mut store = RecoveryStore::open(dir.path().join("private.sqlite3"))?;
    let graph = editor.graph().id()?;
    let revision = editor.note_state(id)?.revision.unwrap();
    let echo = store.put_stream(graph, page, id, Uuid::new_v4(), 1, "base", revision, "saved", 1)?;
    let divergent = store.put_stream(graph, page, id, Uuid::new_v4(), 1, "base", revision, "unsaved", 2)?;
    let wrong_page = store.put_stream(graph, Uuid::new_v4(), id, Uuid::new_v4(), 1, "base", revision, "saved", 3)?;
    let later_revision = store.put_stream(graph, page, id, Uuid::new_v4(), 1, "base", revision + 1, "saved", 4)?;
    let android = store.put_with_fresh_id(graph, page, id, "base", revision, "saved", 5)?;
    let foreign = store.put_stream(Uuid::new_v4(), page, id, Uuid::new_v4(), 1, "base", revision, "saved", 6)?;
    let mut drafts = store.list_with_history(graph, 6)?;
    drafts.push(foreign.clone());
    editor.retire_recovery_echoes(&drafts, |_, _| panic!("no canonical write yet"))?;
    editor.apply(page, EditAction::SaveText { id, expected:"base".into(), revision, content:"saved".into() }, None)?;
    editor.retire_recovery_echoes(&drafts, |block, ids| {
        assert_eq!(ids, [echo.id]); store.remove(graph, block, ids)
    })?;
    drop(store);
    let mut store = RecoveryStore::open(dir.path().join("private.sqlite3"))?;
    assert_eq!(store.list_with_history(graph, 7)?.iter().map(|d| d.id).collect::<Vec<_>>(),
        [android.id, later_revision.id, wrong_page.id, divergent.id]);
    assert_eq!(store.version(foreign.graph_id, foreign.id, 7)?.id, foreign.id);
    Ok(())
}

#[test]
fn text_delta_conflict_page_scope_and_noops() -> Result<()> {
    let (mut e, page, id) = setup("before")?;
    let other = e.graph_mut().create_page("Other")?.id;
    e.graph_mut().create_block(page, None, "untouched")?;
    let before = snapshot(&e.graph.conn, page)?;
    assert!(matches!(save(&mut e, page, id, "stale", "new", None), Err(Error::Conflict(_))));
    assert!(matches!(save(&mut e, other, id, "before", "new", None), Err(Error::NotFound)));
    assert_eq!(e.history_state(page), (false, false));
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    let result = save(&mut e, page, id, "before", "after", None)?;
    assert_eq!(result.changed.len(), 1);
    assert_eq!(result.changed[0].id, id);
    assert!(result.removed.is_empty());
    let after = snapshot(&e.graph.conn, page)?;
    assert!(save(&mut e, page, id, "after", "after", None)?.changed.is_empty());
    assert_eq!(e.history.pages[&page].undo.len(), 1);
    for action in [EditAction::Indent { id }, EditAction::Outdent { id }, EditAction::Reorder { id, direction: -1 }] {
        assert!(e.apply(page, action, None)?.changed.is_empty());
    }
    assert!(matches!(e.apply(page, EditAction::Reorder { id, direction: 0 }, None), Err(Error::Invalid(_))));
    assert_eq!(snapshot(&e.graph.conn, page)?, after);
    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    e.history(page, true)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, after);
    assert_eq!(e.history_state(other), (false, false));
    Ok(())
}

#[test]
fn split_unicode_selection_metadata_children_and_identity() -> Result<()> {
    let (mut e, page, id) = setup("سلام😀دنیا")?;
    let child = e.graph_mut().create_block(page, Some(id), "child")?.id;
    let next = e.graph_mut().create_block(page, None, "next")?.id;
    e.graph_mut().set_task_status(id, Some(TaskStatus::Doing))?;
    e.graph_mut().set_block_property(id, "nested", &serde_json::json!({"tags":["فارسی"]}))?;
    e.graph_mut().add_reference(id, page)?;
    let before = snapshot(&e.graph.conn, page)?;
    for (start, end) in [(5, 5), (4, 5), (5, 6), (11, 11), (6, 4), (usize::MAX, usize::MAX)] {
        assert!(matches!(e.apply(page, EditAction::Split { id, start, end }, None), Err(Error::Invalid(_))));
        assert_eq!(snapshot(&e.graph.conn, page)?, before);
        assert_eq!(e.history_state(page), (false, false));
    }
    let result = e.apply(page, EditAction::Split { id, start: 4, end: 6 }, None)?;
    let new = result.focus_id.unwrap();
    assert_ne!(new, id);
    assert_eq!(ids(&e, page, None)?, vec![id, new, next]);
    let after = snapshot(&e.graph.conn, page)?;
    assert_eq!(after[&id].block.content, "سلام");
    assert_eq!(after[&new].block.content, "دنیا");
    assert_eq!(after[&id].block.task_status.as_deref(), Some("doing"));
    assert_eq!(after[&child], before[&child]);
    assert_eq!(after[&id].properties, before[&id].properties);
    assert_eq!(after[&id].references, before[&id].references);
    assert!(after[&new].block.task_status.is_none());
    assert!(after[&new].properties.is_empty());
    assert!(after[&new].references.is_empty());
    let undone = e.history(page, false)?;
    assert_eq!(undone.removed, vec![new]);
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    let redone = e.history(page, true)?;
    assert_eq!(redone.focus_id, Some(new));
    assert_eq!(snapshot(&e.graph.conn, page)?, after);
    assert_eq!(e.graph().backlinks(page)?, vec![id]);
    Ok(())
}

#[test]
fn split_endpoints_empty_and_full_selection() -> Result<()> {
    for (text, start, end, prefix, suffix) in [
        ("😀سلام", 0, 0, "", "😀سلام"),
        ("سلام😀", 6, 6, "سلام😀", ""),
        ("😀سلام", 0, 6, "", ""),
        ("", 0, 0, "", ""),
    ] {
        let (mut e, page, id) = setup(text)?;
        let result = e.apply(page, EditAction::Split { id, start, end }, None)?;
        let blocks = e.graph().children(page, None)?;
        assert_eq!(blocks[0].content, prefix);
        assert_eq!(blocks[1].content, suffix);
        assert_eq!(blocks[1].id, result.focus_id.unwrap());
        e.history(page, false)?;
        assert_eq!(e.graph().children(page, None)?.len(), 1);
        assert_eq!(e.graph().children(page, None)?[0].content, text);
    }
    Ok(())
}

#[test]
fn nested_split_keeps_existing_child_groups_and_history_identity() -> Result<()> {
    let (mut e, page, parent) = setup("parent")?;
    let id = e.graph_mut().create_block(page, Some(parent), "a😀b")?.id;
    let next = e.graph_mut().create_block(page, Some(parent), "next")?.id;
    let child = e.graph_mut().create_block(page, Some(id), "child")?.id;
    let before = snapshot(&e.graph.conn, page)?;
    let new = e.apply(page, EditAction::Split { id, start: 1, end: 1 }, None)?.focus_id.unwrap();
    assert_eq!(ids(&e, page, Some(parent))?, vec![id, new, next]);
    assert_eq!(ids(&e, page, Some(id))?, vec![child]);
    assert!(ids(&e, page, Some(new))?.is_empty());
    let after = snapshot(&e.graph.conn, page)?;
    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    e.history(page, true)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, after);
    Ok(())
}

#[test]
fn insert_before_creates_empty_sibling_and_preserves_original() -> Result<()> {
    let (mut e, page, first) = setup("first")?;
    let next = e.graph_mut().create_block(page, None, "next")?.id;
    let child = e.graph_mut().create_block(page, Some(first), "child")?.id;
    e.graph_mut().set_task_status(first, Some(TaskStatus::Doing))?;
    e.graph_mut().set_block_property(first, "meta", &serde_json::json!({"v": 1}))?;
    e.graph_mut().add_reference(first, page)?;
    let before = snapshot(&e.graph.conn, page)?;
    assert!(matches!(e.apply(page, EditAction::InsertBefore { id: Uuid::new_v4() }, None), Err(Error::NotFound)));
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(e.history_state(page), (false, false));

    let result = e.apply(page, EditAction::InsertBefore { id: first }, None)?;
    let inserted = result.focus_id.expect("new focus");
    assert_ne!(inserted, first);
    assert_eq!(ids(&e, page, None)?, vec![inserted, first, next]);
    assert!(ids(&e, page, Some(inserted))?.is_empty());
    assert_eq!(ids(&e, page, Some(first))?, vec![child]);
    let after = snapshot(&e.graph.conn, page)?;
    assert_eq!(after[&inserted].block.content, "");
    assert!(after[&inserted].block.task_status.is_none());
    assert!(after[&inserted].properties.is_empty());
    assert!(after[&inserted].references.is_empty());
    assert_eq!(after[&first].block.content, before[&first].block.content);
    assert_eq!(after[&first].block.task_status, before[&first].block.task_status);
    assert_eq!(after[&first].properties, before[&first].properties);
    assert_eq!(after[&first].references, before[&first].references);
    assert_eq!(after[&first].inline, before[&first].inline);
    assert_eq!(after[&first].updated_at, before[&first].updated_at);
    assert_eq!(after[&child], before[&child]);
    assert_eq!(e.graph().backlinks(page)?, vec![first]);

    let undone = e.history(page, false)?;
    assert_eq!(undone.removed, vec![inserted]);
    assert_eq!(undone.focus_id, Some(first));
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    let redone = e.history(page, true)?;
    assert_eq!(redone.focus_id, Some(inserted));
    assert_eq!(snapshot(&e.graph.conn, page)?, after);

    let parent = e.graph_mut().create_block(page, None, "parent")?.id;
    let nested_first = e.graph_mut().create_block(page, Some(parent), "nested first")?.id;
    let nested_next = e.graph_mut().create_block(page, Some(parent), "nested next")?.id;
    let nested_before = snapshot(&e.graph.conn, page)?;
    let nested = e.apply(page, EditAction::InsertBefore { id: nested_next }, None)?.focus_id.unwrap();
    assert_eq!(ids(&e, page, Some(parent))?, vec![nested_first, nested, nested_next]);
    assert_eq!(ids(&e, page, None)?, vec![inserted, first, next, parent]);
    let nested_after = snapshot(&e.graph.conn, page)?;
    assert_eq!(nested_after[&nested].block.content, "");
    assert_eq!(nested_after[&nested].block.parent_id, Some(parent));
    assert_eq!(nested_after[&nested_next].block.content, "nested next");
    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, nested_before);
    e.history(page, true)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, nested_after);
    Ok(())
}

#[test]
fn append_to_empty_page_undo_redo_preserves_uuid_and_timestamps() -> Result<()> {
    let mut graph = Graph::in_memory()?;
    let page = graph.create_page("Empty")?.id;
    let mut e = Editor::new(graph);
    let result = e.apply(page, EditAction::Append, None)?;
    let id = result.focus_id.unwrap();
    assert_eq!(result.changed.len(), 1);
    assert_eq!(result.changed[0].id, id);
    assert_eq!(result.changed[0].content, "");
    let after = snapshot(&e.graph.conn, page)?;
    assert_eq!(after[&id].block.position, 0);
    assert!(after[&id].block.parent_id.is_none());
    assert!(after[&id].block.task_status.is_none());
    let result = e.history(page, false)?;
    assert_eq!(result.removed, vec![id]);
    assert_eq!(result.focus_id, None);
    assert!(e.graph().page_blocks(page)?.is_empty());
    assert_eq!(e.history(page, true)?.focus_id, Some(id));
    assert_eq!(snapshot(&e.graph.conn, page)?, after);
    Ok(())
}

#[test]
fn indent_outdent_reorder_subtree_and_history() -> Result<()> {
    let (mut e, page, a) = setup("a")?;
    let existing = e.graph_mut().create_block(page, Some(a), "existing")?.id;
    let b = e.graph_mut().create_block(page, None, "b")?.id;
    let c = e.graph_mut().create_block(page, None, "c")?.id;
    let child = e.graph_mut().create_block(page, Some(b), "child")?.id;
    let grandchild = e.graph_mut().create_block(page, Some(child), "grandchild")?.id;
    e.graph_mut().set_task_status(b, Some(TaskStatus::Done))?;
    e.graph_mut().set_block_property(child, "p", &serde_json::json!(42))?;
    e.graph_mut().add_reference(grandchild, page)?;
    let before = snapshot(&e.graph.conn, page)?;
    let mut states = vec![before.clone()];
    e.apply(page, EditAction::Indent { id: b }, None)?;
    assert_eq!(ids(&e, page, Some(a))?, vec![existing, b]);
    assert_eq!(ids(&e, page, Some(b))?, vec![child]);
    states.push(snapshot(&e.graph.conn, page)?);
    e.apply(page, EditAction::Outdent { id: child }, None)?;
    assert_eq!(ids(&e, page, Some(a))?, vec![existing, b, child]);
    assert_eq!(ids(&e, page, Some(child))?, vec![grandchild]);
    states.push(snapshot(&e.graph.conn, page)?);
    e.apply(page, EditAction::Reorder { id: b, direction: -1 }, None)?;
    assert_eq!(ids(&e, page, Some(a))?, vec![b, existing, child]);
    states.push(snapshot(&e.graph.conn, page)?);
    e.apply(page, EditAction::Outdent { id: b }, None)?;
    assert_eq!(ids(&e, page, None)?, vec![a, b, c]);
    states.push(snapshot(&e.graph.conn, page)?);
    for state in states.iter().rev().skip(1) {
        e.history(page, false)?;
        assert_eq!(&snapshot(&e.graph.conn, page)?, state);
    }
    for state in states.iter().skip(1) {
        e.history(page, true)?;
        assert_eq!(&snapshot(&e.graph.conn, page)?, state);
    }
    assert_eq!(e.graph().backlinks(page)?, vec![grandchild]);
    Ok(())
}

#[test]
fn remove_empty_is_safe_leaf_only_and_reversible() -> Result<()> {
    for guard in [
        "last", "content", "whitespace", "child", "done", "property", "reference",
        "todo-content", "todo-child", "todo-done", "todo-property",
    ] {
        let (mut e, page, id) = setup("")?;
        if guard != "last" { e.graph_mut().create_block(page, None, "other")?; }
        match guard {
            "content" => e.graph_mut().update_block(id, "text")?,
            "whitespace" => e.graph_mut().update_block(id, " ")?,
            "child" => { e.graph_mut().create_block(page, Some(id), "child")?; }
            "done" => e.graph_mut().set_task_status(id, Some(TaskStatus::Done))?,
            "property" => e.graph_mut().set_block_property(id, "p", &serde_json::json!(null))?,
            "reference" => e.graph_mut().add_reference(id, page)?,
            "todo-content" => {
                e.graph_mut().set_task_status(id, Some(TaskStatus::Todo))?;
                e.graph_mut().update_block(id, "text")?;
            }
            "todo-child" => {
                e.graph_mut().set_task_status(id, Some(TaskStatus::Todo))?;
                e.graph_mut().create_block(page, Some(id), "child")?;
            }
            "todo-done" => e.graph_mut().set_task_status(id, Some(TaskStatus::Done))?,
            "todo-property" => {
                e.graph_mut().set_task_status(id, Some(TaskStatus::Todo))?;
                e.graph_mut().set_block_property(id, "p", &serde_json::json!(null))?;
            }
            _ => {}
        }
        let before = snapshot(&e.graph.conn, page)?;
        assert!(matches!(e.apply(page, EditAction::RemoveEmpty { id }, None), Err(Error::Invalid(_))), "{guard}");
        assert_eq!(snapshot(&e.graph.conn, page)?, before);
        assert_eq!(e.history_state(page), (false, false));
    }
    let (mut e, page, first) = setup("")?;
    let second = e.graph_mut().create_block(page, None, "")?.id;
    let third = e.graph_mut().create_block(page, None, "third")?.id;
    let before = snapshot(&e.graph.conn, page)?;
    let result = e.apply(page, EditAction::RemoveEmpty { id: second }, None)?;
    assert_eq!(result.removed, vec![second]);
    assert_eq!(result.focus_id, Some(first));
    assert!(result.changed.is_empty());
    assert_eq!(ids(&e, page, None)?, vec![first, third]);
    let after = snapshot(&e.graph.conn, page)?;
    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    e.history(page, true)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, after);
    let result = e.apply(page, EditAction::RemoveEmpty { id: first }, None)?;
    assert_eq!(result.focus_id, Some(third));

    // A nested empty leaf is removable at any depth; focus falls back from the
    // previous sibling to the next sibling, then to the parent.
    let (mut e, page, parent) = setup("parent")?;
    let only = e.graph_mut().create_block(page, Some(parent), "")?.id;
    let first_child = e.graph_mut().create_block(page, Some(parent), "")?.id;
    let second_child = e.graph_mut().create_block(page, Some(parent), "")?.id;
    let before = snapshot(&e.graph.conn, page)?;
    let result = e.apply(page, EditAction::RemoveEmpty { id: only }, None)?;
    assert_eq!(result.focus_id, Some(first_child));
    let result = e.apply(page, EditAction::RemoveEmpty { id: first_child }, None)?;
    assert_eq!(result.focus_id, Some(second_child));
    let result = e.apply(page, EditAction::RemoveEmpty { id: second_child }, None)?;
    assert_eq!(result.focus_id, Some(parent));
    assert_eq!(ids(&e, page, Some(parent))?, Vec::<Uuid>::new());
    for _ in 0..3 { e.history(page, false)?; }
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    Ok(())
}

#[test]
fn remove_empty_todo_clears_sole_block_and_deletes_multi_block_reversibly() -> Result<()> {
    // A sole empty metadata-free TODO stays an editable plain bullet with the
    // same block ID and focus; undo/redo restore its task status in place.
    let (mut e, page, id) = setup("")?;
    e.graph_mut().set_task_status_with_date(
        id, None, Some(TaskStatus::Todo), Some("2024-02-29"),
    )?;
    let before = snapshot(&e.graph.conn, page)?;
    let result = e.apply(page, EditAction::RemoveEmpty { id }, None)?;
    assert!(result.removed.is_empty());
    assert_eq!(result.focus_id, Some(id));
    assert_eq!(result.changed.len(), 1);
    assert_eq!(result.changed[0].id, id);
    assert_eq!(result.changed[0].task_status, None);
    let after = snapshot(&e.graph.conn, page)?;
    assert_eq!(ids(&e, page, None)?, vec![id]);
    assert_eq!(after[&id].block.task_status, None);
    assert_eq!(after[&id].todo_conversion_date, None);
    assert_eq!(after[&id].block.content, "");
    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(snapshot(&e.graph.conn, page)?[&id].block.task_status.as_deref(), Some("todo"));
    assert_eq!(snapshot(&e.graph.conn, page)?[&id].todo_conversion_date.as_deref(), Some("2024-02-29"));
    e.history(page, true)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, after);

    // A sole empty TODO with metadata or children is never silently stripped.
    for guard in ["property", "child"] {
        let (mut e, page, id) = setup("")?;
        e.graph_mut().set_task_status(id, Some(TaskStatus::Todo))?;
        if guard == "property" {
            e.graph_mut().set_block_property(id, "priority", &serde_json::json!("high"))?;
        } else {
            e.graph_mut().create_block(page, Some(id), "child")?;
        }
        let before = snapshot(&e.graph.conn, page)?;
        assert!(matches!(e.apply(page, EditAction::RemoveEmpty { id }, None), Err(Error::Invalid(_))), "{guard}");
        assert_eq!(snapshot(&e.graph.conn, page)?, before);
        assert_eq!(e.history_state(page), (false, false));
    }

    // A multi-block empty TODO is deleted; undo restores its original ID and
    // task status at the original position.
    let (mut e, page, first) = setup("before")?;
    let todo = e.graph_mut().create_block(page, None, "")?.id;
    let third = e.graph_mut().create_block(page, None, "third")?.id;
    e.graph_mut().set_task_status(todo, Some(TaskStatus::Todo))?;
    let before = snapshot(&e.graph.conn, page)?;
    let result = e.apply(page, EditAction::RemoveEmpty { id: todo }, None)?;
    assert_eq!(result.removed, vec![todo]);
    assert_eq!(result.focus_id, Some(first));
    assert_eq!(ids(&e, page, None)?, vec![first, third]);
    let after = snapshot(&e.graph.conn, page)?;
    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(snapshot(&e.graph.conn, page)?[&todo].block.task_status.as_deref(), Some("todo"));
    assert_eq!(ids(&e, page, None)?, vec![first, todo, third]);
    e.history(page, true)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, after);
    assert_eq!(ids(&e, page, None)?, vec![first, third]);
    Ok(())
}

#[test]
fn keyboard_empty_leaf_deletion_preserves_following_subtree_and_task_history() -> Result<()> {
    let (mut e, page, parent) = setup("parent")?;
    let empty = e.graph_mut().create_block(page, Some(parent), "")?.id;
    let next = e.graph_mut().create_block(page, Some(parent), "فارسی / English")?.id;
    let child = e.graph_mut().create_block(page, Some(next), "unchanged")?.id;
    e.graph_mut().set_task_status(next, Some(TaskStatus::Doing))?;
    e.graph_mut().set_block_property(next, "keep", &serde_json::json!(42))?;
    e.graph_mut().add_reference(child, page)?;
    let before = snapshot(&e.graph.conn, page)?;
    let forward = e.apply(page, EditAction::DeleteEmptyLeaf { id: empty, forward: true, expected_task: None }, None)?;
    assert_eq!(forward.removed, vec![empty]);
    assert_eq!(forward.focus_id, Some(next));
    assert!(forward.changed.is_empty());
    let mut after = before.clone(); after.remove(&empty);
    assert_eq!(snapshot(&e.graph.conn, page)?, after);
    assert_eq!(e.history(page, false)?.focus_id, Some(empty));
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(e.history(page, true)?.focus_id, Some(next));
    assert_eq!(snapshot(&e.graph.conn, page)?, after);
    e.history(page, false)?;

    e.apply(page, EditAction::Task { id: empty, expected: None, status: Some(TaskStatus::Todo) }, None)?;
    let with_task = snapshot(&e.graph.conn, page)?;
    let backward = e.apply(page, EditAction::DeleteEmptyLeaf { id: empty, forward: false, expected_task: Some(TaskStatus::Todo) }, None)?;
    assert_eq!(backward.focus_id, Some(parent));
    assert_eq!(backward.removed, vec![empty]);
    assert!(e.graph.tasks(crate::TaskFilter::Active, None, 100, 0)?.iter().all(|task| task.id != empty));
    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, with_task);
    assert!(e.graph.tasks(crate::TaskFilter::Active, None, 100, 0)?.iter().any(|task| task.id == empty));
    e.history(page, true)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, after);
    Ok(())
}

#[test]
fn keyboard_empty_leaf_deletion_rechecks_metadata_topology_and_boundaries() -> Result<()> {
    for guard in ["last", "content", "whitespace", "child", "property", "reference", "priority", "stale task", "no sibling"] {
        let (mut e, page, id) = setup("")?;
        if guard != "last" && guard != "no sibling" { e.graph_mut().create_block(page, None, "next")?; }
        match guard {
            "content" => e.graph_mut().update_block(id, "changed")?,
            "whitespace" => e.graph_mut().update_block(id, " ")?,
            "child" => { e.graph_mut().create_block(page, Some(id), "child")?; }
            "property" => e.graph_mut().set_block_property(id, "keep", &serde_json::json!(true))?,
            "reference" => e.graph_mut().add_reference(id, page)?,
            "stale task" => e.graph_mut().set_task_status(id, Some(TaskStatus::Doing))?,
            "no sibling" => { let parent = e.graph_mut().create_block(page, None, "parent")?.id; e.graph_mut().move_block(id, Some(parent), 0)?; }
            "last" | "priority" => e.graph_mut().set_task_status(id, Some(TaskStatus::Todo))?,
            _ => {}
        }
        if guard == "priority" {
            e.apply(page, EditAction::SetTaskPriority { id, priority: Some(crate::TaskPriority::High) }, None)?;
        }
        let before = snapshot(&e.graph.conn, page)?;
        let history_before = e.history_state(page);
        let result = e.apply(page, EditAction::DeleteEmptyLeaf { id, forward: guard != "last",
            expected_task: matches!(guard, "last" | "priority").then_some(TaskStatus::Todo) }, None)?;
        assert!(result.removed.is_empty() && result.focus_id.is_none(), "{guard}");
        assert_eq!(snapshot(&e.graph.conn, page)?, before, "{guard}");
        assert_eq!(e.history_state(page), history_before);
    }
    Ok(())
}

#[test]
fn saves_group_only_consecutively_persist_and_invalidate_redo() -> Result<()> {
    let (mut e, page, id) = setup("a")?;
    let second = e.graph_mut().create_block(page, None, "x")?.id;
    let group = Some(Uuid::new_v4());
    save(&mut e, page, id, "a", "ab", group)?;
    assert_eq!(e.graph().children(page, None)?[0].content, "ab");
    save(&mut e, page, id, "ab", "abc", group)?;
    assert_eq!(e.history.pages[&page].undo.len(), 1);
    assert_eq!(e.graph().children(page, None)?[0].content, "abc");
    let before_failure = snapshot(&e.graph.conn, page)?;
    assert!(save(&mut e, page, id, "bad", "oops", group).is_err());
    assert_eq!(snapshot(&e.graph.conn, page)?, before_failure);
    assert_eq!(e.history.pages[&page].undo.len(), 1);
    e.history(page, false)?;
    assert_eq!(e.graph().children(page, None)?[0].content, "a");
    assert_eq!(e.history_state(page), (false, true));
    assert!(save(&mut e, page, id, "bad", "oops", None).is_err());
    assert_eq!(e.history_state(page), (false, true));
    e.history(page, true)?;
    assert_eq!(e.graph().children(page, None)?[0].content, "abc");
    save(&mut e, page, second, "x", "y", group)?;
    save(&mut e, page, id, "abc", "abcd", group)?;
    assert_eq!(e.history.pages[&page].undo.len(), 3);
    e.history(page, false)?;
    save(&mut e, page, id, "abc", "branch", group)?;
    assert_eq!(e.history_state(page), (true, false));
    e.history(page, false)?;
    assert_eq!(e.graph().children(page, None)?[0].content, "abc");
    Ok(())
}

#[test]
fn history_is_page_scoped_but_mutable_graph_access_clears_every_page() -> Result<()> {
    let (mut e, page, id) = setup("a")?;
    let other = e.graph_mut().create_page("Other")?.id;
    let other_id = e.graph_mut().create_block(other, None, "b")?.id;
    let group = Some(Uuid::new_v4());
    save(&mut e, page, id, "a", "aa", group)?;
    e.create_page("New empty page preserves history")?;
    assert_eq!(e.history_state(page), (true, false));
    save(&mut e, other, other_id, "b", "bb", group)?;
    save(&mut e, page, id, "aa", "aaa", group)?;
    assert_eq!(e.history.pages[&page].undo.len(), 2);
    e.history(page, false)?;
    assert_eq!(e.graph().children(other, None)?[0].content, "bb");
    e.history(other, false)?;
    assert_eq!(e.graph().children(page, None)?[0].content, "aa");
    assert!(matches!(e.history(Uuid::new_v4(), false), Err(Error::NotFound)));
    assert_eq!(e.history_state(page), (true, true));
    let _ = e.graph_mut();
    assert_eq!(e.history_state(page), (false, false));
    assert_eq!(e.history_state(other), (false, false));
    Ok(())
}

#[test]
fn history_metadata_preconditions_and_cascade_guard_fail_without_changes() -> Result<()> {
    let (mut e, page, id) = setup("a")?;
    e.graph_mut().set_block_property(id, "p", &serde_json::json!(1))?;
    save(&mut e, page, id, "a", "b", None)?;
    let saved = snapshot(&e.graph.conn, page)?;
    for column in ["created_at", "updated_at"] {
        e.graph.conn.execute(&format!("UPDATE blocks SET {column}={column}+1 WHERE id=?1"), [id.to_string()])?;
        let mutated = snapshot(&e.graph.conn, page)?;
        assert!(matches!(e.history(page, false), Err(Error::Conflict(_))));
        assert_eq!(snapshot(&e.graph.conn, page)?, mutated);
        assert_eq!(e.history_state(page), (true, false));
        e.graph.conn.execute(&format!("UPDATE blocks SET {column}={column}-1 WHERE id=?1"), [id.to_string()])?;
    }
    e.graph.set_task_status(id, Some(TaskStatus::Todo))?;
    assert!(matches!(e.history(page, false), Err(Error::Conflict(_))));
    e.graph.conn.execute("UPDATE blocks SET task_status=NULL,updated_at=?2 WHERE id=?1", params![id.to_string(), saved[&id].updated_at])?;
    // Private test-only bypass: simulate a caller missing invalidation on this connection.
    e.graph.set_block_property(id, "p", &serde_json::json!(2))?;
    let changed = snapshot(&e.graph.conn, page)?;
    assert!(matches!(e.history(page, false), Err(Error::Conflict(_))));
    assert_eq!(snapshot(&e.graph.conn, page)?, changed);
    assert_eq!(e.history_state(page), (true, false));
    e.graph.set_block_property(id, "p", &serde_json::json!(1))?;
    e.history(page, false)?;
    e.graph.add_reference(id, page)?;
    assert!(matches!(e.history(page, true), Err(Error::Conflict(_))));
    assert_eq!(e.history_state(page), (false, true));
    e.graph.remove_reference(id, page)?;
    e.history(page, true)?;
    let added = e.apply(page, EditAction::Append, None)?.focus_id.unwrap();
    let child = e.graph.create_block(page, Some(added), "must survive")?.id;
    let before = snapshot(&e.graph.conn, page)?;
    assert!(matches!(e.history(page, false), Err(Error::Conflict(_))));
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(ids(&e, page, Some(added))?, vec![child]);
    assert_eq!(e.history.pages[&page].undo.len(), 2);
    Ok(())
}

#[test]
fn history_preserves_todo_conversion_date_and_created_at_through_replay() -> Result<()> {
    let (mut e, page, id) = setup("before")?;
    let date = "2024-02-29";
    let original_created = 17;
    let original_updated = 23;
    e.graph.conn.execute(
        "UPDATE blocks SET todo_conversion_date=?2,created_at=?3,updated_at=?4 WHERE id=?1",
        params![id.to_string(), date, original_created, original_updated],
    )?;
    let before = snapshot(&e.graph.conn, page)?;
    assert_eq!(before[&id].todo_conversion_date.as_deref(), Some(date));
    assert_eq!(before[&id].created_at, original_created);

    // Update replay preserves the date and original created_at without clocks.
    save(&mut e, page, id, "before", "after", None)?;
    let after_save = snapshot(&e.graph.conn, page)?;
    assert_eq!(after_save[&id].todo_conversion_date.as_deref(), Some(date));
    assert_eq!(after_save[&id].created_at, original_created);

    // Existing replay guards reject a stale conversion date instead of dropping it.
    e.graph.conn.execute("UPDATE blocks SET todo_conversion_date='2000-01-01' WHERE id=?1", [id.to_string()])?;
    let stale = snapshot(&e.graph.conn, page)?;
    assert!(matches!(e.history(page, false), Err(Error::Conflict(_))));
    assert_eq!(snapshot(&e.graph.conn, page)?, stale);
    assert_eq!(e.history_state(page), (true, false));
    e.graph.conn.execute("UPDATE blocks SET todo_conversion_date=?2 WHERE id=?1", params![id.to_string(), date])?;

    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    e.history(page, true)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, after_save);

    // Delete replay removes the row; undo reinsert restores exact date/timestamps.
    let preview = e.prepare_delete(page, id)?;
    e.apply(page, EditAction::Delete { id, token: preview.token }, None)?;
    assert!(e.graph().page_blocks(page)?.is_empty());
    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, after_save);
    let restored: (Option<String>, i64, i64) = e.graph.conn.query_row(
        "SELECT todo_conversion_date,created_at,updated_at FROM blocks WHERE id=?1",
        [id.to_string()],
        |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)),
    )?;
    assert_eq!(restored, (Some(date.to_owned()), original_created, after_save[&id].updated_at));
    e.history(page, true)?;
    assert!(e.graph().page_blocks(page)?.is_empty());
    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?, after_save);
    Ok(())
}

#[test]
fn explicit_todo_date_lifecycle_cas_demotion_reconversion_and_history() -> Result<()> {
    use crate::TaskStatus;
    let (mut e, page, id) = setup("Task")?;
    let date_of = |e: &Editor| -> Result<Option<String>> {
        Ok(e.graph.conn.query_row(
            "SELECT todo_conversion_date FROM blocks WHERE id=?1",
            [id.to_string()], |r| r.get::<_, Option<String>>(0),
        )?)
    };
    let status_of = |e: &Editor| -> Result<Option<String>> {
        Ok(e.graph.conn.query_row(
            "SELECT task_status FROM blocks WHERE id=?1",
            [id.to_string()], |r| r.get::<_, Option<String>>(0),
        )?)
    };
    let action = |expected: Option<TaskStatus>, status: Option<TaskStatus>, date: Option<&str>| {
        EditAction::TaskWithDate { id, expected, status, date: date.map(str::to_owned) }
    };

    // New explicit conversions require a canonical Gregorian civil date.
    assert!(matches!(e.apply(page, action(None, Some(TaskStatus::Todo), None), None), Err(Error::Invalid(_))));
    for invalid in ["2024-02-30", "2024-2-29", "2024-02-29T00:00:00"] {
        assert!(matches!(
            e.apply(page, action(None, Some(TaskStatus::Todo), Some(invalid)), None),
            Err(Error::Invalid(_))
        ));
    }
    assert_eq!((status_of(&e)?, date_of(&e)?), (None, None));
    assert_eq!(e.history_state(page), (false, false));

    let first = "2024-02-29";
    e.apply(page, action(None, Some(TaskStatus::Todo), Some(first)), None)?;
    assert_eq!((status_of(&e)?.as_deref(), date_of(&e)?.as_deref()), (Some("todo"), Some(first)));

    // Same-task text/priority and Todo -> Done -> reopen preserve the stored date.
    e.apply(page, EditAction::Save { id, expected: "Task".into(), content: "Edited".into() }, None)?;
    e.apply(page, EditAction::SetTaskPriority { id, priority: Some(crate::TaskPriority::High) }, None)?;
    assert_eq!(date_of(&e)?.as_deref(), Some(first));
    e.apply(page, action(Some(TaskStatus::Todo), Some(TaskStatus::Done), Some("2024-03-01")), None)?;
    assert_eq!(date_of(&e)?.as_deref(), Some(first));
    e.apply(page, action(Some(TaskStatus::Done), Some(TaskStatus::Todo), Some("2024-03-02")), None)?;
    assert_eq!(date_of(&e)?.as_deref(), Some(first));

    let before_stale = snapshot(&e.graph.conn, page)?;
    assert!(matches!(
        e.apply(page, action(Some(TaskStatus::Done), Some(TaskStatus::Todo), Some("2024-03-03")), None),
        Err(Error::Conflict(_))
    ));
    assert_eq!(snapshot(&e.graph.conn, page)?, before_stale);
    assert_eq!(e.history_state(page), (true, false));

    // Explicit demotion clears the date; reconversion uses its own explicit date.
    e.apply(page, action(Some(TaskStatus::Todo), None, None), None)?;
    assert_eq!((status_of(&e)?, date_of(&e)?), (None, None));
    let second = "2024-03-05";
    e.apply(page, action(None, Some(TaskStatus::Todo), Some(second)), None)?;
    assert_eq!(date_of(&e)?.as_deref(), Some(second));

    // Undo/redo crosses both distinct conversion dates and the cleared state.
    e.history(page, false)?;
    assert_eq!((status_of(&e)?, date_of(&e)?), (None, None));
    e.history(page, false)?;
    assert_eq!((status_of(&e)?.as_deref(), date_of(&e)?.as_deref()), (Some("todo"), Some(first)));
    e.history(page, true)?;
    assert_eq!((status_of(&e)?, date_of(&e)?), (None, None));
    e.history(page, true)?;
    assert_eq!((status_of(&e)?.as_deref(), date_of(&e)?.as_deref()), (Some("todo"), Some(second)));
    Ok(())
}

#[test]
fn apply_and_history_injected_failure_roll_back_data_and_stacks() -> Result<()> {
    let (mut e, page, id) = setup("before")?;
    save(&mut e, page, id, "before", "after", None)?;
    e.graph.conn.execute_batch("CREATE TEMP TRIGGER fail_insert AFTER INSERT ON blocks BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    let before = snapshot(&e.graph.conn, page)?;
    assert!(e.apply(page, EditAction::Split { id, start: 2, end: 2 }, None).is_err());
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(e.history.pages[&page].undo.len(), 1);
    assert_eq!(e.graph().search("after")?[0].id, id);
    e.graph.conn.execute_batch("DROP TRIGGER fail_insert;")?;
    let new = e.apply(page, EditAction::Split { id, start: 2, end: 2 }, None)?.focus_id.unwrap();
    e.history(page, false)?;
    let before = snapshot(&e.graph.conn, page)?;
    e.graph.conn.execute_batch("CREATE TEMP TRIGGER fail_insert AFTER INSERT ON blocks BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    assert!(e.history(page, true).is_err());
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(e.history_state(page), (true, true));
    e.graph.conn.execute_batch("DROP TRIGGER fail_insert;")?;
    e.history(page, true)?;
    assert!(e.graph().page_blocks(page)?.iter().any(|b| b.id == new));
    e.graph.conn.execute_batch("CREATE TEMP TRIGGER fail_order AFTER UPDATE OF position ON blocks WHEN NEW.position>=0 BEGIN SELECT RAISE(ABORT,'order failure'); END;")?;
    let before = snapshot(&e.graph.conn, page)?;
    assert!(e.apply(page, EditAction::Reorder { id, direction: 1 }, None).is_err());
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(e.history_state(page), (true, false));
    assert!(e.history(page, false).is_err());
    assert_eq!(snapshot(&e.graph.conn, page)?, before);
    assert_eq!(e.history_state(page), (true, false));
    Ok(())
}

#[test]
fn disk_reopen_and_external_writer_invalidate_without_overwrite() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("editor.sqlite3");
    let mut graph = Graph::create(&path)?;
    let page = graph.create_page("Disk")?.id;
    let id = graph.create_block(page, None, "سلام😀")?.id;
    graph.set_task_status(id, Some(TaskStatus::Doing))?;
    graph.set_block_property(id, "p", &serde_json::json!([1, 2]))?;
    graph.add_reference(id, page)?;
    let mut e = Editor::new(graph);
    let new = e.apply(page, EditAction::Split { id, start: 4, end: 4 }, None)?.focus_id.unwrap();
    let expected = snapshot(&e.graph.conn, page)?;
    drop(e);
    let mut e = Editor::new(Graph::open(&path)?);
    assert_eq!(snapshot(&e.graph.conn, page)?, expected);
    assert_eq!(e.history_state(page), (false, false));
    save(&mut e, page, new, "😀", "saved", None)?;
    let mut external = Graph::open(&path)?;
    external.set_block_property(new, "external", &serde_json::json!(true))?;
    external.update_block(new, "external text")?;
    assert_eq!(e.history_state(page), (false, false));
    let result = e.history(page, false)?;
    assert!(result.changed.is_empty());
    assert_eq!(e.history_state(page), (false, false));
    assert_eq!(snapshot(&e.graph.conn, page)?[&new].block.content, "external text");
    assert!(matches!(save(&mut e, page, new, "saved", "bad", None), Err(Error::Conflict(_))));
    save(&mut e, page, new, "external text", "accepted", None)?;
    e.history(page, false)?;
    assert_eq!(snapshot(&e.graph.conn, page)?[&new].block.content, "external text");
    assert_eq!(snapshot(&e.graph.conn, page)?[&new].properties.len(), 1);
    drop(external);
    drop(e);
    let graph = Graph::open(&path)?;
    let integrity: String = graph.conn.query_row("PRAGMA integrity_check", [], |r| r.get(0))?;
    assert_eq!(integrity, "ok");
    assert_eq!(graph.conn.query_row("SELECT count(*) FROM pragma_foreign_key_check", [], |r| r.get::<_, i64>(0))?, 0);
    Ok(())
}

#[test]
fn history_is_bounded_by_count_and_bytes_and_cannot_cross_oversized_edits() -> Result<()> {
    let (mut e, page, id) = setup("0")?;
    for n in 1..=110 {
        save(&mut e, page, id, &(n - 1).to_string(), &n.to_string(), None)?;
    }
    assert_eq!(e.history.pages[&page].undo.len(), MAX_ENTRIES);
    for _ in 0..MAX_ENTRIES { e.history(page, false)?; }
    assert_eq!(e.graph().children(page, None)?[0].content, "10");
    assert_eq!(e.history_state(page), (false, true));
    save(&mut e, page, id, "10", &"x".repeat(MAX_BYTES), None)?;
    assert_eq!(e.history_state(page), (false, false));
    assert!(e.history.pages.is_empty());
    // Several individually bounded edits must also respect the aggregate budget.
    let medium = "m".repeat(MAX_BYTES / 8);
    save(&mut e, page, id, &"x".repeat(MAX_BYTES), &medium, None)?;
    assert_eq!(e.history_state(page), (false, false));
    let mut content = medium;
    for n in 0..8 {
        let next = format!("{}{}", n, "m".repeat(MAX_BYTES / 8));
        save(&mut e, page, id, &content, &next, None)?;
        content = next;
    }
    let retained: Vec<_> = e.history.pages.values().flat_map(|h| h.undo.iter().chain(h.redo.iter())).collect();
    assert!(retained.iter().map(|entry| entry.bytes()).sum::<usize>() <= MAX_BYTES);
    assert!(retained.len() < 8);
    Ok(())
}

#[test]
fn count_bound_is_global_and_eviction_never_leaves_a_broken_redo_chain() -> Result<()> {
    let (mut e, page, id) = setup("0")?;
    let other = e.graph_mut().create_page("Other")?.id;
    let other_id = e.graph_mut().create_block(other, None, "0")?.id;
    for n in 1..=60 { save(&mut e, page, id, &(n - 1).to_string(), &n.to_string(), None)?; }
    for n in 1..=60 { save(&mut e, other, other_id, &(n - 1).to_string(), &n.to_string(), None)?; }
    assert_eq!(e.history.pages[&page].undo.len(), 40);
    assert_eq!(e.history.pages[&other].undo.len(), 60);
    for _ in 0..40 { e.history(page, false)?; }
    assert_eq!(e.graph().children(page, None)?[0].content, "20");
    assert_eq!(e.history_state(page), (false, true));
    save(&mut e, other, other_id, "60", "61", None)?;
    assert_eq!(e.history_state(page), (false, false));
    assert_eq!(e.history.pages[&other].undo.len(), 61);
    assert!(e.history(page, true)?.changed.is_empty());
    assert_eq!(e.graph().children(page, None)?[0].content, "20");
    Ok(())
}

#[test]
fn deterministic_ordering_sequences_match_tree_model_and_history() -> Result<()> {
    let (mut e, page, first) = setup("0")?;
    let mut model = vec![(first, None)];
    for n in 1..10 { model.push((e.graph_mut().create_block(page, None, &n.to_string())?.id, None)); }
    let mut states = vec![snapshot(&e.graph.conn, page)?];
    let mut seed = 42_u64;
    for step in 0..80 {
        seed = seed.wrapping_mul(6364136223846793005).wrapping_add(1);
        let index = (seed % model.len() as u64) as usize;
        let (id, parent) = model[index];
        let sibling_indexes: Vec<_> = model.iter().enumerate().filter(|(_, b)| b.1 == parent).map(|(i, _)| i).collect();
        let sibling_index = sibling_indexes.iter().position(|i| *i == index).unwrap();
        let action = match step % 4 {
            0 => {
                if sibling_index > 0 { model[index].1 = Some(model[sibling_indexes[sibling_index - 1]].0); }
                EditAction::Indent { id }
            }
            1 => {
                if let Some(parent) = parent {
                    let parent_index = model.iter().position(|b| b.0 == parent).unwrap();
                    let grandparent = model[parent_index].1;
                    let row = model.remove(index);
                    let parent_index = model.iter().position(|b| b.0 == parent).unwrap();
                    model.insert(parent_index + 1, (row.0, grandparent));
                }
                EditAction::Outdent { id }
            }
            _ => {
                let direction = if step % 4 == 2 { -1 } else { 1 };
                if let Some(other) = sibling_index.checked_add_signed(direction as isize).filter(|i| *i < sibling_indexes.len()) {
                    model.swap(index, sibling_indexes[other]);
                }
                EditAction::Reorder { id, direction }
            }
        };
        e.apply(page, action, None)?;
        let actual = e.graph().page_blocks(page)?;
        for parent in std::iter::once(None).chain(model.iter().map(|b| Some(b.0))) {
            let expected: Vec<_> = model.iter().filter(|b| b.1 == parent).map(|b| b.0).collect();
            assert_eq!(ids(&e, page, parent)?, expected, "step {step}");
        }
        assert_eq!(actual.len(), model.len());
        assert!(actual.iter().all(|b| b.position >= 0));
        let state = snapshot(&e.graph.conn, page)?;
        if states.last() != Some(&state) { states.push(state); }
    }
    for expected in states.iter().rev().skip(1) {
        e.history(page, false)?;
        assert_eq!(&snapshot(&e.graph.conn, page)?, expected);
    }
    for expected in states.iter().skip(1) {
        e.history(page, true)?;
        assert_eq!(&snapshot(&e.graph.conn, page)?, expected);
    }
    Ok(())
}

#[test]
fn reorder_siblings_keeps_noncontiguous_groups_and_descendants_atomic() -> Result<()> {
    let (mut e, page, a) = setup("A")?;
    let b = e.graph_mut().create_block(page, None, "B")?.id;
    let c = e.graph_mut().create_block(page, None, "C")?.id;
    let d = e.graph_mut().create_block(page, None, "D")?.id;
    let last = e.graph_mut().create_block(page, None, "E")?.id;
    let x = e.graph_mut().create_block(page, Some(b), "X")?.id;
    let y = e.graph_mut().create_block(page, Some(b), "Y")?.id;
    let z = e.graph_mut().create_block(page, Some(d), "Z")?.id;
    let before = snapshot(&e.graph.conn, page)?;
    for (ids, target) in [(vec![x, z], None), (vec![b, b], None), (vec![b, d], Some(x)), (vec![b, d], Some(b))] {
        assert!(e.apply(page, EditAction::ReorderSiblings { ids, before: target }, None).is_err());
        assert_eq!(snapshot(&e.graph.conn, page)?, before);
    }
    e.apply(page, EditAction::ReorderSiblings { ids: vec![d, b], before: None }, None)?;
    assert_eq!(ids(&e, page, None)?, vec![a, c, last, b, d]);
    assert_eq!(ids(&e, page, Some(b))?, vec![x, y]);
    assert_eq!(ids(&e, page, Some(d))?, vec![z]);
    e.apply(page, EditAction::ReorderSiblings { ids: vec![y], before: Some(x) }, None)?;
    assert_eq!(ids(&e, page, Some(b))?, vec![y, x]);
    assert_eq!(ids(&e, page, None)?, vec![a, c, last, b, d]);
    Ok(())
}

#[test]
fn move_subtrees_preserves_page_order_and_commits_as_one_undoable_change() -> Result<()> {
    let (mut editor, page, a) = setup("A")?;
    let b = editor.graph_mut().create_block(page, None, "B")?.id;
    let c = editor.graph_mut().create_block(page, None, "C")?.id;
    let x = editor.graph_mut().create_block(page, Some(a), "X")?.id;
    let y = editor.graph_mut().create_block(page, Some(b), "Y")?.id;
    let left = editor.graph_mut().create_block(page, Some(a), "Left")?.id;
    let right = editor.graph_mut().create_block(page, Some(b), "Right")?.id;
    let existing = editor.graph_mut().create_block(page, Some(c), "Existing child")?.id;
    let nested = editor.graph_mut().create_block(page, Some(x), "Nested")?.id;
    let deep = editor.graph_mut().create_block(page, Some(nested), "Nested again")?.id;
    let another_page = editor.graph_mut().create_page("Another day")?.id;
    let outside = editor.graph_mut().create_block(another_page, None, "Outside")?.id;
    let before = snapshot(&editor.graph.conn, page)?;
    for (selected, target, placement) in [
        (vec![x, deep, y], x, SubtreePlacement::Before),
        (vec![x, y], nested, SubtreePlacement::AfterSubtree),
        (vec![x, y], deep, SubtreePlacement::Inside),
        (vec![x], outside, SubtreePlacement::Before),
        (vec![outside, y], c, SubtreePlacement::Inside),
    ] {
        assert!(editor.apply(page, EditAction::MoveSubtrees { ids: selected, target, placement }, None).is_err());
        assert_eq!(snapshot(&editor.graph.conn, page)?, before);
        assert_eq!(editor.history_state(page), (false, false));
    }

    let moved = editor.apply(page, EditAction::MoveSubtrees {
        ids: vec![y, deep, x], target: c, placement: SubtreePlacement::Inside,
    }, None)?;
    assert_eq!(moved.focus_id, Some(x));
    assert_eq!(ids(&editor, page, Some(a))?, vec![left]);
    assert_eq!(ids(&editor, page, Some(b))?, vec![right]);
    assert_eq!(ids(&editor, page, Some(c))?, vec![existing, x, y]);
    let after = snapshot(&editor.graph.conn, page)?;
    assert_eq!(before[&nested], after[&nested]);
    assert_eq!(before[&deep], after[&deep]);
    editor.history(page, false)?;
    assert_eq!(snapshot(&editor.graph.conn, page)?, before);
    editor.history(page, true)?;
    assert_eq!(snapshot(&editor.graph.conn, page)?, after);

    editor.apply(page, EditAction::MoveSubtrees {
        ids: vec![x], target: b, placement: SubtreePlacement::AfterSubtree,
    }, None)?;
    assert_eq!(ids(&editor, page, None)?, vec![a, b, x, c]);
    assert_eq!(ids(&editor, page, Some(b))?, vec![right]);
    editor.apply(page, EditAction::MoveSubtrees {
        ids: vec![y], target: nested, placement: SubtreePlacement::Before,
    }, None)?;
    assert_eq!(ids(&editor, page, Some(x))?, vec![y, nested]);
    assert_eq!(ids(&editor, page, Some(nested))?, vec![deep]);
    Ok(())
}

#[test]
fn ordinary_line_retry_is_bound_to_the_original_live_page_and_id() -> Result<()> {
    let mut editor = Editor::new(Graph::in_memory()?);
    let page = editor.create_page("First")?.id;
    let other = editor.create_page("Other")?.id;
    let journal = editor.journal("2026-12-18")?.id;
    let id = Uuid::new_v4();
    editor.start_page_block(page, id)?;
    assert_eq!(editor.start_page_block(page, id)?.block.id, id);
    assert!(editor.start_page_block(other, id).is_err());
    assert!(editor.start_page_block(journal, Uuid::new_v4()).is_err());
    assert_eq!(editor.graph().page_blocks(page)?.len(), 1);
    editor.history(page, false)?;
    assert!(editor.graph().page_blocks(page)?.is_empty());
    assert!(editor.start_page_block(page, id).is_err());
    editor.history(page, true)?;
    assert_eq!(editor.graph().page_blocks(page)?[0].id, id);
    Ok(())
}

#[test]
fn task_priority_history_preserves_other_block_properties() -> Result<()> {
    use crate::TaskPriority;
    let (mut editor, page, id) = setup("Task")?;
    editor.graph_mut().set_block_property(id, "custom", &serde_json::json!({"keep": true}))?;
    editor.apply(page, EditAction::Task { id, expected: None, status: Some(TaskStatus::Todo) }, None)?;
    let original = snapshot(&editor.graph.conn, page)?;
    editor.apply(page, EditAction::SetTaskPriority { id, priority: Some(TaskPriority::High) }, None)?;
    let prioritized = snapshot(&editor.graph.conn, page)?;
    assert_eq!(editor.graph().task_priorities(page)?.get(&id), Some(&TaskPriority::High));
    editor.history(page, false)?;
    assert_eq!(snapshot(&editor.graph.conn, page)?, original);
    editor.history(page, true)?;
    assert_eq!(snapshot(&editor.graph.conn, page)?, prioritized);
    Ok(())
}

#[test]
fn rename_rebases_journal_and_remote_history_in_both_directions() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let root = g.create_page("graphdesk")?;
    let child = g.create_page("graphdesk/android")?;
    let other = g.create_page("Other")?;
    let journal = g.create_journal("2024-02-29")?;
    let child_block = g.create_block(child.id, None, "[[graphdesk]]")?;
    let journal_block = g.create_block(journal.id, None, "[[graphdesk/android]]")?;
    let other_block = g.create_block(other.id, None, "[[graphdesk]] early")?;
    let mut editor = Editor::new(g);
    // Journal page: prior unrelated text edits, then undo once so both stacks cross the rename.
    save(&mut editor, journal.id, journal_block.id, "[[graphdesk/android]]", "Morning [[graphdesk/android]]", None)?;
    save(&mut editor, journal.id, journal_block.id, "Morning [[graphdesk/android]]", "Morning [[graphdesk/android]] edited", None)?;
    editor.history(journal.id, false)?;
    assert_eq!(editor.history_state(journal.id), (true, true));
    assert_eq!(editor.graph().page_blocks(journal.id)?[0].content, "Morning [[graphdesk/android]]");
    save(&mut editor, child.id, child_block.id, "[[graphdesk]]", "child [[graphdesk]] link", None)?;
    save(&mut editor, other.id, other_block.id, "[[graphdesk]] early", "no link now", None)?;
    // Collision must leave pages, text and history untouched.
    let before_pages = editor.graph().pages()?;
    assert!(matches!(editor.rename_page(root.id, "Other"), Err(Error::Conflict(_))));
    assert_eq!(editor.graph().pages()?, before_pages);
    assert_eq!(editor.history_state(journal.id), (true, true));

    editor.rename_page(root.id, "project")?;
    assert_eq!(editor.graph().page_by_id(root.id)?.unwrap().title, "project");
    assert_eq!(editor.graph().page_by_id(child.id)?.unwrap().title, "project/android");
    assert_eq!(editor.graph().page_blocks(journal.id)?[0].content, "Morning [[project/android]]");
    assert_eq!(editor.graph().page_blocks(child.id)?[0].content, "child [[project]] link");
    assert_eq!(editor.graph().page_blocks(other.id)?[0].content, "no link now");
    assert_eq!(editor.history_state(journal.id), (true, true));
    assert_eq!(editor.history_state(child.id), (true, false));
    assert_eq!(editor.history_state(other.id), (true, false));
    assert_eq!(editor.graph().inline_references(journal.id)?.iter()
        .find(|r| r.label == "project/android").unwrap().target_page_id, Some(child.id));

    // Redo crosses the rename with renamed reference and correct target.
    editor.history(journal.id, true)?;
    assert_eq!(editor.graph().page_blocks(journal.id)?[0].content, "Morning [[project/android]] edited");
    assert!(editor.graph().incoming_links(child.id)?.iter().any(|b| b.id == journal_block.id));
    assert_eq!(editor.history_state(journal.id), (true, false));
    editor.history(journal.id, false)?;
    assert_eq!(editor.graph().page_blocks(journal.id)?[0].content, "Morning [[project/android]]");
    editor.history(journal.id, false)?;
    assert_eq!(editor.graph().page_blocks(journal.id)?[0].content, "[[project/android]]");
    assert!(editor.graph().incoming_links(child.id)?.iter().any(|b| b.id == journal_block.id));
    editor.history(journal.id, true)?;
    assert_eq!(editor.graph().page_blocks(journal.id)?[0].content, "Morning [[project/android]]");
    editor.history(journal.id, true)?;
    assert_eq!(editor.graph().page_blocks(journal.id)?[0].content, "Morning [[project/android]] edited");

    // Child page history rewrites in both directions.
    editor.history(child.id, false)?;
    assert_eq!(editor.graph().page_blocks(child.id)?[0].content, "[[project]]");
    assert!(editor.graph().incoming_links(root.id)?.iter().any(|b| b.id == child_block.id));
    editor.history(child.id, true)?;
    assert_eq!(editor.graph().page_blocks(child.id)?[0].content, "child [[project]] link");

    // A page whose current text has no links still rebases its older linked state.
    assert_eq!(editor.graph().incoming_links(root.id)?.iter()
        .filter(|b| b.id == other_block.id).count(), 0);
    editor.history(other.id, false)?;
    assert_eq!(editor.graph().page_blocks(other.id)?[0].content, "[[project]] early");
    assert!(editor.graph().incoming_links(root.id)?.iter().any(|b| b.id == other_block.id));
    assert!(editor.graph().search("graphdesk")?.is_empty());
    editor.history(other.id, true)?;
    assert_eq!(editor.graph().page_blocks(other.id)?[0].content, "no link now");
    Ok(())
}

#[test]
fn rename_into_descendant_and_failed_rename_keep_reference_targets_and_history() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let root = g.create_page("graphdesk")?;
    let child = g.create_page("graphdesk/android")?;
    let other = g.create_page("Other")?;
    let other_block = g.create_block(other.id, None, "[[graphdesk]] [[graphdesk/android]]")?;
    let mut editor = Editor::new(g);
    save(&mut editor, other.id, other_block.id, "[[graphdesk]] [[graphdesk/android]]",
        "both [[graphdesk]] [[graphdesk/android]]", None)?;

    // A failed atomic rename leaves text, targets and history untouched.
    editor.graph.conn.execute_batch(
        "CREATE TRIGGER fail_rename_history BEFORE UPDATE OF content ON blocks BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    assert!(editor.rename_page(root.id, "renamed").is_err());
    editor.graph.conn.execute_batch("DROP TRIGGER fail_rename_history;")?;
    assert_eq!(editor.graph().page_by_id(root.id)?.unwrap().title, "graphdesk");
    assert_eq!(editor.graph().page_blocks(other.id)?[0].content, "both [[graphdesk]] [[graphdesk/android]]");
    assert_eq!(editor.history_state(other.id), (true, false));
    editor.history(other.id, false)?;
    assert_eq!(editor.graph().page_blocks(other.id)?[0].content, "[[graphdesk]] [[graphdesk/android]]");
    assert!(editor.graph().incoming_links(root.id)?.iter().any(|b| b.id == other_block.id));
    assert!(editor.graph().incoming_links(child.id)?.iter().any(|b| b.id == other_block.id));
    editor.history(other.id, true)?;

    // Renaming a parent to its existing descendant path must retarget each link correctly.
    editor.rename_page(root.id, "graphdesk/android")?;
    assert_eq!(editor.graph().page_by_id(root.id)?.unwrap().title, "graphdesk/android");
    assert_eq!(editor.graph().page_by_id(child.id)?.unwrap().title, "graphdesk/android/android");
    assert_eq!(editor.graph().page_blocks(other.id)?[0].content,
        "both [[graphdesk/android]] [[graphdesk/android/android]]");
    let refs = editor.graph().inline_references(other.id)?;
    assert_eq!(refs.iter().find(|r| r.label == "graphdesk/android").unwrap().target_page_id, Some(root.id));
    assert_eq!(refs.iter().find(|r| r.label == "graphdesk/android/android").unwrap().target_page_id, Some(child.id));
    assert!(editor.graph().incoming_links(root.id)?.iter().any(|b| b.id == other_block.id));
    assert!(editor.graph().incoming_links(child.id)?.iter().any(|b| b.id == other_block.id));
    assert_eq!(editor.history_state(other.id), (true, false));
    editor.history(other.id, false)?;
    assert_eq!(editor.graph().page_blocks(other.id)?[0].content,
        "[[graphdesk/android]] [[graphdesk/android/android]]");
    let refs = editor.graph().inline_references(other.id)?;
    assert_eq!(refs.iter().find(|r| r.label == "graphdesk/android").unwrap().target_page_id, Some(root.id));
    assert_eq!(refs.iter().find(|r| r.label == "graphdesk/android/android").unwrap().target_page_id, Some(child.id));
    editor.history(other.id, true)?;
    assert_eq!(editor.graph().page_blocks(other.id)?[0].content,
        "both [[graphdesk/android]] [[graphdesk/android/android]]");
    let refs = editor.graph().inline_references(other.id)?;
    assert_eq!(refs.iter().find(|r| r.label == "graphdesk/android").unwrap().target_page_id, Some(root.id));
    assert_eq!(refs.iter().find(|r| r.label == "graphdesk/android/android").unwrap().target_page_id, Some(child.id));
    Ok(())
}

#[test]
fn ensure_page_path_resolves_history_links_and_is_readonly_when_present() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let child_id = Uuid::new_v4();
    g.conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Legacy/Child','legacy/child')",
        [child_id.to_string()])?;
    let page = g.create_page("Editor")?.id;
    let id = g.create_block(page, None, "[[Legacy]]")?.id;
    let mut editor = Editor::new(g);
    save(&mut editor, page, id, "[[Legacy]]", "see [[Legacy]]", None)?;
    assert!(editor.graph().incoming_links(child_id)?.is_empty());
    let parent = editor.ensure_page_path("Legacy")?;
    assert_eq!(parent.title, "Legacy");
    assert_eq!(editor.graph().page_by_id(child_id)?.unwrap().title, "Legacy/Child");
    assert_eq!(editor.graph().incoming_links(parent.id)?[0].id, id);
    assert_eq!(editor.history_state(page), (true, false));
    editor.history(page, false)?;
    assert_eq!(editor.graph().page_blocks(page)?[0].content, "[[Legacy]]");
    assert_eq!(editor.graph().incoming_links(parent.id)?[0].id, id);
    editor.history(page, true)?;
    assert_eq!(editor.graph().page_blocks(page)?[0].content, "see [[Legacy]]");
    assert_eq!(editor.graph().incoming_links(parent.id)?[0].id, id);
    let changes = editor.graph.conn.total_changes();
    assert_eq!(editor.ensure_page_path("legacy")?, parent);
    assert_eq!(editor.graph.conn.total_changes(), changes);
    Ok(())
}

#[test]
fn localized_journal_date_links_materialize_and_replay_history() -> Result<()> {
    let (mut editor, page, id) = setup("before")?;
    save(&mut editor, page, id, "before", "see [[Dey 6, 1405 AP]]", None)?;
    let journal = editor.graph().lookup_journal("2026-12-27")?.unwrap();
    assert_eq!(editor.graph().incoming_links(journal.id)?[0].id, id);
    assert_eq!(editor.history_state(page), (true, false));
    editor.history(page, false)?;
    assert_eq!(editor.graph().page_blocks(page)?[0].content, "before");
    assert!(editor.graph().incoming_links(journal.id)?.is_empty());
    editor.history(page, true)?;
    assert_eq!(editor.graph().page_blocks(page)?[0].content, "see [[Dey 6, 1405 AP]]");
    assert_eq!(editor.graph().incoming_links(journal.id)?[0].id, id);
    // Recreating the journal returns the same day and does not duplicate its page.
    assert_eq!(editor.journal("2026-12-27")?.id, journal.id);
    assert_eq!(editor.graph().pages()?.iter().filter(|p| p.journal_date.as_deref() == Some("2026-12-27")).count(), 1);
    Ok(())
}
