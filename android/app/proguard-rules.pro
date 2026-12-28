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

# Keep readable line numbers for crash debugging without leaking local names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
