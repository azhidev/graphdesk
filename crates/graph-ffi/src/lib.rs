//! Private local graphs and a disposable one-note workflow; no arbitrary file
//! picker or SQL API. The host supplies its trusted, app-private directory.

mod daily_template;
pub use daily_template::{
    MobileBlockPresentation, MobileDailyTemplateConfig, MobileDailyTemplateNode,
    MobileJournalTemplateDisposition, MobileJournalTemplatePreview, MobileTemplateFirstInput,
    MobileTemplateTarget,
};
mod catalog;
mod library;
mod drafts;
mod tasks;
mod time_tracking;
mod workspace;
pub use tasks::{JournalTaskChangeReceipt, TaskAncestor, TaskDateBasis, TaskItem, TaskPage, TaskPriorityFilter,
    TaskQuery, TaskStatusFilter};
pub use library::habits::*;
pub use workspace::WorkspaceBlockHit;
pub use drafts::{StoredDraft, StoredJournalDraft, StoredJournalEdit};
pub use library::{ActiveGraph, GraphLibrary, LibrarySnapshot, LocalGraph, SessionId};
pub use time_tracking::{TimeActivityReport, TimeTrackingChange, TimeTrackingSnapshot, TrackedActivity, TrackedDay, TrackedDayInterval, TrackedInterval};

pub use workspace::{JournalBlockAction, JournalDropPlacement, JournalStructureResult, JournalTaskPriority, JournalTaskState, WorkspaceBlock, WorkspaceLink, WorkspaceOutline, WorkspacePage, WorkspacePageCatalogEntry, WorkspaceRelatedBlock, WorkspaceRelatedPage};

use graph_core::{EditAction, Editor, Graph, Page};
use std::fs;
use std::io::ErrorKind;
use std::path::{Component, Path};
use std::sync::{Arc, Mutex};
use uuid::Uuid;

uniffi::setup_scaffolding!();

