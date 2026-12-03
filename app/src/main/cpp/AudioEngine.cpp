#include "AudioEngine.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <mutex>
#include <sstream>
#include <string>
#include <thread>
#include <utility>
#include <vector>

namespace {
constexpr float kTwoPi = 6.28318530717958647692f;
constexpr size_t kPitchBufferSize = 2048;
constexpr int kUninitMasterTick = -2147483647;

std::atomic<float> gSyncAnchorBpm{120.0f};
std::atomic<float> gSmoothedSyncBpm{120.0f};
std::atomic<int> gLastDetSourceMode{-1};
std::atomic<uint32_t> gLastFlywheelLockEpoch{0};
std::atomic<int> gLastMapMasterTick{kUninitMasterTick};
std::atomic<double> gLastMapPlayhead{-1.0};

constexpr uint32_t kClickSubReset = 1u;
constexpr uint32_t kClickFullReset = 2u;
constexpr uint32_t kClickAlign = 4u;

std::atomic<uint32_t> gClickRequests{0};
std::atomic<double> gPendingSeekFrame{-1.0};
std::atomic<bool> gDetDspResetPending{false};

inline void requestClick(uint32_t bits) {
    gClickRequests.fetch_or(bits, std::memory_order_acq_rel);
}

std::atomic<bool> gDetBusy{false};

struct DetTryLock {
    bool ok;
    DetTryLock() : ok(!gDetBusy.exchange(true, std::memory_order_acquire)) {}
    ~DetTryLock() { if (ok) gDetBusy.store(false, std::memory_order_release); }
    DetTryLock(const DetTryLock&) = delete;
    DetTryLock& operator=(const DetTryLock&) = delete;
};

struct DetSpinLock {
    DetSpinLock() {
        int spins = 0;
        while (gDetBusy.exchange(true, std::memory_order_acquire)) {
            if (++spins > 64) std::this_thread::yield();
        }
    }
    ~DetSpinLock() { gDetBusy.store(false, std::memory_order_release); }
    DetSpinLock(const DetSpinLock&) = delete;
    DetSpinLock& operator=(const DetSpinLock&) = delete;
};

struct RetiredMap {
    std::shared_ptr<void> map;
    std::chrono::steady_clock::time_point at;
};
std::mutex gRetiredMutex;
std::vector<RetiredMap> gRetiredMaps;

void retireBeatMap(std::shared_ptr<void> map) {
    using clock = std::chrono::steady_clock;
    const auto now = clock::now();
    std::lock_guard<std::mutex> lock(gRetiredMutex);
    gRetiredMaps.erase(
        std::remove_if(gRetiredMaps.begin(), gRetiredMaps.end(),
                       [&](const RetiredMap& r) {
                           return now - r.at > std::chrono::seconds(3);
                       }),
        gRetiredMaps.end());
    gRetiredMaps.push_back({std::move(map), now});
}

inline float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

inline double clampd(double v, double lo, double hi) {
    return std::max(lo, std::min(hi, v));
}

inline int16_t floatToInt16(float sample) {
    float clamped = clampf(sample, -1.0f, 1.0f);
    return static_cast<int16_t>(std::lrintf(clamped * 32767.0f));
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
}  // namespace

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

void AudioEngine::setInputEnabled(bool enabled) {
    std::lock_guard<std::mutex> lock(mStreamLock);
    bool wasEnabled = mInputEnabled.exchange(enabled);
    if (enabled && !wasEnabled) {
        if (!isInputStreamActive()) {
            openInputStream();
        }
    } else if (!enabled && wasEnabled) {
        mInputMonitorEnabled.store(false);
        closeInputStream();
    }
}

void AudioEngine::setOutputEnabled(bool enabled) {
    std::lock_guard<std::mutex> lock(mStreamLock);
    bool wasEnabled = mOutputEnabled.exchange(enabled);
    if (enabled && !wasEnabled) {
        if (!isOutputStreamActive()) {
            openOutputStream();
        }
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

    auto tryOpen = [this](oboe::InputPreset preset) {
        oboe::AudioStreamBuilder builder;
        builder.setDirection(oboe::Direction::Input)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(oboe::SharingMode::Shared)
            ->setFormat(oboe::AudioFormat::I16)
            ->setSampleRate(48000)
            ->setInputPreset(preset)
            ->setDataCallback(this)
            ->setErrorCallback(this);
        oboe::Result r = builder.openStream(mInputStream);
        return r == oboe::Result::OK && mInputStream;
    };

    if (!tryOpen(oboe::InputPreset::Unprocessed)) {
        if (!tryOpen(oboe::InputPreset::Generic)) {
            return false;
        }
    }

    mInputSampleRate.store(mInputStream->getSampleRate());
    mInputChannelCount.store(std::max(1, static_cast<int>(mInputStream->getChannelCount())));
    mEqDirty.store(true);
    mMonWriteIdx.store(0);
    mMonReadIdx.store(0);

    oboe::Result result = mInputStream->requestStart();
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

void AudioEngine::resetBeatDetector() {
    float curBpm = clampf(mBpm.load(std::memory_order_relaxed), 30.0f, 300.0f);
    mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
    mAutoSyncConfidence.store(0.0f, std::memory_order_relaxed);
    gSyncAnchorBpm.store(curBpm, std::memory_order_relaxed);
    gSmoothedSyncBpm.store(curBpm, std::memory_order_relaxed);
    gLastDetSourceMode.store(-1, std::memory_order_relaxed);
    gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
    gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
    gDetDspResetPending.store(true, std::memory_order_release);

    if (!mActiveBeatMap.load(std::memory_order_acquire)) {
        mDetectedBpm.store(0.0f, std::memory_order_relaxed);
        mDetectedSubdivision.store(1, std::memory_order_relaxed);
        mDetectedTimeSigNumerator.store(4, std::memory_order_relaxed);
        mDetectedTimeSigDenominator.store(4, std::memory_order_relaxed);
        mCurrentBarNumber.store(1, std::memory_order_relaxed);
        mMapHasMeterChanges.store(false, std::memory_order_relaxed);
        mMapHasSubdivisionChanges.store(false, std::memory_order_relaxed);
        mMapRhythmicConfidenceHigh.store(true, std::memory_order_relaxed);
        mMapRegularityScore.store(1.0f, std::memory_order_relaxed);
        mDetectedTernaryGroup.store(false, std::memory_order_relaxed);
    }
    mDetectedBeatCounter.store(0, std::memory_order_relaxed);
}

void AudioEngine::beatAnalysisLoop() {
    for (;;) {
        std::shared_ptr<const std::vector<int16_t>> pcm;
        int channels = 2;
        uint64_t generation = 0;
        bool forceVariable = false;
        {
            std::unique_lock<std::mutex> lock(mBeatAnalysisMutex);
            mBeatAnalysisCv.wait(lock, [this] { return mStopBeatAnalysis || mBeatAnalysisPending; });
            if (mStopBeatAnalysis) return;
            pcm = std::move(mBeatAnalysisPcm);
            channels = mBeatAnalysisChannels;
            generation = mBeatAnalysisGeneration;
            forceVariable = mBeatAnalysisForceVariable;
            mBeatAnalysisPending = false;
            mBeatAnalysisInProgress = true;
        }
        if (pcm) analyzeVsBeatMap(*pcm, channels, generation, forceVariable);
        {
            std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
            mBeatAnalysisInProgress = false;
        }
    }
}

bool AudioEngine::isVsBeatMapAnalysisBusy() const {
    std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
    return mBeatAnalysisPending || mBeatAnalysisInProgress;
}

std::unique_ptr<AudioEngine::BeatMap> AudioEngine::buildBeatMapFromVsMap(
    const stagereaper::VsBeatMap& vsMap) const {
    if (!vsMap.valid || vsMap.beatSamples.size() < 4) return nullptr;

    auto map = std::make_unique<BeatMap>();
    map->bpm = clampf(vsMap.primaryBpm, 45.0f, 240.0f);
    map->firstBeatSample = std::max<int64_t>(0, vsMap.firstBeatSample);
    map->suggestedSubdivision = std::max(1, std::min(4, vsMap.detectedSubdivision));
    map->primaryTimeSigNumerator = std::max(1, std::min(16, vsMap.primaryTimeSigNumerator));
    map->primaryTimeSigDenominator = (vsMap.primaryTimeSigDenominator == 8) ? 8 : 4;
    map->lockMode = (vsMap.lockMode == MAP_MODE_VARIABLE_MAP) ? MAP_MODE_VARIABLE_MAP : MAP_MODE_LOCKED_GRID;
    map->compoundSixEightFeel = (vsMap.compoundSixEightFeel == SIX_EIGHT_SIX_EIGHTHS)
        ? SIX_EIGHT_SIX_EIGHTHS
        : SIX_EIGHT_TWO_DOTTED;
    map->regularityScore = clampf(vsMap.regularityScore, 0.0f, 1.0f);
    map->intervalOutlierRatio = clampf(vsMap.intervalOutlierRatio, 0.0f, 1.0f);
    map->isUserVerified = vsMap.isUserVerified;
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
    if (map->firstBeatSample == 0 && !map->beatFrames.empty()) {
        map->firstBeatSample = static_cast<int64_t>(std::llround(map->beatFrames[0]));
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

std::unique_ptr<AudioEngine::BeatMap> AudioEngine::cloneBeatMap(const BeatMap& src) const {
    auto copy = std::make_unique<BeatMap>();
    *copy = src;
    return copy;
}

void AudioEngine::publishBeatMap(std::unique_ptr<BeatMap> map, bool applyImmediately) {
    if (!map || map->beatFrames.size() < 4) return;

    const BeatMap* published = map.get();
    if (mBeatMapVersions.size() >= 4) {
        retireBeatMap(std::shared_ptr<void>(std::move(mBeatMapVersions.front())));
        mBeatMapVersions.erase(mBeatMapVersions.begin());
    }
    mBeatMapVersions.push_back(std::move(map));

    mDetectedBpm.store(published->bpm, std::memory_order_relaxed);
    mDetectedSubdivision.store(published->suggestedSubdivision, std::memory_order_relaxed);
    mDetectedTimeSigNumerator.store(published->primaryTimeSigNumerator, std::memory_order_relaxed);
    mDetectedTimeSigDenominator.store(published->primaryTimeSigDenominator, std::memory_order_relaxed);
    mCurrentBarNumber.store(1, std::memory_order_relaxed);
    mMapHasMeterChanges.store(published->hasMeterChanges, std::memory_order_relaxed);
    mMapHasSubdivisionChanges.store(published->hasSubdivisionChanges, std::memory_order_relaxed);
    mMapRhythmicConfidenceHigh.store(published->rhythmicConfidenceHigh, std::memory_order_relaxed);
    mMapRegularityScore.store(published->regularityScore, std::memory_order_relaxed);
    mMapLockMode.store(published->lockMode, std::memory_order_relaxed);
    mSixEightFeelMode.store(published->compoundSixEightFeel, std::memory_order_relaxed);
    mDetectedTernaryGroup.store(published->ternaryGroup, std::memory_order_relaxed);
    mAutoSyncConfidence.store(published->rhythmicConfidenceHigh ? published->regularityScore : 0.45f,
                              std::memory_order_relaxed);

    const bool autoSync = mAutoSyncBpmEnabled.load(std::memory_order_relaxed) &&
                          mAutoSyncSource.load(std::memory_order_relaxed) != SYNC_SRC_INPUT;

    if (applyImmediately || autoSync) {
        mBpm.store(published->bpm, std::memory_order_relaxed);
        gSyncAnchorBpm.store(published->bpm, std::memory_order_relaxed);
        gSmoothedSyncBpm.store(published->bpm, std::memory_order_relaxed);
        if (!mUserTimeSigOverride.load(std::memory_order_relaxed)) {
            mTimeSigNumerator.store(published->primaryTimeSigNumerator, std::memory_order_relaxed);
            mTimeSigDenominator.store(published->primaryTimeSigDenominator, std::memory_order_relaxed);
        }
        if (!mUserSubdivOverride.load(std::memory_order_relaxed)) {
            mSubdivision.store(published->suggestedSubdivision, std::memory_order_relaxed);
        }
        DetSpinLock guard;
        mFlywheel.resetLiveState(published->bpm);
    }

    mNextBeatMapIndex.store(0, std::memory_order_relaxed);
    gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
    gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
    mActiveBeatMap.store(published, std::memory_order_release);

    if (mMetronomePlaying.load(std::memory_order_relaxed) && mVsPlaying.load(std::memory_order_relaxed)) {
        requestClick(kClickAlign);
    }
}

void AudioEngine::analyzeVsBeatMap(const std::vector<int16_t>& pcm,
                                   int channels,
                                   uint64_t generation,
                                   bool forceVariableMap) {
    constexpr double kSampleRate = 48000.0;
    if (channels <= 0 || pcm.size() < static_cast<size_t>(channels) * 48000u * 2u) return;

    const int64_t frameCount = static_cast<int64_t>(pcm.size() / static_cast<size_t>(channels));
    const size_t ch = static_cast<size_t>(channels);
    std::vector<float> monoPcm(static_cast<size_t>(frameCount));
    const float invCh = 1.0f / (32768.0f * static_cast<float>(channels));
    for (size_t f = 0; f < monoPcm.size(); ++f) {
        float acc = 0.0f;
        const size_t base = f * ch;
        for (size_t c = 0; c < ch; ++c) {
            acc += static_cast<float>(pcm[base + c]);
        }
        monoPcm[f] = acc * invCh;
    }

    const int feelPref = mSixEightFeelMode.load(std::memory_order_relaxed);
    stagereaper::VsBeatMap vsMap = stagereaper::SmartBeatFlywheel::analyzeVsPcm(
        monoPcm.data(),
        frameCount,
        1,
        kSampleRate,
        forceVariableMap,
        feelPref
    );

    auto map = buildBeatMapFromVsMap(vsMap);
    if (!map) return;

    {
        std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
        if (mStopBeatAnalysis || generation != mBeatAnalysisGeneration) return;
        publishBeatMap(std::move(map), false);
    }
}

void AudioEngine::setBeatMapLockMode(int lockMode) {
    const int normalized = (lockMode == MAP_MODE_VARIABLE_MAP) ? MAP_MODE_VARIABLE_MAP : MAP_MODE_LOCKED_GRID;
    mMapLockMode.store(normalized, std::memory_order_relaxed);

    const int totalFrames = mVsTotalFrames.load(std::memory_order_acquire);
    const BeatMap* cur = mActiveBeatMap.load(std::memory_order_acquire);
    if (!cur || cur->beatFrames.size() < 4 || totalFrames <= 0) return;

    if (normalized == MAP_MODE_LOCKED_GRID) {
        auto next = cloneBeatMap(*cur);
        next->lockMode = MAP_MODE_LOCKED_GRID;
        const double exactPeriod = (60.0 / static_cast<double>(std::max(30.0f, next->bpm))) * 48000.0;
        const double firstFrame = static_cast<double>(std::max<int64_t>(0, next->firstBeatSample));
        next->beatFrames.clear();
        next->localBpms.clear();
        for (int64_t k = 0; ; ++k) {
            const double pos = firstFrame + static_cast<double>(k) * exactPeriod;
            if (pos >= static_cast<double>(totalFrames)) break;
            next->beatFrames.push_back(pos);
            next->localBpms.push_back(next->bpm);
        }
        stagereaper::VsBeatMap tmp;
        tmp.primaryBpm = next->bpm;
        tmp.detectedSubdivision = next->suggestedSubdivision;
        tmp.primaryTimeSigNumerator = next->primaryTimeSigNumerator;
        tmp.primaryTimeSigDenominator = next->primaryTimeSigDenominator;
        tmp.lockMode = MAP_MODE_LOCKED_GRID;
        tmp.compoundSixEightFeel = next->compoundSixEightFeel;
        for (double f : next->beatFrames) tmp.beatSamples.push_back(static_cast<int64_t>(std::llround(f)));
        stagereaper::SmartBeatFlywheel::rebuildBarMetadata(tmp);
        next->barNumbers = std::move(tmp.barNumbers);
        next->beatInBars = std::move(tmp.beatInBars);
        next->timeSigNumerators = std::move(tmp.timeSigNumerators);
        next->timeSigDenominators = std::move(tmp.timeSigDenominators);
        next->localSubdivisions = std::move(tmp.localSubdivisions);
        next->regularityScore = 1.0f;
        next->intervalOutlierRatio = 0.0f;

        std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
        publishBeatMap(std::move(next), true);
    } else {
        reanalyzeCurrentVs(true);
    }
}

void AudioEngine::setSixEightFeelMode(int feelMode) {
    const int normalized = (feelMode == SIX_EIGHT_SIX_EIGHTHS) ? SIX_EIGHT_SIX_EIGHTHS : SIX_EIGHT_TWO_DOTTED;
    mSixEightFeelMode.store(normalized, std::memory_order_relaxed);
    const BeatMap* cur = mActiveBeatMap.load(std::memory_order_acquire);
    if (!cur) return;
    reanalyzeCurrentVs(cur->lockMode == MAP_MODE_VARIABLE_MAP);
}

void AudioEngine::setBeatMapDownbeatAtCurrentPos() {
    const int totalFrames = mVsTotalFrames.load(std::memory_order_acquire);
    const BeatMap* cur = mActiveBeatMap.load(std::memory_order_acquire);
    if (!cur || cur->beatFrames.size() < 4 || totalFrames <= 0) return;

    const double playhead = clampd(mVsPlayheadFrame.load(std::memory_order_relaxed), 0.0, static_cast<double>(totalFrames - 1));
    const double exactPeriod = (60.0 / static_cast<double>(std::max(30.0f, cur->bpm))) * 48000.0;

    // Recua a partir do ponto tocado até achar o primeiro Tempo 1 válido dentro da faixa
    double newFirstBeat = playhead;
    while (newFirstBeat - exactPeriod >= 0.0) {
        newFirstBeat -= exactPeriod;
    }

    auto next = cloneBeatMap(*cur);
    next->firstBeatSample = static_cast<int64_t>(std::llround(newFirstBeat));
    next->isUserVerified = true;
    next->rhythmicConfidenceHigh = true;

    if (next->lockMode == MAP_MODE_LOCKED_GRID) {
        next->beatFrames.clear();
        next->localBpms.clear();
        for (int64_t k = 0; ; ++k) {
            const double pos = newFirstBeat + static_cast<double>(k) * exactPeriod;
            if (pos >= static_cast<double>(totalFrames)) break;
            next->beatFrames.push_back(pos);
            next->localBpms.push_back(next->bpm);
        }
        stagereaper::VsBeatMap tmp;
        tmp.primaryBpm = next->bpm;
        tmp.detectedSubdivision = next->suggestedSubdivision;
        tmp.primaryTimeSigNumerator = next->primaryTimeSigNumerator;
        tmp.primaryTimeSigDenominator = next->primaryTimeSigDenominator;
        tmp.lockMode = next->lockMode;
        tmp.compoundSixEightFeel = next->compoundSixEightFeel;
        for (double f : next->beatFrames) tmp.beatSamples.push_back(static_cast<int64_t>(std::llround(f)));
        stagereaper::SmartBeatFlywheel::rebuildBarMetadata(tmp);
        next->barNumbers = std::move(tmp.barNumbers);
        next->beatInBars = std::move(tmp.beatInBars);
        next->timeSigNumerators = std::move(tmp.timeSigNumerators);
        next->timeSigDenominators = std::move(tmp.timeSigDenominators);
        next->localSubdivisions = std::move(tmp.localSubdivisions);
    } else {
        const double delta = newFirstBeat - next->beatFrames[0];
        for (double& f : next->beatFrames) {
            f = clampd(f + delta, 0.0, static_cast<double>(totalFrames - 1));
        }
    }

    std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
    publishBeatMap(std::move(next), true);
}

void AudioEngine::shiftBeatMapPhaseMs(float deltaMs) {
    const int totalFrames = mVsTotalFrames.load(std::memory_order_acquire);
    const BeatMap* cur = mActiveBeatMap.load(std::memory_order_acquire);
    if (!cur || cur->beatFrames.size() < 4 || totalFrames <= 0) return;

    const double deltaFrames = (static_cast<double>(deltaMs) / 1000.0) * 48000.0;
    auto next = cloneBeatMap(*cur);
    next->isUserVerified = true;
    next->rhythmicConfidenceHigh = true;
    next->firstBeatSample = std::max<int64_t>(0, static_cast<int64_t>(std::llround(static_cast<double>(next->firstBeatSample) + deltaFrames)));

    for (double& f : next->beatFrames) {
        f = clampd(f + deltaFrames, 0.0, static_cast<double>(totalFrames - 1));
    }

    std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
    publishBeatMap(std::move(next), true);
}

void AudioEngine::scaleBeatMapTempo(float factor) {
    if (factor <= 0.1f) return;
    const int totalFrames = mVsTotalFrames.load(std::memory_order_acquire);
    const BeatMap* cur = mActiveBeatMap.load(std::memory_order_acquire);
    if (!cur || cur->beatFrames.size() < 4 || totalFrames <= 0) {
        setManualBpm(mBpm.load() * factor);
        return;
    }

    const float newBpm = clampf(std::round((cur->bpm * factor) * 10.0f) / 10.0f, 45.0f, 240.0f);
    const double exactPeriod = (60.0 / static_cast<double>(newBpm)) * 48000.0;
    const double firstFrame = static_cast<double>(std::max<int64_t>(0, cur->firstBeatSample));

    auto next = cloneBeatMap(*cur);
    next->bpm = newBpm;
    next->isUserVerified = true;
    next->rhythmicConfidenceHigh = true;
    next->regularityScore = 1.0f;
    next->intervalOutlierRatio = 0.0f;
    next->beatFrames.clear();
    next->localBpms.clear();

    for (int64_t k = 0; ; ++k) {
        const double pos = firstFrame + static_cast<double>(k) * exactPeriod;
        if (pos >= static_cast<double>(totalFrames)) break;
        next->beatFrames.push_back(pos);
        next->localBpms.push_back(newBpm);
    }

    stagereaper::VsBeatMap tmp;
    tmp.primaryBpm = newBpm;
    tmp.detectedSubdivision = next->suggestedSubdivision;
    tmp.primaryTimeSigNumerator = next->primaryTimeSigNumerator;
    tmp.primaryTimeSigDenominator = next->primaryTimeSigDenominator;
    tmp.lockMode = next->lockMode;
    tmp.compoundSixEightFeel = next->compoundSixEightFeel;
    for (double f : next->beatFrames) tmp.beatSamples.push_back(static_cast<int64_t>(std::llround(f)));
    stagereaper::SmartBeatFlywheel::rebuildBarMetadata(tmp);
    next->barNumbers = std::move(tmp.barNumbers);
    next->beatInBars = std::move(tmp.beatInBars);
    next->timeSigNumerators = std::move(tmp.timeSigNumerators);
    next->timeSigDenominators = std::move(tmp.timeSigDenominators);
    next->localSubdivisions = std::move(tmp.localSubdivisions);

    std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
    publishBeatMap(std::move(next), true);
}

void AudioEngine::reanalyzeCurrentVs(bool forceVariableMap) {
    std::shared_ptr<const std::vector<int16_t>> pcmCopy;
    int channels = 2;
    {
        std::lock_guard<std::mutex> lock(mVsLock);
        if (!mVsBuffer || mVsBuffer->empty() || mVsTotalFrames.load(std::memory_order_acquire) <= 0) return;
        pcmCopy = mVsBuffer;
        channels = mVsChannels;
    }
    {
        std::lock_guard<std::mutex> analysisLock(mBeatAnalysisMutex);
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPcm = std::move(pcmCopy);
        mBeatAnalysisChannels = channels;
        mBeatAnalysisForceVariable = forceVariableMap;
        mBeatAnalysisPending = true;
    }
    mBeatAnalysisCv.notify_one();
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
    oss << "  \"version\": 3,\n";
    oss << "  \"primaryBpm\": " << map->bpm << ",\n";
    oss << "  \"firstBeatSample\": " << map->firstBeatSample << ",\n";
    oss << "  \"detectedSubdivision\": " << map->suggestedSubdivision << ",\n";
    oss << "  \"primaryTimeSigNumerator\": " << map->primaryTimeSigNumerator << ",\n";
    oss << "  \"primaryTimeSigDenominator\": " << map->primaryTimeSigDenominator << ",\n";
    oss << "  \"lockMode\": " << map->lockMode << ",\n";
    oss << "  \"compoundSixEightFeel\": " << map->compoundSixEightFeel << ",\n";
    oss << "  \"regularityScore\": " << map->regularityScore << ",\n";
    oss << "  \"intervalOutlierRatio\": " << map->intervalOutlierRatio << ",\n";
    oss << "  \"isUserVerified\": " << (map->isUserVerified ? "true" : "false") << ",\n";
    oss << "  \"hasMeterChanges\": " << (map->hasMeterChanges ? "true" : "false") << ",\n";
    oss << "  \"hasSubdivisionChanges\": " << (map->hasSubdivisionChanges ? "true" : "false") << ",\n";
    oss << "  \"rhythmicConfidenceHigh\": " << (map->rhythmicConfidenceHigh ? "true" : "false") << ",\n";
    oss << "  \"ternaryGroup\": " << (map->ternaryGroup ? "true" : "false") << ",\n";

    auto writeArr = [&oss](const char* name, const auto& arr, bool trailingComma) {
        oss << "  \"" << name << "\": [";
        for (size_t i = 0; i < arr.size(); ++i) {
            if (i > 0) oss << ",";
            oss << arr[i];
        }
        oss << "]" << (trailingComma ? ",\n" : "\n");
    };

    writeArr("beatFrames", map->beatFrames, true);
    writeArr("localBpms", map->localBpms, true);
    writeArr("barNumbers", map->barNumbers, true);
    writeArr("beatInBars", map->beatInBars, true);
    writeArr("timeSigNumerators", map->timeSigNumerators, true);
    writeArr("timeSigDenominators", map->timeSigDenominators, true);
    writeArr("localSubdivisions", map->localSubdivisions, false);
    oss << "}";

    return oss.str();
}

bool AudioEngine::importVsBeatMapJson(const std::string& jsonStr) {
    if (jsonStr.empty()) return false;

    std::vector<double> beatFrames = extractJsonDoubleArray(jsonStr, "beatFrames");
    if (beatFrames.size() < 4) return false;
    if (!std::is_sorted(beatFrames.begin(), beatFrames.end())) return false;

    stagereaper::VsBeatMap vsMap;
    vsMap.primaryBpm = clampf(static_cast<float>(extractJsonNumber(jsonStr, "primaryBpm", 120.0)), 45.0f, 240.0f);
    vsMap.firstBeatSample = static_cast<int64_t>(std::llround(std::max(0.0, extractJsonNumber(jsonStr, "firstBeatSample", beatFrames[0]))));
    vsMap.detectedSubdivision = std::max(1, std::min(4, static_cast<int>(extractJsonNumber(jsonStr, "detectedSubdivision", 1.0))));
    vsMap.primaryTimeSigNumerator = std::max(1, std::min(16, static_cast<int>(extractJsonNumber(jsonStr, "primaryTimeSigNumerator", 4.0))));
    int den = static_cast<int>(extractJsonNumber(jsonStr, "primaryTimeSigDenominator", 4.0));
    vsMap.primaryTimeSigDenominator = (den == 8) ? 8 : 4;
    int lockM = static_cast<int>(extractJsonNumber(jsonStr, "lockMode", 0.0));
    vsMap.lockMode = (lockM == MAP_MODE_VARIABLE_MAP) ? MAP_MODE_VARIABLE_MAP : MAP_MODE_LOCKED_GRID;
    int feelM = static_cast<int>(extractJsonNumber(jsonStr, "compoundSixEightFeel", 1.0));
    vsMap.compoundSixEightFeel = (feelM == SIX_EIGHT_SIX_EIGHTHS) ? SIX_EIGHT_SIX_EIGHTHS : SIX_EIGHT_TWO_DOTTED;
    vsMap.regularityScore = clampf(static_cast<float>(extractJsonNumber(jsonStr, "regularityScore", 1.0)), 0.0f, 1.0f);
    vsMap.intervalOutlierRatio = clampf(static_cast<float>(extractJsonNumber(jsonStr, "intervalOutlierRatio", 0.0)), 0.0f, 1.0f);
    vsMap.isUserVerified = extractJsonBool(jsonStr, "isUserVerified", false);
    vsMap.hasMeterChanges = extractJsonBool(jsonStr, "hasMeterChanges", false);
    vsMap.hasSubdivisionChanges = extractJsonBool(jsonStr, "hasSubdivisionChanges", false);
    // Mapas legados sem evidência explícita não podem assumir confiança alta.
    vsMap.rhythmicConfidenceHigh = extractJsonBool(jsonStr, "rhythmicConfidenceHigh", false);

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
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPending = false;
        mBeatAnalysisPcm.reset();
        publishBeatMap(std::move(map), true);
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
    configureBandPass(320.0f, 0.85f, sampleRate,
                      mDetMelodicBpf.b0, mDetMelodicBpf.b1, mDetMelodicBpf.b2, mDetMelodicBpf.a1, mDetMelodicBpf.a2);
    mDetLowBpf.reset();
    mDetMidBpf.reset();
    mDetHighBpf.reset();
    mDetMelodicBpf.reset();
}

void AudioEngine::feedBeatDetectorSample(float monoSample, float sampleRate, bool isVsSource) {
    const int srcMode = mAutoSyncSource.load(std::memory_order_relaxed);
    if (isVsSource) {
        if (srcMode == SYNC_SRC_INPUT) return;
    } else if (srcMode != SYNC_SRC_INPUT) {
        return;
    }

    DetTryLock guard;
    if (!guard.ok) return;

    if (gDetDspResetPending.exchange(false, std::memory_order_acquire)) {
        mFlywheel.resetLiveState(clampf(gSyncAnchorBpm.load(std::memory_order_relaxed), 30.0f, 300.0f));
        mDetLowBpf.reset();
        mDetMidBpf.reset();
        mDetHighBpf.reset();
        mDetMelodicBpf.reset();
        mDetFilterSampleRate = 0.0f;
        mDetClockSec = 0.0;
        mDetHopCounter = 0;
        mDetLowSqAccum = 0.0f;
        mDetMidSqAccum = 0.0f;
        mDetHighSqAccum = 0.0f;
        mDetMelodicSqAccum = 0.0f;
        mDetLowPrevLog = 0.0f;
        mDetMidPrevLog = 0.0f;
        mDetHighPrevLog = 0.0f;
        mDetLowMean = 0.0f;
        mDetMidMean = 0.0f;
        mDetHighMean = 0.0f;
        mDetMelodicPrevLog = 0.0f;
        mDetMelodicMean = 0.0f;
        mDetPrevFlux = 0.0f;
        mDetFluxThreshold = 0.02f;
        mDetLastOnsetSec = -10.0;
    }

    const int sourceTag = isVsSource ? 1 : 2;
    if (gLastDetSourceMode.exchange(sourceTag, std::memory_order_relaxed) != sourceTag) {
        float curBpm = clampf(mBpm.load(std::memory_order_relaxed), 30.0f, 300.0f);
        mFlywheel.resetLiveState(curBpm);
        gSyncAnchorBpm.store(curBpm, std::memory_order_relaxed);
        gSmoothedSyncBpm.store(curBpm, std::memory_order_relaxed);
        mDetLowBpf.reset();
        mDetMidBpf.reset();
        mDetHighBpf.reset();
        mDetMelodicBpf.reset();
        mDetHopCounter = 0;
        mDetLowSqAccum = 0.0f;
        mDetMidSqAccum = 0.0f;
        mDetHighSqAccum = 0.0f;
        mDetMelodicSqAccum = 0.0f;
        mDetLowPrevLog = 0.0f;
        mDetMidPrevLog = 0.0f;
        mDetHighPrevLog = 0.0f;
        mDetLowMean = 0.0f;
        mDetMidMean = 0.0f;
        mDetHighMean = 0.0f;
        mDetMelodicPrevLog = 0.0f;
        mDetMelodicMean = 0.0f;
        mDetPrevFlux = 0.0f;
        mDetFluxThreshold = 0.02f;
    }

    updateDetectorFilters(sampleRate);

    float lowS = mDetLowBpf.process(monoSample);
    float midS = mDetMidBpf.process(monoSample);
    float highS = mDetHighBpf.process(monoSample);
    float melS = mDetMelodicBpf.process(monoSample);

    int bandMode = mAutoSyncBandMode.load(std::memory_order_relaxed);
    float focusedSample = monoSample;
    if (bandMode == SYNC_BAND_LOW) {
        focusedSample = 0.85f * lowS + 0.15f * monoSample;
    } else if (bandMode == SYNC_BAND_MID) {
        focusedSample = 0.85f * midS + 0.15f * monoSample;
    } else if (bandMode == SYNC_BAND_HIGH) {
        focusedSample = 0.85f * highS + 0.15f * monoSample;
    }

    const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
    const bool hasActiveVsBeatMap = isVsSource && beatMap && beatMap->beatFrames.size() >= 4;

    if (!hasActiveVsBeatMap) {
        const float minActiveLevel = isVsSource ? 0.0012f : 0.0032f;
        const float gatedSample = (std::abs(monoSample) >= minActiveLevel || std::abs(focusedSample) >= minActiveLevel)
            ? focusedSample
            : 0.0f;
        mFlywheel.processLiveMonoFrames(&gatedSample, 1);
    }

    mDetLowSqAccum += lowS * lowS;
    mDetMidSqAccum += midS * midS;
    mDetHighSqAccum += highS * highS;
    mDetMelodicSqAccum += melS * melS;
    ++mDetHopCounter;

    const int hopSize = std::max(32, static_cast<int>(sampleRate / 200.0f));
    if (mDetHopCounter < hopSize) return;

    float invHop = 1.0f / static_cast<float>(mDetHopCounter);
    float eLow = std::sqrt(mDetLowSqAccum * invHop);
    float eMid = std::sqrt(mDetMidSqAccum * invHop);
    float eHigh = std::sqrt(mDetHighSqAccum * invHop);
    float eMel = std::sqrt(mDetMelodicSqAccum * invHop);
    mDetLowSqAccum = 0.0f;
    mDetMidSqAccum = 0.0f;
    mDetHighSqAccum = 0.0f;
    mDetMelodicSqAccum = 0.0f;

    double hopSec = static_cast<double>(mDetHopCounter) / static_cast<double>(sampleRate);
    mDetHopCounter = 0;
    mDetClockSec += hopSec;

    // Compressão logarítmica + derivada rápida de ataque (evita mascaramento por guitarra com drive/pratos)
    float logLow = std::log1p(25.0f * eLow);
    float logMid = std::log1p(25.0f * eMid);
    float logHigh = std::log1p(25.0f * eHigh);
    float logMel = std::log1p(22.0f * eMel);

    float slopeLow = std::max(0.0f, logLow - mDetLowPrevLog);
    float slopeMid = std::max(0.0f, logMid - mDetMidPrevLog);
    float slopeHigh = std::max(0.0f, logHigh - mDetHighPrevLog);
    mDetLowPrevLog = logLow;
    mDetMidPrevLog = logMid;
    mDetHighPrevLog = logHigh;

    mDetLowMean = 0.94f * mDetLowMean + 0.06f * logLow;
    mDetMidMean = 0.94f * mDetMidMean + 0.06f * logMid;
    mDetHighMean = 0.94f * mDetHighMean + 0.06f * logHigh;

    float sens = clampf(mAutoSyncSensitivity.load(std::memory_order_relaxed), 0.10f, 1.0f);
    float threshScale = 1.24f - (sens * 0.34f);

    float riseLow = std::max(0.0f, logLow - mDetLowMean * threshScale);
    float riseMid = std::max(0.0f, logMid - mDetMidMean * (threshScale + 0.05f));
    float riseHigh = std::max(0.0f, logHigh - mDetHighMean * (threshScale + 0.10f));

    float fluxLow = 0.52f * riseLow + 0.48f * slopeLow;
    float fluxMid = 0.52f * riseMid + 0.48f * slopeMid;
    float fluxHigh = 0.52f * riseHigh + 0.48f * slopeHigh;

    float wLow = 1.40f, wMid = 1.15f, wHigh = 0.65f;
    if (bandMode == SYNC_BAND_LOW) {
        wLow = 2.00f; wMid = 0.25f; wHigh = 0.10f;
    } else if (bandMode == SYNC_BAND_MID) {
        wLow = 0.35f; wMid = 1.90f; wHigh = 0.30f;
    } else if (bandMode == SYNC_BAND_HIGH) {
        wLow = 0.20f; wMid = 0.40f; wHigh = 1.85f;
    } else if (isVsSource) {
        wLow = 1.55f;
    }

    float percFlux = (wLow * fluxLow) + (wMid * fluxMid) + (wHigh * fluxHigh);

    // Motor Melódico Paralelo: capta trocas de acorde/dedilhado/voz quando ataques percussivos estão ausentes
    float melDelta = std::abs(logMel - mDetMelodicPrevLog);
    mDetMelodicPrevLog = logMel;
    mDetMelodicMean = 0.90f * mDetMelodicMean + 0.10f * logMel;
    float melFlux = (bandMode == SYNC_BAND_FULL && logMel > mDetMelodicMean * 0.85f)
        ? std::max(0.0f, melDelta - 0.12f * mDetMelodicMean)
        : 0.0f;

    float totalFlux = std::max(percFlux, 0.68f * percFlux + 0.55f * melFlux);
    float minFloor = isVsSource ? 0.028f : (0.065f - sens * 0.032f);
    mDetFluxThreshold = std::max(minFloor, mDetFluxThreshold * 0.968f);

    if (totalFlux > mDetFluxThreshold &&
        totalFlux >= mDetPrevFlux &&
        (mDetClockSec - mDetLastOnsetSec) >= 0.240) {

        mDetFluxThreshold = totalFlux * 1.24f;
        mDetLastOnsetSec = mDetClockSec;
        mDetectedBeatCounter.fetch_add(1, std::memory_order_relaxed);
    }
    mDetPrevFlux = totalFlux;

    if (hasActiveVsBeatMap) return;

    // Árbitro de Confiança: modula velocidade de convergência de BPM e puxada de fase
    const float fwConf = clampf(mFlywheel.getLiveConfidence(), 0.0f, 1.0f);
    mAutoSyncConfidence.store(fwConf, std::memory_order_relaxed);

    if (mFlywheel.isLiveLocked()) {
        float currentBpm = mBpm.load(std::memory_order_relaxed);
        float rawFwBpm = clampf(mFlywheel.getLiveBpm(), 45.0f, 240.0f);

        const uint32_t curEpoch = mFlywheel.getLockEpoch();
        if (gLastFlywheelLockEpoch.exchange(curEpoch, std::memory_order_relaxed) != curEpoch) {
            gSyncAnchorBpm.store(rawFwBpm, std::memory_order_relaxed);
            gSmoothedSyncBpm.store(rawFwBpm, std::memory_order_relaxed);
        }

        float anchorBpm = gSyncAnchorBpm.load(std::memory_order_relaxed);
        if (anchorBpm <= 30.0f) {
            anchorBpm = currentBpm;
            gSyncAnchorBpm.store(anchorBpm, std::memory_order_relaxed);
            gSmoothedSyncBpm.store(anchorBpm, std::memory_order_relaxed);
        }
        if (rawFwBpm > anchorBpm * 1.75f && rawFwBpm * 0.5f >= 45.0f) {
            rawFwBpm *= 0.5f;
        } else if (rawFwBpm < anchorBpm * 0.58f && rawFwBpm * 2.0f <= 240.0f) {
            rawFwBpm *= 2.0f;
        }

        float minAllowed = std::max(30.0f, anchorBpm * 0.88f);
        float maxAllowed = std::min(300.0f, anchorBpm * 1.12f);
        float boundedBpm = clampf(rawFwBpm, minAllowed, maxAllowed);

        float prevSmooth = gSmoothedSyncBpm.load(std::memory_order_relaxed);
        if (prevSmooth <= 30.0f) prevSmooth = currentBpm;
        const float alpha = (fwConf >= 0.65f) ? 0.08f : 0.035f;
        float nextSmooth = (1.0f - alpha) * prevSmooth + alpha * boundedBpm;
        gSmoothedSyncBpm.store(nextSmooth, std::memory_order_relaxed);

        float roundedBpm = std::round(nextSmooth * 10.0f) / 10.0f;
        mDetectedBpm.store(roundedBpm, std::memory_order_relaxed);

        if (mAutoSyncBpmEnabled.load(std::memory_order_relaxed) && !mFlywheel.isCoasting() && fwConf >= 0.35f) {
            float diff = roundedBpm - currentBpm;
            if (std::abs(diff) >= 0.2f) {
                const float maxStep = (fwConf >= 0.65f) ? 1.5f : 0.6f;
                float stepBpm = clampf(diff, -maxStep, maxStep);
                float nextBpm = std::round((currentBpm + stepBpm) * 10.0f) / 10.0f;
                mBpm.store(nextBpm, std::memory_order_relaxed);
            }
        }
    }

    int64_t nudge48k = mFlywheel.consumePhaseCorrectionSamples();
    if (nudge48k != 0 && mAutoSyncBpmEnabled.load(std::memory_order_relaxed) && !mFlywheel.isCoasting() && fwConf >= 0.35f) {
        double outSr = static_cast<double>(std::max(8000, mOutputSampleRate.load(std::memory_order_relaxed)));
        const double confScale = (fwConf >= 0.65f) ? 1.0 : 0.55;
        int64_t nudgeOut = static_cast<int64_t>(std::llround(
            ((static_cast<double>(nudge48k) * confScale) / stagereaper::SmartBeatFlywheel::kSampleRate) * outSr
        ));
        if (nudgeOut != 0) {
            mPendingPhaseNudgeSamples.fetch_add(nudgeOut, std::memory_order_relaxed);
        }
    }
}

void AudioEngine::alignClickToVsPosition(double vsFrame48k) {
    const double sr = static_cast<double>(std::max(8000, mOutputSampleRate.load()));
    const double rate = std::max(0.1, static_cast<double>(mVsPlaybackRate.load()));
    const int num = std::max(1, mTimeSigNumerator.load());
    const int den = (mTimeSigDenominator.load() == 8) ? 8 : 4;
    const int activeSubdiv = std::max(1, std::min(4, mSubdivision.load()));

    const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
    if (beatMap && beatMap->beatFrames.size() >= 2) {
        const int mapSize = static_cast<int>(beatMap->beatFrames.size());
        const auto it = std::lower_bound(beatMap->beatFrames.begin(), beatMap->beatFrames.end(), vsFrame48k);
        const int idx = static_cast<int>(it - beatMap->beatFrames.begin());
        const int prevIdx = std::max(0, std::min(mapSize - 1, idx - 1));

        mNextBeatMapIndex.store(idx, std::memory_order_release);
        gLastMapMasterTick.store((vsFrame48k <= 120.0) ? -1 : kUninitMasterTick, std::memory_order_relaxed);
        gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);

        if (prevIdx < static_cast<int>(beatMap->barNumbers.size())) {
            mCurrentBarNumber.store(beatMap->barNumbers[static_cast<size_t>(prevIdx)], std::memory_order_relaxed);
        }
        if (prevIdx < static_cast<int>(beatMap->timeSigNumerators.size()) &&
            prevIdx < static_cast<int>(beatMap->timeSigDenominators.size())) {
            mDetectedTimeSigNumerator.store(beatMap->timeSigNumerators[static_cast<size_t>(prevIdx)], std::memory_order_relaxed);
            mDetectedTimeSigDenominator.store(beatMap->timeSigDenominators[static_cast<size_t>(prevIdx)], std::memory_order_relaxed);
        }
        if (prevIdx < static_cast<int>(beatMap->localSubdivisions.size())) {
            mDetectedSubdivision.store(beatMap->localSubdivisions[static_cast<size_t>(prevIdx)], std::memory_order_relaxed);
        }

        const double beat0 = beatMap->beatFrames[0];
        const double beat1 = beatMap->beatFrames[1];
        const double firstSpan = std::max(1000.0, beat1 - beat0);

        if (vsFrame48k < beat0) {
            const double beatsBefore0 = (beat0 - vsFrame48k) / firstSpan;
            const double ticksBefore0 = beatsBefore0 * static_cast<double>(activeSubdiv);
            const int ceilTicks = static_cast<int>(std::ceil(ticksBefore0));
            const double fracToNextTick = static_cast<double>(ceilTicks) - ticksBefore0;

            int remMod = ceilTicks % activeSubdiv;
            mClickSubCounter = (remMod == 0) ? 0 : (activeSubdiv - remMod);
            mCurrentBeat.store(0, std::memory_order_relaxed);

            const double samplesPerTick = ((firstSpan / 48000.0) * sr / rate) / static_cast<double>(activeSubdiv);
            mClickSampleCounter = fracToNextTick * samplesPerTick;
            return;
        }

        const int beatInBar = (prevIdx < static_cast<int>(beatMap->beatInBars.size()) &&
                               !mUserTimeSigOverride.load(std::memory_order_relaxed))
            ? beatMap->beatInBars[static_cast<size_t>(prevIdx)]
            : ((prevIdx % num) + 1);
        mCurrentBeat.store(beatInBar, std::memory_order_relaxed);

        double span48k = firstSpan;
        double beatStart48k = beat0;
        if (idx < mapSize) {
            beatStart48k = beatMap->beatFrames[static_cast<size_t>(prevIdx)];
            span48k = std::max(1000.0, beatMap->beatFrames[static_cast<size_t>(idx)] - beatStart48k);
        } else {
            const double lastSpan = std::max(1000.0, beatMap->beatFrames[static_cast<size_t>(mapSize - 1)] -
                                                     beatMap->beatFrames[static_cast<size_t>(mapSize - 2)]);
            span48k = lastSpan;
            const double extraBeats = std::floor((vsFrame48k - beatMap->beatFrames[static_cast<size_t>(mapSize - 1)]) / lastSpan);
            beatStart48k = beatMap->beatFrames[static_cast<size_t>(mapSize - 1)] + extraBeats * lastSpan;
        }

        const double progressInBeat = clampd((vsFrame48k - beatStart48k) / span48k, 0.0, 0.9999);
        const double subPos = progressInBeat * static_cast<double>(activeSubdiv);
        const int curSubTick = static_cast<int>(std::floor(subPos));
        const double fracInTick = subPos - static_cast<double>(curSubTick);

        const double totalBeatOutSamples = (span48k / 48000.0) * sr / rate;
        const double samplesPerTick = totalBeatOutSamples / static_cast<double>(activeSubdiv);

        mClickSubCounter = (curSubTick + 1) % activeSubdiv;
        mClickSampleCounter = (1.0 - fracInTick) * samplesPerTick;
        return;
    }

    const double bpm = static_cast<double>(mBpm.load());
    const double effectiveBpm = std::max(15.0, bpm * rate);
    const double samplesPerBeat = (60.0 / effectiveBpm) * (4.0 / static_cast<double>(den)) * sr;
    if (samplesPerBeat <= 1.0) return;

    const double samplesPerTick = samplesPerBeat / static_cast<double>(activeSubdiv);
    const double posSec = std::max(0.0, vsFrame48k / 48000.0);
    const double outSamplesAtPos = (posSec / rate) * sr;
    const double totalBeats = outSamplesAtPos / samplesPerBeat;
    const long long wholeBeats = static_cast<long long>(std::floor(totalBeats + 1e-6));
    const double fracBeat = totalBeats - static_cast<double>(wholeBeats);

    const double subPos = fracBeat * static_cast<double>(activeSubdiv);
    const int curSubTick = static_cast<int>(std::floor(subPos));
    const double fracInTick = subPos - static_cast<double>(curSubTick);

    if (fracBeat < 0.015) {
        mCurrentBeat.store(static_cast<int>(wholeBeats % num));
        mClickSubCounter = 0;
        mClickSampleCounter = 0.0;
    } else {
        mCurrentBeat.store(static_cast<int>((wholeBeats % num) + 1));
        mClickSubCounter = (curSubTick + 1) % activeSubdiv;
        mClickSampleCounter = (1.0 - fracInTick) * samplesPerTick;
    }
}

void AudioEngine::setMetronomePlaying(bool playing) {
    bool wasPlaying = mMetronomePlaying.exchange(playing);
    if (playing && !wasPlaying) {
        mCountInBeatsRemaining.store(0);
        mCountInPrerollActive.store(false);
        mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
        gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
        gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
        if (mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_acquire) > 0) {
            requestClick(kClickFullReset | kClickAlign);
        } else {
            requestClick(kClickFullReset);
            mCurrentBeat.store(0);
        }
    } else if (!playing) {
        mCountInBeatsRemaining.store(0);
        mCountInPrerollActive.store(false);
        mCurrentBeat.store(0);
        requestClick(kClickFullReset);
        mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
        gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
        gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
    }
}

void AudioEngine::startCountIn(int bars, bool startVsAfter, bool keepClickAfter) {
    const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
    const bool hasMap = (beatMap && beatMap->beatFrames.size() >= 2);
    const int totalFrames = mVsTotalFrames.load(std::memory_order_acquire);

    const int rawNum = std::max(1, mTimeSigNumerator.load());
    const int rawDen = (mTimeSigDenominator.load() == 8) ? 8 : 4;
    const bool isSixEightTwoPulse = (rawNum == 6 && rawDen == 8 &&
        mSixEightFeelMode.load(std::memory_order_relaxed) != SIX_EIGHT_SIX_EIGHTHS);
    const int bar1Beats = isSixEightTwoPulse ? 2 : rawNum;

    int totalBeats = std::max(1, bars) * bar1Beats;
    mStartVsAfterCountIn.store(startVsAfter);
    mKeepClickAfterCountIn.store(keepClickAfter);
    mCountInBeatsRemaining.store(totalBeats);
    requestClick(kClickFullReset);
    mCurrentBeat.store(0);
    mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
    mCountInPrerollActive.store(false);
    mCountInPrerollTargetFrame.store(0.0);
    gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
    gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);

    if (startVsAfter && hasMap && totalFrames > 0) {
        const double beat0Frame48k = std::max(0.0, beatMap->beatFrames[0]);
        double bar1BeatFrames48k = (60.0 / std::max(15.0, static_cast<double>(mBpm.load()))) *
                                   (4.0 / static_cast<double>(rawDen)) * 48000.0;
        const double span = beatMap->beatFrames[1] - beatMap->beatFrames[0];
        if (span > 2000.0) {
            bar1BeatFrames48k = span;
        }

        const double countInSpan48k = static_cast<double>(totalBeats) * bar1BeatFrames48k;
        mCountInPrerollTargetFrame.store(beat0Frame48k, std::memory_order_relaxed);
        mCountInPrerollActive.store(true, std::memory_order_relaxed);

        if (beat0Frame48k >= countInSpan48k) {
            const double startFrame = beat0Frame48k - countInSpan48k;
            gPendingSeekFrame.store(startFrame, std::memory_order_release);
            mVsPlayheadFrame.store(startFrame, std::memory_order_relaxed);
            mNextBeatMapIndex.store(0, std::memory_order_relaxed);
            mVsPlaying.store(true, std::memory_order_relaxed);
        } else {
            gPendingSeekFrame.store(0.0, std::memory_order_release);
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
    gSyncAnchorBpm.store(clamped, std::memory_order_relaxed);
    gSmoothedSyncBpm.store(clamped, std::memory_order_relaxed);
    if (!mAutoSyncBpmEnabled.load(std::memory_order_relaxed)) {
        {
            DetSpinLock guard;
            mFlywheel.forceLockBpm(clamped);
        }
        mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
    }
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_acquire) > 0) {
        requestClick(kClickAlign);
    }
}

void AudioEngine::setManualBpm(float bpm) {
    mAutoSyncBpmEnabled.store(false, std::memory_order_release);
    float clamped = clampf(bpm, 30.0f, 300.0f);
    mBpm.store(clamped, std::memory_order_release);
    gSyncAnchorBpm.store(clamped, std::memory_order_relaxed);
    gSmoothedSyncBpm.store(clamped, std::memory_order_relaxed);
    {
        DetSpinLock guard;
        mFlywheel.forceLockBpm(clamped);
    }
    mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_acquire) > 0) {
        requestClick(kClickAlign);
    }
}

