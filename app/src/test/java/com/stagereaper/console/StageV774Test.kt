package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.stagereaper.console.StageMediaSessionHelper.Cmd as C
import com.stagereaper.console.StageMediaSessionHelper.Effect as E

/** V7.7.4 — Spotify aberto no Setlist, Afinador sem cortes, MediaSession e telemetria do metrônomo. */
class StageV774Test {
    @Test
    fun setlistSpotifyCardOpensByDefaultScrollsWithTheListAndHasNoHideButton() {
        assertTrue(SetlistReference.OPEN_BY_DEFAULT)
        assertTrue(SetlistReference.expanded.value)
        assertTrue(SetlistReference.SCROLLS_WITH_LIST)
        assertFalse(SetlistReference.ACTIONS.contains("Ocultar"))
        assertEquals(listOf("Link", "Abrir no Spotify"), SetlistReference.ACTIONS)
    }

    @Test
    fun tunerGridIsSymmetricWithoutHolesInBothModes() {
        val g = TunerSpec.rows(0)
        assertEquals(listOf("Cromático", "Drop D"), g[0].map { it.label })
        assertEquals(listOf("6ª E2", "5ª A2", "4ª D3"), g[1].map { it.label })
        assertEquals(listOf("3ª G3", "2ª B3", "1ª E4"), g[2].map { it.label })
        assertEquals(StageStudioExtensions.GUITAR_TARGETS.toSet(), g.flatten().toSet())
        assertEquals(StageStudioExtensions.GUITAR_TARGETS.size, g.flatten().size)
        val d = TunerSpec.rows(1)
        assertTrue("bateria: fileiras de 3 iguais", d.all { it.size == 3 })
        assertEquals(StageStudioExtensions.DRUM_TARGETS, d.flatten())
        assertEquals(listOf("Cromático / Cordas", "Bateria (Hz)"), TunerSpec.MODES)
    }

    @Test
    fun tunerFitsTheS25WithTheReferenceToneVisibleInPortraitAndLandscape() {
        val portrait = TunerSpec.portraitDp(360f)
        assertTrue("retrato: $portrait ≤ ${TunerSpec.S25_PORTRAIT_AVAILABLE_DP}", portrait <= TunerSpec.S25_PORTRAIT_AVAILABLE_DP)
        val landscape = TunerSpec.landscapeDp()
        assertTrue("paisagem: $landscape ≤ ${TunerSpec.S25_LANDSCAPE_AVAILABLE_DP}", landscape <= TunerSpec.S25_LANDSCAPE_AVAILABLE_DP)
        // toggle 34–38 dp sempre visível, gaps de 6 dp, botões de toque ≥ 34 dp
        for (w in listOf(false, true)) {
            assertTrue(TunerSpec.toggleDp(w) in 34..38)
            assertTrue(TunerSpec.rowDp(w) >= 34 && TunerSpec.toneDp(w) >= 38)
        }
        assertEquals(6, TunerSpec.GAP_DP)
        assertTrue("respiro no topo do cartão", TunerSpec.CARD_PAD_DP + TunerSpec.TOP_EXTRA_DP >= 14)
        assertEquals("--- cents", TunerSpec.centsText(null))
        assertEquals("+3.2 cents", TunerSpec.centsText(3.2f))
        assertEquals("--- Hz", TunerSpec.hzText(false, 0f))
        assertEquals("Ouvir Tom Alvo (440.0 Hz)", TunerSpec.toneLabel(440f))
    }

    private val ready = StageTransportSnapshot(
        title = "When the lights are down", subtitle = "Pronto (Pausado) • Banda", songTitle = "When the lights are down",
        bandName = "Banda", bpm = 170f, hasVs = true, durationMs = 245_000L, nextSongId = "s2"
    )

    @Test
    fun mediaSessionMetadataIsCleanAndSeparated() {
        val H = StageMediaSessionHelper
        assertEquals("When the lights are down", H.title(ready))
        assertFalse(H.title(ready).contains("Pronto"))
        assertEquals("170 BPM • Pronto", H.artist(ready))
        assertEquals("170 BPM • Tocando", H.artist(ready.copy(isPlaying = true, vsPlaying = true)))
        assertEquals("170 BPM • Click", H.artist(ready.copy(hasVs = false, isPlaying = true, clickPlaying = true)))
        assertEquals(245_000L, H.durationMs(ready))
        assertEquals("sem VS não há barra", 0L, H.durationMs(ready.copy(hasVs = false)))
        // sem título da música: o antigo título perde o status colado
        assertEquals("Metrônomo 120 BPM (4/4)", H.title(StageTransportSnapshot(title = "Metrônomo 120 BPM (4/4)")))
        val a = H.actions(ready)
        for (flag in listOf(android.support.v4.media.session.PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS,
            android.support.v4.media.session.PlaybackStateCompat.ACTION_SKIP_TO_NEXT,
            android.support.v4.media.session.PlaybackStateCompat.ACTION_PLAY_PAUSE,
            android.support.v4.media.session.PlaybackStateCompat.ACTION_SEEK_TO)) assertTrue(a and flag != 0L)
        assertTrue("última música: sem ►|", H.actions(ready.copy(nextSongId = null)) and
            android.support.v4.media.session.PlaybackStateCompat.ACTION_SKIP_TO_NEXT == 0L)
    }

