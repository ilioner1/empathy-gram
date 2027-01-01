package org.empathy.gram;

import android.database.sqlite.SQLiteDatabase;
import java.lang.reflect.Field;
import java.net.*;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;
import static org.empathy.gram.Client.obj;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, qualifiers="fa-rIR-w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LiveTest {
    // Loopback transport in the test source set only. No cleartext paths in the app.
    static class Phone extends Client{
        Phone(){super(RuntimeEnvironment.getApplication());}
        static final javax.crypto.SecretKey fakeKey=new javax.crypto.spec.SecretKeySpec(Box.rand(32),"AES");
        @Override javax.crypto.SecretKey deviceKey(){return fakeKey;}
        @Override JSONObject call(String op,Object... fields)throws Exception{
            JSONObject request=obj(fields).put("op",op);
            if(token!=null)request.put("token",token);
            HttpURLConnection h=(HttpURLConnection)new URL("http://127.0.0.1:8787/v1").openConnection();
            h.setDoOutput(true);h.setRequestMethod("POST");h.setConnectTimeout(5000);h.setReadTimeout(10000);
            h.setRequestProperty("Content-Type","application/json");
            try{
                try(OutputStream os=h.getOutputStream()){os.write(request.toString().getBytes(UTF_8));}
                JSONObject result=new JSONObject(new String(limited(h.getInputStream(),4800000),UTF_8));
                if(result.has("error"))throw new Failure(result.getString("error"));
                return result;
            }finally{h.disconnect();}
        }
        void start(JSONObject account)throws Exception{
            scope=me=account.getString("user");
            token=call("login","proof",Box.hex(Box.rand(32)),"user",me,"pass",account.getString("pass")).getString("token");
            byte[] pair=Box.identity();
            Field identity=Client.class.getDeclaredField("identity");identity.setAccessible(true);identity.set(this,pair);
            Field key=Client.class.getDeclaredField("storage");key.setAccessible(true);key.set(this,Box.rand(32));
            call("bind","pub",Box.pub(pair));initTables(SQLiteDatabase.create(null));
        }
    }
    @Test public void twoPhonesThroughRust()throws Exception{
        String path=System.getenv("EG_TEST_CREDS");
        if("1".equals(System.getenv("EG_ANDROID_INTEGRATION")))assertNotNull(path);
        Assume.assumeNotNull(path);
        Phone a=new Phone(),b=new Phone();
        try{
            a.start(new JSONObject(new String(Files.readAllBytes(Paths.get(path)),UTF_8)));
            b.start(a.call("create","nick","مخاطب"));
            a.call("profile","nick","آزمایش");
            a.sync();b.sync();
            assertEquals("آزمایش",b.users.get(a.me).getString("nick"));
            assertTrue(a.trusted(b.me));assertTrue(b.trusted(a.me));
            a.call("handle","handle","@Empathy_77");b.sync();
            assertEquals("empathy_77",b.users.get(a.me).getString("handle"));
            String pinned=b.pin(a.me);b.users.get(a.me).put("pub",Box.pub(Box.identity()));b.rememberFirstKeys();
            assertFalse(b.trusted(a.me));assertEquals(pinned,b.pin(a.me));b.sync();assertTrue(b.trusted(a.me));
            String code=a.linkCode();Phone paired=new Phone();paired.scope=paired.me=a.me;
            JSONObject bundle=paired.redeem(new JSONObject(new String(Files.readAllBytes(Paths.get(path)),UTF_8)).getString("pass"),code);
            JSONObject root=new JSONObject(new String(Files.readAllBytes(Paths.get(path)),UTF_8));
            paired.token=paired.call("login","user",a.me,"pass",root.getString("pass"),"proof",bundle.getString("proof")).getString("token");
            Field linkedId=Client.class.getDeclaredField("identity");linkedId.setAccessible(true);
            linkedId.set(paired,Box.dec.decode(bundle.getString("identity")));
            Field localKey=Client.class.getDeclaredField("storage");localKey.setAccessible(true);localKey.set(paired,Box.rand(32));
            paired.initTables(SQLiteDatabase.create(null));paired.sync();
            assertEquals(2,a.call("devices").getJSONArray("list").length());
            assertEquals(a.pin(b.me),paired.pin(b.me));
            a.publish(b.me,obj("text","پیام آزمایشی"),null);
            paired.sync();assertEquals("پیام آزمایشی",paired.messages(b.me,10,"").get(0).getString("text"));
            b.sync();assertEquals("پیام آزمایشی",b.messages(a.me,10,"").get(0).getString("text"));
            String room=a.createRoom("آزمون",Collections.singletonList(b.me),false);
            a.sync();b.sync();assertTrue(b.rooms.containsKey(room));
            a.manage(room,1,"promote",b.me,"");b.sync();assertTrue(Client.admin(b.rooms.get(room),b.me));
            b.manage(room,2,"rename","","Updated");a.sync();assertEquals("Updated",a.rooms.get(room).getString("name"));
            a.publish(room,obj("text","group"),null);b.sync();assertEquals(1,b.messages(room,10,"").size());
            final String[] signal={""};b.incoming=(peer,s)->signal[0]=s.optString("sdp");
            a.push(b.me,"rtc",obj("from",a.me,"sid",Box.id(),"type","offer","sdp","call-test"));b.sync();assertEquals("call-test",signal[0]);
            a.call("revoke","id",Box.fp(bundle.getString("proof")));paired.close();
            a.stories.post(Collections.singletonList(b.me),"آزمایش استوری","",null,1);
            b.sync();JSONObject story=b.stories.feed().get(0);
            assertEquals("آزمایش استوری",story.getString("text"));assertFalse(story.has("audience"));
            b.stories.view(story);a.sync();
            assertTrue(a.stories.feed().get(0).getJSONObject("views").has(b.me));
            a.stories.remove(story.getString("id"));b.sync();
            assertTrue(b.stories.feed().isEmpty());assertTrue(a.stories.feed().isEmpty());
            byte[] photo=Box.rand(Client.PART+123);
            b.stories.post(Collections.singletonList(a.me),"دو قطعه","image/jpeg",photo,2);
            a.sync();JSONObject media=a.stories.feed().get(0);
            assertArrayEquals(photo,a.attachment("s:"+b.me,media.getString("id")));
            assertEquals(0,a.call("sync").getJSONArray("mail").length());
            assertEquals(1,b.messages(a.me,10,"").size());
            a.stories.prune(System.currentTimeMillis()+Stories.DAY+1000);
            assertTrue(a.stories.feed().isEmpty());
            assertNull(a.get("s:"+b.me,media.getString("id")));
            try{a.call("profile","nick"," ");fail();}catch(Client.Failure e){assertEquals("invalid",e.reason);}
            JSONObject user=a.call("create","nick","Cold start");
            Phone first=new Phone();first.open("chat.example.org",user.getString("user"),user.getString("pass"),"");
            String prior=first.token;first.close();
            Phone restored=new Phone();restored.open(restored.prefs.getString("host",""),restored.prefs.getString("me",""),null,null);
            assertEquals(prior,restored.token);assertEquals("Cold start",restored.nick);restored.close();
        }finally{a.close();b.close();}
    }
}