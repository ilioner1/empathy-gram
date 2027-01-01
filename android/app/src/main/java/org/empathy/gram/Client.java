package org.empathy.gram;

import android.content.*;
import android.os.Build;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.security.keystore.*;
import java.io.*;
import java.net.URL;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.empathy.gram.Box.*;

class Client {
    static int capacity(boolean channel){return channel?32:70;}
    static class Failure extends IOException { final String reason; Failure(String r){super(r);reason=r;} }
    static JSONObject obj(Object... fields)throws Exception{
        JSONObject v=new JSONObject();
        for(int i=0;i<fields.length;i+=2)v.put((String)fields[i],fields[i+1]);
        return v;
    }
    static byte[] limited(InputStream in,int cap)throws Exception{
        try(InputStream src=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[16384];int n;
            while((n=src.read(buf))!=-1){if(out.size()+n>cap)throw new Failure("size");out.write(buf,0,n);}
            return out.toByteArray();
        }
    }
    final Stories stories=new Stories(this);
    final SharedPreferences prefs;
    final Context context;
    SQLiteDatabase db;
    String host,me,scope,token,nick,handle="";
    boolean master;
    volatile boolean stopped;
    final Map<String,JSONObject> rooms=new LinkedHashMap<>();
    final Set<String> skipped=new HashSet<>();
    static final int PART=768*1024, MAX=32*1024*1024;
    interface Progress { void step(int done,int total); }
    Progress progress=(a,b)->{};
    void check()throws Failure{if(stopped)throw new Failure("cancel");}

