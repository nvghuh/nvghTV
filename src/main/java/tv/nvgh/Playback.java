package tv.nvgh;

final class Playback {
    static String time(int ms) {
        int n = Math.max(0, ms / 1000);
        int minutes = n/60%60, seconds = n%60;
        return (n >= 3600 ? n/3600 + ":" : "") + (minutes < 10 ? "0" : "") + minutes
                + (seconds < 10 ? ":0" : ":") + seconds;
    }

    static int skip(int current, int delta, int duration) {
        return (int)Math.max(0, Math.min(duration - 1L, (long)current + delta));
    }

    static int resume(int saved, int duration) {
        return saved > 5000 && saved < duration - 5000 ? saved : 0;
    }
}
