# OkHttp's optional conscrypt/bouncycastle/openjsse providers are not bundled.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Ktor probes for management beans on the JVM; absent on Android.
-dontwarn java.lang.management.**
-dontwarn io.ktor.util.debug.**

# kotlinx-serialization: keep generated serializer lookups for the catalog models.
-keepclassmembers class app.htp1.shared.** {
    *** Companion;
}
-keepclasseswithmembers class app.htp1.shared.** {
    kotlinx.serialization.KSerializer serializer(...);
}
