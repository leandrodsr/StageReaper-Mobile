#include "AudioEngine.h"
#include <algorithm>
#include <cmath>
#include <cstring>

namespace {
    constexpr float kPi = 3.14159265358979323846f;
    constexpr float kTwoPi = 6.28318530717958647692f;
    constexpr size_t kPitchBufferSize = 2048;
    constexpr size_t kOutTapMaxFrames = 32768; // kOutTapRingSize (65536) / 2 canais

    inline float clampf(float v, float lo, float hi) {
        return std::max(lo, std::min(hi, v));
    }

    inline int16_t floatToInt16(float sample) {
        float clamped = clampf(sample, -1.0f, 1.0f);
        return static_cast<int16_t>(clamped * 32767.0f);
    }
}

AudioEngine::AudioEngine()
    : mPitchWindow(kPitchBufferSize, 0.0f),
      mRecordRing(kRecordRingSize, 0),
      mOutTapRing(kOutTapRingSize, 0.0f) {}

AudioEngine::~AudioEngine() {
    stopEngine();
}

bool AudioEngine::startEngine(bool enableInput, bool enableOutput) {
    std::lock_guard<std::mutex> lock(mStreamLock);
    mOutputEnabled.store(enableOutput);
    const int inDevId = mPreferredInputDeviceId.load();
    const bool allowInput = enableInput && (inDevId > 0);
    mInputEnabled.store(allowInput);

    bool outOk = openOutputStream();
    bool inOk = true;
    if (allowInput) {
        inOk = openInputStream();
    } else {
        closeInputStream();
    }
    return outOk && inOk;
}

void AudioEngine::stopEngine() {
    std::lock_guard<std::mutex> lock(mStreamLock);
    mIsRecording.store(false);
    closeInputStream();
    closeOutputStream();
}

void AudioEngine::setPreferredDevices(int inputDeviceId, int outputDeviceId) {
    mPreferredInputDeviceId.store(inputDeviceId);
    mPreferredOutputDeviceId.store(outputDeviceId);
    if (inputDeviceId <= 0) {
        std::lock_guard<std::mutex> lock(mStreamLock);
        mInputEnabled.store(false);
        closeInputStream();
    }
}

void AudioEngine::restartOnDeviceChange() {
    std::lock_guard<std::mutex> lock(mStreamLock);
    closeInputStream();
    closeOutputStream();
    openOutputStream();

    const int inDevId = mPreferredInputDeviceId.load();
    if (mInputEnabled.load() && inDevId > 0) {
        if (!openInputStream()) {
            mInputEnabled.store(false);
        }
    } else {
        mInputEnabled.store(false);
    }
}

bool AudioEngine::openOutputStream() {
    closeOutputStream();

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setPerformanceMode(oboe::PerformanceMode::None)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setFormat(oboe::AudioFormat::Float)
           ->setChannelCount(oboe::ChannelCount::Stereo)
           ->setSampleRate(48000)
           ->setUsage(oboe::Usage::Media)
           ->setContentType(oboe::ContentType::Music)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    const int outDevId = mPreferredOutputDeviceId.load();
    if (outDevId > 0) {
        builder.setDeviceId(outDevId);
    }

    oboe::Result result = builder.openStream(mOutputStream);
    if (result != oboe::Result::OK || !mOutputStream) {
        if (outDevId > 0) {
            oboe::AudioStreamBuilder fallbackBuilder;
            fallbackBuilder.setDirection(oboe::Direction::Output)
                           ->setPerformanceMode(oboe::PerformanceMode::None)
                           ->setSharingMode(oboe::SharingMode::Shared)
                           ->setFormat(oboe::AudioFormat::Float)
                           ->setChannelCount(oboe::ChannelCount::Stereo)
                           ->setSampleRate(48000)
                           ->setUsage(oboe::Usage::Media)
                           ->setContentType(oboe::ContentType::Music)
                           ->setDataCallback(this)
                           ->setErrorCallback(this);
            result = fallbackBuilder.openStream(mOutputStream);
        }
        if (result != oboe::Result::OK || !mOutputStream) {
            return false;
        }
    }

    mOutputSampleRate.store(mOutputStream->getSampleRate());
    result = mOutputStream->requestStart();
    return result == oboe::Result::OK;
}

