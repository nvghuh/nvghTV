package tv.nvgh;

import android.os.*;
import org.json.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import static io.xbot.tdlib.NativeBridge.*;

final class Td {
    interface Reply { void accept(JSONObject value); }
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ConcurrentMap<Long,Reply> pending = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final int id;
    static Td instance;
    JSONObject state;
    Reply listener;
    volatile Reply fileListener;
    // TDLib can announce the folders before the home screen exists.
    JSONObject folders;
    Reply folderListener;
    private boolean readingFolders;

    static JSONObject q(String type, Object... args) {
        try {
            JSONObject o=new JSONObject().put("@type",type);
            for(int i=0;i<args.length;i+=2) o.put((String)args[i],args[i+1]);
            return o;
        } catch(JSONException e){ throw new IllegalArgumentException(e); }
    }
    static String type(JSONObject o){ return o==null?"":o.optString("@type"); }

    Td(){
        nativeExecute(q("setLogVerbosityLevel","new_verbosity_level",0).toString());
        id=nativeCreateClientId();
        new Thread(this::receive,"telegram").start();
        send(q("getAuthorizationState"),null);
    }
    private void receive(){
        while(true){
            String raw=nativeReceive(1);
            // Unused presence, chat and message notifications can far outnumber
            // replies. Don't materialize them on the stream's receive thread.
            if(raw==null || !TdUpdates.needed(raw,fileListener!=null)) continue;
            try {
                JSONObject o=new JSONObject(raw);
                if(o.optInt("@client_id",id)!=id) continue;
                Reply callback=pending.remove(o.optLong("@extra"));
                if(callback!=null) callback.accept(o);
                String kind=type(o);
                if(kind.equals("updateFile")){
                    Reply handler=fileListener;
                    if(handler!=null)handler.accept(o.optJSONObject("file"));
                }else if(kind.equals("updateChatFolders")){
                    ui.post(()->publishFolders(o));
                }else if(kind.equals("updateAuthorizationState")){
                    JSONObject next=o.optJSONObject("authorization_state");
                    ui.post(()->{state=next; if(listener!=null) listener.accept(next);});
                    if(type(next).equals("authorizationStateClosed")) return;
                }
            } catch(JSONException ignored){}
        }
    }
    private void publishFolders(JSONObject update){
        folders=update;
        if(folderListener!=null)folderListener.accept(update);
    }

    // Use the state snapshot only if we haven't received a live update yet.
    void ensureFolders(){
        if(folders!=null||readingFolders)return;
        readingFolders=true;
        send(q("getCurrentState"),snapshot->{
            readingFolders=false;
            if(folders!=null)return;
            JSONArray updates=snapshot.optJSONArray("updates");
            if(updates==null){
                if(folderListener!=null)folderListener.accept(null);
                return;
            }
            for(int i=0;i<updates.length();i++){
                JSONObject u=updates.optJSONObject(i);
                if("updateChatFolders".equals(type(u))){publishFolders(u);return;}
            }
            publishFolders(q("updateChatFolders","chat_folders",new JSONArray()));
        });
    }
    // The stream receives replies directly, even when MediaPlayer occupies the UI thread.
    long request(JSONObject o,Reply reply){
        long n=ids.incrementAndGet();
        try { o.put("@extra",n); } catch(JSONException e){throw new IllegalArgumentException(e);}
        if(reply!=null) pending.put(n,reply);
        nativeSend(id,o.toString());
        return n;
    }
    void send(JSONObject o,Reply reply){
        long n=request(o,reply==null?null:v->ui.post(()->reply.accept(v)));
        // Timeout tasks must not retain old grids, thumbnails or the Activity.
        if(reply!=null) ui.postDelayed(()->{
            Reply expired=pending.remove(n);
            if(expired!=null)expired.accept(q("error","message","Нет ответа. Проверьте сеть и VPN."));
        },35000);
    }
    void forget(long n){ pending.remove(n); }
}
