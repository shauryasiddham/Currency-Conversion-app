# LiteRT-LM uses JNI + reflection (gson) on its config/message classes.
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class app.glint.** { *** Companion; }
-keepclasseswithmembers class app.glint.** { kotlinx.serialization.KSerializer serializer(...); }
-dontwarn org.slf4j.**
# Keep file names + line numbers so crash reports can be mapped back to the source (with mapping.txt).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
# ML Kit finds its parts by creating "ComponentRegistrar" classes by reflection (names listed in the manifest).
# ML Kit's own rule keeps only the class names; in R8 full mode that drops their constructors, the registrars
# are silently skipped, and TextRecognition.getClient() crashes with a NullPointerException. Keep the constructors.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
