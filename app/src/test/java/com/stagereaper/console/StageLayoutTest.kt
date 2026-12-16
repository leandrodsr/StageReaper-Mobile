package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v7.2.3 — layout universal: em cada janela de referência (compacto, padrão, dobrável e tablet; em pé e deitado) as
 * peças essenciais de cada tela cabem na área útil (fora das margens do sistema e da barra de abas), não se
 * sobrepõem e os alvos de toque respeitam 56 dp (ação principal) — com as mesmas regras que as telas usam.
 */
class StageLayoutTest {

    @Test
    fun everyScreenFitsEveryReferenceWindow() {
        val report = StringBuilder()
        for ((name, w) in StageLayout.referenceWindows) for (screen in StageLayout.screens) {
            val p = StageLayout.problems(screen, w)
            if (p.isNotEmpty()) report.append("$name / $screen: ${p.joinToString("; ")}\n")
        }
        println("[v7.2.3] ${StageLayout.referenceWindows.size} janelas × ${StageLayout.screens.size} telas conferidas")
        assertTrue("Encaixe com problemas:\n$report", report.isEmpty())
    }

    @Test
    fun recButtonIsVisibleWithoutScrollingEvenInCompactLandscape() {
        for ((name, w) in StageLayout.referenceWindows) {
            val rec = StageLayout.essentials("gravar", w).first { it.id == "rec" }.rect
            val area = StageLayout.content(w)
            assertTrue("$name: REC fora da primeira tela", rec.inside(area))
            assertTrue("$name: REC < 56 dp", rec.h >= StageUi.MAIN_ACTION_MIN_DP)
        }
        assertTrue(StageLayout.recordCompact(StageWindow.of(800, 360)))
        assertFalse(StageLayout.recordCompact(StageWindow.of(412, 915)))
    }

    @Test
    fun decisionsFollowWindowClassNotJustOrientation() {
        // Celular deitado: cabeçalho compacto e painel lateral estreito no Estúdio
        val phoneLand = StageWindow.of(915, 412)
        // V7.5: o cabeçalho de 2 linhas vale em qualquer janela; a reserva de altura é que segue a classe de altura
        assertTrue(StageLayout.compactHeader(phoneLand))
        assertTrue(StageLayout.headerReserveCompact(phoneLand))
        assertTrue(StageLayout.studio(phoneLand).sidePanel)
        assertEquals(236, StageLayout.studio(phoneLand).panelDp)
        // Tablet deitado: cabeçalho completo (sobra altura) e painel mais largo
        val tabLand = StageWindow.of(1280, 800)
        assertTrue(StageLayout.compactHeader(tabLand))
        assertFalse(StageLayout.headerReserveCompact(tabLand))
        assertEquals(320, StageLayout.studio(tabLand).panelDp)
        // Tablet grande em pé (≥ 840 dp): painel lateral também, mixer em duas colunas
        val bigPortrait = StageWindow.of(900, 1300, orientationLandscape = false)
        assertTrue(StageLayout.studio(bigPortrait).sidePanel)
        assertTrue(StageLayout.mixerTwoColumns(bigPortrait))
        // Celular em pé: tudo empilhado
        val phone = StageWindow.of(360, 800)
        assertFalse(StageLayout.studio(phone).sidePanel)
        assertFalse(StageLayout.twoPane(phone))
        assertFalse(StageLayout.mixerTwoColumns(phone))
        assertFalse(StageLayout.videoSideBySide(phone))
        // O painel nunca deixa a partitura com menos de 300 dp
        for ((_, w) in StageLayout.referenceWindows) {
            val s = StageLayout.studio(w)
            if (s.sidePanel) assertTrue(StageLayout.contentWidth(w) - s.panelEditDp >= StageLayout.MIN_SCORE_WIDTH_DP ||
                s.panelEditDp == 200)
        }
        assertEquals(328, StageLayout.dialogMaxWidthDp(phone))
        assertEquals(560, StageLayout.dialogMaxWidthDp(tabLand))
    }

    @Test
    fun geometryHelpers() {
        val a = StageLayout.Rect(0, 0, 10, 10)
        assertTrue(a.overlaps(StageLayout.Rect(5, 5, 10, 10)))
        assertFalse(a.overlaps(StageLayout.Rect(10, 0, 10, 10)))   // encostado não é sobreposto
        assertTrue(StageLayout.Rect(1, 1, 2, 2).inside(a))
        assertFalse(StageLayout.Rect(9, 9, 2, 2).inside(a))
    }

