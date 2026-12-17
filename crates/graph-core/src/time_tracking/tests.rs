use super::{TimeTrackingChange::*, *};

fn add(graph: &mut Graph, name: &str) -> Uuid {
    let id = Uuid::new_v4();
    graph.write_time_tracking(id, AddActivity { name: name.into() }).unwrap();
    id
}

#[test]
fn concurrent_starts_are_independent_and_duplicate_requests_stay_noops_after_end() {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join("graph.sqlite3");
    let mut graph = Graph::create(&path).unwrap();
    let a = add(&mut graph, "Writing");
    let b = add(&mut graph, "Reading");
    let keys = [Uuid::new_v4(), Uuid::new_v4()];
    let other = Uuid::new_v4();
    let mut second_connection = Graph::open(&path).unwrap();
    std::thread::scope(|threads| {
        let first = threads.spawn(|| graph.write_time_tracking_at(keys[0], Start { activity_id: a }, || 1000).unwrap());
        let duplicate = threads.spawn(|| second_connection.write_time_tracking_at(keys[1], Start { activity_id: a }, || 1000).unwrap());
        assert_eq!(first.join().unwrap().running.len(), 1);
        assert_eq!(duplicate.join().unwrap().running.len(), 1);
    });
    let view = graph.write_time_tracking_at(other, Start { activity_id: b }, || 2000).unwrap();
    assert_eq!(view.running.len(), 2);
    let running = view.running.iter().find(|i| i.activity_id == a.to_string()).unwrap();
    assert_eq!(running.start_ms, 1000);
    let ended = Uuid::parse_str(&running.id).unwrap();
    let end = Uuid::new_v4();
    let end_change = || End { interval_id: ended, expected_revision: 0 };
    let view = graph.write_time_tracking_at(end, end_change(), || 3000).unwrap();
    assert_eq!(view.running[0].id, other.to_string());
    assert_eq!(view.history[0].end_ms, Some(3000));

    drop(graph);
    drop(second_connection);
    let mut graph = Graph::open(&path).unwrap();
    assert_eq!(graph.read_time_tracking(0).unwrap(), view);
    for key in keys {
        assert_eq!(graph.write_time_tracking_at(key, Start { activity_id: a }, || panic!("replayed start")).unwrap(), view);
    }
    let newer = Uuid::new_v4();
    let view = graph.write_time_tracking_at(newer, Start { activity_id: a }, || 4000).unwrap();
    assert_eq!(graph.write_time_tracking_at(end, end_change(), || panic!("replayed end")).unwrap(), view);
    assert!(matches!(graph.write_time_tracking(Uuid::new_v4(), end_change()), Err(TimeTrackingError::Graph(Error::Conflict(_)))));
    assert_eq!(graph.read_time_tracking(0).unwrap(), view);
}

#[test]
fn manual_add_and_correction_are_validated_and_retries_cannot_overwrite_newer_edits() {
    let mut graph = Graph::in_memory().unwrap();
    let activity_id = add(&mut graph, "مطالعه");
    let interval_id = Uuid::new_v4();
    let request = Uuid::new_v4();
    let start_ms = 86_398_000;
    let end_ms = 86_401_000; // next UTC day
    assert!(matches!(graph.write_time_tracking(interval_id, AddInterval { activity_id, start_ms: end_ms, end_ms: Some(start_ms) }), Err(TimeTrackingError::TimeOrder)));
    let view = graph.write_time_tracking(interval_id, AddInterval { activity_id, start_ms, end_ms: Some(end_ms) }).unwrap();
    assert_eq!(view.history[0].start_ms, start_ms);
    assert_eq!(view.history[0].end_ms, Some(end_ms));
    let correction = || EditInterval { interval_id, expected_revision: 0, start_ms: start_ms - 1, end_ms: Some(end_ms + 1) };
    let view = graph.write_time_tracking(request, correction()).unwrap();
    assert_eq!(view.history[0].revision, 1);
    let running = Uuid::new_v4();
    graph.write_time_tracking_at(running, Start { activity_id }, || end_ms + 5).unwrap();
    assert!(matches!(graph.write_time_tracking(Uuid::new_v4(), AddInterval { activity_id, start_ms, end_ms: None }), Err(TimeTrackingError::AlreadyRunning)));
    assert!(matches!(graph.write_time_tracking(Uuid::new_v4(), EditInterval { interval_id, expected_revision: 1, start_ms, end_ms: None }), Err(TimeTrackingError::AlreadyRunning)));
    assert!(matches!(graph.write_time_tracking(Uuid::new_v4(), EditInterval { interval_id, expected_revision: 1, start_ms: end_ms, end_ms: Some(start_ms) }), Err(TimeTrackingError::TimeOrder)));
    assert_eq!(graph.read_time_tracking(0).unwrap().history, view.history);
    let view = graph.write_time_tracking(Uuid::new_v4(), EditInterval { interval_id, expected_revision: 1, start_ms, end_ms: Some(end_ms + 2) }).unwrap();
    assert_eq!(graph.write_time_tracking(request, correction()).unwrap(), view);
    assert!(matches!(graph.write_time_tracking(request, AddActivity { name: "different payload".into() }), Err(TimeTrackingError::Graph(Error::Conflict(_)))));
    // Delayed End on this interval cannot end it after a manual close/reopen (revision changed).
    graph.write_time_tracking(Uuid::new_v4(), EditInterval { interval_id: running, expected_revision: 0, start_ms, end_ms: Some(end_ms) }).unwrap();
    let view = graph.write_time_tracking(Uuid::new_v4(), EditInterval { interval_id: running, expected_revision: 1, start_ms, end_ms: None }).unwrap();
    assert!(matches!(graph.write_time_tracking(Uuid::new_v4(), End { interval_id: running, expected_revision: 0 }), Err(TimeTrackingError::Graph(Error::Conflict(_)))));
    assert_eq!(graph.read_time_tracking(0).unwrap(), view);
}

