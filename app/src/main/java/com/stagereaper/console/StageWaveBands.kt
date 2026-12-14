package com.stagereaper.console

import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp

/**
 * v7.6 — forma de onda em 3 bandas do VS para o editor de grade (estilo DJ): graves/bumbo (vermelho-laranja), médios/
 * caixa (verde-amarelo) e agudos/pratos (azul-branco). Pico por banda em quadros de 10 ms, a partir do PCM do VS
 * (s16 estéreo 48 kHz, o mesmo arquivo que o motor toca). Filtros de 1 polo: graves < 150 Hz, agudos > 2,5 kHz.
 * Calculada uma vez por áudio em thread de IO e guardada em memória.
 */
class WaveBands(val hopSec: Double, val low: ByteArray, val mid: ByteArray, val high: ByteArray) {
    val frames: Int get() = low.size

    /** Máximo (0–1) de cada banda entre os segundos [a] e [b]. */
    fun peak(a: Double, b: Double, out: FloatArray) {
        val i0 = (a / hopSec).toInt().coerceIn(0, frames)
        val i1 = (b / hopSec).toInt().coerceIn(i0, frames)
        var l = 0
        var m = 0
        var h = 0
        for (i in i0 until maxOf(i1, minOf(i0 + 1, frames))) {
            l = maxOf(l, low[i].toInt() and 0xFF)
            m = maxOf(m, mid[i].toInt() and 0xFF)
            h = maxOf(h, high[i].toInt() and 0xFF)
        }
        out[0] = l / 255f
        out[1] = m / 255f
        out[2] = h / 255f
    }

    companion object {
        const val SR = 48000
        const val HOP = 480
        const val LOW_HZ = 150.0
        const val HIGH_HZ = 2500.0

        /** PCM s16 LE estéreo do VS → bandas (null se o arquivo não abre). */
        fun fromPcmFile(file: File): WaveBands? = runCatching {
            val b = WaveBandsBuilder()
            BufferedInputStream(FileInputStream(file), 1 shl 16).use { input ->
                val buf = ByteArray(1 shl 16)
                var carry = -1
                var carryBytes = ByteArray(4)
                while (true) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    var i = 0
                    if (carry >= 0) {
                        while (carry < 4 && i < r) { carryBytes[carry++] = buf[i++] }
                        if (carry == 4) { b.push(frameOf(carryBytes, 0)); carry = -1 }
                    }
                    while (i + 4 <= r) { b.push(frameOf(buf, i)); i += 4 }
                    if (i < r) { carryBytes = ByteArray(4); carry = 0; while (i < r) carryBytes[carry++] = buf[i++] }
                }
            }
            b.build()
        }.getOrNull()

        private fun frameOf(a: ByteArray, i: Int): Double {
            val l = ((a[i + 1].toInt() shl 8) or (a[i].toInt() and 0xFF)).toShort().toInt()
            val r = ((a[i + 3].toInt() shl 8) or (a[i + 2].toInt() and 0xFF)).toShort().toInt()
            return (l + r) / 65536.0
        }
    }
}

/** Analisador incremental (amostras mono em −1..1), para o arquivo inteiro sem carregar tudo na memória. */
class WaveBandsBuilder {
    private val aLow = 1.0 - exp(-2.0 * PI * WaveBands.LOW_HZ / WaveBands.SR)
    private val aHigh = 1.0 - exp(-2.0 * PI * WaveBands.HIGH_HZ / WaveBands.SR)
    private var yLow = 0.0
    private var yHigh = 0.0
    private var n = 0
    private var pl = 0.0
    private var pm = 0.0
    private var ph = 0.0
    val low = ArrayList<Float>()
    val mid = ArrayList<Float>()
    val high = ArrayList<Float>()

    fun push(x: Double) {
        yLow += aLow * (x - yLow)
        yHigh += aHigh * (x - yHigh)
        pl = maxOf(pl, abs(yLow))
        pm = maxOf(pm, abs(yHigh - yLow))
        ph = maxOf(ph, abs(x - yHigh))
        if (++n == WaveBands.HOP) {
            low.add(pl.toFloat()); mid.add(pm.toFloat()); high.add(ph.toFloat())
            n = 0; pl = 0.0; pm = 0.0; ph = 0.0
        }
    }

    /** Cada banda normalizada pelo seu percentil 99 (cores equilibradas em qualquer mixagem). */
    fun build(): WaveBands = WaveBands(WaveBands.HOP.toDouble() / WaveBands.SR, norm(low), norm(mid), norm(high))

    private fun norm(v: ArrayList<Float>): ByteArray {
        if (v.isEmpty()) return ByteArray(0)
        val ref = v.sorted()[((v.size - 1) * 0.99).toInt()].coerceAtLeast(1e-6f)
        return ByteArray(v.size) { (v[it] / ref * 255f).coerceIn(0f, 255f).toInt().toByte() }
    }
}

/** Cache das bandas por áudio (só o último VS; o editor lê daqui). */
object WaveBandsCache {
    val current = mutableStateOf<Pair<String, WaveBands>?>(null)

    suspend fun ensure(pcmPath: String): WaveBands? {
        current.value?.let { if (it.first == pcmPath) return it.second }
        val w = withContext(Dispatchers.IO) { WaveBands.fromPcmFile(File(pcmPath)) } ?: return null
        current.value = pcmPath to w
        return w
    }
}
