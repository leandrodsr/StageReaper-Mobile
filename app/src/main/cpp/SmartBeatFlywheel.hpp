#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <vector>

namespace stagereaper {

struct VsBeatMap {
    std::vector<int64_t> beatSamples;   // Posicao exata de cada batida em samples (48 kHz)
    std::vector<float> localBpms;       // BPM instantaneo em cada trecho
    float primaryBpm = 120.0f;          // BPM predominante com precisao decimal
    int detectedSubdivision = 1;        // 1=seminima, 2=colcheia, 3=tercina, 4=semicolcheia
    bool valid = false;

    void clear() {
        beatSamples.clear();
        localBpms.clear();
        primaryBpm = 120.0f;
        detectedSubdivision = 1;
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
        mFluxRing.fill(0.0f);
        mRingPtr = 0;
        mRingFilled = 0;
        mHopCounter = 0;
        mLastEvalHop = 0;
        mSamplesInHop = 0;
        mBandSqAccum.fill(0.0);

        const float clamped = std::clamp(initialBpm, 55.0f, 220.0f);
        mLockedBpm.store(clamped, std::memory_order_relaxed);
        mIsLocked.store(false, std::memory_order_relaxed);
        mCoasting.store(false, std::memory_order_relaxed);
        mCandidateBpm = 0.0f;
        mCandidateHits = 0;
        mPhaseCorrectionSamples.store(0.0, std::memory_order_relaxed);
        mExpectedBeatSample = 0;
        mBeatPeriodSamples = static_cast<int64_t>(std::llround((60.0 / clamped) * kSampleRate));
        mTotalLiveSamples = 0;
    }

