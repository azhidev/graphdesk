use super::*;

#[test]
fn page_timestamps_expose_stored_second_resolution_columns() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let first = g.create_page("First")?;
    let journal = g.create_journal("2026-12-12")?;
    g.conn.execute("UPDATE pages SET created_at=100, updated_at=300 WHERE id=?1", [first.id.to_string()])?;
    g.conn.execute("UPDATE pages SET created_at=200, updated_at=250 WHERE id=?1", [journal.id.to_string()])?;
    let stamps = g.page_timestamps()?;
    assert_eq!(stamps.len(), 2);
    assert_eq!(stamps.get(&first.id), Some(&PageTimestamps { created_at: 100, updated_at: 300 }));
    assert_eq!(stamps.get(&journal.id), Some(&PageTimestamps { created_at: 200, updated_at: 250 }));
    g.conn.execute_batch("PRAGMA query_only=ON")?;
    assert_eq!(g.page_timestamps()?.len(), 2);
    Ok(())
}

#[test]
fn journal_lookup_is_read_only_and_preserves_renamed_identity() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("journals.sqlite3");
    let mut g = Graph::create(&path)?;
    let ordinary = g.create_page("2026-10-24")?;
    assert_eq!(ordinary.journal_date, None);
    assert_eq!(serde_json::to_value(&ordinary).unwrap()["journal_date"], serde_json::Value::Null);
    assert_eq!(g.lookup_journal("2026-10-24")?, None); // A date title is not journal identity.
    let journal = g.create_journal("2024-02-29")?;
    assert_eq!(journal.journal_date.as_deref(), Some("2024-02-29"));
    g.rename_page(journal.id, "Leap day سلام")?;
    let reused_title = g.create_page("2024-02-29")?;
    assert_eq!(reused_title.journal_date, None);
    let renamed = g.lookup_journal("2024-02-29")?.unwrap();
    assert_eq!(renamed.id, journal.id);
    assert_eq!(renamed.title, "Leap day سلام");
    assert_eq!(renamed.journal_date, journal.journal_date);
    assert_eq!(g.create_journal("2024-02-29")?, renamed);
    drop(g);
    let mut g = Graph::open(&path)?;
    assert!(g.pages()?.contains(&renamed));
    let before = g.pages()?;
    let changes = g.conn.total_changes();
    g.conn.execute_batch("PRAGMA query_only=ON")?;
    assert_eq!(g.lookup_journal("2024-02-29")?, Some(renamed));
    assert_eq!(g.lookup_journal("2026-10-25")?, None);
    assert_eq!(g.lookup_journal("2026-10-24")?, None);
    for date in ["2023-02-29", "1900-02-29", "2026-04-31", "2026-2-09", "2026-02-9",
        "2026-02-30", "2026-13-01", "2026-00-01", "2026-01-00", "2026-10-24T00:00:00Z",
        " 2026-10-24", "2026-10-24 ", "+10000-01-01", ""] {
        assert!(matches!(g.lookup_journal(date), Err(Error::Invalid(_))), "{date}");
        assert!(matches!(g.create_journal(date), Err(Error::Invalid(_))), "{date}");
    }
    assert_eq!(g.lookup_journal("2000-02-29")?, None);
    assert_eq!(g.pages()?, before);
    assert_eq!(g.conn.total_changes(), changes);
    g.conn.execute_batch("PRAGMA query_only=OFF")?;
    g.delete_page(journal.id)?;
    assert_eq!(g.lookup_journal("2024-02-29")?, None);
    // Reused ordinary titles still cannot be silently converted into a journal.
    assert!(g.create_journal("2024-02-29").is_err());
    Ok(())
}

#[test]
fn task_queries_include_journals_nested_blocks_and_only_selected_statuses() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let beta = g.create_page("Beta")?;
    let alpha = g.create_page("alpha")?;
    let journal = g.create_journal("2026-10-24")?;
    let plain = g.create_block(alpha.id, None, "not a task")?;
    let todo = g.create_block(alpha.id, Some(plain.id), "nested سلام😀")?;
    let doing = g.create_block(beta.id, None, "in progress")?;
    let journal_todo = g.create_block(journal.id, None, "journal task")?;
    let done = g.create_block(beta.id, None, "completed")?;
    let cancelled = g.create_block(alpha.id, None, "cancelled")?;
    for (id, status) in [(todo.id, TaskStatus::Todo), (doing.id, TaskStatus::Doing),
        (journal_todo.id, TaskStatus::Todo), (done.id, TaskStatus::Done), (cancelled.id, TaskStatus::Cancelled)] {
        g.set_task_status(id, Some(status))?;
    }
    let expected = vec![
        TaskHit { id: journal_todo.id, page_id: journal.id, page_title: journal.title.clone(), content: "journal task".into(), task_status: "todo".into() },
        TaskHit { id: todo.id, page_id: alpha.id, page_title: alpha.title.clone(), content: "nested سلام😀".into(), task_status: "todo".into() },
        TaskHit { id: doing.id, page_id: beta.id, page_title: beta.title.clone(), content: "in progress".into(), task_status: "doing".into() },
    ];
    let changes = g.conn.total_changes();
    g.conn.execute_batch("PRAGMA query_only=ON")?;
    assert_eq!(g.tasks(TaskFilter::Active, None, 100, 0)?, expected);
    assert_eq!(g.tasks(TaskFilter::Todo, None, 100, 0)?, expected[..2]);
    assert_eq!(g.tasks(TaskFilter::Doing, None, 100, 0)?, expected[2..]);
    let completed = g.tasks(TaskFilter::Done, None, 100, 0)?;
    assert_eq!(completed.len(), 1);
    assert_eq!(completed[0].id, done.id);
    assert_eq!(completed[0].task_status, "done");
    assert_eq!(g.tasks(TaskFilter::Active, Some(alpha.id), 100, 0)?, expected[1..2]);
    assert_eq!(g.tasks(TaskFilter::Todo, Some(journal.id), 100, 0)?, expected[..1]);
    assert!(g.tasks(TaskFilter::Doing, Some(alpha.id), 100, 0)?.is_empty());
    assert!(g.tasks(TaskFilter::Active, Some(Uuid::new_v4()), 100, 0)?.is_empty());
    assert_eq!(g.conn.total_changes(), changes);
    g.conn.execute_batch("PRAGMA query_only=OFF")?;
    g.rename_page(journal.id, "Zulu")?;
    let renamed = g.tasks(TaskFilter::Active, None, 100, 0)?;
    assert_eq!(renamed.iter().map(|hit| hit.id).collect::<Vec<_>>(), vec![todo.id, doing.id, journal_todo.id]);
    assert_eq!(renamed[2].page_title, "Zulu");
    g.set_task_status(todo.id, None)?;
    g.update_block(doing.id, "current text")?;
    g.delete_page(journal.id)?;
    let remaining = g.tasks(TaskFilter::Active, None, 100, 0)?;
    assert_eq!(remaining.len(), 1);
    assert_eq!(remaining[0].id, doing.id);
    assert_eq!(remaining[0].content, "current text");
    Ok(())
}

#[test]
fn direct_task_setters_validate_date_preserve_cas_and_clear_on_demotion() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let page = g.create_page("Direct tasks")?;
    let id = g.create_block(page.id, None, "ordinary")?.id;
    let date_of = |g: &Graph| -> Result<Option<String>> {
        Ok(g.conn.query_row(
            "SELECT todo_conversion_date FROM blocks WHERE id=?1",
            [id.to_string()], |r| r.get::<_, Option<String>>(0),
        )?)
    };

    // Legacy setter stays source-compatible and never fabricates a date.
    g.set_task_status(id, Some(TaskStatus::Todo))?;
    assert_eq!(date_of(&g)?, None);
    g.set_task_status(id, None)?;
    assert_eq!(date_of(&g)?, None);

    assert!(matches!(
        g.set_task_status_with_date(id, None, Some(TaskStatus::Todo), Some("2024-02-30")),
        Err(Error::Invalid(_))
    ));
    assert!(matches!(
        g.set_task_status_with_date(id, None, Some(TaskStatus::Todo), None),
        Err(Error::Invalid(_))
    ));
    g.set_task_status_with_date(id, None, Some(TaskStatus::Todo), Some("2024-02-29"))?;
    assert_eq!(date_of(&g)?.as_deref(), Some("2024-02-29"));
    assert!(matches!(
        g.set_task_status_with_date(id, Some(TaskStatus::Done), None, None),
        Err(Error::Conflict(_))
    ));
    g.set_task_status_with_date(id, Some(TaskStatus::Todo), Some(TaskStatus::Done), None)?;
    assert_eq!(date_of(&g)?.as_deref(), Some("2024-02-29"));
    g.set_task_status_with_date(id, Some(TaskStatus::Done), Some(TaskStatus::Todo), None)?;
    assert_eq!(date_of(&g)?.as_deref(), Some("2024-02-29"));
    g.set_task_status_with_date(id, Some(TaskStatus::Todo), None, None)?;
    assert_eq!(date_of(&g)?, None);
    assert!(matches!(
        g.set_task_status_with_date(id, Some(TaskStatus::Todo), None, None),
        Err(Error::Conflict(_))
    ));
    Ok(())
}

