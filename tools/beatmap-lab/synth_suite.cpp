// Suite de regressao sintetica (cenarios da Etapa 2 + 6/8 + pre-roll de ruido) para o analisador offline.
// Cada cenario gera bateria/baixo sinteticos com gabarito exato de BPM, compasso e Tempo 1.
#include "SmartBeatFlywheel.hpp"  // compile com -I app/src/main/cpp
#include <cmath>
#include <cstdio>
#include <algorithm>
#include <functional>
#include <random>
#include <string>
#include <vector>

using namespace stagereaper;
static constexpr double SR = 48000.0;

struct Synth {
    std::vector<float> x;
    std::mt19937 rng{1234};
    explicit Synth(double sec) : x(static_cast<size_t>(sec * SR), 0.0f) {}
    void kick(double t, float g = 0.9f) {
        const int64_t s0 = static_cast<int64_t>(t * SR);
        double ph = 0;
        for (int i = 0; i < 0.25 * SR; ++i) {
            const double tt = i / SR;
            const double f = 50 + 110 * std::exp(-tt * 30);
            ph += 2 * M_PI * f / SR;
            add(s0 + i, static_cast<float>(g * std::sin(ph) * std::exp(-tt * 14)));
        }
    }
    void snare(double t, float g = 0.55f) {
        const int64_t s0 = static_cast<int64_t>(t * SR);
        std::uniform_real_distribution<float> u(-1, 1);
        float lp = 0;
        for (int i = 0; i < 0.18 * SR; ++i) {
            const double tt = i / SR;
            const float n = u(rng);
            lp = 0.6f * lp + 0.4f * n;
            const float tone = static_cast<float>(0.5 * std::sin(2 * M_PI * 190 * tt));
            add(s0 + i, static_cast<float>(g * (0.7f * (n - lp) + 0.4f * tone) * std::exp(-tt * 22)));
        }
    }
    void hat(double t, float g = 0.22f) {
        const int64_t s0 = static_cast<int64_t>(t * SR);
        std::uniform_real_distribution<float> u(-1, 1);
        float prev = 0;
        for (int i = 0; i < 0.05 * SR; ++i) {
            const double tt = i / SR;
            const float n = u(rng);
            const float hp = n - prev;
            prev = n;
            add(s0 + i, static_cast<float>(g * hp * std::exp(-tt * 70)));
        }
    }
    void bass(double t, double dur, double f, float g = 0.35f) {
        const int64_t s0 = static_cast<int64_t>(t * SR);
        for (int i = 0; i < dur * SR; ++i) {
            const double tt = i / SR;
            const double env = std::min(1.0, tt * 200) * std::exp(-tt * 3);
            add(s0 + i, static_cast<float>(g * env * std::sin(2 * M_PI * f * tt)));
        }
    }
    void noise(double t0, double t1, float g) {
        std::normal_distribution<float> n(0, g);
        for (int64_t i = static_cast<int64_t>(t0 * SR); i < static_cast<int64_t>(t1 * SR); ++i) add(i, n(rng));
    }
    // Corda dedilhada (Karplus-Strong): ataque suave, sem transiente de bateria
    void pluck(double t, double f, float g, double dur = 1.1) {
        const int64_t s0 = static_cast<int64_t>(t * SR);
        const int n = std::max(2, static_cast<int>(SR / f));
        std::vector<float> buf(static_cast<size_t>(n));
        std::uniform_real_distribution<float> u(-1, 1);
        for (float& v : buf) v = u(rng);
        int idx = 0;
        for (int i = 0; i < dur * SR; ++i) {
            const int nx = (idx + 1) % n;
            const float y = buf[static_cast<size_t>(idx)];
            buf[static_cast<size_t>(idx)] = 0.996f * 0.5f * (y + buf[static_cast<size_t>(nx)]);
            idx = nx;
            add(s0 + i, g * y * static_cast<float>(std::min(1.0, i / (0.004 * SR))));
        }
    }
    // Batida de violao: para baixo (6 cordas, grave primeiro) ou para cima (3 agudas, mais fraca)
    void strum(double t, bool down, float g) {
        static const double kDown[6] = {82.4, 123.5, 164.8, 207.7, 246.9, 329.6};
        if (down) {
            for (int k = 0; k < 6; ++k) pluck(t + 0.006 * k, kDown[k], g * (k == 0 ? 1.2f : 0.8f));
        } else {
            for (int k = 5; k >= 3; --k) pluck(t + 0.005 * (5 - k), kDown[k], g * 0.45f, 0.6);
        }
    }
    void add(int64_t i, float v) { if (i >= 0 && i < static_cast<int64_t>(x.size())) x[static_cast<size_t>(i)] += v; }
};

