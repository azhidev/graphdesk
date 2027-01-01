//! Opt-in, synthetic integration adapter. It can only create its own temporary
//! graph pair, not open a user-provided graph. Never enable this feature in a
//! production or distributed app. The schema below exists only in those temps.
use crate::{EditAction, Editor, Error, Graph, Result, transaction_capture::TransactionCapture};
use rusqlite::{Connection, OpenFlags, OptionalExtension, Transaction, TransactionBehavior, params};
pub use crate::sync_mutation::BlockTextMutation as SyntheticChange;
use std::path::{Path,PathBuf};
use tempfile::TempDir;
use uuid::Uuid;

const BASE:&str="Synthetic shared text · برنامه";
const MAX_WIRE:usize=66*1024;
const DDL:&str=r#"
CREATE TABLE e2e_probe_events(
 id TEXT PRIMARY KEY NOT NULL, wire BLOB NOT NULL,
 kind TEXT NOT NULL CHECK(kind IN('local','remote')),
 acknowledged_cursor INTEGER CHECK(acknowledged_cursor>0)
) STRICT;
CREATE TABLE e2e_probe_head(
 singleton INTEGER PRIMARY KEY CHECK(singleton=1),
 event_id TEXT REFERENCES e2e_probe_events(id)
) STRICT;
INSERT INTO e2e_probe_head VALUES(1,NULL);
CREATE TABLE e2e_probe_inbox(
 id TEXT PRIMARY KEY NOT NULL, wire BLOB NOT NULL,
 state TEXT NOT NULL CHECK(state IN('pending','conflict'))
) STRICT;
"#;

#[derive(Clone,Copy,Debug,PartialEq,Eq)]
pub enum SyntheticDelivery{Applied,Duplicate,Pending,Conflict}

pub struct SyntheticPair{
    _directory:TempDir,
    pub a:SyntheticReplica,
    pub b:SyntheticReplica,
}
pub struct SyntheticReplica{path:PathBuf,graph:Uuid,page:Uuid,block:Uuid}

