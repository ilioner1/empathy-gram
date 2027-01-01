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

public class Main extends MediaKit {
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final android.util.LruCache<String,Drawable> pictures=new android.util.LruCache<>(12);
    Client client;
    volatile int generation;
    boolean open,master,confirming,active,polling,posting;
    String host,loginUser,password,me,myName,scope,peer="",last="",filter="",search="",exportId,attachPeer;
    String quote="",edited="",replyId="",fileQuote="",fileReply="",fileAccount="";
    Uri uri;int fileAction,tab=0,limit=60;
    LinearLayout rows,replyBar,palette;
    ScrollView scroll;
    EditText composer;
    ImageView sendButton;
    TextView quoteLabel;
    Map<String,JSONObject> users=new LinkedHashMap<>(),rooms=new LinkedHashMap<>(),latest=new LinkedHashMap<>();
    Map<String,Integer> unread=new HashMap<>();
    Set<String> trusted=new HashSet<>();
    List<JSONObject> shown=new ArrayList<>();
    final Runnable tick=()->{if(open)refresh();};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        client=new Client(this);colors(client.prefs.getBoolean("dark",false));
        login("");
    }
    @Override public void onResume(){super.onResume();active=true;}
    @Override public void onStop(){
        active=false;if(!confirming)lock("");super.onStop();
    }
    @Override public void onDestroy(){
        generation++;client.stopped=true;ui.removeCallbacksAndMessages(null);
        worker.execute(client::close);worker.shutdown();super.onDestroy();
    }
    @Override public void onBackPressed(){
        if(!open){super.onBackPressed();return;}
        if(palette!=null&&palette.getVisibility()==View.VISIBLE){palette.setVisibility(View.GONE);return;}
        if(!search.isEmpty()){search="";last="";refresh();return;}
        if(!peer.isEmpty()){go("");return;}
        if(tab!=0||!filter.isEmpty()){tab=0;filter="";home();return;}
        lock("");
    }
    void lock(String why){
        generation++;open=false;posting=false;polling=false;password=null;client.stopped=true;
        ui.removeCallbacksAndMessages(null);dismiss();endVoice(false);endPlayer();
        worker.execute(client::close);users.clear();trusted.clear();unread.clear();rooms.clear();latest.clear();shown.clear();pictures.evictAll();
        peer=last=filter=search=quote=edited=replyId="";tab=0;pending=null;
        rows=null;scroll=null;composer=null;palette=null;replyBar=null;quoteLabel=null;sendButton=null;
        login(why);
    }
    void login(String why){
        page("Empathy Gram","",null,null,null);head.setVisibility(View.GONE);
        ScrollView s=new ScrollView(this);s.setFillViewport(true);stage.addView(s,-1,-1);
        LinearLayout body=box(false);body.setGravity(Gravity.CENTER);pad(body,30,25);s.addView(body,-1,-2);
        ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.mark);body.addView(mark,d(96),d(96));
        TextView heading=center("Empathy Gram",ink,28);heading.setTypeface(Typeface.DEFAULT_BOLD);add(body,heading,9);
        add(body,center("برای ورود، مشخصات دریافتی از مدیر را وارد کن.",soft,15),0);
        EditText h=input("دامنهٔ سرور"),u=input("نام کاربری"),p=input("رمز عبور");
        h.setText(client.prefs.getString("host",""));u.setText(client.prefs.getString("me",""));
        for(EditText e:new EditText[]{h,u,p}){e.setTextDirection(View.TEXT_DIRECTION_LTR);e.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);}
        p.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if(client.prefs.contains("session"))add(body,button("باز کردن با قفل گوشی",this::resumeSession),8);
        add(body,h,16);add(body,u,10);add(body,p,10);
        TextView sign=button("ورود به حساب",()->{
            if(p.length()==0||u.length()==0||h.length()==0){notice("هر سه فیلد را وارد کن",true);return;}
            authenticate(h.getText().toString(),u.getText().toString(),p.getText().toString());p.setText("");
        });
        add(body,sign,18);p.setOnEditorActionListener((v,a,e)->{sign.performClick();return true;});
        add(body,center("نشست ۴۸ ساعته  •  اتصال امن به دامنهٔ شخصی",soft,12),8);
        if(!why.isEmpty()){
            TextView error=center(why,W,15);error.setBackgroundColor(RED);root.addView(error,0,new LinearLayout.LayoutParams(-1,-2));
        }
    }
    void resumeSession(){authenticate(client.prefs.getString("host",""),client.prefs.getString("me",""),null);}
    void authenticate(String h,String u,String pass){
        if(confirming||posting)return;
        Intent i=getSystemService(KeyguardManager.class).createConfirmDeviceCredentialIntent("Empathy Gram","باز کردن پیام‌ها");
        if(i==null){notice("ابتدا قفل امن گوشی را فعال کن",true);return;}
        host=h;loginUser=u;password=pass;confirming=true;startActivityForResult(i,7);
    }
    @Override public void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);active=true;
        if(code==7){
            confirming=false;String secret=password;password=null;
            Uri file=uri;uri=null;
            if(result!=RESULT_OK)return;
            notice("اتصال امن به سرور…",false);posting=true;
            task(()->{
                client.stopped=false;client.open(host,loginUser,secret);
                String account=client.me,owner=client.scope,name=client.nick;boolean admin=client.master;
                String target=file!=null&&owner.equals(fileAccount)?attachPeer:"";
                Media media=null;
                if(!target.isEmpty()&&fileAction==8)media=loadFile(file);
                if(!target.isEmpty()&&fileAction==9)try(OutputStream out=getContentResolver().openOutputStream(file)){
                    out.write(client.attachment(target,exportId));
                }
                Media preview=media;
                return ()->{open=true;posting=false;master=admin;me=account;scope=owner;myName=name;
                    peer=target;last="";notice("همگام‌سازی…",false);refresh();
                    if(preview!=null)pending=preview;};
            });return;
        }
        if((code==8||code==9)&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            if(open)lock("");fileAction=code;uri=data.getData();resumeSession();
        }
    }
    Media pending;
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
        super.onRequestPermissionsResult(request,names,results);
        if(request==32&&requestingMic){
            requestingMic=false;
            if(open&&results.length>0&&results[0]==0)voice();else notice("برای ضبط صدا اجازهٔ میکروفون لازم است",true);
        }
    }
    interface Job{Runnable run()throws Exception;}
    void task(Job job){
        int g=generation;
        worker.execute(()->{
            if(g!=generation)return;
            try{
                Runnable result=job.run();ui.post(()->{if(g==generation&&active)result.run();});
            }catch(Exception e){
                String reason=e instanceof Client.Failure?e.getMessage():"network";
                ui.post(()->{
                    if(g!=generation)return;posting=polling=false;
                    if("session".equals(reason))client.prefs.edit().remove("session").apply();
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
            case "size":return "فایل باید حداکثر ۳۲ مگابایت باشد";
            case "full":case "quota":return "فضای سرور یا سهمیه کافی نیست";
            case "domain":return "دامنه معتبر نیست";
            case "slow":return "کمی بعد دوباره امتحان کن";
            case "duration":return "مدت مسدودی نامعتبر است";
            case "key":return "کلید معتبر نیست یا تغییر کرده";
            case "network":return "اتصال امن یا باز کردن کلید ممکن نشد";
            case "unavailable":return "مخاطب فعال نیست یا مسدود شده";
            case "gone":return "فایل در دسترس نیست";
            case "keychange":return "کلید مخاطب تغییر کرده است";
            default:return "درخواست انجام نشد";
        }
    }

    void schedule(){ui.removeCallbacks(tick);if(open)ui.postDelayed(tick,4000);}
    void go(String target){
        if(!open)return;
        if(composer!=null&&!peer.isEmpty()&&edited.isEmpty()&&!posting){
            String p=peer,value=composer.getText().toString();task(()->{client.draft(p,value);return ()->{};});
        }
        dismiss();endPlayer();endVoice(false);hideKeys();
        composer=null;palette=null;quote=edited=replyId=search=filter=last="";limit=60;peer=target;
        if(peer.isEmpty())home();else if(peer.equals("bot"))admin();else showChat("");
        refresh();
    }
    void refresh(){
        if(!open)return;
        if(polling){ui.removeCallbacks(tick);ui.postDelayed(tick,500);return;}
        polling=true;String target=peer,q=search;int take=limit;
        task(()->{
            String status=client.sync();
            Map<String,JSONObject> people=new LinkedHashMap<>(client.users),groups=new LinkedHashMap<>(client.rooms);
            Set<String> pins=new HashSet<>();
            for(String key:people.keySet())if(client.trusted(key))pins.add(key);
            Map<String,JSONObject> recents=new LinkedHashMap<>();
            boolean chat=!target.isEmpty()&&!target.equals("bot");
            List<JSONObject> list=chat?client.messages(target,take,q):new ArrayList<>();
            String draft=chat?client.draft(target):"";
            if(chat)client.read(target);
            Map<String,Integer> counts=new HashMap<>(client.unseen);
            if(target.isEmpty()){
                List<String> keys=new ArrayList<>(people.keySet());keys.addAll(groups.keySet());keys.add(client.me);
                for(String k:keys){List<JSONObject> row=client.messages(k,1,"");if(!row.isEmpty())recents.put(k,row.get(0));}
            }
            String signature=target+q+people+groups+counts+pins+recents+list.toString();
            return ()->{
                polling=false;
                if(!target.equals(peer)||!q.equals(search)){refresh();return;}
                users=people;rooms=groups;unread=counts;trusted=pins;
                if(!chat)latest=recents;
                if(!signature.equals(last)){
                    boolean first=last.isEmpty();last=signature;
                    if(target.isEmpty()){
                        if(first||rows==null)home();else fillHome();
                    }else if(target.equals("bot"))admin();
                    else{
                        shown=list;
                        if(first||composer==null||!allowed(target))showChat(draft);
                        paintMessages(first);
                    }
                }
                if(!status.isEmpty())notice(status,false);
                if(pending!=null&&chat){
                    Media file=pending;pending=null;
                    quote=fileQuote;replyId=fileReply;showQuote();
                    prompt(new AlertDialog.Builder(this).setTitle("ارسال به "+name(peer)+"؟")
                        .setMessage(file.title+"  •  "+bytes(file.data.length)).setNegativeButton("لغو",null)
                        .setPositiveButton("ارسال",(a,b)->sendMedia(file)));
                }
                schedule();
            };
        });
    }
    String name(String k){
        if(k.equals(me))return "پیام‌های ذخیره‌شده";
        if(k.equals("bot"))return "ربات مدیریت";
        JSONObject item=users.get(k);if(item!=null)return item.optString("nick",k);
        item=rooms.get(k);return item==null?k:item.optString("name");
    }
    String face(String k){return k.equals(me)?"saved":rooms.containsKey(k)?rooms.get(k).optBoolean("channel")?"channel":"group":k;}
    String ban(String k){JSONObject item=users.get(k);return item==null?"":item.optString("ban");}
    boolean allowed(String p){
        if(me.equals(p))return true;
        if(rooms.containsKey(p)){
            JSONObject r=rooms.get(p);if(r.optBoolean("channel")&&!me.equals(r.optString("owner")))return false;
            for(String member:Client.members(r))if(!member.equals(me)&&(!trusted.contains(member)||!ban(member).isEmpty()))return false;
            return true;
        }
        return trusted.contains(p)&&ban(p).isEmpty();
    }
    String pref(String what,String who){return scope+"/"+what+"/"+who;}
    boolean flag(String f,String k){return client.prefs.getBoolean(pref(f,k),false);}
    void toggle(String f,String k){client.prefs.edit().putBoolean(pref(f,k),!flag(f,k)).apply();fillHome();}
    String time(long ts){return new SimpleDateFormat(System.currentTimeMillis()-ts>86400000?"MM/dd":"HH:mm",Locale.US).format(new Date(ts));}
    String preview(JSONObject m){
        if(m==null)return "";
        if(m.optString("kind").equals("file")){
            String mime=m.optString("mime");
            return mime.startsWith("image/")?mime.contains("gif")?"GIF":"عکس":mime.startsWith("video/")?"ویدیو":m.optBoolean("voice")?"پیام صوتی":m.optString("text","پیوست");
        }
        return m.optString("text");
    }
    void home(){
        page("Empathy Gram","","menu",this::menu,null);
        head.addView(icon("search","جست‌وجوی مخاطب",W,()->searchBox(false)));
        head.addView(icon("lock","قفل برنامه",W,()->lock("")));
        LinearLayout tabs=box(true);tabs.setBackgroundColor(bar);
        String[] labels={"همه","شخصی","گروه‌ها","کانال‌ها","بایگانی"};
        for(int i=0;i<labels.length;i++){
            int index=i;LinearLayout item=box(false);
            TextView t=center(labels[i],tab==i?W:0xffc9dfef,14);pad(t,1,10);
            item.addView(t,-1,-2);View mark=new View(this);mark.setBackground(shape(i==tab?W:Color.TRANSPARENT,3));
            item.addView(mark,-1,d(3));action(item,()->{tab=index;home();});fill(tabs,item);
        }
        root.addView(tabs,1,new LinearLayout.LayoutParams(-1,-2));
        scroll=new ScrollView(this);scroll.setFillViewport(true);rows=box(false);rows.setGravity(Gravity.TOP);rows.setPadding(0,0,0,d(88));
        scroll.addView(rows,-1,-2);stage.addView(scroll,-1,-1);
        ImageView fab=icon("compose","پیام جدید",W,this::compose);fab.setBackground(shape(0xff299cde,40));fab.setElevation(d(5));
        place(stage,fab,d(58),d(58),Gravity.LEFT|Gravity.BOTTOM,18);fillHome();
    }
    void fillHome(){
        if(!peer.isEmpty()||rows==null)return;
        rows.removeAllViews();
        if(!filter.isEmpty())option(rows,"close","پاک کردن جست‌وجو  •  "+filter,()->{filter="";fillHome();});
        if(master&&tab==0&&filter.isEmpty())contact(rows,"bot",false);
        List<String> keys=new ArrayList<>(users.keySet());keys.addAll(rooms.keySet());keys.add(me);
        keys.sort((a,b)->{
            int cmp=Boolean.compare(flag("pin",b),flag("pin",a));if(cmp!=0)return cmp;
            return Long.compare(latest.containsKey(b)?latest.get(b).optLong("at"):0,latest.containsKey(a)?latest.get(a).optLong("at"):0);
        });
        int visible=0;
        for(String k:keys){
            boolean room=rooms.containsKey(k),channel=room&&rooms.get(k).optBoolean("channel");
            if(flag("arch",k)!=(tab==4)||tab==1&&room||tab==2&&(!room||channel)||tab==3&&!channel)continue;
            if(!(name(k)+" "+k+" "+preview(latest.get(k))).toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT)))continue;
            contact(rows,k,false);visible++;
        }
        if(visible==0){
            add(rows,center("گفت‌وگویی پیدا نشد",soft,16),50);
            if(tab==2||tab==3){TextView b=button(tab==2?"ساخت گروه":"ساخت کانال",()->newRoom(tab==3));add(rows,b,12);}
        }
    }
    void contact(LinearLayout parent,String k,boolean admin){
        String display=name(k);JSONObject lastMessage=latest.get(k);String status=ban(k);
        LinearLayout row=box(true);row.setBackgroundColor(!admin&&flag("pin",k)?panel:paper);pad(row,13,10);
        View pic=avatar(face(k),display,55);row.addView(pic,d(55),d(55));
        LinearLayout lines=box(false);pad(lines,12,0);fill(row,lines);
        if(!status.isEmpty()){
            TextView warning=bold(explain(status),RED,13);lines.addView(warning,-1,-2);
        }
        TextView label=bold(display,ink,17);single(label);lines.addView(label,-1,-2);
        String second=admin?k:k.equals("bot")?"ساخت حساب و مدیریت دسترسی‌ها":lastMessage!=null?
            (me.equals(lastMessage.optString("from"))&&!k.equals(me)?"شما: ":"")+preview(lastMessage):
            k.equals(me)?"یادداشت‌ها و فایل‌های شخصی":rooms.containsKey(k)?Client.members(rooms.get(k)).size()+" عضو":
            users.get(k).optString("pub").isEmpty()?"در انتظار اولین ورود":trusted.contains(k)?"شروع گفت‌وگو":"تطبیق کد امنیتی";
        TextView preview=text(second,k.equals("bot")?accent:soft,14);single(preview);add(lines,preview,5);
        LinearLayout tail=box(false);tail.setGravity(Gravity.CENTER);
        if(lastMessage!=null&&!admin)tail.addView(text(time(lastMessage.optLong("at")),soft,12));
        int count=unread.getOrDefault(k,0);
        if(count>0&&!admin){
            TextView badge=center(String.valueOf(count),W,13);badge.setBackground(shape(0xff3fa5e5,14));pad(badge,7,2);
            badge.setMinWidth(d(22));tail.addView(badge);
        }else if(flag("pin",k)&&!admin){ImageView pin=icon("pin","سنجاق شده",soft,null);pad(pin,1,1);tail.addView(pin,d(18),d(18));}
        row.addView(tail);action(row,()->{if(admin)manage(k,display);else visit(k);});
        if(!admin&&!k.equals("bot"))row.setOnLongClickListener(v->{
            LinearLayout list=sheet(display);
            option(list,"pin",flag("pin",k)?"برداشتن سنجاق":"سنجاق کردن",()->toggle("pin",k));
            option(list,"archive",flag("arch",k)?"بیرون آوردن از بایگانی":"بایگانی",()->toggle("arch",k));
            if(users.containsKey(k))option(list,"lock","کد امنیتی",()->check(k));
            return true;
        });
        parent.addView(row,-1,-2);View divider=new View(this);divider.setBackgroundColor(line);
        LinearLayout.LayoutParams dp=new LinearLayout.LayoutParams(-1,d(1));dp.rightMargin=d(80);parent.addView(divider,dp);
    }
    void visit(String k){
        if(users.containsKey(k)&&!trusted.contains(k)){
            if(users.get(k).optString("pub").isEmpty()){notice("این مخاطب هنوز وارد نشده",true);return;}
            check(k);return;
        }
        go(k);
    }
    void searchBox(boolean chat){
        EditText term=input(chat?"متن پیام":"نام، شناسه یا آخرین پیام");term.setText(chat?search:filter);
        prompt(new AlertDialog.Builder(this).setTitle("جست‌وجو").setView(term).setNegativeButton("بستن",null)
        .setPositiveButton("جست‌وجو",(a,b)->{
            if(chat){search=term.getText().toString().trim();last="";refresh();}
            else{filter=term.getText().toString().trim();tab=0;home();}
        }));focus(term);
    }
    void menu(){
        LinearLayout list=sheet(myName);
        LinearLayout info=box(true);info.addView(avatar(me,myName,52),d(52),d(52));
        TextView who=text(me+"\n"+client.host,soft,13);pad(who,12,6);who.setTextIsSelectable(true);fill(info,who);add(list,info,0);
        option(list,"saved","پیام‌های ذخیره‌شده",()->go(me));
        option(list,"group","گروه جدید",()->newRoom(false));option(list,"channel","کانال جدید",()->newRoom(true));
        option(list,"archive","بایگانی",()->{tab=4;home();});
        if(master)option(list,"bot","ربات مدیریت",()->go("bot"));
        option(list,"theme",night?"روشن کردن پوسته":"حالت شب",()->{
            client.prefs.edit().putBoolean("dark",!night).apply();colors(!night);home();
        });
        option(list,"lock","قفل کردن",()->lock(""));
        option(list,"logout","خروج از حساب",()->task(()->{
            client.call("logout");client.prefs.edit().remove("session").commit();return ()->lock("");
        }));
    }
    void compose(){
        LinearLayout list=sheet("پیام جدید");
        option(list,"group","گروه جدید",()->newRoom(false));option(list,"channel","کانال جدید",()->newRoom(true));
        if(master)option(list,"user","ساخت حساب جدید",this::createAccount);
        for(String k:users.keySet())option(list,"user",name(k)+(trusted.contains(k)?"":"  •  تأیید نشده"),()->visit(k));
    }
    void newRoom(boolean channel){
        dismiss();hideKeys();
        int cap=Client.capacity(channel);
        Dialog picker=dialog=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
        Window window=picker.getWindow();window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout list=box(false);list.setBackgroundColor(paper);
        list.setOnApplyWindowInsetsListener((v,w)->{v.setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());return w;});
        LinearLayout top=box(true);top.setBackgroundColor(bar);top.addView(icon("back","بازگشت",W,this::dismiss));
        fill(top,bold(channel?"کانال جدید":"گروه جدید",W,19));
        TextView count=bold("",W,16);pad(count,16,0);count.setTextDirection(View.TEXT_DIRECTION_LTR);top.addView(count,-2,-2);
        list.addView(top,-1,d(58));
        LinearLayout body=box(false);pad(body,14,10);tall(list,body);
        EditText input=input(channel?"نام کانال":"نام گروه");add(body,input,0);
        EditText searchMember=input("جست‌وجوی نام یا شناسه");add(body,searchMember,8);
        Set<String> chosen=new LinkedHashSet<>();
        LinearLayout controls=box(true);TextView hint=text("مخاطبان تأییدشده • با احتساب خودت",soft,13);
        fill(controls,hint);TextView clear=center("لغو انتخاب",accent,14);
        controls.addView(clear,-2,d(44));add(body,controls,0);
        ScrollView scroller=new ScrollView(this);LinearLayout people=box(false);scroller.addView(people,-1,-2);tall(body,scroller);
        TextView send=button("ساخت و ارسال دعوت",()->{
            String value=input.getText().toString().trim();
            if(value.isEmpty()||value.length()>48){input.setError("نام باید بین ۱ تا ۴۸ نویسه باشد");return;}
            if(chosen.isEmpty()||chosen.size()>=cap)return;
            List<String> invitees=new ArrayList<>(chosen);
            dismiss();notice("ارسال دعوت…",false);task(()->{
                String rid=client.createRoom(value,invitees,channel);
                return ()->{last="";refresh();notice("گفت‌وگو ساخته شد",false);};
            });
        });add(body,send,8);
        Map<String,CheckBox> boxes=new LinkedHashMap<>();
        Runnable update=()->{
            count.setText(String.format(new Locale("fa"),"%d / %d",chosen.size()+1,cap));
            boolean full=chosen.size()+1>=cap;
            hint.setText(full?"ظرفیت تکمیل شد • با احتساب خودت":"مخاطبان تأییدشده • با احتساب خودت");
            for(CheckBox check:boxes.values()) {
                boolean enabled=!full||check.isChecked();
                check.setEnabled(enabled);check.setAlpha(enabled?1f:.42f);
            }
            clear.setVisibility(chosen.isEmpty()?View.GONE:View.VISIBLE);
            send.setEnabled(!chosen.isEmpty());send.setAlpha(chosen.isEmpty()?.48f:1f);
        };
        for(String k:users.keySet())if(trusted.contains(k)&&!k.equals(me)&&ban(k).isEmpty()){
            CheckBox c=new CheckBox(this);c.setText(name(k)+"\n"+k);c.setTextColor(ink);c.setTextSize(15);
            c.setButtonTintList(android.content.res.ColorStateList.valueOf(accent));c.setMinHeight(d(60));pad(c,8,6);
            c.setOnCheckedChangeListener((v,b)->{
                if(b&&chosen.size()>=cap-1){v.setChecked(false);return;}
                if(b)chosen.add(k);else chosen.remove(k);
                update.run();
            });
            boxes.put(k,c);people.addView(c,-1,-2);
        }
        TextView empty=center(boxes.isEmpty()?"ابتدا کد امنیتی مخاطبان را تأیید کن.":"مخاطبی پیدا نشد",soft,15);
        add(people,empty,14);empty.setVisibility(boxes.isEmpty()?View.VISIBLE:View.GONE);
        action(clear,()->{for(CheckBox c:boxes.values())c.setChecked(false);});
        watch(searchMember,q->{
            String term=q.trim().toLowerCase(Locale.ROOT);int visible=0;
            for(CheckBox c:boxes.values()){
                boolean match=c.getText().toString().toLowerCase(Locale.ROOT).contains(term);
                c.setVisibility(match?View.VISIBLE:View.GONE);if(match)visible++;
            }
            empty.setVisibility(visible==0?View.VISIBLE:View.GONE);scroller.scrollTo(0,0);
        });
        update.run();picker.setContentView(list);picker.show();window.setLayout(-1,-1);
    }
    void check(String key){
        task(()->{
            if(!client.pin(key).isEmpty()&&!client.trusted(key))throw new Client.Failure("keychange");
            String code=client.fingerprint(key);boolean pinned=client.trusted(key);
            return ()->{
                TextView fingerprint=center(code,0xff173853,18);fingerprint.setTypeface(Typeface.MONOSPACE);
                fingerprint.setTextDirection(View.TEXT_DIRECTION_LTR);
                AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("کد امنیتی • "+name(key)).setView(fingerprint)
                    .setMessage("کد را با گوشی مخاطبت از راهی مطمئن تطبیق بده. دو طرف باید دقیقاً همین کد را ببینند.")
                    .setNegativeButton("بستن",null);
                if(!pinned)b.setPositiveButton("مطابقت دارد",(a,x)->task(()->{
                    client.verify(key,code);return ()->{trusted.add(key);go(key);};
                }));
                prompt(b);
            };
        });
    }
    void admin(){
        page("ربات مدیریت","فقط مستر","back",()->go(""),avatar("bot","",40));
        rows=box(false);rows.setGravity(Gravity.TOP);
        scroll=new ScrollView(this);scroll.addView(rows,-1,-2);stage.addView(scroll,-1,-1);
        option(rows,"user","ساخت حساب جدید",this::createAccount);
        add(rows,center("برای مسدودی ساعتی، روزانه، دائمی یا رفع آن روی کاربر بزن.",soft,14),2);
        for(String k:users.keySet())contact(rows,k,true);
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
                        TextView t=text(credentials,0xff172532,16);t.setTextIsSelectable(true);t.setTextDirection(View.TEXT_DIRECTION_LTR);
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
    String subtitle(String p){
        if(rooms.containsKey(p))return Client.members(rooms.get(p)).size()+(rooms.get(p).optBoolean("channel")?" مشترک":" عضو");
        return p.equals(me)?"ذخیره روی این گوشی":"ارتباط رمزنگاری‌شده";
    }
    void showChat(String draft){
        String p=peer;
        if(composer!=null&&composer.length()>0)draft=composer.getText().toString();
        page(name(p),subtitle(p),"back",()->go(""),avatar(face(p),name(p),40));
        action(head.getChildAt(2),this::details);
        head.addView(icon("search","جست‌وجوی پیام",W,()->searchBox(true)));
        head.addView(icon("more","گزینه‌های گفتگو",W,this::details));
        wallpaper(stage);
        if(!ban(p).isEmpty()){
            TextView banned=center(explain(ban(p)),W,14);banned.setBackgroundColor(RED);root.addView(banned,1,new LinearLayout.LayoutParams(-1,-2));
        }
        scroll=new ScrollView(this);scroll.setFillViewport(true);rows=box(false);rows.setGravity(Gravity.BOTTOM);pad(rows,8,8);
        scroll.addView(rows,-1,-2);stage.addView(scroll,-1,-1);
        if(!search.isEmpty()){
            TextView clear=center("×   جست‌وجو در پیام‌ها  •  "+search,accent,14);
            action(clear,()->{search="";last="";refresh();});root.addView(clear,-1,-2);
        }
        composer=null;palette=null;replyBar=null;
        if(!allowed(p)){
            boolean readOnly=rooms.containsKey(p)&&rooms.get(p).optBoolean("channel")&&!me.equals(rooms.get(p).optString("owner"));
            TextView state=center(readOnly?"فقط سازنده می‌تواند منتشر کند":"ارسال غیرفعال است • وضعیت اعضا و تأیید کلیدها را بررسی کن",soft,14);
            action(state,this::details);root.addView(state,-1,-2);return;
        }
        replyBar=box(true);replyBar.setBackgroundColor(panel);
        quoteLabel=text("",nightInk,14);pad(quoteLabel,14,7);quoteLabel.setMaxLines(2);fill(replyBar,quoteLabel);
        replyBar.addView(icon("close","لغو پاسخ یا ویرایش",soft,()->{if(!edited.isEmpty())composer.setText("");clearQuote();}));
        root.addView(replyBar,-1,-2);showQuote();
        LinearLayout send=box(true);pad(send,3,4);
        send.addView(icon("smile","ایموجی و استیکر",soft,this::stickers));
        EditText e=composer=input("پیام");e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setSingleLine(false);e.setMaxLines(5);e.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        e.setBackgroundColor(Color.TRANSPARENT);pad(e,4,8);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4096)});
        e.setOnClickListener(v->{if(palette!=null)palette.setVisibility(View.GONE);});fill(send,e);
        send.addView(icon("clip","پیوست",soft,this::pick));
        sendButton=icon("mic","ضبط پیام صوتی",W,()->{
            if(posting){notice("ارسال قبلی در حال انجام است",false);return;}
            if(e.getText().toString().trim().isEmpty())voice();else publish(e.getText().toString().trim(),null,false);
        });
        sendButton.setBackground(shape(0xff2698dc,24));pad(sendButton,10,10);send.addView(sendButton,d(44),d(44));
        watch(e,s->{
            boolean empty=s.trim().isEmpty();
            sendButton.setImageDrawable(symbol(empty?"mic":edited.isEmpty()?"send":"check",W));
            sendButton.setContentDescription(empty?"ضبط پیام صوتی":"ارسال");
        });
        e.setText(draft);e.setSelection(e.length());root.addView(send,-1,-2);
        palette=box(false);palette.setVisibility(View.GONE);root.addView(palette,-1,d(235));
    }
    void showQuote(){
        if(replyBar==null)return;
        replyBar.setVisibility(quote.isEmpty()?View.GONE:View.VISIBLE);
        quoteLabel.setText((edited.isEmpty()?"پاسخ به پیام":"ویرایش پیام")+"\n"+quote);
    }
    void clearQuote(){edited=quote=replyId="";showQuote();}
    void details(){
        String p=peer;LinearLayout list=sheet(name(p));add(list,center(subtitle(p),soft,14),0);
        option(list,"photo","رسانه‌ها و فایل‌های محلی",this::gallery);
        if(users.containsKey(p)){
            option(list,"lock","مشاهدهٔ کد امنیتی",()->check(p));
            option(list,"reply","درخواست متن‌های قدیمی از مخاطب",()->task(()->{
                client.request(p);return ()->notice("درخواست فرستاده شد • مهلت پاسخ یک ساعت است",false);
            }));
        }
        if(rooms.containsKey(p)){
            JSONObject room=rooms.get(p);
            for(String k:Client.members(room)){
                String info=k.equals(me)?"شما":name(k);
                if(k.equals(room.optString("owner")))info+="  •  سازنده";
                if(!k.equals(me)&&!trusted.contains(k))info+="  •  تأیید نشده";
                option(list,"user",info,()->{if(!k.equals(me))visit(k);});
            }
        }
        option(list,"lock","قفل برنامه",()->lock(""));
    }
    void gallery(){
        String p=peer;
        task(()->{
            List<JSONObject> files=new ArrayList<>();
            try(Cursor c=client.db.rawQuery("SELECT id,peer,kind,body FROM log WHERE peer=? AND kind='file' ORDER BY stamp DESC LIMIT 100",new String[]{p})){
                while(c.moveToNext())files.add(client.record(c));
            }
            return ()->{
                if(!p.equals(peer))return;
                LinearLayout list=sheet("رسانه‌ها و فایل‌ها");
                if(files.isEmpty())add(list,center("فایلی در این گفتگو نیست",soft,15),12);
                for(JSONObject m:files)option(list,"file",m.optString("text")+" • "+bytes(m.optInt("size")),()->openFile(m));
            };
        });
    }
    void pick(){
        if(posting||!edited.isEmpty())return;
        LinearLayout list=sheet("پیوست تا ۳۲ مگابایت");
        option(list,"photo","عکس، ویدیو یا GIF",()->selectFile("image/*","video/*"));
        option(list,"music","موسیقی و صدا",()->selectFile("audio/*"));
        option(list,"file","فایل و سند",()->selectFile("*/*"));option(list,"mic","ضبط صدا",this::voice);
    }
    void selectFile(String... types){
        attachPeer=peer;fileQuote=quote;fileReply=replyId;fileAccount=scope;
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(types.length==1?types[0]:"*/*");
        if(types.length>1)pick.putExtra(Intent.EXTRA_MIME_TYPES,types);
        startActivityForResult(pick,8);
    }
    void stickers(){
        if(palette.getVisibility()==View.VISIBLE){palette.setVisibility(View.GONE);return;}
        hideKeys();palette.removeAllViews();palette.setVisibility(View.VISIBLE);
        LinearLayout tabs=box(true);ScrollView emojis=new ScrollView(this);LinearLayout lines=box(false);emojis.addView(lines);
        TextView faces=center("ایموجی",accent,15),stickers=center("استیکر",soft,15);
        fill(tabs,faces);fill(tabs,stickers);palette.addView(tabs,-1,-2);tall(palette,emojis);
        action(faces,()->{faces.setTextColor(accent);stickers.setTextColor(soft);grid(lines,false);});
        action(stickers,()->{stickers.setTextColor(accent);faces.setTextColor(soft);grid(lines,true);});grid(lines,false);
    }
    void grid(LinearLayout lines,boolean big){
        lines.removeAllViews();
        String[] all=(big?"🐻 🐱 🦊 🐼 😍 🫶 🐧 🍉 🥳 😭 🐣 🦋 🐶 🦄 🤍 🌙 🫂 🥰 😎 🤗":
            "😀 😃 😄 😁 😅 🤣 😂 😉 😊 😇 🥰 😍 🤩 😘 😋 😜 🤪 🤗 🤭 🤔 🫡 😐 🙄 😏 😔 😭 😤 😡 🤯 🥺 🥹 😴 😎 🥳 👍 👎 ✌️ 🙏 👏 🤝 🥲 ❤️ 🤍 💚 💙 💜 💔 💯 🔥 🎉 ✨ 🌹 🌙 🍀 🫂 🫶").split(" ");
        int n=big?4:7;
        for(int i=0;i<all.length;i+=n){
            LinearLayout row=box(true);
            for(int j=i;j<i+n;j++){
                if(j>=all.length){fill(row,new View(this));continue;}
                String value=all[j];TextView cell=center(value,ink,big?41:25);pad(cell,0,6);
                action(cell,()->{if(big){palette.setVisibility(View.GONE);publish(value,null,true);}
                    else composer.getText().insert(Math.max(0,composer.getSelectionStart()),value);});
                fill(row,cell);
            }
            lines.addView(row,-1,-2);
        }
    }
    void sendMedia(Media media){publish(media.title,media,false);}
    void publish(String value,Media file,boolean sticker){
        if(posting||!allowed(peer))return;
        String p=peer,reply=replyId,summary=quote,edit=edited,current=composer==null?"":composer.getText().toString();
        posting=true;int g=generation;
        if(file!=null)notice("در حال رمزگذاری…",false);
        task(()->{
            client.progress=(a,b)->ui.post(()->{if(g==generation&&peer.equals(p))notice("ارسال  "+(a*100/b)+"٪",false);});
            if(!edit.isEmpty())client.change(p,edit,"edit",value);
            else{
                JSONObject m=obj("text",value,"sticker",sticker);
                if(!reply.isEmpty())m.put("reply",reply).put("quote",summary);
                if(file!=null)m.put("mime",file.mime).put("voice",file.title.equals("voice.m4a"));
                client.publish(p,m,file==null?null:file.data);
            }
            return ()->{posting=false;if(p.equals(peer)){
                if(composer!=null&&composer.getText().toString().equals(current)&&!sticker)composer.setText("");
                clearQuote();if(file!=null)notice("ارسال شد",false);
            }refresh();};
        });
    }
    void openFile(JSONObject m){
        String p=peer,id=m.optString("id"),mime=m.optString("mime"),label=m.optString("text");
        if(!mime.startsWith("image/")&&!mime.startsWith("audio/")&&!mime.startsWith("video/")){export(m);return;}
        task(()->{
            byte[] b=client.attachment(p,id);
            if(mime.startsWith("image/")){
                try{Drawable image=decode(b,2048);return ()->{if(p.equals(peer))showPicture(image,label);};}
                catch(Exception e){return ()->notice("تصویر خوانده نشد",true);}
            }
            return ()->{if(p.equals(peer))play(b,mime.startsWith("video/"),label);};
        });
    }
    void export(JSONObject m){
        prompt(new AlertDialog.Builder(this).setTitle("ذخیرهٔ نسخهٔ بدون رمز بیرون از برنامه؟")
            .setNegativeButton("لغو",null).setPositiveButton("ذخیره",(a,b)->{
                exportId=m.optString("id");attachPeer=peer;fileAccount=scope;
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,m.optString("text","attachment.bin").replaceAll("[\\\\/\\p{Cntrl}\\p{Cf}]","_")),9);
            }));
    }
    void paintMessages(boolean reset){
        int old=scroll.getScrollY();boolean follow=reset||old+scroll.getHeight()+d(100)>=rows.getHeight();
        rows.removeAllViews();
        if(shown.size()>=limit&&limit<5000){
            TextView more=center("پیام‌های قبلی",W,14);more.setBackground(shape(0x80445566,20));
            action(more,()->{limit+=60;refresh();});rows.addView(more,-1,-2);
        }
        String day="";
        if(shown.isEmpty()){
            TextView empty=center(search.isEmpty()?"هنوز پیامی نیست":"پیامی پیدا نشد",W,15);
            empty.setBackground(shape(0x88456873,20));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.gravity=Gravity.CENTER_HORIZONTAL;lp.bottomMargin=d(55);rows.addView(empty,lp);
        }
        for(JSONObject m:shown){
            String date=new SimpleDateFormat("EEE  d MMM",new Locale("fa")).format(new Date(m.optLong("at")));
            if(!date.equals(day)){
                TextView pill=center(date,W,12);pill.setBackground(shape(0x84475e65,18));pad(pill,14,4);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,d(9),0,d(7));lp.gravity=Gravity.CENTER_HORIZONTAL;
                rows.addView(pill,lp);day=date;
            }
            bubble(m);
        }
        ScrollView view=scroll;
        view.post(()->{if(follow)view.fullScroll(View.FOCUS_DOWN);else view.scrollTo(0,old);});
    }
    void bubble(JSONObject m){
        String from=m.optString("from"),mid=m.optString("id"),p=peer;
        boolean mine=me.equals(from),file=m.optString("kind").equals("file"),sticker=m.optBoolean("sticker");
        int width=Math.min(d(365),(int)(getResources().getDisplayMetrics().widthPixels*.76));
        LinearLayout line=box(true);line.setGravity(mine?Gravity.RIGHT:Gravity.LEFT);
        LinearLayout card=box(false);pad(card,10,6);
        GradientDrawable back=shape(mine?outgoing:paper,16);float r=d(17),tail=d(4);
        back.setCornerRadii(new float[]{r,r,r,r,mine?tail:r,mine?tail:r,mine?r:tail,mine?r:tail});
        card.setBackground(back);card.setElevation(d(.8f));
        if(!mine&&Client.room(p)){TextView author=bold(name(from),nightInk,13);author.setMaxWidth(width-d(24));card.addView(author,-2,-2);}
        if(m.has("forward"))card.addView(bold("فوروارد شده",accent,12),-2,-2);
        if(!m.optString("quote").isEmpty()){
            TextView reply=text(m.optString("quote"),nightInk,13);reply.setMaxLines(2);reply.setMaxWidth(width-d(25));
            reply.setBackground(shape(0x1a2186bc,8));pad(reply,10,5);
            reply.setOnClickListener(v->{
                View target=rows.findViewWithTag(m.optString("reply"));
                if(target!=null){scroll.smoothScrollTo(0,Math.max(0,target.getTop()-d(50)));target.setAlpha(.4f);target.animate().alpha(1).setDuration(500);}
                else notice("پیام در این صفحه نیست",false);
            });card.addView(reply,-2,-2);
        }
        if(file){
            String mime=m.optString("mime");
            if(mime.startsWith("image/")){
                ImageView thumb=new ImageView(this);thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumb.setBackground(shape(panel,12));thumb.setClipToOutline(true);thumb.setImageDrawable(symbol("photo",soft));
                card.addView(thumb,width-d(25),d(180));thumbnail(thumb,m);
            }
            LinearLayout info=box(true);
            ImageView play=icon(mime.startsWith("audio/")||mime.startsWith("video/")?"play":"file","باز کردن",W,null);
            play.setBackground(shape(0xff399bd7,24));info.addView(play,d(42),d(42));
            LinearLayout labels=box(false);pad(labels,8,4);TextView label=bold(preview(m),ink,15);
            single(label);labels.addView(label,-1,-2);labels.addView(text(bytes(m.optInt("size")),soft,13));fill(info,labels);
            card.addView(info,width-d(25),-2);
        }else{
            TextView value=text(m.optString("text"),ink,sticker?68:17);value.setMaxWidth(width-d(22));
            value.setLineSpacing(0,1.08f);card.addView(value,-2,-2);
            if(sticker){card.setScaleX(.8f);card.setScaleY(.8f);card.animate().scaleX(1).scaleY(1).setDuration(380).setInterpolator(CubicBezierInterpolator.EASE_OUT_BACK);}
        }
        JSONObject reactions=m.optJSONObject("reactions");
        if(reactions!=null&&reactions.length()>0){
            Map<String,Integer> count=new LinkedHashMap<>();
            Iterator<String> it=reactions.keys();while(it.hasNext()){String k=reactions.optString(it.next());count.put(k,count.getOrDefault(k,0)+1);}
            StringBuilder label=new StringBuilder();for(String k:count.keySet())label.append(k).append(" ").append(count.get(k)).append("  ");
            TextView chips=text(label.toString(),nightInk,13);chips.setBackground(shape(0x242188de,12));pad(chips,8,2);chips.setMaxWidth(width-d(22));card.addView(chips,-2,-2);
        }
        String meta=(m.optBoolean("edited")?"ویرایش شده  ":"")+new SimpleDateFormat("HH:mm",Locale.US).format(new Date(m.optLong("at")))+
                (mine&&!p.equals(me)?m.optBoolean("seen")?"  ✓✓":"  ✓":"");
        TextView stamp=text(meta,mine&&!night?0xff4a8857:soft,11);stamp.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout.LayoutParams stampLP=new LinearLayout.LayoutParams(-2,-2);stampLP.gravity=Gravity.LEFT;card.addView(stamp,stampLP);
        card.setOnClickListener(v->{if(file)openFile(m);else actions(m);});
        card.setOnLongClickListener(v->{actions(m);return true;});
        card.setOnTouchListener(new View.OnTouchListener(){
            float startX;boolean moving;
            public boolean onTouch(View v,MotionEvent e){
                if(composer==null||posting)return false;
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:startX=e.getRawX();moving=false;break;
                    case MotionEvent.ACTION_MOVE:
                        float delta=e.getRawX()-startX;
                        if(Math.abs(delta)>d(12)||moving){
                            moving=true;v.getParent().requestDisallowInterceptTouchEvent(true);v.cancelLongPress();
                            v.setTranslationX(Math.max(-d(75),Math.min(d(75),delta)));
                        }break;
                    case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:
                        if(moving){v.setPressed(false);
                            if(e.getActionMasked()==MotionEvent.ACTION_UP&&Math.abs(v.getTranslationX())>d(50))respond(m);
                            v.animate().translationX(0).setDuration(160);return true;
                        }
                }return false;
            }
        });
        line.setTag(mid);line.addView(card,-2,-2);add(rows,line,4);
    }
    void thumbnail(ImageView view,JSONObject m){
        String mid=m.optString("id"),p=peer;int g=generation;
        Drawable cached=pictures.get(mid);if(cached!=null){view.setImageDrawable(cached);return;}
        if(m.optInt("size")>6000000)return;
        worker.execute(()->{
            if(generation!=g||!view.isAttachedToWindow())return;
            try{
                byte[] data=client.attachment(p,mid);
                Drawable thumb=decode(data,460);
                ui.post(()->{if(g==generation){pictures.put(mid,thumb);view.setImageDrawable(thumb);}});
            }catch(Exception ignored){}
        });
    }
    void respond(JSONObject m){
        if(composer==null)return;
        quote=preview(m);if(quote.length()>130)quote=quote.substring(0,130);
        edited="";replyId=m.optString("id");showQuote();focus(composer);
    }
    void actions(JSONObject m){
        String p=peer,mid=m.optString("id");boolean mine=me.equals(m.optString("from")),file=m.optString("kind").equals("file");
        LinearLayout list=sheet("پیام");
        if(allowed(p)){
            LinearLayout emojis=box(true);
            for(String s:new String[]{"❤️","👍","😂","🔥","😢","👏"}){
                TextView icon=center(s,ink,24);pad(icon,0,6);
                action(icon,()->{
                    dismiss();JSONObject reactions=m.optJSONObject("reactions");
                    String v=reactions!=null&&reactions.optString(me).equals(s)?"":s;
                    task(()->{client.change(p,mid,"react",v);return this::refresh;});
                });fill(emojis,icon);
            }
            list.addView(emojis,-1,d(54));option(list,"reply","پاسخ",()->respond(m));
            if(mine&&!file&&!m.optBoolean("sticker"))option(list,"compose","ویرایش",()->{
                edited=mid;replyId="";quote=preview(m);showQuote();composer.setText(quote);composer.setSelection(composer.length());focus(composer);
            });
        }
        if(!file)option(list,"copy","کپی متن",()->{
            ClipData clip=ClipData.newPlainText("Empathy Gram",m.optString("text"));
            PersistableBundle b=new PersistableBundle();b.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(b);
            getSystemService(android.content.ClipboardManager.class).setPrimaryClip(clip);notice("کپی شد",false);
        });
        else option(list,"file","ذخیره در دستگاه",()->export(m));
        option(list,"forward","فوروارد",()->forward(m));
        option(list,"trash","حذف پیام",()->{
            boolean both=mine&&allowed(p)&&!p.equals(me);
            AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("حذف پیام؟")
                .setMessage("نسخه‌ای که روی گوشی طرف دیگر باقی بماند ممکن است هنگام بازیابی برگردد.")
                .setNegativeButton("لغو",null).setPositiveButton("فقط برای من",(a,y)->task(()->{client.change(p,mid,"local","");return this::refresh;}));
            if(both)b.setNeutralButton("درخواست حذف برای همه",(a,y)->task(()->{client.change(p,mid,"remove","");return this::refresh;}));
            prompt(b);
        });
    }
    void forward(JSONObject m){
        String source=peer;List<String> keys=new ArrayList<>();keys.add(me);keys.addAll(trusted);keys.addAll(rooms.keySet());
        LinearLayout list=sheet("ارسال به");
        for(String k:keys)if(allowed(k))option(list,k.equals(me)?"saved":rooms.containsKey(k)?"group":"user",name(k),()->{
            task(()->{
                JSONObject msg=obj("text",m.optString("text"),"forward",true,"sticker",m.optBoolean("sticker"));byte[] file=null;
                if(m.optString("kind").equals("file")){
                    msg.put("mime",m.optString("mime")).put("voice",m.optBoolean("voice"));file=client.attachment(source,m.optString("id"));
                }
                client.publish(k,msg,file);return ()->{notice("ارسال شد",false);refresh();};
            });
        });
    }
}
