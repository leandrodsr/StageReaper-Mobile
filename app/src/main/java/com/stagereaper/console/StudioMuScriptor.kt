package com.stagereaper.console

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.ShortBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

/**
 * v6.2 — MuScriptor (Kyutai × Mirelo; código MIT, pesos CC BY-NC 4.0) rodando no aparelho.
 *
 * Transformer só-decodificador: cada bloco de 5 s a 16 kHz vira log-mel (C++), o `cond.onnx` projeta para o prefixo
 * [503 × D] e o `lm.onnx` gera tokens MT3 de forma gulosa com cache KV em fp16 — o cache vive num buffer direto do
 * host (zero cópia para o ORT) e é DESCARTADO ao fim de cada bloco, então a memória não cresce com a música.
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
    /** v6.4: no stem isolado o fundo é muito mais baixo — −52 dB para não pular notas fracas do solo. */
    const val STEM_SILENCE_DB = -52.0
    /** Teto de threads do ONNX Runtime no MuScriptor (decodificação token a token). */
    const val MAX_THREADS = 4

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

class StudioMuScriptor(dir: File, prefix: String, accel: StudioAccel) : Closeable {
    private val cfg = JSONObject(File(dir, prefix + "muscriptor.json").readText())
    val dim = cfg.getInt("dim")
    private val layers = cfg.getInt("num_layers")
    private val heads = cfg.getInt("num_heads")
    private val headDim = cfg.getInt("head_dim")
    private val initial = cfg.getInt("initial_token")
    private val maskFrom = cfg.optInt("mask_from", MuVocab.SIZE)
    private val maxGen = cfg.optInt("max_gen_len", 2000)
    private val cond = StudioOnnx.open(null, File(dir, prefix + "cond.onnx").absolutePath, StudioAccel.CPU, maxThreads = MuPost.MAX_THREADS)
    private val lm = StudioOnnx.open(null, File(dir, prefix + "lm.onnx").absolutePath, accel, maxThreads = MuPost.MAX_THREADS)
    /** v6.3: blocos de 5 s pulados por silêncio na última transcrição. */
    var skippedBlocks = 0
        private set
    private val emb: FloatArray = run {
        val raw = File(dir, prefix + "emb.f16").readBytes()
        val sb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        FloatArray(sb.remaining()) { halfToFloat(sb.get(it)) }
    }
    val accelerator: String get() = lm.accelerator

    /** Cache KV do bloco atual: [L, 2, H, cap, Dh] fp16 num buffer direto. */
    private var cap = 0
    private var kvBuf: ByteBuffer = ByteBuffer.allocateDirect(2)

    private fun allocCache(newCap: Int, keep: Int) {
        val nb = ByteBuffer.allocateDirect(layers * 2 * heads * newCap * headDim * 2).order(ByteOrder.nativeOrder())
        if (keep > 0) {
            val src = kvBuf.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
            val dst = nb.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
            val tmp = ShortArray(keep * headDim)
            for (blk in 0 until layers * 2 * heads) {
                src.position(blk * cap * headDim); src.get(tmp, 0, keep * headDim)
                dst.position(blk * newCap * headDim); dst.put(tmp, 0, keep * headDim)
            }
        }
        kvBuf = nb; cap = newCap
    }

    /** Copia kv_new [L, 2, H, T, Dh] para as posições [s, s+T) do cache. */
    private fun appendCache(newKv: ShortBuffer, s: Int, t: Int) {
        val dst = kvBuf.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
        val tmp = ShortArray(t * headDim)
        for (blk in 0 until layers * 2 * heads) {
            newKv.position(blk * t * headDim); newKv.get(tmp, 0, t * headDim)
            dst.position(blk * cap * headDim + s * headDim); dst.put(tmp, 0, t * headDim)
        }
    }

