#include "AudioEngine.h"
#include <algorithm>
#include <cstring>

AudioEngine::AudioEngine() {
    mHpfFilterL.setHighPass(48000.0f, 40.0f);
    mHpfFilterR.setHighPass(48000.0f, 40.0f);
}

AudioEngine::~AudioEngine() {
    stopEngine();
}

bool AudioEngine::startEngine(int inDeviceId, bool inEnabled, int outDeviceId, bool outEnabled, bool isOutputUsb) {
    stopEngine();

    mInputEnabled = inEnabled;
    mOutputEnabled = outEnabled;
    mRingWrite.store(0);
    mRingRead.store(0);
    mHpfFilterL.reset();
    mHpfFilterR.reset();
    for (int i = 0; i < 5; ++i) {
        mEqBandsL[i].reset();
        mEqBandsR[i].reset();
    }

    // 1. Abre Saída primeiro (evita conflito USB 1.1 na Joyo Momix no Android 15)
    if (mOutputEnabled) {
        oboe::AudioStreamBuilder outBuilder;
        outBuilder.setDirection(oboe::Direction::Output)
                  ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                  ->setSharingMode(isOutputUsb ? oboe::SharingMode::Exclusive : oboe::SharingMode::Shared)
                  ->setFormat(oboe::AudioFormat::Float)
                  ->setChannelCount(oboe::ChannelCount::Stereo)
                  ->setUsage(oboe::Usage::Media)
                  ->setContentType(oboe::ContentType::Music)
                  ->setDataCallback(this)
                  ->setErrorCallback(this);

        if (outDeviceId > 0) {
            outBuilder.setDeviceId(outDeviceId);
        }

        oboe::Result res = outBuilder.openStream(mOutputStream);
        if (res != oboe::Result::OK && isOutputUsb) {
            // Fallback seguro para modo Shared caso o driver USB exija
            outBuilder.setSharingMode(oboe::SharingMode::Shared);
            res = outBuilder.openStream(mOutputStream);
        }
        if (res != oboe::Result::OK || !mOutputStream) {
            return false;
        }
        mSampleRate = static_cast<float>(mOutputStream->getSampleRate());
    } else {
        mSampleRate = 48000.0f;
    }

    // 2. Abre Entrada (Autodetecta Mono da Joyo Momix/S25 ou Estéreo de mesas multicanal)
    if (mInputEnabled) {
        oboe::AudioStreamBuilder inBuilder;
        inBuilder.setDirection(oboe::Direction::Input)
                 ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                 ->setSharingMode(oboe::SharingMode::Shared)
                 ->setFormat(oboe::AudioFormat::Float)
                 ->setSampleRate(static_cast<int32_t>(mSampleRate))
                 ->setInputPreset(oboe::InputPreset::Unprocessed)
                 ->setErrorCallback(this);

        if (inDeviceId > 0) {
            inBuilder.setDeviceId(inDeviceId);
        }
        if (!mOutputEnabled) {
            inBuilder.setDataCallback(this);
        }

        oboe::Result inRes = inBuilder.openStream(mInputStream);
        if (inRes == oboe::Result::OK && mInputStream) {
            mDetectedInChannels.store(mInputStream->getChannelCount());
            mInputStream->requestStart();
        } else {
            mInputStream.reset();
            mDetectedInChannels.store(1);
        }
    }

    if (mOutputStream) {
        mOutputStream->requestStart();
    }

    mEngineRunning.store(true);
    return true;
}

void AudioEngine::stopEngine() {
    mEngineRunning.store(false);
    stopRecording();

    if (mInputStream) {
        mInputStream->requestStop();
        mInputStream->close();
        mInputStream.reset();
    }
    if (mOutputStream) {
        mOutputStream->requestStop();
        mOutputStream->close();
        mOutputStream.reset();
    }
}

// --- Controles DSP Modulares ---

void AudioEngine::setInputTrimDb(float db) {
    if (db <= -59.5f) {
        mInputTrimGain.store(0.0f); // Mudo absoluto (-inf)
    } else {
        mInputTrimGain.store(std::pow(10.0f, db / 20.0f));
    }
}