void AudioEngine::setAutoSyncBpmEnabled(bool enabled) {
    bool wasEnabled = mAutoSyncBpmEnabled.exchange(enabled);
    if (enabled && !wasEnabled) {
        mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
        gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
        gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
        const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
        const int srcMode = mAutoSyncSource.load(std::memory_order_relaxed);
        if (srcMode != SYNC_SRC_INPUT && beatMap && beatMap->bpm >= 45.0f && beatMap->bpm <= 240.0f) {
            mBpm.store(beatMap->bpm);
            gSyncAnchorBpm.store(beatMap->bpm, std::memory_order_relaxed);
            gSmoothedSyncBpm.store(beatMap->bpm, std::memory_order_relaxed);
            {
                DetSpinLock guard;
                mFlywheel.resetLiveState(beatMap->bpm);
            }
            if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_acquire) > 0) {
                requestClick(kClickAlign);
            }
            return;
        }

        float curBpm = clampf(mBpm.load(std::memory_order_relaxed), 30.0f, 300.0f);
        gSyncAnchorBpm.store(curBpm, std::memory_order_relaxed);
        gSmoothedSyncBpm.store(curBpm, std::memory_order_relaxed);

        DetSpinLock guard;
        mFlywheel.resetLiveState(curBpm);
        gLastFlywheelLockEpoch.store(mFlywheel.getLockEpoch(), std::memory_order_relaxed);
    } else if (!enabled && wasEnabled) {
        float curBpm = clampf(mBpm.load(std::memory_order_relaxed), 30.0f, 300.0f);
        gSyncAnchorBpm.store(curBpm, std::memory_order_relaxed);
        gSmoothedSyncBpm.store(curBpm, std::memory_order_relaxed);
        {
            DetSpinLock guard;
            mFlywheel.forceLockBpm(curBpm);
        }
        mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
        gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
        gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
        if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_acquire) > 0) {
            requestClick(kClickAlign);
        }
    }
}

