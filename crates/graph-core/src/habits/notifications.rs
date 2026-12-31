use super::*;

/// Zero for ordinary due, or the specific expired Snooze generation.
pub(super) fn opportunity(conn: &Connection, id: Uuid, state: &DueState, snooze: &snooze::StoredSnooze, now: i64) -> Result<Option<i64>> {
    let mut stmt = conn.prepare_cached(&format!("SELECT occurrence,snooze_generation FROM habit_notification_ledger WHERE graph_id={SCOPE} AND habit_id=?1"))?;
    let prior: Option<(i64, i64)> = stmt.query_row([id.to_string()], |r| Ok((r.get(0)?, r.get(1)?))).optional()?;
    let cycle = snooze.expired_generation(state, now);
    if prior.is_some_and(|(occurrence, generation)| state.occurrence < occurrence || (state.occurrence == occurrence && cycle <= generation)) {
        return Ok(None);
    }
    Ok(Some(cycle))
}

impl Graph {
    /// Revalidate immediately before dispatch. Claims (not visible notifications)
    /// are final across restart, including failures and uncertain OS outcomes.
    pub fn habit_claim_notifications(&mut self, attempt_id: Uuid, now: i64, include_name: bool, still_allowed: impl FnOnce() -> bool) -> Result<(usize, Option<String>)> {
        valid_id(attempt_id)?; validate_time(now)?;
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        enabled(&tx)?;
        let mut count = 0;
        let mut name = None;
        let attempt = attempt_id.to_string();
        {
            let mut claim = tx.prepare(&format!("INSERT INTO habit_notification_ledger (graph_id,habit_id,occurrence,snooze_generation,attempt_id,attempted_at,api_state)
                VALUES({SCOPE},?1,?2,?3,?4,?5,'attempted') ON CONFLICT(graph_id,habit_id) DO UPDATE SET occurrence=excluded.occurrence,
                snooze_generation=excluded.snooze_generation,attempt_id=excluded.attempt_id,attempted_at=excluded.attempted_at,api_state='attempted'"))?;
            let mut opted_in = tx.prepare(&format!("SELECT id FROM habits WHERE graph_id={SCOPE} AND id>?1 AND id<=?2
                AND json_extract(definition_json,'$.native_notifications')=1 AND json_extract(definition_json,'$.kind')='positive'
                AND COALESCE(json_extract(definition_json,'$.archived'),0)=0 ORDER BY id LIMIT {CANDIDATES_PER_REQUEST}"))?;
            let mut after = String::new();
            loop {
                let ids = candidate_ids(&tx, &after)?;
                let n = ids.len().min(CANDIDATES_PER_REQUEST);
                let Some(end) = ids[..n].last() else { break; };
                let rows = opted_in.query_map(params![after, end], |r| r.get::<_, String>(0))?;
                for id in rows {
                    let habit = get(&tx, crate::parse_id(&id?)?)?;
                    let (_, state) = positive_state(&tx, &habit, now)?;
                    if !state.due { continue; }
                    let stored = snooze::StoredSnooze::load(&tx, habit.id)?;
                    if stored.effective(&state, now).is_some() { continue; }
                    let Some(cycle) = opportunity(&tx, habit.id, &state, &stored, now)? else { continue; };
                    claim.execute(params![habit.id.to_string(), state.occurrence, cycle, attempt, now])?;
                    count += 1;
                    name = if count == 1 && include_name { Some(habit.definition.name) } else { None };
                }
                if ids.len() == n { break; }
                after.clone_from(end);
            }
        }
        if count > 0 && !still_allowed() { return Ok((0,None)); } // drop/rollback the whole claim
        tx.commit()?;
        Ok((count, name))
    }

    pub fn habit_notification_api_result(&mut self, attempt_id: Uuid, queued: bool) -> Result<()> {
        let tx = self.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        enabled(&tx)?;
        let attempt = attempt_id.to_string();
        let state = if queued { "queued" } else { "failed" };
        tx.execute(&format!("UPDATE habit_notification_ledger SET api_state=?2 WHERE graph_id={SCOPE} AND attempt_id=?1 AND api_state='attempted'"), params![attempt, state])?;
        tx.commit()?;
        Ok(())
    }
}
