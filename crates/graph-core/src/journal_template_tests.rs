use super::*;

fn outcome(g: &Graph, date: &str) -> Result<Option<String>> {
    Ok(g.conn.query_row("SELECT outcome FROM journal_template_state WHERE date=?1", [date], |r| r.get(0)).optional()?)
}

#[test]
fn ensure_and_date_reference_remain_pending() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let p = g.create_journal("2026-12-29")?;
    assert_eq!(g.lookup_journal("2026-12-29")?, Some(p));
    let ordinary = g.create_page("Notes")?;
    g.create_block(ordinary.id, None, "[[2026-12-30]]")?;
    for date in ["2026-12-29", "2026-12-30"] {
        let page = g.lookup_journal(date)?.unwrap();
        assert_eq!(outcome(&g, date)?, None);
        assert!(g.page_blocks(page.id)?.is_empty());
    }
    assert!(g.previous_journals("2026-12-31", 20)?.is_empty());
    Ok(())
}

#[test]
fn deliberate_writers_skip_without_seeding() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    let day = "2026-12-29";
    let first = e.journal(day)?;
    let id = Uuid::new_v4();
    let n = e.submit_note_with_todo(day, id, "capture", true)?;
    assert_eq!(first, n.page);
    assert_eq!(e.submit_note_with_todo(day, id, "capture", true)?.block, n.block);
    let line = e.start_journal_block("2026-12-30", Uuid::new_v4())?;
    let appended = e.journal("2026-12-31")?;
    e.apply(appended.id, EditAction::Append, None)?;
    let direct = e.journal("2027-01-01")?;
    e.graph_mut().create_block(direct.id, None, "direct")?;
    for (date, page) in [(day, first), ("2026-12-30", line.page), ("2026-12-31", appended), ("2027-01-01", direct)] {
        assert_eq!(outcome(e.graph(), date)?.as_deref(), Some("skipped"));
        assert_eq!(e.graph().page_blocks(page.id)?.len(), 1);
    }
    let ordinary = e.create_page("2027-01-02")?;
    e.apply(ordinary.id, EditAction::Append, None)?;
    assert_eq!(outcome(e.graph(), "2027-01-02")?, None);
    Ok(())
}

#[test]
fn first_write_failure_rolls_back_outcome_and_identity() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    let date = "2026-12-29";
    let id = Uuid::new_v4();
    e.graph_mut().conn.execute_batch("CREATE TEMP TRIGGER fail_first_note BEFORE INSERT ON blocks BEGIN SELECT RAISE(ABORT,'injected failure'); END;")?;
    assert!(e.submit_note(date, id, "capture").is_err());
    assert_eq!(outcome(e.graph(), date)?, None);
    assert!(e.find_journal(date)?.is_none());
    assert!(e.graph().pages()?.is_empty());
    assert!(e.note_state(id)?.block.is_none());
    e.graph_mut().conn.execute_batch("DROP TRIGGER fail_first_note;")?;
    let n = e.submit_note(date, id, "capture")?;
    assert_eq!(outcome(e.graph(), date)?.as_deref(), Some("skipped"));
    assert_eq!(e.graph().page_blocks(n.page.id)?.len(), 1);
    Ok(())
}

#[test]
fn invalid_parent_and_bypass_do_not_consume_pending_day() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let date = "2026-12-29";
    let p = g.create_journal(date)?;
    assert!(g.create_block(p.id, Some(Uuid::new_v4()), "invalid parent").is_err());
    assert_eq!(outcome(&g, date)?, None);
    let err = g.conn.execute("INSERT INTO blocks(id,page_id,position,content) VALUES(?1,?2,0,'old writer')", params![Uuid::new_v4().to_string(),p.id.to_string()]).unwrap_err();
    assert!(err.to_string().contains("journal first write requires template outcome"));
    assert!(g.page_blocks(p.id)?.is_empty());
    g.create_block(p.id, None, "retry")?;
    assert_eq!(outcome(&g, date)?.as_deref(), Some("skipped"));
    Ok(())
}

