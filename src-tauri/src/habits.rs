//! Typed bundled habits protocol; receipt timestamps are server-owned.
use graph_core::{habits::{
    analytics::{AnalyticsPeriod, AnalyticsResult, InsightsPage, NegativeAnalytics, PositiveAnalytics,
        TimelinessInput, TimelinessReceipt, TimelinessStatus},
    *,
}, Error};
use serde::{Deserialize, Serialize};
use tauri::State;
use uuid::Uuid;
use crate::{AppState, editor::{blocking, with_session, EditorError}, preferences::{PreferencesState, resolved_habit_timezone}};

#[derive(Debug, Deserialize)]
#[serde(tag="op", rename_all="snake_case", deny_unknown_fields)]
pub(crate) enum HabitsRequest {
    Time { timezone: String, input: TimeInput },
    Create { input: HabitCreate },
    Update { id: Uuid, expected_revision: i64, definition: HabitDefinition },
    Get { id: Uuid },
    List { after: Option<Uuid>, limit: usize },
    Query { filter: HabitFilter, after: Option<Uuid>, limit: usize, now: i64 },
    Reminders { after: Option<Uuid>, now: i64 },
    ActiveReminders { after: Option<Uuid>, now: i64 },
    NativeReminders { after: Option<Uuid>, now: i64 },
    DispatchNative { grouped: bool },
    SnoozePreview { guard: SnoozeGuard, choice: SnoozeChoice },
    Snooze { id: Uuid, guard: SnoozeGuard, choice: Option<SnoozeChoice>, preview: Option<SnoozePreview> },
    Record { input: EventInput },
    Correct { event_id: Uuid, expected_revision: i64, voided: bool },
    Events { habit_id: Uuid, before: Option<EventCursor>, limit: usize },
    Status { id: Uuid, now: i64 },
    Insights { after: Option<Uuid>, #[serde(default)] period: AnalyticsPeriod, now: i64 },
    PositiveAnalytics { id: Uuid, #[serde(default)] period: AnalyticsPeriod, now: i64 },
    NegativeAnalytics { id: Uuid, #[serde(default)] period: AnalyticsPeriod, now: i64 },
    Timeliness { event_id: Uuid },
    SetTimeliness { input: TimelinessInput },
}
#[derive(Debug, Serialize)]
#[serde(tag="type", content="data", rename_all="snake_case")]
pub(crate) enum HabitsResponse {
    Habit(Habit), Habits(Vec<Habit>), Page(HabitPage), Reminders(HabitReminderPage),
    ActiveReminders(ActiveReminderPage), NativeReminders(NativeReminderPage),
    NativeDispatch(crate::notifications::Dispatch), SnoozePreview(SnoozePreview), Snooze(SnoozeReceipt),
    Event(HabitEvent), Events(Vec<HabitEvent>), Status(HabitStatus), Time(TimeConversion),
    Insights(InsightsPage),
    PositiveAnalytics(AnalyticsResult<PositiveAnalytics>),
    NegativeAnalytics(AnalyticsResult<NegativeAnalytics>),
    Timeliness(TimelinessStatus),
    SetTimeliness(TimelinessReceipt),
}

pub(crate) fn server_now() -> graph_core::Result<i64> {
    let seconds = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_err(|_| Error::Invalid("system clock predates Unix epoch".into()))?.as_secs();
    i64::try_from(seconds).map_err(|_| Error::Invalid("system clock out of range".into()))
}

#[tauri::command]
pub(crate) async fn habits_request<R: tauri::Runtime>(app: tauri::AppHandle<R>, session: Uuid, extension_id: String, api_version: u32, request: HabitsRequest, state: State<'_, AppState>, preferences: State<'_, PreferencesState>) -> Result<HabitsResponse, EditorError> {
    let state = state.inner().clone();
    let preferences = preferences.inner().clone();
    blocking(move || {
        if let HabitsRequest::DispatchNative { grouped } = request {
            check_protocol(&extension_id, api_version)?;
            return crate::notifications::dispatch(&app, &state, &preferences, session, grouped).map(HabitsResponse::NativeDispatch);
        }
        let mut request = request;
        // Preflight releases the session lock before resolving app preferences.
        // Replays reuse the stored zone even if Settings (or system detection) changed.
        if let HabitsRequest::Create { input } = &mut request {
            if input.definition.schedule.as_ref().is_some_and(|s| s.timezone.is_none()) {
                let existing = with_session(&state, session, |g| {
                    check_protocol(&extension_id, api_version)?;
                    match g.editor.graph().habit_get(input.id) {
                        Ok(habit) => Ok(Some(habit.definition)),
                        Err(Error::NotFound) => Ok(None),
                        Err(error) => Err(error),
                    }
                })?;
                let timezone = match existing {
                    Some(definition) => definition.schedule.and_then(|s| s.timezone).unwrap_or_else(|| "UTC".into()),
                    None => resolved_habit_timezone(&app, &preferences)?,
                };
                materialize_timezone(&mut input.definition, &timezone)?;
            }
        }
        with_session(&state,session,|g| {
        check_protocol(&extension_id, api_version)?;
        Ok(match request {
            HabitsRequest::Time { timezone, input } => HabitsResponse::Time(g.editor.graph().habit_time(&timezone, input)?),
            HabitsRequest::Create { input } => HabitsResponse::Habit(g.editor.habit_create(input)?),
            HabitsRequest::Update { id,expected_revision,mut definition } => {
                if definition.schedule.as_ref().is_some_and(|s| s.timezone.is_none()) {
                    let current = g.editor.graph().habit_get(id)?;
                    let timezone = current.definition.schedule.and_then(|s| s.timezone).unwrap_or_else(|| "UTC".into());
                    materialize_timezone(&mut definition, &timezone)?;
                }
                HabitsResponse::Habit(g.editor.habit_update(id,expected_revision,definition)?)
            },
            HabitsRequest::Get { id } => HabitsResponse::Habit(g.editor.graph().habit_get(id)?),
            HabitsRequest::List { after,limit } => HabitsResponse::Habits(g.editor.graph().habit_list(after,limit)?),
            HabitsRequest::Query { filter,after,limit,now } => HabitsResponse::Page(g.editor.graph().habit_query(filter,after,limit,now)?),
            HabitsRequest::Reminders { after, now } => HabitsResponse::Reminders(g.editor.graph().habit_reminders(after, now)?),
            HabitsRequest::ActiveReminders { after, now } => HabitsResponse::ActiveReminders(g.editor.graph().habit_active_reminders(after, now)?),
            HabitsRequest::NativeReminders { after, now } => HabitsResponse::NativeReminders(g.editor.graph().habit_native_reminders(after, now)?),
            HabitsRequest::DispatchNative { .. } => unreachable!("handled outside the session lock"),
            HabitsRequest::SnoozePreview { guard, choice } => HabitsResponse::SnoozePreview(g.editor.graph().habit_snooze_preview(&guard, &choice, server_now()?)?),
            HabitsRequest::Snooze { id, guard, choice, preview } => HabitsResponse::Snooze(g.editor.habit_snooze(SnoozeMutation { id, guard, choice, preview }, server_now()?)?),
            HabitsRequest::Record { input } => HabitsResponse::Event(g.editor.habit_record(input,server_now()?)?),
            HabitsRequest::Correct { event_id,expected_revision,voided } => HabitsResponse::Event(g.editor.habit_correct(event_id,expected_revision,voided)?),
            HabitsRequest::Events { habit_id,before,limit } => HabitsResponse::Events(g.editor.graph().habit_events(habit_id,before,limit)?),
            HabitsRequest::Status { id,now } => HabitsResponse::Status(g.editor.graph().habit_status(id,now)?),
            HabitsRequest::Insights { after, period, now } => HabitsResponse::Insights(g.editor.graph().habit_insights(after, period, now)?),
            HabitsRequest::PositiveAnalytics { id, period, now } => HabitsResponse::PositiveAnalytics(g.editor.graph().habit_positive_analytics(id, period, now)?),
            HabitsRequest::NegativeAnalytics { id, period, now } => HabitsResponse::NegativeAnalytics(g.editor.graph().habit_negative_analytics(id, period, now)?),
            HabitsRequest::Timeliness { event_id } => HabitsResponse::Timeliness(g.editor.graph().habit_timeliness(event_id)?),
            HabitsRequest::SetTimeliness { input } => HabitsResponse::SetTimeliness(g.editor.habit_set_timeliness(input)?),
        })
        })
    }).await
}

fn check_protocol(extension_id: &str, api_version: u32) -> graph_core::Result<()> {
    if extension_id != "graphdesk.habits" { return Err(Error::Invalid("habits extension ID required".into())); }
    if api_version != 1 { return Err(Error::Invalid("unsupported extension API version".into())); }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    #[test]
    fn reminders_typed_protocol() {
        let id = Uuid::from_u128(1);
        for after in [serde_json::Value::Null, json!(id)] {
            assert!(serde_json::from_value::<HabitsRequest>(json!({"op":"reminders","after":after,"now":0})).is_ok());
        }
        for invalid in [
            json!({"op":"reminders","after":"not-uuid","now":0}),
            json!({"op":"reminders","after":null,"now":0.5}),
            json!({"op":"reminders","after":null}),
            json!({"op":"reminders","after":null,"now":0,"limit":999}),
        ] {
            assert!(serde_json::from_value::<HabitsRequest>(invalid).is_err());
        }
        let response = HabitsResponse::Reminders(HabitReminderPage { due_count: 2, next_transition: Some(100), after: Some(id), exhausted: false });
        assert_eq!(serde_json::to_value(response).unwrap(), json!({"type":"reminders","data":{"due_count":2,"next_transition":100,"after":id,"exhausted":false}}));
    }

    #[test]
    fn analytics_and_timeliness_typed_protocol() {
        let id = Uuid::from_u128(1);
        let custom = json!({"kind":"custom","start":"1970-01-01","end":"1970-01-02"});
        for kind in ["rolling_7", "rolling_30", "rolling_90", "rolling_year"] {
            let request = json!({"op":"insights","after":id,"period":{"kind":kind},"now":0});
            serde_json::from_value::<HabitsRequest>(request).unwrap_or_else(|error| panic!("rejected {kind}: {error}"));
        }
        let set = json!({"op":"set_timeliness","input":{
            "event_id":id,"expected_event_revision":0,"expected_revision":0,"answer":"on_time"
        }});
        for request in [
            json!({"op":"insights","now":0}),
            json!({"op":"positive_analytics","id":id,"now":0}),
            json!({"op":"negative_analytics","id":id,"now":0}),
            json!({"op":"positive_analytics","id":id,"period":custom,"now":0}),
            json!({"op":"negative_analytics","id":id,"period":custom,"now":0}),
            json!({"op":"timeliness","event_id":id}),
            set.clone(),
        ] {
            assert!(serde_json::from_value::<HabitsRequest>(request).is_ok());
        }
        let mut extra_input = set.clone();
        extra_input["input"]["recorded_at"] = json!(0);
        let mut extra_request = set.clone();
        extra_request["now"] = json!(0);
        let mut invalid_answer = set;
        invalid_answer["input"]["answer"] = json!("automatic");
        for invalid in [
            json!({"op":"insights","after":"not-uuid","period":custom,"now":0}),
            json!({"op":"insights","period":custom,"now":0,"limit":999}),
            json!({"op":"positive_analytics","id":id,"period":custom}),
            json!({"op":"positive_analytics","id":id,"period":custom,"now":0.5}),
            json!({"op":"negative_analytics","id":id,"period":{"kind":"custom","start":"1970-01-01"},"now":0}),
            json!({"op":"negative_analytics","id":id,"period":{"kind":"rolling_7","start":"1970-01-01"},"now":0}),
            json!({"op":"timeliness","event_id":"not-uuid"}),
            json!({"op":"timeliness","event_id":id,"now":0}),
            extra_input, extra_request, invalid_answer,
        ] {
            assert!(serde_json::from_value::<HabitsRequest>(invalid.clone()).is_err(), "accepted {invalid}");
        }
        let incomplete = HabitsResponse::PositiveAnalytics(AnalyticsResult::Incomplete { reason: "work_limit" });
        assert_eq!(serde_json::to_value(incomplete).unwrap(), json!({
            "type":"positive_analytics","data":{"state":"incomplete","reason":"work_limit"}
        }));
    }

    #[test]
    fn strict_typed_protocol() {
        assert_eq!(serde_json::to_value(HabitsResponse::Habits(vec![])).unwrap(), json!({"type":"habits","data":[]}));
        assert!(serde_json::from_value::<HabitsRequest>(json!({"op":"list","limit":100})).is_ok());
        assert!(serde_json::from_value::<HabitsRequest>(json!({"op":"query","filter":"due","after":null,"limit":30,"now":100})).is_ok());
        for value in [json!({"op":"query","filter":"unknown","limit":30,"now":100}),json!({"op":"query","filter":"due","limit":30,"now":1.5}),json!({"op":"query","filter":"all","limit":30,"now":100,"budget":999999})] {
            assert!(serde_json::from_value::<HabitsRequest>(value).is_err());
        }
        for value in [json!({"op":"list","limit":1,"sql":"SELECT 1"}),json!({"op":"list","limit":1.5}),json!({"op":"storage_read"}),json!({"op":"get","id":"not-uuid"}),json!({"op":"record","input":{},"recorded_at":0})] {
            assert!(serde_json::from_value::<HabitsRequest>(value).is_err());
        }
        assert!(serde_json::from_value::<HabitsRequest>(json!({"op":"time","timezone":"UTC","input":{"kind":"instant","instant":0}})).is_ok());
        for input in [json!({"kind":"instant","instant":0.5}), json!({"kind":"civil","local":"2026-01-01T00:00:00","sql":"SELECT 1"}), json!({"kind":"local","local":"2026-01-01"})] {
            assert!(serde_json::from_value::<HabitsRequest>(json!({"op":"time","timezone":"UTC","input":input})).is_err());
        }
    }
}
