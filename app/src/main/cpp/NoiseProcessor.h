#pragma once

#include "DspFilters.h"
#include <algorithm>
#include <cmath>

namespace voxmorph {

/**
 * Real-time pre-processing noise suppression chain optimized for gaming headsets
 * and phone microphones (fan noise, room tone, desk thumps, and harsh sibilance).
 */
class NoiseProcessor {
public:
    void configure(float sampleRate) noexcept {
        sampleRate_ = sampleRate;
        highPass_.setHighPass(sampleRate, 92.0f, 0.7071f);
        lowPass_.setLowPass(sampleRate, 11800.0f, 0.7071f);
        sibilanceBand_.setBandPass(sampleRate, 6800.0f, 1.8f);

        envAttack_ = std::exp(-1.0f / (0.0025f * sampleRate));
        envRelease_ = std::exp(-1.0f / (0.065f * sampleRate));
        gainAttack_ = std::exp(-1.0f / (0.003f * sampleRate));
        gainRelease_ = std::exp(-1.0f / (0.120f * sampleRate));
        floorRise_ = std::exp(-1.0f / (3.0f * sampleRate));
        floorFall_ = std::exp(-1.0f / (0.08f * sampleRate));
        deEssEnv_ = 0.0f;

        reset();
    }

    void reset() noexcept {
        highPass_.reset();
        lowPass_.reset();
        sibilanceBand_.reset();
        speechEnv_ = 0.0f;
        noiseFloor_ = 0.003f;
        gateGain_ = 1.0f;
        deEssEnv_ = 0.0f;
    }

    /**
     * @param x                 Input PCM sample (-1..1).
     * @param suppressionAmount Normalized strength [0..1] from UI slider.
     */
    inline float processPre(float x, float suppressionAmount) noexcept {
        // 1. Remove sub-bass fan rumble, AC hum, and mic handling bumps.
        float y = highPass_.process(x);
        y = lowPass_.process(y);

        // 2. Track short-term voice envelope.
        const float absY = std::fabs(y);
        const float ec = (absY > speechEnv_) ? envAttack_ : envRelease_;
        speechEnv_ = ec * speechEnv_ + (1.0f - ec) * absY;

        // 3. Adaptive noise floor estimator (slowly tracks quiet background level).
        if (speechEnv_ < noiseFloor_ * 1.4f) {
            noiseFloor_ = floorFall_ * noiseFloor_ + (1.0f - floorFall_) * speechEnv_;
        } else {
            noiseFloor_ = std::min(0.035f, floorRise_ * noiseFloor_ + (1.0f - floorRise_) * speechEnv_);
        }

        // 4. Smooth downward expander + adaptive gate (never chops word tails abruptly).
        const float strength = std::clamp(suppressionAmount, 0.0f, 1.0f);
        const float baseThresh = 0.0025f + strength * 0.022f;
        const float openThreshold = std::max(baseThresh, noiseFloor_ * (1.5f + strength * 1.8f));
        const float closeThreshold = openThreshold * 0.55f;

        float targetGain = 1.0f;
        if (speechEnv_ < closeThreshold) {
            // Attenuate silence smoothly down to noise floor attenuation (-24dB to -48dB).
            targetGain = 1.0f - strength * 0.94f;
        } else if (speechEnv_ < openThreshold) {
            const float norm = (speechEnv_ - closeThreshold) / std::max(openThreshold - closeThreshold, 1e-5f);
            const float floorGain = 1.0f - strength * 0.94f;
            targetGain = floorGain + (1.0f - floorGain) * (norm * norm);
        }

        const float gc = (targetGain > gateGain_) ? gainAttack_ : gainRelease_;
        gateGain_ = gc * gateGain_ + (1.0f - gc) * targetGain;

        return y * gateGain_;
    }

    /**
     * Post-shift de-esser prevents sharp 'S'/'SH' whistles after pitching male voices upward.
     */
    inline float processDeEsser(float x, float smoothness) noexcept {
        const float sib = std::fabs(sibilanceBand_.process(x));
        const float c = (sib > deEssEnv_) ? envAttack_ : envRelease_;
        deEssEnv_ = c * deEssEnv_ + (1.0f - c) * sib;

        const float threshold = 0.06f - std::clamp(smoothness, 0.0f, 1.0f) * 0.025f;
        if (deEssEnv_ <= threshold) return x;

        const float excess = (deEssEnv_ - threshold) / (deEssEnv_ + 1e-5f);
        const float reduction = 1.0f - std::clamp(excess * (0.45f + 0.35f * smoothness), 0.0f, 0.55f);
        return x * reduction;
    }

private:
    float sampleRate_ = 48000.0f;
    BiquadFilter highPass_;
    BiquadFilter lowPass_;
    BiquadFilter sibilanceBand_;

    float envAttack_ = 0.99f;
    float envRelease_ = 0.999f;
    float gainAttack_ = 0.99f;
    float gainRelease_ = 0.999f;
    float floorRise_ = 0.9999f;
    float floorFall_ = 0.999f;

    float speechEnv_ = 0.0f;
    float noiseFloor_ = 0.003f;
    float gateGain_ = 1.0f;
    float deEssEnv_ = 0.0f;
};

}  // namespace voxmorph
