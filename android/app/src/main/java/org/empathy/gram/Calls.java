package org.empathy.gram;

import android.app.Dialog;
import android.graphics.Color;
import android.media.AudioManager;
import android.view.*;
import android.widget.*;
import org.json.*;
import org.webrtc.*;
import java.util.*;
import static org.empathy.gram.Client.obj;

// Foreground one-to-one calls. Only encrypted session descriptions traverse the inbox.
class Calls {
    final Main a;
    String peer,id,offer,remoteInstance="";
    final String instance=Box.id();
    boolean video,connected,localSent,answering,muted,front=true;
    long started;
    Dialog panel;TextView status;
    PeerConnectionFactory factory;PeerConnection pc;
    EglBase egl;SurfaceTextureHelper helper;
    SurfaceViewRenderer remote,local;
    AudioSource mic;AudioTrack audio;
    VideoSource source;VideoTrack camera;
    CameraVideoCapturer capturer;
    AudioManager sound;int previous;boolean previousSpeaker;
    Calls(Main activity){a=activity;}
    boolean busy(){return id!=null;}
    void onUi(String sid,Runnable task){a.ui.post(()->{if(sid.equals(id)&&a.open)task.run();});}
    void tell(String type,String sdp){
        String sid=id,to=peer,recipient=remoteInstance;boolean v=video;
        if(sid==null||a.worker.isShutdown())return;
        int gen=a.generation;
        a.worker.execute(()->{
            if(gen!=a.generation)return;
            try{a.client.push(to,"rtc",obj("from",a.me,"origin",instance,"recipient",recipient,"sid",sid,"type",type,"video",v,"sdp",sdp,"at",System.currentTimeMillis()));}
            catch(Exception e){onUi(sid,()->finish(false,"خطا در برقراری تماس"));}
        });
    }
    void begin(String person,boolean withVideo){
        if(busy()||!a.open||!a.trusted.contains(person)||!a.ban(person).isEmpty())return;
        remoteInstance="";peer=person;video=withVideo;id=Box.id();offer=null;answering=false;startClock();permit();
    }
    void signal(String person,JSONObject msg){
        if(!a.open||!a.active||!person.equals(msg.optString("from")))return;
        String sid=msg.optString("sid"),type=msg.optString("type"),sdp=msg.optString("sdp");
        String origin=msg.optString("origin"),recipient=msg.optString("recipient");
        if(!Client.valid(origin))return;
        if(!recipient.isEmpty()&&!instance.equals(recipient)){
            if("picked".equals(type)&&sid.equals(id)&&person.equals(peer)&&answering&&origin.equals(remoteInstance))finish(false,"روی گوشی دیگر پاسخ داده شد");
            return;
        }
        long age=System.currentTimeMillis()-msg.optLong("at");
        if(!Client.valid(sid)||age< -30000||age>90000||sdp.length()>120000)return;
        if(type.equals("offer")){
            if(busy()||age>60000||sdp.isEmpty())return;
            id=sid;remoteInstance=origin;peer=person;video=msg.optBoolean("video");answering=true;offer=sdp;
            startClock();show(true);
        }else if(sid.equals(id)&&person.equals(peer)){
            if(!remoteInstance.isEmpty()&&!origin.equals(remoteInstance))return;
            if(type.equals("end"))finish(false,"تماس پایان یافت");
            else if(type.equals("answer")&&!answering&&pc!=null&&pc.getRemoteDescription()==null&&!sdp.isEmpty()){
                remoteInstance=origin;tell("picked","");
                pc.setRemoteDescription(new Step(sid),new SessionDescription(SessionDescription.Type.ANSWER,sdp));
            }
        }
    }
    void startClock(){
        connected=localSent=muted=false;
        String sid=id;
        a.ui.postDelayed(()->{if(sid.equals(id)&&!connected)finish(true,"پاسخی دریافت نشد");},75000);
    }
    void permit(){
        List<String> needed=new ArrayList<>();
        if(a.checkSelfPermission("android.permission.RECORD_AUDIO")!=0)needed.add("android.permission.RECORD_AUDIO");
        if(video&&a.checkSelfPermission("android.permission.CAMERA")!=0)needed.add("android.permission.CAMERA");
        if(!needed.isEmpty()){a.requestPermissions(needed.toArray(new String[0]),51);return;}
        connect();
    }
    void granted(){
        if(!busy())return;
        if(a.checkSelfPermission("android.permission.RECORD_AUDIO")!=0||video&&a.checkSelfPermission("android.permission.CAMERA")!=0){
            finish(true,"مجوز لازم برای تماس داده نشد");return;
        }
        connect();
    }
    void show(boolean ringing){
        a.dismiss();if(panel!=null)panel.dismiss();
        Dialog d=panel=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root=a.box(false);root.setBackground(a.gradient(0xff13314c,0xff27635e,0));a.pad(root,12,30);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(a.avatar(peer,a.name(peer),72),a.d(72),a.d(72));
        a.add(root,a.center(a.name(peer),Color.WHITE,24),6);
        status=a.center(ringing?(video?"تماس تصویری ورودی":"تماس صوتی ورودی"):"در حال برقراری تماس…",0xffc7e9ef,16);
        a.add(root,status,0);FrameLayout stage=new FrameLayout(a);a.tall(root,stage);
        if(!ringing&&video){
            remote=new SurfaceViewRenderer(a);remote.setSecure(true);remote.init(egl.getEglBaseContext(),null);stage.addView(remote,-1,-1);
            local=new SurfaceViewRenderer(a);local.setSecure(true);local.setZOrderMediaOverlay(true);
            local.init(egl.getEglBaseContext(),null);local.setMirror(front);
            a.place(stage,local,a.d(106),a.d(144),Gravity.END|Gravity.BOTTOM,8);
        }
        LinearLayout controls=a.box(true);
        if(ringing){
            TextView answer=a.button("پاسخ",this::permit);answer.setBackground(a.shape(0xff239c74,24));a.fill(controls,answer);
        }else{
            TextView mute=a.center("بی‌صدا",Color.WHITE,14);a.action(mute,()->{
                muted=!muted;if(audio!=null)audio.setEnabled(!muted);mute.setText(muted?"وصل میکروفون":"بی‌صدا");
            });a.fill(controls,mute);
            TextView output=a.center("بلندگو",Color.WHITE,14);a.action(output,()->{
                sound.setSpeakerphoneOn(!sound.isSpeakerphoneOn());output.setText(sound.isSpeakerphoneOn()?"گوشی":"بلندگو");
            });a.fill(controls,output);
            if(video)controls.addView(a.icon("camera","تعویض دوربین",Color.WHITE,()->{
                if(capturer!=null)capturer.switchCamera(new CameraVideoCapturer.CameraSwitchHandler(){
                    public void onCameraSwitchDone(boolean isFront){a.ui.post(()->{front=isFront;if(local!=null)local.setMirror(front);});}
                    public void onCameraSwitchError(String why){}
                });
            }));
        }
        TextView end=a.button(ringing?"رد تماس":"پایان",()->finish(true,""));end.setBackground(a.shape(0xffde4056,24));a.fill(controls,end);
        a.add(root,controls,12);d.setContentView(root);d.setOnCancelListener(x->finish(true,""));d.show();
    }
    class Step implements SdpObserver {
        final String sid;
        Step(String ref){sid=ref;}
        public void onCreateSuccess(SessionDescription result){onUi(sid,()->pc.setLocalDescription(new Step(sid),result));}
        public void onSetSuccess(){}
        public void onCreateFailure(String why){onUi(sid,()->finish(true,"ساخت ارتباط ممکن نشد"));}
        public void onSetFailure(String why){onCreateFailure(why);}
    }
    void description(){
        if(localSent||pc==null)return;
        SessionDescription s=pc.getLocalDescription();if(s==null)return;
        localSent=true;tell(answering?"answer":"offer",s.description);
        status.setText(answering?"اتصال…":"در انتظار پاسخ…");
    }
    void tick(String sid){
        if(!sid.equals(id)||!connected)return;
        status.setText(a.clock(android.os.SystemClock.elapsedRealtime()-started));a.ui.postDelayed(()->tick(sid),1000);
    }
    private static boolean initialized;
    void addCamera() throws Exception{
                CameraEnumerator cameras=Camera2Enumerator.isSupported(a)?new Camera2Enumerator(a):new Camera1Enumerator(false);
                for(boolean wantFront:new boolean[]{true,false}){
                    for(String name:cameras.getDeviceNames())if(cameras.isFrontFacing(name)==wantFront){
                        capturer=cameras.createCapturer(name,null);if(capturer!=null){front=wantFront;break;}
                    }
                    if(capturer!=null)break;
                }
                if(capturer==null)throw new IllegalStateException();
                local.setMirror(front);helper=SurfaceTextureHelper.create("EmpathyCapture",egl.getEglBaseContext());
                source=factory.createVideoSource(false);
                capturer.initialize(helper,a.getApplicationContext(),source.getCapturerObserver());
                camera=factory.createVideoTrack("video",source);camera.addSink(local);
                pc.addTrack(camera,Collections.singletonList("call"));capturer.startCapture(640,480,24);
    }
    void connect(){
        String sid=id;
        try{
            if(!initialized){
                PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(a.getApplicationContext()).createInitializationOptions());
                initialized=true;
            }
            PeerConnectionFactory.Builder builder=PeerConnectionFactory.builder();
            if(video){
                egl=EglBase.create();
                builder.setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(),true,true));
                builder.setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext()));
            }
            sound=a.getSystemService(AudioManager.class);previous=sound.getMode();previousSpeaker=sound.isSpeakerphoneOn();
            sound.setMode(AudioManager.MODE_IN_COMMUNICATION);sound.setSpeakerphoneOn(video);
            show(false);factory=builder.createPeerConnectionFactory();
            List<PeerConnection.IceServer> servers=new ArrayList<>();
            JSONArray settings=a.client.ice;
            for(int i=0;i<settings.length()&&i<6;i++){
                JSONObject item=settings.getJSONObject(i);String url=item.getString("url");
                if(url.matches("^(stun|turn|turns):[^ ]+$"))servers.add(PeerConnection.IceServer.builder(url)
                    .setUsername(item.optString("username")).setPassword(item.optString("credential")).createIceServer());
            }
            PeerConnection.RTCConfiguration config=new PeerConnection.RTCConfiguration(servers);
            config.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN;
            pc=factory.createPeerConnection(config,new PeerConnection.Observer(){
                public void onSignalingChange(PeerConnection.SignalingState state){}
                public void onIceConnectionChange(PeerConnection.IceConnectionState state){
                    onUi(sid,()->{
                        switch(state){
                            case CONNECTED: case COMPLETED:
                                if(!connected){connected=true;started=android.os.SystemClock.elapsedRealtime();tick(sid);}break;
                            case FAILED:finish(true,"مسیر تماس برقرار نشد • تنظیم شبکه و TURN را بررسی کن");break;
                            default:break;
                        }
                    });
                }
                public void onIceConnectionReceivingChange(boolean b){}
                public void onIceGatheringChange(PeerConnection.IceGatheringState state){
                    if(state==PeerConnection.IceGatheringState.COMPLETE)onUi(sid,Calls.this::description);
                }
                public void onIceCandidate(IceCandidate candidate){}
                public void onIceCandidatesRemoved(IceCandidate[] candidates){}
                public void onAddStream(MediaStream stream){}
                public void onRemoveStream(MediaStream stream){}
                public void onDataChannel(DataChannel data){}
                public void onRenegotiationNeeded(){}
                public void onAddTrack(RtpReceiver receiver,MediaStream[] streams){
                    MediaStreamTrack track=receiver.track();
                    if(track instanceof VideoTrack)onUi(sid,()->{if(remote!=null)((VideoTrack)track).addSink(remote);});
                }
            });
            if(pc==null)throw new IllegalStateException();
            mic=factory.createAudioSource(new MediaConstraints());audio=factory.createAudioTrack("voice",mic);
            pc.addTrack(audio,Collections.singletonList("call"));
            if(video){
                addCamera();
            }
            if(answering){
                pc.setRemoteDescription(new Step(sid){
                    @Override public void onSetSuccess(){onUi(sid,()->pc.createAnswer(new Step(sid),new MediaConstraints()));}
                },new SessionDescription(SessionDescription.Type.OFFER,offer));
            }else pc.createOffer(new Step(sid),new MediaConstraints());
            a.ui.postDelayed(()->{if(sid.equals(id)&&!localSent)description();},12000);
        }catch(Exception|LinkageError problem){finish(true,"راه‌اندازی صدا یا تصویر ممکن نشد");}
    }
    void finish(boolean send,String reason){
        if(!busy())return;
        if(send)tell("end","");
        id=peer=offer=null;connected=false;
        if(panel!=null){panel.dismiss();panel=null;}
        if(capturer!=null){try{capturer.stopCapture();}catch(Exception ignored){}capturer.dispose();capturer=null;}
        if(pc!=null){pc.dispose();pc=null;}
        if(camera!=null){camera.dispose();camera=null;}
        if(source!=null){source.dispose();source=null;}
        if(audio!=null){audio.dispose();audio=null;}
        if(mic!=null){mic.dispose();mic=null;}
        if(helper!=null){helper.dispose();helper=null;}
        if(local!=null){local.release();local=null;}
        if(remote!=null){remote.release();remote=null;}
        if(factory!=null){factory.dispose();factory=null;}
        if(egl!=null){egl.release();egl=null;}
        if(sound!=null){sound.setSpeakerphoneOn(previousSpeaker);sound.setMode(previous);sound=null;}
        if(!reason.isEmpty()&&a.open)a.notice(reason,false);
    }
}