#[test]
fn task_date_projection_prefers_journal_then_conversion_then_utc_created_at_fallback() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let journal = g.create_journal("2026-12-30")?;
    let ordinary = g.create_page("Ordinary")?;
    let journal_task = g.create_block(journal.id, None, "journal task")?;
    let converted = g.create_block(ordinary.id, None, "converted task")?;
    let legacy = g.create_block(ordinary.id, None, "legacy task")?;
    g.set_task_status_with_date(journal_task.id, None, Some(TaskStatus::Todo), Some("2026-12-25"))?;
    g.set_task_status_with_date(converted.id, None, Some(TaskStatus::Todo), Some("2026-12-24"))?;
    g.set_task_status(legacy.id, Some(TaskStatus::Todo))?;
    g.conn.execute("UPDATE blocks SET created_at=86400 WHERE id=?1", [legacy.id.to_string()])?;
    let stored_legacy: Option<String> = g.conn.query_row(
        "SELECT todo_conversion_date FROM blocks WHERE id=?1", [legacy.id.to_string()], |r| r.get(0),
    )?;
    assert_eq!(stored_legacy, None);

    let projections = g.task_dates(TaskFilter::Active, None, 100, 0)?;
    assert_eq!(projections.len(), 3);
    let by_id = |id: Uuid| projections.iter().find(|p| p.id == id).unwrap();
    let journal_date = by_id(journal_task.id);
    assert_eq!((journal_date.effective_date.as_str(), journal_date.basis, journal_date.approximate),
        ("2026-12-30", TaskDateBasis::JournalDate, false));
    let converted_date = by_id(converted.id);
    assert_eq!((converted_date.effective_date.as_str(), converted_date.basis, converted_date.approximate),
        ("2026-12-24", TaskDateBasis::TodoConversionDate, false));
    let legacy_date = by_id(legacy.id);
    assert_eq!((legacy_date.effective_date.as_str(), legacy_date.basis, legacy_date.approximate),
        ("1970-01-02", TaskDateBasis::BlockCreatedAt, true));
    assert_eq!(g.task_dates(TaskFilter::Active, Some(journal.id), 100, 0)?.len(), 1);
    assert_eq!(g.task_dates(TaskFilter::Active, None, 1, 0)?.len(), 1);
    assert!(g.task_dates(TaskFilter::Active, None, 100, 3)?.is_empty());
    Ok(())
}

#[test]
fn task_breadcrumb_uses_current_physical_ancestry_and_bounds_depth() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let page = g.create_page("Owner")?;
    let other = g.create_page("Referenced")?;
    let root = g.create_block(page.id, None, "Root")?;
    let parent = g.create_block(page.id, Some(root.id), "Old parent")?;
    let task = g.create_block(page.id, Some(parent.id), "Task")?;
    g.set_task_status_with_date(task.id, None, Some(TaskStatus::Todo), Some("2026-12-30"))?;
    g.add_reference(task.id, other.id)?;
    g.update_block(parent.id, "Current\n  parent")?;
    g.set_block_property(task.id, "priority", &serde_json::Value::Null)?;
    let query = TaskQuery {
        priority: TaskPriorityFilter::Unset, ..TaskQuery::default()
    };
    let result = g.query_tasks(&query)?;
    let [item] = result.items.as_slice() else { panic!("expected one canonical task"); };
    assert_eq!((item.id, item.page_id, item.page_title.as_str()), (task.id, page.id, "Owner"));
    assert_eq!((item.parent_id, item.priority), (Some(parent.id), None));
    assert!(!item.ancestors_truncated);
    assert_eq!(item.ancestors, vec![
        TaskAncestor { id: root.id, text: "Root".into() },
        TaskAncestor { id: parent.id, text: "Current parent".into() },
    ]);

    // A move changes the physical breadcrumb. Keep only the nearest 16 ancestors.
    let mut chain = vec![root.id];
    for n in 0..16 {
        let block = g.create_block(page.id, chain.last().copied(), &format!("Level {n}"))?;
        chain.push(block.id);
    }
    g.move_block(task.id, chain.last().copied(), 0)?;
    let result = g.query_tasks(&query)?;
    let [item] = result.items.as_slice() else { panic!("expected one moved task"); };
    assert!(item.ancestors_truncated);
    assert_eq!(item.parent_id, chain.last().copied());
    assert_eq!(item.ancestors.iter().map(|a| a.id).collect::<Vec<_>>(), chain[1..]);
    assert_eq!(item.ancestors.last().unwrap().text, "Level 15");
    Ok(())
}

#[test]
fn unified_task_query_keyset_filters_and_date_precedence() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let journal = g.create_journal("2026-12-30")?;
    let page = g.create_page("Tasks")?;
    let parent = g.create_block(page.id, None, "parent")?;
    let legacy = g.create_block(page.id, None, "legacy task")?;
    let journal_task = g.create_block(journal.id, None, "journal task")?;
    let older = g.create_block(page.id, None, "older high")?;
    let tied_a = g.create_block(page.id, None, "tie a")?;
    let tied_b = g.create_block(page.id, Some(parent.id), "tie b")?;
    let doing = g.create_block(page.id, None, "doing task")?;
    let done = g.create_block(page.id, None, "done task")?;
    g.set_task_status(legacy.id, Some(TaskStatus::Todo))?;
    g.set_task_status_with_date(done.id, None, Some(TaskStatus::Todo), Some("2026-12-31"))?;
    g.set_task_status_with_date(done.id, Some(TaskStatus::Todo), Some(TaskStatus::Done), None)?;
    for (id, status, date) in [
        (journal_task.id, TaskStatus::Todo, Some("2026-12-20")),
        (older.id, TaskStatus::Todo, Some("2026-12-29")),
        (tied_a.id, TaskStatus::Todo, Some("2026-12-30")),
        (tied_b.id, TaskStatus::Todo, Some("2026-12-30")),
        (doing.id, TaskStatus::Doing, Some("2026-12-28")),
    ] {
        g.set_task_status_with_date(id, None, Some(status), date)?;
    }
    let legacy_created = NaiveDate::from_ymd_opt(2026, 12, 30).unwrap()
        .and_hms_opt(12, 0, 0).unwrap().and_utc().timestamp();
    for (id, created_at) in [
        (legacy.id, legacy_created), (journal_task.id, 1_000), (older.id, 99_999),
        (tied_a.id, 500), (tied_b.id, 500), (doing.id, 400), (done.id, 2_000),
    ] {
        g.conn.execute("UPDATE blocks SET created_at=?2 WHERE id=?1", params![id.to_string(), created_at])?;
    }
    for (id, priority) in [
        (older.id, Some(TaskPriority::High)), (legacy.id, Some(TaskPriority::Medium)),
        (journal_task.id, Some(TaskPriority::Medium)), (tied_a.id, Some(TaskPriority::Low)),
        (tied_b.id, None),
    ] {
        if let Some(priority) = priority {
            g.set_block_property(id, "priority", &serde_json::to_value(priority).unwrap())?;
        }
    }

    let default_query = TaskQuery::default();
    assert_eq!((default_query.status, default_query.priority, default_query.limit),
        (TaskStatusFilter::Open, TaskPriorityFilter::Any, TASK_PAGE_LIMIT_MAX));
    let mut query = TaskQuery { limit: 3, ..default_query.clone() };
    let first = g.query_tasks(&query)?;
    let tied_high = if tied_a.id.to_string() > tied_b.id.to_string() { tied_a.id } else { tied_b.id };
    let tied_low = if tied_high == tied_a.id { tied_b.id } else { tied_a.id };
    assert_eq!(first.items.iter().map(|item| item.id).collect::<Vec<_>>(), vec![legacy.id, journal_task.id, tied_high]);
    assert!(first.next_cursor.is_some());
    query.cursor = first.next_cursor.clone();
    let second = g.query_tasks(&query)?;
    assert_eq!(second.items.iter().map(|item| item.id).collect::<Vec<_>>(), vec![tied_low, older.id]);
    assert_eq!(second.next_cursor, None);
    let all_open: Vec<_> = first.items.iter().chain(&second.items).collect();
    assert_eq!(all_open.len(), 5);

    let legacy_item = all_open.iter().find(|item| item.id == legacy.id).unwrap();
    assert_eq!((legacy_item.journal_date.as_deref(), legacy_item.effective_date.as_str(),
        legacy_item.basis, legacy_item.approximate, legacy_item.priority),
        (None, "2026-12-30", TaskDateBasis::BlockCreatedAt, true, Some(TaskPriority::Medium)));
    let journal_item = all_open.iter().find(|item| item.id == journal_task.id).unwrap();
    assert_eq!((journal_item.page_id, journal_item.journal_date.as_deref(),
        journal_item.effective_date.as_str(), journal_item.basis, journal_item.approximate),
        (journal.id, Some("2026-12-30"), "2026-12-30", TaskDateBasis::JournalDate, false));
    let tied_b_item = all_open.iter().find(|item| item.id == tied_b.id).unwrap();
    assert_eq!((tied_b_item.effective_date.as_str(), tied_b_item.basis, tied_b_item.approximate,
        tied_b_item.parent_id, tied_b_item.priority),
        ("2026-12-30", TaskDateBasis::TodoConversionDate, false, Some(parent.id), None));

    let by_priority = |priority, cursor| g.query_tasks(&TaskQuery {
        status: TaskStatusFilter::Open, priority, page: None, limit: 1, cursor,
    });
    let high = by_priority(TaskPriorityFilter::A, None)?;
    assert_eq!(high.items.iter().map(|item| item.id).collect::<Vec<_>>(), vec![older.id]);
    assert_eq!(high.next_cursor, None);
    let medium_first = by_priority(TaskPriorityFilter::B, None)?;
    assert_eq!(medium_first.items.iter().map(|item| item.id).collect::<Vec<_>>(), vec![legacy.id]);
    let medium_second = by_priority(TaskPriorityFilter::B, medium_first.next_cursor)?;
    assert_eq!(medium_second.items.iter().map(|item| item.id).collect::<Vec<_>>(), vec![journal_task.id]);
    assert_eq!(medium_second.next_cursor, None);
    assert_eq!(by_priority(TaskPriorityFilter::C, None)?.items.iter().map(|item| item.id).collect::<Vec<_>>(), vec![tied_a.id]);
    assert_eq!(by_priority(TaskPriorityFilter::Unset, None)?.items.iter().map(|item| item.id).collect::<Vec<_>>(), vec![tied_b.id]);
    let completed = g.query_tasks(&TaskQuery { status: TaskStatusFilter::Completed, ..default_query.clone() })?;
    assert_eq!(completed.items.iter().map(|item| item.id).collect::<Vec<_>>(), vec![done.id]);
    let all_statuses = g.query_tasks(&TaskQuery { status: TaskStatusFilter::All, ..default_query.clone() })?;
    assert_eq!(all_statuses.items.len(), 7);
    assert_eq!(all_statuses.items[0].id, done.id);
    let journal_only = g.query_tasks(&TaskQuery { page: Some(journal.id), ..default_query.clone() })?;
    assert_eq!(journal_only.items.iter().map(|item| item.id).collect::<Vec<_>>(), vec![journal_task.id]);
    assert_eq!(g.query_tasks(&TaskQuery { limit: 0, ..default_query.clone() })?.items.len(), 0);

    let valid_id = tied_a.id.to_string();
    for bad in [
        String::new(), format!("2026-12-30|500|{valid_id}|extra"),
        format!("2026-02-30|500|{valid_id}"), format!("2026-12-30|+500|{valid_id}"),
        format!("2026-12-30|500|{}", valid_id.to_uppercase()), "2026-12-30|500|not-a-uuid".into(),
    ] {
        assert!(matches!(
            g.query_tasks(&TaskQuery { cursor: Some(bad), ..default_query.clone() }),
            Err(Error::Invalid(_))
        ));
    }
    Ok(())
}