    // Trava manualmente o volante (usado quando o usuario aperta -1, +1 ou TAP)
    void forceLockBpm(float bpm) {
        const float clamped = std::clamp(bpm, 55.0f, 220.0f);
        mLockedBpm.store(clamped, std::memory_order_relaxed);
        mIsLocked.store(true, std::memory_order_relaxed);
        mCoasting.store(false, std::memory_order_relaxed);
        mCandidateBpm = 0.0f;
        mCandidateHits = 0;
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

    // Retorna e consome o micro-ajuste de fase (em samples) calculado pela janela gaussiana
    int64_t consumePhaseCorrectionSamples() {
        const double corr = mPhaseCorrectionSamples.exchange(0.0, std::memory_order_relaxed);
        return static_cast<int64_t>(std::llround(corr));
    }

    // =========================================================================
    // 1. MOTOR TEMPO REAL (Oboe Callback): Zero alocacao de memoria, lock-free
    // =========================================================================
    void processLiveMonoFrames(const float* mono, int numFrames) noexcept {
        if (!mono || numFrames <= 0) return;

        for (int i = 0; i < numFrames; ++i) {
            const double x = static_cast<double>(mono[i]);
            const double y0 = mBiquads[0].process(x);
            const double y1 = mBiquads[1].process(x);
            const double y2 = mBiquads[2].process(x);
            const double y3 = mBiquads[3].process(x);

            mBandSqAccum[0] += y0 * y0;
            mBandSqAccum[1] += y1 * y1;
            mBandSqAccum[2] += y2 * y2;
            mBandSqAccum[3] += y3 * y3;
            mSamplesInHop++;
            mTotalLiveSamples++;

            if (mSamplesInHop >= kHopSize) {
                finalizeLiveHop();
                mSamplesInHop = 0;
                mBandSqAccum.fill(0.0);
            }
        }
    }

    // =========================================================================
    // 2. MOTOR OFFLINE PARA VS (IA/Suno, sem bateria, viradas de andamento)
    // =========================================================================
    static VsBeatMap analyzeVsPcm(const float* interleavedData,
                                  int64_t totalFrames,
                                  int numChannels,
                                  double sampleRate = kSampleRate) {
        VsBeatMap result;
        if (!interleavedData || numChannels <= 0 || sampleRate <= 8000.0) {
            return result;
        }
        if (totalFrames < static_cast<int64_t>(sampleRate * 2.5)) {
            return result;
        }

        const int hopSize = std::max(64, static_cast<int>(std::llround(sampleRate * 0.005))); // 5 ms
        const double envRate = sampleRate / static_cast<double>(hopSize);

        Biquad filters[4];
        setupBiquadBank(filters, sampleRate);

        const int64_t hopCount = (totalFrames + hopSize - 1) / hopSize;
        std::vector<float> onset(static_cast<size_t>(hopCount), 0.0f);
        std::array<std::array<float, 8>, 4> hist{};
        int hPtr = 0;
        float fluxEma = 0.0f;
        constexpr float kWeights[4] = {1.20f, 1.30f, 1.20f, 0.90f};

        for (int64_t h = 0; h < hopCount; ++h) {
            const int64_t s0 = h * hopSize;
            const int64_t s1 = std::min<int64_t>(totalFrames, s0 + hopSize);
            const int64_t len = s1 - s0;
            if (len <= 0) break;

            double sq[4] = {0.0, 0.0, 0.0, 0.0};
            for (int64_t f = s0; f < s1; ++f) {
                double m = 0.0;
                const int64_t base = f * numChannels;
                for (int c = 0; c < numChannels; ++c) {
                    m += static_cast<double>(interleavedData[base + c]);
                }
                m /= static_cast<double>(numChannels);

                for (int b = 0; b < 4; ++b) {
                    const double y = filters[b].process(m);
                    sq[b] += y * y;
                }
            }

            float flux = 0.0f;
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
                flux += kWeights[b] * (0.60f * rise + 0.40f * slope);
            }
            hPtr = (hPtr + 1) % 8;

            fluxEma = 0.92f * fluxEma + 0.08f * flux;
            onset[static_cast<size_t>(h)] = std::max(0.0f, flux - 0.85f * fluxEma);
        }

        float maxOnset = 0.0f;
        for (float v : onset) {
            maxOnset = std::max(maxOnset, v);
        }
        if (maxOnset <= 1e-6f) return result;
        for (float& v : onset) {
            v /= maxOnset;
        }

        // Periodo local por janelas com Volante de Inercia + Trava Anti-Oitava
        const int minLag = static_cast<int>(std::floor(envRate * 60.0 / 205.0));
        const int maxLag = static_cast<int>(std::ceil(envRate * 60.0 / 62.0));
        const int winHops = static_cast<int>(3.2 * envRate);
        const int stepHops = static_cast<int>(1.0 * envRate);

        std::vector<float> localPeriods(static_cast<size_t>(hopCount), 0.0f);
        float lockedP = 0.0f;
        float candP = 0.0f;
        int candHits = 0;

        for (int64_t start = 0; start < hopCount; start += stepHops) {
            const int64_t end = std::min<int64_t>(hopCount, start + winHops);
            if (end - start < static_cast<int64_t>(2.0 * envRate)) {
                if (start > 0) {
                    std::fill(localPeriods.begin() + start,
                              localPeriods.begin() + end,
                              localPeriods[static_cast<size_t>(start - 1)]);
                }
                continue;
            }

            const float estP = estimateWindowPeriod(
                onset.data() + start,
                static_cast<int>(end - start),
                minLag,
                maxLag,
                envRate
            );

            if (estP <= 0.0f) {
                std::fill(localPeriods.begin() + start, localPeriods.begin() + end, lockedP);
                continue;
            }

            if (lockedP <= 0.0f) {
                lockedP = estP;
            } else {
                // Dobra oitava (0.5x ou 2.0x) de volta para o pulso travado
                float foldedP = estP;
                const float ratio = foldedP / lockedP;
                if (ratio >= 0.48f && ratio <= 0.52f) {
                    foldedP *= 2.0f;
                } else if (ratio >= 1.92f && ratio <= 2.08f) {
                    foldedP *= 0.5f;
                }

                const float relDiff = std::abs(foldedP - lockedP) / lockedP;
                if (relDiff <= 0.035f) {
                    lockedP = 0.82f * lockedP + 0.18f * foldedP;
                    candHits = 0;
                } else {
                    if (candP > 0.0f && std::abs(foldedP - candP) / candP <= 0.045f) {
                        candHits++;
                        candP = 0.5f * (candP + foldedP);
                    } else {
                        candP = foldedP;
                        candHits = 1;
                    }
                    if (candHits >= 2) {
                        lockedP = candP;
                        candHits = 0;
                    }
                }
            }

            const int64_t fillEnd = std::min<int64_t>(hopCount, start + stepHops);
            std::fill(localPeriods.begin() + start, localPeriods.begin() + fillEnd, lockedP);
            if (end == hopCount) {
                std::fill(localPeriods.begin() + start, localPeriods.end(), lockedP);
            }
        }

        // Preenche introducao silenciosa retroativamente
        int64_t firstValid = -1;
        for (int64_t h = 0; h < hopCount; ++h) {
            if (localPeriods[static_cast<size_t>(h)] > 0.0f) {
                firstValid = h;
                break;
            }
        }
        if (firstValid < 0) return result;
        std::fill(localPeriods.begin(),
                  localPeriods.begin() + firstValid,
                  localPeriods[static_cast<size_t>(firstValid)]);
        for (int64_t h = 1; h < hopCount; ++h) {
            if (localPeriods[static_cast<size_t>(h)] <= 0.0f) {
                localPeriods[static_cast<size_t>(h)] = localPeriods[static_cast<size_t>(h - 1)];
            }
        }

        // Programacao Dinamica (Viterbi) para tracar batidas com elasticidade controlada
        std::vector<float> cumScore = onset;
        std::vector<int> backlink(static_cast<size_t>(hopCount), -1);
        constexpr float kTightness = 20.0f;

        for (int h = minLag; h < static_cast<int>(hopCount); ++h) {
            const float p = localPeriods[static_cast<size_t>(h)];
            const int sMin = std::max(0, h - static_cast<int>(std::lround(p * 1.45f)));
            const int sMax = std::max(0, h - static_cast<int>(std::lround(p * 0.60f)));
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

        const int tailStart = std::max(0, static_cast<int>(hopCount) - static_cast<int>(1.5f * maxLag));
        int curr = tailStart;
        for (int h = tailStart + 1; h < static_cast<int>(hopCount); ++h) {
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
        if (beatHops.size() < 4) return result;

        // Alinhamento no "Pe do Ataque" (Attack-Foot) para violao/piano/pads sem bateria
        result.beatSamples.reserve(beatHops.size());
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
            result.beatSamples.push_back(static_cast<int64_t>(std::llround(refined * hopSize)));
        }

        // Calcula BPMs locais, BPM mediano e subdivisao predominante
        std::vector<float> bpms;
        bpms.reserve(result.beatSamples.size());
        result.localBpms.resize(result.beatSamples.size(), 120.0f);

        for (size_t i = 0; i + 1 < result.beatSamples.size(); ++i) {
            const double dtSec = static_cast<double>(result.beatSamples[i + 1] - result.beatSamples[i]) / sampleRate;
            if (dtSec > 0.20 && dtSec < 1.50) {
                const float b = static_cast<float>(60.0 / dtSec);
                bpms.push_back(b);
                result.localBpms[i] = b;
            }
        }
        if (!bpms.empty()) {
            result.localBpms.back() = bpms.back();
            std::vector<float> sorted = bpms;
            std::nth_element(sorted.begin(), sorted.begin() + sorted.size() / 2, sorted.end());
            result.primaryBpm = sorted[sorted.size() / 2];
        }

        result.detectedSubdivision = detectSubdivision(onset, beatHops);
        result.valid = true;
        return result;
    }

private:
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
        makeLowpass(bank[0], 150.0, 0.7071, sampleRate);    // Bumbo / Baixo
        makeBandpass(bank[1], 480.0, 1.1, sampleRate);      // Violao / Caixa / Corpo
        makeBandpass(bank[2], 1800.0, 1.2, sampleRate);     // Ataque de palheta / Voz / Esteira
        makeHighpass(bank[3], 4200.0, 0.7071, sampleRate);  // Chimbal / Pratos / Brilho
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
        // Silencio ou ponte ambiente sem ataques -> retorna 0 (ativa modo inercia)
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
            const float z = (bpm - 126.0f) / 44.0f;
            const float prior = std::exp(-0.5f * z * z);
            const float adj = c * (0.68f + 0.32f * prior);
            scores[lag] = adj;

            if (adj > bestScore) {
                bestScore = adj;
                bestLag = lag;
            }
        }