#[test]
fn explicit_timer_timestamps_keep_overnight_duration_and_reject_invalid_writes() {
    let mut graph = Graph::in_memory().unwrap();
    let activity_id = add(&mut graph, "Writing");
    let other = add(&mut graph, "Reading");
    let interval_id = Uuid::new_v4();
    let end_request = Uuid::new_v4();
    let start_ms = 86_398_000;
    let end_ms = 86_401_000;
    let now = || end_ms + 1_000;
    let start = || StartAt { activity_id, start_ms };
    assert!(matches!(graph.write_time_tracking_at(interval_id, StartAt {
        activity_id, start_ms: now() + 1,
    }, now), Err(TimeTrackingError::FutureTime)));
    assert_eq!(graph.write_time_tracking_at(interval_id, start(), now).unwrap().running[0].start_ms, start_ms);
    let same_activity = graph.write_time_tracking_at(Uuid::new_v4(), start(), now).unwrap();
    assert_eq!(same_activity.running.len(), 1);
    let open = graph.write_time_tracking_at(Uuid::new_v4(), StartAt { activity_id: other, start_ms }, now).unwrap();
    assert_eq!(open.running.len(), 2);

    let end_at = |ms| EndAt { interval_id, expected_revision: 0, end_ms: ms };
    assert!(matches!(graph.write_time_tracking_at(end_request, end_at(now() + 1), now), Err(TimeTrackingError::FutureTime)));
    assert!(matches!(graph.write_time_tracking_at(end_request, end_at(start_ms - 1), now), Err(TimeTrackingError::TimeOrder)));
    assert_eq!(graph.read_time_tracking(0).unwrap(), open);
    let closed = graph.write_time_tracking_at(end_request, end_at(end_ms), now).unwrap();
    assert_eq!(closed.running.len(), 1);
    assert_eq!(closed.history[0].end_ms.unwrap() - closed.history[0].start_ms, 3_000);
    assert_eq!(graph.write_time_tracking_at(end_request, end_at(end_ms), || panic!("duplicate write")).unwrap(), closed);
}

#[test]
fn sqlite_constraints_and_request_rollback_protect_intervals() {
    let mut graph = Graph::in_memory().unwrap();
    let activity_id = add(&mut graph, "Writing");
    graph.conn.execute_batch("CREATE TRIGGER reject_receipt BEFORE INSERT ON time_requests BEGIN SELECT RAISE(ABORT, 'test'); END;").unwrap();
    let request = Uuid::new_v4();
    assert!(graph.write_time_tracking(request, Start { activity_id }).is_err());
    assert!(graph.read_time_tracking(0).unwrap().running.is_empty());
    graph.conn.execute_batch("DROP TRIGGER reject_receipt;").unwrap();
    graph.write_time_tracking(request, Start { activity_id }).unwrap();
    let insert = "INSERT INTO time_intervals(id,activity_id,start_ms,end_ms) VALUES ('bypass',?1,20,?2)";
    for end in [None, Some(19)] {
        assert!(matches!(graph.conn.execute(insert, params![activity_id.to_string(), end]),
            Err(rusqlite::Error::SqliteFailure(e, _)) if e.code == rusqlite::ErrorCode::ConstraintViolation));
    }
}

