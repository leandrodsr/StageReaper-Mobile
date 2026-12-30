#include "AudioEngine.h"
#include "AvClockMap.h"
#include "RecBusWindow.h"
#include "RateTo48k.h"
#include "StudioSynth.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <iterator>
#include <memory>
#include <mutex>
#include <sstream>
#include <string>
#include <thread>
#include <unordered_map>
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

// Ultimo relogio usado pelo callback (so o callback de saida le/escreve)
constexpr int kClockNone = 0;
constexpr int kClockCountIn = 1;
constexpr int kClockMap = 2;
constexpr int kClockGrid = 3;
constexpr int kClockFree = 4;
int gLastClockKind = kClockNone;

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

// ---------------------------------------------------------------------------
// Metadados v4 do mapa (candidatos, porcentagens, separacao auto x manual).
// Tabela lateral indexada pelo ponteiro imutavel do BeatMap publicado: o callback de audio nunca
// toca nela; so export/import/edicoes (threads de UI/worker) a consultam.
// ---------------------------------------------------------------------------
struct BeatMapExtras {
    int64_t firstAudibleSample = -1;
    int64_t gridAnchorSample = 0;
    int64_t downbeatSample = 0;
    float noiseFloorDb = -96.0f;
    float signalFloorDb = -60.0f;
    float adherencePct = 0.0f;
    float stabilityPct = 0.0f;
    float confidencePct = 0.0f;
    float firstHalfBpm = 0.0f;
    float secondHalfBpm = 0.0f;
    int tempoChangeCount = 0;
    int meterChangeCount = 0;
    std::vector<stagereaper::TempoCandidate> candidates;
    // Etapa 4 — diagnosticos da calibragem real (deriva de andamento / travamento de fase)
    float tempoDriftMs = 0.0f;
    bool autoFollowsDrift = false;
    float phaseLockRatio = 0.0f;
    float pulseSalience = 0.0f;

    // Deteccao automatica original (preservada mesmo depois de edicoes manuais)
    bool hasAuto = false;
    float autoBpm = 0.0f;
    int64_t autoDownbeatSample = 0;
    int autoTimeSigNumerator = 4;
    int autoTimeSigDenominator = 4;
    int autoSubdivision = 1;
    float autoConfidencePct = 0.0f;

    // Edicao manual do usuario (separada da deteccao)
    bool manualEdited = false;
    std::string manualLastAction;
    double manualPhaseShiftMs = 0.0;
    float manualTempoFactor = 1.0f;
};

std::mutex gExtrasMutex;
std::unordered_map<const void*, std::shared_ptr<const BeatMapExtras>> gBeatMapExtras;

void setBeatMapExtras(const void* map, std::shared_ptr<const BeatMapExtras> extras) {
    if (!map) return;
    std::lock_guard<std::mutex> lock(gExtrasMutex);
    if (extras) {
        gBeatMapExtras[map] = std::move(extras);
    } else {
        gBeatMapExtras.erase(map);
    }
}

std::shared_ptr<const BeatMapExtras> getBeatMapExtras(const void* map) {
    if (!map) return nullptr;
    std::lock_guard<std::mutex> lock(gExtrasMutex);
    auto it = gBeatMapExtras.find(map);
    return (it != gBeatMapExtras.end()) ? it->second : nullptr;
}

// Copia os metadados do mapa atual para uma edicao manual, preservando a deteccao automatica.
std::shared_ptr<BeatMapExtras> extrasForManualEdit(const void* fromMap, const char* action) {
    auto base = getBeatMapExtras(fromMap);
    auto next = base ? std::make_shared<BeatMapExtras>(*base) : std::make_shared<BeatMapExtras>();
    next->manualEdited = true;
    next->manualLastAction = action ? action : "edit";
    return next;
}

// V7.5 (auditoria C2): libera o que passou da carência de 3 s. Chamado ao retirar algo e também pela thread de
// serviço (~1 s), para o VS antigo não ficar na RAM até a próxima troca. Nunca no callback de áudio.
void collectRetiredMaps() {
    using clock = std::chrono::steady_clock;
    const auto now = clock::now();
    std::vector<RetiredMap> expired;
    {
        std::lock_guard<std::mutex> lock(gRetiredMutex);
        if (gRetiredMaps.empty()) return;
        auto split = std::partition(gRetiredMaps.begin(), gRetiredMaps.end(),
                                    [&](const RetiredMap& r) {
                                        return now - r.at <= std::chrono::seconds(3);
                                    });
        std::move(split, gRetiredMaps.end(), std::back_inserter(expired));
        gRetiredMaps.erase(split, gRetiredMaps.end());
    }
    if (!expired.empty()) {
        std::lock_guard<std::mutex> lock(gExtrasMutex);
        for (const RetiredMap& r : expired) gBeatMapExtras.erase(r.map.get());
    }
    // `expired` e liberado aqui, fora de qualquer lock e sempre fora do callback de audio.
}

void retireBeatMap(std::shared_ptr<void> map) {
    collectRetiredMaps();
    std::lock_guard<std::mutex> lock(gRetiredMutex);
    gRetiredMaps.push_back({std::move(map), std::chrono::steady_clock::now()});
}

// ---------------------------------------------------------------------------
// PCM do VS publicado de forma imutavel: o callback le um unico ponteiro atomico (dados + canais +
// frames sempre coerentes) sem mutex. O buffer antigo so e liberado >= 3 s depois, fora do audio.
// ---------------------------------------------------------------------------
struct VsPcmView {
    std::shared_ptr<const std::vector<int16_t>> owner;
    const int16_t* data = nullptr;
    int channels = 2;
    int frames = 0;
};
std::atomic<const VsPcmView*> gVsView{nullptr};

// v7.0 Estúdio: "VS silencioso" — transporte com duração e sem dados (o callback lê silêncio), para o modo
// SYNTH tocar com o MESMO playhead/relógios quando a música não tem VS vinculado.
void publishSilentVsView(int frames) {
    auto* view = new VsPcmView();
    view->data = nullptr;
    view->channels = 2;
    view->frames = std::max(1, frames);
    const VsPcmView* old = gVsView.exchange(view, std::memory_order_acq_rel);
    if (old) {
        retireBeatMap(std::shared_ptr<void>(const_cast<VsPcmView*>(old),
                                            [](void* p) { delete static_cast<VsPcmView*>(p); }));
    }
}

void publishVsView(std::shared_ptr<const std::vector<int16_t>> pcm, int channels, int frames) {
    const VsPcmView* next = nullptr;
    if (pcm && !pcm->empty() && channels > 0 && frames > 0) {
        auto* view = new VsPcmView();
        view->owner = std::move(pcm);
        view->data = view->owner->data();
        view->channels = channels;
        view->frames = frames;
        next = view;
    }
    const VsPcmView* old = gVsView.exchange(next, std::memory_order_acq_rel);
    if (old) {
        retireBeatMap(std::shared_ptr<void>(const_cast<VsPcmView*>(old),
                                            [](void* p) { delete static_cast<VsPcmView*>(p); }));
    }
}

// ---------------------------------------------------------------------------
// Trava manual x Auto-Sync: o BPM automatico so e gravado se o Auto-Sync AINDA estiver ligado e o
// BPM nao tiver sido trocado no meio do caminho (-1, +1, TAP gravam o BPM manual depois de desligar
// o Auto-Sync). Le o valor ANTES de checar a flag, entao um BPM manual nunca e sobrescrito.
// ---------------------------------------------------------------------------
inline bool storeAutoBpmIfStillAuto(std::atomic<float>& bpm,
                                    const std::atomic<bool>& autoEnabled,
                                    float value) {
    float expected = bpm.load(std::memory_order_acquire);
    if (!autoEnabled.load(std::memory_order_acquire)) return false;
    if (expected == value) return true;
    return bpm.compare_exchange_strong(expected, value, std::memory_order_acq_rel, std::memory_order_relaxed);
}

// Intencao da publicacao corrente (definida sob mBeatAnalysisMutex, logo antes de publishBeatMap)
enum class PublishIntent : int {
    AutoAnalysis = 0,   // resultado do analisador offline
    UserTempoEdit = 1,  // x2 / /2 / escala de BPM pedida pelo usuario
    UserPhaseEdit = 2,  // Tempo 1 / deslocamento de fase / modo de trava
    Import = 3          // mapa salvo (.beatmap.json) restaurado
};
PublishIntent gPublishIntent = PublishIntent::AutoAnalysis;

// ---------------------------------------------------------------------------
// Relogio de grade ancorado no VS (trava manual / mapa de baixa confianca).
// O clique e funcao pura da posicao REAL do VS em samples 48 kHz: seek, pausa, loop, taxa de
// reproducao e retorno do segundo plano nao acumulam erro. Estado so tocado pelo thread de audio,
// exceto o pedido de re-ancoragem (atomico).
// ---------------------------------------------------------------------------
struct VsGridClock {
    bool valid = false;
    double anchorFrame = 0.0;   // frame 48 kHz onde anchorBeat vale
    double anchorBeat = 0.0;    // posicao continua de batida no anchorFrame
    float bpm = 0.0f;
    double unitFactor = 1.0;
};
VsGridClock gGridClock;
std::atomic<uint32_t> gGridReanchorSeq{1};
uint32_t gGridReanchorSeen = 0;
// Ultima posicao de batida tocada pelo relogio do mapa (para a troca mapa -> grade ser continua)
bool gMapBeatPosValid = false;
double gMapBeatPos = 0.0;
double gMapBeatPosPlayhead = -1.0;

inline void requestGridReanchor() {
    gGridReanchorSeq.fetch_add(1, std::memory_order_acq_rel);
}

// Count-In: duracao exata de uma batida em frames 48 kHz do VS, definida uma unica vez no startCountIn
std::atomic<double> gCountInBeatFrames48k{0.0};
std::atomic<bool> gCountInFollowsVsRate{false};
// Armacao atomica do Count-In: contagem + seek + play do VS entram em vigor no MESMO bloco de audio
std::atomic<uint32_t> gCountInArmSeq{0};
uint32_t gCountInArmSeen = 0;
std::atomic<double> gCountInPendingSeek{-1.0};
std::atomic<int> gCountInPendingVsPlay{-1};  // -1 = nao mexe, 0 = para, 1 = toca

// Auditoria Geral: pedidos da UI para o tom de referencia e a vinheta. A UI so posta o pedido (amostras);
// o callback e o UNICO dono do contador e das fases (antes a UI zerava a fase e o callback sobrescrevia o
// contador com o valor antigo - um toque durante o tom podia ser perdido; corrida de dados no float).
std::atomic<int> gRefToneRequest{0};
std::atomic<int> gRiffRequest{0};

// Worker de servico do Flywheel ao vivo (autocorrelacao fora do callback)
std::atomic<bool> gLiveEvalStop{false};
std::atomic<bool> gLiveEvalRunning{false};

// Etapa 4 — semantica UNICA de compasso x pulso do clique (relogios, Count-In, grade e mapa):
//  - o BPM e SEMPRE em seminimas (convencao de DAW/VST; o gabarito do usuario vem dai);
//  - x/4: pulso = seminima; x/8 simples (5/8, 7/8...): pulso = colcheia;
//  - x/8 composto (6/8, 9/8, 12/8): colcheias (padrao do app, 6 cliques no 6/8) ou seminima
//    pontuada quando a sensacao TWO_DOTTED foi escolhida (2 cliques no 6/8).
struct MeterPulse {
    double unitQuarters;  // duracao de um pulso do clique em seminimas
    int pulsesPerBar;     // pulsos do clique por compasso (numeracao da grade = numeracao do clique)
};
inline MeterPulse meterPulseOf(int num, int den, int sixEightFeel) {
    const int n = std::max(1, std::min(16, num));
    if (den != 8) return {1.0, n};
    if (n >= 6 && (n % 3) == 0 && sixEightFeel == AudioEngine::SIX_EIGHT_TWO_DOTTED) return {1.5, n / 3};
    return {0.5, n};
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

    // Thread de servico do detector ao vivo: roda a autocorrelacao que antes pesava no callback.
    // Destacada (o motor e um singleton de processo); o destrutor sinaliza e aguarda o encerramento.
    gLiveEvalStop.store(false, std::memory_order_release);
    gLiveEvalRunning.store(true, std::memory_order_release);
    std::thread([this] {
        int clockTick = 0;
        int janitorTick = 0;
        while (!gLiveEvalStop.load(std::memory_order_acquire)) {
            mFlywheel.serviceLiveEvaluation();
            // V7.5 (auditoria C2): VS/mapa retirados saem da RAM ~3–4 s depois, sem esperar outra troca
            if (++janitorTick >= 50) {
                janitorTick = 0;
                collectRetiredMaps();
            }
            // Relogios do Oboe a cada ~100 ms (timestamps de saida/entrada e latencias medidas)
            if (++clockTick >= 5) {
                clockTick = 0;
                serviceStreamClocks();
            }
            std::this_thread::sleep_for(std::chrono::milliseconds(20));
        }
        gLiveEvalRunning.store(false, std::memory_order_release);
    }).detach();
}

