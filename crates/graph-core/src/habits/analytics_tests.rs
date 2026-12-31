use super::*;

const DAY: i64 = 86400;
fn instant(zone: &str, local: &str) -> i64 {
    convert_time(zone, TimeInput::Civil { local: local.into() }).unwrap().instant
}
fn custom(start: &str, end: &str) -> AnalyticsPeriod { AnalyticsPeriod::Custom { start: start.into(), end: end.into() } }
fn complete<T>(result: AnalyticsResult<T>) -> T {
    match result { AnalyticsResult::Complete { data } => data, _ => panic!("expected exact result") }
}
fn def(anchor: i64, mode: RecurrenceMode) -> HabitDefinition {
    HabitDefinition { name: "Water".into(), kind: HabitKind::Positive, archived:false, native_notifications:false,
        due_clock:None, negative_timezone:None,
        schedule:Some(Schedule { anchor, every:1, unit:IntervalUnit::Days, mode, timezone:Some("UTC".into()) }) }
}
fn setup() -> Graph {
    let mut g = Graph::in_memory().unwrap(); g.extension_configure("graphdesk.habits", true).unwrap(); g
}
fn create(g: &mut Graph, id: Uuid, definition: HabitDefinition, at: i64) {
    g.habit_create(HabitCreate { id, definition }).unwrap();
    audit(g, id, 0, at);
}
fn audit(g: &mut Graph, id: Uuid, revision: i64, at: i64) {
    g.conn.execute("UPDATE habit_versions SET recorded_at=?1 WHERE habit_id=?2 AND revision=?3", params![at,id.to_string(),revision]).unwrap();
}
fn record(g: &mut Graph, id: Uuid, kind: EventKind, at: i64) -> HabitEvent {
    g.habit_record(EventInput { id:Uuid::new_v4(), habit_id:id, kind, occurred_at:at, period_start:None, period_end:None }, at).unwrap()
}

#[test]
fn analytics_periods_use_civil_dates_leap_clamp_dst_and_strict_custom_validation() {
    let zone = "America/New_York";
    let now = instant(zone, "2024-02-28T23:30:00");
    for (range, first) in [(AnalyticsPeriod::Rolling7 {},"2024-02-22"), (AnalyticsPeriod::default(),"2024-01-30"),
        (AnalyticsPeriod::Rolling90 {},"2023-12-01"), (AnalyticsPeriod::RollingYear {},"2023-02-28")] {
        let (w,_) = range.window(zone, now).unwrap();
        assert_eq!(w.start_date, first); assert_eq!(w.end_date,"2024-02-28");
    }
    for (date, hours) in [("2024-03-10",23),("2024-11-03",25)] {
        let (w,_) = custom(date,date).window(zone, now).unwrap();
        assert_eq!(w.end - w.start, hours * 3600);
    }
    let (skipped,_) = custom("2011-12-30","2011-12-30").window("Pacific/Apia", now).unwrap();
    assert_eq!(skipped.start, skipped.end);
    for (a,b) in [("2024-2-20","2024-02-28"),("2024-02-30","2024-03-10"),("2024-03-02","2024-03-01"),
        ("0000-01-01","0000-01-01"),("2000-01-01","2024-01-01"),("9999-12-31","9999-12-31")] {
        assert!(custom(a,b).window(zone,now).is_err());
    }
}

#[test]
fn analytics_fixed_finalized_eligible_streaks_duplicates_void_and_open_boundaries() {
    let mut g = setup(); let id = Uuid::new_v4();
    create(&mut g, id, def(0,RecurrenceMode::Fixed), 0);
    let a = record(&mut g,id,EventKind::Completion,42);
    record(&mut g,id,EventKind::Completion,43);
    let b = record(&mut g,id,EventKind::Completion,DAY); // exactly next occurrence
    record(&mut g,id,EventKind::Completion,3*DAY+1);
    record(&mut g,id,EventKind::Completion,4*DAY+1); // after simulated now
    let analytics = |g:&Graph, now| complete(g.habit_positive_analytics(id, custom("1970-01-01","1970-01-10"), now).unwrap());
    let f = analytics(&g,3*DAY+1).insight.fixed.unwrap();
    assert_eq!((f.completed,f.missed,f.current_streak,f.longest_streak),(2,1,0,2));
    assert_eq!(f.completion_rate,Some(2.0/3.0));
    assert!(f.open.unwrap().completed);
    g.habit_correct(a.id,0,true).unwrap(); // second completion keeps occurrence satisfied
    assert_eq!(analytics(&g,3*DAY).insight.fixed.unwrap().completed,2);
    g.habit_correct(b.id,0,true).unwrap();
    let f = analytics(&g,3*DAY).insight.fixed.unwrap();
    assert_eq!((f.completed,f.missed,f.longest_streak),(1,2,1));
    assert!(!f.open.unwrap().completed);
    g.habit_correct(b.id,1,false).unwrap();
    assert_eq!(analytics(&g,3*DAY).activity.len(), 3);
    let data = complete(g.habit_positive_analytics(id,custom("1970-01-01","1970-01-01"),3*DAY).unwrap());
    assert_eq!(data.insight.fixed.unwrap().completed,1);
}

