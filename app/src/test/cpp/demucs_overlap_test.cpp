// V7.5 (S25) — Demucs HD com sobreposição de 50% e "HD Ultra" (2 passadas, L/R invertidos): com uma "rede" identidade
// (fonte = a própria mistura), as 3 variantes reconstroem o L/R original, a 2ª passada não inverte os canais e a
// última janela não se perde. Também confere a resposta do reamostrador 48 → 44,1 kHz (5–19 kHz) e a STFT/iSTFT.
#include "StudioTranscribe.cpp"
#include <cmath>
#include <cstdio>
#include <string>
#include <vector>

using namespace stagereaper::tx;
static int fails = 0;
#define CHECK(c, ...) do { if (!(c)) { std::printf("FALHOU: " __VA_ARGS__); std::printf("\n"); ++fails; } } while (0)

static std::vector<int16_t> readS16(const std::string& p) {
    std::vector<int16_t> v;
    std::FILE* f = std::fopen(p.c_str(), "rb");
    if (!f) return v;
    std::fseek(f, 0, SEEK_END);
    const long bytes = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    v.resize(static_cast<size_t>(bytes / 2));
    if (std::fread(v.data(), 2, v.size(), f) != v.size()) v.clear();
    std::fclose(f);
    return v;
}

// identidade "com L/R": a saída esquerda = entrada esquerda que a rede recebeu
static double runIdentity(int stride, int passes, int* segmentsOut) {
    const int n = 44100 * 23 + 777;   // termina no meio de uma janela
    StereoPcm mix;
    mix.sampleRate = 44100;
    mix.left.resize(static_cast<size_t>(n));
    mix.right.resize(static_cast<size_t>(n));
    for (int i = 0; i < n; ++i) {
        mix.left[static_cast<size_t>(i)] = 0.4f * static_cast<float>(std::sin(2 * M_PI * 220.0 * i / 44100.0));
        mix.right[static_cast<size_t>(i)] = 0.25f * static_cast<float>(std::sin(2 * M_PI * 3517.0 * i / 44100.0));
    }
    const StereoPcm ref = mix;
    DemucsJob job(std::move(mix), 1, stride);
    const std::string path = "/tmp/demucs_overlap_" + std::to_string(stride) + "_" + std::to_string(passes) + ".s16";
    if (!job.setStereoSink({path})) return 1e9;
    const size_t seg = demucs::kSegment;
    std::vector<float> mixOut(seg * 2), spec(static_cast<size_t>(4) * demucs::kBins * demucs::kFrames), specIn(spec.size(), 0.f);
    for (int k = 0; k < job.segmentCount(); ++k) {
        for (int p = 0; p < passes; ++p) {
            const bool swap = p == 1;
            job.prepare(k, mixOut.data(), spec.data(), swap);
            job.consume(k, specIn.data(), mixOut.data(), swap, p == passes - 1);
        }
    }
    *segmentsOut = job.segmentCount();
    if (!job.closeStereoSink()) return 1e9;
    const std::vector<int16_t> st = readS16(path);
    if (st.size() != static_cast<size_t>(n) * 2) return 1e9;
    double maxErr = 0.0;
    for (int i = 0; i < n; ++i) {
        maxErr = std::max(maxErr, std::fabs(st[static_cast<size_t>(i) * 2] / 32767.0 - ref.left[static_cast<size_t>(i)]));
        maxErr = std::max(maxErr, std::fabs(st[static_cast<size_t>(i) * 2 + 1] / 32767.0 - ref.right[static_cast<size_t>(i)]));
    }
    return maxErr;
}

int main() {
    int s25 = 0, s50 = 0, sU = 0;
    const double e25 = runIdentity(demucs::kStride, 1, &s25);
    const double e50 = runIdentity(demucs::kStrideHalf, 1, &s50);
    const double eU = runIdentity(demucs::kStrideHalf, 2, &sU);
    std::printf("[S25] Demucs identidade: 25%% %d janelas err %.1e · 50%% %d janelas err %.1e · Ultra L/R err %.1e\n",
                s25, e25, s50, e50, eU);
    CHECK(e25 < 2e-4, "overlap 25%%: erro %.2e", e25);
    CHECK(e50 < 2e-4, "overlap 50%%: erro %.2e", e50);
    CHECK(eU < 2e-4, "HD Ultra (L/R): erro %.2e (canais trocados ou última janela perdida)", eU);
    CHECK(s50 > s25, "50%% deveria ter mais janelas (%d vs %d)", s50, s25);

    // reamostrador 48 → 44,1 kHz: plano até 18 kHz, ≤ 0,6 dB a 19 kHz
    const Resampler rs(48000, 44100);
    for (double f : {5000.0, 10000.0, 15000.0, 18000.0, 19000.0}) {
        std::vector<float> x(48000);
        for (int i = 0; i < 48000; ++i) x[static_cast<size_t>(i)] = static_cast<float>(std::sin(2 * M_PI * f * i / 48000.0));
        const std::vector<float> y = rs.process(x.data(), x.size());
        double e = 0.0;
        const size_t a = 2000, b = y.size() - 2000;
        for (size_t i = a; i < b; ++i) e += static_cast<double>(y[i]) * y[i];
        const double db = 10.0 * std::log10(e / static_cast<double>(b - a) / 0.5);
        CHECK(db > (f <= 18000.0 ? -0.1 : -0.6), "reamostrador 48→44,1 a %.0f Hz: %.3f dB", f, db);
    }
    // STFT → iSTFT (standalone_spec/ispec do separate.py) com sinal de banda limitada: reconstrução exata no miolo
    {
        using namespace demucs;
        std::vector<float> L(kSegment), R(kSegment);
        for (int i = 0; i < kSegment; ++i) {
            const double t = i / 44100.0;
            L[static_cast<size_t>(i)] = static_cast<float>(0.3 * std::sin(2 * M_PI * 440 * t) + 0.1 * std::sin(2 * M_PI * 15000 * t) +
                                                           0.05 * std::sin(2 * M_PI * 19500 * t));
            R[static_cast<size_t>(i)] = 0.5f * L[static_cast<size_t>(i)];
        }
        std::vector<float> cac(static_cast<size_t>(4) * kBins * kFrames);
        spec(L.data(), R.data(), kSegment, cac.data());
        const size_t plane = static_cast<size_t>(kBins) * kFrames;
        std::vector<float> out(kSegment);
        ispec(cac.data(), cac.data() + plane, kSegment, out.data());
        double num = 0.0, den = 0.0;
        for (int i = kHop * 4; i < kSegment - kHop * 4; ++i) {
            num += static_cast<double>(L[static_cast<size_t>(i)]) * L[static_cast<size_t>(i)];
            const double d = L[static_cast<size_t>(i)] - out[static_cast<size_t>(i)];
            den += d * d;
        }
        const double snr = 10.0 * std::log10(num / std::max(den, 1e-30));
        std::printf("[S25] STFT→iSTFT miolo: %.1f dB\n", snr);
        CHECK(snr > 100.0, "STFT/iSTFT não reconstrói (%.1f dB)", snr);
    }
    if (fails == 0) std::printf("demucs_overlap_test: OK\n");
    return fails == 0 ? 0 : 1;
}
