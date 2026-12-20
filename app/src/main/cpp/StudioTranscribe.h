// v7.0 Estúdio — Etapa 7.4: núcleo DSP da transcrição offline (sem dependências do Android).
//
//  • Leitura em blocos do vs_cache (PCM s16le estéreo 48 kHz) e Mid/Side.
//  • Reamostragem polifásica (48 k → 22,05 k para o Basic Pitch, 48 k → 44,1 k para o Demucs).
//  • Pós-processamento do Basic Pitch idêntico ao basic_pitch/note_creation.py (Apache-2.0, Spotify),
//    com o "truque melodia" em O(n log n) por fila de prioridade (mesma ordem de desempate do numpy).
//  • Bateria: HPSS por mediana + fluxo espectral por banda (bumbo/caixa/chimbal/prato).
//  • Cifras: cromagrama das ativações do Basic Pitch por batida do .beatmap + Viterbi.
//  • Alinhamento de stems por correlação cruzada de envelope.
//  • Demucs v4 (HTDemucs) com STFT/iSTFT fora da rede (mesmas convenções do torch.stft/istft),
//    janelas de 7,8 s com 25% de sobreposição e soma ponderada triangular, como demucs/apply.py.
//
// Tudo roda fora do callback de áudio (thread de trabalho do Estúdio).
#pragma once

#include <complex>
#include <cstdio>
#include <cstdint>
#include <string>
#include <vector>

