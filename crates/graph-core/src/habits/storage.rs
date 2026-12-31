use rusqlite::{params, Connection, OptionalExtension, TransactionBehavior};
use uuid::Uuid;
use crate::{Error, Graph, Result};
use super::*;

const SCOPE: &str = "(SELECT id FROM graph_identity WHERE singleton=1)";
const EVENT_COLUMNS: &str = "id,habit_id,kind,occurred_at,recorded_at,period_start,period_end,revision,voided";
const MAX_REVISION: i64 = 9_007_199_254_740_991;
include!(concat!(env!("OUT_DIR"), "/habits_query_config.rs"));

#[path = "snooze.rs"]
mod snooze;
#[path = "notifications.rs"]
mod notifications;
#[path = "analytics_storage.rs"]
mod analytics_storage;
#[path = "timeliness.rs"]
pub(super) mod timeliness;
#[path = "scheduled.rs"]
mod scheduled;

#[cfg(test)]
#[path = "storage_tests.rs"]
mod tests;

fn is_enabled(conn: &Connection) -> Result<bool> {
    Ok(conn.query_row(&format!("SELECT EXISTS(SELECT 1 FROM extensions WHERE graph_id={SCOPE} AND extension_id='graphdesk.habits' AND enabled=1)"), [], |r| r.get(0))?)
}
fn enabled(conn: &Connection) -> Result<()> {
    if !is_enabled(conn)? { return Err(Error::Invalid("extension is disabled".into())); }
    Ok(())
}
fn limit_ok(limit: usize) -> Result<()> {
    if !(1..=100).contains(&limit) { return Err(Error::Invalid("habit page limit must be 1..100".into())); }
    Ok(())
}
fn revision_next(revision: i64) -> Result<i64> {
    if !(0..MAX_REVISION).contains(&revision) { return Err(Error::Conflict("habit revision exhausted or invalid".into())); }
    Ok(revision + 1)
}
fn get(conn: &Connection, id: Uuid) -> Result<Habit> {
    valid_id(id)?;
    let row: Option<(i64, String)> = conn.query_row(&format!("SELECT revision,definition_json FROM habits WHERE graph_id={SCOPE} AND id=?1"), [id.to_string()], |r| Ok((r.get(0)?, r.get(1)?))).optional()?;
    let (revision, json) = row.ok_or(Error::NotFound)?;
    let mut definition = serde_json::from_str(&json).map_err(|_| Error::Invalid("invalid stored habit definition".into()))?;
    materialize_timezone(&mut definition, "UTC")?;
    Ok(Habit { id, revision, definition })
}
fn valid_id(id: Uuid) -> Result<()> {
    if id.is_nil() { return Err(Error::Invalid("nil habit/event UUID is not allowed".into())); }
    Ok(())
}
fn kind_name(kind: EventKind) -> &'static str {
    match kind { EventKind::Completion => "completion", EventKind::Lapse => "lapse", EventKind::Confirmation => "confirmation" }
}
type RawEvent = (String,String,String,i64,i64,Option<i64>,Option<i64>,i64,bool);
fn read_event(r: &rusqlite::Row<'_>) -> rusqlite::Result<RawEvent> {
    Ok((r.get(0)?,r.get(1)?,r.get(2)?,r.get(3)?,r.get(4)?,r.get(5)?,r.get(6)?,r.get(7)?,r.get(8)?))
}
fn decode_event(r: RawEvent) -> Result<HabitEvent> {
    let kind = match r.2.as_str() { "completion" => EventKind::Completion, "lapse" => EventKind::Lapse, "confirmation" => EventKind::Confirmation, _ => return Err(Error::Invalid("invalid stored event kind".into())) };
    Ok(HabitEvent { id: crate::parse_id(&r.0)?, habit_id: crate::parse_id(&r.1)?, kind, occurred_at:r.3, recorded_at:r.4, period_start:r.5, period_end:r.6, revision:r.7, voided:r.8 })
}
fn event(conn: &Connection, id: Uuid) -> Result<Option<HabitEvent>> {
    valid_id(id)?;
    conn.query_row(&format!("SELECT {EVENT_COLUMNS} FROM habit_events WHERE graph_id={SCOPE} AND id=?1"), [id.to_string()], read_event).optional()?.map(decode_event).transpose()
}
fn latest(conn: &Connection, id: Uuid, kind: EventKind, now: i64, since: i64) -> Result<Option<HabitEvent>> {
    conn.query_row(&format!("SELECT {EVENT_COLUMNS} FROM habit_events WHERE graph_id={SCOPE} AND habit_id=?1 AND kind=?2 AND voided=0 AND occurred_at<=?3 AND occurred_at>=?4 ORDER BY occurred_at DESC,id DESC LIMIT 1"), params![id.to_string(),kind_name(kind),now,since], read_event).optional()?.map(decode_event).transpose()
}

