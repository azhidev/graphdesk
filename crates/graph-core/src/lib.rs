//! Tauri-independent graph storage. Every Graph owns one SQLite connection.
mod migrations;
mod model;
mod editor;
mod references;
pub mod journal_dates;
mod search;
mod extensions;
pub mod habits;
pub mod time_tracking;
#[cfg(test)]
#[path = "../../../config/advanced.rs"]
mod advanced_config_tests;
pub mod demo;
pub use search::normalize_persian;
pub use extensions::{ExtensionDocument, ExtensionState};
pub mod recovery;
pub use references::{inline_title_tokens, InlineReference};
pub use journal_dates::{classify_journal_date_label, parse_journal_date_label, JournalDateLabel};
pub use editor::{Editor, EditAction, EditResult, DeletePreview, SubmittedNote, NoteState, SubtreePlacement};
pub use model::{Block, Page, PageTimestamps, SearchHit, TaskFilter, TaskHit, TaskPriority, TaskStatus};

use std::{fs::OpenOptions, path::Path, time::Duration};
use chrono::NaiveDate;
use rusqlite::{params, Connection, OpenFlags, OptionalExtension, TransactionBehavior};
use unicode_normalization::UnicodeNormalization;
use uuid::Uuid;

#[derive(Debug, thiserror::Error)]
pub enum Error {
    #[error("database: {0}")]
    Database(#[from] rusqlite::Error),
    #[error("filesystem: {0}")]
    Io(#[from] std::io::Error),
    #[error("migration: {0}")]
    Migration(String),
    #[error("This graph uses the incompatible legacy desktop schema 11 (substring search). Keep the original file and create a fresh graph for this client.")]
    LegacyDesktopSchema,
    #[error("invalid input: {0}")]
    Invalid(String),
    #[error("edit conflict: {0}")]
    Conflict(String),
    #[error("entity not found")]
    NotFound,
}
pub type Result<T> = std::result::Result<T, Error>;

pub(crate) struct CreatePageReport {
    pub page: Page,
    pub created: Vec<Page>,
}

pub(crate) struct PageTitleChange {
    pub page_id: Uuid,
    pub old_key: String,
    pub new_key: String,
    pub new_title: String,
}

pub(crate) struct RewrittenBlock {
    pub id: Uuid,
    pub content: String,
    pub updated_at: i64,
}

pub(crate) struct RenamePageReport {
    pub page: Page,
    pub renamed_pages: Vec<Page>,
    pub title_changes: Vec<PageTitleChange>,
    pub rewritten_blocks: Vec<RewrittenBlock>,
}

pub struct Graph { conn: Connection }

impl Graph {
    /// Inspect identity and exact supported migration history without migrations,
    /// writer transactions, or connection configuration. Used before remembered opens.
    pub fn inspect_identity(path: impl AsRef<Path>, current_only: bool) -> Result<Uuid> {
        let conn = Connection::open_with_flags(path, OpenFlags::SQLITE_OPEN_READ_ONLY)?;
        conn.busy_timeout(Duration::from_secs(5))?;
        let tx = conn.unchecked_transaction()?;
        let history = {
            let mut stmt = tx.prepare("SELECT version,name,source FROM schema_migrations ORDER BY version")?;
            let rows = stmt.query_map([], |r| Ok((r.get::<_, i64>(0)?, r.get::<_, String>(1)?, r.get::<_, String>(2)?)))?;
            rows.collect::<std::result::Result<Vec<_>, _>>()?
        };
        migrations::validate_history(&history)?;
        if history.len() < 4 || (current_only && history.len() != migrations::MIGRATIONS.len()) {
            return Err(Error::Migration("remembered graph has an unsupported schema".into()));
        }
        let id: String = tx.query_row("SELECT id FROM graph_identity WHERE singleton=1", [], |r| r.get(0))?;
        let id = parse_id(&id)?;
        tx.commit()?;
        Ok(id)
    }

    pub fn id(&self) -> Result<Uuid> {
        let id: String = self.conn.query_row("SELECT id FROM graph_identity WHERE singleton=1", [], |r| r.get(0))?;
        parse_id(&id)
    }

    pub fn text_revisions(&self, page: Uuid) -> Result<std::collections::BTreeMap<Uuid, i64>> {
        text_revisions(&self.conn, page)
    }

    pub fn text_outline(&self, page: Uuid) -> Result<(Vec<Block>, std::collections::BTreeMap<Uuid, i64>)> {
        let tx = self.conn.unchecked_transaction()?;
        let blocks = page_blocks(&tx, page)?;
        let revisions = text_revisions(&tx, page)?;
        tx.commit()?;
        Ok((blocks, revisions))
    }
    /// Atomically reserve a new database path; never overwrite an existing graph.
    pub fn create(path: impl AsRef<Path>) -> Result<Self> {
        let path = path.as_ref();
        OpenOptions::new().write(true).create_new(true).open(path)?;
        Self::open(path)
    }

    /// Open an existing database, applying pending migrations before returning.
    pub fn open(path: impl AsRef<Path>) -> Result<Self> {
        Self::open_file(path.as_ref(), None)
    }

    /// Guard remembered identity/history on the writable connection inside the
    /// migration transaction. Automatic reopen passes current_only to reject upgrades.
    pub fn open_expected(path: impl AsRef<Path>, expected: Uuid, current_only: bool) -> Result<Self> {
        Self::open_expected_at_least(path, expected, if current_only { migrations::MIGRATIONS.len() } else { 4 })
    }

    /// Open a recognized graph at or above a caller's upgrade floor. Validate
    /// the complete migration prefix and identity before applying any changes.
    pub fn open_expected_at_least(path: impl AsRef<Path>, expected: Uuid, minimum_version: usize) -> Result<Self> {
        Self::open_file(path.as_ref(), Some((expected, minimum_version)))
    }

    pub fn in_memory() -> Result<Self> { Self::configure(Connection::open_in_memory()?) }

    fn open_file(path: &Path, expected: Option<(Uuid, usize)>) -> Result<Self> {
        // Avoid opening a known incompatible graph for writing: even closing
        // a writer can checkpoint a legacy WAL. Do not rely on the preflight
        // to accept anything; the writer still checks history and identity.
        if matches!(Self::inspect_identity(path, false), Err(Error::LegacyDesktopSchema)) {
            return Err(Error::LegacyDesktopSchema);
        }
        Self::configure_expected(Connection::open_with_flags(path, OpenFlags::SQLITE_OPEN_READ_WRITE)?, expected)
    }

    fn configure(conn: Connection) -> Result<Self> { Self::configure_expected(conn, None) }

    fn configure_expected(mut conn: Connection, expected: Option<(Uuid, usize)>) -> Result<Self> {
        conn.busy_timeout(Duration::from_secs(5))?;
        conn.execute_batch("PRAGMA foreign_keys=ON; PRAGMA recursive_triggers=ON;")?;
        migrations::migrate_expected(&mut conn, expected)?;
        conn.execute_batch("PRAGMA journal_mode=WAL; PRAGMA synchronous=FULL;")?;
        Ok(Self { conn })
    }

    pub fn create_page(&mut self, title: &str) -> Result<Page> {
        Ok(self.create_page_report(title)?.page)
    }

    /// Materialize any missing page-path prefixes up to an existing page or a
    /// new target leaf. Repeated calls for a complete path are read-only.
    pub fn ensure_page_path(&mut self, title: &str) -> Result<Page> {
        Ok(self.ensure_page_path_report(title)?.page)
    }

    pub(crate) fn ensure_page_path_report(&mut self, title: &str) -> Result<CreatePageReport> {
        let (canonical, key) = canonical_page_title(title)?;
        let display_segments: Vec<String> = canonical.split('/').map(str::to_owned).collect();
        let segments = normalized_path_segments(&canonical);
        let target_path = segments.join("/");
        let pages = read_all_pages_with_keys(&self.conn)?;
        let complete = (1..=segments.len()).all(|depth| {
            let prefix_title = display_segments[..depth].join("/");
            let (_, prefix_key) = title_parts(&prefix_title).unwrap_or_default();
            matching_page_id(&pages, &prefix_key, &segments[..depth].join("/")).is_some()
        });
        if complete {
            let id = matching_page_id(&pages, &key, &target_path).expect("complete target path");
            let raw = pages.iter().find(|(page_id, _, _, _)| *page_id == id).expect("target page");
            return Ok(CreatePageReport {
                page: Page { id, title: raw.1.clone(), journal_date: raw.3.clone() },
                created: Vec::new(),
            });
        }
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let mut known = read_all_pages_with_keys(&tx)?;
        let mut created = Vec::new();
        for depth in 1..=segments.len() {
            let prefix_title = display_segments[..depth].join("/");
            let (_, prefix_key) = title_parts(&prefix_title)?;
            let prefix_path = segments[..depth].join("/");
            if matching_page_id(&known, &prefix_key, &prefix_path).is_some() { continue; }
            let id = Uuid::new_v4();
            tx.execute("INSERT INTO pages(id, title, title_key) VALUES (?1, ?2, ?3)",
                params![id.to_string(), prefix_title, prefix_key])?;
            created.push(Page { id, title: prefix_title.clone(), journal_date: None });
            known.push((id, prefix_title, prefix_key, None));
        }
        if !created.is_empty() { references::resolve(&tx)?; }
        let id = matching_page_id(&known, &key, &target_path).expect("ensured target path");
        let raw = known.iter().find(|(page_id, _, _, _)| *page_id == id).expect("target page");
        let page = Page { id, title: raw.1.clone(), journal_date: raw.3.clone() };
        tx.commit()?;
        Ok(CreatePageReport { page, created })
    }

    pub(crate) fn create_page_report(&mut self, title: &str) -> Result<CreatePageReport> {
        let (title, key) = canonical_page_title(title)?;
        let display_segments: Vec<String> = title.split('/')
            .map(|segment| segment.trim().nfc().collect::<String>()).collect();
        let segments = normalized_path_segments(&title);
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let pages = read_all_pages(&tx)?;
        if pages.iter().any(|(_, title, _)| {
            let (_, stored_key) = title_parts(title).unwrap_or_default();
            stored_key == key || normalized_path_key(title) == segments.join("/")
        }) {
            return Err(Error::Conflict("a page with this title already exists".into()));
        }
        let mut created = Vec::new();
        for depth in 1..display_segments.len() {
            let prefix = segments[..depth].join("/");
            if pages.iter().any(|(_, title, _)| normalized_path_key(title) == prefix) { continue; }
            let prefix_title = display_segments[..depth].join("/");
            let (_, prefix_key) = title_parts(&prefix_title)?;
            let page_id = Uuid::new_v4();
            tx.execute("INSERT INTO pages(id, title, title_key) VALUES (?1, ?2, ?3)",
                params![page_id.to_string(), prefix_title, prefix_key])?;
            created.push(Page { id: page_id, title: prefix_title, journal_date: None });
        }
        let id = Uuid::new_v4();
        tx.execute("INSERT INTO pages(id, title, title_key) VALUES (?1, ?2, ?3)",
            params![id.to_string(), title, key])?;
        references::resolve(&tx)?;
        tx.commit()?;
        let page = Page { id, title, journal_date: None };
        created.push(page.clone());
        Ok(CreatePageReport { page, created })
    }

    pub fn rename_page(&mut self, id: Uuid, title: &str) -> Result<()> {
        self.rename_page_report(id, title).map(|_| ())
    }

    pub(crate) fn rename_page_report(&mut self, id: Uuid, title: &str) -> Result<RenamePageReport> {
        let (new_title, _) = canonical_page_title(title)?;
        let new_segments: Vec<String> = new_title.split('/')
            .map(|segment| segment.trim().nfc().collect::<String>()).collect();
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let pages = read_all_pages(&tx)?;
        let target = pages.iter().find(|(page_id, _, _)| *page_id == id)
            .ok_or(Error::NotFound)?;
        let old_title = &target.1;
        let old_segments = normalized_path_segments(old_title);
        let old_len = old_segments.len();
        if old_segments.is_empty() || old_len == 0 {
            return Err(Error::Invalid("page title cannot be empty".into()));
        }
        let affected: Vec<(Uuid, String, String, Option<String>)> = pages.iter().filter_map(|(page_id, title, date)| {
            let segments = normalized_path_segments(title);
            if segments.len() >= old_len && segments[..old_len] == old_segments[..] {
                let raw_segments: Vec<String> = title.split('/')
                    .map(|segment| segment.trim().nfc().collect::<String>()).collect();
                let suffix = raw_segments.get(old_len..).unwrap_or(&[]);
                let mut candidate = new_segments.clone();
                candidate.extend(suffix.iter().cloned());
                let candidate_title = candidate.join("/");
                Some((*page_id, title.clone(), candidate_title, date.clone()))
            } else { None }
        }).collect();
        if !affected.iter().any(|(page_id, _, _, _)| *page_id == id) {
            return Err(Error::Invalid("page rename target missing".into()));
        }
        if affected.iter().all(|(_, old, candidate, _)| old == candidate) {
            tx.commit()?;
            return Ok(RenamePageReport {
                page: Page { id: target.0, title: target.1.clone(), journal_date: target.2.clone() },
                renamed_pages: Vec::new(),
                title_changes: Vec::new(),
                rewritten_blocks: Vec::new(),
            });
        }
        // Validate collisions and reserved journal identities before parking or mutation.
        let affected_ids: std::collections::HashSet<Uuid> = affected.iter().map(|(page_id, _, _, _)| *page_id).collect();
        let mut candidate_keys = std::collections::HashSet::new();
        let mut candidate_paths = std::collections::HashSet::new();
        for (page_id, _, candidate_title, _) in &affected {
            let (_, candidate_key) = title_parts(candidate_title)?;
            let candidate_path = normalized_path_key(candidate_title);
            if !candidate_keys.insert(candidate_key.clone()) || !candidate_paths.insert(candidate_path.clone()) {
                return Err(Error::Conflict("page rename would produce duplicate titles".into()));
            }
            if pages.iter().any(|(other_id, other_title, _)| !affected_ids.contains(other_id) && {
                let (_, other_key) = title_parts(other_title).unwrap_or_default();
                other_key == candidate_key || normalized_path_key(other_title) == candidate_path
            }) {
                return Err(Error::Conflict("a page with this title already exists".into()));
            }
            let journal_clash: Option<String> = if crate::validate_journal_date(candidate_title).is_ok() {
                tx.query_row("SELECT page_id FROM journals WHERE date=?1", [candidate_title.as_str()], |r| r.get(0)).optional()?
            } else { None };
            if journal_clash.as_deref().is_some_and(|journal_page| journal_page != page_id.to_string()) {
                return Err(Error::Conflict("this title is reserved by a journal day".into()));
            }
        }
        // Park title keys first so swaps (including case/normalization changes) cannot collide.
        for (page_id, _, _, _) in &affected {
            tx.execute("UPDATE pages SET title_key=?2 WHERE id=?1",
                params![page_id.to_string(), format!("\u{1f}rename:{}:{page_id}", Uuid::new_v4())])?;
        }
        let mut renamed_pages = Vec::new();
        for (page_id, _, candidate_title, journal_date) in &affected {
            let (_, candidate_key) = title_parts(candidate_title)?;
            tx.execute("UPDATE pages SET title=?2, title_key=?3, updated_at=unixepoch() WHERE id=?1",
                params![page_id.to_string(), candidate_title, candidate_key])?;
            renamed_pages.push(Page { id: *page_id, title: candidate_title.clone(), journal_date: journal_date.clone() });
        }
        let mut replacements = std::collections::HashMap::new();
        let mut title_changes = Vec::new();
        for (page_id, old_title, new_title, _) in &affected {
            let (_, old_key) = title_parts(old_title)?;
            let (_, new_key) = title_parts(new_title)?;
            replacements.insert(old_key.clone(), new_title.clone());
            title_changes.push(PageTitleChange {
                page_id: *page_id,
                old_key,
                new_key,
                new_title: new_title.clone(),
            });
        }
        let mut rewritten_blocks = Vec::new();
        let blocks: Vec<(String, String, String)> = {
            let mut stmt = tx.prepare("SELECT id,page_id,content FROM blocks ORDER BY id")?;
            let rows = stmt.query_map([], |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)))?;
            rows.collect::<std::result::Result<_, _>>()?
        };
        for (block_id, _page_id, content) in blocks {
            let Some(output) = references::rewrite_inline_titles(&content, &replacements) else { continue; };
            let parsed_id = parse_id(&block_id)?;
            // Build explicit saved bindings because a new title key may equal
            // another affected page's old key (e.g. renaming into a descendant).
            let previous = references::bindings(&tx, parsed_id)?;
            let mut saved_map: std::collections::HashMap<String, Option<String>> = previous.into_iter()
                .filter(|(key, _, _)| !replacements.contains_key(key))
                .map(|(key, _, target)| (key, target))
                .collect();
            for change in &title_changes {
                saved_map.insert(change.new_key.clone(), Some(change.page_id.to_string()));
            }
            let saved: Vec<(String, String, Option<String>)> = saved_map.into_iter()
                .map(|(key, target)| (key, String::new(), target))
                .collect();
            tx.execute("UPDATE blocks SET content=?2, updated_at=unixepoch() WHERE id=?1",
                params![&block_id, &output])?;
            let updated_at: i64 = tx.query_row("SELECT updated_at FROM blocks WHERE id=?1",
                [&block_id], |r| r.get(0))?;
            references::sync(&tx, parsed_id, &output, Some(&saved))?;
            rewritten_blocks.push(RewrittenBlock { id: parsed_id, content: output, updated_at });
        }
        references::resolve(&tx)?;
        tx.commit()?;
        let page = renamed_pages.iter().find(|page| page.id == id).cloned().ok_or(Error::NotFound)?;
        Ok(RenamePageReport { page, renamed_pages, title_changes, rewritten_blocks })
    }