#[test]
fn history_pages_use_stable_order_for_equal_start_times() {
    let mut graph = Graph::in_memory().unwrap();
    let activity_id = add(&mut graph, "Pages");
    for id in 1..=HISTORY_PAGE_SIZE as u128 + 1 {
        graph.write_time_tracking(Uuid::from_u128(id), AddInterval { activity_id, start_ms: 0, end_ms: Some(0) }).unwrap();
    }
    let first = graph.read_time_tracking(0).unwrap();
    let second = graph.read_time_tracking(HISTORY_PAGE_SIZE as u32).unwrap();
    assert!(first.has_more_history);
    assert_eq!(first.history.len(), HISTORY_PAGE_SIZE);
    assert_eq!(second.history.len(), 1);
    assert_eq!(second.history[0].id, Uuid::from_u128(1).to_string());
    assert!(!second.has_more_history);
}

#[test]
fn monthly_report_clips_to_days_and_counts_overlaps_independently_beyond_history_page() {
    let mut graph = Graph::in_memory().unwrap();
    let company = add(&mut graph, "Company");
    let project = add(&mut graph, "Project");
    let outside = add(&mut graph, "Outside");
    let mut interval = |activity_id, start_ms, end_ms| {
        graph.write_time_tracking(
            Uuid::new_v4(), AddInterval { activity_id, start_ms, end_ms },
        ).unwrap();
    };
    interval(company, 50, Some(250));
    interval(project, 180, Some(240)); // overlaps with Company on both days.
    interval(project, 150, Some(150)); // empty.
    interval(project, 275, None); // running is tracked separately.
    interval(outside, 0, Some(100));
    interval(outside, 300, Some(400));
    for _ in 0..55 {
        interval(outside, 400, Some(500));
    }

    assert!(matches!(graph.read_time_report(&[100, 99, 300]), Err(TimeTrackingError::Graph(Error::Invalid(_)))));
    assert!(matches!(graph.read_time_report(&[i64::MIN, i64::MAX]), Err(TimeTrackingError::Graph(Error::Invalid(_)))));
    let report = graph.read_time_report(&[100, 200, 200, 300]).unwrap(); // skipped civil date.
    assert_eq!(report.len(), 2);
    let company = report.iter().find(|row| row.name == "Company").unwrap();
    let project = report.iter().find(|row| row.name == "Project").unwrap();
    assert_eq!(company.completed_day_ms, [100, 0, 50]);
    assert_eq!(company.running_start_ms, None);
    assert_eq!(project.completed_day_ms, [20, 0, 40]);
    assert_eq!(project.running_start_ms, Some(275));
}

#[test]
fn journal_tracked_day_matches_report_and_reads_details_only_on_request() {
    let mut graph = Graph::in_memory().unwrap();
    let writing = add(&mut graph, "Writing");
    let reading = add(&mut graph, "مطالعه");
    let day = 86_400_000;
    let half_hour = 1_800_000;
    let mut record = |activity_id, start_ms, end_ms| {
        graph.write_time_tracking(
            Uuid::new_v4(), AddInterval { activity_id, start_ms, end_ms },
        ).unwrap();
    };
    record(writing, day - half_hour, Some(day + half_hour));
    record(reading, day + half_hour, Some(day + 3 * half_hour));
    record(writing, day + 4 * half_hour, None);
    record(reading, day + 5 * half_hour, Some(day + 5 * half_hour));

    let report = graph.read_time_report(&[0, day, 2 * day, 3 * day]).unwrap();
    for index in 0..3 {
        let start = index as i64 * day;
        let summary = graph.read_tracked_day(start, start + day, false).unwrap();
        let detailed = graph.read_tracked_day(start, start + day, true).unwrap();
        assert!(summary.intervals.is_empty());
        assert_eq!(summary.total_ms, detailed.total_ms);
        assert_eq!(detailed.total_ms, report.iter().map(|row| row.completed_day_ms[index]).sum::<i64>());
        assert_eq!(detailed.total_ms, detailed.intervals.iter().map(|row| row.end_ms - row.start_ms).sum::<i64>());
    }
    let before = graph.read_tracked_day(0, day, true).unwrap();
    assert_eq!(before.intervals, vec![TrackedDayInterval { name: "Writing".into(), start_ms: day - half_hour, end_ms: day }]);
    let after = graph.read_tracked_day(day, 2 * day, true).unwrap();
    assert_eq!(after.intervals, vec![
        TrackedDayInterval { name: "Writing".into(), start_ms: day, end_ms: day + half_hour },
        TrackedDayInterval { name: "مطالعه".into(), start_ms: day + half_hour, end_ms: day + 3 * half_hour },
    ]);
    assert_eq!(graph.read_tracked_day(day, day, true).unwrap().total_ms, 0);
}
