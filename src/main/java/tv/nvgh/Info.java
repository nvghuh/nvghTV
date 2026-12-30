package tv.nvgh;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.view.*;
import android.widget.*;

final class Info {
    static final String DONATE = "https://donatex.gg/donate/Nervigerhund";
    static final String CHANNEL = "https://t.me/n34vigerhund";

    static Dialog sheet(Main a,LinearLayout content,int width) {
        Dialog dialog=new Dialog(a,android.R.style.Theme_Material_Dialog_NoActionBar);
        content.setBackground(a.bg(a.colors.surface,19));
        a.pad(content,24,21);
        dialog.setContentView(content);
        Window window=dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.75f);
        window.setLayout(a.px(width),-2);
        window.getDecorView().setSystemUiVisibility(5894);
        return dialog;
    }

    static void link(Main a,String text) {
        Uri uri=Uri.parse(text);
        if (!"https".equalsIgnoreCase(uri.getScheme()) && !"tg".equalsIgnoreCase(uri.getScheme())) {
            a.toast("Не удалось открыть ссылку");
            return;
        }
        try { a.startActivity(new Intent(Intent.ACTION_VIEW,uri)); }
        catch (RuntimeException e) { a.toast("На ТВ нет приложения для этой ссылки. Откройте её с телефона."); }
    }

    static void support(Main a,LinearLayout form) {
        a.add(form,a.label("Поддержка",22,Main.WHITE),0);
        a.add(form,a.label("Сканируйте код телефоном или нажмите OK на пульте.",14,a.colors.muted),7);
        LinearLayout row=a.box(true);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        a.add(form,row,14);
        row.addView(card(a,"DonateX",DONATE,R.drawable.donatex),a.px(220),-2);
        row.addView(new View(a),a.px(14),1);
        row.addView(card(a,"Канал в Telegram",CHANNEL,R.drawable.telegram),a.px(220),-2);
        a.add(form,a.label("Пожертвования добровольные. Все функции доступны бесплатно.",13,a.colors.muted),12);
    }

    private static View card(Main a,String label,String url,int image) {
        LinearLayout col=a.box(false);
        col.setFocusable(true);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setBackground(a.bg(a.colors.panel,13));
        col.setContentDescription(label+" · "+url);
        a.pad(col,6,10);
        ImageView code=new ImageView(a);
        code.setImageResource(image);
        code.setBackgroundColor(Color.WHITE);
        code.setScaleType(ImageView.ScaleType.FIT_CENTER);
        col.addView(code,a.px(138),a.px(138));
        TextView heading=a.label(label,17,Main.WHITE);
        heading.setGravity(Gravity.CENTER);
        a.add(col,heading,8);
        TextView address=a.label(url.substring(8),12,a.colors.muted);
        address.setGravity(Gravity.CENTER);
        a.add(col,address,5);
        col.setOnFocusChangeListener((v,f)->{
            v.setBackground(a.bg(f?a.colors.accent:a.colors.panel,13));
            heading.setTextColor(f?a.colors.bg:Main.WHITE);
            address.setTextColor(f?a.colors.bg:a.colors.muted);
        });
        col.setOnClickListener(v->link(a,url));
        return col;
    }
}
