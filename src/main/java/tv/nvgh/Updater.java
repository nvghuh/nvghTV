package tv.nvgh;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.*;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.*;
import static android.content.pm.PackageManager.*;

final class Updater {
    // Bind updates to the installed build, even if its local settings change.
    private static final boolean PUBLIC_BUILD=BuildConfig.NVGH_WRAP_KEY.isEmpty();
    private final Main a;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final int current;
    final String version;
    private TextView status, action;
    private int percent;
    private boolean busy, destroyed, downloaded, awaitingPermission;
    private Release latest;
    private String message=PUBLIC_BUILD ? "Проверить наличие новой версии на GitHub" :
            "Можно проверить версию на GitHub. Сборка Friends обновляется вручную.";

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

    void detach(){status=action=null;}

    void onHome() {
        if(!PUBLIC_BUILD)return;
        long age=System.currentTimeMillis()-a.prefs.getLong("updateCheck",0);
        if (latest==null && (age<0 || age>=86400000L)) check();
    }

    void page(LinearLayout panel) {
        a.add(panel,a.label("Обновления",22,Main.WHITE),0);
        a.add(panel,a.label("Установлена nvghTV "+version,15,a.colors.accent),10);
        status=a.label(message,16,Main.WHITE);
        a.add(panel,status,16);
        action=a.button("",()->{});
        action.setOnClickListener(v->{
            if (v!=action || busy || destroyed || a.isFinishing()) return;
            if (!PUBLIC_BUILD || latest==null) check();
            else if (!downloaded) download();
            else install();
        });
        a.add(panel,action,18);
        String note=PUBLIC_BUILD ? "Установку подтверждает Android. Вход и история просмотра сохранятся." :
                "Установите APK Friends от автора поверх текущей версии. Для сборки с GitHub нужны свои параметры Telegram API.";
        a.add(panel,a.label(note,13,a.colors.muted),14);
        refresh();
    }

    private void refresh() {
        // Disabling a focused control can synchronously select another TV tab
        // and detach this panel. Gate repeat clicks in the listener instead.
        TextView button=action;
        if (destroyed || button==null) return;
        if (!message.contentEquals(status.getText())) status.setText(message);
        if (button!=action) return;
        String label;
        if (busy) label=latest==null ? "Проверяем…" : "Скачиваем… "+percent+"%";
        else if (latest==null) label="Проверить обновления";
        else if (downloaded) label="Установить "+latest.version;
        else label="Скачать "+latest.version+"   ·   "+(latest.size+1048575)/1048576+" МБ";
        button.setText(label);
    }

    private void check() {
        if (busy || destroyed || a.isFinishing())return;
        busy=true;
        message="Проверяем GitHub…";
        refresh();
        worker.execute(()->{
            try {
                Release found=Release.check(current);
                a.runOnUiThread(()->{
                    if (destroyed || a.isFinishing())return;
                    if (!PUBLIC_BUILD) {
                        // Only compare versions on explicit request. Never offer
                        // the public installer to a bundled-credentials build.
                        finish(found==null ? "На GitHub нет более новой публичной версии." :
                                "На GitHub вышла версия "+found.version+". Для обновления нужен APK Friends от автора.");
                        return;
                    }
                    a.prefs.edit().putLong("updateCheck",System.currentTimeMillis()).apply();
                    latest=found;
                    finish(found==null?"Установлена последняя версия":"Доступна nvghTV "+found.version);
                    if (a.gear!=null) a.gear.refresh();
                    if (a.settings!=null) a.settings.badge();
                });
            }catch (Exception e){error(e);}
        });
    }

    private void download() {
        if (!PUBLIC_BUILD || destroyed || busy || latest==null) return;
        busy=true;
        message="Загрузка обновления…";
        percent=0;
        refresh();
        worker.execute(()->{
            File apk=null;
            try {
                apk=UpdateProvider.file(a);
                latest.download(apk,value->a.runOnUiThread(()->{
                    if (destroyed || !busy) return;
                    percent=value;
                    refresh();
                }));
                verify(apk);
                a.runOnUiThread(()->{
                    if (destroyed)return;
                    downloaded=true;
                    finish("Файл и подпись проверены. Можно установить обновление.");
                });
            }catch(Exception e){if(apk!=null)apk.delete();error(e);}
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
        if (!PUBLIC_BUILD || destroyed || !downloaded || latest==null) return;
        try {
            if (!UpdateProvider.file(a).isFile()) {
                downloaded=false;
                finish("Файл удалён из кэша. Скачайте его снова.");
                return;
            }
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
        if (!PUBLIC_BUILD || !awaitingPermission || destroyed || Build.VERSION.SDK_INT<26) return;
        awaitingPermission=false;
        try {
            if (action!=null && a.getPackageManager().canRequestPackageInstalls()) {install();return;}
        } catch (RuntimeException ignored) {
            // Some TV firmwares do not implement the per-app installer permission.
        }
        finish("Установка не разрешена. Вы можете повторить попытку.");
    }

    private void finish(String text){
        busy=false;
        message=text;
        refresh();
    }

    private void error(Exception e){
        a.runOnUiThread(()->{
            if(destroyed)return;
            String detail=e.getClass()==IOException.class && e.getMessage()!=null ?
                    e.getMessage() : "Проверьте подключение к GitHub и повторите попытку.";
            finish(detail);
        });
    }

    void destroy(){
        destroyed=true;
        detach();
        worker.shutdownNow();
    }
}
