package com.stagereaper.console

import alphaTab.model.Automation
import alphaTab.model.AutomationType
import alphaTab.model.MasterBar
import alphaTab.model.Score
import alphaTab.model.SyncPointData
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

/**
 * v7.0 Estúdio — ponte entre o `.beatmap` v5 (frames reais do VS a 48 kHz) e a partitura do alphaTab.
 *
 * Gera um sync point por compasso tocado (com repetições e casas de 1ª/2ª vez), em milissegundos da linha
 * do tempo ORIGINAL do VS. O alphaTab (modo External Media) usa esses pontos para converter a posição real
 * do motor Oboe em posição na partitura: o cursor nunca depende de timer de UI nem do tempo do arquivo GP.
 */
object ScoreSync {
    private const val SAMPLE_RATE = 48000.0
    private const val TICKS_PER_QUARTER = 960.0
    private const val MAX_PLAYED_BARS = 4096

    /**
     * Grade de batidas do VS em "semínimas": [quarterPos] é a posição musical de cada batida (0 = Tempo 1 do
     * mapa) e [frames] o frame real a 48 kHz. Funciona para 4/4, 3/4, 6/8 em colcheias ou pontuado e
     * mudanças de compasso, porque cada batida vale (compasso em semínimas / pulsos do compasso).
     */
    class BeatGrid(
        val frames: DoubleArray,
        val quarterPos: DoubleArray,
        /** Duração (semínimas) do compasso primário do mapa — unidade do deslocamento em compassos. */
        val barQuarters: Double
    ) {
        val size: Int get() = frames.size

        /** Frame (48 kHz) da posição musical [q], interpolando entre batidas e extrapolando nas pontas. */
        fun frameAtQuarter(q: Double): Double {
            val n = frames.size
            if (n == 1) return frames[0]
            if (q <= quarterPos[0]) return extrapolate(0, 1, q)
            if (q >= quarterPos[n - 1]) return extrapolate(n - 2, n - 1, q)
            var lo = 0
            var hi = n - 1
            while (hi - lo > 1) {
                val mid = (lo + hi) ushr 1
                if (quarterPos[mid] <= q) lo = mid else hi = mid
            }
            return extrapolate(lo, hi, q)
        }

        private fun extrapolate(a: Int, b: Int, q: Double): Double {
            val dq = quarterPos[b] - quarterPos[a]
            if (dq <= 1e-9) return frames[a]
            return frames[a] + (q - quarterPos[a]) * (frames[b] - frames[a]) / dq
        }

        companion object {
            /** Lê `beatFrames`/`barNumbers`/compassos do JSON canônico do `.beatmap`. Null se inutilizável. */
            fun fromBeatMapJson(rawJson: String?): BeatGrid? {
                if (rawJson.isNullOrBlank()) return null
                return runCatching {
                    val obj = JSONObject(rawJson)
                    if (obj.optInt("sampleRate", 48000) != 48000) return null
                    val beatArr = obj.optJSONArray("beatFrames") ?: return null
                    val n = beatArr.length()
                    if (n < 4) return null
                    val frames = DoubleArray(n) { beatArr.optDouble(it, Double.NaN) }
                    if (frames.any { !it.isFinite() }) return null
                    for (i in 1 until n) if (frames[i] <= frames[i - 1]) return null

                    val primaryNum = obj.optInt("primaryTimeSigNumerator", 4).coerceIn(1, 16)
                    val primaryDen = obj.optInt("primaryTimeSigDenominator", 4).let { if (it == 8) 8 else 4 }
                    val bars = intArrayOrNull(obj.optJSONArray("barNumbers"), n)
                    val nums = intArrayOrNull(obj.optJSONArray("timeSigNumerators"), n)
                    val dens = intArrayOrNull(obj.optJSONArray("timeSigDenominators"), n)

                    // Duração em semínimas de cada batida = compasso / pulsos daquele compasso
                    val beatQuarters = DoubleArray(n)
                    var i = 0
                    while (i < n) {
                        var j = i + 1
                        if (bars != null) {
                            while (j < n && bars[j] == bars[i]) j++
                        } else {
                            j = minOf(n, i + primaryNum)
                        }
                        val num = (nums?.get(i) ?: primaryNum).coerceIn(1, 16)
                        val den = (dens?.get(i) ?: primaryDen).let { if (it == 8) 8 else 4 }
                        val barQ = num * 4.0 / den
                        // Compasso incompleto (início/fim do mapa): usa os pulsos de um compasso cheio
                        // v6.6 (E4): sem barNumbers (grade neural / grade da transcrição) o último grupo também é
                        // compasso incompleto — antes as 1–3 batidas finais valiam 2–4 semínimas cada
                        val pulses = if ((bars != null && (i == 0 || j == n)) || (bars == null && j == n)) {
                            max(j - i, pulsesForMeter(num, den, j - i))
                        } else {
                            j - i
                        }
                        val perBeat = barQ / pulses.coerceAtLeast(1)
                        for (k in i until j) beatQuarters[k] = perBeat
                        i = j
                    }

                    // Tempo 1 = batida mais próxima do downbeat (firstBeatSample) publicado pelo motor
                    val downbeat = obj.optLong("downbeatSample", obj.optLong("firstBeatSample", frames[0].toLong()))
                    var zeroIdx = 0
                    var best = Double.MAX_VALUE
                    for (k in 0 until n) {
                        val d = kotlin.math.abs(frames[k] - downbeat)
                        if (d < best) { best = d; zeroIdx = k }
                    }
                    val q = DoubleArray(n)
                    for (k in zeroIdx + 1 until n) q[k] = q[k - 1] + beatQuarters[k - 1]
                    for (k in zeroIdx - 1 downTo 0) q[k] = q[k + 1] - beatQuarters[k]

                    BeatGrid(frames, q, primaryNum * 4.0 / primaryDen)
                }.getOrNull()
            }

            private fun pulsesForMeter(num: Int, den: Int, fallback: Int): Int =
                if (den == 8 && num % 3 == 0) num else if (den == 4) num else fallback

            private fun intArrayOrNull(arr: JSONArray?, n: Int): IntArray? {
                if (arr == null || arr.length() != n) return null
                return IntArray(n) { arr.optInt(it, 0) }
            }
        }
    }

