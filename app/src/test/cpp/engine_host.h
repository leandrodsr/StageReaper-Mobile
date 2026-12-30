// v7.8b-2 — o AudioEngine DE VERDADE rodando no host, com o Oboe simulado da bancada (tools/beatmap-lab/stub).
// Um arquivo só por teste: o CI compila cada *_test.cpp sozinho, então as fontes do motor entram por #include.
#pragma once
#define STAGEREAPER_HOST_OBOE
#include "../../../../tools/beatmap-lab/stub/oboe/Oboe.h"
#include "../../../main/cpp/AudioEngine.cpp"
#include "../../../main/cpp/StudioSynth.cpp"

#include <cmath>
#include <cstdio>
#include <functional>
#include <vector>

namespace host {

constexpr double SR = 48000.0;
constexpr int BURST = 192;

inline int& fails() { static int f = 0; return f; }
#define CHECK(c, ...) do { if (!(c)) { std::printf("  FALHA (linha %d): ", __LINE__); std::printf(__VA_ARGS__); std::printf("\n"); ++host::fails(); } } while (0)

/** Motor + relógio de blocos. Click só na esquerda e VS só na direita: cada canal mostra um dos dois. */
struct Rig {
    AudioEngine eng;
    std::shared_ptr<oboe::AudioStream> out;
    std::vector<float> click, vs;   // tudo que saiu, por canal

    Rig() {
        eng.startEngine(false, true);
        out = oboe::lastOpened(oboe::Direction::Output);
        eng.setClickRouting(AudioEngine::ROUTE_L);
        eng.setVsRouting(AudioEngine::ROUTE_R);
        eng.setVsVolume(1.0f);
        eng.setMasterVolume(1.0f);
    }

    /** VS constante: qualquer degrau na saída é do motor, não da música. */
    void loadFlat(double sec, int16_t value = 16384) { loadGen(sec, [value](int) { return value; }); }

    void loadGen(double sec, const std::function<int16_t(int)>& f) {
        const int frames = static_cast<int>(sec * SR);
        std::vector<int16_t> pcm(static_cast<size_t>(frames) * 2);
        for (int i = 0; i < frames; ++i) pcm[static_cast<size_t>(i) * 2] = pcm[static_cast<size_t>(i) * 2 + 1] = f(i);
        eng.loadVsTrack(pcm.data(), frames, 2);
        block();
    }

    void block() {
        float buf[BURST * 2];
        eng.onAudioReady(out.get(), buf, BURST);
        for (int i = 0; i < BURST; ++i) { click.push_back(buf[i * 2]); vs.push_back(buf[i * 2 + 1]); }
    }
    void run(double sec) { for (int64_t n = std::llround(sec * SR / BURST); n > 0; --n) block(); }
    void clear() { click.clear(); vs.clear(); }
    double pos() const { return static_cast<double>(eng.getVsPositionSec()); }
};

inline float peak(const std::vector<float>& v, size_t from = 0) {
    float p = 0.0f;
    for (size_t i = from; i < v.size(); ++i) p = std::max(p, std::fabs(v[i]));
    return p;
}

/** Início de cada tique (amostra), depois de >= 25 ms de silêncio. */
inline std::vector<int64_t> onsets(const std::vector<float>& v) {
    std::vector<int64_t> o;
    int64_t quiet = 100000;
    for (size_t i = 0; i < v.size(); ++i) {
        if (std::fabs(v[i]) > 0.02f) {
            if (quiet > 1200) o.push_back(static_cast<int64_t>(i));
            quiet = 0;
        } else ++quiet;
    }
    return o;
}

inline int finish(const char* name) {
    std::printf("%s: %s\n", name, fails() == 0 ? "OK" : "FALHOU");
    return fails() == 0 ? 0 : 1;
}

}  // namespace host
