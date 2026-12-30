package tv.nvgh;

import java.util.ArrayList;
import java.util.HashMap;
import org.json.JSONObject;

/** UI-thread cache shared by the rail, cards and channel details for this session. */
final class ChatTitles {
    interface Result { void show(String title, boolean channel); }

    private static final class Entry {
        String title;
        boolean channel;
        ArrayList<Result> waiting = new ArrayList<>();
    }

    private final HashMap<Long,Entry> entries = new HashMap<>();
    private final VideoFeed.Sender sender;

    ChatTitles(VideoFeed.Sender sender) { this.sender = sender; }

    void clear() {
        for (Entry entry : entries.values()) if (entry.waiting != null) entry.waiting.clear();
        entries.clear();
    }

    void get(long id, Result callback) {
        Entry existing = entries.get(id);
        if (existing != null) {
            if (existing.waiting == null) callback.show(existing.title, existing.channel);
            else existing.waiting.add(callback);
            return;
        }
        Entry entry = new Entry();
        entry.waiting.add(callback);
        entries.put(id, entry);
        sender.send(Td.q("getChat", "chat_id", id), chat -> {
            if (entries.get(id) != entry) return;
            entry.title = chat.optString("title");
            JSONObject type = chat.optJSONObject("type");
            entry.channel = type != null && type.optBoolean("is_channel");
            ArrayList<Result> waiting = entry.waiting;
            entry.waiting = null;
            if (entry.title.isEmpty()) entries.remove(id);
            for (Result result : waiting) result.show(entry.title, entry.channel);
        });
    }
}
