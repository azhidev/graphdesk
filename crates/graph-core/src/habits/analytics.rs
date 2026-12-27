//! Wire types and civil-range resolution for graph-local Habits analytics.
use chrono::{Days, Months, NaiveDate};
use jiff::tz::TimeZone;
use serde::{Deserialize, Serialize};
use uuid::Uuid;
use crate::{Error, Result};
use super::{schedule::{local_time, resolve_local}, validate_time};

pub use super::storage::timeliness::{TimelinessAnswer, TimelinessInput, TimelinessReceipt, TimelinessStatus};

#[derive(Debug, Clone, Deserialize)]
#[serde(tag = "kind", rename_all = "snake_case", deny_unknown_fields)]
pub enum AnalyticsPeriod {
    #[serde(rename = "rolling_7")]
    Rolling7 {},
    #[serde(rename = "rolling_30")]
    Rolling30 {},
    #[serde(rename = "rolling_90")]
    Rolling90 {},
    RollingYear {},
    Custom { start: String, end: String },
}

impl Default for AnalyticsPeriod {
    fn default() -> Self { Self::Rolling30 {} }
}

#[derive(Debug, Serialize)]
#[serde(tag = "state", rename_all = "snake_case")]
pub enum AnalyticsResult<T> {
    Complete { data: T },
    Incomplete { reason: &'static str },
}

#[derive(Debug, Serialize)]
pub struct AnalyticsWindow {
    pub timezone: String,
    pub start_date: String,
    pub end_date: String,
    pub start: i64,
    pub end: i64,
    pub evaluated_at: i64,
}

#[derive(Debug, Serialize)]
pub struct OpenOccurrence { pub start: i64, pub end: i64, pub completed: bool }

#[derive(Debug, Default, Serialize)]
pub struct FixedAnalytics {
    pub completed: u32,
    pub missed: u32,
    pub open: Option<OpenOccurrence>,
    pub completion_rate: Option<f64>,
    pub current_streak: u32,
    pub longest_streak: u32,
}

#[derive(Debug, Default, Serialize)]
pub struct AfterCompletionAnalytics {
    pub completed_cycles: u32,
    pub average_interval_seconds: Option<f64>,
    pub current_delay_seconds: Option<i64>,
    pub on_time_streak: Option<u32>,
    pub longest_on_time_streak: Option<u32>,
}

#[derive(Debug, Default, Serialize)]
pub struct ActivityDay {
    pub date: String,
    pub fixed_completed: u32,
    pub fixed_missed: u32,
    pub completed_cycles: u32,
}

#[derive(Debug, Serialize)]
pub struct PositiveInsight {
    pub window: AnalyticsWindow,
    pub fixed: Option<FixedAnalytics>,
    pub after_completion: Option<AfterCompletionAnalytics>,
    /// Both schedule modes were active inside the evaluated selection.
    pub mixed_modes: bool,
}

#[derive(Debug, Serialize)]
pub struct PositiveAnalytics {
    #[serde(flatten)] pub insight: PositiveInsight,
    pub habit_id: Uuid,
    pub name: String,
    pub archived: bool,
    pub today: String,
    /// Reporting-zone date of the live Fixed occurrence's start, if selected.
    pub open_date: Option<String>,
    pub activity: Vec<ActivityDay>,
}

#[derive(Debug, Serialize)]
#[serde(tag = "status", rename_all = "snake_case")]
pub enum LastLapse {
    NoLapseRecorded,
    Recorded { event_id: Uuid, occurred_at: i64, elapsed_seconds: i64 },
}

#[derive(Debug, Serialize)]
pub struct LapseDay { pub date: String, pub count: u32 }

#[derive(Debug, Serialize)]
pub struct RecordedLapse { pub event_id: Uuid, pub occurred_at: i64 }

#[derive(Debug, Serialize)]
pub struct NegativeInsight { pub window: AnalyticsWindow, pub last_lapse: LastLapse, pub lapses_in_range: u32 }

#[derive(Debug, Serialize)]
pub struct NegativeAnalytics {
    pub habit_id: Uuid,
    pub name: String,
    pub archived: bool,
    pub window: AnalyticsWindow,
    pub last_lapse: LastLapse,
    pub timeline: Vec<LapseDay>,
    /// Nonvoided lapses in the evaluated selection, newest first.
    pub lapses: Vec<RecordedLapse>,
}

#[derive(Debug, Serialize)]
pub struct InsightRow { pub habit_id: Uuid, pub name: String, pub archived: bool, pub analytics: InsightAnalytics }

#[derive(Debug, Serialize)]
#[serde(tag = "kind", content = "result", rename_all = "snake_case")]
pub enum InsightAnalytics { Positive(AnalyticsResult<PositiveInsight>), Negative(AnalyticsResult<NegativeInsight>) }

#[derive(Debug, Serialize)]
pub struct InsightsPage { pub items: Vec<InsightRow>, pub after: Option<Uuid>, pub exhausted: bool }

fn invalid() -> Error { Error::Invalid("invalid analytics date range (maximum 3660 civil days)".into()) }

fn parse_date(text: &str) -> Result<NaiveDate> {
    if text.len() != 10 { return Err(invalid()); }
    let day = NaiveDate::parse_from_str(text, "%Y-%m-%d").map_err(|_| invalid())?;
    if text.starts_with("0000") || day.to_string() != text { return Err(invalid()); }
    Ok(day)
}

impl AnalyticsPeriod {
    pub(super) fn validate(&self) -> Result<()> {
        if let Self::Custom { start, end } = self {
            let days = (parse_date(end)? - parse_date(start)?).num_days();
            if !(0..3660).contains(&days) { return Err(invalid()); }
        }
        Ok(())
    }

    pub(super) fn window(&self, timezone: &str, now: i64) -> Result<(AnalyticsWindow, TimeZone)> {
        self.validate()?; validate_time(now)?;
        let zone = TimeZone::get(timezone).map_err(|_| Error::Invalid("analytics timezone unavailable".into()))?;
        let today = local_time(now, &zone)?.date();
        let (first, end_date) = match self {
            Self::Custom { start, end } => (parse_date(start)?, parse_date(end)?),
            rolling => {
                let tomorrow = today.succ_opt().ok_or_else(invalid)?;
                let first = match rolling {
                    Self::RollingYear {} => tomorrow.checked_sub_months(Months::new(12)),
                    Self::Rolling7 {} => tomorrow.checked_sub_days(Days::new(7)),
                    Self::Rolling30 {} => tomorrow.checked_sub_days(Days::new(30)),
                    Self::Rolling90 {} => tomorrow.checked_sub_days(Days::new(90)),
                    Self::Custom { .. } => unreachable!("custom handled separately"),
                }.ok_or_else(invalid)?;
                (first, today)
            }
        };
        let midnight = |day: NaiveDate| resolve_local(day.and_hms_opt(0, 0, 0).expect("midnight"), &zone);
        let start = midnight(first)?;
        let end = midnight(end_date.succ_opt().ok_or_else(invalid)?)?;
        if end < start { return Err(invalid()); }
        Ok((AnalyticsWindow { timezone: timezone.into(), start_date: first.to_string(), end_date: end_date.to_string(), start, end, evaluated_at: now }, zone))
    }
}
