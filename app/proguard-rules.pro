# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.orderlist.ai.**$$serializer { *; }
-keepclassmembers class com.orderlist.ai.** { *** Companion; }
-keepclasseswithmembers class com.orderlist.ai.** { kotlinx.serialization.KSerializer serializer(...); }

# FastExcel / opczip
-dontwarn org.dhatim.fastexcel.**
-dontwarn com.github.rzymek.opczip.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
