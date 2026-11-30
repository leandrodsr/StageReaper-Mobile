#include "AudioEngine.h"
#include <algorithm>
#include <array>
#include <cmath>
#include <cstring>
#include <complex>
#include <utility>

namespace {
    constexpr float kPi = 3.14159265358979323846f;
    constexpr float kTwoPi = 6.28318530717958647692f;
    constexpr size_t kPitchBufferSize = 2048;

    inline float clampf(float v, float lo, float hi) {
        return std::max(lo, std::min(hi, v));
    }

    inline int16_t floatToInt16(float sample) {
        float clamped = clampf(sample, -1.0f, 1.0f);
        return static_cast<int16_t>(clamped * 32767.0f);
    }

    void configureBandPass(float centerHz, float q, float sampleRate,
                           float& b0, float& b1, float& b2, float& a1, float& a2) {
        float w0 = kTwoPi * centerHz / std::max(8000.0f, sampleRate);
        float alpha = std::sin(w0) / (2.0f * q);
        float cosw0 = std::cos(w0);
        float a0 = 1.0f + alpha;
        b0 = alpha / a0;
        b1 = 0.0f;
        b2 = -alpha / a0;
        a1 = (-2.0f * cosw0) / a0;
        a2 = (1.0f - alpha) / a0;
    }
}

AudioEngine::AudioEngine()
    : mPitchWindow(kPitchBufferSize, 0.0f),
      mRecordRing(kRecordRingSize, 0),
      mOutBusRing(kOutBusRingFrames * 2, 0.0f),
      mMonitorRing(kMonitorRingFrames * 2, 0.0f) {
    // A análise do VS roda em uma thread dedicada, nunca no callback do Oboe.
    mBeatAnalysisThread = std::thread(&AudioEngine::beatAnalysisLoop, this);
}

AudioEngine::~AudioEngine() {
    stopEngine();
    {
        std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
        mStopBeatAnalysis = true;
        mBeatAnalysisPending = false;
        ++mBeatAnalysisGeneration;
    }
    mBeatAnalysisCv.notify_one();
    if (mBeatAnalysisThread.joinable()) mBeatAnalysisThread.join();
}

bool AudioEngine::startEngine(bool enableInput, bool enableOutput) {
    std::lock_guard<std::mutex> lock(mStreamLock);
    mInputEnabled.store(enableInput);
    mOutputEnabled.store(enableOutput);

    bool outOk = openOutputStream();
    bool inOk = true;
    if (enableInput) {
        inOk = openInputStream();
    }
    return outOk && inOk;
}

void AudioEngine::stopEngine() {
    std::lock_guard<std::mutex> lock(mStreamLock);
    mIsRecording.store(false);
    mCountInBeatsRemaining.store(0);
    closeInputStream();
    closeOutputStream();
}

void AudioEngine::restartOnDeviceChange() {
    std::lock_guard<std::mutex> lock(mStreamLock);
    closeInputStream();
    closeOutputStream();
    openOutputStream();
    if (mInputEnabled.load()) {
        openInputStream();
    }
}

bool AudioEngine::openOutputStream() {
    closeOutputStream();

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setFormat(oboe::AudioFormat::Float)
           ->setChannelCount(oboe::ChannelCount::Stereo)
           ->setSampleRate(48000)
           ->setUsage(oboe::Usage::Media)
           ->setContentType(oboe::ContentType::Music)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    oboe::Result result = builder.openStream(mOutputStream);
    if (result != oboe::Result::OK || !mOutputStream) {
        return false;
    }

    mOutputSampleRate.store(mOutputStream->getSampleRate());
    mOutputStream->setBufferSizeInFrames(mOutputStream->getFramesPerBurst() * 2);

    result = mOutputStream->requestStart();
    return result == oboe::Result::OK;
}

bool AudioEngine::openInputStream() {
    closeInputStream();

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Input)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setFormat(oboe::AudioFormat::I16)
           ->setInputPreset(oboe::InputPreset::Unprocessed)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    oboe::Result result = builder.openStream(mInputStream);
    if (result != oboe::Result::OK || !mInputStream) {
        oboe::AudioStreamBuilder fallbackBuilder;
        fallbackBuilder.setDirection(oboe::Direction::Input)
                       ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                       ->setSharingMode(oboe::SharingMode::Shared)
                       ->setFormat(oboe::AudioFormat::I16)
                       ->setInputPreset(oboe::InputPreset::Generic)
                       ->setDataCallback(this)
                       ->setErrorCallback(this);
        result = fallbackBuilder.openStream(mInputStream);
        if (result != oboe::Result::OK || !mInputStream) {
            return false;
        }
    }

    mInputSampleRate.store(mInputStream->getSampleRate());
    mInputChannelCount.store(std::max(1, static_cast<int>(mInputStream->getChannelCount())));
    mEqDirty.store(true);
    mMonWriteIdx.store(0);
    mMonReadIdx.store(0);

    result = mInputStream->requestStart();
    return result == oboe::Result::OK;
}

void AudioEngine::closeOutputStream() {
    if (mOutputStream) {
        mOutputStream->stop();
        mOutputStream->close();
        mOutputStream.reset();
    }
}

void AudioEngine::closeInputStream() {
    if (mInputStream) {
        mInputStream->stop();
        mInputStream->close();
        mInputStream.reset();
    }
    mInputLevelDb.store(-96.0f);
    mDetectedPitchHz.store(0.0f);
}

bool AudioEngine::isOutputStreamActive() const {
    return mOutputStream && mOutputStream->getState() == oboe::StreamState::Started;
}

bool AudioEngine::isInputStreamActive() const {
    return mInputStream && mInputStream->getState() == oboe::StreamState::Started;
}

void AudioEngine::setInputEnabled(bool enabled) {
    std::lock_guard<std::mutex> lock(mStreamLock);
    mInputEnabled.store(enabled);
    if (enabled) {
        if (!mInputStream || mInputStream->getState() != oboe::StreamState::Started) {
            openInputStream();
        }
    } else {
        closeInputStream();
    }
}

void AudioEngine::setOutputEnabled(bool enabled) {
    mOutputEnabled.store(enabled);
}

void AudioEngine::resetBeatDetector() {
    // A thread da interface apenas solicita. Os filtros/históricos são exclusivos
    // do callback de entrada, que consome a flag antes de processar amostras.
    mDetectedBpm.store(0.0f, std::memory_order_relaxed);
    mBeatDetectorResetPending.store(true, std::memory_order_release);
}

void AudioEngine::resetBeatDetectorState() {
    mDetLowBpf.reset();
    mDetMidBpf.reset();
    mDetHighBpf.reset();
    mDetClockSec = 0.0;
    mDetHopCounter = 0;
    mDetLowSqAccum = mDetMidSqAccum = mDetHighSqAccum = 0.0f;
    mDetLowMean = mDetMidMean = mDetHighMean = 0.0f;
    mDetPrevFlux = 0.0f;
    mDetFluxThreshold = 0.02f;
    mDetLastOnsetSec = -10.0;
    mOnsetCount = 0;
    mOnsetWriteIdx = 0;
    mCandidateBpm = 0.0f;
    mCandidateStableHits = 0;
}

void AudioEngine::beatAnalysisLoop() {
    for (;;) {
        std::shared_ptr<const std::vector<int16_t>> pcm;
        int channels = 2;
        uint64_t generation = 0;
        {
            std::unique_lock<std::mutex> lock(mBeatAnalysisMutex);
            mBeatAnalysisCv.wait(lock, [this] { return mStopBeatAnalysis || mBeatAnalysisPending; });
            if (mStopBeatAnalysis) return;
            pcm = std::move(mBeatAnalysisPcm);
            channels = mBeatAnalysisChannels;
            generation = mBeatAnalysisGeneration;
            mBeatAnalysisPending = false;
        }
        if (pcm) {
            try {
                analyzeVsBeatMap(*pcm, channels, generation);
            } catch (...) {
                // Uma falha de alocação/limite de faixa não pode encerrar o processo
                // a partir da thread de análise; a reprodução continua sem mapa.
                std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
                if (generation == mBeatAnalysisGeneration) {
                    mDetectedBpm.store(0.0f, std::memory_order_relaxed);
                }
            }
        }
    }
}

