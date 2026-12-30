package com.voxmorph.ai.audio

import com.voxmorph.ai.data.AudioParameters
import com.voxmorph.ai.data.TelemetrySnapshot

/**
 * Thin Kotlin JNI facade over the native C++ Oboe ultra-low latency engine (`libvoxmorph_audio.so`).
 */
object NativeAudioEngine {

    init {
        System.loadLibrary("voxmorph_audio")
    }

    private external fun nativeStart(sampleRate: Int, monitorOutput: Boolean): Boolean
    private external fun nativeStop()
    private external fun nativeSetConversionEnabled(enabled: Boolean)
    private external fun nativeSetMonitorOutput(enabled: Boolean)
    private external fun nativeSetAiBridgeEnabled(enabled: Boolean)
    private external fun nativeSetParameters(
        pitchSemitones: Float,
        formantSmoothness: Float,
        noiseSuppression: Float,
        micGainDb: Float,
        wetMix: Float
    )

    private external fun nativePullPreprocessedPcm(outArray: FloatArray, maxFrames: Int): Int
    private external fun nativePushAiConvertedPcm(inArray: FloatArray, frameCount: Int): Int
    private external fun nativeGetTelemetry(): FloatArray

    fun start(sampleRate: Int = 48000, monitorOutput: Boolean = true): Boolean =
        nativeStart(sampleRate, monitorOutput)

    fun stop() = nativeStop()

    fun setConversionEnabled(enabled: Boolean) = nativeSetConversionEnabled(enabled)

    fun setMonitorOutput(enabled: Boolean) = nativeSetMonitorOutput(enabled)

    fun setAiBridgeEnabled(enabled: Boolean) = nativeSetAiBridgeEnabled(enabled)

    fun applyParameters(params: AudioParameters) {
        nativeSetParameters(
            pitchSemitones = params.pitchSemitones,
            formantSmoothness = params.formantSmoothness,
            noiseSuppression = params.noiseSuppression,
            micGainDb = params.micGainDb,
            wetMix = params.wetMix
        )
    }

    fun pullPreprocessedPcm(outBuffer: FloatArray, maxFrames: Int = outBuffer.size): Int =
        nativePullPreprocessedPcm(outBuffer, maxFrames)

    fun pushAiConvertedPcm(inBuffer: FloatArray, frameCount: Int): Int =
        nativePushAiConvertedPcm(inBuffer, frameCount)

    fun readTelemetry(cpuTempC: Float? = null, detectedF0Hz: Float = 0f): TelemetrySnapshot {
        val raw = nativeGetTelemetry()
        if (raw.size < 9) return TelemetrySnapshot(cpuTempCelsius = cpuTempC)
        return TelemetrySnapshot(
            inputRmsDb = raw[0],
            outputRmsDb = raw[1],
            latencyMs = raw[2],
            xrunCount = raw[3].toInt(),
            sampleRate = raw[4].toInt(),
            framesPerBurst = raw[5].toInt(),
            usingAAudio = raw[6] > 0.5f,
            isEngineRunning = raw[7] > 0.5f,
            aiBridgeActive = raw[8] > 0.5f,
            cpuTempCelsius = cpuTempC,
            detectedF0Hz = detectedF0Hz
        )
    }
}
