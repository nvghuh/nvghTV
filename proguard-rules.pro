# Android entry points and the JNI contract keep their original names.
-keep public class tv.nvgh.Main { public <init>(); }
-keep public class tv.nvgh.UpdateProvider { public <init>(); }
-keep class io.xbot.tdlib.NativeBridge { *; }
-keep interface io.xbot.tdlib.NativeBridge$LogMessageHandler { *; }
-keepattributes InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile
