package com.stagereaper.console

import androidx.compose.ui.graphics.Color

/** v7.8c — cores fixas dos canais do Palco e a paleta de cor por música (o id é o que vai no backup, nunca o ARGB). */
internal object StageTrackColors {
    val MASTER = Color(0xFFE6EEF2)
    val VS = Color(0xFF00E5FF)
    val CLICK = Color(0xFF1ED760)
    /** Entrada (voz/instrumento): neutra, para o ciano ser sempre o VS e o verde sempre o Click. */
    val INPUT = Color(0xFFE6EEF2)

    class SongColor(val id: String, val label: String, val color: Color)

    val SONG: List<SongColor> = listOf(
        SongColor("vermelho", "Vermelho", Color(0xFFFF5A5F)),
        SongColor("laranja", "Laranja", Color(0xFFFF9F43)),
        SongColor("amarelo", "Amarelo", Color(0xFFFFD93D)),
        SongColor("verde", "Verde", Color(0xFF2EE59D)),
        SongColor("azul", "Azul", Color(0xFF4DA3FF)),
        SongColor("roxo", "Roxo", Color(0xFFB388FF)),
        SongColor("rosa", "Rosa", Color(0xFFFF7EB6))
    )

    const val PER_ROW = 4
    /** A paleta em linhas de [PER_ROW]; null = "Sem cor", sempre a primeira. */
    fun rows(): List<List<SongColor?>> = (listOf<SongColor?>(null) + SONG).chunked(PER_ROW)

    /** Id conhecido ou "" (backup de versão futura com cor nova não quebra nada). */
    fun clean(id: String?): String = SONG.firstOrNull { it.id == id?.trim() }?.id.orEmpty()

    fun of(id: String?): Color? = SONG.firstOrNull { it.id == id }?.color
}