#[test]
fn task_pagination_is_bounded_stable_and_uses_existing_task_index() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let page = g.create_page("Paging")?;
    let mut expected = Vec::new();
    for n in 0..205 {
        let block = g.create_block(page.id, None, &format!("task {n}"))?;
        g.set_task_status(block.id, Some(TaskStatus::Todo))?;
        expected.push(block.id);
    }
    expected.sort_unstable(); // Within a page, order is block UUID, not outline position.
    let first = g.tasks(TaskFilter::Active, None, usize::MAX, 0)?;
    let second = g.tasks(TaskFilter::Active, None, 100, 100)?;
    let last = g.tasks(TaskFilter::Active, None, 100, 200)?;
    assert_eq!((first.len(), second.len(), last.len()), (100, 100, 5));
    assert_eq!(g.tasks(TaskFilter::Active, None, 100, 0)?, first);
    let actual: Vec<_> = first.iter().chain(&second).chain(&last).map(|hit| hit.id).collect();
    assert_eq!(actual, expected);
    assert_eq!(g.tasks(TaskFilter::Todo, Some(page.id), 7, 99)?.iter().map(|hit| hit.id).collect::<Vec<_>>(), expected[99..106]);
    assert!(g.tasks(TaskFilter::Active, None, 0, 0)?.is_empty());
    assert!(g.tasks(TaskFilter::Active, None, 100, 205)?.is_empty());
    assert!(g.tasks(TaskFilter::Active, None, 100, i64::MAX as usize)?.is_empty());
    if usize::BITS > 63 {
        assert!(matches!(g.tasks(TaskFilter::Active, None, 100, usize::MAX), Err(Error::Invalid(_))));
    }
    let mut stmt = g.conn.prepare(&format!("EXPLAIN QUERY PLAN {TASKS_SQL}"))?;
    let plan = stmt.query_map(params!["todo", "doing", Option::<String>::None, 100, 0], |r| r.get::<_, String>(3))?
        .collect::<std::result::Result<Vec<_>, _>>()?;
    assert!(plan.iter().any(|line| line.contains("blocks_tasks")), "{plan:?}");
    Ok(())
}

#[test]
fn native_paths_with_spaces_and_unicode_preserve_graph_data() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let parent = dir.path().join("Graph notes سلام");
    std::fs::create_dir(&parent)?;
    let path = parent.join("Café notes.sqlite3");
    let mut graph = Graph::create(&path)?;
    let page = graph.create_page("Path test")?;
    let block = graph.create_block(page.id, None, "سلام persisted")?;
    assert!(Graph::create(&path).is_err());
    drop(graph);
    let graph = Graph::open(&path)?;
    assert_eq!(graph.children(page.id, None)?, vec![block]);
    assert_eq!(graph.search("persisted")?.len(), 1);
    assert_eq!(graph.conn.query_row("PRAGMA integrity_check", [], |r| r.get::<_, String>(0))?, "ok");
    assert!(!graph.conn.prepare("PRAGMA foreign_key_check")?.exists([])?);
    Ok(())
}

#[test]
fn closed_graph_backup_and_separate_restore_preserve_text_identity_and_constraints() -> Result<()> {
    use std::{fs::{self, OpenOptions}, io};
    let dir = tempfile::tempdir()?;
    let source = dir.path().join("graph سلام.sqlite3");
    let backup = dir.path().join("backup.sqlite3");
    let restored = dir.path().join("restored.sqlite3");
    let mut graph = Graph::create(&source)?;
    let id = graph.id()?;
    let page = graph.create_page("Notes")?;
    let block = graph.create_block(page.id, None, "سلام ZWNJ\u{200c} 😀")?;
    // A live main-file copy cannot be trusted: committed WAL frames may be absent.
    assert!(source.with_extension("sqlite3-wal").exists());
    drop(graph);

    fn copy_new(from: &Path, to: &Path) -> io::Result<()> {
        let mut input = fs::File::open(from)?;
        let mut output = OpenOptions::new().write(true).create_new(true).open(to)?;
        io::copy(&mut input, &mut output)?;
        output.sync_all()
    }
    copy_new(&source, &backup)?; // Only after all graph connections exit.
    assert!(copy_new(&source, &backup).is_err()); // No silent overwrite.
    let mut reopened = Graph::open(&source)?;
    reopened.create_block(page.id, None, "later edit")?;
    drop(reopened);
    copy_new(&backup, &restored)?;
    let restored_graph = Graph::open(&restored)?;
    assert_eq!(restored_graph.id()?, id);
    assert_eq!(restored_graph.children(page.id, None)?, vec![block]);
    assert_eq!(restored_graph.conn.query_row("PRAGMA integrity_check", [], |r| r.get::<_, String>(0))?, "ok");
    assert!(!restored_graph.conn.prepare("PRAGMA foreign_key_check")?.exists([])?);
    Ok(())
}

#[test]
fn inline_bindings_reopen_and_legacy_mutations_are_transactional() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("links.sqlite3");
    let mut g = Graph::create(&path)?;
    let source = g.create_page("Source")?;
    let target = g.create_page("Target")?;
    let b = g.create_block(source.id, None, "[[Target]] [[Missing]]")?;
    g.add_reference(b.id, target.id)?;
    g.rename_page(target.id, "New title")?;
    assert_eq!(g.page_blocks(source.id)?[0].content, "[[New title]] [[Missing]]");
    assert_eq!(g.inline_references(source.id)?.iter().find(|r| r.label == "New title").unwrap().target_page_id, Some(target.id));
    drop(g);
    let mut g = Graph::open(&path)?;
    assert_eq!(g.incoming_links(target.id)?.len(), 1);
    assert_eq!(g.inline_references(source.id)?.iter().find(|r| r.label == "New title").unwrap().target_page_id, Some(target.id));
    g.conn.execute_batch("CREATE TRIGGER fail_resolve BEFORE UPDATE ON inline_references BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    assert!(g.create_page("Missing").is_err());
    assert!(!g.pages()?.iter().any(|p| p.title == "Missing"));
    g.conn.execute_batch("DROP TRIGGER fail_resolve;")?;
    g.update_block(b.id, "plain")?;
    assert!(g.inline_references(source.id)?.is_empty());
    assert_eq!(g.incoming_links(target.id)?.len(), 1); // explicit edge is independent
    Ok(())
}

