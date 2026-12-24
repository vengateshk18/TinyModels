# --- LiteRT-LM (JNI) ---
# The native runtime calls back into Java via these classes; stripping or
# renaming them breaks the JNI bindings (UnsatisfiedLinkError / SIGSEGV).
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**

# --- Room ---
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# --- Hilt / Dagger (generated code references originals by name) ---
-keep class dagger.hilt.** { *; }
-keep class javax.annotation.** { *; }
-keepclasseswithmembernames class * { @javax.inject.* <fields>; }
-keepclasseswithmembernames class * { @javax.inject.* <init>(...); }

# --- Coroutines ---
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**

# --- OkHttp ---
-dontwarn okhttp3.**
-dontwarn okio.**

# --- Keep enum values/fields accessed reflectively ---
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
# --- MediaPipe LLM Inference (.task runtime) ---
# AutoValue is a compile-time annotation processor upstream; the annotation
# classes are referenced by MediaPipe's generated builders but are not on the
# runtime classpath. R8 only needs to stop warning about them.
-dontwarn com.google.auto.value.**
# JNI: native code resolves these Java classes/methods by name.
-keep class com.google.mediapipe.** { *; }
-keep interface com.google.mediapipe.** { *; }
# The vision/audio entry points reference MediaPipe framework image classes
# (tasks-core) that this app never calls — the text-LLM path does not need
# them on the classpath.
-dontwarn com.google.mediapipe.framework.**

# --- GGUF (llama.cpp) runtime — local prebuilt AAR ---
# libgguf_lib.so resolves these classes/methods by name (StreamCallback fires
# from C++, GGUFNativeLib declares the natives). The AAR ships consumer rules,
# but for `implementation(files(...))` local AARs they are not reliably
# applied by AGP, so keep them explicitly like the other runtimes above.
-keep class com.dark.gguf_lib.** { *; }
-keep class com.dark.tn_security.** { *; }

# ONNX Runtime runs the image safety check. Its native library resolves these classes by name and the
# AAR has no consumer rules, so without this the check works in debug and fails in a release.
-keep class ai.onnxruntime.** { *; }

# PDFBox names optional parts that are left out: certificate encryption and JPEG 2000 pictures.
-dontwarn org.bouncycastle.**
-dontwarn com.gemalto.jp2.**
