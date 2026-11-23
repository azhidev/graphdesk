use super::*;

fn definition() -> HabitDefinition {
    HabitDefinition { name:"Walk".into(),kind:HabitKind::Positive,schedule:Some(Schedule { anchor:0,every:1,unit:IntervalUnit::Days,mode:RecurrenceMode::Fixed,timezone:Some("UTC".into()) }),archived:false,native_notifications:false,due_clock:None,negative_timezone:None }
}
fn setup() -> (Graph,HabitCreate) {
    let mut g = Graph::in_memory().unwrap();
    g.extension_configure("graphdesk.habits",true).unwrap();
    let create = HabitCreate { id:Uuid::new_v4(),definition:definition() };
    g.habit_create(create.clone()).unwrap(); (g,create)
}
fn completion(habit_id:Uuid,at:i64) -> EventInput {
    EventInput { id:Uuid::new_v4(),habit_id,kind:EventKind::Completion,occurred_at:at,period_start:None,period_end:None }
}

#[test]
fn native_notification_ledger_deduplicates_reopen_clock_and_snooze_cycles() {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join("notifications.db");
    let mut g = Graph::create(&path).unwrap();
    g.extension_configure("graphdesk.habits", true).unwrap();
    let id = Uuid::new_v4();
    let mut d = definition();
    g.habit_create(HabitCreate { id, definition:d.clone() }).unwrap();
    assert!(!g.habit_native_reminders(None, 10).unwrap().has_opportunities);
    assert_eq!(g.habit_native_reminders(None, 10).unwrap().summary.active_count, 1);
    d.native_notifications = true;
    g.habit_update(id, 0, d.clone()).unwrap();
    let due = |g: &Graph, at| g.habit_native_reminders(None, at).unwrap().has_opportunities;
    let cycle = |g: &Graph| g.conn.query_row("SELECT snooze_generation FROM habit_notification_ledger", [], |r| r.get::<_, i64>(0)).unwrap();
    assert!(due(&g, 10));
    let attempt = Uuid::new_v4();
    assert_eq!(g.habit_claim_notifications(attempt, 10, false, || true).unwrap(), (1,None));
    assert_eq!(cycle(&g), 0);
    drop(g); // uncertain handoff: no API ack recorded
    let mut g = Graph::open(&path).unwrap();
    assert!(!due(&g, 10));
    assert_eq!(g.habit_claim_notifications(attempt, 11, true, || true).unwrap(), (0,None));
    for now in [11, 1000] {
        let r = delay(&g, id, now, 60);
        g.habit_snooze(r, now).unwrap();
        assert!(!due(&g, now + 59));
        assert!(due(&g, now + 60));
        let attempt = Uuid::new_v4();
        assert_eq!(g.habit_claim_notifications(attempt, now + 60, true, || true).unwrap(), (1,Some(d.name.clone())));
        assert!(cycle(&g) > 0);
        g.habit_notification_api_result(attempt, false).unwrap();
        assert!(!due(&g, now + 61));
    }
    assert!(due(&g, 86400));
    assert_eq!(g.habit_claim_notifications(Uuid::new_v4(), 86400, false, || true).unwrap().0, 1);
    assert_eq!(cycle(&g), 0);
    assert!(!due(&g, 86401));
    assert!(!due(&g, 1500));
    assert_eq!(g.conn.query_row("SELECT count(*) FROM habit_notification_ledger", [], |r| r.get::<_, i64>(0)).unwrap(), 1);
    g.extension_configure("graphdesk.habits", false).unwrap();
    assert!(g.habit_native_reminders(None, 10).is_err());
    assert!(g.habit_claim_notifications(Uuid::new_v4(), 86400, false, || true).is_err());
    let mut other = Graph::create(dir.path().join("other.db")).unwrap();
    other.extension_configure("graphdesk.habits", true).unwrap();
    other.habit_create(HabitCreate { id, definition:d }).unwrap();
    assert!(due(&other, 10));
}

#[test]
fn native_group_claim_revalidates_each_habit_without_consuming_ineligible_rows() {
    let (mut g, _) = setup();
    let mut d = definition();
    d.native_notifications = true;
    d.schedule.as_mut().unwrap().mode = RecurrenceMode::AfterCompletion;
    let ids = (1..=6).map(Uuid::from_u128).collect::<Vec<_>>();
    for &id in &ids { g.habit_create(HabitCreate {id,definition:d.clone()}).unwrap(); }
    let scan = g.habit_native_reminders(None, 10).unwrap();
    assert!(scan.has_opportunities);
    g.habit_record(completion(ids[0], 11), 11).unwrap();
    g.habit_update(ids[1], 0, HabitDefinition { archived:true, ..d.clone() }).unwrap();
    g.habit_update(ids[2], 0, HabitDefinition { native_notifications:false, ..d.clone() }).unwrap();
    let r = delay(&g, ids[3], 11, 300);
    g.habit_snooze(r, 11).unwrap();
    let mut moved = d.clone(); moved.schedule.as_mut().unwrap().anchor = 100;
    g.habit_update(ids[4], 0, moved).unwrap();
    let attempt = Uuid::new_v4();
    assert_eq!(g.habit_claim_notifications(attempt, 11, false, || true).unwrap(), (1,None));
    g.habit_notification_api_result(attempt, true).unwrap();
    assert_eq!(g.conn.query_row("SELECT api_state FROM habit_notification_ledger", [], |r| r.get::<_, String>(0)).unwrap(), "queued");
    assert!(g.habit_native_reminders(None, 86411).unwrap().has_opportunities);
    assert_eq!(g.habit_claim_notifications(Uuid::new_v4(), 86411, false, || true).unwrap().0, 3);
    d.kind = HabitKind::Negative; d.schedule = None;
    assert!(g.habit_create(HabitCreate { id:Uuid::new_v4(), definition:d }).is_err());
}

