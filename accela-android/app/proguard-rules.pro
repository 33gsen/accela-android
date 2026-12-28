# ACCELA Android — R8 rules (release builds).
# Minification is disabled in the skeleton (see app/build.gradle.kts). When enabling it,
# keep kotlinx.serialization models and OkHttp/Coil reflection entry points.

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.tachibanalabs.accela.** {
    *** Companion;
}
-keepclasseswithmembers class com.tachibanalabs.accela.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Coil 3
-dontwarn coil3.**
