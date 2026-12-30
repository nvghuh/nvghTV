package tv.nvgh;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Format shared by the build envelope and device storage, with distinct keys and contexts. */
final class ApiConfig {
    static final String BUILD = "tv.nvgh/build/v1";
    static final String DEVICE = "tv.nvgh/device/v1";
    final int id;
    final String hash;

    private ApiConfig(int id,String hash){this.id=id;this.hash=hash;}
    static ApiConfig parse(String id,String hash){
        if(id==null||hash==null||!id.matches("[1-9][0-9]{0,9}")||!hash.matches("[0-9a-fA-F]{32}"))return null;
        try{return new ApiConfig(Integer.parseInt(id),hash);}
        catch(NumberFormatException e){return null;}
    }
    static ApiConfig choose(ApiConfig manual,ApiConfig bundled){
        return manual!=null?manual:bundled;
    }
    byte[] seal(SecretKey key) throws GeneralSecurityException {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key);
        c.updateAAD(DEVICE.getBytes(StandardCharsets.US_ASCII));
        byte[] iv=c.getIV(), raw=(id+"\n"+hash).getBytes(StandardCharsets.US_ASCII);
        try{
            if(iv.length!=12)throw new GeneralSecurityException();
            byte[] data=c.doFinal(raw);
            byte[] result=Arrays.copyOf(iv,iv.length+data.length);
            System.arraycopy(data,0,result,iv.length,data.length);
            return result;
        }finally{Arrays.fill(raw,(byte)0);}
    }
    static ApiConfig open(byte[] data,SecretKey key,String context) throws GeneralSecurityException {
        if(data.length<62||data.length>71)throw new GeneralSecurityException();
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,data,0,12));
        c.updateAAD(context.getBytes(StandardCharsets.US_ASCII));
        byte[] raw=c.doFinal(data,12,data.length-12);
        try{
            String[] parts=new String(raw,StandardCharsets.US_ASCII).split("\n",-1);
            ApiConfig result=parts.length==2?parse(parts[0],parts[1]):null;
            if(result==null)throw new GeneralSecurityException();
            return result;
        }finally{Arrays.fill(raw,(byte)0);}
    }
}