void AudioEngine::setAutoSyncSource(int sourceMode) {
    int clamped = std::max(static_cast<int>(SYNC_SRC_AUTO),
                           std::min(static_cast<int>(SYNC_SRC_INPUT), sourceMode));
    if (mAutoSyncSource.exchange(clamped) != clamped) {
        resetBeatDetector();
    }
}

void AudioEngine::setAutoSyncBandMode(int bandMode) {
    int clamped = std::max(static_cast<int>(SYNC_BAND_FULL),
                           std::min(static_cast<int>(SYNC_BAND_HIGH), bandMode));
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
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_acquire) > 0) {
        requestClick(kClickAlign);
    }
}

void AudioEngine::setManualTimeSignature(int numerator, int denominator) {
    mUserTimeSigOverride.store(true, std::memory_order_release);
    setTimeSignature(numerator, denominator);
}

void AudioEngine::setSubdivision(int subdivision) {
    mSubdivision.store(std::max(1, std::min(4, subdivision)));
    requestClick(kClickSubReset);
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_acquire) > 0) {
        requestClick(kClickAlign);
    }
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
    } else {
        mSubdivision.store(1, std::memory_order_relaxed);
    }
    requestClick(kClickSubReset);
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_acquire) > 0) {
        requestClick(kClickAlign);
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
    const bool valid = interleavedData && numFrames > 0 && channels > 0;

    std::shared_ptr<std::vector<int16_t>> pcm;
    if (valid) {
        size_t totalSamples = static_cast<size_t>(numFrames) * static_cast<size_t>(channels);
        pcm = std::make_shared<std::vector<int16_t>>(interleavedData, interleavedData + totalSamples);
    }

    std::lock_guard<std::mutex> lock(mVsLock);
    mVsPlaying.store(false);
    mVsPlayheadFrame.store(0.0);
    gPendingSeekFrame.store(0.0, std::memory_order_release);
    mCountInPrerollActive.store(false);
    mActiveBeatMap.store(nullptr, std::memory_order_release);
    mNextBeatMapIndex.store(0, std::memory_order_relaxed);
    gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
    gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
    resetBeatDetector();

    if (!valid) {
        mVsBuffer.reset();
        mVsTotalFrames.store(0, std::memory_order_release);
        mVsChannels = 2;
        std::lock_guard<std::mutex> analysisLock(mBeatAnalysisMutex);
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPending = false;
        mBeatAnalysisPcm.reset();
        return;
    }
    mVsChannels = channels;
    mVsTotalFrames.store(numFrames, std::memory_order_release);
    mVsBuffer = pcm;
    {
        std::lock_guard<std::mutex> analysisLock(mBeatAnalysisMutex);
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPcm = pcm;
        mBeatAnalysisChannels = channels;
        mBeatAnalysisForceVariable = (mMapLockMode.load(std::memory_order_relaxed) == MAP_MODE_VARIABLE_MAP);
        mBeatAnalysisPending = true;
    }
    mBeatAnalysisCv.notify_one();
}

