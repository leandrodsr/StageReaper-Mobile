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
    const val EDITED_FILE = "score.gp"
    const val CIFRA_FILE = "cifra.txt"
    /** v6.4: linha do tempo da cifra gerada pela transcrição (modo Cifra Club sincronizado). */
    const val CIFRA_SYNC_FILE = "cifra_sync.json"
    /** v7.8.5-1: transposição e capo da cifra (opcional: sem o arquivo, tom original e sem capo). */
    const val CIFRA_TONE_FILE = "cifra_tom.json"
    /** Partitura como a IA entregou; as edições vão para [EDITED_FILE]. */
    const val AI_ORIGINAL_FILE = "$SOURCE_BASENAME.gp"
    /** v7.4: grade neural (Beat This!) usada pela transcrição — mesmo formato do .beatmap v5, só para o cursor. */
    const val GRID_FILE = "grid.json"
    private val CIFRA_EXTENSIONS = setOf("cho", "chordpro", "chopro", "crd", "pro", "txt")
    private const val MAX_IMPORT_BYTES = 20L * 1024L * 1024L
    private val SAFE_SEGMENT = Regex("^[A-Za-z0-9._-]{1,128}$")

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

    /** V7.7.3: o arquivo da partitura (chave do [ScoreCache]). */
    fun sourceFile(context: Context, meta: StudioScoreMeta): File? =
        songDir(context, meta.songId)?.let { File(it, meta.sourceFileName) }?.takeIf { it.isFile }

    fun readSource(context: Context, meta: StudioScoreMeta): ByteArray? {
        val dir = songDir(context, meta.songId) ?: return null
        val file = File(dir, meta.sourceFileName)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    /** Lê a partitura com o alphaTab (detecção automática do formato). Rodar fora da UI thread. */
    fun parseScore(bytes: ByteArray): Score {
        StudioAlphaTabCompat.ensure()
        val score = ScoreLoader.loadScoreFromBytes(Uint8Array(bytes.asUByteArray()), Settings())
        StudioAlphaTabCompat.repairTempos(score)
        return score
    }

    fun loadScore(context: Context, meta: StudioScoreMeta): Result<Score> = runCatching {
        val bytes = readSource(context, meta) ?: error("Arquivo da partitura não encontrado")
        parseScore(bytes)
    }

    /** O que um arquivo importado virou. */
    sealed class ImportKind {
        data class ScoreImported(val meta: StudioScoreMeta, val score: Score) : ImportKind()
        data class CifraImported(val lines: List<String>) : ImportKind()
    }

    /**
     * Importa um arquivo para a música [songId], decidindo pelo conteúdo/extensão:
     * partitura (GP3–GP8, MusicXML), MIDI (.mid → partitura gerada) ou cifra (ChordPro/TXT).
     * Valida ANTES de gravar e só então substitui o projeto anterior. Rodar fora da UI thread.
     */
    fun importFromUri(context: Context, songId: String, uri: Uri): Result<ImportKind> = runCatching {
        val displayName = queryDisplayName(context, uri) ?: "arquivo"
        val bytes = context.contentResolver.openInputStream(uri)?.use { readLimited(it) }
            ?: error("Não foi possível abrir o arquivo")
        importBytes(context, songId, bytes, displayName)
    }

    fun importBytes(context: Context, songId: String, bytes: ByteArray, displayName: String): ImportKind {
        val dir = songDir(context, songId) ?: error("Música inválida para o Estúdio")
        require(bytes.isNotEmpty()) { "Arquivo vazio" }
        val ext = displayName.substringAfterLast('.', "").lowercase()

        if (StudioMidiImport.isMidi(bytes) || ext == "mid" || ext == "midi") {
            val parsed = runCatching { StudioMidiImport.parse(bytes) }.getOrElse { error("MIDI inválido: ${it.message}") }
            val built = StudioMidiImport.toScore(parsed, displayName.substringBeforeLast('.'), "")
            val gp = StudioEditor.exportGp(built)
            val score = parseScore(gp)
            replaceSources(dir, "$SOURCE_BASENAME.mid", bytes)
            writeAtomic(File(dir, EDITED_FILE), gp)
            return ImportKind.ScoreImported(saveNewMeta(context, songId, EDITED_FILE, displayName, StudioScoreFormat.MIDI, score), score)
        }

        if (ext in CIFRA_EXTENSIONS || (StudioScoreFormat.fromExtension(ext) == null && looksLikeText(bytes) &&
                guessFormat(bytes) != StudioScoreFormat.MUSICXML)) {
            val text = decodeText(bytes)
            val sheet = StudioChordPro.parse(text)
            require(sheet.lines.any { it.isNotBlank() }) { "A cifra está vazia" }
            saveCifra(context, songId, sheet.lines)
            File(dir, CIFRA_TONE_FILE).delete() // outra cifra pode estar em outro tom: começa do original
            return ImportKind.CifraImported(sheet.lines)
        }

        val score = runCatching { parseScore(bytes) }.getOrElse {
            error("Formato não reconhecido. Use Guitar Pro (.gp3 a .gp), MusicXML, MIDI (.mid) ou cifra (.cho/.txt).")
        }
        require(score.tracks.length > 0.0 && score.masterBars.length > 0.0) { "A partitura não tem faixas ou compassos" }
        val format = StudioScoreFormat.fromExtension(ext) ?: guessFormat(bytes)
        val safeExt = ext.takeIf { StudioScoreFormat.fromExtension(it) != null } ?: "bin"
        val sourceName = "$SOURCE_BASENAME.$safeExt"
        replaceSources(dir, sourceName, bytes)
        val meta = saveNewMeta(context, songId, sourceName, displayName, format, score).let { m ->
            if (ScoreSync.looksLikePickupBar(score)) m.copy(barOffset = -1, originalBarOffset = -1).also { saveMeta(context, it) } else m
        }
        return ImportKind.ScoreImported(meta, score)
    }

    /**
     * v7.4: grava a partitura gerada pela transcrição (canônica em `score.gp`), com o deslocamento de compassos
     * calculado na grade do `.beatmap` e a chave MISTO (synth + VS) para conferir de ouvido. A cifra gerada
     * substitui a da música quando [cifra] não é null.
     */
    fun saveTranscription(
        context: Context, songId: String, built: Score, displayName: String, barOffset: Int, cifra: List<String>?,
        gridJson: String? = null, cifraSync: CifraSync? = null
    ): ImportKind.ScoreImported {
        val dir = songDir(context, songId) ?: error("Música inválida para o Estúdio")
        val gp = StudioEditor.exportGp(built)
        val score = parseScore(gp)
        replaceSources(dir, "$SOURCE_BASENAME.gp", gp)
        writeAtomic(File(dir, EDITED_FILE), gp)
        // v7.6.5: sem grade própria nesta transcrição, a grid.json da anterior não pode continuar ditando a sincronia
        if (gridJson != null) writeAtomic(File(dir, GRID_FILE), gridJson.toByteArray(Charsets.UTF_8)) else File(dir, GRID_FILE).delete()
        val meta = saveNewMeta(context, songId, EDITED_FILE, displayName, StudioScoreFormat.TRANSCRIPTION, score).copy(
            barOffset = barOffset.coerceIn(-StudioScoreMeta.BAR_OFFSET_LIMIT, StudioScoreMeta.BAR_OFFSET_LIMIT),
            originalBarOffset = barOffset.coerceIn(-StudioScoreMeta.BAR_OFFSET_LIMIT, StudioScoreMeta.BAR_OFFSET_LIMIT),
            audioMode = StudioAudioMode.MIXED
        )
        if (!saveMeta(context, meta)) error("Falha ao salvar o projeto")
        if (cifra != null) saveCifra(context, songId, cifra, cifraSync)
        return ImportKind.ScoreImported(meta, score)
    }

    /** Grava a versão editada (`score.gp`, canônica a partir da 7.3) e aponta o projeto para ela. */
    fun saveEdited(context: Context, meta: StudioScoreMeta, gpBytes: ByteArray): StudioScoreMeta? {
        val dir = songDir(context, meta.songId) ?: return null
        return runCatching {
            writeAtomic(File(dir, EDITED_FILE), gpBytes)
            val next = meta.copy(sourceFileName = EDITED_FILE)
            if (!saveMeta(context, next)) error("meta")
            next
        }.getOrNull()
    }

    /** v7.8.5-1: a transcrição desta música ainda tem o original da IA guardado? */
    fun hasAiOriginal(context: Context, meta: StudioScoreMeta): Boolean =
        meta.format == StudioScoreFormat.TRANSCRIPTION && songDir(context, meta.songId)?.let { File(it, AI_ORIGINAL_FILE).isFile } == true

    fun readAiOriginal(context: Context, meta: StudioScoreMeta): ByteArray? = songDir(context, meta.songId)?.let { aiOriginal(it, meta) }

    /** Só lê: quem grava a versão restaurada é [saveEdited], em `score.gp`. O original nunca é tocado. */
    internal fun aiOriginal(dir: File, meta: StudioScoreMeta): ByteArray? {
        val f = File(dir, AI_ORIGINAL_FILE)
        if (meta.format != StudioScoreFormat.TRANSCRIPTION || !f.isFile) return null
        return runCatching { f.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /** Grade própria da partitura (transcrição com grade neural) ou null = usa o .beatmap do VS. */
    fun loadGridOverride(context: Context, songId: String): String? {
        val dir = songDir(context, songId) ?: return null
        val f = File(dir, GRID_FILE)
        return if (f.isFile) runCatching { f.readText(Charsets.UTF_8) }.getOrNull() else null
    }

    // ---------------- Cifra ----------------

    fun loadCifra(context: Context, songId: String): List<String>? {
        val dir = songDir(context, songId) ?: return null
        val f = File(dir, CIFRA_FILE)
        return if (f.isFile) runCatching { f.readText(Charsets.UTF_8).lines() }.getOrNull() else null
    }

    /** [sync]: linha do tempo da cifra transcrita; cifra importada/colada (sync null) apaga a linha do tempo antiga. */
    fun saveCifra(context: Context, songId: String, lines: List<String>, sync: CifraSync? = null): Boolean {
        val dir = songDir(context, songId) ?: return false
        return runCatching {
            dir.mkdirs()
            writeAtomic(File(dir, CIFRA_FILE), lines.joinToString("\n").toByteArray(Charsets.UTF_8))
            val sf = File(dir, CIFRA_SYNC_FILE)
            if (sync != null) writeAtomic(sf, sync.toJson().toByteArray(Charsets.UTF_8)) else if (sf.exists()) sf.delete()
            true
        }.getOrDefault(false)
    }

    fun loadCifraSync(context: Context, songId: String): CifraSync? {
        val dir = songDir(context, songId) ?: return null
        val f = File(dir, CIFRA_SYNC_FILE)
        return if (f.isFile) runCatching { f.readText(Charsets.UTF_8) }.getOrNull()?.let { CifraSync.fromJson(it) } else null
    }

    fun deleteCifra(context: Context, songId: String): Boolean {
        val dir = songDir(context, songId) ?: return false
        File(dir, CIFRA_SYNC_FILE).let { if (it.exists()) it.delete() }
        File(dir, CIFRA_TONE_FILE).delete()
        return File(dir, CIFRA_FILE).let { !it.exists() || it.delete() }
    }

    internal fun loadCifraTone(context: Context, songId: String): CifraTone = songDir(context, songId)?.let { readTone(it) } ?: CifraTone()

    internal fun saveCifraTone(context: Context, songId: String, tone: CifraTone): Boolean {
        val dir = songDir(context, songId) ?: return false
        return runCatching { writeTone(dir, tone) }.isSuccess
    }

    internal fun readTone(dir: File): CifraTone {
        val f = File(dir, CIFRA_TONE_FILE)
        return (if (f.isFile) runCatching { f.readText(Charsets.UTF_8) }.getOrNull()?.let { CifraTone.fromJson(it) } else null) ?: CifraTone()
    }

    internal fun writeTone(dir: File, tone: CifraTone) {
        if (tone == CifraTone()) File(dir, CIFRA_TONE_FILE).delete()
        else writeAtomic(File(dir, CIFRA_TONE_FILE), tone.toJson().toByteArray(Charsets.UTF_8))
    }

    private fun saveNewMeta(
        context: Context, songId: String, sourceName: String, displayName: String,
        format: StudioScoreFormat, score: Score
    ): StudioScoreMeta {
        val meta = StudioScoreMeta(
            songId = songId,
            sourceFileName = sourceName,
            originalFileName = displayName,
            format = format,
            title = score.title,
            artist = score.artist,
            displayedTrackIndex = 0
        )
        if (!saveMeta(context, meta)) error("Falha ao salvar o projeto")
        return meta
    }

    /** Substitui o arquivo-fonte (e descarta uma edição antiga: nova importação = projeto novo). */
    private fun replaceSources(dir: File, sourceName: String, bytes: ByteArray) {
        dir.mkdirs()
        val tmp = File(dir, "$sourceName.tmp")
        FileOutputStream(tmp).use { it.write(bytes) }
        dir.listFiles()?.forEach { f ->
            if ((f.name.startsWith("$SOURCE_BASENAME.") || f.name == EDITED_FILE || f.name == GRID_FILE) && f.name != tmp.name) f.delete()
        }
        val target = File(dir, sourceName)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(tmp).use { it.write(bytes) }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun looksLikeText(bytes: ByteArray): Boolean {
        val n = minOf(bytes.size, 2048)
        var bad = 0
        for (i in 0 until n) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return false
            if (b < 9 || (b in 14..31)) bad++
        }
        return bad * 50 < n
    }

    private fun decodeText(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        return if (utf8.contains('\uFFFD')) String(bytes, Charsets.ISO_8859_1) else utf8
    }

    /** Remove a partitura (fonte, edição e metadados); a cifra da música é mantida, com o tom e a linha do tempo dela. */
    fun deleteProject(context: Context, songId: String): Boolean {
        // V7.5 (S25 G5): stems da IA da música (pasta persistente) saem com a partitura
        runCatching { StemCache.deleteSong(context, songId) }
        val dir = songDir(context, songId) ?: return false
        return !dir.exists() || clearProject(dir)
    }

    internal fun clearProject(dir: File): Boolean {
        val keep = if (File(dir, CIFRA_FILE).isFile) setOf(CIFRA_FILE, CIFRA_TONE_FILE, CIFRA_SYNC_FILE) else emptySet()
        var ok = true
        dir.listFiles()?.forEach { f -> if (f.name !in keep && !f.delete()) ok = false }
        return ok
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
            if (total > MAX_IMPORT_BYTES) error("Arquivo grande demais (máx. 20 MB)")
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
