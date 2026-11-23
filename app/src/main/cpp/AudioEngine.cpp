#include "AudioEngine.h"
#include <algorithm>
#include <cstring>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

AudioEngine::AudioEngine() {
    mPitchWindow.resize(2048, 0.0f);
    mYinDiffBuffer.resize(2048, 0.0f);
    mRecRing.resize(kRecRingCapacity, 0);
    mLastOutL.resize(kMaxFramesBuffer, 0.0f);
    mLastOutR.resize(kMaxFramesBuffer, 0.0f);
    updateEqCoefficients();
}

AudioEngine::~AudioEngine() {
    stopEngine();
}

bool AudioEngine::startEngine(bool enableInput, bool enableOutput) {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    mInputEnabled.store(enableInput);
    mOutputEnabled.store(enableOutput);

    bool outOk = openOutputStream();
    if (enableInput) {
        openInputStream();
    } else {
        closeInputStream();
    }
    return outOk;
}

void AudioEngine::stopEngine() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    closeInputStream();
    auto out = std::atomic_load(&mOutStream);
    if (out) {
        out->stop();
        out->close();
        std::atomic_store(&mOutStream, std::shared_ptr<oboe::AudioStream>(nullptr));
    }
}

void AudioEngine::restartOnDeviceChange() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    auto out = std::atomic_load(&mOutStream);
    if (out) {
        out->stop();
        out->close();
        std::atomic_store(&mOutStream, std::shared_ptr<oboe::AudioStream>(nullptr));
    }
    openOutputStream();

    if (mInputEnabled.load()) {
        closeInputStream();
        openInputStream();
    }
}

bool AudioEngine::isOutputStreamActive() const {
    auto out = std::atomic_load(&mOutStream);
    return out && out->getState() == oboe::StreamState::Started;
}

bool AudioEngine::isInputStreamActive() const {
    auto in = std::atomic_load(&mInStream);
    return in && in->getState() == oboe::StreamState::Started;
}

bool AudioEngine::openOutputStream() {
    auto current = std::atomic_load(&mOutStream);
    if (current && current->getState() == oboe::StreamState::Started) {
        return true;
    }
    if (current) {
        current->close();
        std::atomic_store(&mOutStream, std::shared_ptr<oboe::AudioStream>(nullptr));
    }

    std::shared_ptr<oboe::AudioStream> newStream;

    // Tentativa 1: Baixa latência nativa sem forçar taxa fixa
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setFormat(oboe::AudioFormat::Float)
           ->setChannelCount(oboe::ChannelCount::Stereo)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    oboe::Result result = builder.openStream(newStream);

    // Tentativa 2: Fallback padrão (Bluetooth / rotas especiais One UI)
    if (result != oboe::Result::OK || !newStream) {
        oboe::AudioStreamBuilder fallbackBuilder;
        fallbackBuilder.setDirection(oboe::Direction::Output)
                       ->setPerformanceMode(oboe::PerformanceMode::None)
                       ->setSharingMode(oboe::SharingMode::Shared)
                       ->setFormat(oboe::AudioFormat::Float)
                       ->setChannelCount(oboe::ChannelCount::Stereo)
                       ->setDataCallback(this)
                       ->setErrorCallback(this);
        result = fallbackBuilder.openStream(newStream);
        if (result != oboe::Result::OK || !newStream) {
            return false;
        }
    }

    mOutputSampleRate = newStream->getSampleRate();
    if (mOutputSampleRate <= 0) mOutputSampleRate = 48000;

    result = newStream->requestStart();
    if (result != oboe::Result::OK) {
        newStream->close();
        return false;
    }

    std::atomic_store(&mOutStream, newStream);
    return true;
}

