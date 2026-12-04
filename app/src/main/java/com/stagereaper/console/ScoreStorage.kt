package com.stagereaper.console

import alphaTab.Settings
import alphaTab.core.ecmaScript.Uint8Array
import alphaTab.importer.ScoreLoader
import alphaTab.model.Score
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * v7.0 Estúdio — armazenamento dos projetos de partitura (`filesDir/studio/<songId>/`).
 *
 * Cada música tem no máximo um projeto: o arquivo-fonte importado (preservado byte a byte) e o
 * `score.meta.json`. Nada aqui toca no VS, no `.beatmap` ou no `workspace.json`.
 */
object ScoreStorage {
    const val ROOT_DIR = "studio"
    const val META_FILE = "score.meta.json"
    private const val SOURCE_BASENAME = "source"
    private const val MAX_IMPORT_BYTES = 20L * 1024L * 1024L
    private val SAFE_SEGMENT = Regex("^[A-Za-z0-9._-]{1,128}$")

    sealed class ImportResult {
        data class Success(val meta: StudioScoreMeta, val score: Score) : ImportResult()
        data class Failure(val message: String) : ImportResult()
    }

    fun rootDir(context: Context): File = File(context.filesDir, ROOT_DIR)

    /** Pasta do projeto, ou null se o id não for um nome de pasta seguro (UUID do Setlist). */
    fun songDir(context: Context, songId: String): File? {
        if (!SAFE_SEGMENT.matches(songId) || songId == "." || songId == "..") return null
        return File(rootDir(context), songId)
    }

    fun loadMeta(context: Context, songId: String): StudioScoreMeta? {
        val dir = songDir(context, songId) ?: return null
        val file = File(dir, META_FILE)
        if (!file.isFile) return null
        return runCatching { StudioScoreMeta.fromJson(JSONObject(file.readText(Charsets.UTF_8))) }
            .getOrNull()
            ?.takeIf { it.songId == songId && File(dir, it.sourceFileName).isFile }
    }

    fun saveMeta(context: Context, meta: StudioScoreMeta): Boolean {
        val dir = songDir(context, meta.songId) ?: return false
        return runCatching {
            dir.mkdirs()
            val tmp = File(dir, "$META_FILE.tmp")
            tmp.writeText(meta.toJson().toString(2), Charsets.UTF_8)
            val target = File(dir, META_FILE)
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun readSource(context: Context, meta: StudioScoreMeta): ByteArray? {
        val dir = songDir(context, meta.songId) ?: return null
        val file = File(dir, meta.sourceFileName)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    /** Lê a partitura com o alphaTab (detecção automática do formato). Rodar fora da UI thread. */
    fun parseScore(bytes: ByteArray): Score =
        ScoreLoader.loadScoreFromBytes(Uint8Array(bytes.asUByteArray()), Settings())

    fun loadScore(context: Context, meta: StudioScoreMeta): Result<Score> = runCatching {
        val bytes = readSource(context, meta) ?: error("Arquivo da partitura não encontrado")
        parseScore(bytes)
    }

    /**
     * Importa um arquivo de partitura para a música [songId]: valida com o alphaTab ANTES de gravar e só
     * então substitui o projeto anterior. Rodar fora da UI thread.
     */
    fun importFromUri(context: Context, songId: String, uri: Uri): ImportResult {
        val dir = songDir(context, songId) ?: return ImportResult.Failure("Música inválida para o Estúdio")
        val displayName = queryDisplayName(context, uri) ?: "partitura"
        val ext = displayName.substringAfterLast('.', "").lowercase()

        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { readLimited(it) }
        }.getOrElse { return ImportResult.Failure(it.message ?: "Falha ao ler o arquivo") }
            ?: return ImportResult.Failure("Não foi possível abrir o arquivo")
        if (bytes.isEmpty()) return ImportResult.Failure("Arquivo vazio")

        val score = runCatching { parseScore(bytes) }.getOrElse {
            return ImportResult.Failure(
                "Formato não reconhecido. Use Guitar Pro (.gp3 a .gp) ou MusicXML (.musicxml/.mxl/.xml)."
            )
        }
        if (score.tracks.length <= 0.0 || score.masterBars.length <= 0.0) {
            return ImportResult.Failure("A partitura não tem faixas ou compassos")
        }

        val format = StudioScoreFormat.fromExtension(ext) ?: guessFormat(bytes)
        val safeExt = ext.takeIf { StudioScoreFormat.fromExtension(it) != null } ?: "bin"
        val sourceName = "$SOURCE_BASENAME.$safeExt"

        return runCatching<ImportResult> {
            dir.mkdirs()
            val tmp = File(dir, "$sourceName.tmp")
            FileOutputStream(tmp).use { it.write(bytes) }
            // Remove fontes antigas com outra extensão antes de promover a nova
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith("$SOURCE_BASENAME.") && f.name != tmp.name) f.delete()
            }
            val target = File(dir, sourceName)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            val meta = StudioScoreMeta(
                songId = songId,
                sourceFileName = sourceName,
                originalFileName = displayName,
                format = format,
                title = score.title,
                artist = score.artist,
                displayedTrackIndex = 0,
                barOffset = if (ScoreSync.looksLikePickupBar(score)) -1 else 0
            )
            if (!saveMeta(context, meta)) error("Falha ao salvar o projeto")
            ImportResult.Success(meta, score)
        }.getOrElse { ImportResult.Failure(it.message ?: "Falha ao salvar a partitura") }
    }

