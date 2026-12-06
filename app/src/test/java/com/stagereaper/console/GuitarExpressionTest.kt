package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** v6.4: bends e vibrato pelo f0 (10 ms por quadro), mesmas regras da bancada em Python. */
class GuitarExpressionTest {
    private fun track(sec: Double, cents: (Double) -> Double): Pair<FloatArray, FloatArray> {
        val n = (sec * 100).toInt()
        val hz = FloatArray(n) { (440.0 * 2.0.pow(cents(it / 100.0) / 1200.0)).toFloat() }
        return hz to FloatArray(n) { 1f }
    }

    @Test
    fun vibratoIsDetected() {
        val (hz, cf) = track(1.4) { t -> if (t < 0.25) 0.0 else 45.0 * sin(2 * PI * 5.5 * (t - 0.25)) }
        val m = GuitarExpression.detect(hz, cf, 0.0, 1.4, 69)
        assertTrue("$m", m is GuitarExpression.Mark.Vibrato)
        m as GuitarExpression.Mark.Vibrato
        assertEquals(5.5, m.hz, 0.4)
        assertTrue(m.cents in 30..60)
    }

    @Test
    fun bendsAreSizedInSemitones() {
        for (semis in 1..3) {
            val (hz, cf) = track(1.0) { t -> when { t < 0.08 -> 0.0; t < 0.20 -> 100.0 * semis * (t - 0.08) / 0.12; else -> 100.0 * semis } }
            assertEquals(GuitarExpression.Mark.Bend(semis), GuitarExpression.detect(hz, cf, 0.0, 1.0, 69))
        }
    }

    @Test
    fun steadyNoteAndShortNoteGetNothing() {
        val (hz, cf) = track(1.0) { 5.0 }
        assertNull(GuitarExpression.detect(hz, cf, 0.0, 1.0, 69))
        assertNull(GuitarExpression.detect(hz, cf, 0.0, 0.1, 69))
    }

    @Test
    fun wideSlowVibratoIsNotABend() {
        // guitarra real do anexo: nota longa oscilando ±70 cents a 4,7 Hz
        val (hz, cf) = track(1.6) { t -> if (t < 0.1) 0.0 else 70.0 * sin(2 * PI * 4.7 * (t - 0.1)) }
        assertTrue(GuitarExpression.detect(hz, cf, 0.0, 1.6, 69) is GuitarExpression.Mark.Vibrato)
    }

    @Test
    fun numpyStylePercentile() {
        assertEquals(1.9, GuitarExpression.percentile(doubleArrayOf(1.0, 2.0, 3.0), 45.0), 1e-9)
        assertEquals(2.5, GuitarExpression.median(doubleArrayOf(4.0, 1.0, 2.0, 3.0)), 1e-9)
    }
}