void AudioEngine::analyzeVsBeatMap(const std::vector<int16_t>& pcm, int channels, uint64_t generation) {
    // Análise offline: FIR anti-alias -> fluxo espectral multibanda -> tempo local -> DP.
    // O mapa final fica em frames do VS original a 48 kHz; o callback não executa FFT.
    constexpr int kOriginalRate = 48000;
    constexpr int kAnalysisRate = 12000;
    constexpr int kDecimation = 4;
    constexpr int kFftSize = 512;
    constexpr int kHop = 120;                 // 10 ms a 12 kHz
    constexpr int kBands = 32;
    constexpr int kTempoMin = 50;
    constexpr int kTempoMax = 210;
    constexpr int kFramesPerSecond = 100;
    constexpr int kAnchorStep = 200;          // atualiza hipótese local a cada 2 s
    constexpr int kWindowFrames = 800;        // 8 s de contexto
    constexpr int kFirTaps = 63;
    constexpr int kFirHalf = kFirTaps / 2;

    if (channels <= 0 || pcm.size() < static_cast<size_t>(channels) * kOriginalRate * 3) return;
    const size_t sourceFrames = pcm.size() / static_cast<size_t>(channels);
    const size_t reducedFrames = (sourceFrames + kDecimation - 1) / kDecimation;
    if (reducedFrames < static_cast<size_t>(kFftSize * 2)) return;
    const int analysisChannels = std::max(1, std::min(channels, 2));
    double sourceSqSum = 0.0;
    for (size_t frame = 0; frame < sourceFrames; ++frame) {
        for (int ch = 0; ch < analysisChannels; ++ch) {
            const double x = static_cast<double>(pcm[frame * static_cast<size_t>(channels) + ch]) / 32768.0;
            sourceSqSum += x * x;
        }
    }
    const double sourceRms = std::sqrt(sourceSqSum /
            std::max(1.0, static_cast<double>(sourceFrames) * analysisChannels));

    // FIR passa-baixa Blackman, cutoff 5.2 kHz antes de reduzir 48 kHz para 12 kHz.
    // Isso evita que conteúdo acima do novo Nyquist vire falsas frequências de batida.
    std::array<double, kFirTaps> fir{};
    double firSum = 0.0;
    const double cutoff = 5200.0 / static_cast<double>(kOriginalRate);
    for (int i = 0; i < kFirTaps; ++i) {
        const int x = i - kFirHalf;
        const double ideal = (x == 0) ? (2.0 * cutoff)
                : std::sin(2.0 * kPi * cutoff * x) / (kPi * x);
        const double window = 0.42 - 0.50 * std::cos(2.0 * kPi * i / (kFirTaps - 1))
                + 0.08 * std::cos(4.0 * kPi * i / (kFirTaps - 1));
        fir[static_cast<size_t>(i)] = ideal * window;
        firSum += fir[static_cast<size_t>(i)];
    }
    if (std::abs(firSum) < 1e-12) return;
    for (double& c : fir) c /= firSum;

    // A reprodução suporta mono/estéreo. Se chegar multicanal, a fronteira de carga
    // normaliza a faixa para no máximo dois canais; aqui também não assumimos soma mono.
    double filteredSqSum = 0.0;
    size_t filteredSamples = 0;
    std::vector<std::vector<int16_t>> reduced(static_cast<size_t>(analysisChannels),
                                               std::vector<int16_t>(reducedFrames, 0));
    for (size_t i = 0; i < reducedFrames; ++i) {
        const long long center = static_cast<long long>(i * kDecimation);
        for (int ch = 0; ch < analysisChannels; ++ch) {
            double value = 0.0;
            for (int tap = 0; tap < kFirTaps; ++tap) {
                long long src = center + tap - kFirHalf;
                src = std::max(0LL, std::min(src, static_cast<long long>(sourceFrames - 1)));
                value += fir[static_cast<size_t>(tap)] *
                         static_cast<double>(pcm[static_cast<size_t>(src) * channels + ch]);
            }
            const double bounded = std::max(-32768.0, std::min(32767.0, value));
            reduced[static_cast<size_t>(ch)][i] = static_cast<int16_t>(std::lrint(bounded));
            const double normalized = bounded / 32768.0;
            filteredSqSum += normalized * normalized;
            ++filteredSamples;
        }
    }
    const double filteredRms = std::sqrt(filteredSqSum / std::max<size_t>(1, filteredSamples));
    // Não amplificar numericamente um sinal que o anti-alias praticamente removeu.
    if (sourceRms > 1e-7 && filteredRms < sourceRms * 0.05) return;

    const size_t frameCount = 1 + (reducedFrames - static_cast<size_t>(kFftSize)) / kHop;
    if (frameCount < static_cast<size_t>(kFramesPerSecond * 3)) return;
    std::vector<float> hann(static_cast<size_t>(kFftSize));
    for (int i = 0; i < kFftSize; ++i) {
        hann[static_cast<size_t>(i)] = 0.5f - 0.5f * std::cos(
                6.28318530717958647692f * static_cast<float>(i) / static_cast<float>(kFftSize - 1));
    }

    // Radix-2 FFT sem biblioteca adicional.
    auto fft = [](std::vector<std::complex<float>>& data) {
        const size_t n = data.size();
        for (size_t i = 1, j = 0; i < n; ++i) {
            size_t bit = n >> 1;
            for (; j & bit; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) std::swap(data[i], data[j]);
        }
        for (size_t len = 2; len <= n; len <<= 1) {
            const float angle = -6.28318530717958647692f / static_cast<float>(len);
            const std::complex<float> step(std::cos(angle), std::sin(angle));
            for (size_t i = 0; i < n; i += len) {
                std::complex<float> phase(1.0f, 0.0f);
                for (size_t j = 0; j < len / 2; ++j) {
                    const auto even = data[i + j];
                    const auto odd = data[i + j + len / 2] * phase;
                    data[i + j] = even + odd;
                    data[i + j + len / 2] = even - odd;
                    phase *= step;
                }
            }
        }
    };

    std::vector<float> bandFlux(frameCount * static_cast<size_t>(kBands), 0.0f);
    std::vector<float> previous(static_cast<size_t>(kBands), 0.0f);
    std::vector<std::complex<float>> spectrum(static_cast<size_t>(kFftSize));
    std::array<float, kBands> current{};
    std::array<float, kBands> channelBands{};
    std::array<int, kBands> binCounts{};
    std::array<int, kFftSize / 2 + 1> binBand{};
    binBand.fill(-1);
    const float minHz = 35.0f;
    const float maxHz = 5800.0f;
    const float logRange = std::log(maxHz / minHz);
    for (int bin = 1; bin <= kFftSize / 2; ++bin) {
        const float hz = static_cast<float>(bin) * static_cast<float>(kAnalysisRate) / static_cast<float>(kFftSize);
        if (hz < minHz || hz > maxHz) continue;
        const int band = std::max(0, std::min(kBands - 1,
                static_cast<int>(std::floor(std::log(hz / minHz) / logRange * kBands))));
        binBand[static_cast<size_t>(bin)] = band;
        ++binCounts[static_cast<size_t>(band)];
    }

    for (size_t t = 0; t < frameCount; ++t) {
        current.fill(0.0f);
        for (int ch = 0; ch < analysisChannels; ++ch) {
            const auto& signal = reduced[static_cast<size_t>(ch)];
            const size_t offset = t * kHop;
            for (int i = 0; i < kFftSize; ++i) {
                spectrum[static_cast<size_t>(i)] = std::complex<float>(
                        static_cast<float>(signal[offset + static_cast<size_t>(i)]) / 32768.0f * hann[static_cast<size_t>(i)], 0.0f);
            }
            fft(spectrum);
            channelBands.fill(0.0f);
            for (int bin = 1; bin <= kFftSize / 2; ++bin) {
                const int band = binBand[static_cast<size_t>(bin)];
                if (band < 0) continue;
                const float magnitude = std::abs(spectrum[static_cast<size_t>(bin)]) / kFftSize;
                channelBands[static_cast<size_t>(band)] += std::log1p(magnitude * 80.0f);
            }
            for (int b = 0; b < kBands; ++b) {
                if (binCounts[static_cast<size_t>(b)] > 0) {
                    current[static_cast<size_t>(b)] += channelBands[static_cast<size_t>(b)] /
                            static_cast<float>(binCounts[static_cast<size_t>(b)] * analysisChannels);
                }
            }
        }
        for (int b = 0; b < kBands; ++b) {
            const float rise = std::max(0.0f, current[static_cast<size_t>(b)] - previous[static_cast<size_t>(b)]);
            bandFlux[t * static_cast<size_t>(kBands) + static_cast<size_t>(b)] = rise;
            previous[static_cast<size_t>(b)] = current[static_cast<size_t>(b)];
        }
    }
    // Libera já o buffer temporário grande; o resto da análise usa somente os envelopes.
    reduced.clear();
    reduced.shrink_to_fit();

    // Escala pelo percentil 95 de cada banda, mais estável que o maior pico isolado.
    std::array<float, kBands> bandScale{};
    std::vector<float> percentileValues(frameCount);
    for (int b = 0; b < kBands; ++b) {
        if (binCounts[static_cast<size_t>(b)] == 0) continue;
        for (size_t t = 0; t < frameCount; ++t) {
            percentileValues[t] = bandFlux[t * static_cast<size_t>(kBands) + static_cast<size_t>(b)];
        }
        // Ataques curtos podem ocupar menos de 5% dos frames; use P99 e,
        // se ainda cair no silêncio, o máximo daquela banda como fallback.
        const size_t q = std::min(frameCount - 1, static_cast<size_t>(0.99 * (frameCount - 1)));
        std::nth_element(percentileValues.begin(), percentileValues.begin() + q, percentileValues.end());
        float scale = percentileValues[q];
        if (scale < 1e-7f) scale = *std::max_element(percentileValues.begin(), percentileValues.end());
        bandScale[static_cast<size_t>(b)] = scale;
    }
    std::vector<float> onset(frameCount, 0.0f);
    float totalWeight = 0.0f;
    for (int b = 0; b < kBands; ++b) {
        const float scale = bandScale[static_cast<size_t>(b)];
        if (scale < 1e-7f) continue;
        const float weight = (b < 7) ? 1.25f : ((b < 20) ? 1.0f : 0.78f);
        totalWeight += weight;
        for (size_t t = 0; t < frameCount; ++t) {
            const float v = bandFlux[t * static_cast<size_t>(kBands) + static_cast<size_t>(b)] / scale;
            onset[t] += weight * std::min(1.0f, v);
        }
    }
    if (totalWeight <= 0.0f) return;
    float maxOnset = 0.0f;
    for (float& v : onset) {
        v /= totalWeight;
        maxOnset = std::max(maxOnset, v);
    }
    if (maxOnset < 1e-5f) return;
    for (float& v : onset) v /= maxOnset;
    if (onset.size() > 2) {
        std::vector<float> smooth(onset.size());
        smooth.front() = onset.front();
        smooth.back() = onset.back();
        for (size_t i = 1; i + 1 < onset.size(); ++i) {
            smooth[i] = 0.25f * onset[i - 1] + 0.50f * onset[i] + 0.25f * onset[i + 1];
        }
        onset.swap(smooth);
    }

    const int minLag = std::max(1, static_cast<int>(std::floor(kFramesPerSecond * 60.0 / kTempoMax)));
    const int maxLag = static_cast<int>(std::ceil(kFramesPerSecond * 60.0 / kTempoMin));
    struct PeriodEstimate { double period = 0.0; double peak = 0.0; double prominence = 0.0; };
    auto estimatePeriod = [&](size_t begin, size_t end) {
        PeriodEstimate result;
        if (end <= begin + static_cast<size_t>(maxLag * 2)) return result;
        std::array<double, 128> scores{};
        scores.fill(-1.0);
        for (int lag = minLag; lag <= maxLag; ++lag) {
            if (end - begin <= static_cast<size_t>(lag)) continue;
            double sumA = 0.0, sumB = 0.0, sumAA = 0.0, sumBB = 0.0, sumAB = 0.0;
            size_t count = 0;
            for (size_t i = begin + static_cast<size_t>(lag); i < end; ++i) {
                const double a = onset[i];
                const double b = onset[i - static_cast<size_t>(lag)];
                sumA += a; sumB += b; sumAA += a * a; sumBB += b * b; sumAB += a * b;
                ++count;
            }
            if (count < 2) continue;
            const double n = static_cast<double>(count);
            const double covariance = sumAB - sumA * sumB / n;
            const double varianceA = std::max(1e-12, sumAA - sumA * sumA / n);
            const double varianceB = std::max(1e-12, sumBB - sumB * sumB / n);
            scores[static_cast<size_t>(lag)] = covariance / std::sqrt(varianceA * varianceB);
        }
        int bestLag = 0;
        double best = -1.0;
        for (int lag = minLag; lag <= maxLag; ++lag) {
            if (scores[static_cast<size_t>(lag)] > best) {
                best = scores[static_cast<size_t>(lag)];
                bestLag = lag;
            }
        }
        if (bestLag == 0 || best <= 0.0) return result;
        double runnerUp = 0.0;
        for (int lag = minLag; lag <= maxLag; ++lag) {
            if (std::abs(lag - bestLag) <= 3) continue;
            // Autocorrelação de música costuma ter picos naturais em 1/2x e 2x.
            // Eles não devem derrubar a confiança do pico principal como se fossem ruído.
            const int octaveTolerance = std::max(3, bestLag / 16);
            if (std::abs(lag - 2 * bestLag) <= octaveTolerance ||
                std::abs(2 * lag - bestLag) <= octaveTolerance) continue;
            runnerUp = std::max(runnerUp, scores[static_cast<size_t>(lag)]);
        }
        result.period = static_cast<double>(bestLag);
        result.peak = best;
        result.prominence = std::max(0.0, best - runnerUp);
        return result;
    };

    const PeriodEstimate global = estimatePeriod(0, frameCount);
    struct TempoAnchor { size_t frame; double period; double peak; double prominence; bool local; };
    std::vector<TempoAnchor> anchors;
    const size_t halfWindow = static_cast<size_t>(kWindowFrames / 2);
    int strongLocalWindows = 0;
    for (size_t center = 0; center < frameCount; center += kAnchorStep) {
        const size_t begin = center > halfWindow ? center - halfWindow : 0;
        const size_t end = std::min(frameCount, center + halfWindow);
        PeriodEstimate local = estimatePeriod(begin, end);
        const bool hasLocal = local.period > 0.0;
        if (!hasLocal) local = global;
        if (local.period <= 0.0) continue;
        const size_t windowSize = end - begin;
        if (hasLocal && windowSize >= 600 && local.peak >= 0.35 && local.prominence >= 0.08) {
            ++strongLocalWindows;
        }
        anchors.push_back({center, local.period, local.peak, local.prominence, hasLocal});
    }
    // Não publica um mapa a partir de silêncio/ruído com uma autocorrelação casual.
    // Faixas curtas só passam com pico global muito claro; faixas longas exigem confirmação local.
    const bool strongGlobal = global.period > 0.0 && global.peak >= 0.40 && global.prominence >= 0.10;
    if (!strongGlobal && strongLocalWindows < 2) return;
    if (anchors.empty()) return;

    // Suavização estreita no tempo; reduz alternância de janelas sem borrar demais uma virada.
    std::vector<double> smoothed(anchors.size());
    for (size_t i = 0; i < anchors.size(); ++i) {
        double sum = 0.0, weight = 0.0;
        const size_t from = i > 1 ? i - 1 : 0;
        const size_t to = std::min(anchors.size() - 1, i + 1);
        for (size_t j = from; j <= to; ++j) {
            const double w = (j == i) ? 2.0 : 1.0;
            sum += anchors[j].period * w;
            weight += w;
        }
        smoothed[i] = sum / weight;
    }
    for (size_t i = 0; i < anchors.size(); ++i) anchors[i].period = smoothed[i];

    std::vector<double> localPeriod(frameCount, anchors.front().period);
    size_t right = 1;
    for (size_t t = 0; t < frameCount; ++t) {
        while (right < anchors.size() && anchors[right].frame < t) ++right;
        if (right >= anchors.size()) {
            localPeriod[t] = anchors.back().period;
        } else if (anchors[right].frame == t || right == 0) {
            localPeriod[t] = anchors[right].period;
        } else {
            const size_t left = right - 1;
            const double span = static_cast<double>(anchors[right].frame - anchors[left].frame);
            const double ratio = span > 0.0 ? (static_cast<double>(t - anchors[left].frame) / span) : 0.0;
            localPeriod[t] = anchors[left].period + (anchors[right].period - anchors[left].period) * ratio;
        }
    }

    // Programação dinâmica entre ataques: favorece eventos espectrais e intervalos próximos
    // ao período local, admitindo variação moderada, mas não pulos arbitrários.
    std::vector<float> best(frameCount, 0.0f);
    std::vector<int64_t> predecessor(frameCount, -1);
    for (size_t t = 0; t < frameCount; ++t) {
        best[t] = onset[t];
        const double expected = localPeriod[t];
        const int minInterval = std::max(1, static_cast<int>(std::floor(expected * 0.68)));
        const int maxInterval = std::max(minInterval + 1, static_cast<int>(std::ceil(expected * 1.46)));
        const size_t first = t > static_cast<size_t>(maxInterval) ? t - static_cast<size_t>(maxInterval) : 0;
        const size_t last = t > static_cast<size_t>(minInterval) ? t - static_cast<size_t>(minInterval) : 0;
        if (t <= static_cast<size_t>(minInterval)) continue;
        for (size_t p = first; p <= last; ++p) {
            const double interval = static_cast<double>(t - p);
            const double target = 0.5 * (expected + localPeriod[p]);
            const double logRatio = std::log(interval / target) / std::log(2.0);
            const double candidate = static_cast<double>(best[p]) + onset[t] - 1.45 * logRatio * logRatio;
            if (candidate > best[t]) {
                best[t] = static_cast<float>(candidate);
                predecessor[t] = static_cast<int64_t>(p);
            }
        }
    }

    size_t endBeat = 0;
    float bestScore = 0.0f;
    for (size_t i = 0; i < frameCount; ++i) {
        if (best[i] > bestScore) { bestScore = best[i]; endBeat = i; }
    }
    std::vector<size_t> beatFrames;
    int64_t cursor = static_cast<int64_t>(endBeat);
    while (cursor >= 0) {
        beatFrames.push_back(static_cast<size_t>(cursor));
        cursor = predecessor[static_cast<size_t>(cursor)];
    }
    std::reverse(beatFrames.begin(), beatFrames.end());
    if (beatFrames.size() < 4) return;

    auto map = std::make_unique<BeatMap>();
    map->beatFrames.reserve(beatFrames.size());
    // O centro temporal da janela FFT corrige o viés de até ~21 ms para trás.
    constexpr double kWindowCenterOriginalFrames = (kFftSize / 2.0) * kDecimation;
    for (size_t frame : beatFrames) {
        const double pos = static_cast<double>(frame) * kHop * kDecimation + kWindowCenterOriginalFrames;
        map->beatFrames.push_back(pos);
    }
    if (map->beatFrames.size() < 2) return;
    const double elapsedFrames = map->beatFrames.back() - map->beatFrames.front();
    if (elapsedFrames <= 0.0) return;
    map->bpm = static_cast<float>(60.0 * kOriginalRate *
            static_cast<double>(map->beatFrames.size() - 1) / elapsedFrames);

    {
        std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
        if (mStopBeatAnalysis || generation != mBeatAnalysisGeneration) return;
        const BeatMap* published = map.get();
        mBeatMapVersions.push_back(std::move(map));
        mDetectedBpm.store(published->bpm, std::memory_order_relaxed);
        if (mAutoSyncBpmEnabled.load(std::memory_order_relaxed)) {
            mBpm.store(published->bpm, std::memory_order_relaxed);
        }
        mNextBeatMapIndex.store(0, std::memory_order_relaxed);
        mActiveBeatMap.store(published, std::memory_order_release);
    }
}

