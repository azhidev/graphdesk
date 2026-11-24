use std::collections::BTreeMap;
use chrono::NaiveDate;
use jiff::tz::TimeZone;
use super::*;
use crate::habits::{analytics::*, schedule::{advance, fixed_period, local_time}};

const VERSION_LIMIT: usize = 512;
// Covers a full civil year even at the shortest supported (hourly) cadence.
const WORK_LIMIT: usize = 16384;
const INSIGHTS_PAGE: usize = 8;
const FIRST_INSTANT: i64 = -62_135_596_800;

fn incomplete<T>() -> AnalyticsResult<T> { AnalyticsResult::Incomplete { reason: "work_limit" } }
fn timezone(habit: &Habit) -> &str {
    habit.definition.schedule.as_ref().and_then(|s| s.timezone.as_deref())
        .or(habit.definition.negative_timezone.as_deref()).unwrap_or("UTC")
}

struct Segment { start: i64, end: i64, schedule: Option<Schedule> }

/// Definition revision is authoritative order; clamp legacy wall-clock regressions
/// to the preceding revision time. Same-second edits have zero intermediate span.
fn segments(conn: &Connection, id: Uuid, now: i64) -> Result<Option<(Vec<Segment>, Option<HabitDefinition>)>> {
    let mut stmt = conn.prepare(&format!("SELECT recorded_at,definition_json FROM habit_versions WHERE graph_id={SCOPE} AND habit_id=?1 ORDER BY revision LIMIT ?2"))?;
    let mut rows = stmt.query(params![id.to_string(), VERSION_LIMIT as i64 + 1])?;
    let mut segments: Vec<Segment> = Vec::new();
    let mut current = None;
    let mut last = FIRST_INSTANT;
    for n in 0.. {
        let Some(row) = rows.next()? else { break; };
        if n == VERSION_LIMIT { return Ok(None); }
        let at: i64 = row.get(0)?;
        validate_time(at)?;
        last = last.max(at);
        if last > now { break; } // later revisions cannot become effective before this one
        let json: String = row.get(1)?;
        let mut definition: HabitDefinition = serde_json::from_str(&json).map_err(|_| Error::Invalid("invalid historical habit definition".into()))?;
        materialize_timezone(&mut definition, "UTC")?;
        validate_definition(&definition)?;
        let schedule = if definition.archived { None } else { definition.schedule.clone() };
        if segments.last().is_none_or(|s| s.schedule != schedule) {
            if let Some(previous) = segments.last_mut() { previous.end = last; }
            segments.push(Segment { start: last, end: now + 1, schedule });
        }
        current = Some(definition);
    }
    Ok(Some((segments, current)))
}

fn activity<'a>(days: &'a mut BTreeMap<NaiveDate, ActivityDay>, zone: &TimeZone, at: i64) -> Result<&'a mut ActivityDay> {
    let date = local_time(at, zone)?.date();
    Ok(days.entry(date).or_insert_with(|| ActivityDay { date: date.to_string(), ..Default::default() }))
}

