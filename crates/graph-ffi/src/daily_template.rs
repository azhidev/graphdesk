//! Typed, graph/session-scoped Daily Template adapter records.
use crate::{GraphError, Result};
use graph_core::{BlockHeading, BlockIcon, BlockPresentation, DailyTemplateConfig, DailyTemplateNode, TaskStatus};

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct MobileBlockPresentation {
    pub heading: Option<String>,
    pub icon: Option<String>,
}

impl From<BlockPresentation> for MobileBlockPresentation {
    fn from(style: BlockPresentation) -> Self {
        use BlockHeading::*;
        use BlockIcon::*;
        Self {
            heading: style.heading.map(|h| match h { H1 => "h1", H2 => "h2", H3 => "h3" }.into()),
            icon: style.icon.map(|i| match i {
                Focus => "focus", Tasks => "tasks", Notes => "notes", Review => "review", Habit => "habit",
                Time => "time", Idea => "idea", Book => "book", Star => "star", Flag => "flag", Heart => "heart", Calendar => "calendar",
            }.into()),
        }
    }
}
impl TryFrom<MobileBlockPresentation> for BlockPresentation {
    type Error = GraphError;
    fn try_from(style: MobileBlockPresentation) -> Result<Self> {
        let heading = match style.heading.as_deref() {
            None => None, Some("h1") => Some(BlockHeading::H1), Some("h2") => Some(BlockHeading::H2),
            Some("h3") => Some(BlockHeading::H3), _ => return Err(GraphError::Invalid),
        };
        let icon = match style.icon.as_deref() {
            None => None, Some("focus") => Some(BlockIcon::Focus), Some("tasks") => Some(BlockIcon::Tasks),
            Some("notes") => Some(BlockIcon::Notes), Some("review") => Some(BlockIcon::Review),
            Some("habit") => Some(BlockIcon::Habit), Some("time") => Some(BlockIcon::Time),
            Some("idea") => Some(BlockIcon::Idea), Some("book") => Some(BlockIcon::Book),
            Some("star") => Some(BlockIcon::Star), Some("flag") => Some(BlockIcon::Flag),
            Some("heart") => Some(BlockIcon::Heart), Some("calendar") => Some(BlockIcon::Calendar),
            _ => return Err(GraphError::Invalid),
        };
        Ok(Self { heading, icon })
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct MobileDailyTemplateNode {
    pub id: u32,
    pub parent: Option<u32>,
    pub text: String,
    pub task_status: Option<String>,
    pub presentation: Option<MobileBlockPresentation>,
}
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct MobileDailyTemplateConfig {
    pub revision: i64,
    pub enabled: bool,
    pub eligible_from: Option<String>,
    pub nodes: Vec<MobileDailyTemplateNode>,
}
impl From<DailyTemplateConfig> for MobileDailyTemplateConfig {
    fn from(config: DailyTemplateConfig) -> Self {
        Self { revision: config.revision, enabled: config.enabled, eligible_from: config.eligible_from,
            nodes: config.nodes.into_iter().map(|node| MobileDailyTemplateNode { id: node.id, parent: node.parent,
                text: node.text, presentation: node.presentation.map(Into::into), task_status: node.task_status.map(|status| match status {
                    TaskStatus::Todo => "todo", TaskStatus::Doing => "doing",
                    TaskStatus::Done => "done", TaskStatus::Cancelled => "cancelled",
                }.to_owned()) }).collect() }
    }
}
impl TryFrom<MobileDailyTemplateNode> for DailyTemplateNode {
    type Error = GraphError;
    fn try_from(node: MobileDailyTemplateNode) -> Result<Self> {
        let task_status = match node.task_status.as_deref() {
            None => None, Some("todo") => Some(TaskStatus::Todo), Some("doing") => Some(TaskStatus::Doing),
            Some("done") => Some(TaskStatus::Done), Some("cancelled") => Some(TaskStatus::Cancelled),
            _ => return Err(GraphError::Invalid),
        };
        Ok(Self { id: node.id, parent: node.parent, text: node.text, task_status,
            presentation: node.presentation.map(TryInto::try_into).transpose()?.filter(|p: &BlockPresentation| !p.is_empty()) })
    }
}
