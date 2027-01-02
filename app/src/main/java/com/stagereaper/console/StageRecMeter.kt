package com.stagereaper.console

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

/** v7.8c-ui — o que o medidor da aba Gravar mostra e como ele se chama (Kotlin puro, conferido na JVM). */
internal object RecMeterSpec {
    const val FLOOR_DB = -60f
    const val SILENCE_DB = -96f
    const val STEP_MS = 50L
    /** ~5 s de história na faixa de onda. */
    const val WAVE_POINTS = 96

    enum class Source { INPUT, MIX }

    /** A entrada só é medida se ela entra no arquivo; só com VS/Click o medidor é o da mixagem. */
    fun source(s: RecSources, inputLive: Boolean): Source =
        if (s.input && (inputLive || !(s.vs || s.click))) Source.INPUT else Source.MIX

    fun title(src: Source): String = if (src == Source.INPUT) "NÍVEL DE ENTRADA" else "NÍVEL DO MIX"

    /** "VS + CLICK • ST"; na entrada, o nome da interface. */
    fun badge(src: Source, s: RecSources, inputLabel: String, stereo: Boolean): String {
        val what = if (src == Source.INPUT) inputLabel
        else listOfNotNull("VS".takeIf { s.vs }, "CLICK".takeIf { s.click }).joinToString(" + ").ifEmpty { "SEM FONTE" }
        return "$what • ${if (stereo) "ST" else "MN"}"
    }

    fun norm(db: Float): Float = if (db.isFinite()) ((db - FLOOR_DB) / -FLOOR_DB).coerceIn(0f, 1f) else 0f

    fun toDb(peak: Float): Float = if (peak > 1e-5f) 20f * log10(peak) else SILENCE_DB

    fun label(db: Float): String = if (!db.isFinite() || db <= -90f) "-∞ dB" else String.format(java.util.Locale.forLanguageTag("pt-BR"), "%.1f dB", db)

    /** Sobe na hora e desce devagar, como um VU de mesa. */
    fun follow(prev: Float, target: Float): Float = if (target >= prev) target else max(target, prev - 0.06f)
    fun hold(prev: Float, level: Float): Float = max(level, prev - 0.015f)
}

/** História recente do nível, desenhada como faixa de onda. */
internal class RecWave(val size: Int) {
    private val v = FloatArray(size)
    private var head = 0

    fun push(level: Float) {
        v[head] = level.coerceIn(0f, 1f)
        head = (head + 1) % size
    }

    /** [i] = 0 é o mais antigo; [size] − 1 é agora. */
    operator fun get(i: Int): Float = v[(head + i) % size]
    fun isFlat(): Boolean = v.all { it < 0.01f }
}

/**
 * Nível do VS lido do próprio arquivo que o motor toca (s16 estéreo), no ponto em que ele está: o motor não informa o nível de
 * saída. Leva em conta o volume do VS; não inclui o Click.
 */
internal object VsFileLevel {
    private const val FRAME_BYTES = 4
    private const val RATE = 48_000
    private const val WINDOW_FRAMES = 2_400

    /** Pico 0..1 dos [bytes] s16 LE. */
    fun peak(bytes: ByteArray, count: Int): Float {
        var m = 0
        var i = 0
        while (i + 1 < count) {
            m = max(m, abs(((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF))))
            i += 2
        }
        return m / 32768f
    }

    fun offset(posSec: Float): Long = (posSec.coerceAtLeast(0f).toDouble() * RATE).toLong() * FRAME_BYTES

    fun read(raf: RandomAccessFile, posSec: Float, buf: ByteArray): Float {
        val at = offset(posSec)
        if (at >= raf.length()) return 0f
        raf.seek(at)
        return peak(buf, raf.read(buf))
    }

    fun buffer() = ByteArray(WINDOW_FRAMES * FRAME_BYTES)
}

/** Nível, pico retido e onda do visor. Lidos só no desenho: o resto da tela não recompõe a cada passo. */
@Stable
internal class RecMeter {
    var level by mutableFloatStateOf(0f)
        private set
    var peak by mutableFloatStateOf(0f)
        private set
    var db by mutableFloatStateOf(RecMeterSpec.SILENCE_DB)
        private set
    val tick = mutableIntStateOf(0)
    val wave = RecWave(RecMeterSpec.WAVE_POINTS)

    /** false = tudo parado em zero: o laço pode descansar. */
    fun step(targetDb: Float): Boolean {
        val target = RecMeterSpec.norm(targetDb)
        db = targetDb
        level = RecMeterSpec.follow(level, target)
        peak = RecMeterSpec.hold(peak, level)
        if (level == 0f && peak == 0f && wave.isFlat()) return false
        wave.push(level)
        tick.intValue++
        return true
    }
}

/** Alimenta o [RecMeter]: entrada = nível do motor; mix = arquivo do VS no ponto tocado. Parado e em silêncio, não gasta nada. */
@Composable
internal fun rememberRecMeter(source: RecMeterSpec.Source, inputLive: Boolean, inputDb: Float, vsPath: String?): RecMeter {
    val meter = remember { RecMeter() }
    val live by rememberUpdatedState(inputLive)
    val inDb by rememberUpdatedState(inputDb)
    LaunchedEffect(source, vsPath) {
        if (source == RecMeterSpec.Source.INPUT) {
            while (true) delay(if (meter.step(if (live) inDb else RecMeterSpec.SILENCE_DB)) RecMeterSpec.STEP_MS else IDLE_MS)
        }
        withContext(Dispatchers.IO) {
            val file = vsPath?.let { p -> runCatching { RandomAccessFile(File(p), "r") }.getOrNull() }
            try {
                val buf = VsFileLevel.buffer()
                while (true) {
                    val db = if (file != null && NativeAudioBridge.isVsPlaying()) vsDb(file, buf) else RecMeterSpec.SILENCE_DB
                    val moving = withContext(Dispatchers.Main) { meter.step(db) }
                    delay(if (moving) RecMeterSpec.STEP_MS else IDLE_MS)
                }
            } finally {
                runCatching { file?.close() }
            }
        }
    }
    return meter
}

private const val IDLE_MS = 200L

private fun vsDb(file: RandomAccessFile, buf: ByteArray): Float = RecMeterSpec.toDb(
    runCatching { VsFileLevel.read(file, NativeAudioBridge.getVsPositionSec(), buf) }.getOrDefault(0f) * NativeAudioBridge.vsVolumeSent)
