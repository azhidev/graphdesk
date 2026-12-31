pub mod habits;
use crate::catalog::{fs_result, valid_name, Catalog, Entry, LIMIT};
use crate::drafts::{DraftScope, StoredDraft, StoredJournalDraft, StoredJournalEdit};
use crate::time_tracking::{parse_id, TimeActivityReport, TimeTrackingChange, TimeTrackingSnapshot, TrackedDay};
use crate::{database_exists, validate_directory, BlockSnapshot, GraphError, GraphId,
    GraphSession, NoteSnapshot, Result, FILE_NAME, PAGE_TITLE};
use crate::workspace::{self, JournalHistoryBatch, JournalBlockAction, JournalDropPlacement, JournalStructureResult, JournalTaskPriority, JournalTaskState, WorkspaceOutline, WorkspacePage, WorkspacePageCatalogEntry, WorkspaceRelatedPage};
use graph_core::Graph;
use std::{collections::{HashSet, VecDeque}, fs, io::ErrorKind, path::{Path, PathBuf}, sync::{Arc, LazyLock, Mutex}};
use uuid::Uuid;

const MANAGED: &str = "local-graphs";
const MAX_INACTIVE: usize = 2;
pub(super) struct RootLease(pub(super) PathBuf);
static ROOTS: LazyLock<Mutex<HashSet<PathBuf>>> = LazyLock::new(|| Mutex::new(HashSet::new()));

impl RootLease {
    pub(super) fn acquire(root: &Path) -> Result<Self> {
        validate_directory(root)?;
        let root = fs_result(root.canonicalize())?;
        if !ROOTS.lock().map_err(|_| GraphError::Internal)?.insert(root.clone()) {
            return Err(GraphError::InUse);
        }
        Ok(Self(root))
    }
}

