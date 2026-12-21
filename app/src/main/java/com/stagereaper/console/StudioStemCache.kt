package com.stagereaper.console

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * V7.5 (S25 G5) — stems da IA (HTDemucs) guardados para "Reaproveitar stems já separados".
 *
 * Antes ficavam em `cacheDir/studio_tx/<música>/neural_*`: o Android apaga o cache quando falta espaço e a separação
 * (348–463 s no S25) rodava de novo sem aviso (A Vila, 21/12). Agora ficam em pasta privada persistente
 * (`filesDir/studio_neural_stems/<música>/neural_<pacote>`), com carimbo de nome + tamanho + DATA do VS + sha do
 * pacote e conferência dos arquivos (todas as fontes com o mesmo tamanho > 0 e `drums_44k.f32` não vazio).
 * Saem com "Apagar pacote", "Apagar stems" e com a exclusão da partitura da música.
 */
object StemCache {
    private const val ROOT = "studio_neural_stems"
    const val STAMP = "stamp.json"

    fun root(context: Context): File = File(context.filesDir, ROOT)

    private fun safe(songId: String) = songId.replace(Regex("[^A-Za-z0-9._-]"), "_")

    fun dirName(pack: StudioModelStore.Pack) = "neural_${pack.name.lowercase(Locale.ROOT)}"

    /** Pasta dos stems da música/pacote; migra (rename) a pasta antiga do cache na primeira vez. */
    fun dir(context: Context, songId: String, pack: StudioModelStore.Pack): File {
        val d = File(File(root(context), safe(songId)), dirName(pack))
        if (!d.exists()) {
            val legacy = File(StudioTranscriber.workDir(context, songId), dirName(pack))
            if (legacy.isDirectory) runCatching { d.parentFile?.mkdirs(); legacy.renameTo(d) }
        }
        return d
    }

    fun stampJson(vs: File, pack: StudioModelStore.Pack): String = JSONObject().apply {
        put("vs", vs.name); put("bytes", vs.length()); put("mtime", vs.lastModified()); put("sha", pack.sha256)
    }.toString()

    /**
     * Regra pura do carimbo + integridade. Carimbo antigo (sem "mtime") vale se nome/tamanho/sha batem — a data é
     * gravada na primeira conferência ([needsMtime]).
     */
    fun valid(stamp: JSONObject, vsName: String, vsBytes: Long, vsMtime: Long, sha: String, sourceSizes: List<Long>, drums44Bytes: Long): Boolean {
        if (stamp.optString("vs") != vsName || stamp.optLong("bytes", -1) != vsBytes || stamp.optString("sha") != sha) return false
        if (stamp.has("mtime") && stamp.optLong("mtime") != vsMtime) return false
        if (sourceSizes.isEmpty() || sourceSizes.any { it <= 0L } || sourceSizes.distinct().size != 1) return false
        return drums44Bytes > 0L
    }

    fun needsMtime(stamp: JSONObject): Boolean = !stamp.has("mtime")

    fun isValid(context: Context, songId: String, pack: StudioModelStore.Pack, vsPcmPath: String?, drums44Name: String): Boolean {
        if (vsPcmPath == null) return false
        val d = dir(context, songId, pack)
        val stampFile = File(d, STAMP)
        if (!stampFile.isFile) return false
        val vs = File(vsPcmPath)
        return runCatching {
            val o = JSONObject(stampFile.readText())
            val ok = valid(o, vs.name, vs.length(), vs.lastModified(), pack.sha256,
                pack.sources.map { File(d, "$it.f32").let { f -> if (f.isFile) f.length() else 0L } },
                File(d, drums44Name).let { if (it.isFile) it.length() else 0L })
            if (ok && needsMtime(o)) stampFile.writeText(stampJson(vs, pack))
            ok
        }.getOrDefault(false)
    }

    fun deleteSong(context: Context, songId: String) {
        File(root(context), safe(songId)).deleteRecursively()
        for (p in listOf(StudioModelStore.Pack.HD, StudioModelStore.Pack.FAST))
            File(StudioTranscriber.workDir(context, songId), dirName(p)).deleteRecursively()
    }

    fun deletePack(context: Context, pack: StudioModelStore.Pack) {
        root(context).listFiles()?.forEach { File(it, dirName(pack)).deleteRecursively() }
    }
}
