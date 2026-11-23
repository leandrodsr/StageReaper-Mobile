#include "AudioEngine.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

namespace {

class InputCallback : public oboe::AudioStreamDataCallback {
public:
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream *stream, void *audioData, int32_t numFrames) override {
        return AudioEngine::getInstance().processInput(stream, static_cast<const float *>(audioData), numFrames);
    }
};

class OutputCallback : public oboe::AudioStreamDataCallback {
public:
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream *stream, void *audioData, int32_t numFrames) override {
        return AudioEngine::getInstance().processOutput(stream, static_cast<float *>(audioData), numFrames);
    }
};

InputCallback gInputCallback;
OutputCallback gOutputCallback;

inline float clampf(float v, float lo, float hi) {
    return (v < lo) ? lo : ((v > hi) ? hi : v);
}

inline float dbToLinear(float db) {
    return std::pow(10.0f, db / 20.0f);
}

inline float linearToDb(float lin) {
    return (lin <= 1e-6f) ? -96.0f : (20.0f * std::log10(lin));
}

inline float softClip(float x) {
    if (x > 1.0f) return 1.0f;
    if (x < -1.0f) return -1.0f;
    return x;
}

} // namespace

AudioEngine &AudioEngine::getInstance() {
    static AudioEngine instance;
    return instance;
}

AudioEngine::AudioEngine() {
    for (int i = 0; i < 32; ++i) {
        mBeatAccents[i].store(i == 0 ? 2 : 1);
    }
    updateEqCoefficientsLocked();
}

bool AudioEngine::startEngine(int inDeviceId, bool inEnabled, int outDeviceId, bool outEnabled, bool isOutputUsb) {
    stopEngine();

    if (!outEnabled && !inEnabled) {
        return true;
    }

    int negotiatedSr = 48000;

    // 1. Abre Stream de Saída (Master Clock)
    if (outEnabled) {
        oboe::AudioStreamBuilder outBuilder;
        outBuilder.setDirection(oboe::Direction::Output)
                  ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                  ->setSharingMode(oboe::SharingMode::Exclusive)
                  ->setFormat(oboe::AudioFormat::Float)
                  ->setChannelCount(oboe::ChannelCount::Stereo)
                  ->setUsage(oboe::Usage::Media)
                  ->setContentType(oboe::ContentType::Music)
                  ->setDataCallback(&gOutputCallback);

        if (outDeviceId > 0) {
            outBuilder.setDeviceId(outDeviceId);
        }

        oboe::Result res = outBuilder.openStream(mOutStream);
        if (res != oboe::Result::OK || !mOutStream) {
            outBuilder.setSharingMode(oboe::SharingMode::Shared);
            res = outBuilder.openStream(mOutStream);
        }

        if (res != oboe::Result::OK || !mOutStream) {
            mOutStream.reset();
            return false;
        }

        negotiatedSr = mOutStream->getSampleRate();
        if (negotiatedSr <= 0) negotiatedSr = 48000;
        mSampleRate.store(negotiatedSr);

        int32_t framesPerBurst = mOutStream->getFramesPerBurst();
        if (framesPerBurst > 0) {
            mOutStream->setBufferSizeInFrames(framesPerBurst * 2);
            float latMs = (static_cast<float>(framesPerBurst * 2) / static_cast<float>(negotiatedSr)) * 1000.0f;
            mEstimatedLatencyMs.store(clampf(latMs, 3.0f, 250.0f));
        }
    }

    // 2. Abre Stream de Entrada (Somente quando solicitada)
    if (inEnabled) {
        oboe::AudioStreamBuilder inBuilder;
        inBuilder.setDirection(oboe::Direction::Input)
                 ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                 ->setSharingMode(oboe::SharingMode::Exclusive)
                 ->setFormat(oboe::AudioFormat::Float)
                 ->setSampleRate(negotiatedSr)
                 ->setInputPreset(oboe::InputPreset::Unprocessed)
                 ->setDataCallback(&gInputCallback);

        if (inDeviceId > 0) {
            inBuilder.setDeviceId(inDeviceId);
        }

        oboe::Result inRes = inBuilder.openStream(mInStream);
        if (inRes != oboe::Result::OK || !mInStream) {
            inBuilder.setSharingMode(oboe::SharingMode::Shared);
            inRes = inBuilder.openStream(mInStream);
        }

        if (inRes == oboe::Result::OK && mInStream) {
            int ch = mInStream->getChannelCount();
            mDetectedInputChannels.store(ch > 0 ? ch : 1);
            int32_t inBurst = mInStream->getFramesPerBurst();
            mInputLatencyFrames.store(inBurst > 0 ? inBurst * 2 : 256);
        } else {
            mInStream.reset();
            mDetectedInputChannels.store(0);
        }
    } else {
        mDetectedInputChannels.store(0);
    }

    // Reseta estados DSP
    mInWritePos.store(0);
    mInReadPos.store(0);
    mHpfPrevInL = mHpfPrevOutL = 0.0f;
    mHpfPrevInR = mHpfPrevOutR = 0.0f;
    mLowShelf.reset();
    mMidPeak.reset();
    mHighShelf.reset();
    mEqDirty.store(true);

    // Na Joyo Momix (USB), mantém retorno digital do input mudo por padrão para zero eco
    if (isOutputUsb && !inEnabled) {
        mMonitorMute.store(true);
    }

    if (mInStream) {
        mInStream->requestStart();
    }
    if (mOutStream) {
        if (mOutStream->requestStart() != oboe::Result::OK) {
            stopEngine();
            return false;
        }
    }

    mEngineRunning.store(true);
    return true;
}

