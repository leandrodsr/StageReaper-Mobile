package com.stagereaper.console

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import android.os.SystemClock
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

/**
 * v6.2 — MuScriptor (Kyutai × Mirelo; código MIT, pesos CC BY-NC 4.0) rodando no aparelho.
 *
 * Transformer só-decodificador: cada bloco de 5 s a 16 kHz vira log-mel (C++), o `cond.onnx` projeta para o prefixo
 * [503 × D] e o `lm.onnx` gera tokens MT3 de forma gulosa com cache KV em fp16 — o cache vive em memória NATIVA
 * (V6.8, [MuKvCache]; zero cópia para o ORT) e é DESCARTADO ao fim de cada bloco, então a memória não cresce com a música.
 * Entre blocos, as notas ainda soando são forçadas no prólogo de "tie" (prelude forcing do original), o que mantém
 * notas longas inteiras sem trocar de instrumento na emenda. Decodificação dos tokens: porte do OpenNoteTracker.
 */
object MuVocab {
    const val EOS = 1
    const val SHIFT0 = 3          // 1001 passos de 10 ms
    const val PITCH0 = 1004       // 128
    const val VELOCITY0 = 1132    // 2
    const val TIE = 1134
    const val PROGRAM0 = 1135     // 130
    const val DRUM0 = 1265        // 128
    const val SIZE = 1393
    const val DRUM_PROGRAM = 128
}

/** Nota decodificada: [program] = programa GM representante do grupo MT3 (128 = bateria, [pitch] = tecla GM). */
class MuNote(val program: Int, val pitch: Int, val start: Double, val end: Double) {
    val isDrum: Boolean get() = program == MuVocab.DRUM_PROGRAM
}

/** Porte do `OpenNoteTracker` (muscriptor/events.py, MIT): mesmas regras de prólogo, janela e re-ataque. */
class MuTracker(private val frameRate: Int = 100) {
    private val open = LinkedHashMap<Long, Double>()   // (programa, altura) → início
    private var seek = 0.0
    private var nextSeek: Double? = null
    private var startTick = 0
    private var tick = 0
    private var program: Int? = null
    private var velocity: Int? = null
    private var inPrologue = true
    private var skipRest = false
    private val tieSet = HashSet<Long>()
    private var chunkStarted = false
    val notes = ArrayList<MuNote>()

    private fun key(p: Int, k: Int): Long = p.toLong() * 256 + k
    private fun end(k: Long, time: Double) {
        val st = open.remove(k) ?: return
        notes.add(MuNote((k / 256).toInt(), (k % 256).toInt(), st, time))
    }
    private fun endAll(time: Double) { for (k in open.keys.toList()) end(k, time) }

    fun boundary(seekTime: Double, nextSeekTime: Double?) {
        if (chunkStarted && inPrologue) endAll(seek)
        seek = seekTime; nextSeek = nextSeekTime
        startTick = Math.round(seekTime * frameRate).toInt(); tick = startTick
        program = null; velocity = null; inPrologue = true; skipRest = false; tieSet.clear(); chunkStarted = true
    }

    fun feed(token: Int) {
        if (inPrologue) {
            when {
                token == MuVocab.TIE -> {
                    inPrologue = false; velocity = null
                    for (k in open.keys.filter { it !in tieSet }) end(k, seek)
                }
                token in MuVocab.SHIFT0 until MuVocab.PITCH0 -> { inPrologue = false; skipRest = true; endAll(seek) }
                token in MuVocab.PROGRAM0 until MuVocab.DRUM0 -> program = token - MuVocab.PROGRAM0
                token in MuVocab.PITCH0 until MuVocab.VELOCITY0 -> program?.let { tieSet.add(key(it, token - MuVocab.PITCH0)) }
            }
            return
        }
        if (skipRest) return
        when {
            token in MuVocab.SHIFT0 until MuVocab.PITCH0 -> { val v = token - MuVocab.SHIFT0; if (v > 0) tick = startTick + v }
            token in MuVocab.PROGRAM0 until MuVocab.DRUM0 -> program = token - MuVocab.PROGRAM0
            token in MuVocab.VELOCITY0 until MuVocab.TIE -> velocity = token - MuVocab.VELOCITY0
            token in MuVocab.DRUM0 until MuVocab.SIZE -> {
                val t = tick.toDouble() / frameRate
                if (nextSeek == null || t < nextSeek!!) notes.add(MuNote(MuVocab.DRUM_PROGRAM, token - MuVocab.DRUM0, t, t + 0.01))
            }
            token in MuVocab.PITCH0 until MuVocab.VELOCITY0 -> {
                val p = program ?: return
                val v = velocity ?: return
                val t = tick.toDouble() / frameRate
                if (nextSeek != null && t >= nextSeek!!) return
                val k = key(p, token - MuVocab.PITCH0)
                if (open.containsKey(k)) end(k, t)
                if (v > 0) open[k] = t
            }
        }
    }

