use crate::{GraphError, Result};
use graph_core::{inline_title_tokens, Editor, Graph, Page, PageTimestamps, TaskStatus, TaskPriority};
use std::collections::HashMap;
use std::cmp::Ordering;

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

/// Main Pages only. Creation time is stored Unix seconds, independent of journal day.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct WorkspacePageCatalogEntry {
    pub page: WorkspacePage,
    pub created_at: Option<i64>,
}

pub(super) fn page_catalog(
    pages: Vec<Page>,
    timestamps: &HashMap<uuid::Uuid, PageTimestamps>,
) -> Vec<WorkspacePageCatalogEntry> {
    let mut entries: Vec<_> = pages.into_iter().map(|page| WorkspacePageCatalogEntry {
        created_at: timestamps.get(&page.id).map(|metadata| metadata.created_at),
        page: page.into(),
    }).collect();
    entries.sort_unstable_by(|a, b| {
        b.created_at.cmp(&a.created_at).then_with(|| a.page.id.cmp(&b.page.id))
    });
    entries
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
    pub presentation: Option<crate::MobileBlockPresentation>,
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
    pub parent_id: Option<String>,
    pub has_children: bool,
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
    let presentations = graph.block_presentations(page.id)?;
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
            presentation: presentations.get(&block.id).copied().map(Into::into),
        })
    }).collect::<Result<_>>()?;
    let (can_undo, can_redo) = editor.history_state(page.id);
    Ok(WorkspaceOutline { page: page.into(), blocks, can_undo, can_redo })
}

/// Group incoming links by their source page. Self-links are omitted and
/// ordinary pages sort before journal days for compact disclosure. Ordinary
/// pages use newest stored write timestamps first; journal days use canonical
/// date order newest first. Missing timestamps fall back to title/id instead of
/// inventing metadata.
pub(super) fn related_pages(graph: &Graph, page_id: uuid::Uuid) -> Result<Vec<WorkspaceRelatedPage>> {
    let target = graph.pages()?.into_iter().find(|page| page.id == page_id).ok_or(GraphError::NotFound)?;
    let pages: HashMap<uuid::Uuid, Page> = graph.pages()?.into_iter().map(|page| (page.id, page)).collect();
    let timestamps = graph.page_timestamps()?;
    let mut sources: std::collections::HashMap<uuid::Uuid, Vec<WorkspaceRelatedBlock>> = HashMap::new();
    for block in graph.incoming_links(target.id)? {
        if block.page_id == target.id { continue; }
        let has_children = graph.block_has_children(block.id)?;
        sources.entry(block.page_id).or_default().push(WorkspaceRelatedBlock {
            id: block.id.to_string(),
            content: block.content,
            parent_id: block.parent_id.map(|parent| parent.to_string()),
            has_children,
        });
    }
    let mut related: Vec<_> = sources.into_iter().filter_map(|(id, mut blocks)| {
        blocks.sort_by(|a, b| a.id.cmp(&b.id));
        blocks.dedup_by(|a, b| a.id == b.id);
        pages.get(&id).cloned().map(|page| (page, blocks))
    }).collect();
    related.sort_by(|(a, _), (b, _)| related_page_order(
        a, timestamps.get(&a.id), b, timestamps.get(&b.id),
    ));
    Ok(related.into_iter().map(|(page, blocks)| WorkspaceRelatedPage {
        page: page.into(),
        blocks,
    }).collect())
}

pub(super) fn related_block_descendants(
    graph: &Graph, id: uuid::Uuid,
) -> Result<Vec<WorkspaceRelatedBlock>> {
    let descendants = graph.block_descendants(id)?;
    let parents: std::collections::HashSet<uuid::Uuid> = descendants.iter()
        .filter_map(|block| block.parent_id).collect();
    Ok(descendants.into_iter().map(|block| WorkspaceRelatedBlock {
        id: block.id.to_string(),
        content: block.content,
        parent_id: block.parent_id.map(|parent| parent.to_string()),
        has_children: parents.contains(&block.id),
    }).collect())
}

