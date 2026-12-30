package com.voxmorph.ai.data

data class AudioParameters(
    val pitchSemitones: Float = VoicePreset.SOFT_GIRL.pitchSemitones,
    val formantSmoothness: Float = VoicePreset.SOFT_GIRL.formantSmoothness,
    val noiseSuppression: Float = VoicePreset.SOFT_GIRL.noiseSuppression,
    val micGainDb: Float = VoicePreset.SOFT_GIRL.micGainDb,
    val wetMix: Float = VoicePreset.SOFT_GIRL.wetMix
)

data class TelemetrySnapshot(
    val inputRmsDb: Float = -60f,
    val outputRmsDb: Float = -60f,
    val latencyMs: Float = 0f,
    val xrunCount: Int = 0,
    val sampleRate: Int = 48000,
    val framesPerBurst: Int = 192,
    val usingAAudio: Boolean = false,
    val isEngineRunning: Boolean = false,
    val aiBridgeActive: Boolean = false,
    val cpuTempCelsius: Float? = null,
    val detectedF0Hz: Float = 0f
)

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class RoutingState(
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val shizukuIdentity: String = "",
    val routeMode: RouteMode = RouteMode.MONITOR_HEADSET,
    val diagnosticLog: String = "Shizuku not initialized yet.",
    val pubgPackageDetected: String? = null
)

enum class RouteMode(val code: Int, val label: String) {
    MONITOR_HEADSET(0, "Headset Monitor"),
    BLUETOOTH_SCO(1, "Bluetooth SCO"),
    SPEAKER_LOOPBACK(2, "Speaker Output")
}

data class AiModelState(
    val loaded: Boolean = false,
    val modelName: String = "Built-in Studio DSP",
    val executionProvider: String = "C++ NEON / Oboe",
    val lastInferenceMs: Float = 0f,
    val statusMessage: String = "Using zero-latency native DSP. Optional: import an .onnx RVC-lite model for NNAPI."
)

data class VoxMorphUiState(
    val isServiceRunning: Boolean = false,
    val isConversionEnabled: Boolean = true,
    val isMonitorEnabled: Boolean = true,
    val isOverlayVisible: Boolean = false,
    val activePreset: VoicePreset = VoicePreset.SOFT_GIRL,
    val params: AudioParameters = AudioParameters(),
    val telemetry: TelemetrySnapshot = TelemetrySnapshot(),
    val routing: RoutingState = RoutingState(),
    val aiModel: AiModelState = AiModelState(),
    val hasMicPermission: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val isBatteryUnrestricted: Boolean = false
)