#[test]
fn analytics_versions_keep_historical_rules_and_archive_gaps_separate() {
    let mut g = setup(); let id = Uuid::new_v4();
    let mut d = def(0, RecurrenceMode::Fixed);
    create(&mut g,id,d.clone(),0);
    record(&mut g,id,EventKind::Completion,DAY+1);
    d.name = "Renamed".into(); g.habit_update(id,0,d.clone()).unwrap(); audit(&mut g,id,1,DAY+50);
    d.archived=true; g.habit_update(id,1,d.clone()).unwrap(); audit(&mut g,id,2,2*DAY+1);
    d.archived=false; d.schedule.as_mut().unwrap().every=2;
    g.habit_update(id,2,d.clone()).unwrap(); audit(&mut g,id,3,5*DAY);
    // A backdated report recorded on the new revision still falls inside the old schedule.
    record(&mut g,id,EventKind::Completion,10);
    let a = complete(g.habit_positive_analytics(id,custom("1970-01-01","1970-01-09"),8*DAY).unwrap());
    let f = a.insight.fixed.unwrap();
    assert_eq!((f.completed,f.missed,f.current_streak,f.longest_streak),(2,2,0,2));
    assert_eq!(f.open.unwrap().start,8*DAY);
    d.archived=true; g.habit_update(id,3,d).unwrap(); audit(&mut g,id,4,8*DAY+1);
    let old = complete(g.habit_positive_analytics(id, AnalyticsPeriod::default(), 9*DAY).unwrap());
    assert!(old.insight.fixed.unwrap().open.is_none());
    assert!(old.open_date.is_none());
    assert_eq!(old.name, "Renamed");
    assert!(old.archived);
}

#[test]
fn analytics_live_fixed_open_date_uses_its_start_in_the_saved_dst_zone() {
    let mut g = setup();
    let id = Uuid::new_v4();
    let zone = "America/New_York";
    let anchor = instant(zone, "2024-11-02T22:30:00");
    let now = instant(zone, "2024-11-03T22:00:00");
    let mut d = def(anchor, RecurrenceMode::Fixed);
    d.schedule.as_mut().unwrap().timezone = Some(zone.into());
    create(&mut g, id, d, anchor);
    record(&mut g, id, EventKind::Completion, now);
    let analytics = |date| complete(g.habit_positive_analytics(id, custom(date, date), now).unwrap());
    let selected_start = analytics("2024-11-02");
    assert_eq!(selected_start.today, "2024-11-03"); // Already November 4 in UTC.
    assert_eq!(selected_start.open_date.as_deref(), Some("2024-11-02"));
    assert!(selected_start.activity.is_empty()); // Live is not finalized activity.
    let open = selected_start.insight.fixed.unwrap().open.unwrap();
    assert_eq!(open.start, anchor);
    assert_eq!(open.end - open.start, 25 * 3600);
    assert!(open.completed);

    let overlap_only = analytics("2024-11-03");
    assert!(overlap_only.open_date.is_none());
    assert_eq!(overlap_only.insight.fixed.unwrap().open.unwrap().start, anchor);
}

