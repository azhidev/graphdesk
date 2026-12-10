use crate::{GraphError, Result};
use graph_core::{inline_title_tokens, Graph, Page};
use std::collections::HashMap;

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
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct WorkspaceOutline {
    pub page: WorkspacePage,
    pub blocks: Vec<WorkspaceBlock>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct JournalHistoryBatch {
    pub outlines: Vec<WorkspaceOutline>,
    pub has_more: bool,
}

#[derive(Debug, Clone, Copy, uniffi::Enum)]
pub enum JournalBlockAction {
    Indent,
    Outdent,
    MoveUp,
    MoveDown,
    InsertAfter,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct JournalStructureResult {
    pub outline: WorkspaceOutline,
    pub focus_id: String,
}

pub(super) fn outline(graph: &Graph, page: Page) -> Result<WorkspaceOutline> {
    let mut bindings = HashMap::<_, HashMap<_, _>>::new();
    for link in graph.inline_references(page.id)? {
        if let Some(target) = link.target_page_id {
            bindings.entry(link.source_block_id).or_default().insert(link.title_key, (target, link.target_journal_date));
        }
    }
    let (blocks, revisions) = graph.text_outline(page.id)?;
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
        })
    }).collect::<Result<_>>()?;
    Ok(WorkspaceOutline { page: page.into(), blocks })
}