void AudioEngine::unloadVsTrack() {
    std::lock_guard<std::mutex> lock(mVsLock);
    mVsPlaying.store(false);
    mVsPlayheadFrame.store(0.0);
    gPendingSeekFrame.store(0.0, std::memory_order_release);
    mCountInPrerollActive.store(false);
    mVsBuffer.reset();
    mVsTotalFrames.store(0, std::memory_order_release);
    mActiveBeatMap.store(nullptr, std::memory_order_release);
    mNextBeatMapIndex.store(0, std::memory_order_relaxed);
    gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
    gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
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
            mMapRegularityScore.store(map->regularityScore, std::memory_order_relaxed);
            mDetectedTernaryGroup.store(map->ternaryGroup, std::memory_order_relaxed);

            if (mAutoSyncBpmEnabled.load(std::memory_order_relaxed) &&
                mAutoSyncSource.load(std::memory_order_relaxed) != SYNC_SRC_INPUT) {
                mBpm.store(map->bpm, std::memory_order_relaxed);
                gSyncAnchorBpm.store(map->bpm, std::memory_order_relaxed);
                gSmoothedSyncBpm.store(map->bpm, std::memory_order_relaxed);
            }
        }
        if (mMetronomePlaying.load() && mCountInBeatsRemaining.load() <= 0) {
            requestClick(kClickAlign);
        }
    } else if (!playing && wasPlaying) {
        mCountInPrerollActive.store(false);
        resetBeatDetector();
    }
}