void AudioEngine::stopEngine() {
    mEngineRunning.store(false);

    if (mInStream) {
        mInStream->requestStop();
        mInStream->close();
        mInStream.reset();
    }
    if (mOutStream) {
        mOutStream->requestStop();
        mOutStream->close();
        mOutStream.reset();
    }
    mInputPeakDb.store(-96.0f);
    mGainReductionDb.store(0.0f);
    mVocalActivityLevel.store(0.0f);
}

void AudioEngine::setMonoInputMirror(bool mirrorLtoBoth) {
    mMonoInputMirror.store(mirrorLtoBoth);
}

void AudioEngine::setInputTrimDb(float db) {
    mInputTrimLinear.store(dbToLinear(clampf(db, -24.0f, 24.0f)));
}

void AudioEngine::setMonitorInputMute(bool mute) {
    mMonitorMute.store(mute);
}

void AudioEngine::setMonitorGain(float gain) {
    mMonitorGain.store(clampf(gain, 0.0f, 2.0f));
}

void AudioEngine::setMasterVolume(float gain) {
    mMasterVolume.store(clampf(gain, 0.0f, 1.5f));
}

void AudioEngine::setPanicMute(bool panicMute) {
    mPanicMute.store(panicMute);
}

void AudioEngine::setHpf(bool enabled, float freqHz) {
    mHpfEnabled.store(enabled);
    mHpfFreq.store(clampf(freqHz, 20.0f, 300.0f));
}

void AudioEngine::setEq3Band(bool enabled, float lowDb, float midDb, float highDb) {
    mEqEnabled.store(enabled);
    mEqLowDb.store(clampf(lowDb, -15.0f, 15.0f));
    mEqMidDb.store(clampf(midDb, -15.0f, 15.0f));
    mEqHighDb.store(clampf(highDb, -15.0f, 15.0f));
    mEqDirty.store(true);
}

void AudioEngine::updateEqCoefficientsLocked() {
    float sr = static_cast<float>(mSampleRate.load());
    if (sr <= 0.0f) sr = 48000.0f;

    // 1. Low Shelf @ 100 Hz
    {
        float A = std::pow(10.0f, mEqLowDb.load() / 40.0f);
        float w0 = 2.0f * static_cast<float>(M_PI) * 100.0f / sr;
        float cosW = std::cos(w0);
        float sinW = std::sin(w0);
        float alpha = sinW / 2.0f * std::sqrt(2.0f);
        float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;

        float a0 = (A + 1.0f) + (A - 1.0f) * cosW + twoSqrtAAlpha;
        mLowShelf.b0 = (A * ((A + 1.0f) - (A - 1.0f) * cosW + twoSqrtAAlpha)) / a0;
        mLowShelf.b1 = (2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosW)) / a0;
        mLowShelf.b2 = (A * ((A + 1.0f) - (A - 1.0f) * cosW - twoSqrtAAlpha)) / a0;
        mLowShelf.a1 = (-2.0f * ((A - 1.0f) + (A + 1.0f) * cosW)) / a0;
        mLowShelf.a2 = ((A + 1.0f) + (A - 1.0f) * cosW - twoSqrtAAlpha) / a0;
    }

    // 2. Mid Peaking @ 1000 Hz (Q = 1.0)
    {
        float A = std::pow(10.0f, mEqMidDb.load() / 40.0f);
        float w0 = 2.0f * static_cast<float>(M_PI) * 1000.0f / sr;
        float cosW = std::cos(w0);
        float sinW = std::sin(w0);
        float alpha = sinW / 2.0f;

        float a0 = 1.0f + alpha / A;
        mMidPeak.b0 = (1.0f + alpha * A) / a0;
        mMidPeak.b1 = (-2.0f * cosW) / a0;
        mMidPeak.b2 = (1.0f - alpha * A) / a0;
        mMidPeak.a1 = (-2.0f * cosW) / a0;
        mMidPeak.a2 = (1.0f - alpha / A) / a0;
    }

    // 3. High Shelf @ 8000 Hz
    {
        float A = std::pow(10.0f, mEqHighDb.load() / 40.0f);
        float w0 = 2.0f * static_cast<float>(M_PI) * 8000.0f / sr;
        float cosW = std::cos(w0);
        float sinW = std::sin(w0);
        float alpha = sinW / 2.0f * std::sqrt(2.0f);
        float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;

        float a0 = (A + 1.0f) - (A - 1.0f) * cosW + twoSqrtAAlpha;
        mHighShelf.b0 = (A * ((A + 1.0f) + (A - 1.0f) * cosW + twoSqrtAAlpha)) / a0;
        mHighShelf.b1 = (-2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosW)) / a0;
        mHighShelf.b2 = (A * ((A + 1.0f) + (A - 1.0f) * cosW - twoSqrtAAlpha)) / a0;
        mHighShelf.a1 = (2.0f * ((A - 1.0f) - (A + 1.0f) * cosW)) / a0;
        mHighShelf.a2 = ((A + 1.0f) - (A - 1.0f) * cosW - twoSqrtAAlpha) / a0;
    }

    mEqDirty.store(false);
}

