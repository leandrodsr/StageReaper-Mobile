#include "AudioEngine.h"
#include <algorithm>
#include <cstring>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

void BiquadFilter::setHighPass(float sampleRate, float freq, float q) {
    float w0 = 2.0f * static_cast<float>(M_PI) * std::clamp(freq, 20.0f, 400.0f) / sampleRate;
    float alpha = std::sin(w0) / (2.0f * q);
    float cosw0 = std::cos(w0);
    float a0 = 1.0f + alpha;
    b0 = ((1.0f + cosw0) / 2.0f) / a0;
    b1 = (-(1.0f + cosw0)) / a0;
    b2 = ((1.0f + cosw0) / 2.0f) / a0;
    a1 = (-2.0f * cosw0) / a0;
    a2 = (1.0f - alpha) / a0;
}

void BiquadFilter::setPeaking(float sampleRate, float freq, float q, float gainDb) {
    float A = std::pow(10.0f, gainDb / 40.0f);
    float w0 = 2.0f * static_cast<float>(M_PI) * std::clamp(freq, 20.0f, 20000.0f) / sampleRate;
    float alpha = std::sin(w0) / (2.0f * std::max(0.1f, q));
    float cosw0 = std::cos(w0);
    float a0 = 1.0f + alpha / A;
    b0 = (1.0f + alpha * A) / a0;
    b1 = (-2.0f * cosw0) / a0;
    b2 = (1.0f - alpha * A) / a0;
    a1 = (-2.0f * cosw0) / a0;
    a2 = (1.0f - alpha / A) / a0;
}

AudioEngine::AudioEngine() {
    hpfFilter_.setHighPass(kSampleRate, 45.0f);
    float defaultFreqs[5] = {80.0f, 250.0f, 1000.0f, 3500.0f, 10000.0f};
    for (int i = 0; i < 5; ++i) {
        eqBands_[i].setPeaking(kSampleRate, defaultFreqs[i], 1.4f, 0.0f);
    }
}

AudioEngine::~AudioEngine() {
    stopEngine();
}

bool AudioEngine::startEngine(int inputDeviceId, int outputDeviceId) {
    stopEngine();

    // 1. Configurar Stream de Entrada (Joyo Momix USB - Mono/Estéreo 48kHz)
    oboe::AudioStreamBuilder inBuilder;
    inBuilder.setDirection(oboe::Direction::Input)
             ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
             ->setSharingMode(oboe::SharingMode::Exclusive)
             ->setFormat(oboe::AudioFormat::Float)
             ->setSampleRate(kSampleRate)
             ->setChannelCount(oboe::ChannelCount::Mono);
    if (inputDeviceId > 0) inBuilder.setDeviceId(inputDeviceId);

    if (inBuilder.openStream(inStream_) != oboe::Result::OK) {
        return false;
    }

    // 2. Configurar Stream de Saída (Master Out L/R 48kHz)
    oboe::AudioStreamBuilder outBuilder;
    outBuilder.setDirection(oboe::Direction::Output)
              ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
              ->setSharingMode(oboe::SharingMode::Exclusive)
              ->setFormat(oboe::AudioFormat::Float)
              ->setSampleRate(kSampleRate)
              ->setChannelCount(oboe::ChannelCount::Stereo)
              ->setDataCallback(this)
              ->setErrorCallback(this);
    if (outputDeviceId > 0) outBuilder.setDeviceId(outputDeviceId);

    if (outBuilder.openStream(outStream_) != oboe::Result::OK) {
        inStream_->close();
        return false;
    }

    usbActive_.store(inputDeviceId > 0 || outputDeviceId > 0);
    isRunning_.store(true);
    inStream_->requestStart();
    outStream_->requestStart();
    return true;
}

void AudioEngine::stopEngine() {
    isRunning_.store(false);
    stopRecording();
    if (outStream_) {
        outStream_->stop();
        outStream_->close();
        outStream_.reset();
    }
    if (inStream_) {
        inStream_->stop();
        inStream_->close();
        inStream_.reset();
    }
}

