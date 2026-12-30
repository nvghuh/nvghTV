package tv.nvgh;

import org.json.JSONObject;

/** Keep only what a card and the player use, including for buffered folder pages. */
final class Video {
    final long chat, message, size;
    final int date, seconds, file, thumbnail;
    final String caption, localThumbnail;

    Video(JSONObject m, JSONObject content) {
        chat = m.optLong("chat_id");
        message = m.optLong("id");
        date = m.optInt("date");
        JSONObject video = content.optJSONObject("video");
        seconds = video.optInt("duration");
        JSONObject media = video.optJSONObject("video");
        file = media == null ? 0 : media.optInt("id");
        size = media == null ? 0 : media.optLong("size");
        JSONObject text = content.optJSONObject("caption");
        String title = text == null ? "" : text.optString("text").trim();
        int newline = title.indexOf('\n');
        if (newline >= 0) title = title.substring(0, newline);
        if (title.isEmpty()) title = video.optString("file_name");
        caption = title.isEmpty() ? "Видео" : title;
        JSONObject thumb = video.optJSONObject("thumbnail");
        JSONObject image = thumb == null ? null : thumb.optJSONObject("file");
        thumbnail = image == null ? 0 : image.optInt("id");
        localThumbnail = localPath(image);
    }

    static String localPath(JSONObject file) {
        JSONObject local = file == null ? null : file.optJSONObject("local");
        return local != null && local.optBoolean("is_downloading_completed") ? local.optString("path") : "";
    }

    String key() { return chat + "_" + message; }
}
