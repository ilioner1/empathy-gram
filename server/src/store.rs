use anyhow::{ensure, Result};
use rusqlite::{params,Connection,OptionalExtension};
use std::{fs,io::Write,path::{Path,PathBuf}};

pub const LIMIT:u64=9_000_000_000;
const RESERVE:u64=1_000_000_000;
const BUFFER:u64=8_000_000;
pub struct Store { pub db:Connection, media:PathBuf }

pub fn deadline(kind:&str,now:i64)->Result<i64>{
    Ok(now+match kind{
        "rtc"=>90,"file"=>7200, "text"=>86400, "ask"=>3600, "history"|"missing"=>300,
        _=>anyhow::bail!("bad type")
    })
}
fn fits(used:u64,available:u64,incoming:u64)->bool {
    used.saturating_add(incoming)<LIMIT && available>=RESERVE+incoming
}
impl Store{
    pub fn open(root:&Path)->Result<Self>{
        let media=root.join("media");
        fs::create_dir_all(&media)?;
        let db=Connection::open(root.join("eg.sqlite"))?;
        db.execute_batch(include_str!("schema.sql"))?;
        db.execute("DELETE FROM mail WHERE NOT EXISTS (SELECT 1 FROM delivery WHERE envelope=mail.id) AND EXISTS (SELECT 1 FROM devices WHERE account=mail.dest)",[])?;
        // Resolve a crash between file creation/removal and metadata commit.
        for entry in fs::read_dir(&media)? {
            let path=entry?.path();
            if let Some(id)=path.file_name().and_then(|s|s.to_str()){
                if super::valid_id(id) && !db.query_row(
                    "SELECT EXISTS(SELECT 1 FROM mail WHERE kind='file' AND id=?1)",[id],|r|r.get::<_,bool>(0))? {
                    fs::remove_file(&path)?;
                }
            }
        }
        Ok(Self{db,media})
    }
    fn erase(&self,id:&str)->Result<()>{
        ensure!(super::valid_id(id));
        match fs::remove_file(self.media.join(id)){
            Ok(_)=>(), Err(e) if e.kind()==std::io::ErrorKind::NotFound=>(),Err(e)=>return Err(e.into())
        }
        self.db.execute("DELETE FROM mail WHERE id=?1",[id])?;
        Ok(())
    }
    pub fn collect(&self,now:i64)->Result<()>{
        self.db.execute("DELETE FROM links WHERE expiry<=?1",[now])?;
        // A revocation can remove the final delivery record while the account still exists.
        self.db.execute("UPDATE mail SET expires=?1 WHERE expires>?1 AND NOT EXISTS (SELECT 1 FROM delivery WHERE envelope=mail.id) AND EXISTS (SELECT 1 FROM devices WHERE account=mail.dest)",[now])?;
        self.db.execute("UPDATE devices SET session=NULL,wake=NULL WHERE expiry<=?1 AND session IS NOT NULL",[now])?;
        self.db.execute("UPDATE users SET token=NULL WHERE token IS NOT NULL AND expires<=?1",[now])?;
        self.db.execute("DELETE FROM mail WHERE expires<=?1 AND kind!='file'",[now])?;
        loop {
            let id=self.db.query_row("SELECT id FROM mail WHERE expires<=?1 LIMIT 1",[now],|r|r.get::<_,String>(0)).optional()?;
            match id {Some(id)=>self.erase(&id)?,None=>break}
        }
        self.space(0)?;
        Ok(())
    }
    fn space(&self,incoming:u64)->Result<bool>{
        self.evict_until(||{
            let total=fs2::total_space(&self.media)?;
            let used=total.saturating_sub(fs2::free_space(&self.media)?);
            let avail=fs2::available_space(&self.media)?;
            Ok(fits(used,avail,incoming))
        })
    }
    fn evict_until(&self,mut enough:impl FnMut()->Result<bool>)->Result<bool>{
        loop {
            if enough()?{return Ok(true)}
            let id=self.db.query_row("SELECT id FROM mail WHERE kind='file' ORDER BY created,rowid LIMIT 1",[],|r|r.get::<_,String>(0)).optional()?;
            match id {Some(id)=>self.erase(&id)?,None=>return Ok(false)}
        }
    }
    pub fn send(&self,id:&str,sender:&str,dest:&str,kind:&str,now:i64,bytes:&[u8])->Result<&'static str>{
        ensure!(super::valid_id(id));
        let exp=deadline(kind,now)?;
        let file=kind=="file";
        if bytes.len()>match kind{"rtc"=>131072,"file"=>3_150_000,"history"=>512_000,"text"=>32_768,_=>2048} || bytes.len()<28 {return Ok("size")}
        if sender==dest || !self.db.query_row("SELECT EXISTS(SELECT 1 FROM users WHERE name=?1 AND pub IS NOT NULL AND until_ts<=?2)",params![dest,now],|r|r.get::<_,bool>(0))?{return Ok("unavailable")}
        if self.db.query_row("SELECT EXISTS(SELECT 1 FROM mail WHERE id=?1)",[id],|r|r.get::<_,bool>(0))? {return Ok("duplicate")}
        if self.db.query_row("SELECT COUNT(*) FROM mail WHERE sender=?1",[sender],|r|r.get::<_,i64>(0))?>=1000{return Ok("quota")}
        if !self.space(bytes.len() as u64+BUFFER)?{return Ok("full")}
        let path=self.media.join(id);
        if file {
            let mut f=fs::OpenOptions::new().create_new(true).write(true).open(&path)?;
            if let Err(e)=f.write_all(bytes).and_then(|_|f.sync_all()){
                drop(f);let _=fs::remove_file(&path);return Err(e.into())
            }
        }
        let body=if file{None}else{Some(bytes)};
        let saved=self.db.execute("INSERT INTO mail VALUES(?1,?2,?3,?4,?5,?6,?7,?8)",
            params![id,sender,dest,kind,now,exp,body,bytes.len() as i64]);
        if saved.is_err() && file{let _=fs::remove_file(&path);}
        saved?;
        Ok("ok")
    }
    pub fn fetch(&self,id:&str,dest:&str,now:i64)->Result<Option<Vec<u8>>>{
        ensure!(super::valid_id(id));
        let item=self.db.query_row("SELECT body FROM mail WHERE id=?1 AND dest=?2 AND expires>?3",params![id,dest,now],|r|r.get::<_,Option<Vec<u8>>>(0)).optional()?;
        Ok(match item{
            None=>None,Some(Some(b))=>Some(b),Some(None)=>match fs::read(self.media.join(id)){
                Ok(b)=>Some(b),Err(e) if e.kind()==std::io::ErrorKind::NotFound=>{self.erase(id)?;None},Err(e)=>return Err(e.into())
            }
        })
    }
    pub fn ack(&self,id:&str,dest:&str)->Result<()>{
        if self.db.query_row("SELECT EXISTS(SELECT 1 FROM mail WHERE id=?1 AND dest=?2)",params![id,dest],|r|r.get::<_,bool>(0))?{self.erase(id)?;}
        Ok(())
    }
}
#[cfg(test)]
mod tests{
    use super::*;
    #[test] fn boundaries(){
        assert_eq!(deadline("text",0).unwrap(),86400);
        assert_eq!(deadline("file",0).unwrap(),7200);
        assert_eq!(deadline("history",0).unwrap(),300);
        assert!(!fits(LIMIT,RESERVE,0));
        assert!(!fits(LIMIT-100,RESERVE+100,100));
        assert!(fits(LIMIT-101,RESERVE+100,100));
        assert!(!fits(0,RESERVE-1,0));
    }
    #[test] fn pressure_removes_only_the_oldest_media_first(){
        let dir=tempfile::tempdir().unwrap();
        let s=Store::open(dir.path()).unwrap();
        for who in ["a","b"]{s.db.execute("INSERT INTO users(name,pass,nickname,share) VALUES(?1,'','','')",[who]).unwrap();}
        let old="a".repeat(32);
        let recent="b".repeat(32);
        let text="c".repeat(32);
        for (id,ts) in [(&old,3),(&recent,5)]{
            s.db.execute("INSERT INTO mail VALUES(?1,'a','b','file',?2,7200,NULL,3)",params![id,ts]).unwrap();
            fs::write(s.media.join(id),b"abc").unwrap();
        }
        s.db.execute("INSERT INTO mail VALUES(?1,'a','b','text',1,86400,x'AB',1)",[&text]).unwrap();
        let mut checks=0;
        assert!(s.evict_until(||{checks+=1;Ok(checks>1)}).unwrap());
        assert!(!s.media.join(&old).exists());
        assert!(s.media.join(&recent).exists());
        assert!(!s.evict_until(||Ok(false)).unwrap());
        assert!(!s.media.join(&recent).exists());
        assert!(s.fetch(&text,"b",86399).unwrap().is_some());
        assert!(s.fetch(&text,"b",86400).unwrap().is_none());
        s.collect(86400).unwrap();
        assert_eq!(s.db.query_row("SELECT count(*) FROM mail",[],|r|r.get::<_,i64>(0)).unwrap(),0);
    }
    #[test] fn isolation(){
        let dir=tempfile::tempdir().unwrap();
        let s=Store::open(dir.path()).unwrap();
        for who in ["a","b","c"]{s.db.execute("INSERT INTO users(name,pass,nickname,share) VALUES(?1,'','','')",[who]).unwrap();}
        let id="a".repeat(32);
        s.db.execute("INSERT INTO mail VALUES(?1,'a','b','file',0,7200,NULL,3)",[&id]).unwrap();
        fs::write(s.media.join(&id),b"abc").unwrap();
        s.ack(&id,"c").unwrap();
        assert!(s.fetch(&id,"c",1).unwrap().is_none());
        assert!(s.fetch(&id,"b",7200).unwrap().is_none());
        assert_eq!(s.fetch(&id,"b",7199).unwrap().unwrap(),b"abc");
        s.ack(&id,"b").unwrap();
        assert!(!s.media.join(id).exists());
    }
}
