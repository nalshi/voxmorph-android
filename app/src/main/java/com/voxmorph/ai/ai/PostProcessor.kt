package com.voxmorph.ai.ai

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.tanh

/**
 * Post-conversion neural vocoder smoothing & boundary crossfade filter.
 * Eliminates chunk-seam clicks, DC offset, and high-frequency metallic fizz from
 * lightweight quantized ONNX voice conversion models.
 */
class PostProcessor(private val sampleRate: Int = 48000) {

    private var prevIn = 0f
    private var prevDcOut = 0f
    private var smoothState = 0f
    private var prevTailSample = 0f

    fun processChunk(samples: FloatArray, smoothness: Float): FloatArray {
        if (samples.isEmpty()) return samples

        val clampedSmooth = smoothness.coerceIn(0f, 1f)
        // Gentle one-pole smoothing cutoff (~8kHz - 13kHz) for silky feminine vocals.
        val cutoffHz = 13000f - 4800f * clampedSmooth
        val alpha = (1f - kotlin.math.exp(-2f * PI.toFloat() * cutoffHz / sampleRate)).coerceIn(0.05f, 0.95f)
        val crossfadeSamples = minOf(64, samples.size / 4)

        var peak = 0f
        for (i in samples.indices) {
            val raw = samples[i].let { if (it.isFinite()) it else 0f }

            // 1. DC Blocker (R = 0.995)
            val dc = raw - prevIn + 0.995f * prevDcOut
            prevIn = raw
            prevDcOut = dc

            // 2. Smooth vocoder shimmer / fizz filter
            smoothState += alpha * (dc - smoothState)
            var out = smoothState

            // 3. Soft boundary crossfade from previous chunk tail to kill seam clicks.
            if (i < crossfadeSamples && crossfadeSamples > 0) {
                val t = i.toFloat() / crossfadeSamples
                val w = 0.5f * (1f - cos(PI.toFloat() * t))
                out = prevTailSample * (1f - w) + out * w
            }

            // 4. Transparent soft saturation limiter
            out = tanh(out * 0.95f) / 0.95f
            samples[i] = out

            val a = abs(out)
            if (a > peak) peak = a
        }

        // Mild automatic makeup only when very quiet.
        if (peak in 0.02f..0.38f) {
            val boost = (0.48f / peak).coerceAtMost(1.8f)
            for (i in samples.indices) {
                samples[i] = (samples[i] * boost).coerceIn(-0.98f, 0.98f)
            }
        }

        prevTailSample = samples.last()
        return samples
    }

    fun reset() {
        prevIn = 0f
        prevDcOut = 0f
        smoothState = 0f
        prevTailSample = 0f
    }
}
