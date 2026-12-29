package com.stagereaper.console

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Âncora da grade: instante no ÁUDIO (frames a 48 kHz) e o nome da seção ("" = só o nº do compasso). */
internal data class GridAnchor(val frame: Long, val name: String = "") {
    val sec: Double get() = frame / StageAnchors.RATE
}

/**
 * v7.8.5-2 — âncoras e nomes de seção do Grid tool (Kotlin puro). Ficam num arquivo auxiliar próprio; o `.beatmap` v5 não
 * muda. A âncora guarda o instante do áudio, não o nº do compasso: se a grade for girada ou deslizada, ela continua no
 * mesmo ponto da música e é mostrada no Tempo 1 mais próximo.
 */
internal object StageAnchors {
    const val RATE = 48000.0
    const val VERSION = 1
    const val MAX = 48
    const val MAX_NAME = 20
    val NAMES = listOf("Intro", "Verso", "Pré", "Refrão", "Ponte", "Solo", "Final")

    fun cleanName(raw: String): String = raw.filter { it.code >= 32 }.trim().take(MAX_NAME).trim()

    /** "Verso" repetido vira "Verso 2", "Verso 3"…; [except] = a própria âncora que está sendo renomeada. */
    fun numbered(list: List<GridAnchor>, name: String, except: Int = -1): String {
        val used = list.filterIndexed { i, _ -> i != except }.map { it.name }
        if (name !in used) return name
        var n = 2
        while ("$name $n" in used) n++
        return "$name $n"
    }

    /** Posição (em [BeatgridOps.Grid.barHeads]) do Tempo 1 mais próximo de [sec]; −1 sem compassos. */
    fun headIndex(g: BeatgridOps.Grid, sec: Double): Int {
        val h = g.barHeads
        return h.indices.minByOrNull { Math.abs(g.secs[h[it]] - sec) } ?: -1
    }

    private fun at(g: BeatgridOps.Grid, k: Int) = Math.round(g.secs[g.barHeads[k]] * RATE)

    /** Marca o compasso de [posSec]; compasso já marcado ou lista cheia não muda nada. */
    fun add(list: List<GridAnchor>, g: BeatgridOps.Grid, posSec: Double): List<GridAnchor> {
        val k = headIndex(g, posSec)
        if (k < 0 || list.size >= MAX || list.any { headIndex(g, it.sec) == k }) return list
        return (list + GridAnchor(at(g, k))).sortedBy { it.frame }
    }

    fun rename(list: List<GridAnchor>, i: Int, name: String): List<GridAnchor> {
        if (i !in list.indices) return list
        val clean = cleanName(name)
        return list.mapIndexed { k, a -> if (k == i) a.copy(name = clean) else a }
    }

    fun remove(list: List<GridAnchor>, i: Int): List<GridAnchor> = list.filterIndexed { k, _ -> k != i }

    /** Anda [bars] compassos sem passar por cima da vizinha nem sair da faixa. */
    fun nudge(list: List<GridAnchor>, g: BeatgridOps.Grid, i: Int, bars: Int): List<GridAnchor> {
        val a = list.getOrNull(i) ?: return list
        val k = headIndex(g, a.sec) + bars
        if (k !in g.barHeads.indices) return list
        val before = list.getOrNull(i - 1)?.let { headIndex(g, it.sec) } ?: -1
        val after = list.getOrNull(i + 1)?.let { headIndex(g, it.sec) } ?: Int.MAX_VALUE
        if (k <= before || k >= after) return list
        return list.mapIndexed { n, x -> if (n == i) x.copy(frame = at(g, k)) else x }
    }

    fun barOf(g: BeatgridOps.Grid, a: GridAnchor): Int? = headIndex(g, a.sec).takeIf { it >= 0 }?.let { g.barNo[g.barHeads[it]] }

    fun label(g: BeatgridOps.Grid?, a: GridAnchor): String {
        val bar = g?.let { barOf(it, a) }?.let { "c. $it" }
        return listOf(a.name, bar.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "Seção" }
    }

    /** Marcas para as pílulas do Cockpit e os saltos de Loops; com uma só âncora no meio, o começo entra como "Início". */
    fun marks(list: List<GridAnchor>, g: BeatgridOps.Grid?): List<SectionMark> {
        val out = list.map { a ->
            val k = g?.let { headIndex(it, a.sec) } ?: -1
            SectionMark(a.name.ifEmpty { label(g, a) }, if (g != null && k >= 0) g.secs[g.barHeads[k]] else a.sec)
        }
        if (out.size != 1 || g == null || g.barHeads.isEmpty()) return out
        val start = g.secs[g.barHeads[0]]
        return if (out[0].sec > start + 0.02) listOf(SectionMark("Início", start)) + out else out
    }

