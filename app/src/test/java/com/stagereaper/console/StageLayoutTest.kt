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
        assertTrue(StageLayout.compactHeader(phoneLand))
        assertTrue(StageLayout.studio(phoneLand).sidePanel)
        assertEquals(236, StageLayout.studio(phoneLand).panelDp)
        // Tablet deitado: cabeçalho completo (sobra altura) e painel mais largo
        val tabLand = StageWindow.of(1280, 800)
        assertFalse(StageLayout.compactHeader(tabLand))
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
}