impl Drop for RootLease {
    fn drop(&mut self) {
        ROOTS.lock().unwrap_or_else(|e| e.into_inner()).remove(&self.0);
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SessionId { pub value: String }

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct LocalGraph { pub id: GraphId, pub display_name: String }

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ActiveGraph { pub session_id: SessionId, pub note: NoteSnapshot }

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct LibrarySnapshot {
    pub graphs: Vec<LocalGraph>,
    pub last_graph_id: Option<GraphId>,
    pub active: Option<ActiveGraph>,
}

// Only the editor and its connection survive a switch, never a caller's
// SessionId, note snapshot, save retry intent or recovery scope.
struct Resident {
    id: Uuid,
    #[cfg(unix)]
    file_id: (u64, u64),
    handle: Arc<GraphSession>,
}

impl std::ops::Deref for Resident {
    type Target = GraphSession;
    fn deref(&self) -> &GraphSession { &self.handle }
}

impl Drop for Resident {
    fn drop(&mut self) {
        self.handle.close_session();
    }
}

enum Candidate { New(Resident), Inactive(usize) }

struct Active {
    session: Resident,
    snapshot: ActiveGraph,
    last_base: Option<BlockSnapshot>,
}

struct Library {
    // Drop all connections before releasing the in-process root lease.
    active: Option<Active>,
    inactive: VecDeque<Resident>, // least recently active first
    catalog: Catalog,
    root: RootLease,
}

/// One process-local owner per private directory. Graph and draft operations
/// serialize independently, with shared session activation and revocation.
/// Call this synchronous API from a blocking worker.
#[derive(uniffi::Object)]
pub struct GraphLibrary {
    // A blocked graph write must not delay draft capture. Activation and close
    // revoke this scope under both locks, always in state-then-drafts order.
    drafts: Mutex<Option<DraftScope>>,
    state: Mutex<Option<Library>>,
}

#[uniffi::export]
impl GraphLibrary {
    #[uniffi::constructor]
    pub fn open(private_directory: String) -> Result<Arc<Self>> {
        let root = RootLease::acquire(Path::new(&private_directory))?;
        let catalog = match Catalog::load(&root.0)? {
            Some(catalog) => catalog,
            None => initialize_catalog(&root.0)?,
        };
        Ok(Arc::new(Self {
            state: Mutex::new(Some(Library { active: None, inactive: VecDeque::new(), catalog, root })),
            drafts: Mutex::new(None),
        }))
    }

    pub fn state(&self) -> Result<LibrarySnapshot> {
        self.with_library(|state| Ok(state.snapshot()))
    }

    pub fn open_graph(&self, source: Option<SessionId>, graph_id: GraphId) -> Result<LibrarySnapshot> {
        self.with_library(|state| {
            state.check_source(source.as_ref())?;
            let id = Uuid::parse_str(&graph_id.value).map_err(|_| GraphError::Invalid)?;
            if id.to_string() != graph_id.value {
                return Err(GraphError::Invalid);
            }
            if state.active.as_ref().is_some_and(|active| active.snapshot.note.graph_id == graph_id) {
                return Ok(state.snapshot());
            }
            let entry = state.catalog.entries.iter().find(|entry| entry.id == id).ok_or(GraphError::NotFound)?;
            let path = match entry.slot {
                Some(slot) => {
                    let managed = state.root.0.join(MANAGED);
                    validate_directory(&managed)?;
                    let directory = managed.join(slot.to_string());
                    validate_directory(&directory)?;
                    directory.join(FILE_NAME)
                }
                None => state.root.0.join(FILE_NAME),
            };
            let candidate = if let Some(index) = state.inactive.iter().position(|session| session.id == id) {
                state.inactive[index].validate(&path)?;
                Candidate::Inactive(index)
            } else {
                Candidate::New(Resident::new(&path, id, open_known(&path, id)?, false)?)
            };
            self.activate(state, candidate, state.catalog.clone())
        })
    }

    pub fn create_graph(&self, source: Option<SessionId>, display_name: String) -> Result<LibrarySnapshot> {
        self.with_library(|state| {
            state.check_source(source.as_ref())?;
            let name = display_name.trim().to_owned();
            if !valid_name(&name) || state.catalog.entries.len() >= LIMIT
                || state.catalog.entries.iter().any(|entry| entry.name == name)
            {
                return Err(GraphError::Invalid);
            }
            let slot = Uuid::new_v4();
            let path = reserve_slot(&state.root.0, slot)?;
            let graph = Graph::create(&path)?;
            let id = graph.id()?;
            let candidate = Candidate::New(Resident::new(&path, id, graph, true)?);
            let mut catalog = state.catalog.clone();
            catalog.entries.push(Entry { id, name, slot: Some(slot) });
            self.activate(state, candidate, catalog)
        })
    }

    /// Drop this editor instead of retaining it. Other graphs keep their history.
    pub fn close_graph(&self, source: SessionId) -> Result<LibrarySnapshot> {
        self.with_library(|state| {
            state.check_source(Some(&source))?;
            self.drafts.lock().map_err(|_| GraphError::Internal)?.take();
            state.active.take();
            Ok(state.snapshot())
        })
    }

    pub fn read_note(&self, session: SessionId) -> Result<NoteSnapshot> {
        self.with_library(|state| {
            let active = state.active(&session)?;
            let note = active.session.read_note()?;
            if note.block != active.snapshot.note.block {
                active.last_base = None;
            }
            active.snapshot.note = note.clone();
            Ok(note)
        })
    }

    pub fn save_note(&self, session: SessionId, expected: BlockSnapshot, content: String) -> Result<BlockSnapshot> {
        self.with_library(|state| {
            let active = state.active(&session)?;
            let saved = &active.snapshot.note.block;
            if active.last_base.as_ref() == Some(&expected) && saved.content == content
                && expected.revision.checked_add(1) == Some(saved.revision)
            {
                // The prior intent committed; read back without another write.
                let actual = active.session.read_note()?.block;
                return if &actual == saved { Ok(actual) } else { Err(GraphError::Conflict) };
            }
            let block = active.session.save_note(expected.clone(), content)?;
            active.last_base = Some(expected);
            active.snapshot.note.block = block.clone();
            Ok(block)
        })
    }

    pub fn close_library(&self) {
        let mut state = self.state.lock().unwrap_or_else(|e| e.into_inner());
        self.drafts.lock().unwrap_or_else(|e| e.into_inner()).take();
        state.take();
    }

    pub fn read_daily_template(&self, session: SessionId) -> Result<crate::MobileDailyTemplateConfig> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.daily_template()?.into())
        }))
    }

    pub fn save_daily_template(&self, session: SessionId, expected_revision: i64, enabled: bool,
        today: String, nodes: Vec<crate::MobileDailyTemplateNode>) -> Result<crate::MobileDailyTemplateConfig> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let nodes = nodes.into_iter().map(TryInto::try_into).collect::<Result<Vec<_>>>()?;
            Ok(open.editor.set_daily_template(expected_revision, enabled, &today, nodes)?.into())
        }))
    }

    pub fn journal_template_preview(
        &self, session: SessionId, date: String,
    ) -> Result<crate::MobileJournalTemplatePreview> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.graph().journal_template_snapshot(&date)?.into())
        }))
    }

    /// Submit only final accepted text. Outline reads can fail after commit.
    /// Retry an uncertain result with the original request and preview identity.
    pub fn accept_template_input(
        &self, session: SessionId, input: crate::MobileTemplateFirstInput,
    ) -> Result<JournalStructureResult> {
        use crate::MobileTemplateTarget;
        use graph_core::{TemplateFirstInput, TemplateFirstResult, TemplateTarget};

        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let target = match input.target {
                MobileTemplateTarget::Edit { node_id } => TemplateTarget::Edit { node_id },
                MobileTemplateTarget::Capture { todo } => TemplateTarget::Capture { todo },
            };
            let TemplateFirstResult { page, block, edit } =
                open.editor.accept_template_input(TemplateFirstInput {
                    request_id: parse_id(&input.request_id)?,
                    date: &input.date,
                    expected_page: input.expected_page.as_deref().map(parse_id).transpose()?,
                    expected_config_revision: input.expected_config_revision,
                    target,
                    content: &input.content,
                })?;

            // The session lock cannot prevent a different connection from writing.
            let focus_id = block.id.to_string();
            let revision = edit.revisions.get(&block.id).ok_or(GraphError::Conflict)?;
            let outline = workspace::outline(&open.editor, page)?;
            let row = outline.blocks.iter().find(|row| row.id == focus_id)
                .ok_or(GraphError::Conflict)?;
            if edit.focus_id != Some(block.id)
                || row.revision != *revision
                || row.content != block.content
                || row.task_status != block.task_status
                || row.parent_id != block.parent_id.map(|id| id.to_string())
            {
                return Err(GraphError::Conflict);
            }
            Ok(JournalStructureResult { outline, focus_id })
        }))
    }

    pub fn workspace_pages(&self, session: SessionId) -> Result<Vec<WorkspacePage>> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.graph().pages()?.into_iter().map(Into::into).collect())
        }))
    }

    pub fn workspace_page_catalog(&self, session: SessionId) -> Result<Vec<WorkspacePageCatalogEntry>> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let graph = open.editor.graph();
            Ok(workspace::page_catalog(graph.pages()?, &graph.page_timestamps()?))
        }))
    }

    pub fn workspace_tasks(&self, session: SessionId, query: crate::TaskQuery) -> Result<crate::TaskPage> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let query = graph_core::TaskQuery::try_from(query)?;
            Ok(open.editor.graph().query_tasks(&query)?.into())
        }))
    }

    /// Reading an empty day leaves the graph untouched.
    pub fn workspace_journal(&self, session: SessionId, date: String) -> Result<Option<WorkspaceOutline>> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            open.editor.find_journal(&date)?
                .map(|page| workspace::outline(&open.editor, page)).transpose()
        }))
    }

    pub fn workspace_journal_history(&self, session: SessionId, before: String) -> Result<JournalHistoryBatch> {
        const BATCH_SIZE: u32 = 4;
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let pages = open.editor.graph().previous_journals(&before, BATCH_SIZE + 1)?;
            let has_more = pages.len() > BATCH_SIZE as usize;
            let outlines = pages.into_iter().take(BATCH_SIZE as usize)
                .map(|page| workspace::outline(&open.editor, page)).collect::<Result<_>>()?;
            Ok(JournalHistoryBatch { outlines, has_more })
        }))
    }

    pub fn workspace_block_search(&self, session: SessionId, phrase: String) -> Result<Vec<crate::WorkspaceBlockHit>> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            if phrase.len() > 4096 { return Err(GraphError::Invalid); }
            Ok(open.editor.graph().block_previews(&phrase)?.into_iter().map(|hit| crate::WorkspaceBlockHit {
                page_id: hit.page_id.to_string(), block_id: hit.id.to_string(), preview: hit.text,
            }).collect())
        }))
    }

    pub fn workspace_has_related_pages(&self, session: SessionId, id: String) -> Result<bool> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.graph().has_external_links_to(parse_id(&id)?)?)
        }))
    }

    pub fn workspace_page(&self, session: SessionId, id: String) -> Result<WorkspaceOutline> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let id = parse_id(&id)?;
            let page = open.editor.graph().page_by_id(id)?.ok_or(GraphError::NotFound)?;
            workspace::outline(&open.editor, page)
        }))
    }

    /// Grouped incoming links for the compact Related Pages section. This is
    /// loaded only when expanded; it never walks journal history.
    pub fn workspace_related_pages(&self, session: SessionId, id: String) -> Result<Vec<WorkspaceRelatedPage>> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            workspace::related_pages(open.editor.graph(), parse_id(&id)?)
        }))
    }

    /// Strict descendants of one related source block, fetched only when its
    /// nested preview is expanded. Siblings keep original position ordering.
    pub fn workspace_related_block_descendants(
        &self, session: SessionId, id: String,
    ) -> Result<Vec<crate::WorkspaceRelatedBlock>> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            workspace::related_block_descendants(open.editor.graph(), parse_id(&id)?)
        }))
    }

    /// Complete pages strictly below a slash-separated page path.
    pub fn workspace_page_descendants(&self, session: SessionId, id: String) -> Result<Vec<WorkspacePage>> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.graph().page_descendants(parse_id(&id)?)?.into_iter().map(Into::into).collect())
        }))
    }

    /// Rename one page or slash-separated subtree atomically and rewrite parsed
    /// inline references in the active graph. Cached open-note metadata follows
    /// the renamed page so later session validation remains consistent.
    pub fn rename_workspace_page(&self, session: SessionId, id: String, title: String) -> Result<WorkspacePage> {
        self.with_library(|state| {
            let active = state.active(&session)?;
            let page_id = parse_id(&id)?;
            let renamed = active.session.with_open(|open| {
                let renamed = open.editor.rename_page(page_id, &title)?;
                if open.page.id == renamed.id {
                    open.page = renamed.clone();
                }
                Ok(renamed)
            })?;
            if active.snapshot.note.page_id.value == page_id.to_string() {
                let note = active.session.read_note()?;
                if note.block != active.snapshot.note.block { active.last_base = None; }
                active.snapshot.note = note;
            }
            Ok(renamed.into())
        })
    }

    pub fn ensure_workspace_journal(&self, session: SessionId, date: String) -> Result<WorkspacePage> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.journal(&date)?.into())
        }))
    }

    /// Resolve a valid ISO or localized journal-day label to its canonical
    /// Gregorian civil day for UI guards. Pure: no graph state is touched.
    pub fn parse_journal_date_label(&self, label: String) -> Option<String> {
        graph_core::parse_journal_date_label(&label)
    }

    /// Create an ordinary page for a typed `[[title]]` link. Empty titles are
    /// rejected by the core; an existing page is never silently reused.
    pub fn create_workspace_page(&self, session: SessionId, title: String) -> Result<WorkspacePage> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.create_page(&title)?.into())
        }))
    }

    /// Materialize missing legacy slash-path ancestors for an explicit open.
    /// Existing pages and complete paths are returned unchanged without writes.
    pub fn ensure_workspace_page_path(&self, session: SessionId, title: String) -> Result<WorkspacePage> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.ensure_page_path(&title)?.into())
        }))
    }

    pub fn append_journal_block(&self, session: SessionId, date: String, id: String, content: String, todo: bool) -> Result<()> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            open.editor.submit_note_with_todo(&date, parse_id(&id)?, &content, todo)?;
            Ok(())
        }))
    }

    pub fn read_time_tracking(&self, session: SessionId, history_offset: u32) -> Result<TimeTrackingSnapshot> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.graph().read_time_tracking(history_offset)?.into())
        }))
    }

    pub fn read_time_report(&self, session: SessionId, boundaries: Vec<i64>) -> Result<Vec<TimeActivityReport>> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.graph().read_time_report(&boundaries)?.into_iter().map(Into::into).collect())
        }))
    }

    pub fn read_tracked_day(&self, session: SessionId, day_start: i64, day_end: i64, details: bool) -> Result<TrackedDay> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.graph().read_tracked_day(day_start, day_end, details)?.into())
        }))
    }

    /// Retry with the same request ID and payload. The response is the current
    /// first page, not a potentially stale snapshot from the original write.
    pub fn write_time_tracking(&self, session: SessionId, request_id: String, change: TimeTrackingChange) -> Result<TimeTrackingSnapshot> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            Ok(open.editor.write_time_tracking(parse_id(&request_id)?, change.try_into()?)?.into())
        }))
    }

    pub fn start_journal_line(&self, session: SessionId, date: String, id: String) -> Result<JournalStructureResult> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let started = if date.starts_with("page:") {
                let page = open.edit_page(&date)?;
                open.editor.start_page_block(page.id, parse_id(&id)?)?
            } else {
                open.editor.start_journal_block(&date, parse_id(&id)?)?
            };
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, started.page)?,
                focus_id: started.block.id.to_string(),
            })
        }))
    }

    pub fn change_journal_structure(
        &self, session: SessionId, date: String, block_id: String, action: JournalBlockAction,
    ) -> Result<JournalStructureResult> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let id = parse_id(&block_id)?;
            let page = open.edit_page(&date)?;
            let action = match action {
                JournalBlockAction::Indent => graph_core::EditAction::Indent { id },
                JournalBlockAction::Outdent => graph_core::EditAction::Outdent { id },
                JournalBlockAction::MoveUp => graph_core::EditAction::Reorder { id, direction: -1 },
                JournalBlockAction::MoveDown => graph_core::EditAction::Reorder { id, direction: 1 },
                JournalBlockAction::InsertAfter => graph_core::EditAction::InsertAfter { id },
                JournalBlockAction::InsertBefore => graph_core::EditAction::InsertBefore { id },
                JournalBlockAction::RemoveEmpty => graph_core::EditAction::RemoveEmpty { id },
            };
            let receipt = open.editor.apply(page.id, action, None)?;
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, page)?,
                focus_id: receipt.focus_id.unwrap_or(id).to_string(),
            })
        }))
    }

    /// Split a block at UTF-16 offsets. The original keeps the prefix and
    /// existing children/metadata; the focused sibling receives the suffix.
    pub fn split_journal_block(
        &self, session: SessionId, date: String, block_id: String, start: u32, end: u32,
    ) -> Result<JournalStructureResult> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let id = parse_id(&block_id)?;
            let page = open.edit_page(&date)?;
            let receipt = open.editor.apply(page.id, graph_core::EditAction::Split {
                id,
                start: start as usize,
                end: end as usize,
            }, None)?;
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, page)?,
                focus_id: receipt.focus_id.unwrap_or(id).to_string(),
            })
        }))
    }

    pub fn undo_journal_change(&self, session: SessionId, date: String) -> Result<JournalStructureResult> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let page = open.edit_page(&date)?;
            let receipt = open.editor.history(page.id, false)?;
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, page)?,
                focus_id: receipt.focus_id.map(|id| id.to_string()).unwrap_or_default(),
            })
        }))
    }

    pub fn redo_journal_change(&self, session: SessionId, date: String) -> Result<JournalStructureResult> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let page = open.edit_page(&date)?;
            let receipt = open.editor.history(page.id, true)?;
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, page)?,
                focus_id: receipt.focus_id.map(|id| id.to_string()).unwrap_or_default(),
            })
        }))
    }

    pub fn reorder_journal_siblings(
        &self, session: SessionId, date: String, ids: Vec<String>, before: Option<String>,
    ) -> Result<JournalStructureResult> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let page = open.edit_page(&date)?;
            let ids = ids.iter().map(|id| parse_id(id)).collect::<Result<Vec<_>>>()?;
            let before = before.as_deref().map(parse_id).transpose()?;
            let receipt = open.editor.apply(page.id, graph_core::EditAction::ReorderSiblings { ids, before }, None)?;
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, page)?,
                focus_id: receipt.focus_id.ok_or(GraphError::Internal)?.to_string(),
            })
        }))
    }

    pub fn change_journal_indent(
        &self, session: SessionId, date: String, ids: Vec<String>, increase: bool,
    ) -> Result<JournalStructureResult> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let page = open.edit_page(&date)?;
            let ids = ids.iter().map(|id| parse_id(id)).collect::<Result<Vec<_>>>()?;
            let receipt = open.editor.apply(page.id, graph_core::EditAction::ChangeIndent { ids, increase }, None)?;
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, page)?,
                focus_id: receipt.focus_id.ok_or(GraphError::Internal)?.to_string(),
            })
        }))
    }

    pub fn move_journal_subtrees(
        &self, session: SessionId, date: String, ids: Vec<String>, target: String, placement: JournalDropPlacement,
    ) -> Result<JournalStructureResult> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let page = open.edit_page(&date)?;
            let ids = ids.iter().map(|id| parse_id(id)).collect::<Result<Vec<_>>>()?;
            let action = graph_core::EditAction::MoveSubtrees {
                ids, target: parse_id(&target)?, placement: placement.into(),
            };
            let receipt = open.editor.apply(page.id, action, None)?;
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, page)?,
                focus_id: receipt.focus_id.ok_or(GraphError::Internal)?.to_string(),
            })
        }))
    }

    pub fn set_journal_todo(
        &self, session: SessionId, date: String, block_id: String, enabled: bool,
    ) -> Result<JournalStructureResult> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            use graph_core::TaskStatus;
            workspace::set_task_status(&mut open.editor, &date, parse_id(&block_id)?, |current| {
                // A repeated removal cannot unset a later state.
                if enabled { Some(TaskStatus::Todo) } else {
                    current.filter(|status| !matches!(status, TaskStatus::Todo))
                }
            })
        }))
    }

    pub fn set_journal_task_state(
        &self, session: SessionId, date: String, block_id: String, state: JournalTaskState,
    ) -> Result<JournalStructureResult> {
        self.with_library(|library| library.active(&session)?.session.with_open(|open| {
            let status = match state {
                JournalTaskState::Todo => graph_core::TaskStatus::Todo,
                JournalTaskState::Done => graph_core::TaskStatus::Done,
            };
            workspace::set_task_status(&mut open.editor, &date, parse_id(&block_id)?, |_| Some(status))
        }))
    }

    pub fn change_journal_task_status(
        &self, session: SessionId, date: String, block_id: String, expected: Option<String>, status: Option<String>,
    ) -> Result<JournalStructureResult> {
        self.change_task_status(session, date, block_id, expected, status, None)
    }

    /// Android supplies the local Gregorian conversion day independently of the edit scope.
    pub fn change_journal_task_status_with_date(
        &self, session: SessionId, scope: String, block_id: String, expected: Option<String>,
        status: Option<String>, conversion_date: String,
    ) -> Result<JournalStructureResult> {
        self.change_task_status(session, scope, block_id, expected, status, Some(conversion_date))
    }

    pub fn change_journal_task_status_with_date_tracked(
        &self, session: SessionId, scope: String, block_id: String, expected: Option<String>,
        status: Option<String>, conversion_date: String,
    ) -> Result<crate::JournalTaskChangeReceipt> {
        self.with_library(|library| library.active(&session)?.session.with_open(|open| {
            let id = parse_id(&block_id)?;
            let page = open.edit_page(&scope)?;
            let expected = workspace::parse_task_status(expected.as_deref())?;
            let status = workspace::parse_task_status(status.as_deref())?;
            let (_, undo_serial) = open.editor.apply_tracked_task_with_date(
                page.id, id, expected, status, conversion_date,
            )?;
            Ok(crate::JournalTaskChangeReceipt {
                structure: JournalStructureResult {
                    outline: workspace::outline(&open.editor, page)?,
                    focus_id: id.to_string(),
                },
                undo_serial,
            })
        }))
    }

    pub fn undo_journal_task_change(
        &self, session: SessionId, scope: String, block_id: String, serial: u64,
    ) -> Result<JournalStructureResult> {
        self.with_library(|library| library.active(&session)?.session.with_open(|open| {
            let id = parse_id(&block_id)?;
            let page = open.edit_page(&scope)?;
            let receipt = open.editor.undo_task_change(page.id, id, serial)?;
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, page)?,
                focus_id: receipt.focus_id.unwrap_or(id).to_string(),
            })
        }))
    }

    pub fn set_journal_task_priority(
        &self, session: SessionId, date: String, block_id: String, priority: Option<JournalTaskPriority>,
    ) -> Result<JournalStructureResult> {
        self.with_library(|library| library.active(&session)?.session.with_open(|open| {
            let id = parse_id(&block_id)?;
            let page = open.edit_page(&date)?;
            open.editor.apply(page.id, graph_core::EditAction::SetTaskPriority {
                id, priority: priority.map(Into::into),
            }, None)?;
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, page)?,
                focus_id: id.to_string(),
            })
        }))
    }

    pub fn save_journal_edit(&self, session: SessionId, date: String, base: BlockSnapshot, content: String) -> Result<BlockSnapshot> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| {
            let id = parse_id(&base.id.value)?;
            if base.revision < 0 || base.content == content {
                return Err(GraphError::Invalid);
            }
            let page = open.edit_page(&date)?;
            let previous = open.editor.note_state(id)?;
            let actual = previous.block.filter(|block| block.page_id == page.id).ok_or(GraphError::NotFound)?;
            if let Some(revision) = previous.revision {
                if Some(revision) == base.revision.checked_add(1) && actual.content == content {
                    return Ok(BlockSnapshot { content, revision, ..base });
                }
            }
            let saved = open.editor.apply(page.id, graph_core::EditAction::SaveText {
                id, expected: base.content, revision: base.revision, content: content.clone(),
            }, None)?;
            Ok(BlockSnapshot { id: base.id, content, revision: *saved.revisions.get(&id).ok_or(GraphError::Internal)? })
        }))
    }

    pub fn capture_journal_edit(&self, session: SessionId, page_id: String, base: BlockSnapshot, content: String) -> Result<StoredJournalEdit> {
        self.with_drafts(&session, |scope| {
            scope.put_journal_edit(parse_id(&page_id)?, parse_id(&base.id.value)?, &base, &content)
        })
    }

    pub fn list_journal_edits(&self, session: SessionId) -> Result<Vec<StoredJournalEdit>> {
        self.with_library(|state| {
            let active = state.active(&session)?;
            self.with_drafts(&session, |scope| active.session.with_open(|open| {
                let pending = scope.journal_edits()?;
                if pending.is_empty() { return Ok(Vec::new()); }
                let dates: std::collections::HashMap<_, _> = open.editor.graph().pages()?.into_iter()
                    .filter(|page| page.id != open.page.id)
                    .map(|page| (page.id, page.journal_date.unwrap_or_else(|| format!("page:{}", page.id))))
                    .collect();
                let mut edits = Vec::new();
                for edit in pending {
                    let date = dates.get(&edit.page_id).cloned();
                    let current = open.editor.note_state(edit.block_id)?;
                    let block = current.block.as_ref().filter(|block| date.is_some() && block.page_id == edit.page_id);
                    if let Some(block) = block {
                        let already_stored = current.revision == edit.revision.checked_add(1)
                            || (current.revision == Some(edit.revision) && edit.base == edit.content);
                        if block.content == edit.content && already_stored {
                            scope.remove_journal_edit(edit.id, &edit.content, edit.updated_at)?;
                            continue;
                        }
                    }
                    let covers_base = block.is_some_and(|block| block.content == edit.base)
                        && current.revision == Some(edit.revision);
                    let mut record = StoredJournalEdit::from(edit);
                    record.date = date;
                    record.conflict = !covers_base;
                    edits.push(record);
                }
                Ok(edits)
            }))
        })
    }

    pub fn discard_journal_edit(&self, session: SessionId, edit: StoredJournalEdit) -> Result<()> {
        self.with_drafts(&session, |scope| scope.remove_journal_edit(parse_id(&edit.id)?, &edit.content, edit.updated_at))
    }

    pub fn capture_journal_draft(&self, session: SessionId, id: String, date: String, content: String, todo: bool) -> Result<StoredJournalDraft> {
        self.with_drafts(&session, |scope| scope.put_journal(parse_id(&id)?, &date, &content, todo))
    }

    pub fn list_journal_drafts(&self, session: SessionId) -> Result<Vec<StoredJournalDraft>> {
        self.with_library(|state| {
            let active = state.active(&session)?;
            // Activation takes the library lock before recovery. Use the same
            // order while reconciling cleanup after an acknowledged graph write.
            self.with_drafts(&session, |scope| active.session.with_open(|open| {
                let mut drafts = Vec::new();
                for note in scope.journal_notes()? {
                    let stored = open.editor.note_state(note.block_id)?;
                    let matches_initial = if let (Some(0), Some(block)) = (stored.revision, stored.block.as_ref()) {
                        block.content == note.content && block.parent_id.is_none()
                            && open.editor.find_journal(&note.journal_date)?.is_some_and(|page| page.id == block.page_id)
                    } else {
                        false
                    };
                    let todo_confirmed = !note.todo || stored.block.as_ref()
                        .is_some_and(|block| block.task_status.as_deref() == Some("todo"));
                    // A Todo draft is only reconciled after the block itself has Todo
                    // state. An exact initial block without it is resumable by ID.
                    let resumable_todo = matches_initial && note.todo
                        && stored.block.as_ref().is_some_and(|block| block.task_status.is_none());
                    if (matches_initial && todo_confirmed) || note.content.is_empty() && stored.revision.is_none() {
                        scope.remove_journal(note.id, note.version)?;
                        continue;
                    }
                    let mut draft = StoredJournalDraft::from(note);
                    draft.conflict = (stored.revision.is_some() || stored.block.is_some()) && !resumable_todo;
                    drafts.push(draft);
                }
                Ok(drafts)
            }))
        })
    }

    pub fn discard_journal_draft(&self, session: SessionId, id: String, version: i64) -> Result<()> {
        self.with_drafts(&session, |scope| scope.remove_journal(parse_id(&id)?, version))
    }

    pub fn capture_draft(&self, session: SessionId, expected: BlockSnapshot, content: String) -> Result<StoredDraft> {
        self.with_drafts(&session, |scope| {
            if expected.id.value != scope.block.to_string() || content == expected.content {
                return Err(GraphError::Invalid);
            }
            scope.put(&expected.content, expected.revision, &content)
        })
    }

    pub fn list_drafts(&self, session: SessionId) -> Result<Vec<StoredDraft>> {
        self.with_drafts(&session, DraftScope::list)
    }

    pub fn discard_draft(&self, session: SessionId, draft: StoredDraft) -> Result<()> {
        self.with_drafts(&session, |scope| scope.remove(draft))
    }
}

