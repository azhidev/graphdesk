use super::*;
use crate::habits::{EventInput, EventKind, HabitCreate, IntervalUnit, RecurrenceMode, Schedule};
use crate::{EditAction, Editor};

const EXTENSION: &str = "graphdesk.habits";

fn positive(mode: RecurrenceMode, clock: Option<&str>) -> HabitCreate {
    HabitCreate {
        id: Uuid::new_v4(),
        definition: HabitDefinition {
            name: "Walk".into(), kind: HabitKind::Positive,
            schedule: Some(Schedule { anchor: 0, every: 1, unit: IntervalUnit::Days, mode, timezone: None }),
            archived: false, native_notifications: false,
            due_clock: clock.map(str::to_owned), negative_timezone: None,
        },
    }
}

fn completion(habit_id: Uuid) -> EventInput {
    EventInput { id: Uuid::new_v4(), habit_id, kind: EventKind::Completion, occurred_at: 10, period_start: None, period_end: None }
}

fn input(event_id: Uuid, expected_event_revision: i64, expected_revision: i64, answer: TimelinessAnswer) -> TimelinessInput {
    TimelinessInput { event_id, expected_event_revision, expected_revision, answer }
}

#[test]
fn timeliness_uses_recorded_definition_in_both_modes() -> Result<()> {
    let mut g = Graph::in_memory()?;
    g.extension_configure(EXTENSION, true)?;
    for mode in [RecurrenceMode::Fixed, RecurrenceMode::AfterCompletion] {
        let create = positive(mode, None);
        let habit_id = create.id;
        let habit = g.habit_create(create)?;
        let before = g.habit_record(completion(habit_id), 10)?;
        let with_clock = HabitDefinition { due_clock: Some("09:30:00".into()), ..habit.definition.clone() };
        g.habit_update(habit_id, 0, with_clock)?;
        // Same occurrence time as the old event: eligibility depends on what
        // was recorded with the event, not the revision at that timestamp.
        let after = g.habit_record(completion(habit_id), 10)?;
        g.habit_update(habit_id, 1, HabitDefinition { archived: true, ..habit.definition })?;
        assert!(!g.habit_timeliness(before.id)?.eligible);
        assert!(matches!(g.habit_set_timeliness(input(before.id, 0, 0, TimelinessAnswer::Late)), Err(Error::Invalid(_))));
        assert!(g.habit_timeliness(after.id)?.eligible);
        let receipt = g.habit_set_timeliness(input(after.id, 0, 0, TimelinessAnswer::OnTime))?;
        assert_eq!(receipt, TimelinessReceipt { event_id: after.id, revision: 1, answer: TimelinessAnswer::OnTime });
    }
    let negative_id = Uuid::new_v4();
    g.habit_create(HabitCreate { id: negative_id, definition: HabitDefinition {
        name: "No soda".into(), kind: HabitKind::Negative, schedule: None, archived: false,
        native_notifications: false, due_clock: None, negative_timezone: Some("UTC".into()),
    } })?;
    for (kind, period_start, period_end) in [(EventKind::Lapse, None, None), (EventKind::Confirmation, Some(0), Some(9))] {
        let event = g.habit_record(EventInput { kind, period_start, period_end, ..completion(negative_id) }, 10)?;
        assert!(!g.habit_timeliness(event.id)?.eligible);
        assert!(matches!(g.habit_set_timeliness(input(event.id, 0, 0, TimelinessAnswer::Unknown)), Err(Error::Invalid(_))));
    }
    Ok(())
}

