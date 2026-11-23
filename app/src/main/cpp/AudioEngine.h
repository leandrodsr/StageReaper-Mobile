#pragma once

#include <oboe/Oboe.h>
#include <atomic>
#include <cstdint>
#include <fstream>
#include <mutex>
#include <string>
#include <vector>

struct BiquadState {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f;
    float a1 = 0.0f, a2 = 0.0f;
    float z1L = 0.0f, z2L = 0.0f;
    float z1R = 0.0f, z2R = 0.0f;

    void reset() {
        z1L = z2L = z1R = z2R = 0.0f;
    }

    inline float processL(float in) {
        float out = in * b0 + z1L;
        z1L = in * b1 + z2L - a1 * out;
        z2L = in * b2 - a2 * out;
        return out;
    }

    inline float processR(float in) {
        float out = in * b0 + z1R;
        z1R = in * b1 + z2R - a1 * out;
        z2R = in * b2 - a2 * out;
        return out;
    }
};

class AudioEngine {
public:
    static AudioEngine &getInstance();

    // Ciclo de vida & Hardware
    bool startEngine(int inDeviceId, bool inEnabled, int outDeviceId, bool outEnabled, bool isOutputUsb);
    void stopEngine();
    bool isEngineRunning() const { return mEngineRunning.load(); }
    int getActiveSampleRate() const { return mSampleRate.load(); }
    float getEstimatedLatencyMs() const { return mEstimatedLatencyMs.load(); }
    int getDetectedInputChannels() const { return mDetectedInputChannels.load(); }

    // Entrada, Joyo Momix Mono & Monitoramento
    void setMonoInputMirror(bool mirrorLtoBoth);
    void setInputTrimDb(float db);
    void setMonitorInputMute(bool mute);
    void setMonitorGain(float gain);
    void setMasterVolume(float gain);
    void setPanicMute(bool panicMute);

    // Channel Strip (HPF, EQ 3 Bandas, Gate, Compressor, Limiter)
    void setHpf(bool enabled, float freqHz);
    void setEq3Band(bool enabled, float lowDb, float midDb, float highDb);
    void setNoiseGate(bool enabled, float threshDb, float releaseMs);
    void setCompressor(bool enabled, float threshDb, float ratio, float makeupDb);
    void setOutputLimiter(bool enabled, float ceilingDb);

    // Metrônomo Mestre & Alinhamento
    void setMetronome(bool active, float bpm, int beatsPerBar, int subdivision, bool accentFirst, float volume);
    void setTimeSignatureDenominator(int denominator);
    void setBeatAccent(int beatIndex, int accentType);
    void alignBeatOneNow();
    void nudgeMetronomeMs(float deltaMs);
    void setClickRoute(int route); // 0=Mudo, 1=L, 2=R, 3=L+R

    // Backing Track / VS
    void setVsRoute(int route); // 0=Mudo, 1=L, 2=R, 3=L+R
    void loadVsTrack(const float *pcmStereo, int numFrames, int sampleRate);
    void unloadVsTrack();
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

    // Afinador & Diapasão Reforçado
    void setTunerMode(int mode); // 0=Off, 1=Cordas, 2=Bateria
    float getDetectedPitchHz() const { return mDetectedHz.load(); }
    void setReferenceTone(bool active, float freqHz);

    // Gravação WAV (0=24-bit Estéreo, 1=16-bit Estéreo, 2=16-bit Mono)
    void setRecordMatrix(bool recIn, float inVol, bool recVs, float vsVol, bool recClick, float clickVol);
    bool startRecording(const std::string &dirPath, const std::string &baseName, int chapterMin, int formatMode);
    void splitNewChapter();
    void stopRecording();
    int getCurrentChapter() const { return mCurrentChapter.load(); }
    bool isRecording() const { return mIsRecording.load(); }

    // Telemetria & Sensor Vocal
    float getInputPeakDb() const { return mInputPeakDb.load(); }
    float getGainReductionDb() const { return mGainReductionDb.load(); }
    int getCurrentBeat() const { return mCurrentBeat.load(); }
    float getVocalActivityLevel() const { return mVocalActivityLevel.load(); }

    // Callbacks internos Oboe
    oboe::DataCallbackResult processInput(oboe::AudioStream *stream, const float *in, int32_t numFrames);
    oboe::DataCallbackResult processOutput(oboe::AudioStream *stream, float *out, int32_t numFrames);

private:
    AudioEngine();
    ~AudioEngine() = default;
    AudioEngine(const AudioEngine &) = delete;
    AudioEngine &operator=(const AudioEngine &) = delete;

    void updateEqCoefficientsLocked();
    void writeWavHeader(std::ofstream &out, uint32_t sampleRate, uint16_t numChannels, uint16_t bitsPerSample, uint32_t dataBytes);
    bool openNewChapterFileLocked();
    static float computePitchHz(const float *buf, int size, int sr, int mode);

    std::shared_ptr<oboe::AudioStream> mInStream;
    std::shared_ptr<oboe::AudioStream> mOutStream;