    fun finish() {
        if (chunkStarted && inPrologue) { endAll(seek); return }
        for ((k, st) in open.entries.toList()) { open.remove(k); notes.add(MuNote((k / 256).toInt(), (k % 256).toInt(), st, st + 0.01)) }
    }

    /** Prólogo de "tie" para as notas abertas (ordenadas por programa, altura), como `tie_section_token_ids`. */
    fun tiePrompt(): IntArray {
        val out = ArrayList<Int>()
        var last: Int? = null
        for (k in open.keys.sorted()) {
            val p = (k / 256).toInt()
            if (p != last) { out.add(MuVocab.PROGRAM0 + p); last = p }
            out.add(MuVocab.PITCH0 + (k % 256).toInt())
        }
        out.add(MuVocab.TIE)
        return out.toIntArray()
    }
}

/**
 * v6.3 — regras puras em volta do MuScriptor (testadas na JVM).
 *
 * Bancada da v6.3 (3 recortes de 20 s: Kiss, Spring Yard Zone, A Vila; small e medium):
 *  • repetições da mesma nota vêm sempre com intervalo 0 (reataque explícito do modelo: 143/187 no Kiss, 425/446 em
 *    A Vila) — fundir "notas repetidas < 35 ms" apagaria a palhetada do riff, por isso NÃO existe fusão aqui;
 *  • micro-notas < 45 ms: 1–5 por recorte, quase todas notas de acorde — mantidas;
 *  • nenhuma nota fora da extensão da pista nos 3 recortes: [inRange] fica como proteção.
 */
object MuPost {
    /** Bloco de 5 s abaixo de −45 dBFS RMS: pula o transformer (as notas abertas terminam na emenda). */
    const val SILENCE_DB = -45.0
    /** RMS (dBFS) das [n] primeiras amostras (o último bloco vem completado com zeros, que não entram na conta). */
    fun rmsDb(x: FloatArray, n: Int = x.size): Double {
        val m = n.coerceIn(0, x.size)
        if (m == 0) return -200.0
        var e = 0.0
        for (i in 0 until m) e += x[i].toDouble() * x[i]
        return 10.0 * kotlin.math.log10(e / m + 1e-20)
    }

    fun isSilent(x: FloatArray, n: Int = x.size, floorDb: Double = SILENCE_DB): Boolean = rmsDb(x, n) < floorDb

    /** Extensão MIDI aceita por pista (guitarra com afinação até Drop C; baixo de 5 cordas; voz humana). */
    fun inRange(part: StudioTranscriber.Part, pitch: Int): Boolean = when (part) {
        StudioTranscriber.Part.GUITAR -> pitch in 36..91
        StudioTranscriber.Part.BASS -> pitch in 23..67
        StudioTranscriber.Part.VOCALS -> pitch in 36..88
        StudioTranscriber.Part.KEYS -> pitch in 21..108
        else -> true
    }
}

/**
 * V6.8 — memória do cache KV. No app é nativa ([Native]: calloc + NewDirectByteBuffer, fora do heap Java); nos testes
 * da JVM é uma implementação em heap que conta alocações para provar que nada vaza.
 */
