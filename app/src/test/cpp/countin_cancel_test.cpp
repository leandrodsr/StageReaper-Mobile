// v7.8b-2 — contagem cancelada pelo botão do Click, no motor real.
#include "engine_host.h"

using namespace host;

/** Regressão: contagem cancelada ficava devendo o Play, e ligar só o Click soltava o VS. */
static void cancelledCountInOwesNothing() {
    Rig r;
    r.eng.setManualBpm(120.0f);
    r.loadFlat(5.0);
    r.eng.startCountIn(1, true, false);
    r.run(0.7);
    r.eng.setMetronomePlaying(false);
    r.run(0.5);
    r.eng.setMetronomePlaying(true);
    r.run(3.0);
    CHECK(!r.eng.isVsPlaying() && r.pos() == 0.0, "so o Click: o VS nao comeca sozinho");
    CHECK(r.eng.isMetronomePlaying(), "Click tocando");
}

int main() {
    cancelledCountInOwesNothing();
    return finish("countin_cancel_test (contagem cancelada)");
}
