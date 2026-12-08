// v7.2.1 — teste nativo (host, g++) do mixer de stems. Roda no CI (build.yml, "Testes nativos").
#include "StemMix.h"
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <memory>
#include <random>
#include <vector>

using namespace studio;
static int fails = 0;
#define CHECK(c, msg) do { if (!(c)) { std::printf("FALHOU: %s\n", msg); ++fails; } } while (0)

// "Música" de teste: 4 stems aleatórios + VS = soma saturada (como um master real que encosta em 0 dBFS)
struct Fixture {
    int frames = 48000;
    std::vector<int16_t> vs;
    std::vector<std::shared_ptr<std::vector<int16_t>>> stems;
    int64_t clipped = 0;
    explicit Fixture(int n = 4, float level = 0.45f) {
        std::mt19937 rng(7);
        std::uniform_real_distribution<float> u(-level, level);
        const size_t samples = static_cast<size_t>(frames) * 2;
        std::vector<std::vector<float>> raw(static_cast<size_t>(n), std::vector<float>(samples));
        vs.assign(samples, 0);
        for (auto& v : raw) for (auto& x : v) x = u(rng);
        for (size_t i = 0; i < samples; ++i) {
            float s = 0.0f;
            for (auto& v : raw) s += v[i];
            vs[i] = toS16(s);
        }
        for (auto& v : raw) {
            auto st = std::make_shared<std::vector<int16_t>>(samples);
            for (size_t i = 0; i < samples; ++i) (*st)[i] = toS16(v[i] * 0.97f);   // separação imperfeita
            stems.push_back(st);
        }
        // "Outros" = índice 2 recebe o resíduo
        std::vector<const int16_t*> others;
        for (int i = 0; i < n; ++i) if (i != 2) others.push_back(stems[static_cast<size_t>(i)]->data());
        clipped = foldResidual(vs.data(), samples, others, stems[2]->data());
    }
    std::unique_ptr<StemSet> set() const {
        auto s = std::make_unique<StemSet>();
        s->count = static_cast<int>(stems.size());
        s->frames = frames;
        for (size_t i = 0; i < stems.size(); ++i) { s->data[i] = stems[i]->data(); s->owners.push_back(stems[i]); }
        return s;
    }
};

