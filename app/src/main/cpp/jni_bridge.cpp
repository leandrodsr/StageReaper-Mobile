#include <jni.h>
#include <string>
#include "AudioEngine.h"

static AudioEngine* gEngine = nullptr;

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_startEngine(JNIEnv*, jobject, jint inId, jboolean inEnabled, jint outId, jboolean outEnabled, jboolean isOutputUsb) {
    if (!gEngine) gEngine = new AudioEngine();
    return gEngine->startEngine(inId, inEnabled, outId, outEnabled, isOutputUsb);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_stopEngine(JNIEnv*, jobject) {
    if (gEngine) gEngine->stopEngine();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setInputTrimDb(JNIEnv*, jobject, jfloat db) {
    if (gEngine) gEngine->setInputTrimDb(db);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setPhaseInvert(JNIEnv*, jobject, jboolean inv) {
    if (gEngine) gEngine->setPhaseInvert(inv);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setMonitorInputMute(JNIEnv*, jobject, jboolean mute) {
    if (gEngine) gEngine->setMonitorInputMute(mute);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setNoiseGate(JNIEnv*, jobject, jfloat threshDb, jfloat releaseMs) {
    if (gEngine) gEngine->setNoiseGate(threshDb, releaseMs);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setHpfFreq(JNIEnv*, jobject, jfloat freq) {
    if (gEngine) gEngine->setHpfFreq(freq);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setEqBand(JNIEnv*, jobject, jint idx, jfloat freq, jfloat q, jfloat gain) {
    if (gEngine) gEngine->setEqBand(idx, freq, q, gain);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setCompressor(JNIEnv*, jobject, jfloat thresh, jfloat ratio, jfloat makeup) {
    if (gEngine) gEngine->setCompressor(thresh, ratio, makeup);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setOutputLimiterDb(JNIEnv*, jobject, jfloat ceilingDb) {
    if (gEngine) gEngine->setOutputLimiterDb(ceilingDb);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setClickRoute(JNIEnv*, jobject, jint route) {
    if (gEngine) gEngine->setClickRoute(route);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsRoute(JNIEnv*, jobject, jint route) {
    if (gEngine) gEngine->setVsRoute(route);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setMetronome(JNIEnv*, jobject, jboolean active, jfloat bpm, jint beats, jint subdivision, jboolean accentFirst, jfloat volume) {
    if (gEngine) gEngine->setMetronome(active, bpm, beats, subdivision, accentFirst, volume);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_resetClickPhase(JNIEnv*, jobject) {
    if (gEngine) gEngine->resetClickPhase();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nudgeClickPhaseMs(JNIEnv*, jobject, jfloat deltaMs) {
    if (gEngine) gEngine->nudgeClickPhaseMs(deltaMs);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setTestTone(JNIEnv*, jobject, jint mode) {
    if (gEngine) gEngine->setTestTone(mode);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_loadVsTrack(JNIEnv* env, jobject, jshortArray pcmData, jint sourceSampleRate) {
    if (!gEngine) gEngine = new AudioEngine();
    if (!pcmData) return;
    jsize len = env->GetArrayLength(pcmData);
    if (len < 2) return;
    jshort* ptr = env->GetShortArrayElements(pcmData, nullptr);
    gEngine->loadVsTrack(reinterpret_cast<const int16_t*>(ptr), len / 2, sourceSampleRate);
    env->ReleaseShortArrayElements(pcmData, ptr, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_unloadVsTrack(JNIEnv*, jobject) {
    if (gEngine) gEngine->unloadVsTrack();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsPlayback(JNIEnv*, jobject, jboolean playing) {
    if (gEngine) gEngine->setVsPlayback(playing);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_seekVsSeconds(JNIEnv*, jobject, jfloat seconds) {
    if (gEngine) gEngine->seekVsSeconds(seconds);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsVolume(JNIEnv*, jobject, jfloat volume) {
    if (gEngine) gEngine->setVsVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsSpeed(JNIEnv*, jobject, jfloat speed) {
    if (gEngine) gEngine->setVsSpeed(speed);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsLoop(JNIEnv*, jobject, jboolean enabled, jfloat startSec, jfloat endSec) {
    if (gEngine) gEngine->setVsLoop(enabled, startSec, endSec);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsBeatSync(JNIEnv*, jobject, jboolean enabled) {
    if (gEngine) gEngine->setVsBeatSync(enabled);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getVsPositionSec(JNIEnv*, jobject) {
    return gEngine ? gEngine->getVsPositionSec() : 0.0f;
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getVsDurationSec(JNIEnv*, jobject) {
    return gEngine ? gEngine->getVsDurationSec() : 0.0f;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_isVsPlaying(JNIEnv*, jobject) {
    return gEngine ? gEngine->isVsPlaying() : false;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setTunerMode(JNIEnv*, jobject, jint mode) {
    if (gEngine) gEngine->setTunerMode(mode);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getDetectedPitchHz(JNIEnv*, jobject) {
    return gEngine ? gEngine->getDetectedPitchHz() : 0.0f;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_startRecording(JNIEnv* env, jobject, jstring dir, jstring name, jint mins) {
    if (!gEngine) return false;
    const char* cDir = env->GetStringUTFChars(dir, nullptr);
    const char* cName = env->GetStringUTFChars(name, nullptr);
    bool ok = gEngine->startRecording(cDir, cName, mins);
    env->ReleaseStringUTFChars(dir, cDir);
    env->ReleaseStringUTFChars(name, cName);
    return ok;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_splitNewChapter(JNIEnv*, jobject) {
    if (gEngine) gEngine->splitNewChapter();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_stopRecording(JNIEnv*, jobject) {
    if (gEngine) gEngine->stopRecording();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getInputPeakDb(JNIEnv*, jobject) {
    return gEngine ? gEngine->getInputPeakDb() : -96.0f;
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getGainReductionDb(JNIEnv*, jobject) {
    return gEngine ? gEngine->getGainReductionDb() : 0.0f;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getCurrentChapter(JNIEnv*, jobject) {
    return gEngine ? gEngine->getCurrentChapter() : 1;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getCurrentBeat(JNIEnv*, jobject) {
    return gEngine ? gEngine->getCurrentBeat() : 0;
}

}
