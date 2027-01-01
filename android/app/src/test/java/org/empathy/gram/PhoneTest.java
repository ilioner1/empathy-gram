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
        View root=a.root;
        int width=a.d(393),height=a.d(850);
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
        Bitmap bmp=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        root.setAlpha(1);a.stage.setAlpha(1);a.stage.setTranslationX(0);root.draw(new Canvas(bmp));
        File dir=new File(System.getProperty("eg.frames"));dir.mkdirs();
        try(FileOutputStream out=new FileOutputStream(new File(dir,key+".png"))){bmp.compress(Bitmap.CompressFormat.PNG,100,out);}
        bmp.recycle();
    }
    @Test public void phone()throws Exception{
        ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup();a=c.get();
        assertFalse(a.open);frame("login");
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
        a.home();assertTrue(a.rows.getChildCount()>8);frame("dialogs");
        a.wallpaper=a.renderPattern();
        a.peer=B;a.showChat("");assertNotNull(a.composer);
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
        a.stickers();assertEquals(View.VISIBLE,a.palette.getVisibility());
        a.colors(true);a.showChat("");a.paintMessages(true);frame("night");
        a.peer="bot";a.admin();frame("admin");
        a.client.applyEvent(B,B,obj("op","remove","target",mid,"text",""));assertNull(a.client.get(B,mid));
        a.client.accept(B,"text",Box.id(),obj("from",B,"text","گروه","room",rid,"at",50000));
        assertEquals(1,a.client.messages(rid,10,"").size());
        a.client.rooms.get(rid).put("channel",true);
        try{a.client.destinations(rid);fail("channel subscriber cannot publish");}catch(Client.Failure expected){}
        c.pause().stop().destroy();
    }
}
