package com.stagereaper.console

import android.media.AudioDeviceInfo
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun fastTapsNeverSaveTheMetaOutOfOrder() {
        val dir = tmp.newFolder("meta")
        val queue = LatestWriteQueue()
        val base = StudioScoreMeta(songId = "s1", sourceFileName = ScoreStorage.EDITED_FILE)
        repeat(20) { round ->
            // senhas na ordem dos toques; as gravações chegam de várias threads em ordem qualquer
            val taps = (1..24).map { queue.issue() to base.copy(fineOffsetMs = round * 24 + it) }
            val go = CountDownLatch(1)
            val workers = taps.shuffled(java.util.Random(round.toLong())).map { (ticket, meta) ->
                thread { go.await(); queue.commit(ticket) { ScoreStorage.writeMeta(dir, meta) } }
            }
            go.countDown()
            workers.forEach { it.join() }
            val saved = StudioScoreMeta.fromJson(JSONObject(File(dir, ScoreStorage.META_FILE).readText()))!!
            assertEquals("vale o último toque", taps.last().second.fineOffsetMs, saved.fineOffsetMs)
        }
    }

    @Test
    fun aLateWriteDoesNotBringTheDeletedProjectBack() {
        val queue = LatestWriteQueue()
        val log = mutableListOf<String>()
        val nudge = queue.issue()
        val delete = queue.issue()
        assertEquals(true, queue.commit(delete) { log.add("apaga") })
        assertNull(queue.commit(nudge) { log.add("grava") })
        assertEquals(listOf("apaga"), log)
    }

    @Test
    fun bluetoothOutputIsNotCalledSpeaker() {
        val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        assertEquals("Saída Bluetooth", OutputRoute.label(false, false, listOf(speaker, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
        assertEquals("LE Audio", OutputRoute.BLUETOOTH, OutputRoute.label(false, false, listOf(speaker, 26)))
        assertEquals("só o canal de chamada", OutputRoute.SPEAKER, OutputRoute.label(false, false, listOf(speaker, AudioDeviceInfo.TYPE_BLUETOOTH_SCO)))
        assertEquals("Alto-falante", OutputRoute.label(false, false, listOf(speaker)))
        assertEquals("Fone P2", OutputRoute.label(false, true, listOf(speaker, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
        assertEquals("Saída USB", OutputRoute.label(true, true, listOf(speaker, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
    }

    @Test
    fun safetyPauseStaysOnlyForTheCable() {
        assertTrue(OutputRoute.lostWired(OutputRoute.WIRED, OutputRoute.SPEAKER))
        assertTrue("P2 saiu com Bluetooth ligado", OutputRoute.lostWired(OutputRoute.WIRED, OutputRoute.BLUETOOTH))
        assertFalse("perder o Bluetooth nunca pausou", OutputRoute.lostWired(OutputRoute.BLUETOOTH, OutputRoute.SPEAKER))
        assertFalse(OutputRoute.lostWired(OutputRoute.WIRED, OutputRoute.USB))
        assertFalse(OutputRoute.lostWired(OutputRoute.WIRED, OutputRoute.WIRED))
    }
}
