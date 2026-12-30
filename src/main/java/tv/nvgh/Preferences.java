package tv.nvgh;

import android.app.Dialog;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import static tv.nvgh.Td.*;

final class Preferences {
    static final int ACCOUNT=0, THEMES=1, UPDATES=2, SUPPORT=3, ADVANCED=4;
    private static final String[] NAMES={"Аккаунт","Оформление","Обновления","Поддержка","Дополнительно"};
    private final Main a;
    private Dialog dialog;
    private LinearLayout root, content;
    private final TextView[] tabs=new TextView[NAMES.length];
    private int page=-1;
    private boolean confirming;
    private TextView accountName;

    Preferences(Main a){this.a=a;}

    void open(int start){
        if(dialog!=null || a.isFinishing() || a.isDestroyed())return;
        root=a.box(true);
        dialog=Info.sheet(a,root,788);
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout side=a.box(false);root.addView(side,a.px(200),a.px(352));
        TextView heading=a.label("Настройки",24,Main.WHITE);heading.setTypeface(Typeface.DEFAULT_BOLD);
        a.add(side,heading,4);
        for(int i=0;i<tabs.length;i++){
            final int index=i;
            TextView tab=tabs[i]=a.button(NAMES[i],()->{select(index);focusContent();});
            tab.setOnFocusChangeListener((v,f)->{
                if(dialog==null||v!=tabs[index])return;
                if(f)select(index);
                paintTab(index);
            });
            a.add(side,tab,i==0?22:6);
        }
        side.addView(new View(a),new LinearLayout.LayoutParams(-1,0,1));
        a.add(side,a.label("nvghTV  "+a.updater.version,13,a.colors.muted),0);
        root.addView(new View(a),a.px(24),1);
        content=a.box(false);a.pad(content,20,16);
        content.setBackground(a.bg(a.colors.bg,14));
        root.addView(content,new LinearLayout.LayoutParams(0,a.px(352),1));
        dialog.setOnDismissListener(d->{
            if(dialog!=d)return;
            a.updater.detach();dialog=null;root=content=null;page=-1;accountName=null;
            java.util.Arrays.fill(tabs,null);
        });
        dialog.setOnKeyListener((d,key,e)->{
            if(dialog!=d||page<0||e.getAction()!=KeyEvent.ACTION_DOWN)return false;
            if(key==KeyEvent.KEYCODE_DPAD_RIGHT && tabs[page].hasFocus()){
                if(e.getRepeatCount()==0)focusContent();
                return true;
            }
            if(key==KeyEvent.KEYCODE_DPAD_LEFT && content.hasFocus()){
                View focus=content.findFocus();
                if(focus instanceof EditText && ((EditText)focus).getSelectionStart()>0)return false;
                if(focus!=null && focus.getParent() instanceof LinearLayout
                        && ((LinearLayout)focus.getParent()).getOrientation()==LinearLayout.HORIZONTAL
                        && ((LinearLayout)focus.getParent()).indexOfChild(focus)>0)return false;
                tabs[page].requestFocus();return true;
            }
            if(key==KeyEvent.KEYCODE_BACK){
                if(e.getRepeatCount()==0){
                    if(confirming){account(false);focusContent();}
                    else if(content.hasFocus()) tabs[page].requestFocus();
                    else close();
                }
                return true;
            }
            return false;
        });
        select(start);
        tabs[start].requestFocus();
        dialog.show();
        tabs[start].requestFocus();
        // EditText fields can be added after the initial window was shown.
        dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
    }
    void close(){if(dialog!=null)dialog.dismiss();}

    private void focusContent(){
        for(View v:content.getFocusables(View.FOCUS_FORWARD)){
            if(v!=content && v.requestFocus())return;
        }
    }

    private void paintTab(int i){
        TextView t=tabs[i];
        boolean f=t.hasFocus();
        t.setText(NAMES[i]+(i==UPDATES&&a.updater.available()?"  •":""));
        t.setTextColor(f?a.colors.bg:i==page?a.colors.accent:Main.WHITE);
        t.setBackground(a.bg(f?Main.WHITE:i==page?a.colors.selected:0,10));
    }
    void badge(){if(dialog!=null)paintTab(UPDATES);}

    private void select(int i){
        if(page==i&&!confirming)return;
        page=i;confirming=false;
        for(int j=0;j<tabs.length;j++)paintTab(j);
        a.updater.detach();
        content.removeAllViews();
        if(i==ACCOUNT)account(false);
        else if(i==THEMES)themes();
        else if(i==UPDATES)a.updater.page(content);
        else if(i==SUPPORT)Info.support(a,content);
        else advanced();
    }

