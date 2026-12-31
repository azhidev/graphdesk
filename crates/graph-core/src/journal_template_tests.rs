use super::*;

fn preview_nodes() -> Vec<DailyTemplateNode> {
    vec![
        DailyTemplateNode {
            id: 41, parent: None, text: "Focus".into(),
            task_status: None,
            presentation: Some(BlockPresentation {
                heading: Some(BlockHeading::H2), icon: Some(BlockIcon::Focus),
            }),
        },
        DailyTemplateNode {
            id: 7, parent: Some(41), text: "Read [[2027-02-14]]".into(),
            task_status: Some(TaskStatus::Doing), presentation: None,
        },
        DailyTemplateNode {
            id: 93, parent: Some(41), text: "Review".into(),
            task_status: Some(TaskStatus::Todo), presentation: None,
        },
        DailyTemplateNode {
            id: 12, parent: None, text: "Notes".into(),
            task_status: None, presentation: None,
        },
    ]
}

fn assert_preview_conflict(
    g: &mut Graph, date: &str, page: Option<Uuid>, revision: i64,
) -> Result<()> {
    let tx = g.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
    let changes = || tx.query_row("SELECT total_changes()", [], |r| r.get::<_, i64>(0));
    let before = changes()?;
    assert!(matches!(
        daily_template::materialize_preview(&tx, date, page, revision),
        Err(Error::Conflict(_))
    ));
    assert_eq!(changes()?, before, "conflict mutated the graph for {date}");
    tx.rollback()?;
    Ok(())
}

#[test]
fn direct_last_subtree_clear_is_durable_and_preserves_first_write() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("clear.db");
    let mut g = Graph::create(&path)?;
    let date = "2026-12-01";
    let page = g.create_journal(date)?;
    let root = g.create_block(page.id, None, "root")?;
    let child = g.create_block(page.id, Some(root.id), "child")?;
    g.create_block(page.id, Some(child.id), "grandchild")?;
    g.delete_block(root.id)?;
    assert!(matches!(g.delete_block(root.id), Err(Error::NotFound)));
    drop(g);

    let mut g = Graph::open(&path)?;
    let cleared = g.journal_template_snapshot(date)?;
    assert!(!cleared.has_blocks);
    assert_eq!(cleared.exclusion, Some(JournalTemplateExclusion::Cleared));
    assert_eq!(cleared.disposition, JournalTemplateDisposition::Excluded);
    assert_eq!(cleared.outcome, Some(JournalTemplateOutcome::Skipped));
    assert_eq!(g.conn.query_row("SELECT template_writer FROM journal_template_state WHERE date=?1",
        [date], |r| r.get::<_, i64>(0))?, 15);

    g.delete_page(page.id)?;
    let replacement = g.create_journal(date)?;
    let blank = g.create_block(replacement.id, None, "")?;
    g.delete_block(blank.id)?;
    let deleted = g.journal_template_snapshot(date)?;
    assert_eq!(deleted.exclusion, Some(JournalTemplateExclusion::Deleted));
    assert_eq!(deleted.outcome, Some(JournalTemplateOutcome::Skipped));
    Ok(())
}

#[test]
fn direct_clear_requires_a_real_last_row_on_a_journal() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let date = "2026-12-02";
    let page = g.create_journal(date)?;
    assert!(matches!(g.delete_block(Uuid::new_v4()), Err(Error::NotFound)));
    assert_eq!(g.journal_template_snapshot(date)?.exclusion, None);
    let ordinary = g.create_page("Ordinary")?;
    let other = g.create_block(ordinary.id, None, "other")?;
    g.delete_block(other.id)?;
    assert_eq!(g.conn.query_row("SELECT count(*) FROM journal_template_exclusions",
        [], |r| r.get::<_, i64>(0))?, 0);

    let root = g.create_block(page.id, None, "root")?;
    g.create_block(page.id, Some(root.id), "child")?;
    let blank = g.create_block(page.id, None, "")?;
    g.delete_block(root.id)?;
    let remaining = g.journal_template_snapshot(date)?;
    assert!(remaining.has_blocks);
    assert_eq!(remaining.exclusion, None);
    g.delete_block(blank.id)?;
    assert_eq!(g.journal_template_snapshot(date)?.exclusion, Some(JournalTemplateExclusion::Cleared));
    Ok(())
}

