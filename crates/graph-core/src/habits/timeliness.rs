use rusqlite::{params, Connection, OptionalExtension, TransactionBehavior};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use super::{enabled, revision_next, valid_id, HabitDefinition, HabitKind, SCOPE};
use crate::{Error, Graph, Result};

#[cfg(test)]
#[path = "timeliness_tests.rs"]
mod tests;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum TimelinessAnswer {
    OnTime,
    Late,
    Unknown,
}

impl TimelinessAnswer {
    fn as_str(self) -> &'static str {
        match self {
            Self::OnTime => "on_time",
            Self::Late => "late",
            Self::Unknown => "unknown",
        }
    }

    fn from_stored(answer: &str) -> Result<Self> {
        match answer {
            "on_time" => Ok(Self::OnTime),
            "late" => Ok(Self::Late),
            "unknown" => Ok(Self::Unknown),
            _ => Err(Error::Invalid("invalid stored timeliness answer".into())),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct TimelinessInput {
    pub event_id: Uuid,
    pub expected_event_revision: i64,
    pub expected_revision: i64,
    pub answer: TimelinessAnswer,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct TimelinessReceipt {
    pub event_id: Uuid,
    pub revision: i64,
    pub answer: TimelinessAnswer,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct TimelinessStatus {
    pub event_id: Uuid,
    pub event_revision: i64,
    pub eligible: bool,
    pub revision: i64,
    pub answer: TimelinessAnswer,
}

fn load(conn: &Connection, event_id: Uuid) -> Result<TimelinessStatus> {
    valid_id(event_id)?;
    let row = conn.query_row(
        &format!("SELECT e.revision, CASE WHEN e.kind='completion' AND e.voided=0 THEN v.definition_json END,
                         COALESCE(t.revision,0), COALESCE(t.answer,'unknown')
                  FROM habit_events e
                  JOIN habit_versions v ON (v.graph_id,v.habit_id,v.revision)=(e.graph_id,e.habit_id,e.habit_revision)
                  LEFT JOIN habit_timeliness t ON (t.graph_id,t.event_id)=(e.graph_id,e.id)
                  WHERE e.graph_id={SCOPE} AND e.id=?1"),
        [event_id.to_string()],
        |row| Ok((row.get::<_, i64>(0)?, row.get::<_, Option<String>>(1)?,
                  row.get::<_, i64>(2)?, row.get::<_, String>(3)?)),
    ).optional()?;
    let (event_revision, definition_json, revision, answer) = row.ok_or(Error::NotFound)?;
    let eligible = match definition_json {
        Some(json) => {
            let definition: HabitDefinition = serde_json::from_str(&json)
                .map_err(|_| Error::Invalid("invalid stored habit definition".into()))?;
            definition.kind == HabitKind::Positive && definition.due_clock.is_some()
        }
        None => false,
    };
    Ok(TimelinessStatus { event_id, event_revision, eligible, revision, answer: TimelinessAnswer::from_stored(&answer)? })
}

impl Graph {
    /// Read eligibility and the saved answer together. A voided event retains its
    /// answer but is ineligible until restored.
    pub fn habit_timeliness(&self, event_id: Uuid) -> Result<TimelinessStatus> {
        let tx = self.conn.unchecked_transaction()?;
        enabled(&tx)?;
        let status = load(&tx, event_id)?;
        tx.commit()?;
        Ok(status)
    }

    /// Compare both the event correction revision and the separate answer
    /// revision in the same writer transaction. Do not change event state.
    pub fn habit_set_timeliness(&mut self, input: TimelinessInput) -> Result<TimelinessReceipt> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        enabled(&tx)?;
        let current = load(&tx, input.event_id)?;
        if current.event_revision != input.expected_event_revision {
            return Err(Error::Conflict("event changed".into()));
        }
        if !current.eligible {
            return Err(Error::Invalid("event is not eligible for a timeliness answer".into()));
        }
        if current.revision != input.expected_revision {
            return Err(Error::Conflict("timeliness answer changed".into()));
        }
        let revision = revision_next(current.revision)?;
        crate::changed(tx.execute(
            &format!("INSERT INTO habit_timeliness(graph_id,event_id,revision,answer) VALUES({SCOPE},?1,?2,?3)
                      ON CONFLICT(graph_id,event_id) DO UPDATE SET revision=excluded.revision,answer=excluded.answer
                      WHERE habit_timeliness.revision=?4"),
            params![input.event_id.to_string(), revision, input.answer.as_str(), current.revision],
        )?)?;
        tx.commit()?;
        Ok(TimelinessReceipt { event_id: input.event_id, revision, answer: input.answer })
    }
}