struct Expect {
    double bpm;          // BPM esperado (pulso do clique)
    int num, den;        // compasso esperado (0 = nao verificar)
    double downbeatSec;  // Tempo 1 esperado (<0 = nao verificar)
    bool expectValid = true;
    double bpmTolPct = 0.6;
};

struct Case {
    std::string name;
    std::function<Synth()> make;
    Expect e;
    bool variable = false;
    std::vector<double> truthBeats = {};  // gabarito por batida (s): exige grade publicada acompanhando
    double maxP90ErrMs = 0.0;             // erro p90 maximo entre batida publicada e gabarito
};

// Gabarito compartilhado entre o gerador e a verificacao dos cenarios com tempo humano
static std::vector<double> gTruthAcoustic, gTruthLive;

// Bateria 4/4 (bumbo 1 e 3, caixa 2 e 4, chimbal em colcheias, baixo muda no 1)
static void rock44(Synth& s, double start, double bpm, int bars, int num = 4, double hatG = 0.22) {
    const double p = 60.0 / bpm;
    double t = start;
    const double roots[4] = {55, 49, 65.4, 41.2};
    for (int b = 0; b < bars; ++b) {
        s.bass(t, p * num * 0.95, roots[b % 4]);
        for (int k = 0; k < num; ++k) {
            const double bt = t + k * p;
            if (k == 0) s.kick(bt, 1.0f);
            else if (num == 4 && k == 2) s.kick(bt, 0.8f);
            if (num == 4 && (k == 1 || k == 3)) s.snare(bt);
            if (num == 3 && k > 0) s.snare(bt, 0.35f);
            s.hat(bt, static_cast<float>(hatG * 1.2));
            s.hat(bt + p / 2, static_cast<float>(hatG * 0.7));
        }
        t += num * p;
    }
}

