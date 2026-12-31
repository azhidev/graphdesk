//! One CAS generation and one retry receipt per habit, never a delivery log.
use super::*;

const MAX_DELAY: i64 = 30 * 24 * 60 * 60;

#[derive(Default)]
pub(super) struct StoredSnooze {
    generation: i64,
    occurrence: Option<i64>,
    set_at: Option<i64>,
    effective_until: Option<i64>,
}

impl StoredSnooze {
    pub(super) fn load(conn: &Connection, id: Uuid) -> Result<Self> {
        let mut stmt = conn.prepare_cached(&format!("SELECT generation,occurrence,set_at,effective_until FROM habit_snoozes WHERE graph_id={SCOPE} AND habit_id=?1"))?;
        Ok(stmt.query_row([id.to_string()], |r| {
            Ok(Self { generation: r.get(0)?, occurrence: r.get(1)?, set_at: r.get(2)?, effective_until: r.get(3)? })
        }).optional()?.unwrap_or_default())
    }

    pub(super) fn effective(&self, state: &DueState, now: i64) -> Option<i64> {
        self.effective_until.filter(|&until| state.due && self.occurrence == Some(state.occurrence)
            && self.set_at.is_some_and(|at| now >= at) && now < until)
    }

    pub(super) fn next_transition(&self, state: &DueState, now: i64) -> Option<i64> {
        if !state.due || self.occurrence != Some(state.occurrence) { return None; }
        self.set_at.filter(|&at| at > now).or_else(|| self.effective(state, now))
    }

    pub(super) fn expired_generation(&self, state: &DueState, now: i64) -> i64 {
        if state.due && self.occurrence == Some(state.occurrence) && self.effective_until.is_some_and(|until| now >= until) {
            self.generation
        } else { 0 }
    }
}

pub(super) fn reminder_state(conn: &Connection, id: Uuid, state: &DueState, now: i64) -> Result<Option<ReminderState>> {
    if !state.due { return Ok(None); }
    let stored = StoredSnooze::load(conn, id)?;
    Ok(Some(ReminderState { generation: stored.generation, snoozed_until: stored.effective(state, now) }))
}

