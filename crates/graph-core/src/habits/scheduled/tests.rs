use super::*;

const DAY: i64 = 86_400;

fn enabled_graph() -> Graph {
    let mut graph = Graph::in_memory().unwrap();
    graph.extension_configure("graphdesk.habits", true).unwrap();
    graph
}

fn create(graph: &mut Graph, id: u128, schedule: Option<Schedule>, archived: bool) -> Uuid {
    let id = Uuid::from_u128(id);
    graph.habit_create(HabitCreate { id, definition: HabitDefinition {
        name: format!("Habit {id}"),
        kind: if schedule.is_some() { HabitKind::Positive } else { HabitKind::Negative },
        schedule, archived, native_notifications: false, due_clock: None, negative_timezone: None,
    }}).unwrap();
    id
}

fn daily(anchor: i64, mode: RecurrenceMode) -> Schedule {
    Schedule { anchor, mode, every: 1, unit: IntervalUnit::Days, timezone: Some("UTC".into()) }
}

fn report(graph: &mut Graph, habit_id: Uuid, occurred_at: i64, recorded_at: i64) -> Uuid {
    let id = Uuid::new_v4();
    graph.habit_record(EventInput {
        id, habit_id, occurred_at, kind: EventKind::Completion, period_start: None, period_end: None,
    }, recorded_at).unwrap();
    id
}

#[test]
fn scheduled_habits_prefers_current_then_next_and_excludes_unrelated_deadlines() {
    let mut graph = enabled_graph();
    let fixed = create(&mut graph, 1, Some(daily(0, RecurrenceMode::Fixed)), false);
    let after_completion = create(&mut graph, 2, Some(daily(0, RecurrenceMode::AfterCompletion)), false);
    let hourly = create(&mut graph, 3, Some(Schedule { unit: IntervalUnit::Hours, ..daily(0, RecurrenceMode::Fixed) }), false);
    create(&mut graph, 4, Some(daily(0, RecurrenceMode::Fixed)), true);
    create(&mut graph, 5, None, false);

    let query = |start, end, cutoff| graph.habit_scheduled_day(start, end, cutoff).unwrap().rows
        .into_iter().map(|r| (r.id, r.occurrence, r.due)).collect::<Vec<_>>();
    assert_eq!(query(DAY, 2 * DAY, DAY + 3601), [(fixed, DAY, true), (hourly, DAY + 3600, true)]);
    assert_eq!(query(DAY, 2 * DAY, DAY - 1), [(fixed, DAY, false), (hourly, DAY, false)]);
    assert!(query(2 * DAY, 3 * DAY, DAY - 1).is_empty());
    assert_eq!(query(0, DAY, 1), [(fixed, 0, true), (after_completion, 0, true), (hourly, 0, true)]);

    graph.extension_configure("graphdesk.habits", false).unwrap();
    assert_eq!(graph.habit_scheduled_day(0, DAY, 1).unwrap(), ScheduledHabits::default());
    for (start, end, cutoff) in [(0, 0, 0), (1, 0, 0), (0, 3 * DAY, 0), (0, DAY, DAY), (i64::MIN, 0, 0)] {
        assert!(matches!(graph.habit_scheduled_day(start, end, cutoff), Err(Error::Invalid(_))));
    }
}

#[test]
fn scheduled_habits_applies_cutoff_and_current_voids() {
    let mut graph = enabled_graph();
    let fixed = create(&mut graph, 1, Some(daily(0, RecurrenceMode::Fixed)), false);
    let after = create(&mut graph, 2, Some(daily(0, RecurrenceMode::AfterCompletion)), false);
    report(&mut graph, fixed, DAY + 1, 2 * DAY); // backfilled after the cutoff
    report(&mut graph, fixed, 2 * DAY, 2 * DAY); // occurred at the exclusive end
    let newest_valid = report(&mut graph, after, DAY + 1, DAY + 1);
    report(&mut graph, after, DAY + 2, 2 * DAY); // ignore later receipt and use older valid report
    let query = |g: &Graph| g.habit_scheduled_day(DAY, 2 * DAY, 2 * DAY - 1).unwrap().rows;
    assert_eq!(query(&graph).into_iter().map(|r| (r.id, r.due)).collect::<Vec<_>>(), [(fixed, true)]);
    let projected = graph.habit_scheduled_day(2 * DAY, 3 * DAY, 2 * DAY - 1).unwrap();
    let after_row = projected.rows.iter().find(|r| r.id == after).unwrap();
    assert_eq!((after_row.occurrence, after_row.due), (2 * DAY + 1, false));

    let fixed_completion = report(&mut graph, fixed, DAY + 3, 2 * DAY - 1);
    let after_completion = report(&mut graph, after, 0, 0);
    assert!(!query(&graph)[0].due); // receipt exactly at cutoff is eligible
    // Voiding a report changes the historical projection regardless of cutoff.
    graph.habit_correct(fixed_completion, 0, true).unwrap();
    graph.habit_correct(newest_valid, 0, true).unwrap();
    assert_eq!(query(&graph).into_iter().map(|r| (r.id, r.occurrence, r.due)).collect::<Vec<_>>(),
        [(fixed, DAY, true), (after, DAY, true)]);
    graph.habit_correct(after_completion, 0, true).unwrap();
    assert_eq!(query(&graph).len(), 1);
}

