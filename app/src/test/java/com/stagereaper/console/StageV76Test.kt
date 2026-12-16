package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * v7.6 (sintético; nenhum áudio protegido): oitava pelo ADTOF (85 → 170 só em power metal rápido), Tempo 1 pela
 * bateria, editor de grade (girar ±1 tempo, ajuste fino, cravar no toque), loops quantizados/Hot Cues e onda 3 bandas.
 */
class StageV76Test {
    private fun grid(n: Int, p: Double, t0: Double = 0.4) = DoubleArray(n) { t0 + it * p }

    /** Power metal a 170: bumbo em semicolcheias do pulso rápido (pedal duplo), caixa no 2 e 4 do pulso rápido. */
    private fun metalKit(fast: DoubleArray): DrumKit {
        val p = fast[1] - fast[0]
        val k = ArrayList<Double>()
        val s = ArrayList<Double>()
        for (i in fast.indices) {
            for (q in 0 until 4) k.add(fast[i] + q * p / 4)
            if (i % 2 == 1) s.add(fast[i])
        }
        return DrumKit(k.toDoubleArray(), s.toDoubleArray(), DoubleArray(0))
    }

    @Test
    fun drumOctaveDoublesHalfTimeMetalOnly() {
        val fast = grid(600, 60.0 / 170.0)
        val slow = DoubleArray(300) { fast[2 * it] }
        assertEquals("85 → 170 (Kamelot)", 2, DrumOctave.factor(85.0, slow, metalKit(fast)))
        val st = DrumOctave.stats(slow, metalKit(fast))!!
        assertTrue(st.snareMain >= 0.9 && st.kicksPerFastBeat >= 1.5)
        // balada real a 85: bumbo no 1/3, caixa no 2/4 do pulso lento → mantém
        val ballad = DrumKit(DoubleArray(150) { slow[2 * it] }, DoubleArray(150) { slow[2 * it + 1] }, DoubleArray(0))
        assertEquals(1, DrumOctave.factor(85.0, slow, ballad))
        // fora da faixa 160–195 (Spring 100 → 200, Kiss 121 → 243, NED 146 → 292): nem entra
        for (bpm in doubleArrayOf(100.0, 121.4, 146.0)) {
            val f = grid(600, 30.0 / bpm)
            assertEquals(1, DrumOctave.factor(bpm, DoubleArray(300) { f[2 * it] }, metalKit(f)))
        }
        assertEquals("sem bateria suficiente", 1, DrumOctave.factor(85.0, slow.copyOf(20), metalKit(fast)))
    }

    /** Bateria 4/4 com Tempo 1 na batida [phase]: bumbo 1/3, caixa 2/4, prato no 1; introdução livre de [intro] batidas. */
    private fun backbeatKit(g: DoubleArray, phase: Int, intro: Int): DrumKit {
        val k = ArrayList<Double>(); val s = ArrayList<Double>(); val c = ArrayList<Double>()
        for (i in intro until g.size) {
            val r = Math.floorMod(i - phase, 4)
            if (r == 0 || r == 2) k.add(g[i]) else s.add(g[i])
            if (r == 0 && (i / 4) % 2 == 0) c.add(g[i])
        }
        return DrumKit(k.toDoubleArray(), s.toDoubleArray(), c.toDoubleArray())
    }

    @Test
    fun downbeatAnchorsOnDrumsAndKeepsAgreeingNeuralPhase() {
        val g = grid(200, 0.5)
        val kit = backbeatKit(g, 1, 16)
        assertEquals("entrada da bateria", 16, DrumAnchor.entry(g, kit))
        assertEquals("agree", DrumAnchor.anchor(g, 1, kit).source)
        val fix = DrumAnchor.anchor(g, 0, kit)
        assertEquals("Tempo 1 no 2 do Beat This! → corrigido", 1, fix.phase)
        assertEquals("adtof", fix.source)
        assertEquals("1 × 3 pelo prato", 1, DrumAnchor.anchor(g, 3, kit).phase)
        assertEquals("sem bateria: Beat This!", 2, DrumAnchor.anchor(g, 2, DrumKit(DoubleArray(0), DoubleArray(0), DoubleArray(0))).phase)
        assertEquals("3/4 não mexe", 0, DrumAnchor.anchor(g, 0, kit, meter = 3).phase)
        // régua até 0:00 numa introdução livre
        val (all, added) = DrumAnchor.projectBack(grid(100, 0.5, 5.2))
        assertEquals(10, added)
        assertTrue(all[0] >= 0.0 && all[0] < 0.5)
        assertEquals(5.2, all[added], 1e-9)
    }

    private fun unifiedJson(): String {
        val beats = grid(400, 60.0 / 146.0, 0.38)
        val hits = DoubleArray(399) { beats[it] + 0.002 }
        return UnifiedGrid.build(beats, 4, hits, (170.0 * 48000).toLong(), 0L)!!.json
    }

