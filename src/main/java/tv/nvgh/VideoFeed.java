package tv.nvgh;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static tv.nvgh.Td.q;

/** One instance per selection. All callbacks and state changes run on the UI thread. */
final class VideoFeed {
    interface Sender { void send(JSONObject query, Td.Reply reply); }
    interface Page { void show(List<JSONObject> videos, boolean more, String problem); }

    private static final int PAGE = 18, MERGE_LIMIT = 8, MAX_PARALLEL = 3;
    private static final int SCANS_PER_PAGE = 3;
    private final Folder folder;
    private final Sender sender;
    private final Set<Long> members = new HashSet<>();
    private final Set<String> seen = new HashSet<>();
    private final ArrayList<Cursor> cursors = new ArrayList<>();
    private final ArrayDeque<JSONObject> buffer = new ArrayDeque<>();
    private String offset = "";
    private boolean end, cancelled;
    private int inflight, scans;
    private String problem;
    private Page page;

    private static final class Cursor {
        final long chat;
        final ArrayDeque<JSONObject> videos = new ArrayDeque<>();
        long from;
        boolean end, loading, tried;
        Cursor(long chat) { this.chat = chat; }
    }

    VideoFeed(Folder folder, long chat, Collection<Long> ids, Sender sender) {
        this.folder = folder;
        this.sender = sender;
        if (chat != 0) {
            cursors.add(new Cursor(chat));
        } else if (folder.id > 0) {
            members.addAll(ids);
            if (members.isEmpty()) end = true;
            // Small, quiet folders can be buried under thousands of unrelated posts.
            // Fetch their chat histories directly. Never fan out to hundreds of chats.
            if (members.size() <= MERGE_LIMIT)
                for (long id : members) cursors.add(new Cursor(id));
        }
    }

    void cancel() { cancelled = true; page = null; }
    void next(Page callback) {
        if (cancelled || page != null) return;
        page = callback;
        problem = null;
        scans = 0;
        for (Cursor c : cursors) c.tried = false;
        if (cursors.isEmpty()) scan();
        else fillHeads();
    }

    static String key(JSONObject m) { return m.optLong("chat_id") + "_" + m.optLong("id"); }

    private void collect(JSONArray messages, long chat, ArrayDeque<JSONObject> into) {
        for (int i = 0; i < messages.length(); i++) {
            JSONObject m = messages.optJSONObject(i);
            if (m == null) continue;
            long from = m.optLong("chat_id");
            if (chat != 0 && from != chat) continue;
            if (folder.id > 0 && chat == 0 && !members.contains(from)) continue;
            JSONObject c = m.optJSONObject("content");
            if (c == null || c.optJSONObject("video") == null || !seen.add(key(m))) continue;
            into.add(m);
        }
    }

    private void deliver(boolean more) {
        List<JSONObject> items = new ArrayList<>();
        while (!buffer.isEmpty() && items.size() < PAGE) items.add(buffer.remove());
        Page callback = page;
        page = null;
        callback.show(items, more || !buffer.isEmpty(), problem);
    }

    // searchMessages only accepts main and archive lists. Filter global pages by
    // exact folder membership for large folders, keeping Telegram's opaque offset.
    private void scan() {
        if (cancelled) return;
        if (end || buffer.size() >= PAGE || scans >= SCANS_PER_PAGE) {
            deliver(!end);
            return;
        }
        scans++;
        JSONObject request = q("searchMessages", "chat_list", folder.id < 0 ? folder.asList() : null,
                "query", "", "offset", offset,
                "limit", folder.id > 0 ? 100 : PAGE, "filter", q("searchMessagesFilterVideo"));
        sender.send(request, result -> {
            if (cancelled) return;
            JSONArray messages = result.optJSONArray("messages");
            if (messages == null) {
                problem = result.optString("message", "Не удалось получить видео");
                deliver(true);
                return;
            }
            collect(messages, 0, buffer);
            String next = result.optString("next_offset");
            end = next.isEmpty() || next.equals(offset);
            offset = next;
            if (folder.id > 0 && buffer.size() < PAGE) scan();
            else deliver(!end);
        });
    }

    private void fillHeads() {
        if (cancelled || page == null) return;
        for (Cursor c : cursors) {
            if (inflight >= MAX_PARALLEL) return;
            if (c.tried || c.loading || c.end || !c.videos.isEmpty()) continue;
            c.loading = c.tried = true;
            inflight++;
            sender.send(q("searchChatMessages", "chat_id", c.chat, "query", "",
                    "from_message_id", c.from, "offset", 0, "limit", PAGE,
                    "filter", q("searchMessagesFilterVideo")), result -> {
                if (cancelled) return;
                inflight--;
                c.loading = false;
                JSONArray messages = result.optJSONArray("messages");
                if (messages == null) {
                    problem = result.optString("message", "Не удалось получить видео");
                } else {
                    collect(messages, c.chat, c.videos);
                    long next = result.optLong("next_from_message_id");
                    c.end = next == 0 || next == c.from;
                    c.from = next;
                }
                fillHeads();
            });
            // A local data source can also reply synchronously.
            if (page == null) return;
        }
        if (inflight == 0) merge();
    }

    private static boolean newer(JSONObject left, JSONObject right) {
        int date = Integer.compare(left.optInt("date"), right.optInt("date"));
        if (date != 0) return date > 0;
        long a = left.optLong("chat_id"), b = right.optLong("chat_id");
        return a == b ? left.optLong("id") > right.optLong("id") : a > b;
    }

    private void merge() {
        while (buffer.size() < PAGE) {
            Cursor best = null;
            for (Cursor c : cursors) {
                if (c.videos.isEmpty()) continue;
                if (best == null || newer(c.videos.peek(), best.videos.peek())) best = c;
            }
            if (best == null) break;
            buffer.add(best.videos.remove());
            // Until this chat's next page arrives the remaining heads might be older.
            if (best.videos.isEmpty() && !best.end) break;
        }
        boolean more = false;
        for (Cursor c : cursors) if (!c.end || !c.videos.isEmpty()) more = true;
        deliver(more);
    }
}
