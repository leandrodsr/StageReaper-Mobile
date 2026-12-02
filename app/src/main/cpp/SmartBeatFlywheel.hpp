#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <numeric>
#include <vector>

namespace stagereaper {

// Modo de operacao do BeatMap:
// 0 = LOCKED_GRID (padrao: grade sample-accurate travada no BPM global e Tempo 1)
// 1 = VARIABLE_MAP (mapa ancorado para musicas com rubato/accelerando ou edicao manual)
enum class BeatMapLockMode : int {
    LOCKED_GRID = 0,
    VARIABLE_MAP = 1
};

// Como o compasso composto 6/8 deve pulsar no clique:
// 0 = AUTO (segue o mapa/deteccao)
// 1 = TWO_DOTTED (2 pulsos de seminima pontuada por compasso: 1 - 2)
// 2 = SIX_EIGHTHS (6 colcheias por compasso: 1 - 2 - 3 - 4 - 5 - 6)
enum class CompoundSixEightFeel : int {
    AUTO = 0,
    TWO_DOTTED = 1,
    SIX_EIGHTHS = 2
};

struct VsBeatMap {
    std::vector<int64_t> beatSamples;       // Posicao exata de cada batida em samples (48 kHz)
    std::vector<float> localBpms;           // BPM instantaneo em cada batida
    std::vector<int> barNumbers;            // Numero do compasso (1-based) para cada batida
    std::vector<int> beatInBars;            // Tempo dentro do compasso ativo (1..numerador)
    std::vector<int> timeSigNumerators;     // Numerador do compasso ativo nesta batida (4, 3, 6, 5...)
    std::vector<int> timeSigDenominators;   // Denominador do compasso ativo nesta batida (4 ou 8)
    std::vector<int> localSubdivisions;     // Subdivisao ativa nesta batida (1, 2, 3, 4)

    float primaryBpm = 120.0f;              // BPM predominante com precisao decimal
    int64_t firstBeatSample = 0;            // Frame 48 kHz do primeiro tempo valido (downbeat de referencia)
    int detectedSubdivision = 1;            // Subdivisao predominante: 1=seminima, 2=colcheia, 3=tercina, 4=semicolcheia
    int primaryTimeSigNumerator = 4;        // Numerador predominante da musica
    int primaryTimeSigDenominator = 4;      // Denominador predominante da musica
    int lockMode = static_cast<int>(BeatMapLockMode::LOCKED_GRID);
    int compoundSixEightFeel = static_cast<int>(CompoundSixEightFeel::TWO_DOTTED);
    float regularityScore = 1.0f;           // 0.0..1.0 (1.0 = pulso perfeitamente regular)
    float intervalOutlierRatio = 0.0f;      // Fracao de intervalos que fugiram > 12% da mediana
    bool isUserVerified = false;            // Verdadeiro apos conferencia/ajuste manual do musico
    bool hasMeterChanges = false;           // Verdadeiro se houver mudanca de compasso no meio da musica
    bool hasSubdivisionChanges = false;     // Verdadeiro se houver mudanca de subdivisao no meio da musica
    bool rhythmicConfidenceHigh = true;     // Falso se ataque for fraco OU intervalos forem irregulares
    bool valid = false;

    void clear() {
        beatSamples.clear();
        localBpms.clear();
        barNumbers.clear();
        beatInBars.clear();
        timeSigNumerators.clear();
        timeSigDenominators.clear();
        localSubdivisions.clear();
        primaryBpm = 120.0f;
        firstBeatSample = 0;
        detectedSubdivision = 1;
        primaryTimeSigNumerator = 4;
        primaryTimeSigDenominator = 4;
        lockMode = static_cast<int>(BeatMapLockMode::LOCKED_GRID);
        compoundSixEightFeel = static_cast<int>(CompoundSixEightFeel::TWO_DOTTED);
        regularityScore = 1.0f;
        intervalOutlierRatio = 0.0f;
        isUserVerified = false;
        hasMeterChanges = false;
        hasSubdivisionChanges = false;
        rhythmicConfidenceHigh = true;
        valid = false;
    }
};

class SmartBeatFlywheel {
public:
    static constexpr double kPi = 3.14159265358979323846;
    static constexpr double kSampleRate = 48000.0;
    static constexpr int kHopSize = 240;                       // 5 ms por hop a 48 kHz
    static constexpr double kEnvRate = kSampleRate / kHopSize; // 200 Hz
    static constexpr int kRingHops = 640;                      // Janela deslizante de 3.2 s

    SmartBeatFlywheel() {
        initFilters();
        resetLiveState(120.0f);
    }

    void resetLiveState(float initialBpm = 120.0f) {
        initFilters();
        for (auto& band : mBandHistory) {
            band.fill(0.0f);
        }
        mHistPtr = 0;
        mFluxEma = 0.0f;
        mMelodicPrevLogE = 0.0f;
        mMelodicEma = 0.0f;
        mFluxRing.fill(0.0f);
        mRingPtr = 0;
        mRingFilled = 0;
        mHopCounter = 0;
        mLastEvalHop = 0;
        mSamplesInHop = 0;
        mBandSqAccum.fill(0.0);
        mMelodicSqAccum = 0.0;

        const float clamped = std::clamp(initialBpm, 30.0f, 300.0f);
        mLockedBpm.store(clamped, std::memory_order_relaxed);
        mIsLocked.store(false, std::memory_order_relaxed);
        mCoasting.store(false, std::memory_order_relaxed);
        mLiveConfidence.store(0.0f, std::memory_order_relaxed);
        mCandidateBpm = 0.0f;
        mCandidateHits = 0;
        mPhaseCorrectionSamples.store(0.0, std::memory_order_relaxed);
        mExpectedBeatSample = 0;
        mBeatPeriodSamples = static_cast<int64_t>(std::llround((60.0 / clamped) * kSampleRate));
        mTotalLiveSamples = 0;
    }

    void forceLockBpm(float bpm) {
        const float clamped = std::clamp(bpm, 30.0f, 300.0f);
        mLockedBpm.store(clamped, std::memory_order_relaxed);
        mIsLocked.store(true, std::memory_order_relaxed);
        mCoasting.store(false, std::memory_order_relaxed);
        mLiveConfidence.store(1.0f, std::memory_order_relaxed);
        mCandidateBpm = 0.0f;
        mCandidateHits = 0;
        mLockEpoch.fetch_add(1, std::memory_order_relaxed);
        mPhaseCorrectionSamples.store(0.0, std::memory_order_relaxed);
        mBeatPeriodSamples = static_cast<int64_t>(std::llround((60.0 / clamped) * kSampleRate));
        mExpectedBeatSample = mTotalLiveSamples;
    }

    float getLiveBpm() const {
        return mLockedBpm.load(std::memory_order_relaxed);
    }

    bool isLiveLocked() const {
        return mIsLocked.load(std::memory_order_relaxed);
    }

    bool isCoasting() const {
        return mCoasting.load(std::memory_order_relaxed);
    }

    float getLiveConfidence() const {
        return mLiveConfidence.load(std::memory_order_relaxed);
    }

    uint32_t getLockEpoch() const {
        return mLockEpoch.load(std::memory_order_relaxed);
    }

    int64_t consumePhaseCorrectionSamples() {
        const double corr = mPhaseCorrectionSamples.exchange(0.0, std::memory_order_relaxed);
        return static_cast<int64_t>(std::llround(corr));
    }

    void processLiveMonoFrames(const float* mono, int numFrames) noexcept {
        if (!mono || numFrames <= 0) return;

        for (int i = 0; i < numFrames; ++i) {
            const double x = static_cast<double>(mono[i]);
            const double y0 = mBiquads[0].process(x);
            const double y1 = mBiquads[1].process(x);
            const double y2 = mBiquads[2].process(x);
            const double y3 = mBiquads[3].process(x);
            const double ym = mMelodicBiquad.process(x);

            mBandSqAccum[0] += y0 * y0;
            mBandSqAccum[1] += y1 * y1;
            mBandSqAccum[2] += y2 * y2;
            mBandSqAccum[3] += y3 * y3;
            mMelodicSqAccum += ym * ym;
            mSamplesInHop++;
            mTotalLiveSamples++;

            if (mSamplesInHop >= kHopSize) {
                finalizeLiveHop();
                mSamplesInHop = 0;
                mBandSqAccum.fill(0.0);
                mMelodicSqAccum = 0.0;
            }
        }
    }

