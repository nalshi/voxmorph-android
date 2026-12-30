#pragma once

#include "DspFilters.h"
#include <algorithm>
#include <cmath>
#include <vector>

namespace voxmorph {

/**
 * Ultra-low latency Male-to-Female Pitch & Formant Vocal Processor.
 *
 * Uses a 3-head Hann-windowed granular pitch shifter with 4-point Hermite cubic
 * interpolation (eliminates aliasing and metallic zippering) paired with a
 * vocal formant sculpting filter bank tuned for natural feminine timbre.
 *
 * Zero heap allocations occur inside `process()`.
 */
class PitchFormantShifter {
public:
    void configure(float sampleRate) noexcept {
        sampleRate_ = sampleRate;

        // Window of ~26ms gives smooth pitch tracking for speech while keeping latency < 25ms.
        windowSize_ = std::max(512, static_cast<int>(sampleRate * 0.026f));
        bufferSize_ = 1;
        while (bufferSize_ < windowSize_ * 4) bufferSize_ <<= 1;
        bufferMask_ = bufferSize_ - 1;
        delayLine_.assign(bufferSize_, 0.0f);

        writePos_ = 0;
        // Three evenly staggered overlapping grains prevent tremolo modulation dips.
        phase_[0] = 0.0f;
        phase_[1] = 1.0f / 3.0f;
        phase_[2] = 2.0f / 3.0f;

        pitchSmoother_.configure(sampleRate, 18.0f, 1.0f);
        formantSmoother_.configure(sampleRate, 22.0f, 0.65f);

        updateFormantFilters(0.65f, 5.5f);
    }

    void reset() noexcept {
        std::fill(delayLine_.begin(), delayLine_.end(), 0.0f);
        writePos_ = 0;
        phase_[0] = 0.0f;
        phase_[1] = 1.0f / 3.0f;
        phase_[2] = 2.0f / 3.0f;

        chestCut_.reset();
        warmthBody_.reset();
        formantMid_.reset();
        presence_.reset();
        airShelf_.reset();
        silkLowPass_.reset();
    }

    void setParameters(float pitchSemitones, float formantSmoothness) noexcept {
        const float clampedSemi = std::clamp(pitchSemitones, -12.0f, 12.0f);
        const float ratio = std::pow(2.0f, clampedSemi / 12.0f);
        pitchSmoother_.setTarget(ratio);
        formantSmoother_.setTarget(std::clamp(formantSmoothness, 0.0f, 1.0f));
        lastSemitones_ = clampedSemi;
    }

    inline float process(float input) noexcept {
        const float ratio = pitchSmoother_.next();
        const float formant = formantSmoother_.next();

        // Periodically refresh EQ coefficients (every 64 samples) to keep CPU usage tiny.
        if ((++filterUpdateCounter_ & 63) == 0) {
            updateFormantFilters(formant, lastSemitones_);
        }

        // Write incoming sample to circular delay line.
        delayLine_[writePos_ & bufferMask_] = input;

        // Advance phase proportional to (1 - ratio) so read pointer moves faster for upward shift.
        const float phaseDelta = (1.0f - ratio) / static_cast<float>(windowSize_);

        float wet = 0.0f;
        float weightSum = 0.0f;

        for (int i = 0; i < 3; ++i) {
            float p = phase_[i];
            // Offset guarantees read head stays safely behind write head.
            const float delaySamples = p * static_cast<float>(windowSize_) + 4.0f;
            const float readPos = static_cast<float>(writePos_) - delaySamples;

            // Raised-cosine Hann window yields constant-energy smooth crossfades.
            const float w = 0.5f * (1.0f - std::cos(kTwoPi * p));
            wet += readHermite(readPos) * w;
            weightSum += w;

            p += phaseDelta;
            while (p >= 1.0f) p -= 1.0f;
            while (p < 0.0f) p += 1.0f;
            phase_[i] = p;
        }

        if (weightSum > 1e-4f) {
            wet /= weightSum;
        }

        ++writePos_;

        // Vocal formant sculpting: strip male chest resonance, elevate feminine vowel formants,
        // and add velvety high-frequency silkiness.
        float sculpted = chestCut_.process(wet);
        sculpted = warmthBody_.process(sculpted);
        sculpted = formantMid_.process(sculpted);
        sculpted = presence_.process(sculpted);
        sculpted = airShelf_.process(sculpted);
        sculpted = silkLowPass_.process(sculpted);

        return sculpted;
    }

private:
    inline float readHermite(float pos) const noexcept {
        const float floorPos = std::floor(pos);
        const int idx = static_cast<int>(floorPos);
        const float frac = pos - floorPos;

        const float y0 = delayLine_[(idx - 1) & bufferMask_];
        const float y1 = delayLine_[idx & bufferMask_];
        const float y2 = delayLine_[(idx + 1) & bufferMask_];
        const float y3 = delayLine_[(idx + 2) & bufferMask_];

        // 4-point, 3rd-order Hermite polynomial interpolation.
        const float c0 = y1;
        const float c1 = 0.5f * (y2 - y0);
        const float c2 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
        const float c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2);

        return ((c3 * frac + c2) * frac + c1) * frac + c0;
    }

    void updateFormantFilters(float smoothness, float semitones) noexcept {
        // Normalize upward female vocal shift strength [0..1].
        const float femFactor = std::clamp(semitones / 7.5f, 0.0f, 1.0f);

        // 1. Cut low male chest boominess (130-230 Hz).
        chestCut_.setLowShelf(sampleRate_, 210.0f, -6.5f * femFactor - 2.0f * smoothness, 0.85f);

        // 2. Smooth warm body around 360-420 Hz so the voice feels soft, never thin/hollow.
        warmthBody_.setPeakingEQ(sampleRate_, 390.0f, 1.2f, 2.2f * smoothness);

        // 3. Shift vowel formant perception slightly upward (1.6 - 2.2 kHz).
        formantMid_.setPeakingEQ(
            sampleRate_,
            1650.0f + 420.0f * smoothness,
            1.4f,
            3.2f * femFactor + 1.5f * smoothness
        );

        // 4. Gentle presence sparkle (3.2 - 3.6 kHz) for clarity in PUBG voice chat.
        presence_.setPeakingEQ(sampleRate_, 3350.0f, 1.6f, 2.4f * femFactor);

        // 5. Airy breathiness / studio sheen above 7.2 kHz (reined in as smoothness increases).
        const float airGain = 2.5f * femFactor - 1.2f * smoothness;
        airShelf_.setHighShelf(sampleRate_, 7400.0f, airGain, 0.8f);

        // 6. Tame brittle digital highs above ~9.5-12 kHz for velvety studio smoothness.
        const float lpfFreq = 12600.0f - 3100.0f * smoothness;
        silkLowPass_.setLowPass(sampleRate_, lpfFreq, 0.7071f);
    }

    float sampleRate_ = 48000.0f;
    int windowSize_ = 1248;
    int bufferSize_ = 4096;
    int bufferMask_ = 4095;
    std::vector<float> delayLine_;

    int writePos_ = 0;
    float phase_[3]{0.0f, 0.333f, 0.666f};

    OnePoleSmoother pitchSmoother_;
    OnePoleSmoother formantSmoother_;
    float lastSemitones_ = 5.5f;
    uint32_t filterUpdateCounter_ = 0;

    BiquadFilter chestCut_;
    BiquadFilter warmthBody_;
    BiquadFilter formantMid_;
    BiquadFilter presence_;
    BiquadFilter airShelf_;
    BiquadFilter silkLowPass_;
};

}  // namespace voxmorph
