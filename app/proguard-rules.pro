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
# Every class goes into one nameless package, and the checks Kotlin adds don't carry parameter and class names along.
-repackageclasses ''
-allowaccessmodification
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
}

# Keep line numbers so crash reports from release builds point at real lines (CI keeps mapping.txt in the private bucket).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
