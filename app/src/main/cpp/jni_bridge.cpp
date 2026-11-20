#include <jni.h>
#include <string>
#include "AudioEngine.h"

static AudioEngine* gEngine = nullptr;

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_startEngine(JNIEnv* env, jobject, jint inId, jint outId) {
    if (!gEngine) gEngine = new AudioEngine();
    return gEngine->startEngine(inId, outId);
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
Java_com_stagereaper_console_NativeAudioBridge_setClickRoute(JNIEnv*, jobject, jint route) {
    if (gEngine) gEngine->setClickRoute(route);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setMetronome(JNIEnv*, jobject, jboolean active, jfloat bpm, jint beats) {
    if (gEngine) gEngine->setMetronome(active, bpm, beats);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setTestTone(JNIEnv*, jobject, jint mode) {
    if (gEngine) gEngine->setTestTone(mode);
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

}