#[test]
fn timeliness_independent_cas_persists_unknown_and_survives_void_restore() -> Result<()> {
    use TimelinessAnswer::*;
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("timeliness.db");
    let mut g = Graph::create(&path)?;
    g.extension_configure(EXTENSION, true)?;
    let habit = g.habit_create(positive(RecurrenceMode::Fixed, Some("09:30:00")))?;
    let event = g.habit_record(completion(habit.id), 10)?;
    let id = event.id;
    assert_eq!(g.habit_timeliness(id)?, TimelinessStatus { event_id: id, event_revision: 0, eligible: true, revision: 0, answer: Unknown });
    let reminder_before = g.habit_status(habit.id, 11)?.reminder;
    assert_eq!(g.habit_set_timeliness(input(id, 0, 0, OnTime))?.revision, 1);
    assert_eq!(g.habit_status(habit.id, 11)?.reminder, reminder_before);
    assert_eq!(g.habit_events(habit.id, None, 1)?, vec![event]);
    g.habit_correct(id, 0, true)?;
    assert_eq!(g.habit_timeliness(id)?, TimelinessStatus { event_id: id, event_revision: 1, eligible: false, revision: 1, answer: OnTime });
    assert!(matches!(g.habit_set_timeliness(input(id, 1, 1, Late)), Err(Error::Invalid(_))));
    g.habit_correct(id, 1, false)?;
    assert!(matches!(g.habit_set_timeliness(input(id, 0, 1, Late)), Err(Error::Conflict(_))));
    assert!(matches!(g.habit_set_timeliness(input(id, 2, 0, Late)), Err(Error::Conflict(_))));
    assert_eq!(g.habit_timeliness(id)?, TimelinessStatus { event_id: id, event_revision: 2, eligible: true, revision: 1, answer: OnTime });
    assert_eq!(g.habit_set_timeliness(input(id, 2, 1, Unknown))?.revision, 2);
    drop(g);

    let mut g = Graph::open(&path)?;
    assert_eq!(g.habit_timeliness(id)?, TimelinessStatus { event_id: id, event_revision: 2, eligible: true, revision: 2, answer: Unknown });
    assert!(matches!(g.habit_set_timeliness(input(id, 2, 0, Late)), Err(Error::Conflict(_))));
    let mut other_writer = Graph::open(&path)?;
    assert_eq!(other_writer.habit_set_timeliness(input(id, 2, 2, Late))?.revision, 3);
    assert!(matches!(g.habit_set_timeliness(input(id, 2, 2, OnTime)), Err(Error::Conflict(_))));
    assert_eq!(g.habit_timeliness(id)?.answer, Late);

    g.extension_configure(EXTENSION, false)?;
    assert!(matches!(g.habit_timeliness(id), Err(Error::Invalid(_))));
    assert!(matches!(other_writer.habit_set_timeliness(input(id, 2, 3, Unknown)), Err(Error::Invalid(_))));
    g.extension_configure(EXTENSION, true)?;
    assert_eq!(g.habit_timeliness(id)?.revision, 3);
    Ok(())
}

#[test]
fn timeliness_scopes_event_ids_to_each_graph() -> Result<()> {
    let mut a = Graph::in_memory()?;
    let mut b = Graph::in_memory()?;
    let habit = positive(RecurrenceMode::Fixed, Some("09:30:00"));
    for g in [&mut a, &mut b] {
        g.extension_configure(EXTENSION, true)?;
        g.habit_create(habit.clone())?;
    }
    let completion = completion(habit.id);
    let id = completion.id;
    a.habit_record(completion.clone(), 10)?;
    a.habit_set_timeliness(input(id, 0, 0, TimelinessAnswer::Late))?;
    assert!(matches!(b.habit_timeliness(id), Err(Error::NotFound)));
    assert!(matches!(b.habit_set_timeliness(input(id, 0, 0, TimelinessAnswer::OnTime)), Err(Error::NotFound)));
    assert!(matches!(b.habit_timeliness(Uuid::nil()), Err(Error::Invalid(_))));
    b.habit_record(completion, 10)?;
    assert_eq!(b.habit_timeliness(id)?.revision, 0);
    b.habit_set_timeliness(input(id, 0, 0, TimelinessAnswer::OnTime))?;
    assert_eq!(a.habit_timeliness(id)?.answer, TimelinessAnswer::Late);
    Ok(())
}

