package tv.nvgh;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import static tv.nvgh.Main.WHITE;

/**
 * Keep lightweight, fixed-size focus targets for Android TV's directional search.
 * Only the visible rows and one row either side need actual content or images.
 */
final class VideoGrid {
    private final Main a;
    private final ScrollView scroll;
    private final int step;
    private final ArrayList<LinearLayout> rows = new ArrayList<>();
    private final ArrayDeque<Contents> pool = new ArrayDeque<>();
    private int first, end;
    private boolean scheduled;
    private final Runnable render = this::render;

    VideoGrid(Main activity, ScrollView scroll) {
        a = activity;
        this.scroll = scroll;
        step = a.px(181) + a.px(10);
        scroll.setOnScrollChangeListener((v,x,y,oldX,oldY) -> schedule());
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (b-t != ob-ot) schedule();
        });
    }

    private void schedule() {
        if (scheduled || rows.isEmpty()) return;
        scheduled = true;
        scroll.postOnAnimation(render);
    }

    void clear() {
        scroll.removeCallbacks(render);
        scheduled = false;
        for (int i=first; i<end; i++) show(i, false);
        first = end = 0;
        rows.clear();
        a.cards.removeAllViews();
        scroll.scrollTo(0,0);
    }

    View append(List<Video> videos) {
        View next = null;
        LinearLayout row = null;
        int k = 0;
        for (Video video : videos) {
            if (k++ % 3 == 0) {
                row = a.box(true);
                a.add(a.cards, row, 10);
                rows.add(row);
            }
            Cell cell = new Cell(video);
            row.addView(cell, a.px(228), a.px(181));
            if (next == null) next = cell;
        }
        render();
        return next;
    }

    private void render() {
        scheduled = false;
        int height = scroll.getHeight() > 0 ? scroll.getHeight() : a.px(428);
        int y = Math.max(0, scroll.getScrollY());
        int from = Math.min(rows.size(), Math.max(0, y / step - 1));
        int to = Math.min(rows.size(), (y + height + step - 1) / step + 1);
        if (first == from && end == to) return;
        for (int i=first; i<end; i++) if (i < from || i >= to) show(i, false);
        for (int i=from; i<to; i++) if (i < first || i >= end) show(i, true);
        first = from;
        end = to;
        a.covers.pump();
    }

    private void show(int index, boolean visible) {
        LinearLayout row = rows.get(index);
        for (int i=0; i<row.getChildCount(); i++) {
            Cell cell = (Cell)row.getChildAt(i);
            if (visible) cell.bind();
            else cell.unbind();
        }
    }

    private final class Cell extends LinearLayout {
        final Video video;
        Contents contents;
        String date, subtitle;

        Cell(Video video) {
            super(a);
            this.video = video;
            setOrientation(VERTICAL);
            a.pad(this,6,6);
            setFocusable(true);
            setOnFocusChangeListener((v,f) -> {
                if (!f) { setBackground(null); return; }
                GradientDrawable g = a.bg(a.colors.panel,12);
                g.setStroke(a.px(2),a.colors.accent);
                setBackground(g);
            });
            setOnClickListener(v -> {
                if (video.file == 0 || video.size <= 0) { a.toast("Размер видео неизвестен"); return; }
                if (a.player == null) {
                    a.openPlayer(video, source(), this);
                }
            });
        }

        private String source() {
            if (subtitle != null) return subtitle;
            if (date == null) date = android.text.format.DateFormat.format("dd.MM.yy",video.date * 1000L).toString();
            return date;
        }

        void bind() {
            Contents c = contents = pool.isEmpty() ? new Contents() : pool.remove();
            c.cover.setBackground(a.bg(a.colors.surface,8));
            c.play.setTextColor(a.colors.muted);
            c.source.setTextColor(a.colors.muted);
            c.duration.setText(Playback.time(video.seconds * 1000));
            c.title.setText(video.caption);
            c.source.setText(source());
            if (subtitle == null) a.names.get(video.chat, (name,channel) -> {
                if (name.isEmpty()) return;
                subtitle = name + "  ·  " + date;
                if (contents != null) contents.source.setText(subtitle);
            });
            addView(c.cover,-1,a.px(121));
            a.add(this,c.title,6);
            a.add(this,c.source,3);
            a.covers.bind(c.image,video);
        }

        void unbind() {
            a.covers.unbind(contents.image);
            removeAllViews();
            pool.add(contents);
            contents = null;
        }
    }

    private final class Contents {
        final FrameLayout cover = new FrameLayout(a);
        final TextView play = a.label("▶",24,a.colors.muted);
        final ImageView image = new ImageView(a);
        final TextView duration = a.label("",12,WHITE);
        final TextView title = a.label("",15,WHITE);
        final TextView source = a.label("",12,a.colors.muted);

        Contents() {
            cover.setClipToOutline(true);
            play.setGravity(Gravity.CENTER);
            cover.addView(play);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.addView(image);
            duration.setBackground(a.bg(0xcc080808,4));
            a.pad(duration,5,2);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.RIGHT);
            p.setMargins(0,0,a.px(6),a.px(6));
            cover.addView(duration,p);
            title.setSingleLine();
            source.setSingleLine();
        }
    }
}
