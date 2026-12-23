package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.7.1 — crash das Constraints no Estúdio e a onda do Cockpit em pontinhos (S25, 23/12). */
class StageV771FixTest {
    private val maxConstraintPx = 262_143

    @Test
    fun pillWidthNeverOverflowsConstraints() {
        // a V7.7 passava Int.MAX_VALUE / 4 dp: × 3 (S25) = 1 610 612 733 px → IllegalArgumentException
        for (asked in listOf(Int.MAX_VALUE / 4, Int.MAX_VALUE, STUDIO_PILL_WIDE_DP, STUDIO_PILL_MAX_DP, -5)) {
            val px = safeWidthDp(asked).toLong() * 4                // densidade 4 (pior caso)
            assertTrue("$asked dp → $px px", px in 0 until maxConstraintPx.toLong())
        }
        assertEquals(STUDIO_PILL_WIDE_DP, safeWidthDp(STUDIO_PILL_WIDE_DP))
        assertEquals(168, safeWidthDp(STUDIO_PILL_MAX_DP))
    }

    private fun assertVisibleAndVaried(name: String, fracs: FloatArray) {
        for ((heightDp, min, max) in listOf(Triple(44f, 6f, 40f), Triple(28f, 5f, 26f))) {
            val dps = fracs.map { WaveSeek.barDp(it, heightDp) }
            assertTrue("$name ${heightDp}dp: mínimo ${dps.minOrNull()}", dps.all { it >= min - 1e-4f && it <= max + 1e-4f })
            val spread = dps.maxOrNull()!! - dps.minOrNull()!!
            assertTrue("$name ${heightDp}dp: alturas variadas (spread $spread dp)", spread >= 6f)
            // barra de 3 dp: precisa ser bem mais alta que larga para não virar ponto
            assertTrue("$name: nunca ponto", dps.all { it >= WaveSeek.BAR_DP + 2f - 1e-4f })
        }
    }

    @Test
    fun waveBarsStayVisibleAndVariedForCompressedDynamicAndEmptySongs() {
        val metal = FloatArray(52) { 0.80f + 0.16f * ((it * 7) % 11) / 10f }   // 0,80..0,96
        val dynamic = FloatArray(52) { 0.05f + 0.93f * ((it * 5) % 13) / 12f } // 0,05..0,98
        val narrow = FloatArray(52) { 0.90f + 0.04f * (it % 3) / 2f }          // p95 − p10 < 0,08
        assertVisibleAndVaried("metal comprimido", WaveSeek.normalized(metal))
        assertVisibleAndVaried("dinâmico", WaveSeek.normalized(dynamic))
        assertVisibleAndVaried("faixa estreita", WaveSeek.normalized(narrow))
        assertVisibleAndVaried("constante", WaveSeek.normalized(FloatArray(52) { 1f }))
        assertVisibleAndVaried("vazio (cache carregando)", WaveSeek.normalized(FloatArray(52)))
        assertEquals(0, WaveSeek.normalized(FloatArray(0)).size)
    }

    @Test
    fun peaksAverageTheSliceInsteadOfSaturatingAtTheMax() {
        // banda normalizada pelo p99: todo trecho tem algum quadro em 255 — o máximo saturava todas as fatias em 1,0
        val n = 400
        val low = ByteArray(n) { i -> (if (i % 50 == 0) 255 else if (i < 200) 40 else 200).toByte() }
        val w = WaveBands(0.01, low, low.copyOf(), low.copyOf())
        val p = WaveSeek.peaks(w, 4f, 4)
        assertTrue("trecho calmo < trecho cheio: ${p.toList()}", p[0] < 0.3f && p[3] > 0.7f)
        assertTrue(p.all { it < 1f })
    }

    @Test
    fun livePulseIsClearlyVisibleAroundTheNeedleOnly() {
        assertEquals(9, (-10..10).count { WaveSeek.pulseExtraDp(it, 1f) > 0f })
        assertTrue(WaveSeek.pulseExtraDp(0, 1f) in 6f..14f)
        assertEquals(0f, WaveSeek.pulseExtraDp(0, 0f), 0f)
        assertTrue(WaveSeek.pulseScale(0, 1f) >= 1.45f)
    }

    // V7.7.3: a onda volta ao azul/ciano (o degradê VU da v7.7.2 saiu)
    @Test
    fun waveColorsAreBackToCyanOnSlate() {
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0C7F99), WaveSeek.tone(0, 10, played = true))
        assertEquals(androidx.compose.ui.graphics.Color(0xFF00E5FF), WaveSeek.tone(10, 10, played = true))
        assertEquals(androidx.compose.ui.graphics.Color(0xFF263740), WaveSeek.tone(20, 10, played = false))
        assertEquals("agulha no início: tudo ciano cheio", androidx.compose.ui.graphics.Color(0xFF00E5FF), WaveSeek.tone(0, 0, played = true))
        // degradê contínuo (sem zebra): o azul cresce barra a barra até a agulha
        val blues = (0..10).map { WaveSeek.tone(it, 10, played = true).blue }
        assertTrue(blues.zipWithNext().all { (a, b) -> b >= a })
    }
}
