mod devices;
mod groups;
mod store;
use anyhow::{ensure,Result};
use argon2::{Argon2,PasswordHasher,PasswordVerifier,PasswordHash,password_hash::SaltString};
use axum::{Router,extract::{State,DefaultBodyLimit},routing::post,Json};
use base64::{Engine,engine::general_purpose::STANDARD as B64};
use rand::{rngs::OsRng,Rng,RngCore,seq::SliceRandom};
use rusqlite::{params,OptionalExtension};
use serde_json::{Value as V,json};
use sha2::{Digest,Sha256};
use std::{sync::{Arc,Mutex},time::{UNIX_EPOCH,SystemTime,Duration},path::PathBuf,io::IsTerminal};
use store::Store;
const LIFE:i64=48*3600;
const PERM:i64=253402300799;
type Shared=Arc<Mutex<App>>;
struct App{store:Store,minute:i64,attempts:u32,dummy:String}
fn now()->i64{SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_secs() as i64}
fn valid_id(s:&str)->bool{s.len()==32&&s.bytes().all(|b|b.is_ascii_hexdigit()&&!b.is_ascii_uppercase())}
fn random()->[u8;32]{let mut b=[0;32];OsRng.fill_bytes(&mut b);b}
fn digest(t:&str)->String{hex::encode(Sha256::digest(t.as_bytes()))}
fn hash(p:&str)->Result<String>{
    Argon2::default().hash_password(p.as_bytes(),&SaltString::generate(&mut OsRng))
        .map(|h|h.to_string()).map_err(|_|anyhow::anyhow!("argon2"))
}
fn credential(n:usize)->String{
    let sets:[&[u8];4]=[b"ABCDEFGHJKLMNPQRSTUVWXYZ",b"abcdefghijkmnopqrstuvwxyz",b"23456789",b"!@%+_-."];
    let pool=sets.concat();
    let mut b:Vec<u8>=sets.iter().map(|s|*s.choose(&mut OsRng).unwrap()).collect();
    while b.len()<n{b.push(pool[OsRng.gen_range(0..pool.len())]);}
    b.shuffle(&mut OsRng);
    let mut result=String::from_utf8(b).unwrap();
    if n>=36 {result.push(*['🌙','🌿','🦋','🍀','⭐','🌊','🌸','🐋'].choose(&mut OsRng).unwrap());}
    result
}
fn create(s:&Store,nick:&str,master:bool)->Result<V>{
    ensure!(!nick.trim().is_empty() && nick.chars().count()<=36 && !nick.chars().any(char::is_control));
    let user=credential(20);let pass=credential(36);
    s.db.execute("INSERT INTO users(name,pass,nickname,master,share) VALUES(?1,?2,?3,?4,?5)",
        params![user,hash(&pass)?,nick.trim(),master,B64.encode(random())])?;
    Ok(json!({"user":user,"pass":pass}))
}
fn err(code:&str)->V{json!({"error":code})}
fn field<'a>(v:&'a V,k:&str)->&'a str{v[k].as_str().unwrap_or("")}
fn blocked(t:i64)->V{err(if t==PERM{"permanent"}else{"temporary"})}
fn until(mode:&str,n:i64,t:i64)->Option<i64>{
    match mode{
        "lift"=>Some(0),"forever"=>Some(PERM),
        "hours" if (1..=8760).contains(&n)=>Some(t+n*3600),
        "days" if (1..=365).contains(&n)=>Some(t+n*86400),_=>None
    }
}
impl App{
    fn run(&mut self,v:V,t:i64)->Result<V>{
        let s=&self.store;let db=&s.db;
        let op=field(&v,"op");let target=field(&v,"target");let id=field(&v,"id");
        if op=="login"{
            if self.minute!=t/60{self.attempts=0;self.minute=t/60;}
            self.attempts+=1;
            if self.attempts>30{return Ok(err("slow"))}
            let user=field(&v,"user");let pass=field(&v,"pass");
            if user.len()>64 || pass.len()>128{return Ok(err("auth"))}
            let record=db.query_row("SELECT pass,until_ts FROM users WHERE name=?1",[user],|r|Ok((r.get::<_,String>(0)?,r.get::<_,i64>(1)?))).optional()?;
            let raw=record.as_ref().map(|r|r.0.as_str()).unwrap_or(&self.dummy);
            let valid=PasswordHash::new(raw).ok().map(|h|Argon2::default().verify_password(pass.as_bytes(),&h).is_ok()).unwrap_or(false);
            if !valid || record.is_none(){return Ok(err("auth"))}
            let banned=record.unwrap().1;
            if banned>t{return Ok(blocked(banned))}
            return devices::login(db,&v,user,t)
        }
        if op=="poll"{return devices::poll(db,field(&v,"wake"),t)}
        let tok=field(&v,"token");
        if tok.len()!=64{return Ok(err("session"))}
        let account=db.query_row("SELECT u.name,u.master,u.until_ts,k.pub,u.share,u.nickname,d.id,d.primary_device FROM users u JOIN devices d ON d.account=u.name JOIN device_keys k ON d.id=k.device WHERE d.session=?1 AND d.expiry>?2",params![digest(tok),t],|r|Ok((r.get::<_,String>(0)?,r.get::<_,bool>(1)?,r.get::<_,i64>(2)?,r.get::<_,Option<String>>(3)?,r.get::<_,String>(4)?,r.get::<_,String>(5)?,r.get::<_,String>(6)?,r.get::<_,bool>(7)?))).optional()?;
        let Some((me,master,ban,key,share,nick,dev,primary))=account else{return Ok(err("session"))};
        if op=="logout"{db.execute("UPDATE devices SET session=NULL,wake=NULL WHERE id=?1",[&dev])?;return Ok(json!({}))}
        if ban>t{return Ok(blocked(ban))}
        if op=="unlock"{let ice=std::env::var("EG_ICE_JSON").ok().and_then(|s|serde_json::from_str::<V>(&s).ok()).filter(|v|v.is_array()).unwrap_or_else(||json!([]));return Ok(json!({"device":dev,"ice":ice,"share":share,"pub":key.unwrap_or_default(),"master":master,"nick":nick}))}
        if op=="bind"&&key.is_none(){
            let k=field(&v,"pub");
            if k.len()!=88 || !B64.decode(k).is_ok_and(|b|b.len()==65&&b[0]==4){return Ok(err("key"))}
            db.execute("UPDATE device_keys SET pub=?1 WHERE device=?2 AND pub IS NULL",params![k,dev])?;
            db.execute("UPDATE users SET pub=?1 WHERE name=?2 AND pub IS NULL",params![k,me])?;
            return Ok(json!({}))
        }
        if key.is_none(){return Ok(err("key"))}
        match op{
            "devices"|"revoke"|"watch"|"unwatch"=>devices::manage(db,&v,&me,&dev,primary,t),
            "group"=>groups::change(db,&v,&me,t),
            "handle"=>{
                let Some(raw)=v["handle"].as_str() else{return Ok(err("invalid_handle"))};
                let raw=raw.trim();
                if raw.is_empty(){
                    db.execute("DELETE FROM handles WHERE account=?1",[&me])?;
                    return Ok(json!({"handle":""}))
                }
                let h=raw.strip_prefix('@').unwrap_or(raw).to_ascii_lowercase();
                if !(4..=32).contains(&h.len()) || !h.as_bytes()[0].is_ascii_alphabetic()
                    || !h.bytes().all(|c|c.is_ascii_alphanumeric() || c==b'_')
                    || matches!(h.as_str(),"admin"|"master"|"support"|"system"|"empathygram"|"telegram"){
                    return Ok(err("invalid_handle"))
                }
                let n=db.execute("INSERT OR IGNORE INTO handles(account,handle) VALUES(?1,?2)
                    ON CONFLICT(account) DO UPDATE SET handle=excluded.handle
                    WHERE NOT EXISTS (SELECT 1 FROM handles WHERE handle=?2 AND account<>?1)",params![me,h])?;
                if n==0{return Ok(err("taken"))}
                Ok(json!({"handle":h}))
            }
            "profile"=>{
                let name=field(&v,"nick").trim();
                if name.is_empty() || name.chars().count()>36 || name.chars().any(char::is_control) {return Ok(err("invalid"))}
                db.execute("UPDATE users SET nickname=?1 WHERE name=?2",params![name,me])?;
                Ok(json!({"nick":name}))
            }
            "create" if master=>create(s,field(&v,"nick"),false),
            "ban" if master=>{
                let Some(end)=until(field(&v,"mode"),v["amount"].as_i64().unwrap_or(0),t) else{return Ok(err("duration"))};
                let count=db.execute("UPDATE users SET until_ts=?1 WHERE name=?2 AND master=0",params![end,target])?;
                if count!=1{return Ok(err("denied"))}
                Ok(json!({"until":end}))
            }
            "sync"=>{
                let mut users=vec![];let mut inbox=vec![];
                let mut q=db.prepare("SELECT name,nickname,coalesce(pub,''),until_ts,coalesce(h.handle,'') FROM users LEFT JOIN handles h ON h.account=users.name WHERE name<>?1 ORDER BY nickname")?;
                let mut rows=q.query([&me])?;
                while let Some(r)=rows.next()?{
                    let end:i64=r.get(3)?;
                    let account=r.get::<_,String>(0)?;
                    let keys=devices::directory(db,&account)?;
                    let first=keys.first().map(|k|field(k,"pub")).unwrap_or_default();
                    users.push(json!({"user":account,"nick":r.get::<_,String>(1)?,"pub":first,"keys":keys,
                        "handle":r.get::<_,String>(4)?,"ban":if end==PERM{"permanent"}else if end>t{"temporary"}else{""}}));
                }
                let mut q=db.prepare("SELECT m.id,m.sender,m.kind,m.dest,w.source,w.wrapped FROM mail m JOIN delivery d ON m.id=d.envelope JOIN wrapped_keys w ON w.envelope=m.id AND w.device=d.device WHERE d.device=?1 AND m.expires>?2 ORDER BY (kind='rtc') DESC,m.created,m.rowid LIMIT 1000")?;
                let mut rows=q.query(params![dev,t])?;
                while let Some(r)=rows.next()?{
                    inbox.push(json!({"id":r.get::<_,String>(0)?,"sender":r.get::<_,String>(1)?,"kind":r.get::<_,String>(2)?,"dest":r.get::<_,String>(3)?,"source":r.get::<_,String>(4)?,"wrap":r.get::<_,String>(5)?}));
                }
                let handle=db.query_row("SELECT handle FROM handles WHERE account=?1",[&me],|r|r.get::<_,String>(0)).optional()?.unwrap_or_default();
                Ok(json!({"handle":handle,"own":devices::directory(db,&me)?,"device":dev,"users":users,"mail":inbox,"rooms":groups::list(db,&me)?,"nick":nick}))
            }
            "send"=>{
                let kind=field(&v,"kind");
                if !groups::allowed(db,&v,&me,target)?{return Ok(err("stale"))}
                let mirror=v["mirror"]==true&&matches!(kind,"text"|"file");
                let mut receivers=devices::directory(db,target)?;
                if receivers.is_empty(){return Ok(err("unavailable"))}
                if mirror{receivers.extend(devices::directory(db,&me)?.into_iter().filter(|k|field(k,"id")!=dev));}
                let Some(wraps)=v["wraps"].as_object() else{return Ok(err("upgrade"))};
                if receivers.len()!=wraps.len()||receivers.iter().any(|k|
                    !B64.decode(field(&v["wraps"],field(k,"id"))).is_ok_and(|bytes|bytes.len()==60)){
                    return Ok(err("stale"))
                }
                let body=B64.decode(field(&v,"body"))?;
                let status=s.send(id,&me,target,kind,t,&body)?;
                if status!="ok"{return Ok(err(status))}
                let tx=db.unchecked_transaction()?;
                for receiver in receivers{
                    let dest=field(&receiver,"id");
                    tx.execute("INSERT INTO delivery VALUES(?1,?2)",params![id,dest])?;
                    tx.execute("INSERT INTO wrapped_keys VALUES(?1,?2,?3,?4)",params![id,dest,dev,field(&v["wraps"],dest)])?;
                }
                tx.commit()?;
                Ok(json!({}))
            }
            "fetch"|"ack"=>{
                let dest:Option<String>=db.query_row("SELECT m.dest FROM mail m JOIN delivery d ON m.id=d.envelope WHERE m.id=?1 AND d.device=?2",params![id,dev],|r|r.get(0)).optional()?;
                let Some(dest)=dest else{return Ok(err("gone"))};
                if op=="fetch"{return match s.fetch(id,&dest,t)?{Some(b)=>Ok(json!({"body":B64.encode(b)})),None=>Ok(err("gone"))}}
                db.execute("DELETE FROM delivery WHERE device=?1 AND envelope=?2",params![dev,id])?;
                if !db.query_row("SELECT EXISTS(SELECT 1 FROM delivery WHERE envelope=?1)",[id],|r|r.get::<_,bool>(0))?{s.ack(id,&dest)?;}
                Ok(json!({}))
            }
            _=>Ok(err("denied"))
        }
    }
}
async fn api(State(state):State<Shared>,Json(v):Json<V>)->Json<V>{
    let r=tokio::task::spawn_blocking(move||{
        state.lock().map_err(|_|anyhow::anyhow!("lock"))?.run(v,now())
    }).await;
    Json(match r{Ok(Ok(v))=>v,_=>err("invalid")})
}
#[tokio::main(worker_threads=2)]
async fn main()->Result<()>{
    let root=PathBuf::from(std::env::var("EG_DATA").unwrap_or_else(|_|"data".into()));
    let store=Store::open(&root)?;
    match std::env::args().nth(1).as_deref(){
        Some("init")=>{
            ensure!(std::io::stdout().is_terminal(),"init requires an interactive terminal");
            ensure!(store.db.query_row("SELECT COUNT(*) FROM users WHERE master=1",[],|r|r.get::<_,i64>(0))?==0,"master exists");
            let info=create(&store,"Master",true)?;
            println!("User: {}\nPassword: {}",field(&info,"user"),field(&info,"pass"));return Ok(())
        }
        Some("serve")=>(),_=>anyhow::bail!("use init or serve")
    }
    store.collect(now())?;
    let state=Arc::new(Mutex::new(App{store,minute:0,attempts:0,dummy:hash(&credential(36))?}));
    let jobs=state.clone();
    tokio::spawn(async move{
        loop{
            tokio::time::sleep(Duration::from_secs(15)).await;
            let j=jobs.clone();
            let ok=tokio::task::spawn_blocking(move||j.lock().is_ok_and(|a|a.store.collect(now()).is_ok())).await;
            if !matches!(ok,Ok(true)){eprintln!("retention job failed");}
        }
    });
    let routes=Router::new().route("/v1",post(api))
        .layer(DefaultBodyLimit::max(4_300_000))
        .layer(tower::limit::ConcurrencyLimitLayer::new(6)).with_state(state);
    let socket=tokio::net::TcpListener::bind("127.0.0.1:8787").await?;
    axum::serve(socket,routes).await?;
    Ok(())
}
#[cfg(test)]
mod tests{
    use super::*;
    #[test] fn permissions_and_session(){
        let tmp=tempfile::tempdir().unwrap();
        let mut app=App{store:Store::open(tmp.path()).unwrap(),minute:0,attempts:0,dummy:hash("unused").unwrap()};
        let a=create(&app.store,"admin",true).unwrap();
        assert!(create(&app.store,"second",true).is_err());
        let login=|a:&V|json!({"op":"login","api":6,"proof":hex::encode(random()),"user":a["user"],"pass":a["pass"]});
        let access=app.run(login(&a),100).unwrap();
        let tok=&access["token"];
        let mut pk=[1u8;65];pk[0]=4;
        let bind=|token:&V|{let mut point=pk;point[1..33].copy_from_slice(&random());json!({"op":"bind","token":token,"pub":B64.encode(point)})};
        assert_eq!(app.run(bind(tok),101).unwrap(),json!({}));
        let b=app.run(json!({"op":"create","token":tok,"nick":"user"}),102).unwrap();
        let user=app.run(login(&b),102).unwrap();
        app.run(bind(&user["token"]),103).unwrap();
        let ban=|token:&V,mode:&str|json!({"op":"ban","target":b["user"],"mode":mode,"amount":1,"token":token});
        assert_eq!(app.run(ban(&user["token"],"days"),104).unwrap(),err("denied"));
        app.run(ban(tok,"hours"),104).unwrap();
        let sync=json!({"op":"sync","token":user["token"]});
        assert_eq!(app.run(sync.clone(),3703).unwrap(),err("temporary"));
        assert!(app.run(sync.clone(),3704).unwrap()["users"].is_array());
        app.run(ban(tok,"forever"),3705).unwrap();
        assert_eq!(app.run(sync.clone(),3706).unwrap(),err("permanent"));
        assert_eq!(app.run(sync,102+LIFE).unwrap(),err("session"));
    }
}
