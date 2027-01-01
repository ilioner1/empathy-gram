package org.empathy.gram;
import android.app.*;
import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.webrtc.*;
import org.json.*;

// Test-only instrumentation: both ends use the production call setup on one AVD.
// Substitute synthetic YUV frames and in-process signaling for two physical cameras and the relay.
public class MediaCheck extends Instrumentation {
    Main screen;
    final AtomicBoolean audio=new AtomicBoolean(),video=new AtomicBoolean(),ice=new AtomicBoolean();
    class End extends Calls {
        End other;String who;
        End(String key){super(screen);who=key;}
        @Override void finish(boolean send,String reason){
            android.util.Log.i("MediaCheck",who+" ended "+reason);super.finish(send,reason);
        }
        @Override void tell(String type,String sdp){
            android.util.Log.i("MediaCheck",who+" "+type);
            String key=id,recipient=remoteInstance;
            screen.ui.post(()->{
                try{
                    other.signal(who,Client.obj("origin",instance,"recipient",recipient,"sid",key,"type",type,"from",who,"video",true,"sdp",sdp,"at",System.currentTimeMillis()));
                    if("offer".equals(type)&&other.busy())other.permit();
                }catch(Exception ex){throw new RuntimeException(ex);}
            });
        }
        @Override void addCamera(){
            source=factory.createVideoSource(false);
            camera=factory.createVideoTrack("video",source);camera.addSink(local);
            pc.addTrack(camera,Collections.singletonList("call"));
            source.getCapturerObserver().onCapturerStarted(true);frame();
        }
        void frame(){
            if(source==null)return;
            VideoFrame f=new VideoFrame(JavaI420Buffer.allocate(320,240),0,System.nanoTime());
            source.getCapturerObserver().onFrameCaptured(f);f.release();
            screen.ui.postDelayed(this::frame,80);
        }
        void stats(){
            if(pc==null)return;
            if(connected&&other.connected)ice.set(true);
            pc.getStats(report->{
                for(RTCStats stat:report.getStatsMap().values()){
                    if(!"inbound-rtp".equals(stat.getType()))continue;
                    Map<String,Object> fields=stat.getMembers();
                    String kind=String.valueOf(fields.get("kind"));
                    Object packets=fields.get("packetsReceived"),decoded=fields.get("framesDecoded");
                    if("audio".equals(kind)&&packets instanceof Number&&((Number)packets).longValue()>0)MediaCheck.this.audio.set(true);
                    if("video".equals(kind)&&decoded instanceof Number&&((Number)decoded).longValue()>0)MediaCheck.this.video.set(true);
                }
            });
        }
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        try{
            screen=(Main)startActivitySync(new Intent(getTargetContext(),Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();
            runOnMainSync(()->{
                if((screen.getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE)!=0)
                    throw new AssertionError("Main window is still secure");
            });
            // Exercise the production Keystore configuration without a lock-screen credential.
            if(screen.root.findViewWithTag("linkCode")!=null)throw new AssertionError("Unexpected pairing form");
            byte[] sample=Box.rand(32);
            byte[] sealed=Box.wrap(true,screen.client.deviceKey(),"instrumentation",sample);
            if(!Arrays.equals(sample,Box.wrap(false,screen.client.deviceKey(),"instrumentation",sealed)))
                throw new AssertionError("Keystore round trip failed");
            boolean visible=false;
            for(int attempt=0;attempt<6&&!visible;attempt++){
                Thread.sleep(500);
                android.graphics.Bitmap raw=getUiAutomation().takeScreenshot();
                if(raw==null)continue;
                android.graphics.Bitmap pixels=raw.copy(android.graphics.Bitmap.Config.ARGB_8888,false);
                raw.recycle();
                int w=pixels.getWidth(),h=pixels.getHeight();
                java.util.Set<Integer> colors=new java.util.HashSet<>();
                for(int y=h/5;y<4*h/5;y+=5)for(int x=w/8;x<7*w/8;x+=5)colors.add(pixels.getPixel(x,y));
                visible=colors.size()>10;
                pixels.recycle();
            }
            if(!visible)throw new AssertionError("Login screenshot was blank");
            End left=new End("left"),right=new End("right");left.other=right;right.other=left;
            runOnMainSync(()->{
                screen.me="local";screen.open=true;screen.trusted.add("right");left.begin("right",true);
            });
            for(int i=0;i<55&&!(ice.get()&&audio.get()&&video.get());i++){
                Thread.sleep(1000);runOnMainSync(right::stats);
            }
            runOnMainSync(()->{left.finish(false,"");right.finish(false,"");screen.finish();});
            boolean ok=ice.get()&&audio.get()&&video.get();
            Bundle result=new Bundle();result.putString("keystore","no_prompt");result.putString("screenshot","visible");result.putString("media","ice="+ice.get()+" audio="+audio.get()+" video="+video.get());
            finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
        }catch(Throwable e){Bundle b=new Bundle();b.putString("failure",e.toString());finish(0,b);}
    }
}