    // Analisador Offline em 3 Passadas (0% a 100% do VS):
    // Passada 1: Varredura completa (pulando silencio inicial) combinando 4 bandas percussivas + motor melodico/suave
    // Passada 2: Prova real de BPM cruzando histograma global multi-lag + janelas para eliminar erro 2x / 0.5x
    // Passada 3: Formula de compasso (4/4, 3/4, 6/8, 5/4) e alinhamento exato do Tempo 1 (Downbeat / Ponto Zero)
    static VsBeatMap analyzeVsPcm(const float* interleavedData,
                                  int64_t totalFrames,
                                  int numChannels,
                                  double sampleRate = kSampleRate,
                                  bool forceVariableMap = false,
                                  int sixEightFeelPref = static_cast<int>(CompoundSixEightFeel::TWO_DOTTED)) {
        VsBeatMap result;
        result.lockMode = forceVariableMap
            ? static_cast<int>(BeatMapLockMode::VARIABLE_MAP)
            : static_cast<int>(BeatMapLockMode::LOCKED_GRID);
        result.compoundSixEightFeel = (sixEightFeelPref == static_cast<int>(CompoundSixEightFeel::SIX_EIGHTHS))
            ? static_cast<int>(CompoundSixEightFeel::SIX_EIGHTHS)
            : static_cast<int>(CompoundSixEightFeel::TWO_DOTTED);

        if (!interleavedData || numChannels <= 0 || sampleRate <= 8000.0) {
            return result;
        }
        if (totalFrames < static_cast<int64_t>(sampleRate * 2.5)) {
            return result;
        }

        // =====================================================================
        // PASSADA 1: Varredura completa (0% a 100%) - Percussivo + Melodico
        // =====================================================================
        const int hopSize = std::max(64, static_cast<int>(std::llround(sampleRate * 0.005))); // 5 ms
        const double envRate = sampleRate / static_cast<double>(hopSize);

        Biquad filters[4];
        setupBiquadBank(filters, sampleRate);
        Biquad melodicFilter;
        makeBandpass(melodicFilter, 320.0, 0.85, sampleRate);

        const int64_t hopCount = (totalFrames + hopSize - 1) / hopSize;
        std::array<std::vector<float>, 4> bandOnset;
        for (int b = 0; b < 4; ++b) {
            bandOnset[b].assign(static_cast<size_t>(hopCount), 0.0f);
        }
        std::vector<float> melodicOnset(static_cast<size_t>(hopCount), 0.0f);
        std::vector<float> onset(static_cast<size_t>(hopCount), 0.0f);
        std::vector<float> anchorOnset(static_cast<size_t>(hopCount), 0.0f);

        std::array<std::array<float, 8>, 4> hist{};
        int hPtr = 0;
        float fluxEma = 0.0f;
        float anchorEma = 0.0f;
        float melodicPrevLogE = 0.0f;
        float melodicEma = 0.0f;

        // Pesos calibrados para ataque transiente sem mascaramento por guitarra com drive/pratos
        constexpr float kWeights[4] = {1.40f, 1.32f, 1.12f, 0.68f};
        constexpr float kAnchorWeights[4] = {0.50f, 1.48f, 1.38f, 0.95f};

        int64_t firstAudibleHop = -1;
        int64_t lastAudibleHop = hopCount - 1;

        for (int64_t h = 0; h < hopCount; ++h) {
            const int64_t s0 = h * hopSize;
            const int64_t s1 = std::min<int64_t>(totalFrames, s0 + hopSize);
            const int64_t len = s1 - s0;
            if (len <= 0) break;

            double sq[4] = {0.0, 0.0, 0.0, 0.0};
            double melodicSq = 0.0;
            double totalSq = 0.0;
            for (int64_t f = s0; f < s1; ++f) {
                double m = 0.0;
                const int64_t base = f * numChannels;
                for (int c = 0; c < numChannels; ++c) {
                    m += static_cast<double>(interleavedData[base + c]);
                }
                m /= static_cast<double>(numChannels);
                totalSq += m * m;

                for (int b = 0; b < 4; ++b) {
                    const double y = filters[b].process(m);
                    sq[b] += y * y;
                }
                const double ym = melodicFilter.process(m);
                melodicSq += ym * ym;
            }

            const float rmsAll = static_cast<float>(std::sqrt(totalSq / static_cast<double>(len)));
            if (rmsAll > 0.0022f) {
                if (firstAudibleHop < 0) firstAudibleHop = h;
                lastAudibleHop = h;
            }

            float percFlux = 0.0f;
            float anchorFlux = 0.0f;
            for (int b = 0; b < 4; ++b) {
                const float rms = static_cast<float>(std::sqrt(sq[b] / static_cast<double>(len)));
                const float logE = std::log1p(25.0f * rms);
                hist[b][hPtr] = logE;

                float min7 = hist[b][0];
                for (int k = 1; k < 8; ++k) {
                    min7 = std::min(min7, hist[b][k]);
                }
                const float prevE = hist[b][(hPtr + 7) % 8];

                const float rise = std::max(0.0f, logE - min7);
                const float slope = std::max(0.0f, logE - prevE);
                // Prioriza derivada rapida do transiente (slope) para cravar a cabeca do ataque
                const float bVal = 0.52f * rise + 0.48f * slope;

                bandOnset[b][static_cast<size_t>(h)] = bVal;
                percFlux += kWeights[b] * bVal;
                anchorFlux += kAnchorWeights[b] * bVal;
            }
            hPtr = (hPtr + 1) % 8;

            // Motor Melodico/Suave: detecta trocas de acorde/dedilhado/voz quando percussao esta ausente
            const float melRms = static_cast<float>(std::sqrt(melodicSq / static_cast<double>(len)));
            const float melLogE = std::log1p(22.0f * melRms);
            const float melDelta = std::abs(melLogE - melodicPrevLogE);
            melodicPrevLogE = melLogE;
            melodicEma = 0.90f * melodicEma + 0.10f * melLogE;
            const float melFlux = (melLogE > melodicEma * 0.85f)
                ? std::max(0.0f, melDelta - 0.12f * melodicEma)
                : 0.0f;
            melodicOnset[static_cast<size_t>(h)] = melFlux;

            fluxEma = 0.92f * fluxEma + 0.08f * percFlux;
            anchorEma = 0.92f * anchorEma + 0.08f * anchorFlux;
            const float cleanPerc = std::max(0.0f, percFlux - 0.85f * fluxEma);
            const float cleanAnchor = std::max(0.0f, anchorFlux - 0.85f * anchorEma);

            // Combina ataque percussivo com suporte melodico em intros limpas/voz
            onset[static_cast<size_t>(h)] = std::max(cleanPerc, 0.68f * cleanPerc + 0.55f * melFlux);
            anchorOnset[static_cast<size_t>(h)] = std::max(cleanAnchor, 0.65f * cleanAnchor + 0.50f * melFlux);
        }

        float maxOnset = 0.0f;
        float maxAnchor = 0.0f;
        for (int64_t h = 0; h < hopCount; ++h) {
            maxOnset = std::max(maxOnset, onset[static_cast<size_t>(h)]);
            maxAnchor = std::max(maxAnchor, anchorOnset[static_cast<size_t>(h)]);
        }
        if (maxOnset <= 1e-6f) return result;
        for (int64_t h = 0; h < hopCount; ++h) {
            onset[static_cast<size_t>(h)] /= maxOnset;
            if (maxAnchor > 1e-6f) {
                anchorOnset[static_cast<size_t>(h)] /= maxAnchor;
            }
        }

        // =====================================================================
        // PASSADA 2: Prova Real de BPM (Anti-Dobro / Anti-Metade 2x vs 0.5x)
        // =====================================================================
        const int minLag = static_cast<int>(std::floor(envRate * 60.0 / 210.0));
        const int maxLag = static_cast<int>(std::ceil(envRate * 60.0 / 56.0));
        const int winHops = static_cast<int>(3.6 * envRate);
        const int stepHops = static_cast<int>(1.0 * envRate);

        const int64_t scanStartHop = (firstAudibleHop >= 0) ? firstAudibleHop : 0;
        const int64_t scanEndHop = std::max<int64_t>(scanStartHop + 1, lastAudibleHop + 1);

        std::vector<float> windowPeriods;
        windowPeriods.reserve(static_cast<size_t>((scanEndHop - scanStartHop) / std::max(1, stepHops)) + 2);

        for (int64_t start = scanStartHop; start < scanEndHop; start += stepHops) {
            const int64_t end = std::min<int64_t>(scanEndHop, start + winHops);
            const int segLen = static_cast<int>(end - start);
            if (segLen < static_cast<int>(2.2 * envRate)) continue;

            const bool doublePedalBurst = hasDoublePedalBurst(
                bandOnset[0].data() + start, segLen, envRate
            );
            const float* evalCurve = (doublePedalBurst && maxAnchor > 1e-6f)
                ? (anchorOnset.data() + start)
                : (onset.data() + start);

            const float estP = estimateWindowPeriod(evalCurve, segLen, minLag, maxLag, envRate);
            if (estP > 0.0f) {
                windowPeriods.push_back(estP);
            }
        }

        if (windowPeriods.empty()) return result;

        // Agrupa candidatos por oitava ritmica e aplica prova real de energia de pulso vs subdivisao
        std::vector<float> normalizedWinPeriods;
        normalizedWinPeriods.reserve(windowPeriods.size());
        for (float wp : windowPeriods) {
            float p = wp;
            float bpmEst = static_cast<float>(60.0 * envRate / static_cast<double>(p));
            while (bpmEst > 162.0f && p * 2.0f <= static_cast<float>(maxLag)) {
                p *= 2.0f;
                bpmEst *= 0.5f;
            }
            while (bpmEst < 66.0f && p * 0.5f >= static_cast<float>(minLag)) {
                p *= 0.5f;
                bpmEst *= 2.0f;
            }
            normalizedWinPeriods.push_back(p);
        }
        std::sort(normalizedWinPeriods.begin(), normalizedWinPeriods.end());
        float baseCandidateP = normalizedWinPeriods[normalizedWinPeriods.size() / 2];

        // Prova real global: compara o periodo candidato P contra P/2 (dobro BPM) e 2*P (metade BPM)
        // avaliando se os pontos intermediarios tem energia de ataque real ou apenas subdivisao/silencio
        baseCandidateP = resolveOctaveAmbiguityGlobal(
            onset,
            bandOnset[0],
            bandOnset[1],
            scanStartHop,
            scanEndHop,
            baseCandidateP,
            static_cast<float>(minLag),
            static_cast<float>(maxLag),
            envRate
        );

        std::vector<float> foldedWinPeriods = windowPeriods;
        for (float& wp : foldedWinPeriods) {
            const float ratio = wp / baseCandidateP;
            if (ratio >= 0.46f && ratio <= 0.54f) {
                wp *= 2.0f;
            } else if (ratio >= 1.86f && ratio <= 2.14f) {
                wp *= 0.5f;
            }
        }
        std::sort(foldedWinPeriods.begin(), foldedWinPeriods.end());
        const float globalPeriodHops = foldedWinPeriods[foldedWinPeriods.size() / 2];

        std::vector<float> localPeriods(static_cast<size_t>(hopCount), globalPeriodHops);
        if (forceVariableMap) {
            float lockedP = globalPeriodHops;
            float candP = 0.0f;
            int candHits = 0;

            for (int64_t start = scanStartHop; start < scanEndHop; start += stepHops) {
                const int64_t end = std::min<int64_t>(scanEndHop, start + winHops);
                const int segLen = static_cast<int>(end - start);
                if (segLen < static_cast<int>(2.2 * envRate)) continue;

                const bool doublePedalBurst = hasDoublePedalBurst(
                    bandOnset[0].data() + start, segLen, envRate
                );
                const float* evalCurve = (doublePedalBurst && maxAnchor > 1e-6f)
                    ? (anchorOnset.data() + start)
                    : (onset.data() + start);

                const float estP = estimateWindowPeriod(evalCurve, segLen, minLag, maxLag, envRate);
                if (estP > 0.0f) {
                    float foldedP = estP;
                    const float ratio = foldedP / lockedP;
                    if (ratio >= 0.47f && ratio <= 0.53f) foldedP *= 2.0f;
                    else if (ratio >= 1.90f && ratio <= 2.10f) foldedP *= 0.5f;

                    const float relDiff = std::abs(foldedP - lockedP) / lockedP;
                    if (relDiff <= 0.025f) {
                        lockedP = 0.90f * lockedP + 0.10f * foldedP;
                        candHits = 0;
                    } else {
                        if (candP > 0.0f && std::abs(foldedP - candP) / candP <= 0.03f) {
                            candHits++;
                            candP = 0.5f * (candP + foldedP);
                        } else {
                            candP = foldedP;
                            candHits = 1;
                        }
                        if (candHits >= 3) {
                            lockedP = candP;
                            candHits = 0;
                        }
                    }
                }

                const int64_t fillEnd = std::min<int64_t>(hopCount, start + stepHops);
                std::fill(localPeriods.begin() + start, localPeriods.begin() + fillEnd, lockedP);
                if (end == scanEndHop) {
                    std::fill(localPeriods.begin() + start, localPeriods.end(), lockedP);
                }
            }
        }

        // Programacao Dinamica (Viterbi) para rastrear a sequencia de batidas
        std::vector<float> cumScore = onset;
        std::vector<int> backlink(static_cast<size_t>(hopCount), -1);
        const float kTightness = forceVariableMap ? 48.0f : 78.0f;
        const float minScale = forceVariableMap ? 0.80f : 0.88f;
        const float maxScale = forceVariableMap ? 1.22f : 1.14f;

        for (int h = std::max(minLag, static_cast<int>(scanStartHop)); h < static_cast<int>(hopCount); ++h) {
            const float p = localPeriods[static_cast<size_t>(h)];
            const int sMin = std::max(0, h - static_cast<int>(std::lround(p * maxScale)));
            const int sMax = std::max(0, h - static_cast<int>(std::lround(p * minScale)));
            if (sMax <= sMin) continue;

            float bestCand = -1e18f;
            int bestPrev = -1;
            for (int prev = sMin; prev <= sMax; ++prev) {
                const float dt = static_cast<float>(h - prev);
                const float logRatio = std::log(dt / p);
                const float cand = cumScore[static_cast<size_t>(prev)] - kTightness * (logRatio * logRatio);
                if (cand > bestCand) {
                    bestCand = cand;
                    bestPrev = prev;
                }
            }
            cumScore[static_cast<size_t>(h)] = onset[static_cast<size_t>(h)] + bestCand;
            backlink[static_cast<size_t>(h)] = bestPrev;
        }

        const int searchEndHop = static_cast<int>(std::min<int64_t>(hopCount - 1, lastAudibleHop + static_cast<int64_t>(0.5 * envRate)));
        const int tailStart = std::max(0, searchEndHop - static_cast<int>(1.5f * maxLag));
        int curr = tailStart;
        for (int h = tailStart + 1; h <= searchEndHop; ++h) {
            if (cumScore[static_cast<size_t>(h)] > cumScore[static_cast<size_t>(curr)]) {
                curr = h;
            }
        }

        std::vector<int> beatHops;
        beatHops.reserve(static_cast<size_t>(hopCount / std::max(1, minLag)));
        while (curr >= 0) {
            beatHops.push_back(curr);
            curr = backlink[static_cast<size_t>(curr)];
        }
        std::reverse(beatHops.begin(), beatHops.end());

        if (firstAudibleHop > 0 && beatHops.size() > 6) {
            const int minAudibleHop = std::max(0, static_cast<int>(firstAudibleHop) - static_cast<int>(0.08 * envRate));
            size_t firstRealIdx = 0;
            while (firstRealIdx + 4 < beatHops.size() && beatHops[firstRealIdx] < minAudibleHop) {
                ++firstRealIdx;
            }
            if (firstRealIdx > 0) {
                beatHops.erase(beatHops.begin(), beatHops.begin() + static_cast<std::ptrdiff_t>(firstRealIdx));
            }
        }

        if (beatHops.size() < 4) return result;

        // Refinamento sub-hop para o pe exato do transiente (inicio do ataque)
        std::vector<int64_t> rawBeatSamples;
        rawBeatSamples.reserve(beatHops.size());
        for (int bh : beatHops) {
            int foot = bh;
            const float peakVal = onset[static_cast<size_t>(bh)];
            if (peakVal > 0.08f) {
                const float thresh = 0.22f * peakVal;
                for (int back = 1; back <= 6; ++back) {
                    if (bh - back >= 0 && onset[static_cast<size_t>(bh - back)] >= thresh) {
                        foot = bh - back;
                    } else {
                        break;
                    }
                }
            }

            float refined = static_cast<float>(foot);
            if (foot > 0 && foot < static_cast<int>(hopCount) - 1) {
                const float y0 = onset[static_cast<size_t>(foot - 1)];
                const float y1 = onset[static_cast<size_t>(foot)];
                const float y2 = onset[static_cast<size_t>(foot + 1)];
                if (y1 >= y0 && y1 >= y2) {
                    const float denom = y0 - 2.0f * y1 + y2;
                    if (std::abs(denom) > 1e-6f) {
                        refined += std::clamp(0.5f * (y0 - y2) / denom, -0.5f, 0.5f);
                    }
                }
            }
            rawBeatSamples.push_back(static_cast<int64_t>(std::llround(refined * hopSize)));
        }

        std::vector<double> dtList;
        dtList.reserve(rawBeatSamples.size());
        for (size_t i = 0; i + 1 < rawBeatSamples.size(); ++i) {
            const double dtSec = static_cast<double>(rawBeatSamples[i + 1] - rawBeatSamples[i]) / sampleRate;
            if (dtSec > 0.20 && dtSec < 1.50) {
                dtList.push_back(dtSec);
            }
        }

        if (dtList.size() < 3) return result;

        std::vector<double> sortedDt = dtList;
        std::nth_element(sortedDt.begin(), sortedDt.begin() + sortedDt.size() / 2, sortedDt.end());
        const double medianDtSec = sortedDt[sortedDt.size() / 2];
        const float medianBpm = static_cast<float>(60.0 / medianDtSec);

        int outlierCount = 0;
        double sqRelErrSum = 0.0;
        for (double dt : dtList) {
            const double relErr = std::abs(dt - medianDtSec) / medianDtSec;
            if (relErr > 0.12) {
                outlierCount++;
            }
            sqRelErrSum += relErr * relErr;
        }
        const float outlierRatio = static_cast<float>(outlierCount) / static_cast<float>(dtList.size());
        const double rmsRelErr = std::sqrt(sqRelErrSum / static_cast<double>(dtList.size()));
        const float regularityScore = std::clamp(static_cast<float>(1.0 - (rmsRelErr * 4.0) - (outlierRatio * 1.5)), 0.0f, 1.0f);

        result.regularityScore = regularityScore;
        result.intervalOutlierRatio = outlierRatio;
        result.primaryBpm = std::clamp(std::round(medianBpm * 10.0f) / 10.0f, 45.0f, 240.0f);

        if (!forceVariableMap) {
            const double exactPeriodSamples = (60.0 / static_cast<double>(result.primaryBpm)) * sampleRate;

            std::vector<double> phaseResiduals;
            phaseResiduals.reserve(rawBeatSamples.size());
            const double base0 = static_cast<double>(rawBeatSamples[0]);
            for (size_t i = 0; i < rawBeatSamples.size(); ++i) {
                const double expected = base0 + static_cast<double>(i) * exactPeriodSamples;
                const double diff = static_cast<double>(rawBeatSamples[i]) - expected;
                const double wrapped = diff - exactPeriodSamples * std::round(diff / exactPeriodSamples);
                phaseResiduals.push_back(wrapped);
            }
            std::nth_element(phaseResiduals.begin(),
                             phaseResiduals.begin() + phaseResiduals.size() / 2,
                             phaseResiduals.end());
            double firstBeat = base0 + phaseResiduals[phaseResiduals.size() / 2];
            while (firstBeat < 0.0) {
                firstBeat += exactPeriodSamples;
            }
            const double minAudibleSample = (firstAudibleHop >= 0)
                ? std::max(0.0, static_cast<double>(firstAudibleHop * hopSize) - (0.04 * sampleRate))
                : 0.0;
            while ((firstBeat - exactPeriodSamples) >= minAudibleSample) {
                firstBeat -= exactPeriodSamples;
            }

            result.firstBeatSample = static_cast<int64_t>(std::llround(firstBeat));
            result.beatSamples.clear();
            beatHops.clear();

            const int64_t estimatedTotalBeats = static_cast<int64_t>(
                std::ceil((static_cast<double>(totalFrames - 1) - firstBeat) / exactPeriodSamples)
            ) + 1;
            result.beatSamples.reserve(static_cast<size_t>(std::max<int64_t>(4, estimatedTotalBeats)));
            beatHops.reserve(result.beatSamples.capacity());

            for (int64_t k = 0; ; ++k) {
                const double pos = firstBeat + static_cast<double>(k) * exactPeriodSamples;
                if (pos >= static_cast<double>(totalFrames)) break;
                const int64_t samplePos = static_cast<int64_t>(std::llround(pos));
                result.beatSamples.push_back(samplePos);
                beatHops.push_back(std::clamp<int>(
                    static_cast<int>(std::llround(pos / static_cast<double>(hopSize))),
                    0,
                    static_cast<int>(hopCount - 1)
                ));
            }
        } else {
            result.beatSamples = std::move(rawBeatSamples);
            result.firstBeatSample = result.beatSamples.empty() ? 0 : result.beatSamples[0];
        }

        if (result.beatSamples.size() < 4) return result;

        const size_t nBeats = result.beatSamples.size();
        result.localBpms.resize(nBeats, result.primaryBpm);
        for (size_t i = 0; i + 1 < nBeats; ++i) {
            if (!forceVariableMap) {
                result.localBpms[i] = result.primaryBpm;
            } else {
                const double dtSec = static_cast<double>(result.beatSamples[i + 1] - result.beatSamples[i]) / sampleRate;
                if (dtSec > 0.20 && dtSec < 1.50) {
                    result.localBpms[i] = static_cast<float>(60.0 / dtSec);
                }
            }
        }
        if (nBeats >= 2) {
            result.localBpms.back() = result.localBpms[nBeats - 2];
        }

        // =====================================================================
        // PASSADA 3: Formula de Compasso (4/4, 3/4, 6/8) e Ponto Zero (Downbeat)
        // =====================================================================
        const float beatContrast = computeBeatContrast(onset, beatHops);
        const bool regularEnough = (outlierRatio <= 0.14f) && (regularityScore >= 0.58f);
        result.rhythmicConfidenceHigh = (beatContrast >= 0.14f) && regularEnough;

        if (!result.rhythmicConfidenceHigh) {
            result.detectedSubdivision = 1;
            result.primaryTimeSigNumerator = 4;
            result.primaryTimeSigDenominator = 4;
            result.hasMeterChanges = false;
            result.hasSubdivisionChanges = false;
            result.barNumbers.resize(nBeats, 1);
            result.beatInBars.resize(nBeats, 1);
            result.timeSigNumerators.resize(nBeats, 4);
            result.timeSigDenominators.resize(nBeats, 4);
            result.localSubdivisions.resize(nBeats, 1);
            for (size_t i = 0; i < nBeats; ++i) {
                result.barNumbers[i] = static_cast<int>(i / 4) + 1;
                result.beatInBars[i] = static_cast<int>(i % 4) + 1;
            }
            result.valid = true;
            return result;
        }

        std::vector<int> rawSubdivs(nBeats, 1);
        for (size_t i = 0; i + 1 < nBeats; ++i) {
            rawSubdivs[i] = detectBeatSubdivision(
                onset,
                bandOnset[0],
                beatHops[i],
                beatHops[i + 1],
                envRate
            );
        }
        if (nBeats >= 2) {
            rawSubdivs.back() = rawSubdivs[nBeats - 2];
        }

        {
            int subHist[5] = {0, 0, 0, 0, 0};
            for (int s : rawSubdivs) {
                subHist[std::clamp(s, 1, 4)]++;
            }
            int bestSub = 1;
            for (int s = 2; s <= 4; ++s) {
                if (subHist[s] > subHist[bestSub]) bestSub = s;
            }
            result.detectedSubdivision = bestSub;
        }
        result.localSubdivisions.assign(nBeats, 1);

        std::vector<float> beatWeights(nBeats, 0.0f);
        std::vector<float> downbeatBias(nBeats, 0.0f);
        for (size_t i = 0; i < nBeats; ++i) {
            const int h = beatHops[i];
            const float lowPk = localWindowPeak(bandOnset[0], h, 3);
            const float midPk = std::max(localWindowPeak(bandOnset[1], h, 3),
                                         localWindowPeak(bandOnset[2], h, 3));
            const float highPk = localWindowPeak(bandOnset[3], h, 3);
            const float melPk = localWindowPeak(melodicOnset, h, 3);
            const float totPk = localWindowPeak(onset, h, 3);

            beatWeights[i] = 1.35f * lowPk + 1.25f * midPk + 0.65f * highPk + 0.55f * melPk + 0.85f * totPk;
            // Tempo 1 tem forte energia de grave + mudanca harmonica (melodic) e menos caixa pura (backbeat no 2 e 4)
            downbeatBias[i] = 1.60f * lowPk + 0.75f * melPk + 0.65f * totPk - 0.40f * midPk;
        }

        MeterSpec activeMeter = estimateLocalMeter(
            beatWeights,
            downbeatBias,
            rawSubdivs,
            0,
            std::min<size_t>(nBeats, 32)
        );

        // Descobre a fase exata do Tempo 1 (Downbeat offset 0..groupSize-1) dentro do compasso
        // e avanca o Ponto Zero (firstBeatSample) para o primeiro Tempo 1 real da musica
        const int initialGroupSize = (activeMeter.den == 8 && activeMeter.num == 6) ? 2 : activeMeter.num;
        const size_t downbeatPhaseOffset = findBestDownbeatPhaseOffset(
            downbeatBias,
            beatWeights,
            initialGroupSize,
            std::min<size_t>(nBeats, 48)
        );

        if (downbeatPhaseOffset > 0 && downbeatPhaseOffset < nBeats) {
            result.beatSamples.erase(
                result.beatSamples.begin(),
                result.beatSamples.begin() + static_cast<std::ptrdiff_t>(downbeatPhaseOffset)
            );
            result.localBpms.erase(
                result.localBpms.begin(),
                result.localBpms.begin() + static_cast<std::ptrdiff_t>(downbeatPhaseOffset)
            );
            rawSubdivs.erase(
                rawSubdivs.begin(),
                rawSubdivs.begin() + static_cast<std::ptrdiff_t>(downbeatPhaseOffset)
            );
            beatWeights.erase(
                beatWeights.begin(),
                beatWeights.begin() + static_cast<std::ptrdiff_t>(downbeatPhaseOffset)
            );
            downbeatBias.erase(
                downbeatBias.begin(),
                downbeatBias.begin() + static_cast<std::ptrdiff_t>(downbeatPhaseOffset)
            );
            result.firstBeatSample = result.beatSamples.front();
        }

        const size_t alignedBeats = result.beatSamples.size();
        if (alignedBeats < 4) return result;

        result.localSubdivisions.assign(alignedBeats, 1);
        result.barNumbers.resize(alignedBeats, 1);
        result.beatInBars.resize(alignedBeats, 1);
        result.timeSigNumerators.resize(alignedBeats, activeMeter.num);
        result.timeSigDenominators.resize(alignedBeats, activeMeter.den);

        int currentBar = 1;
        int beatCounterInBar = 1;
        MeterSpec pendingMeter = activeMeter;
        int consecutiveConfirmBars = 0;

        for (size_t i = 0; i < alignedBeats; ++i) {
            const int requiredConfirmBars = forceVariableMap ? 2 : 4;
            if (beatCounterInBar == 1 && i >= 8 && (i + 8) < alignedBeats) {
                const size_t lookahead = std::min<size_t>(alignedBeats, i + 12);
                const MeterSpec candMeter = estimateLocalMeter(
                    beatWeights,
                    downbeatBias,
                    rawSubdivs,
                    i,
                    lookahead
                );

                if (candMeter.num != activeMeter.num || candMeter.den != activeMeter.den) {
                    if (candMeter.num == pendingMeter.num && candMeter.den == pendingMeter.den) {
                        consecutiveConfirmBars++;
                    } else {
                        pendingMeter = candMeter;
                        consecutiveConfirmBars = 1;
                    }

                    if (consecutiveConfirmBars >= requiredConfirmBars) {
                        activeMeter = pendingMeter;
                        consecutiveConfirmBars = 0;
                    }
                } else {
                    pendingMeter = activeMeter;
                    consecutiveConfirmBars = 0;
                }
            }

            result.barNumbers[i] = currentBar;
            result.beatInBars[i] = beatCounterInBar;
            result.timeSigNumerators[i] = activeMeter.num;
            result.timeSigDenominators[i] = activeMeter.den;

            const int beatsPerBar = (activeMeter.den == 8 && activeMeter.num == 6) ? 2 : activeMeter.num;
            if (beatCounterInBar >= beatsPerBar) {
                currentBar++;
                beatCounterInBar = 1;
            } else {
                beatCounterInBar++;
            }
        }

        if (result.compoundSixEightFeel == static_cast<int>(CompoundSixEightFeel::SIX_EIGHTHS)) {
            expandCompoundSixEightSections(result, sampleRate);
        } else {
            for (size_t i = 0; i < result.beatSamples.size(); ++i) {
                if (result.timeSigNumerators[i] == 6 && result.timeSigDenominators[i] == 8) {
                    result.localSubdivisions[i] = 3;
                }
            }
        }

        int meter44 = 0, meter34 = 0, meter68 = 0, meter54 = 0;
        for (size_t i = 0; i < result.beatSamples.size(); ++i) {
            const int num = result.timeSigNumerators[i];
            const int den = result.timeSigDenominators[i];
            if (num == 6 && den == 8) meter68++;
            else if (num == 3 && den == 4) meter34++;
            else if (num == 5 && den == 4) meter54++;
            else meter44++;

            if (i > 0) {
                if (result.timeSigNumerators[i] != result.timeSigNumerators[i - 1] ||
                    result.timeSigDenominators[i] != result.timeSigDenominators[i - 1]) {
                    result.hasMeterChanges = true;
                }
                if (result.localSubdivisions[i] != result.localSubdivisions[i - 1]) {
                    result.hasSubdivisionChanges = true;
                }
            }
        }

        result.primaryTimeSigNumerator = 4;
        result.primaryTimeSigDenominator = 4;
        int maxMeterVotes = meter44;
        if (meter34 > maxMeterVotes) {
            maxMeterVotes = meter34;
            result.primaryTimeSigNumerator = 3;
            result.primaryTimeSigDenominator = 4;
        }
        if (meter68 > maxMeterVotes) {
            maxMeterVotes = meter68;
            result.primaryTimeSigNumerator = 6;
            result.primaryTimeSigDenominator = 8;
        }
        if (meter54 > maxMeterVotes) {
            maxMeterVotes = meter54;
            result.primaryTimeSigNumerator = 5;
            result.primaryTimeSigDenominator = 4;
        }

        if (!result.hasMeterChanges) {
            std::fill(result.timeSigNumerators.begin(), result.timeSigNumerators.end(), result.primaryTimeSigNumerator);
            std::fill(result.timeSigDenominators.begin(), result.timeSigDenominators.end(), result.primaryTimeSigDenominator);
            rebuildBarMetadata(result);
        }

        result.valid = true;
        return result;
    }

