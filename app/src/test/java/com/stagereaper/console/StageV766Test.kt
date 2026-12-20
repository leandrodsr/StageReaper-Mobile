package com.stagereaper.console

import com.stagereaper.console.StudioMuScriptorStore.Variant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * v7.6.6 (sintético + números da bancada; nenhum áudio protegido): orçamento de RAM realista do MuScriptor, linha
 * diagnóstica dos instrumentos, threads com a tela apagada, derivados carimbados e limpeza de sobras.
 */
class StageV766Test {
    private val gb = 1_073_741_824.0
    private fun mem(avail: Double, threshold: Double = 0.0) =
        MuBudget.Mem((avail * gb).toLong(), (threshold * gb).toLong(), (11.2 * gb).toLong())

    // ------------------------------------------------------------------ RAM

    @Test
    fun mediumRunsWithTheMemoryTheS25Had() {
        // When the Lights Are Down no S25: 1,8 GB livres → antes "1.8 GB < 1.8 GB" (exigia 1,85 GB); agora ~1,47 GB
        // V7.5 (S25 F9): pesos ×1,25 (medido ~1,0×) + KV no teto: 0,75 GB (antes ×2 = 0,97 GB)
        assertEquals(0.748, MuBudget.estimateBytes(Variant.MEDIUM) / gb, 0.005)
        assertTrue(MuBudget.fits(Variant.MEDIUM, mem(1.78)))
        assertEquals("folga mínima de 512 MB", 0.5, MuBudget.headroomBytes(0L) / gb, 1e-9)
        // limite de memória baixa do Android maior que o mínimo vira a folga
        assertEquals(0.9, MuBudget.headroomBytes((0.9 * gb).toLong()) / gb, 1e-6)
        assertFalse(MuBudget.fits(Variant.MEDIUM, mem(1.60, threshold = 0.9)))
        assertTrue(MuBudget.fits(Variant.MEDIUM, mem(1.70, threshold = 0.9)))
    }

    @Test
    fun ramIsReadThreeTimesBeforeGivingUpAndReportedWithTwoDecimals() = runBlocking {
        val reads = ArrayDeque(listOf(1.00, 1.15, 1.60))
        var pauses = 0
        val log = ArrayList<String>()
        val used = MuBudget.runChain(listOf(Variant.MEDIUM), mem = { mem(reads.removeFirst()) }, log = { log.add(it) },
            pause = { pauses++ }) { }
        assertEquals("3ª leitura (1,60 GB) coube", Variant.MEDIUM, used)
        assertEquals(2, pauses)
        assertTrue(log.single(), log.single().contains("RAM livre 1.60 GB ≥ 1.25 GB"))
        assertTrue(log.single().contains("3 leituras"))
        assertTrue(log.single().contains("RAM total 11.20 GB"))

        val low = ArrayList<String>()
        var tries = 0
        val none = MuBudget.runChain(listOf(Variant.MEDIUM), mem = { tries++; mem(1.10) }, log = { low.add(it) }, pause = {}) { }
        assertNull(none)
        assertEquals(MuBudget.READS, tries)
        assertTrue(low.single().contains("RAM livre 1.10 GB < 1.25 GB"))
        assertTrue(low.single().contains("pulado, tentando Basic Pitch"))
    }

    // ------------------------------------------------------------------ MuScriptor: sem corte + diagnóstico

    @Test
    fun programSummaryShowsWhatMuScriptorHeard() {
        // Abandoned na bancada (medium, decodificação do app): baixo/guitarra/voz só depois de 180 s (73% da música) —
        // o corte da v7.6.5 (metade da música) teria jogado tudo isso fora; ele saiu na v7.6.6
        val notes = ArrayList<MuNote>()
        repeat(1494) { notes.add(MuNote(0, 60, it * 0.1, it * 0.1 + 0.2)) }
        repeat(198) { notes.add(MuNote(MuVocab.DRUM_PROGRAM, 36, 65.0 + it, 65.1 + it)) }
        repeat(141) { notes.add(MuNote(52, 64, 192.0 + it * 0.2, 192.1 + it * 0.2)) }
        repeat(114) { notes.add(MuNote(29, 52, 191.4 + it * 0.2, 191.5 + it * 0.2)) }
        repeat(102) { notes.add(MuNote(33, 40, 180.0 + it * 0.3, 180.2 + it * 0.3)) }
        assertEquals("MuScriptor ouviu: piano 1494 · bateria 198 · voz 141 · guitarra 114 · baixo 102.", MuPost.programSummary(notes))
        assertEquals("MuScriptor ouviu: nenhuma nota.", MuPost.programSummary(emptyList()))
        assertEquals("órgão", MuPost.family(19))
        assertEquals("synth pad", MuPost.family(90))
        assertEquals("naipe de cordas", MuPost.family(48))
        // as notas tardias continuam mapeadas para as pistas pedidas (e dentro da extensão)
        assertEquals(StudioTranscriber.Part.BASS, StudioMuScriptor.partOf(33, true))
        assertTrue(MuPost.inRange(StudioTranscriber.Part.BASS, 40))
        assertEquals(StudioTranscriber.Part.GUITAR, StudioMuScriptor.partOf(29, true))
        assertEquals(StudioTranscriber.Part.VOCALS, StudioMuScriptor.partOf(52, true))
    }

