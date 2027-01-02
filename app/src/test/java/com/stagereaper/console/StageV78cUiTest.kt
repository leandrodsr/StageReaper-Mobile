package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8c-ui — polimento de paisagem, câmera e alinhamentos. */
class StageV78cUiTest {
    private val side = StageWindow.of(780, 360)
    private val upright = StageWindow.of(360, 780)

    // ---------------- Vídeo ----------------

    @Test fun landscapePreviewShowsTheWholeFrame() {
        for ((w, h) in listOf(648f to 336f, 690f to 336f, 748f to 360f, 900f to 388f, 560f to 500f)) for (r in listOf(16f / 9f, 4f / 3f)) {
            val im = StageLayout.videoImage(w, h, r)
            assertEquals("$w×$h", r, im.w / im.h, 1e-3f)
            assertTrue(im.w <= w + 0.01f && im.h <= h + 0.01f)
            assertTrue("maior possível", im.w >= w - StageLayout.VIDEO_RAIL_DP - 0.01f || im.h >= h - 0.01f)
            assertTrue("coluna do REC fora da imagem", im.x >= 0f && im.x + im.w <= w - StageLayout.VIDEO_RAIL_DP + 0.01f)
            assertEquals(im.w, im.topW, 0f)
        }
        // S25 deitado: o quadro 16:9 inteiro em 552 dp (antes do PR o visor tinha ~332 dp, ≈ 1:1)
        assertEquals(552f, StageLayout.videoImage(648f, 336f, 16f / 9f).w, 0.01f)
        assertEquals(16f / 9f, StageLayout.videoImage(648f, 336f, Float.NaN).let { it.w / it.h }, 1e-3f)
    }

    @Test fun videoOverlaysNeverCoverEachOther() {
        for (w in listOf(side, StageWindow.of(915, 412), StageWindow.of(1280, 800)))
            assertEquals(emptyList<String>(), StageLayout.problems("video", w))
        assertEquals(listOf("visor", "topo", "zoom", "trilho"), StageLayout.essentials("video", side).map { it.id })
    }

    /** O texto branco das pílulas lê-se até sobre branco puro (contraste mínimo 4,5:1). */
    @Test fun videoPillsAreReadableInTheSun() {
        val back = 1f - StageLayout.VIDEO_PILL_ALPHA           // branco visto através da pílula preta
        val lum = Math.pow((back + 0.055) / 1.055, 2.4)
        assertTrue("${1.05 / (lum + 0.05)}", 1.05 / (lum + 0.05) >= 4.5)
        assertTrue(StageLayout.VIDEO_PILL_ALPHA >= 0.70f)
    }

    @Test fun recordingSizeLivesInsideTheClock() {
        assertEquals("00:02 • ~4 MB", StageLayout.videoClock("00:02", recording = true, estMb = 4))
        assertEquals("00:00", StageLayout.videoClock("00:00", recording = true, estMb = 0))
        assertEquals("00:02", StageLayout.videoClock("00:02", recording = false, estMb = 4))
    }

    @Test fun immersiveOnlySidewaysWithTheHudHidden() {
        assertTrue(StageImmersive.wanted(hudHidden = true, landscape = true))
        assertFalse(StageImmersive.wanted(hudHidden = true, landscape = false))
        assertFalse(StageImmersive.wanted(hudHidden = false, landscape = true))
        StageImmersive.enter(null)
        assertTrue(StageImmersive.on)
        StageImmersive.leave(null)
        assertFalse(StageImmersive.on)
    }

    // ---------------- rail e cabeçalho ----------------

    @Test fun railLabelFitsNextToTheCameraCutout() {
        val longest = STAGE_TAB_LABELS.maxOf { it.length }
        for (cutout in listOf(0, 32, 36)) {
            val room = StageLayout.NAV_RAIL_DP - cutout - 4f
            val sp = StageLayout.railLabelSp(room, longest, 1f)
            assertTrue("$cutout: $sp", sp in 9f..11f)
            assertTrue(longest * 0.58f * sp <= room + 0.01f)
        }
        assertEquals(84, StageLayout.NAV_RAIL_DP)
    }

    @Test fun landscapeHeaderIsOneThinRow() {
        assertTrue(HeaderMenus.SINGLE_ROW_DP in 40..44)
        assertTrue(HeaderMenus.singleRow(648f))
        assertFalse(HeaderMenus.singleRow(360f))
        assertTrue(StageLayout.content(side).h >= 296)
    }

    // ---------------- Palco ----------------

