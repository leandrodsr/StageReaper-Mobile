package com.stagereaper.console

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * v7.5 — grade ÚNICA do Palco e do Estúdio (puro, testado na JVM).
 *
 * Antes: o MAPA DO VS do Palco vinha só do analisador nativo (SmartBeatFlywheel). No Nothing Ever Dies ele dava
 * 142,9 BPM com "3 mudanças de andamento": o clique real é 146,0 constante e o trecho dos c. ~80–106 é 12/8 com a
 * polirritmia 3:2 que a análise lia como troca de andamento. O Estúdio (v7.4, run 49020842680) já tinha a grade
 * certa — Beat This! + refinamento do pulso dominante + compasso composto pelos golpes do ADTOF.
 *
 * Agora o Palco usa a MESMA cadeia: [StudioBeatGrid.detect] (trava de oitava + [StudioBeatRefine]), a MESMA regra de
 * escolha ([StudioBeatRefine.useNeural]) e a MESMA regra de compasso composto ([TxMeterSections.detectOnBeats]).
 * O resultado é um `.beatmap v5` comum (só campos que o formato já tem): batidas reais, compasso por batida
 * (`barNumbers`/`beatInBars`/`timeSig*`/`localSubdivisions`) e andamento FIXO quando o pulso não muda.
 */
object UnifiedGrid {
    const val ENGINE = "beat_this+adtof/v7.6.1"
    /** Golpes do ADTOF no mix (sem separação): trechos compostos de ≥ 4 compassos (bancada v75). */
    const val MIN_RUN_MIX = 4
    /** Mudança real de andamento: o pulso do compasso sai ±4% do patamar e fica assim ≥ 8 compassos. */
    const val TEMPO_CHANGE_RATIO = 0.04
    const val TEMPO_CHANGE_BARS = 8
    private const val SR = 48000.0

    class Result(
        val json: String,
        /** BPM do pulso (semínima no 4/4; no 12/8 por seção o pulso é a semínima pontuada, com o mesmo valor). */
        val bpm: Double,
        val compound: List<IntRange>,
        val tempoChanges: Int,
        val adherencePct: Double,
        val stabilityPct: Double,
        val confidencePct: Double,
        val beatsSec: DoubleArray,
        /** v7.5.2: maior correção do filtro anti-jitter nos trechos compostos (ms). */
        val smoothMaxMs: Double = 0.0,
        /** v7.6.1: deriva da bateria contra a reta (ms); grade reta quando < [SteadyGrid.MAX_DRIFT_MS]. */
        val drumDriftMs: Double = Double.NaN,
        val steady: Boolean = false
    ) {
        val summary: String
            get() = (if (steady) String.format(Locale.US, "%.3f BPM grade reta (bateria a %.1f ms da reta)", bpm, drumDriftMs)
                else String.format(Locale.US, "%.1f BPM %s", bpm, if (tempoChanges == 0) "fixo" else "variável ($tempoChanges mudança(s))") +
                    if (drumDriftMs.isFinite()) String.format(Locale.US, " (bateria a %.1f ms da reta: Mapa Variável)", drumDriftMs) else "") +
                if (compound.isEmpty()) "" else " • 12/8 em " + compound.joinToString { "c. ${it.first + 1}–${it.last + 1}" } +
                    String.format(Locale.US, " (suavizado, máx. %.1f ms)", smoothMaxMs)
    }

    /** Começa a grade num Tempo 1: descarta a anacruse incompleta (o clique antes da 1ª batida segue modular). */
    fun fromDownbeat(beatsSec: DoubleArray, downbeatIdx: Int, beatsPerBar: Int): DoubleArray {
        val start = Math.floorMod(downbeatIdx, beatsPerBar.coerceAtLeast(1))
        return beatsSec.copyOfRange(start.coerceAtMost(beatsSec.size), beatsSec.size)
    }