    @Test
    fun rotateMovesOnlyTheDownbeatAndShiftKeepsBpm() {
        val raw = unifiedJson()
        val base = BeatMapPayload.parse(raw)!!
        val f0 = BeatMapJson.frames(raw)!!
        val earlier = BeatgridOps.rotate(raw, -1)!!
        val g = BeatgridOps.grid(earlier)!!
        assertEquals(f0.toList(), BeatMapJson.frames(earlier)!!.toList())
        assertEquals("Tempo 1 um tempo antes", 3, g.barHeads[0])
        assertTrue(BeatMapPayload.parse(earlier)!!.isManual)
        val back = BeatgridOps.grid(BeatgridOps.rotate(earlier, 1)!!)!!
        assertEquals(0, back.barHeads[0])
        val shifted = BeatgridOps.shift(raw, 480L, (170.0 * 48000).toLong())!!
        val f1 = BeatMapJson.frames(shifted)!!
        assertEquals(f0[5] + 480.0, f1[5], 0.0)
        assertEquals(base.bpm, BeatMapPayload.parse(shifted)!!.bpm, 0.001f)
        // cravar: a batida mais perto do toque vira Tempo 1 e a grade vai até o toque
        val tap = Math.round(f0[10]) + 300L
        val craved = BeatgridOps.crave(raw, tap, (170.0 * 48000).toLong())!!
        val gc = BeatgridOps.grid(craved)!!
        val m = BeatMapPayload.parse(craved)!!
        val j = gc.nearestBeat(tap / 48000.0)
        assertEquals("a batida do toque fica no toque", tap.toDouble(), BeatMapJson.frames(craved)!![j], 0.0)
        assertEquals("e vira Tempo 1", 1, gc.inBar[j])
        assertTrue(m.isManual)
        assertEquals(base.bpm, m.bpm, 0.001f)
        // pelo caminho comum das edições
        assertNotNull(StageMapEdits.build(StageMapEdit.Rotate(1), base, base, (170.0 * 48000).toLong()))
        assertNotNull(StageMapEdits.build(StageMapEdit.Nudge(-12.0), base, base, (170.0 * 48000).toLong()))
    }

    @Test
    fun quantizedLoopsAndCuesSnapToBarHeads() {
        val g = BeatgridOps.grid(unifiedJson())!!
        val bar = g.secs[g.barHeads[1]] - g.secs[g.barHeads[0]]
        val pos = g.secs[g.barHeads[5]] + 0.3 * bar
        for (n in QuantLoop.SIZES) {
            val r = QuantLoop.range(g, pos, n)!!
            assertEquals(g.secs[g.barHeads[5]], r.first, 1e-9)
            assertEquals(g.secs[g.barHeads[5 + n]], r.second, 1e-9)
        }
        val end = QuantLoop.range(g, g.secs.last(), 8)!!
        assertTrue("no fim, o último loop inteiro", end.second <= g.secs.last() + 1e-9)
        assertEquals(g.secs[g.barHeads[5]], QuantLoop.cueAt(g, pos)!!, 1e-9)
        val cues = listOf(12.5, null, 80.0, null)
        assertEquals(cues, StageLoopCues.decode(StageLoopCues.encode(cues)))
        assertEquals(List<Double?>(4) { null }, StageLoopCues.decode(null))
    }

    @Test
    fun sectionCuesFollowCompoundMeter() {
        val beats = DoubleArray(260) { 0.38 + it * 60.0 / 146.0 }
        val hits = ArrayList<Double>()
        for (b in 0 until 259) {
            val subs = if (b / 4 in 20..35) doubleArrayOf(0.0, 1.0 / 3, 2.0 / 3) else doubleArrayOf(0.0, 0.5)
            for (s in subs) hits.add(beats[b] + s * 60.0 / 146.0)
        }
        val g = BeatgridOps.grid(UnifiedGrid.build(beats, 4, hits.toDoubleArray(), 0L, 0L)!!.json)!!
        val names = QuantLoop.sections(g).map { it.first }
        assertTrue(names.toString(), names.any { it.endsWith("12/8") } && names.any { it.endsWith("4/4") })
    }

    @Test
    fun waveBandsSplitLowsAndHighs() {
        val b = WaveBandsBuilder()
        val sr = WaveBands.SR
        for (i in 0 until sr) b.push(0.8 * sin(2 * PI * 60.0 * i / sr))       // 1 s de bumbo/grave
        for (i in 0 until sr) b.push(0.8 * sin(2 * PI * 8000.0 * i / sr))     // 1 s de prato/agudo
        val w = b.build()
        assertEquals(200, w.frames)
        val out = FloatArray(3)
        w.peak(0.2, 0.8, out); val lowPart = out.copyOf()
        w.peak(1.2, 1.8, out); val highPart = out.copyOf()
        assertTrue("graves no 1º segundo: ${lowPart.toList()}", lowPart[0] > 0.8f && lowPart[2] < 0.2f)
        assertTrue("agudos no 2º segundo: ${highPart.toList()}", highPart[2] > 0.8f && highPart[0] < 0.2f)
        assertNull(WaveBands.fromPcmFile(java.io.File("/nao/existe.pcm")))
        assertTrue(abs(w.hopSec - 0.01) < 1e-12)
    }
}
