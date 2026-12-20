// v7.0 Estúdio — Etapa 7.4: núcleo DSP da transcrição offline. Ver StudioTranscribe.h.
#include "StudioTranscribe.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <numeric>
#include <queue>

namespace stagereaper {
namespace tx {

namespace {
constexpr double kPi = 3.14159265358979323846;

double besselI0(double x) {
    double sum = 1.0;
    double term = 1.0;
    const double q = x * x / 4.0;
    for (int k = 1; k < 64; ++k) {
        term *= q / (static_cast<double>(k) * k);
        sum += term;
        if (term < sum * 1e-12) break;
    }
    return sum;
}

int gcdInt(int a, int b) {
    while (b != 0) {
        const int t = a % b;
        a = b;
        b = t;
    }
    return a;
}

float medianSmall(float* v, int n) {
    std::nth_element(v, v + n / 2, v + n);
    return v[n / 2];
}

int nextPow2(int n) {
    int p = 1;
    while (p < n) p <<= 1;
    return p;
}

std::vector<float> hann(int n) {  // periódica (torch.hann_window)
    std::vector<float> w(static_cast<size_t>(n));
    for (int i = 0; i < n; ++i) w[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / n));
    return w;
}

/** Índice com reflexão (modo "reflect" do torch/numpy: a borda não se repete). */
inline int reflectIndex(int i, int n) {
    if (n <= 1) return 0;
    const int period = 2 * (n - 1);
    i %= period;
    if (i < 0) i += period;
    return i < n ? i : period - i;
}
}  // namespace

// ============================================================================================
// FFT
// ============================================================================================
Fft::Fft(int n) : n_(n) {
    rev_.resize(static_cast<size_t>(n));
    int bits = 0;
    while ((1 << bits) < n) ++bits;
    for (int i = 0; i < n; ++i) {
        int r = 0;
        for (int b = 0; b < bits; ++b)
            if (i & (1 << b)) r |= 1 << (bits - 1 - b);
        rev_[static_cast<size_t>(i)] = r;
    }
    tw_.resize(static_cast<size_t>(n / 2));
    for (int k = 0; k < n / 2; ++k) {
        const double a = -2.0 * kPi * k / n;
        tw_[static_cast<size_t>(k)] = std::complex<float>(static_cast<float>(std::cos(a)), static_cast<float>(std::sin(a)));
    }
}

void Fft::transform(std::complex<float>* data, bool inverse) const {
    const int n = n_;
    for (int i = 0; i < n; ++i) {
        const int r = rev_[static_cast<size_t>(i)];
        if (r > i) std::swap(data[i], data[r]);
    }
    for (int len = 2; len <= n; len <<= 1) {
        const int half = len >> 1;
        const int step = n / len;
        for (int i = 0; i < n; i += len) {
            for (int j = 0; j < half; ++j) {
                std::complex<float> w = tw_[static_cast<size_t>(j * step)];
                if (inverse) w = std::conj(w);
                const std::complex<float> u = data[i + j];
                const std::complex<float> v = data[i + j + half] * w;
                data[i + j] = u + v;
                data[i + j + half] = u - v;
            }
        }
    }
}

// ============================================================================================
// Resampler
// ============================================================================================
Resampler::Resampler(int inRate, int outRate, int zeroCrossings) {
    const int g = gcdInt(inRate, outRate);
    up_ = outRate / g;
    down_ = inRate / g;
    // Corte (ciclos por amostra de entrada) logo abaixo do Nyquist mais baixo
    const double cutoff = 0.5 * std::min(1.0, static_cast<double>(up_) / down_) * 0.94;
    half_ = static_cast<int>(std::ceil(zeroCrossings / (2.0 * cutoff)));
    const double beta = 8.0;
    const double i0b = besselI0(beta);
    table_.assign(static_cast<size_t>(up_) * static_cast<size_t>(2 * half_), 0.f);
    for (int ph = 0; ph < up_; ++ph) {
        const double frac = static_cast<double>(ph) / up_;
        double sum = 0.0;
        float* row = &table_[static_cast<size_t>(ph) * static_cast<size_t>(2 * half_)];
        for (int j = 0; j < 2 * half_; ++j) {
            const double t = frac + half_ - 1 - j;
            const double x = 2.0 * cutoff * t;
            const double sinc = std::fabs(x) < 1e-12 ? 1.0 : std::sin(kPi * x) / (kPi * x);
            const double r = t / half_;
            const double win = std::fabs(r) >= 1.0 ? 0.0 : besselI0(beta * std::sqrt(1.0 - r * r)) / i0b;
            const double v = 2.0 * cutoff * sinc * win;
            row[j] = static_cast<float>(v);
            sum += v;
        }
        if (sum > 1e-12)
            for (int j = 0; j < 2 * half_; ++j) row[j] = static_cast<float>(row[j] / sum);
    }
}

size_t Resampler::outputLength(size_t n) const {
    return (n * static_cast<size_t>(up_) + static_cast<size_t>(down_) - 1) / static_cast<size_t>(down_);
}

std::vector<float> Resampler::process(const float* in, size_t n) const {
    const size_t outLen = outputLength(n);
    std::vector<float> out(outLen);
    const int taps = 2 * half_;
    for (size_t o = 0; o < outLen; ++o) {
        const uint64_t pos = static_cast<uint64_t>(o) * static_cast<uint64_t>(down_);
        const int64_t base = static_cast<int64_t>(pos / static_cast<uint64_t>(up_));
        const int ph = static_cast<int>(pos % static_cast<uint64_t>(up_));
        const float* row = &table_[static_cast<size_t>(ph) * static_cast<size_t>(taps)];
        const int64_t first = base - half_ + 1;
        float acc = 0.f;
        if (first >= 0 && first + taps <= static_cast<int64_t>(n)) {
            const float* src = in + first;
            for (int j = 0; j < taps; ++j) acc += src[j] * row[j];
        } else {
            for (int j = 0; j < taps; ++j) {
                const int64_t k = first + j;
                if (k >= 0 && k < static_cast<int64_t>(n)) acc += in[k] * row[j];
            }
        }
        out[o] = acc;
    }
    return out;
}

// ============================================================================================
// Arquivos
// ============================================================================================
bool readPcmS16(const std::string& path, int channels, StereoPcm& out) {
    if (channels != 1 && channels != 2) return false;
    FILE* f = std::fopen(path.c_str(), "rb");
    if (f == nullptr) return false;
    out.left.clear();
    out.right.clear();
    std::vector<int16_t> block(512 * 1024);  // 1 MB por leitura
    const float inv = 1.0f / 32768.0f;
    size_t carry = 0;
    while (true) {
        const size_t got = std::fread(block.data() + carry, sizeof(int16_t), block.size() - carry, f);
        const size_t total = carry + got;
        if (total == 0) break;
        const size_t frames = total / static_cast<size_t>(channels);
        for (size_t i = 0; i < frames; ++i) {
            const float l = block[i * channels] * inv;
            const float r = channels == 2 ? block[i * channels + 1] * inv : l;
            out.left.push_back(l);
            out.right.push_back(r);
        }
        carry = total - frames * static_cast<size_t>(channels);
        if (carry > 0) std::memmove(block.data(), block.data() + frames * channels, carry * sizeof(int16_t));
        if (got == 0) break;
    }
    std::fclose(f);
    return !out.left.empty();
}

void midSide22k(const StereoPcm& pcm, std::vector<float>& mid, std::vector<float>& side) {
    const size_t n = pcm.frames();
    std::vector<float> m(n), s(n);
    for (size_t i = 0; i < n; ++i) {
        m[i] = 0.5f * (pcm.left[i] + pcm.right[i]);
        s[i] = 0.5f * (pcm.left[i] - pcm.right[i]);
    }
    const Resampler rs(pcm.sampleRate, 22050);
    mid = rs.process(m.data(), n);
    std::vector<float>().swap(m);
    side = rs.process(s.data(), n);
}

bool writeF32(const std::string& path, const std::vector<float>& data) {
    FILE* f = std::fopen(path.c_str(), "wb");
    if (f == nullptr) return false;
    const size_t w = std::fwrite(data.data(), sizeof(float), data.size(), f);
    std::fclose(f);
    return w == data.size();
}

bool readF32(const std::string& path, std::vector<float>& out) {
    FILE* f = std::fopen(path.c_str(), "rb");
    if (f == nullptr) return false;
    std::fseek(f, 0, SEEK_END);
    const long bytes = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    if (bytes <= 0) {
        std::fclose(f);
        return false;
    }
    out.resize(static_cast<size_t>(bytes) / sizeof(float));
    const size_t r = std::fread(out.data(), sizeof(float), out.size(), f);
    std::fclose(f);
    return r == out.size();
}

// ============================================================================================
// Basic Pitch
// ============================================================================================
namespace {
constexpr int kKeys = 88;
constexpr int kMidiOffset = 21;
constexpr int kMaxFreqIdx = 87;
constexpr int kAnnotFrames = 172;
}  // namespace

double basicPitchFrameTime(int frame) {
    const double hopSec = 256.0 / 22050.0;
    const double windowOffset = hopSec * (kAnnotFrames - (43844.0 / 256.0)) + 0.0018;
    return frame * hopSec - windowOffset * std::floor(static_cast<double>(frame) / kAnnotFrames);
}

std::vector<NoteEvent> basicPitchNotes(std::vector<float> frames, std::vector<float> onsets, int n,
                                       const BasicPitchParams& p) {
    std::vector<NoteEvent> out;
    if (n <= 2 || frames.size() < static_cast<size_t>(n) * kKeys || onsets.size() < static_cast<size_t>(n) * kKeys) return out;
    auto at = [](std::vector<float>& m, int t, int f) -> float& { return m[static_cast<size_t>(t) * kKeys + f]; };

    // Faixa de alturas
    const int lo = std::max(0, p.minMidi - kMidiOffset);
    const int hi = std::min(kKeys - 1, p.maxMidi - kMidiOffset);
    for (int t = 0; t < n; ++t)
        for (int f = 0; f < kKeys; ++f)
            if (f < lo || f > hi) {
                at(frames, t, f) = 0.f;
                at(onsets, t, f) = 0.f;
            }

    // Onsets inferidos das diferenças de frames (n_diff = 2)
    if (p.inferOnsets) {
        std::vector<float> diff(static_cast<size_t>(n) * kKeys, 0.f);
        float maxDiff = 0.f, maxOnset = 0.f;
        for (int t = 0; t < n; ++t) {
            for (int f = 0; f < kKeys; ++f) {
                maxOnset = std::max(maxOnset, at(onsets, t, f));
                if (t < 2) continue;
                const float cur = at(frames, t, f);
                const float d1 = cur - at(frames, t - 1, f);
                const float d2 = cur - at(frames, t - 2, f);
                const float d = std::max(0.f, std::min(d1, d2));
                diff[static_cast<size_t>(t) * kKeys + f] = d;
                maxDiff = std::max(maxDiff, d);
            }
        }
        if (maxDiff > 0.f) {
            const float scale = maxOnset / maxDiff;
            for (size_t i = 0; i < diff.size(); ++i) onsets[i] = std::max(onsets[i], diff[i] * scale);
        }
    }

    // Picos estritos no tempo (argrelmax), percorridos de trás para frente (tempo e altura decrescentes)
    struct Peak { int t; int f; };
    std::vector<Peak> peaks;
    for (int t = 1; t < n - 1; ++t)
        for (int f = 0; f < kKeys; ++f) {
            const float v = at(onsets, t, f);
            if (v > at(onsets, t - 1, f) && v > at(onsets, t + 1, f) && v >= p.onsetThreshold) peaks.push_back({t, f});
        }

    std::vector<float> rem = frames;
    std::vector<std::array<int, 3>> events;  // início, fim, f
    const float ft = p.frameThreshold;
    for (auto it = peaks.rbegin(); it != peaks.rend(); ++it) {
        const int s = it->t;
        const int f = it->f;
        if (s >= n - 1) continue;
        int i = s + 1;
        int k = 0;
        while (i < n - 1 && k < p.energyTolerance) {
            k = at(rem, i, f) < ft ? k + 1 : 0;
            ++i;
        }
        i -= k;
        if (i - s <= p.minNoteFrames) continue;
        for (int t = s; t < i; ++t) {
            at(rem, t, f) = 0.f;
            if (f < kMaxFreqIdx) at(rem, t, f + 1) = 0.f;
            if (f > 0) at(rem, t, f - 1) = 0.f;
        }
        events.push_back({s, i, f});
    }

    if (p.melodiaTrick) {
        // Fila de prioridade: maior energia primeiro; empate = menor índice (igual ao np.argmax)
        using Item = std::pair<float, int64_t>;
        auto cmp = [](const Item& a, const Item& b) {
            if (a.first != b.first) return a.first < b.first;
            return a.second > b.second;
        };
        std::priority_queue<Item, std::vector<Item>, decltype(cmp)> heap(cmp);
        for (int64_t idx = 0; idx < static_cast<int64_t>(n) * kKeys; ++idx)
            if (rem[static_cast<size_t>(idx)] > ft) heap.push({rem[static_cast<size_t>(idx)], idx});
        while (!heap.empty()) {
            const Item top = heap.top();
            heap.pop();
            if (rem[static_cast<size_t>(top.second)] != top.first) continue;  // já zerado
            const int iMid = static_cast<int>(top.second / kKeys);
            const int f = static_cast<int>(top.second % kKeys);
            at(rem, iMid, f) = 0.f;
            auto clear3 = [&](int t) {
                at(rem, t, f) = 0.f;
                if (f < kMaxFreqIdx) at(rem, t, f + 1) = 0.f;
                if (f > 0) at(rem, t, f - 1) = 0.f;
            };
            int i = iMid + 1;
            int k = 0;
            while (i < n - 1 && k < p.energyTolerance) {
                k = at(rem, i, f) < ft ? k + 1 : 0;
                clear3(i);
                ++i;
            }
            const int iEnd = i - 1 - k;
            i = iMid - 1;
            k = 0;
            while (i > 0 && k < p.energyTolerance) {
                k = at(rem, i, f) < ft ? k + 1 : 0;
                clear3(i);
                --i;
            }
            const int iStart = i + 1 + k;
            if (iEnd - iStart <= p.minNoteFrames) continue;
            events.push_back({iStart, iEnd, f});
        }
    }

    out.reserve(events.size());
    for (const auto& e : events) {
        double sum = 0.0;
        for (int t = e[0]; t < e[1]; ++t) sum += at(frames, t, e[2]);
        const float amp = static_cast<float>(sum / std::max(1, e[1] - e[0]));
        out.push_back({static_cast<float>(basicPitchFrameTime(e[0])), static_cast<float>(basicPitchFrameTime(e[1])),
                       e[2] + kMidiOffset, amp});
    }
    std::sort(out.begin(), out.end(), [](const NoteEvent& a, const NoteEvent& b) {
        return a.startSec != b.startSec ? a.startSec < b.startSec : a.midi < b.midi;
    });
    return out;
}

std::vector<float> onsetTimes(const std::vector<float>& x, float k, float minGapSec) {
    constexpr int kN = 1024;
    constexpr int kH = 256;
    constexpr int kB = kN / 2 + 1;
    std::vector<float> out;
    if (x.size() < static_cast<size_t>(kN) * 4) return out;
    const int frames = static_cast<int>((x.size() - kN) / kH) + 1;
    const Fft fft(kN);
    const std::vector<float> win = hann(kN);
    std::vector<std::complex<float>> buf(kN);
    std::vector<float> prev(kB, 0.f), prev2(kB, 0.f), cur(kB);
    std::vector<float> flux(static_cast<size_t>(frames), 0.f);
    for (int t = 0; t < frames; ++t) {
        const float* src = &x[static_cast<size_t>(t) * kH];
        for (int i = 0; i < kN; ++i) buf[static_cast<size_t>(i)] = {src[i] * win[static_cast<size_t>(i)], 0.f};
        fft.transform(buf.data(), false);
        double f = 0.0;
        for (int b = 0; b < kB; ++b) {
            cur[static_cast<size_t>(b)] = std::log1p(100.f * std::abs(buf[static_cast<size_t>(b)]));
            if (t > 0) f += std::max(0.f, cur[static_cast<size_t>(b)] - std::max(prev[static_cast<size_t>(b)], t > 1 ? prev2[static_cast<size_t>(b)] : prev[static_cast<size_t>(b)]));
        }
        flux[static_cast<size_t>(t)] = static_cast<float>(f);
        prev2.swap(prev);
        prev = cur;
    }
    std::vector<float> sorted(flux);
    std::nth_element(sorted.begin(), sorted.begin() + static_cast<long>(sorted.size() / 2), sorted.end());
    const float globalMedian = sorted[sorted.size() / 2];
    constexpr int kMed = 22;  // mediana móvel de 45 quadros (~0,5 s)
    std::vector<float> tmp(2 * kMed + 1);
    const double frameSec = static_cast<double>(kH) / 22050.0;
    const double center = (kN / 2.0) / 22050.0;
    double last = -1e9;
    for (int t = 3; t < frames - 3; ++t) {
        const float v = flux[static_cast<size_t>(t)];
        bool isMax = true;
        for (int d = 1; d <= 3 && isMax; ++d)
            if (!(v > flux[static_cast<size_t>(t - d)] && v > flux[static_cast<size_t>(t + d)])) isMax = false;
        if (!isMax) continue;
        int c = 0;
        for (int d = -kMed; d <= kMed; ++d) {
            const int tt = std::min(frames - 1, std::max(0, t + d));
            tmp[static_cast<size_t>(c++)] = flux[static_cast<size_t>(tt)];
        }
        const float med = medianSmall(tmp.data(), c);
        if (v <= med * k + 0.5f * globalMedian) continue;
        const double ts = t * frameSec + center;
        if (ts - last <= minGapSec) continue;
        out.push_back(static_cast<float>(ts));
        last = ts;
    }
    return out;
}

std::vector<NoteEvent> suppressHarmonics(const std::vector<NoteEvent>& notes, float ratio) {
    std::vector<NoteEvent> out;
    out.reserve(notes.size());
    for (size_t i = 0; i < notes.size(); ++i) {
        const NoteEvent& n = notes[i];
        const float dur = std::max(1e-3f, n.endSec - n.startSec);
        bool ghost = false;
        for (size_t j = 0; j < notes.size() && !ghost; ++j) {
            if (j == i) continue;
            const NoteEvent& low = notes[j];
            const int interval = n.midi - low.midi;
            if (interval != 12 && interval != 19 && interval != 24 && interval != 28 && interval != 31) continue;
            const float overlap = std::min(n.endSec, low.endSec) - std::max(n.startSec, low.startSec);
            if (overlap > 0.5f * dur && n.amplitude < ratio * low.amplitude) ghost = true;
        }
        if (!ghost) out.push_back(n);
    }
    return out;
}

std::vector<NoteEvent> monophonic(const std::vector<NoteEvent>& notes, bool preferLowest) {
    std::vector<NoteEvent> sorted = notes;
    std::sort(sorted.begin(), sorted.end(), [](const NoteEvent& a, const NoteEvent& b) { return a.startSec < b.startSec; });
    std::vector<NoteEvent> out;
    size_t i = 0;
    while (i < sorted.size()) {
        size_t j = i + 1;
        while (j < sorted.size() && sorted[j].startSec - sorted[i].startSec < 0.04f) ++j;
        size_t best = i;
        for (size_t k = i + 1; k < j; ++k) {
            const bool better = preferLowest ? (sorted[k].midi < sorted[best].midi && sorted[k].amplitude > 0.6f * sorted[best].amplitude)
                                             : (sorted[k].amplitude > sorted[best].amplitude);
            if (better) best = k;
        }
        out.push_back(sorted[best]);
        i = j;
    }
    for (size_t k = 0; k + 1 < out.size(); ++k) out[k].endSec = std::min(out[k].endSec, out[k + 1].startSec);
    return out;
}

// ============================================================================================
// Beat This!
// ============================================================================================
namespace {
double hzToMelSlaney(double f) {
    const double fSp = 200.0 / 3.0, minLogHz = 1000.0, minLogMel = minLogHz / fSp, logStep = std::log(6.4) / 27.0;
    return f >= minLogHz ? minLogMel + std::log(f / minLogHz) / logStep : f / fSp;
}
double melToHzSlaney(double m) {
    const double fSp = 200.0 / 3.0, minLogHz = 1000.0, minLogMel = minLogHz / fSp, logStep = std::log(6.4) / 27.0;
    return m >= minLogMel ? minLogHz * std::exp(logStep * (m - minLogMel)) : fSp * m;
}
}  // namespace

std::vector<float> beatThisMel(const std::vector<float>& y, int* framesOut) {
    constexpr int kN = 1024, kHop = 441, kMels = 128, kBins = kN / 2 + 1;
    const int n = static_cast<int>(y.size());
    if (framesOut) *framesOut = 0;
    if (n < kN) return {};
    // Banco de filtros triangular "slaney" sem normalização (torchaudio.functional.melscale_fbanks, norm=None)
    std::vector<float> fb(static_cast<size_t>(kBins) * kMels, 0.f);
    const double mMin = hzToMelSlaney(30.0), mMax = hzToMelSlaney(11000.0);
    std::vector<double> fPts(kMels + 2);
    for (int i = 0; i < kMels + 2; ++i) fPts[static_cast<size_t>(i)] = melToHzSlaney(mMin + (mMax - mMin) * i / (kMels + 1));
    for (int k = 0; k < kBins; ++k) {
        const double f = 11025.0 * k / (kBins - 1);
        for (int m = 0; m < kMels; ++m) {
            const double lo = fPts[static_cast<size_t>(m)], c = fPts[static_cast<size_t>(m) + 1], hi = fPts[static_cast<size_t>(m) + 2];
            const double v = std::max(0.0, std::min((f - lo) / (c - lo), (hi - f) / (hi - c)));
            fb[static_cast<size_t>(k) * kMels + static_cast<size_t>(m)] = static_cast<float>(v);
        }
    }
    const int frames = 1 + n / kHop;
    const Fft fft(kN);
    const std::vector<float> win = hann(kN);
    std::vector<std::complex<float>> buf(kN);
    std::vector<float> mag(kBins), out(static_cast<size_t>(frames) * kMels);
    const float norm = 1.0f / std::sqrt(static_cast<float>(kN));
    for (int t = 0; t < frames; ++t) {
        const int s0 = t * kHop - kN / 2;
        for (int i = 0; i < kN; ++i) buf[static_cast<size_t>(i)] = {y[static_cast<size_t>(reflectIndex(s0 + i, n))] * win[static_cast<size_t>(i)], 0.f};
        fft.transform(buf.data(), false);
        for (int k = 0; k < kBins; ++k) mag[static_cast<size_t>(k)] = std::abs(buf[static_cast<size_t>(k)]) * norm;
        for (int m = 0; m < kMels; ++m) {
            double acc = 0.0;
            for (int k = 0; k < kBins; ++k) acc += mag[static_cast<size_t>(k)] * fb[static_cast<size_t>(k) * kMels + static_cast<size_t>(m)];
            out[static_cast<size_t>(t) * kMels + static_cast<size_t>(m)] = static_cast<float>(std::log1p(1000.0 * acc));
        }
    }
    if (framesOut) *framesOut = frames;
    return out;
}

namespace {
std::vector<float> adtofFilterbank() {
    constexpr int kN = 2048, kBins = kN / 2;
    std::vector<int> bins;
    int last = -1;
    const double factor = std::pow(2.0, 1.0 / 12.0);
    for (double f = 20.0; f <= 20000.0 * (1.0 + 1e-12); f *= factor) {
        // argmin |fft_freq − f| (empate → menor índice, como o numpy)
        const double lo = std::floor(f * kN / 44100.0);
        int best = (f - lo * 44100.0 / kN) <= ((lo + 1) * 44100.0 / kN - f) ? static_cast<int>(lo) : static_cast<int>(lo) + 1;
        best = std::min(best, kBins - 1);
        if (best > last) { bins.push_back(best); last = best; }
    }
    const int nf = static_cast<int>(bins.size()) - 2;
    std::vector<float> fb(static_cast<size_t>(nf) * kBins, 0.f);
    for (int i = 0; i < nf; ++i) {
        const int l = bins[static_cast<size_t>(i)], c = bins[static_cast<size_t>(i) + 1], r = bins[static_cast<size_t>(i) + 2];
        float* row = fb.data() + static_cast<size_t>(i) * kBins;
        if (r - l < 2) { row[l] = 1.f; continue; }
        for (int b = l; b < c; ++b) row[b] = static_cast<float>(b - l) / static_cast<float>(c - l);
        row[c] = 1.f;
        for (int b = c + 1; b < std::min(r, kBins); ++b) row[b] = static_cast<float>(r - b) / static_cast<float>(r - c);
        double sum = 0.0;
        for (int b = 0; b < kBins; ++b) sum += row[b];
        if (sum > 0.0) for (int b = 0; b < kBins; ++b) row[b] = static_cast<float>(row[b] / sum);
    }
    return fb;
}
}  // namespace

namespace {
float median17(float* v, int n) {
    std::nth_element(v, v + n / 2, v + n);
    return v[n / 2];
}
}  // namespace

std::vector<float> hpssHarmonic(const std::vector<float>& x, int nfft, int hop, int kTime, int kFreq) {
    const int n = static_cast<int>(x.size());
    if (n <= 0 || nfft <= 0 || hop <= 0) return {};
    const int bins = nfft / 2 + 1;
    const int frames = 1 + n / hop;
    const int halfT = kTime / 2, halfF = kFreq / 2;
    constexpr int kBlock = 512;
    std::vector<float> win(static_cast<size_t>(nfft));
    for (int i = 0; i < nfft; ++i) win[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / nfft));
    std::vector<float> out(static_cast<size_t>(n), 0.f), norm(static_cast<size_t>(n), 0.f);
    const Fft fft(nfft);
    std::vector<std::complex<float>> buf(static_cast<size_t>(nfft));
    std::vector<float> tmp(static_cast<size_t>(std::max(kTime, kFreq)));
    for (int b0 = 0; b0 < frames; b0 += kBlock) {
        const int b1 = std::min(frames, b0 + kBlock);
        const int a0 = std::max(0, b0 - halfT), a1 = std::min(frames, b1 + halfT);
        const int nf = a1 - a0;
        std::vector<std::complex<float>> Z(static_cast<size_t>(nf) * bins);
        std::vector<float> S(static_cast<size_t>(nf) * bins);
        for (int f = 0; f < nf; ++f) {
            const int s0 = (a0 + f) * hop - nfft / 2;
            for (int i = 0; i < nfft; ++i) {
                const int k = s0 + i;
                buf[static_cast<size_t>(i)] = {(k >= 0 && k < n) ? x[static_cast<size_t>(k)] * win[static_cast<size_t>(i)] : 0.f, 0.f};
            }
            fft.transform(buf.data(), false);
            for (int k = 0; k < bins; ++k) {
                Z[static_cast<size_t>(f) * bins + static_cast<size_t>(k)] = buf[static_cast<size_t>(k)];
                S[static_cast<size_t>(f) * bins + static_cast<size_t>(k)] = std::abs(buf[static_cast<size_t>(k)]);
            }
        }
        for (int t = b0; t < b1; ++t) {
            const int f = t - a0;
            for (int k = 0; k < bins; ++k) {
                // Mediana no tempo (borda espelhada) e na frequência (borda espelhada)
                for (int j = -halfT; j <= halfT; ++j) {
                    int tt = t + j;
                    if (tt < 0) tt = -tt - 1;
                    if (tt >= frames) tt = 2 * frames - tt - 1;
                    tt = std::min(std::max(tt, a0), a1 - 1);
                    tmp[static_cast<size_t>(j + halfT)] = S[static_cast<size_t>(tt - a0) * bins + static_cast<size_t>(k)];
                }
                const float h = median17(tmp.data(), kTime);
                for (int j = -halfF; j <= halfF; ++j) {
                    int kk = k + j;
                    if (kk < 0) kk = -kk - 1;
                    if (kk >= bins) kk = 2 * bins - kk - 1;
                    tmp[static_cast<size_t>(j + halfF)] = S[static_cast<size_t>(f) * bins + static_cast<size_t>(kk)];
                }
                const float p = median17(tmp.data(), kFreq);
                const float m = h * h / (h * h + p * p + 1e-12f);
                buf[static_cast<size_t>(k)] = Z[static_cast<size_t>(f) * bins + static_cast<size_t>(k)] * m;
            }
            for (int k = bins; k < nfft; ++k) buf[static_cast<size_t>(k)] = std::conj(buf[static_cast<size_t>(nfft - k)]);
            fft.transform(buf.data(), true);
            const int s0 = t * hop - nfft / 2;
            for (int i = 0; i < nfft; ++i) {
                const int k = s0 + i;
                if (k < 0 || k >= n) continue;
                const float w = win[static_cast<size_t>(i)];
                out[static_cast<size_t>(k)] += buf[static_cast<size_t>(i)].real() / static_cast<float>(nfft) * w;
                norm[static_cast<size_t>(k)] += w * w;
            }
        }
    }
    for (int i = 0; i < n; ++i) out[static_cast<size_t>(i)] = norm[static_cast<size_t>(i)] > 1e-6f ? out[static_cast<size_t>(i)] / norm[static_cast<size_t>(i)] : 0.f;
    return out;
}

