use super::{GraphLibrary, SessionId};
use crate::{time_tracking::parse_id, GraphError, Result};
use graph_core::{habits::*, Editor};
use std::time::{SystemTime, UNIX_EPOCH};

const EXTENSION: &str = "graphdesk.habits";

#[derive(Clone, Debug, uniffi::Enum)]
pub enum MobileHabitChange {
    Enable { enabled: bool },
    Create { id: String, name: String, zone: String, anchor: i64, days: Option<u32>, after_completion: bool },
    Report { id: String, habit: String, kind: ReportKind, at: i64, since: Option<i64> },
    Archive { habit: String, revision: i64, archived: bool },
    Correct { event: String, revision: i64, voided: bool },
}

#[derive(Clone, Copy, Debug, PartialEq, uniffi::Enum)]
pub enum ReportKind { Completion, Lapse, Confirmation }

#[derive(Clone, Copy, Debug, uniffi::Enum)]
pub enum HabitUnit { Hours, Days, Weeks, Months, Years }

#[derive(Debug, uniffi::Record)]
pub struct MobileSchedule {
    pub every: u32, pub unit: HabitUnit, pub after_completion: bool, pub zone: String,
}

impl From<Schedule> for MobileSchedule {
    fn from(schedule: Schedule) -> Self {
        Self {
            every: schedule.every,
            unit: match schedule.unit {
                IntervalUnit::Hours => HabitUnit::Hours, IntervalUnit::Days => HabitUnit::Days,
                IntervalUnit::Weeks => HabitUnit::Weeks, IntervalUnit::Months => HabitUnit::Months,
                IntervalUnit::Years => HabitUnit::Years,
            },
            after_completion: schedule.mode == RecurrenceMode::AfterCompletion,
            zone: schedule.timezone.unwrap_or_else(|| "UTC".into()),
        }
    }
}

#[derive(Debug, uniffi::Record)]
pub struct MobileHabit {
    pub id: String, pub name: String, pub revision: i64, pub due: Option<bool>, pub next: Option<i64>, pub schedule: Option<MobileSchedule>,
}

#[derive(Debug, uniffi::Record)]
pub struct MobileHabitPage { pub enabled: bool, pub rows: Vec<MobileHabit>, pub next: Option<String> }

#[derive(Debug, uniffi::Record)]
pub struct MobileScheduledHabit {
    pub id: String,
    pub name: String,
    pub occurrence: i64,
    pub due: bool,
    pub deadline: Option<i64>,
}

#[derive(Debug, uniffi::Record)]
pub struct MobileScheduledHabits {
    pub rows: Vec<MobileScheduledHabit>,
    pub truncated: bool,
}

#[derive(Debug, uniffi::Record)]
pub struct MobileReport {
    pub id: String, pub kind: ReportKind, pub at: i64, pub since: Option<i64>, pub until: Option<i64>,
    pub revision: i64, pub voided: bool,
}

fn now() -> Result<i64> {
    Ok(SystemTime::now().duration_since(UNIX_EPOCH).map_err(|_| GraphError::Invalid)?.as_secs() as i64)
}

impl GraphLibrary {
    fn with_habit_editor<T>(&self, session: SessionId, action: impl FnOnce(&mut Editor) -> Result<T>) -> Result<T> {
        self.with_library(|state| state.active(&session)?.session.with_open(|open| action(&mut open.editor)))
    }
}

#[uniffi::export]
impl GraphLibrary {
    pub fn mobile_scheduled_habits(&self, session: SessionId, start: i64, end: i64, evaluated_at: i64) -> Result<MobileScheduledHabits> {
        self.with_habit_editor(session, |editor| {
            let result = editor.graph().habit_scheduled_day(start, end, evaluated_at)?;
            Ok(MobileScheduledHabits {
                rows: result.rows.into_iter().map(|row| MobileScheduledHabit {
                    id: row.id.to_string(), name: row.name, occurrence: row.occurrence, due: row.due,
                    deadline: row.deadline,
                }).collect(),
                truncated: result.truncated,
            })
        })
    }