fn related_page_order(
    a: &Page, a_timestamps: Option<&PageTimestamps>,
    b: &Page, b_timestamps: Option<&PageTimestamps>,
) -> Ordering {
    let group = a.journal_date.is_some().cmp(&b.journal_date.is_some());
    if group != Ordering::Equal { return group; }
    let recency = match (a.journal_date.as_deref(), b.journal_date.as_deref()) {
        (Some(a_date), Some(b_date)) => b_date.cmp(a_date),
        _ => b_timestamps.map(timestamp_key).cmp(&a_timestamps.map(timestamp_key)),
    };
    recency
        .then_with(|| a.title.to_lowercase().cmp(&b.title.to_lowercase()))
        .then_with(|| a.id.cmp(&b.id))
}

fn timestamp_key(timestamps: &PageTimestamps) -> (i64, i64) {
    (timestamps.updated_at, timestamps.created_at)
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

#[cfg(test)]
mod tests {
    use super::*;
    use uuid::Uuid;

    fn page(title: &str, journal_date: Option<&str>) -> Page {
        Page { id: Uuid::new_v4(), title: title.into(), journal_date: journal_date.map(Into::into) }
    }

    fn ts(created_at: i64, updated_at: i64) -> PageTimestamps {
        PageTimestamps { created_at, updated_at }
    }

    #[test]
    fn page_catalog_breaks_ties_by_identity_and_keeps_missing_times_last() {
        let mut first = page("Zulu", None);
        first.id = Uuid::from_u128(1);
        let mut second = page("Alpha", None);
        second.id = Uuid::from_u128(2);
        let unknown = page("Unknown", Some("2025-01-01"));
        let recently_created_journal = page("2001-01-01", Some("2001-01-01"));
        let older_edited_later = page("Older", None);
        let timestamps = HashMap::from([
            (first.id, ts(0, 1)), (second.id, ts(0, 99)),
            (recently_created_journal.id, ts(30, 30)), (older_edited_later.id, ts(10, 90)),
        ]);
        let entries = page_catalog(vec![unknown, second, older_edited_later, first, recently_created_journal], &timestamps);
        assert_eq!(entries.iter().map(|entry| (entry.page.title.as_str(), entry.created_at))
            .collect::<Vec<_>>(), [("2001-01-01", Some(30)), ("Older", Some(10)), ("Zulu", Some(0)), ("Alpha", Some(0)), ("Unknown", None)]);
    }

    #[test]
    fn related_page_order_uses_journal_dates_and_newest_ordinary_timestamps() {
        let old_journal = page("2026-12-10", Some("2026-12-10"));
        let new_journal = page("2026-12-12", Some("2026-12-12"));
        let ordinary = page("Note", None);
        assert_eq!(related_page_order(&ordinary, None, &new_journal, None), Ordering::Less);
        assert_eq!(related_page_order(&new_journal, None, &old_journal, None), Ordering::Less);

        let older = ts(100, 100);
        let newer = ts(100, 200);
        assert_eq!(related_page_order(&ordinary, Some(&older), &ordinary, Some(&newer)), Ordering::Greater);
        let earlier_created = ts(50, 200);
        let later_created = ts(80, 200);
        assert_eq!(related_page_order(&ordinary, Some(&earlier_created), &ordinary, Some(&later_created)), Ordering::Greater);
        assert_eq!(related_page_order(&ordinary, None, &ordinary, Some(&older)), Ordering::Greater);
        assert_eq!(related_page_order(&ordinary, Some(&older), &ordinary, None), Ordering::Less);
    }

    #[test]
    fn related_page_order_falls_back_to_title_then_id_without_timestamps() {
        let alpha = page("alpha", None);
        let beta = page("Beta", None);
        assert_eq!(related_page_order(&alpha, None, &beta, None), Ordering::Less);
        let left = page("same", None);
        let right = page("same", None);
        assert_eq!(related_page_order(&left, None, &right, None), left.id.cmp(&right.id));
    }
}
