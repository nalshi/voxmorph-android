#pragma once

#include <cmath>
#include <algorithm>

namespace voxmorph {

constexpr float kPi = 3.14159265358979323846f;
constexpr float kTwoPi = 6.28318530717958647692f;

/**
 * RBJ Audio EQ Cookbook Biquad filter (Transposed Direct Form II).
 * Numerically stable for real-time float32 processing at 48 kHz.
 */
class BiquadFilter {
public:
    void reset() noexcept {
        z1_ = 0.0f;
        z2_ = 0.0f;
    }

    void setHighPass(float sampleRate, float freqHz, float q = 0.7071f) noexcept {
        const float w0 = kTwoPi * clampFreq(freqHz, sampleRate) / sampleRate;
        const float cosW = std::cos(w0);
        const float alpha = std::sin(w0) / (2.0f * std::max(q, 0.1f));
        const float invA0 = 1.0f / (1.0f + alpha);

        b0_ = (1.0f + cosW) * 0.5f * invA0;
        b1_ = -(1.0f + cosW) * invA0;
        b2_ = b0_;
        a1_ = (-2.0f * cosW) * invA0;
        a2_ = (1.0f - alpha) * invA0;
    }

    void setLowPass(float sampleRate, float freqHz, float q = 0.7071f) noexcept {
        const float w0 = kTwoPi * clampFreq(freqHz, sampleRate) / sampleRate;
        const float cosW = std::cos(w0);
        const float alpha = std::sin(w0) / (2.0f * std::max(q, 0.1f));
        const float invA0 = 1.0f / (1.0f + alpha);

        b0_ = (1.0f - cosW) * 0.5f * invA0;
        b1_ = (1.0f - cosW) * invA0;
        b2_ = b0_;
        a1_ = (-2.0f * cosW) * invA0;
        a2_ = (1.0f - alpha) * invA0;
    }

    void setBandPass(float sampleRate, float freqHz, float q = 2.0f) noexcept {
        const float w0 = kTwoPi * clampFreq(freqHz, sampleRate) / sampleRate;
        const float sinW = std::sin(w0);
        const float cosW = std::cos(w0);
        const float alpha = sinW / (2.0f * std::max(q, 0.1f));
        const float invA0 = 1.0f / (1.0f + alpha);

        b0_ = alpha * invA0;
        b1_ = 0.0f;
        b2_ = -alpha * invA0;
        a1_ = (-2.0f * cosW) * invA0;
        a2_ = (1.0f - alpha) * invA0;
    }

    void setPeakingEQ(float sampleRate, float freqHz, float q, float gainDb) noexcept {
        const float A = std::pow(10.0f, gainDb / 40.0f);
        const float w0 = kTwoPi * clampFreq(freqHz, sampleRate) / sampleRate;
        const float sinW = std::sin(w0);
        const float cosW = std::cos(w0);
        const float alpha = sinW / (2.0f * std::max(q, 0.1f));
        const float invA0 = 1.0f / (1.0f + alpha / A);

        b0_ = (1.0f + alpha * A) * invA0;
        b1_ = (-2.0f * cosW) * invA0;
        b2_ = (1.0f - alpha * A) * invA0;
        a1_ = (-2.0f * cosW) * invA0;
        a2_ = (1.0f - alpha / A) * invA0;
    }

    void setLowShelf(float sampleRate, float freqHz, float gainDb, float slope = 0.9f) noexcept {
        const float A = std::pow(10.0f, gainDb / 40.0f);
        const float w0 = kTwoPi * clampFreq(freqHz, sampleRate) / sampleRate;
        const float sinW = std::sin(w0);
        const float cosW = std::cos(w0);
        const float alpha = (sinW * 0.5f) * std::sqrt((A + 1.0f / A) * (1.0f / slope - 1.0f) + 2.0f);
        const float sqrtA2Alpha = 2.0f * std::sqrt(A) * alpha;
        const float invA0 = 1.0f / ((A + 1.0f) + (A - 1.0f) * cosW + sqrtA2Alpha);

        b0_ = A * ((A + 1.0f) - (A - 1.0f) * cosW + sqrtA2Alpha) * invA0;
        b1_ = 2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosW) * invA0;
        b2_ = A * ((A + 1.0f) - (A - 1.0f) * cosW - sqrtA2Alpha) * invA0;
        a1_ = -2.0f * ((A - 1.0f) + (A + 1.0f) * cosW) * invA0;
        a2_ = ((A + 1.0f) + (A - 1.0f) * cosW - sqrtA2Alpha) * invA0;
    }

