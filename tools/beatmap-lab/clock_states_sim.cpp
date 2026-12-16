// Auditoria ponta a ponta do AudioEngine no host (Oboe simulado): VS + mapa + Count-In + Click,
// 6/8 em colcheias, gravacao conduzida pela saida e pela entrada com latencia de interface USB.
#include "AudioEngine.h"
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <functional>
#include <string>
#include <thread>
#include <vector>
#include <cstdlib>

static constexpr double SR = 48000.0;
static int gFails = 0;
#define CHECK(cond, ...) do { if (!(cond)) { gFails++; std::printf("  FALHA: " __VA_ARGS__); std::printf("\n"); } else { std::printf("  ok: " __VA_ARGS__); std::printf("\n"); } } while (0)

struct Sim {
    AudioEngine eng;
    std::shared_ptr<oboe::AudioStream> out, in;
    int64_t W = 0, R = 0;           // quadros renderizados / lidos
    double LoutSec = 0.012;         // latencia de saida (DAC)
    double inOffsetSec = 0.0;       // quadro de entrada I captado em I/sr + inOffsetSec
    std::vector<float> outBuf;      // tudo que saiu (estereo)
    std::vector<double> playheadAtBlock;  // posicao do VS no inicio de cada bloco
    std::function<void(int64_t, int16_t*, int)> inputGen;  // gera a entrada (quadro I, buffer, n)
    int burst = 192;
    double inRate = 1.0;            // relogio da interface USB / relogio do celular (deriva)
    double inAccum = 0.0;

    void openStreams(bool withInput) {
        eng.startEngine(withInput, true);
        out = oboe::lastOpened(oboe::Direction::Output);
        out->timestampFn = [this]() {
            oboe::FrameTimestamp ts;
            ts.position = W - static_cast<int64_t>(std::llround(LoutSec * SR));
            ts.timestamp = static_cast<int64_t>(std::llround(static_cast<double>(W) / SR * 1e9));
            return oboe::ResultWithValue<oboe::FrameTimestamp>(ts);
        };
        if (withInput) attachInput();
    }
    void attachInput() {
        in = oboe::lastOpened(oboe::Direction::Input);
        if (!in) return;
        in->timestampFn = [this]() {
            oboe::FrameTimestamp ts;
            ts.position = R;
            ts.timestamp = static_cast<int64_t>(std::llround((static_cast<double>(R) / (SR * inRate) + inOffsetSec) * 1e9));
            return oboe::ResultWithValue<oboe::FrameTimestamp>(ts);
        };
    }
    void run(double sec) {
        const int64_t blocks = static_cast<int64_t>(sec * SR / burst);
        std::vector<float> ob(static_cast<size_t>(burst) * 2);
        std::vector<int16_t> ib(static_cast<size_t>(burst) * 2);
        for (int64_t b = 0; b < blocks; ++b) {
            playheadAtBlock.push_back(eng.getVsPositionSec() * SR);
            eng.onAudioReady(out.get(), ob.data(), burst);
            outBuf.insert(outBuf.end(), ob.begin(), ob.end());
            W += burst;
            if (in && in->getState() == oboe::StreamState::Started) {
                inAccum += burst * inRate;
                while (inAccum >= burst) {
                    inAccum -= burst;
                    std::fill(ib.begin(), ib.end(), 0);
                    if (inputGen) inputGen(R, ib.data(), burst);
                    eng.onAudioReady(in.get(), ib.data(), burst);
                    R += burst;
                }
            }
            if ((b % 25) == 0) eng.serviceStreamClocks();
        }
    }
};

// Inicio dos cliques no canal (0 = L, 1 = R): primeira amostra acima do limiar apos >= 25 ms de silencio
static std::vector<int64_t> onsets(const std::vector<float>& st, int ch, float thr = 0.03f) {
    std::vector<int64_t> o;
    int64_t quiet = 100000;
    for (size_t i = 0; i * 2 + ch < st.size(); ++i) {
        const float v = std::fabs(st[i * 2 + ch]);
        if (v > thr) {
            if (quiet > static_cast<int64_t>(0.025 * SR)) o.push_back(static_cast<int64_t>(i));
            quiet = 0;
        } else {
            quiet++;
        }
    }
    return o;
}
// Frequencia aproximada do bip (cruzamentos por zero nos primeiros 6 ms): 1500 = acento (Tempo 1)
static double beepHz(const std::vector<float>& st, int ch, int64_t at) {
    int zc = 0;
    const int n = static_cast<int>(0.006 * SR);
    for (int k = 1; k < n; ++k) {
        const float a = st[static_cast<size_t>(at + k - 1) * 2 + ch], b = st[static_cast<size_t>(at + k) * 2 + ch];
        if ((a <= 0 && b > 0) || (a >= 0 && b < 0)) zc++;
    }
    return zc / 2.0 / 0.006;
}

