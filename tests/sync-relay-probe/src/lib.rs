//! Loopback-only synthetic relay candidate. Not a deployment or enrollment UI.
//! It authenticates fixture devices, verifies opaque signed envelopes, and
//! persists immutable bytes/cursors. It never has a graph content key.
#![cfg(test)]

use axum::{
    Router, Json, body::Bytes,
    extract::{DefaultBodyLimit, Path as RoutePath, Query, State},
    http::{HeaderMap, StatusCode, header},
    response::{IntoResponse, Response},
    routing::post,
};
use base64::{Engine as _, engine::general_purpose::STANDARD};
use ed25519_dalek::VerifyingKey;
use graphdesk_sync_crypto_probe::{MAX_WIRE_BYTES, Scope, verify_opaque};
use rusqlite::{Connection, OpenFlags, OptionalExtension, Transaction, TransactionBehavior, params};
use serde::{Deserialize, Serialize};
use sha2::{Digest,Sha256};
use std::path::{Path,PathBuf};
use std::time::Duration;

const MAX_PAGE:i64=16;
const MAX_CHANGES:i64=1024; // candidate hard cap; never silently prune data
const SCHEMA:&str=r#"
CREATE TABLE relay_graphs (
  graph BLOB PRIMARY KEY NOT NULL CHECK(length(graph)=16),
  epoch INTEGER NOT NULL CHECK(epoch>0),
  last_cursor INTEGER NOT NULL DEFAULT 0 CHECK(last_cursor>=0)
) STRICT;
CREATE TABLE relay_devices (
  graph BLOB NOT NULL REFERENCES relay_graphs(graph),
  device BLOB NOT NULL CHECK(length(device)=16),
  token_hash BLOB UNIQUE NOT NULL CHECK(length(token_hash)=32),
  verify_key BLOB NOT NULL CHECK(length(verify_key)=32),
  active INTEGER NOT NULL CHECK(active IN(0,1)),
  PRIMARY KEY(graph,device)
) STRICT;
CREATE TABLE relay_changes (
  graph BLOB NOT NULL REFERENCES relay_graphs(graph),
  cursor INTEGER NOT NULL CHECK(cursor>0),
  device BLOB NOT NULL CHECK(length(device)=16),
  batch BLOB NOT NULL CHECK(length(batch)=16),
  envelope BLOB NOT NULL,
  PRIMARY KEY(graph,cursor),
  UNIQUE(graph,batch),
  FOREIGN KEY(graph,device) REFERENCES relay_devices(graph,device)
) STRICT;
"#;

#[derive(Debug)]
enum Failure{Unauthorized,BadRequest,Conflict,TooLarge,Full,Internal}
impl From<rusqlite::Error> for Failure{fn from(_:rusqlite::Error)->Self{Self::Internal}}
impl IntoResponse for Failure {
    fn into_response(self)->Response{
        let (code,msg)=match self{
            Self::Unauthorized=>(StatusCode::UNAUTHORIZED,"not authorized"),
            Self::BadRequest=>(StatusCode::BAD_REQUEST,"invalid request"),
            Self::Conflict=>(StatusCode::CONFLICT,"batch identity conflict"),
            Self::TooLarge=>(StatusCode::PAYLOAD_TOO_LARGE,"envelope too large"),
            Self::Full=>(StatusCode::INSUFFICIENT_STORAGE,"relay capacity reached"),
            Self::Internal=>(StatusCode::INTERNAL_SERVER_ERROR,"relay unavailable"),
        };
        (code,msg).into_response()
    }
}
type Result<T>=std::result::Result<T,Failure>;

fn unhex<const N:usize>(s:&str)->Option<[u8;N]>{
    if s.len()!=2*N || !s.bytes().all(|b|b.is_ascii_digit()||(b'a'..=b'f').contains(&b)){return None;}
    let mut out=[0;N];
    for (i,p) in out.iter_mut().enumerate(){*p=u8::from_str_radix(&s[i*2..i*2+2],16).ok()?;}
    Some(out)
}
fn token_hash(token:&[u8;32])->[u8;32]{Sha256::digest(token).as_slice().try_into().unwrap()}
fn bearer(headers:&HeaderMap)->Result<[u8;32]>{
    let mut it=headers.get_all(header::AUTHORIZATION).iter();
    let value=it.next().ok_or(Failure::Unauthorized)?;
    if it.next().is_some(){return Err(Failure::Unauthorized);}
    let raw=value.to_str().map_err(|_|Failure::Unauthorized)?
        .strip_prefix("Bearer ").ok_or(Failure::Unauthorized)?;
    Ok(token_hash(&unhex::<32>(raw).ok_or(Failure::Unauthorized)?))
}

