package tv.nvgh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static tv.nvgh.Td.q;

/** A TDLib list, not a local reimplementation of Telegram's folder inclusion rules. */
final class Folder {
    static final Folder MAIN = new Folder(0, "Все чаты", -1);
    static final Folder ARCHIVE = new Folder(-1, "Архив", -1);
    final int id, color;
    final String name;

    private Folder(int id, String name, int color) {
        this.id = id;
        this.name = name;
        this.color = color;
    }

    JSONObject asList() {
        if (id == 0) return q("chatListMain");
        if (id < 0) return q("chatListArchive");
        return q("chatListFolder", "chat_folder_id", id);
    }

    private static String nameOf(JSONObject info) {
        // chatFolderName -> formattedText -> string. Older TDLib used a plain name.
        Object value = info.opt("name");
        for (int i = 0; i < 2 && value instanceof JSONObject; i++)
            value = ((JSONObject)value).opt("text");
        String name = value instanceof String ? ((String)value).trim() : "";
        return name.isEmpty() ? "Папка " + info.optInt("id") : name;
    }

    static List<Folder> menu(JSONObject update) {
        List<Folder> items = new ArrayList<>();
        JSONArray folders = update == null ? null : update.optJSONArray("chat_folders");
        HashSet<Integer> seen = new HashSet<>();
        if (folders != null) {
            for (int i = 0; i < folders.length(); i++) {
                JSONObject info = folders.optJSONObject(i);
                if (info == null) continue;
                int id = info.optInt("id");
                if (id > 0 && seen.add(id))
                    items.add(new Folder(id, nameOf(info), info.optInt("color_id", -1)));
            }
        }
        int pos = update == null ? 0 : update.optInt("main_chat_list_position");
        items.add(Math.max(0, Math.min(pos, items.size())), MAIN);
        items.add(ARCHIVE);
        return items;
    }

    static Folder find(List<Folder> folders, int id) {
        for (Folder item : folders) if (item.id == id) return item;
        return null;
    }
}
