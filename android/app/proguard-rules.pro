# --- Magsin ---
-keep class com.magsin.vpn.vpn.** { *; }

# --- libv2ray (gomobile) ---
-keep class libv2ray.** { *; }
-dontwarn libv2ray.**

# go mobile bindings
-keep class go.** { *; }
-dontwarn go.**

# --- Gson DTOs ---
-keep class com.magsin.vpn.data.remote.dto.** { *; }
-keepattributes Signature
-keepattributes *Annotation*

# --- Retrofit ---
-dontwarn retrofit2.**
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# --- OkHttp ---
-dontwarn okhttp3.**
-dontwarn okio.**

# --- Logging ---
# Release builds must not print tunnel or network details to logcat.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}
