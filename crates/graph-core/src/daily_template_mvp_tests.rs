use super::*;

fn nodes(prefix: &str) -> Vec<DailyTemplateNode> {
    vec![DailyTemplateNode{id:1,parent:None,text:format!("{prefix} tasks"),task_status:None,presentation:None},
        DailyTemplateNode{id:2,parent:Some(1),text:format!("{prefix} child [[2027-02-01]]"),task_status:Some(TaskStatus::Todo),presentation:None}]
}
fn outcome(g: &Graph, date: &str) -> Result<Option<String>> {
    Ok(g.conn.query_row("SELECT outcome FROM journal_template_state WHERE date=?1",[date],|r|r.get(0)).optional()?)
}
fn configured(g: &mut Graph) -> Result<()> {
    let c=g.set_daily_template(0,true,"2026-12-29",nodes("Focus"))?;
    assert_eq!(c.eligible_from.as_deref(),Some("2026-12-30")); Ok(())
}

#[path = "schema17_writer_tests.rs"]
mod schema17_writer_tests;

#[test]
fn config_roundtrip_activation_and_disable() -> Result<()> {
    let temp=tempfile::tempdir()?; let path=temp.path().join("template.db");
    let mut g=Graph::create(&path)?;
    assert!(!g.daily_template()?.enabled);
    let mut invalid=nodes("bad"); invalid[1].parent=Some(99);
    assert!(g.set_daily_template(0,true,"2026-12-29",invalid).is_err());
    assert_eq!(g.daily_template()?.revision,0);
    configured(&mut g)?;
    assert!(g.set_daily_template(0,false,"2026-12-29",nodes("stale")).is_err());
    let past=g.create_journal("2026-12-29")?; g.create_block(past.id,None,"past")?;
    assert_eq!(g.page_blocks(past.id)?.len(),1); assert_eq!(outcome(&g,"2026-12-29")?.as_deref(),Some("skipped"));
    let pending=g.create_journal("2026-12-30")?;
    assert!(g.page_blocks(pending.id)?.is_empty()); assert_eq!(outcome(&g,"2026-12-30")?,None);
    let c=g.set_daily_template(1,true,"2026-12-30",nodes("Custom"))?;
    assert_eq!(c.eligible_from.as_deref(),Some("2026-12-30"));
    drop(g); let mut g=Graph::open(&path)?;
    assert_eq!(g.daily_template()?.nodes[0].text,"Custom tasks");
    let user=g.create_block(pending.id,None,"entry")?;
    let rows=g.page_blocks(pending.id)?;
    assert_eq!(rows.len(),3); assert!(rows.iter().any(|b|b.id==user.id));
    let root=rows.iter().find(|b|b.content=="Custom tasks").unwrap();
    let seeded_todo=rows.iter().find(|b|b.parent_id==Some(root.id)&&b.task_status.as_deref()==Some("todo")).unwrap();
    let converted: Option<String>=g.conn.query_row("SELECT todo_conversion_date FROM blocks WHERE id=?1",[seeded_todo.id.to_string()],|r|r.get(0))?;
    assert_eq!(converted, None);
    assert_eq!(outcome(&g,"2026-12-30")?.as_deref(),Some("applied"));
    let c=g.set_daily_template(2,false,"2026-12-30",nodes("Retained"))?; assert!(!c.enabled);
    let off=g.create_journal("2026-12-31")?; g.create_block(off.id,None,"off")?;
    assert_eq!(g.page_blocks(off.id)?.len(),1); assert_eq!(g.page_blocks(pending.id)?,rows);
    let re=g.set_daily_template(3,true,"2026-12-31",c.nodes)?; assert_eq!(re.eligible_from.as_deref(),Some("2027-01-01"));
    g.create_block(off.id,None,"still no seed")?; assert_eq!(g.page_blocks(off.id)?.len(),2);
    let other=Graph::in_memory()?; assert!(!other.daily_template()?.enabled); assert!(other.daily_template()?.nodes.is_empty());
    Ok(())
}

