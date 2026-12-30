# Keep JNI native methods
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Shizuku UserService & AIDL stubs
-keep class com.voxmorph.ai.shizuku.** { *; }
-keep interface com.voxmorph.ai.shizuku.** { *; }
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }

# Keep ONNX Runtime JNI classes
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Keep Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
