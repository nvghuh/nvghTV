package tv.nvgh;

import android.content.res.ColorStateList;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import static android.view.KeyEvent.*;

final class Player implements SurfaceHolder.Callback {
    private final Main a;
    private final View tile;
    private final String key;
    private final Stream stream;
    private final MediaPlayer mp = new MediaPlayer();
    private final FrameLayout root;
    private final SurfaceView screen;
    private final PlayerPanel panel;
    private final ProgressBar loading;
    private boolean ready, closed, started, finished, playing, buffering;
    private int duration, target = -1, sentTarget = -1, origin, lastDirection;
    private long lastJump, lastRepeat;
    private final Runnable hide = () -> setVisible(false);
    private final Runnable submitSeek = this::sendSeek;
    private final Runnable tick = this::update;

    Player(Main a, JSONObject file, String title, String source, int seconds, String key, View tile) {
        this.a = a;
        this.key = key;
        this.tile = tile;
        duration = seconds * 1000;
        stream = new Stream(a.td, file.optInt("id"), file.optLong("size"), seconds);
        root = new FrameLayout(a);
        root.setBackgroundColor(0xff000000);
        root.setKeepScreenOn(true);
        screen = new SurfaceView(a);
        root.addView(screen, new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        loading = new ProgressBar(a);
        loading.setIndeterminateTintList(ColorStateList.valueOf(a.colors.accent));
        loading.setBackground(a.bg((a.colors.bg & 0x00ffffff) | 0xb5000000,32));
        a.pad(loading,12,12);
        root.addView(loading, new FrameLayout.LayoutParams(a.px(58),a.px(58),Gravity.CENTER));
        panel = new PlayerPanel(a, title, source, this);
        panel.update(0,duration,0,false);
        root.addView(panel, new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        root.setOnClickListener(v -> toggle());
        root.setFocusable(true);
        root.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    }

    void open() {
        screen.getHolder().addCallback(this);
        a.addContentView(root, new ViewGroup.LayoutParams(-1,-1));
        root.requestFocus();
    }

    @Override public void surfaceCreated(SurfaceHolder h) {
        if (closed) return;
        mp.setDisplay(h);
        if (started) return;
        started = true;
        mp.setOnVideoSizeChangedListener((m,w,height) -> {
            if (closed || w == 0 || height == 0) return;
            float s = Math.min(root.getWidth()/(float)w, root.getHeight()/(float)height);
            if (s > 0) screen.setLayoutParams(new FrameLayout.LayoutParams(
                    Math.round(w*s), Math.round(height*s), Gravity.CENTER));
        });
        mp.setOnErrorListener((m,what,extra) -> { fail(); return true; });
        mp.setOnPreparedListener(m -> {
            if (closed) return;
            ready = true;
            if (m.getDuration() > 0) duration = m.getDuration();
            loading.setVisibility(buffering ? View.VISIBLE : View.GONE);
            int saved = Playback.resume(a.prefs.getInt(key,0), duration);
            if (saved > 0) { target = saved; sendSeek(); }
            if (a.hasWindowFocus()) play();
            else setVisible(true);
        });
        mp.setOnInfoListener((m,what,extra) -> {
            if (!closed && (what == MediaPlayer.MEDIA_INFO_BUFFERING_START ||
                    what == MediaPlayer.MEDIA_INFO_BUFFERING_END)) {
                buffering = what == MediaPlayer.MEDIA_INFO_BUFFERING_START;
                loading.setVisibility(buffering ? View.VISIBLE : View.GONE);
                if (ready && (buffering || panel.visible())) setVisible(true);
            }
            return false;
        });
        mp.setOnCompletionListener(m -> { if (!closed) { finished = true; stop(); } });
        mp.setOnSeekCompleteListener(m -> {
            if (!closed && target == sentTarget) {
                target = sentTarget = -1;
                if (panel.visible()) update();
            }
        });
        try { mp.setDataSource(stream); mp.prepareAsync(); }
        catch (Exception e) { fail(); }
    }

    @Override public void surfaceDestroyed(SurfaceHolder h) { if (!closed) mp.setDisplay(null); }
    @Override public void surfaceChanged(SurfaceHolder h,int f,int w,int height) {}

    private void fail() {
        if (closed) return;
        ready = false;
        stop();
        a.toast("Не удалось открыть видео. Проверьте сеть и поддержку формата на ТВ.");
    }

    private int position() { return target >= 0 ? target : Math.max(0,mp.getCurrentPosition()); }

    private void update() {
        root.removeCallbacks(tick);
        if (closed || !ready || !panel.visible()) return;
        panel.update(position(), duration, stream.bufferedFraction(), playing);
        if (playing && !buffering) root.postDelayed(tick, 300);
    }

    private void setVisible(boolean visible) {
        if (closed) return;
        root.removeCallbacks(hide);
        panel.reveal(visible);
        update();
        if (visible && playing && !buffering) root.postDelayed(hide,3500);
    }

    void pause() {
        if (!ready || closed) return;
        if (playing) mp.pause();
        playing = false;
        save();
        setVisible(true);
    }

    private void save() {
        if (ready) a.prefs.edit().putInt(key,finished ? 0 : position()).apply();
    }

    private void play() {
        if (!ready || closed) return;
        mp.start();
        playing = true;
        setVisible(true);
    }

    void toggle() {
        if (playing) pause(); else play();
    }

    void skip(int delta) {
        if (ready && !closed) seek(Playback.skip(position(),delta,duration));
    }

    void seek(int to) {
        if (closed || !ready || duration <= 0) return;
        long now = SystemClock.elapsedRealtime();
        int at = position(), direction = Integer.compare(to,at);
        if (now - lastJump > 950 || lastDirection != direction) origin = at;
        lastDirection = direction;
        lastJump = now;
        target = Playback.skip(to,0,duration);
        panel.showJump(target-origin);
        // Keep the thumb responsive. Repeated D-pad events should not cancel
        // and restart a network range for every individual repeat.
        root.removeCallbacks(submitSeek);
        root.postDelayed(submitSeek,170);
        setVisible(true);
    }

    private void sendSeek() {
        if (closed || !ready || target < 0) return;
        sentTarget = target;
        if (Build.VERSION.SDK_INT >= 26) mp.seekTo(target,MediaPlayer.SEEK_CLOSEST_SYNC);
        else mp.seekTo(target);
    }

    boolean key(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KEYCODE_VOLUME_UP || k == KEYCODE_VOLUME_DOWN || k == KEYCODE_VOLUME_MUTE) return false;
        if (e.getAction() != ACTION_DOWN) return true;
        if (k == KEYCODE_BACK || k == KEYCODE_MEDIA_STOP) { stop(); return true; }
        if (!ready) return true;
        switch (k) {
            case KEYCODE_DPAD_CENTER: case KEYCODE_ENTER: case KEYCODE_MEDIA_PLAY_PAUSE: case KEYCODE_SPACE:
                if (e.getRepeatCount() == 0) toggle();
                break;
            case KEYCODE_MEDIA_PAUSE: pause(); break;
            case KEYCODE_MEDIA_PLAY: play(); break;
            case KEYCODE_DPAD_LEFT: case KEYCODE_MEDIA_REWIND:
            case KEYCODE_DPAD_RIGHT: case KEYCODE_MEDIA_FAST_FORWARD:
                long now = SystemClock.elapsedRealtime();
                if (e.getRepeatCount() == 0 || now - lastRepeat >= 140) {
                    lastRepeat = now;
                    skip(k == KEYCODE_DPAD_LEFT || k == KEYCODE_MEDIA_REWIND ? -10000 : 10000);
                }
                break;
            case KEYCODE_DPAD_DOWN: setVisible(false); break;
            default: setVisible(true);
        }
        return true;
    }

    void stop() {
        if (closed) return;
        closed = true;
        save();
        root.removeCallbacks(tick);
        root.removeCallbacks(hide);
        root.removeCallbacks(submitSeek);
        a.player = null;
        stream.close();
        screen.getHolder().removeCallback(this);
        if (root.getParent() instanceof ViewGroup) ((ViewGroup)root.getParent()).removeView(root);
        tile.requestFocus();
        new Thread(mp::release, "release-video").start();
        a.playerClosed();
    }
}