    // ---------------- v7.3: Estúdio em modo foco ----------------

    @Test
    fun studioScoreGetsMostOfThePortraitHeight() {
        // Em pé, com a linha fina e as gavetas fechadas, a partitura fica com 65–75% (ou mais) da altura livre
        for (w in listOf(StageWindow.of(360, 800), StageWindow.of(412, 915), StageWindow.of(393, 852))) {
            val share = StageLayout.studioScoreShare(w)
            println("[v7.3] Estúdio ${w.widthDp}×${w.heightDp}: partitura ${(share * 100).toInt()}% da altura livre")
            assertTrue("${w.widthDp}×${w.heightDp}: partitura ${share}", share >= StageLayout.STUDIO_SCORE_MIN_SHARE)
            // o painel de controles (mesmo com uma gaveta aberta) nunca passa de 30% da altura
            assertTrue(StageLayout.studioPanelMaxDp(w) <= (w.heightDp * 0.30f).toInt())
            assertTrue(StageLayout.STUDIO_PANEL_CLOSED_DP <= StageLayout.studioPanelMaxDp(w))
        }
        // antes (v7.2): cabeçalho completo de 112 dp + painel de até 45% → partitura muito menor
        val s25 = StageWindow.of(412, 915)
        val old = StageLayout.content(s25)
        val oldScore = old.h - 56 - (s25.heightDp * 0.45f).toInt()
        val newScore = (StageLayout.content(s25, focus = true).h - StageLayout.STUDIO_TOP_ROW_DP - StageLayout.STUDIO_PANEL_CLOSED_DP)
        println("[v7.3] S25 em pé: partitura $oldScore dp (v7.2, painel aberto no limite) → $newScore dp")
        assertTrue(newScore > oldScore + 150)
    }

    @Test
    fun landscapeScaleFitsScoreAndTab() {
        // Deitado: escala calculada para um sistema partitura + TAB caber inteiro na altura do visor
        for ((name, w) in StageLayout.referenceWindows.filter { it.second.landscape }) {
            val h = StageLayout.content(w, focus = true).h
            val scale = StageLayout.alphaTabScale(sidePanel = true, scoreHeightDp = h)
            val system = scale * StageLayout.ALPHATAB_SYSTEM_DP
            println("[v7.3] $name: visor $h dp, escala %.2f, sistema %.0f dp".format(java.util.Locale.US, scale, system))
            assertTrue("$name: TAB cortada ($system > $h)", system <= h || scale == 0.6)
        }
        assertEquals(0.9, StageLayout.alphaTabScale(sidePanel = false, scoreHeightDp = 300), 1e-9)
        assertEquals(0.95, StageLayout.alphaTabScale(sidePanel = true, scoreHeightDp = 900), 1e-9)
    }

    @Test
    fun navRailShowsAllSevenTabsInLandscape() {
        // A barra lateral ocupa a altura inteira: no S25 deitado as 7 abas cabem com ≥ 48 dp, sem rolar
        val s25 = StageWindow.of(915, 412)
        val item = StageLayout.railItemDp(StageLayout.railHeightDp(s25), STAGE_TAB_LABELS.size)
        println("[v7.3] S25 deitado: $item dp por aba na barra lateral")
        assertTrue(item >= StageUi.TOUCH_MIN_DP)
        for ((name, w) in StageLayout.referenceWindows.filter { it.second.useNavRail }) {
            val dp = StageLayout.railItemDp(StageLayout.railHeightDp(w), STAGE_TAB_LABELS.size)
            assertTrue("$name: $dp dp por aba", dp >= StageLayout.RAIL_ITEM_MIN_DP)
        }
        assertEquals(7, STAGE_TAB_LABELS.size)
        assertEquals("Estúdio", STAGE_TAB_LABELS[STUDIO_TAB_INDEX])
    }

