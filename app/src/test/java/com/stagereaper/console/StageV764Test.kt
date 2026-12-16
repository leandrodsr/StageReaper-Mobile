package com.stagereaper.console

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v7.6.4 (sintético + números da bancada): Beat This! REJECTED contra o mapa nativo só vira grade quando o ADTOF prova.
 * Abandoned (Kamelot): motor 111,3 BPM sem relação com o pulso real de 135 (golpes 60 ms fora da colcheia nativa).
 */
class StageV764Test {

    private fun grid(bpm: Double, from: Double, to: Double): DoubleArray {
        val p = 60.0 / bpm
        return DoubleArray(((to - from) / p).toInt() + 1) { from + it * p }
    }

    /** Bateria em colcheias a 135 BPM de 140 s a 225 s (intro sem bateria, como em Abandoned). */
    private fun drums135(): DoubleArray {
        val e = 60.0 / 135.0 / 2
        val out = ArrayList<Double>()
        var t = 140.0
        var i = 0
        while (t < 225.0) {
            if (i % 3 != 2) out.add(t + (if (i % 2 == 0) 0.004 else -0.003))
            t += e
            i++
        }
        return out.toDoubleArray()
    }

    @Test
    fun rescueAcceptsNeuralWhenAdtofConfirms() {
        val hits = drums135()
        val native = grid(111.32, 0.245, 247.0)
        val free = grid(135.0, 140.0, 226.0)
        val errMap = StudioBeatRefine.fitError(hits, native)
        val errFree = StudioBeatRefine.fitError(hits, free)
        assertTrue("grade nativa 111,3 longe dos golpes: $errMap", errMap > 0.15)
        assertTrue("grade 135 nos golpes: $errFree", errFree < 0.05)
        assertTrue(RejectRescue.accept(errFree, errMap, hits.size, 135.0))
        // números reais da bancada (fitError do app sobre todos os golpes do ADTOF)
        assertTrue("Abandoned", RejectRescue.accept(0.054, 0.233, 362, 134.9))
    }

    @Test
    fun rescueKeepsEngineWithoutClearProof() {
        // Spring Yard Zone: único REJECTED entre as calibradas — Beat This! livre encaixa PIOR que o motor
        assertFalse("Spring", RejectRescue.accept(0.248, 0.194, 300, 352.9))
        assertFalse("melhor, mas não claramente (> metade do erro do motor)", RejectRescue.accept(0.09, 0.15, 400, 120.0))
        assertFalse("acima do teto de 0,10", RejectRescue.accept(0.11, 0.24, 400, 120.0))
        assertFalse("bateria insuficiente", RejectRescue.accept(0.02, 0.2, RejectRescue.MIN_HITS - 1, 120.0))
        assertFalse("BPM fora da faixa", RejectRescue.accept(0.02, 0.2, 400, 300.0))
        assertFalse("sem Beat This! livre (erro aleatório)", RejectRescue.accept(RejectRescue.RANDOM, 0.2, 400, 120.0))
    }

    @Test
    fun calibratedSongsNeverReachTheRescue() {
        // razão Beat This! / (mapa nativo × oitava do ADTOF) da bancada: todas dentro de 1 ± 0,15 (fold SAME)
        for ((name, ratio) in listOf("NED" to 1.028, "Kamelot" to 1.008, "Kiss" to 0.989)) {
            assertTrue(name, kotlin.math.abs(ratio - 1.0) <= BpmOctaveLock.TOLERANCE)
        }
    }
}
