# Keep Kotlinx Serialization & OkHttp classes
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.slaccounting.shared.models.**$$serializer { *; }
-keepclassmembers class com.slaccounting.shared.models.** { *** Companion; }