    void setHighShelf(float sampleRate, float freqHz, float gainDb, float slope = 0.9f) noexcept {
        const float A = std::pow(10.0f, gainDb / 40.0f);
        const float w0 = kTwoPi * clampFreq(freqHz, sampleRate) / sampleRate;
        const float sinW = std::sin(w0);
        const float cosW = std::cos(w0);
        const float alpha = (sinW * 0.5f) * std::sqrt((A + 1.0f / A) * (1.0f / slope - 1.0f) + 2.0f);
        const float sqrtA2Alpha = 2.0f * std::sqrt(A) * alpha;
        const float invA0 = 1.0f / ((A + 1.0f) - (A - 1.0f) * cosW + sqrtA2Alpha);

        b0_ = A * ((A + 1.0f) + (A - 1.0f) * cosW + sqrtA2Alpha) * invA0;
        b1_ = -2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosW) * invA0;
        b2_ = A * ((A + 1.0f) + (A - 1.0f) * cosW - sqrtA2Alpha) * invA0;
        a1_ = 2.0f * ((A - 1.0f) - (A + 1.0f) * cosW) * invA0;
        a2_ = ((A + 1.0f) - (A - 1.0f) * cosW - sqrtA2Alpha) * invA0;
    }

    inline float process(float x) noexcept {
        const float y = b0_ * x + z1_;
        z1_ = b1_ * x - a1_ * y + z2_;
        z2_ = b2_ * x - a2_ * y;
        // Flush denormals to avoid CPU spikes on ARM Cortex cores.
        if (std::fabs(z1_) < 1e-20f) z1_ = 0.0f;
        if (std::fabs(z2_) < 1e-20f) z2_ = 0.0f;
        return y;
    }

private:
    static float clampFreq(float f, float sr) noexcept {
        return std::clamp(f, 20.0f, sr * 0.45f);
    }

    float b0_ = 1.0f, b1_ = 0.0f, b2_ = 0.0f;
    float a1_ = 0.0f, a2_ = 0.0f;
    float z1_ = 0.0f, z2_ = 0.0f;
};

/**
 * Smooth exponential parameter ramp to prevent zipper noise when users drag sliders.
 */
class OnePoleSmoother {
public:
    void configure(float sampleRate, float smoothingMs, float initialValue = 0.0f) noexcept {
        const float tau = std::max(smoothingMs, 0.5f) * 0.001f;
        coeff_ = 1.0f - std::exp(-1.0f / (tau * sampleRate));
        current_ = initialValue;
        target_ = initialValue;
    }

    void setTarget(float target) noexcept { target_ = target; }
    void snap(float value) noexcept { current_ = target_ = value; }
    inline float next() noexcept {
        current_ += coeff_ * (target_ - current_);
        return current_;
    }

private:
    float coeff_ = 0.01f;
    float current_ = 0.0f;
    float target_ = 0.0f;
};

/**
 * Gentle soft-knee vocal compressor + warm tanh limiter.
 */
class VocalCompressor {
public:
    void configure(float sampleRate) noexcept {
        attackCoeff_ = std::exp(-1.0f / (0.006f * sampleRate));
        releaseCoeff_ = std::exp(-1.0f / (0.090f * sampleRate));
        envelope_ = 0.0f;
    }

    void reset() noexcept { envelope_ = 0.0f; }

    inline float process(float x, float thresholdDb = -16.0f, float ratio = 2.8f, float makeupDb = 2.5f) noexcept {
        const float absX = std::fabs(x);
        const float coeff = (absX > envelope_) ? attackCoeff_ : releaseCoeff_;
        envelope_ = coeff * envelope_ + (1.0f - coeff) * absX;

        const float envDb = 20.0f * std::log10(envelope_ + 1e-6f);
        float gainDb = 0.0f;
        const float knee = 6.0f;
        const float delta = envDb - thresholdDb;

        if (delta > knee * 0.5f) {
            gainDb = delta * (1.0f / ratio - 1.0f);
        } else if (delta > -knee * 0.5f) {
            const float t = delta + knee * 0.5f;
            gainDb = (1.0f / ratio - 1.0f) * (t * t) / (2.0f * knee);
        }

        const float totalGain = std::pow(10.0f, (gainDb + makeupDb) / 20.0f);
        return softLimit(x * totalGain);
    }

    static inline float softLimit(float x) noexcept {
        // Transparent below 0.7, gently saturates toward ±0.98 without harsh clipping.
        return std::tanh(x * 0.95f) / 0.95f;
    }

private:
    float attackCoeff_ = 0.99f;
    float releaseCoeff_ = 0.999f;
    float envelope_ = 0.0f;
};

}  // namespace voxmorph