#[test]
fn direct_clear_failure_rolls_back_the_entire_subtree() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let date = "2026-12-03";
    let page = g.create_journal(date)?;
    let root = g.create_block(page.id, None, "root")?;
    g.create_block(page.id, Some(root.id), "child")?;
    g.conn.execute_batch(
        "CREATE TEMP TRIGGER reject_clear AFTER INSERT ON journal_template_exclusions
         WHEN NEW.reason='cleared'
         BEGIN SELECT RAISE(ABORT,'reject clear'); END;",
    )?;
    assert!(matches!(g.delete_block(root.id), Err(Error::Database(_))));
    assert_eq!(g.page_blocks(page.id)?.len(), 2);
    assert_eq!(g.journal_template_snapshot(date)?.exclusion, None);
    Ok(())
}

#[test]
fn lifecycle_migration_backfills_only_explicit_deletions() -> Result<()> {
    let c = Connection::open_in_memory()?;
    c.execute_batch("PRAGMA foreign_keys=ON; PRAGMA recursive_triggers=ON;")?;
    crate::search::register(&c)?;
    for (name, source) in migrations::MIGRATIONS.iter().take(14) {
        c.execute_batch(source)?;
        if *name == "reliability" {
            c.execute("INSERT INTO graph_identity VALUES(1,?1)", [Uuid::new_v4().to_string()])?;
        }
    }
    let history = [
        ("2026-12-20", "legacy", 0_i64),
        ("2026-12-21", "applied", 0),
        ("2026-12-22", "skipped", 0),
        ("2026-12-23", "applied", 15),
        ("2026-12-24", "skipped", 15),
        ("2026-12-25", "deleted", 0),
    ];
    // Schema 15 assigns writer 0 to existing outcomes and rejects new
    // applied/skipped outcomes without writer 15.
    for &(date, outcome, _) in history.iter().filter(|row| row.2 == 0) {
        c.execute(
            "INSERT INTO journal_template_state(date,outcome) VALUES(?1,?2)",
            params![date, outcome],
        )?;
    }
    for (_, source) in &migrations::MIGRATIONS[14..16] {
        c.execute_batch(source)?;
    }
    for &(date, outcome, writer) in history.iter().filter(|row| row.2 == 15) {
        c.execute(
            "INSERT INTO journal_template_state(date,outcome,template_writer) VALUES(?1,?2,?3)",
            params![date, outcome, writer],
        )?;
    }
    assert_eq!(migrations::MIGRATIONS[16].0, "journal_template_lifecycle");
    migrations::register_schema17_writer(&c)?;
    c.execute_batch(migrations::MIGRATIONS[16].1)?;
    assert_eq!(c.query_row("SELECT count(*) FROM journal_template_exclusions", [],
        |r| r.get::<_, i64>(0))?, 1);
    assert_eq!(c.query_row("SELECT count(*) FROM journal_template_state", [],
        |r| r.get::<_, i64>(0))?, history.len() as i64);
    for (date, outcome, writer) in history {
        let retained: (String, i64) = c.query_row(
            "SELECT outcome,template_writer FROM journal_template_state WHERE date=?1",
            [date], |r| Ok((r.get(0)?, r.get(1)?)),
        )?;
        assert_eq!(retained, (outcome.to_owned(), writer));
        let exclusion: Option<String> = c.query_row(
            "SELECT reason FROM journal_template_exclusions WHERE date=?1",
            [date], |r| r.get(0),
        ).optional()?;
        assert_eq!(exclusion.as_deref(), (outcome == "deleted").then_some("deleted"));
    }
    for date in ["2026-02-29", "2026-2-01", "2026-13-01", "2026-01-01\0x"] {
        assert!(c.execute(
            "INSERT INTO journal_template_exclusions VALUES(?1,'cleared')", [date],
        ).is_err());
    }
    assert!(c.execute(
        "INSERT INTO journal_template_exclusions VALUES('2026-12-26','legacy')", [],
    ).is_err());
    Ok(())
}

