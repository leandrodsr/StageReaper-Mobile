#pragma once

#include <oboe/Oboe.h>
#include <atomic>
#include <vector>
#include <string>
#include <fstream>
#include <mutex>
#include <cmath>

// Destinos da Matriz de Roteamento (Hard-Mute matemático)
enum class RouteTarget : int {
    MUTE = 0,
    ONLY_L = 1,   // Retorno de ouvido (Fone)
    ONLY_R = 2,   // Saída para Behringer XR12 / PA
    BOTH_LR = 3   // Estéreo (Estudo)
};

// Filtro Biquad IIR para HPF e EQ Paramétrico 5 Bandas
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
};

class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine();

    bool startEngine(int inputDeviceId, int outputDeviceId);
    void stopEngine();

    // Controles do Channel Strip (Entrada Bus 2 via Joyo Momix)
    void setInputTrimDb(float db);
    void setPhaseInvert(bool invert);
    void setHpfFreq(float freqHz);
    void setEqBand(int bandIndex, float freq, float q, float gainDb);
    void setCompressor(float thresholdDb, float ratio, float makeupDb);
    void setMonitorInputMute(bool mute); // Evita eco analógico da Momix

    // Matriz de Roteamento & Metrônomo
    void setClickRoute(int routeTarget);
    void setVsRoute(int routeTarget);
    void setMetronome(bool active, float bpm, int beatsPerBar);
    void setTestTone(int mode); // 0=Off, 1=1kHz, 2=PinkNoise

    // Gravação em Capítulos estilo GoPro (WAV 48kHz / 24-bit)
    bool startRecording(const std::string& baseDir, const std::string& sessionName, int chapterMinutes);
    void splitNewChapter(); // Botão "Nova Música" ao vivo
    void stopRecording();

    // Telemetria em tempo real para a UI (True-Peak dBFS e Redução de Ganho)
    float getInputPeakDb() const { return inputPeakDb_.load(); }
    float getGainReductionDb() const { return gainReductionDb_.load(); }
    int getCurrentChapter() const { return currentChapter_.load(); }
    bool isUsbConnected() const { return usbActive_.load(); }

    // Callbacks Oboe
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    std::shared_ptr<oboe::AudioStream> outStream_;
    std::shared_ptr<oboe::AudioStream> inStream_;

    static constexpr int32_t kSampleRate = 48000;
    std::atomic<bool> isRunning_{false};
    std::atomic<bool> usbActive_{false};

    // Parâmetros DSP suavizados (sem estalos)
    std::atomic<float> targetTrimLinear_{1.0f};
    float currentTrimLinear_{1.0f};
    std::atomic<bool> phaseInvert_{false};
    std::atomic<bool> monitorInputMute_{true};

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
    int64_t sampleCounter_{0};
    int beatCounter_{0};
    int clickEnvSamples_{0};

    // Gerador de Tom de Teste
    std::atomic<int> testToneMode_{0};
    float tonePhase_{0.0f};
    uint32_t noiseSeed_{22222};

    // Medidores
    std::atomic<float> inputPeakDb_{-96.0f};
    std::atomic<float> gainReductionDb_{0.0f};

    // Gravação em Capítulos (GoPro Style)
    std::atomic<bool> isRecording_{false};
    std::atomic<int> currentChapter_{1};
    std::string recordBaseDir_;
    std::string recordSessionName_;
    int64_t maxFramesPerChapter_{48000 * 60 * 15}; // 15 min padrão
    int64_t recordedFramesInChapter_{0};
    uint32_t dataBytesWritten_{0};
    std::ofstream wavFile_;
    std::mutex recordMutex_;

    void openNextChapterFile();
    void closeCurrentChapterFile();
    void writeWavHeader(std::ofstream& file, uint32_t dataSize);
    float processChannelStrip(float sample);
    float hardLimiter(float sample);
};
