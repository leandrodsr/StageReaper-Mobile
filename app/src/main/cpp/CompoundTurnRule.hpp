#pragma once
// v7.5.2 — "Virada Composta" (chave no card Ajustes do Click). Regras puras do clique nos trechos compostos (12/8 ou
// 6/8 com pulso pontuado) DENTRO de uma faixa de compasso simples — ex.: c. 79–107 de Nothing Ever Dies. Isoladas aqui
// para o teste de host (app/src/test/cpp/compound_turn_test.cpp) e espelhadas em Kotlin (CompoundTurn).
//
// Os 4 pulsos seguem no MESMO relógio do mapa (sem multiplicar o BPM, sem reset de fase); só mudam:
//  - a subdivisão: Sub ligado (>= 2) vira tercina (3) no trecho; Sub desligado continua 1 clique por pulso;
//  - o Tempo 1 da entrada e da saída do trecho ganha um timbre próprio (sinal discreto no fone).
// Com a chave OFF o trecho é tocado como o compasso simples da faixa (Sub e acentos do 4/4).
// Faixa inteira em 6/8/12/8 (fórmula principal composta) mantém o comportamento anterior.

namespace stagereaper {
namespace compoundturn {

/** Batida de um trecho composto em faixa simples. */
inline bool isSection(int localDen, int localSub, int primaryDen) {
    return localDen == 8 && localSub == 3 && primaryDen != 8;
}

/** Batida com pulso composto (12/8 ou 6/8 pontuado). */
inline bool isCompoundBeat(int localDen, int localSub) { return localDen == 8 && localSub == 3; }

/**
 * V7.5 (auditoria) — a batida muda de natureza em relação à fórmula principal: trecho composto numa faixa simples OU
 * trecho simples numa faixa composta (ponte 4/4 dentro de um 12/8). Só decide o acento da virada e o aviso prévio;
 * a subdivisão do clique continua em [isSection]/[activeSubdiv].
 */
inline bool isMeterChange(int localDen, int localSub, int primaryDen) {
    return isCompoundBeat(localDen, localSub) != (primaryDen == 8);
}

/** Estado exposto à UI: 0 = fora de trecho, 1 = trecho com a chave ON, 2 = trecho com a chave OFF/compasso manual. */
inline int sectionState(bool section, bool turnOn, bool userMeterOverride) {
    if (!section) return 0;
    return (turnOn && !userMeterOverride) ? 1 : 2;
}

/**
 * Subdivisão do clique nesta batida. [mapCompoundPulse]: regra antiga (faixa inteira composta, Sub não escolhido
 * pelo usuário → tercina). [state]: de sectionState.
 */
inline int activeSubdiv(int state, bool mapCompoundPulse, int userSubdiv) {
    if (state == 1) return userSubdiv >= 2 ? 3 : 1;
    if (state == 2) return userSubdiv;
    return mapCompoundPulse ? 3 : userSubdiv;
}

/** Tempo 1 de entrada ou de saída de um trecho composto (a batida anterior está do outro lado da fronteira). */
inline bool isTurnDownbeat(int beatInBar, bool prevSection, bool curSection) {
    return beatInBar == 1 && prevSection != curSection;
}

/**
 * v7.6: compasso escolhido à mão só cancela a virada quando é DIFERENTE da fórmula principal do mapa. No S25 o botão
 * Compasso em 4/4 (igual ao mapa) desligava a virada.
 */
inline bool meterForced(bool userMeterOverride, int userNum, int userDen, int primaryNum, int primaryDen) {
    return userMeterOverride && (userNum != primaryNum || userDen != primaryDen);
}

// v7.6: Tempo 1 da virada com ACENTO DUPLO inconfundível ("ding-ding"): 1º golpe agudo e mais longo que o acento
// normal (1500 Hz / 42 ms) e um 2º golpe ainda mais agudo [kTurnEchoDelaySec] depois (antes da tercina seguinte
// até ~240 BPM com Sub 3).
constexpr float kTurnFreqHz = 2000.0f;
constexpr float kTurnLenSec = 0.060f;
constexpr float kTurnEchoFreqHz = 2600.0f;
constexpr float kTurnEchoLenSec = 0.040f;
constexpr float kTurnEchoDelaySec = 0.070f;
constexpr float kTurnGain = 0.95f;          // acento normal 0.75
// Tercinas do trecho composto com volume equilibrado (subdivisão comum 0.45; pulso 0.75)
constexpr float kSectionSubGain = 0.62f;

/**
 * v7.6.1: aviso prévio discreto no Tempo 1 do compasso ANTERIOR à entrada no trecho composto (c. 78 de Nothing Ever
 * Dies, antes do 12/8 do c. 79): o clique normal + um "tic" agudo e baixo [kPreCueDelaySec] depois. Só na entrada.
 */
inline bool isPreCueDownbeat(int beatInBar, bool curSection, bool nextBarSection) {
    return beatInBar == 1 && !curSection && nextBarSection;
}
constexpr float kPreCueFreqHz = 2600.0f;
constexpr float kPreCueLenSec = 0.030f;
constexpr float kPreCueGain = 0.45f;        // bem abaixo do acento duplo da virada (0.95)

/** Ganho de um tique: virada > pulso > tercina do trecho > subdivisão comum. */
inline float tickGain(bool turn, bool mainTick, bool sectionTriplet) {
    if (turn) return kTurnGain;
    if (mainTick) return 0.75f;
    return sectionTriplet ? kSectionSubGain : 0.45f;
}

}  // namespace compoundturn
}  // namespace stagereaper