#[test]
fn graph_roundtrip_and_independence() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("graph.sqlite3");
    assert!(Graph::open(&path).is_err());
    let mut g = Graph::create(&path)?;
    assert!(Graph::create(&path).is_err());
    let p = g.create_page(" Notes ")?;
    let b = g.create_block(p.id, None, "persisted")?;
    g.set_page_property(p.id, "color", &serde_json::json!("blue"))?;
    drop(g);
    let reopened = Graph::open(&path)?;
    assert_eq!(reopened.pages()?, vec![p.clone()]);
    assert_eq!(reopened.children(p.id, None)?, vec![b]);
    assert_eq!(reopened.search("persisted")?.len(), 1);
    let other = Graph::create(dir.path().join("other.sqlite3"))?;
    assert!(other.pages()?.is_empty());
    Ok(())
}

#[test]
fn nesting_reordering_and_subtree_deletion() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let p = g.create_page("Outline")?;
    let a = g.create_block(p.id, None, "a")?;
    let b = g.create_block(p.id, None, "b")?;
    let c = g.create_block(p.id, None, "c")?;
    let child = g.create_block(p.id, Some(a.id), "child")?;
    let grandchild = g.create_block(p.id, Some(child.id), "grandchild")?;
    g.move_block(c.id, None, 0)?;
    assert_eq!(g.children(p.id, None)?.iter().map(|b| b.id).collect::<Vec<_>>(), vec![c.id, a.id, b.id]);
    g.move_block(child.id, Some(b.id), 0)?;
    assert!(g.children(p.id, Some(a.id))?.is_empty());
    assert_eq!(g.children(p.id, Some(child.id))?[0].id, grandchild.id);
    g.move_block(c.id, Some(b.id), 0)?;
    assert_eq!(g.children(p.id, Some(b.id))?.iter().map(|b| b.id).collect::<Vec<_>>(), vec![c.id, child.id]);
    g.update_block(child.id, "updated")?;
    assert_eq!(g.search("updated")?[0].id, child.id);
    g.set_block_property(child.id, "priority", &serde_json::json!(1))?;
    g.add_reference(grandchild.id, p.id)?;
    g.delete_block(b.id)?;
    assert!(g.search("updated")?.is_empty());
    assert!(g.backlinks(p.id)?.is_empty());
    assert_eq!(g.children(p.id, None)?.len(), 1);
    Ok(())
}

#[test]
fn invalid_moves_are_atomic() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let p = g.create_page("One")?;
    let q = g.create_page("Two")?;
    let a = g.create_block(p.id, None, "a")?;
    let b = g.create_block(p.id, Some(a.id), "b")?;
    let foreign = g.create_block(q.id, None, "foreign")?;
    let before = g.children(p.id, None)?;
    assert!(g.move_block(a.id, Some(b.id), 0).is_err());
    assert!(g.move_block(a.id, Some(a.id), 0).is_err());
    assert!(g.move_block(a.id, Some(foreign.id), 0).is_err());
    assert!(g.move_block(a.id, None, 99).is_err());
    assert!(g.move_block(a.id, Some(Uuid::new_v4()), 0).is_err());
    assert_eq!(g.children(p.id, None)?, before);
    assert_eq!(g.children(p.id, Some(a.id))?[0].id, b.id);
    assert!(g.create_block(p.id, Some(foreign.id), "bad").is_err());
    assert!(g.create_block(Uuid::new_v4(), None, "bad").is_err());
    Ok(())
}

#[test]
fn renaming_references_journals_properties_and_tasks() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let p = g.create_page("Target")?;
    let q = g.create_page("Source")?;
    let b = g.create_block(q.id, None, "سلام دنیا")?;
    g.add_reference(b.id, p.id)?;
    g.add_reference(b.id, p.id)?;
    g.rename_page(p.id, "Renamed")?;
    assert_eq!(g.backlinks(p.id)?, vec![b.id]);
    assert!(g.search("Target")?.is_empty());
    assert_eq!(g.search("Renamed")?[0].id, p.id);
    assert_eq!(g.search("سلام")?[0].id, b.id);
    assert!(g.create_page(" renamed ").is_err());
    assert!(g.create_page("   ").is_err());
    let accent = g.create_page("Café")?;
    assert!(g.create_page("Cafe\u{301}").is_err());
    assert!(g.rename_page(accent.id, "Source").is_err());
    g.set_task_status(b.id, Some(TaskStatus::Doing))?;
    assert_eq!(g.children(q.id, None)?[0].task_status.as_deref(), Some("doing"));
    g.set_task_status(b.id, None)?;
    g.set_page_property(p.id, "tags", &serde_json::json!(["a", "b"]))?;
    g.set_page_property(p.id, "tags", &serde_json::json!(["new"]))?;
    let stored: String = g.conn.query_row("SELECT value_json FROM page_properties WHERE page_id=?1", [p.id.to_string()], |r| r.get(0))?;
    assert_eq!(stored, "[\"new\"]");
    assert!(g.set_block_property(Uuid::new_v4(), "x", &serde_json::json!(1)).is_err());
    let journal = g.create_journal("2024-02-29")?;
    assert_eq!(journal, g.create_journal("2024-02-29")?);
    assert!(g.create_journal("2023-02-29").is_err());
    assert!(g.create_journal("2024-2-9").is_err());
    g.create_page("2025-01-01")?;
    assert!(g.create_journal("2025-01-01").is_err());
    g.remove_reference(b.id, p.id)?;
    assert!(g.backlinks(p.id)?.is_empty());
    g.add_reference(b.id, p.id)?;
    g.delete_page(p.id)?;
    assert!(g.backlinks(p.id)?.is_empty());
    Ok(())
}

#[test]
fn slash_path_creation_creates_ancestors_and_handles_legacy_paths() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let leaf = g.create_page("  GraphDesk / Android  / 2026  ")?;
    assert_eq!(leaf.title, "GraphDesk/Android/2026");
    assert_eq!(leaf.journal_date, None);
    let pages = g.pages()?;
    assert_eq!(pages.iter().map(|p| p.title.as_str()).collect::<Vec<_>>(),
        vec!["GraphDesk", "GraphDesk/Android", "GraphDesk/Android/2026"]);
    let parent = pages.iter().find(|p| p.title == "GraphDesk").unwrap();
    let mid = pages.iter().find(|p| p.title == "GraphDesk/Android").unwrap();
    assert_eq!(g.page_descendants(parent.id)?, vec![mid.clone(), leaf.clone()]);
    for duplicate in ["GraphDesk", "graphdesk", " graphdesk ", "GraphDesk/Android",
        "graphdesk/android", "GRAPHDesk/Android/2026"] {
        assert!(matches!(g.create_page(duplicate), Err(Error::Conflict(_))), "{duplicate}");
    }
    let desktop = g.create_page("GraphDesk/Desktop")?;
    assert_eq!(desktop.title, "GraphDesk/Desktop");
    let draft = g.create_page("GraphDesk/Android/Editor/Draft")?;
    assert_eq!(draft.title, "GraphDesk/Android/Editor/Draft");
    assert_eq!(g.pages()?.len(), 6);
    let before = g.pages()?;
    for invalid in ["", "   ", "/", "a//b", "/a", "a/", "a / /b", "a/[b]", "a/b]",
        "a/b\nc", "a/b\rc"] {
        assert!(matches!(g.create_page(invalid), Err(Error::Invalid(_))), "{invalid:?}");
    }
    assert_eq!(g.pages()?, before);
    // Legacy slash titles remain usable as ancestors without being overwritten.
    let legacy_id = Uuid::new_v4();
    g.conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Graph  /  Legacy','graph  /  legacy')",
        [legacy_id.to_string()])?;
    let legacy_child = g.create_page("Graph/Legacy/Child")?;
    assert_eq!(legacy_child.title, "Graph/Legacy/Child");
    let titles: Vec<_> = g.pages()?.into_iter().map(|p| p.title).collect();
    assert!(titles.contains(&"Graph  /  Legacy".into()));
    assert!(!titles.contains(&"Graph/Legacy".into()));
    assert!(titles.contains(&"Graph/Legacy/Child".into()));
    assert!(matches!(g.create_page("Graph/Legacy"), Err(Error::Conflict(_))));
    Ok(())
}

#[test]
fn page_descendants_are_strict_segment_prefix_matches_in_stable_order() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let parent = g.create_page("Parent")?;
    let child = g.create_page("Parent/Child")?;
    let grand = g.create_page("Parent/Child/Grand")?;
    let other = g.create_page("Parent/Other")?;
    let parental = g.create_page("Parental")?;
    let unrelated = g.create_page("Other/Child")?;
    let legacy_id = Uuid::new_v4();
    g.conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Parent / Legacy','parent / legacy')",
        [legacy_id.to_string()])?;
    let legacy = Page { id: legacy_id, title: "Parent / Legacy".into(), journal_date: None };
    assert_eq!(g.page_descendants(parent.id)?,
        vec![legacy, child.clone(), grand.clone(), other.clone()]);
    assert_eq!(g.page_descendants(grand.id)?, Vec::<Page>::new());
    assert_eq!(g.page_descendants(child.id)?, vec![grand]);
    assert!(!g.page_descendants(parent.id)?.iter().any(|p| p.id == parental.id || p.id == unrelated.id));
    assert!(matches!(g.page_descendants(Uuid::new_v4()), Err(Error::NotFound)));
    Ok(())
}

