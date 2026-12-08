// v7.0 Estúdio — runtime de áudio (synth TinySoundFont + stretch do VS). Ver StudioSynth.h.

#define TSF_IMPLEMENTATION
#define TSF_NO_STDIO
#include "tsf/tsf.h"

#include "StudioSynth.h"

#include <cstdio>
#include "VsStretcher.h"

#include <algorithm>
#include <chrono>
#include <cmath>

namespace studio {

namespace {
std::atomic<StudioRuntime*> gRuntime{nullptr};
std::mutex gInitMutex;

int64_t nowMs() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now().time_since_epoch()).count();
}

constexpr int kMaxVoices = 96;
constexpr int64_t kRetireDelayMs = 3000;   // o callback pode estar usando o ponteiro antigo neste bloco
}  // namespace

SynthFont::~SynthFont() {
    if (font) tsf_close(font);
}

StudioRuntime& StudioRuntime::init() {
    std::lock_guard<std::mutex> lock(gInitMutex);
    StudioRuntime* rt = gRuntime.load(std::memory_order_acquire);
    if (!rt) {
        rt = new StudioRuntime();   // imortal, como o AudioEngine
        gRuntime.store(rt, std::memory_order_release);
    }
    return *rt;
}

StudioRuntime* StudioRuntime::instanceIfReady() {
    return gRuntime.load(std::memory_order_acquire);
}

StudioRuntime::StudioRuntime() : mStretcher(std::make_unique<VsStretcher>()) {
    for (int c = 0; c < kChannels; ++c) {
        mChannelGain[c].store(1.0f, std::memory_order_relaxed);
        mAppliedChannelGain[c] = 1.0f;
        mMidiVolume[c] = 100 << 7;
        mMidiExpression[c] = 16383;
    }
}

// ---------------------------------------------------------------------------
// Controle
// ---------------------------------------------------------------------------

void StudioRuntime::retire(std::shared_ptr<void> obj) {
    const int64_t now = nowMs();
    mRetired.erase(std::remove_if(mRetired.begin(), mRetired.end(),
                                  [now](const Retired& r) { return now - r.atMs >= kRetireDelayMs; }),
                   mRetired.end());
    if (obj) mRetired.push_back({std::move(obj), now});
}

bool StudioRuntime::loadSoundFont(const void* data, int size) {
    if (!data || size <= 0) return false;
    return installFont(tsf_load_memory(data, size));
}

bool StudioRuntime::loadSoundFontFile(const char* path) {
    if (!path || !*path) return false;
    // Lê direto do arquivo: SoundFonts grandes (FluidR3 ~140 MB) não passam pelo heap Java
    FILE* fp = std::fopen(path, "rb");
    if (!fp) return false;
    tsf_stream stream;
    stream.data = fp;
    stream.read = [](void* data, void* ptr, unsigned int size) -> int {
        return static_cast<int>(std::fread(ptr, 1, size, static_cast<FILE*>(data)));
    };
    stream.skip = [](void* data, unsigned int count) -> int {
        return std::fseek(static_cast<FILE*>(data), static_cast<long>(count), SEEK_CUR) == 0 ? 1 : 0;
    };
    tsf* f = tsf_load(&stream);
    std::fclose(fp);
    return installFont(f);
}

bool StudioRuntime::installFont(tsf* f) {
    if (!f) return false;
    // Tudo que aloca acontece aqui, fora do callback: vozes pré-alocadas e 16 canais inicializados
    tsf_set_output(f, TSF_STEREO_INTERLEAVED, 48000, 0.0f);
    tsf_set_max_voices(f, kMaxVoices);
    tsf_channel_set_presetnumber(f, kChannels - 1, 0, 0);
    for (int c = 0; c < kChannels; ++c) {
        tsf_channel_set_presetnumber(f, c, 0, c == 9 ? 1 : 0);
    }
    auto font = std::make_shared<SynthFont>();
    font->font = f;
    publishFont(std::move(font));
    return true;
}

bool StudioRuntime::hasSoundFont() const {
    return mFont.load(std::memory_order_acquire) != nullptr;
}

