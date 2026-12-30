#include <jni.h>
#include <memory>
#include <vector>

#include "AudioEngine.h"

namespace {
std::unique_ptr<voxmorph::AudioEngine> gEngine;

voxmorph::AudioEngine* engine() {
    if (!gEngine) {
        gEngine = std::make_unique<voxmorph::AudioEngine>();
    }
    return gEngine.get();
}
}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_voxmorph_ai_audio_NativeAudioEngine_nativeStart(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint sampleRate,
    jboolean monitorOutput
) {
    return engine()->start(sampleRate, monitorOutput == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_voxmorph_ai_audio_NativeAudioEngine_nativeStop(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    engine()->stop();
}

JNIEXPORT void JNICALL
Java_com_voxmorph_ai_audio_NativeAudioEngine_nativeSetConversionEnabled(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jboolean enabled
) {
    engine()->setVoiceConversionEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_voxmorph_ai_audio_NativeAudioEngine_nativeSetMonitorOutput(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jboolean enabled
) {
    engine()->setMonitorOutputEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_voxmorph_ai_audio_NativeAudioEngine_nativeSetAiBridgeEnabled(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jboolean enabled
) {
    engine()->setAiBridgeEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_voxmorph_ai_audio_NativeAudioEngine_nativeSetParameters(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jfloat pitchSemitones,
    jfloat formantSmoothness,
    jfloat noiseSuppression,
    jfloat micGainDb,
    jfloat wetMix
) {
    auto* e = engine();
    e->setPitchSemitones(pitchSemitones);
    e->setFormantSmoothness(formantSmoothness);
    e->setNoiseSuppression(noiseSuppression);
    e->setMicGainDb(micGainDb);
    e->setWetDryMix(wetMix);
}

JNIEXPORT jint JNICALL
Java_com_voxmorph_ai_audio_NativeAudioEngine_nativePullPreprocessedPcm(
    JNIEnv* env,
    jobject /*thiz*/,
    jfloatArray outArray,
    jint maxFrames
) {
    if (!outArray || maxFrames <= 0) return 0;
    const jsize arrLen = env->GetArrayLength(outArray);
    const jint count = maxFrames < arrLen ? maxFrames : arrLen;

    jfloat* ptr = env->GetFloatArrayElements(outArray, nullptr);
    if (!ptr) return 0;
    const jint pulled = engine()->pullPreprocessedPcm(ptr, count);
    env->ReleaseFloatArrayElements(outArray, ptr, 0);
    return pulled;
}

JNIEXPORT jint JNICALL
Java_com_voxmorph_ai_audio_NativeAudioEngine_nativePushAiConvertedPcm(
    JNIEnv* env,
    jobject /*thiz*/,
    jfloatArray inArray,
    jint frameCount
) {
    if (!inArray || frameCount <= 0) return 0;
    const jsize arrLen = env->GetArrayLength(inArray);
    const jint count = frameCount < arrLen ? frameCount : arrLen;

    jfloat* ptr = env->GetFloatArrayElements(inArray, nullptr);
    if (!ptr) return 0;
    const jint pushed = engine()->pushAiConvertedPcm(ptr, count);
    env->ReleaseFloatArrayElements(inArray, ptr, JNI_ABORT);
    return pushed;
}

JNIEXPORT jfloatArray JNICALL
Java_com_voxmorph_ai_audio_NativeAudioEngine_nativeGetTelemetry(
    JNIEnv* env,
    jobject /*thiz*/
) {
    const auto t = engine()->getTelemetry();
    jfloat values[9] = {
        t.inputRmsDb,
        t.outputRmsDb,
        t.latencyMs,
        static_cast<float>(t.xrunCount),
        static_cast<float>(t.sampleRate),
        static_cast<float>(t.framesPerBurst),
        t.usingAAudio ? 1.0f : 0.0f,
        t.isRunning ? 1.0f : 0.0f,
        t.aiBridgeActive ? 1.0f : 0.0f
    };

    jfloatArray out = env->NewFloatArray(9);
    if (out) {
        env->SetFloatArrayRegion(out, 0, 9, values);
    }
    return out;
}

}  // extern "C"
