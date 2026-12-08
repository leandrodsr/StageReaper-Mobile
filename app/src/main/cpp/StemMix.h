#pragma once
// v7.2.1 Estúdio — mixer de stems (sem dependências do Android; testado em app/src/test/cpp/stemmix_test.cpp).
//
//  • Stems de reprodução: PCM s16le estéreo 48 kHz com EXATAMENTE os quadros do VS (mesmo playhead, mesmos 4 relógios).
//    No app eles vêm mapeados fora do heap (mmap); aqui só enxergamos ponteiros imutáveis publicados por um atômico.
//  • "Outros" já carrega o resíduo (VS − soma dos stems), então a soma dos stems a 100% É o VS, amostra por amostra.
//    Com todos a 100%, sem Mute/Solo, o callback nem usa os stems: lê o próprio VS (caminho bit-exato, limiter fora).
//  • Volume 0–150%, Mute e Solo por stem, atômicos; rampa de 10 ms em cada mudança (sem clique).
//  • Soft-limiter master em −1,0 dBFS (pico instantâneo, sem latência: não desloca o playhead) só na mistura.
//
// Thread de áudio: beginBlock(), active(), bitExact(), mixAt(), advance(), limit(). Nunca aloca nem trava.

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <memory>
#include <mutex>
#include <vector>

namespace studio {

constexpr int kMaxStems = 8;

/** Conjunto imutável de stems (todos com [frames] quadros estéreo). [owners] mantém a memória (mmap ou vetor) viva. */
struct StemSet {
    int count = 0;
    int frames = 0;
    const int16_t* data[kMaxStems] = {};
    std::vector<std::shared_ptr<const void>> owners;
};

/** Limiter de pico com ataque instantâneo e liberação suave; saída nunca passa de [ceiling]. Sem latência. */
class PeakLimiter {
public:
    static constexpr float kCeiling = 0.891250938f;  // −1,0 dBFS

    void setSampleRate(float sr) {
        const float s = std::max(8000.0f, sr);
        mRelease = std::exp(-1.0f / (0.08f * s));  // 80 ms
    }
    void reset() { mGain = 1.0f; }
    float gain() const { return mGain; }

    void process(float& l, float& r) {
        mGain = 1.0f - (1.0f - mGain) * mRelease;   // volta para 1 aos poucos
        const float peak = std::max(std::fabs(l), std::fabs(r));
        if (peak * mGain > kCeiling) mGain = kCeiling / peak;
        l *= mGain;
        r *= mGain;
        // Arredondamento de float: garante o teto
        l = std::max(-kCeiling, std::min(kCeiling, l));
        r = std::max(-kCeiling, std::min(kCeiling, r));
        if (!std::isfinite(l)) l = 0.0f;
        if (!std::isfinite(r)) r = 0.0f;
    }

private:
    float mGain = 1.0f;
    float mRelease = 0.99974f;
};

class StemBus {
public:
    static constexpr float kMaxGain = 1.5f;

    StemBus() {
        for (int i = 0; i < kMaxStems; ++i) {
            mGain[i].store(1.0f);
            mMute[i].store(false);
            mSolo[i].store(false);
            mCur[i] = 1.0f;
            mTarget[i] = 1.0f;
        }
    }
    ~StemBus() {
        delete mSet.exchange(nullptr);
    }
    StemBus(const StemBus&) = delete;
    StemBus& operator=(const StemBus&) = delete;

    // ---------------- Controle (UI/JNI) ----------------
    /** Publica um conjunto novo (ou nenhum). O anterior só é liberado depois de [kRetireMs], fora do áudio. */
    void publish(std::unique_ptr<StemSet> set) {
        std::lock_guard<std::mutex> lock(mControl);
        StemSet* next = set.release();
        StemSet* old = mSet.exchange(next, std::memory_order_acq_rel);
        const int64_t now = nowMs();
        if (old) mRetired.push_back({std::unique_ptr<StemSet>(old), now});
        collect(now);
    }
    void clear() { publish(nullptr); }
    void setEnabled(bool on) { mEnabled.store(on, std::memory_order_release); }
    void setGain(int i, float g) {
        if (i >= 0 && i < kMaxStems) mGain[i].store(std::max(0.0f, std::min(kMaxGain, g)), std::memory_order_release);
    }
    void setMute(int i, bool m) { if (i >= 0 && i < kMaxStems) mMute[i].store(m, std::memory_order_release); }
    void setSolo(int i, bool s) { if (i >= 0 && i < kMaxStems) mSolo[i].store(s, std::memory_order_release); }
    /** Volta ao padrão (100%, sem Mute/Solo) sem trocar o conjunto. */
    void resetMix() {
        for (int i = 0; i < kMaxStems; ++i) { setGain(i, 1.0f); setMute(i, false); setSolo(i, false); }
    }
    bool hasSet() const { return mSet.load(std::memory_order_acquire) != nullptr; }
    /** Retirados ainda presos (teste/diagnóstico). */
    size_t retiredCount() {
        std::lock_guard<std::mutex> lock(mControl);
        return mRetired.size();
    }
    void collectNow(int64_t nowMsOverride) {
        std::lock_guard<std::mutex> lock(mControl);
        collect(nowMsOverride);
    }

