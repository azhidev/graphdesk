use crate::{BlockId, GraphError, JournalTaskPriority, PageId, Result};
use crate::time_tracking::parse_id;

#[derive(uniffi::Record)]
pub struct JournalTaskChangeReceipt {
    pub structure: crate::JournalStructureResult,
    pub undo_serial: Option<u64>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum TaskStatusFilter { Open, Completed, All }

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum TaskPriorityFilter { Any, A, B, C, Unset }

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TaskQuery {
    pub status: TaskStatusFilter,
    pub priority: TaskPriorityFilter,
    pub page: Option<PageId>,
    pub limit: u32,
    pub cursor: Option<String>,
}

impl TryFrom<TaskQuery> for graph_core::TaskQuery {
    type Error = GraphError;

    fn try_from(query: TaskQuery) -> Result<Self> {
        use graph_core::{TaskPriorityFilter as Priority, TaskStatusFilter as Status};
        Ok(Self {
            status: match query.status {
                TaskStatusFilter::Open => Status::Open,
                TaskStatusFilter::Completed => Status::Completed,
                TaskStatusFilter::All => Status::All,
            },
            priority: match query.priority {
                TaskPriorityFilter::Any => Priority::Any,
                TaskPriorityFilter::A => Priority::A,
                TaskPriorityFilter::B => Priority::B,
                TaskPriorityFilter::C => Priority::C,
                TaskPriorityFilter::Unset => Priority::Unset,
            },
            page: query.page.map(|id| parse_id(&id.value)).transpose()?,
            limit: (query.limit as usize).min(graph_core::TASK_PAGE_LIMIT_MAX),
            cursor: query.cursor,
        })
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum TaskDateBasis { JournalDate, TodoConversionDate, BlockCreatedAt }

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TaskAncestor {
    pub id: BlockId,
    pub text: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TaskItem {
    pub id: BlockId,
    pub page_id: PageId,
    pub page_title: String,
    pub journal_date: Option<String>,
    pub content: String,
    pub task_status: String,
    pub priority: Option<JournalTaskPriority>,
    pub effective_date: String,
    pub basis: TaskDateBasis,
    pub approximate: bool,
    pub parent_id: Option<BlockId>,
    pub ancestors: Vec<TaskAncestor>,
    pub ancestors_truncated: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TaskPage {
    pub items: Vec<TaskItem>,
    pub next_cursor: Option<String>,
}

impl From<graph_core::TaskPage> for TaskPage {
    fn from(page: graph_core::TaskPage) -> Self {
        use graph_core::TaskDateBasis as Basis;
        let block_id = |id: uuid::Uuid| BlockId { value: id.to_string() };
        Self {
            items: page.items.into_iter().map(|item| TaskItem {
                id: block_id(item.id),
                page_id: PageId { value: item.page_id.to_string() },
                page_title: item.page_title,
                journal_date: item.journal_date,
                content: item.content,
                task_status: item.task_status,
                priority: item.priority.map(Into::into),
                effective_date: item.effective_date,
                basis: match item.basis {
                    Basis::JournalDate => TaskDateBasis::JournalDate,
                    Basis::TodoConversionDate => TaskDateBasis::TodoConversionDate,
                    Basis::BlockCreatedAt => TaskDateBasis::BlockCreatedAt,
                },
                approximate: item.approximate,
                parent_id: item.parent_id.map(block_id),
                ancestors: item.ancestors.into_iter().map(|ancestor| TaskAncestor {
                    id: block_id(ancestor.id),
                    text: ancestor.text,
                }).collect(),
                ancestors_truncated: item.ancestors_truncated,
            }).collect(),
            next_cursor: page.next_cursor,
        }
    }
}
