use crate::{GraphError, Result};
use graph_core::{inline_title_tokens, Editor, Graph, Page, TaskStatus, TaskPriority};
use std::collections::HashMap;

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct WorkspaceBlockHit {
    pub page_id: String,
    pub block_id: String,
    pub preview: String,
}

// Existing journal edit clients send an ISO day. Only the outline editing
// surface additionally accepts a tagged ordinary page, never the legacy note.
impl crate::OpenNote {
    pub(super) fn edit_page(&self, scope: &str) -> Result<Page> {
        if let Some(raw) = scope.strip_prefix("page:") {
            let id = crate::time_tracking::parse_id(raw)?;
            return self.editor.graph().page_by_id(id)?
                .filter(|page| page.id != self.page.id && page.journal_date.is_none())
                .ok_or(GraphError::NotFound);
        }
        self.editor.find_journal(scope)?.ok_or(GraphError::NotFound)
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct WorkspacePage {
    pub id: String,
    pub title: String,
    pub journal_date: Option<String>,
}

impl From<Page> for WorkspacePage {
    fn from(page: Page) -> Self {
        Self { id: page.id.to_string(), title: page.title, journal_date: page.journal_date }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct WorkspaceLink {
    pub start_utf16: u32,
    pub end_utf16: u32,
    pub page_id: String,
    pub journal_date: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct WorkspaceBlock {
    pub id: String,
    pub parent_id: Option<String>,
    pub content: String,
    pub revision: i64,
    pub links: Vec<WorkspaceLink>,
    pub task_status: Option<String>,
    pub task_priority: Option<JournalTaskPriority>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct WorkspaceOutline {
    pub page: WorkspacePage,
    pub blocks: Vec<WorkspaceBlock>,
    pub can_undo: bool,
    pub can_redo: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct WorkspaceRelatedBlock {
    pub id: String,
    pub content: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct WorkspaceRelatedPage {
    pub page: WorkspacePage,
    pub blocks: Vec<WorkspaceRelatedBlock>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct JournalHistoryBatch {
    pub outlines: Vec<WorkspaceOutline>,
    pub has_more: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum JournalTaskState { Todo, Done }

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum JournalTaskPriority { Low, Medium, High }

impl From<TaskPriority> for JournalTaskPriority {
    fn from(priority: TaskPriority) -> Self {
        match priority {
            TaskPriority::Low => Self::Low,
            TaskPriority::Medium => Self::Medium,
            TaskPriority::High => Self::High,
        }
    }
}

impl From<JournalTaskPriority> for TaskPriority {
    fn from(priority: JournalTaskPriority) -> Self {
        match priority {
            JournalTaskPriority::Low => Self::Low,
            JournalTaskPriority::Medium => Self::Medium,
            JournalTaskPriority::High => Self::High,
        }
    }
}

#[derive(Debug, Clone, Copy, uniffi::Enum)]
pub enum JournalBlockAction {
    Indent,
    Outdent,
    MoveUp,
    MoveDown,
    InsertAfter,
    InsertBefore,
    RemoveEmpty,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum JournalDropPlacement { Before, AfterSubtree, Inside }

impl From<JournalDropPlacement> for graph_core::SubtreePlacement {
    fn from(placement: JournalDropPlacement) -> Self {
        match placement {
            JournalDropPlacement::Before => Self::Before,
            JournalDropPlacement::AfterSubtree => Self::AfterSubtree,
            JournalDropPlacement::Inside => Self::Inside,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct JournalStructureResult {
    pub outline: WorkspaceOutline,
    pub focus_id: String,
}

pub(super) fn outline(editor: &Editor, page: Page) -> Result<WorkspaceOutline> {
    let graph = editor.graph();
    let mut bindings = HashMap::<_, HashMap<_, _>>::new();
    for link in graph.inline_references(page.id)? {
        if let Some(target) = link.target_page_id {
            bindings.entry(link.source_block_id).or_default().insert(link.title_key, (target, link.target_journal_date));
        }
    }
    let (blocks, revisions) = graph.text_outline(page.id)?;
    let priorities = graph.task_priorities(page.id)?;
    let blocks = blocks.into_iter().map(|block| {
        let mut links = Vec::new();
        if let Some(targets) = bindings.get(&block.id) {
            let mut last_byte = 0;
            let mut last_utf16 = 0;
            for (span, _, key) in inline_title_tokens(&block.content) {
                if let Some((target, journal_date)) = targets.get(&key) {
                    let start = last_utf16 + block.content[last_byte..span.start].encode_utf16().count();
                    let end = start + block.content[span.clone()].encode_utf16().count();
                    links.push(WorkspaceLink {
                        start_utf16: start.try_into().map_err(|_| GraphError::Invalid)?,
                        end_utf16: end.try_into().map_err(|_| GraphError::Invalid)?,
                        page_id: target.to_string(),
                        journal_date: journal_date.clone(),
                    });
                    last_byte = span.end;
                    last_utf16 = end;
                }
            }
        }
        Ok(WorkspaceBlock {
            id: block.id.to_string(),
            parent_id: block.parent_id.map(|id| id.to_string()),
            content: block.content,
            revision: *revisions.get(&block.id).ok_or(GraphError::Internal)?,
            links,
            task_status: block.task_status,
            task_priority: priorities.get(&block.id).copied().map(Into::into),
        })
    }).collect::<Result<_>>()?;
    let (can_undo, can_redo) = editor.history_state(page.id);
    Ok(WorkspaceOutline { page: page.into(), blocks, can_undo, can_redo })
}

/// Group incoming links by their source page. Self-links are omitted and
/// ordinary pages sort before journal days for compact disclosure.
pub(super) fn related_pages(graph: &Graph, page_id: uuid::Uuid) -> Result<Vec<WorkspaceRelatedPage>> {
    let target = graph.pages()?.into_iter().find(|page| page.id == page_id).ok_or(GraphError::NotFound)?;
    let pages: HashMap<uuid::Uuid, Page> = graph.pages()?.into_iter().map(|page| (page.id, page)).collect();
    let mut sources: std::collections::HashMap<uuid::Uuid, Vec<WorkspaceRelatedBlock>> = HashMap::new();
    for block in graph.incoming_links(target.id)? {
        if block.page_id == target.id { continue; }
        sources.entry(block.page_id).or_default().push(WorkspaceRelatedBlock {
            id: block.id.to_string(),
            content: block.content,
        });
    }
    let mut related: Vec<_> = sources.into_iter().filter_map(|(id, mut blocks)| {
        blocks.sort_by(|a, b| a.id.cmp(&b.id));
        blocks.dedup_by(|a, b| a.id == b.id);
        pages.get(&id).cloned().map(|page| {
            let is_journal = page.journal_date.is_some();
            (is_journal, page.title.to_lowercase(), page, blocks)
        })
    }).collect();
    related.sort_by(|a, b| a.0.cmp(&b.0).then_with(|| a.1.cmp(&b.1)).then_with(|| a.2.id.cmp(&b.2.id)));
    Ok(related.into_iter().map(|(_, _, page, blocks)| WorkspaceRelatedPage {
        page: page.into(),
        blocks,
    }).collect())
}

pub(super) fn set_task_status(
    editor: &mut Editor, date: &str, id: uuid::Uuid, status: impl FnOnce(Option<TaskStatus>) -> Option<TaskStatus>,
) -> Result<JournalStructureResult> {
    let page = editor.find_journal(date)?.ok_or(GraphError::NotFound)?;
    let current = editor.note_state(id)?.block
        .filter(|block| block.page_id == page.id).ok_or(GraphError::NotFound)?;
    let expected = parse_task_status(current.task_status.as_deref())?;
    editor.apply(page.id, graph_core::EditAction::Task { id, expected, status: status(expected) }, None)?;
    Ok(JournalStructureResult { outline: outline(editor, page)?, focus_id: id.to_string() })
}

pub(super) fn parse_task_status(value: Option<&str>) -> Result<Option<TaskStatus>> {
    Ok(match value {
        None => None,
        Some("todo") => Some(TaskStatus::Todo),
        Some("doing") => Some(TaskStatus::Doing),
        Some("done") => Some(TaskStatus::Done),
        Some("cancelled") => Some(TaskStatus::Cancelled),
        Some(_) => return Err(GraphError::Invalid),
    })
}