#[test]
fn native_catch_up_claims_all_pages_atomically_without_overflow_or_later_replay() {
    let (mut g, _) = setup();
    let count = CANDIDATES_PER_REQUEST * 2 + 7;
    let mut d = definition(); d.native_notifications = true;
    for i in 1..=count { g.habit_create(HabitCreate { id:Uuid::from_u128(i as u128), definition:d.clone() }).unwrap(); }
    let first = g.habit_native_reminders(None, 10).unwrap();
    assert!(!first.summary.exhausted && first.has_opportunities);
    let attempt = Uuid::new_v4();
    assert_eq!(g.habit_claim_notifications(attempt, 10, true, || false).unwrap(), (0,None));
    g.conn.execute_batch("CREATE TEMP TRIGGER fail_late BEFORE INSERT ON habit_notification_ledger WHEN NEW.habit_id > '00000000-0000-0000-0000-000000000078' BEGIN SELECT RAISE(ABORT, 'late page'); END;").unwrap();
    assert!(g.habit_claim_notifications(attempt, 10, false, || true).is_err());
    assert_eq!(g.conn.query_row("SELECT count(*) FROM habit_notification_ledger", [], |r| r.get::<_,i64>(0)).unwrap(), 0);
    g.conn.execute_batch("DROP TRIGGER fail_late").unwrap();
    assert_eq!(g.habit_claim_notifications(attempt, 10, true, || true).unwrap(), (count,None));
    g.habit_notification_api_result(attempt, true).unwrap();
    assert_eq!(g.conn.query_row("SELECT count(*) FROM habit_notification_ledger WHERE api_state='queued'", [], |r| r.get::<_,i64>(0)).unwrap(), count as i64);
    assert_eq!(g.habit_claim_notifications(Uuid::new_v4(), 11, false, || true).unwrap(), (0,None));
}

fn guard(g: &Graph, id: Uuid, now: i64) -> SnoozeGuard {
    let status = g.habit_status(id, now).unwrap();
    SnoozeGuard { habit_id: id, expected_revision: g.habit_get(id).unwrap().revision,
        generation: status.reminder.unwrap().generation, occurrence: status.positive.unwrap().occurrence }
}
fn delay(g: &Graph, id: Uuid, now: i64, seconds: i64) -> SnoozeMutation {
    let guard = guard(g, id, now);
    let choice = SnoozeChoice::Duration { seconds };
    let preview = g.habit_snooze_preview(&guard, &choice, now).unwrap();
    SnoozeMutation { id: Uuid::new_v4(), guard, choice: Some(choice), preview: Some(preview) }
}
fn active(g: &Graph, now: i64) -> (usize, Option<i64>) {
    let page = g.habit_active_reminders(None, now).unwrap();
    (page.active_count, page.next_transition)
}

#[test]
fn snooze_elapsed_validation_and_fixed_preview_boundary() {
    let (mut g, c) = setup();
    for seconds in [900, 1800, 3600, 10800, 23] {
        assert_eq!(delay(&g, c.id, 10, seconds).preview.unwrap(), SnoozePreview { requested_until: 10 + seconds, effective_until: 10 + seconds, resolution: SnoozeResolution::Exact });
    }
    let guard = guard(&g, c.id, 10);
    for seconds in [i64::MIN, 0, 2592001, i64::MAX] {
        assert!(g.habit_snooze_preview(&guard, &SnoozeChoice::Duration { seconds }, 10).is_err());
    }
    let r = delay(&g, c.id, 10, 30 * 3600);
    assert_eq!(r.preview.as_ref().unwrap().requested_until, 108010);
    assert_eq!(r.preview.as_ref().unwrap().effective_until, 86400);
    assert!(g.habit_snooze(r.clone(), 86400).is_err());
    let mut forged = r.clone();
    forged.preview.as_mut().unwrap().effective_until = 90000;
    assert!(g.habit_snooze(forged, 11).is_err());
    g.habit_snooze(r, 11).unwrap();
    assert_eq!(active(&g, 10), (1, Some(11))); // rollback before creation
    assert_eq!(active(&g, 11), (0, Some(86400)));
    assert_eq!(active(&g, 86399), (0, Some(86400)));
    assert_eq!(active(&g, 86400), (1, Some(172800)));
    assert_eq!(g.habit_reminders(None, 12).unwrap().due_count, 1);
    let page = g.habit_query(HabitFilter::Due, None, 30, 12).unwrap();
    assert_eq!(page.habits[0].id, c.id);
    assert!(page.statuses[0].positive.as_ref().unwrap().due);
    assert_eq!(page.statuses[0].reminder.as_ref().unwrap().snoozed_until, Some(86400));
}

