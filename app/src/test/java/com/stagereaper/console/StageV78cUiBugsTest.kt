package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8c-ui — regressões dos bugs corrigidos na rodada. */
class StageV78cUiBugsTest {
    private fun tap(x: Float, y: Float, sensor: Int, display: Int, front: Boolean) =
        StageCameraMath.tapToSensor(x, y, sensor, display, front).let { listOf(it.first, it.second) }

    private fun near(a: Float, b: Float, got: List<Float>) {
        assertEquals(a, got[0], 1e-5f)
        assertEquals(b, got[1], 1e-5f)
    }

    /** Antes só o retrato acertava: deitado o foco ia para outro canto da cena. */
    @Test fun tapToFocusFollowsTheScreenRotation() {
        near(0.8f, 0.7f, tap(0.3f, 0.8f, 90, 0, false))      // em pé: igual a antes
        near(0.3f, 0.8f, tap(0.3f, 0.8f, 90, 90, false))     // deitado (ROTATION_90): a imagem já sai de pé do sensor
        near(0.7f, 0.2f, tap(0.3f, 0.8f, 90, 270, false))    // deitado para o outro lado
        near(0.2f, 0.7f, tap(0.3f, 0.8f, 270, 0, true))      // frontal em pé: igual a antes
        near(0.7f, 0.8f, tap(0.3f, 0.8f, 270, 90, true))     // frontal deitada: só o espelho
        near(0.3f, 0.2f, tap(0.3f, 0.8f, 270, 270, true))
        for (d in listOf(0, 90, 180, 270)) for (f in listOf(false, true)) near(0.5f, 0.5f, tap(0.5f, 0.5f, if (f) 270 else 90, d, f))
    }

    @Test fun fileOrientationKeepsTheSameFormula() {
        assertEquals(listOf(90, 0, 270, 180), listOf(0, 90, 180, 270).map { StageCameraMath.uprightDegrees(90, it, false) })
        assertEquals(listOf(270, 0, 90, 180), listOf(0, 90, 180, 270).map { StageCameraMath.uprightDegrees(270, it, true) })
        assertEquals(listOf(0, 90, 180, 270, 0), listOf(0, 1, 2, 3, null).map { StageCameraMath.displayDegrees(it) })
    }

    /** O relógio ficava em 00:00:13 com "Pronto para gravar". */
    @Test fun recordingClockIsZeroWhenStopped() {
        assertEquals(0, RecBooth.shownSec(recording = false, elapsedSec = 13))
        assertEquals(13, RecBooth.shownSec(recording = true, elapsedSec = 13))
    }

    // ---------------- auditoria do S25 (02/01/2027) ----------------

    /** P0: o dedo que rolava o Mixer em "Blocos" levou o Click de 50% para 95%. */
    @Test fun scrollingOverTheBlocksNeverMovesTheVolume() {
        val slop = 24f
        // rolagem: passa da folga antes do tempo de segurar
        assertEquals(false, FaderBlocks.drags(heldMs = 40, movedPx = 30f, slopPx = slop, pressed = true))
        // mesmo lenta: quem andou não arrasta mais, por mais que demore
        assertEquals(false, FaderBlocks.drags(heldMs = 900, movedPx = 30f, slopPx = slop, pressed = true))
        // toque solto não muda nada
        assertEquals(false, FaderBlocks.drags(heldMs = 100, movedPx = 0f, slopPx = slop, pressed = false))
        assertNull(FaderBlocks.drags(heldMs = 200, movedPx = 2f, slopPx = slop, pressed = true))
        assertEquals(true, FaderBlocks.drags(heldMs = FaderBlocks.HOLD_MS, movedPx = 2f, slopPx = slop, pressed = true))
        assertTrue(FaderBlocks.HOLD_MS in 250L..500L)
        // −/+ seguem na hora, e a linha de 100% fica dentro da barra
        assertEquals(0.55f, FaderBlocks.step(0.5f, true), 1e-4f)
        assertTrue(FaderBlocks.lineTop(100f, 3f, 1f) in 15f..30f)
    }

    /** O Mixer mostrava 85% e o Cockpit 84% para o mesmo volume. */
    @Test fun palcoAndMixerShowTheSamePercentage() {
        for (i in 0..130) assertEquals("$i%", FaderBlocks.percent(i / 100f))
        assertEquals("85%", FaderBlocks.percent(0.8499999f))
    }

