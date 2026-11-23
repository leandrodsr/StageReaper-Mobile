#include "AudioEngine.h"
#include <cmath>
#include <algorithm>
#include <cstdio>

using namespace oboe;

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

namespace {
class EngineInputCallback : public AudioStreamDataCallback {
public:
    DataCallbackResult onAudioReady(AudioStream *stream, void *audioData, int32_t numFrames) override {
        return AudioEngine::getInstance().processInput(stream, static_cast<const float *>(audioData), numFrames);
    }
};

class EngineOutputCallback : public AudioStreamDataCallback {
public:
    DataCallbackResult onAudioReady(AudioStream *stream, void *audioData, int32_t numFrames) override {
        return AudioEngine::getInstance().processOutput(stream, static_cast<float *>(audioData), numFrames);
    }
};

EngineInputCallback gInCb;
EngineOutputCallback gOutCb;
} // namespace

AudioEngine &AudioEngine::getInstance() {
    static AudioEngine instance;
    return instance;
}

AudioEngine::AudioEngine() {
    for (int i = 0; i < 32; ++i) {
        mBeatAccents[i].store(i == 0 ? 2 : 1);
    }
}

bool AudioEngine::startEngine(int inDeviceId, bool inEnabled, int outDeviceId, bool outEnabled, bool) {
    stopEngine();

    int targetSr = 48000;

    if (outEnabled) {
        AudioStreamBuilder outBuilder;
        outBuilder.setDirection(Direction::Output)
                ->setPerformanceMode(PerformanceMode::LowLatency)
                ->setSharingMode(SharingMode::Shared)
                ->setFormat(AudioFormat::Float)
                ->setChannelCount(2)
                ->setSampleRate(targetSr)
                ->setDataCallback(&gOutCb);

        if (outDeviceId > 0) {
            outBuilder.setDeviceId(outDeviceId);
        }
        if (outBuilder.openStream(mOutStream) == Result::OK && mOutStream) {
            targetSr = mOutStream->getSampleRate();
            mSampleRate.store(targetSr);
            mOutStream->requestStart();
        }
    }

    if (inEnabled) {
        AudioStreamBuilder inBuilder;
        inBuilder.setDirection(Direction::Input)
                ->setPerformanceMode(PerformanceMode::LowLatency)
                ->setSharingMode(SharingMode::Exclusive)
                ->setInputPreset(InputPreset::Unprocessed)
                ->setFormat(AudioFormat::Float)
                ->setChannelCount(2)
                ->setSampleRate(targetSr)
                ->setDataCallback(&gInCb);

        if (inDeviceId > 0) {
            inBuilder.setDeviceId(inDeviceId);
        }
        Result res = inBuilder.openStream(mInStream);
        if (res != Result::OK) {
            inBuilder.setChannelCount(1);
            res = inBuilder.openStream(mInStream);
        }
        if (res == Result::OK && mInStream) {
            mInStream->requestStart();
        }
    }

    bool running = (mOutStream != nullptr) || (mInStream != nullptr);
    mEngineRunning.store(running);
    return running;
}

void AudioEngine::stopEngine() {
    mEngineRunning.store(false);
    if (mInStream) {
        mInStream->stop();
        mInStream->close();
        mInStream.reset();
    }
    if (mOutStream) {
        mOutStream->stop();
        mOutStream->close();
        mOutStream.reset();
    }
}

void AudioEngine::setInputTrimDb(float db) {
    mInputTrimLinear.store(std::pow(10.0f, db / 20.0f));
}

void AudioEngine::setMonitorInputMute(bool mute) {
    mMonitorMute.store(mute);
}

void AudioEngine::setMonitorGain(float gain) {
    mMonitorGain.store(std::clamp(gain, 0.0f, 1.5f));
}

void AudioEngine::setHpf(bool enabled, float freqHz) {
    mHpfEnabled.store(enabled);
    mHpfFreq.store(std::clamp(freqHz, 20.0f, 300.0f));
}

void AudioEngine::setNoiseGate(bool enabled, float threshDb, float) {
    mGateEnabled.store(enabled);
    mGateThreshLinear.store(std::pow(10.0f, threshDb / 20.0f));
}

