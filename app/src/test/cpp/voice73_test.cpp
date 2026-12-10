// v7.3 — teste nativo (host): PESTO calibrado (anti-oitava + passa-banda vocal) e RMVPE Pro (mel + decodificação).
#include "StudioTranscribe.cpp"
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <vector>

using namespace stagereaper::tx;
static int fails = 0;
#define CHECK(c, msg) do { if (!(c)) { std::printf("FALHOU: %s\n", msg); ++fails; } } while (0)

static float midiHz(float m) { return 440.f * std::pow(2.f, (m - 69.f) / 12.f); }

static std::vector<NoteEvent> decode(const std::vector<float>& hz, int anti) {
    F0NoteParams p;
    p.antiOctaveFrames = anti;
    return f0Notes(hz, std::vector<float>(hz.size(), 0.9f), p);
}

static double rms(const std::vector<float>& x, size_t a, size_t b) {
    double s = 0; for (size_t i = a; i < b; ++i) s += double(x[i]) * x[i]; return std::sqrt(s / double(b - a));
}

int main() {
    // 1) Anti-oitava: Dó4 por 2 s com um salto de 150 ms para Dó5 no meio (erro típico do PESTO)
    {
        std::vector<float> hz(200, midiHz(60));
        for (int t = 100; t < 115; ++t) hz[t] = midiHz(72);
        bool sem72 = true, tinha72 = false;
        for (auto& e : decode(hz, 18)) if (e.midi == 72) sem72 = false;
        for (auto& e : decode(hz, 0)) if (e.midi == 72) tinha72 = true;
        CHECK(tinha72, "sem o filtro o salto de 150 ms vira nota uma oitava acima");
        CHECK(sem72, "com o anti-oitava (< 180 ms) o salto volta para a linha");
        // salto REAL de oitava, longo (600 ms), fica
        std::vector<float> leap(200, midiHz(60));
        for (int t = 100; t < 160; ++t) leap[t] = midiHz(72);
        bool fica = false;
        for (auto& e : decode(leap, 18)) if (e.midi == 72 && e.endSec - e.startSec > 0.4f) fica = true;
        CHECK(fica, "salto de oitava longo (melodia de verdade) não é dobrado");
    }
    // 2) Passa-banda vocal 85–1100 Hz, sem fase
    {
        const int sr = 16000, n = sr * 2;
        auto tone = [&](float f) { std::vector<float> x(n); for (int i = 0; i < n; ++i) x[i] = std::sin(2 * 3.14159265f * f * i / sr); return x; };
        auto gainDb = [&](float f) { auto x = tone(f); auto y = vocalBandpass(x, sr); return 20 * std::log10(rms(y, n / 4, 3 * n / 4) / rms(x, n / 4, 3 * n / 4)); };
        CHECK(std::fabs(gainDb(300)) < 1.0, "300 Hz (voz) passa sem perda");
        CHECK(gainDb(40) < -10.0, "40 Hz (bumbo/ronco) cai mais de 10 dB");
        CHECK(gainDb(4000) < -20.0, "4 kHz (chimbal/sibilância) cai mais de 20 dB");
        // fase zero: o pico do pulso filtrado fica no mesmo lugar
        std::vector<float> imp(n, 0.f); imp[n / 2] = 1.f;
        auto y = vocalBandpass(imp, sr); int arg = 0;
        for (int i = 0; i < n; ++i) if (std::fabs(y[i]) > std::fabs(y[arg])) arg = i;
        CHECK(std::abs(arg - n / 2) <= 1, "filtro de fase zero (ida e volta)");
        CHECK(vocalBandpass({}, sr).empty(), "entrada vazia");
    }
    // 3) RMVPE: mel (quadros, valores) e decodificação dos 360 bins
    {
        const int sr = 16000, n = sr * 2;
        std::vector<float> x(n); for (int i = 0; i < n; ++i) x[i] = 0.3f * std::sin(2 * 3.14159265f * 440.f * i / sr);
        int T = 0; auto mel = rmvpeMel(x, &T);
        CHECK(T == 1 + n / 160, "quadros = 1 + n/160 (center)");
        CHECK(static_cast<int>(mel.size()) == 128 * T, "layout [128][T]");
        bool finite = true; for (float v : mel) if (!std::isfinite(v)) finite = false;
        CHECK(finite, "mel finito");
        int best = 0; for (int m = 0; m < 128; ++m) if (mel[size_t(m) * T + T / 2] > mel[size_t(best) * T + T / 2]) best = m;
        // banda mel HTK de 440 Hz entre 30 e 8000 Hz com 128 bandas: centro perto da banda 21
        CHECK(best >= 18 && best <= 22, "440 Hz cai na banda mel certa");
        std::vector<float> sal(3 * 360, 0.f);
        for (int t = 0; t < 3; ++t) for (int k = 0; k < 360; ++k) sal[size_t(t) * 360 + k] = std::exp(-0.5f * float((k - 120) * (k - 120)) / 4.f) * (t == 1 ? 0.5f : 0.9f);
        float hz[3], conf[3]; rmvpeDecode(sal.data(), 3, hz, conf);
        const double want = 10.0 * std::pow(2.0, (20.0 * 120 + 1997.3794084376191) / 1200.0);
        CHECK(std::fabs(1200 * std::log2(hz[0] / want)) < 1.0, "bin 120 → frequência do bin (média ponderada simétrica)");
        CHECK(std::fabs(conf[0] - 0.9f) < 1e-4f && std::fabs(conf[1] - 0.5f) < 1e-4f, "confiança = máximo da saliência");
    }
    if (fails) { std::printf("%d falha(s)\n", fails); return EXIT_FAILURE; }
    std::printf("voice73_test: OK\n");
    return EXIT_SUCCESS;
}
