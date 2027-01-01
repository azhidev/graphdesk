//! Single ordinary page plus its first root on the disposable graph only.
use super::{
    check_inbox, committed, connection, mark_conflict, stage, SyntheticDelivery, SyntheticReplica,
    MAX_WIRE,
};
use crate::{
    canonical_page_title, daily_template, matching_page_id, normalized_path_key,
    read_all_pages_with_keys, references, sync_mutation::CreatePageMutation, sync_write_fence,
    Error, Graph, Result,
};
use rusqlite::{params, Connection, Transaction, TransactionBehavior};
use uuid::Uuid;

/// The synthetic client supplies the verified header and decrypted payload
/// from this exact wire. Keep that pairing immutable through capture/retry.
pub struct AuthenticatedPage<'a> {
    change: CreatePageMutation,
    wire: &'a [u8],
}

impl<'a> AuthenticatedPage<'a> {
    /// The caller's trusted opener verifies signature, membership scope and
    /// AEAD, returning the authenticated graph, event ID and plaintext.
    pub fn open(
        wire: &'a [u8],
        verify: impl FnOnce(&[u8]) -> Result<([u8; 16], [u8; 16], Vec<u8>)>,
    ) -> Result<Self> {
        if wire.is_empty() || wire.len() > MAX_WIRE {
            return Err(Error::Invalid("invalid synthetic wire size".into()));
        }
        let (graph, event, plaintext) = verify(wire)?;
        let change = CreatePageMutation::decode_authenticated(&plaintext, graph, event)?;
        Ok(Self { change, wire })
    }
}

impl SyntheticReplica {
    /// Realize all nondeterministic values before sealing, even when offline.
    pub fn page_change(&self, title: &str, content: &str) -> Result<CreatePageMutation> {
        let change = CreatePageMutation {
            id: Uuid::new_v4(),
            graph: self.graph,
            page: Uuid::new_v4(),
            block: Uuid::new_v4(),
            parent: self.head()?,
            title: canonical_page_title(title)?.0,
            content: content.into(),
            created_at: jiff::Timestamp::now().as_second(),
        };
        change.validate()?;
        Ok(change)
    }

    pub fn save_page_sealed(
        &self,
        page: &AuthenticatedPage<'_>,
        fail: bool,
    ) -> Result<SyntheticDelivery> {
        self.apply_page(page, "local", fail)
    }

    pub fn receive_page_authenticated(
        &self,
        page: &AuthenticatedPage<'_>,
        fail: bool,
    ) -> Result<SyntheticDelivery> {
        if page.change.graph != self.graph {
            return Err(Error::Conflict("wrong synthetic graph".into()));
        }
        if let Some(delivery) = self.queue(page.change.id, page.wire)? {
            return Ok(delivery);
        }
        self.apply_page(page, "remote", fail)
    }

    fn apply_page(
        &self,
        page: &AuthenticatedPage<'_>,
        kind: &str,
        fail: bool,
    ) -> Result<SyntheticDelivery> {
        let c = &page.change;
        let mut graph = Graph::open_expected(&self.path, self.graph, true)?;
        sync_write_fence::authorize_create(&graph.conn, c)?;
        let tx = graph
            .conn
            .transaction_with_behavior(TransactionBehavior::Immediate)?;
        c.validate()?;
        let (graph_id, head): (String, Option<String>) = tx.query_row(
            "SELECT g.id,h.event_id FROM graph_identity g JOIN e2e_probe_head h USING(singleton)
             WHERE g.singleton=1",
            [],
            |r| Ok((r.get(0)?, r.get(1)?)),
        )?;
        if c.graph != self.graph || graph_id != c.graph.to_string() {
            return Err(Error::Conflict("wrong synthetic graph".into()));
        }
        if committed(&tx, c.id, page.wire, kind == "local")? {
            return Ok(SyntheticDelivery::Duplicate);
        }
        check_inbox(&tx, c.id, page.wire, kind)?;
        if let Some(parent) = c.parent {
            let known: bool = tx.query_row(
                "SELECT EXISTS(SELECT 1 FROM e2e_probe_events WHERE id=?1)",
                [parent.to_string()],
                |r| r.get(0),
            )?;
            if !known {
                return if kind == "remote" {
                    Ok(SyntheticDelivery::Pending)
                } else {
                    Err(Error::Conflict("missing create parent".into()))
                };
            }
        }
        let key = canonical_page_title(&c.title)?.1;
        if head != c.parent.map(|p| p.to_string()) || collides(&tx, c, &key)? {
            if kind == "local" {
                return Err(Error::Conflict(
                    "stale parent or page creation collision".into(),
                ));
            }
            mark_conflict(&tx, c.id, page.wire)?;
            tx.commit()?;
            return Ok(SyntheticDelivery::Conflict);
        }
        insert_page_root(&tx, c, &key)?;
        stage(&tx, c.id, page.wire, kind, fail)?;
        tx.commit()?;
        Ok(SyntheticDelivery::Applied)
    }