#[derive(Clone)]
struct Relay{path:PathBuf}
impl Relay{
    fn connect(&self)->Result<Connection>{
        let c=Connection::open_with_flags(&self.path,OpenFlags::SQLITE_OPEN_READ_WRITE)?;
        c.busy_timeout(Duration::from_secs(3))?;
        c.execute_batch("PRAGMA foreign_keys=ON; PRAGMA synchronous=FULL;")?;
        Ok(c)
    }
    // Only called by the synthetic fixture. No production bootstrap or account creation.
    #[cfg(test)]
    fn create(path:&Path)->Result<Self>{
        std::fs::OpenOptions::new().write(true).create_new(true).open(path).map_err(|_|Failure::Internal)?;
        let this=Self{path:path.to_path_buf()};
        let c=this.connect()?;
        c.execute_batch("PRAGMA journal_mode=WAL;")?;
        c.execute_batch(SCHEMA)?;
        Ok(this)
    }
    // Existing file only; reopening must not recreate or overwrite prior transport state.
    #[cfg(test)]
    fn reopen(path:&Path)->Result<Self>{
        let this=Self{path:path.to_path_buf()};
        let c=this.connect()?;
        let journal:String=c.query_row("PRAGMA journal_mode",[],|r|r.get(0))?;
        if journal!="wal"{return Err(Failure::Internal);}
        Ok(this)
    }
    fn authorize(tx:&Transaction<'_>,graph:[u8;16],hash:[u8;32])->Result<(Scope,VerifyingKey)>{
        let row:Option<(Vec<u8>,Vec<u8>,i64)>=tx.query_row(
            "SELECT d.device,d.verify_key,g.epoch FROM relay_devices d
             JOIN relay_graphs g ON d.graph=g.graph
             WHERE d.graph=?1 AND d.token_hash=?2 AND d.active=1",
            params![graph.as_slice(),hash.as_slice()],
            |r|Ok((r.get(0)?,r.get(1)?,r.get(2)?)),
        ).optional()?;
        let (device,key,epoch)=row.ok_or(Failure::Unauthorized)?;
        let device:[u8;16]=device.try_into().map_err(|_|Failure::Internal)?;
        let key:[u8;32]=key.try_into().map_err(|_|Failure::Internal)?;
        let epoch=u64::try_from(epoch).map_err(|_|Failure::Internal)?;
        let key=VerifyingKey::from_bytes(&key).map_err(|_|Failure::Internal)?;
        if epoch==0||key.is_weak(){return Err(Failure::Internal);}
        Ok((Scope{graph,device,epoch},key))
    }
    fn append(&self,graph:[u8;16],hash:[u8;32],wire:Vec<u8>)->Result<Receipt>{
        if wire.len()>MAX_WIRE_BYTES{return Err(Failure::TooLarge);}
        let mut c=self.connect()?;
        let tx=c.transaction_with_behavior(TransactionBehavior::Immediate)?;
        // Authorization is checked within the same writer transaction as the append.
        let (scope,key)=Self::authorize(&tx,graph,hash)?;
        let meta=verify_opaque(&wire,scope,&key).map_err(|_|Failure::BadRequest)?;
        let prior:Option<(i64,Vec<u8>)>=tx.query_row(
            "SELECT cursor,envelope FROM relay_changes WHERE graph=?1 AND batch=?2",
            params![graph.as_slice(),meta.batch.as_slice()],
            |r|Ok((r.get(0)?,r.get(1)?)),
        ).optional()?;
        if let Some((cursor,bytes))=prior{
            if bytes!=wire{return Err(Failure::Conflict);}
            tx.commit()?;
            return Ok(Receipt{cursor,duplicate:true});
        }
        let last:i64=tx.query_row("SELECT last_cursor FROM relay_graphs WHERE graph=?1",
            [graph.as_slice()],|r|r.get(0))?;
        if last>=MAX_CHANGES{return Err(Failure::Full);}
        let cursor=last.checked_add(1).ok_or(Failure::Full)?;
        tx.execute("INSERT INTO relay_changes(graph,cursor,device,batch,envelope) VALUES(?1,?2,?3,?4,?5)",
            params![graph.as_slice(),cursor,scope.device.as_slice(),meta.batch.as_slice(),wire])?;
        if tx.execute("UPDATE relay_graphs SET last_cursor=?1 WHERE graph=?2 AND last_cursor=?3",
            params![cursor,graph.as_slice(),last])?!=1{return Err(Failure::Internal);}
        // Ack is produced only after the actual durable SQLite commit.
        tx.commit()?;
        Ok(Receipt{cursor,duplicate:false})
    }
    fn pull(&self,graph:[u8;16],hash:[u8;32],after:i64,limit:i64)->Result<Pull>{
        if after<0||!(1..=MAX_PAGE).contains(&limit){return Err(Failure::BadRequest);}
        let mut c=self.connect()?;
        let tx=c.transaction()?;
        Self::authorize(&tx,graph,hash)?;
        let last:i64=tx.query_row("SELECT last_cursor FROM relay_graphs WHERE graph=?1",
            [graph.as_slice()],|r|r.get(0))?;
        if after>last{return Err(Failure::BadRequest);}
        let items={
            let mut s=tx.prepare(
                "SELECT cursor,envelope FROM relay_changes WHERE graph=?1 AND cursor>?2 ORDER BY cursor LIMIT ?3")?;
            let rows=s.query_map(params![graph.as_slice(),after,limit],|r|{
                let raw:Vec<u8>=r.get(1)?;
                Ok(Item{cursor:r.get(0)?,envelope:STANDARD.encode(raw)})
            })?;
            rows.collect::<std::result::Result<Vec<_>,_>>()?
        };
        let next=items.last().map(|x|x.cursor).unwrap_or(after);
        tx.commit()?;
        Ok(Pull{next_cursor:next,items})
    }
    fn router(self)->Router{
        Router::new()
            .route("/v1/graphs/{graph}/changes",post(append).get(pull))
            .layer(DefaultBodyLimit::max(MAX_WIRE_BYTES))
            .with_state(self)
    }
}
#[derive(Serialize,Deserialize,Debug)]
struct Receipt{cursor:i64,duplicate:bool}
#[derive(Serialize,Deserialize,Debug)]
struct Item{cursor:i64,envelope:String}
#[derive(Serialize,Deserialize,Debug)]
struct Pull{next_cursor:i64,items:Vec<Item>}
fn page_limit()->i64{MAX_PAGE}
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct PullQuery{
    #[serde(default)] after:i64,
    #[serde(default="page_limit")] limit:i64,
}
async fn append(State(relay):State<Relay>,RoutePath(path):RoutePath<String>,
    headers:HeaderMap,body:Bytes)->Result<impl IntoResponse>{
    let graph=unhex::<16>(&path).ok_or(Failure::BadRequest)?;
    let hash=bearer(&headers)?;
    if headers.get(header::CONTENT_TYPE).and_then(|v|v.to_str().ok())!=Some("application/octet-stream"){
        return Err(Failure::BadRequest);
    }
    let bytes=body.to_vec();
    let receipt=tokio::task::spawn_blocking(move||relay.append(graph,hash,bytes))
        .await.map_err(|_|Failure::Internal)??;
    let status=if receipt.duplicate{StatusCode::OK}else{StatusCode::CREATED};
    Ok((status,Json(receipt)))
}
async fn pull(State(relay):State<Relay>,RoutePath(path):RoutePath<String>,
    headers:HeaderMap,Query(q):Query<PullQuery>)->Result<Json<Pull>>{
    let graph=unhex::<16>(&path).ok_or(Failure::BadRequest)?;
    let hash=bearer(&headers)?;
    let page=tokio::task::spawn_blocking(move||relay.pull(graph,hash,q.after,q.limit))
        .await.map_err(|_|Failure::Internal)??;
    Ok(Json(page))
}

