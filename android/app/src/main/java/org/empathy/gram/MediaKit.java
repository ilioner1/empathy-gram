package org.empathy.gram;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import android.net.Uri;
import android.media.*;
import android.database.Cursor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import java.text.SimpleDateFormat;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.empathy.gram.Client.obj;

abstract class MediaKit extends Design {
    MediaRecorder recorder;
    RandomAccessFile recording;
    MediaPlayer player;
    long started;
    Runnable meter;
    boolean requestingMic;
    String clock(long ms){
        return String.format(Locale.US,"%d:%02d",Math.max(ms,0)/60000,Math.max(ms,0)/1000%60);
    }
    String bytes(int n){
        return n>1048576?String.format(Locale.US,"%.1f MB",n/1048576f):Math.max(1,n/1024)+" KB";
    }
    static class Media {
        final String title,mime;final byte[] data;
        Media(String name,String type,byte[] bytes){title=name;mime=type;data=bytes;}
    }
    Media loadFile(Uri uri)throws Exception{
        ContentResolver resolver=getContentResolver();
        String name="file",mime=resolver.getType(uri);
        try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            if(c!=null&&c.moveToFirst()){
                if(c.getLong(1)>Client.MAX)throw new Client.Failure("size");
                if(!c.isNull(0))name=c.getString(0);
            }
        }
        name=name.replaceAll("[\\p{Cntrl}\\p{Cf}/\\\\]","_");
        if(name.length()>140)name=name.substring(0,140);
        if(mime==null||mime.equals("application/octet-stream")){
            String ext=name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
            mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        }
        return new Media(name,mime==null?"application/octet-stream":mime,Client.limited(resolver.openInputStream(uri),Client.MAX));
    }
    abstract void sendMedia(Media m);
    void voice(){
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestingMic=true;requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},32);return;
        }
        if(recorder!=null)return;
        try{
            File tmp=File.createTempFile("voice-",".m4a",getCacheDir());
            recording=new RandomAccessFile(tmp,"rw");
            if(!tmp.delete())throw new IOException();
            recorder=new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setOutputFile(recording.getFD());
            recorder.prepare();recorder.start();started=SystemClock.elapsedRealtime();
            LinearLayout list=sheet(Lang.t(228));
            TextView duration=center("●  0:00",RED,20);list.addView(duration,-1,-2);
            final float[] bars=new float[40];
            View wave=new View(this){
                Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
                protected void onDraw(Canvas c){
                    p.setColor(accent);p.setStrokeWidth(d(3));p.setStrokeCap(Paint.Cap.ROUND);
                    for(int i=0;i<bars.length;i++){
                        float x=(i+.5f)*getWidth()/bars.length,y=getHeight()/2f;
                        c.drawLine(x,y-bars[i]-2,x,y+bars[i]+2,p);
                    }
                }
            };
            list.addView(wave,-1,d(86));
            dialog.setOnDismissListener(x->endVoice(false));
            list.addView(button(Lang.t(294),()->{endVoice(true);dismiss();}),-1,-2);
            option(list,"trash",Lang.t(295),()->endVoice(false));
            meter=new Runnable(){public void run(){
                if(recorder==null)return;
                long t=SystemClock.elapsedRealtime()-started;
                duration.setText("●  "+clock(t));System.arraycopy(bars,1,bars,0,bars.length-1);
                try{bars[39]=d(34)*(float)Math.sqrt(recorder.getMaxAmplitude()/32768f);}catch(Exception ignored){}
                wave.invalidate();
                if(t>900000){endVoice(false);dismiss();notice(Lang.t(296),true);}
                else ui.postDelayed(this,90);
            }};ui.post(meter);
        }catch(Exception e){endVoice(false);notice(Lang.t(297),true);}
    }
    void endVoice(boolean send){
        if(meter!=null)ui.removeCallbacks(meter);
        if(recorder==null&&recording==null)return;
        byte[] result=null;
        try{
            if(recorder!=null)recorder.stop();
            if(send&&recording!=null&&recording.length()>0&&recording.length()<=Client.MAX){
                recording.seek(0);result=new byte[(int)recording.length()];recording.readFully(result);
            }
        }catch(Exception ignored){}finally{
            if(recorder!=null)recorder.release();recorder=null;
            if(recording!=null)try{recording.close();}catch(Exception ignored){}recording=null;
        }
        if(send&&result!=null)sendMedia(new Media("voice.m4a","audio/mp4",result));
        else if(send)notice(Lang.t(298),true);
    }
    static Bitmap inlineBitmap(byte[] data,boolean video)throws Exception{
        if(!video){
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(data)),(dec,info,src)->{
                int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                double scale=Math.min(1,720d/Math.max(w,h));
                dec.setTargetSize(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)));
                dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        }
        try(MediaMetadataRetriever videoReader=new MediaMetadataRetriever()){
            videoReader.setDataSource(new MediaDataSource(){
                public long getSize(){return data.length;}
                public int readAt(long pos,byte[] buf,int off,int size){
                    if(pos<0||pos>=data.length)return -1;
                    int n=Math.min(size,data.length-(int)pos);System.arraycopy(data,(int)pos,buf,off,n);return n;
                }
                public void close(){}
            });
            Bitmap b=videoReader.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,640,640);
            if(b==null)throw new IOException();
            return b;
        }
    }
    static Drawable decode(byte[] b,int cap)throws IOException{
        ImageDecoder.Source src=ImageDecoder.createSource(java.nio.ByteBuffer.wrap(b));
        return ImageDecoder.decodeDrawable(src,(decoder,info,source)->{
            int w=info.getSize().getWidth(),h=info.getSize().getHeight();
            double ratio=Math.min(1,cap/(double)Math.max(w,h));
            decoder.setTargetSize(Math.max(1,(int)(w*ratio)),Math.max(1,(int)(h*ratio)));
        });
    }
    void showPicture(Drawable image,String name){
        dismiss();Dialog dlg=dialog=new Dialog(this,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        FrameLayout screen=new FrameLayout(this);screen.setBackgroundColor(Color.BLACK);
        ImageView view=new ImageView(this);view.setImageDrawable(image);view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        screen.addView(view,-1,-1);
        if(image instanceof AnimatedImageDrawable)((AnimatedImageDrawable)image).start();
        view.setOnClickListener(v->{float scale=view.getScaleX()>1?1f:2.2f;view.animate().scaleX(scale).scaleY(scale).setDuration(180);});
        place(screen,icon("close",Lang.t(126),W,this::dismiss),d(50),d(50),Gravity.TOP|Gravity.LEFT,12);
        place(screen,center(name,W,14),-1,-2,Gravity.BOTTOM,8);dlg.setContentView(screen);dlg.show();
    }
    void endPlayer(){if(player!=null){player.release();player=null;}}
    void play(byte[] data,boolean video,String name){
        LinearLayout list=sheet(name);endPlayer();MediaPlayer mp=player=new MediaPlayer();
        dialog.setOnDismissListener(x->{if(player==mp)endPlayer();});
        try{
            mp.setDataSource(new MediaDataSource(){
                public long getSize(){return data.length;}
                public int readAt(long pos,byte[] buf,int off,int size){
                    if(pos<0||pos>=data.length)return -1;
                    int n=Math.min(size,data.length-(int)pos);System.arraycopy(data,(int)pos,buf,off,n);return n;
                }
                public void close(){Arrays.fill(data,(byte)0);}
            });
            FrameLayout frame=new FrameLayout(this);
            if(video){
                SurfaceView surface=new SurfaceView(this);
                surface.getHolder().addCallback(new SurfaceHolder.Callback(){
                    public void surfaceCreated(SurfaceHolder h){if(mp==player)mp.setDisplay(h);}
                    public void surfaceChanged(SurfaceHolder h,int f,int w,int t){}
                    public void surfaceDestroyed(SurfaceHolder h){if(mp==player)mp.setDisplay(null);}
                });
                frame.addView(surface,-1,-1);frame.setBackgroundColor(Color.BLACK);
                list.addView(frame,-1,d(260));
                mp.setOnVideoSizeChangedListener((m,w,h)->{if(w>0&&h>0){
                    float k=Math.min((float)frame.getWidth()/w,(float)frame.getHeight()/h);
                    if(k>0)surface.setLayoutParams(new FrameLayout.LayoutParams((int)(w*k),(int)(h*k),Gravity.CENTER));
                }});
            }
            LinearLayout controls=box(true);SeekBar seek=new SeekBar(this);
            TextView time=center("…",soft,13);
            ImageView toggle=icon("play",Lang.t(299),accent,null);
            controls.addView(toggle);fill(controls,seek);controls.addView(time);list.addView(controls,-1,-2);
            seek.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            mp.setOnErrorListener((m,a,b)->{dismiss();notice(Lang.t(300),true);return true;});
            mp.setOnCompletionListener(m->toggle.setImageDrawable(symbol("play",accent)));
            mp.setOnPreparedListener(m->{
                if(m!=player)return;
                seek.setMax(m.getDuration());m.start();toggle.setImageDrawable(symbol("pause",accent));
                action(toggle,()->{if(m.isPlaying())m.pause();else m.start();toggle.setImageDrawable(symbol(m.isPlaying()?"pause":"play",accent));});
                seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                    public void onProgressChanged(SeekBar bar,int p,boolean user){if(user&&m==player)m.seekTo(p);}
                    public void onStartTrackingTouch(SeekBar b){}
                    public void onStopTrackingTouch(SeekBar b){}
                });
                ui.post(new Runnable(){public void run(){if(player==m){
                    seek.setProgress(m.getCurrentPosition());time.setText(clock(m.getCurrentPosition())+" / "+clock(m.getDuration()));
                    ui.postDelayed(this,400);
                }}});
            });mp.prepareAsync();
        }catch(Exception e){dismiss();endPlayer();notice(Lang.t(301),true);}
    }
}
