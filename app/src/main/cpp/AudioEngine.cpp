#include "AudioEngine.h"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <sstream>
#include <utility>

namespace {
    constexpr float kPi = 3.14159265358979323846f;
    constexpr float kTwoPi = 6.28318530717958647692f;
    constexpr size_t kPitchBufferSize = 2048;

    inline float clampf(float v, float lo, float hi) {
        return std::max(lo, std::min(hi, v));
    }

    inline int16_t floatToInt16(float sample) {
        float clamped = clampf(sample, -1.0f, 1.0f);
        return static_cast<int16_t>(clamped * 32767.0f);
    }

    void configureBandPass(float centerHz, float q, float sampleRate,
                           float& b0, float& b1, float& b2, float& a1, float& a2) {
        float w0 = kTwoPi * centerHz / std::max(8000.0f, sampleRate);
        float alpha = std::sin(w0) / (2.0f * q);
        float cosw0 = std::cos(w0);
        float a0 = 1.0f + alpha;
        b0 = alpha / a0;
        b1 = 0.0f;
        b2 = -alpha / a0;
        a1 = (-2.0f * cosw0) / a0;
        a2 = (1.0f - alpha) / a0;
    }

    // Utilitarios JSON leves e sem excecoes para .beatmap.json
    size_t findJsonKeyValuePos(const std::string& json, const std::string& key) {
        const std::string needle = "\"" + key + "\"";
        size_t pos = json.find(needle);
        if (pos == std::string::npos) return std::string::npos;
        pos = json.find(':', pos + needle.size());
        if (pos == std::string::npos) return std::string::npos;
        ++pos;
        while (pos < json.size() && (json[pos] == ' ' || json[pos] == '\t' || json[pos] == '\n' || json[pos] == '\r')) {
            ++pos;
        }
        return (pos < json.size()) ? pos : std::string::npos;
    }

    double extractJsonNumber(const std::string& json, const std::string& key, double defaultVal) {
        size_t pos = findJsonKeyValuePos(json, key);
        if (pos == std::string::npos) return defaultVal;
        const char* start = json.c_str() + pos;
        char* endPtr = nullptr;
        double val = std::strtod(start, &endPtr);
        if (endPtr == start || !std::isfinite(val)) return defaultVal;
        return val;
    }

    bool extractJsonBool(const std::string& json, const std::string& key, bool defaultVal) {
        size_t pos = findJsonKeyValuePos(json, key);
        if (pos == std::string::npos) return defaultVal;
        if (json.compare(pos, 4, "true") == 0) return true;
        if (json.compare(pos, 5, "false") == 0) return false;
        return defaultVal;
    }

    std::vector<double> extractJsonDoubleArray(const std::string& json, const std::string& key) {
        std::vector<double> out;
        size_t pos = findJsonKeyValuePos(json, key);
        if (pos == std::string::npos || json[pos] != '[') return out;
        size_t closePos = json.find(']', pos + 1);
        if (closePos == std::string::npos) return out;

        const char* ptr = json.c_str() + pos + 1;
        const char* endLimit = json.c_str() + closePos;
        while (ptr < endLimit) {
            while (ptr < endLimit && (*ptr == ' ' || *ptr == '\t' || *ptr == '\n' || *ptr == '\r' || *ptr == ',')) {
                ++ptr;
            }
            if (ptr >= endLimit) break;
            char* nextPtr = nullptr;
            double v = std::strtod(ptr, &nextPtr);
            if (nextPtr == ptr) {
                ++ptr;
            } else {
                if (std::isfinite(v)) out.push_back(v);
                ptr = nextPtr;
            }
        }
        return out;
    }

    std::vector<int> extractJsonIntArray(const std::string& json, const std::string& key) {
        std::vector<int> out;
        size_t pos = findJsonKeyValuePos(json, key);
        if (pos == std::string::npos || json[pos] != '[') return out;
        size_t closePos = json.find(']', pos + 1);
        if (closePos == std::string::npos) return out;

        const char* ptr = json.c_str() + pos + 1;
        const char* endLimit = json.c_str() + closePos;
        while (ptr < endLimit) {
            while (ptr < endLimit && (*ptr == ' ' || *ptr == '\t' || *ptr == '\n' || *ptr == '\r' || *ptr == ',')) {
                ++ptr;
            }
            if (ptr >= endLimit) break;
            char* nextPtr = nullptr;
            long v = std::strtol(ptr, &nextPtr, 10);
            if (nextPtr == ptr) {
                ++ptr;
            } else {
                out.push_back(static_cast<int>(v));
                ptr = nextPtr;
            }
        }
        return out;
    }
}

AudioEngine::AudioEngine()
    : mPitchWindow(kPitchBufferSize, 0.0f),
      mRecordRing(kRecordRingSize, 0),
      mOutBusRing(kOutBusRingFrames * 2, 0.0f),
      mMonitorRing(kMonitorRingFrames * 2, 0.0f) {
    mBeatAnalysisThread = std::thread(&AudioEngine::beatAnalysisLoop, this);
}

AudioEngine::~AudioEngine() {
    stopEngine();
    {
        std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
        mStopBeatAnalysis = true;
        mBeatAnalysisPending = false;
        ++mBeatAnalysisGeneration;
    }
    mBeatAnalysisCv.notify_one();
    if (mBeatAnalysisThread.joinable()) mBeatAnalysisThread.join();
}

bool AudioEngine::startEngine(bool enableInput, bool enableOutput) {
    std::lock_guard<std::mutex> lock(mStreamLock);
    mInputEnabled.store(enableInput);
    mOutputEnabled.store(enableOutput);

    bool outOk = openOutputStream();
    bool inOk = true;
    if (enableInput) {
        inOk = openInputStream();
    }
    return outOk && inOk;
}

void AudioEngine::stopEngine() {
    std::lock_guard<std::mutex> lock(mStreamLock);
    mIsRecording.store(false);
    mCountInBeatsRemaining.store(0);
    mCountInPrerollActive.store(false);
    closeInputStream();
    closeOutputStream();
}

void AudioEngine::restartOnDeviceChange() {
    std::lock_guard<std::mutex> lock(mStreamLock);
    closeInputStream();
    closeOutputStream();
    openOutputStream();
    if (mInputEnabled.load()) {
        openInputStream();
    }
}

bool AudioEngine::openOutputStream() {
    closeOutputStream();

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setFormat(oboe::AudioFormat::Float)
           ->setChannelCount(oboe::ChannelCount::Stereo)
           ->setSampleRate(48000)
           ->setUsage(oboe::Usage::Media)
           ->setContentType(oboe::ContentType::Music)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    oboe::Result result = builder.openStream(mOutputStream);
    if (result != oboe::Result::OK || !mOutputStream) {
        return false;
    }

    mOutputSampleRate.store(mOutputStream->getSampleRate());
    mOutputStream->setBufferSizeInFrames(mOutputStream->getFramesPerBurst() * 2);

    result = mOutputStream->requestStart();
    return result == oboe::Result::OK;
}

bool AudioEngine::openInputStream() {
    closeInputStream();

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Input)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setFormat(oboe::AudioFormat::I16)
           ->setInputPreset(oboe::InputPreset::Unprocessed)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    oboe::Result result = builder.openStream(mInputStream);
    if (result != oboe::Result::OK || !mInputStream) {
        oboe::AudioStreamBuilder fallbackBuilder;
        fallbackBuilder.setDirection(oboe::Direction::Input)
                       ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                       ->setSharingMode(oboe::SharingMode::Shared)
                       ->setFormat(oboe::AudioFormat::I16)
                       ->setInputPreset(oboe::InputPreset::Generic)
                       ->setDataCallback(this)
                       ->setErrorCallback(this);
        result = fallbackBuilder.openStream(mInputStream);
        if (result != oboe::Result::OK || !mInputStream) {
            return false;
        }
    }

    mInputSampleRate.store(mInputStream->getSampleRate());
    mInputChannelCount.store(std::max(1, static_cast<int>(mInputStream->getChannelCount())));
    mEqDirty.store(true);
    mMonWriteIdx.store(0);
    mMonReadIdx.store(0);

    result = mInputStream->requestStart();
    return result == oboe::Result::OK;
}

void AudioEngine::closeOutputStream() {
    if (mOutputStream) {
        mOutputStream->stop();
        mOutputStream->close();
        mOutputStream.reset();
    }
}

void AudioEngine::closeInputStream() {
    if (mInputStream) {
        mInputStream->stop();
        mInputStream->close();
        mInputStream.reset();
    }
    mInputLevelDb.store(-96.0f);
    mDetectedPitchHz.store(0.0f);
}

bool AudioEngine::isOutputStreamActive() const {
    return mOutputStream && mOutputStream->getState() == oboe::StreamState::Started;
}

bool AudioEngine::isInputStreamActive() const {
    return mInputStream && mInputStream->getState() == oboe::StreamState::Started;
}

void AudioEngine::setInputEnabled(bool enabled) {
    std::lock_guard<std::mutex> lock(mStreamLock);
    mInputEnabled.store(enabled);
    if (enabled) {
        if (!mInputStream || mInputStream->getState() != oboe::StreamState::Started) {
            openInputStream();
        }
    } else {
        closeInputStream();
    }
}

void AudioEngine::setOutputEnabled(bool enabled) {
    mOutputEnabled.store(enabled);
}

void AudioEngine::resetBeatDetector() {
    mFlywheel.resetLiveState(mBpm.load(std::memory_order_relaxed));
    mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);

    mDetLowBpf.reset();
    mDetMidBpf.reset();
    mDetHighBpf.reset();
    mDetClockSec = 0.0;
    mDetHopCounter = 0;
    mDetLowSqAccum = 0.0f;
    mDetMidSqAccum = 0.0f;
    mDetHighSqAccum = 0.0f;
    mDetLowMean = 0.0f;
    mDetMidMean = 0.0f;
    mDetHighMean = 0.0f;
    mDetPrevFlux = 0.0f;
    mDetFluxThreshold = 0.02f;
    mDetLastOnsetSec = -10.0;
    mOnsetCount = 0;
    mOnsetWriteIdx = 0;
    mCandidateBpm = 0.0f;
    mCandidateStableHits = 0;

    if (!mActiveBeatMap.load(std::memory_order_acquire)) {
        mDetectedBpm.store(0.0f, std::memory_order_relaxed);
        mDetectedSubdivision.store(1, std::memory_order_relaxed);
        mDetectedTimeSigNumerator.store(4, std::memory_order_relaxed);
        mDetectedTimeSigDenominator.store(4, std::memory_order_relaxed);
        mCurrentBarNumber.store(1, std::memory_order_relaxed);
        mMapHasMeterChanges.store(false, std::memory_order_relaxed);
        mMapHasSubdivisionChanges.store(false, std::memory_order_relaxed);
        mMapRhythmicConfidenceHigh.store(true, std::memory_order_relaxed);
        mDetectedTernaryGroup.store(false, std::memory_order_relaxed);
    }
    mDetectedBeatCounter.store(0, std::memory_order_relaxed);
}

