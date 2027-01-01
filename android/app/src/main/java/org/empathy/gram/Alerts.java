package org.empathy.gram;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.concurrent.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import org.json.*;

// Poll with a revocable notification-only grant. Never open the message vault here.
public final class Alerts extends Service {
    static final String RUN="watch",MSG="messages",RING="incoming";
    static volatile boolean visible;
    static final int SERVICE=81,NEW=82,PHONE=83;
    final ScheduledExecutorService loop=Executors.newSingleThreadScheduledExecutor();
    volatile String wake,host;
    String last="";
    NotificationManager manager;
    static void enable(Context c,String host,String key){
        c.startForegroundService(new Intent(c,Alerts.class).putExtra("host",host).putExtra("wake",key));
    }
    static void disable(Context c){c.stopService(new Intent(c,Alerts.class));clear(c);}
    static void clear(Context c){
        NotificationManager n=c.getSystemService(NotificationManager.class);
        n.cancel(NEW);n.cancel(PHONE);
    }
    Notification.Builder build(String channel,String title,String description){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,channel).setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title).setContentText(description).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_SECRET).setAutoCancel(true);
    }
    @Override public void onCreate(){
        super.onCreate();manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(RUN,"اتصال پس‌زمینه",NotificationManager.IMPORTANCE_LOW));
        manager.createNotificationChannel(new NotificationChannel(MSG,"پیام تازه",NotificationManager.IMPORTANCE_DEFAULT));
        manager.createNotificationChannel(new NotificationChannel(RING,"تماس ورودی",NotificationManager.IMPORTANCE_HIGH));
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,Alerts.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE);
        startForeground(SERVICE,build(RUN,"Empathy Gram","بررسی پیام و تماس در پس‌زمینه").setOngoing(true).setAutoCancel(false)
            .addAction(android.R.drawable.ic_delete,"توقف",stop).build());
        loop.scheduleWithFixedDelay(this::poll,1,7,TimeUnit.SECONDS);
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||"STOP".equals(i.getAction())){
            getSharedPreferences("vault",0).edit().putBoolean("alerts",false).apply();stopSelf();
        }else{host=i.getStringExtra("host");wake=i.getStringExtra("wake");}
        return START_NOT_STICKY;
    }
    void poll(){
        String grant=wake;if(grant==null||visible)return;
        HttpsURLConnection http=null;
        try{
            http=(HttpsURLConnection)new URL("https://"+Client.domain(host)+"/v1").openConnection();
            http.setInstanceFollowRedirects(false);http.setUseCaches(false);http.setConnectTimeout(6000);http.setReadTimeout(6000);
            http.setRequestMethod("POST");http.setDoOutput(true);http.setRequestProperty("Content-Type","application/json");
            try(java.io.OutputStream out=http.getOutputStream()){out.write(Client.obj("op","poll","wake",grant).toString().getBytes(StandardCharsets.UTF_8));}
            JSONObject response=new JSONObject(new String(Client.limited(http.getInputStream(),2048),StandardCharsets.UTF_8));
            if(!grant.equals(wake)||visible)return;
            if(response.has("error")){stopSelf();return;}
            String event=response.optString("event");
            if(event.isEmpty()){last="";clear(this);return;}
            if(event.equals(last))return;
            last=event;boolean call=response.optBoolean("call");
            Notification.Builder note=build(call?RING:MSG,"Empathy Gram",call?"رویداد تماس • برای بررسی برنامه را باز کن":"پیام تازه داری");
            if(call)note.setTimeoutAfter(45000);
            manager.notify(call?PHONE:NEW,note.build());
        }catch(Exception ignored){}finally{if(http!=null)http.disconnect();}
    }
    @Override public void onDestroy(){wake=null;loop.shutdownNow();clear(this);super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}