    /// Reopen and verify both canonical rows, including all four timestamps.
    pub fn has_page_root(&self, c: &CreatePageMutation) -> Result<bool> {
        c.validate()?;
        Ok(c.graph == self.graph
            && exact_rows(
                &connection(&self.path)?,
                c,
                &canonical_page_title(&c.title)?.1,
            )?)
    }
}

fn collides(tx: &Transaction<'_>, c: &CreatePageMutation, key: &str) -> Result<bool> {
    let pages = read_all_pages_with_keys(tx)?;
    if matching_page_id(&pages, key, &normalized_path_key(&c.title)).is_some() {
        return Ok(true);
    }
    // A missing block alone is insufficient. Core retains revisions on delete
    // and its restore trigger would advance an existing revision.
    Ok(tx.query_row(
        "SELECT EXISTS(SELECT 1 FROM pages WHERE id IN (?1,?2)
            UNION ALL SELECT 1 FROM blocks WHERE id IN (?1,?2)
            UNION ALL SELECT 1 FROM block_revisions WHERE block_id IN (?1,?2))",
        params![c.page.to_string(), c.block.to_string()],
        |r| r.get(0),
    )?)
}

fn insert_page_root(tx: &Transaction<'_>, c: &CreatePageMutation, key: &str) -> Result<()> {
    tx.execute(
        "INSERT INTO pages(id,title,title_key,created_at,updated_at) VALUES(?1,?2,?3,?4,?4)",
        params![c.page.to_string(), c.title, key, c.created_at],
    )?;
    // Follow Core's normal create_page/create_block hooks. The fence rejects
    // implicit Journal creation or rebinding anywhere in the graph.
    references::resolve(tx)?;
    daily_template::initialize(tx, c.page)?;
    tx.execute(
        "INSERT INTO blocks(id,page_id,parent_id,position,content,created_at,updated_at)
                VALUES(?1,?2,NULL,0,?3,?4,?4)",
        params![
            c.block.to_string(),
            c.page.to_string(),
            c.content,
            c.created_at
        ],
    )?;
    references::sync(tx, c.block, &c.content, None)?;
    if !exact_rows(tx, c, key)? {
        return Err(Error::Conflict("unexpected page or reference state".into()));
    }
    Ok(())
}

fn exact_rows(conn: &Connection, c: &CreatePageMutation, key: &str) -> Result<bool> {
    Ok(conn.query_row(
        "SELECT EXISTS(SELECT 1 FROM pages p JOIN blocks b ON b.page_id=p.id
             JOIN block_revisions r ON r.block_id=b.id
             WHERE p.id=?1 AND p.title=?2 AND p.title_key=?3 AND b.id=?4 AND b.content=?5
               AND p.created_at=?6 AND p.updated_at=?6 AND b.created_at=?6 AND b.updated_at=?6
               AND b.parent_id IS NULL AND b.position=0 AND b.task_status IS NULL
               AND b.todo_conversion_date IS NULL AND r.revision=0
               AND NOT EXISTS(SELECT 1 FROM journals WHERE page_id=p.id)
               AND NOT EXISTS(SELECT 1 FROM blocks WHERE page_id=p.id AND id<>b.id))
         AND NOT EXISTS(SELECT 1 FROM inline_references)
         AND NOT EXISTS(SELECT 1 FROM page_references)",
        params![
            c.page.to_string(),
            c.title,
            key,
            c.block.to_string(),
            c.content,
            c.created_at
        ],
        |r| r.get(0),
    )?)
}
