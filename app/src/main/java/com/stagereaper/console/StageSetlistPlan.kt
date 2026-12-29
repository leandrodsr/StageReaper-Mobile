package com.stagereaper.console

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** v7.8d-1 — números do repertório. Só leem o vínculo manual que já existe: nada aqui procura ou cria VS. */
internal object SetlistPlan {
    const val NOTE_MAX = 60

    class Totals(val songs: Int, val ready: Int, val seconds: Double)

    fun totals(band: BandProfile): Totals {
        val lib = band.vsLibrary.associateBy { it.id }
        val linked = band.songs.mapNotNull { s -> s.vsTrackId?.let { lib[it] } }
        return Totals(band.songs.size, linked.size, linked.sumOf { it.durationSec.toDouble().takeIf { d -> d.isFinite() && d > 0.0 } ?: 0.0 })
    }

    fun durationText(seconds: Double): String {
        val min = Math.round(seconds / 60.0).toInt()
        return when {
            seconds <= 0.0 -> "0 min"
            min < 1 -> "menos de 1 min"
            min < 60 -> "$min min"
            min % 60 == 0 -> "${min / 60} h"
            else -> "${min / 60} h ${min % 60} min"
        }
    }

    /** Duração sem espaços, para o cabeçalho: "28 min", "2h", "2h45". */
    fun durationShort(seconds: Double): String {
        val min = Math.round(seconds / 60.0).toInt()
        return when {
            seconds <= 0.0 -> "0 min"
            min < 1 -> "<1 min"
            min < 60 -> "$min min"
            min % 60 == 0 -> "${min / 60}h"
            else -> "${min / 60}h" + (min % 60).toString().padStart(2, '0')
        }
    }

    /** "7/40 prontas · 28 min (7 VS)" (faltando VS, o tempo é só o das prontas). Cabe em pé no S25 com 3 botões ao lado. */
    fun summary(t: Totals): String {
        val ready = "${t.ready}/${t.songs} prontas"
        return if (t.ready == 0) ready else ready + " · " + durationShort(t.seconds) + if (t.ready < t.songs) " (${t.ready} VS)" else ""
    }

    /** O que a linha de ação da música selecionada oferece. Só lê o vínculo manual; nunca cria. */
    enum class StageLink { PALCO, RECORDING, CLICK_ONLY }

    fun stageLink(song: SetlistSong, band: BandProfile, hasRecording: Boolean): StageLink = when {
        SongSettings.linkedVs(song, band) != null -> StageLink.PALCO
        hasRecording -> StageLink.RECORDING
        else -> StageLink.CLICK_ONLY
    }

    fun cleanNote(raw: String): String = raw.replace(Regex("\\s+"), " ").trim().take(NOTE_MAX).trim()

    /** 3ª linha do card: a seção (só na música aberta) e a nota. */
    fun cardLine(section: String?, note: String): String? =
        listOfNotNull(section?.let { "▶ $it" }, note.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { null }

    /** Troca a música com a vizinha ([delta] = −1 sobe, +1 desce); nas pontas não faz nada. */
    fun move(songs: List<SetlistSong>, id: String, delta: Int): List<SetlistSong> {
        val i = songs.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in songs.indices) return songs
        return songs.toMutableList().also { it.add(j, it.removeAt(i)) }
    }
}

/**
 * v7.8d-1 — Desfazer da última remoção ou reordenação. Guarda a ordem e a música removida, não uma cópia inteira: o que
 * mudou depois (BPM, letra, músicas novas) continua valendo ao desfazer.
 */
internal object SetlistUndo {
    class Step(val label: String, val bandId: String, val order: List<String>, val removed: SetlistSong?, val wasActive: Boolean)

    var last by mutableStateOf<Step?>(null)
        private set

    fun removed(band: BandProfile, song: SetlistSong, activeId: String?) {
        last = Step("“${song.title.ifBlank { "Sem título" }}” removida", band.id, band.songs.map { it.id }, song, song.id == activeId)
    }

    /** Várias setas seguidas são uma mudança só: vale a ordem de antes da primeira. */
    fun moved(band: BandProfile) {
        val l = last
        if (l != null && l.bandId == band.id && l.removed == null) return
        last = Step("Ordem alterada", band.id, band.songs.map { it.id }, null, false)
    }

    fun clear() { last = null }

    fun undo(ws: StageWorkspace): StageWorkspace {
        val s = last ?: return ws
        last = null
        return ws.copy(
            bands = ws.bands.map { if (it.id == s.bandId) restore(it, s) else it },
            activeSongId = if (s.wasActive && ws.activeBandId == s.bandId) s.removed?.id else ws.activeSongId
        )
    }

    private fun restore(b: BandProfile, s: Step): BandProfile {
        val now = b.songs.associateBy { it.id }
        // o vínculo manual volta como era; se o VS foi excluído nesse meio-tempo, a música volta sem VS
        val back = s.removed?.let { r -> if (b.vsLibrary.any { it.id == r.vsTrackId }) r else r.copy(vsTrackId = null) }
        val old = s.order.mapNotNull { id -> now[id] ?: back?.takeIf { it.id == id } }
        return b.copy(songs = old + b.songs.filter { it.id !in s.order })
    }
}

/** Mudanças no repertório pedidas por telas que não recebem o workspace (dex-guard); o [StageSheetsHost] atende. */
internal object SetlistCommands {
    var edit: (((StageWorkspace) -> StageWorkspace) -> Unit)? = null
}

/**
 * v7.8d-1 — "Ao terminar". Contrato pronto e testado, SEM disparo: o fim natural da música é um evento do motor C++ (passo 6,
 * 7.8b-2). Até lá nenhuma tela chama [onTrackEnded]; nada de adivinhar o fim lendo a posição.
 */
internal object EndOfSong {
    enum class Mode(val label: String) { STOP("Parar"), LOAD_NEXT("Carregar próxima") }

    private const val KEY = "ao_terminar"
    const val PENDING_NOTE = "A escolha já fica salva. A troca sozinha chega com o aviso de fim de música do motor (7.8b-2)."

    var mode by mutableStateOf(Mode.STOP)
        private set
    private var loaded = false

    fun parse(saved: String?): Mode = Mode.entries.firstOrNull { it.name == saved } ?: Mode.STOP

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        mode = parse(context.getSharedPreferences(SetlistReference.PREFS, Context.MODE_PRIVATE).getString(KEY, null))
    }

    fun save(context: Context, m: Mode) {
        mode = m
        loaded = true
        context.getSharedPreferences(SetlistReference.PREFS, Context.MODE_PRIVATE).edit().putString(KEY, m.name).apply()
    }

    /** Id da música a carregar PARADA quando o motor avisar o fim, ou null para só parar (última da lista, gravando, Parar). */
    fun onTrackEnded(mode: Mode, songIds: List<String>, activeId: String?, recording: Boolean): String? =
        if (mode != Mode.LOAD_NEXT || recording || activeId == null || activeId !in songIds) null
        else StageMediaSessionHelper.nextSongId(songIds, activeId)
}
