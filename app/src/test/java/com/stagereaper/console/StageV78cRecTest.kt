package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.RandomAccessFile

/** v7.8c-ui, 3ª rodada: Gravar Áudio (visor, medidor do mix, cabine fixa deitada e etiquetas dos takes). */
class StageV78cRecTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun src(input: Boolean = false, vs: Boolean = false, click: Boolean = false) = RecSources(input, vs, click, vsLoaded = true)

    @Test fun meterNamesWhatItReallyMeasures() {
        val vs = src(vs = true)
        assertEquals("NÍVEL DO MIX", RecMeterSpec.title(RecMeterSpec.source(vs, inputLive = false)))
        assertEquals("entrada ligada mas fora do arquivo", RecMeterSpec.Source.MIX, RecMeterSpec.source(vs, inputLive = true))
        assertEquals("VS • ST", RecMeterSpec.badge(RecMeterSpec.Source.MIX, vs, "USB", stereo = true))
        assertEquals("VS + CLICK • MN", RecMeterSpec.badge(RecMeterSpec.Source.MIX, src(vs = true, click = true), "USB", stereo = false))
        assertEquals("NÍVEL DE ENTRADA", RecMeterSpec.title(RecMeterSpec.source(src(input = true, vs = true), inputLive = true)))
        assertEquals(RecMeterSpec.Source.MIX, RecMeterSpec.source(src(input = true, vs = true), inputLive = false))
        assertEquals(RecMeterSpec.Source.INPUT, RecMeterSpec.source(src(input = true), inputLive = false))
        assertEquals("USB 192k • ST", RecMeterSpec.badge(RecMeterSpec.Source.INPUT, src(input = true), "USB 192k", stereo = true))
    }

    @Test fun meterRisesAtOnceHoldsThePeakAndRestsInSilence() {
        val m = RecMeter()
        assertFalse("parado não redesenha", m.step(RecMeterSpec.SILENCE_DB))
        assertEquals(0, m.tick.intValue)
        assertTrue(m.step(-6f))
        assertEquals(0.9f, m.level, 1e-3f)
        repeat(5) { m.step(RecMeterSpec.SILENCE_DB) }
        assertTrue("pico fica acima do nível", m.peak > m.level)
        var n = 0
        while (m.step(RecMeterSpec.SILENCE_DB)) n++
        assertTrue("descansa depois que a onda sai da tela: $n", n in 60..220)
        assertEquals("-∞ dB", RecMeterSpec.label(-96f))
        assertEquals("-12,3 dB", RecMeterSpec.label(-12.3f))
        assertEquals(0f, RecMeterSpec.norm(Float.NaN), 0f)
    }

    @Test fun waveKeepsTheNewestAtTheRight() {
        val w = RecWave(4)
        for (v in listOf(0.1f, 0.2f, 0.3f, 0.4f, 0.5f)) w.push(v)
        assertEquals(listOf(0.2f, 0.3f, 0.4f, 0.5f), (0 until 4).map { w[it] })
    }

    @Test fun vsLevelComesFromTheFileAtThePlayedPoint() {
        val f = tmp.newFile("vs.pcm")
        f.writeBytes(ByteArray(48_000 * 4) + ByteArray(48_000 * 4) { if (it % 2 == 1) 0x40 else 0 }) // 1 s mudo + 1 s em −6 dB
        RandomAccessFile(f, "r").use { raf ->
            val buf = VsFileLevel.buffer()
            assertEquals(0f, VsFileLevel.read(raf, 0.5f, buf), 0f)
            assertEquals(-6.02f, RecMeterSpec.toDb(VsFileLevel.read(raf, 1.2f, buf)), 0.05f)
            assertEquals("depois do fim", 0f, VsFileLevel.read(raf, 9f, buf), 0f)
        }
        assertEquals(1f, VsFileLevel.peak(byteArrayOf(0, 0x80.toByte()), 2), 0f)
    }

    @Test fun landscapeBoothNeverScrollsOnTheS25() {
        assertTrue(RecBooth.cabinFixed(compact = true, twoPane = true, heightDp = 289f))
        assertFalse("sem caber, volta a rolar", RecBooth.cabinFixed(compact = true, twoPane = true, heightDp = 260f))
        assertFalse(RecBooth.cabinFixed(compact = false, twoPane = true, heightDp = 700f))
    }

    /** 585 dp úteis em pé no S25: margem, cabine, respiro, título e o 1º card de 54 dp. */
    @Test fun firstSavedCardIsWholeInPortrait() {
        assertTrue("${RecBooth.cabinDp(false)}", 12 + RecBooth.cabinDp(compact = false) + 12 + 18 + 12 + 54 <= 585)
    }

    @Test fun fxLineSaysTheValues() {
        assertEquals("FX: Rev 15% • Sala 13%", RecBooth.fxLabel(true, 0.15f, 0.13f))
        assertEquals("FX só no Mixado", RecBooth.fxLabel(false, 0.15f, 0.13f))
        assertEquals(0f, RecBooth.sliderAt(0f, 200f), 0f)
        assertEquals(1f, RecBooth.sliderAt(200f, 200f), 0f)
        assertEquals(0.5f, RecBooth.sliderAt(100f, 200f), 1e-3f)
        assertEquals(0f, RecBooth.sliderAt(10f, 0f), 0f)
    }

    @Test fun statusIsShortAndWarningsFitOneLine() {
        assertEquals("Pronto · When the lights are down", RecBooth.header(false, null, "When the lights are down"))
        assertEquals("64 GB\nlivres", RecBooth.freeShort(64_400_000_000L))
        assertEquals("850 MB\nlivres", RecBooth.freeShort(850_000_000L))
        assertNull(RecBooth.sourceWarningShort(input = false, vs = true, click = false, vsLoaded = true))
        assertTrue(RecBooth.sourceWarningShort(input = false, vs = true, click = false, vsLoaded = false)!!.length <= 32)
    }

    @Test fun takesAreTaggedByTheirSources() {
        assertEquals("VS · ST", RecTakes.tag(src(vs = true), stereo = true, mixed = true)) // sem a entrada, o Mixado não age
        assertEquals("Entrada+VS+Click · MN · Mix", RecTakes.tag(src(true, true, true), stereo = false, mixed = true))
        assertEquals(mapOf("a.wav" to "VS · ST"), RecTakes.settle(mapOf("a.wav" to "VS · ST", "apagado.wav" to "x"), listOf("a.wav")))
        RecTakes.begin("Entrada · ST", listOf("a.wav"))
        assertEquals("ainda gravando", emptyMap<String, String>(), RecTakes.settle(emptyMap(), listOf("a.wav")))
        val done = RecTakes.settle(emptyMap(), listOf("a.wav", "b.wav", "b_parte2.wav"))
        assertEquals(mapOf("b.wav" to "Entrada · ST", "b_parte2.wav" to "Entrada · ST"), done)
        assertEquals("só uma vez", done, RecTakes.settle(done, listOf("a.wav", "b.wav", "b_parte2.wav", "c.wav")))
    }

    @Test fun oldTakesOnlySayTheChannels() {
        val f = tmp.newFile("old.wav")
        f.writeBytes(ByteArray(44).also { it[22] = 2 })
        assertEquals("ST", RecTakes.fromHeader(f))
        f.writeBytes(ByteArray(10))
        assertNull(RecTakes.fromHeader(f))
    }
}
