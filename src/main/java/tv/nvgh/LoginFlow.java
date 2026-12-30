package tv.nvgh;

import org.json.JSONArray;
import org.json.JSONObject;
import static tv.nvgh.Td.q;

/** QR mode is automatic once per phone-number prompt. Link rotation never restarts TDLib. */
final class LoginFlow {
    static final String PARAMS="authorizationStateWaitTdlibParameters",
            PHONE="authorizationStateWaitPhoneNumber", QR="authorizationStateWaitOtherDeviceConfirmation",
            CLOSED="authorizationStateClosed", READY="authorizationStateReady";
    enum Screen { CONFIG, INIT, REQUEST_QR, SHOW_QR, NUMBER, INPUT, HOME, RESTART, EXIT, WAIT }
    private boolean number,requested,resetting;
    private String previous="";
    private int generation;

    Screen next(String state,boolean configured){
        if(!state.equals(previous)){generation++;requested=false;previous=state;}
        if(CLOSED.equals(state)){
            boolean again=resetting;resetting=false;
            return again?Screen.RESTART:Screen.EXIT;
        }
        if(resetting)return Screen.WAIT;
        if(READY.equals(state))return Screen.HOME;
        if(PARAMS.equals(state))return configured?Screen.INIT:Screen.CONFIG;
        if(QR.equals(state))return Screen.SHOW_QR;
        if(PHONE.equals(state)){
            if(number)return Screen.NUMBER;
            if(requested)return Screen.WAIT;
            requested=true;return Screen.REQUEST_QR;
        }
        if(state.endsWith("LoggingOut")||state.endsWith("Closing"))return Screen.WAIT;
        return Screen.INPUT;
    }
    void reset(boolean phone){
        generation++;number=phone;requested=false;resetting=true;
    }
    void cancelReset(){generation++;resetting=false;requested=false;}
    boolean resetting(){return resetting;}
    int generation(){return generation;}
    static JSONObject request(){return q("requestQrCodeAuthentication","other_user_ids",new JSONArray());}
}