#[test]
fn snooze_custom_until_validates_zone_gap_fold_and_range() {
    let (mut g, mut c) = setup();
    let s = c.definition.schedule.as_mut().unwrap();
    s.timezone = Some("America/New_York".into());
    s.mode = RecurrenceMode::AfterCompletion;
    g.habit_update(c.id, 0, c.definition).unwrap();
    let preview = |local: &str, now| g.habit_snooze_preview(&guard(&g, c.id, now), &SnoozeChoice::Until { local: local.into() }, now);
    for (local, at, resolution) in [("2024-03-10T02:30:17", 1710055817, SnoozeResolution::Gap), ("2024-11-03T01:30:17", 1730611817, SnoozeResolution::Fold)] {
        assert_eq!(preview(local, at - 120).unwrap(), SnoozePreview { requested_until: at, effective_until: at, resolution });
        assert!(preview(local, at).is_err());
        assert!(preview(local, at - 2592001).is_err());
    }
    let now = 1710055800;
    for invalid in ["2024-02-30T02:00:00", "2024-03-10T25:00:00", "2024-03-10T02:30:00Z", "0000-01-01T00:00:00", "10000-01-01T00:00:00"] {
        assert!(preview(invalid, now).is_err(), "{invalid}");
    }
    let near_end = 253402300000;
    assert!(g.habit_snooze_preview(&guard(&g, c.id, near_end), &SnoozeChoice::Duration { seconds: 900 }, near_end).is_err());
}

#[test]
fn snooze_after_completion_reopens_isolated_and_survives_disable() {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join("a.db");
    let id = Uuid::new_v4();
    let mut d = definition();
    d.schedule.as_mut().unwrap().mode = RecurrenceMode::AfterCompletion;
    {
        let mut g = Graph::create(&path).unwrap();
        g.extension_configure("graphdesk.habits", true).unwrap();
        g.habit_create(HabitCreate { id, definition: d.clone() }).unwrap();
        let r = delay(&g, id, 100000, 108000);
        g.habit_snooze(r, 100001).unwrap();
        assert_eq!(active(&g, 100001), (0, Some(208000)));
        g.extension_configure("graphdesk.habits", false).unwrap();
        assert!(g.habit_active_reminders(None, 100001).is_err());
    }
    let mut b = Graph::create(dir.path().join("b.db")).unwrap();
    b.extension_configure("graphdesk.habits", true).unwrap();
    b.habit_create(HabitCreate { id, definition: d }).unwrap();
    assert_eq!(active(&b, 100001), (1, None));
    let mut a = Graph::open(&path).unwrap();
    assert!(a.habit_active_reminders(None, 100001).is_err());
    a.extension_configure("graphdesk.habits", true).unwrap();
    assert_eq!(active(&a, 207999), (0, Some(208000)));
    assert_eq!(active(&a, 208000), (1, None));
    let done = a.habit_record(completion(id, 120000), 120000).unwrap();
    assert_eq!(active(&a, 120000), (0, Some(206400)));
    a.habit_correct(done.id, 0, true).unwrap();
    assert_eq!(active(&a, 110000), (1, None)); // correction + rollback cannot restore
}

#[test]
fn snooze_cas_retry_cancel_and_invalidation_are_atomic() {
    let (mut g, c) = setup();
    let id = c.id;
    let r = delay(&g, id, 100, 900);
    let stale = delay(&g, id, 100, 1800);
    let ack = g.habit_snooze(r.clone(), 101).unwrap();
    assert_eq!(g.habit_snooze(r.clone(), 1000).unwrap(), ack);
    assert!(g.habit_snooze(stale, 102).is_err());
    let mut reused = r.clone();
    reused.choice = Some(SnoozeChoice::Duration { seconds: 1800 });
    assert!(g.habit_snooze(reused, 102).is_err());
    let cancel = SnoozeMutation { id: Uuid::new_v4(), guard: guard(&g, id, 102), choice: None, preview: None };
    let next = g.habit_snooze(cancel.clone(), 102).unwrap();
    assert_eq!(g.habit_snooze(cancel, 86400).unwrap(), next);
    assert_eq!(active(&g, 101).0, 1);
    assert!(g.habit_snooze(r, 103).is_err());
    let r = delay(&g, id, 103, 900);
    let ack = g.habit_snooze(r.clone(), 103).unwrap();
    assert!(g.habit_record(completion(id, 105), 104).is_err());
    assert_eq!(active(&g, 104).0, 0);
    let competing = delay(&g, id, 104, 1800);
    let input = completion(id, 105);
    let done = g.habit_record(input.clone(), 105).unwrap();
    assert_eq!(active(&g, 104).0, 1);
    g.habit_correct(done.id, 0, true).unwrap();
    assert!(g.habit_snooze(competing, 106).is_err());
    assert_eq!(g.habit_snooze(r, 106).unwrap(), ack); // receipt only; no resurrect
    assert_eq!(active(&g, 106).0, 1);
    let r = delay(&g, id, 106, 900);
    g.habit_snooze(r, 106).unwrap();
    g.habit_record(input, 107).unwrap(); // existing event retry does not cancel again
    assert_eq!(active(&g, 107).0, 0);
    g.habit_correct(done.id, 1, false).unwrap();
    assert_eq!(active(&g, 104).0, 1);
}