impl GraphLibrary {
    fn activate(&self, state: &mut Library, candidate: Candidate, mut catalog: Catalog) -> Result<LibrarySnapshot> {
        // Borrow until publication succeeds. The library lock keeps the LRU
        // index stable, including while waiting for the draft lock.
        let session = match &candidate {
            Candidate::New(session) => session,
            Candidate::Inactive(index) => &state.inactive[*index],
        };
        let note = session.read_note()?;
        let session_id = SessionId { value: Uuid::new_v4().to_string() };
        let scope = DraftScope::new(&state.root.0, session_id.clone(), &note)?;
        let mut drafts = self.drafts.lock().map_err(|_| GraphError::Internal)?;
        catalog.last = Some(session.id);
        catalog.save(&state.root.0)?;
        let session = match candidate {
            Candidate::New(session) => session,
            Candidate::Inactive(index) => state.inactive.remove(index).expect("validated under library lock"),
        };
        if let Some(previous) = state.active.take() {
            if state.inactive.len() == MAX_INACTIVE {
                state.inactive.pop_front();
            }
            state.inactive.push_back(previous.session);
        }
        state.catalog = catalog;
        state.active = Some(Active { session, snapshot: ActiveGraph { session_id, note }, last_base: None });
        *drafts = Some(scope);
        Ok(state.snapshot())
    }