AudioEngine::~AudioEngine() {
    gLiveEvalStop.store(true, std::memory_order_release);
    for (int i = 0; i < 50 && gLiveEvalRunning.load(std::memory_order_acquire); ++i) {
        std::this_thread::sleep_for(std::chrono::milliseconds(10));
    }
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
    // Novo stream (troca de rota / retorno do segundo plano): o clique se realinha a posicao real do VS
    // em vez de continuar um contador de saida que pode ter mudado de taxa ou perdido blocos.
    if (mMetronomePlaying.load(std::memory_order_relaxed) && mCountInBeatsRemaining.load(std::memory_order_relaxed) <= 0) {
        requestClick(kClickAlign);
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
    // Contador na mesma base do framesWritten do Oboe (stream novo comeca em 0)
    mOutFrameCounter.store(0, std::memory_order_relaxed);
    mOutBusWrittenEnd.store(0, std::memory_order_relaxed);
    mInToOutValid.store(false, std::memory_order_relaxed);
    mOutLatencyFramesEst.store(mOutputStream->getBufferSizeInFrames() + mOutputStream->getFramesPerBurst(),
                               std::memory_order_relaxed);

    result = mOutputStream->requestStart();
    mOutputRunning.store(result == oboe::Result::OK, std::memory_order_release);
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
    mInFrameCounter.store(0, std::memory_order_relaxed);
    mInToOutValid.store(false, std::memory_order_relaxed);
    mInLatencyFramesEst.store(mInputStream->getFramesPerBurst() + mInputStream->getSampleRate() / 200,
                              std::memory_order_relaxed);
    mEqDirty.store(true);
    mMonWriteIdx.store(0);
    mMonReadIdx.store(0);

    oboe::Result result = mInputStream->requestStart();
    mInputRunning.store(result == oboe::Result::OK, std::memory_order_release);
    return result == oboe::Result::OK;
}

void AudioEngine::closeOutputStream() {
    mOutputRunning.store(false, std::memory_order_release);
    if (mOutputStream) {
        mOutputStream->stop();
        mOutputStream->close();
        mOutputStream.reset();
    }
}

void AudioEngine::closeInputStream() {
    mInputRunning.store(false, std::memory_order_release);
    if (mInputStream) {
        mInputStream->stop();
        mInputStream->close();
        mInputStream.reset();
    }
    mInputLevelDb.store(-96.0f);
    mDetectedPitchHz.store(0.0f);
}

// Lidos pelo callback de audio e pela UI: flags atomicas em vez de tocar no shared_ptr do stream, que
// a troca de dispositivo (USB plugado/desplugado) zera em outra thread — corrida real apontada pelo TSan.
bool AudioEngine::isOutputStreamActive() const {
    return mOutputRunning.load(std::memory_order_acquire);
}

bool AudioEngine::isInputStreamActive() const {
    return mInputRunning.load(std::memory_order_acquire);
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

    const PublishIntent intent = gPublishIntent;
    gPublishIntent = PublishIntent::AutoAnalysis;
    const bool autoSync = mAutoSyncBpmEnabled.load(std::memory_order_acquire) &&
                          mAutoSyncSource.load(std::memory_order_relaxed) != SYNC_SRC_INPUT;
    // Trava manual: so uma acao explicita de andamento (x2, /2, import de mapa revisado) pode trocar o
    // BPM com o Auto-Sync desligado. Edicao de fase / Tempo 1 nunca mexe no BPM travado pelo usuario.
    const bool tempoOverride = applyImmediately &&
                               (intent == PublishIntent::UserTempoEdit || intent == PublishIntent::Import);

    bool tempoApplied = false;
    if (tempoOverride) {
        mBpm.store(published->bpm, std::memory_order_release);
        tempoApplied = true;
    } else if (autoSync) {
        tempoApplied = storeAutoBpmIfStillAuto(mBpm, mAutoSyncBpmEnabled, published->bpm);
    }

    if (tempoApplied || (applyImmediately && autoSync)) {
        gSyncAnchorBpm.store(published->bpm, std::memory_order_relaxed);
        gSmoothedSyncBpm.store(published->bpm, std::memory_order_relaxed);
        if (!mUserTimeSigOverride.load(std::memory_order_relaxed)) {
            mTimeSigNumerator.store(published->primaryTimeSigNumerator, std::memory_order_relaxed);
            mTimeSigDenominator.store(published->primaryTimeSigDenominator, std::memory_order_relaxed);
        }
        // Semínima padrão (1x): a subdivisão detectada no mapa é só informativa (getDetectedSubdivision).
        // O clique só sai de 1x por chamada explícita da UI (setSubdivision / setManualSubdivision).
        DetSpinLock guard;
        mFlywheel.resetLiveState(published->bpm);
    }

    // Sem troca silenciosa de relogio: com o VS tocando sob trava manual, um mapa automatico que chega
    // no meio da musica NAO re-ancora a grade em uso. Edicoes do usuario e mapas carregados com o VS
    // parado re-ancoram a grade no Tempo 1 publicado.
    const bool vsRunning = mVsPlaying.load(std::memory_order_relaxed);
    const bool userAction = applyImmediately;

    mNextBeatMapIndex.store(0, std::memory_order_relaxed);
    gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
    gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
    mActiveBeatMap.store(published, std::memory_order_release);
    // Pedido depois da publicacao: o callback sempre re-ancora no Tempo 1 do mapa NOVO.
    if (userAction || !vsRunning || autoSync) {
        requestGridReanchor();
    }

    if (mMetronomePlaying.load(std::memory_order_relaxed) && vsRunning &&
        (userAction || autoSync)) {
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

    auto extras = std::make_shared<BeatMapExtras>();
    extras->firstAudibleSample = vsMap.firstAudibleSample;
    extras->gridAnchorSample = std::max<int64_t>(0, vsMap.gridAnchorSample);
    extras->downbeatSample = map->firstBeatSample;
    extras->noiseFloorDb = vsMap.noiseFloorDb;
    extras->signalFloorDb = vsMap.signalFloorDb;
    extras->adherencePct = vsMap.adherencePct;
    extras->stabilityPct = vsMap.stabilityPct;
    extras->confidencePct = vsMap.confidencePct;
    extras->firstHalfBpm = vsMap.firstHalfBpm;
    extras->secondHalfBpm = vsMap.secondHalfBpm;
    extras->tempoChangeCount = vsMap.tempoChangeCount;
    extras->meterChangeCount = vsMap.meterChangeCount;
    extras->candidates = vsMap.tempoCandidates;
    extras->tempoDriftMs = vsMap.tempoDriftMs;
    extras->autoFollowsDrift = vsMap.autoFollowsDrift;
    extras->phaseLockRatio = vsMap.phaseLockRatio;
    extras->pulseSalience = vsMap.pulseSalience;
    extras->hasAuto = true;
    extras->autoBpm = map->bpm;
    extras->autoDownbeatSample = map->firstBeatSample;
    extras->autoTimeSigNumerator = map->primaryTimeSigNumerator;
    extras->autoTimeSigDenominator = map->primaryTimeSigDenominator;
    extras->autoSubdivision = map->suggestedSubdivision;
    extras->autoConfidencePct = vsMap.confidencePct;

    {
        std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
        if (mStopBeatAnalysis || generation != mBeatAnalysisGeneration) return;
        setBeatMapExtras(map.get(), extras);
        gPublishIntent = PublishIntent::AutoAnalysis;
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
        const double exactPeriod = (60.0 / static_cast<double>(std::max(30.0f, next->bpm))) *
            meterPulseOf(next->primaryTimeSigNumerator, next->primaryTimeSigDenominator, next->compoundSixEightFeel).unitQuarters *
            48000.0;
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

        auto extras = extrasForManualEdit(cur, "lockMode");
        std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
        setBeatMapExtras(next.get(), extras);
        gPublishIntent = PublishIntent::UserPhaseEdit;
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
    const MeterPulse curPulse = meterPulseOf(cur->primaryTimeSigNumerator, cur->primaryTimeSigDenominator, cur->compoundSixEightFeel);
    const double exactPeriod = (60.0 / static_cast<double>(std::max(30.0f, cur->bpm))) * curPulse.unitQuarters * 48000.0;

    // Recua a partir do ponto tocado em COMPASSOS INTEIROS ate o primeiro Tempo 1 dentro da faixa: a grade
    // e numerada a partir da 1a batida, entao recuar por batidas soltas tirava o "1" do lugar marcado.
    const double barFrames = exactPeriod * static_cast<double>(std::max(1, curPulse.pulsesPerBar));
    double newFirstBeat = playhead;
    while (newFirstBeat - barFrames >= 0.0) {
        newFirstBeat -= barFrames;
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

    auto extras = extrasForManualEdit(cur, "downbeat");
    extras->downbeatSample = next->firstBeatSample;
    std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
    setBeatMapExtras(next.get(), extras);
    gPublishIntent = PublishIntent::UserPhaseEdit;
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

    auto extras = extrasForManualEdit(cur, "phaseShift");
    extras->downbeatSample = next->firstBeatSample;
    extras->manualPhaseShiftMs += static_cast<double>(deltaMs);
    std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
    setBeatMapExtras(next.get(), extras);
    gPublishIntent = PublishIntent::UserPhaseEdit;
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
    const double exactPeriod = (60.0 / static_cast<double>(newBpm)) *
        meterPulseOf(cur->primaryTimeSigNumerator, cur->primaryTimeSigDenominator, cur->compoundSixEightFeel).unitQuarters *
        48000.0;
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

    auto extras = extrasForManualEdit(cur, "tempoScale");
    extras->manualTempoFactor *= factor;
    extras->downbeatSample = next->firstBeatSample;
    std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
    setBeatMapExtras(next.get(), extras);
    gPublishIntent = PublishIntent::UserTempoEdit;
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
    const auto extras = getBeatMapExtras(map);
    const bool manual = map->isUserVerified || (extras && extras->manualEdited);

    std::ostringstream oss;
    oss.precision(6);
    oss << std::fixed;
    // JSON valido sempre: nada de NaN/Inf (o Kotlin le com org.json)
    auto num = [](double v) { return std::isfinite(v) ? v : 0.0; };
    auto pct = [&](float v) { return num(std::max(0.0, std::min(100.0, static_cast<double>(v)))); };

    oss << "{\n";
    // Cabecalho canonico v4: todas as posicoes em samples a 48 kHz na linha do tempo original do VS
    oss << "  \"schema\": \"stagereaper.beatmap\",\n";
    oss << "  \"version\": " << stagereaper::kBeatMapPayloadVersion << ",\n";
    oss << "  \"sampleRate\": " << stagereaper::kBeatMapSampleRate << ",\n";
    oss << "  \"timeUnit\": \"samples48k\",\n";
    oss << "  \"trackFrames\": " << mVsTotalFrames.load(std::memory_order_acquire) << ",\n";
    oss << "  \"source\": \"" << (manual ? "manual" : "auto") << "\",\n";
    // Chaves legadas (lidas pela Etapa 1: NativeAudioBridge / StageStudioExtensions / MainActivity)
    oss << "  \"primaryBpm\": " << num(map->bpm) << ",\n";
    oss << "  \"firstBeatSample\": " << map->firstBeatSample << ",\n";
    oss << "  \"detectedSubdivision\": " << map->suggestedSubdivision << ",\n";
    oss << "  \"primaryTimeSigNumerator\": " << map->primaryTimeSigNumerator << ",\n";
    oss << "  \"primaryTimeSigDenominator\": " << map->primaryTimeSigDenominator << ",\n";
    oss << "  \"lockMode\": " << map->lockMode << ",\n";
    oss << "  \"compoundSixEightFeel\": " << map->compoundSixEightFeel << ",\n";
    oss << "  \"regularityScore\": " << num(map->regularityScore) << ",\n";
    oss << "  \"intervalOutlierRatio\": " << num(map->intervalOutlierRatio) << ",\n";
    oss << "  \"isUserVerified\": " << (map->isUserVerified ? "true" : "false") << ",\n";
    oss << "  \"hasMeterChanges\": " << (map->hasMeterChanges ? "true" : "false") << ",\n";
    oss << "  \"hasSubdivisionChanges\": " << (map->hasSubdivisionChanges ? "true" : "false") << ",\n";
    oss << "  \"rhythmicConfidenceHigh\": " << (map->rhythmicConfidenceHigh ? "true" : "false") << ",\n";
    oss << "  \"ternaryGroup\": " << (map->ternaryGroup ? "true" : "false") << ",\n";

    // Separacao: primeiro som audivel x grade x Tempo 1 (downbeat)
    const BeatMapExtras emptyExtras;
    const BeatMapExtras& ex = extras ? *extras : emptyExtras;
    oss << "  \"firstAudibleSample\": " << ex.firstAudibleSample << ",\n";
    oss << "  \"gridAnchorSample\": " << (extras ? ex.gridAnchorSample : static_cast<int64_t>(std::llround(map->beatFrames[0]))) << ",\n";
    oss << "  \"downbeatSample\": " << map->firstBeatSample << ",\n";
    oss << "  \"noiseFloorDb\": " << num(ex.noiseFloorDb) << ",\n";
    oss << "  \"signalFloorDb\": " << num(ex.signalFloorDb) << ",\n";
    oss << "  \"adherencePct\": " << pct(ex.adherencePct) << ",\n";
    oss << "  \"stabilityPct\": " << pct(ex.stabilityPct) << ",\n";
    oss << "  \"confidencePct\": " << pct(ex.confidencePct) << ",\n";
    oss << "  \"firstHalfBpm\": " << num(ex.firstHalfBpm) << ",\n";
    oss << "  \"secondHalfBpm\": " << num(ex.secondHalfBpm) << ",\n";
    oss << "  \"tempoChangeCount\": " << ex.tempoChangeCount << ",\n";
    oss << "  \"meterChangeCount\": " << ex.meterChangeCount << ",\n";
    oss << "  \"bpmUnit\": \"quarter\",\n";
    oss << "  \"tempoDriftMs\": " << num(ex.tempoDriftMs) << ",\n";
    oss << "  \"autoFollowsDrift\": " << (ex.autoFollowsDrift ? "true" : "false") << ",\n";
    oss << "  \"phaseLockRatio\": " << num(ex.phaseLockRatio) << ",\n";
    oss << "  \"pulseSalience\": " << num(ex.pulseSalience) << ",\n";

    // Deteccao automatica (preservada) x edicao manual do usuario
    oss << "  \"autoDetection\": {"
        << "\"available\": " << (ex.hasAuto ? "true" : "false")
        << ", \"bpm\": " << num(ex.hasAuto ? ex.autoBpm : map->bpm)
        << ", \"downbeatSample\": " << (ex.hasAuto ? ex.autoDownbeatSample : map->firstBeatSample)
        << ", \"timeSigNumerator\": " << (ex.hasAuto ? ex.autoTimeSigNumerator : map->primaryTimeSigNumerator)
        << ", \"timeSigDenominator\": " << (ex.hasAuto ? ex.autoTimeSigDenominator : map->primaryTimeSigDenominator)
        << ", \"subdivision\": " << (ex.hasAuto ? ex.autoSubdivision : map->suggestedSubdivision)
        << ", \"confidencePct\": " << pct(ex.autoConfidencePct)
        << "},\n";
    oss << "  \"manualEdit\": {"
        << "\"edited\": " << (manual ? "true" : "false")
        << ", \"lastAction\": \"" << (ex.manualLastAction.empty() ? (manual ? "verified" : "none") : ex.manualLastAction) << "\""
        << ", \"bpm\": " << num(map->bpm)
        << ", \"downbeatSample\": " << map->firstBeatSample
        << ", \"phaseShiftMs\": " << num(ex.manualPhaseShiftMs)
        << ", \"tempoFactor\": " << num(ex.manualTempoFactor)
        << "},\n";

    oss << "  \"tempoCandidates\": [";
    for (size_t i = 0; i < ex.candidates.size(); ++i) {
        const auto& c = ex.candidates[i];
        if (i > 0) oss << ", ";
        oss << "{\"bpm\": " << num(c.bpm)
            << ", \"ratio\": " << num(c.ratio)
            << ", \"adherencePct\": " << pct(c.adherencePct)
            << ", \"stabilityPct\": " << pct(c.stabilityPct)
            << ", \"confidencePct\": " << pct(c.confidencePct)
            << ", \"scorePct\": " << pct(c.scorePct)
            << ", \"firstHalfBpm\": " << num(c.firstHalfBpm)
            << ", \"secondHalfBpm\": " << num(c.secondHalfBpm)
            << ", \"phaseSample\": " << c.phaseSample
            << ", \"selected\": " << (c.selected ? "true" : "false") << "}";
    }
    oss << "],\n";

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

namespace {
// Recorta o objeto/array JSON (sem aninhamento do mesmo tipo) que segue a chave dada.
std::string sliceJsonValue(const std::string& json, const std::string& key, char open, char close) {
    const size_t pos = findJsonKeyValuePos(json, key);
    if (pos == std::string::npos || json[pos] != open) return "";
    int depth = 0;
    for (size_t i = pos; i < json.size(); ++i) {
        if (json[i] == open) ++depth;
        else if (json[i] == close && --depth == 0) return json.substr(pos, i - pos + 1);
    }
    return "";
}

std::string extractJsonString(const std::string& json, const std::string& key) {
    const size_t pos = findJsonKeyValuePos(json, key);
    if (pos == std::string::npos || json[pos] != '"') return "";
    const size_t end = json.find('"', pos + 1);
    return (end == std::string::npos) ? "" : json.substr(pos + 1, end - pos - 1);
}
}  // namespace

bool AudioEngine::importVsBeatMapJson(const std::string& jsonStr) {
    if (jsonStr.empty()) return false;

    // Payload versionado: so aceita samples a 48 kHz (v4+). Payloads legados (sem sampleRate) ja eram 48 kHz.
    const double payloadSr = extractJsonNumber(jsonStr, "sampleRate", 48000.0);
    if (std::abs(payloadSr - 48000.0) > 0.5) return false;
    // Mapa de outra faixa (tamanho diferente do PCM carregado): recusa em vez de desalinhar o clique
    const double payloadFrames = extractJsonNumber(jsonStr, "trackFrames", -1.0);
    const int loadedFrames = mVsTotalFrames.load(std::memory_order_acquire);
    if (payloadFrames > 0.0 && loadedFrames > 0 && std::abs(payloadFrames - static_cast<double>(loadedFrames)) > 1.0) {
        return false;
    }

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
    int feelM = static_cast<int>(extractJsonNumber(jsonStr, "compoundSixEightFeel", static_cast<double>(SIX_EIGHT_SIX_EIGHTHS)));
    vsMap.compoundSixEightFeel = (feelM == SIX_EIGHT_TWO_DOTTED) ? SIX_EIGHT_TWO_DOTTED : SIX_EIGHT_SIX_EIGHTHS;
    // v4 e anteriores guardavam o BPM do 6/8 pontuado em seminimas pontuadas; v5 e sempre em seminimas.
    const int payloadVersion = static_cast<int>(extractJsonNumber(jsonStr, "version", 1.0));
    const bool legacyDottedBpm = payloadVersion < 5 && vsMap.primaryTimeSigDenominator == 8 &&
                                 vsMap.primaryTimeSigNumerator >= 6 && (vsMap.primaryTimeSigNumerator % 3) == 0 &&
                                 vsMap.compoundSixEightFeel == SIX_EIGHT_TWO_DOTTED;
    const float legacyBpmFactor = legacyDottedBpm ? 1.5f : 1.0f;
    vsMap.primaryBpm = clampf(vsMap.primaryBpm * legacyBpmFactor, 45.0f, 240.0f);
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
        vsMap.localBpms[i] = clampf(static_cast<float>(localBpmsD[i]) * legacyBpmFactor, 30.0f, 300.0f);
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

    // Restaura os metadados v4 (candidatos, porcentagens, auto x manual). Payloads v3 ficam com padroes.
    auto extras = std::make_shared<BeatMapExtras>();
    extras->firstAudibleSample = static_cast<int64_t>(std::llround(extractJsonNumber(jsonStr, "firstAudibleSample", -1.0)));
    extras->gridAnchorSample = static_cast<int64_t>(std::llround(std::max(0.0, extractJsonNumber(jsonStr, "gridAnchorSample", beatFrames[0]))));
    extras->downbeatSample = map->firstBeatSample;
    extras->noiseFloorDb = static_cast<float>(extractJsonNumber(jsonStr, "noiseFloorDb", -96.0));
    extras->signalFloorDb = static_cast<float>(extractJsonNumber(jsonStr, "signalFloorDb", -60.0));
    extras->adherencePct = clampf(static_cast<float>(extractJsonNumber(jsonStr, "adherencePct", 0.0)), 0.0f, 100.0f);
    extras->stabilityPct = clampf(static_cast<float>(extractJsonNumber(jsonStr, "stabilityPct", 0.0)), 0.0f, 100.0f);
    extras->confidencePct = clampf(static_cast<float>(extractJsonNumber(jsonStr, "confidencePct", 0.0)), 0.0f, 100.0f);
    extras->firstHalfBpm = static_cast<float>(extractJsonNumber(jsonStr, "firstHalfBpm", 0.0));
    extras->secondHalfBpm = static_cast<float>(extractJsonNumber(jsonStr, "secondHalfBpm", 0.0));
    extras->tempoChangeCount = static_cast<int>(extractJsonNumber(jsonStr, "tempoChangeCount", 0.0));
    extras->meterChangeCount = static_cast<int>(extractJsonNumber(jsonStr, "meterChangeCount", 0.0));
    extras->firstHalfBpm *= legacyBpmFactor;
    extras->secondHalfBpm *= legacyBpmFactor;
    extras->tempoDriftMs = static_cast<float>(extractJsonNumber(jsonStr, "tempoDriftMs", 0.0));
    extras->autoFollowsDrift = extractJsonBool(jsonStr, "autoFollowsDrift", false);
    extras->phaseLockRatio = static_cast<float>(extractJsonNumber(jsonStr, "phaseLockRatio", 0.0));
    extras->pulseSalience = static_cast<float>(extractJsonNumber(jsonStr, "pulseSalience", 0.0));

    const std::string autoObj = sliceJsonValue(jsonStr, "autoDetection", '{', '}');
    if (!autoObj.empty() && extractJsonBool(autoObj, "available", false)) {
        extras->hasAuto = true;
        extras->autoBpm = static_cast<float>(extractJsonNumber(autoObj, "bpm", map->bpm / legacyBpmFactor)) * legacyBpmFactor;
        extras->autoDownbeatSample = static_cast<int64_t>(std::llround(extractJsonNumber(autoObj, "downbeatSample", static_cast<double>(map->firstBeatSample))));
        extras->autoTimeSigNumerator = static_cast<int>(extractJsonNumber(autoObj, "timeSigNumerator", 4.0));
        extras->autoTimeSigDenominator = static_cast<int>(extractJsonNumber(autoObj, "timeSigDenominator", 4.0));
        extras->autoSubdivision = static_cast<int>(extractJsonNumber(autoObj, "subdivision", 1.0));
        extras->autoConfidencePct = static_cast<float>(extractJsonNumber(autoObj, "confidencePct", 0.0));
    }
    const std::string manualObj = sliceJsonValue(jsonStr, "manualEdit", '{', '}');
    extras->manualEdited = vsMap.isUserVerified ||
                           (!manualObj.empty() && extractJsonBool(manualObj, "edited", false));
    if (!manualObj.empty()) {
        extras->manualLastAction = extractJsonString(manualObj, "lastAction");
        extras->manualPhaseShiftMs = extractJsonNumber(manualObj, "phaseShiftMs", 0.0);
        extras->manualTempoFactor = static_cast<float>(extractJsonNumber(manualObj, "tempoFactor", 1.0));
    }

    const std::string candArr = sliceJsonValue(jsonStr, "tempoCandidates", '[', ']');
    for (size_t p = 0; !candArr.empty();) {
        const size_t o = candArr.find('{', p);
        if (o == std::string::npos) break;
        const size_t c = candArr.find('}', o);
        if (c == std::string::npos) break;
        const std::string obj = candArr.substr(o, c - o + 1);
        stagereaper::TempoCandidate tc;
        tc.bpm = static_cast<float>(extractJsonNumber(obj, "bpm", 0.0)) * legacyBpmFactor;
        tc.ratio = static_cast<float>(extractJsonNumber(obj, "ratio", 1.0));
        tc.adherencePct = static_cast<float>(extractJsonNumber(obj, "adherencePct", 0.0));
        tc.stabilityPct = static_cast<float>(extractJsonNumber(obj, "stabilityPct", 0.0));
        tc.confidencePct = static_cast<float>(extractJsonNumber(obj, "confidencePct", 0.0));
        tc.scorePct = static_cast<float>(extractJsonNumber(obj, "scorePct", 0.0));
        tc.firstHalfBpm = static_cast<float>(extractJsonNumber(obj, "firstHalfBpm", 0.0)) * legacyBpmFactor;
        tc.secondHalfBpm = static_cast<float>(extractJsonNumber(obj, "secondHalfBpm", 0.0)) * legacyBpmFactor;
        tc.phaseSample = static_cast<int64_t>(std::llround(extractJsonNumber(obj, "phaseSample", 0.0)));
        tc.selected = extractJsonBool(obj, "selected", false);
        if (tc.bpm >= 30.0f && tc.bpm <= 300.0f) extras->candidates.push_back(tc);
        p = c + 1;
    }

    {
        std::lock_guard<std::mutex> lock(mBeatAnalysisMutex);
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPending = false;
        mBeatAnalysisPcm.reset();
        setBeatMapExtras(map.get(), extras);
        gPublishIntent = PublishIntent::Import;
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

// V7.5 (auditoria C4): entrada do detector levada a 48 kHz; só usado sob o DetTryLock (uma fonte por vez)
static stagereaper::RateTo48k gDetRate48k;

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
        gDetRate48k.reset();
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
        gDetRate48k.reset();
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
        // V7.5 (auditoria C4): o flywheel assume 48 kHz; a entrada real (ex.: interface a 44,1 kHz) é levada a 48 kHz
        float at48k[stagereaper::RateTo48k::kMaxOut];
        const int n48k = gDetRate48k.push(gatedSample, sampleRate, at48k);
        if (n48k > 0) mFlywheel.processLiveMonoFrames(at48k, n48k);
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
        float currentBpm = mBpm.load(std::memory_order_acquire);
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

        if (mAutoSyncBpmEnabled.load(std::memory_order_acquire) && !mFlywheel.isCoasting() && fwConf >= 0.35f) {
            float diff = roundedBpm - currentBpm;
            if (std::abs(diff) >= 0.2f) {
                const float maxStep = (fwConf >= 0.65f) ? 1.5f : 0.6f;
                float stepBpm = clampf(diff, -maxStep, maxStep);
                float nextBpm = std::round((currentBpm + stepBpm) * 10.0f) / 10.0f;
                // CAS contra o valor lido antes: se o usuario travou (-1/+1/TAP) no meio, nao sobrescreve
                float expected = currentBpm;
                if (mAutoSyncBpmEnabled.load(std::memory_order_acquire)) {
                    mBpm.compare_exchange_strong(expected, nextBpm, std::memory_order_acq_rel, std::memory_order_relaxed);
                }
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
        // Ressincronizacao sempre pela regra "em cima do tique": tocar do inicio com intro (Tempo 1 > 0)
        // nao pode soltar um clique no quadro 0 fora da grade (o antigo atalho "-1" fazia isso).
        gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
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
            : ((prevIdx % meterPulseOf(num, den, mSixEightFeelMode.load(std::memory_order_relaxed)).pulsesPerBar) + 1);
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

    const MeterPulse pulse = meterPulseOf(num, den, mSixEightFeelMode.load(std::memory_order_relaxed));
    const double bpm = static_cast<double>(mBpm.load());
    const double effectiveBpm = std::max(15.0, bpm * rate);
    const double samplesPerBeat = (60.0 / effectiveBpm) * pulse.unitQuarters * sr;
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
        mCurrentBeat.store(static_cast<int>(wholeBeats % pulse.pulsesPerBar));
        mClickSubCounter = 0;
        mClickSampleCounter = 0.0;
    } else {
        mCurrentBeat.store(static_cast<int>((wholeBeats % pulse.pulsesPerBar) + 1));
        mClickSubCounter = (curSubTick + 1) % activeSubdiv;
        mClickSampleCounter = (1.0 - fracInTick) * samplesPerTick;
    }
}

void AudioEngine::setMetronomePlaying(bool playing) {
    bool wasPlaying = mMetronomePlaying.exchange(playing);
    // v7.8b-2: ligar ou desligar o Click encerra a contagem inteira. Sem isto, uma contagem cancelada ficava devendo o Play do VS
    // e ligar só o Click depois soltava a música sozinha.
    if (!playing || !wasPlaying) mStartVsAfterCountIn.store(false);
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
    const bool mapTrusted = hasMap && (beatMap->rhythmicConfidenceHigh || beatMap->isUserVerified);
    const int totalFrames = mVsTotalFrames.load(std::memory_order_acquire);

    const int rawNum = std::max(1, mTimeSigNumerator.load());
    const int rawDen = (mTimeSigDenominator.load() == 8) ? 8 : 4;
    const MeterPulse pulse = meterPulseOf(rawNum, rawDen, mSixEightFeelMode.load(std::memory_order_relaxed));
    const int bar1Beats = pulse.pulsesPerBar;
    const int totalBeats = std::max(1, bars) * bar1Beats;

    // Duracao EXATA de uma batida do Count-In em frames 48 kHz do VS, calculada uma unica vez e usada
    // tanto pelo clique (callback) quanto pela posicao de partida do VS: a ultima batida da contagem
    // termina exatamente no Tempo 1. A unidade nao muda no meio da contagem quando o VS comeca a tocar.
    const bool followVs = startVsAfter && totalFrames > 0;
    const double bpmNow = std::max(15.0, static_cast<double>(mBpm.load(std::memory_order_acquire)));
    // Pulso do clique pela semantica unica (BPM em seminimas). Com mapa confiavel a duracao vem do
    // proprio mapa (mesma regra do relogio do mapa) — e o mapa e gerado nesse mesmo pulso.
    double beatFrames48k = (60.0 / bpmNow) * pulse.unitQuarters * 48000.0;
    if (followVs && mapTrusted) {
        const double span = beatMap->beatFrames[1] - beatMap->beatFrames[0];
        if (span > 2000.0) beatFrames48k = span;  // mesma regra do relogio do mapa
    }
    gCountInBeatFrames48k.store(beatFrames48k, std::memory_order_relaxed);
    gCountInFollowsVsRate.store(followVs, std::memory_order_relaxed);

    if (mVsFade.active()) setVsPlaying(false);   // contar por cima de um fade: o VS cala e parte com ganho cheio
    mStartVsAfterCountIn.store(startVsAfter);
    mKeepClickAfterCountIn.store(keepClickAfter);
    mCurrentBeat.store(0);
    mPendingPhaseNudgeSamples.store(0, std::memory_order_relaxed);
    mCountInPrerollActive.store(false);
    mCountInPrerollTargetFrame.store(0.0);
    gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
    gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);

    if (followVs && hasMap) {
        const double beat0Frame48k = std::max(0.0, beatMap->beatFrames[0]);
        const double countInSpan48k = static_cast<double>(totalBeats) * beatFrames48k;
        mCountInPrerollTargetFrame.store(beat0Frame48k, std::memory_order_relaxed);
        mCountInPrerollActive.store(true, std::memory_order_relaxed);

        if (beat0Frame48k >= countInSpan48k) {
            // Ha introducao suficiente: o VS toca junto da contagem e chega ao Tempo 1 no fim dela
            const double startFrame = beat0Frame48k - countInSpan48k;
            gCountInPendingSeek.store(startFrame, std::memory_order_relaxed);
            gCountInPendingVsPlay.store(1, std::memory_order_relaxed);
            mVsPlayheadFrame.store(startFrame, std::memory_order_relaxed);
        } else {
            // Intro curta: o callback dispara o VS no ponto exato (pre-roll) durante a contagem
            gCountInPendingSeek.store(0.0, std::memory_order_relaxed);
            gCountInPendingVsPlay.store(0, std::memory_order_relaxed);
            mVsPlayheadFrame.store(0.0, std::memory_order_relaxed);
        }
        mNextBeatMapIndex.store(0, std::memory_order_relaxed);
    } else {
        gCountInPendingSeek.store(-1.0, std::memory_order_relaxed);
        gCountInPendingVsPlay.store(-1, std::memory_order_relaxed);
    }

    requestGridReanchor();
    // Arma tudo de uma vez: o callback aplica reset do clique + seek + play do VS no inicio do mesmo
    // bloco; um bloco ja em andamento silencia o clique ate la (nunca aplica metade da contagem).
    mCountInBeatsRemaining.store(totalBeats, std::memory_order_release);
    gCountInArmSeq.fetch_add(1, std::memory_order_acq_rel);
    mMetronomePlaying.store(true, std::memory_order_release);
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
    if (enabled != wasEnabled) {
        // Troca de relogio explicita do usuario: a grade manual reancora (continua do mapa se o VS tocar)
        requestGridReanchor();
    }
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
            // Mesmo contrato do publishBeatMap: religar o Auto-Sync traz o compasso do mapa
            // (sem isso o 6/8 do mapa tocava com o pulso de um 4/4 antigo no relogio da grade).
            // A subdivisao do clique NAO muda aqui: semínima (1x) ate a UI pedir outra.
            if (!mUserTimeSigOverride.load(std::memory_order_relaxed)) {
                mTimeSigNumerator.store(beatMap->primaryTimeSigNumerator, std::memory_order_relaxed);
                mTimeSigDenominator.store(beatMap->primaryTimeSigDenominator, std::memory_order_relaxed);
            }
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

void AudioEngine::resetSubdivisionToQuarter() {
    mUserSubdivOverride.store(false, std::memory_order_release);
    mSubdivision.store(kDefaultSubdivision, std::memory_order_relaxed);
    requestClick(kClickSubReset);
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
    }
    // Reset do metrônomo: volta sempre para semínima (1x), com ou sem mapa
    mSubdivision.store(kDefaultSubdivision, std::memory_order_relaxed);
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
    std::shared_ptr<std::vector<int16_t>> pcm;
    if (interleavedData && numFrames > 0 && channels > 0) {
        size_t totalSamples = static_cast<size_t>(numFrames) * static_cast<size_t>(channels);
        pcm = std::make_shared<std::vector<int16_t>>(interleavedData, interleavedData + totalSamples);
    }
    loadVsTrackOwned(std::move(pcm), numFrames, channels);
}

// V7.5 (auditoria C3): o PCM chega já copiado (o JNI copia fora de região crítica e antes de qualquer mutex)
void AudioEngine::loadVsTrackOwned(std::shared_ptr<std::vector<int16_t>> pcm, int numFrames, int channels) {
    const bool valid = pcm && !pcm->empty() && numFrames > 0 && channels > 0 &&
        pcm->size() >= static_cast<size_t>(numFrames) * static_cast<size_t>(channels);
    if (!valid) pcm.reset();

    std::lock_guard<std::mutex> lock(mVsLock);
    mVsPlaying.store(false);
    mVsFade.cancel();
    mVsPlayheadFrame.store(0.0);
    gPendingSeekFrame.store(0.0, std::memory_order_release);
    mCountInPrerollActive.store(false);
    mActiveBeatMap.store(nullptr, std::memory_order_release);
    mNextBeatMapIndex.store(0, std::memory_order_relaxed);
    gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
    gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
    resetBeatDetector();
    // Carregar/importar/trocar VS: o clique volta para semínima (1x) e a escolha manual anterior e descartada
    resetSubdivisionToQuarter();

    if (!valid) {
        mVsBuffer.reset();
        mVsTotalFrames.store(0, std::memory_order_release);
        mVsChannels = 2;
        publishVsView(nullptr, 2, 0);
        requestGridReanchor();
        std::lock_guard<std::mutex> analysisLock(mBeatAnalysisMutex);
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPending = false;
        mBeatAnalysisPcm.reset();
        return;
    }
    mVsChannels = channels;
    mVsBuffer = pcm;
    // Publica dados + canais + frames juntos (o callback nunca ve um tamanho de outra faixa)
    publishVsView(pcm, channels, numFrames);
    mVsTotalFrames.store(numFrames, std::memory_order_release);
    requestGridReanchor();
    {
        std::lock_guard<std::mutex> analysisLock(mBeatAnalysisMutex);
        ++mBeatAnalysisGeneration;
        mBeatAnalysisPcm = pcm;
        mBeatAnalysisChannels = channels;
        // v7.5.1: carregar um VS NUNCA herda o modo variavel do mapa anterior (de outra faixa ou da deteccao que
        // escolheu sozinha seguir a deriva). Antes, toda recarga rodava a analise forcada: 142,85 BPM + "3 mudancas"
        // no Nothing Ever Dies (real 146,0). Modo forcado so por pedido explicito (reanalyzeCurrentVs(true)).
        mBeatAnalysisForceVariable = false;
        mBeatAnalysisPending = true;
    }
    mBeatAnalysisCv.notify_one();
}

void AudioEngine::unloadVsTrack() {
    std::lock_guard<std::mutex> lock(mVsLock);
    mVsPlaying.store(false);
    mVsFade.cancel();
    mVsPlayheadFrame.store(0.0);
    gPendingSeekFrame.store(0.0, std::memory_order_release);
    mCountInPrerollActive.store(false);
    mVsTotalFrames.store(0, std::memory_order_release);
    publishVsView(nullptr, 2, 0);
    mVsBuffer.reset();
    mActiveBeatMap.store(nullptr, std::memory_order_release);
    requestGridReanchor();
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
    if (playing) mVsFade.cancel();   // antes: o callback não pode mais encerrar o VS que vai (ou continua) tocando
    bool wasPlaying = mVsPlaying.exchange(playing);
    if (!playing) mVsFade.cancel();  // depois: corta na hora, sem o ganho voltar a subir
    if (playing && !wasPlaying) {
        requestGridReanchor();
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

            if (mAutoSyncSource.load(std::memory_order_relaxed) != SYNC_SRC_INPUT &&
                storeAutoBpmIfStillAuto(mBpm, mAutoSyncBpmEnabled, map->bpm)) {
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

void AudioEngine::pauseVsWithFade() {
    // Contagem em curso ou saída fechada (ninguém rodaria o fade): para na hora, como sempre
    if (!mVsPlaying.load() || mCountInBeatsRemaining.load() > 0 || !isOutputStreamActive()) {
        setVsPlaying(false);
        return;
    }
    mVsFade.request();
}

bool AudioEngine::resumeVsFromFade() {
    return mVsFade.cancel() && mVsPlaying.load();
}

void AudioEngine::seekVs(float positionSec) {
    // Durante o fade o VS já conta como pausado: a barra e o |◄ só posicionam, sem tocar o trecho novo
    if (mVsFade.active()) setVsPlaying(false);
    double targetFrame = std::max(0.0, static_cast<double>(positionSec) * 48000.0);
    gPendingSeekFrame.store(targetFrame, std::memory_order_release);
    // Reinicio de transporte: a grade manual volta a ser "BPM travado ancorado no Tempo 1"
    requestGridReanchor();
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

bool AudioEngine::setStudioSilentTransport(float durationSec) {
    std::lock_guard<std::mutex> lock(mVsLock);
    const VsPcmView* current = gVsView.load(std::memory_order_acquire);
    if (durationSec > 0.0f) {
        if (current && current->data) return false;   // há VS real: o Estúdio usa ele
        const int frames = static_cast<int>(std::min(3600.0f, durationSec) * 48000.0f);
        if (current && !current->data && current->frames == frames) return true;
        publishSilentVsView(frames);
        mVsTotalFrames.store(frames, std::memory_order_release);
        requestGridReanchor();
        return true;
    }
    if (current && !current->data) {
        mVsPlaying.store(false);
        mVsFade.cancel();
        mVsPlayheadFrame.store(0.0);
        gPendingSeekFrame.store(0.0, std::memory_order_release);
        mVsTotalFrames.store(0, std::memory_order_release);
        publishVsView(nullptr, 2, 0);
        requestGridReanchor();
    }
    return true;
}

bool AudioEngine::isStudioSilentTransport() const {
    const VsPcmView* current = gVsView.load(std::memory_order_acquire);
    return current && !current->data;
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
    gRefToneRequest.store(std::max(1, static_cast<int>(sr * clampf(durationSec, 0.1f, 5.0f))),
                          std::memory_order_release);
}

void AudioEngine::playStartupRockRiff() {
    float sr = static_cast<float>(std::max(8000, mOutputSampleRate.load()));
    gRiffRequest.store(std::max(1, static_cast<int>(sr * 1.15f)), std::memory_order_release);
}

void AudioEngine::startRecording(bool includeInput, bool includeVs, bool includeClick, bool stereo) {
    mIsRecording.store(false);
    // Descarta sobras sem voltar os indices para 0: um bloco em voo do callback (ou o dreno do Kotlin)
    // nunca escreve/le a mesma posicao do anel que o novo inicio (corrida apontada pelo TSan).
    mRecReadIdx.store(mRecWriteIdx.load(std::memory_order_acquire), std::memory_order_release);
    mRecIncludeInput.store(includeInput);
    mRecIncludeVs.store(includeVs);
    mRecIncludeClick.store(includeClick);
    mRecStereo.store(stereo);
    // Opcoes congeladas no REC: quem conduz a gravacao (entrada ou saida) nao muda no meio do arquivo.
    // Sem entrada ativa agora, a gravacao segue o relogio da saida (VS/Click exatos) do inicio ao fim.
    mRecDriverInput.store(includeInput && isInputStreamActive(), std::memory_order_relaxed);
    mRecStartFrame.store(-1, std::memory_order_relaxed);
    mRecDroppedSamples.store(0, std::memory_order_relaxed);
    // V7.5: o barramento VS/Click só vale a partir do 1º bloco de saída deste take (ver RecBusWindow.h)
    mOutBusValidStart.store(-1, std::memory_order_release);
    mIsRecording.store(true, std::memory_order_release);
}

void AudioEngine::stopRecording() {
    mIsRecording.store(false);
}

int64_t AudioEngine::getRecordingStartTimeNanos() const {
    const int64_t startFrame = mRecStartFrame.load(std::memory_order_acquire);
    if (startFrame < 0) return -1;
    const bool driverInput = mRecDriverInput.load(std::memory_order_relaxed);
    std::lock_guard<std::mutex> lock(mClockMutex);
    const StreamClockSnapshot& c = mClockSnap;
    if (driverInput) {
        if (!c.inOk || c.inSr <= 0) return -1;
        // Instante em que o quadro de entrada chegou no conversor (ADC)
        return c.inNs + static_cast<int64_t>(std::llround(
            static_cast<double>(startFrame - c.inPos) * 1e9 / static_cast<double>(c.inSr)));
    }
    if (!c.outOk || c.outSr <= 0) return -1;
    // Instante em que o quadro de saida soou no conversor (DAC): o que o musico ouviu
    return c.outNs + static_cast<int64_t>(std::llround(
        static_cast<double>(startFrame - c.outPos) * 1e9 / static_cast<double>(c.outSr)));
}

int64_t AudioEngine::getRecordingFrameTimeNanos(int64_t offset) const {
    const int64_t startFrame = mRecStartFrame.load(std::memory_order_acquire);
    if (startFrame < 0 || offset < 0) return -1;
    const bool driverInput = mRecDriverInput.load(std::memory_order_relaxed);
    std::lock_guard<std::mutex> lock(mClockMutex);
    const StreamClockSnapshot& c = mClockSnap;
    if (driverInput) {
        if (!c.inOk) return -1;
        return stagereaper::frameTimeNs(startFrame + offset, c.inPos, c.inNs, c.inSr);
    }
    if (!c.outOk) return -1;
    return stagereaper::frameTimeNs(startFrame + offset, c.outPos, c.outNs, c.outSr);
}

void AudioEngine::setRecordingLatencyTrimMs(float trimMs) {
    mRecLatencyTrimMs.store(clampf(trimMs, -250.0f, 250.0f), std::memory_order_relaxed);
}

void AudioEngine::setRecordingMode(int mode) {
    // Travado durante a gravação (o arquivo não muda de cadeia no meio)
    if (mIsRecording.load()) return;
    mRecMode.store(mode == stagereaper::REC_MODE_MIXED ? stagereaper::REC_MODE_MIXED : stagereaper::REC_MODE_PURE,
                   std::memory_order_relaxed);
}

void AudioEngine::setRecordingReverb(float mix, float roomSize) {
    mRecReverbMix.store(clampf(mix, 0.0f, 1.0f), std::memory_order_relaxed);
    mRecRoomSize.store(clampf(roomSize, 0.0f, 1.0f), std::memory_order_relaxed);
}

void AudioEngine::serviceStreamClocks() {
    StreamClockSnapshot snap;
    float outLatMs = -1.0f;
    float inLatMs = -1.0f;
    {
        // Fora do callback. try_lock: abrir/fechar stream (troca de dispositivo) nunca espera por aqui.
        std::unique_lock<std::mutex> streamLock(mStreamLock, std::try_to_lock);
        if (!streamLock.owns_lock()) return;
        if (mOutputStream && mOutputStream->getState() == oboe::StreamState::Started) {
            auto ts = mOutputStream->getTimestamp(CLOCK_MONOTONIC);
            if (ts) {
                snap.outOk = true;
                snap.outPos = ts.value().position;
                snap.outNs = ts.value().timestamp;
            }
            snap.outSr = mOutputStream->getSampleRate();
            auto lat = mOutputStream->calculateLatencyMillis();
            if (lat) outLatMs = static_cast<float>(lat.value());
        }
        if (mInputStream && mInputStream->getState() == oboe::StreamState::Started) {
            auto ts = mInputStream->getTimestamp(CLOCK_MONOTONIC);
            if (ts) {
                snap.inOk = true;
                snap.inPos = ts.value().position;
                snap.inNs = ts.value().timestamp;
            }
            snap.inSr = mInputStream->getSampleRate();
            auto lat = mInputStream->calculateLatencyMillis();
            if (lat) inLatMs = static_cast<float>(lat.value());
        }
    }
    {
        std::lock_guard<std::mutex> lock(mClockMutex);
        mClockSnap = snap;
    }
    if (outLatMs >= 0.0f) mOutLatencyMs.store(outLatMs, std::memory_order_relaxed);
    if (inLatMs >= 0.0f) mInLatencyMs.store(inLatMs, std::memory_order_relaxed);

    if (snap.outOk && snap.inOk && snap.outSr > 0 && snap.inSr > 0) {
        // quadroSaida(I) = outPos + ((inNs - outNs) * 1e-9 + (I - inPos) / srIn) * srOut
        const double b = static_cast<double>(snap.outSr) / static_cast<double>(snap.inSr);
        const double aRaw = static_cast<double>(snap.outPos) +
                            static_cast<double>(snap.inNs - snap.outNs) * 1e-9 * static_cast<double>(snap.outSr) -
                            static_cast<double>(snap.inPos) * b;
        const double aPrev = mInToOutA.load(std::memory_order_relaxed);
        const bool wasValid = mInToOutValid.load(std::memory_order_relaxed);
        const double jumpLimit = 0.05 * static_cast<double>(snap.outSr);  // 50 ms: rota/dispositivo novo
        const double aNext = (!wasValid || std::abs(aRaw - aPrev) > jumpLimit || std::abs(b - mInToOutB.load()) > 1e-9)
            ? aRaw
            : (0.90 * aPrev + 0.10 * aRaw);  // timestamps com jitter: media de ~1 s
        mInToOutB.store(b, std::memory_order_relaxed);
        mInToOutA.store(aNext, std::memory_order_relaxed);
        mInToOutValid.store(true, std::memory_order_release);
        // Ida-e-volta = quanto tempo antes (no relogio de saida) soou o quadro que o musico ouviu ao tocar
        const double nowOutFrames = static_cast<double>(mOutFrameCounter.load(std::memory_order_relaxed));
        const double nowInFrames = static_cast<double>(mInFrameCounter.load(std::memory_order_relaxed));
        const double rtFrames = nowOutFrames - (aNext + b * nowInFrames);
        mRoundTripMs.store(static_cast<float>(rtFrames * 1000.0 / static_cast<double>(snap.outSr)),
                           std::memory_order_relaxed);
    } else {
        mInToOutValid.store(false, std::memory_order_relaxed);
        if (outLatMs >= 0.0f && inLatMs >= 0.0f) mRoundTripMs.store(outLatMs + inLatMs, std::memory_order_relaxed);
    }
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
    if (toWrite < count) mRecDroppedSamples.fetch_add(count - toWrite, std::memory_order_relaxed);
    for (int i = 0; i < toWrite; ++i) {
        mRecordRing[(writeIdx + i) % kRecordRingSize] = samples[i];
    }
    mRecWriteIdx.store(writeIdx + toWrite, std::memory_order_release);
}

void AudioEngine::writeOutBusFrame(int64_t outFrameIndex, float left, float right) {
    if (outFrameIndex < 0) return;
    const size_t slot = (static_cast<size_t>(outFrameIndex) % kOutBusRingFrames) * 2;
    mOutBusRing[slot] = left;
    mOutBusRing[slot + 1] = right;
}

bool AudioEngine::readOutBusFrame(double outFramePos, float& outLeft, float& outRight) const {
    outLeft = 0.0f;
    outRight = 0.0f;
    const int64_t end = mOutBusWrittenEnd.load(std::memory_order_acquire);
    // Margem de 8192 quadros contra a regiao que o callback de saida pode estar sobrescrevendo agora; quadros de
    // antes deste take (sobras do VS do take anterior no anel) nunca entram no WAV.
    if (!stagereaper::recBusReadable(outFramePos, mOutBusValidStart.load(std::memory_order_acquire), end,
                                     kOutBusRingFrames, 8192)) {
        return false;
    }
    const int64_t i0 = static_cast<int64_t>(std::floor(outFramePos));
    const float frac = static_cast<float>(outFramePos - static_cast<double>(i0));
    const size_t s0 = (static_cast<size_t>(i0) % kOutBusRingFrames) * 2;
    const size_t s1 = (static_cast<size_t>(i0 + 1) % kOutBusRingFrames) * 2;
    outLeft = mOutBusRing[s0] + (mOutBusRing[s1] - mOutBusRing[s0]) * frac;
    outRight = mOutBusRing[s0 + 1] + (mOutBusRing[s1 + 1] - mOutBusRing[s0 + 1]) * frac;
    return true;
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
        // V7.7.4: só mede (2 leituras de relógio monotônico + atômicos relaxed); nada de log/lock/alocação aqui
        const auto cbStart = std::chrono::steady_clock::now();
        renderOutputFrames(static_cast<float*>(audioData), numFrames);
        const int64_t us = std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now() - cbStart).count();
        mCbSumUs.fetch_add(us, std::memory_order_relaxed);
        mCbCount.fetch_add(1, std::memory_order_relaxed);
        int64_t prevMax = mCbMaxUs.load(std::memory_order_relaxed);
        while (us > prevMax && !mCbMaxUs.compare_exchange_weak(prevMax, us, std::memory_order_relaxed)) {}
    } else {
        processInputFrames(
            static_cast<const int16_t*>(audioData),
            numFrames,
            std::max(1, static_cast<int>(audioStream->getChannelCount())));
    }
    return oboe::DataCallbackResult::Continue;
}

bool AudioEngine::getOutputStreamStats(int32_t* out, int n) {
    if (!out || n < 10) return false;
    for (int i = 0; i < n; ++i) out[i] = -1;
    std::unique_lock<std::mutex> streamLock(mStreamLock, std::try_to_lock);
    if (!streamLock.owns_lock() || !mOutputStream) { out[9] = 0; return false; }
    auto xr = mOutputStream->getXRunCount();
    out[0] = xr ? xr.value() : -1;
    out[1] = mOutputStream->getFramesPerBurst();
    out[2] = mOutputStream->getBufferSizeInFrames();
    out[3] = mOutputStream->getBufferCapacityInFrames();
    out[4] = static_cast<int32_t>(mOutputStream->getSharingMode());
    out[5] = static_cast<int32_t>(mOutputStream->getPerformanceMode());
    out[6] = mOutputStream->getSampleRate();
    out[7] = static_cast<int32_t>(mOutputStream->getAudioApi());
    out[8] = mOutputStream->getDeviceId();
    out[9] = 1;
    return true;
}

void AudioEngine::takeCallbackTiming(float* out3) {
    if (!out3) return;
    const int64_t count = mCbCount.exchange(0, std::memory_order_relaxed);
    const int64_t sum = mCbSumUs.exchange(0, std::memory_order_relaxed);
    const int64_t mx = mCbMaxUs.exchange(0, std::memory_order_relaxed);
    out3[0] = count > 0 ? static_cast<float>(sum) / static_cast<float>(count) : 0.0f;
    out3[1] = static_cast<float>(mx);
    out3[2] = static_cast<float>(count);
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) {
    (void)audioStream;
    if (error == oboe::Result::ErrorDisconnected) {
        restartOnDeviceChange();
    }
}

void AudioEngine::renderOutputFrames(float* outStereo, int32_t numFrames) {
    std::memset(outStereo, 0, sizeof(float) * static_cast<size_t>(numFrames) * 2);

    // PCM do VS: um unico ponteiro imutavel (dados, canais e frames sempre da mesma faixa). Sem mutex.
    const VsPcmView* vsView = gVsView.load(std::memory_order_acquire);

    {
        // Count-In armado: reset do clique + seek + play do VS entram juntos neste bloco
        const uint32_t armSeq = gCountInArmSeq.load(std::memory_order_acquire);
        if (armSeq != gCountInArmSeen) {
            gCountInArmSeen = armSeq;
            mClickSubCounter = 0;
            mClickSampleCounter = 0.0;
            mClickBeepRemaining = 0;
            mTurnEchoIn = 0;
            const double armSeek = gCountInPendingSeek.exchange(-1.0, std::memory_order_acq_rel);
            if (armSeek >= 0.0) {
                mVsPlayheadFrame.store(armSeek, std::memory_order_relaxed);
                mVsRunFrames = 0.0;
                gPendingSeekFrame.store(-1.0, std::memory_order_relaxed);
            }
            // Contagem e pré-roll nunca herdam o ganho de um fade
            if (mVsFade.engaged()) mVsJumped = true;
            mVsFade.restore();
            const int armVs = gCountInPendingVsPlay.exchange(-1, std::memory_order_acq_rel);
            if (armVs == 1) mVsPlaying.store(true, std::memory_order_relaxed);
            else if (armVs == 0) mVsPlaying.store(false, std::memory_order_relaxed);
            gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
            gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
        }

        const double pendingSeek = gPendingSeekFrame.exchange(-1.0, std::memory_order_acq_rel);
        if (pendingSeek >= 0.0) {
            mVsPlayheadFrame.store(pendingSeek, std::memory_order_relaxed);
            if (mVsFade.engaged()) mVsJumped = true;
            mVsRunFrames = 0.0;
        }
        const uint32_t clickReq = gClickRequests.exchange(0, std::memory_order_acq_rel);
        if (clickReq & kClickFullReset) {
            mClickSubCounter = 0;
            mClickSampleCounter = 0.0;
            mClickBeepRemaining = 0;
            mTurnEchoIn = 0;
        } else if (clickReq & kClickSubReset) {
            mClickSubCounter = 0;
        }
        if (clickReq & kClickAlign) {
            alignClickToVsPosition(mVsPlayheadFrame.load(std::memory_order_relaxed));
        }

        const uint32_t reanchor = gGridReanchorSeq.load(std::memory_order_acquire);
        if (reanchor != gGridReanchorSeen) {
            gGridReanchorSeen = reanchor;
            gGridClock.valid = false;
        }
    }
    const uint32_t blockArmSeq = gCountInArmSeen;

    // Tom de referencia / vinheta pedidos pela UI: aplicados aqui, no inicio do bloco (sem corrida)
    if (const int toneReq = gRefToneRequest.exchange(0, std::memory_order_acq_rel); toneReq > 0) {
        mRefTonePhase = 0.0f;
        mRefToneSamplesRemaining.store(toneReq, std::memory_order_relaxed);
    }
    if (const int riffReq = gRiffRequest.exchange(0, std::memory_order_acq_rel); riffReq > 0) {
        mRiffPhase1 = 0.0f;
        mRiffPhase2 = 0.0f;
        mRiffPhase3 = 0.0f;
        mRiffKickPhase = 0.0f;
        mStartupRiffTotalSamples = riffReq;
        mStartupRiffSamplesRemaining.store(riffReq, std::memory_order_relaxed);
    }

    const float sr = static_cast<float>(std::max(8000, mOutputSampleRate.load()));
    const bool outEnabled = mOutputEnabled.load();
    const float masterVol = outEnabled ? mMasterVolume.load() : 0.0f;

    const int userNum = std::max(1, mTimeSigNumerator.load(std::memory_order_relaxed));
    const int userDen = (mTimeSigDenominator.load(std::memory_order_relaxed) == 8) ? 8 : 4;
    const int userSubdiv = std::max(1, std::min(4, mSubdivision.load(std::memory_order_relaxed)));
    const bool userMeterOverride = mUserTimeSigOverride.load(std::memory_order_relaxed);
    const bool userSubOverride = mUserSubdivOverride.load(std::memory_order_relaxed);
    const MeterPulse userPulse = meterPulseOf(userNum, userDen, mSixEightFeelMode.load(std::memory_order_relaxed));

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
    // v7.0 Estúdio: synth, chave SYNTH|VS|MISTO e stretch (nulo/neutro fora do Estúdio = v6.1 intacta)
    studio::StudioRuntime* studioRt = studio::StudioRuntime::instanceIfReady();
    if (studioRt) studioRt->beginBlock(sr);
    const bool studioStretch = studioRt && studioRt->wantsStretch(vsRate);
    const bool studioSynth = studioRt && studioRt->synthActive();
    const float studioVsGain = studioRt ? studioRt->vsGain() : 1.0f;
    const double loopStartFrame = static_cast<double>(mVsLoopStartSec.load()) * 48000.0;
    // Quantos frames 48 kHz do VS avancam por sample de saida (ja inclui a taxa de reproducao)
    const double vsStep = (48000.0 / static_cast<double>(sr)) * static_cast<double>(vsRate);
    const int totalFrames = vsView ? vsView->frames : 0;
    const double loopEndFrame = stagereaper::vsend::loopEnd(static_cast<double>(mVsLoopEndSec.load()) * 48000.0, totalFrames);
    // v7.2.1 Estúdio: mixer de stems. Fora do Estúdio, sem stems ou com tudo a 100% = VS original (mesmo caminho de antes)
    studio::StemBus* stemBus = studioRt ? &studioRt->stems() : nullptr;
    if (stemBus) stemBus->beginBlock(sr, (vsView && vsView->data) ? totalFrames : -1);
    const bool stemMix = stemBus && stemBus->active() && !stemBus->bitExact();

    const bool recording = mIsRecording.load(std::memory_order_relaxed);
    const bool recVs = mRecIncludeVs.load(std::memory_order_relaxed);
    const bool recClick = mRecIncludeClick.load(std::memory_order_relaxed);
    const bool recStereo = mRecStereo.load(std::memory_order_relaxed);
    const bool inputStreamActive = mInputEnabled.load(std::memory_order_relaxed) && isInputStreamActive();
    const bool monitorOn = mInputMonitorEnabled.load(std::memory_order_relaxed) && inputStreamActive;
    const float monitorVol = mInputMonitorVolume.load(std::memory_order_relaxed);

    double playhead = mVsPlayheadFrame.load(std::memory_order_relaxed);

    int64_t livePhaseNudge = mPendingPhaseNudgeSamples.exchange(0, std::memory_order_relaxed);

    int16_t directRecBuf[512];
    int directRecCount = 0;
    const int64_t outBlockBase = mOutFrameCounter.load(std::memory_order_relaxed);
    const bool recDriverInput = mRecDriverInput.load(std::memory_order_relaxed);

    // Dispara um tique do clique (batida principal com acento do Tempo 1, ou subdivisao)
    auto startClick = [&](bool mainBeat, int beatInBar, bool turnDownbeat) {
        mClickGain = -1.0f;
        if (mainBeat) {
            mCurrentBeat.store(beatInBar, std::memory_order_relaxed);
            const bool accented = (beatInBar == 1) && accentFirst;
            mClickFreq = accented ? 1500.0f : 1000.0f;
            mClickBeepTotal = static_cast<int>(sr * (accented ? 0.042f : 0.032f));
            if (turnDownbeat) {  // v7.6: Tempo 1 da entrada/saída do trecho composto — acento duplo (Virada Composta ON)
                mClickFreq = stagereaper::compoundturn::kTurnFreqHz;
                mClickBeepTotal = static_cast<int>(sr * stagereaper::compoundturn::kTurnLenSec);
                mClickGain = stagereaper::compoundturn::tickGain(true, true, false);
                mTurnEchoIn = std::max(1, static_cast<int>(sr * stagereaper::compoundturn::kTurnEchoDelaySec));
                mTurnEchoSoft = false;
            }
        } else {
            mClickFreq = 780.0f;
            mClickBeepTotal = static_cast<int>(sr * 0.020f);
        }
        mClickBeepRemaining = mClickBeepTotal;
        mClickPhase = 0.0f;
    };

    // Decide se um tique deve soar no relogio ancorado no VS. Em ressincronizacao (seek, loop, troca de
    // mapa, fim do Count-In) so dispara se a posicao estiver EM CIMA do tique (<= 1.5 sample de saida),
    // para nunca soltar um clique fora da grade.
    auto vsTickShouldFire = [&](int tick, double tickPos, double tickFrames48k) -> bool {
        const int prev = gLastMapMasterTick.load(std::memory_order_relaxed);
        const double lastPh = gLastMapPlayhead.load(std::memory_order_relaxed);
        const bool jumped = (lastPh >= 0.0) &&
                            (playhead < lastPh - 0.5 || playhead > lastPh + 4.0 * vsStep + 1.0);
        gLastMapMasterTick.store(tick, std::memory_order_relaxed);
        gLastMapPlayhead.store(playhead, std::memory_order_relaxed);
        if (prev == kUninitMasterTick || jumped) {
            const double intoTick = (tickPos - static_cast<double>(tick)) * tickFrames48k;
            return intoTick <= 1.5 * vsStep;
        }
        return tick != prev;
    };

    for (int32_t i = 0; i < numFrames; ++i) {
        float mixL = 0.0f;
        float mixR = 0.0f;

        float isolatedVsL = 0.0f;
        float isolatedVsR = 0.0f;
        float isolatedClickL = 0.0f;
        float isolatedClickR = 0.0f;

        // Um Count-In armado no meio deste bloco so vale a partir do proximo: silencia ate la
        const bool armStable = gCountInArmSeq.load(std::memory_order_relaxed) == blockArmSeq;

        if (mMetronomePlaying.load(std::memory_order_relaxed) && armStable) {
            const bool vsNow = mVsPlaying.load(std::memory_order_relaxed) && totalFrames > 0;
            const int countInRem = mCountInBeatsRemaining.load(std::memory_order_relaxed);
            const BeatMap* beatMap = mActiveBeatMap.load(std::memory_order_acquire);
            const bool mapExists = beatMap && beatMap->beatFrames.size() >= 2;
            // Etapa 4 — o relogio do MAPA vale com Auto-Sync ligado OU quando o BPM travado e o proprio BPM
            // do mapa (Auto-Sync desligado por padrao, revisao do mapa, 1o toque do TAP): assim o mapa
            // variavel de banda ao vivo continua seguindo o VS batida a batida. So um BPM manual DIFERENTE
            // (-1 / +1 / TAP com outro valor) troca para a grade reta da trava manual.
            const bool mapTrusted = mapExists && (beatMap->rhythmicConfidenceHigh || beatMap->isUserVerified);
            const bool autoSyncOnVs = mAutoSyncBpmEnabled.load(std::memory_order_relaxed) &&
                                      mAutoSyncSource.load(std::memory_order_relaxed) != SYNC_SRC_INPUT;
            // v7.6.2: até 0,5 BPM do mapa (170 × 169,994) continua no relógio do mapa; ±1 / TAP mudam de relógio
            const bool lockedAtMapTempo = mapExists &&
                stagereaper::mapclock::lockedAtMapTempo(mBpm.load(std::memory_order_relaxed), beatMap->bpm);
            const bool autoMapActive = mapTrusted && (autoSyncOnVs || lockedAtMapTempo);
            const bool countInFinishing = (countInRem <= 0) && mStartVsAfterCountIn.load(std::memory_order_relaxed);

            if (countInRem > 0 || countInFinishing) {
                // ============ RELOGIO 1: COUNT-IN (duracao fixada no startCountIn) ============
                gLastClockKind = kClockCountIn;
                const double ciBeat48k = gCountInBeatFrames48k.load(std::memory_order_relaxed);
                const bool ciFollowRate = gCountInFollowsVsRate.load(std::memory_order_relaxed);
                const double rateDiv = ciFollowRate ? static_cast<double>(vsRate) : 1.0;
                const double samplesPerBeatCI = (ciBeat48k > 1.0)
                    ? (ciBeat48k / 48000.0) * static_cast<double>(sr) / rateDiv
                    : (60.0 / std::max(15.0, static_cast<double>(mBpm.load(std::memory_order_relaxed)))) *
                      userPulse.unitQuarters * static_cast<double>(sr);

                // Pre-roll: liga o VS no sample exato para ele cruzar o Tempo 1 junto com o fim da contagem
                if (mCountInPrerollActive.load(std::memory_order_relaxed) && !vsNow &&
                    mStartVsAfterCountIn.load(std::memory_order_relaxed) && totalFrames > 0) {
                    const double targetFrame0 = mCountInPrerollTargetFrame.load(std::memory_order_relaxed);
                    const double remOutSamples = (static_cast<double>(std::max(0, countInRem)) * samplesPerBeatCI) +
                                                 std::max(0.0, mClickSampleCounter);
                    const double remVsFrames48k = remOutSamples * vsStep;
                    if (remVsFrames48k <= targetFrame0) {
                        playhead = std::max(0.0, targetFrame0 - remVsFrames48k);
                        mVsRunFrames = 0.0;
                        mVsPlayheadFrame.store(playhead, std::memory_order_relaxed);
                        mVsPlaying.store(true, std::memory_order_relaxed);
                    }
                }

                if (mClickSampleCounter <= 0.0) {
                    if (countInRem > 0) {
                        const int countInBarBeats = userPulse.pulsesPerBar;
                        const int nextBeat = (mCurrentBeat.load(std::memory_order_relaxed) % countInBarBeats) + 1;
                        mCountInBeatsRemaining.store(countInRem - 1, std::memory_order_relaxed);
                        startClick(true, nextBeat, false);
                        mClickSubCounter = 0;
                        mClickSampleCounter += samplesPerBeatCI;
                    } else {
                        // Fim exato da contagem: o VS esta no Tempo 1. O relogio do VS dispara o "1" no
                        // proximo sample (ressincronizacao em cima do tique) - sem clique duplicado.
                        mStartVsAfterCountIn.store(false, std::memory_order_relaxed);
                        const bool prerollWasActive = mCountInPrerollActive.exchange(false, std::memory_order_relaxed);
                        if (prerollWasActive && mapExists) {
                            playhead = beatMap->beatFrames[0];
                            mVsPlayheadFrame.store(playhead, std::memory_order_relaxed);
                            mNextBeatMapIndex.store(0, std::memory_order_relaxed);
                        }
                        mVsPlaying.store(true, std::memory_order_relaxed);
                        gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
                        gLastMapPlayhead.store(-1.0, std::memory_order_relaxed);
                        mClickSubCounter = 0;
                        mClickSampleCounter = 0.0;
                        if (!mKeepClickAfterCountIn.load(std::memory_order_relaxed)) {
                            mMetronomePlaying.store(false);
                            mCurrentBeat.store(0);
                            mClickBeepRemaining = 0;
                            mTurnEchoIn = 0;
                        }
                    }
                }
                mClickSampleCounter -= 1.0;
            } else if (vsNow && autoMapActive) {
                // ============ RELOGIO 2: MAPA (Auto-Sync ligado ou BPM travado no BPM do mapa) ============
                gLastClockKind = kClockMap;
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

                // Semínima padrão: a subdivisao do clique e a da UI (1x por padrao). O mapa so impoe a
                // tercina do pulso pontuado do 6/8 composto (2 pulsos por compasso), que e o proprio compasso.
                const bool mapCompoundPulse = !userSubOverride &&
                    beatMap->rhythmicConfidenceHigh &&
                    curMapBeatIdx < static_cast<int>(beatMap->localSubdivisions.size()) &&
                    curMapBeatIdx < static_cast<int>(beatMap->timeSigDenominators.size()) &&
                    beatMap->localSubdivisions[static_cast<size_t>(curMapBeatIdx)] == 3 &&
                    beatMap->timeSigDenominators[static_cast<size_t>(curMapBeatIdx)] == 8;
                // v7.5.2 Virada Composta: trecho 12/8/6/8 numa faixa simples segue a chave (Sub ligado → tercina; OFF → 4/4)
                const bool hasMeterArrays = beatMap->rhythmicConfidenceHigh &&
                    curMapBeatIdx < static_cast<int>(beatMap->localSubdivisions.size()) &&
                    curMapBeatIdx < static_cast<int>(beatMap->timeSigDenominators.size());
                auto sectionAt = [&](int idx) -> bool {
                    return hasMeterArrays && idx >= 0 && idx <= curMapBeatIdx &&
                        stagereaper::compoundturn::isSection(beatMap->timeSigDenominators[static_cast<size_t>(idx)],
                                                             beatMap->localSubdivisions[static_cast<size_t>(idx)],
                                                             beatMap->primaryTimeSigDenominator);
                };
                // V7.5 (auditoria): troca de natureza (composto em faixa simples ou simples em faixa composta) só para
                // o acento da virada e o aviso prévio; a subdivisão segue em sectionAt
                auto changeAt = [&](int idx) -> bool {
                    return hasMeterArrays && idx >= 0 && idx <= curMapBeatIdx &&
                        stagereaper::compoundturn::isMeterChange(beatMap->timeSigDenominators[static_cast<size_t>(idx)],
                                                                 beatMap->localSubdivisions[static_cast<size_t>(idx)],
                                                                 beatMap->primaryTimeSigDenominator);
                };
                // v7.6.1: trecho composto do PRÓXIMO compasso (aviso prévio 1 compasso antes da entrada)
                auto nextBarSection = [&]() -> bool {
                    if (!hasMeterArrays) return false;
                    const int n = std::min({static_cast<int>(beatMap->beatInBars.size()),
                                            static_cast<int>(beatMap->timeSigDenominators.size()),
                                            static_cast<int>(beatMap->localSubdivisions.size())});
                    for (int j = curMapBeatIdx + 1; j < n && j <= curMapBeatIdx + 16; ++j) {
                        if (beatMap->beatInBars[static_cast<size_t>(j)] != 1) continue;
                        return stagereaper::compoundturn::isMeterChange(beatMap->timeSigDenominators[static_cast<size_t>(j)],
                                                                        beatMap->localSubdivisions[static_cast<size_t>(j)],
                                                                        beatMap->primaryTimeSigDenominator);
                    }
                    return false;
                };
                const bool turnOn = mCompoundTurnEnabled.load(std::memory_order_relaxed);
                // v7.6: Compasso 4/4 escolhido no botão (= fórmula principal do mapa) não desliga a virada
                const bool meterForced = stagereaper::compoundturn::meterForced(userMeterOverride, userNum, userDen,
                    beatMap->primaryTimeSigNumerator, beatMap->primaryTimeSigDenominator);
                const int sectionState = stagereaper::compoundturn::sectionState(sectionAt(curMapBeatIdx), turnOn, meterForced);
                mCompoundSectionState.store(sectionState, std::memory_order_relaxed);
                const int activeMapSubdiv = stagereaper::compoundturn::activeSubdiv(sectionState, mapCompoundPulse, userSubdiv);

                const double tickPos = continuousBeatPos * static_cast<double>(activeMapSubdiv);
                const int masterTick = static_cast<int>(std::floor(tickPos + 1e-6));
                const double tickFrames48k = activeSpan48k / static_cast<double>(activeMapSubdiv);

                if (vsTickShouldFire(masterTick, tickPos, tickFrames48k)) {
                    int subIndex = masterTick % activeMapSubdiv;
                    if (subIndex < 0) subIndex += activeMapSubdiv;
                    const bool mainBeat = (subIndex == 0);
                    int beatInBar = 0;

                    if (mainBeat) {
                        const int beatIndexWhole = static_cast<int>(std::floor(continuousBeatPos + 1e-6));
                        const int safeIdx = std::max(0, std::min(mapSize - 1, beatIndexWhole));

                        // Usa o beatInBars local do mapa para acentuar o Tempo 1 real (inclusive em mudancas de compasso).
                        // Antes da 1a batida do mapa (intro/anacruse) a contagem e modular: ...3, 4 | 1 — nunca "1".
                        beatInBar = (beatIndexWhole >= 0 &&
                                     (!userMeterOverride || (sectionState == 1 && !meterForced)) &&
                                     beatMap->rhythmicConfidenceHigh &&
                                     safeIdx < static_cast<int>(beatMap->beatInBars.size()))
                            ? beatMap->beatInBars[static_cast<size_t>(safeIdx)]
                            : (((beatIndexWhole % userPulse.pulsesPerBar) + userPulse.pulsesPerBar) % userPulse.pulsesPerBar + 1);

                        // BPM exibido segue o mapa SO enquanto o Auto-Sync continuar ligado (CAS: um
                        // -1 / +1 / TAP no meio do bloco nunca e sobrescrito)
                        if (beatMap->lockMode == MAP_MODE_LOCKED_GRID) {
                            const float lockedBpm = clampf(beatMap->bpm, 45.0f, 240.0f);
                            if (storeAutoBpmIfStillAuto(mBpm, mAutoSyncBpmEnabled, lockedBpm)) {
                                mDetectedBpm.store(lockedBpm, std::memory_order_relaxed);
                            }
                        } else {
                            const float anchorBpm = clampf(beatMap->bpm, 45.0f, 240.0f);
                            // Pulso do mapa -> BPM em seminimas (6/8 em colcheias: pulso = 1/2 seminima)
                            const double mapUnit = meterPulseOf(beatMap->primaryTimeSigNumerator,
                                                                beatMap->primaryTimeSigDenominator,
                                                                beatMap->compoundSixEightFeel).unitQuarters;
                            float instBpm = static_cast<float>(60.0 * mapUnit / (activeSpan48k / 48000.0));
                            if (std::abs(instBpm - anchorBpm) > anchorBpm * 0.25f) {
                                instBpm = anchorBpm;
                            }
                            float prevSmooth = gSmoothedSyncBpm.load(std::memory_order_relaxed);
                            if (prevSmooth <= 30.0f) prevSmooth = anchorBpm;
                            float nextSmooth = 0.80f * prevSmooth + 0.20f * instBpm;
                            gSmoothedSyncBpm.store(nextSmooth, std::memory_order_relaxed);
                            float roundedOscBpm = std::round(nextSmooth * 10.0f) / 10.0f;
                            if (storeAutoBpmIfStillAuto(mBpm, mAutoSyncBpmEnabled, roundedOscBpm)) {
                                mDetectedBpm.store(roundedOscBpm, std::memory_order_relaxed);
                            }
                        }
                    }
                    const bool turnDownbeat = mainBeat && sectionState != 2 && turnOn && !meterForced &&
                        curMapBeatIdx >= 1 && playhead >= beat0 &&
                        stagereaper::compoundturn::isTurnDownbeat(beatInBar, changeAt(curMapBeatIdx - 1), changeAt(curMapBeatIdx));
                    startClick(mainBeat, beatInBar, turnDownbeat);
                    if (mainBeat && !turnDownbeat && turnOn && !meterForced && playhead >= beat0 &&
                        stagereaper::compoundturn::isPreCueDownbeat(beatInBar, changeAt(curMapBeatIdx), nextBarSection())) {
                        mTurnEchoIn = std::max(1, static_cast<int>(sr * stagereaper::compoundturn::kTurnEchoDelaySec));
                        mTurnEchoSoft = true;
                    }
                    if (!mainBeat && sectionState == 1) mClickGain = stagereaper::compoundturn::tickGain(false, false, true);
                    mClickSubCounter = (subIndex + 1) % activeMapSubdiv;
                }
                // Mantem o contador livre coerente: se o VS pausar, o clique segue sem salto de fase
                mClickSampleCounter = (std::ceil(tickPos + 1e-9) - tickPos) * tickFrames48k / std::max(1e-9, vsStep);
                gMapBeatPosValid = true;
                gMapBeatPos = continuousBeatPos;
                gMapBeatPosPlayhead = playhead;
            } else if (vsNow) {
                // ============ RELOGIO 3: GRADE ANCORADA NO VS (trava manual -1/+1/TAP ou mapa fraco) ============
                // Vindo do relogio do mapa (BPM manual acabou de mudar): reancora a partir da batida do mapa,
                // sem salto de fase (continueFromMap abaixo).
                if (gLastClockKind == kClockMap) gGridClock.valid = false;
                mCompoundSectionState.store(0, std::memory_order_relaxed);  // v7.5.2: fora do relógio do mapa
                // O clique e funcao da posicao REAL do VS: BPM travado pelo usuario, fase no Tempo 1 do mapa
                // (ou no inicio do VS sem mapa). Troca de BPM rebaseia sem salto; seek/loop/taxa nao derivam.
                const double unitFactor = userPulse.unitQuarters;
                const float bpmNow = clampf(mBpm.load(std::memory_order_relaxed), 15.0f, 300.0f);
                const double period48k = (60.0 / static_cast<double>(bpmNow)) * unitFactor * 48000.0;

                if (!gGridClock.valid) {
                    gGridClock.valid = true;
                    const bool continueFromMap = gMapBeatPosValid &&
                                                 std::abs(playhead - gMapBeatPosPlayhead) <= 4.0 * vsStep + 1.0;
                    if (continueFromMap) {
                        // Auto-Sync acabou de ser desligado com o VS tocando: segue da batida em que o mapa estava
                        gGridClock.anchorFrame = gMapBeatPosPlayhead;
                        gGridClock.anchorBeat = gMapBeatPos;
                    } else {
                        gGridClock.anchorFrame = mapExists ? static_cast<double>(std::max<int64_t>(0, beatMap->firstBeatSample)) : 0.0;
                        gGridClock.anchorBeat = 0.0;
                    }
                    gGridClock.bpm = bpmNow;
                    gGridClock.unitFactor = unitFactor;
                    gLastMapMasterTick.store(kUninitMasterTick, std::memory_order_relaxed);
                } else if (bpmNow != gGridClock.bpm || unitFactor != gGridClock.unitFactor) {
                    const double oldPeriod = (60.0 / static_cast<double>(gGridClock.bpm)) * gGridClock.unitFactor * 48000.0;
                    gGridClock.anchorBeat += (playhead - gGridClock.anchorFrame) / oldPeriod;
                    gGridClock.anchorFrame = playhead;
                    gGridClock.bpm = bpmNow;
                    gGridClock.unitFactor = unitFactor;
                }

                // Sem mapa e com Auto-Sync ao vivo: a correcao fina de fase do Flywheel desloca a ancora
                if (livePhaseNudge != 0 && !mapExists && mAutoSyncBpmEnabled.load(std::memory_order_relaxed)) {
                    const float fwConf = mAutoSyncConfidence.load(std::memory_order_relaxed);
                    const double maxPullRatio = (fwConf >= 0.65f) ? 0.26 : 0.14;
                    const double tick48k = period48k / static_cast<double>(userSubdiv);
                    const double nudge48k = clampd(static_cast<double>(livePhaseNudge) * vsStep,
                                                   -tick48k * maxPullRatio, tick48k * maxPullRatio);
                    gGridClock.anchorFrame += nudge48k;
                    livePhaseNudge = 0;
                }

                gMapBeatPosValid = false;
                gLastClockKind = kClockGrid;
                const double beatPos = gGridClock.anchorBeat + (playhead - gGridClock.anchorFrame) / period48k;
                const double tickPos = beatPos * static_cast<double>(userSubdiv);
                const int tick = static_cast<int>(std::floor(tickPos + 1e-9));
                const double tickFrames48k = period48k / static_cast<double>(userSubdiv);
                const int barBeats = userPulse.pulsesPerBar;

                if (vsTickShouldFire(tick, tickPos, tickFrames48k)) {
                    int subIndex = tick % userSubdiv;
                    if (subIndex < 0) subIndex += userSubdiv;
                    const bool mainBeat = (subIndex == 0);
                    const int beatWhole = static_cast<int>(std::floor(beatPos + 1e-9));
                    const int beatInBar = ((beatWhole % barBeats) + barBeats) % barBeats + 1;
                    if (mainBeat && beatWhole >= 0) {
                        mCurrentBarNumber.store(beatWhole / barBeats + 1, std::memory_order_relaxed);
                    }
                    startClick(mainBeat, beatInBar, false);
                    mClickSubCounter = (subIndex + 1) % userSubdiv;
                }
                mClickSampleCounter = (std::ceil(tickPos + 1e-9) - tickPos) * tickFrames48k / std::max(1e-9, vsStep);
            } else {
                // ============ RELOGIO 4: LIVRE (sem VS tocando) ============
                gLastClockKind = kClockFree;
                const double beatUnitFactor = userPulse.unitQuarters;
                const double effectiveBpm = static_cast<double>(mBpm.load(std::memory_order_relaxed));
                const double samplesPerBeat = (60.0 / std::max(15.0, effectiveBpm)) * beatUnitFactor * static_cast<double>(sr);
                const double samplesPerTick = samplesPerBeat / static_cast<double>(userSubdiv);

                // Ajuste fino de fase sem engasgos (detector ao vivo pela entrada)
                if (livePhaseNudge != 0) {
                    const float fwConf = mAutoSyncConfidence.load(std::memory_order_relaxed);
                    const double maxPullRatio = (fwConf >= 0.65f) ? 0.26 : 0.14;
                    const double maxNudge = samplesPerTick * maxPullRatio;
                    const double applied = clampd(static_cast<double>(livePhaseNudge), -maxNudge, maxNudge);
                    mClickSampleCounter += applied;
                    livePhaseNudge = 0;
                }

                if (mClickSampleCounter <= 0.0) {
                    const bool mainBeat = (mClickSubCounter == 0);
                    int beatInBar = 0;
                    if (mainBeat) {
                        beatInBar = (mCurrentBeat.load(std::memory_order_relaxed) % userPulse.pulsesPerBar) + 1;
                    }
                    startClick(mainBeat, beatInBar, false);
                    mClickSubCounter = (mClickSubCounter + 1) % userSubdiv;
                    mClickSampleCounter += samplesPerTick;
                }
                mClickSampleCounter -= 1.0;
            }

            if (mTurnEchoIn > 0 && --mTurnEchoIn == 0) {
                // v7.6: 2º golpe do acento duplo da Virada Composta; v7.6.1: ou o "tic" discreto do aviso prévio
                mClickFreq = mTurnEchoSoft ? stagereaper::compoundturn::kPreCueFreqHz : stagereaper::compoundturn::kTurnEchoFreqHz;
                mClickBeepTotal = static_cast<int>(sr * (mTurnEchoSoft ? stagereaper::compoundturn::kPreCueLenSec
                                                                       : stagereaper::compoundturn::kTurnEchoLenSec));
                mClickBeepRemaining = mClickBeepTotal;
                mClickPhase = 0.0f;
                mClickGain = mTurnEchoSoft ? stagereaper::compoundturn::kPreCueGain : stagereaper::compoundturn::tickGain(true, true, false);
            }
            if (mClickBeepRemaining > 0) {
                const int visualSubdiv = (countInRem > 0) ? 1 : userSubdiv;
                const float progress = 1.0f - (static_cast<float>(mClickBeepRemaining) /
                                               static_cast<float>(std::max(1, mClickBeepTotal)));
                const float env = std::exp(-progress * 5.5f);
                const float subGain = (mClickGain >= 0.0f) ? mClickGain
                    : ((mClickSubCounter == 1 || visualSubdiv == 1) ? 0.75f : 0.45f);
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

        // Rota do VS na saída e no barramento da gravação
        auto routeVs = [&](float sL, float sR) {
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
        };
        bool vsSounding = false;
        const bool hasVsData = vsView && mVsPlaying.load(std::memory_order_relaxed) && totalFrames > 0;
        // v7.2.2 Estúdio: count-in — o VS fica parado no ponto de Play enquanto só o clique toca
        float studioClick = 0.0f;
        const bool studioCountIn = hasVsData && studioRt && studioRt->countInPull(studioClick);
        if (studioCountIn) {
            mixL += studioClick;
            mixR += studioClick;
        }
        if (hasVsData && !studioCountIn) {
            if (loopOn && loopEndFrame > loopStartFrame && playhead >= loopEndFrame) {
                playhead = loopStartFrame;
                if (mVsFade.engaged()) mVsJumped = true;
                mVsRunFrames = 0.0;
                mVsPlayheadFrame.store(playhead, std::memory_order_relaxed);
                if (mMetronomePlaying.load()) {
                    alignClickToVsPosition(playhead);
                }
            }
            if (playhead >= static_cast<double>(totalFrames - 1)) {
                // Um stop da UI que chegou antes ganha: exchange devolve false e não há fim natural
                const bool wasPlaying = mVsPlaying.exchange(false);
                const bool pausing = mVsFade.cancel();   // fade alcançou o fim da faixa: foi pausa, não fim de música
                const bool naturalEnd = wasPlaying && !pausing &&
                    stagereaper::vsend::isNaturalEnd(vsView->data != nullptr, mVsRunFrames, totalFrames);
                playhead = 0.0;   // um Play neste mesmo bloco recomeça do início, sem terminar de novo
                mVsRunFrames = 0.0;
                mVsPlayheadFrame.store(0.0);
                mCountInPrerollActive.store(false);
                mCompoundSectionState.store(0, std::memory_order_relaxed);
                resetBeatDetector();
                // v7.8b-2: com o Sync Link desligado o Click segue sozinho (relógio livre, na mesma fase)
                if (mClickStopsAtVsEnd.load(std::memory_order_relaxed) && mMetronomePlaying.load()) {
                    mMetronomePlaying.store(false);
                    mCurrentBeat.store(0);
                    mClickBeepRemaining = 0;
                    mTurnEchoIn = 0;
                }
                // Por último: quem vê o contador novo já vê o VS (e o Click, se era o caso) parado
                if (naturalEnd) mVsNaturalEnds.fetch_add(1, std::memory_order_release);
            } else {
                const size_t ch = static_cast<size_t>(std::max(1, vsView->channels));
                const int16_t* buf = vsView->data;   // nulo = "VS silencioso" do Estúdio (SYNTH sem VS)
                float rawL = 0.0f;
                float rawR = 0.0f;
                if (buf && studioStretch) {
                    // Estúdio: velocidade de estudo sem alterar o tom, alinhada ao playhead (leitura à frente)
                    studioRt->pullVs(buf, vsView->channels, totalFrames, playhead, vsStep, rawL, rawR,
                                     stemMix ? stemBus : nullptr);
                } else if (buf && stemMix) {
                    // v7.2.1: mistura de stems no mesmo playhead (mesma interpolação do VS)
                    const int idx0 = static_cast<int>(playhead);
                    const int idx1 = std::min(idx0 + 1, totalFrames - 1);
                    const float frac = static_cast<float>(playhead - static_cast<double>(idx0));
                    float l0, r0, l1, r1;
                    stemBus->mixAt(idx0, l0, r0);
                    stemBus->mixAt(idx1, l1, r1);
                    rawL = l0 + (l1 - l0) * frac;
                    rawR = r0 + (r1 - r0) * frac;
                } else if (buf) {
                    const int idx0 = static_cast<int>(playhead);
                    const int idx1 = std::min(idx0 + 1, totalFrames - 1);
                    const float frac = static_cast<float>(playhead - static_cast<double>(idx0));
                    const size_t i0 = static_cast<size_t>(idx0) * ch;
                    const size_t i1 = static_cast<size_t>(idx1) * ch;

                    const float l0 = buf[i0] / 32768.0f;
                    const float l1 = buf[i1] / 32768.0f;
                    const float r0 = (ch > 1) ? buf[i0 + 1] / 32768.0f : l0;
                    const float r1 = (ch > 1) ? buf[i1 + 1] / 32768.0f : l1;
                    rawL = l0 + (l1 - l0) * frac;
                    rawR = r0 + (r1 - r0) * frac;
                }

                if (buf && stemMix) {
                    stemBus->advance();
                    stemBus->limit(rawL, rawR);   // soft-limiter master −1,0 dBFS só na mistura
                }

                feedBeatDetectorSample(0.5f * (rawL + rawR), sr, true);

                // Barramento de playback: VS (com a chave do Estúdio) + synth agendado no mesmo playhead
                float playL = rawL * studioVsGain;
                float playR = rawR * studioVsGain;
                if (studioSynth) {
                    float synL = 0.0f, synR = 0.0f;
                    studioRt->pullSynth(playhead, vsStep, synL, synR);
                    playL += synL;
                    playR += synR;
                }

                float sL = playL * vsVol;
                float sR = playR * vsVol;

                if (mVsFade.engaged()) {
                    bool finished = false;
                    const float fade = mVsFade.next(static_cast<double>(sr), finished);
                    sL *= fade;
                    sR *= fade;
                    if (finished) {
                        // Fim do fade: pausa aqui mesmo. O Click não é tocado: com o Sync Link desligado ele segue
                        mVsPlaying.store(false);
                        mCountInPrerollActive.store(false);
                        resetBeatDetector();
                        mVsFade.closed();
                    }
                }
                if (mVsJumped && mVsSounding) mVsTail.start(mVsLastL - sL, mVsLastR - sR, static_cast<double>(sr));
                mVsJumped = false;
                if (mVsTail.active()) mVsTail.add(sL, sR);
                mVsLastL = sL;
                mVsLastR = sR;
                vsSounding = true;
                routeVs(sL, sR);

                playhead += vsStep;
                mVsRunFrames += vsStep;
                mVsPlayheadFrame.store(playhead, std::memory_order_relaxed);
            }
        }

        if (!vsSounding) {
            // O VS calou nesta amostra: se foi no meio de um fade, emenda; a próxima partida sai sempre com ganho cheio
            if (mVsSounding && (mVsJumped || mVsFade.engaged())) mVsTail.start(mVsLastL, mVsLastR, static_cast<double>(sr));
            mVsJumped = false;
            mVsFade.restore();
            if (mVsTail.active()) {
                float tL = 0.0f, tR = 0.0f;
                mVsTail.add(tL, tR);
                routeVs(tL, tR);
            }
        }
        mVsSounding = vsSounding;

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

            if (recDriverInput) {
                // Gravacao conduzida pela entrada: o barramento guarda VS/Click pelo numero do quadro de
                // saida; a entrada busca o quadro que estava soando quando o musico tocou (ida-e-volta).
                writeOutBusFrame(outBlockBase + i, busL, busR);
            } else {
                if (mRecStartFrame.load(std::memory_order_relaxed) < 0) {
                    mRecStartFrame.store(outBlockBase + i, std::memory_order_release);
                }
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
    mOutFrameCounter.store(outBlockBase + numFrames, std::memory_order_relaxed);
    if (recording && recDriverInput) {
        // 1º bloco deste take: só daqui em diante o anel tem o VS/Click do take atual
        if (mOutBusValidStart.load(std::memory_order_relaxed) < 0) {
            mOutBusValidStart.store(outBlockBase, std::memory_order_release);
        }
        mOutBusWrittenEnd.store(outBlockBase + numFrames, std::memory_order_release);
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
    const int recMode = mRecMode.load(std::memory_order_relaxed);
    const float recRevMix = mRecReverbMix.load(std::memory_order_relaxed);
    const float recRoom = mRecRoomSize.load(std::memory_order_relaxed);

    float sumSq = 0.0f;
    float maxGrDb = 0.0f;

    int16_t localRecBuf[512];
    int localRecCount = 0;

    const int64_t inBlockBase = mInFrameCounter.load(std::memory_order_relaxed);
    const bool recPaired = recording && recIn && mRecDriverInput.load(std::memory_order_relaxed);
    double pairB = 1.0;
    double pairTarget = 0.0;
    if (recPaired) {
        // Offset entrada -> saida: timestamps do Oboe (servico) ou, sem eles, estimativa por buffers.
        const double outSr = static_cast<double>(std::max(8000, mOutputSampleRate.load(std::memory_order_relaxed)));
        const double trimFrames = static_cast<double>(mRecLatencyTrimMs.load(std::memory_order_relaxed)) * outSr / 1000.0;
        if (mInToOutValid.load(std::memory_order_acquire)) {
            pairB = mInToOutB.load(std::memory_order_relaxed);
            pairTarget = mInToOutA.load(std::memory_order_relaxed) - trimFrames;
        } else {
            pairB = outSr / static_cast<double>(std::max(8000.0f, inSr));
            const double outNow = static_cast<double>(mOutFrameCounter.load(std::memory_order_relaxed));
            const double estRt = static_cast<double>(mOutLatencyFramesEst.load(std::memory_order_relaxed) +
                                                     mInLatencyFramesEst.load(std::memory_order_relaxed));
            pairTarget = outNow - estRt - pairB * static_cast<double>(inBlockBase + numFrames) - trimFrames;
        }
        if (!mPairOffsetInit || std::abs(pairTarget - mPairOffsetCur) > 0.25 * outSr) {
            mPairOffsetCur = pairTarget;  // 1o bloco da gravacao ou rota nova: salta direto
            mPairOffsetInit = true;
        }
        if (mRecStartFrame.load(std::memory_order_relaxed) < 0) {
            mRecStartFrame.store(inBlockBase, std::memory_order_release);
            mRecChain.setRate(static_cast<int>(inSr));
            mRecChain.reset();  // gravação nova: sem cauda de reverb da anterior
        }
    } else {
        mPairOffsetInit = false;
    }

    for (int32_t i = 0; i < numFrames; ++i) {
        float inL = inData[i * channelCount] / 32768.0f;
        float inR = (channelCount > 1) ? (inData[i * channelCount + 1] / 32768.0f) : inL;
        const float rawL = inL;  // v7.1: entrada da interface antes de qualquer processamento (Áudio Puro)
        const float rawR = inR;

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

        if (recPaired) {
            float busL = 0.0f;
            float busR = 0.0f;
            // Slew de no maximo 0.1% (inaudivel) em direcao ao offset medido: deriva de relogio entre
            // interface USB e celular e corrigida sem pular amostras do VS/Click.
            const double diff = pairTarget - mPairOffsetCur;
            mPairOffsetCur += std::clamp(diff, -0.001, 0.001);
            readOutBusFrame(mPairOffsetCur + pairB * static_cast<double>(inBlockBase + i), busL, busR);

            // v7.1 (Frente 3): Puro = entrada crua (+ VS/Click se escolhidos); Mixado = cadeia do Mixer + Reverb +
            // Limiter −1 dB. O monitor (pushMonitorFrame acima) e o afinador não passam por aqui.
            float recL = 0.0f;
            float recR = 0.0f;
            mRecChain.frame(recMode, rawL, rawR, inL, inR, busL, busR, recRevMix, recRoom, recL, recR);
            if (recMode == stagereaper::REC_MODE_PURE) {
                if (recStereo) {
                    localRecBuf[localRecCount++] = stagereaper::recFloatToInt16Exact(recL);
                    localRecBuf[localRecCount++] = stagereaper::recFloatToInt16Exact(recR);
                } else {
                    localRecBuf[localRecCount++] = stagereaper::recFloatToInt16Exact(0.5f * (recL + recR));
                }
            } else if (recStereo) {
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
    mInFrameCounter.store(inBlockBase + numFrames, std::memory_order_relaxed);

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
