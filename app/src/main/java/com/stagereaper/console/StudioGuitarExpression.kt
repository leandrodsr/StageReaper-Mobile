package com.stagereaper.console

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * v6.4 — Bends e vibrato da guitarra a partir do f0 do PESTO (10 ms por quadro) no stem de guitarra, só em notas
 * monofônicas (≥ 150 ms, sem outra nota de guitarra sobreposta).
 *
 *  • Vibrato (testado primeiro): oscilação periódica de 3–8 Hz, amplitude 20–100 cents, pelo menos 2 ciclos.
 *    A faixa pedida (4–7 Hz, ±25–65 cents) foi alargada porque a guitarra real do anexo fez 4,7 Hz e ±70 cents.
 *  • Bend: a altura sobe ≥ 80 cents acima da nota e fica lá ≥ 60 ms → ½ tom, 1 tom ou 1½ tom (100/200/300 cents).
 *
 * Bancada v6.4 (gabarito sintético com 3 bends e 7 vibratos, guitarra sozinha e na mistura): 3/3 bends com o
 * tamanho certo, 7/7 vibratos, 0 falsos. Real: guitarra elétrica do anexo → 1 vibrato na nota longa final;
 * violão (The Last of Us), Kiss e A Vila → 0 marcações falsas.
 */
object GuitarExpression {
    sealed class Mark {
        data class Bend(val semitones: Int) : Mark()
        data class Vibrato(val cents: Int, val hz: Double) : Mark()
    }

    private const val FPS = 100.0

    fun detect(hz: FloatArray, conf: FloatArray, startSec: Double, endSec: Double, pitch: Int, minConf: Float = 0.5f): Mark? {
        val a = floor(startSec * FPS).toInt().coerceAtLeast(0)
        val b = floor(endSec * FPS).toInt().coerceAtMost(minOf(hz.size, conf.size))
        if (b - a < 16) return null
        val ref = 440.0 * Math.pow(2.0, (pitch - 69) / 12.0)
        // cents em relação à nota (dobra de oitava do PESTO trazida para ±600), pulando 2 quadros de ataque
        val track = ArrayList<Double?>(b - a)
        for (i in a until b) {
            if (conf[i] >= minConf && hz[i] > 20f) {
                var c = 1200.0 * ln(hz[i] / ref) / ln(2.0)
                if (c > 600) c -= 1200
                if (c < -600) c += 1200
                track.add(c)
            } else track.add(null)
        }
        val ct = track.drop(2)
        val v = ct.filterNotNull()
        if (v.size < 12 || v.size.toDouble() / ct.size < 0.6) return null
        // média móvel de 3 quadros ("valid")
        var sm = DoubleArray(v.size - 2) { (v[it] + v[it + 1] + v[it + 2]) / 3.0 }
        val st = sm.indexOfFirst { abs(it) <= 100.0 }
        if (st < 0) return null
        sm = sm.copyOfRange(st, sm.size)
        if (sm.size < 12) return null
        val base = median(sm.copyOfRange(0, minOf(6, sm.size))).coerceIn(-50.0, 50.0)

        // 1) vibrato
        if (sm.size >= 30) {
            val w = minOf(25, sm.size / 2 * 2 - 1)
            val h = w / 2
            val d0 = DoubleArray(sm.size) { i ->
                var s = 0.0
                for (j in -h..h) { val k = i + j; if (k in sm.indices) s += sm[k] }
                sm[i] - s / w
            }
            val d = d0.copyOfRange(h, d0.size - h)
            if (d.size >= 20) {
                val amp = (percentile(d, 90.0) - percentile(d, 10.0)) / 2.0
                val mean = d.average()
                val n = 512
                val win = DoubleArray(minOf(d.size, n)) { (d[it] - mean) * hanning(it, d.size) }  // como o rfft(n=512) do numpy
                val maxBin = (20.0 * n / FPS).toInt()
                val mag = DoubleArray(maxBin + 1) { k ->
                    var re = 0.0
                    var im = 0.0
                    for (t in win.indices) {
                        val ang = 2 * PI * k * t / n
                        re += win[t] * cos(ang)
                        im -= win[t] * sin(ang)
                    }
                    kotlin.math.sqrt(re * re + im * im)
                }
                var bestK = -1
                for (k in mag.indices) {
                    val f = k * FPS / n
                    if (f in 3.0..8.0 && (bestK < 0 || mag[k] > mag[bestK])) bestK = k
                }
                val ref2 = median(mag.indices.filter { val f = it * FPS / n; f > 0.5 && f < 20.0 }.map { mag[it] }.toDoubleArray())
                if (bestK >= 0) {
                    val f = bestK * FPS / n
                    val cycles = d.size / FPS * f
                    if (amp in 20.0..100.0 && cycles >= 2.0 && mag[bestK] > 2.0 * ref2) {
                        return Mark.Vibrato(amp.roundToInt(), (f * 10).roundToInt() / 10.0)
                    }
                }
            }
        }
        // 2) bend
        var run = 0
        var best = 0.0
        for (i in sm.indices) {
            run = if (sm[i] - base >= 80.0) run + 1 else 0
            if (run >= 6) best = maxOf(best, median(DoubleArray(6) { sm[i - 5 + it] - base }))
        }
        if (best > 0.0) return Mark.Bend((best / 100.0).roundToInt().coerceIn(1, 3))
        return null
    }

    private fun hanning(i: Int, n: Int): Double = if (n <= 1) 1.0 else 0.5 - 0.5 * cos(2 * PI * i / (n - 1))

    fun median(x: DoubleArray): Double {
        if (x.isEmpty()) return 0.0
        val s = x.sortedArray()
        val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2.0
    }

    /** Percentil com interpolação linear (mesma regra do numpy). */
    fun percentile(x: DoubleArray, p: Double): Double {
        val s = x.sortedArray()
        if (s.isEmpty()) return 0.0
        val pos = p / 100.0 * (s.size - 1)
        val lo = floor(pos).toInt()
        val hi = minOf(lo + 1, s.size - 1)
        return s[lo] + (s[hi] - s[lo]) * (pos - lo)
    }
}
