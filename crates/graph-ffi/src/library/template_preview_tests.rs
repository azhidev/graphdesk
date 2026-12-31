use super::*;
use crate::{
    MobileBlockPresentation, MobileDailyTemplateNode, MobileJournalTemplateDisposition as Disposition,
    MobileTemplateFirstInput, MobileTemplateTarget,
};

const DAY: &str = "2026-12-31";

fn fixture() -> (tempfile::TempDir, Arc<GraphLibrary>, SessionId) {
    let dir = tempfile::tempdir().unwrap();
    let lib = GraphLibrary::open(dir.path().to_str().unwrap().into()).unwrap();
    let active = lib.create_graph(None, "Daily".into()).unwrap().active.unwrap();
    (dir, lib, active.session_id)
}

fn nodes() -> Vec<MobileDailyTemplateNode> {
    vec![
        MobileDailyTemplateNode {
            id: 42, parent: None, text: "Root".into(), task_status: None, presentation: None,
        },
        MobileDailyTemplateNode {
            id: 7, parent: Some(42), text: "Seed".into(), task_status: Some("doing".into()),
            presentation: Some(MobileBlockPresentation {
                heading: Some("h2".into()), icon: Some("notes".into()),
            }),
        },
    ]
}

fn input() -> MobileTemplateFirstInput {
    MobileTemplateFirstInput {
        request_id: Uuid::new_v4().to_string(),
        date: DAY.into(),
        expected_page: None,
        expected_config_revision: 1,
        target: MobileTemplateTarget::Edit { node_id: 7 },
        content: "  accepted text  ".into(),
    }
}

#[test]
fn preview_is_read_only_and_scoped_to_the_active_graph() {
    let (_dir, lib, session) = fixture();
    let pages = lib.workspace_pages(session.clone()).unwrap();
    let off = lib.journal_template_preview(session.clone(), DAY.into()).unwrap();
    assert_eq!(off.disposition, Disposition::Disabled);
    assert!(!off.config.enabled && !off.has_blocks && off.page.is_none());
    assert_eq!(off.config.revision, 0);
    assert!(matches!(lib.accept_template_input(session.clone(), MobileTemplateFirstInput {
        expected_config_revision: 0, ..input()
    }), Err(GraphError::Conflict)));

    let config = lib.save_daily_template(session.clone(), 0, true, DAY.into(), nodes()).unwrap();
    assert_eq!(config.revision, 1);
    assert_eq!(config.nodes, nodes());
    for day in ["2024-02-29", DAY, "2027-01-01"] {
        let preview = lib.journal_template_preview(session.clone(), day.into()).unwrap();
        assert_eq!(preview.date, day);
        assert_eq!(preview.disposition, Disposition::EligiblePreview);
        assert_eq!(preview.config, config);
        assert!(preview.page.is_none() && !preview.has_blocks);
        assert!(lib.workspace_journal(session.clone(), day.into()).unwrap().is_none());
    }
    assert_eq!(lib.workspace_pages(session.clone()).unwrap(), pages);
    assert_eq!(lib.read_daily_template(session.clone()).unwrap(), config);
    let next = lib.create_graph(Some(session.clone()), "Other".into()).unwrap().active.unwrap();
    assert!(matches!(lib.journal_template_preview(session.clone(), DAY.into()), Err(GraphError::StaleSession)));
    assert!(matches!(lib.accept_template_input(session, input()), Err(GraphError::StaleSession)));
    assert_eq!(lib.journal_template_preview(next.session_id, DAY.into()).unwrap(), off);
}

#[test]
fn selected_child_keeps_identity_style_and_history_on_retry() {
    let (_dir, lib, session) = fixture();
    lib.save_daily_template(session.clone(), 0, true, DAY.into(), nodes()).unwrap();
    let request = input();
    let result = lib.accept_template_input(session.clone(), request.clone()).unwrap();
    assert_eq!(lib.accept_template_input(session.clone(), request.clone()).unwrap(), result);
    let preview = lib.journal_template_preview(session.clone(), DAY.into()).unwrap();
    assert_eq!(preview.disposition, Disposition::ExistingContent);
    assert!(preview.has_blocks);
    assert_eq!(preview.page.as_ref(), Some(&result.outline.page));
    let rows = &result.outline.blocks;
    assert_eq!(rows.len(), 2);
    assert_eq!(rows[0].revision, 0);
    assert_eq!(rows[1].parent_id.as_ref(), Some(&rows[0].id));
    assert_eq!(rows[1].id, result.focus_id);
    assert_eq!(rows[1].content, request.content);
    assert_eq!(rows[1].revision, 1);
    assert_eq!(rows[1].presentation, nodes()[1].presentation);
    assert_eq!(rows[1].task_status.as_deref(), Some("doing"));
    assert!(result.outline.can_undo && !result.outline.can_redo);
    let undo = lib.undo_journal_change(session.clone(), DAY.into()).unwrap();
    assert_eq!(undo.outline.blocks[1].content, "Seed");
    assert!(!undo.outline.can_undo && undo.outline.can_redo);
    let redo = lib.redo_journal_change(session, DAY.into()).unwrap();
    assert_eq!(redo.focus_id, result.focus_id);
    assert_eq!(redo.outline.blocks[1].content, request.content);
}

