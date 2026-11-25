package com.stagereaper.console

import java.util.Locale

object StageParsers {

    private val chordTokenRegex = Regex("""^([A-G])(#|b)?(m|maj|min|dim|aug|sus|add|\d|/|[A-G]|#|b)*$""")

    private val sharpScale = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val flatToSharp = mapOf(
        "Db" to "C#",
        "Eb" to "D#",
        "Gb" to "F#",
        "Ab" to "G#",
        "Bb" to "A#"
    )

    fun extractSections(lyricsAndChords: String): List<SongSection> {
        if (lyricsAndChords.isBlank()) return emptyList()
        val result = mutableListOf<SongSection>()
        lyricsAndChords.lines().forEachIndexed { index, rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length > 2) {
                result.add(
                    SongSection(
                        label = trimmed.substring(1, trimmed.length - 1),
                        timeSec = null,
                        lineIndex = index
                    )
                )
            }
        }
        return result
    }

    fun transposeKeyName(key: String, semitones: Int): String {
        val clean = key.trim()
        if (clean.isEmpty() || semitones == 0) return clean
        val match = Regex("""^([A-G][#b]?)(.*)$""").find(clean) ?: return clean
        val root = match.groupValues[1]
        val suffix = match.groupValues[2]
        return transposeRoot(root, semitones) + suffix
    }

    fun transposeLyricsAndChords(text: String, semitones: Int): String {
        if (text.isBlank() || semitones == 0) return text
        return text.lines().joinToString("\n") { line ->
            if (isLikelyChordLine(line)) {
                transposeChordLinePreserveSpacing(line, semitones)
            } else {
                line
            }
        }
    }

    private fun isLikelyChordLine(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("[")) return false
        val tokens = trimmed.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return false
        val chordHits = tokens.count { tok ->
            val clean = tok.trim('(', ')', '|', '.', ',')
            clean.isNotEmpty() && chordTokenRegex.matches(clean)
        }
        return chordHits > 0 && chordHits * 2 >= tokens.size
    }

    private fun transposeChordLinePreserveSpacing(line: String, semitones: Int): String {
        return Regex("""\S+""").replace(line) { matchResult ->
            val token = matchResult.value
            val lead = token.takeWhile { it == '(' || it == '|' }
            val trail = token.takeLastWhile { it == ')' || it == '|' || it == '.' || it == ',' }
            val core = token.removePrefix(lead).removeSuffix(trail)
            if (!chordTokenRegex.matches(core)) {
                token
            } else {
                val transposedCore = core.split("/").joinToString("/") { part ->
                    val m = Regex("""^([A-G][#b]?)(.*)$""").find(part)
                    if (m != null) {
                        transposeRoot(m.groupValues[1], semitones) + m.groupValues[2]
                    } else part
                }
                lead + transposedCore + trail
            }
        }
    }

    private fun transposeRoot(root: String, semitones: Int): String {
        val normalized = flatToSharp[root] ?: root.uppercase(Locale.US)
        val idx = sharpScale.indexOf(normalized)
        if (idx < 0) return root
        val newIdx = ((idx + semitones) % 12 + 12) % 12
        return sharpScale[newIdx]
    }
}
