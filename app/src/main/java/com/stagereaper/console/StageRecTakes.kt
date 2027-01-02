package com.stagereaper.console

import android.content.Context
import java.io.File
import java.io.RandomAccessFile

/**
 * v7.8c-ui — de que fontes cada gravação foi feita ("VS · ST", "Entrada+VS · MN · Mix"), para diferenciar takes da mesma música.
 * Fica fora do projeto, por nome de arquivo: some sem prejuízo se as preferências forem limpas.
 */
internal object RecTakes {
    private const val PREFS = "stagereaper_rec_takes"

    /** O take que está sendo gravado: etiqueta e os arquivos que já existiam. */
    private var pending: Pair<String, Set<String>>? = null

    /** Puro/Mixado só muda o som da entrada: sem ela no arquivo, a etiqueta não o cita. */
    fun tag(s: RecSources, stereo: Boolean, mixed: Boolean): String = listOfNotNull(
        listOfNotNull("Entrada".takeIf { s.input }, "VS".takeIf { s.vs }, "Click".takeIf { s.click }).joinToString("+"),
        if (stereo) "ST" else "MN", "Mix".takeIf { mixed && s.input }
    ).joinToString(" · ")

    fun begin(tag: String, known: Collection<String>) { pending = tag to known.toSet() }

    /** As etiquetas depois de uma mudança na lista: os arquivos novos ganham a do take e as dos apagados saem. */
    fun settle(saved: Map<String, String>, names: Collection<String>): Map<String, String> {
        val p = pending
        val fresh = if (p == null) emptyList() else names.filter { it !in p.second }
        if (fresh.isNotEmpty()) pending = null
        return saved.filterKeys { it in names } + fresh.associateWith { p!!.first }
    }

    fun load(context: Context): Map<String, String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    fun save(context: Context, tags: Map<String, String>) {
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
        tags.forEach { (k, v) -> e.putString(k, v) }
        e.apply()
    }

    /** Gravação antiga, sem etiqueta: só o que o próprio WAV diz. */
    fun fromHeader(file: File): String? = runCatching {
        RandomAccessFile(file, "r").use { it.seek(22); it.read() }
    }.getOrNull()?.let { ch -> when (ch) { 1 -> "MN"; 2 -> "ST"; else -> null } }
}
