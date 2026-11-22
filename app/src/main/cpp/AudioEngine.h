#ifndef STAGEREAPER_AUDIO_ENGINE_H
#define STAGEREAPER_AUDIO_ENGINE_H

#include <oboe/Oboe.h>
#include <atomic>
#include <vector>
#include <string>
#include <thread>
#include <mutex>
#include <cmath>
#include <cstdint>
#include <cstdio>

struct BiquadFilter {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f, a1 = 0.0f, a2 = 0.0f;
    float z1 = 0.0f, z2 = 0.0f;

    void reset() { z1 = 0.0f; z2 = 0.0f; }

    inline float process(float in) {
        float out = in * b0 + z1;
        z1 = in * b1 + z2 - a1 * out;
        z2 = in * b2 - a2 * out;
        return out;
    }

    void setHighPass(float sampleRate, float freq, float q = 0.707f) {
        if (freq <= 20.0f || sampleRate <= 0.0f) {
            b0 = 1.0f; b1 = 0.0f; b2 = 0.0f; a1 = 0.0f; a2 = 0.0f;
            return;
        }
        float w0 = 2.0f * static_cast<float>(M_PI) * freq / sampleRate;
        float cosW0 = std::cos(w0);
        float alpha = std::sin(w0) / (2.0f * q);
        float a0 = 1.0f + alpha;
        b0 = ((1.0f + cosW0) * 0.5f) / a0;
        b1 = -(1.0f + cosW0) / a0;
        b2 = ((1.0f + cosW0) * 0.5f) / a0;
        a1 = (-2.0f * cosW0) / a0;
        a2 = (1.0f - alpha) / a0;
    }

    void setPeakingEQ(float sampleRate, float freq, float q, float gainDb) {
        if (std::abs(gainDb) < 0.05f || sampleRate <= 0.0f) {
            b0 = 1.0f; b1 = 0.0f; b2 = 0.0f; a1 = 0.0f; a2 = 0.0f;
            return;
        }
        float A = std::pow(10.0f, gainDb / 40.0f);
        float w0 = 2.0f * static_cast<float>(M_PI) * freq / sampleRate;
        float cosW0 = std::cos(w0);
        float alpha = std::sin(w0) / (2.0f * q);
        float a0 = 1.0f + alpha / A;
        b0 = (1.0f + alpha * A) / a0;
        b1 = (-2.0f * cosW0) / a0;
        b2 = (1.0f - alpha * A) / a0;
        a1 = (-2.0f * cosW0) / a0;
        a2 = (1.0f - alpha / A) / a0;
    }
};