std::vector<NoteEvent> f0Notes(const std::vector<float>& hz, const std::vector<float>& conf, const F0NoteParams& p,
                               double frameSec, double offsetSec) {
    const int T = static_cast<int>(std::min(hz.size(), conf.size()));
    std::vector<NoteEvent> notes;
    if (T <= 0 || p.maxMidi < p.minMidi) return notes;
    std::vector<float> m(static_cast<size_t>(T));
    std::vector<char> v(static_cast<size_t>(T));
    for (int t = 0; t < T; ++t) {
        const float f = std::max(hz[static_cast<size_t>(t)], 1e-3f);
        m[static_cast<size_t>(t)] = 69.f + 12.f * std::log2(f / 440.f);
        v[static_cast<size_t>(t)] = conf[static_cast<size_t>(t)] > p.threshold && m[static_cast<size_t>(t)] >= p.minMidi - 0.5f &&
                                    m[static_cast<size_t>(t)] <= p.maxMidi + 0.5f;
    }
    if (p.antiOctaveFrames > 0) {
        // v7.3: desvio de cada quadro sonoro para a mediana da linha (±50 quadros sonoros); só os trechos curtos a
        // ~±12 semitons (±1,5) voltam uma oitava — o salto real de oitava da melodia, longo, fica como está
        std::vector<int> idx;
        for (int t = 0; t < T; ++t) if (v[static_cast<size_t>(t)]) idx.push_back(t);
        std::vector<float> dev(static_cast<size_t>(T), 0.f), w;
        for (size_t i = 0; i < idx.size(); ++i) {
            const auto a = std::lower_bound(idx.begin(), idx.end(), idx[i] - 50) - idx.begin();
            const auto b = std::lower_bound(idx.begin(), idx.end(), idx[i] + 50) - idx.begin();
            w.clear();
            for (auto k = a; k < b; ++k) w.push_back(m[static_cast<size_t>(idx[static_cast<size_t>(k)])]);
            std::nth_element(w.begin(), w.begin() + static_cast<std::ptrdiff_t>(w.size() / 2), w.end());
            float med = w[w.size() / 2];
            if (w.size() % 2 == 0 && w.size() >= 2) {
                const float lower = *std::max_element(w.begin(), w.begin() + static_cast<std::ptrdiff_t>(w.size() / 2));
                med = 0.5f * (med + lower);
            }
            dev[static_cast<size_t>(idx[i])] = m[static_cast<size_t>(idx[i])] - med;
        }
        for (int t = 0; t < T;) {
            const bool jump = v[static_cast<size_t>(t)] && std::fabs(std::fabs(dev[static_cast<size_t>(t)]) - 12.f) < 1.5f;
            if (!jump) { ++t; continue; }
            int u = t;
            while (u < T && v[static_cast<size_t>(u)] && std::fabs(std::fabs(dev[static_cast<size_t>(u)]) - 12.f) < 1.5f) ++u;
            if (u - t < p.antiOctaveFrames) {
                for (int k = t; k < u; ++k) m[static_cast<size_t>(k)] -= dev[static_cast<size_t>(k)] > 0.f ? 12.f : -12.f;
            }
            t = u;
        }
    }
    if (p.octaveLock) {
        std::vector<int> idx;
        for (int t = 0; t < T; ++t) if (v[static_cast<size_t>(t)]) idx.push_back(t);
        std::vector<float> vm(idx.size()), w;
        for (size_t i = 0; i < idx.size(); ++i) vm[i] = m[static_cast<size_t>(idx[i])];
        for (size_t i = 0; i < idx.size(); ++i) {
            const auto a = std::lower_bound(idx.begin(), idx.end(), idx[i] - 100) - idx.begin();
            const auto b = std::lower_bound(idx.begin(), idx.end(), idx[i] + 100) - idx.begin();
            w.assign(vm.begin() + a, vm.begin() + b);
            std::nth_element(w.begin(), w.begin() + static_cast<std::ptrdiff_t>(w.size() / 2), w.end());
            const float d = m[static_cast<size_t>(idx[i])] - w[w.size() / 2];
            if (d > 9.f) m[static_cast<size_t>(idx[i])] -= 12.f;
            else if (d < -9.f) m[static_cast<size_t>(idx[i])] += 12.f;
        }
    }
    if (p.median > 1) {
        std::vector<float> f(static_cast<size_t>(T)), win(static_cast<size_t>(p.median));
        const int h = p.median / 2;
        for (int t = 0; t < T; ++t) {
            for (int j = -h; j < p.median - h; ++j) {
                int tt = t + j;
                if (tt < 0) tt = -tt - 1;
                if (tt >= T) tt = 2 * T - tt - 1;
                tt = std::min(std::max(tt, 0), T - 1);
                win[static_cast<size_t>(j + h)] = m[static_cast<size_t>(tt)];
            }
            std::nth_element(win.begin(), win.begin() + h, win.end());
            f[static_cast<size_t>(t)] = win[static_cast<size_t>(h)];
        }
        for (int t = 0; t < T; ++t) if (v[static_cast<size_t>(t)]) m[static_cast<size_t>(t)] = f[static_cast<size_t>(t)];
    }
    // Viterbi: estados = semitons [min..max] + silêncio
    const int S = p.maxMidi - p.minMidi + 1;
    std::vector<float> cost(static_cast<size_t>(S) + 1, 0.f), next(static_cast<size_t>(S) + 1);
    std::vector<int16_t> back(static_cast<size_t>(T) * (static_cast<size_t>(S) + 1));
    for (int t = 0; t < T; ++t) {
        // melhor predecessor: mesmo estado (0), qualquer nota (change), silêncio (onOff)
        int bestNote = 0;
        for (int s = 1; s < S; ++s) if (cost[static_cast<size_t>(s)] < cost[static_cast<size_t>(bestNote)]) bestNote = s;
        const float cSil = cost[static_cast<size_t>(S)];
        for (int s = 0; s <= S; ++s) {
            float best;
            int from;
            if (s < S) {
                best = cost[static_cast<size_t>(s)]; from = s;
                const int alt = bestNote;
                if (alt != s && cost[static_cast<size_t>(alt)] + p.change < best) { best = cost[static_cast<size_t>(alt)] + p.change; from = alt; }
                if (cSil + p.onOff < best) { best = cSil + p.onOff; from = S; }
            } else {
                best = cSil; from = S;
                if (cost[static_cast<size_t>(bestNote)] + p.onOff < best) { best = cost[static_cast<size_t>(bestNote)] + p.onOff; from = bestNote; }
            }
            float e;
            if (v[static_cast<size_t>(t)]) {
                if (s < S) { const float d = (m[static_cast<size_t>(t)] - static_cast<float>(p.minMidi + s)) / p.sigma; e = 0.5f * d * d; }
                else e = 4.f;
            } else e = s < S ? 4.f : 0.f;
            next[static_cast<size_t>(s)] = best + std::min(e, 12.f);
            back[static_cast<size_t>(t) * (static_cast<size_t>(S) + 1) + static_cast<size_t>(s)] = static_cast<int16_t>(from);
        }
        // normaliza para não crescer sem limite
        const float mn = *std::min_element(next.begin(), next.end());
        for (int s = 0; s <= S; ++s) cost[static_cast<size_t>(s)] = next[static_cast<size_t>(s)] - mn;
    }
    std::vector<int> path(static_cast<size_t>(T));
    int st = static_cast<int>(std::min_element(cost.begin(), cost.end()) - cost.begin());
    for (int t = T - 1; t >= 0; --t) {
        path[static_cast<size_t>(t)] = st;
        st = back[static_cast<size_t>(t) * (static_cast<size_t>(S) + 1) + static_cast<size_t>(st)];
    }
    for (int t = 0; t < T;) {
        if (path[static_cast<size_t>(t)] == S) { ++t; continue; }
        int u = t;
        double c = 0.0;
        while (u < T && path[static_cast<size_t>(u)] == path[static_cast<size_t>(t)]) c += conf[static_cast<size_t>(u++)];
        const float s0 = static_cast<float>(t * frameSec + offsetSec), s1 = static_cast<float>(u * frameSec + offsetSec);
        const int midi = p.minMidi + path[static_cast<size_t>(t)];
        if (!notes.empty() && notes.back().midi == midi && s0 - notes.back().endSec <= p.mergeGapSec) notes.back().endSec = s1;
        else notes.push_back({s0, s1, midi, static_cast<float>(c / (u - t))});
        t = u;
    }
    notes.erase(std::remove_if(notes.begin(), notes.end(), [&](const NoteEvent& e) { return e.endSec - e.startSec < p.minDurSec; }),
                notes.end());
    return notes;
}

