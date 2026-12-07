// V6.8 — cache KV do MuScriptor fora do heap Java.
//
// Layout [blocks = L·2·H][cap][row = Dh·2 bytes] em fp16. Até a v6.7 o cache era um ByteBuffer.allocateDirect, que no
// Android mora no heap gerenciado (limite de 512 MB com largeHeap) — o large pedia 261.881.875 bytes e caía para o
// Basic Pitch. Aqui ele vive em memória nativa (calloc), zerado, e cresce copiando só as posições já preenchidas.
// Funções puras (sem JNI) para poderem ser testadas no host.
#pragma once

#include <atomic>
#include <cstdint>
#include <cstdlib>
#include <cstring>

namespace stagereaper::mukv {

inline std::atomic<int64_t>& liveBytes() {
    static std::atomic<int64_t> v{0};
    return v;
}
inline std::atomic<int64_t>& peakBytes() {
    static std::atomic<int64_t> v{0};
    return v;
}

/** Bloco zerado de [bytes] (nullptr se faltar memória). O tamanho fica num cabeçalho para o free contabilizar. */
inline uint8_t* alloc(int64_t bytes) {
    if (bytes <= 0) return nullptr;
    auto* raw = static_cast<uint8_t*>(std::calloc(1, static_cast<size_t>(bytes) + 16));
    if (raw == nullptr) return nullptr;
    std::memcpy(raw, &bytes, sizeof(bytes));
    const int64_t now = liveBytes().fetch_add(bytes) + bytes;
    int64_t peak = peakBytes().load();
    while (now > peak && !peakBytes().compare_exchange_weak(peak, now)) {}
    return raw + 16;
}

inline void release(uint8_t* p) {
    if (p == nullptr) return;
    uint8_t* raw = p - 16;
    int64_t bytes = 0;
    std::memcpy(&bytes, raw, sizeof(bytes));
    liveBytes().fetch_sub(bytes);
    std::free(raw);
}

/** Novo cache [blocks][newCap][row] com as [keep] primeiras posições de cada bloco copiadas de [old] (cap [oldCap]). */
inline uint8_t* grow(const uint8_t* old, int64_t blocks, int64_t oldCap, int64_t newCap, int64_t keep, int64_t rowBytes) {
    if (blocks <= 0 || newCap <= 0 || rowBytes <= 0 || keep < 0 || keep > oldCap || keep > newCap) return nullptr;
    uint8_t* nb = alloc(blocks * newCap * rowBytes);
    if (nb == nullptr) return nullptr;
    if (old != nullptr && keep > 0) {
        for (int64_t b = 0; b < blocks; ++b)
            std::memcpy(nb + b * newCap * rowBytes, old + b * oldCap * rowBytes, static_cast<size_t>(keep * rowBytes));
    }
    return nb;
}

/** Copia kv_new [blocks][t][row] para as posições [s, s+t) do cache [blocks][cap][row]. */
inline bool append(uint8_t* cache, int64_t cacheBytes, const uint8_t* src, int64_t srcBytes, int64_t blocks, int64_t cap,
                   int64_t t, int64_t s, int64_t rowBytes) {
    if (cache == nullptr || src == nullptr || blocks <= 0 || t <= 0 || s < 0 || s + t > cap || rowBytes <= 0) return false;
    if (cacheBytes < blocks * cap * rowBytes || srcBytes < blocks * t * rowBytes) return false;
    for (int64_t b = 0; b < blocks; ++b)
        std::memcpy(cache + (b * cap + s) * rowBytes, src + b * t * rowBytes, static_cast<size_t>(t * rowBytes));
    return true;
}

}  // namespace stagereaper::mukv