const FILE_NAME: &str = "graphdesk-foundation.sqlite3";
const PAGE_TITLE: &str = "Android Foundation";

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct GraphId {
    pub value: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PageId {
    pub value: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct BlockId {
    pub value: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct BlockSnapshot {
    pub id: BlockId,
    pub content: String,
    pub revision: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct NoteSnapshot {
    pub graph_id: GraphId,
    pub page_id: PageId,
    pub page_title: String,
    pub block: BlockSnapshot,
}

#[derive(Debug, PartialEq, Eq, thiserror::Error, uniffi::Error)]
pub enum GraphError {
    #[error("Graph storage is unavailable")]
    Storage,
    #[error("Graph schema could not be opened")]
    Migration,
    #[error("Legacy desktop schema 11 is incompatible; keep the original file unchanged")]
    LegacyDesktopSchema,
    #[error("Invalid graph request")]
    Invalid,
    #[error("The note or graph no longer matches the expected state")]
    Conflict,
    #[error("The note was not found")]
    NotFound,
    #[error("The graph session is closed")]
    Closed,
    #[error("The graph session is unavailable")]
    Internal,
    #[error("The active graph session changed")]
    StaleSession,
    #[error("The private graph library is already open")]
    InUse,
    #[error("The end time cannot be before the start time")]
    TimeOrder,
    #[error("This activity already has an open interval")]
    TimeAlreadyRunning,
    #[error("Time cannot be in the future")]
    TimeFuture,
}

impl From<graph_core::Error> for GraphError {
    fn from(value: graph_core::Error) -> Self {
        use graph_core::Error;
        match value {
            Error::Database(_) | Error::Io(_) => Self::Storage,
            Error::Migration(_) => Self::Migration,
            Error::LegacyDesktopSchema => Self::LegacyDesktopSchema,
            Error::Invalid(_) => Self::Invalid,
            Error::Conflict(_) => Self::Conflict,
            Error::NotFound => Self::NotFound,
        }
    }
}

type Result<T> = std::result::Result<T, GraphError>;

/// One connection, shared by reference, with writes and close serialized. All
/// methods are synchronous; the host must call them off its UI thread.
#[derive(uniffi::Object)]
pub struct GraphSession {
    state: Mutex<Option<OpenNote>>,
}

struct OpenNote {
    editor: Editor,
    graph_id: Uuid,
    page: Page,
    block_id: Uuid,
    _legacy_lease: Option<library::RootLease>,
}

#[uniffi::export]
impl GraphSession {
    /// Opens only the fixed database in an existing directory obtained from the
    /// platform. This is a trusted native API, not a sandbox for untrusted paths.
    #[uniffi::constructor]
    pub fn open(private_directory: String) -> Result<Arc<Self>> {
        let lease = library::RootLease::acquire(Path::new(&private_directory))?;
        let path = lease.0.join(FILE_NAME);
        // Once a catalog owns the root, the old standalone API cannot bypass
        // its identity checks or bootstrap a missing legacy graph.
        if regular_file_exists(&lease.0.join(catalog::FILE))? {
            return Err(GraphError::InUse);
        }
        let graph = if database_exists(&path)? {
            let id = Graph::inspect_identity(&path, false)?;
            Graph::open_expected(&path, id, false)?
        } else {
            Graph::create(&path)?
        };
        Self::from_graph(graph, true, Some(lease))
    }

    pub fn read_note(&self) -> Result<NoteSnapshot> {
        self.with_open(OpenNote::read)
    }

    pub fn save_note(&self, expected: BlockSnapshot, content: String) -> Result<BlockSnapshot> {
        self.with_open(|open| open.save(expected, content))
    }

    /// Revokes every reference to this session and drops the connection. Also
    /// safe after a poisoned operation; no further graph calls can use it.
    pub fn close_session(&self) {
        let mut state = self.state.lock().unwrap_or_else(|e| e.into_inner());
        state.take();
    }
}

impl GraphSession {
    fn from_graph(
        mut graph: Graph,
        bootstrap: bool,
        legacy_lease: Option<library::RootLease>,
    ) -> Result<Arc<Self>> {
        let graph_id = graph.id()?;
        // Only initial creation (or the legacy N1 API) may bootstrap. Library
        // preparation of a registered graph never recreates missing entities.
        let pages = graph.pages()?;
        let page = if pages.is_empty() && bootstrap {
            graph.create_page(PAGE_TITLE)?
        } else {
            // The standalone foundation API still accepts only its original
            // fixture. Catalog graphs can also contain real journal and ordinary pages.
            if legacy_lease.is_some() && pages.len() != 1 {
                return Err(GraphError::Conflict);
            }
            pages.into_iter().find(|page| page.title == PAGE_TITLE && page.journal_date.is_none())
                .ok_or(GraphError::Conflict)?
        };
        let block_id = match graph.page_blocks(page.id)?.as_slice() {
            [] if bootstrap => graph.create_block(page.id, None, "")?.id,
            [block] if block.parent_id.is_none() => block.id,
            _ => return Err(GraphError::Conflict),
        };
        Ok(Arc::new(Self {
            state: Mutex::new(Some(OpenNote {
                editor: Editor::new(graph),
                graph_id,
                page,
                block_id,
                _legacy_lease: legacy_lease,
            })),
        }))
    }

    fn with_open<T>(&self, f: impl FnOnce(&mut OpenNote) -> Result<T>) -> Result<T> {
        let mut state = self.state.lock().map_err(|_| GraphError::Internal)?;
        f(state.as_mut().ok_or(GraphError::Closed)?)
    }
}

impl OpenNote {
    fn read(&mut self) -> Result<NoteSnapshot> {
        let state = self.editor.note_state(self.block_id)?;
        let block = state.block.ok_or(GraphError::NotFound)?;
        if block.page_id != self.page.id || block.parent_id.is_some() {
            return Err(GraphError::Conflict);
        }
        Ok(NoteSnapshot {
            graph_id: GraphId {
                value: self.graph_id.to_string(),
            },
            page_id: PageId {
                value: self.page.id.to_string(),
            },
            page_title: self.page.title.clone(),
            block: BlockSnapshot {
                id: BlockId {
                    value: block.id.to_string(),
                },
                content: block.content,
                revision: state.revision.ok_or(GraphError::Internal)?,
            },
        })
    }

    fn save(&mut self, expected: BlockSnapshot, content: String) -> Result<BlockSnapshot> {
        let id = Uuid::parse_str(&expected.id.value).map_err(|_| GraphError::Invalid)?;
        if id.to_string() != expected.id.value || expected.revision < 0 {
            return Err(GraphError::Invalid);
        }
        if id != self.block_id {
            return Err(GraphError::Conflict);
        }
        let receipt = self.editor.apply(
            self.page.id,
            EditAction::SaveText {
                id,
                expected: expected.content,
                revision: expected.revision,
                content: content.clone(),
            },
            None,
        )?;
        Ok(BlockSnapshot {
            id: expected.id,
            content,
            revision: *receipt.revisions.get(&id).ok_or(GraphError::Internal)?,
        })
    }
}

fn validate_directory(directory: &Path) -> Result<()> {
    if !directory.is_absolute()
        || directory.components().any(|c| c == Component::ParentDir)
    {
        return Err(GraphError::Invalid);
    }
    let directory_metadata = fs::symlink_metadata(directory).map_err(|_| GraphError::Storage)?;
    if !directory_metadata.is_dir() {
        return Err(GraphError::Invalid);
    }
    Ok(())
}

fn database_exists(path: &Path) -> Result<bool> {
    let name = path.file_name().and_then(|name| name.to_str()).ok_or(GraphError::Invalid)?;
    let exists = regular_file_exists(path)?;
    for suffix in ["-wal", "-shm", "-journal"] {
        if regular_file_exists(&path.with_file_name(format!("{name}{suffix}")))? && !exists {
            return Err(GraphError::Storage);
        }
    }
    Ok(exists)
}

fn regular_file_exists(path: &Path) -> Result<bool> {
    match fs::symlink_metadata(path) {
        Ok(metadata) if metadata.is_file() => Ok(true),
        Ok(_) => Err(GraphError::Invalid),
        Err(error) if error.kind() == ErrorKind::NotFound => Ok(false),
        Err(_) => Err(GraphError::Storage),
    }
}

#[cfg(test)]
mod tests;