class AudioEngine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    bool startEngine(int inDeviceId, bool inEnabled, int outDeviceId, bool outEnabled, bool isOutputUsb);
    void stopEngine();
    bool isRunning() const { return mEngineRunning.load(); }

    // Channel Strip Modular (Tudo com Bypass independente)
    void setInputTrimDb(float db); // <= -59.5f entra em Mudo absoluto (-inf)
    void setPhaseInvert(bool invert);
    void setMonitorInputMute(bool mute);
    void setNoiseGate(bool enabled, float thresholdDb, float releaseMs);
    void setHpf(bool enabled, float freqHz);
    void setEqEnabled(bool enabled);
    void setEqBand(int bandIndex, float freq, float q, float gainDb);
    void setCompressor(bool enabled, float thresholdDb, float ratio, float makeupDb);
    void setOutputLimiter(bool enabled, float ceilingDb);

    // Roteamento, Metrônomo & Relógio Mestre
    void setClickRoute(int route); // 0=Mudo, 1=Só L, 2=Só R, 3=L+R
    void setVsRoute(int route);    // 0=Mudo, 1=Só L, 2=Só R, 3=L+R
    void setMetronome(bool active, float bpm, int beatsPerBar, int subdivision, bool accentFirst, float volume);
    void resetClickPhase();
    void nudgeClickPhaseMs(float deltaMs);
    void setTestTone(int mode); // 0=Off, 1=Test L, 2=Test R

    // Player de VS Nativo C++ (Com reamostragem exata e Count-In por amostra)
    void loadVsTrack(const int16_t* interleavedStereo, int numFrames, int sourceSampleRate);
    void unloadVsTrack();
    void setVsPlayback(bool playing);
    void startVsWithCountIn(); // 1 compasso fechado no Click e dispara VS na amostra 0
    void seekVsSeconds(float seconds);
    void setVsVolume(float volume);
    void setVsSpeed(float speed);
    void setVsLoop(bool enabled, float startSec, float endSec);
    void setVsBeatSync(bool enabled);
    float getVsPositionSec() const;
    float getVsDurationSec() const;
    bool isVsPlaying() const;
    bool isCountInActive() const { return mCountInBeatsRemaining.load() > 0; }

    // Afinador Cromático (0=Off, 1=Cordas, 2=Bateria Hz)
    void setTunerMode(int mode);
    float getDetectedPitchHz() const;

    // Gravador WAV Blindado (formatMode: 0=24bit Estéreo, 1=16bit Estéreo, 2=16bit Mono)
    bool startRecording(const std::string& directory, const std::string& baseName, int chapterMinutes, int formatMode);
    void setRecordMatrix(bool recInput, float inVol, bool recVs, float vsVol, bool recClick, float clickVol);
    void splitNewChapter();
    void stopRecording();

    // Telemetria em tempo real para a UI
    float getInputPeakDb() const { return mInputPeakDb.load(); }
    float getGainReductionDb() const { return mGainReductionDb.load(); }
    int getCurrentChapter() const { return mChapterIndex.load(); }
    int getCurrentBeat() const { return mCurrentBeat.load(); }
    int getDetectedInputChannels() const { return mDetectedInChannels.load(); }
    int getActiveSampleRate() const { return static_cast<int>(mSampleRate); }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    std::shared_ptr<oboe::AudioStream> mInputStream;
    std::shared_ptr<oboe::AudioStream> mOutputStream;

    std::atomic<bool> mEngineRunning{false};
    float mSampleRate = 48000.0f;
    bool mInputEnabled = true;
    bool mOutputEnabled = true;
    std::atomic<int> mDetectedInChannels{1};

    // Ring Buffer Lock-Free Estéreo (Dual-Mono automático se entrada for Mono)
    static constexpr int kRingSize = 16384;
    float mInputRingL[kRingSize] = {0.0f};
    float mInputRingR[kRingSize] = {0.0f};
    std::atomic<int> mRingWrite{0};
    std::atomic<int> mRingRead{0};

    // Parâmetros DSP Atômicos
    std::atomic<float> mInputTrimGain{1.0f}; // 0.0f = Mudo (-inf)
    std::atomic<bool> mPhaseInvert{false};
    std::atomic<bool> mMonitorInputMute{true};

    std::atomic<bool> mGateEnabled{false};
    std::atomic<float> mGateThreshold{0.001f};
    std::atomic<float> mGateReleaseCoeff{0.9995f};
    float mGateEnv = 0.0f;

    std::atomic<bool> mHpfEnabled{true};
    BiquadFilter mHpfFilterL;
    BiquadFilter mHpfFilterR;

    std::atomic<bool> mEqEnabled{false};
    BiquadFilter mEqBandsL[5];
    BiquadFilter mEqBandsR[5];

    std::atomic<bool> mCompEnabled{false};
    std::atomic<float> mCompThresholdDb{-12.0f};
    std::atomic<float> mCompRatio{3.0f};
    std::atomic<float> mCompMakeupGain{1.0f};
    float mCompEnv = 0.0f;

    std::atomic<bool> mLimiterEnabled{true};
    std::atomic<float> mLimiterCeiling{0.89125f}; // -1.0 dBFS

    // Relógio Mestre, Roteamento & Metrônomo
    std::atomic<int> mClickRoute{1};
    std::atomic<int> mVsRoute{2};
    std::atomic<bool> mMetroActive{false};
    std::atomic<float> mMetroBpm{120.0f};
    std::atomic<int> mMetroBeats{4};
    std::atomic<int> mMetroSubdiv{1};
    std::atomic<bool> mMetroAccent{true};
    std::atomic<float> mMetroVolume{0.8f};
    std::atomic<int> mTestToneMode{0};
    std::atomic<int> mCurrentBeat{0};
    std::atomic<bool> mResetClickRequested{false};
    std::atomic<int> mNudgeSamples{0};
    std::atomic<int> mCountInBeatsRemaining{0};

    double mSampleCounter = 0.0;
    int mClickBeepRemaining = 0;
    float mClickBeepFreq = 1000.0f;
    float mClickPhase = 0.0f;
    float mTestTonePhase = 0.0f;

    // VS Track Engine
    mutable std::mutex mVsMutex;
    std::vector<float> mVsBufferL;
    std::vector<float> mVsBufferR;
    double mVsSourceRateRatio = 1.0; // Compensa 44.1kHz -> 48kHz automaticamente
    double mVsPlayhead = 0.0;
    std::atomic<bool> mVsPlaying{false};
    std::atomic<float> mVsVolume{0.85f};
    std::atomic<float> mVsSpeed{1.0f};
    std::atomic<bool> mVsLoopEnabled{false};
    std::atomic<double> mVsLoopStartFrame{0.0};
    std::atomic<double> mVsLoopEndFrame{0.0};
    std::atomic<bool> mVsBeatSync{false};

    // Afinador
    std::atomic<int> mTunerMode{0};
    std::atomic<float> mDetectedPitchHz{0.0f};
    static constexpr int kTunerBufferSize = 2048;
    float mTunerRing[kTunerBufferSize] = {0.0f};
    int mTunerWriteIdx = 0;
    int mTunerDecimateCounter = 0;
    void analyzePitch();

    // Gravador WAV Blindado + Matriz com Volumes Individuais
    std::atomic<bool> mIsRecording{false};
    std::atomic<bool> mSplitRequested{false};
    std::atomic<int> mChapterIndex{1};
    std::atomic<int> mRecFormatMode{1}; // 0=24bit Estéreo, 1=16bit Estéreo, 2=16bit Mono

    std::atomic<bool> mRecordInput{true};
    std::atomic<float> mRecInputVol{1.0f};
    std::atomic<bool> mRecordVs{false};
    std::atomic<float> mRecVsVol{0.70f};
    std::atomic<bool> mRecordClick{false};
    std::atomic<float> mRecClickVol{0.35f};

    std::string mRecDir;
    std::string mRecBaseName;
    uint64_t mMaxFramesPerChapter = 0;
    uint64_t mFramesInCurrentChapter = 0;

    static constexpr int kRecBufferFrames = 65536;
    float mRecRingL[kRecBufferFrames] = {0.0f};
    float mRecRingR[kRecBufferFrames] = {0.0f};
    std::atomic<int> mRecWrite{0};
    std::atomic<int> mRecRead{0};
    std::thread mWriterThread;
    void writerLoop();
    void writeWavHeader(FILE* f, uint32_t dataBytes, int channels, int bitsPerSample);

    std::atomic<float> mInputPeakDb{-96.0f};
    std::atomic<float> mGainReductionDb{0.0f};
};

#endif // STAGEREAPER_AUDIO_ENGINE_H