void AudioEngine::beatAnalysisLoop() {
    for (;;) {
        std::shared_ptr<const std::vector<int16_t>> pcm;
        int channels = 2;
        uint64_t generation = 0;
        {
            std::unique_lock<std::mutex> lock(mBeatAnalysisMutex);
            mBeatAnalysisCv.wait(lock, [this] { return mStopBeatAnalysis || mBeatAnalysisPending; });
            if (mStopBeatAnalysis) return;
            pcm = std::move(mBeatAnalysisPcm);
            channels = mBeatAnalysisChannels;
            generation = mBeatAnalysisGeneration;
            mBeatAnalysisPending = false;
        }
        if (pcm) analyzeVsBeatMap(*pcm, channels, generation);
    }
}

std::unique_ptr<AudioEngine::BeatMap> AudioEngine::buildBeatMapFromVsMap(
        const stagereaper::VsBeatMap& vsMap) const {
    if (!vsMap.valid || vsMap.beatSamples.size() < 4) return nullptr;

    auto map = std::make_unique<BeatMap>();
    map->bpm = clampf(vsMap.primaryBpm, 45.0f, 240.0f);
    map->suggestedSubdivision = std::max(1, std::min(4, vsMap.detectedSubdivision));
    map->primaryTimeSigNumerator = std::max(1, std::min(16, vsMap.primaryTimeSigNumerator));
    map->primaryTimeSigDenominator = (vsMap.primaryTimeSigDenominator == 8) ? 8 : 4;
    map->hasMeterChanges = vsMap.hasMeterChanges;
    map->hasSubdivisionChanges = vsMap.hasSubdivisionChanges;
    map->rhythmicConfidenceHigh = vsMap.rhythmicConfidenceHigh;
    map->ternaryGroup = (map->primaryTimeSigDenominator == 8 && map->primaryTimeSigNumerator == 6) ||
                        (map->suggestedSubdivision == 3);

    const size_t n = vsMap.beatSamples.size();
    map->beatFrames.reserve(n);
    for (int64_t s : vsMap.beatSamples) {
        map->beatFrames.push_back(static_cast<double>(std::max<int64_t>(0, s)));
    }

    map->localBpms.resize(n, map->bpm);
    for (size_t i = 0; i < n && i < vsMap.localBpms.size(); ++i) {
        map->localBpms[i] = clampf(vsMap.localBpms[i], 30.0f, 300.0f);
    }

    map->barNumbers.resize(n, 1);
    for (size_t i = 0; i < n && i < vsMap.barNumbers.size(); ++i) {
        map->barNumbers[i] = std::max(1, vsMap.barNumbers[i]);
    }

    map->beatInBars.resize(n, 1);
    for (size_t i = 0; i < n && i < vsMap.beatInBars.size(); ++i) {
        map->beatInBars[i] = std::max(1, vsMap.beatInBars[i]);
    }

    map->timeSigNumerators.resize(n, map->primaryTimeSigNumerator);
    for (size_t i = 0; i < n && i < vsMap.timeSigNumerators.size(); ++i) {
        map->timeSigNumerators[i] = std::max(1, std::min(16, vsMap.timeSigNumerators[i]));
    }

    map->timeSigDenominators.resize(n, map->primaryTimeSigDenominator);
    for (size_t i = 0; i < n && i < vsMap.timeSigDenominators.size(); ++i) {
        map->timeSigDenominators[i] = (vsMap.timeSigDenominators[i] == 8) ? 8 : 4;
    }

    map->localSubdivisions.resize(n, map->suggestedSubdivision);
    for (size_t i = 0; i < n && i < vsMap.localSubdivisions.size(); ++i) {
        map->localSubdivisions[i] = std::max(1, std::min(4, vsMap.localSubdivisions[i]));
    }

    return map;
}

void AudioEngine::publishBeatMap(std::unique_ptr<BeatMap> map, bool applyImmediately) {
    if (!map || map->beatFrames.size() < 4) return;

    const BeatMap* published = map.get();
    mBeatMapVersions.push_back(std::move(map));

    mDetectedBpm.store(published->bpm, std::memory_order_relaxed);
    mDetectedSubdivision.store(published->suggestedSubdivision, std::memory_order_relaxed);
    mDetectedTimeSigNumerator.store(published->primaryTimeSigNumerator, std::memory_order_relaxed);
    mDetectedTimeSigDenominator.store(published->primaryTimeSigDenominator, std::memory_order_relaxed);
    mCurrentBarNumber.store(1, std::memory_order_relaxed);
    mMapHasMeterChanges.store(published->hasMeterChanges, std::memory_order_relaxed);
    mMapHasSubdivisionChanges.store(published->hasSubdivisionChanges, std::memory_order_relaxed);
    mMapRhythmicConfidenceHigh.store(published->rhythmicConfidenceHigh, std::memory_order_relaxed);
    mDetectedTernaryGroup.store(published->ternaryGroup, std::memory_order_relaxed);

    const bool autoSync = mAutoSyncBpmEnabled.load(std::memory_order_relaxed) &&
                          mAutoSyncSource.load(std::memory_order_relaxed) != SYNC_SRC_INPUT;

    if (applyImmediately || autoSync) {
        mBpm.store(published->bpm, std::memory_order_relaxed);
        mFlywheel.resetLiveState(published->bpm);

        if (!mUserTimeSigOverride.load(std::memory_order_relaxed)) {
            mTimeSigNumerator.store(published->primaryTimeSigNumerator, std::memory_order_relaxed);
            mTimeSigDenominator.store(published->primaryTimeSigDenominator, std::memory_order_relaxed);
        }
        if (!mUserSubdivOverride.load(std::memory_order_relaxed)) {
            mSubdivision.store(published->suggestedSubdivision, std::memory_order_relaxed);
        }
    }

    mNextBeatMapIndex.store(0, std::memory_order_relaxed);
    mMapSubdivisionTick.store(0, std::memory_order_relaxed);
    mActiveBeatMap.store(published, std::memory_order_release);

    if (mMetronomePlaying.load(std::memory_order_relaxed) && mVsPlaying.load(std::memory_order_relaxed)) {
        alignClickToVsPosition(mVsPlayheadFrame.load(std::memory_order_relaxed));
    }
}

void AudioEngine::analyzeVsBeatMap(const std::vector<int16_t>& pcm, int channels, uint64_t generation) {
    // Análise offline em 48 kHz em duas passadas usando SmartBeatFlywheel:
    // Passada 1: Grade de pulso blindada contra pedal duplo + intros sem bateria
    // Passada 2: Compasso dinamico (4/4, 3/4, 6/8, 5/4) com histerese de 2 compassos + subdivisao por trecho
    constexpr double kSampleRate = 48000.0;
    if (channels <= 0 || pcm.size() < static_cast<size_t>(channels * 48000 * 2)) return;

    const size_t totalSamples = pcm.size();
    const int64_t frameCount = static_cast<int64_t>(totalSamples / static_cast<size_t>(channels));

    std::vector<float> floatPcm(totalSamples);
    for (size_t i = 0; i < totalSamples; ++i) {
        floatPcm[i] = static_cast<float>(pcm[i]) / 32768.0f;
    }

    stagereaper::VsBeatMap vsMap = stagereaper::SmartBeatFlywheel::analyzeVsPcm(
        floatPcm.data(),
        frameCount,
        channels,
        kSampleRate
    );

    auto map = buildBeatMapFromVsMap(vsMap);
    if (!map) return;

    {
        std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
        if (mStopBeatAnalysis || generation != mBeatAnalysisGeneration) return;
        publishBeatMap(std::move(map), false);
    }
}

std::string AudioEngine::exportVsBeatMapJson() const {
    const BeatMap* map = mActiveBeatMap.load(std::memory_order_acquire);
    if (!map || map->beatFrames.size() < 4) {
        return "";
    }

    std::ostringstream oss;
    oss.precision(6);
    oss << std::fixed;
    oss << "{\n";
    oss << "  \"version\": 2,\n";
    oss << "  \"primaryBpm\": " << map->bpm << ",\n";
    oss << "  \"detectedSubdivision\": " << map->suggestedSubdivision << ",\n";
    oss << "  \"primaryTimeSigNumerator\": " << map->primaryTimeSigNumerator << ",\n";
    oss << "  \"primaryTimeSigDenominator\": " << map->primaryTimeSigDenominator << ",\n";
    oss << "  \"hasMeterChanges\": " << (map->hasMeterChanges ? "true" : "false") << ",\n";
    oss << "  \"hasSubdivisionChanges\": " << (map->hasSubdivisionChanges ? "true" : "false") << ",\n";
    oss << "  \"rhythmicConfidenceHigh\": " << (map->rhythmicConfidenceHigh ? "true" : "false") << ",\n";
    oss << "  \"ternaryGroup\": " << (map->ternaryGroup ? "true" : "false") << ",\n";

    auto writeDoubleArr = [&](const char* name, const std::vector<double>& arr, bool trailingComma) {
        oss << "  \"" << name << "\": [";
        for (size_t i = 0; i < arr.size(); ++i) {
            if (i > 0) oss << ",";
            oss << arr[i];
        }
        oss << "]" << (trailingComma ? ",\n" : "\n");
    };

    auto writeFloatArr = [&](const char* name, const std::vector<float>& arr, bool trailingComma) {
        oss << "  \"" << name << "\": [";
        for (size_t i = 0; i < arr.size(); ++i) {
            if (i > 0) oss << ",";
            oss << arr[i];
        }
        oss << "]" << (trailingComma ? ",\n" : "\n");
    };

    auto writeIntArr = [&](const char* name, const std::vector<int>& arr, bool trailingComma) {
        oss << "  \"" << name << "\": [";
        for (size_t i = 0; i < arr.size(); ++i) {
            if (i > 0) oss << ",";
            oss << arr[i];
        }
        oss << "]" << (trailingComma ? ",\n" : "\n");
    };

    writeDoubleArr("beatFrames", map->beatFrames, true);
    writeFloatArr("localBpms", map->localBpms, true);
    writeIntArr("barNumbers", map->barNumbers, true);
    writeIntArr("beatInBars", map->beatInBars, true);
    writeIntArr("timeSigNumerators", map->timeSigNumerators, true);
    writeIntArr("timeSigDenominators", map->timeSigDenominators, true);
    writeIntArr("localSubdivisions", map->localSubdivisions, false);
    oss << "}";

    return oss.str();
}

