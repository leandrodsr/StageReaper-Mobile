package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.7.3 — |◄ (contrato único), mini player, Setlist compacto, barra de instrumento do Estúdio. */
class StageV773UiTest {
    @Test
    fun restartFromStartKeepsPlayingWhenPlayingAndOnlyMovesTheNeedleWhenStopped() {
        // tocando VS + Click: seek a 0 (o motor realinha o Click) e segue tocando — nada de reiniciar o Click à parte
        assertEquals(TransportRestart.Plan(seekVs = true, restartClick = false), TransportRestart.plan(true, vsPlaying = true, clickPlaying = true))
        // VS pausado: só posiciona (nenhum áudio dispara)
        assertEquals(TransportRestart.Plan(seekVs = true, restartClick = false), TransportRestart.plan(true, vsPlaying = false, clickPlaying = false))
        // só o Click tocando: volta ao tempo 1 e segue
        assertEquals(TransportRestart.Plan(seekVs = false, restartClick = true), TransportRestart.plan(false, vsPlaying = false, clickPlaying = true))
        // VS pausado + Click tocando: agulha a 0 e Click do tempo 1
        assertEquals(TransportRestart.Plan(seekVs = true, restartClick = true), TransportRestart.plan(true, vsPlaying = false, clickPlaying = true))
        // nada carregado: não faz nada (sem crash)
        assertEquals(TransportRestart.Plan(seekVs = false, restartClick = false), TransportRestart.plan(false, vsPlaying = false, clickPlaying = false))

        val calls = mutableListOf<String>()
        TransportRestart.restartFromStart(true, vsPlaying = true, clickPlaying = true, seekVs = { calls += "seek:$it" }, restartClick = { calls += "click" })
        assertEquals(listOf("seek:0.0"), calls)
        calls.clear()
        // um seek que lança (player não pronto) não derruba quem chamou
        TransportRestart.restartFromStart(true, vsPlaying = false, clickPlaying = true, seekVs = { error("não pronto") }, restartClick = { calls += "click" })
        assertEquals(listOf("click"), calls)
        assertFalse("MediaPlayer nulo ou não preparado: nada", TransportRestart.restartMedia(null, prepared = true))
        assertTrue(TransportRestart.TOUCH_DP in 40..44)
        // correção extra: durante a contagem o |◄ não mexe em nada (o seek do motor cancelaria a contagem) e fica apagado
        assertEquals(TransportRestart.Plan(seekVs = false, restartClick = false),
            TransportRestart.plan(true, vsPlaying = true, clickPlaying = true, countingIn = true))
        assertFalse(TransportRestart.enabled(hasVs = true, clickPlaying = true, countingIn = true))
        assertTrue(TransportRestart.enabled(hasVs = false, clickPlaying = true, countingIn = false))
        assertFalse(TransportRestart.enabled(hasVs = false, clickPlaying = false, countingIn = false))
    }

    @Test
    fun cockpitRestartFitsTheTitleRowWithoutGrowingTheCockpit() {
        assertTrue(PalcoSpace.RESTART_COCKPIT_DP <= PalcoSpace.HEADER_ROW_DP)
        assertTrue("${PalcoSpace.portraitCockpitDp()}", PalcoSpace.portraitCockpitDp() <= 476f)
        assertEquals("TAP | PARAR | PAUSAR mantêm o tamanho", 52f, PalcoSpace.TRIO_PORTRAIT_DP)
    }

