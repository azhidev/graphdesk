//! Candidate for fail-closed writer enrollment. Enabled only in the lab.
//! A fenced fixture permits one exact text transition or page creation on a
//! dedicated connection. Unclassified ordinary tables cannot change. FTS
//! virtual/shadow tables are local derived state, not replicated.
//!
//! This is an application-integrity guard, not security against arbitrary SQL
//! capable of dropping triggers or registering spoofed functions. Production
//! migration and complete typed domain coverage are separate review gates.
use crate::{Result, canonical_page_title, sync_mutation::{BlockTextMutation, CreatePageMutation}};
use rusqlite::{Connection, TransactionBehavior, functions::FunctionFlags};

fn identifier(name: &str) -> String {
    format!("\"{}\"", name.replace('"', "\"\""))
}

/// Install on an already completely initialized, disposable graph. Do not
/// use on an actual graph: this is not a registered production migration.
pub(crate) fn install(conn: &mut Connection) -> Result<()> {
    let tx = conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
    let tables = {
        let mut stmt = tx.prepare(
            "SELECT name FROM pragma_table_list WHERE schema='main' AND type='table'
             AND name NOT LIKE 'sqlite_%' ORDER BY name"
        )?;
        let rows = stmt.query_map([], |r| r.get::<_, String>(0))?;
        rows.collect::<std::result::Result<Vec<_>, _>>()?
    };
    for table in tables {
        // The adapter manages these exact transport tables separately.
        if ["e2e_probe_events", "e2e_probe_head", "e2e_probe_inbox"].contains(&table.as_str()) {
            continue;
        }
        let name = identifier(&table);
        for action in ["INSERT", "UPDATE", "DELETE"] {
            let trigger = identifier(&format!("sync_lab_{table}_{}", action.to_lowercase()));
            let guard = if action == "INSERT" && table == "pages" {
                " WHEN NOT (NEW.updated_at IS NEW.created_at
                    AND NOT EXISTS(SELECT 1 FROM pages WHERE id=NEW.id OR title_key=NEW.title_key)
                    AND graphdesk_sync_page_v1(NEW.id, NEW.title, NEW.title_key, NEW.created_at) IS 1)".to_owned()
            } else if action == "INSERT" && table == "blocks" {
                " WHEN NOT (NEW.parent_id IS NULL AND NEW.position IS 0 AND NEW.task_status IS NULL
                    AND NEW.todo_conversion_date IS NULL AND NEW.updated_at IS NEW.created_at
                    AND NOT EXISTS(SELECT 1 FROM blocks WHERE id=NEW.id OR page_id=NEW.page_id)
                    AND NOT EXISTS(SELECT 1 FROM block_revisions WHERE block_id=NEW.id)
                    AND graphdesk_sync_root_v1(NEW.id, NEW.page_id, NEW.content, NEW.created_at) IS 1)".to_owned()
            } else if action == "INSERT" && table == "block_revisions" {
                " WHEN NOT (NEW.revision IS 0 AND graphdesk_sync_initial_v1(NEW.block_id) IS 1
                    AND EXISTS(SELECT 1 FROM blocks WHERE id=NEW.block_id)
                    AND NOT EXISTS(SELECT 1 FROM block_revisions WHERE block_id=NEW.block_id))".to_owned()
            } else if action == "UPDATE" && table == "blocks" {
                let mut stmt = tx.prepare("SELECT name FROM pragma_table_info(?1) ORDER BY cid")?;
                let rows = stmt.query_map([&table], |r| r.get::<_, String>(0))?;
                let columns = rows.collect::<std::result::Result<Vec<_>, _>>()?;
                let unchanged = columns.iter()
                    .filter(|col| !["content", "updated_at"].contains(&col.as_str()))
                    .map(|col| format!("NEW.{0} IS OLD.{0}", identifier(col)))
                    .collect::<Vec<_>>().join(" AND ");
                format!(" WHEN NOT ({unchanged} AND graphdesk_sync_text_v1(OLD.id, OLD.page_id, OLD.content, NEW.content) IS 1)")
            } else if action == "UPDATE" && table == "block_revisions" {
                " WHEN NOT (NEW.block_id IS OLD.block_id AND NEW.revision = OLD.revision + 1
                             AND graphdesk_sync_revision_v1(OLD.block_id) IS 1)".to_owned()
            } else {
                String::new()
            };
            tx.execute_batch(&format!(
                "CREATE TRIGGER {trigger} BEFORE {action} ON {name}{guard}
                 BEGIN SELECT RAISE(ABORT, 'mutation not enrolled in Sync'); END;"
            ))?;
        }
    }
    tx.commit()?;
    Ok(())
}

/// Only called on a dedicated, short-lived Graph connection which will be
/// dropped after its capture transaction. Never register on the general Graph
/// configure path; ordinary/older writers must fail closed instead.
pub(crate) fn authorize_text(conn: &Connection, event: &BlockTextMutation) -> Result<()> {
    event.validate()?;
    let (page, block, before, after) =
        (event.page.to_string(), event.block.to_string(), event.before.clone(), event.after.clone());
    let revision_block = block.clone();
    let flags = FunctionFlags::SQLITE_UTF8 | FunctionFlags::SQLITE_INNOCUOUS;
    conn.create_scalar_function("graphdesk_sync_text_v1", 4, flags, move |ctx| {
        let exact = ctx.get::<String>(0)? == block && ctx.get::<String>(1)? == page
            && ctx.get::<String>(2)? == before && ctx.get::<String>(3)? == after;
        Ok(i64::from(exact))
    })?;
    conn.create_scalar_function("graphdesk_sync_revision_v1", 1, flags, move |ctx| {
        Ok(i64::from(ctx.get::<String>(0)? == revision_block))
    })?;
    Ok(())
}

/// Dedicated create connection only. SQLite compiles the UPDATE arm of the
/// revision trigger's UPSERT even on a fresh insert. Never authorize that arm.
pub(crate) fn authorize_create(conn: &Connection, event: &CreatePageMutation) -> Result<()> {
    event.validate()?;
    let (title, key) = canonical_page_title(&event.title)?;
    let page = event.page.to_string();
    let block = event.block.to_string();
    let root_page = page.clone();
    let revision_block = block.clone();
    let content = event.content.clone();
    let time = event.created_at;
    let flags = FunctionFlags::SQLITE_UTF8 | FunctionFlags::SQLITE_INNOCUOUS;
    conn.create_scalar_function("graphdesk_sync_page_v1", 4, flags, move |ctx| {
        let exact = ctx.get::<String>(0)? == page && ctx.get::<String>(1)? == title
            && ctx.get::<String>(2)? == key && ctx.get::<i64>(3)? == time;
        Ok(i64::from(exact))
    })?;
    conn.create_scalar_function("graphdesk_sync_root_v1", 4, flags, move |ctx| {
        let exact = ctx.get::<String>(0)? == block && ctx.get::<String>(1)? == root_page
            && ctx.get::<String>(2)? == content && ctx.get::<i64>(3)? == time;
        Ok(i64::from(exact))
    })?;
    conn.create_scalar_function("graphdesk_sync_initial_v1", 1, flags, move |ctx| {
        Ok(i64::from(ctx.get::<String>(0)? == revision_block))
    })?;
    conn.create_scalar_function("graphdesk_sync_revision_v1", 1, flags, |_| Ok(0_i64))?;
    Ok(())
}
