package tv.nvgh;

import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;

/** All coordinates are relative to the 960-unit-wide TV layout. */
final class PlayerArt {
    static final int HEIGHT = 212;
    private final String title, source;
    private String meta, heading;
    private float lastWidth;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final LinearGradient shade = new LinearGradient(0,0,0,HEIGHT,
            new int[]{0x0005080c,0x9105080c,0xd605080c,0xf505080c},null,Shader.TileMode.CLAMP);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path play = new Path(), arrow = new Path();
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private boolean playing;
    private float fraction, buffered;
    float barStart, barEnd;
    private int second = -1, length = -1;
    private String elapsed = "00:00", total = "00:00";

    private final Palette colors;
    PlayerArt(String title, String source, Palette colors) {
        this.colors=colors;
        this.title = title.replace('\n', ' ').replace('\r', ' ');
        this.source = source.replace('\n', ' ').replace('\r', ' ');
        play.moveTo(-5.3f,-9); play.quadTo(-7,-10,-7,-8);
        play.lineTo(-7,8); play.quadTo(-7,10,-5.3f,9);
        play.lineTo(9,1.3f); play.quadTo(11,0,9,-1.3f); play.close();
        arrow.moveTo(1,-13); arrow.lineTo(6,-8.5f); arrow.lineTo(0,-5.3f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setFontFeatureSettings("tnum");
    }

    void update(int pos, int duration, float loaded, boolean active) {
        if (second != pos/1000) { elapsed = Playback.time(pos); second = pos/1000; }
        if (length != duration) { total = Playback.time(duration); length = duration; }
        playing = active;
        fraction = duration > 0 ? Math.max(0, Math.min(1, (float)pos/duration)) : 0;
        buffered = Math.min(1, Math.max(fraction, loaded));
    }

    private void skipIcon(Canvas c, float x, boolean forward) {
        c.save();
        c.translate(x,27);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x24ffffff);
        c.drawCircle(0,0,20,p);
        p.setColor(Main.WHITE);
        p.setStrokeWidth(1.7f);
        p.setStyle(Paint.Style.STROKE);
        c.save();
        if (!forward) c.scale(-1,1);
        c.drawArc(-11,-9,11,13,-18,311,false,p);
        c.drawPath(arrow,p);
        c.restore();
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(10);
        c.drawText("10",0,5.5f,p);
        c.restore();
    }

    void draw(Canvas c, float width, String jump) {
        c.save();
        p.setShader(shade);
        p.setColor(Color.BLACK);
        c.drawRect(0,0,width,HEIGHT,p);
        p.setShader(null);
        c.translate(40,0);
        width -= 80;
        text.setTypeface(medium);
        text.setTextSize(15);
        text.setColor(colors.accent);
        text.setShadowLayer(5,0,1,Color.BLACK);
        if (width != lastWidth) {
            lastWidth = width;
            meta = TextUtils.ellipsize(source,text,width-134,TextUtils.TruncateAt.END).toString();
            text.setTextSize(25);
            heading = TextUtils.ellipsize(title,text,width,TextUtils.TruncateAt.END).toString();
            text.setTextSize(15);
        }
        p.setColor(colors.accent);
        c.drawRoundRect(0,65,21,80,4,4,p);
        p.setColor(colors.bg);
        c.save();
        c.translate(10.5f,72.5f);
        c.scale(.44f,.44f);
        c.drawPath(play,p);
        c.restore();
        c.drawText(meta,30,78,text);
        text.setColor(Main.WHITE);
        text.setTextSize(25);
        c.drawText(heading,0,112,text);
        if (!jump.isEmpty()) {
            p.setTypeface(medium);
            p.setTextSize(15);
            p.setTextAlign(Paint.Align.CENTER);
            float w = p.measureText(jump)+26;
            p.setColor(colors.accent);
            c.drawRoundRect(width-w,59,width,87,14,14,p);
            p.setColor(colors.bg);
            c.drawText(jump,width-w/2,78,p);
        }
        c.translate(0,132);
        skipIcon(c,21,false);
        skipIcon(c,139,true);
        c.save();
        c.translate(80,27);
        p.setColor(colors.accent);
        c.drawCircle(0,0,25,p);
        p.setColor(colors.bg);
        if (playing) {
            c.drawRoundRect(-7,-9,-2,9,1.4f,1.4f,p);
            c.drawRoundRect(2,-9,7,9,1.4f,1.4f,p);
        } else c.drawPath(play,p);
        c.restore();

        p.setTextSize(16);
        p.setTypeface(medium);
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(Main.WHITE);
        c.drawText(elapsed,185,32.5f,p);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(0xffd0d3d5);
        c.drawText(total,width-1,32.5f,p);

        float reserve = Math.max(p.measureText(total), p.measureText(elapsed)) + 16;
        barStart = 185 + reserve;
        barEnd = width - reserve;
        float w = barEnd - barStart;
        p.setColor(0x42ffffff);
        c.drawRoundRect(barStart,24.5f,barEnd,29.5f,2.5f,2.5f,p);
        p.setColor(0x66ffffff);
        c.drawRoundRect(barStart,24.5f,barStart+w*buffered,29.5f,2.5f,2.5f,p);
        float head = barStart + w*fraction;
        p.setColor(colors.accent);
        c.drawRoundRect(barStart,24.5f,head,29.5f,2.5f,2.5f,p);
        c.drawCircle(head,27,5.6f,p);
        c.restore();
    }

}
