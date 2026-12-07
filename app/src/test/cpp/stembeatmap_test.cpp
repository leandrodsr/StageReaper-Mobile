// v7.1 (Frente 6a) — "Recalibrar com stems": o mesmo analisador do Palco no stem de bateria gera um .beatmap v5 válido.
#include "StemBeatMap.h"
#include <cmath>
#include <cstdio>
#include <string>
#include <vector>

static int fails = 0;
#define CHECK(c, msg) do { if (!(c)) { std::printf("FALHOU: %s\n", msg); ++fails; } } while (0)

int main() {
    const int sr = 48000;
    const double bpm = 120.0, beat = 60.0 / bpm;
    const double t0 = 0.75;  // Tempo 1 em 0,75 s
    std::vector<float> drums(static_cast<size_t>(sr * 40), 0.0f), bass(drums.size(), 0.0f);
    for (int k = 0; t0 + k * beat < 39.0; ++k) {
        const size_t s = static_cast<size_t>((t0 + k * beat) * sr);
        const bool kick = (k % 4 == 0) || (k % 4 == 2);
        for (int i = 0; i < 2400 && s + i < drums.size(); ++i) {
            const double env = std::exp(-i / 300.0);
            drums[s + i] += static_cast<float>(env * (kick ? 0.9 * std::sin(2 * M_PI * 60 * i / sr) : 0.5 * std::sin(2 * M_PI * 1800 * i / sr)));
        }
    }
    const std::string json = stagereaper::stemBeatMapJson(drums, bass, static_cast<int64_t>(drums.size()), 0);
    CHECK(!json.empty(), "stem com pulso claro deveria dar mapa");
    auto num = [&](const char* key) {
        const auto p = json.find(std::string("\"") + key + "\": ");
        return p == std::string::npos ? -1.0 : std::stod(json.substr(p + std::string(key).size() + 4));
    };
    const double got = num("primaryBpm");
    std::printf("[v7.1] stems: %.3f BPM (esperado 120), Tempo 1 %.3f s, trackFrames %.0f\n", got, num("firstBeatSample") / sr, num("trackFrames"));
    CHECK(std::fabs(got - 120.0) < 0.6, "BPM errado");
    CHECK(num("version") == 5 && num("sampleRate") == 48000, "cabeçalho v5/48 kHz");
    CHECK(json.find("\"beatFrames\": [") != std::string::npos && json.find("\"localSubdivisions\": [") != std::string::npos, "arrays do v5");
    CHECK(json.find("\"lastAction\": \"stems\"") != std::string::npos, "edição manual marcada como stems");
    CHECK(json.find("nan") == std::string::npos && json.find("inf") == std::string::npos, "JSON com NaN/Inf");
    // Áudio curto/silencioso: "" (nada é aplicado)
    CHECK(stagereaper::stemBeatMapJson(std::vector<float>(sr, 0.0f), {}, sr, 0).empty(), "áudio curto deveria falhar sem mapa");
    CHECK(stagereaper::stemBeatMapJson(std::vector<float>(sr * 20, 0.0f), {}, sr * 20, 0).empty(), "silêncio deveria falhar sem mapa");
    if (fails) { std::printf("%d falha(s)\n", fails); return 1; }
    std::printf("[v7.1] stembeatmap_test: OK\n");
    return 0;
}
