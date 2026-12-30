package tv.nvgh;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import org.json.JSONArray;
import org.json.JSONObject;
import static tv.nvgh.Td.q;

/** Load the Telegram-defined membership, including dynamic exclusions and pins. */
final class ChatList {
    interface Result { void loaded(ArrayList<Long> ids, boolean more, boolean retry); }

    private final Folder folder;
    private final VideoFeed.Sender sender;
    private final Result result;
    private boolean cancelled, busy;
    private int limit;

    ChatList(Folder folder, VideoFeed.Sender sender, Result result) {
        this.folder = folder;
        this.sender = sender;
        this.result = result;
    }

    void cancel() { cancelled = true; }

    void next() {
        if (cancelled || busy) return;
        busy = true;
        // A folder feed needs a full membership snapshot. Main and archive can
        // display their first 100 chats immediately, independent of video search.
        limit = folder.id > 0 ? 10000 : limit + 100;
        load(0);
    }

    private void load(int round) {
        sender.send(q("loadChats", "chat_list", folder.asList(), "limit", 100), r -> {
            if (cancelled) return;
            boolean error = "error".equals(r.optString("@type"));
            boolean finished = error && r.optInt("code") == 404;
            // loadChats can return only a few items; 404 is its end signal.
            if (folder.id > 0 && !error && round < 99) {
                load(round + 1);
                return;
            }
            sender.send(q("getChats", "chat_list", folder.asList(), "limit", limit), chats -> {
                if (cancelled) return;
                busy = false;
                JSONArray a = chats.optJSONArray("chat_ids");
                LinkedHashSet<Long> ids = new LinkedHashSet<>();
                if (a != null) {
                    for (int i = 0; i < a.length(); i++) {
                        long id = a.optLong(i);
                        if (id != 0) ids.add(id);
                    }
                }
                boolean retry = a == null || (error && !finished) || (folder.id > 0 && !finished);
                boolean more = !finished || ids.size() >= limit;
                result.loaded(new ArrayList<>(ids), more, retry);
            });
        });
    }
}