fn connection(path:&Path)->Result<Connection>{
    let c=Connection::open_with_flags(path,OpenFlags::SQLITE_OPEN_READ_WRITE)?;
    c.execute_batch("PRAGMA foreign_keys=ON; PRAGMA synchronous=FULL;")?;
    Ok(c)
}
impl SyntheticPair{
    /// Closed clone of a graph created here. No input path, no real graph
    /// enrollment, no production bootstrap or shared open SQLite files.
    pub fn create()->Result<Self>{
        let directory=tempfile::tempdir()?;
        let a=directory.path().join("a.sqlite3");let b=directory.path().join("b.sqlite3");
        let (graph,page,block)={
            let mut g=Graph::create(&a)?;
            let p=g.create_page("Synthetic Sync E2E")?;
            let block=g.create_block(p.id,None,BASE)?;
            (g.id()?,p.id,block.id)
        };
        let wal=directory.path().join("a.sqlite3-wal");
        if wal.exists()&&std::fs::metadata(wal)?.len()!=0{
            return Err(Error::Invalid("synthetic clone has a nonempty WAL".into()));
        }
        std::fs::copy(&a,&b)?;
        for p in [&a,&b]{
            if Graph::inspect_identity(p,true)?!=graph{
                return Err(Error::Conflict("synthetic graph identity changed".into()));
            }
            let mut conn = connection(p)?;
            conn.execute_batch(DDL)?;
            crate::sync_write_fence::install(&mut conn)?;
        }
        Ok(Self{_directory:directory,a:SyntheticReplica{path:a,graph,page,block},
            b:SyntheticReplica{path:b,graph,page,block}})
    }
}
impl SyntheticReplica{
    pub fn graph_id(&self)->Uuid{self.graph}
    pub fn block_id(&self)->Uuid{self.block}
    pub fn text(&self)->Result<String>{
        let g=Graph::open_expected(&self.path,self.graph,true)?;
        let rows=g.page_blocks(self.page)?;
        if rows.len()!=1||rows[0].id!=self.block{
            return Err(Error::Conflict("synthetic fixture changed".into()));
        }
        Ok(rows[0].content.clone())
    }
    fn revision(&self)->Result<i64>{
        Ok(connection(&self.path)?.query_row("SELECT revision FROM block_revisions WHERE block_id=?1",
            [self.block.to_string()],|r|r.get(0))?)
    }
    pub fn head(&self)->Result<Option<Uuid>>{
        let raw:Option<String>=connection(&self.path)?.query_row(
            "SELECT event_id FROM e2e_probe_head WHERE singleton=1",[],|r|r.get(0))?;
        raw.map(|s|Uuid::parse_str(&s).map_err(|_|Error::Invalid("synthetic head".into()))).transpose()
    }
    pub fn change(&self,after:&str)->Result<SyntheticChange>{
        Ok(SyntheticChange{id:Uuid::new_v4(),graph:self.graph,page:self.page,block:self.block,
            parent:self.head()?,before:self.text()?,after:after.into()})
    }
    fn guard(&self,c:&SyntheticChange,wire:&[u8])->Result<()>{
        c.validate()?;
        if (c.graph,c.page,c.block)!=(self.graph,self.page,self.block)||
            wire.is_empty()||wire.len()>MAX_WIRE{
            return Err(Error::Invalid("unsupported synthetic mutation".into()));
        }Ok(())
    }
    fn event(&self,id:Uuid)->Result<Option<Vec<u8>>>{
        Ok(connection(&self.path)?.query_row("SELECT wire FROM e2e_probe_events WHERE id=?1",
            [id.to_string()],|r|r.get(0)).optional()?)
    }
    pub fn inbox(&self,id:Uuid)->Result<Option<(Vec<u8>,String)>>{
        Ok(connection(&self.path)?.query_row("SELECT wire,state FROM e2e_probe_inbox WHERE id=?1",
            [id.to_string()],|r|Ok((r.get(0)?,r.get(1)?))).optional()?)
    }
    fn save(&self,c:&SyntheticChange,wire:&[u8],kind:&'static str,fail:bool)->Result<()>{
        self.guard(c,wire)?;
        let graph=Graph::open_expected(&self.path,self.graph,true)?;
        crate::sync_write_fence::authorize_text(&graph.conn, c)?;
        let mut editor=Editor::new(graph);
        let rev=self.revision()?;
        editor.apply_with_capture(self.page,EditAction::SaveText{id:self.block,
            expected:c.before.clone(),revision:rev,content:c.after.clone()},None,||Ok(()),
            EncryptedCapture{change:c,wire,kind,fail,revision:None})?;
        Ok(())
    }
    /// The test client constructs an authenticated envelope before invoking this
    /// method. It must not re-encrypt an existing batch ID. This adapter does
    /// not itself authenticate or interpret the opaque ciphertext.
    pub fn save_sealed(&self,c:&SyntheticChange,wire:&[u8],fail:bool)->Result<()>{
        if self.event(c.id)?.is_some(){return Err(Error::Conflict("event already committed".into()));}
        self.save(c,wire,"local",fail)
    }
    pub fn pending(&self)->Result<Vec<(Uuid,Vec<u8>)>>{
        let c=connection(&self.path)?;
        let mut stmt=c.prepare("SELECT id,wire FROM e2e_probe_events WHERE kind='local' AND acknowledged_cursor IS NULL ORDER BY id")?;
        let rows=stmt.query_map([],|r|Ok((r.get::<_,String>(0)?,r.get::<_,Vec<u8>>(1)?)))?;
        rows.map(|r|{let (id,wire)=r?;Ok((Uuid::parse_str(&id).map_err(|_|Error::Invalid("synthetic event id".into()))?,wire))}).collect()
    }
    /// Receipt of exact bytes only. No deletion or reuse of event IDs; cursor
    /// is a transport acknowledgement, not conflict precedence.
    pub fn acknowledge(&self,id:Uuid,wire:&[u8],cursor:i64)->Result<()>{
        if cursor<=0{return Err(Error::Invalid("bad receipt".into()));}
        let mut c=connection(&self.path)?;
        let tx=c.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let prior:Option<(Vec<u8>,String,Option<i64>)>=tx.query_row(
            "SELECT wire,kind,acknowledged_cursor FROM e2e_probe_events WHERE id=?1",
            [id.to_string()],|r|Ok((r.get(0)?,r.get(1)?,r.get(2)?))).optional()?;
        let (stored,kind,ack)=prior.ok_or(Error::NotFound)?;
        if stored!=wire||kind!="local"||ack.is_some_and(|x|x!=cursor){
            return Err(Error::Conflict("receipt does not match local envelope".into()));
        }
        tx.execute("UPDATE e2e_probe_events SET acknowledged_cursor=?1 WHERE id=?2",
            params![cursor,id.to_string()])?;
        tx.commit()?;Ok(())
    }
    /// Test-only boundary: caller must have verified signature, AEAD, scope,
    /// batch ID and strict payload decoding before calling. The adapter only
    /// handles this synthetic field's causal state and exact durable ciphertext.
    pub fn receive_authenticated(&self,c:&SyntheticChange,wire:&[u8],fail:bool)->Result<SyntheticDelivery>{
        self.guard(c,wire)?;
        if let Some(old)=self.event(c.id)?{
            if old!=wire{return Err(Error::Conflict("changed applied envelope".into()));}
            return Ok(SyntheticDelivery::Duplicate);
        }
        if let Some((old,_))=self.inbox(c.id)?{
            if old!=wire{return Err(Error::Conflict("changed pending envelope".into()));}
        }else{
            connection(&self.path)?.execute("INSERT INTO e2e_probe_inbox VALUES(?1,?2,'pending')",
                params![c.id.to_string(),wire])?;
        }
        if let Some(parent)=c.parent{if self.event(parent)?.is_none(){return Ok(SyntheticDelivery::Pending);}}
        if self.head()?!=c.parent||self.text()?!=c.before{
            connection(&self.path)?.execute("UPDATE e2e_probe_inbox SET state='conflict' WHERE id=?1",[c.id.to_string()])?;
            return Ok(SyntheticDelivery::Conflict);
        }
        self.save(c,wire,"remote",fail)?;
        Ok(SyntheticDelivery::Applied)
    }
}
struct EncryptedCapture<'a>{
    change:&'a SyntheticChange,wire:&'a [u8],kind:&'static str,fail:bool,revision:Option<i64>,
}
impl EncryptedCapture<'_>{
    fn state(&self,tx:&Transaction<'_>)->Result<(String,i64)>{
        let g:String=tx.query_row("SELECT id FROM graph_identity WHERE singleton=1",[],|r|r.get(0))?;
        if g!=self.change.graph.to_string(){return Err(Error::Conflict("wrong graph".into()));}
        Ok(tx.query_row("SELECT b.content,r.revision FROM blocks b JOIN block_revisions r ON r.block_id=b.id WHERE b.id=?1 AND b.page_id=?2",
            params![self.change.block.to_string(),self.change.page.to_string()],|r|Ok((r.get(0)?,r.get(1)?)))?)
    }
}
impl TransactionCapture for EncryptedCapture<'_>{
    fn before(&mut self,tx:&Transaction<'_>)->Result<()>{
        let (text,rev)=self.state(tx)?;
        let head:Option<String>=tx.query_row("SELECT event_id FROM e2e_probe_head WHERE singleton=1",[],|r|r.get(0))?;
        if text!=self.change.before||head!=self.change.parent.map(|p|p.to_string()){
            return Err(Error::Conflict("stale synthetic state".into()));
        }
        if self.kind=="remote"{
            let exists:bool=tx.query_row("SELECT EXISTS(SELECT 1 FROM e2e_probe_inbox WHERE id=?1 AND wire=?2 AND state='pending')",
                params![self.change.id.to_string(),self.wire],|r|r.get(0))?;
            if !exists{return Err(Error::Conflict("missing exact inbox envelope".into()));}
        }
        self.revision=Some(rev);Ok(())
    }
    fn after(&mut self,tx:&Transaction<'_>)->Result<()>{
        let (text,rev)=self.state(tx)?;
        if text!=self.change.after||self.revision.and_then(|r|r.checked_add(1))!=Some(rev){
            return Err(Error::Conflict("unexpected realized synthetic state".into()));
        }
        tx.execute("INSERT INTO e2e_probe_events(id,wire,kind) VALUES(?1,?2,?3)",
            params![self.change.id.to_string(),self.wire,self.kind])?;
        if tx.execute("UPDATE e2e_probe_head SET event_id=?1 WHERE singleton=1",[self.change.id.to_string()])?!=1{
            return Err(Error::Invalid("missing head".into()));
        }
        if self.kind=="remote"&&tx.execute("DELETE FROM e2e_probe_inbox WHERE id=?1 AND wire=?2",
            params![self.change.id.to_string(),self.wire])?!=1{
            return Err(Error::Invalid("missing inbox".into()));
        }
        if self.fail{return Err(Error::Invalid("synthetic failure after sealed event insertion".into()));}
        Ok(())
    }
}