int main() {
    std::vector<Case> cases;
    cases.push_back({"103.4 4/4 intro 1.2s", [] { Synth s(70); rock44(s, 1.2, 103.4, 28); return s; }, {103.4, 4, 4, 1.2}});
    cases.push_back({"155.1 4/4", [] { Synth s(70); rock44(s, 0.5, 155.1, 42); return s; }, {155.1, 4, 4, 0.5}});
    cases.push_back({"120 3/4", [] { Synth s(70); rock44(s, 0.8, 120.0, 40, 3); return s; }, {120.0, 3, 4, 0.8}});
    cases.push_back({"92 variavel", [] {
        Synth s(80);
        double t = 0.6, bpm = 92.0; const double roots[4] = {55, 49, 65.4, 41.2};
        for (int b = 0; b < 28; ++b) { const double p = 60 / bpm; s.bass(t, 4 * p * 0.95, roots[b % 4]);
            for (int k = 0; k < 4; ++k) { double bt = t + k * p; if (k == 0) s.kick(bt, 1.0f); else if (k == 2) s.kick(bt, 0.8f); if (k % 2) s.snare(bt); s.hat(bt, 0.26f); s.hat(bt + p / 2, 0.15f); }
            t += 4 * p; bpm += 0.08; }
        return s; }, {93.1, 4, 4, 0.6, true, 1.6}, true});
    cases.push_back({"so ruido", [] { Synth s(30); s.noise(0, 30, 0.002f); return s; }, {0, 0, 0, -1, false}});
    cases.push_back({"4/4 -> 3/4 na batida 80 (110)", [] {
        Synth s(80); rock44(s, 0.5, 110, 20); rock44(s, 0.5 + 80 * 60.0 / 110, 110, 30, 3); return s; }, {110, 0, 0, 0.5}});
    cases.push_back({"100 -> 124 variavel", [] {
        Synth s(70); rock44(s, 0.5, 100, 14); rock44(s, 0.5 + 56 * 0.6, 124, 18); return s; }, {100, 4, 4, 0.5, true, 12.0}, true});
    cases.push_back({"pre-roll ruido+padding 2.3s, 128", [] {
        Synth s(70); s.noise(0.05, 2.3, 0.0015f); rock44(s, 2.3, 128, 32); return s; }, {128, 4, 4, 2.3}});
    cases.push_back({"anacruse (2 tempos) 140", [] {
        Synth s(70); const double p = 60 / 140.0; s.snare(1.0, 0.4f); s.snare(1.0 + p, 0.45f);
        rock44(s, 1.0 + 2 * p, 140, 36); return s; }, {140, 4, 4, 1.0 + 2 * 60 / 140.0}});
    cases.push_back({"6/8 (seminima pontuada 66)", [] {
        Synth s(70); const double q = 60.0 / 66.0, e = q / 3.0; double t = 0.7;
        for (int b = 0; b < 34; ++b) { s.bass(t, 2 * q * 0.95, b % 2 ? 49 : 55);
            for (int k = 0; k < 6; ++k) { double bt = t + k * e; if (k == 0) s.kick(bt, 1.0f); if (k == 3) s.snare(bt, 0.5f); s.hat(bt, k % 3 == 0 ? 0.28f : 0.14f); }
            t += 2 * q; }
        return s; }, {99, 6, 8, 0.7, true, 0.8}});
    cases.push_back({"metal 2 bumbos 180 (colcheias) [180 ou 90]", [] {
        Synth s(60); const double p = 60 / 180.0; double t = 0.4;
        for (int b = 0; b < 40; ++b) { s.bass(t, 4 * p, b % 2 ? 41.2 : 55);
            for (int k = 0; k < 4; ++k) { double bt = t + k * p; s.kick(bt, 0.8f); s.kick(bt + p / 2, 0.6f); if (k % 2) s.snare(bt, 0.6f); s.hat(bt, 0.25f); }
            if (b % 4 == 0) s.noise(t, t + 0.3, 0.08f); t += 4 * p; }
        return s; }, {180, 4, 4, -1, true, 0.6}});

    // Violao acustico sem bateria (96 BPM): baixo + 6 cordas no tempo, 3 agudas no contratempo.
    // Os harmonicos e o contratempo puxam para 192 (2x); o candidato principal tem que ficar em 1x.
    cases.push_back({"violao sem bateria 96 (dedilhado)", [] {
        Synth s(64); const double p = 60.0 / 96.0; gTruthAcoustic.clear();
        for (double t = 0.9; t < 62.0; t += p) {
            gTruthAcoustic.push_back(t);
            s.strum(t, true, 0.22f); s.strum(t + p / 2, false, 0.22f);
        }
        return s; }, {96.0, 0, 0, -1, true, 0.8}, false});
    cases.back().truthBeats = {};  // preenchido apos gerar
    // Ao vivo sem click e sem bateria (voz e violao gravados no celular): 116 -> 132 (accelerando),
    // segura, 132 -> 122 (ritardando), com jitter humano de +-10 ms. O mapa tem que acompanhar o andamento.
    cases.push_back({"ao vivo 116->132->122 humano", [] {
        Synth s(100); std::mt19937 jr(77); std::uniform_real_distribution<double> j(-0.010, 0.010);
        gTruthLive.clear(); double t = 0.6;
        while (t < 98.0) {
            const double bpm = (t < 35.0) ? 116.0 + 16.0 * (t / 35.0)
                             : (t < 55.0) ? 132.0 : 132.0 - 10.0 * std::min(1.0, (t - 55.0) / 25.0);
            const double p = 60.0 / bpm;
            const double bt = t + j(jr);
            gTruthLive.push_back(bt);
            s.strum(bt, true, 0.22f); s.strum(bt + p / 2 + j(jr) * 0.5, false, 0.22f);
            t += p;
        }
        return s; }, {127.0, 0, 0, -1, true, 6.0}, false});

    int fails = 0;
    for (auto& c : cases) {
        Synth s = c.make();
        VsBeatMap m = SmartBeatFlywheel::analyzeVsPcm(s.x.data(), static_cast<int64_t>(s.x.size()), 1, SR, c.variable, 2);
        bool ok = true;
        std::string why;
        const std::vector<double>* truth = c.name.rfind("violao", 0) == 0 ? &gTruthAcoustic
                                         : c.name.rfind("ao vivo", 0) == 0 ? &gTruthLive : nullptr;
        double p90Err = -1.0;
        if (truth && m.valid && !m.beatSamples.empty()) {
            // Cada batida do gabarito (apos 4 s) contra a batida publicada mais proxima
            std::vector<double> errs;
            for (double tb : *truth) {
                if (tb < 4.0 || tb > s.x.size() / SR - 2.0) continue;
                double best = 1e9;
                for (int64_t b : m.beatSamples) best = std::min(best, std::abs(b / SR - tb));
                errs.push_back(best * 1000.0);
            }
            std::sort(errs.begin(), errs.end());
            p90Err = errs.empty() ? 1e9 : errs[errs.size() * 9 / 10];
            if (p90Err > 35.0) { ok = false; why += " grade(p90 " + std::to_string(static_cast<int>(p90Err)) + "ms)"; }
        }
        if (m.valid != c.e.expectValid) { ok = false; why += " valid"; }
        if (c.e.expectValid && m.valid) {
            const bool octaveOk = c.name.find("[180 ou 90]") != std::string::npos &&
                                  std::abs(m.primaryBpm * 2 - c.e.bpm) / c.e.bpm * 100 <= c.e.bpmTolPct;
            if (std::abs(m.primaryBpm - c.e.bpm) / c.e.bpm * 100 > c.e.bpmTolPct && !octaveOk) { ok = false; why += " bpm"; }
            if (c.e.num && (m.primaryTimeSigNumerator != c.e.num || m.primaryTimeSigDenominator != c.e.den)) { ok = false; why += " compasso"; }
            if (c.e.downbeatSec >= 0) {
                const double err = (m.downbeatSample / SR - c.e.downbeatSec) * 1000.0;
                if (std::abs(err) > 25.0) { ok = false; why += " tempo1(" + std::to_string(static_cast<int>(err)) + "ms)"; }
            }
        }
        if (!ok) fails++;
        std::printf("%-36s %s bpm=%.2f %d/%d T1=%.3fs conf=%.1f high=%d lockR=%.2f sal=%.2f mchg=%d%s\n", c.name.c_str(), ok ? "OK  " : "FAIL",
                    m.primaryBpm, m.primaryTimeSigNumerator, m.primaryTimeSigDenominator, m.downbeatSample / SR,
                    m.confidencePct, m.rhythmicConfidenceHigh, m.phaseLockRatio, m.pulseSalience, m.meterChangeCount, why.c_str());
        if (p90Err >= 0.0) std::printf("%-36s      grade x gabarito p90 %.1f ms, mapa %s\n", "", p90Err, m.lockMode ? "variavel" : "travado");
    }
    std::printf("falhas: %d/%zu\n", fails, cases.size());
    return fails ? 1 : 0;
}