    /**
     * Compasso 1 "de pickup" não marcado como anacruse no arquivo: tem notas, mas todas as vozes de todas as
     * faixas começam com pausa cobrindo pelo menos metade do compasso (ex.: Kiss — Creatures of the Night, GP3).
     * Nesses arquivos o Tempo 1 do VS cai no compasso 2, então a importação já sugere deslocamento -1.
     */
    fun looksLikePickupBar(score: Score): Boolean {
        val masterBars = score.masterBars
        if (masterBars.length < 2.0) return false
        val first = masterBars[0]
        if (first.isAnacrusis) return false
        val half = first.calculateDuration(true) / 2.0
        var anyNote = false
        for (track in score.tracks) {
            for (staff in track.staves) {
                if (staff.bars.length <= 0.0) continue
                for (voice in staff.bars[0].voices) {
                    for (beat in voice.beats) {
                        if (beat.isRest) continue
                        anyNote = true
                        if (beat.playbackStart < half) return false
                        break
                    }
                }
            }
        }
        return anyNote
    }

    /** Um compasso tocado na ordem real (com repetições): índice do MasterBar e ocorrência (0, 1...). */
    data class PlayedBar(val masterBarIndex: Int, val occurrence: Int, val startQuarter: Double)

    /**
     * Ordem de execução dos compassos: repetições simples ||: :|| (com repeatCount) e casas de 1ª/2ª vez.
     * Saltos D.S./D.C./Coda não são seguidos (raros em arquivos de estudo); nesses casos o ajuste fino corrige.
     */
    fun playbackOrder(score: Score): List<PlayedBar> {
        val masterBars = score.masterBars
        val count = masterBars.length.toInt()
        if (count <= 0) return emptyList()
        val out = ArrayList<PlayedBar>(count)
        val occurrences = IntArray(count)
        var quarter = 0.0

        // Anacruse: o compasso 0 começa antes do Tempo 1 (o Tempo 1 é o início do compasso seguinte)
        val first = masterBars[0]
        if (first.isAnacrusis) {
            quarter = -first.calculateDuration(true) / TICKS_PER_QUARTER
        }

        var repeatStart = 0
        var pass = 0 // 0 = primeira vez dentro da repetição atual
        var i = 0
        while (i < count && out.size < MAX_PLAYED_BARS) {
            val mb: MasterBar = masterBars[i]
            if (mb.isRepeatStart && i != repeatStart) {
                repeatStart = i
                pass = 0
            }
            val endings = mb.alternateEndings.toInt()
            val skip = endings != 0 && (endings and (1 shl pass)) == 0
            if (!skip) {
                out.add(PlayedBar(i, occurrences[i], quarter))
                occurrences[i]++
                quarter += mb.calculateDuration(true) / TICKS_PER_QUARTER
            }
            val repeats = mb.repeatCount.toInt()
            if (repeats > 1 && pass < repeats - 1) {
                pass++
                i = repeatStart
                continue
            }
            if (repeats > 1) pass = 0
            i++
        }
        return out
    }

