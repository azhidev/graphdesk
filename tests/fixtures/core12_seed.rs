// Compiled against each historical Android revision by tests/core12_history.py.
use graph_core::{
    Editor, Graph, TaskStatus,
    habits::{EventInput, EventKind, HabitCreate, HabitDefinition, HabitKind},
    recovery::RecoveryStore,
    time_tracking::TimeTrackingChange,
};
use std::{path::PathBuf, time::{SystemTime, UNIX_EPOCH}};
use uuid::Uuid;

fn main() -> Result<(), Box<dyn std::error::Error>> {
    let root = PathBuf::from(std::env::args_os().nth(1).unwrap());
    let mut graph = Graph::create(root.join("graphdesk-foundation.sqlite3"))?;
    let graph_id = graph.id()?;
    let foundation = graph.create_page("Android Foundation")?;
    graph.create_block(foundation.id, None, "Foundation — untouched")?;
    let project = graph.create_page("Development")?;
    let notes = graph.create_page("Development/Notes")?;
    let page_block = graph.create_block(project.id, None, "Trail marker [[Development/Notes]]")?;
    graph.create_block(notes.id, None, "Project notes")?;
    let journal = graph.create_journal("2026-03-21")?;
    let other_day = graph.create_journal("2026-03-22")?;
    let parent = graph.create_block(journal.id, None, "[[Development]] برنامه‌ريزي 😀")?;
    let child = graph.create_block(journal.id, Some(parent.id), "Nested [[Development/Notes]]")?;
    graph.create_block(journal.id, Some(child.id), "Nested leaf")?;
    graph.create_block(other_day.id, None, "Second journal day")?;
    graph.set_task_status(parent.id, Some(TaskStatus::Todo))?;
    graph.set_task_status(child.id, Some(TaskStatus::Done))?;
    graph.extension_configure("graphdesk.tally", true)?;
    graph.extension_write("graphdesk.tally", 0, serde_json::json!({"schema":1,"count":8}))?;
    graph.extension_configure("graphdesk.habits", true)?;
    let habit = graph.habit_create(HabitCreate { id: Uuid::new_v4(), definition: HabitDefinition {
        name: "Distraction".into(), kind: HabitKind::Negative, schedule: None, archived: false,
        native_notifications: false, due_clock: None, negative_timezone: None,
    }})?;
    graph.habit_record(EventInput {
        id: Uuid::new_v4(), habit_id: habit.id, kind: EventKind::Lapse,
        occurred_at: 10, period_start: None, period_end: None,
    }, 11)?;
    let activity = Uuid::new_v4();
    graph.write_time_tracking(activity, TimeTrackingChange::AddActivity {name: "Tracked".into()})?;
    graph.write_time_tracking(Uuid::new_v4(), TimeTrackingChange::AddInterval {
        activity_id: activity, start_ms: 100, end_ms: Some(200),
    })?;
    graph.write_time_tracking(Uuid::new_v4(), TimeTrackingChange::AddInterval {
        activity_id: activity, start_ms: 300, end_ms: Some(500),
    })?;
    let editor = Editor::new(graph);
    let revision = editor.note_state(page_block.id)?.revision.unwrap();
    drop(editor);

    let recovery_dir = root.join("recovery");
    std::fs::create_dir(&recovery_dir)?;
    let mut recovery = RecoveryStore::open(recovery_dir.join(format!("{graph_id}.sqlite3")))?;
    let draft = Uuid::new_v4();
    let now = SystemTime::now().duration_since(UNIX_EPOCH)?.as_secs() as i64;
    recovery.put(graph_id, project.id, page_block.id, &page_block.content, revision,
        "Recovered existing block — پیش‌نویس 😀", now)?;
    recovery.note_put(graph_id, draft, draft, "2026-03-22", "Historical draft — یادداشت", /* TODO_INTENT */ now)?;
    Ok(())
}
