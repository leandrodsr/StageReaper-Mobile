package com.stagereaper.console

import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * v7.8b-1 — qual SoundFont está no sintetizador, com trava própria (separada da inicialização do runtime).
 *
 * Antes, quando o .sf2 do usuário falhava ao abrir (memória curta, arquivo em uso), o fallback chamava o mesmo caminho do
 * botão "timbres padrão": a SoundFont personalizada era APAGADA e o pacote escolhido, esquecido. Aqui [ensure] só lê as
 * escolhas salvas; quem grava ou apaga é uma ação do usuário ([userChange], [restoreDefault]).
 */
internal class SoundFontSession {
    interface Engine {
        fun hasSoundFont(): Boolean
        fun loadFile(file: File): Boolean
        fun loadDefault(): Boolean
    }

    /** Uma escolha salva; [usable] confere o arquivo antes de entregar ao sintetizador. */
    class Saved(val label: String, val file: File, val usable: () -> Boolean = { file.isFile })

    private val lock = Any()

    /** Sobe a cada ação do usuário: uma carga automática no meio do caminho desiste em vez de ler outro .sf2 à toa. */
    private val generation = AtomicInteger()

    @Volatile
    var name: String = ""
        private set

    fun ensure(engine: Engine, saved: () -> List<Saved>): Boolean {
        while (true) {
            val gen = generation.get()
            val done = synchronized(lock) { if (engine.hasSoundFont()) true else loadSaved(engine, saved()) { generation.get() == gen } }
            if (done != null) return done
        }
    }

    /** null = o usuário escolheu outra SoundFont durante a carga. */
    private fun loadSaved(engine: Engine, saved: List<Saved>, current: () -> Boolean): Boolean? {
        val options = saved.filter { it.usable() }
        for (option in options) {
            if (!current()) return null
            if (engine.loadFile(option.file)) {
                name = option.label
                return true
            }
        }
        if (!current()) return null
        val ok = engine.loadDefault()
        if (ok) name = if (options.isEmpty()) DEFAULT_LABEL else FALLBACK_LABEL
        return ok
    }

    /** Escolha do usuário: [load] carrega, grava a preferência e devolve o nome. Se falhar, a SoundFont anterior continua. */
    fun userChange(load: () -> String): String {
        generation.incrementAndGet()
        return synchronized(lock) { load().also { name = it } }
    }

    /** "Timbres padrão": [forgetSaved] (apagar o .sf2 do usuário) só roda depois que a SONiVOX carregou. */
    fun restoreDefault(engine: Engine, forgetSaved: () -> Unit): Boolean {
        generation.incrementAndGet()
        return synchronized(lock) {
            engine.loadDefault().also { ok -> if (ok) { name = DEFAULT_LABEL; forgetSaved() } }
        }
    }

    /** Recarrega a partir das escolhas salvas, mesmo já havendo uma SoundFont no sintetizador. */
    fun reload(engine: Engine, saved: () -> List<Saved>): Boolean {
        generation.incrementAndGet()
        return synchronized(lock) { loadSaved(engine, saved()) { true } ?: false }
    }

    companion object {
        const val DEFAULT_LABEL = "SONiVOX GM"
        const val FALLBACK_LABEL = "SONiVOX GM (temporária)"
    }
}