bool AudioEngine::importVsBeatMapJson(const std::string& jsonStr) {
    if (jsonStr.empty()) return false;

    std::vector<double> beatFrames = extractJsonDoubleArray(jsonStr, "beatFrames");
    if (beatFrames.size() < 4) return false;

    stagereaper::VsBeatMap vsMap;
    vsMap.primaryBpm = clampf(static_cast<float>(extractJsonNumber(jsonStr, "primaryBpm", 120.0)), 45.0f, 240.0f);
    vsMap.detectedSubdivision = std::max(1, std::min(4, static_cast<int>(extractJsonNumber(jsonStr, "detectedSubdivision", 1.0))));
    vsMap.primaryTimeSigNumerator = std::max(1, std::min(16, static_cast<int>(extractJsonNumber(jsonStr, "primaryTimeSigNumerator", 4.0))));
    int den = static_cast<int>(extractJsonNumber(jsonStr, "primaryTimeSigDenominator", 4.0));
    vsMap.primaryTimeSigDenominator = (den == 8) ? 8 : 4;
    vsMap.hasMeterChanges = extractJsonBool(jsonStr, "hasMeterChanges", false);
    vsMap.hasSubdivisionChanges = extractJsonBool(jsonStr, "hasSubdivisionChanges", false);
    vsMap.rhythmicConfidenceHigh = extractJsonBool(jsonStr, "rhythmicConfidenceHigh", true);

    const size_t n = beatFrames.size();
    vsMap.beatSamples.reserve(n);
    for (double f : beatFrames) {
        vsMap.beatSamples.push_back(static_cast<int64_t>(std::llround(std::max(0.0, f))));
    }

    std::vector<double> localBpmsD = extractJsonDoubleArray(jsonStr, "localBpms");
    vsMap.localBpms.resize(n, vsMap.primaryBpm);
    for (size_t i = 0; i < n && i < localBpmsD.size(); ++i) {
        vsMap.localBpms[i] = clampf(static_cast<float>(localBpmsD[i]), 30.0f, 300.0f);
    }

    vsMap.barNumbers = extractJsonIntArray(jsonStr, "barNumbers");
    vsMap.beatInBars = extractJsonIntArray(jsonStr, "beatInBars");
    vsMap.timeSigNumerators = extractJsonIntArray(jsonStr, "timeSigNumerators");
    vsMap.timeSigDenominators = extractJsonIntArray(jsonStr, "timeSigDenominators");
    vsMap.localSubdivisions = extractJsonIntArray(jsonStr, "localSubdivisions");

    if (vsMap.barNumbers.size() != n || vsMap.beatInBars.size() != n ||
        vsMap.timeSigNumerators.size() != n || vsMap.timeSigDenominators.size() != n ||
        vsMap.localSubdivisions.size() != n) {
        stagereaper::SmartBeatFlywheel::rebuildBarMetadata(vsMap);
    }

    vsMap.valid = true;
    auto map = buildBeatMapFromVsMap(vsMap);
    if (!map) return false;

    {
        std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
        // Cancela analise redundante em segundo plano se o JSON em cache ja foi carregado
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPending = false;
        mBeatAnalysisPcm.reset();
        publishBeatMap(std::move(map), false);
    }
    return true;
}

void AudioEngine::updateDetectorFilters(float sampleRate) {
    if (std::abs(sampleRate - mDetFilterSampleRate) < 1.0f) return;
    mDetFilterSampleRate = sampleRate;
    configureBandPass(90.0f, 1.15f, sampleRate,
                      mDetLowBpf.b0, mDetLowBpf.b1, mDetLowBpf.b2, mDetLowBpf.a1, mDetLowBpf.a2);
    configureBandPass(750.0f, 1.05f, sampleRate,
                      mDetMidBpf.b0, mDetMidBpf.b1, mDetMidBpf.b2, mDetMidBpf.a1, mDetMidBpf.a2);
    configureBandPass(5000.0f, 1.25f, sampleRate,
                      mDetHighBpf.b0, mDetHighBpf.b1, mDetHighBpf.b2, mDetHighBpf.a1, mDetHighBpf.a2);
    mDetLowBpf.reset();
    mDetMidBpf.reset();
    mDetHighBpf.reset();
}

void AudioEngine::feedBeatDetectorSample(float monoSample, float sampleRate, bool isVsSource) {
    const int srcMode = mAutoSyncSource.load(std::memory_order_relaxed);
    if (isVsSource) {
        if (srcMode == SYNC_SRC_INPUT) return;
    } else if (srcMode != SYNC_SRC_INPUT) {
        return;
    }

    updateDetectorFilters(sampleRate);

    float lowS = mDetLowBpf.process(monoSample);
    float midS = mDetMidBpf.process(monoSample);
    float highS = mDetHighBpf.process(monoSample);

    int bandMode = mAutoSyncBandMode.load(std::memory_order_relaxed);
    float focusedSample = monoSample;
    if (bandMode == SYNC_BAND_LOW) {
        focusedSample = 0.85f * lowS + 0.15f * monoSample;
    } else if (bandMode == SYNC_BAND_MID) {
        focusedSample = 0.85f * midS + 0.15f * monoSample;
    } else if (bandMode == SYNC_BAND_HIGH) {
        focusedSample = 0.85f * highS + 0.15f * monoSample;
    }

    // Alimenta o SmartBeatFlywheel em tempo real (zero alocacao de memoria, lock-free)
    mFlywheel.processLiveMonoFrames(&focusedSample, 1);

    // Mantem telemetria de transientes (pulso visual do detector)
    mDetLowSqAccum += lowS * lowS;
    mDetMidSqAccum += midS * midS;
    mDetHighSqAccum += highS * highS;
    ++mDetHopCounter;

    const int hopSize = std::max(32, static_cast<int>(sampleRate / 200.0f));
    if (mDetHopCounter < hopSize) return;

    float invHop = 1.0f / static_cast<float>(mDetHopCounter);
    float eLow = std::sqrt(mDetLowSqAccum * invHop);
    float eMid = std::sqrt(mDetMidSqAccum * invHop);
    float eHigh = std::sqrt(mDetHighSqAccum * invHop);
    mDetLowSqAccum = 0.0f;
    mDetMidSqAccum = 0.0f;
    mDetHighSqAccum = 0.0f;

    double hopSec = static_cast<double>(mDetHopCounter) / static_cast<double>(sampleRate);
    mDetHopCounter = 0;
    mDetClockSec += hopSec;

    mDetLowMean = 0.965f * mDetLowMean + 0.035f * eLow;
    mDetMidMean = 0.965f * mDetMidMean + 0.035f * eMid;
    mDetHighMean = 0.965f * mDetHighMean + 0.035f * eHigh;

    float sens = clampf(mAutoSyncSensitivity.load(std::memory_order_relaxed), 0.10f, 1.0f);
    float threshScale = 1.62f - (sens * 0.48f);

    float fluxLow = std::max(0.0f, eLow - mDetLowMean * threshScale);
    float fluxMid = std::max(0.0f, eMid - mDetMidMean * (threshScale + 0.06f));
    float fluxHigh = std::max(0.0f, eHigh - mDetHighMean * (threshScale + 0.14f));

    float wLow = 1.35f, wMid = 1.00f, wHigh = 0.55f;
    if (bandMode == SYNC_BAND_LOW) {
        wLow = 2.00f; wMid = 0.25f; wHigh = 0.10f;
    } else if (bandMode == SYNC_BAND_MID) {
        wLow = 0.35f; wMid = 1.90f; wHigh = 0.30f;
    } else if (bandMode == SYNC_BAND_HIGH) {
        wLow = 0.20f; wMid = 0.40f; wHigh = 1.85f;
    } else if (isVsSource) {
        wLow = 1.55f;
    }

    float totalFlux = (wLow * fluxLow) + (wMid * fluxMid) + (wHigh * fluxHigh);
    float minFloor = isVsSource ? 0.007f : (0.018f - sens * 0.010f);
    mDetFluxThreshold = std::max(minFloor, mDetFluxThreshold * 0.972f);

    if (totalFlux > mDetFluxThreshold &&
        totalFlux >= mDetPrevFlux &&
        (mDetClockSec - mDetLastOnsetSec) >= 0.240) {

        mDetFluxThreshold = totalFlux * 1.24f;
        mDetLastOnsetSec = mDetClockSec;
        mDetectedBeatCounter.fetch_add(1, std::memory_order_relaxed);
    }
    mDetPrevFlux = totalFlux;

    // Atualiza BPM e micro-fase a partir do Volante de Inercia + Janela Gaussiana
    if (mFlywheel.isLiveLocked()) {
        float fwBpm = clampf(mFlywheel.getLiveBpm(), 55.0f, 220.0f);
        float roundedBpm = std::round(fwBpm * 10.0f) / 10.0f;
        mDetectedBpm.store(roundedBpm, std::memory_order_relaxed);

        if (mAutoSyncBpmEnabled.load(std::memory_order_relaxed) && !mFlywheel.isCoasting()) {
            float currentBpm = mBpm.load(std::memory_order_relaxed);
            float diff = roundedBpm - currentBpm;
            if (std::abs(diff) >= 0.3f) {
                float stepBpm = clampf(diff, -4.0f, 4.0f);
                float nextBpm = std::round((currentBpm + stepBpm) * 10.0f) / 10.0f;
                mBpm.store(nextBpm, std::memory_order_relaxed);
            }
        }
    }

    int64_t nudge48k = mFlywheel.consumePhaseCorrectionSamples();
    if (nudge48k != 0 && mAutoSyncBpmEnabled.load(std::memory_order_relaxed) && !mFlywheel.isCoasting()) {
        double outSr = static_cast<double>(std::max(8000, mOutputSampleRate.load(std::memory_order_relaxed)));
        int64_t nudgeOut = static_cast<int64_t>(std::llround(
            (static_cast<double>(nudge48k) / stagereaper::SmartBeatFlywheel::kSampleRate) * outSr
        ));
        if (nudgeOut != 0) {
            mPendingPhaseNudgeSamples.fetch_add(nudgeOut, std::memory_order_relaxed);
        }
    }
}

void AudioEngine::evaluateOnsetTempo() {
    // Mantido por compatibilidade de assinatura; o calculo ao vivo agora e executado
    // diretamente pelo SmartBeatFlywheel em feedBeatDetectorSample().
}

