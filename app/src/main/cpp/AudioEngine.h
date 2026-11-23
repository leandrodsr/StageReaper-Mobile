#ifndef STAGEREAPER_AUDIO_ENGINE_H
#define STAGEREAPER_AUDIO_ENGINE_H

#include <oboe/Oboe.h>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <mutex>
#include <vector>

class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    // Ciclo de vida do motor
    bool startEngine(bool enableInput, bool enableOutput);
    void stopEngine();
    void restartOnDeviceChange();

    // Chaves rápidas IN / OUT e estado real do hardware
    void setInputEnabled(bool enabled);
    void setOutputEnabled(bool enabled);
    bool isInputEnabled() const { return mInputEnabled.load(); }
    bool isOutputEnabled() const { return mOutputEnabled.load(); }
    bool isOutputStreamActive() const;
    bool isInputStreamActive() const;

    // Metrônomo (Click)
    void setMetronomePlaying(bool playing);
    void setBpm(float bpm);
    void setTimeSignature(int numerator, int denominator);
    void setClickVolume(float volume);
    void setClickRouting(int mode); // 0=L+R, 1=L, 2=R, 3=MUDO
    int getCurrentBeat() const { return mCurrentBeat.load(); }
    bool isMetronomePlaying() const { return mMetronomePlaying.load(); }

    // Backing Track / VS (recebe PCM 48 kHz Estéreo e adapta à saída real)
    void loadVsTrack(const int16_t* pcmData, int numFrames, int channels);
    void unloadVsTrack();
    void setVsPlaying(bool playing);
    void seekVs(float positionSec);
    void setVsVolume(float volume);
    void setVsRouting(int mode); // 0=L+R, 1=L, 2=R, 3=MUDO
    void setVsPlaybackRate(float rate);
    void setVsLoop(bool enabled, float startSec, float endSec);
    float getVsPositionSec() const;
    float getVsDurationSec() const;
    bool isVsPlaying() const { return mVsPlaying.load(); }

    // Master Saída
    void setMasterVolume(float volume);

    // Cadeia de Entrada (exclusiva para VU, Afinador e Gravação)
    void setInputGainDb(float gainDb);
    void setEqBandsDb(float lowDb, float midDb, float highDb);
    void setDynamics(bool hpfEnabled, bool gateEnabled, bool compEnabled, bool limiterEnabled);

    // Telemetria e Diapasão
    float getInputLevelDb() const { return mInputLevelDb.load(); }
    float getCompressorGrDb() const { return mCompGrDb.load(); }
    float getDetectedPitchHz() const { return mDetectedPitchHz.load(); }
    int getOutputSampleRate() const { return mOutputSampleRate; }
    int getInputSampleRate() const { return mInputSampleRate; }
    int getInputChannelCount() const { return mInputChannels; }
    void playReferenceTone(float freqHz, float durationSec);

    // Gravador WAV (Lock-Free Ring Buffer)
    void startRecording(bool includeVs, bool includeClick, bool stereo);
    void stopRecording();
    bool isRecording() const { return mIsRecording.load(); }
    int drainRecordingBuffer(int16_t* outBuffer, int maxSamples);

    // Callbacks Oboe
    oboe::DataCallbackResult onAudioReady(
            oboe::AudioStream* audioStream,
            void* audioData,
            int32_t numFrames) override;

    void onErrorAfterClose(
            oboe::AudioStream* audioStream,
            oboe::Result error) override;

