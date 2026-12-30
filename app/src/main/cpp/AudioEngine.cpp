#include "AudioEngine.h"

#include <android/log.h>
#include <algorithm>
#include <cmath>

#define LOG_TAG "VoxMorphAudio"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace voxmorph {

namespace {
constexpr size_t kMaxScratchFrames = 4096;
constexpr size_t kDuplexRingCapacity = 8192;
constexpr size_t kAiRingCapacity = 32768;
}  // namespace

AudioEngine::AudioEngine()
    : inputScratch_(kMaxScratchFrames, 0.0f),
      aiScratch_(kMaxScratchFrames, 0.0f),
      duplexRing_(kDuplexRingCapacity),
      aiInputRing_(kAiRingCapacity),
      aiOutputRing_(kAiRingCapacity) {
    configureDsp(48000);
}

AudioEngine::~AudioEngine() {
    stop();
}

void AudioEngine::configureDsp(int32_t sampleRate) {
    const float sr = static_cast<float>(std::max(sampleRate, 8000));
    noiseProcessor_.configure(sr);
    pitchShifter_.configure(sr);
    compressor_.configure(sr);
    gainSmoother_.configure(sr, 12.0f, micGainLinear_.load(std::memory_order_relaxed));
    wetSmoother_.configure(sr, 15.0f, wetMix_.load(std::memory_order_relaxed));
    pitchShifter_.setParameters(
        pitchSemitones_.load(std::memory_order_relaxed),
        formantSmoothness_.load(std::memory_order_relaxed)
    );
}

bool AudioEngine::start(int32_t requestedSampleRate, bool enableMonitorOutput) {
    std::lock_guard<std::mutex> lock(streamMutex_);
    if (isRunning_.load(std::memory_order_relaxed)) {
        return true;
    }

    requestedRate_.store(requestedSampleRate, std::memory_order_relaxed);
    monitorOutputEnabled_.store(enableMonitorOutput, std::memory_order_relaxed);

    duplexRing_.reset();
    aiInputRing_.reset();
    aiOutputRing_.reset();

    if (!openStreamsLocked(requestedSampleRate)) {
        closeStreamsLocked();
        return false;
    }

    isRunning_.store(true, std::memory_order_release);
    LOGI("AudioEngine started: sr=%d Hz, burst=%d, backend=%s",
         sampleRate_.load(), framesPerBurst_.load(),
         usingAAudio_.load() ? "AAudio" : "OpenSLES");
    return true;
}

void AudioEngine::stop() {
    std::lock_guard<std::mutex> lock(streamMutex_);
    isRunning_.store(false, std::memory_order_release);
    closeStreamsLocked();
    inputRmsDb_.store(-60.0f, std::memory_order_relaxed);
    outputRmsDb_.store(-60.0f, std::memory_order_relaxed);
    LOGI("AudioEngine stopped");
}