void AudioEngine::setNoiseGate(bool enabled, float threshDb, float /*releaseMs*/) {
    mGateEnabled.store(enabled);
    mGateThreshLinear.store(dbToLinear(clampf(threshDb, -80.0f, -10.0f)));
}

void AudioEngine::setCompressor(bool enabled, float threshDb, float ratio, float makeupDb) {
    mCompEnabled.store(enabled);
    mCompThreshDb.store(clampf(threshDb, -40.0f, 0.0f));
    mCompRatio.store(clampf(ratio, 1.0f, 20.0f));
    mCompMakeupLinear.store(dbToLinear(clampf(makeupDb, -6.0f, 18.0f)));
}

void AudioEngine::setOutputLimiter(bool enabled, float ceilingDb) {
    mLimiterEnabled.store(enabled);
    mLimiterCeilingLinear.store(dbToLinear(clampf(ceilingDb, -12.0f, 0.0f)));
}

void AudioEngine::setMetronome(bool active, float bpm, int beatsPerBar, int subdivision, bool accentFirst, float volume) {
    bool wasActive = mClickActive.load();
    mClickActive.store(active);
    mBpm.store(clampf(bpm, 30.0f, 320.0f));
    mBeatsPerBar.store(std::max(1, std::min(32, beatsPerBar)));
    mSubdivision.store(std::max(1, std::min(4, subdivision)));
    mAccentFirst.store(accentFirst);
    mClickVolume.store(clampf(volume, 0.0f, 1.5f));

    if (active && !wasActive) {
        mAlignBeatOnePending.store(true);
    }
}

void AudioEngine::setTimeSignatureDenominator(int denominator) {
    mTimeSigDen.store(denominator > 0 ? denominator : 4);
}

void AudioEngine::setBeatAccent(int beatIndex, int accentType) {
    if (beatIndex >= 0 && beatIndex < 32) {
        mBeatAccents[beatIndex].store(accentType);
    }
}

void AudioEngine::alignBeatOneNow() {
    mAlignBeatOnePending.store(true);
}

void AudioEngine::nudgeMetronomeMs(float deltaMs) {
    double sr = static_cast<double>(mSampleRate.load());
    double deltaSamples = (static_cast<double>(deltaMs) / 1000.0) * sr;
    double cur = mNudgeSamplesOffset.load();
    mNudgeSamplesOffset.store(cur + deltaSamples);
}

void AudioEngine::setClickRoute(int route) {
    mClickRoute.store(route);
}

void AudioEngine::setVsRoute(int route) {
    mVsRoute.store(route);
}

void AudioEngine::loadVsTrack(const float *pcmStereo, int numFrames, int sampleRate) {
    std::lock_guard<std::mutex> lock(mVsMutex);
    mVsPlaying.store(false);
    mCountInActive.store(false);
    mVsPlayheadFrames.store(0.0);

    if (!pcmStereo || numFrames <= 0) {
        mVsBuffer.clear();
        mVsNumFrames = 0;
        return;
    }

    mVsSampleRate = (sampleRate > 0) ? sampleRate : 48000;
    mVsNumFrames = numFrames;
    mVsBuffer.assign(pcmStereo, pcmStereo + (static_cast<size_t>(numFrames) * 2));
}

void AudioEngine::unloadVsTrack() {
    std::lock_guard<std::mutex> lock(mVsMutex);
    mVsPlaying.store(false);
    mCountInActive.store(false);
    mVsPlayheadFrames.store(0.0);
    mVsBuffer.clear();
    mVsNumFrames = 0;
}

void AudioEngine::setVsPlayback(bool playing) {
    if (mVsNumFrames <= 0) {
        mVsPlaying.store(false);
        return;
    }
    mCountInActive.store(false);
    mVsPlaying.store(playing);
}

void AudioEngine::startVsWithCountIn() {
    if (mVsNumFrames <= 0) return;
    mVsPlaying.store(false);
    mCountInBeatsRemaining = mBeatsPerBar.load();
    mCountInActive.store(true);
    mClickActive.store(true);
    mAlignBeatOnePending.store(true);
}

void AudioEngine::seekVsSeconds(float sec) {
    double target = static_cast<double>(std::max(0.0f, sec)) * static_cast<double>(mVsSampleRate);
    if (target >= mVsNumFrames) target = std::max(0.0, static_cast<double>(mVsNumFrames - 1));
    mVsPlayheadFrames.store(target);
}

void AudioEngine::setVsVolume(float vol) {
    mVsVolume.store(clampf(vol, 0.0f, 1.5f));
}

void AudioEngine::setVsSpeed(float speed) {
    mVsSpeed.store(clampf(speed, 0.5f, 1.5f));
}

