#include "AudioEngine.h"
#include <algorithm>
#include <cstring>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

AudioEngine::AudioEngine() {
    mPitchWindow.resize(2048, 0.0f);
    mRecRing.resize(kRecRingCapacity, 0);
    mLastOutL.resize(2048, 0.0f);
    mLastOutR.resize(2048, 0.0f);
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
    if (mOutStream) {
        mOutStream->stop();
        mOutStream->close();
        mOutStream.reset();
    }
}

void AudioEngine::restartOnDeviceChange() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (mOutStream) {
        mOutStream->stop();
        mOutStream->close();
        mOutStream.reset();
    }
    openOutputStream();

    if (mInputEnabled.load()) {
        closeInputStream();
        openInputStream();
    }
}

bool AudioEngine::openOutputStream() {
    if (mOutStream && mOutStream->getState() == oboe::StreamState::Started) {
        return true;
    }
    if (mOutStream) {
        mOutStream->close();
        mOutStream.reset();
    }

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setFormat(oboe::AudioFormat::Float)
           ->setChannelCount(oboe::ChannelCount::Stereo)
           ->setSampleRate(48000)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    oboe::Result result = builder.openStream(mOutStream);
    if (result != oboe::Result::OK || !mOutStream) {
        return false;
    }

    mSampleRate = mOutStream->getSampleRate();
    if (mSampleRate <= 0) mSampleRate = 48000;
    mEqDirty.store(true);

    result = mOutStream->requestStart();
    return result == oboe::Result::OK;
}

bool AudioEngine::openInputStream() {
    if (mInStream && mInStream->getState() == oboe::StreamState::Started) {
        return true;
    }
    closeInputStream();

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Input)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setInputPreset(oboe::InputPreset::Unprocessed)
           ->setFormat(oboe::AudioFormat::Float)
           ->setSampleRate(mSampleRate)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    oboe::Result result = builder.openStream(mInStream);
    if (result != oboe::Result::OK || !mInStream) {
        mInputLevelDb.store(-96.0f);
        mDetectedPitchHz.store(0.0f);
        return false;
    }

    mInputChannels = std::max(1, mInStream->getChannelCount());
    result = mInStream->requestStart();
    if (result != oboe::Result::OK) {
        closeInputStream();
        return false;
    }
    return true;
}

void AudioEngine::closeInputStream() {
    if (mInStream) {
        mInStream->stop();
        mInStream->close();
        mInStream.reset();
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
        if (!mOutStream || mOutStream->getState() != oboe::StreamState::Started) {
            openOutputStream();
        }
    }
}