fn candidate_ids(conn: &Connection, start: &str) -> Result<Vec<String>> {
    let mut stmt = conn.prepare(&format!("SELECT id FROM habits WHERE graph_id={SCOPE} AND id>?1 ORDER BY id LIMIT {}", CANDIDATES_PER_REQUEST + 1))?;
    let rows = stmt.query_map([start], |r| r.get(0))?;
    Ok(rows.collect::<std::result::Result<Vec<_>, _>>()?)
}

fn positive_state<'a>(conn: &Connection, habit: &'a Habit, now: i64) -> Result<(&'a Schedule, DueState)> {
    let schedule = habit.definition.schedule.as_ref().ok_or_else(||Error::Invalid("positive habit requires schedule".into()))?;
    let completion = latest(conn,habit.id,EventKind::Completion,now,schedule.anchor)?.map(|e|e.occurred_at);
    Ok((schedule, due_state(schedule, completion, now)?))
}

fn first_completion_from(conn: &Connection, id: Uuid, since: i64) -> Result<Option<i64>> {
    // Reverse scan of the same partial status index used by latest().
    Ok(conn.query_row(&format!("SELECT occurred_at FROM habit_events WHERE graph_id={SCOPE} AND habit_id=?1 AND kind='completion' AND voided=0 AND occurred_at>=?2 ORDER BY occurred_at ASC,id ASC LIMIT 1"), params![id.to_string(), since], |r| r.get(0)).optional()?)
}

impl Graph {
    /// Fixed-size raw key window bounds even sparse stored predicates without
    /// a new expression index. Only matching definitions are decoded/evaluated.
    pub fn habit_query(&self, filter: HabitFilter, after: Option<Uuid>, limit: usize, now: i64) -> Result<HabitPage> {
        let tx = self.conn.unchecked_transaction()?;
        enabled(&tx)?; limit_ok(limit)?; validate_time(now)?;
        let limit = limit.min(RESULTS_PER_PAGE);
        if let Some(id) = after { valid_id(id)?; }
        let start = after.map(|id| id.to_string()).unwrap_or_default();
        let ids = candidate_ids(&tx, &start)?;
        let window = ids.len().min(CANDIDATES_PER_REQUEST);
        let mut page = HabitPage { habits: vec![], statuses: vec![], after, exhausted: ids.len() <= CANDIDATES_PER_REQUEST, examined: window };
        if window > 0 {
            let mut stmt = tx.prepare(&format!("SELECT id FROM habits WHERE graph_id={SCOPE} AND id>?1 AND id<=?2 AND COALESCE(json_extract(definition_json,'$.archived'),0)=?3 ORDER BY id LIMIT {CANDIDATES_PER_REQUEST}"))?;
            let rows = stmt.query_map(params![start, ids[window-1], filter == HabitFilter::Archived], |r| r.get::<_,String>(0))?;
            page.after = Some(crate::parse_id(&ids[window-1])?);
            for row in rows {
                let id = crate::parse_id(&row?)?;
                let habit = get(&tx, id)?;
                let positive = if habit.definition.kind == HabitKind::Positive && !habit.definition.archived {
                    Some(positive_state(&tx, &habit, now)?.1)
                } else { None };
                if filter == HabitFilter::Due && habit.definition.kind == HabitKind::Positive && !positive.as_ref().is_some_and(|s|s.due) { continue; }
                let reminder = match &positive {
                    Some(state) => snooze::reminder_state(&tx, id, state, now)?,
                    None => None,
                };
                page.statuses.push(HabitStatus { habit_id:id, positive, negative:None, reminder });
                page.habits.push(habit);
                if page.habits.len() == limit {
                    page.after = Some(id);
                    page.examined = ids.iter().position(|s| *s == id.to_string()).unwrap() + 1;
                    page.exhausted = page.examined == ids.len();
                    break;
                }
            }
        }
        tx.commit()?;
        Ok(page)
    }