namespace {
// Biquad RBJ (Q = 1/√2 = Butterworth 2ª ordem), estado em double
struct Biquad {
    double b0 = 1, b1 = 0, b2 = 0, a1 = 0, a2 = 0;
    void run(std::vector<float>& x) const {
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (float& s : x) {
            const double in = s;
            const double y = b0 * in + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = in; y2 = y1; y1 = y;
            s = static_cast<float>(y);
        }
    }
};
Biquad rbj(bool high, double f, int sr) {
    const double w = 2.0 * 3.14159265358979323846 * f / sr, c = std::cos(w), al = std::sin(w) / (2.0 * 0.7071067811865476);
    const double a0 = 1 + al;
    Biquad q;
    if (high) { q.b0 = (1 + c) / 2 / a0; q.b1 = -(1 + c) / a0; q.b2 = (1 + c) / 2 / a0; }
    else { q.b0 = (1 - c) / 2 / a0; q.b1 = (1 - c) / a0; q.b2 = (1 - c) / 2 / a0; }
    q.a1 = -2 * c / a0; q.a2 = (1 - al) / a0;
    return q;
}
}  // namespace

std::vector<float> vocalBandpass(const std::vector<float>& x, int sampleRate, float lo, float hi) {
    std::vector<float> y(x);
    if (y.empty() || sampleRate <= 0 || !(lo > 0.f) || !(hi > lo) || hi >= 0.5f * static_cast<float>(sampleRate)) return y;
    const Biquad hp = rbj(true, lo, sampleRate), lp = rbj(false, hi, sampleRate);
    hp.run(y); lp.run(y);
    std::reverse(y.begin(), y.end());        // volta: fase zero (filtfilt)
    hp.run(y); lp.run(y);
    std::reverse(y.begin(), y.end());
    return y;
}

