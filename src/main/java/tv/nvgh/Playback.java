package tv.nvgh;

import java.util.Locale;

final class Playback {
    static String time(int ms) {
        int n = Math.max(0, ms / 1000);
        return (n >= 3600 ? n/3600 + ":" : "") + String.format(Locale.ROOT, "%02d:%02d", n/60%60, n%60);
    }

    static int skip(int current, int delta, int duration) {
        return (int)Math.max(0, Math.min(duration - 1L, (long)current + delta));
    }

    static int resume(int saved, int duration) {
        return saved > 5000 && saved < duration - 5000 ? saved : 0;
    }
}
