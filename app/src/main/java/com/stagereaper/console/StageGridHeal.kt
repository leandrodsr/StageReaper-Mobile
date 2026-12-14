package com.stagereaper.console

import org.json.JSONObject
import kotlin.math.abs

/**
 * v7.5.1 — auto-cura do mapa corrompido pelo vazamento do modo variável (AudioEngine.cpp, antes da v7.5.1).
 *
 * Assinatura (auditoria de 13/12): as duas metades medidas pelo próprio analisador concordam (146,2 / 146,1), mas o BPM
 * principal publicado fica > 1,5% fora delas (142,85). Nenhuma música real produz isso: com mudança real de
 * andamento as metades discordam.
 *
 * Decisão para um VS com revisão manual salva em cima desse mapa:
 *  - [Decision.AUTO_HEAL]: a revisão só herdou o BPM errado (candidato do mesmo pulso, Andamento Fixo/Variável, Tempo 1
 *    num mapa errado) → troca sozinha pela grade unificada, sem perguntar;
 *  - [Decision.ASK]: edição intencional (BPM digitado, outra oitava, compasso escolhido) → mantém e pede confirmação.
 */
object StageGridHeal {
    const val HALVES_AGREE = 0.015
    const val PRIMARY_OFF = 0.015

    enum class Decision { NONE, AUTO_HEAL, ASK }

    /** Ações manuais que exprimem vontade do músico (não só herdaram o BPM corrompido). */
    private val INTENTIONAL = setOf("typedBpm", "meter", "meterAuto")

    fun isCorrupted(map: BeatMapPayload?): Boolean {
        if (map == null) return false
        val f = map.firstHalfBpm
        val s = map.secondHalfBpm
        if (f <= 0f || s <= 0f || map.bpm <= 0f) return false
        val halves = (f + s) / 2.0
        if (abs(f - s) / minOf(f, s) > HALVES_AGREE) return false
        return abs(map.bpm - halves) / halves > PRIMARY_OFF
    }

    fun lastAction(map: BeatMapPayload?): String =
        runCatching { JSONObject(map?.rawJson ?: "").optJSONObject("manualEdit")?.optString("lastAction").orEmpty() }.getOrDefault("")

    /** [manual]: revisão salva (válida para este áudio); [auto]: detecção automática guardada. */
    fun decide(manual: BeatMapPayload?, auto: BeatMapPayload?): Decision {
        if (manual == null) return if (isCorrupted(auto)) Decision.AUTO_HEAL else Decision.NONE
        val corruptedBase = isCorrupted(auto) || isCorrupted(manual)
        if (!corruptedBase) return if (isOutdatedVariable(manual)) Decision.AUTO_HEAL else Decision.NONE
        val ref = (if (isCorrupted(auto)) auto else manual) ?: return Decision.NONE
        val samePulse = abs(manual.bpm - ref.bpm) <= 0.15f
        return if (samePulse && lastAction(manual) !in INTENTIONAL) Decision.AUTO_HEAL else Decision.ASK
    }

    /**
     * v7.5.2: "Mapa Variável" escolhido sobre a grade unificada de uma versão anterior (sem o filtro anti-jitter do 12/8).
     * Agora o Mapa Variável é o padrão da grade unificada: a escolha é refeita sozinha na grade nova.
     */
    fun isOutdatedVariable(manual: BeatMapPayload?): Boolean {
        if (manual == null || lastAction(manual) != "variableMap") return false
        val engine = runCatching { JSONObject(manual.rawJson).optString("gridEngine") }.getOrDefault("")
        return engine.startsWith("beat_this+adtof/") && engine != UnifiedGrid.ENGINE
    }

    /** BPM para o Andamento Fixo: o do mapa automático saudável (grade unificada/ajustada), senão o do mapa atual. */
    fun healthyFixedBpm(base: BeatMapPayload, auto: BeatMapPayload?): Double? {
        if (isCorrupted(auto)) return null
        val a = auto?.takeIf { !isCorrupted(it) && it.timeSigDenominator == base.timeSigDenominator && it.bpm > 0f }
        if (a != null && abs(a.bpm - base.bpm) / base.bpm < 0.04f) return StageMapEdits.pulseBpm(a)
        return if (isCorrupted(base)) null else StageMapEdits.pulseBpm(base)
    }
}

/** v7.5.1 — título completo da faixa para o relatório e a partitura (o nome da música no Setlist pode ser curto). */
object TxTitle {
    private val TRACK_NO = Regex("^(\\s*\\d{1,3}\\s*[-._)]\\s*)+")
    private val EXT = Regex("\\.(mp3|wav|flac|m4a|aac|ogg|pcm)$", RegexOption.IGNORE_CASE)

    fun clean(vsTitle: String?): String = (vsTitle ?: "").replace('_', ' ').replace(EXT, "").replace(TRACK_NO, "")
        .replace(Regex("\\s+"), " ").trim()

    /** Usa o título do VS (sem número de faixa e extensão) quando o da música é vazio ou só um pedaço dele. */
    fun full(songTitle: String?, vsTitle: String?): String {
        val song = (songTitle ?: "").trim()
        val vs = clean(vsTitle)
        if (vs.isEmpty()) return song
        if (song.isEmpty()) return vs
        return if (vs.length > song.length && vs.lowercase().contains(song.lowercase())) vs else song
    }
}
