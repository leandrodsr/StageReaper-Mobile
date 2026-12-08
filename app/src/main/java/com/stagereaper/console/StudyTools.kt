package com.stagereaper.console

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * v7.2.2 — ferramentas de estudo do Estúdio (estilo Songsterr), em Kotlin puro (testadas em `StudyToolsTest`).
 * O Palco não usa nada daqui.
 */
object StudyTools {
    const val MIN_SEMIS = -6
    const val MAX_SEMIS = 6

    fun clampSemis(s: Int): Int = s.coerceIn(MIN_SEMIS, MAX_SEMIS)
    fun semisLabel(s: Int): String = when {
        s > 0 -> "+$s"
        s < 0 -> "$s"
        else -> "0"
    }

    // ---------------- Count-in de 1 compasso ----------------

    class CountInPlan(val beats: Int, val beatSec: Double)

    /**
     * Um compasso de contagem no andamento do VS NA POSIÇÃO do Play, já na velocidade de estudo.
     * Compassos compostos (6/8, 9/8, 12/8) contam em semínima pontuada; os demais, na unidade do compasso.
     */
    fun countInPlan(quarterSec: Double, num: Int, den: Int, rate: Float): CountInPlan {
        val n = num.coerceIn(1, 16)
        val d = if (den in listOf(1, 2, 4, 8, 16)) den else 4
        val compound = d == 8 && n >= 6 && n % 3 == 0
        val beats = if (compound) n / 3 else n
        val unitQuarters = if (compound) 1.5 else 4.0 / d
        val q = if (quarterSec.isFinite() && quarterSec > 0.0) quarterSec else 0.5
        val beatSec = (q * unitQuarters / rate.coerceIn(0.25f, 2f)).coerceIn(0.08, 3.0)
        return CountInPlan(beats.coerceIn(1, 16), beatSec)
    }

    /** Duração da semínima (s) do mapa na posição [posSec] (ou pelo [fallbackBpm] sem mapa). */
    fun quarterSecAt(frames: DoubleArray?, quarterPos: DoubleArray?, posSec: Double, fallbackBpm: Double): Double {
        val fb = 60.0 / fallbackBpm.coerceIn(20.0, 400.0)
        if (frames == null || quarterPos == null || frames.size < 2 || quarterPos.size != frames.size) return fb
        val f = posSec * 48000.0
        var i = frames.indexOfFirst { it > f } - 1
        if (i < 0) i = 0
        if (i >= frames.size - 1) i = frames.size - 2
        val dq = quarterPos[i + 1] - quarterPos[i]
        val df = frames[i + 1] - frames[i]
        if (dq <= 1e-9 || df <= 0.0) return fb
        return (df / 48000.0 / dq).takeIf { it in 0.1..3.0 } ?: fb
    }

    // ---------------- Speed Trainer ----------------

    /** +[stepPct]% a cada volta do loop A–B, de [startPct] até o teto [ceilPct] (inclusive). */
    class SpeedTrainer(startPct: Int, ceilPct: Int, val stepPct: Int = 5) {
        val startPct: Int = startPct.coerceIn(MIN_PCT, MAX_PCT)
        val ceilPct: Int = ceilPct.coerceIn(this.startPct, MAX_PCT)
        var pct: Int = this.startPct
            private set
        var laps: Int = 0
            private set
        val atCeiling: Boolean get() = pct >= ceilPct

        /** Uma volta completa: devolve a nova velocidade (%). No teto ela fica parada. */
        fun onLap(): Int {
            laps++
            pct = min(ceilPct, pct + stepPct.coerceAtLeast(1))
            return pct
        }

        fun reset() { pct = startPct; laps = 0 }
        val rate: Float get() = pct / 100f
        fun label(): String = "$pct% → $ceilPct%"

        companion object {
            const val MIN_PCT = 40
            const val MAX_PCT = 120
        }
    }

    /**
     * O playhead voltou de B para A (uma volta do loop)? [prev]/[now] em segundos, lidos pela tela a cada quadro.
     * Seek manual para trás fora da borda do loop não conta.
     */
    fun loopWrapped(prev: Float, now: Float, loopStart: Float, loopEnd: Float): Boolean {
        if (loopEnd <= loopStart) return false
        val tol = max(0.35f, (loopEnd - loopStart) * 0.08f).coerceAtMost(1.0f)
        return now + 0.2f < prev && prev >= loopEnd - tol && now <= loopStart + tol
    }

    // ---------------- Editor rápido na TAB ----------------

    /** Corda 1 = a mais GRAVE (convenção do alphaTab); casa 0 = solta. */
    data class Fingering(val string: Int, val fret: Int)

    /** Mesma nota em outra corda ([delta] = +1 corda mais aguda). null se a casa não existir ou a corda estiver ocupada. */
    fun moveString(f: Fingering, delta: Int, tuningLowToHigh: IntArray, maxFret: Int, occupied: Set<Int> = emptySet()): Fingering? {
        if (f.string !in 1..tuningLowToHigh.size) return null
        val pitch = tuningLowToHigh[f.string - 1] + f.fret
        val s = f.string + delta
        if (s !in 1..tuningLowToHigh.size || s in occupied) return null
        val fret = pitch - tuningLowToHigh[s - 1]
        return if (fret in 0..maxFret) Fingering(s, fret) else null
    }

    /** Casa ±[delta] na mesma corda (muda a nota em semitons). null fora do braço. */
    fun shiftFret(f: Fingering, delta: Int, maxFret: Int): Fingering? =
        (f.fret + delta).takeIf { it in 0..maxFret }?.let { Fingering(f.string, it) }

    fun noteName(midi: Int): String {
        val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        return names[((midi % 12) + 12) % 12] + (midi / 12 - 1)
    }

    // ---------------- Chave A/B: stem da pista × synth da TAB ----------------

    enum class AbSide(val label: String) { OFF("A/B desligado"), STEM("A · Stem da pista"), SYNTH("B · Synth da TAB") }

    /** Qual stem corresponde à pista da partitura (nome, programa GM, bateria). Sempre devolve um índice válido. */
    fun stemForTrack(trackName: String, program: Int, percussion: Boolean, stems: List<String>): Int {
        if (stems.isEmpty()) return -1
        val n = trackName.lowercase(Locale.ROOT)
        fun idx(vararg names: String): Int = names.asSequence().map { stems.indexOf(it) }.firstOrNull { it >= 0 } ?: -1
        val want = when {
            percussion || n.contains("bateria") || n.contains("drum") || n.contains("perc") -> idx("drums")
            n.contains("voz") || n.contains("vocal") || n.contains("voice") || n.contains("canto") || program in 52..54 -> idx("vocals")
            n.contains("baixo") || n.contains("bass") || program in 32..39 -> idx("bass")
            n.contains("piano") || n.contains("teclado") || n.contains("keys") || n.contains("órgão") || n.contains("organ") ||
                program in 0..23 -> idx("piano", "other")
            n.contains("guit") || n.contains("violão") || n.contains("gtr") || program in 24..31 -> idx("guitar", "other")
            else -> idx("other")
        }
        return if (want >= 0) want else max(0, stems.indexOf("other"))
    }

    /** Lado A: só o stem da pista soa (Solo), sem mexer na mistura salva do músico. */
    fun abStemMix(n: Int, stemIdx: Int): StudioStems.Mix {
        val m = StudioStems.Mix.unity(n)
        if (stemIdx in 0 until n) m.solo[stemIdx] = true
        return m
    }

    fun pctLabel(rate: Float): String = "${(rate * 100).roundToInt()}%"
}
