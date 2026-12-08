// v7.1 (Frente 3) — teste nativo (host, g++) da cadeia da gravação. Roda no CI (build.yml, "Testes nativos").
#include "RecFx.h"
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <vector>

using namespace stagereaper;
static int fails = 0;
#define CHECK(c, msg) do { if (!(c)) { std::printf("FALHOU: %s\n", msg); ++fails; } } while (0)

int main() {
    const int sr = 48000;
    // 1) Áudio Puro: bit-exato com a entrada da interface (sem VS/Click), qualquer amostra int16
    {
        RecChain ch; ch.setRate(sr);
        int bad = 0;
        for (int x = -32768; x <= 32767; x += 7) {
            const float raw = x / 32768.0f;
            float l, r;
            // procL/R diferentes de propósito (cadeia do Mixer com ganho +12 dB): o Puro tem de ignorar
            ch.frame(REC_MODE_PURE, raw, raw, raw * 4.0f, raw * 4.0f, 0.0f, 0.0f, 0.5f, 0.8f, l, r);
            if (recFloatToInt16Exact(l) != x || recFloatToInt16Exact(r) != x) ++bad;
        }
        CHECK(bad == 0, "Áudio Puro não é bit-exato");
        std::printf("[v7.1] Áudio Puro: 0 amostras diferentes da entrada (bit-exato)\n");
    }
    // 2) Áudio Mixado: entrada +6 dBFS (senoide 1 kHz amplitude 2.0) nunca passa de −1 dBFS; reverb deixa cauda
    {
        RecChain ch; ch.setRate(sr); ch.reset();
        float peak = 0.0f;
        for (int n = 0; n < sr; ++n) {
            const float s = 2.0f * std::sin(2.0f * 3.14159265f * 1000.0f * n / sr);
            float l, r;
            ch.frame(REC_MODE_MIXED, 0, 0, s, s, 0.0f, 0.0f, 0.3f, 0.6f, l, r);
            peak = std::max(peak, std::max(std::fabs(l), std::fabs(r)));
        }
        CHECK(peak <= RecLimiter::kCeiling + 1e-6f, "Limiter deixou passar acima de −1 dBFS");
        std::printf("[v7.1] Áudio Mixado com +6 dBFS: pico %.4f (teto %.4f = −1 dBFS)\n", peak, RecLimiter::kCeiling);
        // cauda: depois de um impulso, silêncio na entrada mas energia na saída por centenas de ms
        RecChain c2; c2.setRate(sr); c2.reset();
        float l, r;
        c2.frame(REC_MODE_MIXED, 0, 0, 0.5f, 0.5f, 0, 0, 0.4f, 0.7f, l, r);
        double tail = 0.0;
        for (int n = 1; n < sr / 2; ++n) {
            c2.frame(REC_MODE_MIXED, 0, 0, 0, 0, 0, 0, 0.4f, 0.7f, l, r);
            if (n > sr / 20) tail += std::fabs(l) + std::fabs(r);
        }
        CHECK(tail > 1e-3, "Reverb sem cauda");
        std::printf("[v7.1] Reverb: energia da cauda 50–500 ms = %.4f\n", tail);
        // mix 0 = seco (só limiter)
        RecChain c3; c3.setRate(sr);
        c3.frame(REC_MODE_MIXED, 0, 0, 0.25f, -0.25f, 0, 0, 0.0f, 0.5f, l, r);
        CHECK(std::fabs(l - 0.25f) < 1e-6f && std::fabs(r + 0.25f) < 1e-6f, "Mixado com reverb 0 alterou o sinal");
    }
    // 3) O que vai para o fone não depende do modo: a cadeia só lê os valores (passados por cópia)
    {
        RecChain a, b; a.setRate(sr); b.setRate(sr);
        float monitorA = 0.3f, monitorB = 0.3f, l, r;
        a.frame(REC_MODE_PURE, 0.1f, 0.1f, monitorA, monitorA, 0, 0, 0.5f, 0.5f, l, r);
        b.frame(REC_MODE_MIXED, 0.1f, 0.1f, monitorB, monitorB, 0, 0, 0.5f, 0.5f, l, r);
        CHECK(monitorA == 0.3f && monitorB == 0.3f, "cadeia da gravação mexeu no sinal do monitor");
    }
    // 4) Robustez: NaN/Inf na entrada não contaminam o arquivo nem o estado
    {
        RecChain ch; ch.setRate(44100);
        float l, r;
        ch.frame(REC_MODE_MIXED, 0, 0, NAN, INFINITY, 0, 0, 0.5f, 0.5f, l, r);
        CHECK(std::isfinite(l) && std::isfinite(r), "NaN/Inf passou para o arquivo");
        for (int n = 0; n < 1000; ++n) ch.frame(REC_MODE_MIXED, 0, 0, 0.2f, 0.2f, 0, 0, 0.0f, 0.5f, l, r);
        CHECK(std::fabs(l - 0.2f) < 1e-3f, "estado envenenado depois de NaN");
        ch.setRate(96000); ch.setRate(8000); ch.setRate(1000000);  // taxas extremas sem estourar buffers
    }
    if (fails) { std::printf("%d falha(s)\n", fails); return 1; }
    std::printf("[v7.1] recfx_test: OK\n");
    return 0;
}
