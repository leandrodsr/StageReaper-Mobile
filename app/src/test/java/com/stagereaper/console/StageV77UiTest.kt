package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.7 — redesenho de UI: cabeçalho do Estúdio e encaixe da coluna da direita em paisagem. */
class StageV77UiTest {
    @Test
    fun studioTitleStripShowsSongAndArtist() {
        assertEquals("When The Lights Are Down — Kamelot", StudioHeaderSpec.title("When The Lights Are Down", "Kamelot", ""))
        assertEquals("artista da partitura quando o Setlist não tem", "A Vila — Banda X", StudioHeaderSpec.title("A Vila", "", "Banda X"))
        assertEquals("Spring Yard Zone", StudioHeaderSpec.title("Spring Yard Zone", " ", ""))
        assertEquals(32, StudioHeaderSpec.TITLE_STRIP_DP)
        assertTrue(StudioHeaderSpec.SCORE_TOP_PAD_DP in 6..8)
    }

    @Test
    fun landscapeStudioSidePanelFitsA360DpScreenWithRoomBelow() {
        // S25 deitado: 360 dp de altura lógica − barra de status (24 dp); folga limpa ≥ 8 dp sob "Sincronia"
        val available = 360 - 24
        val used = StudioHeaderSpec.sidePanelDp()
        assertTrue("$used dp de $available", available - used >= 8)
        // V7.7.2 (S25: Tom | Sincronia cortados): coluna ≤ 305 dp com Tempo & Loop em 1 linha e Tom/Sincronia em 2 linhas
        assertTrue("$used dp", used <= 305)
        // nenhum card menor que as próprias linhas de texto, nem com a fonte do sistema em 1,15×
        assertTrue(StudioHeaderSpec.twoLineMinDp(1.15f) <= StudioHeaderSpec.SIDE_ROW2_DP)
        assertTrue(Math.ceil(StudioHeaderSpec.LINE_SP * 1.15 + 2 * StudioHeaderSpec.CATEGORY_PAD_V_DP).toInt() <= StudioHeaderSpec.SIDE_ROW1_DP)
        assertTrue("toque seguro", StudioHeaderSpec.SIDE_ROW1_DP >= 34 && StudioHeaderSpec.SIDE_AB_DP >= 30 && StudioHeaderSpec.SIDE_PLAY_DP >= 48)
    }

    @Test
    fun setlistReferenceTakesOnlyThePlaylistOrAlbum() {
        assertTrue(SetlistReference.accepts("https://open.spotify.com/playlist/37i9dQZF1DX"))
        assertTrue(SetlistReference.accepts(" https://open.spotify.com/album/1abc "))
        assertTrue(!SetlistReference.accepts("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"))
        assertTrue(!SetlistReference.accepts(""))
        assertEquals("Playlist do Setlist • Ouvir referência", SetlistReference.TITLE)
    }

    @Test
    fun setlistTapSelectsAndOnlyOpensSpotifyWhenRehearsalToggleIsOn() {
        assertEquals("https://open.spotify.com/track/x", SetlistReference.referenceUrl(" https://open.spotify.com/track/x ", "https://open.spotify.com/playlist/p"))
        assertEquals("sem link da música: a playlist", "https://open.spotify.com/playlist/p", SetlistReference.referenceUrl("", "https://open.spotify.com/playlist/p"))
        // V7.7.2: a chave virou o seletor Só sel. | Prévia | App
        val sel = SetlistReference.TapMode.SELECT
        val app = SetlistReference.TapMode.APP
        assertTrue(!SetlistReference.shouldOpenExternal(sel, "https://open.spotify.com/track/x"))   // padrão: show
        assertTrue(SetlistReference.shouldOpenExternal(app, "spotify:track:4uLU6hMCjMI75M1A2tKUQC"))
        assertTrue("nunca abre a playlist inteira", !SetlistReference.shouldOpenExternal(app, ""))
        assertTrue(!SetlistReference.shouldOpenExternal(app, "https://open.spotify.com/playlist/p"))
    }

    @Test
    fun mapScanPercentMovesFromTheStartAndNeverHitsHundredEarly() {
        assertTrue(MapScan.percent(0, 0f, 3f) >= 1)                      // nunca 0%
        var last = 0
        for (stage in 0..3) for (t in listOf(0f, 1f, 5f, 30f, 1e6f)) {
            val p = MapScan.percent(stage, t, 5f)
            assertTrue("etapa $stage t=$t: $p ≥ $last", p >= last)
            assertTrue("nunca 100% antes do fim: $p", p <= 98)
            last = p
        }
        assertTrue("a etapa seguinte começa adiante", MapScan.percent(2, 0f, 5f) >= MapScan.percent(1, 1e6f, 5f))
        assertEquals("Passagem 2/3 • batidas (Beat This!)", MapScan.label(2))
        assertTrue(MapScan.stage(1, 300f).expectedSec in 3f..6f)
    }

    @Test
    fun vsDeleteAlwaysConfirmsAndWarnsAboutSetlistLinks() {
        val band = BandProfile(name = "Thriller", songs = listOf(
            SetlistSong(title = "WTLAD", vsTrackId = "t1"), SetlistSong(title = "A Vila", vsTrackId = "t2"), SetlistSong(title = "Bis", vsTrackId = "t1")
        ))
        assertEquals(listOf("WTLAD", "Bis"), VsLibraryActions.linkedSongs(band, "t1"))
        assertEquals(emptyList<String>(), VsLibraryActions.linkedSongs(null, "t1"))
        assertEquals("\"Solo\" sai da biblioteca.", VsLibraryActions.deleteMessage("Solo", emptyList()))
        assertTrue(VsLibraryActions.deleteMessage("x", listOf("A Vila")).contains("vinculado a \"A Vila\""))
        assertTrue(VsLibraryActions.deleteMessage("x", listOf("a", "b", "c", "d")).contains("4 músicas"))
    }
}