    /// Summarize active positive reminders without returning definitions or
    /// events. A raw key window bounds work even when no habits qualify.
    pub fn habit_reminders(&self, after: Option<Uuid>, now: i64) -> Result<HabitReminderPage> {
        self.habit_reminder_window(after, now, false, None)
    }

    pub fn habit_active_reminders(&self, after: Option<Uuid>, now: i64) -> Result<ActiveReminderPage> {
        let page = self.habit_reminder_window(after, now, true, None)?;
        Ok(ActiveReminderPage { active_count: page.due_count, next_transition: page.next_transition, after: page.after, exhausted: page.exhausted })
    }

    pub fn habit_native_reminders(&self, after: Option<Uuid>, now: i64) -> Result<NativeReminderPage> {
        let mut has_opportunities = false;
        let page = self.habit_reminder_window(after, now, true, Some(&mut has_opportunities))?;
        Ok(NativeReminderPage { summary: ActiveReminderPage { active_count: page.due_count, next_transition: page.next_transition, after: page.after, exhausted: page.exhausted }, has_opportunities })
    }

    fn habit_reminder_window(&self, after: Option<Uuid>, now: i64, active_only: bool, mut native: Option<&mut bool>) -> Result<HabitReminderPage> {
        let tx = self.conn.unchecked_transaction()?;
        enabled(&tx)?; validate_time(now)?;
        if let Some(id) = after { valid_id(id)?; }
        let start = after.map(|id| id.to_string()).unwrap_or_default();
        let ids = candidate_ids(&tx, &start)?;
        let window = ids.len().min(CANDIDATES_PER_REQUEST);
        let mut page = HabitReminderPage { due_count: 0, next_transition: None, after, exhausted: ids.len() == window };
        if let Some(end) = ids[..window].last() {
            page.after = Some(crate::parse_id(end)?);
            let mut stmt = tx.prepare(&format!("SELECT id FROM habits WHERE graph_id={SCOPE} AND id>?1 AND id<=?2 AND COALESCE(json_extract(definition_json,'$.archived'),0)=0 AND json_extract(definition_json,'$.kind')='positive' ORDER BY id LIMIT {CANDIDATES_PER_REQUEST}"))?;
            let rows = stmt.query_map(params![start, end], |r| r.get::<_,String>(0))?;
            for row in rows {
                let habit = get(&tx, crate::parse_id(&row?)?)?;
                let (schedule, state) = positive_state(&tx, &habit, now)?;
                let stored = if active_only && state.due { snooze::StoredSnooze::load(&tx, habit.id)? } else { Default::default() };
                let active = state.due && stored.effective(&state, now).is_none();
                page.due_count += usize::from(active);
                if active && habit.definition.native_notifications {
                    if let Some(found) = native.as_deref_mut() {
                        if !*found { *found = notifications::opportunity(&tx, habit.id, &state, &stored, now)?.is_some(); }
                    }
                }
                // Fixed occurrences change even when still due. After Completion
                // has no future deadline while due, unless a completion takes effect.
                let boundary = Some(state.next_occurrence).filter(|at| *at > now);
                // A completion persisted before a clock rollback only becomes
                // eligible again at its occurrence time under this schedule.
                let completion = first_completion_from(&tx, habit.id, schedule.anchor.max(now + 1))?;
                page.next_transition = [page.next_transition, boundary, completion, stored.next_transition(&state, now)].into_iter().flatten().min();
            }
        }
        tx.commit()?;
        Ok(page)
    }

