#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <string>
#include <vector>
#include "AudioEngine.h"

namespace {
    // Instancia unica imortal para evitar problemas de ordem de destruicao com threads Oboe no Android
    AudioEngine& getEngine() {
        static AudioEngine* sEngine = new AudioEngine();
        return *sEngine;
    }
}

extern "C" {

// ============================================================================
// 1. Ciclo de Vida e Streams Oboe
// ============================================================================

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStartEngine(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean enableInput,
        jboolean enableOutput) {
    return getEngine().startEngine(enableInput == JNI_TRUE, enableOutput == JNI_TRUE)
           ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStopEngine(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    getEngine().stopEngine();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeRestartOnDeviceChange(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    getEngine().restartOnDeviceChange();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetInputEnabled(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean enabled) {
    getEngine().setInputEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetOutputEnabled(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean enabled) {
    getEngine().setOutputEnabled(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsInputEnabled(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isInputEnabled() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsOutputEnabled(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isOutputEnabled() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsOutputStreamActive(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isOutputStreamActive() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsInputStreamActive(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isInputStreamActive() ? JNI_TRUE : JNI_FALSE;
}

// ============================================================================
// 2. Metronomo Inteligente, Travas Manuais, Auto-Sync e Edicao Cirurgica
// ============================================================================

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMetronomePlaying(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean playing) {
    getEngine().setMetronomePlaying(playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetBpm(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat bpm) {
    getEngine().setBpm(static_cast<float>(bpm));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetManualBpm(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat bpm) {
    getEngine().setManualBpm(static_cast<float>(bpm));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAutoSyncBpmEnabled(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean enabled) {
    getEngine().setAutoSyncBpmEnabled(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsAutoSyncBpmEnabled(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isAutoSyncBpmEnabled() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAutoSyncSource(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint sourceMode) {
    getEngine().setAutoSyncSource(static_cast<int>(sourceMode));
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetAutoSyncSource(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getAutoSyncSource());
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAutoSyncBandMode(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint bandMode) {
    getEngine().setAutoSyncBandMode(static_cast<int>(bandMode));
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetAutoSyncBandMode(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getAutoSyncBandMode());
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAutoSyncSensitivity(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat sensitivity) {
    getEngine().setAutoSyncSensitivity(static_cast<float>(sensitivity));
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetAutoSyncSensitivity(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getAutoSyncSensitivity());
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetAutoSyncConfidence(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getAutoSyncConfidence());
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetBpm(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getBpm());
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedBpm(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getDetectedBpm());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedSubdivision(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getDetectedSubdivision());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedTimeSigNumerator(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getDetectedTimeSigNumerator());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedTimeSigDenominator(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getDetectedTimeSigDenominator());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCurrentBarNumber(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getCurrentBarNumber());
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeHasBeatMapMeterChanges(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().hasBeatMapMeterChanges() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeHasBeatMapSubdivisionChanges(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().hasBeatMapSubdivisionChanges() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsBeatMapConfidenceHigh(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isBeatMapConfidenceHigh() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetBeatMapRegularityScore(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getBeatMapRegularityScore());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetBeatMapLockMode(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getBeatMapLockMode());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetSixEightFeelMode(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getSixEightFeelMode());
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsDetectedTernaryGroup(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isDetectedTernaryGroup() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedBeatCounter(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getDetectedBeatCounter());
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeResetBeatDetector(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    getEngine().resetBeatDetector();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetBeatMapLockMode(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint lockMode) {
    getEngine().setBeatMapLockMode(static_cast<int>(lockMode));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetSixEightFeelMode(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint feelMode) {
    getEngine().setSixEightFeelMode(static_cast<int>(feelMode));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetBeatMapDownbeatAtCurrentPos(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    getEngine().setBeatMapDownbeatAtCurrentPos();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeShiftBeatMapPhaseMs(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat deltaMs) {
    getEngine().shiftBeatMapPhaseMs(static_cast<float>(deltaMs));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeScaleBeatMapTempo(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat factor) {
    getEngine().scaleBeatMapTempo(static_cast<float>(factor));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeReanalyzeCurrentVs(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean forceVariableMap) {
    getEngine().reanalyzeCurrentVs(forceVariableMap == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStartCountIn(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint bars,
        jboolean startVsAfter,
        jboolean keepClickAfter) {
    getEngine().startCountIn(
            static_cast<int>(bars),
            startVsAfter == JNI_TRUE,
            keepClickAfter == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsCountingIn(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isCountingIn() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCountInBeatsRemaining(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getCountInBeatsRemaining());
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetTimeSignature(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint numerator,
        jint denominator) {
    getEngine().setTimeSignature(static_cast<int>(numerator), static_cast<int>(denominator));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetManualTimeSignature(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint numerator,
        jint denominator) {
    getEngine().setManualTimeSignature(static_cast<int>(numerator), static_cast<int>(denominator));
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetTimeSigNumerator(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getTimeSigNumerator());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetTimeSigDenominator(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getTimeSigDenominator());
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetSubdivision(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint subdivision) {
    getEngine().setSubdivision(static_cast<int>(subdivision));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetManualSubdivision(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint subdivision) {
    getEngine().setManualSubdivision(static_cast<int>(subdivision));
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetSubdivision(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getSubdivision());
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeClearManualRhythmOverrides(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    getEngine().clearManualRhythmOverrides();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetAccentFirstBeat(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean enabled) {
    getEngine().setAccentFirstBeat(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetCompoundTurn(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean enabled) {
    getEngine().setCompoundTurnEnabled(enabled == JNI_TRUE);
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCompoundSectionState(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getCompoundSectionState());
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetClickVolume(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat volume) {
    getEngine().setClickVolume(static_cast<float>(volume));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetClickRouting(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint mode) {
    getEngine().setClickRouting(static_cast<int>(mode));
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCurrentBeat(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getCurrentBeat());
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsMetronomePlaying(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isMetronomePlaying() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsAccentFirstBeat(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isAccentFirstBeat() ? JNI_TRUE : JNI_FALSE;
}

// ============================================================================
// 3. Backing Track / VS e Cache .beatmap.json
// ============================================================================

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeLoadVsTrack(
        JNIEnv* env,
        jobject /*thiz*/,
        jshortArray pcmData,
        jint numFrames,
        jint channels) {
    if (!pcmData || numFrames <= 0 || channels <= 0) {
        getEngine().unloadVsTrack();
        return;
    }

    const jsize arrayLen = env->GetArrayLength(pcmData);
    const int64_t requiredSamples = static_cast<int64_t>(numFrames) * static_cast<int64_t>(channels);
    if (requiredSamples <= 0 || arrayLen < requiredSamples) {
        getEngine().unloadVsTrack();
        return;
    }

    // V7.5 (auditoria C3): uma única cópia, por GetShortArrayRegion (sem região crítica: o GC não fica travado)
    // e antes de qualquer mutex do motor; o motor só publica o buffer pronto.
    std::shared_ptr<std::vector<int16_t>> pcm;
    try {
        pcm = std::make_shared<std::vector<int16_t>>(static_cast<size_t>(requiredSamples));
    } catch (const std::bad_alloc&) {
        getEngine().unloadVsTrack();
        return;
    }
    env->GetShortArrayRegion(pcmData, 0, static_cast<jsize>(requiredSamples), reinterpret_cast<jshort*>(pcm->data()));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        getEngine().unloadVsTrack();
        return;
    }
    getEngine().loadVsTrackOwned(std::move(pcm), static_cast<int>(numFrames), static_cast<int>(channels));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeUnloadVsTrack(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    getEngine().unloadVsTrack();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsPlaying(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean playing) {
    getEngine().setVsPlaying(playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSeekVs(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat positionSec) {
    getEngine().seekVs(static_cast<float>(positionSec));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsVolume(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat volume) {
    getEngine().setVsVolume(static_cast<float>(volume));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsRouting(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint mode) {
    getEngine().setVsRouting(static_cast<int>(mode));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsPlaybackRate(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat rate) {
    getEngine().setVsPlaybackRate(static_cast<float>(rate));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetVsLoop(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean enabled,
        jfloat startSec,
        jfloat endSec) {
    getEngine().setVsLoop(
            enabled == JNI_TRUE,
            static_cast<float>(startSec),
            static_cast<float>(endSec));
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVsPositionSec(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getVsPositionSec());
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVsDurationSec(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getVsDurationSec());
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsVsPlaying(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isVsPlaying() ? JNI_TRUE : JNI_FALSE;
}

// v7.8b-2: duração do fade da pausa (0..4000 ms)
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetPauseFadeMs(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint ms) {
    getEngine().setPauseFadeMs(static_cast<int>(ms));
}

// v7.8b-2: pausa com fade do VS
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativePauseVsWithFade(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    getEngine().pauseVsWithFade();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeResumeVsFromFade(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().resumeVsFromFade() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsVsFading(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isVsFading() ? JNI_TRUE : JNI_FALSE;
}

// v7.8b-2: fim natural da música (contador) e se o Click para junto
JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVsNaturalEndCount(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getVsNaturalEndCount());
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetClickStopsAtVsEnd(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean stops) {
    getEngine().setClickStopsAtVsEnd(stops == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsVsBeatMapReady(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isVsBeatMapReady() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsVsBeatMapAnalysisBusy(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isVsBeatMapAnalysisBusy() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeHasVsTrack(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().hasVsTrack() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetVsBeatMapFirstBeatSample(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    // -1 sinaliza mapa ainda pendente/indisponivel; nunca le memoria de mapa nao publicado.
    return static_cast<jlong>(getEngine().getVsBeatMapFirstBeatSample());
}

JNIEXPORT jstring JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeExportVsBeatMapJson(
        JNIEnv* env,
        jobject /*thiz*/) {
    const std::string json = getEngine().exportVsBeatMapJson();
    return env->NewStringUTF(json.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeImportVsBeatMapJson(
        JNIEnv* env,
        jobject /*thiz*/,
        jstring jsonStr) {
    if (!jsonStr) return JNI_FALSE;
    const char* rawChars = env->GetStringUTFChars(jsonStr, nullptr);
    if (!rawChars) return JNI_FALSE;

    std::string payload(rawChars);
    env->ReleaseStringUTFChars(jsonStr, rawChars);

    return getEngine().importVsBeatMapJson(payload) ? JNI_TRUE : JNI_FALSE;
}

// ============================================================================
// 4. Master, Monitoracao Direta e DSP da Entrada
// ============================================================================

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetMasterVolume(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat volume) {
    getEngine().setMasterVolume(static_cast<float>(volume));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetInputMonitorEnabled(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean enabled) {
    getEngine().setInputMonitorEnabled(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsInputMonitorEnabled(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isInputMonitorEnabled() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetInputMonitorVolume(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat volume) {
    getEngine().setInputMonitorVolume(static_cast<float>(volume));
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputMonitorVolume(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getInputMonitorVolume());
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetInputGainDb(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat gainDb) {
    getEngine().setInputGainDb(static_cast<float>(gainDb));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetEqBandsDb(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat lowDb,
        jfloat midDb,
        jfloat highDb) {
    getEngine().setEqBandsDb(
            static_cast<float>(lowDb),
            static_cast<float>(midDb),
            static_cast<float>(highDb));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetDynamics(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean hpfEnabled,
        jboolean gateEnabled,
        jboolean compEnabled,
        jboolean limiterEnabled) {
    getEngine().setDynamics(
            hpfEnabled == JNI_TRUE,
            gateEnabled == JNI_TRUE,
            compEnabled == JNI_TRUE,
            limiterEnabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetGateThresholdDb(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat thresholdDb) {
    getEngine().setGateThresholdDb(static_cast<float>(thresholdDb));
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetGateThresholdDb(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getGateThresholdDb());
}

// ============================================================================
// 5. Telemetria e Afinador
// ============================================================================

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputLevelDb(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getInputLevelDb());
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetCompressorGrDb(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getCompressorGrDb());
}

JNIEXPORT jfloat JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetDetectedPitchHz(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jfloat>(getEngine().getDetectedPitchHz());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetOutputSampleRate(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getOutputSampleRate());
}

// V7.7.4: telemetria do metrônomo (lida pelo Kotlin a cada ~2 s; nunca dentro do callback)
JNIEXPORT jintArray JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetOutputStreamStats(
        JNIEnv* env,
        jobject /*thiz*/) {
    jint values[10];
    getEngine().getOutputStreamStats(reinterpret_cast<int32_t*>(values), 10);
    jintArray arr = env->NewIntArray(10);
    if (arr) env->SetIntArrayRegion(arr, 0, 10, values);
    return arr;
}

JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeTakeCallbackTiming(
        JNIEnv* env,
        jobject /*thiz*/) {
    jfloat values[3] = {0.0f, 0.0f, 0.0f};
    getEngine().takeCallbackTiming(values);
    jfloatArray arr = env->NewFloatArray(3);
    if (arr) env->SetFloatArrayRegion(arr, 0, 3, values);
    return arr;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputSampleRate(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getInputSampleRate());
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetInputChannelCount(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getInputChannelCount());
}

// ============================================================================
// 6. Tom de Referencia e Vinheta Rock de Abertura
// ============================================================================

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativePlayReferenceTone(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat freqHz,
        jfloat durationSec) {
    getEngine().playReferenceTone(static_cast<float>(freqHz), static_cast<float>(durationSec));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativePlayStartupRockRiff(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    getEngine().playStartupRockRiff();
}

// ============================================================================
// 7. Gravacao WAV Lock-Free (Matriz 3 Fontes Independentes: Entrada / VS / Click)
// ============================================================================

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStartRecording(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jboolean includeInput,
        jboolean includeVs,
        jboolean includeClick,
        jboolean stereo) {
    getEngine().startRecording(
            includeInput == JNI_TRUE,
            includeVs == JNI_TRUE,
            includeClick == JNI_TRUE,
            stereo == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeStopRecording(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    getEngine().stopRecording();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsRecording(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isRecording() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeDrainRecordingBuffer(
        JNIEnv* env,
        jobject /*thiz*/,
        jshortArray outBuffer,
        jint maxSamples) {
    if (!outBuffer || maxSamples <= 0) return 0;

    const jsize arrLen = env->GetArrayLength(outBuffer);
    const int safeMax = std::min<int>(static_cast<int>(maxSamples), static_cast<int>(arrLen));
    if (safeMax <= 0) return 0;

    std::vector<int16_t> temp(static_cast<size_t>(safeMax));
    const int drained = getEngine().drainRecordingBuffer(temp.data(), safeMax);
    if (drained > 0) {
        env->SetShortArrayRegion(
                outBuffer,
                0,
                static_cast<jsize>(drained),
                reinterpret_cast<const jshort*>(temp.data()));
    }
    return static_cast<jint>(drained);
}

// ============================================================================
// Etapa 4 — Relogio da gravacao e latencia de hardware/USB
// ============================================================================

JNIEXPORT jlong JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetRecordingStartTimeNanos(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jlong>(getEngine().getRecordingStartTimeNanos());
}

// v7.3 (A/V do MP4): funções NOVAS, somente leitura — nenhuma assinatura existente mudou
JNIEXPORT jlong JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetRecordingFrameTimeNanos(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jlong offset) {
    return static_cast<jlong>(getEngine().getRecordingFrameTimeNanos(static_cast<int64_t>(offset)));
}

JNIEXPORT jlong JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetRecordingDroppedSamples(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jlong>(getEngine().getRecordingDroppedSamples());
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeIsRecordingDrivenByInput(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return getEngine().isRecordingDrivenByInput() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetAudioClockInfo(
        JNIEnv* env,
        jobject /*thiz*/) {
    AudioEngine& engine = getEngine();
    const jfloat values[5] = {
            engine.getOutputLatencyMs(),
            engine.getInputLatencyMs(),
            engine.getRecordingRoundTripMs(),
            engine.isStreamClockSyncValid() ? 1.0f : 0.0f,
            engine.getRecordingLatencyTrimMs()
    };
    jfloatArray arr = env->NewFloatArray(5);
    if (arr) env->SetFloatArrayRegion(arr, 0, 5, values);
    return arr;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetRecordingLatencyTrimMs(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat trimMs) {
    getEngine().setRecordingLatencyTrimMs(static_cast<float>(trimMs));
}

// v7.1 (Frente 3): funções NOVAS — nenhuma assinatura existente mudou
JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetRecordingMode(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jint mode) {
    getEngine().setRecordingMode(static_cast<int>(mode));
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeGetRecordingMode(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return static_cast<jint>(getEngine().getRecordingMode());
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_NativeAudioBridge_nativeSetRecordingReverb(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat mix,
        jfloat roomSize) {
    getEngine().setRecordingReverb(static_cast<float>(mix), static_cast<float>(roomSize));
}

} // extern "C"

// ============================================================================
// v7.0 Estúdio — StudioNativeBridge (funções novas; nenhuma assinatura existente foi alterada)
// ============================================================================
#include "StudioSynth.h"
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>
#include <memory>

extern "C" {

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioInit(JNIEnv* /*env*/, jobject /*thiz*/) {
    studio::StudioRuntime::init();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioLoadSoundFont(JNIEnv* env, jobject /*thiz*/,
                                                                         jbyteArray data) {
    if (!data) return JNI_FALSE;
    const jsize len = env->GetArrayLength(data);
    if (len <= 0) return JNI_FALSE;
    std::vector<jbyte> bytes(static_cast<size_t>(len));
    env->GetByteArrayRegion(data, 0, len, bytes.data());
    return studio::StudioRuntime::init().loadSoundFont(bytes.data(), static_cast<int>(len)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioLoadSoundFontFile(JNIEnv* env, jobject /*thiz*/,
                                                                             jstring path) {
    if (!path) return JNI_FALSE;
    const char* c = env->GetStringUTFChars(path, nullptr);
    if (!c) return JNI_FALSE;
    const bool ok = studio::StudioRuntime::init().loadSoundFontFile(c);
    env->ReleaseStringUTFChars(path, c);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioHasSoundFont(JNIEnv* /*env*/, jobject /*thiz*/) {
    return studio::StudioRuntime::init().hasSoundFont() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioSetEvents(JNIEnv* env, jobject /*thiz*/,
                                                                     jdoubleArray frames, jintArray packed) {
    auto& rt = studio::StudioRuntime::init();
    if (!frames || !packed) {
        rt.clearEvents();
        return;
    }
    const jsize n = std::min(env->GetArrayLength(frames), env->GetArrayLength(packed));
    if (n <= 0) {
        rt.clearEvents();
        return;
    }
    std::vector<jdouble> f(static_cast<size_t>(n));
    std::vector<jint> p(static_cast<size_t>(n));
    env->GetDoubleArrayRegion(frames, 0, n, f.data());
    env->GetIntArrayRegion(packed, 0, n, p.data());
    std::vector<int32_t> packed32(p.begin(), p.end());
    rt.setEvents(f.data(), packed32.data(), static_cast<int>(n));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioClearEvents(JNIEnv* /*env*/, jobject /*thiz*/) {
    studio::StudioRuntime::init().clearEvents();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioSetChannelGains(JNIEnv* env, jobject /*thiz*/,
                                                                           jfloatArray gains) {
    if (!gains) return;
    auto& rt = studio::StudioRuntime::init();
    const jsize n = std::min<jsize>(env->GetArrayLength(gains), studio::StudioRuntime::kChannels);
    std::vector<jfloat> g(static_cast<size_t>(std::max<jsize>(0, n)));
    if (n > 0) env->GetFloatArrayRegion(gains, 0, n, g.data());
    for (int c = 0; c < studio::StudioRuntime::kChannels; ++c) {
        rt.setChannelGain(c, c < n ? static_cast<float>(g[static_cast<size_t>(c)]) : 1.0f);
    }
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioSetSynthEnabled(JNIEnv* /*env*/, jobject /*thiz*/,
                                                                           jboolean enabled) {
    studio::StudioRuntime::init().setSynthEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioSetSynthVolume(JNIEnv* /*env*/, jobject /*thiz*/,
                                                                          jfloat volume) {
    studio::StudioRuntime::init().setSynthVolume(static_cast<float>(volume));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioSetVsGain(JNIEnv* /*env*/, jobject /*thiz*/,
                                                                     jfloat gain) {
    studio::StudioRuntime::init().setVsGain(static_cast<float>(gain));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioSetPreservePitch(JNIEnv* /*env*/, jobject /*thiz*/,
                                                                            jboolean enabled) {
    studio::StudioRuntime::init().setPreservePitch(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioResetToStage(JNIEnv* /*env*/, jobject /*thiz*/) {
    studio::StudioRuntime::init().resetToStage();
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioSetSilentTransport(JNIEnv* /*env*/, jobject /*thiz*/,
                                                                              jfloat durationSec) {
    return getEngine().setStudioSilentTransport(static_cast<float>(durationSec)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioIsSilentTransport(JNIEnv* /*env*/, jobject /*thiz*/) {
    return getEngine().isStudioSilentTransport() ? JNI_TRUE : JNI_FALSE;
}

// ---------------------------------------------------------------------------
// v7.2.1 — mixer de stems do Estúdio (funções novas). Stems s16le estéreo 48 kHz mapeados fora do heap (mmap),
// com MAP_POPULATE + MADV_WILLNEED para o callback não esperar o disco.
// ---------------------------------------------------------------------------
JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStemsLoad(JNIEnv* env, jobject /*thiz*/, jobjectArray paths,
                                                                jint frames) {
    auto& bus = studio::StudioRuntime::init().stems();
    if (!paths || frames <= 0) return JNI_FALSE;
    const jsize n = env->GetArrayLength(paths);
    if (n < 1 || n > studio::kMaxStems) return JNI_FALSE;
    auto set = std::make_unique<studio::StemSet>();
    set->count = static_cast<int>(n);
    set->frames = static_cast<int>(frames);
    const size_t bytes = static_cast<size_t>(frames) * 4;
    for (jsize i = 0; i < n; ++i) {
        auto js = static_cast<jstring>(env->GetObjectArrayElement(paths, i));
        if (!js) return JNI_FALSE;
        const char* c = env->GetStringUTFChars(js, nullptr);
        const std::string path = c ? c : "";
        if (c) env->ReleaseStringUTFChars(js, c);
        env->DeleteLocalRef(js);
        const int fd = ::open(path.c_str(), O_RDONLY | O_CLOEXEC);
        if (fd < 0) return JNI_FALSE;
        struct stat st {};
        if (::fstat(fd, &st) != 0 || static_cast<size_t>(st.st_size) != bytes) { ::close(fd); return JNI_FALSE; }
        void* p = ::mmap(nullptr, bytes, PROT_READ, MAP_PRIVATE | MAP_POPULATE, fd, 0);
        ::close(fd);
        if (p == MAP_FAILED) return JNI_FALSE;
        ::madvise(p, bytes, MADV_WILLNEED);
        set->data[i] = static_cast<const int16_t*>(p);
        set->owners.push_back(std::shared_ptr<const void>(p, [bytes](const void* q) { ::munmap(const_cast<void*>(q), bytes); }));
    }
    bus.publish(std::move(set));
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStemsClear(JNIEnv* /*env*/, jobject /*thiz*/) {
    auto& bus = studio::StudioRuntime::init().stems();
    bus.setEnabled(false);
    bus.clear();
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStemsSetEnabled(JNIEnv* /*env*/, jobject /*thiz*/, jboolean on) {
    studio::StudioRuntime::init().stems().setEnabled(on == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStemsSetMix(JNIEnv* env, jobject /*thiz*/, jfloatArray gains,
                                                                  jbooleanArray mute, jbooleanArray solo) {
    auto& bus = studio::StudioRuntime::init().stems();
    if (!gains || !mute || !solo) return;
    const jsize n = std::min({env->GetArrayLength(gains), env->GetArrayLength(mute), env->GetArrayLength(solo),
                              static_cast<jsize>(studio::kMaxStems)});
    std::vector<jfloat> g(static_cast<size_t>(std::max<jsize>(n, 0)));
    std::vector<jboolean> m(g.size()), so(g.size());
    if (n <= 0) return;
    env->GetFloatArrayRegion(gains, 0, n, g.data());
    env->GetBooleanArrayRegion(mute, 0, n, m.data());
    env->GetBooleanArrayRegion(solo, 0, n, so.data());
    for (jsize i = 0; i < n; ++i) {
        bus.setGain(static_cast<int>(i), static_cast<float>(g[static_cast<size_t>(i)]));
        bus.setMute(static_cast<int>(i), m[static_cast<size_t>(i)] == JNI_TRUE);
        bus.setSolo(static_cast<int>(i), so[static_cast<size_t>(i)] == JNI_TRUE);
    }
}

// ---------------------------------------------------------------------------
// v7.2.2 — ferramentas de estudo do Estúdio (funções novas)
// ---------------------------------------------------------------------------
JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioSetPitchSemitones(JNIEnv* /*env*/, jobject /*thiz*/, jint semis) {
    studio::StudioRuntime::init().setPitchSemitones(static_cast<int>(semis));
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioArmCountIn(JNIEnv* /*env*/, jobject /*thiz*/, jint beats,
                                                                      jdouble beatSec) {
    studio::StudioRuntime::init().armCountIn(static_cast<int>(beats), static_cast<double>(beatSec));
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_StudioNativeBridge_nativeStudioCountInRemaining(JNIEnv* /*env*/, jobject /*thiz*/) {
    return static_cast<jint>(studio::StudioRuntime::init().countInBeatsRemaining());
}

}  // extern "C"