    /** Mudanças REAIS de andamento (patamares do pulso por compasso). Compasso composto não muda o pulso: 0. */
    fun tempoChanges(beatsSec: DoubleArray, beatsPerBar: Int): Int {
        val bars = (beatsSec.size - 1) / beatsPerBar
        if (bars < 2 * TEMPO_CHANGE_BARS) return 0
        val per = DoubleArray(bars) { b -> (beatsSec[(b + 1) * beatsPerBar] - beatsSec[b * beatsPerBar]) / beatsPerBar }
        var plateau = median(per, 0, TEMPO_CHANGE_BARS)
        var count = 0
        var run = 0
        for (b in TEMPO_CHANGE_BARS until bars) {
            if (abs(per[b] / plateau - 1.0) > TEMPO_CHANGE_RATIO) {
                run++
                if (run >= TEMPO_CHANGE_BARS) {
                    count++
                    plateau = median(per, b - run + 1, b + 1)
                    run = 0
                }
            } else {
                run = 0
            }
        }
        return count
    }

    /** CV dos intervalos (pulso), sem os saltos de mais de 25% (quebras de detecção). */
    fun intervalCv(beatsSec: DoubleArray): Double {
        if (beatsSec.size < 3) return 1.0
        val iv = DoubleArray(beatsSec.size - 1) { beatsSec[it + 1] - beatsSec[it] }
        val med = iv.sortedArray()[iv.size / 2]
        val core = iv.filter { abs(it / med - 1.0) < 0.25 }
        if (core.size < 2) return 1.0
        val m = core.average()
        return sqrt(core.sumOf { (it - m) * (it - m) } / core.size) / m
    }

    /**
     * Monta o `.beatmap v5` unificado. [beatsSec] já refinadas e começando num Tempo 1; [hitsSec]: golpes do ADTOF (ou
     * ataques do detector por energia) para o encaixe e o compasso composto; [trackFrames] e [firstAudibleSample] do
     * mapa nativo da MESMA faixa (o motor recusa mapa de outro tamanho).
     */
    fun build(
        beatsSec: DoubleArray,
        beatsPerBar: Int,
        hitsSec: DoubleArray,
        trackFrames: Long,
        firstAudibleSample: Long,
        minRun: Int = MIN_RUN_MIX,
        /** v7.6.1: bumbo + caixa do ADTOF (Steady-First); null = sem bateria neural, Mapa Variável. */
        drumHits: DoubleArray? = null
    ): Result? {
        val detected = beatsSec.filter { it >= 0.0 && (trackFrames <= 0L || it * SR < trackFrames.toDouble()) }.toDoubleArray()
        if (detected.size < 4 * beatsPerBar) return null
        val compound = if (beatsPerBar == 4) TxMeterSections.detectOnBeats(detected, hitsSec, 4, minRun) else emptyList()
        // v7.5.2: filtro anti-jitter da polirritmia 3:2 só nos trechos compostos (fase ancorada nos golpes do ADTOF)
        val smoothed = StageCompoundSmooth.smooth(detected, StageCompoundSmooth.beatRanges(compound, beatsPerBar, detected.size), hitsSec)
        // v7.6.1 Steady-First: gravação estável (bateria a < 15 ms da reta) → grade reta, BPM em 3 casas, jitter zero
        val drift = drumHits?.let { SteadyGrid.drumDriftMs(smoothed, it) } ?: Double.NaN
        val steady = drift.isFinite() && drift < SteadyGrid.MAX_DRIFT_MS
        val beats = if (steady) SteadyGrid.lineBeats(smoothed) else smoothed
        val changes = tempoChanges(beats, beatsPerBar)
        val period = StudioBeatRefine.dominantPeriod(beats)
        val bpm = 60.0 / period
        val err = StudioBeatRefine.fitError(hitsSec, beats)
        val adherence = (100.0 * (1.0 - err / 0.25)).coerceIn(0.0, 100.0)
        val stability = (100.0 * (1.0 - intervalCv(beats) / 0.15)).coerceIn(0.0, 100.0)
        val confidence = sqrt(adherence * stability)
        val compoundBars = HashSet<Int>().apply { compound.forEach { r -> r.forEach { add(it) } } }
        val layout = MeterLayout.perBeat(beats.size, beatsPerBar, if (beatsPerBar == 4) 4 else beatsPerBar, 4) { compoundBars.contains(it) }
        val frames = DoubleArray(beats.size) { Math.round(beats[it] * SR).toDouble() }
        val header = MapHeader(
            trackFrames = trackFrames,
            manual = false,
            bpm = bpm,
            num = if (beatsPerBar == 3) 3 else 4,
            den = 4,
            // v7.5.2: grade unificada validada abre em Mapa Variável (no S25 superou o Andamento Fixo); Fixo segue manual
            // v7.6.1: reta (Steady-First) abre em Andamento Fixo; deriva real da bateria abre em Mapa Variável
            lockMode = if (steady) NativeAudioBridge.MAP_MODE_LOCKED_GRID else NativeAudioBridge.MAP_MODE_VARIABLE_MAP,
            feel = if (compound.isEmpty()) NativeAudioBridge.SIX_EIGHT_SIX_EIGHTHS else NativeAudioBridge.SIX_EIGHT_TWO_DOTTED,
            regularity = (stability / 100.0).coerceIn(0.0, 1.0),
            trusted = confidence >= 55.0,
            firstAudibleSample = firstAudibleSample,
            downbeat = frames[0].toLong(),
            adherence = adherence,
            stability = stability,
            confidence = confidence,
            firstHalfBpm = 60.0 / StudioBeatRefine.dominantPeriod(beats.copyOfRange(0, beats.size / 2)),
            secondHalfBpm = 60.0 / StudioBeatRefine.dominantPeriod(beats.copyOfRange(beats.size / 2, beats.size)),
            tempoChanges = changes,
            meterChanges = compound.size * 2,
            lastAction = "none"
        )
        val candidates = octaveCandidates(bpm, adherence, stability, confidence, frames[0].toLong())
        val json = BeatMapJson.write(header, frames, layout, candidates, autoBpm = bpm, engine = ENGINE)
        return Result(json, bpm, compound, changes, adherence, stability, confidence, beats,
            StageCompoundSmooth.maxShiftMs(detected, smoothed), drift, steady)
    }