void AudioEngine::setPhaseInvert(bool invert) {
    mPhaseInvert.store(invert);
}

void AudioEngine::setMonitorInputMute(bool mute) {
    mMonitorInputMute.store(mute);
}

void AudioEngine::setNoiseGate(bool enabled, float thresholdDb, float releaseMs) {
    mGateEnabled.store(enabled);
    mGateThreshold.store(std::pow(10.0f, thresholdDb / 20.0f));
    float relSec = std::max(0.01f, releaseMs / 1000.0f);
    mGateReleaseCoeff.store(std::exp(-1.0f / (mSampleRate * relSec)));
}

void AudioEngine::setHpf(bool enabled, float freqHz) {
    mHpfEnabled.store(enabled);
    mHpfFilterL.setHighPass(mSampleRate, freqHz);
    mHpfFilterR.setHighPass(mSampleRate, freqHz);
}

void AudioEngine::setEqEnabled(bool enabled) {
    mEqEnabled.store(enabled);
}

void AudioEngine::setEqBand(int bandIndex, float freq, float q, float gainDb) {
    if (bandIndex >= 0 && bandIndex < 5) {
        mEqBandsL[bandIndex].setPeakingEQ(mSampleRate, freq, q, gainDb);
        mEqBandsR[bandIndex].setPeakingEQ(mSampleRate, freq, q, gainDb);
    }
}

void AudioEngine::setCompressor(bool enabled, float thresholdDb, float ratio, float makeupDb) {
    mCompEnabled.store(enabled);
    mCompThresholdDb.store(thresholdDb);
    mCompRatio.store(std::max(1.0f, ratio));
    mCompMakeupGain.store(std::pow(10.0f, makeupDb / 20.0f));
}

void AudioEngine::setOutputLimiter(bool enabled, float ceilingDb) {
    mLimiterEnabled.store(enabled);
    mLimiterCeiling.store(std::pow(10.0f, ceilingDb / 20.0f));
}

// --- Roteamento & Relógio Mestre ---

void AudioEngine::setClickRoute(int route) { mClickRoute.store(route); }
void AudioEngine::setVsRoute(int route) { mVsRoute.store(route); }

void AudioEngine::setMetronome(bool active, float bpm, int beatsPerBar, int subdivision, bool accentFirst, float volume) {
    mMetroActive.store(active);
    mMetroBpm.store(std::clamp(bpm, 30.0f, 300.0f));
    mMetroBeats.store(std::clamp(beatsPerBar, 1, 16));
    mMetroSubdiv.store(std::clamp(subdivision, 1, 8));
    mMetroAccent.store(accentFirst);
    mMetroVolume.store(std::clamp(volume, 0.0f, 1.5f));
}

void AudioEngine::resetClickPhase() {
    mResetClickRequested.store(true);
}

void AudioEngine::nudgeClickPhaseMs(float deltaMs) {
    int samples = static_cast<int>((deltaMs / 1000.0f) * mSampleRate);
    mNudgeSamples.fetch_add(samples);
}

void AudioEngine::setTestTone(int mode) {
    mTestToneMode.store(mode);
}

// --- Player de VS Nativo C++ ---

void AudioEngine::loadVsTrack(const int16_t* interleavedStereo, int numFrames, int sourceSampleRate) {
    std::lock_guard<std::mutex> lock(mVsMutex);
    mVsPlaying.store(false);
    mVsPlayhead = 0.0;
    mVsBufferL.resize(numFrames);
    mVsBufferR.resize(numFrames);

    const float scale = 1.0f / 32768.0f;
    for (int i = 0; i < numFrames; ++i) {
        mVsBufferL[i] = static_cast<float>(interleavedStereo[i * 2]) * scale;
        mVsBufferR[i] = static_cast<float>(interleavedStereo[i * 2 + 1]) * scale;
    }
    mVsSourceRateRatio = static_cast<double>(sourceSampleRate) / static_cast<double>(mSampleRate);
    mVsLoopStartFrame.store(0.0);
    mVsLoopEndFrame.store(static_cast<double>(numFrames));
}