#[cfg(test)]
mod tests{
    use super::*;
    use axum::{body::{Body,to_bytes},http::{Request,Method}};
    use ed25519_dalek::SigningKey;
    use graphdesk_sync_crypto_probe::{seal,open,Metadata};
    use tower::ServiceExt;
    use tempfile::TempDir;
    use tokio::{net::{TcpListener,TcpStream},io::{AsyncReadExt,AsyncWriteExt}};
    const A:[u8;16]=[1;16]; const B:[u8;16]=[2;16];
    const DA:[u8;16]=[11;16]; const DB:[u8;16]=[12;16]; const DC:[u8;16]=[13;16];
    const TA:[u8;32]=[61;32]; const TB:[u8;32]=[62;32]; const TC:[u8;32]=[63;32];
    const KEY:[u8;32]=[91;32]; // fixture content key stays on this client/test side
    const NOTE:&[u8]="Synthetic opaque note · برنامه‌ریزی".as_bytes();
    fn sa()->SigningKey{SigningKey::from_bytes(&[71;32])}
    fn sb()->SigningKey{SigningKey::from_bytes(&[72;32])}
    fn sc()->SigningKey{SigningKey::from_bytes(&[73;32])}
    fn scope(graph:[u8;16],device:[u8;16])->Scope{Scope{graph,device,epoch:1}}
    fn hex(bytes:&[u8])->String{bytes.iter().map(|b|format!("{b:02x}")).collect()}
    fn uri(graph:[u8;16])->String{format!("/v1/graphs/{}/changes",hex(&graph))}
    fn seal_note(graph:[u8;16],device:[u8;16],batch:u8,sign:&SigningKey,note:&[u8])->Vec<u8>{
        seal(Metadata{scope:scope(graph,device),batch:[batch;16]},&KEY,sign,note).unwrap()
    }
    fn fixture()->(TempDir,Relay){
        let dir=tempfile::tempdir().unwrap();
        let relay=Relay::create(&dir.path().join("relay.sqlite3")).unwrap();
        let c=relay.connect().unwrap();
        for graph in [A,B]{c.execute("INSERT INTO relay_graphs(graph,epoch) VALUES(?1,1)",[graph.as_slice()]).unwrap();}
        for (graph,device,token,sign) in [(A,DA,TA,sa()),(A,DB,TB,sb()),(B,DC,TC,sc())]{
            c.execute("INSERT INTO relay_devices VALUES(?1,?2,?3,?4,1)",
                params![graph.as_slice(),device.as_slice(),token_hash(&token).as_slice(),sign.verifying_key().to_bytes().as_slice()]).unwrap();
        }
        drop(c);
        (dir,relay)
    }
    async fn request(app:Router,method:Method,path:String,token:Option<[u8;32]>,wire:Vec<u8>)->(StatusCode,serde_json::Value){
        let mut req=Request::builder().method(method).uri(path)
            .header(header::CONTENT_TYPE,"application/octet-stream");
        if let Some(t)=token{req=req.header(header::AUTHORIZATION,format!("Bearer {}",hex(&t)));}
        let res=app.oneshot(req.body(Body::from(wire)).unwrap()).await.unwrap();
        let status=res.status();
        let bytes=to_bytes(res.into_body(),2*1024*1024).await.unwrap();
        let value=serde_json::from_slice(&bytes).unwrap_or(serde_json::Value::Null);
        (status,value)
    }
    #[tokio::test]
    async fn loopback_http_roundtrip_opaque_bytes_and_receiver_decrypts(){
        let (_dir,relay)=fixture();
        let wire=seal_note(A,DA,1,&sa(),NOTE);
        let listener=TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr=listener.local_addr().unwrap();
        let app=relay.clone().router();
        let server=tokio::spawn(async move{axum::serve(listener,app).await.unwrap();});
        let mut stream=TcpStream::connect(addr).await.unwrap();
        let prefix=format!("POST {} HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer {}\r\nContent-Type: application/octet-stream\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",uri(A),hex(&TA),wire.len());
        stream.write_all(prefix.as_bytes()).await.unwrap(); stream.write_all(&wire).await.unwrap();
        let mut answer=vec![];
        tokio::time::timeout(Duration::from_secs(5),stream.read_to_end(&mut answer)).await.unwrap().unwrap();
        assert!(answer.starts_with(b"HTTP/1.1 201"));
        server.abort(); let _=server.await;
        let (status,json)=request(relay.clone().router(),Method::GET,uri(A),Some(TB),vec![]).await;
        assert_eq!(status,StatusCode::OK);
        let page:Pull=serde_json::from_value(json).unwrap();
        assert_eq!(page.next_cursor,1); assert_eq!(page.items.len(),1);
        let received=STANDARD.decode(&page.items[0].envelope).unwrap();
        assert_eq!(received,wire);
        assert_eq!(open(&received,scope(A,DA),&KEY,&sa().verifying_key()).unwrap().1,NOTE);
        let db=relay.connect().unwrap();
        let stored:Vec<u8>=db.query_row("SELECT envelope FROM relay_changes",[],|r|r.get(0)).unwrap();
        assert_eq!(stored,wire); assert!(!stored.windows(NOTE.len()).any(|x|x==NOTE));
    }
    #[tokio::test]
    async fn lost_ack_exact_retry_and_reopen_cursor_stays_durable(){
        let (dir,relay)=fixture();
        let w=seal_note(A,DA,1,&sa(),NOTE);
        let (s,_)=request(relay.router(),Method::POST,uri(A),Some(TA),w.clone()).await;
        assert_eq!(s,StatusCode::CREATED);
        let relay=Relay::reopen(&dir.path().join("relay.sqlite3")).unwrap();
        let (s,j)=request(relay.clone().router(),Method::POST,uri(A),Some(TA),w).await;
        assert_eq!(s,StatusCode::OK); assert_eq!(j["cursor"],1); assert_eq!(j["duplicate"],true);
        let other=seal_note(A,DA,1,&sa(),b"different signed bytes");
        assert_eq!(request(relay.clone().router(),Method::POST,uri(A),Some(TA),other).await.0,StatusCode::CONFLICT);
        let two=seal_note(A,DA,2,&sa(),b"second");
        let(s,j)=request(relay.clone().router(),Method::POST,uri(A),Some(TA),two.clone()).await;
        assert_eq!(s,StatusCode::CREATED); assert_eq!(j["cursor"],2);
        let(s,j)=request(relay.clone().router(),Method::GET,format!("{}?after=1&limit=1",uri(A)),Some(TB),vec![]).await;
        assert_eq!(s,StatusCode::OK); let p:Pull=serde_json::from_value(j).unwrap();
        assert_eq!(p.next_cursor,2); assert_eq!(p.items.len(),1);
        assert_eq!(STANDARD.decode(&p.items[0].envelope).unwrap(),two);
        assert_eq!(request(relay.router(),Method::GET,format!("{}?after=3",uri(A)),Some(TB),vec![]).await.0,StatusCode::BAD_REQUEST);
    }
    #[tokio::test]
    async fn acl_wrong_scope_signature_revocation_and_limits_fail_closed(){
        let (_dir,relay)=fixture(); let app=relay.clone().router();
        let mut wire=seal_note(A,DA,1,&sa(),NOTE);
        assert_eq!(request(app.clone(),Method::POST,uri(A),None,wire.clone()).await.0,StatusCode::UNAUTHORIZED);
        assert_eq!(request(app.clone(),Method::GET,uri(A),Some(TC),vec![]).await.0,StatusCode::UNAUTHORIZED);
        assert_eq!(request(app.clone(),Method::POST,uri(A),Some(TC),wire.clone()).await.0,StatusCode::UNAUTHORIZED);
        assert_eq!(request(app.clone(),Method::POST,uri(A),Some(TB),wire.clone()).await.0,StatusCode::BAD_REQUEST);
        let bad=seal_note(A,DA,1,&sb(),NOTE);
        assert_eq!(request(app.clone(),Method::POST,uri(A),Some(TA),bad).await.0,StatusCode::BAD_REQUEST);
        wire[100]^=1;
        assert_eq!(request(app.clone(),Method::POST,uri(A),Some(TA),wire).await.0,StatusCode::BAD_REQUEST);
        assert_eq!(request(app.clone(),Method::POST,uri(A),Some(TA),vec![0;MAX_WIRE_BYTES+1]).await.0,StatusCode::PAYLOAD_TOO_LARGE);
        assert_eq!(request(app.clone(),Method::GET,format!("{}?limit=999",uri(A)),Some(TA),vec![]).await.0,StatusCode::BAD_REQUEST);
        let db=relay.connect().unwrap();
        let count:i64=db.query_row("SELECT count(*) FROM relay_changes",[],|r|r.get(0)).unwrap();
        assert_eq!(count,0);
        db.execute("UPDATE relay_devices SET active=0 WHERE graph=?1 AND device=?2",params![A.as_slice(),DA.as_slice()]).unwrap();
        drop(db);
        assert_eq!(request(app.clone(),Method::GET,uri(A),Some(TA),vec![]).await.0,StatusCode::UNAUTHORIZED);
        assert_eq!(request(app,Method::POST,uri(A),Some(TA),seal_note(A,DA,1,&sa(),NOTE)).await.0,StatusCode::UNAUTHORIZED);
    }
    #[tokio::test]
    async fn concurrent_identical_submission_and_independent_graph_cursors(){
        let (_dir,relay)=fixture();let app=relay.clone().router();let wire=seal_note(A,DA,1,&sa(),NOTE);
        let (x,y)=tokio::join!(
            request(app.clone(),Method::POST,uri(A),Some(TA),wire.clone()),
            request(app.clone(),Method::POST,uri(A),Some(TA),wire),
        );
        assert!((x.0==StatusCode::CREATED&&y.0==StatusCode::OK)||(y.0==StatusCode::CREATED&&x.0==StatusCode::OK));
        assert_eq!(x.1["cursor"],1);assert_eq!(y.1["cursor"],1);
        let (s,j)=request(app,Method::POST,uri(B),Some(TC),seal_note(B,DC,1,&sc(),NOTE)).await;
        assert_eq!(s,StatusCode::CREATED);assert_eq!(j["cursor"],1);
        let c=relay.connect().unwrap();
        let count:i64=c.query_row("SELECT count(*) FROM relay_changes",[],|r|r.get(0)).unwrap();
        assert_eq!(count,2);
        let integrity:String=c.query_row("PRAGMA integrity_check",[],|r|r.get(0)).unwrap();
        assert_eq!(integrity,"ok");
    }
    #[tokio::test]
    async fn database_writer_lock_never_acknowledges_partial_append(){
        let (_dir,relay)=fixture();let app=relay.clone().router();
        let lock=relay.connect().unwrap();lock.execute_batch("BEGIN IMMEDIATE").unwrap();
        let wire=seal_note(A,DA,1,&sa(),NOTE);
        let (s,_)=request(app.clone(),Method::POST,uri(A),Some(TA),wire.clone()).await;
        assert_eq!(s,StatusCode::INTERNAL_SERVER_ERROR);
        lock.execute_batch("ROLLBACK").unwrap();drop(lock);
        let count:i64=relay.connect().unwrap().query_row("SELECT count(*) FROM relay_changes",[],|r|r.get(0)).unwrap();
        assert_eq!(count,0);
        let(s,j)=request(app,Method::POST,uri(A),Some(TA),wire).await;
        assert_eq!(s,StatusCode::CREATED);assert_eq!(j["cursor"],1);
    }