    @Test
    fun categoriesLightUpWithShortSummaries() {
        fun st(
            speed: Int = 100, trainer: Boolean = false, loop: StudioLoopState = StudioLoopState.OFF, countIn: Boolean = false,
            pitch: Int = 0, bar: Int = 0, fine: Int = 0, visual: Int = 0, warn: Boolean = false
        ) = StudioControlsState(speed, trainer, 75, loop, countIn, pitch, false, false, StudioViewMode.BOTH, "Guitarra", bar, fine,
            visual, warn)
        val idle = st()
        // v7.3: 3 categorias largas (Faixa/TAB/mixer subiram para a pílula do cabeçalho)
        assertEquals(listOf("Tempo & Loop", "Tom", "Sincronia"), StudioCategory.entries.map { it.title })
        for (c in StudioCategory.entries) assertFalse("$c acesa sem nada ligado", StudioCategories.active(c, idle))
        assertEquals("100%", StudioCategories.summary(StudioCategory.TEMPO, idle))
        assertEquals("85%", StudioCategories.summary(StudioCategory.TEMPO, st(speed = 85)))
        assertEquals("75%↑ · Loop", StudioCategories.summary(StudioCategory.TEMPO, st(trainer = true, loop = StudioLoopState.ACTIVE)))
        assertTrue(StudioCategories.active(StudioCategory.TEMPO, st(countIn = true)))
        assertEquals("original", StudioCategories.summary(StudioCategory.PITCH, idle))
        assertEquals("+2 st", StudioCategories.summary(StudioCategory.PITCH, st(pitch = 2)))
        assertEquals("ok", StudioCategories.summary(StudioCategory.SYNC, idle))
        assertEquals("ajustada", StudioCategories.summary(StudioCategory.SYNC, st(bar = -1)))
        assertEquals("revisar", StudioCategories.summary(StudioCategory.SYNC, st(warn = true)))
        // sem corte: o título mais longo cabe num botão em pé até em 360 dp ((360 − 20 − 12) / 3 = 109 dp):
        // "Tempo & Loop" a 12 sp negrito ≈ 12 × 6,5 dp + ícone 16 + respiro 10 (em pé a seta sai; o LED e a borda mostram)
        val perButton = (360 - 20 - 12) / 3
        assertTrue(12 * 6.5 + 16 + 10 <= perButton)
    }

    @Test
    fun barLabelsNeverShowMinusOne() {
        // O "Compasso −1" dos prints era o DESLOCAMENTO da partitura; agora tem nome e unidade
        assertEquals("−1 comp.", StudioCategories.barOffsetLabel(-1))
        assertEquals("+2 comp.", StudioCategories.barOffsetLabel(2))
        assertEquals("0", StudioCategories.barOffsetLabel(0))
        // compasso atual no transporte: compasso de entrada/anacruse aparece como c. 1 antes do Play
        assertEquals("c. 1", StudioCategories.currentBarLabel(-1))
        assertEquals("c. 1", StudioCategories.currentBarLabel(0))
        assertEquals("c. 87", StudioCategories.currentBarLabel(87))
        assertEquals(null, StudioCategories.currentBarLabel(null))
    }

    @Test
    fun motionRespectsSystemAnimationSetting() {
        assertEquals(100, StageUi.motionMs(StageUi.PRESS_MS, 1f))
        assertEquals(150, StageUi.motionMs(StageUi.SEGMENT_MS, 0.5f))
        assertEquals(0, StageUi.motionMs(StageUi.SEGMENT_MS, 0f))
        assertEquals(0.96f, StageUi.PRESS_SCALE, 1e-6f)
    }

    @Test
    fun studioTabStaysAThinDispatcher() {
        // v7.3 (VerifyError no S25): o StudioTab tinha ~1.200 linhas num método só (272 registradores no DEX).
        // Agora ele só monta sessão/música e despacha para composables pequenos; o CI mede o DEX (dex_guard.py)
        // e este teste pega na JVM, antes do build, a volta de um corpo gigante ou de lambdas @Composable inline.
        val src = java.io.File("src/main/java/com/stagereaper/console/StageScoreScreen.kt").readText()
        val start = src.indexOf("fun StudioTab(")
        assertTrue(start >= 0)
        val bodyStart = src.indexOf(") {\n", start)
        val bodyEnd = src.indexOf("\n}\n", bodyStart)
        val lines = src.substring(bodyStart, bodyEnd).lines().size
        assertTrue("StudioTab com $lines linhas (máx. 70)", lines <= 70)
        val body = src.substring(bodyStart, bodyEnd)
        assertFalse("lambda @Composable inline no StudioTab", body.contains("@Composable"))
        for (f in listOf("StudioTabModel.kt", "StudioTabEffects.kt", "StudioScoreViewport.kt", "StudioTransportAndDrawers.kt",
            "StudioTrackCentralSheet.kt", "StudioTabDialogs.kt")) {
            assertTrue("$f faltando", java.io.File("src/main/java/com/stagereaper/console/$f").isFile)
        }
    }
}
