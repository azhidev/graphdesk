// Single-page historical-open fixture compiled against b6de9c8's exact core API.
// This is a separately labeled fixture-injection probe; it does not replace the
// rich core12_seed.rs fixture used for the migration/recovery comparisons.
use graph_core::{Editor, Graph, recovery::RecoveryStore};
use std::{path::PathBuf, time::{SystemTime, UNIX_EPOCH}};
use uuid::Uuid;

fn main() -> Result<(), Box<dyn std::error::Error>> {
    let root = PathBuf::from(std::env::args_os().nth(1).unwrap());
    let mut graph = Graph::create(root.join("graphdesk-foundation.sqlite3"))?;
    let graph_id = graph.id()?;
    let foundation = graph.create_page("Android Foundation")?;
    let block = graph.create_block(foundation.id, None, "Foundation — untouched")?;
    let editor = Editor::new(graph);
    let revision = editor.note_state(block.id)?.revision.unwrap();
    drop(editor);

    let recovery_dir = root.join("recovery");
    std::fs::create_dir(&recovery_dir)?;
    let mut recovery = RecoveryStore::open(recovery_dir.join(format!("{graph_id}.sqlite3")))?;
    let draft = Uuid::new_v4();
    let now = SystemTime::now().duration_since(UNIX_EPOCH)?.as_secs() as i64;
    recovery.put(graph_id, foundation.id, block.id, &block.content, revision,
        "Historical compatible draft — پیش‌نویس 😀", now)?;
    recovery.note_put(graph_id, draft, draft, "2026-03-22",
        "Historical compatible journal — یادداشت", now)?;
    Ok(())
}