#[test]
fn analytics_fixed_dst_window_keeps_old_zone_and_mode_after_revision() {
    let mut g = setup(); let id = Uuid::new_v4();
    let zone = "America/New_York";
    let anchor = instant(zone,"2024-03-09T09:00:00");
    let boundary = instant(zone,"2024-03-10T09:00:00");
    let edit = instant(zone,"2024-03-11T09:00:00");
    assert_eq!(boundary-anchor,23*3600);
    let mut d = def(anchor, RecurrenceMode::Fixed);
    d.schedule.as_mut().unwrap().timezone = Some(zone.into());
    create(&mut g,id,d.clone(),anchor);
    record(&mut g,id,EventKind::Completion,boundary-1);
    record(&mut g,id,EventKind::Completion,boundary);
    d.schedule = def(edit, RecurrenceMode::AfterCompletion).schedule;
    g.habit_update(id,0,d).unwrap(); audit(&mut g,id,1,edit);
    record(&mut g,id,EventKind::Completion,edit+1);
    let a = complete(g.habit_positive_analytics(id,custom("2024-03-09","2024-03-12"),edit+2).unwrap());
    assert_eq!(a.insight.window.timezone,"UTC");
    assert!(a.insight.mixed_modes);
    let fixed = a.insight.fixed.unwrap();
    assert_eq!((fixed.completed, fixed.missed, fixed.current_streak, fixed.longest_streak),(2,0,0,2));
    assert!(fixed.open.is_none());
    let after = a.insight.after_completion.unwrap();
    assert_eq!(after.completed_cycles,1);
    assert_eq!(after.average_interval_seconds,None);

    let earlier = custom("2024-03-09", "2024-03-10");
    let historical = complete(g.habit_positive_analytics(id, earlier.clone(), edit + 2).unwrap());
    assert!(historical.insight.fixed.is_some());
    assert!(historical.insight.after_completion.is_some()); // Live After Completion metrics remain available.
    assert!(!historical.insight.mixed_modes);
    let overview = g.habit_insights(None, earlier, edit + 2).unwrap();
    assert!(matches!(overview.items[0].analytics,
        InsightAnalytics::Positive(AnalyticsResult::Complete { ref data }) if !data.mixed_modes));
}

#[test]
fn analytics_mixed_modes_excludes_pre_anchor_archived_and_zero_length_segments() {
    let mut g = setup();
    let id = Uuid::new_v4();
    create(&mut g, id, def(0, RecurrenceMode::AfterCompletion), 0);
    let mut fixed = def(3 * DAY, RecurrenceMode::Fixed);
    g.habit_update(id, 0, fixed.clone()).unwrap();
    audit(&mut g, id, 1, DAY);
    // Archived before the new schedule reaches its anchor.
    fixed.archived = true;
    g.habit_update(id, 1, fixed.clone()).unwrap();
    audit(&mut g, id, 2, 2 * DAY);
    fixed.archived = false;
    g.habit_update(id, 2, fixed.clone()).unwrap();
    audit(&mut g, id, 3, 4 * DAY);
    // Replaced in the same second: this Fixed revision has no effective span.
    g.habit_update(id, 3, def(4 * DAY, RecurrenceMode::AfterCompletion)).unwrap();
    audit(&mut g, id, 4, 4 * DAY);
    g.habit_update(id, 4, fixed).unwrap();
    audit(&mut g, id, 5, 5 * DAY);

    let period = custom("1970-01-01", "1970-01-07");
    let evaluate = |now| complete(g.habit_positive_analytics(id, period.clone(), now).unwrap());
    let before = evaluate(5 * DAY - 1);
    assert!(before.insight.fixed.is_some() && before.insight.after_completion.is_some());
    assert!(!before.insight.mixed_modes);
    let at_boundary = evaluate(5 * DAY);
    assert!(at_boundary.insight.mixed_modes);
    assert_eq!(at_boundary.insight.fixed.unwrap().missed, 0);
    assert_eq!(at_boundary.insight.after_completion.unwrap().completed_cycles, 0);
}

