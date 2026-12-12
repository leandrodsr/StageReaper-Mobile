// Ponte C para a bancada em Python (ctypes): expõe o núcleo StudioTranscribe sem JNI.
#include "StudioTranscribe.h"
#include <cstring>
#include <memory>
using namespace stagereaper::tx;

extern "C" {
int tx_bp_notes(const float* note, const float* onset, int n, float onT, float frT, int minLen, int minMidi, int maxMidi,
                float* out, int maxOut) {
    BasicPitchParams p; p.onsetThreshold = onT; p.frameThreshold = frT; p.minNoteFrames = minLen; p.minMidi = minMidi; p.maxMidi = maxMidi;
    std::vector<float> a(note, note + static_cast<size_t>(n) * 88), b(onset, onset + static_cast<size_t>(n) * 88);
    auto ev = basicPitchNotes(std::move(a), std::move(b), n, p);
    int k = 0;
    for (auto& e : ev) { if (k >= maxOut) break; out[k*4]=e.startSec; out[k*4+1]=e.endSec; out[k*4+2]=e.midi; out[k*4+3]=e.amplitude; ++k; }
    return static_cast<int>(ev.size());
}
int tx_bp_notes_mode(const float* note, const float* onset, int n, float onT, float frT, int minLen, int minMidi, int maxMidi,
                     int mono, float* out, int maxOut) {
    BasicPitchParams p; p.onsetThreshold = onT; p.frameThreshold = frT; p.minNoteFrames = minLen; p.minMidi = minMidi; p.maxMidi = maxMidi;
    std::vector<float> a(note, note + static_cast<size_t>(n) * 88), b(onset, onset + static_cast<size_t>(n) * 88);
    auto ev = basicPitchNotes(std::move(a), std::move(b), n, p);
    if (mono == 1) ev = monophonic(ev, true);
    if (mono == 2) ev = monophonic(ev, false);
    if (mono == 3) ev = suppressHarmonics(ev);
    int k = 0;
    for (auto& e : ev) { if (k >= maxOut) break; out[k*4]=e.startSec; out[k*4+1]=e.endSec; out[k*4+2]=e.midi; out[k*4+3]=e.amplitude; ++k; }
    return k;
}
int tx_chords(const float* note, int n, const double* beats, int nb, int* roots, int* quals) {
    std::vector<float> a(note, note + static_cast<size_t>(n) * 88);
    std::vector<double> b(beats, beats + nb);
    auto c = chordsPerBeat(a, n, b);
    for (int i = 0; i < nb; ++i) { roots[i] = c[i].root; quals[i] = c[i].quality; }
    return nb;
}
int tx_drums(const float* x, int n, int isolated, float* out, int maxOut) {
    DrumParams p; p.isolatedStem = isolated != 0;
    auto h = detectDrums(std::vector<float>(x, x + n), p);
    int k = 0;
    for (auto& e : h) { if (k >= maxOut) break; out[k*3]=e.timeSec; out[k*3+1]=e.gmKey; out[k*3+2]=e.velocity; ++k; }
    return static_cast<int>(h.size());
}
int tx_onsets(const float* x, int n, float k, float* out, int maxOut) {
    auto o = onsetTimes(std::vector<float>(x, x + n), k);
    int c = 0;
    for (float v : o) { if (c >= maxOut) break; out[c++] = v; }
    return static_cast<int>(o.size());
}
int tx_btmel(const float* x, int n, float* out, int maxOut) {
    int frames = 0; auto m = beatThisMel(std::vector<float>(x, x + n), &frames);
    std::memcpy(out, m.data(), sizeof(float) * std::min<size_t>(m.size(), static_cast<size_t>(maxOut)));
    return frames;
}
double tx_align(const float* a, int na, const float* b, int nb, double maxLag, double* conf) {
    return alignOffsetSec(std::vector<float>(a, a + na), std::vector<float>(b, b + nb), maxLag, conf);
}
int tx_resample(const float* x, int n, int inRate, int outRate, float* out, int maxOut) {
    Resampler r(inRate, outRate); auto y = r.process(x, static_cast<size_t>(n));
    std::memcpy(out, y.data(), sizeof(float) * std::min<size_t>(y.size(), static_cast<size_t>(maxOut)));
    return static_cast<int>(y.size());
}
void tx_spec(const float* l, const float* r, float* out) { demucs::spec(l, r, demucs::kSegment, out); }
void tx_ispec(const float* re, const float* im, float* out) { demucs::ispec(re, im, demucs::kSegment, out); }
void* tx_job_new(const float* l, const float* r, int n, int sources) {
    StereoPcm p; p.left.assign(l, l + n); p.right.assign(r, r + n); p.sampleRate = 44100;
    return new DemucsJob(std::move(p), sources);
}
int tx_job_segments(void* j) { return static_cast<DemucsJob*>(j)->segmentCount(); }
void tx_job_prepare(void* j, int k, float* mix, float* spec) { static_cast<DemucsJob*>(j)->prepare(k, mix, spec); }
void tx_job_consume(void* j, int k, const float* spec, const float* wave) { static_cast<DemucsJob*>(j)->consume(k, spec, wave); }
int tx_job_source(void* j, int s, float* out, int maxOut) {
    auto v = static_cast<DemucsJob*>(j)->sourceMono22k(s);
    std::memcpy(out, v.data(), sizeof(float) * std::min<size_t>(v.size(), static_cast<size_t>(maxOut)));
    return static_cast<int>(v.size());
}
int tx_job_source44(void* j, int s, float* out, int maxOut) {
    auto v = static_cast<DemucsJob*>(j)->sourceMono44k(s);
    std::memcpy(out, v.data(), sizeof(float) * std::min<size_t>(v.size(), static_cast<size_t>(maxOut)));
    return static_cast<int>(v.size());
}
int tx_adtof_spec(const float* x, int n, float* out, int maxFrames) {
    int frames = 0; auto v = adtofSpec(std::vector<float>(x, x + n), &frames);
    std::memcpy(out, v.data(), sizeof(float) * std::min<size_t>(v.size(), static_cast<size_t>(maxFrames) * kAdtofBins));
    return frames;
}
int tx_adtof_peaks(const float* act, int frames, float sens, float* out, int maxOut) {
    auto h = adtofPeaks(std::vector<float>(act, act + static_cast<size_t>(frames) * kAdtofClasses), frames, sens);
    int k = 0;
    for (auto& e : h) { if (k >= maxOut) break; out[k*3]=e.timeSec; out[k*3+1]=static_cast<float>(e.gmKey); out[k*3+2]=e.velocity; ++k; }
    return k;
}
int tx_hpss(const float* x, int n, float* out) {
    auto h = hpssHarmonic(std::vector<float>(x, x + n));
    std::memcpy(out, h.data(), sizeof(float) * h.size()); return static_cast<int>(h.size());
}
int tx_f0notes(const float* hz, const float* conf, int T, float thr, int lo, int hi, float minDur, float gap, int med, float change,
               int lock, float* out, int maxOut) {
    F0NoteParams p; p.threshold = thr; p.minMidi = lo; p.maxMidi = hi; p.minDurSec = minDur; p.mergeGapSec = gap; p.median = med;
    p.change = change; p.octaveLock = lock != 0;
    auto ev = f0Notes(std::vector<float>(hz, hz + T), std::vector<float>(conf, conf + T), p);
    int k = 0;
    for (auto& e : ev) { if (k >= maxOut) break; out[k*4]=e.startSec; out[k*4+1]=e.endSec; out[k*4+2]=e.midi; out[k*4+3]=e.amplitude; ++k; }
    return k;
}
int tx_leakgate(const float* stem, const float* mix, int n, int sr, const float* se, int nNotes, float ratio, unsigned char* keep) {
    auto k = leakGate(std::vector<float>(stem, stem + n), std::vector<float>(mix, mix + n), sr, std::vector<float>(se, se + 2 * nNotes), ratio);
    std::memcpy(keep, k.data(), k.size()); return static_cast<int>(k.size());
}
int tx_mumel(const float* x, int n, float* out) {
    int frames = 0; auto v = muscriptorMel(std::vector<float>(x, x + n), &frames);
    std::memcpy(out, v.data(), sizeof(float) * v.size()); return frames;
}
int tx_drum_vel(const float* x, int n, const float* t, const int* k, int nh, int* out) {
    auto v = drumVelocities(std::vector<float>(x, x + n), std::vector<float>(t, t + nh), std::vector<int>(k, k + nh), 44100);
    std::memcpy(out, v.data(), sizeof(int) * v.size()); return static_cast<int>(v.size());
}
int tx_transkun_feat(const float* x, int n, const float* f2m, const float* win, float* out, int maxFrames) {
    int fr = 0; auto v = transkunFeatures(std::vector<float>(x, x + n), std::vector<float>(f2m, f2m + 2049 * 229),
                                          std::vector<float>(win, win + 6 * 4096), &fr);
    if (fr > maxFrames) return -fr;
    std::memcpy(out, v.data(), sizeof(float) * v.size()); return fr;
}
void tx_job_free(void* j) { delete static_cast<DemucsJob*>(j); }
}
// v7.3 — PESTO calibrado (anti-oitava + passa-banda) e RMVPE Pro (mel + decodificação)
extern "C" {
int tx_f0notes2(const float* hz, const float* conf, int T, float thr, int lo, int hi, float minDur, float gap, int med,
                float change, int lock, int antiOct, float* out, int maxOut) {
    F0NoteParams p; p.threshold = thr; p.minMidi = lo; p.maxMidi = hi; p.minDurSec = minDur; p.mergeGapSec = gap;
    p.median = med; p.change = change; p.octaveLock = lock != 0; p.antiOctaveFrames = antiOct;
    auto ev = f0Notes(std::vector<float>(hz, hz + T), std::vector<float>(conf, conf + T), p);
    int k = 0;
    for (auto& e : ev) { if (k >= maxOut) break; out[k*4]=e.startSec; out[k*4+1]=e.endSec; out[k*4+2]=e.midi; out[k*4+3]=e.amplitude; ++k; }
    return k;
}
int tx_bandpass(const float* x, int n, int sr, float lo, float hi, float* out) {
    auto y = vocalBandpass(std::vector<float>(x, x + n), sr, lo, hi);
    std::memcpy(out, y.data(), sizeof(float) * y.size()); return static_cast<int>(y.size());
}
int tx_rmvpe_mel(const float* x, int n, float* out, int maxOut) {
    int T = 0; auto m = rmvpeMel(std::vector<float>(x, x + n), &T);
    if (static_cast<int>(m.size()) > maxOut) return -1;
    std::memcpy(out, m.data(), sizeof(float) * m.size()); return T;
}
void tx_rmvpe_decode(const float* sal, int T, float* hz, float* conf) { rmvpeDecode(sal, T, hz, conf); }
}