void AudioEngine::alignClickToVsPosition(double vsFrame48k) {
    const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
    if (beatMap && !beatMap->beatFrames.empty()) {
        const auto it = std::lower_bound(beatMap->beatFrames.begin(), beatMap->beatFrames.end(), vsFrame48k);
        const int idx = static_cast<int>(it - beatMap->beatFrames.begin());
        const int prevIdx = std::max(0, std::min(static_cast<int>(beatMap->beatFrames.size()) - 1, idx - 1));

        mNextBeatMapIndex.store(idx, std::memory_order_release);
        mMapSubdivisionTick.store(0, std::memory_order_release);

        if (prevIdx < static_cast<int>(beatMap->barNumbers.size())) {
            mCurrentBarNumber.store(beatMap->barNumbers[static_cast<size_t>(prevIdx)], std::memory_order_relaxed);
        }
        if (prevIdx < static_cast<int>(beatMap->timeSigNumerators.size()) &&
            prevIdx < static_cast<int>(beatMap->timeSigDenominators.size())) {
            const int mapNum = beatMap->timeSigNumerators[static_cast<size_t>(prevIdx)];
            const int mapDen = beatMap->timeSigDenominators[static_cast<size_t>(prevIdx)];
            mDetectedTimeSigNumerator.store(mapNum, std::memory_order_relaxed);
            mDetectedTimeSigDenominator.store(mapDen, std::memory_order_relaxed);
            if (!mUserTimeSigOverride.load(std::memory_order_relaxed)) {
                mTimeSigNumerator.store(mapNum, std::memory_order_relaxed);
                mTimeSigDenominator.store(mapDen, std::memory_order_relaxed);
            }
        }
        if (prevIdx < static_cast<int>(beatMap->localSubdivisions.size())) {
            const int mapSub = beatMap->localSubdivisions[static_cast<size_t>(prevIdx)];
            mDetectedSubdivision.store(mapSub, std::memory_order_relaxed);
            if (!mUserSubdivOverride.load(std::memory_order_relaxed)) {
                mSubdivision.store(mapSub, std::memory_order_relaxed);
            }
        }
        if (prevIdx < static_cast<int>(beatMap->beatInBars.size())) {
            const int curBeatInBar = (idx == 0 && vsFrame48k < beatMap->beatFrames[0] - 240.0)
                ? 0
                : beatMap->beatInBars[static_cast<size_t>(prevIdx)];
            mCurrentBeat.store(curBeatInBar, std::memory_order_relaxed);
        }

        // Calcula o restante exato em amostras de saida ate a proxima batida sem travar o contador
        const double sr = static_cast<double>(std::max(8000, mOutputSampleRate.load()));
        const double rate = std::max(0.1, static_cast<double>(mVsPlaybackRate.load()));
        const int activeSubdiv = std::max(1, mSubdivision.load());
        if (idx < static_cast<int>(beatMap->beatFrames.size())) {
            const double deltaFrames48k = std::max(0.0, beatMap->beatFrames[static_cast<size_t>(idx)] - vsFrame48k);
            const double samplesToBeat = (deltaFrames48k / 48000.0) * sr / rate;
            mClickSampleCounter = samplesToBeat / static_cast<double>(activeSubdiv);
        } else {
            mClickSampleCounter = 0.0;
        }
        mClickSubCounter = 0;
        return;
    }

    const double sr = static_cast<double>(std::max(8000, mOutputSampleRate.load()));
    const double bpm = static_cast<double>(mBpm.load());
    const int num = mTimeSigNumerator.load();
    const int den = mTimeSigDenominator.load();
    const double rate = static_cast<double>(mVsPlaybackRate.load());

    const double effectiveBpm = std::max(15.0, bpm * rate);
    const double samplesPerBeat = (60.0 / effectiveBpm) * (4.0 / static_cast<double>(den)) * sr;
    if (samplesPerBeat <= 1.0) return;

    const double posSec = std::max(0.0, vsFrame48k / 48000.0);
    const double outSamplesAtPos = (posSec / std::max(0.1, rate)) * sr;
    const double totalBeats = outSamplesAtPos / samplesPerBeat;
    const long long wholeBeats = static_cast<long long>(std::floor(totalBeats + 1e-6));
    const double fracBeat = totalBeats - static_cast<double>(wholeBeats);

    if (fracBeat < 0.015) {
        mCurrentBeat.store(static_cast<int>(wholeBeats % num));
        mClickSampleCounter = 0.0;
    } else {
        mCurrentBeat.store(static_cast<int>((wholeBeats % num) + 1));
        mClickSampleCounter = (1.0 - fracBeat) * samplesPerBeat;
    }
    mClickSubCounter = 0;
}

void AudioEngine::setMetronomePlaying(bool playing) {
    bool wasPlaying = mMetronomePlaying.exchange(playing);
    if (playing && !wasPlaying) {
        mCountInBeatsRemaining.store(0);
        mCountInPrerollActive.store(false);
        mClickSubCounter = 0;
        mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
        if (mVsPlaying.load() && mVsTotalFrames > 0) {
            alignClickToVsPosition(mVsPlayheadFrame.load());
        } else {
            mClickSampleCounter = 0.0;
            mCurrentBeat.store(0);
        }
    } else if (!playing) {
        mCountInBeatsRemaining.store(0);
        mCountInPrerollActive.store(false);
        mCurrentBeat.store(0);
        mClickSubCounter = 0;
        mClickBeepRemaining = 0;
        mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
    }
}

void AudioEngine::startCountIn(int bars, bool startVsAfter, bool keepClickAfter) {
    const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
    const bool hasMap = (beatMap && !beatMap->beatFrames.empty());

    int bar1Num = std::max(1, mTimeSigNumerator.load());
    int bar1Den = mTimeSigDenominator.load();

    if (hasMap && !mUserTimeSigOverride.load(std::memory_order_relaxed)) {
        if (!beatMap->timeSigNumerators.empty()) {
            bar1Num = std::max(1, beatMap->timeSigNumerators[0]);
            mTimeSigNumerator.store(bar1Num, std::memory_order_relaxed);
        }
        if (!beatMap->timeSigDenominators.empty()) {
            bar1Den = (beatMap->timeSigDenominators[0] == 8) ? 8 : 4;
            mTimeSigDenominator.store(bar1Den, std::memory_order_relaxed);
        }
    }
    if (hasMap && !mUserSubdivOverride.load(std::memory_order_relaxed)) {
        if (!beatMap->localSubdivisions.empty()) {
            mSubdivision.store(std::max(1, std::min(4, beatMap->localSubdivisions[0])), std::memory_order_relaxed);
        }
    }

    int totalBeats = std::max(1, bars) * bar1Num;
    mStartVsAfterCountIn.store(startVsAfter);
    mKeepClickAfterCountIn.store(keepClickAfter);
    mCountInBeatsRemaining.store(totalBeats);
    mClickSampleCounter = 0.0;
    mClickSubCounter = 0;
    mCurrentBeat.store(0);
    mClickBeepRemaining = 0;
    mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
    mCountInPrerollActive.store(false);
    mCountInPrerollTargetFrame.store(0.0);

    // Pre-rolamento exato ate beatFrames[0] (Compasso 1 do mapa)
    if (startVsAfter && hasMap && mVsTotalFrames > 0) {
        const double beat0Frame48k = std::max(0.0, beatMap->beatFrames[0]);
        double bar1BeatFrames48k = (60.0 / std::max(15.0, static_cast<double>(mBpm.load()))) *
                                   (4.0 / static_cast<double>(bar1Den)) * 48000.0;
        if (beatMap->beatFrames.size() >= 2) {
            const double span = beatMap->beatFrames[1] - beatMap->beatFrames[0];
            if (span > 2000.0) {
                bar1BeatFrames48k = span;
            }
        }

        const double countInSpan48k = static_cast<double>(totalBeats) * bar1BeatFrames48k;
        mCountInPrerollTargetFrame.store(beat0Frame48k, std::memory_order_relaxed);
        mCountInPrerollActive.store(true, std::memory_order_relaxed);

        if (beat0Frame48k >= countInSpan48k) {
            // O VS tem silencio/intro antes do Tempo 1 maior ou igual ao Count-In:
            // inicia o VS antecipado para que o Tempo 1 caia cravado em beatFrames[0].
            const double startFrame = beat0Frame48k - countInSpan48k;
            mVsPlayheadFrame.store(startFrame, std::memory_order_relaxed);
            mNextBeatMapIndex.store(0, std::memory_order_relaxed);
            mVsPlaying.store(true, std::memory_order_relaxed);
        } else {
            // O VS inicia no frame 0 e aguarda o instante exato durante a contagem regressiva
            // para disparar anacruse/intro e cravar beatFrames[0] no Tempo 1 pos-contagem.
            mVsPlayheadFrame.store(0.0, std::memory_order_relaxed);
            mNextBeatMapIndex.store(0, std::memory_order_relaxed);
            mVsPlaying.store(false, std::memory_order_relaxed);
        }
    }

    mMetronomePlaying.store(true);
}

void AudioEngine::setBpm(float bpm) {
    float clamped = clampf(bpm, 30.0f, 300.0f);
    mBpm.store(clamped);
    if (!mAutoSyncBpmEnabled.load(std::memory_order_relaxed)) {
        mFlywheel.forceLockBpm(clamped);
        mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
    }
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
        alignClickToVsPosition(mVsPlayheadFrame.load());
    }
}

void AudioEngine::setManualBpm(float bpm) {
    // Desativa o Auto-Sync imediatamente e trava o BPM no volante
    mAutoSyncBpmEnabled.store(false, std::memory_order_release);
    float clamped = clampf(bpm, 30.0f, 300.0f);
    mBpm.store(clamped, std::memory_order_release);
    mFlywheel.forceLockBpm(clamped);
    mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
        alignClickToVsPosition(mVsPlayheadFrame.load());
    }
}

void AudioEngine::setAutoSyncBpmEnabled(bool enabled) {
    bool wasEnabled = mAutoSyncBpmEnabled.exchange(enabled);
    if (enabled && !wasEnabled) {
        mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
        const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
        const int srcMode = mAutoSyncSource.load(std::memory_order_relaxed);
        if (srcMode != SYNC_SRC_INPUT && beatMap && beatMap->bpm >= 45.0f && beatMap->bpm <= 240.0f) {
            mBpm.store(beatMap->bpm);
            mFlywheel.resetLiveState(beatMap->bpm);
            if (!mUserTimeSigOverride.load(std::memory_order_relaxed)) {
                mTimeSigNumerator.store(beatMap->primaryTimeSigNumerator, std::memory_order_relaxed);
                mTimeSigDenominator.store(beatMap->primaryTimeSigDenominator, std::memory_order_relaxed);
            }
            if (!mUserSubdivOverride.load(std::memory_order_relaxed)) {
                mSubdivision.store(beatMap->suggestedSubdivision, std::memory_order_relaxed);
            }
            if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
                alignClickToVsPosition(mVsPlayheadFrame.load());
            }
            return;
        }

        if (mFlywheel.isLiveLocked()) {
            float fwBpm = clampf(mFlywheel.getLiveBpm(), 55.0f, 220.0f);
            mBpm.store(std::round(fwBpm * 10.0f) / 10.0f);
            return;
        }

        float detected = mDetectedBpm.load();
        if (detected >= 55.0f && detected <= 220.0f) {
            mBpm.store(detected);
            if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
                alignClickToVsPosition(mVsPlayheadFrame.load());
            }
        }
    } else if (!enabled && wasEnabled) {
        mFlywheel.forceLockBpm(mBpm.load(std::memory_order_relaxed));
        mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
    }
}

void AudioEngine::setAutoSyncSource(int sourceMode) {
    int clamped = std::max(SYNC_SRC_AUTO, std::min(SYNC_SRC_INPUT, sourceMode));
    if (mAutoSyncSource.exchange(clamped) != clamped) {
        resetBeatDetector();
    }
}

void AudioEngine::setAutoSyncBandMode(int bandMode) {
    int clamped = std::max(SYNC_BAND_FULL, std::min(SYNC_BAND_HIGH, bandMode));
    if (mAutoSyncBandMode.exchange(clamped) != clamped) {
        resetBeatDetector();
    }
}

void AudioEngine::setAutoSyncSensitivity(float sensitivity) {
    mAutoSyncSensitivity.store(clampf(sensitivity, 0.10f, 1.0f));
}

void AudioEngine::setTimeSignature(int numerator, int denominator) {
    mTimeSigNumerator.store(std::max(1, std::min(16, numerator)));
    mTimeSigDenominator.store(denominator == 8 ? 8 : 4);
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
        alignClickToVsPosition(mVsPlayheadFrame.load());
    }
}

void AudioEngine::setManualTimeSignature(int numerator, int denominator) {
    mUserTimeSigOverride.store(true, std::memory_order_release);
    setTimeSignature(numerator, denominator);
}

void AudioEngine::setSubdivision(int subdivision) {
    mSubdivision.store(std::max(1, std::min(4, subdivision)));
    mClickSubCounter = 0;
}

void AudioEngine::setManualSubdivision(int subdivision) {
    mUserSubdivOverride.store(true, std::memory_order_release);
    setSubdivision(subdivision);
}