    static void rebuildBarMetadata(VsBeatMap& map) {
        const size_t n = map.beatSamples.size();
        if (n == 0) return;
        map.barNumbers.resize(n, 1);
        map.beatInBars.resize(n, 1);
        if (map.timeSigNumerators.size() != n) {
            map.timeSigNumerators.assign(n, map.primaryTimeSigNumerator);
        }
        if (map.timeSigDenominators.size() != n) {
            map.timeSigDenominators.assign(n, map.primaryTimeSigDenominator);
        }
        if (map.localSubdivisions.size() != n) {
            map.localSubdivisions.assign(n, 1);
        }

        int bar = 1;
        int beatInBar = 1;
        for (size_t i = 0; i < n; ++i) {
            const int rawNum = std::max(1, map.timeSigNumerators[i]);
            const int den = (map.timeSigDenominators[i] == 8) ? 8 : 4;
            const bool isSixEightTwoPulse = (rawNum == 6 && den == 8 &&
                map.compoundSixEightFeel != static_cast<int>(CompoundSixEightFeel::SIX_EIGHTHS));
            const int beatsPerBar = isSixEightTwoPulse ? 2 : rawNum;

            if (beatInBar > beatsPerBar) {
                beatInBar = 1;
            }
            map.barNumbers[i] = bar;
            map.beatInBars[i] = beatInBar;
            if (beatInBar >= beatsPerBar) {
                bar++;
                beatInBar = 1;
            } else {
                beatInBar++;
            }
        }
    }

private:
    struct MeterSpec {
        int num = 4;
        int den = 4;
    };

