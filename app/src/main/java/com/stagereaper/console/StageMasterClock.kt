package com.stagereaper.console

import java.util.Locale
import kotlin.math.abs

/**
 * v7.5 — relógio mestre e soberania do controle manual (puro, testado na JVM).
 *
 * Auditoria (detalhes no CRONOGRAMA): clique, count-in, VS e gravação da Cabine saem do MESMO callback do Oboe e são
 * posicionados por contagem de quadros (relógios 1–4 do AudioEngine.cpp, sem acumulador em float); o MP4 usa o
 * timestamp do Oboe + corretor de deriva (v7.3); a partitura lê a posição do VS a cada quadro de tela. Dois achados
 * corrigidos aqui, sem mexer no motor nativo:
 *  1) o Auto-Sync ficava preso na fonte "VS" (o Kotlin nunca escolhia a fonte): sem VS ele não ouvia nada ao vivo;
 *  2) a posição do VS anda em degraus do tamanho do bloco do callback — o cursor da partitura tremia até 1 bloco.
 */
object AutoSyncSourcePolicy {
    /** Com VS tocando: o Auto-Sync segue o MAPA do VS (microfone fora, o PA não puxa o clique). Sem VS: entrada ao vivo. */
    fun sourceFor(autoSync: Boolean, vsPlaying: Boolean): Int =
        if (autoSync && !vsPlaying) NativeAudioBridge.AUTO_SYNC_SOURCE_INPUT else NativeAudioBridge.AUTO_SYNC_SOURCE_VS

    fun toggleMessage(enabled: Boolean, vsPlaying: Boolean, inputActive: Boolean): String = when {
        !enabled -> "Auto-Sync desligado: BPM travado (tempo manual)"
        vsPlaying -> "Auto-Sync ligado: o Click segue o mapa do VS (microfone desligado para o retorno não puxar o tempo)"
        inputActive -> "Auto-Sync ao vivo ligado: o Click acompanha a banda pela entrada IN (-1, +1, TAP ou BPM digitado travam)"
        else -> "Auto-Sync ligado: ligue a entrada IN para ele ouvir a banda ao vivo"
    }
}

/** Aplica a política no motor só quando muda (setAutoSyncSource zera o detector). Chamado a cada passo do StageTransportPoller. */
object AutoSyncSourceGuard {
    private var applied = -1

    fun tick(autoSync: Boolean, vsPlaying: Boolean) {
        val want = AutoSyncSourcePolicy.sourceFor(autoSync, vsPlaying)
        if (want != applied) {
            applied = want
            NativeAudioBridge.setAutoSyncSource(want)
        }
    }
}

/** -1, +1, ÷2, ×2, TAP e BPM digitado: sempre desligam o Auto-Sync e travam o andamento escolhido. */
object ManualTempoRule {
    class Decision(val bpm: Float, val autoSync: Boolean, val announce: Boolean)

    fun decide(requested: Float, autoSyncWasOn: Boolean): Decision =
        Decision(if (requested.isFinite()) requested.coerceIn(30f, 300f) else 120f, autoSync = false, announce = autoSyncWasOn)
}

/**
 * v7.6.2 — BPM do motor ao carregar a música. O .beatmap confiável do VS vence o BPM antigo salvo na música: no S25
 * o Kamelot tinha "85" salvo, o Auto-Sync começa desligado e o motor tocava o Relógio 3 a 85 com o mapa de 169,994
 * carregado. Sem mapa confiável: BPM da música > BPM salvo do VS > padrão da banda > 120.
 */
object StageTempoResolve {
    const val IGNORE_DIFF_BPM = 0.5f
    private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

    /** Aviso discreto do Palco quando um BPM legado da música foi ignorado (null = nada a avisar). */
    val notice = androidx.compose.runtime.mutableStateOf<String?>(null)

    fun resolve(songManual: Float?, trustedMap: Float?, savedTrack: Float?, bandDefault: Float?): Float {
        val map = trustedMap?.takeIf { it in 30f..300f }
        val song = songManual?.takeIf { it in 30f..300f }
        notice.value = if (map != null && song != null && abs(song - map) > IGNORE_DIFF_BPM) {
            "BPM salvo da música (${trim(song)}) ignorado: mapa ${String.format(PT_BR, "%.3f", map)}"
        } else null
        return map ?: song ?: savedTrack?.takeIf { it in 30f..300f } ?: bandDefault?.takeIf { it in 30f..300f } ?: 120f
    }

    private fun trim(v: Float): String =
        if (abs(v - Math.round(v)) < 0.005f) Math.round(v).toString() else String.format(PT_BR, "%.2f", v)
}

/** TAP: média dos últimos 4 toques dentro de 2,5 s (mesma regra da v7.4); 1º toque só trava. */
object TapTempo {
    const val WINDOW_MS = 2500L
    const val MIN_INTERVAL_MS = 180f