void AudioEngine::clearManualRhythmOverrides() {
    mUserTimeSigOverride.store(false, std::memory_order_release);
    mUserSubdivOverride.store(false, std::memory_order_release);
    if (const BeatMap* map = mActiveBeatMap.load(std::memory_order_acquire)) {
        mTimeSigNumerator.store(map->primaryTimeSigNumerator, std::memory_order_relaxed);
        mTimeSigDenominator.store(map->primaryTimeSigDenominator, std::memory_order_relaxed);
        mSubdivision.store(map->suggestedSubdivision, std::memory_order_relaxed);
        if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
            alignClickToVsPosition(mVsPlayheadFrame.load());
        }
    }
}

void AudioEngine::setAccentFirstBeat(bool enabled) {
    mAccentFirstBeat.store(enabled);
}

void AudioEngine::setClickVolume(float volume) {
    mClickVolume.store(clampf(volume, 0.0f, 1.5f));
}

void AudioEngine::setClickRouting(int mode) {
    mClickRouting.store(mode);
}

void AudioEngine::loadVsTrack(const int16_t* interleavedData, int numFrames, int channels) {
    std::lock_guard<std::mutex> lock(mVsLock);
    mVsPlaying.store(false);
    mVsPlayheadFrame.store(0.0);
    mCountInPrerollActive.store(false);
    mUserTimeSigOverride.store(false, std::memory_order_relaxed);
    mUserSubdivOverride.store(false, std::memory_order_relaxed);
    mActiveBeatMap.store(nullptr, std::memory_order_release);
    mNextBeatMapIndex.store(0, std::memory_order_relaxed);
    mMapSubdivisionTick.store(0, std::memory_order_relaxed);
    resetBeatDetector();

    if (!interleavedData || numFrames <= 0 || channels <= 0) {
        mVsBuffer.reset();
        mVsTotalFrames = 0;
        mVsChannels = 2;
        std::lock_guard<std::mutex> analysisLock(mBeatAnalysisMutex);
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPending = false;
        mBeatAnalysisPcm.reset();
        return;
    }
    mVsChannels = channels;
    mVsTotalFrames = numFrames;
    size_t totalSamples = static_cast<size_t>(numFrames) * static_cast<size_t>(channels);
    auto pcm = std::make_shared<std::vector<int16_t>>(interleavedData, interleavedData + totalSamples);
    mVsBuffer = pcm;
    {
        std::lock_guard<std::mutex> analysisLock(mBeatAnalysisMutex);
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPcm = pcm;
        mBeatAnalysisChannels = channels;
        mBeatAnalysisPending = true;
    }
    mBeatAnalysisCv.notify_one();
}

void AudioEngine::unloadVsTrack() {
    std::lock_guard<std::mutex> lock(mVsLock);
    mVsPlaying.store(false);
    mVsPlayheadFrame.store(0.0);
    mCountInPrerollActive.store(false);
    mVsBuffer.reset();
    mVsTotalFrames = 0;
    mActiveBeatMap.store(nullptr, std::memory_order_release);
    mNextBeatMapIndex.store(0, std::memory_order_relaxed);
    mMapSubdivisionTick.store(0, std::memory_order_relaxed);
    resetBeatDetector();
    std::lock_guard<std::mutex> analysisLock(mBeatAnalysisMutex);
    ++mBeatAnalysisGeneration;
    mBeatAnalysisPending = false;
    mBeatAnalysisPcm.reset();
}

void AudioEngine::setVsPlaying(bool playing) {
    bool wasPlaying = mVsPlaying.exchange(playing);
    if (playing && !wasPlaying) {
        resetBeatDetector();
        if (const BeatMap* map = mActiveBeatMap.load(std::memory_order_acquire)) {
            mDetectedBpm.store(map->bpm, std::memory_order_relaxed);
            mDetectedSubdivision.store(map->suggestedSubdivision, std::memory_order_relaxed);
            mDetectedTimeSigNumerator.store(map->primaryTimeSigNumerator, std::memory_order_relaxed);
            mDetectedTimeSigDenominator.store(map->primaryTimeSigDenominator, std::memory_order_relaxed);
            mMapHasMeterChanges.store(map->hasMeterChanges, std::memory_order_relaxed);
            mMapHasSubdivisionChanges.store(map->hasSubdivisionChanges, std::memory_order_relaxed);
            mMapRhythmicConfidenceHigh.store(map->rhythmicConfidenceHigh, std::memory_order_relaxed);
            mDetectedTernaryGroup.store(map->ternaryGroup, std::memory_order_relaxed);

            if (mAutoSyncBpmEnabled.load(std::memory_order_relaxed) &&
                mAutoSyncSource.load(std::memory_order_relaxed) != SYNC_SRC_INPUT) {
                mBpm.store(map->bpm, std::memory_order_relaxed);
                if (!mUserTimeSigOverride.load(std::memory_order_relaxed)) {
                    mTimeSigNumerator.store(map->primaryTimeSigNumerator, std::memory_order_relaxed);
                    mTimeSigDenominator.store(map->primaryTimeSigDenominator, std::memory_order_relaxed);
                }
                if (!mUserSubdivOverride.load(std::memory_order_relaxed)) {
                    mSubdivision.store(map->suggestedSubdivision, std::memory_order_relaxed);
                }
            }
        }
        if (mMetronomePlaying.load() && mCountInBeatsRemaining.load() <= 0) {
            alignClickToVsPosition(mVsPlayheadFrame.load());
        }
    } else if (!playing && wasPlaying) {
        mCountInPrerollActive.store(false);
        resetBeatDetector();
    }
}

void AudioEngine::seekVs(float positionSec) {
    double targetFrame = std::max(0.0, static_cast<double>(positionSec) * 48000.0);
    mVsPlayheadFrame.store(targetFrame);
    mCountInPrerollActive.store(false);
    resetBeatDetector();
    if (const BeatMap* map = mActiveBeatMap.load(std::memory_order_acquire)) {
        mDetectedBpm.store(map->bpm, std::memory_order_relaxed);
        mDetectedSubdivision.store(map->suggestedSubdivision, std::memory_order_relaxed);
        mDetectedTimeSigNumerator.store(map->primaryTimeSigNumerator, std::memory_order_relaxed);
        mDetectedTimeSigDenominator.store(map->primaryTimeSigDenominator, std::memory_order_relaxed);
        mDetectedTernaryGroup.store(map->ternaryGroup, std::memory_order_relaxed);
    }
    if (mMetronomePlaying.load()) {
        alignClickToVsPosition(targetFrame);
    }
}

void AudioEngine::setVsVolume(float volume) {
    mVsVolume.store(clampf(volume, 0.0f, 1.5f));
}

void AudioEngine::setVsRouting(int mode) {
    mVsRouting.store(mode);
}

void AudioEngine::setVsPlaybackRate(float rate) {
    mVsPlaybackRate.store(clampf(rate, 0.5f, 1.5f));
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames > 0) {
        alignClickToVsPosition(mVsPlayheadFrame.load());
    }
}

void AudioEngine::setVsLoop(bool enabled, float startSec, float endSec) {
    mVsLoopEnabled.store(enabled);
    mVsLoopStartSec.store(std::max(0.0f, startSec));
    mVsLoopEndSec.store(std::max(startSec + 0.25f, endSec));
}

float AudioEngine::getVsPositionSec() const {
    return static_cast<float>(mVsPlayheadFrame.load() / 48000.0);
}

float AudioEngine::getVsDurationSec() const {
    return static_cast<float>(mVsTotalFrames) / 48000.0f;
}

void AudioEngine::setMasterVolume(float volume) {
    mMasterVolume.store(clampf(volume, 0.0f, 1.5f));
}

void AudioEngine::setInputMonitorEnabled(bool enabled) {
    mInputMonitorEnabled.store(enabled);
    if (!enabled) {
        mMonReadIdx.store(mMonWriteIdx.load());
    }
}

void AudioEngine::setInputMonitorVolume(float volume) {
    mInputMonitorVolume.store(clampf(volume, 0.0f, 1.5f));
}

void AudioEngine::setInputGainDb(float gainDb) {
    float clamped = clampf(gainDb, -24.0f, 24.0f);
    mInputGainLinear.store(std::pow(10.0f, clamped / 20.0f));
}

void AudioEngine::setEqBandsDb(float lowDb, float midDb, float highDb) {
    mEqLowDb.store(clampf(lowDb, -15.0f, 15.0f));
    mEqMidDb.store(clampf(midDb, -15.0f, 15.0f));
    mEqHighDb.store(clampf(highDb, -15.0f, 15.0f));
    mEqDirty.store(true);
}

void AudioEngine::setDynamics(bool hpfEnabled, bool gateEnabled, bool compEnabled, bool limiterEnabled) {
    mHpfEnabled.store(hpfEnabled);
    mGateEnabled.store(gateEnabled);
    mCompEnabled.store(compEnabled);
    mLimiterEnabled.store(limiterEnabled);
}

void AudioEngine::setGateThresholdDb(float thresholdDb) {
    mGateThresholdDb.store(clampf(thresholdDb, -75.0f, -20.0f));
}

void AudioEngine::playReferenceTone(float freqHz, float durationSec) {
    float sr = static_cast<float>(std::max(8000, mOutputSampleRate.load()));
    mRefToneFreq.store(clampf(freqHz, 30.0f, 2000.0f));
    mRefTonePhase = 0.0f;
    mRefToneSamplesRemaining.store(static_cast<int>(sr * clampf(durationSec, 0.1f, 5.0f)));
}

void AudioEngine::playStartupRockRiff() {
    float sr = static_cast<float>(std::max(8000, mOutputSampleRate.load()));
    mRiffPhase1 = 0.0f;
    mRiffPhase2 = 0.0f;
    mRiffPhase3 = 0.0f;
    mRiffKickPhase = 0.0f;
    mStartupRiffTotalSamples = std::max(1, static_cast<int>(sr * 1.15f));
    mStartupRiffSamplesRemaining.store(mStartupRiffTotalSamples);
}

void AudioEngine::startRecording(bool includeInput, bool includeVs, bool includeClick, bool stereo) {
    mRecWriteIdx.store(0);
    mRecReadIdx.store(0);
    mOutBusWriteIdx.store(0);
    mOutBusReadIdx.store(0);
    mRecIncludeInput.store(includeInput);
    mRecIncludeVs.store(includeVs);
    mRecIncludeClick.store(includeClick);
    mRecStereo.store(stereo);
    mIsRecording.store(true);
}

void AudioEngine::stopRecording() {
    mIsRecording.store(false);
}

int AudioEngine::drainRecordingBuffer(int16_t* outBuffer, int maxSamples) {
    if (!outBuffer || maxSamples <= 0) return 0;
    size_t writeIdx = mRecWriteIdx.load(std::memory_order_acquire);
    size_t readIdx = mRecReadIdx.load(std::memory_order_relaxed);
    size_t available = writeIdx - readIdx;
    if (available == 0) return 0;

    int toRead = std::min(maxSamples, static_cast<int>(available));
    for (int i = 0; i < toRead; ++i) {
        outBuffer[i] = mRecordRing[(readIdx + i) % kRecordRingSize];
    }
    mRecReadIdx.store(readIdx + toRead, std::memory_order_release);
    return toRead;
}

