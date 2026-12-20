package com.stagereaper.console

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * V7.5 (auditoria C8) — o workspace (setlist, bandas, biblioteca de VS com os mapas) saiu do SharedPreferences para
 * `files/workspace.json` com escrita atômica (temporário + fsync + rename): o app fechado no meio nunca deixa meio JSON,
 * e o XML de preferências não carrega mais um texto de MBs (o Android espera essa escrita a cada pausa da Activity).
 * Migração: sem o arquivo, lê a chave antiga, grava o arquivo, confere a leitura e só então apaga a chave.
 */
internal object WorkspaceStore {
    const val FILE_NAME = "workspace.json"
    const val LEGACY_PREFS = "stagereaper_prefs"
    const val LEGACY_KEY = "workspace_json"
    private val lock = Any()

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun read(context: Context): String? {
        val f = file(context)
        val fromFile = synchronized(lock) { if (f.isFile) runCatching { f.readText(Charsets.UTF_8) }.getOrNull() else null }
        if (!fromFile.isNullOrBlank()) return fromFile
        val prefs = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val legacy = prefs.getString(LEGACY_KEY, null) ?: return null
        if (write(context, legacy) && synchronized(lock) { runCatching { f.readText(Charsets.UTF_8) }.getOrNull() } == legacy) {
            prefs.edit().remove(LEGACY_KEY).apply()
        }
        return legacy
    }

    fun write(context: Context, json: String): Boolean = synchronized(lock) { atomicWrite(file(context), json) }

    /** Temporário no mesmo diretório + fsync + rename (troca atômica no mesmo volume). */
    fun atomicWrite(target: File, text: String): Boolean = runCatching {
        val dir = target.absoluteFile.parentFile ?: return false
        dir.mkdirs()
        val tmp = File(dir, target.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        tmp.renameTo(target) || (target.delete() && tmp.renameTo(target))
    }.getOrDefault(false)
}
