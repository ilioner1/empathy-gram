package org.empathy.gram;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import android.net.Uri;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import java.text.SimpleDateFormat;

public final class Main extends Activity {
    static final int TEAL=0xff096c74,INK=0xff13313f,BG=0xffedf4f4,WHITE=0xffffffff,RED=0xffbb2343,GREY=0xff54717c;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler main=new Handler(Looper.getMainLooper());
    Client client;
    LinearLayout root,body;
    ScrollView scroll;
    TextView note;
    AlertDialog dialog;
    int generation,limit=50;
    boolean open,busy,master,confirming,active;
    String peer="",myName,me,last="",host,loginUser,password,exportId,attachPeer;
    Uri uri;int action;
    Map<String,JSONObject> users=new LinkedHashMap<>();
    Map<String,Integer> waiting=new HashMap<>();
    Set<String> trusted=new HashSet<>();
    int d(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout box(boolean row){
        LinearLayout l=new LinearLayout(this);l.setOrientation(row?0:1);l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    GradientDrawable shape(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(d(radius));return g;
    }
    TextView text(String s,int color,int size){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);
        v.setPadding(d(14),d(10),d(14),d(10));return v;
    }
    TextView button(String name,Runnable f){
        TextView b=text(name,WHITE,15);b.setGravity(Gravity.CENTER);b.setMinHeight(d(48));b.setBackground(shape(TEAL,18));
        b.setOnClickListener(v->f.run());return b;
    }
    EditText input(String hint){
        EditText e=new EditText(this);e.setHint(hint);e.setSingleLine();e.setTextSize(16);e.setTextColor(INK);
        e.setHintTextColor(GREY);e.setBackground(shape(WHITE,14));e.setPadding(d(16),d(14),d(16),d(14));
        e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);return e;
    }
    void add(LinearLayout l,View v,int width,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width,-2);p.setMargins(d(6),d(gap),d(6),d(2));l.addView(v,p);
    }
    void fill(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    void page(String title){
        root=box(false);root.setBackgroundColor(BG);root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout bar=box(true);bar.setBackgroundColor(TEAL);bar.setPadding(d(6),d(8),d(6),d(8));
        if(open&&!peer.isEmpty())bar.addView(button("→",()->go("")));
        TextView label=text(title,WHITE,20);label.setTypeface(Typeface.DEFAULT_BOLD);fill(bar,label);
        if(open)bar.addView(button("قفل",()->lock("")));
        root.addView(bar,-1,-2);
        note=text("",TEAL,14);note.setGravity(Gravity.CENTER);root.addView(note,-1,-2);
        scroll=new ScrollView(this);body=box(false);body.setPadding(d(8),d(6),d(8),d(20));
        scroll.addView(body,-1,-2);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        root.setOnApplyWindowInsetsListener((v,w)->{v.setPadding(0,w.getSystemWindowInsetTop(),0,w.getSystemWindowInsetBottom());return w;});
        setContentView(root);
    }
    void notice(String s,boolean error){note.setText(s);note.setTextColor(error?RED:TEAL);}
    void prompt(AlertDialog.Builder b){
        if(dialog!=null)dialog.dismiss();dialog=b.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(TEAL);
        client=new Client(this);login("");
    }
    @Override public void onResume(){super.onResume();active=true;}
    @Override public void onStop(){
        active=false;if(!confirming)lock("");super.onStop();
    }
    @Override public void onDestroy(){
        generation++;main.removeCallbacksAndMessages(null);worker.execute(client::close);worker.shutdown();super.onDestroy();
    }
    @Override public void onBackPressed(){
        if(open&&!peer.isEmpty())go("");else if(open)lock("");else super.onBackPressed();
    }
    void lock(String why){
        generation++;open=busy=false;password=null;main.removeCallbacksAndMessages(null);
        if(dialog!=null){dialog.dismiss();dialog=null;}
        users.clear();trusted.clear();waiting.clear();peer="";last="";composer=null;
        worker.execute(client::close);login(why);
    }
    void login(String why){
        page("Empathy Gram");
        notice(why.isEmpty()?"ورود به پیام‌رسان خصوصی":why,!why.isEmpty());
        TextView heart=text("♥",TEAL,58);heart.setGravity(Gravity.CENTER);add(body,heart,-1,16);
        EditText h=input("chat.example.org"),u=input("نام کاربری"),p=input("رمز عبور");
        h.setText(client.prefs.getString("host",""));u.setText(client.prefs.getString("me",""));
        for(EditText e:new EditText[]{h,u,p})e.setTextDirection(View.TEXT_DIRECTION_LTR);
        p.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if(client.prefs.contains("session"))add(body,button("باز کردن با قفل گوشی",()->authenticate(client.prefs.getString("host",""),client.prefs.getString("me",""),null)),-1,8);
        add(body,text("دامنهٔ سرور و مشخصات حساب",INK,16),-1,16);
        add(body,h,-1,4);add(body,u,-1,8);add(body,p,-1,8);
        add(body,button("ورود",()->{
            if(p.length()==0||u.length()==0||h.length()==0){notice("هر سه فیلد را وارد کن",true);return;}
            authenticate(h.getText().toString(),u.getText().toString(),p.getText().toString());p.setText("");
        }),-1,14);
        add(body,text("نشست ۴۸ ساعته است. فقط دامنه‌ای را وارد کن که از مدیر گرفته‌ای. برای باز کردن گفتگوها باید به سرور وصل باشی.",GREY,14),-1,12);
    }
    void authenticate(String h,String u,String pass){
        if(busy||confirming)return;
        KeyguardManager km=getSystemService(KeyguardManager.class);
        Intent i=km.createConfirmDeviceCredentialIntent("Empathy Gram","تأیید هویت برای باز کردن پیام‌ها");
        if(i==null){notice("ابتدا قفل امن گوشی را فعال کن",true);return;}
        host=h;loginUser=u;password=pass;confirming=true;startActivityForResult(i,7);
    }
    @Override public void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);active=true;
        if(code==7){
            confirming=false;String secret=password;password=null;
            if(result!=RESULT_OK){uri=null;return;}
            notice("در حال اتصال…",false);
            task(()->{
                client.open(host,loginUser,secret);
                String target=attachPeer;Uri file=uri;uri=null;
                String status=client.sync();String name=client.nick,account=client.me;boolean admin=client.master;
                if(file!=null&&target!=null&&client.trusted(target)){
                    if(action==8)client.send(target,"پیوست",Client.limited(getContentResolver().openInputStream(file),1048576));
                    if(action==9)try(OutputStream out=getContentResolver().openOutputStream(file)){out.write(client.attachment(target,exportId));}
                }
                return ()->{open=true;master=admin;me=account;myName=name;peer=file==null?"":target;last="";refresh();};
            });return;
        }
        if((code==8||code==9)&&result==RESULT_OK&&data!=null){
            action=code;uri=data.getData();
            authenticate(client.prefs.getString("host",""),client.prefs.getString("me",""),null);
        }
    }
    interface Job{Runnable run()throws Exception;}
    final Runnable tick=()->{if(open&&!busy)refresh();};
    void schedule(){main.removeCallbacks(tick);if(open)main.postDelayed(tick,4000);}
    void task(Job job){
        if(busy)return;busy=true;int g=generation;
        worker.execute(()->{
            try{
                Runnable result=job.run();
                main.post(()->{if(g!=generation||!active)return;busy=false;result.run();schedule();});
            }catch(Exception e){
                String reason=e instanceof Client.Failure?e.getMessage():"network";
                main.post(()->{if(g!=generation)return;busy=false;
                    if(reason.equals("session"))client.prefs.edit().remove("session").apply();
                    if(!open||Arrays.asList("permanent","temporary","session","network","auth","device").contains(reason))lock(explain(reason));
                    else{notice(explain(reason),true);schedule();}
                });
            }
        });
    }
    String explain(String code){
        switch(code){
            case "permanent":return "دائماً مسدود شده";
            case "temporary":return "موقتاً مسدود شده";
            case "auth":return "نام کاربری یا رمز درست نیست";
            case "session":return "نشست تمام شد. دوباره وارد شو";
            case "device":return "این حساب به گوشی دیگری متصل است";
            case "size":return "فایل باید حداکثر ۱ مگابایت باشد";
            case "full":case "quota":return "فضای سرور یا سهمیه کافی نیست";
            case "domain":return "دامنه معتبر نیست";
            case "slow":return "کمی بعد دوباره امتحان کن";
            case "duration":return "مدت مسدودی نامعتبر است";
            case "key":return "کلید معتبر نیست یا تغییر کرده";
            case "network":return "اتصال امن یا باز کردن کلید ممکن نشد";
            default:return "درخواست انجام نشد";
        }
    }
    void go(String target){
        if(busy){notice("در حال همگام‌سازی…",false);return;}
        composer=null;peer=target;last="";limit=50;refresh();
    }
    EditText composer;
    void refresh(){
        if(!open||busy)return;
        String target=peer;
        task(()->{
            String status=client.sync();
            Map<String,JSONObject> list=new LinkedHashMap<>(client.users);
            Map<String,Integer> counts=new HashMap<>(client.unseen);
            Set<String> pins=new HashSet<>();
            for(String k:list.keySet())if(client.trusted(k))pins.add(k);
            List<JSONObject> data=list.containsKey(target)?client.messages(target,limit):Collections.emptyList();
            String signature=target+list.toString()+data.size()+(data.isEmpty()?"":data.get(0).optString("id")+data.get(data.size()-1).optString("id"))+counts+pins;
            return ()->{
                users=list;trusted=pins;waiting=counts;
                if(!last.equals(signature)){
                    String draft=composer==null?"":composer.getText().toString();
                    composer=null;last=signature;
                    if(target.isEmpty())home(false);
                    else if(target.equals("bot"))home(true);
                    else if(users.containsKey(target))chat(target,data,draft);
                    else go("");
                }
                if(!status.isEmpty())notice(status,false);
            };
        });
    }
    void home(boolean admin){
        page(admin?"ربات مدیریت":"Empathy Gram");
        notice(admin?"مدیریت حساب‌ها  •  فقط مستر":myName+"  •  "+client.host,false);
        if(master&&!admin)add(body,button("ربات مدیریت   ✦",()->go("bot")),-1,4);
        if(admin)add(body,button("＋  ساخت حساب",this::createAccount),-1,4);
        add(body,text(admin?"کاربران":"گفت‌وگوها",INK,20),-1,10);
        if(users.isEmpty())add(body,text("هنوز کاربری اضافه نشده",GREY,15),-1,8);
        for(Map.Entry<String,JSONObject> row:users.entrySet()){
            String key=row.getKey();JSONObject u=row.getValue();
            String ban=u.optString("ban"),name=u.optString("nick");
            LinearLayout card=box(true);card.setBackground(shape(WHITE,18));card.setPadding(d(10),d(8),d(10),d(8));
            TextView icon=text(name.isEmpty()?"•":name.substring(0,name.offsetByCodePoints(0,1)),WHITE,18);
            icon.setBackground(shape(TEAL,24));icon.setGravity(Gravity.CENTER);card.addView(icon,d(46),d(46));
            LinearLayout meta=box(false);
            if(!ban.isEmpty())meta.addView(text(explain(ban),RED,14));
            meta.addView(text(name,INK,17));
            meta.addView(text(key,GREY,12));
            fill(card,meta);
            String state=u.optString("pub").isEmpty()?"دعوت":trusted.contains(key)?"✓":"تأیید";
            if(waiting.containsKey(key))state=waiting.get(key)+" • "+state;
            card.addView(text(state,TEAL,13));
            card.setOnClickListener(v->{if(admin)manage(key,name);else if(u.optString("pub").isEmpty())notice("هنوز وارد نشده",false);
                else if(trusted.contains(key))go(key);else check(key);});
            add(body,card,-1,6);
        }
        if(!admin)add(body,button("خروج از حساب",()->task(()->{
            client.call("logout");client.prefs.edit().remove("session").apply();return ()->lock("");
        })),-1,24);
    }
    void check(String key){
        task(()->{
            if(!client.pin(key).isEmpty()&&!client.trusted(key))throw new Client.Failure("key");
            String code=client.fingerprint(key);
            return ()->prompt(new AlertDialog.Builder(this).setTitle("تأیید هویت مخاطب")
                .setMessage("این عدد را حضوری یا از راهی مطمئن با مخاطبت مقایسه کن. هر دو باید دقیقاً یک مقدار ببینید.\n\n"+code)
                .setNegativeButton("انصراف",null).setPositiveButton("مطابقت دارد",(a,b)->task(()->{
                    client.verify(key,code);return ()->go(key);
                })));
        });
    }
    void createAccount(){
        EditText nick=input("نام نمایشی");
        prompt(new AlertDialog.Builder(this).setTitle("حساب جدید").setView(nick)
            .setNegativeButton("انصراف",null).setPositiveButton("ساخت",(x,y)->{
                String name=nick.getText().toString().trim();
                if(name.length()<1||name.length()>36){notice("نام بین ۱ تا ۳۶ حرف باشد",true);return;}
                task(()->{
                    JSONObject user=client.call("create","nick",name);
                    String credentials=user.getString("user")+"\n"+user.getString("pass");
                    return ()->{
                        TextView t=text(credentials,INK,16);t.setTextIsSelectable(true);t.setTextDirection(View.TEXT_DIRECTION_LTR);
                        prompt(new AlertDialog.Builder(this).setTitle("نام کاربری و رمز • فقط یک‌بار").setView(t)
                            .setCancelable(false).setPositiveButton("ذخیره کردم",null));
                        refresh();
                    };
                });
            }));
    }
    void manage(String target,String name){
        String[] labels={"مسدود ساعتی","مسدود روزانه","مسدود دائمی","رفع مسدودی"};
        String[] modes={"hours","days","forever","lift"};
        prompt(new AlertDialog.Builder(this).setTitle(name+"\n"+target).setItems(labels,(x,i)->{
            EditText n=input(i==0?"تعداد ساعت":"تعداد روز");n.setInputType(InputType.TYPE_CLASS_NUMBER);n.setText("1");
            AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(labels[i]+" • "+name);
            if(i<2)b.setView(n);
            prompt(b.setNegativeButton("لغو",null).setPositiveButton("تأیید",(z,w)->{
                String count=n.getText().toString();
                task(()->{
                    int amount;try{amount=Integer.parseInt(count);}catch(Exception e){throw new Client.Failure("duration");}
                    client.call("ban","target",target,"mode",modes[i],"amount",amount);
                    return ()->{last="";refresh();};
                });
            }));
        }));
    }
    void chat(String key,List<JSONObject> rows,String draft){
        JSONObject peerData=users.get(key);page(peerData.optString("nick"));
        String ban=peerData.optString("ban");
        if(!trusted.contains(key)){notice(explain("key"),true);return;}
        if(!ban.isEmpty())notice(explain(ban),true);else notice("✓  کد مخاطب تأیید شده",false);
        if(rows.size()==limit)add(body,button("پیام‌های قبلی روی گوشی",()->{limit+=50;last="";refresh();}),-1,2);
        add(body,button("درخواست متن‌های قدیمی از مخاطب",()->task(()->{
            client.request(key);return ()->notice("درخواست فرستاده شد • تا یک ساعت منتظر مخاطب می‌مانیم",false);
        })),-1,4);
        SimpleDateFormat time=new SimpleDateFormat("MM/dd  HH:mm",Locale.US);
        for(JSONObject m:rows){
            boolean mine=me.equals(m.optString("from")),file=m.optString("kind").equals("file");
            TextView bubble=text((file?"↓  ذخیرهٔ پیوست":m.optString("text"))+"\n"+time.format(new Date(m.optLong("at"))),INK,16);
            bubble.setMaxWidth((int)(getResources().getDisplayMetrics().widthPixels*0.8));
            bubble.setBackground(shape(mine?0xffc3f2e0:WHITE,18));
            if(file)bubble.setOnClickListener(v->{
                prompt(new AlertDialog.Builder(this).setTitle("ذخیرهٔ نسخهٔ بدون رمز بیرون از برنامه؟")
                    .setNegativeButton("لغو",null).setPositiveButton("ذخیره",(a,b)->{
                        exportId=m.optString("id");attachPeer=key;
                        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"attachment.bin"),9);
                    }));
            });
            LinearLayout line=box(true);line.setGravity(mine?Gravity.RIGHT:Gravity.LEFT);line.addView(bubble);
            add(body,line,-1,5);
        }
        if(!ban.isEmpty())return;
        LinearLayout bottom=box(true);bottom.setPadding(d(6),d(8),d(6),d(8));
        bottom.addView(button("＋",()->{
            if(busy)return;attachPeer=key;
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),8);
        }));
        EditText message=input("پیام");composer=message;message.setText(draft);message.setSelection(draft.length());
        message.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4096)});fill(bottom,message);
        bottom.addView(button("ارسال",()->{
            String value=message.getText().toString().trim();if(value.isEmpty()||busy)return;
            task(()->{client.send(key,value,null);return ()->{if(message.getText().toString().trim().equals(value))message.setText("");refresh();};});
        }));
        root.addView(bottom,-1,-2);ScrollView view=scroll;view.post(()->view.fullScroll(View.FOCUS_DOWN));
    }
}
