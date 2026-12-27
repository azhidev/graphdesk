//! Durable text drafts and pending journal notes, separate from the graph.
//!
//! The caller chooses one app-private local file per graph and creates its private
//! parent directory. This module never creates/chmods parents or opens graph data.
//! Times are UTC Unix seconds. Unresolved versions are retained until explicit
//! removal, acknowledgement scoped to the capture, or 14 days after capture.
//! Expiry is performed by `list`; reads never refresh it. An unused store therefore
//! retains expired rows until it is listed again. Explicitly applied and
//! displaced versions in recovery history have no automatic expiry.
//!
//! Storage is unencrypted. `secure_delete` is not a secure-erasure guarantee for
//! WAL, filesystem snapshots, or backups. Never log draft/base text.

use std::{fmt, fs::OpenOptions, io, path::Path, time::Duration};

use rusqlite::{params, Connection, OpenFlags, OptionalExtension, TransactionBehavior};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::{Error, Result};

const RETENTION_SECONDS: i64 = 14 * 24 * 60 * 60;
const APPLICATION_ID: i64 = 0x47524452; // GRDR; deliberately not a graph database.
// Android and desktop shipped different v3 schemas; v5 is the first shared
// version with both desktop recovery history and Android journal Todo intent.
const STORE_VERSION: i64 = 5;
const NOTES_SQL_V2: &str = "CREATE TABLE pending_journal_notes (
    id TEXT PRIMARY KEY NOT NULL,
    graph_id TEXT NOT NULL,
    block_id TEXT NOT NULL,
    journal_date TEXT NOT NULL,
    content TEXT NOT NULL,
    version INTEGER NOT NULL CHECK(version > 0),
    updated_at INTEGER NOT NULL
) STRICT";
const NOTES_SQL: &str = "CREATE TABLE pending_journal_notes (
    id TEXT PRIMARY KEY NOT NULL,
    graph_id TEXT NOT NULL,
    block_id TEXT NOT NULL,
    journal_date TEXT NOT NULL,
    content TEXT NOT NULL,
    version INTEGER NOT NULL CHECK(version > 0),
    updated_at INTEGER NOT NULL,
    todo INTEGER NOT NULL CHECK(todo IN (0, 1))
) STRICT";
const NOTES_INDEX_SQL: &str = "CREATE INDEX pending_journal_notes_expiry ON pending_journal_notes(graph_id, updated_at, id)";
// Persistent generation survives conditional removal/expiry and ID reuse (ABA).
const GENERATION_SQL: &str = "CREATE TABLE pending_note_generation (
    singleton INTEGER PRIMARY KEY CHECK(singleton = 1),
    version INTEGER NOT NULL CHECK(version >= 0)
) STRICT";
const LEGACY_TABLE_SQL: &str = "CREATE TABLE recovery_drafts (
    id TEXT PRIMARY KEY NOT NULL,
    graph_id TEXT NOT NULL,
    page_id TEXT NOT NULL,
    block_id TEXT NOT NULL,
    base TEXT NOT NULL,
    revision INTEGER NOT NULL,
    content TEXT NOT NULL,
    updated_at INTEGER NOT NULL,
    UNIQUE (graph_id, block_id, base, revision)
) STRICT";
const TABLE_SQL: &str = "CREATE TABLE recovery_drafts (
    id TEXT PRIMARY KEY NOT NULL,
    graph_id TEXT NOT NULL,
    page_id TEXT NOT NULL,
    block_id TEXT NOT NULL,
    base TEXT NOT NULL,
    revision INTEGER NOT NULL,
    content TEXT NOT NULL,
    updated_at INTEGER NOT NULL,
    stream_id TEXT,
    generation INTEGER,
    CHECK((stream_id IS NULL AND generation IS NULL) OR
          (stream_id IS NOT NULL AND generation IS NOT NULL AND generation > 0))
) STRICT";
const INDEX_SQL: &str =
    "CREATE INDEX recovery_drafts_expiry ON recovery_drafts(graph_id, updated_at, id)";
const STREAM_INDEX_SQL: &str = "CREATE UNIQUE INDEX recovery_drafts_stream
    ON recovery_drafts(graph_id, block_id, stream_id) WHERE stream_id IS NOT NULL";
const UNTRACKED_INDEX_SQL: &str = "CREATE INDEX recovery_drafts_untracked
    ON recovery_drafts(graph_id, block_id) WHERE stream_id IS NULL";
const HISTORY_SQL: &str = "CREATE TABLE recovery_history (
    id TEXT PRIMARY KEY NOT NULL,
    graph_id TEXT NOT NULL,
    page_id TEXT NOT NULL,
    block_id TEXT NOT NULL,
    base TEXT NOT NULL,
    revision INTEGER NOT NULL,
    content TEXT NOT NULL,
    updated_at INTEGER NOT NULL
) STRICT";

#[derive(Clone, Serialize, Deserialize)]
pub struct RecoveryDraft {
    pub id: Uuid,
    pub graph_id: Uuid,
    pub page_id: Uuid,
    pub block_id: Uuid,
    pub base: String,
    pub revision: i64,
    pub content: String,
    pub updated_at: i64,
    pub generation: Option<i64>,
    pub retained: bool,
}

#[derive(Clone, Serialize, Deserialize)]
pub struct PendingJournalNote {
    pub id: Uuid,
    pub graph_id: Uuid,
    pub block_id: Uuid,
    pub journal_date: String,
    pub content: String,
    pub version: i64,
    pub updated_at: i64,
    #[serde(default)]
    pub todo: bool,
}

impl fmt::Debug for PendingJournalNote {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("PendingJournalNote").field("id", &self.id)
            .field("content", &"[redacted]").field("version", &self.version)
            .field("todo", &self.todo).finish_non_exhaustive()
    }
}

// Keep note text out of incidental diagnostics, including assertion failures.
impl fmt::Debug for RecoveryDraft {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("RecoveryDraft")
            .field("id", &self.id)
            .field("graph_id", &self.graph_id)
            .field("page_id", &self.page_id)
            .field("block_id", &self.block_id)
            .field("base", &"[redacted]")
            .field("revision", &self.revision)
            .field("content", &"[redacted]")
            .field("updated_at", &self.updated_at)
            .field("generation", &self.generation)
            .finish()
    }
}

pub struct RecoveryStore {
    conn: Connection,
}

