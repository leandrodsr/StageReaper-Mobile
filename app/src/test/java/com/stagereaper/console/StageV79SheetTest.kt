package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.9: conteúdo e paginação do Setlist em PDF/texto. */
class StageV79SheetTest {
    /** Cada letra mede meio corpo (parecido com a fonte do aparelho, e previsível). */
    private val m = SetlistSheet.Measure { t, size, bold -> t.length * size * if (bold) 0.55f else 0.5f }

    private val vs = VsTrackItem(id = "v1", title = "x", filePath = "/x/v1.pcm", durationSec = 225f)
    private fun band(songs: List<SetlistSong>, name: String = "Os Ímãs") = BandProfile(name = name, songs = songs, vsLibrary = listOf(vs))
    private fun all(b: BandProfile) = SetlistSheet.pages(b, "29/12/2026", m)

    @Test fun songLineUsesOnlyWhatExists() {
        val full = SetlistSong(title = "Coração de Maçã", artist = "João", bpm = 170f, timeSignature = "6/8", musicalKey = "Em", vsTrackId = "v1", note = "capo 2")
        val (a, b) = SetlistSheet.songs(band(listOf(full, SetlistSong(title = "  "))))
        assertEquals("01", a.number)
        assertEquals("Coração de Maçã", a.title)
        assertEquals("João • 170 BPM • 6/8 • Em • 3:45 • Pronta", a.meta)
        assertEquals("capo 2", a.note)
        assertEquals("Sem título", b.title)
        assertEquals("Sem VS", b.meta)                             // nada de 120 BPM, 4/4 ou 0:00
        assertEquals("", b.note)
    }

    @Test fun linkToDeletedVsIsNotReady() {
        assertEquals("Sem VS", SetlistSheet.songs(band(listOf(SetlistSong(title = "A", vsTrackId = "sumiu"))))[0].meta)
    }

    @Test fun durations() {
        assertEquals("0:59", SetlistSheet.duration(59.4f))
        assertEquals("1:02:05", SetlistSheet.duration(3725f))
        assertNull(SetlistSheet.duration(0f))
        assertNull(SetlistSheet.duration(Float.NaN))
    }

    @Test fun plainTextHasHeaderSongsAndNotes() {
        val t = SetlistSheet.text(band(listOf(SetlistSong(title = "Ação", vsTrackId = "v1", note = "entra só voz"), SetlistSong(title = "Fé"))), "29/12/2026")
        assertEquals("""
            SETLIST • OS ÍMÃS
            2 músicas • 1 de 2 prontas • 4 min com VS • 29/12/2026

            01. Ação
                3:45 • Pronta
                Nota: entra só voz

            02. Fé
                Sem VS

        """.trimIndent(), t)
    }

    @Test fun fortyFiveSongsKeepOrderAndFitEveryPage() {
        val songs = (1..45).map { SetlistSong(title = "Música nº $it com acentuação", artist = "Banda", note = if (it % 3 == 0) "nota $it" else "") }
        val pages = all(band(songs))
        assertTrue(pages.size >= 3)
        val numbers = pages.flatMap { p -> p.lines.filter { it.x == SetlistSheet.MARGIN && it.text.matches(Regex("\\d{2}")) }.map { it.text } }
        assertEquals((1..45).map { it.toString().padStart(2, '0') }, numbers)
        pages.forEachIndexed { i, p ->
            for (l in p.lines) {
                assertTrue(l.y <= SetlistSheet.PAGE_H - SetlistSheet.MARGIN)
                assertTrue("${l.text} passa da margem", l.x + m.width(l.text, l.size, l.bold) <= SetlistSheet.PAGE_W - SetlistSheet.MARGIN + 0.01f)
            }
            assertEquals("StageReaper • folha ${i + 1} de ${pages.size}", p.lines.last().text)
            assertTrue(p.lines.zipWithNext().all { (a, b) -> b.y >= a.y })
        }
        // a nota fica na mesma folha da música dela
        assertTrue(pages.any { p -> p.lines.any { it.text == "Nota: nota 45" } && p.lines.any { it.text == "45" } })
        assertTrue(pages[1].lines.first().text.endsWith("(continuação)"))
    }

    @Test fun longNamesWrapInTwoLinesAndEndWithEllipsis() {
        val long = "Uma música com um nome realmente comprido que não acaba nunca ".repeat(4)
        val word = "Pneumoultramicroscopicossilicovulcanoconiotico".repeat(3)
        val lines = all(band(listOf(SetlistSong(title = long, artist = "a".repeat(300)), SetlistSong(title = word)), name = "B".repeat(120)))
            .single().lines.filter { it.size == SetlistSheet.TITLE && it.x > SetlistSheet.MARGIN }.map { it.text }
        assertEquals(4, lines.size)
        assertTrue(lines[0].startsWith("Uma música") && !lines[0].endsWith(" "))
        assertTrue(lines[1].endsWith("…"))
        assertTrue(word.startsWith(lines[2]) && lines[3].endsWith("…"))
    }

    @Test fun wrapNeverSplitsAnEmoji() {
        val s = "🎸".repeat(60)
        for (w in 40..60) for (l in SetlistSheet.wrap(s, 20f, true, w.toFloat(), 2, m)) assertFalse(Character.isHighSurrogate(l.trimEnd('…').last()))
    }

    @Test fun emptySetlistAndFileNames() {
        assertEquals(1, all(band(emptyList(), name = " ")).size)
        assertEquals("SETLIST • SEM NOME\n0 músicas • hoje\n", SetlistSheet.text(band(emptyList(), name = " "), "hoje"))
        assertEquals("Setlist - AC DC Cover.pdf", SetlistSheet.fileName("AC/DC: Cover?"))
        assertEquals("Setlist - Ímãs.pdf", SetlistSheet.fileName(" ..Ímãs "))
        assertEquals("Setlist.pdf", SetlistSheet.fileName("///"))
    }

    @Test fun readyMarksAreSpoken() {
        assertEquals(listOf("Certo", "Conferir", "Resolver"), ShowReady.Level.entries.map { ShowReady.spoken(it) })
    }
}
