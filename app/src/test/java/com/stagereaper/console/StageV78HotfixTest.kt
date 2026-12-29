package com.stagereaper.console

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** v7.8 — os 4 bugs reportados no pacote dos PRs #23 a #26. */
class StageV78HotfixTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun clickOnScreenNeverRestartsTheCountInWithTheVsPlaying() {
        val b = listOf(false, true)
        for (lock in b) for (link in b) for (audio in b) {
            val a = ClickToggle.plan(lock, startPending = false, clickPlaying = false, vsPlaying = true, syncLink = link, hasStageAudio = audio)
            assertEquals("bloqueio=$lock link=$link", ClickToggle.Action.CLICK_ON_KEEP_VS, a)
        }
        // com o VS parado nada muda: Link Click ligado parte VS + Click, com a contagem
        assertEquals(ClickToggle.Action.START_WITH_VS, ClickToggle.plan(false, false, false, vsPlaying = false, syncLink = true, hasStageAudio = true))
        assertEquals(ClickToggle.Action.CLICK_ON, ClickToggle.plan(false, false, false, vsPlaying = false, syncLink = false, hasStageAudio = true))
    }

    @Test
    fun deletingTheScoreKeepsTheChordSheetTimeline() {
        val dir = tmp.newFolder("musica")
        val sync = CifraSync(listOf(0.0 to "Em", 2.5 to "C"), listOf(0.0, 2.5), emptyList())
        File(dir, ScoreStorage.CIFRA_FILE).writeText("Em  C")
        File(dir, ScoreStorage.CIFRA_SYNC_FILE).writeText(sync.toJson())
        ScoreStorage.writeTone(dir, CifraTone(2, 0))
        val gone = listOf(ScoreStorage.EDITED_FILE, ScoreStorage.AI_ORIGINAL_FILE, ScoreStorage.META_FILE, ScoreStorage.GRID_FILE)
        gone.forEach { File(dir, it).writeText("x") }
        assertTrue(ScoreStorage.clearProject(dir))
        assertEquals("Em  C", File(dir, ScoreStorage.CIFRA_FILE).readText())
        assertEquals(sync, CifraSync.fromJson(File(dir, ScoreStorage.CIFRA_SYNC_FILE).readText()))
        assertEquals(CifraTone(2, 0), ScoreStorage.readTone(dir))
        gone.forEach { assertFalse(it, File(dir, it).exists()) }
    }

    @Test
    fun withoutAChordSheetNothingIsLeftBehind() {
        val dir = tmp.newFolder("semcifra")
        listOf(ScoreStorage.EDITED_FILE, ScoreStorage.CIFRA_SYNC_FILE, ScoreStorage.CIFRA_TONE_FILE).forEach { File(dir, it).writeText("x") }
        assertTrue(ScoreStorage.clearProject(dir))
        assertEquals(0, dir.listFiles()!!.size)
    }
}