    fun deleteProject(context: Context, songId: String): Boolean {
        val dir = songDir(context, songId) ?: return false
        return !dir.exists() || dir.deleteRecursively()
    }

    // ------------------------------------------------------------------
    // Backup .ZIP (entradas "studio/<songId>/<arquivo>")
    // ------------------------------------------------------------------

    /** Arquivos dos projetos para o Backup .ZIP: pares (caminho no ZIP, arquivo). */
    fun backupEntries(context: Context): List<Pair<String, File>> {
        val root = rootDir(context)
        val out = mutableListOf<Pair<String, File>>()
        root.listFiles()?.forEach { songDir ->
            if (!songDir.isDirectory || !SAFE_SEGMENT.matches(songDir.name)) return@forEach
            songDir.listFiles()?.forEach { f ->
                if (f.isFile && SAFE_SEGMENT.matches(f.name) && !f.name.endsWith(".tmp")) {
                    out.add("$ROOT_DIR/${songDir.name}/${f.name}" to f)
                }
            }
        }
        return out
    }

    /**
     * Restaura uma entrada "studio/<songId>/<arquivo>" do Backup .ZIP. Recusa caminhos com outros níveis
     * ou nomes inseguros (proteção contra zip-slip). Retorna true se gravou.
     */
    fun restoreBackupEntry(context: Context, entryName: String, input: InputStream): Boolean {
        val parts = entryName.split('/')
        if (parts.size != 3 || parts[0] != ROOT_DIR) return false
        val songId = parts[1]
        val fileName = parts[2]
        if (!SAFE_SEGMENT.matches(fileName) || fileName == "." || fileName == "..") return false
        val dir = songDir(context, songId) ?: return false
        return runCatching {
            dir.mkdirs()
            FileOutputStream(File(dir, fileName)).use { fos -> input.copyTo(fos, bufferSize = 16 * 1024) }
            true
        }.getOrDefault(false)
    }

    // ------------------------------------------------------------------

    private fun readLimited(input: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_IMPORT_BYTES) error("Arquivo grande demais para uma partitura (máx. 20 MB)")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun guessFormat(bytes: ByteArray): StudioScoreFormat {
        val head = String(bytes, 0, minOf(bytes.size, 512), Charsets.ISO_8859_1)
        return if (head.contains("<?xml") || head.contains("<score-partwise") || head.contains("<score-timewise")) {
            StudioScoreFormat.MUSICXML
        } else {
            StudioScoreFormat.GUITAR_PRO
        }
    }
}
