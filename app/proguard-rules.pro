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

# Fix Google Issue #346808608: lifecycle-runtime-compose 2.8.x reflectively calls
# AndroidCompositionLocals_androidKt.getLocalLifecycleOwner() when used with Compose 1.6.x.
-keep class androidx.compose.ui.platform.AndroidCompositionLocals_androidKt {
    public static *** getLocalLifecycleOwner();
}

# Keep Shizuku IPC & manager classes intact
-keep class moe.shizuku.** { *; }

# Keep ViewModel constructor & app entry points
-keep class com.voxmorph.ai.ui.MainViewModel { *; }
-keep class com.voxmorph.ai.VoxMorphApp { *; }
-keep class com.voxmorph.ai.MainActivity { *; }
-keep class com.voxmorph.ai.service.** { *; }
