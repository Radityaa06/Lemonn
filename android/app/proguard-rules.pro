# Lemonn for Android R8 / ProGuard rules
# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.

# Keep Kotlinx Serialization metadata used by Navigation 3 keys & models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class org.lemonn.android.** { *; }

# Keep Navigation 3 reflective keys
-keep class org.lemonn.android.*Key { *; }

# ML Kit bundled models
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# Media3 Transformer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Google Mobile Ads (AdMob) + transitive WorkManager / Room database
-keep class com.google.android.gms.ads.** { *; }
-keep public class com.google.android.gms.ads.initialization.InitializationStatus { *; }
-dontwarn com.google.android.gms.ads.**
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.** { *; }
-dontwarn androidx.work.**

# Keep readable line numbers for crash debugging without leaking local names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ZXing & zip4j
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
-keep class net.lingala.zip4j.** { *; }
-dontwarn net.lingala.zip4j.**
