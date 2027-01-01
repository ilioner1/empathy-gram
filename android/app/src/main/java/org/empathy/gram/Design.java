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

abstract class Design extends Activity {
    static final int W=0xffffffff, RED=0xffef5264, GREEN=0xff4fac76;
    int ink,soft,paper,bg,bar,accent,line,outgoing,panel,nightInk;
    boolean night;
    final Handler ui=new Handler(Looper.getMainLooper());
    Dialog dialog;
    LinearLayout root,head;
    FrameLayout stage;
    TextView title,sub,banner;
    Bitmap wallpaper;
    final Map<String,String> glyphs=new HashMap<>();
    int d(float x){return Pixels.dp(x);}
    int direction(){return Lang.en?View.LAYOUT_DIRECTION_LTR:View.LAYOUT_DIRECTION_RTL;}
    int textDir(){return Lang.en?View.TEXT_DIRECTION_FIRST_STRONG_LTR:View.TEXT_DIRECTION_FIRST_STRONG_RTL;}
    void colors(boolean dark){
        night=dark;
        ink=dark?0xfff2f6fc:0xff111111;soft=dark?0xff9caec0:0xff80868c;
        paper=dark?0xff17212b:W;bg=dark?0xff0f1822:0xfff1f2f6;
        line=dark?0xff304454:0xffe7edf2;bar=dark?0xff1e3043:0xff248bd6;
        accent=dark?0xff6abaf2:0xff168acd;outgoing=dark?0xff315e78:0xffe1ffc7;
        panel=dark?0xff2b4053:0xfff1f7fc;nightInk=dark?0xff9cd5fa:0xff367497;
        getWindow().setStatusBarColor(paper);getWindow().setNavigationBarColor(paper);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        initGlyphs();
    }
    void initGlyphs(){
        glyphs.put("language","M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0 M2 12h20 M12 2q-9 10 0 20q9 -10 0 -20");
        glyphs.put("settings","M3 6H21 M3 12H21 M3 18H21 M8 3V9 M16 9V15 M7 15V21");
        glyphs.put("phone","M5 3h4l2 5 -3 2q2 4 6 6l2 -3 5 2v4q0 2 -3 2Q5 18 3 6q0 -3 2 -3Z");
        glyphs.put("video","M3 5H15V19H3Z M15 10L21 6V18L15 14Z");
        glyphs.put("bell","M4 17H20L18 14V9a6 6 0 0 0 -12 0V14Z M10 20q2 2 4 0");
        glyphs.put("mic","M9 5a3 3 0 0 1 6 0v7a3 3 0 0 1 -6 0Z M5 11v1a7 7 0 0 0 14 0v-1 M12 19v3");
        glyphs.put("clip","M8 13l7 -7a3 3 0 0 1 4 4l-9 9a5 5 0 0 1 -7 -7l9 -9 M8 13a1.6 1.6 0 0 0 2.3 2.3l7 -7");
        glyphs.put("smile","M12 2a10 10 0 1 0 0.01 0 M8 10h.5 M15.5 10h.5 M8 14q4 5 8 0");
        glyphs.put("more","M12 5v.6 M12 12v.6 M12 19v.6");
        glyphs.put("compose","M4 16L16 4Q18 2 20 4Q22 6 20 8L8 20L3 21Z M14 6l4 4");
        glyphs.put("close","M6 6l12 12 M18 6L6 18");
        glyphs.put("group","M9 4a4 4 0 1 0 .01 0 M2 20v-2q1 -4 7 -4q6 0 7 4v2Z M16 4q6 4 0 8 M18 14q4 1 4 6h-3");
        glyphs.put("user","M12 3a4 4 0 1 0 .01 0 M4 21v-1a8 6 0 0 1 16 0v1Z");
        glyphs.put("channel","M3 9h5l12 -6v17L8 15H3Z M6 15l2 6h3l-1 -5 M8 9v6");
        glyphs.put("lock","M6 10h12q2 0 2 2v7q0 2 -2 2H6q-2 0 -2 -2v-7q0 -2 2 -2 M8 10V7a4 4 0 0 1 8 0v3 M12 15v2");
        glyphs.put("theme","M21 14A9 9 0 1 1 10 3A8 8 0 0 0 21 14Z");
        glyphs.put("pin","M7 4h10l-1 8 3 3H5l3 -3Z M12 15v6");
        glyphs.put("archive","M3 4h18v5H3Z M5 9v11h14V9 M10 13h4");
        glyphs.put("reply","M10 5L3 12l7 7v-4q8 -2 11 4q0 -10 -11 -10Z");
        glyphs.put("file","M5 3h9l5 5v13H5Z M14 3v6h5 M9 13h6 M9 17h5");
        glyphs.put("photo","M3 4H21V20H3Z M3 17L9 11l5 5 3 -3 4 4 M15 8a1 1 0 1 0 .01 0");
        glyphs.put("play","M7 4v16l13 -8Z");glyphs.put("pause","M8 5V19 M16 5V19");
        glyphs.put("check","M4 12l5 5L20 6");
        glyphs.put("trash","M4 6H20 M9 6V3h6v3 M6 7l1 14h10l1 -14 M10 10v7 M14 10v7");
        glyphs.put("copy","M9 8h11v13H9Z M15 5V3H4v13h2");
        glyphs.put("forward","M14 5l7 7 -7 7v-4q-8 -2 -11 4q0 -10 11 -10Z");
        glyphs.put("music","M9 17V5l11 -2v12 M9 17a3 3 0 1 1 -0.1 -0.1 M20 15a3 3 0 1 1 -0.1 -0.1");
        glyphs.put("bot","M5 7h14q2 0 2 2v9q0 2 -2 2H5q-2 0 -2 -2V9q0 -2 2 -2 M12 7V3 M10 3h4 M8 12v1 M16 12v1 M10 16h4");
        glyphs.put("logout","M10 3H4V21H10 M9 12H21 M16 7l5 5 -5 5");
    }
    Drawable symbol(String id,int color){
        if(id.equals("back")){BackDrawable back=new BackDrawable(false);back.setColor(color);back.setArrowRotation(Lang.en?0:180);return back;}
        if(id.equals("menu")){MenuDrawable menu=new MenuDrawable();menu.setIconColor(color);menu.setRoundCap();return menu;}
        int resource=id.equals("send")?R.drawable.send_plane_24:id.equals("search")?R.drawable.outline_header_search:
            id.equals("saved")?R.drawable.outline_saved_24:id.equals("camera")?R.drawable.outline_attach_camera_24:0;
        if(resource==0)resource=switch(id){
            case "compose" -> R.drawable.filled_fab_compose_32;
            case "lookup" -> R.drawable.outline_search_1_24;
            case "mic" -> R.drawable.input_mic;
            case "clip" -> R.drawable.msg_input_attach2;
            case "smile" -> R.drawable.input_smile;
            case "check" -> R.drawable.input_done;
            case "close" -> R.drawable.miniplayer_close;
            case "more" -> R.drawable.ic_ab_other;
            case "phone" -> R.drawable.msg_calls;
            case "video" -> R.drawable.msg_videocall;
            case "bell" -> R.drawable.msg_notifications;
            case "user" -> R.drawable.msg_contact;
            case "group" -> R.drawable.msg_groups;
            case "channel" -> R.drawable.msg_channel;
            case "logout" -> R.drawable.msg_leave;
            case "archive" -> R.drawable.msg_archive;
            case "pin" -> R.drawable.msg_pin;
            case "lock" -> R.drawable.msg_secret;
            case "photo" -> R.drawable.msg_gallery;
            case "copy" -> R.drawable.msg_copy;
            case "forward" -> R.drawable.msg_forward;
            case "bot" -> R.drawable.msg_bot;
            case "settings" -> R.drawable.msg_settings;
            case "profile_edit" -> R.drawable.msg_edit;
            case "download" -> R.drawable.msg_download;
            case "camera2" -> R.drawable.filled_premium_camera;
            case "outcheck" -> R.drawable.msg_check_s;
            case "outcheck2" -> R.drawable.msg_halfcheck;
            default -> 0;
        };
        if(resource!=0){Drawable dr=getDrawable(resource).mutate();dr.setTint(color);return dr;}
        Path path=androidx.core.graphics.PathParser.createPathFromPathData(glyphs.get(id));
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(color);paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeWidth(id.equals("more")?3.4f:1.85f);
        return new Drawable(){
            public void draw(Canvas c){Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);c.drawPath(path,paint);c.restore();}
            public int getIntrinsicWidth(){return d(24);}
            public int getIntrinsicHeight(){return d(24);}
            public void setAlpha(int a){paint.setAlpha(a);}
            public void setColorFilter(ColorFilter f){paint.setColorFilter(f);}
            public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
    }
    void pad(View v,int x,int y){v.setPadding(d(x),d(y),d(x),d(y));}
    LinearLayout box(boolean row){
        LinearLayout l=new LinearLayout(this);l.setOrientation(row?0:1);
        l.setLayoutDirection(direction());l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    GradientDrawable shape(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(d(radius));return g;
    }
    GradientDrawable gradient(int a,int b,int radius){
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{a,b});g.setCornerRadius(d(radius));return g;
    }
    void action(View v,Runnable click){
        v.setOnClickListener(x->click.run());v.setFocusable(true);
        v.setForeground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x2454a6da),null,shape(W,14)));
    }
    ImageView icon(String name,String desc,int tint,Runnable click){
        ImageView v=new ImageView(this);v.setImageDrawable(symbol(name,tint));pad(v,12,12);
        v.setContentDescription(desc);v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setLayoutParams(new LinearLayout.LayoutParams(d(48),d(48)));if(click!=null)action(v,click);return v;
    }
    TextView text(String s,int color,int size){
        TextView v=new TextView(this);v.setText(s);v.setTextColor(color);v.setTextSize(size);
        v.setTextDirection(textDir());v.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        return v;
    }
    TextView bold(String s,int color,int size){
        TextView t=text(s,color,size);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;
    }
    void single(TextView t){t.setText(t.getText().toString().replace('\n',' '));t.setMaxLines(1);t.setHorizontallyScrolling(false);t.setEllipsize(TextUtils.TruncateAt.END);}
    TextView button(String name,Runnable f){
        TextView b=bold(name,W,16);b.setGravity(Gravity.CENTER);b.setMinHeight(d(49));pad(b,16,8);
        b.setBackground(shape(accent,12));action(b,f);return b;
    }
    EditText input(String hint){
        EditText e=new EditText(this);e.setLayoutDirection(direction());e.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);e.setTextDirection(textDir());e.setHint(hint);e.setSingleLine();e.setTextSize(16);e.setTextColor(ink);
        e.setHintTextColor(soft);e.setBackground(shape(bg,14));pad(e,14,13);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);e.setSaveEnabled(false);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);return e;
    }
    void watch(EditText e,java.util.function.Consumer<String> f){
        e.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable s){f.accept(s.toString());}
        });
    }
    void add(LinearLayout l,View v,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=d(gap);l.addView(v,lp);
    }
    void fill(LinearLayout row,View v){row.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    void tall(LinearLayout col,View v){col.addView(v,new LinearLayout.LayoutParams(-1,0,1));}
    void place(FrameLayout l,View v,int w,int h,int gravity,int margin){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(w,h,gravity);int n=d(margin);p.setMargins(n,n,n,n);l.addView(v,p);
    }
    TextView center(String s,int color,int size){TextView t=text(s,color,size);t.setGravity(Gravity.CENTER);pad(t,12,12);return t;}
    View avatar(String key,String name,int size){
        int[] colors={0xffd93544,0xff8e52d5,0xff168acd,0xff19a65b,0xffe98022,0xffd4467d,0xff159db2};
        int c=colors[Math.floorMod(key.hashCode(),colors.length)];
        boolean special=key.equals("saved")||key.equals("bot")||key.equals("channel")||key.equals("group");
        View v;
        if(special){
            ImageView image=new ImageView(this);image.setImageDrawable(symbol(key,W));pad(image,size/4,size/4);v=image;
            if(key.equals("saved"))c=0xff299be2;
        }else{
            String t=name.trim();if(t.isEmpty())t=Lang.t(29);
            String initials=t.substring(0,t.offsetByCodePoints(0,1));
            int space=t.lastIndexOf(' ');
            if(space>0&&space+1<t.length())initials+=t.substring(space+1,t.offsetByCodePoints(space+1,1));
            TextView a=bold(initials.toUpperCase(Locale.ROOT),W,size*2/5);
            a.setGravity(Gravity.CENTER);v=a;
        }
        GradientDrawable shade=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{Pixels.mix(c,W,.34f,1),c});
        shade.setShape(GradientDrawable.OVAL);v.setBackground(shade);return v;
    }
    void page(String name,String detail,String lead,Runnable back,View avatar){
        hideKeys();
        root=box(false);root.setBackgroundColor(paper);
        head=box(true);head.setBackgroundColor(paper);head.setElevation(0);pad(head,4,0);
        if(lead!=null)head.addView(icon(lead,lead.equals("menu")?Lang.t(273):Lang.t(189),accent,back));
        if(avatar!=null)head.addView(avatar,d(40),d(40));
        LinearLayout labels=box(false);pad(labels,10,0);
        title=bold(name,ink,avatar==null?21:18);single(title);labels.addView(title,-1,-2);
        sub=text(detail,soft,13);single(sub);sub.setVisibility(detail.isEmpty()?View.GONE:View.VISIBLE);labels.addView(sub,-1,-2);
        fill(head,labels);root.addView(head,-1,d(56));
        banner=center("",W,14);banner.setVisibility(View.GONE);root.addView(banner,-1,-2);
        stage=new FrameLayout(this);tall(root,stage);
        root.setOnApplyWindowInsetsListener((v,w)->{v.setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());return w;});
        setContentView(root);
        stage.setTranslationX(d(Lang.en?14:-14));stage.setAlpha(.6f);
        stage.animate().alpha(1).translationX(0).setDuration(230).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
    }
    void notice(String message,boolean error){
        TextView n=banner;n.setText(message);n.setVisibility(View.VISIBLE);n.setBackgroundColor(error?RED:0xff2584b9);
        ui.postDelayed(()->{if(n.getText().toString().equals(message))n.setVisibility(View.GONE);},4500);
    }
    void hideKeys(){View v=getCurrentFocus();if(v!=null)getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(),0);}
    void focus(EditText e){e.requestFocus();e.postDelayed(()->getSystemService(InputMethodManager.class).showSoftInput(e,InputMethodManager.SHOW_IMPLICIT),100);}
    void dismiss(){if(dialog!=null){dialog.dismiss();dialog=null;}}
    void prompt(AlertDialog.Builder b){
        dismiss();dialog=b.create();
        dialog.show();
    }
    LinearLayout sheet(String caption){
        dismiss();hideKeys();
        Dialog dlg=dialog=new Dialog(this,night?android.R.style.Theme_Material_Dialog_NoActionBar:android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        LinearLayout list=box(false);list.setBackground(shape(paper,22));pad(list,10,10);
        TextView t=bold(caption,ink,18);pad(t,14,10);list.addView(t,-1,-2);
        ScrollView scroll=new ScrollView(this);scroll.addView(list,-1,-2);dlg.setContentView(scroll);
        Window w=dlg.getWindow();w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.BOTTOM);w.setDimAmount(.4f);dlg.setCanceledOnTouchOutside(true);dlg.show();
        w.setLayout(-1,-2);list.setTranslationY(d(120));list.animate().translationY(0).setDuration(250).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        return list;
    }
    void option(LinearLayout list,String symbol,String label,Runnable f){
        LinearLayout row=box(true);boolean danger=symbol.equals("trash");
        row.addView(icon(symbol,label,danger?RED:soft,null));TextView t=text(label,danger?RED:ink,16);pad(t,6,0);fill(row,t);
        action(row,()->{dismiss();f.run();});list.addView(row,-1,d(52));
    }
    void wallpaper(FrameLayout frame){
        boolean dark=night;
        frame.setBackground(gradient(dark?0xff102235:0xffa4d5a3,dark?0xff1e314b:0xffe8e5ae,0));
        ImageView pattern=new ImageView(this);pattern.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pattern.setColorFilter(dark?0xff8ec6fa:0xff547d5b);pattern.setAlpha(dark?.16f:.21f);
        frame.addView(pattern,-1,-1);
        if(wallpaper!=null){pattern.setImageBitmap(wallpaper);return;}
        new Thread(()->{
            try{
                Bitmap b=renderPattern();
                ui.post(()->{wallpaper=b;pattern.setImageBitmap(b);});
            }catch(Exception ignored){}
        }).start();
    }
    Bitmap renderPattern() throws Exception {
        try(InputStream in=getAssets().open("default_pattern.svg")){
            com.caverock.androidsvg.SVG svg=com.caverock.androidsvg.SVG.getFromInputStream(in);
            Bitmap b=Bitmap.createBitmap(900,1850,Bitmap.Config.ARGB_8888);
            svg.renderToCanvas(new Canvas(b));
            return b;
        }
    }
}