void AudioEngine::unloadVsTrack() {
    std::lock_guard<std::mutex> lock(mVsMutex);
    mVsPlaying.store(false);
    mVsPlayhead = 0.0;
    mVsBufferL.clear();
    mVsBufferR.clear();
}

void AudioEngine::setVsPlayback(bool playing) {
    if (playing) {
        mCountInBeatsRemaining.store(0);
    }
    mVsPlaying.store(playing);
}

void AudioEngine::startVsWithCountIn() {
    std::lock_guard<std::mutex> lock(mVsMutex);
    if (mVsBufferL.empty()) return;
    mVsPlaying.store(false);
    mVsPlayhead = 0.0;
    mSampleCounter = 0.0;
    mCurrentBeat.store(0);
    mMetroActive.store(true);
    mCountInBeatsRemaining.store(mMetroBeats.load());
}

void AudioEngine::seekVsSeconds(float seconds) {
    std::lock_guard<std::mutex> lock(mVsMutex);
    if (mVsBufferL.empty()) return;
    double sourceSr = static_cast<double>(mSampleRate) * mVsSourceRateRatio;
    double targetFrame = static_cast<double>(seconds) * sourceSr;
    mVsPlayhead = std::clamp(targetFrame, 0.0, static_cast<double>(mVsBufferL.size() - 1));
}

void AudioEngine::setVsVolume(float volume) { mVsVolume.store(std::clamp(volume, 0.0f, 1.5f)); }
void AudioEngine::setVsSpeed(float speed) { mVsSpeed.store(std::clamp(speed, 0.5f, 1.5f)); }

void AudioEngine::setVsLoop(bool enabled, float startSec, float endSec) {
    std::lock_guard<std::mutex> lock(mVsMutex);
    if (mVsBufferL.empty()) {
        mVsLoopEnabled.store(false);
        return;
    }
    double sourceSr = static_cast<double>(mSampleRate) * mVsSourceRateRatio;
    double maxF = static_cast<double>(mVsBufferL.size() - 1);
    double sF = std::clamp(static_cast<double>(startSec) * sourceSr, 0.0, maxF);
    double eF = (endSec <= startSec) ? maxF : std::clamp(static_cast<double>(endSec) * sourceSr, sF + 100.0, maxF);
    mVsLoopStartFrame.store(sF);
    mVsLoopEndFrame.store(eF);
    mVsLoopEnabled.store(enabled);
}

void AudioEngine::setVsBeatSync(bool enabled) { mVsBeatSync.store(enabled); }

float AudioEngine::getVsPositionSec() const {
    std::lock_guard<std::mutex> lock(mVsMutex);
    if (mVsBufferL.empty() || mSampleRate <= 0.0f) return 0.0f;
    double sourceSr = static_cast<double>(mSampleRate) * mVsSourceRateRatio;
    return static_cast<float>(mVsPlayhead / sourceSr);
}

float AudioEngine::getVsDurationSec() const {
    std::lock_guard<std::mutex> lock(mVsMutex);
    if (mVsBufferL.empty() || mSampleRate <= 0.0f) return 0.0f;
    double sourceSr = static_cast<double>(mSampleRate) * mVsSourceRateRatio;
    return static_cast<float>(static_cast<double>(mVsBufferL.size()) / sourceSr);
}

bool AudioEngine::isVsPlaying() const { return mVsPlaying.load(); }

// --- Afinador ---

void AudioEngine::setTunerMode(int mode) {
    mTunerMode.store(mode);
    if (mode == 0) mDetectedPitchHz.store(0.0f);
}

float AudioEngine::getDetectedPitchHz() const { return mDetectedPitchHz.load(); }

