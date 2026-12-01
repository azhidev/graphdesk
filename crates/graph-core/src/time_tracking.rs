//! Graph-local activity tracking. All timestamps are Unix epoch milliseconds.
use crate::{Error, Graph};
use rusqlite::{Connection, OptionalExtension, Row, TransactionBehavior, params};
use serde::Serialize;
use uuid::Uuid;

#[derive(Debug, thiserror::Error)]
pub enum TimeTrackingError {
    #[error(transparent)]
    Graph(#[from] Error),
    #[error("The end time cannot be before the start time")]
    TimeOrder,
    #[error("This activity already has an open interval")]
    AlreadyRunning,
}

impl From<rusqlite::Error> for TimeTrackingError {
    fn from(error: rusqlite::Error) -> Self {
        Error::from(error).into()
    }
}

type Result<T> = std::result::Result<T, TimeTrackingError>;

#[derive(Debug, PartialEq, Eq)]
pub struct TrackedActivity {
    pub id: String,
    pub name: String,
}

#[derive(Debug, PartialEq, Eq)]
pub struct TrackedInterval {
    pub id: String,
    pub activity_id: String,
    pub start_ms: i64,
    pub end_ms: Option<i64>,
    pub revision: i64,
}

#[derive(Debug, PartialEq, Eq)]
pub struct TimeTrackingSnapshot {
    pub activities: Vec<TrackedActivity>,
    pub running: Vec<TrackedInterval>,
    pub history: Vec<TrackedInterval>,
    pub has_more_history: bool,
}

// Serialized as a durable request identity. Preserve variant and field names
// and ordering when evolving this contract, or explicitly version the encoding.
#[derive(Debug, Serialize)]
pub enum TimeTrackingChange {
    AddActivity { name: String },
    Start { activity_id: Uuid },
    End { interval_id: Uuid, expected_revision: i64 },
    AddInterval { activity_id: Uuid, start_ms: i64, end_ms: Option<i64> },
    EditInterval { interval_id: Uuid, expected_revision: i64, start_ms: i64, end_ms: Option<i64> },
}

impl Graph {
    pub fn read_time_tracking(&self, history_offset: u32) -> Result<TimeTrackingSnapshot> {
        let tx = self.conn.unchecked_transaction()?;
        let view = read_snapshot(&tx, history_offset)?;
        tx.commit()?;
        Ok(view)
    }

    pub fn write_time_tracking(&mut self, request: Uuid, change: TimeTrackingChange) -> Result<TimeTrackingSnapshot> {
        self.write_time_tracking_at(request, change, || jiff::Timestamp::now().as_millisecond())
    }