void AudioEngine::setMetronomePlaying(bool playing) {
    if (playing && !mMetronomePlaying.load()) {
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
    mVsReadPos.store(0.0);

    if (!pcmData || numFrames <= 0 || channels <= 0) {
        mVsBufferL.clear();
        mVsBufferR.clear();
        return;
    }

    mVsBufferL.resize(numFrames);
    mVsBufferR.resize(numFrames);
    constexpr float kScale = 1.0f / 32768.0f;

    if (channels == 1) {
        for (int i = 0; i < numFrames; ++i) {
            float s = static_cast<float>(pcmData[i]) * kScale;
            mVsBufferL[i] = s;
            mVsBufferR[i] = s;
        }
    } else {
        for (int i = 0; i < numFrames; ++i) {
            mVsBufferL[i] = static_cast<float>(pcmData[i * channels]) * kScale;
            mVsBufferR[i] = static_cast<float>(pcmData[i * channels + 1]) * kScale;
        }
    }
}

void AudioEngine::unloadVsTrack() {
    std::lock_guard<std::mutex> lock(mVsMutex);
    mVsPlaying.store(false);
    mVsReadPos.store(0.0);
    mVsBufferL.clear();
    mVsBufferR.clear();
}

void AudioEngine::setVsPlaying(bool playing) {
    std::lock_guard<std::mutex> lock(mVsMutex);
    if (mVsBufferL.empty()) {
        mVsPlaying.store(false);
        return;
    }
    if (playing && mVsReadPos.load() >= static_cast<double>(mVsBufferL.size() - 1)) {
        mVsReadPos.store(0.0);
    }
    mVsPlaying.store(playing);
}

void AudioEngine::seekVs(float positionSec) {
    std::lock_guard<std::mutex> lock(mVsMutex);
    if (mVsBufferL.empty()) return;
    double targetFrame = static_cast<double>(positionSec) * static_cast<double>(mSampleRate);
    double maxFrame = static_cast<double>(mVsBufferL.size() - 1);
    mVsReadPos.store(std::max(0.0, std::min(maxFrame, targetFrame)));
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
    if (mSampleRate <= 0) return 0.0f;
    return static_cast<float>(mVsReadPos.load() / static_cast<double>(mSampleRate));
}

float AudioEngine::getVsDurationSec() const {
    if (mSampleRate <= 0) return 0.0f;
    return static_cast<float>(mVsBufferL.size()) / static_cast<float>(mSampleRate);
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
    mRefToneFreq.store(freqHz);
    mRefTonePhase = 0.0;
    mRefToneSamplesLeft.store(static_cast<int>(durationSec * static_cast<float>(mSampleRate)));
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
    double fs = static_cast<double>(std::max(8000, mSampleRate));

    // Low Shelf 100 Hz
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

    // Peaking Mid 1000 Hz (Q = 1.0)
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

    // High Shelf 8000 Hz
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

    // 1. Fluxo de ENTRADA (nunca enviado para a saída ao vivo)
    if (audioStream->getDirection() == oboe::Direction::Input) {
        const auto* inBuffer = static_cast<const float*>(audioData);
        processInputBlock(inBuffer, numFrames, mInputChannels);
        return oboe::DataCallbackResult::Continue;
    }

    // 2. Fluxo de SAÍDA (exclusivamente Click + VS + Diapasão)
    auto* outBuffer = static_cast<float*>(audioData);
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
    const double loopStartFrame = static_cast<double>(mVsLoopStartSec.load()) * mSampleRate;
    const double loopEndFrame = static_cast<double>(mVsLoopEndSec.load()) * mSampleRate;

    // Intervalo entre batidas ajustado pelo denominador do compasso
    const double beatScale = 4.0 / static_cast<double>(std::max(1, timeSigDen));
    const double samplesPerBeat = (60.0 / static_cast<double>(bpm)) * static_cast<double>(mSampleRate) * beatScale;

    if (static_cast<int>(mLastOutL.size()) < numFrames) {
        mLastOutL.resize(numFrames, 0.0f);
        mLastOutR.resize(numFrames, 0.0f);
    }

    std::unique_lock<std::mutex> vsLock(mVsMutex, std::try_to_lock);
    const bool hasVsData = vsLock.owns_lock() && !mVsBufferL.empty();
    const size_t vsTotalFrames = hasVsData ? mVsBufferL.size() : 0;
    double readPos = mVsReadPos.load();

    for (int i = 0; i < numFrames; ++i) {
        float clickSample = 0.0f;
        if (clickOn) {
            if (mSamplesUntilNextBeat <= 0.0) {
                int beat = mCurrentBeat.load();
                int nextBeat = (beat % timeSigNum) + 1;
                mCurrentBeat.store(nextBeat);
                mIsAccentBeat = (nextBeat == 1);
                mClickEnvSamples = static_cast<int>(0.035 * mSampleRate); // 35 ms click seco
                mClickPhase = 0.0;
                mSamplesUntilNextBeat += samplesPerBeat;
            }
            mSamplesUntilNextBeat -= 1.0;

            if (mClickEnvSamples > 0) {
                double freq = mIsAccentBeat ? 1560.0 : 1040.0;
                float env = static_cast<float>(mClickEnvSamples) / static_cast<float>(0.035 * mSampleRate);
                clickSample = std::sin(mClickPhase) * env * env * clickVol;
                mClickPhase += 2.0 * M_PI * freq / static_cast<double>(mSampleRate);
                mClickEnvSamples--;
            }
        }

        float vsL = 0.0f;
        float vsR = 0.0f;
        if (vsOn && hasVsData && vsTotalFrames > 1) {
            size_t idx0 = static_cast<size_t>(readPos);
            if (idx0 >= vsTotalFrames - 1) {
                if (loopOn && loopEndFrame > loopStartFrame) {
                    readPos = std::min(loopStartFrame, static_cast<double>(vsTotalFrames - 2));
                    idx0 = static_cast<size_t>(readPos);
                } else {
                    mVsPlaying.store(false);
                    readPos = 0.0;
                    idx0 = 0;
                }
            }

            if (mVsPlaying.load()) {
                size_t idx1 = std::min(idx0 + 1, vsTotalFrames - 1);
                float frac = static_cast<float>(readPos - static_cast<double>(idx0));
                vsL = (mVsBufferL[idx0] + (mVsBufferL[idx1] - mVsBufferL[idx0]) * frac) * vsVol;
                vsR = (mVsBufferR[idx0] + (mVsBufferR[idx1] - mVsBufferR[idx0]) * frac) * vsVol;

                readPos += static_cast<double>(vsRate);
                if (loopOn && loopEndFrame > loopStartFrame && readPos >= loopEndFrame) {
                    readPos = std::min(loopStartFrame, static_cast<double>(vsTotalFrames - 2));
                }
            }
        }

        // Roteamento estéreo Cabo Y: 0=L+R, 1=L, 2=R, 3=Mudo
        float routedClickL = (clickRoute == 0 || clickRoute == 1) ? clickSample : 0.0f;
        float routedClickR = (clickRoute == 0 || clickRoute == 2) ? clickSample : 0.0f;

        float vsMono = 0.5f * (vsL + vsR);
        float routedVsL = (vsRoute == 0) ? vsL : ((vsRoute == 1) ? vsMono : 0.0f);
        float routedVsR = (vsRoute == 0) ? vsR : ((vsRoute == 2) ? vsMono : 0.0f);

        // Tom de referência do afinador (sai em L+R quando acionado)
        float refSample = 0.0f;
        int refLeft = mRefToneSamplesLeft.load();
        if (refLeft > 0) {
            float freq = mRefToneFreq.load();
            refSample = static_cast<float>(std::sin(mRefTonePhase)) * 0.35f;
            mRefTonePhase += 2.0 * M_PI * static_cast<double>(freq) / static_cast<double>(mSampleRate);
            mRefToneSamplesLeft.store(refLeft - 1);
        }

        float mixL = (routedClickL + routedVsL + refSample) * masterVol;
        float mixR = (routedClickR + routedVsR + refSample) * masterVol;

        // Salva cópia interna caso o gravador esteja capturando VS/Click
        float recMixL = (mRecIncludeClick.load() ? routedClickL : 0.0f) + (mRecIncludeVs.load() ? routedVsL : 0.0f);
        float recMixR = (mRecIncludeClick.load() ? routedClickR : 0.0f) + (mRecIncludeVs.load() ? routedVsR : 0.0f);
        mLastOutL[i] = recMixL;
        mLastOutR[i] = recMixR;

        // Proteção final contra clip na saída física
        outBuffer[i * 2] = std::max(-0.98f, std::min(0.98f, mixL));
        outBuffer[i * 2 + 1] = std::max(-0.98f, std::min(0.98f, mixR));
    }

    if (hasVsData) {
        mVsReadPos.store(readPos);
    }

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::processInputBlock(const float* inData, int numFrames, int channels) {
    if (mEqDirty.load()) {
        updateEqCoefficients();
    }

    const float gain = mInputGainLinear.load();
    const bool hpfOn = mHpfEnabled.load();
    const bool gateOn = mGateEnabled.load();
    const bool compOn = mCompEnabled.load();
    const bool limiterOn = mLimiterEnabled.load();
    const bool recOn = mIsRecording.load();
    const bool recStereo = mRecStereo.load();

    // Coeficiente HPF ~60 Hz
    const float dt = 1.0f / static_cast<float>(std::max(8000, mSampleRate));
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

        // 1. HPF 60 Hz
        if (hpfOn) {
            float hp = hpfAlpha * (mHpfPrevOut + mono - mHpfPrevIn);
            mHpfPrevIn = mono;
            mHpfPrevOut = hp;
            mono = hp;
        }

        // 2. EQ 3 Bandas (Direct Form II Transposed)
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

        // 3. Noise Gate (-50 dB = ~0.00316)
        if (gateOn && std::fabs(processed) < 0.00316f) {
            processed *= 0.05f;
        }

        // 4. Compressor 3.0:1 (Threshold -18 dB = ~0.125)
        float absVal = std::fabs(processed);
        mCompEnv = 0.995f * mCompEnv + 0.005f * absVal;
        if (compOn && mCompEnv > 0.125f) {
            float over = mCompEnv / 0.125f;
            float gainReduce = std::pow(over, -0.66f); // 3:1
            processed *= gainReduce;
            float grDb = 20.0f * std::log10(std::max(0.01f, gainReduce));
            if (grDb < maxGrDb) maxGrDb = grDb;
        }

        // 5. Limiter de Proteção (-1.5 dB = ~0.84)
        if (limiterOn) {
            if (processed > 0.84f) processed = 0.84f + 0.14f * std::tanh((processed - 0.84f) / 0.14f);
            else if (processed < -0.84f) processed = -0.84f + 0.14f * std::tanh((processed + 0.84f) / 0.14f);
        }

        peakAbs = std::max(peakAbs, std::fabs(processed));

        // Alimenta janela circular do Afinador
        mPitchWindow[mPitchWriteIdx] = processed;
        mPitchWriteIdx = (mPitchWriteIdx + 1) % static_cast<int>(mPitchWindow.size());

        // Gravação no Ring Buffer (Entrada + VS/Click opcionais com Soft Limiter)
        if (recOn) {
            float outL = (i < static_cast<int>(mLastOutL.size())) ? mLastOutL[i] : 0.0f;
            float outR = (i < static_cast<int>(mLastOutR.size())) ? mLastOutR[i] : 0.0f;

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

    // Atualiza detecção de pitch quando há sinal mínimo (-48 dB)
    if (peakAbs > 0.004f) {
        float pitch = detectPitchYin(mPitchWindow.data(), static_cast<int>(mPitchWindow.size()), mSampleRate);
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
    if (maxTau <= minTau) return 0.0f;

    std::vector<float> diff(maxTau + 1, 0.0f);
    for (int tau = 1; tau <= maxTau; ++tau) {
        float sum = 0.0f;
        for (int j = 0; j < halfSize; ++j) {
            float d = buffer[j] - buffer[j + tau];
            sum += d * d;
        }
        diff[tau] = sum;
    }

    // Cumulative mean normalized difference
    float runningSum = 0.0f;
    diff[0] = 1.0f;
    for (int tau = 1; tau <= maxTau; ++tau) {
        runningSum += diff[tau];
        diff[tau] = (runningSum > 0.0f) ? (diff[tau] * static_cast<float>(tau) / runningSum) : 1.0f;
    }

    int bestTau = -1;
    for (int tau = minTau; tau < maxTau; ++tau) {
        if (diff[tau] < 0.15f && diff[tau] < diff[tau + 1]) {
            bestTau = tau;
            break;
        }
    }

    if (bestTau <= 0) return 0.0f;

    // Interpolação parabólica para precisão de centésimos de semitom
    float s0 = diff[bestTau - 1];
    float s1 = diff[bestTau];
    float s2 = diff[bestTau + 1];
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