bool AudioEngine::openInputStream() {
    closeInputStream();

    // Regra rígida: nunca abre entrada sem um ID de dispositivo explícito (USB ou Mic S25 autorizado manualmente)
    const int inDevId = mPreferredInputDeviceId.load();
    if (inDevId <= 0) {
        return false;
    }

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Input)
           ->setDeviceId(inDevId)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setFormat(oboe::AudioFormat::I16)
           ->setSampleRate(48000)
           ->setInputPreset(oboe::InputPreset::Unprocessed)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    oboe::Result result = builder.openStream(mInputStream);
    if (result != oboe::Result::OK || !mInputStream) {
        oboe::AudioStreamBuilder fallbackBuilder;
        fallbackBuilder.setDirection(oboe::Direction::Input)
                       ->setDeviceId(inDevId)
                       ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                       ->setSharingMode(oboe::SharingMode::Shared)
                       ->setFormat(oboe::AudioFormat::I16)
                       ->setSampleRate(48000)
                       ->setInputPreset(oboe::InputPreset::Generic)
                       ->setDataCallback(this)
                       ->setErrorCallback(this);
        result = fallbackBuilder.openStream(mInputStream);
        if (result != oboe::Result::OK || !mInputStream) {
            return false;
        }
    }

    // Garante que o Android não desviou para outro dispositivo diferente do solicitado
    if (mInputStream->getDeviceId() != inDevId) {
        closeInputStream();
        return false;
    }

    mDcPrevIn[0] = mDcPrevIn[1] = 0.0f;
    mDcPrevOut[0] = mDcPrevOut[1] = 0.0f;
    for (int ch = 0; ch < 2; ++ch) {
        mHpfFilter[ch].reset();
        mLowShelf[ch].reset();
        mMidPeak[ch].reset();
        mHighShelf[ch].reset();
    }

    mInputSampleRate.store(mInputStream->getSampleRate());
    mInputChannelCount.store(std::max(1, static_cast<int>(mInputStream->getChannelCount())));
    mEqDirty.store(true);

    result = mInputStream->requestStart();
    if (result != oboe::Result::OK) {
        closeInputStream();
        return false;
    }
    return true;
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
    const int inDevId = mPreferredInputDeviceId.load();
    if (enabled && inDevId > 0) {
        mInputEnabled.store(true);
        if (!mInputStream || mInputStream->getState() != oboe::StreamState::Started) {
            if (!openInputStream()) {
                mInputEnabled.store(false);
            }
        }
    } else {
        mInputEnabled.store(false);
        closeInputStream();
    }
}

void AudioEngine::setOutputEnabled(bool enabled) {
    mOutputEnabled.store(enabled);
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
        if (mVsPlaying.load() && mVsTotalFrames > 0) {
            alignClickToVsPosition(mVsPlayheadFrame.load());
        } else {
            mClickSampleCounter = 0.0;
            mCurrentBeat.store(0);
        }
    } else if (!playing) {
        mCurrentBeat.store(0);
        mClickBeepRemaining = 0;
    }
}

void AudioEngine::setBpm(float bpm) {
    mBpm.store(clampf(bpm, 30.0f, 300.0f));
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
        alignClickToVsPosition(mVsPlayheadFrame.load());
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
}

void AudioEngine::setVsPlaying(bool playing) {
    bool wasPlaying = mVsPlaying.exchange(playing);
    if (playing && !wasPlaying && mMetronomePlaying.load()) {
        alignClickToVsPosition(mVsPlayheadFrame.load());
    }
}