#[test]
fn subtree_rename_rewrites_parsed_inline_references_atomically_and_persists() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("rename.sqlite3");
    let mut g = Graph::create(&path)?;
    let root = g.create_page("graphdesk")?;
    let android = g.create_page("graphdesk/android")?;
    let editor = g.create_page("graphdesk/android/editor")?;
    let desktop = g.create_page("graphdesk/desktop")?;
    let sibling = g.create_page("graphdeskpro")?;
    let other = g.create_page("Other")?;
    let journal = g.create_journal("2024-02-29")?;
    let source = g.create_block(other.id, None,
        "plain GraphDesk [graphdesk] [[graphdesk]] [[ GraphDesk/Android ]] [[graphdesk/android/editor]] [[Other]] [[bad\ngraphdesk]] [[Missing]]")?;
    let journal_block = g.create_block(journal.id, None, "[[graphdesk/desktop]] and [[GRAPHDesk]]")?;
    let plain = g.create_block(other.id, None, "no links here")?;
    let explicit = g.create_block(editor.id, None, "[[graphdesk]]")?;
    g.add_reference(explicit.id, root.id)?;
    let plain_revision = g.text_revisions(other.id)?[&plain.id];
    let source_revision = g.text_revisions(other.id)?[&source.id];
    g.rename_page(root.id, " project / Core ")?;
    assert_eq!(g.page_by_id(root.id)?.unwrap().title, "project/Core");
    assert_eq!(g.page_by_id(android.id)?.unwrap().title, "project/Core/android");
    assert_eq!(g.page_by_id(editor.id)?.unwrap().title, "project/Core/android/editor");
    assert_eq!(g.page_by_id(desktop.id)?.unwrap().title, "project/Core/desktop");
    assert_eq!(g.page_by_id(sibling.id)?.unwrap().title, "graphdeskpro");
    assert_eq!(g.page_by_id(other.id)?.unwrap().title, "Other");
    let kept_journal = g.lookup_journal("2024-02-29")?.unwrap();
    assert_eq!(kept_journal.id, journal.id);
    assert_eq!(kept_journal.title, journal.title);
    assert_eq!(g.page_blocks(other.id)?.iter().find(|b| b.id == source.id).unwrap().content,
        "plain GraphDesk [graphdesk] [[project/Core]] [[project/Core/android]] [[project/Core/android/editor]] [[Other]] [[bad\ngraphdesk]] [[Missing]]");
    assert_eq!(g.page_blocks(journal.id)?[0].content,
        "[[project/Core/desktop]] and [[project/Core]]");
    assert_eq!(g.page_blocks(other.id)?.iter().find(|b| b.id == plain.id).unwrap().content, "no links here");
    let revisions = g.text_revisions(other.id)?;
    assert_eq!(revisions[&plain.id], plain_revision);
    assert_eq!(revisions[&source.id], source_revision + 1);
    let refs = g.inline_references(other.id)?;
    assert_eq!(refs.iter().find(|r| r.target_page_id == Some(root.id)).unwrap().label, "project/Core");
    assert_eq!(refs.iter().find(|r| r.target_page_id == Some(android.id)).unwrap().label, "project/Core/android");
    assert_eq!(refs.iter().find(|r| r.target_page_id == Some(editor.id)).unwrap().label, "project/Core/android/editor");
    assert_eq!(refs.iter().find(|r| r.target_page_id == Some(other.id)).unwrap().label, "Other");
    assert_eq!(g.backlinks(root.id)?, vec![explicit.id]);
    assert!(g.incoming_links(root.id)?.iter().any(|b| b.id == source.id));
    assert!(g.incoming_links(root.id)?.iter().any(|b| b.id == journal_block.id));
    assert!(g.inline_references(journal.id)?.iter().any(|r| r.target_page_id == Some(desktop.id)));
    // FTS/Persian indexes follow page title and rewritten block content.
    assert!(g.search("graphdesk")?.iter().all(|hit| hit.kind != "page"));
    assert!(g.search("Core")?.iter().any(|hit| hit.kind == "page" && hit.id == root.id));
    assert!(g.search("project")?.iter().any(|hit| hit.kind == "page" && hit.id == root.id));
    assert!(g.search("project/Core")?.iter().any(|hit| hit.kind == "block" && hit.id == source.id));
    // Repeating the same rename is an idempotent no-op.
    let changes = g.conn.total_changes();
    g.rename_page(root.id, "project/Core")?;
    assert_eq!(g.conn.total_changes(), changes);
    drop(g);
    let reopened = Graph::open(&path)?;
    assert_eq!(reopened.page_by_id(root.id)?.unwrap().title, "project/Core");
    assert_eq!(reopened.page_blocks(other.id)?.iter().find(|b| b.id == source.id).unwrap().content,
        "plain GraphDesk [graphdesk] [[project/Core]] [[project/Core/android]] [[project/Core/android/editor]] [[Other]] [[bad\ngraphdesk]] [[Missing]]");
    assert_eq!(reopened.inline_references(other.id)?.iter()
        .find(|r| r.target_page_id == Some(android.id)).unwrap().label, "project/Core/android");
    let reopened_journal = reopened.lookup_journal("2024-02-29")?.unwrap();
    assert_eq!(reopened_journal, kept_journal);
    Ok(())
}

#[test]
fn rename_preflights_collisions_invalid_names_reserved_journal_and_rolls_back() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let root = g.create_page("graphdesk")?;
    let child = g.create_page("graphdesk/android")?;
    let project = g.create_page("project")?;
    let other = g.create_page("other")?;
    let journal = g.create_journal("2024-02-29")?;
    let journal2 = g.create_journal("2024-03-01")?;
    let block = g.create_block(other.id, None, "[[graphdesk]] [[graphdesk/android]]")?;
    let before_pages = g.pages()?;
    let before_blocks = g.page_blocks(other.id)?;
    let before_refs = g.inline_references(other.id)?;
    assert!(matches!(g.rename_page(root.id, "Project"), Err(Error::Conflict(_))));
    assert!(matches!(g.rename_page(root.id, "Other"), Err(Error::Conflict(_))));
    assert!(matches!(g.rename_page(other.id, "2024-02-29"), Err(Error::Conflict(_))));
    assert!(matches!(g.rename_page(journal.id, "2024-03-01"), Err(Error::Conflict(_))));
    for invalid in ["", "   ", "/", "a//b", "/a", "a/", "a/[b]", "a/b]", "a\nb"] {
        assert!(matches!(g.rename_page(root.id, invalid), Err(Error::Invalid(_))), "{invalid:?}");
    }
    assert_eq!(g.pages()?, before_pages);
    assert_eq!(g.page_blocks(other.id)?, before_blocks);
    assert_eq!(g.inline_references(other.id)?, before_refs);
    // Normalized path collision with a legacy spaced slash title is rejected.
    let legacy_id = Uuid::new_v4();
    g.conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Project / Android','project / android')",
        [legacy_id.to_string()])?;
    assert!(matches!(g.rename_page(root.id, "Project"), Err(Error::Conflict(_))));
    g.conn.execute("DELETE FROM pages WHERE id=?1", [legacy_id.to_string()])?;
    // A failure during reference rewriting rolls back titles, keys, blocks and indexes.
    g.conn.execute_batch(
        "CREATE TRIGGER fail_rename_rewrite BEFORE UPDATE OF content ON blocks BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    assert!(g.rename_page(root.id, "Project").is_err());
    assert_eq!(g.pages()?, before_pages);
    assert_eq!(g.page_blocks(other.id)?, before_blocks);
    assert_eq!(g.inline_references(other.id)?, before_refs);
    assert_eq!(g.search("graphdesk")?.iter().filter(|hit| hit.kind == "page").count(), 2);
    g.conn.execute_batch("DROP TRIGGER fail_rename_rewrite;")?;
    g.rename_page(root.id, "RenamedRoot")?;
    assert_eq!(g.page_by_id(root.id)?.unwrap().title, "RenamedRoot");
    assert_eq!(g.page_by_id(child.id)?.unwrap().title, "RenamedRoot/android");
    assert_eq!(g.page_by_id(project.id)?.unwrap().title, "project");
    assert_eq!(g.page_blocks(other.id)?[0].content, "[[RenamedRoot]] [[RenamedRoot/android]]");
    assert_eq!(g.inline_references(other.id)?.iter()
        .find(|r| r.target_page_id == Some(root.id)).unwrap().label, "RenamedRoot");
    let final_journal = g.lookup_journal("2024-02-29")?.unwrap();
    assert_eq!(final_journal.id, journal.id);
    assert_eq!(g.lookup_journal("2024-03-01")?.unwrap().id, journal2.id);
    Ok(())
}

