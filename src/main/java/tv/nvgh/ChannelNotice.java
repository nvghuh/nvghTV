package tv.nvgh;

import android.app.AlertDialog;
import android.graphics.BitmapFactory;
import android.view.*;
import android.widget.*;
import org.json.*;
import static tv.nvgh.Td.*;

/** Telegram's own sponsored slot in a channel. It is separate from the video feed cursor. */
final class ChannelNotice {
    private final Main a;
    private final int generation;
    private final long chat;
    private long message;
    private LinearLayout card;
    private VideoView clip;
    private boolean viewed;
    private ViewTreeObserver.OnScrollChangedListener observer;

    ChannelNotice(Main a) {
        this.a=a;
        generation=a.generation;
        chat=a.chat;
    }
    private boolean active() {
        return a.generation==generation && a.chat==chat && !a.isFinishing() && !a.isDestroyed();
    }

    void request() {
        a.td.send(q("getChat","chat_id",chat),c->{
            if (!active()) return;
            JSONObject type=c.optJSONObject("type");
            if (type==null || !type.optBoolean("is_channel")) return;
            a.td.send(q("getChatSponsoredMessages","chat_id",chat),r->{
                JSONArray ads=r.optJSONArray("messages");
                if (!active() || ads==null || ads.length()==0) return;
                JSONObject ad=ads.optJSONObject(0);
                if (ad==null) return;
                JSONObject content=ad.optJSONObject("content");
                if (content==null || ad.optJSONObject("sponsor")==null) return;
                message=ad.optLong("message_id");
                String kind=type(content);
                if ("messageText".equals(kind)) {
                    display(ad,content,null,false);
                    return;
                }
                boolean isPhoto="messagePhoto".equals(kind);
                JSONObject file=null;
                if (isPhoto) {
                    JSONObject photo=content.optJSONObject("photo");
                    JSONArray sizes=photo==null?null:photo.optJSONArray("sizes");
                    if (sizes!=null && sizes.length()>0) file=sizes.optJSONObject(sizes.length()-1).optJSONObject("photo");
                } else {
                    String key="messageVideo".equals(kind)?"video":"animation";
                    JSONObject media=content.optJSONObject(key);
                    if (media!=null) file=media.optJSONObject(key);
                }
                if (file==null) return;
                a.td.send(q("downloadFile","file_id",file.optInt("id"),"priority",1,"synchronous",true),f->{
                    JSONObject local=f.optJSONObject("local");
                    if (active() && local!=null && local.optBoolean("is_downloading_completed"))
                        display(ad,content,local.optString("path"),isPhoto);
                });
            });
        });
    }

    private void display(JSONObject ad, JSONObject content, String path, boolean photo) {
        JSONObject sponsor=ad.optJSONObject("sponsor");
        String url=sponsor.optString("url");
        JSONObject body=content.optJSONObject("text");
        if (body==null) body=content.optJSONObject("caption");
        card=a.box(false);
        card.setBackground(a.bg(a.colors.panel,12));
        a.pad(card,12,10);
        String label=ad.optBoolean("is_recommended")?"Рекомендовано":"Реклама";
        a.add(card,a.label(label+"  ·  "+ad.optString("title"),15,a.colors.accent),0);
        if (path!=null) {
            if (photo) {
                ImageView image=new ImageView(a);
                image.setImageBitmap(BitmapFactory.decodeFile(path));
                card.addView(image,-1,a.px(116));
            } else {
                clip=new VideoView(a);
                clip.setVideoPath(path);
                clip.setOnPreparedListener(m->{m.setVolume(0,0);m.setLooping(true);clip.seekTo(1);});
                clip.setOnErrorListener((m,w,x)->true);
                card.addView(clip,-1,a.px(116));
            }
        }
        if (body!=null) a.add(card,a.label(body.optString("text"),14,Main.WHITE),5);
        for (String line:new String[]{sponsor.optString("info"),ad.optString("additional_info")})
            if (!line.isEmpty()) a.add(card,a.label(line,13,a.colors.muted),5);
        LinearLayout row=a.box(true);
        String button=ad.optString("button_text");
        TextView open=a.button(button.isEmpty()?"Открыть":button,()->{
            a.td.send(q("clickChatSponsoredMessage","chat_id",chat,"message_id",message,
                    "is_media_click",false,"from_fullscreen",false),null);
            Info.link(a,url);
        });
        row.addView(open,new LinearLayout.LayoutParams(0,-2,1));
        if (ad.optBoolean("can_be_reported"))
            row.addView(a.button("Пожаловаться",()->report("")));
        a.add(card,row,7);
        place();
        observer=this::visibility;
        a.cards.getViewTreeObserver().addOnScrollChangedListener(observer);
        card.post(this::visibility);
    }

    void place() {
        if (card==null || !active()) return;
        if (card.getParent()!=null) a.cards.removeView(card);
        a.add(a.cards,card,10);
    }

    void visibility(){
        if (!active() || card==null) return;
        android.graphics.Rect r=new android.graphics.Rect();
        boolean visible=a.hasWindowFocus() && a.player==null && card.getGlobalVisibleRect(r)
                && r.height()>=card.getHeight()/2;
        if (clip!=null) {
            if (visible && !clip.isPlaying()) clip.start();
            else if (!visible && clip.isPlaying()) clip.pause();
        }
        if (visible && !viewed) {
            viewed=true;
            a.td.send(q("viewMessages","chat_id",chat,"message_ids",new JSONArray().put(message),
                    "source",q("messageSourceChatHistory"),"force_read",false),null);
        }
    }

    private void report(String id) {
        a.td.send(q("reportChatSponsoredMessage","chat_id",chat,"message_id",message,"option_id",id),r->{
            if (!active() || a.error(r)) return;
            JSONArray options=r.optJSONArray("options");
            if (options!=null) {
                String[] labels=new String[options.length()];
                for(int i=0;i<labels.length;i++) labels[i]=options.optJSONObject(i).optString("text");
                new AlertDialog.Builder(a).setTitle(r.optString("title")).setItems(labels,
                        (d,i)->report(options.optJSONObject(i).optString("id"))).show();
            } else if ("reportSponsoredResultOk".equals(type(r)) || "reportSponsoredResultAdsHidden".equals(type(r))) {
                close();
                a.toast("Готово");
            } else a.toast("Действие недоступно");
        });
    }

    void close() {
        if (observer!=null && a.cards.getViewTreeObserver().isAlive())
            a.cards.getViewTreeObserver().removeOnScrollChangedListener(observer);
        if (clip!=null) clip.stopPlayback();
        if (card!=null) a.cards.removeView(card);
        card=null;
    }
}
