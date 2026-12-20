package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.5 (S25 F6): chimbal (fechado e aberto) nunca vira ride nem some; ride forte é ride; acento isolado é crash. */
class StageS25DrumsTest {
    private val fps = CymbalCalib.FPS

    private fun curveWith(frames: Int, peaks: List<Pair<Double, Float>>): FloatArray {
        val act = FloatArray(frames * StudioDrumNet.CLASSES)
        for ((sec, v) in peaks) act[(sec * fps).toInt() * StudioDrumNet.CLASSES + CymbalCalib.CYMBAL_CLASS] = v
        return act
    }

    @Test
    fun hiHatsArePassedThroughRideIsRideAndTheIsolatedAccentIsCrash() {
        val frames = (14 * fps).toInt()
        val closed = (0 until 32).map { 1.0 + it * 0.25 }                 // colcheias a 120 BPM
        val open = listOf(10.0, 11.0, 12.5)                              // chimbal aberto espaçado
        val ride = (0 until 28).map { 1.0 + it * 0.3 to 0.8f }           // condução forte, regular
        val crash = 12.0 to 0.95f
        val raw = ArrayList<Float>()
        for (t in closed + open) raw.addAll(listOf(t.toFloat(), 42f, 0.7f))
        for ((t, v) in ride + crash) raw.addAll(listOf(t.toFloat(), 49f, v))
        val r = CymbalCalib.refine(raw.toFloatArray(), curveWith(frames, ride + crash), frames, null, 44100)
        val keys = (0 until r.triples.size / 3).map { r.triples[it * 3] to r.triples[it * 3 + 1].toInt() }
        assertEquals("todo chimbal (fechado e aberto) continua chimbal", closed.size + open.size, keys.count { it.second == 42 })
        assertTrue("ride forte e regular: ${r.rides}", r.rides >= 26)
        assertEquals(CymbalCalib.CRASH, keys.first { kotlin.math.abs(it.first - 12.0f) < 1e-3 && it.second != 42 }.second)
        assertEquals(0, r.washDropped)
    }

    @Test
    fun anAccentAboveTheRidePatternIsStillCrash() {
        val frames = (6 * fps).toInt()
        val peaks = (0 until 12).map { 1.0 + it * 0.3 to if (it == 6) 0.98f else 0.62f }
        val r = CymbalCalib.refine(FloatArray(0), curveWith(frames, peaks), frames, null, 44100)
        val keys = (0 until r.triples.size / 3).associate { Math.round(r.triples[it * 3] * 100) to r.triples[it * 3 + 1].toInt() }
        assertEquals(CymbalCalib.CRASH, keys[280])           // 2,8 s: o acento destacado
        assertEquals(CymbalCalib.RIDE, keys[220])
    }
}
