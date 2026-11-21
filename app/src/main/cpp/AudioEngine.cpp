#include "AudioEngine.h"
#include <algorithm>
#include <chrono>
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

void BiquadFilter::setLowPass(float sampleRate, float freq, float q) {
    float w0 = 2.0f * static_cast<float>(M_PI) * std::clamp(freq, 40.0f, 12000.0f) / sampleRate;
    float alpha = std::sin(w0) / (2.0f * q);
    float cosw0 = std::cos(w0);
    float a0 = 1.0f + alpha;
    b0 = ((1.0f - cosw0) / 2.0f) / a0;
    b1 = (1.0f - cosw0) / a0;
    b2 = ((1.0f - cosw0) / 2.0f) / a0;
    a1 = (-2.0f * cosw0) / a0;
    a2 = (1.0f - alpha) / a0;
}

AudioEngine::AudioEngine() : recRingBuffer_(kRecRingCapacity, 0.0f) {
    hpfFilter_.setHighPass(kSampleRate, 45.0f);
    vsBeatLowPass_.setLowPass(kSampleRate, 160.0f, 0.8f);
    float defaultFreqs[5] = {80.0f, 250.0f, 1000.0f, 3500.0f, 10000.0f};
    for (int i = 0; i < 5; ++i) {
        eqBands_[i].setPeaking(kSampleRate, defaultFreqs[i], 1.4f, 0.0f);
    }
}

AudioEngine::~AudioEngine() {
    stopEngine();
}

bool AudioEngine::startEngine(int inputDeviceId, bool inputEnabled, int outputDeviceId, bool outputEnabled, bool isOutputUsb) {
    stopEngine();

    inputActive_.store(inputEnabled);
    outputActive_.store(outputEnabled);

    if (inputEnabled) {
        oboe::AudioStreamBuilder inBuilder;
        inBuilder.setDirection(oboe::Direction::Input)
                 ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                 ->setSharingMode(inputDeviceId > 0 ? oboe::SharingMode::Exclusive : oboe::SharingMode::Shared)
                 ->setFormat(oboe::AudioFormat::Float)
                 ->setSampleRate(kSampleRate)
                 ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
                 ->setChannelCount(oboe::ChannelCount::Mono);
        if (inputDeviceId > 0) inBuilder.setDeviceId(inputDeviceId);

        if (inBuilder.openStream(inStream_) != oboe::Result::OK) {
            inputActive_.store(false);
        }
    }

    oboe::AudioStreamBuilder outBuilder;
    outBuilder.setDirection(oboe::Direction::Output)
              ->setFormat(oboe::AudioFormat::Float)
              ->setSampleRate(kSampleRate)
              ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
              ->setChannelCount(oboe::ChannelCount::Stereo)
              ->setDataCallback(this)
              ->setErrorCallback(this);

    if (isOutputUsb && outputEnabled) {
        outBuilder.setPerformanceMode(oboe::PerformanceMode::LowLatency)
                  ->setSharingMode(oboe::SharingMode::Exclusive);
    } else {
        outBuilder.setPerformanceMode(oboe::PerformanceMode::None)
                  ->setSharingMode(oboe::SharingMode::Shared);
    }

    if (outputEnabled && outputDeviceId > 0) {
        outBuilder.setDeviceId(outputDeviceId);
    }

    if (outBuilder.openStream(outStream_) != oboe::Result::OK) {
        if (inStream_) {
            inStream_->close();
            inStream_.reset();
        }
        return false;
    }

    isRunning_.store(true);
    if (inStream_) inStream_->requestStart();
    outStream_->requestStart();
    return true;
}