    fn e2e_relay(graph:[u8;16])->(TempDir,Relay){
        let dir=tempfile::tempdir().unwrap();
        let relay=Relay::create(&dir.path().join("relay.sqlite3")).unwrap();
        let c=relay.connect().unwrap();
        c.execute("INSERT INTO relay_graphs(graph,epoch) VALUES(?1,1)",[graph.as_slice()]).unwrap();
        for (device,token,sign) in [(DA,TA,sa()),(DB,TB,sb())]{
            c.execute("INSERT INTO relay_devices VALUES(?1,?2,?3,?4,1)",
                params![graph.as_slice(),device.as_slice(),token_hash(&token).as_slice(),sign.verifying_key().to_bytes().as_slice()]).unwrap();
        }
        drop(c);(dir,relay)
    }
    fn seal_change(change:&graph_core::synthetic_sync::SyntheticChange,device:[u8;16],signer:&SigningKey)->Vec<u8>{
        let meta=Metadata{scope:scope(*change.graph.as_bytes(),device),batch:*change.id.as_bytes()};
        seal(meta,&KEY,signer,&change.encode().unwrap()).unwrap()
    }
    fn authenticate_change(wire:&[u8],graph:[u8;16],device:[u8;16],signer:&SigningKey)
        ->graph_core::synthetic_sync::SyntheticChange{
        let (meta,plain)=open(wire,scope(graph,device),&KEY,&signer.verifying_key()).unwrap();
        let change=graph_core::sync_mutation::BlockTextMutation::decode_authenticated(&plain,
            meta.scope.graph,meta.batch).unwrap();
        assert_eq!(*change.graph.as_bytes(),meta.scope.graph);
        assert_eq!(*change.id.as_bytes(),meta.batch);
        change
    }
    #[tokio::test]
    async fn sync_e2e_real_core_sealed_outbox_http_relay_and_atomic_receiver(){
        use graph_core::synthetic_sync::{SyntheticPair,SyntheticDelivery};
        let pair=SyntheticPair::create().unwrap();
        let graph=*pair.a.graph_id().as_bytes();
        let original=pair.a.text().unwrap();
        assert_eq!(pair.b.text().unwrap(),original);
        let change=pair.a.change("Synthetic integrated · متن نهایی").unwrap();
        let wire=seal_change(&change,DA,&sa());
        assert!(pair.a.save_sealed(&change,&wire,true).is_err());
        assert_eq!(pair.a.text().unwrap(),original);
        assert!(pair.a.pending().unwrap().is_empty());
        pair.a.save_sealed(&change,&wire,false).unwrap();
        assert_eq!(pair.a.pending().unwrap(),vec![(change.id,wire.clone())]);
        let (dir,relay)=e2e_relay(graph);
        // Ignore the first acknowledgement, reopen the actual store, then retry
        // bytes read from Core's durable outbox, not another seal() call.
        let pending=pair.a.pending().unwrap()[0].1.clone();
        let listener=TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr=listener.local_addr().unwrap();let app=relay.router();
        let server=tokio::spawn(async move{axum::serve(listener,app).await.unwrap();});
        let mut stream=TcpStream::connect(addr).await.unwrap();
        let header=format!("POST {} HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer {}\r\nContent-Type: application/octet-stream\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",uri(graph),hex(&TA),pending.len());
        stream.write_all(header.as_bytes()).await.unwrap();stream.write_all(&pending).await.unwrap();
        let mut ignored_ack=vec![];
        tokio::time::timeout(Duration::from_secs(5),stream.read_to_end(&mut ignored_ack)).await.unwrap().unwrap();
        assert!(ignored_ack.starts_with(b"HTTP/1.1 201"));
        // Test client deliberately does not record this receipt.
        server.abort();let _=server.await;
        let relay=Relay::reopen(&dir.path().join("relay.sqlite3")).unwrap();
        let (s,j)=request(relay.clone().router(),Method::POST,uri(graph),Some(TA),pair.a.pending().unwrap()[0].1.clone()).await;
        assert_eq!(s,StatusCode::OK);
        let receipt:Receipt=serde_json::from_value(j).unwrap();
        assert!(receipt.duplicate);assert_eq!(receipt.cursor,1);
        assert!(pair.a.acknowledge(change.id,b"wrong envelope",receipt.cursor).is_err());
        pair.a.acknowledge(change.id,&wire,receipt.cursor).unwrap();
        pair.a.acknowledge(change.id,&wire,receipt.cursor).unwrap();
        assert!(pair.a.pending().unwrap().is_empty());
        let(s,j)=request(relay.router(),Method::GET,uri(graph),Some(TB),vec![]).await;
        assert_eq!(s,StatusCode::OK);
        let page:Pull=serde_json::from_value(j).unwrap();
        assert_eq!(page.items.len(),1);
        let pulled=STANDARD.decode(&page.items[0].envelope).unwrap();
        assert_eq!(pulled,wire); let decoded=authenticate_change(&pulled,graph,DA,&sa());
        assert_eq!(decoded,change);
        assert!(pair.b.receive_authenticated(&decoded,&pulled,true).is_err());
        assert_eq!(pair.b.text().unwrap(),original);
        assert_eq!(pair.b.inbox(change.id).unwrap(),Some((wire.clone(),"pending".into())));
        assert_eq!(pair.b.receive_authenticated(&decoded,&pulled,false).unwrap(),SyntheticDelivery::Applied);
        assert_eq!(pair.b.receive_authenticated(&decoded,&pulled,false).unwrap(),SyntheticDelivery::Duplicate);
        assert_eq!(pair.b.inbox(change.id).unwrap(),None);
        assert_eq!(pair.a.block_id(),pair.b.block_id());
        assert_eq!(pair.a.head().unwrap(),pair.b.head().unwrap());
        assert_eq!(pair.a.text().unwrap(),pair.b.text().unwrap());
        assert_eq!(pair.b.text().unwrap(),change.after);
    }
    #[tokio::test]
    async fn sync_e2e_offline_concurrent_ciphertext_retained_on_both_real_graphs(){
        use graph_core::synthetic_sync::{SyntheticPair,SyntheticDelivery};
        let pair=SyntheticPair::create().unwrap();
        let graph=*pair.a.graph_id().as_bytes();
        let a=pair.a.change("Offline A · الف").unwrap();
        let b=pair.b.change("Offline B · ب").unwrap();
        let wa=seal_change(&a,DA,&sa());let wb=seal_change(&b,DB,&sb());
        pair.a.save_sealed(&a,&wa,false).unwrap();pair.b.save_sealed(&b,&wb,false).unwrap();
        let (_dir,relay)=e2e_relay(graph);let app=relay.router();
        let (x,y)=tokio::join!(
            request(app.clone(),Method::POST,uri(graph),Some(TA),wa.clone()),
            request(app.clone(),Method::POST,uri(graph),Some(TB),wb.clone())
        );
        assert_eq!(x.0,StatusCode::CREATED);assert_eq!(y.0,StatusCode::CREATED);
        let(s,j)=request(app.clone(),Method::GET,uri(graph),Some(TA),vec![]).await;
        assert_eq!(s,StatusCode::OK);let page:Pull=serde_json::from_value(j).unwrap();assert_eq!(page.items.len(),2);
        let received:Vec<Vec<u8>>=page.items.iter().map(|p|STANDARD.decode(&p.envelope).unwrap()).collect();
        assert!(received.contains(&wa)&&received.contains(&wb));
        let peer=received.iter().find(|w|w.as_slice()==wb.as_slice()).unwrap();
        let decoded=authenticate_change(peer,graph,DB,&sb());
        assert_eq!(pair.a.receive_authenticated(&decoded,peer,false).unwrap(),SyntheticDelivery::Conflict);
        let(s,j)=request(app,Method::GET,uri(graph),Some(TB),vec![]).await;
        assert_eq!(s,StatusCode::OK);let page:Pull=serde_json::from_value(j).unwrap();
        let incoming:Vec<Vec<u8>>=page.items.iter().map(|p|STANDARD.decode(&p.envelope).unwrap()).collect();
        let peer=incoming.iter().find(|w|w.as_slice()==wa.as_slice()).unwrap();
        let decoded=authenticate_change(peer,graph,DA,&sa());
        assert_eq!(pair.b.receive_authenticated(&decoded,peer,false).unwrap(),SyntheticDelivery::Conflict);
        assert_eq!(pair.a.text().unwrap(),a.after);assert_eq!(pair.b.text().unwrap(),b.after);
        assert_eq!(pair.a.inbox(b.id).unwrap(),Some((wb,"conflict".into())));
        assert_eq!(pair.b.inbox(a.id).unwrap(),Some((wa,"conflict".into())));
    }