    struct Biquad {
        double b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0;
        double z1 = 0.0, z2 = 0.0;

        double process(double x) noexcept {
            const double y = b0 * x + z1;
            z1 = b1 * x - a1 * y + z2;
            z2 = b2 * x - a2 * y;
            return y;
        }

        void reset() noexcept {
            z1 = 0.0;
            z2 = 0.0;
        }
    };

    static void setupBiquadBank(Biquad bank[4], double sampleRate) {
        makeLowpass(bank[0], 150.0, 0.7071, sampleRate);
        makeBandpass(bank[1], 480.0, 1.1, sampleRate);
        makeBandpass(bank[2], 1800.0, 1.2, sampleRate);
        makeHighpass(bank[3], 4200.0, 0.7071, sampleRate);
    }

    static void makeLowpass(Biquad& q, double fc, double Q, double sr) {
        const double w0 = 2.0 * kPi * fc / sr;
        const double alpha = std::sin(w0) / (2.0 * Q);
        const double cosw = std::cos(w0);
        const double a0 = 1.0 + alpha;
        q.b0 = ((1.0 - cosw) * 0.5) / a0;
        q.b1 = (1.0 - cosw) / a0;
        q.b2 = ((1.0 - cosw) * 0.5) / a0;
        q.a1 = (-2.0 * cosw) / a0;
        q.a2 = (1.0 - alpha) / a0;
        q.reset();
    }