void AudioEngine::pushRecordSamples(const int16_t* samples, int count) {
    if (!mIsRecording.load(std::memory_order_relaxed) || count <= 0) return;
    size_t writeIdx = mRecWriteIdx.load(std::memory_order_relaxed);
    size_t readIdx = mRecReadIdx.load(std::memory_order_acquire);
    size_t freeSpace = kRecordRingSize - (writeIdx - readIdx);
    int toWrite = std::min(count, static_cast<int>(freeSpace));
    for (int i = 0; i < toWrite; ++i) {
        mRecordRing[(writeIdx + i) % kRecordRingSize] = samples[i];
    }
    mRecWriteIdx.store(writeIdx + toWrite, std::memory_order_release);
}

void AudioEngine::pushOutBusFrame(float left, float right) {
    size_t w = mOutBusWriteIdx.load(std::memory_order_relaxed);
    size_t r = mOutBusReadIdx.load(std::memory_order_acquire);
    if ((w - r) >= kOutBusRingFrames) {
        mOutBusReadIdx.store(r + 1, std::memory_order_release);
    }
    size_t slot = (w % kOutBusRingFrames) * 2;
    mOutBusRing[slot] = left;
    mOutBusRing[slot + 1] = right;
    mOutBusWriteIdx.store(w + 1, std::memory_order_release);
}

bool AudioEngine::popOutBusFrame(float& outLeft, float& outRight) {
    size_t w = mOutBusWriteIdx.load(std::memory_order_acquire);
    size_t r = mOutBusReadIdx.load(std::memory_order_relaxed);
    if (w == r) {
        outLeft = 0.0f;
        outRight = 0.0f;
        return false;
    }
    size_t slot = (r % kOutBusRingFrames) * 2;
    outLeft = mOutBusRing[slot];
    outRight = mOutBusRing[slot + 1];
    mOutBusReadIdx.store(r + 1, std::memory_order_release);
    return true;
}

void AudioEngine::pushMonitorFrame(float left, float right) {
    size_t w = mMonWriteIdx.load(std::memory_order_relaxed);
    size_t r = mMonReadIdx.load(std::memory_order_acquire);
    if ((w - r) >= kMonitorRingFrames) {
        mMonReadIdx.store(r + 1, std::memory_order_release);
    }
    size_t slot = (w % kMonitorRingFrames) * 2;
    mMonitorRing[slot] = left;
    mMonitorRing[slot + 1] = right;
    mMonWriteIdx.store(w + 1, std::memory_order_release);
}

bool AudioEngine::popMonitorFrame(float& outLeft, float& outRight) {
    size_t w = mMonWriteIdx.load(std::memory_order_acquire);
    size_t r = mMonReadIdx.load(std::memory_order_relaxed);
    if (w == r) {
        outLeft = 0.0f;
        outRight = 0.0f;
        return false;
    }
    size_t slot = (r % kMonitorRingFrames) * 2;
    outLeft = mMonitorRing[slot];
    outRight = mMonitorRing[slot + 1];
    mMonReadIdx.store(r + 1, std::memory_order_release);
    return true;
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames) {
    if (!audioStream || !audioData || numFrames <= 0) {
        return oboe::DataCallbackResult::Continue;
    }

    if (audioStream->getDirection() == oboe::Direction::Output) {
        renderOutputFrames(static_cast<float*>(audioData), numFrames);
    } else {
        processInputFrames(
                static_cast<const int16_t*>(audioData),
                numFrames,
                std::max(1, static_cast<int>(audioStream->getChannelCount())));
    }
    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) {
    if (error == oboe::Result::ErrorDisconnected) {
        restartOnDeviceChange();
    }
}

