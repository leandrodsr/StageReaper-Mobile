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


// v7.6 — Virada Composta AUDÍVEL no motor completo (Oboe simulado): mapa 4/4 de 146 BPM com 12/8 nos c. 79–107
// (como Nothing Ever Dies). Mede no canal do clique: acento duplo (2000 + 2600 Hz) no Tempo 1 dos c. 79 e 108,
// tercinas (3 cliques por pulso) com Sub 2x no trecho e 2 por pulso fora, pulso contínuo na fronteira (sem salto).
static std::string mapJson(int frames, double p, int bars) {
    std::string b = "[", bn = "[", bi = "[", tn = "[", td = "[", ls = "[";
    for (int k = 0; k < bars * 4; ++k) {
        const int bar = k / 4 + 1; const bool c = bar >= 79 && bar <= 107;
        char tmp[64]; std::snprintf(tmp, sizeof tmp, "%s%lld", k ? "," : "", (long long) std::llround((0.38 + k * p) * SR)); b += tmp;
        std::snprintf(tmp, sizeof tmp, "%s%d", k ? "," : "", bar); bn += tmp;
        std::snprintf(tmp, sizeof tmp, "%s%d", k ? "," : "", k % 4 + 1); bi += tmp;
        std::snprintf(tmp, sizeof tmp, "%s%d", k ? "," : "", c ? 12 : 4); tn += tmp;
        std::snprintf(tmp, sizeof tmp, "%s%d", k ? "," : "", c ? 8 : 4); td += tmp;
        std::snprintf(tmp, sizeof tmp, "%s%d", k ? "," : "", c ? 3 : 1); ls += tmp;
    }
    char hdr[512];
    std::snprintf(hdr, sizeof hdr, "{\"schema\":\"stagereaper.beatmap\",\"version\":5,\"sampleRate\":48000,\"trackFrames\":%d,"
        "\"source\":\"auto\",\"primaryBpm\":146.0,\"firstBeatSample\":%lld,\"primaryTimeSigNumerator\":4,\"primaryTimeSigDenominator\":4,"
        "\"lockMode\":1,\"compoundSixEightFeel\":0,\"isUserVerified\":false,\"hasMeterChanges\":true,\"rhythmicConfidenceHigh\":true,"
        "\"downbeatSample\":%lld,", frames, (long long) std::llround(0.38 * SR), (long long) std::llround(0.38 * SR));
    return std::string(hdr) + "\"beatFrames\":" + b + "],\"barNumbers\":" + bn + "],\"beatInBars\":" + bi + "],\"timeSigNumerators\":" + tn +
        "],\"timeSigDenominators\":" + td + "],\"localSubdivisions\":" + ls + "]}";
}

struct Res { int preBar = -1; int preCues = 0; int turnBars[8] = {0}; int turns = 0; int ticksIn = 0, ticksOut = 0; double worstMs = 0; int beatsIn = 0, beatsOut = 0; double dblGapMs = 0; };