std::vector<float> rmvpeMel(const std::vector<float>& x16, int* frames) {
    static constexpr int kN = 1024, kHop = 160, kMels = 128, kBins = kN / 2 + 1;
    static constexpr double kSr = 16000.0, kPi = 3.14159265358979323846;
    if (frames) *frames = 0;
    if (x16.empty()) return {};
    // banco mel HTK com norma Slaney (igual ao librosa/RVC), montado uma vez (estático thread-safe)
    struct Bank { std::vector<float> w; std::vector<int> lo, hi; };
    static const Bank bank = [] {
        Bank b;
        auto hz2 = [](double f) { return 2595.0 * std::log10(1.0 + f / 700.0); };
        auto mel2 = [](double m) { return 700.0 * (std::pow(10.0, m / 2595.0) - 1.0); };
        std::vector<double> pts(kMels + 2);
        const double m0 = hz2(30.0), m1 = hz2(8000.0);
        for (int i = 0; i < kMels + 2; ++i) pts[static_cast<size_t>(i)] = mel2(m0 + (m1 - m0) * i / (kMels + 1));
        b.w.assign(static_cast<size_t>(kMels) * kBins, 0.f);
        b.lo.assign(kMels, kBins); b.hi.assign(kMels, 0);
        for (int m = 0; m < kMels; ++m) {
            const double l = pts[static_cast<size_t>(m)], c = pts[static_cast<size_t>(m) + 1], r = pts[static_cast<size_t>(m) + 2];
            const double norm = 2.0 / (r - l);
            for (int k = 0; k < kBins; ++k) {
                const double f = kSr / 2.0 * k / (kBins - 1);
                const double v = std::max(0.0, std::min((f - l) / (c - l), (r - f) / (r - c))) * norm;
                if (v > 0.0) {
                    b.w[static_cast<size_t>(m) * kBins + static_cast<size_t>(k)] = static_cast<float>(v);
                    b.lo[static_cast<size_t>(m)] = std::min(b.lo[static_cast<size_t>(m)], k);
                    b.hi[static_cast<size_t>(m)] = std::max(b.hi[static_cast<size_t>(m)], k + 1);
                }
            }
        }
        return b;
    }();
    const std::vector<float>& fb = bank.w;
    const std::vector<int>& fbLo = bank.lo;
    const std::vector<int>& fbHi = bank.hi;
    // reflexão de n_fft/2 nas bordas (center=True)
    const int n = static_cast<int>(x16.size()), pad = kN / 2;
    auto at = [&](int i) -> float {
        if (n == 1) return x16[0];
        while (i < 0 || i >= n) { if (i < 0) i = -i; if (i >= n) i = 2 * (n - 1) - i; }
        return x16[static_cast<size_t>(i)];
    };
    const int padded = n + 2 * pad, T = 1 + (padded - kN) / kHop;
    std::vector<float> out(static_cast<size_t>(kMels) * static_cast<size_t>(T));
    std::vector<double> win(kN), re(kN), im(kN), mag(kBins);
    for (int i = 0; i < kN; ++i) win[static_cast<size_t>(i)] = 0.5 - 0.5 * std::cos(2.0 * kPi * i / kN);   // Hann periódica
    // FFT radix-2 iterativa (1024 pontos)
    std::vector<double> cs(kN / 2), sn(kN / 2);
    for (int i = 0; i < kN / 2; ++i) { cs[static_cast<size_t>(i)] = std::cos(2 * kPi * i / kN); sn[static_cast<size_t>(i)] = -std::sin(2 * kPi * i / kN); }
    for (int t = 0; t < T; ++t) {
        for (int i = 0; i < kN; ++i) { re[static_cast<size_t>(i)] = at(t * kHop + i - pad) * win[static_cast<size_t>(i)]; im[static_cast<size_t>(i)] = 0.0; }
        for (int i = 1, j = 0; i < kN; ++i) {
            int bit = kN >> 1;
            for (; j & bit; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { std::swap(re[static_cast<size_t>(i)], re[static_cast<size_t>(j)]); std::swap(im[static_cast<size_t>(i)], im[static_cast<size_t>(j)]); }
        }
        for (int len = 2; len <= kN; len <<= 1) {
            const int step = kN / len;
            for (int i = 0; i < kN; i += len) {
                for (int k = 0; k < len / 2; ++k) {
                    const double wr = cs[static_cast<size_t>(k * step)], wi = sn[static_cast<size_t>(k * step)];
                    const size_t a = static_cast<size_t>(i + k), b = static_cast<size_t>(i + k + len / 2);
                    const double xr = re[b] * wr - im[b] * wi, xi = re[b] * wi + im[b] * wr;
                    re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi;
                }
            }
        }
        for (int k = 0; k < kBins; ++k) mag[static_cast<size_t>(k)] = std::sqrt(re[static_cast<size_t>(k)] * re[static_cast<size_t>(k)] + im[static_cast<size_t>(k)] * im[static_cast<size_t>(k)]);
        for (int m = 0; m < kMels; ++m) {
            double acc = 0.0;
            for (int k = fbLo[static_cast<size_t>(m)]; k < fbHi[static_cast<size_t>(m)]; ++k)
                acc += fb[static_cast<size_t>(m) * kBins + static_cast<size_t>(k)] * mag[static_cast<size_t>(k)];
            out[static_cast<size_t>(m) * static_cast<size_t>(T) + static_cast<size_t>(t)] = static_cast<float>(std::log(std::max(acc, 1e-5)));
        }
    }
    if (frames) *frames = T;
    return out;
}

// V7.5 (S25): saliência não finita (NaN/Inf do FP16) conta como 0 — a saída é sempre finita, e um quadro só de NaN
// vira silêncio (confiança 0), nunca uma nota.
static inline float finiteSal(float v) { return std::isfinite(v) ? v : 0.0f; }

void rmvpeDecode(const float* sal, int frames, float* hz, float* conf) {
    for (int t = 0; t < frames; ++t) {
        const float* s = sal + static_cast<size_t>(t) * 360;
        int c = 0;
        for (int k = 1; k < 360; ++k) if (finiteSal(s[k]) > finiteSal(s[c])) c = k;
        const int lo = std::max(0, c - 4), hi = std::min(360, c + 5);
        double ws = 0.0, acc = 0.0;
        for (int k = lo; k < hi; ++k) {
            const float v = finiteSal(s[k]);
            ws += v;
            acc += v * (20.0 * k + 1997.3794084376191);
        }
        const double cents = ws > 1e-9 ? acc / ws : 20.0 * c + 1997.3794084376191;
        const float f = static_cast<float>(10.0 * std::pow(2.0, cents / 1200.0));
        hz[t] = std::isfinite(f) ? f : 0.0f;
        conf[t] = std::clamp(finiteSal(s[c]), 0.0f, 1.0f);
    }
}

std::vector<uint8_t> leakGate(const std::vector<float>& stem, const std::vector<float>& mix, int sampleRate,
                              const std::vector<float>& startEnd, float ratio, float winSec) {
    // Energia em blocos de 10 ms (somas prefixadas): memória ~ duração/10 ms, não por amostra
    const int block = std::max(1, sampleRate / 100);
    const size_t n = std::min(stem.size(), mix.size());
    const size_t nb = n / static_cast<size_t>(block) + 1;
    std::vector<double> es(nb + 1, 0.0), em(nb + 1, 0.0);
    for (size_t b = 0; b < nb; ++b) {
        double a = 0.0, c = 0.0;
        for (size_t i = b * static_cast<size_t>(block); i < std::min(n, (b + 1) * static_cast<size_t>(block)); ++i) {
            a += static_cast<double>(stem[i]) * stem[i];
            c += static_cast<double>(mix[i]) * mix[i];
        }
        es[b + 1] = es[b] + a;
        em[b + 1] = em[b] + c;
    }
    std::vector<uint8_t> keep(startEnd.size() / 2, 1);
    for (size_t k = 0; k + 1 < startEnd.size(); k += 2) {
        const double s0 = std::max(0.0f, startEnd[k]);
        const double s1 = std::max(s0 + 0.01, std::min(static_cast<double>(startEnd[k + 1]), s0 + winSec));
        const size_t a = std::min(nb, static_cast<size_t>(s0 * 100.0));
        const size_t b = std::min(nb, std::max(a + 1, static_cast<size_t>(s1 * 100.0)));
        const double rs = std::sqrt(es[b] - es[a] + 1e-12), rm = std::sqrt(em[b] - em[a] + 1e-12);
        if (rs < ratio * rm) keep[k / 2] = 0;
    }
    return keep;
}

namespace {
// torchaudio.functional.melscale_fbanks(n_freqs=1025, f_min=0, f_max=8000, n_mels=512, sr=16000, norm=None, mel_scale="htk")
std::vector<float> muMelFilterbank() {
    constexpr int kFreqs = 1025, kMels = kMuMelBins;
    auto hz2mel = [](double f) { return 2595.0 * std::log10(1.0 + f / 700.0); };
    auto mel2hz = [](double m) { return 700.0 * (std::pow(10.0, m / 2595.0) - 1.0); };
    std::vector<double> fpts(kMels + 2);
    const double mMax = hz2mel(8000.0);
    for (int i = 0; i < kMels + 2; ++i) fpts[static_cast<size_t>(i)] = mel2hz(mMax * i / (kMels + 1));
    std::vector<float> fb(static_cast<size_t>(kFreqs) * kMels, 0.f);
    for (int k = 0; k < kFreqs; ++k) {
        const double f = 8000.0 * k / (kFreqs - 1);
        for (int m = 0; m < kMels; ++m) {
            const double down = (f - fpts[static_cast<size_t>(m)]) / (fpts[static_cast<size_t>(m) + 1] - fpts[static_cast<size_t>(m)]);
            const double up = (fpts[static_cast<size_t>(m) + 2] - f) / (fpts[static_cast<size_t>(m) + 2] - fpts[static_cast<size_t>(m) + 1]);
            const double w = std::max(0.0, std::min(down, up));
            fb[static_cast<size_t>(k) * kMels + static_cast<size_t>(m)] = static_cast<float>(w);
        }
    }
    return fb;
}
}  // namespace

std::vector<float> transkunFeatures(const std::vector<float>& x, const std::vector<float>& f2m,
                                    const std::vector<float>& win, int* framesOut) {
    constexpr int kW = 4096, kHop = 1024, kBins = kW / 2 + 1, kMel = 229, kWins = 6;
    if (framesOut) *framesOut = 0;
    const int n = static_cast<int>(x.size());
    if (n <= 0 || f2m.size() != static_cast<size_t>(kBins) * kMel || win.size() != static_cast<size_t>(kWins) * kW) return {};
    const int frames = (n + kHop - 1) / kHop + 1;
    const int lPad = kW / 2;
    auto sample = [&](long long i) -> double { const long long k = i - lPad; return (k >= 0 && k < n) ? x[static_cast<size_t>(k)] : 0.0; };
    // média e desvio (ddof = 1) sobre TODOS os quadros (amostras repetidas pela sobreposição contam de novo)
    double sum = 0.0, sq = 0.0;
    for (int f = 0; f < frames; ++f)
        for (int i = 0; i < kW; ++i) { const double v = sample(static_cast<long long>(f) * kHop + i); sum += v; sq += v * v; }
    const double cnt = static_cast<double>(frames) * kW;
    const double mean = sum / cnt;
    const double sd = std::sqrt(std::max(0.0, (sq - cnt * mean * mean) / (cnt - 1.0)));
    const double inv = 1.0 / (sd + 1e-8);
    // faixa não nula de cada filtro mel (a matriz é esparsa)
    std::vector<int> lo(kMel, kBins), hi(kMel, -1);
    for (int b = 0; b < kBins; ++b)
        for (int m = 0; m < kMel; ++m)
            if (f2m[static_cast<size_t>(b) * kMel + m] != 0.0f) { lo[m] = std::min(lo[m], b); hi[m] = std::max(hi[m], b); }
    const Fft fft(kW);
    std::vector<std::complex<float>> buf(kW);
    std::vector<float> frame(kW), power(kBins);
    std::vector<float> out(static_cast<size_t>(frames) * kMel * kWins);
    for (int f = 0; f < frames; ++f) {
        for (int i = 0; i < kW; ++i) frame[i] = static_cast<float>((sample(static_cast<long long>(f) * kHop + i) - mean) * inv);
        for (int w = 0; w < kWins; ++w) {
            const float* wv = &win[static_cast<size_t>(w) * kW];
            for (int i = 0; i < kW; ++i) buf[i] = std::complex<float>(frame[i] * wv[i], 0.0f);
            fft.transform(buf.data(), false);
            for (int b = 0; b < kBins; ++b) power[b] = std::norm(buf[b]) / static_cast<float>(kW);   // rfft norm="ortho", ao quadrado
            for (int m = 0; m < kMel; ++m) {
                double acc = 0.0;
                for (int b = lo[m]; b <= hi[m]; ++b) acc += static_cast<double>(power[b]) * f2m[static_cast<size_t>(b) * kMel + m];
                out[(static_cast<size_t>(f) * kMel + m) * kWins + w] = static_cast<float>(std::log10(acc + 1e-5) / 5.0 + 1.0);
            }
        }
    }
    if (framesOut) *framesOut = frames;
    return out;
}

std::vector<float> muscriptorMel(const std::vector<float>& x, int* framesOut) {
    constexpr int kN = 2048, kHop = 160, kFreqs = kN / 2 + 1;
    if (framesOut) *framesOut = 0;
    const int n = static_cast<int>(x.size());
    if (n < kN / 2 + 1) return {};
    static const std::vector<float> fb = muMelFilterbank();
    const int frames = 1 + n / kHop;
    std::vector<float> win(kN);
    for (int i = 0; i < kN; ++i) win[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / kN));
    // índice com borda espelhada (torch.stft center=True, pad_mode="reflect")
    auto at = [&](int k) {
        if (k < 0) k = -k;
        if (k >= n) k = 2 * (n - 1) - k;
        return x[static_cast<size_t>(std::min(std::max(k, 0), n - 1))];
    };
    const Fft fft(kN);
    std::vector<std::complex<float>> buf(kN);
    std::vector<float> mag(kFreqs), out(static_cast<size_t>(frames) * kMuMelBins);
    for (int t = 0; t < frames; ++t) {
        const int s0 = t * kHop - kN / 2;
        for (int i = 0; i < kN; ++i) buf[static_cast<size_t>(i)] = {at(s0 + i) * win[static_cast<size_t>(i)], 0.f};
        fft.transform(buf.data(), false);
        for (int k = 0; k < kFreqs; ++k) mag[static_cast<size_t>(k)] = std::abs(buf[static_cast<size_t>(k)]);
        float* row = out.data() + static_cast<size_t>(t) * kMuMelBins;
        for (int m = 0; m < kMuMelBins; ++m) row[m] = 0.f;
        for (int k = 0; k < kFreqs; ++k) {
            const float a = mag[static_cast<size_t>(k)];
            if (a == 0.f) continue;
            const float* f = fb.data() + static_cast<size_t>(k) * kMuMelBins;
            for (int m = 0; m < kMuMelBins; ++m) row[m] += a * f[m];
        }
        for (int m = 0; m < kMuMelBins; ++m) row[m] = std::log(row[m] + 1e-6f);
    }
    if (framesOut) *framesOut = frames;
    return out;
}