    /// Store complete pages strictly below `id` in the slash-separated path tree.
    pub fn page_descendants(&self, id: Uuid) -> Result<Vec<Page>> {
        let page = lookup_page(&self.conn, id)?.ok_or(Error::NotFound)?;
        let base = normalized_path_segments(&page.title);
        let pages = self.pages()?;
        Ok(pages.into_iter().filter(|other| {
            if other.id == page.id { return false; }
            let segments = normalized_path_segments(&other.title);
            segments.len() > base.len() && segments[..base.len()] == base[..]
        }).collect())
    }

    pub fn page_by_id(&self, id: Uuid) -> Result<Option<Page>> {
        lookup_page(&self.conn, id)
    }

    pub fn pages(&self) -> Result<Vec<Page>> {
        let mut stmt = self.conn.prepare("SELECT p.id,p.title,j.date FROM pages p
            LEFT JOIN journals j ON j.page_id=p.id ORDER BY p.title_key,p.id")?;
        let rows = stmt.query_map([], read_page)?;
        rows.map(|r| decode_page(r?)).collect()
    }

    /// Existing second-resolution write timestamps keyed by page identity.
    /// Reads no more metadata than the stored columns; callers must not invent
    /// missing or finer-grained values.
    pub fn page_timestamps(&self) -> Result<std::collections::HashMap<Uuid, PageTimestamps>> {
        let mut stmt = self.conn.prepare("SELECT id,created_at,updated_at FROM pages")?;
        let rows = stmt.query_map([], |r| Ok((
            r.get::<_, String>(0)?, r.get::<_, i64>(1)?, r.get::<_, i64>(2)?,
        )))?;
        rows.map(|row| {
            let (id, created_at, updated_at) = row?;
            Ok((parse_id(&id)?, PageTimestamps { created_at, updated_at }))
        }).collect()
    }

    pub fn delete_page(&mut self, id: Uuid) -> Result<()> {
        changed(self.conn.execute("DELETE FROM pages WHERE id=?1", [id.to_string()])?)
    }

    pub fn create_journal(&mut self, date: &str) -> Result<Page> {
        validate_journal_date(date)?;
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let page = if let Some(page) = lookup_journal(&tx, date)? {
            page
        } else {
            insert_journal_page(&tx, date)?
        };
        references::resolve(&tx)?;
        tx.commit()?;
        Ok(page)
    }

    /// Find by journal identity, not title. Never creates pages or resolves links.
    pub fn lookup_journal(&self, date: &str) -> Result<Option<Page>> {
        validate_journal_date(date)?;
        lookup_journal(&self.conn, date)
    }

    /// Newest saved journal pages strictly before the cursor, with no writes.
    pub fn previous_journals(&self, before: &str, limit: u32) -> Result<Vec<Page>> {
        validate_journal_date(before)?;
        let mut stmt = self.conn.prepare("SELECT p.id,p.title,j.date FROM journals j
            JOIN pages p ON p.id=j.page_id WHERE j.date<?1
            AND EXISTS (SELECT 1 FROM blocks b WHERE b.page_id=p.id AND (trim(b.content)<>'' OR b.task_status IS NOT NULL))
            ORDER BY j.date DESC LIMIT ?2")?;
        let rows = stmt.query_map(params![before, limit], read_page)?;
        rows.map(|row| decode_page(row?)).collect()
    }

    pub fn create_block(&mut self, page: Uuid, parent: Option<Uuid>, content: &str) -> Result<Block> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        finish_disabled_daily_template(&tx, page)?;
        let position: i64 = tx.query_row(
            "SELECT coalesce(max(position)+1, 0) FROM blocks WHERE page_id=?1 AND parent_id IS ?2",
            params![page.to_string(), parent.map(|p| p.to_string())], |r| r.get(0))?;
        let id = Uuid::new_v4();
        tx.execute("INSERT INTO blocks(id,page_id,parent_id,position,content) VALUES (?1,?2,?3,?4,?5)",
            params![id.to_string(), page.to_string(), parent.map(|p| p.to_string()), position, content])?;
        references::sync(&tx, id, content, None)?;
        tx.commit()?;
        Ok(Block { id, page_id: page, parent_id: parent, position, content: content.into(), task_status: None })
    }

    /// Direct children, always in stable sibling order. Missing pages/parents yield an empty list.
    pub fn children(&self, page: Uuid, parent: Option<Uuid>) -> Result<Vec<Block>> {
        let mut stmt = self.conn.prepare(
            "SELECT id,page_id,parent_id,position,content,task_status FROM blocks
             WHERE page_id=?1 AND parent_id IS ?2 ORDER BY position, id")?;
        let rows = stmt.query_map(params![page.to_string(), parent.map(|p| p.to_string())], read_block)?;
        rows.map(|r| decode_block(r?)).collect()
    }

    /// All blocks in stable parent/sibling order (not a flattened outline traversal).
    /// Unlike `children`, a missing page is an error.
    pub fn page_blocks(&self, page_id: Uuid) -> Result<Vec<Block>> {
        page_blocks(&self.conn, page_id)
    }

    pub fn block_has_children(&self, id: Uuid) -> Result<bool> {
        Ok(self.conn.query_row("SELECT EXISTS(SELECT 1 FROM blocks WHERE parent_id=?1)",
            [id.to_string()], |r| r.get(0))?)
    }

    /// Strict descendants of one block in depth-first outline order.
    pub fn block_descendants(&self, id: Uuid) -> Result<Vec<Block>> {
        let source = self.conn.query_row(
            "SELECT id,page_id,parent_id,position,content,task_status FROM blocks WHERE id=?1",
            [id.to_string()], read_block).optional()?.map(decode_block).transpose()?
            .ok_or(Error::NotFound)?;
        let blocks = page_blocks(&self.conn, source.page_id)?;
        let mut children: std::collections::HashMap<Uuid, Vec<&Block>> = std::collections::HashMap::new();
        for block in &blocks {
            if let Some(parent) = block.parent_id { children.entry(parent).or_default().push(block); }
        }
        for group in children.values_mut() {
            group.sort_by_key(|block| (block.position, block.id));
        }
        let mut result = Vec::new();
        let mut stack: Vec<Uuid> = children.get(&id).into_iter().flatten()
            .rev().map(|block| block.id).collect();
        let mut seen = std::collections::HashSet::new();
        while let Some(current) = stack.pop() {
            if !seen.insert(current) { return Err(Error::Invalid("cyclic outline".into())); }
            if let Some(block) = blocks.iter().find(|block| block.id == current) {
                result.push(block.clone());
            }
            stack.extend(children.get(&current).into_iter().flatten()
                .rev().map(|block| block.id));
        }
        Ok(result)
    }

    pub fn update_block(&mut self, id: Uuid, content: &str) -> Result<()> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        changed(tx.execute("UPDATE blocks SET content=?2,updated_at=unixepoch() WHERE id=?1",
            params![id.to_string(), content])?)?;
        references::sync(&tx, id, content, None)?;
        tx.commit()?;
        Ok(())
    }

    /// Move within a page. Index is zero-based in destination siblings AFTER removal.
    /// The complete reorder is atomic; descendants keep their identities and parent links.
    pub fn move_block(&mut self, id: Uuid, parent: Option<Uuid>, index: usize) -> Result<()> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        move_block(&tx, id, parent, index)?;
        tx.commit()?;
        Ok(())
    }