interface MuKvMemory {
    /** Buffer ZERADO de [bytes] (null = sem memória). */
    fun alloc(bytes: Long): ByteBuffer?
    /** Novo buffer [blocks][newCap][row] com as [keep] primeiras posições de [old]; [old] continua vivo. */
    fun grow(old: ByteBuffer, blocks: Long, oldCap: Long, newCap: Long, keep: Long, rowBytes: Long): ByteBuffer?
    /** [src] = [blocks][t][row] → posições [s, s+t) de [cache] = [blocks][cap][row]. */
    fun append(cache: ByteBuffer, src: ByteBuffer, blocks: Long, cap: Long, t: Long, s: Long, rowBytes: Long): Boolean
    fun free(buf: ByteBuffer)

    object Native : MuKvMemory {
        override fun alloc(bytes: Long) = StudioTranscribeNative.directAlloc(bytes)
        override fun grow(old: ByteBuffer, blocks: Long, oldCap: Long, newCap: Long, keep: Long, rowBytes: Long) =
            StudioTranscribeNative.muKvGrow(old, blocks, oldCap, newCap, keep, rowBytes)
        override fun append(cache: ByteBuffer, src: ByteBuffer, blocks: Long, cap: Long, t: Long, s: Long, rowBytes: Long) =
            StudioTranscribeNative.muKvAppend(cache, src, blocks, cap, t, s, rowBytes)
        override fun free(buf: ByteBuffer) = StudioTranscribeNative.directFree(buf)
    }
}

/**
 * V6.8 — cache KV [L, 2, H, cap, Dh] fp16 + saída `kv_new` [L, 2, H, T, Dh] do lm.onnx, ambos fora do heap Java.
 *
 * Até a v6.7 o cache era `ByteBuffer.allocateDirect` (no Android: heap gerenciado, teto de 512 MB) e cada passo ainda
 * copiava o `kv_new` para o heap duas vezes (`getShortBuffer` + `ShortBuffer.allocate`). No large isso estourou no S25
 * (261.881.875 bytes = cache de 888 posições + 19 de cabeçalho) e a transcrição caía calada no Basic Pitch.
 * Agora o ORT escreve o `kv_new` direto no buffer nativo (saída "pinada") e o C++ copia para o cache.
 * Crescimento: 1,5× até o teto do bloco, com folga inicial de +384 posições (mantida). [close] é idempotente.
 */
class MuKvCache(private val mem: MuKvMemory, layers: Int, heads: Int, headDim: Int) : Closeable {
    val blocks = layers * 2 * heads
    val rowBytes = headDim * 2
    var cap = 0
        private set
    private var cache: ByteBuffer? = null
    private var scratch: ByteBuffer? = null
    private var closed = false
    var liveBytes = 0L
        private set
    var peakBytes = 0L
        private set

    fun bytesFor(rows: Int): Long = blocks.toLong() * rows * rowBytes

    private fun take(bytes: Long, what: String): ByteBuffer {
        val b = mem.alloc(bytes) ?: throw OutOfMemoryError("MuScriptor: sem memória nativa para $what (${bytes / 1_048_576} MB)")
        liveBytes += bytes; peakBytes = max(peakBytes, liveBytes)
        return b
    }

    private fun give(b: ByteBuffer) {
        liveBytes -= b.capacity().toLong(); mem.free(b)
    }

    /** Cache novo e ZERADO com [newCap] posições (o anterior é liberado antes). */
    fun reset(newCap: Int) {
        check(!closed) { "cache KV já fechado" }
        releaseCache()
        cache = take(bytesFor(newCap), "o cache KV")
        cap = newCap
    }