void StudioRuntime::publishFont(std::shared_ptr<SynthFont> font) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    mFont.store(font.get(), std::memory_order_release);
    retire(std::move(mFontOwner));
    mFontOwner = std::move(font);
}

void StudioRuntime::publishEvents(std::shared_ptr<EventList> list) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    mEvents.store(list.get(), std::memory_order_release);
    retire(std::move(mEventsOwner));
    mEventsOwner = std::move(list);
}

void StudioRuntime::setEvents(const double* frames, const int32_t* packed, int count) {
    if (!frames || !packed || count <= 0) {
        clearEvents();
        return;
    }
    auto list = std::make_shared<EventList>();
    list->events.reserve(static_cast<size_t>(count));
    for (int i = 0; i < count; ++i) {
        const uint32_t p = static_cast<uint32_t>(packed[i]);
        Event e{};
        e.frame = frames[i];
        e.type = static_cast<uint8_t>((p >> 24) & 0xFF);
        e.channel = static_cast<uint8_t>((p >> 16) & 0x0F);
        e.d1 = static_cast<uint8_t>((p >> 8) & 0x7F);
        e.d2 = static_cast<uint8_t>(p & 0x7F);
        if (!std::isfinite(e.frame) || e.type < EV_NOTE_ON || e.type > EV_PITCH) continue;
        list->events.push_back(e);
    }
    // Ordem estável: no mesmo frame, note-off antes de note-on (notas repetidas não se cortam)
    std::stable_sort(list->events.begin(), list->events.end(), [](const Event& a, const Event& b) {
        if (a.frame != b.frame) return a.frame < b.frame;
        auto rank = [](uint8_t t) { return t == EV_NOTE_ON ? 2 : (t == EV_NOTE_OFF ? 1 : 0); };
        return rank(a.type) < rank(b.type);
    });
    publishEvents(std::move(list));
}

void StudioRuntime::clearEvents() {
    publishEvents(nullptr);
}

void StudioRuntime::setChannelGain(int channel, float gain) {
    if (channel < 0 || channel >= kChannels) return;
    mChannelGain[channel].store(std::max(0.0f, std::min(gain, 2.0f)), std::memory_order_relaxed);
}

void StudioRuntime::setSynthEnabled(bool enabled) { mSynthEnabled.store(enabled, std::memory_order_relaxed); }
void StudioRuntime::setSynthVolume(float volume) {
    mSynthVolume.store(std::max(0.0f, std::min(volume, 2.0f)), std::memory_order_relaxed);
}
void StudioRuntime::setVsGain(float gain) {
    mVsGainTarget.store(std::max(0.0f, std::min(gain, 1.0f)), std::memory_order_relaxed);
}
void StudioRuntime::setPreservePitch(bool enabled) { mPreservePitch.store(enabled, std::memory_order_relaxed); }

void StudioRuntime::setPitchSemitones(int semis) { mPitchSemis.store(clampSemis(semis), std::memory_order_relaxed); }

void StudioRuntime::armCountIn(int beats, double beatSec) {
    mCountInBeats.store(std::max(0, beats), std::memory_order_relaxed);
    mCountInBeatSec.store(std::max(0.05, std::min(beatSec, 4.0)), std::memory_order_relaxed);
    mCountInSeq.fetch_add(1, std::memory_order_release);
}

void StudioRuntime::resetToStage() {
    setSynthEnabled(false);
    setVsGain(1.0f);
    setPreservePitch(false);
    // v7.2.2: sem transposição e sem count-in pendente no Palco
    setPitchSemitones(0);
    armCountIn(0, 0.5);
    // v7.2.1: o Palco nunca toca stems — chave desligada, mistura padrão e mapas liberados (depois de 3 s)
    mStems.setEnabled(false);
    mStems.resetMix();
    mStems.clear();
}

// ---------------------------------------------------------------------------
// Thread de áudio
// ---------------------------------------------------------------------------

