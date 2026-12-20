// v7.0 Estúdio — Etapa 7.4: JNI do núcleo de transcrição (só funções novas; nenhuma assinatura existente mudou).
#include <jni.h>

#include <algorithm>
#include <memory>
#include <string>
#include <vector>

#include "MuKvCache.h"
#include "StudioTranscribe.h"
#include "StemBeatMap.h"

using namespace stagereaper::tx;

namespace {
std::string toString(JNIEnv* env, jstring s) {
    if (s == nullptr) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out = c != nullptr ? c : "";
    if (c != nullptr) env->ReleaseStringUTFChars(s, c);
    return out;
}

std::vector<std::string> toStrings(JNIEnv* env, jobjectArray a) {
    std::vector<std::string> out;
    if (a == nullptr) return out;
    const jsize n = env->GetArrayLength(a);
    for (jsize i = 0; i < n; ++i) {
        auto js = static_cast<jstring>(env->GetObjectArrayElement(a, i));
        out.push_back(toString(env, js));
        if (js) env->DeleteLocalRef(js);
    }
    return out;
}

std::vector<float> toVector(JNIEnv* env, jfloatArray a) {
    std::vector<float> v;
    if (a == nullptr) return v;
    const jsize n = env->GetArrayLength(a);
    v.resize(static_cast<size_t>(n));
    env->GetFloatArrayRegion(a, 0, n, v.data());
    return v;
}

jfloatArray toJava(JNIEnv* env, const std::vector<float>& v) {
    jfloatArray out = env->NewFloatArray(static_cast<jsize>(v.size()));
    if (out != nullptr && !v.empty()) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(v.size()), v.data());
    return out;
}

