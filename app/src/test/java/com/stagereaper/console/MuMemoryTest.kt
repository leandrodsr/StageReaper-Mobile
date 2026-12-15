package com.stagereaper.console

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.ByteBuffer
import com.stagereaper.console.StudioMuScriptorStore.Variant

/**
 * V6.8 — memória do MuScriptor: cache KV fora do heap Java (ciclo de vida, crescimento, sem vazamento), orçamento por
 * variante, ordem de queda (escolhida → medium → small → Basic Pitch), threads e estado do seletor.
 */
class MuMemoryTest {

    /** Memória de teste: mesma semântica do MuKvCache.h (calloc zerado, cópia por bloco), contando cada buffer vivo. */
    private class HeapMemory(private val failAboveBytes: Long = Long.MAX_VALUE) : MuKvMemory {
        val live = HashSet<Int>()
        var allocs = 0
        var frees = 0
        var liveBytes = 0L
        var peak = 0L
        private fun id(b: ByteBuffer) = System.identityHashCode(b.array())

        override fun alloc(bytes: Long): ByteBuffer? {
            if (bytes <= 0 || bytes > failAboveBytes) return null
            val b = ByteBuffer.allocate(bytes.toInt())
            live.add(id(b)); allocs++; liveBytes += bytes; peak = maxOf(peak, liveBytes)
            return b
        }

        override fun grow(old: ByteBuffer, blocks: Long, oldCap: Long, newCap: Long, keep: Long, rowBytes: Long): ByteBuffer? {
            if (keep > oldCap || keep > newCap) return null
            val nb = alloc(blocks * newCap * rowBytes) ?: return null
            for (b in 0 until blocks) System.arraycopy(old.array(), (b * oldCap * rowBytes).toInt(), nb.array(),
                (b * newCap * rowBytes).toInt(), (keep * rowBytes).toInt())
            return nb
        }

        override fun append(cache: ByteBuffer, src: ByteBuffer, blocks: Long, cap: Long, t: Long, s: Long, rowBytes: Long): Boolean {
            if (s + t > cap || cache.capacity() < blocks * cap * rowBytes || src.capacity() < blocks * t * rowBytes) return false
            for (b in 0 until blocks) System.arraycopy(src.array(), (b * t * rowBytes).toInt(), cache.array(),
                ((b * cap + s) * rowBytes).toInt(), (t * rowBytes).toInt())
            return true
        }

        override fun free(buf: ByteBuffer) {
            assertTrue("free de buffer que não está vivo (double free)", live.remove(id(buf)))
            frees++; liveBytes -= buf.capacity()
        }
    }

    /** Byte de teste para (bloco, posição): o que o "modelo" escreveu no kv_new daquela posição. */
    private fun mark(block: Int, pos: Int) = ((block * 31 + pos * 7) % 251 + 1).toByte()

    /** O "lm" escreve o kv_new das posições [from, from+rows) na saída nativa. */
    private fun fakeLm(kv: MuKvCache, rows: Int, from: Int) {
        val out = kv.output(rows)
        assertEquals(kv.bytesFor(rows), out.remaining().toLong())
        for (b in 0 until kv.blocks) for (r in 0 until rows) for (k in 0 until kv.rowBytes)
            out.put(((b * rows + r) * kv.rowBytes + k), mark(b, from + r))
    }

    /** Mesmo uso do StudioMuScriptor.chunk: prefixo, cache com +384 (aqui +[slack]), passos de 1 token, 1,5×. */
    private fun chunk(kv: MuKvCache, pre: Int, steps: Int, limit: Int, slack: Int, failAt: Int = -1) {
        try {
            kv.reset(1)
            fakeLm(kv, pre, 0)
            kv.reset(minOf(limit, pre + slack))
            kv.commit(pre, 0)
            var s = pre
            repeat(steps) { i ->
                if (i == failAt) throw CancellationException("cancelado no passo $i")
                kv.ensure(s + 1, limit, s)
                fakeLm(kv, 1, s)
                kv.commit(1, s)
                s += 1
            }
            // conteúdo íntegro depois de todos os crescimentos; o resto do cache continua zerado
            val c = kv.input()
            for (b in 0 until kv.blocks) for (p in 0 until kv.cap) {
                val v = c.get((b * kv.cap + p) * kv.rowBytes)
                assertEquals("bloco $b posição $p", if (p < s) mark(b, p) else 0.toByte(), v)
            }
        } finally {
            kv.releaseCache()
        }
    }

    @Test
    fun kvCacheGrowsKeepsDataAndZeroFill() {
        val mem = HeapMemory()
        MuKvCache(mem, layers = 2, heads = 3, headDim = 4).use { kv ->
            chunk(kv, pre = 20, steps = 200, limit = 20 + 1 + 200 + 1, slack = 8)
            assertEquals(0, kv.cap)
        }
        assertTrue("vazou ${mem.live.size} buffers", mem.live.isEmpty())
        assertEquals(mem.allocs, mem.frees)
        assertEquals(0L, mem.liveBytes)
    }