#[test]
fn sqlite_enforces_invariants_even_without_domain_api() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let p = g.create_page("One")?;
    let q = g.create_page("Two")?;
    let a = g.create_block(p.id, None, "a")?;
    let b = g.create_block(p.id, Some(a.id), "b")?;
    assert!(g.conn.execute("UPDATE blocks SET parent_id=?2 WHERE id=?1", params![a.id.to_string(), b.id.to_string()]).is_err());
    assert!(g.conn.execute("UPDATE blocks SET page_id=?2 WHERE id=?1", params![a.id.to_string(), q.id.to_string()]).is_err());
    assert!(g.conn.execute("UPDATE blocks SET task_status='bogus' WHERE id=?1", [b.id.to_string()]).is_err());
    let x = Uuid::new_v4().to_string();
    let y = Uuid::new_v4().to_string();
    assert!(g.conn.execute("INSERT INTO blocks(id,page_id,parent_id,position) VALUES (?1,?3,?2,0),(?2,?3,?1,0)",
        params![x, y, p.id.to_string()]).is_err());
    assert!(g.conn.execute("INSERT INTO blocks(id,page_id,position) VALUES (?1,?2,0)", params![Uuid::new_v4().to_string(), p.id.to_string()]).is_err());
    assert!(g.conn.execute("INSERT INTO journals(page_id,date) VALUES (?1,'2023-02-29')", [q.id.to_string()]).is_err());
    let bad_fk: i64 = g.conn.query_row("SELECT count(*) FROM pragma_foreign_key_check", [], |r| r.get(0))?;
    assert_eq!(bad_fk, 0);
    Ok(())
}

#[test]
fn migrations_upgrade_preserve_data_and_rerun() -> Result<()> {
    let mut conn = Connection::open_in_memory()?;
    conn.execute_batch("PRAGMA foreign_keys=ON;")?;
    conn.execute_batch("CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,applied_at INTEGER NOT NULL DEFAULT(unixepoch())) STRICT;")?;
    let (name, source) = migrations::MIGRATIONS[0];
    conn.execute_batch(source)?;
    conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(1,?1,?2)", params![name, source])?;
    let id = Uuid::new_v4().to_string();
    conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Existing','existing')", [&id])?;
    let block = Uuid::new_v4().to_string();
    conn.execute("INSERT INTO blocks(id,page_id,position,content) VALUES(?1,?2,0,'[[Existing]] [[Missing]]')", params![block, id])?;
    migrations::migrate(&mut conn)?;
    migrations::migrate(&mut conn)?;
    assert_eq!(conn.query_row("SELECT count(*) FROM schema_migrations", [], |r| r.get::<_, i64>(0))?, migrations::MIGRATIONS.len() as i64);
    assert_eq!(conn.query_row("SELECT id FROM pages", [], |r| r.get::<_, String>(0))?, id);
    assert_eq!(conn.query_row("SELECT count(*) FROM pages_fts WHERE pages_fts MATCH 'Existing'", [], |r| r.get::<_, i64>(0))?, 1);
    assert_eq!(conn.query_row("SELECT count(*) FROM inline_references", [], |r| r.get::<_, i64>(0))?, 2);
    assert_eq!(conn.query_row("SELECT target_page_id FROM inline_references WHERE title_key='existing'", [], |r| r.get::<_, String>(0))?, id);
    Ok(())
}

#[test]
fn todo_conversion_date_migration_preserves_legacy_blocks_as_null() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("schema15.db");
    let old = Connection::open(&path)?;
    old.execute_batch("PRAGMA foreign_keys=ON; PRAGMA recursive_triggers=ON;
        CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,applied_at INTEGER NOT NULL DEFAULT(unixepoch())) STRICT;")?;
    search::register(&old)?;
    let id = Uuid::new_v4();
    for (index, (name, source)) in migrations::MIGRATIONS.iter().take(15).enumerate() {
        old.execute_batch(source)?;
        if *name == "reliability" { old.execute("INSERT INTO graph_identity VALUES(1,?1)", [id.to_string()])?; }
        old.execute("INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)",
            params![index as i64 + 1, name, source.replace("\r\n", "\n")])?;
    }
    let page = Uuid::new_v4();
    let block = Uuid::new_v4();
    old.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Legacy','legacy')", [page.to_string()])?;
    old.execute("INSERT INTO blocks(id,page_id,position,content,task_status,created_at,updated_at) VALUES(?1,?2,0,'Legacy todo','todo',11,22)",
        params![block.to_string(), page.to_string()])?;
    drop(old);
    assert!(Graph::inspect_identity(&path, true).is_err());
    let g = Graph::open(&path)?;
    assert_eq!(g.id()?, id);
    assert_eq!(Graph::inspect_identity(&path, true)?, id);
    let legacy: (String, String, Option<String>, i64, i64) = g.conn.query_row(
        "SELECT content,task_status,todo_conversion_date,created_at,updated_at FROM blocks WHERE id=?1",
        [block.to_string()],
        |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?, r.get(3)?, r.get(4)?)))?;
    assert_eq!(legacy, ("Legacy todo".into(), "todo".into(), None, 11, 22));
    let (column_type, notnull, default_value): (String, i64, Option<String>) = g.conn.query_row(
        "SELECT type,\"notnull\",dflt_value FROM pragma_table_info('blocks') WHERE name='todo_conversion_date'",
        [], |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)))?;
    assert_eq!((column_type.as_str(), notnull, default_value), ("TEXT", 0, None));
    assert_eq!(g.conn.query_row("SELECT count(*) FROM schema_migrations", [], |r| r.get::<_, i64>(0))?, migrations::MIGRATIONS.len() as i64);
    drop(g);
    let reopened = Graph::open(&path)?;
    assert_eq!(reopened.page_blocks(page)?[0].id, block);
    Ok(())
}

#[test]
fn migrations_reject_future_modified_gapped_and_unknown_databases() -> Result<()> {
    let mut g = Graph::in_memory()?;
    g.conn.execute("UPDATE schema_migrations SET source=replace(source,char(10),char(13)||char(10))", [])?;
    migrations::migrate(&mut g.conn)?;
    g.conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(99,'future','future')", [])?;
    assert!(matches!(migrations::migrate(&mut g.conn), Err(Error::Migration(_))));
    g.conn.execute("DELETE FROM schema_migrations WHERE version=99", [])?;
    g.conn.execute("UPDATE schema_migrations SET source='changed' WHERE version=1", [])?;
    assert!(migrations::migrate(&mut g.conn).is_err());
    let mut g = Graph::in_memory()?;
    g.conn.execute("DELETE FROM schema_migrations WHERE version=1", [])?;
    assert!(migrations::migrate(&mut g.conn).is_err());
    let mut unknown = Connection::open_in_memory()?;
    unknown.execute_batch("CREATE TABLE unrelated(id INTEGER);")?;
    assert!(migrations::migrate(&mut unknown).is_err());
    assert_eq!(unknown.query_row("SELECT count(*) FROM sqlite_master WHERE name='schema_migrations'", [], |r| r.get::<_, i64>(0))?, 0);
    Ok(())
}

#[test]
fn legacy_desktop_history_is_identified_without_modifying_graph_file() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("desktop-v11.db");
    let conn = Connection::open(&path)?;
    search::register(&conn)?;
    conn.execute_batch("PRAGMA journal_mode=WAL;
        CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,applied_at INTEGER NOT NULL DEFAULT(unixepoch())) STRICT;")?;
    for (i, (name, sql)) in migrations::MIGRATIONS.iter().take(10).enumerate() {
        conn.execute_batch(sql)?;
        conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)", params![i as i64 + 1, name, sql])?;
    }
    let id = Uuid::new_v4();
    conn.execute("INSERT INTO graph_identity VALUES(1,?1)", [id.to_string()])?;
    let desktop_sql = include_str!("../migrations/012_substring_search.sql");
    conn.execute_batch(desktop_sql)?;
    conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(11,'substring_search',?1)", [desktop_sql])?;
    conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Legacy desktop','legacy desktop')", [Uuid::new_v4().to_string()])?;
    drop(conn);
    let before = std::fs::read(&path)?;
    assert!(matches!(Graph::inspect_identity(&path, true), Err(Error::LegacyDesktopSchema)));
    assert!(matches!(Graph::open_expected(&path, id, true), Err(Error::LegacyDesktopSchema)));
    assert!(matches!(Graph::open(&path), Err(Error::LegacyDesktopSchema)));
    assert_eq!(std::fs::read(&path)?, before);
    // Even a read-only SQLite handle can create WAL-mode coordination sidecars.
    // No WAL frame may be written for a rejected file.
    let wal = path.with_extension("db-wal");
    if wal.exists() { assert_eq!(std::fs::metadata(wal)?.len(), 0); }
    Ok(())
}

#[test]
fn substring_backfill_failure_leaves_android_v11_schema_and_data_unchanged() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("v11.db");
    let conn = Connection::open(&path)?;
    search::register(&conn)?;
    conn.execute_batch("CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,applied_at INTEGER NOT NULL DEFAULT(unixepoch())) STRICT;")?;
    for (i, (name, sql)) in migrations::MIGRATIONS.iter().take(11).enumerate() {
        conn.execute_batch(sql)?;
        conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)", params![i as i64 + 1, name, sql])?;
    }
    let id = Uuid::new_v4();
    conn.execute("INSERT INTO graph_identity VALUES(1,?1)", [id.to_string()])?;
    let page = Uuid::new_v4().to_string();
    conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Development','development')", [&page])?;
    // Fail after creating the virtual tables, backfilling, and creating one trigger.
    conn.execute_batch("CREATE TRIGGER pages_trigram_delete AFTER DELETE ON pages BEGIN SELECT 1; END;")?;
    drop(conn);
    let original = std::fs::read(&path)?;
    assert!(Graph::open_expected(&path, id, false).is_err());
    assert_eq!(std::fs::read(&path)?, original);
    assert_eq!(Graph::inspect_identity(&path, false)?, id);
    let conn = Connection::open(&path)?;
    assert_eq!(conn.query_row("SELECT MAX(version) FROM schema_migrations", [], |r| r.get::<_, i64>(0))?, 11);
    assert_eq!(conn.query_row("SELECT count(*) FROM sqlite_master WHERE name LIKE '%trigram%'", [], |r| r.get::<_, i64>(0))?, 1);
    conn.execute_batch("DROP TRIGGER pages_trigram_delete;")?;
    drop(conn);
    let upgraded = Graph::open_expected(&path, id, false)?;
    assert_eq!(upgraded.search_partial("velop", false)?[0].id.to_string(), page);
    assert_eq!(Graph::inspect_identity(&path, true)?, id);
    Ok(())
}

