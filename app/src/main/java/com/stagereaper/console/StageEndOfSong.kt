package com.stagereaper.console

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * v7.8d-1 — "Ao terminar", com o disparo da v7.8b-2: o motor C++ conta o fim natural da música, o [StageTransportLoop] lê e
 * chama [dispatch] uma vez por fim. Carregar é igual a tocar na música no Setlist: a próxima fica PARADA em 0:00, só com o VS
 * que já estava vinculado à mão (sem vínculo, fica sem VS). O Click que o Sync Link desligado manteve vivo segue no BPM dela.
 */
internal object EndOfSong {
    enum class Mode(val label: String) { STOP("Parar"), LOAD_NEXT("Carregar próxima") }

    private const val KEY = "ao_terminar"
    const val NOTE = "A próxima do Setlist fica pronta e parada. Não vale gravando, no Estúdio, no Ajustar grade nem com VS avulso."

    var mode by mutableStateOf(Mode.STOP)
        private set
    private var loaded = false

    /** Quem troca a música (a tela); null = sem tela, o fim só para. */
    var onEnded: (() -> Unit)? = null

    /** Mapa → Ajustar grade aberto: o VS que termina ali é uma conferência, não a música no show. */
    @Volatile var gridOpen = false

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

    fun dispatch() { onEnded?.invoke() }

    /** Id da música a carregar PARADA quando o motor avisar o fim, ou null para só parar (última da lista, gravando, Parar). */
    fun onTrackEnded(mode: Mode, songIds: List<String>, activeId: String?, recording: Boolean): String? =
        if (mode != Mode.LOAD_NEXT || recording || activeId == null || activeId !in songIds) null
        else StageMediaSessionHelper.nextSongId(songIds, activeId)

    /** A próxima da fila (a mesma ordem do ►|: a busca só vale enquanto ativa) e o repertório já com ela aberta. */
    class Next(val song: SetlistSong, val workspace: StageWorkspace, val message: String)

    /** [busy] = gravando, no Estúdio ou ajustando a grade. Não cria, troca nem apaga vínculo nenhum. */
    fun next(mode: Mode, ws: StageWorkspace, stageVsOverride: Pair<String?, String>?, query: String, busy: Boolean): Next? {
        val band = ws.bands.firstOrNull { it.id == ws.activeBandId } ?: ws.bands.firstOrNull() ?: return null
        val active = band.songs.firstOrNull { it.id == ws.activeSongId } ?: return null
        // terminou um VS avulso, que não é o da música aberta: a fila do Setlist não anda
        if (StageVsIdentity.mismatchText(active, StageVsIdentity.loaded(stageVsOverride, active, band)) != null) return null
        val id = onTrackEnded(mode, SetlistSearch.filter(band.songs, query).map { it.id }, active.id, busy) ?: return null
        val song = band.songs.first { it.id == id }
        val title = song.title.ifBlank { "Sem título" }
        val hasAudio = band.vsLibrary.any { it.id == song.vsTrackId } || !song.linkedRecordingFileName.isNullOrBlank()
        return Next(song, ws.copy(activeSongId = id), if (hasAudio) "Próxima carregada: $title" else "Próxima: $title (sem VS, só Click)")
    }
}

/**
 * v7.8b-2 — lê o contador de fins do motor. Um valor novo é UM fim, por mais tarde que chegue a leitura; o primeiro valor lido
 * (app reaberto, volta de uma pausa do laço) é só o ponto de partida.
 */
internal class EndOfSongWatch {
    private var seen: Int? = null

    fun reset() { seen = null }

    /** true = a música acabou de terminar e nada recomeçou de lá para cá. */
    fun onFrame(f: TransportFrame, startPending: Boolean): Boolean {
        val ended = seen != null && f.vsEndCount != seen
        seen = f.vsEndCount
        return ended && !f.vsPlaying && f.countInRemaining == 0 && !startPending
    }
}

/** Montado uma vez pelo [StageSheetsHost]. Lê o estado na hora do fim, não o da última composição (tela apagada). */
@Composable
internal fun EndOfSongHost(ui: StageAppUi, onWorkspace: (StageWorkspace) -> Unit) {
    val context = LocalContext.current.applicationContext
    SideEffect {
        EndOfSong.load(context)
        EndOfSong.onEnded = {
            val busy = ui.isRecording || ui.isVideoRecordingActive || ui.currentTab == STUDIO_TAB_INDEX || EndOfSong.gridOpen
            EndOfSong.next(EndOfSong.mode, ui.workspace, ui.stageVsOverride, SetlistSearch.query, busy)?.let { n ->
                ui.stageVsOverride = null
                onWorkspace(n.workspace)
                ui.statusToastBanner = n.message
            }
        }
    }
    DisposableEffect(Unit) { onDispose { EndOfSong.onEnded = null } }
}
