#include <jni.h>
#include <string>
#include "AudioEngine.h"

static AudioEngine* gEngine = nullptr;

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_startEngine(
        JNIEnv* /* env */, jobject /* thiz */,
        jint inDeviceId, jboolean inEnabled,
        jint outDeviceId, jboolean outEnabled,
        jboolean isOutputUsb) {
    if (!gEngine) {
        gEngine = new AudioEngine();
    }
    return static_cast<jboolean>(gEngine->startEngine(
            inDeviceId, inEnabled == JNI_TRUE,
            outDeviceId, outEnabled == JNI_TRUE,
            isOutputUsb == JNI_TRUE));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_stopEngine(JNIEnv* /* env */, jobject /* thiz */) {
    if (gEngine) {
        gEngine->stopEngine();
        delete gEngine;
        gEngine = nullptr;
    }
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_isEngineRunning(JNIEnv* /* env */, jobject /* thiz */) {
    return static_cast<jboolean>(gEngine && gEngine->isRunning());
}

// --- Channel Strip Modular ---

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setInputTrimDb(JNIEnv* /* env */, jobject /* thiz */, jfloat db) {
    if (gEngine) gEngine->setInputTrimDb(db);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setPhaseInvert(JNIEnv* /* env */, jobject /* thiz */, jboolean invert) {
    if (gEngine) gEngine->setPhaseInvert(invert == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setMonitorInputMute(JNIEnv* /* env */, jobject /* thiz */, jboolean mute) {
    if (gEngine) gEngine->setMonitorInputMute(mute == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setNoiseGate(JNIEnv* /* env */, jobject /* thiz */, jboolean enabled, jfloat thresholdDb, jfloat releaseMs) {
    if (gEngine) gEngine->setNoiseGate(enabled == JNI_TRUE, thresholdDb, releaseMs);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setHpf(JNIEnv* /* env */, jobject /* thiz */, jboolean enabled, jfloat freqHz) {
    if (gEngine) gEngine->setHpf(enabled == JNI_TRUE, freqHz);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setEqEnabled(JNIEnv* /* env */, jobject /* thiz */, jboolean enabled) {
    if (gEngine) gEngine->setEqEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setEqBand(JNIEnv* /* env */, jobject /* thiz */, jint bandIndex, jfloat freq, jfloat q, jfloat gainDb) {
    if (gEngine) gEngine->setEqBand(bandIndex, freq, q, gainDb);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setCompressor(JNIEnv* /* env */, jobject /* thiz */, jboolean enabled, jfloat thresholdDb, jfloat ratio, jfloat makeupDb) {
    if (gEngine) gEngine->setCompressor(enabled == JNI_TRUE, thresholdDb, ratio, makeupDb);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setOutputLimiter(JNIEnv* /* env */, jobject /* thiz */, jboolean enabled, jfloat ceilingDb) {
    if (gEngine) gEngine->setOutputLimiter(enabled == JNI_TRUE, ceilingDb);
}

// --- Roteamento & Relógio Mestre ---

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setClickRoute(JNIEnv* /* env */, jobject /* thiz */, jint route) {
    if (gEngine) gEngine->setClickRoute(route);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsRoute(JNIEnv* /* env */, jobject /* thiz */, jint route) {
    if (gEngine) gEngine->setVsRoute(route);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setMetronome(
        JNIEnv* /* env */, jobject /* thiz */,
        jboolean active, jfloat bpm, jint beatsPerBar, jint subdivision,
        jboolean accentFirst, jfloat volume) {
    if (gEngine) {
        gEngine->setMetronome(active == JNI_TRUE, bpm, beatsPerBar, subdivision, accentFirst == JNI_TRUE, volume);
    }
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_resetClickPhase(JNIEnv* /* env */, jobject /* thiz */) {
    if (gEngine) gEngine->resetClickPhase();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nudgeClickPhaseMs(JNIEnv* /* env */, jobject /* thiz */, jfloat deltaMs) {
    if (gEngine) gEngine->nudgeClickPhaseMs(deltaMs);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setTestTone(JNIEnv* /* env */, jobject /* thiz */, jint mode) {
    if (gEngine) gEngine->setTestTone(mode);
}

// --- Player de VS Nativo C++ ---

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_loadVsTrack(
        JNIEnv* env, jobject /* thiz */,
        jshortArray pcmData, jint numFrames, jint sourceSampleRate) {
    if (!gEngine || !pcmData) return;
    jshort* elements = env->GetShortArrayElements(pcmData, nullptr);
    if (elements) {
        gEngine->loadVsTrack(reinterpret_cast<const int16_t*>(elements), numFrames, sourceSampleRate);
        env->ReleaseShortArrayElements(pcmData, elements, JNI_ABORT);
    }
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_unloadVsTrack(JNIEnv* /* env */, jobject /* thiz */) {
    if (gEngine) gEngine->unloadVsTrack();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsPlayback(JNIEnv* /* env */, jobject /* thiz */, jboolean playing) {
    if (gEngine) gEngine->setVsPlayback(playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_startVsWithCountIn(JNIEnv* /* env */, jobject /* thiz */) {
    if (gEngine) gEngine->startVsWithCountIn();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_seekVsSeconds(JNIEnv* /* env */, jobject /* thiz */, jfloat seconds) {
    if (gEngine) gEngine->seekVsSeconds(seconds);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsVolume(JNIEnv* /* env */, jobject /* thiz */, jfloat volume) {
    if (gEngine) gEngine->setVsVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsSpeed(JNIEnv* /* env */, jobject /* thiz */, jfloat speed) {
    if (gEngine) gEngine->setVsSpeed(speed);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsLoop(JNIEnv* /* env */, jobject /* thiz */, jboolean enabled, jfloat startSec, jfloat endSec) {
    if (gEngine) gEngine->setVsLoop(enabled == JNI_TRUE, startSec, endSec);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsBeatSync(JNIEnv* /* env */, jobject /* thiz */, jboolean enabled) {
    if (gEngine) gEngine->setVsBeatSync(enabled == JNI_TRUE);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getVsPositionSec(JNIEnv* /* env */, jobject /* thiz */) {
    return gEngine ? gEngine->getVsPositionSec() : 0.0f;
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getVsDurationSec(JNIEnv* /* env */, jobject /* thiz */) {
    return gEngine ? gEngine->getVsDurationSec() : 0.0f;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_isVsPlaying(JNIEnv* /* env */, jobject /* thiz */) {
    return static_cast<jboolean>(gEngine && gEngine->isVsPlaying());
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_isCountInActive(JNIEnv* /* env */, jobject /* thiz */) {
    return static_cast<jboolean>(gEngine && gEngine->isCountInActive());
}

// --- Afinador ---

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setTunerMode(JNIEnv* /* env */, jobject /* thiz */, jint mode) {
    if (gEngine) gEngine->setTunerMode(mode);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getDetectedPitchHz(JNIEnv* /* env */, jobject /* thiz */) {
    return gEngine ? gEngine->getDetectedPitchHz() : 0.0f;
}

// --- Gravador WAV Blindado + Matriz ---

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_startRecording(
        JNIEnv* env, jobject /* thiz */,
        jstring directory, jstring baseName, jint chapterMinutes, jint formatMode) {
    if (!gEngine) return JNI_FALSE;
    const char* dirChars = env->GetStringUTFChars(directory, nullptr);
    const char* nameChars = env->GetStringUTFChars(baseName, nullptr);
    std::string dirStr(dirChars ? dirChars : "");
    std::string nameStr(nameChars ? nameChars : "Take");
    if (dirChars) env->ReleaseStringUTFChars(directory, dirChars);
    if (nameChars) env->ReleaseStringUTFChars(baseName, nameChars);
    return static_cast<jboolean>(gEngine->startRecording(dirStr, nameStr, chapterMinutes, formatMode));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setRecordMatrix(
        JNIEnv* /* env */, jobject /* thiz */,
        jboolean recInput, jfloat inVol,
        jboolean recVs, jfloat vsVol,
        jboolean recClick, jfloat clickVol) {
    if (gEngine) {
        gEngine->setRecordMatrix(
                recInput == JNI_TRUE, inVol,
                recVs == JNI_TRUE, vsVol,
                recClick == JNI_TRUE, clickVol);
    }
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_splitNewChapter(JNIEnv* /* env */, jobject /* thiz */) {
    if (gEngine) gEngine->splitNewChapter();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_stopRecording(JNIEnv* /* env */, jobject /* thiz */) {
    if (gEngine) gEngine->stopRecording();
}

// --- Telemetria ---

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getInputPeakDb(JNIEnv* /* env */, jobject /* thiz */) {
    return gEngine ? gEngine->getInputPeakDb() : -96.0f;
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getGainReductionDb(JNIEnv* /* env */, jobject /* thiz */) {
    return gEngine ? gEngine->getGainReductionDb() : 0.0f;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getCurrentChapter(JNIEnv* /* env */, jobject /* thiz */) {
    return gEngine ? gEngine->getCurrentChapter() : 1;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getCurrentBeat(JNIEnv* /* env */, jobject /* thiz */) {
    return gEngine ? gEngine->getCurrentBeat() : 0;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getDetectedInputChannels(JNIEnv* /* env */, jobject /* thiz */) {
    return gEngine ? gEngine->getDetectedInputChannels() : 1;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getActiveSampleRate(JNIEnv* /* env */, jobject /* thiz */) {
    return gEngine ? gEngine->getActiveSampleRate() : 48000;
}

} // extern "C"