#[test]
fn migration_failure_rolls_back_schema_and_history() -> Result<()> {
    let mut conn = Connection::open_in_memory()?;
    conn.execute_batch("CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,applied_at INTEGER NOT NULL DEFAULT(unixepoch())) STRICT;")?;
    let (name, source) = migrations::MIGRATIONS[0];
    conn.execute_batch(source)?;
    conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(1,?1,?2)", params![name, source])?;
    conn.execute_batch("CREATE TABLE blocks_fts(conflict TEXT);")?;
    assert!(migrations::migrate(&mut conn).is_err());
    assert_eq!(conn.query_row("SELECT count(*) FROM schema_migrations", [], |r| r.get::<_, i64>(0))?, 1);
    assert_eq!(conn.query_row("SELECT count(*) FROM sqlite_master WHERE name='pages_fts'", [], |r| r.get::<_, i64>(0))?, 0);
    assert_eq!(conn.query_row("SELECT count(*) FROM sqlite_master WHERE name='blocks_fts'", [], |r| r.get::<_, i64>(0))?, 1);
    Ok(())
}

#[test]
fn randomized_reorders_match_a_vector_model() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let p = g.create_page("Ordering")?;
    let mut expected = Vec::new();
    for i in 0..12 { expected.push(g.create_block(p.id, None, &i.to_string())?.id); }
    let mut seed = 42_u64;
    for _ in 0..150 {
        seed = seed.wrapping_mul(6364136223846793005).wrapping_add(1);
        let from = (seed % expected.len() as u64) as usize;
        let to = ((seed >> 32) % expected.len() as u64) as usize;
        let id = expected.remove(from);
        expected.insert(to, id);
        g.move_block(id, None, to)?;
        let actual = g.children(p.id, None)?;
        assert_eq!(actual.iter().map(|b| b.id).collect::<Vec<_>>(), expected);
        assert_eq!(actual.iter().map(|b| b.position).collect::<Vec<_>>(), (0..12).collect::<Vec<_>>());
    }
    Ok(())
}
#[test]
fn persian_search_normalization_backfill_rebuild_and_rollback() -> Result<()> {
    assert_eq!(normalize_persian("ي ك ۰۱۲۳۴۵۶۷۸۹ ٠١٢٣٤٥٦٧٨٩ می\u{200c}روم e\u{301}"), "ی ک 0123456789 0123456789 می روم é");
    let mut conn = Connection::open_in_memory()?;
    conn.execute_batch("PRAGMA foreign_keys=ON; PRAGMA recursive_triggers=ON;
        CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,applied_at INTEGER NOT NULL DEFAULT(unixepoch())) STRICT;")?;
    for (i, (name, sql)) in migrations::MIGRATIONS.iter().take(4).enumerate() {
        conn.execute_batch(sql)?;
        conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)", params![i as i64+1, name, sql])?;
    }
    let id = Uuid::new_v4();
    let raw = "كتاب يكي ۱۲٣ می\u{200c}روم";
    conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,?2,?2)", params![id.to_string(), raw])?;
    conn.execute_batch("CREATE TABLE blocks_persian_fts(conflict TEXT)")?;
    assert!(migrations::migrate(&mut conn).is_err());
    assert_eq!(conn.query_row("SELECT count(*) FROM schema_migrations", [], |r| r.get::<_, i64>(0))?, 4);
    assert!(!conn.prepare("SELECT 1 FROM sqlite_schema WHERE name='pages_persian_fts'")?.exists([])?);
    conn.execute_batch("DROP TABLE blocks_persian_fts")?;
    migrations::migrate(&mut conn)?;
    let mut g = Graph { conn };
    assert_eq!(g.search_mode("کتاب یکی 123 می روم", true)?[0].text, raw);
    assert!(g.search("کتاب")?.is_empty());
    assert_eq!(g.search("كتاب")?.len(), 1);
    assert!(g.search_mode("میروم", true)?.is_empty());
    g.conn.execute_batch("DELETE FROM pages_persian_fts")?;
    assert!(g.search_mode("کتاب", true)?.is_empty());
    g.rebuild_persian_search()?;
    assert_eq!(g.search_mode("کتاب", true)?.len(), 1);
    g.rename_page(id, "تازه كاری")?;
    assert!(g.search_mode("کتاب", true)?.is_empty());
    assert_eq!(g.search_mode("کاری", true)?.len(), 1);
    g.delete_page(id)?;
    assert!(g.search_mode("کاری", true)?.is_empty());
    Ok(())
}

#[test]
fn ensure_page_path_materializes_legacy_parent_pages_without_overwriting_children() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let child_id = Uuid::new_v4();
    g.conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'graphdesk/android','graphdesk/android')",
        [child_id.to_string()])?;
    let child_before = g.page_by_id(child_id)?.unwrap();
    let child_block = g.create_block(child_id, None, "[[graphdesk]]")?;
    let pages_before = g.pages()?;
    let parent = g.ensure_page_path("  graphdesk  ")?;
    assert_eq!(parent.title, "graphdesk");
    assert_eq!(parent.journal_date, None);
    assert_ne!(parent.id, child_id);
    assert_eq!(g.pages()?.len(), pages_before.len() + 1);
    assert_eq!(g.page_by_id(child_id)?, Some(child_before.clone()));
    assert_eq!(g.page_blocks(child_id)?, vec![child_block.clone()]);
    assert_eq!(g.page_descendants(parent.id)?, vec![child_before]);
    assert_eq!(g.incoming_links(parent.id)?[0].id, child_block.id);
    // The materialized parent is a real, independently editable page.
    let parent_block = g.create_block(parent.id, None, "independent parent")?;
    assert_eq!(g.page_blocks(parent.id)?, vec![parent_block]);
    // Repeated complete-path calls perform no writes, even on a read-only connection state.
    let changes = g.conn.total_changes();
    g.conn.execute_batch("PRAGMA query_only=ON")?;
    assert_eq!(g.ensure_page_path("GraphDesk")?, parent);
    assert_eq!(g.conn.total_changes(), changes);
    g.conn.execute_batch("PRAGMA query_only=OFF")?;
    assert_eq!(g.pages()?.len(), pages_before.len() + 1);
    Ok(())
}

#[test]
fn ensure_page_path_handles_multilevel_legacy_paths_collisions_and_graph_isolation() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let leaf_id = Uuid::new_v4();
    g.conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Work/Projects/Alpha','work/projects/alpha')",
        [leaf_id.to_string()])?;
    let leaf = g.page_by_id(leaf_id)?.unwrap();
    let target = g.ensure_page_path(" Work / Projects ")?;
    assert_eq!(target.title, "Work/Projects");
    assert_ne!(target.id, leaf_id);
    let titles: Vec<_> = g.pages()?.into_iter().map(|page| page.title).collect();
    assert_eq!(titles, vec!["Work", "Work/Projects", "Work/Projects/Alpha"]
        .into_iter().map(String::from).collect::<Vec<_>>());
    assert_eq!(g.page_by_id(leaf_id)?, Some(leaf.clone()));
    assert_eq!(g.page_descendants(target.id)?, vec![leaf]);
    let changes = g.conn.total_changes();
    g.conn.execute_batch("PRAGMA query_only=ON")?;
    assert_eq!(g.ensure_page_path("work/projects")?, target);
    g.conn.execute_batch("PRAGMA query_only=OFF")?;
    assert_eq!(g.conn.total_changes(), changes);

    // Normalized/existing titles are returned unchanged without duplicating rows.
    let existing_parent = g.create_page("Existing")?;
    let existing_child = g.create_page("Existing/Child")?;
    let changes = g.conn.total_changes();
    assert_eq!(g.ensure_page_path(" existing / child ")?, existing_child);
    assert_eq!(g.ensure_page_path("Existing")?, existing_parent);
    assert_eq!(g.conn.total_changes(), changes);

    // A legacy spaced slash page is matched by normalized path, not duplicated.
    let legacy_id = Uuid::new_v4();
    g.conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Graph  /  Legacy','graph  /  legacy')",
        [legacy_id.to_string()])?;
    let legacy = g.page_by_id(legacy_id)?.unwrap();
    let ensured_legacy = g.ensure_page_path("Graph/Legacy")?;
    assert_eq!(ensured_legacy, legacy);
    let titles: Vec<_> = g.pages()?.into_iter().map(|page| page.title).collect();
    assert!(titles.contains(&"Graph  /  Legacy".into()));
    assert!(!titles.contains(&"Graph/Legacy".into()));
    assert_eq!(g.ensure_page_path("Graph/Legacy")?, legacy);

    // Separate graphs never share materialized ancestors.
    let mut other = Graph::in_memory()?;
    let other_child_id = Uuid::new_v4();
    other.conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'Graph  /  Legacy/Child','graph  /  legacy/child')",
        [other_child_id.to_string()])?;
    assert_eq!(other.pages()?.len(), 1);
    let other_parent = other.ensure_page_path("Graph/Legacy")?;
    assert_eq!(other_parent.title, "Graph/Legacy");
    let other_titles: Vec<_> = other.pages()?.into_iter().map(|page| page.title).collect();
    assert_eq!(other_titles.len(), 3);
    assert!(other_titles.contains(&"Graph".to_string()));
    assert!(other_titles.contains(&"Graph/Legacy".to_string()));
    assert!(other_titles.contains(&"Graph  /  Legacy/Child".to_string()));
    assert_eq!(g.ensure_page_path("Graph/Legacy")?, legacy);
    Ok(())
}