    /** Garante [need] posições: cresce 1,5× (até [limit]) copiando só as [filled] primeiras de cada bloco. */
    fun ensure(need: Int, limit: Int, filled: Int) {
        if (need <= cap) return
        val newCap = min(limit, max(need, cap + cap / 2))
        check(newCap >= need) { "cache KV: $need posições acima do teto $limit" }
        val old = cache ?: return reset(newCap)
        val bytes = bytesFor(newCap)
        val nb = mem.grow(old, blocks.toLong(), cap.toLong(), newCap.toLong(), filled.toLong(), rowBytes.toLong())
            ?: throw OutOfMemoryError("MuScriptor: sem memória nativa para crescer o cache KV (${bytes / 1_048_576} MB)")
        liveBytes += bytes; peakBytes = max(peakBytes, liveBytes)
        cache = nb; cap = newCap
        give(old)
    }

    /** Entrada `kv` [L, 2, H, cap, Dh] (vista do buffer inteiro, sem cópia). */
    fun input(): ByteBuffer = checkNotNull(cache) { "cache KV vazio" }.duplicate().also { it.clear() }

    /** Saída `kv_new` [L, 2, H, rows, Dh]: vista com o tamanho exato (o ORT confere o shape pelo buffer). */
    fun output(rows: Int): ByteBuffer {
        check(!closed) { "cache KV já fechado" }
        val need = bytesFor(rows)
        val cur = scratch
        // reaproveita; só realoca se faltar ou se sobrar muito (prefixo de ~505 linhas → passos de 1 linha)
        if (cur == null || cur.capacity() < need || cur.capacity() > need * 8) {
            if (cur != null) { scratch = null; give(cur) }
            scratch = take(need, "a saída kv_new")
        }
        return scratch!!.duplicate().also { it.clear(); it.limit(need.toInt()) }
    }

    /** Copia a última saída ([rows] linhas) para as posições [at, at+rows) do cache. */
    fun commit(rows: Int, at: Int) {
        val c = checkNotNull(cache) { "cache KV vazio" }
        val o = checkNotNull(scratch) { "saída kv_new vazia" }
        check(mem.append(c, o, blocks.toLong(), cap.toLong(), rows.toLong(), at.toLong(), rowBytes.toLong())) {
            "cache KV: cópia recusada (posição $at + $rows de $cap)"
        }
    }

    /** Fim do bloco: devolve o cache (a memória não cresce com a música). */
    fun releaseCache() {
        cache?.let { cache = null; cap = 0; give(it) }
    }

    fun releaseAll() {
        releaseCache()
        scratch?.let { scratch = null; give(it) }
    }

    override fun close() {
        if (closed) return
        closed = true
        releaseAll()
    }
}

/**
 * V6.8 — orçamento de memória e ordem de queda do MuScriptor (regras puras, testadas na JVM).
 *
 * Estimativa por variante = pesos (arquivos do pacote) + pico do cache KV num bloco (teto = prefixo 503 + 1 + 2000
 * tokens + 1, com o cache anterior ainda vivo durante o último crescimento). A variante só abre com RAM livre ≥ estimativa + 1,2 GB de folga
 * ([android.app.ActivityManager.MemoryInfo.availMem]); senão desce: escolhida → medium → small → Basic Pitch.
 */
object MuBudget {
    const val HEADROOM_BYTES = 1_200L * 1024 * 1024
    const val PREFIX_ROWS = 503
    const val MAX_GEN = 2000
    /** Prefixo + token inicial + prólogo de tie (notas presas na emenda). */
    const val PREFIX_OUT_ROWS = PREFIX_ROWS + 1 + 64

    class Dims(val layers: Int, val heads: Int, val headDim: Int, val dim: Int)

    fun dims(v: StudioMuScriptorStore.Variant): Dims = when (v) {
        StudioMuScriptorStore.Variant.SMALL -> Dims(14, 12, 64, 768)
        StudioMuScriptorStore.Variant.MEDIUM -> Dims(24, 16, 64, 1024)
        StudioMuScriptorStore.Variant.LARGE -> Dims(48, 24, 64, 1536)
    }

    fun kvBytesPerToken(d: Dims): Long = d.layers * 2L * d.heads * d.headDim * 2

    /** Teto de posições do cache num bloco (o mesmo `limit` do [StudioMuScriptor]). */
    fun limit(maxGen: Int = MAX_GEN): Int = PREFIX_ROWS + 1 + maxGen + 1