void AudioEngine::setInputTrimDb(float db) {
    float clamped = std::clamp(db, -24.0f, 24.0f);
    targetTrimLinear_.store(std::pow(10.0f, clamped / 20.0f));
}

void AudioEngine::setPhaseInvert(bool invert) { phaseInvert_.store(invert); }
void AudioEngine::setMonitorInputMute(bool mute) { monitorInputMute_.store(mute); }
void AudioEngine::setClickRoute(int routeTarget) { clickRoute_.store(routeTarget); }
void AudioEngine::setVsRoute(int routeTarget) { vsRoute_.store(routeTarget); }
void AudioEngine::setTestTone(int mode) { testToneMode_.store(mode); }

void AudioEngine::setHpfFreq(float freqHz) {
    std::lock_guard<std::mutex> lock(dspMutex_);
    hpfFilter_.setHighPass(kSampleRate, freqHz);
}

void AudioEngine::setEqBand(int bandIndex, float freq, float q, float gainDb) {
    if (bandIndex < 0 || bandIndex >= 5) return;
    std::lock_guard<std::mutex> lock(dspMutex_);
    eqBands_[bandIndex].setPeaking(kSampleRate, freq, q, gainDb);
}

void AudioEngine::setCompressor(float thresholdDb, float ratio, float makeupDb) {
    compThreshDb_.store(std::clamp(thresholdDb, -40.0f, 0.0f));
    compRatio_.store(std::clamp(ratio, 1.0f, 20.0f));
    compMakeupLinear_.store(std::pow(10.0f, std::clamp(makeupDb, 0.0f, 24.0f) / 20.0f));
}

void AudioEngine::setMetronome(bool active, float bpm, int beatsPerBar) {
    metroActive_.store(active);
    metroBpm_.store(std::clamp(bpm, 30.0f, 300.0f));
    metroBeats_.store(std::clamp(beatsPerBar, 1, 12));
    if (!active) {
        sampleCounter_ = 0;
        beatCounter_ = 0;
    }
}

float AudioEngine::processChannelStrip(float sample) {
    // 1. Inversão de Fase
    if (phaseInvert_.load()) sample = -sample;

    // 2. Filtro Passa-Altas (HPF) + EQ 5 Bandas
    sample = hpfFilter_.process(sample);
    for (int i = 0; i < 5; ++i) {
        sample = eqBands_[i].process(sample);
    }

    // 3. Compressor VCA
    float absIn = std::fabs(sample) + 1e-9f;
    float inDb = 20.0f * std::log10(absIn);
    float thresh = compThreshDb_.load();
    float ratio = compRatio_.load();
    float targetGrDb = 0.0f;

    if (inDb > thresh) {
        targetGrDb = (inDb - thresh) * (1.0f - (1.0f / ratio));
    }
    // Suavização Attack/Release do compressor
    float coeff = (targetGrDb > compEnvelope_) ? 0.01f : 0.0005f;
    compEnvelope_ += coeff * (targetGrDb - compEnvelope_);
    gainReductionDb_.store(compEnvelope_);

    float compGain = std::pow(10.0f, -compEnvelope_ / 20.0f) * compMakeupLinear_.load();
    return sample * compGain;
}

float AudioEngine::hardLimiter(float sample) {
    // Brickwall Limiter suave em -0.3 dBFS (~0.966f)
    constexpr float ceiling = 0.966f;
    if (sample > ceiling) return ceiling;
    if (sample < -ceiling) return -ceiling;
    return sample;
}

// --- GRAVAÇÃO ESTILO GOPRO (WAV 24-BIT EM CAPÍTULOS) ---

bool AudioEngine::startRecording(const std::string& baseDir, const std::string& sessionName, int chapterMinutes) {
    std::lock_guard<std::mutex> lock(recordMutex_);
    if (isRecording_.load()) return false;

    recordBaseDir_ = baseDir;
    recordSessionName_ = sessionName;
    maxFramesPerChapter_ = static_cast<int64_t>(kSampleRate) * 60 * std::max(1, chapterMinutes);
    currentChapter_.store(1);
    openNextChapterFile();
    isRecording_.store(wavFile_.is_open());
    return isRecording_.load();
}

