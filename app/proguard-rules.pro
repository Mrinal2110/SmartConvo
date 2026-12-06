# PDFBox-Android uses reflection for fonts and filters.
-keep class com.tom_roush.** { *; }
-dontwarn com.tom_roush.**
-dontwarn org.bouncycastle.**
-dontwarn com.gemalto.jp2.**

# ONNX Runtime is called through JNI; keep its Java API intact.
-keep class ai.onnxruntime.** { *; }
