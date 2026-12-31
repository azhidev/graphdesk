use serde::{Deserialize, Serialize};
use uuid::Uuid;

/// Narrow read-only conversion for bundled first-party forms. Civil input is
/// Gregorian, second precision, with no offset; the named zone is mandatory.
#[derive(Debug, Clone, Deserialize)]
#[serde(tag = "kind", rename_all = "snake_case", deny_unknown_fields)]
pub enum TimeInput { Civil { local: String }, Instant { instant: i64 } }

#[derive(Debug, Clone, Serialize)]
pub struct TimeConversion {
    pub instant: i64, pub local: String, pub timezone: String,
    /// exact, fold (earlier instant), or gap (shifted by the exact gap).
    pub resolution: &'static str,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum HabitKind { Positive, Negative }

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum IntervalUnit { Hours, Days, Weeks, Months, Years }

#[derive(Debug, Default, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum RecurrenceMode { #[default] Fixed, AfterCompletion }

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Schedule {
    /// Unix seconds UTC. No implicit device timezone or presentation calendar.
    pub anchor: i64,
    pub every: u32,
    pub unit: IntervalUnit,
    #[serde(default)]
    pub mode: RecurrenceMode,
    /// Resolved IANA zone. Missing in pre-timezone JSON means legacy UTC only;
    /// new IPC creates snapshot the application default before persistence.
    #[serde(default)]
    pub timezone: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct HabitDefinition {
    pub name: String,
    pub kind: HabitKind,
    pub schedule: Option<Schedule>,
    #[serde(default)]
    pub archived: bool,
    #[serde(default, skip_serializing_if = "is_false")]
    pub native_notifications: bool,
    /// Explicit local due clock for optional self-reported timeliness. Never
    /// inferred from an anchor or used to change recurrence.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub due_clock: Option<String>,
    /// Civil analytics zone for negative habits (legacy absence means UTC).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub negative_timezone: Option<String>,
}
fn is_false(value: &bool) -> bool { !value }

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct HabitCreate { pub id: Uuid, pub definition: HabitDefinition }

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Habit { pub id: Uuid, pub revision: i64, pub definition: HabitDefinition }

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum HabitFilter { Due, All, Archived }

#[derive(Debug, Serialize)]
pub struct HabitPage {
    pub habits: Vec<Habit>, pub statuses: Vec<HabitStatus>,
    pub after: Option<Uuid>, pub exhausted: bool, pub examined: usize,
}

/// A single current or next occurrence in the requested Journal day.
#[derive(Debug, PartialEq, Eq)]
pub struct ScheduledHabit {
    pub id: Uuid,
    pub name: String,
    pub occurrence: i64,
    /// True only for the selected current occurrence when due at the cutoff.
    /// A caller should only show a Due label for its own Today.
    pub due: bool,
    /// Actual deadline instant when known: the outstanding After Completion
    /// deadline, or a Fixed occurrence's explicit due clock in the schedule
    /// timezone. Independent from occurrence and never inferred from an anchor.
    pub deadline: Option<i64>,
}

#[derive(Debug, Default, PartialEq, Eq)]
pub struct ScheduledHabits {
    pub rows: Vec<ScheduledHabit>,
    /// A candidate, history, or output limit prevented a complete answer.
    pub truncated: bool,
}

/// One candidate window. Add counts and take the earliest transition across
/// pages at the same evaluation instant; only exhaustion completes the scan.
#[derive(Debug, PartialEq, Eq, Serialize)]
pub struct HabitReminderPage {
    pub due_count: usize,
    pub next_transition: Option<i64>,
    pub after: Option<Uuid>,
    pub exhausted: bool,
}

/// Snooze-aware summary. The legacy `reminders` page still counts all due positives.
#[derive(Debug, PartialEq, Eq, Serialize)]
pub struct ActiveReminderPage {
    pub active_count: usize,
    pub next_transition: Option<i64>,
    pub after: Option<Uuid>,
    pub exhausted: bool,
}

#[derive(Debug, Serialize)]
pub struct NativeReminderPage {
    #[serde(flatten)]
    pub summary: ActiveReminderPage,
    pub has_opportunities: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ReminderState {
    pub generation: i64,
    pub snoozed_until: Option<i64>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct SnoozeGuard {
    pub habit_id: Uuid,
    pub expected_revision: i64,
    pub generation: i64,
    pub occurrence: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "kind", rename_all = "snake_case", deny_unknown_fields)]
pub enum SnoozeChoice { Duration { seconds: i64 }, Until { local: String } }

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum SnoozeResolution { Exact, Fold, Gap }

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct SnoozePreview {
    pub requested_until: i64,
    pub effective_until: i64,
    pub resolution: SnoozeResolution,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct SnoozeMutation {
    pub id: Uuid,
    pub guard: SnoozeGuard,
    pub choice: Option<SnoozeChoice>,
    pub preview: Option<SnoozePreview>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct SnoozeReceipt { pub generation: i64 }

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum EventKind { Completion, Lapse, Confirmation }
impl Default for EventKind { fn default() -> Self { Self::Lapse } }

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct EventInput {
    /// Caller-generated retry identity, reused after a lost acknowledgement.
    pub id: Uuid,
    pub habit_id: Uuid,
    #[serde(default)]
    pub kind: EventKind,
    pub occurred_at: i64,
    pub period_start: Option<i64>,
    pub period_end: Option<i64>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct HabitEvent {
    pub id: Uuid, pub habit_id: Uuid, pub kind: EventKind,
    pub occurred_at: i64, pub recorded_at: i64,
    pub period_start: Option<i64>, pub period_end: Option<i64>,
    pub revision: i64, pub voided: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct EventCursor { pub occurred_at: i64, pub id: Uuid }

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct DueState {
    pub due: bool,
    /// Current fixed window start, or the outstanding After Completion deadline.
    pub occurrence: i64,
    /// Fixed: next anchor window. After Completion: outstanding deadline (even
    /// when overdue); no speculative future deadline before completion.
    pub next_occurrence: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct NegativeState {
    /// An explicit reported period, NOT an inferred success/absence of lapses.
    pub confirmation: Option<HabitEvent>,
    pub last_lapse: Option<HabitEvent>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct HabitStatus {
    pub habit_id: Uuid,
    pub positive: Option<DueState>,
    pub negative: Option<NegativeState>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub reminder: Option<ReminderState>,
}
