#pragma once

#include <oboe/Oboe.h>
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <vector>

#include "DspFilters.h"
#include "NoiseProcessor.h"
#include "PitchFormantShifter.h"
#include "RingBuffer.h"

namespace voxmorph {

struct EngineTelemetry {
    float inputRmsDb;
    float outputRmsDb;
    float latencyMs;
    int32_t xrunCount;
    int32_t sampleRate;
    int32_t framesPerBurst;
    bool usingAAudio;
    bool isRunning;
    bool aiBridgeActive;
};

/**
 * Full-duplex ultra-low latency Oboe audio engine.
 *
 * Signal flow:
 *   HW Mic -> Pre-Gain -> NoiseProcessor (HPF + Adaptive Gate) ->
 *     [Optional lock-free ONNX AI RingBuffer bridge] OR [Native Hermite Pitch + Formant DSP] ->
 *     De-Esser -> VocalCompressor + Soft Limiter -> Output Monitor / Loopback Stream
 */
class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    bool start(int32_t requestedSampleRate = 48000, bool enableMonitorOutput = true);
    void stop();

    void setVoiceConversionEnabled(bool enabled) noexcept;
    void setMonitorOutputEnabled(bool enabled) noexcept;
    void setAiBridgeEnabled(bool enabled) noexcept;

    void setPitchSemitones(float semitones) noexcept;
    void setFormantSmoothness(float smoothness) noexcept;
    void setNoiseSuppression(float strength) noexcept;
    void setMicGainDb(float gainDb) noexcept;
    void setWetDryMix(float wet) noexcept;

    // Lock-free PCM bridge used by Kotlin VoiceConverter (ONNX Runtime NNAPI thread).
    int32_t pullPreprocessedPcm(float* outBuffer, int32_t maxFrames) noexcept;
    int32_t pushAiConvertedPcm(const float* inBuffer, int32_t frameCount) noexcept;

    EngineTelemetry getTelemetry() const noexcept;

    // Oboe callbacks
    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames
    ) override;

    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result result) override;

private:
    bool openStreamsLocked(int32_t requestedSampleRate);
    void closeStreamsLocked();
    void configureDsp(int32_t sampleRate);
    static float linearToDb(float rms) noexcept;

    std::mutex streamMutex_;
    std::shared_ptr<oboe::AudioStream> inputStream_;
    std::shared_ptr<oboe::AudioStream> outputStream_;

    // Pre-allocated scratch buffers (never resized on audio thread).
    std::vector<float> inputScratch_;
    std::vector<float> aiScratch_;

    // Lock-free SPSC ring buffers for mic -> DSP/monitor and optional AI inference thread.
    LockFreeRingBuffer<float> duplexRing_;
    LockFreeRingBuffer<float> aiInputRing_;
    LockFreeRingBuffer<float> aiOutputRing_;

    // DSP modules
    NoiseProcessor noiseProcessor_;
    PitchFormantShifter pitchShifter_;
    VocalCompressor compressor_;
    OnePoleSmoother gainSmoother_;
    OnePoleSmoother wetSmoother_;

    // Atomic real-time parameters
    std::atomic<bool> isRunning_{false};
    std::atomic<bool> conversionEnabled_{true};
    std::atomic<bool> monitorOutputEnabled_{true};
    std::atomic<bool> aiBridgeEnabled_{false};

    std::atomic<float> pitchSemitones_{5.5f};
    std::atomic<float> formantSmoothness_{0.68f};
    std::atomic<float> noiseSuppression_{0.55f};
    std::atomic<float> micGainLinear_{1.4f};
    std::atomic<float> wetMix_{1.0f};

    // Atomic telemetry
    std::atomic<float> inputRmsDb_{-60.0f};
    std::atomic<float> outputRmsDb_{-60.0f};
    std::atomic<float> latencyMs_{0.0f};
    std::atomic<int32_t> sampleRate_{48000};
    std::atomic<int32_t> framesPerBurst_{192};
    std::atomic<bool> usingAAudio_{false};
    std::atomic<int32_t> requestedRate_{48000};
};

}  // namespace voxmorph