impl RecoveryStore {
    /// Capture pre-submission text and intent without locking the graph. The
    /// generation changes even for identical text and survives removal/ID reuse.
    #[allow(clippy::too_many_arguments)]
    pub fn note_put(
        &mut self, graph: Uuid, id: Uuid, block: Uuid, date: &str, content: &str, todo: bool, now: i64,
    ) -> Result<PendingJournalNote> {
        crate::validate_journal_date(date)?;
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        // An ID is bound to the intended graph/block/date while it exists.
        let identity: Option<(String, String, String)> = tx.query_row(
            "SELECT graph_id,block_id,journal_date FROM pending_journal_notes WHERE id=?1", [id.to_string()],
            |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?))).optional()?;
        if identity.is_some_and(|v| v != (graph.to_string(), block.to_string(), date.into())) {
            return Err(Error::Conflict("pending note identity changed".into()));
        }
        if let Some(cutoff) = now.checked_sub(RETENTION_SECONDS) {
            tx.execute("DELETE FROM pending_journal_notes WHERE graph_id=?1 AND updated_at<=?2", params![graph.to_string(), cutoff])?;
        }
        let version: i64 = tx.query_row("UPDATE pending_note_generation SET version=version+1 WHERE singleton=1 RETURNING version", [], |r| r.get(0))?;
        let note = tx.query_row("INSERT INTO pending_journal_notes(id,graph_id,block_id,journal_date,content,version,updated_at,todo)
            VALUES(?1,?2,?3,?4,?5,?6,?7,?8)
            ON CONFLICT(id) DO UPDATE SET content=excluded.content,version=excluded.version,
                updated_at=excluded.updated_at,todo=excluded.todo
            RETURNING id,graph_id,block_id,journal_date,content,version,updated_at,todo",
            params![id.to_string(), graph.to_string(), block.to_string(), date, content, version, now, todo], read_note)?;
        tx.commit()?;
        Ok(note)
    }

    /// Expire at age >= 14 days. Reads never extend retention.
    pub fn notes(&mut self, graph: Uuid, now: i64) -> Result<Vec<PendingJournalNote>> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        if let Some(cutoff) = now.checked_sub(RETENTION_SECONDS) {
            tx.execute("DELETE FROM pending_journal_notes WHERE graph_id=?1 AND updated_at<=?2", params![graph.to_string(), cutoff])?;
        }
        let notes = {
            let mut stmt = tx.prepare("SELECT id,graph_id,block_id,journal_date,content,version,updated_at,todo FROM pending_journal_notes
                WHERE graph_id=?1 ORDER BY updated_at DESC,id DESC")?;
            let rows = stmt.query_map([graph.to_string()], read_note)?;
            rows.collect::<rusqlite::Result<Vec<_>>>()?
        };
        tx.commit()?;
        Ok(notes)
    }

    /// Same generation guard for acknowledged submission and confirmed discard.
    pub fn note_remove(&mut self, graph: Uuid, id: Uuid, version: i64) -> Result<()> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let removed = tx.execute("DELETE FROM pending_journal_notes WHERE graph_id=?1 AND id=?2 AND version=?3",
            params![graph.to_string(), id.to_string(), version])?;
        if removed == 0 && tx.query_row("SELECT EXISTS(SELECT 1 FROM pending_journal_notes WHERE graph_id=?1 AND id=?2)",
            params![graph.to_string(), id.to_string()], |r| r.get::<_, bool>(0))? {
            return Err(Error::Conflict("pending note changed; refresh before discarding".into()));
        }
        tx.commit()?;
        Ok(())
    }

    /// Open/create a local recovery file. Missing parents and final-file symlinks
    /// are errors. Unix files are created mode 0600; existing files must already
    /// have no group/other permissions. The caller owns parent-directory privacy.
    /// Unknown identities/versions, changed schemas and corrupt stores fail closed;
    /// no reset, salvage, or deletion is attempted on failure.
    pub fn open(path: impl AsRef<Path>) -> Result<Self> {
        let path = path.as_ref();
        if path == Path::new(":memory:") {
            return Err(Error::Invalid("recovery requires a durable file".into()));
        }
        let mut options = OpenOptions::new();
        options.write(true).create_new(true);
        #[cfg(unix)]
        {
            use std::os::unix::fs::OpenOptionsExt;
            options.mode(0o600);
        }
        match options.open(path) {
            Ok(file) => drop(file),
            Err(error) if error.kind() == io::ErrorKind::AlreadyExists => {}
            Err(error) => return Err(error.into()),
        }
        let metadata = std::fs::symlink_metadata(path)?;
        if !metadata.file_type().is_file() {
            return Err(Error::Invalid("recovery path must be a regular file".into()));
        }
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            if metadata.permissions().mode() & 0o077 != 0 || metadata.permissions().mode() & 0o600 != 0o600 {
                return Err(Error::Invalid("recovery file must be private (mode 0600)".into()));
            }
        }
        // NOFOLLOW also closes the final-component symlink race after inspection.
        // Do not pass CREATE: the private file was exclusively reserved above.
        let mut conn = Connection::open_with_flags(
            path,
            OpenFlags::SQLITE_OPEN_READ_WRITE | OpenFlags::SQLITE_OPEN_NOFOLLOW,
        )?;
        conn.busy_timeout(Duration::from_millis(250))?;
        conn.pragma_update(None, "synchronous", "FULL")?;
        conn.pragma_update(None, "secure_delete", "ON")?;
        initialize(&mut conn)?;
        // Validate identity/version before changing the database's journal mode.
        let mode: String = conn.pragma_update_and_check(None, "journal_mode", "WAL", |r| r.get(0))?;
        if !mode.eq_ignore_ascii_case("wal") {
            return Err(Error::Invalid("recovery store requires WAL mode".into()));
        }
        Ok(Self { conn })
    }

    /// Durably capture the newest edit for this graph, block and session. A
    /// replacement gets a fresh ID, even if its text did not change. Reordered
    /// or retried requests never change a live snapshot of the same or newer
    /// generation. Neither other sessions nor legacy rows are coalesced.
    #[allow(clippy::too_many_arguments)]
    pub fn put_stream(
        &mut self,
        graph: Uuid,
        page: Uuid,
        block: Uuid,
        stream: Uuid,
        generation: i64,
        base: &str,
        revision: i64,
        content: &str,
        now: i64,
    ) -> Result<RecoveryDraft> {
        if revision < 0 || generation <= 0 {
            return Err(Error::Invalid("invalid recovery text revision or generation".into()));
        }
        let (graph, block, stream) = (graph.to_string(), block.to_string(), stream.to_string());
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let current = tx.query_row(
            "SELECT id, graph_id, page_id, block_id, base, revision, content, updated_at, generation, 0
             FROM recovery_drafts WHERE graph_id=?1 AND block_id=?2 AND stream_id=?3",
            params![graph, block, stream],
            read_draft,
        ).optional()?;
        if let Some(current) = current {
            if current.generation >= Some(generation) {
                return Ok(current);
            }
            tx.execute("DELETE FROM recovery_drafts WHERE id=?1", [current.id.to_string()])?;
        }
        let draft = tx.query_row(
            "INSERT INTO recovery_drafts
             (id, graph_id, page_id, block_id, base, revision, content, updated_at, stream_id, generation)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10)
             RETURNING id, graph_id, page_id, block_id, base, revision, content, updated_at, generation, 0",
            params![Uuid::new_v4().to_string(), graph, page.to_string(), block,
                base, revision, content, now, stream, generation],
            read_draft,
        )?;
        tx.commit()?;
        Ok(draft)
    }

    /// Original base/revision coalescing for clients without a capture stream.
    #[allow(clippy::too_many_arguments)]
    pub fn put(&mut self, graph: Uuid, page: Uuid, block: Uuid, base: &str, revision: i64,
        content: &str, now: i64) -> Result<RecoveryDraft> {
        self.put_untracked(graph, page, block, base, revision, content, now, false)
    }

    /// Android replaces the ID even for identical text/time, so a late
    /// acknowledgement can only remove the snapshot it actually observed.
    #[allow(clippy::too_many_arguments)]
    pub fn put_with_fresh_id(&mut self, graph: Uuid, page: Uuid, block: Uuid, base: &str,
        revision: i64, content: &str, now: i64) -> Result<RecoveryDraft> {
        self.put_untracked(graph, page, block, base, revision, content, now, true)
    }

    #[allow(clippy::too_many_arguments)]
    fn put_untracked(&mut self, graph: Uuid, page: Uuid, block: Uuid, base: &str, revision: i64,
        content: &str, now: i64, fresh_id: bool) -> Result<RecoveryDraft> {
        if revision < 0 { return Err(Error::Invalid("invalid recovery text revision".into())); }
        let (graph, page, block) = (graph.to_string(), page.to_string(), block.to_string());
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        if let Some(cutoff) = now.checked_sub(RETENTION_SECONDS) {
            tx.execute("DELETE FROM recovery_drafts WHERE graph_id=?1 AND updated_at<=?2 AND stream_id IS NULL", params![graph, cutoff])?;
        }
        let existing: Option<String> = tx.query_row(
            "SELECT id FROM recovery_drafts WHERE graph_id=?1 AND block_id=?2 AND base=?3 AND revision=?4
             AND stream_id IS NULL ORDER BY updated_at DESC, id DESC LIMIT 1",
            params![graph, block, base, revision], |r| r.get(0),
        ).optional()?;
        let draft = if let Some(existing) = existing {
            let id = if fresh_id { Uuid::new_v4().to_string() } else { existing.clone() };
            tx.query_row(
                "UPDATE recovery_drafts SET id=?2, page_id=?3, content=?4, updated_at=?5 WHERE id=?1
                 RETURNING id, graph_id, page_id, block_id, base, revision, content, updated_at, generation, 0",
                params![existing, id, page, content, now], read_draft,
            )?
        } else {
            tx.query_row(
                "INSERT INTO recovery_drafts(id,graph_id,page_id,block_id,base,revision,content,updated_at)
                 VALUES(?1,?2,?3,?4,?5,?6,?7,?8)
                 RETURNING id, graph_id, page_id, block_id, base, revision, content, updated_at, generation, 0",
                params![Uuid::new_v4().to_string(), graph, page, block, base, revision, content, now], read_draft,
            )?
        };
        tx.commit()?;
        Ok(draft)
    }

    /// Permanently retain displaced text unless explicitly removed in review.
    /// This commit is independent of the graph database's pending transaction.
    pub fn retain(&mut self, source: &RecoveryDraft, content: &str, revision: i64, now: i64) -> Result<Uuid> {
        let id = Uuid::new_v4();
        self.conn.execute(
            "INSERT INTO recovery_history VALUES (?1,?2,?3,?4,?5,?6,?7,?8)",
            params![id.to_string(), source.graph_id.to_string(), source.page_id.to_string(), source.block_id.to_string(),
                source.content, revision, content, now],
        )?;
        Ok(id)
    }

    pub fn version(&self, graph: Uuid, id: Uuid, now: i64) -> Result<RecoveryDraft> {
        self.conn.query_row(
            "SELECT id, graph_id, page_id, block_id, base, revision, content, updated_at, generation, 0
             FROM recovery_drafts WHERE graph_id=?1 AND id=?2 AND (?3 IS NULL OR updated_at>?3)
             UNION ALL
             SELECT id, graph_id, page_id, block_id, base, revision, content, updated_at, NULL, 1
             FROM recovery_history WHERE graph_id=?1 AND id=?2",
            params![graph.to_string(), id.to_string(), now.checked_sub(RETENTION_SECONDS)], read_draft,
        ).optional()?.ok_or_else(|| Error::Conflict("The recovery draft changed. Refresh the comparison before resolving.".into()))
    }

    /// The chosen version is no longer unresolved once the canonical apply is
    /// committed. Move it, never delete it, so Undo does not resurrect a prompt.
    pub fn mark_applied(&mut self, source: &RecoveryDraft) -> Result<()> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let args = params![source.graph_id.to_string(), source.page_id.to_string(), source.block_id.to_string(), source.content];
        let predicate = " WHERE graph_id=?1 AND page_id=?2 AND block_id=?3 AND content=?4";
        tx.execute(
            &format!("INSERT INTO recovery_history
             SELECT id, graph_id, page_id, block_id, base, revision, content, updated_at
             FROM recovery_drafts{predicate}"), args,
        )?;
        tx.execute(&format!("DELETE FROM recovery_drafts{predicate}"), args)?;
        tx.commit()?;
        Ok(())
    }

    /// Android's unresolved captures only. In particular, Android clients
    /// cannot confuse desktop history with unacknowledged edits.
    pub fn list(&mut self, graph: Uuid, now: i64) -> Result<Vec<RecoveryDraft>> {
        self.list_scoped(graph, now, false)
    }

    /// Desktop review includes retained history as well as unresolved copies.
    pub fn list_with_history(&mut self, graph: Uuid, now: i64) -> Result<Vec<RecoveryDraft>> {
        self.list_scoped(graph, now, true)
    }

    /// Expiry and decoding commit together, without extending retention or
    /// expiring another graph's rows. History never expires automatically.
    fn list_scoped(&mut self, graph: Uuid, now: i64, desktop: bool) -> Result<Vec<RecoveryDraft>> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        if let Some(cutoff) = now.checked_sub(RETENTION_SECONDS) {
            tx.execute(
                "DELETE FROM recovery_drafts WHERE graph_id=?1 AND updated_at<=?2 AND (?3 OR stream_id IS NULL)",
                params![graph.to_string(), cutoff, desktop],
            )?;
        }
        let drafts = {
            let mut stmt = tx.prepare(
                "SELECT id, graph_id, page_id, block_id, base, revision, content, updated_at, generation, 0
                 FROM recovery_drafts WHERE graph_id=?1 AND (?2 OR stream_id IS NULL)
                 UNION ALL
                 SELECT id, graph_id, page_id, block_id, base, revision, content, updated_at, NULL, 1
                 FROM recovery_history WHERE graph_id=?1 AND ?2 ORDER BY updated_at DESC, id DESC",
            )?;
            let rows = stmt.query_map(params![graph.to_string(), desktop], read_draft)?;
            rows.collect::<rusqlite::Result<Vec<_>>>()?
        };
        tx.commit()?;
        Ok(drafts)
    }

    /// Android acknowledgement/discard matches the exact untracked snapshot.
    /// A superseded ID is harmless; a reused ID with different data conflicts.
    pub fn remove_matching(&mut self, graph: Uuid, id: Uuid, content: &str, updated_at: i64) -> Result<()> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let (graph, id) = (graph.to_string(), id.to_string());
        let removed = tx.execute(
            "DELETE FROM recovery_drafts WHERE graph_id=?1 AND id=?2 AND content=?3 AND updated_at=?4 AND stream_id IS NULL",
            params![graph, id, content, updated_at],
        )?;
        if removed == 0 && tx.query_row(
            "SELECT EXISTS(SELECT 1 FROM recovery_drafts WHERE graph_id=?1 AND id=?2 AND stream_id IS NULL)",
            params![graph, id], |r| r.get::<_, bool>(0),
        )? {
            return Err(Error::Conflict("recovery draft changed; refresh before discarding".into()));
        }
        tx.commit()?;
        Ok(())
    }

    /// Startup inventory reports live drafts without pruning persisted rows.
    pub fn has_drafts(&self, graph: Uuid, now: i64) -> Result<bool> {
        Ok(self.conn.query_row(
            "SELECT EXISTS(SELECT 1 FROM recovery_drafts WHERE graph_id=?1 AND (?2 IS NULL OR updated_at>?2)
             UNION ALL SELECT 1 FROM recovery_history WHERE graph_id=?1)",
            params![graph.to_string(), now.checked_sub(RETENTION_SECONDS)],
            |row| row.get(0),
        )?)
    }

    /// Remove exactly the reviewed snapshots. An absent ID (including one
    /// superseded by a new generation) is harmless. No partial removals commit.
    pub fn remove(&mut self, graph: Uuid, block: Uuid, ids: &[Uuid]) -> Result<()> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let (graph, block) = (graph.to_string(), block.to_string());
        {
            let mut stmt = tx.prepare("DELETE FROM recovery_drafts WHERE graph_id=?1 AND block_id=?2 AND id=?3")?;
            let mut history = tx.prepare("DELETE FROM recovery_history WHERE graph_id=?1 AND block_id=?2 AND id=?3")?;
            for id in ids {
                stmt.execute(params![graph, block, id.to_string()])?;
                history.execute(params![graph, block, id.to_string()])?;
            }
        }
        tx.commit()?;
        Ok(())
    }

    /// A save acknowledges this stream and block through `generation`, regardless
    /// of text. A late save cannot clear a newer capture or another stream.
    pub fn clear(&mut self, graph: Uuid, block: Uuid, stream: Uuid, generation: i64) -> Result<()> {
        if generation <= 0 {
            return Err(Error::Invalid("invalid recovery generation".into()));
        }
        self.conn.execute(
            "DELETE FROM recovery_drafts WHERE graph_id=?1 AND block_id=?2 AND stream_id=?3 AND generation<=?4",
            params![graph.to_string(), block.to_string(), stream.to_string(), generation],
        )?;
        Ok(())
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum StoreSchema { Empty, V1, V2, AndroidV3, DesktopV3, DesktopV4, Current }

impl StoreSchema {
    fn has_streams(self) -> bool { matches!(self, Self::DesktopV3 | Self::DesktopV4 | Self::Current) }
    fn has_notes(self) -> bool { !matches!(self, Self::Empty | Self::V1) }
    fn has_todo(self) -> bool { matches!(self, Self::AndroidV3 | Self::Current) }
    fn has_history(self) -> bool { matches!(self, Self::DesktopV4 | Self::Current) }

    fn matches(self, objects: &[(String, String, String)]) -> bool {
        let drafts = if self.has_streams() { TABLE_SQL } else { LEGACY_TABLE_SQL };
        let mut expected = vec![
            ("table", "recovery_drafts", drafts),
            ("index", "recovery_drafts_expiry", INDEX_SQL),
        ];
        if self.has_notes() {
            let notes = if self.has_todo() { NOTES_SQL } else { NOTES_SQL_V2 };
            expected.extend([
                ("table", "pending_journal_notes", notes),
                ("index", "pending_journal_notes_expiry", NOTES_INDEX_SQL),
                ("table", "pending_note_generation", GENERATION_SQL),
            ]);
        }
        if self.has_streams() { expected.push(("index", "recovery_drafts_stream", STREAM_INDEX_SQL)); }
        if self.has_history() { expected.push(("table", "recovery_history", HISTORY_SQL)); }
        if self == Self::Current { expected.push(("index", "recovery_drafts_untracked", UNTRACKED_INDEX_SQL)); }
        expected.sort_by_key(|object| object.1);
        expected.into_iter().eq(objects.iter().map(|(kind, name, sql)| (kind.as_str(), name.as_str(), sql.as_str())))
    }
}

fn initialize(conn: &mut Connection) -> Result<()> {
    let tx = conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
    let version: i64 = tx.pragma_query_value(None, "user_version", |r| r.get(0))?;
    let identity: i64 = tx.pragma_query_value(None, "application_id", |r| r.get(0))?;
    let objects = {
        let mut stmt = tx.prepare(
            "SELECT type, name, sql FROM sqlite_schema
             WHERE name NOT LIKE 'sqlite_%' ORDER BY name",
        )?;
        let rows = stmt.query_map([], |r| {
            Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?, r.get::<_, String>(2)?))
        })?;
        rows.collect::<rusqlite::Result<Vec<_>>>()?
    };
    use StoreSchema::*;
    let schema = match (identity, version) {
        (0, 0) if objects.is_empty() => Empty,
        (APPLICATION_ID, 1) if V1.matches(&objects) => V1,
        (APPLICATION_ID, 2) if V2.matches(&objects) => V2,
        (APPLICATION_ID, 3) if AndroidV3.matches(&objects) => AndroidV3,
        (APPLICATION_ID, 3) if DesktopV3.matches(&objects) => DesktopV3,
        (APPLICATION_ID, 4) if DesktopV4.matches(&objects) => DesktopV4,
        (APPLICATION_ID, STORE_VERSION) if Current.matches(&objects) => Current,
        _ => return Err(Error::Migration("unknown recovery store identity, version or schema".into())),
    };
    // Do not return SQLite's integrity diagnostics: they may contain stored text.
    let healthy: String = tx.query_row("PRAGMA integrity_check", [], |r| r.get(0))?;
    if healthy != "ok" {
        return Err(Error::Invalid("recovery store failed integrity check".into()));
    }
    if schema == Empty {
        tx.execute_batch(TABLE_SQL)?;
        tx.execute_batch(INDEX_SQL)?;
        tx.execute_batch(STREAM_INDEX_SQL)?;
        tx.pragma_update(None, "application_id", APPLICATION_ID)?;
    } else if !schema.has_streams() {
        // Rebuild to remove the old table-level uniqueness constraint. Give all
        // old rows null stream/generation and keep their IDs and text verbatim.
        tx.execute_batch("ALTER TABLE recovery_drafts RENAME TO recovery_drafts_legacy")?;
        tx.execute_batch(TABLE_SQL)?;
        tx.execute_batch(
            "INSERT INTO recovery_drafts(id,graph_id,page_id,block_id,base,revision,content,updated_at)
             SELECT id,graph_id,page_id,block_id,base,revision,content,updated_at FROM recovery_drafts_legacy;
             DROP TABLE recovery_drafts_legacy",
        )?;
        tx.execute_batch(INDEX_SQL)?;
        tx.execute_batch(STREAM_INDEX_SQL)?;
    }
    if !schema.has_notes() {
        tx.execute_batch(NOTES_SQL)?;
        tx.execute_batch(NOTES_INDEX_SQL)?;
        tx.execute_batch(GENERATION_SQL)?;
        tx.execute("INSERT INTO pending_note_generation VALUES(1,0)", [])?;
    } else if !schema.has_todo() {
        // Keep note identity, text and the existing generation. Older desktop
        // and v2 notes had no stored intent, so they become ordinary notes.
        tx.execute_batch("ALTER TABLE pending_journal_notes RENAME TO pending_journal_notes_v2")?;
        tx.execute_batch(NOTES_SQL)?;
        tx.execute_batch(
            "INSERT INTO pending_journal_notes(id,graph_id,block_id,journal_date,content,version,updated_at,todo)
             SELECT id,graph_id,block_id,journal_date,content,version,updated_at,0 FROM pending_journal_notes_v2;
             DROP TABLE pending_journal_notes_v2",
        )?;
        tx.execute_batch(NOTES_INDEX_SQL)?;
    }
    let generation: Option<i64> = tx.query_row("SELECT version FROM pending_note_generation WHERE singleton=1", [], |r| r.get(0)).optional()?;
    if generation.is_none() { return Err(Error::Migration("missing pending note generation".into())); }
    if !schema.has_history() { tx.execute_batch(HISTORY_SQL)?; }
    if schema != Current {
        tx.execute_batch(UNTRACKED_INDEX_SQL)?;
        tx.pragma_update(None, "user_version", STORE_VERSION)?;
    }
    tx.commit()?;
    Ok(())
}

