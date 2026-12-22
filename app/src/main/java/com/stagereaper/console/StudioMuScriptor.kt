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

/**
 * Porte do `OpenNoteTracker` (muscriptor/events.py, MIT): mesmas regras de prólogo, janela e re-ataque.
 *
 * v7.4 — [stitch] (perfis Calibrado/Personalizado; desligado = "Cru", comportamento original byte a byte): costura na
 * fronteira dos blocos de 5 s. Mesma pista e altura dentro de seek ± [STITCH_SEC]:
 *  • nota que veio pelo prólogo de "tie" e é re-atacada logo no início do bloco → o re-ataque é absorvido;
 *  • nota desligada e religada dentro da janela → vira uma nota só;
 *  • nota que terminou nos últimos 60 ms do bloco anterior e reabre nos primeiros 60 ms deste → emendada;
 *  • nota ainda soando no fim da música termina no fim do áudio (o original deixava 10 ms).
 */
class MuTracker(private val frameRate: Int = 100, private val stitch: Boolean = false) {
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
    /** v7.4: nota desligada dentro da janela de costura (início, fim), esperando um re-ataque. */
    private val held = HashMap<Long, DoubleArray>()
    /** v7.4: notas fechadas nos últimos [STITCH_SEC] do bloco anterior (chave → índice em [notes]). */
    private val recentEnd = HashMap<Long, Int>()
    private var lastTime = 0.0
    /** Notas costuradas (relatório/bancada). */
    var stitched = 0
    /** V7.6: (programa × 256 + altura, ataque da metade absorvida) de cada emenda — a costura contada por pista. */
    val stitchedAt = ArrayList<Pair<Long, Double>>()
        private set

    private fun key(p: Int, k: Int): Long = p.toLong() * 256 + k
    private fun end(k: Long, time: Double) {
        val st = open.remove(k) ?: return
        notes.add(MuNote((k / 256).toInt(), (k % 256).toInt(), st, time))
    }
    private fun endAll(time: Double) { for (k in open.keys.toList()) end(k, time) }

