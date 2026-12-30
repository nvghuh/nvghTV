package tv.nvgh;

import android.app.Dialog;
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
    private final Main a;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final int current;
    final String version;
    private Dialog sheet;
    private TextView status, action, badge;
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

    TextView button() {
        badge=a.button(latest==null?"Обновления":"Обновления  •",this::show);
        return badge;
    }

    void onHome() {
        long age=System.currentTimeMillis()-a.prefs.getLong("updateCheck",0);
        if (latest==null && (age<0 || age>=86400000L)) check();
    }

    void show() {
        if (destroyed || (sheet!=null && sheet.isShowing()))return;
        LinearLayout panel=a.box(false);
        sheet=Info.sheet(a,panel,480);
        a.add(panel,a.label("Обновления",24,Main.WHITE),0);
        a.add(panel,a.label("Установлена nvghTV "+version,15,Main.MINT),10);
        status=a.label(message,16,Main.WHITE);
        a.add(panel,status,16);
        progress=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Main.MINT));
        progress.setMax(100);
        a.add(panel,progress,12);
        action=a.button("",()->{
            if (busy) return;
            if (latest==null) check();
            else if (!downloaded) download();
            else install();
        });
        a.add(panel,action,18);
        a.add(panel,a.button("Закрыть",sheet::dismiss),8);
        a.add(panel,a.label("Установку подтверждает Android. Вход и история просмотра сохранятся.",13,Main.GRAY),14);
        sheet.setOnDismissListener(d->{ if (sheet==d) sheet=null; });
        sheet.show();
        refresh();
        if (!busy)action.requestFocus();
    }

    private void refresh() {
        if (badge!=null) badge.setText(latest==null?"Обновления":"Обновления  •");
        if (sheet==null)return;
        status.setText(message);
        action.setText(latest==null?"Проверить обновления":downloaded?
                "Установить "+latest.version:"Скачать "+latest.version+"   ·   "+(latest.size+1048575)/1048576+" МБ");
        action.setVisibility(busy?View.GONE:View.VISIBLE);
        progress.setVisibility(busy?View.VISIBLE:View.GONE);
        progress.setIndeterminate(latest==null);
    }

    private void check() {
        if (busy || destroyed)return;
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
        progress.setProgress(0);
        refresh();
        worker.execute(()->{
            File apk=UpdateProvider.file(a);
            try {
                latest.download(apk,value->a.runOnUiThread(()->{
                    if (!destroyed && sheet!=null) progress.setProgress(value);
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
        if (!awaitingPermission || destroyed || Build.VERSION.SDK_INT<26) return;
        awaitingPermission=false;
        if (a.getPackageManager().canRequestPackageInstalls() && sheet!=null)install();
        else finish("Установка не разрешена. Вы можете повторить попытку.");
    }

    private void finish(String text){
        busy=false;
        message=text;
        refresh();
        if (sheet!=null)action.requestFocus();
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
        if(sheet!=null)sheet.dismiss();
        worker.shutdownNow();
    }
}
