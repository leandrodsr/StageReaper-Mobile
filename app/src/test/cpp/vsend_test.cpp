// v7.8b-2 — fim natural da música no motor real: Click com Sync Link ligado e desligado, e o contador do evento.
#include "engine_host.h"
#include <atomic>
#include <thread>

using namespace host;

static void rules() {
    using namespace stagereaper::vsend;
    CHECK(isNaturalEnd(true, 24000.0, 480000), "0,5 s corridos ate o fim contam");
    CHECK(!isNaturalEnd(true, 23999.0, 480000), "seek no finzinho nao conta");
    CHECK(!isNaturalEnd(false, 480000.0, 480000), "transporte silencioso do Estudio nao conta");
    CHECK(isNaturalEnd(true, 4800.0, 9600), "VS de 0,2 s tocado inteiro conta");
    CHECK(!isNaturalEnd(true, 0.0, 1), "faixa vazia");
    CHECK(loopEnd(500.0, 1000) == 500.0 && loopEnd(1000.0, 1000) == 999.0, "fim do loop dentro da faixa");
}

static void syncLinkOn() {
    Rig r;
    r.eng.setManualBpm(120.0f);
    r.loadFlat(2.0);
    r.eng.setClickStopsAtVsEnd(true);
    r.eng.setMetronomePlaying(true);
    r.eng.setVsPlaying(true);
    r.run(1.5);
    CHECK(r.eng.getVsNaturalEndCount() == 0, "no meio nao ha evento");
    r.run(1.0);
    CHECK(!r.eng.isVsPlaying() && !r.eng.isMetronomePlaying(), "Sync Link ligado: VS e Click param juntos");
    CHECK(r.eng.getVsNaturalEndCount() == 1, "um evento, veio %u", r.eng.getVsNaturalEndCount());
    CHECK(r.pos() == 0.0, "volta para 0:00");
    r.clear();
    r.run(1.0);
    CHECK(peak(r.click) == 0.0f && peak(r.vs) == 0.0f, "silencio depois do fim");
    CHECK(r.eng.getVsNaturalEndCount() == 1, "nao repete parado");
}

static void syncLinkOff() {
    Rig r;
    r.eng.setManualBpm(120.0f);
    r.loadFlat(2.3);
    r.eng.setClickStopsAtVsEnd(false);
    r.eng.setMetronomePlaying(true);
    r.eng.setVsPlaying(true);
    r.clear();
    r.run(5.0);
    CHECK(!r.eng.isVsPlaying(), "o VS terminou");
    CHECK(r.eng.isMetronomePlaying(), "Sync Link desligado: o Click continua");
    CHECK(r.eng.getVsNaturalEndCount() == 1, "o evento sai igual");
    const auto o = onsets(r.click);
    CHECK(o.size() == 10, "120 BPM em 5 s = 10 tiques, vieram %zu", o.size());
    for (size_t i = 1; i < o.size(); ++i)
        CHECK(std::llabs(o[i] - o[i - 1] - 24000) <= 2, "tique %zu: intervalo %lld, sem salto no fim do VS", i,
              static_cast<long long>(o[i] - o[i - 1]));
    CHECK(peak(r.vs, static_cast<size_t>(2.31 * SR)) == 0.0f, "o VS fica mudo");
}

/** "Carregar próxima" com o Sync Link desligado: o Click atravessa a carga e assume o BPM da música nova, com ou sem VS. */
static void clickSurvivesTheNextSong() {
    Rig r;
    r.eng.setManualBpm(120.0f);
    r.loadFlat(1.0);
    r.eng.setClickStopsAtVsEnd(false);
    r.eng.setMetronomePlaying(true);
    r.eng.setVsPlaying(true);
    r.run(1.5);
    r.loadFlat(3.0);                 // próxima com VS: entra parada
    r.eng.setBpm(150.0f);
    r.eng.seekVs(0.0f);
    r.run(0.5);
    r.clear();
    r.run(2.0);
    auto o = onsets(r.click);
    CHECK(r.eng.isMetronomePlaying() && !r.eng.isVsPlaying() && r.pos() == 0.0, "Click vivo, VS novo parado em 0:00");
    CHECK(o.size() == 5 && std::llabs(o[2] - o[1] - 19200) <= 2, "150 BPM: 5 tiques em 2 s, vieram %zu", o.size());
    CHECK(peak(r.vs) == 0.0f, "o VS novo nao toca sozinho");
    r.eng.unloadVsTrack();           // próxima sem VS
    r.clear();
    r.run(2.0);
    CHECK(r.eng.isMetronomePlaying() && onsets(r.click).size() == 5 && !r.eng.hasVsTrack(), "sem VS: so o Click");
    CHECK(r.eng.getVsNaturalEndCount() == 1, "carregar a proxima nao gera outro fim");
}

