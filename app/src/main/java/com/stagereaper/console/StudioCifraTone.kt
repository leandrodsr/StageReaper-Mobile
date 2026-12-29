package com.stagereaper.console

import org.json.JSONObject

/**
 * v7.8.5-1 — tom da cifra salvo por música: [transpose] semitons sobre o original e [capo] na casa N. Com capo, os
 * acordes na tela são as formas que a mão faz: soam no tom pedido, mas são escritos N semitons abaixo.
 */
internal data class CifraTone(val transpose: Int = 0, val capo: Int = 0) {
    /** Quanto deslocar os acordes escritos. */
    val shapeShift: Int get() = transpose - capo
    val transposeLabel: String get() = if (transpose > 0) "+$transpose" else "$transpose"

    fun nudgeTranspose(delta: Int) = copy(transpose = (transpose + delta).coerceIn(-LIMIT, LIMIT))
    fun nudgeCapo(delta: Int) = copy(capo = (capo + delta).coerceIn(0, LIMIT))

    /** "Original G / Em × Tom A / F#m (+2) · Capo 2 (formas de G / Em)"; [original] null = tom não reconhecido. */
    fun summary(original: String?): String = buildString {
        append("Original").append(original?.let { " $it" }.orEmpty())
        if (transpose != 0) append(" × Tom").append(original?.let { " " + shiftKey(it, transpose) }.orEmpty()).append(" ($transposeLabel)")
        if (capo > 0) append(" · Capo $capo").append(original?.let { " (formas de " + shiftKey(it, shapeShift) + ")" }.orEmpty())
    }

    /** Valor do botão "Tom cifra": o tom que a cifra passa a soar, ou só o deslocamento quando o original é desconhecido. */
    fun toneValue(original: String?): String = when {
        transpose == 0 -> "Original"
        original == null -> transposeLabel
        else -> "${shiftKey(original, transpose)} ($transposeLabel)"
    }

    fun toJson(): String = JSONObject().put("version", 1).put("transpose", transpose).put("capo", capo).toString()

    companion object {
        const val LIMIT = 11
        private val MAJOR = arrayOf("C", "Db", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
        private val MINOR = arrayOf("Cm", "C#m", "Dm", "Ebm", "Em", "Fm", "F#m", "Gm", "G#m", "Am", "Bbm", "Bm")
        private val KEY = Regex("^([A-G])([#b]?)(m?)$")

        fun fromJson(text: String): CifraTone? = runCatching {
            val o = JSONObject(text)
            CifraTone(o.optInt("transpose", 0).coerceIn(-LIMIT, LIMIT), o.optInt("capo", 0).coerceIn(0, LIMIT))
        }.getOrNull()

        /** Classe de altura 0–11 e modo menor de um tom simples ("F#m"), ou null. */
        private fun parse(key: String): Pair<Int, Boolean>? {
            val m = KEY.find(key.trim()) ?: return null
            val root = "C D EF G A B".indexOf(m.groupValues[1])
            val shift = when (m.groupValues[2]) { "#" -> 1; "b" -> 11; else -> 0 }
            return (root + shift) % 12 to (m.groupValues[3] == "m")
        }

        private fun shiftKey(key: String, semis: Int): String = key.split(" / ").joinToString(" / ") { part ->
            val (pc, minor) = parse(part) ?: return@joinToString part
            (if (minor) MINOR else MAJOR)[Math.floorMod(pc + semis, 12)]
        }

        /**
         * Tom original da cifra pelos acordes. O maior e a relativa menor usam as mesmas notas, então aparecem os dois,
         * a não ser que o tom escrito na música do Setlist seja um deles.
         */
        fun originalKey(chords: List<String>, songKey: String?): String? {
            val major = CifraSpelling.majorKey(chords)
            if (major < 0) return songKey?.trim()?.ifBlank { null }
            val minor = (major + 9) % 12
            val written = songKey?.trim().orEmpty()
            val fits = parse(written)?.let { (pc, isMinor) -> pc == if (isMinor) minor else major } ?: false
            return if (fits) written else "${MAJOR[major]} / ${MINOR[minor]}"
        }

        fun chordsOf(lines: List<String>): List<String> =
            lines.filter { StudioChordPro.isChordLine(it) }.flatMap { l -> l.split(' ').filter { it.firstOrNull() in 'A'..'G' } }
    }
}