    static void makeBandpass(Biquad& q, double fc, double Q, double sr) {
        const double w0 = 2.0 * kPi * fc / sr;
        const double alpha = std::sin(w0) / (2.0 * Q);
        const double cosw = std::cos(w0);
        const double a0 = 1.0 + alpha;
        q.b0 = alpha / a0;
        q.b1 = 0.0;
        q.b2 = -alpha / a0;
        q.a1 = (-2.0 * cosw) / a0;
        q.a2 = (1.0 - alpha) / a0;
        q.reset();
    }

    static void makeHighpass(Biquad& q, double fc, double Q, double sr) {
        const double w0 = 2.0 * kPi * fc / sr;
        const double alpha = std::sin(w0) / (2.0 * Q);
        const double cosw = std::cos(w0);
        const double a0 = 1.0 + alpha;
        q.b0 = ((1.0 + cosw) * 0.5) / a0;
        q.b1 = -(1.0 + cosw) / a0;
        q.b2 = ((1.0 + cosw) * 0.5) / a0;
        q.a1 = (-2.0 * cosw) / a0;
        q.a2 = (1.0 - alpha) / a0;
        q.reset();
    }

    void initFilters() {
        setupBiquadBank(mBiquads, kSampleRate);
        makeBandpass(mMelodicBiquad, 320.0, 0.85, kSampleRate);
    }