bool AudioEngine::openInputStream() {
    auto current = std::atomic_load(&mInStream);
    if (current && current->getState() == oboe::StreamState::Started) {
        return true;
    }
    closeInputStream();

    std::shared_ptr<oboe::AudioStream> newStream;

    // Tentativa 1: Baixa latência com preset VoiceRecognition (evita atenuação da Samsung)
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Input)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setInputPreset(oboe::InputPreset::VoiceRecognition)
           ->setFormat(oboe::AudioFormat::Float)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    oboe::Result result = builder.openStream(newStream);

    // Tentativa 2: Fallback padrão do sistema
    if (result != oboe::Result::OK || !newStream) {
        oboe::AudioStreamBuilder fallbackBuilder;
        fallbackBuilder.setDirection(oboe::Direction::Input)
                       ->setPerformanceMode(oboe::PerformanceMode::None)
                       ->setSharingMode(oboe::SharingMode::Shared)
                       ->setInputPreset(oboe::InputPreset::Generic)
                       ->setFormat(oboe::AudioFormat::Float)
                       ->setDataCallback(this)
                       ->setErrorCallback(this);
        result = fallbackBuilder.openStream(newStream);
        if (result != oboe::Result::OK || !newStream) {
            mInputLevelDb.store(-96.0f);
            mDetectedPitchHz.store(0.0f);
            return false;
        }
    }

    mInputSampleRate = newStream->getSampleRate();
    if (mInputSampleRate <= 0) mInputSampleRate = 48000;
    mInputChannels = std::max(1, newStream->getChannelCount());
    mEqDirty.store(true);

    result = newStream->requestStart();
    if (result != oboe::Result::OK) {
        newStream->close();
        mInputLevelDb.store(-96.0f);
        mDetectedPitchHz.store(0.0f);
        return false;
    }

    std::atomic_store(&mInStream, newStream);
    return true;
}

void AudioEngine::closeInputStream() {
    auto current = std::atomic_load(&mInStream);
    if (current) {
        current->stop();
        current->close();
        std::atomic_store(&mInStream, std::shared_ptr<oboe::AudioStream>(nullptr));
    }
    mInputLevelDb.store(-96.0f);
    mCompGrDb.store(0.0f);
    mDetectedPitchHz.store(0.0f);
}

void AudioEngine::setInputEnabled(bool enabled) {
    mInputEnabled.store(enabled);
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (enabled) {
        openInputStream();
    } else {
        closeInputStream();
    }
}

void AudioEngine::setOutputEnabled(bool enabled) {
    mOutputEnabled.store(enabled);
    if (enabled) {
        std::lock_guard<std::mutex> lock(mStreamMutex);
        if (!isOutputStreamActive()) {
            openOutputStream();
        }
    }
}

void AudioEngine::setMetronomePlaying(bool playing) {
    if (playing && !mMetronomePlaying.load()) {
        std::lock_guard<std::mutex> lock(mStreamMutex);
        if (!isOutputStreamActive()) {
            openOutputStream();
        }
        mSamplesUntilNextBeat = 0.0;
        mCurrentBeat.store(0);
    }
    mMetronomePlaying.store(playing);
}

void AudioEngine::setBpm(float bpm) {
    float clamped = std::max(30.0f, std::min(300.0f, bpm));
    mBpm.store(clamped);
}

void AudioEngine::setTimeSignature(int numerator, int denominator) {
    mTimeSigNum.store(std::max(1, std::min(16, numerator)));
    mTimeSigDen.store(std::max(1, std::min(16, denominator)));
}

void AudioEngine::setClickVolume(float volume) {
    mClickVolume.store(std::max(0.0f, std::min(1.5f, volume)));
}

void AudioEngine::setClickRouting(int mode) {
    mClickRouting.store(std::max(0, std::min(3, mode)));
}

void AudioEngine::loadVsTrack(const int16_t* pcmData, int numFrames, int channels) {
    std::lock_guard<std::mutex> lock(mVsMutex);
    mVsPlaying.store(false);
    mVsReadPos48k.store(0.0);

    if (!pcmData || numFrames <= 0 || channels <= 0) {
        mVsRaw48kL.clear();
        mVsRaw48kR.clear();
        return;
    }

    mVsRaw48kL.resize(numFrames);
    mVsRaw48kR.resize(numFrames);
    constexpr float kScale = 1.0f / 32768.0f;

    if (channels == 1) {
        for (int i = 0; i < numFrames; ++i) {
            float s = static_cast<float>(pcmData[i]) * kScale;
            mVsRaw48kL[i] = s;
            mVsRaw48kR[i] = s;
        }
    } else {
        for (int i = 0; i < numFrames; ++i) {
            mVsRaw48kL[i] = static_cast<float>(pcmData[i * channels]) * kScale;
            mVsRaw48kR[i] = static_cast<float>(pcmData[i * channels + 1]) * kScale;
        }
    }
}

void AudioEngine::unloadVsTrack() {
    std::lock_guard<std::mutex> lock(mVsMutex);
    mVsPlaying.store(false);
    mVsReadPos48k.store(0.0);
    mVsRaw48kL.clear();
    mVsRaw48kR.clear();
}

