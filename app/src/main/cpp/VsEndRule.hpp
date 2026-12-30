#pragma once
// v7.8b-2 — quando o VS chegar ao fim conta como FIM NATURAL da música (regra pura, testada no host).
// O contador só anda no callback e só aqui: stop, troca de faixa e erro nunca passam por este ponto.

namespace stagereaper {
namespace vsend {

/** Trecho mínimo tocado de forma contínua até o fim (0,5 s): arrastar a barra até o fim é seek, não fim de música. */
constexpr double kMinRunFrames = 24000.0;

/**
 * @param hasPcm    false = transporte silencioso do Estúdio (SYNTH sem VS): não é música do Setlist terminando.
 * @param runFrames quadros de origem tocados desde o último salto (seek, loop, carga ou contagem).
 */
inline bool isNaturalEnd(bool hasPcm, double runFrames, int totalFrames) {
    if (!hasPcm || totalFrames <= 1) return false;
    const double half = 0.5 * static_cast<double>(totalFrames - 1);  // VS mais curto que 1 s
    return runFrames >= (half < kMinRunFrames ? half : kMinRunFrames);
}

/** Fim do loop dentro da faixa: com o loop indo até o último quadro, ele volta em vez de a música terminar. */
inline double loopEnd(double requestedEndFrame, int totalFrames) {
    const double last = static_cast<double>(totalFrames - 1);
    return requestedEndFrame > last ? last : requestedEndFrame;
}

}  // namespace vsend
}  // namespace stagereaper
