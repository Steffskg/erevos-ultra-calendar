# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class gr.erevos.calendar.**$$serializer { *; }
-keepclassmembers class gr.erevos.calendar.** { *** Companion; }
-keepclasseswithmembers class gr.erevos.calendar.** { kotlinx.serialization.KSerializer serializer(...); }
-keepclassmembers enum gr.erevos.calendar.** { *; }

# zxing scanner
-keep class com.journeyapps.barcodescanner.** { *; }
-dontwarn com.google.zxing.**
