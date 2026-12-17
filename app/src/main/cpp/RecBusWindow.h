// V7.5 — janela legível do barramento VS/Click da gravação conduzida pela entrada (header puro, testado no host).
#pragma once
#include <cstddef>
#include <cstdint>

namespace stagereaper {

// O anel do barramento só é escrito enquanto há gravação: quadros anteriores ao 1º bloco de saída DESTE take
// ([validStart]) guardam o VS do take anterior (outra parte da música). Ler ali vazava esse trecho no WAV.
// Também recusa o que ainda não foi escrito ([end]) e a região que o callback de saída pode estar sobrescrevendo.
inline bool recBusReadable(double pos, int64_t validStart, int64_t end, size_t ringFrames, int64_t guardFrames) {
    if (validStart < 0 || !(pos >= 0.0)) return false;
    if (pos < static_cast<double>(validStart)) return false;
    const double oldest = static_cast<double>(end - static_cast<int64_t>(ringFrames) + guardFrames);
    return pos >= oldest && pos + 1.0 < static_cast<double>(end);
}

}  // namespace stagereaper