namespace stagereaper {
namespace tx {

// --------------------------------------------------------------------------------------------
// FFT complexa radix-2 (tamanhos potência de 2)
// --------------------------------------------------------------------------------------------
class Fft {
public:
    explicit Fft(int n);
    int size() const { return n_; }
    /** In-place. inverse=true NÃO divide por n. */
    void transform(std::complex<float>* data, bool inverse) const;

private:
    int n_;
    std::vector<int> rev_;
    std::vector<std::complex<float>> tw_;
};

// --------------------------------------------------------------------------------------------
// Reamostragem racional (sinc janelado por Kaiser), offline
// --------------------------------------------------------------------------------------------
class Resampler {
public:
    Resampler(int inRate, int outRate, int zeroCrossings = 16);
    std::vector<float> process(const float* in, size_t n) const;
    size_t outputLength(size_t n) const;

private:
    int up_ = 1;
    int down_ = 1;
    int half_ = 1;  // amostras de entrada de cada lado
    std::vector<float> table_;  // up_ fases × (2*half_) coeficientes
};

// --------------------------------------------------------------------------------------------
// Leitura do vs_cache / PCM s16le intercalado
// --------------------------------------------------------------------------------------------
struct StereoPcm {
    std::vector<float> left;
    std::vector<float> right;
    int sampleRate = 48000;
    size_t frames() const { return left.size(); }
};

/** Lê PCM s16le (1 ou 2 canais) em blocos de 1 MB. Retorna false em erro. */
bool readPcmS16(const std::string& path, int channels, StereoPcm& out);

/** Mono 22,05 kHz do Mid ((L+R)/2) e do Side ((L-R)/2). */
void midSide22k(const StereoPcm& pcm, std::vector<float>& mid, std::vector<float>& side);

bool writeF32(const std::string& path, const std::vector<float>& data);
bool readF32(const std::string& path, std::vector<float>& out);

// --------------------------------------------------------------------------------------------
// Basic Pitch — pós-processamento (frames a 22050/256 Hz, 88 teclas a partir de A0)
// --------------------------------------------------------------------------------------------
struct NoteEvent {
    float startSec;
    float endSec;
    int midi;
    float amplitude;
};

struct BasicPitchParams {
    float onsetThreshold = 0.5f;
    float frameThreshold = 0.3f;
    int minNoteFrames = 11;
    int minMidi = 0;    // 0 = sem limite
    int maxMidi = 127;  // 127 = sem limite
    bool inferOnsets = true;
    bool melodiaTrick = true;
    int energyTolerance = 11;
};

/** Tempo (s) do frame [i] da saída "desembrulhada" do Basic Pitch (model_frames_to_time). */
double basicPitchFrameTime(int frame);

/** note/onset: [nFrames × 88] (cópias — são modificadas). */
std::vector<NoteEvent> basicPitchNotes(std::vector<float> note, std::vector<float> onset, int nFrames,
                                       const BasicPitchParams& params);

/**
 * Ataques de um stem ISOLADO (fluxo espectral log de banda larga, limiar = k × mediana móvel de 0,5 s).
 * Usado para re-articular notas repetidas (palhetada abafada em semicolcheia) que o Basic Pitch funde
 * numa nota longa: na bancada, +3 pontos de F1 no stem de guitarra.
 */
std::vector<float> onsetTimes(const std::vector<float>& mono22k, float k = 2.0f, float minGapSec = 0.07f);

/**
 * Remove harmônicos fantasmas (oitava, 12ª, 2 oitavas, 17ª, 19ª acima de uma nota que soa junto): a distorção
 * da guitarra gera parciais fortes que o Basic Pitch marca como notas. Remove a nota alta quando ela se sobrepõe
 * em ≥ 50% a uma nota grave e não é mais forte que ela (ratio 1,0 — conservador). Bancada: +0,6 ponto de F1 exato e
 * +2 de precisão contra o .gp3 do Kiss; em músicas sem gabarito a fidelidade de croma cai ~2 pontos, por isso não
 * se usa um limiar mais agressivo.
 */
std::vector<NoteEvent> suppressHarmonics(const std::vector<NoteEvent>& notes, float ratio = 1.0f);

/** Mantém só a nota mais forte (ou mais grave) por instante: baixo e voz são monofônicos. */
std::vector<NoteEvent> monophonic(const std::vector<NoteEvent>& notes, bool preferLowest);

// --------------------------------------------------------------------------------------------
// Beat This! (CPJKU, MIT) — entrada da rede: log(1 + 1000·mel), torchaudio MelSpectrogram(n_fft 1024, hop 441,
// 128 mels "slaney" de 30 Hz a 11 kHz, magnitude, centrado com reflexão, normalized="frame_length"), 50 quadros/s.
// --------------------------------------------------------------------------------------------
std::vector<float> beatThisMel(const std::vector<float>& mono22k, int* frames);

/** Pós-processamento "minimal" do Beat This!: máximo local em ±3 quadros com logit > 0 (tempos em s). */
std::vector<double> beatThisPeaks(const std::vector<float>& logits, double fps = 50.0);

// --------------------------------------------------------------------------------------------
// Cifras por batida
// --------------------------------------------------------------------------------------------
struct ChordBeat {
    int root = -1;     // 0 = C ... 11 = B; -1 = sem acorde (N.C.)
    int quality = 0;   // 0 = power chord (5), 1 = maior, 2 = menor
};

/**
 * @param note       ativações do Basic Pitch [nFrames × 88]
 * @param beatSec    início de cada batida (s) na linha do tempo do áudio analisado
 */
std::vector<ChordBeat> chordsPerBeat(const std::vector<float>& note, int nFrames, const std::vector<double>& beatSec,
                                     float changePenalty = 0.5f, float bassWeight = 0.5f);

// --------------------------------------------------------------------------------------------
// Bateria
// --------------------------------------------------------------------------------------------
enum DrumPiece : int { KICK = 36, SNARE = 38, HIHAT = 42, CRASH = 49 };

struct DrumHit {
    float timeSec;
    int gmKey;
    float velocity;  // 0..1
};

struct DrumParams {
    bool isolatedStem = false;  // stem de bateria (limiares mais baixos) × mixagem (HPSS mais agressivo)
    float sensitivity = 1.0f;   // > 1 = mais sensível
};

std::vector<DrumHit> detectDrums(const std::vector<float>& mono22k, const DrumParams& params);

// --------------------------------------------------------------------------------------------
// Bateria neural — ADTOF Frame_RNN (Zehren et al.; porte PyTorch xavriley/ADTOF-pytorch, pesos CC BY-NC-SA 4.0)
// Front-end idêntico ao do treino: 44,1 kHz, 100 fps (hop 441), janela Hann simétrica de 2048 com zeros nas bordas,
// |STFT| (1024 bins) → banco logarítmico do madmom (12 bandas/oitava, 20 Hz–20 kHz, 84 filtros normalizados) → log10(1+x).
// --------------------------------------------------------------------------------------------
// --------------------------------------------------------------------------------------------
// v6.1 — HPSS (Fitzgerald): parte harmônica do stem antes do Basic Pitch (guitarra/teclado). Mediana de 17 quadros
// no tempo e 17 bins na frequência, máscara suave (potência 2), STFT 2048/512 Hann. Em blocos de 512 quadros
// (memória constante). Bancada oficial: guitarra do Kiss F1 0,229 → 0,266; teclado do Spring 0,230 → 0,259.
// --------------------------------------------------------------------------------------------
std::vector<float> hpssHarmonic(const std::vector<float>& mono, int nfft = 2048, int hop = 512, int kTime = 17, int kFreq = 17);

// --------------------------------------------------------------------------------------------
// v6.1 — Linha monofônica a partir de f0 neural (PESTO, 10 ms): mediana (vibrato), Viterbi em semitons com custo de
// troca (portamento não picota), duração mínima e fusão de notas iguais separadas por respiros curtos.
// --------------------------------------------------------------------------------------------
struct F0NoteParams {
    float threshold = 0.4f;     // confiança mínima do quadro
    int minMidi = 40;
    int maxMidi = 84;
    float minDurSec = 0.12f;
    float mergeGapSec = 0.08f;
    int median = 15;            // quadros
    float sigma = 0.5f;         // semitons
    float change = 6.0f;        // custo de trocar de nota
    float onOff = 3.0f;         // custo de entrar/sair do silêncio
    bool octaveLock = false;    // baixo: puxa saltos de ~oitava de volta para a linha
    // v7.3 (PESTO calibrado, voz): trechos curtos (< N quadros) a ~±12 semitons da linha (mediana de ±0,5 s) voltam
    // para a oitava da linha. 0 = desligado. Bancada (Kiss, stem de voz × melodia do karaokê): F1 0,118 → 0,122,
    // precisão de altura por quadro 0,210 → 0,233; melodia instrumental do Spring sem mudança.
    int antiOctaveFrames = 0;
};
std::vector<NoteEvent> f0Notes(const std::vector<float>& hz, const std::vector<float>& conf, const F0NoteParams& p,
                               double frameSec = 0.01, double offsetSec = 0.005);

// v7.3 (PESTO calibrado): passa-banda vocal sem fase (Butterworth 2ª ordem passa-altas `lo` + passa-baixas `hi`, ida e
// volta) aplicado ao stem de VOZ antes do PESTO. Bancada (Kiss): F1 0,122 → 0,129 junto com o anti-oitava.
// Não vale para a melodia instrumental (Spring 0,338 → 0,330): só stem de voz isolado.
std::vector<float> vocalBandpass(const std::vector<float>& x, int sampleRate, float lo = 85.f, float hi = 1100.f);

// v7.3 (RMVPE Pro, opcional): mel 128 HTK do RMVPE (16 kHz, n_fft 1024, salto 160, 30–8000 Hz, norma Slaney,
// log(max(x, 1e-5))), em [128][quadros] (layout da entrada [1, 128, T] do modelo). `frames` recebe T.
std::vector<float> rmvpeMel(const std::vector<float>& x16, int* frames);
// Saliência [T][360] (20 cents por bin a partir de 32,70 Hz) → f0 em Hz e confiança (máximo da saliência) por quadro,
// média ponderada de 9 bins em torno do máximo (decodificação do RVC).
void rmvpeDecode(const float* sal, int frames, float* hz, float* conf);

/** v6.1: portão de vazamento — 1 para cada nota [início, fim) cujo stem soa ≥ ratio × o VS completo nos primeiros
 *  `winSec` da nota; 0 quando o trecho é só vazamento do separador (pista sem o instrumento). Mesma taxa de amostragem. */
std::vector<uint8_t> leakGate(const std::vector<float>& stem, const std::vector<float>& mix, int sampleRate,
                              const std::vector<float>& startEnd, float ratio = 0.1f, float winSec = 0.5f);

// --------------------------------------------------------------------------------------------
// v6.2 — MuScriptor (Kyutai × Mirelo): log-mel de um bloco de 5 s a 16 kHz, idêntico ao condicionador do original
// (STFT 2048 / salto 160, Hann periódica, borda espelhada, |X|, 512 bandas mel HTK 0–8 kHz sem normalização,
// ln(x + 1e-6)). Saída [501 × 512]; a última linha é zerada depois, dentro do cond.onnx, como faz a máscara original.
// --------------------------------------------------------------------------------------------
constexpr int kMuMelBins = 512;
std::vector<float> muscriptorMel(const std::vector<float>& chunk16k, int* frames);

// v6.5: front-end do Transkun V2 (piano). Áudio mono 44,1 kHz → [quadros × 229 × 6] (log-mel de 6 janelas de 4096,
// salto 1024, meia janela de preenchimento à esquerda, quadros normalizados por média/desvio; mel = |rfft ortho|² ×
// freq2mels; saída log10(mel + 1e-5)/5 + 1). Conferido com o fixture ref3b do pacote (|Δ| máx 1e-5).
// [freq2mels]: [2049 × 229]; [windows]: [6 × 4096].
std::vector<float> transkunFeatures(const std::vector<float>& x44k, const std::vector<float>& freq2mels,
                                    const std::vector<float>& windows, int* framesOut);

constexpr int kAdtofBins = 84;
constexpr int kAdtofClasses = 5;  // bumbo, caixa, tons, chimbal, pratos
std::vector<float> adtofSpec(const std::vector<float>& mono44k, int* frames);
/** Picos (NotePeakPicking do madmom: média 100/10 ms, máximo 20/10 ms) + GM canal 10 (36, 38, 47, 42, 49),
 *  período refratário por peça e limite de polifonia (4 membros) em grupos de 30 ms. [act] = frames × 5 sigmoides. */
std::vector<DrumHit> adtofPeaks(const std::vector<float>& act, int frames, float sensitivity = 1.0f,
                                float refractorySec = 0.05f, int maxPolyphony = 4);
// v6.3: velocity MIDI real (45–127) pelo pico RMS (sub-janelas de 5 ms, de −10 a +40 ms do golpe) no áudio da
// bateria, normalizado por peça (o percentil 95 de cada peça vira 127; 30 dB abaixo dele vira 45). Não muda nenhum golpe.
std::vector<int> drumVelocities(const std::vector<float>& mono, const std::vector<float>& timesSec,
                                const std::vector<int>& keys, int sampleRate = 44100);

// --------------------------------------------------------------------------------------------
// Alinhamento (correlação cruzada de envelopes a 1 kHz). Positivo = [b] atrasado em relação a [a].
// --------------------------------------------------------------------------------------------
double alignOffsetSec(const std::vector<float>& a22k, const std::vector<float>& b22k, double maxLagSec,
                      double* confidence);

// --------------------------------------------------------------------------------------------
// Demucs v4 (HTDemucs) — STFT fora da rede
// --------------------------------------------------------------------------------------------
namespace demucs {
constexpr int kSampleRate = 44100;
constexpr int kSegment = 343980;  // 7,8 s (Fraction(39, 5) × 44100)
constexpr int kNfft = 4096;
constexpr int kHop = 1024;
constexpr int kBins = 2048;
constexpr int kFrames = 336;  // ceil(kSegment / kHop)
constexpr int kStride = 257985;  // int(0.75 × kSegment) — overlap 0,25 (padrão do separate.py)
constexpr int kStrideHalf = 171990;  // V7.5 (S25): overlap 0,5 no HD (≈1,5× as janelas, costuras mais suaves)

/** torch.stft(normalized, center, reflect, hann periódica) recortado como standalone_spec → CaC [4 × 2048 × 336]. */
void spec(const float* left, const float* right, int length, float* outCac);
/** standalone_ispec para um canal: entrada real/imag [2048 × 336] cada → [length] amostras. */
void ispec(const float* re, const float* im, int length, float* out);
}  // namespace demucs

/**
 * Separação em fontes, janela a janela. O Kotlin roda a sessão ONNX; este objeto prepara as entradas e
 * acumula as saídas. Saída final: mono 22,05 kHz por fonte (para o Basic Pitch / detector de bateria).
 */
class DemucsJob {
public:
    /** [stride] = passo entre janelas (kStride = overlap 0,25; kStrideHalf = overlap 0,5). */
    DemucsJob(StereoPcm&& mix44k, int sources, int stride = demucs::kStride);

