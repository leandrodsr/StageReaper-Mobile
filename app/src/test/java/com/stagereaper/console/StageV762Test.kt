package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v7.6.2 (sintético): o .beatmap confiável vence o BPM antigo salvo na música (Kamelot abria em 85 no S25) e o ajuste
 * fino do Tempo 1 numa grade reta desliza a grade sem perder os trechos 12/8 nem a Virada Composta.
 */
class StageV762Test {

    @Test
    fun trustedMapBeatsLegacySongBpm() {
        assertEquals(169.994f, StageTempoResolve.resolve(85f, 169.994f, 85f, 120f), 1e-4f)
        val n = StageTempoResolve.notice.value
        assertNotNull(n)
        assertTrue(n!!, n.contains("(85)") && n.contains("169,994"))
        // BPM arredondado da música (170 × 169,994): segue o mapa sem aviso
        assertEquals(169.994f, StageTempoResolve.resolve(170f, 169.994f, null, null), 1e-4f)
        assertNull(StageTempoResolve.notice.value)
        // sem mapa confiável: música > VS salvo > banda > 120
        assertEquals(85f, StageTempoResolve.resolve(85f, null, 90f, 120f), 0f)
        assertEquals(90f, StageTempoResolve.resolve(null, null, 90f, 100f), 0f)
        assertEquals(100f, StageTempoResolve.resolve(null, null, null, 100f), 0f)
        assertEquals(120f, StageTempoResolve.resolve(null, null, null, null), 0f)
        assertEquals("mapa fora da faixa não vale", 85f, StageTempoResolve.resolve(85f, 400f, null, null), 0f)
    }

    /** Grade reta (Steady-First) de 146 BPM com 12/8 nos c. 21–36. */
    private fun steadyCompoundMap(): Pair<BeatMapPayload, Long> {
        val p = 60.0 / 146.0
        val beats = DoubleArray(260) { 0.38 + it * p }
        val hits = ArrayList<Double>()
        for (b in 0 until beats.size - 1) {
            val subs = if (b / 4 in 20..35) doubleArrayOf(0.0, 1.0 / 3, 2.0 / 3) else doubleArrayOf(0.0, 0.5)
            for (s in subs) hits.add(beats[b] + s * p)
        }
        val h = hits.toDoubleArray()
        val frames = (120.0 * 48000).toLong()
        val r = UnifiedGrid.build(beats, 4, h, frames, 0L, drumHits = h)!!
        assertTrue("grade reta", r.steady)
        return BeatMapPayload.parse(r.json)!! to frames
    }

    @Test
    fun fineDownbeatAdjustOnStraightGridKeepsCompoundSections() {
        val (base, frames) = steadyCompoundMap()
        assertEquals(NativeAudioBridge.MAP_MODE_LOCKED_GRID, base.lockMode)
        val g0 = BeatgridOps.grid(base.rawJson)!!
        assertTrue(g0.compound.any { it })
        val json = BeatMapReviewEditor.withDownbeat(base, base, base.downbeatSample + 960L, frames)!!   // +20 ms
        val out = BeatMapPayload.parse(json)!!
        val g1 = BeatgridOps.grid(json)!!
        assertEquals("continua reta", NativeAudioBridge.MAP_MODE_LOCKED_GRID, out.lockMode)
        assertEquals("BPM mantido", base.bpm, out.bpm, 1e-4f)
        assertEquals("Tempo 1 no ponto pedido", base.downbeatSample + 960L, out.downbeatSample)
        assertEquals("12/8 e Virada Composta preservados", g0.compound.count { it }, g1.compound.count { it })
        assertEquals(g0.secs[50] + 0.020, g1.secs[50], 1e-6)
        assertTrue(out.isManual)
    }
}