    // Prova real global anti-dobro / anti-metade (ex: 75 BPM vs 150 BPM)
    static float resolveOctaveAmbiguityGlobal(const std::vector<float>& onset,
                                              const std::vector<float>& lowOnset,
                                              const std::vector<float>& midOnset,
                                              int64_t startHop,
                                              int64_t endHop,
                                              float candPeriodHops,
                                              float minLag,
                                              float maxLag,
                                              double envRate) {
        const int64_t len = endHop - startHop;
        if (len < static_cast<int64_t>(3.0 * envRate)) return candPeriodHops;

        auto scorePulsePeriod = [&](float periodHops) -> double {
            const int p = static_cast<int>(std::lround(periodHops));
            if (p < static_cast<int>(minLag) || p > static_cast<int>(maxLag)) return -1e9;

            double bestPhaseScore = -1e9;
            const int phaseSteps = std::min(p, 24);
            const int step = std::max(1, p / phaseSteps);

            for (int ph = 0; ph < p; ph += step) {
                double onPulseSum = 0.0;
                double halfPulseSum = 0.0;
                double quarterPulseSum = 0.0;
                int count = 0;

                for (int64_t pos = startHop + ph; pos + p < endHop; pos += p) {
                    const int idx0 = static_cast<int>(pos);
                    const int idxHalf = static_cast<int>(pos + p / 2);
                    const int idxQ1 = static_cast<int>(pos + p / 4);
                    const int idxQ3 = static_cast<int>(pos + (3 * p) / 4);

                    const float onE = localWindowPeak(onset, idx0, 2) + 0.55f * localWindowPeak(lowOnset, idx0, 2);
                    const float halfE = localWindowPeak(onset, idxHalf, 2) + 0.45f * localWindowPeak(midOnset, idxHalf, 2);
                    const float qE = 0.5f * (localWindowPeak(onset, idxQ1, 1) + localWindowPeak(onset, idxQ3, 1));

                    onPulseSum += static_cast<double>(onE);
                    halfPulseSum += static_cast<double>(halfE);
                    quarterPulseSum += static_cast<double>(qE);
                    count++;
                }

                if (count > 2) {
                    const double meanOn = onPulseSum / static_cast<double>(count);
                    const double meanHalf = halfPulseSum / static_cast<double>(count);
                    const double meanQ = quarterPulseSum / static_cast<double>(count);
                    // Penaliza periodos curtos demais onde a subdivisao (meio-tempo) tem quase a mesma forca do pulso
                    const double contrast = meanOn - 0.55 * meanHalf - 0.35 * meanQ;
                    const float bpm = static_cast<float>(60.0 * envRate / static_cast<double>(periodHops));
                    const float z = (bpm - 118.0f) / 38.0f;
                    const double tempoPrior = 0.82 + 0.18 * std::exp(-0.5 * static_cast<double>(z * z));
                    const double total = (meanOn + 0.85 * contrast) * tempoPrior;
                    if (total > bestPhaseScore) {
                        bestPhaseScore = total;
                    }
                }
            }
            return bestPhaseScore;
        };

        float bestP = candPeriodHops;
        double bestScore = scorePulsePeriod(candPeriodHops);

        const float halfP = candPeriodHops * 0.5f;
        if (halfP >= minLag) {
            const float halfBpm = static_cast<float>(60.0 * envRate / static_cast<double>(halfP));
            if (halfBpm <= 195.0f) {
                const double halfScore = scorePulsePeriod(halfP);
                if (halfScore > bestScore * 1.07) {
                    bestScore = halfScore;
                    bestP = halfP;
                }
            }
        }

        const float doubleP = candPeriodHops * 2.0f;
        if (doubleP <= maxLag) {
            const float doubleBpm = static_cast<float>(60.0 * envRate / static_cast<double>(doubleP));
            if (doubleBpm >= 62.0f) {
                const double doubleScore = scorePulsePeriod(doubleP);
                if (doubleScore > bestScore * 1.05) {
                    bestScore = doubleScore;
                    bestP = doubleP;
                }
            }
        }

        return bestP;
    }

    // Descobre qual batida (0..groupSize-1) concentra o acento natural de Tempo 1 (Downbeat)
    static size_t findBestDownbeatPhaseOffset(const std::vector<float>& downbeatBias,
                                               const std::vector<float>& beatWeights,
                                               int groupSize,
                                               size_t inspectBeats) {
        if (groupSize <= 1 || inspectBeats < static_cast<size_t>(groupSize * 2) ||
            inspectBeats > downbeatBias.size()) {
            return 0;
        }

        size_t bestOffset = 0;
        double bestScore = -1e18;

        for (int offset = 0; offset < groupSize; ++offset) {
            double downSum = 0.0;
            double otherSum = 0.0;
            int downCount = 0;
            int otherCount = 0;

            for (size_t i = static_cast<size_t>(offset); i < inspectBeats; ++i) {
                const int posInBar = static_cast<int>((i - static_cast<size_t>(offset)) % static_cast<size_t>(groupSize));
                const double scoreVal = static_cast<double>(downbeatBias[i]) + 0.35 * static_cast<double>(beatWeights[i]);
                if (posInBar == 0) {
                    downSum += scoreVal;
                    downCount++;
                } else {
                    otherSum += scoreVal;
                    otherCount++;
                }
            }

            if (downCount > 0 && otherCount > 0) {
                const double meanDown = downSum / static_cast<double>(downCount);
                const double meanOther = otherSum / static_cast<double>(otherCount);
                // Pequeno bonus para offset 0 quando os acentos sao equivalentes (inicio natural da faixa)
                const double startBonus = (offset == 0) ? 0.03 : 0.0;
                const double total = (meanDown - 0.65 * meanOther) + startBonus;
                if (total > bestScore) {
                    bestScore = total;
                    bestOffset = static_cast<size_t>(offset);
                }
            }
        }

        return bestOffset;
    }

    static bool hasDoublePedalBurst(const float* lowSeg, int len, double envRate) {
        if (!lowSeg || len < 20) return false;
        float maxLow = 0.0f;
        for (int i = 0; i < len; ++i) {
            maxLow = std::max(maxLow, lowSeg[i]);
        }
        if (maxLow < 0.05f) return false;

        const float thresh = 0.42f * maxLow;
        const int minPeakDist = std::max(2, static_cast<int>(std::llround(envRate * 0.055)));
        int peaks = 0;
        int lastPeak = -minPeakDist;
        for (int i = 1; i + 1 < len; ++i) {
            if (lowSeg[i] >= thresh && lowSeg[i] >= lowSeg[i - 1] && lowSeg[i] >= lowSeg[i + 1]) {
                if (i - lastPeak >= minPeakDist) {
                    peaks++;
                    lastPeak = i;
                }
            }
        }
        const double durationSec = static_cast<double>(len) / envRate;
        const double attacksPerSec = static_cast<double>(peaks) / std::max(0.25, durationSec);
        return attacksPerSec > 7.0;
    }

    static float localWindowPeak(const std::vector<float>& curve, int centerHop, int radius) {
        if (curve.empty()) return 0.0f;
        const int lo = std::max(0, centerHop - radius);
        const int hi = std::min(static_cast<int>(curve.size()) - 1, centerHop + radius);
        float pk = 0.0f;
        for (int h = lo; h <= hi; ++h) {
            pk = std::max(pk, curve[static_cast<size_t>(h)]);
        }
        return pk;
    }

    static float computeBeatContrast(const std::vector<float>& onset, const std::vector<int>& beatHops) {
        if (beatHops.size() < 4 || onset.empty()) return 0.0f;
        double onSum = 0.0;
        double offSum = 0.0;
        int count = 0;
        for (size_t i = 0; i + 1 < beatHops.size(); ++i) {
            const int b0 = beatHops[i];
            const int b1 = beatHops[i + 1];
            const int mid = (b0 + b1) / 2;
            onSum += static_cast<double>(localWindowPeak(onset, b0, 2));
            offSum += static_cast<double>(localWindowPeak(onset, mid, 1));
            count++;
        }
        if (count == 0) return 0.0f;
        const double onMean = onSum / static_cast<double>(count);
        const double offMean = offSum / static_cast<double>(count);
        return static_cast<float>(std::max(0.0, onMean - 0.65 * offMean));
    }

    static int detectBeatSubdivision(const std::vector<float>& onset,
                                     const std::vector<float>& lowOnset,
                                     int b0,
                                     int b1,
                                     double envRate) {
        const int span = b1 - b0;
        if (span < 12 || span > 220 || b1 >= static_cast<int>(onset.size())) return 1;

        if (b1 < static_cast<int>(lowOnset.size())) {
            if (hasDoublePedalBurst(lowOnset.data() + b0, span, envRate)) {
                return 4;
            }
        }

        const float e2 = localWindowPeak(onset, b0 + span / 2, 1);
        const float e3 = 0.5f * (localWindowPeak(onset, b0 + span / 3, 1) +
                                 localWindowPeak(onset, b0 + (2 * span) / 3, 1));
        const float e4 = 0.5f * (localWindowPeak(onset, b0 + span / 4, 1) +
                                 localWindowPeak(onset, b0 + (3 * span) / 4, 1));

        if (e4 > 0.24f && e4 > e3 * 1.15f && e4 > e2 * 0.78f) return 4;
        if (e3 > 0.25f && e3 > e2 * 1.18f) return 3;
        if (e2 > 0.21f) return 2;
        return 1;
    }

