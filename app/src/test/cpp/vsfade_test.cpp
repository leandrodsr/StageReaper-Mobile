// v7.8b-2 — fade configurável do VS ao pausar, no motor real: duração, rampa, interrupções, Click e contagem.
#include "engine_host.h"
#include <atomic>
#include <thread>

using namespace host;

/** Maior salto entre amostras vizinhas a partir de [from] (o VS dos testes é constante: qualquer degrau é do motor). */
static float maxStep(const std::vector<float>& v, size_t from = 1) {
    float m = 0.0f;
    for (size_t i = std::max<size_t>(1, from); i < v.size(); ++i) m = std::max(m, std::fabs(v[i] - v[i - 1]));
    return m;
}
constexpr float FULL = 0.5f;       // VS constante de 16384 com volume 1
constexpr float SMOOTH = 0.0030f;  // teto de um passo: a emenda de 5 ms anda 0,5/240 por amostra

/** Os testes de interrupção usam o fade longo: sobra tempo para mexer no meio. */
struct Rig2s : Rig {
    Rig2s() { eng.setPauseFadeMs(2000); }
};

static void start(Rig& r, double sec = 20.0, double at = 1.0) {
    r.loadFlat(sec);
    r.eng.setVsPlaying(true);
    r.run(at);
    r.clear();
}

/** [ms] pedido, [realMs] = o que o motor faz (clamp, e 5 ms no lugar do corte seco). ms < 0 aqui = nem configurar. */
static void rampDown(int ms, int realMs) {
    Rig r;
    if (ms != INT32_MIN) r.eng.setPauseFadeMs(ms);
    start(r);
    const double p0 = r.pos(), sec = realMs / 1000.0;
    const size_t n = static_cast<size_t>(sec * SR);
    r.eng.pauseVsWithFade();
    CHECK(!r.eng.isVsPlaying() && r.eng.isVsFading(), "%d: para o app o VS ja esta pausado", ms);
    r.run(sec + 0.5);
    CHECK(std::fabs(r.vs.front() - FULL) < 0.001f, "%d: comeca no volume em que estava", ms);
    CHECK(std::fabs(r.vs[n / 2] - FULL * 0.5f) < 0.005f, "%d: metade no meio: %.3f", ms, r.vs[n / 2]);
    CHECK(r.vs[n * 3 / 4] > FULL * 0.13f && r.vs[n * 9 / 10] > FULL * 0.02f, "%d: ainda ha cauda perto do fim", ms);
    for (size_t i = 1; i < r.vs.size(); ++i) if (r.vs[i] > r.vs[i - 1] + 1e-6f) { CHECK(false, "%d: subiu na amostra %zu", ms, i); break; }
    // a curva em S nunca anda mais que pi/2 do passo médio
    CHECK(maxStep(r.vs) < FULL * 1.6f / n, "%d: rampa sem degrau: %.6f", ms, maxStep(r.vs));
    CHECK(r.vs[n - n / 50 - 2] > 0.0f && peak(r.vs, n + 10) == 0.0f, "%d: duracao exata e silencio absoluto depois (sem DC)", ms);
    CHECK(!r.eng.isVsFading() && !r.eng.isVsPlaying(), "%d: terminou pausado", ms);
    CHECK(std::fabs(r.pos() - p0 - sec) < 0.01, "%d: fica onde o som acabou: %.3f", ms, r.pos() - p0);
    CHECK(r.eng.getVsNaturalEndCount() == 0, "%d: pausa nao e fim de musica", ms);
    r.clear();
    r.eng.setVsPlaying(true);
    r.run(0.1);
    CHECK(peak(r.vs) > FULL - 0.001f && std::fabs(r.vs.front() - FULL) < 0.001f, "%d: o proximo Play sai com ganho cheio", ms);
}

static void durations() {
    rampDown(INT32_MIN, 500);   // padrão, sem ninguém configurar
    rampDown(0, 5);             // corte seco com micro-rampa
    rampDown(1, 5);
    rampDown(500, 500);
    rampDown(1000, 1000);
    rampDown(2000, 2000);
    rampDown(-300, 5);          // fora da faixa
    rampDown(999999, 4000);
}

