# Keep kotlinx.serialization serializers for mobile_auth DTOs.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.tingchieh.runnote.auth.**$$serializer { *; }
-keepclassmembers class com.tingchieh.runnote.auth.** {
    *** Companion;
}
-keepclasseswithmembers class com.tingchieh.runnote.auth.** {
    kotlinx.serialization.KSerializer serializer(...);
}