#[test]
fn timeliness_migration_upgrades_version_nine_without_backfill() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("upgrade.db");
    let conn = rusqlite::Connection::open(&path)?;
    conn.execute_batch(
        "PRAGMA foreign_keys=ON;
         PRAGMA recursive_triggers=ON;
         PRAGMA journal_mode=WAL;
         CREATE TABLE schema_migrations (
             version INTEGER PRIMARY KEY, name TEXT NOT NULL, source TEXT NOT NULL,
             applied_at INTEGER NOT NULL DEFAULT (unixepoch())
         ) STRICT;",
    )?;
    crate::search::register(&conn)?;
    let tx = conn.unchecked_transaction()?;
    for (index, (name, source)) in crate::migrations::MIGRATIONS.iter().take(9).enumerate() {
        tx.execute_batch(source)?;
        if *name == "inline_references" {
            crate::references::backfill(&tx)?;
        }
        if *name == "reliability" {
            tx.execute("INSERT INTO graph_identity VALUES(1,?1)", [Uuid::new_v4().to_string()])?;
        }
        tx.execute(
            "INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)",
            rusqlite::params![index as i64 + 1, name, source.replace("\r\n", "\n")],
        )?;
    }
    tx.commit()?;

    let mut g = Graph { conn };
    g.extension_configure(EXTENSION, true)?;
    let habit = g.habit_create(positive(RecurrenceMode::Fixed, None))?;
    let old = g.habit_record(completion(habit.id), 10)?;
    assert_eq!(g.conn.query_row("SELECT max(version) FROM schema_migrations", [], |r| r.get::<_, i64>(0))?, 9);
    assert_eq!(g.conn.query_row("SELECT count(*) FROM sqlite_master WHERE name IN ('daily_template_config','daily_template_require_eligible_apply','journal_template_state','journal_template_require_outcome','journal_template_remember_delete')", [], |r| r.get::<_, i64>(0))?, 0);
    drop(g);

    assert!(Graph::inspect_identity(&path, true).is_err());
    let g = Graph::open(&path)?;
    assert_eq!(Graph::inspect_identity(&path, true)?, g.id()?);
    assert_eq!(g.habit_get(habit.id)?, habit);
    assert_eq!(g.habit_events(habit.id, None, 1)?, vec![old.clone()]);
    assert_eq!(g.habit_timeliness(old.id)?, TimelinessStatus {
        event_id: old.id, event_revision: 0, eligible: false, revision: 0, answer: TimelinessAnswer::Unknown,
    });
    assert_eq!(g.conn.query_row("SELECT count(*) FROM habit_timeliness", [], |r| r.get::<_, i64>(0))?, 0);
    Ok(())
}

#[test]
fn timeliness_editor_write_preserves_block_undo() -> Result<()> {
    let mut editor = Editor::new(Graph::in_memory()?);
    let page = editor.create_page("History")?;
    editor.apply(page.id, EditAction::Append, None)?;
    editor.extension_configure(EXTENSION, true)?;
    let habit = editor.habit_create(positive(RecurrenceMode::Fixed, Some("09:30:00")))?;
    let event = editor.habit_record(completion(habit.id), 10)?;
    editor.habit_set_timeliness(input(event.id, 0, 0, TimelinessAnswer::Late))?;
    editor.history(page.id, false)?;
    assert!(editor.graph().page_blocks(page.id)?.is_empty());
    assert_eq!(editor.graph().habit_timeliness(event.id)?.answer, TimelinessAnswer::Late);
    Ok(())
}

#[test]
fn timeliness_input_uses_strict_snake_case_answers() {
    let id = Uuid::new_v4();
    let mut json = serde_json::json!({ "event_id": id, "expected_event_revision": 0, "expected_revision": 0, "answer": "on_time" });
    assert_eq!(serde_json::from_value::<TimelinessInput>(json.clone()).unwrap(), input(id, 0, 0, TimelinessAnswer::OnTime));
    json["answer"] = "OnTime".into();
    assert!(serde_json::from_value::<TimelinessInput>(json.clone()).is_err());
    json["answer"] = "late".into();
    json["habit_id"] = serde_json::json!(Uuid::new_v4());
    assert!(serde_json::from_value::<TimelinessInput>(json).is_err());
}