#[test]
fn lifecycle_deletion_is_atomic_durable_and_supersedes_clear() -> Result<()> {
    use JournalTemplateDisposition::*;
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("lifecycle.db");
    let mut g = Graph::create(&path)?;
    let date = "2026-12-27";
    let page = g.create_journal(date)?;
    g.create_block(page.id, None, "")?;
    g.conn.execute("INSERT INTO journal_template_exclusions VALUES(?1,'cleared')", [date])?;
    assert_eq!(g.journal_template_snapshot(date)?.disposition, ExistingContent);
    {
        let tx = g.conn.transaction()?;
        tx.execute("DELETE FROM pages WHERE id=?1", [page.id.to_string()])?;
        assert_eq!(tx.query_row("SELECT reason FROM journal_template_exclusions WHERE date=?1",
            [date], |r| r.get::<_, String>(0))?, "deleted");
        tx.rollback()?;
    }
    let restored = g.journal_template_snapshot(date)?;
    assert_eq!(restored.exclusion, Some(JournalTemplateExclusion::Cleared));
    assert!(restored.has_blocks);
    g.delete_page(page.id)?;
    drop(g);
    let mut g = Graph::open(&path)?;
    let deleted = g.journal_template_snapshot(date)?;
    assert!(deleted.page.is_none());
    assert_eq!(deleted.disposition, Excluded);
    assert_eq!(deleted.exclusion, Some(JournalTemplateExclusion::Deleted));
    assert_eq!(deleted.outcome, Some(JournalTemplateOutcome::Skipped));
    assert_eq!(g.conn.query_row("SELECT template_writer FROM journal_template_state WHERE date=?1",
        [date], |r| r.get::<_, i64>(0))?, 15);
    let replacement = g.create_journal(date)?;
    assert_ne!(replacement.id, page.id);
    assert_eq!(g.journal_template_snapshot(date)?.disposition, Excluded);
    g.delete_page(replacement.id)?;
    assert_eq!(g.journal_template_snapshot(date)?.disposition, Excluded);

    let pending = g.create_journal("2026-12-28")?;
    g.delete_page(pending.id)?;
    let snapshot = g.journal_template_snapshot("2026-12-28")?;
    assert_eq!(snapshot.outcome, Some(JournalTemplateOutcome::Deleted));
    assert_eq!(snapshot.exclusion, Some(JournalTemplateExclusion::Deleted));
    assert_eq!(snapshot.disposition, Excluded);
    Ok(())
}