#[test]
fn ensure_page_path_is_atomic_invalid_safe_and_lists_descendants() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let before = g.pages()?;
    for invalid in ["", "   ", "/", "a//b", "/a", "a/", "a / /b", "a/[b]", "a/b]",
        "a/b\nc", "a/b\rc"] {
        assert!(matches!(g.ensure_page_path(invalid), Err(Error::Invalid(_))), "{invalid:?}");
    }
    assert_eq!(g.pages()?, before);
    g.conn.execute_batch(
        "CREATE TRIGGER fail_middle_path BEFORE INSERT ON pages WHEN NEW.title='Atomic/Middle' BEGIN SELECT RAISE(ABORT,'injected'); END;")?;
    assert!(g.ensure_page_path("Atomic/Middle/Leaf").is_err());
    assert_eq!(g.pages()?, before);
    g.conn.execute_batch("DROP TRIGGER fail_middle_path;")?;
    let leaf = g.ensure_page_path("Atomic/Middle/Leaf")?;
    assert_eq!(leaf.title, "Atomic/Middle/Leaf");
    let titles: Vec<_> = g.pages()?.into_iter().map(|page| page.title).collect();
    assert_eq!(titles, vec!["Atomic", "Atomic/Middle", "Atomic/Middle/Leaf"]);
    let parent = g.pages()?.into_iter().find(|page| page.title == "Atomic").unwrap();
    assert_eq!(g.page_descendants(parent.id)?.iter().map(|page| page.title.as_str()).collect::<Vec<_>>(),
        vec!["Atomic/Middle", "Atomic/Middle/Leaf"]);
    Ok(())
}

#[test]
fn journal_date_reference_labels_resolve_to_journal_identity_and_guard_ordinary_pages() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let source = g.create_page("Source")?;
    let journal = g.create_journal("2026-12-27")?;
    g.rename_page(journal.id, "Sunday notes")?;

    let block = g.create_block(source.id, None,
        "A [[2026-12-27]] B [[Dey 6, 1405 AP]] C [[۱۴۰۵ دی ۶, یکشنبه]] D [[Dey 3, 1405]]")?;
    let refs = g.inline_references(source.id)?;
    assert_eq!(refs.len(), 4);
    let target_for = |label: &str| refs.iter().find(|r| r.label == label).unwrap().target_page_id;
    assert_eq!(target_for("2026-12-27"), Some(journal.id));
    assert_eq!(target_for("Dey 6, 1405 AP"), Some(journal.id));
    assert_eq!(target_for("۱۴۰۵ دی ۶, یکشنبه"), Some(journal.id));
    let dec24 = g.lookup_journal("2026-12-24")?.unwrap();
    assert_eq!(target_for("Dey 3, 1405"), Some(dec24.id));
    assert_eq!(g.lookup_journal("2026-12-27")?.unwrap().id, journal.id);
    assert!(g.incoming_links(journal.id)?.iter().any(|b| b.id == block.id));
    // No duplicate ordinary pages were created for valid date labels.
    let titles: Vec<_> = g.pages()?.into_iter().map(|page| page.title).collect();
    assert_eq!(titles, vec!["2026-12-24", "Source", "Sunday notes"]);
    assert!(g.lookup_journal("2026-12-27")?.is_some());
    Ok(())
}

#[test]
fn invalid_date_like_labels_never_fallback_and_ordinary_iso_titles_are_not_hijacked() -> Result<()> {
    let mut g = Graph::in_memory()?;
    let source = g.create_page("Source")?;
    let invalid_ordinary = g.create_page("Dey 32, 1405")?;
    let ordinary_slash = g.create_page("2026/12/27")?;
    let ordinary_iso = g.create_page("2026-12-28")?;
    let ordinary_named = g.create_page("Dey")?;
    let block = g.create_block(source.id, None,
        "[[Dey 32, 1405]] [[2026/12/27]] [[2026-12-28]] [[Dey]] [[Dey 6]] [[Dey 6, 1405 AP extra]]")?;
    let refs = g.inline_references(source.id)?;
    let target_for = |label: &str| refs.iter().find(|r| r.label == label).unwrap().target_page_id;
    assert_eq!(target_for("Dey 32, 1405"), None);
    assert_eq!(target_for("2026/12/27"), None);
    assert_eq!(target_for("2026-12-28"), None);
    assert_eq!(target_for("Dey"), Some(ordinary_named.id));
    assert_eq!(target_for("Dey 6"), None);
    assert_eq!(target_for("Dey 6, 1405 AP extra"), None);
    // Valid date with an existing ordinary ISO title is unresolved and creates no journal.
    assert_eq!(g.lookup_journal("2026-12-28")?, None);
    assert_eq!(g.page_by_id(ordinary_iso.id)?, Some(ordinary_iso.clone()));
    assert!(g.incoming_links(invalid_ordinary.id)?.is_empty());
    assert!(g.incoming_links(ordinary_slash.id)?.is_empty());
    // Re-resolving after unrelated page creation stays unresolved and preserves ordinary pages.
    let before = g.pages()?;
    g.create_page("Other")?;
    let refs = g.inline_references(source.id)?;
    assert_eq!(refs.iter().find(|r| r.label == "Dey 32, 1405").unwrap().target_page_id, None);
    assert_eq!(refs.iter().find(|r| r.label == "2026-12-28").unwrap().target_page_id, None);
    assert_eq!(refs.iter().find(|r| r.label == "Dey").unwrap().target_page_id, Some(ordinary_named.id));
    assert!(g.pages()?.len() == before.len() + 1);
    assert_eq!(g.inline_references(source.id)?[0].source_block_id, block.id);
    // Graph isolation: a second graph does not see or materialize the first graph's days.
    let mut other = Graph::in_memory()?;
    assert!(other.pages()?.is_empty());
    let other_source = other.create_page("Other source")?;
    let other_block = other.create_block(other_source.id, None, "[[Dey 3, 1405]]")?;
    let other_refs = other.inline_references(other_source.id)?;
    let other_day = other.lookup_journal("2026-12-24")?.unwrap();
    assert_eq!(other_refs[0].target_page_id, Some(other_day.id));
    assert_eq!(other.page_blocks(other_source.id)?[0].id, other_block.id);
    drop(g);
    Ok(())
}

#[test]
fn date_references_materialize_once_reopen_and_handle_leaps_and_renamed_days() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("date_refs.sqlite3");
    let mut g = Graph::create(&path)?;
    let source = g.create_page("Source")?;
    let journal = g.create_journal("2026-12-27")?;
    g.rename_page(journal.id, "Renamed day")?;
    let block = g.create_block(source.id, None, "[[Dey 6, 1405]] [[۱۴۰۳-۱۲-۳۰]]")?;
    // Persian digits are not canonical ISO and must not materialize silently.
    assert_eq!(g.lookup_journal("1403-12-30")?, None);
    // Valid English leap-day Jalali label resolves through the leap year.
    let leap = g.create_page("Leap source")?;
    g.create_block(leap.id, None, "[[Esfand 30, 1403]] [[Dey 6, 1405 AH]]")?;
    let leap_day = g.lookup_journal("2025-03-20")?.unwrap();
    let leap_refs = g.inline_references(leap.id)?;
    assert_eq!(leap_refs.iter().find(|r| r.label == "Esfand 30, 1403").unwrap().target_page_id, Some(leap_day.id));
    assert_eq!(leap_refs.iter().find(|r| r.label == "Dey 6, 1405 AH").unwrap().target_page_id, None);
    // Updating the same content again does not duplicate the materialized day.
    g.update_block(block.id, "[[Dey 6, 1405]]")?;
    assert_eq!(g.lookup_journal("2026-12-27")?.unwrap().id, journal.id);
    let pages_before = g.pages()?;
    drop(g);
    let reopened = Graph::open(&path)?;
    assert_eq!(reopened.pages()?, pages_before);
    let refs = reopened.inline_references(source.id)?;
    assert_eq!(refs.len(), 1);
    assert_eq!(refs[0].target_page_id, Some(journal.id));
    assert!(reopened.incoming_links(journal.id)?.iter().any(|b| b.id == block.id));
    // Pre-existing ordinary page titles matching invalid/ambiguous forms are never linked.
    let before = reopened.pages()?;
    assert_eq!(before.iter().filter(|page| page.title == "2026-12-27").count(), 0);
    Ok(())
}