    private byte[] identity,storage;
    private SecretKey device;
    final Map<String,JSONObject> users=new LinkedHashMap<>();
    final Map<String,Integer> unseen=new HashMap<>();
    Client(Context c){context=c.getApplicationContext();prefs=context.getSharedPreferences("vault",0);}
    static String domain(String input)throws Failure{
        String h=input.trim().toLowerCase(Locale.ROOT).replaceFirst("^https://","").replaceFirst("/$","");
        if(h.length()>253||!h.matches("([a-z0-9][a-z0-9-]{0,62}\\.)+[a-z]{2,63}"))throw new Failure("domain");
        return h;
    }
    JSONObject call(String op,Object... fields)throws Exception{
        check();JSONObject args=obj(fields).put("op",op);
        if(!op.equals("login"))args.put("token",token);
        HttpsURLConnection conn=(HttpsURLConnection)new URL("https://"+host+"/v1").openConnection();
        try{
            conn.setConnectTimeout(9000);conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
            conn.setRequestMethod("POST");conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type","application/json");
            byte[] b=args.toString().getBytes(UTF_8);conn.setFixedLengthStreamingMode(b.length);
            try(OutputStream out=conn.getOutputStream()){out.write(b);}
            if(conn.getResponseCode()!=200)throw new Failure("network");
            JSONObject r=new JSONObject(new String(limited(conn.getInputStream(),4800000),UTF_8));
            if(r.has("error"))throw new Failure(r.getString("error"));
            return r;
        }finally{conn.disconnect();}
    }
    SecretKey deviceKey()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias("eg1"))return (SecretKey)ks.getKey("eg1",null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder("eg1",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes("GCM").setEncryptionPaddings("NoPadding").setUnlockedDeviceRequired(true)
            .setUserAuthenticationRequired(true).setUserAuthenticationValidityDurationSeconds(300).build());
        return g.generateKey();
    }
    interface Incoming {void signal(String peer,JSONObject message);}
    Incoming incoming=(p,m)->{};
    JSONArray ice=new JSONArray();
    String linkCode()throws Exception{
        byte[] key=rand(32);
        try{
            String code=Base64.getUrlEncoder().withoutPadding().encodeToString(key);
            String proof=hex(rand(32));
            JSONObject pins=new JSONObject();
            for(String u:users.keySet())if(trusted(u))pins.put(u,pin(u));
            JSONObject bundle=obj("proof",proof,"identity",enc.encodeToString(identity),"pins",pins);
            byte[] data=bundle.toString().getBytes(UTF_8);
            try{
                byte[] locked=wrap(true,new SecretKeySpec(key,"AES"),"link:"+scope,data);
                call("link","ticket",fp(code),"proof",fp(proof),"bundle",enc.encodeToString(locked));
            }finally{Arrays.fill(data,(byte)0);}
            return code;
        }finally{Arrays.fill(key,(byte)0);}
    }
    JSONObject redeem(String password,String code)throws Exception{
        if(!code.matches("[A-Za-z0-9_-]{43}"))throw new Failure("pair");
        byte[] key=Base64.getUrlDecoder().decode(code);
        try{
            String bundle=call("login","user",me,"pass",password,"ticket",fp(code)).getString("bundle");
            byte[] data=wrap(false,new SecretKeySpec(key,"AES"),"link:"+scope,dec.decode(bundle));
            try{return new JSONObject(new String(data,UTF_8));}finally{Arrays.fill(data,(byte)0);}
        }finally{Arrays.fill(key,(byte)0);}
    }
    void open(String h,String u,String password,String code)throws Exception{
        close();
        host=domain(h);me=u.trim();scope=fp(host+"|"+me);
        device=deviceKey();JSONObject linked=null;
        if(password==null){
            String saved=prefs.getString("session",null);
            if(saved==null)throw new Failure("session");
            token=new String(wrap(false,device,"token:"+scope,dec.decode(saved)),UTF_8);
        }else{
            String ref="proof:"+scope;
            String savedProof=prefs.getString(ref,null),proof;
            if(code!=null&&!code.isEmpty()){
                linked=redeem(password,code);proof=linked.getString("proof");
            }else proof=savedProof==null?hex(rand(32)):new String(wrap(false,device,ref,dec.decode(savedProof)),UTF_8);
            token=call("login","user",me,"pass",password,"proof",proof,"label",Build.MODEL).getString("token");
            if(!prefs.edit().putString("session",enc.encodeToString(wrap(true,device,"token:"+scope,token.getBytes(UTF_8))))
                    .putString(ref,enc.encodeToString(wrap(true,device,ref,proof.getBytes(UTF_8))))
                    .putString("host",host).putString("me",me).commit())throw new IOException();
        }
        JSONObject r=call("unlock");
        ice=r.optJSONArray("ice");if(ice==null)ice=new JSONArray();
        nick=r.getString("nick");master=r.getBoolean("master");
        byte[] server=dec.decode(r.getString("share"));
        SecretKey inner=new SecretKeySpec(server,"AES");Arrays.fill(server,(byte)0);
        String saved=prefs.getString(scope,null);
        byte[] plain;
        if(saved==null){
            if(linked!=null){
                byte[] pair=dec.decode(linked.getString("identity"));
                if(pair.length!=97||!r.getString("pub").equals(pub(pair)))throw new Failure("device");
                plain=join(pair,rand(32));Arrays.fill(pair,(byte)0);
                JSONObject pins=linked.getJSONObject("pins");SharedPreferences.Editor editor=prefs.edit();
                Iterator<String> keys=pins.keys();while(keys.hasNext()){String k=keys.next();editor.putString(scope+":"+k,pins.getString(k));}
                editor.apply();
            }else{
                if(!r.getString("pub").isEmpty())throw new Failure("device");
                plain=join(identity(),rand(32));
            }
            byte[] locked=wrap(true,device,scope,wrap(true,inner,scope,plain));
            if(!prefs.edit().putString(scope,enc.encodeToString(locked)).commit())throw new IOException();
        }else plain=wrap(false,inner,scope,wrap(false,device,scope,dec.decode(saved)));
        identity=Arrays.copyOfRange(plain,0,97);storage=Arrays.copyOfRange(plain,97,129);Arrays.fill(plain,(byte)0);
        if(r.getString("pub").isEmpty())call("bind","pub",pub(identity));
        else if(!r.getString("pub").equals(pub(identity)))throw new Failure("device");
        initTables(context.openOrCreateDatabase("eg-"+scope,0,null));
    }
    void initTables(SQLiteDatabase database)throws Exception{
        db=database;
        db.execSQL("CREATE TABLE IF NOT EXISTS log(id TEXT PRIMARY KEY,peer TEXT,stamp INTEGER,kind TEXT,body BLOB)");
        db.execSQL("CREATE INDEX IF NOT EXISTS history ON log(peer,stamp)");
        db.execSQL("CREATE TABLE IF NOT EXISTS received(id TEXT PRIMARY KEY)");
        try(Cursor pragma=db.rawQuery("PRAGMA secure_delete=ON",null)){
            if(!pragma.moveToFirst()||pragma.getInt(0)!=1)throw new IOException("secure_delete unavailable");
        }
        db.execSQL("CREATE TABLE IF NOT EXISTS rooms(id TEXT PRIMARY KEY,body BLOB)");
        db.execSQL("CREATE TABLE IF NOT EXISTS unread(id TEXT PRIMARY KEY,peer TEXT)");
        db.execSQL("CREATE TABLE IF NOT EXISTS parts(peer TEXT,mid TEXT,n INTEGER,stamp INTEGER,b BLOB,PRIMARY KEY(peer,mid,n))");
        stories.setup();
        db.execSQL("CREATE TABLE IF NOT EXISTS drafts(peer TEXT PRIMARY KEY,b BLOB)");
        try(Cursor c=db.rawQuery("SELECT id,body FROM rooms",null)){
            while(c.moveToNext()){
                String rid=c.getString(0);
                rooms.put(rid,new JSONObject(new String(local(false,rid,rid,"room",c.getBlob(1)),UTF_8)));
            }
        }
        db.execSQL("CREATE TABLE IF NOT EXISTS requests(peer TEXT PRIMARY KEY,id TEXT,deadline INTEGER,mark INTEGER)");
    }
    void close(){
        if(identity!=null)Arrays.fill(identity,(byte)0);
        if(storage!=null)Arrays.fill(storage,(byte)0);
        storage=identity=null;handle="";ice=new JSONArray();device=null;token=null;master=false;
        if(db!=null)db.close();db=null;rooms.clear();skipped.clear();users.clear();unseen.clear();
    }
    String pin(String peer){return prefs.getString(scope+":"+peer,"");}
    // Persist the first directory key only. Never accept rotations silently.
    void rememberFirstKeys()throws Exception{
        SharedPreferences.Editor changes=prefs.edit();boolean dirty=false;
        for(Map.Entry<String,JSONObject> entry:users.entrySet()){
            String peer=entry.getKey(),pk=entry.getValue().optString("pub");
            if(peer.isEmpty()||me.equals(peer)||pk.length()!=88||!pin(peer).isEmpty())continue;
            try{
                byte[] point=dec.decode(pk);
                if(point.length!=65||point[0]!=4)continue;
                AlgorithmParameters ec=AlgorithmParameters.getInstance("EC");
                ec.init(new java.security.spec.ECGenParameterSpec("secp256r1"));
                java.security.spec.ECPoint xy=new java.security.spec.ECPoint(
                    new java.math.BigInteger(1,Arrays.copyOfRange(point,1,33)),new java.math.BigInteger(1,Arrays.copyOfRange(point,33,65)));
                KeyFactory.getInstance("EC").generatePublic(new java.security.spec.ECPublicKeySpec(xy,ec.getParameterSpec(java.security.spec.ECParameterSpec.class)));
            }catch(IllegalArgumentException|GeneralSecurityException invalid){continue;}
            changes.putString(scope+":"+peer,pk);dirty=true;
        }
        if(dirty&&!changes.commit())throw new IOException();
    }
    boolean trusted(String peer){
        JSONObject u=users.get(peer);
        return u!=null&&!pin(peer).isEmpty()&&pin(peer).equals(u.optString("pub"));
    }
    byte[] local(boolean seal,String id,String peer,String kind,byte[] data)throws Exception{
        return wrap(seal,new SecretKeySpec(storage,"AES"),scope+"|"+id+"|"+peer+"|"+kind,data);
    }
    static boolean room(String p){return p!=null&&p.startsWith("r:");}
    static boolean valid(String id){return id!=null&&id.matches("[0-9a-f]{32}");}
    static List<String> members(JSONObject group){
        JSONArray a=group.optJSONArray("users");List<String> result=new ArrayList<>();
        if(a!=null)for(int i=0;i<a.length();i++)result.add(a.optString(i));
        return result;
    }
    void saveRoom(String origin,JSONObject room)throws Exception{
        String id=room.getString("id");
        List<String> list=members(room);
        if(!id.matches("r:[0-9a-f]{32}")||rooms.containsKey(id)||!origin.equals(room.getString("owner"))
                ||!list.contains(me)||!list.contains(origin)||list.size()>capacity(room.optBoolean("channel"))||list.size()<2
                ||new HashSet<>(list).size()!=list.size()||!usersAndMe().containsAll(list)
                ||room.getString("name").length()>48||room.getString("name").trim().isEmpty())throw new Failure("invalid");
        db.execSQL("INSERT INTO rooms VALUES(?,?)",new Object[]{id,local(true,id,id,"room",room.toString().getBytes(UTF_8))});
        rooms.put(id,room);
    }
    Set<String> usersAndMe(){Set<String> all=new HashSet<>(users.keySet());all.add(me);return all;}
    String createRoom(String name,List<String> chosen,boolean broadcast)throws Exception{
        if(chosen.isEmpty()||chosen.size()>=capacity(broadcast))throw new Failure("invalid");
        for(String user:chosen){
            if(!trusted(user))throw new Failure("key");
            if(!users.get(user).optString("ban").isEmpty())throw new Failure("unavailable");
        }
        String rid="r:"+id();JSONArray members=new JSONArray(chosen);members.put(me);
        JSONObject room=obj("owner",me,"users",members,"name",name,"id",rid,"channel",broadcast);
        JSONObject spec=call("group","action","create","room",rid,"users",members,"name",name,"channel",broadcast).getJSONObject("room");
        saveRoom(me,spec);
        return rid;
    }
    static boolean role(JSONObject g,String field,String u){
        JSONArray a=g.optJSONArray(field);if(a!=null)for(int i=0;i<a.length();i++)if(u.equals(a.optString(i)))return true;return false;
    }
    static boolean admin(JSONObject g,String u){return u.equals(g.optString("owner"))||role(g,"admins",u);}
    static boolean permitted(JSONObject g,String u){
        return g!=null&&members(g).contains(u)&&!role(g,"muted",u)&&(!g.optBoolean("channel")||admin(g,u));
    }
    void manage(String room,long revision,String action,String who,String name)throws Exception{
        if("add".equals(action)&&!trusted(who))throw new Failure("key");
        call("group","room",room,"revision",revision,"action",action,"target",who,"name",name);
    }
    void roster(JSONArray specs)throws Exception{
        Map<String,JSONObject> fresh=new LinkedHashMap<>();
        for(int i=0;i<specs.length();i++){
            JSONObject room=specs.getJSONObject(i);String rid=room.getString("id");
            List<String> list=members(room);
            if(!rid.matches("r:[0-9a-f]{32}")||!list.contains(me)||!list.contains(room.getString("owner"))||
               list.size()>capacity(room.optBoolean("channel"))||!usersAndMe().containsAll(list))throw new Failure("invalid");
            fresh.put(rid,room);
        }
        if(rooms.toString().equals(fresh.toString()))return;
        db.beginTransaction();
        try{
            db.delete("rooms",null,null);
            for(String rid:fresh.keySet())db.execSQL("INSERT INTO rooms VALUES(?,?)",new Object[]{rid,local(true,rid,rid,"room",fresh.get(rid).toString().getBytes(UTF_8))});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        rooms.clear();rooms.putAll(fresh);
    }
    List<String> destinations(String p)throws Exception{
        List<String> list;
        if(room(p)){
            JSONObject group=rooms.get(p);
            if(!permitted(group,me))throw new Failure("denied");
            list=members(group);list.remove(me);
        }else list=p.equals(me)?Collections.emptyList():Collections.singletonList(p);
        for(String user:list){
            if(!trusted(user))throw new Failure("key");
            if(!users.get(user).optString("ban").isEmpty())throw new Failure("unavailable");
        }
        return list;
    }
    void save(String mid,String peer,String kind,JSONObject m)throws Exception{
        if(!valid(mid))throw new Failure("invalid");
        String from=m.getString("from");
        if(!from.equals(me)&&!from.equals(peer)&&!peer.equals("s:"+from)&&!(room(peer)&&rooms.containsKey(peer)&&members(rooms.get(peer)).contains(from)))throw new Failure("invalid");
        byte[] data=m.toString().getBytes(UTF_8);
        if(data.length>60000)throw new Failure("size");
        db.execSQL("INSERT OR IGNORE INTO log VALUES(?,?,?,?,?)",new Object[]{mid,peer,m.getLong("at"),kind,local(true,mid,peer,kind,data)});
    }
    JSONObject record(Cursor c)throws Exception{
        String id=c.getString(0),peer=c.getString(1),kind=c.getString(2);
        return new JSONObject(new String(local(false,id,peer,kind,c.getBlob(3)),UTF_8)).put("id",id).put("kind",kind);
    }
    JSONObject get(String p,String mid)throws Exception{
        try(Cursor c=db.rawQuery("SELECT id,peer,kind,body FROM log WHERE peer=? AND id=?",new String[]{p,mid})){
            return c.moveToFirst()?record(c):null;
        }
    }
    List<JSONObject> messages(String p,int limit,String query)throws Exception{
        List<JSONObject> out=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT id,peer,kind,body FROM log WHERE peer=? ORDER BY stamp DESC,rowid DESC LIMIT "+(query.isEmpty()?limit:5000),new String[]{p})){
            while(c.moveToNext()&&out.size()<limit){
                JSONObject m=record(c);
                if(query.isEmpty()||m.optString("text").toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))out.add(m);
            }
        }
        Collections.reverse(out);return out;
    }
    void draft(String p,String value)throws Exception{
        if(value.isEmpty())db.delete("drafts","peer=?",new String[]{p});
        else db.execSQL("INSERT OR REPLACE INTO drafts VALUES(?,?)",new Object[]{p,local(true,p,p,"draft",value.getBytes(UTF_8))});
    }
    String draft(String p)throws Exception{
        try(Cursor c=db.rawQuery("SELECT b FROM drafts WHERE peer=?",new String[]{p})){
            return c.moveToFirst()?new String(local(false,p,p,"draft",c.getBlob(0)),UTF_8):"";
        }
    }
    void erase(String p,String mid){
        for(String table:new String[]{"log","unread"})db.delete(table,"peer=? AND id=?",new String[]{p,mid});
        db.delete("parts","peer=? AND mid=?",new String[]{p,mid});
    }
    void putPart(String p,String mid,int n,byte[] bytes)throws Exception{
        db.execSQL("INSERT OR IGNORE INTO parts VALUES(?,?,?,?,?)",new Object[]{p,mid,n,System.currentTimeMillis(),local(true,mid,p,"part"+n,bytes)});
    }
    byte[] attachment(String p,String mid)throws Exception{
        JSONObject m=get(p,mid);if(m==null)throw new Failure("gone");
        int count=m.getInt("count"),size=m.getInt("size");
        if(size<=0||size>MAX)throw new Failure("size");
        byte[] out=new byte[size];int off=0,n=0;
        try(Cursor c=db.rawQuery("SELECT n,b FROM parts WHERE peer=? AND mid=? ORDER BY n",new String[]{p,mid})){
            while(c.moveToNext()){
                check();if(c.getInt(0)!=n)throw new Failure("gone");
                byte[] b=local(false,mid,p,"part"+n,c.getBlob(1));n++;
                if(off+b.length>size)throw new Failure("size");
                System.arraycopy(b,0,out,off,b.length);off+=b.length;
            }
        }
        if(off!=size||n!=count)throw new Failure("gone");
        return out;
    }
    void publish(String p,JSONObject m,byte[] file)throws Exception{
        List<String> targets=destinations(p);
        String mid=id(),kind=file==null?"text":"file";
        m.put("from",me).put("at",System.currentTimeMillis()).put("mid",mid);
        if(room(p))m.put("room",p);
        if(file==null){
            for(String dest:targets)push(dest,kind,m);
        }else{
            if(file.length==0||file.length>MAX)throw new Failure("size");
            int count=(file.length+PART-1)/PART;
            m.put("count",count).put("size",file.length);
            for(int i=0;i<count;i++){
                check();byte[] part=Arrays.copyOfRange(file,i*PART,Math.min((i+1)*PART,file.length));
                m.put("data",enc.encodeToString(part)).put("part",i);
                for(String dest:targets)push(dest,kind,m);
                m.remove("data");m.remove("part");
                putPart(p,mid,i,part);progress.step(i+1,count);
            }
        }
        save(mid,p,kind,m);draft(p,"");
    }
    void change(String p,String mid,String op,String value)throws Exception{
        JSONObject event=obj("from",me,"target",mid,"op",op,"text",value,"at",System.currentTimeMillis());
        if(room(p))event.put("room",p);
        if(!op.equals("local"))for(String to:destinations(p))push(to,"text",event);
        applyEvent(me,p,event);
    }
    void applyEvent(String actor,String p,JSONObject event)throws Exception{
        String mid=event.getString("target"),op=event.getString("op"),text=event.optString("text");
        JSONObject m=get(p,mid);if(m==null)return;
        if(op.equals("react")&&text.length()<=16){
            JSONObject reactions=m.optJSONObject("reactions");if(reactions==null)reactions=new JSONObject();
            if(text.isEmpty())reactions.remove(actor);else reactions.put(actor,text);
            m.put("reactions",reactions);
        }else if(op.equals("read")&&!room(p)&&actor.equals(p)&&me.equals(m.optString("from")))m.put("seen",true);
        else if(op.equals("local")&&actor.equals(me)||op.equals("remove")&&actor.equals(m.optString("from"))){erase(p,mid);return;}
        else if(op.equals("edit")&&actor.equals(m.optString("from"))&&text.length()<=4096&&!text.trim().isEmpty()&&m.optString("kind").equals("text")){
            m.put("text",text).put("edited",true);
        }else return;
        String kind=m.getString("kind");
        db.execSQL("UPDATE log SET body=? WHERE id=? AND peer=?",new Object[]{local(true,mid,p,kind,m.toString().getBytes(UTF_8)),mid,p});
    }
    void read(String p)throws Exception{
        if(p.isEmpty())return;
        if(prefs.getBoolean(scope+"/receipts",true)&&!room(p)&&trusted(p)&&users.get(p).optString("ban").isEmpty()){
            try(Cursor c=db.rawQuery("SELECT id FROM unread WHERE peer=? ORDER BY rowid DESC LIMIT 1",new String[]{p})){
                if(c.moveToFirst())push(p,"text",obj("from",me,"op","read","target",c.getString(0),"text","","at",System.currentTimeMillis()));
            }
        }
        db.delete("unread","peer=?",new String[]{p});unseen.remove(p);
    }
    String push(String peer,String kind,JSONObject value)throws Exception{
        if(!trusted(peer))throw new Failure("key");
        String id=id();
        byte[] b=packet(true,identity,pin(peer),me,peer,kind,id,value.toString().getBytes(UTF_8));
        String room=value.optString("room");JSONObject group=rooms.get(room);
        boolean mirror=!value.optBoolean("story")&&!value.optString("op").startsWith("story")&&!"rtc".equals(kind);
        if(group!=null){List<String> recipients=members(group);recipients.remove(me);mirror=!recipients.isEmpty()&&peer.equals(recipients.get(0));}
        call("send","target",peer,"kind",kind,"id",id,"body",enc.encodeToString(b),"mirror",mirror,
             "room",room,"revision",group==null?0:group.optLong("revision"));
        return id;
    }
    // Only the two verified participants can request text from their own thread.
    void request(String peer)throws Exception{
        long before=Long.MAX_VALUE;
        try(Cursor c=db.rawQuery("SELECT mark FROM requests WHERE peer=?",new String[]{peer})){
            if(c.moveToFirst()&&c.getLong(0)>0)before=c.getLong(0);
        }
        String id=push(peer,"ask",obj("before",before,"ts",System.currentTimeMillis()));
        db.execSQL("INSERT OR REPLACE INTO requests VALUES(?,?,?,?)",new Object[]{peer,id,System.currentTimeMillis()+3600000,before});
    }
    void reply(String peer,String request,JSONObject q)throws Exception{
        if(Math.abs(System.currentTimeMillis()-q.getLong("ts"))>3650000)return;
        JSONArray page=new JSONArray();long next=0;
        try(Cursor c=db.rawQuery("SELECT id,peer,kind,body,rowid FROM log WHERE peer=? AND kind='text' AND rowid<? ORDER BY rowid DESC LIMIT 20",
                new String[]{peer,Long.toString(q.getLong("before"))})){
            int bytes=0;
            while(c.moveToNext()){
                JSONObject m=record(c);bytes+=m.toString().getBytes(UTF_8).length;if(bytes>460000)break;
                page.put(m);next=c.getLong(4);
            }
        }
        push(peer,page.length()==0?"missing":"history",obj("request",request,"items",page,"next",next));
    }
    String restore(String peer,JSONObject answer)throws Exception{
        try(Cursor c=db.rawQuery("SELECT deadline FROM requests WHERE peer=? AND id=?",new String[]{peer,answer.getString("request")})){
            if(!c.moveToFirst()||c.getLong(0)<System.currentTimeMillis())return "";
        }
        JSONArray arr=answer.getJSONArray("items");if(arr.length()>20)throw new Failure("invalid");
        for(int i=0;i<arr.length();i++){
            JSONObject m=arr.getJSONObject(i);m.remove("data");
            if(m.has("room")||m.has("op")||!m.optString("kind").equals("text"))throw new Failure("invalid");
            save(m.getString("id"),peer,"text",m);
        }
        db.execSQL("UPDATE requests SET id='',mark=? WHERE peer=?",new Object[]{answer.getLong("next"),peer});
        return arr.length()==0?Lang.t(302):Lang.t(303);
    }
    void accept(String actor,String kind,String envelope,JSONObject msg)throws Exception{accept(actor,kind,envelope,msg,actor);}
    void accept(String actor,String kind,String envelope,JSONObject msg,String direct)throws Exception{
        if(!actor.equals(msg.getString("from")))throw new Failure("invalid");
        String op=msg.optString("op");
        if("storyRemove".equals(op)||"storyView".equals(op)){
            if(!kind.equals("text"))throw new Failure("invalid");
            stories.event(actor,msg);return;
        }
        boolean story=msg.optBoolean("story");
        if(story&&!stories.accept(actor,kind,msg))return;
        String p=story?"s:"+actor:msg.optString("room",direct);
        if(msg.has("room")){
            if(!room(p))throw new Failure("invalid");
            JSONObject group=rooms.get(p);
            if(group==null)return;
            if(!permitted(group,actor))return;
        }
        if(msg.has("op")){
            if(!kind.equals("text"))throw new Failure("invalid");
            if(!"room".equals(op))applyEvent(actor,p,msg);
            return;
        }
        String mid=msg.optString("mid",envelope);
        if(!valid(mid)||msg.optString("text").length()>4096)throw new Failure("invalid");
        if(get(p,mid)!=null)return;
        if(kind.equals("file")){
            byte[] slice=dec.decode(msg.getString("data"));
            int index=msg.optInt("part",0),size=msg.optInt("size",slice.length),count=msg.optInt("count",1);
            if(size<1||size>MAX||index<0||index>=count||count!=(size+PART-1)/PART||slice.length!=Math.min(PART,size-index*PART))throw new Failure("invalid");
            msg.remove("data");msg.remove("part");msg.put("count",count).put("size",size);
            putPart(p,mid,index,slice);
            try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM parts WHERE peer=? AND mid=?",new String[]{p,mid})){
                c.moveToFirst();if(c.getInt(0)!=count)return;
            }
        }else if(msg.has("data"))throw new Failure("invalid");
        msg.remove("seen");msg.remove("reactions");msg.remove("edited");
        save(mid,p,kind,msg);
        if(story||actor.equals(me))return;
        db.execSQL("INSERT OR IGNORE INTO unread VALUES(?,?)",new Object[]{mid,p});
    }
    String sync()throws Exception{
        stories.prune(System.currentTimeMillis());
        JSONObject r=call("sync");JSONArray list=r.getJSONArray("users"),mail=r.getJSONArray("mail");
        users.clear();unseen.clear();
        for(int i=0;i<list.length();i++){JSONObject u=list.getJSONObject(i);users.put(u.getString("user"),u);}
        rememberFirstKeys();nick=r.optString("nick",nick);handle=r.optString("handle","");
        roster(r.getJSONArray("rooms"));
        String status="";int processed=0;
        for(int i=0;i<mail.length();i++){
            check();
            JSONObject item=mail.getJSONObject(i);
            String from=item.getString("sender"),dest=item.getString("dest"),kind=item.getString("kind"),id=item.getString("id");
            String peer=me.equals(from)?dest:from;
            if(!me.equals(from)&&!me.equals(dest))continue;
            if(!trusted(peer)){unseen.put(peer,unseen.getOrDefault(peer,0)+1);continue;}
            if(skipped.contains(id)||processed>=12)continue;
            processed++;
            try(Cursor c=db.rawQuery("SELECT 1 FROM received WHERE id=?",new String[]{id})){
                if(c.moveToFirst()){call("ack","id",id);continue;}
            }
            try{
                byte[] b=dec.decode(call("fetch","id",id).getString("body"));
                byte[] decrypted=packet(false,identity,pin(peer),from,dest,kind,id,b);
                JSONObject msg=new JSONObject(new String(decrypted,UTF_8));
                if(kind.equals("rtc")&&!from.equals(me))incoming.signal(peer,msg);
                if(kind.equals("ask"))reply(peer,id,msg);
                db.beginTransaction();
                try{
                    if(kind.equals("history")||kind.equals("missing"))status=restore(peer,msg);
                    else if(kind.equals("text")||kind.equals("file"))accept(from,kind,id,msg,peer);
                    db.execSQL("INSERT OR IGNORE INTO received VALUES(?)",new Object[]{id});
                    db.setTransactionSuccessful();
                }finally{db.endTransaction();}
                call("ack","id",id);
            }catch(Failure f){
                if(f.reason.equals("invalid")||f.reason.equals("size"))skipped.add(id);
                else if(!Arrays.asList("gone","pending","unavailable").contains(f.reason))throw f;
            }catch(GeneralSecurityException|JSONException|IllegalArgumentException e){
                skipped.add(id);status=Lang.t(304);
            }
        }
        try(Cursor c=db.rawQuery("SELECT peer,count(*) FROM unread GROUP BY peer",null)){
            while(c.moveToNext())unseen.put(c.getString(0),c.getInt(1));
        }
        db.execSQL("DELETE FROM parts WHERE stamp<? AND NOT EXISTS (SELECT 1 FROM log WHERE log.id=parts.mid AND log.peer=parts.peer)",new Object[]{System.currentTimeMillis()-7200000L});
        try(android.database.sqlite.SQLiteStatement expire=db.compileStatement("UPDATE requests SET id='',mark=0 WHERE id<>'' AND deadline<?")){
            expire.bindLong(1,System.currentTimeMillis());
            return expire.executeUpdateDelete()>0?Lang.t(302):status;
        }
    }
}