    pub fn mobile_habits(&self, session: SessionId, archived: bool, after: Option<String>) -> Result<MobileHabitPage> {
        self.with_habit_editor(session, |editor| {
            let graph = editor.graph();
            let enabled = graph.extension_states()?.iter().any(|s| s.id == EXTENSION && s.enabled);
            if !enabled { return Ok(MobileHabitPage { enabled, rows: vec![], next: None }); }
            let filter = if archived { HabitFilter::Archived } else { HabitFilter::All };
            let page = graph.habit_query(filter, after.as_deref().map(parse_id).transpose()?, 30, now()?)?;
            let rows = page.habits.into_iter().zip(page.statuses).map(|(h, status)| MobileHabit {
                id: h.id.to_string(), name: h.definition.name, revision: h.revision, schedule: h.definition.schedule.map(Into::into),
                due: status.positive.as_ref().map(|s| s.due), next: status.positive.map(|s| s.next_occurrence),
            }).collect();
            Ok(MobileHabitPage { enabled, rows, next: page.after.filter(|_| !page.exhausted).map(|id| id.to_string()) })
        })
    }

    pub fn mobile_habit_reports(&self, session: SessionId, habit: String, before: Option<MobileReport>) -> Result<Vec<MobileReport>> {
        self.with_habit_editor(session, |editor| {
            let cursor = match before { Some(e) => Some(EventCursor { occurred_at: e.at, id: parse_id(&e.id)? }), None => None };
            Ok(editor.graph().habit_events(parse_id(&habit)?, cursor, 30)?.into_iter().map(|e| MobileReport {
                id: e.id.to_string(), at: e.occurred_at, since: e.period_start, until: e.period_end,
                revision: e.revision, voided: e.voided, kind: match e.kind {
                    EventKind::Completion => ReportKind::Completion, EventKind::Lapse => ReportKind::Lapse,
                    EventKind::Confirmation => ReportKind::Confirmation,
                },
            }).collect())
        })
    }

    pub fn change_mobile_habit(&self, session: SessionId, change: MobileHabitChange) -> Result<()> {
        self.with_habit_editor(session, |editor| {
            match change {
                MobileHabitChange::Enable { enabled } => editor.extension_configure(EXTENSION, enabled)?,
                MobileHabitChange::Create { id, name, zone, anchor, days, after_completion } => {
                    let schedule = days.map(|every| Schedule { anchor, every, unit: IntervalUnit::Days,
                        mode: if after_completion { RecurrenceMode::AfterCompletion } else { RecurrenceMode::Fixed },
                        timezone: Some(zone.clone()) });
                    let definition = HabitDefinition { name, archived: false, native_notifications: false, due_clock: None,
                        kind: if schedule.is_some() { HabitKind::Positive } else { HabitKind::Negative },
                        negative_timezone: if schedule.is_none() { Some(zone) } else { None }, schedule };
                    editor.habit_create(HabitCreate { id: parse_id(&id)?, definition })?;
                }
                MobileHabitChange::Report { id, habit, kind, at, since } => {
                    let kind = match kind { ReportKind::Completion => EventKind::Completion, ReportKind::Lapse => EventKind::Lapse,
                        ReportKind::Confirmation => EventKind::Confirmation };
                    editor.habit_record(EventInput { id: parse_id(&id)?, habit_id: parse_id(&habit)?, occurred_at: at,
                        period_start: since, period_end: (kind == EventKind::Confirmation).then_some(at), kind }, now()?)?;
                }
                MobileHabitChange::Archive { habit, revision, archived } => {
                    let id = parse_id(&habit)?;
                    let mut definition = editor.graph().habit_get(id)?.definition;
                    definition.archived = archived;
                    editor.habit_update(id, revision, definition)?;
                }
                MobileHabitChange::Correct { event, revision, voided } => {
                    editor.habit_correct(parse_id(&event)?, revision, voided)?;
                }
            }
            Ok(())
        })
    }
}