static Res runCase(bool turnOn, int sub, bool manual44) {
    Sim s; s.openStreams(false);
    const double p = 60.0 / 146.0; const int bars = 120; const double sec = 0.38 + bars * 4 * p + 1.0;
    std::vector<int16_t> vs(static_cast<size_t>(sec * SR) * 2, 0);
    s.eng.loadVsTrack(vs.data(), static_cast<int>(vs.size() / 2), 2);
    waitMap(s.eng);
    const bool ok = s.eng.importVsBeatMapJson(mapJson(static_cast<int>(vs.size() / 2), p, bars));
    if (!ok) std::printf("  import falhou\n");
    s.eng.setCompoundTurnEnabled(turnOn);
    if (manual44) s.eng.setManualTimeSignature(4, 4);
    if (sub > 1) s.eng.setManualSubdivision(sub);
    s.eng.setAutoSyncBpmEnabled(true);
    s.eng.setClickRouting(AudioEngine::ROUTE_L);
    s.eng.setVsRouting(AudioEngine::ROUTE_MUTE);
    const double t0 = 0.38 + (75 - 1) * 4 * p - 0.05;            // c. 75 → c. 112
    s.eng.seekVs(static_cast<float>(t0));
    s.eng.setVsPlaying(true);
    s.eng.setMetronomePlaying(true);
    s.run(38 * 4 * p + 0.2);
    Res r;
    auto clk = onsets(s.outBuf, 0, 0.02f);
    int64_t lastTurn = -1000000;
    for (size_t i = 0; i < clk.size(); ++i) {
        const int64_t c = clk[i];
        if (c - lastTurn < static_cast<int64_t>(0.1 * SR)) {   // 2º golpe do acento duplo
            r.dblGapMs = (c - lastTurn) / SR * 1000.0;
            continue;
        }
        if (i > 0 && c - clk[i - 1] < static_cast<int64_t>(0.09 * SR) && c - clk[i - 1] > static_cast<int64_t>(0.05 * SR) &&
            beepHz(s.outBuf, 0, c) > 2300) {                     // v7.6.1: "tic" do aviso prévio, 70 ms depois do Tempo 1
            const double vp = s.playheadAtBlock[static_cast<size_t>(clk[i - 1] / s.burst)] + (clk[i - 1] % s.burst);
            r.preBar = static_cast<int>(std::floor(((vp / SR - 0.38) / p) / 4)) + 1; r.preCues++;
            continue;
        }
        const double vsPos = s.playheadAtBlock[static_cast<size_t>(c / s.burst)] + (c % s.burst);
        const double beat = (vsPos / SR - 0.38) / p;           // batida contínua da grade
        const int bar = static_cast<int>(std::floor(beat / 4)) + 1;
        const double frac = beat - std::floor(beat + 1e-6);
        const bool in = bar >= 79 && bar <= 107;
        if (in) r.ticksIn++; else r.ticksOut++;
        const double nearest = std::round(beat * 6) / 6;          // grade comum de colcheias/tercinas
        r.worstMs = std::max(r.worstMs, std::fabs(beat - nearest) * p * 1000.0);
        if (frac < 0.02 || frac > 0.98) { if (in) r.beatsIn++; else r.beatsOut++; }
        const double hz = beepHz(s.outBuf, 0, c);
        if (hz > 1800 && r.turns < 8) { r.turnBars[r.turns++] = bar; lastTurn = c; }
    }
    return r;
}

int main() {
    // As 2 cases principais + OFF + Compasso 4/4 no botão
    struct C { const char* name; bool on; int sub; bool m44; } cs[] = {
        {"ON  Sub 2x", true, 2, false}, {"ON  Sub 1x", true, 1, false}, {"ON  Sub 2x + Compasso 4/4 no botao", true, 2, true}, {"OFF Sub 2x", false, 2, false}};
    for (auto& c : cs) {
        Res r = runCase(c.on, c.sub, c.m44);
        std::printf("[%s] aviso previo=%d (c. %d) viradas=%d (c.", c.name, r.preCues, r.preBar, r.turns);
        for (int i = 0; i < r.turns; ++i) std::printf(" %d", r.turnBars[i]);
        std::printf(") eco=%.0f ms | tiques no 12/8=%d (pulsos %d) fora=%d (pulsos %d) | desvio max %.2f ms\n",
                    r.dblGapMs, r.ticksIn, r.beatsIn, r.ticksOut, r.beatsOut, r.worstMs);
        const int inBars = 29, outBars = 9;
        if (c.on) {
            CHECK(r.turns >= 2 && r.turnBars[0] == 79 && r.turnBars[1] == 108, "virada no c. 79 e no c. 108");
            CHECK(r.preCues == 1 && r.preBar == 78, "aviso previo so no c. 78 (%d, c. %d)", r.preCues, r.preBar);
            CHECK(r.dblGapMs > 50 && r.dblGapMs < 90, "acento duplo (%.0f ms)", r.dblGapMs);
            CHECK(r.ticksIn == inBars * 4 * (c.sub > 1 ? 3 : 1), "%d tiques no 12/8 (esperado %d)", r.ticksIn, inBars * 4 * (c.sub > 1 ? 3 : 1));
        } else {
            CHECK(r.turns == 0 && r.preCues == 0, "OFF sem virada nem aviso");
            CHECK(r.ticksIn == inBars * 4 * c.sub, "OFF: %d tiques no trecho (4/4 Sub %d)", r.ticksIn, c.sub);
        }
        CHECK(r.beatsIn == inBars * 4, "4 pulsos por compasso no 12/8 (%d)", r.beatsIn);
        CHECK(r.ticksOut >= outBars * 4 * c.sub - 2, "fora do trecho: %d tiques", r.ticksOut);
        CHECK(r.worstMs <= 1.0, "pulso e tercinas na grade (%.2f ms)", r.worstMs);
    }
    std::printf(gFails ? "virada_sim: %d FALHA(S)\n" : "virada_sim: OK\n", gFails);
    return gFails ? 1 : 0;
}
