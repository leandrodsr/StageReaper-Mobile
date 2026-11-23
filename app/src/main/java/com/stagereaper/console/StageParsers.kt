package com.stagereaper.console

object StageParsers {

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
}
