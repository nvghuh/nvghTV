package tv.nvgh;

import android.graphics.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import com.google.zxing.common.BitMatrix;
import org.json.JSONObject;
import static tv.nvgh.Td.*;

final class Login {
    private final Main a;
    private final LoginFlow flow=new LoginFlow();
    private ImageView qr;
    private TextView qrNote;
    private boolean starting,submitting;

    Login(Main a){this.a=a;}

    private boolean active(Td client,int generation){
        return client==a.td && !a.isFinishing() && !a.isDestroyed() && generation==flow.generation();
    }
    void state(JSONObject state){
        String kind=type(state);
        LoginFlow.Screen screen=flow.next(kind,a.api.current()!=null);
        if(screen!=LoginFlow.Screen.SHOW_QR)forgetQr();
        if(screen!=LoginFlow.Screen.INIT)starting=false;
        submitting=false;
        if(screen==LoginFlow.Screen.HOME){
            a.settings.close();
            a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            a.names.clear();a.home();return;
        }
        a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        switch(screen){
            case CONFIG: configuration();break;
            case INIT:
                if(!starting)initialize(a.api.current());
                break;
            case REQUEST_QR: requestCode();break;
            case SHOW_QR: showCode(state.optString("link"));break;
            case NUMBER: input("Номер телефона","setAuthenticationPhoneNumber","phone_number",InputType.TYPE_CLASS_PHONE);break;
            case INPUT:
                switch(kind){
                    case "authorizationStateWaitCode": input("Код подтверждения","checkAuthenticationCode","code",2);break;
                    case "authorizationStateWaitPassword": input("Облачный пароль","checkAuthenticationPassword","password",129);break;
                    case "authorizationStateWaitEmailAddress": input("Электронная почта","setAuthenticationEmailAddress","email_address",33);break;
                    case "authorizationStateWaitEmailCode": input("Код из письма","checkAuthenticationEmailCode","code",2);break;
                    default: problem("Завершите вход в официальном приложении Telegram.");break;
                }
                break;
            case RESTART: a.connect();break;
            case EXIT:
                LinearLayout form=form("Сеанс завершён","Войдите снова, чтобы открыть свою видеотеку.");
                TextView again=a.button("Войти в Telegram",()->{flow.reset(false);state(a.td.state);});
                a.add(form,again,20);again.requestFocus();break;
            case WAIT: waiting("Подключаем Telegram…");break;
        }
    }

    void reset(boolean phone){
        if(flow.resetting()||a.signedIn())return;
        forgetQr();flow.reset(phone);starting=false;submitting=false;
        waiting("Подключаем Telegram…");
        Td client=a.td;
        if(LoginFlow.CLOSED.equals(type(client.state))){state(client.state);return;}
        int token=flow.generation();
        client.send(q("close"),r->{
            if(active(client,token)&&"error".equals(type(r))){
                flow.cancelReset();problem("Не удалось переключить способ входа.");
            }
        });
    }

    private void initialize(ApiConfig config){
        starting=true;
        waiting("Подключаем Telegram…");
        Td client=a.td;
        int token=flow.generation();
        client.send(q("setTdlibParameters","database_directory",a.getFilesDir()+"/account",
            "files_directory",a.getCacheDir()+"/media","use_file_database",true,
            "use_chat_info_database",true,"use_message_database",true,
            "api_id",config.id,"api_hash",config.hash,"system_language_code","ru","device_model","Android TV",
            "system_version",android.os.Build.VERSION.RELEASE,"application_version",a.updater.version),r->{
            if(!active(client,token))return;
            if("error".equals(type(r))){starting=false;problem("Проверьте сеть и параметры Telegram API.");}
        });
    }

    private LinearLayout shell(){
        LinearLayout root=a.box(false);root.setBackgroundColor(a.colors.bg);
        a.pad(root,36,22);
        LinearLayout header=a.box(true);header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(a.brand(21),new LinearLayout.LayoutParams(0,-1,1));
        a.gear=new Gear(a);header.addView(a.gear,a.px(40),a.px(40));
        root.addView(header,-1,a.px(44));
        LinearLayout middle=a.box(true);middle.setGravity(Gravity.CENTER);
        root.addView(middle,new LinearLayout.LayoutParams(-1,0,1));
        TextView foot=a.label("Неофициальное приложение для Android TV   ·   Использует Telegram API",13,a.colors.muted);
        foot.setGravity(Gravity.CENTER);
        root.addView(foot,-1,a.px(24));
        a.setContentView(root);
        return middle;
    }
    private LinearLayout form(String heading,String body){
        LinearLayout middle=shell(),form=a.box(false);
        form.setBackground(a.bg(a.colors.surface,20));a.pad(form,25,24);
        middle.addView(form,a.px(446),-2);
        TextView h=a.label(heading,24,Main.WHITE);h.setTypeface(Typeface.DEFAULT_BOLD);
        a.add(form,h,0);
        if(!body.isEmpty())a.add(form,a.label(body,15,a.colors.muted),12);
        return form;
    }