void AudioEngine::updateDetectorFilters(float sampleRate) {
    if (std::abs(sampleRate - mDetFilterSampleRate) < 1.0f) return;
    mDetFilterSampleRate = sampleRate;
    configureBandPass(90.0f, 1.15f, sampleRate,
                      mDetLowBpf.b0, mDetLowBpf.b1, mDetLowBpf.b2, mDetLowBpf.a1, mDetLowBpf.a2);
    configureBandPass(750.0f, 1.05f, sampleRate,
                      mDetMidBpf.b0, mDetMidBpf.b1, mDetMidBpf.b2, mDetMidBpf.a1, mDetMidBpf.a2);
    configureBandPass(5000.0f, 1.25f, sampleRate,
                      mDetHighBpf.b0, mDetHighBpf.b1, mDetHighBpf.b2, mDetHighBpf.a1, mDetHighBpf.a2);
    mDetLowBpf.reset();
    mDetMidBpf.reset();
    mDetHighBpf.reset();
}

void AudioEngine::feedBeatDetectorSample(float monoSample, float sampleRate, bool isVsSource) {
    // A entrada ao vivo só é analisada quando INPUT é selecionado explicitamente.
    // AUTO não usa o microfone; faixas importadas usam o mapa offline.
    const int srcMode = mAutoSyncSource.load(std::memory_order_relaxed);
    if (isVsSource) {
        if (srcMode == SYNC_SRC_INPUT) return;
    } else if (srcMode != SYNC_SRC_INPUT) {
        return;
    }

    updateDetectorFilters(sampleRate);

    float lowS = mDetLowBpf.process(monoSample);
    float midS = mDetMidBpf.process(monoSample);
    float highS = mDetHighBpf.process(monoSample);

    mDetLowSqAccum += lowS * lowS;
    mDetMidSqAccum += midS * midS;
    mDetHighSqAccum += highS * highS;
    ++mDetHopCounter;

    // Janela de 5ms (200 Hz)
    const int hopSize = std::max(32, static_cast<int>(sampleRate / 200.0f));
    if (mDetHopCounter < hopSize) return;

    float invHop = 1.0f / static_cast<float>(mDetHopCounter);
    float eLow = std::sqrt(mDetLowSqAccum * invHop);
    float eMid = std::sqrt(mDetMidSqAccum * invHop);
    float eHigh = std::sqrt(mDetHighSqAccum * invHop);
    mDetLowSqAccum = 0.0f;
    mDetMidSqAccum = 0.0f;
    mDetHighSqAccum = 0.0f;

    double hopSec = static_cast<double>(mDetHopCounter) / static_cast<double>(sampleRate);
    mDetHopCounter = 0;
    mDetClockSec += hopSec;

    // Médias móveis adaptativas com memória mais longa para ignorar reverberação de sala
    mDetLowMean = 0.965f * mDetLowMean + 0.035f * eLow;
    mDetMidMean = 0.965f * mDetMidMean + 0.035f * eMid;
    mDetHighMean = 0.965f * mDetHighMean + 0.035f * eHigh;

    float sens = clampf(mAutoSyncSensitivity.load(std::memory_order_relaxed), 0.10f, 1.0f);
    // Quanto menor a sensibilidade, mais alto o multiplicador exigido para disparar batida
    float threshScale = 1.62f - (sens * 0.48f); // sens=0.55 -> ~1.35x

    float fluxLow = std::max(0.0f, eLow - mDetLowMean * threshScale);
    float fluxMid = std::max(0.0f, eMid - mDetMidMean * (threshScale + 0.06f));
    float fluxHigh = std::max(0.0f, eHigh - mDetHighMean * (threshScale + 0.14f));

    int bandMode = mAutoSyncBandMode.load(std::memory_order_relaxed);
    float wLow = 1.35f, wMid = 1.00f, wHigh = 0.55f;
    if (bandMode == SYNC_BAND_LOW) {
        wLow = 2.00f; wMid = 0.25f; wHigh = 0.10f;
    } else if (bandMode == SYNC_BAND_MID) {
        wLow = 0.35f; wMid = 1.90f; wHigh = 0.30f;
    } else if (bandMode == SYNC_BAND_HIGH) {
        wLow = 0.20f; wMid = 0.40f; wHigh = 1.85f;
    } else if (isVsSource) {
        wLow = 1.55f;
    }

    float totalFlux = (wLow * fluxLow) + (wMid * fluxMid) + (wHigh * fluxHigh);

    // Limiar dinâmico com decaimento controlado para evitar disparos falsos em cauda de prato
    float minFloor = isVsSource ? 0.007f : (0.018f - sens * 0.010f);
    mDetFluxThreshold = std::max(minFloor, mDetFluxThreshold * 0.972f);

    // Período refratário de 260 ms (~230 BPM máx) bloqueia repiques e ecos rápidos
    if (totalFlux > mDetFluxThreshold &&
        totalFlux >= mDetPrevFlux &&
        (mDetClockSec - mDetLastOnsetSec) >= 0.260) {

        mDetFluxThreshold = totalFlux * 1.24f;
        mDetLastOnsetSec = mDetClockSec;

        mDetectedBeatCounter.fetch_add(1, std::memory_order_relaxed);

        float lowRatio = (fluxLow + 1e-5f) / (fluxLow + fluxMid + fluxHigh + 1e-5f);
        mOnsetTimesSec[mOnsetWriteIdx] = mDetClockSec;
        mOnsetWeights[mOnsetWriteIdx] = 0.80f + lowRatio;
        mOnsetWriteIdx = (mOnsetWriteIdx + 1) % kMaxOnsetHistory;
        if (mOnsetCount < kMaxOnsetHistory) {
            ++mOnsetCount;
        }

        evaluateOnsetTempo();
    }

    mDetPrevFlux = totalFlux;
}