    int segmentCount() const { return static_cast<int>(offsets_.size()); }
    int sources() const { return sources_; }

    /** mix [2 × kSegment] e spec CaC [4 × kBins × kFrames] da janela [k]. */
    void prepare(int k, float* mixOut, float* specOut, bool swapLR = false) const;
    /**
     * specOut [S × 4 × kBins × kFrames], waveOut [S × 2 × kSegment]. V7.5 "HD Ultra": a mesma janela pode ser consumida
     * 2× (normal e com L/R invertidos, [swapLR] desinverte a saída); os pesos somados fazem a média. Só a passada
     * [finalPass] da última janela grava o fim da música.
     */
    void consume(int k, const float* specIn, const float* waveIn, bool swapLR = false, bool finalPass = true);
    /** Fonte [s] em mono 22,05 kHz (válido depois de consumir todas as janelas). */
    std::vector<float> sourceMono22k(int s) const;
    /** Fonte [s] em mono 44,1 kHz, banda cheia (bateria neural: pratos/chimbal acima de 11 kHz). */
    std::vector<float> sourceMono44k(int s) const;
    /**
     * v7.2.1: além da saída mono de sempre, grava cada fonte em ESTÉREO 44,1 kHz s16le em [paths] (uma por fonte),
     * em fluxo, à medida que cada trecho fica definitivo (sem guardar a música inteira em estéreo na RAM).
     * Chamar antes da 1ª janela. A saída mono (transcrição) não muda.
     */
    bool setStereoSink(const std::vector<std::string>& paths);
    /** Fecha os arquivos estéreo (true = todos gravados sem erro). */
    bool closeStereoSink();

private:
    StereoPcm mix_;
    int sources_;
    float mean_ = 0.f;
    float std_ = 1.f;
    std::vector<int> offsets_;
    std::vector<float> weight_;
    // Janela deslizante de acumulação (só kSegment amostras): o que fica antes da janela k já é definitivo
    std::vector<std::vector<float>> win_;  // [S] mono 44,1 kHz ponderado
    std::vector<float> winWeight_;
    int winStart_ = 0;
    // Resultado definitivo em 16 bits (mono 44,1 kHz) — 6 fontes × 4 min ≈ 130 MB
    std::vector<std::vector<int16_t>> final_;
    std::vector<float> scratch_;
    // v7.2.1: saída estéreo em fluxo (vazia = desligada)
    std::vector<std::vector<float>> winL_, winR_;
    std::vector<std::FILE*> sink_;
    std::vector<int16_t> sinkBuf_;
    bool sinkOk_ = true;

    void flushUntil(int pos);

public:
    ~DemucsJob();
    DemucsJob(const DemucsJob&) = delete;
    DemucsJob& operator=(const DemucsJob&) = delete;
};

/**
 * v7.2.1 — stems de REPRODUÇÃO do mixer do Estúdio a partir da saída estéreo 44,1 kHz do Demucs.
 * Cada fonte vira s16le estéreo 48 kHz com exatamente os quadros do VS ([vsPath], s16le estéreo 48 kHz);
 * a fonte [otherIdx] ("Outros") é escrita como VS − soma das demais, então a soma de todas é o VS amostra por amostra.
 * [in44] e [out48] têm uma entrada por fonte (in44[otherIdx] não é lido). Devolve o nº de amostras saturadas
 * em "Outros" (≥ 0) ou −1 em erro. Uma fonte por vez na memória; o resíduo é feito em blocos.
 */
int64_t buildPlaybackStems(const std::vector<std::string>& in44, const std::string& vsPath,
                           const std::vector<std::string>& out48, int otherIdx);

}  // namespace tx
}  // namespace stagereaper