#[test]
fn editor_visible_seed_capture_and_undo_baseline() -> Result<()> {
    let mut g=Graph::in_memory()?; configured(&mut g)?; let mut e=Editor::new(g);
    let p=e.journal("2026-12-30")?;
    let append=e.apply(p.id,EditAction::Append,None)?;
    assert_eq!(append.changed.len(),3); assert_eq!(append.revisions.len(),3);
    let user=append.focus_id.unwrap(); assert_eq!(e.graph().page_blocks(p.id)?.iter().find(|b|b.id==user).unwrap().content,"");
    let seeded:Vec<_>=e.graph().page_blocks(p.id)?.into_iter().filter(|b|b.id!=user).collect();
    e.set_daily_template(1,true,"2026-12-30",nodes("Changed"))?;
    e.history(p.id,false)?; assert_eq!(e.graph().page_blocks(p.id)?,seeded);
    e.history(p.id,true)?; assert_eq!(e.graph().page_blocks(p.id)?.len(),3);
    assert!(e.graph().page_blocks(p.id)?.iter().any(|b|b.content=="Focus tasks"));
    let id=Uuid::new_v4(); let note=e.submit_note_with_todo("2026-12-31",id,"capture",true)?;
    assert_eq!(e.submit_note_with_todo("2026-12-31",id,"capture",true)?.block,note.block);
    assert_eq!(e.graph().page_blocks(note.page.id)?.len(),3);
    assert!(e.graph().page_blocks(note.page.id)?.iter().any(|b|b.content=="Changed tasks"));
    assert_eq!(outcome(e.graph(),"2026-12-31")?.as_deref(),Some("applied"));
    assert_eq!(outcome(e.graph(),"2027-02-01")?,None); // reference reservation does not seed
    Ok(())
}

#[test]
fn atomic_rollback_and_stale_writer_gate() -> Result<()> {
    let mut g=Graph::in_memory()?; configured(&mut g)?; let mut e=Editor::new(g);
    e.graph_mut().conn.execute_batch("CREATE TEMP TRIGGER fail_user_insert BEFORE INSERT ON blocks WHEN NEW.content='capture' BEGIN SELECT RAISE(ABORT,'injected user failure'); END;")?;
    let date="2026-12-30"; let id=Uuid::new_v4();
    assert!(e.submit_note(date,id,"capture").is_err());
    assert!(e.find_journal(date)?.is_none()); assert_eq!(outcome(e.graph(),date)?,None);
    assert!(e.graph().pages()?.is_empty()); assert!(e.note_state(id)?.block.is_none());
    e.graph_mut().conn.execute_batch("DROP TRIGGER fail_user_insert;")?;
    let reserved=e.journal(date)?;
    assert!(e.graph_mut().conn.execute("INSERT INTO journal_template_state(date,outcome) VALUES(?1,'skipped')",[date]).is_err());
    assert_eq!(outcome(e.graph(),date)?,None);
    let n=e.submit_note(date,id,"capture")?;
    assert_eq!(n.page.id,reserved.id); assert_eq!(e.graph().page_blocks(n.page.id)?.len(),3);
    Ok(())
}

#[test]
fn enabled_concurrent_first_writers_seed_once() -> Result<()> {
    let dir=tempfile::tempdir()?;let path=dir.path().join("concurrent.db");
    let mut first=Graph::create(&path)?; configured(&mut first)?; let second=Graph::open(&path)?;
    let barrier=std::sync::Arc::new(std::sync::Barrier::new(2));
    let handles:Vec<_>=[first,second].into_iter().map(|g|{let b=barrier.clone();std::thread::spawn(move || {let mut e=Editor::new(g);b.wait();e.submit_note("2026-12-30",Uuid::new_v4(),"writer").unwrap().page.id})}).collect();
    let ids:Vec<_>=handles.into_iter().map(|h|h.join().unwrap()).collect(); assert_eq!(ids[0],ids[1]);
    let g=Graph::open(&path)?; assert_eq!(outcome(&g,"2026-12-30")?.as_deref(),Some("applied"));assert_eq!(g.page_blocks(ids[0])?.len(),4);
    Ok(())
}