#[test]
fn lifecycle_snapshot_is_read_only_and_ignores_first_write_cutoff() -> Result<()> {
    use JournalTemplateDisposition::*;
    let mut g = Graph::in_memory()?;
    let date = "2024-02-29";
    for invalid in ["2025-02-29", "2024-2-29", "2024-02-29 ", ""] {
        assert!(g.journal_template_snapshot(invalid).is_err());
    }
    assert_eq!(g.journal_template_snapshot(date)?.disposition, Disabled);
    let style = BlockPresentation { heading: Some(BlockHeading::H2), icon: Some(BlockIcon::Notes) };
    g.set_daily_template(0, true, "2026-12-30", vec![DailyTemplateNode {
        id: 7, parent: None, text: "Notes".into(), task_status: None, presentation: Some(style),
    }])?;
    let pending = g.create_journal("2024-03-01")?;
    let blank = g.create_journal("2024-03-02")?;
    g.create_block(blank.id, None, "")?;
    g.create_page("2024-03-03")?;
    let changes = || g.conn.query_row("SELECT total_changes()", [], |r| r.get::<_, i64>(0));
    let before = changes()?;
    g.conn.execute_batch("PRAGMA query_only=ON;")?;
    let absent = g.journal_template_snapshot(date)?;
    assert_eq!(absent.date, date);
    assert!(absent.page.is_none());
    assert!(!absent.has_blocks);
    assert!(!absent.title_conflict);
    assert_eq!(absent.outcome, None);
    assert_eq!(absent.exclusion, None);
    assert_eq!(absent.disposition, EligiblePreview);
    assert_eq!(absent.config.revision, 1);
    assert_eq!(absent.config.eligible_from.as_deref(), Some("2026-12-31"));
    assert_eq!(absent.config.nodes[0].presentation, Some(style));
    let empty = g.journal_template_snapshot("2024-03-01")?;
    assert_eq!(empty.page, Some(pending));
    assert!(!empty.has_blocks);
    assert!(!empty.title_conflict);
    assert_eq!(empty.disposition, EligiblePreview);
    let content = g.journal_template_snapshot("2024-03-02")?;
    assert!(content.has_blocks);
    assert_eq!(content.disposition, ExistingContent);
    let collision = g.journal_template_snapshot("2024-03-03")?;
    assert!(collision.page.is_none());
    assert!(collision.title_conflict);
    assert_eq!(collision.disposition, TitleConflict);
    assert_eq!(changes()?, before);
    assert!(g.lookup_journal(date)?.is_none());
    assert_eq!(outcome(&g, "2024-03-01")?, None);
    Ok(())
}

#[test]
fn lifecycle_snapshot_preserves_uncertain_history_and_precedence() -> Result<()> {
    use JournalTemplateDisposition::*;
    let mut g = Graph::in_memory()?;
    for (date, historical) in [
        ("2026-12-20", "legacy"),
        ("2026-12-21", "skipped"),
        ("2026-12-22", "applied"),
    ] {
        let page = g.create_journal(date)?;
        g.conn.execute(
            "INSERT INTO journal_template_state(date,outcome,template_writer) VALUES(?1,?2,15)",
            params![date, historical],
        )?;
        let snapshot = g.journal_template_snapshot(date)?;
        assert_eq!(snapshot.page, Some(page));
        assert!(!snapshot.config.enabled);
        assert_eq!(snapshot.disposition, ManualPreviewOnly);
        assert_eq!(snapshot.exclusion, None);
    }
    let date = "2026-12-23";
    g.create_page(date)?;
    g.conn.execute("INSERT INTO journal_template_state(date,outcome) VALUES(?1,'legacy')", [date])?;
    assert_eq!(g.journal_template_snapshot(date)?.disposition, TitleConflict);
    g.conn.execute("INSERT INTO journal_template_exclusions VALUES(?1,'cleared')", [date])?;
    assert_eq!(g.journal_template_snapshot(date)?.disposition, Excluded);
    g.conn.execute_batch("PRAGMA ignore_check_constraints=ON;")?;
    g.conn.execute("UPDATE journal_template_exclusions SET reason='unknown' WHERE date=?1", [date])?;
    assert!(g.journal_template_snapshot(date).is_err());
    g.conn.execute("UPDATE journal_template_state SET outcome='unknown' WHERE date='2026-12-20'", [])?;
    assert!(g.journal_template_snapshot("2026-12-20").is_err());
    Ok(())
}

