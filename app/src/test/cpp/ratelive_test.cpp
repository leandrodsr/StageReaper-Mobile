// V7.5 (auditoria C4) — o Auto-Sync ao vivo com entrada a 44,1 kHz: sem o adaptador o SmartBeatFlywheel (que assume
// 48 kHz) lê o andamento ~8,8% acima; com o RateTo48k fica no BPM real. Áudio SINTÉTICO (cliques), roda no CI.
#include "RateTo48k.h"
#include "SmartBeatFlywheel.hpp"
#include <cmath>
#include <cstdio>
#include <vector>

static int fails = 0;
#define CHECK(c, ...) do { if (!(c)) { std::printf("FALHOU: " __VA_ARGS__); std::printf("\n"); ++fails; } } while (0)

static std::vector<float> clicks(double bpm, double sr, double sec) {
    std::vector<float> x(static_cast<size_t>(sec * sr), 0.0f);
    const double period = 60.0 / bpm;
    unsigned seed = 7u;
    for (double t = 0.25; t < sec - 0.2; t += period) {
        const size_t s0 = static_cast<size_t>(t * sr);
        for (int i = 0; i < static_cast<int>(0.05 * sr) && s0 + i < x.size(); ++i) {
            seed = seed * 1664525u + 1013904223u;
            const float noise = static_cast<float>((seed >> 9) & 0x7FFF) / 16384.0f - 1.0f;
            x[s0 + i] += 0.8f * noise * static_cast<float>(std::exp(-i / (0.008 * sr)));
        }
    }
    return x;
}

static float liveBpm(const std::vector<float>& x, float sr, bool adapt) {
    stagereaper::SmartBeatFlywheel fw;
    fw.resetLiveState(110.0f);
    stagereaper::RateTo48k rate;
    float buf[stagereaper::RateTo48k::kMaxOut];
    size_t k = 0;
    for (float s : x) {
        // o motor roda a avaliação num worker ~a cada 20 ms; aqui a cada 960 amostras de entrada
        if (++k % 960 == 0) fw.serviceLiveEvaluation();
        if (adapt) {
            const int n = rate.push(s, sr, buf);
            if (n > 0) fw.processLiveMonoFrames(buf, n);
        } else {
            fw.processLiveMonoFrames(&s, 1);
        }
    }
    return fw.getLiveBpm();
}

int main() {
    // contagem de saídas: 1 s a 44,1 kHz vira 1 s a 48 kHz (±1)
    stagereaper::RateTo48k r;
    float o[stagereaper::RateTo48k::kMaxOut];
    long outs = 0;
    for (int i = 0; i < 44100; ++i) outs += r.push(0.0f, 44100.0f, o);
    CHECK(std::labs(outs - 48000) <= 1, "44,1 kHz → %ld saídas em 1 s", outs);
    r.reset();
    outs = 0;
    for (int i = 0; i < 96000; ++i) outs += r.push(0.0f, 96000.0f, o);
    CHECK(std::labs(outs - 48000) <= 1, "96 kHz → %ld saídas em 1 s", outs);
    CHECK(r.push(0.5f, 48000.0f, o) == 1 && o[0] == 0.5f, "48 kHz passa direto");

    const double bpm = 120.0;
    const auto x = clicks(bpm, 44100.0, 30.0);
    const float with = liveBpm(x, 44100.0f, true);
    const float without = liveBpm(x, 44100.0f, false);
    std::printf("[C4] 120 BPM a 44,1 kHz: com adaptador %.2f, sem %.2f\n", with, without);
    CHECK(std::fabs(with - bpm) < 1.5, "com o adaptador leu %.2f BPM", with);
    CHECK(without > bpm * 1.05, "regressão documentada: sem o adaptador a leitura sobe (%.2f)", without);
    if (fails == 0) std::printf("ratelive_test: OK\n");
    return fails == 0 ? 0 : 1;
}
