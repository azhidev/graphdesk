//! Graph-local activity tracking. All timestamps are Unix epoch milliseconds.
use crate::{Error, Graph};
use rusqlite::{Connection, OptionalExtension, Row, TransactionBehavior, params};
use serde::Serialize;
use std::collections::BTreeMap;
use uuid::Uuid;

#[derive(Debug, thiserror::Error)]
pub enum TimeTrackingError {
    #[error(transparent)]
    Graph(#[from] Error),
    #[error("The end time cannot be before the start time")]
    TimeOrder,
    #[error("Time cannot be in the future")]
    FutureTime,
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

#[derive(Debug, PartialEq, Eq)]
pub struct TimeActivityReport {
    pub activity_id: String,
    pub name: String,
    pub completed_day_ms: Vec<i64>,
    pub running_start_ms: Option<i64>,
}

#[derive(Debug, PartialEq, Eq)]
pub struct TrackedDay {
    pub total_ms: i64,
    pub intervals: Vec<TrackedDayInterval>,
}

#[derive(Debug, PartialEq, Eq)]
pub struct TrackedDayInterval {
    pub name: String,
    pub start_ms: i64,
    pub end_ms: i64,
}

// Serialized as a durable request identity. Preserve variant and field names
// and ordering when evolving this contract, or explicitly version the encoding.
#[derive(Debug, Serialize)]
pub enum TimeTrackingChange {
    AddActivity { name: String },
    Start { activity_id: Uuid },
    End { interval_id: Uuid, expected_revision: i64 },
    StartAt { activity_id: Uuid, start_ms: i64 },
    EndAt { interval_id: Uuid, expected_revision: i64, end_ms: i64 },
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

    /// Consecutive local day boundaries supplied by the client's report calendar.
    /// The report includes all overlapping intervals, independently of history pages.
    pub fn read_time_report(&self, boundaries: &[i64]) -> Result<Vec<TimeActivityReport>> {
        let days = match boundaries {
            [first, .., last] if boundaries.len() <= 32 && first < last => {
                boundaries.windows(2).map(|pair| (pair[0], pair[1])).collect::<Vec<_>>()
            }
            _ => return Err(Error::Invalid("Invalid time report range".into()).into()),
        };
        // A skipped civil date can have identical boundaries.
        if days.iter().any(|&(start, end)| !valid_report_day(start, end)) {
            return Err(Error::Invalid("Invalid time report day".into()).into());
        }

        let mut query = self.conn.prepare(
            "SELECT a.id,a.name,i.start_ms,i.end_ms
             FROM time_intervals i JOIN time_activities a ON a.id=i.activity_id
             WHERE i.start_ms < ?2 AND (i.end_ms IS NULL OR i.end_ms > ?1)",
        )?;
        let mut rows = query.query(params![boundaries[0], boundaries[days.len()]])?;
        let mut report = BTreeMap::new();
        while let Some(row) = rows.next()? {
            let start: i64 = row.get(2)?;
            let end: Option<i64> = row.get(3)?;
            if end == Some(start) { continue; }
            let activity_id: String = row.get(0)?;
            let name: String = row.get(1)?;
            let activity = report.entry(activity_id.clone()).or_insert_with(|| TimeActivityReport {
                activity_id, name, completed_day_ms: vec![0i64; days.len()], running_start_ms: None,
            });
            if let Some(end) = end {
                for (duration, &(day_start, day_end)) in activity.completed_day_ms.iter_mut().zip(&days) {
                    if let Some((start, end)) = clip_to_day(start, end, day_start, day_end) {
                        add_duration(duration, end - start)?;
                    }
                }
            } else {
                activity.running_start_ms = Some(start);
            }
        }
        Ok(report.into_values().collect())
    }

    /// Reads one civil day, with details omitted for collapsed Journal sections.
    pub fn read_tracked_day(&self, day_start: i64, day_end: i64, details: bool) -> Result<TrackedDay> {
        if !valid_report_day(day_start, day_end) {
            return Err(Error::Invalid("Invalid time report day".into()).into());
        }
        let mut day = TrackedDay { total_ms: 0, intervals: Vec::new() };
        if day_start == day_end {
            return Ok(day);
        }
        let mut query = self.conn.prepare_cached(
            "SELECT i.start_ms,i.end_ms,
                    CASE WHEN ?3 THEN (SELECT name FROM time_activities WHERE id=i.activity_id) END
             FROM time_intervals i
             WHERE i.end_ms IS NOT NULL AND i.end_ms > ?1 AND i.start_ms < ?2
             ORDER BY i.start_ms,i.id",
        )?;
        let mut rows = query.query(params![day_start, day_end, details])?;
        while let Some(row) = rows.next()? {
            if let Some((start_ms, end_ms)) = clip_to_day(row.get(0)?, row.get(1)?, day_start, day_end) {
                add_duration(&mut day.total_ms, end_ms - start_ms)?;
                if details {
                    day.intervals.push(TrackedDayInterval { name: row.get(2)?, start_ms, end_ms });
                }
            }
        }
        Ok(day)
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

fn valid_report_day(start: i64, end: i64) -> bool {
    matches!(end.checked_sub(start), Some(0..=172_800_000))
}

fn clip_to_day(start: i64, end: i64, day_start: i64, day_end: i64) -> Option<(i64, i64)> {
    let start = start.max(day_start);
    let end = end.min(day_end);
    (start < end).then_some((start, end))
}

fn add_duration(total: &mut i64, duration: i64) -> Result<()> {
    *total = total.checked_add(duration)
        .ok_or_else(|| Error::Invalid("Time report duration is too large".into()))?;
    Ok(())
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
        Start { activity_id } => start_interval(conn, request, activity_id, now_ms())?,
        End { interval_id, expected_revision } => end_interval(conn, interval_id, expected_revision, now_ms())?,
        StartAt { activity_id, start_ms } => {
            if start_ms > now_ms() { return Err(TimeTrackingError::FutureTime); }
            start_interval(conn, request, activity_id, start_ms)?;
        }
        EndAt { interval_id, expected_revision, end_ms } => {
            if end_ms > now_ms() { return Err(TimeTrackingError::FutureTime); }
            end_interval(conn, interval_id, expected_revision, end_ms)?;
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

fn start_interval(conn: &Connection, request: &str, activity: Uuid, start_ms: i64) -> Result<()> {
    let activity = activity.to_string();
    require_activity(conn, &activity)?;
    if !has_other_open(conn, &activity, request)? {
        insert_interval(conn, request, &activity, start_ms, None)?;
    }
    Ok(())
}

fn end_interval(conn: &Connection, id: Uuid, revision: i64, end_ms: i64) -> Result<()> {
    let interval = require_interval(conn, id, revision)?;
    if interval.end_ms.is_some() { return Err(conflict()); }
    update_interval(conn, &interval, interval.start_ms, Some(end_ms))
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
