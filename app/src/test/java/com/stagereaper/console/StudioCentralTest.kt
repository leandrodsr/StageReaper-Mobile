package com.stagereaper.console

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v7.3 — Central de Faixas & Mixer (faders por pista no synth e nos stems, throttle, trava em 100%), fila única de
 * trabalho pesado com o wake lock devolvido sempre, e regras do Modo OLED / FLAG_KEEP_SCREEN_ON.
 */
class StudioCentralTest {

    private fun meta(muted: Set<Int> = emptySet(), solo: Set<Int> = emptySet(), vol: Map<Int, Float> = emptyMap()) =
        StudioScoreMeta(songId = "s", sourceFileName = "source.gp5", mutedTracks = muted, soloTracks = solo, trackVolumes = vol)

    @Test
    fun synthFadersOnlyTouchTheRealTracksChannels() {
        // 3 faixas reais: guitarra (canais 0/1), baixo (2/3), bateria (9/9)
        val chans = listOf(listOf(0, 1), listOf(2, 3), listOf(9, 9))
        val g = StudioMixer.channelGains(chans, meta(vol = mapOf(0 to 0.5f)))
        assertEquals(0.5f, g[0], 1e-6f); assertEquals(0.5f, g[1], 1e-6f)
        assertEquals(1f, g[2], 1e-6f); assertEquals(1f, g[9], 1e-6f)
        // canais sem faixa ficam em 1 (não existem "canais falsos" no mixer)
        assertEquals(1f, g[5], 1e-6f)
        // Mute zera só a faixa; Solo cala as outras (Solo vence Mute)
        val m = StudioMixer.channelGains(chans, meta(muted = setOf(1)))
        assertEquals(0f, m[2], 1e-6f); assertEquals(1f, m[0], 1e-6f)
        val s = StudioMixer.channelGains(chans, meta(muted = setOf(2), solo = setOf(2)))
        assertEquals(1f, s[9], 1e-6f); assertEquals(0f, s[0], 1e-6f); assertEquals(0f, s[2], 1e-6f)
        // canal compartilhado: soa com o maior volume entre as faixas audíveis
        val shared = StudioMixer.channelGains(listOf(listOf(4, 4), listOf(4, 4)), meta(vol = mapOf(0 to 0.2f, 1 to 0.7f)))
        assertEquals(0.7f, shared[4], 1e-6f)
    }

    @Test
    fun trackVolumesPersistInTheScoreMeta() {
        val m = meta(vol = mapOf(0 to 0.35f, 3 to 1f))
        val back = StudioScoreMeta.fromJson(JSONObject(m.toJson().toString()))!!
        assertEquals(0.35f, back.trackVolume(0), 1e-6f)
        assertEquals(1f, back.trackVolume(7), 1e-6f)   // ausente = 100%
        // arquivo antigo (sem trackVolumes) continua abrindo
        val old = JSONObject(m.toJson().toString()).apply { remove("trackVolumes") }
        assertEquals(1f, StudioScoreMeta.fromJson(old)!!.trackVolume(0), 1e-6f)
    }

    @Test
    fun faderMagnetAndRange() {
        assertEquals(1f, StudioMixer.fromFraction(0.68f, 1.5f), 1e-6f)    // 102% → trava em 100%
        assertEquals(1.5f, StudioMixer.fromFraction(1.2f, 1.5f), 1e-6f)   // nunca passa do teto dos stems
        assertEquals(0f, StudioMixer.fromFraction(-1f, 1f), 1e-6f)
        assertEquals(0.5f, StudioMixer.fromFraction(0.5f, 1f), 1e-6f)
        assertEquals("150%", StudioMixer.percent(1.5f))
        assertEquals(StudioStems.Mix.MAX_GAIN, 1.5f, 1e-6f)
    }

    @Test
    fun throttleSends40msDuringDrag() {
        val t = FaderThrottle(40)
        var sent = 0
        for (ms in 0L..400L step 8) if (t.shouldSend(ms)) sent++
        assertEquals(11, sent)                        // 0, 40, 80 … 400 (o soltar sempre envia à parte)
        t.reset()
        assertTrue(t.shouldSend(401))
    }

