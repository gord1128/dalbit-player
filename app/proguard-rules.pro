# JNI: NativeMpv's external methods are bound by static symbols in
# app/src/main/cpp/dalbit_mpv.cpp (Java_app_dalbit_player_playback_NativeMpv_native*).
# There is no FindClass/GetMethodID reverse lookup in native code.
-keep class app.dalbit.player.playback.NativeMpv {
    native <methods>;
}

# smbj (SMB) + mbassador event bus + Bouncy Castle rely on annotations, reflection
# and algorithm-name lookups at runtime.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class com.hierynomus.** {
    @net.engio.mbassy.listener.Handler <methods>;
}
-keep class com.hierynomus.msfscc.fileinformation.** { *; }
-keep class * implements com.hierynomus.protocol.commons.EnumWithValue {
    public static **[] values();
}
-keep class com.hierynomus.security.bc.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
# mbassador instantiates its handler invocation, dispatcher and subscription
# classes through reflective constructor lookups (seen on device: the stripped
# ReflectiveHandlerInvocation(SubscriptionContext) constructor broke SMB setup).
-keep class net.engio.mbassy.** { *; }

# Optional desktop JDK / logger references that do not exist on Android.
-dontwarn org.slf4j.**
-dontwarn org.bouncycastle.**
-dontwarn com.hierynomus.**
-dontwarn net.engio.mbassy.**
-dontwarn javax.security.auth.kerberos.**
-dontwarn org.ietf.jgss.**

# Enum constant names are persisted as strings in SharedPreferences
# ("playback-library-v1", PlaybackLibrary.kt; saved folders, SmbServers.kt)
# and restored by name.
# Preserve the names so saved settings survive obfuscation and app upgrades,
# and keep values()/valueOf() so R8 does not unbox these enums.
-keepnames class app.dalbit.player.playback.VideoFit { *; }
-keepclassmembers class app.dalbit.player.playback.VideoFit {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepnames class app.dalbit.player.playback.SubtitleEncoding { *; }
-keepclassmembers class app.dalbit.player.playback.SubtitleEncoding {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepnames class app.dalbit.player.data.FolderProtocol { *; }
-keepclassmembers class app.dalbit.player.data.FolderProtocol {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
