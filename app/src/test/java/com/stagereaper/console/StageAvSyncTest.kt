package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.3 (Aba Vídeo): sincronia áudio/vídeo do MP4 — núcleo puro. */
class StageAvSyncTest {
    private val ms = 1_000_000L
    private val sr = 48_000

    // ---------------- relógio ----------------

    @Test
    fun cameraBaseIsDetectedByProximityNotByWhatTheHalSays() {
        val mono = 50_000 * ms               // 50 s de uptime
        val boot = mono + 3_600_000 * ms     // aparelho dormiu 1 h
        // Quadro em BOOTTIME (40 ms atrás) declarado como UNKNOWN pela câmera: tem que ser BOOTTIME
        assertEquals(AvClock.CameraBase.BOOTTIME, AvClock.detectCameraBase(boot - 40 * ms, mono, boot, halSaysRealtime = false))
        // Quadro em MONOTONIC declarado como REALTIME: tem que ser MONOTONIC
        assertEquals(AvClock.CameraBase.MONOTONIC, AvClock.detectCameraBase(mono - 40 * ms, mono, boot, halSaysRealtime = true))
        // Aparelho que nunca dormiu: relógios iguais, a declaração desempata
        assertEquals(AvClock.CameraBase.BOOTTIME, AvClock.detectCameraBase(mono - 40 * ms, mono, mono + ms, halSaysRealtime = true))
    }

    @Test
    fun bootTimeConvertsToMonotonicExactly() {
        val gap = 3_600_000 * ms
        assertEquals(10 * ms, AvClock.cameraToMonoNs(10 * ms + gap, AvClock.CameraBase.BOOTTIME, gap))
        assertEquals(10 * ms, AvClock.cameraToMonoNs(10 * ms, AvClock.CameraBase.MONOTONIC, gap))
    }

    @Test
    fun videoStartUsesSensorTimeAndFrameCenter() {
        val arrival = 100_000 * ms
        val boot = arrival + 7_200_000 * ms
        // Sensor em BOOTTIME, capturado 90 ms antes de sair do encoder; centro do quadro +12 ms
        val v = AvAligner.pickVideoStart(boot - 90 * ms, arrival, boot, true, 16_666_667L, 12 * ms)
        assertTrue(v.trusted)
        assertEquals(arrival - 90 * ms + 12 * ms, v.ns)
        // PTS sem relação com os relógios (encoder recarimbou): estimativa pela chegada, não confiável
        val bad = AvAligner.pickVideoStart(123L, arrival, boot, true, 33_333_333L, 0L)
        assertFalse(bad.trusted)
        assertEquals(arrival - 2 * 33_333_333L, bad.ns)
    }

    @Test
    fun audioStartRejectsImpossibleTimestamps() {
        val upper = 200_000 * ms
        // Entrada: ADC 15 ms antes da chegada = válido
        assertTrue(AvAligner.pickAudioStart(upper - 15 * ms, upper, true, 10 * ms, 20 * ms).trusted)
        // Entrada: ADC "depois" da chegada (posição em outra base) = rejeitado → chegada − latência
        val late = AvAligner.pickAudioStart(upper + 50 * ms, upper, true, 10 * ms, 20 * ms)
        assertFalse(late.trusted)
        assertEquals(upper - 10 * ms, late.ns)
        // Entrada: 2 s antes (contador de quadros reiniciado) = rejeitado
        assertFalse(AvAligner.pickAudioStart(upper - 2_000 * ms, upper, true, 10 * ms, 20 * ms).trusted)
        // Sem timestamp nenhum
        assertFalse(AvAligner.pickAudioStart(-1L, upper, true, 10 * ms, 20 * ms).trusted)
        // Saída (só VS/Click): o DAC toca depois de gerar → +30 ms válido; −100 ms não
        assertTrue(AvAligner.pickAudioStart(upper + 30 * ms, upper, false, 10 * ms, 20 * ms).trusted)
        val out = AvAligner.pickAudioStart(upper - 100 * ms, upper, false, 10 * ms, 20 * ms)
        assertFalse(out.trusted)
        assertEquals(upper + 20 * ms, out.ns)
    }

    // ---------------- decisão (t = 0 no 1º quadro) ----------------

    @Test
    fun audioBeforeFirstFrameIsDropped() {
        val v = AvStart(1_000 * ms, true, "v")
        val a = AvStart(1_000 * ms - 250 * ms, true, "a")   // áudio começou 250 ms antes da imagem
        val d = AvAligner.decide(v, a, trimMs = 0, sampleRate = sr, trimmedFrames = 0)
        assertEquals(12_000L, d.dropFrames)
        assertEquals(0L, d.delayFrames)
        assertEquals(250.0, d.skewMs, 1e-9)
    }

