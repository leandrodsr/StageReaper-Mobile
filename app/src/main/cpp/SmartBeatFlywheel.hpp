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

// Versao do payload canonico do beatmap (.beatmap.json). Todas as posicoes sao samples a 48 kHz.
constexpr int kBeatMapPayloadVersion = 4;
constexpr int kBeatMapSampleRate = 48000;

// Candidato de andamento avaliado na prova real (1x, 0.5x, 2x, 1.5x e 2/3x do pulso base).
struct TempoCandidate {
    float bpm = 0.0f;               // BPM do candidato
    float ratio = 1.0f;             // Relacao com o BPM escolhido (1.0, 0.5, 2.0, 1.5, 0.667)
    float adherencePct = 0.0f;      // % de pontos da grade que caem sobre ataques reais
    float stabilityPct = 0.0f;      // % de consistencia entre 1a e 2a metade da musica
    float confidencePct = 0.0f;     // % de confianca combinada (aderencia + estabilidade + margem)
    float scorePct = 0.0f;          // Participacao relativa na pontuacao total dos candidatos (soma = 100)
    float firstHalfBpm = 0.0f;      // BPM medido na 1a metade (0 = sem evidencia)
    float secondHalfBpm = 0.0f;     // BPM medido na 2a metade (0 = sem evidencia)
    int64_t phaseSample = 0;        // Primeira batida da grade deste candidato (samples 48 kHz)
    bool selected = false;          // Candidato escolhido pela deteccao automatica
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

    // Separacao explicita: primeiro som audivel (pos filtro anti-ruido) != grade != Tempo 1
    int64_t firstAudibleSample = -1;        // Primeiro sample com sinal util sustentado (-1 = nao detectado)
    int64_t gridAnchorSample = 0;           // Primeira batida da grade (pode ser anacruse, antes do Tempo 1)
    int64_t downbeatSample = 0;             // Tempo 1 (downbeat) = firstBeatSample
    float noiseFloorDb = -96.0f;            // Piso de ruido estimado (estatica/chiado) em dBFS
    float signalFloorDb = -60.0f;           // Limiar usado para considerar sinal util em dBFS

