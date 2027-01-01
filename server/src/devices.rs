use super::*;
use rusqlite::Connection;
pub fn valid_secret(v:&str)->bool{v.len()==64&&v.bytes().all(|c|c.is_ascii_hexdigit())}
pub fn login(db:&Connection,v:&V,user:&str,t:i64)->Result<V>{
    let proof=field(v,"proof");
    if v["api"]!=6{return Ok(err("upgrade"))}
    if !valid_secret(proof){return Ok(err("device"))}
    let id=digest(proof);
    let primary=db.query_row("SELECT primary_device FROM devices WHERE account=?1 AND id=?2",params![user,id],|r|r.get::<_,bool>(0)).optional()?;
    let token=hex::encode(random());
    let label:String=field(v,"label").chars().filter(|c|!c.is_control()).take(40).collect();
    let tx=db.unchecked_transaction()?;
    if primary.is_none(){
        let count:i64=tx.query_row("SELECT count(*) FROM devices WHERE account=?1",[user],|r|r.get(0))?;
        if count>=4{
            // A new password-authenticated installation replaces the oldest session.
            tx.execute("DELETE FROM devices WHERE id=(SELECT id FROM devices WHERE account=?1 ORDER BY expiry<=?2 DESC,last_login,rowid LIMIT 1)",params![user,t])?;
        }
        tx.execute("INSERT INTO devices(id,account,label,primary_device,expiry,last_login) VALUES(?1,?2,?3,0,0,?4)",params![id,user,label,t])?;
    }
    tx.execute("INSERT OR IGNORE INTO device_keys(device) VALUES(?1)",[&id])?;
    tx.execute("DELETE FROM links WHERE account=?1",[user])?;
    tx.execute("UPDATE devices SET session=?1,expiry=?2,last_login=?3,wake=NULL WHERE account=?4 AND id=?5",params![digest(&token),t+LIFE,t,user,id])?;
    tx.commit()?;
    Ok(json!({"token":token,"expires":t+LIFE}))
}
pub fn poll(db:&Connection,key:&str,t:i64)->Result<V>{
    if !valid_secret(key){return Ok(err("session"))}
    let device:Option<String>=db.query_row("SELECT d.id FROM devices d JOIN users u ON d.account=u.name WHERE d.wake=?1 AND d.expiry>?2 AND u.until_ts<=?2",params![digest(key),t],|r|r.get(0)).optional()?;
    let Some(dev)=device else{return Ok(err("session"))};
    let latest=db.query_row("SELECT m.id,m.kind FROM delivery d JOIN mail m ON d.envelope=m.id JOIN devices x ON d.device=x.id WHERE d.device=?1 AND m.dest=x.account AND m.expires>?2 AND m.kind IN ('text','file','rtc') ORDER BY (m.kind='rtc') DESC,m.created DESC,m.rowid DESC LIMIT 1",params![dev,t],|r|Ok((r.get::<_,String>(0)?,r.get::<_,String>(1)?))).optional()?;
    Ok(match latest{None=>json!({}),Some((id,k))=>json!({"event":digest(&id),"call":k=="rtc"})})
}
pub fn manage(db:&Connection,v:&V,me:&str,dev:&str,primary:bool,t:i64)->Result<V>{
    match field(v,"op"){
        "watch"=>{
            let wake=hex::encode(random());
            db.execute("UPDATE devices SET wake=?1 WHERE id=?2",params![digest(&wake),dev])?;
            Ok(json!({"wake":wake}))
        }
        "unwatch"=>{db.execute("UPDATE devices SET wake=NULL WHERE id=?1",[dev])?;Ok(json!({}))}
        "devices"=>{
            let mut list=vec![];
            let mut q=db.prepare("SELECT id,label,primary_device,last_login FROM devices WHERE account=?1 ORDER BY primary_device DESC,last_login DESC")?;
            let mut rows=q.query([me])?;
            while let Some(row)=rows.next()?{
                let id:String=row.get(0)?;
                list.push(json!({"current":id==dev,"id":id,"label":row.get::<_,String>(1)?,"primary":row.get::<_,bool>(2)?,"time":row.get::<_,i64>(3)?}));
            }
            Ok(json!({"primary":primary,"list":list}))
        }
        "revoke"=>{
            let tx=db.unchecked_transaction()?;
            if tx.execute("DELETE FROM devices WHERE id=?1 AND account=?2 AND id<>?3",params![field(v,"id"),me,dev])?!=1{return Ok(err("denied"))}
            tx.execute("DELETE FROM links WHERE account=?1",[me])?;
            tx.commit()?;Ok(json!({}))
        }
        _=>Ok(err("denied"))
    }
}

pub fn directory(db:&Connection,account:&str)->Result<Vec<V>>{
    let mut q=db.prepare("SELECT d.id,k.pub FROM devices d JOIN device_keys k ON k.device=d.id WHERE d.account=?1 AND k.pub IS NOT NULL ORDER BY d.id")?;
    let mut rows=q.query([account])?;
    let mut out=Vec::new();
    while let Some(r)=rows.next()?{out.push(json!({"id":r.get::<_,String>(0)?,"pub":r.get::<_,String>(1)?}));}
    Ok(out)
}
