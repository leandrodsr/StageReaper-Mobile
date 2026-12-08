package com.stagereaper.console

import org.json.JSONObject
import java.io.File
import java.util.zip.ZipException
import java.util.zip.ZipFile

/**
 * v7.1.9 (A3) — restauração do Backup .ZIP em duas fases, sem Android (testada em `BackupRestoreTest`).
 *
 * 1. [stage]: o .ZIP (já copiado para um arquivo) é aberto pelo diretório central — um arquivo truncado falha aqui,
 *    antes de tocar em qualquer coisa —, `workspace.json` tem de existir e ser JSON válido, o espaço livre tem de
 *    caber o conteúdo descompactado, e cada entrada é extraída para a pasta temporária com o CRC conferido.
 * 2. [commit]: só então os arquivos vão para os lugares definitivos.
 *
 * Se a fase 1 falhar, a biblioteca atual (VS, gravações, vídeos, partituras) fica exatamente como estava.
 */
object BackupRestore {
    const val WORKSPACE = "workspace.json"
    const val MIXER = "mixer_prefs.json"
    private const val MAX_JSON_BYTES = 64L * 1024 * 1024
    private const val SPACE_MARGIN = 32L * 1024 * 1024

    class Staged(val dir: File, val workspaceJson: String, val mixerJson: String?, val media: List<Pair<String, File>>)

    /** Nome de entrada aceitável: relativo, sem "..", sem barra invertida nem caractere de controle. */
    fun safeEntryName(name: String): Boolean =
        name.isNotBlank() && !name.startsWith("/") && !name.contains('\\') && name.split('/').none { it == ".." || it == "." } &&
            name.none { it.code < 32 } && name.length <= 512

    /**
     * Fase 1. [freeBytes] = espaço livre no destino. Lança [IllegalStateException] com mensagem legível;
     * a pasta temporária é apagada em caso de falha.
     */
    fun stage(zip: File, stagingDir: File, freeBytes: () -> Long): Staged {
        stagingDir.mkdirs()
        try {
            val zf = try { ZipFile(zip) } catch (e: ZipException) {
                throw IllegalStateException("Backup .ZIP corrompido ou incompleto (cópia interrompida?). Nada foi alterado.", e)
            } catch (e: java.io.IOException) {
                throw IllegalStateException("Não foi possível abrir o Backup .ZIP. Nada foi alterado.", e)
            }
            zf.use { z ->
                val entries = z.entries().toList().filter { !it.isDirectory }
                val ws = entries.firstOrNull { it.name == WORKSPACE }
                    ?: throw IllegalStateException("Arquivo ZIP inválido: workspace.json não encontrado. Nada foi alterado.")
                val total = entries.sumOf { maxOf(0L, it.size) }
                if (freeBytes() < total + SPACE_MARGIN)
                    throw IllegalStateException("Espaço insuficiente para restaurar (${total / 1_048_576} MB). Nada foi alterado.")
                fun readJson(e: java.util.zip.ZipEntry): String {
                    if (e.size > MAX_JSON_BYTES) throw IllegalStateException("${e.name} grande demais. Nada foi alterado.")
                    return z.getInputStream(e).use { it.readBytes() }.toString(Charsets.UTF_8)
                }
                val wsJson = try { readJson(ws) } catch (e: ZipException) {
                    throw IllegalStateException("workspace.json corrompido no Backup. Nada foi alterado.", e)
                }
                try { JSONObject(wsJson) } catch (e: Exception) {
                    throw IllegalStateException("workspace.json ilegível no Backup. Nada foi alterado.", e)
                }
                val mixer = entries.firstOrNull { it.name == MIXER }?.let { runCatching { readJson(it) }.getOrNull() }
                val media = ArrayList<Pair<String, File>>()
                entries.forEachIndexed { i, e ->
                    if (e.name == WORKSPACE || e.name == MIXER || !safeEntryName(e.name)) return@forEachIndexed
                    val out = File(stagingDir, "e$i.bin")
                    try {
                        z.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it, 64 * 1024) } }
                    } catch (ex: java.io.IOException) {
                        // CRC errado / dados cortados no meio de uma entrada
                        throw IllegalStateException("Backup .ZIP corrompido em ${e.name}. Nada foi alterado.", ex)
                    }
                    media.add(e.name to out)
                }
                return Staged(stagingDir, wsJson, mixer, media)
            }
        } catch (t: Throwable) {
            stagingDir.deleteRecursively()
            throw t
        }
    }

    /**
     * Fase 2: entrega cada arquivo extraído a [install] (nome da entrada → arquivo temporário), que o põe no lugar
     * certo. Devolve quantos foram instalados. A pasta temporária é apagada no fim.
     */
    fun commit(staged: Staged, install: (entryName: String, file: File) -> Boolean): Int {
        try {
            var n = 0
            for ((name, f) in staged.media) if (runCatching { install(name, f) }.getOrDefault(false)) n++
            return n
        } finally {
            staged.dir.deleteRecursively()
        }
    }

    /** Move (ou copia, entre partições) um arquivo extraído para o destino, substituindo de uma vez. */
    fun place(src: File, target: File): Boolean {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.restore")
        tmp.delete()
        if (!src.renameTo(tmp)) {
            src.inputStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
        }
        target.delete()
        return tmp.renameTo(target)
    }
}