void AudioEngine::analyzePitch() {
    int mode = mTunerMode.load();
    if (mode == 0) return;

    float minFreq = (mode == 2) ? 45.0f : 65.0f;
    float maxFreq = (mode == 2) ? 350.0f : 550.0f;
    int minLag = std::max(1, static_cast<int>(mSampleRate / maxFreq));
    int maxLag = std::min(kTunerBufferSize / 2, static_cast<int>(mSampleRate / minFreq));

    float rms = 0.0f;
    for (int i = 0; i < kTunerBufferSize; ++i) {
        rms += mTunerRing[i] * mTunerRing[i];
    }
    rms = std::sqrt(rms / static_cast<float>(kTunerBufferSize));
    if (rms < 0.008f) {
        mDetectedPitchHz.store(0.0f);
        return;
    }

    float bestCorr = 0.0f;
    int bestLag = -1;
    for (int lag = minLag; lag <= maxLag; ++lag) {
        float corr = 0.0f;
        float normA = 0.0f;
        float normB = 0.0f;
        for (int i = 0; i < kTunerBufferSize / 2; ++i) {
            float a = mTunerRing[(mTunerWriteIdx + i) % kTunerBufferSize];
            float b = mTunerRing[(mTunerWriteIdx + i + lag) % kTunerBufferSize];
            corr += a * b;
            normA += a * a;
            normB += b * b;
        }
        float denom = std::sqrt(normA * normB) + 1e-9f;
        float nCorr = corr / denom;
        if (nCorr > bestCorr) {
            bestCorr = nCorr;
            bestLag = lag;
        }
    }

    if (bestCorr > 0.78f && bestLag > 0) {
        mDetectedPitchHz.store(mSampleRate / static_cast<float>(bestLag));
    }
}

// --- Callback Principal (Relógio Mestre 48kHz) ---