fn positive(conn: &Connection, habit: &Habit, period: &AnalyticsPeriod, now: i64, calendar: bool) -> Result<AnalyticsResult<PositiveAnalytics>> {
    let (window, zone) = period.window(timezone(habit), now)?;
    let Some((segments, current)) = segments(conn, habit.id, now)? else { return Ok(incomplete()); };
    let event_end = window.end.min(now + 1);
    let finalized_end = window.end.min(now);
    let mut fixed = FixedAnalytics::default();
    let mut after = AfterCompletionAnalytics::default();
    let mut seen_fixed = false;
    let mut seen_after = false;
    let mut active_fixed = false;
    let mut active_after = false;
    let mut time_samples = false;
    let mut days = BTreeMap::new();
    let mut work = 0;
    let mut interval_sum = 0_i64;
    let mut interval_count = 0_u32;
    let mut on_time = 0;
    let mut longest_on_time = 0;
    let id = habit.id.to_string();
    let mut completed = conn.prepare(&format!("SELECT EXISTS(SELECT 1 FROM habit_events WHERE graph_id={SCOPE} AND habit_id=?1 AND kind='completion' AND voided=0 AND occurred_at>=?2 AND occurred_at<?3)"))?;
    let mut cycles = conn.prepare(&format!("SELECT e.occurred_at,t.answer,json_extract(v.definition_json,'$.due_clock') IS NOT NULL
        FROM habit_events e INDEXED BY habit_events_status
        CROSS JOIN habit_versions v ON v.graph_id=e.graph_id AND v.habit_id=e.habit_id AND v.revision=e.habit_revision
        LEFT JOIN habit_timeliness t ON t.graph_id=e.graph_id AND t.event_id=e.id
        WHERE e.graph_id={SCOPE} AND e.habit_id=?1 AND e.kind='completion' AND e.voided=0 AND e.occurred_at>=?2 AND e.occurred_at<?3
        ORDER BY e.occurred_at ASC,e.id ASC LIMIT ?4"))?;
    for seg in &segments {
        if seg.end <= window.start || seg.start >= event_end || seg.start == seg.end { continue; }
        // A change of recurrence or archive state breaks streak continuity, but
        // name, notification and explicit-clock metadata edits do not.
        fixed.current_streak = 0;
        on_time = 0;
        let Some(schedule) = &seg.schedule else { continue; };
        let start = seg.start.max(schedule.anchor).max(window.start);
        let end = seg.end.min(event_end);
        // These flags describe the selection, not the live mode or whether
        // finalized occurrences/completions happened to be counted.
        match schedule.mode {
            RecurrenceMode::Fixed => {
                seen_fixed = true;
                active_fixed |= start < end;
                let limit = end.min(finalized_end);
                if start >= limit { continue; }
                let mut index = fixed_period(schedule, start);
                let mut at = advance(schedule.anchor, schedule, index)?;
                loop {
                    let occurrence = at.max(seg.start);
                    if occurrence >= limit { break; }
                    index += 1;
                    let next = advance(schedule.anchor, schedule, index)?;
                    work += 1;
                    if work > WORK_LIMIT { return Ok(incomplete()); }
                    if next > limit { break; }
                    if next > occurrence && occurrence >= window.start {
                        let done: bool = completed.query_row(params![id, occurrence, next], |r| r.get(0))?;
                        if done { fixed.completed += 1; fixed.current_streak += 1; }
                        else { fixed.missed += 1; fixed.current_streak = 0; }
                        fixed.longest_streak = fixed.longest_streak.max(fixed.current_streak);
                        if calendar {
                            let day = activity(&mut days, &zone, occurrence)?;
                            if done { day.fixed_completed += 1; } else { day.fixed_missed += 1; }
                        }
                    }
                    at = next;
                }
            }
            RecurrenceMode::AfterCompletion => {
                seen_after = true;
                active_after |= start < end;
                if start >= end { continue; }
                let mut previous = latest(conn, habit.id, EventKind::Completion, start - 1, seg.start.max(schedule.anchor))?.map(|e| e.occurred_at);
                let mut rows = cycles.query(params![id, start, end, (WORK_LIMIT - work + 1) as i64])?;
                while let Some(row) = rows.next()? {
                    work += 1;
                    if work > WORK_LIMIT { return Ok(incomplete()); }
                    let at: i64 = row.get(0)?;
                    if previous == Some(at) { continue; } // same-second reports do not start multiple cycles
                    let answer: Option<String> = row.get(1)?;
                    time_samples |= row.get::<_, bool>(2)?;
                    if let Some(last) = previous { interval_sum += at - last; interval_count += 1; }
                    previous = Some(at);
                    after.completed_cycles += 1;
                    if answer.as_deref() == Some("on_time") { on_time += 1; }
                    else { on_time = 0; }
                    longest_on_time = longest_on_time.max(on_time);
                    if calendar { activity(&mut days, &zone, at)?.completed_cycles += 1; }
                }
            }
        }
    }
    if let Some(definition) = current.filter(|d| !d.archived) {
        if let Some(schedule) = definition.schedule {
            let seg = segments.last().expect("effective definition has a segment");
            match schedule.mode {
                RecurrenceMode::Fixed => {
                    seen_fixed = true;
                    if now >= schedule.anchor {
                        let state = due_state(&schedule, None, now)?;
                        let start = state.occurrence.max(seg.start);
                        let done = completed.query_row(params![id, start, now + 1], |r| r.get(0))?;
                        fixed.open = Some(OpenOccurrence { start, end: state.next_occurrence, completed: done });
                    }
                }
                RecurrenceMode::AfterCompletion => {
                    seen_after = true;
                    time_samples |= definition.due_clock.is_some();
                    let last = latest(conn, habit.id, EventKind::Completion, now, schedule.anchor)?.map(|e| e.occurred_at);
                    let state = due_state(&schedule, last, now)?;
                    after.current_delay_seconds = state.due.then_some(now - state.occurrence);
                }
            }
        }
    }
    let denominator = fixed.completed + fixed.missed;
    fixed.completion_rate = (denominator != 0).then(|| f64::from(fixed.completed) / f64::from(denominator));
    after.average_interval_seconds = (interval_count != 0).then(|| interval_sum as f64 / f64::from(interval_count));
    after.on_time_streak = time_samples.then_some(on_time);
    after.longest_on_time_streak = time_samples.then_some(longest_on_time);
    let open_date = fixed.open.as_ref()
        .filter(|open| (window.start..window.end).contains(&open.start))
        .map(|open| local_time(open.start, &zone).map(|time| time.date().to_string()))
        .transpose()?;
    let insight = PositiveInsight {
        window,
        fixed: seen_fixed.then_some(fixed),
        after_completion: seen_after.then_some(after),
        mixed_modes: active_fixed && active_after,
    };
    Ok(AnalyticsResult::Complete { data: PositiveAnalytics {
        insight,
        habit_id: habit.id,
        name: habit.definition.name.clone(),
        archived: habit.definition.archived,
        today: local_time(now, &zone)?.date().to_string(),
        open_date,
        activity: days.into_values().collect(),
    } })
}

struct NegativeRollup {
    insight: NegativeInsight,
    timeline: Vec<LapseDay>,
    lapses: Vec<RecordedLapse>,
}

fn negative(conn: &Connection, habit: &Habit, period: &AnalyticsPeriod, now: i64, detail: bool) -> Result<AnalyticsResult<NegativeRollup>> {
    let (window, zone) = period.window(timezone(habit), now)?;
    let last_lapse = match latest(conn, habit.id, EventKind::Lapse, now, FIRST_INSTANT)? {
        Some(event) => LastLapse::Recorded { event_id: event.id, occurred_at: event.occurred_at, elapsed_seconds: now - event.occurred_at },
        None => LastLapse::NoLapseRecorded,
    };
    let mut stmt = conn.prepare(&format!("SELECT occurred_at,id FROM habit_events INDEXED BY habit_events_status WHERE graph_id={SCOPE} AND habit_id=?1 AND kind='lapse' AND voided=0 AND occurred_at>=?2 AND occurred_at<?3 ORDER BY occurred_at DESC,id DESC LIMIT ?4"))?;
    let mut rows = stmt.query(params![habit.id.to_string(), window.start, window.end.min(now + 1), WORK_LIMIT as i64 + 1])?;
    let mut days = BTreeMap::new();
    let mut lapses = Vec::new();
    let mut count = 0;
    while let Some(row) = rows.next()? {
        count += 1;
        if count > WORK_LIMIT { return Ok(incomplete()); }
        if detail {
            let occurred_at = row.get(0)?;
            let event_id = crate::parse_id(&row.get::<_, String>(1)?)?;
            *days.entry(local_time(occurred_at, &zone)?.date()).or_insert(0) += 1;
            lapses.push(RecordedLapse { event_id, occurred_at });
        }
    }
    let insight = NegativeInsight { window, last_lapse, lapses_in_range: count as u32 };
    let timeline = days.into_iter().map(|(date, count)| LapseDay { date: date.to_string(), count }).collect();
    Ok(AnalyticsResult::Complete { data: NegativeRollup { insight, timeline, lapses } })
}

impl Graph {
    pub fn habit_positive_analytics(&self, id: Uuid, period: AnalyticsPeriod, now: i64) -> Result<AnalyticsResult<PositiveAnalytics>> {
        let tx = self.conn.unchecked_transaction()?;
        enabled(&tx)?;
        let habit = get(&tx, id)?;
        if habit.definition.kind != HabitKind::Positive { return Err(Error::Invalid("positive analytics requires a positive habit".into())); }
        let data = positive(&tx, &habit, &period, now, true)?;
        tx.commit()?;
        Ok(data)
    }

    pub fn habit_negative_analytics(&self, id: Uuid, period: AnalyticsPeriod, now: i64) -> Result<AnalyticsResult<NegativeAnalytics>> {
        let tx = self.conn.unchecked_transaction()?;
        enabled(&tx)?;
        let habit = get(&tx, id)?;
        if habit.definition.kind != HabitKind::Negative { return Err(Error::Invalid("negative analytics requires a negative habit".into())); }
        let data = match negative(&tx, &habit, &period, now, true)? {
            AnalyticsResult::Complete { data } => AnalyticsResult::Complete { data: NegativeAnalytics {
                habit_id: id,
                name: habit.definition.name,
                archived: habit.definition.archived,
                window: data.insight.window,
                last_lapse: data.insight.last_lapse,
                timeline: data.timeline,
                lapses: data.lapses,
            } },
            AnalyticsResult::Incomplete { .. } => incomplete(),
        };
        tx.commit()?;
        Ok(data)
    }

    pub fn habit_insights(&self, after: Option<Uuid>, period: AnalyticsPeriod, now: i64) -> Result<InsightsPage> {
        period.validate()?; validate_time(now)?;
        if let Some(id) = after { valid_id(id)?; }
        let tx = self.conn.unchecked_transaction()?;
        enabled(&tx)?;
        let mut cursor = after;
        let mut items = Vec::new();
        let exhausted = {
            let mut stmt = tx.prepare(&format!("SELECT id FROM habits WHERE graph_id={SCOPE} AND id>?1 ORDER BY id LIMIT {}", INSIGHTS_PAGE + 1))?;
            let mut rows = stmt.query([after.map(|id| id.to_string()).unwrap_or_default()])?;
            while items.len() < INSIGHTS_PAGE {
                let Some(row) = rows.next()? else { break; };
                let id = crate::parse_id(&row.get::<_, String>(0)?)?;
                let habit = get(&tx, id)?;
                let analytics = match habit.definition.kind {
                    HabitKind::Positive => InsightAnalytics::Positive(match positive(&tx, &habit, &period, now, false)? {
                        AnalyticsResult::Complete { data } => AnalyticsResult::Complete { data: data.insight },
                        _ => incomplete(),
                    }),
                    HabitKind::Negative => InsightAnalytics::Negative(match negative(&tx, &habit, &period, now, false)? {
                        AnalyticsResult::Complete { data } => AnalyticsResult::Complete { data: data.insight },
                        _ => incomplete(),
                    }),
                };
                cursor = Some(id);
                items.push(InsightRow { habit_id: id, name: habit.definition.name, archived: habit.definition.archived, analytics });
            }
            rows.next()?.is_none()
        };
        tx.commit()?;
        Ok(InsightsPage { items, after: cursor, exhausted })
    }
}

#[cfg(test)]
#[path = "analytics_tests.rs"]
mod tests;
