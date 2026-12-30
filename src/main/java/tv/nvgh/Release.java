package tv.nvgh;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Locale;
import java.util.regex.*;
import org.json.*;

/** Only a stable, public Release from the configured repository can supply an APK. */
final class Release {
    static final String REPO = "nvghuh/nvghTV";
    static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    static final String PAGE = "https://github.com/" + REPO + "/releases";
    private static final long MAX_SIZE = 128L*1024*1024;
    private static final Pattern TAG = Pattern.compile("v(0|[1-9][0-9]{0,3})\\.(0|[1-9][0-9]?)\\.(0|[1-9][0-9]?)");
    final String version, url, sha;
    final int code;
    final long size;

    private Release(String tag, int code, String url, String sha, long size) {
        this.version = tag.substring(1);
        this.code = code;
        this.url = url;
        this.sha = sha;
        this.size = size;
    }

    static Release parse(JSONObject json, int installed) throws IOException {
        if (json.optBoolean("draft",true) || json.optBoolean("prerelease",true))
            throw new IOException("Ожидается стабильный релиз");
        String tag = json.optString("tag_name");
        Matcher m = TAG.matcher(tag);
        if (!m.matches()) throw new IOException("Неизвестный формат версии");
        int code = Integer.parseInt(m.group(1))*10000 + Integer.parseInt(m.group(2))*100 + Integer.parseInt(m.group(3));
        if (installed >= code) return null;
        JSONArray assets = json.optJSONArray("assets");
        String expected = PAGE + "/download/" + tag + "/nvghTV.apk";
        for (int i=0; assets!=null && i<assets.length(); i++) {
            JSONObject item = assets.optJSONObject(i);
            if (item == null || !"nvghTV.apk".equals(item.optString("name"))) continue;
            String digest = item.optString("digest");
            long size = item.optLong("size");
            if (!expected.equals(item.optString("browser_download_url"))
                    || !"uploaded".equals(item.optString("state")) || size<=0 || size>MAX_SIZE
                    || !digest.matches("sha256:[0-9a-fA-F]{64}"))
                throw new IOException("Не удалось проверить данные APK на GitHub");
            return new Release(tag,code,expected,digest.substring(7),size);
        }
        throw new IOException("В релизе отсутствует nvghTV.apk");
    }

    static boolean trusted(URL url) {
        if (!"https".equals(url.getProtocol()) || url.getUserInfo()!=null
                || (url.getPort()!=-1 && url.getPort()!=443)) return false;
        String host=url.getHost().toLowerCase(Locale.ROOT);
        return host.equals("github.com") || host.equals("release-assets.githubusercontent.com")
                || host.equals("objects.githubusercontent.com") || host.equals("api.github.com");
    }

    private static HttpURLConnection connect(String address) throws IOException {
        URL url=new URL(address);
        for (int i=0; i<6; i++) {
            if (!trusted(url)) throw new IOException("Недопустимый адрес обновления");
            HttpURLConnection c=(HttpURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(12000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent","nvghTV-Android");
            c.setRequestProperty("Accept-Encoding","identity");
            try {
                int status=c.getResponseCode();
                if (status==200) return c;
                String next=c.getHeaderField("Location");
                if (status>=300 && status<=399 && next!=null) url=new URL(url,next);
                else if (status==403 || status==429) throw new IOException("GitHub ограничил запросы. Попробуйте позже");
                else throw new IOException("GitHub недоступен (HTTP "+status+")");
            } catch (IOException e) {
                c.disconnect();
                throw e;
            }
            c.disconnect();
        }
        throw new IOException("Слишком много перенаправлений");
    }

    static Release check(int installed) throws IOException {
        HttpURLConnection c=connect(API);
        try (InputStream input=c.getInputStream(); ByteArrayOutputStream body=new ByteArrayOutputStream()) {
            byte[] data=new byte[8192];
            int n;
            while ((n=input.read(data))!=-1) {
                if (body.size()+n>1024*1024) throw new IOException("Слишком большой ответ GitHub");
                body.write(data,0,n);
            }
            return parse(new JSONObject(new String(body.toByteArray(),StandardCharsets.UTF_8)),installed);
        } catch (JSONException e) {
            throw new IOException("Некорректный ответ GitHub");
        } finally { c.disconnect(); }
    }

    interface Progress { void percent(int value); }
    void download(File file, Progress progress) throws IOException {
        HttpURLConnection c=connect(url);
        try (InputStream in=c.getInputStream(); OutputStream out=new FileOutputStream(file)) {
            copyVerified(in,out,progress);
        } finally { c.disconnect(); }
    }

    void copyVerified(InputStream in,OutputStream out,Progress progress) throws IOException {
        MessageDigest hash;
        try { hash=MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        byte[] chunk=new byte[65536];
        int n, last=-1;
        long bytes=0;
        while ((n=in.read(chunk))!=-1) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            bytes+=n;
            if (bytes>size) throw new IOException("Размер APK не совпадает");
            out.write(chunk,0,n);
            hash.update(chunk,0,n);
            int pct=(int)(100*bytes/size);
            if (last!=pct) { last=pct; progress.percent(pct); }
        }
        StringBuilder actual=new StringBuilder();
        for (byte b : hash.digest()) actual.append(String.format(Locale.ROOT,"%02x",b&255));
        if (bytes!=size || !sha.equalsIgnoreCase(actual.toString()))
            throw new IOException("Файл повреждён. Повторите загрузку");
    }
}