void AudioEngine::setVsLoop(bool enabled, float startSec, float endSec) {
    mVsLoopEnabled.store(enabled);
    mVsLoopStartSec.store(std::max(0.0f, startSec));
    mVsLoopEndSec.store(std::max(0.0f, endSec));
}

float AudioEngine::getVsDurationSec() const {
    if (mVsNumFrames <= 0 || mVsSampleRate <= 0) return 0.0f;
    return static_cast<float>(mVsNumFrames) / static_cast<float>(mVsSampleRate);
}

float AudioEngine::getVsPositionSec() const {
    if (mVsNumFrames <= 0 || mVsSampleRate <= 0) return 0.0f;
    return static_cast<float>(mVsPlayheadFrames.load()) / static_cast<float>(mVsSampleRate);
}

void AudioEngine::setTunerMode(int mode) {
    mTunerMode.store(mode);
    if (mode == 0) {
        mDetectedHz.store(0.0f);
    }
}

void AudioEngine::setReferenceTone(bool active, float freqHz) {
    mRefToneActive.store(active);
    mRefToneFreq.store(clampf(freqHz, 30.0f, 1200.0f));
}

void AudioEngine::setRecordMatrix(bool recIn, float inVol, bool recVs, float vsVol, bool recClick, float clickVol) {
    mRecInput.store(recIn);
    mRecInputVol.store(clampf(inVol, 0.0f, 2.0f));
    mRecVs.store(recVs);
    mRecVsVol.store(clampf(vsVol, 0.0f, 2.0f));
    mRecClick.store(recClick);
    mRecClickVol.store(clampf(clickVol, 0.0f, 2.0f));
}

bool AudioEngine::startRecording(const std::string &dirPath, const std::string &baseName, int chapterMin, int formatMode) {
    std::lock_guard<std::mutex> lock(mRecMutex);
    if (mIsRecording.load()) return true;

    mRecDir = dirPath;
    mRecBaseName = baseName;
    mRecChapterMinutes = std::max(1, chapterMin);
    mRecFormatMode = clampf(static_cast<float>(formatMode), 0.0f, 2.0f);
    mCurrentChapter.store(1);

    if (!openNewChapterFileLocked()) {
        return false;
    }
    mIsRecording.store(true);
    return true;
}

void AudioEngine::splitNewChapter() {
    std::lock_guard<std::mutex> lock(mRecMutex);
    if (!mIsRecording.load()) return;

    uint16_t channels = (mRecFormatMode == 2) ? 1 : 2;
    uint16_t bits = (mRecFormatMode == 0) ? 24 : 16;
    if (mWavFile.is_open()) {
        writeWavHeader(mWavFile, static_cast<uint32_t>(mSampleRate.load()), channels, bits, static_cast<uint32_t>(mWavDataBytes));
        mWavFile.close();
    }
    mCurrentChapter.fetch_add(1);
    openNewChapterFileLocked();
}

void AudioEngine::stopRecording() {
    std::lock_guard<std::mutex> lock(mRecMutex);
    if (!mIsRecording.load() && !mWavFile.is_open()) return;

    mIsRecording.store(false);
    uint16_t channels = (mRecFormatMode == 2) ? 1 : 2;
    uint16_t bits = (mRecFormatMode == 0) ? 24 : 16;
    if (mWavFile.is_open()) {
        writeWavHeader(mWavFile, static_cast<uint32_t>(mSampleRate.load()), channels, bits, static_cast<uint32_t>(mWavDataBytes));
        mWavFile.close();
    }
}

bool AudioEngine::openNewChapterFileLocked() {
    char suffix[32];
    std::snprintf(suffix, sizeof(suffix), "_Cap%02d.wav", mCurrentChapter.load());
    std::string fullPath = mRecDir + "/" + mRecBaseName + suffix;

    mWavFile.open(fullPath, std::ios::binary | std::ios::trunc);
    if (!mWavFile.is_open()) return false;

    mWavDataBytes = 0;
    mChapterFramesWritten = 0;
    mHeaderFlushCounter = 0;

    uint16_t channels = (mRecFormatMode == 2) ? 1 : 2;
    uint16_t bits = (mRecFormatMode == 0) ? 24 : 16;
    writeWavHeader(mWavFile, static_cast<uint32_t>(mSampleRate.load()), channels, bits, 0);
    return true;
}

void AudioEngine::writeWavHeader(std::ofstream &out, uint32_t sampleRate, uint16_t numChannels, uint16_t bitsPerSample, uint32_t dataBytes) {
    out.seekp(0, std::ios::beg);
    uint32_t byteRate = sampleRate * numChannels * (bitsPerSample / 8);
    uint16_t blockAlign = numChannels * (bitsPerSample / 8);
    uint32_t riffChunkSize = 36 + dataBytes;
    uint32_t fmtChunkSize = 16;
    uint16_t audioFormat = 1; // PCM

    out.write("RIFF", 4);
    out.write(reinterpret_cast<const char *>(&riffChunkSize), 4);
    out.write("WAVE", 4);
    out.write("fmt ", 4);
    out.write(reinterpret_cast<const char *>(&fmtChunkSize), 4);
    out.write(reinterpret_cast<const char *>(&audioFormat), 2);
    out.write(reinterpret_cast<const char *>(&numChannels), 2);
    out.write(reinterpret_cast<const char *>(&sampleRate), 4);
    out.write(reinterpret_cast<const char *>(&byteRate), 4);
    out.write(reinterpret_cast<const char *>(&blockAlign), 2);
    out.write(reinterpret_cast<const char *>(&bitsPerSample), 2);
    out.write("data", 4);
    out.write(reinterpret_cast<const char *>(&dataBytes), 4);
    out.seekp(0, std::ios::end);
}

