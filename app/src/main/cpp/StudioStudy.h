#pragma once
// v7.2.2 Estúdio — ferramentas de estudo no motor (sem dependências do Android; testado em
// app/src/test/cpp/studystudy_test.cpp). Só o Estúdio usa; o Palco nunca chega aqui.
//
//  • Count-in: segura o playhead do VS parado enquanto toca N batidas de clique; na última amostra o VS parte
//    exatamente de onde estava (o clique termina no ponto de Play, nada é cortado nem pulado).
//  • Pitch shift: semitons −6…+6 aplicados pelo Signalsmith Stretch (fator de transposição) e pelo synth.

#include <algorithm>
#include <cmath>
#include <cstdint>

namespace studio {

constexpr int kMinPitchSemis = -6;
constexpr int kMaxPitchSemis = 6;

inline int clampSemis(int s) { return std::max(kMinPitchSemis, std::min(kMaxPitchSemis, s)); }

/** Fator de frequência do Signalsmith para [semis] semitons, compensando a saída fora de 48 kHz. */
inline float transposeFactor(int semis, float outRate) {
    return static_cast<float>(std::pow(2.0, clampSemis(semis) / 12.0) * 48000.0 / std::max(8000.0f, outRate));
}

/** Nota MIDI transposta (0–127) para o synth acompanhar o VS transposto. */
inline int transposeKey(int key, int semis) { return std::max(0, std::min(127, key + clampSemis(semis))); }

/** Clique do count-in (thread de áudio; sem alocação). */
class CountInClick {
public:
    static constexpr int kMaxBeats = 16;

    /** [beats] batidas de [beatSamples] amostras de saída cada; 0 = cancela. */
    void arm(int beats, double beatSamples) {
        mBeats = std::max(0, std::min(kMaxBeats, beats));
        mBeatSamples = std::max(1.0, beatSamples);
        mTotal = mBeats > 0 ? static_cast<int64_t>(std::llround(mBeats * mBeatSamples)) : 0;
        mPos = 0;
    }
    void setSampleRate(float sr) { mSr = std::max(8000.0f, sr); }
    bool active() const { return mPos < mTotal; }
    /** Batidas que ainda faltam (para a tela). */
    int beatsRemaining() const {
        if (!active()) return 0;
        return mBeats - static_cast<int>(static_cast<double>(mPos) / mBeatSamples);
    }

    /** Uma amostra: true enquanto o count-in segura o VS; [out] = clique (1ª batida acentuada). */
    bool pull(float& out) {
        out = 0.0f;
        if (!active()) return false;
        const double p = static_cast<double>(mPos);
        const int beat = static_cast<int>(p / mBeatSamples);
        const double inBeat = p - beat * mBeatSamples;
        const double t = inBeat / mSr;
        if (t < 0.035) {
            const double freq = beat == 0 ? 2000.0 : 1500.0;
            const double amp = beat == 0 ? 0.55 : 0.4;
            out = static_cast<float>(amp * std::exp(-t * 90.0) * std::sin(2.0 * 3.14159265358979 * freq * t));
        }
        ++mPos;
        return true;
    }

private:
    int mBeats = 0;
    double mBeatSamples = 1.0;
    int64_t mTotal = 0;
    int64_t mPos = 0;
    float mSr = 48000.0f;
};

}  // namespace studio