#[test]
fn snooze_survives_rename_but_not_archival_or_schedule_edit() {
    let (mut g, c) = setup();
    let mut d = c.definition;
    let id = c.id;
    let r = delay(&g, id, 100, 900);
    g.habit_snooze(r, 100).unwrap();
    d.name = "Rename".into();
    g.habit_update(id, 0, d.clone()).unwrap();
    assert_eq!(active(&g, 100).0, 0);
    let stale = delay(&g, id, 100, 900);
    d.archived = true;
    let archived = g.habit_update(id, 1, d.clone()).unwrap();
    assert!(g.habit_status(id, 100).unwrap().reminder.is_none());
    d.archived = false;
    g.habit_update(id, archived.revision, d.clone()).unwrap();
    assert_eq!(active(&g, 100).0, 1);
    assert!(g.habit_snooze(stale, 100).is_err());
    let r = delay(&g, id, 100, 900);
    g.habit_snooze(r, 100).unwrap();
    d.schedule.as_mut().unwrap().every = 2;
    g.habit_update(id, 3, d).unwrap();
    assert_eq!(active(&g, 100).0, 1);
    let negative = Uuid::new_v4();
    g.habit_create(HabitCreate { id: negative, definition: HabitDefinition { name: "Avoid".into(), kind: HabitKind::Negative, schedule: None, archived: false, native_notifications: false, due_clock:None, negative_timezone:None }}).unwrap();
    let ineligible = SnoozeGuard { habit_id: negative, expected_revision: 0, generation: 0, occurrence: 0 };
    assert!(g.habit_snooze_preview(&ineligible, &SnoozeChoice::Duration { seconds: 900 }, 100).is_err());
}

#[test]
fn snooze_writer_order_across_connections_and_completion_rollback() {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join("race.db");
    let mut a = Graph::create(&path).unwrap();
    a.extension_configure("graphdesk.habits", true).unwrap();
    let id = Uuid::new_v4();
    a.habit_create(HabitCreate { id, definition: definition() }).unwrap();
    let mut b = Graph::open(&path).unwrap();
    let stale = delay(&b, id, 10, 1800);
    let first = delay(&a, id, 10, 900);
    a.habit_snooze(first, 10).unwrap();
    assert!(b.habit_snooze(stale, 10).is_err());
    assert_eq!(active(&b, 10), (0, Some(910)));

    // Fail after the completion INSERT, inside the same transaction. Neither
    // the event nor the change to reminder state may survive.
    b.conn.execute_batch("CREATE TEMP TRIGGER failed_clear BEFORE UPDATE ON habit_snoozes BEGIN SELECT RAISE(ABORT, 'injected failure'); END;").unwrap();
    let input = completion(id, 11);
    assert!(b.habit_record(input.clone(), 11).is_err());
    assert!(a.habit_events(id, None, 10).unwrap().is_empty());
    assert_eq!(active(&a, 11), (0, Some(910)));
    b.conn.execute_batch("DROP TRIGGER failed_clear").unwrap();
    b.habit_record(input, 11).unwrap();
    assert_eq!(a.habit_events(id, None, 10).unwrap().len(), 1);
    assert_eq!(active(&a, 10).0, 1); // real completion cancels even before its time on rollback
}

#[test]
fn reminders_bound_sparse_pages_and_aggregate_exactly() {
    let mut g = Graph::in_memory().unwrap();
    g.extension_configure("graphdesk.habits", true).unwrap();
    let budget = CANDIDATES_PER_REQUEST as u128;
    let id = Uuid::from_u128;
    for i in 1..=2 * budget + 1 {
        let mut d = definition();
        if i <= budget {
            if i % 2 == 0 {
                d.archived = true;
            } else {
                d.kind = HabitKind::Negative;
                d.schedule = None;
            }
        } else if i == 2 * budget + 1 {
            d.schedule.as_mut().unwrap().anchor = 11;
        }
        g.habit_create(HabitCreate { id: id(i), definition: d }).unwrap();
    }
    let first = g.habit_reminders(None, 10).unwrap();
    assert_eq!(first, HabitReminderPage { due_count: 0, next_transition: None, after: Some(id(budget)), exhausted: false });
    let second = g.habit_reminders(first.after, 10).unwrap();
    assert_eq!(second, HabitReminderPage { due_count: CANDIDATES_PER_REQUEST, next_transition: Some(86400), after: Some(id(2 * budget)), exhausted: false });
    let last = g.habit_reminders(second.after, 10).unwrap();
    assert_eq!(last, HabitReminderPage { due_count: 0, next_transition: Some(11), after: Some(id(2 * budget + 1)), exhausted: true });
    assert_eq!(g.habit_reminders(last.after, 10).unwrap(), HabitReminderPage { due_count: 0, next_transition: None, after: last.after, exhausted: true });
    assert!(g.habit_reminders(Some(Uuid::nil()), 10).is_err());
    assert!(g.habit_reminders(None, 253402300800).is_err());
    for n in [budget + 1, 2 * budget] {
        let r = delay(&g, id(n), 10, 900);
        g.habit_snooze(r, 10).unwrap();
    }
    let first = g.habit_active_reminders(None, 10).unwrap();
    let second = g.habit_active_reminders(first.after, 10).unwrap();
    let last = g.habit_active_reminders(second.after, 10).unwrap();
    assert_eq!(first, ActiveReminderPage { active_count: 0, next_transition: None, after: Some(id(budget)), exhausted: false });
    assert_eq!(second, ActiveReminderPage { active_count: CANDIDATES_PER_REQUEST - 2, next_transition: Some(910), after: Some(id(2 * budget)), exhausted: false });
    assert_eq!(last, ActiveReminderPage { active_count: 0, next_transition: Some(11), after: Some(id(2 * budget + 1)), exhausted: true });
    assert_eq!(g.habit_active_reminders(first.after, 910).unwrap().active_count, CANDIDATES_PER_REQUEST);
}