oboe::DataCallbackResult AudioEngine::onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) {
    float* outBuffer = static_cast<float*>(audioData);

    // 1. Leitura da Entrada (Momix Mono -> Dual-Mono ou Interface Estéreo)
    if (mInputStream && mInputEnabled) {
        int inCh = mDetectedInChannels.load();
        float tempIn[2048 * 2];
        int32_t framesToRead = std::min(numFrames, 2048);
        auto res = mInputStream->read(tempIn, framesToRead, 0);
        if (res && res.value() > 0) {
            int32_t got = res.value();
            int w = mRingWrite.load(std::memory_order_relaxed);
            for (int32_t i = 0; i < got; ++i) {
                float sL = (inCh >= 2) ? tempIn[i * inCh] : tempIn[i];
                float sR = (inCh >= 2) ? tempIn[i * inCh + 1] : tempIn[i]; // Dual-Mono automático
                mInputRingL[w] = sL;
                mInputRingR[w] = sR;
                w = (w + 1) % kRingSize;
            }
            mRingWrite.store(w, std::memory_order_release);
        }
    }

    // Snapshot de parâmetros para o bloco
    const float trimGain = mInputTrimGain.load();
    const float phaseSign = mPhaseInvert.load() ? -1.0f : 1.0f;
    const bool muteMonitor = mMonitorInputMute.load();
    const bool gateOn = mGateEnabled.load();
    const float gateThresh = mGateThreshold.load();
    const float gateRel = mGateReleaseCoeff.load();
    const bool hpfOn = mHpfEnabled.load();
    const bool eqOn = mEqEnabled.load();
    const bool compOn = mCompEnabled.load();
    const float compThresh = mCompThresholdDb.load();
    const float compRatio = mCompRatio.load();
    const float compMakeup = mCompMakeupGain.load();
    const bool limOn = mLimiterEnabled.load();
    const float limCeil = mLimiterCeiling.load();

    const int clickRoute = mClickRoute.load();
    const int vsRoute = mVsRoute.load();
    const bool metroActive = mMetroActive.load();
    const float bpm = mMetroBpm.load();
    const int beatsPerBar = mMetroBeats.load();
    const int subdiv = mMetroSubdiv.load();
    const bool accentFirst = mMetroAccent.load();
    const float metroVol = mMetroVolume.load();
    const int testTone = mTestToneMode.load();

    const bool recActive = mIsRecording.load();
    const bool recIn = mRecordInput.load();
    const float recInVol = mRecInputVol.load();
    const bool recVs = mRecordVs.load();
    const float recVsVol = mRecVsVol.load();
    const bool recClick = mRecordClick.load();
    const float recClickVol = mRecClickVol.load();

    if (mResetClickRequested.exchange(false)) {
        mSampleCounter = 0.0;
        mCurrentBeat.store(0);
    }
    int nudge = mNudgeSamples.exchange(0);
    if (nudge != 0) {
        mSampleCounter = std::max(0.0, mSampleCounter + static_cast<double>(nudge));
    }

    double samplesPerSubBeat = (60.0 / static_cast<double>(bpm)) * static_cast<double>(mSampleRate) / static_cast<double>(subdiv);
    float blockPeak = 0.0f;
    float blockGrDb = 0.0f;

    std::unique_lock<std::mutex> vsLock(mVsMutex, std::try_to_lock);
    bool hasVs = vsLock.owns_lock() && !mVsBufferL.empty();

    int r = mRingRead.load(std::memory_order_relaxed);
    int w = mRingWrite.load(std::memory_order_acquire);
    int recW = mRecWrite.load(std::memory_order_relaxed);

    for (int32_t i = 0; i < numFrames; ++i) {
        // A. Entrada + Channel Strip Modular
        float inL = 0.0f, inR = 0.0f;
        if (r != w) {
            inL = mInputRingL[r];
            inR = mInputRingR[r];
            r = (r + 1) % kRingSize;
        }

        inL *= trimGain * phaseSign;
        inR *= trimGain * phaseSign;

        float monoDet = std::max(std::abs(inL), std::abs(inR));

        if (gateOn) {
            if (monoDet > gateThresh) {
                mGateEnv = 1.0f;
            } else {
                mGateEnv *= gateRel;
            }
            inL *= mGateEnv;
            inR *= mGateEnv;
        }

        if (hpfOn) {
            inL = mHpfFilterL.process(inL);
            inR = mHpfFilterR.process(inR);
        }

        if (eqOn) {
            for (int b = 0; b < 5; ++b) {
                inL = mEqBandsL[b].process(inL);
                inR = mEqBandsR[b].process(inR);
            }
        }

        if (compOn) {
            float postEqDet = std::max(std::abs(inL), std::abs(inR));
            mCompEnv = 0.995f * mCompEnv + 0.005f * postEqDet;
            float envDb = 20.0f * std::log10(mCompEnv + 1e-6f);
            float grDb = 0.0f;
            if (envDb > compThresh) {
                float over = envDb - compThresh;
                grDb = over * (1.0f - 1.0f / compRatio);
            }
            float compGain = std::pow(10.0f, -grDb / 20.0f) * compMakeup;
            inL *= compGain;
            inR *= compGain;
            blockGrDb = std::max(blockGrDb, grDb);
        }

        // Pico pós-ganho/EQ para o medidor VU real
        float postPeak = std::max(std::abs(inL), std::abs(inR));
        blockPeak = std::max(blockPeak, postPeak);

        // Alimenta Afinador
        if (mTunerMode.load() != 0) {
            mTunerRing[mTunerWriteIdx] = 0.5f * (inL + inR);
            mTunerWriteIdx = (mTunerWriteIdx + 1) % kTunerBufferSize;
            if (++mTunerDecimateCounter >= 2048) {
                mTunerDecimateCounter = 0;
                analyzePitch();
            }
        }

        // B. Metrônomo & Count-In no Relógio Mestre
        float clickSample = 0.0f;
        if (metroActive) {
            if (mSampleCounter >= samplesPerSubBeat || mSampleCounter == 0.0) {
                if (mSampleCounter >= samplesPerSubBeat) {
                    mSampleCounter -= samplesPerSubBeat;
                }
                int totalSub = (mCurrentBeat.load() * subdiv);
                int beatIdx = (totalSub / subdiv) % beatsPerBar;
                bool isDownbeat = (beatIdx == 0);

                // Count-In: libera VS exatamente no pulso 0 após a contagem
                int countRem = mCountInBeatsRemaining.load();
                if (countRem > 0) {
                    countRem--;
                    mCountInBeatsRemaining.store(countRem);
                    if (countRem == 0 && hasVs) {
                        mVsPlayhead = 0.0;
                        mVsPlaying.store(true);
                    }
                }

                mClickBeepFreq = (accentFirst && isDownbeat) ? 1480.0f : 980.0f;
                mClickBeepRemaining = static_cast<int>(mSampleRate * 0.032f);
                mClickPhase = 0.0f;
                mCurrentBeat.store((beatIdx + 1) % beatsPerBar);
            }
            mSampleCounter += 1.0;

            if (mClickBeepRemaining > 0) {
                float env = static_cast<float>(mClickBeepRemaining) / (mSampleRate * 0.032f);
                clickSample = std::sin(mClickPhase) * env * metroVol * 0.65f;
                mClickPhase += 2.0f * static_cast<float>(M_PI) * mClickBeepFreq / mSampleRate;
                mClickBeepRemaining--;
            }
        }

        // C. Player de VS com Reamostragem Exata
        float vsL = 0.0f, vsR = 0.0f;
        if (hasVs && mVsPlaying.load()) {
            size_t idx0 = static_cast<size_t>(mVsPlayhead);
            size_t idx1 = std::min(idx0 + 1, mVsBufferL.size() - 1);
            float frac = static_cast<float>(mVsPlayhead - static_cast<double>(idx0));
            float vol = mVsVolume.load();

            vsL = (mVsBufferL[idx0] * (1.0f - frac) + mVsBufferL[idx1] * frac) * vol;
            vsR = (mVsBufferR[idx0] * (1.0f - frac) + mVsBufferR[idx1] * frac) * vol;

            double step = mVsSourceRateRatio * static_cast<double>(mVsSpeed.load());
            mVsPlayhead += step;

            if (mVsLoopEnabled.load() && mVsPlayhead >= mVsLoopEndFrame.load()) {
                mVsPlayhead = mVsLoopStartFrame.load();
            } else if (mVsPlayhead >= static_cast<double>(mVsBufferL.size() - 1)) {
                mVsPlayhead = 0.0;
                mVsPlaying.store(false);
            }
        }

        // D. Matriz de Gravação com Volumes Individuais + Limiter Dedicado
        if (recActive) {
            float recMixL = 0.0f;
            float recMixR = 0.0f;
            if (recIn) {
                recMixL += inL * recInVol;
                recMixR += inR * recInVol;
            }
            if (recVs) {
                recMixL += vsL * recVsVol;
                recMixR += vsR * recVsVol;
            }
            if (recClick) {
                recMixL += clickSample * recClickVol;
                recMixR += clickSample * recClickVol;
            }
            // Limiter dedicado da gravação (-1.0 dBFS) para nunca clipar o arquivo
            recMixL = std::clamp(recMixL, -0.89125f, 0.89125f);
            recMixR = std::clamp(recMixR, -0.89125f, 0.89125f);

            mRecRingL[recW] = recMixL;
            mRecRingR[recW] = recMixR;
            recW = (recW + 1) % kRecBufferFrames;
        }

        // E. Matriz de Saída (Monitoramento no Fone / Cabo Y L-R)
        if (mOutputEnabled && outBuffer != nullptr) {
            float outL = 0.0f;
            float outR = 0.0f;

            if (!muteMonitor) {
                outL += inL;
                outR += inR;
            }

            if (clickRoute == 1 || clickRoute == 3) outL += clickSample;
            if (clickRoute == 2 || clickRoute == 3) outR += clickSample;

            float vsMono = 0.5f * (vsL + vsR);
            if (vsRoute == 1) outL += vsMono;
            else if (vsRoute == 2) outR += vsMono;
            else if (vsRoute == 3) {
                outL += vsL;
                outR += vsR;
            }

            if (testTone != 0) {
                float tone = std::sin(mTestTonePhase) * 0.25f;
                mTestTonePhase += 2.0f * static_cast<float>(M_PI) * 440.0f / mSampleRate;
                if (testTone == 1) outL = tone;
                else if (testTone == 2) outR = tone;
            }

            if (limOn) {
                outL = std::clamp(outL, -limCeil, limCeil);
                outR = std::clamp(outR, -limCeil, limCeil);
            }

            outBuffer[i * 2] = outL;
            outBuffer[i * 2 + 1] = outR;
        }
    }

    mRingRead.store(r, std::memory_order_release);
    if (recActive) {
        mRecWrite.store(recW, std::memory_order_release);
    }

    float peakDb = (blockPeak > 1e-5f) ? (20.0f * std::log10(blockPeak)) : -96.0f;
    mInputPeakDb.store(peakDb);
    mGainReductionDb.store(blockGrDb);

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) {
    mEngineRunning.store(false);
}