#[test]
fn scheduled_habits_preserves_habit_zone_in_short_and_long_journal_days() {
    let mut graph = enabled_graph();
    let instant = |zone, local: &str| convert_time(zone, TimeInput::Civil { local: local.into() }).unwrap().instant;
    let ny = "America/New_York";
    let la = "America/Los_Angeles";
    let anchor = instant(la, "2024-03-09T08:30:00");
    let id = create(&mut graph, 1, Some(Schedule { timezone: Some(la.into()), ..daily(anchor, RecurrenceMode::Fixed) }), false);

    for (day, next_day, local_due, hours) in [
        ("2024-03-10T00:00:00", "2024-03-11T00:00:00", "2024-03-10T08:30:00", 23),
        ("2024-11-03T00:00:00", "2024-11-04T00:00:00", "2024-11-03T08:30:00", 25),
    ] {
        let (start, end) = (instant(ny, day), instant(ny, next_day));
        assert_eq!(end - start, hours * 3600);
        let result = graph.habit_scheduled_day(start, end, end - 1).unwrap();
        assert_eq!(result.rows.len(), 1);
        assert_eq!(result.rows[0].id, id);
        assert_eq!(result.rows[0].occurrence, instant(la, local_due));
    }
}

#[test]
fn scheduled_habits_bounds_sparse_candidates_results_and_backfilled_history() {
    let mut graph = enabled_graph();
    let n = RESULTS_PER_PAGE as u128;
    for id in (1..=n).rev() {
        create(&mut graph, id, Some(daily(5, RecurrenceMode::Fixed)), false);
    }
    assert!(!graph.habit_scheduled_day(0, DAY, 0).unwrap().truncated);
    let earliest = create(&mut graph, n + 1, Some(daily(0, RecurrenceMode::Fixed)), false);
    let result = graph.habit_scheduled_day(0, DAY, 0).unwrap();
    assert!(result.truncated);
    assert_eq!(result.rows.len(), RESULTS_PER_PAGE);
    assert_eq!(result.rows[0].id, earliest);
    assert!(result.rows[1..].iter().map(|r| r.id).eq((1..n).map(Uuid::from_u128)));

    let mut sparse = enabled_graph();
    for id in 1..=CANDIDATES_PER_REQUEST as u128 {
        create(&mut sparse, id, Some(daily(0, RecurrenceMode::Fixed)), true);
    }
    assert_eq!(sparse.habit_scheduled_day(0, DAY, 0).unwrap(), ScheduledHabits::default());
    create(&mut sparse, CANDIDATES_PER_REQUEST as u128 + 1, Some(daily(0, RecurrenceMode::Fixed)), false);
    assert_eq!(sparse.habit_scheduled_day(0, DAY, 0).unwrap(), ScheduledHabits { rows: vec![], truncated: true });

    let mut backfilled = enabled_graph();
    let habit = create(&mut backfilled, 1, Some(daily(0, RecurrenceMode::AfterCompletion)), false);
    for at in 0..COMPLETIONS_PER_HABIT as i64 {
        report(&mut backfilled, habit, at, DAY);
    }
    assert!(!backfilled.habit_scheduled_day(0, DAY, DAY - 1).unwrap().truncated);
    report(&mut backfilled, habit, COMPLETIONS_PER_HABIT as i64, DAY);
    assert_eq!(backfilled.habit_scheduled_day(0, DAY, DAY - 1).unwrap(), ScheduledHabits { rows: vec![], truncated: true });
}