void StudioRuntime::beginBlock(float outputRate) {
    mOutputRate = std::max(8000.0f, outputRate);
    mBlockVsGain = mVsGainTarget.load(std::memory_order_relaxed);
    mBlockPreservePitch = mPreservePitch.load(std::memory_order_relaxed);
    mBlockSynthVolume = mSynthVolume.load(std::memory_order_relaxed);
    mBlockSynthOn = mSynthEnabled.load(std::memory_order_relaxed) &&
                    mFont.load(std::memory_order_acquire) != nullptr;
    // v7.2.2: transposição (troca = re-sincroniza o synth sem notas presas) e count-in armado pela UI
    const int semis = mPitchSemis.load(std::memory_order_relaxed);
    if (semis != mBlockSemis) {
        mBlockSemis = semis;
        mSynthValid = false;
    }
    mCountIn.setSampleRate(mOutputRate);
    const uint32_t seq = mCountInSeq.load(std::memory_order_acquire);
    if (seq != mCountInSeen) {
        mCountInSeen = seq;
        mCountIn.arm(mCountInBeats.load(std::memory_order_relaxed),
                     mCountInBeatSec.load(std::memory_order_relaxed) * mOutputRate);
        mCountInRemaining.store(mCountIn.beatsRemaining(), std::memory_order_relaxed);
    }

    // Bloco sem leitura esticada/synth = transporte parado ou outro caminho: a próxima leitura re-sincroniza
    if (!mVsPulledThisBlock) mStretcher->invalidate();
    mVsPulledThisBlock = false;
    if (!mSynthPulledThisBlock) mSynthValid = false;
    mSynthPulledThisBlock = false;
}

bool StudioRuntime::wantsStretch(float vsRate) const {
    // v7.2.2: transposição também passa pelo Signalsmith (mesmo na velocidade 100%)
    return mBlockPreservePitch && (std::fabs(vsRate - 1.0f) > 1.0e-3f || mBlockSemis != 0);
}

void StudioRuntime::pullVs(const int16_t* data, int channels, int totalFrames, double playhead, double step,
                           float& outL, float& outR, const StemBus* stems) {
    mVsPulledThisBlock = true;
    mStretcher->pull(data, channels, totalFrames, playhead, step, mOutputRate, outL, outR, stems, mBlockSemis);
}

void StudioRuntime::applyChannelVolume(tsf* f, int ch) {
    // Mesma curva do TinySoundFont para CC7×CC11, multiplicada pelo ganho do mixer do Estúdio (Solo/Mute)
    const float midi = (mMidiVolume[ch] / 16383.0f) * (mMidiExpression[ch] / 16383.0f);
    tsf_channel_set_volume(f, ch, std::pow(midi, 3.0f) * mAppliedChannelGain[ch]);
}

void StudioRuntime::synthApply(tsf* f, const Event& e) {
    const int ch = e.channel & 0x0F;
    switch (e.type) {
        case EV_NOTE_ON:
            if (mAppliedChannelGain[ch] > 0.0f) {
                // v7.2.2: synth acompanha a transposição do VS (bateria, canal 10, nunca transpõe)
                const int key = ch == 9 ? e.d1 : transposeKey(e.d1, mBlockSemis);
                tsf_channel_note_on(f, ch, key, std::max(1, static_cast<int>(e.d2)) / 127.0f);
            }
            break;
        case EV_NOTE_OFF:
            tsf_channel_note_off(f, ch, ch == 9 ? e.d1 : transposeKey(e.d1, mBlockSemis));
            break;
        case EV_PROGRAM:
            tsf_channel_set_presetnumber(f, ch, e.d1, ch == 9 ? 1 : 0);
            break;
        case EV_CONTROL:
            switch (e.d1) {
                case 7:  mMidiVolume[ch] = static_cast<uint16_t>((mMidiVolume[ch] & 0x7F) | (e.d2 << 7)); applyChannelVolume(f, ch); break;
                case 39: mMidiVolume[ch] = static_cast<uint16_t>((mMidiVolume[ch] & 0x3F80) | e.d2); applyChannelVolume(f, ch); break;
                case 11: mMidiExpression[ch] = static_cast<uint16_t>((mMidiExpression[ch] & 0x7F) | (e.d2 << 7)); applyChannelVolume(f, ch); break;
                case 43: mMidiExpression[ch] = static_cast<uint16_t>((mMidiExpression[ch] & 0x3F80) | e.d2); applyChannelVolume(f, ch); break;
                case 0: case 32: break;   // banco: o SONiVOX é GM (banco 0); evita presets inexistentes
                default: tsf_channel_midi_control(f, ch, e.d1, e.d2); break;
            }
            break;
        case EV_PITCH:
            tsf_channel_set_pitchwheel(f, ch, (e.d2 << 7) | e.d1);
            break;
        default:
            break;
    }
}

