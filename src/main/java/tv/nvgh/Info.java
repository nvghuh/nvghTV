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
        content.setBackground(a.bg(0xff17191c,19));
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

    static void support(Main a) {
        LinearLayout form=a.box(false);
        Dialog dialog=sheet(a,form,650);
        a.add(form,a.label("Поддержка",25,Main.WHITE),0);
        a.add(form,a.label("Сканируйте код телефоном или нажмите OK, чтобы открыть ссылку на ТВ",14,Main.GRAY),8);
        LinearLayout row=a.box(true);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        a.add(form,row,18);
        row.addView(card(a,"Поддержать на DonateX",DONATE,R.drawable.donatex),a.px(290),-2);
        row.addView(new View(a),a.px(16),1);
        row.addView(card(a,"Канал в Telegram",CHANNEL,R.drawable.telegram),a.px(290),-2);
        a.add(form,a.label("Пожертвования добровольные. Все функции доступны бесплатно.",13,Main.GRAY),16);
        dialog.show();
        row.getChildAt(0).requestFocus();
    }

    private static View card(Main a,String label,String url,int image) {
        LinearLayout col=a.box(false);
        col.setFocusable(true);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setBackground(a.bg(Main.PANEL,13));
        col.setContentDescription(label+" · "+url);
        a.pad(col,8,16);
        ImageView code=new ImageView(a);
        code.setImageResource(image);
        code.setBackgroundColor(Color.WHITE);
        code.setScaleType(ImageView.ScaleType.FIT_CENTER);
        col.addView(code,a.px(168),a.px(168));
        TextView heading=a.label(label,17,Main.WHITE);
        heading.setGravity(Gravity.CENTER);
        a.add(col,heading,12);
        TextView address=a.label(url.substring(8),13,Main.GRAY);
        address.setGravity(Gravity.CENTER);
        a.add(col,address,5);
        col.setOnFocusChangeListener((v,f)->{
            v.setBackground(a.bg(f?Main.MINT:Main.PANEL,13));
            heading.setTextColor(f?Main.BG:Main.WHITE);
            address.setTextColor(f?0xff224838:Main.GRAY);
        });
        col.setOnClickListener(v->link(a,url));
        return col;
    }
}
