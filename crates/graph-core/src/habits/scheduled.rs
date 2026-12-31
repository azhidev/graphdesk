use super::*;

const MAX_DAY_SECONDS: i64 = 48 * 60 * 60;
const COMPLETIONS_PER_HABIT: usize = 32;

fn completion_candidates_sql() -> String {
    // The existing partial status index bounds the occurrence seek and supports
    // the order without a temp sort. Filter receipt times in Rust: filtering
    // them before LIMIT would allow SQLite to scan unbounded backfilled reports.
    format!("SELECT occurred_at,recorded_at FROM habit_events INDEXED BY habit_events_status
        WHERE graph_id={SCOPE} AND habit_id=?1 AND kind='completion' AND voided=0
        AND occurred_at>=?2 AND occurred_at<=?3 ORDER BY occurred_at DESC,id DESC LIMIT {}",
        COMPLETIONS_PER_HABIT + 1)
}

impl Graph {
    /// A bounded, read-only Journal projection for `[start, end)` in Unix
    /// seconds. Use now for today or a future day, and `end - 1` for past days.
    /// Uses current definitions and void flags, and only reports that occurred
    /// and were recorded by `evaluated_at`. Disabled Habits returns no rows.
    /// This is not an occurrence ledger. A truncated answer may omit earlier
    /// occurrences outside the scanned candidate window or unresolved history.
    pub fn habit_scheduled_day(&self, start: i64, end: i64, evaluated_at: i64) -> Result<ScheduledHabits> {
        validate_time(start)?;
        validate_time(end)?;
        validate_time(evaluated_at)?;
        // A local day can be shorter or longer than 24h across timezone shifts.
        if !(1..=MAX_DAY_SECONDS).contains(&(end - start)) || evaluated_at >= end {
            return Err(Error::Invalid("invalid scheduled habit day or evaluation cutoff".into()));
        }

        let tx = self.conn.unchecked_transaction()?;
        if !is_enabled(&tx)? {
            return Ok(ScheduledHabits::default());
        }
        // Apply the raw ID budget before testing definition or occurrence. This
        // bounds work even if all habits are archived or none occur in this day.
        let ids = candidate_ids(&tx, "")?;
        let mut result = ScheduledHabits { rows: vec![], truncated: ids.len() > CANDIDATES_PER_REQUEST };
        {
            let mut stmt = tx.prepare(&completion_candidates_sql())?;
            'habits: for raw in ids.iter().take(CANDIDATES_PER_REQUEST) {
                let id = crate::parse_id(raw)?;
                let habit = get(&tx, id)?;
                let definition = habit.definition;
                if definition.archived || definition.kind != HabitKind::Positive {
                    continue;
                }
                let Some(schedule) = definition.schedule else { continue };
                if schedule.anchor >= end {
                    continue;
                }

                let mut matching = stmt.query(params![raw, schedule.anchor, evaluated_at])?;
                let mut completion = None;
                let mut examined = 0;
                while let Some(row) = matching.next()? {
                    if examined == COMPLETIONS_PER_HABIT {
                        // Don't invent a deadline/due state when the cutoff
                        // might admit older completions beyond the budget.
                        result.truncated = true;
                        continue 'habits;
                    }
                    examined += 1;
                    if row.get::<_, i64>(1)? <= evaluated_at {
                        completion = Some(row.get(0)?);
                        break;
                    }
                }

                let state = due_state(&schedule, completion, evaluated_at)?;
                let day = start..end;
                let explicit_clock = if schedule.mode == RecurrenceMode::Fixed {
                    definition.due_clock.as_deref()
                } else {
                    None
                };
                let current_deadline = match (schedule.mode, explicit_clock) {
                    (RecurrenceMode::Fixed, Some(clock)) => {
                        Some(super::super::schedule::explicit_deadline(&schedule, clock, state.occurrence)?)
                    }
                    (RecurrenceMode::AfterCompletion, _) => Some(state.next_occurrence),
                    _ => None,
                };
                let next_deadline = match (schedule.mode, explicit_clock) {
                    (RecurrenceMode::Fixed, Some(clock)) => {
                        Some(super::super::schedule::explicit_deadline(&schedule, clock, state.next_occurrence)?)
                    }
                    (RecurrenceMode::AfterCompletion, _) => Some(state.next_occurrence),
                    _ => None,
                };
                let (occurrence, due, deadline) =
                    if current_deadline.is_some_and(|deadline| day.contains(&deadline)) {
                        (state.occurrence, state.due, current_deadline)
                    } else if next_deadline.is_some_and(|deadline| day.contains(&deadline)) {
                        (state.next_occurrence, false, next_deadline)
                    } else if day.contains(&state.occurrence) {
                        (state.occurrence, state.due, None)
                    } else if day.contains(&state.next_occurrence) {
                        (state.next_occurrence, false, None)
                    } else {
                        continue;
                    };
                result.rows.push(ScheduledHabit { id, name: definition.name, occurrence, due, deadline });
            }
        }
        result.rows.sort_unstable_by_key(|row| (row.occurrence, row.id));
        result.truncated |= result.rows.len() > RESULTS_PER_PAGE;
        result.rows.truncate(RESULTS_PER_PAGE);
        tx.commit()?;
        Ok(result)
    }
}

#[cfg(test)]
#[path = "scheduled/tests.rs"]
mod tests;
