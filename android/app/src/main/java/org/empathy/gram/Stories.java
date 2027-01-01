package org.empathy.gram;

import android.database.Cursor;
import java.util.*;
import org.json.*;
import static org.empathy.gram.Client.obj;
import static java.nio.charset.StandardCharsets.UTF_8;

// Only the intended device receives each encrypted copy. No public audience index.
final class Stories {
    static final long DAY=86400000L;
    static final int MAX_BYTES=8*1024*1024;
    final Client c;
    Stories(Client owner){c=owner;}
    void setup(){
        c.db.execSQL("CREATE TABLE IF NOT EXISTS story_removed(author TEXT,mid TEXT,stamp INTEGER,PRIMARY KEY(author,mid))");
        c.db.execSQL("CREATE INDEX IF NOT EXISTS story_age ON log(stamp) WHERE peer GLOB 's:*'");
        prune(System.currentTimeMillis());
    }
    void prune(long now){
        String[] time={Long.toString(now-DAY)};
        try(Cursor cur=c.db.rawQuery("SELECT peer,id FROM log WHERE peer GLOB 's:*' AND stamp<=?",time)){
            while(cur.moveToNext())c.erase(cur.getString(0),cur.getString(1));
        }
        c.db.delete("story_removed","stamp<?",time);
    }
    List<JSONObject> feed()throws Exception{
        long now=System.currentTimeMillis();prune(now);
        List<JSONObject> out=new ArrayList<>();
        try(Cursor cur=c.db.rawQuery("SELECT id,peer,kind,body FROM log WHERE peer GLOB 's:*' AND stamp>? ORDER BY stamp DESC,rowid DESC LIMIT 300",new String[]{Long.toString(now-DAY)})){
            while(cur.moveToNext())out.add(c.record(cur));
        }
        return out;
    }
    void update(String p,String id,JSONObject m)throws Exception{
        c.db.execSQL("UPDATE log SET body=? WHERE id=? AND peer=?",new Object[]{c.local(true,id,p,m.getString("kind"),m.toString().getBytes(UTF_8)),id,p});
    }
    void view(JSONObject story)throws Exception{
        String author=story.getString("from"),id=story.getString("id"),p="s:"+author;
        JSONObject current=c.get(p,id);
        if(c.me.equals(author)||current==null||current.optBoolean("viewed"))return;
        if(c.prefs.getBoolean(c.scope+"/storyReceipts",true)&&c.trusted(author))
            c.push(author,"text",obj("op","storyView","target",id,"from",c.me));
        update(p,id,current.put("viewed",true));
    }
    void remove(String id)throws Exception{
        String p="s:"+c.me;
        JSONObject m=c.get(p,id);if(m==null)return;
        JSONArray audience=m.getJSONArray("audience");int errors=0;
        for(int i=0;i<audience.length();i++){
            try{c.push(audience.getString(i),"text",obj("op","storyRemove","target",id,"from",c.me));}
            catch(Exception e){c.check();errors++;}
        }
        if(errors>0)throw new Client.Failure("partial");
        c.erase(p,id);
    }
    void event(String author,JSONObject m)throws Exception{
        String id=m.getString("target");if(!Client.valid(id))throw new Client.Failure("invalid");
        if("storyRemove".equals(m.optString("op"))){
            c.db.execSQL("INSERT OR REPLACE INTO story_removed VALUES(?,?,?)",new Object[]{author,id,System.currentTimeMillis()});
            c.erase("s:"+author,id);return;
        }
        String p="s:"+c.me;
        JSONObject current=c.get(p,id);if(current==null)return;
        JSONArray audience=current.getJSONArray("audience");
        for(int i=0;i<audience.length();i++)if(author.equals(audience.getString(i))){
            JSONObject views=current.getJSONObject("views");
            views.put(author,true);update(p,id,current);return;
        }
    }
    boolean accept(String author,String kind,JSONObject m)throws Exception{
        String id=m.getString("mid");long now=System.currentTimeMillis(),stamp=m.getLong("at");
        if(stamp<=now-DAY)return false;
        if(!Client.valid(id)||stamp>now+300000||m.has("op")||m.has("room")||m.optString("text").length()>700)
            throw new Client.Failure("invalid");
        if("file".equals(kind)&&(!mediaType(m.optString("mime"))||m.getInt("size")>MAX_BYTES))throw new Client.Failure("invalid");
        try(Cursor cur=c.db.rawQuery("SELECT 1 FROM story_removed WHERE author=? AND mid=?",new String[]{author,id})){
            if(cur.moveToFirst())return false;
        }
        m.remove("audience");m.remove("views");m.remove("viewed");
        return true;
    }
    static boolean mediaType(String mime){return mime.startsWith("image/")||mime.startsWith("video/");}
    void post(List<String> audience,String caption,String mime,byte[] media,int style)throws Exception{
        if(audience.isEmpty()||audience.size()>69||audience.size()!=new HashSet<>(audience).size()
                ||caption.length()>700||media==null&&caption.trim().isEmpty())throw new Client.Failure("invalid");
        for(String k:audience)if(!c.trusted(k)||!c.users.get(k).optString("ban").isEmpty())throw new Client.Failure("unavailable");
        if(media!=null&&(media.length==0||media.length>MAX_BYTES||!mediaType(mime)))throw new Client.Failure("storySize");
        String mid=Box.id(),p="s:"+c.me,kind=media==null?"text":"file";
        JSONObject m=obj("from",c.me,"story",true,"text",caption,"at",System.currentTimeMillis(),"mid",mid,"style",style);
        int chunks=media==null?1:(media.length+Client.PART-1)/Client.PART;
        if(media!=null)m.put("size",media.length).put("count",chunks).put("mime",mime);
        for(int i=0;media!=null&&i<chunks;i++){
            int off=i*Client.PART;c.putPart(p,mid,i,Arrays.copyOfRange(media,off,Math.min(media.length,off+Client.PART)));
        }
        JSONObject local=new JSONObject(m.toString()).put("audience",new JSONArray(audience)).put("views",new JSONObject());
        c.save(mid,p,kind,local);
        for(String k:audience){
            for(int i=0;i<chunks;i++){
                if(media!=null){
                    int off=i*Client.PART;
                    m.put("part",i).put("data",Box.enc.encodeToString(Arrays.copyOfRange(media,off,Math.min(media.length,off+Client.PART))));
                }
                c.push(k,kind,m);
            }
        }
    }
}