    @Test fun portraitRingYieldsHeightToTheFaders() {
        val rest = PalcoSpace.portraitCockpitDp() - PalcoSpace.PORTRAIT_RING_MAX_DP
        for (marks in listOf(0, 4)) for (h in listOf(430f, 460f, 476f, 520f)) {
            val base = StageSections.ringMaxDp(marks)
            val ring = PalcoSpace.portraitRingDp(h, base)
            val pills = PalcoSpace.PORTRAIT_RING_MAX_DP - base
            if (ring > PalcoSpace.PORTRAIT_RING_MIN_DP) assertTrue("$h/$marks", rest + pills + ring <= h)
            assertTrue(ring <= base)
        }
        assertEquals(PalcoSpace.PORTRAIT_RING_MAX_DP, PalcoSpace.portraitRingDp(600f, PalcoSpace.PORTRAIT_RING_MAX_DP), 0f)
        assertEquals(PalcoSpace.PORTRAIT_RING_MIN_DP, PalcoSpace.portraitRingDp(300f, PalcoSpace.PORTRAIT_RING_MAX_DP), 0f)
    }

    @Test fun twoWholeVsCardsAboveTheMiniPlayer() {
        val pane = StageLayout.content(side).h - StageSubNavSpec.DENSE_BAR_HEIGHT_DP - MiniPlayerSpec.LANDSCAPE_DP - 6f
        assertTrue("$pane dp", VsPaneSpec.wholeCards(pane) >= 2)
    }

    @Test fun scrollThumbOnlyWhenThereIsMoreToSee() {
        assertNull(ScrollHint.thumb(300f, 0, 0))
        assertNull(ScrollHint.thumb(300f, 0, Int.MAX_VALUE))
        val (top, h) = ScrollHint.thumb(300f, 100, 100)!!
        assertEquals(225f, h, 1e-3f)
        assertEquals(300f, top + h, 1e-3f)
    }

    // ---------------- Mixer, Gravar, Afinador, Estúdio ----------------

    @Test fun masterAboveOneHundredWarns() {
        assertEquals(listOf(0, 0, 1, 1, 2, 2), listOf(0.8f, 1f, 1.05f, 1.15f, 1.2f, 1.3f).map { FaderBlocks.boost(it) })
        assertNull(FaderBlocks.boostColor(1f))
        assertTrue(FaderBlocks.blockDp(true) < FaderBlocks.blockDp(false))
    }

    /** S25: 545 dp úteis em pé (os 4 presets inteiros) e 289 deitado (Canal VS e Canal Click sem rolar). */
    @Test fun mixerFitsWithoutCuts() {
        assertTrue("em pé ${MixerFit.portraitDp()}", MixerFit.portraitDp() <= 545)
        assertTrue("deitado ${FaderBlocks.firstScreenDp(true)}", FaderBlocks.firstScreenDp(true) + MixerFit.PANE_PAD_DP <= 289)
        assertTrue("sobra barra no bloco baixo", FaderBlocks.blockDp(true) - (5 + 16 + 3) >= 36)
        assertTrue("↺ Desfazer cabe na linha do preset", 26 <= MixerFit.PRESET_LINE_DP)
    }

    @Test fun savedListShowsTheSongOnlyWhenTheNameDoesNot() {
        assertEquals("♫ YMCA · 03:21", RecBooth.withSong("03:21", "Take bom", " YMCA "))
        assertEquals("03:21", RecBooth.withSong("03:21", "Thriller — ymca (29/12 11h30)", "YMCA"))
        assertEquals("03:21", RecBooth.withSong("03:21", "Take bom", null))
        assertEquals(emptyList<String>(), StageLayout.problems("gravar", upright) + StageLayout.problems("gravar", side))
    }

    /** Mesma ordem em pé e deitado, tudo na primeira tela (com a altura real das linhas) e "Gravações salvas" à vista em pé. */
    @Test fun boothHasOneOrderInBothModes() {
        for (w in listOf(upright, side)) {
            val s = StageLayout.essentials("gravar", w)
            assertEquals(listOf("visor", "fontes", "rec", "formato", "lista"), s.map { it.id })
            assertTrue(s.take(4).zipWithNext().all { (a, b) -> a.rect.bottom < b.rect.y })
        }
        for (c in listOf(true, false)) assertTrue(RecBooth.recDp(c) >= RecButtonSpec.outerDp(RecBooth.recSizeDp(c)))
        assertTrue("deitado: 2 linhas ao lado do REC", 2 * RecBooth.LABEL_LINE_SP <= RecBooth.recDp(compact = true))
    }

    @Test fun recordTabShowsOneMeterAndOneHeaderRow() {
        assertFalse(HeaderMenus.showsMeter(FocusTabs.GRAVAR))
        assertTrue(HeaderMenus.showsMeter(null))
        assertTrue(shouldShowGlobalHeader(FocusTabs.GRAVAR))
        assertEquals(StageLayout.HEADER_DP - 40, StageLayout.content(upright, oneRowHeader = true).h - StageLayout.content(upright).h)
        assertEquals("Ligar entrada", HeaderMenus.inputAction(false))
    }

