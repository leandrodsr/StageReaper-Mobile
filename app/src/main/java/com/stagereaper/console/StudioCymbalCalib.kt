package com.stagereaper.console

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * V7.5 — pratos do ADTOF calibrados em Kotlin ("nem sobra, nem falta"), só no Estúdio: o modelo ONNX e a grade do
 * Palco (StageGridUnifier usa o [StudioDrumNet.transcribe] puro) não mudam. Sobre a curva de ativação da classe
 * "prato" (100 quadros/s), em 4 etapas:
 *  1. período refratário de [REFRACTORY_SEC] com liberação imediata para um re-ataque real (pico ≥ [REATTACK_PROMINENCE]
 *     acima do vale desde o golpe anterior) — crashes duplos rápidos ficam;
 *  2. transiente agudo (5–16 kHz) no áudio da bateria: energia do ataque / energia antes do golpe ≥ [TRANSIENT_RATIO]
 *     — a cauda (wash) contínua sai;
 *  3. limiar adaptativo: ≥ [NEAR_THRESHOLD] a ±[NEAR_SEC] s de um bumbo ou caixa (crash de cabeça de compasso nunca se
 *     perde) e ≥ [FAR_THRESHOLD] longe deles;
 *  4. Crash (49, e 57 no 2º crash colado) para ataques de alta proeminência; Ride (51) para condução regular; velocity
 *     calibrada de [VEL_MIN] a [VEL_MAX] pela ativação.
 */
object CymbalCalib {
    const val FPS = 100.0
    const val CYMBAL_CLASS = 4
    const val CRASH = 49
    const val CRASH_2 = 57
    const val RIDE = 51
    const val REFRACTORY_SEC = 0.130
    const val REATTACK_PROMINENCE = 0.25f
    const val NEAR_THRESHOLD = 0.42f
    const val FAR_THRESHOLD = 0.58f
    const val NEAR_SEC = 0.035
    const val TRANSIENT_RATIO = 1.45
    const val VEL_MIN = 55
    const val VEL_MAX = 127

    /** Condução: intervalos vizinhos de 0,12 a 0,75 s, iguais com folga de 20%, e ataque sem destaque. */
    private const val RIDE_MIN_IOI = 0.12
    private const val RIDE_MAX_IOI = 0.75
    private const val RIDE_IOI_TOL = 0.20
    private const val RIDE_MAX_PROMINENCE = 0.45f
    /** V7.5 (S25): condução forte (metal) — golpe que não se destaca dos vizinhos (≤ 1,15× o maior deles + 0,02). */
    private const val RIDE_ACCENT_RATIO = 1.15f
    private const val RIDE_ACCENT_MARGIN = 0.02f
    private const val DOUBLE_CRASH_SEC = 0.5

    class Pick(val sec: Double, val act: Float, val prominence: Float)

    class Result(val triples: FloatArray, val picked: Int, val washDropped: Int, val crashes: Int, val rides: Int)

    fun isCymbal(key: Int): Boolean = key == CRASH || key == CRASH_2 || key == RIDE

    /** Velocity pela ativação: limiar aberto (0,42) → 55; ativação cheia → 127. */
    fun velocity(act: Float): Int =
        (VEL_MIN + (VEL_MAX - VEL_MIN) * ((act - NEAR_THRESHOLD) / (1f - NEAR_THRESHOLD)).coerceIn(0f, 1f)).roundToInt()