void AudioEngine::evaluateOnsetTempo() {
    // Exige pelo menos 6 batidas reais antes de calcular o andamento
    if (mOnsetCount < 6) return;

    // Janela de 12 segundos para estabilidade de longo prazo (evita adiantar/atrasar em viradas)
    double times[kMaxOnsetHistory];
    float weights[kMaxOnsetHistory];
    int validCount = 0;

    int oldestIdx = (mOnsetCount < kMaxOnsetHistory) ? 0 : mOnsetWriteIdx;
    for (int i = 0; i < mOnsetCount; ++i) {
        int idx = (oldestIdx + i) % kMaxOnsetHistory;
        if ((mDetClockSec - mOnsetTimesSec[idx]) <= 12.0) {
            times[validCount] = mOnsetTimesSec[idx];
            weights[validCount] = mOnsetWeights[idx];
            ++validCount;
        }
    }

    if (validCount < 6) return;

    constexpr int kMinBinBpm = 65;
    constexpr int kMaxBinBpm = 195;
    constexpr int kNumBins = (kMaxBinBpm - kMinBinBpm) + 1;
    float hist[kNumBins] = {0.0f};

    for (int i = 0; i < validCount; ++i) {
        for (int step = 1; step <= 4 && (i + step) < validCount; ++step) {
            double dt = times[i + step] - times[i];
            if (dt < 0.25 || dt > 2.8) continue;

            double rawBpm = 60.0 / dt;
            while (rawBpm < 68.0) rawBpm *= 2.0;
            while (rawBpm > 188.0) rawBpm *= 0.5;

            int centerBin = static_cast<int>(std::lround(rawBpm)) - kMinBinBpm;
            if (centerBin < 0 || centerBin >= kNumBins) continue;

            float recency = 0.70f + 0.30f * (static_cast<float>(i + step) / static_cast<float>(validCount));
            float stepWeight = (step == 1) ? 1.30f : ((step == 2) ? 1.05f : 0.75f);
            float pairWeight = 0.5f * (weights[i] + weights[i + step]) * recency * stepWeight;

            float pulseBias = 1.0f - 0.14f * std::abs(static_cast<float>(rawBpm) - 118.0f) / 70.0f;
            pairWeight *= std::max(0.75f, pulseBias);

            hist[centerBin] += pairWeight;
            if (centerBin > 0) hist[centerBin - 1] += pairWeight * 0.45f;
            if (centerBin + 1 < kNumBins) hist[centerBin + 1] += pairWeight * 0.45f;
        }
    }

    int bestBin = -1;
    float bestScore = 0.0f;
    for (int b = 0; b < kNumBins; ++b) {
        if (hist[b] > bestScore) {
            bestScore = hist[b];
            bestBin = b;
        }
    }

    if (bestBin >= 0 && bestScore > 2.6f) {
        float numSum = 0.0f;
        float denSum = 0.0f;
        for (int b = std::max(0, bestBin - 2); b <= std::min(kNumBins - 1, bestBin + 2); ++b) {
            float bpmVal = static_cast<float>(kMinBinBpm + b);
            numSum += bpmVal * hist[b];
            denSum += hist[b];
        }
        float refinedBpm = (denSum > 0.0f) ? (numSum / denSum) : static_cast<float>(kMinBinBpm + bestBin);
        refinedBpm = clampf(std::round(refinedBpm), 55.0f, 210.0f);

        // Filtro de confirmação: exige 3 leituras consecutivas dentro de +-1.5 BPM
        if (mCandidateBpm > 0.0f && std::abs(refinedBpm - mCandidateBpm) <= 1.5f) {
            ++mCandidateStableHits;
            mCandidateBpm = 0.5f * (mCandidateBpm + refinedBpm);
        } else {
            mCandidateBpm = refinedBpm;
            mCandidateStableHits = 1;
        }

        if (mCandidateStableHits >= 3) {
            float confirmedBpm = std::round(mCandidateBpm);
            mDetectedBpm.store(confirmedBpm);

            if (mAutoSyncBpmEnabled.load()) {
                float currentBpm = mBpm.load();
                float diff = confirmedBpm - currentBpm;
                if (std::abs(diff) >= 1.5f) {
                    // Passo amortecido de no máximo +-3 BPM por ciclo para nunca dar tranco
                    float stepBpm = clampf(diff, -3.0f, 3.0f);
                    float nextBpm = std::round(currentBpm + stepBpm);
                    mBpm.store(nextBpm);
                    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_relaxed) > 0) {
                        alignClickToVsPosition(mVsPlayheadFrame.load());
                    }
                }
            }
        }
    }
}

void AudioEngine::alignClickToVsPosition(double vsFrame48k) {
    mPendingClickAlignmentFrame.store(std::max(0.0, vsFrame48k), std::memory_order_relaxed);
    mClickAlignmentPending.store(true, std::memory_order_release);
}

void AudioEngine::alignClickToVsPositionOnAudioThread(double vsFrame48k) {
    const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
    if (beatMap && !beatMap->beatFrames.empty()) {
        const auto it = std::lower_bound(beatMap->beatFrames.begin(), beatMap->beatFrames.end(), vsFrame48k);
        mNextBeatMapIndex.store(static_cast<int>(it - beatMap->beatFrames.begin()), std::memory_order_release);
        mMapSubdivisionTick.store(0, std::memory_order_release);
        mClickSampleCounter = 0.0;
        mClickSubCounter = 0;
        mClickBeepRemaining = 0;
        return;
    }
    const double sr = static_cast<double>(std::max(8000, mOutputSampleRate.load()));
    const double bpm = static_cast<double>(mBpm.load());
    const int num = mTimeSigNumerator.load();
    const int den = mTimeSigDenominator.load();
    const double rate = static_cast<double>(mVsPlaybackRate.load());

    const double effectiveBpm = std::max(15.0, bpm * rate);
    const double samplesPerBeat = (60.0 / effectiveBpm) * (4.0 / static_cast<double>(den)) * sr;
    if (samplesPerBeat <= 1.0) return;

    const double posSec = std::max(0.0, vsFrame48k / 48000.0);
    const double outSamplesAtPos = (posSec / std::max(0.1, rate)) * sr;
    const double totalBeats = outSamplesAtPos / samplesPerBeat;
    const long long wholeBeats = static_cast<long long>(std::floor(totalBeats + 1e-6));
    const double fracBeat = totalBeats - static_cast<double>(wholeBeats);

    if (fracBeat < 0.015) {
        mCurrentBeat.store(static_cast<int>(wholeBeats % num));
        mClickSampleCounter = 0.0;
    } else {
        mCurrentBeat.store(static_cast<int>((wholeBeats % num) + 1));
        mClickSampleCounter = (1.0 - fracBeat) * samplesPerBeat;
    }
    mClickSubCounter = 0;
    mClickBeepRemaining = 0;
}

void AudioEngine::setMetronomePlaying(bool playing) {
    bool wasPlaying = mMetronomePlaying.exchange(playing);
    if (playing && !wasPlaying) {
        mCountInBeatsRemaining.store(0);
        mClickStateResetPending.store(true, std::memory_order_release);
        if (mVsPlaying.load() && mVsTotalFrames.load() > 0) {
            alignClickToVsPosition(mVsPlayheadFrame.load());
        } else {
            mCurrentBeat.store(0);
        }
    } else if (!playing) {
        mCountInBeatsRemaining.store(0);
        mCurrentBeat.store(0);
        mClickStateResetPending.store(true, std::memory_order_release);
    }
}

void AudioEngine::startCountIn(int bars, bool startVsAfter, bool keepClickAfter) {
    int num = std::max(1, mTimeSigNumerator.load());
    int totalBeats = std::max(1, bars) * num;
    mStartVsAfterCountIn.store(startVsAfter);
    mKeepClickAfterCountIn.store(keepClickAfter);
    mCountInBeatsRemaining.store(totalBeats);
    mClickStateResetPending.store(true, std::memory_order_release);
    mCurrentBeat.store(0);
    mMetronomePlaying.store(true);
}

void AudioEngine::setBpm(float bpm) {
    mBpm.store(clampf(bpm, 30.0f, 300.0f));
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_relaxed) > 0) {
        alignClickToVsPosition(mVsPlayheadFrame.load());
    }
}

