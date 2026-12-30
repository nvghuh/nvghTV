package tv.nvgh;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static tv.nvgh.Td.*;

public class Main extends Activity {
    static final int BG=0xff101113, PANEL=0xff1d1f22, WHITE=0xfffafafa, GRAY=0xffaaaeb5, MINT=0xffa1f3cc;
    Td td;
    private Updater updater;
    int bundledId;
    String bundledHash;
    boolean manual;
    SharedPreferences prefs;
    float scale;
    LinearLayout rail, cards;
    TextView title, status;
    View selected, first;
    Player player;
    int generation;
    long chat;
    private FolderPicker picker;
    Folder folder=Folder.MAIN;
    private ChatList chatList;
    private TextView listFooter,folderButton,refresh;
    private boolean waitingForChats;
    private final LinkedHashSet<Long> members=new LinkedHashSet<>();
    private final Set<Long> listed=new HashSet<>();
    private VideoFeed feed;
    private ChannelNotice notice;
    private final ArrayDeque<Runnable> thumbnails=new ArrayDeque<>();
    private final java.util.concurrent.ExecutorService decoder=java.util.concurrent.Executors.newSingleThreadExecutor();
    private int fetchingThumbs;
    HashMap<Long,String> names=new HashMap<>();

    int px(int n){return Math.round(scale*n);}
    LinearLayout box(boolean horizontal){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(horizontal?0:1);
        return l;
    }
    void pad(View v,int x,int y){v.setPadding(px(x),px(y),px(x),px(y));}
    GradientDrawable bg(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(px(radius));return g;
    }
    TextView label(String s,int size,int color){
        TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(0,px(size));
        t.setGravity(Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(false);
        t.setEllipsize(TextUtils.TruncateAt.END);return t;
    }
    TextView button(String s,Runnable action){
        TextView t=label(s,15,WHITE);t.setSingleLine();pad(t,13,11);t.setFocusable(true);
        t.setBackground(bg(PANEL,10));t.setOnClickListener(v->action.run());
        t.setOnFocusChangeListener((v,f)->{
            t.setBackground(bg(f?WHITE:v==selected?0xff263c34:PANEL,10));
            t.setTextColor(f?BG:v==selected?MINT:WHITE);
        });
        return t;
    }
    void add(LinearLayout l,View v,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=px(gap);l.addView(v,p);
    }
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    private TextView brand(int size){
        TextView t=label("nvghTV",size,MINT);
        Drawable logo=getDrawable(R.drawable.icon);
        logo.setBounds(0,0,px(40),px(40));
        t.setCompoundDrawablePadding(px(5));
        t.setCompoundDrawables(logo,null,null,null);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private void tools(LinearLayout form){
        LinearLayout row=box(true);
        row.addView(button("Поддержка",()->Info.support(this)),new LinearLayout.LayoutParams(0,-2,1));
        row.addView(new View(this),px(8),1);
        row.addView(updater.button(),new LinearLayout.LayoutParams(0,-2,1));
        add(form,row,10);
    }
    void immersive(){getWindow().getDecorView().setSystemUiVisibility(5894);}
    public void onWindowFocusChanged(boolean f){super.onWindowFocusChanged(f);if(f)immersive();if(notice!=null)notice.visibility();}
    public void onCreate(Bundle b){
        super.onCreate(b);
        scale=getResources().getDisplayMetrics().widthPixels/960f;
        prefs=getSharedPreferences("private",0);
        updater=new Updater(this);
        try(java.io.InputStream in=getAssets().open("telegram.properties")){
            Properties config=new Properties();
            config.load(in);
            int id=Integer.parseInt(config.getProperty("id",""));
            String hash=config.getProperty("hash","");
            if(id>0&&hash.matches("[a-fA-F0-9]{32}")){
                bundledId=id;
                bundledHash=hash;
            }
        }catch(java.io.IOException|NumberFormatException ignored){}
        immersive();
        if(Td.instance==null||type(Td.instance.state).equals("authorizationStateClosed"))Td.instance=new Td();
        td=Td.instance;td.listener=this::auth;
        if(td.state!=null)auth(td.state); else td.send(q("getAuthorizationState"),r->{if(td.state==null&&!error(r)){td.state=r;auth(r);}});
    }
    void auth(JSONObject state){
        if(isFinishing()||isDestroyed())return;
        String s=type(state);
        if(s.equals("authorizationStateReady")){names.clear();home();return;}
        if(player!=null)player.stop();
        closeBrowser();
        LinearLayout page=box(false);page.setBackgroundColor(BG);page.setGravity(Gravity.CENTER);
        LinearLayout form=box(false);page.addView(form,px(420),-2);
        setContentView(page);
        add(form,brand(18),0);
        if(s.equals("authorizationStateClosed")){
            add(form,button("Войти в Telegram",this::recreate),22);tools(form);return;
        }
        if(s.equals("authorizationStateWaitTdlibParameters")){
            if(bundledId!=0&&!manual){
                add(form,label("Подключаем Telegram…",24,WHITE),18);
                params(bundledId,bundledHash);return;
            }
            if(prefs.contains("api")){
                add(form,label("Подключаем Telegram…",24,WHITE),18);
                params(prefs.getInt("api",0),prefs.getString("hash",""));return;
            }
            add(form,label("Подключить Telegram",28,WHITE),16);
            add(form,label("Неофициальный клиент Telegram API. Введите данные своего приложения с my.telegram.org/apps",14,GRAY),10);
            EditText id=field(form,"API ID",2), hash=field(form,"API Hash",129);
            add(form,button("Продолжить  →",()->{
                String h=hash.getText().toString().trim();
                int n;
                try{n=Integer.parseInt(id.getText().toString().trim());}catch(Exception e){n=0;}
                if(n<=0||!h.matches("[a-fA-F0-9]{32}")){toast("Проверьте API ID и 32 символа API Hash");return;}
                params(n,h);
            }),14);
            tools(form);
            return;
        }
        String prompt,method,key;int kind=1;
        switch(s){
            case "authorizationStateWaitPhoneNumber":prompt="Номер с кодом страны";method="setAuthenticationPhoneNumber";key="phone_number";kind=3;break;
            case "authorizationStateWaitCode":prompt="Код из Telegram или SMS";method="checkAuthenticationCode";key="code";kind=2;break;
            case "authorizationStateWaitPassword":prompt="Облачный пароль";method="checkAuthenticationPassword";key="password";kind=129;break;
            case "authorizationStateWaitEmailAddress":prompt="Электронная почта";method="setAuthenticationEmailAddress";key="email_address";break;
            case "authorizationStateWaitEmailCode":prompt="Код из письма";method="checkAuthenticationEmailCode";key="code";break;
            default:add(form,label("Состояние Telegram · "+s.replace("authorizationState",""),16,GRAY),18);return;
        }
        add(form,label(prompt,24,WHITE),22);
        EditText input=field(form,kind==3?"+7…":prompt,kind);
        add(form,button("Далее  →",()->{
            String v=input.getText().toString();
            td.send(q(method,key,method.equals("checkAuthenticationEmailCode")?q("emailAddressAuthenticationCode","code",v):v),this::error);
        }),12);
        if(kind==3&&bundledId==0)add(form,button("Изменить API ID и Hash",()->{
            prefs.edit().clear().apply();td.send(q("close"),null);
        }),8);
        if(kind==3)tools(form);
    }
    EditText field(LinearLayout form,String hint,int kind){
        EditText e=new EditText(this);e.setInputType(kind);e.setSingleLine();e.setHint(hint);
        e.setTextSize(0,px(17));e.setTextColor(WHITE);e.setHintTextColor(GRAY);
        pad(e,12,10);e.setBackground(bg(PANEL,10));
        e.setOnFocusChangeListener((v,f)->((GradientDrawable)e.getBackground()).setStroke(px(2),f?MINT:PANEL));
        add(form,e,12);return e;
    }
    boolean error(JSONObject r){
        if(!type(r).equals("error"))return false;
        toast(r.optString("message"));return true;
    }
    void params(int id,String hash){
        td.send(q("setTdlibParameters","database_directory",getFilesDir()+"/account",
            "files_directory",getCacheDir()+"/media","use_file_database",true,
            "use_chat_info_database",true,"use_message_database",true,
            "api_id",id,"api_hash",hash,"system_language_code","ru","device_model","Android TV",
            "system_version",Build.VERSION.RELEASE,"application_version",updater.version),r->{
            if(error(r)){
                manual=true;
                prefs.edit().remove("api").remove("hash").apply();
                if(td.listener!=null)td.listener.accept(td.state);
            }else prefs.edit().putInt("api",id).putString("hash",hash).apply();
        });
    }
    ScrollView scroll(LinearLayout inside){
        ScrollView s=new ScrollView(this);s.setVerticalScrollBarEnabled(false);
        s.setFocusable(false);s.addView(inside);return s;
    }
    void home(){
        closeBrowser();
        LinearLayout root=box(true);root.setBackgroundColor(BG);pad(root,30,22);
        LinearLayout side=box(false),main=box(false);root.addView(side,px(191),-1);
        root.addView(main,-1,-1);main.setPadding(px(24),0,0,0);
        side.addView(brand(21),-1,px(44));
        folderButton=button("Папки",this::showFolders);
        FolderPicker.styleButton(this,folderButton,false);
        folderButton.setOnFocusChangeListener((v,f)->FolderPicker.styleButton(this,folderButton,f));
        add(side,folderButton,8);
        rail=box(false);
        side.addView(scroll(rail),new LinearLayout.LayoutParams(-1,0,1));
        add(side,button("Поддержка",()->Info.support(this)),10);
        add(side,updater.button(),5);
        add(side,button("Аккаунт",()->new AlertDialog.Builder(this).setTitle("Telegram")
            .setMessage("Выйти из аккаунта на этом телевизоре?").setNegativeButton("Отмена",null)
            .setPositiveButton("Выйти",(d,i)->{prefs.edit().clear().apply();td.send(q("logOut"),this::error);}).show()),5);
        LinearLayout head=box(true);title=label("",25,WHITE);title.setSingleLine();
        head.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        refresh=button("Обновить ленту",()->{
            if(chat==0) openFolder(folder);
            else choose((TextView)selected,chat);
        });
        head.addView(refresh);
        main.addView(head,-1,px(44));
        cards=box(false);main.addView(scroll(cards),new LinearLayout.LayoutParams(-1,0,1));
        status=label("",14,GRAY);status.setSingleLine();main.addView(status,-1,px(24));
        setContentView(root);
        td.folderListener=this::foldersChanged;
        openFolder(Folder.MAIN);
        updater.onHome();
    }

    private void closeBrowser(){
        if(notice!=null){notice.close();notice=null;}
        if(picker!=null)picker.dismiss();
        if(chatList!=null)chatList.cancel();
        if(feed!=null)feed.cancel();
        thumbnails.clear();
        td.folderListener=null;
        generation++;
    }

    void requestFolders(){
        if(picker!=null)picker.display(Folder.menu(td.folders),td.folders==null,false);
        td.ensureFolders();
    }

    private void showFolders(){
        if(picker!=null||player!=null)return;
        picker=new FolderPicker(this);
        picker.setOnDismissListener(d->{if(picker==d)picker=null;});
        picker.show();
        requestFolders();
    }

    private void foldersChanged(JSONObject update){
        if(isDestroyed()||isFinishing())return;
        List<Folder> items=Folder.menu(update);
        if(update!=null&&folder.id>0){
            Folder current=Folder.find(items,folder.id);
            if(current!=null){
                folder=current;
                folderButton.setText(folder.name);
                if(chat==0)title.setText(folder.name);
            }else if(player==null)openFolder(Folder.MAIN);
        }
        if(picker!=null)picker.display(items,false,update==null);
    }

    void openFolder(Folder item){
        if(chatList!=null)chatList.cancel();
        folder=item;
        folderButton.setText(item.id==0?"Папки":item.name);
        folderButton.setContentDescription("Папки · "+item.name);
        rail.removeAllViews();
        ((ScrollView)rail.getParent()).scrollTo(0,0);
        members.clear();
        listed.clear();
        waitingForChats=item.id>0;
        TextView all=source(item.id==0?"Все видео":item.id<0?"Видео архива":"Видео папки",0);
        add(rail,label("КАНАЛЫ И ЧАТЫ",12,GRAY),15);
        listFooter=label("Загрузка…",14,GRAY);
        add(rail,listFooter,10);
        all.requestFocus();
        choose(all,0);
        chatList=new ChatList(item,td::send,this::showChats);
        chatList.next();
    }

    TextView source(String name,long id){
        TextView v=button(name,()->{});add(rail,v,5);
        v.setOnClickListener(x->choose(v,id));return v;
    }

    private void showChats(ArrayList<Long> ids,boolean more,boolean retry){
        if(isDestroyed())return;
        members.addAll(ids);
        boolean wasWaiting=waitingForChats;
        waitingForChats=false;
        if(wasWaiting&&chat==0){
            if(members.isEmpty()){
                status.setText(retry?"Не удалось загрузить папку":"В этой папке пока нет чатов");
            }else startFeed();
        }
        appendChats(more,retry);
    }

    // Only create views for the next screenfuls, even for an all-channels folder.
    private void appendChats(boolean more,boolean retry){
        boolean focus=listFooter!=null&&listFooter.hasFocus();
        if(listFooter!=null)rail.removeView(listFooter);
        listFooter=null;
        TextView firstAdded=null;
        int count=0;
        for(long id:members){
            if(!listed.add(id))continue;
            String name=names.get(id);
            TextView v=source(name==null?"…":name,id);
            if(firstAdded==null)firstAdded=v;
            if(name==null)td.send(q("getChat","chat_id",id),c->{
                String n=c.optString("title","Чат "+id);
                if(c.has("title"))names.put(id,n);
                v.setText(n);
                if(v==selected)title.setText(n);
            });
            if(++count==80)break;
        }
        boolean local=listed.size()<members.size();
        if(local||retry||more){
            listFooter=button(!local&&retry?"Повторить":"Ещё чаты",()->{
                if(local)appendChats(more,retry);
                else if(folder.id>0)openFolder(folder);
                else {listFooter.setText("Загрузка…");chatList.next();}
            });
            add(rail,listFooter,6);
        }else if(members.isEmpty())add(rail,label("Нет чатов",14,GRAY),10);
        if(focus){
            View target=firstAdded!=null?firstAdded:listFooter!=null?listFooter:selected;
            target.requestFocus();
        }
    }

    void choose(TextView v,long id){
        if(notice!=null){notice.close();notice=null;}
        if(feed!=null)feed.cancel();
        if(selected!=null&&selected!=v){
            selected.setBackground(bg(PANEL,10));((TextView)selected).setTextColor(WHITE);
        }
        selected=v;chat=id;
        title.setText(id==0&&folder.id!=0?folder.name:v.getText());
        first=null;
        generation++;
        thumbnails.clear();
        cards.removeAllViews();((ScrollView)cards.getParent()).scrollTo(0,0);
        if(waitingForChats){status.setText("Загружаем папку…");return;}
        startFeed();
    }

    private void startFeed(){
        feed=new VideoFeed(folder,chat,members,td::send);
        if(chat!=0){notice=new ChannelNotice(this);notice.request();}
        fetch(null);
    }

    void fetch(TextView previous){
        status.setText("Загружаем видео…");
        if(previous!=null)previous.setText("Загрузка…");
        feed.next((videos,more,problem)->{
            if(isDestroyed())return;
            boolean focus=previous!=null?previous.hasFocus():selected.hasFocus();
            LinearLayout row=null;
            View next=null;
            int k=0;
            for(JSONObject m:videos){
                if(k++%3==0){row=box(true);add(cards,row,10);}
                View tile=tile(m,m.optJSONObject("content"),VideoFeed.key(m));
                row.addView(tile,px(228),px(181));
                if(first==null)first=tile;
                if(next==null)next=tile;
            }
            if(more){
                TextView b=button(problem==null?"Ещё видео":"Повторить",()->{});
                b.setOnClickListener(v->fetch(b));
                add(cards,b,8);
                if(next==null)next=b;
                if(first==null||first==previous)first=next;
            }
            if(previous!=null){
                if(first==previous)first=next;
                cards.removeView(previous);
            }
            if(notice!=null)notice.place();
            if(problem!=null)status.setText("Ошибка загрузки · "+problem);
            else if(first==null)status.setText("Видео не найдены");
            else if(videos.isEmpty()&&more)status.setText("Пока нет роликов. Нажмите «Ещё видео», чтобы искать дальше");
            else status.setText("OK    Смотреть             ←    Каналы и чаты");
            if(player==null&&focus)(next!=null?next:selected).requestFocus();
        });
    }

    private void queueThumbnail(ImageView image,int id){
        int gen=generation;
        thumbnails.add(()->{
            fetchingThumbs++;
            td.send(q("downloadFile","file_id",id,"priority",2,"synchronous",true),f->{
                fetchingThumbs--;
                JSONObject loc=f.optJSONObject("local");
                if(gen==generation&&loc!=null&&!isDestroyed()){
                    String path=loc.optString("path");
                    decoder.execute(()->{
                        BitmapFactory.Options opts=new BitmapFactory.Options();
                        opts.inPreferredConfig=Bitmap.Config.RGB_565;
                        Bitmap bitmap=BitmapFactory.decodeFile(path,opts);
                        runOnUiThread(()->{
                            if(gen==generation&&!isDestroyed())image.setImageBitmap(bitmap);
                        });
                    });
                }
                loadThumbnails();
            });
        });
        loadThumbnails();
    }

    void loadThumbnails(){
        while(player==null&&fetchingThumbs<3&&!thumbnails.isEmpty())
            thumbnails.remove().run();
    }

    void playerClosed(){
        if(isDestroyed()||isFinishing())return;
        if(notice!=null)notice.visibility();
        if(folder.id>0&&td.folders!=null&&Folder.find(Folder.menu(td.folders),folder.id)==null)
            openFolder(Folder.MAIN);
        loadThumbnails();
    }
    View tile(JSONObject m,JSONObject content,String key){
        JSONObject video=content.optJSONObject("video"), file=video.optJSONObject("video");
        JSONObject cap=content.optJSONObject("caption");
        String raw=cap==null?"":cap.optString("text").trim();
        String name=raw.isEmpty()?video.optString("file_name"):raw.split("\n")[0];
        if(name.isEmpty())name="Видео";
        final String caption=name;
        LinearLayout tile=box(false);pad(tile,6,6);tile.setFocusable(true);
        tile.setOnFocusChangeListener((v,f)->{
            GradientDrawable g=bg(f?PANEL:BG,12);if(f)g.setStroke(px(2),MINT);v.setBackground(g);
        });
        FrameLayout cover=new FrameLayout(this);cover.setBackground(bg(0xff24272a,8));cover.setClipToOutline(true);
        tile.addView(cover,-1,px(121));
        TextView play=label("▶",24,GRAY);play.setGravity(Gravity.CENTER);cover.addView(play);
        ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);cover.addView(image);
        JSONObject thumb=video.optJSONObject("thumbnail");
        if(thumb!=null&&thumb.optJSONObject("file")!=null){
            queueThumbnail(image,thumb.optJSONObject("file").optInt("id"));
        }
        TextView duration=label(Playback.time(video.optInt("duration")*1000),12,WHITE);
        duration.setBackground(bg(0xcc080808,4));pad(duration,5,2);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.RIGHT);
        p.setMargins(0,0,px(6),px(6));cover.addView(duration,p);
        TextView t=label(caption,15,WHITE);t.setSingleLine();add(tile,t,6);
        long from=m.optLong("chat_id");
        String date=android.text.format.DateFormat.format("dd.MM.yy",m.optLong("date")*1000).toString();
        TextView sub=label(date,12,GRAY);sub.setSingleLine();add(tile,sub,3);
        String channel=names.get(from);
        if(channel!=null&&!channel.isEmpty())sub.setText(channel+"  ·  "+date);
        else td.send(q("getChat","chat_id",from),c->{
            if(c.has("title")){
                names.put(from,c.optString("title"));
                sub.setText(c.optString("title")+"  ·  "+date);
            }
        });
        tile.setOnClickListener(v->{
            if(file==null||file.optLong("size")<=0){toast("Размер видео неизвестен");return;}
            if(player==null){
                player=new Player(this,file,caption,sub.getText().toString(),video.optInt("duration"),key,tile);
                if(notice!=null)notice.visibility();
                player.open();
            }
        });
        return tile;
    }
    public boolean dispatchKeyEvent(KeyEvent e){
        if(player!=null&&player.key(e))return true;
        if(player==null&&e.getAction()==0&&selected!=null&&selected.isAttachedToWindow()){
            int k=e.getKeyCode();
            if(k==KeyEvent.KEYCODE_MENU||(k==KeyEvent.KEYCODE_DPAD_LEFT&&(rail.hasFocus()||folderButton.hasFocus()))){
                if(e.getRepeatCount()==0)showFolders();
                return true;
            }
            if(k==KeyEvent.KEYCODE_DPAD_RIGHT&&folderButton.hasFocus()){
                (first==null?refresh:first).requestFocus();return true;
            }
            if(k==KeyEvent.KEYCODE_DPAD_RIGHT&&rail.hasFocus()){
                if(selected.hasFocus()){
                    if(first!=null)first.requestFocus();
                    else refresh.requestFocus();
                }else if(e.getRepeatCount()==0)getCurrentFocus().performClick();
                return true;
            }
            if(k==KeyEvent.KEYCODE_DPAD_LEFT&&cards.hasFocus()&&getCurrentFocus().getParent() instanceof LinearLayout
                &&((LinearLayout)getCurrentFocus().getParent()).indexOfChild(getCurrentFocus())==0){
                selected.requestFocus();return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }
    public void onBackPressed(){
        if(player!=null){player.stop();return;}
        if(cards!=null&&cards.hasFocus()){selected.requestFocus();return;}
        if(rail!=null&&rail.isAttachedToWindow()&&folder.id!=0){openFolder(Folder.MAIN);return;}
        new AlertDialog.Builder(this).setTitle("Закрыть nvghTV?").setNegativeButton("Остаться",null)
            .setPositiveButton("Выйти",(d,i)->finish()).show();
    }
    protected void onPause(){if(player!=null)player.pause();super.onPause();}
    protected void onResume(){super.onResume();updater.resume();}
    protected void onDestroy(){
        updater.destroy();
        closeBrowser();
        if(player!=null)player.stop();
        decoder.shutdownNow();
        if(td==Td.instance)td.listener=null;
        super.onDestroy();
    }
}