    fn with_drafts<T>(&self, session: &SessionId, f: impl FnOnce(&mut DraftScope) -> Result<T>) -> Result<T> {
        let mut drafts = self.drafts.lock().map_err(|_| GraphError::Internal)?;
        let scope = drafts.as_mut().filter(|scope| &scope.session == session)
            .ok_or(GraphError::StaleSession)?;
        f(scope)
    }

    fn change_task_status(
        &self, session: SessionId, scope: String, block_id: String, expected: Option<String>,
        status: Option<String>, conversion_date: Option<String>,
    ) -> Result<JournalStructureResult> {
        use graph_core::EditAction;
        self.with_library(|library| library.active(&session)?.session.with_open(|open| {
            let id = parse_id(&block_id)?;
            let page = open.edit_page(&scope)?;
            let expected = workspace::parse_task_status(expected.as_deref())?;
            let status = workspace::parse_task_status(status.as_deref())?;
            let action = match conversion_date {
                Some(date) => EditAction::TaskWithDate { id, expected, status, date: Some(date) },
                None => EditAction::Task { id, expected, status },
            };
            open.editor.apply(page.id, action, None)?;
            Ok(JournalStructureResult {
                outline: workspace::outline(&open.editor, page)?,
                focus_id: id.to_string(),
            })
        }))
    }