    @Test
    fun boardsFollowTheAudioMode() {
        assertEquals(listOf(StudioCentralRules.Board.STEMS), StudioCentralRules.boards(StudioAudioMode.VS, true))
        assertEquals(listOf(StudioCentralRules.Board.SYNTH), StudioCentralRules.boards(StudioAudioMode.SYNTH, true))
        val misto = StudioAudioMode.entries.first { it.usesSynth && it.usesVs }
        assertEquals(listOf(StudioCentralRules.Board.STEMS, StudioCentralRules.Board.SYNTH), StudioCentralRules.boards(misto, true))
        assertEquals(listOf(StudioCentralRules.Board.SYNTH), StudioCentralRules.boards(misto, false))
        assertEquals("6 stems", StudioCentralRules.pillStems(6, false))
        assertEquals("sem stems", StudioCentralRules.pillStems(null, false))
        assertEquals("separando…", StudioCentralRules.pillStems(null, true))
    }

    private class FakeWake : WakeHolder {
        var held = 0
        var acquires = 0
        override fun acquire() { held++; acquires++ }
        override fun release() { held-- }
    }

    @Test
    fun heavyQueueIsSingleAndAlwaysReleasesTheWakeLock() = runBlocking {
        val wake = FakeWake()
        val q = HeavyQueue(CoroutineScope(SupervisorJob() + Dispatchers.Default)) { wake }
        // 1) sucesso
        val ok = CompletableDeferred<Throwable?>()
        val gate = CompletableDeferred<Unit>()
        assertTrue(q.launch(work = { gate.await() }, onDone = { ok.complete(it) }))
        // fila única: um segundo trabalho pesado é recusado enquanto o primeiro roda
        assertFalse(q.launch(work = {}, onDone = {}))
        assertTrue(q.isBusy)
        gate.complete(Unit)
        assertNull(withTimeout(5000) { ok.await() })
        waitIdle(q)
        assertEquals(0, wake.held)
        // 2) falha
        val err = CompletableDeferred<Throwable?>()
        assertTrue(q.launch(work = { error("OOM simulado") }, onDone = { err.complete(it) }))
        assertEquals("OOM simulado", withTimeout(5000) { err.await() }?.message)
        waitIdle(q)
        assertEquals(0, wake.held)
        // 3) cancelamento no meio
        val cancelled = CompletableDeferred<Throwable?>()
        assertTrue(q.launch(work = { delay(60_000) }, onDone = { cancelled.complete(it) }))
        delay(50)
        q.cancel()
        assertTrue(withTimeout(5000) { cancelled.await() } is CancellationException)
        waitIdle(q)
        assertEquals(0, wake.held)
        assertEquals(3, wake.acquires)
        println("[v7.3] fila pesada: 3 trabalhos (ok, erro, cancelado), wake lock devolvido nos 3")
    }

    private suspend fun waitIdle(q: HeavyQueue) {
        withTimeout(5000) { while (q.isBusy) delay(5) }
    }

    @Test
    fun notificationTextsPerKind() {
        val s = TranscriptionJobs.State("id", "Kiss", running = false, kind = TranscriptionJobs.Kind.STEMS)
        assertEquals("Stems prontos — abra o Estúdio para mixar.", TranscriptionJobs.notificationText(s))
        assertEquals("Separando instrumentos: Kiss", TranscriptionJobs.notificationTitle(s.copy(running = true)))
        assertEquals("Transcrevendo: Kiss", TranscriptionJobs.notificationTitle(s.copy(running = true, kind = TranscriptionJobs.Kind.TRANSCRIBE)))
    }

