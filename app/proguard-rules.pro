# New Smart (SmartTVTuner) R8 / ProGuard rules

# Android components
-keep public class com.example.smarttvtuner.SmartTvApplication { *; }
-keep public class com.example.smarttvtuner.MainActivity { *; }
-keep public class com.example.smarttvtuner.VoiceButtonService { *; }
-keep public class com.example.smarttvtuner.system.BootLaunchReceiver { *; }
-keep public class com.example.smarttvtuner.system.PackageChangeReceiver { *; }

# Dadb (local ADB protocol) & Okio/Kotlin
-keep class dadb.** { *; }
-dontwarn dadb.**
-dontwarn okio.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# NanoHTTPD embedded local web server
-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**

# ZXing QR encoder
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# Media3 / ExoPlayer HLS
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Coil image loader
-keep class coil.** { *; }
-dontwarn coil.**

# Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**