    /** 1× (escolhido) e as oitavas usáveis pelo motor (45–240), com a mesma conta de confiança (oitava = metade). */
    fun octaveCandidates(bpm: Double, adherence: Double, stability: Double, confidence: Double, phase: Long): List<BeatMapTempoCandidate> {
        val out = ArrayList<BeatMapTempoCandidate>()
        for (ratio in doubleArrayOf(1.0, 0.5, 2.0)) {
            val b = bpm * ratio
            if (b < BeatMapReviewEditor.ENGINE_MIN_BPM || b > BeatMapReviewEditor.ENGINE_MAX_BPM) continue
            val conf = if (ratio == 1.0) confidence else confidence * 0.5
            out.add(BeatMapTempoCandidate(
                bpm = b.toFloat(), ratio = ratio.toFloat(), adherencePct = adherence.toFloat(), stabilityPct = stability.toFloat(),
                confidencePct = conf.toFloat(), scorePct = conf.toFloat(), firstHalfBpm = b.toFloat(), secondHalfBpm = b.toFloat(),
                phaseSample = phase, selected = ratio == 1.0
            ))
        }
        return out
    }

    private fun median(v: DoubleArray, from: Int, to: Int): Double {
        val s = v.copyOfRange(from, to).sortedArray()
        return s[s.size / 2]
    }
}

/** v7.5 — compasso por batida (mesma convenção do motor: no composto, pulso = semínima pontuada, 3 subdivisões). */
object MeterLayout {
    class PerBeat(val barNumbers: IntArray, val beatInBars: IntArray, val nums: IntArray, val dens: IntArray, val subs: IntArray)

