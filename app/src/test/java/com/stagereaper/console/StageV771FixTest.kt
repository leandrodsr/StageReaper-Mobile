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

    // V7.7.2: degradê VU do medidor IN espelhado e ancorado na altura total da onda
    @Test
    fun waveGradientMirrorsTheInputMeterZonesOverTheWholeCanvas() {
        val low = androidx.compose.ui.graphics.Color(0xFF1DB954)
        val mid = androidx.compose.ui.graphics.Color(0xFFFFB300)
        val high = androidx.compose.ui.graphics.Color(0xFFFF453A)
        for (h in listOf(44f, 28f)) {
            val stops = WaveSeek.vuStops(h, low, mid, high)
            val ys = stops.map { it.first }
            assertTrue("$h dp: paradas crescentes de 0 a 1 $ys", ys.zipWithNext().all { (a, b) -> a <= b } && ys.first() == 0f && ys.last() == 1f)
            assertEquals(high, stops.first().second); assertEquals(high, stops.last().second)
            // espelhado: o mesmo de cima e de baixo
            for (k in stops.indices) assertEquals(stops[k].first, 1f - stops[stops.size - 1 - k].first, 1e-5f)
            // barra baixa (até 60% da maior) fica só no verde do centro
            val maxBar = minOf(WaveSeek.MAX_BAR_DP, h - 2f)
            val lowTop = 0.5f - 0.6f * maxBar / h / 2f
            val amberStart = stops.first { it.second == low }.first
            assertTrue("$h: barra baixa só verde ($lowTop ≥ $amberStart)", lowTop >= amberStart)
            // a maior barra alcança o vermelho das pontas
            val fullTop = 0.5f - maxBar / h / 2f
            assertTrue("$h: pico no vermelho", fullTop <= stops[1].first)
        }
        assertEquals(0.25f, WaveSeek.FUTURE_ALPHA, 0f)
    }
}