    /** Há bumbo/caixa a ≤ [NEAR_SEC] de [t]? ([anchors] ordenado) */
    fun nearAnchor(anchors: DoubleArray, t: Double): Boolean {
        var lo = 0
        var hi = anchors.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (anchors[mid] < t) lo = mid + 1 else hi = mid }
        return (lo < anchors.size && anchors[lo] - t <= NEAR_SEC) || (lo > 0 && t - anchors[lo - 1] <= NEAR_SEC)
    }

    /** Etapas 1 e 3: picos da curva com limiar adaptativo e refratário com re-ataque. */
    fun pick(curve: FloatArray, anchors: DoubleArray): List<Pick> {
        val out = ArrayList<Pick>()
        var lastSec = -1e9
        var valley = Float.MAX_VALUE
        for (t in curve.indices) {
            val v = curve[t]
            if (v < valley) valley = v
            if (!isLocalMax(curve, t)) continue
            val sec = t / FPS
            if (v < (if (nearAnchor(anchors, sec)) NEAR_THRESHOLD else FAR_THRESHOLD)) continue
            val prominence = v - (if (valley == Float.MAX_VALUE) 0f else valley)
            if (sec - lastSec < REFRACTORY_SEC && prominence < REATTACK_PROMINENCE) continue
            out.add(Pick(sec, v, prominence))
            lastSec = sec
            valley = v
        }
        return out
    }

    /** Máximo local (2 quadros antes, 1 depois — o mesmo desenho do pico do ADTOF em C++). */
    private fun isLocalMax(c: FloatArray, t: Int): Boolean {
        val v = c[t]
        if (v <= 0f) return false
        for (k in maxOf(0, t - 2) until t) if (c[k] > v) return false
        if (t + 1 < c.size && c[t + 1] > v) return false
        if (t > 0 && c[t - 1] == v) return false
        return true
    }

    /**
     * Etapa 2: energia 5–16 kHz no ataque (−5 a +25 ms) sobre a energia logo antes (−80 a −15 ms), por amostra.
     * [x] = áudio mono, [sr] = taxa (44,1 kHz no ADTOF); passa-altas e passa-baixas de 2ª ordem (RBJ).
     */
    fun transientRatio(x: FloatBuffer, sr: Int, sec: Double): Double {
        val n = x.limit()
        val center = (sec * sr).toInt()
        val from = maxOf(0, center - (0.120 * sr).toInt())
        val to = minOf(n, center + (0.030 * sr).toInt())
        if (to - from < (0.06 * sr).toInt()) return Double.POSITIVE_INFINITY
        val hp = Biquad.highPass(5000.0, sr)
        val lp = Biquad.lowPass(minOf(16000.0, sr * 0.45), sr)
        var pre = 0.0
        var preN = 0
        var atk = 0.0
        var atkN = 0
        val preA = center - (0.080 * sr).toInt()
        val preB = center - (0.015 * sr).toInt()
        val atkA = center - (0.005 * sr).toInt()
        for (i in from until to) {
            val y = lp.step(hp.step(x.get(i).toDouble()))
            if (i in preA until preB) { pre += y * y; preN++ }
            if (i >= atkA) { atk += y * y; atkN++ }
        }
        if (atkN == 0) return 0.0
        if (preN == 0) return Double.POSITIVE_INFINITY
        return (atk / atkN) / (pre / preN + 1e-12)
    }

    /** Etapa 4: Ride na condução regular, Crash (49 / 57 colado) nos ataques. */
    fun classify(picks: List<Pick>): IntArray {
        val keys = IntArray(picks.size)
        var lastCrash = -1e9
        var lastCrashKey = 0
        for (i in picks.indices) {
            if (isRide(picks, i)) { keys[i] = RIDE; continue }
            val p = picks[i]
            keys[i] = if (p.sec - lastCrash <= DOUBLE_CRASH_SEC && lastCrashKey == CRASH) CRASH_2 else CRASH
            lastCrash = p.sec
            lastCrashKey = keys[i]
        }
        return keys
    }

    /**
     * Ride = condução regular (os 2 intervalos vizinhos parecidos). Antes também exigia proeminência ≤ 0,45: no metal a
     * condução vem forte em todo golpe e virava crash (S25, When The Lights Are Down: 275 crash · 4 ride). Agora o
     * golpe forte também é ride se não se destacar dos vizinhos; o acento que sobressai continua crash.
     */
    private fun isRide(picks: List<Pick>, i: Int): Boolean {
        if (i == 0 || i == picks.size - 1) return false
        val a = picks[i].sec - picks[i - 1].sec
        val b = picks[i + 1].sec - picks[i].sec
        if (a < RIDE_MIN_IOI || b < RIDE_MIN_IOI || a > RIDE_MAX_IOI || b > RIDE_MAX_IOI) return false
        if (kotlin.math.abs(a - b) > RIDE_IOI_TOL * maxOf(a, b)) return false
        val p = picks[i].prominence
        if (p <= RIDE_MAX_PROMINENCE) return true
        val neighbor = maxOf(picks[i - 1].prominence, picks[i + 1].prominence)
        return p <= neighbor * RIDE_ACCENT_RATIO + RIDE_ACCENT_MARGIN
    }

    /**
     * Troca os pratos do pico em C++ pelos calibrados. [raw] = triplas (s, tecla, ativação) do ADTOF; [act] = ativações
     * (quadros × 5); [audio] = áudio mono da bateria (null = sem etapa 2).
     */
    fun refine(raw: FloatArray, act: FloatArray, frames: Int, audio: FloatBuffer?, sr: Int, audioAlt: FloatBuffer? = null): Result {
        val curve = FloatArray(frames) { act.getOrElse(it * StudioDrumNet.CLASSES + CYMBAL_CLASS) { 0f } }
        val anchors = anchorsOf(raw)
        val picks = pick(curve, anchors)
        // V7.5 (S25): com 2 áudios (VS completo + stem de bateria), basta o transiente aparecer em um deles — o stem
        // abafado do separador sozinho derrubava pratos reais ("sem transiente 5–16 kHz")
        val kept = if (audio == null) picks else picks.filter {
            transientRatio(audio, sr, it.sec) >= TRANSIENT_RATIO || (audioAlt != null && transientRatio(audioAlt, sr, it.sec) >= TRANSIENT_RATIO)
        }
        val keys = classify(kept)
        val others = (0 until raw.size / 3).filter { raw[it * 3 + 1].toInt() != CRASH }
        val out = ArrayList<FloatArray>(others.size + kept.size)
        for (k in others) out.add(floatArrayOf(raw[k * 3], raw[k * 3 + 1], raw[k * 3 + 2]))
        kept.forEachIndexed { i, p -> out.add(floatArrayOf(p.sec.toFloat(), keys[i].toFloat(), p.act)) }
        out.sortBy { it[0] }
        val flat = FloatArray(out.size * 3)
        out.forEachIndexed { i, t -> t.copyInto(flat, i * 3) }
        return Result(flat, picks.size, picks.size - kept.size, keys.count { it != RIDE }, keys.count { it == RIDE })
    }

    private fun anchorsOf(raw: FloatArray): DoubleArray {
        val a = ArrayList<Double>()
        for (k in 0 until raw.size / 3) {
            when (raw[k * 3 + 1].toInt()) {
                35, 36, 37, 38, 40 -> a.add(raw[k * 3].toDouble())
            }
        }
        return a.toDoubleArray().sortedArray()
    }

    /** Áudio float32 mono do ADTOF mapeado (sem copiar para o heap); null se não der para ler. */
    fun mapAudio(path: String): FloatBuffer? = runCatching {
        RandomAccessFile(File(path), "r").use { f ->
            f.channel.map(FileChannel.MapMode.READ_ONLY, 0, f.channel.size()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        }
    }.getOrNull()

    /** Linha do relatório com o filtro desligado (pico do modelo, como antes da V7.5). */
    fun standardReport(raw: FloatArray): String {
        val n = (0 until raw.size / 3).count { raw[it * 3 + 1].toInt() == CRASH }
        return "${CymbalFilterPrefs.reportTag(false)}: $n picos de prato do modelo (filtro de 4 etapas desligado)."
    }

    /** Linha do relatório. */
    fun report(r: Result): String =
        "${CymbalFilterPrefs.reportTag(true)}: ${r.crashes} crash · ${r.rides} ride; ${r.washDropped} de ${r.picked} picos descartados " +
            "como cauda (sem transiente 5–16 kHz)."
}