#[test]
fn capture_on_existing_empty_page_appends_only_once() {
    let (_dir, lib, session) = fixture();
    lib.save_daily_template(session.clone(), 0, true, DAY.into(), nodes()).unwrap();
    let page = lib.with_library(|state| state.active(&session)?.session.with_open(|open| {
        Ok(open.editor.journal(DAY)?.id.to_string())
    })).unwrap();
    let preview = lib.journal_template_preview(session.clone(), DAY.into()).unwrap();
    assert_eq!(preview.disposition, Disposition::EligiblePreview);
    assert!(!preview.has_blocks);
    assert_eq!(preview.page.unwrap().id, page);
    let mut request = MobileTemplateFirstInput {
        target: MobileTemplateTarget::Capture { todo: true }, ..input()
    };
    assert!(matches!(lib.accept_template_input(session.clone(), request.clone()), Err(GraphError::Conflict)));
    request.expected_page = Some(page.clone());
    let result = lib.accept_template_input(session.clone(), request.clone()).unwrap();
    assert_eq!(result.outline.page.id, page);
    assert_eq!(lib.accept_template_input(session.clone(), request.clone()).unwrap(), result);
    let rows = &result.outline.blocks;
    assert_eq!(rows.len(), 3);
    let capture = rows.iter().find(|row| row.id == result.focus_id).unwrap();
    assert!(capture.parent_id.is_none());
    assert_eq!(capture.content, request.content);
    assert_eq!(capture.revision, 0);
    assert_eq!(capture.task_status.as_deref(), Some("todo"));
    request.target = MobileTemplateTarget::Capture { todo: false };
    assert!(matches!(lib.accept_template_input(session.clone(), request), Err(GraphError::Conflict)));
    let undo = lib.undo_journal_change(session, DAY.into()).unwrap();
    assert_eq!(undo.outline.blocks.len(), 2);
    assert_eq!(undo.outline.blocks[1].content, "Seed");
    assert!(undo.outline.can_redo);
}

#[test]
fn invalid_input_and_stale_config_leave_day_absent() {
    let (_dir, lib, session) = fixture();
    lib.save_daily_template(session.clone(), 0, true, DAY.into(), nodes()).unwrap();
    for invalid in [
        MobileTemplateFirstInput { request_id: "bad".into(), ..input() },
        MobileTemplateFirstInput { expected_page: Some("bad".into()), ..input() },
        MobileTemplateFirstInput { date: "2026-2-1".into(), ..input() },
        MobileTemplateFirstInput { content: "  \n".into(), ..input() },
    ] {
        assert!(matches!(lib.accept_template_input(session.clone(), invalid), Err(GraphError::Invalid)));
    }
    assert!(matches!(lib.accept_template_input(session.clone(), MobileTemplateFirstInput {
        target: MobileTemplateTarget::Edit { node_id: 99 }, ..input()
    }), Err(GraphError::Conflict)));
    let stale = input();
    let updated = lib.save_daily_template(session.clone(), 1, true, DAY.into(), nodes()).unwrap();
    assert_eq!(updated.revision, 2);
    assert!(matches!(lib.save_daily_template(session.clone(), 1, false, DAY.into(), nodes()),
        Err(GraphError::Conflict)));
    assert!(matches!(lib.accept_template_input(session.clone(), stale), Err(GraphError::Conflict)));
    let preview = lib.journal_template_preview(session, DAY.into()).unwrap();
    assert_eq!(preview.config, updated);
    assert_eq!(preview.disposition, Disposition::EligiblePreview);
    assert!(preview.page.is_none());
}
