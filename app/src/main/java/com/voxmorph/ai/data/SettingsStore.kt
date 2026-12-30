package com.voxmorph.ai.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "voxmorph_settings")

data class PersistedSettings(
    val presetId: String = VoicePreset.SOFT_GIRL.id,
    val pitchSemitones: Float = VoicePreset.SOFT_GIRL.pitchSemitones,
    val formantSmoothness: Float = VoicePreset.SOFT_GIRL.formantSmoothness,
    val noiseSuppression: Float = VoicePreset.SOFT_GIRL.noiseSuppression,
    val micGainDb: Float = VoicePreset.SOFT_GIRL.micGainDb,
    val wetMix: Float = VoicePreset.SOFT_GIRL.wetMix,
    val monitorEnabled: Boolean = true
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val PRESET_ID = stringPreferencesKey("preset_id")
        val PITCH = floatPreferencesKey("pitch_semitones")
        val FORMANT = floatPreferencesKey("formant_smoothness")
        val NOISE = floatPreferencesKey("noise_suppression")
        val GAIN = floatPreferencesKey("mic_gain_db")
        val WET = floatPreferencesKey("wet_mix")
        val MONITOR = booleanPreferencesKey("monitor_enabled")
    }

    val settingsFlow: Flow<PersistedSettings> = context.dataStore.data.map { prefs ->
        PersistedSettings(
            presetId = prefs[Keys.PRESET_ID] ?: VoicePreset.SOFT_GIRL.id,
            pitchSemitones = prefs[Keys.PITCH] ?: VoicePreset.SOFT_GIRL.pitchSemitones,
            formantSmoothness = prefs[Keys.FORMANT] ?: VoicePreset.SOFT_GIRL.formantSmoothness,
            noiseSuppression = prefs[Keys.NOISE] ?: VoicePreset.SOFT_GIRL.noiseSuppression,
            micGainDb = prefs[Keys.GAIN] ?: VoicePreset.SOFT_GIRL.micGainDb,
            wetMix = prefs[Keys.WET] ?: VoicePreset.SOFT_GIRL.wetMix,
            monitorEnabled = prefs[Keys.MONITOR] ?: true
        )
    }

    suspend fun saveParameters(preset: VoicePreset, params: AudioParameters) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PRESET_ID] = preset.id
            prefs[Keys.PITCH] = params.pitchSemitones
            prefs[Keys.FORMANT] = params.formantSmoothness
            prefs[Keys.NOISE] = params.noiseSuppression
            prefs[Keys.GAIN] = params.micGainDb
            prefs[Keys.WET] = params.wetMix
        }
    }

    suspend fun saveMonitorEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.MONITOR] = enabled
        }
    }
}