#[test]
fn reminders_share_fixed_and_after_completion_transition_boundaries() {
    let (mut g, create) = setup();
    let summary = |g: &Graph, now| {
        let page = g.habit_reminders(None, now).unwrap();
        (page.due_count, page.next_transition)
    };
    assert_eq!(summary(&g, -1), (0, Some(0)));
    assert_eq!(summary(&g, 0), (1, Some(86400)));
    let event = g.habit_record(completion(create.id, 10), 10).unwrap();
    assert_eq!(summary(&g, 10), (0, Some(86400)));
    assert_eq!(summary(&g, 86400), (1, Some(172800)));
    let mut d = create.definition;
    d.schedule.as_mut().unwrap().mode = RecurrenceMode::AfterCompletion;
    g.habit_update(create.id, 0, d.clone()).unwrap();
    assert_eq!(summary(&g, 86400), (0, Some(86410)));
    assert_eq!(summary(&g, 86410), (1, None));
    g.habit_correct(event.id, 0, true).unwrap();
    assert_eq!(summary(&g, 10), (1, None));
    g.habit_correct(event.id, 1, false).unwrap();
    assert_eq!(summary(&g, 10), (0, Some(86410)));
    d.archived = true;
    g.habit_update(create.id, 1, d).unwrap();
    assert_eq!(summary(&g, 10), (0, None));
}

#[test]
fn reminders_find_earliest_eligible_future_completion_after_clock_rollback() {
    for mode in [RecurrenceMode::Fixed, RecurrenceMode::AfterCompletion] {
        let (mut g, mut create) = setup();
        // The two earlier events should be ignored, one due to re-anchoring and
        // one because it was voided. Multiple eligible events must use the first.
        g.habit_record(completion(create.id, 5), 5).unwrap();
        let voided = g.habit_record(completion(create.id, 30), 30).unwrap();
        g.habit_correct(voided.id, 0, true).unwrap();
        g.habit_record(completion(create.id, 40), 40).unwrap();
        g.habit_record(completion(create.id, 50), 50).unwrap();
        let schedule = create.definition.schedule.as_mut().unwrap();
        schedule.anchor = 10;
        schedule.mode = mode;
        g.habit_update(create.id, 0, create.definition).unwrap();
        let summary = |now| {
            let page = g.habit_reminders(None, now).unwrap();
            (page.due_count, page.next_transition)
        };
        assert_eq!(summary(0), (0, Some(10)));
        assert_eq!(summary(10), (1, Some(40)));
        assert_eq!(summary(39), (1, Some(40)));
        assert_eq!(summary(40), (0, Some(50)));
        let due_at = if mode == RecurrenceMode::Fixed { 86410 } else { 86450 };
        assert_eq!(summary(50), (0, Some(due_at)));
        assert_eq!(summary(due_at).0, 1);
    }
}