void StudioRuntime::synthChase(tsf* f, const EventList* list, double playhead) {
    // Seek/loop/troca de lista: silencia tudo e reconstrói o estado dos canais (programa, CCs, pitch)
    // aplicando tudo que veio ANTES do playhead, sem disparar notas.
    for (int c = 0; c < kChannels; ++c) {
        tsf_channel_sounds_off_all(f, c);
        tsf_channel_set_pitchwheel(f, c, 8192);
        mMidiVolume[c] = 100 << 7;
        mMidiExpression[c] = 16383;
        applyChannelVolume(f, c);
    }
    mEventCursor = 0;
    if (!list) return;
    const auto& ev = list->events;
    while (mEventCursor < ev.size() && ev[mEventCursor].frame < playhead) {
        const Event& e = ev[mEventCursor];
        if (e.type != EV_NOTE_ON && e.type != EV_NOTE_OFF) synthApply(f, e);
        ++mEventCursor;
    }
}

void StudioRuntime::synthRenderChunk(tsf* f, const EventList* list, double playhead, double step) {
    const int n = kSynthChunk;
    const double s = std::max(step, 1.0e-6);
    int pos = 0;
    while (pos < n) {
        if (list && mEventCursor < list->events.size()) {
            const Event& e = list->events[mEventCursor];
            const double posFrame = playhead + pos * s;
            if (e.frame < posFrame + 0.5 * s) {
                synthApply(f, e);
                ++mEventCursor;
                continue;
            }
            const int k = static_cast<int>(std::ceil((e.frame - playhead) / s - 0.5));
            const int until = std::max(1, std::min(k - pos, n - pos));
            tsf_render_float(f, mSynthFifo + pos * 2, until, 0);
            pos += until;
        } else {
            tsf_render_float(f, mSynthFifo + pos * 2, n - pos, 0);
            pos = n;
        }
    }
    mSynthFifoPos = 0;
    mSynthFifoLen = n;
}

void StudioRuntime::pullSynth(double playhead, double step, float& outL, float& outR) {
    outL = outR = 0.0f;
    SynthFont* font = mFont.load(std::memory_order_acquire);
    if (!font || !font->font) return;
    tsf* f = font->font;
    EventList* list = mEvents.load(std::memory_order_acquire);
    mSynthPulledThisBlock = true;

    const bool resync = !mSynthValid || font != mAudioFont || list != mAudioEvents ||
                        std::fabs(playhead - mSynthExpected) > 1.0 + step;
    if (font != mAudioFont) mSynthRendered = 0.0f;   // fonte nova: reaplica a taxa de saída
    if (mSynthRendered != mOutputRate) {
        tsf_set_output(f, TSF_STEREO_INTERLEAVED, static_cast<int>(mOutputRate), 0.0f);
        mSynthRendered = mOutputRate;
    }
    if (resync) {
        mAudioFont = font;
        mAudioEvents = list;
        synthChase(f, list, playhead);
        mSynthFifoPos = mSynthFifoLen = 0;
        mSynthValid = true;
    }
    if (mSynthFifoPos >= mSynthFifoLen) {
        // Ganhos do mixer (Solo/Mute) aplicados por pedaço de 32 amostras
        for (int c = 0; c < kChannels; ++c) {
            const float g = mChannelGain[c].load(std::memory_order_relaxed);
            if (g != mAppliedChannelGain[c]) {
                mAppliedChannelGain[c] = g;
                if (g <= 0.0f) tsf_channel_note_off_all(f, c);
                applyChannelVolume(f, c);
            }
        }
        synthRenderChunk(f, list, playhead, step);
    }
    outL = mSynthFifo[mSynthFifoPos * 2] * mBlockSynthVolume;
    outR = mSynthFifo[mSynthFifoPos * 2 + 1] * mBlockSynthVolume;
    ++mSynthFifoPos;
    mSynthExpected = playhead + step;
}

}  // namespace studio