#[test]
fn scheduled_habits_exposes_real_deadlines_on_matching_day_without_duplicates() {
    let mut graph = enabled_graph();
    let instant = |zone, local: &str| convert_time(zone, TimeInput::Civil { local: local.into() }).unwrap().instant;
    let la = "America/Los_Angeles";
    let anchor = instant(la, "2024-03-10T15:00:00");
    let id = Uuid::from_u128(1);
    graph.habit_create(HabitCreate { id, definition: HabitDefinition {
        name: "Explicit deadline".into(), kind: HabitKind::Positive,
        schedule: Some(Schedule { timezone: Some(la.into()), ..daily(anchor, RecurrenceMode::Fixed) }),
        archived: false, native_notifications: false, due_clock: Some("23:00".into()), negative_timezone: None,
    }}).unwrap();
    let deadline = instant(la, "2024-03-10T23:00:00");

    // The UTC deadline day contains the deadline but not its occurrence; the
    // next occurrence is also in that day and must not replace or duplicate it.
    let (day_start, day_end) = (
        instant("UTC", "2024-03-11T00:00:00"),
        instant("UTC", "2024-03-12T00:00:00"),
    );
    let result = graph.habit_scheduled_day(day_start, day_end, deadline + 60).unwrap();
    assert_eq!(result.rows.len(), 1);
    assert_eq!((result.rows[0].id, result.rows[0].occurrence, result.rows[0].deadline),
        (id, anchor, Some(deadline)));

    // The UTC occurrence day contains the occurrence but not its next-day deadline.
    let (occurrence_start, occurrence_end) = (
        instant("UTC", "2024-03-10T00:00:00"),
        instant("UTC", "2024-03-11T00:00:00"),
    );
    let occurrence_day = graph.habit_scheduled_day(occurrence_start, occurrence_end, occurrence_end - 1).unwrap();
    assert_eq!(occurrence_day.rows.len(), 1);
    assert_eq!((occurrence_day.rows[0].id, occurrence_day.rows[0].occurrence, occurrence_day.rows[0].deadline),
        (id, anchor, None));

    // When occurrence and deadline share a displayed civil date, keep one row.
    let (la_start, la_end) = (
        instant(la, "2024-03-10T00:00:00"),
        instant(la, "2024-03-11T00:00:00"),
    );
    let same_day = graph.habit_scheduled_day(la_start, la_end, deadline + 60).unwrap();
    assert_eq!(same_day.rows.len(), 1);
    assert_eq!((same_day.rows[0].occurrence, same_day.rows[0].deadline), (anchor, Some(deadline)));

    // After Completion carries its actual outstanding deadline, not a shifted one.
    let after_id = Uuid::from_u128(2);
    graph.habit_create(HabitCreate { id: after_id, definition: HabitDefinition {
        name: "Outstanding deadline".into(), kind: HabitKind::Positive,
        schedule: Some(daily(anchor, RecurrenceMode::AfterCompletion)),
        archived: false, native_notifications: false, due_clock: None, negative_timezone: None,
    }}).unwrap();
    let completed = instant(la, "2024-03-10T20:00:00");
    report(&mut graph, after_id, completed, completed);
    let outstanding = instant(la, "2024-03-11T20:00:00");
    let row = graph.habit_scheduled_day(instant(la, "2024-03-11T00:00:00"),
        instant(la, "2024-03-12T00:00:00"), outstanding + 60).unwrap().rows
        .into_iter().find(|row| row.id == after_id).unwrap();
    assert_eq!((row.occurrence, row.deadline, row.due), (outstanding, Some(outstanding), true));
}

#[test]
fn scheduled_habits_completion_query_uses_status_index_without_sorting() {
    let graph = enabled_graph();
    let sql = format!("EXPLAIN QUERY PLAN {}", completion_candidates_sql());
    let mut stmt = graph.conn.prepare(&sql).unwrap();
    let plan = stmt.query_map(params![Uuid::from_u128(1).to_string(), 0, 100], |row| row.get::<_, String>(3))
        .unwrap().collect::<rusqlite::Result<Vec<_>>>().unwrap().join("\n");
    assert!(plan.contains("SEARCH habit_events USING INDEX habit_events_status"), "{plan}");
    assert!(!plan.contains("TEMP B-TREE"), "{plan}");
}
