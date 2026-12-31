use super::*;
use crate::{BlockHeading, BlockPresentation, DailyTemplateNode, TaskStatus};

const DATE: &str = "2024-02-29";

fn nodes() -> Vec<DailyTemplateNode> {
    vec![
        DailyTemplateNode {
            id: 42, parent: None, text: "Root".into(), task_status: None, presentation: None,
        },
        DailyTemplateNode {
            id: 7, parent: Some(42), text: "[[Old]]".into(), task_status: Some(TaskStatus::Doing),
            presentation: Some(BlockPresentation { heading: Some(BlockHeading::H2), icon: None }),
        },
    ]
}

fn enabled(graph: Graph) -> Result<Editor> {
    let mut e = Editor::new(graph);
    e.set_daily_template(0, true, "2026-12-30", nodes())?;
    Ok(e)
}

fn input() -> TemplateFirstInput<'static> {
    TemplateFirstInput {
        request_id: Uuid::new_v4(), date: DATE, expected_page: None,
        expected_config_revision: 1, target: TemplateTarget::Edit { node_id: 7 },
        content: "  accepted [[New]]  ",
    }
}

fn receipts(e: &Editor) -> Result<i64> {
    Ok(e.graph.conn.query_row("SELECT count(*) FROM journal_template_receipts", [], |r| r.get(0))?)
}

fn conflict(e: &mut Editor, request: TemplateFirstInput<'_>) {
    assert!(matches!(e.accept_template_input(request), Err(Error::Conflict(_))));
}

#[test]
fn edit_maps_child_and_replays_only_input_with_style_task_and_links() -> Result<()> {
    let mut e = enabled(Graph::in_memory()?)?;
    let old = e.create_page("Old")?.id.to_string();
    let new = e.create_page("New")?.id.to_string();
    let request = input();
    let result = e.accept_template_input(request)?;
    let page = result.page.id;
    let id = result.block.id;
    assert_eq!(result.edit.focus_id, Some(id));
    assert_eq!(result.edit.changed, e.graph().page_blocks(page)?);
    assert_eq!(result.edit.changed.len(), 2);
    let root = &result.edit.changed[0];
    assert_eq!(root.content, "Root");
    assert_eq!(result.block.parent_id, Some(root.id));
    assert_eq!(result.block.content, request.content);
    assert_eq!(result.block.task_status.as_deref(), Some("doing"));
    assert_eq!(result.edit.revisions.len(), 2);
    assert_eq!(result.edit.revisions[&root.id], 0);
    assert_eq!(result.edit.revisions[&id], 1);
    assert_eq!(snapshot(&e.graph.conn, page)?[&id].inline[0].2.as_ref(), Some(&new));
    assert_eq!(e.accept_template_input(request)?.block, result.block);
    assert_eq!(receipts(&e)?, 1);

    let undo = e.history(page, false)?;
    assert!(!undo.can_undo && undo.can_redo);
    assert_eq!(undo.changed.len(), 1);
    assert_eq!(undo.changed[0].content, "[[Old]]");
    assert_eq!(undo.changed[0].task_status.as_deref(), Some("doing"));
    assert_eq!(e.graph().page_blocks(page)?.len(), 2);
    assert_eq!(e.graph().block_presentations(page)?[&id], nodes()[1].presentation.unwrap());
    assert_eq!(snapshot(&e.graph.conn, page)?[&id].inline[0].2.as_ref(), Some(&old));
    conflict(&mut e, request);
    assert_eq!(e.history(page, true)?.changed, vec![result.block]);
    assert_eq!(snapshot(&e.graph.conn, page)?[&id].inline[0].2.as_ref(), Some(&new));
    conflict(&mut e, request); // text ABA
    Ok(())
}