    // ---------------- Thread de áudio ----------------
    /** Uma vez por bloco: lê o conjunto, os alvos de ganho e decide o caminho (VS bit-exato × mistura). */
    void beginBlock(float sampleRate, int vsFrames) {
        if (sampleRate != mSr) {
            mSr = sampleRate;
            mLimiter.setSampleRate(sampleRate);
            mRampStep = 1.0f / std::max(1.0f, 0.010f * sampleRate);   // 10 ms de 0 a 100%
        }
        const StemSet* set = mEnabled.load(std::memory_order_acquire) ? mSet.load(std::memory_order_acquire) : nullptr;
        mBlockSet = (set && set->count > 0 && set->frames == vsFrames) ? set : nullptr;
        if (!mBlockSet) {
            mBlockBitExact = true;
            return;
        }
        bool anySolo = false;
        for (int i = 0; i < mBlockSet->count; ++i) anySolo = anySolo || mSolo[i].load(std::memory_order_acquire);
        bool unity = true;
        for (int i = 0; i < mBlockSet->count; ++i) {
            const bool audible = anySolo ? mSolo[i].load(std::memory_order_acquire) : !mMute[i].load(std::memory_order_acquire);
            mTarget[i] = audible ? mGain[i].load(std::memory_order_acquire) : 0.0f;
            unity = unity && mTarget[i] == 1.0f && mCur[i] == 1.0f;
        }
        if (unity && !mBlockBitExact) mLimiter.reset();
        mBlockBitExact = unity;
    }

    /** Stems ativos neste bloco (há conjunto válido e a chave está ligada)? */
    bool active() const { return mBlockSet != nullptr; }
    /** true = tocar o próprio VS (soma a 100% = VS; sem custo, sem limiter). */
    bool bitExact() const { return mBlockSet == nullptr || mBlockBitExact; }

    /** Mistura no quadro [frame] com os ganhos atuais (não avança a rampa). */
    void mixAt(int64_t frame, float& l, float& r) const {
        l = 0.0f;
        r = 0.0f;
        const StemSet* set = mBlockSet;
        if (!set || frame < 0 || frame >= set->frames) return;
        const size_t idx = static_cast<size_t>(frame) * 2;
        for (int i = 0; i < set->count; ++i) {
            const float g = mCur[i];
            if (g == 0.0f || !set->data[i]) continue;
            l += g * (set->data[i][idx] / 32768.0f);
            r += g * (set->data[i][idx + 1] / 32768.0f);
        }
    }

    /** Uma amostra de saída: aproxima os ganhos do alvo (rampa linear de 10 ms). */
    void advance() {
        const StemSet* set = mBlockSet;
        if (!set) return;
        for (int i = 0; i < set->count; ++i) {
            const float d = mTarget[i] - mCur[i];
            if (d == 0.0f) continue;
            mCur[i] = std::fabs(d) <= mRampStep ? mTarget[i] : mCur[i] + (d > 0 ? mRampStep : -mRampStep);
        }
    }

    void limit(float& l, float& r) { mLimiter.process(l, r); }
    float currentGain(int i) const { return (i >= 0 && i < kMaxStems) ? mCur[i] : 0.0f; }

private:
    static constexpr int64_t kRetireMs = 3000;
    struct Retired { std::unique_ptr<StemSet> set; int64_t atMs; };

    static int64_t nowMs() {
        return std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now().time_since_epoch()).count();
    }
    void collect(int64_t now) {
        mRetired.erase(std::remove_if(mRetired.begin(), mRetired.end(),
                                      [now](const Retired& r) { return now - r.atMs >= kRetireMs; }),
                       mRetired.end());
    }

    std::atomic<StemSet*> mSet{nullptr};
    std::atomic<bool> mEnabled{false};
    std::atomic<float> mGain[kMaxStems];
    std::atomic<bool> mMute[kMaxStems];
    std::atomic<bool> mSolo[kMaxStems];
    std::mutex mControl;
    std::vector<Retired> mRetired;

    // Estado da thread de áudio
    const StemSet* mBlockSet = nullptr;
    bool mBlockBitExact = true;
    float mCur[kMaxStems];
    float mTarget[kMaxStems];
    float mSr = 0.0f;
    float mRampStep = 1.0f / 480.0f;
    PeakLimiter mLimiter;
};

// ------------------------------------------------------------------------------------------------
// Geração (thread de trabalho): resíduo dobrado em "Outros"
// ------------------------------------------------------------------------------------------------

/** float [-1, 1] → s16 com arredondamento e saturação. */
inline int16_t toS16(float v) {
    const float c = std::max(-1.0f, std::min(1.0f, v));
    return static_cast<int16_t>(std::lrint(c * 32767.0f));
}

/**
 * Reescreve [other] (s16 estéreo intercalado, [samples] valores) como VS − soma dos outros stems, para que a soma de
 * TODOS seja o VS amostra por amostra. Devolve quantas amostras saturaram (precisariam de mais de 16 bits).
 */
inline int64_t foldResidual(const int16_t* vs, size_t samples, const std::vector<const int16_t*>& others, int16_t* other) {
    int64_t clipped = 0;
    for (size_t i = 0; i < samples; ++i) {
        int32_t sum = 0;
        for (const int16_t* s : others) sum += s[i];
        int32_t v = static_cast<int32_t>(vs[i]) - sum;
        if (v > 32767) { v = 32767; ++clipped; }
        if (v < -32768) { v = -32768; ++clipped; }
        other[i] = static_cast<int16_t>(v);
    }
    return clipped;
}

}  // namespace studio
