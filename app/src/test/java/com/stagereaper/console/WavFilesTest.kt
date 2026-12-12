package com.stagereaper.console

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** v7.1.9 — A2 (reparo de WAV órfão) e M2 (divisão em 2 GB), sem Android. */
class WavFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun le(f: File, at: Long): Long = RandomAccessFile(f, "r").use { r ->
        r.seek(at); val b = ByteArray(4); r.readFully(b)
        ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
    }

    /** Simula o app morto no meio da gravação: cabeçalho com tamanho 0 e áudio já no disco. */
    private fun orphan(name: String, dataBytes: Int, channels: Int = 2, dir: File = tmp.root): File {
        val f = File(dir, name)
        f.outputStream().use { o ->
            o.write(WavFiles.header(48000, channels, 0L))
            o.write(ByteArray(dataBytes) { (it % 251).toByte() })
        }
        return f
    }

    @Test
    fun orphanWithZeroSizeHeaderIsRepaired() {
        val f = orphan("StageRec_a.wav", 48000 * 4 + 3)   // + 3 bytes de quadro incompleto (queda no meio da escrita)
        assertEquals(WavFiles.Repair.REPAIRED, WavFiles.repair(f))
        val data = 48000L * 4
        assertEquals(data, le(f, 40))
        assertEquals(36 + data, le(f, 4))
        // segunda passada: nada a fazer, e o áudio não foi tocado
        assertEquals(WavFiles.Repair.OK, WavFiles.repair(f))
        val bytes = f.readBytes()
        assertEquals((0 % 251).toByte(), bytes[44])
        assertEquals((1000 % 251).toByte(), bytes[44 + 1000])
    }

    @Test
    fun emptyOrphanIsRemovedAndForeignWavIsLeftAlone() {
        val empty = orphan("StageRec_b.wav", 0)
        assertEquals(WavFiles.Repair.EMPTY_REMOVED, WavFiles.repair(empty))
        assertFalse(empty.exists())

        val foreign = tmp.newFile("outro.wav")
        val bytes = ByteArray(200) { 7 }.also { "RIFX".toByteArray().copyInto(it) }
        foreign.writeBytes(bytes)
        assertEquals(WavFiles.Repair.NOT_OURS, WavFiles.repair(foreign))
        assertArrayEquals(bytes, foreign.readBytes())

        val tiny = tmp.newFile("curto.wav").apply { writeBytes(ByteArray(10)) }
        assertEquals(WavFiles.Repair.NOT_OURS, WavFiles.repair(tiny))
        assertTrue(tiny.exists())
    }

    @Test
    fun repairAllCountsOnlyRepaired() {
        val dir = tmp.newFolder("recordings")
        orphan("x.wav", 4000, dir = dir)
        orphan("y.wav", 8000, dir = dir)
        File(dir, "nota.txt").writeText("não é wav")
        assertEquals(2, WavFiles.repairAll(dir))
        assertEquals(0, WavFiles.repairAll(dir))
    }

    @Test
    fun splitWriterOpensNextPartWithoutLosingSamples() {
        val dir = tmp.newFolder("split")
        // teto pequeno (1003 → 1000 bytes, múltiplo do quadro estéreo de 4 bytes) no lugar de 2 GB
        val w = WavSplitWriter(dir, "StageRec_t", 48000, 2, maxDataBytes = 1003)
        val src = ByteArray(2600) { (it % 127).toByte() }
        var off = 0
        for (chunk in listOf(300, 1100, 900, 300)) { w.write(src, off, chunk); off += chunk }
        w.close()
        assertEquals(listOf("StageRec_t.wav", "StageRec_t_parte2.wav", "StageRec_t_parte3.wav"), w.files.map { it.name })
        assertTrue(w.headerRepairPending.isEmpty())
        assertEquals(2600L, w.totalBytes)
        assertEquals(listOf(1000L, 1000L, 600L), w.files.map { le(it, 40) })
        w.files.forEach { assertEquals(36 + le(it, 40), le(it, 4)); assertEquals(WavFiles.Repair.OK, WavFiles.repair(it)) }
        // juntando as partes volta exatamente o áudio gravado
        val joined = w.files.flatMap { it.readBytes().drop(44) }.toByteArray()
        assertArrayEquals(src, joined)
    }

    @Test
    fun splitAtExactLimitLeavesNoEmptyPart() {
        val dir = tmp.newFolder("exact")
        val w = WavSplitWriter(dir, "r", 44100, 1, maxDataBytes = 500)
        w.write(ByteArray(500))
        w.close()
        assertEquals(listOf("r.wav"), w.files.map { it.name })
        assertEquals(1, dir.listFiles()!!.size)
        assertEquals(500L, le(w.files[0], 40))
    }

    @Test
    fun realLimitIsBelowTwoGiB() {
        assertTrue(WavFiles.MAX_DATA_BYTES + 36 < Int.MAX_VALUE.toLong())
        assertEquals(0L, WavFiles.MAX_DATA_BYTES % 4)
    }

    @Test
    fun edgeFaderRemovesStartAndStopClicksWithoutLosingSamples() {
        // v7.3 (auditoria): gravação começa/termina num valor qualquer da onda → clique; rampa de 5 ms só no arquivo
        val sr = 48000; val ch = 2
        val f = PcmEdgeFader(sr, ch)
        val out = ArrayList<Short>()
        var produced = 0
        repeat(10) {
            val block = ShortArray(512 * ch) { 20000 }      // DC alto: o pior caso de clique
            produced += block.size
            out.addAll(f.process(block, block.size).toList())
        }
        out.addAll(f.finish().toList())
        assertEquals(produced, out.size)                     // nenhuma amostra perdida nem duplicada
        assertEquals(0, out[0].toInt())                      // começa do zero
        assertEquals(0, out[out.size - 1].toInt())          // termina no zero
        assertEquals(out[0], out[1])                         // L e R juntos (quadro inteiro)
        val ramp = sr * 5 / 1000
        for (k in 1 until ramp) assertTrue(out[k * ch] >= out[(k - 1) * ch])   // sobe sem degrau
        assertEquals(20000, out[ramp * ch + 10].toInt())     // depois da rampa o sinal é o original
        assertEquals("Latência USB", avLatencyLabel(AvRoute.USB))
        assertEquals("Latência Mic", avLatencyLabel(AvRoute.INTERNAL))
    }
}
