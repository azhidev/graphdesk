use serde::{Deserialize, Serialize};
use uuid::Uuid;

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct Page {
    pub id: Uuid,
    pub title: String,
    pub journal_date: Option<String>,
}

/// Existing `pages` row write timestamps in Unix seconds. Kept separate from
/// [Page] so page payloads and storage schemas remain unchanged.
#[derive(Debug, Clone, Copy, Serialize, PartialEq, Eq)]
pub struct PageTimestamps {
    pub created_at: i64,
    pub updated_at: i64,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct Block {
    pub id: Uuid,
    pub page_id: Uuid,
    pub parent_id: Option<Uuid>,
    pub position: i64,
    pub content: String,
    pub task_status: Option<String>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum TaskStatus { Todo, Doing, Done, Cancelled }

impl TaskStatus {
    pub(crate) fn as_str(self) -> &'static str {
        match self { Self::Todo => "todo", Self::Doing => "doing", Self::Done => "done", Self::Cancelled => "cancelled" }
    }
}

/// Stored as a JSON string in the existing "priority" block property.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum TaskPriority { Low, Medium, High }

#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum TaskFilter { Active, Todo, Doing, Done }

impl TaskFilter {
    pub(crate) fn statuses(self) -> (&'static str, &'static str) {
        match self {
            Self::Active => ("todo", "doing"),
            Self::Todo => ("todo", "todo"),
            Self::Doing => ("doing", "doing"),
            Self::Done => ("done", "done"),
        }
    }
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct TaskHit {
    pub id: Uuid,
    pub page_id: Uuid,
    pub page_title: String,
    pub content: String,
    pub task_status: String,
}

/// Unified Tasks query status scope. The default is open TODO tasks only.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum TaskStatusFilter {
    #[default]
    Open,
    Completed,
    All,
}

/// Unified Tasks priority filter over the existing persisted JSON priority.
/// `A`, `B`, and `C` map exactly to High, Medium, and Low; `Unset` matches
/// tasks without a valid stored priority.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum TaskPriorityFilter {
    #[default]
    Any,
    A,
    B,
    C,
    Unset,
}

impl TaskPriorityFilter {
    pub fn task_priority(self) -> Option<TaskPriority> {
        match self {
            Self::A => Some(TaskPriority::High),
            Self::B => Some(TaskPriority::Medium),
            Self::C => Some(TaskPriority::Low),
            Self::Any | Self::Unset => None,
        }
    }

    #[allow(non_upper_case_globals)]
    pub const High: Self = Self::A;
    #[allow(non_upper_case_globals)]
    pub const Medium: Self = Self::B;
    #[allow(non_upper_case_globals)]
    pub const Low: Self = Self::C;
}

pub const TASK_PAGE_LIMIT_MAX: usize = 100;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TaskQuery {
    pub status: TaskStatusFilter,
    pub priority: TaskPriorityFilter,
    pub page: Option<Uuid>,
    pub limit: usize,
    /// Opaque keyset cursor from the previous [`TaskPage::next_cursor`].
    pub cursor: Option<String>,
}

impl Default for TaskQuery {
    fn default() -> Self {
        Self {
            status: TaskStatusFilter::Open,
            priority: TaskPriorityFilter::Any,
            page: None,
            limit: TASK_PAGE_LIMIT_MAX,
            cursor: None,
        }
    }
}

/// One physical ancestor on the task's owning page.
#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct TaskAncestor {
    pub id: Uuid,
    /// Whitespace-normalized preview of up to 80 Unicode scalars, plus an ellipsis if clipped.
    pub text: String,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct TaskItem {
    pub id: Uuid,
    pub page_id: Uuid,
    pub page_title: String,
    pub journal_date: Option<String>,
    pub content: String,
    pub task_status: String,
    pub priority: Option<TaskPriority>,
    pub effective_date: String,
    pub basis: TaskDateBasis,
    pub approximate: bool,
    pub parent_id: Option<Uuid>,
    /// After page_id/page_title, the nearest 16 physical ancestors in root-to-leaf
    /// order, excluding the task itself. An incomplete path omits the rootward prefix.
    pub ancestors: Vec<TaskAncestor>,
    /// True if depth, a cycle, an invalid ID, or a missing or foreign parent stopped traversal.
    pub ancestors_truncated: bool,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct TaskPage {
    pub items: Vec<TaskItem>,
    pub next_cursor: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum TaskDateBasis {
    JournalDate,
    TodoConversionDate,
    BlockCreatedAt,
}

/// Read-only effective task date projection. It references the task by id/page
/// rather than copying task content or status.
#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct TaskDateProjection {
    pub id: Uuid,
    pub page_id: Uuid,
    pub effective_date: String,
    pub basis: TaskDateBasis,
    pub approximate: bool,
}

#[derive(Debug, Serialize)]
pub struct SearchHit {
    pub id: Uuid,
    pub page_id: Uuid,
    pub kind: String,
    pub text: String,
}