void AudioEngine::setCompressor(bool enabled, float threshDb, float ratio, float makeupDb) {
    mCompEnabled.store(enabled);
    mCompThreshDb.store(threshDb);
    mCompRatio.store(std::max(1.0f, ratio));
    mCompMakeupLinear.store(std::pow(10.0f, makeupDb / 20.0f));
}

void AudioEngine::setOutputLimiter(bool enabled, float ceilingDb) {
    mLimiterEnabled.store(enabled);
    mLimiterCeilingLinear.store(std::pow(10.0f, ceilingDb / 20.0f));
}

void AudioEngine::setMetronome(bool active, float bpm, int beatsPerBar, int subdivision, bool accentFirst, float volume) {
    bool wasActive = mClickActive.load();
    mBpm.store(std::clamp(bpm, 30.0f, 300.0f));
    mBeatsPerBar.store(std::clamp(beatsPerBar, 1, 32));
    mSubdivision.store(std::clamp(subdivision, 1, 6));
    mAccentFirst.store(accentFirst);
    mClickVolume.store(std::clamp(volume, 0.0f, 1.5f));

    if (accentFirst) {
        mBeatAccents[0].store(2);
    } else if (mBeatAccents[0].load() == 2) {
        mBeatAccents[0].store(1);
    }

    if (active && !wasActive) {
        mClickSampleCounter = 0.0;
        mSubStepCounter = 0;
    }
    mClickActive.store(active);
}

void AudioEngine::setTimeSignatureDenominator(int denominator) {
    mTimeSigDen.store(std::clamp(denominator, 1, 32));
}

void AudioEngine::setBeatAccent(int beatIndex, int accentType) {
    if (beatIndex >= 0 && beatIndex < 32) {
        mBeatAccents[beatIndex].store(std::clamp(accentType, 0, 2));
    }
}

void AudioEngine::nudgeMetronomeMs(float deltaMs) {
    double sr = static_cast<double>(mSampleRate.load());
    double deltaSamples = (static_cast<double>(deltaMs) / 1000.0) * sr;
    mNudgeSamplesOffset.store(mNudgeSamplesOffset.load() + deltaSamples);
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
    size_t len = static_cast<size_t>(std::max(0, numFrames)) * 2;
    mVsBuffer.assign(pcmStereo, pcmStereo + len);
    mVsNumFrames = numFrames;
    mVsSampleRate = (sampleRate > 0) ? sampleRate : 48000;
    mVsPlayheadFrames.store(0.0);
}

void AudioEngine::setVsPlayback(bool playing) {
    mVsPlaying.store(playing);
}

void AudioEngine::startVsWithCountIn() {
    mVsPlaying.store(false);
    mCountInBeatsRemaining = std::max(1, mBeatsPerBar.load());
    mClickSampleCounter = 0.0;
    mSubStepCounter = 0;
    mCountInActive.store(true);
}

void AudioEngine::seekVsSeconds(float sec) {
    double targetFrame = static_cast<double>(sec) * static_cast<double>(mVsSampleRate);
    if (targetFrame < 0.0) targetFrame = 0.0;
    if (targetFrame >= static_cast<double>(mVsNumFrames)) {
        targetFrame = std::max(0.0, static_cast<double>(mVsNumFrames - 1));
    }
    mVsPlayheadFrames.store(targetFrame);
}

void AudioEngine::setVsVolume(float vol) {
    mVsVolume.store(std::clamp(vol, 0.0f, 1.5f));
}

void AudioEngine::setVsSpeed(float speed) {
    mVsSpeed.store(std::clamp(speed, 0.5f, 1.5f));
}

void AudioEngine::setVsLoop(bool enabled, float startSec, float endSec) {
    mVsLoopStartSec.store(startSec);
    mVsLoopEndSec.store(endSec);
    mVsLoopEnabled.store(enabled);
}

float AudioEngine::getVsDurationSec() const {
    if (mVsNumFrames <= 0 || mVsSampleRate <= 0) return 0.0f;
    return static_cast<float>(mVsNumFrames) / static_cast<float>(mVsSampleRate);
}