void AudioEngine::renderOutputFrames(float* outStereo, int32_t numFrames) {
    std::memset(outStereo, 0, sizeof(float) * static_cast<size_t>(numFrames) * 2);

    const float sr = static_cast<float>(std::max(8000, mOutputSampleRate.load()));
    const bool outEnabled = mOutputEnabled.load();
    const float masterVol = outEnabled ? mMasterVolume.load() : 0.0f;

    int num = mTimeSigNumerator.load();
    int den = mTimeSigDenominator.load();
    int subdiv = std::max(1, mSubdivision.load());
    const bool accentFirst = mAccentFirstBeat.load();
    const float clickVol = mClickVolume.load();
    const int clickRoute = mClickRouting.load();

    const float vsVol = mVsVolume.load();
    const int vsRoute = mVsRouting.load();
    const float vsRate = mVsPlaybackRate.load();
    const bool loopOn = mVsLoopEnabled.load();
    const double loopStartFrame = static_cast<double>(mVsLoopStartSec.load()) * 48000.0;
    const double loopEndFrame = static_cast<double>(mVsLoopEndSec.load()) * 48000.0;
    const double vsStep = (48000.0 / static_cast<double>(sr)) * static_cast<double>(vsRate);

    const bool recording = mIsRecording.load(std::memory_order_relaxed);
    const bool recIn = mRecIncludeInput.load(std::memory_order_relaxed);
    const bool recVs = mRecIncludeVs.load(std::memory_order_relaxed);
    const bool recClick = mRecIncludeClick.load(std::memory_order_relaxed);
    const bool recStereo = mRecStereo.load(std::memory_order_relaxed);
    const bool inputStreamActive = mInputEnabled.load(std::memory_order_relaxed) && isInputStreamActive();
    const bool monitorOn = mInputMonitorEnabled.load(std::memory_order_relaxed) && inputStreamActive;
    const float monitorVol = mInputMonitorVolume.load(std::memory_order_relaxed);

    const bool userTimeSigLock = mUserTimeSigOverride.load(std::memory_order_relaxed);
    const bool userSubdivLock = mUserSubdivOverride.load(std::memory_order_relaxed);

    std::unique_lock<std::mutex> vsLock(mVsLock, std::try_to_lock);
    double playhead = mVsPlayheadFrame.load();

    // Consome micro-correcao de fase da janela gaussiana (modo Ao Vivo) sem saltar batidas
    int64_t livePhaseNudge = mPendingPhaseNudgeSamples.exchange(0, std::memory_order_relaxed);

    int16_t directRecBuf[512];
    int directRecCount = 0;

    for (int32_t i = 0; i < numFrames; ++i) {
        float mixL = 0.0f;
        float mixR = 0.0f;

        float isolatedVsL = 0.0f;
        float isolatedVsR = 0.0f;
        float isolatedClickL = 0.0f;
        float isolatedClickR = 0.0f;

        // 1. Pulso continuo com rastreamento dinamico de compasso, subdivisao e pre-contagem
        if (mMetronomePlaying.load(std::memory_order_relaxed)) {
            const bool vsNow = mVsPlaying.load(std::memory_order_relaxed) && mVsTotalFrames > 0;
            const int countInRem = mCountInBeatsRemaining.load(std::memory_order_relaxed);
            const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
            const bool autoMapActive = mAutoSyncBpmEnabled.load(std::memory_order_relaxed) &&
                    mAutoSyncSource.load(std::memory_order_relaxed) != SYNC_SRC_INPUT &&
                    beatMap && beatMap->beatFrames.size() >= 2;
            const bool useMapCadence = autoMapActive && vsNow && countInRem <= 0;

            double effectiveBpm = (vsNow ? static_cast<double>(mBpm.load()) * vsRate
                                       : static_cast<double>(mBpm.load()));

            // Durante Count-In com BeatMap ativo, usa o intervalo exato do Compasso 1
            if (countInRem > 0 && beatMap && beatMap->beatFrames.size() >= 2) {
                const double span48k = beatMap->beatFrames[1] - beatMap->beatFrames[0];
                if (span48k > 2000.0) {
                    const double bar1Bpm = clampf(
                        static_cast<float>((60.0 / (span48k / 48000.0)) * (4.0 / static_cast<double>(den))),
                        30.0f, 300.0f);
                    effectiveBpm = bar1Bpm * static_cast<double>(vsRate);
                }
            }

            int beatIndex = mNextBeatMapIndex.load(std::memory_order_relaxed);
            if (useMapCadence) {
                const int mapSize = static_cast<int>(beatMap->beatFrames.size());
                while (beatIndex < mapSize && beatMap->beatFrames[static_cast<size_t>(beatIndex)] < playhead - 1.0) {
                    ++beatIndex;
                }
                const int curMapBeatIdx = std::max(0, std::min(mapSize - 1, beatIndex - 1));

                // Atualiza telemetria e compasso/subdivisao dinamicos na posicao atual do VS
                if (curMapBeatIdx < static_cast<int>(beatMap->barNumbers.size())) {
                    mCurrentBarNumber.store(beatMap->barNumbers[static_cast<size_t>(curMapBeatIdx)], std::memory_order_relaxed);
                }
                if (curMapBeatIdx < static_cast<int>(beatMap->timeSigNumerators.size()) &&
                    curMapBeatIdx < static_cast<int>(beatMap->timeSigDenominators.size())) {
                    const int mapNum = beatMap->timeSigNumerators[static_cast<size_t>(curMapBeatIdx)];
                    const int mapDen = beatMap->timeSigDenominators[static_cast<size_t>(curMapBeatIdx)];
                    mDetectedTimeSigNumerator.store(mapNum, std::memory_order_relaxed);
                    mDetectedTimeSigDenominator.store(mapDen, std::memory_order_relaxed);
                    if (!userTimeSigLock) {
                        num = mapNum;
                        den = mapDen;
                        mTimeSigNumerator.store(num, std::memory_order_relaxed);
                        mTimeSigDenominator.store(den, std::memory_order_relaxed);
                    }
                }
                if (curMapBeatIdx < static_cast<int>(beatMap->localSubdivisions.size())) {
                    const int mapSub = beatMap->localSubdivisions[static_cast<size_t>(curMapBeatIdx)];
                    mDetectedSubdivision.store(mapSub, std::memory_order_relaxed);
                    if (!userSubdivLock) {
                        subdiv = mapSub;
                        mSubdivision.store(subdiv, std::memory_order_relaxed);
                    }
                }

                if (beatIndex < mapSize - 1) {
                    const double intervalFrames48k = std::max(
                            1000.0,
                            beatMap->beatFrames[static_cast<size_t>(beatIndex + 1)] -
                            beatMap->beatFrames[static_cast<size_t>(beatIndex)]);
                    const double baseMapBpm = clampf(
                            static_cast<float>((60.0 / (intervalFrames48k / 48000.0)) * (4.0 / static_cast<double>(den))),
                            30.0f, 300.0f);
                    mBpm.store(static_cast<float>(std::round(baseMapBpm * 10.0) / 10.0), std::memory_order_relaxed);
                    mDetectedBpm.store(static_cast<float>(std::round(baseMapBpm * 10.0) / 10.0), std::memory_order_relaxed);
                    effectiveBpm = baseMapBpm * static_cast<double>(vsRate);
                }
                mNextBeatMapIndex.store(beatIndex, std::memory_order_relaxed);
            }

            const int activeSubdiv = (countInRem > 0) ? 1 : subdiv;
            const double samplesPerBeat = (60.0 / std::max(15.0, effectiveBpm)) *
                    (4.0 / static_cast<double>(den)) * static_cast<double>(sr);
            const double samplesPerTick = samplesPerBeat / static_cast<double>(activeSubdiv);

            // Pre-rolamento de anacruse: dispara o VS no instante exato para cravar beatFrames[0]
            if (countInRem > 0 && mCountInPrerollActive.load(std::memory_order_relaxed) &&
                !vsNow && mStartVsAfterCountIn.load(std::memory_order_relaxed) && mVsTotalFrames > 0) {
                const double targetFrame0 = mCountInPrerollTargetFrame.load(std::memory_order_relaxed);
                const double remOutSamples = (static_cast<double>(countInRem - 1) * samplesPerBeat) +
                                             std::max(0.0, mClickSampleCounter);
                const double remVsFrames48k = (remOutSamples / static_cast<double>(sr)) * 48000.0 * static_cast<double>(vsRate);
                if (remVsFrames48k <= targetFrame0) {
                    playhead = std::max(0.0, targetFrame0 - remVsFrames48k);
                    mVsPlayheadFrame.store(playhead, std::memory_order_relaxed);
                    mVsPlaying.store(true, std::memory_order_relaxed);
                }
            }

            if (livePhaseNudge != 0 && !vsNow && countInRem <= 0) {
                const double maxNudge = samplesPerTick * 0.20;
                const double applied = std::max(-maxNudge, std::min(maxNudge, static_cast<double>(livePhaseNudge)));
                mClickSampleCounter += applied;
                livePhaseNudge = 0;
            }

            if (mClickSampleCounter <= 0.0) {
                if (countInRem > 0) {
                    const int nextBeat = (mCurrentBeat.load(std::memory_order_relaxed) % num) + 1;
                    mCurrentBeat.store(nextBeat, std::memory_order_relaxed);
                    mCountInBeatsRemaining.store(countInRem - 1, std::memory_order_relaxed);
                    const bool accented = (nextBeat == 1) && accentFirst;
                    mClickFreq = accented ? 1500.0f : 1000.0f;
                    mClickBeepTotal = static_cast<int>(sr * (accented ? 0.042f : 0.032f));
                    mClickBeepRemaining = mClickBeepTotal;
                    mClickPhase = 0.0f;
                    mClickSampleCounter += samplesPerBeat;
                } else {
                    const bool prerollWasActive = mCountInPrerollActive.exchange(false, std::memory_order_relaxed);
                    if (mStartVsAfterCountIn.exchange(false)) {
                        if (prerollWasActive && beatMap && !beatMap->beatFrames.empty()) {
                            playhead = beatMap->beatFrames[0];
                            mVsPlayheadFrame.store(playhead, std::memory_order_relaxed);
                            mNextBeatMapIndex.store(0, std::memory_order_relaxed);
                            beatIndex = 0;
                        }
                        mVsPlaying.store(true, std::memory_order_relaxed);
                        if (!mKeepClickAfterCountIn.load()) {
                            mMetronomePlaying.store(false);
                            mCurrentBeat.store(0);
                            mClickSubCounter = 0;
                            mClickBeepRemaining = 0;
                        }
                    }
                    if (mMetronomePlaying.load()) {
                        const bool mainBeat = (mClickSubCounter == 0);
                        if (mainBeat) {
                            int nextBeat = (mCurrentBeat.load(std::memory_order_relaxed) % num) + 1;
                            if (useMapCadence && !userTimeSigLock &&
                                beatIndex < static_cast<int>(beatMap->beatInBars.size())) {
                                nextBeat = beatMap->beatInBars[static_cast<size_t>(beatIndex)];
                                if (beatIndex < static_cast<int>(beatMap->timeSigNumerators.size()) &&
                                    beatIndex < static_cast<int>(beatMap->timeSigDenominators.size())) {
                                    num = beatMap->timeSigNumerators[static_cast<size_t>(beatIndex)];
                                    den = beatMap->timeSigDenominators[static_cast<size_t>(beatIndex)];
                                    mTimeSigNumerator.store(num, std::memory_order_relaxed);
                                    mTimeSigDenominator.store(den, std::memory_order_relaxed);
                                }
                            }
                            if (useMapCadence && !userSubdivLock &&
                                beatIndex < static_cast<int>(beatMap->localSubdivisions.size())) {
                                subdiv = beatMap->localSubdivisions[static_cast<size_t>(beatIndex)];
                                mSubdivision.store(subdiv, std::memory_order_relaxed);
                            }

                            mCurrentBeat.store(nextBeat, std::memory_order_relaxed);
                            const bool accented = (nextBeat == 1) && accentFirst;
                            mClickFreq = accented ? 1500.0f : 1000.0f;
                            mClickBeepTotal = static_cast<int>(sr * (accented ? 0.042f : 0.032f));
                        } else {
                            mClickFreq = 780.0f;
                            mClickBeepTotal = static_cast<int>(sr * 0.020f);
                        }
                        const int currentActiveSubdiv = std::max(1, subdiv);
                        mClickBeepRemaining = mClickBeepTotal;
                        mClickPhase = 0.0f;
                        mClickSubCounter = (mClickSubCounter + 1) % currentActiveSubdiv;

                        // No modo BeatMap Viterbi, trava a fase na proxima batida exata do mapa
                        if (useMapCadence && mainBeat && beatIndex < static_cast<int>(beatMap->beatFrames.size())) {
                            const double deltaFrames48k = beatMap->beatFrames[static_cast<size_t>(beatIndex)] - playhead;
                            const double exactSamplesToNext = (deltaFrames48k / 48000.0) *
                                    static_cast<double>(sr) / std::max(0.1, static_cast<double>(vsRate));
                            if (exactSamplesToNext > samplesPerTick * 0.35 && exactSamplesToNext < samplesPerBeat * 1.65) {
                                mClickSampleCounter = exactSamplesToNext / static_cast<double>(currentActiveSubdiv);
                            } else {
                                mClickSampleCounter += samplesPerBeat / static_cast<double>(currentActiveSubdiv);
                            }
                        } else {
                            mClickSampleCounter += samplesPerBeat / static_cast<double>(currentActiveSubdiv);
                        }
                    }
                }
            }
            mClickSampleCounter -= 1.0;

            if (mClickBeepRemaining > 0) {
                const float progress = 1.0f - (static_cast<float>(mClickBeepRemaining) /
                        static_cast<float>(std::max(1, mClickBeepTotal)));
                const float env = std::exp(-progress * 5.5f);
                const float subGain = (mClickSubCounter == 1 || subdiv == 1) ? 0.75f : 0.45f;
                const float clickSample = std::sin(mClickPhase) * env * clickVol * subGain;
                mClickPhase += (kTwoPi * mClickFreq) / sr;
                if (mClickPhase > kTwoPi) mClickPhase -= kTwoPi;
                --mClickBeepRemaining;
                if (clickRoute == ROUTE_L || clickRoute == ROUTE_LR) {
                    mixL += clickSample;
                    isolatedClickL = clickSample;
                }
                if (clickRoute == ROUTE_R || clickRoute == ROUTE_LR) {
                    mixR += clickSample;
                    isolatedClickR = clickSample;
                }
                if (clickRoute == ROUTE_MUTE) {
                    isolatedClickL = clickSample;
                    isolatedClickR = clickSample;
                }
            }
        }

        // 2. Reprodução do VS
        const bool hasVsData = vsLock.owns_lock() && mVsPlaying.load() && mVsTotalFrames > 0 && mVsBuffer && !mVsBuffer->empty();
        if (hasVsData) {
            if (loopOn && loopEndFrame > loopStartFrame && playhead >= loopEndFrame) {
                playhead = loopStartFrame;
                if (mMetronomePlaying.load()) {
                    alignClickToVsPosition(playhead);
                }
            }
            if (playhead >= static_cast<double>(mVsTotalFrames - 1)) {
                mVsPlaying.store(false);
                mVsPlayheadFrame.store(0.0);
                mCountInPrerollActive.store(false);
                resetBeatDetector();
                if (mMetronomePlaying.load()) {
                    mMetronomePlaying.store(false);
                    mCurrentBeat.store(0);
                    mClickBeepRemaining = 0;
                }
            } else {
                int idx0 = static_cast<int>(playhead);
                int idx1 = std::min(idx0 + 1, mVsTotalFrames - 1);
                float frac = static_cast<float>(playhead - static_cast<double>(idx0));

                float rawL = 0.0f, rawR = 0.0f;
                if (mVsChannels == 1) {
                    float v0 = (*mVsBuffer)[static_cast<size_t>(idx0)] / 32768.0f;
                    float v1 = (*mVsBuffer)[static_cast<size_t>(idx1)] / 32768.0f;
                    rawL = rawR = v0 + (v1 - v0) * frac;
                } else {
                    float l0 = (*mVsBuffer)[static_cast<size_t>(idx0 * 2)] / 32768.0f;
                    float l1 = (*mVsBuffer)[static_cast<size_t>(idx1 * 2)] / 32768.0f;
                    float r0 = (*mVsBuffer)[static_cast<size_t>(idx0 * 2 + 1)] / 32768.0f;
                    float r1 = (*mVsBuffer)[static_cast<size_t>(idx1 * 2 + 1)] / 32768.0f;
                    rawL = l0 + (l1 - l0) * frac;
                    rawR = r0 + (r1 - r0) * frac;
                }

                float sL = rawL * vsVol;
                float sR = rawR * vsVol;

                if (vsRoute == ROUTE_L) {
                    float monoVs = 0.5f * (sL + sR);
                    mixL += monoVs;
                    isolatedVsL = monoVs;
                } else if (vsRoute == ROUTE_R) {
                    float monoVs = 0.5f * (sL + sR);
                    mixR += monoVs;
                    isolatedVsR = monoVs;
                } else if (vsRoute == ROUTE_LR) {
                    mixL += sL;
                    mixR += sR;
                    isolatedVsL = sL;
                    isolatedVsR = sR;
                } else {
                    isolatedVsL = sL;
                    isolatedVsR = sR;
                }

                playhead += vsStep;
                mVsPlayheadFrame.store(playhead);
            }
        }

        // 3. Monitoração direta da entrada
        if (monitorOn) {
            float monL = 0.0f, monR = 0.0f;
            if (popMonitorFrame(monL, monR)) {
                mixL += monL * monitorVol;
                mixR += monR * monitorVol;
            }
        }

        // 4. Tom de referência do afinador
        int refRem = mRefToneSamplesRemaining.load();
        if (refRem > 0) {
            float refSample = std::sin(mRefTonePhase) * 0.35f;
            mRefTonePhase += (kTwoPi * mRefToneFreq.load()) / sr;
            if (mRefTonePhase > kTwoPi) mRefTonePhase -= kTwoPi;
            mRefToneSamplesRemaining.store(refRem - 1);
            mixL += refSample;
            mixR += refSample;
        }

        // 5. Vinheta Rock de Abertura
        int riffRem = mStartupRiffSamplesRemaining.load();
        if (riffRem > 0) {
            float elapsed = 1.0f - (static_cast<float>(riffRem) / static_cast<float>(mStartupRiffTotalSamples));
            bool secondHit = elapsed >= 0.22f;
            float localT = secondHit ? (elapsed - 0.22f) / 0.78f : (elapsed / 0.22f);
            float env = secondHit ? std::exp(-localT * 2.8f) : std::exp(-localT * 6.5f);

            float rawChord = 0.50f * std::sin(mRiffPhase1)
                           + 0.35f * std::sin(mRiffPhase2)
                           + 0.25f * std::sin(mRiffPhase3);
            float driven = std::tanh(rawChord * 3.4f) * 0.28f * env;

            float kickFreq = 135.0f * std::exp(-localT * 18.0f) + 48.0f;
            float kick = std::sin(mRiffKickPhase) * std::exp(-localT * 14.0f) * 0.24f;

            mRiffPhase1 += (kTwoPi * 82.41f) / sr;
            mRiffPhase2 += (kTwoPi * 123.47f) / sr;
            mRiffPhase3 += (kTwoPi * 164.81f) / sr;
            mRiffKickPhase += (kTwoPi * kickFreq) / sr;
            if (mRiffPhase1 > kTwoPi) mRiffPhase1 -= kTwoPi;
            if (mRiffPhase2 > kTwoPi) mRiffPhase2 -= kTwoPi;
            if (mRiffPhase3 > kTwoPi) mRiffPhase3 -= kTwoPi;
            if (mRiffKickPhase > kTwoPi) mRiffKickPhase -= kTwoPi;

            mStartupRiffSamplesRemaining.store(riffRem - 1);
            mixL += driven * 0.92f + kick;
            mixR += driven * 1.00f + kick;
        }

        // 6. Alimenta barramento de gravação
        if (recording) {
            float busL = (recVs ? isolatedVsL : 0.0f) + (recClick ? isolatedClickL : 0.0f);
            float busR = (recVs ? isolatedVsR : 0.0f) + (recClick ? isolatedClickR : 0.0f);

            if (recIn && inputStreamActive) {
                pushOutBusFrame(busL, busR);
            } else {
                if (recStereo) {
                    directRecBuf[directRecCount++] = floatToInt16(busL);
                    directRecBuf[directRecCount++] = floatToInt16(busR);
                } else {
                    directRecBuf[directRecCount++] = floatToInt16(0.5f * (busL + busR));
                }
                if (directRecCount >= 510) {
                    pushRecordSamples(directRecBuf, directRecCount);
                    directRecCount = 0;
                }
            }
        }

        outStereo[i * 2] = clampf(mixL * masterVol, -1.0f, 1.0f);
        outStereo[i * 2 + 1] = clampf(mixR * masterVol, -1.0f, 1.0f);
    }

    if (directRecCount > 0) {
        pushRecordSamples(directRecBuf, directRecCount);
    }
}

