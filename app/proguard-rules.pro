# Shrink and optimize only; host and generated class names stay readable.
-dontobfuscate

# libxposed loads this class by name from META-INF/xposed/java_init.list.
-keep class io.github.zhushao233.mibandoplusbridge.fly.hook.EntryPoint { *; }

# OwnershipController launches this class through app_process, so R8 must keep its entry point.
-keep class io.github.zhushao233.mibandoplusbridge.fly.service.RootStartupGrant {
    public static void main(java.lang.String[]);
}

# Host hooks use reflection on host classes; keep signatures and annotations readable.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,SourceFile,LineNumberTable

# BouncyCastle is used through its low-level cipher API only; keep its crypto core.
-keep class org.bouncycastle.crypto.** { *; }
-dontwarn org.bouncycastle.**

# Protobuf lite resolves message fields by the names embedded in MessageInfo.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
}
