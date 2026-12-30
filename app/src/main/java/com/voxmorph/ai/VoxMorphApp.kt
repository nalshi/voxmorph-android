package com.voxmorph.ai

import android.app.Application
import com.voxmorph.ai.ai.VoiceConverter
import com.voxmorph.ai.audio.NativeAudioEngine
import com.voxmorph.ai.data.AudioParameters
import com.voxmorph.ai.data.SettingsStore
import com.voxmorph.ai.data.TelemetrySnapshot
import com.voxmorph.ai.data.VoicePreset
import com.voxmorph.ai.shizuku.ShizukuAudioRouter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Application-scoped runtime hub shared by MainActivity, VoiceForegroundService,
 * and FloatingOverlayService so controls stay instantaneously synchronized.
 */
class VoxMorphApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var settingsStore: SettingsStore
        private set
    lateinit var voiceConverter: VoiceConverter
        private set
    lateinit var shizukuRouter: ShizukuAudioRouter
        private set

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    private val _conversionEnabled = MutableStateFlow(true)
    val conversionEnabled: StateFlow<Boolean> = _conversionEnabled.asStateFlow()

    private val _monitorEnabled = MutableStateFlow(true)
    val monitorEnabled: StateFlow<Boolean> = _monitorEnabled.asStateFlow()

    private val _overlayVisible = MutableStateFlow(false)
    val overlayVisible: StateFlow<Boolean> = _overlayVisible.asStateFlow()

    private val _activePreset = MutableStateFlow(VoicePreset.SOFT_GIRL)
    val activePreset: StateFlow<VoicePreset> = _activePreset.asStateFlow()

    private val _params = MutableStateFlow(AudioParameters())
    val params: StateFlow<AudioParameters> = _params.asStateFlow()

    private val _telemetry = MutableStateFlow(TelemetrySnapshot())
    val telemetry: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        settingsStore = SettingsStore(this)
        voiceConverter = VoiceConverter(this)
        shizukuRouter = ShizukuAudioRouter(this)

        appScope.launch {
            runCatching {
                val saved = settingsStore.settingsFlow.first()
                val preset = VoicePreset.fromId(saved.presetId)
                val restored = AudioParameters(
                    pitchSemitones = saved.pitchSemitones,
                    formantSmoothness = saved.formantSmoothness,
                    noiseSuppression = saved.noiseSuppression,
                    micGainDb = saved.micGainDb,
                    wetMix = saved.wetMix
                )
                _activePreset.value = preset
                _params.value = restored
                _monitorEnabled.value = saved.monitorEnabled
                voiceConverter.updateParameters(restored)
            }
        }
    }

    fun selectPreset(preset: VoicePreset) {
        val updated = AudioParameters(
            pitchSemitones = preset.pitchSemitones,
            formantSmoothness = preset.formantSmoothness,
            noiseSuppression = preset.noiseSuppression,
            micGainDb = preset.micGainDb,
            wetMix = preset.wetMix
        )
        _activePreset.value = preset
        _params.value = updated
        applyLiveParams(updated)
        appScope.launch { settingsStore.saveParameters(preset, updated) }
    }

    fun updateParameters(updated: AudioParameters) {
        _params.value = updated
        applyLiveParams(updated)
        appScope.launch { settingsStore.saveParameters(_activePreset.value, updated) }
    }

    fun setConversionEnabled(enabled: Boolean) {
        _conversionEnabled.value = enabled
        runCatching { NativeAudioEngine.setConversionEnabled(enabled) }
    }

    fun setMonitorEnabled(enabled: Boolean) {
        _monitorEnabled.value = enabled
        runCatching { NativeAudioEngine.setMonitorOutput(enabled) }
        appScope.launch { settingsStore.saveMonitorEnabled(enabled) }
    }

    fun markServiceRunning(running: Boolean) {
        _serviceRunning.value = running
    }

    fun markOverlayVisible(visible: Boolean) {
        _overlayVisible.value = visible
    }

    fun publishTelemetry(snapshot: TelemetrySnapshot) {
        _telemetry.value = snapshot
    }

    private fun applyLiveParams(p: AudioParameters) {
        voiceConverter.updateParameters(p)
        runCatching { NativeAudioEngine.applyParameters(p) }
    }
}