#[test]
fn capture_appends_one_root_to_pending_page_and_undo_keeps_seed() -> Result<()> {
    for todo in [false, true] {
        let mut e = enabled(Graph::in_memory()?)?;
        let page = e.journal(DATE)?.id;
        conflict(&mut e, input());
        let request = TemplateFirstInput {
            expected_page: Some(page), target: TemplateTarget::Capture { todo }, ..input()
        };
        let result = e.accept_template_input(request)?;
        let id = result.block.id;
        assert_eq!(result.page.id, page);
        assert_eq!(result.edit.changed.len(), 3);
        assert_eq!(result.edit.revisions.len(), 3);
        assert_eq!(result.edit.revisions[&id], 0);
        assert_eq!(result.edit.focus_id, Some(id));
        assert_eq!(result.block.parent_id, None);
        assert_eq!(result.block.position, 1);
        assert_eq!(result.block.task_status.as_deref(), todo.then_some("todo"));
        let rows = snapshot(&e.graph.conn, page)?;
        assert_eq!(rows[&id].todo_conversion_date, None);
        assert_eq!(rows[&id].inline[0].1, "New");
        conflict(&mut e, TemplateFirstInput { target: TemplateTarget::Capture { todo: !todo }, ..request });
        assert_eq!(e.accept_template_input(request)?.block, result.block);
        let undo = e.history(page, false)?;
        assert_eq!(undo.removed, vec![id]);
        assert!(!undo.can_undo);
        assert_eq!(e.graph().page_blocks(page)?.len(), 2);
        conflict(&mut e, request);
        assert_eq!(e.history(page, true)?.changed, vec![result.block]);
        conflict(&mut e, request); // deleted and restored
    }
    Ok(())
}

#[test]
fn durable_retry_checks_original_request_and_task_aba_without_new_history() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("retry.db");
    let mut e = enabled(Graph::create(&path)?)?;
    let request = input();
    let result = e.accept_template_input(request)?;
    let page = result.page.id;
    let id = result.block.id;
    for changed in [
        TemplateFirstInput { date: "2024-03-01", ..request },
        TemplateFirstInput { expected_page: Some(page), ..request },
        TemplateFirstInput { expected_config_revision: 2, ..request },
        TemplateFirstInput { target: TemplateTarget::Edit { node_id: 42 }, ..request },
        TemplateFirstInput { target: TemplateTarget::Capture { todo: false }, ..request },
        TemplateFirstInput { content: "different", ..request },
        input(),
    ] {
        conflict(&mut e, changed);
    }
    assert!(e.find_journal("2024-03-01")?.is_none());
    e.set_daily_template(1, false, DATE, vec![])?;
    drop(e);
    let mut e = Editor::new(Graph::open(&path)?);
    let retry = e.accept_template_input(request)?;
    assert_eq!(retry.block, result.block);
    assert_eq!(retry.page, result.page);
    assert_eq!(retry.edit.revisions, result.edit.revisions);
    assert!(!retry.edit.can_undo);
    assert_eq!(receipts(&e)?, 1);
    e.apply(page, EditAction::Task {
        id, expected: Some(TaskStatus::Doing), status: Some(TaskStatus::Done),
    }, None)?;
    conflict(&mut e, request);
    e.history(page, false)?;
    assert_eq!(e.note_state(id)?.block, Some(result.block));
    conflict(&mut e, request);
    Ok(())
}

#[test]
fn rejected_inputs_and_late_receipt_failure_leave_no_partial_state() -> Result<()> {
    let mut e = enabled(Graph::in_memory()?)?;
    for request in [
        TemplateFirstInput { content: " \n ", ..input() },
        TemplateFirstInput { target: TemplateTarget::Capture { todo: true }, content: "\t", ..input() },
        TemplateFirstInput { content: "[[Old]]", ..input() },
        TemplateFirstInput { target: TemplateTarget::Edit { node_id: 8 }, ..input() },
        TemplateFirstInput { expected_config_revision: 0, ..input() },
        TemplateFirstInput { expected_page: Some(Uuid::new_v4()), ..input() },
        TemplateFirstInput { date: "2025-02-29", ..input() },
    ] {
        assert!(e.accept_template_input(request).is_err());
        assert!(e.graph().pages()?.is_empty());
        assert_eq!(e.graph().journal_template_snapshot(DATE)?.outcome, None);
    }
    e.graph.conn.execute_batch(
        "CREATE TEMP TRIGGER fail_receipt AFTER INSERT ON journal_template_receipts
         BEGIN SELECT RAISE(ABORT,'late failure'); END;"
    )?;
    let request = TemplateFirstInput { content: "[[2026-03-01]]", ..input() };
    for attempt in [request, TemplateFirstInput { target: TemplateTarget::Capture { todo: true }, ..request }] {
        let err = e.accept_template_input(attempt).unwrap_err();
        assert!(err.to_string().contains("late failure"), "{err}");
        assert!(e.graph().pages()?.is_empty());
        assert_eq!(receipts(&e)?, 0);
        assert!(e.history.pages.is_empty());
        for table in ["blocks", "block_revisions", "journal_template_state", "inline_references", "block_properties"] {
            assert_eq!(e.graph.conn.query_row(&format!("SELECT count(*) FROM {table}"), [],
                |r| r.get::<_, i64>(0))?, 0);
        }
    }
    e.graph.conn.execute_batch("DROP TRIGGER fail_receipt;")?;
    assert!(e.accept_template_input(request)?.edit.can_undo);
    assert_eq!(receipts(&e)?, 1);
    Ok(())
}

