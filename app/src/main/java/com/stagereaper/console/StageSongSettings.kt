package com.stagereaper.console

import java.util.Locale
import kotlin.math.abs

/** Um ajuste da música: o que vale no Palco, o que valeria sem ele e de onde vem. */
internal class SongSetting(val effective: String, val original: String, val source: String, val overridden: Boolean, val note: String? = null)

/**
 * v7.8c — regras dos ajustes por música (Kotlin puro, testado na JVM). As mesmas prioridades do carregamento da música:
 * BPM = mapa confiável do VS > música > banda ([StageTempoResolve]); compasso = música > mapa > banda; contagem = música > banda.
 */
internal object SongSettings {
    const val FROM_MAP = "mapa do VS"
    const val FROM_SONG = "desta música"
    const val FROM_BAND = "padrão da banda"
    val METERS = listOf("2/4", "3/4", "4/4", "6/8", "12/8")

    fun linkedVs(song: SetlistSong, band: BandProfile): VsTrackItem? = band.vsLibrary.firstOrNull { it.id == song.vsTrackId }

    fun mapBpm(song: SetlistSong, band: BandProfile): Float? =
        linkedVs(song, band)?.takeIf { it.hasLinkedBeatMap }?.detectedBpm?.takeIf { it in SetlistSong.BPM_RANGE }

    fun effectiveBpm(song: SetlistSong, band: BandProfile): Float = mapBpm(song, band) ?: song.manualBpm ?: band.defaultBpm

    fun bpm(song: SetlistSong, band: BandProfile): SongSetting {
        val map = mapBpm(song, band)
        val manual = song.manualBpm
        val ignored = map != null && manual != null && abs(map - manual) > StageTempoResolve.IGNORE_DIFF_BPM
        return SongSetting(
            effective = bpmText(effectiveBpm(song, band)),
            original = bpmText(map ?: band.defaultBpm),
            source = when { map != null -> FROM_MAP; manual != null -> FROM_SONG; else -> FROM_BAND },
            overridden = manual != null,
            note = if (ignored) "O BPM ${bpmText(manual!!)} salvo na música não vale: o mapa do VS manda." else null
        )
    }

    /** Com mapa confiável o BPM é o do VS: Tap e ±1 ficam fora para o Click não brigar com o áudio. */
    fun canEditBpm(song: SetlistSong, band: BandProfile): Boolean = mapBpm(song, band) == null

    private fun originalMeter(song: SetlistSong, band: BandProfile): Pair<String, String> {
        val vs = linkedVs(song, band)?.takeIf { it.hasLinkedBeatMap }
        val map = vs?.let { SetlistSong.normalizeTimeSignature("${it.detectedTimeSigNum}/${it.detectedTimeSigDen}") }.orEmpty()
        return if (map.isNotBlank()) map to FROM_MAP else "${band.defaultTimeSigNum}/${band.defaultTimeSigDen}" to FROM_BAND
    }

    fun meter(song: SetlistSong, band: BandProfile): SongSetting {
        val (original, from) = originalMeter(song, band)
        val own = SetlistSong.normalizeTimeSignature(song.timeSignature)
        return SongSetting(own.ifBlank { original }, original, if (own.isNotBlank()) FROM_SONG else from, own.isNotBlank())
    }

    fun countInActive(song: SetlistSong?, bandCountIn: Boolean): Boolean = song?.countIn ?: bandCountIn

    fun countIn(song: SetlistSong, bandCountIn: Boolean): SongSetting = SongSetting(
        onOff(countInActive(song, bandCountIn)), onOff(bandCountIn), if (song.countIn != null) FROM_SONG else FROM_BAND, song.countIn != null
    )

    private fun onOff(on: Boolean) = if (on) "Com contagem" else "Sem contagem"

    fun bpmText(v: Float): String =
        if (abs(v - Math.round(v)) < 0.005f) Math.round(v).toString() else String.format(Locale.US, "%.2f", v).replace('.', ',')

    /** Troca só a música [songId] da banda [bandId]; o vínculo com o VS nunca muda por aqui. */
    fun update(ws: StageWorkspace, bandId: String, songId: String, change: (SetlistSong) -> SetlistSong): StageWorkspace =
        ws.copy(bands = ws.bands.map { b ->
            if (b.id != bandId) b else b.copy(songs = b.songs.map { s ->
                if (s.id != songId) s else change(s).copy(id = s.id, vsTrackId = s.vsTrackId)
            })
        })

    /** Count-In do botão do Palco: muda a música quando ela tem ajuste próprio; senão, o padrão da banda (como antes). */
    fun toggleCountIn(ws: StageWorkspace, bandId: String, song: SetlistSong?, bandCountIn: Boolean): StageWorkspace {
        val next = !countInActive(song, bandCountIn)
        if (song?.countIn != null) return update(ws, bandId, song.id) { it.copy(countIn = next) }
        return ws.copy(bands = ws.bands.map { if (it.id == bandId) it.copy(countInEnabled = next) else it })
    }
}
