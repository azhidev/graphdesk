use crate::{GraphError, Result};
use graph_core::time_tracking as core;
use uuid::Uuid;

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TrackedActivity {
    pub id: String,
    pub name: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TrackedInterval {
    pub id: String,
    pub activity_id: String,
    pub start_ms: i64,
    pub end_ms: Option<i64>,
    pub revision: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TimeTrackingSnapshot {
    pub activities: Vec<TrackedActivity>,
    pub running: Vec<TrackedInterval>,
    pub history: Vec<TrackedInterval>,
    pub has_more_history: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TimeActivityReport {
    pub activity_id: String,
    pub name: String,
    pub completed_day_ms: Vec<i64>,
    pub running_start_ms: Option<i64>,
}

impl From<core::TimeActivityReport> for TimeActivityReport {
    fn from(report: core::TimeActivityReport) -> Self {
        Self {
            activity_id: report.activity_id,
            name: report.name,
            completed_day_ms: report.completed_day_ms,
            running_start_ms: report.running_start_ms,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TrackedDay {
    pub total_ms: i64,
    pub intervals: Vec<TrackedDayInterval>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TrackedDayInterval {
    pub name: String,
    pub start_ms: i64,
    pub end_ms: i64,
}

impl From<core::TrackedDay> for TrackedDay {
    fn from(day: core::TrackedDay) -> Self {
        Self {
            total_ms: day.total_ms,
            intervals: day.intervals.into_iter().map(|interval| TrackedDayInterval {
                name: interval.name,
                start_ms: interval.start_ms,
                end_ms: interval.end_ms,
            }).collect(),
        }
    }
}

#[derive(Debug, Clone, uniffi::Enum)]
pub enum TimeTrackingChange {
    AddActivity { name: String },
    Start { activity_id: String },
    End { interval_id: String, expected_revision: i64 },
    StartAt { activity_id: String, start_ms: i64 },
    EndAt { interval_id: String, expected_revision: i64, end_ms: i64 },
    AddInterval { activity_id: String, start_ms: i64, end_ms: Option<i64> },
    EditInterval { interval_id: String, expected_revision: i64, start_ms: i64, end_ms: Option<i64> },
}

pub(super) fn parse_id(id: &str) -> Result<Uuid> {
    let value = Uuid::parse_str(id).map_err(|_| GraphError::Invalid)?;
    if value.to_string() != id { return Err(GraphError::Invalid); }
    Ok(value)
}

impl TryFrom<TimeTrackingChange> for core::TimeTrackingChange {
    type Error = GraphError;

    fn try_from(change: TimeTrackingChange) -> Result<Self> {
        use TimeTrackingChange::*;
        Ok(match change {
            AddActivity { name } => Self::AddActivity { name },
            Start { activity_id } => Self::Start { activity_id: parse_id(&activity_id)? },
            End { interval_id, expected_revision } => Self::End { interval_id: parse_id(&interval_id)?, expected_revision },
            StartAt { activity_id, start_ms } => Self::StartAt { activity_id: parse_id(&activity_id)?, start_ms },
            EndAt { interval_id, expected_revision, end_ms } => Self::EndAt {
                interval_id: parse_id(&interval_id)?, expected_revision, end_ms,
            },
            AddInterval { activity_id, start_ms, end_ms } => Self::AddInterval { activity_id: parse_id(&activity_id)?, start_ms, end_ms },
            EditInterval { interval_id, expected_revision, start_ms, end_ms } => Self::EditInterval {
                interval_id: parse_id(&interval_id)?, expected_revision, start_ms, end_ms,
            },
        })
    }
}

impl From<core::TimeTrackingSnapshot> for TimeTrackingSnapshot {
    fn from(view: core::TimeTrackingSnapshot) -> Self {
        Self {
            activities: view.activities.into_iter().map(|a| TrackedActivity { id: a.id, name: a.name }).collect(),
            running: view.running.into_iter().map(Into::into).collect(),
            history: view.history.into_iter().map(Into::into).collect(),
            has_more_history: view.has_more_history,
        }
    }
}

impl From<core::TrackedInterval> for TrackedInterval {
    fn from(interval: core::TrackedInterval) -> Self {
        Self { id: interval.id, activity_id: interval.activity_id, start_ms: interval.start_ms,
            end_ms: interval.end_ms, revision: interval.revision }
    }
}

impl From<core::TimeTrackingError> for GraphError {
    fn from(error: core::TimeTrackingError) -> Self {
        match error {
            core::TimeTrackingError::Graph(error) => error.into(),
            core::TimeTrackingError::TimeOrder => Self::TimeOrder,
            core::TimeTrackingError::FutureTime => Self::TimeFuture,
            core::TimeTrackingError::AlreadyRunning => Self::TimeAlreadyRunning,
        }
    }
}
