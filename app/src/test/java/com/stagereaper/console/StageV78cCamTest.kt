package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8c-ui, 3ª rodada: botão REC compartilhado e Vídeo no estilo da câmera do S25. */
class StageV78cCamTest {

    @Test fun recCoreMorphsFromCircleToRoundedSquare() {
        for (size in listOf(64f, 72f, 84f)) {
            assertEquals("parado é círculo", RecButtonSpec.coreDp(size, 0f) / 2f, RecButtonSpec.cornerDp(size, 0f), 0.01f)
            assertTrue("gravando é quadrado", RecButtonSpec.cornerDp(size, 1f) < RecButtonSpec.coreDp(size, 1f) / 3f)
            assertTrue(RecButtonSpec.coreDp(size, 1f) < RecButtonSpec.coreDp(size, 0f))
            for (m in 0..10) assertTrue("canto cabe no núcleo", RecButtonSpec.cornerDp(size, m / 10f) <= RecButtonSpec.coreDp(size, m / 10f) / 2f)
        }
        assertEquals(RecButtonSpec.coreDp(72f, 1f), RecButtonSpec.coreDp(72f, 9f), 0f)
    }

    @Test fun recHaloFollowsTheSoundAndIsNeverClipped() {
        assertTrue(RecButtonSpec.haloAlpha(0.5f, 1f) > RecButtonSpec.haloAlpha(0.5f, 0f))
        assertTrue(RecButtonSpec.haloAlpha(1f, 0f) > RecButtonSpec.haloAlpha(0f, 0f))
        for (size in listOf(64f, 72f, 84f)) {
            assertTrue("halo maior que o anel", RecButtonSpec.haloRadiusDp(size, 0f, 0f) > size / 2f)
            assertTrue("halo inteiro no espaço dele", RecButtonSpec.haloRadiusDp(size, 1f, 1f) <= RecButtonSpec.outerDp(size) / 2f)
        }
        assertEquals(RecButtonSpec.haloAlpha(0f, 0f), RecButtonSpec.haloAlpha(Float.NaN, Float.NEGATIVE_INFINITY), 0f)
    }

    @Test fun videoTopTextsAreShortAndKeepTheUnits() {
        assertEquals("1080p•60•HEVC", VideoHudSpec.format("1080p•60p•HEVC", recording = false))
        assertEquals("1080p•60", VideoHudSpec.format("1080p•60p•HEVC", recording = true))
        assertEquals("4K•30•H.264", VideoHudSpec.format("4K•30p•H.264", recording = false))
        assertEquals("-∞ dB", VideoHudSpec.db(-96f))
        assertEquals("-∞ dB", VideoHudSpec.db(Float.NaN))
        assertEquals("-12 dB", VideoHudSpec.db(-12.4f))
        assertEquals("~11 MB", VideoHudSpec.fileSize(11))
        assertEquals("~1,3 GB", VideoHudSpec.fileSize(1280))
        assertEquals("00:06 • ~11 MB", StageLayout.videoClock("00:06", recording = true, estMb = 11))
    }

    @Test fun videoZoomIndicatorSitsOnTheActiveLens() {
        val back = listOf(0.6f, 1f, 2f, 3f, 5f, 10f)
        assertEquals(listOf(".6", "1×", "2", "3", "5", "10"), back.mapIndexed { i, s -> VideoHudSpec.zoomLabel(s, 1f, i == VideoHudSpec.zoomIndex(back, 1f)) })
        assertEquals("pinça entre lentes fica na última alcançada", 2, VideoHudSpec.zoomIndex(back, 2.7f))
        assertEquals("2.7×", VideoHudSpec.zoomLabel(2f, 2.7f, true))
        assertEquals(0, VideoHudSpec.zoomIndex(back, 0.5f))
        assertEquals("1.5", VideoHudSpec.zoomLabel(1.5f, 1f, false))
        assertTrue(VideoHudSpec.zoomWidthDp(back.size) <= StageLayout.VIDEO_ZOOM_W_DP)
    }

    @Test fun videoDeckFitsWithFullTouchTargets() {
        assertTrue("em pé, sem encostar", VideoHudSpec.deckGapDp(360f, 72f) >= 4f)
        assertTrue("cadeado e olho lado a lado no trilho", 2 * VideoHudSpec.TOUCH_DP <= StageLayout.VIDEO_RAIL_DP)
        assertTrue("trilho deitado", 8 + 3 * VideoHudSpec.TOUCH_DP + RecButtonSpec.outerDp(72f) <= 330f)
        assertTrue("REC com halo dentro do deck", RecButtonSpec.outerDp(72f) <= StageLayout.VIDEO_DECK_DP - 1)
        assertTrue(StageLayout.VIDEO_TOP_ROW_DP + VideoHudSpec.VU_STRIP_DP + 8 <= StageLayout.VIDEO_TOP_DP)
    }

    @Test fun horizonIsGreenOnlyWhenLevel() {
        assertTrue(VideoHudSpec.isLevel(0.6f))
        assertTrue(VideoHudSpec.isLevel(-1f))
        assertFalse(VideoHudSpec.isLevel(2f))
    }

    @Test fun timerTileShowsWhatIsArmed() {
        assertEquals("Timer", VideoTimerText.label(0, 0))
        assertEquals("3s/10m", VideoTimerText.label(3, 10))
        assertEquals("10m", VideoTimerText.label(0, 10))
    }
}
