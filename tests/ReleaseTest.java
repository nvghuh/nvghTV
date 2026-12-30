package tv.nvgh;

import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import org.json.*;

public class ReleaseTest {
    interface Checked { void run() throws Exception; }
    static void reject(Checked action) throws Exception {
        try { action.run(); throw new AssertionError("Unexpected update accepted"); }
        catch (IOException expected) {}
    }
    static byte[] input = {1,2,3,4,5};
    static String digest() throws Exception {
        StringBuilder text=new StringBuilder("sha256:");
        for (byte b : MessageDigest.getInstance("SHA-256").digest(input)) text.append(String.format("%02x",b&255));
        return text.toString();
    }
    public static void main(String[] args) throws Exception {
        String address=Release.PAGE+"/download/v1.1.2/nvghTV.apk";
        JSONObject file=new JSONObject().put("name","nvghTV.apk").put("state","uploaded")
                .put("size",5).put("browser_download_url",address).put("digest",digest());
        JSONObject json=new JSONObject().put("draft",false).put("prerelease",false)
                .put("tag_name","v1.1.2").put("assets",new JSONArray().put(file));
        Release next=Release.parse(json,10000);
        assert next.code==10102 && next.version.equals("1.1.2");
        for(int installed:new int[]{10099,10100,10101})
            assert Release.parse(json,installed).code==10102;
        assert Release.parse(json,10102)==null && Release.parse(json,20100)==null;
        // RC must follow the published version and still accept the stable update.
        for(int installed:new int[]{10000,10099}){
            json.put("tag_name","v1.0.0");
            assert Release.parse(json,installed)==null;
            json.put("tag_name","v1.1.0");
            file.put("browser_download_url",Release.PAGE+"/download/v1.1.0/nvghTV.apk");
            assert Release.parse(json,installed).code==10100;
        }
        assert Release.parse(json,10100)==null;
        file.put("browser_download_url",Release.PAGE+"/download/v1.1.1/nvghTV.apk");
        json.put("tag_name","v1.1.1");
        assert Release.parse(json,10100).code==10101;
        assert Release.parse(json,10101)==null;
        json.put("tag_name","v1.1.2");
        file.put("browser_download_url",address);
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        ArrayList<Integer> counts=new ArrayList<>();
        next.copyVerified(new ByteArrayInputStream(input),data,counts::add);
        assert counts.get(counts.size()-1)==100 && data.size()==5;
        reject(()->next.copyVerified(new ByteArrayInputStream(new byte[5]),data,counts::add));
        reject(()->next.copyVerified(new ByteArrayInputStream(new byte[2]),data,counts::add));
        reject(()->next.copyVerified(new ByteArrayInputStream(new byte[6]),data,counts::add));
        reject(()->Release.parse(json.put("prerelease",true),10000));
        json.put("prerelease",false);
        reject(()->Release.parse(json.put("tag_name","v1.1.2-beta"),10000));
        json.put("tag_name","v1.1.2");
        file.put("browser_download_url","https://example.com/nvghTV.apk");
        reject(()->Release.parse(json,10000));
        file.put("browser_download_url",address).put("digest",JSONObject.NULL);
        reject(()->Release.parse(json,10000));
        file.put("digest",digest()).put("name","nvghTV-personal.apk");
        reject(()->Release.parse(json,10000));
        assert !Release.trusted(new URL("http://github.com/x"));
        assert !Release.trusted(new URL("https://github.com.example.com/x"));
        assert !Release.trusted(new URL("https://github.com@other.example/x"));
        assert Release.trusted(new URL("https://release-assets.githubusercontent.com/download"));
        System.out.println("OK: stable versions, no downgrade, public APK only, HTTPS redirects, digest and size checks");
    }
}