std::vector<float> adtofSpec(const std::vector<float>& x, int* framesOut) {
    constexpr int kN = 2048, kHop = 441, kBins = kN / 2;
    if (framesOut) *framesOut = 0;
    const int n = static_cast<int>(x.size());
    if (n <= 0) return {};
    static const std::vector<float> fb = adtofFilterbank();
    const int nf = static_cast<int>(fb.size()) / kBins;
    if (nf != kAdtofBins) return {};
    const int frames = 1 + n / kHop;
    std::vector<float> win(kN);
    for (int i = 0; i < kN; ++i) win[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / (kN - 1)));
    // Faixa não nula de cada filtro (economiza ~90% das multiplicações)
    std::vector<int> lo(static_cast<size_t>(nf)), hi(static_cast<size_t>(nf));
    for (int m = 0; m < nf; ++m) {
        const float* row = fb.data() + static_cast<size_t>(m) * kBins;
        int a = 0, b = kBins - 1;
        while (a < kBins && row[a] == 0.f) ++a;
        while (b > a && row[b] == 0.f) --b;
        lo[static_cast<size_t>(m)] = a; hi[static_cast<size_t>(m)] = b;
    }
    const Fft fft(kN);
    std::vector<std::complex<float>> buf(kN);
    std::vector<float> mag(kBins), out(static_cast<size_t>(frames) * nf);
    for (int t = 0; t < frames; ++t) {
        const int s0 = t * kHop - kN / 2;
        for (int i = 0; i < kN; ++i) {
            const int k = s0 + i;
            buf[static_cast<size_t>(i)] = {(k >= 0 && k < n) ? x[static_cast<size_t>(k)] * win[static_cast<size_t>(i)] : 0.f, 0.f};
        }
        fft.transform(buf.data(), false);
        for (int k = 0; k < kBins; ++k) mag[static_cast<size_t>(k)] = std::abs(buf[static_cast<size_t>(k)]);
        for (int m = 0; m < nf; ++m) {
            const float* row = fb.data() + static_cast<size_t>(m) * kBins;
            double acc = 0.0;
            for (int k = lo[static_cast<size_t>(m)]; k <= hi[static_cast<size_t>(m)]; ++k) acc += static_cast<double>(mag[static_cast<size_t>(k)]) * row[k];
            out[static_cast<size_t>(t) * nf + static_cast<size_t>(m)] = static_cast<float>(std::log10(1.0 + acc));
        }
    }
    if (framesOut) *framesOut = frames;
    return out;
}

std::vector<DrumHit> adtofPeaks(const std::vector<float>& act, int frames, float sensitivity, float refractorySec,
                                int maxPolyphony) {
    static constexpr int kKeys[kAdtofClasses] = {36, 38, 47, 42, 49};
    // Bumbo e chimbal calibrados nos gabaritos reais (Kiss + Spring Yard Zone): 0,22 → 0,11 subiu os dois
    static constexpr float kThr[kAdtofClasses] = {0.11f, 0.24f, 0.32f, 0.11f, 0.30f};
    constexpr double kFps = 100.0;
    constexpr int kPreAvg = 10, kPostAvg = 1, kPreMax = 2, kPostMax = 1;
    std::vector<DrumHit> hits;
    if (frames <= 0 || act.size() < static_cast<size_t>(frames) * kAdtofClasses) return hits;
    const float sens = std::max(0.25f, sensitivity);
    std::vector<double> a(static_cast<size_t>(frames)), cs(static_cast<size_t>(frames) + 1, 0.0), det(static_cast<size_t>(frames));
    for (int c = 0; c < kAdtofClasses; ++c) {
        for (int t = 0; t < frames; ++t) {
            a[static_cast<size_t>(t)] = act[static_cast<size_t>(t) * kAdtofClasses + static_cast<size_t>(c)];
            cs[static_cast<size_t>(t) + 1] = cs[static_cast<size_t>(t)] + a[static_cast<size_t>(t)];
        }
        const double thr = kThr[c] / sens;
        for (int t = 0; t < frames; ++t) {
            const int l = std::max(0, t - kPreAvg), h = std::min(frames, t + kPostAvg + 1);
            const double avg = (cs[static_cast<size_t>(h)] - cs[static_cast<size_t>(l)]) / (kPreAvg + kPostAvg + 1);
            det[static_cast<size_t>(t)] = a[static_cast<size_t>(t)] >= avg + thr ? a[static_cast<size_t>(t)] : 0.0;
        }
        double last = -1e9;
        for (int t = 0; t < frames; ++t) {
            const double v = det[static_cast<size_t>(t)];
            if (v <= 0.0) continue;
            bool peak = true;
            for (int k = std::max(0, t - kPreMax); k <= std::min(frames - 1, t + kPostMax) && peak; ++k) peak = det[static_cast<size_t>(k)] <= v;
            if (!peak) continue;
            const double sec = t / kFps;
            if (sec - last <= refractorySec) continue;
            last = sec;
            hits.push_back({static_cast<float>(sec), kKeys[c], static_cast<float>(std::min(1.0, v))});
        }
    }
    std::sort(hits.begin(), hits.end(), [](const DrumHit& p, const DrumHit& q) { return p.timeSec < q.timeSec; });
    if (maxPolyphony <= 0) return hits;
    std::vector<DrumHit> out;
    out.reserve(hits.size());
    for (size_t i = 0; i < hits.size();) {
        size_t j = i;
        while (j < hits.size() && hits[j].timeSec - hits[i].timeSec <= 0.03f) ++j;
        std::vector<DrumHit> g(hits.begin() + static_cast<std::ptrdiff_t>(i), hits.begin() + static_cast<std::ptrdiff_t>(j));
        if (static_cast<int>(g.size()) > maxPolyphony) {
            std::sort(g.begin(), g.end(), [](const DrumHit& p, const DrumHit& q) { return p.velocity > q.velocity; });
            g.resize(static_cast<size_t>(maxPolyphony));
            std::sort(g.begin(), g.end(), [](const DrumHit& p, const DrumHit& q) { return p.timeSec < q.timeSec; });
        }
        out.insert(out.end(), g.begin(), g.end());
        i = j;
    }
    return out;
}

std::vector<int> drumVelocities(const std::vector<float>& mono, const std::vector<float>& timesSec,
                                const std::vector<int>& keys, int sampleRate) {
    const size_t n = std::min(timesSec.size(), keys.size());
    std::vector<int> out(n, 100);
    if (n == 0 || mono.empty() || sampleRate <= 0) return out;
    const int sub = std::max(1, sampleRate / 200);  // 5 ms
    std::vector<double> db(n);
    for (size_t i = 0; i < n; ++i) {
        const long long a = std::max(0LL, static_cast<long long>(std::llround((timesSec[i] - 0.010) * sampleRate)));
        const long long b = std::min(static_cast<long long>(mono.size()),
                                     static_cast<long long>(std::llround((timesSec[i] + 0.040) * sampleRate)));
        double peak = 0.0;
        for (long long s = a; s + sub <= b; s += sub / 2) {
            double e = 0.0;
            for (int k = 0; k < sub; ++k) e += static_cast<double>(mono[static_cast<size_t>(s + k)]) * mono[static_cast<size_t>(s + k)];
            peak = std::max(peak, std::sqrt(e / sub));
        }
        db[i] = 20.0 * std::log10(peak + 1e-9);
    }
    std::vector<int> uniq(keys.begin(), keys.begin() + static_cast<std::ptrdiff_t>(n));
    std::sort(uniq.begin(), uniq.end());
    uniq.erase(std::unique(uniq.begin(), uniq.end()), uniq.end());
    for (int key : uniq) {
        std::vector<double> v;
        for (size_t i = 0; i < n; ++i) if (keys[i] == key) v.push_back(db[i]);
        std::sort(v.begin(), v.end());
        const double ref = v[static_cast<size_t>(std::floor(0.95 * static_cast<double>(v.size() - 1)))];
        constexpr double kRange = 30.0;
        for (size_t i = 0; i < n; ++i) {
            if (keys[i] != key) continue;
            const double x = std::clamp((db[i] - (ref - kRange)) / kRange, 0.0, 1.0);
            out[i] = 45 + static_cast<int>(std::lround(82.0 * x));
        }
    }
    return out;
}

std::vector<double> beatThisPeaks(const std::vector<float>& logits, double fps) {
    std::vector<double> out;
    const int n = static_cast<int>(logits.size());
    int last = -10;
    for (int t = 0; t < n; ++t) {
        const float v = logits[static_cast<size_t>(t)];
        if (v <= 0.f) continue;
        bool isMax = true;
        for (int d = -3; d <= 3 && isMax; ++d) {
            const int u = t + d;
            if (u >= 0 && u < n && logits[static_cast<size_t>(u)] > v) isMax = false;
        }
        if (!isMax || t - last <= 1) continue;
        out.push_back(t / fps);
        last = t;
    }
    return out;
}