    @Test
    fun audioAfterFirstFrameIsDelayedNeverAdvanced() {
        val v = AvStart(1_000 * ms, true, "v")
        val a = AvStart(1_000 * ms + 40 * ms, true, "a")    // áudio começou 40 ms depois
        val d = AvAligner.decide(v, a, 0, sr, 0)
        assertEquals(0L, d.dropFrames)
        assertEquals(1_920L, d.delayFrames)
    }

    @Test
    fun positiveTrimDelaysSoundAndNegativeAdvances() {
        val v = AvStart(1_000 * ms, true, "v")
        val a = AvStart(1_000 * ms - 100 * ms, true, "a")
        assertEquals(4_800L - 2_400L, AvAligner.decide(v, a, +50, sr, 0).dropFrames)   // +50 ms: descarta menos
        assertEquals(4_800L + 2_400L, AvAligner.decide(v, a, -50, sr, 0).dropFrames)   // −50 ms: descarta mais
        val big = AvAligner.decide(v, a, +250, sr, 0)                                   // passa do zero: vira atraso
        assertEquals(0L, big.dropFrames)
        assertEquals(7_200L, big.delayFrames)
    }

    @Test
    fun queueTrimIsDiscountedAndDelayIsCapped() {
        val v = AvStart(10_000 * ms, true, "v")
        val a = AvStart(10_000 * ms - 7_000 * ms, true, "a")  // câmera abriu 7 s depois: fila já cortou 1 s
        assertEquals(6L * sr, AvAligner.decide(v, a, 0, sr, trimmedFrames = 1L * sr).dropFrames)
        val far = AvAligner.decide(AvStart(0, true, "v"), AvStart(9_000 * ms, true, "a"), 0, sr, 0)
        assertEquals(AvAligner.MAX_DELAY_MS * sr / 1000, far.delayFrames)
    }

    // ---------------- feeder: descarte, atraso, quadros inteiros ----------------

    private fun ramp(from: Int, frames: Int, ch: Int): ShortArray =
        ShortArray(frames * ch) { i -> (from + i / ch).toShort() }

    @Test
    fun feederDropsEverythingBeforeTheFirstVideoFrame() {
        val out = ArrayList<Short>()
        val f = AvAudioFeeder(sr, 2) { d, n -> for (i in 0 until n) out.add(d[i]) }
        f.push(ramp(0, 1000, 2), 2000)          // chega antes do 1º quadro: fica na fila
        assertTrue(out.isEmpty())
        f.decide(AvAnchor(0, 0, 0, dropFrames = 600, delayFrames = 0, clockTrusted = false), driftEnabled = false)
        f.push(ramp(1000, 500, 2), 1000)
        assertEquals(900 * 2, out.size)
        assertEquals(600.toShort(), out[0])     // 1º quadro entregue = quadro 600 (os 600 anteriores descartados)
        assertEquals(600.toShort(), out[1])
        assertEquals(900L, f.outputFrames)
    }

    @Test
    fun feederDelayLinePrependsExactSilence() {
        val out = ArrayList<Short>()
        val f = AvAudioFeeder(sr, 1) { d, n -> for (i in 0 until n) out.add(d[i]) }
        f.decide(AvAnchor(0, 0, 0, dropFrames = 0, delayFrames = 3, clockTrusted = false), false)
        f.push(shortArrayOf(1, 2, 3, 4, 5), 5)
        assertEquals(listOf<Short>(0, 0, 0, 1, 2), out)
    }

    @Test
    fun feederNeverSplitsAStereoFrame() {
        val out = ArrayList<Short>()
        val f = AvAudioFeeder(sr, 2) { d, n -> for (i in 0 until n) out.add(d[i]) }
        f.decide(AvAnchor(0, 0, 0, 0, 0, false), false)
        f.push(shortArrayOf(10, 11, 20), 3)     // meio quadro sobra
        assertEquals(listOf<Short>(10, 11), out)
        f.push(shortArrayOf(21, 30, 31), 3)
        assertEquals(listOf<Short>(10, 11, 20, 21, 30, 31), out)
    }

    @Test
    fun pcmDelayLineIsARingBufferDelay() {
        val d = PcmDelayLine(delayFrames = 2, channels = 2)
        val a = shortArrayOf(1, -1, 2, -2, 3, -3)
        d.process(a, a.size)
        assertEquals(listOf<Short>(0, 0, 0, 0, 1, -1), a.toList())
        val b = shortArrayOf(4, -4)
        d.process(b, b.size)
        assertEquals(listOf<Short>(2, -2), b.toList())
    }

    // ---------------- deriva ----------------