    private void heading(String s){
        TextView v=a.label(s,22,Main.WHITE);
        v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        a.add(content,v,0);
    }
    private void note(String s,int margin){a.add(content,a.label(s,14,a.colors.muted),margin);}

    private void account(boolean confirm){
        content.removeAllViews();
        confirming=confirm;
        heading(confirm?"Выйти из Telegram?":"Аккаунт Telegram");
        if(confirm){
            note("Сеанс на этом телевизоре завершится. История просмотра на устройстве будет удалена.",16);
            a.add(content,a.button("Остаться",()->{account(false);focusContent();}),22);
            a.add(content,a.button("Выйти",()->{close();a.logout();}),8);
        }else if(a.signedIn()){
            TextView name=accountName=a.label("Telegram",21,a.colors.accent);
            name.setSingleLine();a.add(content,name,26);
            a.td.send(q("getMe"),user->{
                if(name!=accountName||dialog==null||!a.signedIn())return;
                String full=(user.optString("first_name")+" "+user.optString("last_name")).trim();
                if(!full.isEmpty())name.setText(full);
            });
            note("Сеанс активен на этом телевизоре. Устройствами можно управлять в настройках Telegram на телефоне.",10);
            a.add(content,a.button("Выйти из аккаунта",()->{account(true);focusContent();}),28);
        }else{
            note("Выполните вход в Telegram, чтобы открыть каналы и чаты.",18);
            a.add(content,a.button("К экрану входа",this::close),20);
        }
    }

    private void themes(){
        heading("Оформление");
        note("Тема сохраняется на этом телевизоре.",7);
        for(Palette p:Palette.values()){
            TextView t=a.button("",()->{});
            t.setOnClickListener(v->{
                a.applyTheme(p,root);
                for(int j=0;j<tabs.length;j++)paintTab(j);
                for(int j=2;j<content.getChildCount();j++){
                    TextView row=(TextView)content.getChildAt(j);
                    themeRow(row,Palette.values()[j-2],row.hasFocus());
                }
            });
            t.setOnFocusChangeListener((v,f)->themeRow(t,p,f));
            themeRow(t,p,false);
            a.add(content,t,p.ordinal()==0?16:8);
        }
    }
    private void themeRow(TextView row,Palette p,boolean focused){
        boolean chosen=a.colors==p;
        row.setText(p.title+(chosen?"    ✓":""));
        row.setContentDescription(p.title+(chosen?", выбрана":""));
        row.setTextColor(focused?p.bg:chosen?p.accent:Main.WHITE);
        row.setBackground(a.bg(focused?p.accent:chosen?p.selected:p.panel,10));
        row.setCompoundDrawablePadding(a.px(12));
        android.graphics.drawable.GradientDrawable dot=a.bg(focused?p.bg:p.accent,8);
        dot.setBounds(0,0,a.px(14),a.px(14));
        row.setCompoundDrawables(dot,null,null,null);
    }

    private void advanced(){
        heading("Параметры Telegram API");
        ApiStore store=a.api;
        if(a.signedIn()){
            note(store.manual()?"Используются параметры, введённые вручную.":"Используются параметры приложения.",18);
            note("Чтобы изменить их, выйдите из аккаунта и откройте «Дополнительно» на экране входа.",12);
            a.add(content,a.button("К аккаунту",()->tabs[ACCOUNT].requestFocus()),20);
            return;
        }
        note(store.current()==null?"Введите данные своего приложения с my.telegram.org/apps.":
                "Запасной способ входа. Укажите свою пару с my.telegram.org/apps.",8);
        EditText id=a.field(content,"API ID",InputType.TYPE_CLASS_NUMBER);
        EditText hash=a.field(content,"API Hash",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        a.add(content,a.button("Сохранить и подключить",()->{
            ApiConfig config=ApiConfig.parse(id.getText().toString().trim(),hash.getText().toString().trim());
            if(config==null){a.toast("Проверьте API ID и 32 символа API Hash");return;}
            if(!store.save(config)){a.toast("Телевизор не смог защитить параметры. Данные не сохранены.");return;}
            id.setText("");hash.setText("");close();a.login.reset(false);
        }),12);
        if(store.bundled!=null&&(store.manual()||store.unreadable))
            a.add(content,a.button("Использовать параметры приложения",()->{
                store.clear();close();a.login.reset(false);
            }),7);
    }
}