    /**
     * Pico do cache num bloco: o último crescimento 1,5× até o teto mantém o antigo (≥ 2/3 do teto) vivo durante a
     * cópia; na fase do prefixo o pico é menor (saída do prefixo + cache de prefixo + 384).
     */
    fun kvPeakBytes(v: StudioMuScriptorStore.Variant): Long {
        val l = limit()
        return kvBytesPerToken(dims(v)) * max(l + (2 * l + 2) / 3, PREFIX_OUT_ROWS + PREFIX_OUT_ROWS + 384)
    }

    fun estimateBytes(v: StudioMuScriptorStore.Variant): Long = v.bytes + kvPeakBytes(v)

    fun requiredAvailBytes(v: StudioMuScriptorStore.Variant): Long = estimateBytes(v) + HEADROOM_BYTES

    fun fits(v: StudioMuScriptorStore.Variant, availBytes: Long): Boolean = availBytes >= requiredAvailBytes(v)

    /** Ordem de tentativa: a escolhida e depois só as MENORES já baixadas (medium → small). */
    fun chain(chosen: StudioMuScriptorStore.Variant, installed: Collection<StudioMuScriptorStore.Variant>): List<StudioMuScriptorStore.Variant> =
        listOf(chosen) + listOf(StudioMuScriptorStore.Variant.MEDIUM, StudioMuScriptorStore.Variant.SMALL)
            .filter { it.ordinal < chosen.ordinal && it in installed }

    private fun gb(b: Long) = String.format(java.util.Locale.US, "%.1f GB", b / 1_073_741_824.0)

    /**
     * Percorre [chain]: pula a variante sem RAM livre suficiente ([avail] lido na hora, depois que a anterior fechou)
     * e desce para a próxima se [attempt] falhar (OOM, modelo ilegível…). Cancelamento sobe. null = nenhuma rodou.
     */
    suspend fun runChain(
        chain: List<StudioMuScriptorStore.Variant>, avail: () -> Long, log: (String) -> Unit,
        attempt: suspend (StudioMuScriptorStore.Variant) -> Unit
    ): StudioMuScriptorStore.Variant? {
        for ((i, v) in chain.withIndex()) {
            val next = chain.getOrNull(i + 1)?.label ?: "Basic Pitch"
            val free = avail()
            if (!fits(v, free)) {
                log("${v.label}: RAM livre ${gb(free)} < ${gb(requiredAvailBytes(v))} (pesos + cache KV + folga de 1,2 GB) — pulado, tentando $next.")
                continue
            }
            try {
                attempt(v)
                return v
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                log("${v.label} falhou (${e.message ?: e.javaClass.simpleName}) — tentando $next.")
            }
        }
        return null
    }

    enum class Alert { AMBER, RED }

    /** Aviso do topo do relatório: âmbar = desceu de variante; vermelho = caiu para o Basic Pitch. */
    fun alert(chosen: StudioMuScriptorStore.Variant, used: StudioMuScriptorStore.Variant?): Alert? = when {
        used == null -> Alert.RED
        used.ordinal < chosen.ordinal -> Alert.AMBER
        else -> null
    }
}

/**
 * V6.8 — threads do decodificador do MuScriptor (regras puras, testadas na JVM).
 *
 * O teto fixo de 4 threads (v6.3) saiu: no Estúdio HD os 3 primeiros blocos com fala medem 4, 6 e 8 threads (até o
 * número de núcleos) e o resto da música usa a mais rápida em ms/token. Spin-wait só no decodificador. Com a bateria
 * ≥ 42 °C ou o app em segundo plano, volta para 4 threads sem spin até o fim da transcrição.
 */
object MuThreads {
    const val SAFE = 4
    const val HOT_C = 42.0
    /** Bloco só conta na calibração com pelo menos isto de tokens medidos (blocos quase mudos dão ms/token ruidoso). */
    const val MIN_TOKENS = 32
    /** Blocos decodificados no máximo até fechar a calibração (música esparsa: escolhe com o que mediu). */
    const val MAX_TRIES = 6