// --- Gravador WAV Blindado (3 Qualidades + Atualização de Cabeçalho a cada 10s) ---

bool AudioEngine::startRecording(const std::string& directory, const std::string& baseName, int chapterMinutes, int formatMode) {
    if (mIsRecording.load()) return true;

    mRecDir = directory;
    mRecBaseName = baseName;
    mRecFormatMode.store(std::clamp(formatMode, 0, 2));
    mChapterIndex.store(1);
    mSplitRequested.store(false);
    mRecRead.store(0);
    mRecWrite.store(0);

    mMaxFramesPerChapter = (chapterMinutes > 0)
        ? static_cast<uint64_t>(chapterMinutes) * 60ULL * static_cast<uint64_t>(mSampleRate)
        : 0ULL;

    mIsRecording.store(true);
    mWriterThread = std::thread(&AudioEngine::writerLoop, this);
    return true;
}

void AudioEngine::setRecordMatrix(bool recInput, float inVol, bool recVs, float vsVol, bool recClick, float clickVol) {
    mRecordInput.store(recInput);
    mRecInputVol.store(std::clamp(inVol, 0.0f, 1.5f));
    mRecordVs.store(recVs);
    mRecVsVol.store(std::clamp(vsVol, 0.0f, 1.5f));
    mRecordClick.store(recClick);
    mRecClickVol.store(std::clamp(clickVol, 0.0f, 1.5f));
}