    @Test
    fun kvCacheRepeatedBlocksDoNotLeak() {
        val mem = HeapMemory()
        val kv = MuKvCache(mem, layers = 3, heads = 2, headDim = 8)
        var peakAfterFirst = 0L
        for (block in 0 until 300) {
            chunk(kv, pre = 30 + block % 7, steps = 40 + (block * 13) % 150, limit = 30 + 7 + 200, slack = 16)
            assertEquals("bloco $block: só a saída kv_new pode sobrar entre blocos", 1, mem.live.size)
            if (block == 0) peakAfterFirst = mem.peak
        }
        kv.close()
        kv.close()   // idempotente
        assertTrue(mem.live.isEmpty())
        assertEquals(mem.allocs, mem.frees)
        // memória constante entre blocos: o pico é o de UM bloco no pior caso (cache no teto + o antigo durante o
        // crescimento + saída do prefixo), não cresce com o número de blocos
        val perPos = 3L * 2 * 2 * 8 * 2
        val bound = perPos * (237 + 237 * 2 / 3 + 1 + 37)
        assertTrue("pico ${mem.peak} > $bound", mem.peak <= bound)
        assertTrue(peakAfterFirst > 0)
        println("V6.8 KV: 300 blocos, ${mem.allocs} alocações = ${mem.frees} liberações, pico ${mem.peak} B")
    }

    @Test
    fun kvCacheReleasedOnCancellationAndFailure() {
        val mem = HeapMemory()
        MuKvCache(mem, layers = 2, heads = 2, headDim = 4).use { kv ->
            try {
                chunk(kv, pre = 10, steps = 100, limit = 112, slack = 4, failAt = 37)
                fail("devia cancelar")
            } catch (_: CancellationException) {
            }
            assertEquals(0, kv.cap)
        }
        assertTrue(mem.live.isEmpty())

        // falta de memória no crescimento: erro claro, nada vaza (o close libera o que sobrou)
        val tight = HeapMemory(failAboveBytes = 2L * 2 * 2 * 40 * 8)
        val kv = MuKvCache(tight, layers = 2, heads = 2, headDim = 4)
        try {
            chunk(kv, pre = 10, steps = 100, limit = 112, slack = 4)
            fail("devia faltar memória")
        } catch (e: OutOfMemoryError) {
            assertTrue(e.message!!.contains("MuScriptor"))
        } finally {
            kv.close()
        }
        assertTrue(tight.live.isEmpty())
        assertEquals(tight.allocs, tight.frees)
    }

    @Test
    fun kvBudgetPerVariant() {
        // bytes por token do cache: L·2·H·Dh·2 (fp16)
        assertEquals(43_008L, MuBudget.kvBytesPerToken(MuBudget.dims(Variant.SMALL)))
        assertEquals(98_304L, MuBudget.kvBytesPerToken(MuBudget.dims(Variant.MEDIUM)))
        assertEquals(294_912L, MuBudget.kvBytesPerToken(MuBudget.dims(Variant.LARGE)))
        // o cache de 888 posições do large é exatamente o pedido que estourou no S25 (261.881.875 = isto + 19)
        assertEquals(261_881_875L - 19, MuBudget.kvBytesPerToken(MuBudget.dims(Variant.LARGE)) * 888)
        // dims coerentes com os pacotes publicados: emb.f16 = linhas × dim × 2 bytes (vocabulário 1393 + extras)
        for (v in Variant.entries) {
            val emb = v.assets.first { it.suffix == "emb.f16" }.bytes
            val rows = emb / 2 / MuBudget.dims(v).dim
            assertTrue("${v.name}: $rows linhas de embedding", rows in 1393L..1400L)
        }
        assertEquals(2505, MuBudget.limit())
        val gb = 1_073_741_824.0
        val need = Variant.entries.associateWith { MuBudget.requiredAvailBytes(it) / gb }
        println("V6.8 orçamento (RAM livre exigida): " + need.entries.joinToString { "${it.key.name} %.2f GB".format(java.util.Locale.US, it.value) })
        assertTrue(need[Variant.SMALL]!! < need[Variant.MEDIUM]!! && need[Variant.MEDIUM]!! < need[Variant.LARGE]!!)
        // v7.6.6: pesos ×2 (cópia do XNNPACK) + KV + folga mínima de 512 MB (o limite do Android, se maior)
        assertTrue(need[Variant.LARGE]!! in 4.1..4.3)
        assertTrue(need[Variant.MEDIUM]!! in 1.4..1.5)
        assertTrue(need[Variant.SMALL]!! in 0.8..0.9)
        fun mem(g: Double) = MuBudget.Mem((g * gb).toLong(), 0L, (12 * gb).toLong())
        assertFalse(MuBudget.fits(Variant.LARGE, mem(4.0)))
        assertTrue(MuBudget.fits(Variant.LARGE, mem(4.3)))
        assertTrue(MuBudget.fits(Variant.MEDIUM, mem(3.0)))
    }

