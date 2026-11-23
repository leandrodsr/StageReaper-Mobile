#pragma once

#include <oboe/Oboe.h>
#include <atomic>
#include <vector>
#include <string>
#include <mutex>
#include <fstream>
#include <memory>

class AudioEngine {
public:
    static AudioEngine &getInstance();

    bool startEngine(int inDeviceId, bool inEnabled, int outDeviceId, bool outEnabled, bool isOutputUsb);
    void stopEngine();
    bool isEngineRunning() const { return mEngineRunning.load(); }
    int getActiveSampleRate() const { return mSampleRate.load(); }

    // Channel Strip / DSP
    void setInputTrimDb(float db);
    void setMonitorInputMute(bool mute);
    void setMonitorGain(float gain);
    void setHpf(bool enabled, float freqHz);
    void setNoiseGate(bool enabled, float threshDb, float releaseMs);
    void setCompressor(bool enabled, float threshDb, float ratio, float makeupDb);
    void setOutputLimiter(bool enabled, float ceilingDb);

    // Metrônomo, Compassos & Nudge
    void setMetronome(bool active, float bpm, int beatsPerBar, int subdivision, bool accentFirst, float volume);
    void setTimeSignatureDenominator(int denominator);
    void setBeatAccent(int beatIndex, int accentType);
    void nudgeMetronomeMs(float deltaMs);
    void setClickRoute(int route);
    void setVsRoute(int route);

    // Backing Track / VS
    void loadVsTrack(const float *pcmStereo, int numFrames, int sampleRate);
    void setVsPlayback(bool playing);
    void startVsWithCountIn();
    void seekVsSeconds(float sec);
    void setVsVolume(float vol);
    void setVsSpeed(float speed);
    void setVsLoop(bool enabled, float startSec, float endSec);
    float getVsDurationSec() const;
    float getVsPositionSec() const;
    bool isVsPlaying() const { return mVsPlaying.load(); }
    bool isCountInActive() const { return mCountInActive.load(); }

    // Afinador & Diapasão
    void setTunerMode(int mode);
    float getDetectedPitchHz() const { return mDetectedHz.load(); }
    void setReferenceTone(bool active, float freqHz);

    // Gravador WAV Blindado
    void setRecordMatrix(bool recIn, float inVol, bool recVs, float vsVol, bool recClick, float clickVol);
    bool startRecording(const std::string &dirPath, const std::string &baseName, int chapterMin, int formatMode);
    void splitNewChapter();
    void stopRecording();
    int getCurrentChapter() const { return mCurrentChapter.load(); }

    // Telemetria
    float getInputPeakDb() const { return mInputPeakDb.load(); }
    float getGainReductionDb() const { return mGainReductionDb.load(); }
    int getCurrentBeat() const { return mCurrentBeat.load(); }

    // Callbacks Oboe
    oboe::DataCallbackResult processInput(oboe::AudioStream *stream, const float *in, int32_t numFrames);
    oboe::DataCallbackResult processOutput(oboe::AudioStream *stream, float *out, int32_t numFrames);

private:
    AudioEngine();
    bool openNewChapterFileLocked();
    static void writeWavHeader(std::ofstream &out, uint32_t sampleRate, uint16_t bitsPerSample, uint32_t dataBytes);
    static float computePitchHz(const float *buf, int size, int sr, int mode);

    std::shared_ptr<oboe::AudioStream> mOutStream;
    std::shared_ptr<oboe::AudioStream> mInStream;
    std::atomic<bool> mEngineRunning{false};
    std::atomic<int> mSampleRate{48000};

    static constexpr int kRingFrames = 32768;
    float mInRingL[kRingFrames]{};
    float mInRingR[kRingFrames]{};
    std::atomic<uint64_t> mInWritePos{0};
    std::atomic<uint64_t> mInReadPos{0};

    // DSP
    std::atomic<float> mInputTrimLinear{1.0f};
    std::atomic<bool> mMonitorMute{true};
    std::atomic<float> mMonitorGain{0.0f};