void AudioEngine::seekVs(float positionSec) {
    double targetFrame = std::max(0.0, static_cast<double>(positionSec) * 48000.0);
    mVsPlayheadFrame.store(targetFrame);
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

void AudioEngine::startRecording(bool includeInput, bool includeVs, bool includeClick, bool stereo) {
    mRecWriteIdx.store(0);
    mRecReadIdx.store(0);
    mOutTapWriteIdx.store(0);
    mOutTapReadIdx.store(0);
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

void AudioEngine::pushOutTapStereo(float l, float r) {
    size_t writeIdx = mOutTapWriteIdx.load(std::memory_order_relaxed);
    size_t readIdx = mOutTapReadIdx.load(std::memory_order_acquire);
    // Evita acúmulo acima de 2048 frames (~42 ms) caso a thread de entrada atrase
    if ((writeIdx - readIdx) >= 2048) {
        return;
    }
    size_t slot = (writeIdx % kOutTapMaxFrames) * 2;
    mOutTapRing[slot] = l;
    mOutTapRing[slot + 1] = r;
    mOutTapWriteIdx.store(writeIdx + 1, std::memory_order_release);
}

bool AudioEngine::popOutTapStereo(float& l, float& r) {
    size_t writeIdx = mOutTapWriteIdx.load(std::memory_order_acquire);
    size_t readIdx = mOutTapReadIdx.load(std::memory_order_relaxed);
    if (writeIdx == readIdx) {
        l = 0.0f;
        r = 0.0f;
        return false;
    }
    size_t slot = (readIdx % kOutTapMaxFrames) * 2;
    l = mOutTapRing[slot];
    r = mOutTapRing[slot + 1];
    mOutTapReadIdx.store(readIdx + 1, std::memory_order_release);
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
    if (audioStream && audioStream->getDirection() == oboe::Direction::Input) {
        // Se a interface USB desconectar durante o uso, corta a entrada na hora (nunca cai no mic interno)
        std::lock_guard<std::mutex> lock(mStreamLock);
        mInputEnabled.store(false);
        closeInputStream();
        return;
    }
    if (error == oboe::Result::ErrorDisconnected) {
        restartOnDeviceChange();
    }
}

void AudioEngine::renderOutputFrames(float* outStereo, int32_t numFrames) {
    std::memset(outStereo, 0, sizeof(float) * static_cast<size_t>(numFrames) * 2);

    const float sr = static_cast<float>(std::max(8000, mOutputSampleRate.load()));
    const bool outEnabled = mOutputEnabled.load();
    const float masterVol = outEnabled ? mMasterVolume.load() : 0.0f;

    const bool clickOn = mMetronomePlaying.load();
    const float bpm = mBpm.load();
    const int num = mTimeSigNumerator.load();
    const int den = mTimeSigDenominator.load();
    const bool accentFirst = mAccentFirstBeat.load();
    const float clickVol = mClickVolume.load();
    const int clickRoute = mClickRouting.load();

    const bool vsOn = mVsPlaying.load();
    const float vsVol = mVsVolume.load();
    const int vsRoute = mVsRouting.load();
    const float vsRate = mVsPlaybackRate.load();
    const bool loopOn = mVsLoopEnabled.load();
    const double loopStartFrame = static_cast<double>(mVsLoopStartSec.load()) * 48000.0;
    const double loopEndFrame = static_cast<double>(mVsLoopEndSec.load()) * 48000.0;
    const double vsStep = (48000.0 / static_cast<double>(sr)) * static_cast<double>(vsRate);

    const bool recording = mIsRecording.load(std::memory_order_relaxed);
    const bool recWithInput = mRecIncludeInput.load(std::memory_order_relaxed) && isInputStreamActive();
    const bool recVs = mRecIncludeVs.load(std::memory_order_relaxed);
    const bool recClick = mRecIncludeClick.load(std::memory_order_relaxed);
    const bool recStereo = mRecStereo.load(std::memory_order_relaxed);

    std::unique_lock<std::mutex> vsLock(mVsLock, std::try_to_lock);
    const bool hasVsData = vsLock.owns_lock() && vsOn && mVsTotalFrames > 0 && !mVsBuffer.empty();
    double playhead = mVsPlayheadFrame.load();

    const double effectiveBpm = hasVsData ? (static_cast<double>(bpm) * static_cast<double>(vsRate)) : static_cast<double>(bpm);
    const double samplesPerBeat = (60.0 / std::max(15.0, effectiveBpm)) * (4.0 / static_cast<double>(den)) * static_cast<double>(sr);

    int16_t directRecBuf[512];
    int directRecCount = 0;

    for (int32_t i = 0; i < numFrames; ++i) {
        float mixL = 0.0f;
        float mixR = 0.0f;
        float vsPreL = 0.0f;
        float vsPreR = 0.0f;
        float clickPre = 0.0f;

        // 1. Backing Track / VS
        if (hasVsData) {
            if (loopOn && loopEndFrame > loopStartFrame && playhead >= loopEndFrame) {
                playhead = loopStartFrame;
                if (clickOn) {
                    alignClickToVsPosition(playhead);
                }
            }
            if (playhead >= static_cast<double>(mVsTotalFrames - 1)) {
                mVsPlaying.store(false);
                mVsPlayheadFrame.store(0.0);
                if (clickOn) {
                    mMetronomePlaying.store(false);
                    mCurrentBeat.store(0);
                    mClickBeepRemaining = 0;
                }
            } else {
                int idx0 = static_cast<int>(playhead);
                int idx1 = std::min(idx0 + 1, mVsTotalFrames - 1);
                float frac = static_cast<float>(playhead - static_cast<double>(idx0));

                float sL = 0.0f, sR = 0.0f;
                if (mVsChannels == 1) {
                    float v0 = mVsBuffer[idx0] / 32768.0f;
                    float v1 = mVsBuffer[idx1] / 32768.0f;
                    sL = sR = v0 + (v1 - v0) * frac;
                } else {
                    float l0 = mVsBuffer[idx0 * 2] / 32768.0f;
                    float l1 = mVsBuffer[idx1 * 2] / 32768.0f;
                    float r0 = mVsBuffer[idx0 * 2 + 1] / 32768.0f;
                    float r1 = mVsBuffer[idx1 * 2 + 1] / 32768.0f;
                    sL = l0 + (l1 - l0) * frac;
                    sR = r0 + (r1 - r0) * frac;
                }

                vsPreL = sL * vsVol;
                vsPreR = sR * vsVol;

                if (vsRoute == ROUTE_L) {
                    mixL += 0.5f * (vsPreL + vsPreR);
                } else if (vsRoute == ROUTE_R) {
                    mixR += 0.5f * (vsPreL + vsPreR);
                } else if (vsRoute == ROUTE_LR) {
                    mixL += vsPreL;
                    mixR += vsPreR;
                }

                playhead += vsStep;
                mVsPlayheadFrame.store(playhead);
            }
        }

        // 2. Metrônomo
        if (mMetronomePlaying.load()) {
            if (mClickSampleCounter <= 0.0) {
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
            mClickSampleCounter -= 1.0;

            if (mClickBeepRemaining > 0) {
                float progress = 1.0f - (static_cast<float>(mClickBeepRemaining) / static_cast<float>(std::max(1, mClickBeepTotal)));
                float env = std::exp(-progress * 5.5f);
                clickPre = std::sin(mClickPhase) * env * clickVol * 0.75f;
                mClickPhase += (kTwoPi * mClickFreq) / sr;
                if (mClickPhase > kTwoPi) mClickPhase -= kTwoPi;
                --mClickBeepRemaining;

                if (clickRoute == ROUTE_L || clickRoute == ROUTE_LR) mixL += clickPre;
                if (clickRoute == ROUTE_R || clickRoute == ROUTE_LR) mixR += clickPre;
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

        // 4. Captura pré-roteamento para Gravação WAV (amostra a amostra, sem estalos)
        if (recording) {
            float tapL = 0.0f;
            float tapR = 0.0f;
            if (recVs) {
                tapL += vsPreL;
                tapR += vsPreR;
            }
            if (recClick) {
                tapL += clickPre;
                tapR += clickPre;
            }

            if (recWithInput) {
                pushOutTapStereo(tapL, tapR);
            } else {
                // Gravação 100% interna (VS e/ou Click sem entrada USB/Mic)
                if (recStereo) {
                    directRecBuf[directRecCount++] = floatToInt16(tapL);
                    directRecBuf[directRecCount++] = floatToInt16(tapR);
                } else {
                    directRecBuf[directRecCount++] = floatToInt16(0.5f * (tapL + tapR));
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
    const bool recording = mIsRecording.load(std::memory_order_relaxed);
    const bool recIncludeInput = mRecIncludeInput.load(std::memory_order_relaxed);
    const bool recStereo = mRecStereo.load(std::memory_order_relaxed);

    float sumSq = 0.0f;
    float maxGrDb = 0.0f;

    int16_t localRecBuf[512];
    int localRecCount = 0;

    // Coeficiente DC-Blocker ~25 Hz @ 48 kHz (elimina tensão contínua residual USB 5V sem tocar nos graves)
    constexpr float kDcAlpha = 0.9967f;

    for (int32_t i = 0; i < numFrames; ++i) {
        float rawL = inData[i * channelCount] / 32768.0f;
        float rawR = (channelCount > 1) ? (inData[i * channelCount + 1] / 32768.0f) : rawL;

        float dcL = rawL - mDcPrevIn[0] + kDcAlpha * mDcPrevOut[0];
        mDcPrevIn[0] = rawL;
        mDcPrevOut[0] = dcL;

        float dcR = rawR - mDcPrevIn[1] + kDcAlpha * mDcPrevOut[1];
        mDcPrevIn[1] = rawR;
        mDcPrevOut[1] = dcR;

        float inL = dcL * gain;
        float inR = dcR * gain;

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

        mPitchWindow[mPitchWritePos] = mono;
        mPitchWritePos = (mPitchWritePos + 1) % kPitchBufferSize;

        if (recording && recIncludeInput) {
            float tapL = 0.0f;
            float tapR = 0.0f;
            popOutTapStereo(tapL, tapR);

            float recL = clampf(inL + tapL, -1.0f, 1.0f);
            float recR = clampf(inR + tapR, -1.0f, 1.0f);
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