    fun boundary(seekTime: Double, nextSeekTime: Double?) {
        if (chunkStarted && inPrologue) endAll(seek)
        if (stitch) rememberRecentEnds(seekTime)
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
            token in MuVocab.SHIFT0 until MuVocab.PITCH0 -> {
                val v = token - MuVocab.SHIFT0
                if (v > 0) tick = startTick + v
                if (stitch && held.isNotEmpty()) flushHeld(tick.toDouble() / frameRate)
            }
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
                if (stitch) { lastTime = max(lastTime, t); if (stitchPitch(k, v, t)) return }
                if (open.containsKey(k)) end(k, t)
                if (v > 0) open[k] = t
            }
        }
    }

    /** v7.4: true = o evento foi absorvido pela costura (não vira nota nova nem fim de nota). */
    private fun stitchPitch(k: Long, v: Int, t: Double): Boolean {
        if (t - seek > STITCH_SEC) return false
        if (v > 0) {
            if (open.containsKey(k) && tieSet.remove(k)) { stitched++; stitchedAt.add(k to t); return true }
            held.remove(k)?.let { open[k] = it[0]; stitched++; stitchedAt.add(k to t); return true }
            recentEnd.remove(k)?.let { idx ->
                val n = notes[idx]
                if (n.pitch >= 0) { notes[idx] = MuNote(n.program, -1, n.start, n.end); open[k] = n.start; stitched++; stitchedAt.add(k to t); return true }
            }
            return false
        }
        if (k !in tieSet || !open.containsKey(k)) return false
        val st = open.remove(k) ?: return false
        held[k] = doubleArrayOf(st, t)
        return true
    }

    /** Desligamentos seguros na janela que não foram religados: viram fim de nota no tempo original. */
    private fun flushHeld(now: Double) {
        if (now - seek <= STITCH_SEC) return
        for ((k, se) in held) notes.add(MuNote((k / 256).toInt(), (k % 256).toInt(), se[0], se[1]))
        held.clear()
    }

    private fun rememberRecentEnds(nextSeekTime: Double) {
        flushHeld(Double.MAX_VALUE)
        recentEnd.clear()
        for (i in notes.indices) {
            val n = notes[i]
            if (n.isDrum || n.pitch < 0 || nextSeekTime - n.end > STITCH_SEC || n.end > nextSeekTime) continue
            recentEnd[key(n.program, n.pitch)] = i
        }
    }

    fun finish() {
        if (stitch) flushHeld(Double.MAX_VALUE)
        if (chunkStarted && inPrologue) { endAll(seek); dropStitched(); return }
        // v7.4 (costura): o que ainda soa termina no fim do áudio decodificado, não 10 ms depois do ataque
        val tail = if (stitch) max(lastTime, nextSeek ?: (seek + 5.0)) else 0.0
        for ((k, st) in open.entries.toList()) {
            open.remove(k)
            notes.add(MuNote((k / 256).toInt(), (k % 256).toInt(), st, if (stitch) max(st + 0.01, tail) else st + 0.01))
        }
        dropStitched()
    }

    /** Remove as metades marcadas (altura −1) das notas emendadas entre blocos. */
    private fun dropStitched() {
        if (stitch) notes.removeAll { it.pitch < 0 }
    }

    companion object {
        /** v7.4: janela de costura na fronteira dos blocos (± 60 ms). */
        const val STITCH_SEC = 0.06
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
        StudioTranscriber.Part.VOCALS -> pitch in 34..88
        StudioTranscriber.Part.KEYS -> pitch in 21..108
        else -> true
    }

    private val FAMILIES = arrayOf("piano", "percussão cromática", "órgão", "guitarra", "baixo", "cordas", "naipe de cordas",
        "metais", "palhetas", "sopros", "synth solo", "synth pad", "efeitos synth", "étnicos", "percussivos", "efeitos")

    /** Família GM do programa (bateria = 128); 52–54 = voz (coro/voz no MT3). */
    fun family(program: Int): String = when {
        program == MuVocab.DRUM_PROGRAM -> "bateria"
        program in 52..54 -> "voz"
        program in 0..127 -> FAMILIES[program / 8]
        else -> "outros"
    }

    /**
     * v7.6.6: diagnóstico do que o MuScriptor OUVIU, antes do filtro por pista (ex.: "piano 1494 · bateria 198 · voz 141
     * · guitarra 114 · baixo 102"). Mostra quando as notas existem mas caíram em instrumentos que não são das pistas.
     */
    fun programSummary(notes: List<MuNote>): String {
        if (notes.isEmpty()) return "MuScriptor ouviu: nenhuma nota."
        val count = LinkedHashMap<String, Int>()
        for (n in notes) {
            val f = family(n.program)
            count[f] = (count[f] ?: 0) + 1
        }
        return "MuScriptor ouviu: " + count.entries.sortedByDescending { it.value }.joinToString(" · ") { "${it.key} ${it.value}" } + "."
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
 * Estimativa por variante = pesos ×2 (o ONNX Runtime guarda uma cópia reempacotada dos pesos) + pico do cache KV num bloco (teto =
 * prefixo 503 + 1 + 2000 tokens + 1, com o cache anterior ainda vivo durante o último crescimento).
 * v7.6.6: a folga deixou de ser 1,2 GB fixo (maior que o próprio medium: o S25 pulava o medium com 1,8 GB livres) e
 * passou a ser o limite de memória baixa do Android ([android.app.ActivityManager.MemoryInfo.threshold]), no mínimo
 * 512 MB. Antes de desistir de uma variante a RAM é lida [READS] vezes, com [READ_GAP_MS] entre leituras.
 * Ordem de queda: escolhida → medium → small → Basic Pitch.
 */
object MuBudget {
    const val MIN_HEADROOM_BYTES = 512L * 1024 * 1024
    const val READS = 3
    const val READ_GAP_MS = 2_000L

    /** Leitura do [android.app.ActivityManager.MemoryInfo]: livre, limite de memória baixa e total. */
    class Mem(val avail: Long, val threshold: Long, val total: Long)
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

    /**
     * V7.5 (S25 F9): pesos × [WEIGHT_FACTOR] — medido no S25, abrir cond + lm custa ~1,0× o pacote no heap nativo
     * (medium: 308 MB para 293 MB de arquivo); o ×2 exigia 1,47 GB e quase derrubou para o small com 1,49 GB livres.
     * O cache KV segue no teto (2000 tokens num bloco); se mesmo assim faltar, o OOM desce de variante sem travar.
     */
    const val WEIGHT_FACTOR = 1.25

    fun estimateBytes(v: StudioMuScriptorStore.Variant): Long = (WEIGHT_FACTOR * v.bytes).toLong() + kvPeakBytes(v)

    fun headroomBytes(threshold: Long): Long = max(threshold, MIN_HEADROOM_BYTES)

    fun requiredAvailBytes(v: StudioMuScriptorStore.Variant, threshold: Long = 0L): Long = estimateBytes(v) + headroomBytes(threshold)

    fun fits(v: StudioMuScriptorStore.Variant, m: Mem): Boolean = m.avail >= requiredAvailBytes(v, m.threshold)

    /** Ordem de tentativa: a escolhida e depois só as MENORES já baixadas (medium → small). */
    /**
     * V7.5 (S25 G1): aviso quando a escolhida não tem o small instalado para descer — uma falha cai direto no
     * Basic Pitch (21/12: medium → Basic Pitch). null = há degrau de reserva.
     */
    fun missingSmallWarning(chosen: StudioMuScriptorStore.Variant, installed: Collection<StudioMuScriptorStore.Variant>): String? =
        if (chosen != StudioMuScriptorStore.Variant.SMALL && StudioMuScriptorStore.Variant.SMALL !in installed)
            "Aviso: MuScriptor small não está instalado — se o ${chosen.label} falhar, a transcrição cai direto no Basic Pitch " +
                "(baixe o small em Modelos para ter o degrau de reserva)."
        else null

    fun chain(chosen: StudioMuScriptorStore.Variant, installed: Collection<StudioMuScriptorStore.Variant>): List<StudioMuScriptorStore.Variant> =
        listOf(chosen) + listOf(StudioMuScriptorStore.Variant.MEDIUM, StudioMuScriptorStore.Variant.SMALL)
            .filter { it.ordinal < chosen.ordinal && it in installed }

    private fun gb(b: Long) = String.format(java.util.Locale.US, "%.2f GB", b / 1_073_741_824.0)

    /** Linha do relatório com os números da decisão (2 casas). */
    fun describe(v: StudioMuScriptorStore.Variant, m: Mem, reads: Int): String {
        val ok = fits(v, m)
        return "${v.label}: RAM livre ${gb(m.avail)} ${if (ok) "≥" else "<"} ${gb(requiredAvailBytes(v, m.threshold))} exigidos " +
            "(pesos ×${WEIGHT_FACTOR} + cache KV ${gb(estimateBytes(v))} + folga ${gb(headroomBytes(m.threshold))}; " +
            "limite de memória baixa do Android ${gb(m.threshold)}, RAM total ${gb(m.total)}" +
            (if (reads > 1) ", $reads leituras" else "") + ")"
    }

    /**
     * Percorre [chain]: pula a variante sem RAM livre suficiente ([avail] lido na hora, depois que a anterior fechou)
     * e desce para a próxima se [attempt] falhar (OOM, modelo ilegível…). Cancelamento sobe. null = nenhuma rodou.
     */
    suspend fun runChain(
        chain: List<StudioMuScriptorStore.Variant>, mem: () -> Mem, log: (String) -> Unit,
        pause: suspend () -> Unit = { kotlinx.coroutines.delay(READ_GAP_MS) },
        attempt: suspend (StudioMuScriptorStore.Variant) -> Unit
    ): StudioMuScriptorStore.Variant? {
        for ((i, v) in chain.withIndex()) {
            val next = chain.getOrNull(i + 1)?.label ?: "Basic Pitch"
            var m = mem()
            var reads = 1
            while (!fits(v, m) && reads < READS) {
                pause()
                m = mem()
                reads++
            }
            if (!fits(v, m)) {
                log("${describe(v, m, reads)} — pulado, tentando $next.")
                continue
            }
            log(describe(v, m, reads))
            val t0 = System.nanoTime()
            try {
                attempt(v)
                return v
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // V7.5 (S25 G1): o tempo gasto na tentativa entra no relatório (21/12: 147,6 s sem dono)
                log(String.format(java.util.Locale.US, "%s falhou após %.1f s (%s) — tentando %s.", v.label,
                    (System.nanoTime() - t0) / 1e9, e.message ?: e.javaClass.simpleName, next))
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

/** V7.5 (S25): a RAM livre real ficou abaixo do piso no meio da variante (o [MuBudget.runChain] desce de variante). */
class MuMemoryPressure(detail: String) : RuntimeException(detail)

/**
 * V7.5 (S25 G1) — avisos de memória do sistema ([android.content.ComponentCallbacks2.onTrimMemory] / onLowMemory)
 * durante o MuScriptor. O AVISO SOZINHO NÃO MATA a variante: em 21/12 um onTrimMemory 80 com 1,65 GB livres derrubou o
 * medium direto para o Basic Pitch. Agora o aviso só marca "conferir"; no próximo bloco a RAM livre REAL é lida e a
 * variante só desce se ela estiver abaixo do piso ([floorBytes]: ≥ 0,70 GB e ≥ o cache KV da variante). Cada aviso
 * vira uma linha no relatório: origem, nível, RAM livre e decisão.
 */
object StudioMemoryPressure {
    const val RUNNING_CRITICAL = 15
    const val UI_HIDDEN = 20
    const val BACKGROUND = 40
    const val TRIM_COMPLETE = 80
    /** Piso absoluto de RAM livre para seguir com a variante (abaixo disso o LMK já está perto). */
    const val MIN_FLOOR_BYTES = 700L * 1_048_576L

    /** Último aviso ainda não conferido (origem + nível), ou null. */
    @Volatile var pending: Pair<String, Int>? = null
        private set
    /** Linhas para o relatório (drenadas por quem chamou [watching]). */
    val events: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())

    fun isCritical(l: Int): Boolean = l >= RUNNING_CRITICAL && l != UI_HIDDEN && l != BACKGROUND

    fun onTrim(l: Int, origin: String = "onTrimMemory") {
        if (!isCritical(l)) return
        pending = origin to l
        VsMapLineCache.clear()      // cache transitório da UI sai de qualquer jeito
    }

    /** Piso da variante: o maior entre [MIN_FLOOR_BYTES] e o cache KV que ela ainda pode precisar. */
    fun floorBytes(kvPeakBytes: Long): Long = maxOf(MIN_FLOOR_BYTES, kvPeakBytes)

    /**
     * Confere o aviso pendente com a RAM livre real ([availBytes]; null = leitura falhou → não derruba).
     * Devolve a mensagem de aborto, ou null para seguir. Sempre registra a decisão em [events].
     */
    fun check(availBytes: Long?, floorBytes: Long): String? {
        val p = pending ?: return null
        pending = null
        val gb = { b: Long -> String.format(java.util.Locale.US, "%.2f GB", b / 1_073_741_824.0) }
        val abort = availBytes != null && availBytes < floorBytes
        val line = "Memória: aviso ${p.first} ${p.second} · RAM livre ${availBytes?.let(gb) ?: "ilegível"} " +
            (if (abort) "< piso ${gb(floorBytes)} → desce de variante." else "≥ piso ${gb(floorBytes)} → segue.")
        if (!abort) events.add(line)       // a que derruba vai na linha "falhou após…" do runChain
        return if (abort) line else null
    }

    fun reset() { pending = null }

    /** Registra o ouvinte do sistema durante [block] (job pesado) e remove ao sair. */
    suspend fun <T> watching(context: android.content.Context, block: suspend () -> T): T {
        val cb = object : android.content.ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) = onTrim(level)
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {}
            @Deprecated("API antiga") override fun onLowMemory() = onTrim(TRIM_COMPLETE, "onLowMemory")
        }
        val app = context.applicationContext
        reset()
        events.clear()
        app.registerComponentCallbacks(cb)
        try { return block() } finally { app.unregisterComponentCallbacks(cb); reset() }
    }
}

/**
 * V7.5 (S25) — tempos por fase do MuScriptor para o relatório (o medium levou 1127 s no S25 sem dizer onde):
 * mel (nativo), cond.onnx, prefill do lm (prefixo de ~503 linhas), decode token a token e reaberturas do lm (cada troca
 * de threads/spin relê e reempacota os pesos).
 */
class MuTiming {
    var melMs = 0L
    var condMs = 0L
    var prefillMs = 0L
    var decodeMs = 0L
    var reopenMs = 0L
    var reopens = 0
    var tokens = 0L
    /** V7.5 (S25 F8): abertura das sessões (cond + lm + reempacotamento) e rótulo pelo stem HD (fora de transcribe). */
    var openMs = 0L
    var relabelMs = 0L

    fun reset() { melMs = 0; condMs = 0; prefillMs = 0; decodeMs = 0; reopenMs = 0; reopens = 0; tokens = 0 }

    /** Total medido (ms) das fases dentro e fora do decodificador. */
    fun measuredMs(): Long = melMs + condMs + prefillMs + decodeMs + reopenMs + openMs + relabelMs

    /** Fecha a conta do tempo total da variante: abertura, rótulo e o resto (laço, silêncio, cache, progresso). */
    fun outsideLine(totalMs: Long): String {
        fun s(ms: Long) = String.format(java.util.Locale.US, "%.1f s", ms / 1000.0)
        return "fora das fases — abertura das sessões ${s(openMs)} · rótulo pelo stem ${s(relabelMs)} · resto ${s((totalMs - measuredMs()).coerceAtLeast(0))} " +
            "(total ${s(totalMs)})."
    }

    fun line(weightsNativeBytes: Long): String {
        fun s(ms: Long) = String.format(java.util.Locale.US, "%.1f s", ms / 1000.0)
        val perTok = if (tokens > 0) String.format(java.util.Locale.US, "%.1f ms/token", decodeMs.toDouble() / tokens) else "n/d"
        return "tempo por fase — mel ${s(melMs)} · cond ${s(condMs)} · prefill ${s(prefillMs)} · decode ${s(decodeMs)} " +
            "($tokens tokens, $perTok) · reaberturas do lm $reopens em ${s(reopenMs)}" +
            (if (weightsNativeBytes > 0) String.format(java.util.Locale.US, " · pesos na RAM nativa %.0f MB (medido)", weightsNativeBytes / 1_048_576.0) else "") + "."
    }
}

/**
 * Threads do decodificador do MuScriptor (regras puras, testadas na JVM).
 *
 * V6.8: sem o teto fixo de 4 threads (v6.3) — no Estúdio HD os 3 primeiros blocos com fala medem 4, 6 e 8 threads (até
 * o número de núcleos) e o resto usa a mais rápida em ms/token; spin-wait só no decodificador.
 * v7.0: o governador térmico deixou de travar a música inteira em 4 threads ([Governor], bloco a bloco com histerese).
 */
object MuThreads {
    const val SAFE = 4
    const val MID = 6
    /** v7.0: faixas da bateria (S25: 30–32 °C em repouso, 41–44 °C sob carga). Desce em 43,5 / 46,0 °C. */
    const val WARM_C = 43.5
    const val HOT_C = 46.0
    /** Histerese: de 4 threads volta a 6 abaixo de 45,5 °C; para a melhor contagem só abaixo de 42,5 °C. */
    const val HOT_EXIT_C = 45.5
    const val COOL_C = 42.5
    /** Bloco só conta na calibração com pelo menos isto de tokens medidos (blocos quase mudos dão ms/token ruidoso). */
    const val MIN_TOKENS = 32
    /** Blocos decodificados no máximo até fechar a calibração (música esparsa: escolhe com o que mediu). */
    const val MAX_TRIES = 6

    fun candidates(cores: Int, tier: PerfTier): List<Int> {
        val top = if (tier == PerfTier.ESTUDIO_HD) cores else min(cores, tier.maxThreads)
        return listOf(4, 6, 8).filter { it <= top }.ifEmpty { listOf(top.coerceAtLeast(1)) }
    }

    /** Faixa térmica: FULL = melhor contagem calibrada + spin; WARM = 6 sem spin; HOT = 4 sem spin. */
    enum class Level { FULL, WARM, HOT }

    /** Leitura entre blocos: temperatura da bateria (null = desconhecida) e app fora do primeiro plano. */
    class Reading(
        val batteryTempC: Double?, val background: Boolean,
        /** V7.5 (S25): headroom térmico do ADPF (null = não informado) e status térmico do sistema (−1 = não informado). */
        val headroom: Float? = null, val status: Int = -1
    )

    /**
     * v7.0 — governador bloco a bloco com histerese. Desce na hora (≥ 43,5 °C ou segundo plano → 6; ≥ 46 °C → 4) e sobe
     * sozinho: de 4 para 6 em primeiro plano abaixo de 45,5 °C, para a melhor contagem abaixo de 42,5 °C.
     */
    class Governor {
        var level = Level.FULL
            private set
        var maxTempC: Double? = null
            private set

        fun update(r: Reading): Level {
            val t = r.batteryTempC
            if (t != null) maxTempC = maxOf(maxTempC ?: t, t)
            val temp = t ?: Double.NEGATIVE_INFINITY
            // v7.6.6: tela apagada (serviço em primeiro plano) não força mais 4 threads: fica em 6 (WARM) e só o calor
            // (≥ 46 °C) leva a 4 — a música inteira não roda mais a 4 threads só porque a tela apagou
            val base = when {
                temp >= HOT_C -> Level.HOT
                temp >= WARM_C -> if (level == Level.HOT && temp >= HOT_EXIT_C) Level.HOT else Level.WARM
                temp >= COOL_C -> when (level) {
                    Level.FULL -> Level.FULL
                    else -> Level.WARM          // de HOT sobe só até 6; para subir mais precisa esfriar abaixo de 42,5 °C
                }
                else -> Level.FULL
            }
            level = if (r.background && base == Level.FULL) Level.WARM else base
            return level
        }
    }

    /** (threads, spin) de cada faixa, limitados ao que o perfil/aparelho permite ([top] = maior candidata). */
    fun plan(level: Level, best: Int, top: Int, measured: Map<Int, Double> = emptyMap()): Pair<Int, Boolean> = when (level) {
        Level.FULL -> best to true
        // v7.4: na faixa morna, se uma contagem MENOR já mediu mais rápida, ela vale (Nothing Ever Dies no S25: 4 → 28 ms
        // por token × 6 → 32 ms; a música inteira tinha ficado em 6 threads, mais lenta e mais quente)
        Level.WARM -> (measured.filterKeys { it <= min(MID, top) }.minByOrNull { it.value }?.key ?: min(MID, top)) to false
        Level.HOT -> min(SAFE, top) to false
    }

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
    kvMemory: MuKvMemory = MuKvMemory.Native,
    /** V7.5 (S25): contexto para o leitor de headroom térmico (ADPF) durante cada [transcribe]; null = só bateria/status. */
    private val thermalContext: android.content.Context? = null,
    private val thermalMode: StudioThermalMode = StudioThermalMode.active,
    /** V7.5 (S25 G1): leitura da RAM livre real (null = sem leitura) e piso da variante para o aviso do sistema. */
    private val memAvail: () -> Long? = { null },
    private val memFloorBytes: Long = StudioMemoryPressure.MIN_FLOOR_BYTES
) : Closeable {
    /** V7.5 (S25): memória nativa antes de abrir as sessões (para medir o custo real dos pesos no relatório). */
    private val nativeBefore = nativeHeap()
    private val initStart = SystemClock.elapsedRealtime()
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
    /** V7.5 (S25): heap nativo gasto ao abrir cond + lm (pesos + cópias reempacotadas do ORT), medido — não estimado. */
    val weightsNativeBytes: Long = (nativeHeap() - nativeBefore).coerceAtLeast(0L)
    /** V7.5 (S25): tempos por fase da última transcrição. */
    val timing = MuTiming().also { it.openMs = SystemClock.elapsedRealtime() - initStart }
    private val topThreads = threadCandidates.max()
    private val ladder = ThermalLadder.rungs(topThreads)
    private var lmThreads = calibrator.current
    private var lmSpin = true
    /** v6.3: blocos de 5 s pulados por silêncio na última transcrição. */
    var skippedBlocks = 0
        private set
    /** Calibração de threads, distribuição térmica (v7.0) e pico do cache KV nativo (para o relatório). */
    val runNotes = ArrayList<String>()
    val kvPeakBytes: Long get() = kv.peakBytes
    val accelerator: String get() = lm.accelerator

    private fun openLm(threads: Int, spinning: Boolean) =
        StudioOnnx.open(null, lmPath, MuAccel.lm(accel), exactThreads = threads, spinning = spinning, requested = accel)

    private fun reopenLm(threads: Int, spinning: Boolean) {
        if (threads == lmThreads && spinning == lmSpin) return
        val t0 = SystemClock.elapsedRealtime()
        lm.close()
        lm = openLm(threads, spinning)
        lmThreads = threads; lmSpin = spinning
        timing.reopenMs += SystemClock.elapsedRealtime() - t0
        timing.reopens++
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
        val tc = SystemClock.elapsedRealtime()
        val prefix = OnnxTensor.createTensor(StudioOnnx.env, FloatBuffer.wrap(mel), longArrayOf(frames.toLong(), StudioTranscribeNative.MU_MEL_BINS.toLong())).use { t ->
            cond.session.run(mapOf("mel" to t)).use { r -> (r.get(0) as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } } }
        }
        val pre = prefix.size / dim
        val toks = intArrayOf(initial) + prompt
        val inp = FloatArray((pre + toks.size) * dim)
        System.arraycopy(prefix, 0, inp, 0, prefix.size)
        toks.forEachIndexed { i, t -> System.arraycopy(emb, t * dim, inp, (pre + i) * dim, dim) }
        val tp = SystemClock.elapsedRealtime()
        timing.condMs += tp - tc
        var td = tp
        var steps = 0
        try {
            // prefixo: cache de 1 posição zerada (o modelo mascara por `start`), kv_new do prefixo inteiro
            kv.reset(1)
            var logits = runLm(inp, pre + toks.size, 0)
            td = SystemClock.elapsedRealtime()
            timing.prefillMs += td - tp
            var s = pre + toks.size
            val limit = pre + 1 + maxGen + 1
            val kvNew = s
            kv.reset(min(limit, s + 384))
            kv.commit(kvNew, 0)
            val out = ArrayList<Int>(prompt.toList())
            val one = FloatArray(dim)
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
            timing.decodeMs += SystemClock.elapsedRealtime() - td
            timing.tokens += steps
            // libera o cache do bloco (memória constante entre blocos), inclusive em erro/cancelamento
            kv.releaseCache()
        }
    }

    /**
     * Transcreve [audio16k] (mono 16 kHz) em blocos de 5 s. [progress] recebe (bloco, total).
     * [silenceDb]: piso do Skip Silence (VS −45 dB; stem isolado −52 dB, v6.4).
     * [sense]: v7.0 — temperatura da bateria e primeiro plano, lidos antes de cada bloco ([MuThreads.Governor]).
     */
    suspend fun transcribe(
        audio16k: FloatArray, silenceDb: Double = MuPost.SILENCE_DB,
        sense: () -> MuThreads.Reading = { MuThreads.Reading(null, false) },
        progress: (Int, Int) -> Unit = { _, _ -> },
        /** v7.4: tokens de cada bloco (seek, próximo seek ou −1, tokens; vazio = bloco mudo) para o cache bruto. */
        onChunk: ((Double, Double, IntArray) -> Unit)? = null
    ): List<MuNote> {
        val seg = 80_000
        val n = (audio16k.size + seg - 1) / seg
        val tracker = MuTracker()
        skippedBlocks = 0
        timing.reset()
        // blocos decodificados por configuração ("8 threads + spin" → n) e trocas de faixa térmica
        val perConfig = LinkedHashMap<String, Int>()
        // V7.6: tempo (ms) gasto em cada configuração de threads — o custo real de cada degrau térmico
        val perConfigMs = LinkedHashMap<String, Long>()
        var changes = 0
        val sampler = thermalContext?.let { c -> runCatching { ThermalHeadroomSampler(c) }.getOrNull() }
        val governor = ThermalLadder.Governor(thermalMode, ladder.size,
            ThermalLadder.thresholds(thermalMode, sampler?.moderate, sampler?.severe))
        try {
            for (i in 0 until n) {
                coroutineContext.ensureActive()
                tracker.boundary(i * 5.0, if (i + 1 < n) (i + 1) * 5.0 else null)
                val chunkAudio = FloatArray(seg)
                val valid = min(seg, audio16k.size - i * seg)
                System.arraycopy(audio16k, i * seg, chunkAudio, 0, valid)
                // v6.3: Skip Silence — bloco mudo não passa pelo transformer; a próxima emenda fecha as notas abertas
                if (MuPost.isSilent(chunkAudio, valid, silenceDb)) {
                    onChunk?.invoke(i * 5.0, if (i + 1 < n) (i + 1) * 5.0 else -1.0, IntArray(0))
                    skippedBlocks++
                    progress(i + 1, n)
                    continue
                }
                // V7.5 (S25 F9): pressão de memória do sistema (onTrimMemory) — sai limpo antes do OOM/LMK; o
                // MuBudget.runChain desce para a variante menor (ou Basic Pitch)
                // V7.5 (S25 G1): aviso do sistema só derruba com a RAM livre REAL abaixo do piso
                if (StudioMemoryPressure.pending != null)
                    StudioMemoryPressure.check(memAvail(), memFloorBytes)?.let { throw MuMemoryPressure(it) }
                val before = governor.rung
                val r = runCatching(sense).getOrDefault(MuThreads.Reading(null, false))
                val rung = governor.update(MuThreads.Reading(r.batteryTempC, r.background, sampler?.headroom ?: r.headroom, r.status))
                if (rung != before) changes++
                // V7.5 (S25): degrau 0 = calibração (se aberta) ou a melhor medida; abaixo, 6 → 5 → 4 (ThermalLadder)
                val best = calibrator.chosen ?: calibrator.current
                val threads = ThermalLadder.threadsFor(rung, ladder, best, calibrator.measured)
                val spin = ThermalLadder.spin(thermalMode, rung)
                reopenLm(threads, spin)
                val prompt = if (i > 0) tracker.tiePrompt() else IntArray(0)
                val tm = SystemClock.elapsedRealtime()
                val mel = StudioTranscribeNative.muMel(chunkAudio)
                timing.melMs += SystemClock.elapsedRealtime() - tm
                val c = chunk(mel, prompt)
                // v7.6.8 (G): assinatura do 1º bloco com som (mel + 32 tokens) para comparar com a bancada no PC
                if (runNotes.none { it.startsWith(MuDiag.PREFIX) }) runNotes.add(MuDiag.line(i * 5.0, mel, c.tokens))
                for (t in c.tokens) tracker.feed(t)
                onChunk?.invoke(i * 5.0, if (i + 1 < n) (i + 1) * 5.0 else -1.0, c.tokens)
                val key = "$threads${if (spin) "+spin" else ""}"
                perConfig[key] = (perConfig[key] ?: 0) + 1
                perConfigMs[key] = (perConfigMs[key] ?: 0L) + (SystemClock.elapsedRealtime() - tm)
                // só blocos rodados na faixa FULL com a candidata da vez entram na calibração
                if (rung == 0 && !calibrator.done && threads == calibrator.current) {
                    calibrator.record(c.timedTokens, c.timedMillis)
                    if (calibrator.done) runNotes.add("MuScriptor: threads calibradas — " +
                        calibrator.measured.entries.joinToString(", ") { (k, v) -> String.format(java.util.Locale.US, "%d → %.0f ms/token", k, v) } +
                        " ⇒ ${calibrator.chosen} threads com spin.")
                }
                progress(i + 1, n)
            }
        } finally {
            sampler?.close()
            kv.releaseAll()
            if (perConfig.isNotEmpty()) runNotes.add(ThermalLadder.configLine(perConfig, perConfigMs, changes))
            runNotes.add("MuScriptor: " + governor.summary())
            runNotes.add(ThermalLadder.thresholdsLine(sampler?.moderate, sampler?.severe, thermalMode))
            runNotes.add("MuScriptor: " + timing.line(weightsNativeBytes))
            if (!calibrator.done && calibrator.measured.isNotEmpty()) runNotes.add("MuScriptor: calibração incompleta — " +
                calibrator.measured.entries.joinToString(", ") { (k, v) -> String.format(java.util.Locale.US, "%d → %.0f ms/token", k, v) } + ".")
        }
        tracker.finish()
        return tracker.notes.sortedBy { it.start }
    }

    private fun nativeHeap(): Long = runCatching { android.os.Debug.getNativeHeapAllocatedSize() }.getOrDefault(0L)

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

/**
 * v7.6.7 — o decodificador do MuScriptor roda SEMPRE no CPUExecutionProvider em fp32 puro (sem XNNPACK).
 * No Galaxy S25 a sessão XNNPACK colapsou as classes de instrumento: "piano 1873 · bateria 22", Guitarra 0, Baixo 0
 * em *Abandoned*. O mesmo medium em CPU fp32 (bancada) ouve piano, bateria, voz, guitarra e baixo, como o MIDI do site
 * oficial (piano elétrico 1185, voz 414, guitarra distorcida 389, bateria 413, baixo 186). O codificador já era CPU.
 */
object MuAccel {
    @Suppress("UNUSED_PARAMETER")
    fun lm(requested: StudioAccel): StudioAccel = StudioAccel.CPU
}

/**
 * v7.6.8 (G) — diagnóstico do MuScriptor no relatório: CRC32 dos bits do mel do 1º bloco não silencioso (+ média e
 * pico) e os 32 primeiros tokens dele. Com isso o mesmo bloco pode ser reproduzido na bancada do PC e a diferença
 * isolada em mel (entrada) ou decodificação (tokens).
 */
internal object MuDiag {
    const val PREFIX = "MuScriptor diag:"
    const val TOKENS = 32

    fun checksum(mel: FloatArray): Long {
        val crc = java.util.zip.CRC32()
        val bytes = java.nio.ByteBuffer.allocate(mel.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (v in mel) bytes.putInt(java.lang.Float.floatToRawIntBits(v))
        crc.update(bytes.array())
        return crc.value
    }

    fun line(seekSec: Double, mel: FloatArray, tokens: IntArray): String {
        val mean = if (mel.isEmpty()) 0.0 else mel.sumOf { it.toDouble() } / mel.size
        val peak = mel.maxOrNull() ?: 0f
        return String.format(java.util.Locale.US, "%s bloco %.0f s · mel crc32 %08x (%d valores, média %.4f, pico %.4f) · " +
            "%d tokens, 1os %d: %s", PREFIX, seekSec, checksum(mel), mel.size, mean, peak, tokens.size, min(TOKENS, tokens.size),
            tokens.take(TOKENS).joinToString(" "))
    }
}