void AudioEngine::setVsPlaying(bool playing) {
    if (playing) {
        std::lock_guard<std::mutex> lock(mStreamMutex);
        if (!isOutputStreamActive()) {
            openOutputStream();
        }
    }
    std::lock_guard<std::mutex> lock(mVsMutex);
    if (mVsRaw48kL.empty()) {
        mVsPlaying.store(false);
        return;
    }
    if (playing && mVsReadPos48k.load() >= static_cast<double>(mVsRaw48kL.size() - 1)) {
        mVsReadPos48k.store(0.0);
    }
    mVsPlaying.store(playing);
}

void AudioEngine::seekVs(float positionSec) {
    std::lock_guard<std::mutex> lock(mVsMutex);
    if (mVsRaw48kL.empty()) return;
    double targetFrame48k = static_cast<double>(positionSec) * 48000.0;
    double maxFrame = static_cast<double>(mVsRaw48kL.size() - 1);
    mVsReadPos48k.store(std::max(0.0, std::min(maxFrame, targetFrame48k)));
}

void AudioEngine::setVsVolume(float volume) {
    mVsVolume.store(std::max(0.0f, std::min(1.5f, volume)));
}

void AudioEngine::setVsRouting(int mode) {
    mVsRouting.store(std::max(0, std::min(3, mode)));
}

void AudioEngine::setVsPlaybackRate(float rate) {
    mVsRate.store(std::max(0.5f, std::min(1.5f, rate)));
}

void AudioEngine::setVsLoop(bool enabled, float startSec, float endSec) {
    mVsLoopEnabled.store(enabled);
    mVsLoopStartSec.store(std::max(0.0f, startSec));
    mVsLoopEndSec.store(std::max(startSec + 0.25f, endSec));
}

float AudioEngine::getVsPositionSec() const {
    return static_cast<float>(mVsReadPos48k.load() / 48000.0);
}

float AudioEngine::getVsDurationSec() const {
    return static_cast<float>(mVsRaw48kL.size()) / 48000.0f;
}

void AudioEngine::setMasterVolume(float volume) {
    mMasterVolume.store(std::max(0.0f, std::min(1.5f, volume)));
}

void AudioEngine::setInputGainDb(float gainDb) {
    float clamped = std::max(-24.0f, std::min(24.0f, gainDb));
    mInputGainLinear.store(std::pow(10.0f, clamped / 20.0f));
}

void AudioEngine::setEqBandsDb(float lowDb, float midDb, float highDb) {
    mEqLowDb.store(std::max(-15.0f, std::min(15.0f, lowDb)));
    mEqMidDb.store(std::max(-15.0f, std::min(15.0f, midDb)));
    mEqHighDb.store(std::max(-15.0f, std::min(15.0f, highDb)));
    mEqDirty.store(true);
}

void AudioEngine::setDynamics(bool hpfEnabled, bool gateEnabled, bool compEnabled, bool limiterEnabled) {
    mHpfEnabled.store(hpfEnabled);
    mGateEnabled.store(gateEnabled);
    mCompEnabled.store(compEnabled);
    mLimiterEnabled.store(limiterEnabled);
}

void AudioEngine::playReferenceTone(float freqHz, float durationSec) {
    if (freqHz <= 20.0f || durationSec <= 0.0f) {
        mRefToneSamplesLeft.store(0);
        return;
    }
    {
        std::lock_guard<std::mutex> lock(mStreamMutex);
        if (!isOutputStreamActive()) {
            openOutputStream();
        }
    }
    mRefToneFreq.store(freqHz);
    mRefTonePhase = 0.0;
    mRefToneSamplesLeft.store(static_cast<int>(durationSec * static_cast<float>(mOutputSampleRate)));
}

void AudioEngine::startRecording(bool includeVs, bool includeClick, bool stereo) {
    mRecIncludeVs.store(includeVs);
    mRecIncludeClick.store(includeClick);
    mRecStereo.store(stereo);
    mRecWriteIndex.store(0);
    mRecReadIndex.store(0);
    mIsRecording.store(true);
}

void AudioEngine::stopRecording() {
    mIsRecording.store(false);
}