/// Called in the same immediate transaction as the invalidating mutation,
/// including when the state does not exist yet (a pre-mutation preview may).
pub(super) fn invalidate(conn: &Connection, id: Uuid) -> Result<()> {
    conn.execute(&format!("INSERT INTO habit_snoozes(graph_id,habit_id,generation) VALUES({SCOPE},?1,1)
        ON CONFLICT(graph_id,habit_id) DO UPDATE SET generation=generation+1,occurrence=NULL,set_at=NULL,requested_until=NULL,effective_until=NULL"), [id.to_string()])?;
    Ok(())
}

fn conflict() -> Error { Error::Conflict("habit reminder changed; reload before snoozing".into()) }
fn invalid_deadline() -> Error { Error::Invalid("snooze deadline must be in the future and within 30 days".into()) }

fn check_guard(conn: &Connection, habit: &Habit, guard: &SnoozeGuard, stored: &StoredSnooze, now: i64) -> Result<DueState> {
    validate_time(now)?;
    if habit.revision != guard.expected_revision || stored.generation != guard.generation { return Err(conflict()); }
    if habit.definition.archived || habit.definition.kind != HabitKind::Positive {
        return Err(Error::Invalid("only active positive habit reminders can be snoozed".into()));
    }
    let (_, state) = positive_state(conn, habit, now)?;
    if !state.due || state.occurrence != guard.occurrence { return Err(conflict()); }
    Ok(state)
}

fn deadline(schedule: &Schedule, state: &DueState, choice: &SnoozeChoice, now: i64, confirmed: Option<&SnoozePreview>) -> Result<SnoozePreview> {
    let (requested_until, resolution) = match choice {
        SnoozeChoice::Duration { seconds } => {
            if !(1..=MAX_DELAY).contains(seconds) { return Err(invalid_deadline()); }
            // Start the duration at preview, not at each submission/retry. Reject
            // a proposal made before the occurrence or ahead of the server clock.
            let requested = if let Some(preview) = confirmed {
                let start = preview.requested_until.checked_sub(*seconds).ok_or_else(invalid_deadline)?;
                if start < state.occurrence || start > now { return Err(conflict()); }
                preview.requested_until
            } else { now.checked_add(*seconds).ok_or_else(invalid_deadline)? };
            (requested, SnoozeResolution::Exact)
        }
        SnoozeChoice::Until { local } => {
            let time = convert_time(schedule.timezone.as_deref().unwrap_or("UTC"), TimeInput::Civil { local: local.clone() })?;
            let resolution = match time.resolution {
                "fold" => SnoozeResolution::Fold,
                "gap" => SnoozeResolution::Gap,
                _ => SnoozeResolution::Exact,
            };
            (time.instant, resolution)
        }
    };
    validate_time(requested_until)?;
    if requested_until <= now || requested_until - now > MAX_DELAY { return Err(invalid_deadline()); }
    let effective_until = match schedule.mode {
        RecurrenceMode::Fixed => requested_until.min(state.next_occurrence),
        RecurrenceMode::AfterCompletion => requested_until,
    };
    Ok(SnoozePreview { requested_until, effective_until, resolution })
}

impl Graph {
    pub fn habit_snooze_preview(&self, guard: &SnoozeGuard, choice: &SnoozeChoice, now: i64) -> Result<SnoozePreview> {
        let tx = self.conn.unchecked_transaction()?;
        enabled(&tx)?;
        let habit = get(&tx, guard.habit_id)?;
        let stored = StoredSnooze::load(&tx, habit.id)?;
        let state = check_guard(&tx, &habit, guard, &stored, now)?;
        let result = deadline(habit.definition.schedule.as_ref().unwrap(), &state, choice, now, None)?;
        tx.commit()?;
        Ok(result)
    }

    pub fn habit_snooze(&mut self, request: SnoozeMutation, now: i64) -> Result<SnoozeReceipt> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        enabled(&tx)?;
        valid_id(request.id)?;
        let habit = get(&tx, request.guard.habit_id)?;
        let id = request.id.to_string();
        let payload = serde_json::to_string(&request).map_err(|_| Error::Invalid("invalid snooze request".into()))?;
        let generation = revision_next(request.guard.generation)?;
        let prior: Option<String> = tx.query_row(&format!("SELECT last_request FROM habit_snoozes WHERE graph_id={SCOPE} AND habit_id=?1 AND last_id=?2"), params![habit.id.to_string(), id], |r| r.get(0)).optional()?;
        if let Some(prior) = prior {
            if prior != payload { return Err(conflict()); }
            tx.commit()?;
            return Ok(SnoozeReceipt { generation });
        }
        let stored = StoredSnooze::load(&tx, habit.id)?;
        let state = check_guard(&tx, &habit, &request.guard, &stored, now)?;
        let (occurrence, set_at, requested, effective) = match (&request.choice, &request.preview) {
            (Some(choice), Some(preview)) => {
                let verified = deadline(habit.definition.schedule.as_ref().unwrap(), &state, choice, now, Some(preview))?;
                if &verified != preview { return Err(conflict()); }
                (Some(state.occurrence), Some(now), Some(verified.requested_until), Some(verified.effective_until))
            }
            (None, None) if stored.effective(&state, now).is_some() => (None, None, None, None),
            (None, None) => return Err(conflict()),
            _ => return Err(Error::Invalid("a snooze choice and deadline preview are required together".into())),
        };
        tx.execute(&format!("INSERT INTO habit_snoozes(graph_id,habit_id,generation,occurrence,set_at,requested_until,effective_until,last_id,last_request)
            VALUES({SCOPE},?1,?2,?3,?4,?5,?6,?7,?8) ON CONFLICT(graph_id,habit_id) DO UPDATE SET generation=excluded.generation,
            occurrence=excluded.occurrence,set_at=excluded.set_at,requested_until=excluded.requested_until,
            effective_until=excluded.effective_until,last_id=excluded.last_id,last_request=excluded.last_request"),
            params![habit.id.to_string(),generation,occurrence,set_at,requested,effective,id,payload])?;
        tx.commit()?;
        Ok(SnoozeReceipt { generation })
    }
}
