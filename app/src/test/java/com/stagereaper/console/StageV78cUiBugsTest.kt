package com.stagereaper.console

import org.junit.Assert.assertEquals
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
}