// ============================================================================================
// Cifras
// ============================================================================================
std::vector<ChordBeat> chordsPerBeat(const std::vector<float>& note, int nFrames, const std::vector<double>& beatSec,
                                     float changePenalty, float bassWeight) {
    const size_t nb = beatSec.size();
    std::vector<ChordBeat> out(nb);
    if (nb < 2 || nFrames <= 0) return out;
    std::vector<std::array<double, 12>> chroma(nb), scores(nb);
    std::vector<double> energy(nb, 0.0);
    std::vector<int> count(nb, 0);
    std::vector<std::array<double, kKeys>> act(nb);
    for (auto& a : act) a.fill(0.0);
    const double lastLen = beatSec[nb - 1] - beatSec[nb - 2];
    size_t b = 0;
    for (int t = 0; t < nFrames; ++t) {
        const double ts = basicPitchFrameTime(t);
        while (b + 1 < nb && ts >= beatSec[b + 1]) ++b;
        if (ts < beatSec[0]) continue;
        if (b == nb - 1 && ts >= beatSec[b] + lastLen) break;
        const float* row = &note[static_cast<size_t>(t) * kKeys];
        for (int k = 0; k < kKeys; ++k) act[b][static_cast<size_t>(k)] += row[k];
        ++count[b];
    }
    for (size_t i = 0; i < nb; ++i) {
        std::array<double, 12> ch{}, bass{};
        double e = 0.0;
        for (int k = 0; k < kKeys; ++k) {
            const double a = count[i] > 0 ? act[i][static_cast<size_t>(k)] / count[i] : 0.0;
            e += a;
            ch[static_cast<size_t>((k + kMidiOffset) % 12)] += a * std::exp(-k / 30.0);
            if (k + kMidiOffset <= 52) bass[static_cast<size_t>((k + kMidiOffset) % 12)] += a;
        }
        energy[i] = count[i] >= 3 ? e : 0.0;
        const double cs = std::accumulate(ch.begin(), ch.end(), 0.0) + 1e-9;
        const double bs = std::accumulate(bass.begin(), bass.end(), 0.0) + 1e-9;
        for (int r = 0; r < 12; ++r) {
            ch[static_cast<size_t>(r)] /= cs;
            bass[static_cast<size_t>(r)] /= bs;
        }
        chroma[i] = ch;
        for (int r = 0; r < 12; ++r) {
            const double third = std::max(ch[static_cast<size_t>((r + 4) % 12)], ch[static_cast<size_t>((r + 3) % 12)]);
            scores[i][static_cast<size_t>(r)] = ch[static_cast<size_t>(r)] + 0.7 * ch[static_cast<size_t>((r + 7) % 12)] +
                                                0.3 * third + bassWeight * bass[static_cast<size_t>(r)];
        }
    }
    // Viterbi (troca de acorde penalizada)
    std::vector<std::array<int, 12>> back(nb);
    std::array<double, 12> prev{};
    for (int r = 0; r < 12; ++r) prev[static_cast<size_t>(r)] = std::log(scores[0][static_cast<size_t>(r)] + 1e-6);
    for (size_t i = 1; i < nb; ++i) {
        std::array<double, 12> cur{};
        for (int r = 0; r < 12; ++r) {
            double best = -1e300;
            int arg = 0;
            for (int q = 0; q < 12; ++q) {
                const double v = prev[static_cast<size_t>(q)] - (q == r ? 0.0 : changePenalty);
                if (v > best) {
                    best = v;
                    arg = q;
                }
            }
            cur[static_cast<size_t>(r)] = best + std::log(scores[i][static_cast<size_t>(r)] + 1e-6);
            back[i][static_cast<size_t>(r)] = arg;
        }
        prev = cur;
    }
    int r = static_cast<int>(std::max_element(prev.begin(), prev.end()) - prev.begin());
    for (size_t i = nb; i-- > 0;) {
        out[i].root = r;
        if (i > 0) r = back[i][static_cast<size_t>(r)];
    }
    // Silêncio → N.C.
    std::vector<double> sortedE(energy);
    std::sort(sortedE.begin(), sortedE.end());
    const double median = sortedE[sortedE.size() / 2];
    for (size_t i = 0; i < nb; ++i)
        if (energy[i] < 0.15 * median || energy[i] <= 1e-6) out[i].root = -1;
    // Qualidade por trecho com a mesma raiz
    size_t i = 0;
    while (i < nb) {
        size_t j = i + 1;
        while (j < nb && out[j].root == out[i].root) ++j;
        if (out[i].root >= 0) {
            std::array<double, 12> sum{};
            for (size_t k = i; k < j; ++k)
                for (int c = 0; c < 12; ++c) sum[static_cast<size_t>(c)] += chroma[k][static_cast<size_t>(c)];
            const int root = out[i].root;
            const double maj = sum[static_cast<size_t>((root + 4) % 12)];
            const double mnr = sum[static_cast<size_t>((root + 3) % 12)];
            const double body = std::max(sum[static_cast<size_t>(root)], sum[static_cast<size_t>((root + 7) % 12)]);
            const int q = std::max(maj, mnr) < 0.25 * body ? 0 : (maj >= mnr ? 1 : 2);
            for (size_t k = i; k < j; ++k) out[k].quality = q;
        }
        i = j;
    }
    return out;
}

// ============================================================================================
// Bateria
// ============================================================================================
namespace {
float medianOf(float* v, int n) {
    std::nth_element(v, v + n / 2, v + n);
    return v[n / 2];
}

struct BandOdf {
    std::vector<float> odf;
    float p95 = 1.f;
};

BandOdf bandFlux(const std::vector<float>& mag, int frames, int bins, int b0, int b1) {
    BandOdf r;
    r.odf.assign(static_cast<size_t>(frames), 0.f);
    std::vector<float> prev(static_cast<size_t>(b1 - b0), 0.f), prev2(static_cast<size_t>(b1 - b0), 0.f);
    for (int t = 0; t < frames; ++t) {
        double flux = 0.0;
        for (int k = b0; k < b1; ++k) {
            const float v = std::log1p(100.f * mag[static_cast<size_t>(t) * bins + k]);
            const float ref = std::max(prev[static_cast<size_t>(k - b0)], prev2[static_cast<size_t>(k - b0)]);
            flux += std::max(0.f, v - ref);
            prev2[static_cast<size_t>(k - b0)] = prev[static_cast<size_t>(k - b0)];
            prev[static_cast<size_t>(k - b0)] = v;
        }
        r.odf[static_cast<size_t>(t)] = static_cast<float>(flux / std::max(1, b1 - b0));
    }
    std::vector<float> s(r.odf);
    if (!s.empty()) {
        const size_t idx = static_cast<size_t>(0.95 * (s.size() - 1));
        std::nth_element(s.begin(), s.begin() + static_cast<long>(idx), s.end());
        r.p95 = std::max(1e-6f, s[idx]);
    }
    return r;
}

std::vector<std::pair<int, float>> pickPeaks(const std::vector<float>& odf, float p95, float sensitivity, int minGap,
                                             float relThreshold) {
    std::vector<std::pair<int, float>> peaks;
    const int n = static_cast<int>(odf.size());
    const int w = 22;  // ±0,25 s de contexto para o limiar adaptativo
    std::vector<double> prefix(static_cast<size_t>(n) + 1, 0.0);
    for (int i = 0; i < n; ++i) prefix[static_cast<size_t>(i) + 1] = prefix[static_cast<size_t>(i)] + odf[static_cast<size_t>(i)];
    int last = -1000000;
    for (int t = 2; t < n - 2; ++t) {
        const float v = odf[static_cast<size_t>(t)];
        bool isMax = true;
        for (int d = -3; d <= 3 && isMax; ++d) {
            if (d == 0 || t + d < 0 || t + d >= n) continue;
            if (odf[static_cast<size_t>(t + d)] > v) isMax = false;
        }
        if (!isMax) continue;
        const int a = std::max(0, t - w), b = std::min(n, t + w + 1);
        const double localMean = (prefix[static_cast<size_t>(b)] - prefix[static_cast<size_t>(a)]) / (b - a);
        const double thr = (1.4 * localMean + relThreshold * p95) / sensitivity;
        if (v < thr) continue;
        if (t - last < minGap) {
            if (!peaks.empty() && v > peaks.back().second) {
                peaks.back() = {t, v};
                last = t;
            }
            continue;
        }
        peaks.push_back({t, v});
        last = t;
    }
    return peaks;
}
}  // namespace

std::vector<DrumHit> detectDrums(const std::vector<float>& x, const DrumParams& params) {
    constexpr int kN = 1024;
    constexpr int kH = 256;
    constexpr int kB = kN / 2 + 1;
    std::vector<DrumHit> hits;
    if (x.size() < static_cast<size_t>(kN) * 4) return hits;
    const int frames = static_cast<int>((x.size() - kN) / kH) + 1;
    const Fft fft(kN);
    const std::vector<float> win = hann(kN);
    std::vector<float> mag(static_cast<size_t>(frames) * kB);
    std::vector<std::complex<float>> buf(kN);
    for (int t = 0; t < frames; ++t) {
        const float* src = &x[static_cast<size_t>(t) * kH];
        for (int i = 0; i < kN; ++i) buf[static_cast<size_t>(i)] = {src[i] * win[static_cast<size_t>(i)], 0.f};
        fft.transform(buf.data(), false);
        for (int k = 0; k < kB; ++k) mag[static_cast<size_t>(t) * kB + k] = std::abs(buf[static_cast<size_t>(k)]) / 32.f;
    }
    // HPSS por mediana: máscara percussiva suave P²/(P²+H²)
    {
        const int lh = params.isolatedStem ? 9 : 17;
        const int lp = 17;
        std::vector<float> perc(mag.size());
        std::vector<float> tmp(static_cast<size_t>(std::max(lh, lp)));
        for (int t = 0; t < frames; ++t) {
            for (int k = 0; k < kB; ++k) {
                int c = 0;
                for (int d = -lh / 2; d <= lh / 2; ++d) {
                    const int tt = std::min(frames - 1, std::max(0, t + d));
                    tmp[static_cast<size_t>(c++)] = mag[static_cast<size_t>(tt) * kB + k];
                }
                const float h = medianOf(tmp.data(), c);
                c = 0;
                for (int d = -lp / 2; d <= lp / 2; ++d) {
                    const int kk = std::min(kB - 1, std::max(0, k + d));
                    tmp[static_cast<size_t>(c++)] = mag[static_cast<size_t>(t) * kB + kk];
                }
                const float p = medianOf(tmp.data(), c);
                const float m = mag[static_cast<size_t>(t) * kB + k];
                const float mask = (p * p) / (p * p + h * h + 1e-12f);
                perc[static_cast<size_t>(t) * kB + k] = m * (params.isolatedStem ? std::sqrt(mask) : mask);
            }
        }
        mag.swap(perc);
    }
    auto bin = [](double hz) { return static_cast<int>(std::lround(hz * kN / 22050.0)); };
    const BandOdf kick = bandFlux(mag, frames, kB, bin(35), bin(130));
    const BandOdf snareBody = bandFlux(mag, frames, kB, bin(170), bin(1000));
    const BandOdf snareNoise = bandFlux(mag, frames, kB, bin(1800), bin(5000));
    const BandOdf hat = bandFlux(mag, frames, kB, bin(6000), bin(10000));
    const float sens = std::max(0.3f, params.sensitivity) * (params.isolatedStem ? 1.25f : 1.0f);
    const double frameSec = static_cast<double>(kH) / 22050.0;
    // O pico do fluxo aparece quando o ataque chega ao centro da janela (kN/2) + ~1 quadro (referência = max dos
    // 2 quadros anteriores); calibrado na bancada com ataques sintéticos de posição exata.
    const double latency = (kN / 2.0) / 22050.0 + frameSec;

    // Bumbo × caixa: um único detector de ataques graves/médios e classificação conjunta por banda — o vazamento
    // do tom da caixa no grave e da varredura do bumbo no corpo da caixa não vira golpe duplicado.
    std::vector<float> lowMid(static_cast<size_t>(frames));
    for (int t = 0; t < frames; ++t) {
        const size_t i = static_cast<size_t>(t);
        lowMid[i] = kick.odf[i] / kick.p95 + 0.5f * snareBody.odf[i] / snareBody.p95 + snareNoise.odf[i] / snareNoise.p95;
    }
    float lowMidP95;
    {
        std::vector<float> s(lowMid);
        const size_t idx = static_cast<size_t>(0.95 * static_cast<double>(s.size() - 1));
        std::nth_element(s.begin(), s.begin() + static_cast<long>(idx), s.end());
        lowMidP95 = std::max(1e-6f, s[idx]);
    }
    auto bandAt = [frames](const BandOdf& b, int t) {
        float m = 0.f;
        for (int d = -2; d <= 2; ++d) {
            const int tt = t + d;
            if (tt >= 0 && tt < frames) m = std::max(m, b.odf[static_cast<size_t>(tt)]);
        }
        return m / b.p95;
    };
    float lastKick = -1.f, lastSnare = -1.f;
    for (const auto& pk : pickPeaks(lowMid, lowMidP95, sens, 5, 0.30f)) {
        const float lowN = bandAt(kick, pk.first);
        const float bodyN = bandAt(snareBody, pk.first);
        const float noiseN = bandAt(snareNoise, pk.first);
        const float t = static_cast<float>(pk.first * frameSec + latency);
        const bool isSnare = noiseN >= 0.45f / sens && bodyN >= 0.2f / sens && noiseN >= 0.55f * lowN;
        const bool isKick = lowN >= 0.45f / sens && (lowN >= 1.3f * noiseN || (!isSnare && lowN >= 0.8f * noiseN));
        // Período refratário: a cauda do bumbo (varredura grave) não dispara um segundo golpe
        if (isKick && (lastKick < 0.f || t - lastKick > 0.11f)) {
            // O grave sobe mais devagar: o pico do fluxo chega ~18 ms depois do ataque (stem real do Demucs)
            hits.push_back({t - 0.018f, KICK, std::min(1.f, lowN * 0.8f)});
            lastKick = t;
        }
        if (isSnare && (lastSnare < 0.f || t - lastSnare > 0.08f)) {
            hits.push_back({t - 0.006f, SNARE, std::min(1.f, std::sqrt(noiseN * std::max(bodyN, 0.f)) * 0.8f)});
            lastSnare = t;
        }
    }

    // Chimbal × prato: prato = ataque forte com cauda longa (> 300 ms) na banda aguda
    std::vector<float> hatEnergy(static_cast<size_t>(frames), 0.f);
    for (int t = 0; t < frames; ++t) {
        double e = 0.0;
        for (int k = bin(6000); k < bin(10000); ++k) e += mag[static_cast<size_t>(t) * kB + k];
        hatEnergy[static_cast<size_t>(t)] = static_cast<float>(e);
    }
    for (const auto& pk : pickPeaks(hat.odf, hat.p95, sens, 5, 0.30f)) {
        const int t = pk.first;
        const int tail = std::min(frames - 1, t + 30);
        const float peakE = std::max(1e-9f, hatEnergy[static_cast<size_t>(t)]);
        const float tailE = hatEnergy[static_cast<size_t>(tail)];
        const bool crash = pk.second > 1.6f * hat.p95 && tailE > 0.45f * peakE;
        hits.push_back({static_cast<float>(t * frameSec + latency - 0.006), crash ? CRASH : HIHAT,
                        std::min(1.f, pk.second / hat.p95 * 0.7f)});
    }
    std::sort(hits.begin(), hits.end(), [](const DrumHit& a, const DrumHit& b) {
        return a.timeSec != b.timeSec ? a.timeSec < b.timeSec : a.gmKey < b.gmKey;
    });
    return hits;
}