    @Test
    fun screenOffKeepsSixThreadsUnlessHot() {
        val g = MuThreads.Governor()
        val bg = { t: Double? -> g.update(MuThreads.Reading(t, true)) }
        assertEquals(MuThreads.Level.WARM, bg(35.0))
        assertEquals(MuThreads.Level.WARM, bg(null))
        assertEquals(6 to false, MuThreads.plan(MuThreads.Level.WARM, 8, 8))
        assertEquals("corte térmico mantido", MuThreads.Level.HOT, bg(46.0))
        assertEquals(4 to false, MuThreads.plan(MuThreads.Level.HOT, 8, 8))
        assertEquals(MuThreads.Level.HOT, bg(45.6))
        assertEquals(MuThreads.Level.WARM, bg(45.0))
    }

    // ------------------------------------------------------------------ derivados carimbados

    @Test
    fun derivedFilesFollowTheirSourceAndAreWrittenAtomically() {
        val work = Files.createTempDirectory("tx").toFile()
        try {
            val vs = File(work, "vs.pcm").apply { writeBytes(ByteArray(4000)) }
            File(work, "vs22.f32").writeBytes(ByteArray(8))                      // legado sem carimbo
            File(work, "vs22_1_2.f32").writeBytes(ByteArray(8))                  // outro VS
            File(work, "vs22_9_9.f32.tmp").writeBytes(ByteArray(8))              // gravação interrompida
            File(work, "mid.f32").writeBytes(ByteArray(8))                       // outro derivado: intocado
            val target = TxDerived.vs22(work, vs.absolutePath)
            var writes = 0
            assertTrue(TxDerived.ensure(target) { path -> writes++; File(path).writeBytes(ByteArray(16)); true })
            assertEquals(1, writes)
            assertEquals(setOf("vs.pcm", "mid.f32", target.name), work.list()!!.toSet())
            // reaproveita o carimbado
            assertTrue(TxDerived.ensure(target) { writes++; true })
            assertEquals(1, writes)
            // VS trocado → carimbo novo → regrava e apaga o antigo
            vs.writeBytes(ByteArray(8000))
            val next = TxDerived.vs22(work, vs.absolutePath)
            assertFalse(next.name == target.name)
            assertTrue(TxDerived.ensure(next) { path -> File(path).writeBytes(ByteArray(16)); true })
            assertFalse(target.exists())
            // falha na escrita: nada fica (nem .tmp)
            vs.writeBytes(ByteArray(12000))
            val broken = TxDerived.vs22(work, vs.absolutePath)
            assertFalse(TxDerived.ensure(broken) { path -> File(path).writeBytes(ByteArray(3)); false })
            assertFalse(broken.exists())
            assertTrue(work.list()!!.none { it.endsWith(".tmp") })
            // HPSS carimbado pelo stem
            val stem = File(work, "guitar.f32").apply { writeBytes(ByteArray(64)) }
            val h = TxDerived.harm(work, stem.absolutePath)
            assertTrue(h.name.startsWith("guitar_harm_64_"))
            assertTrue(TxDerived.isStale("guitar_harm.f32", h.name))
            assertFalse(TxDerived.isStale("bass_harm_64_1.f32", h.name))
        } finally {
            work.deleteRecursively()
        }
    }

    // ------------------------------------------------------------------ sobras e motivos dos stems

    @Test
    fun orphansAndStemReasons() {
        assertTrue(StemsPublish.isOrphan("stems_staging", isDirectory = true, inStemsRoot = false))
        assertTrue(StemsPublish.isOrphan("stems_staging.noroom", isDirectory = false, inStemsRoot = false))
        assertTrue(StemsPublish.isOrphan("vs22_1_2.f32.tmp", isDirectory = false, inStemsRoot = false))
        assertFalse(StemsPublish.isOrphan("neural_hd", isDirectory = true, inStemsRoot = false))
        assertFalse(StemsPublish.isOrphan("vs22_1_2.f32", isDirectory = false, inStemsRoot = false))
        assertTrue(StemsPublish.isOrphan("song1.part", isDirectory = true, inStemsRoot = true))
        assertFalse(StemsPublish.isOrphan("song1", isDirectory = true, inStemsRoot = true))
        assertTrue(StemsPublish.why(StemsPublish.Why.REUSED).contains("reaproveitou a separação"))
        assertTrue(StemsPublish.why(StemsPublish.Why.NO_ROOM, need = (1.5 * gb).toLong()).contains("1.5 GB"))
        assertTrue(StemsPublish.why(StemsPublish.Why.PUBLISHED, 6).startsWith("Stems de reprodução: 6 prontos"))
        assertEquals(StemsPublish.needBytes(1000, 6) - 12_000, 300L * 1024 * 1024)
    }
}