/** Lê o PCM s16le (vs_cache ou stem importado) já em 48 kHz. */
bool loadPcm48k(const std::string& path, int channels, StereoPcm& pcm) {
    pcm.sampleRate = 48000;
    return readPcmS16(path, channels, pcm);
}
}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxMidSide(JNIEnv* env, jobject /*thiz*/, jstring pcmPath,
                                                                   jint channels, jstring outMid, jstring outSide) {
    StereoPcm pcm;
    if (!loadPcm48k(toString(env, pcmPath), channels, pcm)) return JNI_FALSE;
    std::vector<float> mid, side;
    midSide22k(pcm, mid, side);
    return (writeF32(toString(env, outMid), mid) && writeF32(toString(env, outSide), side)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxPcmToMono22k(JNIEnv* env, jobject /*thiz*/, jstring pcmPath,
                                                                        jint channels, jstring outPath) {
    StereoPcm pcm;
    if (!loadPcm48k(toString(env, pcmPath), channels, pcm)) return JNI_FALSE;
    std::vector<float> mid, side;
    midSide22k(pcm, mid, side);
    return writeF32(toString(env, outPath), mid) ? JNI_TRUE : JNI_FALSE;
}

// v7.4.11: mono 44,1 kHz em banda cheia (entrada da bateria neural ADTOF: chimbal/pratos acima de 11 kHz)
JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxPcmToMono44k(JNIEnv* env, jobject /*thiz*/, jstring pcmPath,
                                                                        jint channels, jstring outPath) {
    StereoPcm pcm;
    if (!loadPcm48k(toString(env, pcmPath), channels, pcm)) return JNI_FALSE;
    std::vector<float> mono(pcm.frames());
    for (size_t i = 0; i < mono.size(); ++i) mono[i] = 0.5f * (pcm.left[i] + pcm.right[i]);
    pcm.left.clear(); pcm.left.shrink_to_fit(); pcm.right.clear(); pcm.right.shrink_to_fit();
    const Resampler rs(pcm.sampleRate, 44100);
    return writeF32(toString(env, outPath), rs.process(mono.data(), mono.size())) ? JNI_TRUE : JNI_FALSE;
}

// v6.1: parte harmônica (HPSS) de um stem mono 22,05 kHz → arquivo .f32 (entrada do Basic Pitch na guitarra/teclado)
JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxHpss(JNIEnv* env, jobject /*thiz*/, jstring inPath, jstring outPath) {
    std::vector<float> x;
    if (!readF32(toString(env, inPath), x)) return JNI_FALSE;
    std::vector<float> h = hpssHarmonic(x);
    x.clear();
    x.shrink_to_fit();
    return writeF32(toString(env, outPath), h) ? JNI_TRUE : JNI_FALSE;
}

// v6.1: portão de vazamento (stem × VS completo) → máscara 1/0 por nota
JNIEXPORT jbooleanArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxLeakGate(JNIEnv* env, jobject /*thiz*/, jstring stemPath, jstring mixPath,
                                                                    jint sampleRate, jfloatArray startEnd, jfloat ratio) {
    std::vector<float> stem, mix;
    const std::vector<float> se = toVector(env, startEnd);
    std::vector<uint8_t> keep(se.size() / 2, 1);
    if (readF32(toString(env, stemPath), stem) && readF32(toString(env, mixPath), mix)) keep = leakGate(stem, mix, sampleRate, se, ratio);
    jbooleanArray out = env->NewBooleanArray(static_cast<jsize>(keep.size()));
    if (out != nullptr && !keep.empty()) {
        std::vector<jboolean> tmp(keep.begin(), keep.end());
        env->SetBooleanArrayRegion(out, 0, static_cast<jsize>(tmp.size()), tmp.data());
    }
    return out;
}

// v6.2: log-mel do MuScriptor para um bloco de 5 s a 16 kHz → [501 × 512]
JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeMuMel(JNIEnv* env, jobject /*thiz*/, jfloatArray chunk16k) {
    int frames = 0;
    return toJava(env, muscriptorMel(toVector(env, chunk16k), &frames));
}

// v6.2: portão guitarra × teclado — mantém a nota da guitarra só se o stem dela soar ≥ ratio × (stem A + stem B)
JNIEXPORT jbooleanArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxDominanceGate(JNIEnv* env, jobject /*thiz*/, jstring stemPath, jstring refA,
                                                                         jstring refB, jint sampleRate, jfloatArray startEnd, jfloat ratio) {
    std::vector<float> stem, a, b;
    const std::vector<float> se = toVector(env, startEnd);
    std::vector<uint8_t> keep(se.size() / 2, 1);
    if (readF32(toString(env, stemPath), stem) && readF32(toString(env, refA), a) && readF32(toString(env, refB), b)) {
        const size_t n = std::min(a.size(), b.size());
        a.resize(n);
        for (size_t i = 0; i < n; ++i) a[i] += b[i];
        b.clear();
        b.shrink_to_fit();
        keep = leakGate(stem, a, sampleRate, se, ratio);
    }
    jbooleanArray out = env->NewBooleanArray(static_cast<jsize>(keep.size()));
    if (out != nullptr && !keep.empty()) {
        std::vector<jboolean> tmp(keep.begin(), keep.end());
        env->SetBooleanArrayRegion(out, 0, static_cast<jsize>(tmp.size()), tmp.data());
    }
    return out;
}

// v6.1: reamostragem genérica (PESTO pede 16 kHz)
JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxResample(JNIEnv* env, jobject /*thiz*/, jfloatArray audio, jint inRate,
                                                                    jint outRate) {
    const std::vector<float> x = toVector(env, audio);
    if (x.empty() || inRate <= 0 || outRate <= 0) return env->NewFloatArray(0);
    const Resampler rs(inRate, outRate);
    return toJava(env, rs.process(x.data(), x.size()));
}

// v6.1: f0 neural (Hz + confiança, 10 ms) → notas monofônicas (Viterbi em semitons)
JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxF0Notes(JNIEnv* env, jobject /*thiz*/, jfloatArray hz, jfloatArray conf,
                                                                   jfloat threshold, jint minMidi, jint maxMidi, jfloat minDurSec,
                                                                   jfloat mergeGapSec, jint median, jfloat change, jboolean octaveLock,
                                                                   jint antiOctaveFrames) {
    F0NoteParams p;
    p.threshold = threshold;
    p.minMidi = minMidi;
    p.maxMidi = maxMidi;
    p.minDurSec = minDurSec;
    p.mergeGapSec = mergeGapSec;
    p.median = std::max(1, static_cast<int>(median));
    p.change = change;
    p.octaveLock = octaveLock == JNI_TRUE;
    p.antiOctaveFrames = std::max(0, static_cast<int>(antiOctaveFrames));
    const std::vector<NoteEvent> ev = f0Notes(toVector(env, hz), toVector(env, conf), p);
    std::vector<float> out;
    out.reserve(ev.size() * 4);
    for (const auto& e : ev) {
        out.push_back(e.startSec);
        out.push_back(e.endSec);
        out.push_back(static_cast<float>(e.midi));
        out.push_back(e.amplitude);
    }
    return toJava(env, out);
}

JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxAdtofSpec(JNIEnv* env, jobject /*thiz*/, jstring path44k) {
    std::vector<float> x;
    if (!readF32(toString(env, path44k), x)) return env->NewFloatArray(0);
    int frames = 0;
    return toJava(env, adtofSpec(x, &frames));
}

JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxAdtofPeaks(JNIEnv* env, jobject /*thiz*/, jfloatArray act,
                                                                      jint frames, jfloat sensitivity) {
    const std::vector<DrumHit> h = adtofPeaks(toVector(env, act), frames, sensitivity);
    std::vector<float> out;
    out.reserve(h.size() * 3);
    for (const DrumHit& e : h) {
        out.push_back(e.timeSec);
        out.push_back(static_cast<float>(e.gmKey));
        out.push_back(e.velocity);
    }
    return toJava(env, out);
}

// v6.5: front-end do Transkun V2 ([quadros × 229 × 6]) de um segmento mono 44,1 kHz.
JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxTranskunFeatures(JNIEnv* env, jobject /*thiz*/, jfloatArray audio,
                                                                           jfloatArray freq2mels, jfloatArray windows) {
    int frames = 0;
    const std::vector<float> f = transkunFeatures(toVector(env, audio), toVector(env, freq2mels), toVector(env, windows), &frames);
    jfloatArray out = env->NewFloatArray(static_cast<jsize>(f.size()));
    if (out != nullptr && !f.empty()) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(f.size()), f.data());
    return out;
}

// v6.3: velocity MIDI (45–127) de cada golpe pelo pico RMS do áudio da bateria (mono 44,1 kHz).
JNIEXPORT jintArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxDrumVelocities(JNIEnv* env, jobject /*thiz*/, jstring path44k,
                                                                         jfloatArray times, jintArray keys) {
    static_assert(sizeof(jint) == sizeof(int), "jint precisa ter 32 bits");
    std::vector<float> x;
    if (!readF32(toString(env, path44k), x) || times == nullptr || keys == nullptr) return env->NewIntArray(0);
    const jsize nk = env->GetArrayLength(keys);
    std::vector<int> k(static_cast<size_t>(nk));
    if (nk > 0) env->GetIntArrayRegion(keys, 0, nk, reinterpret_cast<jint*>(k.data()));
    const std::vector<int> v = drumVelocities(x, toVector(env, times), k, 44100);
    jintArray out = env->NewIntArray(static_cast<jsize>(v.size()));
    if (out != nullptr && !v.empty()) env->SetIntArrayRegion(out, 0, static_cast<jsize>(v.size()), reinterpret_cast<const jint*>(v.data()));
    return out;
}

JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxBasicPitchNotes(
    JNIEnv* env, jobject /*thiz*/, jfloatArray note, jfloatArray onset, jint nFrames, jfloat onsetThreshold,
    jfloat frameThreshold, jint minNoteFrames, jint minMidi, jint maxMidi, jint monoMode) {
    BasicPitchParams p;
    p.onsetThreshold = onsetThreshold;
    p.frameThreshold = frameThreshold;
    p.minNoteFrames = std::max(1, static_cast<int>(minNoteFrames));
    p.minMidi = minMidi;
    p.maxMidi = maxMidi;
    std::vector<NoteEvent> ev = basicPitchNotes(toVector(env, note), toVector(env, onset), nFrames, p);
    if (monoMode == 1) ev = monophonic(ev, true);
    if (monoMode == 2) ev = monophonic(ev, false);
    if (monoMode == 3) ev = suppressHarmonics(ev);
    std::vector<float> out;
    out.reserve(ev.size() * 4);
    for (const auto& e : ev) {
        out.push_back(e.startSec);
        out.push_back(e.endSec);
        out.push_back(static_cast<float>(e.midi));
        out.push_back(e.amplitude);
    }
    return toJava(env, out);
}

JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxOnsets(JNIEnv* env, jobject /*thiz*/, jstring path22k,
                                                                  jfloat k) {
    std::vector<float> x;
    if (!readF32(toString(env, path22k), x)) return env->NewFloatArray(0);
    return toJava(env, onsetTimes(x, k));
}

JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxBeatThisMel(JNIEnv* env, jobject /*thiz*/, jstring path22k) {
    std::vector<float> x;
    if (!readF32(toString(env, path22k), x)) return env->NewFloatArray(0);
    int frames = 0;
    return toJava(env, beatThisMel(x, &frames));
}

JNIEXPORT jdoubleArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxBeatThisPeaks(JNIEnv* env, jobject /*thiz*/, jfloatArray logits) {
    const std::vector<double> p = beatThisPeaks(toVector(env, logits));
    jdoubleArray arr = env->NewDoubleArray(static_cast<jsize>(p.size()));
    if (arr != nullptr && !p.empty()) env->SetDoubleArrayRegion(arr, 0, static_cast<jsize>(p.size()), p.data());
    return arr;
}

JNIEXPORT jintArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxChords(JNIEnv* env, jobject /*thiz*/, jfloatArray note,
                                                                  jint nFrames, jdoubleArray beatSec) {
    std::vector<double> beats;
    if (beatSec != nullptr) {
        const jsize n = env->GetArrayLength(beatSec);
        beats.resize(static_cast<size_t>(n));
        env->GetDoubleArrayRegion(beatSec, 0, n, beats.data());
    }
    const std::vector<ChordBeat> c = chordsPerBeat(toVector(env, note), nFrames, beats);
    std::vector<jint> out;
    out.reserve(c.size() * 2);
    for (const auto& b : c) {
        out.push_back(b.root);
        out.push_back(b.quality);
    }
    jintArray arr = env->NewIntArray(static_cast<jsize>(out.size()));
    if (arr != nullptr && !out.empty()) env->SetIntArrayRegion(arr, 0, static_cast<jsize>(out.size()), out.data());
    return arr;
}

JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxDrums(JNIEnv* env, jobject /*thiz*/, jstring path22k,
                                                                 jboolean isolated, jfloat sensitivity) {
    std::vector<float> x;
    if (!readF32(toString(env, path22k), x)) return env->NewFloatArray(0);
    DrumParams p;
    p.isolatedStem = isolated == JNI_TRUE;
    p.sensitivity = sensitivity;
    std::vector<float> out;
    for (const auto& h : detectDrums(x, p)) {
        out.push_back(h.timeSec);
        out.push_back(static_cast<float>(h.gmKey));
        out.push_back(h.velocity);
    }
    return toJava(env, out);
}

JNIEXPORT jdoubleArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxAlign(JNIEnv* env, jobject /*thiz*/, jstring pathA,
                                                                 jstring pathB, jdouble maxLagSec) {
    std::vector<float> a, b;
    jdouble out[2] = {0.0, 0.0};
    if (readF32(toString(env, pathA), a) && readF32(toString(env, pathB), b)) {
        double conf = 0.0;
        out[0] = alignOffsetSec(a, b, maxLagSec, &conf);
        out[1] = conf;
    }
    jdoubleArray arr = env->NewDoubleArray(2);
    if (arr != nullptr) env->SetDoubleArrayRegion(arr, 0, 2, out);
    return arr;
}

// ------------------------------------------------------------------------------------------------
// Demucs (separador neural opcional)
// ------------------------------------------------------------------------------------------------

JNIEXPORT jlong JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDemucsCreate(JNIEnv* env, jobject /*thiz*/, jstring pcmPath,
                                                                      jint channels, jint sources, jint stride) {
    StereoPcm pcm;
    if (sources <= 0 || !loadPcm48k(toString(env, pcmPath), channels, pcm)) return 0;
    const Resampler rs(48000, demucs::kSampleRate);
    StereoPcm mix;
    mix.sampleRate = demucs::kSampleRate;
    mix.left = rs.process(pcm.left.data(), pcm.left.size());
    std::vector<float>().swap(pcm.left);
    mix.right = rs.process(pcm.right.data(), pcm.right.size());
    std::vector<float>().swap(pcm.right);
    try {
        return reinterpret_cast<jlong>(new DemucsJob(std::move(mix), sources, stride));
    } catch (...) {
        return 0;  // sem memória: o Kotlin avisa o músico
    }
}

JNIEXPORT jint JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDemucsSegments(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* job = reinterpret_cast<DemucsJob*>(handle);
    return job != nullptr ? job->segmentCount() : 0;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDemucsPrepare(JNIEnv* env, jobject /*thiz*/, jlong handle,
                                                                       jint k, jobject mixBuf, jobject specBuf, jboolean swapLR) {
    auto* job = reinterpret_cast<DemucsJob*>(handle);
    if (job == nullptr || k < 0 || k >= job->segmentCount()) return JNI_FALSE;
    auto* mix = static_cast<float*>(env->GetDirectBufferAddress(mixBuf));
    auto* spec = static_cast<float*>(env->GetDirectBufferAddress(specBuf));
    if (mix == nullptr || spec == nullptr) return JNI_FALSE;
    if (env->GetDirectBufferCapacity(mixBuf) < static_cast<jlong>(2) * demucs::kSegment * 4 ||
        env->GetDirectBufferCapacity(specBuf) < static_cast<jlong>(4) * demucs::kBins * demucs::kFrames * 4)
        return JNI_FALSE;
    job->prepare(k, mix, spec, swapLR == JNI_TRUE);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDemucsConsume(JNIEnv* env, jobject /*thiz*/, jlong handle,
                                                                       jint k, jobject specBuf, jobject waveBuf, jboolean swapLR,
                                                                       jboolean finalPass) {
    auto* job = reinterpret_cast<DemucsJob*>(handle);
    if (job == nullptr || k < 0 || k >= job->segmentCount()) return JNI_FALSE;
    auto* spec = static_cast<const float*>(env->GetDirectBufferAddress(specBuf));
    auto* wave = static_cast<const float*>(env->GetDirectBufferAddress(waveBuf));
    if (spec == nullptr || wave == nullptr) return JNI_FALSE;
    const jlong s = job->sources();
    if (env->GetDirectBufferCapacity(specBuf) < s * 4 * demucs::kBins * demucs::kFrames * 4 ||
        env->GetDirectBufferCapacity(waveBuf) < s * 2 * demucs::kSegment * 4)
        return JNI_FALSE;
    job->consume(k, spec, wave, swapLR == JNI_TRUE, finalPass == JNI_TRUE);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDemucsWriteSource(JNIEnv* env, jobject /*thiz*/, jlong handle,
                                                                           jint source, jstring outPath) {
    auto* job = reinterpret_cast<DemucsJob*>(handle);
    if (job == nullptr || source < 0 || source >= job->sources()) return JNI_FALSE;
    return writeF32(toString(env, outPath), job->sourceMono22k(source)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDemucsWriteSource44k(JNIEnv* env, jobject /*thiz*/, jlong handle,
                                                                              jint source, jstring outPath) {
    auto* job = reinterpret_cast<DemucsJob*>(handle);
    if (job == nullptr || source < 0 || source >= job->sources()) return JNI_FALSE;
    return writeF32(toString(env, outPath), job->sourceMono44k(source)) ? JNI_TRUE : JNI_FALSE;
}

// v7.2.1 — stems de reprodução do mixer do Estúdio (funções novas)
JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDemucsSetStereoSink(JNIEnv* env, jobject /*thiz*/, jlong handle,
                                                                              jobjectArray paths) {
    auto* job = reinterpret_cast<DemucsJob*>(handle);
    if (job == nullptr) return JNI_FALSE;
    return job->setStereoSink(toStrings(env, paths)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDemucsCloseStereoSink(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* job = reinterpret_cast<DemucsJob*>(handle);
    return (job != nullptr && job->closeStereoSink()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeBuildPlaybackStems(JNIEnv* env, jobject /*thiz*/, jobjectArray in44,
                                                                             jstring vsPath, jobjectArray out48, jint otherIdx) {
    try {
        return static_cast<jlong>(buildPlaybackStems(toStrings(env, in44), toString(env, vsPath), toStrings(env, out48),
                                                     static_cast<int>(otherIdx)));
    } catch (...) {
        return -1;
    }
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDemucsFree(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    delete reinterpret_cast<DemucsJob*>(handle);
}

// V6.8 — buffers diretos em memória nativa (calloc + NewDirectByteBuffer: nada no heap Java). Cache KV do MuScriptor e
// entradas/saídas do HTDemucs.
JNIEXPORT jobject JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDirectAlloc(JNIEnv* env, jobject /*thiz*/, jlong bytes) {
    uint8_t* p = stagereaper::mukv::alloc(bytes);
    if (p == nullptr) return nullptr;
    jobject buf = env->NewDirectByteBuffer(p, bytes);
    if (buf == nullptr) stagereaper::mukv::release(p);
    return buf;
}

JNIEXPORT void JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDirectFree(JNIEnv* env, jobject /*thiz*/, jobject buf) {
    if (buf == nullptr) return;
    stagereaper::mukv::release(static_cast<uint8_t*>(env->GetDirectBufferAddress(buf)));
}

JNIEXPORT jobject JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeMuKvGrow(JNIEnv* env, jobject /*thiz*/, jobject old, jlong blocks,
                                                                   jlong oldCap, jlong newCap, jlong keep, jlong rowBytes) {
    const auto* src = old != nullptr ? static_cast<const uint8_t*>(env->GetDirectBufferAddress(old)) : nullptr;
    if (src != nullptr && env->GetDirectBufferCapacity(old) < blocks * oldCap * rowBytes) return nullptr;
    uint8_t* nb = stagereaper::mukv::grow(src, blocks, src != nullptr ? oldCap : 0, newCap, src != nullptr ? keep : 0, rowBytes);
    if (nb == nullptr) return nullptr;
    jobject buf = env->NewDirectByteBuffer(nb, blocks * newCap * rowBytes);
    if (buf == nullptr) stagereaper::mukv::release(nb);
    return buf;  // o antigo continua vivo: o Kotlin libera depois de trocar a referência
}

JNIEXPORT jboolean JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeMuKvAppend(JNIEnv* env, jobject /*thiz*/, jobject cache, jobject src,
                                                                     jlong blocks, jlong cap, jlong t, jlong s, jlong rowBytes) {
    if (cache == nullptr || src == nullptr) return JNI_FALSE;
    auto* dst = static_cast<uint8_t*>(env->GetDirectBufferAddress(cache));
    const auto* from = static_cast<const uint8_t*>(env->GetDirectBufferAddress(src));
    return stagereaper::mukv::append(dst, env->GetDirectBufferCapacity(cache), from, env->GetDirectBufferCapacity(src), blocks, cap, t,
                                     s, rowBytes) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlongArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeDirectStats(JNIEnv* env, jobject /*thiz*/, jboolean resetPeak) {
    const jlong v[2] = {stagereaper::mukv::liveBytes().load(), stagereaper::mukv::peakBytes().load()};
    if (resetPeak) stagereaper::mukv::peakBytes().store(stagereaper::mukv::liveBytes().load());
    jlongArray out = env->NewLongArray(2);
    if (out != nullptr) env->SetLongArrayRegion(out, 0, 2, v);
    return out;
}


// v7.3 (PESTO calibrado): passa-banda vocal sem fase antes do PESTO (só stem de voz isolado)
JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxVocalBandpass(JNIEnv* env, jobject /*thiz*/, jfloatArray audio,
                                                                         jint sampleRate, jfloat lo, jfloat hi) {
    return toJava(env, vocalBandpass(toVector(env, audio), static_cast<int>(sampleRate), lo, hi));
}

// v7.3 (RMVPE Pro): mel 128 HTK [128][T] (16 kHz mono) — T = tamanho / 128
JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxRmvpeMel(JNIEnv* env, jobject /*thiz*/, jfloatArray audio16) {
    int frames = 0;
    return toJava(env, rmvpeMel(toVector(env, audio16), &frames));
}

// v7.3 (RMVPE Pro): saliência [T][360] → [hz(T), confiança(T)]
JNIEXPORT jfloatArray JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxRmvpeDecode(JNIEnv* env, jobject /*thiz*/, jfloatArray sal, jint frames) {
    const std::vector<float> s = toVector(env, sal);
    const int T = std::max(0, std::min(static_cast<int>(frames), static_cast<int>(s.size() / 360)));
    std::vector<float> out(static_cast<size_t>(T) * 2);
    if (T > 0) rmvpeDecode(s.data(), T, out.data(), out.data() + T);
    return toJava(env, out);
}
}  // extern "C"

// v7.1 (Frente 6a): "Recalibrar BPM / Tempo 1 com stems" — função NOVA; reaproveita os stems da IA em cache
extern "C" JNIEXPORT jstring JNICALL
Java_com_stagereaper_console_StudioTranscribeNative_nativeTxStemBeatMap(JNIEnv* env, jobject /*thiz*/, jstring drumsPath,
                                                                       jint drumsRate, jstring bassPath, jint bassRate,
                                                                       jlong trackFrames, jint sixEightPref) {
    try {
        std::vector<float> d, bsrc;
        if (!readF32(toString(env, drumsPath), d) || d.empty() || drumsRate < 8000) return env->NewStringUTF("");
        std::vector<float> d48 = drumsRate == 48000 ? d : Resampler(drumsRate, 48000).process(d.data(), d.size());
        d.clear();
        d.shrink_to_fit();
        std::vector<float> b48;
        const std::string bp = toString(env, bassPath);
        if (!bp.empty() && bassRate >= 8000 && readF32(bp, bsrc) && !bsrc.empty())
            b48 = bassRate == 48000 ? bsrc : Resampler(bassRate, 48000).process(bsrc.data(), bsrc.size());
        const std::string json = stagereaper::stemBeatMapJson(d48, b48, static_cast<int64_t>(trackFrames), static_cast<int>(sixEightPref));
        return env->NewStringUTF(json.c_str());
    } catch (...) {
        // falta de memória ou arquivo corrompido: nada de derrubar o app
        return env->NewStringUTF("");
    }
}