// ============================================================================================
// Alinhamento
// ============================================================================================
namespace {
std::vector<float> onsetEnvelope1k(const std::vector<float>& x) {
    constexpr int kDecim = 22;  // 22050 / 22 ≈ 1002 Hz
    const size_t n = x.size() / kDecim;
    std::vector<float> env(n);
    for (size_t i = 0; i < n; ++i) {
        double s = 0.0;
        for (int j = 0; j < kDecim; ++j) s += std::fabs(x[i * kDecim + static_cast<size_t>(j)]);
        env[i] = static_cast<float>(std::log1p(50.0 * s / kDecim));
    }
    std::vector<float> d(n, 0.f);
    for (size_t i = 1; i < n; ++i) d[i] = std::max(0.f, env[i] - env[i - 1]);
    const double mean = std::accumulate(d.begin(), d.end(), 0.0) / std::max<size_t>(1, n);
    for (auto& v : d) v = static_cast<float>(v - mean);
    return d;
}
}  // namespace

double alignOffsetSec(const std::vector<float>& a22k, const std::vector<float>& b22k, double maxLagSec, double* confidence) {
    if (confidence != nullptr) *confidence = 0.0;
    const std::vector<float> a = onsetEnvelope1k(a22k);
    const std::vector<float> b = onsetEnvelope1k(b22k);
    if (a.size() < 64 || b.size() < 64) return 0.0;
    const double rate = 22050.0 / 22.0;
    const int n = nextPow2(static_cast<int>(a.size() + b.size()));
    const Fft fft(n);
    std::vector<std::complex<float>> fa(static_cast<size_t>(n)), fb(static_cast<size_t>(n));
    for (size_t i = 0; i < a.size(); ++i) fa[i] = {a[i], 0.f};
    for (size_t i = 0; i < b.size(); ++i) fb[i] = {b[i], 0.f};
    fft.transform(fa.data(), false);
    fft.transform(fb.data(), false);
    for (int i = 0; i < n; ++i) fa[static_cast<size_t>(i)] = std::conj(fa[static_cast<size_t>(i)]) * fb[static_cast<size_t>(i)];
    fft.transform(fa.data(), true);
    const int maxLag = static_cast<int>(maxLagSec * rate);
    double best = -1e300, second = -1e300;
    int bestLag = 0;
    for (int lag = -maxLag; lag <= maxLag; ++lag) {
        const int idx = lag >= 0 ? lag : n + lag;
        if (idx < 0 || idx >= n) continue;
        const double v = fa[static_cast<size_t>(idx)].real();
        if (v > best) {
            if (std::abs(lag - bestLag) > 30) second = best;
            best = v;
            bestLag = lag;
        } else if (v > second && std::abs(lag - bestLag) > 30) {
            second = v;
        }
    }
    double ea = 0.0, eb = 0.0;
    for (float v : a) ea += static_cast<double>(v) * v;
    for (float v : b) eb += static_cast<double>(v) * v;
    if (confidence != nullptr) {
        const double norm = best / (n * std::sqrt(std::max(1e-12, ea * eb)));
        *confidence = std::max(0.0, std::min(1.0, norm));
    }
    return bestLag / rate;
}

// ============================================================================================
// Demucs
// ============================================================================================
namespace demucs {
namespace {
const std::vector<float>& window4096() {
    static const std::vector<float> w = hann(kNfft);
    return w;
}
const Fft& fft4096() {
    static const Fft f(kNfft);
    return f;
}
}  // namespace

void spec(const float* left, const float* right, int length, float* outCac) {
    // standalone_spec: reflete pad=1536 à esquerda e pad + le*hl - len à direita; torch.stft center reflete n_fft/2
    const int le = (length + kHop - 1) / kHop;
    const int pad = kHop / 2 * 3;
    const int padRight = pad + le * kHop - length;
    const int lenPadded = length + pad + padRight;
    const int total = lenPadded + kNfft;  // + center (2048 de cada lado)
    std::vector<float> l(static_cast<size_t>(total)), r(static_cast<size_t>(total));
    for (int i = 0; i < total; ++i) {
        const int inPadded = reflectIndex(i - kNfft / 2, lenPadded);
        const int src = reflectIndex(inPadded - pad, length);
        l[static_cast<size_t>(i)] = left[src];
        r[static_cast<size_t>(i)] = right[src];
    }
    const std::vector<float>& w = window4096();
    const Fft& fft = fft4096();
    std::vector<std::complex<float>> buf(kNfft);
    const float norm = 1.0f / std::sqrt(static_cast<float>(kNfft));
    const size_t plane = static_cast<size_t>(kBins) * kFrames;
    for (int fr = 0; fr < le && fr < kFrames; ++fr) {
        const int start = (fr + 2) * kHop;  // descarta os 2 primeiros quadros
        for (int i = 0; i < kNfft; ++i)
            buf[static_cast<size_t>(i)] = {l[static_cast<size_t>(start + i)] * w[static_cast<size_t>(i)],
                                           r[static_cast<size_t>(start + i)] * w[static_cast<size_t>(i)]};
        fft.transform(buf.data(), false);
        for (int k = 0; k < kBins; ++k) {
            const std::complex<float> a = buf[static_cast<size_t>(k)];
            const std::complex<float> b = std::conj(buf[static_cast<size_t>((kNfft - k) % kNfft)]);
            const std::complex<float> xl = 0.5f * (a + b) * norm;
            const std::complex<float> xr = std::complex<float>(0.f, -0.5f) * (a - b) * norm;
            const size_t idx = static_cast<size_t>(k) * kFrames + static_cast<size_t>(fr);
            outCac[0 * plane + idx] = xl.real();
            outCac[1 * plane + idx] = xl.imag();
            outCac[2 * plane + idx] = xr.real();
            outCac[3 * plane + idx] = xr.imag();
        }
    }
}

namespace {
/** standalone_ispec para dois canais de uma vez (sinais reais → um IFFT complexo por quadro). */
void ispec2(const float* reL, const float* imL, const float* reR, const float* imR, int length, float* outL, float* outR) {
    constexpr int kFramesPadded = kFrames + 4;  // F.pad(z, (2, 2))
    const int pad = kHop / 2 * 3;
    const int le = kHop * ((length + kHop - 1) / kHop) + 2 * pad;
    const int olaLen = kNfft + kHop * (kFramesPadded - 1);
    std::vector<float> olaL(static_cast<size_t>(olaLen), 0.f), olaR(static_cast<size_t>(olaLen), 0.f),
        env(static_cast<size_t>(olaLen), 0.f);
    const std::vector<float>& w = window4096();
    const Fft& fft = fft4096();
    std::vector<std::complex<float>> buf(kNfft);
    const float scale = std::sqrt(static_cast<float>(kNfft)) / kNfft;  // normalized=True e irfft (1/N)
    for (int fp = 0; fp < kFramesPadded; ++fp) {
        const int fr = fp - 2;
        const bool hasData = fr >= 0 && fr < kFrames;
        if (hasData) {
            for (int k = 0; k <= kNfft / 2; ++k) {
                std::complex<float> zl(0.f, 0.f), zr(0.f, 0.f);
                if (k < kBins) {
                    const size_t idx = static_cast<size_t>(k) * kFrames + static_cast<size_t>(fr);
                    zl = {reL[idx], k == 0 ? 0.f : imL[idx]};
                    zr = {reR[idx], k == 0 ? 0.f : imR[idx]};
                }
                buf[static_cast<size_t>(k)] = zl + std::complex<float>(0.f, 1.f) * zr;
                if (k > 0 && k < kNfft / 2)
                    buf[static_cast<size_t>(kNfft - k)] = std::conj(zl) + std::complex<float>(0.f, 1.f) * std::conj(zr);
            }
            fft.transform(buf.data(), true);
        }
        const int off = fp * kHop;
        for (int i = 0; i < kNfft; ++i) {
            const float wi = w[static_cast<size_t>(i)];
            if (hasData) {
                olaL[static_cast<size_t>(off + i)] += buf[static_cast<size_t>(i)].real() * scale * wi;
                olaR[static_cast<size_t>(off + i)] += buf[static_cast<size_t>(i)].imag() * scale * wi;
            }
            env[static_cast<size_t>(off + i)] += wi * wi;
        }
    }
    const int base = kNfft / 2 + pad;  // center=True remove n_fft/2; depois x[pad : pad+length]
    for (int j = 0; j < length; ++j) {
        const size_t idx = static_cast<size_t>(base + j);
        const float e = env[idx] > 1e-11f ? env[idx] : 1.f;
        outL[j] = olaL[idx] / e;
        if (outR != nullptr) outR[j] = olaR[idx] / e;
    }
    (void)le;
}
}  // namespace

void ispec(const float* re, const float* im, int length, float* out) {
    ispec2(re, im, re, im, length, out, nullptr);
}
}  // namespace demucs

DemucsJob::DemucsJob(StereoPcm&& mix44k, int sources, int stride) : mix_(std::move(mix44k)), sources_(sources) {
    const size_t n = mix_.frames();
    // separate.py: ref = wav.mean(0); wav = (wav - ref.mean()) / ref.std()
    double sum = 0.0;
    for (size_t i = 0; i < n; ++i) sum += 0.5 * (mix_.left[i] + mix_.right[i]);
    const double mean = n > 0 ? sum / n : 0.0;
    double var = 0.0;
    for (size_t i = 0; i < n; ++i) {
        const double d = 0.5 * (mix_.left[i] + mix_.right[i]) - mean;
        var += d * d;
    }
    const double sd = n > 1 ? std::sqrt(var / (n - 1)) : 1.0;
    mean_ = static_cast<float>(mean);
    std_ = static_cast<float>(sd > 1e-8 ? sd : 1.0);
    for (size_t i = 0; i < n; ++i) {
        mix_.left[i] = (mix_.left[i] - mean_) / std_;
        mix_.right[i] = (mix_.right[i] - mean_) / std_;
    }
    const int step = stride > 0 && stride <= demucs::kSegment ? stride : demucs::kStride;
    for (int off = 0; off < static_cast<int>(n); off += step) offsets_.push_back(off);
    const int seg = demucs::kSegment;
    weight_.resize(static_cast<size_t>(seg));
    const int halfSeg = seg / 2;
    for (int i = 0; i < halfSeg; ++i) weight_[static_cast<size_t>(i)] = static_cast<float>(i + 1);
    for (int i = halfSeg; i < seg; ++i) weight_[static_cast<size_t>(i)] = static_cast<float>(seg - i);
    const float wmax = *std::max_element(weight_.begin(), weight_.end());
    for (auto& v : weight_) v /= wmax;
    win_.assign(static_cast<size_t>(sources_), std::vector<float>(static_cast<size_t>(seg), 0.f));
    winWeight_.assign(static_cast<size_t>(seg), 0.f);
    final_.assign(static_cast<size_t>(sources_), std::vector<int16_t>(n, 0));
    scratch_.resize(static_cast<size_t>(seg) * 2);
}

DemucsJob::~DemucsJob() { closeStereoSink(); }