void AudioEngine::seekVs(float positionSec) {
    double targetFrame = std::max(0.0, static_cast<double>(positionSec) * 48000.0);
    gPendingSeekFrame.store(targetFrame, std::memory_order_release);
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
        requestClick(kClickAlign);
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
    if (mMetronomePlaying.load() && mVsPlaying.load() && mVsTotalFrames.load(std::memory_order_acquire) > 0) {
        requestClick(kClickAlign);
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
    return static_cast<float>(mVsTotalFrames.load(std::memory_order_acquire)) / 48000.0f;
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
    mIsRecording.store(false);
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
        mOutBusReadIdx.compare_exchange_strong(r, r + 1, std::memory_order_acq_rel);
    }
    size_t slot = (w % kOutBusRingFrames) * 2;
    mOutBusRing[slot] = left;
    mOutBusRing[slot + 1] = right;
    mOutBusWriteIdx.store(w + 1, std::memory_order_release);
}

bool AudioEngine::popOutBusFrame(float& outLeft, float& outRight) {
    for (;;) {
        size_t w = mOutBusWriteIdx.load(std::memory_order_acquire);
        size_t r = mOutBusReadIdx.load(std::memory_order_acquire);
        if (w == r) {
            outLeft = 0.0f;
            outRight = 0.0f;
            return false;
        }
        size_t slot = (r % kOutBusRingFrames) * 2;
        float l = mOutBusRing[slot];
        float rr = mOutBusRing[slot + 1];
        if (mOutBusReadIdx.compare_exchange_weak(r, r + 1, std::memory_order_acq_rel)) {
            outLeft = l;
            outRight = rr;
            return true;
        }
    }
}

