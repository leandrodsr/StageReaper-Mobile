// v7.5.1 — teste nativo (host, g++) do analisador do Palco (SmartBeatFlywheel::analyzeVsPcm) com áudio SINTÉTICO
// (nenhum áudio protegido): 146 BPM em 4/4, um trecho com polirritmia 3:2 (acentos a cada semínima pontuada e
// tercinas no chimbal, como os c. 89–137 do Nothing Ever Dies) e a volta ao 4/4. Antes da v7.5.1 a análise em modo
// variável forçado lia o trecho como "mudanças de andamento" e publicava 142,85 BPM (pulso preso no hop de 5 ms).
#include "SmartBeatFlywheel.hpp"
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <vector>

static int fails = 0;
#define CHECK(c, msg) do { if (!(c)) { std::printf("FALHOU: %s\n", msg); ++fails; } } while (0)

static void hit(std::vector<float>& x, double t, double freq, double decay, float amp, unsigned& seed) {
    const int64_t s0 = static_cast<int64_t>(t * 48000.0);
    const int n = static_cast<int>(0.12 * 48000.0);
    for (int i = 0; i < n && s0 + i < static_cast<int64_t>(x.size()); ++i) {
        const double tt = i / 48000.0;
        seed = seed * 1664525u + 1013904223u;
        const double noise = ((seed >> 9) / 4194304.0 - 1.0);
        const double tone = freq > 0.0 ? std::sin(2.0 * M_PI * freq * tt) : noise;
        x[static_cast<size_t>(s0 + i)] += static_cast<float>(amp * tone * std::exp(-tt / decay));
    }
}

static std::vector<float> song() {
    const double p = 60.0 / 146.0;
    const double total = 250.0;
    std::vector<float> x(static_cast<size_t>(total * 48000.0), 0.0f);
    unsigned seed = 7u;
    int beat = 0;
    for (double t = 0.4; t < total - 1.0; t += p, ++beat) {
        const bool poly = t > 120.0 && t < 180.0;
        if (!poly) {
            if (beat % 2 == 0) hit(x, t, 55.0, 0.06, 0.9f, seed);          // bumbo nos tempos 1 e 3
            else hit(x, t, 0.0, 0.05, 0.6f, seed);                       // caixa nos tempos 2 e 4
            hit(x, t + p / 2, 0.0, 0.015, 0.25f, seed);                  // chimbal em colcheias
            hit(x, t, 0.0, 0.015, 0.25f, seed);
        } else {
            // 3 contra 4: bumbo/caixa a cada 4/3 de tempo (o ADTOF lê 109,5 = 146 × ¾), chimbal em tercinas
            for (int k = 0; k < 3; ++k) hit(x, t + k * p / 3.0, 0.0, 0.015, 0.25f, seed);
            const int idx = beat % 4;
            for (int k = 0; k < 3; ++k) {
                const double at = (idx * 3 + k) * 4.0 / 3.0;      // posição em tempos dentro de 4 compassos (12 tempos)
                if (at >= idx * 3.0 && at < idx * 3.0 + 1.0) hit(x, t + (at - idx * 3.0) * p, k == 1 ? 0.0 : 55.0, 0.05, 0.85f, seed);
            }
        }
    }
    return x;
}

int main() {
    const std::vector<float> x = song();
    const int64_t n = static_cast<int64_t>(x.size());
    using stagereaper::SmartBeatFlywheel;
    const auto normal = SmartBeatFlywheel::analyzeVsPcm(x.data(), n, 1, 48000.0, false, 0);
    const auto forced = SmartBeatFlywheel::analyzeVsPcm(x.data(), n, 1, 48000.0, true, 0);
    std::printf("normal %.2f BPM (mudancas %d) | forcado %.2f BPM (mudancas %d)\n",
        normal.primaryBpm, normal.tempoChangeCount, forced.primaryBpm, forced.tempoChangeCount);
    // o trecho sintético com chimbal em tercinas é ambíguo de verdade (12/8 com ♩ = 219): aceita o pulso ou 1,5×
    CHECK(std::fabs(normal.primaryBpm - 146.0f) < 0.6f || std::fabs(normal.primaryBpm - 219.0f) < 0.9f, "deteccao normal no pulso");
    CHECK(std::fabs(forced.primaryBpm - 146.0f) < 1.0f, "modo variavel forcado nao cai para 142,85");
    CHECK(normal.tempoChangeCount == 0, "polirritmia nao e mudanca de andamento (normal)");
    CHECK(forced.tempoChangeCount == 0, "polirritmia nao e mudanca de andamento (forcado)");
    // dominantIntervalSec: aglomerado dominante com media sub-hop, imune a niveis metricos misturados
    std::vector<double> dts;
    for (int i = 0; i < 300; ++i) dts.push_back(0.4110 + ((i % 3) - 1) * 0.0004);
    for (int i = 0; i < 150; ++i) dts.push_back(0.6850);
    for (int i = 0; i < 60; ++i) dts.push_back(0.2740);
    const double dom = SmartBeatFlywheel::dominantIntervalSec(dts);
    CHECK(std::fabs(dom - 0.4110) < 0.0005, "aglomerado dominante = pulso real");
    if (fails) { std::printf("%d falha(s)\n", fails); return EXIT_FAILURE; }
    std::printf("flywheel_test: OK\n");
    return EXIT_SUCCESS;
}