    @Test
    fun fallbackOrder() {
        val all = Variant.entries
        assertEquals(listOf(Variant.LARGE, Variant.MEDIUM, Variant.SMALL), MuBudget.chain(Variant.LARGE, all))
        assertEquals(listOf(Variant.LARGE, Variant.SMALL), MuBudget.chain(Variant.LARGE, listOf(Variant.LARGE, Variant.SMALL)))
        assertEquals(listOf(Variant.MEDIUM, Variant.SMALL), MuBudget.chain(Variant.MEDIUM, all))
        assertEquals(listOf(Variant.SMALL), MuBudget.chain(Variant.SMALL, all))
    }

    private fun simulate(chain: List<Variant>, availGb: Double, failing: Set<Variant>): Triple<Variant?, List<Variant>, List<String>> = runBlocking {
        val tried = ArrayList<Variant>()
        val log = ArrayList<String>()
        val used = MuBudget.runChain(chain, mem = { MuBudget.Mem((availGb * 1_073_741_824.0).toLong(), 0L, 12L shl 30) },
            log = { log.add(it) }, pause = {}) { v ->
            tried.add(v)
            if (v in failing) throw OutOfMemoryError("Failed to allocate a 261881875 byte allocation")
        }
        Triple(used, tried, log)
    }

    @Test
    fun simulatedFallbackChain() {
        val chain = MuBudget.chain(Variant.LARGE, Variant.entries)
        // RAM de sobra, large roda
        simulate(chain, 6.0, emptySet()).let { (used, tried, _) ->
            assertEquals(Variant.LARGE, used); assertEquals(listOf(Variant.LARGE), tried)
            assertNull(MuBudget.alert(Variant.LARGE, used))
        }
        // large estoura (o caso do S25) → medium, aviso âmbar
        simulate(chain, 6.0, setOf(Variant.LARGE)).let { (used, tried, log) ->
            assertEquals(Variant.MEDIUM, used); assertEquals(listOf(Variant.LARGE, Variant.MEDIUM), tried)
            assertEquals(MuBudget.Alert.AMBER, MuBudget.alert(Variant.LARGE, used))
            assertTrue(log.single { "tentando" in it }.contains("tentando MuScriptor medium"))
        }
        // pouca RAM livre: large nem abre (pulado antes de carregar 1,4 GB), medium roda
        simulate(chain, 2.5, emptySet()).let { (used, tried, log) ->
            assertEquals(Variant.MEDIUM, used); assertEquals(listOf(Variant.MEDIUM), tried)
            assertTrue(log.single { "pulado" in it }.contains("RAM livre 2.50 GB < 4.22 GB"))
        }
        // só cabe o small
        simulate(chain, 1.2, emptySet()).let { (used, tried, _) ->
            assertEquals(Variant.SMALL, used); assertEquals(listOf(Variant.SMALL), tried)
            assertEquals(MuBudget.Alert.AMBER, MuBudget.alert(Variant.LARGE, used))
        }
        // nada cabe / tudo falha → Basic Pitch, aviso vermelho
        simulate(chain, 0.7, emptySet()).let { (used, tried, log) ->
            assertNull(used); assertTrue(tried.isEmpty()); assertEquals(3, log.size)
            assertEquals(MuBudget.Alert.RED, MuBudget.alert(Variant.LARGE, used))
            assertTrue(log.last().contains("tentando Basic Pitch"))
        }
        simulate(chain, 6.0, Variant.entries.toSet()).let { (used, tried, _) ->
            assertNull(used); assertEquals(chain, tried)
        }
        // Cancelar não vira queda de variante
        try {
            runBlocking { MuBudget.runChain(chain, { MuBudget.Mem(Long.MAX_VALUE / 2, 0L, Long.MAX_VALUE / 2) }, {}, {}) { throw CancellationException("cancelado") } }
            fail("cancelamento devia subir")
        } catch (_: CancellationException) {
        }
    }

    @Test
    fun alertTagsRoundTrip() {
        val a = StudioTranscriber.TxAlert.tag(MuBudget.Alert.AMBER, "desceu")
        val r = StudioTranscriber.TxAlert.tag(MuBudget.Alert.RED, "Basic Pitch")
        assertEquals(MuBudget.Alert.AMBER to "desceu", StudioTranscriber.TxAlert.parse(a))
        assertEquals(MuBudget.Alert.RED to "Basic Pitch", StudioTranscriber.TxAlert.parse(r))
        assertEquals(null to "linha comum", StudioTranscriber.TxAlert.parse("linha comum"))
    }