void AudioEngine::stopEngine() {
    isRunning_.store(false);
    vsPlaying_.store(false);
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
    inputActive_.store(false);
    inputPeakDb_.store(-96.0f);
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

void AudioEngine::setOutputLimiterDb(float ceilingDb) {
    float clamped = std::clamp(ceilingDb, -18.0f, -0.3f);
    outputCeilingLinear_.store(std::pow(10.0f, clamped / 20.0f));
}

void AudioEngine::setNoiseGate(float thresholdDb, float releaseMs) {
    float clampedDb = std::clamp(thresholdDb, -80.0f, -10.0f);
    gateThreshLinear_.store(clampedDb <= -79.5f ? 0.0f : std::pow(10.0f, clampedDb / 20.0f));
    float relSec = std::clamp(releaseMs, 10.0f, 1000.0f) / 1000.0f;
    gateReleaseCoeff_.store(1.0f - std::exp(-1.0f / (kSampleRate * relSec)));
}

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

void AudioEngine::setMetronome(bool active, float bpm, int beatsPerBar, int subdivision, bool accentFirstBeat, float volume) {
    metroActive_.store(active);
    metroBpm_.store(std::clamp(bpm, 30.0f, 300.0f));
    metroBeats_.store(std::clamp(beatsPerBar, 1, 12));
    metroSubdivision_.store(std::clamp(subdivision, 1, 5));
    metroAccentFirst_.store(accentFirstBeat);
    metroVolume_.store(std::clamp(volume, 0.0f, 1.5f));
    if (!active) {
        sampleCounter_ = 0;
        beatCounter_ = 0;
        currentBeatDisplay_.store(0);
    }
}

void AudioEngine::resetClickPhase() {
    phaseResetRequested_.store(true);
}

void AudioEngine::nudgeClickPhaseMs(float deltaMs) {
    int64_t deltaSamples = static_cast<int64_t>((deltaMs / 1000.0f) * kSampleRate);
    pendingNudgeSamples_.fetch_add(deltaSamples);
}

// --- PLAYER DE VS NATIVO ---

void AudioEngine::loadVsTrack(const int16_t* interleavedStereo, int64_t totalFrames, int sourceSampleRate) {
    vsPlaying_.store(false);
    std::lock_guard<std::mutex> lock(vsMutex_);
    vsBuffer_.clear();
    vsTotalFrames_.store(0);
    vsPlayhead_.store(0.0);

    if (!interleavedStereo || totalFrames <= 0 || sourceSampleRate <= 0) return;

    constexpr int16_t kSilenceThreshold = 180;
    int64_t firstSoundFrame = 0;
    for (int64_t f = 0; f < totalFrames; ++f) {
        int16_t l = interleavedStereo[f * 2];
        int16_t r = interleavedStereo[f * 2 + 1];
        if (std::abs(l) > kSilenceThreshold || std::abs(r) > kSilenceThreshold) {
            firstSoundFrame = f;
            break;
        }
    }

    int64_t validFrames = totalFrames - firstSoundFrame;
    if (validFrames <= 0) return;

    const int16_t* src = interleavedStereo + (firstSoundFrame * 2);

    if (sourceSampleRate == kSampleRate) {
        vsBuffer_.assign(src, src + (validFrames * 2));
        vsTotalFrames_.store(validFrames);
    } else {
        double ratio = static_cast<double>(sourceSampleRate) / static_cast<double>(kSampleRate);
        int64_t outFrames = static_cast<int64_t>(validFrames / ratio);
        vsBuffer_.resize(outFrames * 2);
        for (int64_t i = 0; i < outFrames; ++i) {
            double srcPos = i * ratio;
            int64_t idx0 = static_cast<int64_t>(srcPos);
            int64_t idx1 = std::min(idx0 + 1, validFrames - 1);
            float frac = static_cast<float>(srcPos - idx0);
            float l0 = src[idx0 * 2], l1 = src[idx1 * 2];
            float r0 = src[idx0 * 2 + 1], r1 = src[idx1 * 2 + 1];
            vsBuffer_[i * 2] = static_cast<int16_t>(l0 + frac * (l1 - l0));
            vsBuffer_[i * 2 + 1] = static_cast<int16_t>(r0 + frac * (r1 - r0));
        }
        vsTotalFrames_.store(outFrames);
    }

    vsLoopEnabled_.store(false);
    vsLoopStartFrame_.store(0);
    vsLoopEndFrame_.store(vsTotalFrames_.load());
    beatFastEnv_ = 0.0f;
    beatSlowEnv_ = 0.001f;
    beatLockoutSamples_ = 0;
}

void AudioEngine::unloadVsTrack() {
    vsPlaying_.store(false);
    std::lock_guard<std::mutex> lock(vsMutex_);
    vsBuffer_.clear();
    vsTotalFrames_.store(0);
    vsPlayhead_.store(0.0);
}

void AudioEngine::setVsPlayback(bool playing) {
    if (vsTotalFrames_.load() <= 0) {
        vsPlaying_.store(false);
        return;
    }
    if (playing && vsPlayhead_.load() >= static_cast<double>(vsTotalFrames_.load() - 1)) {
        vsPlayhead_.store(0.0);
    }
    vsPlaying_.store(playing);
}

void AudioEngine::seekVsSeconds(float seconds) {
    int64_t total = vsTotalFrames_.load();
    if (total <= 0) return;
    double target = std::clamp(static_cast<double>(seconds) * kSampleRate, 0.0, static_cast<double>(total - 1));
    vsPlayhead_.store(target);
}

void AudioEngine::setVsVolume(float volume) { vsVolume_.store(std::clamp(volume, 0.0f, 1.5f)); }
void AudioEngine::setVsSpeed(float speed) { vsSpeed_.store(std::clamp(speed, 0.5f, 1.5f)); }
void AudioEngine::setVsBeatSync(bool enabled) { vsBeatSyncEnabled_.store(enabled); }

void AudioEngine::setVsLoop(bool enabled, float startSec, float endSec) {
    int64_t total = vsTotalFrames_.load();
    if (!enabled || total <= 0) {
        vsLoopEnabled_.store(false);
        return;
    }
    int64_t s = std::clamp(static_cast<int64_t>(startSec * kSampleRate), int64_t{0}, total - 1);
    int64_t e = std::clamp(static_cast<int64_t>(endSec * kSampleRate), s + kSampleRate / 2, total);
    vsLoopStartFrame_.store(s);
    vsLoopEndFrame_.store(e);
    vsLoopEnabled_.store(true);
}

float AudioEngine::getVsPositionSec() const {
    return static_cast<float>(vsPlayhead_.load() / static_cast<double>(kSampleRate));
}

float AudioEngine::getVsDurationSec() const {
    return static_cast<float>(static_cast<double>(vsTotalFrames_.load()) / static_cast<double>(kSampleRate));
}

// --- AFINADOR DE CORDAS (YIN) E BATERIA ---

void AudioEngine::setTunerMode(int mode) {
    tunerMode_.store(mode);
    lastDrumHz_.store(0.0f);
    drumCaptureCountdown_ = -1;
}

float AudioEngine::computePitchYin(const float* samples, int count, float sampleRate, float minHz, float maxHz) {
    int minLag = std::max(2, static_cast<int>(sampleRate / maxHz));
    int maxLag = std::min(count / 2, static_cast<int>(sampleRate / minHz));
    if (maxLag <= minLag + 2) return 0.0f;

    float energy = 0.0f;
    for (int i = 0; i < count; ++i) energy += samples[i] * samples[i];
    if (std::sqrt(energy / count) < 0.004f) return 0.0f;

    std::vector<float> diff(maxLag + 1, 0.0f);
    for (int tau = 1; tau <= maxLag; ++tau) {
        float sum = 0.0f;
        for (int i = 0; i < count - maxLag; ++i) {
            float d = samples[i] - samples[i + tau];
            sum += d * d;
        }
        diff[tau] = sum;
    }

    std::vector<float> cmndf(maxLag + 1, 1.0f);
    float runningSum = 0.0f;
    for (int tau = 1; tau <= maxLag; ++tau) {
        runningSum += diff[tau];
        cmndf[tau] = (runningSum > 1e-9f) ? (diff[tau] * tau / runningSum) : 1.0f;
    }

    constexpr float kYinThreshold = 0.18f;
    int bestTau = -1;
    for (int tau = minLag; tau < maxLag; ++tau) {
        if (cmndf[tau] < kYinThreshold) {
            while (tau + 1 < maxLag && cmndf[tau + 1] < cmndf[tau]) {
                tau++;
            }
            bestTau = tau;
            break;
        }
    }

    if (bestTau < 0) {
        float minVal = 1.0f;
        for (int tau = minLag; tau < maxLag; ++tau) {
            if (cmndf[tau] < minVal) {
                minVal = cmndf[tau];
                bestTau = tau;
            }
        }
        if (minVal > 0.35f || bestTau <= 0) return 0.0f;
    }

    float betterTau = static_cast<float>(bestTau);
    if (bestTau > minLag && bestTau < maxLag - 1) {
        float s0 = cmndf[bestTau - 1];
        float s1 = cmndf[bestTau];
        float s2 = cmndf[bestTau + 1];
        float denom = 2.0f * (2.0f * s1 - s2 - s0);
        if (std::fabs(denom) > 1e-6f) {
            betterTau += (s2 - s0) / denom;
        }
    }

    return sampleRate / betterTau;
}

float AudioEngine::getDetectedPitchHz() {
    int mode = tunerMode_.load();
    if (mode == 0 || !inputActive_.load()) return 0.0f;
    if (mode == 2) return lastDrumHz_.load();

    float local[kTunerBufferSize];
    int wp = tunerWritePos_.load();
    for (int i = 0; i < kTunerBufferSize; ++i) {
        local[i] = tunerRing_[(wp + i) % kTunerBufferSize];
    }

    constexpr int kDecim = kTunerBufferSize / 2;
    float decim[kDecim];
    for (int i = 0; i < kDecim; ++i) {
        decim[i] = 0.5f * (local[i * 2] + local[i * 2 + 1]);
    }
    return computePitchYin(decim, kDecim, kSampleRate / 2.0f, 30.0f, 1100.0f);
}

// --- CHANNEL STRIP ---

float AudioEngine::processChannelStrip(float sample) {
    if (phaseInvert_.load()) sample = -sample;

    float gateThresh = gateThreshLinear_.load();
    if (gateThresh > 0.0f) {
        float absS = std::fabs(sample);
        float targetGate = (absS >= gateThresh) ? 1.0f : 0.0f;
        float coeff = (targetGate > gateEnvelope_) ? 0.05f : gateReleaseCoeff_.load();
        gateEnvelope_ += coeff * (targetGate - gateEnvelope_);
        sample *= gateEnvelope_;
    }

    sample = hpfFilter_.process(sample);
    for (int i = 0; i < 5; ++i) {
        sample = eqBands_[i].process(sample);
    }

    float absIn = std::fabs(sample) + 1e-9f;
    float inDb = 20.0f * std::log10(absIn);
    float thresh = compThreshDb_.load();
    float ratio = compRatio_.load();
    float targetGrDb = (inDb > thresh) ? (inDb - thresh) * (1.0f - (1.0f / ratio)) : 0.0f;

    float coeff = (targetGrDb > compEnvelope_) ? 0.01f : 0.0005f;
    compEnvelope_ += coeff * (targetGrDb - compEnvelope_);
    gainReductionDb_.store(compEnvelope_);

    float compGain = std::pow(10.0f, -compEnvelope_ / 20.0f) * compMakeupLinear_.load();
    return sample * compGain;
}

float AudioEngine::brickwallLimiter(float sample, float ceiling) {
    if (sample > ceiling) return ceiling;
    if (sample < -ceiling) return -ceiling;
    return sample;
}

// --- GRAVAÇÃO ASSÍNCRONA SEM BLOQUEIO DE DISCO ---

bool AudioEngine::startRecording(const std::string& baseDir, const std::string& sessionName, int chapterMinutes) {
    if (isRecording_.load()) return false;

    recordBaseDir_ = baseDir;
    recordSessionName_ = sessionName;
    maxFramesPerChapter_ = static_cast<int64_t>(kSampleRate) * 60 * std::max(1, chapterMinutes);
    currentChapter_.store(1);
    recWritePos_.store(0);
    recReadPos_.store(0);
    recSplitRequested_.store(false);

    openNextChapterFile();
    if (!wavFile_.is_open()) return false;

    isRecording_.store(true);
    recWriterThread_ = std::thread(&AudioEngine::recordWriterLoop, this);
    return true;
}

void AudioEngine::splitNewChapter() {
    if (isRecording_.load()) {
        recSplitRequested_.store(true);
    }
}

void AudioEngine::stopRecording() {
    if (!isRecording_.exchange(false)) return;
    if (recWriterThread_.joinable()) {
        recWriterThread_.join();
    }
    closeCurrentChapterFile();
}

void AudioEngine::recordWriterLoop() {
    uint8_t batchBuffer[4096 * 6];
    while (isRecording_.load() || recReadPos_.load(std::memory_order_acquire) != recWritePos_.load(std::memory_order_acquire)) {
        if (recSplitRequested_.exchange(false)) {
            closeCurrentChapterFile();
            currentChapter_.fetch_add(1);
            openNextChapterFile();
        }

        size_t r = recReadPos_.load(std::memory_order_relaxed);
        size_t w = recWritePos_.load(std::memory_order_acquire);
        size_t available = (w >= r) ? (w - r) : (kRecRingCapacity - r + w);

        if (available == 0) {
            std::this_thread::sleep_for(std::chrono::milliseconds(5));
            continue;
        }

        size_t toWrite = std::min(available, size_t{4096});
        size_t byteOffset = 0;
        for (size_t i = 0; i < toWrite; ++i) {
            float s = recRingBuffer_[(r + i) % kRecRingCapacity];
            int32_t pcm24 = static_cast<int32_t>(std::clamp(s, -1.0f, 1.0f) * 8388607.0f);
            uint8_t b0 = static_cast<uint8_t>(pcm24 & 0xFF);
            uint8_t b1 = static_cast<uint8_t>((pcm24 >> 8) & 0xFF);
            uint8_t b2 = static_cast<uint8_t>((pcm24 >> 16) & 0xFF);
            batchBuffer[byteOffset++] = b0;
            batchBuffer[byteOffset++] = b1;
            batchBuffer[byteOffset++] = b2;
            batchBuffer[byteOffset++] = b0;
            batchBuffer[byteOffset++] = b1;
            batchBuffer[byteOffset++] = b2;
        }

        recReadPos_.store((r + toWrite) % kRecRingCapacity, std::memory_order_release);

        if (wavFile_.is_open()) {
            wavFile_.write(reinterpret_cast<const char*>(batchBuffer), byteOffset);
            dataBytesWritten_ += static_cast<uint32_t>(byteOffset);
            recordedFramesInChapter_ += static_cast<int64_t>(toWrite);

            if (recordedFramesInChapter_ >= maxFramesPerChapter_) {
                closeCurrentChapterFile();
                currentChapter_.fetch_add(1);
                openNextChapterFile();
            }
        }
    }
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
        wavFile_.flush();
        wavFile_.seekp(0, std::ios::beg);
        writeWavHeader(wavFile_, dataBytesWritten_);
        wavFile_.close();
    }
}

