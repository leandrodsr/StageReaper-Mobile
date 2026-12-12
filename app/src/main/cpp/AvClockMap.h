#pragma once
// v7.3 (Aba Video) — mapeamento quadro -> instante (CLOCK_MONOTONIC) a partir de um par (posicao, instante) do
// AudioStream::getTimestamp do Oboe. Header puro: usado pelo motor e pelo teste nativo (avclock_test.cpp).
#include <cmath>
#include <cstdint>

namespace stagereaper {

// Instante (ns) do quadro `frame`, dado que o quadro `tsPos` passou pelo conversor em `tsNs`. -1 se invalido.
inline int64_t frameTimeNs(int64_t frame, int64_t tsPos, int64_t tsNs, int sampleRate) {
    if (sampleRate <= 0 || tsNs <= 0 || frame < 0) return -1;
    return tsNs + static_cast<int64_t>(std::llround(
        static_cast<double>(frame - tsPos) * 1e9 / static_cast<double>(sampleRate)));
}

}  // namespace stagereaper