int AudioEngine::drainRecordingBuffer(int16_t* outBuffer, int maxSamples) {
    if (!outBuffer || maxSamples <= 0) return 0;
    size_t readIdx = mRecReadIndex.load(std::memory_order_relaxed);
    size_t writeIdx = mRecWriteIndex.load(std::memory_order_acquire);

    int copied = 0;
    while (readIdx != writeIdx && copied < maxSamples) {
        outBuffer[copied++] = mRecRing[readIdx];
        readIdx = (readIdx + 1) % kRecRingCapacity;
    }
    mRecReadIndex.store(readIdx, std::memory_order_release);
    return copied;
}

void AudioEngine::updateEqCoefficients() {
    double fs = static_cast<double>(std::max(8000, mInputSampleRate));

    {
        double A = std::pow(10.0, mEqLowDb.load() / 40.0);
        double w0 = 2.0 * M_PI * 100.0 / fs;
        double cosW = std::cos(w0);
        double sinW = std::sin(w0);
        double alpha = sinW / 2.0 * std::sqrt(2.0);
        double twoSqrtAAlpha = 2.0 * std::sqrt(A) * alpha;

        double b0 = A * ((A + 1.0) - (A - 1.0) * cosW + twoSqrtAAlpha);
        double b1 = 2.0 * A * ((A - 1.0) - (A + 1.0) * cosW);
        double b2 = A * ((A + 1.0) - (A - 1.0) * cosW - twoSqrtAAlpha);
        double a0 = (A + 1.0) + (A - 1.0) * cosW + twoSqrtAAlpha;
        double a1 = -2.0 * ((A - 1.0) + (A + 1.0) * cosW);
        double a2 = (A + 1.0) + (A - 1.0) * cosW - twoSqrtAAlpha;

        mLowB0 = static_cast<float>(b0 / a0);
        mLowB1 = static_cast<float>(b1 / a0);
        mLowB2 = static_cast<float>(b2 / a0);
        mLowA1 = static_cast<float>(a1 / a0);
        mLowA2 = static_cast<float>(a2 / a0);
    }

    {
        double A = std::pow(10.0, mEqMidDb.load() / 40.0);
        double w0 = 2.0 * M_PI * 1000.0 / fs;
        double cosW = std::cos(w0);
        double sinW = std::sin(w0);
        double alpha = sinW / 2.0;

        double b0 = 1.0 + alpha * A;
        double b1 = -2.0 * cosW;
        double b2 = 1.0 - alpha * A;
        double a0 = 1.0 + alpha / A;
        double a1 = -2.0 * cosW;
        double a2 = 1.0 - alpha / A;

        mMidB0 = static_cast<float>(b0 / a0);
        mMidB1 = static_cast<float>(b1 / a0);
        mMidB2 = static_cast<float>(b2 / a0);
        mMidA1 = static_cast<float>(a1 / a0);
        mMidA2 = static_cast<float>(a2 / a0);
    }

    {
        double A = std::pow(10.0, mEqHighDb.load() / 40.0);
        double w0 = 2.0 * M_PI * 8000.0 / fs;
        double cosW = std::cos(w0);
        double sinW = std::sin(w0);
        double alpha = sinW / 2.0 * std::sqrt(2.0);
        double twoSqrtAAlpha = 2.0 * std::sqrt(A) * alpha;

        double b0 = A * ((A + 1.0) + (A - 1.0) * cosW + twoSqrtAAlpha);
        double b1 = -2.0 * A * ((A - 1.0) + (A + 1.0) * cosW);
        double b2 = A * ((A + 1.0) + (A - 1.0) * cosW - twoSqrtAAlpha);
        double a0 = (A + 1.0) - (A - 1.0) * cosW + twoSqrtAAlpha;
        double a1 = 2.0 * ((A - 1.0) - (A + 1.0) * cosW);
        double a2 = (A + 1.0) - (A - 1.0) * cosW - twoSqrtAAlpha;

        mHighB0 = static_cast<float>(b0 / a0);
        mHighB1 = static_cast<float>(b1 / a0);
        mHighB2 = static_cast<float>(b2 / a0);
        mHighA1 = static_cast<float>(a1 / a0);
        mHighA2 = static_cast<float>(a2 / a0);
    }

    mEqDirty.store(false);
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames) {

    if (!audioStream || !audioData || numFrames <= 0) {
        return oboe::DataCallbackResult::Continue;
    }

    if (audioStream->getDirection() == oboe::Direction::Input) {
        const auto* inBuffer = static_cast<const float*>(audioData);
        processInputBlock(inBuffer, numFrames, mInputChannels);
        return oboe::DataCallbackResult::Continue;
    }

    auto* outBuffer = static_cast<float*>(audioData);
    const int outRate = std::max(8000, mOutputSampleRate);
    const bool outActive = mOutputEnabled.load();
    const float masterVol = outActive ? mMasterVolume.load() : 0.0f;

    const bool clickOn = mMetronomePlaying.load();
    const float bpm = mBpm.load();
    const int timeSigNum = mTimeSigNum.load();
    const int timeSigDen = mTimeSigDen.load();
    const float clickVol = mClickVolume.load();
    const int clickRoute = mClickRouting.load();

    const bool vsOn = mVsPlaying.load();
    const float vsVol = mVsVolume.load();
    const int vsRoute = mVsRouting.load();
    const float vsRate = mVsRate.load();
    const bool loopOn = mVsLoopEnabled.load();
    const double loopStart48k = static_cast<double>(mVsLoopStartSec.load()) * 48000.0;
    const double loopEnd48k = static_cast<double>(mVsLoopEndSec.load()) * 48000.0;
    const double vsStep48k = (48000.0 / static_cast<double>(outRate)) * static_cast<double>(vsRate);

    const double beatScale = 4.0 / static_cast<double>(std::max(1, timeSigDen));
    const double samplesPerBeat = (60.0 / static_cast<double>(bpm)) * static_cast<double>(outRate) * beatScale;

    std::unique_lock<std::mutex> vsLock(mVsMutex, std::try_to_lock);
    const bool hasVsData = vsLock.owns_lock() && !mVsRaw48kL.empty();
    const size_t vsTotalFrames = hasVsData ? mVsRaw48kL.size() : 0;
    double readPos48k = mVsReadPos48k.load();

    for (int i = 0; i < numFrames; ++i) {
        float clickSample = 0.0f;
        if (clickOn) {
            if (mSamplesUntilNextBeat <= 0.0) {
                int beat = mCurrentBeat.load();
                int nextBeat = (beat % timeSigNum) + 1;
                mCurrentBeat.store(nextBeat);
                mIsAccentBeat = (nextBeat == 1);
                mClickEnvSamples = static_cast<int>(0.035 * outRate);
                mClickPhase = 0.0;
                mSamplesUntilNextBeat += samplesPerBeat;
            }
            mSamplesUntilNextBeat -= 1.0;

            if (mClickEnvSamples > 0) {
                double freq = mIsAccentBeat ? 1560.0 : 1040.0;
                float env = static_cast<float>(mClickEnvSamples) / static_cast<float>(0.035 * outRate);
                clickSample = std::sin(mClickPhase) * env * env * clickVol;
                mClickPhase += 2.0 * M_PI * freq / static_cast<double>(outRate);
                mClickEnvSamples--;
            }
        }

        float vsL = 0.0f;
        float vsR = 0.0f;
        if (vsOn && hasVsData && vsTotalFrames > 1) {
            size_t idx0 = static_cast<size_t>(readPos48k);
            if (idx0 >= vsTotalFrames - 1) {
                if (loopOn && loopEnd48k > loopStart48k) {
                    readPos48k = std::min(loopStart48k, static_cast<double>(vsTotalFrames - 2));
                    idx0 = static_cast<size_t>(readPos48k);
                } else {
                    mVsPlaying.store(false);
                    readPos48k = 0.0;
                    idx0 = 0;
                }
            }

            if (mVsPlaying.load()) {
                size_t idx1 = std::min(idx0 + 1, vsTotalFrames - 1);
                float frac = static_cast<float>(readPos48k - static_cast<double>(idx0));
                vsL = (mVsRaw48kL[idx0] + (mVsRaw48kL[idx1] - mVsRaw48kL[idx0]) * frac) * vsVol;
                vsR = (mVsRaw48kR[idx0] + (mVsRaw48kR[idx1] - mVsRaw48kR[idx0]) * frac) * vsVol;

                readPos48k += vsStep48k;
                if (loopOn && loopEnd48k > loopStart48k && readPos48k >= loopEnd48k) {
                    readPos48k = std::min(loopStart48k, static_cast<double>(vsTotalFrames - 2));
                }
            }
        }

        float routedClickL = (clickRoute == 0 || clickRoute == 1) ? clickSample : 0.0f;
        float routedClickR = (clickRoute == 0 || clickRoute == 2) ? clickSample : 0.0f;

        float vsMono = 0.5f * (vsL + vsR);
        float routedVsL = (vsRoute == 0) ? vsL : ((vsRoute == 1) ? vsMono : 0.0f);
        float routedVsR = (vsRoute == 0) ? vsR : ((vsRoute == 2) ? vsMono : 0.0f);

        float refSample = 0.0f;
        int refLeft = mRefToneSamplesLeft.load();
        if (refLeft > 0) {
            float freq = mRefToneFreq.load();
            refSample = static_cast<float>(std::sin(mRefTonePhase)) * 0.35f;
            mRefTonePhase += 2.0 * M_PI * static_cast<double>(freq) / static_cast<double>(outRate);
            mRefToneSamplesLeft.store(refLeft - 1);
        }

        float mixL = (routedClickL + routedVsL + refSample) * masterVol;
        float mixR = (routedClickR + routedVsR + refSample) * masterVol;

        if (i < kMaxFramesBuffer) {
            float recMixL = (mRecIncludeClick.load() ? routedClickL : 0.0f) + (mRecIncludeVs.load() ? routedVsL : 0.0f);
            float recMixR = (mRecIncludeClick.load() ? routedClickR : 0.0f) + (mRecIncludeVs.load() ? routedVsR : 0.0f);
            mLastOutL[i] = recMixL;
            mLastOutR[i] = recMixR;
        }

        outBuffer[i * 2] = std::max(-0.98f, std::min(0.98f, mixL));
        outBuffer[i * 2 + 1] = std::max(-0.98f, std::min(0.98f, mixR));
    }

    if (hasVsData) {
        mVsReadPos48k.store(readPos48k);
    }

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::processInputBlock(const float* inData, int numFrames, int channels) {
    if (mEqDirty.load()) {
        updateEqCoefficients();
    }

    const int inRate = std::max(8000, mInputSampleRate);
    const float gain = mInputGainLinear.load();
    const bool hpfOn = mHpfEnabled.load();
    const bool gateOn = mGateEnabled.load();
    const bool compOn = mCompEnabled.load();
    const bool limiterOn = mLimiterEnabled.load();
    const bool recOn = mIsRecording.load();
    const bool recStereo = mRecStereo.load();

    const float dt = 1.0f / static_cast<float>(inRate);
    const float rc = 1.0f / (2.0f * static_cast<float>(M_PI) * 60.0f);
    const float hpfAlpha = rc / (rc + dt);

    float peakAbs = 0.0f;
    float maxGrDb = 0.0f;

    size_t writeIdx = mRecWriteIndex.load(std::memory_order_relaxed);
    const size_t readIdx = mRecReadIndex.load(std::memory_order_acquire);

    for (int i = 0; i < numFrames; ++i) {
        float rawL = inData[i * channels] * gain;
        float rawR = (channels > 1) ? (inData[i * channels + 1] * gain) : rawL;
        float mono = 0.5f * (rawL + rawR);

        if (hpfOn) {
            float hp = hpfAlpha * (mHpfPrevOut + mono - mHpfPrevIn);
            mHpfPrevIn = mono;
            mHpfPrevOut = hp;
            mono = hp;
        }

        float lowOut = mLowB0 * mono + mLowZ1;
        mLowZ1 = mLowB1 * mono - mLowA1 * lowOut + mLowZ2;
        mLowZ2 = mLowB2 * mono - mLowA2 * lowOut;

        float midOut = mMidB0 * lowOut + mMidZ1;
        mMidZ1 = mMidB1 * lowOut - mMidA1 * midOut + mMidZ2;
        mMidZ2 = mMidB2 * lowOut - mMidA2 * midOut;

        float eqOut = mHighB0 * midOut + mHighZ1;
        mHighZ1 = mHighB1 * midOut - mHighA1 * eqOut + mHighZ2;
        mHighZ2 = mHighB2 * midOut - mHighA2 * eqOut;

        float processed = eqOut;

        if (gateOn && std::fabs(processed) < 0.00316f) {
            processed *= 0.05f;
        }

        float absVal = std::fabs(processed);
        mCompEnv = 0.995f * mCompEnv + 0.005f * absVal;
        if (compOn && mCompEnv > 0.125f) {
            float over = mCompEnv / 0.125f;
            float gainReduce = std::pow(over, -0.66f);
            processed *= gainReduce;
            float grDb = 20.0f * std::log10(std::max(0.01f, gainReduce));
            if (grDb < maxGrDb) maxGrDb = grDb;
        }

        if (limiterOn) {
            if (processed > 0.84f) processed = 0.84f + 0.14f * std::tanh((processed - 0.84f) / 0.14f);
            else if (processed < -0.84f) processed = -0.84f + 0.14f * std::tanh((processed + 0.84f) / 0.14f);
        }

        peakAbs = std::max(peakAbs, std::fabs(processed));

        mPitchWindow[mPitchWriteIdx] = processed;
        mPitchWriteIdx = (mPitchWriteIdx + 1) % static_cast<int>(mPitchWindow.size());

        if (recOn) {
            float outL = (i < kMaxFramesBuffer) ? mLastOutL[i] : 0.0f;
            float outR = (i < kMaxFramesBuffer) ? mLastOutR[i] : 0.0f;

            if (recStereo) {
                float sumL = std::tanh(processed + outL);
                float sumR = std::tanh(processed + outR);
                size_t next1 = (writeIdx + 1) % kRecRingCapacity;
                size_t next2 = (next1 + 1) % kRecRingCapacity;
                if (next1 != readIdx && next2 != readIdx) {
                    mRecRing[writeIdx] = static_cast<int16_t>(sumL * 32767.0f);
                    mRecRing[next1] = static_cast<int16_t>(sumR * 32767.0f);
                    writeIdx = next2;
                }
            } else {
                float sumMono = std::tanh(processed + 0.5f * (outL + outR));
                size_t next1 = (writeIdx + 1) % kRecRingCapacity;
                if (next1 != readIdx) {
                    mRecRing[writeIdx] = static_cast<int16_t>(sumMono * 32767.0f);
                    writeIdx = next1;
                }
            }
        }
    }

    if (recOn) {
        mRecWriteIndex.store(writeIdx, std::memory_order_release);
    }

    float db = (peakAbs > 1e-5f) ? (20.0f * std::log10(peakAbs)) : -96.0f;
    mInputLevelDb.store(std::max(-96.0f, std::min(0.0f, db)));
    mCompGrDb.store(maxGrDb);

    if (peakAbs > 0.004f) {
        float pitch = detectPitchYin(mPitchWindow.data(), static_cast<int>(mPitchWindow.size()), inRate);
        if (pitch >= 35.0f && pitch <= 1200.0f) {
            mDetectedPitchHz.store(pitch);
        }
    } else {
        mDetectedPitchHz.store(0.0f);
    }
}

float AudioEngine::detectPitchYin(const float* buffer, int size, int sampleRate) {
    int halfSize = size / 2;
    int minTau = std::max(2, sampleRate / 1200);
    int maxTau = std::min(halfSize - 1, sampleRate / 35);
    if (maxTau <= minTau || maxTau >= static_cast<int>(mYinDiffBuffer.size())) return 0.0f;

    for (int tau = 1; tau <= maxTau; ++tau) {
        float sum = 0.0f;
        for (int j = 0; j < halfSize; ++j) {
            float d = buffer[j] - buffer[j + tau];
            sum += d * d;
        }
        mYinDiffBuffer[tau] = sum;
    }

    float runningSum = 0.0f;
    mYinDiffBuffer[0] = 1.0f;
    for (int tau = 1; tau <= maxTau; ++tau) {
        runningSum += mYinDiffBuffer[tau];
        mYinDiffBuffer[tau] = (runningSum > 0.0f)
                ? (mYinDiffBuffer[tau] * static_cast<float>(tau) / runningSum)
                : 1.0f;
    }

    int bestTau = -1;
    for (int tau = minTau; tau < maxTau; ++tau) {
        if (mYinDiffBuffer[tau] < 0.15f && mYinDiffBuffer[tau] < mYinDiffBuffer[tau + 1]) {
            bestTau = tau;
            break;
        }
    }

    if (bestTau <= 0) return 0.0f;

    float s0 = mYinDiffBuffer[bestTau - 1];
    float s1 = mYinDiffBuffer[bestTau];
    float s2 = mYinDiffBuffer[bestTau + 1];
    float denom = 2.0f * (2.0f * s1 - s2 - s0);
    float betterTau = static_cast<float>(bestTau);
    if (std::fabs(denom) > 1e-6f) {
        betterTau += (s2 - s0) / denom;
    }

    return static_cast<float>(sampleRate) / betterTau;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) {
    if (error == oboe::Result::ErrorDisconnected) {
        restartOnDeviceChange();
    }
}
