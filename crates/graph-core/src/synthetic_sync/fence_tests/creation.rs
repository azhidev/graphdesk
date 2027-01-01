use super::*;
use crate::sync_mutation::CreatePageMutation;
use SyntheticDelivery::*;

// Seed otherwise unreachable graph states before installing the same fence.
fn seeded(seed: impl FnOnce(&mut Graph, Uuid, Uuid)) -> (TempDir, SyntheticReplica) {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join("seed.sqlite3");
    let mut g = Graph::create(&path).unwrap();
    let graph = g.id().unwrap();
    let page = g.create_page("Seed").unwrap().id;
    let block = g.create_block(page, None, BASE).unwrap().id;
    seed(&mut g, page, block);
    g.conn.execute_batch(DDL).unwrap();
    crate::sync_write_fence::install(&mut g.conn).unwrap();
    (dir, SyntheticReplica { path, graph, page, block })
}

// Only the integrated Relay tests exercise real signatures and encryption.
fn envelope<'a>(c: &CreatePageMutation, wire: &'a [u8]) -> AuthenticatedPage<'a> {
    AuthenticatedPage::open(wire, |_| Ok((*c.graph.as_bytes(), *c.id.as_bytes(), c.encode()?))).unwrap()
}

fn assert_absent(replica: &SyntheticReplica, c: &CreatePageMutation) {
    let db = connection(&replica.path).unwrap();
    let any: bool = db.query_row(
        "SELECT EXISTS(SELECT 1 FROM pages WHERE id=?1
         UNION ALL SELECT 1 FROM blocks WHERE id=?2
         UNION ALL SELECT 1 FROM block_revisions WHERE block_id=?2
         UNION ALL SELECT 1 FROM e2e_probe_events WHERE id=?3)",
        params![c.page.to_string(), c.block.to_string(), c.id.to_string()], |r| r.get(0),
    ).unwrap();
    assert!(!any);
}

#[test]
fn create_rolls_back_every_row_and_rebuilds_local_search_on_retry() {
    let pair = SyntheticPair::create().unwrap();
    let c = pair.a.page_change("Lantern", "firelight").unwrap();
    let e = envelope(&c, b"sealed");
    assert!(pair.a.save_page_sealed(&e, true).is_err());
    assert!(pair.b.receive_page_authenticated(&e, true).is_err());
    for r in [&pair.a, &pair.b] {
        assert_absent(r, &c);
        let g = Graph::open_expected(&r.path, r.graph, true).unwrap();
        assert!(g.search("firelight").unwrap().is_empty());
        assert!(g.search("Lantern").unwrap().is_empty());
        assert_eq!(r.head().unwrap(), None);
    }
    assert!(pair.b.save_page_sealed(&e, false).is_err()); // inbox ID reserved
    assert_eq!(pair.a.save_page_sealed(&e, false).unwrap(), Applied);
    assert_eq!(pair.b.receive_page_authenticated(&e, false).unwrap(), Applied);
    for r in [&pair.a, &pair.b] {
        let mut g = Graph::open_expected(&r.path, r.graph, true).unwrap();
        assert_eq!(g.search("Lantern").unwrap()[0].id, c.page);
        assert_eq!(g.search_partial("elight", false).unwrap()[0].id, c.block);
        assert!(g.create_block(c.page, None, "extra").is_err());
        assert!(g.update_block(c.block, "other").is_err());
        assert!(g.delete_page(c.page).is_err());
        assert!(r.has_page_root(&c).unwrap());
    }
}

#[test]
fn create_rechecks_head_after_sealing_and_waits_for_text_parent() {
    let pair = SyntheticPair::create().unwrap();
    let stale = pair.a.page_change("Before", "stale").unwrap();
    let text = pair.a.change("parent edit").unwrap();
    pair.a.save_sealed(&text, b"text", false).unwrap();
    let stale_event = envelope(&stale, b"stale");
    assert!(pair.a.save_page_sealed(&stale_event, false).is_err());
    assert_absent(&pair.a, &stale);
    let child = pair.a.page_change("After", "child").unwrap();
    assert_eq!(child.parent, Some(text.id));
    let event = envelope(&child, b"child");
    assert_eq!(pair.a.save_page_sealed(&event, false).unwrap(), Applied);
    assert_eq!(pair.b.receive_page_authenticated(&event, false).unwrap(), Pending);
    assert_absent(&pair.b, &child);
    assert_eq!(pair.b.receive_authenticated(&text, b"text", false).unwrap(), Applied);
    assert_eq!(pair.b.receive_page_authenticated(&event, false).unwrap(), Applied);
    assert_eq!(pair.b.receive_page_authenticated(&stale_event, false).unwrap(), Conflict);
    assert_eq!(pair.b.inbox(stale.id).unwrap(), Some((b"stale".to_vec(), "conflict".into())));
    assert_absent(&pair.b, &stale);
    assert_eq!(pair.b.head().unwrap(), Some(child.id));
}