oboe::DataCallbackResult AudioEngine::processInput(oboe::AudioStream *stream, const float *in, int32_t numFrames) {
    if (!in || numFrames <= 0) return oboe::DataCallbackResult::Continue;

    if (mEqDirty.load()) {
        updateEqCoefficientsLocked();
    }

    int chCount = stream ? stream->getChannelCount() : 1;
    bool mirrorMono = mMonoInputMirror.load() || (chCount == 1);
    float trim = mInputTrimLinear.load();

    bool hpfOn = mHpfEnabled.load();
    float sr = static_cast<float>(mSampleRate.load());
    float rc = 1.0f / (2.0f * static_cast<float>(M_PI) * mHpfFreq.load());
    float dt = 1.0f / sr;
    float hpfAlpha = rc / (rc + dt);

    bool eqOn = mEqEnabled.load();
    bool gateOn = mGateEnabled.load();
    float gateThresh = mGateThreshLinear.load();

    bool compOn = mCompEnabled.load();
    float compThresh = mCompThreshDb.load();
    float compRatio = mCompRatio.load();
    float compMakeup = mCompMakeupLinear.load();

    int tunerMode = mTunerMode.load();
    float peakAbs = 0.0f;
    float maxGr = 0.0f;
    float vocalEnergyAcc = 0.0f;

    uint64_t wPos = mInWritePos.load(std::memory_order_relaxed);

    for (int32_t i = 0; i < numFrames; ++i) {
        float rawL = in[i * chCount] * trim;
        float rawR = (chCount >= 2 && !mirrorMono) ? (in[i * chCount + 1] * trim) : rawL;

        // 1. HPF
        if (hpfOn) {
            float outL = hpfAlpha * (mHpfPrevOutL + rawL - mHpfPrevInL);
            mHpfPrevInL = rawL;
            mHpfPrevOutL = outL;
            rawL = outL;

            float outR = hpfAlpha * (mHpfPrevOutR + rawR - mHpfPrevInR);
            mHpfPrevInR = rawR;
            mHpfPrevOutR = outR;
            rawR = outR;
        }

        // 2. EQ 3 Bandas (Grave 100Hz, Médio 1kHz, Agudo 8kHz)
        if (eqOn) {
            rawL = mHighShelf.processL(mMidPeak.processL(mLowShelf.processL(rawL)));
            rawR = mHighShelf.processR(mMidPeak.processR(mLowShelf.processR(rawR)));
        }

        float monoCheck = std::max(std::fabs(rawL), std::fabs(rawR));
        if (monoCheck > peakAbs) peakAbs = monoCheck;

        // Sensor de banda vocal (300Hz - 3kHz) para rolagem inteligente de letra
        mVocalBandLp += 0.30f * (rawL - mVocalBandLp);
        mVocalBandHp += 0.04f * (mVocalBandLp - mVocalBandHp);
        float vocalBand = std::fabs(mVocalBandLp - mVocalBandHp);
        vocalEnergyAcc += vocalBand;

        // 3. Noise Gate
        if (gateOn) {
            if (monoCheck > gateThresh) {
                mGateEnv = 1.0f;
            } else {
                mGateEnv *= 0.9992f;
            }
            rawL *= mGateEnv;
            rawR *= mGateEnv;
        }

        // 4. Compressor
        if (compOn) {
            float inDb = linearToDb(monoCheck);
            float targetEnv = (inDb > mCompEnvDb) ? (0.1f * inDb + 0.9f * mCompEnvDb) : (0.002f * inDb + 0.998f * mCompEnvDb);
            mCompEnvDb = targetEnv;

            float grDb = 0.0f;
            if (mCompEnvDb > compThresh) {
                float over = mCompEnvDb - compThresh;
                grDb = over * (1.0f - (1.0f / compRatio));
            }
            if (grDb > maxGr) maxGr = grDb;
            float compGain = dbToLinear(-grDb) * compMakeup;
            rawL *= compGain;
            rawR *= compGain;
        }

        uint64_t idx = wPos & (kRingFrames - 1);
        mInRingL[idx] = rawL;
        mInRingR[idx] = rawR;
        wPos++;

        // Alimenta buffer do afinador
        if (tunerMode > 0) {
            mTunerRing[mTunerWriteIdx] = 0.5f * (rawL + rawR);
            mTunerWriteIdx = (mTunerWriteIdx + 1) & (kTunerBufSize - 1);
            mTunerHopCounter++;
            if (mTunerHopCounter >= 1024) {
                mTunerHopCounter = 0;
                float linearBuf[kTunerBufSize];
                for (int k = 0; k < kTunerBufSize; ++k) {
                    linearBuf[k] = mTunerRing[(mTunerWriteIdx + k) & (kTunerBufSize - 1)];
                }
                float hz = computePitchHz(linearBuf, kTunerBufSize, mSampleRate.load(), tunerMode);
                if (hz > 0.0f) {
                    mDetectedHz.store(hz);
                }
            }
        }
    }

    mInWritePos.store(wPos, std::memory_order_release);
    mInputPeakDb.store(linearToDb(peakAbs));
    mGainReductionDb.store(maxGr);
    float avgVocal = clampf((vocalEnergyAcc / static_cast<float>(numFrames)) * 18.0f, 0.0f, 1.0f);
    mVocalActivityLevel.store(avgVocal);

    return oboe::DataCallbackResult::Continue;
}

