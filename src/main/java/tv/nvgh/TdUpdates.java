package tv.nvgh;

/** Fast path for the compact JSON emitted by TDLib. Unknown layouts fall back to parsing. */
final class TdUpdates {
    private static final String UPDATE = "{\"@type\":\"update";

    static boolean needed(String raw, boolean streaming) {
        if (!raw.startsWith(UPDATE)) return true;
        int pos = UPDATE.length();
        if (raw.length() <= pos || raw.charAt(pos) < 'A' || raw.charAt(pos) > 'Z') return true;
        return raw.startsWith("AuthorizationState\"", pos)
                || raw.startsWith("ChatFolders\"", pos)
                || (streaming && raw.startsWith("File\"", pos))
                || raw.contains("\"@extra\"");
    }
}