#[test]
fn analytics_after_completion_uses_distinct_cycles_and_only_explicit_answers() {
    let mut g = setup(); let id = Uuid::new_v4();
    let mut d = def(0,RecurrenceMode::AfterCompletion);
    create(&mut g,id,d.clone(),0);
    record(&mut g,id,EventKind::Completion,1);
    let metrics = |g:&Graph, now| complete(g.habit_positive_analytics(id,AnalyticsPeriod::default(),now).unwrap()).insight.after_completion.unwrap();
    assert_eq!(metrics(&g, 2).on_time_streak,None);
    d.due_clock=Some("09:30".into()); g.habit_update(id,0,d).unwrap(); audit(&mut g,id,1,10);
    let mut events = vec![];
    for at in [20,40,60,80,100] { events.push(record(&mut g,id,EventKind::Completion,at)); }
    for (event, answer) in events.iter().zip([TimelinessAnswer::OnTime,TimelinessAnswer::OnTime,TimelinessAnswer::Late,TimelinessAnswer::Unknown,TimelinessAnswer::OnTime]) {
        g.habit_set_timeliness(TimelinessInput { event_id:event.id, expected_event_revision:0, expected_revision:0, answer }).unwrap();
    }
    record(&mut g,id,EventKind::Completion,60);
    let m = metrics(&g, DAY+200);
    assert_eq!(m.completed_cycles,6);
    assert_eq!(m.average_interval_seconds,Some(99.0/5.0));
    assert_eq!(m.current_delay_seconds,Some(100));
    // Equal instants use the first UUID; either Late or Unknown breaks the run.
    assert_eq!(m.on_time_streak,Some(1));
    assert_eq!(m.longest_on_time_streak,Some(2));
    g.habit_correct(events[4].id,0,true).unwrap();
    assert_eq!(metrics(&g,DAY+200).on_time_streak,Some(0));
    g.habit_correct(events[4].id,1,false).unwrap();
    assert_eq!(metrics(&g,DAY+200).on_time_streak,Some(1));
}

#[test]
fn analytics_negative_latest_outside_range_correction_and_zoned_buckets() {
    let mut g = setup(); let id=Uuid::new_v4();
    let mut d=def(0,RecurrenceMode::Fixed); d.schedule=None; d.kind=HabitKind::Negative;
    d.negative_timezone=Some("America/New_York".into()); create(&mut g,id,d,0);
    let zone="America/New_York";
    let start=instant(zone,"2024-03-10T00:00:00");
    let end=instant(zone,"2024-03-11T00:00:00");
    let old=record(&mut g,id,EventKind::Lapse,start-1);
    let first=record(&mut g,id,EventKind::Lapse,start);
    record(&mut g,id,EventKind::Lapse,end);
    let analytics = |g:&Graph| complete(g.habit_negative_analytics(id,custom("2024-03-10","2024-03-10"),end-1).unwrap());
    let a=analytics(&g); assert_eq!(a.timeline[0].count,1); assert_eq!(a.timeline[0].date,"2024-03-10");
    assert_eq!((a.lapses[0].event_id, a.lapses[0].occurred_at), (first.id, start));
    assert!(matches!(a.last_lapse,LastLapse::Recorded { event_id,.. } if event_id==first.id));
    g.habit_correct(first.id,0,true).unwrap();
    let a=analytics(&g); assert!(a.timeline.is_empty());
    assert!(a.lapses.is_empty());
    assert!(matches!(a.last_lapse,LastLapse::Recorded { event_id,elapsed_seconds,.. } if event_id==old.id && elapsed_seconds==23*3600));
    g.habit_correct(old.id,0,true).unwrap();
    assert!(matches!(analytics(&g).last_lapse,LastLapse::NoLapseRecorded));
    g.habit_correct(first.id,1,false).unwrap();
    let restored = analytics(&g);
    assert_eq!((restored.lapses[0].event_id, restored.lapses[0].occurred_at), (first.id, start));
}

#[test]
fn analytics_lapse_details_keep_exact_identities_and_descending_order() {
    let mut g = setup();
    let id = Uuid::new_v4();
    let mut d = def(0, RecurrenceMode::Fixed);
    d.schedule = None;
    d.kind = HabitKind::Negative;
    create(&mut g, id, d.clone(), 0);
    let earlier_a = record(&mut g, id, EventKind::Lapse, DAY);
    let earlier_b = record(&mut g, id, EventKind::Lapse, DAY);
    let newest = record(&mut g, id, EventKind::Lapse, DAY + 5);
    record(&mut g, id, EventKind::Lapse, DAY + 6); // Not yet effective at now.
    g.habit_record(EventInput {
        id: Uuid::new_v4(), habit_id: id, kind: EventKind::Confirmation, occurred_at: DAY + 5,
        period_start: Some(DAY), period_end: Some(DAY + 4),
    }, DAY + 5).unwrap();
    d.name = "Avoid".into();
    d.archived = true;
    g.habit_update(id, 0, d).unwrap();
    let read = |g: &Graph| complete(g.habit_negative_analytics(id, custom("1970-01-02", "1970-01-02"), DAY + 5).unwrap());
    let a = read(&g);
    assert_eq!(a.name, "Avoid");
    assert!(a.archived);
    assert_eq!(a.timeline[0].count, 3);
    let entries = |a: &NegativeAnalytics| a.lapses.iter().map(|l| (l.event_id, l.occurred_at)).collect::<Vec<_>>();
    let high = earlier_a.id.max(earlier_b.id);
    let low = earlier_a.id.min(earlier_b.id);
    let exact = [(newest.id, DAY + 5), (high, DAY), (low, DAY)];
    assert_eq!(entries(&a), exact);
    g.habit_correct(high, 0, true).unwrap();
    assert_eq!(entries(&read(&g)), [(newest.id, DAY + 5), (low, DAY)]);
    g.habit_correct(high, 1, false).unwrap();
    assert_eq!(entries(&read(&g)), exact);
}