bool AudioEngine::openStreamsLocked(int32_t requestedSampleRate) {
    // 1. Open Output Stream first so it drives the duplex callback clock.
    oboe::AudioStreamBuilder outBuilder;
    outBuilder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Mono)
        ->setSampleRate(requestedSampleRate)
        ->setUsage(oboe::Usage::VoiceCommunication)
        ->setContentType(oboe::ContentType::Speech)
        ->setDataCallback(this)
        ->setErrorCallback(this);

    oboe::Result result = outBuilder.openStream(outputStream_);
    if (result != oboe::Result::OK) {
        LOGW("Exclusive output stream failed (%s), retrying shared mode",
             oboe::convertToText(result));
        outBuilder.setSharingMode(oboe::SharingMode::Shared);
        result = outBuilder.openStream(outputStream_);
    }
    if (result != oboe::Result::OK) {
        LOGE("Failed to open output stream: %s", oboe::convertToText(result));
        return false;
    }

    const int32_t negotiatedRate = outputStream_->getSampleRate();
    const int32_t burst = outputStream_->getFramesPerBurst();
    // Double-burst buffer yields ultra-low latency while protecting against glitches.
    outputStream_->setBufferSizeInFrames(std::max(burst * 2, 128));

    // 2. Open Low-Latency Input Stream matching the output sample rate.
    oboe::AudioStreamBuilder inBuilder;
    inBuilder.setDirection(oboe::Direction::Input)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Mono)
        ->setSampleRate(negotiatedRate)
        ->setInputPreset(oboe::InputPreset::VoiceRecognition);

    result = inBuilder.openStream(inputStream_);
    if (result != oboe::Result::OK) {
        LOGW("Exclusive input stream failed (%s), retrying shared VoiceCommunication",
             oboe::convertToText(result));
        inBuilder.setSharingMode(oboe::SharingMode::Shared)
            ->setInputPreset(oboe::InputPreset::VoiceCommunication);
        result = inBuilder.openStream(inputStream_);
    }
    if (result != oboe::Result::OK) {
        LOGE("Failed to open input stream: %s", oboe::convertToText(result));
        return false;
    }

    inputStream_->setBufferSizeInFrames(std::max(inputStream_->getFramesPerBurst() * 3, 256));

    sampleRate_.store(negotiatedRate, std::memory_order_relaxed);
    framesPerBurst_.store(burst, std::memory_order_relaxed);
    usingAAudio_.store(outputStream_->getAudioApi() == oboe::AudioApi::AAudio,
                       std::memory_order_relaxed);

    configureDsp(negotiatedRate);

    // 3. Start streams (input first to prime buffer before output reads).
    result = inputStream_->requestStart();
    if (result != oboe::Result::OK) {
        LOGE("Failed to start input stream: %s", oboe::convertToText(result));
        return false;
    }

    result = outputStream_->requestStart();
    if (result != oboe::Result::OK) {
        LOGE("Failed to start output stream: %s", oboe::convertToText(result));
        return false;
    }

    // Estimate initial round-trip latency from negotiated buffers.
    const float outBufMs = (outputStream_->getBufferSizeInFrames() * 1000.0f) / negotiatedRate;
    const float inBufMs = (inputStream_->getBufferSizeInFrames() * 1000.0f) / negotiatedRate;
    // Granular shifter introduces ~0.5 window overlap latency (~13ms) on top of hardware I/O.
    latencyMs_.store(outBufMs + inBufMs, std::memory_order_relaxed);

    return true;
}

