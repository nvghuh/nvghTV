package tv.nvgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.*;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.SecretKeySpec;

final class ApiStore {
    private static final String ALIAS="tv.nvgh.api.v1", DATA="api.v1";
    private final SharedPreferences prefs;
    final ApiConfig bundled;
    private ApiConfig manual;
    boolean unreadable;

    ApiStore(Context context,SharedPreferences prefs){
        this.prefs=prefs;
        bundled=readBundle(context);
        String encoded=prefs.getString(DATA,null);
        if(encoded!=null){
            try{
                manual=ApiConfig.open(Base64.decode(encoded,Base64.NO_WRAP),deviceKey(false),ApiConfig.DEVICE);
            }catch(Exception e){unreadable=true;}
        }else if(prefs.contains("api")){
            // 1.0 stored parameters in plain preferences. Keep its session and migrate in place.
            ApiConfig old=ApiConfig.parse(Integer.toString(prefs.getInt("api",0)),prefs.getString("hash",""));
            if(old!=null && bundled!=null && old.id==bundled.id && old.hash.equals(bundled.hash)) clear();
            else if(old!=null && !save(old)){manual=old;unreadable=true;}
            else if(old==null)clear();
        }
    }

    private static ApiConfig readBundle(Context context){
        // A recoverable client-side envelope is obfuscation, not a server-side secret.
        if(BuildConfig.NVGH_WRAP_KEY.isEmpty())return null;
        try(InputStream in=context.getAssets().open("client.bin")){
            byte[] data=new byte[72];int n=0,r;
            while(n<data.length && (r=in.read(data,n,data.length-n))>0)n+=r;
            byte[] wrap=Base64.decode(BuildConfig.NVGH_WRAP_KEY,Base64.NO_WRAP);
            try{return ApiConfig.open(Arrays.copyOf(data,n),new SecretKeySpec(wrap,"AES"),ApiConfig.BUILD);}
            finally{Arrays.fill(wrap,(byte)0);}
        }catch(Exception e){return null;}
    }

    private static SecretKey deviceKey(boolean create) throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        SecretKey existing=(SecretKey)ks.getKey(ALIAS,null);
        if(existing!=null)return existing;
        if(!create)throw new KeyStoreException();
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setKeySize(256)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    ApiConfig current(){return ApiConfig.choose(manual,bundled);}
    boolean manual(){return manual!=null;}
    boolean save(ApiConfig values){
        try{
            byte[] sealed=values.seal(deviceKey(true));
            String text=Base64.encodeToString(sealed,Base64.NO_WRAP);
            prefs.edit().remove("api").remove("hash").putString(DATA,text).apply();
            manual=values;unreadable=false;
            return true;
        }catch(Exception e){return false;}
    }
    void clear(){
        prefs.edit().remove("api").remove("hash").remove(DATA).apply();
        manual=null;unreadable=false;
    }
}