/** Mudar a configuração com o fade andando não mexe nele; vale do próximo em diante. */
static void changingTheDurationMidFade() {
    for (const int next : {0, 500, 4000}) {
        Rig2s r;
        start(r);
        r.eng.pauseVsWithFade();
        r.run(0.7);
        r.eng.setPauseFadeMs(next);
        r.run(1.8);
        CHECK(maxStep(r.vs) < 0.0001f, "para %d ms: sem salto: %.6f", next, maxStep(r.vs));
        CHECK(r.vs[95000] > 0.0f && peak(r.vs, 96010) == 0.0f && !r.eng.isVsFading(), "para %d ms: este fade segue com 2 s", next);
        r.clear();
        r.eng.setVsPlaying(true);
        r.run(0.2);
        const size_t from = r.vs.size();
        r.eng.pauseVsWithFade();
        r.run(4.3);
        const size_t n = static_cast<size_t>(std::max(5, next)) * SR / 1000;
        CHECK(r.vs[from + n - n / 50 - 2] > 0.0f && peak(r.vs, from + n + 10) == 0.0f, "o proximo ja usa %d ms", next);
    }
    // pausa longa, Play e pausa seca antes de o ganho voltar: a nova duração parte do ganho atual
    Rig2s r;
    start(r);
    r.eng.pauseVsWithFade();
    r.run(1.0);
    CHECK(r.eng.resumeVsFromFade(), "voltou");
    r.run(0.02);
    r.eng.setPauseFadeMs(0);
    r.eng.pauseVsWithFade();
    r.run(0.3);
    CHECK(maxStep(r.vs) < FULL * 1.6f / 240 && !r.eng.isVsPlaying() && r.vs.back() == 0.0f, "corte seco na subida sem estalo: %.5f", maxStep(r.vs));
}

static void playInTheMiddle() {
    for (const bool viaResume : {true, false}) {
        Rig2s r;
        start(r);
        r.eng.pauseVsWithFade();
        r.run(1.2);
        const float low = r.vs.back();
        if (viaResume) CHECK(r.eng.resumeVsFromFade(), "havia fade para desfazer");
        else r.eng.setVsPlaying(true);
        CHECK(r.eng.isVsPlaying() && !r.eng.isVsFading(), "voltou a tocar na hora");
        r.run(3.0);
        CHECK(low < FULL * 0.5f && maxStep(r.vs) < 0.0002f, "sem salto na volta: %.6f", maxStep(r.vs));
        CHECK(std::fabs(r.vs[static_cast<size_t>(1.36 * SR)] - FULL) < 0.001f, "cheio em 0,15 s: %.3f",
              r.vs[static_cast<size_t>(1.36 * SR)]);
        CHECK(r.eng.isVsPlaying() && std::fabs(r.pos() - 5.2) < 0.02, "o fade cancelado nao para o VS depois: %.2f", r.pos());
        // pausar outra vez, no meio da subida
        r.eng.pauseVsWithFade();
        r.run(0.5);
        r.eng.setVsPlaying(true);
        r.run(0.05);
        r.eng.pauseVsWithFade();
        r.run(2.2);
        CHECK(maxStep(r.vs) < 0.0002f && !r.eng.isVsPlaying() && r.vs.back() == 0.0f, "vai e volta sem degrau");
    }
    Rig2s idle;
    start(idle);
    idle.eng.setVsPlaying(false);
    idle.run(0.1);
    CHECK(!idle.eng.resumeVsFromFade(), "sem fade nao ha o que desfazer");
    idle.eng.pauseVsWithFade();
    CHECK(!idle.eng.isVsFading(), "pausar parado nao arma fade");
}

