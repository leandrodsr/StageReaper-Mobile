#pragma once
// v7.0 Estúdio — time-stretch do VS sem alterar o tom (Signalsmith Stretch, MIT).
//
// Latência ZERO em relação ao playhead: como o PCM do VS inteiro está na RAM, o stretcher é alimentado
// ADIANTADO (outputSeek + leitura à frente). A amostra que sai agora corresponde exatamente ao `playhead`,
// então os 4 relógios do motor, o clique e o cursor não precisam de nenhuma compensação.
//
// Tudo aqui roda na thread de áudio, exceto o construtor/configure (feitos uma única vez fora dela).
// Depois do configure não há alocação: os vetores internos do Signalsmith só mudam de tamanho dentro
// da capacidade já reservada.

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

#include "signalsmith-stretch/signalsmith-stretch.h"
#include "StemMix.h"
#include "StudioStudy.h"

namespace studio {

class VsStretcher {
public:
    static constexpr int kChunk = 64;           // amostras de saída por chamada ao stretcher
    static constexpr int kMaxInput = 32768;     // entrada máxima por chamada (outputSeek a 0,5x cabe folgado)

    VsStretcher() : mStretch(0x5EA9E) {
        // Preset padrão (bloco 120 ms / intervalo 30 ms) com cálculo dividido entre chamadas: suaviza o pico de
        // CPU no callback. A latência extra não importa porque lemos à frente.
        mStretch.presetDefault(2, 48000.0f, true);
        for (auto& v : mIn) v.assign(kMaxInput, 0.0f);
        for (auto& v : mOut) v.assign(kChunk, 0.0f);
        mFifo.assign(kChunk * 2, 0.0f);
    }

    /** Invalida a posição (próxima amostra refaz o outputSeek). Thread de áudio. */
    void invalidate() { mValid = false; }

    /**
     * Uma amostra estéreo do VS esticado, alinhada ao [playhead] (frames 48 kHz da linha do tempo original).
     * [step] = frames de origem consumidos por amostra de saída (taxa de estudo × 48000/sr).
     * [outRate] = taxa de saída do stream (ajusta o tom quando o aparelho não roda a 48 kHz).
     */
    void pull(const int16_t* data, int channels, int totalFrames, double playhead, double step, float outRate,
              float& outL, float& outR, const StemBus* stems = nullptr, int semis = 0) {
        // v7.2.1: a fonte pode ser o VS ou a mistura de stems; trocar de fonte refaz o seek (sem misturar as duas)
        if (stems != mStems) {
            mStems = stems;
            mValid = false;
        }
        if (outRate != mOutRate) {
            mOutRate = outRate;
            // Mantém a altura real (Hz) quando a saída não é 48 kHz: frequência por amostra × 48000/sr
            mStretch.setTransposeFactor(transposeFactor(mSemis, outRate));
            mValid = false;
        }
        if (semis != mSemis) {
            // v7.2.2: transposição em semitons (o tempo não muda; sem reposicionar)
            mSemis = semis;
            mStretch.setTransposeFactor(transposeFactor(mSemis, mOutRate));
        }
        if (!mValid || std::fabs(playhead - mExpectedPlayhead) > 1.0 + step) {
            reseek(data, channels, totalFrames, playhead, step);
        }
        if (mFifoPos >= mFifoLen) {
            produceChunk(data, channels, totalFrames, step);
        }
        outL = mFifo[static_cast<size_t>(mFifoPos) * 2];
        outR = mFifo[static_cast<size_t>(mFifoPos) * 2 + 1];
        ++mFifoPos;
        mExpectedPlayhead = playhead + step;
    }

private:
    struct Planar {
        float* ptr[2];
        float* operator[](int c) const { return ptr[c]; }
    };

    void readSource(const int16_t* data, int channels, int totalFrames, int64_t start, int count) {
        const int ch = std::max(1, channels);
        for (int i = 0; i < count; ++i) {
            const int64_t f = start + i;
            float l = 0.0f, r = 0.0f;
            if (mStems && f >= 0 && f < totalFrames) {
                mStems->mixAt(f, l, r);
            } else if (data && f >= 0 && f < totalFrames) {
                const size_t idx = static_cast<size_t>(f) * static_cast<size_t>(ch);
                l = data[idx] / 32768.0f;
                r = (ch > 1) ? data[idx + 1] / 32768.0f : l;
            }
            mIn[0][static_cast<size_t>(i)] = l;
            mIn[1][static_cast<size_t>(i)] = r;
        }
    }

    void reseek(const int16_t* data, int channels, int totalFrames, double playhead, double step) {
        const int64_t start = static_cast<int64_t>(std::floor(playhead));
        int len = mStretch.outputSeekLength(static_cast<float>(step));
        len = std::max(1, std::min(len, kMaxInput));
        readSource(data, channels, totalFrames, start, len);
        Planar in{{mIn[0].data(), mIn[1].data()}};
        mStretch.outputSeek(in, len);
        mSrcReadPos = start + len;
        mInFrac = playhead - static_cast<double>(start);
        mFifoPos = mFifoLen = 0;
        mValid = true;
    }

    void produceChunk(const int16_t* data, int channels, int totalFrames, double step) {
        const double exact = kChunk * step + mInFrac;
        int nIn = static_cast<int>(std::floor(exact));
        mInFrac = exact - nIn;
        nIn = std::max(0, std::min(nIn, kMaxInput));
        readSource(data, channels, totalFrames, mSrcReadPos, nIn);
        Planar in{{mIn[0].data(), mIn[1].data()}};
        Planar out{{mOut[0].data(), mOut[1].data()}};
        mStretch.process(in, nIn, out, kChunk);
        mSrcReadPos += nIn;
        for (int i = 0; i < kChunk; ++i) {
            mFifo[static_cast<size_t>(i) * 2] = mOut[0][static_cast<size_t>(i)];
            mFifo[static_cast<size_t>(i) * 2 + 1] = mOut[1][static_cast<size_t>(i)];
        }
        mFifoPos = 0;
        mFifoLen = kChunk;
    }

    signalsmith::stretch::SignalsmithStretch<float> mStretch;
    std::vector<float> mIn[2];
    std::vector<float> mOut[2];
    std::vector<float> mFifo;
    int mFifoPos = 0;
    int mFifoLen = 0;
    int64_t mSrcReadPos = 0;
    double mInFrac = 0.0;
    double mExpectedPlayhead = -1.0e12;
    float mOutRate = 48000.0f;
    bool mValid = false;
    const StemBus* mStems = nullptr;
    int mSemis = 0;
};

}  // namespace studio
