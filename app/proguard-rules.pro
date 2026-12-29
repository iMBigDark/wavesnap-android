# MediaPipe Tasks Vision, LiteRT & Protobuf reflection/JNI
-keep class com.google.mediapipe.** { *; }
-keep class com.google.ai.edge.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.ai.edge.**

# Tesseract4Android JNI
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-keep class cz.adaptech.tesseract4android.** { *; }

# ML Kit Play Services
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.mlkit.**

# DataStore
-keep class androidx.datastore.** { *; }

# Keep Kotlin coroutines metadata used by reflection
-dontwarn kotlinx.coroutines.**