#[test]
fn undo_and_delete_recreate_do_not_rearm_day() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    let date = "2026-12-29";
    let n = e.submit_note(date, Uuid::new_v4(), "written")?;
    e.history(n.page.id, false)?;
    assert!(e.graph().page_blocks(n.page.id)?.is_empty());
    assert_eq!(outcome(e.graph(), date)?.as_deref(), Some("skipped"));
    e.history(n.page.id, true)?;
    assert_eq!(e.graph().page_blocks(n.page.id)?.len(), 1);
    e.graph_mut().delete_page(n.page.id)?;
    assert_ne!(e.journal(date)?.id, n.page.id);
    assert_eq!(outcome(e.graph(), date)?.as_deref(), Some("skipped"));
    let pending = e.journal("2026-12-30")?;
    e.graph_mut().delete_page(pending.id)?;
    assert_eq!(outcome(e.graph(), "2026-12-30")?.as_deref(), Some("deleted"));
    let restored = e.journal("2026-12-30")?;
    e.apply(restored.id, EditAction::Append, None)?;
    assert_eq!(outcome(e.graph(), "2026-12-30")?.as_deref(), Some("deleted"));
    Ok(())
}

#[test]
fn migration_preserves_historical_empty_and_populated_days() -> Result<()> {
    for version in [11, 12] {
        let dir = tempfile::tempdir()?;
        let path = dir.path().join("old.db");
        let c = Connection::open(&path)?;
        c.execute_batch("PRAGMA foreign_keys=ON; PRAGMA recursive_triggers=ON; CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,applied_at INTEGER NOT NULL DEFAULT (unixepoch())) STRICT;")?;
        crate::search::register(&c)?;
        let graph_id = Uuid::new_v4();
        for (index, (name, source)) in migrations::MIGRATIONS.iter().take(version).enumerate() {
            c.execute_batch(source)?;
            if *name == "reliability" { c.execute("INSERT INTO graph_identity VALUES(1,?1)", [graph_id.to_string()])?; }
            c.execute("INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)", params![index as i64+1,name,source.replace("\r\n","\n")])?;
        }
        let empty = Uuid::new_v4(); let full = Uuid::new_v4();
        for (id, day) in [(empty,"2026-12-27"),(full,"2026-12-28")] {
            c.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,?2,?2)", params![id.to_string(),day])?;
            c.execute("INSERT INTO journals(page_id,date) VALUES(?1,?2)", params![id.to_string(),day])?;
        }
        c.execute("INSERT INTO blocks(id,page_id,position,content) VALUES(?1,?2,0,'preserved')", params![Uuid::new_v4().to_string(),full.to_string()])?;
        drop(c);
        assert!(Graph::inspect_identity(&path,true).is_err());
        let mut g = Graph::open(&path)?;
        assert_eq!(g.id()?, graph_id);
        assert_eq!(g.lookup_journal("2026-12-27")?.unwrap().id, empty);
        assert_eq!(g.page_blocks(full)?[0].content,"preserved");
        assert!(g.page_blocks(empty)?.is_empty());
        for day in ["2026-12-27","2026-12-28"] { assert_eq!(outcome(&g,day)?.as_deref(),Some("legacy")); }
        g.create_block(empty,None,"later")?;
        assert_eq!(outcome(&g,"2026-12-27")?.as_deref(),Some("legacy"));
        assert_eq!(Graph::inspect_identity(&path,true)?,graph_id);
    }
    Ok(())
}

#[test]
fn simultaneous_writers_share_date_and_one_terminal_outcome() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("concurrent.db");
    let first = Graph::create(&path)?; let second = Graph::open(&path)?;
    let barrier = std::sync::Arc::new(std::sync::Barrier::new(2));
    let handles: Vec<_> = [first,second].into_iter().map(|g| {
        let barrier = barrier.clone();
        std::thread::spawn(move || {
            let mut editor = Editor::new(g);
            barrier.wait();
            editor.submit_note("2026-12-29",Uuid::new_v4(),"writer").unwrap().page.id
        })
    }).collect();
    let ids: Vec<_> = handles.into_iter().map(|h|h.join().unwrap()).collect();
    assert_eq!(ids[0],ids[1]);
    let g = Graph::open(&path)?;
    assert_eq!(outcome(&g,"2026-12-29")?.as_deref(),Some("skipped"));
    assert_eq!(g.page_blocks(ids[0])?.len(),2);
    assert_eq!(g.conn.query_row("SELECT count(*) FROM journal_template_state", [], |r| r.get::<_,i64>(0))?,1);
    Ok(())
}
