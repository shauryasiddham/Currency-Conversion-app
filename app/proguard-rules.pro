# LiteRT-LM uses JNI + reflection (gson) on its config/message classes.
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class app.glint.** { *** Companion; }
-keepclasseswithmembers class app.glint.** { kotlinx.serialization.KSerializer serializer(...); }
-dontwarn org.slf4j.**