    @Test
    fun oledRulesAndScreenFlag() {
        assertTrue(OledRules.shouldAutoEnter(jobRunning = true, auto = true, active = false, lastTouchMs = 0, nowMs = 15_000))
        assertFalse(OledRules.shouldAutoEnter(true, true, false, 1_000, 15_000))     // toque há 14 s
        assertFalse(OledRules.shouldAutoEnter(true, false, false, 0, 60_000))        // automático desligado
        assertFalse(OledRules.shouldAutoEnter(false, true, false, 0, 60_000))        // nada rodando
        // anti burn-in: o bloco muda de lugar a cada passo de 45 s e nunca passa de ±48 dp
        val spots = (0 until 9).map { OledRules.offsetDp(it) }
        for (i in 1 until spots.size) assertTrue(spots[i] != spots[i - 1])
        assertTrue(spots.all { kotlin.math.abs(it.first) <= OledRules.SHIFT_DP && kotlin.math.abs(it.second) <= OledRules.SHIFT_DP })
        assertEquals(45_000L, OledRules.SHIFT_MS)
        assertEquals(0.01f, OledRules.DIM_BRIGHTNESS, 1e-6f)
        // tela acesa: processamento com player parado SOLTA a flag mesmo com "Tela" ligada; tocando, vale a escolha
        assertFalse(OledRules.keepScreenOn(userKeep = true, recordingVideo = false, jobRunning = true, playing = false, oled = false))
        assertTrue(OledRules.keepScreenOn(true, false, true, playing = true, oled = false))
        assertTrue(OledRules.keepScreenOn(false, false, true, false, oled = true))
        assertTrue(OledRules.keepScreenOn(false, recordingVideo = true, jobRunning = true, playing = false, oled = false))
        assertArrayEquals(booleanArrayOf(false, true), booleanArrayOf(
            OledRules.keepScreenOn(false, false, false, false, false), OledRules.keepScreenOn(true, false, false, false, false)))
    }

    @Test
    fun reviewEdgeCasesNeverCrash() {
        // mistura salva com 4 stems e música agora com 6: faders voltam a 100% em vez de estourar índice
        val m = StudioCentralRules.safeMix(6, StudioStems.Mix.unity(4))
        assertEquals(6, m.gains.size); assertEquals(6, m.mute.size); assertEquals(6, m.solo.size)
        assertEquals(0, StudioCentralRules.safeMix(0, null).gains.size)
        // partitura sem faixas: nenhum canal muda
        val g = StudioMixer.channelGains(emptyList(), meta())
        assertTrue(g.all { it == 1f })
        // linha do topo em pé: o título nunca some (≥ 56 dp), com ou sem a chave A/B, de 360 a 412 dp
        for (w in listOf(360, 393, 412)) for (ab in listOf(false, true)) {
            val room = StudioCentralRules.titleRoomDp(w, ab)
            assertTrue("$w dp, A/B=$ab: título com $room dp", room >= 56)
        }
    }

    @Test
    fun abSwitchRoutesStemOrSynthExclusively() {
        // v7.3 (auditoria, regra antes embutida no StudioTab): A = só o stem (synth mudo, VS pelos stems a 100%);
        // B = só a pista da TAB no synth (VS mudo); OFF = segue a chave SYNTH|VS|MISTO
        for (mode in StudioAudioMode.entries) {
            assertFalse(StudioAudioRules.synthEnabled(StudyTools.AbSide.STEM, mode))
            assertEquals(1f, StudioAudioRules.vsGain(StudyTools.AbSide.STEM, mode), 0f)
            assertTrue(StudioAudioRules.synthEnabled(StudyTools.AbSide.SYNTH, mode))
            assertEquals(0f, StudioAudioRules.vsGain(StudyTools.AbSide.SYNTH, mode), 0f)
            assertEquals(mode.usesSynth, StudioAudioRules.synthEnabled(StudyTools.AbSide.OFF, mode))
            assertEquals(if (mode.usesVs) 1f else 0f, StudioAudioRules.vsGain(StudyTools.AbSide.OFF, mode), 0f)
        }
    }

    @Test
    fun soundFontProgressNeverNaN() {
        // download sem Content-Length (total 0/−1) ou com bytes a mais não pode virar NaN/∞ na barra do Banco
        assertEquals(0f, SoundFontPacksState.fraction(10, 0), 0f)
        assertEquals(0f, SoundFontPacksState.fraction(10, -1), 0f)
        assertEquals(0.5f, SoundFontPacksState.fraction(50, 100), 1e-6f)
        assertEquals(1f, SoundFontPacksState.fraction(150, 100), 0f)
    }
}