void AudioEngine::writeWavHeader(std::ofstream& file, uint32_t dataSize) {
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
    uint16_t audioFormat = 1;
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

// --- CALLBACK PRINCIPAL EM TEMPO REAL ---

oboe::DataCallbackResult AudioEngine::onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) {
    float* outBuffer = static_cast<float*>(audioData);
    std::vector<float> inBuffer(numFrames, 0.0f);
    int32_t actualInFrames = 0;

    if (inStream_ && inputActive_.load()) {
        auto readRes = inStream_->read(inBuffer.data(), numFrames, 0);
        if (readRes) {
            actualInFrames = std::clamp(readRes.value(), 0, numFrames);
        }
    }

    float maxRawPeak = 0.0f;
    float targetTrim = targetTrimLinear_.load();
    int rawSubdiv = metroSubdivision_.load();
    bool isOffbeatMode = (rawSubdiv == 5);
    int subdiv = isOffbeatMode ? 2 : std::max(1, rawSubdiv);
    int samplesPerBeat = std::max(1, static_cast<int>((60.0f / metroBpm_.load()) * kSampleRate));
    int samplesPerTick = std::max(1, samplesPerBeat / subdiv);
    bool accentFirst = metroAccentFirst_.load();
    int cRoute = clickRoute_.load();
    int vRoute = vsRoute_.load();
    int toneMode = testToneMode_.load();
    int tMode = tunerMode_.load();
    float metroVol = metroVolume_.load();
    float outCeiling = outputCeilingLinear_.load();
    bool outEnabled = outputActive_.load();
    bool recEnabled = isRecording_.load();

    if (phaseResetRequested_.exchange(false)) {
        sampleCounter_ = 0;
        beatCounter_ = 0;
        currentBeatDisplay_.store(1);
        clickMaxEnvSamples_ = 1200;
        clickEnvSamples_ = 1200;
        currentClickFreq_ = accentFirst ? 1650.0f : 1050.0f;
        currentClickGain_ = accentFirst ? 0.72f : 0.62f;
    }

    int64_t nudge = pendingNudgeSamples_.exchange(0);
    if (nudge != 0) {
        sampleCounter_ += nudge;
        if (sampleCounter_ < 0) sampleCounter_ = 0;
    }

    std::unique_lock<std::mutex> dspLock(dspMutex_, std::try_to_lock);
    std::unique_lock<std::mutex> vsLock(vsMutex_, std::try_to_lock);

    bool canPlayVs = vsPlaying_.load() && vsLock.owns_lock() && vsTotalFrames_.load() > 0;
    double playhead = vsPlayhead_.load();
    int64_t totalVsFrames = vsTotalFrames_.load();
    float vsVol = vsVolume_.load();
    float vsSpd = vsSpeed_.load();
    bool loopOn = vsLoopEnabled_.load();
    int64_t loopStart = vsLoopStartFrame_.load();
    int64_t loopEnd = vsLoopEndFrame_.load();
    bool beatSync = vsBeatSyncEnabled_.load();

    size_t localRecW = recWritePos_.load(std::memory_order_relaxed);
    size_t localRecR = recReadPos_.load(std::memory_order_acquire);

    for (int i = 0; i < numFrames; ++i) {
        currentTrimLinear_ += 0.005f * (targetTrim - currentTrimLinear_);

        bool hasValidInputSample = (i < actualInFrames);
        float processedIn = 0.0f;

        if (hasValidInputSample) {
            float rawIn = inBuffer[i];
            float absRaw = std::fabs(rawIn);
            if (absRaw > maxRawPeak) maxRawPeak = absRaw;

            if (tMode > 0) {
                int wp = tunerWritePos_.load(std::memory_order_relaxed);
                tunerRing_[wp] = rawIn;
                tunerWritePos_.store((wp + 1) % kTunerBufferSize, std::memory_order_relaxed);

                if (tMode == 2) {
                    if (drumCooldownSamples_ > 0) drumCooldownSamples_--;
                    if (absRaw > 0.12f && drumCooldownSamples_ == 0 && drumCaptureCountdown_ < 0) {
                        drumCaptureCountdown_ = 2200;
                        drumCooldownSamples_ = 12000;
                    }
                    if (drumCaptureCountdown_ > 0) {
                        drumCaptureCountdown_--;
                    } else if (drumCaptureCountdown_ == 0) {
                        drumCaptureCountdown_ = -1;
                        float local[kTunerBufferSize];
                        int curWp = tunerWritePos_.load(std::memory_order_relaxed);
                        for (int k = 0; k < kTunerBufferSize; ++k) {
                            local[k] = tunerRing_[(curWp + k) % kTunerBufferSize];
                        }
                        constexpr int kDecim = kTunerBufferSize / 2;
                        float decim[kDecim];
                        for (int k = 0; k < kDecim; ++k) {
                            decim[k] = 0.5f * (local[k * 2] + local[k * 2 + 1]);
                        }
                        float hz = computePitchYin(decim, kDecim, kSampleRate / 2.0f, 38.0f, 450.0f);
                        if (hz > 35.0f) {
                            lastDrumHz_.store(hz);
                        }
                    }
                }
            }

            processedIn = rawIn * currentTrimLinear_;
            if (dspLock.owns_lock()) {
                processedIn = processChannelStrip(processedIn);
            }
            processedIn = brickwallLimiter(processedIn, 0.966f);

            // Envia apenas amostras reais capturadas para o Ring Buffer de gravação (zero disk I/O aqui!)
            if (recEnabled) {
                size_t nextW = (localRecW + 1) % kRecRingCapacity;
                if (nextW != localRecR) {
                    recRingBuffer_[localRecW] = processedIn;
                    localRecW = nextW;
                }
            }
        }

        // --- PLAYER DE VS NATIVO ---
        float vsL = 0.0f;
        float vsR = 0.0f;
        if (canPlayVs) {
            int64_t idx0 = static_cast<int64_t>(playhead);
            if (idx0 >= 0 && idx0 < totalVsFrames) {
                int64_t idx1 = std::min(idx0 + 1, totalVsFrames - 1);
                float frac = static_cast<float>(playhead - idx0);
                float l0 = vsBuffer_[idx0 * 2] / 32768.0f;
                float l1 = vsBuffer_[idx1 * 2] / 32768.0f;
                float r0 = vsBuffer_[idx0 * 2 + 1] / 32768.0f;
                float r1 = vsBuffer_[idx1 * 2 + 1] / 32768.0f;

                vsL = (l0 + frac * (l1 - l0)) * vsVol;
                vsR = (r0 + frac * (r1 - r0)) * vsVol;

                if (beatSync && metroActive_.load()) {
                    float monoVs = 0.5f * (vsL + vsR);
                    float lowEnergy = std::fabs(vsBeatLowPass_.process(monoVs));
                    beatFastEnv_ += 0.02f * (lowEnergy - beatFastEnv_);
                    beatSlowEnv_ += 0.0004f * (lowEnergy - beatSlowEnv_);

                    if (beatLockoutSamples_ > 0) {
                        beatLockoutSamples_--;
                    } else if (beatFastEnv_ > beatSlowEnv_ * 2.3f && beatFastEnv_ > 0.03f) {
                        int phase = static_cast<int>(sampleCounter_ % samplesPerBeat);
                        int error = (phase > samplesPerBeat / 2) ? (phase - samplesPerBeat) : phase;
                        if (std::abs(error) < samplesPerBeat * 0.35f) {
                            sampleCounter_ -= static_cast<int64_t>(error * 0.25f);
                            if (sampleCounter_ < 0) sampleCounter_ = 0;
                        }
                        beatLockoutSamples_ = static_cast<int>(kSampleRate * 0.24f);
                    }
                }

                playhead += static_cast<double>(vsSpd);
                if (loopOn && playhead >= static_cast<double>(loopEnd)) {
                    playhead = static_cast<double>(loopStart);
                } else if (playhead >= static_cast<double>(totalVsFrames)) {
                    playhead = 0.0;
                    vsPlaying_.store(false);
                    canPlayVs = false;
                }
            }
        }

        // --- METRÔNOMO ---
        float clickSample = 0.0f;
        if (metroActive_.load()) {
            if (sampleCounter_ % samplesPerTick == 0) {
                int currentSub = static_cast<int>((sampleCounter_ / samplesPerTick) % subdiv);
                if (currentSub == 0) {
                    beatCounter_ = (beatCounter_ % metroBeats_.load()) + 1;
                    currentBeatDisplay_.store(beatCounter_);
                    if (!isOffbeatMode) {
                        clickMaxEnvSamples_ = 1200;
                        clickEnvSamples_ = 1200;
                        bool isStrongOne = (beatCounter_ == 1 && accentFirst);
                        currentClickFreq_ = isStrongOne ? 1650.0f : 1020.0f;
                        currentClickGain_ = isStrongOne ? 0.75f : 0.58f;
                    }
                } else {
                    if (isOffbeatMode) {
                        clickMaxEnvSamples_ = 1000;
                        clickEnvSamples_ = 1000;
                        currentClickFreq_ = 1320.0f;
                        currentClickGain_ = 0.62f;
                    } else {
                        clickMaxEnvSamples_ = 650;
                        clickEnvSamples_ = 650;
                        currentClickFreq_ = 1280.0f;
                        currentClickGain_ = 0.30f;
                    }
                }
            }
            if (clickEnvSamples_ > 0) {
                float env = static_cast<float>(clickEnvSamples_) / static_cast<float>(clickMaxEnvSamples_);
                clickSample = std::sin(2.0f * static_cast<float>(M_PI) * currentClickFreq_ * sampleCounter_ / kSampleRate) * env * currentClickGain_ * metroVol;
                clickEnvSamples_--;
            }
            sampleCounter_++;
        }

        // --- TOM DE TESTE ---
        float testSample = 0.0f;
        if (toneMode == 1) {
            testSample = std::sin(tonePhase_) * 0.25f;
            tonePhase_ += 2.0f * static_cast<float>(M_PI) * 1000.0f / kSampleRate;
            if (tonePhase_ > 2.0f * static_cast<float>(M_PI)) tonePhase_ -= 2.0f * static_cast<float>(M_PI);
        } else if (toneMode == 2) {
            noiseSeed_ = noiseSeed_ * 1664525u + 1013904223u;
            testSample = (static_cast<float>(noiseSeed_ >> 9) / 4194304.0f - 1.0f) * 0.18f;
        }

        // --- MATRIZ L / R ---
        if (!outEnabled) {
            outBuffer[i * 2] = 0.0f;
            outBuffer[i * 2 + 1] = 0.0f;
        } else {
            float outL = 0.0f;
            float outR = 0.0f;

            if (!monitorInputMute_.load() && hasValidInputSample) {
                outL += processedIn;
                outR += processedIn;
            }

            if (vRoute == static_cast<int>(RouteTarget::ONLY_L)) {
                outL += 0.5f * (vsL + vsR);
            } else if (vRoute == static_cast<int>(RouteTarget::ONLY_R)) {
                outR += 0.5f * (vsL + vsR);
            } else if (vRoute == static_cast<int>(RouteTarget::BOTH_LR)) {
                outL += vsL;
                outR += vsR;
            }

            if (cRoute == static_cast<int>(RouteTarget::ONLY_L) || cRoute == static_cast<int>(RouteTarget::BOTH_LR)) {
                outL += clickSample;
            }
            if (cRoute == static_cast<int>(RouteTarget::ONLY_R) || cRoute == static_cast<int>(RouteTarget::BOTH_LR)) {
                outR += clickSample;
            }

            outL += testSample;
            outR += testSample;

            outBuffer[i * 2] = brickwallLimiter(outL, outCeiling);
            outBuffer[i * 2 + 1] = brickwallLimiter(outR, outCeiling);
        }
    }

    if (recEnabled) {
        recWritePos_.store(localRecW, std::memory_order_release);
    }

    if (vsLock.owns_lock()) {
        vsPlayhead_.store(playhead);
    }

    if (actualInFrames > 0) {
        float peakDb = (maxRawPeak > 1e-6f) ? 20.0f * std::log10(maxRawPeak) : -96.0f;
        inputPeakDb_.store(peakDb);
    } else if (!inputActive_.load()) {
        inputPeakDb_.store(-96.0f);
    }

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) {
    isRunning_.store(false);
    vsPlaying_.store(false);
}