#[test]
fn bounded_graph_filters_sparse_batches_and_cursors() {
    let mut g = Graph::in_memory().unwrap();
    g.extension_configure("graphdesk.habits",true).unwrap();
    let mut active = vec![]; let mut archived = vec![]; let mut due = vec![];
    for i in 1..=215u128 {
        let id = Uuid::from_u128(i);
        let mut d = definition();
        d.schedule.as_mut().unwrap().anchor = 1000;
        if i > 180 {
            if i % 3 == 0 { d.archived = true; }
            else if i % 3 == 1 { d.kind = HabitKind::Negative; d.schedule = None; }
            else { d.schedule.as_mut().unwrap().anchor = 0; }
        }
        if d.archived { archived.push(id); } else {
            active.push(id);
            if i > 180 { due.push(id); }
        }
        g.habit_create(HabitCreate { id, definition:d }).unwrap();
    }
    let first = g.habit_query(HabitFilter::Due,None,30,10).unwrap();
    assert!(first.habits.is_empty()); assert!(!first.exhausted);
    assert_eq!(first.examined,90); assert_eq!(first.after,Some(Uuid::from_u128(90)));
    let second = g.habit_query(HabitFilter::Due,first.after,30,10).unwrap();
    assert!(second.habits.is_empty()); assert!(!second.exhausted);
    assert_eq!(second.after,Some(Uuid::from_u128(180)));
    let refreshed = g.habit_query(HabitFilter::Due,None,30,1000).unwrap();
    assert_eq!(refreshed.habits.len(),30);
    assert_eq!(refreshed.habits[0].id,Uuid::from_u128(1));
    assert_eq!(refreshed.after,Some(Uuid::from_u128(30)));
    for (filter,expected) in [(HabitFilter::All,active),(HabitFilter::Archived,archived),(HabitFilter::Due,due)] {
        let mut cursor = None; let mut found = vec![];
        loop {
            let page = g.habit_query(filter,cursor,7,10).unwrap();
            assert!(page.examined <= 90); assert!(page.habits.len() <= 7);
            for (h,s) in page.habits.iter().zip(&page.statuses) {
                if h.definition.kind == HabitKind::Negative { assert!(s.positive.is_none()); }
            }
            found.extend(page.habits.iter().map(|h|h.id));
            if page.exhausted { break; }
            assert!(page.after > cursor); cursor = page.after;
        }
        assert_eq!(found,expected);
    }
    for (cursor,limit,now) in [(None,0,10),(None,101,10),(Some(Uuid::nil()),30,10),(None,30,253402300800)] {
        assert!(g.habit_query(HabitFilter::Due,cursor,limit,now).is_err());
    }
    g.extension_configure("graphdesk.habits",false).unwrap();
    assert!(g.habit_query(HabitFilter::All,None,30,10).is_err());
}

#[test]
fn query_reuses_status_recurrence_and_reconciles_membership() {
    let (mut g,create) = setup();
    for mode in [RecurrenceMode::Fixed,RecurrenceMode::AfterCompletion] {
        let mut d = g.habit_get(create.id).unwrap();
        d.definition.schedule.as_mut().unwrap().mode = mode;
        d.definition.schedule.as_mut().unwrap().timezone = Some("America/New_York".into());
        g.habit_update(create.id,d.revision,d.definition).unwrap();
        let state = g.habit_status(create.id,100).unwrap();
        let page = g.habit_query(HabitFilter::Due,None,30,100).unwrap();
        assert_eq!(page.statuses,vec![state]);
    }
    let input = completion(create.id,100);
    let event = g.habit_record(input,100).unwrap();
    assert!(g.habit_query(HabitFilter::Due,None,30,100).unwrap().habits.is_empty());
    let voided = g.habit_correct(event.id,0,true).unwrap();
    assert_eq!(g.habit_query(HabitFilter::Due,None,30,100).unwrap().habits.len(),1);
    g.habit_correct(event.id,voided.revision,false).unwrap();
    assert!(g.habit_query(HabitFilter::Due,None,30,100).unwrap().habits.is_empty());
    assert_eq!(g.habit_query(HabitFilter::Due,None,30,100000).unwrap().habits.len(),1);
    let mut h = g.habit_get(create.id).unwrap(); h.definition.archived = true;
    g.habit_update(h.id,h.revision,h.definition).unwrap();
    assert!(g.habit_query(HabitFilter::All,None,30,100000).unwrap().habits.is_empty());
    assert_eq!(g.habit_query(HabitFilter::Archived,None,30,100000).unwrap().habits.len(),1);
}

#[test]
fn legacy_timezone_reads_and_retries_do_not_rewrite_history() {
    let (mut g, create) = setup();
    let mut legacy = serde_json::to_value(&create.definition).unwrap();
    legacy["schedule"].as_object_mut().unwrap().remove("timezone");
    let json = serde_json::to_string(&legacy).unwrap();
    g.conn.execute("UPDATE habits SET definition_json=?1", [&json]).unwrap();
    g.conn.execute("UPDATE habit_versions SET definition_json=?1", [&json]).unwrap();
    let read = g.habit_get(create.id).unwrap();
    assert_eq!(read.definition.schedule.as_ref().unwrap().timezone.as_deref(), Some("UTC"));
    let mut retry = create.clone();
    retry.definition = serde_json::from_value(legacy).unwrap();
    assert_eq!(g.habit_create(retry).unwrap(), read);
    assert_eq!(g.conn.query_row("SELECT definition_json FROM habits", [], |r| r.get::<_,String>(0)).unwrap(), json);
    assert_eq!(g.conn.query_row("SELECT definition_json FROM habit_versions", [], |r| r.get::<_,String>(0)).unwrap(), json);

    let input = completion(create.id, 10);
    let event = g.habit_record(input.clone(), 20).unwrap();
    let mut updated = read.definition;
    updated.schedule.as_mut().unwrap().timezone = Some("Asia/Tehran".into());
    g.habit_update(create.id, 0, updated).unwrap();
    assert_eq!(g.habit_record(input, 30).unwrap(), event);
    assert_eq!(g.conn.query_row("SELECT definition_json FROM habit_versions WHERE revision=0", [], |r| r.get::<_,String>(0)).unwrap(), json);
    let new_json: String = g.conn.query_row("SELECT definition_json FROM habit_versions WHERE revision=1", [], |r|r.get(0)).unwrap();
    assert_eq!(serde_json::from_str::<serde_json::Value>(&new_json).unwrap()["schedule"]["timezone"], "Asia/Tehran");
    let mut omitted = definition();
    omitted.schedule.as_mut().unwrap().timezone = None;
    assert_eq!(g.habit_update(create.id, 1, omitted).unwrap().definition.schedule.unwrap().timezone.as_deref(), Some("Asia/Tehran"));
}

