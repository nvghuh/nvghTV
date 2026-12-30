package tv.nvgh;

import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;

/** A single layer for the TV controls. Only invalidated while the controls are visible. */
final class PlayerPanel extends View {
    private final PlayerArt art;
    private final Player player;
    private final float scale;
    private boolean shown = true;
    private int duration;
    private String jump = "";
    private final Runnable clearJump = () -> { jump = ""; invalidate(); };

    PlayerPanel(Main a, String title, String source, Player player) {
        super(a);
        this.player = player;
        art = new PlayerArt(title,source,a.colors);
        scale = a.scale;
        setClickable(true);
        setFocusable(false);
    }

    @Override protected void onMeasure(int width, int height) {
        setMeasuredDimension(MeasureSpec.getSize(width),Math.round(scale*PlayerArt.HEIGHT));
    }

    @Override protected void onDraw(Canvas c) {
        c.save();
        c.scale(scale,scale);
        art.draw(c,getWidth()/scale,jump);
        c.restore();
    }

    boolean visible() { return shown; }

    void reveal(boolean visible) {
        if (shown == visible) return;
        shown = visible;
        animate().cancel();
        if (visible) setVisibility(VISIBLE);
        animate().alpha(visible ? 1f : 0f).translationY(visible ? 0f : 8*scale)
                .setDuration(visible ? 150 : 220)
                .withEndAction(() -> { if (!shown) setVisibility(INVISIBLE); }).start();
    }

    void update(int pos, int duration, float buffered, boolean playing) {
        this.duration = duration;
        String action = playing ? "Пауза" : "Продолжить";
        if (!action.equals(getContentDescription())) setContentDescription(action);
        art.update(pos, duration, buffered, playing);
        invalidate();
    }

    void showJump(int delta) {
        jump = (delta >= 0 ? "+" : "−") + Math.round(Math.abs(delta) / 1000f) + " с";
        removeCallbacks(clearJump);
        postDelayed(clearJump, 950);
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(clearJump);
        animate().cancel();
        super.onDetachedFromWindow();
    }

    @Override public boolean performClick() {
        super.performClick();
        player.toggle();
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            float x = event.getX()/scale - 40;
            float y = event.getY()/scale;
            if (y < 132) performClick();
            else if (x < 50) player.skip(-10000);
            else if (x < 110) performClick();
            else if (x < 165) player.skip(10000);
            else if (art.barEnd > art.barStart && x >= art.barStart && x <= art.barEnd)
                player.seek((int)((x-art.barStart)/(art.barEnd-art.barStart)*duration));
        }
        return true;
    }
}
