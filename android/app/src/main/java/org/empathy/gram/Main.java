package org.empathy.gram;
import android.app.*;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.DiffUtil;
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
    final Calls calls=new Calls(this);
    String pairCode;
    void startAlerts(){
        if(!open||!client.prefs.getBoolean("alerts",false))return;
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)return;
        task(()->{String grant=client.call("watch").getString("wake");return ()->{
            if(open&&active&&client.prefs.getBoolean("alerts",false)){
                try{Alerts.enable(this,client.host,grant);}
                catch(RuntimeException e){client.prefs.edit().putBoolean("alerts",false).apply();notice(Lang.t(0),true);}
            }
        };});
    }
    void toggleAlerts(){
        if(client.prefs.getBoolean("alerts",false)){
            Alerts.disable(this);client.prefs.edit().putBoolean("alerts",false).apply();
            task(()->{client.call("unwatch");return this::settings;});return;
        }
        prompt(new AlertDialog.Builder(this).setTitle(Lang.t(1))
            .setMessage(Lang.t(2))
            .setNegativeButton(Lang.t(3),null).setPositiveButton(Lang.t(4),(x,y)->{
                if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0){
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},52);return;
                }
                client.prefs.edit().putBoolean("alerts",true).apply();startAlerts();settings();
            }));
    }
    void devices(){
        task(()->{
            JSONObject account=client.call("devices");JSONArray devices=account.getJSONArray("list");
            return ()->{
                LinearLayout list=sheet(Lang.t(5)+devices.length()+Lang.t(6));
                boolean primary=account.optBoolean("primary");
                if(primary){
                    if(devices.length()<4)option(list,"lock",Lang.t(7),this::confirmLink);
                    option(list,"close",Lang.t(8),()->task(()->{client.call("cancelLink");return ()->notice(Lang.t(9),false);}));
                }
                for(int i=0;i<devices.length();i++){
                    JSONObject d=devices.optJSONObject(i);
                    String label=d.optString("label")+"  •  "+d.optString("id").substring(0,8);
                    if(d.optBoolean("primary"))label+=Lang.t(10);
                    if(d.optBoolean("current"))label+=Lang.t(11);
                    String date=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.US).format(new Date(d.optLong("time")*1000));
                    add(list,text(label+"\n"+date,ink,15),14);
                    if(primary&&!d.optBoolean("primary"))option(list,"trash",Lang.t(12),()->prompt(
                        new AlertDialog.Builder(this).setTitle(Lang.t(13))
                            .setMessage(Lang.t(14))
                            .setNegativeButton(Lang.t(3),null).setPositiveButton(Lang.t(15),(a,b)->task(()->{
                                client.call("revoke","id",d.getString("id"));return this::devices;
                            }))));
                }
            };
        });
    }
    void confirmLink(){
        prompt(new AlertDialog.Builder(this).setTitle(Lang.t(16))
            .setMessage(Lang.t(17))
            .setNegativeButton(Lang.t(3),null).setPositiveButton(Lang.t(18),(a,b)->{
                Intent i=getSystemService(KeyguardManager.class).createConfirmDeviceCredentialIntent("Empathy Gram",Lang.t(7));
                if(i==null)return;confirming=true;startActivityForResult(i,53);
            }));
    }
    void generateLink(){
        task(()->{String code=client.linkCode();return ()->{
            LinearLayout list=sheet(Lang.t(19));
            TextView secret=center(code,ink,18);secret.setTypeface(Typeface.MONOSPACE);secret.setTextDirection(View.TEXT_DIRECTION_LTR);
            secret.setTextIsSelectable(true);add(list,secret,8);
            add(list,center(Lang.t(20),soft,14),4);
            Dialog current=dialog;ui.postDelayed(()->{if(current.isShowing())current.dismiss();},300000);
        };});
    }
    void roomChange(JSONObject group,String action,String who,String value){
        String rid=group.optString("id");long rev=group.optLong("revision");
        dismiss();task(()->{
            client.manage(rid,rev,action,who,value);
            return ()->{last="";if(action.equals("leave")||action.equals("delete"))go("");else refresh();};
        });
    }
    void roomControls(LinearLayout list,JSONObject group){
        boolean owner=me.equals(group.optString("owner"));
        if(Client.admin(group,me)){
            option(list,"compose",Lang.t(21),()->{
                EditText field=input("");field.setText(group.optString("name"));field.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                prompt(new AlertDialog.Builder(this).setTitle(Lang.t(22)).setView(field).setPositiveButton(Lang.t(23),(d,i)->roomChange(group,"rename","",field.getText().toString().trim())).setNegativeButton(Lang.t(3),null));
            });
            option(list,"group",Lang.t(24),()->{
                LinearLayout choices=sheet(Lang.t(25));
                int n=0;
                for(String user:trusted)if(!Client.members(group).contains(user)&&ban(user).isEmpty()){
                    n++;option(choices,"user",name(user)+"  •  "+contactId(user),()->roomChange(group,"add",user,""));
                }
                if(n==0)add(choices,center(Lang.t(26),soft,15),4);
            });
        }
        String label=owner?Lang.t(27):Lang.t(28);
        option(list,"trash",label,()->prompt(new AlertDialog.Builder(this).setTitle(label+Lang.t(29))
            .setMessage(Lang.t(30)).setNegativeButton(Lang.t(3),null)
            .setPositiveButton(Lang.t(31),(d,i)->roomChange(group,owner?"delete":"leave","",""))));
        section(list,Lang.t(32));
    }
    void memberTools(JSONObject group,String who){
        if(who.equals(me))return;
        if(!Client.admin(group,me)||who.equals(group.optString("owner"))){visit(who);return;}
        LinearLayout list=sheet(name(who));option(list,"user",Lang.t(33),()->visit(who));
        boolean admin=Client.admin(group,who),muted=Client.role(group,"muted",who);
        if(me.equals(group.optString("owner")))option(list,"lock",admin?Lang.t(34):Lang.t(35),
            ()->roomChange(group,admin?"demote":"promote",who,""));
        if(!admin){
            if(!group.optBoolean("channel"))option(list,"mic",muted?Lang.t(36):Lang.t(37),
                ()->roomChange(group,muted?"unmute":"mute",who,""));
            option(list,"trash",Lang.t(38),()->prompt(new AlertDialog.Builder(this).setTitle(Lang.t(39)+name(who)+Lang.t(29))
                .setNegativeButton(Lang.t(3),null).setPositiveButton(Lang.t(40),(d,i)->roomChange(group,"remove",who,""))));
        }
    }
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
    final Runnable tick=()->{if(open&&active)refresh();};
    static final long BACKGROUND_LIMIT=300_000L;
    long leftAt=-1;
    boolean resumeOnLaunch;
    final ArrayDeque<Runnable> waiting=new ArrayDeque<>();
    final Runnable timeout=()->{if(!active&&!confirming)expireBackground();};
    void expireBackground(){
        if(open||posting){lock("");resumeOnLaunch=client.prefs.contains("session");}
        else for(String tag:new String[]{"password","linkCode"}){
            EditText field=root==null?null:root.findViewWithTag(tag);
            if(field!=null)field.setText("");
        }
    }
    void saveDraft(){
        if(!open||composer==null||peer.isEmpty()||!edited.isEmpty()||posting)return;
        String p=peer,body=composer.getText().toString();
        worker.execute(()->{try{if(client.db!=null)client.draft(p,body);}catch(Exception ignored){}});
    }
    void showResult(int g,Runnable result){
        if(g!=generation)return;
        if(active)result.run();else waiting.addLast(()->{if(g==generation)result.run();});
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        worker.execute(()->GlassTabView.preload(getApplicationContext()));
        Lang.init(this);client=new Client(this);resumeOnLaunch=client.prefs.contains("session");client.incoming=(p,msg)->{int g=generation;ui.post(()->{if(generation==g)calls.signal(p,msg);});};colors(autoDark());
        login("");
    }
    @Override public void onResume(){
        super.onResume();active=true;ui.removeCallbacks(timeout);
        if(leftAt>=0&&SystemClock.elapsedRealtime()-leftAt>=BACKGROUND_LIMIT&&!confirming)expireBackground();
        leftAt=-1;
        Alerts.visible=open;if(open)Alerts.clear(this);
        while(!waiting.isEmpty())waiting.removeFirst().run();
        if(open&&!polling){ui.removeCallbacks(tick);ui.post(tick);}
    }
    @Override protected void onPostResume(){
        super.onPostResume();
        if(resumeOnLaunch&&!open&&!confirming&&!posting){
            resumeOnLaunch=false;
            if(client.prefs.contains("session"))resumeSession();
        }
    }
    @Override public void onStop(){
        active=false;Alerts.visible=false;ui.removeCallbacks(tick);
        if(!confirming){
            saveDraft();calls.finish(true,"");endVoice(false);endPlayer();
            leftAt=SystemClock.elapsedRealtime();
            if(open&&getSystemService(KeyguardManager.class).isDeviceLocked())expireBackground();
            else ui.postDelayed(timeout,BACKGROUND_LIMIT);
        }
        super.onStop();
    }
    @Override public void onDestroy(){
        waiting.clear();dismiss();
        generation++;client.stopped=true;ui.removeCallbacksAndMessages(null);
        worker.execute(client::close);worker.shutdown();super.onDestroy();
    }
    @Override public void onBackPressed(){
        if(!open){super.onBackPressed();return;}
        if(palette!=null&&palette.getVisibility()==View.VISIBLE){palette.setVisibility(View.GONE);return;}
        if(peer.isEmpty()&&showingSearch){filter="";navigate(nav);return;}
        if(!search.isEmpty()){search="";last="";refresh();return;}
        if(!peer.isEmpty()){go("");return;}
        if(tab!=0||nav!=0||!filter.isEmpty()){tab=0;filter="";home();return;}
        moveTaskToBack(true);
    }
    void lock(String why){
        waiting.clear();dock=null;directory=null;adapter=null;nav=0;myHandle="";resumeOnLaunch=false;calls.finish(false,"");Alerts.visible=false;pairCode=null;generation++;open=false;posting=false;polling=false;password=null;client.stopped=true;
        ui.removeCallbacksAndMessages(null);dismiss();endVoice(false);endPlayer();
        worker.execute(client::close);users.clear();trusted.clear();unread.clear();rooms.clear();latest.clear();shown.clear();pictures.evictAll();feed.clear();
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
        add(body,center(Lang.t(41),soft,15),0);
        EditText h=input(Lang.t(42)),u=input(Lang.t(43)),p=input(Lang.t(44));
        h.setTag("domain");u.setTag("loginUser");p.setTag("password");
        h.setText(client.prefs.getString("host",""));u.setText(client.prefs.getString("me",""));
        for(EditText e:new EditText[]{h,u,p}){e.setTextDirection(View.TEXT_DIRECTION_LTR);e.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);}
        p.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if(client.prefs.contains("session"))add(body,button(Lang.t(45),this::resumeSession),8);
        add(body,h,16);add(body,u,10);add(body,p,10);
        EditText link=input(Lang.t(46));link.setTag("linkCode");link.setVisibility(View.GONE);
        link.setTextDirection(View.TEXT_DIRECTION_LTR);link.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        link.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        TextView more=center(Lang.t(47),accent,14);
        more.setTag("switchPair");action(more,()->{boolean show=link.getVisibility()!=View.VISIBLE;link.setVisibility(show?View.VISIBLE:View.GONE);
            more.setText(show?Lang.t(48):Lang.t(47));link.setText("");});
        add(body,more,6);add(body,link,4);
        TextView sign=button(Lang.t(49),()->{
            if(p.length()==0||u.length()==0||h.length()==0){notice(Lang.t(50),true);return;}
            pairCode=link.getText().toString().trim();link.setText("");
            authenticate(h.getText().toString(),u.getText().toString(),p.getText().toString());p.setText("");
        });
        add(body,sign,18);p.setOnEditorActionListener((v,a,e)->{sign.performClick();return true;});
        add(body,center(Lang.t(51),soft,12),8);
        TextView language=center(Lang.en?"فارسی":"English",accent,16);language.setTag("language");action(language,()->changeLanguage(false));add(body,language,5);
        if(!why.isEmpty()){
            TextView error=center(why,W,15);error.setBackgroundColor(RED);root.addView(error,0,new LinearLayout.LayoutParams(-1,-2));
        }
    }
    void resumeSession(){pairCode=null;authenticate(client.prefs.getString("host",""),client.prefs.getString("me",""),null);}
    void authenticate(String h,String u,String pass){
        if(confirming||posting)return;
        Intent i=getSystemService(KeyguardManager.class).createConfirmDeviceCredentialIntent("Empathy Gram",Lang.t(53));
        if(i==null){notice(Lang.t(54),true);return;}
        host=h;loginUser=u;password=pass;confirming=true;startActivityForResult(i,7);
    }
    @Override public void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);active=true;
        if(code==53){confirming=false;if(result==RESULT_OK&&open)generateLink();else lock("");return;}
        if(code==7){
            String codeValue=pairCode;pairCode=null;
            confirming=false;String secret=password;password=null;
            Uri file=uri;uri=null;
            if(result!=RESULT_OK||host==null||loginUser==null)return;
            notice(Lang.t(55),false);posting=true;
            task(()->{
                client.stopped=false;client.open(host,loginUser,secret,codeValue);
                String account=client.me,owner=client.scope,name=client.nick;boolean admin=client.master;
                String target=file!=null&&owner.equals(fileAccount)?attachPeer:"";
                Media media=null;
                if((!target.isEmpty()&&fileAction==8)||(file!=null&&owner.equals(fileAccount)&&fileAction==10))media=loadFile(file);
                if(!target.isEmpty()&&fileAction==9)try(OutputStream out=getContentResolver().openOutputStream(file)){
                    out.write(client.attachment(target,exportId));
                }
                Media preview=media;
                return ()->{open=true;posting=false;master=admin;me=account;scope=owner;myName=name;
                    peer=target;last="";if(target.isEmpty())home();Alerts.visible=true;Alerts.clear(this);notice(Lang.t(56),false);refresh();startAlerts();
                    if(preview!=null)pending=preview;};
            });return;
        }
        if((code==8||code==9||code==10)&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            if(open)lock("");fileAction=code;uri=data.getData();resumeSession();
        }
    }
    Media pending;
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
        super.onRequestPermissionsResult(request,names,results);
        if(request==51){calls.granted();return;}
        if(request==52&&open){boolean enabled=results.length>0&&results[0]==0;
            client.prefs.edit().putBoolean("alerts",enabled).apply();if(enabled)startAlerts();settings();return;}
        if(request==32&&requestingMic){
            requestingMic=false;
            if(open&&results.length>0&&results[0]==0)voice();else notice(Lang.t(57),true);
        }
    }
    interface Job{Runnable run()throws Exception;}
    void task(Job job){
        int g=generation;
        worker.execute(()->{
            if(g!=generation)return;
            try{
                Runnable result=job.run();ui.post(()->{showResult(g,result);});
            }catch(Exception e){
                String reason=e instanceof Client.Failure?e.getMessage():"network";
                ui.post(()->{
                    if(g!=generation)return;posting=polling=false;
                    if("session".equals(reason))client.prefs.edit().remove("session").apply();
                    if(Arrays.asList("permanent","temporary","session","device").contains(reason))lock(explain(reason));
                    else if(!open){worker.execute(client::close);notice(explain(reason),true);}
                    else{notice(explain(reason),true);schedule();}
                });
            }
        });
    }
    String explain(String code){
        switch(code){
            case "permanent":return Lang.t(58);
            case "temporary":return Lang.t(59);
            case "invalid_handle":return Lang.t(60);
            case "taken":return Lang.t(61);
            case "auth":return Lang.t(62);
            case "session":return Lang.t(63);
            case "pair":return Lang.t(64);
            case "capacity":return Lang.t(65);
            case "stale":return Lang.t(66);
            case "device":return Lang.t(67);
            case "storySize":return Lang.t(68);
            case "partial":return Lang.t(69);
            case "size":return Lang.t(70);
            case "full":case "quota":return Lang.t(71);
            case "domain":return Lang.t(72);
            case "slow":return Lang.t(73);
            case "duration":return Lang.t(74);
            case "key":return Lang.t(75);
            case "network":return Lang.t(76);
            case "unavailable":return Lang.t(77);
            case "gone":return Lang.t(78);
            case "keychange":return Lang.t(79);
            default:return Lang.t(80);
        }
    }

    void schedule(){ui.removeCallbacks(tick);if(open&&active)ui.postDelayed(tick,calls.busy()?1200:4000);}
    void go(String target){
        if(!open)return;
        if(composer!=null&&!peer.isEmpty()&&edited.isEmpty()&&!posting){
            String p=peer,value=composer.getText().toString();task(()->{client.draft(p,value);return ()->{};});
        }
        dismiss();endPlayer();endVoice(false);hideKeys();
        composer=null;palette=null;quote=edited=replyId=search=filter=last="";limit=60;peer=target;
        if(peer.isEmpty())home();else {nav=0;if(peer.equals("bot"))admin();else showChat("");}
        refresh();
    }
    void refresh(){
        if(!open||!active)return;
        if(polling){ui.removeCallbacks(tick);ui.postDelayed(tick,500);return;}
        polling=true;String target=peer,q=search;int take=limit;
        task(()->{
            String status=client.sync(),currentNick=client.nick,currentHandle=client.handle;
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
            List<JSONObject> highlights=target.isEmpty()?client.stories.feed():new ArrayList<>();
            String signature=highlights.toString()+target+q+people+groups+counts+pins+recents+list.toString();
            return ()->{
                polling=false;
                if(!target.equals(peer)||!q.equals(search)){refresh();return;}
                myName=currentNick;myHandle=currentHandle;
                boolean changed=Client.room(target)&&!String.valueOf(rooms.get(target)).equals(String.valueOf(groups.get(target)));
                users=people;rooms=groups;unread=counts;trusted=pins;
                if(Client.room(target)&&!groups.containsKey(target)){go("");return;}
                if(!chat)latest=recents;
                if(target.isEmpty())feed=highlights;
                if(!signature.equals(last)){
                    boolean first=last.isEmpty();last=signature;
                    if(target.isEmpty()){
                        if(nav<=2){if(directory==null)home();else fillHome();}
                    }else if(target.equals("bot"))admin();
                    else{
                        boolean redraw=first||changed||composer==null||!allowed(target);
                        boolean messagesChanged=redraw||!shown.toString().equals(list.toString());
                        shown=list;
                        if(redraw)showChat(draft);
                        if(messagesChanged)paintMessages(first);
                    }
                }
                if(!status.isEmpty())notice(status,false);
                if(pending!=null&&target.isEmpty()&&fileAction==10){Media file=pending;pending=null;storyComposer(file);}
                if(pending!=null&&chat){
                    Media file=pending;pending=null;
                    quote=fileQuote;replyId=fileReply;showQuote();
                    prompt(new AlertDialog.Builder(this).setTitle(Lang.t(81)+name(peer)+Lang.t(29))
                        .setMessage(file.title+"  •  "+bytes(file.data.length)).setNegativeButton(Lang.t(3),null)
                        .setPositiveButton(Lang.t(82),(a,b)->sendMedia(file)));
                }
                schedule();
            };
        });
    }
    String myHandle="";
    String tag(String key){
        String h=key.equals(me)?myHandle:users.containsKey(key)?users.get(key).optString("handle"):"";
        return h.isEmpty()?"":"@"+h;
    }
    String isolated(String id){return "\u2066"+id+"\u2069";}
    String contactId(String key){return tag(key).isEmpty()?key:isolated(tag(key));}
    boolean matches(String k,String query){
        String term=query.trim().toLowerCase(Locale.ROOT);
        if(term.startsWith("@"))return !k.equals(me)&&users.containsKey(k)&&tag(k).toLowerCase(Locale.ROOT).startsWith(term);
        return (name(k)+" "+k+" "+tag(k)+" "+preview(latest.get(k))).toLowerCase(Locale.ROOT).contains(term);
    }
    void copyHandle(String id){
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("ID",id));notice(Lang.t(83),false);
    }
    void editHandle(){
        EditText field=input("@username");field.setTextDirection(View.TEXT_DIRECTION_LTR);field.setText(tag(me));field.setSelection(field.length());
        field.setTag("handleField");
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle(Lang.t(84))
            .setMessage(Lang.t(85))
            .setView(field).setPositiveButton(Lang.t(23),null).setNegativeButton(Lang.t(3),null).create();
        dismiss();dialog=dlg;dlg.show();focus(field);
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=field.getText().toString().trim();
            if(!value.isEmpty()&&!value.matches("@?[a-zA-Z][a-zA-Z0-9_]{3,31}")){field.setError(explain("invalid_handle"));return;}
            v.setEnabled(false);
            task(()->{
                try{
                    String saved=client.call("handle","handle",value).getString("handle");client.handle=saved;
                    return ()->{myHandle=saved;if(dlg.isShowing()){dlg.dismiss();if(nav==3)profilePage();else settings();}
                        notice(Lang.t(86),false);refresh();};
                }catch(Exception e){
                    String why=e instanceof Client.Failure?e.getMessage():"network";
                    if(Arrays.asList("session","temporary","permanent").contains(why))throw e;
                    return ()->{if(dlg.isShowing()){v.setEnabled(true);field.setError(explain(why));}};
                }
            });
        });
    }
    String name(String k){
        if(k.equals(me))return Lang.t(87);
        if(k.equals("bot"))return Lang.t(88);
        JSONObject item=users.get(k);if(item!=null)return item.optString("nick",k);
        item=rooms.get(k);return item==null?k:item.optString("name");
    }
    String face(String k){return k.equals(me)?"saved":rooms.containsKey(k)?rooms.get(k).optBoolean("channel")?"channel":"group":k;}
    String ban(String k){JSONObject item=users.get(k);return item==null?"":item.optString("ban");}
    boolean allowed(String p){
        if(me.equals(p))return true;
        if(rooms.containsKey(p)){
            JSONObject r=rooms.get(p);if(!Client.permitted(r,me))return false;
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
            return mime.startsWith("image/")?mime.contains("gif")?"GIF":Lang.t(89):mime.startsWith("video/")?Lang.t(90):m.optBoolean("voice")?Lang.t(91):m.optString("text",Lang.t(92));
        }
        return m.optString("text");
    }
    int nav,navTheme;
    MainTabsLayout dock;
    RecyclerView directory;
    DialogRows adapter;
    EditText lookup;
    int dockPage;
    boolean showingSearch;
    void navigate(int i){
        hideKeys();dismiss();filter="";
        if(i==0){tab=0;home();}
        else if(i==1||i==2)directoryPage(i);
        else if(i==3)profilePage();
        else settings();
    }
    void bottom(){
        int theme=paper+(Lang.en?10:0);
        if(dock!=null&&dock.getParent() instanceof ViewGroup)((ViewGroup)dock.getParent()).removeView(dock);
        boolean fresh=dock==null||navTheme!=theme;
        if(fresh){
            navTheme=theme;dock=new MainTabsLayout(this,accent);dock.setMaxWidth(d(328));
            dock.setLayoutDirection(direction());dock.setTag("mainTabs");
            GradientDrawable glass=shape((paper&0xffffff)|0xf3000000,40);
            glass.setStroke(1,night?0x4464829c:0x20000000);dock.setBackground(glass);dock.setElevation(d(6));
            String[] labels={Lang.t(93),Lang.t(94),Lang.t(95),Lang.t(96),Lang.t(97)};
            int[] res={R.raw.tab_chats,R.raw.tab_contacts,R.raw.tab_calls,0,R.raw.tab_settings};
            for(int i=0;i<res.length;i++){
                GlassTabView item=new GlassTabView(this,labels[i],res[i]);int index=i;
                item.setOnClickListener(v->{if(nav==index&&directory!=null)directory.smoothScrollToPosition(0);else navigate(index);});
                dock.addView(item);
            }
        }
        View fade=new View(this);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{paper&0xffffff,(paper&0xffffff)|0xb8000000,paper}));
        place(stage,fade,-1,d(90),Gravity.BOTTOM,0);
        place(stage,dock,-1,d(60),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL,12);
        dock.setTabSelected(dock.getChildAt(nav),!fresh&&nav!=dockPage);dockPage=nav;
    }
    void home(){directoryPage(0);}
    void directoryPage(int index){
        nav=index;showingSearch=false;lookup=null;
        page(index==0?"Empathy Gram":index==1?Lang.t(94):Lang.t(95),"","menu",this::menu,null);
        title.setGravity(Gravity.CENTER);
        head.addView(icon("search",Lang.t(98),accent,this::inlineSearch));
        if(nav==0){
            LinearLayout tabs=box(true);tabs.setBackgroundColor(paper);pad(tabs,5,0);
            String[] labels={Lang.t(99),Lang.t(100),Lang.t(101),Lang.t(102),Lang.t(103)};
            for(int i=0;i<labels.length;i++){
                int pos=i;LinearLayout item=box(false);
                TextView t=bold(labels[i],tab==i?accent:soft,14);t.setGravity(Gravity.CENTER);single(t);
                item.addView(t,-1,d(36));View mark=new View(this);mark.setBackground(shape(i==tab?accent:Color.TRANSPARENT,3));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(d(32),d(3));lp.gravity=Gravity.CENTER_HORIZONTAL;item.addView(mark,lp);
                action(item,()->{tab=pos;filter="";home();});fill(tabs,item);
            }
            root.addView(tabs,1,new LinearLayout.LayoutParams(-1,-2));
        }
        directory=new RecyclerView(this);directory.setLayoutManager(new LinearLayoutManager(this));
        directory.setClipToPadding(false);directory.setPadding(0,0,0,d(nav==0?152:98));directory.setItemViewCacheSize(12);
        adapter=new DialogRows();directory.setAdapter(adapter);stage.addView(directory,-1,-1);
        if(nav==0){
            ImageView fab=icon("compose",Lang.t(104),W,this::compose);
            fab.setBackground(gradient(0xff43b5fb,0xff1789ef,32));fab.setElevation(d(5));pad(fab,15,15);
            FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(d(56),d(56),Gravity.END|Gravity.BOTTOM);
            pos.bottomMargin=d(88);pos.setMarginEnd(d(16));stage.addView(fab,pos);
            directory.addOnScrollListener(new RecyclerView.OnScrollListener(){
                boolean hidden;
                @Override public void onScrolled(RecyclerView v,int x,int y){
                    if(Math.abs(y)<d(1))return;
                    boolean hide=y>0&&v.canScrollVertically(1);
                    if(hide==hidden)return;hidden=hide;fab.setEnabled(!hide);
                    fab.animate().translationY(hide?d(154):0).alpha(hide?0:1).setDuration(210)
                       .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
                }
            });
        }else inlineSearch(false);
        fillHome();bottom();
    }
    void inlineSearch(){inlineSearch(true);}
    void inlineSearch(boolean focusIt){
        if(lookup==null){
            lookup=input(Lang.t(105));lookup.setTag("lookup");lookup.setTextSize(16);pad(lookup,18,6);
            lookup.setBackground(shape(bg,24));lookup.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,d(42));lp.setMargins(d(14),d(4),d(14),d(8));
            root.addView(lookup,root.indexOfChild(stage),lp);
            Runnable apply=()->{if(lookup!=null&&peer.isEmpty()&&nav<=2){filter=lookup.getText().toString().trim();fillHome();directory.scrollToPosition(0);}};
            watch(lookup,q->{ui.removeCallbacks(apply);ui.postDelayed(apply,90);});
            lookup.setOnEditorActionListener((v,a,e)->{apply.run();hideKeys();return true;});
        }
        if(focusIt){showingSearch=true;focus(lookup);}
    }
    void fillHome(){
        if(!peer.isEmpty()||nav>2||adapter==null)return;
        List<String> keys=new ArrayList<>(users.keySet());
        if(nav==0){
            keys.addAll(rooms.keySet());keys.add(me);
            keys.sort((a,b)->{
                int cmp=Boolean.compare(flag("pin",b),flag("pin",a));if(cmp!=0)return cmp;
                return Long.compare(latest.containsKey(b)?latest.get(b).optLong("at"):0,latest.containsKey(a)?latest.get(a).optLong("at"):0);
            });
        }
        List<String> next=new ArrayList<>();
        if(nav==0&&tab==0&&filter.isEmpty()){next.add("#stories");if(master)next.add("bot");}
        for(String k:keys){
            boolean room=rooms.containsKey(k),channel=room&&rooms.get(k).optBoolean("channel");
            if(nav==0&&filter.isEmpty()&&(flag("arch",k)!=(tab==4)||tab==1&&room||tab==2&&(!room||channel)||tab==3&&!channel))continue;
            if(nav==2&&(!trusted.contains(k)||!ban(k).isEmpty()))continue;
            if(matches(k,filter))next.add(k);
        }
        if(next.isEmpty())next.add("#empty");
        adapter.submit(next);
    }
    final class Holder extends RecyclerView.ViewHolder {
        final LinearLayout box;
        Holder(LinearLayout view){super(view);box=view;view.setLayoutParams(new RecyclerView.LayoutParams(-1,-2));}
    }
    final class DialogRows extends RecyclerView.Adapter<Holder>{
        List<String> keys=Collections.emptyList(),versions=Collections.emptyList();
        public int getItemCount(){return keys.size();}
        public Holder onCreateViewHolder(ViewGroup parent,int type){return new Holder(box(false));}
        public void onBindViewHolder(Holder h,int position){
            String key=keys.get(position);LinearLayout list=h.box;list.removeAllViews();
            if(key.equals("#stories"))storyStrip(list);
            else if(key.equals("#empty")){
                add(list,center(Lang.t(106),soft,16),42);
                if(nav==0&&filter.isEmpty()&&(tab==2||tab==3))option(list,tab==2?"group":"channel",tab==2?Lang.t(107):Lang.t(108),()->newRoom(tab==3));
            }else contact(list,key,false);
        }
        void submit(List<String> next){
            List<String> before=keys,old=versions,now=new ArrayList<>();
            for(String k:next)now.add(k.equals("#stories")?feed.toString()+myName+users:
                k+users.get(k)+rooms.get(k)+latest.get(k)+unread.get(k)+flag("pin",k)+trusted.contains(k)+filter.isEmpty());
            DiffUtil.DiffResult diff=DiffUtil.calculateDiff(new DiffUtil.Callback(){
                public int getOldListSize(){return before.size();}
                public int getNewListSize(){return next.size();}
                public boolean areItemsTheSame(int i,int j){return before.get(i).equals(next.get(j));}
                public boolean areContentsTheSame(int i,int j){return old.get(i).equals(now.get(j));}
            });
            keys=next;versions=now;diff.dispatchUpdatesTo(this);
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
        String second=admin?k:k.equals("bot")?Lang.t(109):lastMessage!=null?
            (me.equals(lastMessage.optString("from"))&&!k.equals(me)?Lang.t(110):"")+preview(lastMessage):
            k.equals(me)?Lang.t(111):rooms.containsKey(k)?Client.members(rooms.get(k)).size()+Lang.t(112):
            users.get(k).optString("pub").isEmpty()?Lang.t(113):trusted.contains(k)?Lang.t(114):Lang.t(79);
        if(!admin&&lastMessage!=null&&!client.prefs.getBoolean(scope+"/previews",true))second=Lang.t(115);
        if(!k.equals(me)&&!tag(k).isEmpty()&&(admin||lastMessage==null||!filter.isEmpty()||nav==1||nav==2))second=tag(k)+(admin?"  •  "+k:"");
        TextView preview=text(second,k.equals("bot")?accent:soft,14);single(preview);add(lines,preview,5);
        LinearLayout tail=box(false);tail.setGravity(Gravity.CENTER);
        if(lastMessage!=null&&!admin)tail.addView(text(time(lastMessage.optLong("at")),soft,12));
        int count=unread.getOrDefault(k,0);
        if(count>0&&!admin){
            TextView badge=center(String.valueOf(count),W,13);badge.setBackground(shape(0xff3fa5e5,14));pad(badge,7,2);
            badge.setMinWidth(d(22));tail.addView(badge);
        }else if(flag("pin",k)&&!admin){ImageView pin=icon("pin",Lang.t(116),soft,null);pad(pin,1,1);tail.addView(pin,d(18),d(18));}
        if(nav==2&&!admin){
            tail.removeAllViews();LinearLayout buttons=box(true);
            buttons.addView(icon("phone",Lang.t(117),accent,()->calls.begin(k,false)));
            buttons.addView(icon("video",Lang.t(118),accent,()->calls.begin(k,true)));row.addView(buttons);
        }else row.addView(tail);
        action(row,()->{if(admin)manage(k,display);else visit(k);});
        if(!admin&&!k.equals("bot"))row.setOnLongClickListener(v->{
            LinearLayout list=sheet(display);
            option(list,"pin",flag("pin",k)?Lang.t(119):Lang.t(120),()->toggle("pin",k));
            option(list,"archive",flag("arch",k)?Lang.t(121):Lang.t(103),()->toggle("arch",k));
            return true;
        });
        parent.addView(row,-1,-2);View divider=new View(this);divider.setBackgroundColor(line);
        LinearLayout.LayoutParams dp=new LinearLayout.LayoutParams(-1,1);dp.setMarginStart(d(80));parent.addView(divider,dp);
    }
    void visit(String k){
        if(users.containsKey(k)&&!trusted.contains(k)){
            if(users.get(k).optString("pub").isEmpty()){notice(Lang.t(122),true);return;}
            notice(explain("keychange"),true);return;
        }
        go(k);
    }
    void searchBox(boolean chat){
        EditText term=input(chat?Lang.t(123):Lang.t(124));term.setText(chat?search:filter);
        prompt(new AlertDialog.Builder(this).setTitle(Lang.t(125)).setView(term).setNegativeButton(Lang.t(126),null)
        .setPositiveButton(Lang.t(125),(a,b)->{
            if(chat){search=term.getText().toString().trim();last="";refresh();}
            else{filter=term.getText().toString().trim();tab=0;home();}
        }));focus(term);
    }
    boolean autoDark(){
        return client.prefs.getBoolean("autoDark",false)?
            (getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES:
            client.prefs.getBoolean("dark",false);
    }
    void theme(int mode){
        client.prefs.edit().putBoolean("autoDark",mode==2).putBoolean("dark",mode==1).apply();
        colors(autoDark());settings();
    }
    void section(LinearLayout list,String label){
        TextView t=bold(label,accent,14);pad(t,14,9);add(list,t,7);
    }
    void preference(LinearLayout list,String label,String key,boolean initial){
        LinearLayout row=box(true);pad(row,14,0);fill(row,text(label,ink,15));
        TelegramSwitch sw=new TelegramSwitch(this);sw.setColors(soft,accent,W,W);
        sw.setChecked(client.prefs.getBoolean(key,initial),false);sw.setContentDescription(label);
        sw.setOnCheckedChangeListener((v,on)->client.prefs.edit().putBoolean(key,on).apply());
        row.addView(sw,d(42),d(40));action(row,()->sw.setChecked(!sw.isChecked(),true));list.addView(row,-1,d(52));
    }
    void changeLanguage(boolean signedIn){
        Lang.change(this);dock=null;
        if(signedIn){settings();if(client.prefs.getBoolean("alerts",false)){Alerts.disable(this);startAlerts();}return;}
        String[] tags={"domain","loginUser","password","linkCode"};String[] values=new String[4];
        for(int i=0;i<4;i++)values[i]=((EditText)root.findViewWithTag(tags[i])).getText().toString();
        boolean link=root.findViewWithTag("linkCode").getVisibility()==View.VISIBLE;
        login("");
        if(link)root.findViewWithTag("switchPair").performClick();
        for(int i=0;i<4;i++)((EditText)root.findViewWithTag(tags[i])).setText(values[i]);
    }
    LinearLayout panelPage(int pageId,String name){
        nav=pageId;directory=null;adapter=null;lookup=null;showingSearch=false;
        dismiss();page(name,"","back",this::home,null);
        stage.setBackgroundColor(bg);
        ScrollView view=new ScrollView(this);view.setClipToPadding(false);view.setPadding(d(12),d(12),d(12),d(102));
        LinearLayout list=box(false);list.setGravity(Gravity.TOP);list.setBackground(shape(paper,22));pad(list,6,10);
        view.addView(list,-1,-2);stage.addView(view,-1,-1);bottom();return list;
    }
    void profilePage(){
        LinearLayout list=panelPage(3,Lang.t(96));
        LinearLayout hero=box(false);hero.setGravity(Gravity.CENTER);pad(hero,10,14);
        hero.addView(avatar(me,myName,92),d(92),d(92));
        TextView nick=bold(myName,ink,24);nick.setGravity(Gravity.CENTER);add(hero,nick,10);
        TextView label=center(myHandle.isEmpty()?Lang.t(127):tag(me),accent,16);
        action(label,this::editHandle);hero.addView(label,-1,-2);TextView hostname=center(client.host,soft,14);pad(hostname,8,2);hero.addView(hostname,-1,-2);list.addView(hero,-1,-2);
        if(!myHandle.isEmpty())option(list,"copy",Lang.t(128),()->copyHandle(tag(me)));
        option(list,"user",Lang.t(129),this::editHandle);
        option(list,"photo",Lang.t(130),this::storyMenu);
        option(list,"saved",Lang.t(87),()->go(me));
        if(master)option(list,"bot",Lang.t(88),()->go("bot"));
        option(list,"lock",Lang.t(131),this::devices);
        option(list,"settings",Lang.t(97),this::settings);
    }
    void settings(){
        LinearLayout list=panelPage(4,Lang.t(97));
        option(list,"language",Lang.t(132),()->changeLanguage(true));
        LinearLayout profile=box(true);profile.addView(avatar(me,myName,56),d(56),d(56));
        LinearLayout labels=box(false);pad(labels,12,4);labels.addView(bold(myName,ink,18));labels.addView(text(client.host,soft,14));fill(profile,labels);add(list,profile,3);
        option(list,"user",myHandle.isEmpty()?Lang.t(127):Lang.t(133)+isolated(tag(me)),this::editHandle);
        option(list,"user",Lang.t(134),()->{
            EditText field=input(Lang.t(135));field.setText(myName);field.setSelection(field.length());
            prompt(new AlertDialog.Builder(this).setTitle(Lang.t(136)).setView(field)
                .setNegativeButton(Lang.t(3),null).setPositiveButton(Lang.t(23),(d,w)->{
                    String nick=field.getText().toString().trim();
                    if(nick.isEmpty()||nick.codePointCount(0,nick.length())>36){notice(Lang.t(137),true);return;}
                    task(()->{String saved=client.call("profile","nick",nick).getString("nick");client.nick=saved;
                        return ()->{myName=saved;notice(Lang.t(138),false);settings();};});
                }));
        });
        section(list,Lang.t(139));
        LinearLayout mode=box(true);int choice=client.prefs.getBoolean("autoDark",false)?2:night?1:0;
        String[] names={Lang.t(140),Lang.t(141),Lang.t(142)};
        for(int i=0;i<3;i++){int index=i;TextView v=center(names[i],i==choice?W:soft,15);
            v.setBackground(shape(i==choice?accent:bg,16));action(v,()->{dismiss();theme(index);});fill(mode,v);}
        add(list,mode,2);
        int size=client.prefs.getInt("font",17);
        TextView sample=text(Lang.t(143)+size,ink,size);pad(sample,14,4);add(list,sample,10);
        SeekBar scale=new SeekBar(this);scale.setMax(12);scale.setProgress(size-13);add(list,scale,6);
        scale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int i,boolean user){sample.setTextSize(i+13);sample.setText(Lang.t(143)+(i+13));client.prefs.edit().putInt("font",i+13).apply();}
            public void onStartTrackingTouch(SeekBar b){} public void onStopTrackingTouch(SeekBar b){}
        });
        preference(list,Lang.t(144),"pattern",true);
        preference(list,Lang.t(145),scope+"/previews",true);
        section(list,Lang.t(146));
        option(list,"lock",Lang.t(131),this::devices);
        option(list,"bell",client.prefs.getBoolean("alerts",false)?Lang.t(147):Lang.t(148),this::toggleAlerts);
        section(list,Lang.t(149));
        preference(list,Lang.t(150),scope+"/receipts",true);
        preference(list,Lang.t(151),scope+"/storyReceipts",true);
        option(list,"lock",Lang.t(152),()->lock(""));
        option(list,"logout",Lang.t(153),this::signOut);
    }
    void signOut(){
        Alerts.disable(this);client.prefs.edit().putBoolean("alerts",false).apply();
        task(()->{client.call("logout");client.prefs.edit().remove("session").commit();return ()->lock("");});
    }
    void menu(){
        dismiss();hideKeys();
        Dialog drawer=dialog=new Dialog(this,android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        Window win=drawer.getWindow();
        win.setBackgroundDrawable(new ColorDrawable(paper));win.setGravity(Lang.en?Gravity.LEFT:Gravity.RIGHT);win.setDimAmount(.5f);
        ScrollView viewport=new ScrollView(this);LinearLayout list=box(false);viewport.addView(list,-1,-2);
        LinearLayout profile=box(false);profile.setBackground(gradient(bar,night?0xff243f59:0xff528fbc,0));pad(profile,18,24);
        LinearLayout icons=box(true);icons.addView(avatar(me,myName,64),d(64),d(64));fill(icons,new View(this));
        icons.addView(icon("theme",Lang.t(154),W,()->{
            client.prefs.edit().putBoolean("dark",!night).putBoolean("autoDark",false).apply();
            dismiss();colors(!night);home();
        }));profile.addView(icons,-1,-2);add(profile,bold(myName,W,19),16);
        TextView who=text(contactId(me),0xffe4f2ff,13);who.setTextDirection(View.TEXT_DIRECTION_LTR);who.setTextIsSelectable(true);
        add(profile,who,4);add(profile,text(client.host,0xffd5ecff,13),4);list.addView(profile,-1,-2);
        option(list,"photo",Lang.t(130),this::storyMenu);
        option(list,"group",Lang.t(155),()->newRoom(false));option(list,"channel",Lang.t(156),()->newRoom(true));
        option(list,"user",Lang.t(94),this::compose);
        option(list,"saved",Lang.t(87),()->go(me));
        option(list,"archive",Lang.t(103),()->{tab=4;home();});
        if(master)option(list,"bot",Lang.t(88),()->go("bot"));
        option(list,"settings",Lang.t(97),this::settings);
        option(list,"lock",Lang.t(157),()->lock(""));
        option(list,"logout",Lang.t(153),this::signOut);
        drawer.setContentView(viewport);drawer.show();
        win.setLayout(Math.min(d(330),(int)(getResources().getDisplayMetrics().widthPixels*.86)),-1);
        viewport.setTranslationX(d(Lang.en?-120:120));viewport.animate().translationX(0).setDuration(210);
    }
    List<JSONObject> feed=new ArrayList<>();
    final int[][] gradients={{0xff006d85,0xff38aa91},{0xff5d48ab,0xffcf6591},{0xffaf3945,0xffef9953},{0xff1d283c,0xff406785}};
    void storyStrip(LinearLayout rows){
        HorizontalScrollView rail=new HorizontalScrollView(this);rail.setHorizontalScrollBarEnabled(false);
        rail.setLayoutDirection(direction());
        LinearLayout items=box(true);pad(items,5,7);rail.addView(items,-2,-2);
        LinkedHashSet<String> people=new LinkedHashSet<>();people.add(me);
        for(JSONObject m:feed)people.add(m.optString("from"));
        for(String k:people){
            List<JSONObject> posts=new ArrayList<>();boolean unseen=false;
            for(JSONObject m:feed)if(k.equals(m.optString("from"))){
                posts.add(0,m);unseen|=!m.optBoolean("viewed");
            }
            boolean self=k.equals(me);String label=self?Lang.t(130):name(k);
            LinearLayout tile=box(false);tile.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout rim=new FrameLayout(this);
            rim.setBackground(posts.isEmpty()?shape(bg,32):unseen||self?gradient(0xff32cfa8,0xff4489f5,32):shape(soft,32));
            FrameLayout inner=new FrameLayout(this);inner.setBackground(shape(paper,32));place(rim,inner,-1,-1,Gravity.CENTER,2);
            place(inner,avatar(k,self?myName:label,50),-1,-1,Gravity.CENTER,2);
            if(self){
                TextView plus=center("+",W,17);pad(plus,0,0);plus.setBackground(shape(accent,12));
                place(rim,plus,d(20),d(20),Gravity.BOTTOM|Gravity.RIGHT,0);
            }
            tile.addView(rim,d(58),d(58));TextView t=center(label,ink,12);single(t);pad(t,2,2);
            tile.addView(t,-1,-2);action(tile,()->{if(self)storyMenu();else storyViewer(posts,0);});items.addView(tile,d(79),-2);
        }
        if(people.size()==1&&feed.isEmpty()){
            TextView start=text(Lang.t(158),soft,13);
            pad(start,8,2);action(start,this::storyMenu);items.addView(start,-2,-2);
        }
        rows.addView(rail,-1,-2);
        View divider=new View(this);divider.setBackgroundColor(line);rows.addView(divider,-1,d(1));
    }
    void storyMenu(){
        LinearLayout list=sheet(Lang.t(130));List<JSONObject> own=new ArrayList<>();
        for(JSONObject m:feed)if(me.equals(m.optString("from")))own.add(0,m);
        if(!own.isEmpty())option(list,"play",Lang.t(159),()->storyViewer(own,0));
        option(list,"compose",Lang.t(160),()->storyComposer(null));
        option(list,"photo",Lang.t(161),()->{
            fileAccount=scope;attachPeer="";
            Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
            picker.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","video/*"});startActivityForResult(picker,10);
        });
    }
    void storyComposer(Media media){
        if(media!=null&&(!Stories.mediaType(media.mime)||media.data.length>Stories.MAX_BYTES||media.data.length==0)){
            notice(explain("storySize"),true);return;
        }
        LinearLayout list=sheet(Lang.t(162));
        EditText caption=input(media==null?Lang.t(163):Lang.t(164));caption.setSingleLine(false);
        caption.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        caption.setMaxLines(5);caption.setTextColor(W);caption.setTextSize(20);caption.setHintTextColor(0xccffffff);
        caption.setGravity(Gravity.CENTER);caption.setMinHeight(d(140));caption.setBackground(gradient(gradients[0][0],gradients[0][1],18));
        caption.setFilters(new InputFilter[]{new InputFilter.LengthFilter(700)});add(list,caption,4);
        int[] style={0};
        if(media==null){
            LinearLayout palette=box(true);palette.setGravity(Gravity.CENTER);
            for(int i=0;i<gradients.length;i++){
                int index=i;View dot=new View(this);dot.setBackground(gradient(gradients[i][0],gradients[i][1],22));
                action(dot,()->{style[0]=index;caption.setBackground(gradient(gradients[index][0],gradients[index][1],18));});
                dot.setContentDescription(Lang.t(165)+(i+1));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(d(38),d(38));
                lp.setMargins(d(7),0,d(7),0);palette.addView(dot,lp);
            }
            add(list,palette,12);
        }else add(list,center(media.title+"  •  "+bytes(media.data.length),ink,14),4);
        add(list,center(Lang.t(166),soft,13),4);
        section(list,Lang.t(167));
        Set<String> selected=new LinkedHashSet<>();
        TextView send=button(Lang.t(168),()->{
            String value=caption.getText().toString().trim();
            if(value.isEmpty()&&media==null){caption.setError(Lang.t(169));return;}
            if(selected.isEmpty()||selected.size()>69||posting)return;
            List<String> to=new ArrayList<>(selected);dismiss();posting=true;notice(Lang.t(170),false);
            task(()->{client.stories.post(to,value,media==null?"":media.mime,media==null?null:media.data,style[0]);
                return ()->{posting=false;refresh();notice(Lang.t(171)+to.size()+Lang.t(172),false);};});
        });
        send.setEnabled(false);send.setAlpha(.5f);add(list,send,2);int n=0;
        for(String k:users.keySet())if(trusted.contains(k)&&ban(k).isEmpty()){
            n++;CheckBox c=new CheckBox(this);c.setText(name(k)+"  •  "+contactId(k));c.setTextColor(ink);
            c.setButtonTintList(android.content.res.ColorStateList.valueOf(accent));
            c.setOnCheckedChangeListener((v,on)->{
                if(on&&selected.size()>=69){v.setChecked(false);return;}
                if(on)selected.add(k);else selected.remove(k);
                send.setEnabled(!selected.isEmpty());send.setAlpha(selected.isEmpty()?.5f:1f);
                send.setText(selected.isEmpty()?Lang.t(168):Lang.t(173)+selected.size()+Lang.t(174));
            });list.addView(c,-1,d(54));
        }
        if(n==0)add(list,center(Lang.t(175),RED,14),8);
    }
    void storyViewer(List<JSONObject> items,int index){
        dismiss();
        if(index<0||index>=items.size())return;
        JSONObject story=items.get(index);
        String who=story.optString("from"),id=story.optString("id"),caption=story.optString("text");
        long remaining=story.optLong("at")+Stories.DAY-System.currentTimeMillis();
        if(remaining<=0){notice(Lang.t(176),false);refresh();return;}
        boolean own=me.equals(who),file="file".equals(story.optString("kind")),video=story.optString("mime").startsWith("video/");
        Dialog dlg=dialog=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout screen=box(false);int[] colors=gradients[Math.floorMod(story.optInt("style"),gradients.length)];
        screen.setBackground(gradient(colors[0],colors[1],0));pad(screen,10,14);
        LinearLayout progress=box(true);
        for(int i=0;i<items.size();i++){
            View v=new View(this);v.setBackground(shape(i<=index?W:0x55ffffff,2));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(3),1);lp.setMargins(d(1),0,d(1),0);progress.addView(v,lp);
        }
        screen.addView(progress,-1,d(4));
        LinearLayout title=box(true);title.addView(avatar(who,own?myName:name(who),40),d(40),d(40));
        TextView author=bold((own?myName:name(who))+"  •  "+time(story.optLong("at")),W,16);pad(author,12,4);single(author);fill(title,author);
        title.addView(icon("close",Lang.t(126),W,this::dismiss));add(screen,title,10);
        FrameLayout surface=new FrameLayout(this);tall(screen,surface);
        if(file){
            ImageView media=new ImageView(this);media.setScaleType(ImageView.ScaleType.FIT_CENTER);surface.addView(media,-1,-1);
            if(video){
                ImageView start=icon("play",Lang.t(177),W,()->task(()->{
                    byte[] data=client.attachment("s:"+who,id);
                    return ()->{if(dlg.isShowing())play(data,true,caption);};
                }));start.setBackground(shape(0x60000000,40));place(surface,start,d(72),d(72),Gravity.CENTER,2);
            }else task(()->{
                byte[] data=client.attachment("s:"+who,id);
                try{Drawable image=decode(data,2048);return ()->{if(dlg.isShowing())media.setImageDrawable(image);};}
                catch(Exception e){return ()->{if(dlg.isShowing())media.setImageDrawable(symbol("photo",W));};}
            });
        }
        if(!caption.isEmpty()){
            ScrollView sc=new ScrollView(this);sc.setFillViewport(true);
            TextView label=center(caption,W,file?17:25);label.setTextIsSelectable(false);
            sc.addView(label,-1,-2);
            if(file)screen.addView(sc,-1,d(95));else surface.addView(sc,-1,-1);
        }
        LinearLayout actions=box(true);
        actions.addView(icon("back",Lang.t(178),W,()->storyViewer(items,index-1)));
        if(own){
            JSONObject views=story.optJSONObject("views");
            TextView seen=center(Lang.t(179)+(views==null?0:views.length()),W,15);
            action(seen,()->{LinearLayout people=sheet(Lang.t(180));
                if(views==null||views.length()==0)add(people,center(Lang.t(181),soft,15),6);
                else{Iterator<String> it=views.keys();while(it.hasNext()){String k=it.next();option(people,"user",name(k),()->visit(k));}}
            });fill(actions,seen);
            actions.addView(icon("trash",Lang.t(182),W,()->prompt(new AlertDialog.Builder(this).setTitle(Lang.t(183))
                .setNegativeButton(Lang.t(3),null).setPositiveButton(Lang.t(40),(v,i)->task(()->{
                    client.stories.remove(id);return ()->{refresh();notice(Lang.t(184),false);};
                })))));
        }else{
            TextView respond=center(Lang.t(185),W,16);action(respond,()->{dismiss();visit(who);});fill(actions,respond);
            task(()->{client.stories.view(story);return ()->storyStateChanged();});
        }
        ImageView next=icon("back",Lang.t(186),W,()->storyViewer(items,index+1));next.setRotation(180);actions.addView(next);
        screen.addView(actions,-1,d(56));dlg.setContentView(screen);dlg.show();
        Runnable expire=()->{if(dlg.isShowing())dlg.dismiss();};
        dlg.setOnDismissListener(ignored->ui.removeCallbacks(expire));
        ui.postDelayed(expire,remaining);
    }
    void storyStateChanged(){if(open&&peer.isEmpty())refresh();}
    void compose(){
        LinearLayout list=sheet(Lang.t(104));
        option(list,"group",Lang.t(155),()->newRoom(false));option(list,"channel",Lang.t(156),()->newRoom(true));
        if(master)option(list,"user",Lang.t(187),this::createAccount);
        for(String k:users.keySet())option(list,"user",name(k)+"  "+isolated(tag(k))+(trusted.contains(k)?"":Lang.t(188)),()->visit(k));
    }
    void newRoom(boolean channel){
        dismiss();hideKeys();
        int cap=Client.capacity(channel);
        Dialog picker=dialog=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
        Window window=picker.getWindow();
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout list=box(false);list.setBackgroundColor(paper);
        list.setOnApplyWindowInsetsListener((v,w)->{v.setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());return w;});
        LinearLayout top=box(true);top.setBackgroundColor(bar);top.addView(icon("back",Lang.t(189),W,this::dismiss));
        fill(top,bold(channel?Lang.t(156):Lang.t(155),W,19));
        TextView count=bold("",W,16);pad(count,16,0);count.setTextDirection(View.TEXT_DIRECTION_LTR);top.addView(count,-2,-2);
        list.addView(top,-1,d(58));
        LinearLayout body=box(false);pad(body,14,10);tall(list,body);
        String heading=channel?Lang.t(190):Lang.t(191);
        TextView headingLabel=bold(heading,accent,14);pad(headingLabel,6,3);add(body,headingLabel,0);
        EditText input=input("");input.setContentDescription(heading);input.setTag("nameField");
        input.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);input.setTextDirection(textDir());
        input.setHorizontallyScrolling(false);input.setMaxLines(1);add(body,input,4);
        TextView searchLabel=bold(Lang.t(192),accent,14);pad(searchLabel,6,3);add(body,searchLabel,6);
        EditText searchMember=input("");searchMember.setContentDescription(Lang.t(98));searchMember.setTag("memberSearch");
        searchMember.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);searchMember.setTextDirection(textDir());
        searchMember.setHorizontallyScrolling(false);searchMember.setMaxLines(1);add(body,searchMember,4);
        Set<String> chosen=new LinkedHashSet<>();
        LinearLayout controls=box(true);TextView hint=text(Lang.t(193),soft,13);
        fill(controls,hint);TextView clear=center(Lang.t(194),accent,14);
        controls.addView(clear,-2,d(44));add(body,controls,0);
        ScrollView scroller=new ScrollView(this);LinearLayout people=box(false);people.setTag("choices");scroller.addView(people,-1,-2);tall(body,scroller);
        TextView send=button(Lang.t(195),()->{
            String value=input.getText().toString().trim();
            if(value.isEmpty()||value.length()>48){input.setError(Lang.t(196));return;}
            if(chosen.isEmpty()||chosen.size()>=cap)return;
            List<String> invitees=new ArrayList<>(chosen);
            dismiss();notice(Lang.t(197),false);task(()->{
                String rid=client.createRoom(value,invitees,channel);
                return ()->{last="";refresh();notice(Lang.t(198),false);};
            });
        });add(body,send,8);
        Map<String,CheckBox> boxes=new LinkedHashMap<>();
        Runnable update=()->{
            count.setText(String.format(Lang.locale(),"%d / %d",chosen.size()+1,cap));
            boolean full=chosen.size()+1>=cap;
            hint.setText(full?Lang.t(199):Lang.t(193));
            for(CheckBox check:boxes.values()) {
                boolean enabled=!full||check.isChecked();
                check.setEnabled(enabled);check.setAlpha(enabled?1f:.42f);
            }
            clear.setVisibility(chosen.isEmpty()?View.GONE:View.VISIBLE);
            send.setEnabled(!chosen.isEmpty());send.setAlpha(chosen.isEmpty()?.48f:1f);
        };
        for(String k:users.keySet())if(trusted.contains(k)&&!k.equals(me)&&ban(k).isEmpty()){
            CheckBox c=new CheckBox(this);c.setText(name(k)+"\n"+contactId(k));c.setTextColor(ink);c.setTextSize(15);
            c.setButtonTintList(android.content.res.ColorStateList.valueOf(accent));c.setMinHeight(d(60));pad(c,8,6);
            c.setOnCheckedChangeListener((v,b)->{
                if(b&&chosen.size()>=cap-1){v.setChecked(false);return;}
                if(b)chosen.add(k);else chosen.remove(k);
                update.run();
            });
            boxes.put(k,c);people.addView(c,-1,-2);
        }
        TextView empty=center(boxes.isEmpty()?Lang.t(175):Lang.t(200),soft,15);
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
    void admin(){
        page(Lang.t(88),Lang.t(201),"back",()->go(""),avatar("bot","",40));
        rows=box(false);rows.setGravity(Gravity.TOP);
        scroll=new ScrollView(this);scroll.addView(rows,-1,-2);stage.addView(scroll,-1,-1);
        option(rows,"user",Lang.t(187),this::createAccount);
        add(rows,center(Lang.t(202),soft,14),2);
        for(String k:users.keySet())contact(rows,k,true);
    }
    void createAccount(){
        EditText nick=input(Lang.t(135));
        prompt(new AlertDialog.Builder(this).setTitle(Lang.t(203)).setView(nick)
            .setNegativeButton(Lang.t(204),null).setPositiveButton(Lang.t(205),(x,y)->{
                String name=nick.getText().toString().trim();
                if(name.length()<1||name.length()>36){notice(Lang.t(206),true);return;}
                task(()->{
                    JSONObject user=client.call("create","nick",name);
                    String credentials=user.getString("user")+"\n"+user.getString("pass");
                    return ()->{
                        TextView t=text(credentials,0xff172532,16);t.setTextIsSelectable(true);t.setTextDirection(View.TEXT_DIRECTION_LTR);
                        prompt(new AlertDialog.Builder(this).setTitle(Lang.t(207)).setView(t)
                            .setCancelable(false).setPositiveButton(Lang.t(208),null));
                        refresh();
                    };
                });
            }));
    }
    void manage(String target,String name){
        String[] labels={Lang.t(209),Lang.t(210),Lang.t(211),Lang.t(212)};
        String[] modes={"hours","days","forever","lift"};
        prompt(new AlertDialog.Builder(this).setTitle(name+"\n"+target).setItems(labels,(x,i)->{
            EditText n=input(i==0?Lang.t(213):Lang.t(214));n.setInputType(InputType.TYPE_CLASS_NUMBER);n.setText("1");
            AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(labels[i]+" • "+name);
            if(i<2)b.setView(n);
            prompt(b.setNegativeButton(Lang.t(3),null).setPositiveButton(Lang.t(31),(z,w)->{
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
        if(rooms.containsKey(p))return Client.members(rooms.get(p)).size()+(rooms.get(p).optBoolean("channel")?Lang.t(215):Lang.t(112));
        return p.equals(me)?Lang.t(216):Lang.t(217);
    }
    void showChat(String draft){
        String p=peer;
        if(composer!=null&&composer.length()>0)draft=composer.getText().toString();
        page(name(p),subtitle(p),"back",()->go(""),avatar(face(p),name(p),40));
        action(head.getChildAt(2),this::details);
        if(users.containsKey(p)&&trusted.contains(p)&&ban(p).isEmpty())head.addView(icon("phone",Lang.t(218),accent,()->{
            LinearLayout options=sheet(Lang.t(219)+name(p));
            option(options,"phone",Lang.t(117),()->calls.begin(p,false));
            option(options,"video",Lang.t(118),()->calls.begin(p,true));
            add(options,center(Lang.t(220),soft,13),4);
        }));
        head.addView(icon("search",Lang.t(221),accent,()->searchBox(true)));
        head.addView(icon("more",Lang.t(222),accent,this::details));
        if(client.prefs.getBoolean("pattern",true))wallpaper(stage);else stage.setBackgroundColor(bg);
        if(!ban(p).isEmpty()){
            TextView banned=center(explain(ban(p)),W,14);banned.setBackgroundColor(RED);root.addView(banned,1,new LinearLayout.LayoutParams(-1,-2));
        }
        scroll=new ScrollView(this);scroll.setFillViewport(true);rows=box(false);rows.setGravity(Gravity.BOTTOM);pad(rows,8,8);
        scroll.addView(rows,-1,-2);stage.addView(scroll,-1,-1);
        if(!search.isEmpty()){
            TextView clear=center(Lang.t(223)+search,accent,14);
            action(clear,()->{search="";last="";refresh();});root.addView(clear,-1,-2);
        }
        composer=null;palette=null;replyBar=null;
        if(!allowed(p)){
            boolean readOnly=rooms.containsKey(p)&&rooms.get(p).optBoolean("channel")&&!me.equals(rooms.get(p).optString("owner"));
            TextView state=center(readOnly?Lang.t(224):Lang.t(225),soft,14);
            action(state,this::details);root.addView(state,-1,-2);return;
        }
        replyBar=box(true);replyBar.setBackgroundColor(panel);
        quoteLabel=text("",nightInk,14);pad(quoteLabel,14,7);quoteLabel.setMaxLines(2);fill(replyBar,quoteLabel);
        replyBar.addView(icon("close",Lang.t(226),soft,()->{if(!edited.isEmpty())composer.setText("");clearQuote();}));
        root.addView(replyBar,-1,-2);showQuote();
        LinearLayout send=box(true);pad(send,4,3);send.setBackground(shape(paper,28));
        send.addView(icon("smile",Lang.t(227),soft,this::stickers));
        EditText e=composer=input(Lang.t(115));e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setSingleLine(false);e.setMaxLines(5);e.setTextDirection(textDir());
        e.setBackgroundColor(Color.TRANSPARENT);pad(e,4,8);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4096)});
        e.setOnClickListener(v->{if(palette!=null)palette.setVisibility(View.GONE);});fill(send,e);
        send.addView(icon("clip",Lang.t(92),soft,this::pick));
        sendButton=icon("mic",Lang.t(228),W,()->{
            if(posting){notice(Lang.t(229),false);return;}
            if(e.getText().toString().trim().isEmpty())voice();else publish(e.getText().toString().trim(),null,false);
        });
        sendButton.setBackground(shape(0xff2698dc,24));pad(sendButton,10,10);send.addView(sendButton,d(44),d(44));
        watch(e,s->{
            boolean empty=s.trim().isEmpty();
            sendButton.setImageDrawable(symbol(empty?"mic":edited.isEmpty()?"send":"check",W));
            sendButton.setContentDescription(empty?Lang.t(228):Lang.t(82));
        });
        e.setText(draft);e.setSelection(e.length());FrameLayout dockInput=new FrameLayout(this);dockInput.setBackgroundColor(night?0xff1e314b:0xffe2eac8);
        place(dockInput,send,-1,-2,Gravity.CENTER,6);root.addView(dockInput,-1,-2);
        palette=box(false);palette.setVisibility(View.GONE);root.addView(palette,-1,d(235));
    }
    void showQuote(){
        if(replyBar==null)return;
        replyBar.setVisibility(quote.isEmpty()?View.GONE:View.VISIBLE);
        quoteLabel.setText((edited.isEmpty()?Lang.t(230):Lang.t(231))+"\n"+quote);
    }
    void clearQuote(){edited=quote=replyId="";showQuote();}
    void details(){
        String p=peer;LinearLayout list=sheet(name(p));add(list,center(subtitle(p),soft,14),0);
        if(!p.equals(me)&&!tag(p).isEmpty())option(list,"copy",tag(p),()->copyHandle(tag(p)));
        option(list,"photo",Lang.t(232),this::gallery);
        if(users.containsKey(p)){
            option(list,"reply",Lang.t(233),()->task(()->{
                client.request(p);return ()->notice(Lang.t(234),false);
            }));
        }
        if(rooms.containsKey(p)){
            JSONObject room=rooms.get(p);roomControls(list,room);
            for(String k:Client.members(room)){
                String info=k.equals(me)?Lang.t(235):name(k);
                if(k.equals(room.optString("owner")))info+=Lang.t(236);
                else if(Client.admin(room,k))info+=Lang.t(237);
                if(Client.role(room,"muted",k))info+=Lang.t(238);
                if(!k.equals(me)&&!trusted.contains(k))info+=Lang.t(188);
                option(list,"user",info,()->memberTools(room,k));
            }
        }
        option(list,"lock",Lang.t(239),()->lock(""));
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
                LinearLayout list=sheet(Lang.t(240));
                if(files.isEmpty())add(list,center(Lang.t(241),soft,15),12);
                for(JSONObject m:files)option(list,"file",m.optString("text")+" • "+bytes(m.optInt("size")),()->openFile(m));
            };
        });
    }
    void pick(){
        if(posting||!edited.isEmpty())return;
        LinearLayout list=sheet(Lang.t(242));
        option(list,"photo",Lang.t(243),()->selectFile("image/*","video/*"));
        option(list,"music",Lang.t(244),()->selectFile("audio/*"));
        option(list,"file",Lang.t(245),()->selectFile("*/*"));option(list,"mic",Lang.t(246),this::voice);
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
        TextView faces=center(Lang.t(247),accent,15),stickers=center(Lang.t(248),soft,15);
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
        if(file!=null)notice(Lang.t(249),false);
        task(()->{
            client.progress=(a,b)->ui.post(()->{if(g==generation&&peer.equals(p))notice(Lang.t(250)+(a*100/b)+Lang.t(251),false);});
            if(!edit.isEmpty())client.change(p,edit,"edit",value);
            else{
                JSONObject m=obj("text",value,"sticker",sticker);
                if(!reply.isEmpty())m.put("reply",reply).put("quote",summary);
                if(file!=null)m.put("mime",file.mime).put("voice",file.title.equals("voice.m4a"));
                client.publish(p,m,file==null?null:file.data);
            }
            return ()->{posting=false;if(p.equals(peer)){
                if(composer!=null&&composer.getText().toString().equals(current)&&!sticker)composer.setText("");
                clearQuote();if(file!=null)notice(Lang.t(252),false);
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
                catch(Exception e){return ()->notice(Lang.t(253),true);}
            }
            return ()->{if(p.equals(peer))play(b,mime.startsWith("video/"),label);};
        });
    }
    void export(JSONObject m){
        prompt(new AlertDialog.Builder(this).setTitle(Lang.t(254))
            .setNegativeButton(Lang.t(3),null).setPositiveButton(Lang.t(23),(a,b)->{
                exportId=m.optString("id");attachPeer=peer;fileAccount=scope;
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,m.optString("text","attachment.bin").replaceAll("[\\\\/\\p{Cntrl}\\p{Cf}]","_")),9);
            }));
    }
    void paintMessages(boolean reset){
        int old=scroll.getScrollY();boolean follow=reset||old+scroll.getHeight()+d(100)>=rows.getHeight();
        rows.removeAllViews();
        if(shown.size()>=limit&&limit<5000){
            TextView more=center(Lang.t(255),W,14);more.setBackground(shape(0x80445566,20));
            action(more,()->{limit+=60;refresh();});rows.addView(more,-1,-2);
        }
        String day="";
        SimpleDateFormat dayFormat=new SimpleDateFormat("EEE  d MMM",Lang.locale());
        if(shown.isEmpty()){
            TextView empty=center(search.isEmpty()?Lang.t(256):Lang.t(257),W,15);
            empty.setBackground(shape(0x88456873,20));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.gravity=Gravity.CENTER_HORIZONTAL;lp.bottomMargin=d(55);rows.addView(empty,lp);
        }
        for(JSONObject m:shown){
            String date=dayFormat.format(new Date(m.optLong("at")));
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
        card.setBackground(new MessageDrawable(mine,mine?outgoing:paper));
        card.setPadding(d(mine?11:17),d(7),d(mine?17:11),d(6));
        if(!mine&&Client.room(p)){TextView author=bold(name(from),nightInk,13);author.setMaxWidth(width-d(24));card.addView(author,-2,-2);}
        if(m.has("forward"))card.addView(bold(Lang.t(258),accent,12),-2,-2);
        if(!m.optString("quote").isEmpty()){
            TextView reply=text(m.optString("quote"),nightInk,13);reply.setMaxLines(2);reply.setMaxWidth(width-d(25));
            reply.setBackground(shape(0x1a2186bc,8));pad(reply,10,5);
            reply.setOnClickListener(v->{
                View target=rows.findViewWithTag(m.optString("reply"));
                if(target!=null){scroll.smoothScrollTo(0,Math.max(0,target.getTop()-d(50)));target.setAlpha(.4f);target.animate().alpha(1).setDuration(500);}
                else notice(Lang.t(259),false);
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
            ImageView play=icon(mime.startsWith("audio/")||mime.startsWith("video/")?"play":"file",Lang.t(260),W,null);
            play.setBackground(shape(0xff399bd7,24));info.addView(play,d(42),d(42));
            LinearLayout labels=box(false);pad(labels,8,4);TextView label=bold(preview(m),ink,15);
            single(label);labels.addView(label,-1,-2);labels.addView(text(bytes(m.optInt("size")),soft,13));fill(info,labels);
            card.addView(info,width-d(25),-2);
        }else{
            TextView value=text(m.optString("text"),ink,sticker?68:client.prefs.getInt("font",17));value.setMaxWidth(width-d(22));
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
        String meta=(m.optBoolean("edited")?Lang.t(261):"")+new SimpleDateFormat("HH:mm",Locale.US).format(new Date(m.optLong("at")))+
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
        LinearLayout list=sheet(Lang.t(115));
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
            list.addView(emojis,-1,d(54));option(list,"reply",Lang.t(262),()->respond(m));
            if(mine&&!file&&!m.optBoolean("sticker"))option(list,"compose",Lang.t(263),()->{
                edited=mid;replyId="";quote=preview(m);showQuote();composer.setText(quote);composer.setSelection(composer.length());focus(composer);
            });
        }
        if(!file)option(list,"copy",Lang.t(264),()->{
            ClipData clip=ClipData.newPlainText("Empathy Gram",m.optString("text"));
            PersistableBundle b=new PersistableBundle();b.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(b);
            getSystemService(android.content.ClipboardManager.class).setPrimaryClip(clip);notice(Lang.t(83),false);
        });
        else option(list,"file",Lang.t(265),()->export(m));
        option(list,"forward",Lang.t(266),()->forward(m));
        option(list,"trash",Lang.t(267),()->{
            boolean both=mine&&allowed(p)&&!p.equals(me);
            AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(Lang.t(268))
                .setMessage(Lang.t(269))
                .setNegativeButton(Lang.t(3),null).setPositiveButton(Lang.t(270),(a,y)->task(()->{client.change(p,mid,"local","");return this::refresh;}));
            if(both)b.setNeutralButton(Lang.t(271),(a,y)->task(()->{client.change(p,mid,"remove","");return this::refresh;}));
            prompt(b);
        });
    }
    void forward(JSONObject m){
        String source=peer;List<String> keys=new ArrayList<>();keys.add(me);keys.addAll(trusted);keys.addAll(rooms.keySet());
        LinearLayout list=sheet(Lang.t(272));
        for(String k:keys)if(allowed(k))option(list,k.equals(me)?"saved":rooms.containsKey(k)?"group":"user",name(k),()->{
            task(()->{
                JSONObject msg=obj("text",m.optString("text"),"forward",true,"sticker",m.optBoolean("sticker"));byte[] file=null;
                if(m.optString("kind").equals("file")){
                    msg.put("mime",m.optString("mime")).put("voice",m.optBoolean("voice"));file=client.attachment(source,m.optString("id"));
                }
                client.publish(k,msg,file);return ()->{notice(Lang.t(252),false);refresh();};
            });
        });
    }
}
