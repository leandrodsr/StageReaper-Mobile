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

// Timbre do Tempo 1 da virada: entre o acento (1500 Hz) e um sino curto, um pouco mais longo que o acento.
constexpr float kTurnFreqHz = 1850.0f;
constexpr float kTurnLenSec = 0.050f;

}  // namespace compoundturn
}  // namespace stagereaper
