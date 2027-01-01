//! Synthetic integration probe only. No production schema, API or transport.
//! Real Graph/Editor writers run against two isolated, closed-copy fixtures.
//! SQL triggers are instrumentation to prove the transaction boundary, not the
//! future capture mechanism. Only one ordinary, reference-free text field is covered.
use graph_core::{EditAction, Editor, Error, Graph, Result};
use rusqlite::{params, Connection, OpenFlags, OptionalExtension};
use serde::{Deserialize, Serialize};
use std::path::{Path, PathBuf};
use tempfile::TempDir;
use uuid::Uuid;

const BASE: &str = "Synthetic base · برنامه";
const INSTRUMENT: &str = r#"
CREATE TABLE sync_probe_events (
    event_id TEXT PRIMARY KEY NOT NULL,
    payload TEXT NOT NULL,
    kind TEXT NOT NULL CHECK(kind IN ('local','remote'))
) STRICT;
CREATE TABLE sync_probe_head (
    singleton INTEGER PRIMARY KEY CHECK(singleton=1),
    event_id TEXT REFERENCES sync_probe_events(event_id)
) STRICT;
INSERT INTO sync_probe_head VALUES(1,NULL);
CREATE TABLE sync_probe_inbox (
    event_id TEXT PRIMARY KEY NOT NULL,
    payload TEXT NOT NULL,
    state TEXT NOT NULL CHECK(state IN ('pending','conflict'))
) STRICT;
CREATE TABLE sync_probe_context (
    singleton INTEGER PRIMARY KEY CHECK(singleton=1),
    graph_id TEXT NOT NULL, page_id TEXT NOT NULL, block_id TEXT NOT NULL,
    event_id TEXT NOT NULL, parent_id TEXT,
    old_text TEXT NOT NULL, new_text TEXT NOT NULL,
    payload TEXT NOT NULL,
    kind TEXT NOT NULL CHECK(kind IN ('local','remote')),
    fail INTEGER NOT NULL CHECK(fail IN (0,1))
) STRICT;
CREATE TRIGGER sync_probe_capture AFTER UPDATE OF content ON blocks
WHEN OLD.content IS NOT NEW.content
BEGIN
    SELECT CASE WHEN NOT EXISTS (
        SELECT 1 FROM sync_probe_context c, sync_probe_head h, graph_identity g
        WHERE c.singleton=1 AND h.singleton=1 AND g.singleton=1
          AND c.graph_id=g.id AND c.page_id=NEW.page_id AND c.block_id=NEW.id
          AND c.parent_id IS h.event_id AND c.old_text=OLD.content AND c.new_text=NEW.content
          AND (c.kind='local' OR EXISTS (
              SELECT 1 FROM sync_probe_inbox i
              WHERE i.event_id=c.event_id AND i.payload=c.payload AND i.state='pending'
          ))
    ) THEN RAISE(ABORT,'sync probe: no matching capture context') END;
    INSERT INTO sync_probe_events
        SELECT event_id,payload,kind FROM sync_probe_context;
    UPDATE sync_probe_head SET event_id=(SELECT event_id FROM sync_probe_context)
        WHERE singleton=1;
    DELETE FROM sync_probe_inbox
        WHERE event_id=(SELECT event_id FROM sync_probe_context WHERE kind='remote');
    -- Fail after writing the event/head/receipt effects, but before Core commits.
    SELECT CASE WHEN (SELECT fail FROM sync_probe_context)=1
        THEN RAISE(ABORT,'sync probe: injected rollback') END;
    DELETE FROM sync_probe_context;
