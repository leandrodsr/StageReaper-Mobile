#include "AudioEngine.h"
#include <algorithm>
#include <cmath>
#include <cstring>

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
      mOutBusRing(kOutBusRingFrames * 2, 0.0f) {}

AudioEngine::~AudioEngine() {
    stopEngine();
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
    mDetLowBpf.reset();
    mDetMidBpf.reset();
    mDetHighBpf.reset();
    mDetClockSec = 0.0;
    mDetHopCounter = 0;
    mDetLowSqAccum = 0.0f;
    mDetMidSqAccum = 0.0f;
    mDetHighSqAccum = 0.0f;
    mDetLowMean = 0.0f;
    mDetMidMean = 0.0f;
    mDetHighMean = 0.0f;
    mDetPrevFlux = 0.0f;
    mDetFluxThreshold = 0.02f;
    mDetLastOnsetSec = -10.0;
    mOnsetCount = 0;
    mOnsetWriteIdx = 0;
    mDetectedBpm.store(0.0f);
}

void AudioEngine::updateDetectorFilters(float sampleRate) {
    if (std::abs(sampleRate - mDetFilterSampleRate) < 1.0f) return;
    mDetFilterSampleRate = sampleRate;
    configureBandPass(90.0f, 1.1f, sampleRate,
                      mDetLowBpf.b0, mDetLowBpf.b1, mDetLowBpf.b2, mDetLowBpf.a1, mDetLowBpf.a2);
    configureBandPass(750.0f, 1.0f, sampleRate,
                      mDetMidBpf.b0, mDetMidBpf.b1, mDetMidBpf.b2, mDetMidBpf.a1, mDetMidBpf.a2);
    configureBandPass(5000.0f, 1.2f, sampleRate,
                      mDetHighBpf.b0, mDetHighBpf.b1, mDetHighBpf.b2, mDetHighBpf.a1, mDetHighBpf.a2);
    mDetLowBpf.reset();
    mDetMidBpf.reset();
    mDetHighBpf.reset();
}

void AudioEngine::feedBeatDetectorSample(float monoSample, float sampleRate, bool isLowDominantSource) {
    updateDetectorFilters(sampleRate);

    float lowS = mDetLowBpf.process(monoSample);
    float midS = mDetMidBpf.process(monoSample);
    float highS = mDetHighBpf.process(monoSample);

    mDetLowSqAccum += lowS * lowS;
    mDetMidSqAccum += midS * midS;
    mDetHighSqAccum += highS * highS;
    ++mDetHopCounter;

    // Janela de 5ms (200 Hz) para detecção de ataque (onset)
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

    // Médias móveis adaptativas por banda
    mDetLowMean = 0.95f * mDetLowMean + 0.05f * eLow;
    mDetMidMean = 0.95f * mDetMidMean + 0.05f * eMid;
    mDetHighMean = 0.95f * mDetHighMean + 0.05f * eHigh;

    // Fluxo espectral positivo (só transientes de ataque)
    float fluxLow = std::max(0.0f, eLow - mDetLowMean * 1.32f);
    float fluxMid = std::max(0.0f, eMid - mDetMidMean * 1.38f);
    float fluxHigh = std::max(0.0f, eHigh - mDetHighMean * 1.45f);

    float wLow = isLowDominantSource ? 1.55f : 1.35f;
    float totalFlux = (wLow * fluxLow) + (1.00f * fluxMid) + (0.65f * fluxHigh);

    // Limiar dinâmico com decaimento suave
    mDetFluxThreshold = std::max(0.008f, mDetFluxThreshold * 0.965f);

    // Período refratário mínimo de 235 ms (~255 BPM máx) para evitar repiques de pratos/double-kick
    if (totalFlux > mDetFluxThreshold &&
        totalFlux >= mDetPrevFlux &&
        (mDetClockSec - mDetLastOnsetSec) >= 0.235) {

        mDetFluxThreshold = totalFlux * 1.18f;
        mDetLastOnsetSec = mDetClockSec;

        // Pulsa imediatamente o contador visual em tempo real
        mDetectedBeatCounter.fetch_add(1, std::memory_order_relaxed);

        // Registra instante e peso grave do ataque na janela deslizante
        float lowRatio = (fluxLow + 1e-5f) / (fluxLow + fluxMid + fluxHigh + 1e-5f);
        mOnsetTimesSec[mOnsetWriteIdx] = mDetClockSec;
        mOnsetLowWeights[mOnsetWriteIdx] = 0.75f + lowRatio;
        mOnsetWriteIdx = (mOnsetWriteIdx + 1) % kMaxOnsetHistory;
        if (mOnsetCount < kMaxOnsetHistory) {
            ++mOnsetCount;
        }

        evaluateOnsetTempo();
    }

    mDetPrevFlux = totalFlux;
}