    static MeterSpec estimateLocalMeter(const std::vector<float>& beatWeights,
                                        const std::vector<float>& downbeatBias,
                                        const std::vector<int>& localSubdivs,
                                        size_t startIdx,
                                        size_t endIdx) {
        MeterSpec best{4, 4};
        if (endIdx <= startIdx + 3 || endIdx > beatWeights.size()) {
            return best;
        }

        int tripletVotes = 0;
        int totalVotes = 0;
        for (size_t i = startIdx; i < endIdx; ++i) {
            if (localSubdivs[i] == 3) tripletVotes++;
            totalVotes++;
        }
        if (totalVotes >= 4 && tripletVotes * 2 >= totalVotes) {
            double evenSum = 0.0, oddSum = 0.0;
            int evenCnt = 0, oddCnt = 0;
            for (size_t i = startIdx; i < endIdx; ++i) {
                if (((i - startIdx) % 2) == 0) {
                    evenSum += downbeatBias[i];
                    evenCnt++;
                } else {
                    oddSum += downbeatBias[i];
                    oddCnt++;
                }
            }
            if (evenCnt > 0 && oddCnt > 0 && (evenSum / evenCnt) >= (oddSum / oddCnt)) {
                return MeterSpec{6, 8};
            }
        }

        auto scoreGrouping = [&](int groupSize) -> double {
            double totalWeight = 0.0;
            double downbeatWeight = 0.0;
            int bars = 0;
            for (size_t i = startIdx; i < endIdx; i += static_cast<size_t>(groupSize)) {
                downbeatWeight += static_cast<double>(downbeatBias[i]);
                for (size_t k = 0; k < static_cast<size_t>(groupSize) && (i + k) < endIdx; ++k) {
                    totalWeight += static_cast<double>(beatWeights[i + k]);
                }
                bars++;
            }
            if (bars == 0 || totalWeight <= 1e-6) return -1e9;
            return (downbeatWeight / static_cast<double>(bars)) / (totalWeight / static_cast<double>(endIdx - startIdx));
        };

        const double s4 = scoreGrouping(4) * 1.12;
        const double s3 = scoreGrouping(3);
        const double s5 = scoreGrouping(5) * 0.94;

        double bestScore = s4;
        best = MeterSpec{4, 4};

        if (s3 > bestScore * 1.16) {
            bestScore = s3;
            best = MeterSpec{3, 4};
        }
        if (s5 > bestScore * 1.18) {
            best = MeterSpec{5, 4};
        }
        return best;
    }

    static void expandCompoundSixEightSections(VsBeatMap& map, double sampleRate) {
        bool any68 = false;
        for (size_t i = 0; i < map.beatSamples.size(); ++i) {
            if (map.timeSigNumerators[i] == 6 && map.timeSigDenominators[i] == 8) {
                any68 = true;
                break;
            }
        }
        if (!any68) return;

        std::vector<int64_t> newSamples;
        std::vector<float> newBpms;
        std::vector<int> newBars;
        std::vector<int> newBeatInBars;
        std::vector<int> newNums;
        std::vector<int> newDens;
        std::vector<int> newSubdivs;

        const size_t n = map.beatSamples.size();
        for (size_t i = 0; i < n; ++i) {
            const int num = map.timeSigNumerators[i];
            const int den = map.timeSigDenominators[i];
            if (num == 6 && den == 8 && (i + 1) < n) {
                const int64_t s0 = map.beatSamples[i];
                const int64_t s1 = map.beatSamples[i + 1];
                const int64_t span = std::max<int64_t>(3, s1 - s0);
                const int baseSub = (map.beatInBars[i] == 2) ? 4 : 1;
                for (int sub = 0; sub < 3; ++sub) {
                    const int64_t pos = s0 + (span * sub) / 3;
                    const double eighthSec = (static_cast<double>(span) / 3.0) / sampleRate;
                    const float localBpm = (eighthSec > 0.08)
                        ? static_cast<float>(60.0 / (eighthSec * 2.0))
                        : map.localBpms[i];
                    newSamples.push_back(pos);
                    newBpms.push_back(localBpm);
                    newBars.push_back(map.barNumbers[i]);
                    newBeatInBars.push_back(baseSub + sub);
                    newNums.push_back(6);
                    newDens.push_back(8);
                    newSubdivs.push_back(1);
                }
            } else {
                newSamples.push_back(map.beatSamples[i]);
                newBpms.push_back(map.localBpms[i]);
                newBars.push_back(map.barNumbers[i]);
                newBeatInBars.push_back(map.beatInBars[i]);
                newNums.push_back(num);
                newDens.push_back(den);
                newSubdivs.push_back(map.localSubdivisions[i]);
            }
        }

        map.beatSamples = std::move(newSamples);
        map.localBpms = std::move(newBpms);
        map.barNumbers = std::move(newBars);
        map.beatInBars = std::move(newBeatInBars);
        map.timeSigNumerators = std::move(newNums);
        map.timeSigDenominators = std::move(newDens);
        map.localSubdivisions = std::move(newSubdivs);
    }

    static float estimateWindowPeriod(const float* seg,
                                      int len,
                                      int minLag,
                                      int maxLag,
                                      double envRate) {
        float maxVal = 0.0f;
        double sumVal = 0.0;
        for (int i = 0; i < len; ++i) {
            maxVal = std::max(maxVal, seg[i]);
            sumVal += static_cast<double>(seg[i]);
        }
        if (maxVal < 0.03f || (sumVal / static_cast<double>(len)) < 0.004) {
            return 0.0f;
        }

        std::array<float, 256> rawCorr{};
        std::array<float, 256> scores{};
        const int safeMaxLag = std::min(maxLag, 250);

        float bestScore = -1.0f;
        int bestLag = 0;

        for (int lag = minLag; lag <= safeMaxLag; ++lag) {
            if (lag >= len - 4) break;
            double dot = 0.0, normA = 0.0, normB = 0.0;
            const int n = len - lag;
            for (int i = 0; i < n; ++i) {
                const double a = static_cast<double>(seg[i + lag]);
                const double b = static_cast<double>(seg[i]);
                dot += a * b;
                normA += a * a;
                normB += b * b;
            }
            const float c = static_cast<float>(dot / (std::sqrt(normA * normB) + 1e-12));
            rawCorr[lag] = c;

            const float bpm = static_cast<float>(60.0 * envRate / static_cast<double>(lag));
            const float z = (bpm - 114.0f) / 34.0f;
            const float prior = std::exp(-0.5f * z * z);
            const float adj = c * (0.62f + 0.38f * prior);
            scores[lag] = adj;

            if (adj > bestScore) {
                bestScore = adj;
                bestLag = lag;
            }
        }

        if (bestLag <= 0 || bestScore < 0.10f) return 0.0f;

        const float bestBpm = static_cast<float>(60.0 * envRate / static_cast<double>(bestLag));
        if (bestBpm < 74.0f) {
            const int halfLag = static_cast<int>(std::lround(bestLag * 0.5f));
            if (halfLag >= minLag && halfLag <= safeMaxLag) {
                const int loH = std::max(minLag, halfLag - 2);
                const int hiH = std::min(safeMaxLag, halfLag + 2);
                int subIdx = loH;
                for (int k = loH + 1; k <= hiH; ++k) {
                    if (rawCorr[k] > rawCorr[subIdx]) subIdx = k;
                }
                if (rawCorr[subIdx] >= 0.78f * rawCorr[bestLag]) {
                    bestLag = subIdx;
                }
            }
        } else {
            const int halfLag = static_cast<int>(std::lround(bestLag * 0.5f));
            if (halfLag >= minLag && halfLag <= safeMaxLag) {
                const int loH = std::max(minLag, halfLag - 2);
                const int hiH = std::min(safeMaxLag, halfLag + 2);
                int subIdx = loH;
                for (int k = loH + 1; k <= hiH; ++k) {
                    if (rawCorr[k] > rawCorr[subIdx]) subIdx = k;
                }
                const float subBpm = static_cast<float>(60.0 * envRate / static_cast<double>(subIdx));
                if (subBpm >= 95.0f && subBpm <= 165.0f && rawCorr[subIdx] >= 0.90f * rawCorr[bestLag]) {
                    bestLag = subIdx;
                }
            }
        }

        float fracLag = static_cast<float>(bestLag);
        if (bestLag > minLag && bestLag < safeMaxLag) {
            const float y0 = scores[bestLag - 1];
            const float y1 = scores[bestLag];
            const float y2 = scores[bestLag + 1];
            const float denom = y0 - 2.0f * y1 + y2;
            if (std::abs(denom) > 1e-6f) {
                fracLag += std::clamp(0.5f * (y0 - y2) / denom, -0.5f, 0.5f);
            }
        }
        return fracLag;
    }

