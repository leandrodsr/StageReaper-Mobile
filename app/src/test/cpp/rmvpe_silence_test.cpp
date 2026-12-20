// V7.5 (S25) — RMVPE FP16 blindado: 10 s de silêncio digital dão mel finito (log(max(x,1e-5))) e a decodificação
// nunca devolve NaN/Inf, mesmo se a rede FP16 entregar saliência NaN/Inf. Roda no CI (host, g++).
#include "StudioTranscribe.cpp"
#include <cmath>
#include <cstdio>
#include <limits>
#include <vector>

using namespace stagereaper::tx;
static int fails = 0;
#define CHECK(c, ...) do { if (!(c)) { std::printf("FALHOU: " __VA_ARGS__); std::printf("\n"); ++fails; } } while (0)

int main() {
    std::vector<float> silence(16000 * 10, 0.0f);
    int frames = 0;
    const std::vector<float> mel = rmvpeMel(silence, &frames);
    int bad = 0;
    for (float v : mel) bad += std::isfinite(v) ? 0 : 1;
    CHECK(frames >= 990 && mel.size() == static_cast<size_t>(128) * static_cast<size_t>(frames), "mel de 10 s: %d quadros", frames);
    CHECK(bad == 0, "mel do silêncio com %d valores não finitos", bad);

    const float nan = std::numeric_limits<float>::quiet_NaN();
    const float inf = std::numeric_limits<float>::infinity();
    std::vector<float> sal(static_cast<size_t>(frames) * 360, 0.0f);
    for (int t = 0; t < frames; ++t) {
        float* s = sal.data() + static_cast<size_t>(t) * 360;
        if (t % 3 == 0) for (int k = 0; k < 360; ++k) s[k] = nan;          // quadro inteiro NaN
        if (t % 3 == 1) { s[100] = inf; s[101] = -inf; s[102] = nan; }    // Inf/NaN misturados
        if (t % 3 == 2) s[150] = 0.9f;                                     // quadro válido
    }
    std::vector<float> hz(frames), conf(frames);
    rmvpeDecode(sal.data(), frames, hz.data(), conf.data());
    int nf = 0, nanVoiced = 0;
    for (int t = 0; t < frames; ++t) {
        nf += (std::isfinite(hz[t]) && std::isfinite(conf[t])) ? 0 : 1;
        if (t % 3 == 0 && conf[t] > 0.0f) ++nanVoiced;
    }
    CHECK(nf == 0, "%d quadros com hz/conf não finitos", nf);
    CHECK(nanVoiced == 0, "%d quadros só de NaN viraram voz", nanVoiced);
    CHECK(std::fabs(conf[2] - 0.9f) < 1e-6f, "quadro válido perdeu a confiança (%.3f)", conf[2]);
    if (fails == 0) std::printf("rmvpe_silence_test: OK (%d quadros)\n", frames);
    return fails == 0 ? 0 : 1;
}
