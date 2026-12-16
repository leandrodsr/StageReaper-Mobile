#pragma once
// v7.6.2 — quando o clique segue o MAPA (Relógio 2) com o Auto-Sync desligado. Antes: |BPM manual − BPM do mapa|
// ≤ 0,05. Um BPM arredondado (170 × 169,994; 121 × 121,39) caía no Relógio 3 — grade reta no BPM manual — e derivava
// ~56 ms por minuto (simulação do motor). Agora até 0,5 BPM é "o andamento do mapa"; −1 / +1 / TAP (≥ 1 BPM)
// continuam sendo troca intencional de andamento (Relógio 3). Teste de host: app/src/test/cpp/mapclock_test.cpp.
#include <cmath>

namespace stagereaper {
namespace mapclock {

constexpr float kMapTempoToleranceBpm = 0.5f;

inline bool lockedAtMapTempo(float manualBpm, float mapBpm) {
    return std::isfinite(manualBpm) && std::isfinite(mapBpm) && std::fabs(manualBpm - mapBpm) <= kMapTempoToleranceBpm;
}

}  // namespace mapclock
}  // namespace stagereaper