/** V7.5: chave "Filtro Pratos: ON / OFF" do Estúdio (preferências do Estúdio; ligado por padrão). */
object CymbalFilterPrefs {
    const val PREFS = "stagereaper_studio_prefs"
    const val KEY = "cymbal_filter_on"
    const val DEFAULT_ON = true

    /** Armazenamento de uma chave booleana (SharedPreferences no app; memória nos testes da JVM). */
    interface Store {
        fun get(key: String, default: Boolean): Boolean
        fun put(key: String, value: Boolean)
    }

    private class Shared(context: android.content.Context) : Store {
        private val p = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        override fun get(key: String, default: Boolean): Boolean = p.getBoolean(key, default)
        override fun put(key: String, value: Boolean) { p.edit().putBoolean(key, value).apply() }
    }

    fun read(store: Store): Boolean = store.get(KEY, DEFAULT_ON)

    fun write(store: Store, on: Boolean) = store.put(KEY, on)

    fun isOn(context: android.content.Context): Boolean = read(Shared(context))

    fun set(context: android.content.Context, on: Boolean) = write(Shared(context), on)

    fun label(on: Boolean): String = if (on) "Filtro Pratos: ON" else "Filtro Pratos: OFF"

    /** Linha do relatório que a chave produz (calibrado × padrão). */
    fun reportTag(on: Boolean): String = if (on) "Pratos (ADTOF calibrado)" else "Pratos (ADTOF padrão)"

    const val CARD_SUBTITLE = "Filtra vazamento e disparos fantasmas na detecção do ADTOF (refratário 130 ms com re-ataque, " +
        "transiente 5–16 kHz, limiar perto do bumbo/caixa, crash × ride). O disparo duplo abaixo é outra coisa: janela de " +
        "35 ms por peça depois do cache. Vale na próxima transcrição; o relatório diz \"Pratos (ADTOF calibrado)\" ou \"padrão\"."
}

/** Filtro biquad (RBJ) de 2ª ordem, forma direta I. */
internal class Biquad private constructor(
    private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double
) {
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    fun step(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x; y2 = y1; y1 = y
        return y
    }

    companion object {
        private const val Q = 0.7071067811865476

        fun highPass(fc: Double, sr: Int): Biquad {
            val w = 2.0 * PI * fc / sr
            val alpha = sin(w) / (2.0 * Q)
            val c = cos(w)
            val a0 = 1.0 + alpha
            return Biquad((1.0 + c) / 2.0 / a0, -(1.0 + c) / a0, (1.0 + c) / 2.0 / a0, -2.0 * c / a0, (1.0 - alpha) / a0)
        }

        fun lowPass(fc: Double, sr: Int): Biquad {
            val w = 2.0 * PI * fc / sr
            val alpha = sin(w) / (2.0 * Q)
            val c = cos(w)
            val a0 = 1.0 + alpha
            return Biquad((1.0 - c) / 2.0 / a0, (1.0 - c) / a0, (1.0 - c) / 2.0 / a0, -2.0 * c / a0, (1.0 - alpha) / a0)
        }
    }
}