/** Nada disto é a música terminando. */
static void notAnEnd() {
    Rig r;
    r.loadFlat(4.0);
    r.eng.setVsPlaying(true);
    r.run(3.9);
    r.eng.setVsPlaying(false);
    r.run(0.5);
    CHECK(r.eng.getVsNaturalEndCount() == 0, "stop manual no fim");

    r.eng.setVsPlaying(true);
    r.eng.seekVs(4.0f);
    r.run(0.1);
    CHECK(!r.eng.isVsPlaying() && r.eng.getVsNaturalEndCount() == 0, "seek para o ultimo quadro para, sem evento");

    r.eng.seekVs(3.8f);
    r.eng.setVsPlaying(true);
    r.run(0.5);
    CHECK(!r.eng.isVsPlaying() && r.eng.getVsNaturalEndCount() == 0, "seek a 0,2 s do fim nao conta");

    r.eng.setVsPlaying(true);
    r.run(3.95);
    r.loadFlat(3.0);
    r.run(1.0);
    CHECK(!r.eng.isVsPlaying() && r.eng.getVsNaturalEndCount() == 0, "troca de VS nao conta");

    r.eng.setVsPlaying(true);
    r.run(2.0);
    r.eng.unloadVsTrack();
    r.run(2.0);
    CHECK(r.eng.getVsNaturalEndCount() == 0, "tirar o VS nao conta");

    r.eng.setStudioSilentTransport(1.0f);
    r.eng.setVsPlaying(true);
    r.run(1.5);
    CHECK(!r.eng.isVsPlaying() && r.eng.getVsNaturalEndCount() == 0, "SYNTH sem VS (Estudio) nao conta");
}

/** Pausar não zera a música; tocar de novo depois do fim recomeça limpo e conta outra vez. */
static void replayAndPause() {
    Rig r;
    r.loadFlat(1.5);
    r.eng.setVsPlaying(true);
    r.run(1.4);
    r.eng.setVsPlaying(false);
    r.run(0.2);
    r.eng.setVsPlaying(true);
    r.run(0.3);
    CHECK(r.eng.getVsNaturalEndCount() == 1, "pausa a 0,1 s do fim e retomada: terminou de verdade");
    r.eng.setVsPlaying(true);
    r.run(1.0);
    CHECK(r.eng.isVsPlaying() && std::fabs(r.pos() - 1.0) < 0.01, "recomeca de 0:00, esta em %.3f", r.pos());
    r.run(1.0);
    CHECK(r.eng.getVsNaturalEndCount() == 2, "segundo fim, segundo evento");
}

/** O loop que vai até o fim da faixa volta ao começo dele em vez de encerrar a música. */
static void loopToTheVeryEnd() {
    Rig r;
    r.loadFlat(2.0);
    r.eng.setVsLoop(true, 1.0f, 2.0f);
    r.eng.setVsPlaying(true);
    r.run(6.5);
    CHECK(r.eng.isVsPlaying() && r.pos() >= 0.99 && r.pos() <= 2.0, "segue no loop, em %.3f", r.pos());
    CHECK(r.eng.getVsNaturalEndCount() == 0, "loop nao e fim");
    r.eng.setVsLoop(false, 0.0f, 0.0f);
    r.run(1.1);
    CHECK(!r.eng.isVsPlaying() && r.eng.getVsNaturalEndCount() == 1, "sem o loop, termina uma vez");
}

/** Leitor concorrente (o poller): contador novo implica VS já parado, e nenhum fim se perde. */
static void readerNeverSeesHalfAnEnd() {
    Rig r;
    r.loadFlat(0.3);
    std::atomic<bool> done{false};
    int seen = 0, torn = 0;
    std::atomic<uint32_t> acked{0};
    std::thread reader([&] {
        uint32_t last = 0;
        while (!done.load()) {
            const uint32_t now = r.eng.getVsNaturalEndCount();
            if (now == last) continue;
            if (r.eng.isVsPlaying()) ++torn;
            seen += static_cast<int>(now - last);
            last = now;
            acked.store(now);
        }
    });
    for (uint32_t k = 1; k <= 200; ++k) {
        r.eng.setVsPlaying(true);
        r.run(0.35);
        while (acked.load() != k && r.eng.getVsNaturalEndCount() == k) std::this_thread::yield();
        CHECK(r.eng.getVsNaturalEndCount() == k, "volta %u", k);
    }
    done = true;
    reader.join();
    CHECK(seen == 200 && torn == 0, "200 fins lidos: %d, desencontrados: %d", seen, torn);
}

int main() {
    rules();
    syncLinkOn();
    syncLinkOff();
    clickSurvivesTheNextSong();
    notAnEnd();
    replayAndPause();
    loopToTheVeryEnd();
    readerNeverSeesHalfAnEnd();
    return finish("vsend_test (fim natural do VS)");
}
