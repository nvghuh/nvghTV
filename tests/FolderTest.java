package tv.nvgh;

import java.util.*;
import org.json.*;
import static tv.nvgh.Td.q;

public class FolderTest {
    static JSONObject video(long id, int date) {
        return q("message","chat_id",id,"id",(long)date*1048576,"date",date,
                "content",q("messageVideo","video",q("video","duration",12)));
    }
    static JSONObject batch(long next,JSONObject... messages) {
        return q("foundChatMessages","next_from_message_id",next,"messages",new JSONArray(Arrays.asList(messages)));
    }
    static JSONObject global(String next,JSONObject... messages) {
        return q("foundMessages","next_offset",next,"messages",new JSONArray(Arrays.asList(messages)));
    }
    static class Fake implements VideoFeed.Sender {
        final List<JSONObject> pending=new ArrayList<>();
        final List<Td.Reply> replies=new ArrayList<>();
        public void send(JSONObject o,Td.Reply reply) {
            pending.add(o);replies.add(reply);
        }
        void answer(int i,JSONObject reply) {
            pending.remove(i);
            replies.remove(i).accept(reply);
        }
        JSONObject head(){return pending.get(0);}
        void answer(JSONObject reply){answer(0,reply);}
    }
    static class Output implements VideoFeed.Page {
        int calls;
        boolean more;
        String error;
        List<Integer> dates=new ArrayList<>();
        public void show(List<Video> videos,boolean more,String error){
            calls++;this.more=more;this.error=error;
            for(Video v:videos) dates.add(v.date);
        }
    }

    public static void main(String[] args) {
        JSONObject folder=q("chatFolderInfo","id",7,"color_id",4,"name",
            q("chatFolderName","text",q("formattedText","text","Кино 🎞")));
        List<Folder> items=Folder.menu(q("updateChatFolders","main_chat_list_position",1,
                "chat_folders",new JSONArray().put(folder).put(folder).put(q("chatFolderInfo","id",9,"name","Друзья"))));
        assert items.size()==4 && items.get(1)==Folder.MAIN && items.get(3)==Folder.ARCHIVE;
        Folder cinema=items.get(0);
        assert cinema.id==7 && cinema.name.equals("Кино 🎞") && cinema.color==4;
        assert Folder.find(items,9).name.equals("Друзья");
        assert Folder.menu(null).size()==2;
        assert Folder.find(Folder.menu(null),7)==null;
        Fake f=new Fake();
        ArrayList<Long> result=new ArrayList<>();
        ChatList chats=new ChatList(cinema,f,(ids,more,retry)->{
            assert !retry && !more;
            result.addAll(ids);
        });
        chats.next();
        assert f.head().getJSONObject("chat_list").getInt("chat_folder_id")==7;
        f.answer(q("ok"));
        assert f.head().getString("@type").equals("loadChats");
        f.answer(q("error","code",404));
        assert f.head().getString("@type").equals("getChats");
        assert f.head().getJSONObject("chat_list").getString("@type").equals("chatListFolder");
        long a=-1007777777777L,b=2147483648L;
        f.answer(q("chats","chat_ids",new JSONArray().put(a).put(b).put(a)));
        assert result.equals(Arrays.asList(a,b));
        chats.next();chats.cancel();f.answer(q("ok"));
        assert f.pending.isEmpty();

        Output out=new Output();
        VideoFeed feed=new VideoFeed(cinema,0,result,f);
        feed.next(out);
        assert f.pending.size()==2;
        // Replies out of order. Neither a duplicate nor an unrelated chat should leak in.
        while(!f.pending.isEmpty()) {
            int i=f.pending.size()-1;
            long id=f.pending.get(i).getLong("chat_id");
            f.answer(i,id==a?batch(999,video(a,9),video(a,9),video(37,12),video(a,7))
                    :batch(0,video(b,10),video(b,8),video(b,4)));
        }
        assert out.more && out.dates.equals(Arrays.asList(10,9,8,7));
        feed.next(out);
        assert f.head().getLong("from_message_id")==999;
        f.answer(batch(0,video(a,7),video(a,5)));
        assert !out.more && out.dates.equals(Arrays.asList(10,9,8,7,5,4));
        feed=new VideoFeed(cinema,a,result,f);
        feed.next(out);
        assert f.head().getLong("chat_id")==a;
        feed.cancel();f.answer(batch(0,video(a,200)));
        assert out.calls==2;

        List<Long> large=Arrays.asList(1L,2L,3L,4L,5L,6L,7L,8L,9L);
        out=new Output();
        feed=new VideoFeed(cinema,0,large,f);
        feed.next(out);
        assert !f.head().has("chat_list") && f.head().getString("@type").equals("searchMessages");
        f.answer(global("p2",video(10,72)));
        assert f.head().getString("offset").equals("p2");
        f.answer(global("p3",video(1,70),video(6,68)));
        f.answer(global("p4",video(112,60)));
        assert out.more && out.dates.equals(Arrays.asList(70,68));
        feed.next(out);
        f.answer(q("error","message","offline"));
        assert out.more && "offline".equals(out.error);
        feed.next(out);
        assert f.head().getString("offset").equals("p4");
        JSONObject[] batch=new JSONObject[25];
        for(int i=0;i<25;i++)batch[i]=video(9,54-i);
        f.answer(global("",batch));
        assert out.more && out.dates.size()==20;
        feed.next(out);
        assert f.pending.isEmpty() && !out.more && out.dates.size()==27;
        new VideoFeed(Folder.ARCHIVE,0,result,f).next(out);
        assert f.head().getJSONObject("chat_list").getString("@type").equals("chatListArchive");
        f.answer(global(""));
        new VideoFeed(Folder.MAIN,0,result,f).next(out);
        assert !f.head().has("chat_list");
        f.answer(global(""));
        new VideoFeed(cinema,0,Collections.emptyList(),f).next(out);
        assert !out.more && f.pending.isEmpty();

        assert Playback.time(3723000).equals("1:02:03");
        assert Playback.time(45000).equals("00:45");
        assert Playback.time(-1).equals("00:00");
        assert Playback.time(3599000).equals("59:59");
        assert Playback.time(3600000).equals("1:00:00");
        assert Playback.skip(1000,-10000,30000)==0;
        assert Playback.skip(25000,10000,30000)==29999;
        assert Playback.skip(25000,-10000,30000)==15000;
        assert Playback.resume(8000,40000)==8000;
        assert Playback.resume(39000,40000)==0;
        System.out.println("OK: Telegram folder order, loading, isolation, archive, merged feed, paging, retry, cancellation, time, seek and resume");
    }
}