oboe::DataCallbackResult AudioEngine::processOutput(oboe::AudioStream * /*stream*/, float *out, int32_t numFrames) {
    if (!out || numFrames <= 0) return oboe::DataCallbackResult::Continue;

    double sr = static_cast<double>(mSampleRate.load());
    if (sr <= 0.0) sr = 48000.0;

    bool panicMute = mPanicMute.load();
    bool monMute = mMonitorMute.load();
    float monGain = mMonitorGain.load();
    float masterVol = mMasterVolume.load();
    bool limiterOn = mLimiterEnabled.load();
    float limiterCeil = mLimiterCeilingLinear.load();

    // Parâmetros Metrônomo
    bool clickOn = mClickActive.load();
    float bpm = mBpm.load();
    int beatsPerBar = mBeatsPerBar.load();
    int timeDen = mTimeSigDen.load();
    int subDiv = mSubdivision.load();
    bool accentFirst = mAccentFirst.load();
    float clickVol = mClickVolume.load();
    int clickRoute = mClickRoute.load();

    double quarterSamples = (60.0 / static_cast<double>(bpm)) * sr;
    double beatSamples = quarterSamples * (4.0 / static_cast<double>(timeDen));
    double subSamples = beatSamples / static_cast<double>(subDiv);

    if (mAlignBeatOnePending.exchange(false)) {
        mClickSampleCounter = subSamples;
        mSubStepCounter = 0;
        mCurrentBeat.store(1);
    }

    double nudge = mNudgeSamplesOffset.exchange(0.0);
    if (nudge != 0.0) {
        mClickSampleCounter += nudge;
        if (mClickSampleCounter < 0.0) mClickSampleCounter = 0.0;
    }

    // Parâmetros VS
    bool vsPlaying = mVsPlaying.load();
    float vsVol = mVsVolume.load();
    float vsSpeed = mVsSpeed.load();
    int vsRoute = mVsRoute.load();
    bool vsLoop = mVsLoopEnabled.load();
    double vsLoopStartFrame = static_cast<double>(mVsLoopStartSec.load()) * static_cast<double>(mVsSampleRate);
    double vsLoopEndFrame = static_cast<double>(mVsLoopEndSec.load()) * static_cast<double>(mVsSampleRate);
    double vsStep = (static_cast<double>(mVsSampleRate) / sr) * static_cast<double>(vsSpeed);

    // Diapasão
    bool refOn = mRefToneActive.load();
    double refFreq = static_cast<double>(mRefToneFreq.load());

    // Gravação
    bool isRec = mIsRecording.load();
    bool recIn = mRecInput.load();
    float recInVol = mRecInputVol.load();
    bool recVs = mRecVs.load();
    float recVsVol = mRecVsVol.load();
    bool recClick = mRecClick.load();
    float recClickVol = mRecClickVol.load();

    uint64_t wPos = mInWritePos.load(std::memory_order_acquire);
    uint64_t rPos = mInReadPos.load(std::memory_order_relaxed);
    if (wPos - rPos > kRingFrames / 2) {
        rPos = wPos - static_cast<uint64_t>(numFrames);
    }

    // Buffer temporário de gravação
    std::vector<uint8_t> recBytes;
    if (isRec) {
        int bytesPerFrame = (mRecFormatMode == 0) ? 6 : ((mRecFormatMode == 1) ? 4 : 2);
        recBytes.reserve(static_cast<size_t>(numFrames) * bytesPerFrame);
    }

    std::unique_lock<std::mutex> vsLock(mVsMutex, std::try_to_lock);
    bool hasVsLock = vsLock.owns_lock() && (mVsNumFrames > 0);
    double vsPos = mVsPlayheadFrames.load();

    for (int32_t i = 0; i < numFrames; ++i) {
        // 1. Entrada do Ring Buffer
        float inL = 0.0f, inR = 0.0f;
        if (rPos < wPos) {
            uint64_t idx = rPos & (kRingFrames - 1);
            inL = mInRingL[idx];
            inR = mInRingR[idx];
            rPos++;
        }

        // 2. Click Mestre
        float clickSample = 0.0f;
        if (clickOn) {
            mClickSampleCounter += 1.0;
            if (mClickSampleCounter >= subSamples) {
                mClickSampleCounter -= subSamples;
                int beatIdx = (mSubStepCounter / subDiv) % beatsPerBar;
                bool isMainBeat = (mSubStepCounter % subDiv) == 0;

                if (isMainBeat) {
                    int displayBeat = beatIdx + 1;
                    mCurrentBeat.store(displayBeat);

                    if (mCountInActive.load()) {
                        if (mCountInBeatsRemaining <= 0) {
                            mCountInActive.store(false);
                            mVsPlaying.store(true);
                            vsPlaying = true;
                        } else {
                            mCountInBeatsRemaining--;
                        }
                    }
                }

                int accent = mBeatAccents[beatIdx].load();
                if (!isMainBeat) {
                    mBeepFreq = 660.0;
                    mBeepAmp = 0.45f;
                } else if (accent == 0) {
                    mBeepAmp = 0.0f;
                } else if (accent == 2 || (beatIdx == 0 && accentFirst)) {
                    mBeepFreq = 1320.0;
                    mBeepAmp = 1.0f;
                } else {
                    mBeepFreq = 880.0;
                    mBeepAmp = 0.72f;
                }

                mBeepSamplesLeft = static_cast<int>(sr * 0.024);
                mBeepPhase = 0.0;
                mSubStepCounter = (mSubStepCounter + 1) % (beatsPerBar * subDiv);
            }

            if (mBeepSamplesLeft > 0) {
                float env = static_cast<float>(mBeepSamplesLeft) / static_cast<float>(sr * 0.024);
                clickSample = static_cast<float>(std::sin(mBeepPhase)) * mBeepAmp * env * clickVol;
                mBeepPhase += (2.0 * M_PI * mBeepFreq) / sr;
                mBeepSamplesLeft--;
            }
        }

        // 3. Backing Track / VS
        float vsL = 0.0f, vsR = 0.0f;
        if (vsPlaying && hasVsLock) {
            int idx0 = static_cast<int>(vsPos);
            if (idx0 >= 0 && idx0 < mVsNumFrames) {
                int idx1 = std::min(idx0 + 1, mVsNumFrames - 1);
                float frac = static_cast<float>(vsPos - static_cast<double>(idx0));
                float l0 = mVsBuffer[idx0 * 2];
                float r0 = mVsBuffer[idx0 * 2 + 1];
                float l1 = mVsBuffer[idx1 * 2];
                float r1 = mVsBuffer[idx1 * 2 + 1];

                vsL = (l0 + (l1 - l0) * frac) * vsVol;
                vsR = (r0 + (r1 - r0) * frac) * vsVol;
                vsPos += vsStep;

                if (vsLoop && vsLoopEndFrame > vsLoopStartFrame + 100.0 && vsPos >= vsLoopEndFrame) {
                    vsPos = vsLoopStartFrame;
                } else if (vsPos >= static_cast<double>(mVsNumFrames)) {
                    vsPos = 0.0;
                    vsPlaying = false;
                    mVsPlaying.store(false);
                }
            }
        }

        // 4. Diapasão com Harmônicos (Projeta graves com clareza nos fones)
        float refSample = 0.0f;
        if (refOn) {
            double s1 = std::sin(mRefTonePhase);
            double s2 = 0.35 * std::sin(mRefTonePhase * 2.0);
            double s3 = 0.18 * std::sin(mRefTonePhase * 3.0);
            refSample = static_cast<float>((s1 + s2 + s3) * 0.58);
            mRefTonePhase += (2.0 * M_PI * refFreq) / sr;
            if (mRefTonePhase > 2.0 * M_PI) mRefTonePhase -= 2.0 * M_PI;
        }

        // 5. Soma de Saída (Monitoramento + Click L/R + VS L/R + Diapasão)
        float outL = 0.0f, outR = 0.0f;
        if (!panicMute) {
            if (!monMute) {
                outL += inL * monGain;
                outR += inR * monGain;
            }
            if (clickRoute == 1 || clickRoute == 3) outL += clickSample;
            if (clickRoute == 2 || clickRoute == 3) outR += clickSample;

            if (vsRoute == 1) outL += 0.5f * (vsL + vsR);
            else if (vsRoute == 2) outR += 0.5f * (vsL + vsR);
            else if (vsRoute == 3) {
                outL += vsL;
                outR += vsR;
            }

            outL += refSample;
            outR += refSample;

            outL *= masterVol;
            outR *= masterVol;

            if (limiterOn) {
                outL = clampf(outL, -limiterCeil, limiterCeil);
                outR = clampf(outR, -limiterCeil, limiterCeil);
            } else {
                outL = softClip(outL);
                outR = softClip(outR);
            }
        }

        out[i * 2] = outL;
        out[i * 2 + 1] = outR;

        // 6. Matriz de Gravação WAV
        if (isRec) {
            float rL = 0.0f, rR = 0.0f;
            if (recIn) {
                rL += inL * recInVol;
                rR += inR * recInVol;
            }
            if (recVs) {
                rL += vsL * recVsVol;
                rR += vsR * recVsVol;
            }
            if (recClick) {
                rL += clickSample * recClickVol;
                rR += clickSample * recClickVol;
            }
            rL = softClip(rL);
            rR = softClip(rR);

            if (mRecFormatMode == 0) {
                // 24-bit Estéreo
                int32_t sL = static_cast<int32_t>(rL * 8388607.0f);
                int32_t sR = static_cast<int32_t>(rR * 8388607.0f);
                recBytes.push_back(static_cast<uint8_t>(sL & 0xFF));
                recBytes.push_back(static_cast<uint8_t>((sL >> 8) & 0xFF));
                recBytes.push_back(static_cast<uint8_t>((sL >> 16) & 0xFF));
                recBytes.push_back(static_cast<uint8_t>(sR & 0xFF));
                recBytes.push_back(static_cast<uint8_t>((sR >> 8) & 0xFF));
                recBytes.push_back(static_cast<uint8_t>((sR >> 16) & 0xFF));
            } else if (mRecFormatMode == 1) {
                // 16-bit Estéreo
                int16_t sL = static_cast<int16_t>(rL * 32767.0f);
                int16_t sR = static_cast<int16_t>(rR * 32767.0f);
                recBytes.push_back(static_cast<uint8_t>(sL & 0xFF));
                recBytes.push_back(static_cast<uint8_t>((sL >> 8) & 0xFF));
                recBytes.push_back(static_cast<uint8_t>(sR & 0xFF));
                recBytes.push_back(static_cast<uint8_t>((sR >> 8) & 0xFF));
            } else {
                // 16-bit Mono
                int16_t sM = static_cast<int16_t>(0.5f * (rL + rR) * 32767.0f);
                recBytes.push_back(static_cast<uint8_t>(sM & 0xFF));
                recBytes.push_back(static_cast<uint8_t>((sM >> 8) & 0xFF));
            }
        }
    }

    mInReadPos.store(rPos, std::memory_order_release);
    if (hasVsLock) {
        mVsPlayheadFrames.store(vsPos);
    }

    // Grava no disco e atualiza cabeçalho periodicamente (blindado contra queda)
    if (isRec && !recBytes.empty()) {
        std::unique_lock<std::mutex> recLock(mRecMutex, std::try_to_lock);
        if (recLock.owns_lock() && mWavFile.is_open()) {
            mWavFile.write(reinterpret_cast<const char *>(recBytes.data()), static_cast<std::streamsize>(recBytes.size()));
            mWavDataBytes += recBytes.size();
            mChapterFramesWritten += static_cast<uint64_t>(numFrames);
            mHeaderFlushCounter += static_cast<uint64_t>(numFrames);

            uint64_t maxChapterFrames = static_cast<uint64_t>(mRecChapterMinutes) * 60ULL * static_cast<uint64_t>(sr);
            if (mChapterFramesWritten >= maxChapterFrames) {
                uint16_t ch = (mRecFormatMode == 2) ? 1 : 2;
                uint16_t bits = (mRecFormatMode == 0) ? 24 : 16;
                writeWavHeader(mWavFile, static_cast<uint32_t>(sr), ch, bits, static_cast<uint32_t>(mWavDataBytes));
                mWavFile.close();
                mCurrentChapter.fetch_add(1);
                openNewChapterFileLocked();
            } else if (mHeaderFlushCounter >= static_cast<uint64_t>(sr * 2.0)) {
                mHeaderFlushCounter = 0;
                uint16_t ch = (mRecFormatMode == 2) ? 1 : 2;
                uint16_t bits = (mRecFormatMode == 0) ? 24 : 16;
                writeWavHeader(mWavFile, static_cast<uint32_t>(sr), ch, bits, static_cast<uint32_t>(mWavDataBytes));
                mWavFile.flush();
            }
        }
    }

    return oboe::DataCallbackResult::Continue;
}