    fn with_library<T>(&self, f: impl FnOnce(&mut Library) -> Result<T>) -> Result<T> {
        let mut state = self.state.lock().map_err(|_| GraphError::Internal)?;
        f(state.as_mut().ok_or(GraphError::Closed)?)
    }
}

impl Library {
    fn check_source(&self, source: Option<&SessionId>) -> Result<()> {
        if self.active.as_ref().map(|active| &active.snapshot.session_id) != source {
            return Err(GraphError::StaleSession);
        }
        Ok(())
    }

    fn active(&mut self, source: &SessionId) -> Result<&mut Active> {
        self.check_source(Some(source))?;
        self.active.as_mut().ok_or(GraphError::StaleSession)
    }

    fn snapshot(&self) -> LibrarySnapshot {
        LibrarySnapshot {
            graphs: self.catalog.entries.iter().map(|entry| LocalGraph {
                id: graph_id(entry.id), display_name: entry.name.clone(),
            }).collect(),
            last_graph_id: self.catalog.last.map(graph_id),
            active: self.active.as_ref().map(|active| active.snapshot.clone()),
        }
    }
}

fn graph_id(id: Uuid) -> GraphId { GraphId { value: id.to_string() } }

#[cfg(unix)]
fn file_id(path: &Path) -> Result<(u64, u64)> {
    use std::os::unix::fs::MetadataExt;
    let metadata = fs_result(fs::symlink_metadata(path))?;
    Ok((metadata.dev(), metadata.ino()))
}