void AudioEngine::splitNewChapter() {
    if (mIsRecording.load()) {
        mSplitRequested.store(true);
    }
}

void AudioEngine::stopRecording() {
    if (!mIsRecording.exchange(false)) return;
    if (mWriterThread.joinable()) {
        mWriterThread.join();
    }
}

void AudioEngine::writeWavHeader(FILE* f, uint32_t dataBytes, int channels, int bitsPerSample) {
    uint32_t sampleRate = static_cast<uint32_t>(mSampleRate);
    uint16_t blockAlign = static_cast<uint16_t>(channels * (bitsPerSample / 8));
    uint32_t byteRate = sampleRate * blockAlign;
    uint32_t riffSize = 36 + dataBytes;
    uint16_t audioFormat = 1; // PCM
    uint16_t numChannels = static_cast<uint16_t>(channels);
    uint16_t bps = static_cast<uint16_t>(bitsPerSample);
    uint32_t fmtSize = 16;

    std::fwrite("RIFF", 1, 4, f);
    std::fwrite(&riffSize, 4, 1, f);
    std::fwrite("WAVEfmt ", 1, 8, f);
    std::fwrite(&fmtSize, 4, 1, f);
    std::fwrite(&audioFormat, 2, 1, f);
    std::fwrite(&numChannels, 2, 1, f);
    std::fwrite(&sampleRate, 4, 1, f);
    std::fwrite(&byteRate, 4, 1, f);
    std::fwrite(&blockAlign, 2, 1, f);
    std::fwrite(&bps, 2, 1, f);
    std::fwrite("data", 1, 4, f);
    std::fwrite(&dataBytes, 4, 1, f);
}

