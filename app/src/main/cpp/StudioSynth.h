#pragma once
// v7.0 Estúdio — runtime de áudio da 7ª aba: sintetizador TinySoundFont (.sf2), chave SYNTH|VS|MISTO,
// mixer por canal MIDI e time-stretch do VS. Isolado do AudioEngine: o callback só chama beginBlock(),
// pullVs()/pullSynth() e lê vsGain(); toda configuração chega por atômicos ou ponteiros imutáveis.
//
// Relógio mestre único: as notas do synth são agendadas em FRAMES DO VS (48 kHz, linha do tempo original).
// O mesmo playhead que toca o VS e move o cursor dispara as notas, em qualquer velocidade de estudo.

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <vector>

#include "StemMix.h"
#include "StudioStudy.h"

struct tsf;

namespace studio {

class VsStretcher;

enum EventType : uint8_t {
    EV_NOTE_ON = 1,
    EV_NOTE_OFF = 2,
    EV_PROGRAM = 3,
    EV_CONTROL = 4,
    EV_PITCH = 5,   // d1 = LSB (7 bits), d2 = MSB (7 bits)
};

struct Event {
    double frame;   // frame 48 kHz do VS
    uint8_t type;
    uint8_t channel;
    uint8_t d1;
    uint8_t d2;
};

/** Lista imutável de eventos (ordenada por frame), publicada por ponteiro atômico. */
struct EventList {
    std::vector<Event> events;
};

/** Instância do TinySoundFont publicada de forma imutável (a thread de áudio é dona do estado de vozes). */
struct SynthFont {
    tsf* font = nullptr;
    ~SynthFont();
};

class StudioRuntime {
public:
    static constexpr int kChannels = 16;
    static constexpr int kSynthChunk = 32;

    /** Cria o runtime (fora da thread de áudio). Idempotente. */
    static StudioRuntime& init();
    /** Ponteiro para o callback: nulo até init() (o callback nunca constrói nada). */
    static StudioRuntime* instanceIfReady();

    // ---------------- Controle (UI/JNI) ----------------
    bool loadSoundFont(const void* data, int size);
    /** v7.4: SoundFont grande (pacote baixado) carregada direto do arquivo. */
    bool loadSoundFontFile(const char* path);
    bool hasSoundFont() const;
    void setEvents(const double* frames, const int32_t* packed, int count);
    void clearEvents();
    void setChannelGain(int channel, float gain);
    void setSynthEnabled(bool enabled);
    void setSynthVolume(float volume);
    void setVsGain(float gain);
    void setPreservePitch(bool enabled);
    /** v7.2.2: transposição em semitons (−6…+6) do VS (Signalsmith) e do synth. 0 = desligada. */
    void setPitchSemitones(int semis);
    /** v7.2.2: count-in — [beats] batidas de [beatSec] s (já na velocidade de estudo) antes do VS andar. 0 cancela. */
    void armCountIn(int beats, double beatSec);
    int countInBeatsRemaining() const { return mCountInRemaining.load(std::memory_order_relaxed); }
    /** Volta ao comportamento da v6.1 (sem synth, VS com ganho 1, sem stretch). */
    void resetToStage();

    // ---------------- Thread de áudio ----------------
    void beginBlock(float outputRate);
    float vsGain() const { return mBlockVsGain; }
    bool wantsStretch(float vsRate) const;
    bool synthActive() const { return mBlockSynthOn; }
    /** v7.2.2: uma amostra do count-in; true = segurar o playhead (o VS ainda não anda). */
    bool countInPull(float& click) {
        const bool on = mCountIn.pull(click);
        if (on) mCountInRemaining.store(mCountIn.beatsRemaining(), std::memory_order_relaxed);
        else if (mCountInRemaining.load(std::memory_order_relaxed) != 0) mCountInRemaining.store(0, std::memory_order_relaxed);
        return on;
    }
    void pullVs(const int16_t* data, int channels, int totalFrames, double playhead, double step,
                float& outL, float& outR, const StemBus* stems = nullptr);
    /** v7.2.1: mixer de stems do Estúdio (desligado e vazio fora dele). */
    StemBus& stems() { return mStems; }
    void pullSynth(double playhead, double step, float& outL, float& outR);

private:
    StudioRuntime();
    void publishFont(std::shared_ptr<SynthFont> font);
    void publishEvents(std::shared_ptr<EventList> list);
    void retire(std::shared_ptr<void> obj);

    // Áudio: agenda e renderiza um pedaço do synth a partir de [playhead]
    bool installFont(tsf* f);
    void synthChase(tsf* f, const EventList* list, double playhead);
    void synthApply(tsf* f, const Event& e);
    void synthRenderChunk(tsf* f, const EventList* list, double playhead, double step);
    void applyChannelVolume(tsf* f, int ch);

    // Publicação imutável
    std::atomic<SynthFont*> mFont{nullptr};
    std::atomic<EventList*> mEvents{nullptr};
    std::mutex mControlMutex;   // só controle; nunca tocado pelo callback
    std::shared_ptr<SynthFont> mFontOwner;
    std::shared_ptr<EventList> mEventsOwner;
    struct Retired { std::shared_ptr<void> obj; int64_t atMs; };
    std::vector<Retired> mRetired;

    // Parâmetros (atômicos)
    std::atomic<bool> mSynthEnabled{false};
    std::atomic<float> mSynthVolume{0.8f};
    std::atomic<float> mVsGainTarget{1.0f};
    std::atomic<bool> mPreservePitch{false};
    std::atomic<float> mChannelGain[kChannels];

    // Estado da thread de áudio
    float mBlockVsGain = 1.0f;
    bool mBlockSynthOn = false;
    bool mBlockPreservePitch = false;
    float mBlockSynthVolume = 0.8f;
    float mOutputRate = 48000.0f;
    std::unique_ptr<VsStretcher> mStretcher;
    bool mVsPulledThisBlock = false;

    SynthFont* mAudioFont = nullptr;
    EventList* mAudioEvents = nullptr;
    size_t mEventCursor = 0;
    double mSynthExpected = -1.0e12;
    bool mSynthValid = false;
    bool mSynthPulledThisBlock = false;
    float mAppliedChannelGain[kChannels];
    uint16_t mMidiVolume[kChannels];      // CC7/39 (14 bits), interceptados para somar o ganho do mixer
    uint16_t mMidiExpression[kChannels];  // CC11/43
    float mSynthFifo[kSynthChunk * 2] = {};
    int mSynthFifoPos = 0;
    int mSynthFifoLen = 0;
    float mSynthRendered = 48000.0f;
    StemBus mStems;
    // v7.2.2
    std::atomic<int> mPitchSemis{0};
    int mBlockSemis = 0;
    std::atomic<uint32_t> mCountInSeq{0};
    std::atomic<int> mCountInBeats{0};
    std::atomic<double> mCountInBeatSec{0.5};
    uint32_t mCountInSeen = 0;
    CountInClick mCountIn;
    std::atomic<int> mCountInRemaining{0};
};

}  // namespace studio