impl Resident {
    fn new(_path: &Path, id: Uuid, graph: Graph, bootstrap: bool) -> Result<Self> {
        Ok(Self {
            id,
            #[cfg(unix)]
            file_id: file_id(_path)?,
            handle: GraphSession::from_graph(graph, bootstrap, None)?,
        })
    }

    fn validate(&self, path: &Path) -> Result<()> {
        if !database_exists(path)? {
            return Err(GraphError::NotFound);
        }
        // On Android, reject even a same-UUID replacement before opening it
        // alongside the retained connection's WAL.
        #[cfg(unix)]
        if file_id(path)? != self.file_id {
            return Err(GraphError::Conflict);
        }
        if Graph::inspect_identity(path, true)? != self.id {
            return Err(GraphError::Conflict);
        }
        self.with_open(|open| {
            let graph = open.editor.graph();
            if graph.id()? != self.id
                || graph.page_by_id(open.page.id)?.as_ref() != Some(&open.page)
                || !matches!(graph.page_blocks(open.page.id)?.as_slice(), [block] if block.id == open.block_id && block.parent_id.is_none())
            {
                return Err(GraphError::Conflict);
            }
            Ok(())
        })
    }
}

fn open_known(path: &Path, expected: Uuid) -> Result<Graph> {
    if !database_exists(path)? {
        return Err(GraphError::NotFound);
    }
    if Graph::inspect_identity(path, false)? != expected {
        return Err(GraphError::Conflict);
    }
    // The previous Android catalog accepted schema 10 only. Allow the new
    // additive migration without broadening support to older catalog schemas.
    Ok(Graph::open_expected_at_least(path, expected, 10)?)
}

