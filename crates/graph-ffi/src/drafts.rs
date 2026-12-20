use crate::{validate_directory, BlockId, BlockSnapshot, GraphError, NoteSnapshot, Result, SessionId};
use graph_core::recovery::{PendingJournalNote, RecoveryDraft, RecoveryStore};
use std::{
    fs,
    io::ErrorKind,
    path::{Path, PathBuf},
    time::{SystemTime, UNIX_EPOCH},
};
use uuid::Uuid;

#[derive(Clone, uniffi::Record)]
pub struct StoredDraft {
    pub id: String,
    pub base: String,
    pub revision: i64,
    pub content: String,
    pub updated_at: i64,
}

impl From<RecoveryDraft> for StoredDraft {
    fn from(draft: RecoveryDraft) -> Self {
        Self {
            id: draft.id.to_string(),
            base: draft.base,
            revision: draft.revision,
            content: draft.content,
            updated_at: draft.updated_at,
        }
    }
}

#[derive(Clone, PartialEq, Eq, uniffi::Record)]
pub struct StoredJournalDraft {
    pub id: String,
    pub date: String,
    pub content: String,
    pub version: i64,
    pub conflict: bool,
    pub todo: bool,
}

impl std::fmt::Debug for StoredJournalDraft {
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        formatter.debug_struct("StoredJournalDraft")
            .field("id", &self.id)
            .field("version", &self.version)
            .field("conflict", &self.conflict)
            .field("todo", &self.todo)
            .finish_non_exhaustive()
    }
}

impl From<PendingJournalNote> for StoredJournalDraft {
    fn from(note: PendingJournalNote) -> Self {
        Self {
            id: note.id.to_string(),
            date: note.journal_date,
            content: note.content,
            version: note.version,
            conflict: false,
            todo: note.todo,
        }
    }
}

#[derive(Clone, PartialEq, Eq, uniffi::Record)]
pub struct StoredJournalEdit {
    pub id: String,
    pub page_id: String,
    pub date: Option<String>,
    pub base: BlockSnapshot,
    pub content: String,
    pub updated_at: i64,
    pub conflict: bool,
}

impl From<RecoveryDraft> for StoredJournalEdit {
    fn from(draft: RecoveryDraft) -> Self {
        Self {
            id: draft.id.to_string(),
            page_id: draft.page_id.to_string(),
            date: None,
            base: BlockSnapshot {
                id: BlockId { value: draft.block_id.to_string() },
                content: draft.base,
                revision: draft.revision,
            },
            content: draft.content,
            updated_at: draft.updated_at,
            conflict: false,
        }
    }
}

pub(super) struct DraftScope {
    pub session: SessionId,
    root: PathBuf,
    graph: Uuid,
    page: Uuid,
    pub block: Uuid,
    store: Option<RecoveryStore>,
}

impl DraftScope {
    pub fn new(root: &Path, session: SessionId, note: &NoteSnapshot) -> Result<Self> {
        let parse = |value: &str| Uuid::parse_str(value).map_err(|_| GraphError::Internal);
        Ok(Self {
            session,
            root: root.join("recovery"),
            graph: parse(&note.graph_id.value)?,
            page: parse(&note.page_id.value)?,
            block: parse(&note.block.id.value)?,
            store: None,
        })
    }

    pub fn put(&mut self, base: &str, revision: i64, content: &str) -> Result<StoredDraft> {
        let (graph, page, block) = (self.graph, self.page, self.block);
        Ok(self.store()?.put_with_fresh_id(graph, page, block, base, revision, content, now())?.into())
    }

    pub fn list(&mut self) -> Result<Vec<StoredDraft>> {
        let (graph, page, block) = (self.graph, self.page, self.block);
        Ok(self.store()?.list(graph, now())?
            .into_iter()
            .filter(|draft| draft.page_id == page && draft.block_id == block)
            .map(StoredDraft::from)
            .collect())
    }

    pub fn remove(&mut self, draft: StoredDraft) -> Result<()> {
        let id = Uuid::parse_str(&draft.id).map_err(|_| GraphError::Invalid)?;
        let (graph, page, block) = (self.graph, self.page, self.block);
        let store = self.store()?;
        if let Some(current) = store.list(graph, now())?.into_iter().find(|item| item.id == id) {
            if current.page_id != page || current.block_id != block
                || current.base != draft.base || current.revision != draft.revision
            {
                return Err(GraphError::Conflict);
            }
        }
        Ok(store.remove_matching(graph, id, &draft.content, draft.updated_at)?)
    }

    pub fn put_journal(&mut self, id: Uuid, date: &str, content: &str, todo: bool) -> Result<StoredJournalDraft> {
        let graph = self.graph;
        Ok(self.store()?.note_put(graph, id, id, date, content, todo, now())?.into())
    }

    pub fn journal_notes(&mut self) -> Result<Vec<PendingJournalNote>> {
        let graph = self.graph;
        Ok(self.store()?.notes(graph, now())?)
    }

    pub fn remove_journal(&mut self, id: Uuid, version: i64) -> Result<()> {
        let graph = self.graph;
        Ok(self.store()?.note_remove(graph, id, version)?)
    }

    pub fn put_journal_edit(&mut self, page: Uuid, block: Uuid, base: &BlockSnapshot, content: &str) -> Result<StoredJournalEdit> {
        if page == self.page || block == self.block {
            return Err(GraphError::Invalid);
        }
        let graph = self.graph;
        Ok(self.store()?.put_with_fresh_id(graph, page, block, &base.content, base.revision, content, now())?.into())
    }

    pub fn journal_edits(&mut self) -> Result<Vec<RecoveryDraft>> {
        let (graph, page) = (self.graph, self.page);
        Ok(self.store()?.list(graph, now())?.into_iter().filter(|draft| draft.page_id != page).collect())
    }

    pub fn remove_journal_edit(&mut self, id: Uuid, content: &str, updated_at: i64) -> Result<()> {
        let (graph, page) = (self.graph, self.page);
        let store = self.store()?;
        if store.list(graph, now())?.iter().any(|draft| draft.id == id && draft.page_id == page) {
            return Err(GraphError::Conflict);
        }
        Ok(store.remove_matching(graph, id, content, updated_at)?)
    }

    fn store(&mut self) -> Result<&mut RecoveryStore> {
        if self.store.is_none() {
            let mut builder = fs::DirBuilder::new();
            #[cfg(unix)]
            {
                use std::os::unix::fs::DirBuilderExt;
                builder.mode(0o700);
            }
            match builder.create(&self.root) {
                Ok(()) => (),
                Err(error) if error.kind() == ErrorKind::AlreadyExists => validate_directory(&self.root)?,
                Err(_) => return Err(GraphError::Storage),
            }
            self.store = Some(RecoveryStore::open(self.root.join(format!("{}.sqlite3", self.graph)))?);
        }
        self.store.as_mut().ok_or(GraphError::Internal)
    }
}

fn now() -> i64 {
    SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_secs() as i64
}
