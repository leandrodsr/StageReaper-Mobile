#include <jni.h>
#include <string>
#include "AudioEngine.h"

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_startEngine(
        JNIEnv *, jobject,
        jint inDeviceId, jboolean inEnabled,
        jint outDeviceId, jboolean outEnabled,
        jboolean isOutputUsb) {
    return AudioEngine::getInstance().startEngine(
            inDeviceId, inEnabled == JNI_TRUE,
            outDeviceId, outEnabled == JNI_TRUE,
            isOutputUsb == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_stopEngine(JNIEnv *, jobject) {
    AudioEngine::getInstance().stopEngine();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_isEngineRunning(JNIEnv *, jobject) {
    return AudioEngine::getInstance().isEngineRunning() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getActiveSampleRate(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getActiveSampleRate();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setInputTrimDb(JNIEnv *, jobject, jfloat db) {
    AudioEngine::getInstance().setInputTrimDb(db);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setMonitorInputMute(JNIEnv *, jobject, jboolean mute) {
    AudioEngine::getInstance().setMonitorInputMute(mute == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setMonitorGain(JNIEnv *, jobject, jfloat gain) {
    AudioEngine::getInstance().setMonitorGain(gain);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setHpf(JNIEnv *, jobject, jboolean enabled, jfloat freqHz) {
    AudioEngine::getInstance().setHpf(enabled == JNI_TRUE, freqHz);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setNoiseGate(JNIEnv *, jobject, jboolean enabled, jfloat threshDb, jfloat releaseMs) {
    AudioEngine::getInstance().setNoiseGate(enabled == JNI_TRUE, threshDb, releaseMs);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setCompressor(JNIEnv *, jobject, jboolean enabled, jfloat threshDb, jfloat ratio, jfloat makeupDb) {
    AudioEngine::getInstance().setCompressor(enabled == JNI_TRUE, threshDb, ratio, makeupDb);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setOutputLimiter(JNIEnv *, jobject, jboolean enabled, jfloat ceilingDb) {
    AudioEngine::getInstance().setOutputLimiter(enabled == JNI_TRUE, ceilingDb);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setMetronome(JNIEnv *, jobject, jboolean active, jfloat bpm, jint beatsPerBar, jint subdivision, jboolean accentFirst, jfloat volume) {
    AudioEngine::getInstance().setMetronome(active == JNI_TRUE, bpm, beatsPerBar, subdivision, accentFirst == JNI_TRUE, volume);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setTimeSignatureDenominator(JNIEnv *, jobject, jint denominator) {
    AudioEngine::getInstance().setTimeSignatureDenominator(denominator);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setBeatAccent(JNIEnv *, jobject, jint beatIndex, jint accentType) {
    AudioEngine::getInstance().setBeatAccent(beatIndex, accentType);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nudgeMetronomeMs(JNIEnv *, jobject, jfloat deltaMs) {
    AudioEngine::getInstance().nudgeMetronomeMs(deltaMs);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setClickRoute(JNIEnv *, jobject, jint route) {
    AudioEngine::getInstance().setClickRoute(route);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsRoute(JNIEnv *, jobject, jint route) {
    AudioEngine::getInstance().setVsRoute(route);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_loadVsTrack(JNIEnv *env, jobject, jfloatArray pcmStereo, jint numFrames, jint sampleRate) {
    jfloat *ptr = env->GetFloatArrayElements(pcmStereo, nullptr);
    if (ptr) {
        AudioEngine::getInstance().loadVsTrack(ptr, numFrames, sampleRate);
        env->ReleaseFloatArrayElements(pcmStereo, ptr, JNI_ABORT);
    }
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsPlayback(JNIEnv *, jobject, jboolean playing) {
    AudioEngine::getInstance().setVsPlayback(playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_startVsWithCountIn(JNIEnv *, jobject) {
    AudioEngine::getInstance().startVsWithCountIn();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_seekVsSeconds(JNIEnv *, jobject, jfloat sec) {
    AudioEngine::getInstance().seekVsSeconds(sec);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsVolume(JNIEnv *, jobject, jfloat vol) {
    AudioEngine::getInstance().setVsVolume(vol);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsSpeed(JNIEnv *, jobject, jfloat speed) {
    AudioEngine::getInstance().setVsSpeed(speed);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setVsLoop(JNIEnv *, jobject, jboolean enabled, jfloat startSec, jfloat endSec) {
    AudioEngine::getInstance().setVsLoop(enabled == JNI_TRUE, startSec, endSec);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getVsDurationSec(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getVsDurationSec();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getVsPositionSec(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getVsPositionSec();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_isVsPlaying(JNIEnv *, jobject) {
    return AudioEngine::getInstance().isVsPlaying() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_isCountInActive(JNIEnv *, jobject) {
    return AudioEngine::getInstance().isCountInActive() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setTunerMode(JNIEnv *, jobject, jint mode) {
    AudioEngine::getInstance().setTunerMode(mode);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getDetectedPitchHz(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getDetectedPitchHz();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setReferenceTone(JNIEnv *, jobject, jboolean active, jfloat freqHz) {
    AudioEngine::getInstance().setReferenceTone(active == JNI_TRUE, freqHz);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_setRecordMatrix(JNIEnv *, jobject, jboolean recIn, jfloat inVol, jboolean recVs, jfloat vsVol, jboolean recClick, jfloat clickVol) {
    AudioEngine::getInstance().setRecordMatrix(recIn == JNI_TRUE, inVol, recVs == JNI_TRUE, vsVol, recClick == JNI_TRUE, clickVol);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_startRecording(JNIEnv *env, jobject, jstring dirPath, jstring baseName, jint chapterMin, jint formatMode) {
    const char *d = env->GetStringUTFChars(dirPath, nullptr);
    const char *b = env->GetStringUTFChars(baseName, nullptr);
    std::string sDir = d ? d : "";
    std::string sBase = b ? b : "StageTake";
    if (d) env->ReleaseStringUTFChars(dirPath, d);
    if (b) env->ReleaseStringUTFChars(baseName, b);
    return AudioEngine::getInstance().startRecording(sDir, sBase, chapterMin, formatMode) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_splitNewChapter(JNIEnv *, jobject) {
    AudioEngine::getInstance().splitNewChapter();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_stopRecording(JNIEnv *, jobject) {
    AudioEngine::getInstance().stopRecording();
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getCurrentChapter(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getCurrentChapter();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getInputPeakDb(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getInputPeakDb();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getGainReductionDb(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getGainReductionDb();
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_getCurrentBeat(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getCurrentBeat();
}

} // extern "C"
