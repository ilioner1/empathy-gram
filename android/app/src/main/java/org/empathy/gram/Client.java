package org.empathy.gram;

import android.content.*;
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

final class Client {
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
    final SharedPreferences prefs;
    final Context context;
    SQLiteDatabase db;
    String host,me,scope,token,nick;
    boolean master;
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
        JSONObject args=obj(fields).put("op",op);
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
    private SecretKey deviceKey()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias("eg1"))return (SecretKey)ks.getKey("eg1",null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder("eg1",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes("GCM").setEncryptionPaddings("NoPadding").setUnlockedDeviceRequired(true)
            .setUserAuthenticationRequired(true).setUserAuthenticationValidityDurationSeconds(300).build());
        return g.generateKey();
    }
    void open(String h,String u,String password)throws Exception{
        close();
        host=domain(h);me=u.trim();scope=fp(host+"|"+me);
        device=deviceKey();
        if(password==null){
            String saved=prefs.getString("session",null);
            if(saved==null)throw new Failure("session");
            token=new String(wrap(false,device,"token:"+scope,dec.decode(saved)),UTF_8);
        }else{
            token=call("login","user",me,"pass",password).getString("token");
            if(!prefs.edit().putString("session",enc.encodeToString(wrap(true,device,"token:"+scope,token.getBytes(UTF_8))))
                    .putString("host",host).putString("me",me).commit())throw new IOException();
        }
        JSONObject r=call("unlock");
        nick=r.getString("nick");master=r.getBoolean("master");
        byte[] server=dec.decode(r.getString("share"));
        SecretKey inner=new SecretKeySpec(server,"AES");Arrays.fill(server,(byte)0);
        String saved=prefs.getString(scope,null);
        byte[] plain;
        if(saved==null){
            if(!r.getString("pub").isEmpty())throw new Failure("device");
            plain=join(identity(),rand(32));
            byte[] locked=wrap(true,device,scope,wrap(true,inner,scope,plain));
            if(!prefs.edit().putString(scope,enc.encodeToString(locked)).commit())throw new IOException();
        }else plain=wrap(false,inner,scope,wrap(false,device,scope,dec.decode(saved)));
        identity=Arrays.copyOfRange(plain,0,97);storage=Arrays.copyOfRange(plain,97,129);Arrays.fill(plain,(byte)0);
        if(r.getString("pub").isEmpty())call("bind","pub",pub(identity));
        else if(!r.getString("pub").equals(pub(identity)))throw new Failure("device");
        db=context.openOrCreateDatabase("eg-"+scope,0,null);
        db.execSQL("CREATE TABLE IF NOT EXISTS log(id TEXT PRIMARY KEY,peer TEXT,stamp INTEGER,kind TEXT,body BLOB)");
        db.execSQL("CREATE INDEX IF NOT EXISTS history ON log(peer,stamp)");
        db.execSQL("CREATE TABLE IF NOT EXISTS received(id TEXT PRIMARY KEY)");
        db.execSQL("CREATE TABLE IF NOT EXISTS requests(peer TEXT PRIMARY KEY,id TEXT,deadline INTEGER,mark INTEGER)");
    }
    void close(){
        if(identity!=null)Arrays.fill(identity,(byte)0);
        if(storage!=null)Arrays.fill(storage,(byte)0);
        storage=identity=null;device=null;token=null;master=false;
        if(db!=null)db.close();db=null;users.clear();unseen.clear();
    }
    String pin(String peer){return prefs.getString(scope+":"+peer,"");}
    String fingerprint(String peer)throws Exception{
        String a=me+":"+pub(identity),b=peer+":"+users.get(peer).getString("pub");
        return fp(a.compareTo(b)<0?a+"|"+b:b+"|"+a).replaceAll("(.{4})","$1 ").trim();
    }
    void verify(String peer,String expected)throws Exception{
        if(!fingerprint(peer).equals(expected)||!pin(peer).isEmpty())throw new Failure("key");
        String pk=users.get(peer).getString("pub");
        if(dec.decode(pk).length!=65)throw new Failure("key");
        if(!prefs.edit().putString(scope+":"+peer,pk).commit())throw new IOException();
    }
    boolean trusted(String peer){
        JSONObject u=users.get(peer);
        return u!=null&&!pin(peer).isEmpty()&&pin(peer).equals(u.optString("pub"));
    }
    byte[] local(boolean seal,String id,String peer,String kind,byte[] data)throws Exception{
        return wrap(seal,new SecretKeySpec(storage,"AES"),scope+"|"+id+"|"+peer+"|"+kind,data);
    }
    void save(String id,String peer,String kind,JSONObject message)throws Exception{
        if(!id.matches("[0-9a-f]{32}"))throw new Failure("invalid");
        String from=message.getString("from");
        if(!from.equals(me)&&!from.equals(peer))throw new Failure("invalid");
        byte[] cipher=local(true,id,peer,kind,message.toString().getBytes(UTF_8));
        db.execSQL("INSERT OR IGNORE INTO log VALUES(?,?,?,?,?)",new Object[]{id,peer,message.getLong("at"),kind,cipher});
    }
    JSONObject record(Cursor c)throws Exception{
        String id=c.getString(0),peer=c.getString(1),kind=c.getString(2);
        return new JSONObject(new String(local(false,id,peer,kind,c.getBlob(3)),UTF_8)).put("id",id).put("kind",kind);
    }
    List<JSONObject> messages(String peer,int limit)throws Exception{
        List<JSONObject> out=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT id,peer,kind,body FROM log WHERE peer=? ORDER BY stamp DESC,rowid DESC LIMIT "+limit,new String[]{peer})){
            while(c.moveToNext()){JSONObject m=record(c);m.remove("data");out.add(m);}
        }
        Collections.reverse(out);return out;
    }
    byte[] attachment(String peer,String id)throws Exception{
        try(Cursor c=db.rawQuery("SELECT id,peer,kind,body FROM log WHERE peer=? AND id=? AND kind='file'",new String[]{peer,id})){
            if(!c.moveToFirst())throw new Failure("gone");
            return dec.decode(record(c).getString("data"));
        }
    }
    String push(String peer,String kind,JSONObject value)throws Exception{
        if(!trusted(peer))throw new Failure("key");
        String id=id();
        byte[] b=packet(true,identity,pin(peer),me,peer,kind,id,value.toString().getBytes(UTF_8));
        call("send","target",peer,"kind",kind,"id",id,"body",enc.encodeToString(b));
        return id;
    }
    void send(String peer,String text,byte[] file)throws Exception{
        String kind=file==null?"text":"file";
        JSONObject m=obj("from",me,"at",System.currentTimeMillis(),"text",text);
        if(file!=null)m.put("data",enc.encodeToString(file));
        String id=push(peer,kind,m);save(id,peer,kind,m);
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
            save(m.getString("id"),peer,"text",m);
        }
        db.execSQL("UPDATE requests SET id='',mark=? WHERE peer=?",new Object[]{answer.getLong("next"),peer});
        return arr.length()==0?"این گفت‌وگو در دسترس نیست":"بازیابی شد • برای پیام‌های قدیمی‌تر دوباره درخواست بده";
    }
    String sync()throws Exception{
        JSONObject r=call("sync");JSONArray list=r.getJSONArray("users"),mail=r.getJSONArray("mail");
        users.clear();unseen.clear();
        for(int i=0;i<list.length();i++){JSONObject u=list.getJSONObject(i);users.put(u.getString("user"),u);}
        String status="";int processed=0;
        for(int i=0;i<mail.length();i++){
            JSONObject item=mail.getJSONObject(i);
            String peer=item.getString("sender"),kind=item.getString("kind"),id=item.getString("id");
            unseen.put(peer,unseen.getOrDefault(peer,0)+1);
            if(!trusted(peer)||processed>=8||Thread.currentThread().isInterrupted())continue;
            processed++;
            try(Cursor c=db.rawQuery("SELECT 1 FROM received WHERE id=?",new String[]{id})){
                if(c.moveToFirst()){call("ack","id",id);continue;}
            }
            try{
                byte[] b=dec.decode(call("fetch","id",id).getString("body"));
                byte[] decrypted=packet(false,identity,pin(peer),peer,me,kind,id,b);
                JSONObject msg=new JSONObject(new String(decrypted,UTF_8));
                if(kind.equals("ask"))reply(peer,id,msg);
                if(kind.equals("file")&&decrypted.length>1500000)throw new Failure("invalid");
                db.beginTransaction();
                try{
                    if(kind.equals("history")||kind.equals("missing"))status=restore(peer,msg);
                    else if(kind.equals("text")||kind.equals("file")){
                        if(!peer.equals(msg.getString("from")))throw new Failure("invalid");
                        save(id,peer,kind,msg);
                    }
                    db.execSQL("INSERT OR IGNORE INTO received VALUES(?)",new Object[]{id});
                    db.setTransactionSuccessful();
                }finally{db.endTransaction();}
                call("ack","id",id);
            }catch(Failure f){if(!Arrays.asList("invalid","gone","unavailable").contains(f.reason))throw f;}
            catch(GeneralSecurityException|JSONException|IllegalArgumentException e){status="پیام نامعتبر دریافت شد";}
        }
        try(android.database.sqlite.SQLiteStatement expire=db.compileStatement("UPDATE requests SET id='',mark=0 WHERE id<>'' AND deadline<?")){
            expire.bindLong(1,System.currentTimeMillis());
            return expire.executeUpdateDelete()>0?"این گفت‌وگو در دسترس نیست":status;
        }
    }
}
