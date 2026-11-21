#pragma once

#include <oboe/Oboe.h>
#include <atomic>
#include <vector>
#include <string>
#include <fstream>
#include <mutex>
#include <thread>
#include <cmath>
#include <cstdint>

enum class RouteTarget : int {
    MUTE = 0,
    ONLY_L = 1,   // Retorno de ouvido (Fone)
    ONLY_R = 2,   // Saída para Behringer XR12 / PA
    BOTH_LR = 3   // Estéreo
};

struct BiquadFilter {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f, a1 = 0.0f, a2 = 0.0f;
    float z1 = 0.0f, z2 = 0.0f;

    float process(float in) {
        float out = in * b0 + z1;
        z1 = in * b1 + z2 - a1 * out;
        z2 = in * b2 - a2 * out;
        return out;
    }

    void reset() { z1 = 0.0f; z2 = 0.0f; }
    void setHighPass(float sampleRate, float freq, float q = 0.707f);
    void setPeaking(float sampleRate, float freq, float q, float gainDb);
    void setLowPass(float sampleRate, float freq, float q = 0.707f);
};

class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine();

    bool startEngine(int inputDeviceId, bool inputEnabled, int outputDeviceId, bool outputEnabled, bool isOutputUsb);
    void stopEngine();

    // Channel Strip (Entrada)
    void setInputTrimDb(float db);
    void setPhaseInvert(bool invert);
    void setNoiseGate(float thresholdDb, float releaseMs);
    void setHpfFreq(float freqHz);
    void setEqBand(int bandIndex, float freq, float q, float gainDb);
    void setCompressor(float thresholdDb, float ratio, float makeupDb);
    void setMonitorInputMute(bool mute);
    void setOutputLimiterDb(float ceilingDb);

    // Roteamento, Metrônomo e Auto-Sync
    void setClickRoute(int routeTarget);
    void setVsRoute(int routeTarget);
    void setMetronome(bool active, float bpm, int beatsPerBar, int subdivision, bool accentFirstBeat, float volume);
    void resetClickPhase();
    void nudgeClickPhaseMs(float deltaMs);
    void setTestTone(int mode);

    // Player de VS Nativo
    void loadVsTrack(const int16_t* interleavedStereo, int64_t totalFrames, int sourceSampleRate);
    void unloadVsTrack();
    void setVsPlayback(bool playing);
    void seekVsSeconds(float seconds);
    void setVsVolume(float volume);
    void setVsSpeed(float speed);
    void setVsLoop(bool enabled, float startSec, float endSec);
    void setVsBeatSync(bool enabled);

    float getVsPositionSec() const;
    float getVsDurationSec() const;
    bool isVsPlaying() const { return vsPlaying_.load(); }

    // Afinador Nativo (0 = Desligado, 1 = Cordas/Cromático, 2 = Bateria Hz)
    void setTunerMode(int mode);
    float getDetectedPitchHz();

    // Gravação em Capítulos (WAV 48kHz / 24-bit sem bloqueio de disco)
    bool startRecording(const std::string& baseDir, const std::string& sessionName, int chapterMinutes);
    void splitNewChapter();
    void stopRecording();

    // Telemetria UI
    float getInputPeakDb() const { return inputPeakDb_.load(); }
    float getGainReductionDb() const { return gainReductionDb_.load(); }
    int getCurrentChapter() const { return currentChapter_.load(); }
    int getCurrentBeat() const { return currentBeatDisplay_.load(); }

    // Callbacks Oboe
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    std::shared_ptr<oboe::AudioStream> outStream_;
    std::shared_ptr<oboe::AudioStream> inStream_;

    static constexpr int32_t kSampleRate = 48000;
    std::atomic<bool> isRunning_{false};
    std::atomic<bool> inputActive_{false};
    std::atomic<bool> outputActive_{true};

    // DSP Entrada e Proteção
    std::atomic<float> targetTrimLinear_{1.0f};
    float currentTrimLinear_{1.0f};
    std::atomic<bool> phaseInvert_{false};
    std::atomic<bool> monitorInputMute_{true};
    std::atomic<float> outputCeilingLinear_{0.966f};

    // Noise Gate
    std::atomic<float> gateThreshLinear_{0.0001f};
    std::atomic<float> gateReleaseCoeff_{0.0005f};
    float gateEnvelope_{1.0f};

    BiquadFilter hpfFilter_;
    BiquadFilter eqBands_[5];
    std::mutex dspMutex_;

    // Compressor VCA
    std::atomic<float> compThreshDb_{-12.0f};
    std::atomic<float> compRatio_{4.0f};
    std::atomic<float> compMakeupLinear_{1.0f};
    float compEnvelope_{0.0f};

    // Roteamento e Metrônomo
    std::atomic<int> clickRoute_{static_cast<int>(RouteTarget::ONLY_L)};
    std::atomic<int> vsRoute_{static_cast<int>(RouteTarget::ONLY_R)};
    std::atomic<bool> metroActive_{false};
    std::atomic<float> metroBpm_{120.0f};
    std::atomic<int> metroBeats_{4};
    std::atomic<int> metroSubdivision_{1};
    std::atomic<bool> metroAccentFirst_{true};
    std::atomic<float> metroVolume_{0.75f};
    std::atomic<bool> phaseResetRequested_{false};
    std::atomic<int64_t> pendingNudgeSamples_{0};
    int64_t sampleCounter_{0};
    int beatCounter_{0};
    std::atomic<int> currentBeatDisplay_{0};
    int clickEnvSamples_{0};
    int clickMaxEnvSamples_{1200};
    float currentClickFreq_{980.0f};
    float currentClickGain_{0.6f};

    // Buffer e Estado do Player de VS Nativo
    std::mutex vsMutex_;
    std::vector<int16_t> vsBuffer_;
    std::atomic<int64_t> vsTotalFrames_{0};
    std::atomic<double> vsPlayhead_{0.0};
    std::atomic<bool> vsPlaying_{false};
    std::atomic<float> vsVolume_{0.85f};
    std::atomic<float> vsSpeed_{1.0f};
    std::atomic<bool> vsLoopEnabled_{false};
    std::atomic<int64_t> vsLoopStartFrame_{0};
    std::atomic<int64_t> vsLoopEndFrame_{0};
    std::atomic<bool> vsBeatSyncEnabled_{false};

    // Seguidor de Batida em Tempo Real (Onset + PLL)
    BiquadFilter vsBeatLowPass_;
    float beatFastEnv_{0.0f};
    float beatSlowEnv_{0.001f};
    int beatLockoutSamples_{0};

    // Afinador de Cordas e Bateria
    static constexpr int kTunerBufferSize = 4096;
    std::atomic<int> tunerMode_{0};
    float tunerRing_[kTunerBufferSize]{};
    std::atomic<int> tunerWritePos_{0};
    std::atomic<float> lastDrumHz_{0.0f};
    int drumCaptureCountdown_{-1};
    int drumCooldownSamples_{0};

    // Tom de Teste
    std::atomic<int> testToneMode_{0};
    float tonePhase_{0.0f};
    uint32_t noiseSeed_{22222};

    // Medidores
    std::atomic<float> inputPeakDb_{-96.0f};
    std::atomic<float> gainReductionDb_{0.0f};

    // Gravação Assíncrona sem Estalos (Ring Buffer -> Writer Thread)
    static constexpr size_t kRecRingCapacity = 48000 * 6; // 6 segundos de folga
    std::vector<float> recRingBuffer_;
    std::atomic<size_t> recWritePos_{0};
    std::atomic<size_t> recReadPos_{0};
    std::atomic<bool> recSplitRequested_{false};
    std::thread recWriterThread_;

    std::atomic<bool> isRecording_{false};
    std::atomic<int> currentChapter_{1};
    std::string recordBaseDir_;
    std::string recordSessionName_;
    int64_t maxFramesPerChapter_{48000 * 60 * 15};
    int64_t recordedFramesInChapter_{0};
    uint32_t dataBytesWritten_{0};
    std::ofstream wavFile_;

    void recordWriterLoop();
    void openNextChapterFile();
    void closeCurrentChapterFile();
    void writeWavHeader(std::ofstream& file, uint32_t dataSize);
    float processChannelStrip(float sample);
    float brickwallLimiter(float sample, float ceiling);
    float computePitchYin(const float* samples, int count, float sampleRate, float minHz, float maxHz);
};