static void cutsAndJumps() {
    {   // Parar no meio: corta já, com a emenda de 5 ms
        Rig2s r;
        start(r);
        r.eng.pauseVsWithFade();
        r.run(0.6);
        r.eng.setVsPlaying(false);
        const size_t at = r.vs.size();
        r.run(0.5);
        CHECK(maxStep(r.vs) < SMOOTH, "corte sem estalo: %.5f", maxStep(r.vs));
        CHECK(peak(r.vs, at + 241) == 0.0f, "mudo em 5 ms");
        r.clear();
        r.eng.setVsPlaying(true);
        r.run(0.1);
        CHECK(std::fabs(r.vs.front() - FULL) < 0.001f, "ganho restaurado depois do corte");
    }
    {   // seek no meio: posiciona pausado
        Rig2s r;
        start(r);
        r.eng.pauseVsWithFade();
        r.run(0.6);
        r.eng.seekVs(10.0f);
        r.run(0.5);
        CHECK(!r.eng.isVsPlaying() && std::fabs(r.pos() - 10.0) < 1e-3, "parado no ponto pedido: %.4f", r.pos());
        CHECK(maxStep(r.vs) < SMOOTH && r.vs.back() == 0.0f, "seek sem estalo: %.5f", maxStep(r.vs));
    }
    {   // seek + Play no mesmo bloco, em outra altura da onda: emenda e sobe
        Rig2s r;
        r.loadGen(20.0, [](int i) { return static_cast<int16_t>(i < 480000 ? 16384 : -16384); });
        r.eng.setVsPlaying(true);
        r.run(1.0);
        r.clear();
        r.eng.pauseVsWithFade();
        r.run(0.8);
        r.eng.seekVs(12.0f);
        r.eng.setVsPlaying(true);
        r.run(0.5);
        CHECK(maxStep(r.vs) < SMOOTH * 2.0f, "salto para o outro lado da onda: %.5f", maxStep(r.vs));
        CHECK(r.eng.isVsPlaying() && std::fabs(r.vs.back() + FULL) < 0.001f, "toca cheio no trecho novo: %.3f", r.vs.back());
    }
    {   // loop durante o fade: o ganho não recomeça na volta
        Rig2s r;
        r.loadGen(20.0, [](int i) { return static_cast<int16_t>(i < 72000 ? 16384 : -16384); });
        r.eng.setVsLoop(true, 1.0f, 2.0f);
        r.eng.setVsPlaying(true);
        r.run(1.6);
        r.clear();
        r.eng.pauseVsWithFade();
        r.run(2.5);
        const size_t wrap = static_cast<size_t>(0.4 * SR);
        float step = 0.0f;
        for (size_t i = wrap - 400; i < wrap + 400; ++i) step = std::max(step, std::fabs(r.vs[i] - r.vs[i - 1]));
        CHECK(step < SMOOTH * 2.0f, "volta do loop sem estalo: %.5f", step);
        CHECK(!r.eng.isVsPlaying() && peak(r.vs, 96010) == 0.0f, "2 s no total, com loop e tudo");
        CHECK(r.pos() >= 1.0 && r.pos() <= 2.0, "dentro do loop: %.2f", r.pos());
    }
    {   // fade que alcança o fim da faixa: pausa em 0:00, sem evento
        Rig2s r;
        start(r, 3.0, 2.0);
        r.eng.pauseVsWithFade();
        r.run(2.5);
        CHECK(!r.eng.isVsPlaying() && !r.eng.isVsFading() && r.pos() == 0.0, "parou no fim da faixa");
        CHECK(r.eng.getVsNaturalEndCount() == 0, "pausa perto do fim nao carrega a proxima");
        CHECK(maxStep(r.vs) < SMOOTH && r.vs.back() == 0.0f, "sem estalo no fim: %.5f", maxStep(r.vs));
        r.eng.setVsPlaying(true);
        r.run(3.5);
        CHECK(r.eng.getVsNaturalEndCount() == 1, "tocando inteira de novo, o fim conta");
    }
    {   // troca de VS no meio
        Rig2s r;
        start(r);
        r.eng.pauseVsWithFade();
        r.run(0.5);
        r.loadFlat(5.0);
        r.run(0.5);
        CHECK(maxStep(r.vs) < SMOOTH && !r.eng.isVsPlaying() && r.pos() == 0.0, "VS novo parado em 0:00, sem estalo");
        r.clear();
        r.eng.setVsPlaying(true);
        r.run(0.1);
        CHECK(std::fabs(r.vs.front() - FULL) < 0.001f, "e toca com ganho cheio");
    }
}