private:
    bool openOutputStream();
    bool openInputStream();
    void closeInputStream();

    void processInputBlock(const float* inData, int numFrames, int channels);
    void updateEqCoefficients();
    float detectPitchYin(const float* buffer, int size, int sampleRate);

    std::shared_ptr<oboe::AudioStream> mOutStream;
    std::shared_ptr<oboe::AudioStream> mInStream;
    std::mutex mStreamMutex;

    int mOutputSampleRate = 48000;
    int mInputSampleRate = 48000;
    int mInputChannels = 1;

    std::atomic<bool> mInputEnabled{true};
    std::atomic<bool> mOutputEnabled{true};

    // Estado do Metrônomo
    std::atomic<bool> mMetronomePlaying{false};
    std::atomic<float> mBpm{120.0f};
    std::atomic<int> mTimeSigNum{4};
    std::atomic<int> mTimeSigDen{4};
    std::atomic<float> mClickVolume{0.85f};
    std::atomic<int> mClickRouting{0}; // Padrão L+R para ouvir direto no S25 ou fone
    std::atomic<int> mCurrentBeat{0};
    double mSamplesUntilNextBeat = 0.0;
    int mClickEnvSamples = 0;
    double mClickPhase = 0.0;
    bool mIsAccentBeat = true;

    // Estado do VS (armazenado originalmente em 48 kHz estéreo)
    std::vector<float> mVsRaw48kL;
    std::vector<float> mVsRaw48kR;
    std::mutex mVsMutex;
    std::atomic<bool> mVsPlaying{false};
    std::atomic<double> mVsReadPos48k{0.0};
    std::atomic<float> mVsVolume{0.85f};
    std::atomic<int> mVsRouting{0}; // Padrão L+R
    std::atomic<float> mVsRate{1.0f};
    std::atomic<bool> mVsLoopEnabled{false};
    std::atomic<float> mVsLoopStartSec{0.0f};
    std::atomic<float> mVsLoopEndSec{0.0f};

    // Master e Diapasão
    std::atomic<float> mMasterVolume{1.0f};
    std::atomic<float> mRefToneFreq{0.0f};
    std::atomic<int> mRefToneSamplesLeft{0};
    double mRefTonePhase = 0.0;

    // DSP da Entrada
    std::atomic<float> mInputGainLinear{1.0f};
    std::atomic<float> mEqLowDb{0.0f};
    std::atomic<float> mEqMidDb{0.0f};
    std::atomic<float> mEqHighDb{0.0f};
    std::atomic<bool> mEqDirty{true};

    std::atomic<bool> mHpfEnabled{false};
    std::atomic<bool> mGateEnabled{false};
    std::atomic<bool> mCompEnabled{false};
    std::atomic<bool> mLimiterEnabled{true};

    float mHpfPrevIn = 0.0f, mHpfPrevOut = 0.0f;
    float mLowB0 = 1.0f, mLowB1 = 0.0f, mLowB2 = 0.0f, mLowA1 = 0.0f, mLowA2 = 0.0f;
    float mMidB0 = 1.0f, mMidB1 = 0.0f, mMidB2 = 0.0f, mMidA1 = 0.0f, mMidA2 = 0.0f;
    float mHighB0 = 1.0f, mHighB1 = 0.0f, mHighB2 = 0.0f, mHighA1 = 0.0f, mHighA2 = 0.0f;
    float mLowZ1 = 0.0f, mLowZ2 = 0.0f;
    float mMidZ1 = 0.0f, mMidZ2 = 0.0f;
    float mHighZ1 = 0.0f, mHighZ2 = 0.0f;
    float mCompEnv = 0.0f;

    // Medidores e Afinador (buffers pré-alocados)
    std::atomic<float> mInputLevelDb{-96.0f};
    std::atomic<float> mCompGrDb{0.0f};
    std::atomic<float> mDetectedPitchHz{0.0f};
    std::vector<float> mPitchWindow;
    std::vector<float> mYinDiffBuffer;
    int mPitchWriteIdx = 0;

    // Buffer circular de gravação
    static constexpr size_t kRecRingCapacity = 48000 * 2 * 4;
    std::vector<int16_t> mRecRing;
    std::atomic<size_t> mRecWriteIndex{0};
    std::atomic<size_t> mRecReadIndex{0};
    std::atomic<bool> mIsRecording{false};
    std::atomic<bool> mRecIncludeVs{true};
    std::atomic<bool> mRecIncludeClick{false};
    std::atomic<bool> mRecStereo{true};

    // Buffer pré-alocado para soma opcional de VS/Click na gravação
    static constexpr int kMaxFramesBuffer = 8192;
    std::vector<float> mLastOutL;
    std::vector<float> mLastOutR;
};

#endif // STAGEREAPER_AUDIO_ENGINE_H
