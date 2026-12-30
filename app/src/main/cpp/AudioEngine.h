#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <condition_variable>
#include <string>
#include <thread>
#include <vector>
#ifndef STAGEREAPER_HOST_OBOE   // só os testes do host definem (Oboe simulado)
#include <oboe/Oboe.h>
#endif
#include "SmartBeatFlywheel.hpp"
#include "CompoundTurnRule.hpp"
#include "MapClockRule.hpp"
#include "RecFx.h"
#include "VsEndRule.hpp"
#include "VsFade.hpp"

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

    // Modo de trava do mapa do VS
    static constexpr int MAP_MODE_LOCKED_GRID = 0;   // Padrão: pulso estável sample-accurate
    static constexpr int MAP_MODE_VARIABLE_MAP = 1;  // Mapa variável ancorado (rubato / mudanças)

    // Sensação de pulso para compasso composto 6/8
    static constexpr int SIX_EIGHT_TWO_DOTTED = 1;   // 2 pulsos de semínima pontuada (1 - 2)
    static constexpr int SIX_EIGHT_SIX_EIGHTHS = 2;  // 6 colcheias (1 - 2 - 3 - 4 - 5 - 6)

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
    float getAutoSyncConfidence() const { return mAutoSyncConfidence.load(); }
    float getBpm() const { return mBpm.load(); }
    float getDetectedBpm() const { return mDetectedBpm.load(); }
    int getDetectedSubdivision() const { return mDetectedSubdivision.load(); }
    int getDetectedTimeSigNumerator() const { return mDetectedTimeSigNumerator.load(); }
    int getDetectedTimeSigDenominator() const { return mDetectedTimeSigDenominator.load(); }
    int getCurrentBarNumber() const { return mCurrentBarNumber.load(); }
    bool hasBeatMapMeterChanges() const { return mMapHasMeterChanges.load(); }
    bool hasBeatMapSubdivisionChanges() const { return mMapHasSubdivisionChanges.load(); }
    bool isBeatMapConfidenceHigh() const { return mMapRhythmicConfidenceHigh.load(); }
    float getBeatMapRegularityScore() const { return mMapRegularityScore.load(); }
    int getBeatMapLockMode() const { return mMapLockMode.load(); }
    int getSixEightFeelMode() const { return mSixEightFeelMode.load(); }
    bool isDetectedTernaryGroup() const { return mDetectedTernaryGroup.load(); }
    int getDetectedBeatCounter() const { return mDetectedBeatCounter.load(); }
    void resetBeatDetector();

    // Edição cirúrgica estilo REAPER simplificado (Tempo 1, ÷2 / ×2, Modo Travado/Variável, 6/8)
    void setBeatMapLockMode(int lockMode);
    void setSixEightFeelMode(int feelMode);
    void setBeatMapDownbeatAtCurrentPos();
    void shiftBeatMapPhaseMs(float deltaMs);
    void scaleBeatMapTempo(float factor);
    void reanalyzeCurrentVs(bool forceVariableMap);

    void startCountIn(int bars, bool startVsAfter, bool keepClickAfter);
    bool isCountingIn() const { return mCountInBeatsRemaining.load() > 0; }
    int getCountInBeatsRemaining() const { return mCountInBeatsRemaining.load(); }

    void setTimeSignature(int numerator, int denominator);
    void setManualTimeSignature(int numerator, int denominator);
    int getTimeSigNumerator() const { return mTimeSigNumerator.load(); }
    int getTimeSigDenominator() const { return mTimeSigDenominator.load(); }
    void setSubdivision(int subdivision);
    void setManualSubdivision(int subdivision);
    // Semínima padrão (1x): carga/troca de VS e reset do metrônomo voltam para 1x sem escolha manual
    void resetSubdivisionToQuarter();
    int getSubdivision() const { return mSubdivision.load(); }
    void clearManualRhythmOverrides();
    void setAccentFirstBeat(bool enabled);
    void setClickVolume(float volume);
    void setClickRouting(int mode);
    int getCurrentBeat() const { return mCurrentBeat.load(); }
    bool isMetronomePlaying() const { return mMetronomePlaying.load(); }
    bool isAccentFirstBeat() const { return mAccentFirstBeat.load(); }
    // v7.5.2: chave "Virada Composta" e estado do trecho composto tocando agora (0/1/2, ver CompoundTurnRule.hpp)
    void setCompoundTurnEnabled(bool enabled) { mCompoundTurnEnabled.store(enabled, std::memory_order_relaxed); }
    int getCompoundSectionState() const { return mCompoundSectionState.load(std::memory_order_relaxed); }

    // Backing Track / VS (PCM 16-bit interleaved) e Cache .beatmap.json
    void loadVsTrack(const int16_t* interleavedData, int numFrames, int channels);
    /** V7.5 (auditoria C3): mesmo que loadVsTrack, com o PCM já copiado pelo chamador (sem cópia sob mutex/JNI). */
    void loadVsTrackOwned(std::shared_ptr<std::vector<int16_t>> pcm, int numFrames, int channels);
    void unloadVsTrack();
    void setVsPlaying(bool playing);
    // v7.8b-2: pausa com fade (só o VS; o Click não entra). Durante o fade isVsPlaying() já é false, porque para o
    // resto do app o VS está pausado; setVsPlaying(true) desfaz e setVsPlaying(false) corta na hora.
    void pauseVsWithFade();
    /** Duração do próximo fade, 0..4000 ms (padrão 500; 0 = corte com micro-rampa de 5 ms). */
    void setPauseFadeMs(int ms) { mVsFade.setDurationMs(ms); }
    /** Play no meio do fade: o ganho volta de onde está. false = não havia fade (o Play é uma partida normal). */
    bool resumeVsFromFade();
    bool isVsFading() const { return mVsFade.active() && mVsPlaying.load(); }
    void seekVs(float positionSec);
    void setVsVolume(float volume);
    void setVsRouting(int mode);
    void setVsPlaybackRate(float rate);
    void setVsLoop(bool enabled, float startSec, float endSec);
    // v7.0 Estúdio: transporte "VS silencioso" (SYNTH sem VS vinculado). durationSec <= 0 desliga.
    bool setStudioSilentTransport(float durationSec);
    bool isStudioSilentTransport() const;
    float getVsPositionSec() const;
    float getVsDurationSec() const;
    // O fade é lido ANTES: ele só some depois de o VS constar como parado, então o fim do fade nunca pisca "tocando".
    bool isVsPlaying() const { return !mVsFade.active() && mVsPlaying.load(); }
    // v7.8b-2: quantas vezes um VS chegou sozinho ao fim (nunca em stop, seek, troca ou erro). Só o callback incrementa,
    // depois de o VS já constar como parado: quem lê o contador ANTES de isVsPlaying() nunca vê os dois desencontrados.
    uint32_t getVsNaturalEndCount() const { return mVsNaturalEnds.load(std::memory_order_acquire); }
    // v7.8b-2: o Click para junto no fim natural? O Kotlin (ClickFollow) decide pelo Sync Link; o padrão é parar.
    void setClickStopsAtVsEnd(bool stops) { mClickStopsAtVsEnd.store(stops, std::memory_order_relaxed); }
    // Há PCM de VS carregado no motor (independe de o beatmap já estar pronto).
    bool hasVsTrack() const { return mVsTotalFrames.load(std::memory_order_acquire) > 0; }
    // Mapa publicado e utilizável (mesmo critério de exportVsBeatMapJson: pelo menos 4 batidas).
    bool isVsBeatMapReady() const {
        const BeatMap* map = mActiveBeatMap.load(std::memory_order_acquire);
        return map != nullptr && map->beatFrames.size() >= 4;
    }
    bool isVsBeatMapAnalysisBusy() const;
    // Ponto Zero (Tempo 1) do mapa publicado em samples a 48 kHz; -1 quando o mapa não está pronto.
    int64_t getVsBeatMapFirstBeatSample() const {
        const BeatMap* map = mActiveBeatMap.load(std::memory_order_acquire);
        if (map == nullptr || map->beatFrames.size() < 4) return -1;
        return map->firstBeatSample < 0 ? 0 : map->firstBeatSample;
    }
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

    // Etapa 4 — Relogio da gravacao (CLOCK_MONOTONIC, mesma base do System.nanoTime() do Kotlin).
    // Instante em que a amostra 0 da gravacao soou (saida: tocou no DAC) ou foi captada (entrada: chegou
    // no ADC). -1 enquanto a 1a amostra nao saiu ou o Oboe ainda nao tem timestamp confiavel.
    int64_t getRecordingStartTimeNanos() const;
    // v7.3 (A/V do MP4): instante do quadro `offset` da gravacao (mesma regra do inicio: ADC ou DAC), amostras
    // perdidas no anel (dreno atrasado) e quem conduz a gravacao. Somente leitura: nao mexem nos relogios.
    int64_t getRecordingFrameTimeNanos(int64_t offset) const;
    int64_t getRecordingDroppedSamples() const { return mRecDroppedSamples.load(std::memory_order_relaxed); }
    bool isRecordingDrivenByInput() const { return mRecDriverInput.load(std::memory_order_relaxed); }
    // Latencias medidas (ms) e a compensacao ida-e-volta aplicada ao VS/Click na gravacao com entrada.
    float getOutputLatencyMs() const { return mOutLatencyMs.load(std::memory_order_relaxed); }
    float getInputLatencyMs() const { return mInLatencyMs.load(std::memory_order_relaxed); }
    float getRecordingRoundTripMs() const { return mRoundTripMs.load(std::memory_order_relaxed); }
    bool isStreamClockSyncValid() const { return mInToOutValid.load(std::memory_order_relaxed); }

    // V7.7.4 — telemetria do metrônomo (só leitura, fora do callback). out[10]: xruns, framesPerBurst,
    // bufferSizeInFrames, bufferCapacityInFrames, sharingMode, performanceMode, sampleRate, audioApi, deviceId, ok.
    // try_lock no mStreamLock: abrir/fechar stream nunca espera por aqui (devolve false nesse instante).
    bool getOutputStreamStats(int32_t* out, int n);
    // out[3]: tempo médio e máximo do callback de saída (µs) e quantos callbacks na janela; zera a janela.
    void takeCallbackTiming(float* out3);
    // Ajuste fino manual da latencia de interface USB (ms, +-250). Positivo = a entrada chega mais tarde
    // do que o Android informa (o VS/Click da gravacao e pareado com quadros mais antigos).
    void setRecordingLatencyTrimMs(float trimMs);
    // v7.1 (Frente 3): o que vai para o arquivo — 0 = Áudio Puro (bypass total), 1 = Áudio Mixado (Mixer + Reverb + Limiter −1 dB)
    void setRecordingMode(int mode);
    int getRecordingMode() const { return mRecMode.load(std::memory_order_relaxed); }
    void setRecordingReverb(float mix, float roomSize);
    float getRecordingLatencyTrimMs() const { return mRecLatencyTrimMs.load(std::memory_order_relaxed); }
    // Servico (fora do callback): le os timestamps do Oboe e atualiza o pareamento entrada <-> saida.
    void serviceStreamClocks();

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
        int64_t firstBeatSample = 0;
        int suggestedSubdivision = 1;
        int primaryTimeSigNumerator = 4;
        int primaryTimeSigDenominator = 4;
        int lockMode = MAP_MODE_LOCKED_GRID;
        int compoundSixEightFeel = SIX_EIGHT_SIX_EIGHTHS;
        float regularityScore = 1.0f;
        float intervalOutlierRatio = 0.0f;
        bool isUserVerified = false;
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
    void beatAnalysisLoop();
    void analyzeVsBeatMap(const std::vector<int16_t>& pcm, int channels, uint64_t generation, bool forceVariableMap);
    std::unique_ptr<BeatMap> buildBeatMapFromVsMap(const stagereaper::VsBeatMap& vsMap) const;
    std::unique_ptr<BeatMap> cloneBeatMap(const BeatMap& src) const;
    void publishBeatMap(std::unique_ptr<BeatMap> map, bool applyImmediately);
    void pushRecordSamples(const int16_t* samples, int count);
    // Barramento VS/Click da gravacao indexado pelo NUMERO DO QUADRO DE SAIDA (nao e mais FIFO):
    // a entrada le exatamente o quadro que estava soando no fone quando o musico tocou.
    void writeOutBusFrame(int64_t outFrameIndex, float left, float right);
    bool readOutBusFrame(double outFramePos, float& outLeft, float& outRight) const;
    void pushMonitorFrame(float left, float right);
    bool popMonitorFrame(float& outLeft, float& outRight);

    std::mutex mStreamLock;
    std::shared_ptr<oboe::AudioStream> mOutputStream;
    std::shared_ptr<oboe::AudioStream> mInputStream;

    std::atomic<bool> mOutputRunning{false};   // stream de saida iniciado (lido pelo callback/UI)
    std::atomic<bool> mInputRunning{false};    // stream de entrada iniciado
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
    std::atomic<float> mAutoSyncConfidence{0.0f};
    std::atomic<float> mBpm{120.0f};
    std::atomic<float> mDetectedBpm{0.0f};
    std::atomic<int> mDetectedSubdivision{1};
    std::atomic<int> mDetectedTimeSigNumerator{4};
    std::atomic<int> mDetectedTimeSigDenominator{4};
    std::atomic<int> mCurrentBarNumber{1};
    std::atomic<bool> mMapHasMeterChanges{false};
    std::atomic<bool> mMapHasSubdivisionChanges{false};
    std::atomic<bool> mMapRhythmicConfidenceHigh{true};
    std::atomic<float> mMapRegularityScore{1.0f};
    std::atomic<int> mMapLockMode{MAP_MODE_LOCKED_GRID};
    std::atomic<int> mSixEightFeelMode{SIX_EIGHT_SIX_EIGHTHS};  // 6/8 contado em colcheias (padrao do app)
    std::atomic<bool> mDetectedTernaryGroup{false};
    std::atomic<int> mDetectedBeatCounter{0};
    std::atomic<int> mTimeSigNumerator{4};
    std::atomic<int> mTimeSigDenominator{4};
    // Valor inicial absoluto do clique: semínima (1x). Só a UI troca (setSubdivision / setManualSubdivision).
    static constexpr int kDefaultSubdivision = 1;
    std::atomic<int> mSubdivision{kDefaultSubdivision}; // 1=Semínima, 2=Colcheia, 3=Tercina, 4=Semicolcheia
    std::atomic<bool> mUserTimeSigOverride{false};
    std::atomic<bool> mUserSubdivOverride{false};
    std::atomic<bool> mAccentFirstBeat{true};
    std::atomic<bool> mCompoundTurnEnabled{true};
    std::atomic<int> mCompoundSectionState{0};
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
    // v7.6 Virada Composta: 2º golpe do acento duplo (amostras de saída até disparar) e ganho do tique em curso
    int mTurnEchoIn = 0;
    bool mTurnEchoSoft = false;        // v7.6.1: o 2º golpe é o aviso prévio (discreto), não o acento duplo
    float mClickGain = -1.0f;            // < 0 = regra antiga (pulso 0.75 / subdivisão 0.45)

    // Motor Híbrido SmartBeatFlywheel (Volante de Inércia + Viterbi + Janela Gaussiana)
    stagereaper::SmartBeatFlywheel mFlywheel;
    std::atomic<int64_t> mPendingPhaseNudgeSamples{0};

    // Detector Multi-Banda de Transientes + Motor Melódico Paralelo
    BiquadState mDetLowBpf;
    BiquadState mDetMidBpf;
    BiquadState mDetHighBpf;
    BiquadState mDetMelodicBpf;
    float mDetFilterSampleRate = 0.0f;
    double mDetClockSec = 0.0;
    int mDetHopCounter = 0;
    float mDetLowSqAccum = 0.0f;
    float mDetMidSqAccum = 0.0f;
    float mDetHighSqAccum = 0.0f;
    float mDetMelodicSqAccum = 0.0f;
    float mDetLowPrevLog = 0.0f;
    float mDetMidPrevLog = 0.0f;
    float mDetHighPrevLog = 0.0f;
    float mDetLowMean = 0.0f;
    float mDetMidMean = 0.0f;
    float mDetHighMean = 0.0f;
    float mDetMelodicPrevLog = 0.0f;
    float mDetMelodicMean = 0.0f;
    float mDetPrevFlux = 0.0f;
    float mDetFluxThreshold = 0.02f;
    double mDetLastOnsetSec = -10.0;

    // Análise offline do VS: o worker nunca executa dentro do callback de áudio.
    mutable std::mutex mBeatAnalysisMutex;
    std::condition_variable mBeatAnalysisCv;
    std::thread mBeatAnalysisThread;
    bool mStopBeatAnalysis = false;
    bool mBeatAnalysisPending = false;
    bool mBeatAnalysisInProgress = false;
    bool mBeatAnalysisForceVariable = false;
    std::shared_ptr<const std::vector<int16_t>> mBeatAnalysisPcm;
    int mBeatAnalysisChannels = 2;
    uint64_t mBeatAnalysisGeneration = 0;
    std::vector<std::unique_ptr<BeatMap>> mBeatMapVersions;
    std::atomic<const BeatMap*> mActiveBeatMap{nullptr};
    std::atomic<int> mNextBeatMapIndex{0};

    // Backing Track / VS
    std::mutex mVsLock;
    std::shared_ptr<const std::vector<int16_t>> mVsBuffer;
    int mVsChannels = 2;
    std::atomic<int> mVsTotalFrames{0};
    std::atomic<bool> mVsPlaying{false};
    std::atomic<double> mVsPlayheadFrame{0.0};
    std::atomic<float> mVsVolume{0.85f};
    std::atomic<int> mVsRouting{ROUTE_LR};
    std::atomic<float> mVsPlaybackRate{1.0f};
    std::atomic<bool> mVsLoopEnabled{false};
    std::atomic<float> mVsLoopStartSec{0.0f};
    std::atomic<float> mVsLoopEndSec{0.0f};
    std::atomic<uint32_t> mVsNaturalEnds{0};
    std::atomic<bool> mClickStopsAtVsEnd{true};
    stagereaper::VsFade mVsFade;
    // Só o callback: última amostra do VS que saiu, se ele soava na amostra anterior e se saltou no meio de um fade
    stagereaper::CutTail mVsTail;
    float mVsLastL = 0.0f, mVsLastR = 0.0f;
    bool mVsSounding = false;
    bool mVsJumped = false;
    double mVsRunFrames = 0.0;   // só o callback: quadros de origem tocados desde o último salto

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

    // Barramento Lock-Free para mixagem limpa de VS/Click na gravação (65536 frames estéreo ~1.36 s)
    static constexpr size_t kOutBusRingFrames = 65536;
    std::vector<float> mOutBusRing;
    std::atomic<int64_t> mOutBusWrittenEnd{0};   // 1 + ultimo quadro de saida escrito no barramento
    std::atomic<int64_t> mOutBusValidStart{-1};  // V7.5: 1o quadro de saida escrito neste take (-1 = nenhum)

    // Etapa 4 — contadores de quadros (mesma base de framesWritten/framesRead do Oboe) e relogios
    std::atomic<int64_t> mOutFrameCounter{0};
    // V7.7.4: tempo do callback de saída (atômicos relaxed, sem lock nem alocação no callback)
    std::atomic<int64_t> mCbSumUs{0};
    std::atomic<int64_t> mCbMaxUs{0};
    std::atomic<int64_t> mCbCount{0};
    std::atomic<int64_t> mInFrameCounter{0};
    std::atomic<int64_t> mRecDroppedSamples{0};    // v7.3: amostras que nao couberam no anel (so contagem)
    std::atomic<int64_t> mRecStartFrame{-1};       // quadro (saida ou entrada) da amostra 0 da gravacao
    std::atomic<bool> mRecDriverInput{false};      // congelado no startRecording: quem conduz a gravacao
    std::atomic<double> mInToOutA{0.0};            // quadroSaida = A + B * quadroEntrada (tempo real comum)
    std::atomic<double> mInToOutB{1.0};
    std::atomic<bool> mInToOutValid{false};
    std::atomic<float> mRecLatencyTrimMs{0.0f};
    std::atomic<int> mRecMode{stagereaper::REC_MODE_PURE};
    std::atomic<float> mRecReverbMix{0.20f};
    std::atomic<float> mRecRoomSize{0.50f};
    stagereaper::RecChain mRecChain;  // só o callback de entrada toca nisto (pré-alocado)
    std::atomic<float> mOutLatencyMs{-1.0f};
    std::atomic<float> mInLatencyMs{-1.0f};
    std::atomic<float> mRoundTripMs{-1.0f};
    std::atomic<int32_t> mOutLatencyFramesEst{0};  // estimativa sem timestamp (buffer + 1 burst)
    std::atomic<int32_t> mInLatencyFramesEst{0};
    double mPairOffsetCur = 0.0;                   // so o callback de entrada: offset atual (com slew)
    bool mPairOffsetInit = false;
    struct StreamClockSnapshot {
        bool outOk = false, inOk = false;
        int64_t outPos = 0, outNs = 0, inPos = 0, inNs = 0;
        int outSr = 48000, inSr = 48000;
    };
    mutable std::mutex mClockMutex;
    StreamClockSnapshot mClockSnap;

    // Barramento Lock-Free de Monitoração Direta da Entrada (16384 frames estéreo)
    static constexpr size_t kMonitorRingFrames = 16384;
    std::vector<float> mMonitorRing;
    std::atomic<size_t> mMonWriteIdx{0};
    std::atomic<size_t> mMonReadIdx{0};
};
