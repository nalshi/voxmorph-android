package com.voxmorph.ai.ai

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Lightweight YIN-inspired fundamental frequency (F0) tracker optimized for real-time
 * human speech (65 Hz - 520 Hz) on mobile ARM cores.
 *
 * Supplies live F0 estimates to both the UI monitor and neural RVC-lite / So-VITS ONNX models.
 */
class PitchTracker(
    private val minFreqHz: Float = 65f,
    private val maxFreqHz: Float = 520f,
    private val threshold: Float = 0.16f
) {
    private var smoothedF0Hz = 0f

    fun estimateF0(frame: FloatArray, sampleRate: Int): Float {
        if (frame.size < 256 || sampleRate <= 0) return 0f

        // Skip silence to avoid random noise pitch jumps.
        var energy = 0f
        for (s in frame) energy += s * s
        val rms = sqrt(energy / frame.size)
        if (rms < 0.008f) {
            smoothedF0Hz *= 0.85f
            return if (smoothedF0Hz < 50f) 0f else smoothedF0Hz
        }

        val minLag = max(2, (sampleRate / maxFreqHz).toInt())
        val maxLag = min(frame.size / 2, (sampleRate / minFreqHz).toInt())
        if (maxLag <= minLag + 2) return 0f

        val diff = FloatArray(maxLag + 1)
        val cmndf = FloatArray(maxLag + 1)
        cmndf[0] = 1f

        var runningSum = 0f
        for (tau in 1..maxLag) {
            var sum = 0f
            val limit = frame.size - maxLag
            for (i in 0 until limit) {
                val delta = frame[i] - frame[i + tau]
                sum += delta * delta
            }
            diff[tau] = sum
            runningSum += sum
            cmndf[tau] = if (runningSum > 1e-6f) sum * tau / runningSum else 1f
        }

        // Locate first dip below threshold (YIN criterion), else global minimum.
        var bestTau = -1
        for (tau in minLag until maxLag) {
            if (cmndf[tau] < threshold) {
                var t = tau
                while (t + 1 < maxLag && cmndf[t + 1] < cmndf[t]) {
                    t++
                }
                bestTau = t
                break
            }
        }

        if (bestTau == -1) {
            var minVal = Float.MAX_VALUE
            for (tau in minLag..maxLag) {
                if (cmndf[tau] < minVal) {
                    minVal = cmndf[tau]
                    bestTau = tau
                }
            }
            if (minVal > 0.42f) return smoothedF0Hz
        }

        // Parabolic interpolation for sub-sample frequency precision.
        val refinedTau = if (bestTau in (minLag + 1) until maxLag) {
            val s0 = cmndf[bestTau - 1]
            val s1 = cmndf[bestTau]
            val s2 = cmndf[bestTau + 1]
            val denom = 2f * (2f * s1 - s2 - s0)
            if (kotlin.math.abs(denom) > 1e-6f) bestTau + (s2 - s0) / denom else bestTau.toFloat()
        } else {
            bestTau.toFloat()
        }

        val freq = (sampleRate / refinedTau).coerceIn(minFreqHz, maxFreqHz)
        smoothedF0Hz = if (smoothedF0Hz < 50f) freq else smoothedF0Hz * 0.65f + freq * 0.35f
        return smoothedF0Hz
    }

    fun reset() {
        smoothedF0Hz = 0f
    }
}
