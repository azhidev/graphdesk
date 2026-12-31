use super::*;

// Assemble the shipped prefix on the connection that will remain open.
// Calling migrate_expected here would give the simulated old writer the
// very capability this test is intended to withhold.
fn open_v16(path: &std::path::Path, enabled: bool) -> Result<Connection> {
    let old = Connection::open(path)?;
    old.execute_batch(
        "PRAGMA foreign_keys=ON;
         PRAGMA recursive_triggers=ON;
         PRAGMA journal_mode=WAL;
         CREATE TABLE schema_migrations (
             version INTEGER PRIMARY KEY, name TEXT NOT NULL, source TEXT NOT NULL,
             applied_at INTEGER NOT NULL DEFAULT (unixepoch())
         ) STRICT;",
    )?;
    crate::search::register(&old)?;
    let tx = old.unchecked_transaction()?;
    for (index, (name, source)) in migrations::MIGRATIONS.iter().take(16).enumerate() {
        tx.execute_batch(source)?;
        if *name == "inline_references" {
            crate::references::backfill(&tx)?;
        }
        if *name == "reliability" {
            tx.execute("INSERT INTO graph_identity VALUES(1,?1)", [Uuid::new_v4().to_string()])?;
        }
        tx.execute(
            "INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)",
            params![index as i64 + 1, name, source.replace("\r\n", "\n")],
        )?;
    }
    tx.execute(
        "UPDATE daily_template_config
         SET revision=7,presentation_revision=7,enabled=?1,
             eligible_from='2026-12-30',nodes_json=?2 WHERE singleton=1",
        params![enabled, serde_json::to_string(&nodes("Saved")).unwrap()],
    )?;
    tx.commit()?;
    Ok(old)
}

fn stored_config(conn: &Connection) -> Result<(i64, i64, bool, Option<String>, String)> {
    Ok(conn.query_row(
        "SELECT revision,presentation_revision,enabled,eligible_from,nodes_json
         FROM daily_template_config WHERE singleton=1",
        [],
        |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?, r.get(3)?, r.get(4)?)),
    )?)
}

#[test]
fn fresh_graph_stays_disabled_until_explicit_activation() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("fresh.db");
    let mut g = Graph::create(&path)?;
    let defaults = (0, 0, false, None, "[]".to_owned());
    assert_eq!(stored_config(&g.conn)?, defaults);
    let pending = g.create_journal("2026-12-30")?;
    let written = g.create_journal("2026-12-31")?;
    g.create_block(written.id, None, "user entry")?;
    assert_eq!(outcome(&g, "2026-12-31")?.as_deref(), Some("skipped"));
    assert_eq!(g.page_blocks(written.id)?.len(), 1);
    drop(g);

    let mut g = Graph::open(&path)?;
    for date in ["2026-12-30", "2027-01-01"] {
        let snapshot = g.journal_template_snapshot(date)?;
        assert_eq!(snapshot.disposition, JournalTemplateDisposition::Disabled);
        assert!(!snapshot.config.enabled);
        assert_eq!(snapshot.config.revision, 0);
        assert_eq!(snapshot.config.eligible_from, None);
        assert!(snapshot.config.nodes.is_empty());
        assert!(!snapshot.has_blocks);
        assert_eq!(snapshot.outcome, None);
        assert_eq!(snapshot.exclusion, None);
    }
    assert!(g.lookup_journal("2027-01-01")?.is_none());
    assert_eq!(stored_config(&g.conn)?, defaults);
    configured(&mut g)?;
    drop(g);

    let g = Graph::open(&path)?;
    let config = g.daily_template()?;
    assert!(config.enabled);
    assert_eq!(config.revision, 1);
    assert_eq!(config.eligible_from.as_deref(), Some("2026-12-30"));
    assert_eq!(config.nodes[0].text, "Focus tasks");
    assert!(g.page_blocks(pending.id)?.is_empty());
    assert_eq!(outcome(&g, "2026-12-30")?, None);
    assert_eq!(g.page_blocks(written.id)?.len(), 1);
    assert_eq!(outcome(&g, "2026-12-31")?.as_deref(), Some("skipped"));
    Ok(())
}