    pub fn habit_time(&self, timezone: &str, input: TimeInput) -> Result<TimeConversion> {
        enabled(&self.conn)?;
        convert_time(timezone, input)
    }
    pub fn habit_create(&mut self, mut input: HabitCreate) -> Result<Habit> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        enabled(&tx)?;
        valid_id(input.id)?;
        materialize_timezone(&mut input.definition, "UTC")?;
        validate_definition(&input.definition)?;
        match get(&tx,input.id) {
            Ok(current) => {
                if current.revision != 0 || current.definition != input.definition { return Err(Error::Conflict("habit ID already exists".into())); }
                tx.commit()?; return Ok(current);
            },
            Err(Error::NotFound) => (), Err(e) => return Err(e),
        }
        let json = serde_json::to_string(&input.definition).map_err(|_| Error::Invalid("invalid habit definition".into()))?;
        tx.execute(&format!("INSERT INTO habits(graph_id,id,definition_json) VALUES({SCOPE},?1,?2)"), params![input.id.to_string(),json])?;
        tx.execute(&format!("INSERT INTO habit_versions(graph_id,habit_id,revision,definition_json) SELECT graph_id,id,revision,definition_json FROM habits WHERE graph_id={SCOPE} AND id=?1"),[input.id.to_string()])?;
        let habit = get(&tx,input.id)?; tx.commit()?; Ok(habit)
    }
    pub fn habit_update(&mut self, id: Uuid, expected_revision: i64, mut definition: HabitDefinition) -> Result<Habit> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?; enabled(&tx)?;
        let current = get(&tx,id)?;
        if current.revision != expected_revision { return Err(Error::Conflict("habit changed".into())); }
        let timezone = current.definition.schedule.as_ref().and_then(|s| s.timezone.as_deref()).unwrap_or("UTC");
        materialize_timezone(&mut definition, timezone)?;
        validate_definition(&definition)?;
        if current.definition.kind != definition.kind { return Err(Error::Invalid("habit kind is immutable".into())); }
        let revision = revision_next(expected_revision)?;
        let json = serde_json::to_string(&definition).map_err(|_| Error::Invalid("invalid habit definition".into()))?;
        crate::changed(tx.execute(&format!("UPDATE habits SET revision=?2,definition_json=?3 WHERE graph_id={SCOPE} AND id=?1 AND revision=?4"),params![id.to_string(),revision,json,expected_revision])?)?;
        tx.execute(&format!("INSERT INTO habit_versions(graph_id,habit_id,revision,definition_json) SELECT graph_id,id,revision,definition_json FROM habits WHERE graph_id={SCOPE} AND id=?1"),[id.to_string()])?;
        if definition.kind == HabitKind::Positive && (definition.archived != current.definition.archived || definition.schedule != current.definition.schedule) {
            snooze::invalidate(&tx, id)?;
        }
        tx.commit()?; Ok(Habit { id,revision,definition })
    }
    pub fn habit_get(&self, id: Uuid) -> Result<Habit> {
        let tx = self.conn.unchecked_transaction()?; enabled(&tx)?;
        let habit = get(&tx,id)?; tx.commit()?; Ok(habit)
    }
    pub fn habit_list(&self, after: Option<Uuid>, limit: usize) -> Result<Vec<Habit>> {
        let tx = self.conn.unchecked_transaction()?; enabled(&tx)?; limit_ok(limit)?;
        if let Some(id) = after { valid_id(id)?; }
        let habits = {
            let mut stmt = tx.prepare(&format!("SELECT id FROM habits WHERE graph_id={SCOPE} AND id>?1 ORDER BY id LIMIT ?2"))?;
            let ids = stmt.query_map(params![after.map(|id|id.to_string()).unwrap_or_default(),limit as i64], |r|r.get::<_,String>(0))?;
            ids.map(|id| get(&tx,crate::parse_id(&id?)?)).collect::<Result<Vec<_>>>()?
        };
        tx.commit()?; Ok(habits)
    }
    pub fn habit_record(&mut self, input: EventInput, recorded_at: i64) -> Result<HabitEvent> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?; enabled(&tx)?;
        // Retry identity ignores server receipt time and subsequent corrections/archive.
        valid_id(input.habit_id)?;
        if let Some(existing) = event(&tx,input.id)? {
            if existing.habit_id != input.habit_id || existing.kind != input.kind || existing.occurred_at != input.occurred_at || existing.period_start != input.period_start || existing.period_end != input.period_end {
                return Err(Error::Conflict("event ID already has a different payload".into()));
            }
            tx.commit()?; return Ok(existing);
        }
        let habit = get(&tx,input.habit_id)?;
        if habit.definition.archived { return Err(Error::Invalid("habit is archived".into())); }
        validate_event(&habit.definition,&input,recorded_at)?;
        tx.execute(&format!("INSERT INTO habit_events(graph_id,id,habit_id,kind,occurred_at,recorded_at,period_start,period_end,habit_revision) VALUES({SCOPE},?1,?2,?3,?4,?5,?6,?7,?8)"),params![input.id.to_string(),input.habit_id.to_string(),kind_name(input.kind),input.occurred_at,recorded_at,input.period_start,input.period_end,habit.revision])?;
        if input.kind == EventKind::Completion { snooze::invalidate(&tx, input.habit_id)?; }
        let result = event(&tx,input.id)?.ok_or(Error::NotFound)?; tx.commit()?; Ok(result)
    }
    pub fn habit_correct(&mut self, event_id: Uuid, expected_revision: i64, voided: bool) -> Result<HabitEvent> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?; enabled(&tx)?;
        let mut current = event(&tx,event_id)?.ok_or(Error::NotFound)?;
        if current.revision != expected_revision { return Err(Error::Conflict("event changed".into())); }
        let revision = revision_next(expected_revision)?;
        crate::changed(tx.execute(&format!("UPDATE habit_events SET revision=?2,voided=?3 WHERE graph_id={SCOPE} AND id=?1 AND revision=?4"),params![event_id.to_string(),revision,voided,expected_revision])?)?;
        if current.kind == EventKind::Completion && current.voided != voided { snooze::invalidate(&tx, current.habit_id)?; }
        current.revision=revision; current.voided=voided; tx.commit()?; Ok(current)
    }
    pub fn habit_events(&self, habit_id: Uuid, before: Option<EventCursor>, limit: usize) -> Result<Vec<HabitEvent>> {
        let tx = self.conn.unchecked_transaction()?; enabled(&tx)?; limit_ok(limit)?; get(&tx,habit_id)?;
        if let Some(cursor) = &before { validate_time(cursor.occurred_at)?; valid_id(cursor.id)?; }
        let events = {
            let base = format!("SELECT {EVENT_COLUMNS} FROM habit_events WHERE graph_id={SCOPE} AND habit_id=?1");
            let sql = format!("{base} AND (occurred_at,id)<(?2,?3) ORDER BY occurred_at DESC,id DESC LIMIT ?4");
            let (at, id) = match before { Some(c) => (c.occurred_at,c.id.to_string()), None => (253402300800,String::new()) };
            let mut stmt = tx.prepare(&sql)?;
            let rows = stmt.query_map(params![habit_id.to_string(),at,id,limit as i64],read_event)?;
            rows.map(|r|decode_event(r?)).collect::<Result<Vec<_>>>()?
        };
        tx.commit()?; Ok(events)
    }
    pub fn habit_status(&self, id: Uuid, now: i64) -> Result<HabitStatus> {
        let tx = self.conn.unchecked_transaction()?; enabled(&tx)?; validate_time(now)?;
        let habit = get(&tx,id)?;
        let status = match habit.definition.kind {
            HabitKind::Positive => {
                let state = positive_state(&tx, &habit, now)?.1;
                let reminder = if habit.definition.archived { None } else { snooze::reminder_state(&tx, id, &state, now)? };
                HabitStatus { habit_id:id,positive:Some(state),negative:None,reminder }
            },
            HabitKind::Negative => HabitStatus { habit_id:id,positive:None,negative:Some(NegativeState { confirmation:latest(&tx,id,EventKind::Confirmation,now,-62135596800)?,last_lapse:latest(&tx,id,EventKind::Lapse,now,-62135596800)? }),reminder:None },
        };
        tx.commit()?; Ok(status)
    }
}
