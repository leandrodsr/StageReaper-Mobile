// V7.5 (auditoria C4) — leva a entrada ao vivo para a linha do tempo de 48 kHz que o SmartBeatFlywheel assume
// (kSampleRate = 48000, envelope a 200 Hz). Sem isto, uma entrada a 44,1 kHz fazia o Auto-Sync ler ~8,8% acima.
// Interpolação linear amostra a amostra: sem alocação, sem trava (thread de áudio). Header puro, testado no host.
#pragma once
#include <cmath>

namespace stagereaper {

struct RateTo48k {
    static constexpr int kMaxOut = 4;  // até 4 saídas por entrada (entradas de 12 kHz ou mais)
    double phase = 0.0;                // posição da próxima saída, em amostras de entrada depois de [prev]
    float prev = 0.0f;

    /** Uma amostra de entrada a [inRate] Hz → 0..kMaxOut amostras a 48 kHz em [out]. A 48 kHz passa direto. */
    int push(float x, float inRate, float* out) {
        if (!(inRate > 0.0f)) return 0;
        if (std::fabs(inRate - 48000.0f) < 0.5f) {
            out[0] = x;
            prev = x;
            return 1;
        }
        const double step = static_cast<double>(inRate) / 48000.0;  // entradas por saída
        int n = 0;
        while (phase < 1.0 && n < kMaxOut) {
            out[n++] = prev + (x - prev) * static_cast<float>(phase);
            phase += step;
        }
        if (phase < 1.0) phase = 1.0;  // taxa absurda (< 12 kHz): descarta o excesso sem travar
        phase -= 1.0;
        prev = x;
        return n;
    }

    void reset() {
        phase = 0.0;
        prev = 0.0f;
    }
};

}  // namespace stagereaper