    std::atomic<bool> mEngineRunning{false};
    std::atomic<int> mSampleRate{48000};
    std::atomic<float> mEstimatedLatencyMs{12.0f};
    std::atomic<int> mDetectedInputChannels{1};
    std::atomic<int> mInputLatencyFrames{0};

    // Controles de Nível & Roteamento
    std::atomic<bool> mMonoInputMirror{true};
    std::atomic<float> mInputTrimLinear{1.0f};
    std::atomic<bool> mMonitorMute{true};
    std::atomic<float> mMonitorGain{0.75f};
    std::atomic<float> mMasterVolume{1.0f};
    std::atomic<bool> mPanicMute{false};

    // HPF & EQ 3 Bandas
    std::atomic<bool> mHpfEnabled{false};
    std::atomic<float> mHpfFreq{60.0f};
    float mHpfPrevInL = 0.0f, mHpfPrevOutL = 0.0f;
    float mHpfPrevInR = 0.0f, mHpfPrevOutR = 0.0f;

    std::atomic<bool> mEqEnabled{true};
    std::atomic<float> mEqLowDb{0.0f};
    std::atomic<float> mEqMidDb{0.0f};
    std::atomic<float> mEqHighDb{0.0f};
    std::atomic<bool> mEqDirty{true};
    BiquadState mLowShelf;
    BiquadState mMidPeak;
    BiquadState mHighShelf;

    // Gate, Compressor & Limiter
    std::atomic<bool> mGateEnabled{false};
    std::atomic<float> mGateThreshLinear{0.0056f};
    float mGateEnv = 0.0f;

    std::atomic<bool> mCompEnabled{false};
    std::atomic<float> mCompThreshDb{-16.0f};
    std::atomic<float> mCompRatio{3.0f};
    std::atomic<float> mCompMakeupLinear{1.0f};
    float mCompEnvDb = -96.0f;

    std::atomic<bool> mLimiterEnabled{true};
    std::atomic<float> mLimiterCeilingLinear{0.891f};

    // Ring Buffer Lock-Free (Input -> Output)
    static constexpr uint64_t kRingFrames = 32768;
    float mInRingL[kRingFrames]{};
    float mInRingR[kRingFrames]{};
    std::atomic<uint64_t> mInWritePos{0};
    std::atomic<uint64_t> mInReadPos{0};

    // Metrônomo
    std::atomic<bool> mClickActive{false};
    std::atomic<float> mBpm{120.0f};
    std::atomic<int> mBeatsPerBar{4};
    std::atomic<int> mTimeSigDen{4};
    std::atomic<int> mSubdivision{1};
    std::atomic<bool> mAccentFirst{true};
    std::atomic<float> mClickVolume{0.85f};
    std::atomic<int> mClickRoute{3};
    std::atomic<int> mCurrentBeat{1};
    std::atomic<int> mBeatAccents[32]{};
    std::atomic<bool> mAlignBeatOnePending{false};
    std::atomic<double> mNudgeSamplesOffset{0.0};

    double mClickSampleCounter = 0.0;
    int mSubStepCounter = 0;
    double mBeepPhase = 0.0;
    double mBeepFreq = 880.0;
    float mBeepAmp = 0.0f;
    int mBeepSamplesLeft = 0;

    // VS Track
    mutable std::mutex mVsMutex;
    std::vector<float> mVsBuffer;
    int mVsNumFrames = 0;
    int mVsSampleRate = 48000;
    std::atomic<double> mVsPlayheadFrames{0.0};
    std::atomic<bool> mVsPlaying{false};
    std::atomic<bool> mCountInActive{false};
    int mCountInBeatsRemaining = 0;
    std::atomic<float> mVsVolume{0.85f};
    std::atomic<float> mVsSpeed{1.0f};
    std::atomic<int> mVsRoute{3};
    std::atomic<bool> mVsLoopEnabled{false};
    std::atomic<float> mVsLoopStartSec{0.0f};
    std::atomic<float> mVsLoopEndSec{0.0f};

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

    // Gravação WAV
    std::mutex mRecMutex;
    std::ofstream mWavFile;
    std::string mRecDir;
    std::string mRecBaseName;
    int mRecChapterMinutes = 30;
    int mRecFormatMode = 0; // 0=24-bit Stereo, 1=16-bit Stereo, 2=16-bit Mono
    std::atomic<bool> mIsRecording{false};
    std::atomic<int> mCurrentChapter{1};
    uint64_t mWavDataBytes = 0;
    uint64_t mChapterFramesWritten = 0;
    uint64_t mHeaderFlushCounter = 0;

    std::atomic<bool> mRecInput{true};
    std::atomic<float> mRecInputVol{1.0f};
    std::atomic<bool> mRecVs{false};
    std::atomic<float> mRecVsVol{0.75f};
    std::atomic<bool> mRecClick{false};
    std::atomic<float> mRecClickVol{0.35f};

    // Telemetria & Sensor Vocal
    std::atomic<float> mInputPeakDb{-96.0f};
    std::atomic<float> mGainReductionDb{0.0f};
    std::atomic<float> mVocalActivityLevel{0.0f};
    float mVocalBandLp = 0.0f;
    float mVocalBandHp = 0.0f;
};
