#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <condition_variable>
#include <string>
#include <thread>
#include <vector>
#include <oboe/Oboe.h>
#include "SmartBeatFlywheel.hpp"

class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    static constexpr int ROUTE_MUTE = 0;
    static constexpr int ROUTE_L = 1;
    static constexpr int ROUTE_R = 2;
    static constexpr int ROUTE_LR = 3;

    // Fontes do Auto-Sync do Metrônomo. AUTO nunca escolhe o microfone automaticamente.
    static constexpr int SYNC_SRC_AUTO = 0;   // Fonte automática restrita ao VS importado
    static constexpr int SYNC_SRC_VS = 1;     // Exclusivamente o VS importado
    static constexpr int SYNC_SRC_INPUT = 2;  // Entrada ao vivo, somente por escolha explícita

    // Foco de frequência do detector
    static constexpr int SYNC_BAND_FULL = 0;  // Full Mix (Graves + Médios + Agudos)
    static constexpr int SYNC_BAND_LOW = 1;   // Graves (40-150 Hz - Bumbo / Baixo)
    static constexpr int SYNC_BAND_MID = 2;   // Médios (250 Hz - 1.5 kHz - Caixa / Base)
    static constexpr int SYNC_BAND_HIGH = 3;  // Agudos (3-8 kHz - Pratos / Ataque)

    AudioEngine();
    ~AudioEngine() override;

    bool startEngine(bool enableInput, bool enableOutput);
    void stopEngine();
    void restartOnDeviceChange();

    void setInputEnabled(bool enabled);
    void setOutputEnabled(bool enabled);
    bool isInputEnabled() const { return mInputEnabled.load(); }
    bool isOutputEnabled() const { return mOutputEnabled.load(); }
    bool isOutputStreamActive() const;
    bool isInputStreamActive() const;

    // Metrônomo e Auto-Sync Multi-Banda Estabilizado
    void setMetronomePlaying(bool playing);
    void setBpm(float bpm);
    void setManualBpm(float bpm);
    void setAutoSyncBpmEnabled(bool enabled);
    bool isAutoSyncBpmEnabled() const { return mAutoSyncBpmEnabled.load(); }
    void setAutoSyncSource(int sourceMode);
    int getAutoSyncSource() const { return mAutoSyncSource.load(); }
    void setAutoSyncBandMode(int bandMode);
    int getAutoSyncBandMode() const { return mAutoSyncBandMode.load(); }
    void setAutoSyncSensitivity(float sensitivity);
    float getAutoSyncSensitivity() const { return mAutoSyncSensitivity.load(); }
    float getBpm() const { return mBpm.load(); }
    float getDetectedBpm() const { return mDetectedBpm.load(); }
    int getDetectedSubdivision() const { return mDetectedSubdivision.load(); }
    int getDetectedTimeSigNumerator() const { return mDetectedTimeSigNumerator.load(); }
    int getDetectedTimeSigDenominator() const { return mDetectedTimeSigDenominator.load(); }
    int getCurrentBarNumber() const { return mCurrentBarNumber.load(); }
    bool hasBeatMapMeterChanges() const { return mMapHasMeterChanges.load(); }
    bool hasBeatMapSubdivisionChanges() const { return mMapHasSubdivisionChanges.load(); }
    bool isBeatMapConfidenceHigh() const { return mMapRhythmicConfidenceHigh.load(); }
    bool isDetectedTernaryGroup() const { return mDetectedTernaryGroup.load(); }
    int getDetectedBeatCounter() const { return mDetectedBeatCounter.load(); }
    void resetBeatDetector();

    void startCountIn(int bars, bool startVsAfter, bool keepClickAfter);
    bool isCountingIn() const { return mCountInBeatsRemaining.load() > 0; }
    int getCountInBeatsRemaining() const { return mCountInBeatsRemaining.load(); }

    void setTimeSignature(int numerator, int denominator);
    void setManualTimeSignature(int numerator, int denominator);
    int getTimeSigNumerator() const { return mTimeSigNumerator.load(); }
    int getTimeSigDenominator() const { return mTimeSigDenominator.load(); }
    void setSubdivision(int subdivision);
    void setManualSubdivision(int subdivision);
    int getSubdivision() const { return mSubdivision.load(); }
    void clearManualRhythmOverrides();
    void setAccentFirstBeat(bool enabled);
    void setClickVolume(float volume);
    void setClickRouting(int mode);
    int getCurrentBeat() const { return mCurrentBeat.load(); }
    bool isMetronomePlaying() const { return mMetronomePlaying.load(); }
    bool isAccentFirstBeat() const { return mAccentFirstBeat.load(); }

    // Backing Track / VS (PCM 16-bit interleaved) e Cache .beatmap.json
    void loadVsTrack(const int16_t* interleavedData, int numFrames, int channels);
    void unloadVsTrack();
    void setVsPlaying(bool playing);
    void seekVs(float positionSec);
    void setVsVolume(float volume);
    void setVsRouting(int mode);
    void setVsPlaybackRate(float rate);
    void setVsLoop(bool enabled, float startSec, float endSec);
    float getVsPositionSec() const;
    float getVsDurationSec() const;
    bool isVsPlaying() const { return mVsPlaying.load(); }
    bool isVsBeatMapReady() const { return mActiveBeatMap.load(std::memory_order_acquire) != nullptr; }
    std::string exportVsBeatMapJson() const;
    bool importVsBeatMapJson(const std::string& jsonStr);

    // Master, Monitoração Direta e DSP da Entrada
    void setMasterVolume(float volume);
    void setInputMonitorEnabled(bool enabled);
    bool isInputMonitorEnabled() const { return mInputMonitorEnabled.load(); }
    void setInputMonitorVolume(float volume);
    float getInputMonitorVolume() const { return mInputMonitorVolume.load(); }
    void setInputGainDb(float gainDb);
    void setEqBandsDb(float lowDb, float midDb, float highDb);
    void setDynamics(bool hpfEnabled, bool gateEnabled, bool compEnabled, bool limiterEnabled);
    void setGateThresholdDb(float thresholdDb);
    float getGateThresholdDb() const { return mGateThresholdDb.load(); }

    // Telemetria e Afinador
    float getInputLevelDb() const { return mInputLevelDb.load(); }
    float getCompressorGrDb() const { return mCompressorGrDb.load(); }
    float getDetectedPitchHz() const { return mDetectedPitchHz.load(); }
    int getOutputSampleRate() const { return mOutputSampleRate.load(); }
    int getInputSampleRate() const { return mInputSampleRate.load(); }
    int getInputChannelCount() const { return mInputChannelCount.load(); }

    // Tom de Referência e Vinheta Rock de Abertura
    void playReferenceTone(float freqHz, float durationSec);
    void playStartupRockRiff();

    // Gravação WAV Lock-Free (Matriz 3 Fontes Independentes: Entrada / VS / Click)
    void startRecording(bool includeInput, bool includeVs, bool includeClick, bool stereo);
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
    // Mapa imutável depois de publicado. Os frames estão na linha do tempo original do VS (48 kHz).
    struct BeatMap {
        float bpm = 0.0f;
        int suggestedSubdivision = 1;
        int primaryTimeSigNumerator = 4;
        int primaryTimeSigDenominator = 4;
        bool hasMeterChanges = false;
        bool hasSubdivisionChanges = false;
        bool rhythmicConfidenceHigh = true;
        bool ternaryGroup = false;

        std::vector<double> beatFrames;
        std::vector<float> localBpms;
        std::vector<int> barNumbers;
        std::vector<int> beatInBars;
        std::vector<int> timeSigNumerators;
        std::vector<int> timeSigDenominators;
        std::vector<int> localSubdivisions;
    };

    struct BiquadState {
        float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f, a1 = 0.0f, a2 = 0.0f;
        float z1 = 0.0f, z2 = 0.0f;
        float process(float in) {
            float out = b0 * in + z1;
            z1 = b1 * in - a1 * out + z2;
            z2 = b2 * in - a2 * out;
            return out;
        }
        void reset() { z1 = z2 = 0.0f; }
    };

    bool openOutputStream();
    bool openInputStream();
    void closeOutputStream();
    void closeInputStream();

    void alignClickToVsPosition(double vsFrame48k);
    void renderOutputFrames(float* outStereo, int32_t numFrames);
    void processInputFrames(const int16_t* inData, int32_t numFrames, int32_t channelCount);
    void updateBiquadCoefficients();
    void updateDetectorFilters(float sampleRate);
    void feedBeatDetectorSample(float monoSample, float sampleRate, bool isVsSource);
    void evaluateOnsetTempo();
    void beatAnalysisLoop();
    void analyzeVsBeatMap(const std::vector<int16_t>& pcm, int channels, uint64_t generation);
    std::unique_ptr<BeatMap> buildBeatMapFromVsMap(const stagereaper::VsBeatMap& vsMap) const;
    void publishBeatMap(std::unique_ptr<BeatMap> map, bool applyImmediately);
    void pushRecordSamples(const int16_t* samples, int count);
    void pushOutBusFrame(float left, float right);
    bool popOutBusFrame(float& outLeft, float& outRight);
    void pushMonitorFrame(float left, float right);
    bool popMonitorFrame(float& outLeft, float& outRight);

    std::mutex mStreamLock;
    std::shared_ptr<oboe::AudioStream> mOutputStream;
    std::shared_ptr<oboe::AudioStream> mInputStream;

    std::atomic<bool> mInputEnabled{false};
    std::atomic<bool> mOutputEnabled{true};
    std::atomic<int> mOutputSampleRate{48000};
    std::atomic<int> mInputSampleRate{48000};
    std::atomic<int> mInputChannelCount{2};

    // Metrônomo e Telemetria Rítmica Dinâmica
    std::atomic<bool> mMetronomePlaying{false};
    std::atomic<bool> mAutoSyncBpmEnabled{false};
    std::atomic<int> mAutoSyncSource{SYNC_SRC_VS};
    std::atomic<int> mAutoSyncBandMode{SYNC_BAND_FULL};
    std::atomic<float> mAutoSyncSensitivity{0.55f};
    std::atomic<float> mBpm{120.0f};
    std::atomic<float> mDetectedBpm{0.0f};
    std::atomic<int> mDetectedSubdivision{1};
    std::atomic<int> mDetectedTimeSigNumerator{4};
    std::atomic<int> mDetectedTimeSigDenominator{4};
    std::atomic<int> mCurrentBarNumber{1};
    std::atomic<bool> mMapHasMeterChanges{false};
    std::atomic<bool> mMapHasSubdivisionChanges{false};
    std::atomic<bool> mMapRhythmicConfidenceHigh{true};
    std::atomic<bool> mDetectedTernaryGroup{false};
    std::atomic<int> mDetectedBeatCounter{0};
    std::atomic<int> mTimeSigNumerator{4};
    std::atomic<int> mTimeSigDenominator{4};
    std::atomic<int> mSubdivision{1}; // 1=Semínima, 2=Colcheia, 3=Tercina, 4=Semicolcheia
    std::atomic<bool> mUserTimeSigOverride{false};
    std::atomic<bool> mUserSubdivOverride{false};
    std::atomic<bool> mAccentFirstBeat{true};
    std::atomic<float> mClickVolume{0.85f};
    std::atomic<int> mClickRouting{ROUTE_LR};
    std::atomic<int> mCurrentBeat{0};
    std::atomic<int> mCountInBeatsRemaining{0};
    std::atomic<bool> mStartVsAfterCountIn{false};
    std::atomic<bool> mKeepClickAfterCountIn{true};
    std::atomic<double> mCountInPrerollTargetFrame{0.0};
    std::atomic<bool> mCountInPrerollActive{false};

    // Acumulador contínuo em amostras de saída para manter pulso estável sem engasgos/lags
    double mClickSampleCounter = 0.0;
    int mClickSubCounter = 0;
    int mClickBeepRemaining = 0;
    int mClickBeepTotal = 1;
    float mClickPhase = 0.0f;
    float mClickFreq = 1000.0f;

    // Motor Híbrido SmartBeatFlywheel (Volante de Inércia + Viterbi + Janela Gaussiana)
    stagereaper::SmartBeatFlywheel mFlywheel;
    std::atomic<int64_t> mPendingPhaseNudgeSamples{0};

    // Detector Multi-Banda de BPM Estabilizado (Histórico longo + trava anti-tranco)
    static constexpr int kMaxOnsetHistory = 32;
    BiquadState mDetLowBpf;
    BiquadState mDetMidBpf;
    BiquadState mDetHighBpf;
    float mDetFilterSampleRate = 0.0f;
    double mDetClockSec = 0.0;
    int mDetHopCounter = 0;
    float mDetLowSqAccum = 0.0f;
    float mDetMidSqAccum = 0.0f;
    float mDetHighSqAccum = 0.0f;
    float mDetLowMean = 0.0f;
    float mDetMidMean = 0.0f;
    float mDetHighMean = 0.0f;
    float mDetPrevFlux = 0.0f;
    float mDetFluxThreshold = 0.02f;
    double mDetLastOnsetSec = -10.0;
    double mOnsetTimesSec[kMaxOnsetHistory]{};
    float mOnsetWeights[kMaxOnsetHistory]{};
    int mOnsetCount = 0;
    int mOnsetWriteIdx = 0;
    float mCandidateBpm = 0.0f;
    int mCandidateStableHits = 0;

    // Análise offline do VS: o worker nunca executa dentro do callback de áudio.
    std::mutex mBeatAnalysisMutex;
    std::condition_variable mBeatAnalysisCv;
    std::thread mBeatAnalysisThread;
    bool mStopBeatAnalysis = false;
    bool mBeatAnalysisPending = false;
    std::shared_ptr<const std::vector<int16_t>> mBeatAnalysisPcm;
    int mBeatAnalysisChannels = 2;
    uint64_t mBeatAnalysisGeneration = 0;
    std::vector<std::unique_ptr<BeatMap>> mBeatMapVersions;
    std::atomic<const BeatMap*> mActiveBeatMap{nullptr};
    std::atomic<int> mNextBeatMapIndex{0};
    std::atomic<int> mMapSubdivisionTick{0};

    // Backing Track / VS
    std::mutex mVsLock;
    std::shared_ptr<const std::vector<int16_t>> mVsBuffer;
    int mVsChannels = 2;
    int mVsTotalFrames = 0;
    std::atomic<bool> mVsPlaying{false};
    std::atomic<double> mVsPlayheadFrame{0.0};
    std::atomic<float> mVsVolume{0.85f};
    std::atomic<int> mVsRouting{ROUTE_LR};
    std::atomic<float> mVsPlaybackRate{1.0f};
    std::atomic<bool> mVsLoopEnabled{false};
    std::atomic<float> mVsLoopStartSec{0.0f};
    std::atomic<float> mVsLoopEndSec{0.0f};

    // Tom de Referência do Afinador & Vinheta Rock
    std::atomic<int> mRefToneSamplesRemaining{0};
    std::atomic<float> mRefToneFreq{440.0f};
    float mRefTonePhase = 0.0f;

    std::atomic<int> mStartupRiffSamplesRemaining{0};
    int mStartupRiffTotalSamples = 1;
    float mRiffPhase1 = 0.0f;
    float mRiffPhase2 = 0.0f;
    float mRiffPhase3 = 0.0f;
    float mRiffKickPhase = 0.0f;

    // Master, Monitoração Direta & DSP Entrada
    std::atomic<float> mMasterVolume{1.0f};
    std::atomic<bool> mInputMonitorEnabled{false};
    std::atomic<float> mInputMonitorVolume{0.80f};
    std::atomic<float> mInputGainLinear{1.0f};
    std::atomic<float> mEqLowDb{0.0f};
    std::atomic<float> mEqMidDb{0.0f};
    std::atomic<float> mEqHighDb{0.0f};
    std::atomic<bool> mEqDirty{true};
    std::atomic<bool> mHpfEnabled{false};
    std::atomic<bool> mGateEnabled{false};
    std::atomic<float> mGateThresholdDb{-50.0f};
    std::atomic<bool> mCompEnabled{false};
    std::atomic<bool> mLimiterEnabled{true};

    BiquadState mHpfFilter[2];
    BiquadState mLowShelf[2];
    BiquadState mMidPeak[2];
    BiquadState mHighShelf[2];
    float mCompEnv = 0.0f;

    // Telemetria e Afinador
    std::atomic<float> mInputLevelDb{-96.0f};
    std::atomic<float> mCompressorGrDb{0.0f};
    std::atomic<float> mDetectedPitchHz{0.0f};
    std::vector<float> mPitchWindow;
    size_t mPitchWritePos = 0;

    // Gravação Lock-Free RingBuffer (1M samples)
    static constexpr size_t kRecordRingSize = 1048576;
    std::vector<int16_t> mRecordRing;
    std::atomic<size_t> mRecWriteIdx{0};
    std::atomic<size_t> mRecReadIdx{0};
    std::atomic<bool> mIsRecording{false};
    std::atomic<bool> mRecIncludeInput{true};
    std::atomic<bool> mRecIncludeVs{true};
    std::atomic<bool> mRecIncludeClick{false};
    std::atomic<bool> mRecStereo{true};

    // Barramento Lock-Free para mixagem limpa de VS/Click na gravação (65536 frames estéreo)
    static constexpr size_t kOutBusRingFrames = 65536;
    std::vector<float> mOutBusRing;
    std::atomic<size_t> mOutBusWriteIdx{0};
    std::atomic<size_t> mOutBusReadIdx{0};

    // Barramento Lock-Free de Monitoração Direta da Entrada (16384 frames estéreo)
    static constexpr size_t kMonitorRingFrames = 16384;
    std::vector<float> mMonitorRing;
    std::atomic<size_t> mMonWriteIdx{0};
    std::atomic<size_t> mMonReadIdx{0};
};
