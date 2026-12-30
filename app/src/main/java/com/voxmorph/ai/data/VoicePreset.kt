package com.voxmorph.ai.data

/**
 * Curated Male-to-Female vocal presets tuned for natural clarity in PUBG Mobile voice chat.
 */
enum class VoicePreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val pitchSemitones: Float,
    val formantSmoothness: Float,
    val noiseSuppression: Float,
    val micGainDb: Float,
    val wetMix: Float
) {
    SOFT_GIRL(
        id = "soft_girl",
        label = "Soft Girl",
        subtitle = "Warm, airy & gentle",
        pitchSemitones = 5.8f,
        formantSmoothness = 0.78f,
        noiseSuppression = 0.62f,
        micGainDb = 3.0f,
        wetMix = 1.0f
    ),
    NATURAL_FEMALE(
        id = "natural_female",
        label = "Natural Female",
        subtitle = "Balanced studio tone",
        pitchSemitones = 4.6f,
        formantSmoothness = 0.66f,
        noiseSuppression = 0.55f,
        micGainDb = 2.5f,
        wetMix = 1.0f
    ),
    ANIME_CUTE(
        id = "anime_cute",
        label = "Anime / Cute",
        subtitle = "Bright, light & playful",
        pitchSemitones = 7.4f,
        formantSmoothness = 0.70f,
        noiseSuppression = 0.68f,
        micGainDb = 3.5f,
        wetMix = 1.0f
    ),
    STUDIO_WARM(
        id = "studio_warm",
        label = "Studio Warm",
        subtitle = "Smooth broadcast clarity",
        pitchSemitones = 3.8f,
        formantSmoothness = 0.82f,
        noiseSuppression = 0.50f,
        micGainDb = 2.0f,
        wetMix = 0.92f
    );

    companion object {
        fun fromId(id: String): VoicePreset = entries.firstOrNull { it.id == id } ?: SOFT_GIRL
    }
}
