# R8 / ProGuard Hardening & Obfuscation Rules for RiskPulse
-repackageclasses 'o'
-allowaccessmodification
-optimizationpasses 5

# Strip sensitive debug logging in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int i(...);
    public static int w(...);
    public static int d(...);
    public static int e(...);
}

# Preserve Room entities, DAOs, and TypeConverters
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keepclassmembers class * {
    @androidx.room.TypeConverter <methods>;
}

# Preserve Kotlin Coroutines & OkHttp
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn okhttp3.**
-dontwarn okio.**
