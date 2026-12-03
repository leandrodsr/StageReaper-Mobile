// Harness host: PCM s16le 48 kHz -> mono float (igual AudioEngine::analyzeVsBeatMap) -> analyzeVsPcm
#include "SmartBeatFlywheel.hpp"  // compile com -I app/src/main/cpp
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <vector>
#include <string>
#include <chrono>

using namespace stagereaper;

int main(int argc, char** argv) {
    if (argc < 2) { std::fprintf(stderr, "uso: %s arquivo.pcm [canais=2] [variavel=0] [feel=1]\n", argv[0]); return 1; }
    const int ch = argc > 2 ? std::atoi(argv[2]) : 2;
    const bool var = argc > 3 && std::atoi(argv[3]) != 0;
    const int feel = argc > 4 ? std::atoi(argv[4]) : 1;
    std::ifstream f(argv[1], std::ios::binary | std::ios::ate);
    const size_t bytes = static_cast<size_t>(f.tellg());
    f.seekg(0);
    std::vector<int16_t> pcm(bytes / 2);
    f.read(reinterpret_cast<char*>(pcm.data()), static_cast<std::streamsize>(bytes));
    const int64_t frames = static_cast<int64_t>(pcm.size() / ch);
    std::vector<float> mono(static_cast<size_t>(frames));
    const float inv = 1.0f / (32768.0f * ch);
    for (int64_t i = 0; i < frames; ++i) {
        float a = 0; for (int c = 0; c < ch; ++c) a += pcm[static_cast<size_t>(i * ch + c)];
        mono[static_cast<size_t>(i)] = a * inv;
    }
    auto t0 = std::chrono::steady_clock::now();
    VsBeatMap m = SmartBeatFlywheel::analyzeVsPcm(mono.data(), frames, 1, 48000.0, var, feel);
    auto t1 = std::chrono::steady_clock::now();
    std::printf("valid=%d lock=%d drift=%.0fms bpm=%.2f sig=%d/%d sub=%d firstAudible=%.3fs downbeat=%.3fs gridAnchor=%.3fs conf=%.1f adh=%.1f stab=%.1f halves=%.1f/%.1f high=%d lockR=%.2f sal=%.2f reg=%.2f beats=%zu tchg=%d mchg=%d t=%.0fms\n",
        m.valid, m.lockMode, m.tempoDriftMs, m.primaryBpm, m.primaryTimeSigNumerator, m.primaryTimeSigDenominator, m.detectedSubdivision,
        m.firstAudibleSample / 48000.0, m.downbeatSample / 48000.0, m.gridAnchorSample / 48000.0,
        m.confidencePct, m.adherencePct, m.stabilityPct, m.firstHalfBpm, m.secondHalfBpm,
        m.rhythmicConfidenceHigh, m.phaseLockRatio, m.pulseSalience, m.regularityScore, m.beatSamples.size(), m.tempoChangeCount, m.meterChangeCount,
        std::chrono::duration<double, std::milli>(t1 - t0).count());
    for (const auto& c : m.tempoCandidates) {
        std::printf("  cand bpm=%.1f ratio=%.3f score=%.1f adh=%.1f stab=%.1f conf=%.1f halves=%.1f/%.1f%s\n",
            c.bpm, c.ratio, c.scorePct, c.adherencePct, c.stabilityPct, c.confidencePct, c.firstHalfBpm, c.secondHalfBpm,
            c.selected ? " *" : "");
    }
    if (const char* out = std::getenv("DUMP")) {
        FILE* fo = std::fopen(out, "w");
        for (size_t i = 0; i < m.beatSamples.size(); ++i) std::fprintf(fo, "%lld %d %d\n", (long long)m.beatSamples[i], m.barNumbers.size() > i ? m.barNumbers[i] : 0, m.beatInBars.size() > i ? m.beatInBars[i] : 0);
        std::fclose(fo);
    }
    if (std::getenv("BEATS")) {
        for (size_t i = 0; i < m.beatSamples.size() && i < 24; ++i)
            std::printf("  b%zu %.3fs bar=%d beat=%d\n", i, m.beatSamples[i] / 48000.0, m.barNumbers[i], m.beatInBars[i]);
    }
    return 0;
}