    fun encode(list: List<GridAnchor>): String = JSONObject().put("format", "stagereaper-sections").put("version", VERSION)
        .put("sampleRate", RATE.toInt())
        .put("anchors", JSONArray().apply { list.forEach { put(JSONObject().put("frame", it.frame).put("name", it.name)) } })
        .toString()

    /** Arquivo ausente, cortado ou estranho = sem âncoras (nunca derruba o Palco). */
    fun decode(raw: String?): List<GridAnchor> {
        val a = runCatching { JSONObject(raw ?: "").optJSONArray("anchors") }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val f = o.optLong("frame", -1L)
            if (f < 0L) null else GridAnchor(f, cleanName(o.optString("name", "")))
        }.distinctBy { it.frame }.sortedBy { it.frame }.take(MAX)
    }
}

/**
 * Arquivo auxiliar `vs_cache/<id do VS>.secoes.json`. A pasta `vs_cache` já entra inteira no Backup .ZIP e volta por
 * [BackupRestore.place], então backups novos levam as seções e os antigos (sem o arquivo) restauram como sempre.
 */
internal object StageAnchorStore {
    const val DIR = "vs_cache"
    const val SUFFIX = ".secoes.json"

    private var app: Context? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queues = ConcurrentHashMap<String, LatestWriteQueue>()
    private val cache = mutableStateMapOf<String, List<GridAnchor>>()
    private val revision = mutableIntStateOf(0)

    /** Um passo de Desfazer: (id do VS, lista de antes). */
    var undo by mutableStateOf<Pair<String, List<GridAnchor>>?>(null)
        private set

    fun attach(context: Context) { app = context.applicationContext }

    fun idOf(path: String): String = if (path.isBlank()) "" else StageLoopCues.vsIdOf(path)

    fun file(dir: File, vsId: String) = File(dir, vsId + SUFFIX)

    fun read(file: File): List<GridAnchor> =
        if (!file.isFile) emptyList() else StageAnchors.decode(runCatching { file.readText() }.getOrNull())

    /** Troca de uma vez (nunca deixa meio arquivo); lista vazia apaga o auxiliar. */
    fun write(file: File, list: List<GridAnchor>): Boolean {
        if (list.isEmpty()) return !file.exists() || file.delete()
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, ".${file.name}.tmp")
        tmp.writeText(StageAnchors.encode(list))
        return tmp.renameTo(file) || (file.delete() && tmp.renameTo(file))
    }

    private fun dir(): File? = app?.let { File(it.filesDir, DIR) }

    @Composable
    fun remember(path: String): List<GridAnchor> {
        val id = idOf(path)
        val rev = revision.intValue
        LaunchedEffect(id, rev) {
            val d = dir()
            if (id.isEmpty() || d == null || cache.containsKey(id)) return@LaunchedEffect
            val loaded = withContext(Dispatchers.IO) { read(file(d, id)) }
            if (!cache.containsKey(id)) cache[id] = loaded
        }
        return cache[id].orEmpty()
    }

    fun edit(path: String, next: List<GridAnchor>) {
        val id = idOf(path)
        val old = cache[id].orEmpty()
        if (id.isEmpty() || next == old || ShowMode.blocks("mexer nas seções")) return
        undo = id to old
        put(id, next)
    }

    fun undoLast() {
        val (id, list) = undo ?: return
        if (ShowMode.blocks("mexer nas seções")) return
        undo = null
        put(id, list)
    }

    private fun put(id: String, list: List<GridAnchor>) {
        cache[id] = list
        val d = dir() ?: return
        val q = queues.getOrPut(id) { LatestWriteQueue() }
        val ticket = q.issue()
        io.launch { runCatching { q.commit(ticket) { write(file(d, id), list) } } }
    }

    /** VS excluído: o auxiliar vai junto. */
    fun onVsDeleted(path: String) {
        val id = idOf(path)
        if (id.isEmpty()) return
        if (undo?.first == id) undo = null
        put(id, emptyList())
    }

    /** Depois de restaurar um Backup, relê do disco. */
    fun reload() {
        undo = null
        cache.clear()
        revision.intValue++
    }
}
