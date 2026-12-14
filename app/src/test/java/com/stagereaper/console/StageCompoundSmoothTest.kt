package com.stagereaper.console

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor

/**
 * v7.5.2 — calibração final do Mapa Variável (sintético; nenhum áudio protegido):
 *  (a) filtro anti-jitter do 12/8: a oscilação da polirritmia 3:2 (até ~18 ms) cai para < 3 ms, seguindo o pulso real;
 *  (b) continuidade de fase na entrada (c. 79) e na saída (c. 108) do trecho composto; fora dele nada muda;
 *  (c) chave Virada Composta: LEDs 4×3 / 2×3 com ON, 4/4 com OFF; Mapa Variável padrão da grade unificada.
 * Mesmo sintético da bancada (`/home/claude/bench/v752`, `smooth.py`).
 */
class StageCompoundSmoothTest {
    private val p = 60.0 / 146.0
    private val n = 600
    private val truth = DoubleArray(n) { 0.38 + it * p }
    private val sec = 312..431                 // c. 79–108 (4 pulsos por compasso, a partir do Tempo 1)

    private fun jitteryBeats(): DoubleArray {
        val b = truth.copyOf()
        for (i in sec) {
            val x = i - 312
            val bump = 17e-3 * exp(-((i - 350) / 9.0) * ((i - 350) / 9.0))
            b[i] = truth[i] + bump + ((x * 7919) % 13 - 6) * 0.25e-3
        }
        return b
    }

    /** Golpes do ADTOF: tercinas no trecho, semicolcheias fora, ±2 ms de mão, quantizados em quadros de 10 ms. */
    private fun hits(): DoubleArray {
        var seed = 12345L
        fun rnd(): Double { seed = (seed * 1103515245L + 12345L) % 2147483648L; return seed / 2147483648.0 }
        val out = ArrayList<Double>()
        for (b in 0 until n - 1) {
            val bar = b / 4
            val subs = if (bar in 78..106) doubleArrayOf(0.0, 1.0 / 3, 2.0 / 3) else doubleArrayOf(0.0, 0.25, 0.5, 0.75)
            for (s in subs) {
                val t = truth[b] + s * p + (rnd() - 0.5) * 0.004
                out.add(floor(t * 100.0) / 100.0 + 0.005)
            }
        }
        return out.toDoubleArray()
    }

    private fun maxDevMs(b: DoubleArray, r: IntRange) = r.maxOf { abs(b[it] - truth[it]) } * 1000.0

    @Test
    fun compoundJitterDropsBelowThreeMs() {
        val before = jitteryBeats()
        val after = StageCompoundSmooth.smooth(before, listOf(sec), hits())
        assertTrue("sintético reproduz a oscilação do S25: ${maxDevMs(before, sec)}", maxDevMs(before, sec) > 15.0)
        assertTrue("desvio residual < 3 ms: ${maxDevMs(after, sec)}", maxDevMs(after, sec) < 3.0)
        var osc = 0.0
        for (i in sec.first - 1..sec.last) osc = maxOf(osc, abs(after[i + 1] - after[i] - p))
        assertTrue("intervalos sem oscilação (${osc * 1000} ms)", osc < 0.0025)
        assertTrue(StageCompoundSmooth.maxShiftMs(before, after) in 10.0..30.0)
    }

    @Test
    fun phaseIsContinuousAtEntryAndExitAndNothingMovesOutside() {
        val before = jitteryBeats()
        val after = StageCompoundSmooth.smooth(before, listOf(sec), hits())
        assertArrayEquals(before.copyOfRange(0, sec.first), after.copyOfRange(0, sec.first), 0.0)
        assertArrayEquals(before.copyOfRange(sec.last + 1, n), after.copyOfRange(sec.last + 1, n), 0.0)
        for (edge in intArrayOf(sec.first, sec.last + 1)) {       // Tempo 1 do c. 79 e do c. 108
            for (i in edge - 2..edge + 2) {
                val d = (after[i + 1] - after[i] - p) * 1000.0
                assertTrue("intervalo junto à fronteira $edge: $d ms", abs(d) < 2.0)
            }
            // os 4 pulsos seguem no mesmo andamento (sem multiplicar o BPM)
            val bpmIn = 60.0 / ((after[edge + 3] - after[edge - 1]) / 4.0)
            assertEquals(146.0, bpmIn, 1.0)
        }
    }