#[test]
fn preview_materializes_past_today_and_future_with_exact_seed_mapping() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let config = g.set_daily_template(0, true, "2026-12-30", preview_nodes())?;
    assert_eq!(config.eligible_from.as_deref(), Some("2026-12-31"));
    for date in ["2024-02-29", "2026-12-30", "2027-01-01"] {
        let pending = if date == "2026-12-30" {
            Some(g.create_journal(date)?)
        } else {
            None
        };
        let snapshot = g.journal_template_snapshot(date)?;
        assert_eq!(snapshot.disposition, JournalTemplateDisposition::EligiblePreview);
        assert_eq!(snapshot.page, pending);
        let expected = snapshot.page.as_ref().map(|page| page.id);
        let tx = g.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let (page, ids) = daily_template::materialize_preview(
            &tx, date, expected, snapshot.config.revision,
        )?;
        tx.commit()?;
        assert_eq!(g.lookup_journal(date)?.as_ref(), Some(&page));
        if let Some(pending) = pending { assert_eq!(page, pending); }
        assert_eq!(ids.len(), config.nodes.len());
        assert_eq!(g.page_blocks(page.id)?.len(), config.nodes.len());
        for (node, position) in config.nodes.iter().zip([0_usize, 0, 1, 1]) {
            let parent = node.parent.map(|id| ids[&id]);
            let block = &g.children(page.id, parent)?[position];
            assert_eq!(block.id, ids[&node.id]);
            assert_eq!(block.position, position as i64);
            assert_eq!(block.content, node.text);
            assert_eq!(block.task_status.as_deref(), node.task_status.map(TaskStatus::as_str));
        }
        let styles = g.block_presentations(page.id)?;
        assert_eq!(styles.len(), 1);
        assert_eq!(styles.get(&ids[&41]).copied(), config.nodes[0].presentation);
        let after = g.journal_template_snapshot(date)?;
        assert_eq!(after.disposition, JournalTemplateDisposition::ExistingContent);
        assert_eq!(after.outcome, Some(JournalTemplateOutcome::Applied));
        assert_eq!(g.conn.query_row(
            "SELECT template_writer FROM journal_template_state WHERE date=?1",
            [date], |r| r.get::<_, i64>(0))?, 15);
        assert_preview_conflict(&mut g, date, expected, config.revision)?;
        assert_preview_conflict(&mut g, date, Some(page.id), config.revision)?;
        assert_eq!(g.page_blocks(page.id)?.len(), ids.len());
    }
    assert!(g.lookup_journal("2027-02-14")?.is_some());
    assert_eq!(outcome(&g, "2027-02-14")?, None);
    Ok(())
}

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
fn preview_conflicts_match_snapshot_and_precede_every_mutation() -> Result<()> {
    use JournalTemplateDisposition::*;
    let mut g = Graph::in_memory()?;
    let date = "2026-12-10";
    let initial = g.journal_template_snapshot(date)?;
    assert!(!initial.config.enabled);
    assert_eq!(initial.disposition, Disabled);
    assert_preview_conflict(&mut g, date, None, initial.config.revision)?;
    let config = g.set_daily_template(initial.config.revision, true, date, preview_nodes())?;
    let rev = config.revision;
    let absent = g.journal_template_snapshot(date)?;
    assert_eq!(absent.disposition, EligiblePreview);
    assert_preview_conflict(&mut g, date, None, initial.config.revision)?;
    assert_preview_conflict(&mut g, date, Some(Uuid::new_v4()), rev)?;
    let pending = g.create_journal(date)?;
    assert_preview_conflict(&mut g, date, None, rev)?;
    assert_preview_conflict(&mut g, date, Some(Uuid::new_v4()), rev)?;
    let updated = g.set_daily_template(rev, true, date, preview_nodes())?;
    assert_preview_conflict(&mut g, date, Some(pending.id), rev)?;
    let rev = updated.revision;
    g.create_block(pending.id, None, "")?;
    assert_eq!(g.journal_template_snapshot(date)?.disposition, ExistingContent);
    assert_preview_conflict(&mut g, date, Some(pending.id), rev)?;

    let collision = "2026-12-11";
    g.create_page(collision)?;
    assert_eq!(g.journal_template_snapshot(collision)?.disposition, TitleConflict);
    assert_preview_conflict(&mut g, collision, None, rev)?;
    for (day, history) in [
        ("2026-12-12", "legacy"), ("2026-12-13", "skipped"), ("2026-12-14", "applied"),
    ] {
        let page = g.create_journal(day)?;
        g.conn.execute(
            "INSERT INTO journal_template_state(date,outcome,template_writer) VALUES(?1,?2,15)",
            params![day, history],
        )?;
        assert_eq!(g.journal_template_snapshot(day)?.disposition, ManualPreviewOnly);
        assert_preview_conflict(&mut g, day, Some(page.id), rev)?;
    }
    let excluded = "2026-12-15";
    g.conn.execute("INSERT INTO journal_template_exclusions VALUES(?1,'cleared')", [excluded])?;
    assert_eq!(g.journal_template_snapshot(excluded)?.disposition, Excluded);
    assert_preview_conflict(&mut g, excluded, None, rev)?;
    let disabled = g.set_daily_template(rev, false, date, preview_nodes())?;
    assert_preview_conflict(&mut g, "2026-12-16", None, disabled.revision)?;
    Ok(())
}

