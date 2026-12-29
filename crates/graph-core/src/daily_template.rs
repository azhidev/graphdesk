//! Graph-owned Daily Template configuration and transaction-local first-write initialization.
use std::collections::HashMap;
use chrono::NaiveDate;
use rusqlite::{params, Connection, OptionalExtension, Transaction, TransactionBehavior};
use serde::{Deserialize, Serialize};
use uuid::Uuid;
use crate::{Error, Graph, Result, TaskStatus};

const MAX_NODES: usize = 64;
const MAX_DEPTH: usize = 8;
const MAX_BYTES: usize = 16 * 1024;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DailyTemplateNode {
    pub id: u32,
    pub parent: Option<u32>,
    pub text: String,
    pub task_status: Option<TaskStatus>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DailyTemplateConfig {
    pub revision: i64,
    pub enabled: bool,
    /// Inclusive canonical date. On each enable transition, start no earlier than tomorrow.
    pub eligible_from: Option<String>,
    pub nodes: Vec<DailyTemplateNode>,
}

fn validate(nodes: &[DailyTemplateNode], enabled: bool) -> Result<String> {
    if nodes.len() > MAX_NODES || (enabled && nodes.is_empty()) {
        return Err(Error::Invalid("daily template requires 1–64 nodes when enabled".into()));
    }
    let mut depths = HashMap::new();
    for node in nodes {
        if depths.contains_key(&node.id) { return Err(Error::Invalid("duplicate daily template node".into())); }
        let depth = match node.parent {
            None => 1,
            Some(parent) => depths.get(&parent).copied().ok_or_else(|| Error::Invalid("daily template parent must precede child".into()))? + 1,
        };
        if depth > MAX_DEPTH { return Err(Error::Invalid("daily template exceeds maximum depth".into())); }
        depths.insert(node.id, depth);
    }
    let json = serde_json::to_string(nodes).map_err(|_| Error::Invalid("invalid daily template document".into()))?;
    if json.len() > MAX_BYTES { return Err(Error::Invalid("daily template exceeds 16 KiB".into())); }
    Ok(json)
}

fn read(conn: &Connection) -> Result<DailyTemplateConfig> {
    let (revision, enabled, eligible_from, json): (i64, bool, Option<String>, String) = conn.query_row(
        "SELECT revision,enabled,eligible_from,nodes_json FROM daily_template_config WHERE singleton=1",
        [], |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?, r.get(3)?)))?;
    let nodes: Vec<DailyTemplateNode> = serde_json::from_str(&json).map_err(|_| Error::Invalid("invalid stored daily template".into()))?;
    validate(&nodes, enabled)?;
    if let Some(date) = &eligible_from { crate::validate_journal_date(date)?; }
    if enabled && eligible_from.is_none() { return Err(Error::Invalid("enabled daily template lacks activation date".into())); }
    Ok(DailyTemplateConfig { revision, enabled, eligible_from, nodes })
}

impl Graph {
    pub fn daily_template(&self) -> Result<DailyTemplateConfig> { read(&self.conn) }

    /// Compare-and-set graph-local preferences. Explicit civil date comes from
    /// the client; editing an enabled template never shifts its activation boundary.
    /// Disabling preserves the editable tree and all already-written journal blocks.
    pub fn set_daily_template(&mut self, expected_revision: i64, enabled: bool,
        today: &str, nodes: Vec<DailyTemplateNode>) -> Result<DailyTemplateConfig> {
        let json = validate(&nodes, enabled)?;
        crate::validate_journal_date(today)?;
        let date = NaiveDate::parse_from_str(today, "%Y-%m-%d").map_err(|_| Error::Invalid("invalid daily template activation date".into()))?;
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let current = read(&tx)?;
        if current.revision != expected_revision { return Err(Error::Conflict("daily template changed; refresh before saving".into())); }
        let eligible_from = if enabled && !current.enabled {
            let tomorrow = date.succ_opt().ok_or_else(|| Error::Invalid("daily template activation date overflow".into()))?.format("%Y-%m-%d").to_string();
            crate::validate_journal_date(&tomorrow)?;
            Some(current.eligible_from.map_or(tomorrow.clone(), |prior| prior.max(tomorrow)))
        } else { current.eligible_from };
        let revision = expected_revision.checked_add(1).ok_or_else(|| Error::Conflict("daily template revision exhausted".into()))?;
        crate::changed(tx.execute("UPDATE daily_template_config SET revision=?1,enabled=?2,eligible_from=?3,nodes_json=?4 WHERE singleton=1 AND revision=?5",
            params![revision, enabled, eligible_from, json, expected_revision])?)?;
        tx.commit()?;
        Ok(DailyTemplateConfig { revision, enabled, eligible_from, nodes })
    }
}

/// Must be called under the user's IMMEDIATE write transaction, before the
/// requested block. A true return means the caller must treat seed rows as the
/// undo baseline but include them in the visible result of this operation.
pub(crate) fn initialize(tx: &Transaction<'_>, page: Uuid) -> Result<bool> {
    let date: Option<String> = tx.query_row("SELECT date FROM journals WHERE page_id=?1", [page.to_string()], |r| r.get(0)).optional()?;
    let Some(date) = date else { return Ok(false); };
    if tx.query_row("SELECT EXISTS(SELECT 1 FROM journal_template_state WHERE date=?1)", [&date], |r| r.get::<_,bool>(0))? { return Ok(false); }
    if tx.query_row("SELECT EXISTS(SELECT 1 FROM blocks WHERE page_id=?1)", [page.to_string()], |r| r.get::<_,bool>(0))? {
        return Err(Error::Conflict("pending journal already contains blocks; cannot safely initialize".into()));
    }
    let config=read(tx)?;
    let apply = config.enabled && config.eligible_from.as_ref().is_some_and(|start| &date >= start);
    tx.execute("INSERT INTO journal_template_state(date,outcome) VALUES(?1,?2)", params![date, if apply {"applied"} else {"skipped"}])?;
    if !apply { return Ok(false); }
    let mut identities: HashMap<u32, Uuid> = HashMap::new();
    let mut positions: HashMap<Option<u32>,i64> = HashMap::new();
    for node in config.nodes {
        let parent = node.parent.map(|id| identities.get(&id).copied().ok_or_else(|| Error::Invalid("daily template parent missing".into()))).transpose()?;
        let position = positions.entry(node.parent).or_insert(0);
        let id=Uuid::new_v4();
        tx.execute("INSERT INTO blocks(id,page_id,parent_id,position,content,task_status) VALUES(?1,?2,?3,?4,?5,?6)",
            params![id.to_string(),page.to_string(),parent.map(|p|p.to_string()),*position,node.text,node.task_status.map(TaskStatus::as_str)])?;
        crate::references::sync(tx,id,&node.text,None)?;
        identities.insert(node.id,id);
        *position += 1;
    }
    Ok(true)
}
