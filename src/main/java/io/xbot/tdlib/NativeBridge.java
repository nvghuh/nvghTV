package io.xbot.tdlib;
public final class NativeBridge {
    static { System.loadLibrary("tdjsonjava"); }
    public interface LogMessageHandler { void onLogMessage(int level,String message); }
    public static native int nativeCreateClientId();
    public static native void nativeSend(int clientId,String request);
    public static native String nativeReceive(double timeout);
    public static native String nativeExecute(String request);
    public static native void nativeSetLogMessageHandler(int level,LogMessageHandler handler);
}
