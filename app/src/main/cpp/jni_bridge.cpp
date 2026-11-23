#include <jni.h>
#include <string>
#include "AudioEngine.h"

extern "C" {

// Ciclo de vida & Hardware
JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStartEngine(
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
Java_com_stagereaper_console_NativeAudioBridge_nativeStopEngine(JNIEnv *, jobject) {
    AudioEngine::getInstance().stopEngine();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsEngineRunning(JNIEnv *, jobject) {
    return AudioEngine::getInstance().isEngineRunning() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetActiveSampleRate(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getActiveSampleRate();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetEstimatedLatencyMs(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getEstimatedLatencyMs();
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedInputChannels(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getDetectedInputChannels();
}

// Entrada, Joyo Momix Mono & Monitoramento
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMonoInputMirror(JNIEnv *, jobject, jboolean mirrorLtoBoth) {
    AudioEngine::getInstance().setMonoInputMirror(mirrorLtoBoth == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetInputTrimDb(JNIEnv *, jobject, jfloat db) {
    AudioEngine::getInstance().setInputTrimDb(db);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMonitorInputMute(JNIEnv *, jobject, jboolean mute) {
    AudioEngine::getInstance().setMonitorInputMute(mute == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMonitorGain(JNIEnv *, jobject, jfloat gain) {
    AudioEngine::getInstance().setMonitorGain(gain);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMasterVolume(JNIEnv *, jobject, jfloat gain) {
    AudioEngine::getInstance().setMasterVolume(gain);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetPanicMute(JNIEnv *, jobject, jboolean panicMute) {
    AudioEngine::getInstance().setPanicMute(panicMute == JNI_TRUE);
}

// Channel Strip (HPF, EQ 3 Bandas, Gate, Compressor, Limiter)
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetHpf(JNIEnv *, jobject, jboolean enabled, jfloat freqHz) {
    AudioEngine::getInstance().setHpf(enabled == JNI_TRUE, freqHz);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetEq3Band(
        JNIEnv *, jobject,
        jboolean enabled, jfloat lowDb, jfloat midDb, jfloat highDb) {
    AudioEngine::getInstance().setEq3Band(enabled == JNI_TRUE, lowDb, midDb, highDb);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetNoiseGate(
        JNIEnv *, jobject,
        jboolean enabled, jfloat threshDb, jfloat releaseMs) {
    AudioEngine::getInstance().setNoiseGate(enabled == JNI_TRUE, threshDb, releaseMs);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetCompressor(
        JNIEnv *, jobject,
        jboolean enabled, jfloat threshDb, jfloat ratio, jfloat makeupDb) {
    AudioEngine::getInstance().setCompressor(enabled == JNI_TRUE, threshDb, ratio, makeupDb);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetOutputLimiter(
        JNIEnv *, jobject,
        jboolean enabled, jfloat ceilingDb) {
    AudioEngine::getInstance().setOutputLimiter(enabled == JNI_TRUE, ceilingDb);
}

// Metrônomo Mestre & Alinhamento
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMetronome(
        JNIEnv *, jobject,
        jboolean active, jfloat bpm, jint beatsPerBar, jint subdivision,
        jboolean accentFirst, jfloat volume) {
    AudioEngine::getInstance().setMetronome(
            active == JNI_TRUE, bpm, beatsPerBar, subdivision,
            accentFirst == JNI_TRUE, volume);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetTimeSignatureDenominator(
        JNIEnv *, jobject, jint denominator) {
    AudioEngine::getInstance().setTimeSignatureDenominator(denominator);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetBeatAccent(
        JNIEnv *, jobject, jint beatIndex, jint accentType) {
    AudioEngine::getInstance().setBeatAccent(beatIndex, accentType);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeAlignBeatOneNow(JNIEnv *, jobject) {
    AudioEngine::getInstance().alignBeatOneNow();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeNudgeMetronomeMs(JNIEnv *, jobject, jfloat deltaMs) {
    AudioEngine::getInstance().nudgeMetronomeMs(deltaMs);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetClickRoute(JNIEnv *, jobject, jint route) {
    AudioEngine::getInstance().setClickRoute(route);
}

// Backing Track / VS
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsRoute(JNIEnv *, jobject, jint route) {
    AudioEngine::getInstance().setVsRoute(route);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeLoadVsTrack(
        JNIEnv *env, jobject,
        jfloatArray pcmStereo, jint numFrames, jint sampleRate) {
    if (!pcmStereo || numFrames <= 0) {
        AudioEngine::getInstance().unloadVsTrack();
        return;
    }
    jsize len = env->GetArrayLength(pcmStereo);
    if (len < numFrames * 2) {
        AudioEngine::getInstance().unloadVsTrack();
        return;
    }
    jfloat *ptr = env->GetFloatArrayElements(pcmStereo, nullptr);
    if (ptr) {
        AudioEngine::getInstance().loadVsTrack(ptr, numFrames, sampleRate);
        env->ReleaseFloatArrayElements(pcmStereo, ptr, JNI_ABORT);
    }
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeUnloadVsTrack(JNIEnv *, jobject) {
    AudioEngine::getInstance().unloadVsTrack();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsPlayback(JNIEnv *, jobject, jboolean playing) {
    AudioEngine::getInstance().setVsPlayback(playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStartVsWithCountIn(JNIEnv *, jobject) {
    AudioEngine::getInstance().startVsWithCountIn();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSeekVsSeconds(JNIEnv *, jobject, jfloat sec) {
    AudioEngine::getInstance().seekVsSeconds(sec);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsVolume(JNIEnv *, jobject, jfloat vol) {
    AudioEngine::getInstance().setVsVolume(vol);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsSpeed(JNIEnv *, jobject, jfloat speed) {
    AudioEngine::getInstance().setVsSpeed(speed);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsLoop(
        JNIEnv *, jobject,
        jboolean enabled, jfloat startSec, jfloat endSec) {
    AudioEngine::getInstance().setVsLoop(enabled == JNI_TRUE, startSec, endSec);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVsDurationSec(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getVsDurationSec();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVsPositionSec(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getVsPositionSec();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsVsPlaying(JNIEnv *, jobject) {
    return AudioEngine::getInstance().isVsPlaying() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsCountInActive(JNIEnv *, jobject) {
    return AudioEngine::getInstance().isCountInActive() ? JNI_TRUE : JNI_FALSE;
}

// Afinador & Diapasão
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetTunerMode(JNIEnv *, jobject, jint mode) {
    AudioEngine::getInstance().setTunerMode(mode);
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedPitchHz(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getDetectedPitchHz();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetReferenceTone(
        JNIEnv *, jobject, jboolean active, jfloat freqHz) {
    AudioEngine::getInstance().setReferenceTone(active == JNI_TRUE, freqHz);
}

// Gravação WAV
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetRecordMatrix(
        JNIEnv *, jobject,
        jboolean recIn, jfloat inVol,
        jboolean recVs, jfloat vsVol,
        jboolean recClick, jfloat clickVol) {
    AudioEngine::getInstance().setRecordMatrix(
            recIn == JNI_TRUE, inVol,
            recVs == JNI_TRUE, vsVol,
            recClick == JNI_TRUE, clickVol);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStartRecording(
        JNIEnv *env, jobject,
        jstring dirPath, jstring baseName,
        jint chapterMin, jint formatMode) {
    if (!dirPath || !baseName) return JNI_FALSE;
    const char *dirChars = env->GetStringUTFChars(dirPath, nullptr);
    const char *nameChars = env->GetStringUTFChars(baseName, nullptr);
    std::string dirStr(dirChars ? dirChars : "");
    std::string nameStr(nameChars ? nameChars : "StageReaper_Rec");
    if (dirChars) env->ReleaseStringUTFChars(dirPath, dirChars);
    if (nameChars) env->ReleaseStringUTFChars(baseName, nameChars);

    return AudioEngine::getInstance().startRecording(dirStr, nameStr, chapterMin, formatMode)
           ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSplitNewChapter(JNIEnv *, jobject) {
    AudioEngine::getInstance().splitNewChapter();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStopRecording(JNIEnv *, jobject) {
    AudioEngine::getInstance().stopRecording();
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCurrentChapter(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getCurrentChapter();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsRecording(JNIEnv *, jobject) {
    return AudioEngine::getInstance().isRecording() ? JNI_TRUE : JNI_FALSE;
}

// Telemetria & Sensor Vocal
JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputPeakDb(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getInputPeakDb();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetGainReductionDb(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getGainReductionDb();
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCurrentBeat(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getCurrentBeat();
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVocalActivityLevel(JNIEnv *, jobject) {
    return AudioEngine::getInstance().getVocalActivityLevel();
}

} // extern "C"