    use graph_core::synthetic_sync::AuthenticatedPage;

    fn open_page(wire: &[u8], graph: [u8; 16]) -> graph_core::Result<AuthenticatedPage<'_>> {
        AuthenticatedPage::open(wire, |bytes| {
            let (header, plaintext) = open(bytes, scope(graph, DA), &KEY, &sa().verifying_key())
                .map_err(|_| graph_core::Error::Invalid("failed envelope authentication".into()))?;
            Ok((header.scope.graph, header.batch, plaintext))
        })
    }

    #[tokio::test]
    async fn sync_e2e_create_page_exact_ciphertext_reopen_and_retry() {
        use graph_core::synthetic_sync::{SyntheticDelivery::*, SyntheticPair};
        let pair = SyntheticPair::create().unwrap();
        let graph = *pair.a.graph_id().as_bytes();
        let mut c = pair.a.page_change("  Cafe\u{301} · نمونه  ", "First root · متن").unwrap();
        assert_eq!(c.title, "Café · نمونه");
        c.created_at = 1_680_000_123; // Deliberately different from either device clock.
        let meta = Metadata { scope: scope(graph, DA), batch: *c.id.as_bytes() };
        let wire = seal(meta, &KEY, &sa(), &c.encode().unwrap()).unwrap();
        let local = open_page(&wire, graph).unwrap();
        assert!(pair.a.save_page_sealed(&local, true).is_err());
        assert!(!pair.a.has_page_root(&c).unwrap());
        assert_eq!(pair.a.head().unwrap(), None);
        assert!(pair.a.pending().unwrap().is_empty());
        assert_eq!(pair.a.save_page_sealed(&local, false).unwrap(), Applied);
        assert_eq!(pair.a.save_page_sealed(&local, false).unwrap(), Duplicate);
        assert!(pair.a.has_page_root(&c).unwrap());
        assert_eq!(pair.a.pending().unwrap(), vec![(c.id, wire.clone())]);

        let (dir, relay) = e2e_relay(graph);
        let post = |app, bytes| request(app, Method::POST, uri(graph), Some(TA), bytes);
        assert_eq!(post(relay.router(), pair.a.pending().unwrap().remove(0).1).await.0, StatusCode::CREATED);
        let relay = Relay::reopen(&dir.path().join("relay.sqlite3")).unwrap();
        let app = relay.clone().router();
        let (status, ack) = post(app.clone(), pair.a.pending().unwrap().remove(0).1).await;
        assert_eq!(status, StatusCode::OK);
        let receipt: Receipt = serde_json::from_value(ack).unwrap();
        assert!(receipt.duplicate);
        assert_eq!(receipt.cursor, 1);
        // Deliberate ID reuse with validly signed, different ciphertext.
        let mut changed = c.clone();
        changed.content.push('!');
        let other = seal(meta, &KEY, &sa(), &changed.encode().unwrap()).unwrap();
        let altered = open_page(&other, graph).unwrap();
        assert!(pair.a.save_page_sealed(&altered, false).is_err());
        assert!(pair.a.acknowledge(c.id, &other, receipt.cursor).is_err());
        assert_eq!(post(app.clone(), other.clone()).await.0, StatusCode::CONFLICT);
        pair.a.acknowledge(c.id, &wire, receipt.cursor).unwrap();
        assert!(pair.a.pending().unwrap().is_empty());

        let stored: Vec<u8> = relay.connect().unwrap().query_row(
            "SELECT envelope FROM relay_changes", [], |r| r.get(0)).unwrap();
        assert_eq!(stored, wire);
        for value in [&c.title, &c.content] {
            assert!(!stored.windows(value.len()).any(|w| w == value.as_bytes()));
        }
        let (status, json) = request(app, Method::GET, uri(graph), Some(TB), vec![]).await;
        assert_eq!(status, StatusCode::OK);
        let pull: Pull = serde_json::from_value(json).unwrap();
        assert_eq!(pull.items.len(), 1);
        let pulled = STANDARD.decode(&pull.items[0].envelope).unwrap();
        assert_eq!(pulled, wire);
        let remote = open_page(&pulled, graph).unwrap();
        assert!(pair.b.receive_page_authenticated(&remote, true).is_err());
        assert!(!pair.b.has_page_root(&c).unwrap());
        assert_eq!(pair.b.head().unwrap(), None);
        assert!(pair.b.receive_page_authenticated(&altered, false).is_err());
        assert_eq!(pair.b.inbox(c.id).unwrap(), Some((wire.clone(), "pending".into())));
        assert_eq!(pair.b.receive_page_authenticated(&remote, false).unwrap(), Applied);
        assert_eq!(pair.b.receive_page_authenticated(&remote, false).unwrap(), Duplicate);
        assert!(pair.b.receive_page_authenticated(&altered, false).is_err());
        assert_eq!(pair.b.inbox(c.id).unwrap(), None);
        assert!(pair.b.pending().unwrap().is_empty());
        for peer in [&pair.a, &pair.b] {
            assert_eq!(peer.head().unwrap(), Some(c.id));
            assert!(peer.has_page_root(&c).unwrap());
        }
    }

    #[test]
    fn sync_e2e_create_rejects_signed_wrong_scope_and_malformed_payload() {
        use graph_core::synthetic_sync::SyntheticPair;
        let pair = SyntheticPair::create().unwrap();
        let c = pair.a.page_change("Scope", "fixture").unwrap();
        let graph = *c.graph.as_bytes();
        let meta = Metadata { scope: scope(graph, DA), batch: *c.id.as_bytes() };
        let raw = String::from_utf8(c.encode().unwrap()).unwrap();
        for bad in [
            raw.replace("create_page", "unknown"),
            raw.replace(&c.id.to_string(), "00000000-0000-4000-8000-000000000001"),
            raw.replace(&c.graph.to_string(), "00000000-0000-4000-8000-000000000002"),
            raw.replace("\"title\":", "\"extra\":1,\"title\":"),
            raw.replace("fixture", "[[2027-01-01]]"),
            raw[..raw.len()-1].to_owned(),
        ] {
            assert_ne!(bad, raw);
            let wire = seal(meta, &KEY, &sa(), bad.as_bytes()).unwrap();
            assert!(open_page(&wire, graph).is_err());
        }
        let wire = seal(meta, &KEY, &sa(), raw.as_bytes()).unwrap();
        assert!(open_page(&wire, B).is_err());
        let other = SyntheticPair::create().unwrap();
        let event = open_page(&wire, graph).unwrap();
        assert!(other.b.receive_page_authenticated(&event, false).is_err());
        assert!(other.a.save_page_sealed(&event, false).is_err());
        assert_eq!(other.b.inbox(c.id).unwrap(), None);
        assert_eq!(other.a.head().unwrap(), None);
    }
}
