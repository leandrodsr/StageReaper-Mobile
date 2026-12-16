package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * v7.6.1 (sintético; nenhum áudio protegido): pico falso do Beat This! antes do preenchimento (Kamelot), Steady-First
 * (grade reta com BPM em 3 casas quando a bateria fica < 15 ms da reta; Mapa Variável numa faixa ao vivo ±3%) e 12/8
 * contínuo através de uma virada de bateria (c. 109 de Nothing Ever Dies).
 */
class StageV761Test {

    @Test
    fun spuriousPeakBeforeHalfTimeBeatIsDropped() {
        val p = 60.0 / 170.0
        val clean = ArrayList<Double>()
        val raw = ArrayList<Double>()
        var t = 0.5
        for (i in 0 until 200) { clean.add(t); raw.add(t); t += p }          // 170 BPM
        for (i in 0 until 40) {                                              // meio-tempo do Beat This! + pico falso 80 ms antes
            t += 2 * p
            clean.add(t)
            if (i % 5 == 2) raw.add(t - 0.080)
            raw.add(t)
        }
        for (i in 0 until 100) { t += p; clean.add(t); raw.add(t) }
        val out = StudioBeatGrid.dropSpurious(raw.toDoubleArray())
        assertEquals("só os picos falsos saem", clean.size, out.size)
        for (i in out.indices) assertEquals(clean[i], out[i], 1e-12)
        // grade limpa não muda (NED/Kiss/Spring: idênticas na bancada)
        val steady = DoubleArray(300) { 0.4 + it * 0.411 }
        assertEquals(steady.toList(), StudioBeatGrid.dropSpurious(steady).toList())
    }

    private fun drums(truth: DoubleArray, seed: Int): DoubleArray {
        var s = seed.toLong()
        fun rnd(): Double { s = (s * 1103515245L + 12345L) % 2147483648L; return s / 2147483648.0 }
        val out = ArrayList<Double>()
        for (i in 0 until truth.size - 1) {
            out.add(truth[i] + (rnd() - 0.5) * 0.004)                              // bumbo/caixa no tempo
            out.add(0.5 * (truth[i] + truth[i + 1]) + (rnd() - 0.5) * 0.004)       // e no contratempo
        }
        return out.toDoubleArray()
    }

    @Test
    fun steadyStudioTrackBecomesStraightGridWithThreeDecimals() {
        val p = 60.0 / 146.0
        val truth = DoubleArray(600) { 0.38 + it * p }
        // grade detectada com serrilhado de 2 ms e o "calombo" de 17 ms do 3:2 (o erro é da grade, não da música)
        val det = DoubleArray(truth.size) { i ->
            truth[i] + ((i * 7919) % 13 - 6) * 0.3e-3 + 0.017 * kotlin.math.exp(-((i - 350) / 9.0) * ((i - 350) / 9.0))
        }
        val hits = drums(truth, 7)
        val drift = SteadyGrid.drumDriftMs(det, hits)
        assertTrue("bateria perto da reta: $drift ms", drift < SteadyGrid.MAX_DRIFT_MS)
        val line = SteadyGrid.lineBeats(det)
        assertEquals("BPM com 3 casas", 146.000, 60.0 / (line[1] - line[0]), 0.005)
        for (i in 1 until line.size - 1) assertEquals("jitter zero", line[i] - line[i - 1], line[i + 1] - line[i], 1e-9)
        assertTrue("o calombo some: ${abs(line[350] - truth[350]) * 1000} ms", abs(line[350] - truth[350]) < 0.003)
        val r = UnifiedGrid.build(det, 4, hits, 0L, 0L, drumHits = hits)!!
        assertTrue(r.steady)
        assertEquals("abre em Andamento Fixo", NativeAudioBridge.MAP_MODE_LOCKED_GRID, BeatMapPayload.parse(r.json)!!.lockMode)
        assertEquals(146.0, r.bpm, 0.01)
        assertTrue(r.summary, r.summary.contains("grade reta") && Regex("\\d+\\.\\d{3} BPM").containsMatchIn(r.summary))
        // sem bateria neural: Mapa Variável como antes
        val v = UnifiedGrid.build(det, 4, hits, 0L, 0L)!!
        assertFalse(v.steady)
        assertEquals(NativeAudioBridge.MAP_MODE_VARIABLE_MAP, BeatMapPayload.parse(v.json)!!.lockMode)
    }

    @Test
    fun liveTrackOscillatingThreePercentKeepsVariableMap() {
        val t = ArrayList<Double>()
        var x = 0.5
        while (x < 180.0) { t.add(x); x += 60.0 / (120.0 * (1.0 + 0.03 * sin(2 * PI * x / 40.0))) }
        val truth = t.toDoubleArray()
        val hits = drums(truth, 11)
        val drift = SteadyGrid.drumDriftMs(truth, hits)
        assertTrue("deriva real da banda: $drift ms", drift >= SteadyGrid.MAX_DRIFT_MS)
        val r = UnifiedGrid.build(truth, 4, hits, 0L, 0L, drumHits = hits)!!
        assertFalse(r.steady)
        assertEquals(NativeAudioBridge.MAP_MODE_VARIABLE_MAP, BeatMapPayload.parse(r.json)!!.lockMode)
        assertEquals("o Mapa Variável segue as batidas", truth[100], r.beatsSec[100], 1e-9)
    }

    @Test
    fun compoundSectionStaysContinuousThroughADrumFill() {
        val p = 60.0 / 146.0
        val beats = DoubleArray(150 * 4) { 0.38 + it * p }
        val hits = ArrayList<Double>()
        for (b in 0 until beats.size - 1) {
            val bar = b / 4                        // 0-based: c. 79 = 78, c. 109 = 108, c. 133 = 132
            val subs = when {
                bar == 108 -> doubleArrayOf(0.0, 0.25, 0.5, 0.75)                 // virada reta (c. 109)
                bar in 78..132 -> doubleArrayOf(0.0, 1.0 / 3, 2.0 / 3)
                else -> doubleArrayOf(0.0, 0.25, 0.5, 0.75)
            }
            for (s in subs) hits.add(beats[b] + s * p)
        }
        val secs = TxMeterSections.detectOnBeats(beats, hits.toDoubleArray(), 4, UnifiedGrid.MIN_RUN_MIX)
        assertEquals("c. 79–133 contínuo (sem quebrar no c. 109)", listOf(78..132), secs)
    }
}
