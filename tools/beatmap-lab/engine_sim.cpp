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

int main() {
    // ---------------------------------------------------------------- 1) VS 4/4 + Auto-Sync + Click
    {
        std::printf("[1] VS 4/4 120 BPM, Auto-Sync, Click alinhado ao VS (L=click, R=VS)\n");
        Sim s;
        s.openStreams(false);
        auto vs = synthVs(40, 120, 4, 1.0);
        s.eng.loadVsTrack(vs.data(), static_cast<int>(vs.size() / 2), 2);
        CHECK(waitMap(s.eng), "mapa pronto");
        s.eng.setAutoSyncBpmEnabled(true);
        s.eng.setClickRouting(AudioEngine::ROUTE_L);
        s.eng.setVsRouting(AudioEngine::ROUTE_R);
        s.eng.setVsPlaying(true);
        s.eng.setMetronomePlaying(true);
        s.run(12);
        auto clk = onsets(s.outBuf, 0);
        double worst = 0; int accents = 0, accentOk = 0;
        for (int64_t c : clk) {
            const double vsPos = s.playheadAtBlock[static_cast<size_t>(c / s.burst)] + (c % s.burst);
            const double rel = (vsPos - 1.0 * SR) / (0.5 * SR);
            const double err = (rel - std::round(rel)) * 0.5 * 1000.0;
            worst = std::max(worst, std::fabs(err));
            if (beepHz(s.outBuf, 0, c) > 1250) { accents++; if (static_cast<long>(std::lround(rel)) % 4 == 0) accentOk++; else std::printf("    acento fora: rel=%.2f vs=%.3fs\n", rel, vsPos / SR); }
        }
        CHECK(clk.size() >= 20, "%zu cliques", clk.size());
        CHECK(worst <= 1.0, "erro max clique x VS %.3f ms", worst);
        CHECK(accents > 0 && accentOk == accents, "acentos no Tempo 1: %d/%d", accentOk, accents);
        CHECK(std::fabs(s.eng.getBpm() - 120.0f) < 0.05f, "BPM %.2f", s.eng.getBpm());
    }
    // ---------------------------------------------------------------- 2) Count-In 1 compasso -> Tempo 1
    {
        std::printf("[2] Count-In (1 compasso) termina exatamente no Tempo 1 do VS\n");
        Sim s;
        s.openStreams(false);
        auto vs = synthVs(30, 100, 4, 0.30);
        s.eng.loadVsTrack(vs.data(), static_cast<int>(vs.size() / 2), 2);
        CHECK(waitMap(s.eng), "mapa pronto");
        s.eng.setAutoSyncBpmEnabled(true);
        s.eng.setClickRouting(AudioEngine::ROUTE_L);
        s.eng.setVsRouting(AudioEngine::ROUTE_MUTE);
        s.eng.startCountIn(1, true, true);
        s.run(6);
        auto clk = onsets(s.outBuf, 0);
        CHECK(clk.size() >= 6, "%zu cliques", clk.size());
        // 4 cliques de contagem + o 1 do VS: intervalos iguais ao periodo (0.6 s)
        double worst = 0;
        for (size_t i = 1; i < std::min<size_t>(clk.size(), 6); ++i) {
            worst = std::max(worst, std::fabs((clk[i] - clk[i - 1]) / SR - 0.6) * 1000.0);
        }
        CHECK(worst <= 1.0, "intervalos do Count-In ate o 1 do VS: desvio max %.3f ms", worst);
        if (clk.size() >= 5) {
            const int64_t c = clk[4];
            const double vsPos = s.playheadAtBlock[static_cast<size_t>(c / s.burst)] + (c % s.burst);
            CHECK(std::fabs(vsPos / SR - 0.30) * 1000.0 <= 1.0, "5o clique (Tempo 1) com o VS em %.4f s", vsPos / SR);
            CHECK(beepHz(s.outBuf, 0, c) > 1250, "Tempo 1 acentuado");
        }
    }
    // ---------------------------------------------------------------- 3) 6/8 em colcheias: numeracao = clique
    {
        std::printf("[3] VS 6/8 (semínima pontuada 70): clique em colcheias, acento a cada 6, BPM em semínimas\n");
        Sim s;
        s.openStreams(false);
        // pulso pontuado 70 BPM com 3 colcheias por pulso, acento a cada 2 pulsos
        auto vs = synthVs(50, 70, 2, 0.5, 3);
        s.eng.loadVsTrack(vs.data(), static_cast<int>(vs.size() / 2), 2);
        CHECK(waitMap(s.eng), "mapa pronto");
        std::printf("  mapa: %d/%d BPM %.2f\n", s.eng.getDetectedTimeSigNumerator(), s.eng.getDetectedTimeSigDenominator(), s.eng.getDetectedBpm());
        s.eng.setAutoSyncBpmEnabled(true);
        s.eng.setClickRouting(AudioEngine::ROUTE_L);
        s.eng.setVsRouting(AudioEngine::ROUTE_MUTE);
        s.eng.setVsPlaying(true);
        s.eng.setMetronomePlaying(true);
        s.run(10);
        auto clk = onsets(s.outBuf, 0, 0.02f);
        const double eighth = 60.0 / 70.0 / 3.0;
        double worst = 0; int acc = 0, accOk = 0;
        for (int64_t c : clk) {
            const double vsPos = s.playheadAtBlock[static_cast<size_t>(c / s.burst)] + (c % s.burst);
            const double rel = (vsPos / SR - 0.5) / eighth;
            worst = std::max(worst, std::fabs(rel - std::round(rel)) * eighth * 1000.0);
            const bool isAcc = beepHz(s.outBuf, 0, c) > 1250;
            if (std::getenv("DBG68")) std::printf("    clk vs=%.4f rel=%.3f acc=%d\n", vsPos / SR, rel, isAcc);
            if (isAcc) { acc++; if (std::lround(rel) % 6 == 0) accOk++; }
        }
        CHECK(s.eng.getTimeSigNumerator() == 6 && s.eng.getTimeSigDenominator() == 8, "compasso 6/8 aplicado");
        CHECK(std::fabs(s.eng.getBpm() - 105.0f) < 0.6f, "BPM em seminimas %.2f (esperado 105)", s.eng.getBpm());
        CHECK(clk.size() >= 33, "%zu cliques (colcheias)", clk.size());
        CHECK(worst <= 1.0, "clique x colcheia do VS: %.3f ms", worst);
        CHECK(acc > 0 && accOk == acc, "acento a cada 6 colcheias: %d/%d", accOk, acc);
        // Trava manual (-1/+1/TAP) no 6/8: grade ancorada no VS com o mesmo pulso (sem salto de unidade)
        s.outBuf.clear(); s.playheadAtBlock.clear();
        s.eng.setManualBpm(s.eng.getBpm());
        s.run(4);
        clk = onsets(s.outBuf, 0, 0.02f);
        if (!clk.empty() && clk[0] < static_cast<int64_t>(0.03 * SR)) clk.erase(clk.begin());  // rabo de bip no corte
        worst = 0;
        for (size_t i = 1; i < clk.size(); ++i) {
            worst = std::max(worst, std::fabs((clk[i] - clk[i - 1]) / SR - eighth) * 1000.0);
            if (std::getenv("DBG68")) std::printf("    man %zu dt=%.4f\n", i, (clk[i] - clk[i - 1]) / SR);
        }
        CHECK(clk.size() > 10 && worst < 1.5, "trava manual 6/8 mantem colcheias (desvio %.3f ms)", worst);
    }
    // ---------------------------------------------------------------- 4) Gravacao conduzida pela saida
    {
        std::printf("[4] Gravacao so VS/Click: amostra 0 = quadro que soou no DAC (A0)\n");
        Sim s;
        s.openStreams(false);
        s.run(0.5);
        s.eng.setClickRouting(AudioEngine::ROUTE_L);
        s.eng.setMetronomePlaying(true);
        const int64_t wAtStart = s.W;
        s.eng.startRecording(false, false, true, true);
        s.run(2.0);
        s.eng.serviceStreamClocks();
        const int64_t a0 = s.eng.getRecordingStartTimeNanos();
        const double expected = (static_cast<double>(wAtStart) / SR + s.LoutSec) * 1e9;
        CHECK(a0 > 0 && std::fabs(a0 - expected) < 0.2e6, "A0 = %.3f ms (esperado %.3f ms)", a0 / 1e6, expected / 1e6);
        s.eng.stopRecording();
    }
    // ---------------------------------------------------------------- 5) Gravacao com entrada (Joyo/USB)
    struct RecCase { double rtMs; double ppm; double sec; };
    for (RecCase rc : {RecCase{25.0, 0.0, 4.0}, RecCase{180.0, 0.0, 4.0}, RecCase{60.0, 150.0, 60.0}}) {
        const double rtMs = rc.rtMs;
        std::printf("[5] Gravacao com entrada, ida-e-volta %.0f ms, deriva USB %.0f ppm, %.0f s: batida do musico (R) cai no clique (L)\n", rtMs, rc.ppm, rc.sec);
        Sim s;
        s.inRate = 1.0 + rc.ppm * 1e-6;
        s.LoutSec = rtMs * 0.4 / 1000.0;
        s.inOffsetSec = -rtMs * 0.6 / 1000.0;  // ADC: entrada chega 60% da ida-e-volta depois
        s.openStreams(true);
        s.eng.setClickRouting(AudioEngine::ROUTE_L);
        s.eng.setClickVolume(1.0f);
        s.eng.setBpm(120);
        s.eng.setInputMonitorEnabled(false);
        // Musico perfeito: toca (canal R da entrada) no instante em que OUVE o clique
        std::vector<int64_t> heardFrames;  // quadros de entrada onde o musico tocou
        s.inputGen = [&](int64_t I, int16_t* buf, int n) {
            for (int k = 0; k < n; ++k) {
                while (!heardFrames.empty() && heardFrames.front() < I + k) heardFrames.erase(heardFrames.begin());
                if (!heardFrames.empty() && heardFrames.front() == I + k) buf[k * 2 + 1] = 28000;
            }
        };
        s.eng.setMetronomePlaying(true);
        s.run(0.6);
        s.eng.startRecording(true, false, true, true);
        // Agenda batidas bloco a bloco: cada clique de saida (onset em W) soa em W/sr + Lout -> quadro de entrada
        size_t scanned = s.outBuf.size() / 2;
        int64_t quiet = 100000;
        std::vector<int16_t> recAll;
        std::vector<int16_t> drainTmp(8192);
        for (int step = 0; step < static_cast<int>(rc.sec * SR / s.burst); ++step) {
            s.run(static_cast<double>(s.burst) / SR);
            for (int got; (got = s.eng.drainRecordingBuffer(drainTmp.data(), static_cast<int>(drainTmp.size()))) > 0;)
                recAll.insert(recAll.end(), drainTmp.begin(), drainTmp.begin() + got);
            for (size_t i = scanned; i < s.outBuf.size() / 2; ++i) {
                const float v = std::fabs(s.outBuf[i * 2]);
                if (v > 0.03f) {
                    if (quiet > static_cast<int64_t>(0.025 * SR)) {
                        const double heardSec = static_cast<double>(i) / SR + s.LoutSec;
                        heardFrames.push_back(static_cast<int64_t>(std::llround((heardSec - s.inOffsetSec) * SR * s.inRate)));
                    }
                    quiet = 0;
                } else {
                    quiet++;
                }
            }
            scanned = s.outBuf.size() / 2;
        }
        s.run(0.05);
        s.eng.stopRecording();
        for (int got; (got = s.eng.drainRecordingBuffer(drainTmp.data(), static_cast<int>(drainTmp.size()))) > 0;)
            recAll.insert(recAll.end(), drainTmp.begin(), drainTmp.begin() + got);
        std::vector<float> recF(recAll.size());
        for (size_t i = 0; i < recAll.size(); ++i) recF[i] = recAll[i] / 32768.0f;
        auto clickOn = onsets(recF, 0);
        auto hitOn = onsets(recF, 1, 0.5f);
        double worst = 0; int matched = 0;
        for (int64_t h : hitOn) {
            int64_t best = 1 << 30;
            for (int64_t c : clickOn) if (std::llabs(c - h) < std::llabs(best)) best = c - h;
            if (std::llabs(best) < SR * 0.25) { matched++; worst = std::max(worst, std::fabs(best / SR * 1000.0)); }
        }
        CHECK(matched >= 6, "%d batidas pareadas", matched);
        CHECK(worst <= 1.0, "batida do musico x clique na gravacao: %.3f ms (ida-e-volta %.0f ms compensada)", worst, rtMs);
        std::printf("  ida-e-volta medida: %.1f ms\n", s.eng.getRecordingRoundTripMs());
    }
    // ---------------------------------------------------------------- 6) Banda ao vivo: 120 -> 126 BPM
    {
        std::printf("[6] VS com deriva de andamento (banda ao vivo, ~120 -> ~123 BPM em 60 s): clique acompanha o VS\n");
        const double dur = 64.0;
        std::vector<int16_t> pcm(static_cast<size_t>(dur * SR) * 2, 0);
        std::vector<double> truth;
        double t = 0.8, bpm = 120.0;
        uint32_t rnd = 7;
        int k = 0;
        while (t < dur - 0.5) {
            truth.push_back(t);
            const bool down = (k % 4) == 0;
            const int64_t s0 = static_cast<int64_t>(t * SR);
            double ph = 0;
            for (int i = 0; i < 0.18 * SR; ++i) {
                const double tt = i / SR;
                ph += 2 * M_PI * (55 + 100 * std::exp(-tt * 30)) / SR;
                rnd = rnd * 1664525u + 1013904223u;
                double v = ((k % 2) ? 0.0 : 0.8 * std::sin(ph) * std::exp(-tt * 14)) +
                           ((k % 2) ? 0.5 * ((rnd >> 9) / 4194304.0 - 1.0) * std::exp(-tt * 25) : 0.0) +
                           0.12 * ((rnd >> 9) / 4194304.0 - 1.0) * std::exp(-tt * 80);
                if (down) v += 0.25 * std::sin(2 * M_PI * ((k / 4) % 2 ? 98.0 : 73.4) * tt) * std::exp(-tt * 1.5);
                const size_t idx = static_cast<size_t>(s0 + i) * 2;
                if (idx + 1 < pcm.size()) { pcm[idx] = static_cast<int16_t>(std::max(-32000.0, std::min(32000.0, pcm[idx] + v * 24000))); pcm[idx + 1] = pcm[idx]; }
            }
            const double p = 60.0 / bpm;
            t += p;
            bpm += 6.0 / (60.0 / p * 1.0) / 1.0 * (p / 1.0) * (1.0 / 1.0);  // ~ +6 BPM ao longo de 60 s
            k++;
        }
        Sim s;
        s.openStreams(false);
        s.eng.loadVsTrack(pcm.data(), static_cast<int>(pcm.size() / 2), 2);
        CHECK(waitMap(s.eng, 40), "mapa pronto");
        std::string js = s.eng.exportVsBeatMapJson();
        CHECK(js.find("\"autoFollowsDrift\": true") != std::string::npos, "mapa variavel automatico (deriva detectada)");
        CHECK(js.find("\"rhythmicConfidenceHigh\": true") != std::string::npos, "mapa confiavel (relogio do mapa ativo)");
        // Padrao do app: Auto-Sync DESLIGADO e BPM travado no BPM do mapa (como o Play faz com mapa confiavel)
        s.eng.setBpm(s.eng.getDetectedBpm());
        s.eng.setClickRouting(AudioEngine::ROUTE_L);
        s.eng.setVsRouting(AudioEngine::ROUTE_MUTE);
        s.eng.setVsPlaying(true);
        s.eng.setMetronomePlaying(true);
        s.run(62);
        auto clk = onsets(s.outBuf, 0);
        double worst = 0, sum = 0; int n = 0;
        for (int64_t c : clk) {
            const double vsSec = (s.playheadAtBlock[static_cast<size_t>(c / s.burst)] + (c % s.burst)) / SR;
            double best = 1e9;
            for (double b : truth) if (std::fabs(b - vsSec) < std::fabs(best)) best = b - vsSec;
            if (vsSec < truth.front() - 0.01) continue;
            worst = std::max(worst, std::fabs(best) * 1000.0); sum += std::fabs(best) * 1000.0; n++;
        }
        CHECK(n > 100 && worst <= 12.0, "clique x batida real: media %.2f ms, max %.2f ms (%d cliques)", n ? sum / n : 0.0, worst, n);
        std::printf("  BPM exibido no fim: %.1f (real ~%.1f)\n", s.eng.getBpm(), bpm);

        std::printf("[7] Trava manual (-1/+1) no meio da musica: grade reta no BPM novo, sem salto de fase\n");
        s.eng.seekVs(20.0f);
        s.outBuf.clear(); s.playheadAtBlock.clear();
        s.run(3);
        const float manual = std::round(s.eng.getBpm()) + 1.0f;
        auto before = onsets(s.outBuf, 0);
        const int64_t lastBefore = before.empty() ? 0 : before.back();
        s.eng.setManualBpm(manual);
        s.run(4);
        auto all = onsets(s.outBuf, 0);
        std::vector<int64_t> after;
        for (int64_t c : all) if (c > lastBefore) after.push_back(c);
        const double period = 60.0 / manual;
        double worstM = 0;
        for (size_t i = 1; i < after.size(); ++i) worstM = std::max(worstM, std::fabs((after[i] - after[i - 1]) / SR - period) * 1000.0);
        const double firstGap = after.empty() ? 0 : (after[0] - lastBefore) / SR;
        CHECK(after.size() >= 6 && worstM < 1.0, "grade manual %.0f BPM: desvio %.3f ms", manual, worstM);
        CHECK(firstGap > 0.8 * period && firstGap < 1.2 * period, "troca sem clique duplo/salto (1o intervalo %.3f s)", firstGap);
    }
    std::printf("\nFALHAS: %d\n", gFails);
    return gFails ? 1 : 0;
}
