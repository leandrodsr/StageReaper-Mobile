package com.stagereaper.console

import org.json.JSONObject

/**
 * v7.6.3 — regras puras do cache da grade unificada (testes JVM em StageV763Test).
 *
 * Causa do 85 BPM na v7.6.2 (auditoria de 14/12): o Palco lê o mapa que está no MOTOR, e o motor ficava com o mapa
 * nativo de 85 em três caminhos do [StageGridUnifier]: cache antigo com o JSON nativo (pasta v761, gravado pela v7.6.1),
 * análise sem resultado (o `nativeJson` ainda ia para o cache) e timeout (nada importado). O painel mostrava o
 * automático unificado salvo na faixa (169,994), o Palco abria em 85.
 *
 *  - o cache só aceita/grava grade unificada (`gridEngine` = beat_this+adtof/…);
 *  - sem resultado ou timeout: o automático unificado salvo para o MESMO áudio vira reserva;
 *  - BPM inicial e Play durante a análise: o do mapa salvo, não o `manualBpm` legado da música.
 */
object StageGridCache {
    const val DIR = "grid_unified_v763"
    const val ENGINE_PREFIX = "beat_this+adtof/"
    private const val DIR_PREFIX = "grid_unified_"

    /** Grade unificada automática (nunca revisão manual nem o JSON do analisador nativo). */
    fun isUnified(json: String?): Boolean {
        if (json.isNullOrBlank()) return false
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return false
        return o.optString("gridEngine").startsWith(ENGINE_PREFIX) && !o.optBoolean("isUserVerified", false)
    }

    /** O que pode ir para o arquivo de cache: só o escolhido pela cadeia unificada. */
    fun cacheable(chosenJson: String?): String? = chosenJson?.takeIf { isUnified(it) }

    /** Pastas de cache de versões anteriores em `files/` (só caches; revisões manuais ficam no workspace). */
    fun isLegacyDir(name: String): Boolean = name.startsWith(DIR_PREFIX) && name != DIR

    /** Reserva para timeout / sem resultado: o automático unificado salvo para ESTE áudio (fingerprint igual). */
    fun fallback(savedAutoJson: String?, savedFingerprint: String, currentFingerprint: String): String? =
        savedAutoJson?.takeIf { currentFingerprint.isNotBlank() && savedFingerprint == currentFingerprint && isUnified(it) }

    /** BPM salvo da faixa que vale antes da análise: revisão manual válida, senão o automático unificado confiável. */
    fun savedBpm(track: VsTrackItem?): Float? {
        if (track == null) return null
        val manual = track.manualBeatMap?.takeIf { track.isManualBeatMapValidFor() }
        val map = manual ?: track.autoBeatMap?.takeIf { it.isTrusted && isUnified(track.autoBeatMapPayload) }
        return map?.bpm?.takeIf { it in 30f..300f }
    }

    /** BPM inicial do Palco (MainActivity): mapa salvo do VS > BPM legado da música > banda > 120. */
    fun initialBpm(song: SongItem?, band: BandProfile?, track: VsTrackItem?): Float =
        savedBpm(track) ?: song?.manualBpm ?: band?.defaultBpm ?: 120f

    /** Play durante a análise: o motor ainda está no mapa nativo; vale o BPM do mapa salvo, se houver. */
    fun playBpm(engineMapBpm: Float, pendingSavedBpm: Float?): Float =
        pendingSavedBpm?.takeIf { it in 30f..300f } ?: engineMapBpm

    /** Áudios cuja análise terminou sem resultado nesta sessão: não reanalisa a cada carga (só "Recalcular grade"). */
    class Session {
        private val noResult = HashSet<String>()
        @Synchronized fun markNoResult(path: String) { noResult.add(path) }
        @Synchronized fun skip(path: String): Boolean = path in noResult
        @Synchronized fun forget(path: String) { noResult.remove(path) }
    }
}