    fn write_time_tracking_at(
        &mut self, request: Uuid, change: TimeTrackingChange, now_ms: impl FnOnce() -> i64,
    ) -> Result<TimeTrackingSnapshot> {
        let request = request.to_string();
        let payload = serde_json::to_string(&change).map_err(|_| Error::Invalid("Invalid time tracking request".into()))?;
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let previous: Option<String> = tx.query_row("SELECT payload FROM time_requests WHERE id=?1", [&request], |r| r.get(0)).optional()?;
        match previous {
            Some(previous) if previous != payload => return Err(conflict()),
            Some(_) => (), // Reconcile against current storage, never reapply an acknowledged mutation.
            None => {
                apply(&tx, &request, change, now_ms)?;
                tx.execute("INSERT INTO time_requests(id,payload) VALUES (?1,?2)", params![request, payload])?;
            }
        }
        let view = read_snapshot(&tx, 0)?;
        tx.commit()?;
        Ok(view)
    }
}

fn conflict() -> TimeTrackingError {
    Error::Conflict("Time tracking request or interval no longer matches".into()).into()
}

fn apply(conn: &Connection, request: &str, change: TimeTrackingChange, now_ms: impl FnOnce() -> i64) -> Result<()> {
    use TimeTrackingChange::*;
    match change {
        AddActivity { name } => {
            let name = name.trim();
            if name.is_empty() || name.chars().count() > 120 || name.chars().any(char::is_control) {
                return Err(Error::Invalid("Activity name must have 1–120 characters and no controls".into()).into());
            }
            conn.execute("INSERT INTO time_activities(id,name) VALUES (?1,?2) ON CONFLICT(name) DO NOTHING", params![request, name])?;
        }
        Start { activity_id } => {
            let activity = activity_id.to_string();
            require_activity(conn, &activity)?;
            if !has_other_open(conn, &activity, request)? {
                insert_interval(conn, request, &activity, now_ms(), None)?;
            }
        }
        End { interval_id, expected_revision } => {
            let interval = require_interval(conn, interval_id, expected_revision)?;
            if interval.end_ms.is_some() {
                return Err(conflict());
            }
            update_interval(conn, &interval, interval.start_ms, Some(now_ms()))?;
        }
        AddInterval { activity_id, start_ms, end_ms } => {
            let activity = activity_id.to_string();
            require_activity(conn, &activity)?;
            insert_interval(conn, request, &activity, start_ms, end_ms)?;
        }
        EditInterval { interval_id, expected_revision, start_ms, end_ms } => {
            let interval = require_interval(conn, interval_id, expected_revision)?;
            update_interval(conn, &interval, start_ms, end_ms)?;
        }
    }
    Ok(())
}

fn require_activity(conn: &Connection, activity: &str) -> Result<()> {
    let exists = conn.query_row("SELECT EXISTS(SELECT 1 FROM time_activities WHERE id=?1)", [activity], |r| r.get(0))?;
    if exists { Ok(()) } else { Err(Error::NotFound.into()) }
}

fn require_interval(conn: &Connection, interval: Uuid, revision: i64) -> Result<TrackedInterval> {
    let interval = conn.query_row(
        "SELECT id,activity_id,start_ms,end_ms,revision FROM time_intervals WHERE id=?1",
        [interval.to_string()], read_interval,
    ).optional()?.ok_or(Error::NotFound)?;
    if interval.revision != revision { return Err(conflict()); }
    Ok(interval)
}

fn has_other_open(conn: &Connection, activity: &str, interval: &str) -> Result<bool> {
    Ok(conn.query_row(
        "SELECT EXISTS(SELECT 1 FROM time_intervals WHERE activity_id=?1 AND end_ms IS NULL AND id<>?2)",
        params![activity, interval], |r| r.get(0),
    )?)
}

fn validate_times(conn: &Connection, id: &str, activity: &str, start: i64, end: Option<i64>) -> Result<()> {
    if end.is_some_and(|end| end < start) { return Err(TimeTrackingError::TimeOrder); }
    if end.is_none() && has_other_open(conn, activity, id)? { return Err(TimeTrackingError::AlreadyRunning); }
    Ok(())
}

fn insert_interval(conn: &Connection, id: &str, activity: &str, start: i64, end: Option<i64>) -> Result<()> {
    validate_times(conn, id, activity, start, end)?;
    conn.execute("INSERT INTO time_intervals(id,activity_id,start_ms,end_ms) VALUES (?1,?2,?3,?4)", params![id, activity, start, end])?;
    Ok(())
}

fn update_interval(conn: &Connection, interval: &TrackedInterval, start: i64, end: Option<i64>) -> Result<()> {
    validate_times(conn, &interval.id, &interval.activity_id, start, end)?;
    conn.execute("UPDATE time_intervals SET start_ms=?2,end_ms=?3,revision=revision+1 WHERE id=?1", params![interval.id, start, end])?;
    Ok(())
}

fn read_interval(row: &Row<'_>) -> rusqlite::Result<TrackedInterval> {
    Ok(TrackedInterval { id: row.get(0)?, activity_id: row.get(1)?, start_ms: row.get(2)?, end_ms: row.get(3)?, revision: row.get(4)? })
}

const HISTORY_PAGE_SIZE: usize = 50;

fn read_snapshot(conn: &Connection, history_offset: u32) -> Result<TimeTrackingSnapshot> {
    let mut activities = conn.prepare("SELECT id,name FROM time_activities ORDER BY name,id")?;
    let activities = activities.query_map([], |row| Ok(TrackedActivity { id: row.get(0)?, name: row.get(1)? }))?
        .collect::<rusqlite::Result<Vec<_>>>()?;
    let mut running = conn.prepare("SELECT id,activity_id,start_ms,end_ms,revision FROM time_intervals
        WHERE end_ms IS NULL ORDER BY start_ms DESC, id DESC")?;
    let running = running.query_map([], read_interval)?.collect::<rusqlite::Result<Vec<_>>>()?;
    let mut history = conn.prepare("SELECT id,activity_id,start_ms,end_ms,revision FROM time_intervals
        WHERE end_ms IS NOT NULL ORDER BY start_ms DESC, id DESC LIMIT ?1 OFFSET ?2")?;
    let mut history = history.query_map(params![HISTORY_PAGE_SIZE as i64 + 1, history_offset], read_interval)?
        .collect::<rusqlite::Result<Vec<_>>>()?;
    let has_more_history = history.len() > HISTORY_PAGE_SIZE;
    history.truncate(HISTORY_PAGE_SIZE);
    Ok(TimeTrackingSnapshot { activities, running, history, has_more_history })
}

#[cfg(test)]
mod tests;
