package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** v7.8e — o que cada tela mostra quando o VS carregado não é o da música aberta. Só lê; nunca vincula nem troca nada. */
internal object StageVsIdentity {
    /** O VS carregado é avulso (não é o vinculado à música aberta); null = é o da música, ou não há VS. */
    var mismatch by mutableStateOf<String?>(null)

    /** Música ativa e se há áudio de palco para ela (VS ou gravação vinculada): o que a aba Gravar mostra. [audioPath] = PCM do VS. */
    data class Stage(val songTitle: String? = null, val audioLoaded: Boolean = false, val bandName: String? = null, val audioPath: String? = null)

    var stage by mutableStateOf(Stage())

    /** Mesma regra de `hasStageAudio` no app: a gravação vinculada só vale sem VS avulso e se o arquivo existe. */
    fun stageOf(song: SetlistSong?, loaded: VsTrackItem?, recordingNames: List<String>, bandName: String? = null): Stage =
        Stage(song?.title, loaded != null || (song?.linkedRecordingFileName ?: "") in recordingNames, bandName, loaded?.filePath)

    /** Nome automático da gravação que começa agora. */
    fun recordingTitle(): String = RecNames.auto(stage.bandName, stage.songTitle, java.util.Calendar.getInstance())

    /** O VS que o Palco carrega: o avulso escolhido para esta música, senão o vinculado (a mesma regra do StageReaperApp). */
    fun loaded(override: Pair<String?, String>?, song: SetlistSong?, band: BandProfile?): VsTrackItem? {
        val lib = band?.vsLibrary ?: return null
        val pick = override?.takeIf { it.first == song?.id }?.let { o -> lib.firstOrNull { it.id == o.second } }
        return pick ?: song?.vsTrackId?.let { id -> lib.firstOrNull { it.id == id } }
    }

    /** [loaded] = VS no motor. Compara por id, nunca por título. */
    fun mismatchText(song: SetlistSong?, loaded: VsTrackItem?): String? {
        if (loaded == null || (song != null && loaded.id == song.vsTrackId)) return null
        val vs = "VS avulso: ${loaded.title.ifBlank { "sem nome" }}"
        return if (song == null) vs else "$vs · não é o VS de ${song.title.ifBlank { "Sem título" }}"
    }

    // ---------------- identidade da música (card dos ajustes) ----------------

    fun setlistLine(song: SetlistSong, band: BandProfile): String {
        val at = band.songs.indexOfFirst { it.id == song.id }
        return if (at < 0) band.name else "${band.name} · ${at + 1}/${band.songs.size}"
    }

    fun vsLine(song: SetlistSong, band: BandProfile): String = when {
        !song.hasManualVsLink && !song.linkedRecordingFileName.isNullOrBlank() -> "Sem VS (usa a gravação vinculada)"
        !song.hasManualVsLink -> "Sem VS (só Click)"
        else -> SongSettings.linkedVs(song, band)?.title?.ifBlank { "sem nome" } ?: "Arquivo não encontrado: vincule de novo"
    }

    fun spotifyLine(song: SetlistSong): String =
        if (song.spotifyUrl.isBlank()) "Não vinculada"
        else listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" — ").ifBlank { "Faixa vinculada" } + " (somente leitura)"
}

/** Faixa âmbar de uma linha; some quando o VS carregado é o da música aberta. */
@Composable
internal fun VsMismatchNotice(modifier: Modifier = Modifier) {
    val text = StageVsIdentity.mismatch ?: return
    Text(text, color = AccentAmber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth().background(AccentAmber.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 3.dp)
            .semantics { liveRegion = LiveRegionMode.Polite })
}