bool DemucsJob::setStereoSink(const std::vector<std::string>& paths) {
    closeStereoSink();
    if (static_cast<int>(paths.size()) != sources_ || winStart_ != 0) return false;
    sinkOk_ = true;
    for (const auto& p : paths) {
        std::FILE* f = std::fopen(p.c_str(), "wb");
        if (!f) { closeStereoSink(); return false; }
        sink_.push_back(f);
    }
    const size_t seg = static_cast<size_t>(demucs::kSegment);
    winL_.assign(static_cast<size_t>(sources_), std::vector<float>(seg, 0.f));
    winR_.assign(static_cast<size_t>(sources_), std::vector<float>(seg, 0.f));
    sinkBuf_.assign(seg * 2, 0);
    return true;
}

bool DemucsJob::closeStereoSink() {
    bool ok = sinkOk_;
    for (std::FILE* f : sink_) if (f && std::fclose(f) != 0) ok = false;
    const bool had = !sink_.empty();
    sink_.clear();
    winL_.clear();
    winR_.clear();
    sinkBuf_.clear();
    sinkBuf_.shrink_to_fit();
    return had && ok;
}

void DemucsJob::prepare(int k, float* mixOut, float* specOut, bool swapLR) const {
    const int n = static_cast<int>(mix_.frames());
    const int off = offsets_[static_cast<size_t>(k)];
    const int seg = demucs::kSegment;
    const int chunkLen = std::min(seg, n - off);
    const int delta = seg - chunkLen;
    const int start = off - delta / 2;
    for (int j = 0; j < seg; ++j) {
        const int src = start + j;
        const bool ok = src >= 0 && src < n;
        const float l = ok ? mix_.left[static_cast<size_t>(src)] : 0.f;
        const float r = ok ? mix_.right[static_cast<size_t>(src)] : 0.f;
        mixOut[j] = swapLR ? r : l;
        mixOut[seg + j] = swapLR ? l : r;
    }
    demucs::spec(mixOut, mixOut + seg, seg, specOut);
}

void DemucsJob::flushUntil(int pos) {
    const int seg = demucs::kSegment;
    const int n = static_cast<int>(mix_.frames());
    pos = std::min(pos, n);
    const int count = pos - winStart_;
    if (count <= 0) return;
    if (!sink_.empty()) {
        // v7.2.1: trecho definitivo em estéreo direto para o arquivo (quadros além da janela = silêncio)
        for (int s = 0; s < sources_; ++s) {
            std::vector<float>& wl = winL_[static_cast<size_t>(s)];
            std::vector<float>& wr = winR_[static_cast<size_t>(s)];
            int done = 0;
            while (done < count) {
                const int n = std::min(count - done, seg);
                for (int j = 0; j < n; ++j) {
                    const int i = done + j;
                    float l = 0.f, r = 0.f;
                    if (i < seg) {
                        const float wt = winWeight_[static_cast<size_t>(i)];
                        if (wt > 0.f) {
                            l = (wl[static_cast<size_t>(i)] / wt) * std_ + mean_;
                            r = (wr[static_cast<size_t>(i)] / wt) * std_ + mean_;
                        }
                    }
                    sinkBuf_[static_cast<size_t>(j) * 2] = static_cast<int16_t>(std::lrint(std::max(-1.f, std::min(1.f, l)) * 32767.f));
                    sinkBuf_[static_cast<size_t>(j) * 2 + 1] = static_cast<int16_t>(std::lrint(std::max(-1.f, std::min(1.f, r)) * 32767.f));
                }
                if (std::fwrite(sinkBuf_.data(), sizeof(int16_t), static_cast<size_t>(n) * 2, sink_[static_cast<size_t>(s)]) !=
                    static_cast<size_t>(n) * 2) sinkOk_ = false;
                done += n;
            }
            for (std::vector<float>* w : {&wl, &wr}) {
                if (count < seg) {
                    std::memmove(w->data(), w->data() + count, static_cast<size_t>(seg - count) * sizeof(float));
                    std::fill(w->begin() + (seg - count), w->end(), 0.f);
                } else {
                    std::fill(w->begin(), w->end(), 0.f);
                }
            }
        }
    }
    for (int s = 0; s < sources_; ++s) {
        std::vector<float>& w = win_[static_cast<size_t>(s)];
        std::vector<int16_t>& fin = final_[static_cast<size_t>(s)];
        for (int i = 0; i < count && i < seg; ++i) {
            const float wt = winWeight_[static_cast<size_t>(i)];
            const float v = wt > 0.f ? (w[static_cast<size_t>(i)] / wt) * std_ + mean_ : 0.f;
            const float c = std::max(-1.f, std::min(1.f, v));
            fin[static_cast<size_t>(winStart_ + i)] = static_cast<int16_t>(std::lrint(c * 32767.f));
        }
        if (count < seg) {
            std::memmove(w.data(), w.data() + count, static_cast<size_t>(seg - count) * sizeof(float));
            std::fill(w.begin() + (seg - count), w.end(), 0.f);
        } else {
            std::fill(w.begin(), w.end(), 0.f);
        }
    }
    if (count < seg) {
        std::memmove(winWeight_.data(), winWeight_.data() + count, static_cast<size_t>(seg - count) * sizeof(float));
        std::fill(winWeight_.begin() + (seg - count), winWeight_.end(), 0.f);
    } else {
        std::fill(winWeight_.begin(), winWeight_.end(), 0.f);
    }
    winStart_ = pos;
}

void DemucsJob::consume(int k, const float* specIn, const float* waveIn, bool swapLR, bool finalPass) {
    const int n = static_cast<int>(mix_.frames());
    const int off = offsets_[static_cast<size_t>(k)];
    const int seg = demucs::kSegment;
    flushUntil(off);
    const int chunkLen = std::min(seg, n - off);
    const int trim = (seg - chunkLen) / 2;  // center_trim
    const size_t plane = static_cast<size_t>(demucs::kBins) * demucs::kFrames;
    float* outL = scratch_.data();
    float* outR = scratch_.data() + seg;
    const int rel = off - winStart_;
    for (int s = 0; s < sources_; ++s) {
        const float* base = specIn + static_cast<size_t>(s) * 4 * plane;
        demucs::ispec2(base, base + plane, base + 2 * plane, base + 3 * plane, seg, outL, outR);
        const float* wv0 = waveIn + (static_cast<size_t>(s) * 2 + 0) * static_cast<size_t>(seg);
        const float* wv1 = waveIn + (static_cast<size_t>(s) * 2 + 1) * static_cast<size_t>(seg);
        // entrada invertida: a saída "esquerda" do modelo é a direita da música (ponteiros locais por fonte)
        const float* fL = swapLR ? outR : outL;
        const float* fR = swapLR ? outL : outR;
        const float* xtL = swapLR ? wv1 : wv0;
        const float* xtR = swapLR ? wv0 : wv1;
        std::vector<float>& w = win_[static_cast<size_t>(s)];
        for (int j = 0; j < chunkLen; ++j) {
            const int src = j + trim;
            const float mono = 0.5f * ((fL[src] + xtL[src]) + (fR[src] + xtR[src]));
            const int dst = rel + j;
            if (dst >= 0 && dst < seg) w[static_cast<size_t>(dst)] += weight_[static_cast<size_t>(j)] * mono;
        }
        if (!sink_.empty()) {
            std::vector<float>& wl = winL_[static_cast<size_t>(s)];
            std::vector<float>& wr = winR_[static_cast<size_t>(s)];
            for (int j = 0; j < chunkLen; ++j) {
                const int src = j + trim;
                const int dst = rel + j;
                if (dst < 0 || dst >= seg) continue;
                wl[static_cast<size_t>(dst)] += weight_[static_cast<size_t>(j)] * (fL[src] + xtL[src]);
                wr[static_cast<size_t>(dst)] += weight_[static_cast<size_t>(j)] * (fR[src] + xtR[src]);
            }
        }
    }
    for (int j = 0; j < chunkLen; ++j) {
        const int dst = rel + j;
        if (dst >= 0 && dst < seg) winWeight_[static_cast<size_t>(dst)] += weight_[static_cast<size_t>(j)];
    }
    if (finalPass && k == segmentCount() - 1) flushUntil(n);
}

std::vector<float> DemucsJob::sourceMono44k(int s) const {
    const std::vector<int16_t>& fin = final_[static_cast<size_t>(s)];
    std::vector<float> f(fin.size());
    for (size_t i = 0; i < fin.size(); ++i) f[i] = fin[i] / 32768.f;
    return f;
}

std::vector<float> DemucsJob::sourceMono22k(int s) const {
    const std::vector<float> f = sourceMono44k(s);
    const Resampler rs(demucs::kSampleRate, 22050);
    return rs.process(f.data(), f.size());
}

// ============================================================================================
// v7.2.1 — stems de reprodução (48 kHz estéreo, resíduo em "Outros")
// ============================================================================================
namespace {
int64_t fileBytes(const std::string& path) {
    std::FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return -1;
    std::fseek(f, 0, SEEK_END);
    const long n = std::ftell(f);
    std::fclose(f);
    return n;
}

int16_t f2s16(float v) {
    const float c = std::max(-1.f, std::min(1.f, v));
    return static_cast<int16_t>(std::lrint(c * 32767.f));
}
}  // namespace

int64_t buildPlaybackStems(const std::vector<std::string>& in44, const std::string& vsPath,
                           const std::vector<std::string>& out48, int otherIdx) {
    const int n = static_cast<int>(out48.size());
    if (n < 2 || static_cast<int>(in44.size()) != n || otherIdx < 0 || otherIdx >= n) return -1;
    const int64_t vsBytes = fileBytes(vsPath);
    if (vsBytes < 4) return -1;
    const size_t frames = static_cast<size_t>(vsBytes / 4);
    const Resampler rs(demucs::kSampleRate, 48000);
    // 1) Cada fonte (menos "Outros"): 44,1 → 48 kHz, cortada/completada para os quadros do VS
    std::vector<int16_t> buf;
    for (int k = 0; k < n; ++k) {
        if (k == otherIdx) continue;
        StereoPcm src;
        if (!readPcmS16(in44[static_cast<size_t>(k)], 2, src)) return -1;
        std::vector<float> l = rs.process(src.left.data(), src.left.size());
        src.left.clear(); src.left.shrink_to_fit();
        std::vector<float> r = rs.process(src.right.data(), src.right.size());
        src.right.clear(); src.right.shrink_to_fit();
        std::FILE* out = std::fopen(out48[static_cast<size_t>(k)].c_str(), "wb");
        if (!out) return -1;
        constexpr size_t kChunk = 65536;
        buf.resize(kChunk * 2);
        bool ok = true;
        for (size_t base = 0; base < frames && ok; base += kChunk) {
            const size_t m = std::min(kChunk, frames - base);
            for (size_t j = 0; j < m; ++j) {
                const size_t i = base + j;
                buf[j * 2] = i < l.size() ? f2s16(l[i]) : 0;
                buf[j * 2 + 1] = i < r.size() ? f2s16(r[i]) : 0;
            }
            ok = std::fwrite(buf.data(), sizeof(int16_t), m * 2, out) == m * 2;
        }
        if (std::fclose(out) != 0) ok = false;
        if (!ok) return -1;
    }
    // 2) "Outros" = VS − soma das demais, em blocos (soma de tudo = VS)
    std::FILE* vs = std::fopen(vsPath.c_str(), "rb");
    std::FILE* other = std::fopen(out48[static_cast<size_t>(otherIdx)].c_str(), "wb");
    std::vector<std::FILE*> ins;
    bool ok = vs && other;
    for (int k = 0; k < n && ok; ++k) {
        if (k == otherIdx) continue;
        std::FILE* f = std::fopen(out48[static_cast<size_t>(k)].c_str(), "rb");
        if (!f) ok = false; else ins.push_back(f);
    }
    int64_t clipped = 0;
    constexpr size_t kChunk = 65536;
    std::vector<int16_t> vsBuf(kChunk * 2), sumBuf(kChunk * 2), tmp(kChunk * 2);
    std::vector<int32_t> acc(kChunk * 2);
    for (size_t base = 0; base < frames && ok; base += kChunk) {
        const size_t m = std::min(kChunk, frames - base);
        const size_t samples = m * 2;
        if (std::fread(vsBuf.data(), sizeof(int16_t), samples, vs) != samples) { ok = false; break; }
        std::fill(acc.begin(), acc.begin() + static_cast<long>(samples), 0);
        for (std::FILE* f : ins) {
            if (std::fread(tmp.data(), sizeof(int16_t), samples, f) != samples) { ok = false; break; }
            for (size_t i = 0; i < samples; ++i) acc[i] += tmp[i];
        }
        if (!ok) break;
        for (size_t i = 0; i < samples; ++i) {
            int32_t v = static_cast<int32_t>(vsBuf[i]) - acc[i];
            if (v > 32767) { v = 32767; ++clipped; }
            if (v < -32768) { v = -32768; ++clipped; }
            sumBuf[i] = static_cast<int16_t>(v);
        }
        ok = std::fwrite(sumBuf.data(), sizeof(int16_t), samples, other) == samples;
    }
    for (std::FILE* f : ins) std::fclose(f);
    if (vs) std::fclose(vs);
    if (other && std::fclose(other) != 0) ok = false;
    return ok ? clipped : -1;
}

}  // namespace tx
}  // namespace stagereaper