        if (bestLag <= 0 || bestScore < 0.10f) return 0.0f;

        // Desambiguacao de oitava: evita cair na metade do tempo (kick-to-kick)
        const int halfLag = static_cast<int>(std::lround(bestLag * 0.5f));
        if (halfLag >= minLag && halfLag <= safeMaxLag) {
            const int loH = std::max(minLag, halfLag - 2);
            const int hiH = std::min(safeMaxLag, halfLag + 2);
            int subIdx = loH;
            for (int k = loH + 1; k <= hiH; ++k) {
                if (rawCorr[k] > rawCorr[subIdx]) {
                    subIdx = k;
                }
            }
            const float subBpm = static_cast<float>(60.0 * envRate / static_cast<double>(subIdx));
            if (subBpm >= 92.0f && subBpm <= 185.0f && rawCorr[subIdx] >= 0.52f * rawCorr[bestLag]) {
                bestLag = subIdx;
            }
        }

        // Interpolacao parabolica sub-hop (precisao decimal)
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

    static int detectSubdivision(const std::vector<float>& onset, const std::vector<int>& beatHops) {
        if (beatHops.size() < 8) return 1;
        double e2 = 0.0, e3 = 0.0, e4 = 0.0;
        int count = 0;

        for (size_t i = 2; i + 1 < beatHops.size(); ++i) {
            const int b0 = beatHops[i];
            const int b1 = beatHops[i + 1];
            const int span = b1 - b0;
            if (span < 12 || span > 220) continue;

            // Colcheia (1/2)
            const int h2 = b0 + span / 2;
            if (h2 < static_cast<int>(onset.size())) {
                e2 += static_cast<double>(onset[static_cast<size_t>(h2)]);
            }

            // Tercina (1/3 e 2/3)
            const int h3a = b0 + span / 3;
            const int h3b = b0 + (2 * span) / 3;
            if (h3b < static_cast<int>(onset.size())) {
                e3 += 0.5 * (static_cast<double>(onset[static_cast<size_t>(h3a)]) +
                             static_cast<double>(onset[static_cast<size_t>(h3b)]));
            }

            // Semicolcheia (1/4 e 3/4)
            const int h4a = b0 + span / 4;
            const int h4b = b0 + (3 * span) / 4;
            if (h4b < static_cast<int>(onset.size())) {
                e4 += 0.5 * (static_cast<double>(onset[static_cast<size_t>(h4a)]) +
                             static_cast<double>(onset[static_cast<size_t>(h4b)]));
            }

            count++;
        }
        if (count == 0) return 1;
        e2 /= static_cast<double>(count);
        e3 /= static_cast<double>(count);
        e4 /= static_cast<double>(count);

        if (e4 > 0.22 && e4 > e3 * 1.15) return 4;
        if (e3 > 0.24 && e3 > e2 * 1.15) return 3;
        if (e2 > 0.20) return 2;
        return 1;
    }

