// v7.2.2 — teste nativo (host, g++) do count-in e da transposição do Estúdio. Roda no CI ("Testes nativos").
#include "StudioStudy.h"
#include "VsStretcher.h"
#include <cmath>
#include <cstdio>
#include <vector>

using namespace studio;
static int fails = 0;
#define CHECK(c, msg) do { if (!(c)) { std::printf("FALHOU: %s\n", msg); ++fails; } } while (0)

int main() {
    // 1) Count-in: 4 batidas de 0,5 s a 48 kHz seguram exatamente 96000 amostras; clique só no início de cada batida
    {
        CountInClick c;
        c.setSampleRate(48000.0f);
        c.arm(4, 0.5 * 48000.0);
        CHECK(c.beatsRemaining() == 4, "batidas restantes no início");
        int held = 0, clicks = 0;
        float prev = 0.0f, peak0 = 0.0f, peak1 = 0.0f;
        float out = 0.0f;
        while (c.pull(out)) {
            if (held % 24000 == 0) ++clicks;
            if (held < 24000) peak0 = std::max(peak0, std::fabs(out));
            else if (held < 48000) peak1 = std::max(peak1, std::fabs(out));
            if (held % 24000 > 2000) CHECK(out == 0.0f, "clique vazou para o meio da batida");
            prev = out;
            ++held;
            if (held == 48000 + 1) CHECK(c.beatsRemaining() == 2, "batidas restantes no meio");
        }
        (void)prev;
        CHECK(held == 96000, "count-in não segurou o tempo exato");
        CHECK(clicks == 4, "count-in não deu 4 cliques");
        CHECK(peak0 > peak1, "1ª batida não acentuada");
        CHECK(!c.active() && c.beatsRemaining() == 0, "count-in não terminou");
        c.arm(4, 24000.0);
        c.arm(0, 24000.0);
        CHECK(!c.pull(out), "cancelar não soltou o VS");
        std::printf("[v7.2.2] count-in: 4 batidas = %d amostras exatas, 1ª acentuada (%.2f > %.2f), cancelável\n",
                    held, peak0, peak1);
    }
    // 2) Transposição: limites −6…+6 e fator de frequência
    {
        CHECK(clampSemis(9) == 6 && clampSemis(-12) == -6 && clampSemis(3) == 3, "limites de semitons");
        CHECK(std::fabs(transposeFactor(12, 48000.0f) - std::pow(2.0f, 0.5f)) < 1e-6f, "+12 deveria virar +6");
        CHECK(std::fabs(transposeFactor(0, 44100.0f) - 48000.0f / 44100.0f) < 1e-6f, "compensação de 44,1 kHz");
        CHECK(std::fabs(transposeFactor(-6, 48000.0f) - std::pow(2.0f, -0.5f)) < 1e-6f, "−6 semitons");
        CHECK(transposeKey(60, 2) == 62 && transposeKey(126, 6) == 127 && transposeKey(1, -6) == 0, "nota transposta");
        std::printf("[v7.2.2] pitch: −6…+6 (fora disso satura), fator 2^(s/12)·48k/sr, synth junto\n");
    }
    // 3) Signalsmith transpõe sem mudar o tempo: senoide 440 Hz → +5 semitons ≈ 587 Hz, mesma duração
    {
        const int frames = 48000 * 2;
        std::vector<int16_t> pcm(static_cast<size_t>(frames) * 2);
        for (int i = 0; i < frames; ++i) {
            const int16_t v = static_cast<int16_t>(12000 * std::sin(2 * 3.14159265 * 440.0 * i / 48000.0));
            pcm[static_cast<size_t>(i) * 2] = v;
            pcm[static_cast<size_t>(i) * 2 + 1] = v;
        }
        VsStretcher st;
        std::vector<float> out;
        double ph = 0.0;
        for (int i = 0; i < 48000; ++i) {
            float l, r;
            st.pull(pcm.data(), 2, frames, ph, 1.0, 48000.0f, l, r, nullptr, 5);
            out.push_back(l);
            ph += 1.0;
        }
        int zc = 0;
        for (size_t i = 12000; i + 1 < 36000; ++i) if ((out[i] <= 0.0f) != (out[i + 1] <= 0.0f)) ++zc;
        const double hz = zc / 2.0 / 0.5;
        CHECK(std::fabs(hz - 587.3) < 15.0, "transposição +5 não deu ~587 Hz");
        std::printf("[v7.2.2] Signalsmith +5 semitons: 440 Hz → %.0f Hz (esperado 587), playhead 1:1\n", hz);
    }
    if (fails) { std::printf("%d falha(s)\n", fails); return 1; }
    std::printf("studystudy_test: OK\n");
    return 0;
}
