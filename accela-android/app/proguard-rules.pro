# ACCELA Android — R8 rules (release builds).
# Libraries bring their own rules (kotlinx.serialization, OkHttp, Coil, Compose, Media3).

# The source is public: hiding names would only make crash reports unreadable.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Optional TLS providers OkHttp looks for and Android doesn't have.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