    /**
     * Grava os sync points na partitura (substituindo os do arquivo) a partir da grade do VS.
     * Sem grade (VS sem `.beatmap` confiável) cria um único ponto no compasso 1 em [fallbackStartMs]: o
     * alphaTab segue o andamento do arquivo a partir dali.
     *
     * @return número de sync points gravados.
     */
    fun applySyncPoints(
        score: Score,
        grid: BeatGrid?,
        barOffset: Int,
        fineOffsetMs: Int,
        fallbackStartMs: Double
    ): Int {
        val masterBars = score.masterBars
        val count = masterBars.length.toInt()
        for (k in 0 until count) masterBars[k].syncPoints = null
        if (count == 0) return 0

        if (grid == null || grid.size < 4) {
            // v6.6 (E1): o deslocamento de compassos também vale sem grade — o compasso que cai no Tempo 1 é o
            // −barOffset (antes o compasso 0 ia sempre para o Tempo 1 e a partitura tocava 1 compasso atrasada)
            val barQ = masterBars[0].calculateDuration(true) / TICKS_PER_QUARTER
            val (bar, ms) = fallbackSyncPoint(playbackOrder(score), barOffset, barQ, score.tempo, fallbackStartMs + fineOffsetMs)
                ?: return 0
            masterBars[bar.masterBarIndex].addSyncPoint(syncPoint(bar.occurrence, ms))
            return 1
        }

        val offsetQuarters = barOffset * grid.barQuarters
        var lastMs = -1.0
        var written = 0
        for (bar in playbackOrder(score)) {
            val frame = grid.frameAtQuarter(bar.startQuarter + offsetQuarters)
            val ms = frame / SAMPLE_RATE * 1000.0 + fineOffsetMs
            // O alphaTab exige tempos crescentes; pontos antes do início do áudio são descartados
            if (ms < 0.0 || ms <= lastMs) continue
            masterBars[bar.masterBarIndex].addSyncPoint(syncPoint(bar.occurrence, ms))
            lastMs = ms
            written++
        }
        return written
    }

    /**
     * Ponto único sem grade: o compasso tocado cujo início (em semínimas, deslocado por [barOffset] compassos de
     * [barQuarters]) cai no Tempo 1 em [startMs]; o primeiro compasso que começa em ms ≥ 0, pelo andamento [bpm].
     */
    fun fallbackSyncPoint(order: List<PlayedBar>, barOffset: Int, barQuarters: Double, bpm: Double, startMs: Double): Pair<PlayedBar, Double>? {
        val msPerQuarter = 60000.0 / (if (bpm in 1.0..1000.0) bpm else 120.0)
        for (bar in order) {
            val ms = startMs + (bar.startQuarter + barOffset * barQuarters) * msPerQuarter
            if (ms >= -1e-6) return bar to max(0.0, ms)
        }
        return null
    }

    private fun syncPoint(occurrence: Int, millisecondOffset: Double): Automation =
        Automation().apply {
            type = AutomationType.SyncPoint
            ratioPosition = 0.0
            isLinear = false
            syncPointValue = SyncPointData().apply {
                barOccurence = occurrence.toDouble()
                this.millisecondOffset = millisecondOffset
            }
        }
}