void AudioEngine::splitNewChapter() {
    std::lock_guard<std::mutex> lock(recordMutex_);
    if (!isRecording_.load()) return;
    closeCurrentChapterFile();
    currentChapter_.fetch_add(1);
    openNextChapterFile();
}

void AudioEngine::stopRecording() {
    std::lock_guard<std::mutex> lock(recordMutex_);
    if (!isRecording_.load()) return;
    isRecording_.store(false);
    closeCurrentChapterFile();
}

void AudioEngine::openNextChapterFile() {
    char fileName[512];
    snprintf(fileName, sizeof(fileName), "%s/%s_Parte%02d.wav",
             recordBaseDir_.c_str(), recordSessionName_.c_str(), currentChapter_.load());
    wavFile_.open(fileName, std::ios::binary | std::ios::out);
    recordedFramesInChapter_ = 0;
    dataBytesWritten_ = 0;
    if (wavFile_.is_open()) {
        writeWavHeader(wavFile_, 0);
    }
}

void AudioEngine::closeCurrentChapterFile() {
    if (wavFile_.is_open()) {
        wavFile_.seekp(0, std::ios::beg);
        writeWavHeader(wavFile_, dataBytesWritten_);
        wavFile_.close();
    }
}

void AudioEngine::writeWavHeader(std::ofstream& file, uint32_t dataSize) {
    // WAV PCM 48kHz, 24-bit, Dual-Mono Stereo (2 canais)
    uint16_t numChannels = 2;
    uint32_t sampleRate = kSampleRate;
    uint16_t bitsPerSample = 24;
    uint32_t byteRate = sampleRate * numChannels * (bitsPerSample / 8);
    uint16_t blockAlign = numChannels * (bitsPerSample / 8);
    uint32_t chunkSize = 36 + dataSize;

    file.write("RIFF", 4);
    file.write(reinterpret_cast<const char*>(&chunkSize), 4);
    file.write("WAVEfmt ", 8);
    uint32_t subchunk1Size = 16;
    uint16_t audioFormat = 1; // PCM
    file.write(reinterpret_cast<const char*>(&subchunk1Size), 4);
    file.write(reinterpret_cast<const char*>(&audioFormat), 2);
    file.write(reinterpret_cast<const char*>(&numChannels), 2);
    file.write(reinterpret_cast<const char*>(&sampleRate), 4);
    file.write(reinterpret_cast<const char*>(&byteRate), 4);
    file.write(reinterpret_cast<const char*>(&blockAlign), 2);
    file.write(reinterpret_cast<const char*>(&bitsPerSample), 2);
    file.write("data", 4);
    file.write(reinterpret_cast<const char*>(&dataSize), 4);
}