#[test]
fn direct_core_create_omission_materializes_utc_before_retry_comparison() {
    let (mut g, _) = setup();
    let mut definition = definition();
    definition.schedule.as_mut().unwrap().timezone = None;
    let create = HabitCreate { id: Uuid::new_v4(), definition };
    let created = g.habit_create(create.clone()).unwrap();
    assert_eq!(created.definition.schedule.as_ref().unwrap().timezone.as_deref(), Some("UTC"));
    assert_eq!(g.habit_create(create).unwrap(), created);
}

#[test]
fn reopen_scoping_idempotency_and_archive_replay() {
    let dir = tempfile::tempdir().unwrap(); let path=dir.path().join("habits.db");
    let mut g=Graph::create(&path).unwrap(); g.extension_configure("graphdesk.habits",true).unwrap();
    let create=HabitCreate { id:Uuid::new_v4(),definition:definition() };
    let habit=g.habit_create(create.clone()).unwrap();
    assert_eq!(g.habit_create(create.clone()).unwrap(),habit);
    let input=completion(create.id,10); let recorded=g.habit_record(input.clone(),20).unwrap();
    assert_eq!(g.habit_record(input.clone(),30).unwrap(),recorded);
    let corrected=g.habit_correct(input.id,0,true).unwrap();
    let mut archived=create.definition.clone(); archived.archived=true;
    g.habit_update(create.id,0,archived).unwrap();
    assert_eq!(g.habit_record(input.clone(),40).unwrap(),corrected);
    assert!(g.habit_record(completion(create.id,15),40).is_err());
    let mut different=input.clone(); different.occurred_at=11;
    assert!(matches!(g.habit_record(different,40),Err(Error::Conflict(_))));
    assert!(matches!(g.habit_create(create.clone()),Err(Error::Conflict(_))));
    drop(g);
    let g=Graph::open(&path).unwrap();
    assert!(g.habit_get(create.id).unwrap().definition.archived);
    assert_eq!(g.habit_events(create.id,None,100).unwrap(),vec![corrected]);
    assert_eq!(g.conn.query_row("SELECT count(*) FROM habit_versions",[],|r|r.get::<_,i64>(0)).unwrap(),2);
    let (other,_) = setup(); assert!(matches!(other.habit_get(create.id),Err(Error::NotFound)));
}

#[test]
fn cas_rollbacks_kind_immutability_and_safe_revision_ceiling() {
    let (mut g,create)=setup(); let input=completion(create.id,10);
    g.habit_record(input.clone(),20).unwrap();
    assert!(g.habit_record(completion(create.id,30),20).is_err());
    let mut def=create.definition.clone(); def.name="Edited".into();
    g.habit_update(create.id,0,def.clone()).unwrap();
    assert!(matches!(g.habit_update(create.id,0,def.clone()),Err(Error::Conflict(_))));
    def.kind=HabitKind::Negative; def.schedule=None;
    assert!(g.habit_update(create.id,1,def).is_err());
    assert_eq!(g.habit_get(create.id).unwrap().revision,1);
    assert_eq!(g.conn.query_row("SELECT count(*) FROM habit_versions",[],|r|r.get::<_,i64>(0)).unwrap(),2);
    g.habit_correct(input.id,0,true).unwrap();
    assert!(matches!(g.habit_correct(input.id,0,false),Err(Error::Conflict(_))));
    g.habit_correct(input.id,1,false).unwrap();
    assert_eq!(g.habit_events(create.id,None,100).unwrap().len(),1);
    g.conn.execute("UPDATE habit_events SET revision=9007199254740991",[]).unwrap();
    assert!(g.habit_correct(input.id,MAX_REVISION,true).is_err());
    assert!(!g.habit_events(create.id,None,100).unwrap()[0].voided);
    g.conn.execute("UPDATE habits SET revision=9007199254740991",[]).unwrap();
    assert!(g.habit_update(create.id,MAX_REVISION,create.definition).is_err());
}

#[test]
fn all_operations_guard_disabled_without_erasing_history() {
    let (mut g,create)=setup(); let input=completion(create.id,1); g.habit_record(input.clone(),2).unwrap();
    g.extension_configure("graphdesk.habits",false).unwrap();
    assert!(g.habit_get(create.id).is_err()); assert!(g.habit_list(None,10).is_err());
    assert!(g.habit_status(create.id,2).is_err()); assert!(g.habit_events(create.id,None,10).is_err());
    assert!(g.habit_create(create.clone()).is_err()); assert!(g.habit_update(create.id,0,create.definition.clone()).is_err());
    assert!(g.habit_record(input.clone(),2).is_err()); assert!(g.habit_correct(input.id,0,true).is_err());
    g.extension_configure("graphdesk.habits",true).unwrap();
    assert_eq!(g.habit_events(create.id,None,10).unwrap().len(),1);
    assert!(g.habit_get(Uuid::nil()).is_err());
    assert!(g.habit_list(Some(Uuid::nil()),1).is_err());
    for n in [0,101,usize::MAX] { assert!(g.habit_list(None,n).is_err()); assert!(g.habit_events(create.id,None,n).is_err()); }
}