void AudioEngine::evaluateOnsetTempo() {
    if (mOnsetCount < 4) return;

    // Coleta ataques válidos dos últimos 8 segundos em ordem cronológica
    double times[kMaxOnsetHistory];
    float weights[kMaxOnsetHistory];
    int validCount = 0;

    int oldestIdx = (mOnsetCount < kMaxOnsetHistory) ? 0 : mOnsetWriteIdx;
    for (int i = 0; i < mOnsetCount; ++i) {
        int idx = (oldestIdx + i) % kMaxOnsetHistory;
        if ((mDetClockSec - mOnsetTimesSec[idx]) <= 8.0) {
            times[validCount] = mOnsetTimesSec[idx];
            weights[validCount] = mOnsetLowWeights[idx];
            ++validCount;
        }
    }

    if (validCount < 4) return;

    // Histograma contínuo de BPM [65..195] (131 bins)
    constexpr int kMinBinBpm = 65;
    constexpr int kMaxBinBpm = 195;
    constexpr int kNumBins = (kMaxBinBpm - kMinBinBpm) + 1;
    float hist[kNumBins] = {0.0f};

    for (int i = 0; i < validCount; ++i) {
        for (int step = 1; step <= 4 && (i + step) < validCount; ++step) {
            double dt = times[i + step] - times[i];
            if (dt < 0.24 || dt > 2.8) continue;

            double rawBpm = 60.0 / dt;
            // Trava anti-oitava: normaliza para a faixa humana [68..188] BPM
            while (rawBpm < 68.0) rawBpm *= 2.0;
            while (rawBpm > 188.0) rawBpm *= 0.5;

            int centerBin = static_cast<int>(std::lround(rawBpm)) - kMinBinBpm;
            if (centerBin < 0 || centerBin >= kNumBins) continue;

            // Recência + peso dos graves (bumbo/baixo) + preferência por intervalos adjacentes
            float recency = 0.65f + 0.35f * (static_cast<float>(i + step) / static_cast<float>(validCount));
            float stepWeight = (step == 1) ? 1.25f : ((step == 2) ? 1.0f : 0.7f);
            float pairWeight = 0.5f * (weights[i] + weights[i + step]) * recency * stepWeight;

            // Preferência perceptiva suave centrada em ~118 BPM (evita dobra desnecessária)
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

    if (bestBin >= 0 && bestScore > 1.8f) {
        // Centroide refinado ao redor do pico
        float numSum = 0.0f;
        float denSum = 0.0f;
        for (int b = std::max(0, bestBin - 2); b <= std::min(kNumBins - 1, bestBin + 2); ++b) {
            float bpmVal = static_cast<float>(kMinBinBpm + b);
            numSum += bpmVal * hist[b];
            denSum += hist[b];
        }
        float refinedBpm = (denSum > 0.0f) ? (numSum / denSum) : static_cast<float>(kMinBinBpm + bestBin);
        refinedBpm = clampf(std::round(refinedBpm * 2.0f) / 2.0f, 55.0f, 210.0f);

        mDetectedBpm.store(refinedBpm);

        // Se Auto-Sync estiver ativo, acompanha o tempo calculado sem micro-oscilações
        if (mAutoSyncBpmEnabled.load()) {
            float currentBpm = mBpm.load();
            if (std::abs(refinedBpm - currentBpm) >= 1.2f) {
                mBpm.store(refinedBpm);
            }
        }
    }
}

void AudioEngine::alignClickToVsPosition(double vsFrame48k) {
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
    mClickBeepRemaining = 0;
}

void AudioEngine::setMetronomePlaying(bool playing) {
    bool wasPlaying = mMetronomePlaying.exchange(playing);
    if (playing && !wasPlaying) {
        mCountInBeatsRemaining.store(0);
        if (mVsPlaying.load() && mVsTotalFrames > 0) {
            alignClickToVsPosition(mVsPlayheadFrame.load());
        } else {
            mClickSampleCounter = 0.0;
            mCurrentBeat.store(0);
        }
    } else if (!playing) {
        mCountInBeatsRemaining.store(0);
        mCurrentBeat.store(0);
        mClickBeepRemaining = 0;
    }
}

void AudioEngine::startCountIn(int bars, bool startVsAfter, bool keepClickAfter) {
    int num = std::max(1, mTimeSigNumerator.load());
    int totalBeats = std::max(1, bars) * num;
    mStartVsAfterCountIn.store(startVsAfter);
    mKeepClickAfterCountIn.store(keepClickAfter);
    mCountInBeatsRemaining.store(totalBeats);
    mClickSampleCounter = 0.0;
    mCurrentBeat.store(0);
    mClickBeepRemaining = 0;
    mMetronomePlaying.store(true);
}

void AudioEngine::setBpm(float bpm) {
    mBpm.store(clampf(bpm, 30.0f, 300.0f));
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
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
        }
    }
}