void AudioEngine::setManualBpm(float bpm) {
    mAutoSyncBpmEnabled.store(false);
    setBpm(bpm);
}

void AudioEngine::setAutoSyncBpmEnabled(bool enabled) {
    bool wasEnabled = mAutoSyncBpmEnabled.exchange(enabled);
    if (enabled && !wasEnabled) {
        float detected = mDetectedBpm.load();
        if (detected >= 55.0f && detected <= 210.0f) {
            mBpm.store(detected);
            if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_relaxed) > 0) {
                alignClickToVsPosition(mVsPlayheadFrame.load());
            }
        }
    }
}

void AudioEngine::setAutoSyncSource(int sourceMode) {
    int clamped = std::max(SYNC_SRC_AUTO, std::min(SYNC_SRC_INPUT, sourceMode));
    if (mAutoSyncSource.exchange(clamped) != clamped) {
        resetBeatDetector();
    }
}

void AudioEngine::setAutoSyncBandMode(int bandMode) {
    int clamped = std::max(SYNC_BAND_FULL, std::min(SYNC_BAND_HIGH, bandMode));
    if (mAutoSyncBandMode.exchange(clamped) != clamped) {
        resetBeatDetector();
    }
}

void AudioEngine::setAutoSyncSensitivity(float sensitivity) {
    mAutoSyncSensitivity.store(clampf(sensitivity, 0.10f, 1.0f));
}

void AudioEngine::setTimeSignature(int numerator, int denominator) {
    mTimeSigNumerator.store(std::max(1, std::min(16, numerator)));
    mTimeSigDenominator.store(denominator == 8 ? 8 : 4);
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_relaxed) > 0) {
        alignClickToVsPosition(mVsPlayheadFrame.load());
    }
}

void AudioEngine::setSubdivision(int subdivision) {
    mSubdivision.store(std::max(1, std::min(4, subdivision)));
    mClickStateResetPending.store(true, std::memory_order_release);
}

void AudioEngine::setAccentFirstBeat(bool enabled) {
    mAccentFirstBeat.store(enabled);
}

void AudioEngine::setClickVolume(float volume) {
    mClickVolume.store(clampf(volume, 0.0f, 1.5f));
}

void AudioEngine::setClickRouting(int mode) {
    mClickRouting.store(mode);
}

void AudioEngine::loadVsTrack(const int16_t* interleavedData, int numFrames, int channels) {
    std::shared_ptr<const std::vector<int16_t>> pcm;
    int outputChannels = 2;
    try {
    if (interleavedData && numFrames > 0 && channels > 0 && channels <= 32) {
        if (channels <= 2) {
            outputChannels = channels;
            const size_t samples = static_cast<size_t>(numFrames) * static_cast<size_t>(channels);
            pcm = std::make_shared<const std::vector<int16_t>>(interleavedData, interleavedData + samples);
        } else {
            // Layout multicanal não é informado pelo contrato JNI: preserva L/R,
            // adiciona o canal central com ganho reduzido e ignora os demais de forma segura.
            auto stereo = std::make_shared<std::vector<int16_t>>(static_cast<size_t>(numFrames) * 2);
            for (int frame = 0; frame < numFrames; ++frame) {
                const size_t base = static_cast<size_t>(frame) * static_cast<size_t>(channels);
                double left = interleavedData[base];
                double right = interleavedData[base + 1];
                if (channels > 2) {
                    left += 0.70710678 * interleavedData[base + 2];
                    right += 0.70710678 * interleavedData[base + 2];
                }
                (*stereo)[static_cast<size_t>(frame) * 2] = static_cast<int16_t>(
                        std::max(-32768.0, std::min(32767.0, left / 1.70710678)));
                (*stereo)[static_cast<size_t>(frame) * 2 + 1] = static_cast<int16_t>(
                        std::max(-32768.0, std::min(32767.0, right / 1.70710678)));
            }
            outputChannels = 2;
            pcm = std::move(stereo);
        }
    }
    } catch (...) {
        pcm.reset();
        outputChannels = 2;
    }

    {
        // Mesmo lock order do unload (VS -> análise): se dois imports ocorrerem quase
        // juntos, buffer publicado e PCM enfileirado continuam sendo da mesma faixa.
        std::lock_guard<std::mutex> lock(mVsLock);
        mVsPlaying.store(false, std::memory_order_release);
        mVsPlayheadFrame.store(0.0, std::memory_order_relaxed);
        mVsBuffer = pcm;
        mVsChannels = outputChannels;
        mVsTotalFrames.store(pcm ? numFrames : 0, std::memory_order_release);
        mActiveBeatMap.store(nullptr, std::memory_order_release);
        mNextBeatMapIndex.store(0, std::memory_order_relaxed);
        mMapSubdivisionTick.store(0, std::memory_order_relaxed);
        resetBeatDetector();
        std::lock_guard<std::mutex> analysisLock(mBeatAnalysisMutex);
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPcm = pcm;
        mBeatAnalysisChannels = outputChannels;
        mBeatAnalysisPending = static_cast<bool>(pcm);
    }
    mBeatAnalysisCv.notify_one();
}

void AudioEngine::unloadVsTrack() {
    std::lock_guard<std::mutex> lock(mVsLock);
    mVsPlaying.store(false);
    mVsPlayheadFrame.store(0.0);
    mVsBuffer.reset();
    mVsTotalFrames = 0;
    mActiveBeatMap.store(nullptr, std::memory_order_release);
    mNextBeatMapIndex.store(0, std::memory_order_relaxed);
    mMapSubdivisionTick.store(0, std::memory_order_relaxed);
    resetBeatDetector();
    std::lock_guard<std::mutex> analysisLock(mBeatAnalysisMutex);
    ++mBeatAnalysisGeneration;
    mBeatAnalysisPending = false;
    mBeatAnalysisPcm.reset();
}

void AudioEngine::setVsPlaying(bool playing) {
    bool wasPlaying = mVsPlaying.exchange(playing);
    if (playing && !wasPlaying) {
        resetBeatDetector();
        if (const BeatMap* map = mActiveBeatMap.load(std::memory_order_acquire)) {
            mDetectedBpm.store(map->bpm, std::memory_order_relaxed);
        }
        if (mMetronomePlaying.load() && mCountInBeatsRemaining.load() <= 0) {
            alignClickToVsPosition(mVsPlayheadFrame.load());
        }
    } else if (!playing && wasPlaying) {
        resetBeatDetector();
    }
}

void AudioEngine::seekVs(float positionSec) {
    double targetFrame = std::max(0.0, static_cast<double>(positionSec) * 48000.0);
    const int totalFrames = mVsTotalFrames.load(std::memory_order_acquire);
    if (totalFrames > 0) targetFrame = std::min(targetFrame, static_cast<double>(totalFrames - 1));
    mVsPlayheadFrame.store(targetFrame);
    resetBeatDetector();
    if (const BeatMap* map = mActiveBeatMap.load(std::memory_order_acquire)) {
        mDetectedBpm.store(map->bpm, std::memory_order_relaxed);
    }
    if (mMetronomePlaying.load()) {
        alignClickToVsPosition(targetFrame);
    }
}

void AudioEngine::setVsVolume(float volume) {
    mVsVolume.store(clampf(volume, 0.0f, 1.5f));
}

void AudioEngine::setVsRouting(int mode) {
    mVsRouting.store(mode);
}

void AudioEngine::setVsPlaybackRate(float rate) {
    mVsPlaybackRate.store(clampf(rate, 0.5f, 1.5f));
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_relaxed) > 0) {
        alignClickToVsPosition(mVsPlayheadFrame.load());
    }
}

void AudioEngine::setVsLoop(bool enabled, float startSec, float endSec) {
    mVsLoopEnabled.store(enabled);
    mVsLoopStartSec.store(std::max(0.0f, startSec));
    mVsLoopEndSec.store(std::max(startSec + 0.25f, endSec));
}

float AudioEngine::getVsPositionSec() const {
    return static_cast<float>(mVsPlayheadFrame.load() / 48000.0);
}

float AudioEngine::getVsDurationSec() const {
    return static_cast<float>(mVsTotalFrames.load(std::memory_order_relaxed)) / 48000.0f;
}

void AudioEngine::setMasterVolume(float volume) {
    mMasterVolume.store(clampf(volume, 0.0f, 1.5f));
}

void AudioEngine::setInputMonitorEnabled(bool enabled) {
    mInputMonitorEnabled.store(enabled);
    if (!enabled) {
        mMonReadIdx.store(mMonWriteIdx.load());
    }
}

void AudioEngine::setInputMonitorVolume(float volume) {
    mInputMonitorVolume.store(clampf(volume, 0.0f, 1.5f));
}

void AudioEngine::setInputGainDb(float gainDb) {
    float clamped = clampf(gainDb, -24.0f, 24.0f);
    mInputGainLinear.store(std::pow(10.0f, clamped / 20.0f));
}

void AudioEngine::setEqBandsDb(float lowDb, float midDb, float highDb) {
    mEqLowDb.store(clampf(lowDb, -15.0f, 15.0f));
    mEqMidDb.store(clampf(midDb, -15.0f, 15.0f));
    mEqHighDb.store(clampf(highDb, -15.0f, 15.0f));
    mEqDirty.store(true);
}

void AudioEngine::setDynamics(bool hpfEnabled, bool gateEnabled, bool compEnabled, bool limiterEnabled) {
    mHpfEnabled.store(hpfEnabled);
    mGateEnabled.store(gateEnabled);
    mCompEnabled.store(compEnabled);
    mLimiterEnabled.store(limiterEnabled);
}

void AudioEngine::setGateThresholdDb(float thresholdDb) {
    mGateThresholdDb.store(clampf(thresholdDb, -75.0f, -20.0f));
}

void AudioEngine::playReferenceTone(float freqHz, float durationSec) {
    float sr = static_cast<float>(std::max(8000, mOutputSampleRate.load()));
    mRefToneFreq.store(clampf(freqHz, 30.0f, 2000.0f));
    mRefTonePhase = 0.0f;
    mRefToneSamplesRemaining.store(static_cast<int>(sr * clampf(durationSec, 0.1f, 5.0f)));
}

void AudioEngine::playStartupRockRiff() {
    float sr = static_cast<float>(std::max(8000, mOutputSampleRate.load()));
    mRiffPhase1 = 0.0f;
    mRiffPhase2 = 0.0f;
    mRiffPhase3 = 0.0f;
    mRiffKickPhase = 0.0f;
    mStartupRiffTotalSamples = std::max(1, static_cast<int>(sr * 1.15f));
    mStartupRiffSamplesRemaining.store(mStartupRiffTotalSamples);
}