    @Test
    fun mediaButtonsMapToTheStageRules() {
        val H = StageMediaSessionHelper
        assertEquals(E.RESTART, H.resolve(C.PREV, ready))
        assertEquals("pré-roll: |◄ não mexe", E.NOOP, H.resolve(C.PREV, ready, countingIn = true))
        assertEquals("nada carregado", E.NOOP, H.resolve(C.PREV, StageTransportSnapshot()))
        assertEquals(E.SELECT_NEXT_PAUSED, H.resolve(C.NEXT, ready))
        assertEquals(E.NOOP, H.resolve(C.NEXT, ready.copy(nextSongId = null)))
        assertEquals(E.TOGGLE_CLICK, H.resolve(C.TOGGLE_CLICK, ready))
        assertEquals(E.STOP_AND_ZERO, H.resolve(C.STOP, ready))
        assertEquals("parar vale até na contagem", E.STOP_AND_ZERO, H.resolve(C.STOP, ready, countingIn = true))
        assertEquals(E.SEEK, H.resolve(C.SEEK, ready))
        assertEquals(E.NOOP, H.resolve(C.SEEK, ready, countingIn = true))
        val rec = ready.copy(isRecording = true)
        for (c in C.entries) assertEquals("gravando: $c não mexe no transporte", E.NOOP, H.resolve(c, rec))
        assertEquals("s2", H.nextSongId(listOf("s1", "s2", "s3"), "s1"))
        assertEquals(null, H.nextSongId(listOf("s1", "s2"), "s2"))
        assertEquals("s1", H.nextSongId(listOf("s1", "s2"), null))
        assertEquals(null, H.nextSongId(emptyList(), null))
    }

    @Test
    fun mediaSessionOnlyRepublishesOnRealChanges() {
        val H = StageMediaSessionHelper
        assertEquals(H.metadataKey(ready), H.metadataKey(ready.copy()))
        assertEquals(H.stateKey(ready), H.stateKey(ready.copy()))
        assertTrue(H.metadataKey(ready) != H.metadataKey(ready.copy(bpm = 171f)))
        assertTrue(H.stateKey(ready) != H.stateKey(ready.copy(isPlaying = true, vsPlaying = true)))
        assertTrue(H.stateKey(ready) != H.stateKey(ready.copy(clickPlaying = true)))
        assertTrue(H.stateKey(ready) != H.stateKey(ready.copy(positionMs = 15_000L)))
        // o status curto entra no artista, não no título: tocar/pausar não troca o título
        assertEquals(H.title(ready), H.title(ready.copy(isPlaying = true, vsPlaying = true)))
    }

    @Test
    fun metronomeTelemetryLineDecodesTheStreamAndFlagsSlowCallbacks() {
        val stats = intArrayOf(3, 96, 192, 1920, 1, 12, 48000, 2, 7, 1)
        val l = MetronomePerf.line(stats, floatArrayOf(812f, 1900f, 500f), "Bluetooth A2DP 'WZ-BT5.0'", 1)
        assertTrue(l, l.startsWith("xruns=3 (+2) burst=96 buffer=192/1920 sharing=Shared perf=LowLatency sr=48000 api=AAudio"))
        assertTrue(l, l.contains("rota=Bluetooth A2DP 'WZ-BT5.0'"))
        assertTrue(l, l.contains("máx 1900µs (burst 2000µs)") && l.contains("⚠"))
        assertFalse(MetronomePerf.line(stats, floatArrayOf(300f, 900f, 500f), "x", -1).contains("⚠"))
        assertEquals(2000f, MetronomePerf.burstBudgetUs(96, 48000), 0.01f)
        assertEquals("Alto-falante", MetronomePerf.routeLabel(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, null))
        assertEquals("USB 'UMC22'", MetronomePerf.routeLabel(android.media.AudioDeviceInfo.TYPE_USB_DEVICE, "UMC22"))
        assertEquals(2000L, MetronomePerf.INTERVAL_MS)
    }
}