void AudioEngine::pushMonitorFrame(float left, float right) {
    size_t w = mMonWriteIdx.load(std::memory_order_relaxed);
    size_t r = mMonReadIdx.load(std::memory_order_acquire);
    if ((w - r) >= kMonitorRingFrames) {
        mMonReadIdx.compare_exchange_strong(r, r + 1, std::memory_order_acq_rel);
    }
    size_t slot = (w % kMonitorRingFrames) * 2;
    mMonitorRing[slot] = left;
    mMonitorRing[slot + 1] = right;
    mMonWriteIdx.store(w + 1, std::memory_order_release);
}

bool AudioEngine::popMonitorFrame(float& outLeft, float& outRight) {
    for (;;) {
        size_t w = mMonWriteIdx.load(std::memory_order_acquire);
        size_t r = mMonReadIdx.load(std::memory_order_acquire);
        if (w == r) {
            outLeft = 0.0f;
            outRight = 0.0f;
            return false;
        }
        size_t slot = (r % kMonitorRingFrames) * 2;
        float l = mMonitorRing[slot];
        float rr = mMonitorRing[slot + 1];
        if (mMonReadIdx.compare_exchange_weak(r, r + 1, std::memory_order_acq_rel)) {
            outLeft = l;
            outRight = rr;
            return true;
        }
    }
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
    (void)audioStream;
    if (error == oboe::Result::ErrorDisconnected) {
        restartOnDeviceChange();
    }
}

