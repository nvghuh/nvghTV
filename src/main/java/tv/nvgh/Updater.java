package tv.nvgh;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.*;
import static android.content.pm.PackageManager.*;

final class Updater {
    // Bind updates to the installed build, even if its local settings change.
    private static final boolean PUBLIC_UPDATES=BuildConfig.NVGH_WRAP_KEY.isEmpty();
    private final Main a;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final int current;
    final String version;
    private TextView status, action;
    private int percent;
    private ProgressBar progress;
    private boolean busy, destroyed, downloaded, awaitingPermission;
    private Release latest;
    private String message="Проверить наличие новой версии на GitHub";

    Updater(Main a) {
        this.a=a;
        try {
            PackageInfo app=a.getPackageManager().getPackageInfo(a.getPackageName(),0);
            version=app.versionName;
            current=app.versionCode;
        }catch(NameNotFoundException e){throw new IllegalStateException(e);}
        UpdateProvider.file(a).delete();
    }

    boolean available(){return latest!=null;}

    void detach(){status=action=null;progress=null;}

    void onHome() {
        if(!PUBLIC_UPDATES)return;
        long age=System.currentTimeMillis()-a.prefs.getLong("updateCheck",0);
        if (latest==null && (age<0 || age>=86400000L)) check();
    }

    void page(LinearLayout panel) {
        a.add(panel,a.label("Обновления",22,Main.WHITE),0);
        a.add(panel,a.label("Установлена nvghTV "+version,15,a.colors.accent),10);
        if(!PUBLIC_UPDATES){
            a.add(panel,a.label("Обновление вручную",18,a.colors.accent),22);
            a.add(panel,a.label("Для этой сборки нужен новый APK от автора. Установите его поверх текущей версии, чтобы сохранить вход и историю просмотра.",15,Main.WHITE),12);
            a.add(panel,a.label("Версия с GitHub требует собственные параметры Telegram API.",14,a.colors.muted),18);
            return;
        }
        status=a.label(message,16,Main.WHITE);
        a.add(panel,status,16);
        progress=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(a.colors.accent));
        progress.setMax(100);
        a.add(panel,progress,12);
        action=a.button("",()->{
            if (busy) return;
            if (latest==null) check();
            else if (!downloaded) download();
            else install();
        });
        a.add(panel,action,18);
        a.add(panel,a.label("Установку подтверждает Android. Вход и история просмотра сохранятся.",13,a.colors.muted),14);
        refresh();
    }

    private void refresh() {
        if (a.gear!=null) a.gear.refresh();
        if (a.settings!=null) a.settings.badge();
        if (action==null)return;
        status.setText(message);
        action.setText(latest==null?"Проверить обновления":downloaded?
                "Установить "+latest.version:"Скачать "+latest.version+"   ·   "+(latest.size+1048575)/1048576+" МБ");
        action.setEnabled(!busy);
        if(busy) action.setText(latest==null?"Проверяем…":"Скачиваем…");
        progress.setVisibility(busy?View.VISIBLE:View.GONE);
        progress.setIndeterminate(latest==null);
        if(latest!=null)progress.setProgress(percent);
    }

    private void check() {
        if (!PUBLIC_UPDATES || busy || destroyed)return;
        busy=true;
        message="Проверяем GitHub…";
        refresh();
        worker.execute(()->{
            try {
                Release found=Release.check(current);
                a.runOnUiThread(()->{
                    if (destroyed)return;
                    a.prefs.edit().putLong("updateCheck",System.currentTimeMillis()).apply();
                    latest=found;
                    finish(found==null?"Установлена последняя версия":"Доступна nvghTV "+found.version);
                });
            }catch (Exception e){error(e);}
        });
    }

    private void download() {
        busy=true;
        message="Загрузка обновления…";
        percent=0;
        refresh();
        worker.execute(()->{
            File apk=UpdateProvider.file(a);
            try {
                latest.download(apk,value->a.runOnUiThread(()->{
                    percent=value;
                    if (!destroyed && progress!=null) progress.setProgress(value);
                }));
                verify(apk);
                a.runOnUiThread(()->{
                    if (destroyed)return;
                    downloaded=true;
                    finish("Файл и подпись проверены. Можно установить обновление.");
                });
            }catch(Exception e){apk.delete();error(e);}
        });
    }

    private static Signature[] signers(PackageInfo info) {
        if(Build.VERSION.SDK_INT>=28)
            return info.signingInfo==null ? null : info.signingInfo.getApkContentsSigners();
        return info.signatures;
    }

    private void verify(File apk) throws IOException,NameNotFoundException {
        int flags=Build.VERSION.SDK_INT>=28?GET_SIGNING_CERTIFICATES:GET_SIGNATURES;
        PackageManager pm=a.getPackageManager();
        PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
        if(candidate==null || !a.getPackageName().equals(candidate.packageName)
                || candidate.versionCode!=latest.code || candidate.versionCode<=current
                || !latest.version.equals(candidate.versionName))
            throw new IOException("Неверное приложение или версия APK");
        Signature[] installed=signers(pm.getPackageInfo(a.getPackageName(),flags));
        if(installed==null || installed.length==0 || !Arrays.equals(installed,signers(candidate)))
            throw new IOException("Подпись APK отличается. Установка отменена");
    }

    private void install() {
        if (!UpdateProvider.file(a).isFile()) {
            downloaded=false;
            finish("Файл удалён из кэша. Скачайте его снова.");
            return;
        }
        try {
            if(Build.VERSION.SDK_INT>=26 && !a.getPackageManager().canRequestPackageInstalls()){
                awaitingPermission=true;
                message="Разрешите установку из nvghTV и вернитесь к приложению.";
                refresh();
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:"+a.getPackageName())));
                return;
            }
            Intent install=new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateProvider.URI, UpdateProvider.MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(install);
        }catch(RuntimeException e){
            awaitingPermission=false;
            finish("Проверьте разрешение на установку из nvghTV в настройках безопасности телевизора.");
        }
    }

    void resume() {
        if (!PUBLIC_UPDATES || !awaitingPermission || destroyed || Build.VERSION.SDK_INT<26) return;
        awaitingPermission=false;
        if (a.getPackageManager().canRequestPackageInstalls() && action!=null)install();
        else finish("Установка не разрешена. Вы можете повторить попытку.");
    }

    private void finish(String text){
        busy=false;
        message=text;
        refresh();
    }

    private void error(Exception e){
        a.runOnUiThread(()->{
            if(destroyed)return;
            String detail=e.getClass()==IOException.class ? e.getMessage() : "Проверьте подключение к GitHub и повторите попытку.";
            finish(detail);
        });
    }

    void destroy(){
        destroyed=true;
        detach();
        worker.shutdownNow();
    }
}
