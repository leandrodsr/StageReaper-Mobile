package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.2.2 — Speed Trainer, Count-in, Pitch, editor rápido na TAB e chave A/B (+ trava de toque duplo da 7.2.3). */
class StudyToolsTest {

    @Test
    fun speedTrainerClimbsFivePercentPerLapUntilCeiling() {
        val t = StudyTools.SpeedTrainer(70, 100)
        assertEquals(70, t.pct)
        val seen = (1..10).map { t.onLap() }
        assertEquals(listOf(75, 80, 85, 90, 95, 100, 100, 100, 100, 100), seen)
        assertTrue(t.atCeiling)
        assertEquals(10, t.laps)
        assertEquals(1.0f, t.rate, 1e-6f)
        t.reset()
        assertEquals(70, t.pct)
        // teto que não cai no passo de 5% e limites da faixa
        val odd = StudyTools.SpeedTrainer(72, 88)
        repeat(5) { odd.onLap() }
        assertEquals(88, odd.pct)
        val clamped = StudyTools.SpeedTrainer(10, 500)
        assertEquals(StudyTools.SpeedTrainer.MIN_PCT, clamped.startPct)
        assertEquals(StudyTools.SpeedTrainer.MAX_PCT, clamped.ceilPct)
        assertEquals(90, StudyTools.SpeedTrainer(90, 60).ceilPct)   // teto nunca abaixo do início
    }

    @Test
    fun loopWrapCountsOnlyRealLaps() {
        assertTrue(StudyTools.loopWrapped(19.9f, 10.05f, 10f, 20f))   // B → A
        assertFalse(StudyTools.loopWrapped(12.0f, 12.05f, 10f, 20f))  // tocando normalmente
        assertFalse(StudyTools.loopWrapped(15.0f, 10.0f, 10f, 20f))   // seek manual no meio do loop
        assertFalse(StudyTools.loopWrapped(19.9f, 10.0f, 20f, 10f))   // loop inválido
    }

    @Test
    fun countInIsOneBarAtStudySpeed() {
        val p44 = StudyTools.countInPlan(0.5, 4, 4, 1f)
        assertEquals(4, p44.beats); assertEquals(0.5, p44.beatSec, 1e-9)
        val slow = StudyTools.countInPlan(0.5, 4, 4, 0.5f)
        assertEquals(1.0, slow.beatSec, 1e-9)                    // 50%: contagem no andamento que vai tocar
        val p68 = StudyTools.countInPlan(0.5, 6, 8, 1f)
        assertEquals(2, p68.beats); assertEquals(0.75, p68.beatSec, 1e-9)   // 6/8 em semínima pontuada
        val p34 = StudyTools.countInPlan(0.4, 3, 4, 1f)
        assertEquals(3, p34.beats)
        val weird = StudyTools.countInPlan(Double.NaN, 0, 7, 1f)
        assertEquals(1, weird.beats); assertEquals(0.5, weird.beatSec, 1e-9)
        // semínima lida do mapa na posição do Play (grade variável)
        val frames = doubleArrayOf(0.0, 24000.0, 48000.0, 84000.0, 120000.0)
        val q = doubleArrayOf(0.0, 1.0, 2.0, 3.0, 4.0)
        assertEquals(0.5, StudyTools.quarterSecAt(frames, q, 0.2, 120.0), 1e-9)
        assertEquals(0.75, StudyTools.quarterSecAt(frames, q, 2.0, 120.0), 1e-9)
        assertEquals(0.5, StudyTools.quarterSecAt(null, null, 2.0, 120.0), 1e-9)
    }

    @Test
    fun pitchLimits() {
        assertEquals(6, StudyTools.clampSemis(9))
        assertEquals(-6, StudyTools.clampSemis(-7))
        assertEquals(0, StudyTools.clampSemis(0))
        assertEquals("+2", StudyTools.semisLabel(2))
        assertEquals("-3", StudyTools.semisLabel(-3))
    }

    private val standard = intArrayOf(40, 45, 50, 55, 59, 64)   // E A D G B E (corda 1 = mais grave)