void AudioEngine::startRecording(bool includeInput, bool includeVs, bool includeClick, bool stereo) {
    mRecWriteIdx.store(0);
    mRecReadIdx.store(0);
    mOutBusWriteIdx.store(0);
    mOutBusReadIdx.store(0);
    mRecIncludeInput.store(includeInput);
    mRecIncludeVs.store(includeVs);
    mRecIncludeClick.store(includeClick);
    mRecStereo.store(stereo);
    mIsRecording.store(true);
}

void AudioEngine::stopRecording() {
    mIsRecording.store(false);
}

int AudioEngine::drainRecordingBuffer(int16_t* outBuffer, int maxSamples) {
    if (!outBuffer || maxSamples <= 0) return 0;
    size_t writeIdx = mRecWriteIdx.load(std::memory_order_acquire);
    size_t readIdx = mRecReadIdx.load(std::memory_order_relaxed);
    size_t available = writeIdx - readIdx;
    if (available == 0) return 0;

    int toRead = std::min(maxSamples, static_cast<int>(available));
    for (int i = 0; i < toRead; ++i) {
        outBuffer[i] = mRecordRing[(readIdx + i) % kRecordRingSize];
    }
    mRecReadIdx.store(readIdx + toRead, std::memory_order_release);
    return toRead;
}

void AudioEngine::pushRecordSamples(const int16_t* samples, int count) {
    if (!mIsRecording.load(std::memory_order_relaxed) || count <= 0) return;
    size_t writeIdx = mRecWriteIdx.load(std::memory_order_relaxed);
    size_t readIdx = mRecReadIdx.load(std::memory_order_acquire);
    size_t freeSpace = kRecordRingSize - (writeIdx - readIdx);
    int toWrite = std::min(count, static_cast<int>(freeSpace));
    for (int i = 0; i < toWrite; ++i) {
        mRecordRing[(writeIdx + i) % kRecordRingSize] = samples[i];
    }
    mRecWriteIdx.store(writeIdx + toWrite, std::memory_order_release);
}

void AudioEngine::pushOutBusFrame(float left, float right) {
    size_t w = mOutBusWriteIdx.load(std::memory_order_relaxed);
    size_t r = mOutBusReadIdx.load(std::memory_order_acquire);
    if ((w - r) >= kOutBusRingFrames) {
        mOutBusReadIdx.store(r + 1, std::memory_order_release);
    }
    size_t slot = (w % kOutBusRingFrames) * 2;
    mOutBusRing[slot] = left;
    mOutBusRing[slot + 1] = right;
    mOutBusWriteIdx.store(w + 1, std::memory_order_release);
}

bool AudioEngine::popOutBusFrame(float& outLeft, float& outRight) {
    size_t w = mOutBusWriteIdx.load(std::memory_order_acquire);
    size_t r = mOutBusReadIdx.load(std::memory_order_relaxed);
    if (w == r) {
        outLeft = 0.0f;
        outRight = 0.0f;
        return false;
    }
    size_t slot = (r % kOutBusRingFrames) * 2;
    outLeft = mOutBusRing[slot];
    outRight = mOutBusRing[slot + 1];
    mOutBusReadIdx.store(r + 1, std::memory_order_release);
    return true;
}

void AudioEngine::pushMonitorFrame(float left, float right) {
    size_t w = mMonWriteIdx.load(std::memory_order_relaxed);
    size_t r = mMonReadIdx.load(std::memory_order_acquire);
    if ((w - r) >= kMonitorRingFrames) {
        mMonReadIdx.store(r + 1, std::memory_order_release);
    }
    size_t slot = (w % kMonitorRingFrames) * 2;
    mMonitorRing[slot] = left;
    mMonitorRing[slot + 1] = right;
    mMonWriteIdx.store(w + 1, std::memory_order_release);
}

bool AudioEngine::popMonitorFrame(float& outLeft, float& outRight) {
    size_t w = mMonWriteIdx.load(std::memory_order_acquire);
    size_t r = mMonReadIdx.load(std::memory_order_relaxed);
    if (w == r) {
        outLeft = 0.0f;
        outRight = 0.0f;
        return false;
    }
    size_t slot = (r % kMonitorRingFrames) * 2;
    outLeft = mMonitorRing[slot];
    outRight = mMonitorRing[slot + 1];
    mMonReadIdx.store(r + 1, std::memory_order_release);
    return true;
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames) {
    if (!audioStream || !audioData || numFrames <= 0) {
        return oboe::DataCallbackResult::Continue;
    }

    if (audioStream->getDirection() == oboe::Direction::Output) {
        renderOutputFrames(static_cast<float*>(audioData), numFrames);
    } else {
        processInputFrames(
                static_cast<const int16_t*>(audioData),
                numFrames,
                std::max(1, static_cast<int>(audioStream->getChannelCount())));
    }
    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) {
    if (error == oboe::Result::ErrorDisconnected) {
        restartOnDeviceChange();
    }
}