fn id(row: &rusqlite::Row<'_>, index: usize) -> rusqlite::Result<Uuid> {
    let text: String = row.get(index)?;
    Uuid::parse_str(&text).map_err(|_| {
        rusqlite::Error::FromSqlConversionFailure(
            index,
            rusqlite::types::Type::Text,
            Box::new(io::Error::new(io::ErrorKind::InvalidData, "invalid recovery identifier")),
        )
    })
}

fn read_note(row: &rusqlite::Row<'_>) -> rusqlite::Result<PendingJournalNote> {
    let date: String = row.get(3)?;
    crate::validate_journal_date(&date).map_err(|_| rusqlite::Error::InvalidQuery)?;
    Ok(PendingJournalNote { id: id(row, 0)?, graph_id: id(row, 1)?, block_id: id(row, 2)?,
        journal_date: date, content: row.get(4)?, version: row.get(5)?, updated_at: row.get(6)?,
        todo: row.get(7)? })
}

fn read_draft(row: &rusqlite::Row<'_>) -> rusqlite::Result<RecoveryDraft> {
    Ok(RecoveryDraft {
        id: id(row, 0)?,
        graph_id: id(row, 1)?,
        page_id: id(row, 2)?,
        block_id: id(row, 3)?,
        base: row.get(4)?,
        revision: row.get(5)?,
        content: row.get(6)?,
        updated_at: row.get(7)?,
        generation: row.get(8)?,
        retained: row.get(9)?,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn ids() -> (Uuid, Uuid, Uuid) {
        (Uuid::new_v4(), Uuid::new_v4(), Uuid::new_v4())
    }

    #[test]
    fn desktop_v3_upgrade_and_history_survive_expiry_and_exact_cleanup() {
        let file = tempfile::NamedTempFile::new().unwrap();
        let path = file.path();
        let (graph, page, block) = ids();
        let stream = Uuid::new_v4();
        let captured = Uuid::new_v4();
        {
            let conn = Connection::open(path).unwrap();
            create_prior(&conn, 3, TABLE_SQL, NOTES_SQL_V2, &[STREAM_INDEX_SQL]);
            conn.execute("INSERT INTO pending_note_generation VALUES(1,0)", []).unwrap();
            conn.execute("INSERT INTO recovery_drafts VALUES(?1,?2,?3,?4,'persisted',4,'restored',100,?5,7)",
                params![captured.to_string(), graph.to_string(), page.to_string(), block.to_string(), stream.to_string()]).unwrap();
        }
        let mut store = RecoveryStore::open(path).unwrap();
        let source = store.version(graph, captured, 101).unwrap();
        assert!(!source.retained);
        assert_eq!(source.generation, Some(7));
        let backup = store.retain(&source, "persisted", 4, 101).unwrap();
        store.mark_applied(&source).unwrap();
        store.clear(graph, block, stream, 7).unwrap();
        drop(store);
        let mut store = RecoveryStore::open(path).unwrap();
        let later = 102 + RETENTION_SECONDS;
        let rows = store.list_with_history(graph, later).unwrap();
        assert_eq!(rows.len(), 2);
        assert!(rows.iter().all(|r| r.retained));
        assert!(store.has_drafts(graph, later).unwrap());
        let before = store.version(graph, backup, later).unwrap();
        assert_eq!((&*before.content, &*before.base, before.revision), ("persisted", "restored", 4));
        assert!(store.version(Uuid::new_v4(), backup, later).is_err());
        store.remove(graph, Uuid::new_v4(), &[backup]).unwrap();
        assert_eq!(store.list_with_history(graph, later).unwrap().len(), 2);
        store.remove(graph, block, &[backup]).unwrap();
        assert_eq!(store.list_with_history(graph, later).unwrap()[0].id, source.id);
    }

    #[test]
    fn v1_upgrade_preserves_drafts_and_pending_notes_reopen() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("v1.db");
        let (graph, page, block) = ids();
        let draft_id = Uuid::new_v4();
        {
            let mut options = OpenOptions::new();
            options.write(true).create_new(true);
            #[cfg(unix)] { use std::os::unix::fs::OpenOptionsExt; options.mode(0o600); }
            drop(options.open(&path).unwrap());
            let conn = Connection::open(&path).unwrap();
            conn.execute_batch(LEGACY_TABLE_SQL).unwrap();
            conn.execute_batch(INDEX_SQL).unwrap();
            conn.pragma_update(None, "application_id", APPLICATION_ID).unwrap();
            conn.pragma_update(None, "user_version", 1).unwrap();
            conn.execute("INSERT INTO recovery_drafts VALUES(?1,?2,?3,?4,'base',7,'retained 😀',100)",
                params![draft_id.to_string(), graph.to_string(), page.to_string(), block.to_string()]).unwrap();
        }
        let note_id = Uuid::new_v4();
        let note = {
            let mut store = RecoveryStore::open(&path).unwrap();
            assert_eq!(store.list_with_history(graph, 101).unwrap()[0].id, draft_id);
            let draft = &store.list_with_history(graph, 101).unwrap()[0];
            assert_eq!((&*draft.base, draft.revision, &*draft.content), ("base", 7, "retained 😀"));
            assert_eq!(draft.generation, None);
            store.note_put(graph, note_id, block, "2024-02-29", "پیش\u{200c}نویس 😀\n", false, 101).unwrap()
        };
        let mut store = RecoveryStore::open(&path).unwrap();
        let recovered = &store.notes(graph, 102).unwrap()[0];
        assert_eq!(recovered.id, note.id);
        assert_eq!(recovered.journal_date, "2024-02-29");
        assert_eq!(recovered.content, note.content);
        assert!(!format!("{recovered:?}").contains("پیش"));
        assert_eq!(store.list_with_history(graph, 102).unwrap()[0].id, draft_id);
    }

    fn create_prior(conn: &Connection, version: i64, drafts: &str, notes: &str, extra: &[&str]) {
        for sql in [drafts, INDEX_SQL, notes, NOTES_INDEX_SQL, GENERATION_SQL].into_iter().chain(extra.iter().copied()) {
            conn.execute_batch(sql).unwrap();
        }
        conn.pragma_update(None, "application_id", APPLICATION_ID).unwrap();
        conn.pragma_update(None, "user_version", version).unwrap();
    }

    #[test]
    fn android_v3_upgrade_keeps_todo_generation_and_fresh_drafts() {
        let file = tempfile::NamedTempFile::new().unwrap();
        let (graph, page, block) = ids();
        let (todo, plain, old, stream) = (Uuid::new_v4(), Uuid::new_v4(), Uuid::new_v4(), Uuid::new_v4());
        {
            let conn = Connection::open(file.path()).unwrap();
            create_prior(&conn, 3, LEGACY_TABLE_SQL, NOTES_SQL, &[]);
            conn.execute("INSERT INTO pending_note_generation VALUES(1,42)", []).unwrap();
            for (note, version, intent) in [(todo, 42, true), (plain, 41, false)] {
                conn.execute("INSERT INTO pending_journal_notes VALUES(?1,?2,?3,'2024-02-29','پیش‌نویس 😀',?4,200,?5)",
                    params![note.to_string(), graph.to_string(), block.to_string(), version, intent]).unwrap();
            }
            conn.execute("INSERT INTO recovery_drafts VALUES(?1,?2,?3,?4,'base',7,'retained 😀',200)",
                params![old.to_string(), graph.to_string(), page.to_string(), block.to_string()]).unwrap();
        }
        let mut store = RecoveryStore::open(file.path()).unwrap();
        let mut pending = store.notes(graph, 200).unwrap();
        pending.sort_by_key(|row| std::cmp::Reverse(row.version));
        for (row, (id, version, todo)) in pending.iter().zip([(todo, 42, true), (plain, 41, false)]) {
            assert_eq!((row.id, row.version, row.todo, row.updated_at), (id, version, todo, 200));
            assert_eq!((row.graph_id, row.block_id, row.journal_date.as_str(), row.content.as_str()),
                (graph, block, "2024-02-29", "پیش‌نویس 😀"));
        }
        assert_eq!(pending.len(), 2);
        assert_eq!(store.list(graph, 200).unwrap()[0].id, old);
        let desktop = store.put_stream(graph, page, block, stream, 1, "base", 7, "retained 😀", 200).unwrap();
        let newer = store.put_with_fresh_id(graph, page, block, "base", 7, "retained 😀", 200).unwrap();
        assert_ne!(old, newer.id);
        store.remove_matching(graph, old, "retained 😀", 200).unwrap();
        store.remove_matching(graph, desktop.id, "retained 😀", 200).unwrap();
        assert_eq!(store.list(graph, 200).unwrap()[0].id, newer.id);
        assert!(store.version(graph, desktop.id, 200).is_ok());
        store.clear(graph, block, stream, 1).unwrap();
        assert_eq!(store.list_with_history(graph, 200).unwrap()[0].id, newer.id);
        assert_eq!(store.note_put(graph, plain, block, "2024-02-29", "converted", true, 201).unwrap().version, 43);
        assert!(store.note_remove(graph, plain, 41).is_err());
        drop(store);
        let mut store = RecoveryStore::open(file.path()).unwrap();
        assert!(store.notes(graph, 202).unwrap().iter().all(|note| note.todo));
        assert_eq!(store.list(graph, 202).unwrap()[0].id, newer.id);
    }

    #[test]
    fn desktop_v4_upgrade_keeps_history_and_migrates_pending_notes() {
        let file = tempfile::NamedTempFile::new().unwrap();
        let (graph, page, block) = ids();
        let (retained, note, stream, captured) = (Uuid::new_v4(), Uuid::new_v4(), Uuid::new_v4(), Uuid::new_v4());
        {
            let conn = Connection::open(file.path()).unwrap();
            create_prior(&conn, 4, TABLE_SQL, NOTES_SQL_V2, &[STREAM_INDEX_SQL, HISTORY_SQL]);
            conn.execute("INSERT INTO pending_note_generation VALUES(1,42)", []).unwrap();
            conn.execute("INSERT INTO pending_journal_notes VALUES(?1,?2,?3,'2024-02-29','pending',42,200)",
                params![note.to_string(), graph.to_string(), block.to_string()]).unwrap();
            conn.execute("INSERT INTO recovery_history VALUES(?1,?2,?3,?4,'base',8,'displaced 😀',100)",
                params![retained.to_string(), graph.to_string(), page.to_string(), block.to_string()]).unwrap();
            conn.execute("INSERT INTO recovery_drafts VALUES(?1,?2,?3,?4,'base',9,'unresolved',200,?5,5)",
                params![captured.to_string(), graph.to_string(), page.to_string(), block.to_string(), stream.to_string()]).unwrap();
        }
        let mut store = RecoveryStore::open(file.path()).unwrap();
        let pending = store.notes(graph, 201).unwrap();
        assert_eq!((pending[0].id, pending[0].version, pending[0].content.as_str(), pending[0].todo), (note, 42, "pending", false));
        assert!(store.list(graph, 201).unwrap().is_empty());
        assert_eq!(store.version(graph, captured, 201).unwrap().generation, Some(5));
        store.remove_matching(graph, retained, "displaced 😀", 100).unwrap();
        store.clear(graph, block, stream, 5).unwrap();
        let rows = store.list_with_history(graph, 201 + RETENTION_SECONDS).unwrap();
        assert_eq!(rows.len(), 1);
        let row = &rows[0];
        assert_eq!((row.id, row.graph_id, row.page_id, row.block_id), (retained, graph, page, block));
        assert_eq!((row.base.as_str(), row.content.as_str(), row.revision, row.updated_at, row.retained, row.generation),
            ("base", "displaced 😀", 8, 100, true, None));
    }

    #[test]
    fn unknown_v3_hybrid_fails_closed() {
        let mut conn = Connection::open_in_memory().unwrap();
        create_prior(&conn, 3, TABLE_SQL, NOTES_SQL, &[STREAM_INDEX_SQL]);
        conn.execute("INSERT INTO pending_note_generation VALUES(1,42)", []).unwrap();
        assert!(matches!(initialize(&mut conn), Err(Error::Migration(_))));
        assert_eq!(conn.pragma_query_value(None, "user_version", |r| r.get::<_, i64>(0)).unwrap(), 3);
        assert!(!conn.prepare("SELECT 1 FROM sqlite_schema WHERE name='recovery_history'").unwrap().exists([]).unwrap());
    }

    #[test]
    fn v2_upgrade_preserves_all_drafts_notes_and_note_generation() {
        let file = tempfile::NamedTempFile::new().unwrap();
        let (graph, page, block) = ids();
        let (first, second, note, stream) = (Uuid::new_v4(), Uuid::new_v4(), Uuid::new_v4(), Uuid::new_v4());
        {
            let conn = Connection::open(file.path()).unwrap();
            create_prior(&conn, 2, LEGACY_TABLE_SQL, NOTES_SQL_V2, &[]);
            conn.execute("INSERT INTO pending_note_generation VALUES(1,42)", []).unwrap();
            conn.execute("INSERT INTO pending_journal_notes VALUES(?1,?2,?3,'2024-02-29','pending',42,200)",
                params![note.to_string(), graph.to_string(), block.to_string()]).unwrap();
            for (id, revision, updated_at) in [(first, 7, 100), (second, 8, 200)] {
                conn.execute("INSERT INTO recovery_drafts VALUES(?1,?2,?3,?4,'base',?5,'retained 😀',?6)",
                    params![id.to_string(), graph.to_string(), page.to_string(), block.to_string(), revision, updated_at]).unwrap();
            }
        }
        let captured = {
            let mut store = RecoveryStore::open(file.path()).unwrap();
            assert_eq!(store.conn.pragma_query_value(None, "user_version", |r| r.get::<_, i64>(0)).unwrap(), STORE_VERSION);
            assert!(!store.has_drafts(graph, 200 + RETENTION_SECONDS).unwrap());
            assert!(store.has_drafts(graph, 200 + RETENTION_SECONDS - 1).unwrap());
            let drafts = store.list_with_history(graph, 201).unwrap();
            assert_eq!(drafts.len(), 2);
            for (draft, expected) in drafts.iter().zip([(second, 8, 200), (first, 7, 100)]) {
                assert_eq!((draft.id, draft.revision, draft.updated_at), expected);
                assert_eq!((draft.graph_id, draft.page_id, draft.block_id), (graph, page, block));
                assert_eq!((draft.base.as_str(), draft.content.as_str(), draft.generation), ("base", "retained 😀", None));
            }
            let notes = store.notes(graph, 201).unwrap();
            assert_eq!((notes[0].id, notes[0].version, notes[0].content.as_str()), (note, 42, "pending"));
            assert!(!notes[0].todo);
            assert_eq!(store.note_put(graph, note, block, "2024-02-29", "edited", false, 201).unwrap().version, 43);
            let acknowledged = store.put_stream(graph, page, block, stream, 1, "base", 7, "retained 😀", 201).unwrap();
            store.clear(graph, block, stream, 1).unwrap();
            assert_eq!(store.list_with_history(graph, 201).unwrap().len(), 2);
            let captured = store.put_stream(graph, page, block, stream, 2, "base", 7, "retained 😀", 202).unwrap();
            assert_ne!(acknowledged.id, captured.id);
            captured
        };
        let mut store = RecoveryStore::open(file.path()).unwrap();
        store.remove(graph, block, &[first, second]).unwrap();
        assert_eq!(store.list_with_history(graph, 203).unwrap()[0].id, captured.id);
        assert_eq!(store.notes(graph, 203).unwrap()[0].version, 43);
    }

    #[test]
    fn v2_failed_upgrade_rolls_back_table_rebuild() {
        let mut conn = Connection::open_in_memory().unwrap();
        // Missing note generation fails after rebuilding both tables.
        create_prior(&conn, 2, LEGACY_TABLE_SQL, NOTES_SQL_V2, &[]);
        conn.execute("INSERT INTO recovery_drafts VALUES('id','graph','page','block','base',0,'retained',100)", []).unwrap();
        assert!(initialize(&mut conn).is_err());
        assert_eq!(conn.pragma_query_value(None, "user_version", |r| r.get::<_, i64>(0)).unwrap(), 2);
        assert_eq!(conn.query_row("SELECT sql FROM sqlite_schema WHERE name='recovery_drafts'", [], |r| r.get::<_, String>(0)).unwrap(), LEGACY_TABLE_SQL);
        assert_eq!(conn.query_row("SELECT sql FROM sqlite_schema WHERE name='pending_journal_notes'", [], |r| r.get::<_, String>(0)).unwrap(), NOTES_SQL_V2);
        assert_eq!(conn.query_row("SELECT content FROM recovery_drafts", [], |r| r.get::<_, String>(0)).unwrap(), "retained");
        conn.execute("INSERT INTO pending_note_generation VALUES(1,42)", []).unwrap();
        initialize(&mut conn).unwrap();
        assert_eq!(conn.pragma_query_value(None, "user_version", |r| r.get::<_, i64>(0)).unwrap(), STORE_VERSION);
        assert_eq!(conn.query_row("SELECT version FROM pending_note_generation", [], |r| r.get::<_, i64>(0)).unwrap(), 42);
        assert_eq!(conn.query_row("SELECT content FROM recovery_drafts", [], |r| r.get::<_, String>(0)).unwrap(), "retained");
    }

    #[test]
    fn pending_note_generation_identity_expiry_and_failure_are_safe() {
        let dir = tempfile::tempdir().unwrap();
        let mut store = RecoveryStore::open(dir.path().join("notes.db")).unwrap();
        let (graph, _, block) = ids();
        let id = Uuid::new_v4();
        let first = store.note_put(graph, id, block, "2024-02-29", "same", false, 100).unwrap();
        let second = store.note_put(graph, id, block, "2024-02-29", "same", false, 100).unwrap();
        assert!(second.version > first.version);
        assert!(store.note_remove(graph, id, first.version).is_err());
        assert_eq!(store.notes(graph, 101).unwrap().len(), 1);
        store.note_remove(Uuid::new_v4(), id, second.version).unwrap();
        assert_eq!(store.notes(graph, 101).unwrap().len(), 1);
        store.note_remove(graph, id, second.version).unwrap();
        let third = store.note_put(graph, id, block, "2024-02-29", "same", false, 100).unwrap();
        assert!(third.version > second.version);
        assert!(store.note_remove(graph, id, second.version).is_err());
        for (g, b, date) in [(Uuid::new_v4(), block, "2024-02-29"), (graph, Uuid::new_v4(), "2024-02-29"), (graph, block, "2024-03-01")] {
            assert!(store.note_put(g, id, b, date, "wrong identity", false, 101).is_err());
        }
        assert!(store.note_put(graph, Uuid::new_v4(), block, "2023-02-29", "bad date", false, 101).is_err());
        let converted = store.note_put(graph, id, block, "2024-02-29", "same", true, 101).unwrap();
        assert!(converted.todo && converted.version > third.version);
        store.conn.execute_batch("CREATE TEMP TRIGGER fail_note BEFORE UPDATE ON pending_journal_notes BEGIN SELECT RAISE(ABORT,'injected'); END").unwrap();
        assert!(store.note_put(graph, id, block, "2024-02-29", "not captured", false, 102).is_err());
        let retained = &store.notes(graph, 102).unwrap()[0];
        assert_eq!((retained.version, retained.todo, retained.content.as_str()), (converted.version, true, "same"));
        assert_eq!(store.notes(graph, 101 + RETENTION_SECONDS - 1).unwrap()[0].updated_at, 101);
        assert!(store.notes(graph, 101 + RETENTION_SECONDS).unwrap().is_empty());
        store.note_remove(graph, id, converted.version).unwrap();
    }

    #[test]
    fn v1_unknown_schema_is_not_upgraded_and_failed_upgrade_rolls_back() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(LEGACY_TABLE_SQL).unwrap();
        conn.execute_batch(INDEX_SQL).unwrap();
        conn.pragma_update(None, "application_id", APPLICATION_ID).unwrap();
        conn.pragma_update(None, "user_version", 1).unwrap();
        conn.execute_batch("CREATE TABLE unexpected(x TEXT)").unwrap();
        assert!(initialize(&mut conn).is_err());
        assert_eq!(conn.pragma_query_value(None, "user_version", |r| r.get::<_, i64>(0)).unwrap(), 1);
        assert!(!conn.prepare("SELECT 1 FROM sqlite_schema WHERE name='pending_journal_notes'").unwrap().exists([]).unwrap());
        conn.execute_batch("DROP TABLE unexpected; PRAGMA query_only=ON").unwrap();
        assert!(initialize(&mut conn).is_err());
        assert_eq!(conn.pragma_query_value(None, "user_version", |r| r.get::<_, i64>(0)).unwrap(), 1);
    }

    #[test]
    fn unicode_roundtrip_reopen_and_private_debug() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("بازیابی.sqlite3");
        let (graph, page, block) = ids();
        let base = "پایه\u{200c}ی متن\n🦀";
        let content = "ویرایش\u{200c}شده\nMixed RTL فارسی 👩🏽‍💻\0tail";
        let draft = {
            let mut store = RecoveryStore::open(&path).unwrap();
            let mode: String = store.conn.pragma_query_value(None, "journal_mode", |r| r.get(0)).unwrap();
            let sync: i64 = store.conn.pragma_query_value(None, "synchronous", |r| r.get(0)).unwrap();
            let secure: i64 = store.conn.pragma_query_value(None, "secure_delete", |r| r.get(0)).unwrap();
            assert_eq!((mode.as_str(), sync, secure), ("wal", 2, 1));
            store.put_stream(graph, page, block, Uuid::new_v4(), 1, base, 7, content, 100).unwrap()
        };
        let mut store = RecoveryStore::open(&path).unwrap();
        let rows = store.list_with_history(graph, 101).unwrap();
        assert_eq!(rows.len(), 1);
        let row = &rows[0];
        assert_eq!((row.id, row.graph_id, row.page_id, row.block_id), (draft.id, graph, page, block));
        assert_eq!((&*row.base, row.revision, &*row.content, row.updated_at), (base, 7, content, 100));
        let debug = format!("{:?}", row.clone());
        assert!(!debug.contains(base));
        assert!(!debug.contains("ویرایش"));
        assert!(debug.contains("[redacted]"));
    }

    #[test]
    fn one_immutable_snapshot_per_stream_and_only_newer_generations_replace() {
        let dir = tempfile::tempdir().unwrap();
        let mut store = RecoveryStore::open(dir.path().join("drafts.db")).unwrap();
        let (graph, page, block) = ids();
        let stream = Uuid::new_v4();
        let first = store.put_stream(graph, page, block, stream, 1, "base", 1, "older", 100).unwrap();
        let other = store.put_stream(graph, page, block, Uuid::new_v4(), 1, "base", 1, "unresolved", 101).unwrap();
        let updated = store.put_stream(graph, page, block, stream, 3, "new base", 2, "newest", 102).unwrap();
        assert_ne!(first.id, updated.id);
        assert_ne!(other.id, updated.id);
        for generation in [2, 3] {
            let ignored = store.put_stream(graph, page, block, stream, generation, "base", 1, "late", 103).unwrap();
            assert_eq!((ignored.id, ignored.updated_at, ignored.revision, ignored.content.as_str()),
                (updated.id, 102, 2, "newest"));
        }
        assert!(store.put_stream(graph, page, block, stream, 0, "base", 1, "invalid", 103).is_err());
        assert!(store.put_stream(graph, page, block, stream, 4, "base", -1, "invalid", 103).is_err());
        let rows = store.list_with_history(graph, 104).unwrap();
        assert_eq!(rows.iter().map(|row| row.id).collect::<Vec<_>>(), [updated.id, other.id]);
    }

    #[test]
    fn cleanup_is_generation_graph_block_and_stream_scoped() {
        let dir = tempfile::tempdir().unwrap();
        let mut store = RecoveryStore::open(dir.path().join("drafts.db")).unwrap();
        let (graph, page, block) = ids();
        let other_graph = Uuid::new_v4();
        let other_block = Uuid::new_v4();
        let stream = Uuid::new_v4();
        let current = store.put_stream(graph, page, block, stream, 3, "base", 1, "same", 100).unwrap();
        let older = store.put_stream(graph, page, block, Uuid::new_v4(), 1, "base", 1, "same", 101).unwrap();
        let foreign = store.put_stream(other_graph, page, block, stream, 3, "base", 1, "same", 102).unwrap();
        let unrelated = store.put_stream(graph, page, other_block, stream, 3, "base", 1, "same", 103).unwrap();
        assert!(store.clear(graph, block, stream, 0).is_err());
        store.clear(graph, block, stream, 2).unwrap();
        assert!(store.list_with_history(graph, 104).unwrap().iter().any(|row| row.id == current.id));
        store.clear(graph, block, stream, 4).unwrap();
        store.clear(graph, block, stream, 4).unwrap();
        let rows = store.list_with_history(graph, 104).unwrap();
        assert_eq!(rows.iter().map(|row| row.id).collect::<Vec<_>>(), [unrelated.id, older.id]);
        assert_eq!(store.list_with_history(other_graph, 104).unwrap()[0].id, foreign.id);
    }

    #[test]
    fn exact_removal_is_atomic_and_cannot_delete_unreviewed_captures() {
        let dir = tempfile::tempdir().unwrap();
        let mut store = RecoveryStore::open(dir.path().join("drafts.db")).unwrap();
        let (graph, page, block) = ids();
        let stream = Uuid::new_v4();
        let first = store.put_stream(graph, page, block, stream, 1, "base", 1, "same", 100).unwrap();
        let second = store.put_stream(graph, page, block, Uuid::new_v4(), 1, "base", 1, "second", 100).unwrap();
        let third = store.put_stream(graph, page, block, Uuid::new_v4(), 1, "base", 1, "third", 100).unwrap();
        let newer = store.put_stream(graph, page, block, stream, 2, "base", 1, "same", 100).unwrap();
        assert_ne!(first.id, newer.id);
        let foreign = store.put_stream(Uuid::new_v4(), page, block, stream, 2, "base", 1, "foreign", 100).unwrap();
        let unrelated = store.put_stream(graph, page, Uuid::new_v4(), stream, 2, "base", 1, "other", 100).unwrap();
        store.conn.execute_batch(
            "CREATE TEMP TRIGGER fail_remove BEFORE DELETE ON recovery_drafts WHEN OLD.content='third'
             BEGIN SELECT RAISE(ABORT, 'injected removal failure'); END",
        ).unwrap();
        let reviewed = [first.id, second.id, third.id, foreign.id, unrelated.id];
        assert!(store.remove(graph, block, &reviewed).is_err());
        let rows = store.list_with_history(graph, 101).unwrap();
        assert_eq!(rows.len(), 4);
        assert!(rows.iter().any(|row| row.id == second.id));
        store.conn.execute_batch("DROP TRIGGER fail_remove").unwrap();
        store.remove(graph, block, &reviewed).unwrap();
        store.remove(graph, block, &reviewed).unwrap();
        let rows = store.list_with_history(graph, 101).unwrap();
        assert_eq!(rows.len(), 2);
        assert!(rows.iter().any(|row| row.id == newer.id));
        assert!(rows.iter().any(|row| row.id == unrelated.id));
        assert_eq!(store.list_with_history(foreign.graph_id, 101).unwrap()[0].id, foreign.id);
    }

    #[test]
    fn resolved_multi_block_snapshots_stay_absent_after_reopen() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("drafts.db");
        let (graph, page, block) = ids();
        let other = Uuid::new_v4();
        let unrelated_graph = Uuid::new_v4();
        let stream = Uuid::new_v4();
        let mut store = RecoveryStore::open(&path).unwrap();
        let discarded = store.put_stream(graph, page, block, Uuid::new_v4(), 1, "base", 1, "discard", 100).unwrap();
        let recovered = store.put_stream(graph, page, other, stream, 2, "base", 1, "recover", 101).unwrap();
        let acknowledged = store.put_stream(graph, page, block, stream, 3, "saved", 2, "saved text", 102).unwrap();
        let unrelated = store.put_stream(unrelated_graph, page, block, stream, 1, "base", 1, "retain", 103).unwrap();
        let before = store.list_with_history(graph, 104).unwrap();
        assert_eq!(before.iter().map(|d| (d.id, d.updated_at)).collect::<Vec<_>>(),
            vec![(acknowledged.id, 102), (recovered.id, 101), (discarded.id, 100)]);

        store.remove(graph, block, &[discarded.id]).unwrap();
        store.remove(graph, other, &[recovered.id]).unwrap();
        store.clear(graph, block, stream, 3).unwrap();
        assert!(store.list_with_history(graph, 104).unwrap().is_empty());
        drop(store); // A normal close must not depend on the previous connection.

        let mut reopened = RecoveryStore::open(&path).unwrap();
        assert!(reopened.list_with_history(graph, 105).unwrap().is_empty());
        assert_eq!(reopened.list_with_history(unrelated_graph, 105).unwrap()[0].id, unrelated.id);
        assert_eq!(reopened.conn.query_row("PRAGMA integrity_check", [], |r| r.get::<_, String>(0)).unwrap(), "ok");
        // A fresh edit must have a new identity; it is not a resurrected row.
        let fresh = reopened.put_stream(graph, page, block, Uuid::new_v4(), 1, "saved text", 3, "next edit", 106).unwrap();
        assert!(!before.iter().any(|old| old.id == fresh.id));
        assert_eq!(reopened.list_with_history(graph, 107).unwrap()[0].updated_at, 106);
    }

    #[test]
    fn expiration_boundary_never_refreshes_on_read() {
        let dir = tempfile::tempdir().unwrap();
        let mut store = RecoveryStore::open(dir.path().join("drafts.db")).unwrap();
        let (graph, page, block) = ids();
        let other_graph = Uuid::new_v4();
        let stream = Uuid::new_v4();
        store.put_stream(graph, page, block, stream, 1, "base", 1, "draft", 100).unwrap();
        store.put_stream(other_graph, page, block, stream, 1, "base", 1, "other graph", 100).unwrap();
        assert_eq!(store.list_with_history(graph, 100 + RETENTION_SECONDS - 1).unwrap()[0].updated_at, 100);
        assert!(store.list_with_history(graph, 100 + RETENTION_SECONDS).unwrap().is_empty());
        // Expiration only affects the requested graph, even if another has expired.
        let count: i64 = store.conn.query_row("SELECT count(*) FROM recovery_drafts", [], |r| r.get(0)).unwrap();
        assert_eq!(count, 1);
        store.put_stream(graph, page, block, stream, 2, "base", 1, "edge", i64::MIN).unwrap();
        assert_eq!(store.list_with_history(graph, i64::MIN).unwrap().len(), 1);
        assert!(store.list_with_history(graph, i64::MIN + RETENTION_SECONDS).unwrap().is_empty());
    }

    #[test]
    fn failed_update_and_failed_list_roll_back() {
        let dir = tempfile::tempdir().unwrap();
        let mut store = RecoveryStore::open(dir.path().join("drafts.db")).unwrap();
        let (graph, page, block) = ids();
        let stream = Uuid::new_v4();
        let original = store.put_stream(graph, page, block, stream, 1, "base", 1, "captured", 100).unwrap();
        store.conn.execute_batch(
            "CREATE TEMP TRIGGER fail_capture BEFORE INSERT ON recovery_drafts
             BEGIN SELECT RAISE(ABORT, 'injected capture failure'); END;",
        ).unwrap();
        assert!(store.put_stream(graph, page, block, stream, 2, "base", 1, "uncaptured", 101).is_err());
        let rows = store.list_with_history(graph, 101).unwrap();
        assert_eq!((rows[0].id, rows[0].content.as_str(), rows[0].updated_at), (original.id, "captured", 100));
        store.conn.execute_batch("DROP TRIGGER fail_capture").unwrap();

        // A bad unexpired row fails decoding after DELETE ran: the expired row
        // must still survive because cleanup and the read share a transaction.
        let bad = store.put_stream(graph, page, Uuid::new_v4(), stream, 3, "base", 1, "recent", 100 + RETENTION_SECONDS - 1).unwrap();
        store.conn.execute("UPDATE recovery_drafts SET page_id='invalid' WHERE id=?1", [bad.id.to_string()]).unwrap();
        assert!(store.list_with_history(graph, 100 + RETENTION_SECONDS).is_err());
        let count: i64 = store.conn.query_row("SELECT count(*) FROM recovery_drafts", [], |r| r.get(0)).unwrap();
        assert_eq!(count, 2);
        store.remove(graph, bad.block_id, &[bad.id]).unwrap();
        assert!(store.list_with_history(graph, 100 + RETENTION_SECONDS).unwrap().is_empty());
    }

    #[test]
    fn read_only_and_busy_errors_preserve_capture() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("drafts.db");
        let mut store = RecoveryStore::open(&path).unwrap();
        let (graph, page, block) = ids();
        let stream = Uuid::new_v4();
        let original = store.put_stream(graph, page, block, stream, 1, "base", 1, "captured", 100).unwrap();
        store.conn.pragma_update(None, "query_only", "ON").unwrap();
        assert!(store.put_stream(graph, page, block, stream, 2, "base", 1, "uncaptured", 101).is_err());
        assert!(store.remove(graph, block, &[original.id]).is_err());
        assert!(store.clear(graph, block, stream, 1).is_err());
        assert!(store.list_with_history(graph, 100 + RETENTION_SECONDS).is_err());
        store.conn.pragma_update(None, "query_only", "OFF").unwrap();
        let writer = Connection::open(&path).unwrap();
        writer.execute_batch("BEGIN IMMEDIATE").unwrap();
        let error = store.put_stream(graph, page, block, stream, 2, "base", 1, "blocked", 102).unwrap_err();
        assert!(matches!(error, Error::Database(rusqlite::Error::SqliteFailure(ref e, _))
            if e.code == rusqlite::ErrorCode::DatabaseBusy));
        writer.execute_batch("ROLLBACK").unwrap();
        assert_eq!(store.list_with_history(graph, 103).unwrap()[0].content, "captured");
    }

    #[test]
    fn bounded_sqlite_full_rolls_back_and_reopens() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("drafts.db");
        let (graph, page, block) = ids();
        let stream = Uuid::new_v4();
        let original = {
            let mut store = RecoveryStore::open(&path).unwrap();
            let original = store.put_stream(graph, page, block, stream, 1, "base", 1, "captured", 100).unwrap();
            let pages: i64 = store.conn.pragma_query_value(None, "page_count", |r| r.get(0)).unwrap();
            store.conn.pragma_update(None, "max_page_count", pages + 2).unwrap();
            // Database-local page cap, not disk exhaustion. Allocation is 128 KiB.
            let large = "x".repeat(128 * 1024);
            let error = store.put_stream(graph, page, block, stream, 2, "base", 1, &large, 101).unwrap_err();
            assert!(matches!(error, Error::Database(rusqlite::Error::SqliteFailure(ref e, _))
                if e.code == rusqlite::ErrorCode::DiskFull));
            let rows = store.list_with_history(graph, 102).unwrap();
            assert_eq!(rows.len(), 1);
            assert_eq!((rows[0].id, rows[0].content.as_str(), rows[0].updated_at), (original.id, "captured", 100));
            original
        };
        let mut store = RecoveryStore::open(&path).unwrap();
        assert_eq!(store.list_with_history(graph, 103).unwrap()[0].id, original.id);
        store.put_stream(graph, page, block, stream, 2, "base", 1, "retry", 104).unwrap();
        assert_eq!(store.list_with_history(graph, 105).unwrap()[0].content, "retry");
    }

    #[test]
    fn missing_parent_does_not_create_directories() {
        let dir = tempfile::tempdir().unwrap();
        let parent = dir.path().join("missing");
        assert!(RecoveryStore::open(parent.join("drafts.db")).is_err());
        assert!(!parent.exists());
    }

    #[test]
    fn unknown_version_schema_and_corruption_fail_closed() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("drafts.db");
        drop(RecoveryStore::open(&path).unwrap());
        {
            let conn = Connection::open(&path).unwrap();
            conn.execute_batch("PRAGMA journal_mode=DELETE; PRAGMA user_version=99").unwrap();
        }
        let before = std::fs::read(&path).unwrap();
        assert!(RecoveryStore::open(&path).is_err());
        assert_eq!(std::fs::read(&path).unwrap(), before);
        {
            let conn = Connection::open(&path).unwrap();
            conn.execute_batch("PRAGMA user_version=3; DROP INDEX recovery_drafts_stream").unwrap();
        }
        assert!(RecoveryStore::open(&path).is_err());
        std::fs::write(&path, b"not a SQLite database").unwrap();
        assert!(RecoveryStore::open(&path).is_err());
        assert_eq!(std::fs::read(&path).unwrap(), b"not a SQLite database");
    }

    #[cfg(unix)]
    #[test]
    fn private_files_read_only_open_and_symlink_rejection() {
        use std::os::unix::fs::{symlink, PermissionsExt};

        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("drafts.db");
        let parent_mode = std::fs::metadata(dir.path()).unwrap().permissions().mode();
        let mut store = RecoveryStore::open(&path).unwrap();
        let (graph, page, block) = ids();
        store.put_stream(graph, page, block, Uuid::new_v4(), 1, "base", 1, "captured", 100).unwrap();
        for file in [&path, &dir.path().join("drafts.db-wal"), &dir.path().join("drafts.db-shm")] {
            assert_eq!(std::fs::metadata(file).unwrap().permissions().mode() & 0o777, 0o600);
        }
        assert_eq!(std::fs::metadata(dir.path()).unwrap().permissions().mode(), parent_mode);
        drop(store);
        let link = dir.path().join("link.db");
        symlink(&path, &link).unwrap();
        assert!(RecoveryStore::open(&link).is_err());
        std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o400)).unwrap();
        // The authorized test user is unprivileged; no privileged permission bypass.
        assert!(RecoveryStore::open(&path).is_err());
        std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o644)).unwrap();
        assert!(RecoveryStore::open(&path).is_err());
        assert_eq!(std::fs::metadata(&path).unwrap().permissions().mode() & 0o777, 0o644);
        std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o600)).unwrap();
        assert_eq!(RecoveryStore::open(&path).unwrap().list_with_history(graph, 101).unwrap()[0].content, "captured");
    }
}
