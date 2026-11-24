#include <jni.h>
#include <memory>
#include "AudioEngine.h"

namespace {
    std::unique_ptr<AudioEngine> gEngine;

    AudioEngine* getEngine() {
        if (!gEngine) {
            gEngine = std::make_unique<AudioEngine>();
        }
        return gEngine.get();
    }
}

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStartEngine(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean enableInput, jboolean enableOutput) {
    return getEngine()->startEngine(enableInput == JNI_TRUE, enableOutput == JNI_TRUE)
           ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStopEngine(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    getEngine()->stopEngine();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeRestartOnDeviceChange(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    getEngine()->restartOnDeviceChange();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetPreferredDevices(
        JNIEnv* /*env*/, jobject /*thiz*/, jint inputDeviceId, jint outputDeviceId) {
    getEngine()->setPreferredDevices(static_cast<int>(inputDeviceId), static_cast<int>(outputDeviceId));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetInputEnabled(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean enabled) {
    getEngine()->setInputEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetOutputEnabled(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean enabled) {
    getEngine()->setOutputEnabled(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsInputEnabled(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isInputEnabled() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsOutputEnabled(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isOutputEnabled() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsOutputStreamActive(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isOutputStreamActive() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsInputStreamActive(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isInputStreamActive() ? JNI_TRUE : JNI_FALSE;
}

// Metrônomo
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMetronomePlaying(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean playing) {
    getEngine()->setMetronomePlaying(playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetBpm(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat bpm) {
    getEngine()->setBpm(static_cast<float>(bpm));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetTimeSignature(
        JNIEnv* /*env*/, jobject /*thiz*/, jint numerator, jint denominator) {
    getEngine()->setTimeSignature(static_cast<int>(numerator), static_cast<int>(denominator));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAccentFirstBeat(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean enabled) {
    getEngine()->setAccentFirstBeat(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetClickVolume(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat volume) {
    getEngine()->setClickVolume(static_cast<float>(volume));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetClickRouting(
        JNIEnv* /*env*/, jobject /*thiz*/, jint mode) {
    getEngine()->setClickRouting(static_cast<int>(mode));
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCurrentBeat(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jint>(getEngine()->getCurrentBeat());
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsMetronomePlaying(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isMetronomePlaying() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsAccentFirstBeat(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isAccentFirstBeat() ? JNI_TRUE : JNI_FALSE;
}

// Backing Track / VS
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeLoadVsTrack(
        JNIEnv* env, jobject /*thiz*/, jshortArray interleavedData, jint numFrames, jint channels) {
    if (!interleavedData || numFrames <= 0 || channels <= 0) {
        getEngine()->unloadVsTrack();
        return;
    }
    jshort* elements = env->GetShortArrayElements(interleavedData, nullptr);
    if (!elements) return;
    getEngine()->loadVsTrack(
            reinterpret_cast<const int16_t*>(elements),
            static_cast<int>(numFrames),
            static_cast<int>(channels));
    env->ReleaseShortArrayElements(interleavedData, elements, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeUnloadVsTrack(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    getEngine()->unloadVsTrack();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsPlaying(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean playing) {
    getEngine()->setVsPlaying(playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSeekVs(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat positionSec) {
    getEngine()->seekVs(static_cast<float>(positionSec));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsVolume(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat volume) {
    getEngine()->setVsVolume(static_cast<float>(volume));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsRouting(
        JNIEnv* /*env*/, jobject /*thiz*/, jint mode) {
    getEngine()->setVsRouting(static_cast<int>(mode));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsPlaybackRate(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat rate) {
    getEngine()->setVsPlaybackRate(static_cast<float>(rate));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsLoop(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean enabled, jfloat startSec, jfloat endSec) {
    getEngine()->setVsLoop(
            enabled == JNI_TRUE,
            static_cast<float>(startSec),
            static_cast<float>(endSec));
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVsPositionSec(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine()->getVsPositionSec());
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVsDurationSec(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine()->getVsDurationSec());
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsVsPlaying(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isVsPlaying() ? JNI_TRUE : JNI_FALSE;
}

// Master e DSP da Entrada
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMasterVolume(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat volume) {
    getEngine()->setMasterVolume(static_cast<float>(volume));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetInputGainDb(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat gainDb) {
    getEngine()->setInputGainDb(static_cast<float>(gainDb));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetEqBandsDb(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat lowDb, jfloat midDb, jfloat highDb) {
    getEngine()->setEqBandsDb(
            static_cast<float>(lowDb),
            static_cast<float>(midDb),
            static_cast<float>(highDb));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetDynamics(
        JNIEnv* /*env*/, jobject /*thiz*/,
        jboolean hpfEnabled, jboolean gateEnabled, jboolean compEnabled, jboolean limiterEnabled) {
    getEngine()->setDynamics(
            hpfEnabled == JNI_TRUE,
            gateEnabled == JNI_TRUE,
            compEnabled == JNI_TRUE,
            limiterEnabled == JNI_TRUE);
}

// Telemetria e Afinador
JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputLevelDb(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine()->getInputLevelDb());
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCompressorGrDb(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine()->getCompressorGrDb());
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedPitchHz(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine()->getDetectedPitchHz());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetOutputSampleRate(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jint>(getEngine()->getOutputSampleRate());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputSampleRate(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jint>(getEngine()->getInputSampleRate());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputChannelCount(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jint>(getEngine()->getInputChannelCount());
}

// Tom de Referência do Afinador
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativePlayReferenceTone(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat freqHz, jfloat durationSec) {
    getEngine()->playReferenceTone(static_cast<float>(freqHz), static_cast<float>(durationSec));
}

// Gravação WAV (Matriz: Entrada + VS + Click)
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStartRecording(
        JNIEnv* /*env*/, jobject /*thiz*/,
        jboolean includeInput, jboolean includeVs, jboolean includeClick, jboolean stereo) {
    getEngine()->startRecording(
            includeInput == JNI_TRUE,
            includeVs == JNI_TRUE,
            includeClick == JNI_TRUE,
            stereo == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStopRecording(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    getEngine()->stopRecording();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsRecording(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isRecording() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeDrainRecordingBuffer(
        JNIEnv* env, jobject /*thiz*/, jshortArray outBuffer, jint maxSamples) {
    if (!outBuffer || maxSamples <= 0) return 0;
    jshort* elements = env->GetShortArrayElements(outBuffer, nullptr);
    if (!elements) return 0;
    int count = getEngine()->drainRecordingBuffer(reinterpret_cast<int16_t*>(elements), maxSamples);
    env->ReleaseShortArrayElements(outBuffer, elements, 0);
    return count;
}

} // extern "C"