void AudioEngine::renderOutputFrames(float* outStereo, int32_t numFrames) {
    std::memset(outStereo, 0, sizeof(float) * static_cast<size_t>(numFrames) * 2);

    const float sr = static_cast<float>(std::max(8000, mOutputSampleRate.load()));
    const bool outEnabled = mOutputEnabled.load();
    const float masterVol = outEnabled ? mMasterVolume.load() : 0.0f;

    const int num = mTimeSigNumerator.load();
    const int den = mTimeSigDenominator.load();
    const int subdiv = std::max(1, mSubdivision.load());
    const bool accentFirst = mAccentFirstBeat.load();
    const float clickVol = mClickVolume.load();
    const int clickRoute = mClickRouting.load();

    const float vsVol = mVsVolume.load();
    const int vsRoute = mVsRouting.load();
    const float vsRate = mVsPlaybackRate.load();
    const bool loopOn = mVsLoopEnabled.load();
    const double loopStartFrame = static_cast<double>(mVsLoopStartSec.load()) * 48000.0;
    const double loopEndFrame = static_cast<double>(mVsLoopEndSec.load()) * 48000.0;
    const double vsStep = (48000.0 / static_cast<double>(sr)) * static_cast<double>(vsRate);

    const bool recording = mIsRecording.load(std::memory_order_relaxed);
    const bool recIn = mRecIncludeInput.load(std::memory_order_relaxed);
    const bool recVs = mRecIncludeVs.load(std::memory_order_relaxed);
    const bool recClick = mRecIncludeClick.load(std::memory_order_relaxed);
    const bool recStereo = mRecStereo.load(std::memory_order_relaxed);
    const bool inputStreamActive = mInputEnabled.load(std::memory_order_relaxed) && isInputStreamActive();
    const bool monitorOn = mInputMonitorEnabled.load(std::memory_order_relaxed) && inputStreamActive;
    const float monitorVol = mInputMonitorVolume.load(std::memory_order_relaxed);

    std::unique_lock<std::mutex> vsLock(mVsLock, std::try_to_lock);
    double playhead = mVsPlayheadFrame.load();
    if (mClickStateResetPending.exchange(false, std::memory_order_acq_rel)) {
        mClickSampleCounter = 0.0;
        mClickSubCounter = 0;
        mClickBeepRemaining = 0;
        mClickBeepTotal = 1;
        mClickPhase = 0.0f;
    }
    if (mClickAlignmentPending.exchange(false, std::memory_order_acq_rel)) {
        alignClickToVsPositionOnAudioThread(mPendingClickAlignmentFrame.load(std::memory_order_relaxed));
    }

    int16_t directRecBuf[512];
    int directRecCount = 0;

    for (int32_t i = 0; i < numFrames; ++i) {
        float mixL = 0.0f;
        float mixR = 0.0f;

        float isolatedVsL = 0.0f;
        float isolatedVsR = 0.0f;
        float isolatedClickL = 0.0f;
        float isolatedClickR = 0.0f;

        // 1. Clique: se Auto-Sync e o mapa offline estiverem prontos, segue o playhead do VS.
        if (mMetronomePlaying.load(std::memory_order_relaxed)) {
            const bool vsNow = mVsPlaying.load(std::memory_order_relaxed) && mVsTotalFrames.load(std::memory_order_relaxed) > 0;
            const int countInRem = mCountInBeatsRemaining.load(std::memory_order_relaxed);
            const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
            const bool mapSync = mAutoSyncBpmEnabled.load(std::memory_order_relaxed) &&
                    mAutoSyncSource.load(std::memory_order_relaxed) != SYNC_SRC_INPUT &&
                    vsNow && beatMap && !beatMap->beatFrames.empty() && countInRem <= 0;
            if (mapSync) {
                int beatIndex = mNextBeatMapIndex.load(std::memory_order_relaxed);
                int subTick = mMapSubdivisionTick.load(std::memory_order_relaxed);
                const int mapSize = static_cast<int>(beatMap->beatFrames.size());
                const int activeSubdiv = std::max(1, subdiv);
                const double frameEnd = playhead + vsStep;

                // Se o playhead saltou (por seek/loop), descarte eventos que já ficaram para trás.
                while (beatIndex < mapSize && beatMap->beatFrames[static_cast<size_t>(beatIndex)] < playhead - 1.0) {
                    ++beatIndex;
                    subTick = 0;
                }

                if (beatIndex < mapSize) {
                    double targetFrame = beatMap->beatFrames[static_cast<size_t>(beatIndex)];
                    if (subTick > 0 && beatIndex + 1 < mapSize) {
                        const double beatStart = beatMap->beatFrames[static_cast<size_t>(beatIndex)];
                        const double beatEnd = beatMap->beatFrames[static_cast<size_t>(beatIndex + 1)];
                        targetFrame = beatStart + (beatEnd - beatStart) *
                                static_cast<double>(subTick) / static_cast<double>(activeSubdiv);
                    } else {
                        subTick = 0;
                    }

                    if (targetFrame <= frameEnd + 1.0) {
                        const bool mainBeat = (subTick == 0);
                        if (mainBeat) {
                            const int beatInBar = beatIndex % std::max(1, num);
                            mCurrentBeat.store(beatInBar + 1, std::memory_order_relaxed);
                            const bool accented = (beatInBar == 0) && accentFirst;
                            mClickFreq = accented ? 1500.0f : 1000.0f;
                            mClickBeepTotal = static_cast<int>(sr * (accented ? 0.042f : 0.032f));
                            mClickSubCounter = 0;
                        } else {
                            mClickFreq = 780.0f;
                            mClickBeepTotal = static_cast<int>(sr * 0.020f);
                            mClickSubCounter = subTick;
                        }
                        mClickBeepRemaining = mClickBeepTotal;
                        mClickPhase = 0.0f;

                        if (activeSubdiv > 1 && beatIndex + 1 < mapSize && subTick + 1 < activeSubdiv) {
                            subTick = (mainBeat ? 1 : subTick + 1);
                        } else {
                            ++beatIndex;
                            subTick = 0;
                        }
                    }
                }
                mNextBeatMapIndex.store(beatIndex, std::memory_order_relaxed);
                mMapSubdivisionTick.store(subTick, std::memory_order_relaxed);
            } else {
                // Mantém o clique regular se ainda não há mapa ou se a análise não encontrou batidas.
                // Quando o mapa fica pronto, a sincronização passa a seguir o playhead do VS.
                const double effectiveBpm = (vsNow ? static_cast<double>(mBpm.load()) * vsRate
                                                    : static_cast<double>(mBpm.load()));
                const double samplesPerBeat = (60.0 / std::max(15.0, effectiveBpm)) *
                        (4.0 / static_cast<double>(den)) * static_cast<double>(sr);
                const int activeSubdiv = (countInRem > 0) ? 1 : subdiv;
                const double samplesPerTick = samplesPerBeat / static_cast<double>(activeSubdiv);

                if (mClickSampleCounter <= 0.0) {
                    if (countInRem > 0) {
                        const int nextBeat = (mCurrentBeat.load(std::memory_order_relaxed) % num) + 1;
                        mCurrentBeat.store(nextBeat, std::memory_order_relaxed);
                        mCountInBeatsRemaining.store(countInRem - 1, std::memory_order_relaxed);
                        const bool accented = (nextBeat == 1) && accentFirst;
                        mClickFreq = accented ? 1500.0f : 1000.0f;
                        mClickBeepTotal = static_cast<int>(sr * (accented ? 0.042f : 0.032f));
                        mClickBeepRemaining = mClickBeepTotal;
                        mClickPhase = 0.0f;
                        mClickSampleCounter += samplesPerBeat;
                    } else {
                        if (mStartVsAfterCountIn.exchange(false)) {
                            mVsPlaying.store(true);
                            if (!mKeepClickAfterCountIn.load()) {
                                mMetronomePlaying.store(false);
                                mCurrentBeat.store(0);
                                mClickSubCounter = 0;
                                mClickBeepRemaining = 0;
                            }
                        }
                        if (mMetronomePlaying.load()) {
                            const bool mainBeat = (mClickSubCounter == 0);
                            if (mainBeat) {
                                const int nextBeat = (mCurrentBeat.load(std::memory_order_relaxed) % num) + 1;
                                mCurrentBeat.store(nextBeat, std::memory_order_relaxed);
                                const bool accented = (nextBeat == 1) && accentFirst;
                                mClickFreq = accented ? 1500.0f : 1000.0f;
                                mClickBeepTotal = static_cast<int>(sr * (accented ? 0.042f : 0.032f));
                            } else {
                                mClickFreq = 780.0f;
                                mClickBeepTotal = static_cast<int>(sr * 0.020f);
                            }
                            mClickBeepRemaining = mClickBeepTotal;
                            mClickPhase = 0.0f;
                            mClickSubCounter = (mClickSubCounter + 1) % activeSubdiv;
                            mClickSampleCounter += samplesPerTick;
                        }
                    }
                }
                mClickSampleCounter -= 1.0;
            }

            // Síntese do clique compartilhada entre modo de mapa e modo manual/count-in.
            if (mClickBeepRemaining > 0) {
                const float progress = 1.0f - (static_cast<float>(mClickBeepRemaining) /
                        static_cast<float>(std::max(1, mClickBeepTotal)));
                const float env = std::exp(-progress * 5.5f);
                const float subGain = (mClickSubCounter == 1 || subdiv == 1) ? 0.75f : 0.45f;
                const float clickSample = std::sin(mClickPhase) * env * clickVol * subGain;
                mClickPhase += (kTwoPi * mClickFreq) / sr;
                if (mClickPhase > kTwoPi) mClickPhase -= kTwoPi;
                --mClickBeepRemaining;
                if (clickRoute == ROUTE_L || clickRoute == ROUTE_LR) {
                    mixL += clickSample;
                    isolatedClickL = clickSample;
                }
                if (clickRoute == ROUTE_R || clickRoute == ROUTE_LR) {
                    mixR += clickSample;
                    isolatedClickR = clickSample;
                }
                if (clickRoute == ROUTE_MUTE) {
                    isolatedClickL = clickSample;
                    isolatedClickR = clickSample;
                }
            }
        }

        // 2. Reprodução do VS; as batidas do VS já foram analisadas fora do callback.
        const bool hasVsData = vsLock.owns_lock() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_relaxed) > 0 && mVsBuffer && !mVsBuffer->empty();
        if (hasVsData) {
            if (loopOn && loopEndFrame > loopStartFrame && playhead >= loopEndFrame) {
                playhead = loopStartFrame;
                if (mMetronomePlaying.load()) {
                    alignClickToVsPositionOnAudioThread(playhead);
                }
            }
            if (playhead >= static_cast<double>(mVsTotalFrames.load(std::memory_order_relaxed) - 1)) {
                mVsPlaying.store(false);
                mVsPlayheadFrame.store(0.0);
                resetBeatDetector();
                if (mMetronomePlaying.load()) {
                    mMetronomePlaying.store(false);
                    mCurrentBeat.store(0);
                    mClickBeepRemaining = 0;
                }
            } else {
                int idx0 = static_cast<int>(playhead);
                int idx1 = std::min(idx0 + 1, mVsTotalFrames.load(std::memory_order_relaxed) - 1);
                float frac = static_cast<float>(playhead - static_cast<double>(idx0));

                float rawL = 0.0f, rawR = 0.0f;
                if (mVsChannels == 1) {
                    float v0 = (*mVsBuffer)[static_cast<size_t>(idx0)] / 32768.0f;
                    float v1 = (*mVsBuffer)[static_cast<size_t>(idx1)] / 32768.0f;
                    rawL = rawR = v0 + (v1 - v0) * frac;
                } else {
                    float l0 = (*mVsBuffer)[static_cast<size_t>(idx0 * 2)] / 32768.0f;
                    float l1 = (*mVsBuffer)[static_cast<size_t>(idx1 * 2)] / 32768.0f;
                    float r0 = (*mVsBuffer)[static_cast<size_t>(idx0 * 2 + 1)] / 32768.0f;
                    float r1 = (*mVsBuffer)[static_cast<size_t>(idx1 * 2 + 1)] / 32768.0f;
                    rawL = l0 + (l1 - l0) * frac;
                    rawR = r0 + (r1 - r0) * frac;
                }

                float sL = rawL * vsVol;
                float sR = rawR * vsVol;

                if (vsRoute == ROUTE_L) {
                    float monoVs = 0.5f * (sL + sR);
                    mixL += monoVs;
                    isolatedVsL = monoVs;
                } else if (vsRoute == ROUTE_R) {
                    float monoVs = 0.5f * (sL + sR);
                    mixR += monoVs;
                    isolatedVsR = monoVs;
                } else if (vsRoute == ROUTE_LR) {
                    mixL += sL;
                    mixR += sR;
                    isolatedVsL = sL;
                    isolatedVsR = sR;
                } else {
                    isolatedVsL = sL;
                    isolatedVsR = sR;
                }

                playhead += vsStep;
                mVsPlayheadFrame.store(playhead);
            }
        }

        // 3. Monitoração direta da entrada (retorno no fone sem precisar gravar)
        if (monitorOn) {
            float monL = 0.0f, monR = 0.0f;
            if (popMonitorFrame(monL, monR)) {
                mixL += monL * monitorVol;
                mixR += monR * monitorVol;
            }
        }

        // 4. Tom de referência do afinador
        int refRem = mRefToneSamplesRemaining.load();
        if (refRem > 0) {
            float refSample = std::sin(mRefTonePhase) * 0.35f;
            mRefTonePhase += (kTwoPi * mRefToneFreq.load()) / sr;
            if (mRefTonePhase > kTwoPi) mRefTonePhase -= kTwoPi;
            mRefToneSamplesRemaining.store(refRem - 1);
            mixL += refSample;
            mixR += refSample;
        }

        // 5. Vinheta Rock de Abertura
        int riffRem = mStartupRiffSamplesRemaining.load();
        if (riffRem > 0) {
            float elapsed = 1.0f - (static_cast<float>(riffRem) / static_cast<float>(mStartupRiffTotalSamples));
            bool secondHit = elapsed >= 0.22f;
            float localT = secondHit ? (elapsed - 0.22f) / 0.78f : (elapsed / 0.22f);
            float env = secondHit ? std::exp(-localT * 2.8f) : std::exp(-localT * 6.5f);

            float rawChord = 0.50f * std::sin(mRiffPhase1)
                           + 0.35f * std::sin(mRiffPhase2)
                           + 0.25f * std::sin(mRiffPhase3);
            float driven = std::tanh(rawChord * 3.4f) * 0.28f * env;

            float kickFreq = 135.0f * std::exp(-localT * 18.0f) + 48.0f;
            float kick = std::sin(mRiffKickPhase) * std::exp(-localT * 14.0f) * 0.24f;

            mRiffPhase1 += (kTwoPi * 82.41f) / sr;
            mRiffPhase2 += (kTwoPi * 123.47f) / sr;
            mRiffPhase3 += (kTwoPi * 164.81f) / sr;
            mRiffKickPhase += (kTwoPi * kickFreq) / sr;
            if (mRiffPhase1 > kTwoPi) mRiffPhase1 -= kTwoPi;
            if (mRiffPhase2 > kTwoPi) mRiffPhase2 -= kTwoPi;
            if (mRiffPhase3 > kTwoPi) mRiffPhase3 -= kTwoPi;
            if (mRiffKickPhase > kTwoPi) mRiffKickPhase -= kTwoPi;

            mStartupRiffSamplesRemaining.store(riffRem - 1);
            mixL += driven * 0.92f + kick;
            mixR += driven * 1.00f + kick;
        }

        // 6. Alimenta barramento de gravação
        if (recording) {
            float busL = (recVs ? isolatedVsL : 0.0f) + (recClick ? isolatedClickL : 0.0f);
            float busR = (recVs ? isolatedVsR : 0.0f) + (recClick ? isolatedClickR : 0.0f);

            if (recIn && inputStreamActive) {
                pushOutBusFrame(busL, busR);
            } else {
                if (recStereo) {
                    directRecBuf[directRecCount++] = floatToInt16(busL);
                    directRecBuf[directRecCount++] = floatToInt16(busR);
                } else {
                    directRecBuf[directRecCount++] = floatToInt16(0.5f * (busL + busR));
                }
                if (directRecCount >= 510) {
                    pushRecordSamples(directRecBuf, directRecCount);
                    directRecCount = 0;
                }
            }
        }

        outStereo[i * 2] = clampf(mixL * masterVol, -1.0f, 1.0f);
        outStereo[i * 2 + 1] = clampf(mixR * masterVol, -1.0f, 1.0f);
    }

    if (directRecCount > 0) {
        pushRecordSamples(directRecBuf, directRecCount);
    }
}

