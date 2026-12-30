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
    static final int WHITE=0xfffafafa;
    Palette colors=Palette.GRAPHITE;
    Td td;
    Updater updater;
    ApiStore api;
    Login login;
    Gear gear;
    Preferences settings;
    SharedPreferences prefs,appearance;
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
    private static final class Fill extends GradientDrawable {
        int ink;
        @Override public void setColor(int color){ink=color;super.setColor(color);}
    }
    GradientDrawable bg(int color,int radius){
        Fill g=new Fill();g.setColor(color);g.setCornerRadius(px(radius));return g;
    }
    void applyTheme(Palette next,View dialog){
        if(colors==next)return;
        Palette old=colors;colors=next;
        appearance.edit().putString("theme",next.name()).apply();
        recolor(findViewById(android.R.id.content),old);
        recolor(dialog,old);
        if(gear!=null)gear.refresh();
        if(folderButton!=null)FolderPicker.styleButton(this,folderButton,folderButton.hasFocus());
    }
    // Repaint in place: do not reload a feed, scroll a list or restart Telegram to switch themes.
    private void recolor(View v,Palette old){
        if(v==null)return;
        if(v instanceof TextView){
            TextView t=(TextView)v;
            t.setTextColor(old.translate(t.getCurrentTextColor(),colors));
            if(v instanceof EditText)t.setHintTextColor(colors.muted);
        }
        Drawable d=v.getBackground();
        if(d instanceof Fill){
            Fill fill=(Fill)d;fill.setColor(old.translate(fill.ink,colors));
        }else if(d instanceof ColorDrawable){
            ColorDrawable fill=(ColorDrawable)d;fill.setColor(old.translate(fill.getColor(),colors));
        }
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)recolor(group.getChildAt(i),old);
        }
    }
    TextView label(String s,int size,int color){
        TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(0,px(size));
        t.setGravity(Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(false);
        t.setEllipsize(TextUtils.TruncateAt.END);return t;
    }
    TextView button(String s,Runnable action){
        TextView t=label(s,15,WHITE);t.setSingleLine();pad(t,13,11);t.setFocusable(true);
        t.setBackground(bg(colors.panel,10));t.setOnClickListener(v->action.run());
        t.setOnFocusChangeListener((v,f)->{
            t.setBackground(bg(f?WHITE:v==selected?colors.selected:colors.panel,10));
            t.setTextColor(f?colors.bg:v==selected?colors.accent:WHITE);
        });
        return t;
    }
    void add(LinearLayout l,View v,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=px(gap);l.addView(v,p);
    }
    boolean error(JSONObject r){
        if(!"error".equals(type(r)))return false;
        toast("Telegram не смог выполнить запрос");return true;
    }
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    TextView brand(int size){
        TextView t=label("nvghTV",size,colors.accent);
        Drawable logo=getDrawable(R.drawable.icon);
        logo.setBounds(0,0,px(40),px(40));
        t.setCompoundDrawablePadding(px(5));
        t.setCompoundDrawables(logo,null,null,null);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    void immersive(){getWindow().getDecorView().setSystemUiVisibility(5894);}
    public void onWindowFocusChanged(boolean f){super.onWindowFocusChanged(f);if(f)immersive();if(notice!=null)notice.visibility();}
    public void onCreate(Bundle b){
        super.onCreate(b);
        scale=getResources().getDisplayMetrics().widthPixels/960f;
        prefs=getSharedPreferences("private",0);
        appearance=getSharedPreferences("appearance",0);
        colors=Palette.read(appearance.getString("theme",""));
        updater=new Updater(this);
        settings=new Preferences(this);
        api=new ApiStore(this,prefs);
        login=new Login(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        immersive();
        connect();
    }
    void connect(){
        if(td!=null)td.listener=null;
        if(Td.instance==null||LoginFlow.CLOSED.equals(type(Td.instance.state)))Td.instance=new Td();
        Td client=td=Td.instance;td.listener=this::auth;
        if(client.state!=null)auth(client.state);
        else client.send(q("getAuthorizationState"),r->{
            if(client==td&&client.state==null&&!isDestroyed()&&!"error".equals(type(r))){
                client.state=r;auth(r);
            }
        });
    }
    boolean signedIn(){return td!=null&&LoginFlow.READY.equals(type(td.state));}
    void auth(JSONObject state){
        if(isFinishing()||isDestroyed())return;
        if(!LoginFlow.READY.equals(type(state))){
            if(player!=null)player.stop();
            if(rail!=null){
                settings.close();
                closeBrowser();
                names.clear();rail=cards=null;selected=first=null;
                folderButton=refresh=listFooter=title=status=null;
            }
        }
        login.state(state);
    }
    void logout(){
        if(!signedIn())return;
        td.send(q("logOut"),r->{
            if("error".equals(type(r))){toast("Не удалось выйти из Telegram");return;}
            SharedPreferences.Editor wipe=prefs.edit();
            for(String key:prefs.getAll().keySet())if(key.matches("-?[0-9]+_[0-9]+"))wipe.remove(key);
            wipe.apply();
        });
    }
    EditText field(LinearLayout form,String hint,int kind){
        EditText e=new EditText(this);e.setInputType(kind);e.setSingleLine();e.setHint(hint);
        e.setSaveEnabled(false);
        if(Build.VERSION.SDK_INT>=26)e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE|android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setTextSize(0,px(17));e.setTextColor(WHITE);e.setHintTextColor(colors.muted);
        pad(e,12,10);e.setBackground(bg(colors.panel,10));
        e.setOnFocusChangeListener((v,f)->((GradientDrawable)e.getBackground()).setStroke(px(2),f?colors.accent:colors.panel));
        add(form,e,12);return e;
    }
    ScrollView scroll(LinearLayout inside){
        ScrollView s=new ScrollView(this);s.setVerticalScrollBarEnabled(false);
        s.setFocusable(false);s.addView(inside);return s;
    }
    void home(){
        closeBrowser();
        LinearLayout root=box(true);root.setBackgroundColor(colors.bg);pad(root,30,22);
        LinearLayout side=box(false),main=box(false);root.addView(side,px(191),-1);
        root.addView(main,-1,-1);main.setPadding(px(24),0,0,0);
        LinearLayout identity=box(true);identity.setGravity(Gravity.CENTER_VERTICAL);
        identity.addView(brand(21),new LinearLayout.LayoutParams(0,-1,1));
        gear=new Gear(this);
        identity.addView(gear,px(40),px(40));
        side.addView(identity,-1,px(44));
        folderButton=button("Папки",this::showFolders);
        FolderPicker.styleButton(this,folderButton,false);
        folderButton.setOnFocusChangeListener((v,f)->FolderPicker.styleButton(this,folderButton,f));
        add(side,folderButton,8);
        rail=box(false);
        side.addView(scroll(rail),new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout head=box(true);title=label("",25,WHITE);title.setSingleLine();
        head.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        refresh=button("Обновить ленту",()->{
            if(chat==0) openFolder(folder);
            else choose((TextView)selected,chat);
        });
        head.addView(refresh);
        main.addView(head,-1,px(44));
        cards=box(false);main.addView(scroll(cards),new LinearLayout.LayoutParams(-1,0,1));
        status=label("",14,colors.muted);status.setSingleLine();main.addView(status,-1,px(24));
        setContentView(root);
        td.folderListener=this::foldersChanged;
        openFolder(Folder.MAIN);
        updater.onHome();
    }

    private void closeBrowser(){
        if(notice!=null){notice.close();notice=null;}
        if(picker!=null)picker.dismiss();
        if(chatList!=null){chatList.cancel();chatList=null;}
        if(feed!=null){feed.cancel();feed=null;}
        thumbnails.clear();
        if(td!=null)td.folderListener=null;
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
        add(rail,label("КАНАЛЫ И ЧАТЫ",12,colors.muted),15);
        listFooter=label("Загрузка…",14,colors.muted);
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
        }else if(members.isEmpty())add(rail,label("Нет чатов",14,colors.muted),10);
        if(focus){
            View target=firstAdded!=null?firstAdded:listFooter!=null?listFooter:selected;
            target.requestFocus();
        }
    }

    void choose(TextView v,long id){
        if(notice!=null){notice.close();notice=null;}
        if(feed!=null)feed.cancel();
        if(selected!=null&&selected!=v){
            selected.setBackground(bg(colors.panel,10));((TextView)selected).setTextColor(WHITE);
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
            GradientDrawable g=bg(f?colors.panel:colors.bg,12);if(f)g.setStroke(px(2),colors.accent);v.setBackground(g);
        });
        FrameLayout cover=new FrameLayout(this);cover.setBackground(bg(colors.surface,8));cover.setClipToOutline(true);
        tile.addView(cover,-1,px(121));
        TextView play=label("▶",24,colors.muted);play.setGravity(Gravity.CENTER);cover.addView(play);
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
        TextView sub=label(date,12,colors.muted);sub.setSingleLine();add(tile,sub,3);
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
            if(k==KeyEvent.KEYCODE_DPAD_UP&&folderButton.hasFocus()){
                gear.requestFocus();return true;
            }
            if(k==KeyEvent.KEYCODE_DPAD_DOWN&&gear.hasFocus()){
                folderButton.requestFocus();return true;
            }
            if(k==KeyEvent.KEYCODE_DPAD_RIGHT&&gear.hasFocus()){
                refresh.requestFocus();return true;
            }
            if(k==KeyEvent.KEYCODE_DPAD_LEFT&&refresh.hasFocus()){
                gear.requestFocus();return true;
            }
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
        if(signedIn()&&gear!=null&&gear.hasFocus()&&selected!=null){selected.requestFocus();return;}
        if(cards!=null&&cards.hasFocus()){selected.requestFocus();return;}
        if(rail!=null&&rail.isAttachedToWindow()&&folder.id!=0){openFolder(Folder.MAIN);return;}
        new AlertDialog.Builder(this).setTitle("Закрыть nvghTV?").setNegativeButton("Остаться",null)
            .setPositiveButton("Выйти",(d,i)->finish()).show();
    }
    protected void onPause(){if(player!=null)player.pause();super.onPause();}
    protected void onResume(){super.onResume();updater.resume();}
    protected void onDestroy(){
        login.forgetQr();
        settings.close();
        updater.destroy();
        closeBrowser();
        if(player!=null)player.stop();
        decoder.shutdownNow();
        if(td==Td.instance)td.listener=null;
        super.onDestroy();
    }
}
