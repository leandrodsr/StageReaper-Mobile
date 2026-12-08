package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** v7.2.1 — mixer de stems: validade do cache contra o VS e a mistura salva por música. */
class StudioStemsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun song(frames: Int, names: List<String>): Pair<File, File> {
        val vs = tmp.newFile("musica.pcm").apply { writeBytes(ByteArray(frames * 4)) }
        val dir = tmp.newFolder("stems")
        names.forEach { File(dir, "$it.s16").writeBytes(ByteArray(frames * 4)) }
        StudioStems.writeManifest(dir, vs, names, frames, "FAST", 0)
        return vs to dir
    }

    @Test
    fun readyOnlyForTheSameVsAndFullLengthStems() {
        val names = listOf("drums", "bass", "other", "vocals")
        val (vs, dir) = song(4800, names)
        val r = StudioStems.readyIn(dir, vs.absolutePath)
        assertNotNull(r)
        assertEquals(names, r!!.names)
        assertEquals(4800, r.frames)
        assertEquals(names.map { "$it.s16" }, r.files.map { it.name })

        assertNull(StudioStems.readyIn(dir, null))                         // sem VS
        File(dir, "bass.s16").writeBytes(ByteArray(4799 * 4))              // stem cortado (queda no meio)
        assertNull(StudioStems.readyIn(dir, vs.absolutePath))
        File(dir, "bass.s16").writeBytes(ByteArray(4800 * 4))
        assertNotNull(StudioStems.readyIn(dir, vs.absolutePath))
        vs.writeBytes(ByteArray(4900 * 4))                                 // VS trocado/reimportado
        assertNull(StudioStems.readyIn(dir, vs.absolutePath))
    }

    @Test
    fun manifestWithoutOtherIsRejected() {
        val (vs, dir) = song(100, listOf("drums", "bass"))
        assertNull(StudioStems.readyIn(dir, vs.absolutePath))
    }

    @Test
    fun mixRoundTripAndClamp() {
        val m = StudioStems.Mix.unity(4)
        assertTrue(m.isUnity)
        m.gains[1] = 1.5f; m.mute[2] = true; m.solo[3] = true
        val back = StudioStems.Mix.fromJson(m.toJson(), 4)
        assertEquals(1.5f, back.gains[1], 1e-6f)
        assertTrue(back.mute[2] && back.solo[3])
        assertFalse(back.isUnity)
        // JSON velho/estranho: o que faltar ou estiver fora da faixa volta a 100%
        val odd = StudioStems.Mix.fromJson("""{"g":[9.0,-1.0],"m":[true]}""", 6)
        assertEquals(1.5f, odd.gains[0], 1e-6f)
        assertEquals(0f, odd.gains[1], 1e-6f)
        assertEquals(1f, odd.gains[5], 1e-6f)
        assertTrue(odd.mute[0] && !odd.mute[1])
        assertTrue(StudioStems.Mix.fromJson("lixo", 3).isUnity)
        assertTrue(StudioStems.Mix.fromJson(null, 3).isUnity)
    }

    @Test
    fun sliderSnapsToHundred() {
        assertEquals(1f, StudioStems.snapGain(0.98f), 0f)
        assertEquals(1f, StudioStems.snapGain(1.03f), 0f)
        assertEquals(0.5f, StudioStems.snapGain(0.501f), 1e-6f)
        assertEquals(1.5f, StudioStems.snapGain(2f), 1e-6f)
        assertEquals(0f, StudioStems.snapGain(-1f), 1e-6f)
    }
}