void AudioEngine::setTimeSignature(int numerator, int denominator) {
    mTimeSigNumerator.store(std::max(1, std::min(16, numerator)));
    mTimeSigDenominator.store(denominator == 8 ? 8 : 4);
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
        alignClickToVsPosition(mVsPlayheadFrame.load());
    }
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
    std::lock_guard<std::mutex> lock(mVsLock);
    mVsPlaying.store(false);
    mVsPlayheadFrame.store(0.0);
    resetBeatDetector();
    if (!interleavedData || numFrames <= 0 || channels <= 0) {
        mVsBuffer.clear();
        mVsTotalFrames = 0;
        mVsChannels = 2;
        return;
    }
    mVsChannels = channels;
    mVsTotalFrames = numFrames;
    size_t totalSamples = static_cast<size_t>(numFrames) * static_cast<size_t>(channels);
    mVsBuffer.assign(interleavedData, interleavedData + totalSamples);
}

void AudioEngine::unloadVsTrack() {
    std::lock_guard<std::mutex> lock(mVsLock);
    mVsPlaying.store(false);
    mVsPlayheadFrame.store(0.0);
    mVsBuffer.clear();
    mVsTotalFrames = 0;
    resetBeatDetector();
}

void AudioEngine::setVsPlaying(bool playing) {
    bool wasPlaying = mVsPlaying.exchange(playing);
    if (playing && !wasPlaying) {
        resetBeatDetector();
        if (mMetronomePlaying.load() && mCountInBeatsRemaining.load() <= 0) {
            alignClickToVsPosition(mVsPlayheadFrame.load());
        }
    } else if (!playing && wasPlaying) {
        resetBeatDetector();
    }
}

void AudioEngine::seekVs(float positionSec) {
    double targetFrame = std::max(0.0, static_cast<double>(positionSec) * 48000.0);
    mVsPlayheadFrame.store(targetFrame);
    resetBeatDetector();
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
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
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
    return static_cast<float>(mVsTotalFrames) / 48000.0f;
}

