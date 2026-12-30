// Estresse de concorrencia: callbacks simulados em uma thread x API da UI/servico em outra.
// Rodar com -fsanitize=address,undefined (memoria) e -fsanitize=thread (corridas).
#include "AudioEngine.h"
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <random>
#include <thread>
#include <vector>
int main() {
    AudioEngine eng;
    eng.startEngine(true, true);
    std::atomic<bool> stop{false};
    std::atomic<long> blocks{0};
    // Callbacks de saida e de entrada em threads separadas (como no Oboe real)
    std::thread audio([&] {
        std::vector<float> ob(192 * 2);
        while (!stop.load()) {
            auto out = oboe::lastOpened(oboe::Direction::Output);
            if (out && out->getState() == oboe::StreamState::Started) eng.onAudioReady(out.get(), ob.data(), 192);
            blocks++;
            std::this_thread::sleep_for(std::chrono::microseconds(200));
        }
    });
    std::thread audioIn([&] {
        std::vector<int16_t> ib(192 * 2);
        for (size_t i = 0; i < ib.size(); ++i) ib[i] = static_cast<int16_t>((i * 37) % 2000 - 1000);
        while (!stop.load()) {
            auto in = oboe::lastOpened(oboe::Direction::Input);
            if (in && in->getState() == oboe::StreamState::Started) eng.onAudioReady(in.get(), ib.data(), 192);
            std::this_thread::sleep_for(std::chrono::microseconds(230));
        }
    });
    std::thread drainer([&] {
        std::vector<int16_t> buf(4096);
        while (!stop.load()) { eng.drainRecordingBuffer(buf.data(), 4096); std::this_thread::sleep_for(std::chrono::milliseconds(2)); }
    });
    std::mt19937 rng(42);
    std::vector<int16_t> pcm(48000 * 2 * 12);
    for (size_t i = 0; i < pcm.size() / 2; ++i) {
        const double t = i / 48000.0;
        const double ph = std::fmod(t, 0.5);
        pcm[i * 2] = pcm[i * 2 + 1] = static_cast<int16_t>(20000 * std::exp(-ph * 30) * std::sin(2 * M_PI * 60 * ph));
    }
    const auto t0 = std::chrono::steady_clock::now();
    int ops = 0;
    while (std::chrono::steady_clock::now() - t0 < std::chrono::seconds(8)) {
        switch (rng() % 34) {
            case 0: eng.loadVsTrack(pcm.data(), static_cast<int>(pcm.size() / 2) - static_cast<int>(rng() % 1000), 2); break;
            case 1: eng.setVsPlaying(rng() % 2); break;
            case 2: eng.seekVs(static_cast<float>(rng() % 10)); break;
            case 3: eng.startCountIn(1 + rng() % 2, rng() % 2, rng() % 2); break;
            case 4: eng.setAutoSyncBpmEnabled(rng() % 2); break;
            case 5: eng.setManualBpm(60 + rng() % 120); break;
            case 6: eng.setTimeSignature((rng() % 2) ? 6 : 4, (rng() % 2) ? 8 : 4); break;
            case 7: eng.setSixEightFeelMode(1 + rng() % 2); break;
            case 8: eng.startRecording(rng() % 2, rng() % 2, true, rng() % 2); break;
            case 9: eng.stopRecording(); break;
            case 10: { auto js = eng.exportVsBeatMapJson(); if (!js.empty()) eng.importVsBeatMapJson(js); } break;
            case 11: eng.shiftBeatMapPhaseMs(static_cast<float>(static_cast<int>(rng() % 40) - 20)); break;
            case 12: eng.setBeatMapDownbeatAtCurrentPos(); break;
            case 13: eng.scaleBeatMapTempo((rng() % 2) ? 2.0f : 0.5f); break;
            case 14: eng.setBeatMapLockMode(rng() % 2); break;
            case 15: eng.restartOnDeviceChange(); break;
            case 16: eng.serviceStreamClocks(); (void)eng.getRecordingStartTimeNanos(); break;
            case 17: eng.setMetronomePlaying(rng() % 2); break;
            case 18: eng.setVsLoop(rng() % 2, 1.0f, 3.0f); break;
            case 19: eng.setVsPlaybackRate(0.75f + (rng() % 3) * 0.25f); break;
            case 20: eng.reanalyzeCurrentVs(rng() % 2); break;
            case 21: eng.setInputEnabled(rng() % 2); break;
            case 22: eng.setRecordingLatencyTrimMs(static_cast<float>(static_cast<int>(rng() % 100) - 50)); break;
            case 23: eng.setSubdivision(1 + rng() % 4); break;
            // Auditoria Geral: afinador, vinheta, DSP da entrada, monitor e descarga do VS
            case 24: eng.playReferenceTone(82.41f + static_cast<float>(rng() % 400), 0.5f + (rng() % 3)); break;
            case 25: eng.playStartupRockRiff(); break;
            case 26: eng.setEqBandsDb(static_cast<float>(static_cast<int>(rng() % 30) - 15), 0.0f, 3.0f);
                     eng.setInputGainDb(static_cast<float>(static_cast<int>(rng() % 48) - 24)); break;
            case 27: eng.setDynamics(rng() % 2, rng() % 2, rng() % 2, rng() % 2); eng.setGateThresholdDb(-60.0f); break;
            case 28: eng.setInputMonitorEnabled(rng() % 2); eng.setInputMonitorVolume(0.8f); break;
            case 29: eng.unloadVsTrack(); break;
            case 31: eng.setClickStopsAtVsEnd(rng() % 2); (void)eng.getVsNaturalEndCount(); break;
            case 32: eng.setPauseFadeMs(static_cast<int>(rng() % 5000) - 500); eng.pauseVsWithFade(); (void)eng.isVsFading(); break;
            case 33: (void)eng.resumeVsFromFade(); break;
            case 30: eng.setClickRouting(static_cast<int>(rng() % 4)); eng.setVsRouting(static_cast<int>(rng() % 4)); break;
        }
        ops++;
        std::this_thread::sleep_for(std::chrono::microseconds(300 + rng() % 2000));
    }
    stop = true;
    audio.join();
    audioIn.join();
    drainer.join();
    std::printf("estresse ok: %d operacoes, %ld blocos de audio\n", ops, blocks.load());
    return 0;
}