    void finalizeLiveHop() noexcept {
        constexpr float kWeights[4] = {1.40f, 1.32f, 1.12f, 0.68f};
        float percFlux = 0.0f;

        for (int b = 0; b < 4; ++b) {
            const float rms = static_cast<float>(std::sqrt(mBandSqAccum[b] / static_cast<double>(kHopSize)));
            const float logE = std::log1p(25.0f * rms);
            mBandHistory[b][mHistPtr] = logE;

            float min7 = mBandHistory[b][0];
            for (int k = 1; k < 8; ++k) {
                min7 = std::min(min7, mBandHistory[b][k]);
            }
            const float prevE = mBandHistory[b][(mHistPtr + 7) % 8];

            const float rise = std::max(0.0f, logE - min7);
            const float slope = std::max(0.0f, logE - prevE);
            percFlux += kWeights[b] * (0.52f * rise + 0.48f * slope);
        }
        mHistPtr = (mHistPtr + 1) % 8;

        const float melRms = static_cast<float>(std::sqrt(mMelodicSqAccum / static_cast<double>(kHopSize)));
        const float melLogE = std::log1p(22.0f * melRms);
        const float melDelta = std::abs(melLogE - mMelodicPrevLogE);
        mMelodicPrevLogE = melLogE;
        mMelodicEma = 0.90f * mMelodicEma + 0.10f * melLogE;
        const float melFlux = (melLogE > mMelodicEma * 0.85f)
            ? std::max(0.0f, melDelta - 0.12f * mMelodicEma)
            : 0.0f;

        mFluxEma = 0.92f * mFluxEma + 0.08f * percFlux;
        const float cleanPerc = std::max(0.0f, percFlux - 0.85f * mFluxEma);
        const float cleanF = std::max(cleanPerc, 0.68f * cleanPerc + 0.55f * melFlux);

        mFluxRing[mRingPtr] = cleanF;
        mRingPtr = (mRingPtr + 1) % kRingHops;
        mRingFilled = std::min(kRingHops, mRingFilled + 1);
        mHopCounter++;

        if (mIsLocked.load(std::memory_order_relaxed) && cleanF > 0.30f && mBeatPeriodSamples > 0) {
            if (mExpectedBeatSample == 0) {
                mExpectedBeatSample = mTotalLiveSamples;
            } else {
                while (mTotalLiveSamples - mExpectedBeatSample > mBeatPeriodSamples / 2) {
                    mExpectedBeatSample += mBeatPeriodSamples;
                }
                const int64_t errSamples = mTotalLiveSamples - mExpectedBeatSample;
                const double sigmaSamples = 0.11 * static_cast<double>(mBeatPeriodSamples);
                const double gauss = std::exp(-0.5 * (errSamples * errSamples) / (sigmaSamples * sigmaSamples));

                const float conf = mLiveConfidence.load(std::memory_order_relaxed);
                const double pullGain = (conf >= 0.65f) ? 0.28 : 0.16;

                if (gauss > 0.30 && std::abs(errSamples) > 144) {
                    const double step = pullGain * gauss * static_cast<double>(errSamples);
                    mExpectedBeatSample += static_cast<int64_t>(std::llround(step));
                    const double prevCorr = mPhaseCorrectionSamples.load(std::memory_order_relaxed);
                    mPhaseCorrectionSamples.store(prevCorr + step, std::memory_order_relaxed);
                }
            }
        }

        // Avalia a cada 100 hops (0.5 s) assim que houver >= 2.0 s de janela valida
        if (mRingFilled >= static_cast<int>(2.0 * kEnvRate) && (mHopCounter - mLastEvalHop) >= 100) {
            mLastEvalHop = mHopCounter;

            std::array<float, kRingHops> contiguous{};
            const int n = mRingFilled;
            if (n < kRingHops) {
                std::copy(mFluxRing.begin(), mFluxRing.begin() + n, contiguous.begin());
            } else {
                std::copy(mFluxRing.begin() + mRingPtr, mFluxRing.end(), contiguous.begin());
                std::copy(mFluxRing.begin(), mFluxRing.begin() + mRingPtr, contiguous.begin() + (kRingHops - mRingPtr));
            }

            const int minLag = static_cast<int>(std::floor(kEnvRate * 60.0 / 210.0));
            const int maxLag = static_cast<int>(std::ceil(kEnvRate * 60.0 / 56.0));
            const float estPeriod = estimateWindowPeriod(contiguous.data(), n, minLag, maxLag, kEnvRate);

            if (estPeriod <= 0.0f) {
                mCoasting.store(true, std::memory_order_relaxed);
                const float curConf = mLiveConfidence.load(std::memory_order_relaxed);
                mLiveConfidence.store(std::max(0.0f, curConf * 0.85f), std::memory_order_relaxed);
                return;
            }
            mCoasting.store(false, std::memory_order_relaxed);

            float estBpm = static_cast<float>(60.0 * kEnvRate / static_cast<double>(estPeriod));
            if (!mIsLocked.load(std::memory_order_relaxed)) {
                mLockedBpm.store(estBpm, std::memory_order_relaxed);
                mIsLocked.store(true, std::memory_order_relaxed);
                mLiveConfidence.store(0.55f, std::memory_order_relaxed);
                mLockEpoch.fetch_add(1, std::memory_order_relaxed);
                mBeatPeriodSamples = static_cast<int64_t>(std::llround((60.0 / estBpm) * kSampleRate));
                mExpectedBeatSample = mTotalLiveSamples;
            } else {
                const float curLocked = mLockedBpm.load(std::memory_order_relaxed);
                const float ratio = estBpm / curLocked;
                if (ratio >= 0.48f && ratio <= 0.52f) {
                    estBpm *= 2.0f;
                } else if (ratio >= 1.92f && ratio <= 2.08f) {
                    estBpm *= 0.5f;
                }

                const float relDiff = std::abs(estBpm - curLocked) / curLocked;
                if (relDiff <= 0.03f) {
                    const float updated = 0.88f * curLocked + 0.12f * estBpm;
                    mLockedBpm.store(updated, std::memory_order_relaxed);
                    mBeatPeriodSamples = static_cast<int64_t>(std::llround((60.0 / updated) * kSampleRate));
                    const float curConf = mLiveConfidence.load(std::memory_order_relaxed);
                    mLiveConfidence.store(std::min(1.0f, curConf + 0.12f), std::memory_order_relaxed);
                    mCandidateHits = 0;
                } else {
                    if (mCandidateBpm > 0.0f && std::abs(estBpm - mCandidateBpm) / mCandidateBpm <= 0.035f) {
                        mCandidateHits++;
                        mCandidateBpm = 0.5f * (mCandidateBpm + estBpm);
                    } else {
                        mCandidateBpm = estBpm;
                        mCandidateHits = 1;
                    }
                    if (mCandidateHits >= 2) {
                        mLockedBpm.store(mCandidateBpm, std::memory_order_relaxed);
                        mBeatPeriodSamples = static_cast<int64_t>(std::llround((60.0 / mCandidateBpm) * kSampleRate));
                        mCandidateHits = 0;
                        mLiveConfidence.store(0.65f, std::memory_order_relaxed);
                        mLockEpoch.fetch_add(1, std::memory_order_relaxed);
                        mExpectedBeatSample = mTotalLiveSamples;
                    }
                }
            }
        }
    }

    Biquad mBiquads[4];
    Biquad mMelodicBiquad;
    std::array<std::array<float, 8>, 4> mBandHistory{};
    int mHistPtr = 0;
    float mFluxEma = 0.0f;
    float mMelodicPrevLogE = 0.0f;
    float mMelodicEma = 0.0f;

    std::array<float, kRingHops> mFluxRing{};
    int mRingPtr = 0;
    int mRingFilled = 0;
    int64_t mHopCounter = 0;
    int64_t mLastEvalHop = 0;
    int mSamplesInHop = 0;
    std::array<double, 4> mBandSqAccum{};
    double mMelodicSqAccum = 0.0;

    std::atomic<float> mLockedBpm{120.0f};
    std::atomic<bool> mIsLocked{false};
    std::atomic<bool> mCoasting{false};
    std::atomic<float> mLiveConfidence{0.0f};
    std::atomic<uint32_t> mLockEpoch{0};
    float mCandidateBpm = 0.0f;
    int mCandidateHits = 0;

    std::atomic<double> mPhaseCorrectionSamples{0.0};
    int64_t mExpectedBeatSample = 0;
    int64_t mBeatPeriodSamples = 24000;
    int64_t mTotalLiveSamples = 0;
};

} // namespace stagereaper
