package tv.nvgh;

import java.util.Collections;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

/** Only encode short-lived links supplied by TDLib. Never log them or create QR files. */
final class LoginCode {
    static boolean valid(String link){
        return link!=null && link.matches("tg://login[?]token=[A-Za-z0-9_-]{16,512}={0,2}");
    }
    static BitMatrix matrix(String link,int size) throws WriterException {
        if(!valid(link))throw new IllegalArgumentException("Invalid Telegram login link");
        return new QRCodeWriter().encode(link,BarcodeFormat.QR_CODE,size,size,
                Collections.singletonMap(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
    }
}
