use super::*;
use rusqlite::Connection;
pub fn valid_secret(v:&str)->bool{v.len()==64&&v.bytes().all(|c|c.is_ascii_hexdigit())}
pub fn login(db:&Connection,v:&V,user:&str,t:i64)->Result<V>{
    let proof=field(v,"proof");
    let ticket=field(v,"ticket");
    if !ticket.is_empty(){
        let bundle:Option<String>=db.query_row("SELECT bundle FROM links WHERE account=?1 AND ticket=?2 AND expiry>?3",params![user,ticket,t],|r|r.get(0)).optional()?;
        return Ok(match bundle{Some(data)=>json!({"bundle":data}),None=>err("pair")})
    }
    if !valid_secret(proof){return Ok(err("device"))}
    let id=digest(proof);
    let primary=db.query_row("SELECT primary_device FROM devices WHERE account=?1 AND id=?2",params![user,id],|r|r.get::<_,bool>(0)).optional()?;
    let token=hex::encode(random());
    let label:String=field(v,"label").chars().filter(|c|!c.is_control()).take(40).collect();
    let tx=db.unchecked_transaction()?;
    if primary.is_none(){
        let count:i64=tx.query_row("SELECT count(*) FROM devices WHERE account=?1",[user],|r|r.get(0))?;
        if count==0 {
            if tx.query_row("SELECT pub IS NOT NULL FROM users WHERE name=?1",[user],|r|r.get::<_,bool>(0))?{return Ok(err("device"))}
        }else if count>=4||tx.execute("DELETE FROM links WHERE account=?1 AND proof=?2 AND expiry>?3",params![user,id,t])?!=1{
            return Ok(err("device"))
        }
        tx.execute("INSERT INTO devices(id,account,label,primary_device,expiry,last_login) VALUES(?1,?2,?3,?4,0,?5)",params![id,user,label,count==0,t])?;
    }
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
        "link" if primary=>{
            let (ticket,proof,bundle)=(field(v,"ticket"),field(v,"proof"),field(v,"bundle"));
            ensure!(valid_secret(ticket)&&valid_secret(proof)&&(100..=512000).contains(&bundle.len()));
            if db.query_row("SELECT COUNT(*) FROM devices WHERE account=?1",[me],|r|r.get::<_,i64>(0))?>=4{return Ok(err("capacity"))}
            db.execute("INSERT OR REPLACE INTO links VALUES(?1,?2,?3,?4,?5)",params![me,ticket,proof,bundle,t+300])?;
            Ok(json!({}))
        }
        "cancelLink" if primary=>{db.execute("DELETE FROM links WHERE account=?1",[me])?;Ok(json!({}))}
        "revoke" if primary=>{
            let tx=db.unchecked_transaction()?;
            if tx.execute("DELETE FROM devices WHERE id=?1 AND account=?2 AND primary_device=0",params![field(v,"id"),me])?!=1{return Ok(err("denied"))}
            tx.execute("DELETE FROM links WHERE account=?1",[me])?;
            tx.commit()?;Ok(json!({}))
        }
        _=>Ok(err("denied"))
    }
}