    @Test
    fun noHitsOrNoSectionsMeansNoChange() {
        val b = jitteryBeats()
        assertArrayEquals(b, StageCompoundSmooth.smooth(b, emptyList(), hits()), 0.0)
        assertArrayEquals(b, StageCompoundSmooth.smooth(b, listOf(sec), DoubleArray(0)), 0.0)
        assertEquals(listOf(312..431), StageCompoundSmooth.beatRanges(listOf(78..107), 4, n))
        assertEquals(listOf(4..5), StageCompoundSmooth.beatRanges(listOf(1..1), 4, 6))
    }

    @Test
    fun unifiedGridOpensInVariableMapAndVariableEditKeepsIt() {
        val hits = hits()
        val frames = (240.0 * 48000.0).toLong()
        val r = UnifiedGrid.build(truth.copyOfRange(0, 560), 4, hits, frames, -1L)!!
        val map = BeatMapPayload.parse(r.json)!!
        assertEquals("Mapa Variável é o padrão", NativeAudioBridge.MAP_MODE_VARIABLE_MAP, map.lockMode)
        assertEquals(0, r.tempoChanges)
        assertTrue("12/8 detectado no trecho de tercinas: ${r.compound}", r.compound.isNotEmpty())
        assertTrue("grade já certa: o filtro quase não mexe (${r.smoothMaxMs} ms)", r.smoothMaxMs < 3.0)
        val fixed = BeatMapPayload.parse(StageMapEdits.build(StageMapEdit.Fixed, map, map, frames)!!)!!
        assertEquals("Andamento Fixo continua como opção", NativeAudioBridge.MAP_MODE_LOCKED_GRID, fixed.lockMode)
        val variable = BeatMapPayload.parse(StageMapEdits.build(StageMapEdit.Variable, fixed, map, frames)!!)!!
        assertEquals(NativeAudioBridge.MAP_MODE_VARIABLE_MAP, variable.lockMode)
        assertFalse("revisão na grade atual não é refeita", StageGridHeal.isOutdatedVariable(variable))
        val old = BeatMapPayload.parse(org.json.JSONObject(variable.rawJson).put("gridEngine", "beat_this+adtof/v7.5").toString())!!
        assertTrue("Mapa Variável sobre a grade v7.5 é refeito na grade nova", StageGridHeal.isOutdatedVariable(old))
        assertEquals(StageGridHeal.Decision.AUTO_HEAL, StageGridHeal.decide(old, map))
    }

    @Test
    fun compoundTurnSwitchDrivesTheLeds() {
        val on12 = CompoundTurn.ledMeter(1, 12, 8, false)
        val leds12 = MeterLayout.leds(on12.num, on12.den, on12.dotted)
        assertEquals("12/8: 4 grupos de 3", 4, leds12.pulses)
        assertTrue(leds12.ternary && on12.section)
        val on6 = CompoundTurn.ledMeter(1, 6, 8, false)
        assertEquals("6/8: 2 grupos de 3", 2, MeterLayout.leds(on6.num, on6.den, on6.dotted).pulses)
        val off = CompoundTurn.ledMeter(2, 12, 8, true)
        assertEquals(4, off.num); assertEquals(4, off.den); assertFalse(off.dotted)
        assertFalse(MeterLayout.leds(off.num, off.den, off.dotted).ternary)
        val plain = CompoundTurn.ledMeter(0, 4, 4, false)
        assertEquals(4, plain.num); assertFalse(plain.section)
        val wholeSix = CompoundTurn.ledMeter(0, 6, 8, true)
        assertTrue("faixa inteira 6/8 mantém o comportamento anterior", wholeSix.dotted && !wholeSix.section)
        assertEquals("Virada ON", CompoundTurn.summary(true))
        assertEquals("Virada OFF", CompoundTurn.summary(false))
    }
}