    /**
     * [n] batidas a partir de um Tempo 1, [beatsPerBar] pulsos por compasso. [simpleNum]/[simpleDen]: fórmula dos
     * compassos simples; [compound]: compasso (0-based) que vira 12/8 (4 pulsos) ou 6/8 (2 pulsos).
     */
    fun perBeat(n: Int, beatsPerBar: Int, simpleNum: Int, simpleDen: Int, compound: (Int) -> Boolean): PerBeat {
        val bpb = beatsPerBar.coerceAtLeast(1)
        val bars = IntArray(n)
        val inBar = IntArray(n)
        val nums = IntArray(n)
        val dens = IntArray(n)
        val subs = IntArray(n)
        for (i in 0 until n) {
            val bar = i / bpb
            bars[i] = bar + 1
            inBar[i] = i % bpb + 1
            if (compound(bar)) {
                nums[i] = bpb * 3
                dens[i] = 8
                subs[i] = 3
            } else {
                nums[i] = simpleNum
                dens[i] = simpleDen
                subs[i] = 1
            }
        }
        return PerBeat(bars, inBar, nums, dens, subs)
    }

    /** LEDs do metrônomo: pulsos do compasso e quais são tempos fortes (1 sempre; no composto cada pulso = 3 colcheias). */
    class Leds(val pulses: Int, val strong: BooleanArray, val ternary: Boolean)

    fun leds(num: Int, den: Int, dottedFeel: Boolean): Leds {
        val n = num.coerceIn(1, 16)
        val compound = den == 8 && n >= 6 && n % 3 == 0
        return when {
            compound && dottedFeel -> Leds(n / 3, BooleanArray(n / 3) { it == 0 }, true)
            compound -> Leds(n, BooleanArray(n) { it % 3 == 0 }, true)
            else -> Leds(n, BooleanArray(n) { it == 0 }, false)
        }
    }
}

/** Cabeçalho de um `.beatmap v5` escrito em Kotlin (mesma ordem de chaves do motor). */
class MapHeader(
    val trackFrames: Long,
    val manual: Boolean,
    val bpm: Double,
    val num: Int,
    val den: Int,
    val lockMode: Int,
    val feel: Int,
    val regularity: Double,
    val trusted: Boolean,
    val firstAudibleSample: Long,
    val downbeat: Long,
    val adherence: Double,
    val stability: Double,
    val confidence: Double,
    val firstHalfBpm: Double,
    val secondHalfBpm: Double,
    val tempoChanges: Int,
    val meterChanges: Int,
    val lastAction: String
)

object BeatMapJson {
    private fun safe(v: Double, fb: Double = 0.0) = if (v.isFinite()) v else fb