void AudioEngine::setMasterVolume(float volume) {
    mMasterVolume.store(clampf(volume, 0.0f, 1.5f));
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

    std::unique_lock<std::mutex> vsLock(mVsLock, std::try_to_lock);
    double playhead = mVsPlayheadFrame.load();

    int16_t directRecBuf[512];
    int directRecCount = 0;

    for (int32_t i = 0; i < numFrames; ++i) {
        float mixL = 0.0f;
        float mixR = 0.0f;

        float isolatedVsL = 0.0f;
        float isolatedVsR = 0.0f;
        float isolatedClickL = 0.0f;
        float isolatedClickR = 0.0f;

        // 1. Metrônomo (processado primeiro para transição sample-accurate de Count-In -> VS)
        if (mMetronomePlaying.load()) {
            const bool vsNow = mVsPlaying.load();
            const float bpm = mBpm.load();
            const double effectiveBpm = (vsNow && mVsTotalFrames > 0)
                    ? (static_cast<double>(bpm) * static_cast<double>(vsRate))
                    : static_cast<double>(bpm);
            const double samplesPerBeat = (60.0 / std::max(15.0, effectiveBpm)) * (4.0 / static_cast<double>(den)) * static_cast<double>(sr);

            if (mClickSampleCounter <= 0.0) {
                int countInRem = mCountInBeatsRemaining.load();
                if (countInRem > 0) {
                    // Avança batida do Count-In (1..num)
                    int prevBeat = mCurrentBeat.load();
                    int nextBeat = (prevBeat % num) + 1;
                    mCurrentBeat.store(nextBeat);
                    mCountInBeatsRemaining.store(countInRem - 1);

                    bool isAccentedBeat = (nextBeat == 1) && accentFirst;
                    mClickFreq = isAccentedBeat ? 1500.0f : 1000.0f;
                    mClickBeepTotal = static_cast<int>(sr * (isAccentedBeat ? 0.042f : 0.032f));
                    mClickBeepRemaining = mClickBeepTotal;
                    mClickPhase = 0.0f;
                    mClickSampleCounter += samplesPerBeat;
                } else {
                    // Se havia Count-In configurado e acabou agora, dispara o VS na batida 1 exata
                    if (mStartVsAfterCountIn.exchange(false)) {
                        mVsPlaying.store(true);
                        if (!mKeepClickAfterCountIn.load()) {
                            mMetronomePlaying.store(false);
                            mCurrentBeat.store(0);
                            mClickBeepRemaining = 0;
                        }
                    }

                    if (mMetronomePlaying.load()) {
                        int prevBeat = mCurrentBeat.load();
                        int nextBeat = (prevBeat % num) + 1;
                        mCurrentBeat.store(nextBeat);
                        bool isAccentedBeat = (nextBeat == 1) && accentFirst;
                        mClickFreq = isAccentedBeat ? 1500.0f : 1000.0f;
                        mClickBeepTotal = static_cast<int>(sr * (isAccentedBeat ? 0.042f : 0.032f));
                        mClickBeepRemaining = mClickBeepTotal;
                        mClickPhase = 0.0f;
                        mClickSampleCounter += samplesPerBeat;
                    }
                }
            }
            mClickSampleCounter -= 1.0;

            if (mClickBeepRemaining > 0) {
                float progress = 1.0f - (static_cast<float>(mClickBeepRemaining) / static_cast<float>(std::max(1, mClickBeepTotal)));
                float env = std::exp(-progress * 5.5f);
                float clickSample = std::sin(mClickPhase) * env * clickVol * 0.75f;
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

        // 2. Backing Track / VS + Análise Multi-Banda de BPM em Tempo Real
        const bool hasVsData = vsLock.owns_lock() && mVsPlaying.load() && mVsTotalFrames > 0 && !mVsBuffer.empty();
        if (hasVsData) {
            if (loopOn && loopEndFrame > loopStartFrame && playhead >= loopEndFrame) {
                playhead = loopStartFrame;
                if (mMetronomePlaying.load()) {
                    alignClickToVsPosition(playhead);
                }
            }
            if (playhead >= static_cast<double>(mVsTotalFrames - 1)) {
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
                int idx1 = std::min(idx0 + 1, mVsTotalFrames - 1);
                float frac = static_cast<float>(playhead - static_cast<double>(idx0));

                float rawL = 0.0f, rawR = 0.0f;
                if (mVsChannels == 1) {
                    float v0 = mVsBuffer[idx0] / 32768.0f;
                    float v1 = mVsBuffer[idx1] / 32768.0f;
                    rawL = rawR = v0 + (v1 - v0) * frac;
                } else {
                    float l0 = mVsBuffer[idx0 * 2] / 32768.0f;
                    float l1 = mVsBuffer[idx1 * 2] / 32768.0f;
                    float r0 = mVsBuffer[idx0 * 2 + 1] / 32768.0f;
                    float r1 = mVsBuffer[idx1 * 2 + 1] / 32768.0f;
                    rawL = l0 + (l1 - l0) * frac;
                    rawR = r0 + (r1 - r0) * frac;
                }

                // Alimenta o detector multi-banda continuamente do começo ao fim do VS
                feedBeatDetectorSample(0.5f * (rawL + rawR), sr, true);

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

        // 3. Tom de referência do afinador
        int refRem = mRefToneSamplesRemaining.load();
        if (refRem > 0) {
            float refSample = std::sin(mRefTonePhase) * 0.35f;
            mRefTonePhase += (kTwoPi * mRefToneFreq.load()) / sr;
            if (mRefTonePhase > kTwoPi) mRefTonePhase -= kTwoPi;
            mRefToneSamplesRemaining.store(refRem - 1);
            mixL += refSample;
            mixR += refSample;
        }

        // 4. Vinheta Rock de Abertura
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

        // 5. Alimenta barramento de gravação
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
    if (mEqDirty.exchange(false)) {
        updateBiquadCoefficients();
    }

    const float gain = mInputGainLinear.load();
    const bool hpfOn = mHpfEnabled.load();
    const bool gateOn = mGateEnabled.load();
    const bool compOn = mCompEnabled.load();
    const bool limiterOn = mLimiterEnabled.load();
    const bool recording = mIsRecording.load();
    const bool recIn = mRecIncludeInput.load();
    const bool recStereo = mRecStereo.load();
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

        if (gateOn && peak < 0.00316f) { // -50 dBFS
            inL *= 0.02f;
            inR *= 0.02f;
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

        // Se não há VS tocando, o detector multi-banda escuta o áudio ao vivo (ensaio/show)
        if (!vsActive) {
            feedBeatDetectorSample(mono, inSr, false);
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