void AudioEngine::closeStreamsLocked() {
    if (outputStream_) {
        outputStream_->stop();
        outputStream_->close();
        outputStream_.reset();
    }
    if (inputStream_) {
        inputStream_->stop();
        inputStream_->close();
        inputStream_.reset();
    }
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
    oboe::AudioStream* /*audioStream*/,
    void* audioData,
    int32_t numFrames
) {
    auto* out = static_cast<float*>(audioData);
    if (!isRunning_.load(std::memory_order_acquire) || numFrames <= 0) {
        std::fill_n(out, std::max(numFrames, 0), 0.0f);
        return oboe::DataCallbackResult::Continue;
    }

    const int32_t frames = std::min<int32_t>(numFrames, static_cast<int32_t>(kMaxScratchFrames));

    // Drain microphone input non-blockingly into scratch buffer.
    int32_t framesRead = 0;
    if (inputStream_) {
        auto readRes = inputStream_->read(inputScratch_.data(), frames, 0);
        if (readRes) {
            framesRead = readRes.value();
        }
    }
    if (framesRead < frames) {
        std::fill(inputScratch_.begin() + framesRead, inputScratch_.begin() + frames, 0.0f);
    }

    // Load parameters once per burst.
    const bool fxOn = conversionEnabled_.load(std::memory_order_relaxed);
    const bool monitorOn = monitorOutputEnabled_.load(std::memory_order_relaxed);
    const bool useAi = aiBridgeEnabled_.load(std::memory_order_relaxed);
    const float noiseStrength = noiseSuppression_.load(std::memory_order_relaxed);
    const float smoothness = formantSmoothness_.load(std::memory_order_relaxed);

    gainSmoother_.setTarget(micGainLinear_.load(std::memory_order_relaxed));
    wetSmoother_.setTarget(fxOn ? wetMix_.load(std::memory_order_relaxed) : 0.0f);
    pitchShifter_.setParameters(
        pitchSemitones_.load(std::memory_order_relaxed),
        smoothness
    );

    float inEnergy = 0.0f;
    float outEnergy = 0.0f;

    // Step 1: Pre-gain + noise suppression into duplex/AI pipeline.
    for (int32_t i = 0; i < frames; ++i) {
        const float raw = inputScratch_[i] * gainSmoother_.next();
        inEnergy += raw * raw;
        inputScratch_[i] = noiseProcessor_.processPre(raw, noiseStrength);
    }

    // Feed preprocessed audio to the lock-free ONNX inference ring if active.
    bool gotAiFrames = false;
    if (useAi && fxOn) {
        // Keep queue fresh: drop stale samples if AI thread falls behind.
        if (aiInputRing_.availableWrite() < static_cast<size_t>(frames)) {
            aiInputRing_.skip(frames);
        }
        aiInputRing_.push(inputScratch_.data(), static_cast<size_t>(frames));

        if (aiOutputRing_.availableRead() >= static_cast<size_t>(frames)) {
            aiOutputRing_.pop(aiScratch_.data(), static_cast<size_t>(frames));
            gotAiFrames = true;
        }
    }

    // Step 2: Voice conversion (ONNX neural output if ready, else ultra-low latency C++ DSP) +
    // de-esser + studio vocal compression & limiter.
    for (int32_t i = 0; i < frames; ++i) {
        const float clean = inputScratch_[i];
        const float wet = wetSmoother_.next();

        float converted;
        if (gotAiFrames) {
            converted = aiScratch_[i];
        } else if (fxOn) {
            converted = pitchShifter_.process(clean);
        } else {
            converted = clean;
        }

        // Blend dry/wet smoothly and apply post-shift vocal polish.
        float sample = clean * (1.0f - wet) + converted * wet;
        if (fxOn) {
            sample = noiseProcessor_.processDeEsser(sample, smoothness);
            sample = compressor_.process(sample, -16.0f, 2.8f, 2.4f);
        } else {
            sample = VocalCompressor::softLimit(sample);
        }

        outEnergy += sample * sample;
        out[i] = monitorOn ? sample : 0.0f;
    }

    // Silence any overflow tail.
    if (numFrames > frames) {
        std::fill(out + frames, out + numFrames, 0.0f);
    }

    // Update telemetry meters with exponential smoothing.
    const float invN = 1.0f / static_cast<float>(frames);
    const float inDb = linearToDb(std::sqrt(inEnergy * invN));
    const float outDb = linearToDb(std::sqrt(outEnergy * invN));

    const float prevIn = inputRmsDb_.load(std::memory_order_relaxed);
    const float prevOut = outputRmsDb_.load(std::memory_order_relaxed);
    inputRmsDb_.store(prevIn * 0.65f + inDb * 0.35f, std::memory_order_relaxed);
    outputRmsDb_.store(prevOut * 0.65f + outDb * 0.35f, std::memory_order_relaxed);

    // Measure live latency from stream buffer sizes + timestamp drift.
    if (outputStream_ && inputStream_) {
        const int32_t sr = std::max(sampleRate_.load(std::memory_order_relaxed), 8000);
        const float totalFrames = static_cast<float>(
            outputStream_->getBufferSizeInFrames() + inputStream_->getBufferSizeInFrames()
        );
        const float hwMs = (totalFrames * 1000.0f) / static_cast<float>(sr);
        latencyMs_.store(hwMs, std::memory_order_relaxed);
    }

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* /*stream*/, oboe::Result result) {
    LOGW("Oboe stream error after close (%s); attempting seamless restart",
         oboe::convertToText(result));
    if (result == oboe::Result::ErrorDisconnected && isRunning_.load(std::memory_order_relaxed)) {
        const int32_t sr = requestedRate_.load(std::memory_order_relaxed);
        const bool mon = monitorOutputEnabled_.load(std::memory_order_relaxed);
        stop();
        start(sr, mon);
    }
}