oboe::DataCallbackResult AudioEngine::onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) {
    float* outBuffer = static_cast<float*>(audioData);
    std::vector<float> inBuffer(numFrames, 0.0f);

    if (inStream_) {
        inStream_->read(inBuffer.data(), numFrames, 0);
    }

    float maxRawPeak = 0.0f;
    float targetTrim = targetTrimLinear_.load();
    int samplesPerBeat = static_cast<int>((60.0f / metroBpm_.load()) * kSampleRate);
    int cRoute = clickRoute_.load();
    int toneMode = testToneMode_.load();

    std::unique_lock<std::mutex> dspLock(dspMutex_, std::try_to_lock);

    for (int i = 0; i < numFrames; ++i) {
        // Interpolação suave do Trim (sem estalos)
        currentTrimLinear_ += 0.005f * (targetTrim - currentTrimLinear_);

        // 1. Medição True-Peak Pré-FX (Entrada pura da Momix)
        float rawIn = inBuffer[i];
        if (std::fabs(rawIn) > maxRawPeak) maxRawPeak = std::fabs(rawIn);

        // 2. Processamento Channel Strip (Trim + EQ + Compressor)
        float processedIn = rawIn * currentTrimLinear_;
        if (dspLock.owns_lock()) {
            processedIn = processChannelStrip(processedIn);
        }
        processedIn = hardLimiter(processedIn);

        // 3. Gravação Dual-Mono 24-bit com troca automática de capítulo GoPro
        if (isRecording_.load()) {
            std::lock_guard<std::mutex> recLock(recordMutex_);
            if (wavFile_.is_open()) {
                int32_t pcm24 = static_cast<int32_t>(std::clamp(processedIn, -1.0f, 1.0f) * 8388607.0f);
                uint8_t bytes[3] = {
                    static_cast<uint8_t>(pcm24 & 0xFF),
                    static_cast<uint8_t>((pcm24 >> 8) & 0xFF),
                    static_cast<uint8_t>((pcm24 >> 16) & 0xFF)
                };
                // Grava L e R idênticos (Dual-Mono)
                wavFile_.write(reinterpret_cast<const char*>(bytes), 3);
                wavFile_.write(reinterpret_cast<const char*>(bytes), 3);
                dataBytesWritten_ += 6;
                recordedFramesInChapter_++;

                if (recordedFramesInChapter_ >= maxFramesPerChapter_) {
                    closeCurrentChapterFile();
                    currentChapter_.fetch_add(1);
                    openNextChapterFile();
                }
            }
        }

        // 4. Metrônomo Cravado por Samples (0ms Drift)
        float clickSample = 0.0f;
        if (metroActive_.load()) {
            if (sampleCounter_ % samplesPerBeat == 0) {
                clickEnvSamples_ = 1200; // 25ms de clique
                beatCounter_ = (beatCounter_ + 1) % metroBeats_.load();
            }
            if (clickEnvSamples_ > 0) {
                float freq = (beatCounter_ == 1) ? 1600.0f : 950.0f; // Tempo 1 agudo
                float env = static_cast<float>(clickEnvSamples_) / 1200.0f;
                clickSample = std::sin(2.0f * static_cast<float>(M_PI) * freq * sampleCounter_ / kSampleRate) * env * 0.6f;
                clickEnvSamples_--;
            }
            sampleCounter_++;
        }

        // 5. Gerador de Tom de Teste (Técnico de PA: 1kHz ou Pink Noise)
        float testSample = 0.0f;
        if (toneMode == 1) {
            testSample = std::sin(tonePhase_) * 0.25f;
            tonePhase_ += 2.0f * static_cast<float>(M_PI) * 1000.0f / kSampleRate;
            if (tonePhase_ > 2.0f * static_cast<float>(M_PI)) tonePhase_ -= 2.0f * static_cast<float>(M_PI);
        } else if (toneMode == 2) {
            noiseSeed_ = noiseSeed_ * 1664525u + 1013904223u;
            testSample = (static_cast<float>(noiseSeed_ >> 9) / 4194304.0f - 1.0f) * 0.18f;
        }

        // 6. Matriz de Roteamento L / R com Hard-Mute Matemático
        float outL = 0.0f;
        float outR = 0.0f;

        if (!monitorInputMute_.load()) {
            outL += processedIn;
            outR += processedIn;
        }

        if (cRoute == static_cast<int>(RouteTarget::ONLY_L) || cRoute == static_cast<int>(RouteTarget::BOTH_LR)) {
            outL += clickSample;
        }
        if (cRoute == static_cast<int>(RouteTarget::ONLY_R) || cRoute == static_cast<int>(RouteTarget::BOTH_LR)) {
            outR += clickSample;
        }

        outL += testSample;
        outR += testSample;

        outBuffer[i * 2] = hardLimiter(outL);
        outBuffer[i * 2 + 1] = hardLimiter(outR);
    }

    float peakDb = (maxRawPeak > 1e-6f) ? 20.0f * std::log10(maxRawPeak) : -96.0f;
    inputPeakDb_.store(peakDb);

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) {
    // Bloqueio de segurança: se o cabo USB da Momix soltar, para o fluxo e não vaza no altifalante
    usbActive_.store(false);
    isRunning_.store(false);
}