void AudioEngine::updateBiquadCoefficients() {
    float sr = static_cast<float>(std::max(8000, mInputSampleRate.load()));

    {
        float w0 = kTwoPi * 60.0f / sr;
        float alpha = std::sin(w0) / (2.0f * 0.7071f);
        float cosw0 = std::cos(w0);
        float a0 = 1.0f + alpha;
        float b0 = (1.0f + cosw0) * 0.5f / a0;
        float b1 = -(1.0f + cosw0) / a0;
        float b2 = b0;
        float a1 = -2.0f * cosw0 / a0;
        float a2 = (1.0f - alpha) / a0;
        for (int ch = 0; ch < 2; ++ch) {
            mHpfFilter[ch].b0 = b0; mHpfFilter[ch].b1 = b1; mHpfFilter[ch].b2 = b2;
            mHpfFilter[ch].a1 = a1; mHpfFilter[ch].a2 = a2;
        }
    }

    {
        float A = std::pow(10.0f, mEqLowDb.load() / 40.0f);
        float w0 = kTwoPi * 100.0f / sr;
        float cosw0 = std::cos(w0);
        float sinw0 = std::sin(w0);
        float alpha = sinw0 / 2.0f * std::sqrt(2.0f);
        float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;
        float a0 = (A + 1.0f) + (A - 1.0f) * cosw0 + twoSqrtAAlpha;
        for (int ch = 0; ch < 2; ++ch) {
            mLowShelf[ch].b0 = A * ((A + 1.0f) - (A - 1.0f) * cosw0 + twoSqrtAAlpha) / a0;
            mLowShelf[ch].b1 = 2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosw0) / a0;
            mLowShelf[ch].b2 = A * ((A + 1.0f) - (A - 1.0f) * cosw0 - twoSqrtAAlpha) / a0;
            mLowShelf[ch].a1 = -2.0f * ((A - 1.0f) + (A + 1.0f) * cosw0) / a0;
            mLowShelf[ch].a2 = ((A + 1.0f) + (A - 1.0f) * cosw0 - twoSqrtAAlpha) / a0;
        }
    }

    {
        float A = std::pow(10.0f, mEqMidDb.load() / 40.0f);
        float w0 = kTwoPi * 1000.0f / sr;
        float cosw0 = std::cos(w0);
        float alpha = std::sin(w0) / (2.0f * 1.0f);
        float a0 = 1.0f + alpha / A;
        for (int ch = 0; ch < 2; ++ch) {
            mMidPeak[ch].b0 = (1.0f + alpha * A) / a0;
            mMidPeak[ch].b1 = (-2.0f * cosw0) / a0;
            mMidPeak[ch].b2 = (1.0f - alpha * A) / a0;
            mMidPeak[ch].a1 = (-2.0f * cosw0) / a0;
            mMidPeak[ch].a2 = (1.0f - alpha / A) / a0;
        }
    }

    {
        float A = std::pow(10.0f, mEqHighDb.load() / 40.0f);
        float w0 = kTwoPi * 8000.0f / sr;
        float cosw0 = std::cos(w0);
        float sinw0 = std::sin(w0);
        float alpha = sinw0 / 2.0f * std::sqrt(2.0f);
        float twoSqrtAAlpha = 2.0f * std::sqrt(A) * alpha;
        float a0 = (A + 1.0f) - (A - 1.0f) * cosw0 + twoSqrtAAlpha;
        for (int ch = 0; ch < 2; ++ch) {
            mHighShelf[ch].b0 = A * ((A + 1.0f) + (A - 1.0f) * cosw0 + twoSqrtAAlpha) / a0;
            mHighShelf[ch].b1 = -2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosw0) / a0;
            mHighShelf[ch].b2 = A * ((A + 1.0f) + (A - 1.0f) * cosw0 - twoSqrtAAlpha) / a0;
            mHighShelf[ch].a1 = 2.0f * ((A - 1.0f) - (A + 1.0f) * cosw0) / a0;
            mHighShelf[ch].a2 = ((A + 1.0f) - (A - 1.0f) * cosw0 - twoSqrtAAlpha) / a0;
        }
    }
}

void AudioEngine::processInputFrames(const int16_t* inData, int32_t numFrames, int32_t channelCount) {
    if (mEqDirty.exchange(false)) {
        updateBiquadCoefficients();
    }

    const float gain = mInputGainLinear.load();
    const bool hpfOn = mHpfEnabled.load();
    const bool gateOn = mGateEnabled.load();
    const float gateThreshLin = std::pow(10.0f, mGateThresholdDb.load() / 20.0f);
    const bool compOn = mCompEnabled.load();
    const bool limiterOn = mLimiterEnabled.load();
    const bool recording = mIsRecording.load();
    const bool recIn = mRecIncludeInput.load();
    const bool recStereo = mRecStereo.load();
    const bool monitorOn = mInputMonitorEnabled.load();
    const int syncSrc = mAutoSyncSource.load();
    const bool vsActive = mVsPlaying.load();
    const float inSr = static_cast<float>(std::max(8000, mInputSampleRate.load()));

    float sumSq = 0.0f;
    float maxGrDb = 0.0f;

    int16_t localRecBuf[512];
    int localRecCount = 0;

    for (int32_t i = 0; i < numFrames; ++i) {
        float inL = inData[i * channelCount] / 32768.0f;
        float inR = (channelCount > 1) ? (inData[i * channelCount + 1] / 32768.0f) : inL;

        inL *= gain;
        inR *= gain;

        if (hpfOn) {
            inL = mHpfFilter[0].process(inL);
            inR = mHpfFilter[1].process(inR);
        }

        inL = mHighShelf[0].process(mMidPeak[0].process(mLowShelf[0].process(inL)));
        inR = mHighShelf[1].process(mMidPeak[1].process(mLowShelf[1].process(inR)));

        float peak = std::max(std::abs(inL), std::abs(inR));

        if (gateOn && peak < gateThreshLin) {
            inL *= 0.015f;
            inR *= 0.015f;
        }

        if (compOn) {
            mCompEnv = 0.995f * mCompEnv + 0.005f * peak;
            constexpr float thresh = 0.251f; // -12 dBFS
            if (mCompEnv > thresh) {
                float overDb = 20.0f * std::log10(mCompEnv / thresh);
                float grDb = overDb * (1.0f - (1.0f / 3.0f));
                float grLin = std::pow(10.0f, -grDb / 20.0f);
                inL *= grLin;
                inR *= grLin;
                maxGrDb = std::max(maxGrDb, grDb);
            }
        }

        if (limiterOn) {
            constexpr float ceilLin = 0.841f; // -1.5 dBFS
            inL = clampf(inL, -ceilLin, ceilLin);
            inR = clampf(inR, -ceilLin, ceilLin);
        }

        float mono = 0.5f * (inL + inR);
        sumSq += mono * mono;

        if (syncSrc == SYNC_SRC_INPUT || (syncSrc == SYNC_SRC_AUTO && !vsActive)) {
            feedBeatDetectorSample(mono, inSr, false);
        }

        if (monitorOn) {
            pushMonitorFrame(inL, inR);
        }

        mPitchWindow[mPitchWritePos] = mono;
        mPitchWritePos = (mPitchWritePos + 1) % kPitchBufferSize;

        if (recording && recIn) {
            float busL = 0.0f;
            float busR = 0.0f;
            popOutBusFrame(busL, busR);

            float recL = clampf(inL + busL, -1.0f, 1.0f);
            float recR = clampf(inR + busR, -1.0f, 1.0f);
            if (recStereo) {
                localRecBuf[localRecCount++] = floatToInt16(recL);
                localRecBuf[localRecCount++] = floatToInt16(recR);
            } else {
                localRecBuf[localRecCount++] = floatToInt16(0.5f * (recL + recR));
            }
            if (localRecCount >= 510) {
                pushRecordSamples(localRecBuf, localRecCount);
                localRecCount = 0;
            }
        }
    }

    if (localRecCount > 0) {
        pushRecordSamples(localRecBuf, localRecCount);
    }

    float rms = std::sqrt(sumSq / static_cast<float>(std::max(1, numFrames)));
    float levelDb = (rms > 1e-6f) ? (20.0f * std::log10(rms)) : -96.0f;
    mInputLevelDb.store(clampf(levelDb, -96.0f, 0.0f));
    mCompressorGrDb.store(maxGrDb);

    if (levelDb > -48.0f) {
        int sr = std::max(8000, mInputSampleRate.load());
        int minLag = sr / 1000;
        int maxLag = std::min(static_cast<int>(kPitchBufferSize / 2), sr / 45);
        float bestCorr = 0.0f;
        int bestLag = 0;

        for (int lag = minLag; lag < maxLag; ++lag) {
            float corr = 0.0f;
            float normA = 0.0f;
            float normB = 0.0f;
            for (int j = 0; j < maxLag; j += 2) {
                float a = mPitchWindow[(mPitchWritePos + j) % kPitchBufferSize];
                float b = mPitchWindow[(mPitchWritePos + j + lag) % kPitchBufferSize];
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

        if (bestCorr > 0.72f && bestLag > 0) {
            mDetectedPitchHz.store(static_cast<float>(sr) / static_cast<float>(bestLag));
        }
    } else {
        mDetectedPitchHz.store(0.0f);
    }
}