/** O Click nunca passa pelo fade: mesmo volume e mesma cadência do começo ao fim. */
static void onlyTheVsFades() {
    Rig2s a;
    a.eng.setManualBpm(120.0f);
    a.loadFlat(20.0);
    a.eng.setMetronomePlaying(true);
    a.eng.setVsPlaying(true);
    a.run(1.0);
    a.eng.pauseVsWithFade();
    a.run(4.0);
    CHECK(a.eng.isMetronomePlaying(), "com o Sync Link desligado o Click segue");
    const auto o = onsets(a.click);
    CHECK(o.size() == 10, "10 tiques em 5 s, vieram %zu", o.size());
    std::vector<float> top;
    for (size_t i = 0; i < o.size(); ++i) {
        const auto s = a.click.begin() + o[i];
        top.push_back(*std::max_element(s, std::min(s + 1500, a.click.end())));
        // o tempo 1 do compasso tem acento: compara sempre com o mesmo tempo do compasso anterior
        if (i >= 4) CHECK(std::fabs(top[i] - top[i - 4]) < 0.001f, "tique %zu mudou de volume: %.4f", i, top[i]);
        if (i > 0) CHECK(std::llabs(o[i] - o[i - 1] - 24000) <= 2, "tique %zu fora do lugar", i);
    }
}

static void countInAndPreRoll() {
    Rig2s r;
    start(r);
    r.eng.setManualBpm(120.0f);
    r.eng.pauseVsWithFade();
    r.run(1.0);
    r.clear();
    r.eng.startCountIn(1, true, false);
    r.run(1.9);
    CHECK(peak(r.vs, 241) == 0.0f, "durante a contagem o VS fica mudo");
    CHECK(maxStep(r.vs) < SMOOTH, "contagem por cima do fade sem estalo: %.5f", maxStep(r.vs));
    r.clear();
    r.run(0.5);
    size_t first = 0;
    while (first < r.vs.size() && r.vs[first] == 0.0f) ++first;
    CHECK(r.eng.isVsPlaying() && first < r.vs.size() && std::fabs(r.vs[first] - FULL) < 0.001f, "parte com ganho cheio");
    // pausa durante a contagem: para na hora, sem fade pendurado
    r.eng.setVsPlaying(false);
    r.eng.startCountIn(1, true, false);
    r.run(0.5);
    r.eng.pauseVsWithFade();
    CHECK(!r.eng.isVsFading(), "nada de fade na contagem");
}

/** Play, Parar e seek disparados bem em cima do fim do fade: o último comando sempre vale. */
static void lastCommandWinsAtTheEdge() {
    Rig2s r;
    r.loadFlat(30.0);
    int lostPlay = 0, lostStop = 0;
    std::atomic<bool> stop{false};
    std::thread audio([&] {
        float buf[BURST * 2];
        while (!stop.load()) r.eng.onAudioReady(r.out.get(), buf, BURST);
    });
    auto settle = [&] { std::this_thread::sleep_for(std::chrono::microseconds(300)); };
    for (int k = 0; k < 400; ++k) {
        r.eng.seekVs(1.0f);
        r.eng.setVsPlaying(true);
        settle();
        r.eng.pauseVsWithFade();
        const double at = 2.98 + 0.00005 * (k % 400);
        while (r.eng.isVsFading() && r.eng.getVsPositionSec() < at) {}
        if (k % 2 == 0) {
            r.eng.setVsPlaying(true);
            settle();
            if (!r.eng.isVsPlaying()) ++lostPlay;
        } else {
            r.eng.setVsPlaying(false);
            settle();
            if (r.eng.isVsPlaying() || r.eng.isVsFading()) ++lostStop;
        }
    }
    stop = true;
    audio.join();
    CHECK(lostPlay == 0, "Plays perdidos: %d", lostPlay);
    CHECK(lostStop == 0, "Stops perdidos: %d", lostStop);
}

int main() {
    durations();
    changingTheDurationMidFade();
    playInTheMiddle();
    cutsAndJumps();
    onlyTheVsFades();
    countInAndPreRoll();
    lastCommandWinsAtTheEdge();
    return finish("vsfade_test (fade configuravel do VS)");
}