void AudioEngine::renderOutputFrames(float* outStereo, int32_t numFrames) {
    std::memset(outStereo, 0, sizeof(float) * static_cast<size_t>(numFrames) * 2);

    {
        const double pendingSeek = gPendingSeekFrame.exchange(-1.0, std::memory_order_acq_rel);
        if (pendingSeek >= 0.0) {
            mVsPlayheadFrame.store(pendingSeek, std::memory_order_relaxed);
        }
        const uint32_t clickReq = gClickRequests.exchange(0, std::memory_order_acq_rel);
        if (clickReq & kClickFullReset) {
            mClickSubCounter = 0;
            mClickSampleCounter = 0.0;
            mClickBeepRemaining = 0;
        } else if (clickReq & kClickSubReset) {
            mClickSubCounter = 0;
        }
        if (clickReq & kClickAlign) {
            alignClickToVsPosition(mVsPlayheadFrame.load(std::memory_order_relaxed));
        }
    }

    const float sr = static_cast<float>(std::max(8000, mOutputSampleRate.load()));
    const bool outEnabled = mOutputEnabled.load();
    const float masterVol = outEnabled ? mMasterVolume.load() : 0.0f;

    const int userNum = std::max(1, mTimeSigNumerator.load(std::memory_order_relaxed));
    const int userDen = (mTimeSigDenominator.load(std::memory_order_relaxed) == 8) ? 8 : 4;
    const int userSubdiv = std::max(1, std::min(4, mSubdivision.load(std::memory_order_relaxed)));
    const bool userMeterOverride = mUserTimeSigOverride.load(std::memory_order_relaxed);
    const bool userSubOverride = mUserSubdivOverride.load(std::memory_order_relaxed);

    if (mClickSubCounter >= userSubdiv) {
        mClickSubCounter %= userSubdiv;
    }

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
    const int totalFrames = mVsTotalFrames.load(std::memory_order_acquire);

    const bool recording = mIsRecording.load(std::memory_order_relaxed);
    const bool recIn = mRecIncludeInput.load(std::memory_order_relaxed);
    const bool recVs = mRecIncludeVs.load(std::memory_order_relaxed);
    const bool recClick = mRecIncludeClick.load(std::memory_order_relaxed);
    const bool recStereo = mRecStereo.load(std::memory_order_relaxed);
    const bool inputStreamActive = mInputEnabled.load(std::memory_order_relaxed) && isInputStreamActive();
    const bool monitorOn = mInputMonitorEnabled.load(std::memory_order_relaxed) && inputStreamActive;
    const float monitorVol = mInputMonitorVolume.load(std::memory_order_relaxed);

    std::unique_lock<std::mutex> vsLock(mVsLock, std::try_to_lock);
    double playhead = mVsPlayheadFrame.load();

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

        if (mMetronomePlaying.load(std::memory_order_relaxed)) {
            const bool vsNow = mVsPlaying.load(std::memory_order_relaxed) && totalFrames > 0;
            const int countInRem = mCountInBeatsRemaining.load(std::memory_order_relaxed);
            const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
            const bool autoMapActive = mAutoSyncBpmEnabled.load(std::memory_order_relaxed) &&
                                       mAutoSyncSource.load(std::memory_order_relaxed) != SYNC_SRC_INPUT &&
                                       beatMap && beatMap->beatFrames.size() >= 2 &&
                                       (beatMap->rhythmicConfidenceHigh || beatMap->isUserVerified);
            const bool useMapMasterClock = autoMapActive && vsNow && countInRem <= 0;

            double effectiveBpm = (vsNow ? static_cast<double>(mBpm.load(std::memory_order_relaxed)) * vsRate
                                         : static_cast<double>(mBpm.load(std::memory_order_relaxed)));

            if (countInRem > 0 && beatMap && beatMap->beatFrames.size() >= 2 &&
                (beatMap->rhythmicConfidenceHigh || beatMap->isUserVerified)) {
                const double span48k = beatMap->beatFrames[1] - beatMap->beatFrames[0];
                if (span48k > 2000.0) {
                    const double bar1Bpm = clampd(60.0 / (span48k / 48000.0), 30.0, 300.0);
                    effectiveBpm = bar1Bpm * static_cast<double>(vsRate);
                }
            }

            if (mCountInPrerollActive.load(std::memory_order_relaxed) &&
                !vsNow && mStartVsAfterCountIn.load(std::memory_order_relaxed) && totalFrames > 0) {
                const double samplesPerBeatCountIn = (60.0 / std::max(15.0, effectiveBpm)) * static_cast<double>(sr);
                const double targetFrame0 = mCountInPrerollTargetFrame.load(std::memory_order_relaxed);
                const double remOutSamples = (static_cast<double>(countInRem) * samplesPerBeatCountIn) +
                                             std::max(0.0, mClickSampleCounter);
                const double remVsFrames48k = (remOutSamples / static_cast<double>(sr)) * 48000.0 * static_cast<double>(vsRate);
                if (remVsFrames48k <= targetFrame0) {
                    playhead = std::max(0.0, targetFrame0 - remVsFrames48k);
                    mVsPlayheadFrame.store(playhead, std::memory_order_relaxed);
                    mVsPlaying.store(true, std::memory_order_relaxed);
                }
            }

            if (useMapMasterClock) {
                const int mapSize = static_cast<int>(beatMap->beatFrames.size());
                int beatIndex = mNextBeatMapIndex.load(std::memory_order_relaxed);
                if (beatIndex < 0 || beatIndex > mapSize || playhead < gLastMapPlayhead.load(std::memory_order_relaxed) - 100.0) {
                    const auto it = std::lower_bound(beatMap->beatFrames.begin(), beatMap->beatFrames.end(), playhead);
                    beatIndex = static_cast<int>(it - beatMap->beatFrames.begin());
                } else {
                    while (beatIndex < mapSize && beatMap->beatFrames[static_cast<size_t>(beatIndex)] <= playhead) {
                        ++beatIndex;
                    }
                }
                gLastMapPlayhead.store(playhead, std::memory_order_relaxed);
                mNextBeatMapIndex.store(beatIndex, std::memory_order_relaxed);

                const double beat0 = beatMap->beatFrames[0];
                const double beat1 = beatMap->beatFrames[1];
                const double firstSpan = std::max(1000.0, beat1 - beat0);

                double continuousBeatPos = 0.0;
                double activeSpan48k = firstSpan;
                int curMapBeatIdx = 0;

                if (playhead < beat0) {
                    continuousBeatPos = (playhead - beat0) / firstSpan;
                    activeSpan48k = firstSpan;
                    curMapBeatIdx = 0;
                } else if (beatIndex < mapSize) {
                    curMapBeatIdx = std::max(0, beatIndex - 1);
                    const double startF = beatMap->beatFrames[static_cast<size_t>(curMapBeatIdx)];
                    const double endF = beatMap->beatFrames[static_cast<size_t>(beatIndex)];
                    activeSpan48k = std::max(1000.0, endF - startF);
                    const double frac = clampd((playhead - startF) / activeSpan48k, 0.0, 0.999999);
                    continuousBeatPos = static_cast<double>(curMapBeatIdx) + frac;
                } else {
                    curMapBeatIdx = mapSize - 1;
                    const double lastStart = beatMap->beatFrames[static_cast<size_t>(mapSize - 2)];
                    const double lastEnd = beatMap->beatFrames[static_cast<size_t>(mapSize - 1)];
                    activeSpan48k = std::max(1000.0, lastEnd - lastStart);
                    continuousBeatPos = static_cast<double>(mapSize - 1) + ((playhead - lastEnd) / activeSpan48k);
                }

                if (curMapBeatIdx < static_cast<int>(beatMap->barNumbers.size())) {
                    mCurrentBarNumber.store(beatMap->barNumbers[static_cast<size_t>(curMapBeatIdx)], std::memory_order_relaxed);
                }
                if (curMapBeatIdx < static_cast<int>(beatMap->timeSigNumerators.size()) &&
                    curMapBeatIdx < static_cast<int>(beatMap->timeSigDenominators.size())) {
                    mDetectedTimeSigNumerator.store(beatMap->timeSigNumerators[static_cast<size_t>(curMapBeatIdx)], std::memory_order_relaxed);
                    mDetectedTimeSigDenominator.store(beatMap->timeSigDenominators[static_cast<size_t>(curMapBeatIdx)], std::memory_order_relaxed);
                }
                if (curMapBeatIdx < static_cast<int>(beatMap->localSubdivisions.size())) {
                    mDetectedSubdivision.store(beatMap->localSubdivisions[static_cast<size_t>(curMapBeatIdx)], std::memory_order_relaxed);
                }

                // Respeita a subdivisão local do mapa quando o usuário não travou manualmente
                const int activeMapSubdiv = (!userSubOverride &&
                                             beatMap->rhythmicConfidenceHigh &&
                                             curMapBeatIdx < static_cast<int>(beatMap->localSubdivisions.size()))
                    ? std::max(1, std::min(4, beatMap->localSubdivisions[static_cast<size_t>(curMapBeatIdx)]))
                    : userSubdiv;

                const int masterTick = static_cast<int>(std::floor(continuousBeatPos * static_cast<double>(activeMapSubdiv) + 1e-6));
                const int prevMasterTick = gLastMapMasterTick.load(std::memory_order_relaxed);

                if (prevMasterTick == kUninitMasterTick) {
                    gLastMapMasterTick.store(masterTick, std::memory_order_relaxed);
                } else if (masterTick != prevMasterTick) {
                    gLastMapMasterTick.store(masterTick, std::memory_order_relaxed);

                    int subIndex = masterTick % activeMapSubdiv;
                    if (subIndex < 0) subIndex += activeMapSubdiv;
                    const bool mainBeat = (subIndex == 0);

                    if (mainBeat) {
                        const int beatIndexWhole = static_cast<int>(std::floor(continuousBeatPos + 1e-6));
                        const int safeIdx = std::max(0, std::min(mapSize - 1, beatIndexWhole));

                        // Usa o beatInBars local do mapa para acentuar o Tempo 1 real (inclusive em mudanças de compasso)
                        int beatInBar = (!userMeterOverride &&
                                         beatMap->rhythmicConfidenceHigh &&
                                         safeIdx < static_cast<int>(beatMap->beatInBars.size()))
                            ? beatMap->beatInBars[static_cast<size_t>(safeIdx)]
                            : (((beatIndexWhole % userNum) + userNum) % userNum + 1);

                        mCurrentBeat.store(beatInBar, std::memory_order_relaxed);

                        const bool accented = (beatInBar == 1) && accentFirst;
                        mClickFreq = accented ? 1500.0f : 1000.0f;
                        mClickBeepTotal = static_cast<int>(sr * (accented ? 0.042f : 0.032f));

                        // No modo LOCKED_GRID, mantém o BPM travado sem oscilação visual de 0.1 BPM
                        if (beatMap->lockMode == MAP_MODE_LOCKED_GRID) {
                            const float lockedBpm = clampf(beatMap->bpm, 45.0f, 240.0f);
                            mBpm.store(lockedBpm, std::memory_order_relaxed);
                            mDetectedBpm.store(lockedBpm, std::memory_order_relaxed);
                        } else {
                            const float anchorBpm = clampf(beatMap->bpm, 45.0f, 240.0f);
                            float instBpm = static_cast<float>(60.0 / (activeSpan48k / 48000.0));
                            if (std::abs(instBpm - anchorBpm) > anchorBpm * 0.25f) {
                                instBpm = anchorBpm;
                            }
                            float prevSmooth = gSmoothedSyncBpm.load(std::memory_order_relaxed);
                            if (prevSmooth <= 30.0f) prevSmooth = anchorBpm;
                            float nextSmooth = 0.80f * prevSmooth + 0.20f * instBpm;
                            gSmoothedSyncBpm.store(nextSmooth, std::memory_order_relaxed);
                            float roundedOscBpm = std::round(nextSmooth * 10.0f) / 10.0f;
                            mBpm.store(roundedOscBpm, std::memory_order_relaxed);
                            mDetectedBpm.store(roundedOscBpm, std::memory_order_relaxed);
                        }
                    } else {
                        mClickFreq = 780.0f;
                        mClickBeepTotal = static_cast<int>(sr * 0.020f);
                    }

                    mClickBeepRemaining = mClickBeepTotal;
                    mClickPhase = 0.0f;
                    mClickSubCounter = (subIndex + 1) % activeMapSubdiv;
                }
            } else {
                const int activeSubdiv = (countInRem > 0) ? 1 : userSubdiv;
                const BeatMap* mapForUnit = mActiveBeatMap.load(std::memory_order_acquire);
                const bool useQuarterUnit = (vsNow && mapForUnit && mapForUnit->beatFrames.size() >= 2);
                const double beatUnitFactor = useQuarterUnit ? 1.0 : (4.0 / static_cast<double>(userDen));

                const double samplesPerBeat = (60.0 / std::max(15.0, effectiveBpm)) * beatUnitFactor * static_cast<double>(sr);
                const double samplesPerTick = samplesPerBeat / static_cast<double>(activeSubdiv);

                // Ajuste fino de fase sem engasgos no relógio mestre (tanto ao vivo quanto em VS sem BeatMap)
                if (livePhaseNudge != 0 && countInRem <= 0) {
                    const float fwConf = mAutoSyncConfidence.load(std::memory_order_relaxed);
                    const double maxPullRatio = (fwConf >= 0.65f) ? 0.26 : 0.14;
                    const double maxNudge = samplesPerTick * maxPullRatio;
                    const double applied = clampd(static_cast<double>(livePhaseNudge), -maxNudge, maxNudge);
                    mClickSampleCounter += applied;
                    livePhaseNudge = 0;
                }

                if (mClickSampleCounter <= 0.0) {
                    if (countInRem > 0) {
                        const int isSixEightTwoPulse = (userNum == 6 && userDen == 8 &&
                            mSixEightFeelMode.load(std::memory_order_relaxed) != SIX_EIGHT_SIX_EIGHTHS);
                        const int countInBarBeats = isSixEightTwoPulse ? 2 : userNum;
                        const int nextBeat = (mCurrentBeat.load(std::memory_order_relaxed) % countInBarBeats) + 1;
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
                            }
                            mVsPlaying.store(true, std::memory_order_relaxed);
                            gLastMapMasterTick.store(-1, std::memory_order_relaxed);
                            gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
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
                                const int nextBeat = (mCurrentBeat.load(std::memory_order_relaxed) % userNum) + 1;
                                mCurrentBeat.store(nextBeat, std::memory_order_relaxed);
                                const bool accented = (nextBeat == 1) && accentFirst;
                                mClickFreq = accented ? 1500.0f : 1000.0f;
                                mClickBeepTotal = static_cast<int>(sr * (accented ? 0.042f : 0.032f));
                            } else {
                                mClickFreq = 780.0f;
                                mClickBeepTotal = static_cast<int>(sr * 0.020f);
                            }
                            mClickBeepRemaining = mClickBeepTotal;
                            mClickPhase = 0.0f;
                            mClickSubCounter = (mClickSubCounter + 1) % activeSubdiv;
                            mClickSampleCounter += samplesPerTick;
                        }
                    }
                }
                mClickSampleCounter -= 1.0;
            }

            if (mClickBeepRemaining > 0) {
                const int visualSubdiv = (countInRem > 0) ? 1 : userSubdiv;
                const float progress = 1.0f - (static_cast<float>(mClickBeepRemaining) /
                                               static_cast<float>(std::max(1, mClickBeepTotal)));
                const float env = std::exp(-progress * 5.5f);
                const float subGain = (mClickSubCounter == 1 || visualSubdiv == 1) ? 0.75f : 0.45f;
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

        const bool hasVsData = vsLock.owns_lock() && mVsPlaying.load() && totalFrames > 0 && mVsBuffer && !mVsBuffer->empty();
        if (hasVsData) {
            if (loopOn && loopEndFrame > loopStartFrame && playhead >= loopEndFrame) {
                playhead = loopStartFrame;
                if (mMetronomePlaying.load()) {
                    alignClickToVsPosition(playhead);
                }
            }
            if (playhead >= static_cast<double>(totalFrames - 1)) {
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
                const size_t ch = static_cast<size_t>(std::max(1, mVsChannels));
                const std::vector<int16_t>& buf = *mVsBuffer;
                const int idx0 = static_cast<int>(playhead);
                const int idx1 = std::min(idx0 + 1, totalFrames - 1);
                const float frac = static_cast<float>(playhead - static_cast<double>(idx0));
                const size_t i0 = static_cast<size_t>(idx0) * ch;
                const size_t i1 = static_cast<size_t>(idx1) * ch;

                const float l0 = buf[i0] / 32768.0f;
                const float l1 = buf[i1] / 32768.0f;
                const float r0 = (ch > 1) ? buf[i0 + 1] / 32768.0f : l0;
                const float r1 = (ch > 1) ? buf[i1 + 1] / 32768.0f : l1;
                const float rawL = l0 + (l1 - l0) * frac;
                const float rawR = r0 + (r1 - r0) * frac;

                feedBeatDetectorSample(0.5f * (rawL + rawR), sr, true);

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

        if (monitorOn) {
            float monL = 0.0f, monR = 0.0f;
            if (popMonitorFrame(monL, monR)) {
                mixL += monL * monitorVol;
                mixR += monR * monitorVol;
            }
        }

        int refRem = mRefToneSamplesRemaining.load();
        if (refRem > 0) {
            float refSample = std::sin(mRefTonePhase) * 0.35f;
            mRefTonePhase += (kTwoPi * mRefToneFreq.load()) / sr;
            if (mRefTonePhase > kTwoPi) mRefTonePhase -= kTwoPi;
            mRefToneSamplesRemaining.store(refRem - 1);
            mixL += refSample;
            mixR += refSample;
        }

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
            constexpr float thresh = 0.251f;  // -12 dBFS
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
            constexpr float ceilLin = 0.841f;  // -1.5 dBFS
            inL = clampf(inL, -ceilLin, ceilLin);
            inR = clampf(inR, -ceilLin, ceilLin);
        }

        float mono = 0.5f * (inL + inR);
        sumSq += mono * mono;

        if (syncSrc == SYNC_SRC_INPUT) {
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

    static thread_local int pitchFramesSinceRun = 0;
    pitchFramesSinceRun += numFrames;

    if (levelDb > -48.0f) {
        const int sr = std::max(8000, mInputSampleRate.load());
        if (pitchFramesSinceRun >= sr / 50) {
            pitchFramesSinceRun = 0;

            const int minLag = sr / 1000;
            const int maxLag = std::min(static_cast<int>(kPitchBufferSize / 2), sr / 45);
            const int span = 2 * maxLag;

            float win[kPitchBufferSize];
            const size_t base = (static_cast<size_t>(mPitchWritePos) + kPitchBufferSize -
                                 static_cast<size_t>(span)) % kPitchBufferSize;
            for (int k = 0; k < span; ++k) {
                win[k] = mPitchWindow[(base + static_cast<size_t>(k)) % kPitchBufferSize];
            }

            float normA = 0.0f;
            for (int j = 0; j < maxLag; j += 2) {
                normA += win[j] * win[j];
            }

            float bestCorr = 0.0f;
            int bestLag = 0;

            for (int lag = minLag; lag < maxLag; ++lag) {
                float corr = 0.0f;
                float normB = 0.0f;
                for (int j = 0; j < maxLag; j += 2) {
                    const float b = win[j + lag];
                    corr += win[j] * b;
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
        }
    } else {
        mDetectedPitchHz.store(0.0f);
    }
}
