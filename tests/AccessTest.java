package tv.nvgh;

import java.util.Arrays;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.security.GeneralSecurityException;
import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.QRCodeReader;
import static tv.nvgh.LoginFlow.*;
import static tv.nvgh.LoginFlow.Screen.*;

public final class AccessTest {
    static void denied(byte[] data,SecretKey key,String context) throws Exception {
        try{ApiConfig.open(data,key,context);throw new AssertionError("Unexpected envelope accepted");}
        catch(GeneralSecurityException expected){}
    }
    static void store() throws Exception {
        String dummy="a".repeat(32);
        ApiConfig local=ApiConfig.parse("7",dummy), built=ApiConfig.parse("8",dummy);
        assert ApiConfig.parse("0",dummy)==null && ApiConfig.parse("2147483648",dummy)==null;
        assert ApiConfig.parse("13",dummy+"1")==null && ApiConfig.parse("13","z".repeat(32))==null;
        assert ApiConfig.choose(local,built)==local && ApiConfig.choose(null,built)==built;
        assert ApiConfig.choose(null,null)==null;
        KeyGenerator g=KeyGenerator.getInstance("AES");g.init(256);
        SecretKey key=g.generateKey();
        byte[] sealed=local.seal(key);
        assert !Arrays.equals(sealed,local.seal(key));
        ApiConfig copy=ApiConfig.open(sealed,key,ApiConfig.DEVICE);
        assert copy.id==7 && copy.hash.equals(dummy);
        denied(sealed,g.generateKey(),ApiConfig.DEVICE);
        denied(sealed,key,ApiConfig.BUILD);
        denied(new byte[0],key,ApiConfig.DEVICE);
        sealed[13]^=1;denied(sealed,key,ApiConfig.DEVICE);
    }
    static void login() throws Exception {
        LoginFlow f=new LoginFlow();
        assert f.next(PARAMS,false)==CONFIG;
        assert f.next(PARAMS,true)==INIT;
        assert f.next(PHONE,true)==REQUEST_QR;
        assert f.next(PHONE,true)==WAIT;
        assert request().getString("@type").equals("requestQrCodeAuthentication");
        assert request().getJSONArray("other_user_ids").length()==0;
        int stale=f.generation();
        assert f.next(QR,true)==SHOW_QR && f.generation()!=stale;
        assert f.next(QR,true)==SHOW_QR;
        assert f.next("authorizationStateWaitPassword",true)==INPUT;
        assert f.next(READY,true)==HOME;
        LoginFlow restored=new LoginFlow();
        assert restored.next(READY,true)==HOME;
        f=new LoginFlow();
        assert f.next(QR,true)==SHOW_QR;
        f.reset(true);assert f.next(QR,true)==WAIT;
        assert f.next("authorizationStateClosing",true)==WAIT;
        assert f.next(CLOSED,true)==RESTART;
        assert f.next(PARAMS,true)==INIT && f.next(PHONE,true)==NUMBER;
        assert f.next("authorizationStateWaitCode",true)==INPUT;
        f.reset(false);assert f.next(CLOSED,true)==RESTART;
        assert f.next(PHONE,true)==REQUEST_QR;
        assert f.next(CLOSED,true)==EXIT;
        assert !LoginCode.valid("tg://login?token=short") && !LoginCode.valid(null);
        assert !LoginCode.valid("https://example.org/") && !LoginCode.valid("tg://login?token="+"x".repeat(44)+"&another=1");
        for(int size:new int[]{244,325,488,976}){
            String fake="tg://login?token="+"DEMO_".repeat(8)+"-_"+size;
            BitMatrix code=LoginCode.matrix(fake,size);
            int[] rgb=new int[size*size];
            for(int y=0;y<size;y++)for(int x=0;x<size;x++)rgb[y*size+x]=code.get(x,y)?0xff000000:0xffffffff;
            Result result=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(size,size,rgb))));
            assert fake.equals(result.getText());
        }
    }
    static double brightness(int c){
        double s=0;
        for(int k=0;k<3;k++){
            double v=((c>>(k*8))&255)/255.;
            s+=(v<=0.04045?v/12.92:Math.pow((v+.055)/1.055,2.4))*new double[]{.0722,.7152,.2126}[k];
        }
        return s;
    }
    static void themes(){
        assert Palette.read("unrecognized")==Palette.GRAPHITE;
        assert Palette.values().length>=3;
        for(Palette p:Palette.values()){
            assert Palette.read(p.name())==p;
            for(Palette next:Palette.values()){
                assert p.translate(p.bg,next)==next.bg;
                assert p.translate(p.accent,next)==next.accent;
                assert p.translate(p.panel,next)==next.panel;
            }
            assert (brightness(p.accent)+.05)/(brightness(p.selected)+.05)>4.5;
            assert (brightness(p.muted)+.05)/(brightness(p.panel)+.05)>4.5;
        }
    }
    public static void main(String[] args)throws Exception{
        store();login();themes();
        System.out.println("OK: QR encoding/rotation, login states, fallback, authenticated config, preferences and contrast");
    }
}
