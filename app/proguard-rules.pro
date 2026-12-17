# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# --- libxray (gobind / Seq JNI) ---
-keep class go.** { *; }
-keep class libXray.** { *; }
-keep class com.example.xray.** { *; }
-keepclassmembers class libXray.** {
    *;
}
-keepclassmembers class go.Seq {
    *;
}

# --- hevtunnel (TProxyService JNI) ---
-keep class org.amnezia.awg.hevtunnel.** { *; }
-keepclassmembers class org.amnezia.awg.hevtunnel.** {
    *;
}

# --- OkHttp / Moshi / Retrofit (на будущее) ---
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-dontwarn com.squareup.moshi.**
-keepattributes Signature
-keepattributes *Annotation*
-keep class kotlin.Metadata { *; }

# --- Kotlin coroutines ---
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}
-dontwarn kotlinx.**

# --- Compose ---
-dontwarn androidx.compose.**