    @Test fun recHintOnlyWhenTheRecWillTurnTheInputOn() {
        assertEquals("O REC liga a entrada", RecBooth.recHint(recording = false, sourceInput = true, inputOn = false))
        assertEquals("", RecBooth.recHint(recording = true, sourceInput = true, inputOn = true))
        assertEquals("", RecBooth.recHint(recording = false, sourceInput = false, inputOn = false))
        assertEquals("", RecBooth.recHint(recording = false, sourceInput = true, inputOn = true))
    }

    @Test fun sourcesUseTheColorsOfTheApp() {
        assertEquals(3, setOf(StageTrackColors.VS, StageTrackColors.CLICK, StageTrackColors.INPUT).size)
    }

    @Test fun tunerKeepsTheFullModeNameSideways() {
        assertEquals("Cromático / Cordas", TunerSpec.modeLabel(0, 141f))
        assertTrue(TunerSpec.modeTight(130f))
        assertFalse(TunerSpec.modeTight(200f))
        // S25 deitado, medido no print: ~130 dp por lado, e o texto em 12 sp tem 113 dp (0,523 em por letra)
        assertEquals("Cromático / Cordas", TunerSpec.modeLabel(0, 130f))
        assertTrue(TunerSpec.labelWidthDp(TunerSpec.MODES[0], 12, 0) >= 113f)
        assertEquals("Crom./Cordas", TunerSpec.modeLabel(0, 115f))
        for (compact in listOf(true, false)) assertFalse(0 in TunerSpec.arcLabelCents(compact))
        // ♭/♯ nos dois modos, inteiros entre a linha de base (2 dp) e o fim do desenho, longe do eixo (11 dp)
        assertTrue(TunerSpec.ACCIDENTAL_DROP_DP - 0.75f * TunerSpec.ACCIDENTAL_DP >= 1f)
        assertTrue(TunerSpec.ACCIDENTAL_DROP_DP <= TunerSpec.PIVOT_SPACE_DP)
        for (r in listOf(78f, 107f, 122f)) assertTrue(r * TunerSpec.ACCIDENTAL_X - TunerSpec.ACCIDENTAL_DP / 2f > 11f)
    }

    // ---------------- Setlist ----------------

    @Test fun setlistLandscapeShowsTheBandAndTheWholeSearch() {
        assertEquals("THRILLER (40)", SetlistCompact.title("Thriller", 40, narrow = true))
        assertEquals("SETLIST • THRILLER (40)", SetlistCompact.title("Thriller", 40))
        assertTrue(SetlistCompact.searchOnly(landscape = true, searching = true, keyboardPx = 600))
        assertFalse(SetlistCompact.searchOnly(landscape = false, searching = true, keyboardPx = 600))
        assertFalse(SetlistCompact.searchOnly(landscape = true, searching = true, keyboardPx = 0))
        // sem o título, o campo termina acima do teclado deitado do S25 (~200 dp)
        val bottom = StageLayout.STATUS_DP + StageLayout.HEADER_COMPACT_DP + SetlistCompact.LIST_PAD_DP + SetlistCompact.SEARCH_DP
        assertTrue("$bottom", bottom <= side.heightDp - 200)
    }

    /** Deitado o ▶ do player saía pela direita: a página encolhe por igual até caber. */
    @Test fun spotifyPlayerFitsTheNarrowColumn() {
        assertEquals(1f, SpotifyFit.scale(312f), 0f)
        val w = 251f
        assertTrue(w / SpotifyFit.scale(w) >= SpotifyFit.MIN_WIDTH_DP - 0.01f)
        assertEquals(1f, SpotifyFit.scale(0f), 0f)
        assertEquals("parênteses e chaves do script fecham", 0, SpotifyFit.STEADY_TITLE.count { it == '(' } - SpotifyFit.STEADY_TITLE.count { it == ')' })
        assertEquals(0, SpotifyFit.STEADY_TITLE.count { it == '{' } - SpotifyFit.STEADY_TITLE.count { it == '}' })
    }

    @Test fun scoreStartsAwayFromTheRail() {
        assertEquals(12, StudioHeaderSpec.scoreStartPadDp(side = true))
        assertEquals(0, StudioHeaderSpec.scoreStartPadDp(side = false))
    }

    @Test fun studioSideColumnFitsUnderTheFullWidthTitle() {
        assertTrue(StudioHeaderSpec.sidePanelDp() + StudioHeaderSpec.TITLE_STRIP_DP <= side.heightDp - StageLayout.STATUS_DP)
        assertTrue(StudioReading.scrollHint(true).startsWith("Linha"))
        assertTrue(StudioReading.scrollHint(false).startsWith("Página"))
    }
}
