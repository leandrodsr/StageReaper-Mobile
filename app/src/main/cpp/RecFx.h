// v7.1 (Frente 3) — cadeia exclusiva da GRAVAÇÃO (WAV e áudio do vídeo).
//
//  • Áudio Puro (padrão): a entrada da interface vai para o arquivo sem ganho, EQ, dinâmica, reverb ou limiter
//    (bit-exato quando VS/Click não estão na gravação).
//  • Áudio Mixado: a entrada já processada pela cadeia do Mixer (ganho, EQ de 3 bandas, HPF/gate/compressor — o mesmo
//    som da v7.0) + Reverb/Sala (Freeverb: 8 combs + 4 allpass por canal) → soma com VS/Click → Limiter de segurança
//    −1 dBFS com envelope (ataque ~1 ms, release ~80 ms) e teto garantido.
//
// Nada daqui volta ao fone/interface: o monitor e o afinador continuam lendo a cadeia do Mixer.
// Tudo é pré-alocado no construtor (capacidade para até 96 kHz): o callback de áudio não aloca nem trava.
#pragma once

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <vector>

namespace stagereaper {

enum RecMode : int { REC_MODE_PURE = 0, REC_MODE_MIXED = 1 };

/** float → int16 na mesma escala da entrada (x/32768): o modo Puro devolve exatamente a amostra da interface. */
inline int16_t recFloatToInt16Exact(float s) {
    const float v = std::lrintf(s * 32768.0f);
    return static_cast<int16_t>(std::min(32767.0f, std::max(-32768.0f, v)));
}

class RecReverb {
public:
    static constexpr int kCombs = 8;
    static constexpr int kAllpass = 4;
    static constexpr int kMaxRate = 96000;

    RecReverb() {
        for (int c = 0; c < 2; ++c) {
            for (int i = 0; i < kCombs; ++i) mComb[c][i].assign(cap(kCombTuning[i] + (c ? kSpread : 0)), 0.0f);
            for (int i = 0; i < kAllpass; ++i) mAp[c][i].assign(cap(kApTuning[i] + (c ? kSpread : 0)), 0.0f);
        }
        setRate(48000);
    }

    /** Só ajusta comprimentos (≤ capacidade); seguro no callback. */
    void setRate(int sampleRate) {
        const int sr = std::clamp(sampleRate, 8000, kMaxRate);
        if (sr == mRate) return;
        mRate = sr;
        const double k = sr / 44100.0;
        for (int c = 0; c < 2; ++c) {
            for (int i = 0; i < kCombs; ++i)
                mCombLen[c][i] = std::clamp(static_cast<int>((kCombTuning[i] + (c ? kSpread : 0)) * k), 1, static_cast<int>(mComb[c][i].size()));
            for (int i = 0; i < kAllpass; ++i)
                mApLen[c][i] = std::clamp(static_cast<int>((kApTuning[i] + (c ? kSpread : 0)) * k), 1, static_cast<int>(mAp[c][i].size()));
        }
        reset();
    }

    void reset() {
        for (int c = 0; c < 2; ++c) {
            for (auto& b : mComb[c]) std::fill(b.begin(), b.end(), 0.0f);
            for (auto& b : mAp[c]) std::fill(b.begin(), b.end(), 0.0f);
            mCombPos[c].fill(0);
            mApPos[c].fill(0);
            mFilt[c].fill(0.0f);
        }
    }

