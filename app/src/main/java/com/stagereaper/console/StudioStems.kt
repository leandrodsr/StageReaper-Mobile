package com.stagereaper.console

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * v7.2.1 — Mixer de stems do Estúdio.
 *
 *  • Stems de REPRODUÇÃO: s16le estéreo 48 kHz com exatamente os quadros do VS, gerados SOB DEMANDA (HTDemucs, mesmo
 *    pacote da transcrição) e guardados em `files/studio_stems/<música>/`. "Outros" carrega o resíduo (VS − soma dos
 *    demais), então todos a 100% = VS original, amostra por amostra (o motor nem usa os stems nesse caso).
 *  • O motor mapeia os arquivos fora do heap (mmap) e toca no MESMO playhead do VS (4 relógios, loop, velocidade).
 *  • A separação preenche também o cache da transcrição: a próxima transcrição com "reaproveitar stems" não separa de novo.
 *  • Cache fora do Backup .ZIP; "Limpar cache de stems" no Perfil.
 */
object StudioStems {
    const val DIR = "studio_stems"
    private const val MANIFEST = "manifest.json"
    private const val VERSION = 1
    private const val PREFS = "studio_stems_mix"

    /** Nome da fonte do HTDemucs → rótulo na tela (ordem do pacote). */
    fun label(name: String): String = when (name) {
        "drums" -> "Bateria"
        "bass" -> "Baixo"
        "vocals" -> "Voz"
        "guitar" -> "Guitarra"
        "piano" -> "Teclado"
        "other" -> "Outros"
        else -> name.replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    class Ready(val dir: File, val names: List<String>, val frames: Int, val packName: String, val clipped: Long) {
        val files: List<File> get() = names.map { File(dir, "$it.s16") }
    }

    fun root(context: Context): File = File(context.filesDir, DIR)
    fun dir(context: Context, songId: String): File = File(root(context), songId.replace(Regex("[^A-Za-z0-9._-]"), "_"))

    /** Stems prontos e válidos para ESTE VS (mesmo arquivo e tamanho; cada stem com os quadros do VS)? */
    fun ready(context: Context, songId: String, vsPcmPath: String?): Ready? = readyIn(dir(context, songId), vsPcmPath)

    /** Kotlin puro (testado em `StudioStemsTest`). */
    fun readyIn(dir: File, vsPcmPath: String?): Ready? {
        val vs = vsPcmPath?.let { File(it) }?.takeIf { it.isFile } ?: return null
        val m = File(dir, MANIFEST).takeIf { it.isFile } ?: return null
        return runCatching {
            val o = JSONObject(m.readText())
            if (o.optInt("version") != VERSION) return null
            if (o.optString("vs") != vs.name || o.optLong("vsBytes") != vs.length()) return null
            val frames = o.getInt("frames")
            if (frames.toLong() != vs.length() / 4) return null
            val arr = o.getJSONArray("names")
            val names = List(arr.length()) { arr.getString(it) }
            if (names.size < 2 || "other" !in names) return null
            if (names.any { File(dir, "$it.s16").length() != frames.toLong() * 4 }) return null
            Ready(dir, names, frames, o.optString("pack"), o.optLong("clipped"))
        }.getOrNull()
    }

    fun writeManifest(dir: File, vs: File, names: List<String>, frames: Int, packName: String, clipped: Long) {
        val tmp = File(dir, "$MANIFEST.tmp")
        tmp.writeText(JSONObject().apply {
            put("version", VERSION)
            put("vs", vs.name)
            put("vsBytes", vs.length())
            put("frames", frames)
            put("names", JSONArray(names))
            put("pack", packName)
            put("clipped", clipped)
        }.toString())
        check(tmp.renameTo(File(dir, MANIFEST))) { "Não foi possível gravar o índice dos stems." }
    }

    /** Espaço que os stems de uma música vão ocupar (bytes): fontes × quadros × 4. */
    fun estimateBytes(vsPcmPath: String, sources: Int): Long = File(vsPcmPath).length() * sources

    /**
     * Gera os stems de reprodução (minutos: roda o HTDemucs na música inteira). Rodar fora da UI thread.
     * Em erro/cancelamento a pasta da música é apagada (nada pela metade fica para trás).
     */
    suspend fun generate(
        context: Context, songId: String, vsPcmPath: String, pack: StudioModelStore.Pack, accel: StudioAccel,
        progress: (Float, String) -> Unit
    ): Ready {
        check(StudioModelStore.isInstalled(context, pack)) { "Baixe o ${pack.label} no Estúdio antes de gerar os stems." }
        val vs = File(vsPcmPath)
        check(vs.isFile && vs.length() >= 4) { "Esta música não tem VS vinculado." }
        val need = estimateBytes(vsPcmPath, pack.sources.size) * 2   // 44,1 kHz temporário + 48 kHz final
        val free = context.filesDir.usableSpace
        check(free > need + 200L * 1024 * 1024) {
            "Espaço insuficiente para os stems (precisa de ~${need / 1_048_576} MB livres; há ${free / 1_048_576} MB)."
        }
        val dir = dir(context, songId)
        dir.deleteRecursively()
        dir.mkdirs()
        val tmp = File(dir, "tmp44").apply { mkdirs() }
        try {
            val in44 = pack.sources.map { File(tmp, "$it.s16") }
            val report = ArrayList<String>()
            StudioTranscriber.separateForStems(context, songId, pack, vsPcmPath, accel, in44, report, progress)
            progress(0.7f, "Montando os stems em 48 kHz no tempo do VS…")
            val out48 = pack.sources.map { File(dir, "$it.s16") }
            val clipped = StudioTranscribeNative.buildPlaybackStems(in44.map { it.absolutePath }, vsPcmPath,
                out48.map { it.absolutePath }, pack.sources.indexOf("other"))
            check(clipped >= 0) { "Falha ao montar os stems (espaço cheio?)." }
            tmp.deleteRecursively()
            writeManifest(dir, vs, pack.sources, (vs.length() / 4).toInt(), pack.name, clipped)
            progress(1f, "Stems prontos.")
            return checkNotNull(readyIn(dir, vsPcmPath)) { "Stems gerados não conferem com o VS." }
        } catch (t: Throwable) {
            dir.deleteRecursively()
            throw t
        }
    }

    // ---------------- v7.6.5: stems de reprodução a partir da separação da TRANSCRIÇÃO (publicação atômica) ----------------

    private const val STAGING = "stems_staging"
    private const val STAGING_PACK = "pack.txt"
    /** v7.6.6: marca "não coube" (bytes necessários), para o relatório explicar por que os stems não saíram. */
    private const val NO_ROOM = "stems_staging.noroom"

    /**
     * Pasta provisória (cache da transcrição) para a saída estéreo 44,1 kHz do HTDemucs. Null = sem espaço livre para
     * os dois passos (44,1 kHz + 48 kHz) com 300 MB de folga: a transcrição segue normal, só sem stems de reprodução.
     */
    fun stagingSink(workDir: File?, pack: StudioModelStore.Pack, vsPcmPath: String): List<File>? {
        if (workDir == null) return null
        val vs = File(vsPcmPath)
        val dir = File(workDir, STAGING)
        dir.deleteRecursively()
        File(workDir, NO_ROOM).delete()
        if (!StemsPublish.hasRoom(workDir.usableSpace, vs.length(), pack.sources.size)) {
            runCatching { File(workDir, NO_ROOM).writeText(StemsPublish.needBytes(vs.length(), pack.sources.size).toString()) }
            return null
        }
        if (!dir.mkdirs()) return null
        File(dir, STAGING_PACK).writeText(pack.name)
        return pack.sources.map { File(dir, "$it.s16") }
    }

    fun dropStaging(workDir: File?) {
        if (workDir != null) File(workDir, STAGING).deleteRecursively()
    }

    /**
     * v7.6.6: no início de cada transcrição/separação (nenhum outro trabalho rodando) apaga, de QUALQUER música, as
     * pastas provisórias e `.part` que um processo morto deixou para trás. Devolve os bytes liberados.
     */
    fun sweepOrphans(context: Context): Long {
        var freed = 0L
        fun drop(f: File) {
            freed += f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            f.deleteRecursively()
        }
        File(context.cacheDir, "studio_tx").listFiles()?.forEach { song ->
            song.listFiles()?.forEach { f -> if (StemsPublish.isOrphan(f.name, f.isDirectory, inStemsRoot = false)) drop(f) }
        }
        root(context).listFiles()?.forEach { f -> if (StemsPublish.isOrphan(f.name, f.isDirectory, inStemsRoot = true)) drop(f) }
        return freed
    }

    /** Resultado da publicação: stems prontos (ou null) e a linha do relatório que explica o que aconteceu. */
    class Published(val ready: Ready?, val note: String)

    /**
     * Chamado SÓ depois que a transcrição foi salva: monta os stems 48 kHz numa pasta `.part` e troca pela pasta final
     * com um rename (nada pela metade aparece na tela). Stems de reprodução já prontos para este VS não são refeitos.
     */
    fun publishFromTranscription(context: Context, songId: String, vsPcmPath: String?): Published {
        val work = StudioTranscriber.workDir(context, songId)
        val staging = File(work, STAGING)
        val noRoom = File(work, NO_ROOM)
        try {
            val vs = vsPcmPath?.let { File(it) }?.takeIf { it.isFile } ?: return Published(null, StemsPublish.why(StemsPublish.Why.NO_VS))
            ready(context, songId, vsPcmPath)?.let { return Published(it, StemsPublish.why(StemsPublish.Why.ALREADY, it.names.size)) }
            if (noRoom.isFile) {
                val need = noRoom.readText().trim().toLongOrNull() ?: 0L
                return Published(null, StemsPublish.why(StemsPublish.Why.NO_ROOM, need = need))
            }
            val pack = runCatching { StudioModelStore.Pack.valueOf(File(staging, STAGING_PACK).readText().trim()) }.getOrNull()
                ?: return Published(null, StemsPublish.why(StemsPublish.Why.REUSED))
            val in44 = pack.sources.map { File(staging, "$it.s16") }
            if (!StemsPublish.complete(in44.map { it.length() })) return Published(null, StemsPublish.why(StemsPublish.Why.INCOMPLETE))
            val r = buildFinal(context, songId, vs, pack, in44) ?: return Published(null, StemsPublish.why(StemsPublish.Why.FAILED))
            return Published(r, StemsPublish.why(StemsPublish.Why.PUBLISHED, r.names.size))
        } finally {
            staging.deleteRecursively()
            noRoom.delete()
        }
    }

    private fun buildFinal(context: Context, songId: String, vs: File, pack: StudioModelStore.Pack, in44: List<File>): Ready? {
        val final = dir(context, songId)
        val part = File(final.parentFile, final.name + ".part")
        part.deleteRecursively()
        part.mkdirs()
        val out48 = pack.sources.map { File(part, "$it.s16") }
        val clipped = StudioTranscribeNative.buildPlaybackStems(in44.map { it.absolutePath }, vs.absolutePath,
            out48.map { it.absolutePath }, pack.sources.indexOf("other"))
        if (clipped < 0) { part.deleteRecursively(); return null }
        writeManifest(part, vs, pack.sources, (vs.length() / 4).toInt(), pack.name, clipped)
        if (readyIn(part, vs.absolutePath) == null) { part.deleteRecursively(); return null }
        final.deleteRecursively()
        if (!part.renameTo(final)) { part.deleteRecursively(); return null }
        saveMix(context, songId, Mix.unity(pack.sources.size))
        return readyIn(final, vs.absolutePath)
    }

    fun cacheBytes(context: Context): Long =
        root(context).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Apaga todos os stems de reprodução (o VS, as partituras e o cache da transcrição não mudam). */
    fun clearAll(context: Context): Long {
        val bytes = cacheBytes(context)
        root(context).deleteRecursively()
        return bytes
    }

    // ---------------- Mistura (volume 0–150%, Mute, Solo) por música ----------------

    class Mix(val gains: FloatArray, val mute: BooleanArray, val solo: BooleanArray) {
        val isUnity: Boolean get() = gains.all { it == 1f } && mute.none { it } && solo.none { it }
        fun copy(): Mix = Mix(gains.copyOf(), mute.copyOf(), solo.copyOf())

        fun toJson(): String = JSONObject().apply {
            put("g", JSONArray(gains.map { it.toDouble() }))
            put("m", JSONArray(mute.toList()))
            put("s", JSONArray(solo.toList()))
        }.toString()

        companion object {
            const val MAX_GAIN = 1.5f
            fun unity(n: Int) = Mix(FloatArray(n) { 1f }, BooleanArray(n), BooleanArray(n))

            /** Kotlin puro: JSON salvo → mistura com [n] stems (o que faltar/estiver fora da faixa vira 100%). */
            fun fromJson(json: String?, n: Int): Mix {
                val mix = unity(n)
                if (json.isNullOrBlank()) return mix
                runCatching {
                    val o = JSONObject(json)
                    val g = o.optJSONArray("g")
                    val m = o.optJSONArray("m")
                    val s = o.optJSONArray("s")
                    for (i in 0 until n) {
                        if (g != null && i < g.length()) {
                            val v = g.optDouble(i, 1.0).toFloat()
                            mix.gains[i] = if (v.isFinite()) v.coerceIn(0f, MAX_GAIN) else 1f
                        }
                        if (m != null && i < m.length()) mix.mute[i] = m.optBoolean(i, false)
                        if (s != null && i < s.length()) mix.solo[i] = s.optBoolean(i, false)
                    }
                }
                return mix
            }
        }
    }

    /** Ímã em 100% (±3%) e passos de 1%: fácil voltar ao som original com o dedo. */
    fun snapGain(v: Float): Float =
        if (kotlin.math.abs(v - 1f) <= 0.03f) 1f else (kotlin.math.round(v.coerceIn(0f, Mix.MAX_GAIN) * 100f) / 100f)

    fun loadMix(context: Context, songId: String, n: Int): Mix =
        Mix.fromJson(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(songId, null), n)

    fun saveMix(context: Context, songId: String, mix: Mix) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(songId, mix.toJson()).apply()
    }
}

