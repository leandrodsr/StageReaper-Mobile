// v7.5.2 — teste de host da "Virada Composta" (CompoundTurnRule.hpp): a mesma regra que o clique do motor usa.
// Mapa sintético 4/4 com trecho 12/8 nos c. 79–107 (como Nothing Ever Dies): os 4 pulsos seguem iguais; com a chave
// ON e Sub ligado o trecho vira tercina e só o Tempo 1 do c. 79 e do c. 108 ganha o timbre da virada; OFF = 4/4.
#include "CompoundTurnRule.hpp"
#include <cstdio>
#include <vector>

using namespace stagereaper::compoundturn;

static int failures = 0;
#define CHECK(c, ...) do { if (!(c)) { std::printf("FALHA: " __VA_ARGS__); std::printf("\n"); ++failures; } } while (0)

struct Beat { int bar; int inBar; int den; int sub; };

static std::vector<Beat> mapNed() {
    std::vector<Beat> m;
    for (int bar = 1; bar <= 140; ++bar) {
        const bool compound = bar >= 79 && bar <= 107;
        for (int b = 1; b <= 4; ++b) m.push_back({bar, b, compound ? 8 : 4, compound ? 3 : 1});
    }
    return m;
}

struct Run { int turns = 0; std::vector<int> turnBars; int subIn = -1; int subOut = -1; int ticksPerBarIn = 0; int stateIn = -1; };

static Run play(const std::vector<Beat>& m, int primaryDen, bool turnOn, bool userMeterOverride, int userSub, bool mapCompoundPulse) {
    Run r;
    for (size_t i = 0; i < m.size(); ++i) {
        const bool cur = isSection(m[i].den, m[i].sub, primaryDen);
        const bool prev = i > 0 && isSection(m[i - 1].den, m[i - 1].sub, primaryDen);
        const int st = sectionState(cur, turnOn, userMeterOverride);
        const int sub = activeSubdiv(st, mapCompoundPulse && m[i].den == 8, userSub);
        const bool turn = i > 0 && st != 2 && turnOn && !userMeterOverride && isTurnDownbeat(m[i].inBar, prev, cur);
        if (turn) { ++r.turns; r.turnBars.push_back(m[i].bar); }
        if (m[i].bar == 90) { r.subIn = sub; r.stateIn = st; r.ticksPerBarIn += sub; }
        if (m[i].bar == 120) r.subOut = sub;
    }
    return r;
}

int main() {
    const auto m = mapNed();
    // (c) chave ON, Sub 2x: tercina só no trecho, 4 pulsos × 3 = 12 colcheias por compasso; virada em c. 79 e c. 108
    Run on = play(m, 4, true, false, 2, true);
    CHECK(on.subIn == 3 && on.subOut == 2, "ON+Sub2: sub dentro %d fora %d", on.subIn, on.subOut);
    CHECK(on.ticksPerBarIn == 12, "ON+Sub2: %d tiques no compasso 12/8", on.ticksPerBarIn);
    CHECK(on.turns == 2 && on.turnBars[0] == 79 && on.turnBars[1] == 108, "ON: viradas %d (c. %d, %d)", on.turns,
          on.turns > 0 ? on.turnBars[0] : -1, on.turns > 1 ? on.turnBars[1] : -1);
    CHECK(on.stateIn == 1, "ON: estado %d", on.stateIn);
    // ON, Sub desligado: só os 4 pulsos (sem tercina imposta)
    Run on1 = play(m, 4, true, false, 1, true);
    CHECK(on1.subIn == 1 && on1.subOut == 1, "ON+Sub1: sub dentro %d fora %d", on1.subIn, on1.subOut);
    CHECK(on1.turns == 2, "ON+Sub1: viradas %d", on1.turns);
    // OFF: 4/4 a faixa inteira (Sub binário, sem timbre de virada)
    Run off = play(m, 4, false, false, 2, true);
    CHECK(off.subIn == 2 && off.subOut == 2 && off.turns == 0 && off.stateIn == 2, "OFF: sub %d/%d viradas %d estado %d",
          off.subIn, off.subOut, off.turns, off.stateIn);
    // compasso escolhido à mão no metrônomo = OFF
    Run manual = play(m, 4, true, true, 2, true);
    CHECK(manual.subIn == 2 && manual.turns == 0, "Compasso manual: sub %d viradas %d", manual.subIn, manual.turns);
    // faixa inteira em 12/8 (fórmula principal composta): comportamento anterior (tercina do pulso, sem virada)
    std::vector<Beat> all;
    for (int bar = 1; bar <= 20; ++bar) for (int b = 1; b <= 4; ++b) all.push_back({bar, b, 8, 3});
    Run whole = play(all, 8, true, false, 1, true);
    CHECK(whole.turns == 0, "12/8 inteiro: viradas %d", whole.turns);
    CHECK(activeSubdiv(sectionState(isSection(8, 3, 8), true, false), true, 1) == 3, "12/8 inteiro: tercina do pulso");
    CHECK(kTurnFreqHz > 1500.0f && kTurnLenSec > 0.042f && kTurnLenSec < 0.08f, "timbre da virada discreto");
    if (failures == 0) std::printf("compound_turn_test: OK\n");
    return failures == 0 ? 0 : 1;
}
