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
    // v7.6: virada inconfundível — acento duplo mais agudo e mais forte que o acento normal (1500 Hz / 0.75)
    CHECK(kTurnFreqHz >= 1900.0f && kTurnEchoFreqHz > kTurnFreqHz && kTurnLenSec > 0.042f, "timbre da virada destacado");
    CHECK(tickGain(true, true, false) > tickGain(false, true, false), "virada mais forte que o pulso");
    CHECK(tickGain(false, false, true) > 0.45f && tickGain(false, false, true) < 0.75f, "tercina do trecho equilibrada");
    // 2º golpe antes da tercina seguinte até 240 BPM (tercina = 60/240/3 = 83 ms)
    CHECK(kTurnEchoDelaySec + 0.0f < 60.0f / 240.0f / 3.0f, "eco antes da tercina");
    // v7.6: botão Compasso em 4/4 (igual ao mapa) NÃO desliga a virada; 3/4 escolhido à mão desliga
    CHECK(!meterForced(true, 4, 4, 4, 4), "4/4 = mapa: virada continua");
    CHECK(meterForced(true, 3, 4, 4, 4), "3/4 manual: virada desligada");
    CHECK(!meterForced(false, 3, 4, 4, 4), "sem override: virada");
    Run same = play(m, 4, true, meterForced(true, 4, 4, 4, 4), 2, true);
    CHECK(same.turns == 2 && same.subIn == 3, "Compasso 4/4 no botão: viradas %d sub %d", same.turns, same.subIn);
    // v7.6.1: aviso prévio só no Tempo 1 do compasso antes da ENTRADA (c. 78), discreto
    int preCues = 0, preBar = -1;
    for (size_t i = 0; i + 4 < m.size(); ++i) {
        size_t j = i + 1;
        while (j < m.size() && m[j].inBar != 1) ++j;
        if (j >= m.size()) break;
        if (isPreCueDownbeat(m[i].inBar, isSection(m[i].den, m[i].sub, 4), isSection(m[j].den, m[j].sub, 4))) { ++preCues; preBar = m[i].bar; }
    }
    CHECK(preCues == 1 && preBar == 78, "aviso prévio %d vez(es), c. %d", preCues, preBar);
    CHECK(kPreCueGain < tickGain(false, true, false) && kPreCueGain < kTurnGain, "aviso prévio discreto");
    CHECK(!isPreCueDownbeat(2, false, true) && !isPreCueDownbeat(1, true, true), "só no Tempo 1 fora do trecho");
    // V7.5 (auditoria): faixa 12/8 com ponte 4/4 nos c. 40–47 — vira na entrada e na saída da ponte e avisa no c. 39;
    // a ponte não ganha tercina (subdivisão continua pela regra antiga) e a faixa simples não muda
    {
        std::vector<Beat> b;
        for (int bar = 1; bar <= 60; ++bar) {
            const bool simple = bar >= 40 && bar <= 47;
            for (int k = 1; k <= 4; ++k) b.push_back({bar, k, simple ? 4 : 8, simple ? 1 : 3});
        }
        int turns = 0, firstTurn = -1, lastTurn = -1, pre = 0, preAt = -1;
        for (size_t i = 1; i < b.size(); ++i) {
            if (isTurnDownbeat(b[i].inBar, isMeterChange(b[i - 1].den, b[i - 1].sub, 8), isMeterChange(b[i].den, b[i].sub, 8))) {
                ++turns; if (firstTurn < 0) firstTurn = b[i].bar; lastTurn = b[i].bar;
            }
        }
        for (size_t i = 0; i < b.size(); ++i) {
            size_t j = i + 1;
            while (j < b.size() && b[j].inBar != 1) ++j;
            if (j >= b.size()) break;
            if (isPreCueDownbeat(b[i].inBar, isMeterChange(b[i].den, b[i].sub, 8), isMeterChange(b[j].den, b[j].sub, 8))) { ++pre; preAt = b[i].bar; }
        }
        CHECK(turns == 2 && firstTurn == 40 && lastTurn == 48, "ponte 4/4 em 12/8: viradas %d (c. %d e c. %d)", turns, firstTurn, lastTurn);
        CHECK(pre == 1 && preAt == 39, "ponte 4/4 em 12/8: aviso prévio %d vez(es), c. %d", pre, preAt);
        CHECK(!isSection(4, 1, 8) && activeSubdiv(sectionState(isSection(4, 1, 8), true, false), false, 2) == 2,
              "ponte 4/4 não vira tercina");
        CHECK(isMeterChange(8, 3, 4) == isSection(8, 3, 4) && isMeterChange(4, 1, 4) == isSection(4, 1, 4),
              "faixa simples: mesma regra de antes");
    }
    if (failures == 0) std::printf("compound_turn_test: OK\n");
    return failures == 0 ? 0 : 1;
}