/** v7.6.5 — regras puras da publicação dos stems da transcrição (testes JVM em StageV765Test). */
internal object StemsPublish {
    private const val MARGIN = 300L * 1024 * 1024

    /** Cabe 44,1 kHz provisório + 48 kHz final (fontes × VS) com 300 MB de folga? */
    fun hasRoom(freeBytes: Long, vsBytes: Long, sources: Int): Boolean {
        if (vsBytes <= 0 || sources <= 0) return false
        return freeBytes > needBytes(vsBytes, sources)
    }

    fun needBytes(vsBytes: Long, sources: Int): Long = vsBytes * sources * 2 + MARGIN

    /** v7.6.6: sobra de processo morto — provisório da transcrição (no cache) ou `.part` (na pasta dos stems). */
    fun isOrphan(name: String, isDirectory: Boolean, inStemsRoot: Boolean): Boolean =
        if (inStemsRoot) isDirectory && name.endsWith(".part")
        else (isDirectory && name == "stems_staging") || (!isDirectory && (name == "stems_staging.noroom" || name.endsWith(".f32.tmp")))

    enum class Why { PUBLISHED, ALREADY, NO_VS, NO_ROOM, REUSED, INCOMPLETE, FAILED }

    /** Linha do relatório sobre os stems de reprodução depois de uma transcrição pelo separador. */
    fun why(w: Why, stems: Int = 0, need: Long = 0L): String = when (w) {
        Why.PUBLISHED -> "Stems de reprodução: $stems prontos a partir da separação desta transcrição (sem separar de novo)."
        Why.ALREADY -> "Stems de reprodução: os $stems já prontos para este VS foram mantidos."
        Why.NO_VS -> "Stems de reprodução não publicados: VS ausente."
        Why.NO_ROOM -> String.format(java.util.Locale.US, "Stems de reprodução não publicados: faltou espaço livre para a cópia " +
            "estéreo (precisa de %.1f GB). Libere espaço e gere os stems no painel de stems.", need / 1_073_741_824.0)
        Why.REUSED -> "Stems de reprodução não publicados: esta transcrição reaproveitou a separação do cache (sem cópia " +
            "estéreo nova). Gere os stems no painel de stems."
        Why.INCOMPLETE -> "Stems de reprodução não publicados: a separação provisória ficou incompleta (stems de tamanhos diferentes)."
        Why.FAILED -> "Stems de reprodução não publicados: falha ao montar os stems 48 kHz (espaço cheio?)."
    }

    /** Todas as fontes gravadas, do mesmo tamanho e não vazias (separação inteira, sem corte no meio). */
    fun complete(lengths: List<Long>): Boolean =
        lengths.size >= 2 && lengths.all { it > 0 && it == lengths[0] } && lengths[0] % 4 == 0L
}