    /** [mix] 0–1 (molhado), [room] 0–1 (tamanho da sala). */
    void process(float& l, float& r, float mix, float room) {
        mix = std::clamp(mix, 0.0f, 1.0f);
        if (mix <= 0.0f) return;
        const float feedback = 0.70f + 0.28f * std::clamp(room, 0.0f, 1.0f);
        const float damp = 0.4f;
        const float in = (l + r) * 0.015f;  // ganho fixo do Freeverb
        float out[2] = {0.0f, 0.0f};
        for (int c = 0; c < 2; ++c) {
            float acc = 0.0f;
            for (int i = 0; i < kCombs; ++i) {
                auto& buf = mComb[c][i];
                int& p = mCombPos[c][i];
                const float y = buf[static_cast<size_t>(p)];
                mFilt[c][i] = y * (1.0f - damp) + mFilt[c][i] * damp;
                buf[static_cast<size_t>(p)] = in + mFilt[c][i] * feedback;
                if (++p >= mCombLen[c][i]) p = 0;
                acc += y;
            }
            for (int i = 0; i < kAllpass; ++i) {
                auto& buf = mAp[c][i];
                int& p = mApPos[c][i];
                const float b = buf[static_cast<size_t>(p)];
                const float y = -acc + b;
                buf[static_cast<size_t>(p)] = acc + b * 0.5f;
                if (++p >= mApLen[c][i]) p = 0;
                acc = y;
            }
            out[c] = acc;
        }
        const float wet = mix * 3.0f;  // escala do Freeverb (wet = 3 × mix)
        const float dry = 1.0f - 0.5f * mix;
        l = l * dry + out[0] * wet;
        r = r * dry + out[1] * wet;
        if (!std::isfinite(l)) l = 0.0f;
        if (!std::isfinite(r)) r = 0.0f;
    }

private:
    static constexpr int kSpread = 23;
    static constexpr std::array<int, kCombs> kCombTuning{1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
    static constexpr std::array<int, kAllpass> kApTuning{556, 441, 341, 225};
    static size_t cap(int tuning44) { return static_cast<size_t>(std::ceil(tuning44 * (kMaxRate / 44100.0))) + 1; }

    int mRate = 0;
    std::array<std::array<std::vector<float>, kCombs>, 2> mComb{};
    std::array<std::array<std::vector<float>, kAllpass>, 2> mAp{};
    std::array<std::array<int, kCombs>, 2> mCombLen{};
    std::array<std::array<int, kAllpass>, 2> mApLen{};
    std::array<std::array<int, kCombs>, 2> mCombPos{};
    std::array<std::array<int, kAllpass>, 2> mApPos{};
    std::array<std::array<float, kCombs>, 2> mFilt{};
};

/** Limiter de pico com envelope (sem lookahead) e teto garantido em −1 dBFS. */
class RecLimiter {
public:
    static constexpr float kCeiling = 0.891250938f;  // −1 dBFS

    void setRate(int sampleRate) {
        const float sr = static_cast<float>(std::clamp(sampleRate, 8000, 192000));
        mAttack = 1.0f - std::exp(-1.0f / (0.001f * sr));
        mRelease = 1.0f - std::exp(-1.0f / (0.080f * sr));
    }
    void reset() { mGain = 1.0f; }

    void process(float& l, float& r) {
        const float peak = std::max(std::abs(l), std::abs(r));
        const float target = peak > kCeiling ? kCeiling / peak : 1.0f;
        mGain += (target - mGain) * (target < mGain ? mAttack : mRelease);
        l *= mGain;
        r *= mGain;
        // teto absoluto (o envelope sem lookahead pode deixar 1 ms de pico passar)
        l = std::clamp(l, -kCeiling, kCeiling);
        r = std::clamp(r, -kCeiling, kCeiling);
        if (!std::isfinite(l)) l = 0.0f;
        if (!std::isfinite(r)) r = 0.0f;
    }
    float gain() const { return mGain; }

private:
    float mGain = 1.0f;
    float mAttack = 0.02f;
    float mRelease = 0.0003f;
};

/** Cadeia da gravação: decide o que vai para o arquivo; nunca mexe no que vai para o fone. */
class RecChain {
public:
    void setRate(int sampleRate) {
        if (sampleRate == mRate) return;
        mRate = sampleRate;
        mReverb.setRate(sampleRate);
        mLimiter.setRate(sampleRate);
    }
    void reset() { mReverb.reset(); mLimiter.reset(); }

    /**
     * [rawL/rawR]: entrada da interface antes de qualquer processamento; [procL/procR]: depois da cadeia do Mixer;
     * [busL/busR]: VS/Click que soaram (0 se fora da gravação). Saída em float [-1, 1].
     */
    void frame(int mode, float rawL, float rawR, float procL, float procR, float busL, float busR,
               float reverbMix, float room, float& outL, float& outR) {
        // NaN/Inf (driver USB com defeito, cabo solto) viram silêncio antes de entrar no estado do reverb/limiter
        auto fin = [](float v) { return std::isfinite(v) ? v : 0.0f; };
        rawL = fin(rawL); rawR = fin(rawR); procL = fin(procL); procR = fin(procR); busL = fin(busL); busR = fin(busR);
        if (mode == REC_MODE_MIXED) {
            float l = procL, r = procR;
            mReverb.process(l, r, reverbMix, room);
            l += busL;
            r += busR;
            mLimiter.process(l, r);
            outL = l;
            outR = r;
        } else {
            outL = std::clamp(rawL + busL, -1.0f, 1.0f);
            outR = std::clamp(rawR + busR, -1.0f, 1.0f);
        }
    }

private:
    int mRate = 0;
    RecReverb mReverb;
    RecLimiter mLimiter;
};

}  // namespace stagereaper
