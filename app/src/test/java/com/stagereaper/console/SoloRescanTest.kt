package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.1 (Frente 6b) — re-scan cirúrgico: só os compassos marcados mudam; o resto da guitarra volta idêntico. */
class SoloRescanTest {
    private fun n(s: Double, k: Int) = StudioTranscriber.TxNote(s, s + 0.2, k, 90)

    @Test
    fun parsesBarRanges() {
        assertEquals(listOf(34..36, 51..51), SoloRescan.parseBars("34-36, 51"))
        assertEquals(listOf(34..37), SoloRescan.parseBars("36–37; 34-35"))       // funde vizinhos e ordena
        assertEquals(listOf(10..12), SoloRescan.parseBars("12-10"))
        assertTrue(SoloRescan.parseBars("solo, abc, -").isEmpty())
        assertTrue(SoloRescan.parseBars("").isEmpty())
        assertEquals(listOf(1..2), SoloRescan.parseBars("0-2"))
    }

    @Test
    fun gridInverseMatchesQuarterAt() {
        val g = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 48000.0))
        for (q in listOf(0.0, 1.5, 7.25, 40.0)) assertEquals(q, g.quarterAt(SoloRescan.secAt(g, q)), 1e-6)
        // 120 BPM, Tempo 1 em 1 s: compasso 3 começa em 1 + 2 × 2 s = 5 s
        val (s, e) = SoloRescan.window(g, 0.0, 3..3)
        assertEquals(5.0, s, 1e-6)
        assertEquals(7.0, e, 1e-6)
        val (sm, em) = SoloRescan.window(g, 0.0, 3..3, marginBars = 1)
        assertEquals(3.0, sm, 1e-6)
        assertEquals(9.0, em, 1e-6)
    }

    @Test
    fun mergeTouchesOnlySoloBars() {
        val old = listOf(n(1.0, 60), n(5.5, 62), n(6.9, 64), n(8.0, 65))
        val fresh = listOf(n(4.0, 70), n(5.25, 71), n(6.0, 72), n(7.5, 73))
        val solo = listOf(5.0 to 7.0)
        val out = SoloRescan.merge(old, fresh, solo)
        assertEquals(listOf(60, 71, 72, 65), out.map { it.key })
        // fora do solo: idêntico (mesmas instâncias, mesma ordem)
        assertTrue(out.first() === old.first() && out.last() === old.last())
        assertEquals(old, SoloRescan.merge(old, fresh, emptyList()))
    }
}