#[cfg(test)]
mod fence_tests {
    use super::*;
    use crate::TaskStatus;

    #[test]
    fn ordinary_writers_cannot_mutate_a_fenced_disposable_graph() {
        let pair = SyntheticPair::create().unwrap();
        let a = &pair.a;
        let old = a.text().unwrap();
        let mut g = Graph::open_expected(&a.path, a.graph, true).unwrap();
        assert!(g.create_page("uncaptured page").is_err());
        assert!(g.update_block(a.block, "uncaptured text").is_err());
        assert!(g.set_task_status(a.block, Some(TaskStatus::Todo)).is_err());
        assert!(g.set_page_property(a.page, "test", &serde_json::json!(true)).is_err());
        let mut editor = Editor::new(g);
        assert!(editor.apply_with_capture(a.page,
            EditAction::SaveText{id:a.block, expected:old.clone(),revision:a.revision().unwrap(),content:"other".into()},
            None, ||Ok(()), crate::transaction_capture::NoCapture).is_err());
        assert_eq!(a.text().unwrap(), old);
        assert!(a.pending().unwrap().is_empty());
    }

    #[test]
    fn already_open_writer_is_fenced_after_install_and_scope_cannot_change_status() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("graph.sqlite3");
        let mut old = Graph::create(&path).unwrap();
        let page = old.create_page("Page").unwrap().id;
        let block = old.create_block(page, None, "prior").unwrap().id;
        let graph = old.id().unwrap();
        let mut fresh = connection(&path).unwrap();
        crate::sync_write_fence::install(&mut fresh).unwrap();
        assert!(old.update_block(block, "uncaptured").is_err());
        let change = SyntheticChange { id:Uuid::new_v4(), graph, page, block,
            parent:None, before:"prior".into(), after:"new".into() };
        crate::sync_write_fence::authorize_text(&old.conn, &change).unwrap();
        assert!(old.conn.execute("UPDATE blocks SET content=?2,task_status='todo' WHERE id=?1",
            params![block.to_string(), &change.after]).is_err());
        assert!(old.conn.execute("UPDATE blocks SET content='other' WHERE id=?1",
            [block.to_string()]).is_err());
        assert_eq!(old.page_blocks(page).unwrap()[0].content, "prior");
    }

    #[test]
    fn fenced_exact_capture_rolls_back_then_commits_and_remains_closed_on_reopen() {
        let pair = SyntheticPair::create().unwrap();
        let c = pair.a.change("accepted").unwrap();
        let bytes = b"synthetic-only fixture ciphertext";
        assert!(pair.a.save_sealed(&c, bytes, true).is_err());
        assert_eq!(pair.a.text().unwrap(), c.before);
        assert!(pair.a.pending().unwrap().is_empty());
        pair.a.save_sealed(&c, bytes, false).unwrap();
        assert_eq!(pair.a.pending().unwrap(), vec![(c.id,bytes.to_vec())]);
        let mut ordinary = Graph::open_expected(&pair.a.path, pair.a.graph,true).unwrap();
        assert!(ordinary.update_block(pair.a.block,"bypass").is_err());
        assert_eq!(pair.a.text().unwrap(),c.after);
    }
}