void AudioEngine::setVoiceConversionEnabled(bool enabled) noexcept {
    conversionEnabled_.store(enabled, std::memory_order_relaxed);
}

void AudioEngine::setMonitorOutputEnabled(bool enabled) noexcept {
    monitorOutputEnabled_.store(enabled, std::memory_order_relaxed);
}

void AudioEngine::setAiBridgeEnabled(bool enabled) noexcept {
    if (!enabled) {
        aiInputRing_.reset();
        aiOutputRing_.reset();
    }
    aiBridgeEnabled_.store(enabled, std::memory_order_relaxed);
}

void AudioEngine::setPitchSemitones(float semitones) noexcept {
    pitchSemitones_.store(std::clamp(semitones, -12.0f, 12.0f), std::memory_order_relaxed);
}

void AudioEngine::setFormantSmoothness(float smoothness) noexcept {
    formantSmoothness_.store(std::clamp(smoothness, 0.0f, 1.0f), std::memory_order_relaxed);
}

void AudioEngine::setNoiseSuppression(float strength) noexcept {
    noiseSuppression_.store(std::clamp(strength, 0.0f, 1.0f), std::memory_order_relaxed);
}

void AudioEngine::setMicGainDb(float gainDb) noexcept {
    const float clamped = std::clamp(gainDb, -12.0f, 18.0f);
    micGainLinear_.store(std::pow(10.0f, clamped / 20.0f), std::memory_order_relaxed);
}

void AudioEngine::setWetDryMix(float wet) noexcept {
    wetMix_.store(std::clamp(wet, 0.0f, 1.0f), std::memory_order_relaxed);
}

int32_t AudioEngine::pullPreprocessedPcm(float* outBuffer, int32_t maxFrames) noexcept {
    if (!outBuffer || maxFrames <= 0) return 0;
    return static_cast<int32_t>(aiInputRing_.pop(outBuffer, static_cast<size_t>(maxFrames)));
}

int32_t AudioEngine::pushAiConvertedPcm(const float* inBuffer, int32_t frameCount) noexcept {
    if (!inBuffer || frameCount <= 0) return 0;
    return static_cast<int32_t>(aiOutputRing_.push(inBuffer, static_cast<size_t>(frameCount)));
}

EngineTelemetry AudioEngine::getTelemetry() const noexcept {
    int32_t xruns = 0;
    if (outputStream_) {
        auto r = outputStream_->getXRunCount();
        if (r) xruns += r.value();
    }
    if (inputStream_) {
        auto r = inputStream_->getXRunCount();
        if (r) xruns += r.value();
    }

    return EngineTelemetry{
        .inputRmsDb = inputRmsDb_.load(std::memory_order_relaxed),
        .outputRmsDb = outputRmsDb_.load(std::memory_order_relaxed),
        .latencyMs = latencyMs_.load(std::memory_order_relaxed),
        .xrunCount = xruns,
        .sampleRate = sampleRate_.load(std::memory_order_relaxed),
        .framesPerBurst = framesPerBurst_.load(std::memory_order_relaxed),
        .usingAAudio = usingAAudio_.load(std::memory_order_relaxed),
        .isRunning = isRunning_.load(std::memory_order_relaxed),
        .aiBridgeActive = aiBridgeEnabled_.load(std::memory_order_relaxed),
    };
}

float AudioEngine::linearToDb(float rms) noexcept {
    return std::max(-60.0f, 20.0f * std::log10(rms + 1e-6f));
}

}  // namespace voxmorph