int main() {
    const float sr = 48000.0f;
    // 1) Resíduo: a soma inteira dos stems a 100% é o VS, amostra por amostra
    {
        Fixture fx;
        int bad = 0;
        for (size_t i = 0; i < fx.vs.size(); ++i) {
            int32_t s = 0;
            for (auto& st : fx.stems) s += (*st)[i];
            if (s != fx.vs[i]) ++bad;
        }
        CHECK(fx.clipped == 0 && bad == 0, "soma dos stems com o resíduo não reproduz o VS");
        std::printf("[v7.2.1] resíduo em Outros: soma dos stems = VS em %zu amostras (0 diferentes, %lld saturadas)\n",
                    fx.vs.size(), static_cast<long long>(fx.clipped));
    }
    // 2) Todos a 100%: caminho bit-exato (o callback lê o próprio VS); sem conjunto ou desligado também
    {
        Fixture fx;
        StemBus bus;
        bus.beginBlock(sr, fx.frames);
        CHECK(!bus.active() && bus.bitExact(), "sem stems deveria ser VS puro");
        bus.publish(fx.set());
        bus.beginBlock(sr, fx.frames);
        CHECK(!bus.active(), "chave desligada deveria ignorar os stems");
        bus.setEnabled(true);
        bus.beginBlock(sr, fx.frames + 1);
        CHECK(!bus.active(), "stems com duração diferente do VS não podem tocar");
        bus.beginBlock(sr, fx.frames);
        CHECK(bus.active() && bus.bitExact(), "100% sem Mute/Solo tem de ser bit-exato");
        // mesmo pela mistura, a soma a 100% bate com o VS em float
        float maxErr = 0.0f;
        for (int f = 0; f < fx.frames; f += 13) {
            float l, r;
            bus.mixAt(f, l, r);
            maxErr = std::max(maxErr, std::fabs(l - fx.vs[static_cast<size_t>(f) * 2] / 32768.0f));
            maxErr = std::max(maxErr, std::fabs(r - fx.vs[static_cast<size_t>(f) * 2 + 1] / 32768.0f));
        }
        CHECK(maxErr < 1e-5f, "mistura a 100% difere do VS");
        std::printf("[v7.2.1] 100%%: caminho bit-exato; mistura × VS erro máx %.2e\n", maxErr);
    }
    // 3) Mute/Solo/Volume com rampa de 10 ms (sem degrau) e sem sair do caminho certo
    {
        Fixture fx;
        StemBus bus;
        bus.publish(fx.set());
        bus.setEnabled(true);
        bus.setMute(0, true);
        bus.beginBlock(sr, fx.frames);
        CHECK(bus.active() && !bus.bitExact(), "Mute tem de sair do caminho bit-exato");
        int steps = 0;
        while (bus.currentGain(0) > 0.0f && steps < 10000) { bus.advance(); ++steps; }
        CHECK(steps >= 470 && steps <= 490, "rampa do Mute fora de 10 ms");
        CHECK(bus.currentGain(1) == 1.0f, "Mute de um stem mexeu em outro");
        bus.setSolo(3, true);
        bus.beginBlock(sr, fx.frames);
        for (int i = 0; i < 1000; ++i) bus.advance();
        CHECK(bus.currentGain(3) == 1.0f && bus.currentGain(1) == 0.0f && bus.currentGain(2) == 0.0f, "Solo não isolou");
        float l, r;
        bus.mixAt(100, l, r);
        CHECK(std::fabs(l - (*fx.stems[3])[200] / 32768.0f) < 1e-6f, "Solo não toca só o stem");
        bus.setSolo(3, false);
        bus.setMute(0, false);
        bus.setGain(1, 9.0f);   // teto de 150%
        bus.beginBlock(sr, fx.frames);
        for (int i = 0; i < 2000; ++i) bus.advance();
        CHECK(std::fabs(bus.currentGain(1) - 1.5f) < 1e-6f, "volume acima de 150%");
        bus.resetMix();
        bus.beginBlock(sr, fx.frames);
        for (int i = 0; i < 2000; ++i) bus.advance();
        bus.beginBlock(sr, fx.frames);
        CHECK(bus.bitExact(), "de volta a 100% deveria voltar ao VS bit-exato");
        std::printf("[v7.2.1] Mute em %d amostras (10 ms), Solo isolado, teto 150%%, volta ao bit-exato\n", steps);
    }
    // 4) Limiter master: stems a 150% numa mistura que já encosta no teto nunca passam de −1 dBFS
    {
        Fixture fx(4, 0.6f);
        StemBus bus;
        bus.publish(fx.set());
        bus.setEnabled(true);
        for (int i = 0; i < 4; ++i) bus.setGain(i, 1.5f);
        bus.beginBlock(sr, fx.frames);
        float peakIn = 0.0f, peakOut = 0.0f;
        for (int f = 0; f < fx.frames; ++f) {
            float l, r;
            bus.mixAt(f, l, r);
            peakIn = std::max(peakIn, std::max(std::fabs(l), std::fabs(r)));
            bus.limit(l, r);
            bus.advance();
            peakOut = std::max(peakOut, std::max(std::fabs(l), std::fabs(r)));
        }
        CHECK(peakOut <= PeakLimiter::kCeiling + 1e-7f, "limiter passou de −1 dBFS");
        std::printf("[v7.2.1] limiter: pico %.3f na mistura → %.4f na saída (teto %.4f = −1 dBFS)\n",
                    peakIn, peakOut, PeakLimiter::kCeiling);
    }
    // 5) Troca de conjunto: o antigo fica vivo 3 s (o callback pode estar lendo) e depois é liberado
    {
        Fixture fx;
        StemBus bus;
        bus.publish(fx.set());
        std::weak_ptr<std::vector<int16_t>> w = fx.stems[0];
        fx.stems.clear();
        bus.publish(nullptr);
        CHECK(!w.expired() && bus.retiredCount() == 1, "conjunto antigo liberado cedo demais");
        bus.collectNow(std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now().time_since_epoch()).count() + 5000);
        CHECK(w.expired() && bus.retiredCount() == 0, "conjunto antigo não foi liberado");
        std::printf("[v7.2.1] troca de stems: antigo retido e liberado fora do áudio\n");
    }
    if (fails) { std::printf("%d falha(s)\n", fails); return 1; }
    std::printf("stemmix_test: OK\n");
    return 0;
}