    /** Volume em 120% no Mixer: encostar no fader do Cockpit derrubava para 100% ou menos na hora. */
    @Test fun touchingTheCockpitFaderKeepsTheVolumeAboveOneHundred() {
        val (w, r) = 300f to 30f
        for (x in listOf(0f, 150f, 270f, 300f)) assertEquals(1.2f, CapsuleSpec.tapValue(1.2f, x, w, r), 0f)
        assertEquals(0.5f, CapsuleSpec.tapValue(0.8f, 150f, w, r), 1e-4f)
        assertEquals(1.2f, CapsuleSpec.dragValue(1.2f, 100f, 100f, w, r), 0f)
        assertEquals(1.2f, CapsuleSpec.dragValue(1.2f, 100f, 180f, w, r), 0f)
        assertEquals(0.9f, CapsuleSpec.dragValue(1.2f, 270f, 246f, w, r), 1e-4f)
        assertEquals(0f, CapsuleSpec.dragValue(1.2f, 270f, -200f, w, r), 0f)
        assertEquals(CapsuleSpec.faderValue(200f, w, r), CapsuleSpec.dragValue(1f, 100f, 200f, w, r), 0f)
    }

    /** "40°C" aparecia cinza (39,6) numa aba e âmbar em outra; o Vídeo usava 43 e o cabeçalho 45. */
    @Test fun temperatureColorFollowsTheNumberOnScreen() {
        for (t in 300..480) {
            val c = t / 10.0
            val n = TempSpec.label(c).removeSuffix("°C").toInt()
            assertEquals("$c", if (n < 40) 0 else if (n < 43) 1 else 2, TempSpec.level(c))
            assertEquals(TempSpec.level(c), tempColorLevel(c))
        }
        assertEquals(listOf(0, 1, 1, 2), listOf(39.4, 39.6, 42.4, 42.5).map { TempSpec.level(it) })
        assertEquals("--°C", TempSpec.label(null))
    }

    /** "Mudo" do Click caía para a 2ª linha deitado. */
    @Test fun routingIsAlwaysOneLine() {
        for (w in listOf(StageWindow.of(780, 360), StageWindow.of(360, 780))) {
            val cols = if (StageLayout.mixerTwoColumns(w)) 2 else 1
            val card = (StageLayout.contentWidth(w) - (cols + 1) * 12f) / cols - 2 * 14f
            assertTrue("${RoutingRow.buttonWidthDp(card)}", RoutingRow.buttonWidthDp(card) >= 4 * 12 * 0.62f + 4f)   // "Mudo" a 12 sp
        }
        assertTrue("Canal Click: inteiro no rótulo", "Canal Click:".length * 12 * 0.53f <= RoutingRow.LABEL_DP.toFloat() + 1f)
    }

    /** Textos sem altura de linha ocupam 24 sp: era a causa de título, ícone e bolinha cortados. */
    @Test fun fixedHeightsFitTheRealLineHeights() {
        for (c in listOf(true, false)) {
            val meters = if (c) 2 * RecBooth.TINY_LINE_SP + 8 + RecBooth.waveDp(true) + 3 * 2
                else 2 * RecBooth.TINY_LINE_SP + 10 + RecBooth.waveDp(false) + 3 * 3
            val clock = RecBooth.clockLineSp(RecBooth.clockSp(c))
            val body = if (c) maxOf(meters, clock) else meters + clock + RecBooth.SONG_LINE_SP
            assertTrue("$c: $body", 2 * RecBooth.visorPadDp(c) + RecBooth.HEAD_LINE_SP + body <= RecBooth.visorDp(c))
        }
        for (sp in listOf(9f, 10f, 11f)) assertTrue(18f + sp * StageLayout.RAIL_LINE + 4f <= StageLayout.RAIL_ITEM_MIN_DP)
        for (wide in listOf(true, false)) assertTrue(MiniPlayerSpec.contentDp(wide) <= MiniPlayerSpec.heightDp(wide))
        assertTrue("halo inteiro na faixa de toque", MiniPlayerSpec.haloRadiusDp() * 2 <= MiniPlayerSpec.BAR_TOUCH_DP)
    }

    /** As bolinhas dos faders saíam cortadas pela barra inferior. */
    @Test fun cockpitFadersKeepTwelveDpAboveTheBar() {
        val label = 14f
        assertEquals(PalcoSpace.FADERS_DP, label + CapsuleSpec.TOUCH_DP, 0f)
        assertTrue(PalcoSpace.PORTRAIT_SLACK_DP >= 12f)
    }

    /** Deitado, metade da linha do título ficava reservada para seções que a música não tem. */
    @Test fun lyricsTitleUsesTheFreeLine() {
        assertFalse(LyricsHeaderSpec.sectionsInRow(wide = true, count = 0))
        assertTrue(LyricsHeaderSpec.sectionsInRow(wide = true, count = 3))
        assertFalse(LyricsHeaderSpec.sectionsInRow(wide = false, count = 3))
    }
}