    // Pontuacao da deteccao automatica (0..100)
    float adherencePct = 0.0f;
    float stabilityPct = 0.0f;
    float confidencePct = 0.0f;
    float firstHalfBpm = 0.0f;
    float secondHalfBpm = 0.0f;
    int tempoChangeCount = 0;               // Mudancas de BPM aceitas (apenas com evidencia persistente)
    int meterChangeCount = 0;               // Mudancas de compasso aceitas (apenas com evidencia persistente)
    std::vector<TempoCandidate> tempoCandidates;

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
        firstAudibleSample = -1;
        gridAnchorSample = 0;
        downbeatSample = 0;
        noiseFloorDb = -96.0f;
        signalFloorDb = -60.0f;
        adherencePct = 0.0f;
        stabilityPct = 0.0f;
        confidencePct = 0.0f;
        firstHalfBpm = 0.0f;
        secondHalfBpm = 0.0f;
        tempoChangeCount = 0;
        meterChangeCount = 0;
        tempoCandidates.clear();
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
        // Os candidatos pertencem ao worker de avaliacao: ele os zera ao perceber a nova geracao.
        mLiveGeneration.fetch_add(1, std::memory_order_acq_rel);
        mPendingPeriodSamples.store(0, std::memory_order_relaxed);
        mPendingRephase.store(false, std::memory_order_relaxed);
        mPhaseCorrectionSamples.store(0.0, std::memory_order_relaxed);
        mExpectedBeatSample = 0;
        mBeatPeriodSamples = static_cast<int64_t>(std::llround((60.0 / clamped) * kSampleRate));
        mTotalLiveSamples = 0;
    }

    void forceLockBpm(float bpm) {
        const float clamped = std::clamp(bpm, 30.0f, 300.0f);
        mLiveGeneration.fetch_add(1, std::memory_order_acq_rel);
        mPendingPeriodSamples.store(0, std::memory_order_relaxed);
        mPendingRephase.store(false, std::memory_order_relaxed);
        mLockedBpm.store(clamped, std::memory_order_relaxed);
        mIsLocked.store(true, std::memory_order_relaxed);
        mCoasting.store(false, std::memory_order_relaxed);
        mLiveConfidence.store(1.0f, std::memory_order_relaxed);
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

    // Executa a estimativa de andamento ao vivo FORA do callback de audio (thread de servico).
    // O callback apenas publica um snapshot da janela de fluxo (troca lock-free por estado atomico);
    // a autocorrelacao pesada e as decisoes de candidato acontecem aqui. Retorna true se avaliou.
    bool serviceLiveEvaluation() {
        int expected = kEvalReady;
        if (!mEvalState.compare_exchange_strong(expected, kEvalConsuming,
                                                std::memory_order_acq_rel,
                                                std::memory_order_relaxed)) {
            return false;
        }
        const int n = mEvalSnapshotLen;
        const uint32_t snapGen = mEvalSnapshotGen;
        float estPeriod = 0.0f;
        if (n > 0) {
            const int minLag = static_cast<int>(std::floor(kEnvRate * 60.0 / 210.0));
            const int maxLag = static_cast<int>(std::ceil(kEnvRate * 60.0 / 56.0));
            estPeriod = estimateWindowPeriod(mEvalSnapshot.data(), n, minLag, maxLag, kEnvRate);
        }
        mEvalState.store(kEvalFree, std::memory_order_release);

        const uint32_t liveGen = mLiveGeneration.load(std::memory_order_acquire);
        if (liveGen != mWorkerGeneration) {
            mWorkerGeneration = liveGen;
            mCandidateBpm = 0.0f;
            mCandidateHits = 0;
        }
        // Snapshot de uma geracao anterior (reset/trava manual no meio): descarta sem efeito colateral.
        if (snapGen != liveGen) return true;

        if (estPeriod <= 0.0f) {
            mCoasting.store(true, std::memory_order_relaxed);
            const float curConf = mLiveConfidence.load(std::memory_order_relaxed);
            mLiveConfidence.store(std::max(0.0f, curConf * 0.85f), std::memory_order_relaxed);
            return true;
        }
        mCoasting.store(false, std::memory_order_relaxed);

        float estBpm = static_cast<float>(60.0 * kEnvRate / static_cast<double>(estPeriod));
        if (!mIsLocked.load(std::memory_order_relaxed)) {
            if (mLiveGeneration.load(std::memory_order_acquire) != snapGen) return true;
            mLockedBpm.store(estBpm, std::memory_order_relaxed);
            mLiveConfidence.store(0.55f, std::memory_order_relaxed);
            mLockEpoch.fetch_add(1, std::memory_order_relaxed);
            mPendingPeriodSamples.store(static_cast<int64_t>(std::llround((60.0 / estBpm) * kSampleRate)),
                                        std::memory_order_relaxed);
            mPendingRephase.store(true, std::memory_order_relaxed);
            mIsLocked.store(true, std::memory_order_release);
            return true;
        }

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
            if (mLiveGeneration.load(std::memory_order_acquire) != snapGen) return true;
            mLockedBpm.store(updated, std::memory_order_relaxed);
            mPendingPeriodSamples.store(static_cast<int64_t>(std::llround((60.0 / updated) * kSampleRate)),
                                        std::memory_order_relaxed);
            const float curConf = mLiveConfidence.load(std::memory_order_relaxed);
            mLiveConfidence.store(std::min(1.0f, curConf + 0.12f), std::memory_order_relaxed);
            mCandidateHits = 0;
            return true;
        }

        // Evidencia persistente: so troca o BPM travado apos 3 avaliacoes seguidas concordantes (~1.5 s)
        if (mCandidateBpm > 0.0f && std::abs(estBpm - mCandidateBpm) / mCandidateBpm <= 0.035f) {
            mCandidateHits++;
            mCandidateBpm = 0.5f * (mCandidateBpm + estBpm);
        } else {
            mCandidateBpm = estBpm;
            mCandidateHits = 1;
        }
        if (mCandidateHits >= kLiveTempoChangeConfirmations) {
            if (mLiveGeneration.load(std::memory_order_acquire) != snapGen) return true;
            mLockedBpm.store(mCandidateBpm, std::memory_order_relaxed);
            mPendingPeriodSamples.store(static_cast<int64_t>(std::llround((60.0 / mCandidateBpm) * kSampleRate)),
                                        std::memory_order_relaxed);
            mPendingRephase.store(true, std::memory_order_relaxed);
            mCandidateHits = 0;
            mLiveConfidence.store(0.65f, std::memory_order_relaxed);
            mLockEpoch.fetch_add(1, std::memory_order_relaxed);
        }
        return true;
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
        std::vector<float> hopRms(static_cast<size_t>(hopCount), 0.0f);

        std::array<std::array<float, 8>, 4> hist{};
        int hPtr = 0;
        float fluxEma = 0.0f;
        float anchorEma = 0.0f;
        float melodicPrevLogE = 0.0f;
        float melodicEma = 0.0f;

        // Pesos calibrados para ataque transiente sem mascaramento por guitarra com drive/pratos
        constexpr float kWeights[4] = {1.40f, 1.32f, 1.12f, 0.68f};
        constexpr float kAnchorWeights[4] = {0.50f, 1.48f, 1.38f, 0.95f};

        // Bloqueador de DC: offset de conversor/encoder nao pode contar como "sinal" no piso anti-ruido
        double dcPrevX = 0.0;
        double dcPrevY = 0.0;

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
                const double dcFree = m - dcPrevX + 0.9995 * dcPrevY;
                dcPrevX = m;
                dcPrevY = dcFree;
                m = dcFree;
                totalSq += m * m;

                for (int b = 0; b < 4; ++b) {
                    const double y = filters[b].process(m);
                    sq[b] += y * y;
                }
                const double ym = melodicFilter.process(m);
                melodicSq += ym * ym;
            }

            hopRms[static_cast<size_t>(h)] = static_cast<float>(std::sqrt(totalSq / static_cast<double>(len)));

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

        // ---------------------------------------------------------------------
        // Filtro anti-ruido / piso de sinal: ignora estatica, chiado, encoder padding e silencio inicial.
        // ---------------------------------------------------------------------
        const SignalGate gate = computeSignalGate(hopRms, envRate);
        result.noiseFloorDb = gate.noiseFloorDb;
        result.signalFloorDb = gate.signalFloorDb;
        if (gate.firstAudibleHop < 0) return result;  // so ruido/silencio: nada a mapear
        const int64_t firstAudibleHop = gate.firstAudibleHop;
        const int64_t lastAudibleHop = gate.lastAudibleHop;
        result.firstAudibleSample = firstAudibleHop * static_cast<int64_t>(hopSize);
        {
            const float floorLin = static_cast<float>(std::pow(10.0, static_cast<double>(gate.signalFloorDb) / 20.0));
            const int64_t guard = 2;
            for (int64_t h = 0; h < hopCount; ++h) {
                const bool outside = (h < firstAudibleHop - guard) || (h > lastAudibleHop + guard);
                const bool belowFloor = hopRms[static_cast<size_t>(h)] < floorLin;
                if (outside || belowFloor) {
                    const size_t hi = static_cast<size_t>(h);
                    onset[hi] = 0.0f;
                    anchorOnset[hi] = 0.0f;
                    melodicOnset[hi] = 0.0f;
                    for (int b = 0; b < 4; ++b) bandOnset[b][hi] = 0.0f;
                }
            }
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
        std::vector<int64_t> windowCenters;
        windowPeriods.reserve(static_cast<size_t>((scanEndHop - scanStartHop) / std::max(1, stepHops)) + 2);
        windowCenters.reserve(windowPeriods.capacity());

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
                windowCenters.push_back(start + segLen / 2);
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

        // Prova real ampliada: 1x, 0.5x, 2x, 1.5x e 2/3x com aderencia, estabilidade (1a vs 2a metade)
        // e confianca. Um candidato alternativo so vence com dominancia clara sobre o pulso base.
        std::vector<CandidateEval> candidateEvals = evaluateTempoCandidates(
            onset,
            bandOnset[0],
            windowPeriods,
            windowCenters,
            scanStartHop,
            scanEndHop,
            baseCandidateP,
            envRate,
            forceVariableMap
        );
        size_t selectedCand = 0;
        for (size_t c = 0; c < candidateEvals.size(); ++c) {
            if (std::abs(candidateEvals[c].ratio - 1.0f) < 1e-3f) {
                selectedCand = c;
                break;
            }
        }
        const size_t baseCandIdx = selectedCand;
        for (size_t c = 0; c < candidateEvals.size(); ++c) {
            if (c == baseCandIdx) continue;
            const CandidateEval& ce = candidateEvals[c];
            const CandidateEval& cur = candidateEvals[selectedCand];
            const bool sesquialtera = std::abs(ce.ratio - 1.5f) < 0.01f || std::abs(ce.ratio - (2.0f / 3.0f)) < 0.01f;
            const double requiredMargin = sesquialtera ? 1.10 : 1.06;
            if (ce.total > cur.total * requiredMargin && ce.stability + 0.05f >= cur.stability) {
                selectedCand = c;
            }
        }
        if (!candidateEvals.empty() && selectedCand != baseCandIdx) {
            // O alternativo venceu: reavalia o leque (0.5x/2x/1.5x/2/3x) em torno do novo pulso,
            // para que a lista publicada seja relativa ao BPM realmente escolhido.
            const float winnerP = candidateEvals[selectedCand].periodHops;
            std::vector<CandidateEval> recentered = evaluateTempoCandidates(
                onset, bandOnset[0], windowPeriods, windowCenters,
                scanStartHop, scanEndHop, winnerP, envRate, forceVariableMap);
            if (!recentered.empty()) {
                size_t winnerIdx = recentered.size();
                for (size_t c = 0; c < recentered.size(); ++c) {
                    if (std::abs(recentered[c].ratio - 1.0f) < 1e-3f) {
                        winnerIdx = c;
                        break;
                    }
                }
                if (winnerIdx < recentered.size()) {
                    candidateEvals = std::move(recentered);
                    selectedCand = winnerIdx;
                }
            }
        }
        if (!candidateEvals.empty()) {
            baseCandidateP = candidateEvals[selectedCand].periodHops;
        }

        std::vector<float> foldedWinPeriods;
        foldedWinPeriods.reserve(windowPeriods.size());
        for (float wp : windowPeriods) {
            const float folded = foldPeriodToReference(wp, baseCandidateP, 0.06f);
            if (folded > 0.0f) foldedWinPeriods.push_back(folded);
        }
        if (foldedWinPeriods.empty()) foldedWinPeriods.push_back(baseCandidateP);
        std::sort(foldedWinPeriods.begin(), foldedWinPeriods.end());
        const float globalPeriodHops = foldedWinPeriods[foldedWinPeriods.size() / 2];

        std::vector<float> localPeriods(static_cast<size_t>(hopCount), globalPeriodHops);
        if (forceVariableMap) {
            float lockedP = globalPeriodHops;
            float candP = 0.0f;
            int candHits = 0;
            int64_t candStartHop = scanStartHop;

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
                            candStartHop = start;
                        }
                        // Evidencia persistente: >= 4 janelas seguidas (~4 s) concordando antes de mudar o BPM.
                        // Confirmada, a mudanca vale desde a primeira janela que a evidenciou (retroativo).
                        if (candHits >= kTempoChangeConfirmWindows) {
                            lockedP = candP;
                            candHits = 0;
                            // Evidencia desde a primeira janela = andamento inicial da musica, nao uma mudanca
                            const bool fromSongStart = candStartHop <= scanStartHop;
                            if (!fromSongStart) result.tempoChangeCount++;
                            // A janela que primeiro evidenciou o andamento novo o contem majoritariamente
                            // a partir do seu centro: e ali que a troca de periodo comeca.
                            const int64_t from = fromSongStart
                                ? 0
                                : std::clamp<int64_t>(candStartHop + winHops / 2, 0, hopCount);
                            const int64_t to = std::clamp<int64_t>(start, from, hopCount);
                            std::fill(localPeriods.begin() + from, localPeriods.begin() + to, lockedP);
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
        // A mediana de intervalos fica presa a resolucao do hop (5 ms). O periodo final vem de um
        // ajuste linear robusto das batidas refinadas (sub-hop) ao longo da musica inteira.
        const double fittedPeriod = fitBeatPeriodSamples(rawBeatSamples, medianDtSec * sampleRate);
        const double fittedBpm = (fittedPeriod > 0.0) ? (60.0 * sampleRate / fittedPeriod) : static_cast<double>(medianBpm);
        const double bpmForMap = (std::abs(fittedBpm - medianBpm) / medianBpm <= 0.03) ? fittedBpm : static_cast<double>(medianBpm);
        // 0.01 BPM de resolucao: < 10 ms de deriva acumulada em 4 minutos de grade travada
        result.primaryBpm = std::clamp(static_cast<float>(std::round(bpmForMap * 100.0) / 100.0), 45.0f, 240.0f);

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
        result.gridAnchorSample = result.beatSamples.front();

        // Publica candidatos em BPM coerente com o BPM final (o escolhido = primaryBpm)
        float selectedAdherence = 0.0f;
        float selectedStability = 0.0f;
        float selectedConfidence = 0.0f;
        if (!candidateEvals.empty()) {
            const CandidateEval& sel = candidateEvals[selectedCand];
            double sumTotal = 0.0;
            for (const CandidateEval& ce : candidateEvals) sumTotal += std::max(0.0, ce.total);
            double bestOther = 0.0;
            for (size_t c = 0; c < candidateEvals.size(); ++c) {
                if (c != selectedCand) bestOther = std::max(bestOther, candidateEvals[c].total);
            }
            const double margin = (sel.total > 1e-9) ? std::clamp((sel.total - bestOther) / sel.total, 0.0, 1.0) : 0.0;

            result.tempoCandidates.reserve(candidateEvals.size());
            for (size_t c = 0; c < candidateEvals.size(); ++c) {
                const CandidateEval& ce = candidateEvals[c];
                TempoCandidate tc;
                const float relToSelected = sel.periodHops / std::max(1e-3f, ce.periodHops);
                tc.ratio = std::round(relToSelected * 1000.0f) / 1000.0f;
                tc.bpm = std::round(result.primaryBpm * relToSelected * 10.0f) / 10.0f;
                tc.adherencePct = std::round(ce.adherence * 1000.0f) / 10.0f;
                tc.stabilityPct = std::round(ce.stability * 1000.0f) / 10.0f;
                tc.scorePct = (sumTotal > 1e-9)
                    ? static_cast<float>(std::round(1000.0 * std::max(0.0, ce.total) / sumTotal) / 10.0)
                    : 0.0f;
                const double candMargin = (c == selectedCand) ? margin : 0.0;
                const float conf = std::clamp(static_cast<float>(
                    0.40 * ce.adherence + 0.25 * ce.stability + 0.20 * std::min(1.0, candMargin * 4.0) + 0.15 * ce.contrast),
                    0.0f, 1.0f);
                tc.confidencePct = std::round(conf * 1000.0f) / 10.0f;
                tc.firstHalfBpm = (ce.halfBpm[0] > 0.0f) ? std::round(ce.halfBpm[0] * 10.0f) / 10.0f : 0.0f;
                tc.secondHalfBpm = (ce.halfBpm[1] > 0.0f) ? std::round(ce.halfBpm[1] * 10.0f) / 10.0f : 0.0f;
                tc.phaseSample = static_cast<int64_t>(std::llround(static_cast<double>(ce.phaseHop) * hopSize));
                tc.selected = (c == selectedCand);
                if (tc.selected) {
                    // A grade publicada e a do mapa final, nao a fase bruta da avaliacao
                    tc.phaseSample = result.gridAnchorSample;
                    selectedAdherence = ce.adherence;
                    selectedStability = ce.stability;
                    selectedConfidence = conf;
                    result.firstHalfBpm = tc.firstHalfBpm;
                    result.secondHalfBpm = tc.secondHalfBpm;
                }
                if (tc.bpm >= 30.0f && tc.bpm <= 300.0f) {
                    result.tempoCandidates.push_back(tc);
                }
            }
            std::sort(result.tempoCandidates.begin(), result.tempoCandidates.end(),
                      [](const TempoCandidate& a, const TempoCandidate& b) {
                          if (a.selected != b.selected) return a.selected;
                          return a.scorePct > b.scorePct;
                      });
        }
        result.adherencePct = std::round(selectedAdherence * 1000.0f) / 10.0f;
        result.stabilityPct = std::round(selectedStability * 1000.0f) / 10.0f;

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
        // Confianca alta exige ataque claro, intervalos regulares E um candidato de BPM minimamente aderente
        const bool candidateTrusted = candidateEvals.empty() || selectedConfidence >= 0.30f;
        result.rhythmicConfidenceHigh = (beatContrast >= 0.14f) && regularEnough && candidateTrusted;
        {
            const float contrastTerm = std::clamp(beatContrast / 0.35f, 0.0f, 1.0f);
            const float overall = 0.55f * selectedConfidence + 0.25f * regularityScore + 0.20f * contrastTerm;
            result.confidencePct = std::round(std::clamp(overall, 0.0f, 1.0f) * 1000.0f) / 10.0f;
        }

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
            // Sem evidencia de acento: o Tempo 1 fica na grade, sem chute de downbeat
            result.firstBeatSample = result.beatSamples.front();
            result.downbeatSample = result.firstBeatSample;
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

        // Evidencia persistente de mudanca de compasso: a janela local e avaliada em TODA batida, e um
        // compasso novo so e aceito apos N downbeats consecutivos em fase (espacados exatamente pelo
        // tamanho do compasso candidato) e com margem clara sobre os demais. A mudanca comeca no
        // primeiro downbeat onde a evidencia surgiu (retroativo), nunca no ponto de confirmacao.
        auto beatsPerBarOf = [](const MeterSpec& m) {
            return (m.den == 8 && m.num == 6) ? 2 : m.num;
        };
        const int requiredConfirmBars = forceVariableMap ? 3 : 4;
        std::vector<std::pair<size_t, MeterSpec>> meterSegments;
        meterSegments.emplace_back(0, activeMeter);
        {
            MeterSpec active = activeMeter;
            MeterSpec pending = activeMeter;
            int consecutive = 0;
            size_t pendingStartIdx = 0;
            size_t lastEvidenceIdx = 0;
            for (size_t i = 8; i + 6 < alignedBeats; ++i) {
                double margin = 1.0;
                const MeterSpec cand = estimateLocalMeter(
                    beatWeights, downbeatBias, rawSubdivs, i,
                    std::min<size_t>(alignedBeats, i + 12), &margin);
                const bool differs = (cand.num != active.num || cand.den != active.den);
                if (!differs || margin < kMeterChangeMinMargin) continue;

                const size_t bpb = static_cast<size_t>(beatsPerBarOf(cand));
                const bool samePending = (consecutive > 0 && cand.num == pending.num && cand.den == pending.den);
                if (samePending && (i - lastEvidenceIdx) == bpb) {
                    consecutive++;
                    lastEvidenceIdx = i;
                } else if (samePending && (i - lastEvidenceIdx) < bpb) {
                    continue;  // mesma barra do candidato: nao conta duas vezes
                } else {
                    pending = cand;
                    consecutive = 1;
                    pendingStartIdx = i;
                    lastEvidenceIdx = i;
                }

                if (consecutive >= requiredConfirmBars) {
                    // A janela olha 12 batidas a frente: a evidencia surge antes da troca real.
                    // Avanca o inicio, em passos de um compasso, ate o primeiro downbeat com acento real.
                    double refBias = 0.0;
                    int refCount = 0;
                    for (size_t k = pendingStartIdx + bpb; k <= lastEvidenceIdx && k < alignedBeats; k += bpb) {
                        refBias += static_cast<double>(downbeatBias[k]);
                        refCount++;
                    }
                    if (refCount > 0) {
                        refBias /= static_cast<double>(refCount);
                        while (pendingStartIdx + bpb <= lastEvidenceIdx &&
                               static_cast<double>(downbeatBias[pendingStartIdx]) < 0.6 * refBias) {
                            pendingStartIdx += bpb;
                        }
                    }
                    meterSegments.emplace_back(pendingStartIdx, pending);
                    active = pending;
                    consecutive = 0;
                    result.meterChangeCount++;
                }
            }
        }

        {
            int currentBar = 1;
            int beatCounterInBar = 1;
            size_t seg = 0;
            MeterSpec meter = meterSegments.front().second;
            for (size_t i = 0; i < alignedBeats; ++i) {
                if (seg + 1 < meterSegments.size() && i == meterSegments[seg + 1].first) {
                    ++seg;
                    meter = meterSegments[seg].second;
                    if (beatCounterInBar != 1) {  // compasso anterior incompleto: fecha e abre o novo
                        currentBar++;
                        beatCounterInBar = 1;
                    }
                }
                result.barNumbers[i] = currentBar;
                result.beatInBars[i] = beatCounterInBar;
                result.timeSigNumerators[i] = meter.num;
                result.timeSigDenominators[i] = meter.den;
                if (beatCounterInBar >= beatsPerBarOf(meter)) {
                    currentBar++;
                    beatCounterInBar = 1;
                } else {
                    beatCounterInBar++;
                }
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

        result.downbeatSample = result.firstBeatSample;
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

    static constexpr int kTempoChangeConfirmWindows = 4;   // ~4 s de janelas concordantes
    static constexpr double kMeterChangeMinMargin = 1.10;   // compasso novo precisa vencer por >= 10%

    struct SignalGate {
        float noiseFloorDb = -96.0f;
        float signalFloorDb = -60.0f;
        int64_t firstAudibleHop = -1;
        int64_t lastAudibleHop = -1;
    };

    struct CandidateEval {
        float periodHops = 0.0f;
        float ratio = 1.0f;          // BPM do candidato / BPM base
        double total = 0.0;          // Pontuacao composta final
        float adherence = 0.0f;      // 0..1
        float stability = 0.0f;      // 0..1
        float contrast = 0.0f;       // 0..1
        float halfBpm[2] = {0.0f, 0.0f};
        double phaseHop = 0.0;
    };

    // Piso de sinal adaptativo: estima o ruido de fundo (percentil baixo dos hops nao digitais),
    // limita entre -66 e -44 dBFS e exige sinal sustentado (>= 60 ms) para marcar o primeiro/ultimo
    // som audivel. Cliques isolados de encoder padding, estatica e chiado nao disparam o inicio.
    static SignalGate computeSignalGate(const std::vector<float>& hopRms, double envRate) {
        SignalGate g;
        const size_t n = hopRms.size();
        if (n == 0) return g;

        std::vector<float> dbs;
        dbs.reserve(n);
        for (float r : hopRms) {
            if (r > 1e-6f) dbs.push_back(20.0f * std::log10(r));  // ignora zero digital (padding)
        }
        if (dbs.size() < 8) return g;
        const size_t pLow = dbs.size() / 20;            // percentil 5
        const size_t pHigh = (dbs.size() * 99) / 100;   // percentil 99
        std::nth_element(dbs.begin(), dbs.begin() + static_cast<std::ptrdiff_t>(pLow), dbs.end());
        const float noiseDb = dbs[pLow];
        std::nth_element(dbs.begin(), dbs.begin() + static_cast<std::ptrdiff_t>(pHigh), dbs.end());
        const float peakDb = dbs[std::min(pHigh, dbs.size() - 1)];

        float floorDb = std::clamp(noiseDb + 8.0f, -66.0f, -44.0f);
        g.noiseFloorDb = noiseDb;
        // Faixa inteira no nivel de ruido (estatica/chiado constante, sem dinamica musical): nada a mapear
        const float dynamicRangeDb = peakDb - noiseDb;
        if (peakDb < -70.0f || (peakDb < -40.0f && dynamicRangeDb < 12.0f)) {
            g.signalFloorDb = floorDb;
            return g;
        }
        // Musica muito baixa: o piso nunca pode cortar o conteudo principal
        floorDb = std::min(floorDb, peakDb - 24.0f);
        g.signalFloorDb = floorDb;

        const float floorLin = static_cast<float>(std::pow(10.0, static_cast<double>(floorDb) / 20.0));
        const float strongLin = floorLin * 2.0f;  // +6 dB: precisa haver conteudo real na janela
        const int sustainHops = std::max(4, static_cast<int>(std::lround(0.060 * envRate)));
        const int needAbove = (sustainHops * 3) / 4;

        auto sustainedFrom = [&](int64_t h, int dir) -> bool {
            int above = 0;
            bool strong = false;
            for (int k = 0; k < sustainHops; ++k) {
                const int64_t idx = h + static_cast<int64_t>(dir * k);
                if (idx < 0 || idx >= static_cast<int64_t>(n)) return false;
                const float r = hopRms[static_cast<size_t>(idx)];
                if (r >= floorLin) above++;
                if (r >= strongLin) strong = true;
            }
            return above >= needAbove && strong;
        };

        for (int64_t h = 0; h < static_cast<int64_t>(n); ++h) {
            if (hopRms[static_cast<size_t>(h)] >= floorLin && sustainedFrom(h, +1)) {
                g.firstAudibleHop = h;
                break;
            }
        }
        if (g.firstAudibleHop < 0) return g;
        for (int64_t h = static_cast<int64_t>(n) - 1; h >= g.firstAudibleHop; --h) {
            if (hopRms[static_cast<size_t>(h)] >= floorLin && sustainedFrom(h, -1)) {
                g.lastAudibleHop = h;
                break;
            }
        }
        if (g.lastAudibleHop < g.firstAudibleHop) g.lastAudibleHop = static_cast<int64_t>(n) - 1;
        return g;
    }

    // Dobra um periodo medido para o equivalente mais proximo da referencia (x1, x2, x0.5, x1.5, x2/3).
    // Retorna o periodo original quando nenhuma relacao cabe na tolerancia.
    static float foldPeriodToReference(float period, float reference, float tolerance) {
        if (period <= 0.0f || reference <= 0.0f) return period;
        static constexpr float kFactors[5] = {1.0f, 2.0f, 0.5f, 1.5f, 2.0f / 3.0f};
        float best = period;
        float bestErr = 1e9f;
        for (float f : kFactors) {
            const float folded = period * f;
            const float err = std::abs(folded - reference) / reference;
            if (err < bestErr) {
                bestErr = err;
                best = folded;
            }
        }
        return (bestErr <= tolerance) ? best : period;
    }

    // Regressao linear (posicao x indice de batida) com rejeicao iterativa de outliers.
    static double fitBeatPeriodSamples(const std::vector<int64_t>& beats, double approxPeriod) {
        if (beats.size() < 8 || approxPeriod <= 1.0) return 0.0;
        std::vector<double> idx(beats.size());
        const double s0 = static_cast<double>(beats.front());
        for (size_t i = 0; i < beats.size(); ++i) {
            idx[i] = std::round((static_cast<double>(beats[i]) - s0) / approxPeriod);
        }
        std::vector<bool> use(beats.size(), true);
        double slope = approxPeriod;
        double intercept = s0;
        for (int iter = 0; iter < 3; ++iter) {
            double n = 0, sx = 0, sy = 0, sxx = 0, sxy = 0;
            for (size_t i = 0; i < beats.size(); ++i) {
                if (!use[i]) continue;
                const double x = idx[i];
                const double y = static_cast<double>(beats[i]);
                n += 1; sx += x; sy += y; sxx += x * x; sxy += x * y;
            }
            const double den = n * sxx - sx * sx;
            if (n < 8 || std::abs(den) < 1e-9) return 0.0;
            slope = (n * sxy - sx * sy) / den;
            intercept = (sy - slope * sx) / n;
            for (size_t i = 0; i < beats.size(); ++i) {
                const double resid = static_cast<double>(beats[i]) - (intercept + slope * idx[i]);
                use[i] = std::abs(resid) <= 0.12 * slope;
            }
        }
        return (slope > 0.0) ? slope : 0.0;
    }

    static double gridPeak(const std::vector<float>& curve, double pos, int radius) {
        return static_cast<double>(localWindowPeak(curve, static_cast<int>(std::lround(pos)), radius));
    }

    // Avalia 1x, 0.5x, 2x, 1.5x e 2/3x do pulso base. Para cada candidato mede:
    //  - aderencia: fracao de pontos da grade (melhor fase) com ataque real
    //  - contraste: energia na batida vs. no meio da batida (pulso vs. subdivisao)
    //  - alinhamento do grave: bumbos que caem na grade ou na colcheia (relacao binaria de subdivisao)
    //  - cobertura: ataques fortes explicados por grade/colcheia/tercina/semicolcheia
    //  - acento: variacao de dinamica periodica (grupos de 2/3/4 batidas)
    //  - estabilidade: BPM e aderencia consistentes entre 1a e 2a metade
    static std::vector<CandidateEval> evaluateTempoCandidates(const std::vector<float>& onset,
                                                             const std::vector<float>& lowOnset,
                                                             const std::vector<float>& windowPeriods,
                                                             const std::vector<int64_t>& windowCenters,
                                                             int64_t startHop,
                                                             int64_t endHop,
                                                             float basePeriodHops,
                                                             double envRate,
                                                             bool tempoMayVary) {
        std::vector<CandidateEval> out;
        if (basePeriodHops <= 1.0f || endHop - startHop < static_cast<int64_t>(3.0 * envRate)) return out;

        const int64_t midHop = startHop + (endHop - startHop) / 2;
        const int tol = std::max(2, static_cast<int>(std::lround(0.028 * envRate)));

        // Picos locais (ataques) e bumbos fortes, usados por cobertura e alinhamento
        std::vector<int> strongOnsets;
        std::vector<int> kicks;
        std::vector<float> peakVals;
        float lowMax = 0.0f;
        for (int64_t h = startHop; h < endHop; ++h) {
            lowMax = std::max(lowMax, lowOnset[static_cast<size_t>(h)]);
        }
        for (int64_t h = std::max<int64_t>(1, startHop); h + 1 < endHop; ++h) {
            const size_t i = static_cast<size_t>(h);
            if (onset[i] > 0.02f && onset[i] >= onset[i - 1] && onset[i] > onset[i + 1]) {
                peakVals.push_back(onset[i]);
            }
        }
        if (peakVals.size() < 8) return out;
        std::vector<float> sortedPeaks = peakVals;
        const size_t p90 = (sortedPeaks.size() * 9) / 10;
        std::nth_element(sortedPeaks.begin(), sortedPeaks.begin() + static_cast<std::ptrdiff_t>(p90), sortedPeaks.end());
        const float peakRef = std::max(0.05f, sortedPeaks[p90]);
        const float hitThr = 0.25f * peakRef;
        for (int64_t h = std::max<int64_t>(1, startHop); h + 1 < endHop; ++h) {
            const size_t i = static_cast<size_t>(h);
            if (onset[i] >= 0.35f * peakRef && onset[i] >= onset[i - 1] && onset[i] > onset[i + 1]) {
                strongOnsets.push_back(static_cast<int>(h));
            }
            if (lowMax > 1e-6f && lowOnset[i] >= 0.30f * lowMax &&
                lowOnset[i] >= lowOnset[i - 1] && lowOnset[i] > lowOnset[i + 1]) {
                kicks.push_back(static_cast<int>(h));
            }
        }

        static constexpr float kRatios[5] = {1.0f, 0.5f, 2.0f, 1.5f, 2.0f / 3.0f};
        for (float ratio : kRatios) {
            const float period = basePeriodHops / ratio;
            const float bpm = static_cast<float>(60.0 * envRate / static_cast<double>(period));
            if (bpm < 45.0f || bpm > 240.0f) continue;
            if (period * 4.0f > static_cast<float>(endHop - startHop)) continue;

            // Melhor fase da grade
            const int phaseSteps = std::max(8, std::min(48, static_cast<int>(period)));
            double bestPhase = 0.0;
            double bestPhaseSum = -1.0;
            for (int k = 0; k < phaseSteps; ++k) {
                const double ph = static_cast<double>(period) * static_cast<double>(k) / static_cast<double>(phaseSteps);
                double sum = 0.0;
                for (double pos = static_cast<double>(startHop) + ph; pos < static_cast<double>(endHop); pos += period) {
                    sum += gridPeak(onset, pos, 1);
                }
                if (sum > bestPhaseSum) {
                    bestPhaseSum = sum;
                    bestPhase = ph;
                }
            }

            CandidateEval ce;
            ce.periodHops = period;
            ce.ratio = ratio;
            ce.phaseHop = static_cast<double>(startHop) + bestPhase;

            int hits[2] = {0, 0};
            int counts[2] = {0, 0};
            double onSum = 0.0, midSum = 0.0;
            std::vector<double> strengths;
            for (double pos = ce.phaseHop; pos < static_cast<double>(endHop); pos += period) {
                const double on = gridPeak(onset, pos, tol);
                const double mid = gridPeak(onset, pos + 0.5 * period, 1);
                const int half = (pos < static_cast<double>(midHop)) ? 0 : 1;
                counts[half]++;
                if (on >= hitThr) hits[half]++;
                onSum += on;
                midSum += mid;
                strengths.push_back(on + 0.6 * gridPeak(lowOnset, pos, tol));
            }
            const int nGrid = counts[0] + counts[1];
            if (nGrid < 4) continue;
            ce.adherence = static_cast<float>(hits[0] + hits[1]) / static_cast<float>(nGrid);
            const float adhHalf0 = counts[0] > 0 ? static_cast<float>(hits[0]) / counts[0] : ce.adherence;
            const float adhHalf1 = counts[1] > 0 ? static_cast<float>(hits[1]) / counts[1] : ce.adherence;
            ce.contrast = static_cast<float>(std::clamp(0.5 + 0.5 * (onSum - midSum) / (onSum + midSum + 1e-9), 0.0, 1.0));

            auto nearGrid = [&](int h, double divisor) {
                const double sub = static_cast<double>(period) / divisor;
                const double rel = (static_cast<double>(h) - ce.phaseHop) / sub;
                const double dist = std::abs(rel - std::round(rel)) * sub;
                return dist <= static_cast<double>(tol);
            };
            int kicksOn = 0;
            for (int kh : kicks) {
                if (nearGrid(kh, 2.0)) kicksOn++;  // grade ou colcheia
            }
            const float lowAlign = kicks.empty() ? 0.5f : static_cast<float>(kicksOn) / static_cast<float>(kicks.size());
            int covered = 0;
            for (int oh : strongOnsets) {
                if (nearGrid(oh, 4.0) || nearGrid(oh, 3.0)) covered++;
            }
            const float coverage = strongOnsets.empty() ? 0.5f : static_cast<float>(covered) / static_cast<float>(strongOnsets.size());

            float accent = 0.0f;
            {
                double mean = 0.0;
                for (double v : strengths) mean += v;
                mean /= static_cast<double>(strengths.size());
                double totVar = 0.0;
                for (double v : strengths) totVar += (v - mean) * (v - mean);
                if (totVar > 1e-12) {
                    for (int gsz = 2; gsz <= 4; ++gsz) {
                        double gSum[4] = {0, 0, 0, 0};
                        int gCnt[4] = {0, 0, 0, 0};
                        for (size_t k = 0; k < strengths.size(); ++k) {
                            gSum[k % gsz] += strengths[k];
                            gCnt[k % gsz]++;
                        }
                        double between = 0.0;
                        for (int g = 0; g < gsz; ++g) {
                            if (gCnt[g] == 0) continue;
                            const double gm = gSum[g] / gCnt[g];
                            between += gCnt[g] * (gm - mean) * (gm - mean);
                        }
                        accent = std::max(accent, static_cast<float>(between / totVar));
                    }
                }
            }

            // BPM por metade a partir das janelas de autocorrelacao dobradas para este candidato
            for (int half = 0; half < 2; ++half) {
                std::vector<float> folded;
                for (size_t w = 0; w < windowPeriods.size() && w < windowCenters.size(); ++w) {
                    const int wHalf = (windowCenters[w] < midHop) ? 0 : 1;
                    if (wHalf != half) continue;
                    const float f = foldPeriodToReference(windowPeriods[w], period, 0.05f);
                    if (std::abs(f - period) / period <= 0.05f) folded.push_back(f);
                }
                if (folded.size() >= 2) {
                    std::nth_element(folded.begin(), folded.begin() + static_cast<std::ptrdiff_t>(folded.size() / 2), folded.end());
                    ce.halfBpm[half] = static_cast<float>(60.0 * envRate / static_cast<double>(folded[folded.size() / 2]));
                }
            }
            float drift = 0.05f;  // sem evidencia nas duas metades: penalidade leve
            if (ce.halfBpm[0] > 0.0f && ce.halfBpm[1] > 0.0f) {
                drift = std::abs(ce.halfBpm[0] - ce.halfBpm[1]) / bpm;
            }
            // Mapa variavel: mudanca de andamento e esperada; a estabilidade passa a medir so a
            // consistencia de aderencia entre as metades (o BPM por metade continua reportado).
            if (tempoMayVary) drift = 0.0f;
            ce.stability = std::clamp(1.0f - 8.0f * drift - 0.8f * std::abs(adhHalf0 - adhHalf1), 0.0f, 1.0f);

            const double z = (static_cast<double>(bpm) - 118.0) / 40.0;
            const double prior = 0.88 + 0.12 * std::exp(-0.5 * z * z);
            const double base = 0.42 * ce.adherence + 0.20 * ce.contrast + 0.16 * lowAlign +
                                0.12 * coverage + 0.10 * accent;
            ce.total = base * prior * (0.85 + 0.15 * static_cast<double>(ce.stability));
            out.push_back(ce);
        }
        return out;
    }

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
                                        size_t endIdx,
                                        double* outMargin = nullptr) {
        MeterSpec best{4, 4};
        if (outMargin) *outMargin = 1.0;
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
                if (outMargin) {
                    const double oddMean = oddSum / oddCnt;
                    const double evenMean = evenSum / evenCnt;
                    *outMargin = (std::abs(oddMean) > 1e-9) ? std::max(1.0, evenMean / oddMean) : 2.0;
                }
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
            bestScore = s5;
            best = MeterSpec{5, 4};
        }
        if (outMargin) {
            double other = -1e18;
            if (!(best.num == 4)) other = std::max(other, s4);
            if (!(best.num == 3)) other = std::max(other, s3);
            if (!(best.num == 5)) other = std::max(other, s5);
            *outMargin = (other > 1e-9) ? (bestScore / other) : 2.0;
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
        // Aplica decisoes publicadas pelo worker (periodo novo / re-fase) no proprio thread de audio.
        const int64_t pendingPeriod = mPendingPeriodSamples.exchange(0, std::memory_order_acq_rel);
        if (pendingPeriod > 0) {
            mBeatPeriodSamples = pendingPeriod;
        }
        if (mPendingRephase.exchange(false, std::memory_order_acq_rel)) {
            mExpectedBeatSample = mTotalLiveSamples;
        }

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

        // A cada 100 hops (0.5 s), com >= 2.0 s de janela valida, publica um snapshot para o worker.
        // Nada de autocorrelacao aqui: o callback de audio so copia 640 floats se o slot estiver livre.
        if (mRingFilled >= static_cast<int>(2.0 * kEnvRate) && (mHopCounter - mLastEvalHop) >= 100) {
            int expected = kEvalFree;
            if (mEvalState.compare_exchange_strong(expected, kEvalWriting,
                                                   std::memory_order_acquire,
                                                   std::memory_order_relaxed)) {
                mLastEvalHop = mHopCounter;
                const int n = mRingFilled;
                if (n < kRingHops) {
                    std::copy(mFluxRing.begin(), mFluxRing.begin() + n, mEvalSnapshot.begin());
                } else {
                    std::copy(mFluxRing.begin() + mRingPtr, mFluxRing.end(), mEvalSnapshot.begin());
                    std::copy(mFluxRing.begin(), mFluxRing.begin() + mRingPtr,
                              mEvalSnapshot.begin() + (kRingHops - mRingPtr));
                }
                mEvalSnapshotLen = n;
                mEvalSnapshotGen = mLiveGeneration.load(std::memory_order_relaxed);
                mEvalState.store(kEvalReady, std::memory_order_release);
            }
        }
    }

    static constexpr int kEvalFree = 0;
    static constexpr int kEvalWriting = 1;
    static constexpr int kEvalReady = 2;
    static constexpr int kEvalConsuming = 3;
    static constexpr int kLiveTempoChangeConfirmations = 3;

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

    // Troca lock-free callback -> worker (snapshot da janela de fluxo)
    std::array<float, kRingHops> mEvalSnapshot{};
    int mEvalSnapshotLen = 0;
    uint32_t mEvalSnapshotGen = 0;
    std::atomic<int> mEvalState{kEvalFree};
    std::atomic<uint32_t> mLiveGeneration{0};
    std::atomic<int64_t> mPendingPeriodSamples{0};
    std::atomic<bool> mPendingRephase{false};

    // Estado exclusivo do worker de avaliacao (nunca tocado pelo callback de audio)
    uint32_t mWorkerGeneration = 0;
    float mCandidateBpm = 0.0f;
    int mCandidateHits = 0;

    std::atomic<double> mPhaseCorrectionSamples{0.0};
    int64_t mExpectedBeatSample = 0;
    int64_t mBeatPeriodSamples = 24000;
    int64_t mTotalLiveSamples = 0;
};

} // namespace stagereaper
