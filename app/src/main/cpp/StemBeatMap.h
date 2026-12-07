// v7.1 (Frente 6a) — "Recalibrar BPM / Tempo 1 com stems": roda o MESMO analisador do Palco
// (SmartBeatFlywheel::analyzeVsPcm) sobre o stem de bateria (+ baixo) já separado pela IA e devolve um .beatmap v5
// no formato que AudioEngine::importVsBeatMapJson aceita. Não toca no motor nem na faixa carregada: o resultado só
// vira o mapa da música depois da confirmação do usuário (caminho de edição manual com fingerprint).
#pragma once

#include <cmath>
#include <cstdint>
#include <sstream>
#include <string>
#include <vector>

#include "SmartBeatFlywheel.hpp"

namespace stagereaper {

/** JSON v5 (amostras a 48 kHz na linha do tempo do VS). Sem NaN/Inf: o Kotlin lê com org.json. */
inline std::string vsBeatMapToJsonV5(const VsBeatMap& m, int64_t trackFrames, const char* lastAction) {
    std::ostringstream o;
    o.precision(6);
    o << std::fixed;
    auto num = [](double v) { return std::isfinite(v) ? v : 0.0; };
    auto pct = [&](float v) { return num(std::max(0.0, std::min(100.0, static_cast<double>(v)))); };
    auto b = [](bool v) { return v ? "true" : "false"; };
    o << "{\n";
    o << "  \"schema\": \"stagereaper.beatmap\",\n";
    o << "  \"version\": " << kBeatMapPayloadVersion << ",\n";
    o << "  \"sampleRate\": " << kBeatMapSampleRate << ",\n";
    o << "  \"timeUnit\": \"samples48k\",\n";
    o << "  \"trackFrames\": " << trackFrames << ",\n";
    o << "  \"source\": \"manual\",\n";
    o << "  \"primaryBpm\": " << num(m.primaryBpm) << ",\n";
    o << "  \"firstBeatSample\": " << m.firstBeatSample << ",\n";
    o << "  \"detectedSubdivision\": " << m.detectedSubdivision << ",\n";
    o << "  \"primaryTimeSigNumerator\": " << m.primaryTimeSigNumerator << ",\n";
    o << "  \"primaryTimeSigDenominator\": " << m.primaryTimeSigDenominator << ",\n";
    o << "  \"lockMode\": " << m.lockMode << ",\n";
    o << "  \"compoundSixEightFeel\": " << m.compoundSixEightFeel << ",\n";
    o << "  \"regularityScore\": " << num(m.regularityScore) << ",\n";
    o << "  \"intervalOutlierRatio\": " << num(m.intervalOutlierRatio) << ",\n";
    o << "  \"isUserVerified\": true,\n";
    o << "  \"hasMeterChanges\": " << b(m.hasMeterChanges) << ",\n";
    o << "  \"hasSubdivisionChanges\": " << b(m.hasSubdivisionChanges) << ",\n";
    o << "  \"rhythmicConfidenceHigh\": " << b(m.rhythmicConfidenceHigh) << ",\n";
    o << "  \"firstAudibleSample\": " << m.firstAudibleSample << ",\n";
    o << "  \"gridAnchorSample\": " << (m.beatSamples.empty() ? 0 : m.beatSamples.front()) << ",\n";
    o << "  \"downbeatSample\": " << m.firstBeatSample << ",\n";
    o << "  \"noiseFloorDb\": " << num(m.noiseFloorDb) << ",\n";
    o << "  \"signalFloorDb\": " << num(m.signalFloorDb) << ",\n";
    o << "  \"adherencePct\": " << pct(m.adherencePct) << ",\n";
    o << "  \"stabilityPct\": " << pct(m.stabilityPct) << ",\n";
    o << "  \"confidencePct\": " << pct(m.confidencePct) << ",\n";
    o << "  \"firstHalfBpm\": " << num(m.firstHalfBpm) << ",\n";
    o << "  \"secondHalfBpm\": " << num(m.secondHalfBpm) << ",\n";
    o << "  \"tempoChangeCount\": " << m.tempoChangeCount << ",\n";
    o << "  \"meterChangeCount\": " << m.meterChangeCount << ",\n";
    o << "  \"bpmUnit\": \"quarter\",\n";
    o << "  \"tempoDriftMs\": " << num(m.tempoDriftMs) << ",\n";
    o << "  \"autoFollowsDrift\": " << b(m.autoFollowsDrift) << ",\n";
    o << "  \"phaseLockRatio\": " << num(m.phaseLockRatio) << ",\n";
    o << "  \"pulseSalience\": " << num(m.pulseSalience) << ",\n";
    o << "  \"manualEdit\": {\"edited\": true, \"lastAction\": \"" << lastAction << "\", \"bpm\": " << num(m.primaryBpm)
      << ", \"downbeatSample\": " << m.firstBeatSample << ", \"phaseShiftMs\": 0.0, \"tempoFactor\": 1.0},\n";
    auto arr = [&o](const char* name, const auto& v, bool comma) {
        o << "  \"" << name << "\": [";
        for (size_t i = 0; i < v.size(); ++i) { if (i) o << ","; o << v[i]; }
        o << "]" << (comma ? ",\n" : "\n");
    };
    arr("beatFrames", m.beatSamples, true);
    arr("localBpms", m.localBpms, true);
    arr("barNumbers", m.barNumbers, true);
    arr("beatInBars", m.beatInBars, true);
    arr("timeSigNumerators", m.timeSigNumerators, true);
    arr("timeSigDenominators", m.timeSigDenominators, true);
    arr("localSubdivisions", m.localSubdivisions, false);
    o << "}";
    return o.str();
}

/**
 * Bateria (+ baixo a −6 dB, ajuda o Tempo 1) já em 48 kHz mono → .beatmap v5. "" se o mapa não for utilizável
 * (menos de 4 batidas, áudio curto/silencioso).
 */
inline std::string stemBeatMapJson(const std::vector<float>& drums48, const std::vector<float>& bass48, int64_t trackFrames,
                                   int sixEightPref) {
    if (drums48.size() < static_cast<size_t>(kBeatMapSampleRate * 3)) return "";
    std::vector<float> mono(drums48);
    for (size_t i = 0; i < mono.size() && i < bass48.size(); ++i) mono[i] += 0.5f * bass48[i];
    for (float& v : mono) if (!std::isfinite(v)) v = 0.0f;
    VsBeatMap m = SmartBeatFlywheel::analyzeVsPcm(mono.data(), static_cast<int64_t>(mono.size()), 1, kBeatMapSampleRate, false,
                                                  sixEightPref);
    if (!m.valid || m.beatSamples.size() < 4) return "";
    return vsBeatMapToJsonV5(m, trackFrames > 0 ? trackFrames : static_cast<int64_t>(mono.size()), "stems");
}

}  // namespace stagereaper