    @Test
    fun threadCandidatesAndCalibration() {
        assertEquals(listOf(4, 6, 8), MuThreads.candidates(8, PerfTier.ESTUDIO_HD))
        assertEquals(listOf(4, 6), MuThreads.candidates(6, PerfTier.ESTUDIO_HD))
        assertEquals(listOf(4), MuThreads.candidates(8, PerfTier.EQUILIBRADO))
        assertEquals(listOf(2), MuThreads.candidates(8, PerfTier.LEVE))
        assertEquals(listOf(2), MuThreads.candidates(2, PerfTier.ESTUDIO_HD))

        val c = MuThreads.Calibrator(listOf(4, 6, 8))
        assertEquals(4, c.current)
        assertEquals(6, c.record(200, 20_000))      // 4 → 100 ms/token
        assertEquals(6, c.record(10, 500))          // bloco quase mudo: não conta, repete o 6
        assertEquals(8, c.record(200, 13_000))      // 6 → 65 ms/token
        assertEquals(6, c.record(200, 14_000))      // 8 → 70 ms/token: o 6 vence
        assertTrue(c.done)
        assertArrayEquals(intArrayOf(4, 6, 8), c.measured.keys.toIntArray())
        assertEquals(6, c.record(500, 1))           // calibração fechada não muda mais

        // música esparsa: fecha em MAX_TRIES com o que mediu
        val sparse = MuThreads.Calibrator(listOf(4, 6, 8))
        sparse.record(100, 9_000)
        repeat(MuThreads.MAX_TRIES - 1) { sparse.record(5, 100) }
        assertTrue(sparse.done); assertEquals(4, sparse.chosen)
        assertTrue(MuThreads.Calibrator(listOf(2)).done)

    }

    @Test
    fun thermalGovernorPerBlockWithHysteresis() {
        val g = MuThreads.Governor()
        fun step(t: Double?, bg: Boolean = false) = g.update(MuThreads.Reading(t, bg))
        val F = MuThreads.Level.FULL; val W = MuThreads.Level.WARM; val H = MuThreads.Level.HOT
        // S25 sob carga: 41–44 °C. Até 43,4 fica tudo; 43,5 → 6 sem spin
        assertEquals(listOf(F, F, F, W, W), listOf(31.0, 41.0, 43.4, 43.5, 45.4).map { step(it) })
        // de 6 não volta a 8 em 43 °C (histerese): só abaixo de 42,5
        assertEquals(listOf(W, W, F), listOf(43.0, 42.5, 42.4).map { step(it) })
        // 46 °C → 4 sem spin; em 45,6 continua 4; abaixo de 45,5 sobe para 6; abaixo de 42,5 volta à melhor contagem
        assertEquals(listOf(H, H, W, W, F), listOf(46.0, 45.6, 45.4, 43.0, 42.0).map { step(it) })
        // v7.6.6: segundo plano (tela apagada) → 6, não 4; de volta ao primeiro plano frio → sobe de novo
        assertEquals(W, step(38.0, bg = true))
        assertEquals(F, step(38.0))
        assertEquals(W, step(43.0, bg = true))
        assertEquals(W, step(43.0))        // primeiro plano, morno: 6
        assertEquals(F, step(null))        // sem leitura de temperatura = frio
        assertEquals(46.0, g.maxTempC!!, 1e-9)
        // threads por faixa, limitadas ao aparelho/perfil
        assertEquals(8 to true, MuThreads.plan(F, 8, 8))
        assertEquals(6 to false, MuThreads.plan(W, 8, 8))
        assertEquals(4 to false, MuThreads.plan(H, 8, 8))
        assertEquals(4 to false, MuThreads.plan(W, 4, 4))   // Equilibrado: nunca acima de 4
        assertEquals(2 to false, MuThreads.plan(H, 2, 2))   // Leve
    }

    @Test
    fun selectorStatusPerCard() {
        assertEquals(StudioMuScriptorStore.Status.IN_USE, StudioMuScriptorStore.status(Variant.MEDIUM, true, Variant.MEDIUM))
        assertEquals(StudioMuScriptorStore.Status.DOWNLOADED, StudioMuScriptorStore.status(Variant.MEDIUM, true, Variant.LARGE))
        // a captura do S25: large escolhido mas não baixado não pode aparecer "Em uso"
        assertEquals(StudioMuScriptorStore.Status.NOT_DOWNLOADED, StudioMuScriptorStore.status(Variant.LARGE, false, Variant.LARGE))
        assertEquals(listOf("Em uso", "Baixada", "Não baixada"), StudioMuScriptorStore.Status.entries.map { it.label })
    }
}