float AudioEngine::computePitchHz(const float *buf, int size, int sr, int mode) {
    // Squelch contra ruído de fundo
    float rms = 0.0f;
    for (int i = 0; i < size; ++i) {
        rms += buf[i] * buf[i];
    }
    rms = std::sqrt(rms / static_cast<float>(size));
    if (rms < 0.008f) return 0.0f;

    float minFreq = (mode == 2) ? 38.0f : 65.0f;
    float maxFreq = (mode == 2) ? 420.0f : 1100.0f;

    int minLag = std::max(8, static_cast<int>(static_cast<float>(sr) / maxFreq));
    int maxLag = std::min(size / 2, static_cast<int>(static_cast<float>(sr) / minFreq));

    float bestCorr = 0.0f;
    int bestLag = -1;

    for (int lag = minLag; lag <= maxLag; ++lag) {
        float num = 0.0f;
        float den1 = 0.0f;
        float den2 = 0.0f;
        int limit = size - lag;
        for (int i = 0; i < limit; i += 2) {
            float a = buf[i];
            float b = buf[i + lag];
            num += a * b;
            den1 += a * a;
            den2 += b * b;
        }
        float denom = std::sqrt(den1 * den2);
        if (denom > 1e-6f) {
            float corr = num / denom;
            if (corr > bestCorr) {
                bestCorr = corr;
                bestLag = lag;
            }
        }
    }

    if (bestCorr < 0.72f || bestLag <= 0) return 0.0f;
    return static_cast<float>(sr) / static_cast<float>(bestLag);
}