    /// Delete a subtree, including its properties and outgoing references.
    pub fn delete_block(&mut self, id: Uuid) -> Result<()> {
        changed(self.conn.execute("DELETE FROM blocks WHERE id=?1", [id.to_string()])?)
    }

    pub fn set_task_status(&mut self, id: Uuid, status: Option<TaskStatus>) -> Result<()> {
        changed(self.conn.execute("UPDATE blocks SET task_status=?2,updated_at=unixepoch() WHERE id=?1",
            params![id.to_string(), status.map(TaskStatus::as_str)])?)
    }

    /// Cross-page task query, including journals and nested blocks. Each read returns
    /// at most 100 rows; offsets refer to the current, deterministic result order.
    pub fn tasks(&self, status: TaskFilter, page: Option<Uuid>, limit: usize, offset: usize) -> Result<Vec<TaskHit>> {
        let offset = i64::try_from(offset).map_err(|_| Error::Invalid("task offset is too large".into()))?;
        let (first, second) = status.statuses();
        let mut stmt = self.conn.prepare(TASKS_SQL)?;
        let rows = stmt.query_map(params![first, second, page.map(|p| p.to_string()), limit.min(100) as i64, offset],
            |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?, r.get(2)?, r.get(3)?, r.get(4)?)))?;
        rows.map(|r| {
            let (id, page_id, page_title, content, task_status) = r?;
            Ok(TaskHit { id: parse_id(&id)?, page_id: parse_id(&page_id)?, page_title, content, task_status })
        }).collect()
    }

    pub fn add_reference(&mut self, source: Uuid, target: Uuid) -> Result<()> {
        self.conn.execute("INSERT INTO page_references(source_block_id,target_page_id) VALUES (?1,?2) ON CONFLICT DO NOTHING",
            params![source.to_string(), target.to_string()])?;
        Ok(())
    }

    pub fn remove_reference(&mut self, source: Uuid, target: Uuid) -> Result<()> {
        self.conn.execute("DELETE FROM page_references WHERE source_block_id=?1 AND target_page_id=?2",
            params![source.to_string(), target.to_string()])?;
        Ok(())
    }

    pub fn backlinks(&self, target: Uuid) -> Result<Vec<Uuid>> {
        let mut stmt = self.conn.prepare("SELECT source_block_id FROM page_references WHERE target_page_id=?1 ORDER BY source_block_id")?;
        let rows = stmt.query_map([target.to_string()], |r| r.get::<_, String>(0))?;
        rows.map(|r| parse_id(&r?)).collect()
    }

    pub fn set_page_property(&mut self, id: Uuid, key: &str, value: &serde_json::Value) -> Result<()> {
        self.conn.execute("INSERT INTO page_properties(page_id,key,value_json) VALUES (?1,?2,?3)
            ON CONFLICT(page_id,key) DO UPDATE SET value_json=excluded.value_json", params![id.to_string(), key, value.to_string()])?;
        Ok(())
    }

    pub fn task_priorities(&self, page: Uuid) -> Result<std::collections::HashMap<Uuid, TaskPriority>> {
        let mut query = self.conn.prepare(
            "SELECT b.id,p.value_json FROM blocks b JOIN block_properties p ON p.block_id=b.id
             WHERE b.page_id=?1 AND b.task_status IS NOT NULL AND p.key='priority'",
        )?;
        let mut rows = query.query([page.to_string()])?;
        let mut priorities = std::collections::HashMap::new();
        while let Some(row) = rows.next()? {
            let value: String = row.get(1)?;
            if let Ok(priority) = serde_json::from_str(&value) {
                priorities.insert(parse_id(&row.get::<_, String>(0)?)?, priority);
            }
        }
        Ok(priorities)
    }

    pub fn set_block_property(&mut self, id: Uuid, key: &str, value: &serde_json::Value) -> Result<()> {
        self.conn.execute("INSERT INTO block_properties(block_id,key,value_json) VALUES (?1,?2,?3)
            ON CONFLICT(block_id,key) DO UPDATE SET value_json=excluded.value_json", params![id.to_string(), key, value.to_string()])?;
        Ok(())
    }

    /// Literal token/phrase search, not raw FTS syntax. Results capped at 100 per kind.
    pub fn search(&self, text: &str) -> Result<Vec<SearchHit>> {
        if text.trim().is_empty() { return Ok(Vec::new()); }
        let query = format!("\"{}\"", text.replace('"', "\"\""));
        let mut hits = Vec::new();
        for (sql, kind) in [
            ("SELECT p.id,p.id,p.title FROM pages_fts JOIN pages p ON p.rowid=pages_fts.rowid WHERE pages_fts MATCH ?1 ORDER BY rank LIMIT 100", "page"),
            ("SELECT b.id,b.page_id,b.content FROM blocks_fts JOIN blocks b ON b.rowid=blocks_fts.rowid WHERE blocks_fts MATCH ?1 ORDER BY rank LIMIT 100", "block"),
        ] {
            let mut stmt = self.conn.prepare(sql)?;
            let rows = stmt.query_map([&query], |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?, r.get::<_, String>(2)?)))?;
            for row in rows {
                let (id, page_id, text) = row?;
                hits.push(SearchHit { id: parse_id(&id)?, page_id: parse_id(&page_id)?, kind: kind.into(), text });
            }
        }
        Ok(hits)
    }
}

