package com.stagereaper.console

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** v7.8.5-1: original da IA e tom/capo da cifra. */
class StageV78StudioTest {
    @get:Rule val tmp = TemporaryFolder()

    private val txMeta = StudioScoreMeta(songId = "s1", sourceFileName = ScoreStorage.EDITED_FILE, format = StudioScoreFormat.TRANSCRIPTION)

    @Test
    fun restoringTheAiOriginalNeverTouchesIt() {
        val dir = tmp.newFolder("studio", "s1")
        val original = File(dir, ScoreStorage.AI_ORIGINAL_FILE).apply { writeText("original da IA") }
        val edited = File(dir, ScoreStorage.EDITED_FILE).apply { writeText("editada") }
        val bytes = ScoreStorage.aiOriginal(dir, txMeta)!!
        assertEquals("original da IA", String(bytes))
        assertEquals("ler o original não muda a edição", "editada", edited.readText())
        assertEquals("original da IA", original.readText())
        assertNull("arquivo importado não é transcrição", ScoreStorage.aiOriginal(dir, txMeta.copy(format = StudioScoreFormat.GUITAR_PRO)))
        assertTrue(original.delete())
        assertNull(ScoreStorage.aiOriginal(dir, txMeta))
    }

    @Test
    fun restoredMetaCannotMuteTheWholeScore() {
        val edited = txMeta.copy(displayedTrackIndex = 6, soloTracks = setOf(6), mutedTracks = setOf(1, 6), manualTracks = setOf(6),
            barOffset = -1, fineOffsetMs = 20, trackVolumes = mapOf(0 to 0.5f))
        val back = edited.forAiOriginal(trackCount = 5)
        assertEquals(0, back.displayedTrackIndex)
        assertTrue(back.isTrackAudible(0) && !back.isTrackAudible(1))
        assertEquals(-1, back.barOffset)
        assertEquals(20, back.fineOffsetMs)
        assertEquals(0.5f, back.trackVolume(0), 0f)
        assertEquals("o Desfazer ainda sabe qual pista é manual", setOf(6), back.manualTracks)
    }

    @Test
    fun toneIsOptionalAndSurvivesTheRoundTrip() {
        val dir = tmp.newFolder("musica")
        assertEquals("projeto antigo, sem o arquivo", CifraTone(), ScoreStorage.readTone(dir))
        ScoreStorage.writeTone(dir, CifraTone(transpose = -3, capo = 2))
        assertEquals(CifraTone(-3, 2), ScoreStorage.readTone(dir))
        ScoreStorage.writeTone(dir, CifraTone())
        assertFalse(File(dir, ScoreStorage.CIFRA_TONE_FILE).exists())
        File(dir, ScoreStorage.CIFRA_TONE_FILE).writeText("{ quebrado")
        assertEquals(CifraTone(), ScoreStorage.readTone(dir))
        assertEquals(CifraTone(11, 0), CifraTone.fromJson("""{"transpose":99,"capo":-4}"""))
    }

    @Test
    fun capoShowsTheShapesBelowTheSoundingKey() {
        val tone = CifraTone(transpose = 2, capo = 2)
        assertEquals("soa em A tocando as formas de G", "G", StudioChordPro.transposeChord("G", tone.shapeShift, false))
        assertEquals("Original G × Tom A (+2) · Capo 2 (formas de G)", tone.summary("G"))
        assertEquals("Original G / Em", CifraTone().summary("G / Em"))
        assertEquals("Original G / Em × Tom F / Dm (-2)", CifraTone(transpose = -2).summary("G / Em"))
        assertEquals("Original × Tom (+1) · Capo 3", CifraTone(1, 3).summary(null))
        assertEquals(CifraTone(11, 0), CifraTone(11, 0).nudgeTranspose(+1).nudgeCapo(-1))
    }

    @Test
    fun originalKeyComesFromTheChordsAndOnlyAcceptsACoherentSetlistKey() {
        val chords = CifraTone.chordsOf(listOf("[Intro]", "Em  C  G  D", "letra da música", "G  D/F#  Em  C"))
        assertEquals(listOf("Em", "C", "G", "D", "G", "D/F#", "Em", "C"), chords)
        assertEquals("G / Em", CifraTone.originalKey(chords, ""))
        assertEquals("Em", CifraTone.originalKey(chords, "Em"))
        assertEquals("o Setlist diz A, mas a cifra está em G", "G / Em", CifraTone.originalKey(chords, "A"))
        assertEquals("A", CifraTone.originalKey(emptyList(), "A"))
        assertNull(CifraTone.originalKey(emptyList(), " "))
    }
}