void AudioEngine::updateBiquadCoefficients() {
    float sr = static_cast<float>(std::max(8000, mInputSampleRate.load()));

    // HPF 60 Hz Butterworth
    {
        float w0 = kTwoPi * 60.0f / sr;
        float alpha = std::sin(w0) / (2.0f * 0.7071f);
        float cosw0 = std::cos(w0);
        float a0 = 1.0f + alpha;
        float b0 = (1.0f + cosw0) * 0.5f / a0;
        float b1 = -(1.0f + cosw0) / a0;
        float b2 = b0;
        float a1 = -2.0f * cosw0 / a0;
        float a2 = (1.0f - alpha) / a0;
        for (int ch = 0; ch < 2; ++ch) {
            mHpfFilter[ch].b0 = b0; mHpfFilter[ch].b1 = b1; mHpfFilter[ch].b2 = b2;
            mHpfFilter[ch].a1 = a1; mHpfFilter[ch].a2 = a2;
        }
    }

    // Low Shelf 100 Hz
    {
        float A = std::pow(10.0f, mEqLowDb.load() / 40.0f);
        float w0 = kTwoPi * 100.0f / sr;
        float cosw0 = std::cos(w0);
        float sinw0 = std::sin(w0);
        float alpha = sinw0 / 2.0f * std::sqrt(2.0f);
        float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;
        float a0 = (A + 1.0f) + (A - 1.0f) * cosw0 + twoSqrtAAlpha;
        for (int ch = 0; ch < 2; ++ch) {
            mLowShelf[ch].b0 = A * ((A + 1.0f) - (A - 1.0f) * cosw0 + twoSqrtAAlpha) / a0;
            mLowShelf[ch].b1 = 2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosw0) / a0;
            mLowShelf[ch].b2 = A * ((A + 1.0f) - (A - 1.0f) * cosw0 - twoSqrtAAlpha) / a0;
            mLowShelf[ch].a1 = -2.0f * ((A - 1.0f) + (A + 1.0f) * cosw0) / a0;
            mLowShelf[ch].a2 = ((A + 1.0f) + (A - 1.0f) * cosw0 - twoSqrtAAlpha) / a0;
        }
    }

    // Mid Peak 1000 Hz
    {
        float A = std::pow(10.0f, mEqMidDb.load() / 40.0f);
        float w0 = kTwoPi * 1000.0f / sr;
        float cosw0 = std::cos(w0);
        float alpha = std::sin(w0) / (2.0f * 1.0f);
        float a0 = 1.0f + alpha / A;
        for (int ch = 0; ch < 2; ++ch) {
            mMidPeak[ch].b0 = (1.0f + alpha * A) / a0;
            mMidPeak[ch].b1 = (-2.0f * cosw0) / a0;
            mMidPeak[ch].b2 = (1.0f - alpha * A) / a0;
            mMidPeak[ch].a1 = (-2.0f * cosw0) / a0;
            mMidPeak[ch].a2 = (1.0f - alpha / A) / a0;
        }
    }

    // High Shelf 8000 Hz
    {
        float A = std::pow(10.0f, mEqHighDb.load() / 40.0f);
        float w0 = kTwoPi * 8000.0f / sr;
        float cosw0 = std::cos(w0);
        float sinw0 = std::sin(w0);
        float alpha = sinw0 / 2.0f * std::sqrt(2.0f);
        float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;
        float a0 = (A + 1.0f) - (A - 1.0f) * cosw0 + twoSqrtAAlpha;
        for (int ch = 0; ch < 2; ++ch) {
            mHighShelf[ch].b0 = A * ((A + 1.0f) + (A - 1.0f) * cosw0 + twoSqrtAAlpha) / a0;
            mHighShelf[ch].b1 = -2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosw0) / a0;
            mHighShelf[ch].b2 = A * ((A + 1.0f) + (A - 1.0f) * cosw0 - twoSqrtAAlpha) / a0;
            mHighShelf[ch].a1 = 2.0f * ((A - 1.0f) - (A + 1.0f) * cosw0) / a0;
            mHighShelf[ch].a2 = ((A + 1.0f) - (A - 1.0f) * cosw0 - twoSqrtAAlpha) / a0;
        }
    }
}

void AudioEngine::processInputFrames(const int16_t* inData, int32_t numFrames, int32_t channelCount) {
    if (mBeatDetectorResetPending.exchange(false, std::memory_order_acq_rel)) {
        resetBeatDetectorState();
    }
    if (mEqDirty.exchange(false)) {
        updateBiquadCoefficients();
    }

    const float gain = mInputGainLinear.load();
    const bool hpfOn = mHpfEnabled.load();
    const bool gateOn = mGateEnabled.load();
    const float gateThreshLin = std::pow(10.0f, mGateThresholdDb.load() / 20.0f);
    const bool compOn = mCompEnabled.load();
    const bool limiterOn = mLimiterEnabled.load();
    const bool recording = mIsRecording.load();
    const bool recIn = mRecIncludeInput.load();
    const bool recStereo = mRecStereo.load();
    const bool monitorOn = mInputMonitorEnabled.load();
    const int syncSrc = mAutoSyncSource.load();
    const bool vsActive = mVsPlaying.load();
    const float inSr = static_cast<float>(std::max(8000, mInputSampleRate.load()));

    float sumSq = 0.0f;
    float maxGrDb = 0.0f;

    int16_t localRecBuf[512];
    int localRecCount = 0;

    for (int32_t i = 0; i < numFrames; ++i) {
        float inL = inData[i * channelCount] / 32768.0f;
        float inR = (channelCount > 1) ? (inData[i * channelCount + 1] / 32768.0f) : inL;

        inL *= gain;
        inR *= gain;

        if (hpfOn) {
            inL = mHpfFilter[0].process(inL);
            inR = mHpfFilter[1].process(inR);
        }

        inL = mHighShelf[0].process(mMidPeak[0].process(mLowShelf[0].process(inL)));
        inR = mHighShelf[1].process(mMidPeak[1].process(mLowShelf[1].process(inR)));

        float peak = std::max(std::abs(inL), std::abs(inR));

        if (gateOn && peak < gateThreshLin) {
            inL *= 0.015f;
            inR *= 0.015f;
        }

        if (compOn) {
            mCompEnv = 0.995f * mCompEnv + 0.005f * peak;
            constexpr float thresh = 0.251f; // -12 dBFS
            if (mCompEnv > thresh) {
                float overDb = 20.0f * std::log10(mCompEnv / thresh);
                float grDb = overDb * (1.0f - (1.0f / 3.0f));
                float grLin = std::pow(10.0f, -grDb / 20.0f);
                inL *= grLin;
                inR *= grLin;
                maxGrDb = std::max(maxGrDb, grDb);
            }
        }

        if (limiterOn) {
            constexpr float ceilLin = 0.841f; // -1.5 dBFS
            inL = clampf(inL, -ceilLin, ceilLin);
            inR = clampf(inR, -ceilLin, ceilLin);
        }

        float mono = 0.5f * (inL + inR);
        sumSq += mono * mono;

        // Só alimenta o detector pela entrada ao vivo se o usuário selecionou Entrada ou Auto (sem VS)
        if (syncSrc == SYNC_SRC_INPUT || (syncSrc == SYNC_SRC_AUTO && !vsActive)) {
            feedBeatDetectorSample(mono, inSr, false);
        }

        if (monitorOn) {
            pushMonitorFrame(inL, inR);
        }

        mPitchWindow[mPitchWritePos] = mono;
        mPitchWritePos = (mPitchWritePos + 1) % kPitchBufferSize;

        if (recording && recIn) {
            float busL = 0.0f;
            float busR = 0.0f;
            popOutBusFrame(busL, busR);

            float recL = clampf(inL + busL, -1.0f, 1.0f);
            float recR = clampf(inR + busR, -1.0f, 1.0f);
            if (recStereo) {
                localRecBuf[localRecCount++] = floatToInt16(recL);
                localRecBuf[localRecCount++] = floatToInt16(recR);
            } else {
                localRecBuf[localRecCount++] = floatToInt16(0.5f * (recL + recR));
            }
            if (localRecCount >= 510) {
                pushRecordSamples(localRecBuf, localRecCount);
                localRecCount = 0;
            }
        }
    }

    if (localRecCount > 0) {
        pushRecordSamples(localRecBuf, localRecCount);
    }

    float rms = std::sqrt(sumSq / static_cast<float>(std::max(1, numFrames)));
    float levelDb = (rms > 1e-6f) ? (20.0f * std::log10(rms)) : -96.0f;
    mInputLevelDb.store(clampf(levelDb, -96.0f, 0.0f));
    mCompressorGrDb.store(maxGrDb);

    // Detecção de Pitch (Autocorrelação para afinador)
    if (levelDb > -48.0f) {
        int sr = std::max(8000, mInputSampleRate.load());
        int minLag = sr / 1000;
        int maxLag = std::min(static_cast<int>(kPitchBufferSize / 2), sr / 45);
        float bestCorr = 0.0f;
        int bestLag = 0;

        for (int lag = minLag; lag < maxLag; ++lag) {
            float corr = 0.0f;
            float normA = 0.0f;
            float normB = 0.0f;
            for (int j = 0; j < maxLag; j += 2) {
                float a = mPitchWindow[(mPitchWritePos + j) % kPitchBufferSize];
                float b = mPitchWindow[(mPitchWritePos + j + lag) % kPitchBufferSize];
                corr += a * b;
                normA += a * a;
                normB += b * b;
            }
            float denom = std::sqrt(normA * normB) + 1e-9f;
            float nCorr = corr / denom;
            if (nCorr > bestCorr) {
                bestCorr = nCorr;
                bestLag = lag;
            }
        }

        if (bestCorr > 0.72f && bestLag > 0) {
            mDetectedPitchHz.store(static_cast<float>(sr) / static_cast<float>(bestLag));
        }
    } else {
        mDetectedPitchHz.store(0.0f);
    }
}