    private fun runLm(inp: FloatArray, rows: Int, start: Int, kvShapeCap: Int, kv: ShortBuffer): Pair<FloatArray, ShortBuffer> {
        val env = StudioOnnx.env
        OnnxTensor.createTensor(env, FloatBuffer.wrap(inp), longArrayOf(rows.toLong(), dim.toLong())).use { ti ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(start.toLong())), longArrayOf(1)).use { ts ->
                OnnxTensor.createTensor(env, kv, longArrayOf(layers.toLong(), 2, heads.toLong(), kvShapeCap.toLong(), headDim.toLong()),
                    OnnxJavaType.FLOAT16).use { tk ->
                    lm.session.run(mapOf("inp" to ti, "start" to ts, "kv" to tk)).use { r ->
                        val lg = (r.get(0) as OnnxTensor).floatBuffer
                        val logits = FloatArray(lg.remaining()).also { lg.get(it) }
                        val kvn = (r.get(1) as OnnxTensor).shortBuffer
                        val copy = ShortBuffer.allocate(kvn.remaining()).also { it.put(kvn); it.flip() }
                        return logits to copy
                    }
                }
            }
        }
    }

    /** Tokens de um bloco (sem EOS), começando pelo [prompt] forçado. */
    private suspend fun chunk(mel: FloatArray, prompt: IntArray): IntArray {
        val frames = mel.size / StudioTranscribeNative.MU_MEL_BINS
        val prefix = OnnxTensor.createTensor(StudioOnnx.env, FloatBuffer.wrap(mel), longArrayOf(frames.toLong(), StudioTranscribeNative.MU_MEL_BINS.toLong())).use { t ->
            cond.session.run(mapOf("mel" to t)).use { r -> (r.get(0) as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } } }
        }
        val pre = prefix.size / dim
        val toks = intArrayOf(initial) + prompt
        val inp = FloatArray((pre + toks.size) * dim)
        System.arraycopy(prefix, 0, inp, 0, prefix.size)
        toks.forEachIndexed { i, t -> System.arraycopy(emb, t * dim, inp, (pre + i) * dim, dim) }
        val dummy = ByteBuffer.allocateDirect(layers * 2 * heads * headDim * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        var (logits, kvn) = runLm(inp, pre + toks.size, 0, 1, dummy)
        var s = pre + toks.size
        val limit = pre + 1 + maxGen + 1
        allocCache(min(limit, s + 384), 0)
        appendCache(kvn, 0, s)
        val out = ArrayList<Int>(prompt.toList())
        val one = FloatArray(dim)
        while (out.size < maxGen) {
            // v6.3: Cancelar responde dentro do bloco (no large um bloco pode levar minutos)
            if ((out.size and 15) == 0) coroutineContext.ensureActive()
            var best = 0
            var bv = Float.NEGATIVE_INFINITY
            for (i in 0 until min(maskFrom, logits.size)) if (logits[i] > bv) { bv = logits[i]; best = i }
            if (best == MuVocab.EOS) break
            out.add(best)
            if (s + 1 > cap) allocCache(min(limit, max(s + 1, cap + cap / 2)), s)
            System.arraycopy(emb, best * dim, one, 0, dim)
            val view = kvBuf.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
            val r = runLm(one, 1, s, cap, view)
            logits = r.first; kvn = r.second
            appendCache(kvn, s, 1)
            s += 1
        }
        // libera o cache do bloco (memória constante entre blocos)
        kvBuf = ByteBuffer.allocateDirect(2); cap = 0
        return out.toIntArray()
    }

    /** Transcreve [audio16k] (mono 16 kHz) em blocos de 5 s. [progress] recebe (bloco, total). */
    /** [silenceDb]: piso do Skip Silence (VS −45 dB; stem isolado −52 dB, v6.4). */
    suspend fun transcribe(audio16k: FloatArray, silenceDb: Double = MuPost.SILENCE_DB, progress: (Int, Int) -> Unit = { _, _ -> }): List<MuNote> {
        val seg = 80_000
        val n = (audio16k.size + seg - 1) / seg
        val tracker = MuTracker()
        skippedBlocks = 0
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
            val prompt = if (i > 0) tracker.tiePrompt() else IntArray(0)
            val mel = StudioTranscribeNative.muMel(chunkAudio)
            val toks = chunk(mel, prompt)
            for (t in toks) tracker.feed(t)
            progress(i + 1, n)
        }
        tracker.finish()
        return tracker.notes.sortedBy { it.start }
    }

    override fun close() { cond.close(); lm.close() }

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