#[test]
fn styled_template_schema15_guard_and_roundtrip() -> Result<()> {
    // Build an exact Schema 14 prefix, never alter an applied migration or a real graph.
    let dir = tempfile::tempdir()?;
    let path = dir.path().join("template-v14.db");
    let old = Connection::open(&path)?;
    old.execute_batch("PRAGMA foreign_keys=ON; PRAGMA recursive_triggers=ON; CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,applied_at INTEGER NOT NULL DEFAULT (unixepoch())) STRICT;")?;
    crate::search::register(&old)?;
    let identity = Uuid::new_v4();
    for (index, (name, source)) in migrations::MIGRATIONS.iter().take(14).enumerate() {
        old.execute_batch(source)?;
        if *name == "reliability" { old.execute("INSERT INTO graph_identity VALUES(1,?1)", [identity.to_string()])?; }
        old.execute("INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)", params![index as i64+1,name,source.replace("\r\n","\n")])?;
    }
    let original = r#"[{"id":1,"parent":null,"text":"Original","task_status":null}]"#;
    old.execute("UPDATE daily_template_config SET revision=7,enabled=1,eligible_from='2026-12-30',nodes_json=?1",[original])?;
    let legacy_page=Uuid::new_v4(); let legacy_block=Uuid::new_v4();
    old.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'2026-12-28','2026-12-28')",[legacy_page.to_string()])?;
    old.execute("INSERT INTO journals(page_id,date) VALUES(?1,'2026-12-28')",[legacy_page.to_string()])?;
    old.execute("INSERT INTO journal_template_state(date,outcome) VALUES('2026-12-28','skipped')",[])?;
    old.execute("INSERT INTO blocks(id,page_id,position,content) VALUES(?1,?2,0,'Preserved')",params![legacy_block.to_string(),legacy_page.to_string()])?;
    let mut g = Graph::open(&path)?;
    assert_eq!(g.page_blocks(legacy_page)?[0].id,legacy_block);
    assert_eq!(g.page_blocks(legacy_page)?[0].content,"Preserved");
    assert_eq!(outcome(&g,"2026-12-28")?.as_deref(),Some("skipped"));
    assert_eq!(g.id()?, identity);
    let before = g.daily_template()?;
    assert_eq!(before.revision,7);
    assert_eq!(before.nodes[0].text,"Original");
    assert_eq!(before.nodes[0].presentation,None);
    let style = BlockPresentation { heading:Some(BlockHeading::H1), icon:Some(BlockIcon::Focus) };
    let mut custom = nodes("Styled"); custom[0].presentation=Some(style);
    g.set_daily_template(7,true,"2026-12-29",custom)?;
    // A real old connection can neither drop style by rewriting config nor seed a
    // plain Journal from JSON it no longer understands.
    assert!(old.execute("UPDATE daily_template_config SET revision=9,nodes_json=?1 WHERE revision=8",[original]).is_err());
    assert!(old.execute("INSERT INTO journal_template_state(date,outcome) VALUES('2026-12-30','applied')",[]).is_err());
    assert_eq!(outcome(&g,"2026-12-30")?,None);
    assert_eq!(g.daily_template()?.nodes[0].presentation,Some(style));
    drop(old);
    let mut editor = Editor::new(g);
    let page = editor.journal("2026-12-30")?;
    // Browsing alone never materializes the template.
    assert!(editor.graph().page_blocks(page.id)?.is_empty());
    editor.apply(page.id,EditAction::Append,None)?;
    let rows=editor.graph().page_blocks(page.id)?;
    let root=rows.iter().find(|block|block.content=="Styled tasks").unwrap();
    let root_id=root.id;
    assert_eq!(editor.graph().block_presentations(page.id)?.get(&root_id),Some(&style));
    assert_eq!(editor.graph().block_presentations(page.id)?.len(),1);
    editor.history(page.id,false)?;
    assert_eq!(editor.graph().block_presentations(page.id)?.get(&root_id),Some(&style));
    editor.history(page.id,true)?;
    editor.apply(page.id,EditAction::Save{id:root_id,expected:"Styled tasks".into(),content:"Edited heading".into()},None)?;
    assert_eq!(editor.graph().block_presentations(page.id)?.get(&root_id),Some(&style));
    editor.history(page.id,false)?;
    assert_eq!(editor.graph().page_blocks(page.id)?.iter().find(|block|block.id==root_id).unwrap().content,"Styled tasks");
    assert_eq!(editor.graph().block_presentations(page.id)?.get(&root_id),Some(&style));
    editor.set_daily_template(8,false,"2026-12-30",nodes("Plain"))?;
    assert_eq!(editor.graph().block_presentations(page.id)?.get(&root_id),Some(&style));
    drop(editor);
    let g=Graph::open(&path)?;
    assert_eq!(g.block_presentations(page.id)?.get(&root_id),Some(&style));
    assert_eq!(g.conn.query_row("SELECT count(*) FROM pragma_foreign_key_check",[],|r|r.get::<_,i64>(0))?,0);
    Ok(())
}