    fun candidates(cores: Int, tier: PerfTier): List<Int> {
        val top = if (tier == PerfTier.ESTUDIO_HD) cores else min(cores, tier.maxThreads)
        return listOf(4, 6, 8).filter { it <= top }.ifEmpty { listOf(top.coerceAtLeast(1)) }
    }

    fun throttle(batteryTempC: Double?, background: Boolean): Boolean =
        background || (batteryTempC != null && batteryTempC >= HOT_C)

    class Calibrator(val candidates: List<Int>) {
        private val ms = LinkedHashMap<Int, Double>()
        private var idx = 0
        private var tries = 0
        var chosen: Int? = candidates.singleOrNull()
            private set
        val done: Boolean get() = chosen != null
        val current: Int get() = chosen ?: candidates[idx]
        /** ms/token medidos por número de threads. */
        val measured: Map<Int, Double> get() = ms

        /** Registra um bloco decodificado com [current]; devolve as threads do próximo bloco. */
        fun record(tokens: Int, millis: Long): Int {
            if (done) return chosen!!
            tries++
            if (tokens >= MIN_TOKENS) { ms[candidates[idx]] = millis.toDouble() / tokens; idx++ }
            if (idx >= candidates.size || tries >= MAX_TRIES) chosen = ms.minByOrNull { it.value }?.key ?: candidates.first()
            return current
        }
    }
}