#[test]
fn pagination_status_ties_voids_future_and_reanchoring() {
    let (mut g,create)=setup();
    let mut ids=Vec::new();
    for at in [10,10,20,100] { let input=completion(create.id,at); ids.push(input.id); g.habit_record(input,100).unwrap(); }
    let all=g.habit_events(create.id,None,100).unwrap();
    let mut history=g.habit_events(create.id,None,2).unwrap();
    let last=history.last().unwrap();
    history.extend(g.habit_events(create.id,Some(EventCursor { occurred_at:last.occurred_at,id:last.id }),2).unwrap());
    assert_eq!(history,all);
    g.habit_correct(ids[2],0,true).unwrap();
    let expected=due_state(create.definition.schedule.as_ref().unwrap(),Some(10),50).unwrap();
    assert_eq!(g.habit_status(create.id,50).unwrap().positive,Some(expected));
    let mut def=create.definition.clone(); def.schedule.as_mut().unwrap().anchor=30;
    g.habit_update(create.id,0,def.clone()).unwrap();
    assert_eq!(g.habit_status(create.id,50).unwrap().positive,Some(due_state(def.schedule.as_ref().unwrap(),None,50).unwrap()));
    let mut expected_ids=vec![create.id];
    for _ in 0..3 { let id=Uuid::new_v4(); expected_ids.push(id); g.habit_create(HabitCreate { id,definition:definition() }).unwrap(); }
    expected_ids.sort(); let first=g.habit_list(None,2).unwrap();
    let second=g.habit_list(Some(first[1].id),2).unwrap();
    assert_eq!(first.into_iter().chain(second).map(|h|h.id).collect::<Vec<_>>(),expected_ids);
}

#[test]
fn negative_status_preserves_explicit_confirmation_and_overlapping_lapse() {
    let (mut g,_) = setup(); let id=Uuid::new_v4();
    g.habit_create(HabitCreate { id,definition:HabitDefinition { name:"Avoid".into(),kind:HabitKind::Negative,schedule:None,archived:false,native_notifications:false,due_clock:None,negative_timezone:None } }).unwrap();
    let empty=g.habit_status(id,100).unwrap().negative.unwrap();
    assert!(empty.confirmation.is_none() && empty.last_lapse.is_none());
    let confirmation=EventInput { id:Uuid::new_v4(),habit_id:id,kind:EventKind::Confirmation,occurred_at:30,period_start:Some(0),period_end:Some(20) };
    let confirmed=g.habit_record(confirmation.clone(),100).unwrap();
    let lapse=EventInput { id:Uuid::new_v4(),habit_id:id,kind:EventKind::Lapse,occurred_at:10,period_start:None,period_end:None };
    let lapsed=g.habit_record(lapse,100).unwrap();
    let status=g.habit_status(id,100).unwrap().negative.unwrap();
    assert_eq!(status.confirmation,Some(confirmed)); assert_eq!(status.last_lapse,Some(lapsed));
    g.habit_correct(confirmation.id,0,true).unwrap();
    assert!(g.habit_status(id,100).unwrap().negative.unwrap().confirmation.is_none());
}

#[test]
fn failed_version_insert_rolls_back_definition_update() {
    let (mut g,create)=setup();
    g.conn.execute_batch("CREATE TRIGGER fail_versions BEFORE INSERT ON habit_versions BEGIN SELECT RAISE(ABORT,'injected failure'); END;").unwrap();
    let mut def=create.definition.clone(); def.name="must rollback".into();
    assert!(g.habit_update(create.id,0,def).is_err());
    assert_eq!(g.habit_get(create.id).unwrap().definition,create.definition);
    assert_eq!(g.habit_get(create.id).unwrap().revision,0);
}

#[test]
fn backdated_event_captures_definition_known_at_recording() {
    let (mut g,create)=setup();
    let old=completion(create.id,1); g.habit_record(old.clone(),10).unwrap();
    let mut def=create.definition.clone(); def.name="Renamed".into();
    g.habit_update(create.id,0,def).unwrap();
    let backdated=completion(create.id,1); g.habit_record(backdated.clone(),20).unwrap();
    for (id,expected) in [(old.id,0),(backdated.id,1)] {
        assert_eq!(g.conn.query_row("SELECT habit_revision FROM habit_events WHERE id=?1",[id.to_string()],|r|r.get::<_,i64>(0)).unwrap(),expected);
    }
    assert_eq!(g.conn.query_row("SELECT count(*) FROM habit_versions WHERE recorded_at IS NOT NULL",[],|r|r.get::<_,i64>(0)).unwrap(),2);
}
