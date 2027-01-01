package org.empathy.gram;

import android.database.sqlite.SQLiteDatabase;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.lang.reflect.Field;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;
import static org.empathy.gram.Client.obj;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, qualifiers="fa-rIR-w393dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhoneTest {
    static final String A="sample-alice", B="sample-bob";
    Main a;
    void frame(String key)throws Exception{
        View root=a.dialog!=null&&a.dialog.isShowing()?a.dialog.findViewById(android.R.id.content):a.root;
        if(root!=a.root&&root instanceof ViewGroup)((ViewGroup)root).getChildAt(0).setTranslationX(0);
        if(root!=a.root&&root instanceof ViewGroup&&((ViewGroup)root).getChildAt(0) instanceof ScrollView)
            ((ScrollView)((ViewGroup)root).getChildAt(0)).getChildAt(0).setTranslationY(0);
        int width=a.d(393),height=a.d(850);
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
        Bitmap bmp=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        root.setAlpha(1);a.stage.setAlpha(1);a.stage.setTranslationX(0);root.draw(new Canvas(bmp));
        File dir=new File(System.getProperty("eg.frames"));dir.mkdirs();
        try(FileOutputStream out=new FileOutputStream(new File(dir,key+".png"))){bmp.compress(Bitmap.CompressFormat.PNG,100,out);}
        if(Arrays.asList("dialogs","chat","photo","settings","english","profile","login").contains(key)){
            Bitmap small=Bitmap.createScaledBitmap(bmp,314,680,true);
            try(FileOutputStream out=new FileOutputStream(new File(dir,key+".jpg"))){small.compress(Bitmap.CompressFormat.JPEG,82,out);}
            small.recycle();
        }
        bmp.recycle();
    }
    @Test public void fullGroup() throws Exception {
        byte[] owner=Box.identity();
        Map<String,byte[]> phones=new LinkedHashMap<>();
        Map<String,List<JSONObject>> delivered=new LinkedHashMap<>();
        Client sender=new Client(RuntimeEnvironment.getApplication()){
            @Override JSONObject call(String op,Object... fields)throws Exception{
                if("group".equals(op)){
                    JSONObject request=obj(fields);
                    return obj("room",obj("id",request.getString("room"),"owner",A,"name",request.getString("name"),
                        "users",request.getJSONArray("users"),"revision",1,"admins",new JSONArray(),"muted",new JSONArray(),"channel",false));
                }
                assertEquals("send",op);
                JSONObject args=obj(fields);String dest=args.getString("target");
                byte[] cipher=Box.dec.decode(args.getString("body"));
                assertTrue(cipher.length<=32768);
                byte[] key=Box.packet(false,phones.get(dest),Box.pub(owner),A,dest,
                    args.getString("kind"),args.getString("id"),Box.dec.decode(args.getJSONObject("wraps").getString(Box.fp(dest))));
                byte[] data=Box.wrap(false,new javax.crypto.spec.SecretKeySpec(key,"AES"),"mail:"+args.getString("id"),cipher);
                delivered.computeIfAbsent(dest,k->new ArrayList<>()).add(
                    new JSONObject(new String(data,java.nio.charset.StandardCharsets.UTF_8)));
                return obj();
            }
        };
        sender.me=A;sender.scope="seventy";sender.initTables(SQLiteDatabase.create(null));
        Field identity=Client.class.getDeclaredField("identity");identity.setAccessible(true);identity.set(sender,owner);
        Field key=Client.class.getDeclaredField("storage");key.setAccessible(true);key.set(sender,Box.rand(32));
        for(int i=0;i<70;i++){
            String k=String.format(Locale.ROOT,"member-%024d",i);
            phones.put(k,Box.identity());String pk=Box.pub(phones.get(k));
            JSONArray keys=new JSONArray().put(obj("id",Box.fp(k),"pub",pk));
            sender.users.put(k,obj("nick","مخاطب "+i,"user",k,"pub",pk,"keys",keys,"ban",""));
            sender.remember(k,keys);
        }
        List<String> all=new ArrayList<>(phones.keySet());
        try{sender.createRoom("زیاد",all,false);fail("71 accepted");}catch(Client.Failure e){assertEquals("invalid",e.reason);}
        try{sender.createRoom("کانال",all.subList(0,32),true);fail("33 accepted");}catch(Client.Failure e){assertEquals("invalid",e.reason);}
        assertTrue(delivered.isEmpty());assertTrue(sender.rooms.isEmpty());
        List<String> invited=all.subList(0,69);
        String rid=sender.createRoom("گروه بزرگ",invited,false);
        sender.publish(rid,obj("text","سلام به همه"),null);
        assertEquals(69,delivered.size());
        for(String k:invited){
            List<JSONObject> got=delivered.get(k);assertEquals(1,got.size());
            assertEquals(70,Client.members(sender.rooms.get(rid)).size());
            assertEquals(rid,got.get(0).getString("room"));assertEquals("سلام به همه",got.get(0).getString("text"));
        }
        Client receiver=new Client(RuntimeEnvironment.getApplication());
        receiver.me=all.get(0);receiver.scope="recipient";receiver.initTables(SQLiteDatabase.create(null));
        key.set(receiver,Box.rand(32));receiver.users.putAll(sender.users);receiver.users.put(A,obj("user",A));
        List<JSONObject> mail=delivered.get(receiver.me);
        JSONObject oversized=new JSONObject(sender.rooms.get(rid).toString());
        oversized.getJSONArray("users").put(all.get(69));
        try{receiver.roster(new JSONArray().put(oversized));fail("Oversized roster");}catch(Client.Failure e){assertEquals("invalid",e.reason);}
        assertTrue(receiver.rooms.isEmpty());
        receiver.roster(new JSONArray().put(sender.rooms.get(rid)));
        for(JSONObject packet:mail)receiver.accept(A,"text",Box.id(),packet);
        assertEquals(1,receiver.messages(rid,10,"").size());
        receiver.close();sender.close();
    }
    @Test public void phone()throws Exception{
        ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup();a=c.get();
        assertFalse(a.open);assertNull(a.root.findViewWithTag("linkCode"));frame("login");
        EditText login=a.root.findViewWithTag("loginUser"),password=a.root.findViewWithTag("password");
        login.setText("test-login");password.setText("temporary");
        c.pause().stop().restart().start().resume();
        assertSame(login,a.root.findViewWithTag("loginUser"));assertEquals("temporary",password.getText().toString());
        a.changeLanguage(false);assertTrue(Lang.en);assertEquals("Login name",((EditText)a.root.findViewWithTag("loginUser")).getHint().toString());
        assertEquals("test-login",((EditText)a.root.findViewWithTag("loginUser")).getText().toString());
        a.changeLanguage(false);assertFalse(Lang.en);
        a.me=A;a.myName="علی";a.master=true;a.scope="test";a.client.host="chat.example.org";
        a.client.me=A;a.client.scope="test";a.client.initTables(SQLiteDatabase.create(null));
        Field key=Client.class.getDeclaredField("storage");key.setAccessible(true);key.set(a.client,Box.rand(32));
        for(String[] person:new String[][]{{B,"سارا"},{"p2","مهرداد"},{"p3","لیلا"},{"p4","نیما"},{"p5","نازنین"}}){
            String k=person[0];a.users.put(k,obj("user",k,"nick",person[1],"pub","fixture","ban",""));
            a.trusted.add(k);a.latest.put(k,obj("text","فردا ساعت چند می‌بینمت؟","at",System.currentTimeMillis(),"from",k));
        }
        a.client.users.putAll(a.users);a.unread.put(B,3);
        String rid="r:"+Box.id();
        a.client.saveRoom(B,obj("name","گروه کتاب‌خوانی","owner",B,"users",new JSONArray(Arrays.asList(A,B)),"id",rid,"channel",false));
        a.rooms.putAll(a.client.rooms);
        for(String author:new String[]{B,"p2","p3","p4"}){
            String storyId=Box.id();
            a.client.accept(author,"text",Box.id(),obj("story",true,"from",author,"mid",storyId,"at",System.currentTimeMillis(),"text","صبح بخیر!"));
        }
        a.feed=a.client.stories.feed();
        assertEquals(4,a.feed.size());
        GlassTabView.preload(a.getApplicationContext());a.myHandle="ali_gram";a.users.get(B).put("handle","sara_91");
        a.home();assertTrue(a.adapter.getItemCount()>7);frame("dialogs");
        a.filter="@SARA_91";a.fillHome();assertEquals(Collections.singletonList(B),a.adapter.keys);a.filter="";
        a.profilePage();frame("profile");a.editHandle();assertNotNull(a.dialog.findViewById(android.R.id.content).findViewWithTag("handleField"));a.dismiss();
        Lang.change(a);a.home();frame("english");assertEquals(View.LAYOUT_DIRECTION_LTR,a.root.getLayoutDirection());
        Lang.change(a);a.home();
        a.settings();frame("settings");a.dismiss();
        a.newRoom(false);
        View picker=a.dialog.findViewById(android.R.id.content);
        ((EditText)picker.findViewWithTag("nameField")).setText("باشگاه کتاب‌خوانی");
        LinearLayout options=picker.findViewWithTag("choices");
        ((CheckBox)options.getChildAt(0)).setChecked(true);
        ((CheckBox)options.getChildAt(1)).setChecked(true);
        frame("group");a.dismiss();
        a.storyComposer(null);frame("compose");a.dismiss();
        a.storyViewer(Collections.singletonList(obj("from",A,"at",System.currentTimeMillis(),"text","امروز اولین برف سال بارید ☃","style",1,"id",Box.id())),0);
        frame("story");a.dismiss();
        a.wallpaper=a.renderPattern();
        a.peer=B;a.showChat("");assertNotNull(a.composer);
        a.open=true;a.active=true;
        String sid=Box.id(),origin=Box.id();
        a.calls.signal(B,obj("sid",sid,"origin",origin,"type","offer","sdp","mock","from",B,"at",System.currentTimeMillis()));
        assertTrue(a.calls.busy());assertTrue(a.calls.panel.isShowing());
        a.calls.signal(B,obj("sid",sid,"origin",Box.id(),"type","end","from",B,"at",System.currentTimeMillis()));
        assertTrue(a.calls.busy());
        a.calls.signal(B,obj("sid",sid,"origin",origin,"recipient",Box.id(),"type","picked","from",B,"at",System.currentTimeMillis()));
        assertFalse(a.calls.busy());a.open=false;
        String mid=Box.id();
        a.client.accept(B,"text",mid,obj("from",B,"text","سلام، عکس‌های سفر رو دیدی؟","at",10000));
        a.client.save(Box.id(),B,"text",obj("from",A,"text","آره، خیلی خوب شدن!","quote","سلام، عکس‌های سفر رو دیدی؟","at",20000,"seen",true));
        a.client.accept(B,"text",Box.id(),obj("from",B,"text","🥰","sticker",true,"at",30000));
        a.client.applyEvent(A,B,obj("op","edit","target",mid,"text","forged"));
        assertNotEquals("forged",a.client.get(B,mid).getString("text"));
        a.client.applyEvent(A,B,obj("op","react","target",mid,"text","❤️"));
        byte[] data=Box.rand(Client.PART+40);
        String file=Box.id();
        for(int n:new int[]{1,0}){
            a.client.accept(B,"file",Box.id(),obj("from",B,"mid",file,"part",n,"size",data.length,"count",2,"at",40000,
                "mime","audio/mp4","text","voice.m4a","voice",true,
                "data",Box.enc.encodeToString(Arrays.copyOfRange(data,n*Client.PART,Math.min(data.length,(n+1)*Client.PART)))));
        }
        assertArrayEquals(data,a.client.attachment(B,file));
        assertEquals(1,a.client.messages(B,10,"سفر").size());
        a.shown=a.client.messages(B,50,"");assertEquals(4,a.shown.size());a.paintMessages(true);frame("chat");
        assertTrue("Persian message should fit",a.rows.findViewWithTag(mid) instanceof ViewGroup && ((ViewGroup)a.rows.findViewWithTag(mid)).getChildAt(0).getWidth()>a.d(120));
        // A delayed attachment over the old 6 MB cutoff. It must appear with zero taps.
        Bitmap picture=Bitmap.createBitmap(900,620,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(picture);Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        pen.setShader(new LinearGradient(0,0,0,620,0xff74baf4,0xffffded0,Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,900,620,pen);pen.setShader(null);pen.setColor(0xffffecbf);canvas.drawCircle(608,210,76,pen);
        for(int i=0;i<3;i++){
            Path ridge=new Path();ridge.moveTo(0,620);
            for(int x=0;x<=900;x++)ridge.lineTo(x,(float)(310+97*i+58*Math.sin(x*.009+i*2)+29*Math.cos(x*.015+i)));
            ridge.lineTo(900,620);ridge.close();pen.setColor(new int[]{0xff759aac,0xff49748c,0xff24435a}[i]);canvas.drawPath(ridge,pen);
        }
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        assertTrue(picture.compress(Bitmap.CompressFormat.JPEG,90,bytes));
        byte[] image=Arrays.copyOf(bytes.toByteArray(),6300000);
        String photo=Box.id();int chunks=(image.length+Client.PART-1)/Client.PART;
        for(int n=0;n<chunks;n++)a.client.putPart(B,photo,n,Arrays.copyOfRange(image,n*Client.PART,Math.min(image.length,(n+1)*Client.PART)));
        a.client.save(photo,B,"file",obj("from",B,"text","mountains.jpg","mime","image/jpeg","at",60000,"size",image.length,"count",chunks));
        a.client.stories.prune(System.currentTimeMillis());
        assertArrayEquals(image,a.client.attachment(B,photo));
        a.shown=a.client.messages(B,50,"");a.paintMessages(true);
        frame("photo_pending");
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        a.worker.submit(()->{}).get(25,java.util.concurrent.TimeUnit.SECONDS);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        ImageView tile=a.rows.findViewWithTag("inline:"+photo);
        assertNotNull(tile);assertNotNull("No automatic photo preview",tile.getDrawable());
        assertTrue(a.pictures.get(B+"/"+photo).getWidth()<=720);
        frame("photo");
        a.stickers();assertEquals(View.VISIBLE,a.palette.getVisibility());
        a.colors(true);a.showChat("");a.paintMessages(true);frame("night");
        a.peer="bot";a.admin();frame("admin");
        a.client.applyEvent(B,B,obj("op","remove","target",mid,"text",""));assertNull(a.client.get(B,mid));
        a.client.accept(B,"text",Box.id(),obj("from",B,"text","گروه","room",rid,"at",50000));
        assertEquals(1,a.client.messages(rid,10,"").size());
        a.client.rooms.get(rid).put("channel",true);
        try{a.client.destinations(rid);fail("channel subscriber cannot publish");}catch(Client.Failure expected){}
        for(int i=0;i<70;i++){
            String k="test-member-"+i;a.users.put(k,obj("nick","مخاطب "+i,"ban","","user",k));a.trusted.add(k);
        }
        a.newRoom(false);
        View fullPicker=a.dialog.findViewById(android.R.id.content);
        LinearLayout choices=fullPicker.findViewWithTag("choices");
        for(int i=0;i<69;i++)((CheckBox)choices.getChildAt(i)).setChecked(true);
        assertFalse(choices.getChildAt(69).isEnabled());
        EditText search=fullPicker.findViewWithTag("memberSearch");search.setText("test-member-69");
        assertEquals(View.GONE,choices.getChildAt(0).getVisibility());
        search.setText("");assertTrue(((CheckBox)choices.getChildAt(0)).isChecked());
        ((CheckBox)choices.getChildAt(0)).setChecked(false);assertTrue(choices.getChildAt(69).isEnabled());
        a.dismiss();c.pause().stop().destroy();
    }
}