fn initialize_catalog(root: &Path) -> Result<Catalog> {
    match fs::symlink_metadata(root.join(MANAGED)) {
        Err(e) if e.kind() == ErrorKind::NotFound => (),
        // A missing catalog with a managed area is not a fresh installation.
        _ => return Err(GraphError::Storage),
    }
    let mut catalog = Catalog::new();
    let path = root.join(FILE_NAME);
    if database_exists(&path)? {
        let id = Graph::inspect_identity(&path, false)?;
        let graph = open_known(&path, id)?;
        GraphSession::from_graph(graph, false, None)?.read_note()?;
        catalog.entries.push(Entry { id, name: PAGE_TITLE.to_owned(), slot: None });
        catalog.last = Some(id);
    }
    catalog.save(root)?;
    Ok(catalog)
}

fn reserve_slot(root: &Path, slot: Uuid) -> Result<PathBuf> {
    let managed = root.join(MANAGED);
    let mut builder = fs::DirBuilder::new();
    #[cfg(unix)]
    {
        use std::os::unix::fs::DirBuilderExt;
        builder.mode(0o700);
    }
    match builder.create(&managed) {
        Ok(()) => (),
        Err(error) if error.kind() == ErrorKind::AlreadyExists => validate_directory(&managed)?,
        Err(_) => return Err(GraphError::Storage),
    }
    let directory = managed.join(slot.to_string());
    fs_result(builder.create(&directory))?; // Exclusive; never reuse a slot.
    Ok(directory.join(FILE_NAME))
}

#[cfg(test)]
mod template_preview_tests;
#[cfg(test)]
mod tests;