    @Test
    fun driftCorrectorFollowsASlowInterfaceClock() {
        val c = AvDriftCorrector(sr)
        var net = 0
        // Interface 150 ppm mais lenta que o celular por 10 min, checada a cada 100 ms com ±0,5 ms de jitter
        val rnd = java.util.Random(3)
        for (k in 0..6000) {
            val ideal = k * 0.1 * sr * 150e-6 + rnd.nextGaussian() * 24.0
            net += c.update(ideal - net)
        }
        val expected = 600.0 * sr * 150e-6       // 4 320 quadros = 90 ms
        // segue a deriva: erro final dentro da zona morta (2 ms = 96 quadros) + atraso do filtro + jitter da base
        assertEquals(expected, net.toDouble(), 200.0)
    }

    @Test
    fun driftCorrectorIgnoresJitterAndFixesSustainedJumps() {
        val c = AvDriftCorrector(sr)
        var net = 0
        val rnd = java.util.Random(5)
        repeat(3000) { net += c.update(rnd.nextGaussian() * 30.0 - net) }
        assertTrue("jitter puro não pode mexer mais que a zona morta: $net", kotlin.math.abs(net) <= 96)
        // 512 quadros perdidos no anel (dreno atrasado): corrigidos de uma vez depois de 3 leituras
        var jumpFix = 0
        repeat(5) { jumpFix += c.update(2_500.0 - net - jumpFix) }
        assertTrue("salto corrigido: $jumpFix", kotlin.math.abs(jumpFix - (2_500 - net)) <= 100)
    }

    @Test
    fun feederInsertsFramesWhenTheHardwareClockSaysAudioIsShort() {
        val out = ArrayList<Short>()
        val f = AvAudioFeeder(sr, 1) { d, n -> for (i in 0 until n) out.add(d[i]) }
        f.decide(AvAnchor(v0Ns = 0, a0Ns = 0, trimFrames = 0, dropFrames = 0, delayFrames = 0, clockTrusted = true), true)
        f.push(ShortArray(4800) { 1 }, 4800)
        f.onClock(4799, (4799L * 1_000_000_000L) / sr)          // base
        // 4 800 quadros depois o relógio diz que se passaram 4 800 + 2 400 (50 ms perdidos): sustenta 3 leituras
        repeat(3) { f.onClock(9_599, ((9_599L + 2_400L) * 1_000_000_000L) / sr) }
        f.push(ShortArray(4800) { 2 }, 4800)
        assertEquals(4800 + 4800 + 2400, out.size)
        assertEquals(2400L, f.correctionFrames)
    }

    // ---------------- PTS monotônico ----------------

    @Test
    fun ptsGuardIsStrictlyIncreasing() {
        val g = MonotonicPts()
        assertEquals(0L, g.next(0))
        assertEquals(1L, g.next(0))        // duplicado → +1
        assertEquals(2L, g.next(-5))       // voltou → +1
        assertEquals(100L, g.next(100))
        assertEquals(101L, g.next(99))
        g.reset()
        assertEquals(0L, g.next(-3))       // nunca negativo
    }

    // ---------------- ajuste salvo por entrada e FPS ----------------

    @Test
    fun syncTrimIsStoredPerInputAndPerFps() {
        val keys = setOf(
            AvSyncPrefs.key(AvRoute.INTERNAL, 30), AvSyncPrefs.key(AvRoute.INTERNAL, 60),
            AvSyncPrefs.key(AvRoute.USB, 30), AvSyncPrefs.key(AvRoute.USB, 60)
        )
        assertEquals(4, keys.size)
        assertEquals(AvSyncPrefs.key(AvRoute.USB, 60), AvSyncPrefs.key(AvRoute.USB, 50))
        assertEquals(AvSyncPrefs.key(AvRoute.USB, 30), AvSyncPrefs.key(AvRoute.USB, 24))
        assertNotEquals(AvSyncPrefs.key(AvRoute.USB, 30), AvSyncPrefs.key(AvRoute.INTERNAL, 30))
        assertEquals(250, AvSyncPrefs.clamp(999))
        assertEquals(-250, AvSyncPrefs.clamp(-999))
        for (r in AvRoute.entries) for (fps in listOf(30, 60)) assertEquals(0, AvSyncPrefs.defaultMs(r, fps))
        assertEquals("+12 ms", avMsLabel(12))
        assertEquals("-7 ms", avMsLabel(-7))
    }

    @Test
    fun streamRestartIsRebasedNotCorrected() {
        // v7.3 (auditoria): USB desplugada/plugada no meio da gravação → o motor reabre os streams e o contador de
        // quadros recomeça; o relógio "salta" segundos. Isso não pode virar segundos de áudio inseridos/removidos.
        val c = AvDriftCorrector(sr)
        var net = 0
        repeat(50) { net += c.update(0.0 - net) }
        repeat(10) { net += c.update(-3.7 * sr - net) }      // salto de −3,7 s: reancora
        assertEquals(0, net)
        repeat(200) { net += c.update(-3.7 * sr - net) }     // segue estável na base nova
        assertEquals(0, net)
    }
}