static std::vector<int16_t> synthVs(double sec, double bpm, int beatsPerBar, double firstBeat, double eighthsPerBeat = 0) {
    std::vector<int16_t> pcm(static_cast<size_t>(sec * SR) * 2, 0);
    const double p = 60.0 / bpm;
    uint32_t rnd = 1;
    for (int k = 0; ; ++k) {
        const double t = firstBeat + k * p;
        if (t >= sec - 0.3) break;
        const bool down = (k % beatsPerBar) == 0;
        const int64_t s0 = static_cast<int64_t>(t * SR);
        double ph = 0;
        for (int i = 0; i < 0.2 * SR; ++i) {
            const double tt = i / SR;
            ph += 2 * M_PI * (55 + 100 * std::exp(-tt * 30)) / SR;
            rnd = rnd * 1664525u + 1013904223u;
            const double noise = ((rnd >> 9) / 4194304.0 - 1.0);
            double v = (down ? 0.8 : 0.45) * std::sin(ph) * std::exp(-tt * 14) + 0.15 * noise * std::exp(-tt * 60);
            if (down) v += 0.25 * std::sin(2 * M_PI * (k / beatsPerBar % 2 ? 98 : 82) * tt) * std::exp(-tt * 2);
            const int16_t q = static_cast<int16_t>(std::max(-32000.0, std::min(32000.0, v * 26000)));
            const size_t idx = static_cast<size_t>(s0 + i) * 2;
            if (idx + 1 < pcm.size()) { pcm[idx] = static_cast<int16_t>(pcm[idx] + q); pcm[idx + 1] = pcm[idx]; }
        }
        if (eighthsPerBeat > 1) {
            for (int e = 1; e < eighthsPerBeat; ++e) {
                const int64_t h0 = static_cast<int64_t>((t + e * p / eighthsPerBeat) * SR);
                for (int i = 0; i < 0.03 * SR; ++i) {
                    rnd = rnd * 1664525u + 1013904223u;
                    const double v = 0.12 * ((rnd >> 9) / 4194304.0 - 1.0) * std::exp(-i / SR * 90);
                    const size_t idx = static_cast<size_t>(h0 + i) * 2;
                    if (idx + 1 < pcm.size()) { pcm[idx] = static_cast<int16_t>(pcm[idx] + v * 26000); pcm[idx + 1] = pcm[idx]; }
                }
            }
        }
    }
    return pcm;
}

static bool waitMap(AudioEngine& e, double timeoutSec = 20) {
    for (int i = 0; i < timeoutSec * 100; ++i) {
        if (e.isVsBeatMapReady() && !e.isVsBeatMapAnalysisBusy()) return true;
        std::this_thread::sleep_for(std::chrono::milliseconds(10));
    }
    return false;
}