    void finalizeLiveHop() noexcept {
        constexpr float kWeights[4] = {1.20f, 1.30f, 1.20f, 0.90f};
        float flux = 0.0f;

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
            flux += kWeights[b] * (0.60f * rise + 0.40f * slope);
        }
        mHistPtr = (mHistPtr + 1) % 8;

        mFluxEma = 0.92f * mFluxEma + 0.08f * flux;
        const float cleanF = std::max(0.0f, flux - 0.85f * mFluxEma);

        mFluxRing[mRingPtr] = cleanF;
        mRingPtr = (mRingPtr + 1) % kRingHops;
        mRingFilled = std::min(kRingHops, mRingFilled + 1);
        mHopCounter++;

        // Janela Gaussiana estilo B-Keeper para micro-sincronia de fase em ataques fortes
        if (mIsLocked.load(std::memory_order_relaxed) && cleanF > 0.35f && mBeatPeriodSamples > 0) {
            if (mExpectedBeatSample == 0) {
                mExpectedBeatSample = mTotalLiveSamples;
            } else {
                while (mTotalLiveSamples - mExpectedBeatSample > mBeatPeriodSamples / 2) {
                    mExpectedBeatSample += mBeatPeriodSamples;
                }
                const int64_t errSamples = mTotalLiveSamples - mExpectedBeatSample;
                const double sigmaSamples = 0.09 * static_cast<double>(mBeatPeriodSamples);
                const double gauss = std::exp(-0.5 * (errSamples * errSamples) / (sigmaSamples * sigmaSamples));

                // So corrige se o ataque caiu dentro da janela gaussiana (ignora contratempos)
                // e ignora micro-desvios < 4 ms (192 samples) para manter o clique firme
                if (gauss > 0.35 && std::abs(errSamples) > 192) {
                    const double step = 0.18 * gauss * static_cast<double>(errSamples);
                    mExpectedBeatSample += static_cast<int64_t>(std::llround(step));
                    const double prevCorr = mPhaseCorrectionSamples.load(std::memory_order_relaxed);
                    mPhaseCorrectionSamples.store(prevCorr + step, std::memory_order_relaxed);
                }
            }
        }

