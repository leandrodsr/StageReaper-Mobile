package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.Part
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * v7.6.7: MuScriptor em CPU fp32, mapeamento conferido com o MIDI do site oficial do MuScriptor para *Abandoned* (só
 * estatísticas por faixa entram aqui — o MIDI não vai para o repositório) e isolamento entre músicas no Estúdio.
 */
class StageV767Test {

    /** Faixas do `06 - Abandoned.mid` oficial: programa GM, notas, extensão (menor/maior nota). */
    private data class RefTrack(val name: String, val program: Int, val notes: Int, val lo: Int, val hi: Int, val part: Part)

    private val reference = listOf(
        RefTrack("electric piano", 2, 1185, 34, 84, Part.KEYS),
        RefTrack("voice", 52, 414, 34, 74, Part.VOCALS),
        RefTrack("distorted electric guitar", 29, 389, 36, 84, Part.GUITAR),
        RefTrack("drums", MuVocab.DRUM_PROGRAM, 413, 36, 57, Part.DRUMS),
        RefTrack("electric bass", 33, 186, 24, 47, Part.BASS)
    )

    @Test
    fun everyTrackOfTheOfficialMidiLandsOnItsPartWithinRange() {
        for (t in reference) {
            for (hasVoice in listOf(true, false)) {
                assertEquals("${t.name} (voz=$hasVoice)", t.part, StudioMuScriptor.partOf(t.program, hasVoice))
            }
            // nenhuma nota descartada pela extensão (v7.6.7: voz desce até 34, como no MIDI oficial)
            assertTrue("${t.name} grave", MuPost.inRange(t.part, t.lo))
            assertTrue("${t.name} agudo", MuPost.inRange(t.part, t.hi))
        }
        assertEquals("2587 notas do site, nenhuma descartada", 2587, reference.sumOf { it.notes })
        val notes = reference.flatMap { t -> List(t.notes) { MuNote(t.program, t.lo, it.toDouble(), it + 0.5) } }
        assertEquals("MuScriptor ouviu: piano 1185 · voz 414 · bateria 413 · guitarra 389 · baixo 186.", MuPost.programSummary(notes))
    }

    @Test
    fun muScriptorDecoderAlwaysRunsOnPlainCpuFp32() {
        for (a in StudioAccel.entries) assertEquals("pedido $a", StudioAccel.CPU, MuAccel.lm(a))
    }

    // ------------------------------------------------------------------ isolamento entre músicas

    @Test
    fun studioOnlyTranscribesTheVsLinkedToTheSong() {
        assertNull(StudioVsGuard.block("vs-abandoned", "vs-abandoned"))
        assertNull("sem VS: nada a transcrever pelo separador", StudioVsGuard.block("vs-abandoned", null))
        assertTrue(StudioVsGuard.block("vs-kamelot", "vs-abandoned")!!.contains("não é o vinculado"))
        assertTrue(StudioVsGuard.block(null, "vs-abandoned")!!.contains("não está vinculado"))
        assertEquals("VS transcrito: When The Lights Are Down · 3:41 · pcm48k-crc32-v1:10631678:abc",
            StudioVsGuard.identity("When The Lights Are Down", 221.49, "pcm48k-crc32-v1:10631678:abc"))
        assertEquals("VS transcrito: nenhum (fonte sem VS).", StudioVsGuard.reportLine(null, null))
    }

    @Test
    fun cachesNeverCrossBetweenTwoDifferentVs() {
        val dir = Files.createTempDirectory("iso").toFile()
        try {
            val work = File(dir, "studio_tx/song").apply { mkdirs() }
            val a = File(dir, "vs_a.pcm").apply { writeBytes(ByteArray(4800) { 1 }) }
            val b = File(dir, "vs_b.pcm").apply { writeBytes(ByteArray(9600) { 2 }) }
            // entrada do MuScriptor: arquivo carimbado por VS; trocar o VS nunca relê o do outro
            val va = TxDerived.vs22(work, a.absolutePath)
            val vb = TxDerived.vs22(work, b.absolutePath)
            assertNotEquals(va.name, vb.name)
            assertTrue(TxDerived.ensure(va) { File(it).writeText("A"); true })
            var wroteB = false
            assertTrue(TxDerived.ensure(vb) { File(it).writeText("B"); wroteB = true; true })
            assertTrue("o VS B foi convertido, não reaproveitado do A", wroteB)
            assertEquals("B", vb.readText())
            assertFalse("o derivado do outro VS sai da pasta", va.exists())
            // cache bruto dos motores: chave = hash do PCM do VS
            val ka = TxRaw.keyOf(a, "{}", "mu=medium")
            val kb = TxRaw.keyOf(b, "{}", "mu=medium")
            assertNotEquals(ka, kb)
            assertEquals(ka, TxRaw.keyOf(a, "{}", "mu=medium"))
            // mesmo tamanho, conteúdo diferente: chave diferente
            val c = File(dir, "vs_c.pcm").apply { writeBytes(ByteArray(4800) { 3 }) }
            assertNotEquals(ka, TxRaw.keyOf(c, "{}", "mu=medium"))
            // impressão digital no topo do relatório distingue as duas faixas
            assertNotEquals(StudioVsGuard.reportLine("A", a.absolutePath), StudioVsGuard.reportLine("A", c.absolutePath))
        } finally {
            dir.deleteRecursively()
        }
    }
}