    private void waiting(String message){
        LinearLayout middle=shell();middle.addView(a.label(message,21,Main.WHITE));
    }
    private TextView advanced(){
        return a.button("Дополнительно",()->a.settings.open(Preferences.ADVANCED));
    }
    private void configuration(){
        LinearLayout box=form("Подключить Telegram",a.api.unreadable?
                "Не удалось открыть сохранённые параметры. Введите их заново в дополнительных настройках.":
                "В этой сборке нет параметров приложения. Укажите свои API ID и API Hash в дополнительных настройках.");
        TextView settings=advanced();a.add(box,settings,22);settings.requestFocus();
    }
    private void problem(String message){
        forgetQr();
        LinearLayout f=form("Не удалось войти",message);
        TextView again=a.button("Повторить вход по QR-коду",()->reset(false));
        a.add(f,again,18);
        a.add(f,a.button("Войти по номеру телефона",()->reset(true)),7);
        a.add(f,advanced(),7);again.requestFocus();
    }
    private void requestCode(){
        waiting("Готовим QR-код…");
        Td client=a.td;int token=flow.generation();
        client.send(LoginFlow.request(),r->{
            if(!active(client,token))return;
            if("error".equals(type(r)))problem("QR-код недоступен. Проверьте подключение или войдите по номеру.");
        });
    }

    private void showCode(String link){
        if(!LoginCode.valid(link)){problem("Telegram не прислал действующий QR-код.");return;}
        if(qr==null){
            LinearLayout middle=shell(),left=a.box(false),right=a.box(false);
            middle.addView(left,a.px(424),-2);
            middle.addView(new View(a),a.px(44),1);
            middle.addView(right,a.px(252),-2);
            TextView title=a.label("Вход в Telegram",32,Main.WHITE);title.setTypeface(Typeface.DEFAULT_BOLD);
            a.add(left,title,0);
            a.add(left,a.label("Откройте Telegram на телефоне",18,Main.WHITE),22);
            a.add(left,a.label("Настройки  →  Устройства  →  Подключить устройство",15,a.colors.accent),8);
            a.add(left,a.label("Направьте камеру на код и подтвердите вход. Если потребуется, введите облачный пароль.",15,a.colors.muted),12);
            TextView phone=a.button("Войти по номеру телефона",()->reset(true));
            a.add(left,phone,26);a.add(left,advanced(),8);
            qr=new ImageView(a);
            qr.setBackground(a.bg(Color.WHITE,16));
            qr.setScaleType(ImageView.ScaleType.CENTER);
            qr.setContentDescription("QR-код входа в Telegram");
            qr.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            qr.setSaveEnabled(false);
            right.addView(qr,a.px(252),a.px(252));
            qrNote=a.label("Код обновляется автоматически",13,a.colors.muted);
            qrNote.setGravity(Gravity.CENTER);
            a.add(right,qrNote,12);
            phone.requestFocus();
        }
        try{
            int n=a.px(244);
            BitMatrix matrix=LoginCode.matrix(link,n);
            Bitmap code=Bitmap.createBitmap(n,n,Bitmap.Config.RGB_565);
            int[] line=new int[n];
            for(int y=0;y<n;y++){
                for(int x=0;x<n;x++)line[x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
                code.setPixels(line,0,n,0,y,n,1);
            }
            qr.setImageBitmap(code);
        }catch(Exception e){problem("Не удалось показать QR-код.");}
    }
    void forgetQr(){
        if(qr!=null)qr.setImageDrawable(null);
        qr=null;qrNote=null;
    }
    private void input(String prompt,String method,String key,int kind){
        boolean phone=key.equals("phone_number"),password=key.equals("password");
        String note=phone?"Введите номер с кодом страны.":password?
                "Включена двухэтапная аутентификация. Введите пароль своего аккаунта Telegram.":
                key.equals("email_address")?"Укажите адрес электронной почты.":
                method.equals("checkAuthenticationEmailCode")?"Введите код, который пришёл на почту.":"Введите код, полученный от Telegram.";
        LinearLayout box=form(prompt,note);
        EditText field=a.field(box,phone?"+…":prompt,kind);
        TextView button=a.button("Продолжить",()->{
            String value=field.getText().toString();
            if(!password)value=value.trim();
            if(value.isEmpty()||submitting)return;
            submitting=true;
            Td client=a.td;int token=flow.generation();
            client.send(q(method,key,method.equals("checkAuthenticationEmailCode")?
                    q("emailAddressAuthenticationCode","code",value):value),r->{
                if(!active(client,token))return;
                submitting=false;
                if("error".equals(type(r)))a.toast("Не удалось войти. Проверьте данные и подключение.");
            });
        });
        a.add(box,button,14);
        a.add(box,a.button("Вернуться к QR-коду",()->reset(false)),8);
        if(phone)a.add(box,advanced(),8);
        field.requestFocus();
    }
}
