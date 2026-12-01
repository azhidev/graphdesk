use crate::{validate_directory, GraphError, NoteSnapshot, Result, SessionId};
use graph_core::recovery::{RecoveryDraft, RecoveryStore};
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