#[test]
fn create_rejects_normalized_path_and_deleted_or_live_identity_collisions() {
    let mut deleted = Uuid::nil();
    let (_dir, r) = seeded(|g, page, _| {
        deleted = g.create_block(page, None, "deleted").unwrap().id;
        g.delete_block(deleted).unwrap();
        // Legacy stored key differs, normalized display path still matches.
        g.conn.execute("UPDATE pages SET title=?1 WHERE id=?2",
            params!["  CAFe\u{301}  ", page.to_string()]).unwrap();
    });
    let title = r.page_change("Café", "test").unwrap();
    let e = envelope(&title, b"title");
    assert!(r.save_page_sealed(&e, false).is_err());
    assert_eq!(r.receive_page_authenticated(&e, false).unwrap(), Conflict);
    assert_absent(&r, &title);
    let fresh = r.page_change("Other", "test").unwrap();
    for c in [
        CreatePageMutation { block: deleted, ..fresh.clone() },
        CreatePageMutation { block: r.block, ..fresh.clone() },
        CreatePageMutation { page: r.page, ..fresh.clone() },
    ] {
        assert!(matches!(r.save_page_sealed(&envelope(&c, b"collision"), false), Err(Error::Conflict(_))));
    }
    let revision: i64 = connection(&r.path).unwrap().query_row(
        "SELECT revision FROM block_revisions WHERE block_id=?1", [deleted.to_string()], |row| row.get(0)).unwrap();
    assert_eq!(revision, 1);
    assert_absent(&r, &fresh);
    assert_eq!(r.head().unwrap(), None);
    assert!(r.pending().unwrap().is_empty());
}

#[test]
fn create_never_rebinds_links_or_materializes_a_journal() {
    for mode in ["ordinary", "date", "explicit"] {
        let (_dir, r) = seeded(|g, page, block| match mode {
            "ordinary" => g.update_block(block, "[[Target]]").unwrap(),
            "date" => {
                g.update_block(block, "[[2027-01-01]]").unwrap();
                let journal = g.lookup_journal("2027-01-01").unwrap().unwrap();
                g.delete_page(journal.id).unwrap();
            }
            _ => g.add_reference(block, page).unwrap(),
        });
        let c = r.page_change("Target", "plain").unwrap();
        let event = envelope(&c, b"links");
        assert!(r.save_page_sealed(&event, false).is_err());
        assert_absent(&r, &c);
        let g = Graph::open_expected(&r.path, r.graph, true).unwrap();
        assert!(g.lookup_journal("2027-01-01").unwrap().is_none());
        let refs = g.inline_references(r.page).unwrap();
        if mode != "explicit" {
            assert_eq!(refs.len(), 1);
            assert_eq!(refs[0].target_page_id, None);
        }
        assert_eq!(r.head().unwrap(), None);
    }
}

#[test]
fn create_fence_checks_exact_columns_and_revision_zero() {
    let pair = SyntheticPair::create().unwrap();
    let r = &pair.a;
    let c = r.page_change("Exact", "only").unwrap();
    let mut g = Graph::open_expected(&r.path, r.graph, true).unwrap();
    crate::sync_write_fence::authorize_create(&g.conn, &c).unwrap();
    let tx = g.conn.transaction_with_behavior(TransactionBehavior::Immediate).unwrap();
    let insert = "INSERT INTO pages VALUES(?1,?2,?3,?4,?5)";
    let time = c.created_at;
    for (title, key, updated) in [("Other", "exact", time), ("Exact", "bad", time), ("Exact", "exact", time+1)] {
        assert!(tx.execute(insert, params![c.page.to_string(), title, key, time, updated]).is_err());
    }
    tx.execute(insert, params![c.page.to_string(), c.title, "exact", time, time]).unwrap();
    assert!(tx.execute("INSERT OR REPLACE INTO pages VALUES(?1,?2,?3,?4,?4)",
        params![c.page.to_string(), c.title, "exact", time]).is_err());
    let block = c.block.to_string();
    for revision in [0, 1] {
        assert!(tx.execute("INSERT INTO block_revisions VALUES(?1,?2)", params![block, revision]).is_err());
    }
    let root = "INSERT INTO blocks(id,page_id,position,content,created_at,updated_at,task_status,todo_conversion_date)
                VALUES(?1,?2,?3,?4,?5,?6,?7,?8)";
    for (pos, content, updated, task, date) in [
        (1, "only", time, None, None), (0, "wrong", time, None, None),
        (0, "only", time+1, None, None), (0, "only", time, Some("todo"), None),
        (0, "only", time, None, Some("2027-01-01")),
    ] {
        assert!(tx.execute(root, params![block, c.page.to_string(), pos, content, time, updated, task, date]).is_err());
    }
    tx.execute(root, params![block, c.page.to_string(), 0, c.content, time, time, rusqlite::types::Null, rusqlite::types::Null]).unwrap();
    assert!(tx.execute("UPDATE block_revisions SET revision=1 WHERE block_id=?1", [block]).is_err());
    tx.rollback().unwrap();
    assert_absent(r, &c);
}