const TASKS_SQL: &str = "SELECT b.id,b.page_id,p.title,b.content,b.task_status FROM blocks b
    JOIN pages p ON p.id=b.page_id WHERE b.task_status IN (?1,?2) AND (?3 IS NULL OR b.page_id=?3)
    ORDER BY p.title_key,p.id,b.id LIMIT ?4 OFFSET ?5";

pub fn validate_journal_date(date: &str) -> Result<()> {
    if date.len() != 10 { return Err(Error::Invalid("expected canonical ISO date YYYY-MM-DD".into())); }
    let parsed = NaiveDate::parse_from_str(date, "%Y-%m-%d")
        .map_err(|_| Error::Invalid("expected valid ISO Gregorian date YYYY-MM-DD".into()))?;
    if parsed.format("%Y-%m-%d").to_string() != date {
        return Err(Error::Invalid("expected canonical ISO date".into()));
    }
    Ok(())
}

type RawPage = (String, String, Option<String>);
fn read_page(r: &rusqlite::Row<'_>) -> rusqlite::Result<RawPage> {
    Ok((r.get(0)?, r.get(1)?, r.get(2)?))
}
fn decode_page(raw: RawPage) -> Result<Page> {
    Ok(Page { id: parse_id(&raw.0)?, title: raw.1, journal_date: raw.2 })
}
fn lookup_page(conn: &Connection, id: Uuid) -> Result<Option<Page>> {
    conn.query_row("SELECT p.id,p.title,j.date FROM pages p LEFT JOIN journals j ON j.page_id=p.id WHERE p.id=?1",
        [id.to_string()], read_page).optional()?.map(decode_page).transpose()
}
// Only called for a validated, absent journal under the caller's immediate transaction.
// An ordinary page with the same title is not silently converted.
/// First deliberate block insertion in a journal. The feature is disabled in this
/// candidate: record a terminal skip, never create seed content. Call only in the
/// same immediate transaction as the user write, not ensure, lookup or replay.
fn finish_disabled_daily_template(tx: &rusqlite::Transaction<'_>, page: Uuid) -> Result<()> {
    tx.execute("INSERT INTO journal_template_state(date,outcome)
        SELECT date,'skipped' FROM journals WHERE page_id=?1
        ON CONFLICT(date) DO NOTHING", [page.to_string()])?;
    Ok(())
}

fn insert_journal_page(tx: &rusqlite::Transaction<'_>, date: &str) -> Result<Page> {
    let id = Uuid::new_v4();
    tx.execute("INSERT INTO pages(id, title, title_key) VALUES (?1, ?2, ?2)", params![id.to_string(), date])?;
    tx.execute("INSERT INTO journals(page_id, date) VALUES (?1, ?2)", params![id.to_string(), date])?;
    Ok(Page { id, title: date.into(), journal_date: Some(date.into()) })
}

fn lookup_journal(conn: &Connection, date: &str) -> Result<Option<Page>> {
    conn.query_row("SELECT p.id,p.title,j.date FROM journals j JOIN pages p ON p.id=j.page_id WHERE j.date=?1",
        [date], read_page).optional()?.map(decode_page).transpose()
}

fn text_revisions(conn: &Connection, page: Uuid) -> Result<std::collections::BTreeMap<Uuid, i64>> {
    let mut stmt = conn.prepare("SELECT b.id,r.revision FROM blocks b JOIN block_revisions r ON b.id=r.block_id WHERE b.page_id=?1")?;
    let rows = stmt.query_map([page.to_string()], |r| Ok((r.get::<_, String>(0)?, r.get::<_, i64>(1)?)))?;
    rows.map(|r| { let (id, version) = r?; Ok((parse_id(&id)?, version)) }).collect()
}

// Shared transaction-compatible move primitive. Callers own the transaction.
fn move_block(tx: &Connection, id: Uuid, parent: Option<Uuid>, index: usize) -> Result<()> {
    let (page, old_parent): (String, Option<String>) = tx.query_row(
        "SELECT page_id,parent_id FROM blocks WHERE id=?1", [id.to_string()],
        |r| Ok((r.get(0)?, r.get(1)?))).optional()?.ok_or(Error::NotFound)?;
    let parent = parent.map(|p| p.to_string());
    if let Some(ref parent_id) = parent {
        let parent_page: String = tx.query_row("SELECT page_id FROM blocks WHERE id=?1", [parent_id], |r| r.get(0))
            .optional()?.ok_or(Error::NotFound)?;
        if parent_page != page { return Err(Error::Invalid("cross-page block moves are not supported".into())); }
    }
    let id = id.to_string();
    let mut source = sibling_ids(tx, &page, old_parent.as_deref())?;
    source.retain(|b| b != &id);
    let same = parent == old_parent;
    let mut destination = if same { source.clone() } else { sibling_ids(tx, &page, parent.as_deref())? };
    if index > destination.len() { return Err(Error::Invalid("destination index out of bounds".into())); }
    destination.insert(index, id.clone());
    // Park the moved block separately, then both groups at unique negative positions.
    // Only nonnegative, compact positions are committed by this operation.
    tx.execute("UPDATE blocks SET position=?2 WHERE id=?1", params![id, i64::MIN])?;
    park(tx, &source)?;
    if !same {
        let other: Vec<_> = destination.iter().filter(|b| *b != &id).cloned().collect();
        park(tx, &other)?;
    }
    tx.execute("UPDATE blocks SET parent_id=?2,updated_at=unixepoch() WHERE id=?1", params![id, parent])?;
    if !same { order(tx, &source)?; }
    order(tx, &destination)?;
    Ok(())
}

fn require_page(conn: &Connection, page: Uuid) -> Result<()> {
    conn.query_row("SELECT 1 FROM pages WHERE id=?1", [page.to_string()], |_| Ok(()))
        .optional()?.ok_or(Error::NotFound)
}

fn page_blocks(conn: &Connection, page: Uuid) -> Result<Vec<Block>> {
    require_page(conn, page)?;
    let mut stmt = conn.prepare("SELECT id,page_id,parent_id,position,content,task_status FROM blocks
        WHERE page_id=?1 ORDER BY parent_id,position,id")?;
    let rows = stmt.query_map([page.to_string()], read_block)?;
    rows.map(|r| decode_block(r?)).collect()
}

fn title_parts(title: &str) -> Result<(String, String)> {
    let title: String = title.trim().nfc().collect();
    if title.is_empty() { return Err(Error::Invalid("page title cannot be empty".into())); }
    let key: String = title.to_lowercase().nfc().collect();
    Ok((title, key))
}

/// Canonical slash-separated page paths for newly created and renamed pages.
/// Each segment is trimmed/NFC-normalized; empty segments and reference-breaking
/// characters are rejected. Existing legacy titles are not rewritten on open.
pub(crate) fn canonical_page_title(title: &str) -> Result<(String, String)> {
    let segments: Vec<String> = title.split('/').map(|segment| {
        let segment: String = segment.trim().nfc().collect();
        if segment.is_empty() {
            return Err(Error::Invalid("page path segments cannot be empty".into()));
        }
        if segment.contains(['[', ']', '\r', '\n']) {
            return Err(Error::Invalid("page title contains characters that cannot be linked".into()));
        }
        Ok(segment)
    }).collect::<Result<_>>()?;
    let title = segments.join("/");
    let key: String = title.to_lowercase().nfc().collect();
    Ok((title, key))
}

/// Display segments without case folding, used when rewriting a subtree.
pub(crate) fn normalized_path_segments(title: &str) -> Vec<String> {
    title.split('/').map(|segment| {
        let segment: String = segment.trim().nfc().collect();
        segment.to_lowercase().nfc().collect()
    }).collect()
}

pub(crate) fn normalized_path_key(title: &str) -> String {
    normalized_path_segments(title).join("/")
}

fn read_all_pages_with_keys(conn: &Connection) -> Result<Vec<(Uuid, String, String, Option<String>)>> {
    let mut stmt = conn.prepare("SELECT p.id,p.title,p.title_key,j.date FROM pages p
        LEFT JOIN journals j ON j.page_id=p.id ORDER BY p.title_key,p.id")?;
    let rows = stmt.query_map([], |r| Ok((
        r.get::<_, String>(0)?, r.get::<_, String>(1)?, r.get::<_, String>(2)?, r.get::<_, Option<String>>(3)?,
    )))?;
    rows.map(|r| {
        let (id, title, key, date) = r?;
        Ok((parse_id(&id)?, title, key, date))
    }).collect()
}

fn matching_page_id(
    pages: &[(Uuid, String, String, Option<String>)], stored_key: &str, path_key: &str,
) -> Option<Uuid> {
    pages.iter().find(|(_, _, key, _)| key == stored_key).map(|(id, _, _, _)| *id)
        .or_else(|| pages.iter().find(|(_, title, _, _)| normalized_path_key(title) == path_key)
            .map(|(id, _, _, _)| *id))
}

fn read_all_pages(conn: &Connection) -> Result<Vec<(Uuid, String, Option<String>)>> {
    let mut stmt = conn.prepare("SELECT p.id,p.title,j.date FROM pages p
        LEFT JOIN journals j ON j.page_id=p.id ORDER BY p.title_key,p.id")?;
    let rows = stmt.query_map([], read_page)?;
    rows.map(|r| {
        let raw = r?;
        let id = parse_id(&raw.0)?;
        Ok((id, raw.1, raw.2))
    }).collect()
}
fn parse_id(id: &str) -> Result<Uuid> {
    Uuid::parse_str(id).map_err(|_| Error::Invalid("invalid stored UUID".into()))
}
fn changed(count: usize) -> Result<()> { if count == 0 { Err(Error::NotFound) } else { Ok(()) } }
type RawBlock = (String, String, Option<String>, i64, String, Option<String>);
fn read_block(r: &rusqlite::Row<'_>) -> rusqlite::Result<RawBlock> {
    Ok((r.get(0)?, r.get(1)?, r.get(2)?, r.get(3)?, r.get(4)?, r.get(5)?))
}
fn decode_block(raw: RawBlock) -> Result<Block> {
    Ok(Block { id: parse_id(&raw.0)?, page_id: parse_id(&raw.1)?, parent_id: raw.2.as_deref().map(parse_id).transpose()?,
        position: raw.3, content: raw.4, task_status: raw.5 })
}
fn sibling_ids(conn: &Connection, page: &str, parent: Option<&str>) -> Result<Vec<String>> {
    let mut stmt = conn.prepare("SELECT id FROM blocks WHERE page_id=?1 AND parent_id IS ?2 ORDER BY position")?;
    let rows = stmt.query_map(params![page, parent], |r| r.get(0))?;
    Ok(rows.collect::<std::result::Result<Vec<_>, _>>()?)
}
fn park(conn: &Connection, ids: &[String]) -> Result<()> {
    for (i, id) in ids.iter().enumerate() {
        conn.execute("UPDATE blocks SET position=?2 WHERE id=?1", params![id, -(i as i64)-1])?;
    }
    Ok(())
}
fn order(conn: &Connection, ids: &[String]) -> Result<()> {
    for (i, id) in ids.iter().enumerate() {
        conn.execute("UPDATE blocks SET position=?2 WHERE id=?1", params![id, i as i64])?;
    }
    Ok(())
}

#[cfg(test)]
mod tests;
#[cfg(test)]
mod journal_template_tests;

#[cfg(test)]
mod remembered_identity_tests {
    use super::*;

    fn old_graph(path: &Path, id: Uuid) {
        let conn = Connection::open(path).unwrap();
        conn.execute_batch("CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,applied_at INTEGER NOT NULL DEFAULT (unixepoch())) STRICT;").unwrap();
        for (index, (name, source)) in migrations::MIGRATIONS.iter().take(4).enumerate() {
            conn.execute_batch(source).unwrap();
            conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)", params![index as i64 + 1, name, source]).unwrap();
        }
        conn.execute("INSERT INTO graph_identity VALUES(1,?1)", [id.to_string()]).unwrap();
    }

    #[test]
    fn identity_preflight_is_readonly_and_manual_upgrade_preserves_uuid() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("old.db");
        let id = Uuid::new_v4();
        old_graph(&path, id);
        let before = std::fs::read(&path).unwrap();
        assert_eq!(Graph::inspect_identity(&path, false).unwrap(), id);
        assert!(Graph::inspect_identity(&path, true).is_err());
        assert!(Graph::open_expected(&path, id, true).is_err());
        assert!(Graph::open_expected(&path, Uuid::new_v4(), false).is_err());
        assert_eq!(std::fs::read(&path).unwrap(), before);
        assert_eq!(std::fs::read_dir(dir.path()).unwrap().count(), 1);
        drop(Graph::open_expected(&path, id, false).unwrap());
        assert_eq!(Graph::inspect_identity(&path, true).unwrap(), id);
        assert_eq!(Graph::open_expected(&path, id, true).unwrap().id().unwrap(), id);
    }

    #[test]
    fn automatic_writable_guard_rejects_older_same_uuid_swap_before_migration() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("remembered.db");
        let id = Graph::create(&path).unwrap().id().unwrap();
        assert_eq!(Graph::inspect_identity(&path, true).unwrap(), id);
        let old = dir.path().join("older-copy.db");
        old_graph(&old, id);
        let before = std::fs::read(&old).unwrap();
        std::fs::rename(&old, &path).unwrap();
        assert!(Graph::open_expected(&path, id, true).is_err());
        assert_eq!(std::fs::read(&path).unwrap(), before);
        let conn = Connection::open_with_flags(&path, OpenFlags::SQLITE_OPEN_READ_ONLY).unwrap();
        assert_eq!(conn.query_row("SELECT max(version) FROM schema_migrations", [], |r| r.get::<_, i64>(0)).unwrap(), 4);
    }

    #[test]
    fn unsupported_history_identity_corruption_and_missing_paths_fail_closed() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("graph.db");
        let id = Graph::create(&path).unwrap().id().unwrap();
        let conn = Connection::open(&path).unwrap();
        for mutation in ["UPDATE schema_migrations SET source='drift' WHERE version=5",
            "DELETE FROM schema_migrations WHERE version=3",
            "INSERT INTO schema_migrations(version,name,source) VALUES(99,'future','unknown')"] {
            conn.execute_batch("BEGIN").unwrap();
            conn.execute_batch(mutation).unwrap();
            conn.execute_batch("COMMIT").unwrap();
            let before = std::fs::read(&path).unwrap();
            assert!(Graph::inspect_identity(&path, true).is_err());
            assert!(Graph::inspect_identity(&path, false).is_err());
            assert!(Graph::open_expected(&path, id, true).is_err());
            assert_eq!(std::fs::read(&path).unwrap(), before);
            // Restore only disposable migration history for the next case.
            conn.execute("DELETE FROM schema_migrations", []).unwrap();
            for (n, (name, source)) in migrations::MIGRATIONS.iter().enumerate() {
                conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)", params![n as i64 + 1,name,source]).unwrap();
            }
        }
        // Satisfy the SQL length constraint while exercising UUID parsing.
        conn.execute("UPDATE graph_identity SET id=?1", ["x".repeat(36)]).unwrap();
        assert!(Graph::inspect_identity(&path, true).is_err());
        assert!(Graph::open_expected(&path, id, true).is_err());
        let missing = dir.path().join("missing.db");
        assert!(Graph::inspect_identity(&missing, true).is_err());
        assert!(!missing.exists());
        let corrupt = dir.path().join("corrupt.db");
        std::fs::write(&corrupt, b"not sqlite").unwrap();
        assert!(Graph::inspect_identity(&corrupt, false).is_err());
        assert_eq!(std::fs::read(&corrupt).unwrap(), b"not sqlite");
    }
}