    /**
     * Escalares de topo ANTES dos objetos aninhados: o leitor nativo pega a 1ª ocorrência de cada chave
     * (`downbeatSample`/`confidencePct` também existem em `autoDetection`).
     */
    fun write(
        h: MapHeader,
        frames: DoubleArray,
        layout: MeterLayout.PerBeat,
        candidates: List<BeatMapTempoCandidate>,
        autoBpm: Double,
        engine: String
    ): String {
        val o = JSONObject()
        o.put("schema", "stagereaper.beatmap")
        o.put("version", BeatMapPayload.CURRENT_VERSION)
        o.put("sampleRate", BeatMapPayload.SAMPLE_RATE_48K)
        o.put("timeUnit", "samples48k")
        o.put("trackFrames", h.trackFrames)
        o.put("source", if (h.manual) "manual" else "auto")
        o.put("gridEngine", engine)
        o.put("primaryBpm", safe(h.bpm, 120.0))
        o.put("firstBeatSample", h.downbeat)
        o.put("detectedSubdivision", 1)
        o.put("primaryTimeSigNumerator", h.num)
        o.put("primaryTimeSigDenominator", h.den)
        o.put("lockMode", h.lockMode)
        o.put("compoundSixEightFeel", h.feel)
        o.put("bpmUnit", "quarter")
        o.put("regularityScore", safe(h.regularity, 1.0))
        o.put("intervalOutlierRatio", 0.0)
        o.put("isUserVerified", h.manual)
        o.put("hasMeterChanges", h.meterChanges > 0)
        o.put("hasSubdivisionChanges", h.meterChanges > 0)
        o.put("rhythmicConfidenceHigh", h.trusted || h.manual)
        o.put("ternaryGroup", false)
        o.put("firstAudibleSample", h.firstAudibleSample)
        o.put("gridAnchorSample", frames.firstOrNull()?.toLong() ?: h.downbeat)
        o.put("downbeatSample", h.downbeat)
        o.put("adherencePct", safe(h.adherence))
        o.put("stabilityPct", safe(h.stability))
        o.put("confidencePct", safe(h.confidence))
        o.put("firstHalfBpm", safe(h.firstHalfBpm))
        o.put("secondHalfBpm", safe(h.secondHalfBpm))
        o.put("tempoChangeCount", h.tempoChanges)
        o.put("meterChangeCount", h.meterChanges)
        o.put("tempoDriftMs", 0.0)
        o.put("autoFollowsDrift", false)
        o.put("phaseLockRatio", 0.0)
        o.put("autoDetection", JSONObject().apply {
            put("available", true)
            put("bpm", safe(autoBpm))
            put("downbeatSample", h.downbeat)
            put("timeSigNumerator", h.num)
            put("timeSigDenominator", h.den)
            put("subdivision", 1)
            put("confidencePct", safe(h.confidence))
        })
        o.put("manualEdit", JSONObject().apply {
            put("edited", h.manual)
            put("lastAction", h.lastAction)
            put("bpm", safe(h.bpm))
            put("downbeatSample", h.downbeat)
            put("phaseShiftMs", 0.0)
            put("tempoFactor", if (autoBpm > 0.0) safe(h.bpm / autoBpm, 1.0) else 1.0)
        })
        o.put("tempoCandidates", JSONArray().apply { candidates.forEach { put(it.toJson()) } })
        val unit = DoubleArray(frames.size) { i -> if (layout.dens[i] == 8 && layout.subs[i] == 3) 1.5 else 1.0 }
        o.put("beatFrames", JSONArray().apply { frames.forEach { put(Math.round(it)) } })
        o.put("localBpms", JSONArray().apply {
            for (i in frames.indices) {
                val dt = if (i + 1 < frames.size) frames[i + 1] - frames[i] else if (i > 0) frames[i] - frames[i - 1] else 0.0
                val pulse = if (dt > 1.0) 60.0 * 48000.0 / dt else h.bpm
                put(Math.round(pulse * unit[i] * 1000.0) / 1000.0)
            }
        })
        o.put("barNumbers", JSONArray().apply { layout.barNumbers.forEach { put(it) } })
        o.put("beatInBars", JSONArray().apply { layout.beatInBars.forEach { put(it) } })
        o.put("timeSigNumerators", JSONArray().apply { layout.nums.forEach { put(it) } })
        o.put("timeSigDenominators", JSONArray().apply { layout.dens.forEach { put(it) } })
        o.put("localSubdivisions", JSONArray().apply { layout.subs.forEach { put(it) } })
        return o.toString()
    }

    fun frames(raw: String?): DoubleArray? = runCatching {
        val a = JSONObject(raw ?: return null).optJSONArray("beatFrames") ?: return null
        DoubleArray(a.length()) { a.getDouble(it) }
    }.getOrNull()

    fun ints(raw: String?, key: String, n: Int): IntArray? = runCatching {
        val a = JSONObject(raw ?: return null).optJSONArray(key) ?: return null
        if (a.length() != n) null else IntArray(n) { a.getInt(it) }
    }.getOrNull()

    /** Compassos (0-based a partir do Tempo 1) gravados como compostos (x/8 com 3 subdivisões) no mapa. */
    fun compoundBars(raw: String?, downbeatFrame: Long): Set<Int> {
        val f = frames(raw) ?: return emptySet()
        val bars = ints(raw, "barNumbers", f.size) ?: return emptySet()
        val dens = ints(raw, "timeSigDenominators", f.size) ?: return emptySet()
        val subs = ints(raw, "localSubdivisions", f.size)
        val d = f.indices.minByOrNull { abs(f[it] - downbeatFrame) } ?: return emptySet()
        val out = HashSet<Int>()
        for (i in f.indices) if (dens[i] == 8 && (subs == null || subs[i] == 3)) out.add(bars[i] - bars[d])
        return out
    }
}