    @Test
    fun quickTabMovesStringKeepingPitch() {
        val e4 = StudyTools.Fingering(5, 5)          // corda B, casa 5 = E4 (64)
        val up = StudyTools.moveString(e4, +1, standard, 24)
        assertEquals(StudyTools.Fingering(6, 0), up)  // E4 solta na corda mais aguda
        val down = StudyTools.moveString(e4, -1, standard, 24)
        assertEquals(StudyTools.Fingering(4, 9), down)
        assertNull(StudyTools.moveString(StudyTools.Fingering(6, 0), +1, standard, 24))      // não há corda acima
        assertNull(StudyTools.moveString(StudyTools.Fingering(1, 0), +1, standard, 24))      // casa negativa (E2 na corda A)
        assertEquals(StudyTools.Fingering(1, 5), StudyTools.moveString(StudyTools.Fingering(2, 0), -1, standard, 24))
        assertNull(StudyTools.moveString(e4, +1, standard, 24, occupied = setOf(6)))         // corda ocupada
        assertEquals(StudyTools.Fingering(5, 6), StudyTools.shiftFret(e4, +1, 24))
        assertNull(StudyTools.shiftFret(StudyTools.Fingering(1, 0), -1, 24))
        assertNull(StudyTools.shiftFret(StudyTools.Fingering(1, 24), +1, 24))
        assertEquals("E4", StudyTools.noteName(64))
        assertEquals("C#3", StudyTools.noteName(49))
    }

    @Test
    fun quickTabEditsTheRealScore() {
        val grid = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 48000.0))
        val parts = listOf(StudioTranscriber.Part.GUITAR to listOf(StudioTranscriber.TxNote(1.0, 1.4, 64, 90)))
        val score = TxScoreBuilder.build("t", "a", grid, parts, null).score
        var ref: StudioEditor.BeatRef? = null
        loop@ for (bar in 0 until 8) for (beat in 0 until 32) {
            val r = StudioEditor.BeatRef(track = 0, bar = bar, beat = beat)
            if (StudioEditor.fingeringsAt(score, r).isNotEmpty()) { ref = r; break@loop }
        }
        assertNotNull(ref)
        val r = ref!!
        val tuning = StudioEditor.tuningLowToHigh(score, 0)
        val before = StudioEditor.fingeringsAt(score, r).single()
        assertEquals(64, tuning[before.string - 1] + before.fret)
        val target = StudyTools.moveString(before, -1, tuning, StudioEditor.MAX_FRET)
            ?: StudyTools.moveString(before, +1, tuning, StudioEditor.MAX_FRET)
        assertNotNull(target)
        assertTrue(StudioEditor.moveNote(score, r, before.string, target!!))
        val after = StudioEditor.fingeringsAt(score, r).single()
        assertEquals(target, after)
        assertEquals(64, tuning[after.string - 1] + after.fret)            // mesma nota, outra corda
        assertFalse(StudioEditor.moveNote(score, r, 99, target))          // corda sem nota
        assertFalse(StudioEditor.moveNote(score, r, after.string, StudyTools.Fingering(after.string, 40)))
    }

    @Test
    fun abMapsTrackToStemAndSolosOnlyIt() {
        val hd = listOf("drums", "bass", "other", "vocals", "guitar", "piano")
        val fast = listOf("drums", "bass", "other", "vocals")
        assertEquals(4, StudyTools.stemForTrack("Guitarra Solo", 29, false, hd))
        assertEquals(2, StudyTools.stemForTrack("Guitarra Solo", 29, false, fast))   // sem stem de guitarra → Outros
        assertEquals(1, StudyTools.stemForTrack("Baixo", 33, false, hd))
        assertEquals(0, StudyTools.stemForTrack("Kit", 0, true, hd))
        assertEquals(3, StudyTools.stemForTrack("Voz", 52, false, hd))
        assertEquals(5, StudyTools.stemForTrack("Teclado", 4, false, hd))
        assertEquals(2, StudyTools.stemForTrack("Synth Lead", 81, false, hd))
        assertEquals(-1, StudyTools.stemForTrack("x", 0, false, emptyList()))
        val a = StudyTools.abStemMix(6, 4)
        assertTrue(a.solo[4] && a.solo.count { it } == 1 && a.gains.all { it == 1f } && a.mute.none { it })
        assertTrue(StudyTools.abStemMix(4, -1).isUnity)
    }

    @Test
    fun mainActionsIgnoreDoubleTapAndBusy() {
        assertTrue(StageUi.tapAllowed(0L, 1000L, busy = false))
        assertFalse(StageUi.tapAllowed(1000L, 1200L, busy = false))      // toque duplo
        assertTrue(StageUi.tapAllowed(1000L, 1000L + StageUi.DOUBLE_TAP_LOCK_MS, busy = false))
        assertFalse(StageUi.tapAllowed(0L, 5000L, busy = true))          // processando
        assertEquals(0, StageUi.animMs(160, 0f))                         // sistema pediu sem animação
        assertEquals(160, StageUi.animMs(160, 1f))
        assertEquals(180, StageUi.animMs(400, 1f))
        assertEquals(120, StageUi.animMs(50, 1f))
    }
}
