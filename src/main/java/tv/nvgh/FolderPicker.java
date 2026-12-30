package tv.nvgh;

import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;
import java.util.List;

/** A remote-friendly sheet. The original rail stays intact behind the dialog. */
final class FolderPicker extends Dialog {
    private static final int[] COLORS = {
            0xffff908d, 0xffffb16e, 0xffc7a5ff, 0xff95e6a3, 0xff83e2df, 0xff88baff, 0xffffa3d8
    };
    private final Main a;
    private final LinearLayout rows;
    private final ScrollView scroll;
    private final TextView note;
    private View checked;

    FolderPicker(Main a) {
        super(a, android.R.style.Theme_Material_Dialog_NoActionBar);
        this.a = a;
        LinearLayout panel = a.box(false);
        panel.setBackground(a.bg(a.colors.surface, 20));
        a.pad(panel, 15, 16);
        TextView heading = a.label("Папки", 23, Main.WHITE);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        a.pad(heading, 10, 4);
        panel.addView(heading, -1, a.px(42));
        rows = a.box(false);
        scroll = a.scroll(rows);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        note = a.label("", 13, a.colors.muted);
        a.pad(note, 10, 6);
        a.add(panel, note, 8);
        setContentView(panel);
        Window w = getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        w.setDimAmount(.64f);
        WindowManager.LayoutParams params = w.getAttributes();
        params.x = a.px(24);
        params.width = a.px(314);
        params.height = a.px(484);
        w.setAttributes(params);
        w.getDecorView().setSystemUiVisibility(5894);
        setCanceledOnTouchOutside(true);
        setOnKeyListener((dialog, code, event) -> {
            if (code != KeyEvent.KEYCODE_DPAD_RIGHT && code != KeyEvent.KEYCODE_MENU) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) dismiss();
            return true;
        });
    }

    void display(List<Folder> folders, boolean loading, boolean error) {
        Object focused = rows.findFocus() == null ? null : rows.findFocus().getTag();
        rows.removeAllViews();
        checked = null;
        View focus = null;
        for (Folder item : folders) {
            boolean active = a.folder.id == item.id;
            TextView row = a.button(item.name, () -> {
                dismiss();
                a.openFolder(item);
            });
            row.setTag(item.id);
            row.setCompoundDrawablePadding(a.px(12));
            row.setOnFocusChangeListener((v, f) -> paintRow(row, item, active, f));
            paintRow(row, item, active, false);
            a.add(rows, row, 5);
            if (active) checked = row;
            if (Integer.valueOf(item.id).equals(focused)) focus = row;
        }
        if (error) {
            a.add(rows, a.button("Загрузить папки ещё раз", a::requestFolders), 9);
        }
        note.setText(loading ? "Загружаем папки…"
                : error ? "Проверьте соединение с Telegram"
                : folders.size() == 2 ? "Новые папки из Telegram появятся здесь"
                : "OK   Выбрать     ·     Назад   Закрыть");
        View target = focus != null ? focus : checked;
        if (target != null) {
            target.requestFocus();
            scroll.post(() -> {
                if (target.hasFocus()) scroll.scrollTo(0, Math.max(0,
                        target.getTop() - (scroll.getHeight() - target.getHeight()) / 2));
            });
        }
    }

    private void paintRow(TextView row, Folder item, boolean active, boolean focused) {
        int tint = item.color >= 0 && item.color < COLORS.length ? COLORS[item.color] : a.colors.muted;
        int ink = focused ? a.colors.bg : active ? a.colors.accent : Main.WHITE;
        row.setTextColor(ink);
        row.setBackground(a.bg(focused ? Main.WHITE : active ? a.colors.selected : 0x00000000, 11));
        row.setCompoundDrawables(new Symbol(a, item.id < 0 ? ARCHIVE : item.id == 0 ? LIST : FOLDER,
                focused || active ? ink : tint), null, active ? new Symbol(a, CHECK, ink) : null, null);
    }

    static void styleButton(Main a, TextView button, boolean focused) {
        int ink = focused ? a.colors.bg : a.colors.accent;
        button.setTextColor(ink);
        button.setBackground(a.bg(focused ? a.colors.accent : a.colors.selected, 10));
        button.setCompoundDrawablePadding(a.px(8));
        button.setCompoundDrawables(new Symbol(a, FOLDER, ink), null, new Symbol(a, DOWN, ink), null);
    }

    private static final int FOLDER = 0, LIST = 1, ARCHIVE = 2, CHECK = 3, DOWN = 4;
    private static final class Symbol extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();

        Symbol(Main a, int type, int color) {
            setBounds(0, 0, a.px(18), a.px(18));
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            switch (type) {
                case LIST:
                    for (int i = 6; i <= 18; i += 6) {
                        path.moveTo(3,i); path.lineTo(4,i);
                        path.moveTo(9,i); path.lineTo(21,i);
                    }
                    break;
                case ARCHIVE:
                    path.addRoundRect(2,4,22,9,1,1,Path.Direction.CW);
                    path.moveTo(4,9); path.lineTo(4,20); path.lineTo(20,20); path.lineTo(20,9);
                    path.moveTo(10,13); path.lineTo(14,13);
                    break;
                case CHECK:
                    path.moveTo(4,12); path.lineTo(10,18); path.lineTo(20,6); break;
                case DOWN:
                    path.moveTo(6,9); path.lineTo(12,15); path.lineTo(18,9); break;
                default:
                    path.moveTo(2,7); path.quadTo(2,4,5,4); path.lineTo(10,4);
                    path.lineTo(13,7); path.lineTo(19,7); path.quadTo(22,7,22,10);
                    path.lineTo(22,17); path.quadTo(22,20,19,20); path.lineTo(5,20);
                    path.quadTo(2,20,2,17); path.close();
            }
        }

        public void draw(Canvas c) {
            c.save();
            c.translate(getBounds().left, getBounds().top);
            c.scale(getBounds().width()/24f, getBounds().height()/24f);
            c.drawPath(path, paint);
            c.restore();
        }
        public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); }
        public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