    class Step(val taps: List<Long>, val bpm: Float?)

    fun tap(taps: List<Long>, nowMs: Long): Step {
        val recent = (taps + nowMs).filter { nowMs - it < WINDOW_MS }.takeLast(4)
        if (recent.size < 2) return Step(recent, null)
        val avg = (recent.last() - recent.first()).toFloat() / (recent.size - 1)
        return Step(recent, if (avg > MIN_INTERVAL_MS) 60000f / avg else null)
    }
}

/**
 * Cursor da partitura sem os degraus do callback: a posição avança pelo relógio de quadros da tela × velocidade e é
 * puxada para a posição real do motor a cada bloco novo (ganho 0,25). Seek, pausa, loop ou erro > [snapMs] = salto.
 */
class PlayheadSmoother(private val snapMs: Double = 40.0) {
    private var est = Double.NaN
    private var lastNs = 0L
    private var lastRaw = Double.NaN

    fun update(rawMs: Double, frameNs: Long, playing: Boolean, speed: Double): Double {
        if (!playing || est.isNaN()) {
            est = rawMs
            lastNs = frameNs
            lastRaw = rawMs
            return rawMs
        }
        val dtMs = ((frameNs - lastNs) / 1_000_000.0).coerceIn(0.0, 100.0)
        lastNs = frameNs
        est += dtMs * speed
        val err = rawMs - est
        if (abs(err) > snapMs) {
            est = rawMs
        } else if (rawMs != lastRaw) {
            est += 0.25 * err
        }
        lastRaw = rawMs
        // nunca à frente do que o motor já renderizou + 1 bloco típico, nunca atrás do último bloco
        est = est.coerceIn(rawMs - 1.0, rawMs + snapMs / 2)
        return est
    }
}

/** Textos das edições do MAPA DO VS (fora do StageReaperApp). */
object StageMapEditText {
    fun failure(edit: StageMapEdit): String = when (edit) {
        is StageMapEdit.Candidate -> String.format(Locale.US, "Não foi possível montar a grade de %.1f BPM para esta faixa.", edit.candidate.bpm)
        is StageMapEdit.TypedBpm -> String.format(Locale.US, "Não foi possível montar a grade de %.2f BPM para esta faixa.", edit.bpm)
        StageMapEdit.Fixed -> "Mapa automático antigo inválido (BPM errado): toque em Recalcular grade antes de fixar o andamento."
        StageMapEdit.Variable -> "Mapa automático antigo inválido ou ausente: toque em Recalcular grade."
        is StageMapEdit.Meter -> "Não foi possível trocar o compasso (mapa sem batidas)."
        is StageMapEdit.Rotate, is StageMapEdit.Crave, is StageMapEdit.Nudge -> "Não foi possível mover a grade (mapa sem batidas suficientes)."
    }

    fun done(edit: StageMapEdit, applied: BeatMapPayload): String = when (edit) {
        is StageMapEdit.Candidate -> String.format(Locale.US, "Mapa revisado: %.1f BPM (%s) salvo nesta faixa", applied.bpm, edit.candidate.ratioLabel)
        is StageMapEdit.TypedBpm -> String.format(Locale.US, "BPM digitado: %s, andamento fixo salvo nesta faixa", trimBpm(edit.bpm))
        StageMapEdit.Fixed -> String.format(Locale.US, "Andamento Fixo: %.1f BPM (grade reta a partir do Tempo 1)", applied.bpm)
        StageMapEdit.Variable -> "Mapa Variável: o Click segue as batidas reais do VS"
        is StageMapEdit.Meter -> "Compasso: " + (edit.num?.let { "$it/${edit.den}" } ?: "automático (4/4 + 12/8 por seção)") + " — andamento mantido"
        is StageMapEdit.Rotate -> "Tempo 1 ${if (edit.beats < 0) "1 tempo antes" else "1 tempo depois"} — batidas e BPM mantidos"
        is StageMapEdit.Crave -> "Tempo 1 cravado no toque (${formatSecWithMs((edit.tapFrame / 48000.0).toFloat())}) — BPM mantido"
        is StageMapEdit.Nudge -> String.format(Locale.US, "Grade deslocada %+.0f ms — BPM mantido", edit.ms)
    }

    /**
     * V7.5 (S25): BPM em 2 casas pelo valor DECIMAL (169.995 → 170.00). `Math.round(v * 100) / 100` dava 169.99:
     * 169.995 × 100 = 16999.4999… em binário.
     */
    fun roundBpm2(v: Double): Double =
        if (!v.isFinite()) v else java.math.BigDecimal(v.toString()).setScale(2, java.math.RoundingMode.HALF_UP).toDouble()

    fun trimBpm(v: Double): String = if (abs(v - Math.rint(v)) < 1e-9) String.format(Locale.US, "%.1f", v) else String.format(Locale.US, "%.2f", v)
}
