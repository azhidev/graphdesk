//! Typed, graph/session-scoped Daily Template adapter records.
use crate::{GraphError, Result};
use graph_core::{DailyTemplateConfig, DailyTemplateNode, TaskStatus};

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct MobileDailyTemplateNode {
    pub id: u32,
    pub parent: Option<u32>,
    pub text: String,
    pub task_status: Option<String>,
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
                text: node.text, task_status: node.task_status.map(|status| match status {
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
        Ok(Self { id: node.id, parent: node.parent, text: node.text, task_status })
    }
}
