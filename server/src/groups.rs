use super::*;
use rusqlite::Connection;
fn has(g:&V,k:&str,u:&str)->bool{g[k].as_array().is_some_and(|a|a.iter().any(|x|x.as_str()==Some(u)))}
fn set(g:&mut V,k:&str,u:&str,enabled:bool){
    let a=g[k].as_array_mut().expect("server-owned array");a.retain(|x|x.as_str()!=Some(u));if enabled{a.push(json!(u))}
}
fn load(db:&Connection,id:&str)->Result<V>{
    let s=db.query_row("SELECT spec FROM groups_live WHERE id=?1",[id],|r|r.get::<_,String>(0)).optional()?;
    Ok(if let Some(data)=s{serde_json::from_str(&data)?}else{V::Null})
}
pub fn list(db:&Connection,me:&str)->Result<Vec<V>>{
    let mut q=db.prepare("SELECT spec FROM groups_live JOIN roster ON room=id WHERE member=?1 ORDER BY id")?;
    let mut rows=q.query([me])?;let mut result=vec![];
    while let Some(row)=rows.next()?{result.push(serde_json::from_str(&row.get::<_,String>(0)?)?);}
    Ok(result)
}
pub fn allowed(db:&Connection,v:&V,me:&str,dest:&str)->Result<bool>{
    let id=field(v,"room");if id.is_empty(){return Ok(true)}
    let g=load(db,id)?;
    Ok(!g.is_null()&&v["revision"]==g["revision"]&&has(&g,"users",me)&&has(&g,"users",dest)&&!has(&g,"muted",me)&&
        (!g["channel"].as_bool().unwrap_or(true)||g["owner"]==me||has(&g,"admins",me)))
}
pub fn change(db:&Connection,v:&V,me:&str,t:i64)->Result<V>{
    let id=field(v,"room");let op=field(v,"action");let who=field(v,"target");
    ensure!(id.starts_with("r:")&&valid_id(&id[2..]));
    let mut g=load(db,id)?;
    let owner=g["owner"]==me;let admin=owner||has(&g,"admins",me);
    if op=="create"{
        if !g.is_null(){return Ok(err("duplicate"))}
        if db.query_row("SELECT count(*) FROM groups_live WHERE owner=?1",[me],|r|r.get::<_,i64>(0))?>=50{return Ok(err("capacity"))}
        g=json!({"id":id,"name":field(v,"name"),"channel":v["channel"].as_bool().unwrap_or(false),"owner":me,
            "users":v["users"],"admins":[],"muted":[],"revision":0});
    }else{
        if g.is_null()||!has(&g,"users",me){return Ok(err("denied"))}
        if g["revision"]!=v["revision"]{return Ok(err("stale"))}
        let ordinary=has(&g,"users",who)&&g["owner"]!=who&&!has(&g,"admins",who);
        match op{
            "rename" if admin=>g["name"]=json!(field(v,"name")),
            "add" if admin&&!has(&g,"users",who)=>set(&mut g,"users",who,true),
            "promote"|"demote" if owner&&has(&g,"users",who)&&who!=me=>{
                set(&mut g,"admins",who,op=="promote");set(&mut g,"muted",who,false);
            }
            "mute"|"unmute" if admin&&ordinary=>set(&mut g,"muted",who,op=="mute"),
            "remove" if admin&&ordinary=>{set(&mut g,"users",who,false);set(&mut g,"muted",who,false);}
            "leave" if !owner=>for key in ["users","muted","admins"]{set(&mut g,key,me,false);},
            "delete" if owner=>{db.execute("DELETE FROM groups_live WHERE id=?1",[id])?;return Ok(json!({}))}
            _=>return Ok(err("denied"))
        }
    }
    let name=field(&g,"name");
    ensure!(!name.trim().is_empty()&&name.chars().count()<=48&&!name.chars().any(char::is_control));
    g["revision"]=json!(g["revision"].as_i64().unwrap_or(0)+1);
    let members=g["users"].as_array().ok_or_else(||anyhow::anyhow!("members"))?;
    let cap=if g["channel"]==true{32}else{70};
    if members.len()>cap{return Ok(err("capacity"))}
    ensure!(has(&g,"users",field(&g,"owner"))&&(op!="create"||members.len()>=2));
    let tx=db.unchecked_transaction()?;
    tx.execute("INSERT INTO groups_live VALUES(?1,?2,?3,?4) ON CONFLICT(id) DO UPDATE SET revision=excluded.revision,spec=excluded.spec",
        params![id,field(&g,"owner"),g["revision"].as_i64(),g.to_string()])?;
    tx.execute("DELETE FROM roster WHERE room=?1",[id])?;
    for user in members{
        let u=user.as_str().ok_or_else(||anyhow::anyhow!("bad member"))?;
        if op=="create"||op=="add"&&who==u{
            if !tx.query_row("SELECT EXISTS(SELECT 1 FROM users WHERE name=?1 AND pub IS NOT NULL AND until_ts<=?2)",params![u,t],|r|r.get::<_,bool>(0))?{return Ok(err("unavailable"))}
            if tx.query_row("SELECT COUNT(*) FROM roster WHERE member=?1",[u],|r|r.get::<_,i64>(0))?>=150{return Ok(err("capacity"))}
        }
        tx.execute("INSERT INTO roster VALUES(?1,?2)",params![id,u])?;
    }
    tx.commit()?;Ok(if has(&g,"users",me){json!({"room":g})}else{json!({})})
}