/**
 * v7.5 — confiança ÚNICA do mapa: o número do topo é o do candidato escolhido (o mesmo do card dele). Antes o topo
 * mostrava a confiança global do analisador (54%) e o card a do candidato (76%). A ambiguidade (outro candidato com
 * pontuação empatada, ex.: 1,5× da polirritmia 3:2) vira explicação, não um segundo número.
 */
object BeatMapTrust {
    class View(
        val adherencePct: Float,
        val stabilityPct: Float,
        val confidencePct: Float,
        val rival: BeatMapTempoCandidate?,
        val needsReview: Boolean
    ) {
        val line: String get() = String.format(Locale.US, "Aderência %.0f%% • Estabilidade %.0f%% • Confiança %.0f%%",
            adherencePct, stabilityPct, confidencePct)
        val explanation: String get() = if (rival != null) String.format(Locale.US,
            "Confiança = aderência × estabilidade do BPM escolhido. %.1f BPM (%s) encaixa quase igual — comum em polirritmia " +
                "3:2 ou meio-tempo: confira de ouvido.", rival.bpm, rival.ratioLabel)
        else "Confiança = aderência (ataques na grade) × estabilidade (pulso constante) do BPM escolhido."
    }

    const val LOW = 55f
    const val TIE_PTS = 3f

    fun of(map: BeatMapPayload, candidates: List<BeatMapTempoCandidate>): View {
        val sel = candidates.firstOrNull { abs(it.bpm - map.bpm) < 0.05f }
        val conf = sel?.confidencePct?.takeIf { it > 0f } ?: map.confidencePct
        val rival = if (sel == null) null else candidates
            .filter { it !== sel && BeatMapReviewEditor.isCandidateUsable(it) && abs(it.bpm - sel.bpm) >= 0.05f }
            .maxByOrNull { it.scorePct }
            ?.takeIf { it.scorePct >= sel.scorePct - TIE_PTS }
        val review = !map.isUserVerified && (conf < LOW || rival != null || !map.rhythmicConfidenceHigh)
        return View(sel?.adherencePct ?: map.adherencePct, sel?.stabilityPct ?: map.stabilityPct, conf, rival, review)
    }
}

/** v7.5 — edições manuais soberanas do MAPA DO VS (BPM digitado, Fixo × Variável, compasso). */
sealed class StageMapEdit {
    class Candidate(val candidate: BeatMapTempoCandidate) : StageMapEdit()
    /** BPM do PULSO exibido (no 12/8 inteiro, a semínima pontuada). */
    class TypedBpm(val bpm: Double) : StageMapEdit()
    object Fixed : StageMapEdit()
    object Variable : StageMapEdit()
    /** null = automático (seções detectadas). */
    class Meter(val num: Int?, val den: Int) : StageMapEdit()
    /** v7.6 editor de grade: Tempo 1 ±[beats] tempos (as batidas não se movem). */
    class Rotate(val beats: Int) : StageMapEdit()
    /** v7.6: "Cravar Tempo 1 agora" no quadro [tapFrame] do VS (só a fase da grade). */
    class Crave(val tapFrame: Long) : StageMapEdit()
    /** v7.6: ajuste fino de fase (±50 ms) da grade inteira. */
    class Nudge(val ms: Double) : StageMapEdit()

    companion object {
        /** "146", "146.0", "146,05" → 146.05; fora de 30–300 ou ilegível → null. */
        fun parseBpm(text: String): Double? {
            val v = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
            return if (v.isFinite() && v in 30.0..300.0) Math.round(v * 100.0) / 100.0 else null
        }
    }
}

object StageMapEdits {
    private const val SR = 48000.0

    /** Pulsos por compasso e se o pulso é pontuado (composto) para a fórmula escolhida. */
    fun pulsesOf(num: Int, den: Int): Pair<Int, Boolean> = if (den == 8 && num >= 6 && num % 3 == 0) (num / 3) to true else num to false