#[test]
fn v16_disabled_preferences_survive_upgrade_without_activation() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("disabled.db");
    let old = open_v16(&path, false)?;
    let before = stored_config(&old)?;
    drop(old);
    let mut g = Graph::open(&path)?;
    assert_eq!(stored_config(&g.conn)?, before);
    let date = "2026-12-31";
    let page = g.create_journal(date)?;
    let snapshot = g.journal_template_snapshot(date)?;
    assert_eq!(snapshot.disposition, JournalTemplateDisposition::Disabled);
    assert!(!snapshot.config.enabled);
    assert_eq!(snapshot.config.nodes[0].text, "Saved tasks");
    assert_eq!(snapshot.outcome, None);
    assert_eq!(snapshot.exclusion, None);
    g.create_block(page.id, None, "manual")?;
    assert_eq!(g.page_blocks(page.id)?.len(), 1);
    assert_eq!(outcome(&g, date)?.as_deref(), Some("skipped"));
    drop(g);
    let g = Graph::open(&path)?;
    assert_eq!(stored_config(&g.conn)?, before);
    Ok(())
}

#[test]
fn preopened_v16_writer_cannot_change_schema17_journal_lifecycle() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("mixed.db");
    let old = open_v16(&path, true)?;
    let before = stored_config(&old)?;
    let full = Uuid::new_v4();
    let pending = Uuid::new_v4();
    let spare = Uuid::new_v4();
    let block = Uuid::new_v4();
    for (id, day) in [(full, "2026-12-27"), (pending, "2026-12-30"), (spare, "2026-12-31")] {
        old.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,?2,?2)",
            params![id.to_string(), day])?;
        if id != spare {
            old.execute("INSERT INTO journals(page_id,date) VALUES(?1,?2)",
                params![id.to_string(), day])?;
        }
    }
    old.execute_batch(
        "INSERT INTO journal_template_state(date,outcome,template_writer)
             VALUES('2026-12-27','skipped',15);
         INSERT INTO journal_template_state(date,outcome) VALUES('2026-12-26','deleted');",
    )?;
    old.execute("INSERT INTO blocks(id,page_id,position,content) VALUES(?1,?2,0,'preserved')",
        params![block.to_string(), full.to_string()])?;

    // These are valid schema 16 statements, including both writer-15
    // outcomes and a configuration update satisfying the revision guard.
    let mut apply = old.prepare(
        "INSERT INTO journal_template_state(date,outcome,template_writer)
         VALUES('2026-12-30','applied',15)",
    )?;
    let mut skip = old.prepare(
        "INSERT INTO journal_template_state(date,outcome,template_writer)
         VALUES('2026-12-28','skipped',15)",
    )?;
    let mut clear = old.prepare("DELETE FROM blocks WHERE id=?1")?;
    let mut configure = old.prepare(
        "UPDATE daily_template_config SET revision=8,presentation_revision=8,
         enabled=0,eligible_from=NULL,nodes_json='[]' WHERE singleton=1",
    )?;
    let mut insert = old.prepare(
        "INSERT INTO blocks(id,page_id,position,content) VALUES(?1,?2,1,'stale')",
    )?;
    let mut delete_page = old.prepare("DELETE FROM pages WHERE id=?1")?;
    let mut delete_journal = old.prepare("DELETE FROM journals WHERE page_id=?1")?;
    let mut insert_journal = old.prepare("INSERT INTO journals(page_id,date) VALUES(?1,'2026-12-31')")?;
    let changes = || old.query_row("SELECT total_changes()", [], |r| r.get::<_, i64>(0));
    let original_changes = changes()?;

    let mut g = Graph::open(&path)?;
    assert_eq!(stored_config(&g.conn)?, before);
    assert!(g.daily_template()?.enabled);
    assert_eq!(g.daily_template()?.nodes[0].text, "Saved tasks");
    assert!(g.page_blocks(pending)?.is_empty());
    assert_eq!(outcome(&g, "2026-12-30")?, None);
    assert!(apply.execute([]).is_err());
    assert!(skip.execute([]).is_err());
    assert!(clear.execute([block.to_string()]).is_err());
    assert!(configure.execute([]).is_err());
    assert!(insert.execute(params![Uuid::new_v4().to_string(), full.to_string()]).is_err());
    assert!(delete_page.execute([full.to_string()]).is_err());
    assert!(delete_journal.execute([pending.to_string()]).is_err());
    assert!(insert_journal.execute([spare.to_string()]).is_err());

    for sql in [
        "UPDATE journals SET date='2026-12-29' WHERE date='2026-12-30'",
        "UPDATE journals SET page_id=(SELECT id FROM pages WHERE title='2026-12-31') WHERE date='2026-12-30'",
        "INSERT OR REPLACE INTO journals SELECT page_id,date FROM journals WHERE date='2026-12-27'",
        "DELETE FROM blocks",
        "UPDATE blocks SET content='stale'",
        "INSERT OR REPLACE INTO blocks(id,page_id,position,content) SELECT id,page_id,position,'stale' FROM blocks",
        "INSERT OR REPLACE INTO pages(id,title,title_key) SELECT id,title,title_key FROM pages WHERE title='2026-12-27'",
        "UPDATE pages SET title='stale' WHERE title='2026-12-27'",
        "INSERT INTO journal_template_state(date,outcome,template_writer) VALUES('2026-12-30','applied',15)",
        "INSERT INTO journal_template_state(date,outcome,template_writer) VALUES('2026-12-28','skipped',15)",
        "UPDATE journal_template_state SET outcome='deleted' WHERE date='2026-12-27'",
        "DELETE FROM journal_template_state WHERE date='2026-12-27'",
        "INSERT OR REPLACE INTO daily_template_config VALUES(1,8,0,NULL,'[]',8)",
        "UPDATE daily_template_config SET revision=8,presentation_revision=8,eligible_from='2027-01-01'",
        "DELETE FROM daily_template_config",
        "INSERT INTO journal_template_exclusions VALUES('2026-12-30','cleared')",
        "UPDATE journal_template_exclusions SET reason='cleared' WHERE date='2026-12-26'",
        "DELETE FROM journal_template_exclusions WHERE date='2026-12-26'",
    ] {
        let err = old.execute(sql, []).unwrap_err();
        assert!(err.to_string().contains("graphdesk_schema17_writer"), "{sql}: {err}");
    }
    old.execute_batch("PRAGMA foreign_keys=OFF; PRAGMA recursive_triggers=OFF;")?;
    assert!(old.execute("DELETE FROM pages WHERE id=?1", [full.to_string()]).is_err());
    assert!(old.execute("INSERT OR REPLACE INTO blocks SELECT * FROM blocks", []).is_err());
    assert_eq!(changes()?, original_changes);
    assert_eq!(stored_config(&old)?, before);
    assert_eq!(old.query_row("SELECT content FROM blocks", [], |r| r.get::<_, String>(0))?, "preserved");
    assert_eq!(g.lookup_journal("2026-12-27")?.unwrap().id, full);
    assert_eq!(g.lookup_journal("2026-12-30")?.unwrap().id, pending);
    assert!(g.lookup_journal("2026-12-31")?.is_none());
    assert_eq!(g.page_blocks(full)?.len(), 1);
    assert_eq!(g.page_blocks(full)?[0].id, block);
    assert_eq!(outcome(&g, "2026-12-27")?.as_deref(), Some("skipped"));
    assert_eq!(outcome(&g, "2026-12-28")?, None);
    assert_eq!(outcome(&g, "2026-12-30")?, None);
    assert_eq!(g.journal_template_snapshot("2026-12-26")?.exclusion,
        Some(JournalTemplateExclusion::Deleted));
    assert_eq!(g.journal_template_snapshot("2026-12-27")?.exclusion, None);
    assert_eq!(g.journal_template_snapshot("2026-12-30")?.exclusion, None);

    g.delete_block(block)?;
    let cleared = g.journal_template_snapshot("2026-12-27")?;
    assert_eq!(cleared.exclusion, Some(JournalTemplateExclusion::Cleared));
    assert_eq!(cleared.disposition, JournalTemplateDisposition::Excluded);
    assert_eq!(outcome(&g, "2026-12-27")?.as_deref(), Some("skipped"));
    g.create_block(pending, None, "current")?;
    assert_eq!(g.page_blocks(pending)?.len(), 3);
    assert_eq!(outcome(&g, "2026-12-30")?.as_deref(), Some("applied"));
    g.delete_page(pending)?;
    let recreated = g.create_journal("2026-12-30")?;
    assert_ne!(recreated.id, pending);
    assert_eq!(g.journal_template_snapshot("2026-12-30")?.exclusion,
        Some(JournalTemplateExclusion::Deleted));
    assert_eq!(outcome(&g, "2026-12-30")?.as_deref(), Some("applied"));
    assert_eq!(stored_config(&g.conn)?, before);
    Ok(())
}
