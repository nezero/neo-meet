# kotlinx-serialization: keep the generated serializers of the live results format.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class dev.onemeet.live.**$$serializer { *; }
-keepclassmembers class dev.onemeet.live.** { *** Companion; }
-keepclasseswithmembers class dev.onemeet.live.** { kotlinx.serialization.KSerializer serializer(...); }
# Ktor and coroutines reference JVM classes Android doesn't have; they're never used on Android.
-dontwarn java.lang.management.**
-dontwarn org.slf4j.**