// v7.6.2 — estados do Palco no motor completo (Oboe simulado): que relógio toca e quanto deriva em 60 s.
// A/B/C/D são os casos da auditoria de 14/12 (S25: Kamelot abria em 85 com o mapa de 169,994 carregado).
static std::string straightMap(int frames, double bpm, double t0, int beats, int lockMode) {
    std::string b = "[", bi = "[", bn = "[";
    const double p = 60.0 / bpm;
    for (int k = 0; k < beats; ++k) {
        char t[48]; std::snprintf(t, sizeof t, "%s%lld", k ? "," : "", (long long) std::llround((t0 + k * p) * SR)); b += t;
        std::snprintf(t, sizeof t, "%s%d", k ? "," : "", k % 4 + 1); bi += t;
        std::snprintf(t, sizeof t, "%s%d", k ? "," : "", k / 4 + 1); bn += t;
    }
    char h[640];
    std::snprintf(h, sizeof h, "{\"schema\":\"stagereaper.beatmap\",\"version\":5,\"sampleRate\":48000,\"trackFrames\":%d,\"source\":\"auto\","
        "\"primaryBpm\":%.4f,\"firstBeatSample\":%lld,\"primaryTimeSigNumerator\":4,\"primaryTimeSigDenominator\":4,\"lockMode\":%d,"
        "\"isUserVerified\":false,\"rhythmicConfidenceHigh\":true,\"downbeatSample\":%lld,", frames, bpm, (long long) std::llround(t0 * SR), lockMode,
        (long long) std::llround(t0 * SR));
    return std::string(h) + "\"beatFrames\":" + b + "],\"beatInBars\":" + bi + "],\"barNumbers\":" + bn + "]}";
}
struct Out { double bpm; double driftEndMs; };
static Out runState(double mapBpm, int lockMode, float engineBpm, bool manual, double secs) {
    Sim s; s.openStreams(false);
    const double t0 = 0.379; const int beats = static_cast<int>((secs + 5) * mapBpm / 60.0);
    std::vector<int16_t> vs(static_cast<size_t>((secs + 8) * SR) * 2, 0);
    s.eng.loadVsTrack(vs.data(), static_cast<int>(vs.size() / 2), 2); waitMap(s.eng);
    s.eng.importVsBeatMapJson(straightMap(static_cast<int>(vs.size() / 2), mapBpm, t0, beats, lockMode));
    s.eng.setAutoSyncBpmEnabled(false);                       // padrão do app ao abrir
    if (manual) s.eng.setManualBpm(engineBpm); else s.eng.setBpm(engineBpm);
    s.eng.setClickRouting(AudioEngine::ROUTE_L); s.eng.setVsRouting(AudioEngine::ROUTE_MUTE);
    s.eng.seekVs(0.0f); s.eng.setVsPlaying(true); s.eng.setMetronomePlaying(true);
    s.run(secs);
    auto clk = onsets(s.outBuf, 0, 0.02f);
    std::vector<double> t; for (auto c : clk) t.push_back(s.playheadAtBlock[static_cast<size_t>(c / s.burst)] + (c % s.burst));
    Out o{0, 0};
    if (t.size() > 2) o.bpm = 60.0 * (t.size() - 1) / ((t.back() - t.front()) / SR);
    const double p = 60.0 / mapBpm * SR;
    if (!t.empty()) { const double k = std::round((t.back() / SR - t0) * mapBpm / 60.0); o.driftEndMs = (t.back() - (t0 * SR + k * p)) / SR * 1000.0; }
    return o;
}
int main() {
    struct C { const char* name; double map; int lock; float bpm; bool manual; double expBpm; double maxDrift; };
    C cs[] = {
        {"A  Kamelot: musica com 85 salvo -> v7.6.2 envia o mapa (StageTempoResolve)", 169.994, 0, 169.994f, false, 169.994, 1.0},
        {"B  depois de Cravar / Ajuste fino (forceBpm): setManualBpm(169,994)", 169.994, 0, 169.994f, true, 169.994, 1.0},
        {"C  BPM 170 (inteiro) x mapa 169,994", 169.994, 0, 170.0f, false, 169.994, 1.0},
        {"D  BPM 170 (inteiro) x mapa variavel 169,84 (antes: Relogio 3, -55,8 ms/min)", 169.84, 1, 170.0f, false, 169.84, 1.0},
        {"K  Kiss: BPM 121 (inteiro) x mapa 121,39", 121.39, 1, 121.0f, false, 121.39, 1.0},
        {"+1 troca intencional: 170,994 x 169,994 (Relogio 3, segue o BPM manual)", 169.994, 0, 170.994f, true, 170.994, 1e9},
    };
    for (auto& c : cs) {
        Out o = runState(c.map, c.lock, c.bpm, c.manual, 60.0);
        std::printf("%-80s %7.3f BPM | desvio x mapa em 60 s %+7.1f ms\n", c.name, o.bpm, o.driftEndMs);
        CHECK(std::fabs(o.bpm - c.expBpm) < 0.05, "%s: %.3f BPM (esperado %.3f)", c.name, o.bpm, c.expBpm);
        if (c.maxDrift < 1e6) CHECK(std::fabs(o.driftEndMs) <= c.maxDrift, "%s: deriva %.1f ms", c.name, o.driftEndMs);
    }
    std::printf(gFails ? "clock_states_sim: %d FALHA(S)\n" : "clock_states_sim: OK\n", gFails);
    return gFails ? 1 : 0;
}