void AudioEngine::writerLoop() {
    int mode = mRecFormatMode.load();
    int channels = (mode == 2) ? 1 : 2;
    int bits = (mode == 0) ? 24 : 16;
    int bytesPerFrame = channels * (bits / 8);

    auto openChapterFile = [&](int chap) -> FILE* {
        char path[512];
        std::snprintf(path, sizeof(path), "%s/%s_Cap%02d.wav", mRecDir.c_str(), mRecBaseName.c_str(), chap);
        FILE* f = std::fopen(path, "wb");
        if (f) {
            writeWavHeader(f, 0, channels, bits);
            std::fflush(f);
        }
        return f;
    };

    int currentChap = mChapterIndex.load();
    FILE* file = openChapterFile(currentChap);
    uint32_t bytesWritten = 0;
    uint32_t framesSinceHeaderFlush = 0;
    const uint32_t flushIntervalFrames = static_cast<uint32_t>(mSampleRate) * 10; // A cada 10s
    mFramesInCurrentChapter = 0;

    uint8_t byteBuf[4096 * 6];

    while (mIsRecording.load() || mRecRead.load() != mRecWrite.load()) {
        int r = mRecRead.load(std::memory_order_relaxed);
        int w = mRecWrite.load(std::memory_order_acquire);

        if (r == w) {
            std::this_thread::sleep_for(std::chrono::milliseconds(5));
            continue;
        }

        int batch = 0;
        while (r != w && batch < 4096) {
            float l = mRecRingL[r];
            float right = mRecRingR[r];
            r = (r + 1) % kRecBufferFrames;

            if (mode == 0) {
                // 24-bit Estéreo
                int32_t il = static_cast<int32_t>(l * 8388607.0f);
                int32_t ir = static_cast<int32_t>(right * 8388607.0f);
                int off = batch * 6;
                byteBuf[off + 0] = static_cast<uint8_t>(il & 0xFF);
                byteBuf[off + 1] = static_cast<uint8_t>((il >> 8) & 0xFF);
                byteBuf[off + 2] = static_cast<uint8_t>((il >> 16) & 0xFF);
                byteBuf[off + 3] = static_cast<uint8_t>(ir & 0xFF);
                byteBuf[off + 4] = static_cast<uint8_t>((ir >> 8) & 0xFF);
                byteBuf[off + 5] = static_cast<uint8_t>((ir >> 16) & 0xFF);
            } else if (mode == 1) {
                // 16-bit Estéreo
                int16_t il = static_cast<int16_t>(l * 32767.0f);
                int16_t ir = static_cast<int16_t>(right * 32767.0f);
                int off = batch * 4;
                std::memcpy(&byteBuf[off], &il, 2);
                std::memcpy(&byteBuf[off + 2], &ir, 2);
            } else {
                // 16-bit Mono (Ideal para Joyo Momix / Show Longo)
                int16_t im = static_cast<int16_t>(0.5f * (l + right) * 32767.0f);
                int off = batch * 2;
                std::memcpy(&byteBuf[off], &im, 2);
            }
            batch++;
        }
        mRecRead.store(r, std::memory_order_release);

        if (file && batch > 0) {
            uint32_t chunkBytes = static_cast<uint32_t>(batch * bytesPerFrame);
            std::fwrite(byteBuf, 1, chunkBytes, file);
            bytesWritten += chunkBytes;
            mFramesInCurrentChapter += batch;
            framesSinceHeaderFlush += batch;

            // Atualiza cabeçalho WAV a cada 10s (proteção contra queda de energia/bateria)
            if (framesSinceHeaderFlush >= flushIntervalFrames) {
                long pos = std::ftell(file);
                std::fseek(file, 0, SEEK_SET);
                writeWavHeader(file, bytesWritten, channels, bits);
                std::fseek(file, pos, SEEK_SET);
                std::fflush(file);
                framesSinceHeaderFlush = 0;
            }

            bool timeLimit = (mMaxFramesPerChapter > 0 && mFramesInCurrentChapter >= mMaxFramesPerChapter);
            if (timeLimit || mSplitRequested.exchange(false)) {
                std::fseek(file, 0, SEEK_SET);
                writeWavHeader(file, bytesWritten, channels, bits);
                std::fclose(file);

                currentChap++;
                mChapterIndex.store(currentChap);
                file = openChapterFile(currentChap);
                bytesWritten = 0;
                framesSinceHeaderFlush = 0;
                mFramesInCurrentChapter = 0;
            }
        }
    }

    if (file) {
        std::fseek(file, 0, SEEK_SET);
        writeWavHeader(file, bytesWritten, channels, bits);
        std::fclose(file);
    }
}
