# PDFBox-Android uses reflection for fonts and filters.
-keep class com.tom_roush.** { *; }
-dontwarn com.tom_roush.**
-dontwarn org.bouncycastle.**
-dontwarn com.gemalto.jp2.**

# ONNX Runtime is called through JNI; keep its Java API intact.
-keep class ai.onnxruntime.** { *; }

# Google sign-in through Credential Manager: the Play services provider is found by class name at runtime.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# The engine reads its word lists and knowledge files as Java resources (paths, not class names): nothing to keep.
# Keep line numbers so crash reports from release builds point at real lines (mapping.txt is kept by CI).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