#[test]
fn only_eligible_previews_allow_input() -> Result<()> {
    let mut e = Editor::new(Graph::in_memory()?);
    conflict(&mut e, TemplateFirstInput { expected_config_revision: 0, ..input() });
    assert!(e.find_journal(DATE)?.is_none());
    e.set_daily_template(0, true, "2026-12-30", nodes())?;
    e.create_page(DATE)?;
    conflict(&mut e, input());
    let manual = "2024-03-01";
    e.graph.conn.execute("INSERT INTO journal_template_state(date,outcome) VALUES(?1,'legacy')", [manual])?;
    conflict(&mut e, TemplateFirstInput { date: manual, ..input() });
    let excluded = "2024-03-02";
    e.graph.conn.execute("INSERT INTO journal_template_exclusions VALUES(?1,'cleared')", [excluded])?;
    conflict(&mut e, TemplateFirstInput { date: excluded, ..input() });
    let blank = "2024-03-03";
    let note = e.start_journal_block(blank, Uuid::new_v4())?;
    conflict(&mut e, TemplateFirstInput {
        date: blank, expected_page: Some(note.page.id), target: TemplateTarget::Capture { todo: false }, ..input()
    });
    assert_eq!(e.graph().page_blocks(note.page.id)?, vec![note.block]);
    assert_eq!(receipts(&e)?, 0);
    Ok(())
}

#[test]
fn racing_edit_and_capture_have_one_winner_and_one_receipt() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("race.db");
    let first = enabled(Graph::create(&path)?)?;
    let second = Editor::new(Graph::open(&path)?);
    let barrier = std::sync::Arc::new(std::sync::Barrier::new(2));
    let capture = TemplateFirstInput { target: TemplateTarget::Capture { todo: true }, ..input() };
    let handles: Vec<_> = [(first, input()), (second, capture)].into_iter().map(|(mut e, request)| {
        let barrier = barrier.clone();
        std::thread::spawn(move || {
            barrier.wait();
            match e.accept_template_input(request) {
                Ok(result) => Some((request, result.block)),
                Err(Error::Conflict(_)) => None,
                Err(err) => panic!("unexpected failure: {err}"),
            }
        })
    }).collect();
    let winners: Vec<_> = handles.into_iter().filter_map(|h| h.join().unwrap()).collect();
    assert_eq!(winners.len(), 1);
    let mut e = Editor::new(Graph::open(&path)?);
    let retry = e.accept_template_input(winners[0].0)?;
    assert_eq!(retry.block, winners[0].1);
    assert_eq!(retry.edit.changed.len(), if winners[0].0.request_id == capture.request_id { 3 } else { 2 });
    assert_eq!(receipts(&e)?, 1);
    Ok(())
}

#[test]
fn same_request_race_commits_once_and_page_deletion_keeps_receipt() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("duplicate.db");
    let first = enabled(Graph::create(&path)?)?;
    let second = Editor::new(Graph::open(&path)?);
    let request = input();
    let barrier = std::sync::Arc::new(std::sync::Barrier::new(2));
    let handles: Vec<_> = [first, second].into_iter().map(|mut e| {
        let barrier = barrier.clone();
        std::thread::spawn(move || {
            barrier.wait();
            e.accept_template_input(request).unwrap()
        })
    }).collect();
    let results: Vec<_> = handles.into_iter().map(|h| h.join().unwrap()).collect();
    assert_eq!(results[0].block, results[1].block);
    assert_eq!(results[0].edit.revisions, results[1].edit.revisions);
    assert_ne!(results[0].edit.can_undo, results[1].edit.can_undo);

    let mut e = Editor::new(Graph::open(&path)?);
    let unregistered = Connection::open(&path)?;
    crate::search::register(&unregistered)?;
    for sql in [
        "INSERT INTO journal_template_receipts SELECT * FROM journal_template_receipts",
        "UPDATE journal_template_receipts SET stale=1",
        "DELETE FROM journal_template_receipts",
    ] {
        let err = unregistered.execute(sql, []).unwrap_err();
        assert!(err.to_string().contains("graphdesk_schema17_writer"), "{err}");
    }
    e.graph.conn.execute("DELETE FROM pages WHERE id=?1", [results[0].page.id.to_string()])?;
    conflict(&mut e, request);
    assert!(e.find_journal(DATE)?.is_none());
    assert_eq!(receipts(&e)?, 1);
    Ok(())
}