float AudioEngine::getVsPositionSec() const {
    if (mVsSampleRate <= 0) return 0.0f;
    return static_cast<float>(mVsPlayheadFrames.load() / static_cast<double>(mVsSampleRate));
}

void AudioEngine::setTunerMode(int mode) {
    mTunerMode.store(mode);
    if (mode == 0) mDetectedHz.store(0.0f);
}

void AudioEngine::setReferenceTone(bool active, float freqHz) {
    mRefToneFreq.store(freqHz);
    mRefToneActive.store(active);
}

void AudioEngine::setRecordMatrix(bool recIn, float inVol, bool recVs, float vsVol, bool recClick, float clickVol) {
    mRecInput.store(recIn);
    mRecInputVol.store(inVol);
    mRecVs.store(recVs);
    mRecVsVol.store(vsVol);
    mRecClick.store(recClick);
    mRecClickVol.store(clickVol);
}

void AudioEngine::writeWavHeader(std::ofstream &out, uint32_t sampleRate, uint16_t bitsPerSample, uint32_t dataBytes) {
    if (!out.is_open()) return;
    uint16_t numChannels = 2;
    uint32_t byteRate = sampleRate * numChannels * (bitsPerSample / 8);
    uint16_t blockAlign = numChannels * (bitsPerSample / 8);
    uint32_t chunkSize = 36 + dataBytes;

    out.seekp(0, std::ios::beg);
    out.write("RIFF", 4);
    out.write(reinterpret_cast<const char *>(&chunkSize), 4);
    out.write("WAVE", 4);
    out.write("fmt ", 4);
    uint32_t subchunk1Size = 16;
    uint16_t audioFormat = 1;
    out.write(reinterpret_cast<const char *>(&subchunk1Size), 4);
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

bool AudioEngine::openNewChapterFileLocked() {
    if (mWavFile.is_open()) {
        uint16_t bits = (mRecFormatMode == 0) ? 24 : 16;
        writeWavHeader(mWavFile, static_cast<uint32_t>(mSampleRate.load()), bits, static_cast<uint32_t>(mWavDataBytes));
        mWavFile.close();
    }
    char capBuf[16];
    std::snprintf(capBuf, sizeof(capBuf), "_Cap%02d.wav", mCurrentChapter.load());
    std::string fullPath = mRecDir + "/" + mRecBaseName + capBuf;
    mWavFile.open(fullPath, std::ios::binary | std::ios::trunc);
    if (!mWavFile.is_open()) return false;

    mWavDataBytes = 0;
    mChapterFramesWritten = 0;
    mHeaderFlushCounter = 0;
    uint16_t bits = (mRecFormatMode == 0) ? 24 : 16;
    writeWavHeader(mWavFile, static_cast<uint32_t>(mSampleRate.load()), bits, 0);
    mWavFile.flush();
    return true;
}

bool AudioEngine::startRecording(const std::string &dirPath, const std::string &baseName, int chapterMin, int formatMode) {
    std::lock_guard<std::mutex> lock(mRecMutex);
    mRecDir = dirPath;
    mRecBaseName = baseName;
    mRecChapterMinutes = chapterMin;
    mRecFormatMode = formatMode;
    mCurrentChapter.store(1);

    if (!openNewChapterFileLocked()) return false;
    mIsRecording.store(true);
    return true;
}

void AudioEngine::splitNewChapter() {
    std::lock_guard<std::mutex> lock(mRecMutex);
    if (mIsRecording.load()) {
        mCurrentChapter.fetch_add(1);
        openNewChapterFileLocked();
    }
}

void AudioEngine::stopRecording() {
    std::lock_guard<std::mutex> lock(mRecMutex);
    mIsRecording.store(false);
    if (mWavFile.is_open()) {
        uint16_t bits = (mRecFormatMode == 0) ? 24 : 16;
        writeWavHeader(mWavFile, static_cast<uint32_t>(mSampleRate.load()), bits, static_cast<uint32_t>(mWavDataBytes));
        mWavFile.flush();
        mWavFile.close();
    }
}

float AudioEngine::computePitchHz(const float *buf, int size, int sr, int mode) {
    float rms = 0.0f;
    for (int i = 0; i < size; ++i) rms += buf[i] * buf[i];
    rms = std::sqrt(rms / size);
    if (rms < 0.008f) return 0.0f;

    float minHz = (mode == 2) ? 40.0f : 55.0f;
    float maxHz = (mode == 2) ? 450.0f : 1100.0f;
    int minLag = std::max(16, static_cast<int>(sr / maxHz));
    int maxLag = std::min(size / 2, static_cast<int>(sr / minHz));

    float bestCorr = 0.0f;
    int bestLag = 0;

    for (int lag = minLag; lag <= maxLag; ++lag) {
        float num = 0.0f, den1 = 0.0f, den2 = 0.0f;
        for (int i = 0; i < size - lag; i += 2) {
            float a = buf[i];
            float b = buf[i + lag];
            num += a * b;
            den1 += a * a;
            den2 += b * b;
        }
        float denom = std::sqrt(den1 * den2) + 1e-9f;
        float corr = num / denom;
        if (corr > bestCorr) {
            bestCorr = corr;
            bestLag = lag;
        }
    }

    if (bestCorr < 0.62f || bestLag <= 0) return 0.0f;
    return static_cast<float>(sr) / static_cast<float>(bestLag);
}

DataCallbackResult AudioEngine::processInput(AudioStream *stream, const float *in, int32_t numFrames) {
    int chCount = stream->getChannelCount();
    int sr = mSampleRate.load();

    float trim = mInputTrimLinear.load();
    bool hpfOn = mHpfEnabled.load();
    float hpfCut = mHpfFreq.load();
    float rc = 1.0f / (2.0f * static_cast<float>(M_PI) * hpfCut);
    float dt = 1.0f / static_cast<float>(sr);
    float alpha = rc / (rc + dt);

    bool gateOn = mGateEnabled.load();
    float gateThresh = mGateThreshLinear.load();

    bool compOn = mCompEnabled.load();
    float compThresh = mCompThreshDb.load();
    float compRatio = mCompRatio.load();
    float compMakeup = mCompMakeupLinear.load();

    float blockPeak = 0.0f;
    float maxGr = 0.0f;
    uint64_t wPos = mInWritePos.load(std::memory_order_relaxed);
    int tunerMode = mTunerMode.load();

    for (int i = 0; i < numFrames; ++i) {
        float rawL = in[i * chCount] * trim;
        float rawR = (chCount > 1) ? (in[i * chCount + 1] * trim) : rawL;

        float procL = rawL;
        float procR = rawR;
        if (hpfOn) {
            procL = alpha * (mHpfPrevOutL + rawL - mHpfPrevInL);
            mHpfPrevInL = rawL;
            mHpfPrevOutL = procL;

            procR = alpha * (mHpfPrevOutR + rawR - mHpfPrevInR);
            mHpfPrevInR = rawR;
            mHpfPrevOutR = procR;
        }

        float level = std::max(std::abs(procL), std::abs(procR));
        if (gateOn) {
            float target = (level >= gateThresh) ? 1.0f : 0.0f;
            float coeff = (target > mGateEnv) ? 0.02f : 0.0005f;
            mGateEnv += coeff * (target - mGateEnv);
            procL *= mGateEnv;
            procR *= mGateEnv;
        }

        if (compOn) {
            float envIn = std::max(std::abs(procL), std::abs(procR)) + 1e-7f;
            float inDb = 20.0f * std::log10(envIn);
            float cCoeff = (inDb > mCompEnvDb) ? 0.01f : 0.0008f;
            mCompEnvDb += cCoeff * (inDb - mCompEnvDb);

            float gr = 0.0f;
            if (mCompEnvDb > compThresh) {
                float over = mCompEnvDb - compThresh;
                gr = over * (1.0f - (1.0f / compRatio));
            }
            if (gr > maxGr) maxGr = gr;
            float gainLin = std::pow(10.0f, -gr / 20.0f) * compMakeup;
            procL *= gainLin;
            procR *= gainLin;
        }

        float postPeak = std::max(std::abs(procL), std::abs(procR));
        if (postPeak > blockPeak) blockPeak = postPeak;

        uint64_t idx = wPos % kRingFrames;
        mInRingL[idx] = procL;
        mInRingR[idx] = procR;
        wPos++;

        if (tunerMode != 0) {
            mTunerRing[mTunerWriteIdx] = 0.5f * (procL + procR);
            mTunerWriteIdx = (mTunerWriteIdx + 1) % kTunerBufSize;
            mTunerHopCounter++;
            if (mTunerHopCounter >= 2048) {
                mTunerHopCounter = 0;
                float linearBuf[kTunerBufSize];
                for (int k = 0; k < kTunerBufSize; ++k) {
                    linearBuf[k] = mTunerRing[(mTunerWriteIdx + k) % kTunerBufSize];
                }
                mDetectedHz.store(computePitchHz(linearBuf, kTunerBufSize, sr, tunerMode));
            }
        }
    }

    mInWritePos.store(wPos, std::memory_order_release);
    float peakDb = (blockPeak > 1e-6f) ? (20.0f * std::log10(blockPeak)) : -96.0f;
    mInputPeakDb.store(peakDb);
    mGainReductionDb.store(maxGr);

    return DataCallbackResult::Continue;
}

DataCallbackResult AudioEngine::processOutput(AudioStream *stream, float *out, int32_t numFrames) {
    int chCount = stream->getChannelCount();
    int sr = mSampleRate.load();

    bool clickOn = mClickActive.load();
    bool countInOn = mCountInActive.load();
    float bpm = mBpm.load();
    int beats = std::max(1, mBeatsPerBar.load());
    int den = std::max(1, mTimeSigDen.load());
    int subdiv = std::max(1, mSubdivision.load());
    float clickVol = mClickVolume.load();
    int clickRoute = mClickRoute.load();

    double beatDurationSec = (4.0 / static_cast<double>(den)) * (60.0 / static_cast<double>(bpm));
    double samplesPerSubStep = (beatDurationSec * static_cast<double>(sr)) / static_cast<double>(subdiv);

    double nudge = mNudgeSamplesOffset.exchange(0.0);
    if (nudge != 0.0) {
        mClickSampleCounter += nudge;
        if (mClickSampleCounter < 0.0) mClickSampleCounter = 0.0;
    }

    bool vsPlay = mVsPlaying.load();
    float vsVol = mVsVolume.load();
    float vsSpd = mVsSpeed.load();
    int vsRoute = mVsRoute.load();
    bool vsLoop = mVsLoopEnabled.load();

    bool monMute = mMonitorMute.load();
    float monGain = mMonitorGain.load();

    bool refTone = mRefToneActive.load();
    float refHz = mRefToneFreq.load();

    bool limOn = mLimiterEnabled.load();
    float limCeil = mLimiterCeilingLinear.load();

    bool recOn = mIsRecording.load();
    bool recIn = mRecInput.load();
    float recInVol = mRecInputVol.load();
    bool recVs = mRecVs.load();
    float recVsVol = mRecVsVol.load();
    bool recClick = mRecClick.load();
    float recClickVol = mRecClickVol.load();

    std::vector<float> recScratch;
    if (recOn) recScratch.resize(numFrames * 2, 0.0f);

    uint64_t wPos = mInWritePos.load(std::memory_order_acquire);
    uint64_t rPos = mInReadPos.load(std::memory_order_relaxed);
    if (wPos > rPos + kRingFrames - 512) {
        rPos = wPos - 1024;
    }

    std::unique_lock<std::mutex> vsLock(mVsMutex, std::try_to_lock);
    bool hasVsLock = vsLock.owns_lock() && mVsNumFrames > 1;
    double vsRatio = hasVsLock ? (static_cast<double>(mVsSampleRate) / static_cast<double>(sr)) * static_cast<double>(vsSpd) : 1.0;
    double vsPos = mVsPlayheadFrames.load();

    for (int i = 0; i < numFrames; ++i) {
        float inL = 0.0f, inR = 0.0f;
        if (rPos < wPos) {
            uint64_t idx = rPos % kRingFrames;
            inL = mInRingL[idx];
            inR = mInRingR[idx];
            rPos++;
        }

        float clkSample = 0.0f;
        if (clickOn || countInOn) {
            if (mClickSampleCounter <= 0.0) {
                int beatIdx = (mSubStepCounter / subdiv) % beats;
                bool isMainBeat = (mSubStepCounter % subdiv) == 0;

                if (isMainBeat) {
                    if (countInOn) {
                        if (mCountInBeatsRemaining <= 0) {
                            mCountInActive.store(false);
                            countInOn = false;
                            mVsPlayheadFrames.store(0.0);
                            vsPos = 0.0;
                            mVsPlaying.store(true);
                            vsPlay = true;
                        } else {
                            mCountInBeatsRemaining--;
                        }
                    }
                    mCurrentBeat.store(beatIdx + 1);
                    int accentType = mBeatAccents[beatIdx].load();
                    if (accentType == 2) {
                        mBeepFreq = 1320.0;
                        mBeepAmp = 0.95f;
                        mBeepSamplesLeft = static_cast<int>(sr * 0.045);
                    } else if (accentType == 1) {
                        mBeepFreq = 880.0;
                        mBeepAmp = 0.65f;
                        mBeepSamplesLeft = static_cast<int>(sr * 0.035);
                    } else {
                        mBeepSamplesLeft = 0;
                    }
                } else {
                    mBeepFreq = 660.0;
                    mBeepAmp = 0.35f;
                    mBeepSamplesLeft = static_cast<int>(sr * 0.022);
                }

                mSubStepCounter = (mSubStepCounter + 1) % (beats * subdiv);
                mClickSampleCounter += samplesPerSubStep;
            }
            mClickSampleCounter -= 1.0;

            if (mBeepSamplesLeft > 0) {
                float env = static_cast<float>(mBeepSamplesLeft) / static_cast<float>(sr * 0.045);
                clkSample = static_cast<float>(std::sin(mBeepPhase)) * gBeepAmp * std::min(1.0f, env * 2.0f) * clickVol;
                mBeepPhase += (2.0 * M_PI * mBeepFreq) / static_cast<double>(sr);
                if (mBeepPhase > 2.0 * M_PI) mBeepPhase -= 2.0 * M_PI;
                mBeepSamplesLeft--;
            }
        }

        float vsL = 0.0f, vsR = 0.0f;
        if (vsPlay && hasVsLock) {
            int64_t idx0 = static_cast<int64_t>(vsPos);
            if (idx0 >= 0 && idx0 < mVsNumFrames - 1) {
                float frac = static_cast<float>(vsPos - static_cast<double>(idx0));
                float l0 = mVsBuffer[idx0 * 2];
                float r0 = mVsBuffer[idx0 * 2 + 1];
                float l1 = mVsBuffer[(idx0 + 1) * 2];
                float r1 = mVsBuffer[(idx0 + 1) * 2 + 1];
                vsL = (l0 + frac * (l1 - l0)) * vsVol;
                vsR = (r0 + frac * (r1 - r0)) * vsVol;

                vsPos += vsRatio;
                if (vsLoop) {
                    double loopStartFr = static_cast<double>(mVsLoopStartSec.load()) * mVsSampleRate;
                    double loopEndFr = static_cast<double>(mVsLoopEndSec.load()) * mVsSampleRate;
                    if (loopEndFr > loopStartFr + mVsSampleRate && vsPos >= loopEndFr) {
                        vsPos = loopStartFr;
                    }
                }
                if (vsPos >= static_cast<double>(mVsNumFrames - 1)) {
                    vsPos = 0.0;
                    mVsPlaying.store(false);
                    vsPlay = false;
                }
            } else {
                vsPos = 0.0;
                mVsPlaying.store(false);
                vsPlay = false;
            }
        }

        float toneSample = 0.0f;
        if (refTone && refHz > 20.0f) {
            toneSample = static_cast<float>(std::sin(mRefTonePhase)) * 0.28f;
            mRefTonePhase += (2.0 * M_PI * static_cast<double>(refHz)) / static_cast<double>(sr);
            if (mRefTonePhase > 2.0 * M_PI) mRefTonePhase -= 2.0 * M_PI;
        }

        float outL = toneSample;
        float outR = toneSample;

        if (!monMute && monGain > 0.0f) {
            outL += inL * monGain;
            outR += inR * monGain;
        }
        if (clickRoute == 1 || clickRoute == 3) outL += clkSample;
        if (clickRoute == 2 || clickRoute == 3) outR += clkSample;

        if (vsRoute == 1 || vsRoute == 3) outL += vsL;
        if (vsRoute == 2 || vsRoute == 3) outR += vsR;

        if (limOn) {
            outL = std::clamp(outL, -limCeil, limCeil);
            outR = std::clamp(outR, -limCeil, limCeil);
        }

        out[i * chCount] = outL;
        if (chCount > 1) out[i * chCount + 1] = outR;

        if (recOn) {
            float rMixL = 0.0f, rMixR = 0.0f;
            if (recIn) {
                rMixL += inL * recInVol;
                rMixR += inR * recInVol;
            }
            if (recVs) {
                rMixL += vsL * recVsVol;
                rMixR += vsR * recVsVol;
            }
            if (recClick) {
                rMixL += clkSample * recClickVol;
                rMixR += clkSample * recClickVol;
            }
            recScratch[i * 2] = std::clamp(rMixL, -0.999f, 0.999f);
            recScratch[i * 2 + 1] = std::clamp(rMixR, -0.999f, 0.999f);
        }
    }

    mInReadPos.store(rPos, std::memory_order_release);
    if (hasVsLock) mVsPlayheadFrames.store(vsPos);

    if (recOn) {
        std::lock_guard<std::mutex> recLock(mRecMutex);
        if (mIsRecording.load() && mWavFile.is_open()) {
            if (mRecFormatMode == 0) {
                std::vector<uint8_t> bytes(numFrames * 6);
                for (int i = 0; i < numFrames * 2; ++i) {
                    int32_t s24 = static_cast<int32_t>(recScratch[i] * 8388607.0f);
                    bytes[i * 3] = static_cast<uint8_t>(s24 & 0xFF);
                    bytes[i * 3 + 1] = static_cast<uint8_t>((s24 >> 8) & 0xFF);
                    bytes[i * 3 + 2] = static_cast<uint8_t>((s24 >> 16) & 0xFF);
                }
                mWavFile.write(reinterpret_cast<const char *>(bytes.data()), bytes.size());
                mWavDataBytes += bytes.size();
            } else {
                std::vector<int16_t> samples16(numFrames * 2);
                for (int i = 0; i < numFrames * 2; ++i) {
                    samples16[i] = static_cast<int16_t>(recScratch[i] * 32767.0f);
                }
                size_t byteCount = samples16.size() * sizeof(int16_t);
                mWavFile.write(reinterpret_cast<const char *>(samples16.data()), byteCount);
                mWavDataBytes += byteCount;
            }

            mChapterFramesWritten += numFrames;
            mHeaderFlushCounter += numFrames;

            if (mHeaderFlushCounter >= static_cast<uint64_t>(sr * 2)) {
                mHeaderFlushCounter = 0;
                uint16_t bits = (mRecFormatMode == 0) ? 24 : 16;
                writeWavHeader(mWavFile, static_cast<uint32_t>(sr), bits, static_cast<uint32_t>(mWavDataBytes));
                mWavFile.flush();
            }

            if (mRecChapterMinutes > 0) {
                uint64_t maxFrames = static_cast<uint64_t>(sr) * 60ULL * static_cast<uint64_t>(mRecChapterMinutes);
                if (mChapterFramesWritten >= maxFrames) {
                    mCurrentChapter.fetch_add(1);
                    openNewChapterFileLocked();
                }
            }
        }
    }

    return DataCallbackResult::Continue;
}