END;
"#;

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
struct Scope {
    graph: Uuid,
    page: Uuid,
    block: Uuid,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
struct Change {
    id: Uuid,
    scope: Scope,
    parent: Option<Uuid>,
    before: String,
    after: String,
}
impl Change {
    fn bytes(&self) -> String { serde_json::to_string(self).unwrap() }
}

#[derive(Clone, Copy)]
enum Writer { Graph, Editor }

#[derive(Debug, PartialEq, Eq)]
enum Delivery { Applied, Duplicate, Pending, Conflict }

struct Replica {
    path: PathBuf,
    scope: Scope,
}

struct Pair {
    _dir: TempDir,
    a: Replica,
    b: Replica,
}

fn conn(path: &Path) -> Connection {
    let c = Connection::open_with_flags(path, OpenFlags::SQLITE_OPEN_READ_WRITE).unwrap();
    c.execute_batch("PRAGMA foreign_keys=ON;").unwrap();
    c
}

fn pair() -> Pair {
    let dir = tempfile::tempdir().unwrap();
    let a_path = dir.path().join("a.sqlite3");
    let b_path = dir.path().join("b.sqlite3");
    let scope = {
        let mut graph = Graph::create(&a_path).unwrap();
        let page = graph.create_page("Synthetic Sync Trial").unwrap();
        let block = graph.create_block(page.id, None, BASE).unwrap();
        Scope { graph: graph.id().unwrap(), page: page.id, block: block.id }
    };
    // Only the closed disposable fixture is cloned. This is not a production
    // bootstrap; never copy live or personal graph files. Explicitly refuse WAL.
    let wal = dir.path().join("a.sqlite3-wal");
    assert!(!wal.exists() || std::fs::metadata(wal).unwrap().len() == 0);
    std::fs::copy(&a_path, &b_path).unwrap();
    for path in [&a_path, &b_path] {
        assert_eq!(Graph::inspect_identity(path, true).unwrap(), scope.graph);
        conn(path).execute_batch(INSTRUMENT).unwrap();
    }
    Pair {
        _dir: dir,
        a: Replica { path: a_path, scope: scope.clone() },
        b: Replica { path: b_path, scope },
    }
}

impl Replica {
    fn text(&self) -> String {
        let g = Graph::open_expected(&self.path, self.scope.graph, true).unwrap();
        let blocks = g.page_blocks(self.scope.page).unwrap();
        assert_eq!(blocks.len(), 1);
        assert_eq!(blocks[0].id, self.scope.block);
        blocks[0].content.clone()
    }
    fn revision(&self) -> i64 {
        conn(&self.path).query_row(
            "SELECT revision FROM block_revisions WHERE block_id=?1",
            [self.scope.block.to_string()], |r| r.get(0),
        ).unwrap()
    }
    fn head(&self) -> Option<Uuid> {
        let raw: Option<String> = conn(&self.path).query_row(
            "SELECT event_id FROM sync_probe_head WHERE singleton=1", [], |r| r.get(0),
        ).unwrap();
        raw.map(|s| Uuid::parse_str(&s).unwrap())
    }
    fn event(&self, id: Uuid) -> Option<(String, String)> {
        conn(&self.path).query_row(
            "SELECT payload,kind FROM sync_probe_events WHERE event_id=?1",
            [id.to_string()], |r| Ok((r.get(0)?,r.get(1)?)),
        ).optional().unwrap()
    }
    fn inbox(&self, id: Uuid) -> Option<(String, String)> {
        conn(&self.path).query_row(
            "SELECT payload,state FROM sync_probe_inbox WHERE event_id=?1",
            [id.to_string()], |r| Ok((r.get(0)?,r.get(1)?)),
        ).optional().unwrap()
    }
    fn event_count(&self) -> i64 {
        conn(&self.path).query_row("SELECT count(*) FROM sync_probe_events", [], |r| r.get(0)).unwrap()
    }
    fn change(&self, after: &str) -> Change {
        Change {
            id: Uuid::new_v4(), scope: self.scope.clone(), parent: self.head(),
            before: self.text(), after: after.into(),
        }
    }
    fn validate(&self, c: &Change) -> Result<()> {
        // No real GraphDesk graph is enrolled; limit proof to this single field.
        if c.scope != self.scope || c.before == c.after ||
            c.before.len() > 4096 || c.after.len() > 4096 ||
            c.before.contains("[[") || c.after.contains("[[") ||
            c.parent == Some(c.id)
        {
            return Err(Error::Invalid("sync probe: unsupported or mis-scoped change".into()));
        }
        Ok(())
    }
    fn stage(&self, c: &Change, kind: &str, fail: bool) -> Result<()> {
        self.validate(c)?;
        let mut db = conn(&self.path);
        let tx = db.transaction()?;
        let previous: Option<(String,String)> = tx.query_row(
            "SELECT payload,kind FROM sync_probe_context WHERE singleton=1",
            [], |r| Ok((r.get(0)?,r.get(1)?)),
        ).optional()?;
        let payload = c.bytes();
        if previous.as_ref().is_some_and(|(p,k)| p != &payload || k.as_str() != kind) {
            return Err(Error::Conflict("sync probe: unresolved previous attempt".into()));
        }
        tx.execute("DELETE FROM sync_probe_context", [])?;
        tx.execute(
            "INSERT INTO sync_probe_context VALUES(1,?1,?2,?3,?4,?5,?6,?7,?8,?9,?10)",
            params![c.scope.graph.to_string(),c.scope.page.to_string(),c.scope.block.to_string(),
                c.id.to_string(),c.parent.map(|i|i.to_string()),c.before,c.after,payload,kind,if fail {1i64} else {0i64}],
        )?;
        tx.commit()?;
        Ok(())
    }
    fn save(&self, c: &Change, kind: &str, fail: bool, writer: Writer) -> Result<()> {
        self.stage(c, kind, fail)?;
        // Actual Core public writers. The trigger executes in their real
        // SQLite transaction. Stage context is test instrumentation only.
        let mut graph = Graph::open_expected(&self.path, self.scope.graph, true)?;
        match writer {
            Writer::Graph => graph.update_block(self.scope.block, &c.after)?,
            Writer::Editor => {
                let mut editor = Editor::new(graph);
                let r = editor.apply(self.scope.page, EditAction::SaveText {
                    id: self.scope.block, expected: c.before.clone(),
                    revision: self.revision(), content: c.after.clone(),
                }, None)?;
                assert_eq!(r.changed.len(), 1);
                assert_eq!(r.changed[0].id, self.scope.block);
                assert_eq!(r.changed[0].content, c.after);
            }
        }
        Ok(())
    }
    fn local(&self, c: &Change, fail: bool, writer: Writer) -> Result<()> {
        self.validate(c)?;
        if self.event(c.id).is_some() {
            return Err(Error::Conflict("sync probe: event already committed".into()));
        }
        self.save(c, "local", fail, writer)
    }
    fn receive(&self, c: &Change, fail: bool) -> Result<Delivery> {
        self.validate(c)?;
        let bytes = c.bytes();
        if let Some((existing,_)) = self.event(c.id) {
            if existing != bytes {
                return Err(Error::Conflict("sync probe: reused event ID".into()));
            }
            return Ok(Delivery::Duplicate);
        }
        if let Some((existing,_)) = self.inbox(c.id) {
            if existing != bytes {
                return Err(Error::Conflict("sync probe: changed pending event".into()));
            }
        } else {
            conn(&self.path).execute(
                "INSERT INTO sync_probe_inbox VALUES(?1,?2,'pending')",
                params![c.id.to_string(),bytes],
            )?;
        }
        if c.parent.is_some_and(|parent| self.event(parent).is_none()) {
            return Ok(Delivery::Pending);
        }
        if self.head() != c.parent || self.text() != c.before {
            conn(&self.path).execute(
                "UPDATE sync_probe_inbox SET state='conflict' WHERE event_id=?1",
                [c.id.to_string()],
            )?;
            return Ok(Delivery::Conflict);
        }
        // The trigger inserts the receipt/head and retires the pending item
        // atomically with the Core save, or its injected failure rolls them back.
        self.save(c, "remote", fail, Writer::Editor)?;
        Ok(Delivery::Applied)
    }
    fn assert_integrity(&self) {
        let c = conn(&self.path);
        let integrity: String = c.query_row("PRAGMA integrity_check", [], |r| r.get(0)).unwrap();
        assert_eq!(integrity, "ok");
        let mut stmt = c.prepare("PRAGMA foreign_key_check").unwrap();
        assert!(stmt.query([]).unwrap().next().unwrap().is_none());
    }
}

#[test]
fn sync_core_actual_graph_writer_rolls_back_outbox_and_retries_same_id() {
    let p = pair();
    let c = p.a.change("New · متن");
    let rev = p.a.revision();
    assert!(p.a.local(&c,true,Writer::Graph).is_err());
    assert_eq!(p.a.text(), BASE);
    assert_eq!(p.a.revision(), rev);
    assert_eq!(p.a.head(), None);
    assert_eq!(p.a.event_count(), 0);
    assert_eq!(p.a.event(c.id), None);
    p.a.local(&c,false,Writer::Graph).unwrap();
    assert_eq!(p.a.text(), c.after);
    assert_eq!(p.a.head(), Some(c.id));
    assert_eq!(p.a.event(c.id), Some((c.bytes(),"local".into())));
    assert_eq!(p.a.event_count(),1);
    assert!(p.a.local(&c,false,Writer::Graph).is_err());
    assert_eq!(p.b.text(),BASE);
    p.a.assert_integrity(); p.b.assert_integrity();
}

#[test]
fn sync_core_actual_editor_remote_receipt_is_atomic_and_retry_is_idempotent() {
    let p = pair();
    let c = p.a.change("Shared edit · آزمایش");
    p.a.local(&c,false,Writer::Editor).unwrap();
    let rev = p.b.revision();
    assert!(p.b.receive(&c,true).is_err());
    assert_eq!(p.b.text(),BASE);
    assert_eq!(p.b.revision(),rev);
    assert_eq!(p.b.head(),None);
    assert_eq!(p.b.event(c.id),None);
    assert_eq!(p.b.inbox(c.id),Some((c.bytes(),"pending".into())));
    assert_eq!(p.b.receive(&c,false).unwrap(),Delivery::Applied);
    assert_eq!(p.b.text(),c.after);
    assert_eq!(p.b.event(c.id),Some((c.bytes(),"remote".into())));
    assert_eq!(p.b.inbox(c.id),None);
    assert_eq!(p.b.head(),Some(c.id));
    let committed_rev=p.b.revision();
    assert_eq!(p.b.receive(&c,false).unwrap(),Delivery::Duplicate);
    assert_eq!(p.b.revision(),committed_rev);
    assert_eq!(p.b.event_count(),1);
    let mut corrupt=c.clone(); corrupt.after.push('!');
    assert!(p.b.receive(&corrupt,false).is_err());
    assert_eq!(p.b.text(),c.after);
    p.a.assert_integrity(); p.b.assert_integrity();
}

#[test]
fn sync_core_child_before_parent_remains_durable_until_dependency_arrives() {
    let p=pair();
    let first=p.a.change("first");
    p.a.local(&first,false,Writer::Editor).unwrap();
    let second=p.a.change("second");
    p.a.local(&second,false,Writer::Editor).unwrap();
    assert_eq!(second.parent,Some(first.id));
    assert_eq!(p.b.receive(&second,false).unwrap(),Delivery::Pending);
    assert_eq!(p.b.inbox(second.id),Some((second.bytes(),"pending".into())));
    assert_eq!(p.b.text(),BASE);
    let mut corrupt=second.clone(); corrupt.after.push('!');
    assert!(p.b.receive(&corrupt,false).is_err());
    assert_eq!(p.b.inbox(second.id),Some((second.bytes(),"pending".into())));
    assert_eq!(p.b.receive(&first,false).unwrap(),Delivery::Applied);
    assert_eq!(p.b.receive(&second,false).unwrap(),Delivery::Applied);
    assert_eq!(p.b.text(),p.a.text());
    assert_eq!(p.b.head(),p.a.head());
    assert_eq!(p.b.inbox(second.id),None);
    assert_eq!(p.b.event_count(),2);
    p.a.assert_integrity(); p.b.assert_integrity();
}

#[test]
fn sync_core_concurrent_writes_preserve_both_authored_values_and_reject_wrong_scope() {
    let p=pair();
    let a=p.a.change("Offline A · الف");
    let b=p.b.change("Offline B · ب");
    p.a.local(&a,false,Writer::Graph).unwrap();
    p.b.local(&b,false,Writer::Editor).unwrap();
    assert_eq!(p.a.receive(&b,false).unwrap(),Delivery::Conflict);
    assert_eq!(p.b.receive(&a,false).unwrap(),Delivery::Conflict);
    assert_eq!(p.a.text(),a.after);
    assert_eq!(p.b.text(),b.after);
    assert_eq!(p.a.inbox(b.id),Some((b.bytes(),"conflict".into())));
    assert_eq!(p.b.inbox(a.id),Some((a.bytes(),"conflict".into())));
    assert_eq!(p.a.head(),Some(a.id)); assert_eq!(p.b.head(),Some(b.id));
    let mut wrong=b.clone(); wrong.id=Uuid::new_v4(); wrong.scope.graph=Uuid::new_v4();
    assert!(p.a.receive(&wrong,false).is_err());
    assert_eq!(p.a.inbox(wrong.id),None);
    wrong.scope.graph=p.a.scope.graph; wrong.scope.block=Uuid::new_v4();
    assert!(p.a.receive(&wrong,false).is_err());
    assert_eq!(p.a.inbox(wrong.id),None);
    // A real, unprepared text writer fails closed in this synthetic harness.
    let mut graph=Graph::open_expected(&p.a.path,p.a.scope.graph,true).unwrap();
    assert!(graph.update_block(p.a.scope.block,"untracked write").is_err());
    drop(graph);
    assert_eq!(p.a.text(),a.after);
    assert_eq!(p.a.event_count(),1);
    assert_eq!(p.b.event_count(),1);
    p.a.assert_integrity(); p.b.assert_integrity();
}