    @Test
    fun miniPlayerHasTitleThenBpmAndAThinTappableBar() {
        for (wide in listOf(false, true)) {
            assertTrue("$wide: ${MiniPlayerSpec.contentDp(wide)} ≤ ${MiniPlayerSpec.heightDp(wide)}",
                MiniPlayerSpec.contentDp(wide) <= MiniPlayerSpec.heightDp(wide))
        }
        assertTrue(MiniPlayerSpec.BAR_DP in 3..4)
        assertTrue(MiniPlayerSpec.SMALL_DP >= 40 && MiniPlayerSpec.PLAY_DP >= 44)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF152831), MiniPlayerSpec.BG_TOP)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0D1519), MiniPlayerSpec.BG_BOTTOM)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF263740), MiniPlayerSpec.TRACK)
        assertEquals(0f, MiniPlayerSpec.fraction(Float.NaN, 100f), 0f)
        assertEquals(0f, MiniPlayerSpec.fraction(10f, 0f), 0f)
        assertEquals(1f, MiniPlayerSpec.fraction(120f, 100f), 0f)
        assertNull("em pé o título tem prioridade", MiniPlayerSpec.timesLabel(false, 83f, 250f))
        assertEquals("01:23 / 04:10", MiniPlayerSpec.timesLabel(true, 83f, 250f))
    }

    @Test
    fun setlistIsCompactAndTheSpotifyBlockLostTheHideButton() {
        assertEquals("SETLIST • BANDA X (39)", SetlistCompact.title("Banda X", 39))
        assertEquals("Buscar nas 39 músicas...", SetlistCompact.searchHint(39))
        assertEquals("Queen • 170 BPM", SetlistCompact.subtitle("Queen", "170 BPM"))
        assertEquals("170 BPM", SetlistCompact.subtitle(" ", "170 BPM"))
        assertTrue(SetlistCompact.HEADER_DP == 34 && SetlistCompact.ACTION_DP == 34 && SetlistCompact.SEARCH_DP == 42)
        assertTrue(SetlistCompact.CARD_MIN_DP in 64..70 && SetlistCompact.CARD_MAX_DP in 64..70)
        // S25 em pé: ~666 dp úteis (780 − cabeçalho − barra) → 4 a 6 músicas inteiras (antes cabia 1)
        val cards = SetlistCompact.visibleCards(666)
        assertTrue("$cards cards", cards in 4..7)
        assertTrue(SetlistCompact.visibleCards(520) >= 4)
        // bloco único do Spotify: recolhido em ~42 dp, aberto com só Link e Abrir no Spotify
        assertEquals(listOf("Link", "Abrir no Spotify"), SetlistReference.ACTIONS)
        assertFalse(SetlistReference.ACTIONS.contains("Ocultar"))
        assertEquals("Ref.", SetlistReference.SHORT_TITLE)
        assertEquals(32, SetlistReference.PILL_DP)
    }

    // correção extra: a prévia do Spotify recarregava a cada recomposição e concedia todas as permissões pedidas
    @Test
    fun spotifyPreviewReloadsOnlyOnNewEmbedAndOnlyGrantsProtectedMedia() {
        val e = "https://open.spotify.com/embed/track/abc?utm_source=generator&theme=0"
        assertFalse(SetlistReference.needsReload(e, e))
        assertTrue(SetlistReference.needsReload(null, e))
        assertTrue(SetlistReference.needsReload("https://open.spotify.com/embed/track/xyz", e))
        val asked = arrayOf(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE, android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID,
            android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE)
        assertEquals(listOf(android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID), SetlistReference.allowedResources(asked).toList())
        assertEquals(0, SetlistReference.allowedResources(null).size)
    }

    @Test
    fun studioInstrumentBarKeepsTheFullNameAndTheChevronWheneverThereIsAChoice() {
        // ▼: mais de uma faixa ou stems — em pé e deitado (deitado sumia porque quem chamava não pedia o ▼)
        assertTrue(StudioCentralRules.pillChevron(trackCount = 3, stemCount = null))
        assertTrue(StudioCentralRules.pillChevron(trackCount = 1, stemCount = 6))
        assertFalse(StudioCentralRules.pillChevron(trackCount = 1, stemCount = null))
        assertEquals("6 stems", StudioCentralRules.pillStems(6, false))
        assertEquals("sem stems", StudioCentralRules.pillStems(null, false))
        assertEquals(42, StudioCentralRules.PILL_PORTRAIT_DP)
        assertEquals(30, StudioCentralRules.AB_ROW_DP)
        // deitado: pílula 44–46 dp, A/B fino de 30 dp e a coluna inteira ≤ 280 dp com Tempo & Loop / Tom / Sincronia inteiros
        assertTrue(StudioHeaderSpec.SIDE_PILL_DP in 44..46)
        assertEquals(30, StudioHeaderSpec.SIDE_AB_DP)
        assertTrue("${StudioHeaderSpec.sidePanelDp()} dp", StudioHeaderSpec.sidePanelDp() <= 280)
        assertTrue(StudioHeaderSpec.SIDE_ROW2_DP >= StudioHeaderSpec.twoLineMinDp(1.15f))
    }

    @Test
    fun alphaTabPerfMarksAndScoreCacheReleaseUnderMemoryPressure() {
        assertEquals("renderFinished +812 ms", AlphaTabPerf.line(AlphaTabPerf.RENDERED, 812))
        assertEquals("soundFontLoaded +95 ms (SONiVOX GM ok=true)", AlphaTabPerf.line(AlphaTabPerf.SOUNDFONT, 95, "SONiVOX GM ok=true"))
        assertEquals(listOf("createWebView", "alphaTabReady", "soundFontLoaded", "renderFinished"),
            listOf(AlphaTabPerf.CREATE_VIEW, AlphaTabPerf.READY, AlphaTabPerf.SOUNDFONT, AlphaTabPerf.RENDERED))
        assertEquals("Carregando partitura...", AlphaTabPerf.LOADING_TEXT)
        val s = alphaTab.model.Score()
        ScoreCache.clear()
        ScoreCache.put("a|10|1", s)
        assertTrue(ScoreCache.get("a|10|1") === s)
        assertNull("arquivo salvo de novo (outra data) = outra chave", ScoreCache.get("a|10|2"))
        assertNull(ScoreCache.get(null))
        assertTrue(ScoreCache.shouldRelease(android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertTrue(ScoreCache.shouldRelease(android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
        assertFalse("níveis RUNNING_* (obsoletos, 5–15) não liberam com o app na tela", ScoreCache.shouldRelease(10))
        ScoreCache.clear()
        assertNull(ScoreCache.get("a|10|1"))
    }
}