#[test]
fn analytics_large_ranges_fail_closed_and_insights_pages_never_claim_a_graph_total() {
    let mut g=setup(); let id=Uuid::from_u128(1);
    let mut d=def(0,RecurrenceMode::Fixed); d.schedule.as_mut().unwrap().unit=IntervalUnit::Hours;
    create(&mut g,id,d.clone(),0);
    let now=60*365*DAY;
    assert!(matches!(g.habit_positive_analytics(id,AnalyticsPeriod::RollingYear {},now).unwrap(), AnalyticsResult::Complete {..}));
    let long=custom("2020-01-01","2029-12-31");
    assert!(matches!(g.habit_positive_analytics(id,long.clone(),now).unwrap(), AnalyticsResult::Incomplete {..}));
    let short=complete(g.habit_positive_analytics(id,AnalyticsPeriod::Rolling7 {},now).unwrap());
    assert_eq!(short.insight.fixed.unwrap().missed,144); // seeks past decades of unselected hours
    for i in 2..=9 { create(&mut g,Uuid::from_u128(i),d.clone(),0); }
    let page=g.habit_insights(None,long.clone(),now).unwrap();
    assert_eq!(page.items.len(),8); assert!(!page.exhausted);
    assert!(matches!(page.items[0].analytics,InsightAnalytics::Positive(AnalyticsResult::Incomplete {..})));
    let tail=g.habit_insights(page.after,long,now).unwrap();
    assert!(tail.exhausted); assert_eq!(tail.items[0].habit_id,Uuid::from_u128(9));
    assert!(setup().habit_positive_analytics(id,AnalyticsPeriod::default(),now).is_err());
    g.extension_configure("graphdesk.habits",false).unwrap();
    assert!(g.habit_insights(None,AnalyticsPeriod::default(),now).is_err());
}

#[test]
fn analytics_large_lapse_history_is_bounded_and_latest_lookup_survives_narrowing() {
    let mut g = setup(); let id = Uuid::new_v4();
    let mut d = def(0, RecurrenceMode::Fixed); d.schedule = None; d.kind = HabitKind::Negative;
    create(&mut g, id, d, 0);
    g.conn.execute("WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM n WHERE i<?2)
        INSERT INTO habit_events (graph_id,id,habit_id,kind,habit_revision,occurred_at,recorded_at)
        SELECT graph_identity.id,printf('00000000-0000-4000-8000-%012x',i),?1,'lapse',0,i,i FROM graph_identity,n",
        params![id.to_string(), WORK_LIMIT as i64 + 1]).unwrap();
    assert!(matches!(g.habit_negative_analytics(id, AnalyticsPeriod::default(), 2*DAY).unwrap(),AnalyticsResult::Incomplete {..}));
    let at_limit = complete(g.habit_negative_analytics(id, AnalyticsPeriod::default(), WORK_LIMIT as i64).unwrap());
    assert_eq!(at_limit.lapses.len(), WORK_LIMIT);
    assert_eq!(at_limit.lapses.first().unwrap().occurred_at, WORK_LIMIT as i64);
    assert_eq!(at_limit.lapses.last().unwrap().occurred_at, 1);
    let data = complete(g.habit_negative_analytics(id, custom("1970-01-02","1970-01-02"),2*DAY).unwrap());
    assert!(data.timeline.is_empty());
    assert!(data.lapses.is_empty());
    assert!(matches!(data.last_lapse,LastLapse::Recorded {occurred_at,..} if occurred_at == WORK_LIMIT as i64 + 1));
}
