// v7.3 (Aba Vídeo) — teste nativo (host, g++) do mapeamento quadro -> instante usado na sincronia A/V do MP4.
#include "AvClockMap.h"
#include <cstdint>
#include <cstdio>
#include <cstdlib>

using stagereaper::frameTimeNs;
static int fails = 0;
#define CHECK(c, msg) do { if (!(c)) { std::printf("FALHOU: %s\n", msg); ++fails; } } while (0)

int main() {
    const int64_t t0 = 5'000'000'000LL;
    // 1) O proprio quadro do timestamp cai exatamente no instante do timestamp
    CHECK(frameTimeNs(1000, 1000, t0, 48000) == t0, "quadro do timestamp");
    // 2) 48000 quadros depois = 1 s depois; antes = 1 s antes
    CHECK(frameTimeNs(49000, 1000, t0, 48000) == t0 + 1'000'000'000LL, "+1 s");
    CHECK(frameTimeNs(0, 48000, t0, 48000) == t0 - 1'000'000'000LL, "-1 s");
    // 3) Um quadro a 48 kHz = 20833 ns (arredondado)
    CHECK(frameTimeNs(1, 0, t0, 48000) == t0 + 20833, "1 quadro");
    // 4) Invalidos: sem taxa, sem timestamp, quadro negativo
    CHECK(frameTimeNs(10, 0, t0, 0) == -1, "taxa 0");
    CHECK(frameTimeNs(10, 0, 0, 48000) == -1, "sem timestamp");
    CHECK(frameTimeNs(-1, 0, t0, 48000) == -1, "quadro negativo");
    // 5) Deriva: dois timestamps de uma interface 100 ppm mais rapida mapeiam o mesmo quadro em instantes que
    //    diferem pela deriva acumulada (o motor usa sempre o timestamp mais recente -> acompanha o relogio real)
    {
        const int sr = 48000;
        const int64_t posA = 0, nsA = t0;
        // depois de 600 s de relogio do sistema, a interface entregou 600 * 48000 * 1.0001 quadros
        const int64_t posB = static_cast<int64_t>(600.0 * sr * 1.0001);
        const int64_t nsB = t0 + 600'000'000'000LL;
        const int64_t f = posB;
        const int64_t viaA = frameTimeNs(f, posA, nsA, sr);
        const int64_t viaB = frameTimeNs(f, posB, nsB, sr);
        const double driftMs = (viaA - viaB) / 1e6;
        CHECK(driftMs > 59.0 && driftMs < 61.0, "deriva de 100 ppm em 10 min ~ 60 ms");
    }
    if (fails) { std::printf("%d falha(s)\n", fails); return EXIT_FAILURE; }
    std::printf("avclock_test: OK\n");
    return EXIT_SUCCESS;
}
