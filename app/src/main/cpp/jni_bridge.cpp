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
    return getEngine()->startEngine(enableInput == JNI_TRUE, enableOutput == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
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

// Metrônomo e Auto-Sync Multi-Banda Estabilizado
// A seleção da fonte é apenas encaminhada ao AudioEngine; não ativa a captura do mic.
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMetronomePlaying(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean playing) {
    getEngine()->setMetronomePlaying(playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetBpm(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat bpm) {
    getEngine()->setBpm(bpm);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetManualBpm(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat bpm) {
    getEngine()->setManualBpm(bpm);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAutoSyncBpmEnabled(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean enabled) {
    getEngine()->setAutoSyncBpmEnabled(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsAutoSyncBpmEnabled(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isAutoSyncBpmEnabled() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAutoSyncSource(
        JNIEnv* /*env*/, jobject /*thiz*/, jint sourceMode) {
    getEngine()->setAutoSyncSource(sourceMode);
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetAutoSyncSource(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getAutoSyncSource();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAutoSyncBandMode(
        JNIEnv* /*env*/, jobject /*thiz*/, jint bandMode) {
    getEngine()->setAutoSyncBandMode(bandMode);
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetAutoSyncBandMode(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getAutoSyncBandMode();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAutoSyncSensitivity(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat sensitivity) {
    getEngine()->setAutoSyncSensitivity(sensitivity);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetAutoSyncSensitivity(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getAutoSyncSensitivity();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetBpm(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getBpm();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedBpm(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getDetectedBpm();
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedBeatCounter(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getDetectedBeatCounter();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeResetBeatDetector(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    getEngine()->resetBeatDetector();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStartCountIn(
        JNIEnv* /*env*/, jobject /*thiz*/, jint bars, jboolean startVsAfter, jboolean keepClickAfter) {
    getEngine()->startCountIn(bars, startVsAfter == JNI_TRUE, keepClickAfter == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsCountingIn(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isCountingIn() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCountInBeatsRemaining(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getCountInBeatsRemaining();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetTimeSignature(
        JNIEnv* /*env*/, jobject /*thiz*/, jint numerator, jint denominator) {
    getEngine()->setTimeSignature(numerator, denominator);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetSubdivision(
        JNIEnv* /*env*/, jobject /*thiz*/, jint subdivision) {
    getEngine()->setSubdivision(subdivision);
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetSubdivision(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getSubdivision();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAccentFirstBeat(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean enabled) {
    getEngine()->setAccentFirstBeat(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsAccentFirstBeat(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isAccentFirstBeat() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetClickVolume(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat volume) {
    getEngine()->setClickVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetClickRouting(
        JNIEnv* /*env*/, jobject /*thiz*/, jint mode) {
    getEngine()->setClickRouting(mode);
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCurrentBeat(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getCurrentBeat();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsMetronomePlaying(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isMetronomePlaying() ? JNI_TRUE : JNI_FALSE;
}

// Backing Track / VS
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeLoadVsTrack(
        JNIEnv* env, jobject /*thiz*/, jshortArray pcmData, jint numFrames, jint channels) {
    if (!pcmData || numFrames <= 0 || channels <= 0) return;
    jshort* elements = env->GetShortArrayElements(pcmData, nullptr);
    if (!elements) return;
    getEngine()->loadVsTrack(reinterpret_cast<const int16_t*>(elements), numFrames, channels);
    env->ReleaseShortArrayElements(pcmData, elements, JNI_ABORT);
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
    getEngine()->seekVs(positionSec);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsVolume(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat volume) {
    getEngine()->setVsVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsRouting(
        JNIEnv* /*env*/, jobject /*thiz*/, jint mode) {
    getEngine()->setVsRouting(mode);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsPlaybackRate(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat rate) {
    getEngine()->setVsPlaybackRate(rate);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsLoop(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean enabled, jfloat startSec, jfloat endSec) {
    getEngine()->setVsLoop(enabled == JNI_TRUE, startSec, endSec);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVsPositionSec(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getVsPositionSec();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVsDurationSec(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getVsDurationSec();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsVsPlaying(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isVsPlaying() ? JNI_TRUE : JNI_FALSE;
}

// Master, Monitoração Direta e DSP da Entrada
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMasterVolume(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat volume) {
    getEngine()->setMasterVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetInputMonitorEnabled(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean enabled) {
    getEngine()->setInputMonitorEnabled(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsInputMonitorEnabled(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->isInputMonitorEnabled() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetInputMonitorVolume(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat volume) {
    getEngine()->setInputMonitorVolume(volume);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputMonitorVolume(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getInputMonitorVolume();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetInputGainDb(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat gainDb) {
    getEngine()->setInputGainDb(gainDb);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetEqBandsDb(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat lowDb, jfloat midDb, jfloat highDb) {
    getEngine()->setEqBandsDb(lowDb, midDb, highDb);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetDynamics(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean hpfEnabled, jboolean gateEnabled, jboolean compEnabled, jboolean limiterEnabled) {
    getEngine()->setDynamics(
            hpfEnabled == JNI_TRUE,
            gateEnabled == JNI_TRUE,
            compEnabled == JNI_TRUE,
            limiterEnabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetGateThresholdDb(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat thresholdDb) {
    getEngine()->setGateThresholdDb(thresholdDb);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetGateThresholdDb(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getGateThresholdDb();
}

// Telemetria e Afinador
JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputLevelDb(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getInputLevelDb();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCompressorGrDb(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getCompressorGrDb();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedPitchHz(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getDetectedPitchHz();
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetOutputSampleRate(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getOutputSampleRate();
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputSampleRate(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getInputSampleRate();
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputChannelCount(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine()->getInputChannelCount();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativePlayReferenceTone(
        JNIEnv* /*env*/, jobject /*thiz*/, jfloat freqHz, jfloat durationSec) {
    getEngine()->playReferenceTone(freqHz, durationSec);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativePlayStartupRockRiff(
        JNIEnv* /*env*/, jobject /*thiz*/) {
    getEngine()->playStartupRockRiff();
}

// Gravação WAV (Matriz 3 Fontes Independentes: Entrada / VS / Click)
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStartRecording(
        JNIEnv* /*env*/, jobject /*thiz*/, jboolean includeInput, jboolean includeVs, jboolean includeClick, jboolean stereo) {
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