    std::atomic<bool> mHpfEnabled{true};
    std::atomic<float> mHpfFreq{80.0f};
    float mHpfPrevInL = 0.0f, mHpfPrevOutL = 0.0f;
    float mHpfPrevInR = 0.0f, mHpfPrevOutR = 0.0f;

    std::atomic<bool> mGateEnabled{false};
    std::atomic<float> mGateThreshLinear{0.005f};
    float mGateEnv = 0.0f;

    std::atomic<bool> mCompEnabled{false};
    std::atomic<float> mCompThreshDb{-16.0f};
    std::atomic<float> mCompRatio{3.0f};
    std::atomic<float> mCompMakeupLinear{1.0f};
    float mCompEnvDb = -96.0f;

    std::atomic<bool> mLimiterEnabled{true};
    std::atomic<float> mLimiterCeilingLinear{0.891f};

    std::atomic<float> mInputPeakDb{-96.0f};
    std::atomic<float> mGainReductionDb{0.0f};

    // Metrônomo
    std::atomic<bool> mClickActive{false};
    std::atomic<float> mBpm{120.0f};
    std::atomic<int> mBeatsPerBar{4};
    std::atomic<int> mTimeSigDen{4};
    std::atomic<int> mSubdivision{1};
    std::atomic<bool> mAccentFirst{true};
    std::atomic<float> mClickVolume{0.85f};
    std::atomic<int> mClickRoute{1};
    std::atomic<int> mVsRoute{2};
    std::atomic<int> mCurrentBeat{1};

    std::atomic<int> mBeatAccents[32];
    std::atomic<double> mNudgeSamplesOffset{0.0};

    double mClickSampleCounter = 0.0;
    int mSubStepCounter = 0;
    int mBeepSamplesLeft = 0;
    double mBeepPhase = 0.0;
    double mBeepFreq = 1000.0;
    float mBeepAmp = 0.0f;

    // VS
    mutable std::mutex mVsMutex;
    std::vector<float> mVsBuffer;
    int64_t mVsNumFrames = 0;
    int mVsSampleRate = 48000;
    std::atomic<bool> mVsPlaying{false};
    std::atomic<double> mVsPlayheadFrames{0.0};
    std::atomic<float> mVsVolume{0.85f};
    std::atomic<float> mVsSpeed{1.0f};
    std::atomic<bool> mVsLoopEnabled{false};
    std::atomic<float> mVsLoopStartSec{0.0f};
    std::atomic<float> mVsLoopEndSec{0.0f};

    std::atomic<bool> mCountInActive{false};
    int mCountInBeatsRemaining = 0;

    // Afinador & Diapasão
    std::atomic<int> mTunerMode{0};
    std::atomic<float> mDetectedHz{0.0f};
    static constexpr int kTunerBufSize = 4096;
    float mTunerRing[kTunerBufSize]{};
    int mTunerWriteIdx = 0;
    int mTunerHopCounter = 0;

    std::atomic<bool> mRefToneActive{false};
    std::atomic<float> mRefToneFreq{440.0f};
    double mRefTonePhase = 0.0;

    // Gravação
    std::mutex mRecMutex;
    std::atomic<bool> mIsRecording{false};
    std::atomic<bool> mRecInput{true};
    std::atomic<float> mRecInputVol{1.0f};
    std::atomic<bool> mRecVs{false};
    std::atomic<float> mRecVsVol{0.75f};
    std::atomic<bool> mRecClick{false};
    std::atomic<float> mRecClickVol{0.35f};

    std::string mRecDir;
    std::string mRecBaseName;
    int mRecChapterMinutes = 30;
    int mRecFormatMode = 0;
    std::atomic<int> mCurrentChapter{1};
    std::ofstream mWavFile;
    uint64_t mWavDataBytes = 0;
    uint64_t mChapterFramesWritten = 0;
    uint64_t mHeaderFlushCounter = 0;
};