        // Reavalia o periodo do Volante de Inercia a cada 0.8 s (160 hops)
        if (mRingFilled >= static_cast<int>(2.4 * kEnvRate) && (mHopCounter - mLastEvalHop) >= 160) {
            mLastEvalHop = mHopCounter;

            std::array<float, kRingHops> contiguous{};
            const int n = mRingFilled;
            if (n < kRingHops) {
                std::copy(mFluxRing.begin(), mFluxRing.begin() + n, contiguous.begin());
            } else {
                std::copy(mFluxRing.begin() + mRingPtr, mFluxRing.end(), contiguous.begin());
                std::copy(mFluxRing.begin(), mFluxRing.begin() + mRingPtr, contiguous.begin() + (kRingHops - mRingPtr));
            }

            const int minLag = static_cast<int>(std::floor(kEnvRate * 60.0 / 205.0));
            const int maxLag = static_cast<int>(std::ceil(kEnvRate * 60.0 / 62.0));
            const float estPeriod = estimateWindowPeriod(contiguous.data(), n, minLag, maxLag, kEnvRate);

            if (estPeriod <= 0.0f) {
                // Silencio / ponte ambiente -> entra em modo Inercia (Coast)
                mCoasting.store(true, std::memory_order_relaxed);
                return;
            }
            mCoasting.store(false, std::memory_order_relaxed);

            float estBpm = static_cast<float>(60.0 * kEnvRate / static_cast<double>(estPeriod));
            if (!mIsLocked.load(std::memory_order_relaxed)) {
                mLockedBpm.store(estBpm, std::memory_order_relaxed);
                mIsLocked.store(true, std::memory_order_relaxed);
                mBeatPeriodSamples = static_cast<int64_t>(std::llround((60.0 / estBpm) * kSampleRate));
                mExpectedBeatSample = mTotalLiveSamples;
            } else {
                const float curLocked = mLockedBpm.load(std::memory_order_relaxed);
                // Trava anti-oitava
                const float ratio = estBpm / curLocked;
                if (ratio >= 0.48f && ratio <= 0.52f) {
                    estBpm *= 2.0f;
                } else if (ratio >= 1.92f && ratio <= 2.08f) {
                    estBpm *= 0.5f;
                }

                const float relDiff = std::abs(estBpm - curLocked) / curLocked;
                if (relDiff <= 0.035f) {
                    const float updated = 0.85f * curLocked + 0.15f * estBpm;
                    mLockedBpm.store(updated, std::memory_order_relaxed);
                    mBeatPeriodSamples = static_cast<int64_t>(std::llround((60.0 / updated) * kSampleRate));
                    mCandidateHits = 0;
                } else {
                    if (mCandidateBpm > 0.0f && std::abs(estBpm - mCandidateBpm) / mCandidateBpm <= 0.045f) {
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
                        mExpectedBeatSample = mTotalLiveSamples;
                    }
                }
            }
        }
    }

    Biquad mBiquads[4];
    std::array<std::array<float, 8>, 4> mBandHistory{};
    int mHistPtr = 0;
    float mFluxEma = 0.0f;

    std::array<float, kRingHops> mFluxRing{};
    int mRingPtr = 0;
    int mRingFilled = 0;
    int64_t mHopCounter = 0;
    int64_t mLastEvalHop = 0;
    int mSamplesInHop = 0;
    std::array<double, 4> mBandSqAccum{};

    std::atomic<float> mLockedBpm{120.0f};
    std::atomic<bool> mIsLocked{false};
    std::atomic<bool> mCoasting{false};
    float mCandidateBpm = 0.0f;
    int mCandidateHits = 0;

    std::atomic<double> mPhaseCorrectionSamples{0.0};
    int64_t mExpectedBeatSample = 0;
    int64_t mBeatPeriodSamples = 24000;
    int64_t mTotalLiveSamples = 0;
};

} // namespace stagereaper