#[test]
fn preview_caller_rollback_removes_seed_outcome_page_and_references() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let config = g.set_daily_template(0, true, "2026-12-30", preview_nodes())?;
    let date = "2026-12-01";
    let tx = g.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
    let (page, ids) = daily_template::materialize_preview(&tx, date, None, config.revision)?;
    assert_eq!(ids.len(), config.nodes.len());
    assert_eq!(tx.query_row(
        "SELECT count(*) FROM blocks WHERE page_id=?1",
        [page.id.to_string()], |r| r.get::<_, i64>(0))?, ids.len() as i64);
    tx.rollback()?;
    assert!(g.pages()?.is_empty());
    assert!(g.lookup_journal(date)?.is_none());
    assert_eq!(outcome(&g, date)?, None);
    assert_eq!(g.conn.query_row("SELECT count(*) FROM blocks", [], |r| r.get::<_, i64>(0))?, 0);
    assert_eq!(g.journal_template_snapshot(date)?.disposition, JournalTemplateDisposition::EligiblePreview);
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
fn preview_upgrade_preserves_explicitly_enabled_configuration() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("preview-upgrade.db");
    let c = Connection::open(&path)?;
    c.execute_batch(
        "PRAGMA foreign_keys=ON; PRAGMA recursive_triggers=ON;
         CREATE TABLE schema_migrations(
             version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,
             applied_at INTEGER NOT NULL DEFAULT (unixepoch())) STRICT;",
    )?;
    crate::search::register(&c)?;
    for (index, (name, source)) in migrations::MIGRATIONS.iter().take(16).enumerate() {
        c.execute_batch(source)?;
        if *name == "reliability" {
            c.execute("INSERT INTO graph_identity VALUES(1,?1)", [Uuid::new_v4().to_string()])?;
        }
        c.execute(
            "INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)",
            params![index as i64 + 1, name, source.replace("\r\n", "\n")],
        )?;
    }
    let json = serde_json::to_string(&preview_nodes()).unwrap();
    c.execute(
        "UPDATE daily_template_config SET revision=1,enabled=1,eligible_from='2026-12-31',
         nodes_json=?1,presentation_revision=1 WHERE singleton=1",
        [&json],
    )?;
    drop(c);
    let g = Graph::open(&path)?;
    let config = g.daily_template()?;
    assert!(config.enabled);
    assert_eq!(config.revision, 1);
    assert_eq!(config.eligible_from.as_deref(), Some("2026-12-31"));
    assert_eq!(serde_json::to_string(&config.nodes).unwrap(), json);
    assert_eq!(g.journal_template_snapshot("2024-02-29")?.disposition,
        JournalTemplateDisposition::EligiblePreview);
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
