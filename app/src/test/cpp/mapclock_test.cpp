// v7.6.2 — teste de host da regra do relógio do mapa (MapClockRule.hpp).
#include "MapClockRule.hpp"
#include <cstdio>

using namespace stagereaper::mapclock;
static int failures = 0;
#define CHECK(c, ...) do { if (!(c)) { std::printf("FALHA: " __VA_ARGS__); std::printf("\n"); ++failures; } } while (0)

int main() {
    CHECK(lockedAtMapTempo(169.994f, 169.994f), "BPM do mapa");
    CHECK(lockedAtMapTempo(170.0f, 169.994f), "170 arredondado x 169,994 (Kamelot)");
    CHECK(lockedAtMapTempo(121.0f, 121.39f), "121 arredondado x 121,39 (Kiss)");
    CHECK(lockedAtMapTempo(146.0f, 145.999f), "146 x 145,999 (NED)");
    CHECK(lockedAtMapTempo(100.0f, 99.99f), "100 x 99,99 (Spring)");
    CHECK(!lockedAtMapTempo(170.994f, 169.994f), "+1 = troca intencional de andamento");
    CHECK(!lockedAtMapTempo(168.994f, 169.994f), "-1 = troca intencional de andamento");
    CHECK(!lockedAtMapTempo(85.0f, 169.994f), "BPM legado 85 nao e o mapa");
    CHECK(!lockedAtMapTempo(NAN, 120.0f), "BPM invalido");
    if (failures == 0) std::printf("mapclock_test: OK\n");
    return failures == 0 ? 0 : 1;
}