    /** Semínimas por pulso no mapa. */
    fun unitOf(map: BeatMapPayload): Double =
        if (map.timeSigDenominator == 8 && map.timeSigNumerator % 3 == 0 && map.timeSigNumerator >= 6 &&
            map.compoundSixEightFeel == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED) 1.5 else 1.0

    /** BPM do pulso mostrado (semínima no simples, semínima pontuada no composto inteiro). */
    fun pulseBpm(map: BeatMapPayload): Double = map.bpm / unitOf(map)

    /** JSON da edição (null = não deu para montar). Candidatos de BPM continuam no editor da Etapa 3. */
    fun build(edit: StageMapEdit, base: BeatMapPayload, auto: BeatMapPayload?, trackFrames: Long): String? = when (edit) {
        is StageMapEdit.Candidate -> BeatMapReviewEditor.withTempoCandidate(base, auto, edit.candidate, trackFrames)
        is StageMapEdit.TypedBpm -> fixedGrid(base, auto, edit.bpm, trackFrames, "typedBpm")
        // v7.5.1: Fixo no BPM da grade saudável (nunca o 142,85 herdado do mapa corrompido); Variável só sobre ela
        StageMapEdit.Fixed -> StageGridHeal.healthyFixedBpm(base, auto)?.let { fixedGrid(base, auto, it, trackFrames, "fixedTempo") }
        // v7.5.2: Variável grava o modo variável de fato (a grade unificada antiga vinha marcada como travada)
        StageMapEdit.Variable -> (auto ?: base).takeIf { !StageGridHeal.isCorrupted(it) }?.let { a -> relabel(a, auto, BeatMapJson.frames(a.rawJson), a.timeSigNumerator,
            a.timeSigDenominator, BeatMapJson.compoundBars(a.rawJson, a.downbeatSample), NativeAudioBridge.MAP_MODE_VARIABLE_MAP, pulseBpm(a), "variableMap", trackFrames) }
        is StageMapEdit.Rotate -> BeatgridOps.rotate(base.rawJson, edit.beats)
        is StageMapEdit.Crave -> BeatgridOps.crave(base.rawJson, edit.tapFrame, trackFrames)
        is StageMapEdit.Nudge -> BeatgridOps.shift(base.rawJson, Math.round(edit.ms * 48.0), trackFrames)
        is StageMapEdit.Meter -> {
            val frames = BeatMapJson.frames(base.rawJson)
            if (edit.num == null) {
                val src = auto ?: base
                relabel(base, auto, frames, 4, 4, BeatMapJson.compoundBars(src.rawJson, src.downbeatSample), base.lockMode,
                    pulseBpm(base), "meterAuto", trackFrames)
            } else {
                relabel(base, auto, frames, edit.num, edit.den, emptySet(), base.lockMode, pulseBpm(base), "meter", trackFrames)
            }
        }
    }

    /** Andamento fixo: grade reta no BPM do pulso a partir do Tempo 1, mantendo os compassos compostos de cada seção. */
    fun fixedGrid(base: BeatMapPayload, auto: BeatMapPayload?, pulseBpm: Double, trackFrames: Long, action: String): String? {
        val total = if (trackFrames > 0L) trackFrames else base.trackFrames
        if (total <= 0L || pulseBpm !in 30.0..300.0) return null
        val (bpb, dotted) = pulsesOf(base.timeSigNumerator, base.timeSigDenominator).let { (p, d) ->
            if (d && base.compoundSixEightFeel == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED) p to true else base.timeSigNumerator to false
        }
        val period = 60.0 / pulseBpm * SR
        val barFrames = period * bpb
        val downbeat = base.downbeatSample.coerceIn(0L, total - 1L).toDouble()
        val start = downbeat - floor(downbeat / barFrames) * barFrames
        val list = ArrayList<Double>()
        var k = 0
        while (k < 100_000) {
            val pos = start + k * period
            if (pos >= total) break
            list.add(Math.round(pos).toDouble())
            k++
        }
        if (list.size < 4) return null
        val frames = list.toDoubleArray()
        val dIdx = Math.round((downbeat - start) / period).toInt()
        val compound = BeatMapJson.compoundBars(base.rawJson, base.downbeatSample)
        return write(base, auto, frames, base.timeSigNumerator, base.timeSigDenominator, bpb, dotted, dIdx, compound,
            NativeAudioBridge.MAP_MODE_LOCKED_GRID, pulseBpm, action, total)
    }