class StudioMuScriptor(
    dir: File, prefix: String, private val accel: StudioAccel,
    threadCandidates: List<Int> = listOf(MuThreads.SAFE),
    kvMemory: MuKvMemory = MuKvMemory.Native
) : Closeable {
    private val cfg = JSONObject(File(dir, prefix + "muscriptor.json").readText())
    val dim = cfg.getInt("dim")
    private val layers = cfg.getInt("num_layers")
    private val heads = cfg.getInt("num_heads")
    private val headDim = cfg.getInt("head_dim")
    private val initial = cfg.getInt("initial_token")
    private val maskFrom = cfg.optInt("mask_from", MuVocab.SIZE)
    private val maxGen = cfg.optInt("max_gen_len", 2000)
    private val emb: FloatArray = run {
        val raw = File(dir, prefix + "emb.f16").readBytes()
        val sb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        FloatArray(sb.remaining()) { halfToFloat(sb.get(it)) }
    }
    private val lmPath = File(dir, prefix + "lm.onnx").absolutePath
    private val calibrator = MuThreads.Calibrator(threadCandidates)
    private val cond = StudioOnnx.open(null, File(dir, prefix + "cond.onnx").absolutePath, StudioAccel.CPU)
    private var lm: StudioOnnx.Session = try {
        openLm(calibrator.current, spinning = true)
    } catch (t: Throwable) {
        cond.close(); throw t
    }
    private val kv = MuKvCache(kvMemory, layers, heads, headDim)
    private var throttled = false
    /** v6.3: blocos de 5 s pulados por silêncio na última transcrição. */
    var skippedBlocks = 0
        private set
    /** V6.8: calibração de threads, queda térmica/segundo plano e pico do cache KV nativo (para o relatório). */
    val runNotes = ArrayList<String>()
    val kvPeakBytes: Long get() = kv.peakBytes
    val accelerator: String get() = lm.accelerator

    private fun openLm(threads: Int, spinning: Boolean) =
        StudioOnnx.open(null, lmPath, accel, exactThreads = threads, spinning = spinning)

    private fun reopenLm(threads: Int, spinning: Boolean) {
        lm.close()
        lm = openLm(threads, spinning)
    }

    /** Uma passada do lm: [rows] linhas a partir de [start]; o kv_new vai direto para a saída nativa do cache. */
    private fun runLm(inp: FloatArray, rows: Int, start: Int): FloatArray {
        val env = StudioOnnx.env
        val kvShape = longArrayOf(layers.toLong(), 2, heads.toLong(), kv.cap.toLong(), headDim.toLong())
        val outShape = longArrayOf(layers.toLong(), 2, heads.toLong(), rows.toLong(), headDim.toLong())
        OnnxTensor.createTensor(env, FloatBuffer.wrap(inp), longArrayOf(rows.toLong(), dim.toLong())).use { ti ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(start.toLong())), longArrayOf(1)).use { ts ->
                OnnxTensor.createTensor(env, kv.input(), kvShape, OnnxJavaType.FLOAT16).use { tk ->
                    OnnxTensor.createTensor(env, kv.output(rows), outShape, OnnxJavaType.FLOAT16).use { to ->
                        lm.session.run(mapOf("inp" to ti, "start" to ts, "kv" to tk), setOf("logits"), mapOf("kv_new" to to)).use { r ->
                            val lg = (r.get("logits").get() as OnnxTensor).floatBuffer
                            return FloatArray(lg.remaining()).also { lg.get(it) }
                        }
                    }
                }
            }
        }
    }

    /** Tokens de um bloco (sem EOS), começando pelo [prompt] forçado; + tokens/ms medidos para a calibração. */
    private class Chunk(val tokens: IntArray, val timedTokens: Int, val timedMillis: Long)

    private suspend fun chunk(mel: FloatArray, prompt: IntArray): Chunk {
        val frames = mel.size / StudioTranscribeNative.MU_MEL_BINS
        val prefix = OnnxTensor.createTensor(StudioOnnx.env, FloatBuffer.wrap(mel), longArrayOf(frames.toLong(), StudioTranscribeNative.MU_MEL_BINS.toLong())).use { t ->
            cond.session.run(mapOf("mel" to t)).use { r -> (r.get(0) as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } } }
        }
        val pre = prefix.size / dim
        val toks = intArrayOf(initial) + prompt
        val inp = FloatArray((pre + toks.size) * dim)
        System.arraycopy(prefix, 0, inp, 0, prefix.size)
        toks.forEachIndexed { i, t -> System.arraycopy(emb, t * dim, inp, (pre + i) * dim, dim) }
        try {
            // prefixo: cache de 1 posição zerada (o modelo mascara por `start`), kv_new do prefixo inteiro
            kv.reset(1)
            var logits = runLm(inp, pre + toks.size, 0)
            var s = pre + toks.size
            val limit = pre + 1 + maxGen + 1
            val kvNew = s
            kv.reset(min(limit, s + 384))
            kv.commit(kvNew, 0)
            val out = ArrayList<Int>(prompt.toList())
            val one = FloatArray(dim)
            var steps = 0
            var t0 = 0L
            while (out.size < maxGen) {
                // v6.3: Cancelar responde dentro do bloco (no large um bloco pode levar minutos)
                if ((out.size and 15) == 0) coroutineContext.ensureActive()
                var best = 0
                var bv = Float.NEGATIVE_INFINITY
                for (i in 0 until min(maskFrom, logits.size)) if (logits[i] > bv) { bv = logits[i]; best = i }
                if (best == MuVocab.EOS) break
                out.add(best)
                kv.ensure(s + 1, limit, s)
                System.arraycopy(emb, best * dim, one, 0, dim)
                logits = runLm(one, 1, s)
                kv.commit(1, s)
                s += 1
                // o 1º passo aquece o ORT (alocações); a medição começa depois dele
                if (++steps == 1) t0 = SystemClock.elapsedRealtime()
            }
            val timed = (steps - 1).coerceAtLeast(0)
            return Chunk(out.toIntArray(), timed, if (timed > 0) SystemClock.elapsedRealtime() - t0 else 0L)
        } finally {
            // libera o cache do bloco (memória constante entre blocos), inclusive em erro/cancelamento
            kv.releaseCache()
        }
    }

    /**
     * Transcreve [audio16k] (mono 16 kHz) em blocos de 5 s. [progress] recebe (bloco, total).
     * [silenceDb]: piso do Skip Silence (VS −45 dB; stem isolado −52 dB, v6.4).
     * [throttle]: V6.8 — true = bateria quente ou app em segundo plano (consultado entre blocos).
     */
    suspend fun transcribe(
        audio16k: FloatArray, silenceDb: Double = MuPost.SILENCE_DB, throttle: () -> Boolean = { false },
        progress: (Int, Int) -> Unit = { _, _ -> }
    ): List<MuNote> {
        val seg = 80_000
        val n = (audio16k.size + seg - 1) / seg
        val tracker = MuTracker()
        skippedBlocks = 0
        try {
            for (i in 0 until n) {
                coroutineContext.ensureActive()
                tracker.boundary(i * 5.0, if (i + 1 < n) (i + 1) * 5.0 else null)
                val chunkAudio = FloatArray(seg)
                val valid = min(seg, audio16k.size - i * seg)
                System.arraycopy(audio16k, i * seg, chunkAudio, 0, valid)
                // v6.3: Skip Silence — bloco mudo não passa pelo transformer; a próxima emenda fecha as notas abertas
                if (MuPost.isSilent(chunkAudio, valid, silenceDb)) {
                    skippedBlocks++
                    progress(i + 1, n)
                    continue
                }
                if (!throttled && runCatching(throttle).getOrDefault(false)) {
                    throttled = true
                    reopenLm(MuThreads.SAFE, spinning = false)
                    runNotes.add("MuScriptor: bateria ≥ ${MuThreads.HOT_C.toInt()} °C ou app em segundo plano no bloco ${i + 1} → " +
                        "${MuThreads.SAFE} threads sem spin até o fim.")
                }
                val prompt = if (i > 0) tracker.tiePrompt() else IntArray(0)
                val mel = StudioTranscribeNative.muMel(chunkAudio)
                val c = chunk(mel, prompt)
                for (t in c.tokens) tracker.feed(t)
                if (!throttled && !calibrator.done) {
                    val before = calibrator.current
                    val next = calibrator.record(c.timedTokens, c.timedMillis)
                    if (calibrator.done) runNotes.add("MuScriptor: threads calibradas — " +
                        calibrator.measured.entries.joinToString(", ") { (k, v) -> String.format(java.util.Locale.US, "%d → %.0f ms/token", k, v) } +
                        " ⇒ $next threads com spin.")
                    if (next != before) reopenLm(next, spinning = true)
                }
                progress(i + 1, n)
            }
        } finally {
            kv.releaseAll()
        }
        tracker.finish()
        return tracker.notes.sortedBy { it.start }
    }

    override fun close() {
        kv.close()
        cond.close()
        lm.close()
    }

    companion object {
        fun halfToFloat(h: Short): Float {
            val bits = h.toInt() and 0xffff
            val sign = (bits and 0x8000) shl 16
            var exp = (bits ushr 10) and 0x1f
            var mant = bits and 0x3ff
            if (exp == 0) {
                if (mant == 0) return Float.fromBits(sign)
                while (mant and 0x400 == 0) { mant = mant shl 1; exp-- }
                exp++; mant = mant and 0x3ff
            } else if (exp == 31) return Float.fromBits(sign or 0x7f800000 or (mant shl 13))
            return Float.fromBits(sign or ((exp + 112) shl 23) or (mant shl 13))
        }

        /** Grupo MT3 (programa representante) → parte do app. Bateria = 128. */
        fun partOf(program: Int, hasVoice: Boolean): StudioTranscriber.Part? = when {
            program == MuVocab.DRUM_PROGRAM -> StudioTranscriber.Part.DRUMS
            program in 24..31 -> StudioTranscriber.Part.GUITAR
            program in 32..39 || program == 43 -> StudioTranscriber.Part.BASS
            program in 52..54 -> StudioTranscriber.Part.VOCALS
            program in 0..23 || program in 88..95 || program in 48..51 || program == 61 -> StudioTranscriber.Part.KEYS
            !hasVoice && (program in 56..79 || program in 80..87 || program == 40) -> StudioTranscriber.Part.VOCALS
            else -> StudioTranscriber.Part.OTHER
        }
    }
}
