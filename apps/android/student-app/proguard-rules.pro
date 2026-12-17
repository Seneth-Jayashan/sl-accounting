# Keep Kotlinx Serialization & OkHttp classes
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.slaccounting.shared.models.**$$serializer { *; }
-keepclassmembers class com.slaccounting.shared.models.** { *** Companion; }

# Ignore compile-time annotations referenced by Tink / security-crypto & OkHttp
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