    /** Mesmas batidas, outra numeração de compasso (troca de fórmula sem mexer no andamento). */
    private fun relabel(
        base: BeatMapPayload, auto: BeatMapPayload?, src: DoubleArray?, num: Int, den: Int, compound: Set<Int>,
        lockMode: Int, pulseBpm: Double, action: String, trackFrames: Long
    ): String? {
        val all = src ?: return null
        val total = if (trackFrames > 0L) trackFrames else base.trackFrames
        if (all.size < 8 || total <= 0L) return null
        val (bpb, dotted) = pulsesOf(num, den).let { (p, d) -> if (d) p to true else num to false }
        val d = all.indices.minByOrNull { abs(all[it] - base.downbeatSample) } ?: 0
        val start = Math.floorMod(d, bpb)
        val frames = all.copyOfRange(start, all.size).filter { it < total }.toDoubleArray()
        if (frames.size < 4) return null
        return write(base, auto, frames, num, den, bpb, dotted, d - start, compound, lockMode, pulseBpm, action, total)
    }

    private fun write(
        base: BeatMapPayload, auto: BeatMapPayload?, frames: DoubleArray, num: Int, den: Int, bpb: Int, dotted: Boolean,
        downIdx: Int, compound: Set<Int>, lockMode: Int, pulseBpm: Double, action: String, total: Long
    ): String {
        val d = downIdx.coerceIn(0, frames.size - 1)
        val barOf = { i: Int -> Math.floorDiv(i - d, bpb) }
        val raw = MeterLayout.perBeat(frames.size, bpb, num, den) { false }
        // numeração a partir do 1º compasso inteiro; seções compostas pelo compasso relativo ao Tempo 1
        for (i in frames.indices) {
            val rel = barOf(i)
            if (!dotted && den == 4 && compound.contains(rel)) {
                raw.nums[i] = bpb * 3
                raw.dens[i] = 8
                raw.subs[i] = 3
            } else if (dotted) {
                raw.subs[i] = 3
            }
        }
        val unit = if (dotted) 1.5 else 1.0
        val quarterBpm = pulseBpm * unit
        val trust = BeatMapTrust.of(base, base.candidates)
        val h = MapHeader(
            trackFrames = total, manual = true, bpm = quarterBpm, num = num, den = den, lockMode = lockMode,
            feel = if (dotted || compound.isNotEmpty()) NativeAudioBridge.SIX_EIGHT_TWO_DOTTED else NativeAudioBridge.SIX_EIGHT_SIX_EIGHTHS,
            regularity = 1.0, trusted = true, firstAudibleSample = base.firstAudibleSample, downbeat = frames[d].toLong(),
            adherence = trust.adherencePct.toDouble(), stability = trust.stabilityPct.toDouble(), confidence = trust.confidencePct.toDouble(),
            firstHalfBpm = quarterBpm, secondHalfBpm = quarterBpm, tempoChanges = 0,
            meterChanges = if (!dotted && den == 4 && compound.isNotEmpty()) 2 else 0, lastAction = action
        )
        val autoRef = auto ?: base
        val cands = UnifiedGrid.octaveCandidates(quarterBpm, h.adherence, h.stability, h.confidence, frames[d].toLong())
        return BeatMapJson.write(h, frames, raw, cands, autoBpm = if (autoRef.autoBpm > 0f) autoRef.autoBpm.toDouble() else autoRef.bpm.toDouble(),
            engine = UnifiedGrid.ENGINE)
    }
}
